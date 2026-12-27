package ir.driveb.app.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Tiny Bale Messenger Bot API client used for alert notifications and tests.
 * Bale exposes a Telegram-compatible Bot API on tapi.bale.ai, so the request
 * shape (sendMessage / getMe with bot token in the path) is the same.
 */
object BaleClient {
    private const val BASE = "https://tapi.bale.ai"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun post(url: String, form: Map<String, String>): String {
        val body = form.entries.joinToString("&") { (k, v) ->
            URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8")
        }
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        val code = conn.responseCode
        conn.disconnect()
        return if (code in 200..299) text else "HTTP $code: ${text.take(200)}"
    }

    suspend fun sendMessage(token: String, chatId: String, text: String): Boolean = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        val cleanChat = chatId.trim()
        if (cleanToken.isEmpty() || cleanChat.isEmpty()) return@withContext false
        runCatching {
            val response = post(
                "$BASE/bot$cleanToken/sendMessage",
                mapOf(
                    "chat_id" to cleanChat,
                    "text" to text.take(3900),
                    "disable_web_page_preview" to "true"
                )
            )
            runCatching {
                val obj = json.parseToJsonElement(response).jsonObject
                (obj["ok"] as? JsonPrimitive)?.content == "true"
            }.getOrDefault(false)
        }.getOrDefault(false)
    }

    suspend fun test(token: String, chatId: String): String = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        val cleanChat = chatId.trim()
        if (cleanToken.isEmpty() || cleanChat.isEmpty()) return@withContext "Token and chat id are required"
        runCatching {
            val me = post("$BASE/bot$cleanToken/getMe", emptyMap())
            val name = runCatching {
                val obj = json.parseToJsonElement(me).jsonObject
                val ok = (obj["ok"] as? JsonPrimitive)?.content == "true"
                if (!ok) return@runCatching me.take(200)
                val result = obj["result"] as? JsonObject
                (result?.get("username") as? JsonPrimitive)?.content ?: "bot"
            }.getOrDefault("bot")
            val sent = post(
                "$BASE/bot$cleanToken/sendMessage",
                mapOf("chat_id" to cleanChat, "text" to "DriveB test message ✅")
            )
            val ok = runCatching {
                (json.parseToJsonElement(sent).jsonObject["ok"] as? JsonPrimitive)?.content == "true"
            }.getOrDefault(false)
            if (ok) "Connected as @$name" else sent.take(220)
        }.getOrElse { it.message ?: it.javaClass.simpleName }
    }
}
