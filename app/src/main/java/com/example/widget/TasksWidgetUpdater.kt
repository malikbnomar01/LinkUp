package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.TaskRepository
import com.example.data.local.VaultManager
import com.example.data.model.TaskCategoryTab
import com.example.data.model.TaskDateTimeHelper
import com.example.data.model.TaskItem
import com.example.data.model.TaskPriority
import com.example.data.model.TasksWidgetSizeClass
import com.example.tasks.TaskQuickAddActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object TasksWidgetUpdater {

    const val ACTION_OPEN_TASKS_FROM_WIDGET = "com.example.widget.ACTION_OPEN_TASKS_FROM_WIDGET"
    const val ACTION_TOGGLE_TASK_FROM_WIDGET = "com.example.widget.ACTION_TOGGLE_TASK_FROM_WIDGET"
    const val ACTION_OPEN_SUBSCRIPTION_FROM_WIDGET = "com.example.widget.ACTION_OPEN_SUBSCRIPTION_FROM_WIDGET"
    const val EXTRA_OPEN_TASKS_PAGE = "extra_open_tasks_page"
    const val EXTRA_TASK_ID = "extra_task_id"
    const val EXTRA_TASK_CATEGORY = "extra_task_category"
    const val EXTRA_OPEN_SUBSCRIPTION_PAGE = "extra_open_subscription_page"

    private const val REQ_OPEN_TASKS_BASE = 61_000
    private const val REQ_QUICK_ADD = 62_000
    private const val REQ_TOGGLE_TASK_BASE = 63_000
    private const val REQ_OPEN_SUBSCRIPTION = 64_000
    private const val MAX_LAYOUT_ROWS = 5
    private val widgetUpdateLock = Any()

    fun getActiveWidgetIds(context: Context): IntArray {
        val manager = AppWidgetManager.getInstance(context.applicationContext) ?: return intArrayOf()
        return runCatching {
            manager.getAppWidgetIds(ComponentName(context.applicationContext, TasksWidgetProvider::class.java))
        }.getOrDefault(intArrayOf())
    }

    fun createOpenTasksIntent(
        context: Context,
        taskId: Long = -1L,
        category: TaskCategoryTab? = null
    ): Intent {
        return Intent(context.applicationContext, MainActivity::class.java).apply {
            action = ACTION_OPEN_TASKS_FROM_WIDGET
            data = Uri.parse(
                when {
                    taskId > 0L -> "linkup://tasks/widget/$taskId"
                    category != null -> "linkup://tasks/widget/category/${category.name.lowercase()}"
                    else -> "linkup://tasks/widget/all"
                }
            )
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_TASKS_PAGE, true)
            if (taskId > 0L) {
                putExtra(EXTRA_TASK_ID, taskId)
            }
            if (category != null) {
                putExtra(EXTRA_TASK_CATEGORY, category.name)
            }
        }
    }

    fun createOpenTasksPendingIntent(
        context: Context,
        taskId: Long = -1L,
        category: TaskCategoryTab? = null
    ): PendingIntent {
        val reqCode = when {
            taskId > 0L -> REQ_OPEN_TASKS_BASE + 1 + ((taskId and 0x0FFFL).toInt())
            category != null -> REQ_OPEN_TASKS_BASE + 5_000 + category.ordinal
            else -> REQ_OPEN_TASKS_BASE
        }
        return PendingIntent.getActivity(
            context.applicationContext,
            reqCode,
            createOpenTasksIntent(context, taskId, category),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun createOpenSubscriptionIntent(context: Context): Intent {
        return Intent(context.applicationContext, MainActivity::class.java).apply {
            action = ACTION_OPEN_SUBSCRIPTION_FROM_WIDGET
            data = Uri.parse("linkup://subscription/widget")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_SUBSCRIPTION_PAGE, true)
        }
    }

    fun createOpenSubscriptionPendingIntent(context: Context): PendingIntent {
        return PendingIntent.getActivity(
            context.applicationContext,
            REQ_OPEN_SUBSCRIPTION,
            createOpenSubscriptionIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun createQuickAddIntent(context: Context): Intent {
        return Intent(context.applicationContext, TaskQuickAddActivity::class.java).apply {
            action = TaskQuickAddActivity.ACTION_QUICK_ADD_FROM_WIDGET
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
    }

    fun createQuickAddPendingIntent(context: Context): PendingIntent {
        return PendingIntent.getActivity(
            context.applicationContext,
            REQ_QUICK_ADD,
            createQuickAddIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun createToggleTaskIntent(context: Context, taskId: Long): Intent {
        return Intent(context.applicationContext, TasksWidgetProvider::class.java).apply {
            action = ACTION_TOGGLE_TASK_FROM_WIDGET
            data = Uri.parse("linkup://tasks_widget/toggle/$taskId")
            putExtra(EXTRA_TASK_ID, taskId)
        }
    }

    fun createToggleTaskPendingIntent(context: Context, taskId: Long): PendingIntent {
        val reqCode = REQ_TOGGLE_TASK_BASE + ((taskId and 0x3FFFL).toInt())
        return PendingIntent.getBroadcast(
            context.applicationContext,
            reqCode,
            createToggleTaskIntent(context, taskId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun refreshAllWidgetsAsync(context: Context) {
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { updateAllWidgetsSync(appContext) }
        }
    }

    fun buildRemoteViews(
        context: Context,
        tasks: List<TaskItem>,
        nowMillis: Long = System.currentTimeMillis(),
        options: Bundle? = null,
        config: TasksWidgetConfig = TasksWidgetPrefs.getConfig(context),
        isPremiumActive: Boolean = VaultManager(context.applicationContext).isPremiumActive()
    ): RemoteViews {
        val appContext = context.applicationContext
        val views = RemoteViews(appContext.packageName, R.layout.widget_linkup_tasks)

        val sizeClass = TasksWidgetPrefs.classifySize(options)
        val maxVisibleRows = TasksWidgetPrefs.effectiveRowCount(sizeClass, config.taskCount)

        val summary = TaskDateTimeHelper.summarize(tasks, nowMillis)
        val displayTasks = TaskDateTimeHelper.selectWidgetDisplayTasks(
            tasks = tasks,
            maxItems = maxVisibleRows,
            nowMillis = nowMillis
        )

        views.setTextViewText(R.id.tasks_widget_date, TaskDateTimeHelper.formatTodayHeader(nowMillis))
        views.setViewVisibility(
            R.id.tasks_widget_date,
            if (sizeClass == TasksWidgetSizeClass.SMALL) View.GONE else View.VISIBLE
        )

        val badgeText = when {
            summary.pendingCount > 0 -> "${summary.pendingCount} pending"
            summary.totalCount > 0 -> "All done"
            else -> appContext.getString(R.string.tasks_widget_zero_pending)
        }
        views.setTextViewText(R.id.tasks_widget_pending_badge, badgeText)

        // Optional Progress Bar
        if (config.showProgressBar) {
            views.setViewVisibility(R.id.tasks_widget_progress_container, View.VISIBLE)
            views.setProgressBar(
                R.id.tasks_widget_progress_bar,
                100,
                summary.dailyCompletionPercent,
                false
            )
            views.setTextViewText(
                R.id.tasks_widget_progress_percent,
                "${summary.dailyCompletionPercent}%"
            )
            if (sizeClass == TasksWidgetSizeClass.SMALL) {
                views.setViewVisibility(R.id.tasks_widget_progress_counts, View.GONE)
            } else {
                views.setViewVisibility(R.id.tasks_widget_progress_counts, View.VISIBLE)
                views.setTextViewText(
                    R.id.tasks_widget_progress_counts,
                    "${summary.todayCompletedCount} done • ${summary.todayRemainingCount} left"
                )
            }
        } else {
            views.setViewVisibility(R.id.tasks_widget_progress_container, View.GONE)
        }

        val openTasksPi = createOpenTasksPendingIntent(appContext)
        val openSubPi = createOpenSubscriptionPendingIntent(appContext)
        val quickAddPi = createQuickAddPendingIntent(appContext)

        val headerClickPi = if (isPremiumActive) openTasksPi else openSubPi
        val actionAddPi = if (isPremiumActive) quickAddPi else openSubPi

        views.setOnClickPendingIntent(R.id.tasks_widget_header_row, headerClickPi)
        views.setOnClickPendingIntent(R.id.tasks_widget_brand_logo, headerClickPi)
        views.setOnClickPendingIntent(R.id.tasks_widget_title, headerClickPi)
        views.setOnClickPendingIntent(R.id.tasks_widget_footer_hint, headerClickPi)
        views.setOnClickPendingIntent(R.id.tasks_widget_add_button, actionAddPi)
        views.setImageViewResource(
            R.id.tasks_widget_add_button,
            if (isPremiumActive) R.drawable.ic_widget_add_plus else R.drawable.ic_widget_lock
        )

        if (isPremiumActive) {
            views.setViewVisibility(R.id.tasks_widget_locked_banner, View.GONE)
        } else {
            views.setViewVisibility(R.id.tasks_widget_locked_banner, View.VISIBLE)
            views.setTextViewText(
                R.id.tasks_widget_locked_text,
                appContext.getString(R.string.tasks_widget_locked_banner)
            )
            views.setOnClickPendingIntent(R.id.tasks_widget_locked_banner, openSubPi)
        }

        val rowIds = intArrayOf(
            R.id.tasks_widget_row_0,
            R.id.tasks_widget_row_1,
            R.id.tasks_widget_row_2,
            R.id.tasks_widget_row_3,
            R.id.tasks_widget_row_4
        )
        val checkboxIds = intArrayOf(
            R.id.tasks_widget_checkbox_0,
            R.id.tasks_widget_checkbox_1,
            R.id.tasks_widget_checkbox_2,
            R.id.tasks_widget_checkbox_3,
            R.id.tasks_widget_checkbox_4
        )
        val priorityIds = intArrayOf(
            R.id.tasks_widget_priority_0,
            R.id.tasks_widget_priority_1,
            R.id.tasks_widget_priority_2,
            R.id.tasks_widget_priority_3,
            R.id.tasks_widget_priority_4
        )
        val titleIds = intArrayOf(
            R.id.tasks_widget_item_title_0,
            R.id.tasks_widget_item_title_1,
            R.id.tasks_widget_item_title_2,
            R.id.tasks_widget_item_title_3,
            R.id.tasks_widget_item_title_4
        )
        val timeIds = intArrayOf(
            R.id.tasks_widget_item_time_0,
            R.id.tasks_widget_item_time_1,
            R.id.tasks_widget_item_time_2,
            R.id.tasks_widget_item_time_3,
            R.id.tasks_widget_item_time_4
        )

        val primaryColor = ContextCompat.getColor(appContext, R.color.tasks_widget_text_primary)
        val completedColor = ContextCompat.getColor(appContext, R.color.tasks_widget_text_completed)

        if (displayTasks.isEmpty()) {
            views.setViewVisibility(R.id.tasks_widget_list_container, View.GONE)
            views.setViewVisibility(R.id.tasks_widget_empty_state, View.VISIBLE)
            views.setOnClickPendingIntent(R.id.tasks_widget_empty_state, actionAddPi)
            views.setViewVisibility(
                R.id.tasks_widget_footer_hint,
                if (sizeClass == TasksWidgetSizeClass.SMALL) View.GONE else View.VISIBLE
            )
            views.setTextViewText(
                R.id.tasks_widget_footer_hint,
                if (isPremiumActive) {
                    appContext.getString(R.string.tasks_widget_open_tasks_hint)
                } else {
                    appContext.getString(R.string.tasks_widget_locked_banner)
                }
            )
        } else {
            views.setViewVisibility(R.id.tasks_widget_empty_state, View.GONE)
            views.setViewVisibility(R.id.tasks_widget_list_container, View.VISIBLE)

            for (i in 0 until MAX_LAYOUT_ROWS) {
                if (i < displayTasks.size) {
                    val task = displayTasks[i]
                    views.setViewVisibility(rowIds[i], View.VISIBLE)
                    views.setTextViewText(titleIds[i], task.title)
                    views.setTextViewText(
                        timeIds[i],
                        if (TaskDateTimeHelper.isToday(task, nowMillis)) {
                            TaskDateTimeHelper.formatTimeOnly(task)
                        } else {
                            TaskDateTimeHelper.formatDueSummary(task, nowMillis)
                        }
                    )
                    views.setTextColor(
                        titleIds[i],
                        if (task.isCompleted || !isPremiumActive) completedColor else primaryColor
                    )
                    views.setInt(
                        titleIds[i],
                        "setPaintFlags",
                        if (task.isCompleted) {
                            Paint.STRIKE_THRU_TEXT_FLAG or Paint.ANTI_ALIAS_FLAG
                        } else {
                            Paint.ANTI_ALIAS_FLAG
                        }
                    )
                    views.setImageViewResource(
                        checkboxIds[i],
                        if (task.isCompleted) R.drawable.ic_widget_task_checked else R.drawable.ic_widget_task_unchecked
                    )
                    views.setInt(
                        checkboxIds[i],
                        "setImageAlpha",
                        if (isPremiumActive) 255 else 100
                    )
                    views.setImageViewResource(
                        priorityIds[i],
                        when (task.priority) {
                            TaskPriority.HIGH -> R.drawable.ic_widget_priority_high
                            TaskPriority.MEDIUM -> R.drawable.ic_widget_priority_medium
                            TaskPriority.LOW -> R.drawable.ic_widget_priority_low
                        }
                    )
                    if (isPremiumActive) {
                        views.setOnClickPendingIntent(
                            checkboxIds[i],
                            createToggleTaskPendingIntent(appContext, task.id)
                        )
                        views.setOnClickPendingIntent(
                            rowIds[i],
                            createOpenTasksPendingIntent(appContext, task.id)
                        )
                    } else {
                        views.setOnClickPendingIntent(checkboxIds[i], openSubPi)
                        views.setOnClickPendingIntent(rowIds[i], openSubPi)
                    }
                } else {
                    views.setViewVisibility(rowIds[i], View.GONE)
                }
            }

            if (sizeClass == TasksWidgetSizeClass.SMALL) {
                views.setViewVisibility(R.id.tasks_widget_footer_hint, View.GONE)
            } else {
                views.setViewVisibility(R.id.tasks_widget_footer_hint, View.VISIBLE)
                val remainingTasks = (tasks.size - displayTasks.size).coerceAtLeast(0)
                val footerText = when {
                    !isPremiumActive -> appContext.getString(R.string.tasks_widget_locked_banner)
                    remainingTasks > 0 -> "+$remainingTasks more • Open Tasks"
                    sizeClass == TasksWidgetSizeClass.LARGE && summary.upcomingCount > 0 ->
                        "Upcoming: ${summary.upcomingCount} • Open Tasks"
                    else -> appContext.getString(R.string.tasks_widget_open_tasks_hint)
                }
                views.setTextViewText(R.id.tasks_widget_footer_hint, footerText)
            }
        }

        return views
    }

    suspend fun updateAllWidgetsSync(
        context: Context,
        appWidgetManager: AppWidgetManager? = null,
        appWidgetIds: IntArray? = null
    ) {
        val appContext = context.applicationContext
        val manager = appWidgetManager ?: AppWidgetManager.getInstance(appContext) ?: return
        val ids = appWidgetIds ?: getActiveWidgetIds(appContext)
        if (ids.isEmpty()) return

        val tasks = TaskRepository.getInstance(appContext).getAllTasksSync()
        val isPremiumActive = VaultManager(appContext).isPremiumActive()
        val nowMillis = System.currentTimeMillis()
        for (widgetId in ids) {
            val options = runCatching { manager.getAppWidgetOptions(widgetId) }.getOrNull()
            val config = TasksWidgetPrefs.getConfig(appContext, widgetId)
            val views = buildRemoteViews(
                context = appContext,
                tasks = tasks,
                nowMillis = nowMillis,
                options = options,
                config = config,
                isPremiumActive = isPremiumActive
            )
            synchronized(widgetUpdateLock) {
                runCatching {
                    manager.updateAppWidget(widgetId, views)
                }.onFailure { err ->
                    android.util.Log.e("TasksWidgetUpdater", "Failed updating widget $widgetId", err)
                }
            }
        }
    }
}
