package ir.driveb.app.tools

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password based AES-256-GCM encryption used for "encrypt before upload" and encrypted
 * configuration backups. File container format:
 * magic "DRVBENC1" (8 bytes) + salt (16) + iv (12) + ciphertext+tag.
 */
object FileCrypto {
    private val MAGIC = "DRVBENC1".toByteArray(Charsets.US_ASCII)
    private const val SALT_SIZE = 16
    private const val IV_SIZE = 12
    private const val ITERATIONS = 120_000
    private const val TAG_BITS = 128

    class WrongPasswordException : Exception("Wrong password or corrupted file")

    private fun derive(password: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }

    fun encrypt(input: InputStream, output: OutputStream, password: String) {
        val random = SecureRandom()
        val salt = ByteArray(SALT_SIZE).also { random.nextBytes(it) }
        val iv = ByteArray(IV_SIZE).also { random.nextBytes(it) }
        output.write(MAGIC)
        output.write(salt)
        output.write(iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, derive(password, salt), GCMParameterSpec(TAG_BITS, iv))
        CipherOutputStream(output, cipher).use { cos ->
            input.copyTo(cos, 64 * 1024)
            cos.flush()
        }
    }

    fun decrypt(input: InputStream, output: OutputStream, password: String) {
        val magic = ByteArray(MAGIC.size)
        readFully(input, magic)
        if (!magic.contentEquals(MAGIC)) throw WrongPasswordException()
        val salt = ByteArray(SALT_SIZE).also { readFully(input, it) }
        val iv = ByteArray(IV_SIZE).also { readFully(input, it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, derive(password, salt), GCMParameterSpec(TAG_BITS, iv))
        try {
            CipherInputStream(input, cipher).use { cis ->
                cis.copyTo(output, 64 * 1024)
                output.flush()
            }
        } catch (e: Exception) {
            throw WrongPasswordException()
        }
    }

    private fun readFully(input: InputStream, buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            val read = input.read(buffer, offset, buffer.size - offset)
            if (read <= 0) throw WrongPasswordException()
            offset += read
        }
    }

    fun encryptFile(input: File, output: File, password: String) {
        output.parentFile?.mkdirs()
        FileInputStream(input).use { inp ->
            FileOutputStream(output).use { out -> encrypt(inp, out, password) }
        }
    }

    fun decryptFile(input: File, output: File, password: String) {
        output.parentFile?.mkdirs()
        try {
            FileInputStream(input).use { inp ->
                FileOutputStream(output).use { out -> decrypt(inp, out, password) }
            }
        } catch (e: Exception) {
            runCatching { output.delete() }
            if (e is WrongPasswordException) throw e
            throw WrongPasswordException()
        }
    }

    fun encryptBytes(data: ByteArray, password: String): ByteArray {
        val bos = ByteArrayOutputStream()
        encrypt(data.inputStream(), bos, password)
        return bos.toByteArray()
    }

    fun decryptBytes(data: ByteArray, password: String): ByteArray {
        val bos = ByteArrayOutputStream()
        decrypt(data.inputStream(), bos, password)
        return bos.toByteArray()
    }
}
