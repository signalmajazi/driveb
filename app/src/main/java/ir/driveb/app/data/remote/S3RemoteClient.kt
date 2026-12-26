package ir.driveb.app.data.remote

import ir.driveb.app.model.RemoteFile
import ir.driveb.app.model.ServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.xml.parsers.DocumentBuilderFactory

/**
 * S3-compatible object storage client (AWS S3, MinIO, Backblaze B2, Cloudflare R2, Arvan...).
 * Uses path-style URLs and AWS Signature Version 4. The first segment of the start path is
 * the bucket (e.g. /my-bucket/photos); the access key is the username and the secret key
 * is the password. Works over HTTPS only (or http:// in the endpoint address).
 */
class S3RemoteClient(private val config: ServerConfig) : RemoteClient {

    private val accessKey = config.username.trim()
    private val secretKey = config.password
    private val region = config.region.trim().ifEmpty { "us-east-1" }
    private val rawHost = config.host.trim()
    private val useHttp = rawHost.startsWith("http://", ignoreCase = true)
    private val scheme = if (useHttp) "http" else "https"
    private val hostOnly = rawHost
        .removePrefix("https://").removePrefix("http://")
        .substringBefore('/')
        .substringBefore(':')
        .trim()
    private val port: Int = run {
        val explicit = rawHost.substringBefore('/').substringAfter(':', "").toIntOrNull()
        when {
            explicit != null && explicit > 0 -> explicit
            config.port > 0 && config.port != 443 && config.port != 80 -> config.port
            useHttp -> 80
            else -> 443
        }
    }
    private val standardPort = (useHttp && port == 80) || (!useHttp && port == 443)
    private val baseUrl = if (standardPort) "$scheme://$hostOnly" else "$scheme://$hostOnly:$port"
    private val hostHeader = if (standardPort) hostOnly else "$hostOnly:$port"

    private var connected = false
    private var cwd = "/"

    override fun isConnected(): Boolean = connected

    override suspend fun connect() = withContext(Dispatchers.IO) {
        if (hostOnly.isBlank()) throw IOException("S3 endpoint is empty")
        if (accessKey.isBlank() || secretKey.isBlank()) throw IOException("S3 access key and secret key are required")
        val (bucket, _) = split(config.initialPath.ifBlank { "/" })
        val probe = if (bucket.isNotEmpty()) {
            request("GET", "/$bucket", listOf("list-type" to "2", "max-keys" to "1"))
        } else {
            request("GET", "/")
        }
        if (probe.first !in 200..299) throw IOException(errorMessage(probe.first, probe.second))
        cwd = normalizePath(config.initialPath.ifBlank { "/" })
        connected = true
    }

    override suspend fun disconnect() {
        connected = false
    }

    override suspend fun currentDir(): String = cwd

    override suspend fun list(path: String): List<RemoteFile> = withContext(Dispatchers.IO) {
        val normalized = normalizePath(path.ifBlank { "/" })
        val (bucket, key) = split(normalized)
        if (bucket.isEmpty()) return@withContext listBuckets()
        val prefix = when {
            key.isEmpty() -> ""
            key.endsWith("/") -> key
            else -> "$key/"
        }
        val items = ArrayList<RemoteFile>()
        val directories = ArrayList<RemoteFile>()
        var token: String? = null
        var pages = 0
        do {
            val query = ArrayList<Pair<String, String>>()
            query.add("list-type" to "2")
            query.add("delimiter" to "/")
            query.add("max-keys" to "1000")
            if (prefix.isNotEmpty()) query.add("prefix" to prefix)
            if (token != null) query.add("continuation-token" to token)
            val (code, body) = request("GET", "/$bucket", query)
            if (code !in 200..299) throw IOException(errorMessage(code, body))
            val root = parseXml(body) ?: throw IOException("Invalid S3 response")
            root.descendants("CommonPrefixes").forEach { cp ->
                val p = cp.childText("Prefix")
                if (p.isNotBlank()) {
                    val name = p.trimEnd('/').substringAfterLast('/')
                    if (name.isNotEmpty()) {
                        directories.add(
                            RemoteFile(
                                name = name,
                                path = "/$bucket/${p.trimEnd('/')}",
                                isDirectory = true,
                                size = 0L,
                                modifiedAt = 0L
                            )
                        )
                    }
                }
            }
            root.descendants("Contents").forEach { c ->
                val k = c.childText("Key")
                if (k.isBlank() || k == prefix || k.endsWith("/")) return@forEach
                val name = k.substringAfterLast('/')
                if (name.isEmpty()) return@forEach
                items.add(
                    RemoteFile(
                        name = name,
                        path = "/$bucket/$k",
                        isDirectory = false,
                        size = c.childText("Size").toLongOrNull() ?: 0L,
                        modifiedAt = parseIsoDate(c.childText("LastModified"))
                    )
                )
            }
            val truncated = root.childText("IsTruncated").equals("true", ignoreCase = true)
            token = root.childText("NextContinuationToken").takeIf { truncated && it.isNotBlank() }
            pages++
        } while (token != null && pages < 20)
        (directories.sortedBy { it.name.lowercase() } + items.sortedBy { it.name.lowercase() })
    }

    private fun listBuckets(): List<RemoteFile> {
        val (code, body) = request("GET", "/")
        if (code !in 200..299) throw IOException(errorMessage(code, body))
        val root = parseXml(body) ?: return emptyList()
        return root.descendants("Bucket").mapNotNull { b ->
            val name = b.childText("Name")
            if (name.isBlank()) null
            else RemoteFile(
                name = name,
                path = "/$name",
                isDirectory = true,
                size = 0L,
                modifiedAt = parseIsoDate(b.childText("CreationDate"))
            )
        }.sortedBy { it.name.lowercase() }
    }

    override suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        val (bucket, key) = split(path)
        if (bucket.isEmpty()) return@withContext false
        if (key.isEmpty()) {
            val (code, _) = request("GET", "/$bucket", listOf("list-type" to "2", "max-keys" to "1"))
            return@withContext code in 200..299
        }
        val head = request("HEAD", "/$bucket/$key")
        if (head.first in 200..299) return@withContext true
        val marker = request("HEAD", "/$bucket/$key/")
        if (marker.first in 200..299) return@withContext true
        listKeys(bucket, "$key/", 1).isNotEmpty()
    }

    override suspend fun mkdir(path: String) = withContext(Dispatchers.IO) {
        val (bucket, key) = split(path)
        if (bucket.isEmpty() || key.isEmpty()) return@withContext
        val (code, body) = request("PUT", "/$bucket/${key.trimEnd('/')}/", payload = ByteArray(0))
        if (code !in 200..299 && code != 409) throw IOException(errorMessage(code, body))
    }

    override suspend fun delete(path: String) = withContext(Dispatchers.IO) {
        val (bucket, key) = split(path)
        if (bucket.isEmpty() || key.isEmpty()) return@withContext
        val children = listAllKeys(bucket, key.trimEnd('/') + "/")
        for (child in children) deleteKey(bucket, child)
        deleteKey(bucket, key.trimEnd('/') + "/")
        deleteKey(bucket, key)
    }

    override suspend fun rename(oldPath: String, newPath: String) = withContext(Dispatchers.IO) {
        val (ob, ok) = split(oldPath)
        val (nb, nk) = split(newPath)
        if (ob.isEmpty() || nb.isEmpty() || ok.isEmpty() || nk.isEmpty()) {
            throw IOException("Invalid S3 path")
        }
        val children = listAllKeys(ob, ok.trimEnd('/') + "/")
        if (children.isNotEmpty()) {
            val fromPrefix = ok.trimEnd('/') + "/"
            val toPrefix = nk.trimEnd('/') + "/"
            for (child in children) {
                val rel = child.removePrefix(fromPrefix)
                copyKey(ob, child, nb, toPrefix + rel)
                deleteKey(ob, child)
            }
            deleteKey(ob, fromPrefix)
        } else {
            copyKey(ob, ok, nb, nk)
            deleteKey(ob, ok)
        }
    }

    override suspend fun chmod(path: String, mode: String) {
        // Object storage has no POSIX permissions.
    }

    override suspend fun download(path: String, out: OutputStream, onProgress: (Long) -> Unit): Long =
        withContext(Dispatchers.IO) {
            val (bucket, key) = split(path)
            if (bucket.isEmpty() || key.isEmpty()) throw IOException("Invalid S3 path")
            streamGet(bucket, key, null, out, onProgress)
        }

    override suspend fun downloadResume(
        path: String,
        out: OutputStream,
        offset: Long,
        onProgress: (Long) -> Unit
    ): Long = withContext(Dispatchers.IO) {
        val (bucket, key) = split(path)
        if (bucket.isEmpty() || key.isEmpty()) throw IOException("Invalid S3 path")
        streamGet(bucket, key, offset, out, onProgress)
    }

    private fun streamGet(
        bucket: String,
        key: String,
        offset: Long?,
        out: OutputStream,
        onProgress: (Long) -> Unit
    ): Long {
        val headers = if (offset != null && offset > 0) mapOf("Range" to "bytes=$offset-") else emptyMap()
        val conn = signed("GET", "/$bucket/$key", emptyList(), headers)
        val code = conn.responseCode
        if (code !in 200..299) {
            val body = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            conn.disconnect()
            throw IOException(errorMessage(code, body))
        }
        if (offset != null && offset > 0 && code != 206) {
            conn.disconnect()
            throw ResumeNotSupportedException()
        }
        var total = 0L
        conn.inputStream.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                out.write(buffer, 0, read)
                total += read
                onProgress(total)
            }
        }
        out.flush()
        conn.disconnect()
        return total
    }

    override suspend fun upload(path: String, input: InputStream, size: Long, onProgress: (Long) -> Unit) =
        withContext(Dispatchers.IO) {
            val (bucket, key) = split(path)
            if (bucket.isEmpty() || key.isEmpty()) throw IOException("Invalid S3 path")
            if (size >= 0L && size < 64L * 1024 * 1024) {
                // Read into memory so the payload hash can be signed and content length is exact.
                val bytes = readAtMost(input, size)
                val (code, body) = request("PUT", "/$bucket/$key", payload = bytes, hashPayload = true)
                if (code !in 200..299) throw IOException(errorMessage(code, body))
                onProgress(bytes.size.toLong())
            } else {
                // Large or unknown size: stream with UNSIGNED-PAYLOAD (HTTPS keeps it tamper-proof).
                val headers = if (size >= 0L) mapOf("Content-Length" to size.toString()) else emptyMap()
                val conn = signed("PUT", "/$bucket/$key", emptyList(), headers, payloadHash = "UNSIGNED-PAYLOAD")
                conn.doOutput = true
                if (size >= 0L) conn.setFixedLengthStreamingMode(size)
                conn.connectTimeout = 30_000
                conn.readTimeout = 120_000
                try {
                    var total = 0L
                    conn.outputStream.use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            if (size >= 0L && total + read > size) {
                                val allowed = (size - total).toInt()
                                if (allowed > 0) output.write(buffer, 0, allowed)
                                total += allowed
                                break
                            }
                            output.write(buffer, 0, read)
                            total += read
                            onProgress(total)
                        }
                        output.flush()
                    }
                    val code = conn.responseCode
                    val body = if (code in 200..299) "" else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                    if (code !in 200..299) throw IOException(errorMessage(code, body))
                } finally {
                    conn.disconnect()
                }
            }
        }

    private fun readAtMost(input: InputStream, expected: Long): ByteArray {
        val out = ByteArrayOutputStream(if (expected in 1..Int.MAX_VALUE) expected.toInt() else 8192)
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            if (expected >= 0L && total + read > expected) {
                val allowed = (expected - total).toInt()
                if (allowed > 0) out.write(buffer, 0, allowed)
                break
            }
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    override suspend fun readText(path: String, maxBytes: Int): String = withContext(Dispatchers.IO) {
        val (bucket, key) = split(path)
        if (bucket.isEmpty() || key.isEmpty()) return@withContext ""
        val headers = mapOf("Range" to "bytes=0-${(maxBytes - 1).coerceAtLeast(0)}")
        val conn = signed("GET", "/$bucket/$key", emptyList(), headers)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val body = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                throw IOException(errorMessage(code, body))
            }
            val bytes = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (total < maxBytes) {
                    val read = input.read(buffer, 0, minOf(buffer.size, maxBytes - total))
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    total += read
                }
                out.toByteArray()
            }
            String(bytes, Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun writeText(path: String, text: String) = withContext(Dispatchers.IO) {
        val (bucket, key) = split(path)
        if (bucket.isEmpty() || key.isEmpty()) throw IOException("Invalid S3 path")
        val (code, body) = request("PUT", "/$bucket/$key", payload = text.toByteArray(Charsets.UTF_8), hashPayload = true)
        if (code !in 200..299) throw IOException(errorMessage(code, body))
    }

    override suspend fun serverInfo(): ServerInfo {
        val (bucket, _) = split(config.initialPath.ifBlank { "/" })
        return ServerInfo(
            software = "S3 compatible",
            operatingSystem = if (bucket.isNotBlank()) "Bucket: $bucket" else "All buckets",
            security = "HTTPS • SigV4",
            features = listOf("S3", "SigV4", region)
        )
    }

    // ---------- Object helpers ----------

    private fun listKeys(bucket: String, prefix: String, maxKeys: Int): List<String> {
        val query = ArrayList<Pair<String, String>>()
        query.add("list-type" to "2")
        query.add("max-keys" to maxKeys.coerceIn(1, 1000).toString())
        if (prefix.isNotEmpty()) query.add("prefix" to prefix)
        val (code, body) = request("GET", "/$bucket", query)
        if (code !in 200..299) return emptyList()
        val root = parseXml(body) ?: return emptyList()
        return root.descendants("Contents").mapNotNull { c ->
            c.childText("Key").takeIf { it.isNotBlank() }
        }
    }

    /** Lists every object key below [prefix] (bounded to 5000 keys). */
    private fun listAllKeys(bucket: String, prefix: String): List<String> {
        val keys = ArrayList<String>()
        var token: String? = null
        var pages = 0
        do {
            val query = ArrayList<Pair<String, String>>()
            query.add("list-type" to "2")
            query.add("max-keys" to "1000")
            if (prefix.isNotEmpty()) query.add("prefix" to prefix)
            if (token != null) query.add("continuation-token" to token)
            val (code, body) = request("GET", "/$bucket", query)
            if (code !in 200..299) break
            val root = parseXml(body) ?: break
            root.descendants("Contents").forEach { c ->
                val k = c.childText("Key")
                if (k.isNotBlank() && k != prefix) keys.add(k)
            }
            val truncated = root.childText("IsTruncated").equals("true", ignoreCase = true)
            token = root.childText("NextContinuationToken").takeIf { truncated && it.isNotBlank() }
            pages++
        } while (token != null && pages < 8 && keys.size < 5000)
        return keys
    }

    private fun deleteKey(bucket: String, key: String) {
        if (key.isEmpty()) return
        val (code, _) = request("DELETE", "/$bucket/$key")
        if (code !in 200..299 && code != 404) throw IOException("S3 delete failed ($code)")
    }

    private fun copyKey(srcBucket: String, srcKey: String, dstBucket: String, dstKey: String) {
        val source = "/" + awsEncode(srcBucket) + "/" + srcKey.split('/').joinToString("/") { awsEncode(it) }
        val (code, body) = request(
            method = "PUT",
            path = "/$dstBucket/$dstKey",
            headers = mapOf("x-amz-copy-source" to source)
        )
        if (code !in 200..299) throw IOException(errorMessage(code, body))
    }

    // ---------- HTTP + signing ----------

    private fun errorMessage(code: Int, body: String): String {
        val parsed = runCatching {
            val root = parseXml(body.toByteArray(Charsets.UTF_8))
            if (root != null) {
                val c = root.childText("Code")
                val m = root.childText("Message")
                listOf(c, m).filter { it.isNotBlank() }.joinToString(": ")
            } else ""
        }.getOrDefault("")
        return "S3 HTTP $code" + if (parsed.isNotBlank()) " — $parsed" else ""
    }

    private fun request(
        method: String,
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        headers: Map<String, String> = emptyMap(),
        payload: ByteArray? = null,
        hashPayload: Boolean = false
    ): Pair<Int, String> {
        val payloadHash = if (hashPayload && payload != null) hex(sha256(payload)) else "UNSIGNED-PAYLOAD"
        val conn = signed(method, path, query, headers, payloadHash)
        conn.connectTimeout = 20_000
        conn.readTimeout = 45_000
        try {
            if (payload != null && method != "GET" && method != "HEAD") {
                conn.doOutput = true
                conn.setFixedLengthStreamingMode(payload.size)
                conn.outputStream.use { it.write(payload) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return code to text
        } finally {
            conn.disconnect()
        }
    }

    private fun signed(
        method: String,
        path: String,
        query: List<Pair<String, String>>,
        extraHeaders: Map<String, String>,
        payloadHash: String = "UNSIGNED-PAYLOAD"
    ): HttpURLConnection {
        val now = Date()
        val dateFmt = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val amzFmt = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val dateStamp = dateFmt.format(now)
        val amzDate = amzFmt.format(now)

        val canonicalUri = encodePath(path)
        val encodedQuery = query.map { (k, v) -> awsEncode(k) to awsEncode(v) }
            .sortedWith(compareBy({ it.first }, { it.second }))
        val canonicalQuery = encodedQuery.joinToString("&") { (k, v) -> "$k=$v" }

        val allHeaders = sortedMapOf<String, String>()
        allHeaders["host"] = hostHeader
        allHeaders["x-amz-content-sha256"] = payloadHash
        allHeaders["x-amz-date"] = amzDate
        extraHeaders.forEach { (k, v) -> allHeaders[k.lowercase()] = v.trim() }
        val canonicalHeaders = allHeaders.entries.joinToString("") { (k, v) -> "$k:$v\n" }
        val signedHeaders = allHeaders.keys.joinToString(";")

        val canonicalRequest = "$method\n$canonicalUri\n$canonicalQuery\n$canonicalHeaders\n$signedHeaders\n$payloadHash"
        val scope = "$dateStamp/$region/s3/aws4_request"
        val stringToSign = "AWS4-HMAC-SHA256\n$amzDate\n$scope\n${hex(sha256(canonicalRequest.toByteArray(Charsets.UTF_8)))}"

        val kDate = hmac(("AWS4" + secretKey).toByteArray(Charsets.UTF_8), dateStamp)
        val kRegion = hmac(kDate, region)
        val kService = hmac(kRegion, "s3")
        val kSigning = hmac(kService, "aws4_request")
        val signature = hex(hmac(kSigning, stringToSign))

        val url = URL(baseUrl + canonicalUri + if (canonicalQuery.isNotEmpty()) "?$canonicalQuery" else "")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.instanceFollowRedirects = false
        conn.useCaches = false
        conn.setRequestProperty("x-amz-date", amzDate)
        conn.setRequestProperty("x-amz-content-sha256", payloadHash)
        extraHeaders.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        conn.setRequestProperty(
            "Authorization",
            "AWS4-HMAC-SHA256 Credential=$accessKey/$scope, SignedHeaders=$signedHeaders, Signature=$signature"
        )
        return conn
    }

    private fun encodePath(path: String): String {
        val trimmed = path.trimStart('/')
        if (trimmed.isEmpty()) return "/"
        return "/" + trimmed.split('/').joinToString("/") { awsEncode(it) }
    }

    private fun awsEncode(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder(bytes.size)
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '_' || ch == '.' || ch == '~') {
                sb.append(ch)
            } else {
                sb.append('%').append("%02X".format(c))
            }
        }
        return sb.toString()
    }

    private fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun hmac(key: ByteArray, data: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8))
    }

    private fun hex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    // ---------- XML / path utils ----------

    private fun normalizePath(path: String): String {
        val n = RemotePaths.normalize(path)
        return n.ifBlank { "/" }
    }

    private fun split(path: String): Pair<String, String> {
        val n = normalizePath(path.ifBlank { "/" })
        val trimmed = n.trim('/')
        if (trimmed.isEmpty()) return "" to ""
        val bucket = trimmed.substringBefore('/')
        val key = if (trimmed.contains('/')) trimmed.substringAfter('/') else ""
        return bucket to key
    }

    private fun parseXml(text: String): Element? =
        runCatching { parseXml(text.toByteArray(Charsets.UTF_8)) }.getOrNull()

    private fun parseXml(bytes: ByteArray): Element? = runCatching {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = false
        factory.isExpandEntityReferences = false
        runCatching {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val builder = factory.newDocumentBuilder()
        builder.parse(ByteArrayInputStream(bytes)).documentElement
    }.getOrNull()

    private fun Element.descendants(tag: String): List<Element> {
        val nodes = getElementsByTagName(tag)
        val out = ArrayList<Element>(nodes.length)
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is Element && node.tagName == tag) out.add(node)
        }
        return out
    }

    private fun Element.childText(tag: String): String {
        val nodes = getElementsByTagName(tag)
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is Element && node.tagName == tag) return node.textContent?.trim().orEmpty()
        }
        return ""
    }

    private fun parseIsoDate(value: String): Long {
        if (value.isBlank()) return 0L
        val patterns = listOf("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")
        for (pattern in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(value)
            }.getOrNull()
            if (parsed != null) return parsed.time
        }
        return 0L
    }
}
