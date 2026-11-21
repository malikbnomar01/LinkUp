package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import com.example.data.model.FileItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

data class VaultAuditEntry(
    val timestamp: Long = System.currentTimeMillis(),
    val event: String,
    val type: String, // "AUTH_SUCCESS", "AUTH_FAIL", "IMPORT_COPY", "IMPORT_MOVE", "EXPORT", "DELETE", "SETTINGS"
    val details: String = ""
)

class VaultManager(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("linkup_vault_prefs", Context.MODE_PRIVATE)

    val vaultDir: File by lazy {
        val dir = File(context.filesDir, ".linkup_vault_secure")
        if (!dir.exists()) dir.mkdirs()
        dir
    }

    init {
        SecurityEncryptionHelper.init(context)
        ensureDefaultTrialInitialized()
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
        return if (isTimeOfferActive()) "PREMIUM" else "EXPIRED"
    }

    fun setSubscriptionStatus(status: String) {
        prefs.edit().putString(KEY_SUB_STATUS, status).apply()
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

    /**
     * Checks if current time offer is running.
     * If expiry timestamp has passed or status is EXPIRED, returns false.
     */
    fun isTimeOfferActive(): Boolean {
        val status = prefs.getString(KEY_SUB_STATUS, "PREMIUM")
        if (status == "EXPIRED") return false
        val now = System.currentTimeMillis()
        val expiry = getOfferExpiryTime()
        if (now >= expiry) {
            prefs.edit().putString(KEY_SUB_STATUS, "EXPIRED").apply()
            return false
        }
        return true
    }

    fun isOfferActive(planId: String): Boolean {
        return isTimeOfferActive() && getActiveOfferId() == planId
    }

    /**
     * Rules:
     * 1. Multi-device offer is the exception: ALWAYS available!
     * 2. If a time offer is currently active, all other time offers are locked/unavailable until the active offer expires.
     * 3. When the current offer expires, all other offers reopen!
     */
    fun isPlanAvailable(planId: String): Boolean {
        if (planId == "PLAN_MULTI_DEVICE") return true
        if (!isTimeOfferActive()) return true // All offers reopen once expired
        return getActiveOfferId() == planId // Only current running offer is active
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
    }

    fun expireCurrentOfferForTesting() {
        prefs.edit()
            .putLong(KEY_OFFER_EXPIRY_TIME, System.currentTimeMillis() - 1000L)
            .putString(KEY_SUB_STATUS, "EXPIRED")
            .apply()
        logAudit("Offer Expired (Test)", "SETTINGS", "Current offer expired manually to reopen other offers")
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
    }

    // Subscription Plans Management
    // 1 Month: $4.99 (7 days free)
    // 2 Months + 1 Free Month: $9.99 (7 days free)
    // 6 Months: $19.99 (7 days free)
    // 1 Year: $39.99 (7 days free)
    // Multi-Device Pass: $24.99 per device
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

    // PIN Management
    fun isPinSet(): Boolean {
        return prefs.contains(KEY_PIN)
    }

    fun setPin(pin: String): Boolean {
        if (pin.length < 4 || !pin.all { it.isDigit() }) return false
        prefs.edit().putString(KEY_PIN, hashString(pin)).apply()
        return true
    }

    fun verifyPin(pin: String): Boolean {
        val stored = prefs.getString(KEY_PIN, null) ?: return false
        val matched = stored == hashString(pin)
        if (matched) {
            recordUnlock()
            logAudit("Vault Unlocked", "AUTH_SUCCESS", "Authenticated via Master PIN")
        } else {
            logAudit("Failed PIN Attempt", "AUTH_FAIL", "Invalid PIN entered")
        }
        return matched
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

    // Biometrics
    fun isBiometricsEnabled(): Boolean {
        return prefs.getBoolean(KEY_BIOMETRICS, false)
    }

    fun setBiometricsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRICS, enabled).apply()
        logAudit("Biometrics Changed", "SETTINGS", if (enabled) "Enabled" else "Disabled")
    }

    // App Lock
    fun isAppLockEnabled(): Boolean {
        return prefs.getBoolean(KEY_APP_LOCK, false)
    }

    fun setAppLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_APP_LOCK, enabled).apply()
    }

    // Auto-Lock Timeout: in milliseconds (0 = Immediately, 60000 = 1 min, 300000 = 5 min, 900000 = 15 min)
    fun getAutoLockTimeoutMs(): Long {
        return prefs.getLong(KEY_AUTO_LOCK_TIMEOUT, 60_000L) // Default 1 min
    }

    fun setAutoLockTimeoutMs(timeoutMs: Long) {
        prefs.edit().putLong(KEY_AUTO_LOCK_TIMEOUT, timeoutMs).apply()
        logAudit("Auto-lock Timeout", "SETTINGS", "Set to ${timeoutMs / 60_000} minutes")
    }

    fun recordUnlock() {
        prefs.edit().putLong(KEY_LAST_UNLOCK_TIME, System.currentTimeMillis()).apply()
    }

    fun shouldAutoLock(): Boolean {
        val timeout = getAutoLockTimeoutMs()
        if (timeout == 0L) return true
        val lastUnlock = prefs.getLong(KEY_LAST_UNLOCK_TIME, 0L)
        return (System.currentTimeMillis() - lastUnlock) > timeout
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

    private fun hashString(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val KEY_PIN = "vault_pin_hash"
        private const val KEY_BIOMETRICS = "vault_biometrics_enabled"
        private const val KEY_APP_LOCK = "vault_app_lock_enabled"
        private const val KEY_RECOVERY_PHRASE = "vault_recovery_phrase"
        private const val KEY_AUTO_LOCK_TIMEOUT = "vault_auto_lock_timeout_ms"
        private const val KEY_LAST_UNLOCK_TIME = "vault_last_unlock_time"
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
