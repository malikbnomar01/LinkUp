package com.example.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.music.MusicPlaybackHolder
import com.example.data.music.MusicTrack
import com.example.data.music.MusicUiState
import com.example.util.LocaleHelper
import com.example.widget.LinkUpWidgetTheme
import com.example.widget.MusicWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File

class MusicPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var platformSession: MediaSession? = null
    private var stateObserverJob: Job? = null
    private var cachedArtworkKey: String? = null
    private var cachedArtworkBitmap: Bitmap? = null
    private var isStopping = false

    internal fun getMediaSessionToken(): MediaSession.Token? = platformSession?.sessionToken

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel(this)
        runCatching {
            platformSession = MediaSession(this, SESSION_TAG).apply {
                setCallback(object : MediaSession.Callback() {
                    override fun onPlay() {
                        val controller = MusicPlaybackHolder.getController(applicationContext)
                        if (controller.state.value.currentTrack == null) {
                            serviceScope.launch {
                                controller.ensureLibraryLoadedFromStorage()
                                controller.resume()
                            }
                        } else {
                            controller.resume()
                        }
                    }

                    override fun onPause() {
                        MusicPlaybackHolder.getController(applicationContext).pause()
                    }

                    override fun onSkipToNext() {
                        val controller = MusicPlaybackHolder.getController(applicationContext)
                        serviceScope.launch {
                            if (controller.state.value.allTracks.isEmpty()) {
                                controller.ensureLibraryLoadedFromStorage()
                            }
                            controller.skipNext()
                        }
                    }

                    override fun onSkipToPrevious() {
                        val controller = MusicPlaybackHolder.getController(applicationContext)
                        serviceScope.launch {
                            if (controller.state.value.allTracks.isEmpty()) {
                                controller.ensureLibraryLoadedFromStorage()
                            }
                            controller.skipPrevious()
                        }
                    }

                    override fun onStop() {
                        handleStopAndRemoveNotification()
                    }

                    override fun onSeekTo(pos: Long) {
                        MusicPlaybackHolder.getController(applicationContext).seekTo(pos)
                    }
                })
                isActive = true
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel(this)
        val controller = MusicPlaybackHolder.getController(applicationContext)
        val action = intent?.action

        if (action == ACTION_STOP) {
            handleStopAndRemoveNotification(startId)
            return START_NOT_STICKY
        }

        isStopping = false
        val initialState = controller.state.value
        updatePlatformSession(initialState)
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

        ensureStateObserver(controller)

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

            if (isStopping) return@launch
            val updatedState = controller.state.value
            MusicWidgetUpdater.updateAllWidgets(applicationContext, updatedState)

            if (!shouldKeepNotificationVisible(updatedState)) {
                removeNotificationAndStop(startId)
            } else {
                updatePlatformSession(updatedState)
                postNotification(updatedState)
            }
        }

        return START_NOT_STICKY
    }

    private fun ensureStateObserver(controller: com.example.data.music.MusicPlayerController) {
        if (stateObserverJob?.isActive == true) return
        stateObserverJob = serviceScope.launch {
            controller.state
                .distinctUntilChanged { old, new ->
                    old.currentTrack?.path == new.currentTrack?.path &&
                        old.currentTrack?.title == new.currentTrack?.title &&
                        old.currentTrack?.artist == new.currentTrack?.artist &&
                        old.currentTrack?.album == new.currentTrack?.album &&
                        old.currentTrack?.artworkCachePath == new.currentTrack?.artworkCachePath &&
                        old.isPlaying == new.isPlaying &&
                        old.isMiniPlayerVisible == new.isMiniPlayerVisible &&
                        old.durationMs == new.durationMs &&
                        old.settings.musicOnLockscreen == new.settings.musicOnLockscreen &&
                        (old.positionMs / 5_000L) == (new.positionMs / 5_000L)
                }
                .collectLatest { state ->
                    if (isStopping) return@collectLatest
                    if (!shouldKeepNotificationVisible(state)) {
                        removeNotificationAndStop()
                        return@collectLatest
                    }
                    updatePlatformSession(state)
                    postNotification(state)
                    MusicWidgetUpdater.updateAllWidgets(applicationContext, state)
                }
        }
    }

    private fun shouldKeepNotificationVisible(state: MusicUiState): Boolean {
        val hasTrack = state.currentTrack != null
        return hasTrack && (state.isPlaying || state.isMiniPlayerVisible)
    }

    private fun handleStopAndRemoveNotification(startId: Int? = null) {
        if (isStopping) return
        isStopping = true
        stateObserverJob?.cancel()
        stateObserverJob = null
        val controller = MusicPlaybackHolder.getController(applicationContext)
        controller.clearQueue(stopService = false)
        MusicWidgetUpdater.updateAllWidgets(applicationContext, controller.state.value)
        removeNotificationAndStop(startId)
    }

    private fun removeNotificationAndStop(startId: Int? = null) {
        isStopping = true
        stateObserverJob?.cancel()
        stateObserverJob = null
        runCatching {
            platformSession?.isActive = false
        }
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(NOTIFICATION_ID)
        }
        if (startId != null) stopSelf(startId) else stopSelf()
    }

    private fun postNotification(state: MusicUiState) {
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(NOTIFICATION_ID, buildNotification(state))
        }
    }

    override fun onDestroy() {
        isStopping = true
        stateObserverJob?.cancel()
        stateObserverJob = null
        runCatching {
            platformSession?.isActive = false
            platformSession?.release()
        }
        platformSession = null
        cachedArtworkKey = null
        cachedArtworkBitmap = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun resolveArtworkBitmap(track: MusicTrack?): Bitmap? {
        val cachePath = track?.artworkCachePath?.takeIf { it.isNotBlank() }
        val key = cachePath ?: DEFAULT_ARTWORK_KEY
        if (cachedArtworkKey == key && cachedArtworkBitmap != null && !cachedArtworkBitmap!!.isRecycled) {
            return cachedArtworkBitmap
        }
        val decoded = decodeNotificationArtworkBitmap(cachePath, targetPx = ARTWORK_TARGET_PX)
            ?: runCatching {
                BitmapFactory.decodeResource(resources, R.drawable.img_music_default_cover)
            }.getOrNull()
        if (decoded != null) {
            cachedArtworkKey = key
            cachedArtworkBitmap = decoded
        }
        return decoded
    }

    private fun updatePlatformSession(state: MusicUiState) {
        val session = platformSession ?: return
        val track = state.currentTrack ?: return
        val locCtx = LocaleHelper.withPersistedLocale(this)
        val title = track.title.ifBlank { locCtx.getString(R.string.music_widget_name) }
        val artist = track.artist.ifBlank { locCtx.getString(R.string.music_unknown_artist) }
        val album = track.album.takeIf { it.isNotBlank() && it != "Unknown Album" }.orEmpty()
        val duration = state.durationMs.takeIf { it > 0L } ?: track.durationMs.coerceAtLeast(0L)
        val artwork = resolveArtworkBitmap(track)

        runCatching {
            val metadataBuilder = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, artist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration)
            if (album.isNotBlank()) {
                metadataBuilder.putString(MediaMetadata.METADATA_KEY_ALBUM, album)
            }
            if (artwork != null) {
                metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
                metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, artwork)
            }
            session.setMetadata(metadataBuilder.build())

            val playbackState = if (state.isPlaying) {
                PlaybackState.STATE_PLAYING
            } else {
                PlaybackState.STATE_PAUSED
            }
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
                    .setState(
                        playbackState,
                        state.positionMs.coerceAtLeast(0L),
                        if (state.isPlaying) 1.0f else 0f
                    )
                    .build()
            )
            session.isActive = true
        }
    }

    internal fun buildNotification(state: MusicUiState): Notification {
        val locCtx = LocaleHelper.withPersistedLocale(this)
        val track = state.currentTrack
        val title = track?.title?.takeIf { it.isNotBlank() }
            ?: locCtx.getString(R.string.music_widget_name)
        val artist = track?.artist?.takeIf { it.isNotBlank() }
            ?: locCtx.getString(R.string.music_widget_default_artist)
        val largeIcon = resolveArtworkBitmap(track)
        val accentColor = runCatching { LinkUpWidgetTheme.resolve(applicationContext).accentColor }
            .getOrDefault(DEFAULT_ACCENT_COLOR)

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MusicWidgetUpdater.EXTRA_OPEN_MUSIC_PLAYER, true)
            putExtra(MusicWidgetUpdater.EXTRA_OPEN_FULL_PLAYER, track != null)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val contentPi = PendingIntent.getActivity(this, REQ_OPEN_PLAYER, openAppIntent, piFlags)

        val prevPi = serviceActionPendingIntent(ACTION_PREVIOUS, REQ_PREVIOUS)
        val playPausePi = serviceActionPendingIntent(ACTION_PLAY_PAUSE, REQ_PLAY_PAUSE)
        val nextPi = serviceActionPendingIntent(ACTION_NEXT, REQ_NEXT)
        val stopPi = serviceActionPendingIntent(ACTION_STOP, REQ_STOP)

        val prevAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_widget_skip_previous),
            locCtx.getString(R.string.media_action_previous),
            prevPi
        ).build()
        val playPauseAction = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
            ),
            if (state.isPlaying) locCtx.getString(R.string.media_action_pause) else locCtx.getString(R.string.media_action_play),
            playPausePi
        ).build()
        val nextAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_widget_skip_next),
            locCtx.getString(R.string.media_action_next),
            nextPi
        ).build()
        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            locCtx.getString(R.string.media_action_stop),
            stopPi
        ).build()

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        platformSession?.sessionToken?.let { token ->
            mediaStyle.setMediaSession(token)
        }

        val lockVisibility = if (state.settings.musicOnLockscreen) {
            Notification.VISIBILITY_PUBLIC
        } else {
            Notification.VISIBILITY_SECRET
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        builder
            .setSmallIcon(R.drawable.ic_widget_music_note)
            .setContentTitle(title)
            .setContentText(artist)
            .setContentIntent(contentPi)
            .setDeleteIntent(stopPi)
            .setOngoing(state.isPlaying)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(lockVisibility)
            .setColor(accentColor)
            .setStyle(mediaStyle)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setColorized(true)
        }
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

    private fun decodeNotificationArtworkBitmap(path: String?, targetPx: Int): Bitmap? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.canRead() || file.length() <= 0L) return null

        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while ((bounds.outWidth / (sample * 2)) >= targetPx && (bounds.outHeight / (sample * 2)) >= targetPx) {
                sample *= 2
            }

            val src = BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            ) ?: return null

            val out = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val scale = maxOf(
                targetPx.toFloat() / src.width.toFloat(),
                targetPx.toFloat() / src.height.toFloat()
            )
            val dx = (targetPx - src.width * scale) / 2f
            val dy = (targetPx - src.height * scale) / 2f
            val matrix = Matrix().apply {
                setScale(scale, scale)
                postTranslate(dx, dy)
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(src, matrix, paint)
            if (src !== out) {
                src.recycle()
            }
            out
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        const val CHANNEL_ID = "linkup_music_playback"
        const val NOTIFICATION_ID = 4201
        private const val SESSION_TAG = "LinkUpMusicSession"
        private const val DEFAULT_ARTWORK_KEY = "__default_cover__"
        private const val ARTWORK_TARGET_PX = 512
        private const val DEFAULT_ACCENT_COLOR = 0xFF00A8FF.toInt()

        private const val REQ_OPEN_PLAYER = 3100
        private const val REQ_PREVIOUS = 3101
        private const val REQ_PLAY_PAUSE = 3102
        private const val REQ_NEXT = 3103
        private const val REQ_STOP = 3104

        const val ACTION_PLAY_PAUSE = "com.example.music.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.music.ACTION_NEXT"
        const val ACTION_PREVIOUS = "com.example.music.ACTION_PREVIOUS"
        const val ACTION_SYNC = "com.example.music.ACTION_SYNC"
        const val ACTION_STOP = "com.example.music.ACTION_STOP"

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val locCtx = LocaleHelper.withPersistedLocale(context.applicationContext)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                locCtx.getString(R.string.music_notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = locCtx.getString(R.string.music_notif_channel_desc)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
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
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(NOTIFICATION_ID)
            } catch (_: Throwable) {
            }
            try {
                context.stopService(Intent(context, MusicPlaybackService::class.java))
            } catch (_: Throwable) {
            }
        }
    }
}
