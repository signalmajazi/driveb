package ir.driveb.app.data.remote

import ir.driveb.app.i18n.trNumber
import ir.driveb.app.i18n.tr
import ir.driveb.app.model.ProtocolType
import ir.driveb.app.model.ServerConfig
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** Live stats of a server that currently has an open connection. */
data class ConnectionStats(
    val serverId: Long,
    val connectedAt: Long = System.currentTimeMillis(),
    val pingMs: Long? = null,
    val currentPath: String? = null,
    val info: ServerInfo = ServerInfo(),
    val refreshing: Boolean = false
)

object ConnectionManager {
    private val clients = ConcurrentHashMap<Long, RemoteClient>()
    private val tempCounter = java.util.concurrent.atomic.AtomicLong(-1L)
    private var keyDir: java.io.File = java.io.File(System.getProperty("java.io.tmpdir") ?: "/tmp", "ftpkeys")

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ ->
            // A failed stats refresh must never crash the app.
        }
    )

    private val _stats = MutableStateFlow<Map<Long, ConnectionStats>>(emptyMap())
    /** Connected servers keyed by server id; drives the "connected server" card on the home screen. */
    val stats: StateFlow<Map<Long, ConnectionStats>> = _stats.asStateFlow()

    fun init(cacheDir: java.io.File) {
        keyDir = java.io.File(cacheDir, "ftpkeys")
    }

    private fun create(config: ServerConfig): RemoteClient =
        when (config.protocol) {
            ProtocolType.FTP, ProtocolType.FTPS -> FtpRemoteClient(config)
            ProtocolType.SFTP -> SftpRemoteClient(config, keyDir)
            ProtocolType.WEBDAV -> WebDavRemoteClient(config)
            ProtocolType.S3 -> S3RemoteClient(config)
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
        if (config.id != 0L) {
            serverConfigs[config.id] = config
            _stats.update {
                it + (config.id to ConnectionStats(serverId = config.id, refreshing = true))
            }
            scope.launch { collectStats(config, client) }
        }
        return client
    }

    /**
     * Opens a fresh, independent connection for a single transfer so parallel
     * uploads/downloads don't queue behind the shared browsing connection.
     * Falls back to the shared connection when the server rejects extra logins.
     */
    suspend fun openDedicated(config: ServerConfig): RemoteClient {
        val client = create(config)
        try {
            client.connect()
        } catch (e: Exception) {
            runCatching { client.disconnect() }
            throw e
        }
        return client
    }

    private suspend fun collectStats(config: ServerConfig, client: RemoteClient) {
        val started = System.currentTimeMillis()
        val dir = runCatching { withContext(Dispatchers.IO) { client.currentDir() } }.getOrNull()
        val ping = (System.currentTimeMillis() - started).takeIf { it in 0..60_000 }
        val info = runCatching { withContext(Dispatchers.IO) { client.serverInfo() } }.getOrDefault(ServerInfo())
        val connectedNow = clients[config.id] === client && client.isConnected()
        if (!connectedNow) {
            if (clients[config.id] !== client) {
                _stats.update { it - config.id }
            }
            return
        }
        _stats.update { map ->
            val current = map[config.id] ?: return@update map
            map + (config.id to current.copy(
                pingMs = ping,
                currentPath = dir,
                info = info,
                refreshing = false
            ))
        }
    }

    /** Re-measures ping, current directory and server details for a connected server. */
    fun refreshStats(serverId: Long) {
        val client = clients[serverId]
        val config = serverConfigs[serverId]
        if (client == null || config == null || !client.isConnected()) {
            _stats.update { it - serverId }
            return
        }
        _stats.update { map ->
            val current = map[serverId] ?: return@update map
            map + (serverId to current.copy(refreshing = true))
        }
        scope.launch { collectStats(config, client) }
    }

    private val serverConfigs = ConcurrentHashMap<Long, ServerConfig>()

    suspend fun disconnect(serverId: Long) {
        serverConfigs.remove(serverId)
        val existing = clients.remove(serverId)
        _stats.update { it - serverId }
        existing?.let { runCatching { it.disconnect() } }
    }

    suspend fun disconnectAll() {
        val all = clients.values.toList()
        clients.clear()
        serverConfigs.clear()
        _stats.value = emptyMap()
        all.forEach { runCatching { it.disconnect() } }
    }

    suspend fun test(config: ServerConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val client = create(config)
            try {
                client.connect()
                val dir = runCatching { client.currentDir() }.getOrDefault("/")
                val entries = runCatching { client.list(dir) }.getOrNull()
                val countInfo = entries?.let { " • ${trNumber(it.size)} ${tr("items", "مورد")}" } ?: ""
                tr("Connection successful ✓ ($dir$countInfo)", "اتصال موفق بود ✓ ($dir$countInfo)")
            } finally {
                runCatching { client.disconnect() }
            }
        }
    }
}
