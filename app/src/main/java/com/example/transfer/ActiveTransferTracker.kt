package com.example.transfer

import com.example.model.BrowserEntry
import com.example.model.BrowserLocation
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

data class ActiveTransferInfo(
    val id: String,
    val workId: UUID,
    val entries: List<BrowserEntry>,
    val currentEntryIndex: Int = 0,
    val completedCount: Int = 0,
    val totalCount: Int = entries.size,
    val originStorage: StorageVolumeInfo,
    val originSubfolder: String,
    val destination: BrowserLocation.Directory,
    val isMove: Boolean,
    val archiveName: String? = null
) {
    val isArchive: Boolean
        get() = !archiveName.isNullOrBlank()

    val primaryLabel: String
        get() {
            archiveName?.takeIf { it.isNotBlank() }?.let { return it }
            if (entries.isEmpty()) return ""
            val safeIndex = currentEntryIndex.coerceIn(0, entries.lastIndex)
            val current = entries[safeIndex]
            val remaining = (entries.size - 1).coerceAtLeast(0)
            return if (remaining == 0) {
                current.name
            } else {
                "${current.name} (+$remaining)"
            }
        }

    val progressFraction: Float?
        get() = if (totalCount > 0 && completedCount > 0) {
            (completedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }

    val originLabel: String
        get() = formatTransferEndpointLabel(originStorage.name, originSubfolder)

    val destinationLabel: String
        get() = formatTransferEndpointLabel(
            storageName = destination.storage.name,
            subfolder = resolveDirectorySubfolder(destination)
        )
}

class ActiveTransferTracker {
    private val _transfers = MutableStateFlow<List<ActiveTransferInfo>>(emptyList())
    val transfers: StateFlow<List<ActiveTransferInfo>> = _transfers.asStateFlow()

    fun register(info: ActiveTransferInfo) {
        _transfers.update { current ->
            current.filterNot { it.workId == info.workId || it.id == info.id } + info
        }
    }

    fun updateProgress(
        workId: UUID,
        completed: Int,
        total: Int,
        currentEntryIndex: Int
    ) {
        _transfers.update { current ->
            current.map { item ->
                if (item.workId == workId) {
                    val safeTotal = total.coerceAtLeast(item.entries.size).coerceAtLeast(1)
                    val safeIndex = if (item.entries.isEmpty()) {
                        0
                    } else {
                        currentEntryIndex.coerceIn(0, item.entries.lastIndex)
                    }
                    item.copy(
                        completedCount = completed.coerceIn(0, safeTotal),
                        totalCount = safeTotal,
                        currentEntryIndex = safeIndex
                    )
                } else {
                    item
                }
            }
        }
    }

    fun remove(workId: UUID) {
        _transfers.update { current ->
            current.filterNot { it.workId == workId }
        }
    }

    fun findById(transferId: String): ActiveTransferInfo? =
        _transfers.value.firstOrNull { it.id == transferId }

    fun clear() {
        _transfers.value = emptyList()
    }
}

fun formatTransferEndpointLabel(storageName: String, subfolder: String): String {
    val cleanSubfolder = subfolder.replace('\\', '/').trim().trim('/')
    return if (cleanSubfolder.isEmpty()) {
        storageName
    } else {
        "$storageName/$cleanSubfolder"
    }
}

fun resolveDirectorySubfolder(directory: BrowserLocation.Directory): String =
    when (directory.storage.kind) {
        StorageKind.SAF_TREE -> directory.safTrail.joinToString("/") { it.second }.trim('/')
        StorageKind.INTERNAL, StorageKind.EXTERNAL, StorageKind.REMOTE ->
            directory.relativePath.replace('\\', '/').trim('/')
    }

fun resolveOriginStorageAndSubfolder(
    entry: BrowserEntry,
    storages: List<StorageVolumeInfo>,
    currentLocation: BrowserLocation
): Pair<StorageVolumeInfo, String> {
    val storage = storages.firstOrNull { it.id == entry.storageId } ?: StorageVolumeInfo(
        id = entry.storageId,
        name = when (entry.storageKind) {
            StorageKind.INTERNAL -> "Internal storage"
            StorageKind.EXTERNAL -> "SD Card"
            StorageKind.REMOTE -> entry.remoteId ?: "Remote"
            StorageKind.SAF_TREE -> "Google Drive"
        },
        kind = entry.storageKind,
        remoteId = entry.remoteId,
        treeUri = entry.treeUri
    )

    val subfolder = when (entry.storageKind) {
        StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
            val normalizedEntry = entry.path.replace('\\', '/').trimEnd('/')
            val parentPath = normalizedEntry.substringBeforeLast('/', "")
            val root = storage.rootPath.replace('\\', '/').trimEnd('/')
            when {
                root.isNotEmpty() && parentPath == root -> ""
                root.isNotEmpty() && parentPath.startsWith("$root/") ->
                    parentPath.removePrefix("$root/").trim('/')
                root.isEmpty() && parentPath.isNotEmpty() && !parentPath.startsWith("/") ->
                    parentPath.trim('/')
                parentPath.isEmpty() -> ""
                else -> ""
            }
        }
        StorageKind.REMOTE -> {
            entry.path.replace('\\', '/').trim('/').substringBeforeLast('/', "")
        }
        StorageKind.SAF_TREE -> {
            if (currentLocation is BrowserLocation.Directory &&
                currentLocation.storage.id == entry.storageId &&
                currentLocation.safTrail.isNotEmpty()
            ) {
                resolveDirectorySubfolder(currentLocation)
            } else {
                val normalized = entry.path.replace('\\', '/').trim('/')
                if ('/' in normalized) normalized.substringBeforeLast('/', "") else ""
            }
        }
    }
    return storage to subfolder
}
