package com.example.video

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.video.VideoPlaybackState
import com.example.data.video.formatVideoDuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class VideoPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var platformSession: MediaSession? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel(this)
        runCatching {
            platformSession = MediaSession(this, "LinkUpVideoSession").apply {
                setCallback(object : MediaSession.Callback() {
                    override fun onPlay() {
                        VideoPlaybackHolder.getController(applicationContext).play()
                    }

                    override fun onPause() {
                        VideoPlaybackHolder.getController(applicationContext).pause()
                    }

                    override fun onSkipToNext() {
                        VideoPlaybackHolder.getController(applicationContext).skipToNextInQueue()
                    }

                    override fun onSkipToPrevious() {
                        VideoPlaybackHolder.getController(applicationContext).skipToPreviousInQueue()
                    }

                    override fun onStop() {
                        VideoPlaybackHolder.getController(applicationContext).stopBackgroundPlayback()
                    }

                    override fun onSeekTo(pos: Long) {
                        VideoPlaybackHolder.getController(applicationContext).seekTo(pos)
                    }
                })
                isActive = true
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel(this)
        val controller = VideoPlaybackHolder.getController(applicationContext)
        val action = intent?.action

        if (action == ACTION_STOP) {
            controller.stopBackgroundPlayback()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val initialState = controller.playbackState.value
        val initialNotification = buildNotification(initialState)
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
            when (action) {
                ACTION_PREVIOUS -> controller.skipToPreviousInQueue()
                ACTION_PLAY_PAUSE -> controller.togglePlayPause()
                ACTION_NEXT -> controller.skipToNextInQueue()
                ACTION_SEEK_BACK -> controller.seekBy(-10_000L)
                ACTION_SEEK_FORWARD -> controller.seekBy(10_000L)
            }

            val updated = controller.playbackState.value
            updatePlatformSession(updated)

            if ((!updated.isBackgroundAudioActive && !updated.isBackgroundPlaybackArmed) || updated.currentVideo == null) {
                ServiceCompat.stopForeground(this@VideoPlaybackService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else {
                runCatching {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(NOTIFICATION_ID, buildNotification(updated))
                }
            }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching {
            platformSession?.isActive = false
            platformSession?.release()
        }
        platformSession = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun updatePlatformSession(state: VideoPlaybackState) {
        val session = platformSession ?: return
        val video = state.currentVideo ?: return
        runCatching {
            session.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, video.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, video.folderName.ifBlank { "LinkUp Video" })
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, state.durationMs)
                    .build()
            )
            val pbState = if (state.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(
                        PlaybackState.ACTION_PLAY or
                            PlaybackState.ACTION_PAUSE or
                            PlaybackState.ACTION_PLAY_PAUSE or
                            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                            PlaybackState.ACTION_SKIP_TO_NEXT or
                            PlaybackState.ACTION_STOP or
                            PlaybackState.ACTION_SEEK_TO
                    )
                    .setState(pbState, state.positionMs, state.playbackSpeed)
                    .build()
            )
        }
    }

    private fun buildNotification(state: VideoPlaybackState): Notification {
        val video = state.currentVideo
        val title = video?.title ?: getString(R.string.videos_title)
        val statusPrefix = if (state.isPlaying) "Playing in background" else "Paused"
        val timeInfo = if (state.durationMs > 0L) {
            "${formatVideoDuration(state.positionMs)} / ${formatVideoDuration(state.durationMs)}"
        } else {
            formatVideoDuration(state.positionMs)
        }
        val contentText = "$statusPrefix • $timeInfo"

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            this.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_VIDEO_PLAYER, true)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val contentPi = PendingIntent.getActivity(this, 3200, openAppIntent, piFlags)

        val prevPi = serviceActionPendingIntent(ACTION_PREVIOUS, 3205)
        val playPausePi = serviceActionPendingIntent(ACTION_PLAY_PAUSE, 3202)
        val nextPi = serviceActionPendingIntent(ACTION_NEXT, 3206)
        val stopPi = serviceActionPendingIntent(ACTION_STOP, 3204)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_widget_music_note)
            .setContentTitle(title)
            .setContentText(contentText)
            .setContentIntent(contentPi)
            .setOngoing(state.isPlaying)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, "Previous", prevPi)
            .addAction(
                if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
                if (state.isPlaying) "Pause" else "Play",
                playPausePi
            )
            .addAction(android.R.drawable.ic_media_next, "Next", nextPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPi)
            .build()
    }

    private fun serviceActionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, VideoPlaybackService::class.java).apply {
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
        const val CHANNEL_ID = "linkup_video_playback"
        const val NOTIFICATION_ID = 4202
        const val EXTRA_OPEN_VIDEO_PLAYER = "com.example.video.EXTRA_OPEN_VIDEO_PLAYER"

        const val ACTION_PREVIOUS = "com.example.video.ACTION_PREVIOUS"
        const val ACTION_PLAY_PAUSE = "com.example.video.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.video.ACTION_NEXT"
        const val ACTION_SEEK_BACK = "com.example.video.ACTION_SEEK_BACK"
        const val ACTION_SEEK_FORWARD = "com.example.video.ACTION_SEEK_FORWARD"
        const val ACTION_SYNC = "com.example.video.ACTION_SYNC"
        const val ACTION_STOP = "com.example.video.ACTION_STOP"

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.video_notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.video_notif_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }

        fun startOrUpdate(context: Context) {
            try {
                val intent = Intent(context, VideoPlaybackService::class.java).apply {
                    action = ACTION_SYNC
                }
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Throwable) {
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, VideoPlaybackService::class.java))
            } catch (_: Throwable) {
            }
        }
    }
}
