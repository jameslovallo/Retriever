package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.FileSortField
import com.example.model.FileViewMode
import com.example.model.HomeFavorite
import com.example.model.HiddenItem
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
    private val keyFavoriteOrder = stringPreferencesKey("home_favorite_order_json")
    private val keyViewMode = stringPreferencesKey("browser_view_mode")
    private val keySortField = stringPreferencesKey("browser_sort_field")
    private val keySortAscending = booleanPreferencesKey("browser_sort_ascending")
    private val keyShowHidden = booleanPreferencesKey("browser_show_hidden")
    private val keyHiddenItems = stringPreferencesKey("hidden_items_json")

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

    val favoriteOrder: Flow<List<String>> = context.roverDataStore.data.map { prefs ->
        decodeFavoriteOrder(prefs[keyFavoriteOrder].orEmpty())
    }

    val hiddenItems: Flow<Set<HiddenItem>> = context.roverDataStore.data.map { prefs ->
        decodeHiddenItems(prefs[keyHiddenItems].orEmpty())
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
            val currentShortcuts = decodeShortcuts(prefs[keyShortcuts])
            val favorites = decodePinnedFavorites(prefs[keyPinnedFavorites].orEmpty())
            val currentOrder = completeFavoriteOrder(
                decodeFavoriteOrder(prefs[keyFavoriteOrder].orEmpty()),
                currentShortcuts,
                favorites
            )
            val validKeys = (clean.map { HomeFavorite.Preset(it).orderKey } +
                favorites.map { HomeFavorite.Pinned(it).orderKey }).toSet()
            prefs[keyShortcuts] = clean.joinToString(",") { it.id }
            prefs[keyFavoriteOrder] = encodeFavoriteOrder(
                currentOrder.filter { it in validKeys } +
                    clean.map { HomeFavorite.Preset(it).orderKey }.filterNot { it in currentOrder }
            )
        }
    }

    suspend fun setPinnedFavorites(favorites: List<PinnedFavorite>) {
        val clean = favorites.distinctBy { it.id }
        context.roverDataStore.edit { prefs ->
            val shortcuts = decodeShortcuts(prefs[keyShortcuts])
            val currentFavorites = decodePinnedFavorites(prefs[keyPinnedFavorites].orEmpty())
            val currentOrder = completeFavoriteOrder(
                decodeFavoriteOrder(prefs[keyFavoriteOrder].orEmpty()),
                shortcuts,
                currentFavorites
            )
            val validKeys = (shortcuts.map { HomeFavorite.Preset(it).orderKey } +
                clean.map { HomeFavorite.Pinned(it).orderKey }).toSet()
            prefs[keyPinnedFavorites] = encodePinnedFavorites(clean)
            prefs[keyFavoriteOrder] = encodeFavoriteOrder(
                currentOrder.filter { it in validKeys } +
                    clean.map { HomeFavorite.Pinned(it).orderKey }.filterNot { it in currentOrder }
            )
        }
    }

    suspend fun removePinnedFavorite(id: String) {
        context.roverDataStore.edit { prefs ->
            val shortcuts = decodeShortcuts(prefs[keyShortcuts])
            val favorites = decodePinnedFavorites(prefs[keyPinnedFavorites].orEmpty())
            val currentOrder = completeFavoriteOrder(
                decodeFavoriteOrder(prefs[keyFavoriteOrder].orEmpty()),
                shortcuts,
                favorites
            )
            val favoriteKey = favorites.firstOrNull { it.id == id }
                ?.let { HomeFavorite.Pinned(it).orderKey }
            prefs[keyPinnedFavorites] = encodePinnedFavorites(favorites.filterNot { it.id == id })
            prefs[keyFavoriteOrder] = encodeFavoriteOrder(
                if (favoriteKey == null) currentOrder else currentOrder.filterNot { it == favoriteKey }
            )
        }
    }

    suspend fun setFavoriteOrder(order: List<String>) {
        context.roverDataStore.edit { prefs ->
            val shortcuts = decodeShortcuts(prefs[keyShortcuts])
            val favorites = decodePinnedFavorites(prefs[keyPinnedFavorites].orEmpty())
            val validKeys = (shortcuts.map { HomeFavorite.Preset(it).orderKey } +
                favorites.map { HomeFavorite.Pinned(it).orderKey }).toSet()
            val existingOrder = completeFavoriteOrder(
                decodeFavoriteOrder(prefs[keyFavoriteOrder].orEmpty()),
                shortcuts,
                favorites
            )
            val requested = order.distinct().filter { it in validKeys }
            prefs[keyFavoriteOrder] = encodeFavoriteOrder(
                requested + existingOrder.filterNot { it in requested }
            )
        }
    }

    suspend fun setHiddenItem(item: HiddenItem, hidden: Boolean) {
        setHiddenItems(listOf(item), hidden)
    }

    suspend fun setHiddenItems(items: List<HiddenItem>, hidden: Boolean) {
        if (items.isEmpty()) return
        context.roverDataStore.edit { prefs ->
            val current = decodeHiddenItems(prefs[keyHiddenItems].orEmpty())
            val updated = current.filterNot { existing ->
                items.any { target -> existing.identifies(target.storageId, target.storageKind, target.path) }
            }.toMutableSet()
            if (hidden) updated.addAll(items)
            prefs[keyHiddenItems] = encodeHiddenItems(updated)
        }
    }

    suspend fun clearHiddenItemsForStorage(storageId: String) {
        context.roverDataStore.edit { prefs ->
            val current = decodeHiddenItems(prefs[keyHiddenItems].orEmpty())
            prefs[keyHiddenItems] = encodeHiddenItems(
                current.filterNot { it.storageId == storageId }.toSet()
            )
        }
    }

    suspend fun togglePinnedFavorite(favorite: PinnedFavorite): Boolean {
        var added = false
        context.roverDataStore.edit { prefs ->
            val current = decodePinnedFavorites(prefs[keyPinnedFavorites].orEmpty())
            val shortcuts = decodeShortcuts(prefs[keyShortcuts])
            val currentOrder = completeFavoriteOrder(
                decodeFavoriteOrder(prefs[keyFavoriteOrder].orEmpty()),
                shortcuts,
                current
            )
            val favoriteKey = HomeFavorite.Pinned(favorite).orderKey
            val updated = if (current.any { it.id == favorite.id }) {
                added = false
                current.filterNot { it.id == favorite.id }
            } else {
                added = true
                current + favorite
            }
            prefs[keyPinnedFavorites] = encodePinnedFavorites(updated)
            prefs[keyFavoriteOrder] = encodeFavoriteOrder(
                if (added) currentOrder + favoriteKey else currentOrder.filterNot { it == favoriteKey }
            )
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
                put("remoteId", fav.remoteId ?: "")
                put("treeUri", fav.treeUri ?: "")
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeShortcuts(raw: String?): List<ShortcutType> = when {
        raw == null -> ShortcutType.DEFAULT_SHORTCUTS
        raw.isBlank() -> emptyList()
        else -> raw.split(',').mapNotNull { ShortcutType.fromId(it.trim()) }.distinct()
    }

    private fun completeFavoriteOrder(
        storedOrder: List<String>,
        shortcuts: List<ShortcutType>,
        favorites: List<PinnedFavorite>
    ): List<String> {
        val defaultOrder = (shortcuts.map { HomeFavorite.Preset(it).orderKey } +
            favorites.map { HomeFavorite.Pinned(it).orderKey })
        val validKeys = defaultOrder.toSet()
        val retained = storedOrder.distinct().filter { it in validKeys }
        return retained + defaultOrder.filterNot { it in retained }
    }

    private fun encodeFavoriteOrder(order: List<String>): String = JSONArray(order.distinct()).toString()

    private fun decodeFavoriteOrder(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    array.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }.distinct()
        }.getOrDefault(emptyList())
    }

    private fun decodePinnedFavorites(raw: String): List<PinnedFavorite> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.has("isDirectory") && !obj.optBoolean("isDirectory", true)) continue
                    val kindName = obj.optString("storageKind", StorageKind.INTERNAL.name)
                    val kind = runCatching { StorageKind.valueOf(kindName) }.getOrDefault(StorageKind.INTERNAL)
                    add(
                        PinnedFavorite(
                            id = obj.optString("id"),
                            label = obj.optString("label"),
                            storageId = obj.optString("storageId"),
                            storageKind = kind,
                            relativePath = obj.optString("relativePath"),
                            remoteId = obj.optString("remoteId").takeIf { it.isNotBlank() },
                            treeUri = obj.optString("treeUri").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeHiddenItems(items: Set<HiddenItem>): String {
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject().apply {
                    put("storageId", item.storageId)
                    put("storageKind", item.storageKind.name)
                    put("path", item.path)
                    put("isDirectory", item.isDirectory)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeHiddenItems(raw: String): Set<HiddenItem> {
        if (raw.isBlank()) return emptySet()
        return runCatching {
            val arr = JSONArray(raw)
            buildSet {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val storageId = obj.optString("storageId")
                    val path = obj.optString("path")
                    val storageKind = runCatching {
                        StorageKind.valueOf(obj.optString("storageKind"))
                    }.getOrNull() ?: continue
                    if (storageId.isBlank() || path.isBlank()) continue
                    add(
                        HiddenItem(
                            storageId = storageId,
                            storageKind = storageKind,
                            path = path,
                            isDirectory = obj.optBoolean("isDirectory", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptySet())
    }
}
