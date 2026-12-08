package com.example.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.music.MusicPlaybackHolder
import com.example.data.music.MusicUiState
import com.example.widget.MusicWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MusicPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel(this)
        val controller = MusicPlaybackHolder.getController(applicationContext)
        val action = intent?.action

        if (action == ACTION_STOP) {
            if (controller.state.value.isPlaying) {
                controller.pause()
            }
            MusicWidgetUpdater.updateAllWidgets(applicationContext, controller.state.value)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val initialNotification = buildNotification(controller.state.value)
        val startedForeground = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    initialNotification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, initialNotification)
            }
            true
        } catch (_: Throwable) {
            false
        }
        if (!startedForeground) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        serviceScope.launch {
            if (action == ACTION_PLAY_PAUSE || action == ACTION_NEXT || action == ACTION_PREVIOUS) {
                if (controller.state.value.allTracks.isEmpty()) {
                    controller.ensureLibraryLoadedFromStorage()
                }
                when (action) {
                    ACTION_PLAY_PAUSE -> controller.togglePlayPause()
                    ACTION_NEXT -> controller.skipNext()
                    ACTION_PREVIOUS -> controller.skipPrevious()
                }
            }

            val updatedState = controller.state.value
            MusicWidgetUpdater.updateAllWidgets(applicationContext, updatedState)

            if (!updatedState.isPlaying || updatedState.currentTrack == null) {
                ServiceCompat.stopForeground(this@MusicPlaybackService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else {
                runCatching {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(NOTIFICATION_ID, buildNotification(updatedState))
                }
            }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(state: MusicUiState): Notification {
        val track = state.currentTrack
        val title = track?.title ?: getString(R.string.music_widget_name)
        val artist = track?.artist ?: getString(R.string.music_widget_default_artist)
        val largeIcon = MusicWidgetUpdater.decodeRoundedArtworkBitmap(track?.artworkCachePath, targetPx = 128)

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MusicWidgetUpdater.EXTRA_OPEN_MUSIC_PLAYER, true)
            putExtra(MusicWidgetUpdater.EXTRA_OPEN_FULL_PLAYER, track != null)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val contentPi = PendingIntent.getActivity(this, 3100, openAppIntent, piFlags)

        val prevPi = serviceActionPendingIntent(ACTION_PREVIOUS, 3101)
        val playPausePi = serviceActionPendingIntent(ACTION_PLAY_PAUSE, 3102)
        val nextPi = serviceActionPendingIntent(ACTION_NEXT, 3103)
        val stopPi = serviceActionPendingIntent(ACTION_STOP, 3104)

        val lockVisibility = if (state.settings.musicOnLockscreen) {
            NotificationCompat.VISIBILITY_PUBLIC
        } else {
            NotificationCompat.VISIBILITY_SECRET
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_widget_music_note)
            .setContentTitle(title)
            .setContentText(artist)
            .setContentIntent(contentPi)
            .setOngoing(state.isPlaying)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(lockVisibility)
            .addAction(R.drawable.ic_widget_skip_previous, "Previous", prevPi)
            .addAction(
                if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
                if (state.isPlaying) "Pause" else "Play",
                playPausePi
            )
            .addAction(R.drawable.ic_widget_skip_next, "Next", nextPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPi)

        if (largeIcon != null) {
            builder.setLargeIcon(largeIcon)
        }
        return builder.build()
    }

    private fun serviceActionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, MusicPlaybackService::class.java).apply {
            this.action = action
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && action != ACTION_STOP) {
            PendingIntent.getForegroundService(this, requestCode, intent, piFlags)
        } else {
            PendingIntent.getService(this, requestCode, intent, piFlags)
        }
    }

    companion object {
        const val CHANNEL_ID = "linkup_music_playback"
        const val NOTIFICATION_ID = 4201

        const val ACTION_PLAY_PAUSE = "com.example.music.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.music.ACTION_NEXT"
        const val ACTION_PREVIOUS = "com.example.music.ACTION_PREVIOUS"
        const val ACTION_SYNC = "com.example.music.ACTION_SYNC"
        const val ACTION_STOP = "com.example.music.ACTION_STOP"

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.music_notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.music_notif_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }

        fun startOrUpdate(context: Context) {
            try {
                val intent = Intent(context, MusicPlaybackService::class.java).apply {
                    action = ACTION_SYNC
                }
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Throwable) {
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, MusicPlaybackService::class.java))
            } catch (_: Throwable) {
            }
        }
    }
}
