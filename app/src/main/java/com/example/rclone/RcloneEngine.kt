package com.example.rclone

import android.content.Context
import android.util.Log
import android.webkit.MimeTypeMap
import com.example.data.MountedRemoteEntity
import com.example.model.RemoteFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Properties
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class RcloneRuntimeInfo(
    val version: String,
    val isNativeBinaryPresent: Boolean,
    val binaryPath: String
)

class RcloneEngine(private val context: Context) {

    private val localTunnelProxy = LocalTunnelProxy()
    private val configLock = Any()
    private val sectionLocks = ConcurrentHashMap<String, Any>()

    @Volatile
    private var onTokenUpdated: ((String, String) -> Unit)? = null

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun configureProcessEnv(env: MutableMap<String, String>) {
        env["HOME"] = context.filesDir.absolutePath
        env["XDG_CACHE_HOME"] = cacheDir.absolutePath
        runCatching {
            env.putAll(localTunnelProxy.proxyEnv())
        }
    }

    private val configFile: File
        get() = File(context.filesDir, "rclone.conf")

    private val cacheDir: File
        get() = File(context.cacheDir, "rclone_cache").apply { mkdirs() }

    private val mountsRootDir: File
        get() = File(context.filesDir, "mounts").apply { mkdirs() }

    private val binaryFile: File
        get() = File(context.applicationInfo.nativeLibraryDir, "librclone.so")

    fun getLocalMountDir(remoteId: String): File =
        File(mountsRootDir, remoteId).apply { mkdirs() }

    fun getRuntimeInfo(): RcloneRuntimeInfo {
        val props = Properties()
        runCatching {
            context.assets.open("rclone_meta.properties").use { props.load(it) }
        }
        val bundledMetaVersion = props.getProperty("version", "latest")
        val bin = binaryFile
        val hasBinary = bin.exists() && bin.canExecute()
        val liveVersion = if (hasBinary) {
            runCommand(listOf("version", "--check=false"))?.lineSequence()?.firstOrNull()
                ?.removePrefix("rclone ")?.trim()
                ?: bundledMetaVersion
        } else {
            bundledMetaVersion
        }
        return RcloneRuntimeInfo(
            version = liveVersion,
            isNativeBinaryPresent = hasBinary,
            binaryPath = bin.absolutePath
        )
    }

    private fun lockForSection(sectionName: String): Any =
        sectionLocks.computeIfAbsent(sectionName) { Any() }

    private fun sectionConfigFile(sectionName: String): File =
        File(context.filesDir, "rclone_sec_${sectionName}.conf")

    private fun formatSectionBlock(
        sectionName: String,
        providerId: String,
        cfg: Map<String, String>
    ): String {
        val sb = StringBuilder()
        sb.append("[").append(sectionName).append("]\n")
        sb.append("type = ").append(providerId).append("\n")
        for ((k, v) in cfg) {
            if (v.isNotBlank()) {
                sb.append(k).append(" = ").append(v).append("\n")
            }
        }
        sb.append("\n")
        return sb.toString()
    }

    private fun ensureSectionConfigFile(
        sectionName: String,
        providerId: String,
        cfg: Map<String, String>
    ): File = synchronized(configLock) {
        val secFile = sectionConfigFile(sectionName)
        if (!secFile.exists() || secFile.length() == 0L) {
            secFile.writeText(formatSectionBlock(sectionName, providerId, cfg))
        }
        secFile
    }

    fun writeRcloneConfig(remotes: List<Pair<MountedRemoteEntity, Map<String, String>>>) {
        synchronized(configLock) {
            val activeSections = HashSet<String>()
            val sb = StringBuilder()
            for ((remote, cfg) in remotes) {
                activeSections.add(remote.rcloneSectionName)
                val block = formatSectionBlock(remote.rcloneSectionName, remote.providerId, cfg)
                sb.append(block)
                sectionConfigFile(remote.rcloneSectionName).writeText(block)
            }
            configFile.writeText(sb.toString())
            context.filesDir.listFiles { _, name ->
                name.startsWith("rclone_sec_") && name.endsWith(".conf")
            }?.forEach { file ->
                val sec = file.name.removePrefix("rclone_sec_").removeSuffix(".conf")
                if (sec !in activeSections) {
                    runCatching { file.delete() }
                }
            }
        }
    }

    fun setTokenUpdateListener(listener: (String, String) -> Unit) {
        onTokenUpdated = listener
    }

    suspend fun discoverProviders(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val output = runCommand(listOf("config", "providers")) ?: return@withContext emptyList()
        runCatching {
            val array = JSONArray(output)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val name = obj.optString("Name")
                    val desc = obj.optString("Description")
                    if (name.isNotBlank()) add(name to desc)
                }
            }
        }.getOrDefault(emptyList())
    }

    @Volatile
    private var activeAuthProcess: Process? = null

    fun cancelActiveAuth() {
        val proc = activeAuthProcess
        activeAuthProcess = null
        if (proc != null) {
            runCatching { proc.destroy() }
            runCatching { proc.destroyForcibly() }
        }
    }

    private fun isLocalPortFree(port: Int): Boolean {
        return try {
            java.net.ServerSocket().use { socket ->
                socket.reuseAddress = true
                socket.bind(java.net.InetSocketAddress("127.0.0.1", port))
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun releaseStaleOAuthPortIfNeeded(port: Int = 53682) {
        if (isLocalPortFree(port)) return
        // If an orphaned rclone authorize webserver from an earlier attempt is still listening,
        // sending a cancellation callback lets it exit cleanly and free the port.
        runCatching {
            val conn = (java.net.URI.create("http://127.0.0.1:$port/?error=access_denied")
                .toURL().openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 400
                readTimeout = 400
            }
            conn.responseCode
            conn.disconnect()
        }
        val deadline = System.currentTimeMillis() + 1500L
        while (System.currentTimeMillis() < deadline) {
            if (isLocalPortFree(port)) return
            Thread.sleep(100)
        }
    }

    /**
     * Runs `rclone authorize <providerId> --auth-no-open-browser` when the bundled rclone binary
     * is present. Captures the loopback OAuth URL (`http://127.0.0.1:53682/...`) and passes it
     * to [onAuthUrlReady] so the UI can open Chrome Custom Tabs, then returns the token JSON.
     */
    suspend fun authorizeOAuth(
        providerId: String,
        clientId: String? = null,
        clientSecret: String? = null,
        onAuthUrlReady: (String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        val bin = binaryFile
        if (!bin.exists() || !bin.canExecute()) {
            return@withContext Result.failure(
                IllegalStateException(
                    "Native rclone binary is not executable in this build. Paste an rclone OAuth token JSON or import your config below."
                )
            )
        }

        cancelActiveAuth()
        releaseStaleOAuthPortIfNeeded(53682)

        return@withContext kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            val args = mutableListOf(
                bin.absolutePath,
                "authorize",
                providerId,
                "--auth-no-open-browser"
            )
            if (!clientId.isNullOrBlank() && !clientSecret.isNullOrBlank()) {
                args.add(clientId)
                args.add(clientSecret)
            }

            var process: Process? = null
            continuation.invokeOnCancellation {
                runCatching { process?.destroyForcibly() }
                if (activeAuthProcess === process) {
                    activeAuthProcess = null
                }
            }

            try {
                process = ProcessBuilder(args)
                    .redirectErrorStream(true)
                    .apply {
                        configureProcessEnv(environment())
                    }
                    .start()
                activeAuthProcess = process

                val fullOutput = StringBuilder()
                var urlDispatched = false
                process.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (!continuation.isActive) break
                        fullOutput.appendLine(line)
                        if (!urlDispatched) {
                            val authUrl = extractAuthorizeLaunchUrl(line)
                            if (authUrl != null) {
                                urlDispatched = true
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    onAuthUrlReady(authUrl)
                                }
                            }
                        }
                    }
                }
                val exitCode = process.waitFor()
                val text = fullOutput.toString()

                if (continuation.isActive) {
                    if (exitCode != 0) {
                        val friendly = if (text.contains("address already in use", ignoreCase = true)) {
                            "OAuth callback port 53682 is busy (another rclone process or sign-in is active). Wait a moment and try again, close any other rclone app, or paste an OAuth token JSON below."
                        } else {
                            val fatalLine = text.lineSequence()
                                .lastOrNull { it.contains("Fatal error:", ignoreCase = true) }
                                ?.substringAfter("Fatal error:", "")
                                ?.trim()
                                ?.takeIf { it.isNotEmpty() }
                            "rclone authorize exited with $exitCode: ${fatalLine ?: text.takeLast(300)}"
                        }
                        continuation.resumeWith(Result.success(Result.failure(IllegalStateException(friendly))))
                    } else {
                        val delimited = Regex("--->\\s*(\\{[\\s\\S]*?\\})\\s*<---End paste").find(text)?.groupValues?.getOrNull(1)
                        val fallback = Regex("\\{[\\s\\S]*?\"access_token\"[\\s\\S]*?\\}").find(text)?.value
                        val token = delimited ?: fallback
                        if (token != null) {
                            continuation.resumeWith(Result.success(Result.success(token.trim())))
                        } else {
                            continuation.resumeWith(
                                Result.success(
                                    Result.failure(
                                        IllegalStateException("OAuth completed, but no token JSON was returned by rclone.")
                                    )
                                )
                            )
                        }
                    }
                }
            } catch (t: Throwable) {
                if (continuation.isActive) {
                    continuation.resumeWith(Result.success(Result.failure(t)))
                }
            } finally {
                runCatching { process?.destroyForcibly() }
                if (activeAuthProcess === process) {
                    activeAuthProcess = null
                }
            }
        }
    }

    suspend fun verifyConnection(
        remote: MountedRemoteEntity,
        config: Map<String, String>
    ): Result<Pair<Long?, Long?>> = withContext(Dispatchers.IO) {
        if (remote.providerId == "local" || remote.providerId == "memory") {
            getLocalMountDir(remote.id)
            return@withContext Result.success(null to null)
        }
        if (binaryFile.exists() && binaryFile.canExecute()) {
            val lsd = runSectionCommand(
                remote = remote,
                config = config,
                args = buildLsJsonArgs("${remote.rcloneSectionName}:")
            )
            if (lsd != null) {
                val quota = queryQuotaSync(remote, config)
                return@withContext Result.success(quota)
            }
        }
        if (remote.providerId == "webdav" || remote.providerId == "http") {
            val url = config["url"] ?: return@withContext Result.failure(IllegalArgumentException("Missing server URL"))
            val reqBuilder = Request.Builder().url(url).method(
                if (remote.providerId == "webdav") "PROPFIND" else "HEAD",
                if (remote.providerId == "webdav") "".toRequestBody("application/xml".toMediaTypeOrNull()) else null
            )
            if (remote.providerId == "webdav") {
                reqBuilder.header("Depth", "0")
                val user = config["user"].orEmpty()
                val pass = config["pass"].orEmpty()
                if (user.isNotEmpty()) {
                    reqBuilder.header("Authorization", Credentials.basic(user, pass))
                }
            }
            return@withContext runCatching {
                okHttp.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.isSuccessful || resp.code == 207 || resp.code == 405) {
                        null to null
                    } else {
                        error("Server responded with HTTP ${resp.code}")
                    }
                }
            }
        }
        Result.success(null to null)
    }

    fun listDirectorySync(
        remote: MountedRemoteEntity,
        config: Map<String, String>,
        relativePath: String
    ): List<RemoteFileItem>? {
        val cleanRel = relativePath.trim('/')
        // 1. Native rclone lsjson when available (for remote backends)
        if (remote.providerId != "local" && remote.providerId != "memory" &&
            binaryFile.exists() && binaryFile.canExecute()
        ) {
            val target = if (cleanRel.isEmpty()) "${remote.rcloneSectionName}:" else "${remote.rcloneSectionName}:$cleanRel"
            val json = runSectionCommand(
                remote = remote,
                config = config,
                args = buildLsJsonArgs(target)
            )
            if (json != null) {
                val parsed = parseLsJson(remote.id, cleanRel, json)
                return parsed
            }
        }

        // 2. Direct WebDAV PROPFIND fallback
        if (remote.providerId == "webdav") {
            val davResult = listWebDavSync(remote.id, config, cleanRel)
            if (davResult != null) return davResult
        }

        // 3. Local mount workspace (used for Local Vault, Memory, or offline staging)
        val baseDir = getLocalMountDir(remote.id)
        val targetDir = if (cleanRel.isEmpty()) baseDir else File(baseDir, cleanRel)
        if (!targetDir.exists() || !targetDir.isDirectory) return null

        val localItems = targetDir.listFiles()?.map { file ->
            val childRel = if (cleanRel.isEmpty()) file.name else "$cleanRel/${file.name}"
            RemoteFileItem(
                documentId = "${remote.id}:$childRel",
                remoteId = remote.id,
                path = childRel,
                name = file.name,
                mimeType = if (file.isDirectory) android.provider.DocumentsContract.Document.MIME_TYPE_DIR else guessMimeType(file.name),
                sizeBytes = if (file.isDirectory) 0L else file.length(),
                lastModifiedMs = file.lastModified(),
                isDirectory = file.isDirectory
            )
        }?.sortedWith(compareByDescending<RemoteFileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
            ?: emptyList()
        return if (remote.providerId == "local" || remote.providerId == "memory" || localItems.isNotEmpty()) {
            localItems
        } else {
            null
        }
    }

    fun downloadFileSync(
        remote: MountedRemoteEntity,
        config: Map<String, String>,
        relativePath: String,
        destFile: File
    ): Boolean {
        val cleanRel = relativePath.trim('/')
        destFile.parentFile?.mkdirs()

        if (remote.providerId != "local" && remote.providerId != "memory" &&
            binaryFile.exists() && binaryFile.canExecute()
        ) {
            val res = runSectionCommandExitCode(
                remote = remote,
                config = config,
                args = listOf(
                    "copyto",
                    "${remote.rcloneSectionName}:$cleanRel",
                    destFile.absolutePath,
                    "--retries", "3",
                    "--low-level-retries", "5",
                    "--contimeout", "15s",
                    "--timeout", "60s"
                )
            )
            if (res == 0 && destFile.exists()) return true
        }

        if (remote.providerId == "webdav" || remote.providerId == "http") {
            val baseUrl = config["url"]?.trimEnd('/') ?: return false
            val fullUrl = "$baseUrl/$cleanRel"
            val req = Request.Builder().url(fullUrl).apply {
                val user = config["user"].orEmpty()
                val pass = config["pass"].orEmpty()
                if (user.isNotEmpty()) header("Authorization", Credentials.basic(user, pass))
            }.build()
            runCatching {
                okHttp.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        resp.body?.byteStream()?.use { input ->
                            destFile.outputStream().use { out -> input.copyTo(out) }
                        }
                        return true
                    }
                }
            }
        }

        val localSource = File(getLocalMountDir(remote.id), cleanRel)
        if (localSource.exists() && localSource.isFile) {
            if (localSource.absolutePath != destFile.absolutePath) {
                localSource.copyTo(destFile, overwrite = true)
            }
            return true
        }
        return false
    }

    fun uploadFileSync(
        remote: MountedRemoteEntity,
        config: Map<String, String>,
        relativePath: String,
        sourceFile: File
    ): Boolean {
        val cleanRel = relativePath.trim('/')
        // Always mirror to local workspace staging first
        val localDest = File(getLocalMountDir(remote.id), cleanRel)
        localDest.parentFile?.mkdirs()
        if (sourceFile.absolutePath != localDest.absolutePath) {
            sourceFile.copyTo(localDest, overwrite = true)
        }

        if (remote.providerId == "local" || remote.providerId == "memory") return true

        if (binaryFile.exists() && binaryFile.canExecute()) {
            val code = runSectionCommandExitCode(
                remote = remote,
                config = config,
                args = listOf(
                    "copyto",
                    sourceFile.absolutePath,
                    "${remote.rcloneSectionName}:$cleanRel",
                    "--retries", "3",
                    "--low-level-retries", "5",
                    "--contimeout", "15s",
                    "--timeout", "60s"
                )
            )
            if (code == 0) return true
        }

        if (remote.providerId == "webdav") {
            val baseUrl = config["url"]?.trimEnd('/') ?: return false
            val fullUrl = "$baseUrl/$cleanRel"
            val mime = guessMimeType(sourceFile.name).toMediaTypeOrNull()
            val req = Request.Builder()
                .url(fullUrl)
                .put(sourceFile.asRequestBody(mime))
                .apply {
                    val user = config["user"].orEmpty()
                    val pass = config["pass"].orEmpty()
                    if (user.isNotEmpty()) header("Authorization", Credentials.basic(user, pass))
                }
                .build()
            runCatching {
                okHttp.newCall(req).execute().use { resp ->
                    return resp.isSuccessful
                }
            }
        }
        return true
    }

    fun createDirectorySync(
        remote: MountedRemoteEntity,
        config: Map<String, String>,
        relativePath: String
    ): Boolean {
        val cleanRel = relativePath.trim('/')
        File(getLocalMountDir(remote.id), cleanRel).mkdirs()

        if (remote.providerId == "local" || remote.providerId == "memory") return true

        if (binaryFile.exists() && binaryFile.canExecute()) {
            val code = runSectionCommandExitCode(
                remote = remote,
                config = config,
                args = listOf(
                    "mkdir",
                    "${remote.rcloneSectionName}:$cleanRel",
                    "--retries", "3",
                    "--low-level-retries", "5"
                )
            )
            if (code == 0) return true
        }

        if (remote.providerId == "webdav") {
            val baseUrl = config["url"]?.trimEnd('/') ?: return false
            val req = Request.Builder()
                .url("$baseUrl/$cleanRel/")
                .method("MKCOL", ByteArray(0).toRequestBody(null))
                .apply {
                    val user = config["user"].orEmpty()
                    val pass = config["pass"].orEmpty()
                    if (user.isNotEmpty()) header("Authorization", Credentials.basic(user, pass))
                }
                .build()
            runCatching {
                okHttp.newCall(req).execute().use { return it.isSuccessful }
            }
        }
        return true
    }

    fun deleteItemSync(
        remote: MountedRemoteEntity,
        config: Map<String, String>,
        relativePath: String,
        isDirectory: Boolean
    ): Boolean {
        val cleanRel = relativePath.trim('/')
        val localTarget = File(getLocalMountDir(remote.id), cleanRel)
        if (localTarget.exists()) localTarget.deleteRecursively()

        if (remote.providerId == "local" || remote.providerId == "memory") return true

        if (binaryFile.exists() && binaryFile.canExecute()) {
            val cmd = if (isDirectory) "purge" else "deletefile"
            val code = runSectionCommandExitCode(
                remote = remote,
                config = config,
                args = listOf(
                    cmd,
                    "${remote.rcloneSectionName}:$cleanRel",
                    "--retries", "3",
                    "--low-level-retries", "5"
                )
            )
            if (code == 0) return true
        }

        if (remote.providerId == "webdav") {
            val baseUrl = config["url"]?.trimEnd('/') ?: return false
            val req = Request.Builder()
                .url("$baseUrl/$cleanRel")
                .delete()
                .apply {
                    val user = config["user"].orEmpty()
                    val pass = config["pass"].orEmpty()
                    if (user.isNotEmpty()) header("Authorization", Credentials.basic(user, pass))
                }
                .build()
            runCatching {
                okHttp.newCall(req).execute().use { return it.isSuccessful }
            }
        }
        return true
    }

    fun renameItemSync(
        remote: MountedRemoteEntity,
        config: Map<String, String>,
        oldRelPath: String,
        newRelPath: String
    ): Boolean {
        val oldClean = oldRelPath.trim('/')
        val newClean = newRelPath.trim('/')
        val oldLocal = File(getLocalMountDir(remote.id), oldClean)
        val newLocal = File(getLocalMountDir(remote.id), newClean)
        if (oldLocal.exists()) {
            newLocal.parentFile?.mkdirs()
            oldLocal.renameTo(newLocal)
        }

        if (remote.providerId == "local" || remote.providerId == "memory") return true

        if (binaryFile.exists() && binaryFile.canExecute()) {
            val code = runSectionCommandExitCode(
                remote = remote,
                config = config,
                args = listOf(
                    "moveto",
                    "${remote.rcloneSectionName}:$oldClean",
                    "${remote.rcloneSectionName}:$newClean",
                    "--retries", "3",
                    "--low-level-retries", "5"
                )
            )
            if (code == 0) return true
        }

        if (remote.providerId == "webdav") {
            val baseUrl = config["url"]?.trimEnd('/') ?: return false
            val req = Request.Builder()
                .url("$baseUrl/$oldClean")
                .method("MOVE", ByteArray(0).toRequestBody(null))
                .header("Destination", "$baseUrl/$newClean")
                .apply {
                    val user = config["user"].orEmpty()
                    val pass = config["pass"].orEmpty()
                    if (user.isNotEmpty()) header("Authorization", Credentials.basic(user, pass))
                }
                .build()
            runCatching {
                okHttp.newCall(req).execute().use { return it.isSuccessful }
            }
        }
        return true
    }

    private fun queryQuotaSync(
        remote: MountedRemoteEntity,
        config: Map<String, String>
    ): Pair<Long?, Long?> {
        val json = runSectionCommand(
            remote = remote,
            config = config,
            args = listOf(
                "about",
                "${remote.rcloneSectionName}:",
                "--json",
                "--contimeout", "15s",
                "--timeout", "30s"
            )
        ) ?: return null to null
        return runCatching {
            val obj = JSONObject(json)
            val used = if (obj.has("used")) obj.getLong("used") else null
            val total = if (obj.has("total")) obj.getLong("total") else null
            used to total
        }.getOrDefault(null to null)
    }

    private fun runSectionCommand(
        remote: MountedRemoteEntity,
        config: Map<String, String>,
        args: List<String>
    ): String? {
        synchronized(lockForSection(remote.rcloneSectionName)) {
            val cfgFile = ensureSectionConfigFile(remote.rcloneSectionName, remote.providerId, config)
            return executeRcloneWithConfig(cfgFile, args)
        }
    }

    private fun runSectionCommandExitCode(
        remote: MountedRemoteEntity,
        config: Map<String, String>,
        args: List<String>
    ): Int {
        synchronized(lockForSection(remote.rcloneSectionName)) {
            val cfgFile = ensureSectionConfigFile(remote.rcloneSectionName, remote.providerId, config)
            return executeRcloneExitCodeWithConfig(cfgFile, args)
        }
    }

    private fun runCommand(args: List<String>): String? {
        val targetConfig = synchronized(configLock) { configFile }
        return executeRcloneWithConfig(targetConfig, args)
    }

    private fun executeRcloneWithConfig(targetConfig: File, args: List<String>): String? {
        val bin = binaryFile
        if (!bin.exists() || !bin.canExecute()) return null
        return runCatching {
            val configBefore = synchronized(configLock) {
                targetConfig.takeIf { it.exists() }?.readText().orEmpty()
            }
            val fullArgs = buildList {
                add(bin.absolutePath)
                add("--config")
                add(targetConfig.absolutePath)
                add("--cache-dir")
                add(cacheDir.absolutePath)
                addAll(args)
            }
            val process = ProcessBuilder(fullArgs)
                .redirectErrorStream(false)
                .apply {
                    configureProcessEnv(environment())
                }
                .start()
            val result = awaitProcessOutput(process, timeoutSeconds = 90L)
            persistUpdatedTokensSafely(configBefore, targetConfig)
            if (result.exitCode == 0) {
                result.stdout
            } else {
                if (result.stderrTail.isNotBlank()) {
                    Log.w("RcloneEngine", "rclone ${args.firstOrNull()} failed (${result.exitCode}): ${result.stderrTail}")
                }
                null
            }
        }.getOrNull()
    }

    private fun persistUpdatedTokensSafely(configBefore: String, targetConfig: File) {
        try {
            persistUpdatedTokens(configBefore, targetConfig)
        } catch (exception: Exception) {
            Log.e("RcloneEngine", "Failed to persist a refreshed OAuth token", exception)
        }
    }

    private fun persistUpdatedTokens(configBefore: String, targetConfig: File) {
        val configAfter = synchronized(configLock) {
            targetConfig.takeIf { it.exists() }?.readText().orEmpty()
        }
        val updatedTokens = parseSectionTokens(configAfter)
        val previousTokens = parseSectionTokens(configBefore)
        updatedTokens.forEach { (sectionName, token) ->
            if (previousTokens[sectionName] != token) {
                onTokenUpdated?.invoke(sectionName, token)
            }
        }
    }

    private fun parseSectionTokens(config: String): Map<String, String> {
        val tokens = mutableMapOf<String, String>()
        var sectionName: String? = null
        config.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.startsWith("[") && line.endsWith("]")) {
                sectionName = line.substring(1, line.lastIndex)
            } else {
                val activeSection = sectionName
                if (activeSection != null && line.substringBefore("=").trim() == "token" && "=" in line) {
                    tokens[activeSection] = line.substringAfter("=").trim()
                }
            }
        }
        return tokens
    }

    private fun executeRcloneExitCodeWithConfig(targetConfig: File, args: List<String>): Int {
        val bin = binaryFile
        if (!bin.exists() || !bin.canExecute()) return -1
        return runCatching {
            val configBefore = synchronized(configLock) {
                targetConfig.takeIf { it.exists() }?.readText().orEmpty()
            }
            val fullArgs = buildList {
                add(bin.absolutePath)
                add("--config")
                add(targetConfig.absolutePath)
                add("--cache-dir")
                add(cacheDir.absolutePath)
                addAll(args)
            }
            val process = ProcessBuilder(fullArgs)
                .redirectErrorStream(false)
                .apply {
                    configureProcessEnv(environment())
                }
                .start()
            val result = awaitProcessOutput(process, timeoutSeconds = 180L)
            persistUpdatedTokensSafely(configBefore, targetConfig)
            if (result.exitCode != 0 && result.stderrTail.isNotBlank()) {
                Log.w("RcloneEngine", "rclone ${args.firstOrNull()} exit ${result.exitCode}: ${result.stderrTail}")
            }
            result.exitCode
        }.getOrDefault(-1)
    }

    internal data class ProcessOutput(
        val exitCode: Int,
        val stdout: String,
        val stderrTail: String
    )

    internal fun awaitProcessOutput(process: Process, timeoutSeconds: Long = 90L): ProcessOutput {
        val stdoutRef = AtomicReference("")
        val stderrRef = AtomicReference("")

        val stdoutThread = Thread {
            runCatching {
                stdoutRef.set(process.inputStream.bufferedReader().use { it.readText() })
            }
        }.apply {
            isDaemon = true
            start()
        }

        val stderrThread = Thread {
            runCatching {
                val tail = StringBuilder()
                val buf = CharArray(4096)
                process.errorStream.bufferedReader().use { reader ->
                    while (true) {
                        val read = reader.read(buf)
                        if (read <= 0) break
                        tail.append(buf, 0, read)
                        if (tail.length > 2048) {
                            tail.delete(0, tail.length - 1024)
                        }
                    }
                }
                stderrRef.set(tail.toString().trim())
            }
        }.apply {
            isDaemon = true
            start()
        }

        val finished = runCatching {
            process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        }.getOrDefault(false)
        if (!finished) {
            runCatching { process.destroyForcibly() }
            stdoutThread.join(1000)
            stderrThread.join(1000)
            return ProcessOutput(exitCode = -1, stdout = "", stderrTail = "Timed out after ${timeoutSeconds}s")
        }
        stdoutThread.join(2000)
        stderrThread.join(2000)
        return ProcessOutput(
            exitCode = process.exitValue(),
            stdout = stdoutRef.get(),
            stderrTail = stderrRef.get()
        )
    }

    private fun parseLsJson(remoteId: String, parentRel: String, json: String): List<RemoteFileItem>? {
        return runCatching {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    val name = item.optString("Name")
                    if (name.isBlank()) continue
                    val isDir = item.optBoolean("IsDir", false)
                    val size = item.optLong("Size", 0L).coerceAtLeast(0L)
                    val modTimeStr = item.optString("ModTime")
                    val modMs = parseIso8601(modTimeStr)
                    val mime = if (isDir) {
                        android.provider.DocumentsContract.Document.MIME_TYPE_DIR
                    } else {
                        item.optString("MimeType").ifBlank { guessMimeType(name) }
                    }
                    val rel = if (parentRel.isEmpty()) name else "$parentRel/$name"
                    add(
                        RemoteFileItem(
                            documentId = "$remoteId:$rel",
                            remoteId = remoteId,
                            path = rel,
                            name = name,
                            mimeType = mime,
                            sizeBytes = size,
                            lastModifiedMs = modMs,
                            isDirectory = isDir
                        )
                    )
                }
            }
        }.getOrNull()
    }

    private fun listWebDavSync(
        remoteId: String,
        config: Map<String, String>,
        relativePath: String
    ): List<RemoteFileItem>? {
        val baseUrl = config["url"]?.trimEnd('/') ?: return null
        val targetUrl = if (relativePath.isEmpty()) "$baseUrl/" else "$baseUrl/$relativePath/"
        val propfindBody = """
            <?xml version="1.0" encoding="utf-8" ?>
            <D:propfind xmlns:D="DAV:">
              <D:prop>
                <D:displayname/>
                <D:getcontentlength/>
                <D:getlastmodified/>
                <D:getcontenttype/>
                <D:resourcetype/>
              </D:prop>
            </D:propfind>
        """.trimIndent()

        val req = Request.Builder()
            .url(targetUrl)
            .method("PROPFIND", propfindBody.toRequestBody("application/xml; charset=utf-8".toMediaTypeOrNull()))
            .header("Depth", "1")
            .apply {
                val user = config["user"].orEmpty()
                val pass = config["pass"].orEmpty()
                if (user.isNotEmpty()) header("Authorization", Credentials.basic(user, pass))
            }
            .build()

        return runCatching {
            okHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 207) return null
                val xml = resp.body?.string() ?: return null
                parseWebDavResponse(remoteId, relativePath, xml)
            }
        }.getOrNull()
    }

    private fun parseWebDavResponse(
        remoteId: String,
        parentRel: String,
        xml: String
    ): List<RemoteFileItem> {
        val items = mutableListOf<RemoteFileItem>()
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
        parser.setInput(StringReader(xml))

        var href = ""
        var displayName = ""
        var size = 0L
        var contentType = ""
        var lastModifiedMs = 0L
        var isDir = false
        var inResponse = false
        var currentTag = ""

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name
                    if (currentTag.equals("response", ignoreCase = true)) {
                        inResponse = true
                        href = ""
                        displayName = ""
                        size = 0L
                        contentType = ""
                        lastModifiedMs = 0L
                        isDir = false
                    } else if (inResponse && currentTag.equals("collection", ignoreCase = true)) {
                        isDir = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inResponse) {
                        val text = parser.text.trim()
                        if (text.isNotEmpty()) {
                            when {
                                currentTag.equals("href", ignoreCase = true) -> href = text
                                currentTag.equals("displayname", ignoreCase = true) -> displayName = text
                                currentTag.equals("getcontentlength", ignoreCase = true) -> size = text.toLongOrNull() ?: 0L
                                currentTag.equals("getcontenttype", ignoreCase = true) -> contentType = text
                                currentTag.equals("getlastmodified", ignoreCase = true) -> lastModifiedMs = parseHttpDate(text)
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.equals("response", ignoreCase = true) && inResponse) {
                        inResponse = false
                        val decodedHref = runCatching { URLDecoder.decode(href, "UTF-8") }.getOrDefault(href).trimEnd('/')
                        val name = displayName.ifBlank { decodedHref.substringAfterLast('/') }
                        if (name.isNotBlank() && items.isNotEmpty() || (name.isNotBlank() && !decodedHref.endsWith("/$parentRel"))) {
                            // Skip the self-folder entry if href ends with parent folder
                            val isSelf = decodedHref.isEmpty() || (parentRel.isNotEmpty() && decodedHref.endsWith("/$parentRel"))
                            if (!isSelf && name != "." && name != "..") {
                                val rel = if (parentRel.isEmpty()) name else "$parentRel/$name"
                                items.add(
                                    RemoteFileItem(
                                        documentId = "$remoteId:$rel",
                                        remoteId = remoteId,
                                        path = rel,
                                        name = name,
                                        mimeType = if (isDir) android.provider.DocumentsContract.Document.MIME_TYPE_DIR else contentType.ifBlank { guessMimeType(name) },
                                        sizeBytes = size,
                                        lastModifiedMs = lastModifiedMs,
                                        isDirectory = isDir
                                    )
                                )
                            }
                        }
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }
        return items
    }

    private fun parseHttpDate(value: String): Long {
        if (value.isBlank()) return 0L
        val formats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEEE, dd-MMM-yy HH:mm:ss zzz",
            "EEE MMM d HH:mm:ss yyyy"
        )
        for (pattern in formats) {
            runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                sdf.parse(value)?.time?.let { return it }
            }
        }
        return parseIso8601(value)
    }

    private fun parseIso8601(value: String): Long {
        if (value.isBlank()) return 0L
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX"
        )
        for (pattern in formats) {
            runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                sdf.parse(value)?.time?.let { return it }
            }
        }
        return 0L
    }

    companion object {
        internal fun buildLsJsonArgs(target: String): List<String> = listOf(
            "lsjson",
            target,
            "--max-depth", "1",
            "--retries", "3",
            "--low-level-retries", "5",
            "--contimeout", "15s",
            "--timeout", "45s"
        )

        fun guessMimeType(fileName: String): String {
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
            if (ext.isEmpty()) return "application/octet-stream"
            return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }

        fun sanitizeSectionName(volumeName: String, remoteId: String): String {
            val slug = volumeName.lowercase(Locale.US)
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .ifBlank { "remote" }
            return "${slug}_${remoteId.take(6)}"
        }

        internal fun extractAuthorizeLaunchUrl(line: String): String? {
            // Skip informational lines like:
            // NOTICE: Make sure your Redirect URL is set to "http://127.0.0.1:53682/" in your custom config.
            val authRegex = Regex("https?://(?:127\\.0\\.0\\.1|localhost):\\d+/auth(?:\\?[^\\s\"'<>]+)?(?=[\\s\"'<>]|$)")
            authRegex.find(line)?.value?.let { return it }

            if (line.contains("following link", ignoreCase = true) ||
                line.contains("go to the following", ignoreCase = true)
            ) {
                val genericRegex = Regex("https?://[^\\s\"'<>]+")
                genericRegex.find(line)?.value?.let { return it }
            }
            return null
        }
    }
}
