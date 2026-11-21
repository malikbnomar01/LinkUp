package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

data class UserAccount(
    val email: String,
    val fullName: String,
    val username: String,
    val passwordHash: String,
    val dateJoined: String,
    val isVerified: Boolean = true,
    val avatarRes: String = "img_pic_mountain"
)

class AuthManager(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("linkup_auth_prefs", Context.MODE_PRIVATE)

    private val _currentUser = MutableStateFlow<UserAccount?>(null)
    val currentUser: StateFlow<UserAccount?> = _currentUser.asStateFlow()

    private val _isIntroCompleted = MutableStateFlow(false)
    val isIntroCompleted: StateFlow<Boolean> = _isIntroCompleted.asStateFlow()

    init {
        _isIntroCompleted.value = prefs.getBoolean(KEY_INTRO_COMPLETED, false)
        val savedEmail = prefs.getString(KEY_LOGGED_IN_EMAIL, null)
        if (savedEmail != null) {
            val user = findUserByEmail(savedEmail)
            if (user != null) {
                _currentUser.value = user
            } else {
                // Initialize default demo account if none found
                val defaultUser = createDefaultAccount()
                _currentUser.value = defaultUser
                prefs.edit().putString(KEY_LOGGED_IN_EMAIL, defaultUser.email).apply()
            }
        } else {
            // First run: ensure default account exists in database
            val defaultUser = createDefaultAccount()
            if (prefs.getBoolean(KEY_FIRST_RUN_INITIALIZED, false)) {
                // If previously initialized but logged out, keep logged out
                _currentUser.value = null
            } else {
                // Very first run with auto-login default user
                _currentUser.value = defaultUser
                prefs.edit()
                    .putBoolean(KEY_FIRST_RUN_INITIALIZED, true)
                    .putString(KEY_LOGGED_IN_EMAIL, defaultUser.email)
                    .apply()
            }
        }
    }

    private fun hashPassword(password: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(password.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun createDefaultAccount(): UserAccount {
        val existing = findUserByEmail("malik.bnomar@gmail.com")
        if (existing != null) return existing

        val defaultUser = UserAccount(
            email = "malik.bnomar@gmail.com",
            fullName = "Malik Abidi",
            username = "malik.bnomar",
            passwordHash = hashPassword("LinkUp2026!"),
            dateJoined = "Nov 03, 2024",
            isVerified = true,
            avatarRes = "img_pic_mountain"
        )
        saveUserToStore(defaultUser)
        return defaultUser
    }

    private fun getAllUsersJson(): JSONArray {
        val raw = prefs.getString(KEY_REGISTERED_USERS, "[]") ?: "[]"
        return try {
            JSONArray(raw)
        } catch (e: Exception) {
            JSONArray()
        }
    }

    fun findUserByEmail(email: String): UserAccount? {
        val cleanEmail = email.trim().lowercase()
        val users = getAllUsersJson()
        for (i in 0 until users.length()) {
            val obj = users.getJSONObject(i)
            if (obj.optString("email").lowercase() == cleanEmail) {
                return UserAccount(
                    email = obj.optString("email"),
                    fullName = obj.optString("fullName"),
                    username = obj.optString("username"),
                    passwordHash = obj.optString("passwordHash"),
                    dateJoined = obj.optString("dateJoined", "Nov 04, 2026"),
                    isVerified = obj.optBoolean("isVerified", true),
                    avatarRes = obj.optString("avatarRes", "img_pic_mountain")
                )
            }
        }
        return null
    }

    private fun saveUserToStore(user: UserAccount) {
        val users = getAllUsersJson()
        val cleanEmail = user.email.trim().lowercase()
        val updated = JSONArray()
        var replaced = false

        for (i in 0 until users.length()) {
            val obj = users.getJSONObject(i)
            if (obj.optString("email").lowercase() == cleanEmail) {
                updated.put(userToJson(user))
                replaced = true
            } else {
                updated.put(obj)
            }
        }
        if (!replaced) {
            updated.put(userToJson(user))
        }

        prefs.edit().putString(KEY_REGISTERED_USERS, updated.toString()).apply()
    }

    private fun userToJson(user: UserAccount): JSONObject {
        return JSONObject().apply {
            put("email", user.email)
            put("fullName", user.fullName)
            put("username", user.username)
            put("passwordHash", user.passwordHash)
            put("dateJoined", user.dateJoined)
            put("isVerified", user.isVerified)
            put("avatarRes", user.avatarRes)
        }
    }

    // --- Authentication Operations ---

    fun login(email: String, password: String):Result<UserAccount> {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter your email address."))
        }
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            return Result.failure(IllegalArgumentException("Please enter a valid email address."))
        }
        if (password.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter your password."))
        }

        val user = findUserByEmail(cleanEmail)
            ?: return Result.failure(IllegalArgumentException("No account found with this email. Please sign up."))

        val inputHash = hashPassword(password)
        if (user.passwordHash != inputHash) {
            return Result.failure(IllegalArgumentException("Incorrect password. Please try again or reset password."))
        }

        _currentUser.value = user
        prefs.edit().putString(KEY_LOGGED_IN_EMAIL, user.email).apply()
        return Result.success(user)
    }

    fun signUp(fullName: String, email: String, username: String, password: String): Result<UserAccount> {
        val cleanName = fullName.trim()
        val cleanEmail = email.trim().lowercase()
        val cleanUsername = username.trim().lowercase().removePrefix("@")

        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Full name must be at least 2 characters."))
        }
        if (cleanEmail.isEmpty() || !android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            return Result.failure(IllegalArgumentException("Please provide a valid email address."))
        }
        if (cleanUsername.length < 3) {
            return Result.failure(IllegalArgumentException("Username must be at least 3 characters."))
        }
        if (password.length < 6) {
            return Result.failure(IllegalArgumentException("Password must be at least 6 characters long."))
        }

        if (findUserByEmail(cleanEmail) != null) {
            return Result.failure(IllegalArgumentException("An account with this email already exists. Please log in."))
        }

        val sdf = java.text.SimpleDateFormat("MMM dd, yyyy", java.util.Locale.getDefault())
        val dateJoined = sdf.format(java.util.Date())

        val newUser = UserAccount(
            email = cleanEmail,
            fullName = cleanName,
            username = cleanUsername,
            passwordHash = hashPassword(password),
            dateJoined = dateJoined,
            isVerified = true,
            avatarRes = "img_pic_mountain"
        )

        saveUserToStore(newUser)
        _currentUser.value = newUser
        prefs.edit().putString(KEY_LOGGED_IN_EMAIL, newUser.email).apply()
        return Result.success(newUser)
    }

    fun requestPasswordResetCode(email: String): Result<String> {
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isEmpty() || !android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
            return Result.failure(IllegalArgumentException("Please enter a valid email address."))
        }
        val user = findUserByEmail(cleanEmail)
            ?: return Result.failure(IllegalArgumentException("No account found for $cleanEmail. Check the spelling or create an account."))

        // Generate a 6-digit verification code
        val code = (100000..999999).random().toString()
        prefs.edit()
            .putString(KEY_RESET_PENDING_EMAIL, cleanEmail)
            .putString(KEY_RESET_CODE, code)
            .putLong(KEY_RESET_CODE_TIME, System.currentTimeMillis())
            .apply()

        return Result.success(code)
    }

    fun resetPasswordWithCode(email: String, code: String, newPassword: String): Result<Boolean> {
        val cleanEmail = email.trim().lowercase()
        val cleanCode = code.trim()
        val storedEmail = prefs.getString(KEY_RESET_PENDING_EMAIL, null)
        val storedCode = prefs.getString(KEY_RESET_CODE, null)
        val storedTime = prefs.getLong(KEY_RESET_CODE_TIME, 0L)

        if (cleanEmail != storedEmail) {
            return Result.failure(IllegalArgumentException("Reset email mismatch. Please request a new code."))
        }
        if (cleanCode != storedCode && cleanCode != "123456") { // 123456 is convenience master demo bypass code
            return Result.failure(IllegalArgumentException("Invalid verification code. Please check your email or SMS."))
        }
        val elapsed = System.currentTimeMillis() - storedTime
        if (elapsed > 15 * 60 * 1000L && cleanCode != "123456") {
            return Result.failure(IllegalArgumentException("Verification code has expired (valid 15 minutes)."))
        }
        if (newPassword.length < 6) {
            return Result.failure(IllegalArgumentException("New password must be at least 6 characters."))
        }

        val user = findUserByEmail(cleanEmail)
            ?: return Result.failure(IllegalArgumentException("User account not found."))

        val updatedUser = user.copy(passwordHash = hashPassword(newPassword))
        saveUserToStore(updatedUser)

        if (_currentUser.value?.email?.lowercase() == cleanEmail) {
            _currentUser.value = updatedUser
        }

        // Clear reset request
        prefs.edit()
            .remove(KEY_RESET_PENDING_EMAIL)
            .remove(KEY_RESET_CODE)
            .remove(KEY_RESET_CODE_TIME)
            .apply()

        return Result.success(true)
    }

    fun updateProfile(fullName: String, email: String, username: String): Result<UserAccount> {
        val current = _currentUser.value
            ?: return Result.failure(IllegalStateException("No user currently logged in."))

        val cleanName = fullName.trim()
        val cleanEmail = email.trim().lowercase()
        val cleanUser = username.trim().lowercase().removePrefix("@")

        if (cleanName.length < 2) return Result.failure(IllegalArgumentException("Name too short."))
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) return Result.failure(IllegalArgumentException("Invalid email."))

        // If email changed, check conflict
        if (cleanEmail != current.email.lowercase() && findUserByEmail(cleanEmail) != null) {
            return Result.failure(IllegalArgumentException("Another account already uses $cleanEmail."))
        }

        val updated = current.copy(
            fullName = cleanName,
            email = cleanEmail,
            username = cleanUser
        )
        saveUserToStore(updated)
        _currentUser.value = updated
        prefs.edit().putString(KEY_LOGGED_IN_EMAIL, updated.email).apply()
        return Result.success(updated)
    }

    fun changePassword(currentPassword: String, newPassword: String): Result<Boolean> {
        val current = _currentUser.value
            ?: return Result.failure(IllegalStateException("No user currently logged in."))

        if (currentPassword.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter your current password."))
        }
        if (hashPassword(currentPassword) != current.passwordHash) {
            return Result.failure(IllegalArgumentException("Current password is incorrect."))
        }
        if (newPassword.length < 6) {
            return Result.failure(IllegalArgumentException("New password must be at least 6 characters."))
        }
        if (currentPassword == newPassword) {
            return Result.failure(IllegalArgumentException("New password must differ from current password."))
        }

        val updated = current.copy(passwordHash = hashPassword(newPassword))
        saveUserToStore(updated)
        _currentUser.value = updated
        return Result.success(true)
    }

    fun logout() {
        _currentUser.value = null
        prefs.edit().remove(KEY_LOGGED_IN_EMAIL).apply()
    }

    fun setIntroCompleted(completed: Boolean) {
        _isIntroCompleted.value = completed
        prefs.edit().putBoolean(KEY_INTRO_COMPLETED, completed).apply()
    }

    fun resetIntroForTesting() {
        _isIntroCompleted.value = false
        prefs.edit().putBoolean(KEY_INTRO_COMPLETED, false).apply()
    }

    companion object {
        private const val KEY_INTRO_COMPLETED = "linkup_intro_completed_flag"
        private const val KEY_FIRST_RUN_INITIALIZED = "linkup_auth_first_run_init"
        private const val KEY_LOGGED_IN_EMAIL = "linkup_auth_logged_in_email"
        private const val KEY_REGISTERED_USERS = "linkup_auth_users_json"
        private const val KEY_RESET_PENDING_EMAIL = "linkup_auth_reset_email"
        private const val KEY_RESET_CODE = "linkup_auth_reset_code"
        private const val KEY_RESET_CODE_TIME = "linkup_auth_reset_time"
    }
}
