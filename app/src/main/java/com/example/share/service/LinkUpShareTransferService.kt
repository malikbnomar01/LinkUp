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
import com.example.share.model.TransferProgressSnapshot
import com.example.share.model.TransferState

/**
 * Lightweight process-level bridge allowing LinkUpShareTransferService notification action
 * buttons (Pause / Resume / Cancel) to control the active NearbyTransferEngine safely.
 */
object TransferServiceBridge {
    @Volatile var onPauseRequested: (() -> Unit)? = null
    @Volatile var onResumeRequested: (() -> Unit)? = null
    @Volatile var onCancelRequested: (() -> Unit)? = null
    @Volatile var activeSnapshot: TransferProgressSnapshot? = null
}

/**
 * Android 13+ compatible Foreground Service keeping large offline file transfers alive
 * when LinkUp is minimized or the screen turns off.
 */
class LinkUpShareTransferService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> {
                TransferServiceBridge.onPauseRequested?.invoke()
                TransferServiceBridge.activeSnapshot?.let { updateNotification(it) }
                return START_NOT_STICKY
            }
            ACTION_RESUME -> {
                TransferServiceBridge.onResumeRequested?.invoke()
                TransferServiceBridge.activeSnapshot?.let { updateNotification(it) }
                return START_NOT_STICKY
            }
            ACTION_CANCEL -> {
                TransferServiceBridge.onCancelRequested?.invoke()
                stopSelfClean()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                stopSelfClean()
                return START_NOT_STICKY
            }
            else -> {
                acquireLocks()
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "LinkUp Share Transfer"
                val text = intent?.getStringExtra(EXTRA_TEXT) ?: "Preparing offline transfer…"
                val pct = intent?.getIntExtra(EXTRA_PERCENT, 0) ?: 0
                val isPaused = intent?.getBooleanExtra(EXTRA_IS_PAUSED, false) ?: false
                val notification = buildNotification(title, text, pct, isPaused, indeterminate = pct <= 0 && !isPaused)
                startForegroundCompat(notification)
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releaseLocks()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                }
                startForeground(NOTIFICATION_ID, notification, serviceType)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            // Fallback for OEMs/emulators restricting connectedDevice type without active bond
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

    private fun updateNotification(snapshot: TransferProgressSnapshot) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val pct = (snapshot.progressPercentage * 100f).toInt().coerceIn(0, 100)
        val isPaused = snapshot.state == TransferState.PAUSED || snapshot.state == TransferState.INTERRUPTED
        val title = when (snapshot.state) {
            TransferState.PAUSED -> "Transfer paused • $pct%"
            TransferState.INTERRUPTED -> "Transfer interrupted • $pct%"
            TransferState.RECONNECTING -> "Reconnecting transfer…"
            else -> "LinkUp Share • $pct%"
        }
        val text = buildString {
            if (snapshot.currentFileName.isNotBlank()) append(snapshot.currentFileName)
            if (snapshot.totalBytes > 0L) {
                if (isNotEmpty()) append(" • ")
                append("${snapshot.formattedTransferred} / ${snapshot.formattedTotal}")
                if (!isPaused && snapshot.bytesRemaining > 0L) {
                    append(" (${snapshot.formattedRemainingBytes} left)")
                }
            }
            if (snapshot.transferSpeedBytesPerSec > 0L && !isPaused) {
                if (isNotEmpty()) append(" • ")
                append(snapshot.formattedSpeed)
            }
            if (snapshot.estimatedRemainingTimeSeconds != null && !isPaused) {
                if (isNotEmpty()) append(" • ")
                append(snapshot.formattedRemainingTime)
            }
        }.ifBlank { snapshot.statusMessage.ifBlank { "Transferring offline" } }

        manager.notify(
            NOTIFICATION_ID,
            buildNotification(title, text, pct, isPaused, indeterminate = snapshot.totalBytes <= 0L)
        )
    }

    private fun buildNotification(
        title: String,
        text: String,
        progressPct: Int,
        isPaused: Boolean,
        indeterminate: Boolean
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleActionIntent = Intent(this, LinkUpShareTransferService::class.java).apply {
            action = if (isPaused) ACTION_RESUME else ACTION_PAUSE
        }
        val togglePending = PendingIntent.getService(
            this, 1, toggleActionIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = Intent(this, LinkUpShareTransferService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPending = PendingIntent.getService(
            this, 2, cancelIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .setProgress(100, progressPct.coerceIn(0, 100), indeterminate)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, if (isPaused) "Resume" else "Pause", togglePending)
            .addAction(0, "Cancel", cancelPending)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "LinkUp Share Transfers",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows progress and controls for offline LinkUp Share file transfers."
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun acquireLocks() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LinkUp::ShareTransferWakeLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            // Safely renew wake lock window on every start/update so multi-hour transfers stay awake
            wakeLock?.acquire(2 * 60 * 60 * 1000L)
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "LinkUp::ShareTransferWifiLock")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (_: Exception) {
            // Non-fatal if locked down by ROM
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
    }

    private fun stopSelfClean() {
        releaseLocks()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    companion object {
        const val CHANNEL_ID = "linkup_share_transfers"
        const val NOTIFICATION_ID = 44012
        const val ACTION_START = "com.example.share.action.START"
        const val ACTION_PAUSE = "com.example.share.action.PAUSE"
        const val ACTION_RESUME = "com.example.share.action.RESUME"
        const val ACTION_CANCEL = "com.example.share.action.CANCEL"
        const val ACTION_STOP = "com.example.share.action.STOP"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_TEXT = "extra_text"
        const val EXTRA_PERCENT = "extra_percent"
        const val EXTRA_IS_PAUSED = "extra_is_paused"

        fun startOrUpdate(context: Context, snapshot: TransferProgressSnapshot) {
            TransferServiceBridge.activeSnapshot = snapshot
            val pct = (snapshot.progressPercentage * 100f).toInt().coerceIn(0, 100)
            val isPaused = snapshot.state == TransferState.PAUSED || snapshot.state == TransferState.INTERRUPTED
            val notifText = buildString {
                val label = snapshot.currentFileName.ifBlank { snapshot.statusMessage }
                if (label.isNotBlank()) append(label)
                if (snapshot.totalBytes > 0L) {
                    if (isNotEmpty()) append(" • ")
                    append("${snapshot.formattedTransferred} / ${snapshot.formattedTotal}")
                    if (!isPaused && snapshot.bytesRemaining > 0L) {
                        append(" (${snapshot.formattedRemainingBytes} left)")
                    }
                }
                if (snapshot.transferSpeedBytesPerSec > 0L && !isPaused) {
                    if (isNotEmpty()) append(" • ")
                    append(snapshot.formattedSpeed)
                }
                if (snapshot.estimatedRemainingTimeSeconds != null && !isPaused) {
                    if (isNotEmpty()) append(" • ")
                    append(snapshot.formattedRemainingTime)
                }
            }
            val intent = Intent(context.applicationContext, LinkUpShareTransferService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TITLE, if (isPaused) "Transfer paused • $pct%" else "LinkUp Share • $pct%")
                putExtra(EXTRA_TEXT, notifText)
                putExtra(EXTRA_PERCENT, pct)
                putExtra(EXTRA_IS_PAUSED, isPaused)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.applicationContext.startForegroundService(intent)
                } else {
                    context.applicationContext.startService(intent)
                }
            } catch (_: Exception) {
                // Safe fallback under background start restrictions / Robolectric
            }
        }

        fun stop(context: Context) {
            TransferServiceBridge.activeSnapshot = null
            runCatching {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, LinkUpShareTransferService::class.java)
                )
            }
        }
    }
}
