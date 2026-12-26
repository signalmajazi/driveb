package ir.driveb.app.tools

import android.content.Context
import android.content.SharedPreferences
import ir.driveb.app.data.CryptoManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class MonitorConfig(
    val id: String,
    val name: String = "",
    val url: String,
    val enabled: Boolean = true,
    val lastOk: Boolean = true,
    val lastStatus: Int = 0,
    val lastCheckedAt: Long = 0L,
    val lastError: String = "",
    val certExpiresAt: Long = 0L,
    val latencyMs: Long = 0L
)

@Serializable
data class ServerAlertConfig(
    val serverId: Long,
    val enabled: Boolean = true,
    val cpuPercent: Int = 90,
    val memPercent: Int = 90,
    val diskPercent: Int = 90,
    val lastAlertAt: Long = 0L,
    val lastCheckAt: Long = 0L,
    val lastCpu: Double = 0.0,
    val lastMem: Double = 0.0,
    val lastDisk: Double = 0.0
)

@Serializable
data class ScheduledBackup(
    val id: String,
    val serverId: Long,
    val remotePath: String,
    val enabled: Boolean = true,
    val hourOfDay: Int = 3,
    val lastRunAt: Long = 0L,
    val lastResult: String = ""
)

@Serializable
data class SyncPair(
    val id: String,
    val serverId: Long,
    val remotePath: String,
    val localPath: String,
    val lastSyncAt: Long = 0L,
    val lastResult: String = ""
)

@Serializable
data class AutoUploadConfig(
    val id: String,
    val serverId: Long,
    val remoteDir: String,
    val localDir: String,
    val enabled: Boolean = true,
    val uploaded: List<String> = emptyList(),
    val lastRunAt: Long = 0L,
    val lastResult: String = ""
)

@Serializable
data class TotpEntry(
    val id: String,
    val issuer: String = "",
    val account: String = "",
    val secretEnc: String,
    val addedAt: Long = 0L
)

@Serializable
data class FileMeta(
    val serverId: Long,
    val serverName: String = "",
    val path: String,
    val name: String,
    val starred: Boolean = false,
    val tags: List<String> = emptyList(),
    val updatedAt: Long = 0L
)

@Serializable
data class RecentFile(
    val serverId: Long,
    val serverName: String = "",
    val path: String,
    val name: String,
    val time: Long = 0L
)

@Serializable
data class Profile(val id: String, val name: String, val serverIds: List<Long> = emptyList())

@Serializable
data class TelegramConfig(
    val tokenEnc: String = "",
    val chatId: String = "",
    val notifyAlerts: Boolean = false
)

@Serializable
data class EncryptedBackupResult(val file: String, val count: Int)

/**
 * Persistent store for the extended tools. Uses a dedicated SharedPreferences file so
 * existing settings are untouched; a monotonically increasing [tick] flow lets Compose
 * screens re-read after a change without a database layer.
 */
object ToolSettings {
    private const val PREFS = "driveb_tools"
    private lateinit var prefs: SharedPreferences
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _tick = MutableStateFlow(0)
    val tick: StateFlow<Int> = _tick

    fun init(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    private fun prefs(context: Context): SharedPreferences {
        init(context)
        return prefs
    }

    private fun bump() {
        _tick.value = _tick.value + 1
    }

    private fun <T> read(context: Context, key: String, ser: kotlinx.serialization.KSerializer<T>, default: T): T {
        val raw = prefs(context).getString(key, null) ?: return default
        return runCatching { json.decodeFromString(ser, raw) }.getOrDefault(default)
    }

    private fun <T> write(context: Context, key: String, ser: kotlinx.serialization.KSerializer<T>, value: T) {
        runCatching { prefs(context).edit().putString(key, json.encodeToString(ser, value)).apply() }
        bump()
    }

    private fun <T> readList(context: Context, key: String, ser: kotlinx.serialization.KSerializer<T>): List<T> =
        read(context, key, ListSerializer(ser), emptyList())

    private fun <T> writeList(context: Context, key: String, ser: kotlinx.serialization.KSerializer<T>, value: List<T>) =
        write(context, key, ListSerializer(ser), value)

    // ---------- Monitors ----------

    fun monitors(context: Context): List<MonitorConfig> = readList(context, "monitors", MonitorConfig.serializer())
    fun saveMonitors(context: Context, list: List<MonitorConfig>) = writeList(context, "monitors", MonitorConfig.serializer(), list)

    // ---------- Server alerts ----------

    fun alerts(context: Context): List<ServerAlertConfig> = readList(context, "alerts", ServerAlertConfig.serializer())
    fun saveAlerts(context: Context, list: List<ServerAlertConfig>) = writeList(context, "alerts", ServerAlertConfig.serializer(), list)

    // ---------- Scheduled backups ----------

    fun schedules(context: Context): List<ScheduledBackup> = readList(context, "schedules", ScheduledBackup.serializer())
    fun saveSchedules(context: Context, list: List<ScheduledBackup>) = writeList(context, "schedules", ScheduledBackup.serializer(), list)

    // ---------- Sync pairs ----------

    fun syncPairs(context: Context): List<SyncPair> = readList(context, "sync_pairs", SyncPair.serializer())
    fun saveSyncPairs(context: Context, list: List<SyncPair>) = writeList(context, "sync_pairs", SyncPair.serializer(), list)

    // ---------- Auto upload ----------

    fun autoUploads(context: Context): List<AutoUploadConfig> = readList(context, "auto_uploads", AutoUploadConfig.serializer())
    fun saveAutoUploads(context: Context, list: List<AutoUploadConfig>) = writeList(context, "auto_uploads", AutoUploadConfig.serializer(), list)

    // ---------- TOTP ----------

    fun totpEntries(context: Context): List<TotpEntry> = readList(context, "totp", TotpEntry.serializer())
    fun saveTotpEntries(context: Context, list: List<TotpEntry>) = writeList(context, "totp", TotpEntry.serializer(), list)

    fun encryptSecret(value: String): String = CryptoManager.encrypt(value)
    fun decryptSecret(value: String): String = CryptoManager.decrypt(value)

    // ---------- File stars / tags / recent ----------

    fun fileMetas(context: Context): List<FileMeta> = readList(context, "file_meta", FileMeta.serializer())
    fun saveFileMetas(context: Context, list: List<FileMeta>) = writeList(context, "file_meta", FileMeta.serializer(), list)

    fun recents(context: Context): List<RecentFile> = readList(context, "recents", RecentFile.serializer())
    fun saveRecents(context: Context, list: List<RecentFile>) = writeList(context, "recents", RecentFile.serializer(), list)

    fun touchRecent(context: Context, entry: RecentFile) {
        val current = recents(context).filterNot { it.serverId == entry.serverId && it.path == entry.path }
        val next = (listOf(entry) + current).take(120)
        saveRecents(context, next)
    }

    fun setStar(context: Context, serverId: Long, serverName: String, path: String, name: String, starred: Boolean) {
        val list = fileMetas(context).toMutableList()
        val idx = list.indexOfFirst { it.serverId == serverId && it.path == path }
        if (idx >= 0) {
            val updated = list[idx].copy(starred = starred, updatedAt = System.currentTimeMillis(), name = name, serverName = serverName)
            if (!updated.starred && updated.tags.isEmpty()) list.removeAt(idx) else list[idx] = updated
        } else if (starred) {
            list.add(FileMeta(serverId, serverName, path, name, starred = true, updatedAt = System.currentTimeMillis()))
        }
        saveFileMetas(context, list)
    }

    fun setTags(context: Context, serverId: Long, serverName: String, path: String, name: String, tags: List<String>) {
        val clean = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(12)
        val list = fileMetas(context).toMutableList()
        val idx = list.indexOfFirst { it.serverId == serverId && it.path == path }
        if (idx >= 0) {
            val updated = list[idx].copy(tags = clean, updatedAt = System.currentTimeMillis(), name = name, serverName = serverName)
            if (!updated.starred && updated.tags.isEmpty()) list.removeAt(idx) else list[idx] = updated
        } else if (clean.isNotEmpty()) {
            list.add(FileMeta(serverId, serverName, path, name, tags = clean, updatedAt = System.currentTimeMillis()))
        }
        saveFileMetas(context, list)
    }

    fun metaFor(context: Context, serverId: Long, path: String): FileMeta? =
        fileMetas(context).firstOrNull { it.serverId == serverId && it.path == path }

    // ---------- Profiles ----------

    fun profiles(context: Context): List<Profile> = readList(context, "profiles", Profile.serializer())
    fun saveProfiles(context: Context, list: List<Profile>) = writeList(context, "profiles", Profile.serializer(), list)

    fun activeProfileId(context: Context): String = prefs(context).getString("active_profile", "") ?: ""
    fun setActiveProfileId(context: Context, id: String) {
        prefs(context).edit().putString("active_profile", id).apply()
        bump()
    }

    // ---------- Per-server lock ----------

    fun lockedServers(context: Context): Set<Long> =
        (prefs(context).getString("locked_servers", "") ?: "")
            .split(',').mapNotNull { it.trim().toLongOrNull() }.toSet()

    fun setServerLocked(context: Context, serverId: Long, locked: Boolean) {
        val next = lockedServers(context).let { if (locked) it + serverId else it - serverId }
        prefs(context).edit().putString("locked_servers", next.joinToString(",")).apply()
        bump()
    }

    // ---------- Cloudflare ----------

    fun cloudflareToken(context: Context): String = CryptoManager.decrypt(prefs(context).getString("cf_token", "") ?: "")
    fun setCloudflareToken(context: Context, token: String) {
        prefs(context).edit().putString("cf_token", CryptoManager.encrypt(token.trim())).apply()
        bump()
    }

    // ---------- Telegram ----------

    fun telegram(context: Context): TelegramConfig {
        val raw = prefs(context).getString("telegram", null) ?: return TelegramConfig()
        return runCatching { json.decodeFromString(TelegramConfig.serializer(), raw) }.getOrDefault(TelegramConfig())
    }

    fun saveTelegram(context: Context, config: TelegramConfig) {
        runCatching { prefs(context).edit().putString("telegram", json.encodeToString(TelegramConfig.serializer(), config)).apply() }
        bump()
    }

    fun telegramToken(context: Context): String = CryptoManager.decrypt(telegram(context).tokenEnc)

    // ---------- Templates / default dirs ----------

    fun defaultAutoUploadDir(context: Context): String {
        val base = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
            ?: java.io.File(context.filesDir, "downloads")
        val dir = java.io.File(base, "DriveB/AutoUpload")
        if (!dir.exists()) dir.mkdirs()
        return dir.absolutePath
    }

    fun backupDir(context: Context): java.io.File {
        val base = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
            ?: java.io.File(context.filesDir, "downloads")
        val dir = java.io.File(base, "DriveB/Backups")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun exportDir(context: Context): java.io.File {
        val base = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
            ?: java.io.File(context.filesDir, "downloads")
        val dir = java.io.File(base, "DriveB/Exports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }
}
