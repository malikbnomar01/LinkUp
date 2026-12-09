package com.example.data.local

import android.content.Context
import com.example.data.model.TaskDateTimeHelper
import com.example.data.model.TaskItem
import com.example.data.model.TaskPriority
import com.example.data.model.TaskRepeatRule
import com.example.tasks.TaskNotificationHelper
import com.example.tasks.TaskReminderScheduler
import com.example.widget.TasksWidgetUpdater
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class TaskRepository(
    private val appContext: Context,
    private val taskDao: TaskDao
) {
    val allTasks: Flow<List<TaskItem>> = taskDao.observeAllTasks().map { entities ->
        entities.map { it.toTaskItem() }
    }

    suspend fun getAllTasksSync(): List<TaskItem> {
        return taskDao.getAllTasksSync().map { it.toTaskItem() }
    }

    suspend fun getTaskById(taskId: Long): TaskItem? {
        return taskDao.getTaskById(taskId)?.toTaskItem()
    }

    suspend fun getPendingReminderTasks(): List<TaskItem> {
        return taskDao.getPendingReminderTasks().map { it.toTaskItem() }
    }

    suspend fun createTask(
        title: String,
        description: String = "",
        dueAtMillis: Long = TaskDateTimeHelper.defaultDueAtMillisForToday(),
        hasDueTime: Boolean = true,
        priority: TaskPriority = TaskPriority.MEDIUM,
        reminderEnabled: Boolean = false,
        reminderAtMillis: Long? = null,
        repeatRule: TaskRepeatRule = TaskRepeatRule.NONE
    ): TaskItem {
        val now = System.currentTimeMillis()
        val effectiveReminderAt = if (reminderEnabled) {
            reminderAtMillis ?: dueAtMillis
        } else {
            null
        }
        val entity = TaskEntity(
            title = title.trim().ifBlank { "Untitled task" },
            description = description.trim(),
            dueAtMillis = dueAtMillis,
            hasDueTime = hasDueTime,
            priority = priority.name,
            isCompleted = false,
            completedAtMillis = null,
            reminderEnabled = reminderEnabled,
            reminderAtMillis = effectiveReminderAt,
            lastNotifiedTriggerMillis = null,
            repeatRule = repeatRule.name,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        val newId = taskDao.insertTask(entity)
        val saved = entity.copy(id = newId).toTaskItem()
        if (saved.reminderEnabled) {
            TaskReminderScheduler.scheduleReminder(appContext, saved, now)
        }
        TasksWidgetUpdater.updateAllWidgetsSync(appContext)
        return saved
    }

    suspend fun updateTask(updated: TaskItem): TaskItem {
        val now = System.currentTimeMillis()
        val existing = taskDao.getTaskById(updated.id)?.toTaskItem()
        val normalizedReminderAt = if (updated.reminderEnabled) {
            updated.reminderAtMillis ?: updated.dueAtMillis
        } else {
            null
        }
        val reminderChanged = existing == null ||
            existing.reminderEnabled != updated.reminderEnabled ||
            existing.reminderAtMillis != normalizedReminderAt

        val finalized = updated.copy(
            title = updated.title.trim().ifBlank { "Untitled task" },
            description = updated.description.trim(),
            reminderAtMillis = normalizedReminderAt,
            lastNotifiedTriggerMillis = if (reminderChanged) null else updated.lastNotifiedTriggerMillis,
            updatedAtMillis = now
        )
        taskDao.updateTask(TaskEntity.fromTaskItem(finalized))

        if (finalized.isCompleted || !finalized.reminderEnabled) {
            TaskReminderScheduler.cancelReminder(appContext, finalized.id)
        } else {
            TaskReminderScheduler.scheduleReminder(appContext, finalized, now)
        }
        TasksWidgetUpdater.updateAllWidgetsSync(appContext)
        return finalized
    }

    suspend fun toggleTaskCompletion(taskId: Long): TaskItem? {
        val current = taskDao.getTaskById(taskId)?.toTaskItem() ?: return null
        return setTaskCompleted(current, !current.isCompleted)
    }

    suspend fun markTaskCompleted(taskId: Long): TaskItem? {
        val current = taskDao.getTaskById(taskId)?.toTaskItem() ?: return null
        if (current.isCompleted) return current
        return setTaskCompleted(current, true)
    }

    private suspend fun setTaskCompleted(current: TaskItem, completed: Boolean): TaskItem {
        val now = System.currentTimeMillis()
        val updated = current.copy(
            isCompleted = completed,
            completedAtMillis = if (completed) now else null,
            updatedAtMillis = now
        )
        taskDao.updateTask(TaskEntity.fromTaskItem(updated))

        if (completed) {
            TaskReminderScheduler.cancelReminder(appContext, updated.id)
            TaskNotificationHelper.cancelTaskNotification(appContext, updated.id)

            // Spawn next recurring occurrence when completing a repeating task.
            val nextOccurrence = TaskDateTimeHelper.buildNextRecurringTask(updated, now)
            if (nextOccurrence != null) {
                val nextId = taskDao.insertTask(TaskEntity.fromTaskItem(nextOccurrence))
                val savedNext = nextOccurrence.copy(id = nextId)
                if (savedNext.reminderEnabled) {
                    TaskReminderScheduler.scheduleReminder(appContext, savedNext, now)
                }
            }
        } else if (updated.reminderEnabled) {
            TaskReminderScheduler.scheduleReminder(appContext, updated, now)
        }

        TasksWidgetUpdater.updateAllWidgetsSync(appContext)
        return updated
    }

    suspend fun deleteTask(taskId: Long) {
        TaskReminderScheduler.cancelReminder(appContext, taskId)
        TaskNotificationHelper.cancelTaskNotification(appContext, taskId)
        taskDao.deleteTaskById(taskId)
        TasksWidgetUpdater.updateAllWidgetsSync(appContext)
    }

    suspend fun markReminderNotified(taskId: Long, triggeredAtMillis: Long) {
        taskDao.markReminderNotified(
            taskId = taskId,
            triggeredAtMillis = triggeredAtMillis,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    companion object {
        @Volatile
        private var INSTANCE: TaskRepository? = null
        @Volatile
        private var instanceAppContext: Context? = null

        fun getInstance(context: Context): TaskRepository {
            val appCtx = context.applicationContext
            val existing = INSTANCE
            if (existing != null && instanceAppContext === appCtx) {
                return existing
            }
            return synchronized(this) {
                val cur = INSTANCE
                if (cur != null && instanceAppContext === appCtx) {
                    return@synchronized cur
                }
                val repo = TaskRepository(appCtx, AppDatabase.getDatabase(appCtx).taskDao())
                INSTANCE = repo
                instanceAppContext = appCtx
                repo
            }
        }
    }
}
