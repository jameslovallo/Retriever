package com.example.ui.components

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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
    onRename: (String, String, (String?) -> Unit) -> Unit,
    onSyncNow: (MountedRemote) -> Unit,
    onAddSecondAccount: (MountedRemote) -> Unit,
    onBrowseVolume: (MountedRemote) -> Unit,
    onDelete: (MountedRemote) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var editingName by remember(volume.id) { mutableStateOf(false) }
    var draftName by remember(volume.id, volume.volumeName) { mutableStateOf(volume.volumeName) }
    var renameError by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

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

            if (editingName) {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = {
                        draftName = it
                        renameError = null
                    },
                    label = { Text("Unique Volume Name") },
                    isError = renameError != null,
                    supportingText = renameError?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ModalActionButton(
                        icon = Icons.Rounded.Close,
                        label = "Cancel",
                        testTag = "manage_rename_cancel",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            editingName = false
                            draftName = volume.volumeName
                            renameError = null
                        }
                    )
                    ModalActionButton(
                        icon = Icons.Rounded.Check,
                        label = "Save",
                        testTag = "manage_rename_save",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onRename(volume.id, draftName) { err ->
                                if (err == null) {
                                    editingName = false
                                } else {
                                    renameError = err
                                }
                            }
                        }
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ModalActionButton(
                        icon = Icons.Rounded.FolderOpen,
                        label = "Browse",
                        testTag = "manage_browse",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onDismiss()
                            onBrowseVolume(volume)
                        }
                    )

                    ModalActionButton(
                        icon = Icons.Rounded.Sync,
                        label = "Sync",
                        testTag = "manage_sync",
                        modifier = Modifier.weight(1f),
                        onClick = { onSyncNow(volume) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ModalActionButton(
                        icon = Icons.Rounded.DriveFileRenameOutline,
                        label = "Rename",
                        testTag = "manage_rename",
                        modifier = Modifier.weight(1f),
                        onClick = { editingName = true },
                    )

                    ModalActionButton(
                        icon = Icons.Rounded.PersonAdd,
                        label = "Add 2nd Acct",
                        testTag = "manage_add_second_account",
                        modifier = Modifier.weight(1f),
                        onClick = { onAddSecondAccount(volume) }
                    )
                }
            }

            if (confirmDelete) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ModalActionButton(
                        icon = Icons.Rounded.Close,
                        label = "Keep Volume",
                        modifier = Modifier.weight(1f),
                        onClick = { confirmDelete = false }
                    )
                    ModalActionButton(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "Confirm Unmount",
                        modifier = Modifier.weight(1f),
                        destructive = true,
                        onClick = { onDelete(volume) },
                    )
                }
            } else {
                ModalActionButton(
                    icon = Icons.Rounded.DeleteOutline,
                    label = "Remove Mounted Volume",
                    modifier = Modifier.fillMaxWidth(),
                    destructive = true,
                    testTag = "manage_remove_volume",
                    onClick = { confirmDelete = true }
                )
            }
        }
    }
}
