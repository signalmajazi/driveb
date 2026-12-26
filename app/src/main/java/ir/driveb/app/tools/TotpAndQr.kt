package ir.driveb.app.tools

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** RFC 6238 TOTP (HMAC-SHA1, 6 digits, 30 second step). */
object Totp {
    private val BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    /** Decodes a Base32 secret (spaces, dashes and padding are tolerated). */
    fun decodeBase32(input: String): ByteArray? {
        val clean = input.trim().uppercase().replace(" ", "").replace("-", "").trimEnd('=')
        if (clean.isEmpty()) return null
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (ch in clean) {
            val idx = BASE32.indexOf(ch)
            if (idx < 0) return null
            buffer = (buffer shl 5) or idx
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    fun isValidSecret(secret: String): Boolean = (decodeBase32(secret)?.size ?: 0) >= 10

    fun code(secret: String, timeMillis: Long = System.currentTimeMillis(), period: Long = 30L, digits: Int = 6): String? {
        val key = decodeBase32(secret) ?: return null
        if (key.isEmpty()) return null
        return runCatching {
            val counter = timeMillis / 1000L / period
            val msg = ByteArray(8)
            var value = counter
            for (i in 7 downTo 0) {
                msg[i] = (value and 0xFF).toByte()
                value = value ushr 8
            }
            val mac = Mac.getInstance("HmacSHA1")
            mac.init(SecretKeySpec(key, "HmacSHA1"))
            val hash = mac.doFinal(msg)
            val offset = hash[hash.size - 1].toInt() and 0x0F
            val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
                ((hash[offset + 1].toInt() and 0xFF) shl 16) or
                ((hash[offset + 2].toInt() and 0xFF) shl 8) or
                (hash[offset + 3].toInt() and 0xFF)
            val mod = Math.pow(10.0, digits.toDouble()).toInt()
            (binary % mod).toString().padStart(digits, '0')
        }.getOrNull()
    }

    /** Seconds remaining in the current time step (1..30). */
    fun secondsLeft(timeMillis: Long = System.currentTimeMillis(), period: Long = 30L): Int {
        val elapsed = (timeMillis / 1000L) % period
        return (period - elapsed).toInt().coerceIn(1, period.toInt())
    }

    /** Parses an otpauth:// URI into (issuer, account, secret). */
    fun parseOtpAuth(uri: String): Triple<String, String, String>? {
        if (!uri.startsWith("otpauth://", ignoreCase = true)) return null
        val query = uri.substringAfter('?', "")
        val params = query.split('&').mapNotNull { part ->
            val k = part.substringBefore('=', "")
            val v = java.net.URLDecoder.decode(part.substringAfter('=', ""), "UTF-8")
            if (k.isBlank()) null else k to v
        }.toMap()
        val secret = params["secret"] ?: return null
        val label = uri.substringAfter("otpauth://totp/", "").substringBefore('?')
        val issuer = params["issuer"] ?: java.net.URLDecoder.decode(label.substringBefore(':'), "UTF-8")
        val account = java.net.URLDecoder.decode(label.substringAfter(':', label), "UTF-8")
        return Triple(issuer, account, secret)
    }
}

/** QR code bitmap generator (ZXing core, no network access). */
object QrGenerator {
    fun generate(text: String, size: Int = 720): Bitmap? {
        if (text.isBlank()) return null
        return runCatching {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
            val w = matrix.width
            val h = matrix.height
            val pixels = IntArray(w * h)
            val dark = Color.BLACK
            val light = Color.WHITE
            for (y in 0 until h) {
                val offset = y * w
                for (x in 0 until w) {
                    pixels[offset + x] = if (matrix[x, y]) dark else light
                }
            }
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, w, 0, 0, w, h)
            }
        }.getOrNull()
    }
}

enum class DiffKind { SAME, ADDED, REMOVED }

data class DiffLine(val kind: DiffKind, val text: String, val oldLine: Int = 0, val newLine: Int = 0)

/** Simple LCS line diff (bounded to keep memory predictable on large files). */
object DiffUtil {
    private const val MAX_LINES = 1500

    fun splitLines(text: String): List<String> =
        text.replace("\r\n", "\n").replace('\r', '\n').split('\n').take(MAX_LINES)

    fun diff(oldText: String, newText: String): List<DiffLine> {
        val a = splitLines(oldText)
        val b = splitLines(newText)
        val n = a.size
        val m = b.size
        if (n.toLong() * m.toLong() > 4_000_000L) {
            // Too large for a full LCS table: fall back to a line-by-line list.
            val max = maxOf(n, m)
            return (0 until max).map { i ->
                val l = a.getOrNull(i)
                val r = b.getOrNull(i)
                when {
                    l == null -> DiffLine(DiffKind.ADDED, r ?: "", 0, i + 1)
                    r == null -> DiffLine(DiffKind.REMOVED, l, i + 1, 0)
                    l == r -> DiffLine(DiffKind.SAME, l, i + 1, i + 1)
                    else -> DiffLine(DiffKind.REMOVED, l, i + 1, 0)
                }
            }
        }
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (a[i] == b[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }
        val out = ArrayList<DiffLine>(n + m)
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                a[i] == b[j] -> {
                    out.add(DiffLine(DiffKind.SAME, a[i], i + 1, j + 1))
                    i++; j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    out.add(DiffLine(DiffKind.REMOVED, a[i], i + 1, 0))
                    i++
                }
                else -> {
                    out.add(DiffLine(DiffKind.ADDED, b[j], 0, j + 1))
                    j++
                }
            }
        }
        while (i < n) { out.add(DiffLine(DiffKind.REMOVED, a[i], i + 1, 0)); i++ }
        while (j < m) { out.add(DiffLine(DiffKind.ADDED, b[j], 0, j + 1)); j++ }
        return out
    }
}
