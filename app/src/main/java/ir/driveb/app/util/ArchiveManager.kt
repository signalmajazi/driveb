package ir.driveb.app.util

import ir.driveb.app.i18n.tr
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ArchiveManager {

    fun extract(zipFile: File, targetDir: File, onProgress: (String) -> Unit = {}): Int {
        targetDir.mkdirs()
        val rootPath = targetDir.canonicalPath + File.separator
        var count = 0
        ZipInputStream(zipFile.inputStream().buffered()).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                val outFile = File(targetDir, entry.name)
                val canonical = outFile.canonicalPath
                if (canonical != targetDir.canonicalPath && !canonical.startsWith(rootPath)) {
                    throw IllegalStateException(tr("Unsafe path in ZIP file: ${entry.name}", "مسیر ناامن در فایل ZIP: ${entry.name}"))
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    onProgress(entry.name)
                    outFile.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
                    count++
                }
                input.closeEntry()
            }
        }
        return count
    }

    fun zip(sources: List<File>, outFile: File, onProgress: (String) -> Unit = {}): Int {
        var count = 0
        outFile.parentFile?.mkdirs()
        ZipOutputStream(outFile.outputStream().buffered()).use { zip ->
            for (source in sources) {
                count += addToZip(zip, source, source.name, onProgress)
            }
        }
        return count
    }

    private fun addToZip(
        zip: ZipOutputStream,
        file: File,
        entryName: String,
        onProgress: (String) -> Unit
    ): Int {
        if (file.isDirectory) {
            zip.putNextEntry(ZipEntry(if (entryName.endsWith("/")) entryName else "$entryName/"))
            zip.closeEntry()
            var count = 0
            file.listFiles()?.sortedBy { it.name }?.forEach { child ->
                count += addToZip(zip, child, "$entryName/${child.name}", onProgress)
            }
            return count
        }
        if (!file.isFile) return 0
        onProgress(entryName)
        zip.putNextEntry(ZipEntry(entryName))
        file.inputStream().use { it.copyTo(zip, 64 * 1024) }
        zip.closeEntry()
        return 1
    }
}
