package ir.driveb.app.data.remote

import ir.driveb.app.model.ProtocolType
import ir.driveb.app.model.ServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

object ConnectionManager {
    private val clients = ConcurrentHashMap<Long, RemoteClient>()
    private val tempCounter = java.util.concurrent.atomic.AtomicLong(-1L)
    private var keyDir: java.io.File = java.io.File(System.getProperty("java.io.tmpdir") ?: "/tmp", "ftpkeys")

    fun init(cacheDir: java.io.File) {
        keyDir = java.io.File(cacheDir, "ftpkeys")
    }

    private fun create(config: ServerConfig): RemoteClient =
        when (config.protocol) {
            ProtocolType.FTP, ProtocolType.FTPS -> FtpRemoteClient(config)
            ProtocolType.SFTP -> SftpRemoteClient(config, keyDir)
            ProtocolType.WEBDAV -> WebDavRemoteClient(config)
        }

    suspend fun getClient(config: ServerConfig): RemoteClient {
        val key = if (config.id != 0L) config.id else Long.MIN_VALUE
        val existing = clients[key]
        if (existing != null && existing.isConnected()) return existing
        existing?.let { runCatching { it.disconnect() } }
        val client = create(config)
        try {
            client.connect()
        } catch (e: Exception) {
            runCatching { client.disconnect() }
            throw e
        }
        clients[key] = client
        return client
    }

    suspend fun disconnect(serverId: Long) {
        val existing = clients.remove(serverId)
        existing?.let { runCatching { it.disconnect() } }
    }

    suspend fun disconnectAll() {
        val all = clients.values.toList()
        clients.clear()
        all.forEach { runCatching { it.disconnect() } }
    }

    suspend fun test(config: ServerConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val client = create(config)
            try {
                client.connect()
                val dir = runCatching { client.currentDir() }.getOrDefault("/")
                val entries = runCatching { client.list(dir) }.getOrNull()
                val countInfo = entries?.let { " • ${it.size} مورد" } ?: ""
                "اتصال موفق بود ✓ ($dir$countInfo)"
            } finally {
                runCatching { client.disconnect() }
            }
        }
    }
}
