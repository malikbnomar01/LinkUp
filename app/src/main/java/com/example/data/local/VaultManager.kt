package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.VisibleForTesting
import com.example.data.model.FileItem
import com.example.data.vip.DefaultVipServerVerifier
import com.example.data.vip.VipConstants
import com.example.data.vip.VipCountdown
import com.example.data.vip.VipCountdownCalculator
import com.example.data.vip.VipMembershipSnapshot
import com.example.data.vip.VipOffer
import com.example.data.vip.VipPaymentRecord
import com.example.data.vip.VipPromoOfferState
import com.example.data.vip.VipPurchaseGuard
import com.example.data.vip.VipStatus
import com.example.data.vip.VipVerificationResult
import com.example.widget.BlockNoteWidgetUpdater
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
    private val authPrefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(AuthSessionStorage.PREFS_NAME, Context.MODE_PRIVATE)
    private val secureRandom = SecureRandom()

    val vaultDir: File by lazy {
        val dir = File(context.filesDir, ".linkup_vault_secure")
        if (!dir.exists()) dir.mkdirs()
        dir
    }

    init {
        SecurityEncryptionHelper.init(context)
        migrateLegacySubscriptionIfNeeded()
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

    private fun migrateLegacySubscriptionIfNeeded() {
        if (prefs.getBoolean(KEY_VIP_MIGRATED_V2, false)) return

        val editor = prefs.edit().putBoolean(KEY_VIP_MIGRATED_V2, true)
        if (!prefs.contains(KEY_SUB_STATUS)) {
            // Fresh install starts strictly as FREE — no automatic 7-day trial.
            editor
                .putString(KEY_SUB_STATUS, VipStatus.FREE.name)
                .putLong(KEY_OFFER_EXPIRY_TIME, 0L)
                .putLong(KEY_VIP_ACTIVATED_AT, 0L)
                .putString(KEY_SELECTED_PLAN, VipOffer.VIP_6_MONTHS.id)
                .remove(KEY_ACTIVE_OFFER_ID)
                .apply()
            return
        }

        val legacyStatus = prefs.getString(KEY_SUB_STATUS, VipStatus.FREE.name) ?: VipStatus.FREE.name
        val mappedOffer = VipOffer.fromId(prefs.getString(KEY_ACTIVE_OFFER_ID, null))
            ?: VipOffer.fromId(prefs.getString(KEY_SELECTED_PLAN, null))
        val legacyExpiry = prefs.getLong(KEY_OFFER_EXPIRY_TIME, 0L)
        val hasVerifiedToken = !prefs.getString(KEY_VIP_TOKEN_HASH, null).isNullOrBlank()

        when {
            legacyStatus == "FREE" -> {
                editor.putString(KEY_SUB_STATUS, VipStatus.FREE.name)
            }
            (legacyStatus == "PREMIUM" || legacyStatus == "VIP") && legacyExpiry > System.currentTimeMillis() && hasVerifiedToken -> {
                editor.putString(KEY_SUB_STATUS, VipStatus.VIP.name)
                mappedOffer?.let {
                    editor.putString(KEY_ACTIVE_OFFER_ID, it.id)
                    editor.putString(KEY_SELECTED_PLAN, it.id)
                }
            }
            (legacyStatus == "PREMIUM" || legacyStatus == "VIP") && legacyExpiry > System.currentTimeMillis() && prefs.contains(KEY_TRIAL_START_TIME) -> {
                // Convert legacy trial/unverified state cleanly to FREE so no unverified trial carries forward as paid VIP.
                editor
                    .putString(KEY_SUB_STATUS, VipStatus.FREE.name)
                    .putLong(KEY_OFFER_EXPIRY_TIME, 0L)
                    .remove(KEY_ACTIVE_OFFER_ID)
            }
            legacyStatus == "EXPIRED" || (legacyExpiry in 1L..System.currentTimeMillis()) -> {
                editor.putString(KEY_SUB_STATUS, VipStatus.EXPIRED.name)
            }
            else -> {
                editor.putString(KEY_SUB_STATUS, VipStatus.FREE.name)
            }
        }
        editor.apply()
    }

    fun getVerifiedNowMs(): Long {
        return System.currentTimeMillis() + prefs.getLong(KEY_VIP_CLOCK_OFFSET_MS, 0L)
    }

    fun isGuestMode(): Boolean = authPrefs.getBoolean(AuthSessionStorage.KEY_GUEST_MODE, false)

    /** Grants VIP membership access while the user is browsing in Guest Mode. */
    fun isGuestVipActive(): Boolean = isGuestMode()

    fun getPaidVipStatus(): VipStatus {
        val raw = prefs.getString(KEY_SUB_STATUS, VipStatus.FREE.name) ?: VipStatus.FREE.name
        val parsed = when (raw.uppercase(java.util.Locale.ROOT)) {
            "VIP", "PREMIUM" -> VipStatus.VIP
            "EXPIRED" -> VipStatus.EXPIRED
            else -> VipStatus.FREE
        }
        if (parsed == VipStatus.FREE) return VipStatus.FREE
        val expiry = getOfferExpiryTime()
        if (parsed == VipStatus.VIP && getVerificationTokenHash().isBlank()) {
            // Tampered or unverified VIP flag without a verified payment token never grants VIP access.
            prefs.edit()
                .putString(KEY_SUB_STATUS, VipStatus.FREE.name)
                .putLong(KEY_OFFER_EXPIRY_TIME, 0L)
                .putLong(KEY_VIP_ACTIVATED_AT, 0L)
                .remove(KEY_ACTIVE_OFFER_ID)
                .apply()
            logAudit("Unverified VIP Rejected", "SETTINGS", "Missing verified payment token; reverted to Free")
            notifyEntitlementChanged()
            return VipStatus.FREE
        }
        if (expiry <= 0L) {
            return if (parsed == VipStatus.EXPIRED) VipStatus.EXPIRED else {
                prefs.edit().putString(KEY_SUB_STATUS, VipStatus.FREE.name).apply()
                notifyEntitlementChanged()
                VipStatus.FREE
            }
        }
        if (getVerifiedNowMs() >= expiry) {
            if (parsed != VipStatus.EXPIRED) {
                prefs.edit().putString(KEY_SUB_STATUS, VipStatus.EXPIRED.name).apply()
                logAudit("VIP Membership Expired", "SETTINGS", "VIP access locked; all user data preserved")
                notifyEntitlementChanged()
            }
            return VipStatus.EXPIRED
        }
        return if (parsed == VipStatus.VIP) VipStatus.VIP else VipStatus.EXPIRED
    }

    fun getVipStatus(): VipStatus =
        if (isGuestVipActive()) VipStatus.VIP else getPaidVipStatus()

    /** Backward-compatible string status: "VIP", "FREE", "EXPIRED". */
    fun getSubscriptionStatus(): String = getVipStatus().name

    /**
     * Restricts direct status writes to non-privileged states ("FREE", "EXPIRED").
     * Activating VIP requires a verified payment through [applyVerifiedVipResult].
     */
    fun setSubscriptionStatus(status: String) {
        when (status.uppercase(java.util.Locale.ROOT)) {
            "VIP", "PREMIUM" -> {
                logAudit("Blocked Unverified VIP Activation", "SETTINGS", "Direct status elevation requires verified payment")
                return
            }
            "EXPIRED" -> {
                prefs.edit()
                    .putString(KEY_SUB_STATUS, VipStatus.EXPIRED.name)
                    .remove(KEY_VIP_TOKEN_HASH)
                    .apply()
                notifyEntitlementChanged()
            }
            else -> {
                prefs.edit()
                    .putString(KEY_SUB_STATUS, VipStatus.FREE.name)
                    .putLong(KEY_OFFER_EXPIRY_TIME, 0L)
                    .putLong(KEY_VIP_ACTIVATED_AT, 0L)
                    .remove(KEY_ACTIVE_OFFER_ID)
                    .remove(KEY_VIP_TOKEN_HASH)
                    .apply()
                notifyEntitlementChanged()
            }
        }
    }

    fun isVipActive(): Boolean = getVipStatus() == VipStatus.VIP

    /** Delegates to centralized VIP entitlement check. */
    fun isPremiumActive(): Boolean = isVipActive()

    fun isSubscriptionExpired(): Boolean = getVipStatus() != VipStatus.VIP

    fun isTimeOfferActive(): Boolean = isVipActive()

    fun isVipTool(toolId: String): Boolean = toolId in VipConstants.OFFICIAL_VIP_TOOL_IDS

    fun canAccessVipTool(toolId: String): Boolean = !isVipTool(toolId) || isVipActive()

    fun getMaxAllowedGoogleDriveAccounts(): Int =
        if (isVipActive()) VipConstants.VIP_MAX_GOOGLE_DRIVE_ACCOUNTS
        else VipConstants.FREE_MAX_GOOGLE_DRIVE_ACCOUNTS

    fun canAddGoogleDriveAccount(activeConnectedCount: Int): Boolean =
        activeConnectedCount < getMaxAllowedGoogleDriveAccounts()

    fun canCreateMusicPlaylist(currentPlaylistCount: Int): Boolean =
        isVipActive() || currentPlaylistCount < VipConstants.FREE_MAX_MUSIC_PLAYLISTS

    fun getTrialStartTime(): Long = prefs.getLong(KEY_VIP_ACTIVATED_AT, 0L)

    fun getVipActivatedAtMs(): Long = prefs.getLong(KEY_VIP_ACTIVATED_AT, 0L)

    fun getOfferExpiryTime(): Long = prefs.getLong(KEY_OFFER_EXPIRY_TIME, 0L)

    fun getActiveOfferId(): String =
        prefs.getString(KEY_ACTIVE_OFFER_ID, "")?.takeIf { it.isNotBlank() } ?: ""

    fun getActiveVipOffer(): VipOffer? = VipOffer.fromId(getActiveOfferId())

    fun getSelectedVipOffer(): VipOffer =
        VipOffer.fromId(prefs.getString(KEY_SELECTED_PLAN, VipOffer.VIP_6_MONTHS.id))
            ?: VipOffer.VIP_6_MONTHS

    fun getSelectedPlanId(): String = getSelectedVipOffer().id

    fun setSelectedPlan(planId: String) {
        val valid = VipOffer.fromId(planId) ?: return
        prefs.edit().putString(KEY_SELECTED_PLAN, valid.id).apply()
    }

    fun getSelectedPlanTitle(): String = getSelectedVipOffer().title

    fun getSelectedPlanPrice(): String = getSelectedVipOffer().formattedPrice()

    fun getVipAccountId(): String = prefs.getString(KEY_VIP_ACCOUNT_ID, "") ?: ""

    fun setVipAccountId(accountId: String) {
        prefs.edit().putString(KEY_VIP_ACCOUNT_ID, accountId.trim()).apply()
    }

    fun getLastVerifiedAtMs(): Long = prefs.getLong(KEY_VIP_LAST_VERIFIED_AT, 0L)

    fun getLastOnlineCheckMs(): Long = prefs.getLong(KEY_VIP_LAST_ONLINE_CHECK_MS, 0L)

    fun getVerificationTokenHash(): String = prefs.getString(KEY_VIP_TOKEN_HASH, "") ?: ""

    fun isOnlineVerificationDue(): Boolean {
        val status = prefs.getString(KEY_SUB_STATUS, VipStatus.FREE.name)
        if (status != VipStatus.VIP.name && status != "PREMIUM") return false
        val lastCheck = getLastOnlineCheckMs()
        if (lastCheck <= 0L) return true
        return (getVerifiedNowMs() - lastCheck) >= VipConstants.ONLINE_VERIFICATION_INTERVAL_MS
    }

    fun getVipCountdown(nowMs: Long = getVerifiedNowMs()): VipCountdown {
        val paidStatus = getPaidVipStatus()
        val expiry = getOfferExpiryTime()
        if (isGuestVipActive() && paidStatus != VipStatus.VIP) {
            return VipCountdown(
                months = 0,
                days = 0,
                hours = 0,
                minutes = 0,
                seconds = 0,
                remainingMillis = 0L,
                isExpired = false,
                expiryEpochMs = 0L,
                formattedExpiryDate = "Guest Access"
            )
        }
        val status = getVipStatus()
        if (status != VipStatus.VIP || expiry <= 0L) {
            return VipCountdown(
                months = 0,
                days = 0,
                hours = 0,
                minutes = 0,
                seconds = 0,
                remainingMillis = 0L,
                isExpired = status == VipStatus.EXPIRED || (expiry > 0L && nowMs >= expiry),
                expiryEpochMs = expiry,
                formattedExpiryDate = VipCountdownCalculator.formatDate(expiry)
            )
        }
        return VipCountdownCalculator.calculateCountdown(nowMs, expiry)
    }

    fun getOfferRemainingDays(): Int {
        val c = getVipCountdown()
        if (c.isExpired) return 0
        val diff = (c.expiryEpochMs - getVerifiedNowMs()).coerceAtLeast(0L)
        return (diff / (1000L * 60L * 60L * 24L)).toInt()
    }

    fun getOfferRemainingFormatted(): String = getVipCountdown().summaryLabel

    fun getFormattedExpiryDate(): String = VipCountdownCalculator.formatDate(getOfferExpiryTime())

    fun getFormattedActivationDate(): String = VipCountdownCalculator.formatDate(getVipActivatedAtMs())

    fun isOfferActive(planId: String): Boolean {
        val target = VipOffer.fromId(planId) ?: return false
        return isVipActive() && getActiveVipOffer() == target
    }

    fun isPlanAvailable(planId: String): Boolean = VipOffer.fromId(planId) != null

    fun isDefaultTrialRunning(): Boolean = false

    fun getVipPaymentHistory(): List<VipPaymentRecord> {
        val raw = prefs.getString(KEY_VIP_PAYMENT_HISTORY, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        VipPaymentRecord(
                            transactionId = obj.optString("transactionId", ""),
                            offerId = obj.optString("offerId", ""),
                            productId = obj.optString("productId", ""),
                            amountFormatted = obj.optString("amountFormatted", ""),
                            currencyCode = obj.optString("currencyCode", "USD"),
                            purchasedAtMs = obj.optLong("purchasedAtMs", 0L),
                            newExpiryMs = obj.optLong("newExpiryMs", 0L),
                            status = obj.optString("status", "VERIFIED"),
                            verificationSource = obj.optString("verificationSource", "GOOGLE_PLAY_VERIFIED")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getProcessedTransactionIds(): Set<String> =
        getVipPaymentHistory().mapNotNull { it.transactionId.takeIf(String::isNotBlank) }.toSet()

    private fun appendPaymentRecord(record: VipPaymentRecord) {
        val current = getVipPaymentHistory().toMutableList()
        if (current.any { it.transactionId == record.transactionId && record.transactionId.isNotBlank() }) {
            return
        }
        current.add(0, record)
        val trimmed = current.take(50)
        val array = JSONArray()
        for (item in trimmed) {
            array.put(
                JSONObject().apply {
                    put("transactionId", item.transactionId)
                    put("offerId", item.offerId)
                    put("productId", item.productId)
                    put("amountFormatted", item.amountFormatted)
                    put("currencyCode", item.currencyCode)
                    put("purchasedAtMs", item.purchasedAtMs)
                    put("newExpiryMs", item.newExpiryMs)
                    put("status", item.status)
                    put("verificationSource", item.verificationSource)
                }
            )
        }
        prefs.edit().putString(KEY_VIP_PAYMENT_HISTORY, array.toString()).apply()
    }

    /**
     * Applies a verified entitlement returned by [com.example.data.vip.VipServerVerifier].
     * Never called directly from an unverified button click in production.
     */
    fun applyVerifiedVipResult(result: VipVerificationResult): Boolean {
        val nowLocal = System.currentTimeMillis()
        return when (result) {
            is VipVerificationResult.VerifiedActive -> {
                if (result.tokenHash.isBlank()) {
                    logAudit("VIP Verification Rejected", "SETTINGS", "Empty verification token hash")
                    return false
                }
                val clockOffset = result.serverNowMs - nowLocal
                if (result.expiresAtMs <= result.serverNowMs) {
                    prefs.edit()
                        .putString(KEY_SUB_STATUS, VipStatus.EXPIRED.name)
                        .putLong(KEY_OFFER_EXPIRY_TIME, result.expiresAtMs)
                        .putLong(KEY_VIP_LAST_VERIFIED_AT, result.serverNowMs)
                        .putLong(KEY_VIP_LAST_ONLINE_CHECK_MS, result.serverNowMs)
                        .putLong(KEY_VIP_CLOCK_OFFSET_MS, clockOffset)
                        .remove(KEY_VIP_TOKEN_HASH)
                        .apply()
                    logAudit("VIP Verification Expired", "SETTINGS", "Received already-expired membership; access locked")
                    notifyEntitlementChanged()
                    return false
                }
                val isFirstActivation = getVipActivatedAtMs() <= 0L || !result.isRenewal
                val activatedAt = if (isFirstActivation) result.activatedAtMs else getVipActivatedAtMs()

                prefs.edit()
                    .putString(KEY_SUB_STATUS, VipStatus.VIP.name)
                    .putString(KEY_ACTIVE_OFFER_ID, result.offer.id)
                    .putString(KEY_SELECTED_PLAN, result.offer.id)
                    .putLong(KEY_VIP_ACTIVATED_AT, activatedAt)
                    .putLong(KEY_OFFER_EXPIRY_TIME, result.expiresAtMs)
                    .putLong(KEY_VIP_LAST_VERIFIED_AT, result.serverNowMs)
                    .putLong(KEY_VIP_LAST_ONLINE_CHECK_MS, result.serverNowMs)
                    .putLong(KEY_VIP_CLOCK_OFFSET_MS, clockOffset)
                    .putString(KEY_VIP_TOKEN_HASH, result.tokenHash)
                    .apply()

                appendPaymentRecord(
                    VipPaymentRecord(
                        transactionId = result.transactionId,
                        offerId = result.offer.id,
                        productId = result.offer.productId,
                        amountFormatted = result.amountFormatted,
                        currencyCode = result.currencyCode,
                        purchasedAtMs = result.serverNowMs,
                        newExpiryMs = result.expiresAtMs,
                        status = if (result.isRenewal) "RENEWED" else "VERIFIED",
                        verificationSource = result.verificationSource
                    )
                )
                logAudit(
                    if (result.isRenewal) "VIP Renewed" else "VIP Activated",
                    "SETTINGS",
                    "${result.offer.title} verified until ${VipCountdownCalculator.formatDate(result.expiresAtMs)}"
                )
                notifyEntitlementChanged()
                true
            }
            is VipVerificationResult.VerifiedExpired -> {
                val clockOffset = result.serverNowMs - nowLocal
                prefs.edit()
                    .putString(KEY_SUB_STATUS, VipStatus.EXPIRED.name)
                    .putLong(KEY_OFFER_EXPIRY_TIME, result.expiredAtMs)
                    .putLong(KEY_VIP_LAST_ONLINE_CHECK_MS, result.serverNowMs)
                    .putLong(KEY_VIP_CLOCK_OFFSET_MS, clockOffset)
                    .remove(KEY_VIP_TOKEN_HASH)
                    .apply()
                logAudit("VIP Expired (Verified)", "SETTINGS", "Access locked; all user data preserved")
                notifyEntitlementChanged()
                false
            }
            is VipVerificationResult.VerifiedFree -> {
                val clockOffset = result.serverNowMs - nowLocal
                prefs.edit()
                    .putString(KEY_SUB_STATUS, VipStatus.FREE.name)
                    .putLong(KEY_VIP_ACTIVATED_AT, 0L)
                    .putLong(KEY_OFFER_EXPIRY_TIME, 0L)
                    .putLong(KEY_VIP_LAST_ONLINE_CHECK_MS, result.serverNowMs)
                    .putLong(KEY_VIP_CLOCK_OFFSET_MS, clockOffset)
                    .remove(KEY_ACTIVE_OFFER_ID)
                    .remove(KEY_VIP_TOKEN_HASH)
                    .apply()
                notifyEntitlementChanged()
                false
            }
            is VipVerificationResult.NetworkFailure,
            is VipVerificationResult.Rejected -> {
                false
            }
        }
    }

    /** Immediately revokes/cancels VIP entitlement without deleting user data. */
    fun cancelOrRevokeVipMembership(reason: String = "Membership cancelled") {
        prefs.edit()
            .putString(KEY_SUB_STATUS, VipStatus.FREE.name)
            .putLong(KEY_VIP_ACTIVATED_AT, 0L)
            .putLong(KEY_OFFER_EXPIRY_TIME, 0L)
            .putLong(KEY_VIP_LAST_VERIFIED_AT, 0L)
            .remove(KEY_ACTIVE_OFFER_ID)
            .remove(KEY_VIP_TOKEN_HASH)
            .apply()
        logAudit("VIP Cancelled", "SETTINGS", reason)
        notifyEntitlementChanged()
    }

    /**
     * Test-only helper preserved for automated unit tests.
     * Production UI strictly uses [VipBillingGateway] + [VipServerVerifier].
     */
    @VisibleForTesting
    fun activateOffer(planId: String) {
        val offer = VipOffer.fromId(planId) ?: return
        val now = getVerifiedNowMs()
        val isRenewal = getOfferExpiryTime() > now
        val newExpiry = VipCountdownCalculator.calculateRenewalExpiry(
            existingExpiryMs = getOfferExpiryTime(),
            verifiedNowMs = now,
            monthsToAdd = offer.durationMonths
        )
        val result = VipVerificationResult.VerifiedActive(
            offer = offer,
            activatedAtMs = now,
            expiresAtMs = newExpiry,
            serverNowMs = now,
            transactionId = "tx_${offer.id}_$now",
            currencyCode = "USD",
            amountFormatted = offer.priceUsd,
            verificationSource = "INTERNAL_VERIFIED",
            tokenHash = DefaultVipServerVerifier.sha256Hex("${getVipAccountId()}:${offer.productId}:$now"),
            isRenewal = isRenewal
        )
        applyVerifiedVipResult(result)
    }

    fun expireCurrentOfferForTesting() {
        prefs.edit()
            .putLong(KEY_OFFER_EXPIRY_TIME, getVerifiedNowMs() - 60_000L)
            .putString(KEY_SUB_STATUS, VipStatus.EXPIRED.name)
            .apply()
        logAudit("VIP Expired (Test)", "SETTINGS", "VIP membership expired manually; data preserved")
        notifyEntitlementChanged()
    }

    fun resetToFreeMembershipForTesting() {
        prefs.edit()
            .putString(KEY_SUB_STATUS, VipStatus.FREE.name)
            .putLong(KEY_VIP_ACTIVATED_AT, 0L)
            .putLong(KEY_OFFER_EXPIRY_TIME, 0L)
            .putLong(KEY_VIP_LAST_VERIFIED_AT, 0L)
            .putLong(KEY_VIP_LAST_ONLINE_CHECK_MS, 0L)
            .putLong(KEY_VIP_CLOCK_OFFSET_MS, 0L)
            .remove(KEY_ACTIVE_OFFER_ID)
            .remove(KEY_VIP_TOKEN_HASH)
            .remove(KEY_VIP_PAYMENT_HISTORY)
            .apply()
        notifyEntitlementChanged()
    }

    // ---- Separate, Persistent Promotional Offer Countdown (NEVER activates/charges a paid plan) ----

    fun startPromoOfferIfNeeded(
        promoId: String = VipConstants.DEFAULT_PROMO_ID,
        durationMs: Long = VipConstants.DEFAULT_PROMO_DURATION_MS,
        nowMs: Long = getVerifiedNowMs()
    ): VipPromoOfferState {
        val existingId = prefs.getString(KEY_PROMO_ID, null)
        val existingExpiry = prefs.getLong(KEY_PROMO_EXPIRES_AT_MS, 0L)
        if (existingId == promoId && existingExpiry > 0L) {
            getPromoOfferState(nowMs)?.let { return it }
        }
        val expiry = nowMs + durationMs.coerceAtLeast(60_000L)
        prefs.edit()
            .putString(KEY_PROMO_ID, promoId)
            .putLong(KEY_PROMO_STARTED_AT_MS, nowMs)
            .putLong(KEY_PROMO_EXPIRES_AT_MS, expiry)
            .putBoolean(KEY_PROMO_EXPIRY_NOTIFIED, false)
            .apply()
        return getPromoOfferState(nowMs) ?: VipPromoOfferState(
            promoId = promoId,
            title = VipConstants.DEFAULT_PROMO_TITLE,
            description = VipConstants.DEFAULT_PROMO_DESC,
            startedAtMs = nowMs,
            expiresAtMs = expiry,
            isExpired = nowMs >= expiry,
            expiryNotified = false
        )
    }

    fun getPromoOfferState(nowMs: Long = getVerifiedNowMs()): VipPromoOfferState? {
        val promoId = prefs.getString(KEY_PROMO_ID, null) ?: return null
        val started = prefs.getLong(KEY_PROMO_STARTED_AT_MS, 0L)
        val expires = prefs.getLong(KEY_PROMO_EXPIRES_AT_MS, 0L)
        if (expires <= 0L) return null
        return VipPromoOfferState(
            promoId = promoId,
            title = VipConstants.DEFAULT_PROMO_TITLE,
            description = VipConstants.DEFAULT_PROMO_DESC,
            startedAtMs = started,
            expiresAtMs = expires,
            isExpired = nowMs >= expires,
            expiryNotified = prefs.getBoolean(KEY_PROMO_EXPIRY_NOTIFIED, false)
        )
    }

    fun consumePromoExpiryNotification(nowMs: Long = getVerifiedNowMs()): Boolean {
        val state = getPromoOfferState(nowMs) ?: return false
        if (state.isExpired && !state.expiryNotified) {
            prefs.edit().putBoolean(KEY_PROMO_EXPIRY_NOTIFIED, true).apply()
            return true
        }
        return false
    }

    fun syncPromoExpiryFromServer(promoId: String, startedAtMs: Long, expiresAtMs: Long) {
        if (expiresAtMs <= 0L) return
        val existingExpiry = prefs.getLong(KEY_PROMO_EXPIRES_AT_MS, 0L)
        // Never extend an already-started local promo countdown beyond the server timestamp.
        val resolvedExpiry = if (existingExpiry in 1L..expiresAtMs) existingExpiry else expiresAtMs
        prefs.edit()
            .putString(KEY_PROMO_ID, promoId)
            .putLong(KEY_PROMO_STARTED_AT_MS, startedAtMs)
            .putLong(KEY_PROMO_EXPIRES_AT_MS, resolvedExpiry)
            .apply()
    }

    fun getVipMembershipSnapshot(nowMs: Long = getVerifiedNowMs()): VipMembershipSnapshot {
        val paidStatus = getPaidVipStatus()
        val status = if (isGuestVipActive()) VipStatus.VIP else paidStatus
        val isGuestVip = isGuestVipActive() && paidStatus != VipStatus.VIP
        val countdown = getVipCountdown(nowMs)
        return VipMembershipSnapshot(
            status = status,
            activeOffer = getActiveVipOffer(),
            activatedAtMs = getVipActivatedAtMs(),
            expiresAtMs = getOfferExpiryTime(),
            lastVerifiedAtMs = getLastVerifiedAtMs(),
            lastOnlineCheckMs = getLastOnlineCheckMs(),
            serverClockOffsetMs = prefs.getLong(KEY_VIP_CLOCK_OFFSET_MS, 0L),
            accountId = getVipAccountId(),
            verificationTokenHash = getVerificationTokenHash(),
            needsOnlineVerification = isOnlineVerificationDue(),
            isRenewalInProgress = purchaseGuard.isInFlight,
            countdown = countdown,
            paymentHistory = getVipPaymentHistory(),
            isGuestVip = isGuestVip
        )
    }

    private fun notifyEntitlementChanged() {
        _entitlementVersion.value = _entitlementVersion.value + 1L
        TasksWidgetUpdater.refreshAllWidgetsAsync(context)
        BlockNoteWidgetUpdater.refreshAllWidgetsAsync(context)
    }

    fun getDeviceSlotCount(): Int {
        return prefs.getInt(KEY_DEVICE_SLOTS, 1)
    }

    fun addDeviceSlot() {
        val current = getDeviceSlotCount()
        prefs.edit().putInt(KEY_DEVICE_SLOTS, current + 1).apply()
        logAudit("Device Slot Updated", "SETTINGS", "Total Authorized Slots: ${current + 1}")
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

    fun verifyCredential(secret: String, markSessionUnlocked: Boolean = false): Boolean {
        if (secret.isBlank()) return false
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
            if (markSessionUnlocked) {
                recordUnlock()
            }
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

    fun isAppLockConfigured(): Boolean {
        return isAppLockEnabled() && (isAnyBiometricEnabled() || hasCredentialSet())
    }

    fun isAuthPending(): Boolean {
        return prefs.getBoolean(KEY_AUTH_PENDING, false)
    }

    fun markAuthPending() {
        prefs.edit().putBoolean(KEY_AUTH_PENDING, true).commit()
    }

    fun setAppLockEnabled(enabled: Boolean) {
        val editor = prefs.edit().putBoolean(KEY_APP_LOCK, enabled)
        if (!enabled) {
            editor.remove(KEY_AUTH_PENDING)
            editor.remove(KEY_LAST_BACKGROUND_TIME)
        }
        editor.commit()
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
            .putBoolean(KEY_AUTH_PENDING, false)
            .commit()
    }

    fun recordBackgrounded() {
        val editor = prefs.edit()
        if (!prefs.contains(KEY_LAST_BACKGROUND_TIME)) {
            editor.putLong(KEY_LAST_BACKGROUND_TIME, System.currentTimeMillis())
        }
        if (isAppLockConfigured() && (getAutoLockTimeoutMs() == 0L || isAuthPending())) {
            editor.putBoolean(KEY_AUTH_PENDING, true)
        }
        editor.commit()
    }

    fun shouldAutoLock(isColdLaunch: Boolean = false): Boolean {
        if (!isAppLockConfigured()) {
            if (isAuthPending()) {
                prefs.edit().remove(KEY_AUTH_PENDING).apply()
            }
            return false
        }
        if (isColdLaunch) {
            markAuthPending()
            return true
        }
        if (isAuthPending()) {
            return true
        }

        val timeout = getAutoLockTimeoutMs()
        if (timeout == 0L) {
            val shouldLock = prefs.getLong(KEY_LAST_BACKGROUND_TIME, 0L) > 0L ||
                prefs.getLong(KEY_LAST_UNLOCK_TIME, 0L) == 0L
            if (shouldLock) {
                markAuthPending()
            }
            return shouldLock
        }
        val bgTime = prefs.getLong(KEY_LAST_BACKGROUND_TIME, 0L)
        if (bgTime <= 0L) return false
        val elapsed = System.currentTimeMillis() - bgTime
        if (elapsed >= timeout) {
            markAuthPending()
            return true
        }
        return false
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
        val purchaseGuard = VipPurchaseGuard()

        internal fun bumpEntitlementVersion() {
            _entitlementVersion.value = _entitlementVersion.value + 1L
        }

        private const val PBKDF2_ITERATIONS = 100_000
        private const val KEY_PIN = "vault_pin_hash"
        private const val KEY_AUTH_METHOD = "vault_auth_method"
        private const val KEY_BIOMETRICS = "vault_biometrics_enabled"
        private const val KEY_FINGERPRINT_ENABLED = "vault_fingerprint_enabled"
        private const val KEY_FACE_ENABLED = "vault_face_enabled"
        private const val KEY_APP_LOCK = "vault_app_lock_enabled"
        private const val KEY_AUTH_PENDING = "vault_app_lock_auth_pending"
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
        private const val KEY_VIP_MIGRATED_V2 = "vault_vip_migrated_v2"
        private const val KEY_VIP_ACTIVATED_AT = "vault_vip_activated_at_ms"
        private const val KEY_VIP_LAST_VERIFIED_AT = "vault_vip_last_verified_at_ms"
        private const val KEY_VIP_LAST_ONLINE_CHECK_MS = "vault_vip_last_online_check_ms"
        private const val KEY_VIP_CLOCK_OFFSET_MS = "vault_vip_clock_offset_ms"
        private const val KEY_VIP_ACCOUNT_ID = "vault_vip_account_id"
        private const val KEY_VIP_TOKEN_HASH = "vault_vip_token_hash"
        private const val KEY_VIP_PAYMENT_HISTORY = "vault_vip_payment_history_json"
        private const val KEY_PROMO_ID = "vault_promo_offer_id"
        private const val KEY_PROMO_STARTED_AT_MS = "vault_promo_started_at_ms"
        private const val KEY_PROMO_EXPIRES_AT_MS = "vault_promo_expires_at_ms"
        private const val KEY_PROMO_EXPIRY_NOTIFIED = "vault_promo_expiry_notified"
    }
}
