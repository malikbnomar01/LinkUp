package com.example.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.example.data.local.VaultManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BlockNoteWidgetProvider : AppWidgetProvider() {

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
                BlockNoteWidgetUpdater.updateAllWidgetsSync(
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
                BlockNoteWidgetUpdater.updateAllWidgetsSync(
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
            runCatching { BlockNoteWidgetPrefs.clearWidgetConfig(appContext, widgetId) }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        runCatching { super.onReceive(context, intent) }
        val appContext = context.applicationContext ?: context
        when (intent.action) {
            BlockNoteWidgetUpdater.ACTION_BLOCK_NOTE_WIDGET_ITEM_CLICK -> {
                val noteId = runCatching { intent.getLongExtra(BlockNoteWidgetUpdater.EXTRA_BLOCK_NOTE_ID, -1L) }.getOrDefault(-1L)
                if (!VaultManager(appContext).isPremiumActive()) {
                    runCatching {
                        appContext.startActivity(TasksWidgetUpdater.createOpenSubscriptionIntent(appContext))
                    }
                    refreshAsync(appContext)
                    return
                }
                if (noteId > 0L) {
                    runCatching {
                        appContext.startActivity(
                            BlockNoteWidgetUpdater.createOpenBlockNoteIntent(appContext, noteId = noteId)
                        )
                    }
                }
            }
            BlockNoteWidgetUpdater.ACTION_BLOCK_NOTE_WIDGET_REFRESH,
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
                BlockNoteWidgetUpdater.updateAllWidgetsSync(appContext)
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
