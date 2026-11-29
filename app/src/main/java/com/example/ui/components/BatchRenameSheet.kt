package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.files.FileBrowserRepository
import com.example.model.BrowserEntry
import com.example.model.RenameToken
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun BatchRenameSheet(
    entries: List<BrowserEntry>,
    onConfirm: (List<RenameToken>) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    val patternTokens = remember {
        mutableStateListOf<RenameToken>(
            RenameToken.OriginalName,
            RenameToken.CustomText("_"),
            RenameToken.Counter(startAt = 1, padding = 2)
        )
    }

    var customTextDraft by remember { mutableStateOf("_") }
    var sheetRootOffset by remember { mutableStateOf(Offset.Zero) }
    var dropZoneBounds by remember { mutableStateOf<Rect?>(null) }
    var draggingToken by remember { mutableStateOf<RenameToken?>(null) }
    var dragWindowPos by remember { mutableStateOf(Offset.Zero) }
    var isHoveringDropZone by remember { mutableStateOf(false) }

    val availableParameters = remember(customTextDraft) {
        listOf(
            RenameToken.OriginalName,
            RenameToken.Counter(startAt = 1, padding = 2),
            RenameToken.CreatedDate,
            RenameToken.FolderName,
            RenameToken.FileSize,
            RenameToken.CustomText(customTextDraft.ifEmpty { "_" })
        )
    }

    val previewNames = remember(entries, patternTokens.toList()) {
        FileBrowserRepository.buildBatchRenamePreview(entries, patternTokens.toList())
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    sheetRootOffset = coords.boundsInWindow().topLeft
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 24.dp)
                    .navigationBarsPadding()
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Batch rename (${entries.size})",
                    style = MaterialTheme.typography.titleLarge
                )

                // Drop Zone Pattern Builder
                Text(
                    text = "Pattern (drag parameters here)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    color = if (isHoveringDropZone) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    border = BorderStroke(
                        width = if (isHoveringDropZone) 2.dp else 1.dp,
                        color = if (isHoveringDropZone) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 68.dp)
                        .onGloballyPositioned { coords ->
                            dropZoneBounds = coords.boundsInWindow()
                        }
                        .testTag("batch_rename_drop_zone")
                ) {
                    if (patternTokens.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Drag or tap parameters below",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            patternTokens.forEachIndexed { index, token ->
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (index > 0) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                                contentDescription = "Move left",
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clickable {
                                                        val item = patternTokens.removeAt(index)
                                                        patternTokens.add(index - 1, item)
                                                    }
                                            )
                                        }
                                        Text(
                                            text = token.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        if (index < patternTokens.lastIndex) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                                contentDescription = "Move right",
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clickable {
                                                        val item = patternTokens.removeAt(index)
                                                        patternTokens.add(index + 1, item)
                                                    }
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remove",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable { patternTokens.removeAt(index) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Draggable Parameters Palette
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableParameters.forEach { param ->
                        var chipOrigin by remember { mutableStateOf(Offset.Zero) }
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .onGloballyPositioned { coords ->
                                    chipOrigin = coords.boundsInWindow().topLeft
                                }
                                .clickable {
                                    patternTokens.add(param)
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                .pointerInput(param) {
                                    detectDragGestures(
                                        onDragStart = { localOffset ->
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            draggingToken = param
                                            dragWindowPos = chipOrigin + localOffset
                                            isHoveringDropZone = dropZoneBounds?.contains(dragWindowPos) == true
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragWindowPos += dragAmount
                                            isHoveringDropZone = dropZoneBounds?.contains(dragWindowPos) == true
                                        },
                                        onDragEnd = {
                                            val droppedIn = dropZoneBounds?.contains(dragWindowPos) == true
                                            if (droppedIn) {
                                                patternTokens.add(param)
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            draggingToken = null
                                            isHoveringDropZone = false
                                        },
                                        onDragCancel = {
                                            draggingToken = null
                                            isHoveringDropZone = false
                                        }
                                    )
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DragIndicator,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (param is RenameToken.CustomText) "\"${param.text}\"" else param.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = customTextDraft,
                    onValueChange = { customTextDraft = it },
                    label = { Text("Custom text") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                // Concise Live Preview
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        entries.take(3).forEachIndexed { idx, item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = previewNames.getOrNull(idx) ?: item.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = { onConfirm(patternTokens.toList()) },
                    enabled = patternTokens.isNotEmpty(),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("confirm_batch_rename")
                ) {
                    Text("Rename ${entries.size}")
                }
            }

            // Floating Ghost Chip while dragging
            draggingToken?.let { active ->
                val rel = dragWindowPos - sheetRootOffset
                val padPx = with(density) { 40.dp.roundToPx() }
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(50),
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .zIndex(10f)
                        .offset { IntOffset((rel.x - padPx).roundToInt(), (rel.y - padPx / 2).roundToInt()) }
                ) {
                    Text(
                        text = active.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}
