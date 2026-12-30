package ir.driveb.app.tools

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ir.driveb.app.App
import ir.driveb.app.i18n.tr
import ir.driveb.app.i18n.trNumber
import ir.driveb.app.model.ProtocolType
import ir.driveb.app.vps.ServerOpsCommands
import ir.driveb.app.vps.SshManager
import ir.driveb.app.vps.VpsCommands
import ir.driveb.app.widget.WidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Background workers for the tools hub. WorkManager periodic work has a 15 minute
 * minimum, so all repeating jobs share that cadence and decide internally whether
 * there is something to do (for example scheduled backups run once a day).
 */
object ToolsWorkers {
    private const val WORK_MONITORS = "driveb_monitors"
    private const val WORK_ALERTS = "driveb_server_alerts"
    private const val WORK_SCHEDULES = "driveb_scheduled_backups"
    private const val WORK_AUTO_UPLOAD = "driveb_auto_upload"
    private const val WORK_STATS = "driveb_stats_widgets"
    private const val WORK_WIDGET_REFRESH = "driveb_widget_refresh"
    private const val WORK_SCHEDULED_DOWNLOADS = "driveb_scheduled_downloads"

    fun ensureScheduled(context: Context) {
        val app = context.applicationContext
        runCatching {
            val wm = WorkManager.getInstance(app)
            fun <T : androidx.work.ListenableWorker> enqueue(name: String, clazz: Class<T>) {
                val request = PeriodicWorkRequest.Builder(clazz, 15, TimeUnit.MINUTES)
                    .setInitialDelay(1, TimeUnit.MINUTES)
                    .build()
                wm.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.UPDATE, request)
            }
            enqueue(WORK_MONITORS, MonitorWorker::class.java)
            enqueue(WORK_ALERTS, AlertWorker::class.java)
            enqueue(WORK_SCHEDULES, ScheduleWorker::class.java)
            enqueue(WORK_AUTO_UPLOAD, AutoUploadWorker::class.java)
            enqueue(WORK_STATS, StatsWorker::class.java)
            enqueue(WORK_SCHEDULED_DOWNLOADS, ScheduledDownloadWorker::class.java)
        }
    }

    /** One-time refresh requested by a widget update; keeps an already pending refresh. */
    fun refreshWidgetsNow(context: Context) {
        runCatching {
            val request = OneTimeWorkRequest.Builder(WidgetRefreshWorker::class.java).build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(WORK_WIDGET_REFRESH, ExistingWorkPolicy.KEEP, request)
        }
    }
}

/** Matches the UI language in background workers, widgets and notifications. */
private fun applyLanguage(context: Context) {
    runCatching { ToolSettings.applyCachedLanguage(context) }
}

private fun notificationId(text: String): Int = (text.hashCode() and 0x7fffffff) % 100000

private fun todayStart(now: Long): Long = Calendar.getInstance().apply {
    timeInMillis = now
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

/**
 * Probes a monitor and, on a real site failure, confirms once after a short pause.
 * Network/DNS failures are returned immediately without retrying.
 */
suspend fun probeConfirmed(url: String): ProbeResult? {
    val first = runCatching { NetTools.probe(url) }.getOrNull() ?: return null
    if (first.ok || first.networkError) return first
    kotlinx.coroutines.delay(3000)
    val second = runCatching { NetTools.probe(url) }.getOrNull()
    return if (second != null && (second.ok || second.networkError)) second else first
}

enum class MonitorAlert { NONE, DOWN, RECOVERED }

/**
 * Applies one probe result to a monitor. Shared by the background worker and the
 * manual "check all" button so both behave identically.
 *
 * - A network/DNS failure leaves the site state untouched (it only records that the
 *   device could not reach the internet), so it never produces a "site is down" alert.
 * - Real failures increment [MonitorConfig.failCount]; the site is only marked down
 *   after [MonitorConfig.DOWN_THRESHOLD] consecutive failures.
 */
fun applyProbe(m: MonitorConfig, r: ProbeResult?, now: Long): MonitorConfig {
    if (r == null || r.networkError) {
        val netText = r?.error.orEmpty().ifBlank { tr("Network unavailable", "اینترنت در دسترس نیست") }
        return m.copy(
            lastCheckedAt = now,
            networkError = true,
            lastNetworkError = netText
        )
    }
    if (r.ok) {
        return m.copy(
            lastOk = true,
            lastStatus = r.status,
            lastCheckedAt = now,
            lastError = "",
            certExpiresAt = r.certExpiresAt,
            latencyMs = r.latencyMs,
            failCount = 0,
            networkError = false,
            lastNetworkError = ""
        )
    }
    val fails = m.failCount + 1
    return m.copy(
        lastOk = fails < MonitorConfig.DOWN_THRESHOLD,
        lastStatus = r.status,
        lastCheckedAt = now,
        lastError = r.error.ifBlank { tr("Connection failed", "اتصال ناموفق") },
        certExpiresAt = r.certExpiresAt,
        latencyMs = r.latencyMs,
        failCount = fails,
        networkError = false,
        lastNetworkError = ""
    )
}

/**
 * Decides which alert (if any) the transition from [before] to [after] should send.
 * DOWN fires once when the failure threshold is reached; RECOVERED fires once when a
 * previously notified outage ends.
 */
fun monitorAlert(before: MonitorConfig, after: MonitorConfig): MonitorAlert {
    if (after.networkError) return MonitorAlert.NONE
    if (after.lastOk) {
        return if (before.downNotified) MonitorAlert.RECOVERED else MonitorAlert.NONE
    }
    if (after.failCount >= MonitorConfig.DOWN_THRESHOLD && !before.downNotified) return MonitorAlert.DOWN
    return MonitorAlert.NONE
}

/**
 * Checks uptime/SSL monitors and notifies when a site goes down or its certificate is about to expire.
 *
 * A single failed probe is never enough for a "site is down" alert:
 * - DNS / device-network failures are shown as "network unavailable" and never as the site being down.
 * - A site must fail [MonitorConfig.DOWN_THRESHOLD] consecutive checks before the down alert is sent.
 * - When the site comes back after a notified outage, a recovery message is sent.
 */
class MonitorWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching {
            val context = applicationContext
            applyLanguage(context)
            val list = ToolSettings.monitors(context)
            if (list.isEmpty()) return@runCatching
            val now = System.currentTimeMillis()
            val updated = ArrayList<MonitorConfig>(list.size)
            for (m in list) {
                if (!m.enabled) {
                    updated.add(m)
                    continue
                }
                val result = probeConfirmed(m.url)
                val next = applyProbe(m, result, now)
                val alert = monitorAlert(m, next)
                val saved = next.copy(
                    downNotified = when (alert) {
                        MonitorAlert.DOWN -> true
                        MonitorAlert.RECOVERED -> false
                        else -> next.downNotified
                    }
                )
                val label = m.name.ifBlank { m.url }
                if (alert == MonitorAlert.DOWN) {
                    Notifications.show(
                        context,
                        notificationId("monitor|${m.id}"),
                        "DriveB • $label",
                        tr("Site is down: ${saved.lastError}", "سایت از دسترس خارج شد: ${saved.lastError}")
                    )
                    sendTelegramIfEnabled(context, tr("⚠️ $label is down: ${saved.lastError}", "⚠️ $label از دسترس خارج شد: ${saved.lastError}"))
                } else if (alert == MonitorAlert.RECOVERED) {
                    Notifications.show(
                        context,
                        notificationId("monitor|${m.id}"),
                        "DriveB • $label",
                        tr("Site is back online", "سایت دوباره در دسترس شد")
                    )
                    sendTelegramIfEnabled(context, tr("✅ $label is back online", "✅ $label دوباره در دسترس شد"))
                }
                if (saved.lastOk && saved.certExpiresAt > 0L) {
                    val daysLeft = (saved.certExpiresAt - now) / 86_400_000L
                    val notifiedKey = "cert_notified_${m.id}"
                    val prefs = context.getSharedPreferences("driveb_tools_runtime", Context.MODE_PRIVATE)
                    val lastNotified = prefs.getLong(notifiedKey, 0L)
                    if (daysLeft in 0..7 && now - lastNotified > 20L * 3600_000L) {
                        Notifications.show(
                            context,
                            notificationId("cert|${m.id}"),
                            "DriveB • $label",
                            tr("SSL certificate expires in $daysLeft days", "گواهی SSL تا $daysLeft روز دیگر منقضی می‌شود")
                        )
                        prefs.edit().putLong(notifiedKey, now).apply()
                    }
                }
                updated.add(saved)
            }
            ToolSettings.saveMonitors(context, updated)
        }
        Result.success()
    }
}

/** Checks CPU/RAM/disk thresholds on SFTP servers that have SSH access and sends alerts. */
class AlertWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching {
            val context = applicationContext
            applyLanguage(context)
            val app = context as? App ?: return@runCatching
            val configs = ToolSettings.alerts(context)
            if (configs.isEmpty()) return@runCatching
            val now = System.currentTimeMillis()
            val updated = ArrayList<ServerAlertConfig>(configs.size)
            for (cfg in configs) {
                if (!cfg.enabled) {
                    updated.add(cfg)
                    continue
                }
                val server = runCatching { app.serverRepository.get(cfg.serverId) }.getOrNull()
                if (server == null) {
                    updated.add(cfg.copy(enabled = false))
                    continue
                }
                val result = runCatching { SshManager.exec(server, VpsCommands.OVERVIEW, 20_000) }.getOrNull()
                if (result == null || !result.ok) {
                    updated.add(cfg.copy(lastCheckAt = now))
                    continue
                }
                val o = VpsCommands.parseOverview(result.output)
                runCatching { ToolSettings.saveStats(context, ServerStats.fromOverview(server, o, now)) }
                val cpu = o.cpuPercent
                val mem = o.memPercent * 100.0
                val disk = o.diskPercent * 100.0
                val breaches = ArrayList<String>()
                if (cfg.cpuPercent in 1..100 && cpu >= cfg.cpuPercent) breaches.add("CPU ${cpu.toInt()}%")
                if (cfg.memPercent in 1..100 && mem >= cfg.memPercent) breaches.add("RAM ${mem.toInt()}%")
                if (cfg.diskPercent in 1..100 && disk >= cfg.diskPercent) breaches.add(tr("Disk", "دیسک") + " ${disk.toInt()}%")
                var alertAt = cfg.lastAlertAt
                val label = server.name.ifBlank { server.host }
                if (breaches.isNotEmpty() && now - cfg.lastAlertAt > 30L * 60_000L) {
                    val text = tr("High usage: ${breaches.joinToString(", ")}", "مصرف بالا: ${breaches.joinToString("، ")}")
                    Notifications.show(context, notificationId("alert|${cfg.serverId}"), "DriveB • $label", text)
                    sendTelegramIfEnabled(context, "⚠️ $label — $text")
                    alertAt = now
                }
                updated.add(
                    cfg.copy(
                        lastCheckAt = now,
                        lastCpu = cpu,
                        lastMem = mem,
                        lastDisk = disk,
                        lastAlertAt = alertAt
                    )
                )
            }
            ToolSettings.saveAlerts(context, updated)
            runCatching { WidgetProvider.updateAll(context) }
        }
        Result.success()
    }
}

/**
 * Periodic background monitoring for widgets and alert-enabled servers, plus daily
 * subscription expiry reminders and a widget redraw.
 */
class StatsWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching {
            val context = applicationContext
            applyLanguage(context)
            val app = context as? App ?: return@runCatching
            val ids = buildSet {
                addAll(ToolSettings.widgetServerIds(context))
                addAll(ToolSettings.alerts(context).filter { it.enabled }.map { it.serverId })
            }
            for (id in ids) {
                val server = runCatching { app.serverRepository.get(id) }.getOrNull() ?: continue
                if (server.protocol != ProtocolType.SFTP) continue
                runCatching { ServerStats.refresh(context, server, 15_000) }
            }
            runCatching { WidgetProvider.updateAll(context) }
            runCatching { CustomerReminders.runIfDue(context) }
        }
        Result.success()
    }
}

/** Refreshes the servers shown by home-screen widgets right after the system requests an update. */
class WidgetRefreshWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching {
            val context = applicationContext
            applyLanguage(context)
            val app = context as? App ?: return@runCatching
            for (id in ToolSettings.widgetServerIds(context)) {
                val server = runCatching { app.serverRepository.get(id) }.getOrNull() ?: continue
                if (server.protocol != ProtocolType.SFTP) continue
                runCatching { ServerStats.refresh(context, server, 15_000) }
            }
        }
        runCatching { WidgetProvider.updateAll(applicationContext) }
        Result.success()
    }
}

/** Runs scheduled server backups once per day at the chosen hour. */
class ScheduleWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching {
            val context = applicationContext
            applyLanguage(context)
            val app = context as? App ?: return@runCatching
            val schedules = ToolSettings.schedules(context)
            if (schedules.isEmpty()) return@runCatching
            val now = System.currentTimeMillis()
            val cal = Calendar.getInstance().apply { timeInMillis = now }
            val updated = ArrayList<ScheduledBackup>(schedules.size)
            for (s in schedules) {
                if (!s.enabled) {
                    updated.add(s)
                    continue
                }
                val scheduledToday = todayStart(now) + s.hourOfDay * 3600_000L
                if (now < scheduledToday || s.lastRunAt >= scheduledToday) {
                    updated.add(s)
                    continue
                }
                val server = runCatching { app.serverRepository.get(s.serverId) }.getOrNull()
                if (server == null) {
                    updated.add(s.copy(enabled = false, lastRunAt = now, lastResult = tr("Server removed", "سرور حذف شده")))
                    continue
                }
                val resultText = try {
                    val (file, count) = BackupManager.backupServer(server, s.remotePath, ToolSettings.backupDir(context))
                    val text = tr("${file.name} • $count files", "${file.name} • ${trNumber(count.toLong())} فایل")
                    Notifications.show(
                        context,
                        notificationId("backup|${s.id}"),
                        tr("Backup finished", "پشتیبان‌گیری تمام شد"),
                        "${server.name.ifBlank { server.host }} — $text"
                    )
                    text
                } catch (e: Exception) {
                    e.message ?: tr("Backup failed", "پشتیبان‌گیری ناموفق بود")
                }
                updated.add(s.copy(lastRunAt = now, lastResult = resultText))
            }
            ToolSettings.saveSchedules(context, updated)
        }
        Result.success()
    }
}

/** Uploads new or changed files from watched local folders to the server. */
class AutoUploadWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching {
            val context = applicationContext
            applyLanguage(context)
            val app = context as? App ?: return@runCatching
            val configs = ToolSettings.autoUploads(context)
            if (configs.isEmpty()) return@runCatching
            val updated = ArrayList<AutoUploadConfig>(configs.size)
            for (cfg in configs) {
                if (!cfg.enabled) {
                    updated.add(cfg)
                    continue
                }
                val server = runCatching { app.serverRepository.get(cfg.serverId) }.getOrNull()
                if (server == null) {
                    updated.add(cfg.copy(enabled = false, lastResult = tr("Server removed", "سرور حذف شده")))
                    continue
                }
                val pair = runCatching { BackupManager.autoUpload(context, server, cfg) }.getOrNull()
                if (pair != null) {
                    updated.add(pair.first)
                } else {
                    updated.add(cfg.copy(lastRunAt = System.currentTimeMillis(), lastResult = tr("Upload failed", "آپلود ناموفق بود")))
                }
            }
            ToolSettings.saveAutoUploads(context, updated)
        }
        Result.success()
    }
}

/** Starts scheduled server downloads (aria2 / qBittorrent / Transmission / yt-dlp) once a day. */
class ScheduledDownloadWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching {
            val context = applicationContext
            applyLanguage(context)
            val app = context as? App ?: return@runCatching
            val schedules = ToolSettings.scheduledDownloads(context)
            if (schedules.isEmpty()) return@runCatching
            val now = System.currentTimeMillis()
            val managers = ToolSettings.downloadManagerSettings(context)
            val updated = ArrayList<ScheduledDownload>(schedules.size)
            for (s in schedules) {
                if (!s.enabled) {
                    updated.add(s)
                    continue
                }
                val scheduledToday = todayStart(now) + s.hourOfDay * 3600_000L
                if (now < scheduledToday || s.lastRunAt >= scheduledToday) {
                    updated.add(s)
                    continue
                }
                val server = runCatching { app.serverRepository.get(s.serverId) }.getOrNull()
                if (server == null) {
                    updated.add(s.copy(enabled = false, lastRunAt = now, lastResult = tr("Server removed", "سرور حذف شده")))
                    continue
                }
                val cfg = managers.firstOrNull { it.serverId == s.serverId }
                val dir = s.dir.ifBlank { cfg?.defaultDir.orEmpty().ifBlank { "/root/downloads" } }
                val resultText = try {
                    val (cmd, label) = when (s.manager) {
                        "qbit" -> {
                            val pass = if (cfg != null && cfg.qbitPassEnc.isNotBlank())
                                ToolSettings.decryptSecret(cfg.qbitPassEnc) else ""
                            ServerOpsCommands.qbitAdd(s.url, dir, cfg?.qbitPort ?: 8080, cfg?.qbitScheme ?: "http", cfg?.qbitUser ?: "admin", pass) to "qBittorrent"
                        }
                        "transmission" -> {
                            val pass = if (cfg != null && cfg.transPassEnc.isNotBlank())
                                ToolSettings.decryptSecret(cfg.transPassEnc) else ""
                            ServerOpsCommands.transmissionAdd(s.url, dir, cfg?.transUser.orEmpty(), pass) to "Transmission"
                        }
                        "ytdlp" -> {
                            val tag = s.id.filter { it.isLetterOrDigit() }.take(12).ifBlank { "job" }
                            ServerOpsCommands.ytdlpBackground(s.url, dir, "best", true, tag) to "yt-dlp"
                        }
                        else -> {
                            val secret = if (cfg != null && cfg.aria2SecretEnc.isNotBlank())
                                ToolSettings.decryptSecret(cfg.aria2SecretEnc) else ""
                            ServerOpsCommands.aria2Add(s.url, dir, secret, s.filename) to "aria2"
                        }
                    }
                    val res = SshManager.exec(server, cmd, 40_000)
                    val text = if (res.ok) tr("Started on $label", "روی $label شروع شد")
                    else tr("Failed on $label", "روی $label ناموفق بود")
                    Notifications.show(
                        context,
                        notificationId("sd|${s.id}"),
                        tr("Scheduled download", "دانلود زمان‌بندی‌شده"),
                        "${server.name.ifBlank { server.host }} — $text"
                    )
                    text
                } catch (e: Exception) {
                    e.message ?: tr("Download failed", "دانلود ناموفق بود")
                }
                updated.add(s.copy(lastRunAt = now, lastResult = resultText))
            }
            ToolSettings.saveScheduledDownloads(context, updated)
        }
        Result.success()
    }
}

private suspend fun sendTelegramIfEnabled(context: Context, text: String) {
    val tg = runCatching { ToolSettings.telegram(context) }.getOrNull() ?: return
    if (tg.notifyAlerts) {
        val token = runCatching { ToolSettings.telegramToken(context) }.getOrNull().orEmpty()
        if (token.isNotBlank() && tg.chatId.isNotBlank()) {
            runCatching { TelegramClient.sendMessage(token, tg.chatId, text) }
        }
    }
    if (tg.notifyBale) {
        val baleToken = runCatching { ToolSettings.baleToken(context) }.getOrNull().orEmpty()
        if (baleToken.isNotBlank() && tg.baleChatId.isNotBlank()) {
            runCatching { BaleClient.sendMessage(baleToken, tg.baleChatId, text) }
        }
    }
}
