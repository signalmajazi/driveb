package ir.driveb.app.data

import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

/**
 * Stores server credentials (passwords / private keys) encrypted with a key that
 * lives inside the Android Keystore and never leaves the device.
 */
object CryptoManager {
    private const val KEY_ALIAS = "driveb_credentials_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_SIZE = 12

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

    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            Base64.encodeToString(iv + encrypted, Base64.NO_WRAP)
        } catch (e: Exception) {
            ""
        }
    }

    fun decrypt(encoded: String): String {
        if (encoded.isEmpty()) return ""
        return try {
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            if (bytes.size <= IV_SIZE) return ""
            val iv = bytes.copyOfRange(0, IV_SIZE)
            val cipherText = bytes.copyOfRange(IV_SIZE, bytes.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        } catch (e: Exception) {
            ""
        }
    }
}

object PinHasher {
    // Legacy format (no version prefix) used 12,000 iterations. New hashes use a
    // stronger work factor and store it alongside the salt so old hashes still verify.
    private const val LEGACY_ITERATIONS = 12000
    private const val ITERATIONS = 150000
    private const val KEY_LENGTH = 256
    private const val VERSION_PREFIX = "v2"
    private const val MIN_ITERATIONS = 1000
    private const val MAX_ITERATIONS = 1_000_000

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val factory = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = javax.crypto.spec.PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_LENGTH)
        return factory.generateSecret(spec).encoded
    }

    fun hash(pin: String): String {
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val derived = derive(pin, salt, ITERATIONS)
        val b64 = Base64.NO_WRAP
        return "$VERSION_PREFIX:$ITERATIONS:" +
            Base64.encodeToString(salt, b64) + ":" +
            Base64.encodeToString(derived, b64)
    }

    /** True when the stored hash was created with the legacy (weaker) format. */
    fun needsUpgrade(stored: String): Boolean =
        stored.isNotBlank() && !stored.startsWith("$VERSION_PREFIX:")

    fun verify(pin: String, stored: String): Boolean {
        if (stored.isBlank()) return false
        return try {
            val parts = stored.split(":")
            val iterations: Int
            val saltB64: String
            val expectedB64: String
            when {
                parts.size == 4 && parts[0] == VERSION_PREFIX -> {
                    iterations = (parts[1].toIntOrNull() ?: return false)
                        .coerceIn(MIN_ITERATIONS, MAX_ITERATIONS)
                    saltB64 = parts[2]
                    expectedB64 = parts[3]
                }
                parts.size == 2 -> {
                    iterations = LEGACY_ITERATIONS
                    saltB64 = parts[0]
                    expectedB64 = parts[1]
                }
                else -> return false
            }
            val salt = Base64.decode(saltB64, Base64.NO_WRAP)
            val expected = Base64.decode(expectedB64, Base64.NO_WRAP)
            val actual = derive(pin, salt, iterations)
            java.security.MessageDigest.isEqual(expected, actual)
        } catch (e: Exception) {
            false
        }
    }
}
