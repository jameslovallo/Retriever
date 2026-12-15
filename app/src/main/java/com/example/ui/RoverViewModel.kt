package com.example.ui

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.RoverApplication
import com.example.share.ShareToPickerActivity
import com.example.data.RcloneConfigImportResult
import com.example.data.RemoteRepository
import com.example.data.RoverPreferences
import com.example.drive.DriveAuthOutcome
import com.example.drive.GoogleDriveApiClient
import com.example.drive.GoogleDriveAuthHelper
import com.example.files.FileBrowserRepository
import com.example.files.SafDriveBridge
import com.example.files.ThumbnailManager
import com.example.model.BrowserEntry
import com.example.model.BrowserLocation
import com.example.model.FileSortField
import com.example.model.FileViewMode
import com.example.model.GoogleDriveSafStatus
import com.example.model.HiddenItem
import com.example.model.HomeFavorite
import com.example.model.MountedRemote
import com.example.model.PinnedFavorite
import com.example.model.ProviderAuthType
import com.example.model.ProviderCategory
import com.example.model.RcloneProvider
import com.example.model.RcloneProviderCatalog
import com.example.model.RenameToken
import com.example.model.SearchStorageGroup
import com.example.model.ShortcutType
import com.example.model.SortConfig
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo
import com.example.model.isSystemUtilityFileName
import com.example.model.orderedHomeFavorites
import com.example.rclone.RcloneRuntimeInfo
import com.example.sync.RoverSyncService
import com.example.transfer.ActiveTransferInfo
import com.example.transfer.TransferRequestStore
import com.example.transfer.TransferWorker
import com.example.transfer.resolveOriginStorageAndSubfolder
import com.example.ui.components.filterDroppableEntries
import com.example.viewer.FileViewerRepository
import com.example.viewer.FileViewerState
import com.example.viewer.ViewerFormatDetector
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

data class AuthFlowState(
    val provider: RcloneProvider? = null,
    val step: Int = 1,
    val fieldValues: Map<String, String> = emptyMap(),
    val authMode: String = "",
    val oauthTokenJson: String = "",
    val isAuthorizingBrowser: Boolean = false,
    val isAuthorizingNativeDrive: Boolean = false,
    val authError: String? = null,
    val volumeName: String = "",
    val accountLabel: String = "",
    val isNameUnique: Boolean = true,
    val isMounting: Boolean = false,
    val mountedSuccessVolume: MountedRemote? = null
)

/**
 * Global state describing the navigation drawer's layout mode, default landscape behavior,
 * and current visibility.
 */
data class NavigationDrawerState(
    /** True when the navigation drawer UI is visible (either pinned beside files or open as a modal). */
    val isDrawerOpen: Boolean = false,
    /** True when the temporary modal drawer overlay is open on a non-pinned layout. */
    val isModalDrawerOpen: Boolean = false,
    /** True when the drawer is configured to open automatically by default in landscape. */
    val isDrawerOpenByDefaultInLandscape: Boolean = false,
    /** True when the drawer is pinned side-by-side next to the files pane (large landscape windows). */
    val isDrawerPinnedNextToFiles: Boolean = false,
    /** True when the current window dimensions represent a landscape layout. */
    val isLandscapeWindow: Boolean = false
)

internal fun computeNavigationDrawerState(
    windowWidthDp: Dp,
    windowHeightDp: Dp,
    isModalDrawerOpen: Boolean = false
): NavigationDrawerState {
    val isLandscape = windowWidthDp > windowHeightDp
    val isPinnedNextToFiles = isLandscape && windowWidthDp >= 840.dp && windowHeightDp >= 520.dp
    val effectiveModalOpen = if (isPinnedNextToFiles) false else isModalDrawerOpen
    return NavigationDrawerState(
        isDrawerOpen = isPinnedNextToFiles || effectiveModalOpen,
        isModalDrawerOpen = effectiveModalOpen,
        isDrawerOpenByDefaultInLandscape = isPinnedNextToFiles,
        isDrawerPinnedNextToFiles = isPinnedNextToFiles,
        isLandscapeWindow = isLandscape
    )
}

data class ZipAndShareProgress(
    val completed: Int = 0,
    val total: Int = 0
)

data class FileBrowserState(
    val location: BrowserLocation = BrowserLocation.Home,
    val drawerState: NavigationDrawerState = NavigationDrawerState(),
    val shortcuts: List<ShortcutType> = ShortcutType.DEFAULT_SHORTCUTS,
    val pinnedFavorites: List<PinnedFavorite> = emptyList(),
    val favoriteOrder: List<String> = emptyList(),
    val storages: List<StorageVolumeInfo> = emptyList(),
    val googleDriveSaf: GoogleDriveSafStatus = GoogleDriveSafStatus(),
    val entries: List<BrowserEntry> = emptyList(),
    val hiddenItems: Set<HiddenItem> = emptySet(),
    val isLoading: Boolean = false,
    val viewMode: FileViewMode = FileViewMode.ICON,
    val sortConfig: SortConfig = SortConfig(),
    val showHidden: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val isBusy: Boolean = false,
    val activeTransfers: List<ActiveTransferInfo> = emptyList(),
    val zipAndShareProgress: ZipAndShareProgress? = null,
    val isSearchActive: Boolean = false,
    val searchScope: BrowserLocation = BrowserLocation.Home,
    val searchQuery: String = "",
    val searchGroups: List<SearchStorageGroup> = emptyList(),
    val isSearching: Boolean = false
) {
    val selectedEntries: List<BrowserEntry>
        get() = (entries + searchGroups.flatMap { it.entries })
            .distinctBy { it.id }
            .filter { it.id in selectedIds }

    val title: String
        get() = when (val loc = location) {
            is BrowserLocation.Home -> "Files"
            is BrowserLocation.Category -> loc.shortcut.label
            is BrowserLocation.Directory -> {
                if (loc.safTrail.isNotEmpty()) {
                    loc.safTrail.last().second
                } else if (loc.relativePath.isBlank()) {
                    loc.storage.name
                } else {
                    loc.relativePath.trimEnd('/').substringAfterLast('/')
                }
            }
        }

    val orderedFavorites: List<HomeFavorite>
        get() = orderedHomeFavorites(shortcuts, pinnedFavorites, favoriteOrder)

    val isCurrentLocationFavorited: Boolean
        get() = when (val loc = location) {
            is BrowserLocation.Home -> false
            is BrowserLocation.Category -> loc.shortcut in shortcuts
            is BrowserLocation.Directory -> {
                val targetId = favoriteIdForDirectory(loc)
                pinnedFavorites.any { it.id == targetId }
            }
        }

    fun isEntryFavorited(entry: BrowserEntry): Boolean {
        if (!entry.isDirectory) return false
        val targetId = "fav:${entry.storageId}:${entry.path.trim('/')}"
        return pinnedFavorites.any { it.id == targetId }
    }

    fun isEntryHidden(entry: BrowserEntry): Boolean =
        hiddenItems.any { it.identifies(entry) }

    companion object {
        fun favoriteIdForDirectory(loc: BrowserLocation.Directory): String {
            val keyPath = if (loc.storage.kind == StorageKind.SAF_TREE) {
                loc.safTrail.lastOrNull()?.first.orEmpty()
            } else if (loc.storage.kind == StorageKind.REMOTE) {
                loc.relativePath.trim('/')
            } else {
                val root = loc.storage.rootPath.trimEnd('/')
                val rel = loc.relativePath.trim('/')
                if (rel.isEmpty()) root else "$root/$rel"
            }
            return "fav:${loc.storage.id}:$keyPath"
        }
    }
}

data class RoverUiState(
    val providers: List<RcloneProvider> = RcloneProviderCatalog.allProviders,
    val mountedRemotes: List<MountedRemote> = emptyList(),
    val googleDriveSaf: GoogleDriveSafStatus = GoogleDriveSafStatus(),
    val runtimeInfo: RcloneRuntimeInfo? = null,
    val authFlow: AuthFlowState = AuthFlowState(),
    val managingVolume: MountedRemote? = null,
    val viewer: FileViewerState? = null,
    val pendingApkEntry: BrowserEntry? = null,
    val statusMessage: String? = null,
    val statusActionMessage: String? = null,
    val statusActionDestination: BrowserLocation.Directory? = null,
    val drawerState: NavigationDrawerState = NavigationDrawerState(),
    val browser: FileBrowserState = FileBrowserState()
)

private data class BrowserOptions(
    val viewMode: FileViewMode,
    val sortConfig: SortConfig,
    val showHidden: Boolean,
    val hiddenItems: Set<HiddenItem>
)

private data class FavoritesSnapshot(
    val shortcuts: List<ShortcutType>,
    val pinnedFavorites: List<PinnedFavorite>,
    val favoriteOrder: List<String>,
    val googleDriveSaf: GoogleDriveSafStatus
)

private data class SelectionTransferSlice(
    val selectedIds: Set<String>,
    val isBusy: Boolean,
    val activeTransfers: List<ActiveTransferInfo>,
    val zipAndShareProgress: ZipAndShareProgress?
)

class RoverViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as RoverApplication
    private val repository: RemoteRepository = app.repository
    val fileBrowserRepository: FileBrowserRepository = app.fileBrowserRepository
    val fileViewerRepository: FileViewerRepository = app.fileViewerRepository
    val thumbnailManager: ThumbnailManager = app.thumbnailManager
    private val activeTransferTracker = app.activeTransferTracker
    private val preferences = RoverPreferences(application)

    private val _allProviders = MutableStateFlow(RcloneProviderCatalog.allProviders)
    private val _runtimeInfo = MutableStateFlow(repository.getRuntimeInfo())
    private val _authFlow = MutableStateFlow(AuthFlowState())
    private val _managingVolumeId = MutableStateFlow<String?>(null)
    private val _viewerState = MutableStateFlow<FileViewerState?>(null)
    private val _pendingApkEntry = MutableStateFlow<BrowserEntry?>(null)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _statusActionMessage = MutableStateFlow<String?>(null)
    private val _statusActionDestination = MutableStateFlow<BrowserLocation.Directory?>(null)
    private val _googleDriveSaf = MutableStateFlow(SafDriveBridge.detectGoogleDriveSaf(application))

    private val _location = MutableStateFlow<BrowserLocation>(BrowserLocation.Home)
    private val _drawerState = MutableStateFlow(NavigationDrawerState())
    private val _entries = MutableStateFlow<List<BrowserEntry>>(emptyList())
    private val _isLoadingEntries = MutableStateFlow(false)
    private val _showHidden = MutableStateFlow(false)
    private val _selectedIds = MutableStateFlow<Set<String>>(emptySet())
    private val _isFileBusy = MutableStateFlow(false)
    private val _zipAndShareProgress = MutableStateFlow<ZipAndShareProgress?>(null)
    private val _isGlobalSearchActive = MutableStateFlow(false)
    private val _searchScope = MutableStateFlow<BrowserLocation>(BrowserLocation.Home)
    private val _globalSearchQuery = MutableStateFlow("")
    private val _searchGroups = MutableStateFlow<List<SearchStorageGroup>>(emptyList())
    private val _isGlobalSearching = MutableStateFlow(false)

    private var oauthJob: Job? = null
    private var loadJob: Job? = null
    private var thumbnailPrefetchJob: Job? = null
    private var searchJob: Job? = null
    private var zipAndShareJob: Job? = null

    private val favoritesAndSafFlow = combine(
        preferences.homeShortcuts,
        preferences.pinnedFavorites,
        preferences.favoriteOrder,
        _googleDriveSaf
    ) { shortcuts, pinned, order, saf ->
        FavoritesSnapshot(shortcuts, pinned, order, saf)
    }

    private val browserCoreFlow = combine(
        _location,
        favoritesAndSafFlow,
        repository.observeMountedRemotes(),
        _entries,
        _isLoadingEntries
    ) { loc, favorites, remotes, entries, loading ->
        val storages = fileBrowserRepository.listStorages(remotes, favorites.googleDriveSaf)
        (loc to favorites) to (storages to (entries to loading))
    }

    private val globalSearchUiFlow = combine(
        _isGlobalSearchActive,
        _searchScope,
        _globalSearchQuery,
        _searchGroups,
        _isGlobalSearching
    ) { active, scopeLoc, query, groups, searching ->
        Triple(active to scopeLoc, query, groups to searching)
    }

    private val browserOptionsFlow = combine(
        preferences.viewMode,
        preferences.sortConfig,
        preferences.showHidden,
        preferences.hiddenItems
    ) { viewMode, sortCfg, showHidden, hiddenItems ->
        BrowserOptions(viewMode, sortCfg, showHidden, hiddenItems)
    }

    private val browserUiFlow = combine(
        browserCoreFlow,
        browserOptionsFlow,
        combine(
            _selectedIds,
            _isFileBusy,
            activeTransferTracker.transfers,
            _zipAndShareProgress
        ) { sel, busy, transfers, zipShare ->
            SelectionTransferSlice(sel, busy, transfers, zipShare)
        },
        globalSearchUiFlow,
        _drawerState
    ) { core, opts, transferSlice, searchTuple, drawer ->
        val (loc, favorites) = core.first
        val (storages, entriesLoading) = core.second
        val (entries, loading) = entriesLoading
        val shortcuts = favorites.shortcuts
        val pinned = favorites.pinnedFavorites
        val safStatus = favorites.googleDriveSaf
        val viewMode = opts.viewMode
        val sortCfg = opts.sortConfig
        val showHidden = opts.showHidden
        val hiddenItems = opts.hiddenItems
        val selected = transferSlice.selectedIds
        val busy = transferSlice.isBusy
        val transfers = transferSlice.activeTransfers
        val zipShare = transferSlice.zipAndShareProgress
        val (searchStatePair, searchQuery, groupsSearching) = searchTuple
        val (searchActive, searchScope) = searchStatePair
        val (groups, searching) = groupsSearching
        val visibleEntries = if (showHidden) {
            entries.filterNot { it.isSystemUtilityFile }
        } else {
            entries.filterNot { entry ->
                entry.isSystemUtilityFile || hiddenItems.any { it.hides(entry) }
            }
        }
        val visibleFavorites = pinned.filterNot { favorite ->
            isSystemUtilityFileName(favorite.label, isDirectory = true) ||
                (!showHidden && hiddenItems.any { it.hides(favorite) })
        }
        val visibleSearchGroups = groups.mapNotNull { group ->
            val visibleGroupEntries = if (showHidden) {
                group.entries.filterNot { it.isSystemUtilityFile }
            } else {
                group.entries.filterNot { entry ->
                    entry.isSystemUtilityFile || hiddenItems.any { it.hides(entry) }
                }
            }
            visibleGroupEntries.takeIf { it.isNotEmpty() }?.let {
                group.copy(entries = it)
            }
        }
        FileBrowserState(
            location = loc,
            drawerState = drawer,
            shortcuts = shortcuts,
            pinnedFavorites = visibleFavorites,
            favoriteOrder = favorites.favoriteOrder,
            storages = storages,
            googleDriveSaf = safStatus,
            entries = visibleEntries,
            hiddenItems = hiddenItems,
            isLoading = loading,
            viewMode = viewMode,
            sortConfig = sortCfg,
            showHidden = showHidden,
            selectedIds = selected,
            isBusy = busy,
            activeTransfers = transfers,
            zipAndShareProgress = zipShare,
            isSearchActive = searchActive,
            searchScope = searchScope,
            searchQuery = searchQuery,
            searchGroups = visibleSearchGroups,
            isSearching = searching
        )
    }

    private val remotesUiFlow = combine(
        _allProviders,
        repository.observeMountedRemotes(),
        _runtimeInfo
    ) { all, remotes, runtime ->
        val sortedRemotes = remotes.sortedBy { it.volumeName.lowercase(Locale.US) }
        Triple(all, sortedRemotes, runtime)
    }

    private val statusUiFlow = combine(
        _statusMessage,
        _statusActionMessage,
        _statusActionDestination
    ) { message, actionMessage, actionDestination ->
        Triple(message, actionMessage, actionDestination)
    }

    val uiState: StateFlow<RoverUiState> = combine(
        remotesUiFlow,
        _authFlow,
        combine(_managingVolumeId, _viewerState, _pendingApkEntry) { mId, viewer, apk ->
            Triple(mId, viewer, apk)
        },
        statusUiFlow,
        browserUiFlow
    ) { remCore, auth, manageViewerApk, status, browser ->
        val (providersList, remotes, runtime) = remCore
        val (managingId, viewer, apkEntry) = manageViewerApk
        RoverUiState(
            providers = providersList,
            mountedRemotes = remotes,
            googleDriveSaf = browser.googleDriveSaf,
            runtimeInfo = runtime,
            authFlow = auth,
            managingVolume = remotes.firstOrNull { it.id == managingId },
            viewer = viewer,
            pendingApkEntry = apkEntry,
            statusMessage = status.first,
            statusActionMessage = status.second,
            statusActionDestination = status.third,
            drawerState = browser.drawerState,
            browser = browser
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RoverUiState(
            runtimeInfo = repository.getRuntimeInfo(),
            googleDriveSaf = _googleDriveSaf.value,
            browser = FileBrowserState(
                googleDriveSaf = _googleDriveSaf.value,
                storages = fileBrowserRepository.listStorages(emptyList(), _googleDriveSaf.value)
            )
        )
    )

    init {
        refreshDynamicProviders()
        viewModelScope.launch {
            preferences.showHidden.collect { show ->
                val changed = _showHidden.value != show
                _showHidden.value = show
                if (changed) {
                    refreshCurrentLocation()
                }
            }
        }
    }

    private fun refreshDynamicProviders() {
        viewModelScope.launch {
            val discovered = repository.discoverDynamicProviders()
            if (discovered.isNotEmpty()) {
                _allProviders.value = RcloneProviderCatalog.mergeDynamicProviders(discovered)
            }
            _runtimeInfo.value = repository.getRuntimeInfo()
            _googleDriveSaf.value = SafDriveBridge.detectGoogleDriveSaf(getApplication())
        }
    }

    fun refreshGoogleDriveSaf() {
        _googleDriveSaf.value = SafDriveBridge.detectGoogleDriveSaf(getApplication())
    }

    fun onGoogleDriveSafTreePicked(treeUri: Uri?) {
        if (treeUri == null) return
        SafDriveBridge.takePersistableTreePermission(getApplication(), treeUri)
        val refreshed = SafDriveBridge.detectGoogleDriveSaf(getApplication())
        _googleDriveSaf.value = refreshed
        val driveStorage = fileBrowserRepository
            .listStorages(uiState.value.mountedRemotes, refreshed)
            .firstOrNull { it.kind == StorageKind.SAF_TREE }
        if (driveStorage != null && driveStorage.isLinkedSaf) {
            openStorage(driveStorage)
        }
    }

    fun unlinkGoogleDriveSaf() {
        val current = _googleDriveSaf.value.linkedTreeUri ?: return
        SafDriveBridge.releaseTreePermission(getApplication(), Uri.parse(current))
        _googleDriveSaf.value = SafDriveBridge.detectGoogleDriveSaf(getApplication())
        viewModelScope.launch {
            preferences.clearHiddenItemsForStorage(SafDriveBridge.DRIVE_SAF_STORAGE_ID)
        }
        if ((_location.value as? BrowserLocation.Directory)?.storage?.kind == StorageKind.SAF_TREE) {
            openHome()
        }
    }

    // --- Navigation Drawer State Management ---

    fun updateDrawerWindowLayout(windowWidthDp: Dp, windowHeightDp: Dp) {
        val nextDrawerState = computeNavigationDrawerState(
            windowWidthDp = windowWidthDp,
            windowHeightDp = windowHeightDp,
            isModalDrawerOpen = false
        )
        _drawerState.value = nextDrawerState
        if (nextDrawerState.isDrawerPinnedNextToFiles &&
            _location.value is BrowserLocation.Home &&
            !_isGlobalSearchActive.value
        ) {
            openHome()
        }
    }

    fun openModalDrawer() {
        _drawerState.update { current ->
            if (current.isDrawerPinnedNextToFiles) {
                current.copy(isDrawerOpen = true, isModalDrawerOpen = false)
            } else {
                current.copy(isDrawerOpen = true, isModalDrawerOpen = true)
            }
        }
    }

    fun closeModalDrawer() {
        _drawerState.update { current ->
            current.copy(
                isDrawerOpen = current.isDrawerPinnedNextToFiles,
                isModalDrawerOpen = false
            )
        }
    }

    // --- File Browser Navigation & Listing ---

    /**
     * Default home navigation action.
     *
     * When the drawer is pinned to the side in landscape ([NavigationDrawerState.isDrawerPinnedNextToFiles]),
     * replaces showing the redundant Home screen with opening internal storage at its root directory.
     */
    fun openHome() {
        closeModalDrawer()
        if (_drawerState.value.isDrawerPinnedNextToFiles) {
            openInternalStorageRoot()
            return
        }
        clearGlobalSearchInternal()
        thumbnailPrefetchJob?.cancel()
        _selectedIds.value = emptySet()
        _location.value = BrowserLocation.Home
        _entries.value = emptyList()
    }

    fun openInternalStorageRoot() {
        val storages = uiState.value.browser.storages.ifEmpty {
            fileBrowserRepository.listStorages(uiState.value.mountedRemotes, _googleDriveSaf.value)
        }
        val internal = storages.firstOrNull { it.kind == StorageKind.INTERNAL } ?: storages.firstOrNull()
        if (internal != null) {
            openStorage(internal)
        }
    }

    fun openCategory(shortcut: ShortcutType) {
        closeModalDrawer()
        clearGlobalSearchInternal()
        _selectedIds.value = emptySet()
        val loc = BrowserLocation.Category(shortcut)
        _location.value = loc
        reloadEntries(loc)
    }

    fun openStorage(
        storage: StorageVolumeInfo,
        relativePath: String = "",
        safTrail: List<Pair<String, String>> = emptyList()
    ) {
        closeModalDrawer()
        clearGlobalSearchInternal()
        _selectedIds.value = emptySet()
        val loc = BrowserLocation.Directory(storage, relativePath.trim('/'), safTrail)
        _location.value = loc
        reloadEntries(loc)
    }

    fun openBreadcrumbDirectory(
        storage: StorageVolumeInfo,
        relativePath: String = "",
        safTrail: List<Pair<String, String>> = emptyList()
    ) {
        openStorage(storage, relativePath, safTrail)
    }

    /**
     * Navigates to [destination] during an active file drag-and-drop gesture without clearing
     * [_selectedIds], closes any modal drawer, and reloads the destination listing so the user can
     * continue dragging to subfolders or restore the origin directory on cancel.
     */
    fun navigateForFileDrag(destination: BrowserLocation) {
        closeModalDrawer()
        clearGlobalSearchInternal()
        _location.value = destination
        if (destination is BrowserLocation.Home) {
            _entries.value = emptyList()
        } else {
            reloadEntries(destination)
        }
    }

    fun openStorageDirectoryById(
        storageId: String,
        relativePath: String = "",
        safDocId: String? = null,
        safLabel: String? = null
    ) {
        viewModelScope.launch {
            val remotes = uiState.value.mountedRemotes.ifEmpty {
                repository.observeMountedRemotes().first()
            }
            val saf = SafDriveBridge.detectGoogleDriveSaf(getApplication())
            _googleDriveSaf.value = saf
            val storages = fileBrowserRepository.listStorages(remotes, saf)
            val target = storages.firstOrNull { it.id == storageId } ?: return@launch
            if (target.kind == StorageKind.SAF_TREE) {
                val trail = if (!safDocId.isNullOrBlank()) {
                    listOf(safDocId to (safLabel?.takeIf { it.isNotBlank() } ?: "Folder"))
                } else {
                    emptyList()
                }
                openStorage(target, safDocId.orEmpty(), trail)
            } else {
                openStorage(target, relativePath)
            }
        }
    }

    fun startLocationSearch() {
        closeModalDrawer()
        _selectedIds.value = emptySet()
        val targetScope = _location.value
        _searchScope.value = targetScope
        _globalSearchQuery.value = ""
        _searchGroups.value = emptyList()
        _isGlobalSearching.value = false
        _isGlobalSearchActive.value = true
    }

    fun setGlobalSearchActive(active: Boolean) {
        closeModalDrawer()
        _selectedIds.value = emptySet()
        if (active) {
            val wasScoped = _searchScope.value !is BrowserLocation.Home
            _searchScope.value = BrowserLocation.Home
            if (!_isGlobalSearchActive.value) {
                _isGlobalSearchActive.value = true
            } else if (wasScoped && _globalSearchQuery.value.isNotBlank()) {
                searchJob?.cancel()
                searchJob = viewModelScope.launch {
                    executeGlobalSearch(_globalSearchQuery.value)
                }
            }
        } else {
            clearGlobalSearchInternal()
        }
    }

    fun onGlobalSearchQueryChanged(query: String) {
        _globalSearchQuery.value = query
        searchJob?.cancel()
        if (query.isBlank()) {
            _searchGroups.value = emptyList()
            _isGlobalSearching.value = false
            return
        }
        searchJob = viewModelScope.launch {
            delay(180L)
            executeGlobalSearch(query)
        }
    }

    private suspend fun executeGlobalSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) {
            _searchGroups.value = emptyList()
            _isGlobalSearching.value = false
            return
        }
        _isGlobalSearching.value = true
        try {
            val storages = uiState.value.browser.storages.ifEmpty {
                fileBrowserRepository.listStorages(uiState.value.mountedRemotes, _googleDriveSaf.value)
            }
            val sort = uiState.value.browser.sortConfig
            val scopeLoc = _searchScope.value
            val results = fileBrowserRepository.searchInLocation(
                query = clean,
                location = scopeLoc,
                storages = storages,
                sortConfig = sort,
                showHidden = _showHidden.value
            )
            if (_isGlobalSearchActive.value &&
                _globalSearchQuery.value.trim() == clean &&
                _searchScope.value == scopeLoc
            ) {
                _searchGroups.value = results
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            _statusMessage.value = err.message ?: "Search failed"
        } finally {
            _isGlobalSearching.value = false
        }
    }

    private fun clearGlobalSearchInternal() {
        searchJob?.cancel()
        _isGlobalSearchActive.value = false
        _searchScope.value = BrowserLocation.Home
        _globalSearchQuery.value = ""
        _searchGroups.value = emptyList()
        _isGlobalSearching.value = false
    }

    fun openRemoteVolume(volume: MountedRemote) {
        val storage = uiState.value.browser.storages.firstOrNull { it.remoteId == volume.id }
            ?: StorageVolumeInfo(
                id = "remote:${volume.id}",
                name = volume.volumeName,
                kind = StorageKind.REMOTE,
                rootPath = "${volume.id}:",
                remoteId = volume.id,
                providerId = volume.providerId
            )
        openStorage(storage)
    }

    fun openPinnedFavorite(favorite: PinnedFavorite) {
        val storage = uiState.value.browser.storages.firstOrNull { it.id == favorite.storageId }
        if (storage == null) {
            _statusMessage.value = "Storage unavailable"
            return
        }
        if (storage.kind == StorageKind.SAF_TREE) {
            val trail = if (favorite.relativePath.isBlank()) {
                emptyList()
            } else {
                listOf(favorite.relativePath to favorite.label)
            }
            openStorage(storage, favorite.relativePath, trail)
        } else {
            val rel = if (storage.kind == StorageKind.REMOTE) {
                favorite.relativePath.trim('/')
            } else {
                val rootPrefix = storage.rootPath.trimEnd('/')
                favorite.relativePath.removePrefix(rootPrefix).trim('/')
            }
            openStorage(storage, rel)
        }
    }

    fun openEntry(entry: BrowserEntry, onOpenFile: (BrowserEntry) -> Unit) {
        if (_selectedIds.value.isNotEmpty()) {
            toggleSelection(entry.id)
            return
        }
        if (entry.isDirectory) {
            val storage = uiState.value.browser.storages.firstOrNull { it.id == entry.storageId } ?: return
            if (storage.kind == StorageKind.SAF_TREE) {
                val currentLoc = _location.value as? BrowserLocation.Directory
                val currentTrail = if (!_isGlobalSearchActive.value && currentLoc?.storage?.id == storage.id) {
                    currentLoc.safTrail
                } else {
                    emptyList()
                }
                openStorage(storage, entry.path, currentTrail + (entry.path to entry.name))
            } else {
                val rel = if (storage.kind == StorageKind.REMOTE) {
                    entry.path
                } else {
                    val rootPrefix = storage.rootPath.trimEnd('/')
                    entry.path.removePrefix(rootPrefix).trim('/')
                }
                openStorage(storage, rel)
            }
        } else {
            onOpenFile(entry)
        }
    }

    fun navigateUp(): Boolean {
        if (_drawerState.value.isModalDrawerOpen && !_drawerState.value.isDrawerPinnedNextToFiles) {
            closeModalDrawer()
            return true
        }
        if (_selectedIds.value.isNotEmpty()) {
            _selectedIds.value = emptySet()
            return true
        }
        if (_isGlobalSearchActive.value) {
            setGlobalSearchActive(false)
            return true
        }
        return when (val loc = _location.value) {
            is BrowserLocation.Home -> false
            is BrowserLocation.Category -> {
                openHome()
                true
            }
            is BrowserLocation.Directory -> {
                if (loc.storage.kind == StorageKind.SAF_TREE) {
                    if (loc.safTrail.isEmpty()) {
                        openHome()
                    } else {
                        val parentTrail = loc.safTrail.dropLast(1)
                        val parentDoc = parentTrail.lastOrNull()?.first.orEmpty()
                        openStorage(loc.storage, parentDoc, parentTrail)
                    }
                    true
                } else {
                    val clean = loc.relativePath.trim('/')
                    if (clean.isEmpty()) {
                        if (_drawerState.value.isDrawerPinnedNextToFiles &&
                            loc.storage.kind == StorageKind.INTERNAL
                        ) {
                            false
                        } else {
                            openHome()
                            true
                        }
                    } else {
                        val parentRel = clean.substringBeforeLast('/', "")
                        openStorage(loc.storage, parentRel)
                        true
                    }
                }
            }
        }
    }

    fun refreshCurrentLocation() {
        val loc = _location.value
        if (loc !is BrowserLocation.Home) {
            reloadEntries(loc)
        }
        if (_isGlobalSearchActive.value && _globalSearchQuery.value.isNotBlank()) {
            searchJob?.cancel()
            searchJob = viewModelScope.launch {
                executeGlobalSearch(_globalSearchQuery.value)
            }
        }
    }

    private fun reloadEntries(location: BrowserLocation, sortOverride: SortConfig? = null) {
        loadJob?.cancel()
        thumbnailPrefetchJob?.cancel()
        loadJob = viewModelScope.launch {
            _isLoadingEntries.value = true
            val sort = sortOverride ?: uiState.value.browser.sortConfig
            val items = fileBrowserRepository.loadEntries(location, sort, _showHidden.value)
            _entries.value = items
            _isLoadingEntries.value = false
            if (items.isNotEmpty()) {
                thumbnailPrefetchJob = viewModelScope.launch {
                    thumbnailManager.prefetchThumbnails(items)
                }
            }
        }
    }

    fun setShowHidden(show: Boolean) {
        _showHidden.value = show
        viewModelScope.launch { preferences.setShowHidden(show) }
        refreshCurrentLocation()
    }

    fun setViewMode(mode: FileViewMode) {
        viewModelScope.launch { preferences.setViewMode(mode) }
    }

    fun setSortField(field: FileSortField) {
        val current = uiState.value.browser.sortConfig
        val next = current.copy(field = field)
        applySort(next)
    }

    fun toggleSortDirection() {
        val current = uiState.value.browser.sortConfig
        val next = current.copy(ascending = !current.ascending)
        applySort(next)
    }

    private fun applySort(next: SortConfig) {
        viewModelScope.launch { preferences.setSortConfig(next) }
        val loc = _location.value
        if (loc !is BrowserLocation.Home) {
            val foldersFirst = loc is BrowserLocation.Directory ||
                (loc is BrowserLocation.Category && loc.shortcut == ShortcutType.TRASH)
            _entries.value = fileBrowserRepository.sortEntries(_entries.value, next, foldersFirst)
        }
        if (_isGlobalSearchActive.value && _searchGroups.value.isNotEmpty()) {
            val searchScope = _searchScope.value
            val searchFoldersFirst = searchScope !is BrowserLocation.Category ||
                searchScope.shortcut == ShortcutType.TRASH
            _searchGroups.update { groups ->
                groups.map { grp ->
                    grp.copy(entries = fileBrowserRepository.sortEntries(grp.entries, next, foldersFirst = searchFoldersFirst))
                }
            }
        }
    }

    fun updateShortcuts(shortcuts: List<ShortcutType>) {
        viewModelScope.launch { preferences.setHomeShortcuts(shortcuts) }
    }

    fun updateFavoriteOrder(order: List<String>) {
        viewModelScope.launch { preferences.setFavoriteOrder(order) }
    }

    fun toggleFavoriteForCurrentLocation() {
        val loc = _location.value
        viewModelScope.launch {
            when (loc) {
                is BrowserLocation.Home -> Unit
                is BrowserLocation.Category -> {
                    val cur = uiState.value.browser.shortcuts
                    val added = loc.shortcut !in cur
                    val next = if (added) cur + loc.shortcut else cur - loc.shortcut
                    preferences.setHomeShortcuts(next)
                    _statusMessage.value = if (added) "Added to Favorites" else "Removed from Favorites"
                }
                is BrowserLocation.Directory -> {
                    val pathKey = if (loc.storage.kind == StorageKind.SAF_TREE) {
                        loc.safTrail.lastOrNull()?.first.orEmpty()
                    } else if (loc.storage.kind == StorageKind.REMOTE) {
                        loc.relativePath.trim('/')
                    } else {
                        val root = loc.storage.rootPath.trimEnd('/')
                        val rel = loc.relativePath.trim('/')
                        if (rel.isEmpty()) root else "$root/$rel"
                    }
                    val fav = PinnedFavorite(
                        id = FileBrowserState.favoriteIdForDirectory(loc),
                        label = uiState.value.browser.title,
                        storageId = loc.storage.id,
                        storageKind = loc.storage.kind,
                        relativePath = pathKey,
                        remoteId = loc.storage.remoteId,
                        treeUri = loc.storage.treeUri
                    )
                    val added = preferences.togglePinnedFavorite(fav)
                    _statusMessage.value = if (added) "Added to Favorites" else "Removed from Favorites"
                }
            }
        }
    }

    fun toggleFavoriteForEntry(entry: BrowserEntry) {
        if (!entry.isDirectory) return
        viewModelScope.launch {
            val fav = PinnedFavorite(
                id = "fav:${entry.storageId}:${entry.path.trim('/')}",
                label = entry.name,
                storageId = entry.storageId,
                storageKind = entry.storageKind,
                relativePath = entry.path,
                remoteId = entry.remoteId,
                treeUri = entry.treeUri
            )
            val added = preferences.togglePinnedFavorite(fav)
            _selectedIds.value = emptySet()
            _statusMessage.value = if (added) "Added to Favorites" else "Removed from Favorites"
        }
    }

    fun toggleHiddenForEntry(entry: BrowserEntry) {
        toggleHiddenForEntries(listOf(entry))
    }

    fun toggleHiddenForEntries(entries: List<BrowserEntry>) {
        if (entries.isEmpty()) return
        val shouldHide = entries.any { !uiState.value.browser.isEntryHidden(it) }
        val targetEntries = entries.filter { uiState.value.browser.isEntryHidden(it) != shouldHide }
        if (targetEntries.isEmpty()) {
            _selectedIds.value = emptySet()
            return
        }
        val items = targetEntries.map { entry ->
            HiddenItem(
                storageId = entry.storageId,
                storageKind = entry.storageKind,
                path = entry.path,
                isDirectory = entry.isDirectory
            )
        }
        _selectedIds.value = emptySet()
        viewModelScope.launch {
            preferences.setHiddenItems(items, hidden = shouldHide)
            _statusMessage.value = if (targetEntries.size == 1) {
                val name = targetEntries.first().name
                if (shouldHide) "Hidden \"$name\"" else "Shown \"$name\""
            } else {
                if (shouldHide) "Hidden ${targetEntries.size} items" else "Shown ${targetEntries.size} items"
            }
        }
    }

    fun removePinnedFavorite(id: String) {
        viewModelScope.launch {
            preferences.removePinnedFavorite(id)
        }
    }

    // --- Selection & Drag Selection ---

    fun toggleSelection(id: String) {
        _selectedIds.update { cur -> if (id in cur) cur - id else cur + id }
    }

    fun setSelection(ids: Set<String>) {
        _selectedIds.value = ids
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    fun selectAll() {
        val browser = uiState.value.browser
        val pool = if (browser.isSearchActive) {
            browser.searchGroups.flatMap { it.entries }
        } else {
            browser.entries
        }
        _selectedIds.value = pool.map { it.id }.toSet()
    }

    // --- File Operations ---

    fun createFolder(name: String) {
        val loc = _location.value as? BrowserLocation.Directory ?: return
        viewModelScope.launch {
            _isFileBusy.value = true
            val res = fileBrowserRepository.createFolder(loc, name)
            _isFileBusy.value = false
            res.fold(
                onSuccess = { reloadEntries(loc) },
                onFailure = { _statusMessage.value = it.message ?: "Could not create folder" }
            )
        }
    }

    fun renameSelected(entry: BrowserEntry, newName: String) {
        viewModelScope.launch {
            _isFileBusy.value = true
            val res = fileBrowserRepository.renameEntry(entry, newName)
            _isFileBusy.value = false
            res.fold(
                onSuccess = {
                    _selectedIds.value = emptySet()
                    adjustLocationAfterDirectoryRename(entry, newName)
                    refreshCurrentLocation()
                },
                onFailure = { _statusMessage.value = it.message ?: "Rename failed" }
            )
        }
    }

    fun batchRenameSelected(entries: List<BrowserEntry>, tokens: List<RenameToken>) {
        viewModelScope.launch {
            _isFileBusy.value = true
            val res = fileBrowserRepository.batchRename(entries, tokens)
            _isFileBusy.value = false
            res.fold(
                onSuccess = { count ->
                    _selectedIds.value = emptySet()
                    _statusMessage.value = "Renamed $count item(s)"
                    refreshCurrentLocation()
                },
                onFailure = { _statusMessage.value = it.message ?: "Batch rename failed" }
            )
        }
    }

    fun deleteSelected(entries: List<BrowserEntry>) {
        viewModelScope.launch {
            _isFileBusy.value = true
            val res = fileBrowserRepository.deleteEntries(entries)
            _isFileBusy.value = false
            res.fold(
                onSuccess = { count ->
                    _selectedIds.value = emptySet()
                    _statusMessage.value = "Deleted $count item(s)"
                    adjustLocationAfterDirectoriesRemoved(entries)
                    refreshCurrentLocation()
                },
                onFailure = { _statusMessage.value = it.message ?: "Delete failed" }
            )
        }
    }

    fun compressSelected(entries: List<BrowserEntry>, archiveName: String) {
        viewModelScope.launch {
            if (entries.isEmpty()) return@launch
            var registeredWorkId: java.util.UUID? = null
            try {
                val browserState = uiState.value.browser
                val (originStorage, originSubfolder) = resolveOriginStorageAndSubfolder(
                    entry = entries.first(),
                    storages = browserState.storages,
                    currentLocation = browserState.location
                )
                val cleanZipName = com.example.files.LocalStorageEngine.sanitizeName(archiveName).let {
                    if (it.endsWith(".zip", ignoreCase = true)) it else "$it.zip"
                }
                val destination = (_location.value as? BrowserLocation.Directory)
                    ?: BrowserLocation.Directory(originStorage, originSubfolder)
                val workManager = WorkManager.getInstance(getApplication())
                val requestId = TransferRequestStore.save(
                    context = getApplication(),
                    entries = entries,
                    destination = destination,
                    isMove = false,
                    archiveName = cleanZipName
                )
                val requestPath = TransferRequestStore.path(getApplication(), requestId)
                val request = OneTimeWorkRequestBuilder<TransferWorker>()
                    .setInputData(
                        workDataOf(
                            TransferWorker.KEY_REQUEST_ID to requestId,
                            TransferWorker.KEY_REQUEST_PATH to requestPath
                        )
                    )
                    .build()
                registeredWorkId = request.id
                activeTransferTracker.register(
                    ActiveTransferInfo(
                        id = request.id.toString(),
                        workId = request.id,
                        entries = entries,
                        originStorage = originStorage,
                        originSubfolder = originSubfolder,
                        destination = destination,
                        isMove = false,
                        archiveName = cleanZipName
                    )
                )
                _selectedIds.value = emptySet()
                workManager.enqueue(request)
                val info = workManager.getWorkInfoByIdFlow(request.id)
                    .first { it?.state?.isFinished == true }
                    ?: error("Archive worker returned no result")

                activeTransferTracker.remove(request.id)
                when (info.state) {
                    androidx.work.WorkInfo.State.SUCCEEDED -> {
                        val count = info.outputData.getInt(TransferWorker.KEY_COMPLETED_COUNT, 0)
                        _statusMessage.value = "Archived $count file(s)"
                        refreshCurrentLocation()
                    }
                    androidx.work.WorkInfo.State.CANCELLED -> {
                        _statusMessage.value = "Archive cancelled"
                        refreshCurrentLocation()
                    }
                    else -> {
                        _statusMessage.value =
                            info.outputData.getString(TransferWorker.KEY_ERROR) ?: "Archive failed"
                    }
                }
            } catch (cancelled: CancellationException) {
                registeredWorkId?.let { activeTransferTracker.remove(it) }
                throw cancelled
            } catch (error: Exception) {
                registeredWorkId?.let { activeTransferTracker.remove(it) }
                _statusMessage.value = error.message ?: "Archive failed"
            }
        }
    }

    fun extractSelectedArchive(entry: BrowserEntry) {
        val dirLoc = _location.value as? BrowserLocation.Directory
        viewModelScope.launch {
            _isFileBusy.value = true
            val res = fileBrowserRepository.extractArchive(entry, dirLoc)
            _isFileBusy.value = false
            res.fold(
                onSuccess = { count ->
                    _selectedIds.value = emptySet()
                    _statusMessage.value = "Extracted $count file(s)"
                    refreshCurrentLocation()
                },
                onFailure = { _statusMessage.value = it.message ?: "Extract failed" }
            )
        }
    }

    fun dropDraggedEntries(entries: List<BrowserEntry>, destination: BrowserLocation.Directory) {
        val valid = filterDroppableEntries(entries, destination)
        if (valid.isEmpty()) return
        transferSelected(valid, destination, isMove = true)
    }

    fun transferSelected(entries: List<BrowserEntry>, destination: BrowserLocation.Directory, isMove: Boolean) {
        viewModelScope.launch {
            if (entries.isEmpty()) return@launch
            var registeredWorkId: java.util.UUID? = null
            try {
                val browserState = uiState.value.browser
                val (originStorage, originSubfolder) = resolveOriginStorageAndSubfolder(
                    entry = entries.first(),
                    storages = browserState.storages,
                    currentLocation = browserState.location
                )
                val workManager = WorkManager.getInstance(getApplication())
                val requestId = TransferRequestStore.save(getApplication(), entries, destination, isMove)
                val requestPath = TransferRequestStore.path(getApplication(), requestId)
                val request = OneTimeWorkRequestBuilder<TransferWorker>()
                    .setInputData(
                        workDataOf(
                            TransferWorker.KEY_REQUEST_ID to requestId,
                            TransferWorker.KEY_REQUEST_PATH to requestPath
                        )
                    )
                    .build()
                registeredWorkId = request.id
                activeTransferTracker.register(
                    ActiveTransferInfo(
                        id = request.id.toString(),
                        workId = request.id,
                        entries = entries,
                        originStorage = originStorage,
                        originSubfolder = originSubfolder,
                        destination = destination,
                        isMove = isMove
                    )
                )
                _selectedIds.value = emptySet()
                workManager.enqueue(request)
                val info = workManager.getWorkInfoByIdFlow(request.id)
                    .first { it?.state?.isFinished == true }
                    ?: error("Transfer worker returned no result")

                activeTransferTracker.remove(request.id)
                when (info.state) {
                    androidx.work.WorkInfo.State.SUCCEEDED -> {
                        val count = info.outputData.getInt(TransferWorker.KEY_COMPLETED_COUNT, 0)
                        setStatusMessage(
                            message = if (isMove) "Moved $count item(s)" else "Copied $count item(s)",
                            actionDestination = destination
                        )
                        if (isMove) adjustLocationAfterDirectoriesRemoved(entries)
                        refreshCurrentLocation()
                    }
                    androidx.work.WorkInfo.State.CANCELLED -> {
                        _statusMessage.value = "Transfer cancelled"
                        refreshCurrentLocation()
                    }
                    else -> {
                        _statusMessage.value =
                            info.outputData.getString(TransferWorker.KEY_ERROR) ?: "Transfer failed"
                    }
                }
            } catch (cancelled: CancellationException) {
                registeredWorkId?.let { activeTransferTracker.remove(it) }
                throw cancelled
            } catch (error: Exception) {
                registeredWorkId?.let { activeTransferTracker.remove(it) }
                _statusMessage.value = error.message ?: "Transfer failed"
            }
        }
    }

    fun cancelTransfer(transferId: String) {
        val transfer = activeTransferTracker.findById(transferId) ?: return
        WorkManager.getInstance(getApplication()).cancelWorkById(transfer.workId)
        activeTransferTracker.remove(transfer.workId)
    }

    private fun entryRelativePath(entry: BrowserEntry, storage: StorageVolumeInfo): String {
        return when (storage.kind) {
            StorageKind.REMOTE -> entry.path.trim('/')
            StorageKind.SAF_TREE -> entry.path
            StorageKind.INTERNAL, StorageKind.EXTERNAL -> {
                val rootPrefix = storage.rootPath.trimEnd('/')
                entry.path.removePrefix(rootPrefix).trim('/')
            }
        }
    }

    private fun adjustLocationAfterDirectoryRename(entry: BrowserEntry, rawNewName: String) {
        if (!entry.isDirectory) return
        val loc = _location.value as? BrowserLocation.Directory ?: return
        if (loc.storage.id != entry.storageId) return
        val cleanName = com.example.files.LocalStorageEngine.sanitizeName(rawNewName)
        if (loc.storage.kind == StorageKind.SAF_TREE) {
            val idx = loc.safTrail.indexOfFirst { it.first == entry.path }
            if (idx >= 0) {
                val updatedTrail = loc.safTrail.mapIndexed { i, pair ->
                    if (i == idx) pair.first to cleanName else pair
                }
                _location.value = loc.copy(safTrail = updatedTrail)
            }
            return
        }
        val oldRel = entryRelativePath(entry, loc.storage)
        val currentRel = loc.relativePath.trim('/')
        if (oldRel.isEmpty()) return
        if (currentRel == oldRel || currentRel.startsWith("$oldRel/")) {
            val parentRel = oldRel.substringBeforeLast('/', "")
            val renamedRel = if (parentRel.isEmpty()) cleanName else "$parentRel/$cleanName"
            val suffix = currentRel.removePrefix(oldRel)
            _location.value = loc.copy(relativePath = "$renamedRel$suffix".trim('/'))
        }
    }

    private fun adjustLocationAfterDirectoriesRemoved(entries: List<BrowserEntry>) {
        val loc = _location.value as? BrowserLocation.Directory ?: return
        val matchingDirs = entries.filter { it.isDirectory && it.storageId == loc.storage.id }
        if (matchingDirs.isEmpty()) return

        if (loc.storage.kind == StorageKind.SAF_TREE) {
            val firstIdx = matchingDirs.mapNotNull { dir ->
                loc.safTrail.indexOfFirst { it.first == dir.path }.takeIf { it >= 0 }
            }.minOrNull() ?: return
            val parentTrail = loc.safTrail.take(firstIdx)
            val parentDoc = parentTrail.lastOrNull()?.first.orEmpty()
            _location.value = loc.copy(relativePath = parentDoc, safTrail = parentTrail)
            return
        }

        val currentRel = loc.relativePath.trim('/')
        val hitOldRel = matchingDirs
            .map { entryRelativePath(it, loc.storage) }
            .filter { oldRel -> oldRel.isNotEmpty() && (currentRel == oldRel || currentRel.startsWith("$oldRel/")) }
            .minByOrNull { it.length }
            ?: return
        val parentRel = hitOldRel.substringBeforeLast('/', "")
        _location.value = loc.copy(relativePath = parentRel)
    }

    fun shareEntries(entries: List<BrowserEntry>, onShareReady: (Intent) -> Unit) {
        viewModelScope.launch {
            _isFileBusy.value = true
            val res = fileBrowserRepository.prepareShareUris(entries)
            _isFileBusy.value = false
            res.fold(
                onSuccess = { uris ->
                    val intent = if (uris.size == 1) {
                        val mime = entries.firstOrNull { !it.isDirectory }?.mimeType ?: "*/*"
                        Intent(Intent.ACTION_SEND).apply {
                            type = mime
                            putExtra(Intent.EXTRA_STREAM, uris.first())
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    } else {
                        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                            type = "*/*"
                            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(uris))
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    }
                    onShareReady(Intent.createChooser(intent, null))
                },
                onFailure = { _statusMessage.value = it.message ?: "Unable to share" }
            )
        }
    }

    fun zipAndShareEntries(entries: List<BrowserEntry>, onShareReady: (Intent) -> Unit) {
        if (entries.isEmpty()) return
        zipAndShareJob?.cancel()
        zipAndShareJob = viewModelScope.launch {
            _zipAndShareProgress.value = ZipAndShareProgress(
                completed = 0,
                total = entries.size.coerceAtLeast(1)
            )
            val res = try {
                fileBrowserRepository.prepareZipShareUri(entries) { completed, total ->
                    _zipAndShareProgress.value = ZipAndShareProgress(
                        completed = completed,
                        total = total
                    )
                }
            } finally {
                _zipAndShareProgress.value = null
            }
            res.fold(
                onSuccess = { zipUri ->
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/zip"
                        putExtra(Intent.EXTRA_STREAM, zipUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    onShareReady(Intent.createChooser(intent, null))
                },
                onFailure = { _statusMessage.value = it.message ?: "Unable to zip and share" }
            )
        }
    }

    fun cancelZipAndShare() {
        zipAndShareJob?.cancel()
        zipAndShareJob = null
        _zipAndShareProgress.value = null
    }

    fun openSingleFile(entry: BrowserEntry, onIntentReady: (Intent) -> Unit) {
        val resolvedMime = if (ViewerFormatDetector.isApkEntry(entry)) {
            "application/vnd.android.package-archive"
        } else {
            entry.mimeType.ifBlank { "*/*" }
        }
        val excludedSelf = arrayOf(ComponentName(getApplication(), ShareToPickerActivity::class.java))

        viewModelScope.launch {
            if (entry.storageKind == StorageKind.SAF_TREE && !entry.treeUri.isNullOrBlank()) {
                val treeUri = Uri.parse(entry.treeUri)
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.path)
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(docUri, resolvedMime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(viewIntent, null).apply {
                    putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, excludedSelf)
                }
                onIntentReady(chooser)
                return@launch
            }
            _isFileBusy.value = true
            val res = fileBrowserRepository.prepareShareUris(listOf(entry))
            _isFileBusy.value = false
            res.fold(
                onSuccess = { uris ->
                    val uri = uris.firstOrNull() ?: return@fold
                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, resolvedMime)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(viewIntent, null).apply {
                        putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, excludedSelf)
                    }
                    onIntentReady(chooser)
                },
                onFailure = { _statusMessage.value = it.message ?: "Unable to open file" }
            )
        }
    }

    suspend fun loadFolderPickerChildren(loc: BrowserLocation.Directory): List<BrowserEntry> {
        return fileBrowserRepository.loadEntries(
            location = loc,
            sortConfig = SortConfig(FileSortField.NAME, true),
            showHidden = _showHidden.value
        ).filter { it.isDirectory }
    }

    fun handleTappedFile(entry: BrowserEntry) {
        if (entry.isDirectory) return
        if (ViewerFormatDetector.isApkEntry(entry)) {
            _pendingApkEntry.value = entry
        } else {
            openFileViewer(entry)
        }
    }

    fun dismissApkPrompt() {
        _pendingApkEntry.value = null
    }

    fun openFileViewer(entry: BrowserEntry, forceArchiveInspect: Boolean = false) {
        if (entry.isDirectory) return
        val pool = if (_isGlobalSearchActive.value) {
            _searchGroups.value.flatMap { it.entries }
        } else {
            _entries.value
        }.filter { !it.isDirectory }
        val items = if (pool.any { it.id == entry.id }) pool else listOf(entry)
        val idx = items.indexOfFirst { it.id == entry.id }.coerceAtLeast(0)
        _viewerState.value = FileViewerState(
            items = items,
            currentIndex = idx,
            forceArchiveInspect = forceArchiveInspect
        )
    }

    fun navigateViewer(delta: Int) {
        _viewerState.update { cur ->
            cur ?: return@update null
            val nextIdx = (cur.currentIndex + delta).coerceIn(0, (cur.items.size - 1).coerceAtLeast(0))
            cur.copy(currentIndex = nextIdx, forceArchiveInspect = false)
        }
    }

    fun closeViewer() {
        _viewerState.value = null
    }

    // --- Remotes Management ---

    fun clearStatusMessage() {
        _statusMessage.value = null
        _statusActionMessage.value = null
        _statusActionDestination.value = null
    }

    fun showStatusMessage(message: String) {
        setStatusMessage(message)
    }

    fun showDestinationStatusMessage(
        message: String,
        storageId: String,
        relativePath: String,
        safDocId: String? = null,
        safLabel: String? = null
    ) {
        viewModelScope.launch {
            val remotes = uiState.value.mountedRemotes.ifEmpty {
                repository.observeMountedRemotes().first()
            }
            val saf = SafDriveBridge.detectGoogleDriveSaf(getApplication())
            _googleDriveSaf.value = saf
            val storages = fileBrowserRepository.listStorages(remotes, saf)
            val storage = storages.firstOrNull { it.id == storageId }
            val destination = when {
                storage == null -> null
                storage.kind == StorageKind.SAF_TREE -> {
                    val trail = if (!safDocId.isNullOrBlank()) {
                        listOf(safDocId to (safLabel?.takeIf { it.isNotBlank() } ?: "Folder"))
                    } else {
                        emptyList()
                    }
                    BrowserLocation.Directory(storage, safDocId.orEmpty(), trail)
                }
                else -> BrowserLocation.Directory(storage, relativePath)
            }
            setStatusMessage(message, destination)
        }
    }

    private fun setStatusMessage(
        message: String,
        actionDestination: BrowserLocation.Directory? = null
    ) {
        _statusActionMessage.value = message.takeIf { actionDestination != null }
        _statusActionDestination.value = actionDestination
        _statusMessage.value = message
    }

    suspend fun exportRcloneConfig(): String = repository.exportRcloneConfigText()

    suspend fun importRcloneConfig(configText: String): Result<RcloneConfigImportResult> =
        try {
            Result.success(repository.importRcloneConfigText(configText))
        } catch (error: IllegalArgumentException) {
            Result.failure(error)
        }

    fun openProviderAuth(provider: RcloneProvider) {
        val defaults = provider.fields.filter { it.defaultValue.isNotBlank() }.associate { it.key to it.defaultValue }
        val suggested = suggestUniqueName(provider.displayName, uiState.value.mountedRemotes)
        _managingVolumeId.value = null
        _authFlow.value = AuthFlowState(
            provider = provider,
            step = 1,
            fieldValues = defaults,
            volumeName = suggested,
            isNameUnique = true
        )
    }

    fun closeProviderAuth() {
        oauthJob?.cancel()
        repository.rcloneEngine.cancelActiveAuth()
        _authFlow.value = AuthFlowState()
    }

    fun cancelBrowserOAuth() {
        oauthJob?.cancel()
        repository.rcloneEngine.cancelActiveAuth()
        _authFlow.update { it.copy(isAuthorizingBrowser = false) }
    }

    fun updateFieldValue(key: String, value: String) {
        _authFlow.update { state ->
            state.copy(fieldValues = state.fieldValues + (key to value), authError = null)
        }
    }

    fun updateOAuthTokenJson(token: String) {
        _authFlow.update {
            it.copy(
                oauthTokenJson = token,
                authMode = if (token.isNotBlank()) "" else it.authMode,
                authError = null
            )
        }
    }

    fun startNativeGoogleDriveAuth(
        activity: Activity?,
        onLaunchIntentSender: (IntentSender) -> Unit
    ) {
        if (activity == null) {
            _authFlow.update { it.copy(authError = "Unable to access Activity for Google Sign-In.") }
            return
        }
        _authFlow.update {
            it.copy(isAuthorizingNativeDrive = true, authError = null)
        }
        viewModelScope.launch {
            val outcome = GoogleDriveAuthHelper.requestAuthorization(activity)
            outcome.fold(
                onSuccess = { res ->
                    when (res) {
                        is DriveAuthOutcome.Authorized -> handleNativeDriveToken(res.accessToken)
                        is DriveAuthOutcome.NeedsResolution -> onLaunchIntentSender(res.intentSender)
                    }
                },
                onFailure = { err ->
                    _authFlow.update {
                        it.copy(
                            isAuthorizingNativeDrive = false,
                            authError = err.message ?: "Google Drive authorization failed"
                        )
                    }
                }
            )
        }
    }

    fun onGoogleDriveConsentResult(resultCode: Int, data: Intent?) {
        if (resultCode == Activity.RESULT_CANCELED && data == null) {
            _authFlow.update {
                it.copy(
                    isAuthorizingNativeDrive = false,
                    authError = "Google Drive sign-in was cancelled."
                )
            }
            return
        }
        val parsed = GoogleDriveAuthHelper.parseConsentResult(getApplication(), data)
        parsed.fold(
            onSuccess = { token -> handleNativeDriveToken(token) },
            onFailure = { err ->
                _authFlow.update {
                    it.copy(
                        isAuthorizingNativeDrive = false,
                        authError = err.message ?: "Google Drive authorization failed"
                    )
                }
            }
        )
    }

    private fun handleNativeDriveToken(accessToken: String) {
        viewModelScope.launch {
            val userInfo = GoogleDriveAuthHelper.fetchUserInfo(accessToken)
            val email = userInfo?.email.orEmpty()
            val label = email.ifBlank { userInfo?.displayName.orEmpty().ifBlank { "Google Account" } }
            val existingRemotes = uiState.value.mountedRemotes
            val suggested = if (email.isNotBlank() && existingRemotes.any {
                    it.volumeName.equals("Google Drive", ignoreCase = true)
                }
            ) {
                suggestUniqueName("Google Drive (${email.substringBefore('@')})", existingRemotes)
            } else {
                suggestUniqueName("Google Drive", existingRemotes)
            }
            _authFlow.update { state ->
                val updatedFields = state.fieldValues + mapOf(
                    "auth_mode" to GoogleDriveApiClient.AUTH_MODE_GOOGLE_IDENTITY,
                    "access_token" to accessToken,
                    "account_email" to email
                )
                state.copy(
                    authMode = GoogleDriveApiClient.AUTH_MODE_GOOGLE_IDENTITY,
                    fieldValues = updatedFields,
                    accountLabel = label,
                    volumeName = suggested,
                    isNameUnique = isNameUniqueLocally(suggested),
                    isAuthorizingNativeDrive = false,
                    step = 2,
                    authError = null
                )
            }
        }
    }

    fun startBrowserOAuth(onLaunchUrl: (String) -> Unit) {
        val provider = _authFlow.value.provider ?: return
        oauthJob?.cancel()
        _authFlow.update { it.copy(isAuthorizingBrowser = true, authError = null) }
        oauthJob = viewModelScope.launch {
            val fields = _authFlow.value.fieldValues
            val result = repository.rcloneEngine.authorizeOAuth(
                providerId = provider.id,
                clientId = fields["client_id"],
                clientSecret = fields["client_secret"],
                onAuthUrlReady = onLaunchUrl
            )
            result.fold(
                onSuccess = { tokenJson ->
                    app.oauthCompletedEvents.tryEmit(Unit)
                    _authFlow.update {
                        it.copy(
                            authMode = "",
                            oauthTokenJson = tokenJson,
                            isAuthorizingBrowser = false,
                            step = 2,
                            authError = null
                        )
                    }
                },
                onFailure = { err ->
                    _authFlow.update {
                        it.copy(isAuthorizingBrowser = false, authError = err.message ?: "OAuth failed")
                    }
                }
            )
        }
    }

    fun proceedToNamingStep() {
        val state = _authFlow.value
        val provider = state.provider ?: return
        val missing = provider.fields.firstOrNull { it.isRequired && state.fieldValues[it.key].isNullOrBlank() }
        if (missing != null) {
            _authFlow.update { it.copy(authError = "Please enter ${missing.label}") }
            return
        }
        val hasNativeDriveToken = state.authMode == GoogleDriveApiClient.AUTH_MODE_GOOGLE_IDENTITY &&
            !state.fieldValues["access_token"].isNullOrBlank()
        if (provider.authType == ProviderAuthType.OAUTH2 && !hasNativeDriveToken && state.oauthTokenJson.isBlank()) {
            val msg = if (provider.id == "drive") {
                "Sign in with Google or paste an rclone OAuth token JSON."
            } else {
                "Authenticate via browser or paste an rclone OAuth token JSON."
            }
            _authFlow.update { it.copy(authError = msg) }
            return
        }
        val suggested = suggestUniqueName(provider.displayName, uiState.value.mountedRemotes)
        _authFlow.update {
            val volName = if (it.volumeName.isBlank()) suggested else it.volumeName
            it.copy(
                step = 2,
                volumeName = volName,
                isNameUnique = isNameUniqueLocally(volName),
                authError = null
            )
        }
    }

    fun backToAuthStep() {
        _authFlow.update { it.copy(step = 1, authError = null) }
    }

    fun updateVolumeName(name: String) {
        _authFlow.update { it.copy(volumeName = name, isNameUnique = isNameUniqueLocally(name), authError = null) }
    }

    fun updateAccountLabel(label: String) {
        _authFlow.update { it.copy(accountLabel = label) }
    }

    fun confirmAndMountVolume() {
        val state = _authFlow.value
        val provider = state.provider ?: return
        val name = state.volumeName.trim()
        if (name.isEmpty()) {
            _authFlow.update { it.copy(authError = "Enter a unique name.") }
            return
        }
        if (!isNameUniqueLocally(name)) {
            _authFlow.update { it.copy(isNameUnique = false, authError = "\"$name\" is already in use.") }
            return
        }
        _authFlow.update { it.copy(isMounting = true, authError = null) }
        viewModelScope.launch {
            val allConfig = buildMap {
                putAll(state.fieldValues)
                if (state.oauthTokenJson.isNotBlank()) put("token", state.oauthTokenJson.trim())
            }
            val result = repository.mountNewRemote(
                provider = provider,
                volumeName = name,
                accountLabel = state.accountLabel.trim().ifBlank { provider.displayName },
                configFields = allConfig
            )
            result.fold(
                onSuccess = { mounted ->
                    _authFlow.update { it.copy(isMounting = false, mountedSuccessVolume = mounted) }
                    _statusMessage.value = "Mounted \"${mounted.volumeName}\""
                },
                onFailure = { err ->
                    _authFlow.update { it.copy(isMounting = false, authError = err.message ?: "Mount failed") }
                }
            )
        }
    }

    fun openVolumeManage(volume: MountedRemote) {
        openVolumeManageById(volume.id)
    }

    fun openVolumeManageById(remoteId: String) {
        _managingVolumeId.value = remoteId
    }

    fun closeVolumeManage() {
        _managingVolumeId.value = null
    }

    fun toggleMount(volume: MountedRemote) {
        viewModelScope.launch {
            repository.toggleMountState(volume.id, !volume.isMounted)
        }
    }

    fun renameVolume(volumeId: String, newName: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val result = repository.renameVolume(volumeId, newName)
            result.fold(
                onSuccess = { onResult(null) },
                onFailure = { onResult(it.message ?: "Rename failed") }
            )
        }
    }

    fun syncVolumeNow(volume: MountedRemote) {
        RoverSyncService.startSync(getApplication(), volume.id, volume.volumeName)
        _statusMessage.value = "Syncing \"${volume.volumeName}\"…"
    }

    fun unmountAndDelete(volume: MountedRemote) {
        viewModelScope.launch {
            repository.unmountAndDeleteRemote(volume.id)
            preferences.clearHiddenItemsForStorage("remote:${volume.id}")
            _managingVolumeId.value = null
            if ((_location.value as? BrowserLocation.Directory)?.storage?.remoteId == volume.id) {
                openHome()
            }
            _statusMessage.value = "Removed \"${volume.volumeName}\""
        }
    }

    fun addSecondAccountForVolume(volume: MountedRemote) {
        val provider = RcloneProviderCatalog.findById(volume.providerId) ?: return
        openProviderAuth(provider)
    }

    private fun isNameUniqueLocally(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        return uiState.value.mountedRemotes.none { it.volumeName.trim().equals(trimmed, ignoreCase = true) }
    }

    private fun suggestUniqueName(base: String, existing: List<MountedRemote>): String {
        if (existing.none { it.volumeName.equals(base, ignoreCase = true) }) return base
        var idx = 2
        while (existing.any { it.volumeName.equals("$base $idx", ignoreCase = true) }) {
            idx++
        }
        return "$base $idx"
    }

    override fun onCleared() {
        oauthJob?.cancel()
        repository.rcloneEngine.cancelActiveAuth()
        super.onCleared()
    }
}
