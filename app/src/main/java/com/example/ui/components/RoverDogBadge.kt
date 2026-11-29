package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Minimal pointed-ear front view of Rover's dog face holding a bone with negative-space
 * eyes and nose on a deep surface, matching the adaptive launcher icon and Monet/Blue palette.
 */
@Composable
fun RoverDogBadge(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    containerColor: Color = MaterialTheme.colorScheme.inverseSurface,
    contentColor: Color = MaterialTheme.colorScheme.inverseOnSurface
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.34f))
            .background(containerColor)
            .semantics { contentDescription = "Rover emblem" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            // Adaptive icon viewport is 108dp with 72dp visible center crop
            val visibleCrop = 72f
            val scale = minOf(w, h) / visibleCrop
            val offset = (108f - visibleCrop) / 2f
            fun px(v: Float) = (v - offset) * scale

            val headWithCutouts = Path().apply {
                fillType = PathFillType.EvenOdd

                // Outer silhouette (flared pointed ears + cheerful cheeks + smooth chin)
                moveTo(px(54f), px(38.8f))
                cubicTo(px(57.8f), px(38.8f), px(60.5f), px(39.4f), px(62.6f), px(40.4f))
                cubicTo(px(65.8f), px(34.4f), px(70.6f), px(29.8f), px(73.2f), px(30.4f))
                cubicTo(px(75.5f), px(31.0f), px(75.6f), px(37.8f), px(73.0f), px(45.2f))
                cubicTo(px(75.2f), px(48.2f), px(75.6f), px(51.6f), px(74.2f), px(54.8f))
                cubicTo(px(72.5f), px(58.6f), px(67.6f), px(61.6f), px(61.5f), px(62.4f))
                cubicTo(px(58.6f), px(62.8f), px(56.2f), px(62.9f), px(54.0f), px(62.9f))
                cubicTo(px(51.8f), px(62.9f), px(49.4f), px(62.8f), px(46.5f), px(62.4f))
                cubicTo(px(40.4f), px(61.6f), px(35.5f), px(58.6f), px(33.8f), px(54.8f))
                cubicTo(px(32.4f), px(51.6f), px(32.8f), px(48.2f), px(35.0f), px(45.2f))
                cubicTo(px(32.4f), px(37.8f), px(32.5f), px(31.0f), px(34.8f), px(30.4f))
                cubicTo(px(37.4f), px(29.8f), px(42.2f), px(34.4f), px(45.4f), px(40.4f))
                cubicTo(px(47.5f), px(39.4f), px(50.2f), px(38.8f), px(54f), px(38.8f))
                close()

                // Left eye cutout (negative space)
                addOval(Rect(px(42.8f), px(44.9f), px(47.6f), px(51.1f)))
                // Right eye cutout (negative space)
                addOval(Rect(px(60.4f), px(44.9f), px(65.2f), px(51.1f)))
                // Nose cutout (negative space)
                moveTo(px(50.2f), px(54.5f))
                cubicTo(px(50.2f), px(53.1f), px(51.8f), px(52.5f), px(54.0f), px(52.5f))
                cubicTo(px(56.2f), px(52.5f), px(57.8f), px(53.1f), px(57.8f), px(54.5f))
                cubicTo(px(57.8f), px(56.3f), px(55.5f), px(58.6f), px(54.0f), px(58.6f))
                cubicTo(px(52.5f), px(58.6f), px(50.2f), px(56.3f), px(50.2f), px(54.5f))
                close()
            }
            drawPath(headWithCutouts, color = contentColor)

            // Minimal light bone below snout
            drawRoundRect(
                color = contentColor,
                topLeft = Offset(px(40.2f), px(68.8f)),
                size = Size(px(27.6f), px(4.4f)),
                cornerRadius = CornerRadius(px(2.0f), px(2.0f))
            )
            val knobR = px(3.2f)
            drawCircle(contentColor, radius = knobR, center = Offset(px(39.0f), px(68.2f)))
            drawCircle(contentColor, radius = knobR, center = Offset(px(39.0f), px(73.8f)))
            drawCircle(contentColor, radius = knobR, center = Offset(px(69.0f), px(68.2f)))
            drawCircle(contentColor, radius = knobR, center = Offset(px(69.0f), px(73.8f)))
        }
    }
}
