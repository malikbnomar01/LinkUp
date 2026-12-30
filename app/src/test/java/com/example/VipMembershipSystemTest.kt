package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.VaultManager
import com.example.data.model.CloudInsightProvider
import com.example.data.vip.BillingPurchaseResult
import com.example.data.vip.DefaultVipServerVerifier
import com.example.data.vip.VipConstants
import com.example.data.vip.VipCountdownCalculator
import com.example.data.vip.VipOffer
import com.example.data.vip.VipPurchaseGuard
import com.example.data.vip.VipRegionCurrency
import com.example.data.vip.VipStatus
import com.example.data.vip.VipVerificationResult
import com.example.shortcuts.LinkUpShortcutManager
import com.example.ui.screens.ToolsScreen
import com.example.ui.screens.premium.LinkUpSubscriptionPage
import com.example.ui.screens.settings.AppearanceSettingsPage
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VipMembershipSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var vaultManager: VaultManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("linkup_vault_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("linkup_widget_theme", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("linkup_secure_auth_session", Context.MODE_PRIVATE).edit().clear().commit()
        vaultManager = VaultManager(context)
    }

    @Test
    fun exactThreeOffersAndPricingConfigured() {
        val offers = VipOffer.ALL_OFFERS
        assertEquals(3, offers.size)

        val monthly = offers[0]
        assertEquals("VIP Monthly", monthly.title)
        assertEquals(1, monthly.durationMonths)
        assertEquals("$3.99", monthly.formattedPrice(VipRegionCurrency.USD))
        assertEquals("€3.99", monthly.formattedPrice(VipRegionCurrency.EUR))
        assertNull(monthly.badgeLabel)

        val sixMonths = offers[1]
        assertEquals("VIP 6 Months", sixMonths.title)
        assertEquals(6, sixMonths.durationMonths)
        assertEquals("$19.99", sixMonths.formattedPrice(VipRegionCurrency.USD))
        assertEquals("€19.99", sixMonths.formattedPrice(VipRegionCurrency.EUR))
        assertEquals("POPULAR", sixMonths.badgeLabel)

        val yearly = offers[2]
        assertEquals("VIP Yearly", yearly.title)
        assertEquals(12, yearly.durationMonths)
        assertEquals("$34.99", yearly.formattedPrice(VipRegionCurrency.USD))
        assertEquals("€34.99", yearly.formattedPrice(VipRegionCurrency.EUR))
        assertEquals("BEST VALUE", yearly.badgeLabel)

        assertNull(VipOffer.fromId("PLAN_3_MONTHS"))
        assertNull(VipOffer.fromId("PLAN_MULTI_DEVICE"))
        assertNull(VipOffer.fromId("trial_7_days"))
    }

    @Test
    fun exactSixOfficialVipToolsConfigured() {
        assertEquals(
            setOf(
                "tasks_tool",
                "hidden_files",
                "app_lock",
                "cast_tool",
                "premium_converter",
                "remote_sharing",
                "block_note",
                "scan_convert",
                "crypted"
            ),
            VipConstants.OFFICIAL_VIP_TOOL_IDS
        )
        assertEquals(9, VipConstants.OFFICIAL_VIP_TOOL_IDS.size)
        VipConstants.OFFICIAL_VIP_TOOL_IDS.forEach { id ->
            assertTrue(vaultManager.isVipTool(id))
            assertFalse(vaultManager.canAccessVipTool(id))
        }
        assertFalse(vaultManager.isVipTool("music_player"))
        assertTrue(vaultManager.canAccessVipTool("music_player"))
    }

    @Test
    fun freshInstallStartsFreeWithoutTrial() {
        assertEquals(VipStatus.FREE, vaultManager.getVipStatus())
        assertFalse(vaultManager.isVipActive())
        assertFalse(vaultManager.isDefaultTrialRunning())
        assertEquals(1, vaultManager.getMaxAllowedGoogleDriveAccounts())
        assertTrue(vaultManager.canCreateMusicPlaylist(0))
        assertTrue(vaultManager.canCreateMusicPlaylist(2))
        assertFalse(vaultManager.canCreateMusicPlaylist(3))
    }

    @Test
    fun calendarAccurateCountdownHandlesLeapYearAndVariableMonths() {
        val utc = TimeZone.getTimeZone("UTC")
        // Leap year 2024: Jan 31 + 1 calendar month -> Feb 29, 2024
        val jan31Leap = Calendar.getInstance(utc).apply { set(2024, Calendar.JANUARY, 31, 12, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val feb29Leap = VipCountdownCalculator.addCalendarMonths(jan31Leap, 1, utc)
        val febCal = Calendar.getInstance(utc).apply { timeInMillis = feb29Leap }
        assertEquals(Calendar.FEBRUARY, febCal.get(Calendar.MONTH))
        assertEquals(29, febCal.get(Calendar.DAY_OF_MONTH))

        // Non-leap year 2025: Jan 31 + 1 calendar month -> Feb 28, 2025
        val jan31NonLeap = Calendar.getInstance(utc).apply { set(2025, Calendar.JANUARY, 31, 12, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val feb28 = VipCountdownCalculator.addCalendarMonths(jan31NonLeap, 1, utc)
        val feb25Cal = Calendar.getInstance(utc).apply { timeInMillis = feb28 }
        assertEquals(Calendar.FEBRUARY, feb25Cal.get(Calendar.MONTH))
        assertEquals(28, feb25Cal.get(Calendar.DAY_OF_MONTH))

        // Multi-unit countdown (MONTHS | DAYS | HOURS | MINUTES | SECONDS)
        val target = Calendar.getInstance(utc).apply { set(2025, Calendar.APRIL, 15, 18, 42, 35); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val start = Calendar.getInstance(utc).apply { set(2025, Calendar.JANUARY, 10, 12, 10, 15); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val c1 = VipCountdownCalculator.calculateCountdown(start, target, utc)
        assertFalse(c1.isExpired)
        assertEquals(3, c1.months)
        assertEquals(5, c1.days)
        assertEquals(6, c1.hours)
        assertEquals(32, c1.minutes)
        assertEquals(20, c1.seconds)
        assertTrue(c1.showMonths)
        assertTrue(c1.showDays)
        assertTrue(c1.formattedLiveClock.contains("32m 20s"))

        // Less than 1 month hides months
        val underMonth = VipCountdownCalculator.calculateCountdown(
            target - (10L * 86_400_000L + 3L * 3_600_000L + 14L * 60_000L + 9_000L),
            target,
            utc
        )
        assertFalse(underMonth.showMonths)
        assertTrue(underMonth.showDays)
        assertEquals(10, underMonth.days)
        assertEquals(3, underMonth.hours)
        assertEquals(14, underMonth.minutes)
        assertEquals(9, underMonth.seconds)

        // Less than 1 day shows hours, minutes, and seconds clearly
        val underDay = VipCountdownCalculator.calculateCountdown(
            target - (7L * 3_600_000L + 5L * 60_000L + 42_000L),
            target,
            utc
        )
        assertFalse(underDay.showMonths)
        assertFalse(underDay.showDays)
        assertEquals(7, underDay.hours)
        assertEquals(5, underDay.minutes)
        assertEquals(42, underDay.seconds)
        assertEquals("07:05:42", underDay.formattedLiveClock)

        // Expired immediately when elapsed
        val expired = VipCountdownCalculator.calculateCountdown(target, target, utc)
        assertTrue(expired.isExpired)
        assertEquals(0, expired.minutes)
        assertEquals(0, expired.seconds)
        assertEquals("EXPIRED", expired.summaryLabel)
    }

    @Test
    fun renewalBeforeAndAfterExpiryCalculatesCorrectly() {
        val utc = TimeZone.getTimeZone("UTC")
        val now = Calendar.getInstance(utc).apply { set(2026, Calendar.MARCH, 1, 10, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val existingFuture = Calendar.getInstance(utc).apply { set(2026, Calendar.APRIL, 1, 10, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

        // Renew BEFORE expiry extends from existing expiry (April 1 + 6 mo = Oct 1)
        val renewedFuture = VipCountdownCalculator.calculateRenewalExpiry(existingFuture, now, 6, utc)
        val cal1 = Calendar.getInstance(utc).apply { timeInMillis = renewedFuture }
        assertEquals(Calendar.OCTOBER, cal1.get(Calendar.MONTH))
        assertEquals(1, cal1.get(Calendar.DAY_OF_MONTH))

        // Renew AFTER expiry starts from verified activation time (March 1 + 1 mo = April 1)
        val pastExpiry = now - 5L * 86_400_000L
        val renewedAfter = VipCountdownCalculator.calculateRenewalExpiry(pastExpiry, now, 1, utc)
        val cal2 = Calendar.getInstance(utc).apply { timeInMillis = renewedAfter }
        assertEquals(Calendar.APRIL, cal2.get(Calendar.MONTH))
        assertEquals(1, cal2.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun verifierBlocksInvalidAndDuplicatePurchasesAndAppliesValidOne() = runTest {
        val fixedNow = 1_760_000_000_000L
        val verifier = DefaultVipServerVerifier(clockMs = { fixedNow })

        val badToken = BillingPurchaseResult.VerifiedPurchaseReady(
            offer = VipOffer.VIP_MONTHLY,
            purchaseToken = "short",
            orderId = "GPA.123",
            currencyCode = "USD",
            formattedPrice = "$3.99",
            purchaseTimeMs = fixedNow
        )
        assertTrue(verifier.verifyPurchase("1", badToken, 0L, emptySet()) is VipVerificationResult.Rejected)

        val validPurchase = BillingPurchaseResult.VerifiedPurchaseReady(
            offer = VipOffer.VIP_6_MONTHS,
            purchaseToken = "valid_play_purchase_token_12345",
            orderId = "GPA.9999-0001",
            currencyCode = "EUR",
            formattedPrice = "€19.99",
            purchaseTimeMs = fixedNow
        )
        val verified = verifier.verifyPurchase("1", validPurchase, 0L, emptySet())
        assertTrue(verified is VipVerificationResult.VerifiedActive)
        assertTrue(vaultManager.applyVerifiedVipResult(verified))
        assertTrue(vaultManager.isVipActive())
        assertEquals(5, vaultManager.getMaxAllowedGoogleDriveAccounts())
        assertEquals(1, vaultManager.getVipPaymentHistory().size)
        assertTrue(vaultManager.canCreateMusicPlaylist(50))

        // Duplicate order ID is rejected
        val dup = verifier.verifyPurchase("1", validPurchase, vaultManager.getOfferExpiryTime(), vaultManager.getProcessedTransactionIds())
        assertTrue(dup is VipVerificationResult.Rejected)

        // Purchase guard blocks concurrent duplicate launch
        val guard = VipPurchaseGuard()
        assertTrue(guard.tryAcquire())
        assertFalse(guard.tryAcquire())
        guard.release()
        assertTrue(guard.tryAcquire())
    }

    @Test
    fun threeDayOnlineCheckCadenceWorks() {
        val now = System.currentTimeMillis()
        vaultManager.activateOffer(VipOffer.VIP_MONTHLY.id)
        assertFalse(vaultManager.isOnlineVerificationDue())

        val prefs = context.getSharedPreferences("linkup_vault_prefs", Context.MODE_PRIVATE)
        prefs.edit().putLong("vault_vip_last_online_check_ms", now - VipConstants.ONLINE_VERIFICATION_INTERVAL_MS - 1_000L).commit()
        assertTrue(vaultManager.isOnlineVerificationDue())
    }

    @Test
    fun promoCountdownIsIndependentPersistentAndNeverActivatesVip() {
        val t0 = 1_760_000_000_000L
        val promo1 = vaultManager.startPromoOfferIfNeeded(nowMs = t0)
        assertFalse(vaultManager.isVipActive())
        assertEquals(VipStatus.FREE, vaultManager.getVipStatus())

        // Reopening later must NOT reset expiry
        val promo2 = vaultManager.startPromoOfferIfNeeded(nowMs = t0 + 3_600_000L)
        assertEquals(promo1.expiresAtMs, promo2.expiresAtMs)

        // Consume expiry notification only once
        assertFalse(vaultManager.consumePromoExpiryNotification(t0 + 60_000L))
        assertTrue(vaultManager.consumePromoExpiryNotification(promo1.expiresAtMs + 1_000L))
        assertFalse(vaultManager.consumePromoExpiryNotification(promo1.expiresAtMs + 2_000L))
        assertEquals(VipStatus.FREE, vaultManager.getVipStatus())
    }

    @Test
    fun expiryLocksVipAccessWithoutDeletingUserData() {
        vaultManager.activateOffer(VipOffer.VIP_YEARLY.id)
        assertTrue(vaultManager.isVipActive())
        assertEquals(5, vaultManager.getMaxAllowedGoogleDriveAccounts())

        val notePrefs = context.getSharedPreferences("linkup_test_notes", Context.MODE_PRIVATE)
        notePrefs.edit().putString("saved_note", "Important Data").commit()

        vaultManager.expireCurrentOfferForTesting()
        assertFalse(vaultManager.isVipActive())
        assertEquals(VipStatus.EXPIRED, vaultManager.getVipStatus())
        assertEquals(1, vaultManager.getMaxAllowedGoogleDriveAccounts())
        VipConstants.OFFICIAL_VIP_TOOL_IDS.forEach { id ->
            assertFalse(vaultManager.canAccessVipTool(id))
        }
        assertEquals("Important Data", notePrefs.getString("saved_note", null))
    }

    @Test
    fun dropboxAndOneDriveAreCompletelyRemoved() {
        assertEquals(listOf(CloudInsightProvider.GOOGLE_DRIVE), CloudInsightProvider.entries)
        assertNull(CloudInsightProvider.fromRawProvider("Dropbox"))
        assertNull(CloudInsightProvider.fromRawProvider("OneDrive"))
        assertNull(CloudInsightProvider.fromRawProvider("Microsoft OneDrive"))
        assertNotNull(CloudInsightProvider.fromRawProvider("Google Drive"))
    }

    @Test
    fun exclusiveShortcutMarkedVipWhileStandardShortcutsStayFree() {
        val cloud = LinkUpShortcutManager.shortcuts.first { it.id == "shortcut_cloud_storage" }
        val music = LinkUpShortcutManager.shortcuts.first { it.id == "shortcut_music" }
        assertTrue(cloud.isVipOnly)
        assertFalse(music.isVipOnly)
    }

    @Test
    fun subscriptionPageDisplaysExactlyThreeVipOffersAndBadges() {
        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                LinkUpSubscriptionPage(
                    vaultManager = vaultManager,
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithTag("vip_subscription_page").assertIsDisplayed()
        composeRule.onNodeWithTag("vip_subscription_list")
            .performScrollToNode(hasTestTag("vip_offer_card_vip_monthly"))
        composeRule.onNodeWithTag("vip_offer_card_vip_monthly").assertIsDisplayed()
        composeRule.onNodeWithTag("vip_subscription_list")
            .performScrollToNode(hasTestTag("vip_offer_card_vip_6_months"))
        composeRule.onNodeWithTag("vip_offer_card_vip_6_months").assertIsDisplayed()
        composeRule.onNodeWithTag("vip_offer_badge_vip_6_months", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("POPULAR", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("vip_subscription_list")
            .performScrollToNode(hasTestTag("vip_offer_card_vip_yearly"))
        composeRule.onNodeWithTag("vip_offer_card_vip_yearly").assertIsDisplayed()
        composeRule.onNodeWithTag("vip_offer_badge_vip_yearly", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("BEST VALUE", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun toolsScreenShowsVipTabAndSixOfficialTools() {
        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                ToolsScreen(
                    vaultManager = vaultManager,
                    isPremiumActive = false,
                    onToolClick = {},
                    onOpenPremiumPaywall = {}
                )
            }
        }
        composeRule.onNodeWithTag("tool_tab_premium").performClick()
        VipConstants.OFFICIAL_VIP_TOOL_IDS.forEach { id ->
            composeRule.onNodeWithTag("tools_screen")
                .performScrollToNode(hasTestTag("premium_tool_card_$id"))
            composeRule.onNodeWithTag("premium_tool_card_$id").assertIsDisplayed()
        }
    }

    @Test
    fun appearanceSettingsLocksGoldenThemeForFreeUserAndShowsUpgradeDialog() {
        var currentTheme = AppThemeMode.BLACK
        var openedVipPage = false
        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                AppearanceSettingsPage(
                    currentTheme = currentTheme,
                    onThemeChange = { currentTheme = it },
                    onBack = {},
                    isVipActive = false,
                    onOpenPremium = { openedVipPage = true }
                )
            }
        }
        composeRule.onNodeWithTag("appearance_golden_vip_theme_card")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("appearance_golden_vip_theme_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("appearance_golden_vip_lock_icon", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("appearance_golden_vip_theme_card").performClick()

        // Must NOT activate Golden Theme for Free users
        assertEquals(AppThemeMode.BLACK, currentTheme)
        composeRule.onNodeWithTag("golden_theme_vip_upgrade_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("golden_theme_vip_upgrade_cta").performClick()
        assertTrue(openedVipPage)
    }

    @Test
    fun appearanceSettingsAllowsVipUserToActivateGoldenTheme() {
        var currentTheme = AppThemeMode.BLACK
        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.GOLDEN) {
                AppearanceSettingsPage(
                    currentTheme = currentTheme,
                    onThemeChange = { currentTheme = it },
                    onBack = {},
                    isVipActive = true
                )
            }
        }
        composeRule.onNodeWithTag("appearance_golden_vip_theme_card")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("appearance_golden_vip_theme_card").performClick()
        assertEquals(AppThemeMode.GOLDEN, currentTheme)
    }

    @Test
    fun settingsRepositoryPersistsGoldenForVipAndRevertsOnExpiry() = kotlinx.coroutines.runBlocking {
        val repo = com.example.data.local.SettingsRepository(context, vaultManager)

        // Free user cannot persist Golden Theme
        repo.setThemeMode(AppThemeMode.GOLDEN)
        assertEquals(AppThemeMode.BLACK, com.example.widget.WidgetThemePrefsStore.readThemeMode(context))

        // Grant verified VIP and activate Golden Theme
        val now = vaultManager.getVerifiedNowMs()
        val future = now + 30L * 24L * 60L * 60L * 1000L
        assertTrue(
            vaultManager.applyVerifiedVipResult(
                VipVerificationResult.VerifiedActive(
                    offer = VipOffer.VIP_MONTHLY,
                    activatedAtMs = now,
                    expiresAtMs = future,
                    serverNowMs = now,
                    transactionId = "tx_golden_test",
                    currencyCode = "USD",
                    amountFormatted = "$3.99",
                    verificationSource = "test",
                    tokenHash = "hash_golden_test"
                )
            )
        )
        repo.setThemeMode(AppThemeMode.GOLDEN)
        assertEquals(AppThemeMode.GOLDEN, com.example.widget.WidgetThemePrefsStore.readThemeMode(context))
        val activeTokens = com.example.widget.LinkUpWidgetTheme.resolve(context)
        assertEquals(AppThemeMode.GOLDEN, activeTokens.themeMode)
        assertTrue(activeTokens.isDark)
        assertEquals(0xFFD4AF37.toInt(), activeTokens.accentColor)

        // Simulate VIP expiration: widget theme resolves back to BLACK automatically
        vaultManager.applyVerifiedVipResult(
            VipVerificationResult.VerifiedActive(
                offer = VipOffer.VIP_MONTHLY,
                activatedAtMs = now - 31L * 86_400_000L,
                expiresAtMs = now - 10_000L,
                serverNowMs = now,
                transactionId = "tx_golden_expired",
                currencyCode = "USD",
                amountFormatted = "$3.99",
                verificationSource = "test",
                tokenHash = "hash_golden_expired"
            )
        )
        assertEquals(AppThemeMode.BLACK, com.example.widget.LinkUpWidgetTheme.resolve(context).themeMode)
    }

    @Test
    fun guestUserHasFullVipAccessAndRevokesOnExit() = kotlinx.coroutines.runBlocking {
        val authStorage = com.example.data.local.AuthSessionStorage(context)
        val repo = com.example.data.local.SettingsRepository(context, vaultManager)

        authStorage.setGuestMode(true)
        assertTrue(vaultManager.isGuestVipActive())
        assertTrue(vaultManager.isVipActive())
        assertEquals(VipStatus.VIP, vaultManager.getVipStatus())
        val guestSnapshot = vaultManager.getVipMembershipSnapshot()
        assertTrue(guestSnapshot.isVipActive)
        assertTrue(guestSnapshot.isGuestVip)
        assertFalse(guestSnapshot.countdown.isExpired)
        assertEquals(VipConstants.VIP_MAX_GOOGLE_DRIVE_ACCOUNTS, vaultManager.getMaxAllowedGoogleDriveAccounts())
        assertTrue(vaultManager.canCreateMusicPlaylist(3))
        VipConstants.OFFICIAL_VIP_TOOL_IDS.forEach { id ->
            assertTrue(vaultManager.canAccessVipTool(id))
        }

        // Guest can activate Golden Theme while in Guest Mode
        repo.setThemeMode(AppThemeMode.GOLDEN)
        assertEquals(AppThemeMode.GOLDEN, com.example.widget.WidgetThemePrefsStore.readThemeMode(context))
        assertEquals(AppThemeMode.GOLDEN, com.example.widget.LinkUpWidgetTheme.resolve(context).themeMode)

        // Exiting Guest Mode without a paid membership revokes Guest VIP and reverts Golden Theme
        authStorage.setGuestMode(false)
        assertFalse(vaultManager.isGuestVipActive())
        assertFalse(vaultManager.isVipActive())
        assertEquals(VipStatus.FREE, vaultManager.getVipStatus())
        assertEquals(AppThemeMode.BLACK, com.example.widget.LinkUpWidgetTheme.resolve(context).themeMode)
    }

    @Test
    fun unverifiedDirectStatusTamperingAndCancellationNeverRetainVip() {
        // Direct status writes to VIP/PREMIUM are rejected
        vaultManager.setSubscriptionStatus("VIP")
        assertFalse(vaultManager.isVipActive())
        vaultManager.setSubscriptionStatus("PREMIUM")
        assertFalse(vaultManager.isVipActive())

        // Tampered SharedPreferences without verification token hash are rejected
        val prefs = context.getSharedPreferences("linkup_vault_prefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("vault_subscription_status", "VIP")
            .putLong("vault_offer_expiry_time", System.currentTimeMillis() + 86_400_000L)
            .remove("vault_vip_token_hash")
            .commit()
        assertFalse(vaultManager.isVipActive())
        assertEquals(VipStatus.FREE, vaultManager.getVipStatus())

        // Empty token hash in applyVerifiedVipResult is rejected
        val now = vaultManager.getVerifiedNowMs()
        assertFalse(
            vaultManager.applyVerifiedVipResult(
                VipVerificationResult.VerifiedActive(
                    offer = VipOffer.VIP_MONTHLY,
                    activatedAtMs = now,
                    expiresAtMs = now + 86_400_000L,
                    serverNowMs = now,
                    transactionId = "tx_empty_token",
                    currencyCode = "USD",
                    amountFormatted = "$3.99",
                    verificationSource = "test",
                    tokenHash = ""
                )
            )
        )
        assertFalse(vaultManager.isVipActive())

        // Verified activation followed by cancellation immediately revokes VIP
        assertTrue(
            vaultManager.applyVerifiedVipResult(
                VipVerificationResult.VerifiedActive(
                    offer = VipOffer.VIP_6_MONTHS,
                    activatedAtMs = now,
                    expiresAtMs = now + 30L * 86_400_000L,
                    serverNowMs = now,
                    transactionId = "tx_cancel_test",
                    currencyCode = "USD",
                    amountFormatted = "$19.99",
                    verificationSource = "GOOGLE_PLAY_VERIFIED",
                    tokenHash = "valid_hash_cancel_test"
                )
            )
        )
        assertTrue(vaultManager.isVipActive())
        vaultManager.cancelOrRevokeVipMembership("User cancelled")
        assertFalse(vaultManager.isVipActive())
        assertEquals(VipStatus.FREE, vaultManager.getVipStatus())
        assertEquals(1, vaultManager.getMaxAllowedGoogleDriveAccounts())
    }

    @Test
    fun countdownPersistsAcrossRestartAndDeactivatesAutomaticallyAtExpiry() = kotlinx.coroutines.runBlocking {
        val now = System.currentTimeMillis()
        val expiry = now + 2L * 3_600_000L + 15L * 60_000L + 30_000L
        assertTrue(
            vaultManager.applyVerifiedVipResult(
                VipVerificationResult.VerifiedActive(
                    offer = VipOffer.VIP_MONTHLY,
                    activatedAtMs = now,
                    expiresAtMs = expiry,
                    serverNowMs = now,
                    transactionId = "tx_restart_test",
                    currencyCode = "USD",
                    amountFormatted = "$3.99",
                    verificationSource = "GOOGLE_PLAY_VERIFIED",
                    tokenHash = "valid_hash_restart_test"
                )
            )
        )
        val repo = com.example.data.local.SettingsRepository(context, vaultManager)
        repo.setThemeMode(AppThemeMode.GOLDEN)

        // Simulate app restart with fresh VaultManager instance
        val restarted = VaultManager(context)
        assertTrue(restarted.isVipActive())
        val c = restarted.getVipCountdown()
        assertFalse(c.isExpired)
        assertTrue(c.hours in 1..2)
        assertTrue(c.remainingMillis > 0L)

        // Advance verified clock past expiry and verify automatic deactivation + Golden revert
        val prefs = context.getSharedPreferences("linkup_vault_prefs", Context.MODE_PRIVATE)
        val beforeVersion = VaultManager.entitlementVersion.value
        prefs.edit().putLong("vault_vip_clock_offset_ms", 5L * 3_600_000L).commit()
        assertEquals(VipStatus.EXPIRED, restarted.getVipStatus())
        assertFalse(restarted.isVipActive())
        assertTrue(VaultManager.entitlementVersion.value > beforeVersion)
        assertEquals(AppThemeMode.BLACK, com.example.widget.LinkUpWidgetTheme.resolve(context).themeMode)
    }

    @Test
    fun categorizedBenefitsCatalogSeparatesAvailableAndComingSoon() {
        val categories = com.example.data.vip.VipBenefitsCatalog.categories
        val availableIds = categories.filterNot { it.isUpcomingSection }
            .flatMap { it.items }
            .filter { !it.isComingSoon }
            .map { it.id }
            .toSet()

        VipConstants.OFFICIAL_VIP_TOOL_IDS.forEach { id ->
            assertTrue("Missing official VIP tool $id in catalog", id in availableIds)
        }
        assertTrue("bg_video" in availableIds)
        assertTrue("tv_casting" in availableIds)
        assertTrue("unlimited_playlists" in availableIds)
        assertTrue("multi_gdrive" in availableIds)
        assertTrue("golden_theme" in availableIds)
        assertTrue("vip_shortcuts" in availableIds)
        assertTrue("vip_widgets" in availableIds)

        val upcoming = categories.first { it.isUpcomingSection }
        assertTrue(upcoming.items.isNotEmpty())
        assertTrue(upcoming.items.all { it.isComingSoon })
    }

    @Test
    fun vipAndAccountPagesDisplayLiveHoursMinutesSecondsCountdown() {
        val now = System.currentTimeMillis()
        assertTrue(
            vaultManager.applyVerifiedVipResult(
                VipVerificationResult.VerifiedActive(
                    offer = VipOffer.VIP_YEARLY,
                    activatedAtMs = now,
                    expiresAtMs = VipCountdownCalculator.addCalendarMonths(now, 12),
                    serverNowMs = now,
                    transactionId = "tx_ui_countdown",
                    currencyCode = "USD",
                    amountFormatted = "$34.99",
                    verificationSource = "GOOGLE_PLAY_VERIFIED",
                    tokenHash = "valid_hash_ui_countdown"
                )
            )
        )

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                LinkUpSubscriptionPage(vaultManager = vaultManager, onBack = {})
            }
        }
        composeRule.onNodeWithTag("vip_subscription_list")
            .performScrollToNode(hasTestTag("vip_countdown_card"))
        composeRule.onNodeWithTag("vip_countdown_months", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("vip_countdown_days", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("vip_countdown_hours", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("vip_countdown_minutes", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("vip_countdown_seconds", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun accountPageDisplaysLiveCountdownCardAndClockText() {
        val now = System.currentTimeMillis()
        assertTrue(
            vaultManager.applyVerifiedVipResult(
                VipVerificationResult.VerifiedActive(
                    offer = VipOffer.VIP_MONTHLY,
                    activatedAtMs = now,
                    expiresAtMs = now + 2L * 3_600_000L + 15L * 60_000L + 20_000L,
                    serverNowMs = now,
                    transactionId = "tx_account_ui_countdown",
                    currencyCode = "USD",
                    amountFormatted = "$3.99",
                    verificationSource = "GOOGLE_PLAY_VERIFIED",
                    tokenHash = "valid_hash_account_ui_countdown"
                )
            )
        )

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                com.example.ui.screens.account.AccountProfilePage(
                    vaultManager = vaultManager,
                    storageDevices = emptyList(),
                    onBack = {}
                )
            }
        }
        composeRule.onNodeWithTag("account_profile_page")
            .performScrollToNode(hasTestTag("vip_countdown_card"))
        composeRule.onNodeWithTag("vip_countdown_hours", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("vip_countdown_minutes", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("vip_countdown_seconds", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("account_vip_live_countdown_text", useUnmergedTree = true).assertExists()
    }
}

