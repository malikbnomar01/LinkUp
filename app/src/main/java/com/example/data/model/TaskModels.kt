package com.example.data.model

import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date
import java.util.Locale

enum class TaskPriority(val label: String, val sortWeight: Int) {
    LOW("Low", 1),
    MEDIUM("Medium", 2),
    HIGH("High", 3);

    companion object {
        fun fromRaw(raw: String?): TaskPriority {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEDIUM
        }
    }
}

enum class TaskRepeatRule(val label: String) {
    NONE("No repeat"),
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly");

    companion object {
        fun fromRaw(raw: String?): TaskRepeatRule {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NONE
        }
    }
}

enum class TaskCategoryTab(val label: String) {
    ALL("All Tasks"),
    TODAY("Today"),
    UPCOMING("Upcoming"),
    COMPLETED("Completed")
}

data class TaskItem(
    val id: Long = 0L,
    val title: String,
    val description: String = "",
    val dueAtMillis: Long,
    val hasDueTime: Boolean = true,
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val isCompleted: Boolean = false,
    val completedAtMillis: Long? = null,
    val reminderEnabled: Boolean = false,
    val reminderAtMillis: Long? = null,
    val lastNotifiedTriggerMillis: Long? = null,
    val repeatRule: TaskRepeatRule = TaskRepeatRule.NONE,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

enum class TasksWidgetSizeClass {
    SMALL,
    MEDIUM,
    LARGE
}

data class TaskSummaryStats(
    val totalCount: Int = 0,
    val pendingCount: Int = 0,
    val completedCount: Int = 0,
    val overdueCount: Int = 0,
    val completionProgress: Float = 0f,
    val nextUpcomingTask: TaskItem? = null,
    val todayTotalCount: Int = 0,
    val todayCompletedCount: Int = 0,
    val todayRemainingCount: Int = 0,
    val dailyCompletionProgress: Float = 0f,
    val dailyCompletionPercent: Int = 0,
    val upcomingCount: Int = 0
)

object TaskDateTimeHelper {

    fun localDateOf(
        millis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): LocalDate {
        return Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate()
    }

    fun defaultDueAtMillisForToday(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val now = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val candidate = now.plusHours(1).withSecond(0).withNano(0)
        return if (candidate.toLocalDate() == now.toLocalDate()) {
            candidate.toInstant().toEpochMilli()
        } else {
            now.toLocalDate().atTime(23, 59).atZone(zoneId).toInstant().toEpochMilli()
        }
    }

    fun combineLocalDateAndTime(
        date: LocalDate,
        hour: Int,
        minute: Int,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        return ZonedDateTime.of(date, LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59)), zoneId)
            .toInstant()
            .toEpochMilli()
    }

    fun isToday(
        task: TaskItem,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        return localDateOf(task.dueAtMillis, zoneId) == localDateOf(nowMillis, zoneId)
    }

    fun isOverdue(
        task: TaskItem,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (task.isCompleted) return false
        return if (task.hasDueTime) {
            task.dueAtMillis < nowMillis
        } else {
            localDateOf(task.dueAtMillis, zoneId).isBefore(localDateOf(nowMillis, zoneId))
        }
    }

    fun isUpcoming(
        task: TaskItem,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (task.isCompleted) return false
        val today = localDateOf(nowMillis, zoneId)
        val dueDate = localDateOf(task.dueAtMillis, zoneId)
        return dueDate.isAfter(today) || (dueDate == today && !isOverdue(task, nowMillis, zoneId))
    }

    fun filterByCategory(
        tasks: List<TaskItem>,
        category: TaskCategoryTab,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<TaskItem> {
        val filtered = when (category) {
            TaskCategoryTab.ALL -> tasks
            TaskCategoryTab.TODAY -> tasks.filter { isToday(it, nowMillis, zoneId) }
            TaskCategoryTab.UPCOMING -> tasks.filter { isUpcoming(it, nowMillis, zoneId) }
            TaskCategoryTab.COMPLETED -> tasks.filter { it.isCompleted }
        }
        return sortTasks(filtered, nowMillis, zoneId)
    }

    fun sortTasks(
        tasks: List<TaskItem>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<TaskItem> {
        return tasks.sortedWith(
            compareBy<TaskItem>(
                { it.isCompleted },
                { !isOverdue(it, nowMillis, zoneId) },
                { it.dueAtMillis },
                { -it.priority.sortWeight },
                { it.id }
            )
        )
    }

    fun selectTodayDashboardTasks(
        tasks: List<TaskItem>,
        maxItems: Int = 4,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<TaskItem> {
        val todayOrOverdue = tasks.filter {
            isToday(it, nowMillis, zoneId) || isOverdue(it, nowMillis, zoneId)
        }.sortedWith(
            compareBy<TaskItem>(
                { it.isCompleted },
                { !isOverdue(it, nowMillis, zoneId) },
                { -it.priority.sortWeight },
                { it.dueAtMillis },
                { it.id }
            )
        )
        return todayOrOverdue.take(maxItems.coerceAtLeast(1))
    }

    fun selectUpcomingPreviewTasks(
        tasks: List<TaskItem>,
        maxItems: Int = 2,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<TaskItem> {
        val today = localDateOf(nowMillis, zoneId)
        return tasks.filter {
            !it.isCompleted && localDateOf(it.dueAtMillis, zoneId).isAfter(today)
        }.sortedWith(
            compareBy<TaskItem>(
                { it.dueAtMillis },
                { -it.priority.sortWeight },
                { it.id }
            )
        ).take(maxItems.coerceAtLeast(1))
    }

    fun summarize(
        tasks: List<TaskItem>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): TaskSummaryStats {
        val total = tasks.size
        val completed = tasks.count { it.isCompleted }
        val pendingList = tasks.filter { !it.isCompleted }
        val overdue = pendingList.count { isOverdue(it, nowMillis, zoneId) }
        val progress = if (total > 0) completed.toFloat() / total.toFloat() else 0f

        val todayTasks = tasks.filter { isToday(it, nowMillis, zoneId) }
        val todayTotal = todayTasks.size
        val todayCompleted = todayTasks.count { it.isCompleted }
        val todayRemaining = todayTotal - todayCompleted
        val dailyProgress = when {
            todayTotal > 0 -> todayCompleted.toFloat() / todayTotal.toFloat()
            total > 0 -> progress
            else -> 0f
        }
        val dailyPercent = (dailyProgress * 100f).toInt().coerceIn(0, 100)
        val upcomingCount = tasks.count { isUpcoming(it, nowMillis, zoneId) }

        val upcomingFuture = pendingList
            .filter { !isOverdue(it, nowMillis, zoneId) }
            .minWithOrNull(compareBy<TaskItem>({ it.dueAtMillis }, { -it.priority.sortWeight }))
        val nextTask = upcomingFuture ?: pendingList.minWithOrNull(
            compareBy<TaskItem>({ it.dueAtMillis }, { -it.priority.sortWeight })
        )
        return TaskSummaryStats(
            totalCount = total,
            pendingCount = pendingList.size,
            completedCount = completed,
            overdueCount = overdue,
            completionProgress = progress,
            nextUpcomingTask = nextTask,
            todayTotalCount = todayTotal,
            todayCompletedCount = todayCompleted,
            todayRemainingCount = todayRemaining,
            dailyCompletionProgress = dailyProgress,
            dailyCompletionPercent = dailyPercent,
            upcomingCount = upcomingCount
        )
    }

    fun selectWidgetDisplayTasks(
        tasks: List<TaskItem>,
        maxItems: Int = 4,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<TaskItem> {
        val cappedMax = maxItems.coerceIn(1, 5)
        val todayTasks = tasks.filter { isToday(it, nowMillis, zoneId) }
            .sortedWith(
                compareBy<TaskItem>(
                    { it.isCompleted },
                    { -it.priority.sortWeight },
                    { it.dueAtMillis },
                    { it.id }
                )
            )
        val remainingNeeded = (cappedMax - todayTasks.size).coerceAtLeast(0)
        if (remainingNeeded == 0) {
            return todayTasks.take(cappedMax)
        }
        val todayIds = todayTasks.mapTo(HashSet()) { it.id }
        val extraPending = tasks
            .filter { !it.isCompleted && it.id !in todayIds }
            .sortedWith(
                compareBy<TaskItem>(
                    { !isOverdue(it, nowMillis, zoneId) },
                    { it.dueAtMillis },
                    { -it.priority.sortWeight }
                )
            )
            .take(remainingNeeded)
        return (todayTasks + extraPending).take(cappedMax)
    }

    fun nextOccurrenceMillis(
        baseMillis: Long,
        repeatRule: TaskRepeatRule,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        if (repeatRule == TaskRepeatRule.NONE) return null
        val zoned = Instant.ofEpochMilli(baseMillis).atZone(zoneId)
        val next = when (repeatRule) {
            TaskRepeatRule.DAILY -> zoned.plusDays(1)
            TaskRepeatRule.WEEKLY -> zoned.plusWeeks(1)
            TaskRepeatRule.MONTHLY -> zoned.plusMonths(1)
            TaskRepeatRule.NONE -> return null
        }
        return next.toInstant().toEpochMilli()
    }

    fun buildNextRecurringTask(
        completedTask: TaskItem,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): TaskItem? {
        val nextDue = nextOccurrenceMillis(completedTask.dueAtMillis, completedTask.repeatRule, zoneId)
            ?: return null
        val delta = nextDue - completedTask.dueAtMillis
        val nextReminder = if (completedTask.reminderEnabled) {
            val baseReminder = completedTask.reminderAtMillis ?: completedTask.dueAtMillis
            baseReminder + delta
        } else {
            null
        }
        return completedTask.copy(
            id = 0L,
            dueAtMillis = nextDue,
            isCompleted = false,
            completedAtMillis = null,
            reminderAtMillis = nextReminder,
            lastNotifiedTriggerMillis = null,
            createdAtMillis = nowMillis,
            updatedAtMillis = nowMillis
        )
    }

    fun formatDueSummary(
        task: TaskItem,
        nowMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val today = localDateOf(nowMillis, zoneId)
        val dueDate = localDateOf(task.dueAtMillis, zoneId)
        val datePart = when (dueDate) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            today.minusDays(1) -> "Yesterday"
            else -> SimpleDateFormat("EEE, MMM d", locale).format(Date(task.dueAtMillis))
        }
        return if (task.hasDueTime) {
            val timePart = SimpleDateFormat("h:mm a", locale).format(Date(task.dueAtMillis))
            "$datePart • $timePart"
        } else {
            datePart
        }
    }

    fun formatTimeOnly(
        task: TaskItem,
        locale: Locale = Locale.getDefault()
    ): String {
        return if (task.hasDueTime) {
            SimpleDateFormat("h:mm a", locale).format(Date(task.dueAtMillis))
        } else {
            "Anytime"
        }
    }

    fun formatTodayHeader(
        nowMillis: Long = System.currentTimeMillis(),
        locale: Locale = Locale.getDefault()
    ): String {
        return SimpleDateFormat("EEEE, MMM d", locale).format(Date(nowMillis))
    }
}
