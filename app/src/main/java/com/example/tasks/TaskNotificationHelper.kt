package com.example.tasks

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.TaskDateTimeHelper
import com.example.data.model.TaskItem
import com.example.data.model.TaskPriority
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

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_TASK_REMINDERS,
            context.getString(R.string.tasks_notif_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.tasks_notif_channel_desc)
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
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

    fun showTaskReminder(context: Context, task: TaskItem): Boolean {
        val appContext = context.applicationContext
        ensureChannel(appContext)
        if (!NotificationHelper.hasNotificationPermission(appContext)) {
            return false
        }

        val dueSummary = TaskDateTimeHelper.formatDueSummary(task)
        val priorityPrefix = if (task.priority == TaskPriority.HIGH) "High priority • " else ""
        val contentLine = buildString {
            append(priorityPrefix)
            append("Due ")
            append(dueSummary)
            if (task.description.isNotBlank()) {
                append(" — ")
                append(task.description.trim())
            }
        }

        val builder = NotificationCompat.Builder(appContext, CHANNEL_TASK_REMINDERS)
            .setSmallIcon(R.drawable.ic_widget_tasks_logo)
            .setContentTitle(task.title.ifBlank { appContext.getString(R.string.tasks_title) })
            .setContentText(contentLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentLine))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(createOpenTaskPendingIntent(appContext, task.id))
            .addAction(
                R.drawable.ic_widget_task_checked,
                appContext.getString(R.string.tasks_notif_action_done),
                createCompleteActionPendingIntent(appContext, task.id)
            )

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
