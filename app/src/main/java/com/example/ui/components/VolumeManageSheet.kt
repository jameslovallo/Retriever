package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.MountedRemote
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VolumeManageSheet(
    volume: MountedRemote,
    onDismiss: () -> Unit,
    onToggleMount: (MountedRemote) -> Unit,
    onSyncNow: (MountedRemote) -> Unit,
    onAddSecondAccount: (MountedRemote) -> Unit,
    onDelete: (MountedRemote) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmDelete by remember(volume.id) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .testTag("volume_manage_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = volume.volumeName,
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "${volume.providerDisplayName} • ${volume.accountLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mounted in Storage",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Last synced ${
                                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                        .format(Date(volume.lastSyncedAt))
                                }",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = volume.isMounted,
                            onCheckedChange = { onToggleMount(volume) },
                            modifier = Modifier.testTag("toggle_mount_switch")
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = confirmDelete,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(120)))
                        .using(SizeTransform(clip = false))
                },
                label = "volume_action_row_confirmation"
            ) { isConfirmingDelete ->
                if (isConfirmingDelete) {
                    ModalActionButton(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "Confirm Unmount",
                        modifier = Modifier.fillMaxWidth(),
                        destructive = true,
                        testTag = "manage_remove_confirm",
                        onClick = { onDelete(volume) }
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ModalActionButton(
                            icon = Icons.Rounded.Sync,
                            label = null,
                            contentDescription = "Sync",
                            connectedPosition = ConnectedButtonPosition.START,
                            testTag = "manage_sync",
                            modifier = Modifier.weight(1f),
                            onClick = { onSyncNow(volume) }
                        )
                        ModalActionButton(
                            icon = Icons.Rounded.PersonAdd,
                            label = null,
                            contentDescription = "Add second account",
                            connectedPosition = ConnectedButtonPosition.MIDDLE,
                            testTag = "manage_add_second_account",
                            modifier = Modifier.weight(1f),
                            onClick = { onAddSecondAccount(volume) }
                        )
                        ModalActionButton(
                            icon = Icons.Rounded.DeleteOutline,
                            label = "Remove Mounted Volume",
                            destructive = true,
                            connectedPosition = ConnectedButtonPosition.END,
                            testTag = "manage_remove_volume",
                            modifier = Modifier.weight(2f),
                            onClick = { confirmDelete = true }
                        )
                    }
                }
            }
        }
    }
}
