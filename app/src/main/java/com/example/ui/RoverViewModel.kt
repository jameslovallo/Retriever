package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.RoverApplication
import com.example.data.RemoteRepository
import com.example.data.RoverPreferences
import com.example.files.FileBrowserRepository
import com.example.files.ThumbnailManager
import com.example.model.BrowserEntry
import com.example.model.BrowserLocation
import com.example.model.FileSortField
import com.example.model.FileViewMode
import com.example.model.MountedRemote
import com.example.model.ProviderAuthType
import com.example.model.ProviderCategory
import com.example.model.RcloneProvider
import com.example.model.RcloneProviderCatalog
import com.example.model.RenameToken
import com.example.model.ShortcutType
import com.example.model.SortConfig
import com.example.model.StorageKind
import com.example.model.StorageVolumeInfo
import com.example.rclone.RcloneRuntimeInfo
import com.example.sync.RoverSyncService
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthFlowState(
    val provider: RcloneProvider? = null,
    val step: Int = 1,
    val fieldValues: Map<String, String> = emptyMap(),
    val oauthTokenJson: String = "",
    val isAuthorizingBrowser: Boolean = false,
    val authError: String? = null,
    val volumeName: String = "",
    val accountLabel: String = "",
    val isNameUnique: Boolean = true,
    val isMounting: Boolean = false,
    val mountedSuccessVolume: MountedRemote? = null
)

data class FileBrowserState(
    val location: BrowserLocation = BrowserLocation.Home,
    val shortcuts: List<ShortcutType> = ShortcutType.DEFAULT_SHORTCUTS,
    val storages: List<StorageVolumeInfo> = emptyList(),
    val entries: List<BrowserEntry> = emptyList(),
    val isLoading: Boolean = false,
    val viewMode: FileViewMode = FileViewMode.LIST,
    val sortConfig: SortConfig = SortConfig(),
    val selectedIds: Set<String> = emptySet(),
    val isBusy: Boolean = false
) {
    val selectedEntries: List<BrowserEntry>
        get() = entries.filter { it.id in selectedIds }

    val title: String
        get() = when (val loc = location) {
            is BrowserLocation.Home -> "Files"
            is BrowserLocation.Category -> loc.shortcut.label
            is BrowserLocation.Directory -> {
                if (loc.relativePath.isBlank()) loc.storage.name
                else loc.relativePath.trimEnd('/').substringAfterLast('/')
            }
        }
}

data class RoverUiState(
    val searchQuery: String = "",
    val selectedCategory: ProviderCategory? = null,
    val providers: List<RcloneProvider> = RcloneProviderCatalog.allProviders,
    val mountedRemotes: List<MountedRemote> = emptyList(),
    val runtimeInfo: RcloneRuntimeInfo? = null,
    val authFlow: AuthFlowState = AuthFlowState(),
    val managingVolume: MountedRemote? = null,
    val statusMessage: String? = null,
    val browser: FileBrowserState = FileBrowserState()
)

class RoverViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as RoverApplication
    private val repository: RemoteRepository = app.repository
    val fileBrowserRepository: FileBrowserRepository = app.fileBrowserRepository
    val thumbnailManager: ThumbnailManager = app.thumbnailManager
    private val preferences = RoverPreferences(application)

    private val _searchQuery = MutableStateFlow("")
    private val _selectedCategory = MutableStateFlow<ProviderCategory?>(null)
    private val _allProviders = MutableStateFlow(RcloneProviderCatalog.allProviders)
    private val _runtimeInfo = MutableStateFlow(repository.getRuntimeInfo())
    private val _authFlow = MutableStateFlow(AuthFlowState())
    private val _managingVolumeId = MutableStateFlow<String?>(null)
    private val _statusMessage = MutableStateFlow<String?>(null)

    private val _location = MutableStateFlow<BrowserLocation>(BrowserLocation.Home)
    private val _entries = MutableStateFlow<List<BrowserEntry>>(emptyList())
    private val _isLoadingEntries = MutableStateFlow(false)
    private val _selectedIds = MutableStateFlow<Set<String>>(emptySet())
    private val _isFileBusy = MutableStateFlow(false)

    private var oauthJob: Job? = null
    private var loadJob: Job? = null

    private val browserCoreFlow = combine(
        _location,
        preferences.homeShortcuts,
        repository.observeMountedRemotes(),
        _entries,
        _isLoadingEntries
    ) { loc, shortcuts, remotes, entries, loading ->
        Triple(loc, shortcuts, fileBrowserRepository.listStorages(remotes)) to (entries to loading)
    }

    private val browserUiFlow = combine(
        browserCoreFlow,
        preferences.viewMode,
        preferences.sortConfig,
        _selectedIds,
        _isFileBusy
    ) { core, viewMode, sortCfg, selected, busy ->
        val (loc, shortcuts, storages) = core.first
        val (entries, loading) = core.second
        FileBrowserState(
            location = loc,
            shortcuts = shortcuts,
            storages = storages,
            entries = entries,
            isLoading = loading,
            viewMode = viewMode,
            sortConfig = sortCfg,
            selectedIds = selected,
            isBusy = busy
        )
    }

    private val remotesUiFlow = combine(
        _searchQuery,
        _selectedCategory,
        _allProviders,
        repository.observeMountedRemotes(),
        _runtimeInfo
    ) { query, category, all, remotes, runtime ->
        val filtered = all.filter { provider ->
            val matchesCat = category == null || provider.category == category
            val matchesQuery = query.isBlank() ||
                provider.displayName.contains(query, ignoreCase = true) ||
                provider.id.contains(query, ignoreCase = true) ||
                provider.subtitle.contains(query, ignoreCase = true)
            matchesCat && matchesQuery
        }
        Triple(query, category, filtered) to (remotes to runtime)
    }

    val uiState: StateFlow<RoverUiState> = combine(
        remotesUiFlow,
        _authFlow,
        _managingVolumeId,
        _statusMessage,
        browserUiFlow
    ) { remCore, auth, managingId, msg, browser ->
        val (query, category, filteredProviders) = remCore.first
        val (remotes, runtime) = remCore.second
        RoverUiState(
            searchQuery = query,
            selectedCategory = category,
            providers = filteredProviders,
            mountedRemotes = remotes,
            runtimeInfo = runtime,
            authFlow = auth,
            managingVolume = remotes.firstOrNull { it.id == managingId },
            statusMessage = msg,
            browser = browser
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RoverUiState(
            runtimeInfo = repository.getRuntimeInfo(),
            browser = FileBrowserState(
                storages = fileBrowserRepository.listStorages(emptyList())
            )
        )
    )

    init {
        refreshDynamicProviders()
    }

    private fun refreshDynamicProviders() {
        viewModelScope.launch {
            val discovered = repository.discoverDynamicProviders()
            if (discovered.isNotEmpty()) {
                _allProviders.value = RcloneProviderCatalog.mergeDynamicProviders(discovered)
            }
            _runtimeInfo.value = repository.getRuntimeInfo()
        }
    }

    // --- File Browser Navigation & Listing ---

    fun openHome() {
        _selectedIds.value = emptySet()
        _location.value = BrowserLocation.Home
        _entries.value = emptyList()
    }

    fun openCategory(shortcut: ShortcutType) {
        _selectedIds.value = emptySet()
        val loc = BrowserLocation.Category(shortcut)
        _location.value = loc
        reloadEntries(loc)
    }

    fun openStorage(storage: StorageVolumeInfo, relativePath: String = "") {
        _selectedIds.value = emptySet()
        val loc = BrowserLocation.Directory(storage, relativePath.trim('/'))
        _location.value = loc
        reloadEntries(loc)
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

    fun openEntry(entry: BrowserEntry, onOpenFile: (BrowserEntry) -> Unit) {
        if (_selectedIds.value.isNotEmpty()) {
            toggleSelection(entry.id)
            return
        }
        if (entry.isDirectory) {
            val storage = uiState.value.browser.storages.firstOrNull { it.id == entry.storageId } ?: return
            val rel = if (storage.kind == StorageKind.REMOTE) {
                entry.path
            } else {
                val rootPrefix = storage.rootPath.trimEnd('/')
                entry.path.removePrefix(rootPrefix).trim('/')
            }
            openStorage(storage, rel)
        } else {
            onOpenFile(entry)
        }
    }

    fun navigateUp(): Boolean {
        if (_selectedIds.value.isNotEmpty()) {
            _selectedIds.value = emptySet()
            return true
        }
        return when (val loc = _location.value) {
            is BrowserLocation.Home -> false
            is BrowserLocation.Category -> {
                openHome()
                true
            }
            is BrowserLocation.Directory -> {
                val clean = loc.relativePath.trim('/')
                if (clean.isEmpty()) {
                    openHome()
                } else {
                    val parentRel = clean.substringBeforeLast('/', "")
                    openStorage(loc.storage, parentRel)
                }
                true
            }
        }
    }

    fun refreshCurrentLocation() {
        val loc = _location.value
        if (loc !is BrowserLocation.Home) {
            reloadEntries(loc)
        }
    }

    private fun reloadEntries(location: BrowserLocation, sortOverride: SortConfig? = null) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _isLoadingEntries.value = true
            val sort = sortOverride ?: uiState.value.browser.sortConfig
            val items = fileBrowserRepository.loadEntries(location, sort)
            _entries.value = items
            _isLoadingEntries.value = false
        }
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
            val foldersFirst = loc is BrowserLocation.Directory
            _entries.value = fileBrowserRepository.sortEntries(_entries.value, next, foldersFirst)
        }
    }

    fun updateShortcuts(shortcuts: List<ShortcutType>) {
        viewModelScope.launch { preferences.setHomeShortcuts(shortcuts) }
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
        _selectedIds.value = _entries.value.map { it.id }.toSet()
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
                    refreshCurrentLocation()
                },
                onFailure = { _statusMessage.value = it.message ?: "Delete failed" }
            )
        }
    }

    fun compressSelected(entries: List<BrowserEntry>, archiveName: String) {
        val dirLoc = _location.value as? BrowserLocation.Directory
        viewModelScope.launch {
            _isFileBusy.value = true
            val res = fileBrowserRepository.compressEntries(entries, archiveName, dirLoc)
            _isFileBusy.value = false
            res.fold(
                onSuccess = { count ->
                    _selectedIds.value = emptySet()
                    _statusMessage.value = "Archived $count file(s)"
                    refreshCurrentLocation()
                },
                onFailure = { _statusMessage.value = it.message ?: "Archive failed" }
            )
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

    fun transferSelected(entries: List<BrowserEntry>, destination: BrowserLocation.Directory, isMove: Boolean) {
        viewModelScope.launch {
            _isFileBusy.value = true
            val res = fileBrowserRepository.transferEntries(entries, destination, isMove)
            _isFileBusy.value = false
            res.fold(
                onSuccess = { count ->
                    _selectedIds.value = emptySet()
                    _statusMessage.value = if (isMove) "Moved $count item(s)" else "Copied $count item(s)"
                    refreshCurrentLocation()
                },
                onFailure = { _statusMessage.value = it.message ?: "Transfer failed" }
            )
        }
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

    fun openSingleFile(entry: BrowserEntry, onIntentReady: (Intent) -> Unit) {
        viewModelScope.launch {
            _isFileBusy.value = true
            val res = fileBrowserRepository.prepareShareUris(listOf(entry))
            _isFileBusy.value = false
            res.fold(
                onSuccess = { uris ->
                    val uri = uris.firstOrNull() ?: return@fold
                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, entry.mimeType.ifBlank { "*/*" })
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    onIntentReady(Intent.createChooser(viewIntent, null))
                },
                onFailure = { _statusMessage.value = it.message ?: "Unable to open file" }
            )
        }
    }

    suspend fun loadFolderPickerChildren(loc: BrowserLocation.Directory): List<BrowserEntry> {
        return fileBrowserRepository.loadEntries(loc, SortConfig(FileSortField.NAME, true))
            .filter { it.isDirectory }
    }

    // --- Remotes Management ---

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onCategorySelected(category: ProviderCategory?) {
        _selectedCategory.value = category
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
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
        _authFlow.update { it.copy(oauthTokenJson = token, authError = null) }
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
                    _authFlow.update {
                        it.copy(oauthTokenJson = tokenJson, isAuthorizingBrowser = false, step = 2, authError = null)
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
        if (provider.authType == ProviderAuthType.OAUTH2 && state.oauthTokenJson.isBlank()) {
            _authFlow.update {
                it.copy(authError = "Authenticate via browser or paste an rclone OAuth token JSON.")
            }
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
        _managingVolumeId.value = volume.id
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
