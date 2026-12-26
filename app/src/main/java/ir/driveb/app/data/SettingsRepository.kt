package ir.driveb.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.IOException

data class AppSettings(
    val theme: String = "system", // system | light | dark
    val lockEnabled: Boolean = false,
    val pinHash: String = "",
    val biometricEnabled: Boolean = false,
    val autoLockMinutes: Int = 1,
    val showHidden: Boolean = false,
    val gridView: Boolean = false,
    val sortAscending: Boolean = true,
    /** 0 means unlimited, otherwise KB/s applied to every transfer. */
    val speedLimitKbps: Int = 0,
    /** Accent palette key: blue | teal | violet | green */
    val accent: String = "blue",
    /** Only run transfers while connected to an unmetered (Wi-Fi) network. */
    val wifiOnly: Boolean = false,
    /** Show a notification when a transfer finishes. */
    val notifyOnComplete: Boolean = true,
    /** Ask for confirmation before deleting files. */
    val confirmDelete: Boolean = true,
    /** Reopen the folder that was last opened on each server. */
    val rememberLastPath: Boolean = false,
    /** Keep the screen on while transfers are running. */
    val keepScreenOn: Boolean = false,
    /** Maximum number of transfers running at the same time (1..8). */
    val maxParallel: Int = 4,
    /** UI language: fa | en | system. */
    val language: String = "fa",
    /** Hide sensitive content in the recent-apps switcher (adds FLAG_SECURE). */
    val hideInRecents: Boolean = false,
    /** Optional 3x3 pattern lock (hashed); used when no PIN is set, or alongside the PIN. */
    val patternHash: String = ""
)

private val Context.dataStore by preferencesDataStore(name = "driveb_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val theme = stringPreferencesKey("theme")
        val lockEnabled = booleanPreferencesKey("lock_enabled")
        val pinHash = stringPreferencesKey("pin_hash")
        val biometric = booleanPreferencesKey("biometric_enabled")
        val autoLock = intPreferencesKey("auto_lock_minutes")
        val showHidden = booleanPreferencesKey("show_hidden")
        val gridView = booleanPreferencesKey("grid_view")
        val sortAsc = booleanPreferencesKey("sort_asc")
        val speedLimit = intPreferencesKey("speed_limit_kbps")
        val bookmarks = stringPreferencesKey("folder_bookmarks")
        val accent = stringPreferencesKey("accent_palette")
        val wifiOnly = booleanPreferencesKey("wifi_only")
        val notifyComplete = booleanPreferencesKey("notify_complete")
        val confirmDelete = booleanPreferencesKey("confirm_delete")
        val rememberLastPath = booleanPreferencesKey("remember_last_path")
        val keepScreenOn = booleanPreferencesKey("keep_screen_on")
        val maxParallel = intPreferencesKey("max_parallel")
        val lastPaths = stringPreferencesKey("last_paths")
        val language = stringPreferencesKey("language")
        val hideInRecents = booleanPreferencesKey("hide_in_recents")
        val patternHash = stringPreferencesKey("pattern_hash")
    }

    private val json = Json { ignoreUnknownKeys = true }

    val settings: Flow<AppSettings> = context.dataStore.data
        // A failed preferences read (corrupt file, storage error) must never crash the app;
        // fall back to defaults instead.
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { prefs ->
        AppSettings(
            theme = prefs[Keys.theme] ?: "system",
            lockEnabled = prefs[Keys.lockEnabled] ?: false,
            pinHash = prefs[Keys.pinHash] ?: "",
            biometricEnabled = prefs[Keys.biometric] ?: false,
            autoLockMinutes = prefs[Keys.autoLock] ?: 1,
            showHidden = prefs[Keys.showHidden] ?: false,
            gridView = prefs[Keys.gridView] ?: false,
            sortAscending = prefs[Keys.sortAsc] ?: true,
            speedLimitKbps = prefs[Keys.speedLimit] ?: 0,
            accent = prefs[Keys.accent] ?: "blue",
            wifiOnly = prefs[Keys.wifiOnly] ?: false,
            notifyOnComplete = prefs[Keys.notifyComplete] ?: true,
            confirmDelete = prefs[Keys.confirmDelete] ?: true,
            rememberLastPath = prefs[Keys.rememberLastPath] ?: false,
            keepScreenOn = prefs[Keys.keepScreenOn] ?: false,
            maxParallel = (prefs[Keys.maxParallel] ?: 4).coerceIn(1, 8),
            language = prefs[Keys.language] ?: "fa",
            hideInRecents = prefs[Keys.hideInRecents] ?: false,
            patternHash = prefs[Keys.patternHash] ?: ""
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        try {
            val currentValue = current()
            val next = transform(currentValue)
            context.dataStore.edit { prefs ->
                prefs[Keys.theme] = next.theme
                prefs[Keys.lockEnabled] = next.lockEnabled
                prefs[Keys.pinHash] = next.pinHash
                prefs[Keys.biometric] = next.biometricEnabled
                prefs[Keys.autoLock] = next.autoLockMinutes
                prefs[Keys.showHidden] = next.showHidden
                prefs[Keys.gridView] = next.gridView
                prefs[Keys.sortAsc] = next.sortAscending
                prefs[Keys.speedLimit] = next.speedLimitKbps
                prefs[Keys.accent] = next.accent
                prefs[Keys.wifiOnly] = next.wifiOnly
                prefs[Keys.notifyComplete] = next.notifyOnComplete
                prefs[Keys.confirmDelete] = next.confirmDelete
                prefs[Keys.rememberLastPath] = next.rememberLastPath
                prefs[Keys.keepScreenOn] = next.keepScreenOn
                prefs[Keys.maxParallel] = next.maxParallel.coerceIn(1, 8)
                prefs[Keys.language] = next.language
                prefs[Keys.hideInRecents] = next.hideInRecents
                prefs[Keys.patternHash] = next.patternHash
            }
        } catch (e: IOException) {
            // Storage write errors should keep the previous settings, not crash the UI.
        }
    }

    // ---- Last visited remote folder per server ----

    suspend fun lastPaths(): Map<Long, String> {
        val raw = try {
            context.dataStore.data.first()[Keys.lastPaths]
        } catch (e: IOException) {
            null
        } ?: return emptyMap()
        val decoded = runCatching {
            json.decodeFromString(MapSerializer(String.serializer(), String.serializer()), raw)
        }.getOrDefault(emptyMap())
        return decoded.mapNotNull { (key, value) ->
            val id = key.toLongOrNull() ?: return@mapNotNull null
            id to value
        }.toMap()
    }

    suspend fun saveLastPath(serverId: Long, path: String) {
        if (serverId <= 0L || path.isBlank()) return
        val current = lastPaths().toMutableMap()
        if (current[serverId] == path) return
        current[serverId] = path
        val encoded = json.encodeToString(
            MapSerializer(String.serializer(), String.serializer()),
            current.mapKeys { it.key.toString() }
        )
        try {
            context.dataStore.edit { prefs -> prefs[Keys.lastPaths] = encoded }
        } catch (e: IOException) {
            // Ignore write errors; the path is restored next time it is saved successfully.
        }
    }

    suspend fun clearLastPaths() {
        try {
            context.dataStore.edit { prefs -> prefs.remove(Keys.lastPaths) }
        } catch (e: IOException) {
            // Nothing else to do.
        }
    }

    // ---- Folder bookmarks stored per server: map of serverId -> list of remote paths ----

    private val bookmarkSerializer = MapSerializer(String.serializer(), ListSerializer(String.serializer()))

    suspend fun bookmarks(): Map<Long, List<String>> {
        val raw = try {
            context.dataStore.data.first()[Keys.bookmarks]
        } catch (e: IOException) {
            null
        } ?: return emptyMap()
        val decoded = runCatching { json.decodeFromString(bookmarkSerializer, raw) }.getOrDefault(emptyMap())
        return decoded.mapNotNull { (key, value) ->
            val id = key.toLongOrNull() ?: return@mapNotNull null
            id to value
        }.toMap()
    }

    suspend fun toggleBookmark(serverId: Long, path: String): Boolean {
        val current = bookmarks().toMutableMap()
        val list = (current[serverId] ?: emptyList()).toMutableList()
        val added = if (path in list) {
            list.remove(path)
            false
        } else {
            list.add(path)
            true
        }
        if (list.isEmpty()) current.remove(serverId) else current[serverId] = list
        val encoded = json.encodeToString(bookmarkSerializer, current.mapKeys { it.key.toString() })
        try {
            context.dataStore.edit { prefs -> prefs[Keys.bookmarks] = encoded }
        } catch (e: IOException) {
            // Keep the in-memory toggle result; persisted value is retried on next change.
        }
        return added
    }

    suspend fun removeBookmark(serverId: Long, path: String) {
        val current = bookmarks().toMutableMap()
        val list = (current[serverId] ?: return).filterNot { it == path }
        if (list.isEmpty()) current.remove(serverId) else current[serverId] = list
        val encoded = json.encodeToString(bookmarkSerializer, current.mapKeys { it.key.toString() })
        try {
            context.dataStore.edit { prefs -> prefs[Keys.bookmarks] = encoded }
        } catch (e: IOException) {
            // Ignore write errors.
        }
    }
}
