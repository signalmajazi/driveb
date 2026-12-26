package ir.driveb.app.data.remote

import ir.driveb.app.i18n.tr
import ir.driveb.app.model.ProtocolType
import ir.driveb.app.model.RemoteFile
import ir.driveb.app.model.ServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPFile
import org.apache.commons.net.ftp.FTPFileFilter
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

class FtpRemoteClient(private val config: ServerConfig) : RemoteClient {

    private val mutex = Mutex()
    private var client: FTPClient? = null
    /** Server's welcome line (usually contains the FTP server software name). */
    private var greeting: String? = null
    /** Directories already created/verified on this connection, avoids an extra LIST per upload. */
    private val knownDirs = HashSet<String>()

    private fun isTls(): Boolean = config.protocol == ProtocolType.FTPS

    override fun isConnected(): Boolean = client?.isConnected == true

    private suspend fun <T> locked(block: () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock { block() }
    }

    private fun requireClient(): FTPClient =
        client?.takeIf { it.isConnected } ?: throw IllegalStateException(tr("Not connected to the server", "اتصال به سرور برقرار نیست"))

    override suspend fun connect() = locked {
        disconnectInternal()
        val ftp: FTPClient = if (isTls()) {
            FTPSClient("TLS", config.implicitTls)
        } else {
            FTPClient()
        }
        ftp.connectTimeout = 15000
        ftp.defaultTimeout = 15000
        ftp.controlEncoding = "UTF-8"
        ftp.connect(config.host, config.port)
        greeting = runCatching {
            ftp.replyStrings?.joinToString(" ")?.trim()?.removePrefix("220")?.trim()
        }.getOrNull()?.takeIf { it.isNotBlank() }
        if (!FTPReply.isPositiveCompletion(ftp.replyCode)) {
            val code = ftp.replyCode
            runCatching { ftp.disconnect() }
            throw IllegalStateException(tr("The server rejected the connection (code $code)", "سرور اتصال را رد کرد (کد $code)"))
        }
        val loggedIn = ftp.login(config.username, config.password)
        if (!loggedIn) {
            val code = ftp.replyCode
            runCatching { ftp.logout(); ftp.disconnect() }
            throw IllegalStateException(tr("Wrong username or password (code $code)", "نام کاربری یا رمز عبور اشتباه است (کد $code)"))
        }
        if (isTls()) {
            val ftps = ftp as FTPSClient
            runCatching { ftps.execPBSZ(0L) }
            runCatching { ftps.execPROT("P") }
            // Do not fail hard if server does not support PBSZ/PROT in implicit mode.
        }
        ftp.setFileType(FTP.BINARY_FILE_TYPE)
        ftp.setDataTimeout(60000)
        // Larger TCP buffers + keep-alive give noticeably higher throughput on long transfers.
        runCatching { ftp.setSendDataSocketBufferSize(512 * 1024) }
        runCatching { ftp.setReceiveBufferSize(512 * 1024) }
        runCatching { ftp.setControlKeepAliveTimeout(java.time.Duration.ofSeconds(20)) }
        knownDirs.clear()
        if (config.passive) ftp.enterLocalPassiveMode() else ftp.enterLocalActiveMode()
        val startPath = config.initialPath.ifBlank { "/" }
        runCatching { ftp.changeWorkingDirectory(startPath) }
        client = ftp
    }

    private fun disconnectInternal() {
        val ftp = client
        client = null
        greeting = null
        if (ftp != null) {
            runCatching { if (ftp.isConnected) { ftp.logout() } }
            runCatching { if (ftp.isConnected) ftp.disconnect() }
        }
    }

    override suspend fun disconnect() = locked { disconnectInternal() }

    override suspend fun list(path: String): List<RemoteFile> = locked {
        val ftp = requireClient()
        val filter = FTPFileFilter { f -> f.name != "." && f.name != ".." }
        val entries: Array<FTPFile>? = ftp.listFiles(path.ifBlank { "/" }, filter)
        if (entries == null) {
            if (!FTPReply.isPositiveCompletion(ftp.replyCode)) {
                throw IllegalStateException(tr("Reading the folder failed (code ${ftp.replyCode})", "خواندن پوشه ناموفق بود (کد ${ftp.replyCode})"))
            }
            return@locked emptyList()
        }
        entries
            .filter { it.name != "." && it.name != ".." }
            .map { f ->
                RemoteFile(
                    name = f.name,
                    path = RemotePaths.join(path, f.name),
                    isDirectory = f.isDirectory,
                    size = if (f.isDirectory) 0L else f.size,
                    modifiedAt = f.timestamp?.timeInMillis ?: 0L,
                    permissions = f.rawListing?.take(10)?.takeIf { it.length == 10 },
                    isSymlink = f.isSymbolicLink
                )
            }
    }

    override suspend fun exists(path: String): Boolean = locked {
        val ftp = requireClient()
        val parent = RemotePaths.parent(path)
        val name = RemotePaths.name(path)
        runCatching {
            ftp.listFiles(parent.ifBlank { "/" }, FTPFileFilter { it.name == name })?.isNotEmpty() == true
        }.getOrDefault(false)
    }

    override suspend fun mkdir(path: String) = locked {
        val ftp = requireClient()
        if (!ftp.makeDirectory(path)) {
            throw IllegalStateException(tr("Creating the folder failed (code ${ftp.replyCode})", "ساخت پوشه ناموفق بود (کد ${ftp.replyCode})"))
        }
    }

    override suspend fun delete(path: String) = locked {
        val ftp = requireClient()
        deleteRecursiveInternal(ftp, path)
    }

    private fun deleteRecursiveInternal(ftp: FTPClient, path: String) {
        val children = ftp.listFiles(path, FTPFileFilter { it.name != "." && it.name != ".." })
        if (children != null && children.isNotEmpty()) {
            for (child in children) {
                val childPath = RemotePaths.join(path, child.name)
                if (child.isDirectory && !child.isSymbolicLink) {
                    deleteRecursiveInternal(ftp, childPath)
                } else {
                    ftp.deleteFile(childPath)
                }
            }
            if (!ftp.removeDirectory(path)) {
                throw IllegalStateException(tr("Deleting the folder failed: ${RemotePaths.name(path)}", "حذف پوشه ناموفق بود: ${RemotePaths.name(path)}"))
            }
        } else {
            if (!ftp.deleteFile(path)) {
                if (!ftp.removeDirectory(path)) {
                    throw IllegalStateException(tr("Deleting the file failed: ${RemotePaths.name(path)}", "حذف فایل ناموفق بود: ${RemotePaths.name(path)}"))
                }
            }
        }
    }

    override suspend fun rename(oldPath: String, newPath: String) = locked {
        val ftp = requireClient()
        if (!ftp.rename(oldPath, newPath)) {
            throw IllegalStateException(tr("Renaming failed (code ${ftp.replyCode})", "تغییر نام ناموفق بود (کد ${ftp.replyCode})"))
        }
    }

    override suspend fun chmod(path: String, mode: String) = locked {
        val ftp = requireClient()
        val reply = ftp.sendCommand("SITE CHMOD", "$mode $path")
        if (!FTPReply.isPositiveCompletion(reply)) {
            throw IllegalStateException(tr("Changing permissions is not supported (code $reply)", "تغییر دسترسی‌ها پشتیبانی نمی‌شود (کد $reply)"))
        }
    }

    override suspend fun download(
        path: String,
        out: OutputStream,
        onProgress: (Long) -> Unit
    ): Long = locked {
        val ftp = requireClient()
        val input = ftp.retrieveFileStream(path)
            ?: throw IllegalStateException(tr("Download failed (code ${ftp.replyCode})", "دانلود ناموفق بود (کد ${ftp.replyCode})"))
        val total = input.use { copyWithProgress(it, out, onProgress) }
        runCatching { ftp.completePendingCommand() }
        total
    }

    override suspend fun downloadResume(
        path: String,
        out: OutputStream,
        offset: Long,
        onProgress: (Long) -> Unit
    ): Long = locked {
        val ftp = requireClient()
        val resumed = offset > 0L
        if (resumed) ftp.setRestartOffset(offset)
        val input = try {
            ftp.retrieveFileStream(path)
        } catch (e: Exception) {
            ftp.setRestartOffset(0L)
            throw if (resumed) ResumeNotSupportedException() else e
        }
        if (input == null) {
            ftp.setRestartOffset(0L)
            if (resumed) throw ResumeNotSupportedException()
            throw IllegalStateException(tr("Download failed (code ${ftp.replyCode})", "دانلود ناموفق بود (کد ${ftp.replyCode})"))
        }
        val total = input.use { copyWithProgress(it, out, onProgress) }
        runCatching { ftp.completePendingCommand() }
        ftp.setRestartOffset(0L)
        total
    }

    override suspend fun upload(
        path: String,
        input: InputStream,
        size: Long,
        onProgress: (Long) -> Unit
    ) = locked {
        val ftp = requireClient()
        ensureParentDirs(ftp, RemotePaths.parent(path))
        val output = ftp.storeFileStream(path)
            ?: throw IllegalStateException(tr("Upload failed (code ${ftp.replyCode})", "آپلود ناموفق بود (کد ${ftp.replyCode})"))
        // Buffer in large chunks so fewer small writes hit the socket.
        BufferedOutputStream(output, COPY_BUFFER_SIZE).use { copyWithProgress(input, it, onProgress) }
        val done = runCatching { ftp.completePendingCommand() }.getOrDefault(false)
        if (!done) {
            throw IllegalStateException(tr("Upload did not complete (code ${ftp.replyCode})", "آپلود کامل نشد (کد ${ftp.replyCode})"))
        }
    }

    private fun ensureParentDirs(ftp: FTPClient, dir: String) {
        if (dir.isBlank() || dir == "/") return
        val parts = dir.trim('/').split('/')
        var current = ""
        for (part in parts) {
            current = "$current/$part"
            if (current in knownDirs) continue
            // MKD directly: servers answer 550 when the folder already exists, which is fine.
            // This avoids one LIST round-trip per path segment on every upload.
            runCatching { ftp.makeDirectory(current) }
            knownDirs.add(current)
        }
    }

    override suspend fun currentDir(): String = locked {
        val ftp = requireClient()
        runCatching { ftp.printWorkingDirectory() }.getOrNull()?.takeIf { it.isNotBlank() } ?: "/"
    }

    override suspend fun serverInfo(): ServerInfo = locked {
        val ftp = requireClient()
        val syst = runCatching {
            if (FTPReply.isPositiveCompletion(ftp.sendCommand("SYST"))) {
                ftp.replyString.trim().removePrefix("215").trim().takeIf { it.isNotBlank() }
            } else null
        }.getOrNull()
        val features = runCatching {
            if (FTPReply.isPositiveCompletion(ftp.sendCommand("FEAT"))) {
                ftp.replyStrings
                    ?.map { line -> line.trim().substringBefore(' ') }
                    ?.filter { token -> token.isNotBlank() && !token.startsWith("211") && !token.startsWith("200") }
                    ?.distinct()
                    ?: emptyList()
            } else emptyList()
        }.getOrNull().orEmpty()
        val storage = readQuota(ftp)
        ServerInfo(
            software = greeting,
            operatingSystem = syst,
            security = if (isTls()) {
                if (config.implicitTls) "FTPS (Implicit TLS)" else "FTPS (TLS)"
            } else tr("FTP (unencrypted)", "FTP (بدون رمزنگاری)"),
            features = features.take(6),
            storageTotal = storage?.first,
            storageFree = storage?.second
        )
    }

    /**
     * Best-effort filesystem quota for FTP servers. Many servers (ProFTPD, Pure-FTPd, …)
     * answer "SITE DF" with a df-like table; when unsupported this simply returns null.
     */
    private fun readQuota(ftp: FTPClient): Pair<Long, Long>? {
        val df = runCatching {
            if (FTPReply.isPositiveCompletion(ftp.sendCommand("SITE", "DF"))) {
                parseDfReply(ftp.replyStrings.orEmpty())
            } else null
        }.getOrNull()
        if (df != null) return df
        return runCatching {
            if (FTPReply.isPositiveCompletion(ftp.sendCommand("AVBL"))) {
                val text = ftp.replyString.orEmpty()
                val avail = Regex("\\d{4,}").find(text)?.value?.toLongOrNull()
                if (avail != null && avail > 0L) null else null
            } else null
        }.getOrNull()
    }

    private fun parseDfReply(lines: Array<out String>): Pair<Long, Long>? {
        var blocks: Long? = null
        var avail: Long? = null
        var unit = 1024L
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.contains("1K-blocks", true) || line.contains("blocks", true)) {
                if (line.contains("1M", true)) unit = 1024L * 1024L
                continue
            }
            val tokens = line.split(Regex("\\s+"))
            if (tokens.size >= 4) {
                val nums = tokens.drop(1).mapNotNull { it.toLongOrNull() }
                if (nums.size >= 3 && tokens.any { it.endsWith("%") }) {
                    blocks = nums[0]
                    avail = nums[2]
                }
            }
        }
        val b = blocks ?: return null
        val a = avail ?: return null
        if (b <= 0L) return null
        return (b * unit) to (a.coerceAtLeast(0L) * unit)
    }

    override suspend fun readText(path: String, maxBytes: Int): String = locked {
        val ftp = requireClient()
        val input = ftp.retrieveFileStream(path)
            ?: throw IllegalStateException(tr("Reading the file failed (code ${ftp.replyCode})", "خواندن فایل ناموفق بود (کد ${ftp.replyCode})"))
        val buffer = ByteArrayOutputStream()
        input.use { stream ->
            val chunk = ByteArray(16 * 1024)
            var total = 0
            while (total < maxBytes) {
                val read = stream.read(chunk)
                if (read < 0) break
                val allowed = minOf(read, maxBytes - total)
                buffer.write(chunk, 0, allowed)
                total += allowed
            }
        }
        runCatching { ftp.completePendingCommand() }
        String(buffer.toByteArray(), Charsets.UTF_8)
    }

    override suspend fun writeText(path: String, text: String) = locked {
        val ftp = requireClient()
        ensureParentDirs(ftp, RemotePaths.parent(path))
        val bytes = text.toByteArray(Charsets.UTF_8)
        val output = ftp.storeFileStream(path)
            ?: throw IllegalStateException(tr("Saving the file failed (code ${ftp.replyCode})", "ذخیره فایل ناموفق بود (کد ${ftp.replyCode})"))
        output.use { it.write(bytes) }
        val done = runCatching { ftp.completePendingCommand() }.getOrDefault(false)
        if (!done) throw IllegalStateException(tr("Saving the file did not complete", "ذخیره فایل کامل نشد"))
    }

    companion object {
        const val COPY_BUFFER_SIZE = 256 * 1024

        fun copyWithProgress(input: InputStream, output: OutputStream, onProgress: (Long) -> Unit): Long {
            val buffer = ByteArray(COPY_BUFFER_SIZE)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
                total += read
                onProgress(total)
            }
            output.flush()
            return total
        }
    }
}
