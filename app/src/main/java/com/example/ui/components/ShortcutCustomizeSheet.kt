package com.example.ui.components

import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.model.HomeFavorite
import com.example.model.PinnedFavorite
import com.example.model.ShortcutType
import com.example.model.orderedHomeFavorites

private val FavoriteRowShape = RoundedCornerShape(16.dp)
private val FavoriteRowHeight = 60.dp
private val FavoriteRowSpacing = 10.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShortcutCustomizeSheet(
    currentShortcuts: List<ShortcutType>,
    pinnedFavorites: List<PinnedFavorite>,
    favoriteOrder: List<String>,
    onUpdateShortcuts: (List<ShortcutType>) -> Unit,
    onUpdateFavoriteOrder: (List<String>) -> Unit,
    onRemovePinnedFavorite: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val supportsTouch = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
    }
    val rowStepPx = with(LocalDensity.current) {
        (FavoriteRowHeight + FavoriteRowSpacing).toPx()
    }

    val activeFavorites = orderedHomeFavorites(currentShortcuts, pinnedFavorites, favoriteOrder)
    val activeFavoritesByKey = activeFavorites.associateBy { it.orderKey }

    var orderedKeys by remember { mutableStateOf(activeFavorites.map { it.orderKey }) }
    var draggedKey by remember { mutableStateOf<String?>(null) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var dragStartKeys by remember { mutableStateOf<List<String>?>(null) }

    LaunchedEffect(currentShortcuts, pinnedFavorites, favoriteOrder) {
        if (draggedKey == null) {
            orderedKeys = activeFavorites.map { it.orderKey }
        }
    }

    val orderedActiveFavorites = orderedKeys.mapNotNull(activeFavoritesByKey::get)
    val inactiveShortcuts = ShortcutType.entries.filter { it !in currentShortcuts }

    fun updateShortcut(shortcut: ShortcutType, enabled: Boolean) {
        val shortcutKey = HomeFavorite.Preset(shortcut).orderKey
        val updatedShortcuts = if (enabled) {
            (currentShortcuts + shortcut).distinct()
        } else {
            currentShortcuts - shortcut
        }
        val updatedOrder = if (enabled) {
            (orderedKeys + shortcutKey).distinct()
        } else {
            orderedKeys - shortcutKey
        }
        orderedKeys = updatedOrder
        onUpdateShortcuts(updatedShortcuts)
        onUpdateFavoriteOrder(updatedOrder)
    }

    fun moveFavorite(key: String, delta: Int, persist: Boolean = true) {
        val fromIndex = orderedKeys.indexOf(key)
        val toIndex = fromIndex + delta
        if (fromIndex < 0 || toIndex !in orderedKeys.indices) return
        val updated = orderedKeys.toMutableList().apply {
            add(toIndex, removeAt(fromIndex))
        }
        orderedKeys = updated
        if (persist) onUpdateFavoriteOrder(updated)
    }

    fun startDrag(key: String) {
        draggedKey = key
        dragOffsetPx = 0f
        dragStartKeys = orderedKeys
    }

    fun dragBy(key: String, deltaY: Float) {
        if (draggedKey != key) return
        dragOffsetPx += deltaY
        while (
            dragOffsetPx > rowStepPx / 2f &&
            orderedKeys.indexOf(key) < orderedKeys.lastIndex
        ) {
            moveFavorite(key, 1, persist = false)
            dragOffsetPx -= rowStepPx
        }
        while (
            dragOffsetPx < -rowStepPx / 2f &&
            orderedKeys.indexOf(key) > 0
        ) {
            moveFavorite(key, -1, persist = false)
            dragOffsetPx += rowStepPx
        }
    }

    fun finishDrag(cancel: Boolean) {
        if (draggedKey == null) return
        val startKeys = dragStartKeys
        if (cancel && startKeys != null) {
            orderedKeys = startKeys
        }
        val changed = orderedKeys != startKeys
        draggedKey = null
        dragOffsetPx = 0f
        dragStartKeys = null
        if (!cancel && changed) {
            onUpdateFavoriteOrder(orderedKeys)
        }
    }

    fun resetFavorites() {
        val pinnedKeys = orderedActiveFavorites
            .filterIsInstance<HomeFavorite.Pinned>()
            .map { it.orderKey }
        val resetOrder = ShortcutType.DEFAULT_SHORTCUTS
            .map { HomeFavorite.Preset(it).orderKey } + pinnedKeys
        orderedKeys = resetOrder
        onUpdateShortcuts(ShortcutType.DEFAULT_SHORTCUTS)
        onUpdateFavoriteOrder(resetOrder)
    }

    fun removePinnedFavorite(favorite: HomeFavorite.Pinned) {
        orderedKeys = orderedKeys - favorite.orderKey
        onRemovePinnedFavorite(favorite.favorite.id)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(FavoriteRowSpacing)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Favorites", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = { resetFavorites() }) {
                    Text("Reset")
                }
            }

            orderedActiveFavorites.forEach { favorite ->
                key(favorite.orderKey) {
                    ActiveFavoriteRow(
                        favorite = favorite,
                        supportsTouch = supportsTouch,
                        canReorder = orderedActiveFavorites.size > 1,
                        canMoveUp = orderedKeys.indexOf(favorite.orderKey) > 0,
                        canMoveDown = orderedKeys.indexOf(favorite.orderKey) < orderedKeys.lastIndex,
                        isDragging = draggedKey == favorite.orderKey,
                        dragOffsetPx = if (draggedKey == favorite.orderKey) dragOffsetPx else 0f,
                        onToggleShortcut = { enabled ->
                            (favorite as? HomeFavorite.Preset)?.let { preset ->
                                updateShortcut(preset.shortcut, enabled)
                            }
                        },
                        onMoveUp = { moveFavorite(favorite.orderKey, -1) },
                        onMoveDown = { moveFavorite(favorite.orderKey, 1) },
                        onDragStart = { startDrag(favorite.orderKey) },
                        onDrag = { deltaY -> dragBy(favorite.orderKey, deltaY) },
                        onDragEnd = { finishDrag(cancel = false) },
                        onDragCancel = { finishDrag(cancel = true) },
                        onRemove = {
                            if (favorite is HomeFavorite.Pinned) removePinnedFavorite(favorite)
                        }
                    )
                }
            }

            inactiveShortcuts.forEach { shortcut ->
                key(shortcut.id) {
                    InactiveShortcutRow(
                        shortcut = shortcut,
                        onEnable = { updateShortcut(shortcut, true) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveFavoriteRow(
    favorite: HomeFavorite,
    supportsTouch: Boolean,
    canReorder: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    isDragging: Boolean,
    dragOffsetPx: Float,
    onToggleShortcut: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onRemove: () -> Unit
) {
    when (favorite) {
        is HomeFavorite.Preset -> FavoriteRow(
            icon = shortcutIcon(favorite.shortcut),
            iconTint = shortcutContentColor(favorite.shortcut),
            label = favorite.shortcut.label,
            checked = true,
            onCheckedChange = onToggleShortcut,
            onClick = { onToggleShortcut(false) },
            modifier = Modifier
                .testTag("customize_shortcut_${favorite.shortcut.id.lowercase()}")
                .dragVisual(isDragging, dragOffsetPx),
            trailing = {
                if (canReorder) {
                    FavoriteReorderControls(
                        favoriteKey = favorite.orderKey,
                        supportsTouch = supportsTouch,
                        canMoveUp = canMoveUp,
                        canMoveDown = canMoveDown,
                        onMoveUp = onMoveUp,
                        onMoveDown = onMoveDown,
                        onDragStart = onDragStart,
                        onDrag = onDrag,
                        onDragEnd = onDragEnd,
                        onDragCancel = onDragCancel
                    )
                }
            }
        )

        is HomeFavorite.Pinned -> FavoriteRow(
            icon = Icons.Rounded.Folder,
            iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
            label = favorite.favorite.label,
            modifier = Modifier
                .testTag("customize_pinned_favorite_${favorite.favorite.id}")
                .dragVisual(isDragging, dragOffsetPx),
            trailing = {
                if (canReorder) {
                    FavoriteReorderControls(
                        favoriteKey = favorite.orderKey,
                        supportsTouch = supportsTouch,
                        canMoveUp = canMoveUp,
                        canMoveDown = canMoveDown,
                        onMoveUp = onMoveUp,
                        onMoveDown = onMoveDown,
                        onDragStart = onDragStart,
                        onDrag = onDrag,
                        onDragEnd = onDragEnd,
                        onDragCancel = onDragCancel
                    )
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Rounded.Close, contentDescription = "Remove favorite")
                }
            }
        )
    }
}

@Composable
private fun InactiveShortcutRow(
    shortcut: ShortcutType,
    onEnable: () -> Unit
) {
    FavoriteRow(
        icon = shortcutIcon(shortcut),
        iconTint = shortcutContentColor(shortcut),
        label = shortcut.label,
        checked = false,
        onCheckedChange = { onEnable() },
        onClick = onEnable,
        modifier = Modifier.testTag("customize_shortcut_${shortcut.id.lowercase()}")
    )
}

@Composable
private fun FavoriteRow(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    modifier: Modifier = Modifier,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {}
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = FavoriteRowShape,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(FavoriteRowHeight)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (checked != null) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = { onCheckedChange?.invoke(it) }
                )
            } else {
                Spacer(Modifier.width(48.dp))
            }
            val clickAction = onClick
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(
                        if (clickAction != null) {
                            Modifier.clickable(onClick = clickAction)
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            trailing()
        }
    }
}

@Composable
private fun FavoriteReorderControls(
    favoriteKey: String,
    supportsTouch: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    if (supportsTouch) {
        val currentOnDragStart by rememberUpdatedState(onDragStart)
        val currentOnDrag by rememberUpdatedState(onDrag)
        val currentOnDragEnd by rememberUpdatedState(onDragEnd)
        val currentOnDragCancel by rememberUpdatedState(onDragCancel)
        Box(
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = "Reorder favorite" }
                .pointerInput(favoriteKey) {
                    detectDragGestures(
                        onDragStart = { currentOnDragStart() },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            currentOnDrag(dragAmount.y)
                        },
                        onDragEnd = { currentOnDragEnd() },
                        onDragCancel = { currentOnDragCancel() }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.DragIndicator,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        IconButton(enabled = canMoveUp, onClick = onMoveUp) {
            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
        }
        IconButton(enabled = canMoveDown, onClick = onMoveDown) {
            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
        }
    }
}

private fun Modifier.dragVisual(isDragging: Boolean, dragOffsetPx: Float): Modifier =
    zIndex(if (isDragging) 1f else 0f).graphicsLayer {
        translationY = if (isDragging) dragOffsetPx else 0f
    }
