package com.example.rclone

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight local HTTP/HTTPS CONNECT proxy bound to 127.0.0.1.
 *
 * Pure-Go Android binaries (including official rclone Android builds) attempt to read
 * `/etc/resolv.conf` and fall back to 127.0.0.1:53 when missing, failing DNS lookups
 * with "no such host". Routing rclone's HTTP/HTTPS traffic through this local proxy via
 * HTTP_PROXY / HTTPS_PROXY delegates hostname resolution to Android's system resolver
 * (InetAddress.getAllByName) while preserving end-to-end TLS encryption via CONNECT.
 */
class LocalTunnelProxy {

    private val running = AtomicBoolean(false)
    private val executor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "rover-tunnel-proxy").apply { isDaemon = true }
    }

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var boundPort: Int = -1

    @Synchronized
    fun ensureStarted(): Int {
        if (running.get() && boundPort > 0 && serverSocket?.isClosed == false) {
            return boundPort
        }
        val loopback = InetAddress.getByName("127.0.0.1")
        val ss = ServerSocket(0, 64, loopback)
        serverSocket = ss
        boundPort = ss.localPort
        running.set(true)

        val acceptThread = Thread({
            while (running.get() && !ss.isClosed) {
                try {
                    val client = ss.accept()
                    executor.execute { handleClient(client) }
                } catch (_: Exception) {
                    if (!running.get() || ss.isClosed) break
                }
            }
        }, "rover-tunnel-accept").apply { isDaemon = true }
        acceptThread.start()

        return boundPort
    }

    fun proxyEnv(): Map<String, String> {
        val port = ensureStarted()
        val proxyUrl = "http://127.0.0.1:$port"
        return mapOf(
            "HTTP_PROXY" to proxyUrl,
            "HTTPS_PROXY" to proxyUrl,
            "http_proxy" to proxyUrl,
            "https_proxy" to proxyUrl,
            "NO_PROXY" to "127.0.0.1,localhost,::1",
            "no_proxy" to "127.0.0.1,localhost,::1"
        )
    }

    fun stop() {
        running.set(false)
        boundPort = -1
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun handleClient(client: Socket) {
        var upstream: Socket? = null
        try {
            client.tcpNoDelay = true
            client.soTimeout = 60_000
            val clientIn = client.getInputStream()
            val clientOut = client.getOutputStream()

            val headerResult = readHttpHeaderBlock(clientIn) ?: run {
                closeQuietly(client)
                return
            }
            val headerText = headerResult.headerText
            val leftover = headerResult.leftoverBytes

            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull()?.trim().orEmpty()
            val parts = requestLine.split(Regex("\\s+"))
            if (parts.size < 3) {
                writeStatus(clientOut, "400 Bad Request")
                closeQuietly(client)
                return
            }

            val method = parts[0].uppercase()
            val target = parts[1]
            val version = parts[2]

            if (method == "CONNECT") {
                val hostPort = parseHostPort(target, 443)
                if (hostPort == null) {
                    writeStatus(clientOut, "400 Bad Request")
                    closeQuietly(client)
                    return
                }
                upstream = connectWithSystemDns(hostPort.first, hostPort.second)
                if (upstream == null) {
                    writeStatus(clientOut, "502 Bad Gateway")
                    closeQuietly(client)
                    return
                }
                upstream.tcpNoDelay = true
                client.soTimeout = 0
                upstream.soTimeout = 0

                clientOut.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
                clientOut.flush()

                if (leftover.isNotEmpty()) {
                    upstream.getOutputStream().write(leftover)
                    upstream.getOutputStream().flush()
                }
                relayBidirectional(client, upstream)
            } else {
                // Plain HTTP proxy request (e.g., GET http://host:port/path HTTP/1.1)
                val uri = runCatching { URI(target) }.getOrNull()
                val host = uri?.host
                if (host.isNullOrBlank()) {
                    writeStatus(clientOut, "400 Bad Request")
                    closeQuietly(client)
                    return
                }
                val port = if (uri.port > 0) uri.port else 80
                upstream = connectWithSystemDns(host, port)
                if (upstream == null) {
                    writeStatus(clientOut, "502 Bad Gateway")
                    closeQuietly(client)
                    return
                }
                upstream.tcpNoDelay = true
                client.soTimeout = 0
                upstream.soTimeout = 0

                val rawPath = buildString {
                    append(uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/")
                    if (!uri.rawQuery.isNullOrEmpty()) {
                        append('?').append(uri.rawQuery)
                    }
                }
                val rebuilt = StringBuilder()
                rebuilt.append("$method $rawPath $version\r\n")
                for (i in 1 until lines.size) {
                    val hdr = lines[i]
                    if (hdr.isNotEmpty() && !hdr.startsWith("Proxy-Connection:", ignoreCase = true)) {
                        rebuilt.append(hdr).append("\r\n")
                    }
                }
                rebuilt.append("\r\n")

                val upstreamOut = upstream.getOutputStream()
                upstreamOut.write(rebuilt.toString().toByteArray(StandardCharsets.ISO_8859_1))
                if (leftover.isNotEmpty()) {
                    upstreamOut.write(leftover)
                }
                upstreamOut.flush()
                relayBidirectional(client, upstream)
            }
        } catch (_: Exception) {
            closeQuietly(upstream)
            closeQuietly(client)
        }
    }

    private fun connectWithSystemDns(host: String, port: Int): Socket? {
        val addresses = runCatching { InetAddress.getAllByName(host) }.getOrNull() ?: return null
        // Try IPv4 first, then IPv6, so single-stack mobile networks connect immediately.
        val ordered = addresses.sortedBy { if (it is java.net.Inet4Address) 0 else 1 }
        for (addr in ordered) {
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(addr, port), 10_000)
                return socket
            } catch (_: Exception) {
                closeQuietly(socket)
            }
        }
        return null
    }

    private fun relayBidirectional(client: Socket, upstream: Socket) {
        val cIn = client.getInputStream()
        val cOut = client.getOutputStream()
        val uIn = upstream.getInputStream()
        val uOut = upstream.getOutputStream()

        val upstreamToClient = executor.submit {
            try {
                copyStream(uIn, cOut)
            } finally {
                runCatching { client.shutdownOutput() }
            }
        }

        try {
            copyStream(cIn, uOut)
        } finally {
            runCatching { upstream.shutdownOutput() }
        }

        runCatching { upstreamToClient.get() }
        closeQuietly(upstream)
        closeQuietly(client)
    }

    private fun copyStream(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            output.flush()
        }
    }

    private data class HeaderReadResult(
        val headerText: String,
        val leftoverBytes: ByteArray
    )

    private fun readHttpHeaderBlock(input: InputStream): HeaderReadResult? {
        val raw = ByteArrayOutputStream()
        val chunk = ByteArray(4096)
        while (raw.size() < 64 * 1024) {
            val read = input.read(chunk)
            if (read == -1) return null
            raw.write(chunk, 0, read)
            val bytes = raw.toByteArray()
            val endIndex = findHeaderTerminator(bytes)
            if (endIndex >= 0) {
                val headerText = String(bytes, 0, endIndex, StandardCharsets.ISO_8859_1)
                val bodyStart = endIndex + 4
                val leftover = if (bodyStart < bytes.size) {
                    bytes.copyOfRange(bodyStart, bytes.size)
                } else {
                    ByteArray(0)
                }
                return HeaderReadResult(headerText, leftover)
            }
        }
        return null
    }

    private fun findHeaderTerminator(bytes: ByteArray): Int {
        for (i in 0..bytes.size - 4) {
            if (bytes[i] == '\r'.code.toByte() &&
                bytes[i + 1] == '\n'.code.toByte() &&
                bytes[i + 2] == '\r'.code.toByte() &&
                bytes[i + 3] == '\n'.code.toByte()
            ) {
                return i
            }
        }
        return -1
    }

    private fun parseHostPort(authority: String, defaultPort: Int): Pair<String, Int>? {
        val trimmed = authority.trim()
        if (trimmed.startsWith("[")) {
            val closeIdx = trimmed.indexOf(']')
            if (closeIdx <= 1) return null
            val host = trimmed.substring(1, closeIdx)
            val portPart = trimmed.substring(closeIdx + 1)
            val port = if (portPart.startsWith(":")) {
                portPart.substring(1).toIntOrNull() ?: return null
            } else {
                defaultPort
            }
            return host to port
        }
        val colonIdx = trimmed.lastIndexOf(':')
        return if (colonIdx > 0) {
            val host = trimmed.substring(0, colonIdx)
            val port = trimmed.substring(colonIdx + 1).toIntOrNull() ?: return null
            host to port
        } else if (trimmed.isNotEmpty()) {
            trimmed to defaultPort
        } else {
            null
        }
    }

    private fun writeStatus(out: OutputStream, status: String) {
        runCatching {
            out.write("HTTP/1.1 $status\r\nContent-Length: 0\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
            out.flush()
        }
    }

    private fun closeQuietly(socket: Socket?) {
        runCatching { socket?.close() }
    }
}
