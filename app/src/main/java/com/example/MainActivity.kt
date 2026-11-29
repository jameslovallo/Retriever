package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.RoverViewModel
import com.example.ui.screens.PermissionsGateScreen
import com.example.ui.screens.RoverHomeScreen
import com.example.ui.screens.isNotificationsGranted
import com.example.ui.screens.isStorageAccessGranted
import com.example.ui.screens.requiredRuntimePermissions
import com.example.ui.theme.RoverTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RoverTheme {
                val context = LocalContext.current
                val lifecycleOwner = LocalLifecycleOwner.current
                val neededPermissions = remember { requiredRuntimePermissions() }

                var storageGranted by remember { mutableStateOf(isStorageAccessGranted(context)) }
                var notificationsGranted by remember { mutableStateOf(isNotificationsGranted(context)) }
                var hasDeniedOnce by remember { mutableStateOf(false) }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    storageGranted = isStorageAccessGranted(context)
                    notificationsGranted = isNotificationsGranted(context)
                    if (!storageGranted || !notificationsGranted) {
                        hasDeniedOnce = true
                    }
                }

                val allFilesLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) {
                    storageGranted = isStorageAccessGranted(context)
                    notificationsGranted = isNotificationsGranted(context)
                }

                val viewModel: RoverViewModel = viewModel()

                val safTreeLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocumentTree()
                ) { uri ->
                    viewModel.onGoogleDriveSafTreePicked(uri)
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
                val allGranted = storageGranted && notificationsGranted

                Crossfade(targetState = allGranted, label = "permission_gate_transition") { granted ->
                    if (!granted) {
                        val showSettings = hasDeniedOnce && neededPermissions.any { perm ->
                            !ActivityCompat.shouldShowRequestPermissionRationale(this@MainActivity, perm)
                        }
                        PermissionsGateScreen(
                            storageGranted = storageGranted,
                            notificationsGranted = notificationsGranted,
                            showSettingsFallback = showSettings,
                            onRequestPermissions = {
                                if (neededPermissions.isNotEmpty()) {
                                    permissionLauncher.launch(neededPermissions.toTypedArray())
                                } else {
                                    notificationsGranted = isNotificationsGranted(context)
                                }
                            },
                            onRequestAllFilesAccess = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    val appSpecific = Intent(
                                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                    val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                                    runCatching { allFilesLauncher.launch(appSpecific) }
                                        .onFailure { runCatching { allFilesLauncher.launch(fallback) } }
                                }
                            }
                        )
                    } else {
                        RoverHomeScreen(
                            uiState = uiState,
                            thumbnailManager = viewModel.thumbnailManager,
                            onOpenCategory = viewModel::openCategory,
                            onOpenPinnedFavorite = { fav ->
                                viewModel.openPinnedFavorite(fav) { singleFile ->
                                    viewModel.openSingleFile(singleFile) { viewIntent ->
                                        runCatching { context.startActivity(viewIntent) }
                                    }
                                }
                            },
                            onOpenStorage = viewModel::openStorage,
                            onOpenEntry = { entry ->
                                viewModel.openEntry(entry) { singleFile ->
                                    viewModel.openSingleFile(singleFile) { viewIntent ->
                                        runCatching { context.startActivity(viewIntent) }
                                    }
                                }
                            },
                            onNavigateUp = viewModel::navigateUp,
                            onSelectViewMode = viewModel::setViewMode,
                            onSelectSortField = viewModel::setSortField,
                            onToggleSortDirection = viewModel::toggleSortDirection,
                            onUpdateShortcuts = viewModel::updateShortcuts,
                            onRemovePinnedFavorite = viewModel::removePinnedFavorite,
                            onToggleLocationFavorite = viewModel::toggleFavoriteForCurrentLocation,
                            onToggleEntryFavorite = viewModel::toggleFavoriteForEntry,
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
                            onShareEntries = viewModel::shareEntries,
                            onOpenSingleFile = viewModel::openSingleFile,
                            loadFolderChildren = viewModel::loadFolderPickerChildren,
                            onBrowseRemoteVolume = viewModel::openRemoteVolume,
                            onRequestLinkGoogleDriveSaf = { authority ->
                                safTreeLauncher.launch(com.example.files.SafDriveBridge.initialPickerUri(authority))
                            },
                            onUnlinkGoogleDriveSaf = viewModel::unlinkGoogleDriveSaf,
                            onSearchChange = viewModel::onSearchQueryChanged,
                            onCategorySelect = viewModel::onCategorySelected,
                            onProviderClick = viewModel::openProviderAuth,
                            onVolumeClick = viewModel::openVolumeManage,
                            onDismissAuthSheet = viewModel::closeProviderAuth,
                            onAuthFieldChange = viewModel::updateFieldValue,
                            onAuthTokenJsonChange = viewModel::updateOAuthTokenJson,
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
                            onRenameVolume = viewModel::renameVolume,
                            onSyncVolume = viewModel::syncVolumeNow,
                            onAddSecondAccountFromVolume = viewModel::addSecondAccountForVolume,
                            onDeleteVolume = viewModel::unmountAndDelete,
                            onClearStatus = viewModel::clearStatusMessage
                        )
                    }
                }
            }
        }
    }
}
