package com.example.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.RoverExpressiveMotion

enum class ConnectedButtonPosition {
    SINGLE,
    START,
    MIDDLE,
    END
}

@Composable
fun ModalActionButton(
    icon: ImageVector,
    label: String? = null,
    contentDescription: String? = label,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    prominent: Boolean = false,
    enabled: Boolean = true,
    isInProgress: Boolean = false,
    progressFraction: Float? = null,
    progressTestTag: String? = null,
    connectedPosition: ConnectedButtonPosition = ConnectedButtonPosition.SINGLE,
    shape: Shape? = null,
    testTag: String? = null,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val outerRadius = 28.dp
    val innerRadius = if (isPressed) 24.dp else 12.dp
    val animatedInner by animateDpAsState(
        targetValue = innerRadius,
        animationSpec = RoverExpressiveMotion.cornerMorphSpring,
        label = "modal_action_inner_radius"
    )
    val effectiveShape: Shape = shape ?: when (connectedPosition) {
        ConnectedButtonPosition.SINGLE -> CircleShape
        ConnectedButtonPosition.START -> RoundedCornerShape(
            topStart = outerRadius,
            bottomStart = outerRadius,
            topEnd = animatedInner,
            bottomEnd = animatedInner
        )
        ConnectedButtonPosition.MIDDLE -> RoundedCornerShape(animatedInner)
        ConnectedButtonPosition.END -> RoundedCornerShape(
            topStart = animatedInner,
            bottomStart = animatedInner,
            topEnd = outerRadius,
            bottomEnd = outerRadius
        )
    }

    val buttonModifier = modifier
        .height(56.dp)
        .then(testTag?.let { Modifier.testTag(it) } ?: Modifier)
        .then(
            if (label == null && !contentDescription.isNullOrBlank()) {
                Modifier.semantics(mergeDescendants = true) {
                    this.contentDescription = contentDescription
                }
            } else {
                Modifier
            }
        )

    if (isInProgress) {
        val animatedFraction by animateFloatAsState(
            targetValue = (progressFraction ?: 0f).coerceIn(0f, 1f),
            label = "modal_action_button_progress"
        )
        Surface(
            shape = effectiveShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = buttonModifier.clip(effectiveShape)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (progressFraction != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedFraction)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f))
                    )
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    val indicatorModifier = Modifier
                        .size(18.dp)
                        .then(progressTestTag?.let { Modifier.testTag(it) } ?: Modifier)
                    if (progressFraction != null) {
                        CircularProgressIndicator(
                            progress = { animatedFraction },
                            modifier = indicatorModifier,
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        )
                    } else {
                        CircularProgressIndicator(
                            modifier = indicatorModifier,
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (label != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        return
    }

    val horizontalPadding = if (label == null) 12.dp else 18.dp

    if (destructive) {
        Button(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interactionSource,
            modifier = buttonModifier,
            shape = effectiveShape,
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError
            )
        ) {
            ModalActionButtonContent(
                icon = icon,
                label = label,
                contentDescription = contentDescription
            )
        }
    } else {
        FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interactionSource,
            modifier = buttonModifier,
            shape = effectiveShape,
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (prominent) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                contentColor = if (prominent) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        ) {
            ModalActionButtonContent(
                icon = icon,
                label = label,
                contentDescription = contentDescription
            )
        }
    }
}

@Composable
private fun ModalActionButtonContent(
    icon: ImageVector,
    label: String?,
    contentDescription: String?
) {
    if (label == null) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(22.dp)
        )
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
