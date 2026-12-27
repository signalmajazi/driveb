package ir.driveb.app.tools

import ir.driveb.app.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One hosting account returned by cPanel UAPI or WHM API 1. */
data class CpanelAccount(
    val domain: String,
    val user: String = "",
    val email: String = "",
    val plan: String = "",
    val diskUsedMb: Long = 0L,
    val diskLimitMb: Long = 0L,
    val suspended: Boolean = false,
    val ip: String = ""
)

/** One email account from the cPanel Email module. */
data class CpanelMailbox(
    val email: String,
    val usedMb: Long = 0L,
    val quotaMb: Long = 0L,
    val suspended: Boolean = false
)

/** One database from the cPanel Mysql module. */
data class CpanelDatabase(val name: String, val sizeMb: Long = 0L)

data class CpanelResult<T>(
    val ok: Boolean,
    val data: T? = null,
    val error: String = ""
)

/**
 * Minimal cPanel UAPI (port 2083) and WHM API 1 (port 2087) client.
 *
 * Authentication uses API tokens as recommended by cPanel:
 *  - UAPI: `Authorization: cpanel <user>:<token>` on https://host:2083/execute/...
 *  - WHM : `Authorization: whm <root>:<token>` on https://host:2087/json-api/...
 *
 * The connection always goes through the platform TLS stack with default hostname and
 * certificate verification, so a token is never sent to an untrusted server.
 */
object CpanelClient {

    private const val CONNECT_TIMEOUT = 12_000
    private const val READ_TIMEOUT = 25_000

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun cleanHost(host: String): String {
        val stripped = host.trim().removePrefix("https://").removePrefix("http://")
            .substringBefore('/').trim()
        // Accept "example.com:2083" in the host field; the port is configured separately.
        val singleColon = stripped.indexOf(':') == stripped.lastIndexOf(':') && stripped.contains(':')
        if (singleColon) {
            val tail = stripped.substringAfter(':')
            if (tail.isNotEmpty() && tail.all { it.isDigit() }) return stripped.substringBefore(':')
        }
        return stripped
    }

    private suspend fun request(
        url: String,
        authHeader: String
    ): CpanelResult<String> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT
                readTimeout = READ_TIMEOUT
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("Authorization", authHeader)
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "DriveB")
            }
            // HTTPS only, with the platform default certificate and hostname verification.
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()
            if (code !in 200..299) {
                return@withContext CpanelResult(false, null, "HTTP $code")
            }
            CpanelResult(true, body)
        } catch (e: Exception) {
            CpanelResult(false, null, e.message ?: "Connection failed")
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun uapiUrl(cfg: CpanelConfig, module: String, function: String, params: Map<String, String> = emptyMap()): String {
        val host = cleanHost(cfg.host)
        val query = if (params.isEmpty()) "" else params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        val base = "https://$host:${cfg.port}/execute/$module/$function"
        return if (query.isEmpty()) base else "$base?$query"
    }

    private fun whmUrl(cfg: CpanelConfig, function: String, params: Map<String, String> = emptyMap()): String {
        val host = cleanHost(cfg.host)
        val query = params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        val base = "https://$host:${cfg.whmPort}/json-api/$function?api.version=1"
        return if (query.isEmpty()) base else "$base&$query"
    }

    private fun uapiAuth(cfg: CpanelConfig, token: String) = "cpanel ${cfg.username}:$token"
    private fun whmAuth(cfg: CpanelConfig, token: String) = "whm ${cfg.whmUser.ifBlank { "root" }}:$token"

    // ---------- cPanel UAPI ----------

    /** Validates the token and returns the account summary. */
    suspend fun testConnection(cfg: CpanelConfig, token: String): CpanelResult<CpanelAccount> {
        if (cleanHost(cfg.host).isBlank() || cfg.username.isBlank() || token.isBlank()) {
            return CpanelResult(false, null, "Host, username and API token are required")
        }
        val res = request(uapiUrl(cfg, "Variables", "get_user_information"), uapiAuth(cfg, token))
        if (!res.ok) return CpanelResult(false, null, res.error)
        val parsed = runCatching { parseUapiData(res.data.orEmpty()) }.getOrNull()
            ?: return CpanelResult(false, null, "Invalid cPanel response")
        val mainDomain = parsed["main_domain"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val user = parsed["user"]?.jsonPrimitive?.contentOrNull ?: cfg.username
        return CpanelResult(true, CpanelAccount(domain = mainDomain, user = user))
    }

    suspend fun listDomains(cfg: CpanelConfig, token: String): CpanelResult<List<CpanelAccount>> {
        val res = request(uapiUrl(cfg, "DomainInfo", "list_domains"), uapiAuth(cfg, token))
        if (!res.ok) return CpanelResult(false, null, res.error)
        val data = runCatching { parseUapiData(res.data.orEmpty()) }.getOrNull()
            ?: return CpanelResult(false, null, "Invalid cPanel response")
        val out = ArrayList<CpanelAccount>()
        fun add(domain: String, kind: String) {
            if (domain.isBlank()) return
            out.add(CpanelAccount(domain = domain, user = cfg.username, plan = kind))
        }
        data["main_domain"]?.jsonPrimitive?.contentOrNull?.let { add(it, "main") }
        data["addon_domains"]?.jsonArrayOrEmpty()?.forEach { add(it.asString(), "addon") }
        data["sub_domains"]?.jsonArrayOrEmpty()?.forEach { add(it.asString(), "sub") }
        data["parked_domains"]?.jsonArrayOrEmpty()?.forEach { add(it.asString(), "parked") }
        return CpanelResult(true, out)
    }

    suspend fun listMailboxes(cfg: CpanelConfig, token: String): CpanelResult<List<CpanelMailbox>> {
        val res = request(uapiUrl(cfg, "Email", "list_pops_with_disk"), uapiAuth(cfg, token))
        if (!res.ok) return CpanelResult(false, null, res.error)
        val array = runCatching { parseUapiArray(res.data.orEmpty()) }.getOrNull()
            ?: return CpanelResult(false, null, "Invalid cPanel response")
        val out = array.mapNotNull { item ->
            val o = runCatching { item.jsonObject }.getOrNull() ?: return@mapNotNull null
            val email = o.str("email") ?: o.str("login") ?: return@mapNotNull null
            val used = parseMb(o.str("diskused"))
            val quota = o.str("diskquota")?.toLongOrNull()?.let { if (it <= 0L) 0L else it / (1024L * 1024L) } ?: 0L
            CpanelMailbox(
                email = email,
                usedMb = used,
                quotaMb = quota,
                suspended = o.str("suspended") == "1" || o.str("suspended") == "true"
            )
        }
        return CpanelResult(true, out)
    }

    suspend fun listDatabases(cfg: CpanelConfig, token: String): CpanelResult<List<CpanelDatabase>> {
        val res = request(uapiUrl(cfg, "Mysql", "list_databases"), uapiAuth(cfg, token))
        if (!res.ok) return CpanelResult(false, null, res.error)
        val array = runCatching { parseUapiArray(res.data.orEmpty()) }.getOrNull()
            ?: return CpanelResult(false, null, "Invalid cPanel response")
        val out = array.mapNotNull { item ->
            val o = runCatching { item.jsonObject }.getOrNull() ?: return@mapNotNull null
            val name = o.str("database") ?: o.str("db") ?: return@mapNotNull null
            val mb = o.str("disk_usage")?.toLongOrNull()?.let { it / (1024L * 1024L) } ?: 0L
            CpanelDatabase(name = name, sizeMb = mb)
        }
        return CpanelResult(true, out)
    }

    // ---------- WHM API 1 ----------

    suspend fun whmListAccounts(cfg: CpanelConfig, token: String, query: String = ""): CpanelResult<List<CpanelAccount>> {
        if (cleanHost(cfg.host).isBlank() || token.isBlank()) {
            return CpanelResult(false, null, "Host and WHM API token are required")
        }
        val params = if (query.isBlank()) emptyMap() else mapOf("search" to query, "searchtype" to "domain")
        val res = request(whmUrl(cfg, "listaccts", params), whmAuth(cfg, token))
        if (!res.ok) return CpanelResult(false, null, res.error)
        val out = runCatching { parseWhmAccounts(res.data.orEmpty()) }.getOrElse {
            return CpanelResult(false, null, it.message ?: "Invalid WHM response")
        }
        return CpanelResult(true, out)
    }

    suspend fun whmSuspend(cfg: CpanelConfig, token: String, user: String, suspend: Boolean, reason: String = ""): CpanelResult<String> {
        if (user.isBlank()) return CpanelResult(false, null, "Account is required")
        val fn = if (suspend) "suspendacct" else "unsuspendacct"
        val params = if (suspend) mapOf("user" to user, "reason" to reason.ifBlank { "Suspended from DriveB" }) else mapOf("user" to user)
        val res = request(whmUrl(cfg, fn, params), whmAuth(cfg, token))
        if (!res.ok) return CpanelResult(false, null, res.error)
        val ok = runCatching {
            val root = json.parseToJsonElement(res.data.orEmpty()).jsonObject
            val result = root["result"] ?: root["data"]
            result?.jsonArrayOrEmpty()?.firstOrNull()?.jsonObject?.str("status") == "1" ||
                root["metadata"]?.jsonObject?.str("result") == "1" ||
                root.str("status") == "1"
        }.getOrDefault(false)
        return if (ok) CpanelResult(true, user) else CpanelResult(false, null, tr("WHM rejected the operation", "WHM عملیات را نپذیرفت"))
    }

    // ---------- Parsers (also covered by unit tests) ----------

    fun parseUapiData(body: String): Map<String, kotlinx.serialization.json.JsonElement> {
        val root = json.parseToJsonElement(body).jsonObject
        val data = root["data"] ?: return emptyMap()
        return runCatching { data.jsonObject }.getOrDefault(emptyMap())
    }

    fun parseUapiArray(body: String): JsonArray {
        val root = json.parseToJsonElement(body).jsonObject
        return when (val data = root["data"]) {
            is JsonArray -> data
            is JsonObject -> JsonArray(listOf(data))
            else -> JsonArray(emptyList())
        }
    }

    fun parseWhmAccounts(body: String): List<CpanelAccount> {
        val root = json.parseToJsonElement(body).jsonObject
        val data = root["data"]?.jsonObject ?: return emptyList()
        val accts = data["acct"]?.jsonArray ?: return emptyList()
        return accts.mapNotNull { el ->
            val o = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val domain = o.str("domain") ?: o.str("user") ?: return@mapNotNull null
            CpanelAccount(
                domain = domain,
                user = o.str("user").orEmpty(),
                email = o.str("email").orEmpty(),
                plan = o.str("plan").orEmpty(),
                diskUsedMb = parseMb(o.str("diskused")),
                diskLimitMb = o.str("disklimit")?.toLongOrNull()?.let { limit ->
                    if (limit <= 0L) 0L else limit / (1024L * 1024L)
                } ?: 0L,
                suspended = o.str("suspended") == "1" || o.str("suspended") == "true",
                ip = o.str("ipv4") ?: o.str("ip").orEmpty()
            )
        }
    }

    private fun parseMb(raw: String?): Long {
        val text = (raw ?: return 0L).trim()
        val value = text.toDoubleOrNull() ?: return 0L
        // cPanel reports disk usage as human-readable "12.5M", "1.2G", "900K" or plain bytes.
        return when {
            text.endsWith("G", ignoreCase = true) -> (value * 1024).toLong()
            text.endsWith("T", ignoreCase = true) -> (value * 1024 * 1024).toLong()
            text.endsWith("K", ignoreCase = true) -> (value / 1024).toLong()
            text.endsWith("M", ignoreCase = true) -> value.toLong()
            text.endsWith("B", ignoreCase = true) -> (value / (1024 * 1024)).toLong()
            else -> (value / (1024 * 1024)).toLong()
        }.coerceAtLeast(0L)
    }

    private fun JsonObject.str(key: String): String? = this[key]?.let { el ->
        runCatching { el.jsonPrimitive.contentOrNull }.getOrNull()
    }

    private fun kotlinx.serialization.json.JsonElement.asString(): String =
        runCatching { jsonPrimitive.contentOrNull }.getOrNull().orEmpty()

    private fun kotlinx.serialization.json.JsonElement.jsonArrayOrEmpty(): List<kotlinx.serialization.json.JsonElement> =
        runCatching { jsonArray }.getOrNull() ?: emptyList()
}
