package ir.driveb.app.transfer

import ir.driveb.app.i18n.tr
import java.io.Closeable
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/** An opened remote URL ready to be streamed straight to the server. */
class UrlSource(
    val input: InputStream,
    val contentLength: Long,
    val fileName: String,
    val contentType: String?,
    private val closeAction: () -> Unit
) : Closeable {
    override fun close() {
        runCatching { input.close() }
        runCatching { closeAction() }
    }
}

/**
 * Downloads a direct link on the fly and pipes it into the target server.
 * Supports HTTP and HTTPS redirects, Content-Disposition file names and
 * Content-Length (falls back to -1 / chunked when the size is unknown).
 */
object UrlUploader {

    private val illegalChars = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

    fun sanitizeName(raw: String): String {
        val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        return decoded
            .replace(illegalChars, "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.')
            .take(120)
    }

    fun nameFromUrl(rawUrl: String): String {
        val path = runCatching { URL(rawUrl.trim()).path }.getOrNull().orEmpty()
        return sanitizeName(path.substringAfterLast('/'))
    }

    fun nameFromDisposition(header: String?): String {
        if (header.isNullOrBlank()) return ""
        // RFC 5987: filename*=UTF-8''name.ext
        val star = Regex("filename\\*\\s*=\\s*([^;]+)", RegexOption.IGNORE_CASE)
            .find(header)?.groupValues?.getOrNull(1)
            ?.trim()?.trim('"')
        if (!star.isNullOrBlank()) {
            val encoded = star.substringAfter("''", star)
            return sanitizeName(encoded)
        }
        val plain = Regex("filename\\s*=\\s*\"?([^\";]+)\"?", RegexOption.IGNORE_CASE)
            .find(header)?.groupValues?.getOrNull(1)
        return sanitizeName(plain.orEmpty())
    }

    private fun extensionFor(contentType: String?): String {
        val type = contentType?.substringBefore(';')?.trim()?.lowercase() ?: return ""
        return when (type) {
            "image/jpeg", "image/jpg" -> ".jpg"
            "image/png" -> ".png"
            "image/gif" -> ".gif"
            "image/webp" -> ".webp"
            "video/mp4" -> ".mp4"
            "video/webm" -> ".webm"
            "audio/mpeg" -> ".mp3"
            "audio/mp4" -> ".m4a"
            "application/pdf" -> ".pdf"
            "application/zip" -> ".zip"
            "text/plain" -> ".txt"
            else -> ""
        }
    }

    fun open(rawUrl: String, userAgent: String): UrlSource {
        val url = rawUrl.trim()
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            throw IllegalArgumentException(tr("The link must start with http:// or https://", "لینک باید با http:// یا https:// شروع شود"))
        }
        var current = URL(url)
        var redirects = 0
        while (true) {
            val conn = (current.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "*/*")
                setRequestProperty("Accept-Encoding", "identity")
            }
            val code = try {
                conn.responseCode
            } catch (e: Exception) {
                conn.disconnect()
                throw e
            }
            if (code in 300..399 && code != 304) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank() || redirects >= 6) {
                    throw IllegalStateException(tr("Too many redirects for this link", "تغییر مسیر لینک بیش از حد مجاز است"))
                }
                current = URL(current, location)
                redirects++
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                val message = when (code) {
                    401, 403 -> tr("Access to the link was denied (code $code)", "دسترسی به لینک رد شد (کد $code)")
                    404, 410 -> tr("File not found at this link (code $code)", "فایل در این لینک پیدا نشد (کد $code)")
                    416 -> tr("Invalid request (code $code)", "درخواست نامعتبر است (کد $code)")
                    else -> tr("Fetching the link failed (code $code)", "دریافت لینک ناموفق بود (کد $code)")
                }
                throw IllegalStateException(message)
            }
            val length = conn.contentLengthLong.takeIf { it > 0 } ?: -1L
            val disposition = conn.getHeaderField("Content-Disposition")
            val contentType = conn.getHeaderField("Content-Type")
            var name = nameFromDisposition(disposition).ifBlank { nameFromUrl(current.toString()) }
            if (name.isNotBlank() && !name.contains('.') && contentType?.startsWith("text/") != true) {
                name += extensionFor(contentType)
            }
            val input = conn.inputStream
            return UrlSource(
                input = input,
                contentLength = length,
                fileName = name,
                contentType = contentType,
                closeAction = { conn.disconnect() }
            )
        }
    }
}
