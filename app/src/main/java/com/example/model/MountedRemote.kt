package com.example.model

enum class VolumeSyncStatus(val label: String) {
    MOUNTED("Mounted in Picker"),
    SYNCING("Syncing…"),
    PAUSED("Unmounted"),
    ERROR("Sync Warning")
}

data class MountedRemote(
    val id: String,
    val volumeName: String,
    val rcloneSectionName: String,
    val providerId: String,
    val providerDisplayName: String,
    val accountLabel: String,
    val isMounted: Boolean,
    val syncStatus: VolumeSyncStatus,
    val lastSyncedAt: Long,
    val createdAt: Long,
    val usedBytes: Long? = null,
    val totalBytes: Long? = null
)

data class RemoteFileItem(
    val documentId: String,
    val remoteId: String,
    val path: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val isDirectory: Boolean
)
