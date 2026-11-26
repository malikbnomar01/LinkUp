package com.example.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle

class LinkUpHomeWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        LinkUpHomeWidgetUpdater.updateWidgets(context, forceFullUpdate = true)
        LinkUpWidgetScreenMonitor.ensureMonitoring(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        LinkUpHomeWidgetUpdater.updateWidgets(
            context = context,
            appWidgetManager = appWidgetManager,
            appWidgetIds = appWidgetIds,
            forceFullUpdate = true
        )
        LinkUpWidgetScreenMonitor.ensureMonitoring(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        LinkUpHomeWidgetUpdater.updateWidgets(
            context = context,
            appWidgetManager = appWidgetManager,
            appWidgetIds = intArrayOf(appWidgetId),
            forceFullUpdate = true
        )
        LinkUpWidgetScreenMonitor.ensureMonitoring(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        if (LinkUpHomeWidgetUpdater.getActiveWidgetIds(context).isEmpty()) {
            LinkUpWidgetScreenMonitor.stopAll(context)
            LinkUpHomeWidgetStateStore(context).clear()
        }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        LinkUpWidgetScreenMonitor.stopAll(context)
        LinkUpHomeWidgetStateStore(context).clear()
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            ACTION_QUICKBOOT_POWERON,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            LinkUpHomeWidgetUpdater.ACTION_MIDNIGHT_REFRESH -> {
                if (LinkUpHomeWidgetUpdater.getActiveWidgetIds(context).isNotEmpty()) {
                    LinkUpHomeWidgetUpdater.updateWidgets(context, forceFullUpdate = true)
                    LinkUpWidgetScreenMonitor.ensureMonitoring(context)
                }
            }
            LinkUpHomeWidgetUpdater.ACTION_WISDOM_REFRESH -> {
                if (LinkUpHomeWidgetUpdater.getActiveWidgetIds(context).isNotEmpty()) {
                    LinkUpHomeWidgetUpdater.updateWidgets(context, forceFullUpdate = false)
                    LinkUpWidgetScreenMonitor.ensureMonitoring(context)
                }
            }
        }
    }

    companion object {
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    }
}
