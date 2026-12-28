package com.example.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import com.example.util.LocaleHelper
import com.example.util.NotificationHelper

/**
 * Offline manager that detects newly installed app updates, posts the localized
 * "Linkup has been updated!" notification exactly once per version, and provides
 * deep-link intent extras to open the dedicated What's New screen.
 */
object UpdateNotificationManager {

    const val PREFS_NAME = "linkup_update_notifier"
    const val KEY_LAST_NOTIFIED_VERSION_CODE = "last_notified_version_code"
    const val KEY_LAST_NOTIFIED_VERSION_NAME = "last_notified_version_name"
    const val KEY_LAST_SEEN_VERSION_CODE = "last_seen_version_code"
    const val KEY_LAST_UPDATE_TIMESTAMP_MS = "last_update_timestamp_ms"

    const val ACTION_OPEN_WHATS_NEW = "com.example.update.ACTION_OPEN_WHATS_NEW"
    const val EXTRA_OPEN_WHATS_NEW = "com.example.update.EXTRA_OPEN_WHATS_NEW"
    const val EXTRA_WHATS_NEW_VERSION_CODE = "com.example.update.EXTRA_WHATS_NEW_VERSION_CODE"

    const val UPDATE_NOTIFICATION_ID = 9410

    enum class TriggerSource {
        PACKAGE_REPLACED,
        APP_LAUNCH
    }

    enum class UpdateOutcome {
        NOTIFIED,
        SKIPPED_FRESH_INSTALL,
        SKIPPED_ALREADY_NOTIFIED,
        SKIPPED_DISABLED_IN_SETTINGS,
        SKIPPED_NO_PERMISSION,
        SKIPPED_ERROR
    }

    data class UpdateCheckResult(
        val outcome: UpdateOutcome,
        val version: InstalledAppVersion,
        val entry: ReleaseNoteEntry,
        val notificationTitle: String? = null,
        val notificationBody: String? = null
    )

    fun readInstalledVersion(context: Context): InstalledAppVersion {
        return try {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            val code = PackageInfoCompat.getLongVersionCode(pkgInfo).toInt()
            val name = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
            InstalledAppVersion(
                versionCode = code,
                versionName = name,
                firstInstallTime = pkgInfo.firstInstallTime,
                lastUpdateTime = pkgInfo.lastUpdateTime
            )
        } catch (_: Exception) {
            InstalledAppVersion(
                versionCode = BuildConfig.VERSION_CODE,
                versionName = BuildConfig.VERSION_NAME
            )
        }
    }

    fun shouldTreatAsUpdate(
        source: TriggerSource,
        current: InstalledAppVersion,
        lastNotifiedVersionCode: Int
    ): Boolean {
        if (lastNotifiedVersionCode == current.versionCode) return false
        if (source == TriggerSource.PACKAGE_REPLACED) return true
        if (lastNotifiedVersionCode > 0 && current.versionCode > lastNotifiedVersionCode) return true
        if (lastNotifiedVersionCode <= 0 &&
            current.lastUpdateTime > 0L &&
            current.firstInstallTime > 0L &&
            current.lastUpdateTime > current.firstInstallTime
        ) {
            return true
        }
        return false
    }

    fun buildNotificationSummary(
        localizedContext: Context,
        entry: ReleaseNoteEntry
    ): String {
        val sb = StringBuilder()
        sb.append(localizedContext.getString(entry.summaryRes))

        if (entry.hasCategorizedChanges) {
            if (entry.newFeatures.isNotEmpty()) {
                sb.append("\n\n")
                sb.append(localizedContext.getString(R.string.update_section_new_features))
                entry.newFeatures.forEach { resId ->
                    sb.append("\n• ").append(localizedContext.getString(resId))
                }
            }
            if (entry.improvements.isNotEmpty()) {
                sb.append("\n\n")
                sb.append(localizedContext.getString(R.string.update_section_improvements))
                entry.improvements.forEach { resId ->
                    sb.append("\n• ").append(localizedContext.getString(resId))
                }
            }
            if (entry.bugFixes.isNotEmpty()) {
                sb.append("\n\n")
                sb.append(localizedContext.getString(R.string.update_section_bug_fixes))
                entry.bugFixes.forEach { resId ->
                    sb.append("\n• ").append(localizedContext.getString(resId))
                }
            }
        } else {
            val maintenanceRes = entry.maintenanceMessageRes ?: R.string.update_maintenance_message
            sb.append("\n\n").append(localizedContext.getString(maintenanceRes))
        }
        return sb.toString()
    }

    fun createOpenWhatsNewIntent(context: Context, versionCode: Int): Intent {
        return Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_WHATS_NEW
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_WHATS_NEW, true)
            putExtra(EXTRA_WHATS_NEW_VERSION_CODE, versionCode)
        }
    }

    fun hasSystemNotificationPermission(context: Context): Boolean {
        return NotificationHelper.hasNotificationPermission(context) &&
            runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }
                .getOrDefault(true)
    }

    fun evaluateAndNotifyIfUpdated(
        context: Context,
        source: TriggerSource,
        versionProvider: (Context) -> InstalledAppVersion = ::readInstalledVersion,
        releaseNoteResolver: (InstalledAppVersion) -> ReleaseNoteEntry = ReleaseNotesCatalog::resolveForVersion,
        permissionChecker: (Context) -> Boolean = ::hasSystemNotificationPermission,
        settingsProvider: (Context) -> NotificationHelper.MirroredNotificationSettings = NotificationHelper::getMirroredSettings,
        nowMsProvider: () -> Long = System::currentTimeMillis
    ): UpdateCheckResult {
        val appContext = context.applicationContext
        val current = versionProvider(appContext)
        val entry = releaseNoteResolver(current)
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastNotified = prefs.getInt(KEY_LAST_NOTIFIED_VERSION_CODE, 0)

        if (lastNotified == current.versionCode) {
            return UpdateCheckResult(
                outcome = UpdateOutcome.SKIPPED_ALREADY_NOTIFIED,
                version = current,
                entry = entry
            )
        }

        if (!shouldTreatAsUpdate(source, current, lastNotified)) {
            prefs.edit()
                .putInt(KEY_LAST_NOTIFIED_VERSION_CODE, current.versionCode)
                .putString(KEY_LAST_NOTIFIED_VERSION_NAME, current.versionName)
                .putInt(KEY_LAST_SEEN_VERSION_CODE, current.versionCode)
                .apply()
            return UpdateCheckResult(
                outcome = UpdateOutcome.SKIPPED_FRESH_INSTALL,
                version = current,
                entry = entry
            )
        }

        val nowMs = nowMsProvider()
        val settings = settingsProvider(appContext)
        if (!settings.notificationsEnabled || !settings.notifyAppUpdates) {
            prefs.edit()
                .putInt(KEY_LAST_NOTIFIED_VERSION_CODE, current.versionCode)
                .putString(KEY_LAST_NOTIFIED_VERSION_NAME, current.versionName)
                .putInt(KEY_LAST_SEEN_VERSION_CODE, current.versionCode)
                .putLong(KEY_LAST_UPDATE_TIMESTAMP_MS, nowMs)
                .apply()
            return UpdateCheckResult(
                outcome = UpdateOutcome.SKIPPED_DISABLED_IN_SETTINGS,
                version = current,
                entry = entry
            )
        }

        if (!permissionChecker(appContext)) {
            prefs.edit()
                .putInt(KEY_LAST_NOTIFIED_VERSION_CODE, current.versionCode)
                .putString(KEY_LAST_NOTIFIED_VERSION_NAME, current.versionName)
                .putInt(KEY_LAST_SEEN_VERSION_CODE, current.versionCode)
                .putLong(KEY_LAST_UPDATE_TIMESTAMP_MS, nowMs)
                .apply()
            return UpdateCheckResult(
                outcome = UpdateOutcome.SKIPPED_NO_PERMISSION,
                version = current,
                entry = entry
            )
        }

        val localizedContext = LocaleHelper.withPersistedLocale(appContext)
        val title = localizedContext.getString(R.string.update_notif_title)
        val shortSummary = localizedContext.getString(entry.summaryRes)
        val bigText = buildNotificationSummary(localizedContext, entry)

        return try {
            NotificationHelper.ensureChannels(localizedContext)
            val contentIntent = PendingIntent.getActivity(
                appContext,
                UPDATE_NOTIFICATION_ID,
                createOpenWhatsNewIntent(appContext, current.versionCode),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(localizedContext, NotificationHelper.CHANNEL_UPDATES)
                .setSmallIcon(R.drawable.ic_notif_linkup_update)
                .setContentTitle(title)
                .setContentText(shortSummary)
                .setSubText(
                    localizedContext.getString(
                        R.string.update_version_badge,
                        current.versionName
                    )
                )
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .setBigContentTitle(title)
                        .bigText(bigText)
                )
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .apply {
                    if (!settings.notificationSoundEnabled) {
                        setSilent(true)
                    }
                }
                .build()

            NotificationManagerCompat.from(localizedContext)
                .notify(UPDATE_NOTIFICATION_ID, notification)

            prefs.edit()
                .putInt(KEY_LAST_NOTIFIED_VERSION_CODE, current.versionCode)
                .putString(KEY_LAST_NOTIFIED_VERSION_NAME, current.versionName)
                .putInt(KEY_LAST_SEEN_VERSION_CODE, current.versionCode)
                .putLong(KEY_LAST_UPDATE_TIMESTAMP_MS, nowMs)
                .apply()

            UpdateCheckResult(
                outcome = UpdateOutcome.NOTIFIED,
                version = current,
                entry = entry,
                notificationTitle = title,
                notificationBody = bigText
            )
        } catch (_: SecurityException) {
            prefs.edit()
                .putInt(KEY_LAST_NOTIFIED_VERSION_CODE, current.versionCode)
                .putString(KEY_LAST_NOTIFIED_VERSION_NAME, current.versionName)
                .putInt(KEY_LAST_SEEN_VERSION_CODE, current.versionCode)
                .putLong(KEY_LAST_UPDATE_TIMESTAMP_MS, nowMs)
                .apply()
            UpdateCheckResult(
                outcome = UpdateOutcome.SKIPPED_NO_PERMISSION,
                version = current,
                entry = entry
            )
        } catch (_: Exception) {
            UpdateCheckResult(
                outcome = UpdateOutcome.SKIPPED_ERROR,
                version = current,
                entry = entry
            )
        }
    }

    fun clearStateForTest(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }
}
