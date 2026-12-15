package ir.ftpmanager.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class AppSettings(
    val theme: String = "system", // system | light | dark
    val lockEnabled: Boolean = false,
    val pinHash: String = "",
    val biometricEnabled: Boolean = false,
    val autoLockMinutes: Int = 1,
    val showHidden: Boolean = false,
    val gridView: Boolean = false,
    val sortAscending: Boolean = true
)

private val Context.dataStore by preferencesDataStore(name = "ftpmanager_settings")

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
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            theme = prefs[Keys.theme] ?: "system",
            lockEnabled = prefs[Keys.lockEnabled] ?: false,
            pinHash = prefs[Keys.pinHash] ?: "",
            biometricEnabled = prefs[Keys.biometric] ?: false,
            autoLockMinutes = prefs[Keys.autoLock] ?: 1,
            showHidden = prefs[Keys.showHidden] ?: false,
            gridView = prefs[Keys.gridView] ?: false,
            sortAscending = prefs[Keys.sortAsc] ?: true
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
        }
    }
}
