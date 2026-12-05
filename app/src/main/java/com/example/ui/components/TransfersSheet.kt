package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.transfer.ActiveTransferInfo
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun HeaderTransferProgressButton(
    activeTransfers: List<ActiveTransferInfo>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalItems = activeTransfers.sumOf { it.totalCount.coerceAtLeast(1) }
    val completedItems = activeTransfers.sumOf { it.completedCount.coerceAtLeast(0) }
    val aggregateFraction = if (totalItems > 0 && completedItems > 0) {
        (completedItems.toFloat() / totalItems.toFloat()).coerceIn(0.08f, 1f)
    } else {
        null
    }
    val description = if (activeTransfers.size == 1) {
        stringResource(R.string.active_transfers_cd_one)
    } else {
        stringResource(R.string.active_transfers_cd_many, activeTransfers.size)
    }

    val infiniteTransition = rememberInfiniteTransition(label = "transfer_scallop_spin")
    val indeterminateSweepOffset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "transfer_scallop_phase"
    )

    val fillColor = MaterialTheme.colorScheme.primaryContainer
    val trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
    val arcColor = MaterialTheme.colorScheme.primary
    val countColor = MaterialTheme.colorScheme.onPrimaryContainer
    val scallopPath = remember { Path() }
    val progressSegmentPath = remember { Path() }
    val wrapSegmentPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(48.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = description
            }
    ) {
        Box(
            modifier = Modifier.size(34.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidthPx = 2.dp.toPx()
                val baseRadius = (size.minDimension / 2f) - strokeWidthPx * 1.4f
                val cx = size.width / 2f
                val cy = size.height / 2f
                val lobes = 10
                val amplitude = 0.068f
                val steps = 120

                scallopPath.reset()
                for (i in 0..steps) {
                    val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
                    val r = baseRadius * (1f + amplitude * cos(lobes * theta))
                    val x = cx + r * cos(theta - PI.toFloat() / 2f)
                    val y = cy + r * sin(theta - PI.toFloat() / 2f)
                    if (i == 0) {
                        scallopPath.moveTo(x, y)
                    } else {
                        scallopPath.lineTo(x, y)
                    }
                }
                scallopPath.close()

                drawPath(path = scallopPath, color = fillColor)
                drawPath(
                    path = scallopPath,
                    color = trackColor,
                    style = Stroke(
                        width = strokeWidthPx * 0.85f,
                        join = StrokeJoin.Round
                    )
                )

                pathMeasure.setPath(scallopPath, false)
                val totalLen = pathMeasure.length
                if (totalLen > 0f) {
                    progressSegmentPath.reset()
                    wrapSegmentPath.reset()
                    if (aggregateFraction != null) {
                        pathMeasure.getSegment(
                            startDistance = 0f,
                            stopDistance = totalLen * aggregateFraction,
                            destination = progressSegmentPath,
                            startWithMoveTo = true
                        )
                        drawPath(
                            path = progressSegmentPath,
                            color = arcColor,
                            style = Stroke(
                                width = strokeWidthPx,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    } else {
                        val arcSpan = totalLen * 0.42f
                        val startD = (indeterminateSweepOffset * totalLen) % totalLen
                        val stopD = startD + arcSpan
                        if (stopD <= totalLen) {
                            pathMeasure.getSegment(startD, stopD, progressSegmentPath, true)
                            drawPath(
                                path = progressSegmentPath,
                                color = arcColor,
                                style = Stroke(
                                    width = strokeWidthPx,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        } else {
                            pathMeasure.getSegment(startD, totalLen, progressSegmentPath, true)
                            pathMeasure.getSegment(0f, stopD - totalLen, wrapSegmentPath, true)
                            val strokeStyle = Stroke(
                                width = strokeWidthPx,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                            drawPath(path = progressSegmentPath, color = arcColor, style = strokeStyle)
                            drawPath(path = wrapSegmentPath, color = arcColor, style = strokeStyle)
                        }
                    }
                }
            }
            Text(
                text = activeTransfers.size.toString(),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = countColor,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransfersModalSheet(
    activeTransfers: List<ActiveTransferInfo>,
    onCancelTransfer: (String) -> Unit,
    onDismiss: () -> Unit
) {
    LaunchedEffect(activeTransfers.isEmpty()) {
        if (activeTransfers.isEmpty()) {
            onDismiss()
        }
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .testTag("transfers_modal_sheet")
        ) {
            Text(
                text = stringResource(R.string.transfers_modal_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .padding(bottom = 12.dp)
                    .testTag("transfers_modal_title")
            )
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
            ) {
                items(activeTransfers, key = { it.id }) { transfer ->
                    TransferCard(
                        transfer = transfer,
                        onCancel = { onCancelTransfer(transfer.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TransferCard(
    transfer: ActiveTransferInfo,
    onCancel: () -> Unit
) {
    val secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant
    val cancelLabel = stringResource(R.string.cancel_transfer_cd)

    val annotatedRoute = buildAnnotatedString {
        appendInlineContent(INLINE_ORIGIN_ICON, "[origin]")
        append("\u00A0")
        append(transfer.originLabel)
        append(" ")
        appendInlineContent(INLINE_ARROW_ICON, "->")
        append(" ")
        appendInlineContent(INLINE_DEST_ICON, "[dest]")
        append("\u00A0")
        append(transfer.destinationLabel)
    }

    val inlineContent = mapOf(
        INLINE_ORIGIN_ICON to InlineTextContent(
            Placeholder(
                width = 14.sp,
                height = 14.sp,
                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
            )
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                StorageIcon(
                    storage = transfer.originStorage,
                    tint = secondaryColor,
                    modifier = Modifier
                        .size(13.dp)
                        .testTag("transfer_origin_icon_${transfer.id}")
                )
            }
        },
        INLINE_ARROW_ICON to InlineTextContent(
            Placeholder(
                width = 14.sp,
                height = 14.sp,
                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
            )
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = secondaryColor,
                    modifier = Modifier
                        .size(13.dp)
                        .testTag("transfer_arrow_icon_${transfer.id}")
                )
            }
        },
        INLINE_DEST_ICON to InlineTextContent(
            Placeholder(
                width = 14.sp,
                height = 14.sp,
                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
            )
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                StorageIcon(
                    storage = transfer.destination.storage,
                    tint = secondaryColor,
                    modifier = Modifier
                        .size(13.dp)
                        .testTag("transfer_dest_icon_${transfer.id}")
                )
            }
        }
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("transfer_card_${transfer.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = transfer.primaryLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("transfer_primary_text_${transfer.id}")
                )
                Text(
                    text = annotatedRoute,
                    inlineContent = inlineContent,
                    style = MaterialTheme.typography.bodySmall,
                    color = secondaryColor,
                    textAlign = TextAlign.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("transfer_secondary_text_${transfer.id}")
                )
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = cancelLabel,
                        onClick = onCancel
                    )
                    .semantics {
                        contentDescription = cancelLabel
                    }
                    .testTag("cancel_transfer_button_${transfer.id}"),
                contentAlignment = Alignment.Center
            ) {
                val fraction = transfer.progressFraction
                if (fraction != null) {
                    CircularProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.size(34.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeWidth = 3.dp
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(34.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeWidth = 3.dp
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = secondaryColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

private const val INLINE_ORIGIN_ICON = "transfer_origin_icon"
private const val INLINE_ARROW_ICON = "transfer_arrow_icon"
private const val INLINE_DEST_ICON = "transfer_dest_icon"
