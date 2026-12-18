package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.RcloneConfigImportResult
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
import com.example.ui.components.FileViewerDialog
import com.example.ui.components.MountProviderSheet
import com.example.ui.components.ProviderIcon
import com.example.ui.components.VolumeManageSheet
import com.example.viewer.FileViewerRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoverHomeScreen(
    uiState: RoverUiState,
    thumbnailManager: ThumbnailManager,
    viewerRepository: FileViewerRepository,
    onOpenCategory: (ShortcutType) -> Unit,
    onOpenPinnedFavorite: (PinnedFavorite) -> Unit,
    onOpenStorage: (StorageVolumeInfo) -> Unit,
    onOpenHome: () -> Unit,
    onRefreshCurrentLocation: () -> Unit,
    onOpenBreadcrumbDirectory: (StorageVolumeInfo, String, List<Pair<String, String>>) -> Unit,
    onOpenEntry: (BrowserEntry) -> Unit,
    onNavigateUp: () -> Boolean,
    onSelectViewMode: (FileViewMode) -> Unit,
    onSelectSortField: (FileSortField) -> Unit,
    onToggleSortDirection: () -> Unit,
    onToggleShowHidden: (Boolean) -> Unit,
    onUpdateShortcuts: (List<ShortcutType>) -> Unit,
    onUpdateFavoriteOrder: (List<String>) -> Unit,
    onRemovePinnedFavorite: (String) -> Unit,
    onToggleEntryFavorite: (BrowserEntry) -> Unit,
    onToggleEntriesHidden: (List<BrowserEntry>) -> Unit,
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
    onCancelTransfer: (String) -> Unit = {},
    onShareEntries: (List<BrowserEntry>, (Intent) -> Unit) -> Unit,
    onZipAndShareEntries: (List<BrowserEntry>, (Intent) -> Unit) -> Unit = { _, _ -> },
    onCancelZipAndShare: () -> Unit = {},
    onOpenSingleFile: (BrowserEntry, (Intent) -> Unit) -> Unit,
    loadFolderChildren: suspend (BrowserLocation.Directory) -> List<BrowserEntry>,
    onToggleGlobalSearchActive: (Boolean) -> Unit,
    onStartLocationSearch: () -> Unit = { onToggleGlobalSearchActive(true) },
    onGlobalSearchQueryChange: (String) -> Unit,
    onUpdateDrawerWindowLayout: (Dp, Dp) -> Unit,
    onOpenModalDrawer: () -> Unit,
    onCloseModalDrawer: () -> Unit,
    onDragNavigate: (BrowserLocation) -> Unit,
    onDropEntries: (List<BrowserEntry>, BrowserLocation.Directory) -> Unit,
    onBrowseRemoteVolume: (MountedRemote) -> Unit,
    onRequestLinkGoogleDriveSaf: (String?) -> Unit,
    onUnlinkGoogleDriveSaf: () -> Unit,
    onProviderClick: (RcloneProvider) -> Unit,
    onManageVolume: (String) -> Unit,
    onDismissAuthSheet: () -> Unit,
    onAuthFieldChange: (String, String) -> Unit,
    onAuthTokenJsonChange: (String) -> Unit,
    onStartNativeGoogleDriveAuth: () -> Unit,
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
    onSyncVolume: (MountedRemote) -> Unit,
    onAddSecondAccountFromVolume: (MountedRemote) -> Unit,
    onDeleteVolume: (MountedRemote) -> Unit,
    onNavigateViewer: (Int) -> Unit = {},
    onDismissViewer: () -> Unit = {},
    onInspectApkArchive: (BrowserEntry) -> Unit = {},
    onDismissApkPrompt: () -> Unit = {},
    onBuildExportRcloneConfig: suspend () -> String = { "" },
    onImportRcloneConfig: suspend (String) -> Result<RcloneConfigImportResult>,
    onShowMessage: (String) -> Unit = {},
    onClearStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val showFileInDestinationLabel = stringResource(R.string.show_file_in_destination)
    var showGoogleDriveSafSheet by remember { mutableStateOf(false) }
    var showRemotesSheet by remember { mutableStateOf(false) }
    var pendingExportConfig by remember { mutableStateOf<String?>(null) }

    val exportConfigLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val payload = pendingExportConfig
        pendingExportConfig = null
        if (uri != null && payload != null) {
            scope.launch {
                val writeResult = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(payload.toByteArray(Charsets.UTF_8))
                            stream.flush()
                        } ?: error("Unable to open destination file")
                    }
                }
                if (writeResult.isSuccess) {
                    onShowMessage("Exported rclone.conf")
                } else {
                    onShowMessage(writeResult.exceptionOrNull()?.message ?: "Export failed")
                }
            }
        }
    }

    val importConfigLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val configText = try {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)
                            ?.bufferedReader(Charsets.UTF_8)
                            ?.use { it.readText() }
                            ?: throw IOException("Unable to open the selected file")
                    }
                } catch (error: IOException) {
                    onShowMessage(
                        context.getString(
                            R.string.rclone_config_import_failed,
                            error.message ?: "Unable to read the selected file"
                        )
                    )
                    return@launch
                } catch (error: SecurityException) {
                    onShowMessage(
                        context.getString(
                            R.string.rclone_config_import_failed,
                            error.message ?: "Permission to read the selected file was denied"
                        )
                    )
                    return@launch
                }

                val result = try {
                    onImportRcloneConfig(configText)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Result.failure(error)
                }
                result.fold(
                    onSuccess = { importResult ->
                        val message = when {
                            importResult.importedCount == 0 -> context.getString(
                                R.string.rclone_config_import_none,
                                importResult.failures.firstOrNull() ?: "No remotes were imported"
                            )
                            importResult.failures.isEmpty() -> context.getString(
                                R.string.rclone_config_import_success,
                                importResult.importedCount
                            )
                            else -> context.getString(
                                R.string.rclone_config_import_partial,
                                importResult.importedCount,
                                importResult.failures.size,
                                importResult.failures.first()
                            )
                        }
                        onShowMessage(message)
                    },
                    onFailure = { error ->
                        onShowMessage(
                            context.getString(
                                R.string.rclone_config_import_failed,
                                error.message ?: "Invalid rclone config"
                            )
                        )
                    }
                )
            }
        }
    }

    LaunchedEffect(uiState.statusMessage, uiState.statusActionMessage, uiState.statusActionDestination) {
        val msg = uiState.statusMessage
        if (msg != null) {
            val destination = uiState.statusActionDestination.takeIf {
                uiState.statusActionMessage == msg
            }
            val result = snackbarHostState.showSnackbar(
                message = msg,
                actionLabel = destination?.let { showFileInDestinationLabel },
                withDismissAction = destination != null,
                duration = if (destination != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed && destination != null) {
                onOpenBreadcrumbDirectory(
                    destination.storage,
                    destination.relativePath,
                    destination.safTrail
                )
            }
            onClearStatus()
        }
    }

    val countsByProvider = remember(uiState.mountedRemotes) {
        uiState.mountedRemotes.groupingBy { it.providerId.lowercase() }.eachCount()
    }

    fun handleStorageSelect(storage: StorageVolumeInfo) {
        if (storage.kind == StorageKind.SAF_TREE && !storage.isLinkedSaf) {
            showGoogleDriveSafSheet = true
        } else {
            onOpenStorage(storage)
        }
    }

    fun handleStorageLongPress(storage: StorageVolumeInfo) {
        when (storage.kind) {
            StorageKind.REMOTE -> storage.remoteId?.let(onManageVolume)
            StorageKind.SAF_TREE -> showGoogleDriveSafSheet = true
            else -> Unit
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        LaunchedEffect(maxWidth, maxHeight) {
            onUpdateDrawerWindowLayout(maxWidth, maxHeight)
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.navigationBarsPadding()
                )
            },
            containerColor = MaterialTheme.colorScheme.surface
        ) { innerPadding ->
            FilesBrowserScreen(
                state = uiState.browser,
                thumbnailManager = thumbnailManager,
                onOpenCategory = onOpenCategory,
                onOpenPinnedFavorite = onOpenPinnedFavorite,
                onOpenStorage = ::handleStorageSelect,
                onOpenHome = onOpenHome,
                onRefreshCurrentLocation = onRefreshCurrentLocation,
                onStorageLongPress = ::handleStorageLongPress,
                onOpenBreadcrumbDirectory = onOpenBreadcrumbDirectory,
                onOpenEntry = onOpenEntry,
                onNavigateUp = onNavigateUp,
                onSelectViewMode = onSelectViewMode,
                onSelectSortField = onSelectSortField,
                onToggleSortDirection = onToggleSortDirection,
                onToggleShowHidden = onToggleShowHidden,
                onUpdateShortcuts = onUpdateShortcuts,
                onUpdateFavoriteOrder = onUpdateFavoriteOrder,
                onRemovePinnedFavorite = onRemovePinnedFavorite,
                onToggleEntryFavorite = onToggleEntryFavorite,
                onToggleEntriesHidden = onToggleEntriesHidden,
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
                onCancelTransfer = onCancelTransfer,
                onShareEntries = { selected ->
                    onShareEntries(selected) { intent ->
                        runCatching { context.startActivity(intent) }
                    }
                },
                onZipAndShareEntries = { selected, onCompleted ->
                    onZipAndShareEntries(selected) { intent ->
                        onCompleted()
                        runCatching { context.startActivity(intent) }
                    }
                },
                onCancelZipAndShare = onCancelZipAndShare,
                loadFolderChildren = loadFolderChildren,
                onOpenRemotesClick = {
                    onCloseModalDrawer()
                    showRemotesSheet = true
                },
                onToggleSearchActive = onToggleGlobalSearchActive,
                onStartLocationSearch = onStartLocationSearch,
                onSearchQueryChange = onGlobalSearchQueryChange,
                onOpenModalDrawer = onOpenModalDrawer,
                onCloseModalDrawer = onCloseModalDrawer,
                onDragNavigate = onDragNavigate,
                onDropEntries = onDropEntries,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        }

        uiState.viewer?.let { viewerState ->
            FileViewerDialog(
                state = viewerState,
                viewerRepository = viewerRepository,
                thumbnailManager = thumbnailManager,
                onNavigateDelta = onNavigateViewer,
                onShare = { entry ->
                    onShareEntries(listOf(entry)) { intent ->
                        runCatching { context.startActivity(intent) }
                    }
                },
                onExtractArchive = onExtractArchive,
                onShowMessage = onShowMessage,
                onDismiss = onDismissViewer
            )
        }
    }

    if (showRemotesSheet) {
        val remotesSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showRemotesSheet = false },
            sheetState = remotesSheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.88f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.storages_label),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.testTag("storages_sheet_title")
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    val configText = onBuildExportRcloneConfig()
                                    if (configText.isBlank()) {
                                        onShowMessage("No configured remotes to export")
                                    } else {
                                        pendingExportConfig = configText
                                        exportConfigLauncher.launch("rclone.conf")
                                    }
                                }
                            },
                            modifier = Modifier.testTag("export_rclone_config_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FileDownload,
                                contentDescription = "Export rclone config",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        IconButton(
                            onClick = { importConfigLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.testTag("import_rclone_config_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FileUpload,
                                contentDescription = stringResource(R.string.import_rclone_config),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        IconButton(
                            onClick = { showRemotesSheet = false },
                            modifier = Modifier.testTag("close_remotes_sheet_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close remotes",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
                RemotesListContent(
                    providers = uiState.providers,
                    onProviderClick = onProviderClick
                )
            }
        }
    }

    if (showGoogleDriveSafSheet) {
        GoogleDriveSafSheet(
            status = uiState.googleDriveSaf,
            onBrowseLinked = {
                showGoogleDriveSafSheet = false
                showRemotesSheet = false
                val driveStorage = uiState.browser.storages.firstOrNull {
                    it.id == SafDriveBridge.DRIVE_SAF_STORAGE_ID
                }
                if (driveStorage != null && driveStorage.isLinkedSaf) {
                    onOpenStorage(driveStorage)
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
            onStartNativeGoogleDriveAuth = onStartNativeGoogleDriveAuth,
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
                    showRemotesSheet = false
                    onBrowseRemoteVolume(mounted)
                }
            }
        )
    }

    uiState.managingVolume?.let { volume ->
        VolumeManageSheet(
            volume = volume,
            onDismiss = onDismissManageSheet,
            onToggleMount = onToggleMount,
            onSyncNow = onSyncVolume,
            onAddSecondAccount = onAddSecondAccountFromVolume,
            onDelete = onDeleteVolume
        )
    }

    uiState.pendingApkEntry?.let { apkEntry ->
        AlertDialog(
            onDismissRequest = onDismissApkPrompt,
            modifier = Modifier.testTag("apk_action_dialog"),
            title = {
                Text(
                    text = apkEntry.name,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Choose how to open this Android package. \"Install / Open\" opens it in an external system handler, or you can inspect its archive contents.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            onDismissApkPrompt()
                            onOpenSingleFile(apkEntry) { intent ->
                                runCatching { context.startActivity(intent) }
                                    .onFailure {
                                        onShowMessage("No external app available to open this APK")
                                    }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("apk_install_open_button")
                    ) {
                        Text("Install / Open")
                    }
                    FilledTonalButton(
                        onClick = {
                            onDismissApkPrompt()
                            onInspectApkArchive(apkEntry)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("apk_inspect_archive_button")
                    ) {
                        Text("Inspect archive")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = onDismissApkPrompt,
                    modifier = Modifier.testTag("apk_cancel_button")
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun RemotesListContent(
    providers: List<RcloneProvider>,
    onProviderClick: (RcloneProvider) -> Unit
) {
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var selectedCategory by remember { mutableStateOf<ProviderCategory?>(null) }
    val filteredProviders = remember(providers, selectedCategory) {
        val matching = if (selectedCategory == null) {
            providers
        } else {
            providers.filter { it.category == selectedCategory }
        }
        matching.sortedBy { it.displayName.lowercase() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("provider_category_filters"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "filter_all") {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("All") },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    modifier = Modifier.testTag("provider_filter_all")
                )
            }
            items(ProviderCategory.entries, key = { it.name }) { category ->
                FilterChip(
                    selected = selectedCategory == category,
                    onClick = {
                        selectedCategory = if (selectedCategory == category) null else category
                    },
                    label = { Text(category.label) },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    modifier = Modifier.testTag("provider_filter_${category.name.lowercase()}")
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("providers_grid"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 6.dp,
                bottom = 28.dp + navBottomPadding
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filteredProviders, key = { it.id }) { provider ->
                RemoteProviderRowCard(
                    provider = provider,
                    onClick = { onProviderClick(provider) }
                )
            }
        }
    }
}

@Composable
private fun RemoteProviderRowCard(
    provider: RcloneProvider,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag("provider_card_${provider.id}"),
        shape = shape,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    ProviderIcon(
                        provider = provider,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Text(
                text = provider.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                val tier = RcloneProviderCatalog.supportTierFor(provider.id)
                Text(
                    text = tier?.let { "Tier $it" } ?: "Unrated",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .testTag("provider_tier_${provider.id}")
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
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
                FilledTonalButton(
                    onClick = onLinkFolder,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Change folder")
                }
            } else {
                Button(
                    onClick = onLinkFolder,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Link Drive folder")
                }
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
