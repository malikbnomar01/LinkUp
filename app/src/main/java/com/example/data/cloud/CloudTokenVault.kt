package com.example.data.cloud

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

interface TokenCipher {
    fun encrypt(plaintext: String): String
    fun decrypt(ciphertext: String): String?
}

/**
 * Hardware/AndroidKeyStore backed AES-256-GCM cipher.
 * Keys remain inside Android Keystore and are never exported or logged.
 */
class AndroidKeyStoreTokenCipher(
    private val keyAlias: String = "linkup_cloud_token_master_key"
) : TokenCipher {

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val dataB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        return "$ivB64:$dataB64"
    }

    override fun decrypt(ciphertext: String): String? {
        return try {
            val parts = ciphertext.split(':', limit = 2)
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/**
 * In-memory AES-256-GCM cipher used strictly when AndroidKeyStore is absent (e.g., JVM unit tests).
 */
class EphemeralAesGcmTokenCipher : TokenCipher {
    private val key: SecretKey = KeyGenerator.getInstance("AES").apply {
        init(256, SecureRandom())
    }.generateKey()

    override fun encrypt(plaintext: String): String {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    override fun decrypt(ciphertext: String): String? {
        return try {
            val parts = ciphertext.split(':', limit = 2)
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key.encoded, "AES"), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Encrypted local vault for Google Drive OAuth tokens.
 * Never logs token contents, never stores Gmail passwords, and is excluded from Android backups.
 */
class CloudTokenVault(
    context: Context,
    private val cipher: TokenCipher = createPlatformCipher()
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val pendingPrefs = context.applicationContext.getSharedPreferences(PENDING_PREFS_NAME, Context.MODE_PRIVATE)

    fun saveTokens(accountId: String, bundle: CloudTokenBundle) {
        val json = JSONObject().apply {
            put("accessToken", bundle.accessToken)
            put("refreshToken", bundle.refreshToken)
            put("tokenType", bundle.tokenType)
            put("expiresAtEpochMs", bundle.expiresAtEpochMs)
            put("scope", bundle.scope)
            put("loginUser", bundle.loginUser)
            put("serverUrl", bundle.serverUrl)
            put("authMode", bundle.authMode)
        }.toString()
        val encrypted = cipher.encrypt(json)
        prefs.edit().putString(tokenKey(accountId), encrypted).apply()
    }

    fun getTokens(accountId: String): CloudTokenBundle? {
        val encrypted = prefs.getString(tokenKey(accountId), null) ?: return null
        val decrypted = cipher.decrypt(encrypted) ?: return null
        return try {
            val obj = JSONObject(decrypted)
            CloudTokenBundle(
                accessToken = obj.optString("accessToken", ""),
                refreshToken = obj.optString("refreshToken", ""),
                tokenType = obj.optString("tokenType", "Bearer"),
                expiresAtEpochMs = obj.optLong("expiresAtEpochMs", 0L),
                scope = obj.optString("scope", ""),
                loginUser = obj.optString("loginUser", ""),
                serverUrl = obj.optString("serverUrl", ""),
                authMode = obj.optString("authMode", CloudTokenBundle.AUTH_MODE_OAUTH_PKCE)
            ).takeIf { it.accessToken.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    fun removeTokens(accountId: String) {
        prefs.edit().remove(tokenKey(accountId)).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
        pendingPrefs.edit().clear().apply()
    }

    fun savePendingOAuthSession(session: CloudOAuthPendingSession) {
        val json = JSONObject().apply {
            put("providerId", session.providerId)
            put("state", session.state)
            put("codeVerifier", session.codeVerifier)
            put("redirectUri", session.redirectUri)
            put("reconnectAccountId", session.reconnectAccountId ?: "")
            put("loginHint", session.loginHint)
            put("createdAtMs", session.createdAtMs)
        }.toString()
        val encrypted = cipher.encrypt(json)
        pendingPrefs.edit().putString(KEY_PENDING_OAUTH, encrypted).apply()
    }

    fun consumePendingOAuthSession(): CloudOAuthPendingSession? {
        val encrypted = pendingPrefs.getString(KEY_PENDING_OAUTH, null) ?: return null
        pendingPrefs.edit().remove(KEY_PENDING_OAUTH).apply()
        val decrypted = cipher.decrypt(encrypted) ?: return null
        return try {
            val obj = JSONObject(decrypted)
            CloudOAuthPendingSession(
                providerId = obj.optString("providerId", ""),
                state = obj.optString("state", ""),
                codeVerifier = obj.optString("codeVerifier", ""),
                redirectUri = obj.optString("redirectUri", ""),
                reconnectAccountId = obj.optString("reconnectAccountId", "").ifBlank { null },
                loginHint = obj.optString("loginHint", ""),
                createdAtMs = obj.optLong("createdAtMs", 0L)
            ).takeIf { it.providerId.isNotBlank() && it.state.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    fun peekPendingOAuthSession(): CloudOAuthPendingSession? {
        val encrypted = pendingPrefs.getString(KEY_PENDING_OAUTH, null) ?: return null
        val decrypted = cipher.decrypt(encrypted) ?: return null
        return try {
            val obj = JSONObject(decrypted)
            CloudOAuthPendingSession(
                providerId = obj.optString("providerId", ""),
                state = obj.optString("state", ""),
                codeVerifier = obj.optString("codeVerifier", ""),
                redirectUri = obj.optString("redirectUri", ""),
                reconnectAccountId = obj.optString("reconnectAccountId", "").ifBlank { null },
                loginHint = obj.optString("loginHint", ""),
                createdAtMs = obj.optLong("createdAtMs", 0L)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun clearPendingOAuthSession() {
        pendingPrefs.edit().remove(KEY_PENDING_OAUTH).apply()
    }

    private fun tokenKey(accountId: String): String = "tok_$accountId"

    companion object {
        const val PREFS_NAME = "cloud_token_vault"
        const val PENDING_PREFS_NAME = "cloud_oauth_pending"
        private const val KEY_PENDING_OAUTH = "active_pkce_session"

        fun createPlatformCipher(): TokenCipher {
            return try {
                val ks = KeyStore.getInstance("AndroidKeyStore")
                ks.load(null)
                AndroidKeyStoreTokenCipher()
            } catch (_: Exception) {
                EphemeralAesGcmTokenCipher()
            }
        }
    }
}
