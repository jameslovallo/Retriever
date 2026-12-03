package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@Composable
fun ModalActionButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    testTag: String? = null,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    val buttonModifier = modifier
        .height(48.dp)
        .then(testTag?.let { Modifier.testTag(it) } ?: Modifier)

    if (destructive) {
        Button(
            onClick = onClick,
            modifier = buttonModifier,
            shape = shape,
            contentPadding = PaddingValues(horizontal = 8.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError
            )
        ) {
            ModalActionButtonContent(icon, label)
        }
    } else {
        FilledTonalButton(
            onClick = onClick,
            modifier = buttonModifier,
            shape = shape,
            contentPadding = PaddingValues(horizontal = 8.dp)
        ) {
            ModalActionButtonContent(icon, label)
        }
    }
}

@Composable
private fun ModalActionButtonContent(icon: ImageVector, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(6.dp))
        Text(label, maxLines = 1)
    }
}
