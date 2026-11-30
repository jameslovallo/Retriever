package com.example.model

enum class ShortcutType(
    val id: String,
    val label: String
) {
    DOCUMENTS("DOCUMENTS", "Documents"),
    DOWNLOADS("DOWNLOADS", "Downloads"),
    IMAGES("IMAGES", "Images"),
    VIDEOS("VIDEOS", "Videos"),
    AUDIO("AUDIO", "Audio"),
    ARCHIVES("ARCHIVES", "Archives"),
    RECENT("RECENT", "Recent");

    companion object {
        val DEFAULT_SHORTCUTS = listOf(DOCUMENTS, DOWNLOADS, IMAGES, VIDEOS)

        fun fromId(id: String): ShortcutType? = entries.firstOrNull { it.id == id }
    }
}

enum class StorageKind {
    INTERNAL,
    EXTERNAL,
    REMOTE,
    SAF_TREE
}

data class PinnedFavorite(
    val id: String,
    val label: String,
    val storageId: String,
    val storageKind: StorageKind,
    val relativePath: String,
    val isDirectory: Boolean = true,
    val remoteId: String? = null,
    val treeUri: String? = null,
    val mimeType: String = "",
    val extension: String = ""
)

data class GoogleDriveSafStatus(
    val isAvailable: Boolean = false,
    val authority: String? = null,
    val linkedTreeUri: String? = null,
    val label: String = "Google Drive (SAF)"
)

data class StorageVolumeInfo(
    val id: String,
    val name: String,
    val kind: StorageKind,
    val rootPath: String = "",
    val remoteId: String? = null,
    val providerId: String? = null,
    val treeUri: String? = null,
    val isLinkedSaf: Boolean = true,
    val usedBytes: Long? = null,
    val freeBytes: Long? = null,
    val totalBytes: Long? = null
)

data class BrowserEntry(
    val id: String,
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val createdAtMs: Long,
    val lastModifiedMs: Long,
    val lastAccessedMs: Long,
    val mimeType: String,
    val extension: String,
    val storageId: String,
    val storageKind: StorageKind,
    val remoteId: String? = null,
    val treeUri: String? = null,
    val childCount: Int? = null
) {
    val isZipArchive: Boolean
        get() = !isDirectory && (
            extension.equals("zip", ignoreCase = true) ||
                mimeType.equals("application/zip", ignoreCase = true) ||
                mimeType.equals("application/x-zip-compressed", ignoreCase = true)
            )

    val supportsThumbnail: Boolean
        get() = !isDirectory && (
            mimeType.startsWith("image/") ||
                mimeType.startsWith("video/") ||
                mimeType.startsWith("audio/") ||
                mimeType == "application/pdf" ||
                extension.lowercase() in IMAGE_EXTS ||
                extension.lowercase() in VIDEO_EXTS ||
                extension.lowercase() == "pdf"
            )

    companion object {
        private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
        private val VIDEO_EXTS = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v")
    }
}

sealed interface BrowserLocation {
    data object Home : BrowserLocation
    data class Category(val shortcut: ShortcutType) : BrowserLocation
    data class Directory(
        val storage: StorageVolumeInfo,
        val relativePath: String = "",
        val safTrail: List<Pair<String, String>> = emptyList()
    ) : BrowserLocation
}

data class SearchStorageGroup(
    val storage: StorageVolumeInfo,
    val entries: List<BrowserEntry>
)

enum class FileViewMode {
    LIST,
    ICON
}

enum class FileSortField {
    NAME,
    SIZE,
    CREATED
}

data class SortConfig(
    val field: FileSortField = FileSortField.NAME,
    val ascending: Boolean = true
)

sealed class RenameToken(val id: String, val label: String) {
    data object OriginalName : RenameToken("orig", "Name")
    data class Counter(val startAt: Int = 1, val padding: Int = 2) : RenameToken("counter", "01, 02")
    data object CreatedDate : RenameToken("date", "Date")
    data object FolderName : RenameToken("folder", "Folder")
    data object FileSize : RenameToken("size", "Size")
    data class CustomText(val text: String = "_") : RenameToken("text_${text.hashCode()}", text.ifEmpty { "Text" })
}
