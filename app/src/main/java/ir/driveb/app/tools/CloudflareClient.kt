package ir.driveb.app.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.net.HttpURLConnection
import java.net.URL

data class CfZone(val id: String, val name: String, val status: String)
data class CfDnsRecord(val id: String, val type: String, val name: String, val content: String, val proxied: Boolean)

/** Minimal Cloudflare API v4 client using the user's API token (Bearer auth). */
object CloudflareClient {
    private const val BASE = "https://api.cloudflare.com/client/v4"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun request(token: String, method: String, path: String, body: String? = null): String {
        val conn = (URL(BASE + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Authorization", "Bearer ${token.trim()}")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
        }
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        val code = conn.responseCode
        conn.disconnect()
        if (code !in 200..299) {
            val msg = runCatching {
                val obj = json.parseToJsonElement(text).jsonObject
                val errors = obj["errors"] as? JsonArray
                errors?.mapNotNull { (it as? JsonObject)?.get("message")?.let { m -> (m as? JsonPrimitive)?.content } }
                    ?.joinToString("; ")
            }.getOrNull()
            throw IllegalStateException("Cloudflare HTTP $code: ${msg?.takeIf { it.isNotBlank() } ?: text.take(200)}")
        }
        return text
    }

    private fun errorsOf(text: String): List<String> {
        val obj = json.parseToJsonElement(text).jsonObject
        val errors = obj["errors"] as? JsonArray ?: return emptyList()
        return errors.mapNotNull { (it as? JsonObject)?.get("message")?.let { m -> (m as? JsonPrimitive)?.content } }
    }

    suspend fun verifyToken(token: String): String = withContext(Dispatchers.IO) {
        val text = request(token, "GET", "/user/tokens/verify")
        val status = runCatching {
            json.parseToJsonElement(text).jsonObject["result"]?.jsonObject?.get("status")?.let { (it as? JsonPrimitive)?.content }
        }.getOrNull()
        status ?: "unknown"
    }

    suspend fun listZones(token: String): List<CfZone> = withContext(Dispatchers.IO) {
        val text = request(token, "GET", "/zones?per_page=50")
        val arr = json.parseToJsonElement(text).jsonObject["result"] as? JsonArray ?: return@withContext emptyList()
        arr.mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            CfZone(
                id = (o["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null,
                name = (o["name"] as? JsonPrimitive)?.content ?: "",
                status = (o["status"] as? JsonPrimitive)?.content ?: ""
            )
        }
    }

    suspend fun listDns(token: String, zoneId: String): List<CfDnsRecord> = withContext(Dispatchers.IO) {
        val text = request(token, "GET", "/zones/$zoneId/dns_records?per_page=100")
        val arr = json.parseToJsonElement(text).jsonObject["result"] as? JsonArray ?: return@withContext emptyList()
        arr.mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            CfDnsRecord(
                id = (o["id"] as? JsonPrimitive)?.content ?: "",
                type = (o["type"] as? JsonPrimitive)?.content ?: "",
                name = (o["name"] as? JsonPrimitive)?.content ?: "",
                content = (o["content"] as? JsonPrimitive)?.content ?: "",
                proxied = (o["proxied"] as? JsonPrimitive)?.content == "true"
            )
        }
    }

    suspend fun purgeCache(token: String, zoneId: String): String = withContext(Dispatchers.IO) {
        val text = request(token, "POST", "/zones/$zoneId/purge_cache", """{"purge_everything":true}""")
        val ok = runCatching { json.parseToJsonElement(text).jsonObject["success"]?.let { (it as? JsonPrimitive)?.content } }.getOrNull()
        if (ok == "true") "Cache purged" else errorsOf(text).joinToString("; ").ifBlank { "Unknown response" }
    }

    suspend fun setDevMode(token: String, zoneId: String, on: Boolean): String = withContext(Dispatchers.IO) {
        val text = request(token, "PATCH", "/zones/$zoneId/settings/development_mode", """{"value":"${if (on) "on" else "off"}"}""")
        val ok = runCatching { json.parseToJsonElement(text).jsonObject["success"]?.let { (it as? JsonPrimitive)?.content } }.getOrNull()
        if (ok == "true") (if (on) "Development mode ON" else "Development mode OFF")
        else errorsOf(text).joinToString("; ").ifBlank { "Unknown response" }
    }
}
