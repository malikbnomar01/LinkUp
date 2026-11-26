package com.example.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object LinkUpWidgetScreenMonitor {

    private const val WORK_NAME = "linkup_home_widget_periodic_sync"
    private const val REQ_ALARM_MIDNIGHT = 3201
    private const val REQ_ALARM_WISDOM = 3202

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var appContextRef: Context? = null
    @Volatile
    private var isReceiverRegistered = false
    @Volatile
    private var isTicking = false

    private val systemScreenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val appCtx = context.applicationContext
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    stopTicker()
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    if (LinkUpHomeWidgetUpdater.getActiveWidgetIds(appCtx).isNotEmpty()) {
                        LinkUpHomeWidgetUpdater.updateWidgets(appCtx, forceFullUpdate = true)
                        scheduleBoundaryAlarms(appCtx)
                        startTickerIfInteractive(appCtx)
                    } else {
                        stopAll(appCtx)
                    }
                }
                Intent.ACTION_TIME_TICK -> {
                    if (LinkUpHomeWidgetUpdater.getActiveWidgetIds(appCtx).isNotEmpty()) {
                        LinkUpHomeWidgetUpdater.updateWidgets(appCtx, forceFullUpdate = false)
                        if (isDeviceInteractive(appCtx) && !isTicking) {
                            startTickerIfInteractive(appCtx)
                        }
                    } else {
                        stopAll(appCtx)
                    }
                }
            }
        }
    }

    private val secondTickRunnable = object : Runnable {
        override fun run() {
            val ctx = appContextRef ?: run {
                isTicking = false
                return
            }
            if (!isTicking) return
            if (LinkUpHomeWidgetUpdater.getActiveWidgetIds(ctx).isEmpty() || !isDeviceInteractive(ctx)) {
                isTicking = false
                return
            }

            val now = System.currentTimeMillis()
            LinkUpHomeWidgetUpdater.updateWidgets(ctx, nowMillis = now, forceFullUpdate = false)

            val delayMs = (1000L - (now % 1000L)).coerceIn(50L, 1000L)
            mainHandler.postDelayed(this, delayMs)
        }
    }

    fun isDeviceInteractive(context: Context): Boolean {
        return try {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isInteractive ?: true
        } catch (_: Throwable) {
            true
        }
    }

    @Synchronized
    fun ensureMonitoring(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        if (LinkUpHomeWidgetUpdater.getActiveWidgetIds(appCtx).isEmpty()) {
            stopAll(appCtx)
            return
        }
        registerScreenReceiverIfNeeded(appCtx)
        enqueuePeriodicWork(appCtx)
        scheduleBoundaryAlarms(appCtx)
        startTickerIfInteractive(appCtx)
    }

    @Synchronized
    fun startTickerIfInteractive(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        if (!isDeviceInteractive(appCtx) || LinkUpHomeWidgetUpdater.getActiveWidgetIds(appCtx).isEmpty()) {
            stopTicker()
            return
        }
        mainHandler.removeCallbacks(secondTickRunnable)
        isTicking = true
        val now = System.currentTimeMillis()
        val delayMs = (1000L - (now % 1000L)).coerceIn(50L, 1000L)
        mainHandler.postDelayed(secondTickRunnable, delayMs)
    }

    @Synchronized
    fun stopTicker() {
        isTicking = false
        mainHandler.removeCallbacks(secondTickRunnable)
    }

    @Synchronized
    fun stopAll(context: Context) {
        val appCtx = context.applicationContext
        stopTicker()
        unregisterScreenReceiverIfNeeded(appCtx)
        cancelPeriodicWork(appCtx)
        cancelBoundaryAlarms(appCtx)
    }

    private fun registerScreenReceiverIfNeeded(context: Context) {
        if (isReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_TICK)
        }
        try {
            ContextCompat.registerReceiver(
                context,
                systemScreenReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            isReceiverRegistered = true
        } catch (_: Throwable) {
        }
    }

    private fun unregisterScreenReceiverIfNeeded(context: Context) {
        if (!isReceiverRegistered) return
        try {
            context.unregisterReceiver(systemScreenReceiver)
        } catch (_: Throwable) {
        } finally {
            isReceiverRegistered = false
        }
    }

    fun scheduleBoundaryAlarms(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        val appCtx = context.applicationContext
        if (LinkUpHomeWidgetUpdater.getActiveWidgetIds(appCtx).isEmpty()) return
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        val nextMidnightMs = LinkUpHomeWidgetLogic.computeNextMidnightMillis(nowMillis)
        val nextWisdomMs = LinkUpHomeWidgetLogic.computeNextWisdomBoundaryMillis(nowMillis, java.util.TimeZone.getDefault())

        try {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC,
                nextMidnightMs,
                buildAlarmPendingIntent(appCtx, LinkUpHomeWidgetUpdater.ACTION_MIDNIGHT_REFRESH, REQ_ALARM_MIDNIGHT)
            )
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC,
                nextWisdomMs,
                buildAlarmPendingIntent(appCtx, LinkUpHomeWidgetUpdater.ACTION_WISDOM_REFRESH, REQ_ALARM_WISDOM)
            )
        } catch (_: Throwable) {
        }
    }

    private fun cancelBoundaryAlarms(context: Context) {
        val appCtx = context.applicationContext
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        try {
            alarmManager.cancel(
                buildAlarmPendingIntent(appCtx, LinkUpHomeWidgetUpdater.ACTION_MIDNIGHT_REFRESH, REQ_ALARM_MIDNIGHT)
            )
            alarmManager.cancel(
                buildAlarmPendingIntent(appCtx, LinkUpHomeWidgetUpdater.ACTION_WISDOM_REFRESH, REQ_ALARM_WISDOM)
            )
        } catch (_: Throwable) {
        }
    }

    private fun buildAlarmPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, LinkUpHomeWidgetProvider::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun enqueuePeriodicWork(context: Context) {
        try {
            val request = PeriodicWorkRequestBuilder<LinkUpHomeWidgetWorker>(15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        } catch (_: Throwable) {
        }
    }

    private fun cancelPeriodicWork(context: Context) {
        try {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        } catch (_: Throwable) {
        }
    }
}
