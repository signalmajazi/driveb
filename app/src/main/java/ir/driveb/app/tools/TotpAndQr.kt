package ir.driveb.app.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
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
    private const val BRAND = "DriveB"
    private const val BRAND_INK = 0xFF0F1B2D.toInt()
    private const val BRAND_ACCENT = 0xFF12A594.toInt()
    private const val BRAND_PLATE_STROKE = 0xFF9BD9D2.toInt()
    private const val BRAND_PLATE = Color.WHITE

    /**
     * Builds a scannable QR bitmap. With [brand] enabled the code uses the highest
     * error-correction level and a rounded white plate in the middle carrying the
     * "DriveB" wordmark, so anyone scanning it can tell where it was made from.
     */
    fun generate(text: String, size: Int = 720, brand: Boolean = true): Bitmap? {
        if (text.isBlank()) return null
        return runCatching {
            val hints = mapOf(
                EncodeHintType.MARGIN to if (brand) 2 else 1,
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H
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
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, w, 0, 0, w, h)
            }
            if (brand) drawBrand(bitmap)
            bitmap
        }.getOrNull()
    }

    private fun drawBrand(bitmap: Bitmap) {
        val size = bitmap.width.coerceAtMost(bitmap.height).toFloat()
        val canvas = Canvas(bitmap)
        val cx = bitmap.width / 2f
        val cy = bitmap.height / 2f

        // White rounded plate covering only ~6% of the code area (error correction H
        // can recover far more than that, so the code stays easy to scan).
        val plateW = size * 0.36f
        val plateH = size * 0.155f
        val radius = plateH * 0.32f
        val plate = RectF(cx - plateW / 2f, cy - plateH / 2f, cx + plateW / 2f, cy + plateH / 2f)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BRAND_PLATE
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(plate, radius, radius, fill)
        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BRAND_PLATE_STROKE
            style = Paint.Style.STROKE
            strokeWidth = (size * 0.006f).coerceAtLeast(1.5f)
        }
        val inset = outline.strokeWidth / 2f
        val outlineRect = RectF(plate.left + inset, plate.top + inset, plate.right - inset, plate.bottom - inset)
        canvas.drawRoundRect(outlineRect, radius - inset, radius - inset, outline)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BRAND_INK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            textSize = plateH * 0.50f
        }
        val maxTextWidth = plateW * 0.80f
        val measured = textPaint.measureText(BRAND)
        if (measured > maxTextWidth && measured > 0f) {
            textPaint.textSize *= maxTextWidth / measured
        }
        val metrics = textPaint.fontMetrics
        val textHeight = metrics.descent - metrics.ascent
        val accentH = (size * 0.010f).coerceAtLeast(3f)
        val accentGap = plateH * 0.06f
        val accentW = textPaint.measureText(BRAND) * 0.52f
        val blockTop = cy - (textHeight + accentGap + accentH) / 2f
        val baseline = blockTop - metrics.ascent
        canvas.drawText(BRAND, cx, baseline, textPaint)

        val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BRAND_ACCENT
            style = Paint.Style.FILL
        }
        val accentTop = blockTop + textHeight + accentGap
        val accentRect = RectF(cx - accentW / 2f, accentTop, cx + accentW / 2f, accentTop + accentH)
        canvas.drawRoundRect(accentRect, accentH / 2f, accentH / 2f, accent)

        // Small accent dots on both sides of the underline for a finished look.
        val dotR = accentH * 0.75f
        val dotY = accentTop + accentH / 2f
        canvas.drawCircle(accentRect.left - dotR * 2.2f, dotY, dotR, accent)
        canvas.drawCircle(accentRect.right + dotR * 2.2f, dotY, dotR, accent)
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
