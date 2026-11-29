package com.example

import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.saf.SafArchiveTools
import com.example.saf.SystemFileManagerLauncher
import com.example.ui.RoverViewModel
import com.example.ui.screens.PermissionsGateScreen
import com.example.ui.screens.RoverHomeScreen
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

                fun checkAllGranted(): Boolean = neededPermissions.all { perm ->
                    ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
                }

                var permissionsGranted by remember { mutableStateOf(checkAllGranted()) }
                var hasDeniedOnce by remember { mutableStateOf(false) }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    val allGranted = results.values.all { it } && checkAllGranted()
                    permissionsGranted = allGranted
                    if (!allGranted) {
                        hasDeniedOnce = true
                    }
                }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            permissionsGranted = checkAllGranted()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val viewModel: RoverViewModel = viewModel()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                val nativePickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    val picked = SafArchiveTools.extractPickedUris(result.data)
                    if (picked.isNotEmpty()) {
                        val msg = if (picked.size == 1) {
                            "Selected via native picker: ${picked.first().lastPathSegment ?: picked.first()}"
                        } else {
                            "Selected ${picked.size} files via native picker"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }

                var pendingZipSources by remember { mutableStateOf<List<Uri>>(emptyList()) }
                val compressSaveZipLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    val destUri = result.data?.data
                    val sources = pendingZipSources
                    pendingZipSources = emptyList()
                    if (destUri != null && sources.isNotEmpty()) {
                        viewModel.compressToZip(sources, destUri)
                    }
                }
                val compressPickSourcesLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    val picked = SafArchiveTools.extractPickedUris(result.data)
                    if (picked.isNotEmpty()) {
                        pendingZipSources = picked
                        compressSaveZipLauncher.launch(SystemFileManagerLauncher.createSaveZipIntent())
                    }
                }

                var pendingExtractZip by remember { mutableStateOf<Uri?>(null) }
                val extractPickFolderLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    val treeUri = result.data?.data
                    val zipUri = pendingExtractZip
                    pendingExtractZip = null
                    if (zipUri != null && treeUri != null) {
                        viewModel.extractZipToTree(zipUri, treeUri)
                    }
                }
                val extractPickZipLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    val zipUri = result.data?.data
                    if (zipUri != null) {
                        pendingExtractZip = zipUri
                        extractPickFolderLauncher.launch(SystemFileManagerLauncher.createPickExtractFolderIntent())
                    }
                }

                Crossfade(targetState = permissionsGranted, label = "permission_gate_transition") { granted ->
                    if (!granted) {
                        val showSettings = hasDeniedOnce && neededPermissions.any { perm ->
                            !ActivityCompat.shouldShowRequestPermissionRationale(this@MainActivity, perm)
                        }
                        PermissionsGateScreen(
                            notificationsGranted = checkAllGranted(),
                            showSettingsFallback = showSettings,
                            onRequestPermissions = {
                                if (neededPermissions.isNotEmpty()) {
                                    permissionLauncher.launch(neededPermissions.toTypedArray())
                                } else {
                                    permissionsGranted = true
                                }
                            }
                        )
                    } else {
                        RoverHomeScreen(
                            uiState = uiState,
                            onSearchChange = viewModel::onSearchQueryChanged,
                            onCategorySelect = viewModel::onCategorySelected,
                            onProviderClick = viewModel::openProviderAuth,
                            onVolumeClick = viewModel::openVolumeManage,
                            onOpenNativePicker = {
                                nativePickerLauncher.launch(viewModel.createOpenPickerIntent())
                            },
                            onCompressToZip = {
                                compressPickSourcesLauncher.launch(SystemFileManagerLauncher.createOpenPickerIntent(allowMultiple = true))
                            },
                            onExtractZip = {
                                extractPickZipLauncher.launch(SystemFileManagerLauncher.createPickArchiveIntent())
                            },
                            onAutoOpenFilesChanged = viewModel::setAutoOpenFilesOnLaunch,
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
