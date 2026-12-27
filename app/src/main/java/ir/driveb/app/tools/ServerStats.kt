package ir.driveb.app.tools

import android.content.Context
import ir.driveb.app.model.ServerConfig
import ir.driveb.app.vps.SshManager
import ir.driveb.app.vps.VpsCommands
import ir.driveb.app.vps.VpsOverview

/**
 * Fetches a compact resource snapshot of an SSH server and stores it in [ToolSettings].
 * Shared by the health dashboard, the resource alert worker and the home-screen widget.
 */
object ServerStats {

    fun fromOverview(server: ServerConfig, o: VpsOverview, updatedAt: Long = System.currentTimeMillis()): ServerStatsSnapshot =
        ServerStatsSnapshot(
            serverId = server.id,
            serverName = server.name.ifBlank { server.host },
            updatedAt = updatedAt,
            hostname = o.hostname,
            osName = o.osName,
            kernel = o.kernel,
            cpuPercent = o.cpuPercent,
            cpuCores = o.cpuCores,
            memTotalKb = o.memTotalKb,
            memUsedKb = o.memUsedKb,
            diskTotalKb = o.diskTotalKb,
            diskUsedKb = o.diskUsedKb,
            load1 = o.load1,
            uptimeSeconds = o.uptimeSeconds,
            rxBytes = o.rxBytes,
            txBytes = o.txBytes
        )

    /** Runs the SSH overview command and stores the result. Never throws. */
    suspend fun refresh(context: Context, server: ServerConfig, timeoutMs: Int = 20_000): ServerStatsSnapshot {
        val now = System.currentTimeMillis()
        val snapshot = runCatching {
            val result = SshManager.exec(server, VpsCommands.OVERVIEW, timeoutMs)
            if (result.error != null && result.output.isBlank()) {
                return@runCatching failure(context, server, result.error ?: "", now)
            }
            val overview = runCatching { VpsCommands.parseOverview(result.output) }.getOrNull()
                ?: return@runCatching failure(context, server, "", now)
            fromOverview(server, overview, now)
        }.getOrElse { failure(context, server, it.message.orEmpty(), now) }
        ToolSettings.saveStats(context, snapshot)
        return snapshot
    }

    private fun failure(context: Context, server: ServerConfig, error: String, now: Long): ServerStatsSnapshot {
        val previous = runCatching { ToolSettings.statsFor(context, server.id) }.getOrNull()
        return if (previous != null) {
            previous.copy(serverName = server.name.ifBlank { server.host }, updatedAt = now, error = error.ifBlank { "SSH" })
        } else {
            ServerStatsSnapshot(
                serverId = server.id,
                serverName = server.name.ifBlank { server.host },
                updatedAt = now,
                error = error.ifBlank { "SSH" }
            )
        }
    }

    /** Parses the two-sample network counters used by the live network tab. */
    fun netTotal(interfaces: List<ir.driveb.app.vps.VpsNetInterface>): Pair<Long, Long> {
        var rx = 0L
        var tx = 0L
        for (i in interfaces) {
            if (i.name == "lo") continue
            rx += i.rxBytes
            tx += i.txBytes
        }
        return rx to tx
    }
}
