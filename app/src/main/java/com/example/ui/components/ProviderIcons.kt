package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.AddToDrive
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Http
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.model.ProviderCategory
import com.example.model.RcloneProvider

fun iconForProvider(provider: RcloneProvider): ImageVector {
    return when (provider.id.lowercase()) {
        "drive" -> Icons.Rounded.AddToDrive
        "google photos" -> Icons.Rounded.PhotoLibrary
        "google cloud storage" -> Icons.Rounded.CloudCircle
        "dropbox", "box" -> Icons.Rounded.Inventory2
        "onedrive" -> Icons.Rounded.CloudDone
        "pcloud", "protondrive", "mega" -> Icons.Rounded.Lock
        "iclouddrive" -> Icons.Rounded.Cloud
        "s3", "b2", "azureblob", "azurefiles", "oss", "oracleobjectstorage", "swift", "qingstor" -> Icons.Rounded.Storage
        "storj", "sia" -> Icons.Rounded.Workspaces
        "sftp" -> Icons.Rounded.Terminal
        "ftp" -> Icons.AutoMirrored.Rounded.DriveFileMove
        "webdav", "seafile", "nextcloud" -> Icons.Rounded.Public
        "smb" -> Icons.Rounded.Lan
        "http" -> Icons.Rounded.Http
        "hdfs" -> Icons.Rounded.Dns
        "crypt" -> Icons.Rounded.EnhancedEncryption
        "union", "combine", "alias" -> Icons.Rounded.Layers
        "chunker", "compress", "hasher" -> Icons.Rounded.Archive
        "local" -> Icons.Rounded.FolderShared
        "memory" -> Icons.Rounded.Memory
        "internetarchive" -> Icons.Rounded.Backup
        else -> when (provider.category) {
            ProviderCategory.CLOUD_DRIVE -> Icons.Rounded.CloudQueue
            ProviderCategory.OBJECT_STORAGE -> Icons.Rounded.Storage
            ProviderCategory.NETWORK_NAS -> Icons.Rounded.Dns
            ProviderCategory.VIRTUAL_OVERLAY -> Icons.Rounded.Security
        }
    }
}
