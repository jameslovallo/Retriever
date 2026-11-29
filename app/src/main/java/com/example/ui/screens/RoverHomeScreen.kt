package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.BuildConfig
import com.example.R
import com.example.model.MountedRemote
import com.example.model.ProviderCategory
import com.example.model.RcloneProvider
import com.example.saf.SystemFileManagerLauncher
import com.example.ui.RoverUiState
import com.example.ui.components.MountProviderSheet
import com.example.ui.components.RoverDogBadge
import com.example.ui.components.VolumeManageSheet
import com.example.ui.components.iconForProvider
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoverHomeScreen(
    uiState: RoverUiState,
    onSearchChange: (String) -> Unit,
    onCategorySelect: (ProviderCategory?) -> Unit,
    onProviderClick: (RcloneProvider) -> Unit,
    onVolumeClick: (MountedRemote) -> Unit,
    onOpenNativePicker: () -> Unit,
    onCompressToZip: () -> Unit,
    onExtractZip: () -> Unit,
    onAutoOpenFilesChanged: (Boolean) -> Unit,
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

    val systemTarget = remember(context) {
        SystemFileManagerLauncher.resolveSystemFileManagerTarget(context)
    }
    var hasAutoLaunchedSystemFiles by rememberSaveable { mutableStateOf(false) }

    // Match com.marc.files strategy on launch: immediately invoke the built-in system
    // DocumentsUI file manager when available and auto-open is enabled, returning to the
    // Files/Remotes pager whenever the user presses Back.
    LaunchedEffect(uiState.autoOpenFilesOnLaunch, systemTarget) {
        if (!hasAutoLaunchedSystemFiles && uiState.autoOpenFilesOnLaunch == true && systemTarget != null) {
            hasAutoLaunchedSystemFiles = true
            SystemFileManagerLauncher.launchSystemFileManager(
                context = context,
                allowPickerFallback = false
            )
        }
    }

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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            RoverHeaderBar(
                rcloneVersion = uiState.runtimeInfo?.version ?: "latest",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )

            PrimaryTabRow(
                selectedTabIndex = pagerState.currentPage,
                containerColor = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth()
            ) {
                Tab(
                    selected = pagerState.currentPage == 0,
                    onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                    modifier = Modifier.testTag("tab_files"),
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (pagerState.currentPage == 0) {
                                    Icons.Rounded.FolderOpen
                                } else {
                                    Icons.Outlined.FolderOpen
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(stringResource(R.string.tab_files_label))
                        }
                    }
                )
                Tab(
                    selected = pagerState.currentPage == 1,
                    onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                    modifier = Modifier.testTag("tab_remotes"),
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (pagerState.currentPage == 1) {
                                    Icons.Rounded.CloudQueue
                                } else {
                                    Icons.Outlined.CloudQueue
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(stringResource(R.string.tab_remotes_label))
                            if (uiState.mountedRemotes.isNotEmpty()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = CircleShape
                                ) {
                                    Text(
                                        text = "${uiState.mountedRemotes.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                )
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { page ->
                when (page) {
                    0 -> FilesTabContent(
                        mountedRemotes = uiState.mountedRemotes,
                        systemTarget = systemTarget,
                        autoOpenFilesOnLaunch = uiState.autoOpenFilesOnLaunch ?: true,
                        isArchiveBusy = uiState.isArchiveBusy,
                        onAutoOpenFilesChanged = onAutoOpenFilesChanged,
                        onOpenSystemFiles = {
                            SystemFileManagerLauncher.launchSystemFileManager(
                                context = context,
                                allowPickerFallback = true
                            )
                        },
                        onOpenRemoteInFiles = { volume ->
                            if (volume.isMounted) {
                                SystemFileManagerLauncher.launchSystemFileManager(
                                    context = context,
                                    rootId = volume.id,
                                    allowPickerFallback = true
                                )
                            } else {
                                onVolumeClick(volume)
                            }
                        },
                        onOpenNativePicker = onOpenNativePicker,
                        onCompressToZip = onCompressToZip,
                        onExtractZip = onExtractZip,
                        onGoToRemotesTab = {
                            scope.launch { pagerState.animateScrollToPage(1) }
                        }
                    )

                    else -> RemotesTabContent(
                        uiState = uiState,
                        countsByProvider = countsByProvider,
                        onSearchChange = onSearchChange,
                        onCategorySelect = onCategorySelect,
                        onProviderClick = onProviderClick,
                        onVolumeClick = onVolumeClick
                    )
                }
            }
        }
    }

    // Authenticate & Name Volume Bottom Sheet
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
            onOpenNativePicker = onOpenNativePicker
        )
    }

    // Manage Mounted Volume Bottom Sheet
    uiState.managingVolume?.let { volume ->
        VolumeManageSheet(
            volume = volume,
            onDismiss = onDismissManageSheet,
            onToggleMount = onToggleMount,
            onRename = onRenameVolume,
            onSyncNow = onSyncVolume,
            onAddSecondAccount = onAddSecondAccountFromVolume,
            onOpenNativePicker = onOpenNativePicker,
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
    onVolumeClick: (MountedRemote) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 156.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("providers_grid"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Mounted Volumes Strip
        item(span = { GridItemSpan(maxLineSpan) }) {
            MountedVolumesSection(
                volumes = uiState.mountedRemotes,
                onVolumeClick = onVolumeClick
            )
        }

        // Search & Filter Controls
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.providers_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${uiState.providers.size} backends",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text(stringResource(R.string.search_providers_hint)) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = "Search storage providers")
                    },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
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

        // All Rclone Providers Grid
        items(
            items = uiState.providers,
            key = { it.id }
        ) { provider ->
            val mountedCount = countsByProvider[provider.id.lowercase()] ?: 0
            ProviderGridCard(
                provider = provider,
                mountedCount = mountedCount,
                onClick = { onProviderClick(provider) }
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Spacer(modifier = Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun RoverHeaderBar(
    rcloneVersion: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            RoverDogBadge(size = 44.dp)
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = "rclone $rcloneVersion",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Text(
                    text = "v${BuildConfig.VERSION_NAME} • ${stringResource(R.string.home_subtitle)}",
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
private fun MountedVolumesSection(
    volumes: List<MountedRemote>,
    onVolumeClick: (MountedRemote) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.mounted_volumes_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        AnimatedVisibility(visible = volumes.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.mounted_volumes_empty_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = stringResource(R.string.mounted_volumes_empty_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (volumes.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(volumes, key = { it.id }) { volume ->
                    ElevatedCard(
                        modifier = Modifier
                            .width(216.dp)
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
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = if (volume.isMounted) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (volume.isMounted) {
                                                Icons.Rounded.CheckCircle
                                            } else {
                                                Icons.Rounded.CloudOff
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(12.dp),
                                            tint = if (volume.isMounted) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                        Text(
                                            text = if (volume.isMounted) "SAF Active" else "Paused",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Surface(
                    color = provider.accentColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = iconForProvider(provider),
                            contentDescription = provider.displayName,
                            tint = provider.accentColor,
                            modifier = Modifier.size(24.dp)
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
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = provider.authType.badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = provider.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = provider.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
