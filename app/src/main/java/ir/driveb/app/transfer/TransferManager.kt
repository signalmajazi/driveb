package ir.driveb.app.transfer

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ir.driveb.app.App
import ir.driveb.app.MainActivity
import ir.driveb.app.R
import ir.driveb.app.data.ServerRepository
import ir.driveb.app.data.remote.ConnectionManager
import ir.driveb.app.data.remote.RemotePaths
import ir.driveb.app.model.ServerConfig
import ir.driveb.app.util.Format
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class TransferManager(
    private val context: Context,
    private val repo: ServerRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _tasks = MutableStateFlow<List<TransferTask>>(emptyList())
    val tasks: StateFlow<List<TransferTask>> = _tasks.asStateFlow()

    private val jobs = ConcurrentHashMap<Long, Job>()
    private val nextId = AtomicLong(1L)
    private val semaphore = Semaphore(4)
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

    private fun launchTask(id: Long) {
        if (jobs[id]?.isActive == true) return
        val job = scope.launch {
            semaphore.withPermit {
                val snapshot = _tasks.value.firstOrNull { it.id == id } ?: return@withPermit
                if (snapshot.status != TransferStatus.QUEUED && snapshot.status != TransferStatus.FAILED) {
                    return@withPermit
                }
                updateTask(id) {
                    it.copy(status = TransferStatus.RUNNING, error = null, bytesDone = 0L, speedBps = 0L)
                }
                try {
                    val server = repo.get(snapshot.serverId)
                        ?: throw IllegalStateException("سرور پیدا نشد")
                    // Each transfer prefers its own connection so several uploads run in
                    // parallel instead of waiting on the shared browsing connection.
                    val dedicated = runCatching { ConnectionManager.openDedicated(server) }.getOrNull()
                    val client = dedicated ?: ConnectionManager.getClient(server)
                    try {
                    var lastTime = System.currentTimeMillis()
                    var lastBytes = 0L
                    val limitKbps = runCatching {
                        (context.applicationContext as? App)?.settingsRepository?.current()?.speedLimitKbps ?: 0
                    }.getOrDefault(0)
                    val limitBps = limitKbps.toLong() * 1024L
                    val throttleStart = System.currentTimeMillis()
                    val progress: (Long) -> Unit = { done ->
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
                                throw IllegalStateException("ذخیره فایل روی حافظه ناموفق بود")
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
                        TransferDirection.UPLOAD -> {
                            val source = File(snapshot.localPath)
                            if (!source.exists()) throw IllegalStateException("فایل محلی پیدا نشد")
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
                            error = e.message ?: "خطای ناشناخته",
                            speedBps = 0L
                        )
                    }
                }
            }
        }
        jobs[id] = job
        job.invokeOnCompletion {
            jobs.remove(id)
            afterChange()
        }
        afterChange()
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
        val title = if (active.size > 1) "در حال انتقال ${active.size} فایل" else first?.displayName ?: "انتقال فایل"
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
                    "${it.serverName} • ${Format.size(it.bytesDone)} از ${Format.size(it.totalBytes)}"
                } ?: "آماده"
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
}
