package com.example.share.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity

object RemoteShareServiceBridge {
    @Volatile var onPauseRequested: (() -> Unit)? = null
    @Volatile var onResumeRequested: (() -> Unit)? = null
    @Volatile var onCancelRequested: (() -> Unit)? = null
}

/**
 * Android 13+ compatible foreground service (foregroundServiceType="dataSync")
 * keeping Remote Share internet uploads and downloads running reliably while LinkUp
 * is temporarily in the background or screen is locked, with Pause/Resume/Cancel controls.
 */
class RemoteShareTransferService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> {
                RemoteShareServiceBridge.onPauseRequested?.invoke()
                return START_NOT_STICKY
            }
            ACTION_RESUME -> {
                RemoteShareServiceBridge.onResumeRequested?.invoke()
                return START_NOT_STICKY
            }
            ACTION_CANCEL -> {
                RemoteShareServiceBridge.onCancelRequested?.invoke()
                stopSelfClean()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                stopSelfClean()
                return START_NOT_STICKY
            }
            else -> {
                acquireWakeLock()
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Remote Share transfer"
                val text = intent?.getStringExtra(EXTRA_TEXT) ?: "Transferring files securely…"
                val percent = intent?.getIntExtra(EXTRA_PERCENT, 0) ?: 0
                val isUpload = intent?.getBooleanExtra(EXTRA_IS_UPLOAD, true) ?: true
                val isPaused = intent?.getBooleanExtra(EXTRA_IS_PAUSED, false) ?: false
                val notification = buildProgressNotification(title, text, percent, isUpload, isPaused)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                    } else {
                        startForeground(NOTIFICATION_ID, notification)
                    }
                } catch (_: Exception) {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    private fun buildProgressNotification(
        title: String,
        text: String,
        percent: Int,
        isUpload: Boolean,
        isPaused: Boolean
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 10, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleIntent = Intent(this, RemoteShareTransferService::class.java).apply {
            action = if (isPaused) ACTION_RESUME else ACTION_PAUSE
        }
        val togglePending = PendingIntent.getService(
            this, 13, toggleIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = Intent(this, RemoteShareTransferService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPending = PendingIntent.getService(
            this, 11, cancelIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(
                if (isUpload) android.R.drawable.stat_sys_upload
                else android.R.drawable.stat_sys_download
            )
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .setProgress(100, percent.coerceIn(0, 100), percent <= 0 && !isPaused)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, if (isPaused) "Resume" else "Pause", togglePending)
            .addAction(0, "Cancel", cancelPending)
            .build()
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LinkUp::RemoteShareWakeLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            wakeLock?.acquire(2 * 60 * 60 * 1000L)
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "LinkUp::RemoteShareWifiLock")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
    }

    private fun stopSelfClean() {
        releaseWakeLock()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    companion object {
        const val CHANNEL_ID = "linkup_remote_share"
        const val NOTIFICATION_ID = 44028
        const val COMPLETION_NOTIFICATION_ID = 44029
        const val ACTION_UPDATE = "com.example.share.remote.UPDATE"
        const val ACTION_PAUSE = "com.example.share.remote.PAUSE"
        const val ACTION_RESUME = "com.example.share.remote.RESUME"
        const val ACTION_CANCEL = "com.example.share.remote.CANCEL"
        const val ACTION_STOP = "com.example.share.remote.STOP"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_TEXT = "extra_text"
        const val EXTRA_PERCENT = "extra_percent"
        const val EXTRA_IS_UPLOAD = "extra_is_upload"
        const val EXTRA_IS_PAUSED = "extra_is_paused"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Remote Share Transfers",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Shows progress and completion alerts for internet Remote Share transfers."
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }

        fun startOrUpdate(
            context: Context,
            title: String,
            text: String,
            percent: Int,
            isUpload: Boolean,
            isPaused: Boolean = false
        ) {
            val intent = Intent(context.applicationContext, RemoteShareTransferService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_TEXT, text)
                putExtra(EXTRA_PERCENT, percent.coerceIn(0, 100))
                putExtra(EXTRA_IS_UPLOAD, isUpload)
                putExtra(EXTRA_IS_PAUSED, isPaused)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.applicationContext.startForegroundService(intent)
                } else {
                    context.applicationContext.startService(intent)
                }
            } catch (_: Exception) {
                // Safe fallback when started from background or Robolectric
            }
        }

        fun postCompletionNotification(
            context: Context,
            title: String,
            text: String
        ) {
            runCatching {
                ensureChannel(context)
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val openPending = PendingIntent.getActivity(
                    context, 12, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setAutoCancel(true)
                    .setContentIntent(openPending)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .build()
                nm.notify(COMPLETION_NOTIFICATION_ID, notification)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, RemoteShareTransferService::class.java)
                )
            }
        }
    }
}
