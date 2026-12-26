package ir.driveb.app.data

import ir.driveb.app.i18n.tr
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class VaultItem(
    val name: String,
    val file: File,
    val size: Long,
    val modifiedAt: Long
)

/**
 * Encrypted vault stored inside the app's private files directory.
 * Every file is encrypted with AES-256-GCM using a key that lives in
 * AndroidKeyStore and never leaves the device.
 */
object VaultManager {
    private const val KEY_ALIAS = "driveb_vault_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_SIZE = 12
    private const val EXT = ".vault"

    private fun getKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun vaultDir(context: Context): File = File(context.filesDir, "vault").apply { mkdirs() }

    fun list(context: Context): List<VaultItem> {
        val files = vaultDir(context).listFiles()
            ?.filter { it.isFile && it.name.endsWith(EXT) }
            ?: return emptyList()
        return files.map {
            VaultItem(
                name = it.name.removeSuffix(EXT),
                file = it,
                size = it.length(),
                modifiedAt = it.lastModified()
            )
        }.sortedByDescending { it.modifiedAt }
    }

    fun importFile(context: Context, input: InputStream, displayName: String): VaultItem {
        val clean = displayName.replace('\\', '/').substringAfterLast('/')
        val safeName = clean.ifBlank { "file_${System.currentTimeMillis()}" }
        val dir = vaultDir(context)
        var target = File(dir, safeName + EXT)
        var index = 1
        while (target.exists() && index < 10000) {
            target = File(dir, "$safeName ($index)$EXT")
            index++
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getKey())
        try {
            target.outputStream().use { out ->
                out.write(cipher.iv)
                encryptStream(cipher, input, out)
            }
        } catch (e: Exception) {
            runCatching { target.delete() }
            throw e
        }
        return VaultItem(
            name = target.name.removeSuffix(EXT),
            file = target,
            size = target.length(),
            modifiedAt = target.lastModified()
        )
    }

    private fun encryptStream(cipher: Cipher, input: InputStream, out: OutputStream) {
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            val encrypted = cipher.update(buffer, 0, read)
            if (encrypted != null && encrypted.isNotEmpty()) out.write(encrypted)
        }
        val last = cipher.doFinal()
        if (last.isNotEmpty()) out.write(last)
        out.flush()
    }

    fun export(context: Context, item: VaultItem, targetDir: File): File {
        targetDir.mkdirs()
        val target = uniqueFile(targetDir, item.name)
        try {
            item.file.inputStream().use { stream ->
                val iv = ByteArray(IV_SIZE)
                var totalRead = 0
                while (totalRead < IV_SIZE) {
                    val read = stream.read(iv, totalRead, IV_SIZE - totalRead)
                    if (read < 0) break
                    totalRead += read
                }
                if (totalRead < IV_SIZE) throw IllegalStateException(tr("The vault file is corrupted", "فایل گاوصندوق خراب است"))
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, getKey(), GCMParameterSpec(128, iv))
                target.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        val decrypted = cipher.update(buffer, 0, read)
                        if (decrypted != null && decrypted.isNotEmpty()) out.write(decrypted)
                    }
                    val last = cipher.doFinal()
                    if (last.isNotEmpty()) out.write(last)
                    out.flush()
                }
            }
        } catch (e: Exception) {
            runCatching { target.delete() }
            throw e
        }
        return target
    }

    fun delete(item: VaultItem) {
        item.file.delete()
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var index = 1
        while (candidate.exists() && index < 10000) {
            candidate = File(dir, "$base ($index)$ext")
            index++
        }
        return candidate
    }
}
