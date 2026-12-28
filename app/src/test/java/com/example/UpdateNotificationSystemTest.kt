package com.example

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.test.core.app.ApplicationProvider
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import com.example.update.InstalledAppVersion
import com.example.update.ReleaseNotesCatalog
import com.example.update.UpdateNotificationManager
import com.example.update.WhatsNewScreen
import com.example.util.LocaleHelper
import com.example.util.NotificationHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class UpdateNotificationSystemTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var notificationManager: NotificationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        UpdateNotificationManager.clearStateForTest(context)
        LocaleHelper.persistLanguageTagSync(context, "en")
        notificationManager.cancelAll()
    }

    @After
    fun tearDown() {
        UpdateNotificationManager.clearStateForTest(context)
        LocaleHelper.persistLanguageTagSync(context, "en")
        notificationManager.cancelAll()
    }

    @Test
    fun freshInstallDoesNotNotifyAndRecordsVersionSilently() {
        val fresh = InstalledAppVersion(
            versionCode = 1,
            versionName = "1.0",
            firstInstallTime = 1_000_000L,
            lastUpdateTime = 1_000_000L
        )
        val result = UpdateNotificationManager.evaluateAndNotifyIfUpdated(
            context = context,
            source = UpdateNotificationManager.TriggerSource.APP_LAUNCH,
            versionProvider = { fresh },
            permissionChecker = { true },
            settingsProvider = { NotificationHelper.MirroredNotificationSettings() }
        )
        assertEquals(UpdateNotificationManager.UpdateOutcome.SKIPPED_FRESH_INSTALL, result.outcome)
        assertEquals(0, shadowOf(notificationManager).allNotifications.size)

        val second = UpdateNotificationManager.evaluateAndNotifyIfUpdated(
            context = context,
            source = UpdateNotificationManager.TriggerSource.APP_LAUNCH,
            versionProvider = { fresh },
            permissionChecker = { true },
            settingsProvider = { NotificationHelper.MirroredNotificationSettings() }
        )
        assertEquals(UpdateNotificationManager.UpdateOutcome.SKIPPED_ALREADY_NOTIFIED, second.outcome)
    }

    @Test
    fun upgradePostsCategorizedNotificationOnceAndOpensWhatsNew() {
        val upgraded = InstalledAppVersion(
            versionCode = 1,
            versionName = "1.0",
            firstInstallTime = 1_000_000L,
            lastUpdateTime = 2_000_000L
        )
        val first = UpdateNotificationManager.evaluateAndNotifyIfUpdated(
            context = context,
            source = UpdateNotificationManager.TriggerSource.APP_LAUNCH,
            versionProvider = { upgraded },
            permissionChecker = { true },
            settingsProvider = { NotificationHelper.MirroredNotificationSettings() }
        )
        assertEquals(UpdateNotificationManager.UpdateOutcome.NOTIFIED, first.outcome)
        assertEquals("Linkup has been updated!", first.notificationTitle)
        assertNotNull(first.notificationBody)
        assertTrue(first.notificationBody!!.contains("✨ New Features"))
        assertTrue(first.notificationBody!!.contains("🚀 Improvements"))
        assertTrue(first.notificationBody!!.contains("🛠️ Bug Fixes"))

        val posted = shadowOf(notificationManager).allNotifications
        assertEquals(1, posted.size)
        val notif = posted.first()
        assertEquals("Linkup has been updated!", notif.extras.getString(Notification.EXTRA_TITLE))
        val pendingIntent = shadowOf(notif.contentIntent)
        val savedIntent = pendingIntent.savedIntent
        assertTrue(savedIntent.getBooleanExtra(UpdateNotificationManager.EXTRA_OPEN_WHATS_NEW, false))
        assertEquals(1, savedIntent.getIntExtra(UpdateNotificationManager.EXTRA_WHATS_NEW_VERSION_CODE, -1))

        val relaunch = UpdateNotificationManager.evaluateAndNotifyIfUpdated(
            context = context,
            source = UpdateNotificationManager.TriggerSource.APP_LAUNCH,
            versionProvider = { upgraded },
            permissionChecker = { true },
            settingsProvider = { NotificationHelper.MirroredNotificationSettings() }
        )
        assertEquals(UpdateNotificationManager.UpdateOutcome.SKIPPED_ALREADY_NOTIFIED, relaunch.outcome)
        assertEquals(1, shadowOf(notificationManager).allNotifications.size)
    }

    @Test
    fun packageReplacedTriggersNotificationForUnknownVersionWithMaintenanceFallback() {
        val unknownFutureVersion = InstalledAppVersion(
            versionCode = 99,
            versionName = "9.9",
            firstInstallTime = 1_000_000L,
            lastUpdateTime = 1_000_000L
        )
        val result = UpdateNotificationManager.evaluateAndNotifyIfUpdated(
            context = context,
            source = UpdateNotificationManager.TriggerSource.PACKAGE_REPLACED,
            versionProvider = { unknownFutureVersion },
            permissionChecker = { true },
            settingsProvider = { NotificationHelper.MirroredNotificationSettings() }
        )
        assertEquals(UpdateNotificationManager.UpdateOutcome.NOTIFIED, result.outcome)
        assertTrue(result.entry.isFallback)
        assertTrue(
            result.notificationBody!!.contains(
                context.getString(R.string.update_maintenance_message)
            )
        )
    }

    @Test
    fun deniedNotificationPermissionHandledGracefullyWithoutCrash() {
        val upgraded = InstalledAppVersion(
            versionCode = 2,
            versionName = "1.1",
            firstInstallTime = 1_000_000L,
            lastUpdateTime = 2_000_000L
        )
        val result = UpdateNotificationManager.evaluateAndNotifyIfUpdated(
            context = context,
            source = UpdateNotificationManager.TriggerSource.APP_LAUNCH,
            versionProvider = { upgraded },
            permissionChecker = { false },
            settingsProvider = { NotificationHelper.MirroredNotificationSettings() }
        )
        assertEquals(UpdateNotificationManager.UpdateOutcome.SKIPPED_NO_PERMISSION, result.outcome)
        assertEquals(0, shadowOf(notificationManager).allNotifications.size)

        val retry = UpdateNotificationManager.evaluateAndNotifyIfUpdated(
            context = context,
            source = UpdateNotificationManager.TriggerSource.APP_LAUNCH,
            versionProvider = { upgraded },
            permissionChecker = { true },
            settingsProvider = { NotificationHelper.MirroredNotificationSettings() }
        )
        assertEquals(UpdateNotificationManager.UpdateOutcome.SKIPPED_ALREADY_NOTIFIED, retry.outcome)
    }

    @Test
    fun disabledAppUpdateSettingSuppressesNotification() {
        val upgraded = InstalledAppVersion(
            versionCode = 3,
            versionName = "1.2",
            firstInstallTime = 1_000_000L,
            lastUpdateTime = 2_000_000L
        )
        val result = UpdateNotificationManager.evaluateAndNotifyIfUpdated(
            context = context,
            source = UpdateNotificationManager.TriggerSource.APP_LAUNCH,
            versionProvider = { upgraded },
            permissionChecker = { true },
            settingsProvider = {
                NotificationHelper.MirroredNotificationSettings(
                    notificationsEnabled = true,
                    notifyAppUpdates = false
                )
            }
        )
        assertEquals(UpdateNotificationManager.UpdateOutcome.SKIPPED_DISABLED_IN_SETTINGS, result.outcome)
        assertEquals(0, shadowOf(notificationManager).allNotifications.size)
    }

    @Test
    fun localizedNotificationRespectsPersistedLanguage() {
        LocaleHelper.persistLanguageTagSync(context, "fr")
        val localizedContext = LocaleHelper.withPersistedLocale(context)
        val entry = ReleaseNotesCatalog.resolveForVersion(InstalledAppVersion(1, "1.0"))
        val summary = UpdateNotificationManager.buildNotificationSummary(localizedContext, entry)
        assertEquals("Linkup a été mis à jour !", localizedContext.getString(R.string.update_notif_title))
        assertTrue(summary.contains("✨ Nouvelles fonctionnalités"))
        assertTrue(summary.contains("🚀 Améliorations"))
        assertTrue(summary.contains("🛠️ Corrections de bugs"))
    }

    @Test
    fun whatsNewScreenDisplaysAllSectionsAndUpdateHistory() {
        composeTestRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                WhatsNewScreen(
                    installedVersionOverride = InstalledAppVersion(1, "1.0"),
                    onBack = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("whats_new_screen").assertIsDisplayed()
        composeTestRule.onNodeWithText("Linkup has been updated!").assertIsDisplayed()
        composeTestRule.onNodeWithTag("whats_new_features_section").assertIsDisplayed()
        composeTestRule.onNodeWithTag("whats_new_screen")
            .performScrollToNode(hasTestTag("whats_new_improvements_section"))
        composeTestRule.onNodeWithTag("whats_new_improvements_section").assertIsDisplayed()
        composeTestRule.onNodeWithTag("whats_new_screen")
            .performScrollToNode(hasTestTag("whats_new_fixes_section"))
        composeTestRule.onNodeWithTag("whats_new_fixes_section").assertIsDisplayed()
        composeTestRule.onNodeWithTag("whats_new_screen")
            .performScrollToNode(hasTestTag("whats_new_history_section"))
        composeTestRule.onNodeWithTag("whats_new_history_section").assertIsDisplayed()
    }
}
