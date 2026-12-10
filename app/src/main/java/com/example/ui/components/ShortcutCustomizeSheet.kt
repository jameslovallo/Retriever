package com.example.ui.components

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.PinnedFavorite
import com.example.model.ShortcutType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShortcutCustomizeSheet(
    currentShortcuts: List<ShortcutType>,
    pinnedFavorites: List<PinnedFavorite>,
    onUpdateShortcuts: (List<ShortcutType>) -> Unit,
    onRemovePinnedFavorite: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val ordered = currentShortcuts + ShortcutType.entries.filter { it !in currentShortcuts }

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
                TextButton(onClick = { onUpdateShortcuts(ShortcutType.DEFAULT_SHORTCUTS) }) {
                    Text("Reset")
                }
            }

            ordered.forEach { shortcut ->
                val enabled = shortcut in currentShortcuts
                val idx = currentShortcuts.indexOf(shortcut)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            val updated = if (enabled) {
                                currentShortcuts - shortcut
                            } else {
                                currentShortcuts + shortcut
                            }
                            onUpdateShortcuts(updated)
                        }
                        .testTag("customize_shortcut_${shortcut.id.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = enabled,
                            onCheckedChange = { checked ->
                                val updated = if (checked) {
                                    (currentShortcuts + shortcut).distinct()
                                } else {
                                    currentShortcuts - shortcut
                                }
                                onUpdateShortcuts(updated)
                            }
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
                        if (enabled && currentShortcuts.size > 1) {
                            IconButton(
                                enabled = idx > 0,
                                onClick = {
                                    val mutable = currentShortcuts.toMutableList()
                                    mutable.add(idx - 1, mutable.removeAt(idx))
                                    onUpdateShortcuts(mutable)
                                }
                            ) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                            }
                            IconButton(
                                enabled = idx < currentShortcuts.lastIndex,
                                onClick = {
                                    val mutable = currentShortcuts.toMutableList()
                                    mutable.add(idx + 1, mutable.removeAt(idx))
                                    onUpdateShortcuts(mutable)
                                }
                            ) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                            }
                        }
                    }
                }
            }

            if (pinnedFavorites.isNotEmpty()) {
                Spacer(Modifier.size(6.dp))
                Text(
                    text = "Pinned",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                pinnedFavorites.forEach { fav ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.size(12.dp))
                            Text(
                                text = fav.label,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onRemovePinnedFavorite(fav.id) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove favorite")
                            }
                        }
                    }
                }
            }
        }
    }
}
