package com.example.ui.components

import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.HomeFavorite
import com.example.model.PinnedFavorite
import com.example.model.ShortcutType
import com.example.model.orderedHomeFavorites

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
    val activeFavorites = orderedHomeFavorites(currentShortcuts, pinnedFavorites, favoriteOrder)
    val activeFavoritesByKey = activeFavorites.associateBy { it.orderKey }
    var orderedFavoriteKeys by remember {
        mutableStateOf(activeFavorites.map { it.orderKey })
    }
    var draggedFavoriteKey by remember { mutableStateOf<String?>(null) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    val favoriteHeights = remember { mutableStateMapOf<String, Float>() }

    LaunchedEffect(currentShortcuts, pinnedFavorites, favoriteOrder) {
        orderedFavoriteKeys = activeFavorites.map { it.orderKey }
    }

    val orderedActiveFavorites = orderedFavoriteKeys.mapNotNull(activeFavoritesByKey::get)
    val inactiveShortcuts = ShortcutType.entries.filter { it !in currentShortcuts }

    fun updateShortcut(shortcut: ShortcutType, enabled: Boolean) {
        val updatedShortcuts = if (enabled) {
            (currentShortcuts + shortcut).distinct()
        } else {
            currentShortcuts - shortcut
        }
        val shortcutKey = HomeFavorite.Preset(shortcut).orderKey
        val updatedOrder = if (enabled) {
            (orderedFavoriteKeys + shortcutKey).distinct()
        } else {
            orderedFavoriteKeys.filterNot { it == shortcutKey }
        }
        orderedFavoriteKeys = updatedOrder
        onUpdateShortcuts(updatedShortcuts)
        onUpdateFavoriteOrder(updatedOrder)
    }

    fun moveFavorite(key: String, delta: Int, persist: Boolean = true) {
        val fromIndex = orderedFavoriteKeys.indexOf(key)
        val toIndex = fromIndex + delta
        if (fromIndex < 0 || toIndex !in orderedFavoriteKeys.indices) return
        val updated = orderedFavoriteKeys.toMutableList().apply {
            add(toIndex, removeAt(fromIndex))
        }
        orderedFavoriteKeys = updated
        if (persist) onUpdateFavoriteOrder(updated)
    }

    fun finishDrag() {
        draggedFavoriteKey = null
        dragOffsetPx = 0f
        onUpdateFavoriteOrder(orderedFavoriteKeys)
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Favorites", style = MaterialTheme.typography.titleLarge)
                TextButton(
                    onClick = {
                        val pinnedOrder = orderedActiveFavorites
                            .filterIsInstance<HomeFavorite.Pinned>()
                            .map { it.orderKey }
                        val resetOrder = ShortcutType.DEFAULT_SHORTCUTS
                            .map { HomeFavorite.Preset(it).orderKey } + pinnedOrder
                        orderedFavoriteKeys = resetOrder
                        onUpdateShortcuts(ShortcutType.DEFAULT_SHORTCUTS)
                        onUpdateFavoriteOrder(resetOrder)
                    }
                ) {
                    Text("Reset")
                }
            }

            orderedActiveFavorites.forEach { favorite ->
                key(favorite.orderKey) {
                    val preset = favorite as? HomeFavorite.Preset
                    val pinned = favorite as? HomeFavorite.Pinned
                    val shortcut = preset?.shortcut
                    val fav = pinned?.favorite
                    val favoriteKey = favorite.orderKey
                    val idx = orderedFavoriteKeys.indexOf(favoriteKey)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .onSizeChanged { favoriteHeights[favoriteKey] = it.height.toFloat() }
                            .graphicsLayer {
                                translationY = if (draggedFavoriteKey == favoriteKey) dragOffsetPx else 0f
                            }
                            .then(
                                if (shortcut != null) {
                                    Modifier.clickable { updateShortcut(shortcut, false) }
                                } else {
                                    Modifier
                                }
                            )
                            .testTag(
                                if (shortcut != null) {
                                    "customize_shortcut_${shortcut.id.lowercase()}"
                                } else {
                                    "customize_pinned_favorite_${fav?.id}"
                                }
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (shortcut != null) {
                                Checkbox(
                                    checked = true,
                                    onCheckedChange = { checked -> updateShortcut(shortcut, checked) }
                                )
                                Icon(
                                    imageVector = shortcutIcon(shortcut),
                                    contentDescription = null,
                                    tint = shortcutContentColor(shortcut),
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(start = 14.dp)
                                        .size(20.dp)
                                )
                            }
                            Spacer(Modifier.size(12.dp))
                            Text(
                                text = shortcut?.label ?: fav?.label.orEmpty(),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            if (orderedActiveFavorites.size > 1) {
                                if (supportsTouch) {
                                    Icon(
                                        imageVector = Icons.Rounded.DragIndicator,
                                        contentDescription = "Reorder favorite",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .pointerInput(favoriteKey) {
                                                detectDragGestures(
                                                    onDragStart = {
                                                        draggedFavoriteKey = favoriteKey
                                                        dragOffsetPx = 0f
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        dragOffsetPx += dragAmount.y
                                                        val rowHeight = favoriteHeights[favoriteKey]
                                                            ?: 56.dp.toPx()
                                                        while (
                                                            dragOffsetPx > rowHeight / 2f &&
                                                            orderedFavoriteKeys.indexOf(favoriteKey) <
                                                            orderedFavoriteKeys.lastIndex
                                                        ) {
                                                            moveFavorite(favoriteKey, 1, persist = false)
                                                            dragOffsetPx -= rowHeight
                                                        }
                                                        while (
                                                            dragOffsetPx < -rowHeight / 2f &&
                                                            orderedFavoriteKeys.indexOf(favoriteKey) > 0
                                                        ) {
                                                            moveFavorite(favoriteKey, -1, persist = false)
                                                            dragOffsetPx += rowHeight
                                                        }
                                                    },
                                                    onDragEnd = ::finishDrag,
                                                    onDragCancel = ::finishDrag
                                                )
                                            }
                                    )
                                } else {
                                    IconButton(
                                        enabled = idx > 0,
                                        onClick = { moveFavorite(favoriteKey, -1) }
                                    ) {
                                        Icon(
                                            Icons.Rounded.ArrowUpward,
                                            contentDescription = "Move up"
                                        )
                                    }
                                    IconButton(
                                        enabled = idx < orderedFavoriteKeys.lastIndex,
                                        onClick = { moveFavorite(favoriteKey, 1) }
                                    ) {
                                        Icon(
                                            Icons.Rounded.ArrowDownward,
                                            contentDescription = "Move down"
                                        )
                                    }
                                }
                            }
                            if (fav != null) {
                                IconButton(onClick = {
                                    orderedFavoriteKeys = orderedFavoriteKeys.filterNot {
                                        it == favoriteKey
                                    }
                                    onUpdateFavoriteOrder(orderedFavoriteKeys)
                                    onRemovePinnedFavorite(fav.id)
                                }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove favorite")
                                }
                            }
                        }
                    }
                }
            }

            inactiveShortcuts.forEach { shortcut ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { updateShortcut(shortcut, true) }
                        .testTag("customize_shortcut_${shortcut.id.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = false,
                            onCheckedChange = { checked -> updateShortcut(shortcut, checked) }
                        )
                        Icon(
                            imageVector = shortcutIcon(shortcut),
                            contentDescription = null,
                            tint = shortcutContentColor(shortcut),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.size(12.dp))
                        Text(
                            text = shortcut.label,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
