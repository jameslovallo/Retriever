package com.example.viewer

import android.net.Uri
import com.example.model.BrowserEntry
import java.io.File
import java.util.Locale

enum class ViewerContentKind {
    IMAGE,
    VIDEO,
    AUDIO,
    PDF,
    TEXT,
    ARCHIVE,
    UNSUPPORTED
}

data class ResolvedViewerSource(
    val entry: BrowserEntry,
    val uri: Uri,
    val localFile: File? = null
)

data class TextPreviewContent(
    val lines: List<String>,
    val totalBytesRead: Long,
    val isTruncated: Boolean
)

data class ArchiveEntryItem(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val compressedBytes: Long,
    val modifiedMs: Long
)

data class ArchivePreviewContent(
    val entries: List<ArchiveEntryItem>,
    val totalUncompressedBytes: Long,
    val formatLabel: String
)

data class FileViewerState(
    val items: List<BrowserEntry> = emptyList(),
    val currentIndex: Int = 0,
    val forceArchiveInspect: Boolean = false
) {
    val currentEntry: BrowserEntry?
        get() = items.getOrNull(currentIndex)
}

object ViewerFormatDetector {

    private val IMAGE_EXTS = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "ico"
    )

    private val VIDEO_EXTS = setOf(
        "mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v", "ts", "flv"
    )

    private val AUDIO_EXTS = setOf(
        "mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "amr", "mid", "midi"
    )

    private val TEXT_EXTS = setOf(
        "txt", "md", "markdown", "json", "csv", "tsv", "xml", "yaml", "yml",
        "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "html", "htm",
        "css", "scss", "sh", "bash", "zsh", "log", "conf", "cfg", "ini",
        "properties", "gradle", "toml", "sql", "c", "cc", "cpp", "h", "hpp",
        "rs", "go", "rb", "php", "svg", "env", "gitignore", "proguard"
    )

    private val ZIP_EXTS = setOf("zip", "cbz", "jar")
    private val TAR_EXTS = setOf("tar", "tgz", "tar.gz")

    fun isApkEntry(entry: BrowserEntry): Boolean {
        if (entry.isDirectory) return false
        val ext = entry.extension.lowercase(Locale.US)
        val mime = entry.mimeType.lowercase(Locale.US)
        return ext == "apk" ||
            entry.name.lowercase(Locale.US).endsWith(".apk") ||
            mime == "application/vnd.android.package-archive"
    }

    fun classify(entry: BrowserEntry): ViewerContentKind {
        val ext = entry.extension.lowercase(Locale.US)
        val lowerName = entry.name.lowercase(Locale.US)
        val mime = entry.mimeType.lowercase(Locale.US)

        return when {
            lowerName.endsWith(".tar.gz") || ext in TAR_EXTS || ext in ZIP_EXTS ||
                mime == "application/zip" ||
                mime == "application/x-zip-compressed" ||
                mime == "application/x-tar" ||
                mime == "application/gzip" -> ViewerContentKind.ARCHIVE

            mime == "application/pdf" || ext == "pdf" -> ViewerContentKind.PDF

            mime.startsWith("image/") || ext in IMAGE_EXTS -> ViewerContentKind.IMAGE
            mime.startsWith("video/") || ext in VIDEO_EXTS -> ViewerContentKind.VIDEO
            mime.startsWith("audio/") || ext in AUDIO_EXTS -> ViewerContentKind.AUDIO

            mime.startsWith("text/") ||
                mime == "application/json" ||
                mime == "application/xml" ||
                mime == "application/javascript" ||
                mime == "application/x-yaml" ||
                ext in TEXT_EXTS ||
                lowerName in setOf("readme", "license", "makefile", "dockerfile", ".gitignore", ".env") -> {
                ViewerContentKind.TEXT
            }

            else -> ViewerContentKind.UNSUPPORTED
        }
    }

    fun isPlayableMedia(kind: ViewerContentKind): Boolean =
        kind == ViewerContentKind.AUDIO || kind == ViewerContentKind.VIDEO
}
