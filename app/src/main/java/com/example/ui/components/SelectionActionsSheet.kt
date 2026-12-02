package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.files.FileBrowserRepository
import com.example.model.BrowserEntry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectionActionsSheet(
    selectedEntries: List<BrowserEntry>,
    isSingleFavorited: Boolean,
    isSingleHidden: Boolean,
    onToggleFavorite: () -> Unit,
    onToggleHidden: () -> Unit,
    onShare: () -> Unit,
    onOpenWith: () -> Unit,
    onRenameSingle: () -> Unit,
    onBatchRename: () -> Unit,
    onCompress: () -> Unit,
    onExtract: () -> Unit,
    onCopyTo: () -> Unit,
    onMoveTo: () -> Unit,
    onSelectAll: () -> Unit,
    onDeleteConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmDelete by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }

    val single = selectedEntries.singleOrNull()
    val hasShareableFiles = selectedEntries.any { !it.isDirectory }
    val isSingleZip = single?.isZipArchive == true

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = single?.name ?: "${selectedEntries.size} selected",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )

            if (showInfo && single != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (!single.isDirectory) {
                            Text("Size: ${FileBrowserRepository.formatCompactBytes(single.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text("Created: ${formatShortDate(single.createdAtMs)}", style = MaterialTheme.typography.bodySmall)
                        Text("Modified: ${formatShortDate(single.lastModifiedMs)}", style = MaterialTheme.typography.bodySmall)
                        Text(single.path, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (hasShareableFiles) {
                ActionSheetRow(
                    icon = Icons.Rounded.Share,
                    label = "Share",
                    testTag = "action_share",
                    onClick = {
                        onDismiss()
                        onShare()
                    }
                )
            }

            if (single != null && !single.isDirectory) {
                ActionSheetRow(
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    label = "Open with",
                    testTag = "action_open_with",
                    onClick = {
                        onDismiss()
                        onOpenWith()
                    }
                )
            }

            if (single != null) {
                ActionSheetRow(
                    icon = if (isSingleFavorited) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    label = if (isSingleFavorited) "Remove from Favorites" else "Add to Favorites",
                    testTag = "action_favorite",
                    onClick = {
                        onDismiss()
                        onToggleFavorite()
                    }
                )
            }

            if (single != null) {
                ActionSheetRow(
                    icon = if (isSingleHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                    label = if (isSingleHidden) "Show item" else "Hide from view",
                    testTag = "action_toggle_hidden",
                    onClick = {
                        onDismiss()
                        onToggleHidden()
                    }
                )
            }

            if (single != null) {
                ActionSheetRow(
                    icon = Icons.Rounded.DriveFileRenameOutline,
                    label = "Rename",
                    testTag = "action_rename",
                    onClick = {
                        onDismiss()
                        onRenameSingle()
                    }
                )
            } else if (selectedEntries.size > 1) {
                ActionSheetRow(
                    icon = Icons.Rounded.AutoFixHigh,
                    label = "Batch rename",
                    testTag = "action_batch_rename",
                    onClick = {
                        onDismiss()
                        onBatchRename()
                    }
                )
            }

            if (isSingleZip) {
                ActionSheetRow(
                    icon = Icons.Rounded.Unarchive,
                    label = "Extract",
                    testTag = "action_extract",
                    onClick = {
                        onDismiss()
                        onExtract()
                    }
                )
            }

            ActionSheetRow(
                icon = Icons.Rounded.Archive,
                label = "Archive (ZIP)",
                testTag = "action_compress",
                onClick = {
                    onDismiss()
                    onCompress()
                }
            )

            ActionSheetRow(
                icon = Icons.Rounded.ContentCopy,
                label = "Copy to",
                testTag = "action_copy",
                onClick = {
                    onDismiss()
                    onCopyTo()
                }
            )

            ActionSheetRow(
                icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                label = "Move to",
                testTag = "action_move",
                onClick = {
                    onDismiss()
                    onMoveTo()
                }
            )

            ActionSheetRow(
                icon = Icons.Rounded.SelectAll,
                label = "Select all",
                onClick = {
                    onSelectAll()
                    onDismiss()
                }
            )

            if (single != null) {
                ActionSheetRow(
                    icon = Icons.Rounded.Info,
                    label = "Details",
                    onClick = { showInfo = !showInfo }
                )
            }

            if (confirmDelete) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { confirmDelete = false },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            onDismiss()
                            onDeleteConfirm()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Delete")
                    }
                }
            } else {
                ActionSheetRow(
                    icon = Icons.Rounded.DeleteOutline,
                    label = "Delete",
                    tint = MaterialTheme.colorScheme.error,
                    testTag = "action_delete",
                    onClick = { confirmDelete = true }
                )
            }
        }
    }
}

@Composable
private fun ActionSheetRow(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    testTag: String = "",
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .let { if (testTag.isNotEmpty()) it.testTag(testTag) else it }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                Icon(imageVector = icon, contentDescription = null, tint = tint)
            }
            Spacer(Modifier.size(14.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = tint
            )
        }
    }
}
