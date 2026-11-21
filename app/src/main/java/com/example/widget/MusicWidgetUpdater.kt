package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.music.MusicLibraryStore
import com.example.data.music.MusicTrack
import com.example.data.music.MusicUiState
import com.example.ui.screens.music.formatMusicDuration
import java.io.File

object MusicWidgetUpdater {

    const val ACTION_PLAY_PAUSE = "com.example.widget.ACTION_MUSIC_PLAY_PAUSE"
    const val ACTION_NEXT = "com.example.widget.ACTION_MUSIC_NEXT"
    const val ACTION_PREVIOUS = "com.example.widget.ACTION_MUSIC_PREVIOUS"

    const val EXTRA_OPEN_MUSIC_PLAYER = "extra_open_music_player"
    const val EXTRA_OPEN_FULL_PLAYER = "extra_open_full_player"

    private const val REQ_OPEN_APP_INFO = 2101
    private const val REQ_OPEN_APP_ART = 2102
    private const val REQ_PREV = 2103
    private const val REQ_PLAY_PAUSE = 2104
    private const val REQ_NEXT = 2105

    fun resolveDisplayTrack(context: Context, state: MusicUiState): MusicTrack? {
        return state.currentTrack
            ?: state.allTracks.firstOrNull()
            ?: MusicLibraryStore(context).loadPlaybackSnapshot()?.track
    }

    fun buildRemoteViews(context: Context, state: MusicUiState): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_music_player)
        val displayTrack = resolveDisplayTrack(context, state)
        val hasCurrent = state.currentTrack != null

        val statusLabel = when {
            state.isPlaying -> context.getString(R.string.music_widget_status_playing)
            hasCurrent -> context.getString(R.string.music_widget_status_paused)
            else -> context.getString(R.string.music_widget_status_idle)
        }
        views.setTextViewText(R.id.widget_status_label, statusLabel)

        val titleText = displayTrack?.title?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.music_widget_default_title)
        val artistText = if (displayTrack != null) {
            buildString {
                append(displayTrack.artist.ifBlank { "Unknown Artist" })
                if (displayTrack.album.isNotBlank() && displayTrack.album != "Unknown Album") {
                    append(" • ")
                    append(displayTrack.album)
                }
            }
        } else {
            context.getString(R.string.music_widget_default_artist)
        }
        views.setTextViewText(R.id.widget_track_title, titleText)
        views.setTextViewText(R.id.widget_track_artist, artistText)

        val totalMs = state.durationMs.takeIf { it > 0L } ?: displayTrack?.durationMs ?: 0L
        val durationLabel = when {
            displayTrack != null && hasCurrent && totalMs > 0L ->
                "${formatMusicDuration(state.positionMs)} / ${formatMusicDuration(totalMs)}"
            displayTrack != null && totalMs > 0L ->
                formatMusicDuration(totalMs)
            else -> ""
        }
        views.setTextViewText(R.id.widget_duration_label, durationLabel)

        val progressPercent = if (hasCurrent) {
            (state.progressFraction * 100f).toInt().coerceIn(0, 100)
        } else {
            0
        }
        views.setProgressBar(R.id.widget_progress, 100, progressPercent, false)

        views.setImageViewResource(
            R.id.widget_btn_play_pause,
            if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        )

        val artBitmap = decodeRoundedArtworkBitmap(displayTrack?.artworkCachePath, targetPx = 160)
        if (artBitmap != null) {
            views.setImageViewBitmap(R.id.widget_artwork, artBitmap)
        } else {
            views.setImageViewResource(R.id.widget_artwork, R.drawable.img_music_default_cover)
        }

        val openMusicIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_MUSIC_PLAYER, true)
            putExtra(EXTRA_OPEN_FULL_PLAYER, hasCurrent)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        views.setOnClickPendingIntent(
            R.id.widget_info_container,
            PendingIntent.getActivity(context, REQ_OPEN_APP_INFO, openMusicIntent, piFlags)
        )
        views.setOnClickPendingIntent(
            R.id.widget_artwork,
            PendingIntent.getActivity(context, REQ_OPEN_APP_ART, openMusicIntent, piFlags)
        )
        views.setOnClickPendingIntent(
            R.id.widget_btn_prev,
            buildActionPendingIntent(context, ACTION_PREVIOUS, REQ_PREV)
        )
        views.setOnClickPendingIntent(
            R.id.widget_btn_play_pause,
            buildActionPendingIntent(context, ACTION_PLAY_PAUSE, REQ_PLAY_PAUSE)
        )
        views.setOnClickPendingIntent(
            R.id.widget_btn_next,
            buildActionPendingIntent(context, ACTION_NEXT, REQ_NEXT)
        )

        return views
    }

    private fun buildActionPendingIntent(
        context: Context,
        action: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, MusicWidgetProvider::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun updateAllWidgets(context: Context, state: MusicUiState) {
        try {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, MusicWidgetProvider::class.java))
            if (ids.isEmpty()) return
            updateAppWidgets(context, manager, ids, state)
        } catch (_: Throwable) {
        }
    }

    fun updateAppWidgets(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
        state: MusicUiState
    ) {
        if (appWidgetIds.isEmpty()) return
        try {
            val views = buildRemoteViews(context, state)
            appWidgetManager.updateAppWidget(appWidgetIds, views)
        } catch (_: Throwable) {
        }
    }

    fun requestPinMusicWidget(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return try {
            val manager = AppWidgetManager.getInstance(context) ?: return false
            if (!manager.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, MusicWidgetProvider::class.java)
            manager.requestPinAppWidget(provider, null, null)
        } catch (_: Throwable) {
            false
        }
    }

    internal fun decodeRoundedArtworkBitmap(path: String?, targetPx: Int = 160): Bitmap? {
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

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val src = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
            val out = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)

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
            shader.setLocalMatrix(matrix)
            paint.shader = shader

            val radius = targetPx * 0.14f
            canvas.drawRoundRect(RectF(0f, 0f, targetPx.toFloat(), targetPx.toFloat()), radius, radius, paint)
            src.recycle()
            out
        } catch (_: Throwable) {
            null
        }
    }
}
