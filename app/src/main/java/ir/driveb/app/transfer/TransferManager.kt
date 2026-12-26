package ir.driveb.app.transfer

import ir.driveb.app.i18n.tr
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ir.driveb.app.App
import ir.driveb.app.BuildConfig
import ir.driveb.app.MainActivity
import ir.driveb.app.R
import ir.driveb.app.data.AppSettings
import ir.driveb.app.data.ServerRepository
import ir.driveb.app.data.remote.ConnectionManager
import ir.driveb.app.data.remote.RemotePaths
import ir.driveb.app.model.ServerConfig
import ir.driveb.app.util.Format
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

class TransferManager(
    private val context: Context,
    private val repo: ServerRepository
) {
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ ->
            // Background transfer failures must never bring down the app.
        }
    )
    private val _tasks = MutableStateFlow<List<TransferTask>>(emptyList())
    val tasks: StateFlow<List<TransferTask>> = _tasks.asStateFlow()

    private val jobs = ConcurrentHashMap<Long, Job>()
    private val nextId = AtomicLong(1L)
    private val activeSlots = java.util.concurrent.atomic.AtomicInteger(0)
    private var serviceStarted = false

    fun download(server: ServerConfig, remotePath: String, localFile: File): Long {
        val id = nextId.getAndIncrement()
        val task = TransferTask(
            id = id,
            serverId = server.id,
            serverName = server.name.ifBlank { server.host },
            direction = TransferDirection.DOWNLOAD,
            remotePath = remotePath,
            localPath = localFile.absolutePath,
            displayName = localFile.name,
            totalBytes = 0L,
            status = TransferStatus.QUEUED
        )
        _tasks.update { listOf(task) + it }
        launchTask(id)
        return id
    }

    fun upload(server: ServerConfig, localFile: File, remoteDir: String): Long {
        val id = nextId.getAndIncrement()
        val remotePath = RemotePaths.join(remoteDir.ifBlank { "/" }, localFile.name)
        val task = TransferTask(
            id = id,
            serverId = server.id,
            serverName = server.name.ifBlank { server.host },
            direction = TransferDirection.UPLOAD,
            remotePath = remotePath,
            localPath = localFile.absolutePath,
            displayName = localFile.name,
            totalBytes = localFile.length(),
            status = TransferStatus.QUEUED
        )
        _tasks.update { listOf(task) + it }
        launchTask(id)
        return id
    }

    /**
     * Streams a direct URL (http/https) straight into [remoteDir] on the server
     * without saving it on the phone first.
     */
    fun uploadFromUrl(
        server: ServerConfig,
        url: String,
        remoteDir: String,
        fileName: String = ""
    ): Long {
        val id = nextId.getAndIncrement()
        val dir = RemotePaths.normalize(remoteDir.ifBlank { "/" })
        val customName = fileName.trim()
        val guess = customName.ifBlank { UrlUploader.nameFromUrl(url) }
            .ifBlank { "download-${System.currentTimeMillis()}" }
        val task = TransferTask(
            id = id,
            serverId = server.id,
            serverName = server.name.ifBlank { server.host },
            direction = TransferDirection.UPLOAD,
            remotePath = RemotePaths.join(dir, guess),
            localPath = "",
            displayName = guess,
            totalBytes = 0L,
            status = TransferStatus.QUEUED,
            sourceUrl = url.trim(),
            remoteDir = dir,
            requestedName = customName
        )
        _tasks.update { listOf(task) + it }
        launchTask(id)
        return id
    }

    /**
     * Waits until fewer than the configured number of transfers are running.
     * The limit is read from settings on every check so changes apply immediately.
     */
    private suspend fun awaitSlot() {
        while (true) {
            val max = runCatching {
                (context.applicationContext as? App)?.settingsRepository?.current()?.maxParallel
            }.getOrNull()?.coerceIn(1, 8) ?: 4
            if (activeSlots.get() < max) {
                if (activeSlots.incrementAndGet() <= max) return
                activeSlots.decrementAndGet()
            }
            delay(120)
        }
    }

    private fun releaseSlot() {
        activeSlots.updateAndGet { if (it > 0) it - 1 else 0 }
    }

    private fun launchTask(id: Long) {
        if (jobs[id]?.isActive == true) return
        val job = scope.launch {
            val selfJob = coroutineContext[Job]
            awaitSlot()
            try {
                val snapshot = _tasks.value.firstOrNull { it.id == id } ?: return@launch
                if (snapshot.status != TransferStatus.QUEUED && snapshot.status != TransferStatus.FAILED) {
                    return@launch
                }
                updateTask(id) {
                    it.copy(status = TransferStatus.RUNNING, error = null, bytesDone = 0L, speedBps = 0L)
                }
                try {
                    val server = repo.get(snapshot.serverId)
                        ?: throw IllegalStateException(tr("Server not found", "سرور پیدا نشد"))
                    val appSettings = runCatching {
                        (context.applicationContext as? App)?.settingsRepository?.current()
                    }.getOrNull()
                    if (appSettings?.wifiOnly == true && !isOnWifi()) {
                        throw IllegalStateException(tr("Transfers are allowed on Wi-Fi only; connect to Wi-Fi or turn off \"Wi-Fi only\"", "انتقال فقط روی Wi-Fi مجاز است؛ اتصال Wi-Fi را روشن کنید یا گزینه «فقط Wi-Fi» را خاموش کنید"))
                    }
                    // Each transfer prefers its own connection so several uploads run in
                    // parallel instead of waiting on the shared browsing connection.
                    val dedicated = runCatching { ConnectionManager.openDedicated(server) }.getOrNull()
                    val client = dedicated ?: ConnectionManager.getClient(server)
                    try {
                    var lastTime = System.currentTimeMillis()
                    var lastBytes = 0L
                    val limitKbps = appSettings?.speedLimitKbps ?: 0
                    val limitBps = limitKbps.toLong() * 1024L
                    val throttleStart = System.currentTimeMillis()
                    val progress: (Long) -> Unit = { done ->
                        if (selfJob?.isActive == false) throw CancellationException(tr("Canceled", "لغو شد"))
                        val now = System.currentTimeMillis()
                        if (now - lastTime >= 300L) {
                            val elapsed = maxOf(1L, now - lastTime)
                            val speed = ((done - lastBytes) * 1000.0 / elapsed).toLong().coerceAtLeast(0L)
                            updateTask(id) {
                                it.copy(
                                    bytesDone = done,
                                    totalBytes = if (it.totalBytes > 0L) it.totalBytes else done,
                                    speedBps = speed
                                )
                            }
                            lastTime = now
                            lastBytes = done
                        }
                        // Optional speed cap (KB/s) applied by pausing the IO thread briefly.
                        if (limitBps > 0L && done > 0L) {
                            val targetMs = done * 1000L / limitBps
                            val overdue = targetMs - (System.currentTimeMillis() - throttleStart)
                            if (overdue > 0L) {
                                runCatching { Thread.sleep(minOf(overdue, 2000L)) }
                            }
                        }
                    }
                    when (snapshot.direction) {
                        TransferDirection.DOWNLOAD -> {
                            val target = File(snapshot.localPath)
                            target.parentFile?.mkdirs()
                            val part = File(target.absolutePath + ".part")
                            val existing = if (part.exists()) part.length() else 0L
                            var total = 0L
                            var resumed = false
                            if (existing > 0L) {
                                // Resume a previous interrupted download from the .part file.
                                try {
                                    FileOutputStream(part, true).use { out ->
                                        val received = client.downloadResume(
                                            snapshot.remotePath,
                                            out,
                                            existing
                                        ) { delta ->
                                            progress(existing + delta)
                                        }
                                        total = existing + received
                                        resumed = true
                                    }
                                    updateTask(id) { it.copy(totalBytes = total) }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    resumed = false
                                    runCatching { part.delete() }
                                }
                            }
                            if (!resumed) {
                                total = FileOutputStream(part).use { out ->
                                    client.download(snapshot.remotePath, out, progress)
                                }
                            }
                            if (target.exists()) target.delete()
                            if (!part.renameTo(target)) {
                                throw IllegalStateException(tr("Saving the file to storage failed", "ذخیره فایل روی حافظه ناموفق بود"))
                            }
                            updateTask(id) {
                                it.copy(
                                    status = TransferStatus.DONE,
                                    bytesDone = total,
                                    totalBytes = total,
                                    speedBps = 0L
                                )
                            }
                            notifyCompletedIfNeeded(id, appSettings?.notifyOnComplete == true)
                        }
                        TransferDirection.UPLOAD -> {
                            if (snapshot.isLinkUpload) {
                                var uploaded = 0L
                                val trackProgress: (Long) -> Unit = { done ->
                                    uploaded = done
                                    progress(done)
                                }
                                UrlUploader.open(snapshot.sourceUrl, "DriveB/${BuildConfig.VERSION_NAME}").use { source ->
                                    val dir = snapshot.remoteDir.ifBlank {
                                        RemotePaths.parent(snapshot.remotePath)
                                    }
                                    val finalName = snapshot.requestedName.ifBlank {
                                        source.fileName.ifBlank { UrlUploader.nameFromUrl(snapshot.sourceUrl) }
                                    }.ifBlank { snapshot.displayName }
                                        .ifBlank { "file-${System.currentTimeMillis()}" }
                                    val remotePath = RemotePaths.join(dir, finalName)
                                    val expected = source.contentLength
                                    updateTask(id) {
                                        it.copy(
                                            remotePath = remotePath,
                                            displayName = finalName,
                                            totalBytes = if (expected > 0L) expected else it.totalBytes
                                        )
                                    }
                                    client.upload(remotePath, source.input, expected, trackProgress)
                                }
                                val total = if (uploaded > 0L) uploaded else {
                                    _tasks.value.firstOrNull { it.id == id }?.bytesDone ?: 0L
                                }
                                updateTask(id) {
                                    it.copy(
                                        status = TransferStatus.DONE,
                                        bytesDone = total,
                                        totalBytes = total,
                                        speedBps = 0L
                                    )
                                }
                            } else {
                                val source = File(snapshot.localPath)
                                if (!source.exists()) throw IllegalStateException(tr("Local file not found", "فایل محلی پیدا نشد"))
                                val total = source.length()
                                FileInputStream(source).use { input ->
                                    client.upload(snapshot.remotePath, input, total, progress)
                                }
                                updateTask(id) {
                                    it.copy(
                                        status = TransferStatus.DONE,
                                        bytesDone = total,
                                        totalBytes = total,
                                        speedBps = 0L
                                    )
                                }
                            }
                            notifyCompletedIfNeeded(id, appSettings?.notifyOnComplete == true)
                        }
                    }
                    } finally {
                        if (dedicated != null) {
                            withContext(NonCancellable) {
                                runCatching { dedicated.disconnect() }
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    updateTask(id) { it.copy(status = TransferStatus.CANCELED, speedBps = 0L) }
                    throw e
                } catch (e: Exception) {
                    updateTask(id) {
                        it.copy(
                            status = TransferStatus.FAILED,
                            error = e.message ?: tr("Unknown error", "خطای ناشناخته"),
                            speedBps = 0L
                        )
                    }
                }
            } finally {
                releaseSlot()
            }
        }
        jobs[id] = job
        job.invokeOnCompletion {
            jobs.remove(id)
            afterChange()
        }
        afterChange()
    }

    private fun isOnWifi(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    fun cancel(id: Long) {
        val current = _tasks.value.firstOrNull { it.id == id } ?: return
        if (current.status == TransferStatus.DONE) return
        if (current.status == TransferStatus.RUNNING || current.status == TransferStatus.QUEUED) {
            updateTask(id) { it.copy(status = TransferStatus.CANCELED, speedBps = 0L) }
            jobs.remove(id)?.cancel()
        }
    }

    fun retry(id: Long) {
        val current = _tasks.value.firstOrNull { it.id == id } ?: return
        if (current.status != TransferStatus.FAILED && current.status != TransferStatus.CANCELED) return
        updateTask(id) {
            it.copy(status = TransferStatus.QUEUED, error = null, bytesDone = 0L, speedBps = 0L)
        }
        launchTask(id)
    }

    fun clearFinished() {
        _tasks.update { list ->
            list.filterNot {
                it.status == TransferStatus.DONE ||
                    it.status == TransferStatus.CANCELED ||
                    it.status == TransferStatus.FAILED
            }
        }
        afterChange()
    }

    private fun updateTask(id: Long, transform: (TransferTask) -> TransferTask) {
        _tasks.update { list ->
            list.map { if (it.id == id) transform(it) else it }
        }
        afterChange()
    }

    private fun afterChange() {
        val list = _tasks.value
        val active = list.any { it.status == TransferStatus.QUEUED || it.status == TransferStatus.RUNNING }
        if (active) {
            if (!serviceStarted) {
                serviceStarted = true
                TransferService.start(context)
            }
            runCatching {
                NotificationManagerCompat.from(context).notify(
                    TransferService.NOTIF_ID,
                    buildNotification(list)
                )
            }
        } else if (serviceStarted) {
            serviceStarted = false
            TransferService.stop(context)
        }
    }

    private fun buildNotification(list: List<TransferTask>): Notification {
        val active = list.filter { it.status == TransferStatus.RUNNING || it.status == TransferStatus.QUEUED }
        val first = active.firstOrNull()
        val title = if (active.size > 1) tr("Transferring ${active.size} files", "در حال انتقال ${active.size} فایل") else first?.displayName ?: tr("File transfer", "انتقال فایل")
        val total = active.sumOf { it.totalBytes }
        val done = active.sumOf { it.bytesDone }
        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = NotificationCompat.Builder(context, App.CHANNEL_TRANSFERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(
                first?.let {
                    tr("${it.serverName} • ${Format.size(it.bytesDone)} of ${Format.size(it.totalBytes)}", "${it.serverName} • ${Format.size(it.bytesDone)} از ${Format.size(it.totalBytes)}")
                } ?: tr("Ready", "آماده")
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(contentIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (total > 0L) {
            val progress = ((done * 1000L) / total).toInt().coerceIn(0, 1000)
            builder.setProgress(1000, progress, false)
        } else {
            builder.setProgress(0, 0, true)
        }
        return builder.build()
    }

    private fun notifyCompletedIfNeeded(id: Long, enabled: Boolean) {
        if (!enabled) return
        val task = _tasks.value.firstOrNull { it.id == id } ?: return
        runCatching {
            val contentIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val isDownload = task.direction == TransferDirection.DOWNLOAD
            val text = if (task.isLinkUpload) {
                tr("URL upload finished • ${task.displayName}", "آپلود از لینک کامل شد • ${task.displayName}")
            } else {
                "${task.displayName} • ${task.serverName}"
            }
            val notification = NotificationCompat.Builder(context, App.CHANNEL_COMPLETED)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(if (isDownload) tr("Download complete", "دانلود کامل شد") else tr("Upload complete", "آپلود کامل شد"))
                .setContentText(text)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(contentIntent)
                .build()
            NotificationManagerCompat.from(context).notify(
                COMPLETED_NOTIF_BASE + (task.id % 10000L).toInt(),
                notification
            )
        }
    }

    companion object {
        private const val COMPLETED_NOTIF_BASE = 5000
    }
}
