package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun ModalActionButton(
    icon: ImageVector,
    label: String? = null,
    contentDescription: String? = label,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    shape: Shape = CircleShape,
    testTag: String? = null,
    onClick: () -> Unit
) {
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

    val horizontalPadding = if (label == null) 12.dp else 18.dp

    if (destructive) {
        Button(
            onClick = onClick,
            modifier = buttonModifier,
            shape = shape,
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
            modifier = buttonModifier,
            shape = shape,
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface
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
