package ir.driveb.app.util

import ir.driveb.app.model.ProtocolType
import ir.driveb.app.model.ServerConfig
import java.io.File
import java.io.InputStream
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Builds public download links for remote files. The link is based on the
 * server's optional [ServerConfig.publicBaseUrl] (for example
 * https://example.com or https://example.com/files). When it is empty we fall
 * back to a sensible default for the protocol (WebDAV URL, or https://host)
 * so "copy link" always gives something useful.
 */
object PublicLinks {

    fun baseUrl(server: ServerConfig): String {
        val manual = server.publicBaseUrl.trim().trimEnd('/')
        if (manual.isNotEmpty()) {
            return if (manual.startsWith("http://", true) || manual.startsWith("https://", true)) {
                manual
            } else {
                "https://$manual"
            }
        }
        if (server.protocol == ProtocolType.WEBDAV) {
            val scheme = if (server.implicitTls) "https" else "http"
            val defaultPort = if (scheme == "https") 443 else 80
            val portPart = if (server.port == defaultPort || server.port <= 0) "" else ":${server.port}"
            return "$scheme://${server.host}$portPart"
        }
        return "https://${server.host}"
    }

    fun urlFor(server: ServerConfig, remotePath: String): String {
        val base = baseUrl(server)
        val encoded = remotePath
            .split('/')
            .filter { it.isNotEmpty() && it != "." }
            .joinToString("/") { encodeSegment(it) }
        return if (encoded.isEmpty()) base else "$base/$encoded"
    }

    private fun encodeSegment(segment: String): String =
        URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
}

object HashUtil {

    fun sha256(file: File): String =
        file.inputStream().buffered().use { sha256(it, file.length()) { } }

    fun sha256(input: InputStream, size: Long, onProgress: (Long) -> Unit = {}): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
            total += read
            onProgress(total)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
