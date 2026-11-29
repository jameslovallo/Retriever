package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.example.model.PinnedFavorite
import com.example.model.RenameToken
import com.example.model.ShortcutType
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesBrowserScreen(
    state: FileBrowserState,
    thumbnailManager: ThumbnailManager,
    onOpenCategory: (ShortcutType) -> Unit,
    onOpenPinnedFavorite: (PinnedFavorite) -> Unit,
    onOpenStorage: (StorageVolumeInfo) -> Unit,
    onOpenEntry: (BrowserEntry) -> Unit,
    onNavigateUp: () -> Boolean,
    onSelectViewMode: (FileViewMode) -> Unit,
    onSelectSortField: (FileSortField) -> Unit,
    onToggleSortDirection: () -> Unit,
    onUpdateShortcuts: (List<ShortcutType>) -> Unit,
    onRemovePinnedFavorite: (String) -> Unit,
    onToggleLocationFavorite: () -> Unit,
    onToggleEntryFavorite: (BrowserEntry) -> Unit,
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
    modifier: Modifier = Modifier,
    isPersistentSidebarOverride: Boolean? = null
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

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isTabletHeight = maxHeight >= 460.dp
        val computedPersistent = isTabletHeight &&
            (maxWidth >= 780.dp || (maxWidth > maxHeight && maxWidth >= 680.dp))
        val isPersistentSidebar = isPersistentSidebarOverride ?: computedPersistent

        LaunchedEffect(isHome, isPersistentSidebar) {
            if ((isHome || isPersistentSidebar) && drawerState.isOpen) {
                drawerState.close()
            }
        }

        BackHandler(
            enabled = (!isPersistentSidebar && drawerState.isOpen) ||
                state.selectedIds.isNotEmpty() ||
                !isHome
        ) {
            when {
                !isPersistentSidebar && drawerState.isOpen -> scope.launch { drawerState.close() }
                state.selectedIds.isNotEmpty() -> onClearSelection()
                else -> onNavigateUp()
            }
        }

        val browserScaffold: @Composable (Modifier) -> Unit = { contentModifier ->
            Scaffold(
                modifier = contentModifier,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                containerColor = MaterialTheme.colorScheme.background,
                floatingActionButtonPosition = FabPosition.Center,
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        ),
                        navigationIcon = {
                            if (!isHome && !isPersistentSidebar) {
                                IconButton(
                                    onClick = { scope.launch { drawerState.open() } },
                                    modifier = Modifier.testTag("drawer_menu_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Menu,
                                        contentDescription = "Open favorites & storage menu"
                                    )
                                }
                            }
                        },
                        title = {
                            Text(
                                text = state.title,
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
                                val favActive = state.isCurrentLocationFavorited
                                IconButton(
                                    onClick = onToggleLocationFavorite,
                                    modifier = Modifier.testTag("toggle_favorite_button")
                                ) {
                                    Icon(
                                        imageVector = if (favActive) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                        contentDescription = if (favActive) "Remove from Favorites" else "Add to Favorites",
                                        tint = if (favActive) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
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
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Modify selected"
                                )
                            },
                            text = {
                                Text("${state.selectedIds.size} selected")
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
                        FilesHomeGridContent(
                            shortcuts = state.shortcuts,
                            pinnedFavorites = state.pinnedFavorites,
                            storages = state.storages,
                            onShortcutClick = onOpenCategory,
                            onPinnedFavoriteClick = onOpenPinnedFavorite,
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

        if (isPersistentSidebar) {
            Row(modifier = Modifier.fillMaxSize()) {
                PermanentDrawerSheet(
                    drawerContainerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .width(280.dp)
                        .fillMaxHeight()
                        .testTag("home_slide_drawer")
                ) {
                    FilesHomeListContent(
                        shortcuts = state.shortcuts,
                        pinnedFavorites = state.pinnedFavorites,
                        storages = state.storages,
                        currentLocation = state.location,
                        onShortcutClick = onOpenCategory,
                        onPinnedFavoriteClick = onOpenPinnedFavorite,
                        onStorageClick = onOpenStorage,
                        onCustomizeClick = { showCustomizeSheet = true },
                        tagPrefix = "drawer_"
                    )
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                browserScaffold(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = !isHome,
                modifier = Modifier.fillMaxSize(),
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .width(300.dp)
                            .testTag("home_slide_drawer")
                    ) {
                        FilesHomeListContent(
                            shortcuts = state.shortcuts,
                            pinnedFavorites = state.pinnedFavorites,
                            storages = state.storages,
                            currentLocation = state.location,
                            onShortcutClick = { shortcut ->
                                scope.launch { drawerState.close() }
                                onOpenCategory(shortcut)
                            },
                            onPinnedFavoriteClick = { fav ->
                                scope.launch { drawerState.close() }
                                onOpenPinnedFavorite(fav)
                            },
                            onStorageClick = { storage ->
                                scope.launch { drawerState.close() }
                                onOpenStorage(storage)
                            },
                            onCustomizeClick = { showCustomizeSheet = true },
                            tagPrefix = "drawer_"
                        )
                    }
                }
            ) {
                browserScaffold(Modifier.fillMaxSize())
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
            pinnedFavorites = state.pinnedFavorites,
            onUpdateShortcuts = onUpdateShortcuts,
            onRemovePinnedFavorite = onRemovePinnedFavorite,
            onDismiss = { showCustomizeSheet = false }
        )
    }

    if (showActionsSheet && state.selectedEntries.isNotEmpty()) {
        val selected = state.selectedEntries
        val single = selected.singleOrNull()
        SelectionActionsSheet(
            selectedEntries = selected,
            isSingleFavorited = single?.let { state.isEntryFavorited(it) } == true,
            onToggleFavorite = { single?.let(onToggleEntryFavorite) },
            onShare = { onShareEntries(selected) },
            onOpenWith = { single?.let(onOpenSingleFile) },
            onRenameSingle = { renameTarget = single },
            onBatchRename = { showBatchRenameSheet = true },
            onCompress = { showCompressDialog = true },
            onExtract = { single?.let(onExtractArchive) },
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
private fun FilesHomeGridContent(
    shortcuts: List<ShortcutType>,
    pinnedFavorites: List<PinnedFavorite>,
    storages: List<StorageVolumeInfo>,
    onShortcutClick: (ShortcutType) -> Unit,
    onPinnedFavoriteClick: (PinnedFavorite) -> Unit,
    onStorageClick: (StorageVolumeInfo) -> Unit,
    onCustomizeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(2) }) {
            FavoritesSectionHeader(
                onCustomizeClick = onCustomizeClick,
                tagPrefix = ""
            )
        }

        items(shortcuts, key = { it.id }) { shortcut ->
            ElevatedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable { onShortcutClick(shortcut) }
                    .testTag("shortcut_card_${shortcut.id.lowercase()}"),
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

        items(pinnedFavorites, key = { it.id }) { fav ->
            ElevatedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable { onPinnedFavoriteClick(fav) }
                    .testTag("pinned_favorite_card_${fav.id}"),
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
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (fav.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Text(
                        text = fav.label,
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
            StorageRowCard(
                storage = storage,
                onClick = { onStorageClick(storage) },
                modifier = Modifier.testTag("storage_card_${storage.id}")
            )
        }
    }
}

@Composable
private fun FilesHomeListContent(
    shortcuts: List<ShortcutType>,
    pinnedFavorites: List<PinnedFavorite>,
    storages: List<StorageVolumeInfo>,
    currentLocation: BrowserLocation,
    onShortcutClick: (ShortcutType) -> Unit,
    onPinnedFavoriteClick: (PinnedFavorite) -> Unit,
    onStorageClick: (StorageVolumeInfo) -> Unit,
    onCustomizeClick: () -> Unit,
    tagPrefix: String
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item {
            FavoritesSectionHeader(
                onCustomizeClick = onCustomizeClick,
                tagPrefix = tagPrefix
            )
        }

        items(shortcuts, key = { it.id }) { shortcut ->
            val isActive = currentLocation is BrowserLocation.Category && currentLocation.shortcut == shortcut
            SidebarItemRow(
                icon = shortcutIcon(shortcut),
                label = shortcut.label,
                isActive = isActive,
                onClick = { onShortcutClick(shortcut) },
                modifier = Modifier.testTag("${tagPrefix}shortcut_card_${shortcut.id.lowercase()}")
            )
        }

        items(pinnedFavorites, key = { it.id }) { fav ->
            val isActive = currentLocation is BrowserLocation.Directory &&
                currentLocation.storage.id == fav.storageId &&
                currentLocation.relativePath.trim('/') == fav.relativePath.trim('/')
            SidebarItemRow(
                icon = if (fav.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Star,
                label = fav.label,
                isActive = isActive,
                onClick = { onPinnedFavoriteClick(fav) },
                modifier = Modifier.testTag("${tagPrefix}pinned_favorite_${fav.id}")
            )
        }

        item {
            Text(
                text = stringResource(R.string.storages_label),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 14.dp, bottom = 4.dp)
            )
        }

        items(storages, key = { it.id }) { storage ->
            val isActive = currentLocation is BrowserLocation.Directory &&
                currentLocation.storage.id == storage.id
            val subtitle = when {
                !storage.isLinkedSaf -> "Tap to link folder"
                storage.freeBytes != null -> "${FileBrowserRepository.formatCompactBytes(storage.freeBytes)} free"
                else -> null
            }
            SidebarItemRow(
                icon = storageIcon(storage),
                label = storage.name,
                subtitle = subtitle,
                isActive = isActive,
                onClick = { onStorageClick(storage) },
                modifier = Modifier.testTag("${tagPrefix}storage_card_${storage.id}")
            )
        }
    }
}

@Composable
private fun SidebarItemRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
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
}

@Composable
private fun FavoritesSectionHeader(
    onCustomizeClick: () -> Unit,
    tagPrefix: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.categories_label),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("${tagPrefix}favorites_header")
        )
        IconButton(
            onClick = onCustomizeClick,
            modifier = Modifier.testTag("${tagPrefix}customize_shortcuts_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "Edit favorites",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StorageRowCard(
    storage: StorageVolumeInfo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ElevatedCard(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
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
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = storageIcon(storage),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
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
                val subtitle = when {
                    !storage.isLinkedSaf -> "Tap to link folder"
                    storage.freeBytes != null -> "${FileBrowserRepository.formatCompactBytes(storage.freeBytes)} free"
                    else -> null
                }
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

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
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    val currentEntries by rememberUpdatedState(entries)
    val currentSelectedIds by rememberUpdatedState(selectedIds)
    val currentOnSelectionChanged by rememberUpdatedState(onSelectionChanged)

    var autoScrollDelta by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(autoScrollDelta, viewMode) {
        if (autoScrollDelta != 0f) {
            while (autoScrollDelta != 0f) {
                if (viewMode == FileViewMode.LIST) {
                    listState.scrollBy(autoScrollDelta)
                } else {
                    gridState.scrollBy(autoScrollDelta)
                }
                delay(16L)
            }
        }
    }

    fun findHitIndex(pos: Offset): Int? {
        return if (viewMode == FileViewMode.LIST) {
            val info = listState.layoutInfo
            val exact = info.visibleItemsInfo.firstOrNull { item ->
                pos.y >= item.offset && pos.y <= item.offset + item.size
            }?.index
            if (exact != null) return exact
            val visible = info.visibleItemsInfo
            when {
                visible.isEmpty() -> null
                pos.y < visible.first().offset -> visible.first().index
                else -> visible.last().index
            }
        } else {
            val info = gridState.layoutInfo
            val exact = info.visibleItemsInfo.firstOrNull { item ->
                val x = item.offset.x
                val y = item.offset.y
                pos.x >= x && pos.x <= x + item.size.width &&
                    pos.y >= y && pos.y <= y + item.size.height
            }?.index
            if (exact != null) return exact
            // Fallback: find nearest visible item on the same row or nearest overall
            val visible = info.visibleItemsInfo
            if (visible.isEmpty()) return null
            visible.minByOrNull { item ->
                val cx = item.offset.x + item.size.width / 2f
                val cy = item.offset.y + item.size.height / 2f
                val dx = pos.x - cx
                val dy = pos.y - cy
                dx * dx + dy * dy
            }?.index
        }
    }

    fun viewportHeight(): Float {
        return if (viewMode == FileViewMode.LIST) {
            listState.layoutInfo.viewportSize.height.toFloat()
        } else {
            gridState.layoutInfo.viewportSize.height.toFloat()
        }
    }

    // Never key on selectedIds or entries so selection updates never interrupt an active drag gesture.
    val selectionGestureModifier = Modifier.pointerInput(viewMode) {
        val edgeZonePx = with(density) { 56.dp.toPx() }
        val maxScrollStepPx = with(density) { 18.dp.toPx() }

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val holdTimeoutMs = if (currentSelectedIds.isNotEmpty()) 220L else viewConfiguration.longPressTimeoutMillis

            val endedEarly = withTimeoutOrNull(holdTimeoutMs) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                    if (!change.pressed) return@withTimeoutOrNull true
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                        return@withTimeoutOrNull true
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                true
            }

            if (endedEarly != null) {
                // Normal tap or scroll; do not consume so clickable / Lazy scroll works cleanly.
                return@awaitEachGesture
            }

            val anchorIdx = findHitIndex(down.position)
            val snapshot = currentEntries
            if (anchorIdx == null || anchorIdx !in snapshot.indices) {
                return@awaitEachGesture
            }

            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            val baseSelection = currentSelectedIds
            var lastHitIdx = anchorIdx
            currentOnSelectionChanged(baseSelection + snapshot[anchorIdx].id)

            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed) {
                        change?.consume()
                        break
                    }
                    change.consume()

                    val vpHeight = viewportHeight()
                    autoScrollDelta = when {
                        change.position.y < edgeZonePx -> -maxScrollStepPx
                        vpHeight > 0f && change.position.y > vpHeight - edgeZonePx -> maxScrollStepPx
                        else -> 0f
                    }

                    val latestEntries = currentEntries
                    val curIdx = findHitIndex(change.position)
                    if (curIdx != null && curIdx in latestEntries.indices && curIdx != lastHitIdx) {
                        lastHitIdx = curIdx
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val start = minOf(anchorIdx, curIdx).coerceAtLeast(0)
                        val end = maxOf(anchorIdx, curIdx).coerceAtMost(latestEntries.lastIndex)
                        val rangeIds = (start..end).map { latestEntries[it].id }
                        currentOnSelectionChanged(baseSelection + rangeIds)
                    }
                }
            } finally {
                autoScrollDelta = 0f
            }
        }
    }

    if (viewMode == FileViewMode.LIST) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(selectionGestureModifier)
                .testTag("file_list_view"),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            itemsIndexed(entries, key = { _, item -> item.id }) { index, entry ->
                val isSelected = entry.id in selectedIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onEntryTap(entry) }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("browser_entry_${index}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FileThumbnailBox(
                        entry = entry,
                        thumbnailManager = thumbnailManager,
                        size = 46.dp,
                        cornerRadius = 12.dp,
                        isSelected = isSelected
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
                }
            }
        }
    } else {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 100.dp),
            modifier = Modifier
                .fillMaxSize()
                .then(selectionGestureModifier)
                .testTag("file_grid_view"),
            contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 92.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(entries, key = { _, item -> item.id }) { index, entry ->
                val isSelected = entry.id in selectedIds
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onEntryTap(entry) }
                        .padding(horizontal = 2.dp, vertical = 4.dp)
                        .testTag("browser_entry_${index}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FileThumbnailBox(
                        entry = entry,
                        thumbnailManager = thumbnailManager,
                        size = 76.dp,
                        cornerRadius = 18.dp,
                        isSelected = isSelected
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
