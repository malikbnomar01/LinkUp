package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

data class PersistedAuthSession(
    val userId: String,
    val email: String,
    val fullName: String,
    val username: String,
    val dateJoined: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochMs: Long,
    val refreshExpiresAtEpochMs: Long
)

/**
 * Hardware-backed AES-256-GCM encrypted session storage for LinkUp authentication tokens.
 * Tokens are never persisted in plaintext SharedPreferences.
 */
class AuthSessionStorage(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        SecurityEncryptionHelper.init(context.applicationContext)
    }

    @Synchronized
    fun saveSession(session: PersistedAuthSession) {
        val payload = JSONObject().apply {
            put("userId", session.userId)
            put("email", session.email)
            put("fullName", session.fullName)
            put("username", session.username)
            put("dateJoined", session.dateJoined)
            put("accessToken", session.accessToken)
            put("refreshToken", session.refreshToken)
            put("expiresAtEpochMs", session.expiresAtEpochMs)
            put("refreshExpiresAtEpochMs", session.refreshExpiresAtEpochMs)
        }.toString()

        val encrypted = SecurityEncryptionHelper.encrypt(payload)
        prefs.edit()
            .putString(KEY_SESSION_CIPHER, encrypted.cipherTextBase64)
            .putString(KEY_SESSION_IV, encrypted.ivBase64)
            .putBoolean(KEY_GUEST_MODE, false)
            .commit()
    }

    @Synchronized
    fun loadSession(): PersistedAuthSession? {
        val cipher = prefs.getString(KEY_SESSION_CIPHER, null)
        val iv = prefs.getString(KEY_SESSION_IV, null)
        if (cipher.isNullOrBlank() || iv.isNullOrBlank()) return null

        val decryptedBytes = SecurityEncryptionHelper.decryptBytes(cipher, iv)
        if (decryptedBytes == null) {
            clearSession()
            return null
        }

        return try {
            val obj = JSONObject(String(decryptedBytes, Charsets.UTF_8))
            val email = obj.optString("email", "").trim().lowercase()
            val accessToken = obj.optString("accessToken", "").trim()
            val refreshToken = obj.optString("refreshToken", "").trim()
            if (email.isBlank() || accessToken.isBlank() || refreshToken.isBlank()) {
                clearSession()
                return null
            }
            PersistedAuthSession(
                userId = obj.optString("userId", email),
                email = email,
                fullName = obj.optString("fullName", "LinkUp User"),
                username = obj.optString("username", email.substringBefore("@")),
                dateJoined = obj.optString("dateJoined", "Nov 26, 2026"),
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtEpochMs = obj.optLong("expiresAtEpochMs", 0L),
                refreshExpiresAtEpochMs = obj.optLong("refreshExpiresAtEpochMs", 0L)
            )
        } catch (_: Exception) {
            clearSession()
            null
        }
    }

    @Synchronized
    fun clearSession() {
        prefs.edit()
            .remove(KEY_SESSION_CIPHER)
            .remove(KEY_SESSION_IV)
            .remove(KEY_GUEST_MODE)
            .commit()
    }

    fun isGuestMode(): Boolean = prefs.getBoolean(KEY_GUEST_MODE, false)

    fun setGuestMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GUEST_MODE, enabled).commit()
    }

    fun isIntroCompleted(): Boolean = prefs.getBoolean(KEY_INTRO_COMPLETED, false)

    fun setIntroCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_INTRO_COMPLETED, completed).apply()
    }

    companion object {
        internal const val PREFS_NAME = "linkup_secure_auth_session"
        internal const val KEY_SESSION_CIPHER = "auth_session_cipher_v1"
        internal const val KEY_SESSION_IV = "auth_session_iv_v1"
        private const val KEY_GUEST_MODE = "auth_guest_mode_v1"
        private const val KEY_INTRO_COMPLETED = "linkup_intro_completed_flag"
    }
}
