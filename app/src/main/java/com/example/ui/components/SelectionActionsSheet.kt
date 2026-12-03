package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.files.FileBrowserRepository
import com.example.files.ThumbnailManager
import com.example.model.BrowserEntry

private enum class PendingBottomConfirmation {
    NONE,
    HIDE,
    DELETE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectionActionsSheet(
    selectedEntries: List<BrowserEntry>,
    thumbnailManager: ThumbnailManager,
    @Suppress("UNUSED_PARAMETER") parentDirectoryName: String,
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
    val selectionKey = selectedEntries.map { it.id }
    var pendingConfirmation by remember(selectionKey) {
        mutableStateOf(PendingBottomConfirmation.NONE)
    }

    val single = selectedEntries.singleOrNull()
    val hasShareableFiles = selectedEntries.any { !it.isDirectory }
    val isSingleZip = single?.isZipArchive == true
    var isEditingTitle by remember(selectionKey) { mutableStateOf(false) }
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 4.dp),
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
                        thumbnailManager = thumbnailManager,
                        modifier = Modifier.testTag("action_header_thumbnail")
                    )
                }

                if (single != null) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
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
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Medium
                                ),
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
                            text = formatSingleSelectionSubtitle(single),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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
                    } else if (hasShareableFiles) {
                        IconButton(
                            onClick = {
                                onDismiss()
                                onToggleFavorite()
                            },
                            modifier = Modifier.testTag("action_toggle_favorite")
                        ) {
                            Icon(
                                imageVector = if (isSingleFavorited) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                contentDescription = if (isSingleFavorited) "Unfavorite" else "Favorite"
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                onDismiss()
                                onBatchRename()
                            }
                            .testTag("action_header_title_multi"),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "${selectedEntries.size} items selected",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = formatMultiSelectionSubtitle(selectedEntries),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("action_header_selection_summary")
                        )
                    }
                }
            }

            if (isSingleZip) {
                ModalActionButton(
                    icon = Icons.Rounded.Unarchive,
                    label = "Extract",
                    testTag = "action_extract",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        onDismiss()
                        onExtract()
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val showCopyMoveLabels = !hasShareableFiles && single == null
                ModalActionButton(
                    icon = Icons.Rounded.ContentCopy,
                    label = if (showCopyMoveLabels) "Copy" else null,
                    contentDescription = "Copy",
                    testTag = "action_copy",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        onCopyTo()
                    }
                )
                ModalActionButton(
                    icon = Icons.AutoMirrored.Rounded.DriveFileMove,
                    label = if (showCopyMoveLabels) "Move" else null,
                    contentDescription = "Move",
                    testTag = "action_move",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        onDismiss()
                        onMoveTo()
                    }
                )
                if (hasShareableFiles) {
                    ModalActionButton(
                        icon = Icons.Rounded.Share,
                        label = "Share",
                        testTag = "action_share_button",
                        modifier = Modifier.weight(2f),
                        onClick = {
                            onDismiss()
                            onShare()
                        }
                    )
                } else if (single != null) {
                    ModalActionButton(
                        icon = if (isSingleFavorited) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        label = if (isSingleFavorited) "Unfavorite" else "Favorite",
                        testTag = "action_toggle_favorite",
                        modifier = Modifier.weight(2f),
                        onClick = {
                            onDismiss()
                            onToggleFavorite()
                        }
                    )
                }
            }

            AnimatedContent(
                targetState = pendingConfirmation,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(120)))
                        .using(SizeTransform(clip = false))
                },
                label = "bottom_row_confirmation"
            ) { confirmation ->
                when (confirmation) {
                    PendingBottomConfirmation.NONE -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ModalActionButton(
                                icon = Icons.Rounded.Archive,
                                label = null,
                                contentDescription = "Archive",
                                testTag = "action_compress",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onDismiss()
                                    onCompress()
                                }
                            )
                            ModalActionButton(
                                icon = if (areSelectedHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                label = null,
                                contentDescription = if (areSelectedHidden) "Show" else "Hide",
                                testTag = "action_toggle_hidden",
                                modifier = Modifier.weight(1f),
                                onClick = { pendingConfirmation = PendingBottomConfirmation.HIDE }
                            )
                            ModalActionButton(
                                icon = Icons.Rounded.DeleteOutline,
                                label = "Delete",
                                destructive = true,
                                testTag = "action_delete",
                                modifier = Modifier.weight(2f),
                                onClick = { pendingConfirmation = PendingBottomConfirmation.DELETE }
                            )
                        }
                    }

                    PendingBottomConfirmation.HIDE -> {
                        val confirmHideLabel = when {
                            areSelectedHidden && selectedEntries.size == 1 -> "Show this item?"
                            areSelectedHidden -> "Show ${selectedEntries.size} items?"
                            selectedEntries.size == 1 -> "Hide this item?"
                            else -> "Hide ${selectedEntries.size} items?"
                        }
                        ModalActionButton(
                            icon = if (areSelectedHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            label = confirmHideLabel,
                            testTag = "action_hide_confirm",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                onDismiss()
                                onToggleHidden()
                            }
                        )
                    }

                    PendingBottomConfirmation.DELETE -> {
                        val confirmDeleteLabel = if (selectedEntries.size == 1) {
                            "Delete this item?"
                        } else {
                            "Delete ${selectedEntries.size} items?"
                        }
                        ModalActionButton(
                            icon = Icons.Rounded.DeleteOutline,
                            label = confirmDeleteLabel,
                            destructive = true,
                            testTag = "action_delete_confirm",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                onDismiss()
                                onDeleteConfirm()
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun formatSingleSelectionSubtitle(entry: BrowserEntry): String {
    val datePart = formatShortDate(entry.lastModifiedMs).takeIf { it.isNotBlank() }
    val primaryMeta = if (entry.isDirectory) {
        entry.childCount?.let { count ->
            "$count ${if (count == 1) "item" else "items"}"
        }
    } else {
        entry.sizeBytes.takeIf { it > 0L }?.let { FileBrowserRepository.formatCompactBytes(it) }
    }
    return listOfNotNull(primaryMeta, datePart).joinToString(" • ")
}

private fun formatMultiSelectionSubtitle(entries: List<BrowserEntry>): String {
    val fileCount = entries.count { !it.isDirectory }
    val folderCount = entries.count { it.isDirectory }
    val totalFileBytes = entries.sumOf { if (it.isDirectory) 0L else it.sizeBytes.coerceAtLeast(0L) }

    val countLabel = when {
        fileCount > 0 && folderCount > 0 ->
            "$fileCount ${if (fileCount == 1) "file" else "files"}, $folderCount ${if (folderCount == 1) "folder" else "folders"}"
        fileCount > 0 -> "$fileCount ${if (fileCount == 1) "file" else "files"}"
        else -> "$folderCount ${if (folderCount == 1) "folder" else "folders"}"
    }

    return if (fileCount > 0) {
        "${FileBrowserRepository.formatCompactBytes(totalFileBytes)} • $countLabel"
    } else {
        countLabel
    }
}

@Composable
private fun MultiSelectionIconBox(
    entries: List<BrowserEntry>,
    thumbnailManager: ThumbnailManager,
    modifier: Modifier = Modifier
) {
    val size = 56.dp
    val previewEntry = entries.firstOrNull { !it.isDirectory } ?: entries.firstOrNull()

    Box(modifier = modifier.size(size)) {
        if (previewEntry != null) {
            FileThumbnailBox(
                entry = previewEntry,
                thumbnailManager = thumbnailManager,
                size = size
            )
        }
        Surface(
            color = MaterialTheme.colorScheme.inverseSurface,
            shape = CircleShape,
            shadowElevation = 2.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 4.dp, y = (-4).dp)
                .size((size * 0.34f).coerceIn(20.dp, 24.dp))
                .testTag("action_header_selection_badge")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = entries.size.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    maxLines = 1,
                    modifier = Modifier.testTag("action_header_selection_count")
                )
            }
        }
    }
}
