package ir.driveb.app.tools

import android.content.Context
import android.content.SharedPreferences
import ir.driveb.app.data.CryptoManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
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
    val latencyMs: Long = 0L,
    /** Consecutive real site failures (network/DNS failures are not counted). */
    val failCount: Int = 0,
    /** True once the "down" alert has been sent, so the alert fires only once per outage. */
    val downNotified: Boolean = false,
    /** True when the last probe could not run because the device network/DNS was unavailable. */
    val networkError: Boolean = false,
    /** Localized text of the network-side error shown instead of "Down". */
    val lastNetworkError: String = ""
) {
    companion object {
        /** Consecutive failed probes required before a site is treated as down. */
        const val DOWN_THRESHOLD = 2
    }
}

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
    val notifyAlerts: Boolean = false,
    // Bale messenger (Telegram-compatible Bot API at tapi.bale.ai)
    val baleTokenEnc: String = "",
    val baleChatId: String = "",
    val notifyBale: Boolean = false
)

@Serializable
data class EncryptedBackupResult(val file: String, val count: Int)

/** Latest known resource snapshot of an SSH server, cached for the widget and dashboard. */
@Serializable
data class ServerStatsSnapshot(
    val serverId: Long,
    val serverName: String = "",
    val updatedAt: Long = 0L,
    val hostname: String = "",
    val osName: String = "",
    val kernel: String = "",
    val cpuPercent: Double = 0.0,
    val cpuCores: Int = 0,
    val memTotalKb: Long = 0L,
    val memUsedKb: Long = 0L,
    val diskTotalKb: Long = 0L,
    val diskUsedKb: Long = 0L,
    val load1: Double = 0.0,
    val uptimeSeconds: Long = 0L,
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val error: String = ""
) {
    val memPercent: Float
        get() = if (memTotalKb > 0) (memUsedKb.toDouble() / memTotalKb).toFloat().coerceIn(0f, 1f) else 0f
    val diskPercent: Float
        get() = if (diskTotalKb > 0) (diskUsedKb.toDouble() / diskTotalKb).toFloat().coerceIn(0f, 1f) else 0f
}

/** Connection settings for the cPanel / WHM API (token is stored encrypted). */
@Serializable
data class CpanelConfig(
    val serverId: Long = 0L,
    val host: String = "",
    val port: Int = 2083,
    val username: String = "",
    val tokenEnc: String = "",
    val whm: Boolean = false,
    val whmPort: Int = 2087,
    val whmUser: String = "root",
    val whmTokenEnc: String = ""
)

/** A customer subscription managed locally on the device. */
@Serializable
data class Customer(
    val id: String,
    val name: String = "",
    val contact: String = "",
    val service: String = "",
    val serverId: Long = 0L,
    val amount: Long = 0L,
    val startAt: Long = 0L,
    val expireAt: Long = 0L,
    val note: String = "",
    val paid: Boolean = false,
    val lastReminderAt: Long = 0L,
    val createdAt: Long = 0L
)

/** Which server a home-screen widget shows. */
@Serializable
data class WidgetConfig(val widgetId: Int, val serverId: Long = 0L)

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

    // ---------- Cached UI language (widgets, workers, notification text) ----------

    /** Called by the UI whenever the resolved language changes, so non-UI code can match it. */
    fun setCachedLanguage(context: Context, code: String) {
        val value = if (code == "en") "en" else "fa"
        if (store(context).getString("ui_language", null) != value) {
            store(context).edit().putString("ui_language", value).apply()
        }
    }

    /** Applies the last UI language to [ir.driveb.app.i18n.CurrentLanguage] synchronously. */
    fun applyCachedLanguage(context: Context) {
        val value = if (store(context).getString("ui_language", null) == "en") "en" else "fa"
        ir.driveb.app.i18n.CurrentLanguage.set(value)
    }

    private fun store(context: Context): SharedPreferences {
        init(context)
        return prefs
    }

    private fun bump() {
        _tick.value = _tick.value + 1
    }

    private fun <T> read(context: Context, key: String, ser: kotlinx.serialization.KSerializer<T>, default: T): T {
        val raw = store(context).getString(key, null) ?: return default
        return runCatching { json.decodeFromString(ser, raw) }.getOrDefault(default)
    }

    private fun <T> write(context: Context, key: String, ser: kotlinx.serialization.KSerializer<T>, value: T) {
        runCatching { store(context).edit().putString(key, json.encodeToString(ser, value)).apply() }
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

    fun activeProfileId(context: Context): String = store(context).getString("active_profile", "") ?: ""
    fun setActiveProfileId(context: Context, id: String) {
        store(context).edit().putString("active_profile", id).apply()
        bump()
    }

    // ---------- Per-server lock ----------

    fun lockedServers(context: Context): Set<Long> =
        (store(context).getString("locked_servers", "") ?: "")
            .split(',').mapNotNull { it.trim().toLongOrNull() }.toSet()

    fun setServerLocked(context: Context, serverId: Long, locked: Boolean) {
        val next = lockedServers(context).let { if (locked) it + serverId else it - serverId }
        store(context).edit().putString("locked_servers", next.joinToString(",")).apply()
        bump()
    }

    // ---------- Cloudflare ----------

    fun cloudflareToken(context: Context): String = CryptoManager.decrypt(store(context).getString("cf_token", "") ?: "")
    fun setCloudflareToken(context: Context, token: String) {
        store(context).edit().putString("cf_token", CryptoManager.encrypt(token.trim())).apply()
        bump()
    }

    // ---------- Telegram ----------

    fun telegram(context: Context): TelegramConfig {
        val raw = store(context).getString("telegram", null) ?: return TelegramConfig()
        return runCatching { json.decodeFromString(TelegramConfig.serializer(), raw) }.getOrDefault(TelegramConfig())
    }

    fun saveTelegram(context: Context, config: TelegramConfig) {
        runCatching { store(context).edit().putString("telegram", json.encodeToString(TelegramConfig.serializer(), config)).apply() }
        bump()
    }

    fun telegramToken(context: Context): String = CryptoManager.decrypt(telegram(context).tokenEnc)

    fun baleToken(context: Context): String = CryptoManager.decrypt(telegram(context).baleTokenEnc)

    // ---------- Server stats cache (widget + health dashboard) ----------

    fun stats(context: Context): List<ServerStatsSnapshot> =
        readList(context, "server_stats", ServerStatsSnapshot.serializer())

    fun statsFor(context: Context, serverId: Long): ServerStatsSnapshot? =
        stats(context).firstOrNull { it.serverId == serverId }

    fun saveStats(context: Context, snapshot: ServerStatsSnapshot) {
        val list = stats(context).filterNot { it.serverId == snapshot.serverId } + snapshot
        writeList(context, "server_stats", ServerStatsSnapshot.serializer(), list)
    }

    fun clearStats(context: Context, serverId: Long) {
        val list = stats(context).filterNot { it.serverId == serverId }
        writeList(context, "server_stats", ServerStatsSnapshot.serializer(), list)
    }

    // ---------- cPanel / WHM ----------

    fun cpanel(context: Context): CpanelConfig {
        val raw = store(context).getString("cpanel", null) ?: return CpanelConfig()
        return runCatching { json.decodeFromString(CpanelConfig.serializer(), raw) }.getOrDefault(CpanelConfig())
    }

    fun saveCpanel(context: Context, config: CpanelConfig) {
        runCatching { store(context).edit().putString("cpanel", json.encodeToString(CpanelConfig.serializer(), config)).apply() }
        bump()
    }

    fun cpanelToken(context: Context): String = CryptoManager.decrypt(cpanel(context).tokenEnc)
    fun whmToken(context: Context): String = CryptoManager.decrypt(cpanel(context).whmTokenEnc)

    // ---------- Customers & subscriptions ----------

    fun customers(context: Context): List<Customer> = readList(context, "customers", Customer.serializer())
    fun saveCustomers(context: Context, list: List<Customer>) = writeList(context, "customers", Customer.serializer(), list)

    // ---------- Home screen widgets (per widget id -> server id) ----------

    fun widgetServerId(context: Context, widgetId: Int): Long =
        store(context).getLong("widget_server_$widgetId", 0L)

    fun setWidgetServerId(context: Context, widgetId: Int, serverId: Long) {
        store(context).edit().putLong("widget_server_$widgetId", serverId).apply()
        bump()
    }

    fun removeWidget(context: Context, widgetId: Int) {
        store(context).edit().remove("widget_server_$widgetId").apply()
        bump()
    }

    fun widgetIds(context: Context): List<Int> =
        store(context).all.keys
            .filter { it.startsWith("widget_server_") }
            .mapNotNull { it.removePrefix("widget_server_").toIntOrNull() }
            .sorted()

    fun widgetServerIds(context: Context): Set<Long> =
        widgetIds(context).mapNotNull { id ->
            store(context).getLong("widget_server_$id", 0L).takeIf { it > 0L }
        }.toSet()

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

    // ---------- Server Ops: snippets ----------

    fun snippets(context: Context): List<CommandSnippet> = readList(context, "ops_snippets", CommandSnippet.serializer())
    fun saveSnippets(context: Context, list: List<CommandSnippet>) = writeList(context, "ops_snippets", CommandSnippet.serializer(), list)

    // ---------- Server Ops: scheduled downloads ----------

    fun scheduledDownloads(context: Context): List<ScheduledDownload> =
        readList(context, "ops_scheduled_downloads", ScheduledDownload.serializer())
    fun saveScheduledDownloads(context: Context, list: List<ScheduledDownload>) =
        writeList(context, "ops_scheduled_downloads", ScheduledDownload.serializer(), list)

    // ---------- Server Ops: download manager settings ----------

    fun downloadManagerSettings(context: Context): List<DownloadManagerSettings> =
        readList(context, "ops_download_managers", DownloadManagerSettings.serializer())
    fun saveDownloadManagerSettings(context: Context, list: List<DownloadManagerSettings>) =
        writeList(context, "ops_download_managers", DownloadManagerSettings.serializer(), list)

    // ---------- Server Ops: rclone remotes ----------

    fun rcloneRemotes(context: Context): List<RcloneRemote> = readList(context, "ops_rclone_remotes", RcloneRemote.serializer())
    fun saveRcloneRemotes(context: Context, list: List<RcloneRemote>) = writeList(context, "ops_rclone_remotes", RcloneRemote.serializer(), list)

    // ---------- Server Ops: installed apps ----------

    fun installedApps(context: Context): List<InstalledAppRecord> = readList(context, "ops_installed_apps", InstalledAppRecord.serializer())
    fun saveInstalledApps(context: Context, list: List<InstalledAppRecord>) =
        writeList(context, "ops_installed_apps", InstalledAppRecord.serializer(), list)

    // ---------- Server Ops: batch targets ----------

    fun batchServerIds(context: Context): List<Long> = readList(context, "ops_batch_servers", Long.serializer())
    fun saveBatchServerIds(context: Context, list: List<Long>) = writeList(context, "ops_batch_servers", Long.serializer(), list)
}

@Serializable
data class CommandSnippet(
    val id: String,
    val title: String,
    val command: String,
    /** 0 means the snippet can run on any server. */
    val serverId: Long = 0L,
    val createdAt: Long = 0L,
    val lastRunAt: Long = 0L
)

@Serializable
data class ScheduledDownload(
    val id: String,
    val serverId: Long,
    val url: String,
    val dir: String = "",
    /** aria2, transmission or ytdlp */
    val manager: String = "aria2",
    val filename: String = "",
    val hourOfDay: Int = 2,
    val enabled: Boolean = true,
    val lastRunAt: Long = 0L,
    val lastResult: String = ""
)

@Serializable
data class DownloadManagerSettings(
    val serverId: Long,
    /** aria2 RPC secret token (encrypted). */
    val aria2SecretEnc: String = "",
    val qbitPort: Int = 8080,
    val qbitScheme: String = "http",
    val qbitUser: String = "admin",
    val qbitPassEnc: String = "",
    val transUser: String = "",
    val transPassEnc: String = "",
    val defaultDir: String = "/root/downloads"
)

@Serializable
data class RcloneRemote(
    val id: String,
    val serverId: Long,
    val name: String,
    /** s3, b2 or drive */
    val provider: String,
    val endpoint: String = "",
    val region: String = "",
    val createdAt: Long = 0L
)

@Serializable
data class InstalledAppRecord(
    val id: String,
    val serverId: Long,
    val slug: String,
    val domain: String,
    val installedAt: Long = 0L
)
