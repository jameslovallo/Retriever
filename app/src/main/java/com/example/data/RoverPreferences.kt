package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.FileSortField
import com.example.model.FileViewMode
import com.example.model.PinnedFavorite
import com.example.model.ShortcutType
import com.example.model.SortConfig
import com.example.model.StorageKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.roverDataStore by preferencesDataStore(name = "rover_preferences")

class RoverPreferences(private val context: Context) {

    private val keyShortcuts = stringPreferencesKey("home_shortcuts_csv")
    private val keyPinnedFavorites = stringPreferencesKey("pinned_favorites_json")
    private val keyViewMode = stringPreferencesKey("browser_view_mode")
    private val keySortField = stringPreferencesKey("browser_sort_field")
    private val keySortAscending = booleanPreferencesKey("browser_sort_ascending")
    private val keyShowHidden = booleanPreferencesKey("browser_show_hidden")

    val homeShortcuts: Flow<List<ShortcutType>> = context.roverDataStore.data.map { prefs ->
        val raw = prefs[keyShortcuts]
        if (raw == null) {
            ShortcutType.DEFAULT_SHORTCUTS
        } else if (raw.isBlank()) {
            emptyList()
        } else {
            raw.split(',')
                .mapNotNull { ShortcutType.fromId(it.trim()) }
                .distinct()
        }
    }

    val pinnedFavorites: Flow<List<PinnedFavorite>> = context.roverDataStore.data.map { prefs ->
        decodePinnedFavorites(prefs[keyPinnedFavorites].orEmpty())
    }

    val viewMode: Flow<FileViewMode> = context.roverDataStore.data.map { prefs ->
        runCatching { FileViewMode.valueOf(prefs[keyViewMode] ?: "") }
            .getOrDefault(FileViewMode.ICON)
    }

    val sortConfig: Flow<SortConfig> = context.roverDataStore.data.map { prefs ->
        val field = runCatching { FileSortField.valueOf(prefs[keySortField] ?: "") }
            .getOrDefault(FileSortField.NAME)
        val asc = prefs[keySortAscending] ?: true
        SortConfig(field = field, ascending = asc)
    }

    val showHidden: Flow<Boolean> = context.roverDataStore.data.map { prefs ->
        prefs[keyShowHidden] ?: false
    }

    suspend fun setHomeShortcuts(shortcuts: List<ShortcutType>) {
        val clean = shortcuts.distinct()
        context.roverDataStore.edit { prefs ->
            prefs[keyShortcuts] = clean.joinToString(",") { it.id }
        }
    }

    suspend fun setPinnedFavorites(favorites: List<PinnedFavorite>) {
        val clean = favorites.distinctBy { it.id }
        context.roverDataStore.edit { prefs ->
            prefs[keyPinnedFavorites] = encodePinnedFavorites(clean)
        }
    }

    suspend fun togglePinnedFavorite(favorite: PinnedFavorite): Boolean {
        var added = false
        context.roverDataStore.edit { prefs ->
            val current = decodePinnedFavorites(prefs[keyPinnedFavorites].orEmpty())
            val updated = if (current.any { it.id == favorite.id }) {
                added = false
                current.filterNot { it.id == favorite.id }
            } else {
                added = true
                current + favorite
            }
            prefs[keyPinnedFavorites] = encodePinnedFavorites(updated)
        }
        return added
    }

    suspend fun setViewMode(mode: FileViewMode) {
        context.roverDataStore.edit { prefs ->
            prefs[keyViewMode] = mode.name
        }
    }

    suspend fun setSortConfig(config: SortConfig) {
        context.roverDataStore.edit { prefs ->
            prefs[keySortField] = config.field.name
            prefs[keySortAscending] = config.ascending
        }
    }

    suspend fun setShowHidden(show: Boolean) {
        context.roverDataStore.edit { prefs ->
            prefs[keyShowHidden] = show
        }
    }

    private fun encodePinnedFavorites(list: List<PinnedFavorite>): String {
        val arr = JSONArray()
        for (fav in list) {
            val obj = JSONObject().apply {
                put("id", fav.id)
                put("label", fav.label)
                put("storageId", fav.storageId)
                put("storageKind", fav.storageKind.name)
                put("relativePath", fav.relativePath)
                put("isDirectory", fav.isDirectory)
                put("remoteId", fav.remoteId ?: "")
                put("treeUri", fav.treeUri ?: "")
                put("mimeType", fav.mimeType)
                put("extension", fav.extension)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodePinnedFavorites(raw: String): List<PinnedFavorite> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val kindName = obj.optString("storageKind", StorageKind.INTERNAL.name)
                    val kind = runCatching { StorageKind.valueOf(kindName) }.getOrDefault(StorageKind.INTERNAL)
                    add(
                        PinnedFavorite(
                            id = obj.optString("id"),
                            label = obj.optString("label"),
                            storageId = obj.optString("storageId"),
                            storageKind = kind,
                            relativePath = obj.optString("relativePath"),
                            isDirectory = obj.optBoolean("isDirectory", true),
                            remoteId = obj.optString("remoteId").takeIf { it.isNotBlank() },
                            treeUri = obj.optString("treeUri").takeIf { it.isNotBlank() },
                            mimeType = obj.optString("mimeType"),
                            extension = obj.optString("extension")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
