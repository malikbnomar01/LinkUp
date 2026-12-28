package com.example.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.AppSettings
import com.example.data.local.NotificationCategory
import com.example.data.model.NotificationItem
import com.example.data.model.TaskNotificationSound
import com.example.tasks.TaskSoundPlayer
import java.util.concurrent.atomic.AtomicInteger

object NotificationHelper {

    const val CHANNEL_TASKS = "linkup_tasks_general"
    const val CHANNEL_TRANSFERS = "linkup_transfers"
    const val CHANNEL_REMOTE_SHARE = "linkup_remote_share"
    const val CHANNEL_STORAGE = "linkup_storage"
    const val CHANNEL_SUBSCRIPTION = "linkup_subscription"
    const val CHANNEL_UPDATES = "linkup_updates"
    const val CHANNEL_SECURITY = "linkup_security"
    const val CHANNEL_GENERAL = "linkup_general"

    private val notificationIdGen = AtomicInteger(1001)

    private const val PREFS_NOTIFICATION_MIRROR = "linkup_notification_mirror"
    private const val KEY_MIRROR_MASTER = "notifications_enabled"
    private const val KEY_MIRROR_TASKS = "notify_tasks"
    private const val KEY_MIRROR_SOUND_ENABLED = "notify_sound_enabled"
    private const val KEY_MIRROR_VIBRATE_ENABLED = "notify_vibrate_enabled"
    private const val KEY_MIRROR_SOUND_ID = "notify_sound_id"
    private const val KEY_MIRROR_APP_UPDATES = "notify_app_updates"

    data class MirroredNotificationSettings(
        val notificationsEnabled: Boolean = true,
        val notifyTasks: Boolean = true,
        val notificationSoundEnabled: Boolean = true,
        val notificationVibrateEnabled: Boolean = true,
        val notificationSoundId: String = "aurora_ping",
        val notifyAppUpdates: Boolean = true
    )

    fun saveMirroredSettings(
        context: Context,
        notificationsEnabled: Boolean,
        notifyTasks: Boolean,
        notificationSoundEnabled: Boolean,
        notificationVibrateEnabled: Boolean,
        notificationSoundId: String,
        notifyAppUpdates: Boolean = true
    ) {
        context.applicationContext
            .getSharedPreferences(PREFS_NOTIFICATION_MIRROR, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MIRROR_MASTER, notificationsEnabled)
            .putBoolean(KEY_MIRROR_TASKS, notifyTasks)
            .putBoolean(KEY_MIRROR_SOUND_ENABLED, notificationSoundEnabled)
            .putBoolean(KEY_MIRROR_VIBRATE_ENABLED, notificationVibrateEnabled)
            .putString(KEY_MIRROR_SOUND_ID, notificationSoundId)
            .putBoolean(KEY_MIRROR_APP_UPDATES, notifyAppUpdates)
            .commit()
    }

    fun getMirroredSettings(context: Context): MirroredNotificationSettings {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NOTIFICATION_MIRROR, Context.MODE_PRIVATE)
        return MirroredNotificationSettings(
            notificationsEnabled = prefs.getBoolean(KEY_MIRROR_MASTER, true),
            notifyTasks = prefs.getBoolean(KEY_MIRROR_TASKS, true),
            notificationSoundEnabled = prefs.getBoolean(KEY_MIRROR_SOUND_ENABLED, true),
            notificationVibrateEnabled = prefs.getBoolean(KEY_MIRROR_VIBRATE_ENABLED, true),
            notificationSoundId = prefs.getString(KEY_MIRROR_SOUND_ID, "aurora_ping") ?: "aurora_ping",
            notifyAppUpdates = prefs.getBoolean(KEY_MIRROR_APP_UPDATES, true)
        )
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureChannels(context: Context, sound: TaskNotificationSound = TaskNotificationSound.AURORA_PING) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val localizedContext = LocaleHelper.withPersistedLocale(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val soundUri = TaskSoundPlayer.soundUri(context, sound)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val channels = listOf(
            NotificationChannel(
                CHANNEL_TASKS,
                localizedContext.getString(R.string.notif_channel_tasks),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = localizedContext.getString(R.string.notif_channel_tasks_desc)
                if (soundUri != null) setSound(soundUri, audioAttrs)
            },
            NotificationChannel(
                CHANNEL_TRANSFERS,
                localizedContext.getString(R.string.notif_channel_transfers),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = localizedContext.getString(R.string.notif_channel_transfers_desc)
                if (soundUri != null) setSound(soundUri, audioAttrs)
            },
            NotificationChannel(
                CHANNEL_REMOTE_SHARE,
                localizedContext.getString(R.string.notif_channel_remote_share),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = localizedContext.getString(R.string.notif_channel_remote_share_desc)
                if (soundUri != null) setSound(soundUri, audioAttrs)
            },
            NotificationChannel(
                CHANNEL_STORAGE,
                localizedContext.getString(R.string.notif_channel_storage),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = localizedContext.getString(R.string.notif_channel_storage_desc)
                if (soundUri != null) setSound(soundUri, audioAttrs)
            },
            NotificationChannel(
                CHANNEL_SUBSCRIPTION,
                localizedContext.getString(R.string.notif_channel_subscription),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = localizedContext.getString(R.string.notif_channel_subscription_desc)
                if (soundUri != null) setSound(soundUri, audioAttrs)
            },
            NotificationChannel(
                CHANNEL_UPDATES,
                localizedContext.getString(R.string.notif_channel_updates),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = localizedContext.getString(R.string.notif_channel_updates_desc)
                if (soundUri != null) setSound(soundUri, audioAttrs)
            },
            NotificationChannel(
                CHANNEL_SECURITY,
                localizedContext.getString(R.string.notif_channel_security),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = localizedContext.getString(R.string.notif_channel_security_desc)
                if (soundUri != null) setSound(soundUri, audioAttrs)
            },
            NotificationChannel(
                CHANNEL_GENERAL,
                localizedContext.getString(R.string.notif_channel_general),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = localizedContext.getString(R.string.notif_channel_general_desc)
                if (soundUri != null) setSound(soundUri, audioAttrs)
            }
        )
        manager.createNotificationChannels(channels)
    }

    fun isCategoryAllowed(settings: AppSettings, category: String): Boolean {
        if (!settings.notificationsEnabled) return false
        val upper = category.trim().uppercase()
        if (upper == "SUGGESTION") return settings.notifyJunkSuggestions
        return when (NotificationCategory.fromRaw(upper)) {
            NotificationCategory.TASKS -> settings.notifyTasks
            NotificationCategory.TRANSFER -> settings.notifyFileTransfers
            NotificationCategory.REMOTE_SHARE -> settings.notifyRemoteShare
            NotificationCategory.STORAGE -> settings.notifyLowStorage
            NotificationCategory.SUBSCRIPTION -> settings.notifySubscription
            NotificationCategory.APP_UPDATE -> settings.notifyAppUpdates
            NotificationCategory.SECURITY -> settings.notifySecurityAlerts
            NotificationCategory.GENERAL -> true
        }
    }

    fun dispatchNotification(
        context: Context,
        settings: AppSettings,
        category: String,
        title: String,
        message: String,
        forceForTest: Boolean = false
    ): NotificationItem? {
        if (!forceForTest && !isCategoryAllowed(settings, category)) {
            return null
        }

        val localizedContext = LocaleHelper.applyLocaleToContext(context, settings.languageTag)
        val resolvedCat = NotificationCategory.fromRaw(category)
        val selectedSound = TaskNotificationSound.fromIdOrDefault(
            settings.notificationSoundId,
            TaskNotificationSound.AURORA_PING
        )
        ensureChannels(localizedContext, selectedSound)

        val channelId = when (resolvedCat) {
            NotificationCategory.TASKS -> CHANNEL_TASKS
            NotificationCategory.TRANSFER -> CHANNEL_TRANSFERS
            NotificationCategory.REMOTE_SHARE -> CHANNEL_REMOTE_SHARE
            NotificationCategory.STORAGE -> CHANNEL_STORAGE
            NotificationCategory.SUBSCRIPTION -> CHANNEL_SUBSCRIPTION
            NotificationCategory.APP_UPDATE -> CHANNEL_UPDATES
            NotificationCategory.SECURITY -> CHANNEL_SECURITY
            NotificationCategory.GENERAL -> CHANNEL_GENERAL
        }

        val soundUri = if (settings.notificationSoundEnabled && selectedSound != TaskNotificationSound.SILENT) {
            TaskSoundPlayer.soundUri(localizedContext, selectedSound)
        } else {
            null
        }

        if (hasNotificationPermission(context)) {
            try {
                val builder = NotificationCompat.Builder(localizedContext, channelId)
                    .setSmallIcon(R.drawable.ic_widget_music_note)
                    .setContentTitle(title)
                    .setContentText(message)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                    .setAutoCancel(true)
                    .setPriority(
                        if (resolvedCat == NotificationCategory.SECURITY ||
                            resolvedCat == NotificationCategory.STORAGE ||
                            resolvedCat == NotificationCategory.TASKS
                        ) {
                            NotificationCompat.PRIORITY_HIGH
                        } else {
                            NotificationCompat.PRIORITY_DEFAULT
                        }
                    )

                if (!settings.notificationSoundEnabled || selectedSound == TaskNotificationSound.SILENT) {
                    builder.setSilent(true)
                } else if (soundUri != null) {
                    builder.setSound(soundUri)
                }

                NotificationManagerCompat.from(localizedContext)
                    .notify(notificationIdGen.incrementAndGet(), builder.build())
            } catch (_: SecurityException) {
            } catch (_: Exception) {
            }
        }

        if (settings.notificationSoundEnabled && selectedSound != TaskNotificationSound.SILENT) {
            try {
                val played = TaskSoundPlayer.playSound(context, selectedSound)
                if (!played) {
                    val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    RingtoneManager.getRingtone(context, uri)?.play()
                }
            } catch (_: Exception) {
            }
        }

        if (settings.notificationVibrateEnabled) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator?.vibrate(
                        VibrationEffect.createOneShot(120L, VibrationEffect.DEFAULT_AMPLITUDE)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator?.vibrate(
                            VibrationEffect.createOneShot(120L, VibrationEffect.DEFAULT_AMPLITUDE)
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator?.vibrate(120L)
                    }
                }
            } catch (_: Exception) {
            }
        }

        return NotificationItem(
            id = "notif_${System.currentTimeMillis()}_${notificationIdGen.get()}",
            title = title,
            message = message,
            timeFormatted = localizedContext.getString(R.string.notif_time_just_now),
            isRead = false,
            type = resolvedCat.name
        )
    }
}
