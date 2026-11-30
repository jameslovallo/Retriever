package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.model.BrowserEntry
import com.example.model.BrowserLocation
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderDestinationSheet(
    title: String,
    storages: List<StorageVolumeInfo>,
    loadChildren: suspend (BrowserLocation.Directory) -> List<BrowserEntry>,
    onConfirmDestination: (BrowserLocation.Directory) -> Unit,
    onDismiss: () -> Unit,
    confirmLabel: String = title,
    subtitle: String? = null,
    isBusy: Boolean = false
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var currentDir by remember { mutableStateOf<BrowserLocation.Directory?>(null) }
    var folders by remember { mutableStateOf<List<BrowserEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(currentDir) {
        val dir = currentDir
        if (dir == null) {
            folders = emptyList()
        } else {
            loading = true
            folders = loadChildren(dir)
            loading = false
        }
    }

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
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val activeDir = currentDir
                if (activeDir != null) {
                    IconButton(
                        onClick = {
                            if (activeDir.storage.kind == StorageKind.SAF_TREE) {
                                currentDir = if (activeDir.safTrail.isEmpty()) {
                                    null
                                } else {
                                    BrowserLocation.Directory(
                                        storage = activeDir.storage,
                                        safTrail = activeDir.safTrail.dropLast(1)
                                    )
                                }
                            } else {
                                val clean = activeDir.relativePath.trim('/')
                                currentDir = if (clean.isEmpty()) {
                                    null
                                } else {
                                    BrowserLocation.Directory(
                                        activeDir.storage,
                                        clean.substringBeforeLast('/', "")
                                    )
                                }
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up")
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeDir?.let {
                            when {
                                it.safTrail.isNotEmpty() -> it.safTrail.last().second
                                it.relativePath.isBlank() -> it.storage.name
                                else -> it.relativePath.substringAfterLast('/')
                            }
                        } ?: title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (currentDir == null) {
                    items(storages.filter { it.isLinkedSaf }, key = { it.id }) { storage ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { currentDir = BrowserLocation.Directory(storage, "") }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = storageIcon(storage),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(storage.name, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                } else if (loading) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                    }
                } else if (folders.isEmpty()) {
                    item {
                        Text(
                            text = "No subfolders",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    items(folders, key = { it.id }) { folder ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    val cur = currentDir ?: return@clickable
                                    if (cur.storage.kind == StorageKind.SAF_TREE) {
                                        currentDir = BrowserLocation.Directory(
                                            storage = cur.storage,
                                            relativePath = folder.path,
                                            safTrail = cur.safTrail + (folder.path to folder.name)
                                        )
                                    } else {
                                        val nextRel = if (cur.relativePath.isBlank()) {
                                            folder.name
                                        } else {
                                            "${cur.relativePath.trim('/')}/${folder.name}"
                                        }
                                        currentDir = BrowserLocation.Directory(cur.storage, nextRel)
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(folder.name, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }

            currentDir?.let { dest ->
                Spacer(Modifier.size(2.dp))
                Button(
                    onClick = { onConfirmDestination(dest) },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(confirmLabel)
                }
            }
        }
    }
}
