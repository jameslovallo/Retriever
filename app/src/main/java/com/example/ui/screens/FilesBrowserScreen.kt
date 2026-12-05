package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.example.R
import com.example.files.ThumbnailManager
import com.example.model.BrowserEntry
import com.example.model.BrowserLocation
import com.example.model.FileSortField
import com.example.model.FileViewMode
import com.example.model.PinnedFavorite
import com.example.model.RcloneProvider
import com.example.model.RcloneProviderCatalog
import com.example.model.RenameToken
import com.example.model.SearchStorageGroup
import com.example.model.ShortcutType
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo
import com.example.transfer.ActiveTransferInfo
import com.example.ui.FileBrowserState
import com.example.ui.computeNavigationDrawerState
import com.example.ui.components.BatchRenameSheet
import com.example.ui.components.DragCancelDropZone
import com.example.ui.components.DraggedGhostsOverlay
import com.example.ui.components.FileDragDropController
import com.example.ui.components.FileDragDropTarget
import com.example.ui.components.FileSortModalSheet
import com.example.ui.components.FileThumbnailBox
import com.example.ui.components.FolderDestinationSheet
import com.example.ui.components.HeaderTransferProgressButton
import com.example.ui.components.ProviderIcon
import com.example.ui.components.SelectionActionsSheet
import com.example.ui.components.ShortcutCustomizeSheet
import com.example.ui.components.StorageIcon
import com.example.ui.components.TransfersModalSheet
import com.example.ui.components.animateGhostCoalesce
import com.example.ui.components.calculateEdgeAutoScrollDeltaPx
import com.example.ui.components.canDropEntriesIntoDirectory
import com.example.ui.components.computeStorageUsageFraction
import com.example.ui.components.formatStorageCompactGb
import com.example.ui.components.formatStorageUsageLine
import com.example.ui.components.resolveDirectoryForFolderEntry
import com.example.ui.components.resolveDirectoryForPinnedFavorite
import com.example.ui.components.shortcutContainerColor
import com.example.ui.components.shortcutContentColor
import com.example.ui.components.shortcutIcon
import com.example.ui.components.storageIcon
import com.example.ui.theme.RoverExpressiveMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.yield

internal const val GOOGLE_PHOTOS_PACKAGE = "com.google.android.apps.photos"
internal const val GOOGLE_PHOTOS_FREE_UP_SPACE_URI = "https://photos.google.com/link/freeupspace"

internal fun isGooglePhotosInstalled(context: Context): Boolean {
    return runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(GOOGLE_PHOTOS_PACKAGE, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(GOOGLE_PHOTOS_PACKAGE, 0)
        }
        true
    }.getOrDefault(false)
}

internal fun launchGooglePhotosFreeUpSpace(context: Context): Boolean {
    val pm = context.packageManager
    val candidates = listOfNotNull(
        Intent(Intent.ACTION_VIEW, Uri.parse(GOOGLE_PHOTOS_FREE_UP_SPACE_URI)).apply {
            setPackage(GOOGLE_PHOTOS_PACKAGE)
        },
        Intent(Intent.ACTION_VIEW, Uri.parse("https://photos.google.com/freeupspace")).apply {
            setPackage(GOOGLE_PHOTOS_PACKAGE)
        },
        Intent().apply {
            setClassName(
                GOOGLE_PHOTOS_PACKAGE,
                "com.google.android.apps.photos.home.entrypoint.deeplink.HomeDeepLinkActivity"
            )
            data = Uri.parse(GOOGLE_PHOTOS_FREE_UP_SPACE_URI)
        },
        pm.getLaunchIntentForPackage(GOOGLE_PHOTOS_PACKAGE)
    )

    for (intent in candidates) {
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val resolved = runCatching { pm.resolveActivity(intent, 0) != null }.getOrDefault(false)
        if (resolved && runCatching { context.startActivity(intent) }.isSuccess) {
            return true
        }
    }
    for (intent in candidates) {
        if (runCatching { context.startActivity(intent) }.isSuccess) {
            return true
        }
    }
    return false
}

private data class BreadcrumbTreeNode(
    val name: String,
    val relativePath: String,
    val safTrail: List<Pair<String, String>>,
    val entry: BrowserEntry
)

private sealed interface SearchDisplayItem {
    val stableKey: String

    data class GroupHeader(
        val groupIndex: Int,
        val storage: StorageVolumeInfo,
        val count: Int
    ) : SearchDisplayItem {
        override val stableKey: String = "hdr:$groupIndex:${storage.id}"
    }

    data class ResultEntry(
        val groupIndex: Int,
        val storageId: String,
        val entry: BrowserEntry,
        val entryIndex: Int
    ) : SearchDisplayItem {
        override val stableKey: String = "res:$groupIndex:$storageId:$entryIndex:${entry.id}"
    }
}

internal fun shouldUsePersistentSidebar(maxWidth: Dp, maxHeight: Dp): Boolean =
    computeNavigationDrawerState(maxWidth, maxHeight).isDrawerPinnedNextToFiles

private fun selectionParentDirectoryName(
    location: BrowserLocation,
    entries: List<BrowserEntry>
): String {
    val entryParent = entries.firstOrNull()?.path
        ?.replace('\\', '/')
        ?.trimEnd('/')
        ?.substringBeforeLast('/', "")
        ?.substringAfterLast('/')
        .orEmpty()
    return when (location) {
        is BrowserLocation.Directory -> location.relativePath
            .replace('\\', '/')
            .trim('/')
            .substringAfterLast('/')
            .ifEmpty { location.storage.name }
        is BrowserLocation.Category -> location.shortcut.label
        BrowserLocation.Home -> entryParent.ifEmpty { entries.firstOrNull()?.storageId ?: "Storage" }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesBrowserScreen(
    state: FileBrowserState,
    thumbnailManager: ThumbnailManager,
    onOpenCategory: (ShortcutType) -> Unit,
    onOpenPinnedFavorite: (PinnedFavorite) -> Unit,
    onOpenStorage: (StorageVolumeInfo) -> Unit,
    onOpenHome: () -> Unit,
    onRefreshCurrentLocation: () -> Unit,
    onStorageLongPress: (StorageVolumeInfo) -> Unit = {},
    onOpenBreadcrumbDirectory: (StorageVolumeInfo, String, List<Pair<String, String>>) -> Unit,
    onOpenEntry: (BrowserEntry) -> Unit,
    onNavigateUp: () -> Boolean,
    onSelectViewMode: (FileViewMode) -> Unit,
    onSelectSortField: (FileSortField) -> Unit,
    onToggleSortDirection: () -> Unit,
    onToggleShowHidden: (Boolean) -> Unit,
    onUpdateShortcuts: (List<ShortcutType>) -> Unit,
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
    onShareEntries: (List<BrowserEntry>) -> Unit,
    onZipAndShareEntries: (List<BrowserEntry>, onCompleted: () -> Unit) -> Unit = { _, _ -> },
    onCancelZipAndShare: () -> Unit = {},
    loadFolderChildren: suspend (BrowserLocation.Directory) -> List<BrowserEntry>,
    onOpenRemotesClick: () -> Unit,
    onToggleSearchActive: (Boolean) -> Unit,
    onStartLocationSearch: () -> Unit = { onToggleSearchActive(true) },
    onSearchQueryChange: (String) -> Unit,
    onOpenModalDrawer: () -> Unit,
    onCloseModalDrawer: () -> Unit,
    onDragNavigate: (BrowserLocation) -> Unit = {},
    onDropEntries: (List<BrowserEntry>, BrowserLocation.Directory) -> Unit = { _, _ -> },
    onCancelTransfer: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val drawerState = state.drawerState
    val isHome = state.location is BrowserLocation.Home
    val isAtPinnedInternalRoot = drawerState.isDrawerPinnedNextToFiles &&
        !state.isSearchActive &&
        state.location is BrowserLocation.Directory &&
        state.location.storage.kind == StorageKind.INTERNAL &&
        state.location.relativePath.trim('/').isEmpty()

    var showSortSheet by remember { mutableStateOf(false) }
    var showCustomizeSheet by remember { mutableStateOf(false) }
    var showActionsSheet by remember { mutableStateOf(false) }
    var showTransfersSheet by remember { mutableStateOf(false) }
    var breadcrumbActionTarget by remember { mutableStateOf<BrowserEntry?>(null) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showBatchRenameSheet by remember { mutableStateOf(false) }
    var compressTargets by remember { mutableStateOf<List<BrowserEntry>?>(null) }
    var transferTargets by remember { mutableStateOf<Pair<List<BrowserEntry>, Boolean>?>(null) }
    var searchOwnedByDrawer by remember { mutableStateOf(false) }

    LaunchedEffect(state.isSearchActive, drawerState.isDrawerPinnedNextToFiles) {
        if (!state.isSearchActive || !drawerState.isDrawerPinnedNextToFiles) {
            searchOwnedByDrawer = false
        }
    }

    val dragController = remember { FileDragDropController() }
    var rootCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var rootOriginInWindow by remember { mutableStateOf(Offset.Zero) }
    var topBarBottomInRootPx by remember { mutableFloatStateOf(0f) }
    var isFilePaneAutoScrolling by remember { mutableStateOf(false) }
    var isSidebarAutoScrolling by remember { mutableStateOf(false) }

    val latestState by rememberUpdatedState(state)
    val latestEntries by rememberUpdatedState(state.entries)
    val latestDrawerState by rememberUpdatedState(drawerState)
    val latestOnOpenModalDrawer by rememberUpdatedState(onOpenModalDrawer)
    val latestOnCloseModalDrawer by rememberUpdatedState(onCloseModalDrawer)
    val latestOnDragNavigate by rememberUpdatedState(onDragNavigate)
    val latestOnDropEntries by rememberUpdatedState(onDropEntries)

    LaunchedEffect(dragController.isDragging) {
        if (dragController.isDragging) {
            animateGhostCoalesce(dragController.coalesceProgress)
        } else {
            dragController.coalesceProgress.snapTo(0f)
        }
    }

    LaunchedEffect(dragController.isDragging, drawerState.isModalDrawerOpen, state.location, state.entries) {
        if (dragController.isDragging) {
            dragController.updatePointer(
                rootPos = dragController.pointerRootPos,
                isModalDrawerOpen = drawerState.isModalDrawerOpen,
                isPinnedDrawer = drawerState.isDrawerPinnedNextToFiles
            )
        }
    }

    val leftEdgeThresholdPx = with(density) { 40.dp.toPx() }
    val isPointerAtLeftEdge = dragController.isDragging &&
        !drawerState.isDrawerPinnedNextToFiles &&
        !drawerState.isModalDrawerOpen &&
        dragController.hoveredTarget !is FileDragDropTarget.CancelZone &&
        dragController.pointerRootPos.x <= (rootOriginInWindow.x + leftEdgeThresholdPx) &&
        dragController.pointerRootPos.y > topBarBottomInRootPx

    LaunchedEffect(isPointerAtLeftEdge) {
        if (isPointerAtLeftEdge) {
            delay(150L)
            latestOnOpenModalDrawer()
        }
    }

    val hoveredTargetKey = dragController.hoveredTarget?.key
    val isAnyAutoScrolling = isFilePaneAutoScrolling || isSidebarAutoScrolling
    LaunchedEffect(dragController.isDragging, hoveredTargetKey, isAnyAutoScrolling, state.location) {
        dragController.springLoadProgress = 0f
        if (!dragController.isDragging || isAnyAutoScrolling) return@LaunchedEffect
        val target = dragController.hoveredTarget ?: return@LaunchedEffect
        when (target) {
            is FileDragDropTarget.SidebarStorage -> {
                if (target.storage.kind == StorageKind.SAF_TREE && !target.storage.isLinkedSaf) {
                    return@LaunchedEffect
                }
                val durationMs = 420L
                val steps = 14
                for (step in 1..steps) {
                    delay(durationMs / steps)
                    dragController.springLoadProgress = step.toFloat() / steps
                }
                dragController.springLoadProgress = 0f
                latestOnDragNavigate(target.destination)
            }
            is FileDragDropTarget.SidebarFavoriteFolder -> {
                val durationMs = 420L
                val steps = 14
                for (step in 1..steps) {
                    delay(durationMs / steps)
                    dragController.springLoadProgress = step.toFloat() / steps
                }
                dragController.springLoadProgress = 0f
                latestOnDragNavigate(target.destination)
            }
            is FileDragDropTarget.SidebarBreadcrumb -> {
                val durationMs = 420L
                val steps = 14
                for (step in 1..steps) {
                    delay(durationMs / steps)
                    dragController.springLoadProgress = step.toFloat() / steps
                }
                dragController.springLoadProgress = 0f
                latestOnDragNavigate(target.destination)
            }
            is FileDragDropTarget.EntryFolder -> {
                val durationMs = 680L
                val steps = 17
                for (step in 1..steps) {
                    delay(durationMs / steps)
                    dragController.springLoadProgress = step.toFloat() / steps
                }
                dragController.springLoadProgress = 0f
                latestOnDragNavigate(target.destination)
            }
            else -> Unit
        }
    }

    val rootDragGestureModifier = Modifier
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                rootCoordinates = coords
                rootOriginInWindow = coords.positionInRoot()
            }
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val curState = latestState
                val curDrawer = latestDrawerState
                if (curState.selectedIds.isEmpty() ||
                    curState.location is BrowserLocation.Home ||
                    curState.isSearchActive ||
                    (!curDrawer.isDrawerPinnedNextToFiles && curDrawer.isModalDrawerOpen)
                ) {
                    return@awaitEachGesture
                }

                val downRoot = rootCoordinates?.localToRoot(down.position) ?: down.position
                val hitEntryId = dragController.findHitEntryIdAtRoot(downRoot, latestEntries)
                if (hitEntryId == null || hitEntryId !in curState.selectedIds) {
                    return@awaitEachGesture
                }

                var startPointerLocal = down.position
                val dragOutcome = withTimeoutOrNull(220L) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                        if (!change.pressed) return@withTimeoutOrNull false
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            startPointerLocal = change.position
                            change.consume()
                            return@withTimeoutOrNull true
                        }
                    }
                    @Suppress("UNREACHABLE_CODE")
                    false
                }

                val shouldStartDrag = dragOutcome != false
                if (!shouldStartDrag) {
                    return@awaitEachGesture
                }

                val selectedToDrag = latestState.selectedEntries.ifEmpty {
                    latestEntries.filter { it.id in latestState.selectedIds }
                }
                if (selectedToDrag.isEmpty()) {
                    return@awaitEachGesture
                }

                val startRoot = rootCoordinates?.localToRoot(startPointerLocal) ?: startPointerLocal
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                dragController.beginDrag(
                    entries = selectedToDrag,
                    origin = latestState.location,
                    startRootPos = startRoot
                )
                dragController.updatePointer(
                    rootPos = startRoot,
                    isModalDrawerOpen = latestDrawerState.isModalDrawerOpen,
                    isPinnedDrawer = latestDrawerState.isDrawerPinnedNextToFiles
                )

                var cancelledBySystem = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            cancelledBySystem = true
                            break
                        }
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        change.consume()
                        val rootPos = rootCoordinates?.localToRoot(change.position) ?: change.position
                        dragController.updatePointer(
                            rootPos = rootPos,
                            isModalDrawerOpen = latestDrawerState.isModalDrawerOpen,
                            isPinnedDrawer = latestDrawerState.isDrawerPinnedNextToFiles
                        )
                    }
                } finally {
                    val hovered = dragController.hoveredTarget
                    val origin = dragController.originLocation
                    val dragged = dragController.draggedEntries
                    val curLoc = latestState.location
                    val wasModalOpen = latestDrawerState.isModalDrawerOpen
                    dragController.endDrag()

                    if (cancelledBySystem) {
                        if (origin != null && origin != curLoc) {
                            latestOnDragNavigate(origin)
                        } else if (wasModalOpen) {
                            latestOnCloseModalDrawer()
                        }
                    } else {
                        when (hovered) {
                            is FileDragDropTarget.CancelZone -> {
                                if (origin != null) {
                                    latestOnDragNavigate(origin)
                                } else {
                                    latestOnCloseModalDrawer()
                                }
                            }
                            is FileDragDropTarget.EntryFolder -> {
                                latestOnDropEntries(dragged, hovered.destination)
                            }
                            is FileDragDropTarget.SidebarStorage -> {
                                latestOnCloseModalDrawer()
                                latestOnDropEntries(dragged, hovered.destination)
                            }
                            is FileDragDropTarget.SidebarFavoriteFolder -> {
                                latestOnCloseModalDrawer()
                                latestOnDropEntries(dragged, hovered.destination)
                            }
                            is FileDragDropTarget.SidebarBreadcrumb -> {
                                latestOnCloseModalDrawer()
                                latestOnDropEntries(dragged, hovered.destination)
                            }
                            null -> {
                                if (wasModalOpen) {
                                    latestOnCloseModalDrawer()
                                } else {
                                    val curDir = curLoc as? BrowserLocation.Directory
                                    val originDir = origin as? BrowserLocation.Directory
                                    if (curDir != null && curDir != originDir &&
                                        canDropEntriesIntoDirectory(dragged, curDir)
                                    ) {
                                        latestOnDropEntries(dragged, curDir)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

    val backProgress = remember { mutableFloatStateOf(0f) }
    val canHandleBack = (!drawerState.isDrawerPinnedNextToFiles && drawerState.isModalDrawerOpen) ||
        state.selectedIds.isNotEmpty() ||
        state.isSearchActive ||
        (!isHome && !isAtPinnedInternalRoot)

    PredictiveBackHandler(enabled = canHandleBack) { progress ->
        try {
            progress.collect { backProgress.floatValue = it.progress }
            backProgress.floatValue = 0f
            when {
                !drawerState.isDrawerPinnedNextToFiles && drawerState.isModalDrawerOpen -> onCloseModalDrawer()
                state.selectedIds.isNotEmpty() -> onClearSelection()
                state.isSearchActive -> onToggleSearchActive(false)
                else -> onNavigateUp()
            }
        } catch (_: CancellationException) {
            backProgress.floatValue = 0f
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val progress = backProgress.floatValue
                scaleX = 1f - 0.035f * progress
                scaleY = 1f - 0.035f * progress
                translationX = size.width * 0.06f * progress
            }
            .then(rootDragGestureModifier)
    ) {

        val browserScaffold: @Composable (Modifier) -> Unit = { contentModifier ->
            Scaffold(
                modifier = contentModifier,
                contentWindowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                ),
                containerColor = MaterialTheme.colorScheme.background,
                floatingActionButtonPosition = FabPosition.Center,
                topBar = {
                    val headerMeasureModifier = Modifier.onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            topBarBottomInRootPx = coords.boundsInRoot().bottom
                        }
                    }
                    if (dragController.isDragging) {
                        Box(
                            modifier = headerMeasureModifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .height(54.dp)
                        )
                    } else {
                        val isSelectionActive = state.selectedIds.isNotEmpty() && (!isHome || state.isSearchActive)
                        val showDrawerMenuButton = !drawerState.isDrawerPinnedNextToFiles && !isHome && !state.isSearchActive
                        val showGooglePhotosAction = remember(state.location, isSelectionActive, state.isSearchActive) {
                            if (isSelectionActive || state.isSearchActive) {
                                false
                            } else {
                                val category = (state.location as? BrowserLocation.Category)?.shortcut
                                (category == ShortcutType.IMAGES || category == ShortcutType.VIDEOS) &&
                                    isGooglePhotosInstalled(context)
                            }
                        }
                        val activeSearchHint = searchScopeHint(state.searchScope)
                        val searchEditableInMain = state.isSearchActive &&
                            !(drawerState.isDrawerPinnedNextToFiles && searchOwnedByDrawer)

                        HeaderSearchPillBar(
                            isHome = isHome,
                            locationTitle = state.title,
                            isSelectionActive = isSelectionActive,
                            isSearchActive = state.isSearchActive,
                            isSearchInputEditable = searchEditableInMain,
                            searchQuery = state.searchQuery,
                            searchHint = if (state.isSearchActive) activeSearchHint else stringResource(R.string.search_files_hint),
                            showHomeButton = false,
                            showDrawerMenuButton = showDrawerMenuButton,
                            showGooglePhotosButton = showGooglePhotosAction,
                            onOpenModalDrawer = onOpenModalDrawer,
                            onOpenHome = onOpenHome,
                            onSearchQueryChange = onSearchQueryChange,
                            onStartSearch = {
                                searchOwnedByDrawer = false
                                if (isHome) {
                                    onToggleSearchActive(true)
                                } else {
                                    onStartLocationSearch()
                                }
                            },
                            onCloseSearch = {
                                searchOwnedByDrawer = false
                                onToggleSearchActive(false)
                            },
                            onSelectAll = onSelectAll,
                            onClearSelection = onClearSelection,
                            onLaunchGooglePhotos = { launchGooglePhotosFreeUpSpace(context) },
                            activeTransfers = state.activeTransfers,
                            onOpenTransfersModal = { showTransfersSheet = true },
                            onOpenSortSheet = { showSortSheet = true },
                            homeButtonTag = "files_header_title",
                            searchButtonTag = if (isHome) "home_search_button" else "location_search_button",
                            transferButtonTag = "home_transfer_progress_button",
                            closeSearchTag = "close_search_button",
                            sortButtonTag = if (isHome && !state.isSearchActive) "home_sort_button" else "view_sort_button",
                            modifier = headerMeasureModifier
                        )
                    }
                },
                floatingActionButton = {
                    AnimatedVisibility(
                        visible = !dragController.isDragging &&
                            state.selectedIds.isNotEmpty() &&
                            (!isHome || state.isSearchActive),
                        enter = scaleIn(animationSpec = RoverExpressiveMotion.spatialSpring()) + fadeIn(),
                        exit = scaleOut() + fadeOut()
                    ) {
                        val selected = state.selectedEntries
                        val needsZipToShare = selected.any { it.isDirectory }
                        val zipActionIcon = ImageVector.vectorResource(R.drawable.folder_zip_24)
                        val isZipSharing = state.zipAndShareProgress != null

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            tonalElevation = 4.dp,
                            shadowElevation = 6.dp,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier.navigationBarsPadding()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilledTonalIconButton(
                                    onClick = { transferTargets = selected to false },
                                    enabled = !isZipSharing && selected.isNotEmpty(),
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier
                                        .size(44.dp)
                                        .testTag("toolbar_copy_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy selected",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                FilledTonalIconButton(
                                    onClick = { transferTargets = selected to true },
                                    enabled = !isZipSharing && selected.isNotEmpty(),
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier
                                        .size(44.dp)
                                        .testTag("toolbar_move_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                                        contentDescription = "Move selected",
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                if (isZipSharing) {
                                    val progress = state.zipAndShareProgress
                                    val fraction = if (progress.total > 0) {
                                        (progress.completed.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
                                    } else {
                                        null
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .testTag("toolbar_share_button")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            if (fraction != null) {
                                                CircularProgressIndicator(
                                                    progress = { fraction },
                                                    modifier = Modifier.size(20.dp),
                                                    strokeWidth = 2.5.dp,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            } else {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(20.dp),
                                                    strokeWidth = 2.5.dp,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    FilledTonalIconButton(
                                        onClick = {
                                            if (selected.isEmpty()) return@FilledTonalIconButton
                                            if (needsZipToShare) {
                                                onZipAndShareEntries(selected) {}
                                            } else {
                                                onShareEntries(selected)
                                            }
                                        },
                                        enabled = selected.isNotEmpty(),
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        ),
                                        modifier = Modifier
                                            .size(44.dp)
                                            .testTag("toolbar_share_button")
                                    ) {
                                        Icon(
                                            imageVector = if (needsZipToShare) zipActionIcon else Icons.Rounded.Share,
                                            contentDescription = if (needsZipToShare) "Zip & share" else "Share selected",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                Surface(
                                    onClick = { showActionsSheet = true },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier
                                        .height(44.dp)
                                        .testTag("selection_fab")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "${state.selectedIds.size} selected",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.MoreHoriz,
                                            contentDescription = "More actions",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    when {
                        state.isSearchActive -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("global_search_results")
                            ) {
                                if (state.isBusy || state.isSearching) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                                SearchResultsView(
                                    query = state.searchQuery,
                                    searchScope = state.searchScope,
                                    isSearching = state.isSearching,
                                    groups = state.searchGroups,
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

                        isHome -> {
                            HomeNavigationContent(
                                shortcuts = state.shortcuts,
                                pinnedFavorites = state.pinnedFavorites,
                                storages = state.storages,
                                currentLocation = state.location,
                                isSearchActive = state.isSearchActive,
                                searchQuery = state.searchQuery,
                                favoritesColumns = 2,
                                showHeader = false,
                                showBreadcrumbs = false,
                                onShortcutClick = onOpenCategory,
                                onPinnedFavoriteClick = onOpenPinnedFavorite,
                                onStorageClick = onOpenStorage,
                                onOpenHome = onOpenHome,
                                onStorageLongPress = onStorageLongPress,
                                onBreadcrumbClick = onOpenBreadcrumbDirectory,
                                onBreadcrumbLongPress = { breadcrumbActionTarget = it },
                                onCustomizeFavoritesClick = { showCustomizeSheet = true },
                                onEditRemotesClick = onOpenRemotesClick,
                                onToggleSearchActive = onToggleSearchActive,
                                onSearchQueryChange = onSearchQueryChange,
                                tagPrefix = "",
                                dragController = dragController,
                                isDrawerContainer = false,
                                topBarBottomInRootPx = topBarBottomInRootPx,
                                onSidebarAutoScrollingChange = {},
                                onOpenSortSheet = { showSortSheet = true },
                                modifier = Modifier.testTag("files_home_view")
                            )
                        }

                        else -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (state.isBusy) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                                PullToRefreshBox(
                                    isRefreshing = state.isLoading,
                                    onRefresh = onRefreshCurrentLocation,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .testTag("directory_pull_to_refresh")
                                ) {
                                    if (state.entries.isEmpty() && !state.isLoading) {
                                        LazyColumn(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .testTag("empty_folder_state"),
                                        ) {
                                            item {
                                                Box(
                                                    modifier = Modifier.fillParentMaxSize(),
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
                                            }
                                        }
                                    } else {
                                        DirectoryEntriesView(
                                            entries = state.entries,
                                            storages = state.storages,
                                            currentLocation = state.location,
                                            viewMode = state.viewMode,
                                            selectedIds = state.selectedIds,
                                            thumbnailManager = thumbnailManager,
                                            dragController = dragController,
                                            isModalDrawerOpen = drawerState.isModalDrawerOpen,
                                            isPinnedDrawer = drawerState.isDrawerPinnedNextToFiles,
                                            topReservedPx = topBarBottomInRootPx,
                                            onAutoScrollingChange = { isFilePaneAutoScrolling = it },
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
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            if (drawerState.isDrawerPinnedNextToFiles) {
                Row(modifier = Modifier.fillMaxSize()) {
                    PermanentDrawerSheet(
                        drawerContainerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        modifier = Modifier
                            .width(296.dp)
                            .fillMaxHeight()
                            .testTag("home_slide_drawer")
                    ) {
                        HomeNavigationContent(
                            shortcuts = state.shortcuts,
                            pinnedFavorites = state.pinnedFavorites,
                            storages = state.storages,
                            currentLocation = state.location,
                            isSearchActive = state.isSearchActive && searchOwnedByDrawer,
                            searchQuery = state.searchQuery,
                            favoritesColumns = 1,
                            showHeader = true,
                            showBreadcrumbs = !state.isSearchActive,
                            onShortcutClick = onOpenCategory,
                            onPinnedFavoriteClick = onOpenPinnedFavorite,
                            onStorageClick = onOpenStorage,
                            onOpenHome = onOpenHome,
                            onStorageLongPress = onStorageLongPress,
                            onBreadcrumbClick = onOpenBreadcrumbDirectory,
                            onBreadcrumbLongPress = { breadcrumbActionTarget = it },
                            onCustomizeFavoritesClick = { showCustomizeSheet = true },
                            onEditRemotesClick = onOpenRemotesClick,
                            onToggleSearchActive = { active ->
                                searchOwnedByDrawer = active
                                onToggleSearchActive(active)
                            },
                            onSearchQueryChange = onSearchQueryChange,
                            tagPrefix = "drawer_",
                            dragController = dragController,
                            isDrawerContainer = true,
                            topBarBottomInRootPx = topBarBottomInRootPx,
                            onSidebarAutoScrollingChange = { isSidebarAutoScrolling = it },
                            activeTransfers = state.activeTransfers,
                            onOpenTransfersModal = { showTransfersSheet = true },
                            onOpenSortSheet = { showSortSheet = true }
                        )
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    browserScaffold(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            } else if (isHome || state.isSearchActive) {
                browserScaffold(Modifier.fillMaxSize())
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    browserScaffold(Modifier.fillMaxSize())

                    AnimatedVisibility(
                        visible = drawerState.isModalDrawerOpen,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(DrawerDefaults.scrimColor)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onCloseModalDrawer
                                )
                                .semantics {
                                    contentDescription = "Close navigation menu"
                                }
                        )
                    }

                    AnimatedVisibility(
                        visible = drawerState.isModalDrawerOpen,
                        enter = slideInHorizontally(initialOffsetX = { -it }),
                        exit = slideOutHorizontally(targetOffsetX = { -it })
                    ) {
                        var dragOffsetX by remember { mutableFloatStateOf(0f) }
                        LaunchedEffect(drawerState.isModalDrawerOpen) {
                            if (!drawerState.isModalDrawerOpen) {
                                dragOffsetX = 0f
                            }
                        }
                        ModalDrawerSheet(
                            drawerContainerColor = MaterialTheme.colorScheme.surface,
                            windowInsets = WindowInsets(0, 0, 0, 0),
                            modifier = Modifier
                                .width(304.dp)
                                .fillMaxHeight()
                                .offset { IntOffset(dragOffsetX.roundToInt(), 0) }
                                .draggable(
                                    orientation = Orientation.Horizontal,
                                    state = rememberDraggableState { delta ->
                                        dragOffsetX = (dragOffsetX + delta).coerceAtMost(0f)
                                    },
                                    onDragStopped = { velocity ->
                                        if (dragOffsetX < -120f || velocity < -600f) {
                                            onCloseModalDrawer()
                                        }
                                        dragOffsetX = 0f
                                    }
                                )
                                .testTag("home_slide_drawer")
                        ) {
                            HomeNavigationContent(
                                shortcuts = state.shortcuts,
                                pinnedFavorites = state.pinnedFavorites,
                                storages = state.storages,
                                currentLocation = state.location,
                                isSearchActive = false,
                                searchQuery = state.searchQuery,
                                favoritesColumns = 1,
                                showHeader = true,
                                showBreadcrumbs = !state.isSearchActive,
                                onShortcutClick = { shortcut ->
                                    onCloseModalDrawer()
                                    onOpenCategory(shortcut)
                                },
                                onPinnedFavoriteClick = { fav ->
                                    onCloseModalDrawer()
                                    onOpenPinnedFavorite(fav)
                                },
                                onStorageClick = { storage ->
                                    onCloseModalDrawer()
                                    onOpenStorage(storage)
                                },
                                onOpenHome = {
                                    onCloseModalDrawer()
                                    onOpenHome()
                                },
                                onStorageLongPress = { storage ->
                                    onCloseModalDrawer()
                                    onStorageLongPress(storage)
                                },
                                onBreadcrumbClick = { storage, rel, trail ->
                                    onCloseModalDrawer()
                                    onOpenBreadcrumbDirectory(storage, rel, trail)
                                },
                                onBreadcrumbLongPress = { entry ->
                                    breadcrumbActionTarget = entry
                                },
                                onCustomizeFavoritesClick = { showCustomizeSheet = true },
                                onEditRemotesClick = {
                                    onCloseModalDrawer()
                                    onOpenRemotesClick()
                                },
                                onToggleSearchActive = { active ->
                                    searchOwnedByDrawer = false
                                    onCloseModalDrawer()
                                    onToggleSearchActive(active)
                                },
                                onSearchQueryChange = onSearchQueryChange,
                                tagPrefix = "drawer_",
                                dragController = dragController,
                                isDrawerContainer = true,
                                topBarBottomInRootPx = topBarBottomInRootPx,
                                onSidebarAutoScrollingChange = { isSidebarAutoScrolling = it },
                                activeTransfers = state.activeTransfers,
                                onOpenTransfersModal = { showTransfersSheet = true },
                                onOpenSortSheet = { showSortSheet = true }
                            )
                        }
                    }
                }
            }

            if (dragController.isDragging) {
                DisposableEffect(Unit) {
                    onDispose {
                        dragController.unregisterDropTarget(FileDragDropTarget.CancelZone.key)
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(start = if (drawerState.isDrawerPinnedNextToFiles) 296.dp else 0.dp)
                        .statusBarsPadding()
                        .heightIn(min = 64.dp),
                    contentAlignment = Alignment.Center
                ) {
                    DragCancelDropZone(
                        isHovered = dragController.hoveredTarget is FileDragDropTarget.CancelZone,
                        modifier = Modifier.onGloballyPositioned { coords ->
                            if (coords.isAttached) {
                                dragController.registerDropTarget(
                                    FileDragDropTarget.CancelZone,
                                    coords.boundsInRoot()
                                )
                            }
                        }
                    )
                }

                DraggedGhostsOverlay(
                    controller = dragController,
                    rootOriginInWindow = rootOriginInWindow,
                    currentLocation = state.location,
                    showLeftEdgeHint = !drawerState.isDrawerPinnedNextToFiles && !drawerState.isModalDrawerOpen,
                    isDrawerOpeningOnLeftEdge = isPointerAtLeftEdge,
                    thumbnailManager = thumbnailManager
                )
            }
        }
    }

    if (showSortSheet) {
        FileSortModalSheet(
            viewMode = state.viewMode,
            sortConfig = state.sortConfig,
            showHidden = state.showHidden,
            canCreateFolder = !state.isSearchActive && state.location is BrowserLocation.Directory,
            onSelectViewMode = onSelectViewMode,
            onSelectSortField = onSelectSortField,
            onToggleSortDirection = onToggleSortDirection,
            onToggleShowHidden = onToggleShowHidden,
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

    val activeActionEntries: List<BrowserEntry>? = when {
        breadcrumbActionTarget != null -> listOfNotNull(breadcrumbActionTarget)
        showActionsSheet && state.selectedEntries.isNotEmpty() -> state.selectedEntries
        else -> null
    }
    if (activeActionEntries != null) {
        val single = activeActionEntries.singleOrNull()
        SelectionActionsSheet(
            selectedEntries = activeActionEntries,
            thumbnailManager = thumbnailManager,
            parentDirectoryName = selectionParentDirectoryName(state.location, activeActionEntries),
            isSingleFavorited = single?.let { state.isEntryFavorited(it) } == true,
            areSelectedHidden = activeActionEntries.all { state.isEntryHidden(it) },
            zipAndShareProgress = state.zipAndShareProgress,
            onToggleFavorite = { single?.let(onToggleEntryFavorite) },
            onToggleHidden = { onToggleEntriesHidden(activeActionEntries) },
            onShare = { onShareEntries(activeActionEntries) },
            onZipAndShare = {
                onZipAndShareEntries(activeActionEntries) {
                    showActionsSheet = false
                    breadcrumbActionTarget = null
                }
            },
            onCancelZipAndShare = onCancelZipAndShare,
            onRenameSingle = { newName -> single?.let { onRenameEntry(it, newName) } },
            onBatchRename = { showBatchRenameSheet = true },
            onCompress = { compressTargets = activeActionEntries },
            onExtract = { single?.let(onExtractArchive) },
            onCopyTo = { transferTargets = activeActionEntries to false },
            onMoveTo = { transferTargets = activeActionEntries to true },
            onDeleteConfirm = { onDeleteEntries(activeActionEntries) },
            onDismiss = {
                showActionsSheet = false
                breadcrumbActionTarget = null
            }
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

    compressTargets?.let { targets ->
        if (targets.isNotEmpty()) {
            val defaultZipName = if (targets.size == 1) {
                "${targets.first().name.substringBeforeLast('.')}.zip"
            } else {
                "Archive.zip"
            }
            SingleInputDialog(
                title = "Archive",
                initialValue = defaultZipName,
                confirmLabel = "Compress",
                onConfirm = { zipName ->
                    compressTargets = null
                    onCompressEntries(targets, zipName)
                },
                onDismiss = { compressTargets = null }
            )
        }
    }

    transferTargets?.let { (targets, isMove) ->
        if (targets.isNotEmpty()) {
            FolderDestinationSheet(
                title = if (isMove) "Move here" else "Copy here",
                storages = state.storages,
                loadChildren = loadFolderChildren,
                onConfirmDestination = { dest ->
                    transferTargets = null
                    onTransferEntries(targets, dest, isMove)
                },
                onDismiss = { transferTargets = null }
            )
        }
    }

    if (showTransfersSheet && state.activeTransfers.isNotEmpty()) {
        TransfersModalSheet(
            activeTransfers = state.activeTransfers,
            onCancelTransfer = onCancelTransfer,
            onDismiss = { showTransfersSheet = false }
        )
    }
}

@Composable
private fun searchScopeHint(scope: BrowserLocation): String {
    return when (scope) {
        is BrowserLocation.Home -> stringResource(R.string.search_files_hint)
        is BrowserLocation.Category -> "Search in ${scope.shortcut.label}"
        is BrowserLocation.Directory -> {
            val dirName = when {
                scope.safTrail.isNotEmpty() -> scope.safTrail.last().second
                scope.relativePath.isBlank() -> scope.storage.name
                else -> scope.relativePath.trimEnd('/').substringAfterLast('/')
            }
            "Search in $dirName"
        }
    }
}

@Composable
private fun InlineSearchInput(
    query: String,
    onQueryChange: (String) -> Unit,
    hintText: String,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        yield()
        runCatching { focusRequester.requestFocus() }
    }
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = textStyle.copy(
            color = MaterialTheme.colorScheme.onSurface
        ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier
            .heightIn(min = 40.dp)
            .focusRequester(focusRequester),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = hintText,
                        style = textStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                innerTextField()
            }
        }
    )
}

@Composable
private fun HeaderSearchPillBar(
    isHome: Boolean,
    locationTitle: String,
    isSelectionActive: Boolean,
    isSearchActive: Boolean,
    isSearchInputEditable: Boolean,
    searchQuery: String,
    searchHint: String,
    showHomeButton: Boolean,
    showDrawerMenuButton: Boolean,
    showGooglePhotosButton: Boolean,
    onOpenModalDrawer: () -> Unit,
    onOpenHome: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onStartSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onLaunchGooglePhotos: () -> Unit,
    activeTransfers: List<ActiveTransferInfo>,
    onOpenTransfersModal: () -> Unit,
    onOpenSortSheet: () -> Unit,
    showSortAction: Boolean = true,
    homeButtonTag: String,
    searchButtonTag: String,
    transferButtonTag: String,
    closeSearchTag: String,
    sortButtonTag: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    isSelectionActive && !isSearchActive -> {
                        if (showDrawerMenuButton) {
                            IconButton(
                                onClick = onOpenModalDrawer,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("drawer_menu_button")
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_tree_view),
                                    contentDescription = "Open favorites & storage menu",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.width(16.dp))
                        }
                    }
                    isSearchActive -> {
                        Box(
                            modifier = Modifier.size(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    isHome && showHomeButton -> {
                        IconButton(
                            onClick = onOpenHome,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag(homeButtonTag)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Home,
                                contentDescription = stringResource(R.string.home_button),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    isHome -> {
                        IconButton(
                            onClick = onStartSearch,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("home_search_icon_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.search_files_hint),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    showDrawerMenuButton -> {
                        IconButton(
                            onClick = onOpenModalDrawer,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("drawer_menu_button")
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_tree_view),
                                contentDescription = "Open favorites & storage menu",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    else -> {
                        Spacer(modifier = Modifier.width(16.dp))
                    }
                }

                when {
                    isSelectionActive -> {
                        val headerText = if (isSearchActive) {
                            searchQuery.trim().ifEmpty { searchHint }
                        } else {
                            locationTitle
                        }
                        Text(
                            text = headerText,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp)
                        )
                    }
                    isSearchActive && isSearchInputEditable -> {
                        InlineSearchInput(
                            query = searchQuery,
                            onQueryChange = onSearchQueryChange,
                            hintText = searchHint,
                            textStyle = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("global_search_input")
                        )
                    }
                    isSearchActive -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .clickable(
                                    role = Role.Button,
                                    onClick = onStartSearch
                                )
                                .padding(horizontal = 4.dp)
                                .testTag(searchButtonTag),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = searchQuery.trim().ifEmpty { if (isHome) searchHint else locationTitle },
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (searchQuery.isBlank() && isHome) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    else -> {
                        val displayTitle = if (isHome) searchHint else locationTitle
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .clickable(
                                    role = Role.Button,
                                    onClick = onStartSearch
                                )
                                .semantics {
                                    if (!isHome) {
                                        contentDescription = "Search in $locationTitle"
                                    }
                                }
                                .padding(horizontal = 4.dp)
                                .testTag(searchButtonTag),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = displayTitle,
                                style = if (isHome) {
                                    MaterialTheme.typography.bodyLarge
                                } else {
                                    MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
                                },
                                color = if (isHome) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                when {
                    isSelectionActive -> {
                        IconButton(
                            onClick = onSelectAll,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("select_all_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SelectAll,
                                contentDescription = "Select all",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 2.dp)
                                .width(1.dp)
                                .height(20.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        )
                        IconButton(
                            onClick = onClearSelection,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("clear_selection_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear selection",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    isSearchActive -> {
                        if (showSortAction) {
                            IconButton(
                                onClick = onOpenSortSheet,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag(sortButtonTag)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FilterList,
                                    contentDescription = "View and sort options",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .width(1.dp)
                                    .height(20.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            )
                        }
                        IconButton(
                            onClick = onCloseSearch,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag(closeSearchTag)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    else -> {
                        if (activeTransfers.isNotEmpty()) {
                            HeaderTransferProgressButton(
                                activeTransfers = activeTransfers,
                                onClick = onOpenTransfersModal,
                                modifier = Modifier.testTag(transferButtonTag)
                            )
                        }
                        if (showGooglePhotosButton) {
                            IconButton(
                                onClick = onLaunchGooglePhotos,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("images_google_photos_button")
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_provider_google_photos),
                                    contentDescription = "Free up space with Google Photos",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        if (showSortAction) {
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .width(1.dp)
                                    .height(20.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            )
                            IconButton(
                                onClick = onOpenSortSheet,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag(sortButtonTag)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FilterList,
                                    contentDescription = "View and sort options",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeNavigationContent(
    shortcuts: List<ShortcutType>,
    pinnedFavorites: List<PinnedFavorite>,
    storages: List<StorageVolumeInfo>,
    currentLocation: BrowserLocation,
    isSearchActive: Boolean,
    searchQuery: String,
    favoritesColumns: Int,
    showHeader: Boolean,
    showBreadcrumbs: Boolean,
    onShortcutClick: (ShortcutType) -> Unit,
    onPinnedFavoriteClick: (PinnedFavorite) -> Unit,
    onStorageClick: (StorageVolumeInfo) -> Unit,
    onOpenHome: () -> Unit,
    onStorageLongPress: (StorageVolumeInfo) -> Unit,
    onBreadcrumbClick: (StorageVolumeInfo, String, List<Pair<String, String>>) -> Unit,
    onBreadcrumbLongPress: (BrowserEntry) -> Unit,
    onCustomizeFavoritesClick: () -> Unit,
    onEditRemotesClick: () -> Unit,
    onToggleSearchActive: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    tagPrefix: String,
    dragController: FileDragDropController? = null,
    isDrawerContainer: Boolean = false,
    topBarBottomInRootPx: Float = 0f,
    onSidebarAutoScrollingChange: (Boolean) -> Unit = {},
    activeTransfers: List<ActiveTransferInfo> = emptyList(),
    onOpenTransfersModal: () -> Unit = {},
    onOpenSortSheet: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val density = LocalDensity.current
    val gridState = rememberLazyGridState()
    val currentOnSidebarAutoScrollingChange by rememberUpdatedState(onSidebarAutoScrollingChange)

    if (isDrawerContainer && dragController != null) {
        DisposableEffect(dragController) {
            onDispose {
                dragController.sidebarViewportBounds = null
            }
        }
    }

    LaunchedEffect(dragController?.isDragging, isDrawerContainer, topBarBottomInRootPx) {
        if (dragController == null || !isDrawerContainer || !dragController.isDragging) {
            currentOnSidebarAutoScrollingChange(false)
            return@LaunchedEffect
        }
        val edgeZonePx = with(density) { 56.dp.toPx() }
        val minStepPx = with(density) { 3.dp.toPx() }
        val maxStepPx = with(density) { 14.dp.toPx() }
        try {
            while (dragController.isDragging) {
                val delta = calculateEdgeAutoScrollDeltaPx(
                    pointerPos = dragController.pointerRootPos,
                    viewportBounds = dragController.sidebarViewportBounds,
                    edgeZonePx = edgeZonePx,
                    minStepPx = minStepPx,
                    maxStepPx = maxStepPx,
                    topReservedPx = topBarBottomInRootPx
                )
                currentOnSidebarAutoScrollingChange(delta != 0f)
                if (delta != 0f) {
                    gridState.scrollBy(delta)
                    dragController.updatePointer(
                        rootPos = dragController.pointerRootPos,
                        isModalDrawerOpen = true,
                        isPinnedDrawer = true
                    )
                }
                delay(16L)
            }
        } finally {
            currentOnSidebarAutoScrollingChange(false)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (showHeader) {
            HeaderSearchPillBar(
                isHome = true,
                locationTitle = stringResource(R.string.tab_files_label),
                isSelectionActive = false,
                isSearchActive = isSearchActive,
                isSearchInputEditable = isSearchActive,
                searchQuery = searchQuery,
                searchHint = stringResource(R.string.search_files_hint),
                showHomeButton = isDrawerContainer,
                showDrawerMenuButton = false,
                showGooglePhotosButton = false,
                onOpenModalDrawer = {},
                onOpenHome = onOpenHome,
                onSearchQueryChange = onSearchQueryChange,
                onStartSearch = { onToggleSearchActive(true) },
                onCloseSearch = { onToggleSearchActive(false) },
                onSelectAll = {},
                onClearSelection = {},
                onLaunchGooglePhotos = {},
                activeTransfers = activeTransfers,
                onOpenTransfersModal = onOpenTransfersModal,
                onOpenSortSheet = onOpenSortSheet,
                homeButtonTag = "${tagPrefix}files_header_title",
                searchButtonTag = "${tagPrefix}search_button",
                transferButtonTag = "${tagPrefix}transfer_progress_button",
                closeSearchTag = "${tagPrefix}close_search_button",
                sortButtonTag = "${tagPrefix}home_sort_button"
            )
        }

        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(favoritesColumns),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(
                    if (isDrawerContainer && dragController != null) {
                        Modifier.onGloballyPositioned { coords ->
                            if (coords.isAttached) {
                                dragController.sidebarViewportBounds = coords.boundsInRoot()
                            }
                        }
                    } else {
                        Modifier
                    }
                )
                .testTag("${tagPrefix}home_grid"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 6.dp,
                bottom = 28.dp + navBottomPadding
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(span = { GridItemSpan(favoritesColumns) }) {
                SectionHeaderRow(
                    title = stringResource(R.string.categories_label),
                    actionLabel = "Edit",
                    actionIcon = null,
                    editContentDescription = "Edit favorites",
                    onEditClick = onCustomizeFavoritesClick,
                    titleTag = "${tagPrefix}favorites_header",
                    editTag = "${tagPrefix}customize_shortcuts_button"
                )
            }

            items(shortcuts, key = { it.id }) { shortcut ->
                val isActive = currentLocation is BrowserLocation.Category &&
                    currentLocation.shortcut == shortcut
                HomeSectionCard(
                    icon = shortcutIcon(shortcut),
                    label = shortcut.label,
                    isActive = isActive,
                    iconContainerColor = shortcutContainerColor(shortcut),
                    iconContentColor = shortcutContentColor(shortcut),
                    onClick = { onShortcutClick(shortcut) },
                    modifier = Modifier.testTag("${tagPrefix}shortcut_card_${shortcut.id.lowercase()}")
                )
            }

            items(pinnedFavorites, key = { it.id }) { fav ->
                val isActive = currentLocation is BrowserLocation.Directory &&
                    currentLocation.storage.id == fav.storageId &&
                    currentLocation.relativePath.trim('/') == fav.relativePath.trim('/')
                val dropDest = remember(fav, storages, isDrawerContainer) {
                    if (isDrawerContainer) {
                        resolveDirectoryForPinnedFavorite(fav, storages)
                    } else {
                        null
                    }
                }
                val dropTarget = remember(fav, dropDest) {
                    dropDest?.let { FileDragDropTarget.SidebarFavoriteFolder(fav, it) }
                }
                if (isDrawerContainer && dragController != null && dropTarget != null) {
                    DisposableEffect(dropTarget.key) {
                        onDispose {
                            dragController.unregisterDropTarget(dropTarget.key)
                        }
                    }
                }
                val isDropHovered = isDrawerContainer &&
                    dropTarget != null &&
                    dragController?.hoveredTarget?.key == dropTarget.key
                HomeSectionCard(
                    icon = Icons.Rounded.Folder,
                    label = fav.label,
                    isActive = isActive,
                    isDragDropHovered = isDropHovered,
                    onClick = { onPinnedFavoriteClick(fav) },
                    modifier = Modifier
                        .then(
                            if (isDrawerContainer && dragController != null && dropTarget != null) {
                                Modifier.onGloballyPositioned { coords ->
                                    if (coords.isAttached) {
                                        dragController.registerDropTarget(dropTarget, coords.boundsInRoot())
                                    }
                                }
                            } else {
                                Modifier
                            }
                        )
                        .testTag("${tagPrefix}pinned_favorite_${fav.id}")
                )
            }

            item(span = { GridItemSpan(favoritesColumns) }) {
                SectionHeaderRow(
                    title = stringResource(R.string.storages_label),
                    actionLabel = "Add",
                    actionIcon = Icons.Rounded.Add,
                    editContentDescription = "Edit storage",
                    onEditClick = onEditRemotesClick,
                    titleTag = "${tagPrefix}remotes_header",
                    editTag = "${tagPrefix}edit_remotes_button",
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            storages.forEach { storage ->
                val isActive = currentLocation is BrowserLocation.Directory &&
                    currentLocation.storage.id == storage.id
                val usageLine = formatStorageUsageLine(storage)
                val usageFraction = computeStorageUsageFraction(storage)
                val usageCompactGb = formatStorageCompactGb(storage)

                item(key = "storage:${storage.id}", span = { GridItemSpan(favoritesColumns) }) {
                    val storageDropTarget = remember(storage, isDrawerContainer) {
                        val isUnlinkedSaf = storage.kind == StorageKind.SAF_TREE && !storage.isLinkedSaf
                        if (isDrawerContainer && !isUnlinkedSaf) {
                            FileDragDropTarget.SidebarStorage(storage)
                        } else {
                            null
                        }
                    }
                    if (isDrawerContainer && dragController != null && storageDropTarget != null) {
                        DisposableEffect(storageDropTarget.key) {
                            onDispose {
                                dragController.unregisterDropTarget(storageDropTarget.key)
                            }
                        }
                    }
                    val isDropHovered = isDrawerContainer &&
                        storageDropTarget != null &&
                        dragController?.hoveredTarget?.key == storageDropTarget.key
                    HomeSectionCard(
                        icon = storageIcon(storage),
                        provider = storage.providerId?.let { RcloneProviderCatalog.findById(it) },
                        label = storage.name,
                        subtitle = if (usageFraction == null) usageLine else null,
                        usageFraction = usageFraction,
                        usageCompactText = usageCompactGb,
                        usageDescription = usageLine,
                        progressTag = "${tagPrefix}storage_progress_${storage.id}",
                        usageTextTag = "${tagPrefix}storage_usage_${storage.id}",
                        isActive = isActive,
                        isDragDropHovered = isDropHovered,
                        onClick = { onStorageClick(storage) },
                        onLongClick = if (storage.kind == StorageKind.REMOTE || storage.kind == StorageKind.SAF_TREE) {
                            { onStorageLongPress(storage) }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .then(
                                if (isDrawerContainer && dragController != null && storageDropTarget != null) {
                                    Modifier.onGloballyPositioned { coords ->
                                        if (coords.isAttached) {
                                            dragController.registerDropTarget(storageDropTarget, coords.boundsInRoot())
                                        }
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .testTag("${tagPrefix}storage_card_${storage.id}")
                    )
                }

                if (showBreadcrumbs && isActive) {
                    val treeNodes = buildBreadcrumbTreeNodes(currentLocation)
                    if (treeNodes.isNotEmpty()) {
                        item(key = "tree:${storage.id}", span = { GridItemSpan(favoritesColumns) }) {
                            SidebarBreadcrumbTreeView(
                                storage = storage,
                                nodes = treeNodes,
                                tagPrefix = tagPrefix,
                                dragController = dragController,
                                enableDropTargets = isDrawerContainer && dragController != null,
                                onNodeClick = { node ->
                                    onBreadcrumbClick(storage, node.relativePath, node.safTrail)
                                },
                                onNodeLongPress = { node ->
                                    onBreadcrumbLongPress(node.entry)
                                }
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
private fun HomeSectionCard(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    provider: RcloneProvider? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    usageFraction: Float? = null,
    usageCompactText: String? = null,
    usageDescription: String? = null,
    progressTag: String? = null,
    usageTextTag: String? = null,
    iconContainerColor: Color? = null,
    iconContentColor: Color? = null,
    isDragDropHovered: Boolean = false,
    onLongClick: (() -> Unit)? = null
) {
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(20.dp)
    val cardContainerColor by animateColorAsState(
        targetValue = when {
            isDragDropHovered -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            isActive -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = RoverExpressiveMotion.effectsSpring(),
        label = "home_card_container"
    )
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isDragDropHovered) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick?.let { callback ->
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        callback()
                    }
                }
            ),
        shape = shape,
        color = cardContainerColor,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val badgeContainer = when {
                isActive || isDragDropHovered -> MaterialTheme.colorScheme.primaryContainer
                iconContainerColor != null -> iconContainerColor
                else -> MaterialTheme.colorScheme.surfaceContainerHighest
            }
            val badgeTint = when {
                isActive || isDragDropHovered -> MaterialTheme.colorScheme.primary
                iconContentColor != null -> iconContentColor
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Surface(
                color = badgeContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (provider != null) {
                        ProviderIcon(
                            provider = provider,
                            tint = badgeTint,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = badgeTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            val clampedFraction = usageFraction?.coerceIn(0f, 1f)
            val meterColor = when {
                clampedFraction != null && clampedFraction >= 0.9f ->
                    MaterialTheme.colorScheme.error.copy(alpha = 0.62f)
                isActive || isDragDropHovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.40f)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(if (clampedFraction != null) 5.dp else 0.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isActive || isDragDropHovered) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isActive || isDragDropHovered) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .alignByBaseline()
                    )
                    if (usageCompactText != null) {
                        Text(
                            text = usageCompactText,
                            style = MaterialTheme.typography.labelSmall,
                            color = meterColor,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            modifier = Modifier
                                .alignByBaseline()
                                .then(if (usageTextTag != null) Modifier.testTag(usageTextTag) else Modifier)
                        )
                    }
                }
                if (clampedFraction != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f))
                            .semantics {
                                progressBarRangeInfo = ProgressBarRangeInfo(clampedFraction, 0f..1f)
                                if (usageDescription != null) {
                                    contentDescription = usageDescription
                                }
                            }
                            .then(if (progressTag != null) Modifier.testTag(progressTag) else Modifier)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(clampedFraction)
                                .clip(CircleShape)
                                .background(meterColor)
                        )
                    }
                } else if (subtitle != null) {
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
}

@Composable
private fun SectionHeaderRow(
    title: String,
    actionLabel: String,
    actionIcon: ImageVector?,
    editContentDescription: String,
    onEditClick: () -> Unit,
    titleTag: String,
    editTag: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.testTag(titleTag)
        )
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(CircleShape)
                .clickable(onClick = onEditClick)
                .semantics(mergeDescendants = true) {
                    contentDescription = editContentDescription
                }
                .testTag(editTag),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = CircleShape
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (actionIcon != null) {
                        Icon(
                            imageVector = actionIcon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun buildBreadcrumbTreeNodes(location: BrowserLocation.Directory): List<BreadcrumbTreeNode> {
    val storage = location.storage
    if (storage.kind == StorageKind.SAF_TREE) {
        return location.safTrail.mapIndexed { idx, (docId, label) ->
            val trailSlice = location.safTrail.take(idx + 1)
            val entry = BrowserEntry(
                id = "saf:$docId",
                name = label,
                path = docId,
                isDirectory = true,
                sizeBytes = 0L,
                createdAtMs = 0L,
                lastModifiedMs = 0L,
                lastAccessedMs = 0L,
                mimeType = android.provider.DocumentsContract.Document.MIME_TYPE_DIR,
                extension = "",
                storageId = storage.id,
                storageKind = StorageKind.SAF_TREE,
                treeUri = storage.treeUri
            )
            BreadcrumbTreeNode(
                name = label,
                relativePath = docId,
                safTrail = trailSlice,
                entry = entry
            )
        }
    }

    val segments = location.relativePath
        .trim('/')
        .split('/')
        .filter { it.isNotBlank() }

    return segments.mapIndexed { idx, segment ->
        val rel = segments.take(idx + 1).joinToString("/")
        val fullPath = if (storage.kind == StorageKind.REMOTE) {
            rel
        } else {
            "${storage.rootPath.trimEnd('/')}/$rel"
        }
        val entryId = if (storage.kind == StorageKind.REMOTE) {
            "${storage.remoteId}:$rel"
        } else {
            "local:${storage.id}:$rel"
        }
        val entry = BrowserEntry(
            id = entryId,
            name = segment,
            path = fullPath,
            isDirectory = true,
            sizeBytes = 0L,
            createdAtMs = 0L,
            lastModifiedMs = 0L,
            lastAccessedMs = 0L,
            mimeType = android.provider.DocumentsContract.Document.MIME_TYPE_DIR,
            extension = "",
            storageId = storage.id,
            storageKind = storage.kind,
            remoteId = storage.remoteId
        )
        BreadcrumbTreeNode(
            name = segment,
            relativePath = rel,
            safTrail = emptyList(),
            entry = entry
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SidebarBreadcrumbTreeView(
    storage: StorageVolumeInfo,
    nodes: List<BreadcrumbTreeNode>,
    tagPrefix: String,
    dragController: FileDragDropController?,
    enableDropTargets: Boolean,
    onNodeClick: (BreadcrumbTreeNode) -> Unit,
    onNodeLongPress: (BreadcrumbTreeNode) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val activeContainer = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 6.dp)
            .testTag("${tagPrefix}breadcrumb_tree"),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        nodes.forEachIndexed { depth, node ->
            val isLast = depth == nodes.lastIndex
            val indentStart = (depth.coerceAtMost(4) * 14).dp
            val pillShape = RoundedCornerShape(14.dp)
            val dropTarget = remember(storage, node, enableDropTargets) {
                if (enableDropTargets && !(storage.kind == StorageKind.SAF_TREE && !storage.isLinkedSaf)) {
                    FileDragDropTarget.SidebarBreadcrumb(
                        destination = BrowserLocation.Directory(
                            storage = storage,
                            relativePath = node.relativePath,
                            safTrail = node.safTrail
                        ),
                        displayName = node.name
                    )
                } else {
                    null
                }
            }
            if (enableDropTargets && dragController != null && dropTarget != null) {
                DisposableEffect(dropTarget.key) {
                    onDispose {
                        dragController.unregisterDropTarget(dropTarget.key)
                    }
                }
            }
            val isDropHovered = enableDropTargets &&
                dropTarget != null &&
                dragController?.hoveredTarget?.key == dropTarget.key

            Surface(
                color = when {
                    isDropHovered -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                    isLast -> activeContainer
                    else -> Color.Transparent
                },
                border = if (isDropHovered) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                shape = pillShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = indentStart)
                    .heightIn(min = 48.dp)
                    .then(
                        if (enableDropTargets && dragController != null && dropTarget != null) {
                            Modifier.onGloballyPositioned { coords ->
                                if (coords.isAttached) {
                                    dragController.registerDropTarget(dropTarget, coords.boundsInRoot())
                                }
                            }
                        } else {
                            Modifier
                        }
                    )
                    .clip(pillShape)
                    .combinedClickable(
                        onClick = { onNodeClick(node) },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onNodeLongPress(node)
                        }
                    )
                    .testTag("${tagPrefix}tree_node_$depth")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (isLast) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = if (isLast || isDropHovered) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = node.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isLast || isDropHovered) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isLast || isDropHovered) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchResultsView(
    query: String,
    searchScope: BrowserLocation,
    isSearching: Boolean,
    groups: List<SearchStorageGroup>,
    viewMode: FileViewMode,
    selectedIds: Set<String>,
    thumbnailManager: ThumbnailManager,
    onEntryTap: (BrowserEntry) -> Unit,
    onSelectionChanged: (Set<String>) -> Unit
) {
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val gridTopPadding = 36.dp

    if (query.isBlank()) {
        val idleText = when (searchScope) {
            is BrowserLocation.Home -> "Search files across all storages"
            is BrowserLocation.Category -> "Search in ${searchScope.shortcut.label}"
            is BrowserLocation.Directory -> {
                val dirName = when {
                    searchScope.safTrail.isNotEmpty() -> searchScope.safTrail.last().second
                    searchScope.relativePath.isBlank() -> searchScope.storage.name
                    else -> searchScope.relativePath.trimEnd('/').substringAfterLast('/')
                }
                "Search in $dirName and subfolders"
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("search_idle_state"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp)
                )
                Text(
                    text = idleText,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    if (groups.isEmpty() && !isSearching) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("search_empty_state"),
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
                    text = "No results found",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    val displayItems = remember(groups) {
        buildList {
            var idx = 0
            groups.forEachIndexed { groupIdx, group ->
                add(SearchDisplayItem.GroupHeader(groupIdx, group.storage, group.entries.size))
                group.entries.forEach { entry ->
                    add(SearchDisplayItem.ResultEntry(groupIdx, group.storage.id, entry, idx++))
                }
            }
        }
    }

    if (viewMode == FileViewMode.LIST) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("search_list_view"),
            contentPadding = PaddingValues(
                start = 8.dp,
                end = 8.dp,
                top = 10.dp,
                bottom = 92.dp + navBottomPadding
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            itemsIndexed(displayItems, key = { _, item -> item.stableKey }) { _, item ->
                when (item) {
                    is SearchDisplayItem.GroupHeader -> {
                        SearchStorageGroupHeader(item.storage, item.count)
                    }
                    is SearchDisplayItem.ResultEntry -> {
                        val isSelected = item.entry.id in selectedIds
                        EntryListRow(
                            entry = item.entry,
                            isSelected = isSelected,
                            thumbnailManager = thumbnailManager,
                            onTap = { onEntryTap(item.entry) },
                            onLongPress = { onSelectionChanged(selectedIds + item.entry.id) },
                            modifier = Modifier.testTag("search_entry_${item.entryIndex}")
                        )
                    }
                }
            }
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 100.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("search_grid_view"),
            contentPadding = PaddingValues(
                start = 6.dp,
                end = 6.dp,
                top = gridTopPadding,
                bottom = 92.dp + navBottomPadding
            ),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed(
                items = displayItems,
                key = { _, item -> item.stableKey },
                span = { _, item ->
                    when (item) {
                        is SearchDisplayItem.GroupHeader -> GridItemSpan(maxLineSpan)
                        is SearchDisplayItem.ResultEntry -> GridItemSpan(1)
                    }
                }
            ) { _, item ->
                when (item) {
                    is SearchDisplayItem.GroupHeader -> {
                        SearchStorageGroupHeader(item.storage, item.count)
                    }
                    is SearchDisplayItem.ResultEntry -> {
                        val isSelected = item.entry.id in selectedIds
                        EntryGridTile(
                            entry = item.entry,
                            isSelected = isSelected,
                            thumbnailManager = thumbnailManager,
                            onTap = { onEntryTap(item.entry) },
                            onLongPress = { onSelectionChanged(selectedIds + item.entry.id) },
                            modifier = Modifier.testTag("search_entry_${item.entryIndex}")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchStorageGroupHeader(
    storage: StorageVolumeInfo,
    count: Int
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("search_group_${storage.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StorageIcon(
            storage = storage,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = storage.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "$count",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryListRow(
    entry: BrowserEntry,
    isSelected: Boolean,
    thumbnailManager: ThumbnailManager,
    onTap: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    isBeingDragged: Boolean = false,
    isDragDropHovered: Boolean = false,
    springLoadProgress: Float = 0f,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isActiveOrHovered = isHovered || isPressed || isFocused || isDragDropHovered
    val hoverShape = RoundedCornerShape(16.dp)
    val selectedBg by animateColorAsState(
        targetValue = when {
            isDragDropHovered -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            isSelected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
            else -> Color.Transparent
        },
        animationSpec = RoverExpressiveMotion.effectsSpring(),
        label = "entry_row_bg"
    )

    val rowModifier = modifier
        .fillMaxWidth()
        .alpha(if (isBeingDragged) 0.35f else 1f)
        .background(color = selectedBg, shape = hoverShape)
        .then(
            if (isDragDropHovered) {
                Modifier.border(2.dp, MaterialTheme.colorScheme.primary, hoverShape)
            } else {
                Modifier
            }
        )
        .hoverable(interactionSource = interactionSource)
        .let { base ->
            if (onLongPress != null) {
                base.combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onTap,
                    onLongClick = onLongPress
                )
            } else {
                base.clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onTap
                )
            }
        }
        .padding(horizontal = 10.dp, vertical = 8.dp)

    Column(modifier = rowModifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FileThumbnailBox(
                entry = entry,
                thumbnailManager = thumbnailManager,
                size = 46.dp,
                isSelected = isSelected,
                isActiveOrHovered = isActiveOrHovered,
                modifier = Modifier.testTag("list_thumbnail_${entry.name}")
            )
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        if (isDragDropHovered && springLoadProgress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.20f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(springLoadProgress.coerceIn(0f, 1f))
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryGridTile(
    entry: BrowserEntry,
    isSelected: Boolean,
    thumbnailManager: ThumbnailManager,
    onTap: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    isBeingDragged: Boolean = false,
    isDragDropHovered: Boolean = false,
    springLoadProgress: Float = 0f,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isActiveOrHovered = isHovered || isPressed || isFocused || isDragDropHovered
    val thumbnailLabelGap = with(LocalDensity.current) {
        MaterialTheme.typography.labelMedium.lineHeight.toDp()
    }
    val hoverShape = RoundedCornerShape(14.dp)

    val tileModifier = modifier
        .fillMaxWidth()
        .alpha(if (isBeingDragged) 0.35f else 1f)
        .then(
            if (isDragDropHovered) {
                Modifier
                    .background(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = hoverShape
                    )
                    .border(2.dp, MaterialTheme.colorScheme.primary, hoverShape)
            } else {
                Modifier
            }
        )
        .hoverable(interactionSource = interactionSource)
        .let { base ->
            if (onLongPress != null) {
                base.combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onTap,
                    onLongClick = onLongPress
                )
            } else {
                base.clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onTap
                )
            }
        }
        .padding(horizontal = 2.dp, vertical = 3.dp)

    Column(
        modifier = tileModifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(thumbnailLabelGap)
    ) {
        FileThumbnailBox(
            entry = entry,
            thumbnailManager = thumbnailManager,
            size = 64.dp,
            isSelected = isSelected,
            isActiveOrHovered = isActiveOrHovered,
            modifier = Modifier
                .padding(horizontal = 2.dp)
                .testTag("grid_thumbnail_${entry.name}")
        )
        Text(
            text = entry.name,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("grid_entry_label_${entry.name}")
        )
        if (isDragDropHovered && springLoadProgress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.20f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(springLoadProgress.coerceIn(0f, 1f))
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
    }
}

@Composable
private fun DirectoryEntriesView(
    entries: List<BrowserEntry>,
    storages: List<StorageVolumeInfo>,
    currentLocation: BrowserLocation,
    viewMode: FileViewMode,
    selectedIds: Set<String>,
    thumbnailManager: ThumbnailManager,
    dragController: FileDragDropController,
    isModalDrawerOpen: Boolean,
    isPinnedDrawer: Boolean,
    topReservedPx: Float,
    onAutoScrollingChange: (Boolean) -> Unit,
    onEntryTap: (BrowserEntry) -> Unit,
    onSelectionChanged: (Set<String>) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val gridTopPadding = 36.dp

    val currentEntries by rememberUpdatedState(entries)
    val currentSelectedIds by rememberUpdatedState(selectedIds)
    val currentOnSelectionChanged by rememberUpdatedState(onSelectionChanged)
    val currentOnAutoScrollingChange by rememberUpdatedState(onAutoScrollingChange)

    var autoScrollDelta by remember { mutableFloatStateOf(0f) }

    DisposableEffect(dragController) {
        onDispose {
            dragController.fileListViewportBounds = null
        }
    }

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

    LaunchedEffect(dragController.isDragging, isModalDrawerOpen, isPinnedDrawer, viewMode, topReservedPx) {
        if (!dragController.isDragging || isModalDrawerOpen) {
            currentOnAutoScrollingChange(false)
            return@LaunchedEffect
        }
        val edgeZonePx = with(density) { 64.dp.toPx() }
        val minStepPx = with(density) { 3.dp.toPx() }
        val maxStepPx = with(density) { 16.dp.toPx() }
        try {
            while (dragController.isDragging && !isModalDrawerOpen) {
                val delta = calculateEdgeAutoScrollDeltaPx(
                    pointerPos = dragController.pointerRootPos,
                    viewportBounds = dragController.fileListViewportBounds,
                    edgeZonePx = edgeZonePx,
                    minStepPx = minStepPx,
                    maxStepPx = maxStepPx,
                    topReservedPx = topReservedPx
                )
                currentOnAutoScrollingChange(delta != 0f)
                if (delta != 0f) {
                    if (viewMode == FileViewMode.LIST) {
                        listState.scrollBy(delta)
                    } else {
                        gridState.scrollBy(delta)
                    }
                    dragController.updatePointer(
                        rootPos = dragController.pointerRootPos,
                        isModalDrawerOpen = false,
                        isPinnedDrawer = isPinnedDrawer
                    )
                }
                delay(16L)
            }
        } finally {
            currentOnAutoScrollingChange(false)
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

    val selectionGestureModifier = Modifier.pointerInput(viewMode) {
        val edgeZonePx = with(density) { 56.dp.toPx() }
        val maxScrollStepPx = with(density) { 18.dp.toPx() }

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (dragController.isDragging) {
                return@awaitEachGesture
            }
            val preHitIdx = findHitIndex(down.position)
            val preSnapshot = currentEntries
            if (preHitIdx != null &&
                preHitIdx in preSnapshot.indices &&
                preSnapshot[preHitIdx].id in currentSelectedIds
            ) {
                return@awaitEachGesture
            }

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

    val draggedIds = remember(dragController.isDragging, dragController.draggedEntries) {
        if (dragController.isDragging) {
            dragController.draggedEntries.mapTo(HashSet()) { it.id }
        } else {
            emptySet()
        }
    }

    if (viewMode == FileViewMode.LIST) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        dragController.fileListViewportBounds = coords.boundsInRoot()
                    }
                }
                .then(selectionGestureModifier)
                .testTag("file_list_view"),
            contentPadding = PaddingValues(
                start = 8.dp,
                end = 8.dp,
                top = 10.dp,
                bottom = 92.dp + navBottomPadding
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            itemsIndexed(entries, key = { _, item -> item.id }) { index, entry ->
                val folderDest = remember(entry, storages, currentLocation) {
                    resolveDirectoryForFolderEntry(entry, storages, currentLocation)
                }
                val folderDropTarget = remember(entry, folderDest) {
                    folderDest?.let { FileDragDropTarget.EntryFolder(entry, it) }
                }
                DisposableEffect(entry.id, folderDropTarget?.key) {
                    onDispose {
                        dragController.unregisterEntryBounds(entry.id)
                        folderDropTarget?.let { dragController.unregisterDropTarget(it.key) }
                    }
                }
                val isHovered = folderDropTarget != null &&
                    dragController.hoveredTarget?.key == folderDropTarget.key
                EntryListRow(
                    entry = entry,
                    isSelected = entry.id in selectedIds,
                    thumbnailManager = thumbnailManager,
                    onTap = { onEntryTap(entry) },
                    isBeingDragged = entry.id in draggedIds,
                    isDragDropHovered = isHovered,
                    springLoadProgress = if (isHovered) dragController.springLoadProgress else 0f,
                    modifier = Modifier
                        .onGloballyPositioned { coords ->
                            if (coords.isAttached) {
                                val bounds = coords.boundsInRoot()
                                dragController.registerEntryBounds(entry.id, bounds)
                                if (folderDropTarget != null) {
                                    dragController.registerDropTarget(folderDropTarget, bounds)
                                }
                            }
                        }
                        .testTag("browser_entry_${index}")
                )
            }
        }
    } else {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 100.dp),
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        dragController.fileListViewportBounds = coords.boundsInRoot()
                    }
                }
                .then(selectionGestureModifier)
                .testTag("file_grid_view"),
            contentPadding = PaddingValues(
                start = 6.dp,
                end = 6.dp,
                top = gridTopPadding,
                bottom = 92.dp + navBottomPadding
            ),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed(entries, key = { _, item -> item.id }) { index, entry ->
                val folderDest = remember(entry, storages, currentLocation) {
                    resolveDirectoryForFolderEntry(entry, storages, currentLocation)
                }
                val folderDropTarget = remember(entry, folderDest) {
                    folderDest?.let { FileDragDropTarget.EntryFolder(entry, it) }
                }
                DisposableEffect(entry.id, folderDropTarget?.key) {
                    onDispose {
                        dragController.unregisterEntryBounds(entry.id)
                        folderDropTarget?.let { dragController.unregisterDropTarget(it.key) }
                    }
                }
                val isHovered = folderDropTarget != null &&
                    dragController.hoveredTarget?.key == folderDropTarget.key
                EntryGridTile(
                    entry = entry,
                    isSelected = entry.id in selectedIds,
                    thumbnailManager = thumbnailManager,
                    onTap = { onEntryTap(entry) },
                    isBeingDragged = entry.id in draggedIds,
                    isDragDropHovered = isHovered,
                    springLoadProgress = if (isHovered) dragController.springLoadProgress else 0f,
                    modifier = Modifier
                        .onGloballyPositioned { coords ->
                            if (coords.isAttached) {
                                val bounds = coords.boundsInRoot()
                                dragController.registerEntryBounds(entry.id, bounds)
                                if (folderDropTarget != null) {
                                    dragController.registerDropTarget(folderDropTarget, bounds)
                                }
                            }
                        }
                        .testTag("browser_entry_${index}")
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SingleInputDialog(
    title: String,
    initialValue: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("single_input_field")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onConfirm(value) },
                    enabled = value.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("single_input_confirm")
                ) {
                    Text(confirmLabel)
                }
            }
        }
    }
}
