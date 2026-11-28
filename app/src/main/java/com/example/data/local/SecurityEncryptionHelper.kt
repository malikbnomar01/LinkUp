package com.example.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EncryptionResult(
    val cipherTextBase64: String,
    val ivBase64: String
)

/**
 * AES-256-GCM encryption/decryption engine backed by AndroidKeyStore when available,
 * with per-install random AES-256 key fallback for non-Keystore JVM test environments.
 */
object SecurityEncryptionHelper {
    private const val ALGORITHM = "AES/GCM/NoPadding"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "LinkUpVaultMasterKey_v2"
    private const val FALLBACK_PREFS = "linkup_keystore_fallback"
    private const val FALLBACK_KEY_ENTRY = "aes_256_master_b64"
    private const val GCM_TAG_LENGTH = 128
    private const val IV_LENGTH_BYTES = 12

    private val secureRandom = SecureRandom()
    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var cachedSecretKey: SecretKey? = null

    @Synchronized
    fun init(context: Context) {
        val nextAppContext = context.applicationContext
        if (appContext !== nextAppContext) {
            appContext = nextAppContext
            if (!isHardwareKeystoreActive()) {
                cachedSecretKey = null
            }
        }
    }

    fun warmUp() {
        getOrCreateSecretKey()
    }

    @Synchronized
    private fun getOrCreateSecretKey(): SecretKey {
        cachedSecretKey?.let { return it }

        // 1. Hardware-backed AndroidKeyStore on physical devices / emulators
        try {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER)
            ks.load(null)
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) {
                cachedSecretKey = existing
                return existing
            }
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGenerator.init(spec)
            val created = keyGenerator.generateKey()
            cachedSecretKey = created
            return created
        } catch (_: Throwable) {
            // AndroidKeyStore unavailable (e.g., Robolectric JVM environment)
        }

        // 2. Per-app randomly generated 256-bit AES key persisted in app-private preferences
        val ctx = appContext
        if (ctx != null) {
            val prefs = ctx.getSharedPreferences(FALLBACK_PREFS, Context.MODE_PRIVATE)
            val existingB64 = prefs.getString(FALLBACK_KEY_ENTRY, null)
            if (!existingB64.isNullOrBlank()) {
                val decoded = Base64.decode(existingB64, Base64.NO_WRAP)
                val key = SecretKeySpec(decoded, "AES")
                cachedSecretKey = key
                return key
            }
            val key = generateRandomAesKey()
            prefs.edit().putString(FALLBACK_KEY_ENTRY, Base64.encodeToString(key.encoded, Base64.NO_WRAP)).apply()
            cachedSecretKey = key
            return key
        }

        // 3. Process-scoped ephemeral AES-256 key if init() was never invoked
        return generateRandomAesKey().also { cachedSecretKey = it }
    }

    private fun generateRandomAesKey(): SecretKey {
        val raw = ByteArray(32)
        secureRandom.nextBytes(raw)
        return SecretKeySpec(raw, "AES")
    }

    fun isHardwareKeystoreActive(): Boolean {
        return try {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER)
            ks.load(null)
            ks.containsAlias(KEY_ALIAS)
        } catch (_: Throwable) {
            false
        }
    }

    fun encrypt(plainText: String): EncryptionResult {
        return encryptBytes(plainText.toByteArray(Charsets.UTF_8))
    }

    fun decrypt(cipherTextBase64: String, ivBase64: String): String {
        val bytes = decryptBytes(cipherTextBase64, ivBase64)
            ?: return "Decryption failed or corrupted payload"
        return String(bytes, Charsets.UTF_8)
    }

    fun encryptBytes(plainBytes: ByteArray): EncryptionResult {
        val key = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(ALGORITHM)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val encryptedBytes = cipher.doFinal(plainBytes)
        return EncryptionResult(
            cipherTextBase64 = Base64.encodeToString(encryptedBytes, Base64.NO_WRAP),
            ivBase64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        )
    }

    fun decryptBytes(cipherTextBase64: String, ivBase64: String): ByteArray? {
        return try {
            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            val cipherBytes = Base64.decode(cipherTextBase64, Base64.NO_WRAP)
            val key = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(ALGORITHM)
            val spec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
            cipher.init(Cipher.DECRYPT_MODE, key, spec)
            cipher.doFinal(cipherBytes)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Encrypts a file stream to [destFile] with 1-byte IV length + IV + AES-256-GCM ciphertext.
     */
    fun encryptFile(sourceFile: File, destFile: File): Boolean {
        if (!sourceFile.exists() || !sourceFile.isFile) return false
        return try {
            val key = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(ALGORITHM)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            destFile.parentFile?.mkdirs()
            destFile.outputStream().use { fos ->
                fos.write(iv.size)
                fos.write(iv)
                CipherOutputStream(fos, cipher).use { cos ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(cos, 64 * 1024)
                    }
                }
            }
            destFile.exists() && destFile.length() > iv.size
        } catch (_: Exception) {
            if (destFile.exists()) destFile.delete()
            false
        }
    }

    /**
     * Decrypts a file previously encrypted by [encryptFile] into [destFile].
     */
    fun decryptFile(encryptedFile: File, destFile: File): Boolean {
        if (!encryptedFile.exists() || !encryptedFile.isFile) return false
        return try {
            val key = getOrCreateSecretKey()
            encryptedFile.inputStream().use { fis ->
                val ivLen = fis.read()
                if (ivLen <= 0 || ivLen > 32) return false
                val iv = ByteArray(ivLen)
                var readTotal = 0
                while (readTotal < ivLen) {
                    val r = fis.read(iv, readTotal, ivLen - readTotal)
                    if (r == -1) return false
                    readTotal += r
                }
                val cipher = Cipher.getInstance(ALGORITHM)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH, iv))
                destFile.parentFile?.mkdirs()
                CipherInputStream(fis, cipher).use { cis ->
                    destFile.outputStream().use { fos ->
                        cis.copyTo(fos, 64 * 1024)
                    }
                }
            }
            destFile.exists()
        } catch (_: Exception) {
            if (destFile.exists()) destFile.delete()
            false
        }
    }
}
