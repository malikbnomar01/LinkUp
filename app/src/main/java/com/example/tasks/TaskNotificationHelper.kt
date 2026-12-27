package com.example.tasks

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.TaskDateTimeHelper
import com.example.data.model.TaskItem
import com.example.data.model.TaskNotificationSound
import com.example.data.model.TaskPriority
import com.example.util.LocaleHelper
import com.example.util.NotificationHelper

object TaskNotificationHelper {

    const val CHANNEL_TASK_REMINDERS = "linkup_task_reminders"
    const val ACTION_OPEN_TASK_FROM_NOTIFICATION = "com.example.tasks.ACTION_OPEN_TASK_FROM_NOTIFICATION"
    const val EXTRA_OPEN_TASKS_PAGE = "extra_open_tasks_page"
    const val EXTRA_TASK_ID = "extra_task_id"

    private const val NOTIFICATION_ID_BASE = 51_000

    fun notificationIdFor(taskId: Long): Int {
        return NOTIFICATION_ID_BASE + ((taskId and 0x7FFFL).toInt())
    }

    fun reminderChannelIdFor(
        sound: TaskNotificationSound,
        vibrationEnabled: Boolean,
        isOverdue: Boolean = false
    ): String {
        val kind = if (isOverdue) "overdue" else "rem"
        val vib = if (vibrationEnabled) "vib1" else "vib0"
        return "linkup_tasks_${kind}_${sound.id}_$vib"
    }

    fun ensureChannel(
        context: Context,
        sound: TaskNotificationSound = TaskNotificationPrefs.getSettings(context).normalReminderSound,
        vibrationEnabled: Boolean = TaskNotificationPrefs.getSettings(context).vibrationEnabled,
        isOverdue: Boolean = false
    ): String {
        val channelId = reminderChannelIdFor(sound, vibrationEnabled, isOverdue)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return channelId

        val appContext = context.applicationContext
        val locCtx = LocaleHelper.withPersistedLocale(appContext)
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return channelId

        val soundLabel = locCtx.getString(sound.labelRes)
        val baseTitle = if (isOverdue) {
            locCtx.getString(R.string.tasks_notif_overdue_channel_name)
        } else {
            locCtx.getString(R.string.tasks_notif_channel_name)
        }
        val channelDesc = if (isOverdue) {
            locCtx.getString(R.string.tasks_notif_overdue_channel_desc)
        } else {
            locCtx.getString(R.string.tasks_notif_channel_desc)
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val channel = NotificationChannel(
            channelId,
            "$baseTitle ($soundLabel)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = channelDesc
            enableVibration(vibrationEnabled)
            val soundUri = TaskSoundPlayer.soundUri(appContext, sound)
            if (sound != TaskNotificationSound.SILENT && soundUri != null) {
                setSound(soundUri, audioAttributes)
            } else {
                setSound(null, null)
            }
        }
        manager.createNotificationChannel(channel)
        return channelId
    }

    fun resolveSoundForTask(
        context: Context,
        task: TaskItem,
        isOverdue: Boolean
    ): TaskNotificationSound {
        val settings = TaskNotificationPrefs.getSettings(context)
        val overrideSound = TaskNotificationSound.fromId(task.customSoundId)
        if (overrideSound != null) return overrideSound
        return when {
            isOverdue && settings.overdueAlertsEnabled -> settings.overdueAlertSound
            task.priority == TaskPriority.HIGH && settings.priorityEscalationEnabled -> settings.importantTaskSound
            else -> settings.normalReminderSound
        }
    }

    fun createOpenTaskIntent(context: Context, taskId: Long): Intent {
        return Intent(context.applicationContext, MainActivity::class.java).apply {
            action = ACTION_OPEN_TASK_FROM_NOTIFICATION
            data = Uri.parse("linkup://tasks/open/$taskId")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_TASKS_PAGE, true)
            putExtra(EXTRA_TASK_ID, taskId)
        }
    }

    fun createOpenTaskPendingIntent(context: Context, taskId: Long): PendingIntent {
        val requestCode = 52_000 + ((taskId and 0x3FFFL).toInt())
        return PendingIntent.getActivity(
            context.applicationContext,
            requestCode,
            createOpenTaskIntent(context, taskId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun createCompleteActionPendingIntent(context: Context, taskId: Long): PendingIntent {
        val intent = Intent(context.applicationContext, TaskReminderReceiver::class.java).apply {
            action = TaskReminderReceiver.ACTION_COMPLETE_TASK_FROM_NOTIFICATION
            data = Uri.parse("linkup://tasks/complete/$taskId")
            putExtra(EXTRA_TASK_ID, taskId)
        }
        val requestCode = 56_000 + ((taskId and 0x3FFFL).toInt())
        return PendingIntent.getBroadcast(
            context.applicationContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun showTaskReminder(
        context: Context,
        task: TaskItem,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val appContext = context.applicationContext
        val mirrored = NotificationHelper.getMirroredSettings(appContext)
        if (!mirrored.notificationsEnabled || !mirrored.notifyTasks) {
            return false
        }
        val locCtx = LocaleHelper.withPersistedLocale(appContext)
        val locale = LocaleHelper.toLocale(LocaleHelper.getPersistedLanguageTag(appContext))
        val settings = TaskNotificationPrefs.getSettings(appContext)
        val isOverdue = TaskDateTimeHelper.isOverdue(task, nowMillis)
        val selectedSound = if (mirrored.notificationSoundEnabled) {
            resolveSoundForTask(appContext, task, isOverdue)
        } else {
            TaskNotificationSound.SILENT
        }
        val effectiveVibration = settings.vibrationEnabled && mirrored.notificationVibrateEnabled
        val channelId = ensureChannel(
            context = appContext,
            sound = selectedSound,
            vibrationEnabled = effectiveVibration,
            isOverdue = isOverdue
        )

        if (!NotificationHelper.hasNotificationPermission(appContext)) {
            return false
        }

        val dueSummary = TaskDateTimeHelper.formatDueSummary(locCtx, task, nowMillis, locale)
        val priorityPrefix = if (task.priority == TaskPriority.HIGH) locCtx.getString(R.string.tasks_notif_high_priority) else ""
        val contentLine = buildString {
            append(priorityPrefix)
            append(locCtx.getString(R.string.tasks_notif_due_prefix))
            append(dueSummary)
            if (task.description.isNotBlank()) {
                append(" — ")
                append(task.description.trim())
            }
        }
        val titleText = task.title.ifBlank { locCtx.getString(R.string.tasks_title) }
        val displayTitle = if (isOverdue) {
            locCtx.getString(R.string.tasks_notif_overdue_title_fmt, titleText)
        } else {
            titleText
        }

        val builder = NotificationCompat.Builder(appContext, channelId)
            .setSmallIcon(R.drawable.ic_widget_tasks_logo)
            .setContentTitle(displayTitle)
            .setContentText(contentLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentLine))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(createOpenTaskPendingIntent(appContext, task.id))
            .addAction(
                R.drawable.ic_widget_task_checked,
                locCtx.getString(R.string.tasks_notif_action_done),
                createCompleteActionPendingIntent(appContext, task.id)
            )

        val soundUri = TaskSoundPlayer.soundUri(appContext, selectedSound)
        if (mirrored.notificationSoundEnabled && selectedSound != TaskNotificationSound.SILENT && soundUri != null) {
            builder.setSound(soundUri)
        } else {
            builder.setSilent(true)
        }
        if (!effectiveVibration) {
            builder.setVibrate(longArrayOf(0L))
        }

        return try {
            NotificationManagerCompat.from(appContext)
                .notify(notificationIdFor(task.id), builder.build())
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun cancelTaskNotification(context: Context, taskId: Long) {
        runCatching {
            NotificationManagerCompat.from(context.applicationContext)
                .cancel(notificationIdFor(taskId))
        }
    }
}
