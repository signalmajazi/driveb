package ir.driveb.app.tools

import ir.driveb.app.App
import ir.driveb.app.data.remote.ConnectionManager
import ir.driveb.app.data.remote.RemoteClient
import ir.driveb.app.data.remote.RemotePaths
import ir.driveb.app.i18n.tr
import ir.driveb.app.model.RemoteFile
import ir.driveb.app.model.ServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FilterOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Backup, two-way sync, auto-upload and server-to-server (FXP style) copy helpers.
 * Everything streams through the existing RemoteClient layer, so it works over
 * FTP/FTPS/SFTP/WebDAV and S3 alike.
 */
object BackupManager {

    data class RemoteTree(
        val files: List<RemoteFile>,
        val truncated: Boolean
    )

    private fun safeName(value: String): String =
        value.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "server" }

    private fun timestamp(): String = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

    /** Recursively lists files below [root]. Bounded by [maxEntries] and depth to stay fast. */
    suspend fun collectRemote(client: RemoteClient, root: String, maxEntries: Int = 3000, maxDepth: Int = 8): RemoteTree {
        val files = ArrayList<RemoteFile>()
        var truncated = false
        val queue = ArrayDeque<Pair<String, Int>>()
        queue.add(root to 0)
        var visited = 0
        while (queue.isNotEmpty() && visited < maxEntries) {
            val (dir, depth) = queue.removeFirst()
            val children = runCatching { client.list(dir) }.getOrElse { emptyList() }
            for (item in children) {
                visited++
                if (visited > maxEntries) {
                    truncated = true
                    break
                }
                if (item.name == "." || item.name == "..") continue
                if (item.isDirectory) {
                    if (depth < maxDepth && !item.isSymlink) queue.add(item.path to depth + 1)
                } else {
                    files.add(item)
                }
            }
        }
        return RemoteTree(files, truncated)
    }

    private fun relative(root: String, path: String): String {
        val r = root.trimEnd('/')
        return if (path.startsWith("$r/")) path.substring(r.length + 1) else path.trimStart('/')
    }

    /** Downloads a whole folder as a ZIP file into the app's Backups folder. */
    suspend fun backupServer(
        server: ServerConfig,
        remotePath: String,
        targetDir: File,
        onProgress: (String) -> Unit = {}
    ): Pair<File, Int> = withContext(Dispatchers.IO) {
        val client = ConnectionManager.openDedicated(server)
        try {
            onProgress(tr("Listing server files...", "در حال فهرست کردن فایل‌های سرور..."))
            val root = RemotePaths.normalize(remotePath.ifBlank { server.initialPath.ifBlank { "/" } })
            val tree = collectRemote(client, root)
            if (tree.files.isEmpty()) {
                throw IllegalStateException(tr("No files found in this folder", "فایلی در این پوشه پیدا نشد"))
            }
            targetDir.mkdirs()
            val label = safeName(server.name.ifBlank { server.host })
            val zipFile = File(targetDir, "backup-$label-${timestamp()}.zip")
            var done = 0
            ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                // Store the folder structure even for empty folders is skipped; files carry their path.
                for (file in tree.files) {
                    done++
                    val rel = relative(root, file.path)
                    onProgress(tr("Downloading $done/${tree.files.size}: $rel", "دانلود ${done} از ${tree.files.size}: $rel"))
                    val entry = ZipEntry(rel).apply {
                        if (file.modifiedAt > 0L) time = file.modifiedAt
                    }
                    val opened = runCatching { zos.putNextEntry(entry) }.isSuccess
                    if (opened) {
                        try {
                            val nonClosing = object : FilterOutputStream(zos) {
                                override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
                                override fun close() { flush() }
                            }
                            client.download(file.path, nonClosing) {}
                        } catch (e: Exception) {
                            // Keep going with the remaining files even if one fails.
                        } finally {
                            runCatching { zos.closeEntry() }
                        }
                    }
                }
            }
            Pair(zipFile, done)
        } finally {
            runCatching { client.disconnect() }
        }
    }

    private fun listLocalTree(root: File, maxEntries: Int = 3000): List<File> {
        val out = ArrayList<File>()
        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(root to 0)
        while (queue.isNotEmpty() && out.size < maxEntries) {
            val (dir, depth) = queue.removeFirst()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (child.name == "." || child.name == "..") continue
                if (child.isDirectory) {
                    if (depth < 8) queue.add(child to depth + 1)
                } else {
                    out.add(child)
                    if (out.size >= maxEntries) break
                }
            }
        }
        return out
    }

    private suspend fun ensureRemoteDir(client: RemoteClient, dir: String) {
        val normalized = RemotePaths.normalize(dir)
        if (normalized == "/") return
        val parts = normalized.trim('/').split('/')
        var current = ""
        for (part in parts) {
            current += "/$part"
            val exists = runCatching { client.exists(current) }.getOrDefault(false)
            if (!exists) runCatching { client.mkdir(current) }
        }
    }

    /** Two-way sync: newer or missing files are copied in both directions. */
    suspend fun twoWaySync(
        server: ServerConfig,
        remotePath: String,
        localPath: String,
        onProgress: (String) -> Unit = {}
    ): String = withContext(Dispatchers.IO) {
        val root = RemotePaths.normalize(remotePath.ifBlank { "/" })
        val localRoot = File(localPath.ifBlank { "." })
        localRoot.mkdirs()
        val client = ConnectionManager.openDedicated(server)
        try {
            onProgress(tr("Scanning server...", "در حال بررسی سرور..."))
            val remoteTree = collectRemote(client, root)
            val remoteMap = remoteTree.files.associateBy { relative(root, it.path) }
            val localFiles = listLocalTree(localRoot)
            val localMap = localFiles.associateBy { it.relativeTo(localRoot).path.replace('\\', '/') }
            var downloaded = 0
            var uploaded = 0
            var skipped = 0
            var failed = 0
            val allKeys = (remoteMap.keys + localMap.keys).distinct()
            var index = 0
            for (key in allKeys) {
                index++
                val remote = remoteMap[key]
                val local = localMap[key]
                onProgress(tr("Syncing $index/${allKeys.size}: $key", "همگام‌سازی ${index} از ${allKeys.size}: $key"))
                try {
                    when {
                        remote != null && (local == null || (remote.modifiedAt > 0 && remote.modifiedAt > local.lastModified() + 2000L)) -> {
                            val target = File(localRoot, key)
                            target.parentFile?.mkdirs()
                            target.outputStream().use { out -> client.download(remote.path, out) {} }
                            if (remote.modifiedAt > 0) target.setLastModified(remote.modifiedAt)
                            downloaded++
                        }
                        local != null && (remote == null || local.lastModified() > remote.modifiedAt + 2000L) -> {
                            val dest = RemotePaths.join(root, key)
                            ensureRemoteDir(client, RemotePaths.parent(dest))
                            FileInputStream(local).use { input ->
                                client.upload(dest, input, local.length()) {}
                            }
                            uploaded++
                        }
                        else -> skipped++
                    }
                } catch (e: Exception) {
                    failed++
                }
            }
            val summary = tr(
                "Downloaded $downloaded, uploaded $uploaded, unchanged $skipped, failed $failed",
                "دانلود $downloaded، آپلود $uploaded، بدون تغییر $skipped، ناموفق $failed"
            )
            if (remoteTree.truncated) summary + tr(" (list truncated)", " (فهرست محدود شد)") else summary
        } finally {
            runCatching { client.disconnect() }
        }
    }

    /** Uploads new/changed files from a local folder to the server. */
    suspend fun autoUpload(
        context: android.content.Context,
        server: ServerConfig,
        config: AutoUploadConfig,
        onProgress: (String) -> Unit = {}
    ): Pair<AutoUploadConfig, String> = withContext(Dispatchers.IO) {
        val localRoot = File(config.localDir)
        if (!localRoot.isDirectory) {
            return@withContext Pair(config, tr("Folder not found: ${config.localDir}", "پوشه پیدا نشد: ${config.localDir}"))
        }
        val remoteRoot = RemotePaths.normalize(config.remoteDir.ifBlank { "/" })
        val client = ConnectionManager.openDedicated(server)
        try {
            val files = listLocalTree(localRoot, 1500)
            val uploadedKeys = config.uploaded.toMutableList()
            var uploadedCount = 0
            var failed = 0
            for (file in files) {
                val rel = file.relativeTo(localRoot).path.replace('\\', '/')
                val key = "$rel|${file.length()}|${file.lastModified()}"
                if (key in uploadedKeys) continue
                onProgress(tr("Uploading $rel", "در حال آپلود $rel"))
                try {
                    val dest = RemotePaths.join(remoteRoot, rel)
                    ensureRemoteDir(client, RemotePaths.parent(dest))
                    FileInputStream(file).use { input ->
                        client.upload(dest, input, file.length()) {}
                    }
                    uploadedKeys.add(key)
                    uploadedCount++
                } catch (e: Exception) {
                    failed++
                }
                if (uploadedKeys.size > 4000) uploadedKeys.removeAt(0)
            }
            val next = config.copy(
                uploaded = uploadedKeys,
                lastRunAt = System.currentTimeMillis(),
                lastResult = tr("$uploadedCount uploaded, $failed failed", "$uploadedCount آپلود، $failed ناموفق")
            )
            Pair(next, next.lastResult)
        } finally {
            runCatching { client.disconnect() }
        }
    }

    /** Copies one remote file directly to another server by streaming through a pipe. */
    suspend fun serverToServer(
        source: ServerConfig,
        sourcePath: String,
        destination: ServerConfig,
        destinationPath: String,
        size: Long,
        onProgress: (String) -> Unit = {}
    ): Unit = withContext(Dispatchers.IO) {
        val src = ConnectionManager.openDedicated(source)
        val dst = ConnectionManager.openDedicated(destination)
        try {
            onProgress(tr("Connecting source...", "اتصال به مبدأ..."))
            ensureRemoteDir(dst, RemotePaths.parent(destinationPath))
            val pipeOut = PipedOutputStream()
            val pipeIn = PipedInputStream(pipeOut, 256 * 1024)
            coroutineScope {
                val producer = launch(Dispatchers.IO) {
                    try {
                        src.download(sourcePath, pipeOut, {})
                    } finally {
                        runCatching { pipeOut.close() }
                    }
                }
                try {
                    dst.upload(destinationPath, pipeIn, size.coerceAtLeast(0L)) { bytes ->
                        onProgress(tr("Copied ${bytes / 1024} KB", "کپی شد ${bytes / 1024} کیلوبایت"))
                    }
                } finally {
                    runCatching { pipeIn.close() }
                }
                producer.join()
            }
        } finally {
            runCatching { src.disconnect() }
            runCatching { dst.disconnect() }
        }
    }
}
