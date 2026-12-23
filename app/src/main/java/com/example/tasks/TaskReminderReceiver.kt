package com.example.tasks

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.TaskRepository
import com.example.widget.TasksWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TaskReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext ?: context
        val action = intent.action ?: return

        val pendingResult = runCatching { goAsync() }.getOrNull()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    TaskReminderScheduler.ACTION_TASK_REMINDER_TRIGGER -> {
                        val taskId = runCatching { intent.getLongExtra(TaskReminderScheduler.EXTRA_TASK_ID, -1L) }.getOrDefault(-1L)
                        val scheduledTrigger = runCatching { intent.getLongExtra(TaskReminderScheduler.EXTRA_TRIGGER_MILLIS, -1L) }.getOrDefault(-1L)
                        if (taskId > 0L) {
                            handleReminderTrigger(appContext, taskId, scheduledTrigger)
                        }
                    }
                    ACTION_COMPLETE_TASK_FROM_NOTIFICATION -> {
                        val taskId = runCatching { intent.getLongExtra(TaskNotificationHelper.EXTRA_TASK_ID, -1L) }.getOrDefault(-1L)
                        if (taskId > 0L) {
                            TaskNotificationHelper.cancelTaskNotification(appContext, taskId)
                            TaskRepository.getInstance(appContext).markTaskCompleted(taskId)
                        }
                    }
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_LOCKED_BOOT_COMPLETED,
                    ACTION_QUICKBOOT_POWERON,
                    Intent.ACTION_MY_PACKAGE_REPLACED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED -> {
                        TaskReminderScheduler.rescheduleAllPendingReminders(appContext)
                        TasksWidgetUpdater.updateAllWidgetsSync(appContext)
                    }
                }
            } catch (_: Throwable) {
                // Prevent background receiver crash on DB/Alarm/Notification errors
            } finally {
                runCatching { pendingResult?.finish() }
            }
        }
    }

    private suspend fun handleReminderTrigger(
        context: Context,
        taskId: Long,
        scheduledTrigger: Long
    ) {
        val repository = TaskRepository.getInstance(context)
        val task = repository.getTaskById(taskId) ?: return
        if (task.isCompleted || !task.reminderEnabled) return

        val baseTrigger = task.reminderAtMillis ?: task.dueAtMillis
        val currentTrigger = TaskReminderScheduler.computeTriggerMillis(context, task)
        // Prevent duplicate firing for the same trigger timestamp.
        if (task.lastNotifiedTriggerMillis == currentTrigger) return
        if (scheduledTrigger > 0L && currentTrigger > 0L &&
            scheduledTrigger != currentTrigger && scheduledTrigger != baseTrigger
        ) {
            // Stale alarm from before an edit; ensure latest trigger is scheduled.
            TaskReminderScheduler.scheduleReminder(context, task)
            return
        }

        TaskNotificationHelper.showTaskReminder(context, task)
        repository.markReminderNotified(task.id, currentTrigger)
    }

    companion object {
        const val ACTION_COMPLETE_TASK_FROM_NOTIFICATION =
            "com.example.tasks.ACTION_COMPLETE_TASK_FROM_NOTIFICATION"
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    }
}
