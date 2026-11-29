package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.files.SafDriveBridge
import com.example.files.ThumbnailManager
import com.example.model.BrowserEntry
import com.example.model.BrowserLocation
import com.example.model.FileSortField
import com.example.model.FileViewMode
import com.example.model.GoogleDriveSafStatus
import com.example.model.MountedRemote
import com.example.model.PinnedFavorite
import com.example.model.ProviderCategory
import com.example.model.RcloneProvider
import com.example.model.RcloneProviderCatalog
import com.example.model.RenameToken
import com.example.model.ShortcutType
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo
import com.example.ui.RoverUiState
import com.example.ui.components.MountProviderSheet
import com.example.ui.components.VolumeManageSheet
import com.example.ui.components.iconForProvider
import kotlinx.coroutines.launch
import java.util.Locale

private sealed interface ActiveRemoteCard {
    val sortName: String

    data class Rclone(val volume: MountedRemote) : ActiveRemoteCard {
        override val sortName: String = volume.volumeName
    }

    data class DriveSaf(val status: GoogleDriveSafStatus) : ActiveRemoteCard {
        override val sortName: String = status.label
    }
}

@Composable
fun RoverHomeScreen(
    uiState: RoverUiState,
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
    onShareEntries: (List<BrowserEntry>, (Intent) -> Unit) -> Unit,
    onOpenSingleFile: (BrowserEntry, (Intent) -> Unit) -> Unit,
    loadFolderChildren: suspend (BrowserLocation.Directory) -> List<BrowserEntry>,
    onBrowseRemoteVolume: (MountedRemote) -> Unit,
    onRequestLinkGoogleDriveSaf: (String?) -> Unit,
    onUnlinkGoogleDriveSaf: () -> Unit,
    onSearchChange: (String) -> Unit,
    onCategorySelect: (ProviderCategory?) -> Unit,
    onProviderClick: (RcloneProvider) -> Unit,
    onVolumeClick: (MountedRemote) -> Unit,
    onDismissAuthSheet: () -> Unit,
    onAuthFieldChange: (String, String) -> Unit,
    onAuthTokenJsonChange: (String) -> Unit,
    onStartBrowserOAuth: ((String) -> Unit) -> Unit,
    onCancelBrowserOAuth: () -> Unit,
    onProceedToNaming: () -> Unit,
    onBackToAuth: () -> Unit,
    onVolumeNameChange: (String) -> Unit,
    onAccountLabelChange: (String) -> Unit,
    onConfirmMount: () -> Unit,
    onAddAnotherAccount: (RcloneProvider) -> Unit,
    onDismissManageSheet: () -> Unit,
    onToggleMount: (MountedRemote) -> Unit,
    onRenameVolume: (String, String, (String?) -> Unit) -> Unit,
    onSyncVolume: (MountedRemote) -> Unit,
    onAddSecondAccountFromVolume: (MountedRemote) -> Unit,
    onDeleteVolume: (MountedRemote) -> Unit,
    onClearStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val scope = rememberCoroutineScope()
    var showGoogleDriveSafSheet by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onClearStatus()
        }
    }

    BackHandler(enabled = pagerState.currentPage == 1) {
        scope.launch { pagerState.animateScrollToPage(0) }
    }

    val countsByProvider = remember(uiState.mountedRemotes) {
        uiState.mountedRemotes.groupingBy { it.providerId.lowercase() }.eachCount()
    }

    fun handleStorageSelect(storage: StorageVolumeInfo) {
        if (storage.kind == StorageKind.SAF_TREE && !storage.isLinkedSaf) {
            showGoogleDriveSafSheet = true
        } else {
            onOpenStorage(storage)
            scope.launch { pagerState.animateScrollToPage(0) }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isTabletSize = minOf(maxWidth, maxHeight) >= 540.dp
        val isPersistentSidebar = isTabletSize &&
            (maxWidth >= 800.dp || (maxWidth > maxHeight && maxWidth >= 720.dp))

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = pagerState.currentPage == 0,
                    onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                    icon = {
                        Icon(
                            imageVector = if (pagerState.currentPage == 0) {
                                Icons.Rounded.FolderOpen
                            } else {
                                Icons.Outlined.FolderOpen
                            },
                            contentDescription = null
                        )
                    },
                    label = { Text(stringResource(R.string.tab_files_label)) },
                    alwaysShowLabel = true,
                    modifier = Modifier.testTag("tab_files")
                )

                NavigationBarItem(
                    selected = pagerState.currentPage == 1,
                    onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                    icon = {
                        Icon(
                            imageVector = if (pagerState.currentPage == 1) {
                                Icons.Rounded.CloudQueue
                            } else {
                                Icons.Outlined.CloudQueue
                            },
                            contentDescription = null
                        )
                    },
                    label = { Text(stringResource(R.string.tab_remotes_label)) },
                    alwaysShowLabel = true,
                    modifier = Modifier.testTag("tab_remotes")
                )
            }
        }
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) { page ->
            when (page) {
                0 -> FilesBrowserScreen(
                    state = uiState.browser,
                    thumbnailManager = thumbnailManager,
                    onOpenCategory = onOpenCategory,
                    onOpenPinnedFavorite = onOpenPinnedFavorite,
                    onOpenStorage = ::handleStorageSelect,
                    onOpenEntry = onOpenEntry,
                    onNavigateUp = onNavigateUp,
                    onSelectViewMode = onSelectViewMode,
                    onSelectSortField = onSelectSortField,
                    onToggleSortDirection = onToggleSortDirection,
                    onUpdateShortcuts = onUpdateShortcuts,
                    onRemovePinnedFavorite = onRemovePinnedFavorite,
                    onToggleLocationFavorite = onToggleLocationFavorite,
                    onToggleEntryFavorite = onToggleEntryFavorite,
                    onToggleSelection = onToggleSelection,
                    onSetSelection = onSetSelection,
                    onSelectAll = onSelectAll,
                    onClearSelection = onClearSelection,
                    onCreateFolder = onCreateFolder,
                    onRenameEntry = onRenameEntry,
                    onBatchRename = onBatchRename,
                    onDeleteEntries = onDeleteEntries,
                    onCompressEntries = onCompressEntries,
                    onExtractArchive = onExtractArchive,
                    onTransferEntries = onTransferEntries,
                    onShareEntries = { selected ->
                        onShareEntries(selected) { intent ->
                            runCatching { context.startActivity(intent) }
                        }
                    },
                    onOpenSingleFile = { entry ->
                        onOpenSingleFile(entry) { intent ->
                            runCatching { context.startActivity(intent) }
                        }
                    },
                    loadFolderChildren = loadFolderChildren,
                    isPersistentSidebarOverride = isPersistentSidebar
                )

                else -> RemotesTabContent(
                    uiState = uiState,
                    countsByProvider = countsByProvider,
                    onSearchChange = onSearchChange,
                    onCategorySelect = onCategorySelect,
                    onProviderClick = onProviderClick,
                    onVolumeClick = onVolumeClick,
                    onDriveSafClick = { showGoogleDriveSafSheet = true }
                )
            }
        }
    }
    }

    if (showGoogleDriveSafSheet) {
        GoogleDriveSafSheet(
            status = uiState.googleDriveSaf,
            onBrowseLinked = {
                showGoogleDriveSafSheet = false
                val driveStorage = uiState.browser.storages.firstOrNull {
                    it.id == SafDriveBridge.DRIVE_SAF_STORAGE_ID
                }
                if (driveStorage != null && driveStorage.isLinkedSaf) {
                    onOpenStorage(driveStorage)
                    scope.launch { pagerState.animateScrollToPage(0) }
                }
            },
            onLinkFolder = {
                showGoogleDriveSafSheet = false
                onRequestLinkGoogleDriveSaf(uiState.googleDriveSaf.authority)
            },
            onUnlink = {
                showGoogleDriveSafSheet = false
                onUnlinkGoogleDriveSaf()
            },
            onUseRcloneDrive = {
                showGoogleDriveSafSheet = false
                RcloneProviderCatalog.findById("drive")?.let(onProviderClick)
            },
            onDismiss = { showGoogleDriveSafSheet = false }
        )
    }

    if (uiState.authFlow.provider != null) {
        val existingCount = countsByProvider[uiState.authFlow.provider.id.lowercase()] ?: 0
        MountProviderSheet(
            state = uiState.authFlow,
            existingAccountCount = existingCount,
            onDismiss = onDismissAuthSheet,
            onFieldChange = onAuthFieldChange,
            onTokenJsonChange = onAuthTokenJsonChange,
            onStartBrowserOAuth = onStartBrowserOAuth,
            onCancelBrowserOAuth = onCancelBrowserOAuth,
            onProceedToNaming = onProceedToNaming,
            onBackToAuth = onBackToAuth,
            onVolumeNameChange = onVolumeNameChange,
            onAccountLabelChange = onAccountLabelChange,
            onConfirmMount = onConfirmMount,
            onAddAnotherAccount = onAddAnotherAccount,
            onBrowseVolume = {
                val mounted = uiState.authFlow.mountedSuccessVolume
                if (mounted != null) {
                    onBrowseRemoteVolume(mounted)
                    scope.launch { pagerState.animateScrollToPage(0) }
                }
            }
        )
    }

    uiState.managingVolume?.let { volume ->
        VolumeManageSheet(
            volume = volume,
            onDismiss = onDismissManageSheet,
            onToggleMount = onToggleMount,
            onRename = onRenameVolume,
            onSyncNow = onSyncVolume,
            onAddSecondAccount = onAddSecondAccountFromVolume,
            onBrowseVolume = { vol ->
                onBrowseRemoteVolume(vol)
                scope.launch { pagerState.animateScrollToPage(0) }
            },
            onDelete = onDeleteVolume
        )
    }
}

@Composable
private fun RemotesTabContent(
    uiState: RoverUiState,
    countsByProvider: Map<String, Int>,
    onSearchChange: (String) -> Unit,
    onCategorySelect: (ProviderCategory?) -> Unit,
    onProviderClick: (RcloneProvider) -> Unit,
    onVolumeClick: (MountedRemote) -> Unit,
    onDriveSafClick: () -> Unit
) {
    val activeCards = remember(uiState.mountedRemotes, uiState.googleDriveSaf) {
        buildList {
            uiState.mountedRemotes.forEach { add(ActiveRemoteCard.Rclone(it)) }
            if (uiState.googleDriveSaf.isAvailable) {
                add(ActiveRemoteCard.DriveSaf(uiState.googleDriveSaf))
            }
        }.sortedBy { it.sortName.lowercase(Locale.US) }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 156.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("providers_grid"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            MountedVolumesSection(
                items = activeCards,
                onVolumeClick = onVolumeClick,
                onDriveSafClick = onDriveSafClick
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.providers_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )

                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text(stringResource(R.string.search_providers_hint)) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = "Search")
                    },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("provider_search_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = uiState.selectedCategory == null,
                        onClick = { onCategorySelect(null) },
                        label = { Text("All") }
                    )
                    ProviderCategory.entries.forEach { category ->
                        FilterChip(
                            selected = uiState.selectedCategory == category,
                            onClick = {
                                onCategorySelect(
                                    if (uiState.selectedCategory == category) null else category
                                )
                            },
                            label = { Text(category.label) }
                        )
                    }
                }
            }
        }

        items(uiState.providers, key = { it.id }) { provider ->
            val mountedCount = countsByProvider[provider.id.lowercase()] ?: 0
            ProviderGridCard(
                provider = provider,
                mountedCount = mountedCount,
                onClick = { onProviderClick(provider) }
            )
        }
    }
}

@Composable
private fun MountedVolumesSection(
    items: List<ActiveRemoteCard>,
    onVolumeClick: (MountedRemote) -> Unit,
    onDriveSafClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.mounted_volumes_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        AnimatedVisibility(visible = items.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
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
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.mounted_volumes_empty_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (items.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(
                    items = items,
                    key = { card ->
                        when (card) {
                            is ActiveRemoteCard.Rclone -> "rc:${card.volume.id}"
                            is ActiveRemoteCard.DriveSaf -> "saf:drive"
                        }
                    }
                ) { card ->
                    when (card) {
                        is ActiveRemoteCard.Rclone -> {
                            val volume = card.volume
                            ElevatedCard(
                                modifier = Modifier
                                    .width(196.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable { onVolumeClick(volume) }
                                    .testTag("mounted_volume_card_${volume.id}"),
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.elevatedCardColors(
                                    containerColor = if (volume.isMounted) {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    }
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (volume.isMounted) {
                                                Icons.Rounded.CheckCircle
                                            } else {
                                                Icons.Rounded.CloudOff
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = if (volume.isMounted) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = "Manage volume",
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Text(
                                        text = volume.volumeName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = volume.providerDisplayName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        is ActiveRemoteCard.DriveSaf -> {
                            val saf = card.status
                            val isLinked = !saf.linkedTreeUri.isNullOrBlank()
                            ElevatedCard(
                                modifier = Modifier
                                    .width(196.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .clickable(onClick = onDriveSafClick)
                                    .testTag("google_drive_saf_card"),
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.elevatedCardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (isLinked) Icons.Rounded.CheckCircle else Icons.Rounded.Link,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = if (isLinked) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = "Configure Google Drive SAF",
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Text(
                                        text = saf.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (isLinked) "Linked folder" else "System provider",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoogleDriveSafSheet(
    status: GoogleDriveSafStatus,
    onBrowseLinked: () -> Unit,
    onLinkFolder: () -> Unit,
    onUnlink: () -> Unit,
    onUseRcloneDrive: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isLinked = !status.linkedTreeUri.isNullOrBlank()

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(status.label, style = MaterialTheme.typography.titleLarge)
            Text(
                text = if (isLinked) {
                    "Browse your linked Google Drive folder or change access."
                } else {
                    "Select a Google Drive folder via Android file access, or mount full Drive with OAuth."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (isLinked) {
                Button(
                    onClick = onBrowseLinked,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Browse")
                }
            }

            Button(
                onClick = onLinkFolder,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(if (isLinked) "Change folder" else "Link Drive folder")
            }

            OutlinedButton(
                onClick = onUseRcloneDrive,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Mount full Drive (OAuth)")
            }

            if (isLinked) {
                OutlinedButton(
                    onClick = onUnlink,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Unlink")
                }
            }
        }
    }
}

@Composable
private fun ProviderGridCard(
    provider: RcloneProvider,
    mountedCount: Int,
    onClick: () -> Unit
) {
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .testTag("provider_card_${provider.id}"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Surface(
                    color = provider.accentColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = iconForProvider(provider),
                            contentDescription = provider.displayName,
                            tint = provider.accentColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                if (mountedCount > 0) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = CircleShape
                    ) {
                        Text(
                            text = "$mountedCount",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Text(
                text = provider.displayName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
