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
    RECENT("RECENT", "Recent"),
    TRASH("TRASH", "Trash");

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

private val SYSTEM_UTILITY_FILE_NAMES = setOf(
    ".ds_store",
    "desktop.ini",
    "thumbs.db",
    "ehthumbs.db",
    "iconcache.db"
)

fun isSystemUtilityFileName(name: String, isDirectory: Boolean): Boolean =
    !isDirectory && (
        name.lowercase() in SYSTEM_UTILITY_FILE_NAMES ||
            name.startsWith("._")
        )

data class PinnedFavorite(
    val id: String,
    val label: String,
    val storageId: String,
    val storageKind: StorageKind,
    val relativePath: String,
    val remoteId: String? = null,
    val treeUri: String? = null
)

sealed interface HomeFavorite {
    val orderKey: String

    data class Preset(val shortcut: ShortcutType) : HomeFavorite {
        override val orderKey: String = "preset:${shortcut.id}"
    }

    data class Pinned(val favorite: PinnedFavorite) : HomeFavorite {
        override val orderKey: String = "pinned:${favorite.id}"
    }
}

fun orderedHomeFavorites(
    shortcuts: List<ShortcutType>,
    pinnedFavorites: List<PinnedFavorite>,
    favoriteOrder: List<String>
): List<HomeFavorite> {
    val available = shortcuts.map { HomeFavorite.Preset(it) } +
        pinnedFavorites.map { HomeFavorite.Pinned(it) }
    val byKey = available.associateBy { it.orderKey }
    val orderedKeys = favoriteOrder.distinct().filter { it in byKey }
    val ordered = orderedKeys.mapNotNull(byKey::get)
    return ordered + available.filterNot { it.orderKey in orderedKeys }
}

data class HiddenItem(
    val storageId: String,
    val storageKind: StorageKind,
    val path: String,
    val isDirectory: Boolean
) {
    fun identifies(storageId: String, storageKind: StorageKind, path: String): Boolean =
        this.storageId == storageId &&
            this.storageKind == storageKind &&
            normalizePath(this.path) == normalizePath(path)

    fun hides(storageId: String, storageKind: StorageKind, path: String): Boolean {
        if (this.storageId != storageId || this.storageKind != storageKind) return false
        val hiddenPath = normalizePath(this.path)
        val itemPath = normalizePath(path)
        return itemPath == hiddenPath ||
            (isDirectory &&
                storageKind != StorageKind.SAF_TREE &&
                hiddenPath.isNotEmpty() &&
                itemPath.startsWith("$hiddenPath/"))
    }

    fun identifies(entry: BrowserEntry): Boolean =
        identifies(entry.storageId, entry.storageKind, entry.path)

    fun hides(entry: BrowserEntry): Boolean =
        hides(entry.storageId, entry.storageKind, entry.path)

    fun hides(favorite: PinnedFavorite): Boolean =
        hides(favorite.storageId, favorite.storageKind, favorite.relativePath)

    private fun normalizePath(path: String): String =
        path.replace('\\', '/').trimEnd('/')
}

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
    val isSystemUtilityFile: Boolean
        get() = isSystemUtilityFileName(name, isDirectory)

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
        private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif")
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
