package ir.driveb.app.util

import ir.driveb.app.i18n.trNumber
import ir.driveb.app.i18n.tr
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import ir.driveb.app.model.LocalFileItem
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LocalStorage {

    fun downloadDir(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "downloads")
        val dir = File(base, "DriveB")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun tempDir(context: Context): File {
        val dir = File(context.cacheDir, "temp_files")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun list(dir: File, showHidden: Boolean): List<LocalFileItem> {
        val children = dir.listFiles() ?: return emptyList()
        return children
            .filter { showHidden || !it.name.startsWith(".") }
            .map {
                LocalFileItem(
                    name = it.name,
                    path = it.absolutePath,
                    isDirectory = it.isDirectory,
                    size = if (it.isDirectory) 0L else it.length(),
                    modifiedAt = it.lastModified()
                )
            }
    }

    fun uniqueFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val dot = desiredName.lastIndexOf('.')
        val base = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var index = 1
        while (candidate.exists() && index < 10000) {
            candidate = File(dir, "$base ($index)$ext")
            index++
        }
        return candidate
    }

    fun copyUriToFile(context: Context, uri: Uri, targetDir: File): File? {
        return try {
            val name = displayName(context, uri) ?: "file_${System.currentTimeMillis()}"
            val target = uniqueFile(targetDir, name)
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
            } ?: return null
            target
        } catch (e: Exception) {
            null
        }
    }

    fun deleteRecursive(file: File) {
        if (file.isDirectory) {
            file.listFiles()?.forEach { deleteRecursive(it) }
        }
        file.delete()
    }

    fun displayName(context: Context, uri: Uri): String? {
        var name: String? = null
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) name = cursor.getString(idx)
                }
            }
        }
        if (name == null) {
            name = uri.lastPathSegment?.substringAfterLast('/')
        }
        return name
    }
}

object Format {
    fun size(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun speed(bytesPerSecond: Long): String = size(bytesPerSecond) + "/s"

    fun date(millis: Long): String {
        if (millis <= 0L) return "—"
        return SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(millis))
    }

    fun eta(done: Long, total: Long, speed: Long): String {
        if (speed <= 0 || total <= 0 || done >= total) return ""
        val seconds = (total - done) / speed
        return if (seconds < 60) tr("$seconds seconds", "${trNumber(seconds)} ثانیه") else tr("${seconds / 60} minutes", "${trNumber(seconds / 60)} دقیقه")
    }
}

fun isTextFile(name: String): Boolean {
    val ext = name.substringAfterLast('.', "").lowercase()
    return ext in setOf("txt", "md", "json", "xml", "html", "htm", "css", "js", "kt", "java", "php", "ini", "conf", "log", "yml", "yaml", "csv", "sql", "sh", "properties")
}

fun isImageFile(name: String): Boolean {
    val ext = name.substringAfterLast('.', "").lowercase()
    return ext in setOf("png", "jpg", "jpeg", "gif", "webp", "bmp")
}

fun isVideoFile(name: String): Boolean {
    val ext = name.substringAfterLast('.', "").lowercase()
    return ext in setOf("mp4", "mkv", "avi", "mov", "webm", "3gp")
}

fun isAudioFile(name: String): Boolean {
    val ext = name.substringAfterLast('.', "").lowercase()
    return ext in setOf("mp3", "wav", "ogg", "m4a", "flac", "aac")
}

fun isPdfFile(name: String): Boolean =
    name.substringAfterLast('.', "").lowercase() == "pdf"

fun isDocumentFile(name: String): Boolean {
    val ext = name.substringAfterLast('.', "").lowercase()
    return ext in setOf("docx", "xlsx", "pptx", "odt", "ods", "odp", "doc", "xls", "ppt")
}

fun isArchiveFile(name: String): Boolean {
    val ext = name.substringAfterLast('.', "").lowercase()
    return ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz")
}
