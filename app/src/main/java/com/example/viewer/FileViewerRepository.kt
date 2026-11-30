package com.example.viewer

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.example.data.RemoteRepository
import com.example.files.SafDriveBridge
import com.example.model.BrowserEntry
import com.example.model.StorageKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

class FileViewerRepository(
    private val context: Context,
    private val remoteRepository: RemoteRepository
) {

    suspend fun resolveSource(entry: BrowserEntry): Result<ResolvedViewerSource> = withContext(Dispatchers.IO) {
        runCatching {
            when (entry.storageKind) {
                StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
                    val file = File(entry.path)
                    if (!file.exists() || !file.isFile) error("File unavailable")
                    ResolvedViewerSource(entry = entry, uri = Uri.fromFile(file), localFile = file)
                }
                StorageKind.SAF_TREE -> {
                    val treeUri = entry.treeUri?.let { Uri.parse(it) } ?: error("Drive link missing")
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.path)
                    ResolvedViewerSource(entry = entry, uri = docUri, localFile = null)
                }
                StorageKind.REMOTE -> {
                    val localCached = remoteRepository.prepareLocalReadFileSync(entry.id)
                        ?: error("Unable to fetch remote file")
                    ResolvedViewerSource(entry = entry, uri = Uri.fromFile(localCached), localFile = localCached)
                }
            }
        }
    }

    suspend fun buildMediaPlaylist(
        siblingEntries: List<BrowserEntry>,
        currentEntry: BrowserEntry
    ): Pair<List<MediaItem>, Int> = withContext(Dispatchers.IO) {
        val playable = siblingEntries.filter {
            !it.isDirectory && ViewerFormatDetector.isPlayableMedia(ViewerFormatDetector.classify(it))
        }.ifEmpty { listOf(currentEntry) }

        val targetIndex = playable.indexOfFirst { it.id == currentEntry.id }.coerceAtLeast(0)
        val items = playable.mapIndexedNotNull { idx, item ->
            val src = if (idx == targetIndex || item.storageKind != StorageKind.REMOTE) {
                resolveSource(item).getOrNull()
            } else {
                // Local/SAF items resolve without network cost; lazily skip remote siblings until tapped
                null
            }
            src?.let { resolved ->
                MediaItem.Builder()
                    .setMediaId(item.id)
                    .setUri(resolved.uri)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(item.name)
                            .setDisplayTitle(item.name)
                            .build()
                    )
                    .build()
            }
        }

        val resolvedStartIdx = items.indexOfFirst { it.mediaId == currentEntry.id }.coerceAtLeast(0)
        items to resolvedStartIdx
    }

    suspend fun loadTextPreview(
        source: ResolvedViewerSource,
        maxChars: Int = 400_000,
        maxLines: Int = 8_000
    ): Result<TextPreviewContent> = withContext(Dispatchers.IO) {
        runCatching {
            openStream(source).use { stream ->
                val reader = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
                val lines = ArrayList<String>(128)
                var charsRead = 0
                var bytesEstimate = 0L
                var truncated = false

                while (true) {
                    val line = reader.readLine() ?: break
                    bytesEstimate += line.toByteArray(Charsets.UTF_8).size + 1L
                    if (lines.size >= maxLines || charsRead + line.length > maxChars) {
                        val remaining = (maxChars - charsRead).coerceAtLeast(0)
                        if (remaining > 0 && lines.size < maxLines) {
                            lines.add(line.take(remaining))
                        }
                        truncated = true
                        break
                    }
                    lines.add(line)
                    charsRead += line.length + 1
                }

                TextPreviewContent(
                    lines = lines,
                    totalBytesRead = bytesEstimate.coerceAtLeast(source.entry.sizeBytes.coerceAtMost(maxChars.toLong())),
                    isTruncated = truncated
                )
            }
        }
    }

    suspend fun loadArchivePreview(source: ResolvedViewerSource): Result<ArchivePreviewContent> =
        withContext(Dispatchers.IO) {
            runCatching {
                val lowerName = source.entry.name.lowercase(Locale.US)
                val ext = source.entry.extension.lowercase(Locale.US)
                val isTarGz = lowerName.endsWith(".tar.gz") || ext == "tgz"
                val isTar = lowerName.endsWith(".tar") || ext == "tar"

                when {
                    isTarGz -> readTarEntries(
                        stream = GZIPInputStream(BufferedInputStream(openStream(source))),
                        formatLabel = "TAR.GZ"
                    )
                    isTar -> readTarEntries(
                        stream = BufferedInputStream(openStream(source)),
                        formatLabel = "TAR"
                    )
                    source.localFile != null -> readZipFileEntries(source.localFile)
                    else -> readZipStreamEntries(BufferedInputStream(openStream(source)))
                }
            }
        }

    suspend fun openPdfSession(source: ResolvedViewerSource): Result<PdfDocumentSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                val pfd = if (source.localFile != null) {
                    ParcelFileDescriptor.open(source.localFile, ParcelFileDescriptor.MODE_READ_ONLY)
                } else {
                    context.contentResolver.openFileDescriptor(source.uri, "r")
                        ?: run {
                            val treeUri = source.entry.treeUri
                                ?: error("Unable to open PDF descriptor")
                            val staged = SafDriveBridge.copyDocumentToLocalFile(
                                context = context,
                                treeUriString = treeUri,
                                docId = source.entry.path,
                                destFile = File(context.cacheDir, "viewer_pdf_${source.entry.id.hashCode()}.pdf")
                            ) ?: error("Unable to read PDF")
                            ParcelFileDescriptor.open(staged, ParcelFileDescriptor.MODE_READ_ONLY)
                        }
                }
                PdfDocumentSession(pfd)
            }
        }

    private fun openStream(source: ResolvedViewerSource): InputStream {
        if (source.localFile != null) {
            return source.localFile.inputStream()
        }
        if (source.uri.scheme == ContentResolver.SCHEME_FILE && !source.uri.path.isNullOrBlank()) {
            return File(source.uri.path!!).inputStream()
        }
        return context.contentResolver.openInputStream(source.uri)
            ?: error("Unable to open stream for ${source.entry.name}")
    }

    private fun readZipFileEntries(file: File): ArchivePreviewContent {
        val items = ArrayList<ArchiveEntryItem>()
        var totalSize = 0L
        ZipFile(file).use { zip ->
            val enum = zip.entries()
            while (enum.hasMoreElements()) {
                val entry = enum.nextElement()
                val cleanSize = entry.size.coerceAtLeast(0L)
                if (!entry.isDirectory) totalSize += cleanSize
                items.add(
                    ArchiveEntryItem(
                        name = entry.name.trimEnd('/'),
                        isDirectory = entry.isDirectory,
                        sizeBytes = cleanSize,
                        compressedBytes = entry.compressedSize.coerceAtLeast(0L),
                        modifiedMs = entry.time
                    )
                )
            }
        }
        return ArchivePreviewContent(
            entries = sortArchiveItems(items),
            totalUncompressedBytes = totalSize,
            formatLabel = "ZIP"
        )
    }

    private fun readZipStreamEntries(stream: InputStream): ArchivePreviewContent {
        val items = ArrayList<ArchiveEntryItem>()
        var totalSize = 0L
        ZipInputStream(stream).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val cleanSize = entry.size.coerceAtLeast(0L)
                if (!entry.isDirectory) totalSize += cleanSize
                items.add(
                    ArchiveEntryItem(
                        name = entry.name.trimEnd('/'),
                        isDirectory = entry.isDirectory,
                        sizeBytes = cleanSize,
                        compressedBytes = entry.compressedSize.coerceAtLeast(0L),
                        modifiedMs = entry.time
                    )
                )
                zis.closeEntry()
            }
        }
        return ArchivePreviewContent(
            entries = sortArchiveItems(items),
            totalUncompressedBytes = totalSize,
            formatLabel = "ZIP"
        )
    }

    private fun readTarEntries(stream: InputStream, formatLabel: String): ArchivePreviewContent {
        val items = ArrayList<ArchiveEntryItem>()
        var totalSize = 0L
        stream.use { input ->
            val header = ByteArray(512)
            while (true) {
                val read = readFully(input, header)
                if (read < 512) break
                if (header.all { it == 0.toByte() }) break

                val name = parseTarString(header, 0, 100)
                val prefix = parseTarString(header, 345, 155)
                val fullName = if (prefix.isNotEmpty()) "$prefix/$name" else name
                val size = parseTarOctal(header, 124, 12)
                val mtimeSec = parseTarOctal(header, 136, 12)
                val typeFlag = header[156].toInt().toChar()
                val isDir = typeFlag == '5' || fullName.endsWith("/")

                if (fullName.isNotBlank() && typeFlag != 'x' && typeFlag != 'g') {
                    if (!isDir) totalSize += size
                    items.add(
                        ArchiveEntryItem(
                            name = fullName.trimEnd('/'),
                            isDirectory = isDir,
                            sizeBytes = size,
                            compressedBytes = size,
                            modifiedMs = mtimeSec * 1000L
                        )
                    )
                }

                val blocks = (size + 511L) / 512L
                val skipBytes = blocks * 512L
                if (skipBytes > 0L) {
                    skipFully(input, skipBytes)
                }
            }
        }
        return ArchivePreviewContent(
            entries = sortArchiveItems(items),
            totalUncompressedBytes = totalSize,
            formatLabel = formatLabel
        )
    }

    private fun sortArchiveItems(items: List<ArchiveEntryItem>): List<ArchiveEntryItem> {
        return items
            .filter { it.name.isNotBlank() }
            .sortedWith(
                compareByDescending<ArchiveEntryItem> { it.isDirectory }
                    .thenBy { it.name.lowercase(Locale.US) }
            )
    }

    private fun parseTarString(buf: ByteArray, offset: Int, length: Int): String {
        var end = offset
        val limit = (offset + length).coerceAtMost(buf.size)
        while (end < limit && buf[end] != 0.toByte()) end++
        return String(buf, offset, end - offset, Charsets.UTF_8).trim()
    }

    private fun parseTarOctal(buf: ByteArray, offset: Int, length: Int): Long {
        val raw = parseTarString(buf, offset, length).trim()
        if (raw.isEmpty()) return 0L
        return raw.toLongOrNull(8) ?: 0L
    }

    private fun readFully(input: InputStream, target: ByteArray): Int {
        var offset = 0
        while (offset < target.size) {
            val n = input.read(target, offset, target.size - offset)
            if (n <= 0) break
            offset += n
        }
        return offset
    }

    private fun skipFully(input: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val scratch = ByteArray(2048)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val n = input.read(scratch, 0, minOf(remaining, scratch.size.toLong()).toInt())
                if (n < 0) throw EOFException("Unexpected end of archive")
                remaining -= n
            }
        }
    }
}

class PdfDocumentSession(
    private val pfd: ParcelFileDescriptor
) : AutoCloseable {

    private val renderer = PdfRenderer(pfd)
    private val mutex = Mutex()
    private val pageCache = LruCache<Int, ImageBitmap>(6)

    val pageCount: Int
        get() = renderer.pageCount

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int = 1080): ImageBitmap? =
        withContext(Dispatchers.IO) {
            if (pageIndex !in 0 until renderer.pageCount) return@withContext null
            pageCache.get(pageIndex)?.let { return@withContext it }

            mutex.withLock {
                pageCache.get(pageIndex)?.let { return@withLock it }
                renderer.openPage(pageIndex).use { page ->
                    val width = targetWidthPx.coerceIn(320, 1440)
                    val ratio = page.height.toFloat() / page.width.coerceAtLeast(1)
                    val height = (width * ratio).toInt().coerceIn(240, 2800)
                    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    Canvas(bmp).drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val img = bmp.asImageBitmap()
                    pageCache.put(pageIndex, img)
                    img
                }
            }
        }

    override fun close() {
        runCatching { pageCache.evictAll() }
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}
