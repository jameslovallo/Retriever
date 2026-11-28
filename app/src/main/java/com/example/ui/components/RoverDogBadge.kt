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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Vector-drawn simplified front view of Rover's dog face holding a bone,
 * dynamically styled with the active Material 3 ColorScheme (Monet or Standard Blue).
 */
@Composable
fun RoverDogBadge(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    dogColor: Color = MaterialTheme.colorScheme.primary,
    boneColor: Color = MaterialTheme.colorScheme.onPrimary
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.34f))
            .background(containerColor)
            .semantics { contentDescription = "Rover emblem" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.78f)) {
            val w = this.size.width
            val h = this.size.height
            val scale = minOf(w, h) / 108f

            fun px(v: Float) = v * scale

            // Left floppy ear
            drawRoundRect(
                color = dogColor,
                topLeft = Offset(px(21f), px(34f)),
                size = Size(px(14f), px(31f)),
                cornerRadius = CornerRadius(px(7f), px(7f))
            )

            // Right floppy ear
            drawRoundRect(
                color = dogColor,
                topLeft = Offset(px(73f), px(34f)),
                size = Size(px(14f), px(31f)),
                cornerRadius = CornerRadius(px(7f), px(7f))
            )

            // Dog head
            val headPath = Path().apply {
                moveTo(px(54f), px(25f))
                cubicTo(px(39f), px(25f), px(30f), px(34f), px(30f), px(47f))
                lineTo(px(30f), px(58f))
                cubicTo(px(30f), px(66f), px(38f), px(70f), px(47f), px(70f))
                lineTo(px(61f), px(70f))
                cubicTo(px(70f), px(70f), px(78f), px(66f), px(78f), px(58f))
                lineTo(px(78f), px(47f))
                cubicTo(px(78f), px(34f), px(69f), px(25f), px(54f), px(25f))
                close()
            }
            drawPath(headPath, color = dogColor)

            // Eyes
            drawCircle(
                color = boneColor,
                radius = px(3.8f),
                center = Offset(px(43f), px(45f))
            )
            drawCircle(
                color = boneColor,
                radius = px(3.8f),
                center = Offset(px(65f), px(45f))
            )

            // Nose
            drawRoundRect(
                color = boneColor,
                topLeft = Offset(px(49f), px(50f)),
                size = Size(px(10f), px(7f)),
                cornerRadius = CornerRadius(px(4f), px(4f))
            )

            // Separation backdrop behind bone
            drawRoundRect(
                color = containerColor,
                topLeft = Offset(px(28f), px(62f)),
                size = Size(px(52f), px(17f)),
                cornerRadius = CornerRadius(px(8f), px(8f))
            )

            // Bone shaft
            drawRoundRect(
                color = boneColor,
                topLeft = Offset(px(34f), px(66.5f)),
                size = Size(px(40f), px(8f)),
                cornerRadius = CornerRadius(px(3f), px(3f))
            )
            // Bone knobs
            val r = px(4.6f)
            drawCircle(boneColor, radius = r, center = Offset(px(34f), px(66f)))
            drawCircle(boneColor, radius = r, center = Offset(px(34f), px(75f)))
            drawCircle(boneColor, radius = r, center = Offset(px(74f), px(66f)))
            drawCircle(boneColor, radius = r, center = Offset(px(74f), px(75f)))
        }
    }
}
