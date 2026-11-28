package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.roverDataStore by preferencesDataStore(name = "rover_preferences")

class RoverPreferences(private val context: Context) {

    private val keyAutoOpenFiles = booleanPreferencesKey("auto_open_files_on_launch")

    val autoOpenFilesOnLaunch: Flow<Boolean> = context.roverDataStore.data.map { prefs ->
        prefs[keyAutoOpenFiles] ?: true
    }

    suspend fun setAutoOpenFilesOnLaunch(enabled: Boolean) {
        context.roverDataStore.edit { prefs ->
            prefs[keyAutoOpenFiles] = enabled
        }
    }
}
