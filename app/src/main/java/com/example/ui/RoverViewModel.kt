package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.RoverApplication
import com.example.data.RemoteRepository
import com.example.data.RoverPreferences
import com.example.model.MountedRemote
import com.example.model.ProviderCategory
import com.example.model.RcloneProvider
import com.example.model.RcloneProviderCatalog
import com.example.rclone.RcloneRuntimeInfo
import com.example.saf.SafArchiveTools
import com.example.saf.SystemFileManagerLauncher
import com.example.sync.RoverSyncService
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthFlowState(
    val provider: RcloneProvider? = null,
    val step: Int = 1, // 1 = Authenticate, 2 = Name Volume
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

data class RoverUiState(
    val searchQuery: String = "",
    val selectedCategory: ProviderCategory? = null,
    val providers: List<RcloneProvider> = RcloneProviderCatalog.allProviders,
    val mountedRemotes: List<MountedRemote> = emptyList(),
    val runtimeInfo: RcloneRuntimeInfo? = null,
    val authFlow: AuthFlowState = AuthFlowState(),
    val managingVolume: MountedRemote? = null,
    val statusMessage: String? = null,
    val autoOpenFilesOnLaunch: Boolean? = null,
    val isArchiveBusy: Boolean = false
)

class RoverViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: RemoteRepository = (application as RoverApplication).repository
    private val preferences = RoverPreferences(application)

    private val _searchQuery = MutableStateFlow("")
    private val _selectedCategory = MutableStateFlow<ProviderCategory?>(null)
    private val _allProviders = MutableStateFlow(RcloneProviderCatalog.allProviders)
    private val _runtimeInfo = MutableStateFlow(repository.getRuntimeInfo())
    private val _authFlow = MutableStateFlow(AuthFlowState())
    private val _managingVolumeId = MutableStateFlow<String?>(null)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _isArchiveBusy = MutableStateFlow(false)

    private var oauthJob: Job? = null

    val uiState: StateFlow<RoverUiState> = combine(
        _searchQuery,
        _selectedCategory,
        _allProviders,
        repository.observeMountedRemotes(),
        _runtimeInfo,
        _authFlow,
        _managingVolumeId,
        _statusMessage,
        preferences.autoOpenFilesOnLaunch,
        _isArchiveBusy
    ) { values ->
        val query = values[0] as String
        val category = values[1] as ProviderCategory?
        @Suppress("UNCHECKED_CAST")
        val all = values[2] as List<RcloneProvider>
        @Suppress("UNCHECKED_CAST")
        val remotes = values[3] as List<MountedRemote>
        val runtime = values[4] as RcloneRuntimeInfo
        val auth = values[5] as AuthFlowState
        val managingId = values[6] as String?
        val msg = values[7] as String?
        val autoOpen = values[8] as Boolean
        val archiveBusy = values[9] as Boolean

        val filtered = all.filter { provider ->
            val matchesCat = category == null || provider.category == category
            val matchesQuery = query.isBlank() ||
                provider.displayName.contains(query, ignoreCase = true) ||
                provider.id.contains(query, ignoreCase = true) ||
                provider.subtitle.contains(query, ignoreCase = true)
            matchesCat && matchesQuery
        }

        RoverUiState(
            searchQuery = query,
            selectedCategory = category,
            providers = filtered,
            mountedRemotes = remotes,
            runtimeInfo = runtime,
            authFlow = auth,
            managingVolume = remotes.firstOrNull { it.id == managingId },
            statusMessage = msg,
            autoOpenFilesOnLaunch = autoOpen,
            isArchiveBusy = archiveBusy
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RoverUiState(runtimeInfo = repository.getRuntimeInfo())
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

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun onCategorySelected(category: ProviderCategory?) {
        _selectedCategory.value = category
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun setAutoOpenFilesOnLaunch(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAutoOpenFilesOnLaunch(enabled)
        }
    }

    fun compressToZip(sources: List<Uri>, destinationZipUri: Uri) {
        if (_isArchiveBusy.value) return
        viewModelScope.launch {
            _isArchiveBusy.value = true
            val res = SafArchiveTools.createZipFromUris(getApplication(), sources, destinationZipUri)
            _isArchiveBusy.value = false
            _statusMessage.value = res.fold(
                onSuccess = { count -> "Compressed $count file(s) into ZIP archive" },
                onFailure = { err -> err.message ?: "Could not create ZIP archive" }
            )
        }
    }

    fun extractZipToTree(sourceZipUri: Uri, targetTreeUri: Uri) {
        if (_isArchiveBusy.value) return
        viewModelScope.launch {
            _isArchiveBusy.value = true
            val res = SafArchiveTools.extractZipToTree(getApplication(), sourceZipUri, targetTreeUri)
            _isArchiveBusy.value = false
            _statusMessage.value = res.fold(
                onSuccess = { count -> "Extracted $count file(s) to selected folder" },
                onFailure = { err -> err.message ?: "Could not extract ZIP archive" }
            )
        }
    }

    fun openProviderAuth(provider: RcloneProvider) {
        val defaults = provider.fields
            .filter { it.defaultValue.isNotBlank() }
            .associate { it.key to it.defaultValue }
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
            state.copy(
                fieldValues = state.fieldValues + (key to value),
                authError = null
            )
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
                        it.copy(
                            oauthTokenJson = tokenJson,
                            isAuthorizingBrowser = false,
                            step = 2,
                            authError = null
                        )
                    }
                },
                onFailure = { err ->
                    _authFlow.update {
                        it.copy(
                            isAuthorizingBrowser = false,
                            authError = err.message ?: "OAuth failed"
                        )
                    }
                }
            )
        }
    }

    fun proceedToNamingStep() {
        val state = _authFlow.value
        val provider = state.provider ?: return

        val missing = provider.fields.firstOrNull { field ->
            field.isRequired && state.fieldValues[field.key].isNullOrBlank()
        }
        if (missing != null) {
            _authFlow.update { it.copy(authError = "Please enter ${missing.label}") }
            return
        }

        if (provider.authType == com.example.model.ProviderAuthType.OAUTH2 &&
            state.oauthTokenJson.isBlank()
        ) {
            _authFlow.update {
                it.copy(authError = "Authenticate via browser or paste an rclone OAuth token JSON to continue.")
            }
            return
        }

        val suggested = suggestUniqueName(provider.displayName, uiState.value.mountedRemotes)
        _authFlow.update {
            it.copy(
                step = 2,
                volumeName = if (it.volumeName.isBlank()) suggested else it.volumeName,
                isNameUnique = isNameUniqueLocally(if (it.volumeName.isBlank()) suggested else it.volumeName),
                authError = null
            )
        }
    }

    fun backToAuthStep() {
        _authFlow.update { it.copy(step = 1, authError = null) }
    }

    fun updateVolumeName(name: String) {
        val unique = isNameUniqueLocally(name)
        _authFlow.update {
            it.copy(volumeName = name, isNameUnique = unique, authError = null)
        }
    }

    fun updateAccountLabel(label: String) {
        _authFlow.update { it.copy(accountLabel = label) }
    }

    fun confirmAndMountVolume() {
        val state = _authFlow.value
        val provider = state.provider ?: return
        val name = state.volumeName.trim()
        if (name.isEmpty()) {
            _authFlow.update { it.copy(authError = "Enter a unique name for this mounted volume.") }
            return
        }
        if (!isNameUniqueLocally(name)) {
            _authFlow.update {
                it.copy(
                    isNameUnique = false,
                    authError = "\"$name\" is already in use. Choose a unique name."
                )
            }
            return
        }

        _authFlow.update { it.copy(isMounting = true, authError = null) }
        viewModelScope.launch {
            val allConfig = buildMap {
                putAll(state.fieldValues)
                if (state.oauthTokenJson.isNotBlank()) {
                    put("token", state.oauthTokenJson.trim())
                }
            }
            val result = repository.mountNewRemote(
                provider = provider,
                volumeName = name,
                accountLabel = state.accountLabel.trim().ifBlank { provider.displayName },
                configFields = allConfig
            )
            result.fold(
                onSuccess = { mounted ->
                    _authFlow.update {
                        it.copy(
                            isMounting = false,
                            mountedSuccessVolume = mounted
                        )
                    }
                    _statusMessage.value = "Mounted \"${mounted.volumeName}\" to native file picker"
                },
                onFailure = { err ->
                    _authFlow.update {
                        it.copy(
                            isMounting = false,
                            authError = err.message ?: "Failed to mount volume"
                        )
                    }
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
            _statusMessage.value = if (!volume.isMounted) {
                "\"${volume.volumeName}\" visible in native file picker"
            } else {
                "\"${volume.volumeName}\" unmounted from picker"
            }
        }
    }

    fun renameVolume(volumeId: String, newName: String, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val result = repository.renameVolume(volumeId, newName)
            result.fold(
                onSuccess = {
                    _statusMessage.value = "Renamed volume to \"${newName.trim()}\""
                    onResult(null)
                },
                onFailure = { err ->
                    onResult(err.message ?: "Rename failed")
                }
            )
        }
    }

    fun syncVolumeNow(volume: MountedRemote) {
        val ctx = getApplication<Application>()
        RoverSyncService.startSync(ctx, volume.id, volume.volumeName)
        _statusMessage.value = "Syncing \"${volume.volumeName}\"…"
    }

    fun unmountAndDelete(volume: MountedRemote) {
        viewModelScope.launch {
            repository.unmountAndDeleteRemote(volume.id)
            _managingVolumeId.value = null
            _statusMessage.value = "Removed \"${volume.volumeName}\""
        }
    }

    fun addSecondAccountForVolume(volume: MountedRemote) {
        val provider = RcloneProviderCatalog.findById(volume.providerId) ?: return
        openProviderAuth(provider)
    }

    fun createOpenPickerIntent(): Intent = SystemFileManagerLauncher.createOpenPickerIntent()

    private fun isNameUniqueLocally(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        return uiState.value.mountedRemotes.none {
            it.volumeName.trim().equals(trimmed, ignoreCase = true)
        }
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
