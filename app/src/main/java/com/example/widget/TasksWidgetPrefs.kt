package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Bundle
import com.example.data.model.TasksWidgetSizeClass

data class TasksWidgetConfig(
    val taskCount: Int = TasksWidgetPrefs.DEFAULT_TASK_COUNT,
    val showProgressBar: Boolean = TasksWidgetPrefs.DEFAULT_SHOW_PROGRESS_BAR
)

object TasksWidgetPrefs {

    private const val PREFS_NAME = "linkup_tasks_widget_prefs"
    private const val KEY_DEFAULT_TASK_COUNT = "default_task_count"
    private const val KEY_DEFAULT_SHOW_PROGRESS = "default_show_progress"
    private const val KEY_WIDGET_TASK_COUNT_PREFIX = "widget_task_count_"
    private const val KEY_WIDGET_SHOW_PROGRESS_PREFIX = "widget_show_progress_"

    const val MIN_TASK_COUNT = 3
    const val MAX_TASK_COUNT = 5
    const val DEFAULT_TASK_COUNT = 4
    const val DEFAULT_SHOW_PROGRESS_BAR = true

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getConfig(context: Context, appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID): TasksWidgetConfig {
        val sp = prefs(context)
        val defaultCount = sp.getInt(KEY_DEFAULT_TASK_COUNT, DEFAULT_TASK_COUNT)
            .coerceIn(MIN_TASK_COUNT, MAX_TASK_COUNT)
        val defaultShowProgress = sp.getBoolean(KEY_DEFAULT_SHOW_PROGRESS, DEFAULT_SHOW_PROGRESS_BAR)

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            return TasksWidgetConfig(
                taskCount = defaultCount,
                showProgressBar = defaultShowProgress
            )
        }

        val countKey = "$KEY_WIDGET_TASK_COUNT_PREFIX$appWidgetId"
        val progressKey = "$KEY_WIDGET_SHOW_PROGRESS_PREFIX$appWidgetId"
        val taskCount = if (sp.contains(countKey)) {
            sp.getInt(countKey, defaultCount).coerceIn(MIN_TASK_COUNT, MAX_TASK_COUNT)
        } else {
            defaultCount
        }
        val showProgress = if (sp.contains(progressKey)) {
            sp.getBoolean(progressKey, defaultShowProgress)
        } else {
            defaultShowProgress
        }
        return TasksWidgetConfig(taskCount = taskCount, showProgressBar = showProgress)
    }

    fun setGlobalConfig(
        context: Context,
        taskCount: Int,
        showProgressBar: Boolean
    ) {
        val clampedCount = taskCount.coerceIn(MIN_TASK_COUNT, MAX_TASK_COUNT)
        prefs(context).edit()
            .putInt(KEY_DEFAULT_TASK_COUNT, clampedCount)
            .putBoolean(KEY_DEFAULT_SHOW_PROGRESS, showProgressBar)
            .apply()
    }

    fun setWidgetConfig(
        context: Context,
        appWidgetId: Int,
        taskCount: Int,
        showProgressBar: Boolean
    ) {
        val clampedCount = taskCount.coerceIn(MIN_TASK_COUNT, MAX_TASK_COUNT)
        val editor = prefs(context).edit()
            .putInt(KEY_DEFAULT_TASK_COUNT, clampedCount)
            .putBoolean(KEY_DEFAULT_SHOW_PROGRESS, showProgressBar)
        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            editor
                .putInt("$KEY_WIDGET_TASK_COUNT_PREFIX$appWidgetId", clampedCount)
                .putBoolean("$KEY_WIDGET_SHOW_PROGRESS_PREFIX$appWidgetId", showProgressBar)
        }
        editor.apply()
    }

    fun clearWidgetConfig(context: Context, appWidgetId: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        prefs(context).edit()
            .remove("$KEY_WIDGET_TASK_COUNT_PREFIX$appWidgetId")
            .remove("$KEY_WIDGET_SHOW_PROGRESS_PREFIX$appWidgetId")
            .apply()
    }

    fun classifySize(options: Bundle?): TasksWidgetSizeClass {
        if (options == null) return TasksWidgetSizeClass.MEDIUM
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        if (minWidth <= 0 && minHeight <= 0) {
            return TasksWidgetSizeClass.MEDIUM
        }
        return when {
            (minWidth in 1 until 190) || (minHeight in 1 until 140) -> TasksWidgetSizeClass.SMALL
            minHeight >= 240 && (minWidth == 0 || minWidth >= 210) -> TasksWidgetSizeClass.LARGE
            else -> TasksWidgetSizeClass.MEDIUM
        }
    }

    fun effectiveRowCount(
        sizeClass: TasksWidgetSizeClass,
        configuredCount: Int
    ): Int {
        val clamped = configuredCount.coerceIn(MIN_TASK_COUNT, MAX_TASK_COUNT)
        return when (sizeClass) {
            TasksWidgetSizeClass.SMALL -> clamped.coerceAtMost(3)
            TasksWidgetSizeClass.MEDIUM -> clamped.coerceAtMost(4)
            TasksWidgetSizeClass.LARGE -> clamped
        }
    }
}
