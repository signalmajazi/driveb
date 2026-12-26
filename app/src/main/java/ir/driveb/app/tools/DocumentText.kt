package ir.driveb.app.tools

import java.io.File
import java.util.zip.ZipFile

/**
 * Lightweight offline preview for documents and archives:
 * - DOCX / XLSX / PPTX and OpenDocument files: extracts readable text from the zipped XML.
 * - ZIP archives: lists the entries with their sizes.
 * Nothing is uploaded anywhere; parsing happens on the device.
 */
object DocumentText {
    private const val MAX_CHARS = 120_000

    fun describe(file: File, name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return runCatching {
            when (ext) {
                "zip" -> listZip(file)
                "docx" -> extractWord(file)
                "xlsx" -> extractExcel(file)
                "pptx" -> extractSlides(file)
                "odt", "ods", "odp" -> extractOpenDocument(file)
                "doc", "xls", "ppt" -> "Legacy Office (.$ext) preview is not supported. Download the file and open it in an office app."
                else -> "Preview is not supported for .$ext files"
            }.take(MAX_CHARS)
        }.getOrElse { "Could not read file: ${it.message ?: it.javaClass.simpleName}" }
    }

    private fun listZip(file: File): String {
        val sb = StringBuilder()
        ZipFile(file).use { zip ->
            val entries = zip.entries().asSequence().take(500).toList()
            sb.appendLine("Archive: ${file.name}")
            sb.appendLine("Entries: ${entries.size}")
            sb.appendLine()
            for (e in entries) {
                if (e.isDirectory) {
                    sb.appendLine("📁 ${e.name}")
                } else {
                    sb.appendLine("📄 ${e.name}  (${formatSize(e.size)})")
                }
            }
        }
        return sb.toString().trim()
    }

    private fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
    }

    private fun readLimited(input: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (total < maxBytes) {
            val read = input.read(buffer, 0, minOf(buffer.size, maxBytes - total))
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private fun readEntry(zip: ZipFile, entryName: String, maxBytes: Int = 2_000_000): String? {
        val entry = zip.getEntry(entryName) ?: return null
        return runCatching {
            zip.getInputStream(entry).use { input ->
                String(readLimited(input, maxBytes), Charsets.UTF_8)
            }
        }.getOrNull()
    }

    private fun extractWord(file: File): String {
        ZipFile(file).use { zip ->
            val xml = readEntry(zip, "word/document.xml") ?: return "Word document is empty or damaged."
            return stripXml(xml).ifBlank { "No readable text found in the document." }
        }
    }

    private fun extractSlides(file: File): String {
        ZipFile(file).use { zip ->
            val slides = zip.entries().asSequence()
                .filter { it.name.startsWith("ppt/slides/slide") && it.name.endsWith(".xml") }
                .sortedBy { it.name }
                .toList()
            if (slides.isEmpty()) return "No slides found."
            val sb = StringBuilder()
            slides.forEachIndexed { index, entry ->
                val xml = runCatching {
                    zip.getInputStream(entry).use { readLimited(it, 2_000_000) }
                }.getOrNull() ?: return@forEachIndexed
                val text = stripXml(String(xml, Charsets.UTF_8)).trim()
                if (text.isNotEmpty()) {
                    sb.appendLine("── Slide ${index + 1} ──")
                    sb.appendLine(text)
                    sb.appendLine()
                }
            }
            return sb.toString().trim().ifBlank { "No readable text found in the presentation." }
        }
    }

    private fun extractExcel(file: File): String {
        ZipFile(file).use { zip ->
            val sb = StringBuilder()
            val strings = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)
                .findAll(readEntry(zip, "xl/sharedStrings.xml") ?: "")
                .map { decodeEntities(it.groupValues[1]) }
                .toList()
            val shared = if (strings.isEmpty()) "" else strings.joinToString(" ")
            val sheets = zip.entries().asSequence()
                .filter { it.name.startsWith("xl/worksheets/sheet") && it.name.endsWith(".xml") }
                .sortedBy { it.name }
                .toList()
            if (sheets.isEmpty() && strings.isEmpty()) return shared.ifBlank { "No readable data found." }
            sheets.forEachIndexed { sheetIndex, entry ->
                val xml = runCatching {
                    zip.getInputStream(entry).use { readLimited(it, 3_000_000) }
                }.getOrNull()?.let { String(it, Charsets.UTF_8) } ?: return@forEachIndexed
                sb.appendLine("── Sheet ${sheetIndex + 1} ──")
                val rows = Regex("<row[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL).findAll(xml).take(400).toList()
                for (row in rows) {
                    val cells = Regex("<c[^>]*?(?:\\s|>)[^>]*>(.*?)</c>|<c[^>]*/>", RegexOption.DOT_MATCHES_ALL).findAll(row.groupValues[1]).toList()
                    val values = cells.mapNotNull { match ->
                        val body = match.groupValues.getOrNull(1) ?: return@mapNotNull null
                        val type = Regex("t=\"([^\"]+)\"").find(match.value)?.groupValues?.getOrNull(1)
                        val v = Regex("<v>(.*?)</v>", RegexOption.DOT_MATCHES_ALL).find(body)?.groupValues?.getOrNull(1)
                        val t = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL).find(body)?.groupValues?.getOrNull(1)
                        when {
                            t != null -> decodeEntities(t)
                            type == "s" && v != null -> strings.getOrNull(v.toIntOrNull() ?: -1) ?: v
                            v != null -> decodeEntities(v)
                            else -> ""
                        }
                    }.filter { it.isNotBlank() }
                    if (values.isNotEmpty()) sb.appendLine(values.joinToString(" | "))
                }
                sb.appendLine()
            }
            return sb.toString().trim().ifBlank { "No readable data found in the spreadsheet." }
        }
    }

    private fun extractOpenDocument(file: File): String {
        ZipFile(file).use { zip ->
            val xml = readEntry(zip, "content.xml") ?: return "Document is empty or damaged."
            return stripXml(xml).ifBlank { "No readable text found in the document." }
        }
    }

    private fun extractTextFragments(xml: String): String =
        Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)
            .findAll(xml)
            .joinToString(" ") { decodeEntities(it.groupValues[1]) }

    private fun stripXml(xml: String): String {
        var t = xml
        t = t.replace(Regex("</(w:p|a:p|text:p|text:h|row|table-row)>"), "\n")
        t = t.replace(Regex("<w:br[^>]*/>"), "\n")
        t = t.replace(Regex("<w:tab[^>]*/>"), "\t")
        t = t.replace(Regex("<text:line-break[^>]*/>"), "\n")
        t = t.replace(Regex("<[^>]+>"), "")
        t = decodeEntities(t)
        t = t.replace(Regex("[ \\t\\u000B\\f]+"), " ")
        t = t.replace(Regex("\\n{3,}"), "\n\n")
        return t.trim()
    }

    private fun decodeEntities(text: String): String {
        var t = text
        t = t.replace("&lt;", "<")
        t = t.replace("&gt;", ">")
        t = t.replace("&quot;", "\"")
        t = t.replace("&apos;", "'")
        t = t.replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value }
        t = t.replace(Regex("&#x([0-9a-fA-F]+);")) { m -> m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value }
        t = t.replace("&amp;", "&")
        return t
    }
}
