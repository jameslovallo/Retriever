package com.example.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.data.RemoteRepository
import com.example.model.BrowserEntry
import com.example.model.StorageKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class ThumbnailManager(
    private val context: Context,
    private val remoteRepository: RemoteRepository
) {
    private val thumbCacheDir: File
        get() = File(context.filesDir, "thumb_cache").apply { mkdirs() }

    private val legacyCacheDir: File
        get() = File(context.cacheDir, "thumb_cache")

    private val tempWorkDir: File
        get() = File(context.cacheDir, "thumb_work").apply { mkdirs() }

    private val memoryCache = object : LruCache<String, ImageBitmap>(
        ((Runtime.getRuntime().maxMemory() / 1024L).toInt() / 10).coerceIn(4 * 1024, 24 * 1024)
    ) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return ((value.width * value.height * 4) / 1024).coerceAtLeast(1)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlightJobs = ConcurrentHashMap<String, Deferred<ImageBitmap?>>()
    private val localSemaphore = Semaphore(permits = 4)
    private val remoteSemaphore = Semaphore(permits = 3)
    private val writesSinceTrim = AtomicInteger(0)
    private val lastTrimAtMs = AtomicLong(0L)

    fun cacheDirectory(): File = thumbCacheDir

    fun cacheKeyFor(entry: BrowserEntry): String {
        val raw = "${entry.id}|${entry.lastModifiedMs}|${entry.sizeBytes}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun getMemoryCached(entry: BrowserEntry): ImageBitmap? {
        if (!entry.supportsThumbnail) return null
        return memoryCache.get(cacheKeyFor(entry))
    }

    fun isDiskCached(entry: BrowserEntry): Boolean {
        if (!entry.supportsThumbnail) return false
        val key = cacheKeyFor(entry)
        return resolveExistingDiskFile(key) != null
    }

    fun clearMemoryCacheForTesting() {
        memoryCache.evictAll()
    }

    suspend fun loadThumbnail(entry: BrowserEntry, targetPx: Int = DEFAULT_TARGET_PX): ImageBitmap? {
        if (!entry.supportsThumbnail) return null
        val key = cacheKeyFor(entry)
        memoryCache.get(key)?.let { return it }

        // Fast local-storage disk hit before scheduling deduplicated async generation
        readFromDiskCache(key)?.let { cached ->
            memoryCache.put(key, cached)
            return cached
        }

        val decodePx = maxOf(targetPx, CACHE_TARGET_PX)
        val deferred = inFlightJobs.computeIfAbsent(key) {
            scope.async {
                try {
                    loadAndPersistThumbnail(entry, key, decodePx)
                } finally {
                    inFlightJobs.remove(key)
                }
            }
        }
        return deferred.await()
    }

    suspend fun prefetchThumbnails(entries: List<BrowserEntry>, targetPx: Int = DEFAULT_TARGET_PX) {
        val candidates = entries
            .asSequence()
            .filter { it.supportsThumbnail }
            .distinctBy { cacheKeyFor(it) }
            .take(MAX_PREFETCH_ENTRIES)
            .toList()
        if (candidates.isEmpty()) return

        val decodePx = maxOf(targetPx, CACHE_TARGET_PX)
        val uncached = withContext(Dispatchers.IO) {
            val missing = mutableListOf<BrowserEntry>()
            for (entry in candidates) {
                val key = cacheKeyFor(entry)
                if (memoryCache.get(key) != null) continue
                val diskBitmap = readFromDiskCache(key)
                if (diskBitmap != null) {
                    memoryCache.put(key, diskBitmap)
                } else {
                    missing.add(entry)
                }
            }
            missing
        }
        if (uncached.isEmpty()) return

        coroutineScope {
            for (entry in uncached) {
                launch {
                    try {
                        loadThumbnail(entry, decodePx)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        // Ignore individual thumbnail failures during background directory warmup
                    }
                }
            }
        }
    }

    private suspend fun loadAndPersistThumbnail(
        entry: BrowserEntry,
        key: String,
        targetPx: Int
    ): ImageBitmap? {
        memoryCache.get(key)?.let { return it }
        readFromDiskCache(key)?.let { img ->
            memoryCache.put(key, img)
            return img
        }

        val bitmap: Bitmap? = when (entry.storageKind) {
            StorageKind.SAF_TREE -> loadSafThumbnailBitmap(entry, key, targetPx)
            StorageKind.REMOTE -> loadRemoteThumbnailBitmap(entry, key, targetPx)
            StorageKind.INTERNAL,
            StorageKind.EXTERNAL -> localSemaphore.withPermit {
                val sourceFile = File(entry.path).takeIf { it.exists() && it.isFile }
                sourceFile?.let { decodeThumbnailBitmap(it, entry, targetPx) }
            }
        }

        if (bitmap == null) return null

        val diskFile = File(thumbCacheDir, "$key.jpg")
        writeBitmapAtomically(bitmap, diskFile)
        maybeTrimDiskCache()

        val imageBitmap = bitmap.asImageBitmap()
        memoryCache.put(key, imageBitmap)
        return imageBitmap
    }

    private suspend fun loadSafThumbnailBitmap(
        entry: BrowserEntry,
        key: String,
        targetPx: Int
    ): Bitmap? {
        val treeUri = entry.treeUri?.takeIf { it.isNotBlank() } ?: return null
        return remoteSemaphore.withPermit {
            SafDriveBridge.loadTreeThumbnail(context, treeUri, entry.path, targetPx)
                ?: SafDriveBridge.copyDocumentToLocalFile(
                    context = context,
                    treeUriString = treeUri,
                    docId = entry.path,
                    destFile = File(tempWorkDir, "saf_thumb_${key}.${entry.extension.ifBlank { "tmp" }}")
                )?.let { tempFile ->
                    try {
                        decodeThumbnailBitmap(tempFile, entry, targetPx)
                    } finally {
                        tempFile.delete()
                    }
                }
        }
    }

    private suspend fun loadRemoteThumbnailBitmap(
        entry: BrowserEntry,
        key: String,
        targetPx: Int
    ): Bitmap? {
        val (shouldFallbackToFullFile, directBitmap) = remoteSemaphore.withPermit {
            val tempThumb = File(tempWorkDir, "remote_thumb_$key.tmp")
            try {
                when (remoteRepository.prepareRemoteThumbnailSync(entry.id, tempThumb)) {
                    true -> {
                        val decoded = if (tempThumb.exists() && tempThumb.length() > 0L) {
                            decodeSampledImage(tempThumb, targetPx)
                        } else {
                            null
                        }
                        val fallback = decoded == null && canFallbackDownloadForThumbnail(entry)
                        fallback to decoded
                    }
                    false -> canFallbackDownloadForThumbnail(entry) to null
                    null -> true to null
                }
            } finally {
                tempThumb.delete()
            }
        }
        if (directBitmap != null) return directBitmap
        if (!shouldFallbackToFullFile) return null

        val localFile = remoteSemaphore.withPermit {
            remoteRepository.prepareLocalReadFileSync(entry.id)
        } ?: return null
        if (!localFile.exists() || !localFile.isFile) return null
        return decodeThumbnailBitmap(localFile, entry, targetPx)
    }

    private fun canFallbackDownloadForThumbnail(entry: BrowserEntry): Boolean =
        !entry.isDirectory && entry.sizeBytes in 1L..MAX_REMOTE_THUMB_FALLBACK_BYTES

    private fun resolveExistingDiskFile(key: String): File? {
        val primary = File(thumbCacheDir, "$key.jpg")
        if (primary.exists() && primary.length() > 0L) return primary

        val legacy = File(legacyCacheDir, "$key.jpg")
        if (legacy.exists() && legacy.length() > 0L) {
            runCatching {
                thumbCacheDir.mkdirs()
                if (!legacy.renameTo(primary)) {
                    legacy.copyTo(primary, overwrite = true)
                    legacy.delete()
                }
            }
            if (primary.exists() && primary.length() > 0L) return primary
            return legacy
        }
        return null
    }

    private fun readFromDiskCache(key: String): ImageBitmap? {
        val diskFile = resolveExistingDiskFile(key) ?: return null
        val decoded = runCatching {
            BitmapFactory.decodeFile(diskFile.absolutePath)?.asImageBitmap()
        }.getOrNull() ?: return null

        val now = System.currentTimeMillis()
        if (now - diskFile.lastModified() > LRU_TOUCH_INTERVAL_MS) {
            runCatching { diskFile.setLastModified(now) }
        }
        return decoded
    }

    private fun writeBitmapAtomically(bitmap: Bitmap, targetFile: File) {
        runCatching {
            targetFile.parentFile?.mkdirs()
            val tempFile = File(targetFile.parentFile, "${targetFile.name}.${System.nanoTime()}.tmp")
            FileOutputStream(tempFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            if (tempFile.exists() && tempFile.length() > 0L) {
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
            } else {
                tempFile.delete()
            }
        }
    }

    private fun maybeTrimDiskCache() {
        val writeCount = writesSinceTrim.incrementAndGet()
        val now = System.currentTimeMillis()
        val lastTrim = lastTrimAtMs.get()
        if (writeCount < TRIM_CHECK_WRITE_INTERVAL && now - lastTrim < TRIM_CHECK_TIME_INTERVAL_MS) {
            return
        }
        if (!lastTrimAtMs.compareAndSet(lastTrim, now)) return
        writesSinceTrim.set(0)

        runCatching {
            val files = thumbCacheDir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".jpg") }
                ?: return
            var totalBytes = files.sumOf { it.length() }
            if (totalBytes <= MAX_DISK_CACHE_BYTES) return

            val oldestFirst = files.sortedBy { it.lastModified() }
            for (file in oldestFirst) {
                if (totalBytes <= TARGET_DISK_CACHE_BYTES) break
                val size = file.length()
                if (file.delete()) {
                    totalBytes -= size
                }
            }
        }
    }

    private fun decodeThumbnailBitmap(file: File, entry: BrowserEntry, targetPx: Int): Bitmap? {
        val mime = entry.mimeType.lowercase()
        val ext = entry.extension.lowercase()
        return when {
            mime.startsWith("image/") || ext in IMAGE_EXTS -> decodeSampledImage(file, targetPx)
            mime.startsWith("video/") || ext in VIDEO_EXTS -> decodeVideoFrame(file, targetPx)
            mime == "application/pdf" || ext == "pdf" -> decodePdfFirstPage(file, targetPx)
            mime.startsWith("audio/") || ext in AUDIO_EXTS -> decodeAudioArt(file, targetPx)
            else -> null
        }
    }

    private fun decodeSampledImage(file: File, targetPx: Int): Bitmap? {
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null

            var sample = 1
            while (opts.outWidth / sample > targetPx * 2 && opts.outHeight / sample > targetPx * 2) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val raw = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
            scaleDownIfNeeded(raw, targetPx)
        }.getOrNull()
    }

    private fun decodeVideoFrame(file: File, targetPx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    1_000_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    targetPx,
                    targetPx
                )
            } else {
                retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
            frame?.let { scaleDownIfNeeded(it, targetPx) }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeAudioArt(file: File, targetPx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val art = retriever.embeddedPicture ?: return null
            val raw = BitmapFactory.decodeByteArray(art, 0, art.size) ?: return null
            scaleDownIfNeeded(raw, targetPx)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodePdfFirstPage(file: File, targetPx: Int): Bitmap? {
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    renderer.openPage(0).use { page ->
                        val ratio = page.height.toFloat() / page.width.coerceAtLeast(1)
                        val width = targetPx
                        val height = (targetPx * ratio).toInt().coerceIn(64, targetPx * 2)
                        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }
            }
        }.getOrNull()
    }

    private fun scaleDownIfNeeded(bmp: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(bmp.width, bmp.height)
        if (maxSide <= maxDim) return bmp
        val scale = maxDim.toFloat() / maxSide
        val w = (bmp.width * scale).toInt().coerceAtLeast(1)
        val h = (bmp.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
        if (scaled !== bmp) bmp.recycle()
        return scaled
    }

    companion object {
        private const val DEFAULT_TARGET_PX = 220
        private const val CACHE_TARGET_PX = 280
        private const val JPEG_QUALITY = 84
        private const val MAX_PREFETCH_ENTRIES = 120
        private const val MAX_REMOTE_THUMB_FALLBACK_BYTES = 10L * 1024 * 1024
        private const val MAX_DISK_CACHE_BYTES = 200L * 1024 * 1024
        private const val TARGET_DISK_CACHE_BYTES = 150L * 1024 * 1024
        private const val LRU_TOUCH_INTERVAL_MS = 60L * 60 * 1000
        private const val TRIM_CHECK_WRITE_INTERVAL = 32
        private const val TRIM_CHECK_TIME_INTERVAL_MS = 5L * 60 * 1000

        private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif")
        private val VIDEO_EXTS = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v")
        private val AUDIO_EXTS = setOf("mp3", "m4a", "flac", "ogg")
    }
}
