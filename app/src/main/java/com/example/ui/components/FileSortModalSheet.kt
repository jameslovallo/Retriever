package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.FileSortField
import com.example.model.FileViewMode
import com.example.model.SortConfig
import com.example.ui.theme.RoverExpressiveMotion

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileSortModalSheet(
    viewMode: FileViewMode,
    sortConfig: SortConfig,
    showHidden: Boolean,
    canCreateFolder: Boolean,
    onSelectViewMode: (FileViewMode) -> Unit,
    onSelectSortField: (FileSortField) -> Unit,
    onToggleSortDirection: () -> Unit,
    onToggleShowHidden: (Boolean) -> Unit,
    onCreateFolderClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.view_options_view_section),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.testTag("view_section_header")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ConnectedMorphPill(
                            selected = viewMode == FileViewMode.ICON,
                            position = ConnectedButtonPosition.START,
                            icon = Icons.Rounded.GridView,
                            iconContentDescription = null,
                            label = "Grid",
                            onClick = { onSelectViewMode(FileViewMode.ICON) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("view_mode_icon")
                        )
                        ConnectedMorphPill(
                            selected = viewMode == FileViewMode.LIST,
                            position = ConnectedButtonPosition.END,
                            icon = Icons.AutoMirrored.Rounded.ViewList,
                            iconContentDescription = null,
                            label = "List",
                            onClick = { onSelectViewMode(FileViewMode.LIST) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("view_mode_list")
                        )
                    }

                    FilledTonalIconToggleButton(
                        checked = showHidden,
                        onCheckedChange = onToggleShowHidden,
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("show_hidden_toggle")
                    ) {
                        Icon(
                            imageVector = if (showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            contentDescription = stringResource(R.string.show_hidden_files_cd)
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.view_options_sort_section),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.testTag("sort_section_header")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val fields = listOf(
                            Triple(FileSortField.NAME, Icons.Rounded.SortByAlpha, "Alphabetical"),
                            Triple(FileSortField.SIZE, Icons.Rounded.Straighten, "Size"),
                            Triple(FileSortField.CREATED, Icons.Rounded.CalendarToday, "Date created")
                        )
                        fields.forEachIndexed { idx, (field, icon, desc) ->
                            val pos = when (idx) {
                                0 -> ConnectedButtonPosition.START
                                fields.lastIndex -> ConnectedButtonPosition.END
                                else -> ConnectedButtonPosition.MIDDLE
                            }
                            ConnectedMorphPill(
                                selected = sortConfig.field == field,
                                position = pos,
                                icon = icon,
                                iconContentDescription = desc,
                                label = null,
                                onClick = { onSelectSortField(field) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sort_pill_${field.name.lowercase()}")
                            )
                        }
                    }

                    val arrowRotation by animateFloatAsState(
                        targetValue = if (sortConfig.ascending) 0f else 180f,
                        animationSpec = RoverExpressiveMotion.spatialSpring(),
                        label = "sort_arrow_rotation"
                    )
                    FilledTonalIconButton(
                        onClick = onToggleSortDirection,
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("sort_direction_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = if (sortConfig.ascending) "Ascending" else "Descending",
                            modifier = Modifier.graphicsLayer { rotationZ = arrowRotation }
                        )
                    }
                }
            }

            if (canCreateFolder) {
                FilledTonalButton(
                    onClick = {
                        onDismiss()
                        onCreateFolderClick()
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("create_folder_button")
                ) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("New folder")
                }
            }
        }
    }
}

@Composable
private fun ConnectedMorphPill(
    selected: Boolean,
    position: ConnectedButtonPosition,
    icon: ImageVector,
    iconContentDescription: String?,
    label: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val innerCorner by animateDpAsState(
        targetValue = if (selected) 24.dp else 10.dp,
        animationSpec = RoverExpressiveMotion.cornerMorphSpring,
        label = "sort_pill_inner_corner"
    )
    val outerCorner = 24.dp
    val shape = when (position) {
        ConnectedButtonPosition.SINGLE -> CircleShape
        ConnectedButtonPosition.START -> RoundedCornerShape(
            topStart = outerCorner,
            bottomStart = outerCorner,
            topEnd = innerCorner,
            bottomEnd = innerCorner
        )
        ConnectedButtonPosition.MIDDLE -> RoundedCornerShape(innerCorner)
        ConnectedButtonPosition.END -> RoundedCornerShape(
            topStart = innerCorner,
            bottomStart = innerCorner,
            topEnd = outerCorner,
            bottomEnd = outerCorner
        )
    }
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = RoverExpressiveMotion.effectsSpring(),
        label = "sort_pill_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = RoverExpressiveMotion.effectsSpring(),
        label = "sort_pill_fg"
    )

    Surface(
        onClick = onClick,
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
            .height(48.dp)
            .semantics(mergeDescendants = true) {
                this.selected = selected
            }
            .clickable(role = Role.RadioButton, onClick = onClick)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            if (label != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = iconContentDescription,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = iconContentDescription,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

