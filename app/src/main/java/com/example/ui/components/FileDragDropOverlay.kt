package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.files.ThumbnailManager
import com.example.model.BrowserEntry
import com.example.model.BrowserLocation
import com.example.model.PinnedFavorite
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo
import java.io.File
import kotlin.math.roundToInt

sealed interface FileDragDropTarget {
    val key: String

    data object CancelZone : FileDragDropTarget {
        override val key: String = "cancel_zone"
    }

    data class EntryFolder(
        val entry: BrowserEntry,
        val destination: BrowserLocation.Directory
    ) : FileDragDropTarget {
        override val key: String = "entry_folder:${entry.id}"
    }

    data class SidebarStorage(
        val storage: StorageVolumeInfo
    ) : FileDragDropTarget {
        override val key: String = "sidebar_storage:${storage.id}"
        val destination: BrowserLocation.Directory
            get() = BrowserLocation.Directory(storage = storage, relativePath = "")
    }

    data class SidebarFavoriteFolder(
        val favorite: PinnedFavorite,
        val destination: BrowserLocation.Directory
    ) : FileDragDropTarget {
        override val key: String = "sidebar_favorite:${favorite.id}"
    }

    data class SidebarBreadcrumb(
        val destination: BrowserLocation.Directory,
        val displayName: String
    ) : FileDragDropTarget {
        override val key: String =
            "sidebar_breadcrumb:${destination.storage.id}:${destination.relativePath}:${destination.safTrail.size}"
    }
}

data class RegisteredDropTarget(
    val target: FileDragDropTarget,
    val boundsInRoot: Rect
)

@Stable
class FileDragDropController {
    var isDragging by mutableStateOf(false)
    var draggedEntries by mutableStateOf<List<BrowserEntry>>(emptyList())
    var originLocation by mutableStateOf<BrowserLocation?>(null)
    var pointerRootPos by mutableStateOf(Offset.Zero)
    var entryOriginCentersInRoot by mutableStateOf<Map<String, Offset>>(emptyMap())
    var hoveredTarget by mutableStateOf<FileDragDropTarget?>(null)
    var springLoadProgress by mutableFloatStateOf(0f)

    val coalesceProgress = Animatable(0f)

    val visibleEntryBounds = mutableStateMapOf<String, Rect>()
    val dropTargets = mutableStateMapOf<String, RegisteredDropTarget>()
    var fileListViewportBounds by mutableStateOf<Rect?>(null)
    var sidebarViewportBounds by mutableStateOf<Rect?>(null)

    fun registerEntryBounds(entryId: String, boundsInRoot: Rect) {
        visibleEntryBounds[entryId] = boundsInRoot
    }

    fun unregisterEntryBounds(entryId: String) {
        visibleEntryBounds.remove(entryId)
    }

    fun registerDropTarget(target: FileDragDropTarget, boundsInRoot: Rect) {
        dropTargets[target.key] = RegisteredDropTarget(target, boundsInRoot)
    }

    fun unregisterDropTarget(key: String) {
        dropTargets.remove(key)
    }

    fun findHitEntryIdAtRoot(pos: Offset, entries: List<BrowserEntry>): String? {
        for (entry in entries) {
            val rect = visibleEntryBounds[entry.id] ?: continue
            if (rect.contains(pos)) {
                return entry.id
            }
        }
        return null
    }

    fun beginDrag(
        entries: List<BrowserEntry>,
        origin: BrowserLocation,
        startRootPos: Offset
    ) {
        val originMap = buildMap {
            entries.forEach { entry ->
                val center = visibleEntryBounds[entry.id]?.center ?: startRootPos
                put(entry.id, center)
            }
        }
        draggedEntries = entries
        originLocation = origin
        pointerRootPos = startRootPos
        entryOriginCentersInRoot = originMap
        hoveredTarget = null
        springLoadProgress = 0f
        isDragging = true
    }

    fun updatePointer(rootPos: Offset, isModalDrawerOpen: Boolean, isPinnedDrawer: Boolean) {
        pointerRootPos = rootPos
        hoveredTarget = resolveHoveredTarget(
            pos = rootPos,
            isModalDrawerOpen = isModalDrawerOpen,
            isPinnedDrawer = isPinnedDrawer
        )
    }

    fun endDrag() {
        isDragging = false
        draggedEntries = emptyList()
        originLocation = null
        hoveredTarget = null
        springLoadProgress = 0f
        entryOriginCentersInRoot = emptyMap()
    }

    private fun resolveHoveredTarget(
        pos: Offset,
        isModalDrawerOpen: Boolean,
        isPinnedDrawer: Boolean
    ): FileDragDropTarget? {
        val cancelTarget = dropTargets[FileDragDropTarget.CancelZone.key]
        if (cancelTarget != null && cancelTarget.boundsInRoot.contains(pos)) {
            return cancelTarget.target
        }

        val draggedIds = draggedEntries.mapTo(HashSet()) { it.id }

        if (isModalDrawerOpen || (isPinnedDrawer && sidebarViewportBounds?.contains(pos) == true)) {
            val sidebarRect = sidebarViewportBounds
            if (sidebarRect == null || sidebarRect.contains(pos)) {
                val sidebarHit = dropTargets.values.firstOrNull { reg ->
                    when (val t = reg.target) {
                        is FileDragDropTarget.SidebarStorage,
                        is FileDragDropTarget.SidebarFavoriteFolder,
                        is FileDragDropTarget.SidebarBreadcrumb -> reg.boundsInRoot.contains(pos)
                        else -> false
                    }
                }
                if (sidebarHit != null) return sidebarHit.target
            }
            if (isModalDrawerOpen) return null
        }

        val fileHit = dropTargets.values.firstOrNull { reg ->
            val t = reg.target
            t is FileDragDropTarget.EntryFolder &&
                t.entry.id !in draggedIds &&
                reg.boundsInRoot.contains(pos) &&
                canDropEntriesIntoDirectory(draggedEntries, t.destination)
        }
        return fileHit?.target
    }
}

internal fun resolveDirectoryForFolderEntry(
    entry: BrowserEntry,
    storages: List<StorageVolumeInfo>,
    currentLocation: BrowserLocation
): BrowserLocation.Directory? {
    if (!entry.isDirectory) return null
    val storage = storages.firstOrNull { it.id == entry.storageId } ?: return null
    return when (storage.kind) {
        StorageKind.SAF_TREE -> {
            val baseTrail = (currentLocation as? BrowserLocation.Directory)
                ?.takeIf { it.storage.id == storage.id }
                ?.safTrail
                .orEmpty()
            BrowserLocation.Directory(
                storage = storage,
                relativePath = entry.path,
                safTrail = baseTrail + (entry.path to entry.name)
            )
        }
        StorageKind.REMOTE -> {
            BrowserLocation.Directory(
                storage = storage,
                relativePath = entry.path.trim('/')
            )
        }
        StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
            val rootPrefix = storage.rootPath.trimEnd('/')
            val rel = entry.path.removePrefix(rootPrefix).trim('/')
            BrowserLocation.Directory(
                storage = storage,
                relativePath = rel
            )
        }
    }
}

internal fun resolveDirectoryForPinnedFavorite(
    favorite: PinnedFavorite,
    storages: List<StorageVolumeInfo>
): BrowserLocation.Directory? {
    if (!favorite.isDirectory) return null
    val storage = storages.firstOrNull { it.id == favorite.storageId } ?: return null
    return when (storage.kind) {
        StorageKind.SAF_TREE -> {
            val trail = if (favorite.relativePath.isBlank()) {
                emptyList()
            } else {
                listOf(favorite.relativePath to favorite.label)
            }
            BrowserLocation.Directory(storage, favorite.relativePath, trail)
        }
        StorageKind.REMOTE -> {
            BrowserLocation.Directory(storage, favorite.relativePath.trim('/'))
        }
        StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
            val rootPrefix = storage.rootPath.trimEnd('/')
            val rel = favorite.relativePath.removePrefix(rootPrefix).trim('/')
            BrowserLocation.Directory(storage, rel)
        }
    }
}

internal fun canDropEntriesIntoDirectory(
    entries: List<BrowserEntry>,
    destination: BrowserLocation.Directory
): Boolean {
    if (entries.isEmpty()) return false
    if (destination.storage.kind == StorageKind.SAF_TREE && !destination.storage.isLinkedSaf) {
        return false
    }
    return entries.any { canDropSingleEntryIntoDirectory(it, destination) }
}

internal fun filterDroppableEntries(
    entries: List<BrowserEntry>,
    destination: BrowserLocation.Directory
): List<BrowserEntry> = entries.filter { canDropSingleEntryIntoDirectory(it, destination) }

private fun canDropSingleEntryIntoDirectory(
    entry: BrowserEntry,
    destination: BrowserLocation.Directory
): Boolean {
    val destStorage = destination.storage
    if (destStorage.kind == StorageKind.SAF_TREE && !destStorage.isLinkedSaf) {
        return false
    }

    if (entry.storageKind != destStorage.kind || entry.storageId != destStorage.id) {
        return true
    }

    return when (destStorage.kind) {
        StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
            val destRel = destination.relativePath.trim('/')
            val destFile = if (destRel.isEmpty()) File(destStorage.rootPath) else File(destStorage.rootPath, destRel)
            val destNormalized = normalizeLocalPath(destFile)
            val entryFile = File(entry.path)
            val entryNormalized = normalizeLocalPath(entryFile)
            val entryParentNormalized = entryFile.parentFile?.let(::normalizeLocalPath)

            if (entryParentNormalized == destNormalized) return false
            if (entry.isDirectory && (destNormalized == entryNormalized || destNormalized.startsWith("$entryNormalized/"))) {
                return false
            }
            true
        }
        StorageKind.REMOTE -> {
            val destRel = destination.relativePath.trim('/')
            val entryRel = entry.path.trim('/')
            val entryParentRel = entryRel.substringBeforeLast('/', "")
            if (entryParentRel == destRel) return false
            if (entry.isDirectory && (destRel == entryRel || destRel.startsWith("$entryRel/"))) {
                return false
            }
            true
        }
        StorageKind.SAF_TREE -> {
            if (entry.isDirectory) {
                if (destination.safTrail.any { it.first == entry.path }) return false
            }
            true
        }
    }
}

private fun normalizeLocalPath(file: File): String =
    runCatching { file.canonicalPath }.getOrElse { file.absolutePath }.trimEnd('/')

internal fun calculateEdgeAutoScrollDeltaPx(
    pointerPos: Offset,
    viewportBounds: Rect?,
    edgeZonePx: Float,
    minStepPx: Float,
    maxStepPx: Float,
    topReservedPx: Float = 0f
): Float {
    val rect = viewportBounds ?: return 0f
    if (pointerPos.x < rect.left || pointerPos.x > rect.right) return 0f
    val effectiveTop = maxOf(rect.top, topReservedPx)
    if (pointerPos.y < effectiveTop || pointerPos.y > rect.bottom) return 0f

    val distFromTop = pointerPos.y - effectiveTop
    val distFromBottom = rect.bottom - pointerPos.y

    return when {
        distFromTop <= edgeZonePx -> {
            val fraction = ((edgeZonePx - distFromTop) / edgeZonePx).coerceIn(0f, 1f)
            -(minStepPx + (maxStepPx - minStepPx) * fraction)
        }
        distFromBottom <= edgeZonePx -> {
            val fraction = ((edgeZonePx - distFromBottom) / edgeZonePx).coerceIn(0f, 1f)
            minStepPx + (maxStepPx - minStepPx) * fraction
        }
        else -> 0f
    }
}

@Composable
fun DragCancelDropZone(
    isHovered: Boolean,
    modifier: Modifier = Modifier
) {
    val containerColor = if (isHovered) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val contentColor = if (isHovered) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderColor = if (isHovered) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(if (isHovered) 2.dp else 1.dp, borderColor),
        tonalElevation = if (isHovered) 4.dp else 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .heightIn(min = 48.dp)
            .testTag("drag_cancel_drop_zone")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.drag_here_to_cancel),
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (isHovered) {
                    stringResource(R.string.release_to_cancel_drag)
                } else {
                    stringResource(R.string.drag_here_to_cancel)
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

@Composable
fun DraggedGhostsOverlay(
    controller: FileDragDropController,
    rootOriginInWindow: Offset,
    currentLocation: BrowserLocation,
    showLeftEdgeHint: Boolean,
    isDrawerOpeningOnLeftEdge: Boolean,
    thumbnailManager: ThumbnailManager,
    modifier: Modifier = Modifier
) {
    if (!controller.isDragging || controller.draggedEntries.isEmpty()) return

    val density = LocalDensity.current
    val previewEntries = controller.draggedEntries.take(3)
    val count = controller.draggedEntries.size
    val progress = controller.coalesceProgress.value.coerceIn(0f, 1f)
    val clusterAnchorLocal = controller.pointerRootPos - rootOriginInWindow - Offset(
        x = with(density) { 28.dp.toPx() },
        y = with(density) { 42.dp.toPx() }
    )
    val thumbSize = 56.dp
    val thumbHalfPx = with(density) { (thumbSize / 2).toPx() }

    Box(modifier = modifier.fillMaxSize()) {
        if (showLeftEdgeHint) {
            val edgeColor = if (isDrawerOpeningOnLeftEdge) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(width = if (isDrawerOpeningOnLeftEdge) 18.dp else 10.dp, height = 160.dp)
                    .background(
                        brush = Brush.horizontalGradient(listOf(edgeColor, Color.Transparent)),
                        shape = RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp)
                    )
                    .testTag("drag_left_edge_hint")
            )
        }

        // Draw back-to-front so index 0 sits prominently on top
        for (stackIdx in previewEntries.indices.reversed()) {
            val entry = previewEntries[stackIdx]
            val originRoot = controller.entryOriginCentersInRoot[entry.id] ?: controller.pointerRootPos
            val originLocal = originRoot - rootOriginInWindow
            val stackDeltaPx = when (stackIdx) {
                0 -> Offset.Zero
                1 -> Offset(with(density) { (-9).dp.toPx() }, with(density) { (-6).dp.toPx() })
                else -> Offset(with(density) { 9.dp.toPx() }, with(density) { (-3).dp.toPx() })
            }
            val targetCenterLocal = clusterAnchorLocal + stackDeltaPx
            val currentCenterLocal = lerp(originLocal, targetCenterLocal, progress)
            val rotationDeg = when (stackIdx) {
                0 -> 0f
                1 -> -7f * progress
                else -> 6f * progress
            }
            val ghostScale = when (stackIdx) {
                0 -> 1f
                1 -> 0.94f
                else -> 0.88f
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                tonalElevation = if (stackIdx == 0) 8.dp else 3.dp,
                shadowElevation = if (stackIdx == 0) 10.dp else 4.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    width = if (stackIdx == 0) 1.5.dp else 1.dp,
                    color = if (stackIdx == 0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                ),
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (currentCenterLocal.x - thumbHalfPx).roundToInt(),
                            (currentCenterLocal.y - thumbHalfPx).roundToInt()
                        )
                    }
                    .graphicsLayer {
                        rotationZ = rotationDeg
                        scaleX = ghostScale
                        scaleY = ghostScale
                        alpha = if (stackIdx == 0) 0.96f else 0.85f
                    }
                    .then(if (stackIdx == 0) Modifier.testTag("drag_ghost_cluster") else Modifier)
            ) {
                Box(modifier = Modifier.padding(4.dp)) {
                    FileThumbnailBox(
                        entry = entry,
                        thumbnailManager = thumbnailManager,
                        size = thumbSize,
                        isSelected = true
                    )
                }
            }
        }

        // Item count badge anchored to front card's top-right
        val badgeOffset = clusterAnchorLocal + Offset(
            x = with(density) { 22.dp.toPx() },
            y = with(density) { (-38).dp.toPx() }
        )
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shadowElevation = 6.dp,
            modifier = Modifier
                .offset { IntOffset(badgeOffset.x.roundToInt(), badgeOffset.y.roundToInt()) }
                .heightIn(min = 24.dp)
                .widthIn(min = 24.dp)
                .semantics(mergeDescendants = true) {}
                .testTag("drag_item_count_badge")
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        val hintText = resolveDragStatusLabel(
            controller = controller,
            currentLocation = currentLocation
        )
        if (hintText != null) {
            val pillOffset = clusterAnchorLocal + Offset(
                x = with(density) { (-36).dp.toPx() },
                y = with(density) { 38.dp.toPx() }
            )
            val isCancel = controller.hoveredTarget is FileDragDropTarget.CancelZone
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isCancel) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                contentColor = if (isCancel) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                },
                shadowElevation = 4.dp,
                modifier = Modifier
                    .offset { IntOffset(pillOffset.x.roundToInt(), pillOffset.y.roundToInt()) }
                    .widthIn(max = 200.dp)
                    .semantics(mergeDescendants = true) {}
                    .testTag("drag_target_status_pill")
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (isCancel) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.DriveFileMove,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = hintText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (controller.springLoadProgress > 0f && !isCancel) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 3.dp)
                                .height(2.dp)
                                .background(
                                    MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.2f),
                                    CircleShape
                                )
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(controller.springLoadProgress.coerceIn(0f, 1f))
                                    .height(2.dp)
                                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun resolveDragStatusLabel(
    controller: FileDragDropController,
    currentLocation: BrowserLocation
): String? {
    return when (val target = controller.hoveredTarget) {
        is FileDragDropTarget.CancelZone -> stringResource(R.string.release_to_cancel_drag)
        is FileDragDropTarget.EntryFolder -> "Move to ${target.entry.name}"
        is FileDragDropTarget.SidebarStorage -> "Open ${target.storage.name}"
        is FileDragDropTarget.SidebarFavoriteFolder -> "Open ${target.favorite.label}"
        is FileDragDropTarget.SidebarBreadcrumb -> "Open ${target.displayName}"
        null -> {
            val curDir = currentLocation as? BrowserLocation.Directory
            val originDir = controller.originLocation as? BrowserLocation.Directory
            if (curDir != null && curDir != originDir &&
                canDropEntriesIntoDirectory(controller.draggedEntries, curDir)
            ) {
                val destName = curDir.safTrail.lastOrNull()?.second
                    ?: curDir.relativePath.trim('/').substringAfterLast('/').ifEmpty { curDir.storage.name }
                "Drop in $destName"
            } else {
                null
            }
        }
    }
}

suspend fun animateGhostCoalesce(animatable: Animatable<Float, *>) {
    animatable.snapTo(0f)
    animatable.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
    )
}
