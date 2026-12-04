package com.example.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.files.FileBrowserRepository
import com.example.files.ThumbnailManager
import com.example.model.BrowserEntry
import com.example.model.RcloneProviderCatalog
import com.example.model.ShortcutType
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo
import com.example.ui.theme.RoverExpressiveMotion
import java.text.DateFormat
import java.util.Date

@Composable
fun shortcutIcon(shortcut: ShortcutType): ImageVector = when (shortcut) {
    ShortcutType.DOCUMENTS -> Icons.Rounded.Description
    ShortcutType.DOWNLOADS -> Icons.Rounded.Download
    ShortcutType.IMAGES -> Icons.Rounded.Image
    ShortcutType.VIDEOS -> Icons.Rounded.Movie
    ShortcutType.AUDIO -> Icons.Rounded.AudioFile
    ShortcutType.ARCHIVES -> ImageVector.vectorResource(R.drawable.folder_zip_24)
    ShortcutType.RECENT -> Icons.Rounded.History
}

@Composable
fun shortcutContainerColor(shortcut: ShortcutType): Color = when (shortcut) {
    ShortcutType.DOCUMENTS,
    ShortcutType.VIDEOS -> MaterialTheme.colorScheme.primaryContainer
    ShortcutType.DOWNLOADS,
    ShortcutType.AUDIO -> MaterialTheme.colorScheme.secondaryContainer
    ShortcutType.IMAGES,
    ShortcutType.ARCHIVES -> MaterialTheme.colorScheme.tertiaryContainer
    ShortcutType.RECENT -> MaterialTheme.colorScheme.surfaceContainerHighest
}

@Composable
fun shortcutContentColor(shortcut: ShortcutType): Color = when (shortcut) {
    ShortcutType.DOCUMENTS,
    ShortcutType.VIDEOS -> MaterialTheme.colorScheme.onPrimaryContainer
    ShortcutType.DOWNLOADS,
    ShortcutType.AUDIO -> MaterialTheme.colorScheme.onSecondaryContainer
    ShortcutType.IMAGES,
    ShortcutType.ARCHIVES -> MaterialTheme.colorScheme.onTertiaryContainer
    ShortcutType.RECENT -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun storageIcon(storage: StorageVolumeInfo): ImageVector = when (storage.kind) {
    StorageKind.INTERNAL -> Icons.Rounded.PhoneAndroid
    StorageKind.EXTERNAL -> Icons.Rounded.SdStorage
    StorageKind.SAF_TREE -> Icons.Rounded.CloudQueue
    StorageKind.REMOTE -> Icons.Rounded.CloudQueue
}

@Composable
fun StorageIcon(
    storage: StorageVolumeInfo,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val provider = storage.providerId
        ?.takeIf { storage.kind == StorageKind.REMOTE }
        ?.let { RcloneProviderCatalog.findById(it) }
    if (provider != null) {
        ProviderIcon(provider = provider, tint = tint, modifier = modifier)
    } else {
        Icon(
            imageVector = storageIcon(storage),
            contentDescription = null,
            tint = tint,
            modifier = modifier
        )
    }
}

val ThumbnailBorderActiveKey = SemanticsPropertyKey<Boolean>("ThumbnailBorderActive")
val ThumbnailContainerSurfaceKey = SemanticsPropertyKey<Boolean>("ThumbnailContainerSurface")

@Composable
fun FileThumbnailBox(
    entry: BrowserEntry,
    thumbnailManager: ThumbnailManager,
    size: Dp? = 46.dp,
    isSelected: Boolean = false,
    isActiveOrHovered: Boolean = false,
    modifier: Modifier = Modifier
) {
    val thumb by produceState<ImageBitmap?>(
        initialValue = thumbnailManager.getMemoryCached(entry),
        key1 = entry.id,
        key2 = entry.lastModifiedMs
    ) {
        if (value == null && entry.supportsThumbnail) {
            value = thumbnailManager.loadThumbnail(entry, targetPx = if (size == null) 280 else 220)
        }
    }

    val loaded = thumb
    val borderColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isActiveOrHovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
        else -> null
    }
    val sizedModifier = if (size != null) {
        modifier.size(size)
    } else {
        modifier
            .fillMaxWidth()
            .aspectRatio(1f)
    }

    BoxWithConstraints(
        modifier = sizedModifier.semantics {
            set(ThumbnailBorderActiveKey, borderColor != null)
            set(ThumbnailContainerSurfaceKey, true)
        }
    ) {
        val effectiveSize = size ?: maxWidth.coerceAtLeast(48.dp)
        val targetCornerRadius = if (isSelected || isActiveOrHovered) {
            (effectiveSize * 0.40f).coerceAtMost(effectiveSize * 0.5f)
        } else {
            effectiveSize * (1f / 3f)
        }
        val containerCornerRadius by animateDpAsState(
            targetValue = targetCornerRadius,
            animationSpec = RoverExpressiveMotion.cornerMorphSpring,
            label = "thumbnail_corner_morph"
        )
        val shape = RoundedCornerShape(containerCornerRadius)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .then(
                    if (borderColor != null) {
                        Modifier.border(
                            width = 2.dp,
                            color = borderColor,
                            shape = shape
                        )
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            if (loaded != null) {
                Image(
                    bitmap = loaded,
                    contentDescription = entry.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(shape)
                )
                if (entry.mimeType.startsWith("video/")) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.56f),
                        shape = CircleShape,
                        modifier = Modifier.size((effectiveSize * 0.36f).coerceIn(18.dp, 36.dp))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.padding(2.dp)
                            )
                        }
                    }
                }
            } else {
                val (icon, tint) = fallbackFileIconAndTint(entry)
                Icon(
                    imageVector = icon,
                    contentDescription = entry.name,
                    tint = tint,
                    modifier = Modifier.size(
                        (effectiveSize * 0.56f).coerceIn(18.dp, 82.dp)
                    )
                )
            }
        }

        if (isSelected) {
            val badgeSize = (effectiveSize * 0.30f).coerceIn(18.dp, 24.dp)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = CircleShape,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 3.dp, y = (-3).dp)
                    .size(badgeSize)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun fallbackFileIconAndTint(entry: BrowserEntry): Pair<ImageVector, Color> {
    if (entry.isDirectory) {
        return Icons.Rounded.Folder to MaterialTheme.colorScheme.primary
    }
    val mime = entry.mimeType.lowercase()
    val ext = entry.extension.lowercase()
    return when {
        mime.startsWith("image/") -> Icons.Rounded.Image to MaterialTheme.colorScheme.onSurfaceVariant
        mime.startsWith("video/") -> Icons.Rounded.Movie to MaterialTheme.colorScheme.onSurfaceVariant
        mime.startsWith("audio/") -> Icons.Rounded.AudioFile to MaterialTheme.colorScheme.secondary
        mime == "application/pdf" || ext == "pdf" -> Icons.Rounded.PictureAsPdf to MaterialTheme.colorScheme.error
        entry.isZipArchive || ext in setOf("tar", "gz", "7z", "rar") -> Icons.Rounded.FolderZip to MaterialTheme.colorScheme.tertiary
        mime.startsWith("text/") || ext in setOf("doc", "docx", "txt", "md", "csv") ->
            Icons.Rounded.Description to MaterialTheme.colorScheme.primary
        else -> Icons.AutoMirrored.Rounded.InsertDriveFile to MaterialTheme.colorScheme.onSurfaceVariant
    }
}

fun formatCompactMeta(entry: BrowserEntry): String {
    return if (entry.isDirectory) {
        entry.childCount?.let { "$it" } ?: "Folder"
    } else {
        FileBrowserRepository.formatCompactBytes(entry.sizeBytes)
    }
}

private const val BYTES_PER_GB = 1024.0 * 1024.0 * 1024.0

fun computeStorageUsageFraction(storage: StorageVolumeInfo): Float? {
    if (!storage.isLinkedSaf) return null
    val used = storage.usedBytes?.coerceAtLeast(0L)
    val free = storage.freeBytes?.coerceAtLeast(0L)
    val total = storage.totalBytes?.takeIf { it > 0L }
        ?: if (used != null && free != null && (used + free) > 0L) used + free else null
    if (total == null || total <= 0L) return null
    val resolvedUsed = used ?: free?.let { (total - it).coerceAtLeast(0L) } ?: return null
    return (resolvedUsed.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
}

fun formatStorageCompactGb(storage: StorageVolumeInfo): String? {
    if (!storage.isLinkedSaf) return null
    val used = storage.usedBytes?.coerceAtLeast(0L)
    val free = storage.freeBytes?.coerceAtLeast(0L)
    val total = storage.totalBytes?.takeIf { it > 0L }
        ?: if (used != null && free != null && (used + free) > 0L) used + free else null
    if (total == null || total <= 0L) return null
    val resolvedUsed = used ?: free?.let { (total - it).coerceAtLeast(0L) } ?: return null
    val usedGb = kotlin.math.round(resolvedUsed.toDouble() / BYTES_PER_GB).toLong()
    val totalGb = kotlin.math.round(total.toDouble() / BYTES_PER_GB).toLong()
    return "${usedGb}/${totalGb} GB"
}

fun formatStorageUsageLine(storage: StorageVolumeInfo): String? {
    if (!storage.isLinkedSaf) return "Tap to link folder"
    val used = storage.usedBytes
    val free = storage.freeBytes
    return if (used != null && free != null) {
        "${FileBrowserRepository.formatCompactBytes(used)} used • ${FileBrowserRepository.formatCompactBytes(free)} free"
    } else {
        null
    }
}

fun formatShortDate(ms: Long): String {
    if (ms <= 0L) return ""
    return DateFormat.getDateInstance(DateFormat.SHORT).format(Date(ms))
}
