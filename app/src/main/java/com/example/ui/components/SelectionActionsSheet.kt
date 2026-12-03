package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.files.ThumbnailManager
import com.example.model.BrowserEntry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectionActionsSheet(
    selectedEntries: List<BrowserEntry>,
    thumbnailManager: ThumbnailManager,
    parentDirectoryName: String,
    isSingleFavorited: Boolean,
    areSelectedHidden: Boolean,
    onToggleFavorite: () -> Unit,
    onToggleHidden: () -> Unit,
    onShare: () -> Unit,
    onRenameSingle: (String) -> Unit,
    onBatchRename: () -> Unit,
    onCompress: () -> Unit,
    onExtract: () -> Unit,
    onCopyTo: () -> Unit,
    onMoveTo: () -> Unit,
    onDeleteConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmDelete by remember { mutableStateOf(false) }

    val single = selectedEntries.singleOrNull()
    val hasShareableFiles = selectedEntries.any { !it.isDirectory }
    val isSingleZip = single?.isZipArchive == true
    var isEditingTitle by remember(selectedEntries.map { it.id }) { mutableStateOf(false) }
    var editedTitle by remember(single?.id) { mutableStateOf(single?.name.orEmpty()) }
    val titleFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isEditingTitle) {
        if (isEditingTitle) titleFocusRequester.requestFocus()
    }

    fun saveTitle() {
        val entry = single ?: return
        if (editedTitle.isBlank()) return
        isEditingTitle = false
        if (editedTitle != entry.name) {
            onDismiss()
            onRenameSingle(editedTitle)
        }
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (single != null) {
                    FileThumbnailBox(
                        entry = single,
                        thumbnailManager = thumbnailManager,
                        size = 56.dp,
                        modifier = Modifier.testTag("action_header_thumbnail")
                    )
                } else {
                    MultiSelectionIconBox(
                        entries = selectedEntries,
                        modifier = Modifier.testTag("action_header_thumbnail")
                    )
                }

                if (single != null) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (isEditingTitle) {
                            BasicTextField(
                                value = editedTitle,
                                onValueChange = { editedTitle = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.titleMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { saveTitle() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(titleFocusRequester)
                                    .testTag("action_title_input")
                            )
                        } else {
                            Text(
                                text = single.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        editedTitle = single.name
                                        isEditingTitle = true
                                    }
                                    .testTag("action_header_title")
                            )
                        }
                        Text(
                            text = formatShortDate(single.lastModifiedMs),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 20.dp)
                                .testTag("action_header_modified_date")
                        )
                    }
                    if (isEditingTitle) {
                        IconButton(
                            onClick = {
                                editedTitle = single.name
                                isEditingTitle = false
                            },
                            modifier = Modifier.testTag("action_title_cancel")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel rename")
                        }
                        IconButton(
                            onClick = { saveTitle() },
                            enabled = editedTitle.isNotBlank(),
                            modifier = Modifier.testTag("action_title_save")
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = "Save name")
                        }
                    }
                } else {
                    Text(
                        text = "${selectedEntries.size} items in $parentDirectoryName",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                onDismiss()
                                onBatchRename()
                            }
                            .testTag("action_header_title_multi")
                    )
                }

                if (!isEditingTitle && hasShareableFiles) {
                    IconButton(
                        onClick = {
                            onDismiss()
                            onShare()
                        },
                        modifier = Modifier.testTag("action_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share"
                        )
                    }
                }
            }

            if (selectedEntries.size > 1) {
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModalActionButton(
                    icon = Icons.Rounded.ContentCopy,
                    label = "Copy",
                    testTag = "action_copy",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        onCopyTo()
                    }
                )
                ModalActionButton(
                    icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                    label = "Move",
                    testTag = "action_move",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        onMoveTo()
                    }
                )
                ModalActionButton(
                    icon = Icons.Rounded.Archive,
                    label = "Zip",
                    testTag = "action_compress",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        onCompress()
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (confirmDelete) {
                    ModalActionButton(
                        icon = Icons.Rounded.Close,
                        label = "Cancel",
                        testTag = "action_delete_cancel",
                        modifier = Modifier.weight(1f),
                        onClick = { confirmDelete = false }
                    )
                    ModalActionButton(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "Delete",
                        destructive = true,
                        testTag = "action_delete_confirm",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onDismiss()
                            onDeleteConfirm()
                        }
                    )
                } else {
                    ModalActionButton(
                        icon = if (areSelectedHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        label = if (areSelectedHidden) "Show" else "Hide",
                        testTag = "action_toggle_hidden",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onDismiss()
                            onToggleHidden()
                        }
                    )
                    if (single != null) {
                        ModalActionButton(
                            icon = if (isSingleFavorited) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                            label = if (isSingleFavorited) "Unfavorite" else "Favorite",
                            testTag = "action_toggle_favorite",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onDismiss()
                                onToggleFavorite()
                            }
                        )
                    }
                    ModalActionButton(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "Delete",
                        destructive = true,
                        testTag = "action_delete",
                        modifier = Modifier.weight(1f),
                        onClick = { confirmDelete = true }
                    )
                }
            }
        }
    }
}

@Composable
private fun MultiSelectionIconBox(
    entries: List<BrowserEntry>,
    modifier: Modifier = Modifier
) {
    val size = 56.dp
    val areAllFolders = entries.all { it.isDirectory }
    val icon = if (areAllFolders) {
        Icons.Rounded.Folder
    } else {
        Icons.AutoMirrored.Rounded.InsertDriveFile
    }
    val iconTint = if (areAllFolders) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val shape = RoundedCornerShape(size * (1f / 3f))

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(size * 0.56f)
        )
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = CircleShape,
            shadowElevation = 2.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 3.dp, y = (-3).dp)
                .size((size * 0.30f).coerceIn(18.dp, 24.dp))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = entries.size.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    modifier = Modifier.testTag("action_header_selection_count")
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
