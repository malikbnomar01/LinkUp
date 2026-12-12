package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import com.example.data.model.FileItem
import com.example.widget.TasksWidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class AppLockAuthMethod(val displayName: String) {
    PIN("PIN"),
    PASSWORD("Password")
}

data class VaultAuditEntry(
    val timestamp: Long = System.currentTimeMillis(),
    val event: String,
    val type: String, // "AUTH_SUCCESS", "AUTH_FAIL", "IMPORT_COPY", "IMPORT_MOVE", "EXPORT", "DELETE", "SETTINGS"
    val details: String = ""
)

class VaultManager(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("linkup_vault_prefs", Context.MODE_PRIVATE)
    private val secureRandom = SecureRandom()

    val vaultDir: File by lazy {
        val dir = File(context.filesDir, ".linkup_vault_secure")
        if (!dir.exists()) dir.mkdirs()
        dir
    }

    init {
        SecurityEncryptionHelper.init(context)
        ensureDefaultTrialInitialized()
        migrateLegacyBiometricPreferenceIfNeeded()
    }

    private fun migrateLegacyBiometricPreferenceIfNeeded() {
        if (prefs.contains(KEY_BIOMETRICS) &&
            !prefs.contains(KEY_FINGERPRINT_ENABLED) &&
            !prefs.contains(KEY_FACE_ENABLED)
        ) {
            val legacyBio = prefs.getBoolean(KEY_BIOMETRICS, false)
            if (legacyBio) {
                prefs.edit().putBoolean(KEY_FINGERPRINT_ENABLED, true).apply()
            }
        }
    }

    private fun ensureDefaultTrialInitialized() {
        if (!prefs.contains(KEY_TRIAL_START_TIME)) {
            val now = System.currentTimeMillis()
            val sevenDaysMs = 7 * 24 * 60 * 60 * 1000L
            prefs.edit()
                .putLong(KEY_TRIAL_START_TIME, now)
                .putLong(KEY_OFFER_EXPIRY_TIME, now + sevenDaysMs)
                .putString(KEY_ACTIVE_OFFER_ID, "PLAN_3_MONTHS")
                .putString(KEY_SELECTED_PLAN, "PLAN_3_MONTHS")
                .putString(KEY_SUB_STATUS, "PREMIUM")
                .apply()
        }
    }

    // Subscription Status: "PREMIUM", "FREE", "EXPIRED"
    fun getSubscriptionStatus(): String {
        val stored = prefs.getString(KEY_SUB_STATUS, "PREMIUM")
        if (stored == "FREE") return "FREE"
        return if (isTimeOfferActive()) "PREMIUM" else "EXPIRED"
    }

    fun setSubscriptionStatus(status: String) {
        prefs.edit().putString(KEY_SUB_STATUS, status).apply()
        notifyEntitlementChanged()
    }

    fun isPremiumActive(): Boolean {
        return isTimeOfferActive()
    }

    fun isSubscriptionExpired(): Boolean {
        return !isTimeOfferActive()
    }

    // Time-based Offer Lifecycle Management
    fun getTrialStartTime(): Long {
        return prefs.getLong(KEY_TRIAL_START_TIME, System.currentTimeMillis())
    }

    fun getOfferExpiryTime(): Long {
        val defaultExpiry = getTrialStartTime() + (7 * 24 * 60 * 60 * 1000L)
        return prefs.getLong(KEY_OFFER_EXPIRY_TIME, defaultExpiry)
    }

    fun getActiveOfferId(): String {
        return prefs.getString(KEY_ACTIVE_OFFER_ID, getSelectedPlanId()) ?: getSelectedPlanId()
    }

    fun isTimeOfferActive(): Boolean {
        val status = prefs.getString(KEY_SUB_STATUS, "PREMIUM")
        if (status == "EXPIRED" || status == "FREE") return false
        val now = System.currentTimeMillis()
        val expiry = getOfferExpiryTime()
        if (now >= expiry) {
            prefs.edit().putString(KEY_SUB_STATUS, "EXPIRED").apply()
            notifyEntitlementChanged()
            return false
        }
        return true
    }

    fun isOfferActive(planId: String): Boolean {
        return isTimeOfferActive() && getActiveOfferId() == planId
    }

    fun isPlanAvailable(planId: String): Boolean {
        if (planId == "PLAN_MULTI_DEVICE") return true
        if (!isTimeOfferActive()) return true
        return getActiveOfferId() == planId
    }

    fun getOfferRemainingDays(): Int {
        if (!isTimeOfferActive()) return 0
        val diff = getOfferExpiryTime() - System.currentTimeMillis()
        if (diff <= 0) return 0
        return (diff / (1000 * 60 * 60 * 24)).toInt()
    }

    fun getOfferRemainingFormatted(): String {
        if (!isTimeOfferActive()) return "Expired"
        val diff = getOfferExpiryTime() - System.currentTimeMillis()
        if (diff <= 0) return "Expired"
        val days = (diff / (1000 * 60 * 60 * 24)).toInt()
        val hours = ((diff / (1000 * 60 * 60)) % 24).toInt()
        val minutes = ((diff / (1000 * 60)) % 60).toInt()
        return when {
            days > 0 -> "$days day${if (days > 1) "s" else ""} $hours hr${if (hours > 1) "s" else ""} left"
            hours > 0 -> "$hours hr${if (hours > 1) "s" else ""} $minutes min left"
            else -> "$minutes min left"
        }
    }

    fun getFormattedExpiryDate(): String {
        val expiry = getOfferExpiryTime()
        val sdf = java.text.SimpleDateFormat("MMM dd, yyyy", java.util.Locale.getDefault())
        return sdf.format(java.util.Date(expiry))
    }

    fun isDefaultTrialRunning(): Boolean {
        if (!isTimeOfferActive()) return false
        val totalSpan = getOfferExpiryTime() - getTrialStartTime()
        return totalSpan <= (8 * 24 * 60 * 60 * 1000L)
    }

    fun activateOffer(planId: String) {
        val now = System.currentTimeMillis()
        val durationDays = when (planId) {
            "PLAN_1_MONTH" -> 30
            "PLAN_3_MONTHS" -> 90
            "PLAN_6_MONTHS" -> 180
            "PLAN_1_YEAR" -> 365
            else -> 30
        }
        val expiry = now + (durationDays * 24 * 60 * 60 * 1000L)
        prefs.edit()
            .putString(KEY_SELECTED_PLAN, planId)
            .putString(KEY_ACTIVE_OFFER_ID, planId)
            .putLong(KEY_OFFER_EXPIRY_TIME, expiry)
            .putString(KEY_SUB_STATUS, "PREMIUM")
            .apply()
        logAudit("Offer Activated", "SETTINGS", "Plan $planId activated for $durationDays days until $expiry")
        notifyEntitlementChanged()
    }

    fun expireCurrentOfferForTesting() {
        prefs.edit()
            .putLong(KEY_OFFER_EXPIRY_TIME, System.currentTimeMillis() - 1000L)
            .putString(KEY_SUB_STATUS, "EXPIRED")
            .apply()
        logAudit("Offer Expired (Test)", "SETTINGS", "Current offer expired manually to reopen other offers")
        notifyEntitlementChanged()
    }

    fun resetDefaultSevenDayTrial() {
        val now = System.currentTimeMillis()
        val sevenDaysMs = 7 * 24 * 60 * 60 * 1000L
        prefs.edit()
            .putLong(KEY_TRIAL_START_TIME, now)
            .putLong(KEY_OFFER_EXPIRY_TIME, now + sevenDaysMs)
            .putString(KEY_ACTIVE_OFFER_ID, "PLAN_3_MONTHS")
            .putString(KEY_SELECTED_PLAN, "PLAN_3_MONTHS")
            .putString(KEY_SUB_STATUS, "PREMIUM")
            .apply()
        logAudit("Trial Reset", "SETTINGS", "Reset to default 7-day free trial")
        notifyEntitlementChanged()
    }

    private fun notifyEntitlementChanged() {
        _entitlementVersion.value = _entitlementVersion.value + 1L
        TasksWidgetUpdater.refreshAllWidgetsAsync(context)
    }

    fun getSelectedPlanId(): String {
        return prefs.getString(KEY_SELECTED_PLAN, "PLAN_3_MONTHS") ?: "PLAN_3_MONTHS"
    }

    fun setSelectedPlan(planId: String) {
        prefs.edit().putString(KEY_SELECTED_PLAN, planId).apply()
    }

    fun getSelectedPlanTitle(): String {
        return when (getSelectedPlanId()) {
            "PLAN_1_MONTH" -> "1 Month ($4.99/mo)"
            "PLAN_3_MONTHS" -> "2 Months + 1 Month FREE ($9.99)"
            "PLAN_6_MONTHS" -> "6 Months ($19.99)"
            "PLAN_1_YEAR" -> "1 Year ($39.99/yr)"
            "PLAN_MULTI_DEVICE" -> "Multi-Device Pass ($24.99/device)"
            else -> "2 Months + 1 Month FREE ($9.99)"
        }
    }

    fun getSelectedPlanPrice(): String {
        return when (getSelectedPlanId()) {
            "PLAN_1_MONTH" -> "$4.99"
            "PLAN_3_MONTHS" -> "$9.99"
            "PLAN_6_MONTHS" -> "$19.99"
            "PLAN_1_YEAR" -> "$39.99"
            "PLAN_MULTI_DEVICE" -> "$24.99"
            else -> "$9.99"
        }
    }

    fun getDeviceSlotCount(): Int {
        return prefs.getInt(KEY_DEVICE_SLOTS, 2)
    }

    fun addDeviceSlot() {
        val current = getDeviceSlotCount()
        prefs.edit().putInt(KEY_DEVICE_SLOTS, current + 1).apply()
        logAudit("Device License Added", "SETTINGS", "Total Authorized Slots: ${current + 1} ($24.99 paid)")
    }

    // App Lock Auth Method & Credential Management (PBKDF2 salted + Keystore/constant-time verification)
    fun getAuthMethod(): AppLockAuthMethod {
        val raw = prefs.getString(KEY_AUTH_METHOD, AppLockAuthMethod.PIN.name) ?: AppLockAuthMethod.PIN.name
        return runCatching { AppLockAuthMethod.valueOf(raw) }.getOrDefault(AppLockAuthMethod.PIN)
    }

    fun setAuthMethod(method: AppLockAuthMethod) {
        prefs.edit().putString(KEY_AUTH_METHOD, method.name).apply()
        logAudit("Auth Method Changed", "SETTINGS", "Primary credential method: ${method.displayName}")
    }

    fun isPinSet(): Boolean {
        return !prefs.getString(KEY_PIN, null).isNullOrBlank()
    }

    fun hasCredentialSet(): Boolean = isPinSet()

    fun setPin(pin: String): Boolean {
        return setCredential(pin, AppLockAuthMethod.PIN)
    }

    fun setCredential(secret: String, method: AppLockAuthMethod = getAuthMethod()): Boolean {
        val valid = when (method) {
            AppLockAuthMethod.PIN -> secret.length in 4..12 && secret.all { it.isDigit() }
            AppLockAuthMethod.PASSWORD -> secret.length in 4..64 && secret.isNotBlank()
        }
        if (!valid) return false

        val encodedHash = createSaltedPbkdf2Hash(secret)
        prefs.edit()
            .putString(KEY_PIN, encodedHash)
            .putString(KEY_AUTH_METHOD, method.name)
            .remove(KEY_FAILED_ATTEMPTS)
            .remove(KEY_COOLDOWN_UNTIL)
            .apply()
        return true
    }

    fun verifyPin(pin: String): Boolean = verifyCredential(pin)

    fun verifyCredential(secret: String): Boolean {
        if (getRemainingCooldownMs() > 0L) return false
        val stored = prefs.getString(KEY_PIN, null) ?: return false
        val matched = if (stored.startsWith("pbkdf2v1$")) {
            verifySaltedPbkdf2Hash(secret, stored)
        } else {
            // Legacy unsalted SHA-256 fallback; immediately re-hash with salted PBKDF2 on match
            val legacyBytes = MessageDigest.getInstance("SHA-256").digest(secret.toByteArray(Charsets.UTF_8))
            val storedBytes = hexToBytes(stored)
            val ok = storedBytes != null && MessageDigest.isEqual(legacyBytes, storedBytes)
            if (ok) {
                prefs.edit().putString(KEY_PIN, createSaltedPbkdf2Hash(secret)).apply()
            }
            ok
        }

        if (matched) {
            resetFailedAttempts()
            recordUnlock()
            logAudit("App Unlocked", "AUTH_SUCCESS", "Authenticated via ${getAuthMethod().displayName}")
        } else {
            recordFailedAttempt()
            logAudit("Failed Unlock Attempt", "AUTH_FAIL", "Invalid ${getAuthMethod().displayName} entered")
        }
        return matched
    }

    fun getFailedAttemptCount(): Int = prefs.getInt(KEY_FAILED_ATTEMPTS, 0)

    fun getRemainingCooldownMs(): Long {
        val until = prefs.getLong(KEY_COOLDOWN_UNTIL, 0L)
        return (until - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    private fun recordFailedAttempt() {
        val count = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
        val editor = prefs.edit().putInt(KEY_FAILED_ATTEMPTS, count)
        if (count >= 5) {
            editor.putLong(KEY_COOLDOWN_UNTIL, System.currentTimeMillis() + 30_000L)
        }
        editor.apply()
    }

    private fun resetFailedAttempts() {
        prefs.edit()
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_COOLDOWN_UNTIL, 0L)
            .apply()
    }

    fun getStoredPin(): String? {
        return prefs.getString(KEY_PIN, null)
    }

    // Recovery Passphrase
    fun getRecoveryPassphrase(): String {
        var phrase = prefs.getString(KEY_RECOVERY_PHRASE, null)
        if (phrase == null) {
            phrase = "LINKUP-VAULT-SECURE-" + (1000..9999).random()
            prefs.edit().putString(KEY_RECOVERY_PHRASE, phrase).apply()
        }
        return phrase
    }

    fun setRecoveryPassphrase(phrase: String) {
        prefs.edit().putString(KEY_RECOVERY_PHRASE, phrase.trim().uppercase()).apply()
    }

    fun verifyRecoveryPassphrase(inputPhrase: String): Boolean {
        val current = getRecoveryPassphrase()
        return current.equals(inputPhrase.trim(), ignoreCase = true)
    }

    // Separate Fingerprint & Face Biometrics (with combined convenience check)
    fun isFingerprintEnabled(): Boolean {
        return prefs.getBoolean(KEY_FINGERPRINT_ENABLED, prefs.getBoolean(KEY_BIOMETRICS, false))
    }

    fun setFingerprintEnabled(enabled: Boolean) {
        val anyBio = enabled || isFaceEnabled()
        prefs.edit()
            .putBoolean(KEY_FINGERPRINT_ENABLED, enabled)
            .putBoolean(KEY_BIOMETRICS, anyBio)
            .apply()
        logAudit("Fingerprint Auth Changed", "SETTINGS", if (enabled) "Enabled" else "Disabled")
    }

    fun isFaceEnabled(): Boolean {
        return prefs.getBoolean(KEY_FACE_ENABLED, false)
    }

    fun setFaceEnabled(enabled: Boolean) {
        val anyBio = enabled || isFingerprintEnabled()
        prefs.edit()
            .putBoolean(KEY_FACE_ENABLED, enabled)
            .putBoolean(KEY_BIOMETRICS, anyBio)
            .apply()
        logAudit("Face Auth Changed", "SETTINGS", if (enabled) "Enabled" else "Disabled")
    }

    fun isBiometricsEnabled(): Boolean {
        return isFingerprintEnabled() || isFaceEnabled() || prefs.getBoolean(KEY_BIOMETRICS, false)
    }

    fun isAnyBiometricEnabled(): Boolean = isBiometricsEnabled()

    fun setBiometricsEnabled(enabled: Boolean) {
        prefs.edit()
            .putBoolean(KEY_BIOMETRICS, enabled)
            .putBoolean(KEY_FINGERPRINT_ENABLED, enabled)
            .apply()
        if (!enabled) {
            prefs.edit().putBoolean(KEY_FACE_ENABLED, false).apply()
        }
        logAudit("Biometrics Changed", "SETTINGS", if (enabled) "Enabled" else "Disabled")
    }

    // App Lock
    fun isAppLockEnabled(): Boolean {
        return prefs.getBoolean(KEY_APP_LOCK, false)
    }

    fun setAppLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_APP_LOCK, enabled).apply()
        logAudit("App Lock Toggled", "SETTINGS", if (enabled) "Enabled" else "Disabled")
    }

    // Auto-Lock Timeout: in milliseconds (0 = Immediately, 60000 = 1 min, 300000 = 5 min, 900000 = 15 min)
    fun getAutoLockTimeoutMs(): Long {
        return prefs.getLong(KEY_AUTO_LOCK_TIMEOUT, 60_000L)
    }

    fun setAutoLockTimeoutMs(timeoutMs: Long) {
        prefs.edit().putLong(KEY_AUTO_LOCK_TIMEOUT, timeoutMs).apply()
        logAudit("Auto-lock Timeout", "SETTINGS", "Set to ${timeoutMs / 1000} seconds")
    }

    fun recordUnlock() {
        prefs.edit()
            .putLong(KEY_LAST_UNLOCK_TIME, System.currentTimeMillis())
            .remove(KEY_LAST_BACKGROUND_TIME)
            .apply()
    }

    fun recordBackgrounded() {
        if (!prefs.contains(KEY_LAST_BACKGROUND_TIME)) {
            prefs.edit().putLong(KEY_LAST_BACKGROUND_TIME, System.currentTimeMillis()).apply()
        }
    }

    fun shouldAutoLock(isColdLaunch: Boolean = false): Boolean {
        if (!isAppLockEnabled() || !isAnyBiometricEnabled()) return false
        if (isColdLaunch) return true

        val timeout = getAutoLockTimeoutMs()
        if (timeout == 0L) {
            return prefs.getLong(KEY_LAST_BACKGROUND_TIME, 0L) > 0L ||
                prefs.getLong(KEY_LAST_UNLOCK_TIME, 0L) == 0L
        }
        val bgTime = prefs.getLong(KEY_LAST_BACKGROUND_TIME, 0L)
        if (bgTime <= 0L) return false
        return (System.currentTimeMillis() - bgTime) >= timeout
    }

    // Private Folders
    fun getPrivateFolders(): List<String> {
        val defaultFolders = listOf("Personal", "Study", "Important Documents", "Finance")
        val raw = prefs.getString(KEY_PRIVATE_FOLDERS, null) ?: return defaultFolders
        return try {
            val array = JSONArray(raw)
            val list = mutableListOf<String>()
            for (i in 0 until array.length()) {
                list.add(array.getString(i))
            }
            if (list.isEmpty()) defaultFolders else list
        } catch (e: Exception) {
            defaultFolders
        }
    }

    fun addPrivateFolder(folderName: String): Boolean {
        val current = getPrivateFolders().toMutableList()
        val trimmed = folderName.trim()
        if (trimmed.isBlank() || current.contains(trimmed)) return false
        current.add(trimmed)
        val array = JSONArray(current)
        prefs.edit().putString(KEY_PRIVATE_FOLDERS, array.toString()).apply()
        logAudit("Created Folder", "SETTINGS", "Folder: $trimmed")
        return true
    }

    // Security Audit Log (Last 50 events)
    fun logAudit(event: String, type: String, details: String = "") {
        val current = getAuditLogs().toMutableList()
        current.add(0, VaultAuditEntry(System.currentTimeMillis(), event, type, details))
        if (current.size > 50) {
            current.removeAt(current.lastIndex)
        }
        val array = JSONArray()
        for (item in current) {
            val obj = JSONObject()
            obj.put("timestamp", item.timestamp)
            obj.put("event", item.event)
            obj.put("type", item.type)
            obj.put("details", item.details)
            array.put(obj)
        }
        prefs.edit().putString(KEY_AUDIT_LOGS, array.toString()).apply()
    }

    fun getAuditLogs(): List<VaultAuditEntry> {
        val raw = prefs.getString(KEY_AUDIT_LOGS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            val list = mutableListOf<VaultAuditEntry>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    VaultAuditEntry(
                        timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                        event = obj.optString("event", "Event"),
                        type = obj.optString("type", "INFO"),
                        details = obj.optString("details", "")
                    )
                )
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun clearAuditLogs() {
        prefs.edit().remove(KEY_AUDIT_LOGS).apply()
    }

    // Legacy file operations in .linkup_vault_secure
    fun getVaultFiles(): List<FileItem> {
        val files = vaultDir.listFiles() ?: return emptyList()
        return files.map { file ->
            val origName = file.name.removePrefix("enc_")
            val ext = origName.substringAfterLast(".", "")
            FileItem(
                id = file.absolutePath,
                name = origName,
                path = file.absolutePath,
                sizeBytes = file.length(),
                modifiedTime = file.lastModified(),
                isDirectory = file.isDirectory,
                extension = ext,
                isInVault = true
            )
        }
    }

    fun moveToVault(sourceFile: File): Boolean {
        if (!sourceFile.exists() || !sourceFile.isFile) return false
        val destFile = File(vaultDir, "enc_${sourceFile.name}.gcm")
        val encrypted = SecurityEncryptionHelper.encryptFile(sourceFile, destFile)
        if (!encrypted) return false
        logAudit("Encrypted File Imported", "IMPORT_MOVE", "AES-256-GCM encrypted ${sourceFile.name}")
        return true
    }

    fun restoreFromVault(vaultFile: File, destDir: File): Boolean {
        if (!vaultFile.exists()) return false
        val origName = vaultFile.name.removePrefix("enc_").removeSuffix(".gcm")
        val restored = File(destDir, origName)
        val ok = SecurityEncryptionHelper.decryptFile(vaultFile, restored)
        if (ok) {
            logAudit("Encrypted File Exported", "EXPORT", "Decrypted ${restored.name}")
        }
        return ok
    }

    private fun createSaltedPbkdf2Hash(secret: String): String {
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val (algorithm, derived) = deriveKey(secret, salt, PBKDF2_ITERATIONS, preferredAlg = null)
        val saltHex = salt.joinToString("") { "%02x".format(it) }
        val hashHex = derived.joinToString("") { "%02x".format(it) }
        return "pbkdf2v1$$algorithm$$PBKDF2_ITERATIONS$$saltHex$$hashHex"
    }

    private fun verifySaltedPbkdf2Hash(secret: String, encoded: String): Boolean {
        val parts = encoded.split('$')
        if (parts.size != 5 || parts[0] != "pbkdf2v1") return false
        val alg = parts[1]
        val iterations = parts[2].toIntOrNull() ?: return false
        val salt = hexToBytes(parts[3]) ?: return false
        val expected = hexToBytes(parts[4]) ?: return false
        val (_, derived) = deriveKey(secret, salt, iterations, preferredAlg = alg)
        return MessageDigest.isEqual(derived, expected)
    }

    private fun deriveKey(
        secret: String,
        salt: ByteArray,
        iterations: Int,
        preferredAlg: String?
    ): Pair<String, ByteArray> {
        val algorithms = if (preferredAlg != null) {
            listOf(preferredAlg)
        } else {
            listOf("PBKDF2WithHmacSHA256", "PBKDF2WithHmacSHA1")
        }
        var lastError: Throwable? = null
        for (alg in algorithms) {
            try {
                val factory = SecretKeyFactory.getInstance(alg)
                val spec = PBEKeySpec(secret.toCharArray(), salt, iterations, 256)
                val key = factory.generateSecret(spec).encoded
                spec.clearPassword()
                return alg to key
            } catch (e: NoSuchAlgorithmException) {
                lastError = e
            }
        }
        throw IllegalStateException("No PBKDF2 algorithm available", lastError)
    }

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        return try {
            ByteArray(hex.length / 2) { i ->
                hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private val _entitlementVersion = MutableStateFlow(0L)
        val entitlementVersion: StateFlow<Long> = _entitlementVersion.asStateFlow()

        private const val PBKDF2_ITERATIONS = 100_000
        private const val KEY_PIN = "vault_pin_hash"
        private const val KEY_AUTH_METHOD = "vault_auth_method"
        private const val KEY_BIOMETRICS = "vault_biometrics_enabled"
        private const val KEY_FINGERPRINT_ENABLED = "vault_fingerprint_enabled"
        private const val KEY_FACE_ENABLED = "vault_face_enabled"
        private const val KEY_APP_LOCK = "vault_app_lock_enabled"
        private const val KEY_RECOVERY_PHRASE = "vault_recovery_phrase"
        private const val KEY_AUTO_LOCK_TIMEOUT = "vault_auto_lock_timeout_ms"
        private const val KEY_LAST_UNLOCK_TIME = "vault_last_unlock_time"
        private const val KEY_LAST_BACKGROUND_TIME = "vault_last_background_time"
        private const val KEY_FAILED_ATTEMPTS = "vault_failed_attempts"
        private const val KEY_COOLDOWN_UNTIL = "vault_cooldown_until_ms"
        private const val KEY_PRIVATE_FOLDERS = "vault_private_folders_list"
        private const val KEY_AUDIT_LOGS = "vault_audit_logs_json"
        private const val KEY_SUB_STATUS = "vault_subscription_status"
        private const val KEY_SELECTED_PLAN = "vault_selected_plan_id"
        private const val KEY_DEVICE_SLOTS = "vault_authorized_device_slots"
        private const val KEY_TRIAL_START_TIME = "vault_trial_start_time"
        private const val KEY_OFFER_EXPIRY_TIME = "vault_offer_expiry_time"
        private const val KEY_ACTIVE_OFFER_ID = "vault_active_offer_id"
    }
}
