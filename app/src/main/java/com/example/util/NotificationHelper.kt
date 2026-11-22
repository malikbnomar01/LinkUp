package com.example.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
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
import com.example.data.model.NotificationItem
import java.util.concurrent.atomic.AtomicInteger

object NotificationHelper {

    const val CHANNEL_TRANSFERS = "linkup_transfers"
    const val CHANNEL_STORAGE = "linkup_storage"
    const val CHANNEL_SECURITY = "linkup_security"
    const val CHANNEL_GENERAL = "linkup_general"

    private val notificationIdGen = AtomicInteger(1001)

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

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val channels = listOf(
            NotificationChannel(
                CHANNEL_TRANSFERS,
                "File Transfers & Operations",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts when file transfers, compressions, or conversions complete"
            },
            NotificationChannel(
                CHANNEL_STORAGE,
                "Storage Alerts & Cleanup",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Low free storage alerts and junk cleanup suggestions"
            },
            NotificationChannel(
                CHANNEL_SECURITY,
                "Security & Private Vault",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Vault lock and failed unlock alerts"
            },
            NotificationChannel(
                CHANNEL_GENERAL,
                "General Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "General LinkUp status notifications"
            }
        )
        manager.createNotificationChannels(channels)
    }

    fun isCategoryAllowed(settings: AppSettings, category: String): Boolean {
        if (!settings.notificationsEnabled) return false
        return when (category.uppercase()) {
            "TRANSFER" -> settings.notifyFileTransfers
            "STORAGE" -> settings.notifyLowStorage
            "SECURITY" -> settings.notifySecurityAlerts
            "SUGGESTION" -> settings.notifyJunkSuggestions
            else -> true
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
        ensureChannels(localizedContext)

        val channelId = when (category.uppercase()) {
            "TRANSFER" -> CHANNEL_TRANSFERS
            "STORAGE", "SUGGESTION" -> CHANNEL_STORAGE
            "SECURITY" -> CHANNEL_SECURITY
            else -> CHANNEL_GENERAL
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
                        if (category.uppercase() == "SECURITY" || category.uppercase() == "STORAGE")
                            NotificationCompat.PRIORITY_HIGH
                        else NotificationCompat.PRIORITY_DEFAULT
                    )

                if (!settings.notificationSoundEnabled) {
                    builder.setSilent(true)
                }

                NotificationManagerCompat.from(localizedContext)
                    .notify(notificationIdGen.incrementAndGet(), builder.build())
            } catch (_: SecurityException) {
            } catch (_: Exception) {
            }
        }

        if (settings.notificationSoundEnabled) {
            try {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                RingtoneManager.getRingtone(context, uri)?.play()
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
            timeFormatted = "Just now",
            isRead = false,
            type = category.uppercase()
        )
    }
}
