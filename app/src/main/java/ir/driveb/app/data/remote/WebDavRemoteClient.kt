package ir.driveb.app.data.remote

import ir.driveb.app.i18n.tr
import android.util.Base64
import android.util.Xml
import ir.driveb.app.model.RemoteFile
import ir.driveb.app.model.ServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * WebDAV client over HTTP/HTTPS (Basic auth). Supports PROPFIND listing,
 * recursive DELETE, MOVE, MKCOL, PUT/GET and Range-based resume.
 */
class WebDavRemoteClient(private val config: ServerConfig) : RemoteClient {

    private val mutex = Mutex()
    @Volatile
    private var connected = false

    private val scheme: String get() = if (config.implicitTls) "https" else "http"
    private val baseUrl: String get() = "$scheme://${config.host}:${config.port}"

    private suspend fun <T> locked(block: () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock { block() }
    }

    private fun requireConnected() {
        if (!connected) throw IllegalStateException(tr("Not connected to the server", "اتصال به سرور برقرار نیست"))
    }

    private fun encodePath(path: String): String {
        val clean = path.ifBlank { "/" }
        return clean.split('/').joinToString("/") { segment ->
            URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }.ifEmpty { "/" }
    }

    private fun open(
        method: String,
        path: String,
        depth: String? = null,
        destination: String? = null
    ): HttpURLConnection {
        val url = URL(baseUrl + encodePath(path))
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 15000
        conn.readTimeout = 60000
        conn.instanceFollowRedirects = true
        conn.useCaches = false
        if (config.username.isNotEmpty() || config.password.isNotEmpty()) {
            val token = Base64.encodeToString(
                "${config.username}:${config.password}".toByteArray(Charsets.UTF_8),
                Base64.NO_WRAP
            )
            conn.setRequestProperty("Authorization", "Basic $token")
        }
        conn.setRequestProperty("User-Agent", "DriveB")
        if (depth != null) conn.setRequestProperty("Depth", depth)
        if (destination != null) conn.setRequestProperty("Destination", destination)
        return conn
    }

    private fun errorMessage(code: Int): String = when (code) {
        401, 403 -> tr("Wrong username or password, or access denied (code $code)", "نام کاربری یا رمز عبور اشتباه است یا دسترسی رد شد (کد $code)")
        404 -> tr("Path not found (code 404)", "مسیر پیدا نشد (کد 404)")
        405 -> tr("This operation is not supported by the WebDAV server (code 405)", "این عملیات توسط سرور WebDAV پشتیبانی نمی‌شود (کد 405)")
        409 -> tr("Destination folder does not exist (code 409)", "پوشه مقصد وجود ندارد (کد 409)")
        507 -> tr("Not enough server space (code 507)", "فضای سرور کافی نیست (کد 507)")
        else -> tr("WebDAV server error (code $code)", "خطای سرور WebDAV (کد $code)")
    }

    private fun sendPropfindBody(conn: HttpURLConnection) {
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/xml; charset=utf-8")
        conn.outputStream.use { it.write(PROPFIND_BODY.toByteArray(Charsets.UTF_8)) }
    }

    override fun isConnected(): Boolean = connected

    override suspend fun connect() = locked {
        if (config.host.isBlank()) throw IllegalStateException(tr("Server address is empty", "آدرس سرور خالی است"))
        val startPath = config.initialPath.ifBlank { "/" }
        val conn = open("PROPFIND", startPath, depth = "0")
        try {
            sendPropfindBody(conn)
            val code = conn.responseCode
            if (code == 207 || code == 200) {
                connected = true
            } else {
                connected = false
                throw IllegalStateException(errorMessage(code))
            }
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun disconnect() = locked { connected = false }

    override suspend fun list(path: String): List<RemoteFile> = locked {
        requireConnected()
        val dir = path.ifBlank { "/" }
        val conn = open("PROPFIND", dir, depth = "1")
        try {
            sendPropfindBody(conn)
            val code = conn.responseCode
            if (code != 207 && code != 200) throw IllegalStateException(errorMessage(code))
            val xml = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            parseList(xml, dir)
        } finally {
            conn.disconnect()
        }
    }

    private fun parseList(xml: String, requestedDir: String): List<RemoteFile> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(xml.reader())
        val result = ArrayList<RemoteFile>()
        var inResponse = false
        var href: String? = null
        var isCollection = false
        var size = 0L
        var modified = 0L
        var currentTag = ""
        val requestedNorm = RemotePaths.normalize(requestedDir).trimEnd('/')
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name.substringAfter(':')
                    currentTag = name
                    if (name == "response") {
                        inResponse = true
                        href = null
                        isCollection = false
                        size = 0L
                        modified = 0L
                    } else if (name == "collection" && inResponse) {
                        isCollection = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inResponse) {
                        val text = parser.text?.trim().orEmpty()
                        when (currentTag) {
                            "href" -> if (href == null) href = text
                            "getcontentlength" -> size = text.toLongOrNull() ?: 0L
                            "getlastmodified" -> modified = parseHttpDate(text)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val name = parser.name.substringAfter(':')
                    if (name == "response" && inResponse) {
                        inResponse = false
                        val rawHref = href
                        if (!rawHref.isNullOrBlank()) {
                            val normalized = RemotePaths.normalize(decodeHref(rawHref))
                            if (normalized.trimEnd('/') != requestedNorm && normalized != "/") {
                                val fileName = normalized.substringAfterLast('/')
                                if (fileName.isNotEmpty()) {
                                    result.add(
                                        RemoteFile(
                                            name = fileName,
                                            path = if (isCollection) {
                                                normalized.trimEnd('/').ifEmpty { "/" }
                                            } else normalized,
                                            isDirectory = isCollection,
                                            size = if (isCollection) 0L else size,
                                            modifiedAt = modified
                                        )
                                    )
                                }
                            }
                        }
                    }
                    currentTag = ""
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun decodeHref(href: String): String {
        val rawPath = if (href.startsWith("http://", true) || href.startsWith("https://", true)) {
            runCatching { URL(href).path }.getOrNull() ?: href
        } else {
            href
        }
        return runCatching { URLDecoder.decode(rawPath, "UTF-8") }.getOrDefault(rawPath)
    }

    private fun parseHttpDate(value: String): Long {
        return runCatching {
            val format = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US)
            format.timeZone = TimeZone.getTimeZone("GMT")
            format.parse(value)?.time ?: 0L
        }.getOrDefault(0L)
    }

    override suspend fun exists(path: String): Boolean = locked {
        val conn = open("PROPFIND", path, depth = "0")
        try {
            sendPropfindBody(conn)
            val code = conn.responseCode
            code == 207 || code == 200
        } catch (e: Exception) {
            false
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun mkdir(path: String) = locked {
        requireConnected()
        val dirPath = if (path.endsWith("/")) path else "$path/"
        val conn = open("MKCOL", dirPath)
        try {
            val code = conn.responseCode
            if (code != 201 && code != 200 && code != 405) throw IllegalStateException(errorMessage(code))
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun delete(path: String) = locked {
        requireConnected()
        val conn = open("DELETE", path)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException(errorMessage(code))
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun rename(oldPath: String, newPath: String) = locked {
        requireConnected()
        val conn = open("MOVE", oldPath, destination = baseUrl + encodePath(newPath))
        conn.setRequestProperty("Overwrite", "T")
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException(errorMessage(code))
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun chmod(path: String, mode: String) {
        throw UnsupportedOperationException(tr("Changing permissions is not supported on WebDAV", "تغییر دسترسی روی WebDAV پشتیبانی نمی‌شود"))
    }

    override suspend fun download(
        path: String,
        out: OutputStream,
        onProgress: (Long) -> Unit
    ): Long = locked {
        requireConnected()
        val conn = open("GET", path)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException(errorMessage(code))
            conn.inputStream.use { FtpRemoteClient.copyWithProgress(it, out, onProgress) }
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun downloadResume(
        path: String,
        out: OutputStream,
        offset: Long,
        onProgress: (Long) -> Unit
    ): Long = locked {
        requireConnected()
        val conn = open("GET", path)
        conn.setRequestProperty("Range", "bytes=$offset-")
        try {
            val code = conn.responseCode
            if (code == 206) {
                conn.inputStream.use { FtpRemoteClient.copyWithProgress(it, out, onProgress) }
            } else if (code == 200) {
                throw ResumeNotSupportedException()
            } else {
                throw IllegalStateException(errorMessage(code))
            }
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun upload(
        path: String,
        input: InputStream,
        size: Long,
        onProgress: (Long) -> Unit
    ) = locked {
        requireConnected()
        val conn = open("PUT", path)
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/octet-stream")
        if (size >= 0L) conn.setFixedLengthStreamingMode(size)
        try {
            conn.outputStream.use { out -> FtpRemoteClient.copyWithProgress(input, out, onProgress) }
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException(errorMessage(code))
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun currentDir(): String = config.initialPath.ifBlank { "/" }

    override suspend fun serverInfo(): ServerInfo = locked {
        requireConnected()
        val headers = runCatching {
            val conn = open("OPTIONS", config.initialPath.ifBlank { "/" })
            try {
                conn.requestMethod = "OPTIONS"
                conn.connect()
                val server = conn.getHeaderField("Server")?.trim()?.takeIf { it.isNotBlank() }
                val dav = conn.getHeaderField("DAV")?.trim()?.takeIf { it.isNotBlank() }
                server to dav
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
        val storage = runCatching { quota() }.getOrNull()
        ServerInfo(
            software = headers?.first,
            security = if (scheme == "https") "HTTPS / WebDAV" else "HTTP / WebDAV",
            features = buildList {
                if (headers?.second != null) add("DAV: ${headers.second}")
                add(if (scheme == "https") "TLS" else tr("Unencrypted", "بدون رمزنگاری"))
            },
            storageTotal = storage?.first,
            storageFree = storage?.second
        )
    }

    /** Reads RFC 4331 quota properties (quota-used-bytes / quota-available-bytes) on the root folder. */
    private fun quota(): Pair<Long, Long>? {
        val conn = open("PROPFIND", config.initialPath.ifBlank { "/" }, depth = "0")
        try {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/xml; charset=utf-8")
            conn.outputStream.use { it.write(QUOTA_PROPFIND_BODY.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code != 207 && code != 200) return null
            val xml = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            var used: Long? = null
            var available: Long? = null
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(xml.reader())
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name.substringAfter(':')) {
                        "quota-used-bytes" -> parser.nextText().trim().toLongOrNull()?.let { used = it }
                        "quota-available-bytes" -> parser.nextText().trim().toLongOrNull()?.let { available = it }
                    }
                }
                event = parser.next()
            }
            val u = used ?: return null
            val a = available ?: return null
            if (a < 0L || u < 0L) return null
            // Some servers report an enormous sentinel (≈ 2^63) when quota is not enforced.
            if (a > 1024L * 1024L * 1024L * 1024L) return null
            return (u + a) to a
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun readText(path: String, maxBytes: Int): String = locked {
        requireConnected()
        val conn = open("GET", path)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException(errorMessage(code))
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                var total = 0
                while (total < maxBytes) {
                    val allowed = minOf(chunk.size, maxBytes - total)
                    val read = input.read(chunk, 0, allowed)
                    if (read < 0) break
                    out.write(chunk, 0, read)
                    total += read
                }
                String(out.toByteArray(), Charsets.UTF_8)
            }
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun writeText(path: String, text: String) = locked {
        requireConnected()
        val conn = open("PUT", path)
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "text/plain; charset=utf-8")
        try {
            conn.outputStream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException(errorMessage(code))
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val QUOTA_PROPFIND_BODY =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                "<d:propfind xmlns:d=\"DAV:\"><d:prop>" +
                "<d:quota-used-bytes/><d:quota-available-bytes/>" +
                "</d:prop></d:propfind>"

        private const val PROPFIND_BODY =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                "<d:propfind xmlns:d=\"DAV:\"><d:prop>" +
                "<d:resourcetype/><d:getcontentlength/><d:getlastmodified/>" +
                "</d:prop></d:propfind>"
    }
}
