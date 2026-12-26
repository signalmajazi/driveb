package ir.driveb.app.tools

import android.content.Context
import ir.driveb.app.App
import ir.driveb.app.data.remote.ConnectionManager
import ir.driveb.app.data.remote.RemotePaths
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * Loopback HTTP server that streams remote media (video/audio) to the local player
 * without downloading the whole file first. Each stream has an unguessable token and
 * is served on 127.0.0.1 only. Range requests are supported by skipping bytes.
 */
object StreamProxy {
    private data class Spec(val serverId: Long, val path: String, val size: Long, val mime: String)

    private var app: App? = null
    private var serverSocket: ServerSocket? = null
    private val specs = ConcurrentHashMap<String, Spec>()
    private val random = java.security.SecureRandom()

    @Synchronized
    fun init(context: Context) {
        if (app == null) {
            app = context.applicationContext as App
        }
        if (serverSocket == null || serverSocket?.isClosed != false) {
            runCatching {
                val socket = ServerSocket(0, 8, java.net.InetAddress.getByName("127.0.0.1"))
                serverSocket = socket
                val thread = Thread {
                    while (!socket.isClosed) {
                        val client = runCatching { socket.accept() }.getOrNull() ?: break
                        Thread { runBlocking { runCatching { handle(client) } }; runCatching { client.close() } }.start()
                    }
                }
                thread.isDaemon = true
                thread.name = "driveb-stream-proxy"
                thread.start()
            }
        }
    }

    fun register(context: Context, serverId: Long, path: String, name: String, size: Long): String? {
        init(context)
        val port = serverSocket?.localPort ?: return null
        val bytes = ByteArray(16).also { random.nextBytes(it) }
        val token = bytes.joinToString("") { "%02x".format(it) }
        specs[token] = Spec(serverId, path, size, mimeOf(name))
        return "http://127.0.0.1:$port/s/$token"
    }

    fun release(context: Context, url: String?) {
        val token = url?.substringAfterLast('/') ?: return
        specs.remove(token)
    }

    fun releaseAll() {
        specs.clear()
    }

    private fun mimeOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "3gp" -> "video/3gpp"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            "flac" -> "audio/flac"
            else -> "application/octet-stream"
        }
    }

    private suspend fun handle(socket: Socket) {
        val input = socket.getInputStream().bufferedReader(Charsets.UTF_8)
        val requestLine = input.readLine() ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) return
        val method = parts[0].uppercase()
        val target = parts[1]
        var rangeHeader: String? = null
        while (true) {
            val line = input.readLine() ?: break
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx > 0) {
                val key = line.substring(0, idx).trim().lowercase()
                val value = line.substring(idx + 1).trim()
                if (key == "range") rangeHeader = value
            }
        }
        val out = socket.getOutputStream()
        val token = target.substringAfterLast('/').substringBefore('?')
        val spec = specs[token]
        if (spec == null) {
            out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
            return
        }
        val total = spec.size
        var start = 0L
        var end = if (total > 0) total - 1 else -1L
        var partial = false
        if (rangeHeader != null && total > 0) {
            val m = Regex("bytes=(\\d*)-(\\d*)").find(rangeHeader)
            if (m != null) {
                val s = m.groupValues[1].toLongOrNull()
                val e = m.groupValues[2].toLongOrNull()
                if (s != null) {
                    start = s.coerceIn(0, total - 1)
                    end = (e ?: (total - 1)).coerceIn(start, total - 1)
                    partial = true
                } else if (e != null) {
                    start = (total - e).coerceAtLeast(0)
                    end = total - 1
                    partial = true
                }
            }
        }
        val length = if (total > 0) (end - start + 1) else -1L
        val header = StringBuilder()
        header.append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
        header.append("Content-Type: ${spec.mime}\r\n")
        header.append("Accept-Ranges: bytes\r\n")
        if (length >= 0) header.append("Content-Length: $length\r\n")
        if (partial) header.append("Content-Range: bytes $start-$end/$total\r\n")
        header.append("Cache-Control: no-store\r\n")
        header.append("Connection: close\r\n\r\n")
        out.write(header.toString().toByteArray(Charsets.US_ASCII))
        out.flush()
        if (method == "HEAD") return
        val appRef = app ?: return
        val config = appRef.serverRepository.get(spec.serverId) ?: return
        val client = ConnectionManager.openDedicated(config)
        try {
            val limited = LimitedOutputStream(out, skip = start, limit = if (length >= 0) length else Long.MAX_VALUE)
            client.download(spec.path, limited, {})
            runCatching { limited.flush() }
        } catch (e: Exception) {
            // Player closed the connection or download finished at the requested range.
        } finally {
            runCatching { client.disconnect() }
        }
    }

    /** Drops the first [skip] bytes, writes at most [limit] bytes, then aborts the source stream. */
    private class LimitedOutputStream(
        private val target: OutputStream,
        private var skip: Long,
        private var limit: Long
    ) : OutputStream() {
        private var done = false

        override fun write(b: Int) {
            write(byteArrayOf(b.toByte()), 0, 1)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (done) throw IOException("stream finished")
            var offset = off
            var length = len
            if (skip > 0) {
                val drop = minOf(skip, length.toLong()).toInt()
                skip -= drop
                offset += drop
                length -= drop
                if (length <= 0) return
            }
            if (limit <= 0) {
                done = true
                throw IOException("range finished")
            }
            val writeLen = minOf(limit, length.toLong()).toInt()
            target.write(b, offset, writeLen)
            limit -= writeLen
            if (limit <= 0) {
                done = true
                target.flush()
                throw IOException("range finished")
            }
        }

        override fun flush() {
            runCatching { target.flush() }
        }

        override fun close() {
            // The socket is closed by the caller.
        }
    }

    fun normalizeDir(path: String): String = RemotePaths.normalize(path.ifBlank { "/" })
}
