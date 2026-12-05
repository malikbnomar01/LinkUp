package com.example.ui.screens.videos

import android.graphics.Typeface
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenLockPortrait
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.video.VideoAspectRatioMode
import com.example.data.video.VideoCastState
import com.example.data.video.VideoItem
import com.example.data.video.VideoLoopMode
import com.example.data.video.VideoPlaybackState
import com.example.data.video.VideoPlayerToolId
import com.example.data.video.VideoSubtitleStyle
import com.example.data.video.formatPlaybackSpeedLabel
import com.example.data.video.formatVideoDuration
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class GestureHudKind {
    BRIGHTNESS,
    VOLUME,
    SEEK_BACK,
    SEEK_FORWARD,
    SEEK_SCRUB
}

private data class GestureHudState(
    val kind: GestureHudKind,
    val label: String
)

@OptIn(UnstableApi::class)
@Composable
fun FullScreenVideoPlayerViewport(
    playbackState: VideoPlaybackState,
    castState: VideoCastState,
    exoPlayerProvider: () -> ExoPlayer?,
    hasPreviousVideo: Boolean,
    hasNextVideo: Boolean,
    onBackClick: () -> Unit,
    onToggleControls: () -> Unit,
    onInteractionKeepAlive: () -> Unit,
    onToggleLock: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenAudio: () -> Unit,
    onOpenSubtitles: () -> Unit,
    onOpenCast: () -> Unit,
    onOpenSpeed: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenVolumeDialog: () -> Unit,
    onOpenAspectRatioDialog: () -> Unit,
    onToggleAudioOnly: () -> Unit,
    onEnterPipMode: () -> Unit,
    onSelectThumbnailVideo: (VideoItem) -> Unit,
    onToolSelected: (VideoPlayerToolId) -> Unit,
    onOpenMoreOptions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = VideoOrangeAccent
    val player = remember(playbackState.currentVideo?.normalizedPath) { exoPlayerProvider() }
    var unlockButtonVisible by remember { mutableStateOf(false) }
    var gestureHud by remember { mutableStateOf<GestureHudState?>(null) }

    LaunchedEffect(playbackState.isLocked, unlockButtonVisible) {
        if (playbackState.isLocked && unlockButtonVisible) {
            delay(3_000L)
            unlockButtonVisible = false
        }
    }

    LaunchedEffect(gestureHud) {
        if (gestureHud != null) {
            delay(1_100L)
            gestureHud = null
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val boxWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val boxHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        val videoSurfaceModifier = when (playbackState.aspectRatioMode) {
            VideoAspectRatioMode.RATIO_16_9 -> Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
            VideoAspectRatioMode.RATIO_4_3 -> Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
            else -> Modifier.fillMaxSize()
        }

        val targetResizeMode = when (playbackState.aspectRatioMode) {
            VideoAspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            VideoAspectRatioMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> if (playbackState.isFullscreen && playbackState.aspectRatioMode == VideoAspectRatioMode.FIT) {
                AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            } else {
                AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        }

        // Pure Picture-in-Picture viewport without overlay chrome
        if (playbackState.isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                if (player != null && playbackState.currentVideo != null) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                this.player = player
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                        },
                        update = { pv ->
                            if (pv.player !== player) pv.player = player
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (playbackState.currentVideo != null) {
                    VideoThumbnailImage(
                        video = playbackState.currentVideo,
                        contentDescription = playbackState.currentVideo.title,
                        contentScale = ContentScale.Fit,
                        placeholderBg = Color.Black,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            return@BoxWithConstraints
        }

        // Interactive gesture surface under overlay controls
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(playbackState.isLocked, playbackState.gesturePrefs) {
                    detectTapGestures(
                        onTap = {
                            if (playbackState.isLocked) {
                                unlockButtonVisible = !unlockButtonVisible
                            } else if (!playbackState.isAudioOnlyMode) {
                                onToggleControls()
                            }
                        },
                        onDoubleTap = { offset ->
                            if (playbackState.isLocked) {
                                unlockButtonVisible = true
                            } else if (playbackState.gesturePrefs.doubleTapSeekEnabled) {
                                if (offset.x < boxWidthPx * 0.45f) {
                                    onSeekBy(-10_000L)
                                    gestureHud = GestureHudState(GestureHudKind.SEEK_BACK, "-10s")
                                } else {
                                    onSeekBy(10_000L)
                                    gestureHud = GestureHudState(GestureHudKind.SEEK_FORWARD, "+10s")
                                }
                            }
                        }
                    )
                }
                .pointerInput(
                    playbackState.isLocked,
                    playbackState.volume,
                    playbackState.brightness,
                    playbackState.gesturePrefs
                ) {
                    var startVol = playbackState.volume.coerceIn(0f, 1f)
                    var startBright = if (playbackState.brightness < 0f) 0.5f else playbackState.brightness
                    var dragIsLeft = true
                    var accumulatedY = 0f

                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            if (playbackState.isLocked) return@detectVerticalDragGestures
                            dragIsLeft = startOffset.x < boxWidthPx * 0.5f
                            startVol = if (playbackState.isMuted) 0f else playbackState.volume.coerceIn(0f, 1f)
                            startBright = if (playbackState.brightness < 0f) 0.5f else playbackState.brightness
                            accumulatedY = 0f
                        },
                        onVerticalDrag = { _, dragAmount ->
                            if (playbackState.isLocked) return@detectVerticalDragGestures
                            accumulatedY += -dragAmount
                            val deltaFraction = accumulatedY / (boxHeightPx * 0.65f)
                            if (dragIsLeft && playbackState.gesturePrefs.brightnessSwipeEnabled) {
                                val nextBright = (startBright + deltaFraction).coerceIn(0.02f, 1.0f)
                                onBrightnessChange(nextBright)
                                gestureHud = GestureHudState(
                                    GestureHudKind.BRIGHTNESS,
                                    "Brightness ${(nextBright * 100).roundToInt()}%"
                                )
                            } else if (!dragIsLeft && playbackState.gesturePrefs.volumeSwipeEnabled) {
                                val nextVol = (startVol + deltaFraction).coerceIn(0f, 1f)
                                onVolumeChange(nextVol)
                                gestureHud = GestureHudState(
                                    GestureHudKind.VOLUME,
                                    "Volume ${(nextVol * 100).roundToInt()}%"
                                )
                            }
                        }
                    )
                }
                .pointerInput(
                    playbackState.isLocked,
                    playbackState.durationMs,
                    playbackState.gesturePrefs.seekSwipeEnabled
                ) {
                    var dragStartPos = 0L
                    var accumulatedX = 0f
                    var targetSeekPos = 0L
                    detectHorizontalDragGestures(
                        onDragStart = {
                            if (playbackState.isLocked || !playbackState.gesturePrefs.seekSwipeEnabled) return@detectHorizontalDragGestures
                            dragStartPos = playbackState.positionMs
                            targetSeekPos = dragStartPos
                            accumulatedX = 0f
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            if (playbackState.isLocked || !playbackState.gesturePrefs.seekSwipeEnabled) return@detectHorizontalDragGestures
                            accumulatedX += dragAmount
                            val dur = playbackState.durationMs.coerceAtLeast(1L)
                            val deltaMs = ((accumulatedX / boxWidthPx) * 90_000f).toLong()
                            targetSeekPos = (dragStartPos + deltaMs).coerceIn(0L, dur)
                            gestureHud = GestureHudState(
                                GestureHudKind.SEEK_SCRUB,
                                formatVideoDuration(targetSeekPos)
                            )
                        },
                        onDragEnd = {
                            if (!playbackState.isLocked && playbackState.gesturePrefs.seekSwipeEnabled && abs(accumulatedX) > 20f) {
                                onSeekTo(targetSeekPos)
                            }
                        }
                    )
                }
                .testTag("video_surface_tap_area"),
            contentAlignment = Alignment.Center
        ) {
            if (castState.isCasting && castState.connectedDevice != null) {
                CastingOverlayPlaceholder(
                    deviceName = castState.connectedDevice.name,
                    video = playbackState.currentVideo,
                    accent = accent,
                    onOpenCastRemote = onOpenCast
                )
            } else if (player != null && playbackState.currentVideo != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            useController = false
                            resizeMode = targetResizeMode
                            applySubtitleStyling(this, playbackState.subtitleStyle)
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { pv ->
                        if (pv.player !== player) pv.player = player
                        if (pv.resizeMode != targetResizeMode) {
                            pv.resizeMode = targetResizeMode
                        }
                        applySubtitleStyling(pv, playbackState.subtitleStyle)
                    },
                    modifier = videoSurfaceModifier
                )
            } else if (playbackState.currentVideo != null) {
                VideoThumbnailImage(
                    video = playbackState.currentVideo,
                    contentDescription = playbackState.currentVideo.title,
                    contentScale = ContentScale.Fit,
                    placeholderBg = Color.Black,
                    modifier = videoSurfaceModifier
                )
            } else {
                Icon(
                    imageVector = Icons.Default.VideoLibrary,
                    contentDescription = "No video selected",
                    tint = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.size(52.dp)
                )
            }

            // Night Mode dark warm filter veil
            if (playbackState.isNightMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0A0500).copy(alpha = 0.44f))
                        .testTag("video_night_mode_veil")
                )
            }

            // Extra low-brightness veil fallback if dimmed below 30%
            if (playbackState.brightness in 0.0f..0.3f) {
                val dimAlpha = ((0.3f - playbackState.brightness) / 0.3f * 0.45f).coerceIn(0f, 0.45f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = dimAlpha))
                )
            }

            // Audio-Only Screen Off AMOLED blackout overlay
            if (playbackState.isAudioOnlyMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .clickable { onToggleAudioOnly() }
                        .testTag("video_audio_only_screen_off_overlay"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Headphones,
                            contentDescription = "Audio-only playback",
                            tint = VideoOrangeAccent,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = playbackState.currentVideo?.title ?: "Audio-Only Mode",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Screen dimmed • Audio playing (${formatVideoDuration(playbackState.positionMs)})",
                            color = VideoSecondaryText,
                            fontSize = 12.sp
                        )
                        Surface(
                            color = Color(0xFF1A1A1C),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.border(1.dp, VideoOrangeAccent.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        ) {
                            Text(
                                text = "Tap anywhere to wake video",
                                color = VideoOrangeAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            if (playbackState.isBuffering && !playbackState.isAudioOnlyMode) {
                CircularProgressIndicator(color = accent, modifier = Modifier.size(40.dp))
            }

            // Gesture HUD Indicator Pill
            AnimatedVisibility(
                visible = gestureHud != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                gestureHud?.let { hud ->
                    Surface(
                        color = Color(0xFF141414).copy(alpha = 0.9f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                            .testTag("video_gesture_hud")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val icon = when (hud.kind) {
                                GestureHudKind.BRIGHTNESS -> Icons.Default.BrightnessHigh
                                GestureHudKind.VOLUME -> Icons.AutoMirrored.Filled.VolumeUp
                                GestureHudKind.SEEK_BACK -> Icons.Default.Replay10
                                GestureHudKind.SEEK_FORWARD, GestureHudKind.SEEK_SCRUB -> Icons.Default.Forward10
                            }
                            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                            Text(hud.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Lock Touch Protection Pill when locked
        if (playbackState.isLocked) {
            AnimatedVisibility(
                visible = unlockButtonVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(start = 16.dp)
            ) {
                Surface(
                    color = Color(0xFF141414).copy(alpha = 0.92f),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .border(1.dp, accent.copy(alpha = 0.75f), RoundedCornerShape(24.dp))
                        .clickable {
                            unlockButtonVisible = false
                            onToggleLock()
                        }
                        .testTag("video_player_unlock_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = "Unlock screen", tint = accent, modifier = Modifier.size(20.dp))
                        Text("Tap to unlock", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Main Interactive Player Chrome
        AnimatedVisibility(
            visible = playbackState.controlsVisible && !playbackState.isLocked && !playbackState.isAudioOnlyMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Black.copy(alpha = 0.86f),
                                0.25f to Color.Transparent,
                                0.58f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.94f)
                            )
                        )
                    )
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .testTag("video_overlay_controls")
            ) {
                // 1. Top Navigation Bar: Back, Filename, Audio, Subtitles, Cast, 3-dot Bottom Sheet
                PlayerTopBar(
                    playbackState = playbackState,
                    castState = castState,
                    accent = accent,
                    onBackClick = onBackClick,
                    onOpenAudio = {
                        onInteractionKeepAlive()
                        onOpenAudio()
                    },
                    onOpenSubtitles = {
                        onInteractionKeepAlive()
                        onOpenSubtitles()
                    },
                    onOpenCast = {
                        onInteractionKeepAlive()
                        onOpenCast()
                    },
                    onOpenMoreOptions = {
                        onInteractionKeepAlive()
                        onOpenMoreOptions()
                    },
                    modifier = Modifier.align(Alignment.TopCenter)
                )

                // Left Edge Lock Button
                IconButton(
                    onClick = onToggleLock,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 12.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF141414).copy(alpha = 0.78f))
                        .testTag("video_player_lock_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.LockOpen,
                        contentDescription = "Lock screen",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // 2. Center Playback Transport: Prev, -10s, Play/Pause, +10s, Next
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            onInteractionKeepAlive()
                            onSkipPrevious()
                        },
                        enabled = hasPreviousVideo || playbackState.positionMs > 4_000L,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .testTag("video_player_previous")
                    ) {
                        Icon(
                            Icons.Default.SkipPrevious,
                            contentDescription = "Previous video",
                            tint = if (hasPreviousVideo || playbackState.positionMs > 4_000L) Color.White else Color.White.copy(alpha = 0.35f),
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            onInteractionKeepAlive()
                            onSeekBy(-10_000L)
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .testTag("video_player_rewind_10")
                    ) {
                        Icon(Icons.Default.Replay10, contentDescription = "Rewind 10s", tint = Color.White, modifier = Modifier.size(26.dp))
                    }

                    IconButton(
                        onClick = {
                            onInteractionKeepAlive()
                            onTogglePlayPause()
                        },
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(accent)
                            .testTag("video_player_play_pause")
                    ) {
                        val playing = if (castState.isCasting) castState.castIsPlaying else playbackState.isPlaying
                        Icon(
                            imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (playing) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            onInteractionKeepAlive()
                            onSeekBy(10_000L)
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .testTag("video_player_forward_10")
                    ) {
                        Icon(Icons.Default.Forward10, contentDescription = "Forward 10s", tint = Color.White, modifier = Modifier.size(26.dp))
                    }

                    IconButton(
                        onClick = {
                            onInteractionKeepAlive()
                            onSkipNext()
                        },
                        enabled = hasNextVideo,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .testTag("video_player_next")
                    ) {
                        Icon(
                            Icons.Default.SkipNext,
                            contentDescription = "Next video",
                            tint = if (hasNextVideo) Color.White else Color.White.copy(alpha = 0.35f),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                // 3. Bottom Control Deck: Thumbnails Strip, Seek Bar, Quick Controls, Utility Row
                PlayerBottomDeck(
                    playbackState = playbackState,
                    castState = castState,
                    accent = accent,
                    onInteractionKeepAlive = onInteractionKeepAlive,
                    onSeekTo = onSeekTo,
                    onOpenSpeed = onOpenSpeed,
                    onOpenQueue = onOpenQueue,
                    onOpenVolumeDialog = onOpenVolumeDialog,
                    onOpenAspectRatioDialog = onOpenAspectRatioDialog,
                    onToggleAudioOnly = onToggleAudioOnly,
                    onEnterPipMode = onEnterPipMode,
                    onSelectThumbnailVideo = onSelectThumbnailVideo,
                    onToggleFullscreen = onToggleFullscreen,
                    onToolSelected = onToolSelected,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

@Composable
private fun CastingOverlayPlaceholder(
    deviceName: String,
    video: VideoItem?,
    accent: Color,
    onOpenCastRemote: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .padding(24.dp)
            .clickable(onClick = onOpenCastRemote)
    ) {
        Icon(
            imageVector = Icons.Default.CastConnected,
            contentDescription = "Casting to TV",
            tint = accent,
            modifier = Modifier.size(56.dp)
        )
        Text(
            text = "Casting to $deviceName",
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        video?.let {
            Text(
                text = it.title,
                color = Color.White.copy(alpha = 0.78f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = "Tap to open TV Remote & Volume",
            color = accent,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun PlayerTopBar(
    playbackState: VideoPlaybackState,
    castState: VideoCastState,
    accent: Color,
    onBackClick: () -> Unit,
    onOpenAudio: () -> Unit,
    onOpenSubtitles: () -> Unit,
    onOpenCast: () -> Unit,
    onOpenMoreOptions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentVideo = playbackState.currentVideo
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBackClick,
            modifier = Modifier
                .size(48.dp)
                .testTag("video_player_back_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = Color.White
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = currentVideo?.name ?: stringResource(R.string.videos_title),
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val statusBits = buildList {
                currentVideo?.resolutionLabel?.takeIf { it.isNotBlank() }?.let { add(it) }
                if (playbackState.aspectRatioMode != VideoAspectRatioMode.FIT) add(playbackState.aspectRatioMode.label)
                if (playbackState.isBackgroundAudioActive || playbackState.isBackgroundPlaybackArmed) add("BG Audio On")
                if (playbackState.isNightMode) add("Night")
                if (playbackState.isAbRepeatActive) add("A-B")
                playbackState.sleepTimerRemainingSec?.takeIf { it > 0 }?.let { sec ->
                    add("Sleep ${sec / 60}m")
                }
            }
            if (statusBits.isNotEmpty()) {
                Text(
                    text = statusBits.joinToString(" • "),
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        IconButton(
            onClick = onOpenAudio,
            modifier = Modifier
                .size(48.dp)
                .testTag("video_player_audio_button")
        ) {
            Icon(Icons.Default.Audiotrack, contentDescription = "Audio tracks", tint = Color.White)
        }

        IconButton(
            onClick = onOpenSubtitles,
            modifier = Modifier
                .size(48.dp)
                .testTag("video_player_subtitles_button")
        ) {
            Icon(
                imageVector = Icons.Default.Subtitles,
                contentDescription = "Subtitles",
                tint = if (playbackState.selectedSubtitleTrackId != null) accent else Color.White
            )
        }

        IconButton(
            onClick = onOpenCast,
            modifier = Modifier
                .size(48.dp)
                .testTag("video_player_cast_button")
        ) {
            Icon(
                imageVector = if (castState.isCasting) Icons.Default.CastConnected else Icons.Default.Cast,
                contentDescription = stringResource(R.string.video_cast_to_tv),
                tint = if (castState.isCasting) accent else Color.White
            )
        }

        IconButton(
            onClick = onOpenMoreOptions,
            modifier = Modifier
                .size(48.dp)
                .testTag("video_player_more_button")
        ) {
            Icon(Icons.Default.MoreVert, contentDescription = "More options", tint = Color.White)
        }
    }
}

@Composable
private fun PlayerBottomDeck(
    playbackState: VideoPlaybackState,
    castState: VideoCastState,
    accent: Color,
    onInteractionKeepAlive: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onOpenSpeed: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenVolumeDialog: () -> Unit,
    onOpenAspectRatioDialog: () -> Unit,
    onToggleAudioOnly: () -> Unit,
    onEnterPipMode: () -> Unit,
    onSelectThumbnailVideo: (VideoItem) -> Unit,
    onToggleFullscreen: () -> Unit,
    onToolSelected: (VideoPlayerToolId) -> Unit,
    modifier: Modifier = Modifier
) {
    val activePos = if (castState.isCasting) castState.castPositionMs else playbackState.positionMs
    val activeDur = (if (castState.isCasting) castState.castDurationMs else playbackState.durationMs).coerceAtLeast(1L)

    var isDraggingSlider by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val displayFraction = if (isDraggingSlider) {
        dragFraction
    } else {
        (activePos.toFloat() / activeDur.toFloat()).coerceIn(0f, 1f)
    }
    val displayPosMs = if (isDraggingSlider) (dragFraction * activeDur).toLong() else activePos

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Horizontal Video Thumbnails Strip for browsing other videos
        if (playbackState.queue.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("video_thumbnails_browser_row")
            ) {
                items(playbackState.queue, key = { it.normalizedPath }) { item ->
                    val isCurrent = item.normalizedPath == playbackState.currentVideo?.normalizedPath
                    Box(
                        modifier = Modifier
                            .size(width = 88.dp, height = 50.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(
                                width = if (isCurrent) 2.dp else 1.dp,
                                color = if (isCurrent) accent else Color.White.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                onInteractionKeepAlive()
                                onSelectThumbnailVideo(item)
                            }
                            .testTag("video_thumb_item_${item.name}")
                    ) {
                        VideoThumbnailImage(
                            video = item,
                            contentDescription = item.title,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = item.title,
                                color = if (isCurrent) accent else Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Time + Interactive Seek Slider + Duration
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = formatVideoDuration(displayPosMs),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("video_player_current_time")
            )

            Slider(
                value = displayFraction,
                onValueChange = { frac ->
                    isDraggingSlider = true
                    dragFraction = frac.coerceIn(0f, 1f)
                    onInteractionKeepAlive()
                },
                onValueChangeFinished = {
                    isDraggingSlider = false
                    onSeekTo((dragFraction * activeDur).toLong())
                },
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = Color(0xFF3A3A3C)
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("video_player_slider")
            )

            Text(
                text = formatVideoDuration(if (castState.isCasting) castState.castDurationMs else playbackState.durationMs),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("video_player_duration")
            )
        }

        // Quick Controls Strip (core quick controls + user-customized quick tools)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("video_quick_tools_row")
        ) {
            item(key = "quick_volume") {
                QuickToolPillButton(
                    label = if (playbackState.isMuted) "Muted" else "Vol ${(playbackState.volume * 100).roundToInt()}%",
                    icon = if (playbackState.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    isActive = playbackState.isMuted,
                    accent = accent,
                    onClick = {
                        onInteractionKeepAlive()
                        onOpenVolumeDialog()
                    },
                    modifier = Modifier.testTag("video_player_volume_button")
                )
            }
            item(key = "quick_aspect") {
                QuickToolPillButton(
                    label = playbackState.aspectRatioMode.label,
                    icon = Icons.Default.AspectRatio,
                    isActive = playbackState.aspectRatioMode != VideoAspectRatioMode.FIT,
                    accent = accent,
                    onClick = {
                        onInteractionKeepAlive()
                        onOpenAspectRatioDialog()
                    },
                    modifier = Modifier.testTag("video_player_aspect_button")
                )
            }
            item(key = "quick_audio_only") {
                QuickToolPillButton(
                    label = "Screen Off",
                    icon = Icons.Default.ScreenLockPortrait,
                    isActive = playbackState.isAudioOnlyMode,
                    accent = accent,
                    onClick = {
                        onInteractionKeepAlive()
                        onToggleAudioOnly()
                    },
                    modifier = Modifier.testTag("video_player_audio_only_button")
                )
            }
            item(key = "quick_pip") {
                QuickToolPillButton(
                    label = "PiP",
                    icon = Icons.Default.PictureInPictureAlt,
                    isActive = playbackState.isInPipMode,
                    accent = accent,
                    onClick = {
                        onInteractionKeepAlive()
                        onEnterPipMode()
                    },
                    modifier = Modifier.testTag("video_player_pip_button")
                )
            }

            items(playbackState.enabledQuickTools, key = { it.name }) { tool ->
                val isActive = when (tool) {
                    VideoPlayerToolId.NIGHT_MODE -> playbackState.isNightMode
                    VideoPlayerToolId.SHUFFLE -> playbackState.isShuffleEnabled
                    VideoPlayerToolId.LOOP -> playbackState.loopMode != VideoLoopMode.OFF
                    VideoPlayerToolId.MUTE -> playbackState.isMuted
                    VideoPlayerToolId.SLEEP_TIMER -> (playbackState.sleepTimerRemainingSec ?: 0) > 0
                    VideoPlayerToolId.AB_REPEAT -> playbackState.abRepeatStartMs != null
                    VideoPlayerToolId.EQUALIZER -> false
                    VideoPlayerToolId.SPEED -> abs(playbackState.playbackSpeed - 1.0f) > 0.01f
                    VideoPlayerToolId.CUSTOMIZE_ITEMS -> false
                    VideoPlayerToolId.BACKGROUND_PLAYBACK ->
                        playbackState.isBackgroundAudioActive || playbackState.isBackgroundPlaybackArmed
                    VideoPlayerToolId.SCREEN_ROTATION -> false
                }
                val label = when (tool) {
                    VideoPlayerToolId.LOOP -> playbackState.loopMode.label
                    VideoPlayerToolId.SPEED -> formatPlaybackSpeedLabel(playbackState.playbackSpeed)
                    VideoPlayerToolId.SCREEN_ROTATION -> playbackState.rotationMode.label
                    VideoPlayerToolId.SLEEP_TIMER -> {
                        val rem = playbackState.sleepTimerRemainingSec
                        if (rem != null && rem > 0) "${rem / 60}m" else tool.shortLabel
                    }
                    VideoPlayerToolId.BACKGROUND_PLAYBACK -> {
                        if (playbackState.isBackgroundAudioActive || playbackState.isBackgroundPlaybackArmed) "BG: On" else tool.shortLabel
                    }
                    else -> tool.shortLabel
                }
                val icon: ImageVector = when (tool) {
                    VideoPlayerToolId.NIGHT_MODE -> Icons.Default.DarkMode
                    VideoPlayerToolId.SHUFFLE -> Icons.Default.Shuffle
                    VideoPlayerToolId.LOOP -> if (playbackState.loopMode == VideoLoopMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat
                    VideoPlayerToolId.MUTE -> if (playbackState.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp
                    VideoPlayerToolId.SLEEP_TIMER -> Icons.Default.Timer
                    VideoPlayerToolId.AB_REPEAT -> Icons.Default.Repeat
                    VideoPlayerToolId.EQUALIZER -> Icons.Default.Equalizer
                    VideoPlayerToolId.SPEED -> Icons.Default.Speed
                    VideoPlayerToolId.CUSTOMIZE_ITEMS -> Icons.Default.Tune
                    VideoPlayerToolId.BACKGROUND_PLAYBACK -> Icons.Default.Headphones
                    VideoPlayerToolId.SCREEN_ROTATION -> Icons.Default.ScreenRotation
                }
                val tag = when (tool) {
                    VideoPlayerToolId.MUTE -> "video_player_mute_button"
                    VideoPlayerToolId.SPEED -> "video_player_speed_button"
                    VideoPlayerToolId.BACKGROUND_PLAYBACK -> "video_player_background_button"
                    VideoPlayerToolId.SCREEN_ROTATION -> "video_player_rotation_button"
                    else -> "video_tool_${tool.name.lowercase()}"
                }

                QuickToolPillButton(
                    label = label,
                    icon = icon,
                    isActive = isActive,
                    accent = accent,
                    onClick = {
                        onInteractionKeepAlive()
                        onToolSelected(tool)
                    },
                    modifier = Modifier.testTag(tag)
                )
            }
        }

        // Bottom Utility Bar: Speed readout, Queue, Customize, Full-screen Fit/Fill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    color = Color(0xFF1A1A1C),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .clickable {
                            onInteractionKeepAlive()
                            onOpenSpeed()
                        }
                        .padding(horizontal = 2.dp)
                ) {
                    Text(
                        text = formatPlaybackSpeedLabel(playbackState.playbackSpeed),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                IconButton(
                    onClick = {
                        onInteractionKeepAlive()
                        onOpenQueue()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("video_player_queue_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = "Up next queue",
                        tint = Color.White
                    )
                }

                IconButton(
                    onClick = {
                        onInteractionKeepAlive()
                        onToolSelected(VideoPlayerToolId.CUSTOMIZE_ITEMS)
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("video_player_customize_shortcut")
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "Customize quick tools",
                        tint = Color.White
                    )
                }
            }

            IconButton(
                onClick = {
                    onInteractionKeepAlive()
                    onToggleFullscreen()
                },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("video_player_fullscreen_button")
            ) {
                Icon(
                    imageVector = if (playbackState.isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                    contentDescription = "Full-screen mode",
                    tint = if (playbackState.isFullscreen) accent else Color.White
                )
            }
        }
    }
}

@Composable
private fun QuickToolPillButton(
    label: String,
    icon: ImageVector,
    isActive: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isActive) accent else Color(0xFF141414).copy(alpha = 0.88f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .height(48.dp)
            .border(
                width = 1.dp,
                color = if (isActive) accent else Color(0xFF2C2C2E),
                shape = RoundedCornerShape(14.dp)
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@OptIn(UnstableApi::class)
private fun applySubtitleStyling(playerView: PlayerView, style: VideoSubtitleStyle) {
    val subView = playerView.subtitleView ?: return
    val baseFraction = 0.0533f * style.textSizeFactor.coerceIn(0.7f, 2.0f)
    subView.setFractionalTextSize(baseFraction)
    subView.setBottomPaddingFraction(style.bottomPaddingFraction.coerceIn(0.04f, 0.36f))
    subView.setApplyEmbeddedStyles(false)
    subView.setApplyEmbeddedFontSizes(false)
    subView.setStyle(
        CaptionStyleCompat(
            style.textColorArgb,
            android.graphics.Color.argb(160, 0, 0, 0),
            android.graphics.Color.TRANSPARENT,
            CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
            android.graphics.Color.BLACK,
            Typeface.DEFAULT_BOLD
        )
    )
}
