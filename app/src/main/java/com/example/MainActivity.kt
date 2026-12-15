package com.example

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.share.ShareToPickerActivity
import com.example.ui.RoverViewModel
import com.example.ui.screens.PermissionsGateScreen
import com.example.ui.screens.RoverHomeScreen
import com.example.ui.screens.isNotificationsGranted
import com.example.ui.screens.isStorageAccessGranted
import com.example.ui.screens.requiredRuntimePermissions
import com.example.ui.screens.storageRuntimePermissions
import com.example.ui.theme.RoverTheme

class MainActivity : ComponentActivity() {
    private val pendingNavIntentState = mutableStateOf<Intent?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingNavIntentState.value = intent
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingNavIntentState.value = intent
        setContent {
            RoverTheme {
                val context = LocalContext.current
                val lifecycleOwner = LocalLifecycleOwner.current
                val neededPermissions = remember { requiredRuntimePermissions() }

                var storageGranted by remember { mutableStateOf(isStorageAccessGranted(context)) }
                var notificationsGranted by remember { mutableStateOf(isNotificationsGranted(context)) }
                var hasDeniedOnce by remember { mutableStateOf(false) }
                var continuedWithoutNotifications by rememberSaveable { mutableStateOf(false) }

                val storagePermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    storageGranted = isStorageAccessGranted(context)
                    notificationsGranted = isNotificationsGranted(context)
                    if (!storageGranted) hasDeniedOnce = true
                }

                val notificationsPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) {
                    storageGranted = isStorageAccessGranted(context)
                    notificationsGranted = isNotificationsGranted(context)
                    if (!notificationsGranted) hasDeniedOnce = true
                }

                val allFilesLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) {
                    storageGranted = isStorageAccessGranted(context)
                    notificationsGranted = isNotificationsGranted(context)
                    if (!storageGranted) hasDeniedOnce = true
                }

                val hostApplication = this@MainActivity.application
                val viewModelFactory = remember(hostApplication) {
                    object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : ViewModel> create(modelClass: Class<T>): T {
                            return RoverViewModel(hostApplication) as T
                        }
                    }
                }
                val viewModel: RoverViewModel = viewModel(factory = viewModelFactory)

                val safTreeLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocumentTree()
                ) { uri ->
                    viewModel.onGoogleDriveSafTreePicked(uri)
                }

                val googleDriveConsentLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartIntentSenderForResult()
                ) { result ->
                    viewModel.onGoogleDriveConsentResult(result.resultCode, result.data)
                }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            storageGranted = isStorageAccessGranted(context)
                            notificationsGranted = isNotificationsGranted(context)
                            viewModel.refreshGoogleDriveSaf()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val showPermissionGate = !storageGranted ||
                    (!notificationsGranted && !continuedWithoutNotifications)
                val navIntent = pendingNavIntentState.value

                LaunchedEffect(showPermissionGate, navIntent) {
                    if (!showPermissionGate && navIntent != null) {
                        val storageId = navIntent.getStringExtra(ShareToPickerActivity.EXTRA_OPEN_STORAGE_ID)
                        if (!storageId.isNullOrBlank()) {
                            val relPath = navIntent.getStringExtra(ShareToPickerActivity.EXTRA_OPEN_RELATIVE_PATH).orEmpty()
                            val safDocId = navIntent.getStringExtra(ShareToPickerActivity.EXTRA_OPEN_SAF_DOC_ID)
                            val safLabel = navIntent.getStringExtra(ShareToPickerActivity.EXTRA_OPEN_SAF_LABEL)
                            val statusMessage = navIntent.getStringExtra(ShareToPickerActivity.EXTRA_STATUS_MESSAGE)
                            if (statusMessage == null) {
                                viewModel.openStorageDirectoryById(storageId, relPath, safDocId, safLabel)
                            } else {
                                viewModel.showDestinationStatusMessage(
                                    statusMessage,
                                    storageId,
                                    relPath,
                                    safDocId,
                                    safLabel
                                )
                            }
                        }
                        pendingNavIntentState.value = null
                    }
                }

                Crossfade(targetState = showPermissionGate, label = "permission_gate_transition") { showGate ->
                    if (showGate) {
                        val showSettings = hasDeniedOnce && neededPermissions.any { perm ->
                            !ActivityCompat.shouldShowRequestPermissionRationale(this@MainActivity, perm)
                        }
                        PermissionsGateScreen(
                            storageGranted = storageGranted,
                            notificationsGranted = notificationsGranted,
                            showSettingsFallback = showSettings,
                            onRequestStorage = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    val appSpecific = Intent(
                                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                    val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                                    runCatching { allFilesLauncher.launch(appSpecific) }
                                        .onFailure { runCatching { allFilesLauncher.launch(fallback) } }
                                } else {
                                    val permissions = storageRuntimePermissions()
                                    if (permissions.isNotEmpty()) {
                                        storagePermissionLauncher.launch(permissions.toTypedArray())
                                    }
                                }
                            },
                            onRequestNotifications = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationsPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    notificationsGranted = true
                                }
                            },
                            onContinue = { continuedWithoutNotifications = storageGranted }
                        )
                    } else {
                        RoverHomeScreen(
                            uiState = uiState,
                            thumbnailManager = viewModel.thumbnailManager,
                            viewerRepository = viewModel.fileViewerRepository,
                            onOpenCategory = viewModel::openCategory,
                            onOpenPinnedFavorite = viewModel::openPinnedFavorite,
                            onOpenStorage = viewModel::openStorage,
                            onOpenHome = viewModel::openHome,
                            onRefreshCurrentLocation = viewModel::refreshCurrentLocation,
                            onOpenBreadcrumbDirectory = viewModel::openBreadcrumbDirectory,
                            onOpenEntry = { entry ->
                                viewModel.openEntry(entry) { singleFile ->
                                    viewModel.handleTappedFile(singleFile)
                                }
                            },
                            onNavigateUp = viewModel::navigateUp,
                            onSelectViewMode = viewModel::setViewMode,
                            onSelectSortField = viewModel::setSortField,
                            onToggleSortDirection = viewModel::toggleSortDirection,
                            onToggleShowHidden = viewModel::setShowHidden,
                            onUpdateShortcuts = viewModel::updateShortcuts,
                            onUpdateFavoriteOrder = viewModel::updateFavoriteOrder,
                            onRemovePinnedFavorite = viewModel::removePinnedFavorite,
                            onToggleEntryFavorite = viewModel::toggleFavoriteForEntry,
                            onToggleEntriesHidden = viewModel::toggleHiddenForEntries,
                            onToggleSelection = viewModel::toggleSelection,
                            onSetSelection = viewModel::setSelection,
                            onSelectAll = viewModel::selectAll,
                            onClearSelection = viewModel::clearSelection,
                            onCreateFolder = viewModel::createFolder,
                            onRenameEntry = viewModel::renameSelected,
                            onBatchRename = viewModel::batchRenameSelected,
                            onDeleteEntries = viewModel::deleteSelected,
                            onCompressEntries = viewModel::compressSelected,
                            onExtractArchive = viewModel::extractSelectedArchive,
                            onTransferEntries = viewModel::transferSelected,
                            onCancelTransfer = viewModel::cancelTransfer,
                            onShareEntries = viewModel::shareEntries,
                            onZipAndShareEntries = viewModel::zipAndShareEntries,
                            onCancelZipAndShare = viewModel::cancelZipAndShare,
                            onOpenSingleFile = viewModel::openSingleFile,
                            loadFolderChildren = viewModel::loadFolderPickerChildren,
                            onToggleGlobalSearchActive = viewModel::setGlobalSearchActive,
                            onStartLocationSearch = viewModel::startLocationSearch,
                            onGlobalSearchQueryChange = viewModel::onGlobalSearchQueryChanged,
                            onUpdateDrawerWindowLayout = viewModel::updateDrawerWindowLayout,
                            onOpenModalDrawer = viewModel::openModalDrawer,
                            onCloseModalDrawer = viewModel::closeModalDrawer,
                            onDragNavigate = viewModel::navigateForFileDrag,
                            onDropEntries = viewModel::dropDraggedEntries,
                            onBrowseRemoteVolume = viewModel::openRemoteVolume,
                            onRequestLinkGoogleDriveSaf = { authority ->
                                safTreeLauncher.launch(com.example.files.SafDriveBridge.initialPickerUri(authority))
                            },
                            onUnlinkGoogleDriveSaf = viewModel::unlinkGoogleDriveSaf,
                            onProviderClick = viewModel::openProviderAuth,
                            onManageVolume = viewModel::openVolumeManageById,
                            onDismissAuthSheet = viewModel::closeProviderAuth,
                            onAuthFieldChange = viewModel::updateFieldValue,
                            onAuthTokenJsonChange = viewModel::updateOAuthTokenJson,
                            onStartNativeGoogleDriveAuth = {
                                viewModel.startNativeGoogleDriveAuth(this@MainActivity) { intentSender ->
                                    googleDriveConsentLauncher.launch(
                                        IntentSenderRequest.Builder(intentSender).build()
                                    )
                                }
                            },
                            onStartBrowserOAuth = viewModel::startBrowserOAuth,
                            onCancelBrowserOAuth = viewModel::cancelBrowserOAuth,
                            onProceedToNaming = viewModel::proceedToNamingStep,
                            onBackToAuth = viewModel::backToAuthStep,
                            onVolumeNameChange = viewModel::updateVolumeName,
                            onAccountLabelChange = viewModel::updateAccountLabel,
                            onConfirmMount = viewModel::confirmAndMountVolume,
                            onAddAnotherAccount = viewModel::openProviderAuth,
                            onDismissManageSheet = viewModel::closeVolumeManage,
                            onToggleMount = viewModel::toggleMount,
                            onSyncVolume = viewModel::syncVolumeNow,
                            onAddSecondAccountFromVolume = viewModel::addSecondAccountForVolume,
                            onDeleteVolume = viewModel::unmountAndDelete,
                            onNavigateViewer = viewModel::navigateViewer,
                            onDismissViewer = viewModel::closeViewer,
                            onInspectApkArchive = { apk ->
                                viewModel.openFileViewer(apk, forceArchiveInspect = true)
                            },
                            onDismissApkPrompt = viewModel::dismissApkPrompt,
                            onBuildExportRcloneConfig = viewModel::exportRcloneConfig,
                            onImportRcloneConfig = viewModel::importRcloneConfig,
                            onShowMessage = viewModel::showStatusMessage,
                            onClearStatus = viewModel::clearStatusMessage
                        )
                    }
                }
            }
        }
    }
}
