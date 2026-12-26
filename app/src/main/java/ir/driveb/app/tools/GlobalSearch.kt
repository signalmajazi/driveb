package ir.driveb.app.tools

import ir.driveb.app.App
import ir.driveb.app.data.remote.ConnectionManager
import ir.driveb.app.data.remote.RemotePaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class GlobalHit(
    val serverId: Long,
    val serverName: String,
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long
)

data class GlobalSearchResult(
    val hits: List<GlobalHit> = emptyList(),
    val errors: List<String> = emptyList()
)

/** Searches file names across every saved server (bounded breadth-first walk). */
object GlobalSearch {
    suspend fun search(
        app: App,
        query: String,
        onProgress: (String) -> Unit = {}
    ): GlobalSearchResult = withContext(Dispatchers.IO) {
        val needle = query.trim()
        if (needle.isEmpty()) return@withContext GlobalSearchResult()
        val servers = runCatching { app.serverRepository.exportAll() }.getOrDefault(emptyList())
        val hits = ArrayList<GlobalHit>()
        val errors = ArrayList<String>()
        for (server in servers) {
            val label = server.name.ifBlank { server.host }
            onProgress(label)
            try {
                val client = ConnectionManager.getClient(server)
                val root = RemotePaths.normalize(server.initialPath.ifBlank { "/" })
                val queue = ArrayDeque<Pair<String, Int>>()
                queue.add(root to 0)
                var visited = 0
                val maxNodes = 600
                while (queue.isNotEmpty() && visited < maxNodes) {
                    val (dir, depth) = queue.removeFirst()
                    val items = try {
                        client.list(dir)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        continue
                    }
                    for (item in items) {
                        visited++
                        if (visited > maxNodes) break
                        if (item.name == "." || item.name == "..") continue
                        if (item.name.contains(needle, ignoreCase = true)) {
                            hits.add(GlobalHit(server.id, label, item.path, item.name, item.isDirectory, item.size))
                            if (hits.size >= 400) break
                        }
                        if (item.isDirectory && depth < 5 && !item.isSymlink) queue.add(item.path to depth + 1)
                    }
                    if (hits.size >= 400) break
                }
            } catch (e: Exception) {
                errors.add("$label: ${e.message ?: e.javaClass.simpleName}")
            }
        }
        GlobalSearchResult(hits, errors)
    }
}
