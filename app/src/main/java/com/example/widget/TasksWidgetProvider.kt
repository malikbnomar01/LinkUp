package com.example.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.example.data.local.TaskRepository
import com.example.data.local.VaultManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate

class TasksWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        refreshAsync(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        val appContext = context.applicationContext ?: context
        val pendingResult = runCatching { goAsync() }.getOrNull()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                TasksWidgetUpdater.updateAllWidgetsSync(
                    context = appContext,
                    appWidgetManager = appWidgetManager,
                    appWidgetIds = appWidgetIds
                )
            } catch (_: Throwable) {
                // Prevent widget process crash on DB/RemoteViews errors
            } finally {
                runCatching { pendingResult?.finish() }
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val appContext = context.applicationContext ?: context
        val pendingResult = runCatching { goAsync() }.getOrNull()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                TasksWidgetUpdater.updateAllWidgetsSync(
                    context = appContext,
                    appWidgetManager = appWidgetManager,
                    appWidgetIds = intArrayOf(appWidgetId)
                )
            } catch (_: Throwable) {
                // Prevent widget process crash on DB/RemoteViews errors
            } finally {
                runCatching { pendingResult?.finish() }
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val appContext = context.applicationContext ?: context
        appWidgetIds.forEach { widgetId ->
            runCatching { TasksWidgetPrefs.clearWidgetConfig(appContext, widgetId) }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        runCatching { super.onReceive(context, intent) }
        val appContext = context.applicationContext ?: context
        val widgetId = runCatching {
            intent.getIntExtra(
                TasksWidgetUpdater.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID
            )
        }.getOrDefault(AppWidgetManager.INVALID_APPWIDGET_ID)
        when (intent.action) {
            TasksWidgetUpdater.ACTION_TOGGLE_TASK_FROM_WIDGET -> {
                val taskId = runCatching { intent.getLongExtra(TasksWidgetUpdater.EXTRA_TASK_ID, -1L) }.getOrDefault(-1L)
                if (taskId > 0L) {
                    val pendingResult = runCatching { goAsync() }.getOrNull()
                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                        try {
                            if (VaultManager(appContext).isPremiumActive()) {
                                TaskRepository.getInstance(appContext).toggleTaskCompletion(taskId)
                            } else {
                                TasksWidgetUpdater.updateAllWidgetsSync(appContext)
                            }
                        } catch (_: Throwable) {
                            // Prevent widget process crash
                        } finally {
                            runCatching { pendingResult?.finish() }
                        }
                    }
                }
            }
            TasksWidgetUpdater.ACTION_WIDGET_ITEM_CLICK -> {
                val taskId = runCatching { intent.getLongExtra(TasksWidgetUpdater.EXTRA_TASK_ID, -1L) }.getOrDefault(-1L)
                val itemAction = runCatching { intent.getStringExtra(TasksWidgetUpdater.EXTRA_ITEM_ACTION) }.getOrNull()
                if (!VaultManager(appContext).isPremiumActive()) {
                    runCatching {
                        appContext.startActivity(TasksWidgetUpdater.createOpenSubscriptionIntent(appContext))
                    }
                    refreshAsync(appContext)
                    return
                }
                if (itemAction == TasksWidgetUpdater.ITEM_ACTION_TOGGLE && taskId > 0L) {
                    val pendingResult = runCatching { goAsync() }.getOrNull()
                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                        try {
                            TaskRepository.getInstance(appContext).toggleTaskCompletion(taskId)
                        } catch (_: Throwable) {
                            // Prevent widget process crash
                        } finally {
                            runCatching { pendingResult?.finish() }
                        }
                    }
                } else if (taskId > 0L) {
                    runCatching {
                        appContext.startActivity(TasksWidgetUpdater.createOpenTasksIntent(appContext, taskId))
                    }
                }
            }
            TasksWidgetUpdater.ACTION_WIDGET_PREV_DATE -> {
                runCatching { TasksWidgetPrefs.shiftSelectedDate(appContext, widgetId, -1L) }
                refreshAsync(appContext)
            }
            TasksWidgetUpdater.ACTION_WIDGET_NEXT_DATE -> {
                runCatching { TasksWidgetPrefs.shiftSelectedDate(appContext, widgetId, 1L) }
                refreshAsync(appContext)
            }
            TasksWidgetUpdater.ACTION_WIDGET_TODAY_DATE -> {
                runCatching { TasksWidgetPrefs.setSelectedDate(appContext, widgetId, LocalDate.now()) }
                refreshAsync(appContext)
            }
            TasksWidgetUpdater.ACTION_WIDGET_REFRESH -> {
                refreshAsync(appContext)
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            ACTION_QUICKBOOT_POWERON,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED -> {
                refreshAsync(appContext)
            }
        }
    }

    private fun refreshAsync(context: Context) {
        val appContext = context.applicationContext ?: context
        val pendingResult = runCatching { goAsync() }.getOrNull()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                TasksWidgetUpdater.updateAllWidgetsSync(appContext)
            } catch (_: Throwable) {
                // Prevent widget process crash
            } finally {
                runCatching { pendingResult?.finish() }
            }
        }
    }

    companion object {
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    }
}
