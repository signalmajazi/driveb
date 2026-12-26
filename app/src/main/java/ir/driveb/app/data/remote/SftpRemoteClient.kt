package ir.driveb.app.data.remote

import ir.driveb.app.i18n.tr
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpATTRS
import com.jcraft.jsch.SftpProgressMonitor
import ir.driveb.app.model.RemoteFile
import ir.driveb.app.model.ServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.Properties

class SftpRemoteClient(
    private val config: ServerConfig,
    private val keyDir: File
) : RemoteClient {

    private val mutex = Mutex()
    private var session: Session? = null
    private var channel: ChannelSftp? = null
    private var keyFile: File? = null
    private val knownDirs = HashSet<String>()

    override fun isConnected(): Boolean =
        session?.isConnected == true && channel?.isConnected == true

    private suspend fun <T> locked(block: () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock { block() }
    }

    private fun requireChannel(): ChannelSftp =
        channel?.takeIf { it.isConnected } ?: throw IllegalStateException(tr("Not connected to the server", "اتصال به سرور برقرار نیست"))

    override suspend fun connect() = locked {
        disconnectInternal()
        val jsch = JSch()
        val keyText = config.privateKey.trim()
        if (keyText.isNotEmpty()) {
            keyDir.mkdirs()
            val file = File(keyDir, "key_${System.nanoTime()}.pem")
            file.writeText(keyText)
            runCatching { file.setReadable(false, false); file.setReadable(true, true); file.setWritable(false, false) }
            val passphrase = if (config.keyPassphrase.isNotEmpty()) config.keyPassphrase else null
            jsch.addIdentity(file.absolutePath, passphrase)
            keyFile = file
        }
        val newSession = jsch.getSession(config.username, config.host, config.port)
        if (config.password.isNotEmpty() && keyText.isEmpty()) {
            newSession.setPassword(config.password)
        }
        val props = Properties()
        props["StrictHostKeyChecking"] = "no"
        props["PreferredAuthentications"] = if (keyText.isNotEmpty()) {
            "publickey,password,keyboard-interactive"
        } else {
            "password,keyboard-interactive"
        }
        newSession.setConfig(props)
        newSession.timeout = 20000
        newSession.connect(15000)
        val newChannel = newSession.openChannel("sftp") as ChannelSftp
        newChannel.connect(15000)
        val startPath = config.initialPath.ifBlank { "/" }
        runCatching { newChannel.cd(startPath) }
        knownDirs.clear()
        session = newSession
        channel = newChannel
    }

    private fun disconnectInternal() {
        val ch = channel
        val se = session
        channel = null
        session = null
        runCatching { ch?.disconnect() }
        runCatching { se?.disconnect() }
        runCatching { keyFile?.delete() }
        keyFile = null
    }

    override suspend fun disconnect() = locked { disconnectInternal() }

    private fun attrsToRemote(path: String, name: String, attrs: SftpATTRS): RemoteFile {
        val permissions = attrs.getPermissionsString()
        return RemoteFile(
            name = name,
            path = RemotePaths.join(path, name),
            isDirectory = attrs.isDir,
            size = attrs.size,
            modifiedAt = attrs.mTime.toLong() * 1000L,
            permissions = permissions.take(10),
            isSymlink = attrs.isLink
        )
    }

    override suspend fun list(path: String): List<RemoteFile> = locked {
        val ch = requireChannel()
        val dir = path.ifBlank { "/" }
        val raw = ch.ls(dir)
        val entries = ArrayList<ChannelSftp.LsEntry>()
        for (item in raw) {
            val entry = item as? ChannelSftp.LsEntry ?: continue
            if (entry.filename != "." && entry.filename != "..") entries.add(entry)
        }
        entries.map { attrsToRemote(dir, it.filename, it.attrs) }
    }

    override suspend fun exists(path: String): Boolean = locked {
        val ch = requireChannel()
        try {
            ch.stat(path)
            true
        } catch (e: Exception) {
            false
        }
    }

    override suspend fun mkdir(path: String) = locked {
        val ch = requireChannel()
        val parts = path.trim('/').split('/')
        var current = ""
        for (part in parts) {
            if (part.isEmpty()) continue
            current = "$current/$part"
            val exists = try {
                ch.stat(current).isDir
            } catch (e: Exception) {
                false
            }
            if (!exists) runCatching { ch.mkdir(current) }
        }
    }

    override suspend fun delete(path: String) = locked {
        val ch = requireChannel()
        deleteRecursive(ch, path)
    }

    private fun deleteRecursive(ch: ChannelSftp, path: String) {
        val attrs = try {
            ch.stat(path)
        } catch (e: Exception) {
            null
        }
        if (attrs != null && attrs.isDir && !attrs.isLink) {
            val children = ArrayList<ChannelSftp.LsEntry>()
            for (item in ch.ls(path)) {
                val entry = item as? ChannelSftp.LsEntry ?: continue
                if (entry.filename != "." && entry.filename != "..") children.add(entry)
            }
            for (child in children) {
                deleteRecursive(ch, RemotePaths.join(path, child.filename))
            }
            ch.rmdir(path)
        } else {
            ch.rm(path)
        }
    }

    override suspend fun rename(oldPath: String, newPath: String) = locked {
        val ch = requireChannel()
        ch.rename(oldPath, newPath)
    }

    override suspend fun chmod(path: String, mode: String) = locked {
        val ch = requireChannel()
        val parsed = mode.trim().toInt(8)
        ch.chmod(parsed, path)
    }

    override suspend fun download(
        path: String,
        out: OutputStream,
        onProgress: (Long) -> Unit
    ): Long = locked {
        val ch = requireChannel()
        val input = ch.get(path)
        input.use { FtpRemoteClient.copyWithProgress(it, out, onProgress) }
    }

    override suspend fun downloadResume(
        path: String,
        out: OutputStream,
        offset: Long,
        onProgress: (Long) -> Unit
    ): Long = locked {
        val ch = requireChannel()
        val input = ch.get(path, null, offset)
        input.use { FtpRemoteClient.copyWithProgress(it, out, onProgress) }
    }

    override suspend fun upload(
        path: String,
        input: InputStream,
        size: Long,
        onProgress: (Long) -> Unit
    ) = locked {
        val ch = requireChannel()
        ensureParentDirs(ch, RemotePaths.parent(path))
        val monitor = object : SftpProgressMonitor {
            private var total = 0L
            override fun init(op: Int, src: String?, dest: String?, max: Long) {}
            override fun count(count: Long): Boolean {
                total += count
                onProgress(total)
                return true
            }

            override fun end() {}
        }
        // A large buffered wrapper keeps JSch's internal reads fed with fewer syscalls.
        java.io.BufferedInputStream(input, FtpRemoteClient.COPY_BUFFER_SIZE).use { buffered ->
            ch.put(buffered, path, monitor, ChannelSftp.OVERWRITE)
        }
    }

    private fun ensureParentDirs(ch: ChannelSftp, dir: String) {
        if (dir.isBlank() || dir == "/") return
        val parts = dir.trim('/').split('/')
        var current = ""
        for (part in parts) {
            if (part.isEmpty()) continue
            current = "$current/$part"
            if (current in knownDirs) continue
            val exists = try {
                ch.stat(current).isDir
            } catch (e: Exception) {
                false
            }
            if (!exists) runCatching { ch.mkdir(current) }
            knownDirs.add(current)
        }
    }

    override suspend fun currentDir(): String = locked {
        val ch = requireChannel()
        ch.pwd()
    }

    override suspend fun serverInfo(): ServerInfo = locked {
        val version = runCatching { session?.serverVersion }.getOrNull()
            ?.removePrefix("SSH-2.0-")?.removePrefix("SSH-1.99-")?.trim()
            ?.takeIf { it.isNotBlank() }
        val storage = runCatching { readStorageViaDf() }.getOrNull()
        ServerInfo(
            software = version,
            security = "SSH / SFTP",
            features = listOf(tr("Full channel encryption", "رمزنگاری کامل کانال"), "SFTP"),
            storageTotal = storage?.first,
            storageFree = storage?.second
        )
    }

    /**
     * Runs `df -kP` over an SSH exec channel to read filesystem size and free space.
     * Returns (totalBytes, freeBytes) or null when the server does not allow exec or df.
     */
    private fun readStorageViaDf(): Pair<Long, Long>? {
        val activeSession = session?.takeIf { it.isConnected } ?: return null
        val path = config.initialPath.ifBlank { "/" }.replace("'", "'\\''")
        val exec = activeSession.openChannel("exec") as? ChannelExec ?: return null
        try {
            exec.setCommand("df -kP '$path' 2>/dev/null || df -kP /")
            val input = exec.inputStream
            exec.connect(5000)
            val text = input.bufferedReader().use { it.readText() }
            val line = text.lineSequence()
                .map { it.trim() }
                .lastOrNull { it.isNotEmpty() && !it.startsWith("Filesystem") }
                ?: return null
            val tokens = line.split(Regex("\\s+"))
            if (tokens.size < 4) return null
            val totalKb = tokens[1].toLongOrNull() ?: return null
            val availKb = tokens[3].toLongOrNull() ?: return null
            if (totalKb <= 0L) return null
            return (totalKb * 1024L) to (availKb.coerceAtLeast(0L) * 1024L)
        } finally {
            runCatching { exec.disconnect() }
        }
    }

    override suspend fun readText(path: String, maxBytes: Int): String = locked {
        val ch = requireChannel()
        val input = ch.get(path)
        val out = ByteArrayOutputStream()
        input.use { stream ->
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (total < maxBytes) {
                val read = stream.read(buffer)
                if (read < 0) break
                val allowed = minOf(read, maxBytes - total)
                out.write(buffer, 0, allowed)
                total += allowed
            }
        }
        String(out.toByteArray(), Charsets.UTF_8)
    }

    override suspend fun writeText(path: String, text: String) = locked {
        val ch = requireChannel()
        ensureParentDirs(ch, RemotePaths.parent(path))
        ch.put(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)), path, ChannelSftp.OVERWRITE)
    }
}
