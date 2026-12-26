package ir.driveb.app.data.remote

import ir.driveb.app.i18n.tr
import ir.driveb.app.model.RemoteFile
import java.io.InputStream
import java.io.OutputStream

object RemotePaths {
    fun join(parent: String, name: String): String {
        if (parent.isBlank() || parent == "/") return "/$name"
        return parent.trimEnd('/') + "/" + name
    }

    fun parent(path: String): String {
        val p = path.trimEnd('/')
        if (p.isEmpty() || p == "/") return "/"
        val idx = p.lastIndexOf('/')
        return if (idx <= 0) "/" else p.substring(0, idx)
    }

    fun name(path: String): String {
        val p = path.trimEnd('/')
        if (p.isEmpty()) return "/"
        return p.substringAfterLast('/')
    }

    fun normalize(path: String): String {
        val replaced = path.replace('\\', '/')
        val parts = ArrayList<String>()
        for (part in replaced.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
                else -> parts.add(part)
            }
        }
        return "/" + parts.joinToString("/")
    }
}

class ResumeNotSupportedException : Exception(tr("Resuming downloads is not supported", "ادامه دانلود پشتیبانی نمی‌شود"))

/** Extra details reported by the remote server, shown in the connected-server stats card. */
data class ServerInfo(
    val software: String? = null,
    val operatingSystem: String? = null,
    val security: String? = null,
    val features: List<String> = emptyList(),
    /** Total capacity of the server filesystem in bytes, when the server reports it. */
    val storageTotal: Long? = null,
    /** Free/available capacity of the server filesystem in bytes, when reported. */
    val storageFree: Long? = null
) {
    val storageUsed: Long?
        get() {
            val total = storageTotal ?: return null
            val free = storageFree ?: return null
            return (total - free).coerceAtLeast(0L)
        }
}

interface RemoteClient {
    fun isConnected(): Boolean
    suspend fun connect()
    suspend fun disconnect()
    suspend fun list(path: String): List<RemoteFile>
    suspend fun exists(path: String): Boolean
    suspend fun mkdir(path: String)
    suspend fun delete(path: String)
    suspend fun rename(oldPath: String, newPath: String)
    suspend fun chmod(path: String, mode: String)
    suspend fun download(path: String, out: OutputStream, onProgress: (Long) -> Unit): Long
    /**
     * Continues a previous download from [offset]. [onProgress] reports bytes
     * received in this call (not including [offset]). Throws
     * [ResumeNotSupportedException] when the server cannot continue.
     */
    suspend fun downloadResume(
        path: String,
        out: OutputStream,
        offset: Long,
        onProgress: (Long) -> Unit
    ): Long = throw ResumeNotSupportedException()
    suspend fun upload(path: String, input: InputStream, size: Long, onProgress: (Long) -> Unit)
    suspend fun currentDir(): String
    /** Software / OS / security details of the connected server (best effort). */
    suspend fun serverInfo(): ServerInfo = ServerInfo()
    suspend fun readText(path: String, maxBytes: Int = 512 * 1024): String
    suspend fun writeText(path: String, text: String)
}
