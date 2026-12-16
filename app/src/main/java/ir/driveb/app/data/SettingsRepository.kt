package ir.driveb.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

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
    val notifyOnComplete: Boolean = true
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
    }

    private val json = Json { ignoreUnknownKeys = true }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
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
            notifyOnComplete = prefs[Keys.notifyComplete] ?: true
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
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
        }
    }

    // ---- Folder bookmarks stored per server: map of serverId -> list of remote paths ----

    private val bookmarkSerializer = MapSerializer(String.serializer(), ListSerializer(String.serializer()))

    suspend fun bookmarks(): Map<Long, List<String>> {
        val raw = context.dataStore.data.first()[Keys.bookmarks] ?: return emptyMap()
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
        context.dataStore.edit { prefs -> prefs[Keys.bookmarks] = encoded }
        return added
    }

    suspend fun removeBookmark(serverId: Long, path: String) {
        val current = bookmarks().toMutableMap()
        val list = (current[serverId] ?: return).filterNot { it == path }
        if (list.isEmpty()) current.remove(serverId) else current[serverId] = list
        val encoded = json.encodeToString(bookmarkSerializer, current.mapKeys { it.key.toString() })
        context.dataStore.edit { prefs -> prefs[Keys.bookmarks] = encoded }
    }
}
