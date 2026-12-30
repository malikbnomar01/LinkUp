package com.example.data.vip

import java.util.Locale

enum class VipStatus(val displayLabel: String) {
    FREE("Free Member"),
    VIP("VIP Member"),
    EXPIRED("VIP Membership Expired")
}

enum class VipRegionCurrency(val code: String, val symbol: String) {
    USD("USD", "$"),
    EUR("EUR", "€");

    companion object {
        private val EURO_COUNTRIES = setOf(
            "AT", "BE", "HR", "CY", "EE", "FI", "FR", "DE", "GR", "IE",
            "IT", "LV", "LT", "LU", "MT", "NL", "PT", "SK", "SI", "ES"
        )

        fun detectFromLocale(locale: Locale = Locale.getDefault()): VipRegionCurrency {
            val country = locale.country.uppercase(Locale.ROOT)
            return if (country in EURO_COUNTRIES) EUR else USD
        }
    }
}

enum class VipOffer(
    val id: String,
    val productId: String,
    val title: String,
    val shortTitle: String,
    val durationMonths: Int,
    val priceUsd: String,
    val priceEur: String,
    val priceAmountUsd: Double,
    val priceAmountEur: Double,
    val badgeLabel: String? = null
) {
    VIP_MONTHLY(
        id = "vip_monthly",
        productId = "linkup_vip_monthly",
        title = "VIP Monthly",
        shortTitle = "1 Month",
        durationMonths = 1,
        priceUsd = "$3.99",
        priceEur = "€3.99",
        priceAmountUsd = 3.99,
        priceAmountEur = 3.99,
        badgeLabel = null
    ),
    VIP_6_MONTHS(
        id = "vip_6_months",
        productId = "linkup_vip_6_months",
        title = "VIP 6 Months",
        shortTitle = "6 Months",
        durationMonths = 6,
        priceUsd = "$19.99",
        priceEur = "€19.99",
        priceAmountUsd = 19.99,
        priceAmountEur = 19.99,
        badgeLabel = "POPULAR"
    ),
    VIP_YEARLY(
        id = "vip_yearly",
        productId = "linkup_vip_yearly",
        title = "VIP Yearly",
        shortTitle = "12 Months",
        durationMonths = 12,
        priceUsd = "$34.99",
        priceEur = "€34.99",
        priceAmountUsd = 34.99,
        priceAmountEur = 34.99,
        badgeLabel = "BEST VALUE"
    );

    fun formattedPrice(currency: VipRegionCurrency = VipRegionCurrency.detectFromLocale()): String {
        return when (currency) {
            VipRegionCurrency.USD -> priceUsd
            VipRegionCurrency.EUR -> priceEur
        }
    }

    fun formattedDualPrice(): String = "$priceUsd / $priceEur"

    companion object {
        val ALL_OFFERS: List<VipOffer> = listOf(VIP_MONTHLY, VIP_6_MONTHS, VIP_YEARLY)

        fun fromId(rawId: String?): VipOffer? {
            if (rawId.isNullOrBlank()) return null
            val normalized = rawId.trim().lowercase(Locale.ROOT)
            return when (normalized) {
                VIP_MONTHLY.id, VIP_MONTHLY.productId, "plan_1_month" -> VIP_MONTHLY
                VIP_6_MONTHS.id, VIP_6_MONTHS.productId, "plan_6_months" -> VIP_6_MONTHS
                VIP_YEARLY.id, VIP_YEARLY.productId, "plan_1_year", "vip_12_months" -> VIP_YEARLY
                else -> null
            }
        }
    }
}

data class VipCountdown(
    val months: Int,
    val days: Int,
    val hours: Int,
    val minutes: Int = 0,
    val seconds: Int = 0,
    val remainingMillis: Long = 0L,
    val isExpired: Boolean,
    val expiryEpochMs: Long,
    val formattedExpiryDate: String
) {
    val showMonths: Boolean get() = !isExpired && months > 0
    val showDays: Boolean get() = !isExpired && (months > 0 || days > 0)
    val formattedLiveClock: String
        get() = when {
            isExpired -> "EXPIRED"
            months > 0 -> String.format(Locale.US, "%dmo %dd %02dh %02dm %02ds", months, days, hours, minutes, seconds)
            days > 0 -> String.format(Locale.US, "%dd %02dh %02dm %02ds", days, hours, minutes, seconds)
            else -> String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        }
    val summaryLabel: String
        get() = when {
            isExpired -> "EXPIRED"
            months > 0 -> String.format(Locale.US, "%dmo %dd %02dh %02dm %02ds", months, days, hours, minutes, seconds)
            days > 0 -> String.format(Locale.US, "%dd %02dh %02dm %02ds", days, hours, minutes, seconds)
            else -> String.format(Locale.US, "%02dh %02dm %02ds", hours, minutes, seconds)
        }
}

data class VipPaymentRecord(
    val transactionId: String,
    val offerId: String,
    val productId: String,
    val amountFormatted: String,
    val currencyCode: String,
    val purchasedAtMs: Long,
    val newExpiryMs: Long,
    val status: String, // "VERIFIED", "RENEWED", "RESTORED"
    val verificationSource: String // "GOOGLE_PLAY_VERIFIED", "SERVER_SYNC"
)

data class VipPromoOfferState(
    val promoId: String,
    val title: String,
    val description: String,
    val startedAtMs: Long,
    val expiresAtMs: Long,
    val isExpired: Boolean,
    val expiryNotified: Boolean
)

data class VipMembershipSnapshot(
    val status: VipStatus,
    val activeOffer: VipOffer?,
    val activatedAtMs: Long,
    val expiresAtMs: Long,
    val lastVerifiedAtMs: Long,
    val lastOnlineCheckMs: Long,
    val serverClockOffsetMs: Long,
    val accountId: String,
    val verificationTokenHash: String,
    val needsOnlineVerification: Boolean,
    val isRenewalInProgress: Boolean,
    val countdown: VipCountdown,
    val paymentHistory: List<VipPaymentRecord>,
    val isGuestVip: Boolean = false
) {
    val isVipActive: Boolean get() = status == VipStatus.VIP && (isGuestVip || !countdown.isExpired)
}

object VipConstants {
    /** Exact official 9 VIP tools shown in the VIP tab of ToolsScreen. */
    val OFFICIAL_VIP_TOOL_IDS: Set<String> = linkedSetOf(
        "tasks_tool",
        "hidden_files",
        "app_lock",
        "cast_tool",
        "premium_converter",
        "remote_sharing",
        "block_note",
        "scan_convert",
        "crypted"
    )

    const val FREE_MAX_MUSIC_PLAYLISTS: Int = 3
    const val FREE_MAX_GOOGLE_DRIVE_ACCOUNTS: Int = 1
    const val VIP_MAX_GOOGLE_DRIVE_ACCOUNTS: Int = 5

    /** Check membership entitlement online every 3 days; use cached verified entitlement in between. */
    const val ONLINE_VERIFICATION_INTERVAL_MS: Long = 3L * 24L * 60L * 60L * 1000L

    /** Default promotional banner duration when user opens the promo offer (24 hours, independent from VIP). */
    const val DEFAULT_PROMO_DURATION_MS: Long = 24L * 60L * 60L * 1000L
    const val DEFAULT_PROMO_ID: String = "vip_launch_promo"
    const val DEFAULT_PROMO_TITLE: String = "Limited-Time VIP Spotlight"
    const val DEFAULT_PROMO_DESC: String = "Special reminder window. Standard VIP Monthly, 6 Months, and Yearly plans remain available after it ends."

    /** Firestore collection/subcollection names for account-bound VIP sync. */
    const val COLLECTION_USERS = "users"
    const val SUBCOLLECTION_VIP_MEMBERSHIP = "vip_membership"
    const val DOC_CURRENT_MEMBERSHIP = "current"
    const val SUBCOLLECTION_VIP_PAYMENTS = "vip_payments"
    const val SUBCOLLECTION_VIP_PROMO = "vip_promo"

    /** VIP Golden Theme identifier (active for verified VIP members). */
    const val GOLDEN_VIP_THEME_ID = "golden_vip_theme"

    /** Exclusive home-screen shortcut IDs requiring VIP. */
    val VIP_ONLY_SHORTCUT_IDS: Set<String> = setOf(
        "shortcut_cloud_storage",
        "shortcut_tasks",
        "shortcut_block_note"
    )
}

enum class VipBenefitStatus {
    AVAILABLE,
    COMING_SOON
}

data class VipBenefitItem(
    val id: String,
    val title: String,
    val description: String,
    val badge: String? = null,
    val status: VipBenefitStatus = VipBenefitStatus.AVAILABLE
) {
    val isComingSoon: Boolean get() = status == VipBenefitStatus.COMING_SOON
}

data class VipBenefitCategory(
    val id: String,
    val title: String,
    val subtitle: String,
    val items: List<VipBenefitItem>,
    val isUpcomingSection: Boolean = false
)

/**
 * Single source of truth for categorized LinkUp VIP benefits.
 * Only genuinely working, implemented features are marked AVAILABLE.
 * Planned or unsupported features are clearly separated as COMING_SOON.
 */
object VipBenefitsCatalog {
    val categories: List<VipBenefitCategory> = listOf(
        VipBenefitCategory(
            id = "vip_tools",
            title = "9 Official VIP Tools",
            subtitle = "Core productivity, security, conversion, sharing, and casting tools",
            items = listOf(
                VipBenefitItem("tasks_tool", "Tasks", "Create reminders, recurring schedules, categories, and interactive widgets"),
                VipBenefitItem("hidden_files", "Hidden Items", "Move private files and folders into protected hidden storage"),
                VipBenefitItem("app_lock", "App Lock", "Protect LinkUp with PIN, password, or biometric authentication"),
                VipBenefitItem("cast_tool", "Cast", "Cast local videos, photos, and music to Google Cast and compatible Smart TVs"),
                VipBenefitItem("premium_converter", "Files Converter", "Convert images, audio, and documents between supported formats"),
                VipBenefitItem("remote_sharing", "Remote Share", "Share files across networks with access controls and expiring links"),
                VipBenefitItem("block_note", "Block Note", "Rich-text notebooks with mind maps, sketches, exports, and ZIP backups"),
                VipBenefitItem("scan_convert", "Scan & Convert", "Scan documents with the camera, extract text, and export to PDF or DOCX"),
                VipBenefitItem("crypted", "CRYPTED", "Offline AES-256-GCM encrypted private storage for any file or folder")
            )
        ),
        VipBenefitCategory(
            id = "media_playback",
            title = "Media & Casting",
            subtitle = "Continuous playback and extended music organization",
            items = listOf(
                VipBenefitItem("bg_video", "Background Video Playback", "Keep videos playing while using other apps or with the screen off", badge = "VIP"),
                VipBenefitItem("tv_casting", "Video Casting to TV", "Stream local videos over Wi-Fi to Google Cast and Android TV devices", badge = "VIP"),
                VipBenefitItem(
                    "unlimited_playlists",
                    "Extended Music Playlists",
                    "Create unlimited custom music playlists (Free accounts limited to ${VipConstants.FREE_MAX_MUSIC_PLAYLISTS})"
                )
            )
        ),
        VipBenefitCategory(
            id = "cloud_storage",
            title = "Cloud Storage",
            subtitle = "Expand supported cloud drive capacity inside LinkUp",
            items = listOf(
                VipBenefitItem(
                    "multi_gdrive",
                    "Up to ${VipConstants.VIP_MAX_GOOGLE_DRIVE_ACCOUNTS} Cloud Drives",
                    "Connect up to ${VipConstants.VIP_MAX_GOOGLE_DRIVE_ACCOUNTS} Google Drive accounts (Free accounts support ${VipConstants.FREE_MAX_GOOGLE_DRIVE_ACCOUNTS})"
                )
            )
        ),
        VipBenefitCategory(
            id = "themes_widgets",
            title = "Themes, Shortcuts & Widgets",
            subtitle = "Personalization and fast Android 13+ home-screen access",
            items = listOf(
                VipBenefitItem("golden_theme", "Golden VIP Theme", "Deep black and metallic gold theme synced across LinkUp and widgets", badge = "VIP"),
                VipBenefitItem("vip_shortcuts", "Exclusive Home-Screen Shortcuts", "Quick VIP shortcuts for Cloud Storage, Tasks, and Block Note"),
                VipBenefitItem("vip_widgets", "Exclusive Home-Screen Widgets", "Interactive Tasks and Block Note widgets following your app theme")
            )
        ),
        VipBenefitCategory(
            id = "upcoming",
            title = "Coming Soon",
            subtitle = "Planned enhancements not yet included as active tools",
            isUpcomingSection = true,
            items = listOf(
                VipBenefitItem(
                    "more_cloud_providers",
                    "Additional Cloud Providers",
                    "Support for extra cloud drive services beyond Google Drive is planned for a future release",
                    badge = "COMING SOON",
                    status = VipBenefitStatus.COMING_SOON
                ),
                VipBenefitItem(
                    "cross_device_vip_sync",
                    "Live Cross-Device VIP Sync",
                    "Real-time cloud entitlement syncing across multiple signed-in devices is planned",
                    badge = "COMING SOON",
                    status = VipBenefitStatus.COMING_SOON
                )
            )
        )
    )
}

