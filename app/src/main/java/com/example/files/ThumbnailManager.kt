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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

class ThumbnailManager(
    private val context: Context,
    private val remoteRepository: RemoteRepository
) {
    private val thumbCacheDir: File
        get() = File(context.cacheDir, "thumb_cache").apply { mkdirs() }

    private val memoryCache = object : LruCache<String, ImageBitmap>(
        ((Runtime.getRuntime().maxMemory() / 1024L).toInt() / 10).coerceIn(4 * 1024, 24 * 1024)
    ) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return ((value.width * value.height * 4) / 1024).coerceAtLeast(1)
        }
    }

    private val remoteSemaphore = Semaphore(permits = 2)

    fun cacheKeyFor(entry: BrowserEntry): String {
        val raw = "${entry.id}|${entry.lastModifiedMs}|${entry.sizeBytes}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun getMemoryCached(entry: BrowserEntry): ImageBitmap? {
        if (!entry.supportsThumbnail) return null
        return memoryCache.get(cacheKeyFor(entry))
    }

    suspend fun loadThumbnail(entry: BrowserEntry, targetPx: Int = 220): ImageBitmap? {
        if (!entry.supportsThumbnail) return null
        val key = cacheKeyFor(entry)
        memoryCache.get(key)?.let { return it }

        return withContext(Dispatchers.IO) {
            memoryCache.get(key)?.let { return@withContext it }

            val diskFile = File(thumbCacheDir, "$key.jpg")
            if (diskFile.exists() && diskFile.length() > 0L) {
                BitmapFactory.decodeFile(diskFile.absolutePath)?.asImageBitmap()?.let { img ->
                    memoryCache.put(key, img)
                    return@withContext img
                }
            }

            if (entry.storageKind == StorageKind.SAF_TREE && !entry.treeUri.isNullOrBlank()) {
                val safBitmap = remoteSemaphore.withPermit {
                    SafDriveBridge.loadTreeThumbnail(context, entry.treeUri, entry.path, targetPx)
                        ?: SafDriveBridge.copyDocumentToLocalFile(
                            context = context,
                            treeUriString = entry.treeUri,
                            docId = entry.path,
                            destFile = File(context.cacheDir, "saf_thumb_${key}.${entry.extension.ifBlank { "tmp" }}")
                        )?.let { tempFile ->
                            try {
                                decodeThumbnailBitmap(tempFile, entry, targetPx)
                            } finally {
                                tempFile.delete()
                            }
                        }
                }
                if (safBitmap != null) {
                    runCatching {
                        FileOutputStream(diskFile).use { out ->
                            safBitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                        }
                    }
                    val img = safBitmap.asImageBitmap()
                    memoryCache.put(key, img)
                    return@withContext img
                }
                return@withContext null
            }

            if (entry.storageKind == StorageKind.REMOTE) {
                val (shouldFallbackToFullFile, directBitmap) = remoteSemaphore.withPermit {
                    val tempThumb = File(context.cacheDir, "remote_thumb_$key.tmp")
                    try {
                        when (remoteRepository.prepareRemoteThumbnailSync(entry.id, tempThumb)) {
                            true -> {
                                val decoded = if (tempThumb.exists() && tempThumb.length() > 0L) {
                                    decodeSampledImage(tempThumb, targetPx)
                                } else {
                                    null
                                }
                                false to decoded
                            }
                            false -> false to null
                            null -> true to null
                        }
                    } finally {
                        tempThumb.delete()
                    }
                }
                if (directBitmap != null) {
                    runCatching {
                        FileOutputStream(diskFile).use { out ->
                            directBitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                        }
                    }
                    val imageBitmap = directBitmap.asImageBitmap()
                    memoryCache.put(key, imageBitmap)
                    return@withContext imageBitmap
                }
                if (!shouldFallbackToFullFile) {
                    return@withContext null
                }
            }

            val sourceFile: File? = if (entry.storageKind == StorageKind.REMOTE) {
                remoteSemaphore.withPermit {
                    remoteRepository.prepareLocalReadFileSync(entry.id)
                }
            } else {
                File(entry.path).takeIf { it.exists() && it.isFile }
            }

            if (sourceFile == null || !sourceFile.exists()) return@withContext null

            val bitmap = decodeThumbnailBitmap(sourceFile, entry, targetPx) ?: return@withContext null
            runCatching {
                FileOutputStream(diskFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
            }
            val imageBitmap = bitmap.asImageBitmap()
            memoryCache.put(key, imageBitmap)
            imageBitmap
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
        private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
        private val VIDEO_EXTS = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v")
        private val AUDIO_EXTS = setOf("mp3", "m4a", "flac", "ogg")
    }
}
