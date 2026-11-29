package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.FileSortField
import com.example.model.FileViewMode
import com.example.model.ShortcutType
import com.example.model.SortConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.roverDataStore by preferencesDataStore(name = "rover_preferences")

class RoverPreferences(private val context: Context) {

    private val keyShortcuts = stringPreferencesKey("home_shortcuts_csv")
    private val keyViewMode = stringPreferencesKey("browser_view_mode")
    private val keySortField = stringPreferencesKey("browser_sort_field")
    private val keySortAscending = booleanPreferencesKey("browser_sort_ascending")

    val homeShortcuts: Flow<List<ShortcutType>> = context.roverDataStore.data.map { prefs ->
        val raw = prefs[keyShortcuts]
        if (raw.isNullOrBlank()) {
            ShortcutType.DEFAULT_SHORTCUTS
        } else {
            raw.split(',')
                .mapNotNull { ShortcutType.fromId(it.trim()) }
                .distinct()
                .ifEmpty { ShortcutType.DEFAULT_SHORTCUTS }
        }
    }

    val viewMode: Flow<FileViewMode> = context.roverDataStore.data.map { prefs ->
        runCatching { FileViewMode.valueOf(prefs[keyViewMode] ?: "") }
            .getOrDefault(FileViewMode.LIST)
    }

    val sortConfig: Flow<SortConfig> = context.roverDataStore.data.map { prefs ->
        val field = runCatching { FileSortField.valueOf(prefs[keySortField] ?: "") }
            .getOrDefault(FileSortField.NAME)
        val asc = prefs[keySortAscending] ?: true
        SortConfig(field = field, ascending = asc)
    }

    suspend fun setHomeShortcuts(shortcuts: List<ShortcutType>) {
        val clean = shortcuts.distinct()
        context.roverDataStore.edit { prefs ->
            prefs[keyShortcuts] = clean.joinToString(",") { it.id }
        }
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
}
