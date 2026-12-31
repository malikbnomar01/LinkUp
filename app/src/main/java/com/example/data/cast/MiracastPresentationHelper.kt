package com.example.data.cast

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.exifinterface.media.ExifInterface
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Renders real video, music, and photo media onto an external Wireless Display / Miracast
 * presentation screen using Android's [Presentation] API + ExoPlayer + downsampled Bitmap decoding.
 * Never loads entire video/audio files into memory.
 */
@OptIn(UnstableApi::class)
class MiracastPresentationHelper(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onPlayingChanged: (Boolean) -> Unit,
    private val onPositionUpdated: (positionMs: Long, durationMs: Long) -> Unit,
    private val onMediaError: (String) -> Unit,
    private val onDisplayDisconnected: () -> Unit
) {
    private var presentation: MediaPresentation? = null
    private var activeDisplayId: Int = Display.INVALID_DISPLAY
    private var exoPlayer: ExoPlayer? = null
    private var progressJob: Job? = null
    private var imageLoadJob: Job? = null
    private var activeBitmap: Bitmap? = null

    fun connect(display: Display): Result<Unit> = runCatching {
        release()
        val pres = MediaPresentation(context, display)
        pres.setOnDismissListener {
            if (presentation === pres) {
                releaseInternal(dismissPresentation = false)
                onDisplayDisconnected()
            }
        }
        pres.show()
        presentation = pres
        activeDisplayId = display.displayId
    }

    fun isConnectedTo(displayId: Int): Boolean =
        presentation?.isShowing == true && activeDisplayId == displayId

    fun isShowing(): Boolean = presentation?.isShowing == true

    fun activeDisplay(): Int = activeDisplayId

    fun showMedia(item: CastMediaItem): Result<Unit> {
        val pres = presentation ?: return Result.failure(IllegalStateException("Display is not connected"))
        if (!pres.isShowing) return Result.failure(IllegalStateException("Display is no longer active"))

        stopCurrentMedia()

        val sourceUri = resolveMediaUri(item)
            ?: return Result.failure(IllegalStateException("Media file is inaccessible"))

        return when (item.kind) {
            CastMediaKind.PICTURE -> {
                pres.showImagePlaceholder()
                imageLoadJob = scope.launch(Dispatchers.IO) {
                    val bmp = decodeScaledBitmap(item, maxWidth = 1920, maxHeight = 1080)
                    withContext(Dispatchers.Main.immediate) {
                        if (presentation !== pres || !pres.isShowing) {
                            bmp?.recycle()
                            return@withContext
                        }
                        if (bmp == null) {
                            onMediaError("Could not decode image for wireless display.")
                            return@withContext
                        }
                        activeBitmap?.recycle()
                        activeBitmap = bmp
                        pres.showBitmap(bmp)
                        onPlayingChanged(false)
                        onPositionUpdated(0L, 0L)
                    }
                }
                Result.success(Unit)
            }

            CastMediaKind.VIDEO -> runCatching {
                val player = buildPlayer(pres)
                val surface = pres.showVideoSurface()
                player.setVideoSurfaceView(surface)
                val mediaItem = MediaItem.Builder()
                    .setUri(sourceUri)
                    .setMimeType(item.mimeType.ifBlank { CastMediaItem.inferMimeType(item.extension, item.kind) })
                    .build()
                player.setMediaItem(mediaItem)
                player.prepare()
                player.playWhenReady = true
                startProgressLoop()
            }

            CastMediaKind.MUSIC -> runCatching {
                val player = buildPlayer(pres)
                pres.showAudioCard(item.title, item.subtitle)
                val mediaItem = MediaItem.Builder()
                    .setUri(sourceUri)
                    .setMimeType(item.mimeType.ifBlank { CastMediaItem.inferMimeType(item.extension, item.kind) })
                    .build()
                player.setMediaItem(mediaItem)
                player.prepare()
                player.playWhenReady = true
                startProgressLoop()
            }
        }
    }

    fun togglePlayPause(): Boolean? {
        val player = exoPlayer ?: return null
        return runCatching {
            if (player.isPlaying) {
                player.pause()
                false
            } else {
                if (player.playbackState == Player.STATE_ENDED) {
                    player.seekTo(0L)
                }
                player.play()
                true
            }
        }.getOrNull()
    }

    fun seekTo(positionMs: Long): Boolean {
        val player = exoPlayer ?: return false
        return runCatching {
            player.seekTo(positionMs.coerceAtLeast(0L))
            true
        }.getOrDefault(false)
    }

    fun setVolume(volume: Float) {
        runCatching { exoPlayer?.volume = volume.coerceIn(0f, 1f) }
    }

    fun setMuted(muted: Boolean, currentVolume: Float) {
        runCatching { exoPlayer?.volume = if (muted) 0f else currentVolume.coerceIn(0f, 1f) }
    }

    fun release() {
        releaseInternal(dismissPresentation = true)
    }

    private fun releaseInternal(dismissPresentation: Boolean) {
        stopCurrentMedia()
        val pres = presentation
        presentation = null
        activeDisplayId = Display.INVALID_DISPLAY
        if (dismissPresentation) {
            runCatching { pres?.setOnDismissListener(null) }
            runCatching { pres?.dismiss() }
        }
    }

    private fun stopCurrentMedia() {
        progressJob?.cancel()
        progressJob = null
        imageLoadJob?.cancel()
        imageLoadJob = null
        runCatching { exoPlayer?.release() }
        exoPlayer = null
        presentation?.clearImage()
        activeBitmap?.recycle()
        activeBitmap = null
    }

    private fun buildPlayer(pres: MediaPresentation): ExoPlayer {
        val player = ExoPlayer.Builder(pres.context).build()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                onPlayingChanged(isPlaying)
            }

            override fun onPlayerError(error: PlaybackException) {
                onPlayingChanged(false)
                onMediaError(error.localizedMessage ?: "Playback failed on wireless display.")
            }
        })
        exoPlayer = player
        return player
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch(Dispatchers.Main.immediate) {
            while (isActive && exoPlayer != null) {
                val p = exoPlayer ?: break
                val dur = p.duration.takeIf { it > 0L } ?: 0L
                val pos = p.currentPosition.coerceAtLeast(0L)
                onPositionUpdated(pos, dur)
                delay(500L)
            }
        }
    }

    private fun resolveMediaUri(item: CastMediaItem): Uri? {
        if (item.path.isNotBlank()) {
            val file = File(item.path)
            if (file.exists() && file.isFile && file.canRead()) {
                return Uri.fromFile(file)
            }
        }
        return item.contentUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }

    private fun decodeScaledBitmap(item: CastMediaItem, maxWidth: Int, maxHeight: Int): Bitmap? {
        return runCatching {
            val file = if (item.path.isNotBlank()) File(item.path).takeIf { it.exists() && it.canRead() } else null
            val uri = item.contentUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (file != null) {
                BitmapFactory.decodeFile(file.absolutePath, bounds)
            } else if (uri != null) {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            } else {
                return null
            }

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > maxWidth * 2 || bounds.outHeight / sample > maxHeight * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = if (file != null) {
                BitmapFactory.decodeFile(file.absolutePath, opts)
            } else if (uri != null) {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            } else null

            decoded ?: return null
            val orientation = runCatching {
                val exif = if (file != null) {
                    ExifInterface(file.absolutePath)
                } else {
                    uri?.let { context.contentResolver.openInputStream(it)?.use { s -> ExifInterface(s) } }
                }
                exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                    ?: ExifInterface.ORIENTATION_NORMAL
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val rotation = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (rotation == 0f) {
                decoded
            } else {
                val m = Matrix().apply { postRotate(rotation) }
                val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
                if (rotated !== decoded) decoded.recycle()
                rotated
            }
        }.getOrNull()
    }

    private class MediaPresentation(
        outerContext: Context,
        display: Display
    ) : Presentation(outerContext, display) {
        private lateinit var container: FrameLayout
        private var imageView: ImageView? = null

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            container = FrameLayout(context).apply {
                setBackgroundColor(Color.BLACK)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            setContentView(container)
        }

        fun showImagePlaceholder() {
            if (!::container.isInitialized) return
            container.removeAllViews()
            imageView = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            container.addView(imageView)
        }

        fun showBitmap(bitmap: Bitmap) {
            imageView?.setImageBitmap(bitmap)
        }

        fun clearImage() {
            imageView?.setImageDrawable(null)
            imageView = null
        }

        fun showVideoSurface(): SurfaceView {
            container.removeAllViews()
            val surface = SurfaceView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER
                )
            }
            container.addView(surface)
            return surface
        }

        fun showAudioCard(title: String, subtitle: String) {
            container.removeAllViews()
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(64, 64, 64, 64)
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            val titleView = TextView(context).apply {
                text = title
                textSize = 28f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
            }
            val subView = TextView(context).apply {
                text = subtitle
                textSize = 16f
                setTextColor(Color.LTGRAY)
                gravity = Gravity.CENTER
                setPadding(0, 16, 0, 0)
            }
            col.addView(titleView)
            if (subtitle.isNotBlank()) col.addView(subView)
            container.addView(col)
        }
    }
}
