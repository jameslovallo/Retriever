package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.files.FileBrowserRepository
import com.example.files.ThumbnailManager
import com.example.model.BrowserEntry
import com.example.model.BrowserLocation
import com.example.model.FileSortField
import com.example.model.FileViewMode
import com.example.model.RenameToken
import com.example.model.ShortcutType
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo
import com.example.ui.FileBrowserState
import com.example.ui.components.BatchRenameSheet
import com.example.ui.components.FileSortModalSheet
import com.example.ui.components.FileThumbnailBox
import com.example.ui.components.FolderDestinationSheet
import com.example.ui.components.SelectionActionsSheet
import com.example.ui.components.ShortcutCustomizeSheet
import com.example.ui.components.formatCompactMeta
import com.example.ui.components.shortcutContainerColor
import com.example.ui.components.shortcutContentColor
import com.example.ui.components.shortcutIcon
import com.example.ui.components.storageIcon
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesBrowserScreen(
    state: FileBrowserState,
    thumbnailManager: ThumbnailManager,
    onOpenHome: () -> Unit,
    onOpenCategory: (ShortcutType) -> Unit,
    onOpenStorage: (StorageVolumeInfo) -> Unit,
    onOpenEntry: (BrowserEntry) -> Unit,
    onNavigateUp: () -> Boolean,
    onSelectViewMode: (FileViewMode) -> Unit,
    onSelectSortField: (FileSortField) -> Unit,
    onToggleSortDirection: () -> Unit,
    onUpdateShortcuts: (List<ShortcutType>) -> Unit,
    onToggleSelection: (String) -> Unit,
    onSetSelection: (Set<String>) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameEntry: (BrowserEntry, String) -> Unit,
    onBatchRename: (List<BrowserEntry>, List<RenameToken>) -> Unit,
    onDeleteEntries: (List<BrowserEntry>) -> Unit,
    onCompressEntries: (List<BrowserEntry>, String) -> Unit,
    onExtractArchive: (BrowserEntry) -> Unit,
    onTransferEntries: (List<BrowserEntry>, BrowserLocation.Directory, Boolean) -> Unit,
    onShareEntries: (List<BrowserEntry>) -> Unit,
    onOpenSingleFile: (BrowserEntry) -> Unit,
    loadFolderChildren: suspend (BrowserLocation.Directory) -> List<BrowserEntry>,
    modifier: Modifier = Modifier
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val isHome = state.location is BrowserLocation.Home

    var showSortSheet by remember { mutableStateOf(false) }
    var showCustomizeSheet by remember { mutableStateOf(false) }
    var showActionsSheet by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<BrowserEntry?>(null) }
    var showBatchRenameSheet by remember { mutableStateOf(false) }
    var showCompressDialog by remember { mutableStateOf(false) }
    var transferModeIsMove by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(isHome) {
        if (isHome && drawerState.isOpen) {
            drawerState.close()
        }
    }

    BackHandler(enabled = drawerState.isOpen || state.selectedIds.isNotEmpty() || !isHome) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            state.selectedIds.isNotEmpty() -> onClearSelection()
            else -> onNavigateUp()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !isHome,
        modifier = modifier.fillMaxSize(),
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .width(320.dp)
                    .testTag("home_slide_drawer")
            ) {
                FilesHomeContent(
                    shortcuts = state.shortcuts,
                    storages = state.storages,
                    onShortcutClick = { shortcut ->
                        scope.launch { drawerState.close() }
                        onOpenCategory(shortcut)
                    },
                    onStorageClick = { storage ->
                        scope.launch { drawerState.close() }
                        onOpenStorage(storage)
                    },
                    onCustomizeClick = { showCustomizeSheet = true },
                    contentPadding = PaddingValues(16.dp),
                    tagPrefix = "drawer_"
                )
            }
        }
    ) {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    navigationIcon = {
                        if (!isHome) {
                            IconButton(
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier.testTag("drawer_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Menu,
                                    contentDescription = "Open home menu"
                                )
                            }
                        }
                    },
                    title = {
                        Text(
                            text = if (state.selectedIds.isNotEmpty()) {
                                "${state.selectedIds.size} selected"
                            } else {
                                state.title
                            },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    actions = {
                        if (state.selectedIds.isNotEmpty()) {
                            IconButton(
                                onClick = onClearSelection,
                                modifier = Modifier.testTag("clear_selection_button")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
                            }
                        } else if (!isHome) {
                            IconButton(
                                onClick = { showSortSheet = true },
                                modifier = Modifier.testTag("view_sort_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = "View and sort options"
                                )
                            }
                        }
                    }
                )
            },
            floatingActionButton = {
                AnimatedVisibility(
                    visible = state.selectedIds.isNotEmpty() && !isHome,
                    enter = scaleIn() + fadeIn(),
                    exit = scaleOut() + fadeOut()
                ) {
                    ExtendedFloatingActionButton(
                        onClick = { showActionsSheet = true },
                        shape = CircleShape,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        icon = {
                            Icon(Icons.Rounded.MoreHoriz, contentDescription = null)
                        },
                        text = {
                            Text("${state.selectedIds.size}")
                        },
                        modifier = Modifier.testTag("selection_fab")
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isHome) {
                    FilesHomeContent(
                        shortcuts = state.shortcuts,
                        storages = state.storages,
                        onShortcutClick = onOpenCategory,
                        onStorageClick = onOpenStorage,
                        onCustomizeClick = { showCustomizeSheet = true },
                        modifier = Modifier.testTag("files_home_view")
                    )
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (state.isBusy || state.isLoading) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        if (state.entries.isEmpty() && !state.isLoading) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("empty_folder_state"),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FolderOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(40.dp)
                                    )
                                    Text(
                                        text = "Empty",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            DirectoryEntriesView(
                                entries = state.entries,
                                viewMode = state.viewMode,
                                selectedIds = state.selectedIds,
                                thumbnailManager = thumbnailManager,
                                onEntryTap = { entry ->
                                    if (state.selectedIds.isNotEmpty()) {
                                        onToggleSelection(entry.id)
                                    } else {
                                        onOpenEntry(entry)
                                    }
                                },
                                onSelectionChanged = onSetSelection
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSortSheet) {
        FileSortModalSheet(
            viewMode = state.viewMode,
            sortConfig = state.sortConfig,
            canCreateFolder = state.location is BrowserLocation.Directory,
            onSelectViewMode = onSelectViewMode,
            onSelectSortField = onSelectSortField,
            onToggleSortDirection = onToggleSortDirection,
            onCreateFolderClick = { showNewFolderDialog = true },
            onDismiss = { showSortSheet = false }
        )
    }

    if (showCustomizeSheet) {
        ShortcutCustomizeSheet(
            currentShortcuts = state.shortcuts,
            onUpdateShortcuts = onUpdateShortcuts,
            onDismiss = { showCustomizeSheet = false }
        )
    }

    if (showActionsSheet && state.selectedEntries.isNotEmpty()) {
        val selected = state.selectedEntries
        SelectionActionsSheet(
            selectedEntries = selected,
            onShare = { onShareEntries(selected) },
            onOpenWith = { selected.firstOrNull()?.let(onOpenSingleFile) },
            onRenameSingle = { renameTarget = selected.firstOrNull() },
            onBatchRename = { showBatchRenameSheet = true },
            onCompress = { showCompressDialog = true },
            onExtract = { selected.firstOrNull()?.let(onExtractArchive) },
            onCopyTo = { transferModeIsMove = false },
            onMoveTo = { transferModeIsMove = true },
            onSelectAll = onSelectAll,
            onDeleteConfirm = { onDeleteEntries(selected) },
            onDismiss = { showActionsSheet = false }
        )
    }

    if (showNewFolderDialog) {
        SingleInputDialog(
            title = "New folder",
            initialValue = "",
            confirmLabel = "Create",
            onConfirm = { name ->
                showNewFolderDialog = false
                onCreateFolder(name)
            },
            onDismiss = { showNewFolderDialog = false }
        )
    }

    renameTarget?.let { entry ->
        SingleInputDialog(
            title = "Rename",
            initialValue = entry.name,
            confirmLabel = "Save",
            onConfirm = { newName ->
                renameTarget = null
                onRenameEntry(entry, newName)
            },
            onDismiss = { renameTarget = null }
        )
    }

    if (showBatchRenameSheet && state.selectedEntries.size > 1) {
        BatchRenameSheet(
            entries = state.selectedEntries,
            onConfirm = { tokens ->
                showBatchRenameSheet = false
                onBatchRename(state.selectedEntries, tokens)
            },
            onDismiss = { showBatchRenameSheet = false }
        )
    }

    if (showCompressDialog && state.selectedEntries.isNotEmpty()) {
        val defaultZipName = if (state.selectedEntries.size == 1) {
            "${state.selectedEntries.first().name.substringBeforeLast('.')}.zip"
        } else {
            "Archive.zip"
        }
        SingleInputDialog(
            title = "Archive",
            initialValue = defaultZipName,
            confirmLabel = "Compress",
            onConfirm = { zipName ->
                showCompressDialog = false
                onCompressEntries(state.selectedEntries, zipName)
            },
            onDismiss = { showCompressDialog = false }
        )
    }

    transferModeIsMove?.let { isMove ->
        FolderDestinationSheet(
            title = if (isMove) "Move here" else "Copy here",
            storages = state.storages,
            loadChildren = loadFolderChildren,
            onConfirmDestination = { dest ->
                transferModeIsMove = null
                onTransferEntries(state.selectedEntries, dest, isMove)
            },
            onDismiss = { transferModeIsMove = null }
        )
    }
}

@Composable
private fun FilesHomeContent(
    shortcuts: List<ShortcutType>,
    storages: List<StorageVolumeInfo>,
    onShortcutClick: (ShortcutType) -> Unit,
    onStorageClick: (StorageVolumeInfo) -> Unit,
    onCustomizeClick: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
    tagPrefix: String = "",
    modifier: Modifier = Modifier
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(2) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.categories_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                IconButton(
                    onClick = onCustomizeClick,
                    modifier = Modifier.testTag("${tagPrefix}customize_shortcuts_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Customize shortcuts",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(shortcuts, key = { it.id }) { shortcut ->
            ElevatedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable { onShortcutClick(shortcut) }
                    .testTag("${tagPrefix}shortcut_card_${shortcut.id.lowercase()}"),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = shortcutContainerColor(shortcut),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = shortcutIcon(shortcut),
                                contentDescription = null,
                                tint = shortcutContentColor(shortcut),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Text(
                        text = shortcut.label,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        item(span = { GridItemSpan(2) }) {
            Text(
                text = stringResource(R.string.storages_label),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)
            )
        }

        items(storages, key = { it.id }, span = { GridItemSpan(2) }) { storage ->
            ElevatedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable { onStorageClick(storage) }
                    .testTag("${tagPrefix}storage_card_${storage.id}"),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        color = when (storage.kind) {
                            StorageKind.INTERNAL -> MaterialTheme.colorScheme.primaryContainer
                            StorageKind.EXTERNAL -> MaterialTheme.colorScheme.secondaryContainer
                            StorageKind.REMOTE -> MaterialTheme.colorScheme.tertiaryContainer
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = storageIcon(storage),
                                contentDescription = null,
                                tint = when (storage.kind) {
                                    StorageKind.INTERNAL -> MaterialTheme.colorScheme.onPrimaryContainer
                                    StorageKind.EXTERNAL -> MaterialTheme.colorScheme.onSecondaryContainer
                                    StorageKind.REMOTE -> MaterialTheme.colorScheme.onTertiaryContainer
                                }
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = storage.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        storage.freeBytes?.let { free ->
                            val freeText = "${FileBrowserRepository.formatCompactBytes(free)} free"
                            Text(
                                text = freeText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DirectoryEntriesView(
    entries: List<BrowserEntry>,
    viewMode: FileViewMode,
    selectedIds: Set<String>,
    thumbnailManager: ThumbnailManager,
    onEntryTap: (BrowserEntry) -> Unit,
    onSelectionChanged: (Set<String>) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val itemBounds = remember(entries) { mutableStateMapOf<Int, Rect>() }

    val dragModifier = Modifier.pointerInput(entries, selectedIds) {
        var anchorIdx: Int? = null
        var lastHoveredIdx: Int? = null
        var baseSelection: Set<String> = emptySet()

        detectDragGesturesAfterLongPress(
            onDragStart = { offset ->
                val hitIdx = itemBounds.entries.firstOrNull { it.value.contains(offset) }?.key
                if (hitIdx != null && hitIdx in entries.indices) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    anchorIdx = hitIdx
                    lastHoveredIdx = hitIdx
                    baseSelection = selectedIds
                    onSelectionChanged(baseSelection + entries[hitIdx].id)
                }
            },
            onDrag = { change, _ ->
                val startIdx = anchorIdx ?: return@detectDragGesturesAfterLongPress
                val hitIdx = itemBounds.entries.firstOrNull { it.value.contains(change.position) }?.key
                if (hitIdx != null && hitIdx != lastHoveredIdx) {
                    lastHoveredIdx = hitIdx
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val range = minOf(startIdx, hitIdx)..maxOf(startIdx, hitIdx)
                    val rangeIds = range.map { entries[it].id }
                    onSelectionChanged(baseSelection + rangeIds)
                }
            },
            onDragEnd = {
                anchorIdx = null
                lastHoveredIdx = null
            },
            onDragCancel = {
                anchorIdx = null
                lastHoveredIdx = null
            }
        )
    }

    if (viewMode == FileViewMode.LIST) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(dragModifier)
                .testTag("file_list_view"),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(entries, key = { _, item -> item.id }) { index, entry ->
                val isSelected = entry.id in selectedIds
                Surface(
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            itemBounds[index] = coords.boundsInParent()
                        }
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onEntryTap(entry) }
                        .testTag("browser_entry_${index}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FileThumbnailBox(
                            entry = entry,
                            thumbnailManager = thumbnailManager,
                            size = 46.dp,
                            cornerRadius = 12.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatCompactMeta(entry),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 104.dp),
            modifier = Modifier
                .fillMaxSize()
                .then(dragModifier)
                .testTag("file_grid_view"),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 92.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(entries, key = { _, item -> item.id }) { index, entry ->
                val isSelected = entry.id in selectedIds
                Surface(
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            itemBounds[index] = coords.boundsInParent()
                        }
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onEntryTap(entry) }
                        .testTag("browser_entry_${index}")
                ) {
                    Box(modifier = Modifier.padding(10.dp)) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FileThumbnailBox(
                                entry = entry,
                                thumbnailManager = thumbnailManager,
                                size = 76.dp,
                                cornerRadius = 16.dp
                            )
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                minLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SingleInputDialog(
    title: String,
    initialValue: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(value) },
                enabled = value.isNotBlank()
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
