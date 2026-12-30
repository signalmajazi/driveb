package ir.driveb.app.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.URL
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class HttpProbeResult(
    val status: Int = 0,
    val finalUrl: String = "",
    val headers: String = "",
    val latencyMs: Long = 0L,
    val error: String? = null
)

data class CertInfo(
    val subject: String,
    val issuer: String,
    val expiresAt: Long,
    val daysLeft: Long
)

data class ProbeResult(
    val ok: Boolean,
    val status: Int,
    val latencyMs: Long,
    val error: String,
    val certExpiresAt: Long,
    /** True when the probe never reached the site because the device network/DNS failed. */
    val networkError: Boolean = false
)

data class SiteReport(
    val ok: Boolean = false,
    val status: Int = 0,
    val finalUrl: String = "",
    val totalMs: Long = 0L,
    val redirects: List<String> = emptyList(),
    val title: String = "",
    val platform: String = "",
    val server: String = "",
    val contentType: String = "",
    val contentLength: Long = -1L,
    val gzip: Boolean = false,
    val certDaysLeft: Long? = null,
    val certIssuer: String = "",
    val certExpiresAt: Long = 0L,
    val headers: Map<String, String> = emptyMap(),
    val missingHeaders: List<String> = emptyList(),
    val error: String? = null
)

/** Network diagnostics and monitor probing helpers (runs blocking IO on Dispatchers.IO). */
object NetTools {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun clamp(text: String, max: Int = 8000): String =
        if (text.length > max) text.take(max) + "\n…" else text

    suspend fun dnsLookup(host: String): String = withContext(Dispatchers.IO) {
        val clean = host.trim().removePrefix("http://").removePrefix("https://").substringBefore('/')
        if (clean.isEmpty()) return@withContext "—"
        runCatching {
            val addresses = InetAddress.getAllByName(clean)
            val sb = StringBuilder()
            sb.appendLine("Host: $clean")
            addresses.distinctBy { it.hostAddress }.forEach { addr ->
                val type = if (addr.hostAddress?.contains(':') == true) "AAAA" else "A"
                sb.appendLine("$type  ${addr.hostAddress}")
            }
            runCatching { sb.appendLine("Canonical: ${addresses.first().canonicalHostName}") }
            sb.toString().trim()
        }.getOrElse { "DNS error: ${it.message ?: it.javaClass.simpleName}" }
    }

    suspend fun ping(host: String, count: Int = 4): String = withContext(Dispatchers.IO) {
        val clean = host.trim().removePrefix("http://").removePrefix("https://").substringBefore('/').substringBefore(':')
        if (clean.isEmpty()) return@withContext "—"
        runCatching {
            val process = ProcessBuilder("/system/bin/ping", "-c", count.toString(), "-W", "4", clean)
                .redirectErrorStream(true)
                .start()
            val text = process.inputStream.bufferedReader().use { it.readText() }
            process.waitFor()
            clamp(text.trim().ifEmpty { "No reply" })
        }.getOrElse { "Ping error: ${it.message ?: it.javaClass.simpleName}" }
    }

    suspend fun httpProbe(rawUrl: String): HttpProbeResult = withContext(Dispatchers.IO) {
        val url = normalizeUrl(rawUrl)
        if (url.isEmpty()) return@withContext HttpProbeResult(error = "Invalid URL")
        val started = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 15000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", "DriveB/1.6 (Android)")
                setRequestProperty("Accept", "*/*")
            }
            val status = conn.responseCode
            val headers = buildString {
                appendLine("URL: ${conn.url}")
                appendLine("Status: $status ${conn.responseMessage ?: ""}")
                appendLine("Content-Type: ${conn.contentType ?: "—"}")
                appendLine("Content-Length: ${conn.contentLengthLong}")
                appendLine("Server: ${conn.getHeaderField("Server") ?: "—"}")
                appendLine("Location: ${conn.getHeaderField("Location") ?: "—"}")
                appendLine("Strict-Transport-Security: ${conn.getHeaderField("Strict-Transport-Security") ?: "—"}")
                appendLine("X-Powered-By: ${conn.getHeaderField("X-Powered-By") ?: "—"}")
                appendLine("Cache-Control: ${conn.getHeaderField("Cache-Control") ?: "—"}")
            }
            val elapsed = System.currentTimeMillis() - started
            HttpProbeResult(status = status, finalUrl = conn.url.toString(), headers = headers.trim(), latencyMs = elapsed)
        } catch (e: Exception) {
            HttpProbeResult(error = e.message ?: e.javaClass.simpleName, latencyMs = System.currentTimeMillis() - started)
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    fun normalizeUrl(raw: String): String {
        val value = raw.trim()
        if (value.isEmpty()) return ""
        return if (value.startsWith("http://", true) || value.startsWith("https://", true)) value else "https://$value"
    }

    suspend fun whois(domain: String): String = withContext(Dispatchers.IO) {
        val clean = domain.trim().removePrefix("http://").removePrefix("https://").substringBefore('/').substringBefore(':')
        if (clean.isEmpty()) return@withContext "—"
        runCatching {
            val first = queryWhois("whois.iana.org", clean)
            val referral = first.lineSequence()
                .firstOrNull { it.lowercase().startsWith("refer:") }
                ?.substringAfter(":")?.trim().orEmpty()
            val body = if (referral.isNotEmpty()) queryWhois(referral, clean) else first
            clamp(body.trim().ifEmpty { first.trim() }, 12000)
        }.getOrElse { "WHOIS error: ${it.message ?: it.javaClass.simpleName}" }
    }

    private fun queryWhois(server: String, query: String): String {
        Socket().use { socket ->
            socket.connect(java.net.InetSocketAddress(server, 43), 8000)
            socket.soTimeout = 8000
            socket.getOutputStream().apply {
                write((query + "\r\n").toByteArray(Charsets.UTF_8))
                flush()
            }
            return socket.getInputStream().bufferedReader(Charsets.UTF_8).use { reader ->
                val sb = StringBuilder()
                var line: String? = reader.readLine()
                var lines = 0
                while (line != null && lines < 800) {
                    sb.appendLine(line)
                    line = reader.readLine()
                    lines++
                }
                sb.toString()
            }
        }
    }

    suspend fun ipInfo(ip: String): String = withContext(Dispatchers.IO) {
        val target = ip.trim().ifEmpty { "" }
        try {
            val url = URL("https://ipwho.is/$target")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 12000
                readTimeout = 12000
                setRequestProperty("User-Agent", "DriveB/1.6")
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val obj = json.parseToJsonElement(text).jsonObject
            if (obj["success"]?.let { (it as? JsonPrimitive)?.content } == "false") {
                return@withContext "IP lookup failed: " + (obj["message"]?.let { (it as? JsonPrimitive)?.content } ?: "unknown")
            }
            val sb = StringBuilder()
            fun field(label: String, key: String) {
                val v = (obj[key] as? JsonPrimitive)?.content
                if (!v.isNullOrBlank()) sb.appendLine("$label: $v")
            }
            field("IP", "ip")
            field("Type", "type")
            field("Continent", "continent")
            field("Country", "country")
            field("Region", "region")
            field("City", "city")
            field("Postal", "postal")
            field("Timezone", "timezone")
            obj["connection"]?.let { connObj ->
                runCatching {
                    val c = connObj.jsonObject
                    (c["asn"] as? JsonPrimitive)?.content?.let { sb.appendLine("ASN: $it") }
                    (c["org"] as? JsonPrimitive)?.content?.let { sb.appendLine("Org: $it") }
                    (c["isp"] as? JsonPrimitive)?.content?.let { sb.appendLine("ISP: $it") }
                    (c["domain"] as? JsonPrimitive)?.content?.let { sb.appendLine("Domain: $it") }
                }
            }
            sb.toString().trim().ifEmpty { "No details returned" }
        } catch (e: Exception) {
            "IP lookup error: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    // ---------- TLS certificate / monitor probe ----------

    private fun trustAllFactory(): SSLSocketFactory {
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        val context = SSLContext.getInstance("TLS")
        context.init(null, trustAll, null)
        return context.socketFactory
    }

    /** Reads the TLS certificate from a host, even when it is expired or self-signed. */
    suspend fun certificate(host: String, port: Int = 443): CertInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val clean = host.trim().removePrefix("http://").removePrefix("https://").substringBefore('/').substringBefore(':')
            if (clean.isEmpty()) return@runCatching null
            val factory = trustAllFactory()
            (factory.createSocket() as SSLSocket).use { socket ->
                socket.connect(java.net.InetSocketAddress(clean, port), 10000)
                socket.soTimeout = 10000
                socket.startHandshake()
                val cert = socket.session.peerCertificates.firstOrNull() as? X509Certificate ?: return@runCatching null
                val expires = cert.notAfter.time
                val days = ((expires - System.currentTimeMillis()) / 86_400_000L)
                CertInfo(
                    subject = cert.subjectDN.name,
                    issuer = cert.issuerDN.name,
                    expiresAt = expires,
                    daysLeft = days
                )
            }
        }.getOrNull()
    }

    /** One probe used by the uptime/SSL monitor: HTTP(S) status + TLS expiry. */
    suspend fun probe(rawUrl: String): ProbeResult = withContext(Dispatchers.IO) {
        val url = normalizeUrl(rawUrl)
        if (url.isEmpty()) return@withContext ProbeResult(false, 0, 0, "Invalid URL", 0)
        val started = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 15000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", "DriveB-Monitor/1.6")
                setRequestProperty("Cache-Control", "no-cache")
            }
            val status = conn.responseCode
            val elapsed = System.currentTimeMillis() - started
            var certExpires = 0L
            val https = conn as? HttpsURLConnection
            if (https != null) {
                runCatching {
                    val cert = https.serverCertificates?.firstOrNull() as? X509Certificate
                    if (cert != null) certExpires = cert.notAfter.time
                }
            }
            val ok = status in 200..399
            ProbeResult(ok, status, elapsed, if (ok) "" else "HTTP $status", certExpires)
        } catch (e: Exception) {
            ProbeResult(
                false,
                0,
                System.currentTimeMillis() - started,
                e.message ?: e.javaClass.simpleName,
                0,
                networkError = isNetworkFailure(e)
            )
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /**
     * True when the exception is caused by the device's own network or DNS resolver
     * (for example "Unable to resolve host ... No address associated with hostname"),
     * not by the website. Such failures must never be reported as the site being down.
     */
    fun isNetworkFailure(e: Throwable): Boolean {
        if (e is java.net.UnknownHostException || e is java.net.NoRouteToHostException) return true
        val msg = e.message.orEmpty().lowercase(Locale.US)
        return msg.contains("unable to resolve host") ||
            msg.contains("no address associated with hostname") ||
            msg.contains("unknownhost") ||
            msg.contains("failed to resolve") ||
            msg.contains("network is unreachable") ||
            msg.contains("no route to host")
    }

    fun formatCertDate(millis: Long): String =
        if (millis <= 0L) "—" else SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(millis))

    private val SECURITY_HEADERS = listOf(
        "Strict-Transport-Security",
        "Content-Security-Policy",
        "X-Frame-Options",
        "X-Content-Type-Options",
        "Referrer-Policy",
        "Permissions-Policy"
    )

    /**
     * Full website health report: HTTP status, timing, redirect chain, page title,
     * detected platform, TLS expiry, compression and missing security headers.
     */
    suspend fun siteReport(rawUrl: String): SiteReport = withContext(Dispatchers.IO) {
        var current = normalizeUrl(rawUrl)
        if (current.isEmpty()) return@withContext SiteReport(error = "Invalid URL")
        val started = System.currentTimeMillis()
        val redirects = mutableListOf<String>()
        var conn: HttpURLConnection? = null
        try {
            var hops = 0
            var status = 0
            while (hops < 6) {
                conn?.disconnect()
                val opened = (URL(current).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 15000
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "DriveB/1.7 (Android)")
                    setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
                    setRequestProperty("Accept-Encoding", "gzip")
                }
                conn = opened
                status = opened.responseCode
                if (status in 300..399 && hops < 5) {
                    val location = opened.getHeaderField("Location")
                    if (!location.isNullOrBlank()) {
                        val next = URL(URL(current), location).toString()
                        redirects += "$status → $next"
                        current = next
                        hops++
                        continue
                    }
                }
                break
            }
            val c = conn ?: return@withContext SiteReport(error = "No connection")
            val elapsed = System.currentTimeMillis() - started
            val encoding = c.getHeaderField("Content-Encoding").orEmpty()
            val gzip = encoding.contains("gzip", ignoreCase = true)
            val stream = if (status in 200..299) c.inputStream else c.errorStream
            val body = runCatching {
                if (stream == null) return@runCatching ""
                val decoded: java.io.InputStream =
                    if (gzip) java.util.zip.GZIPInputStream(stream) else stream
                decoded.use { input ->
                    val buf = ByteArray(24 * 1024)
                    var total = 0
                    while (total < buf.size) {
                        val n = input.read(buf, total, buf.size - total)
                        if (n < 0) break
                        total += n
                    }
                    String(buf, 0, total, Charsets.UTF_8)
                }
            }.getOrDefault("")

            val title = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(body)?.groupValues?.getOrNull(1)
                ?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
            val generator = Regex(
                "<meta[^>]+name\\s*=\\s*[\"']generator[\"'][^>]+content\\s*=\\s*[\"']([^\"']+)[\"']",
                RegexOption.IGNORE_CASE
            ).find(body)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val platform = when {
                generator.isNotBlank() -> generator
                body.contains("/wp-content/") || body.contains("/wp-includes/") -> "WordPress"
                body.contains("_next/static") || body.contains("__NEXT_DATA__") -> "Next.js"
                body.contains("nuxt") || body.contains("__NUXT__") -> "Nuxt"
                body.contains("csrf-token") && body.contains("laravel") -> "Laravel"
                body.contains("Shopify") || body.contains("cdn.shopify.com") -> "Shopify"
                else -> ""
            }

            val headers = linkedMapOf<String, String>()
            SECURITY_HEADERS.forEach { name ->
                headers[name] = c.getHeaderField(name).orEmpty()
            }
            val missing = SECURITY_HEADERS.filter { headers[it].isNullOrBlank() }

            var certDays: Long? = null
            var certIssuer = ""
            var certExpires = 0L
            val https = c as? HttpsURLConnection
            if (https != null) {
                runCatching {
                    val cert = https.serverCertificates?.firstOrNull() as? X509Certificate
                    if (cert != null) {
                        certExpires = cert.notAfter.time
                        certDays = (certExpires - System.currentTimeMillis()) / 86_400_000L
                        certIssuer = cert.issuerDN?.name.orEmpty()
                    }
                }
            }

            SiteReport(
                ok = status in 200..399,
                status = status,
                finalUrl = c.url.toString(),
                totalMs = elapsed,
                redirects = redirects,
                title = title,
                platform = platform,
                server = c.getHeaderField("Server").orEmpty(),
                contentType = c.contentType.orEmpty(),
                contentLength = c.contentLengthLong,
                gzip = gzip,
                certDaysLeft = certDays,
                certIssuer = certIssuer,
                certExpiresAt = certExpires,
                headers = headers,
                missingHeaders = missing
            )
        } catch (e: Exception) {
            SiteReport(error = e.message ?: e.javaClass.simpleName, totalMs = System.currentTimeMillis() - started)
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}
