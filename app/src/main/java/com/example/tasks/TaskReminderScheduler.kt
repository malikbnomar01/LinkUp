package com.example.tasks

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.example.data.local.TaskRepository
import com.example.data.model.TaskItem

object TaskReminderScheduler {

    const val ACTION_TASK_REMINDER_TRIGGER = "com.example.tasks.ACTION_TASK_REMINDER_TRIGGER"
    const val EXTRA_TASK_ID = "extra_task_id"
    const val EXTRA_TRIGGER_MILLIS = "extra_trigger_millis"

    private const val REQUEST_CODE_BASE = 41_000

    fun requestCodeFor(taskId: Long): Int {
        return REQUEST_CODE_BASE + ((taskId and 0x3FFFL).toInt())
    }

    fun buildAlarmIntent(
        context: Context,
        taskId: Long,
        triggerMillis: Long = 0L
    ): Intent {
        return Intent(context.applicationContext, TaskReminderReceiver::class.java).apply {
            action = ACTION_TASK_REMINDER_TRIGGER
            data = Uri.parse("linkup://task_reminder/$taskId")
            putExtra(EXTRA_TASK_ID, taskId)
            if (triggerMillis > 0L) {
                putExtra(EXTRA_TRIGGER_MILLIS, triggerMillis)
            }
        }
    }

    fun scheduleReminder(
        context: Context,
        task: TaskItem,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val appContext = context.applicationContext
        // Cancel any previous alarm for this task ID to prevent duplicates.
        cancelReminder(appContext, task.id)

        if (task.id <= 0L || task.isCompleted || !task.reminderEnabled) {
            return
        }

        val targetTrigger = (task.reminderAtMillis ?: task.dueAtMillis)
        if (targetTrigger <= 0L) return

        // Avoid re-scheduling an alarm whose exact trigger was already delivered.
        if (task.lastNotifiedTriggerMillis == targetTrigger) {
            return
        }

        val effectiveTrigger = if (targetTrigger <= nowMillis) {
            nowMillis + 1_500L
        } else {
            targetTrigger
        }

        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(task.id),
            buildAlarmIntent(appContext, task.id, targetTrigger),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        runCatching {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    effectiveTrigger,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    effectiveTrigger,
                    pendingIntent
                )
            }
        }.onFailure {
            runCatching {
                alarmManager.set(AlarmManager.RTC_WAKEUP, effectiveTrigger, pendingIntent)
            }
        }
    }

    fun cancelReminder(context: Context, taskId: Long) {
        if (taskId <= 0L) return
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(taskId),
            buildAlarmIntent(appContext, taskId),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(taskId),
            buildAlarmIntent(appContext, taskId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching { alarmManager.cancel(pendingIntent) }
        runCatching { pendingIntent.cancel() }
    }

    suspend fun rescheduleAllPendingReminders(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val appContext = context.applicationContext
        val repository = TaskRepository.getInstance(appContext)
        val pendingTasks = repository.getPendingReminderTasks()
        pendingTasks.forEach { task ->
            scheduleReminder(appContext, task, nowMillis)
        }
    }
}
