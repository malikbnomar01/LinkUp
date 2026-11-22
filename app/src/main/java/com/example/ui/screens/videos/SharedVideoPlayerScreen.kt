package com.example.ui.screens.videos

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.video.VideoCastDevice
import com.example.data.video.VideoCastState
import com.example.data.video.VideoCategory
import com.example.data.video.VideoItem
import com.example.data.video.VideoPlaybackState
import com.example.data.video.formatVideoDuration
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.LocalAppPreferences

@Composable
fun SharedVideoPlayerScreen(
    playbackState: VideoPlaybackState,
    castState: VideoCastState,
    exoPlayerProvider: () -> ExoPlayer?,
    onBackWithoutBackground: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleControls: () -> Unit,
    onInteractionKeepAlive: () -> Unit,
    onSelectSubtitle: (String?) -> Unit,
    onStartCastDiscovery: () -> Unit,
    onStopCastDiscovery: () -> Unit,
    onRefreshCastDevices: () -> Unit,
    onSelectCastDevice: (VideoCastDevice) -> Unit,
    onToggleCastPlayPause: () -> Unit,
    onSeekCast: (Long) -> Unit,
    onDisconnectCast: () -> Unit,
    onPlayInBackground: () -> Unit,
    onSelectQueueVideo: (VideoItem) -> Unit,
    onStartFromBeginning: () -> Unit,
    onAssignCategory: (VideoItem, VideoCategory) -> Unit,
    onShareVideo: (VideoItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalAppPreferences.current.accentColor
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val currentVideo = playbackState.currentVideo

    var showSpeedMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showSubtitlesDialog by remember { mutableStateOf(false) }
    var showCastDialog by remember { mutableStateOf(false) }
    var showDetailsDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        if (playbackState.isFullscreen) {
            onToggleFullscreen()
        } else {
            onBackWithoutBackground()
        }
    }

    if (playbackState.isFullscreen) {
        Surface(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("video_player_fullscreen_container"),
            color = Color.Black
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                VideoSurfaceWithOverlay(
                    playbackState = playbackState,
                    castState = castState,
                    exoPlayerProvider = exoPlayerProvider,
                    accent = accent,
                    showBackArrowInOverlay = true,
                    onBackOrExitFullscreen = onToggleFullscreen,
                    onToggleControls = onToggleControls,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeekTo = onSeekTo,
                    onSeekBy = onSeekBy,
                    onToggleFullscreen = onToggleFullscreen,
                    onOpenCast = { showCastDialog = true },
                    onOpenSubtitles = { showSubtitlesDialog = true },
                    onOpenSpeedMenu = { showSpeedMenu = true },
                    onPlayInBackground = onPlayInBackground,
                    onOpenMoreMenu = { showMoreMenu = true },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    } else {
        ToolPageLayout(
            title = currentVideo?.title ?: stringResource(R.string.videos_title),
            subtitle = currentVideo?.let {
                buildString {
                    append(it.category.label)
                    if (it.folderName.isNotBlank()) append(" • ${it.folderName}")
                    if (it.durationMs > 0L) append(" • ${it.formattedDuration}")
                }
            } ?: "Select a video",
            icon = Icons.Default.Movie,
            iconBg = accent,
            onBack = onBackWithoutBackground,
            modifier = modifier.testTag("shared_video_player_screen"),
            actions = {
                IconButton(
                    onClick = {
                        onInteractionKeepAlive()
                        showCastDialog = true
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("video_player_top_cast_button")
                ) {
                    Icon(
                        imageVector = if (castState.isCasting) Icons.Default.CastConnected else Icons.Default.Cast,
                        contentDescription = stringResource(R.string.video_cast_to_tv),
                        tint = if (castState.isCasting) accent else MaterialTheme.colorScheme.onSurface
                    )
                }

                Box {
                    IconButton(
                        onClick = { showMoreMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("video_player_more_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More options"
                        )
                    }
                    PlayerMoreOptionsMenu(
                        expanded = showMoreMenu,
                        currentVideo = currentVideo,
                        onDismiss = { showMoreMenu = false },
                        onStartFromBeginning = onStartFromBeginning,
                        onOpenSubtitles = { showSubtitlesDialog = true },
                        onOpenSpeed = { showSpeedMenu = true },
                        onOpenCast = { showCastDialog = true },
                        onAssignCategory = { target ->
                            if (currentVideo != null) onAssignCategory(currentVideo, target)
                        },
                        onShare = {
                            if (currentVideo != null) onShareVideo(currentVideo)
                        },
                        onShowDetails = { showDetailsDialog = true }
                    )
                }
            }
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                if (castState.isCasting && castState.connectedDevice != null) {
                    item {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = accent.copy(alpha = if (isDark) 0.18f else 0.12f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .clickable { showCastDialog = true }
                                .testTag("video_casting_status_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.CastConnected, contentDescription = null, tint = accent)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Casting to ${castState.connectedDevice.name}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Tap to control playback or disconnect",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(onClick = onDisconnectCast) {
                                    Text("Disconnect", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(236.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black)
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                                RoundedCornerShape(16.dp)
                            )
                    ) {
                        VideoSurfaceWithOverlay(
                            playbackState = playbackState,
                            castState = castState,
                            exoPlayerProvider = exoPlayerProvider,
                            accent = accent,
                            showBackArrowInOverlay = false,
                            onBackOrExitFullscreen = onBackWithoutBackground,
                            onToggleControls = onToggleControls,
                            onTogglePlayPause = onTogglePlayPause,
                            onSeekTo = onSeekTo,
                            onSeekBy = onSeekBy,
                            onToggleFullscreen = onToggleFullscreen,
                            onOpenCast = { showCastDialog = true },
                            onOpenSubtitles = { showSubtitlesDialog = true },
                            onOpenSpeedMenu = { showSpeedMenu = true },
                            onPlayInBackground = onPlayInBackground,
                            onOpenMoreMenu = { showMoreMenu = true },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                playbackState.errorMessage?.let { err ->
                    item {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = err,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                // Core Control Panel (Volume, Speed, Subtitles, Cast to TV, Play in Background)
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                                RoundedCornerShape(16.dp)
                            )
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Seek & time readout
                            val effectiveDur = playbackState.durationMs.coerceAtLeast(1L)
                            val sliderFraction = (playbackState.positionMs.toFloat() / effectiveDur.toFloat()).coerceIn(0f, 1f)
                            Slider(
                                value = sliderFraction,
                                onValueChange = { frac ->
                                    onInteractionKeepAlive()
                                    if (playbackState.durationMs > 0L) {
                                        onSeekTo((frac * playbackState.durationMs).toLong())
                                    }
                                },
                                enabled = currentVideo != null,
                                colors = SliderDefaults.colors(
                                    thumbColor = accent,
                                    activeTrackColor = accent
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("video_player_slider")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = formatVideoDuration(playbackState.positionMs),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("video_player_current_time")
                                )
                                Text(
                                    text = "${playbackState.playbackSpeed}x",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent
                                )
                                Text(
                                    text = formatVideoDuration(playbackState.durationMs),
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("video_player_duration")
                                )
                            }

                            // Transport Row (-10s, Play/Pause, +10s, Fullscreen)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { onSeekBy(-10_000L) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("video_player_rewind_10")
                                ) {
                                    Icon(Icons.Default.Replay10, contentDescription = "Seek backward 10 seconds")
                                }

                                IconButton(
                                    onClick = onTogglePlayPause,
                                    enabled = currentVideo != null,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                        .testTag("video_player_play_pause")
                                ) {
                                    Icon(
                                        imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                                        tint = Color.White,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { onSeekBy(10_000L) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("video_player_forward_10")
                                ) {
                                    Icon(Icons.Default.Forward10, contentDescription = "Seek forward 10 seconds")
                                }

                                IconButton(
                                    onClick = onToggleFullscreen,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("video_player_fullscreen_button")
                                ) {
                                    Icon(
                                        imageVector = if (playbackState.isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                        contentDescription = "Full-screen mode"
                                    )
                                }
                            }

                            // Volume slider row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = onToggleMute,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("video_player_mute_button")
                                ) {
                                    Icon(
                                        imageVector = if (playbackState.isMuted || playbackState.volume == 0f) {
                                            Icons.AutoMirrored.Filled.VolumeOff
                                        } else {
                                            Icons.AutoMirrored.Filled.VolumeUp
                                        },
                                        contentDescription = "Volume / Mute",
                                        tint = if (playbackState.isMuted) MaterialTheme.colorScheme.error else accent
                                    )
                                }
                                Slider(
                                    value = if (playbackState.isMuted) 0f else playbackState.volume,
                                    onValueChange = onVolumeChange,
                                    colors = SliderDefaults.colors(
                                        thumbColor = accent,
                                        activeTrackColor = accent
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("video_player_volume_slider")
                                )
                                Text(
                                    text = if (playbackState.isMuted) "Muted" else "${(playbackState.volume * 100).toInt()}%",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(44.dp)
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

                            // Action Chips Row: Speed, Subtitles, Cast to TV
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    OutlinedButton(
                                        onClick = { showSpeedMenu = true },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("video_player_speed_button")
                                    ) {
                                        Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("${playbackState.playbackSpeed}x", fontSize = 12.sp, maxLines = 1)
                                    }
                                    DropdownMenu(
                                        expanded = showSpeedMenu,
                                        onDismissRequest = { showSpeedMenu = false }
                                    ) {
                                        listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = "${spd}x",
                                                        fontWeight = if (playbackState.playbackSpeed == spd) FontWeight.Bold else FontWeight.Normal,
                                                        color = if (playbackState.playbackSpeed == spd) accent else MaterialTheme.colorScheme.onSurface
                                                    )
                                                },
                                                onClick = {
                                                    onSpeedChange(spd)
                                                    showSpeedMenu = false
                                                }
                                            )
                                        }
                                    }
                                }

                                OutlinedButton(
                                    onClick = { showSubtitlesDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("video_player_subtitles_button")
                                ) {
                                    Icon(Icons.Default.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Subtitles", fontSize = 12.sp, maxLines = 1)
                                }

                                OutlinedButton(
                                    onClick = { showCastDialog = true },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("video_player_cast_button")
                                ) {
                                    Icon(
                                        imageVector = if (castState.isCasting) Icons.Default.CastConnected else Icons.Default.Cast,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.video_cast_to_tv), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }

                            // Special Explicit Button: "Play in Background"
                            Button(
                                onClick = onPlayInBackground,
                                enabled = currentVideo != null,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = accent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("video_player_background_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Headphones,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.video_play_in_background),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // Up Next Queue (within current category; zero Search UI)
                if (playbackState.queue.isNotEmpty()) {
                    item {
                        Text(
                            text = "Up Next (${playbackState.queue.size})",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    items(playbackState.queue, key = { it.normalizedPath }) { item ->
                        val isCurrent = item.normalizedPath == currentVideo?.normalizedPath
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isCurrent) {
                                    accent.copy(alpha = if (isDark) 0.16f else 0.10f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectQueueVideo(item) }
                                .testTag("video_queue_item_${item.name}")
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                VideoThumbnailImage(
                                    video = item,
                                    contentDescription = item.title,
                                    modifier = Modifier
                                        .size(width = 76.dp, height = 46.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        fontSize = 13.sp,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.formattedDuration} • ${item.formattedSize}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (isCurrent) {
                                    GlassmorphicBadge(
                                        text = if (playbackState.isPlaying) "Playing" else "Loaded",
                                        badgeColor = accent
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSubtitlesDialog) {
        SubtitlesPickerDialog(
            tracks = playbackState.subtitleTracks,
            selectedTrackId = playbackState.selectedSubtitleTrackId,
            onSelectTrack = onSelectSubtitle,
            onDismiss = { showSubtitlesDialog = false }
        )
    }

    if (showCastDialog) {
        CastDevicePickerDialog(
            castState = castState,
            currentVideo = currentVideo,
            onStartDiscovery = onStartCastDiscovery,
            onStopDiscovery = onStopCastDiscovery,
            onRefreshDevices = onRefreshCastDevices,
            onSelectDevice = { dev ->
                if (currentVideo != null) {
                    onSelectCastDevice(dev)
                }
            },
            onToggleCastPlayPause = onToggleCastPlayPause,
            onSeekCast = onSeekCast,
            onDisconnect = onDisconnectCast,
            onDismiss = { showCastDialog = false }
        )
    }

    if (showDetailsDialog && currentVideo != null) {
        VideoDetailsDialog(
            video = currentVideo,
            onDismiss = { showDetailsDialog = false }
        )
    }
}

@Composable
private fun VideoSurfaceWithOverlay(
    playbackState: VideoPlaybackState,
    castState: VideoCastState,
    exoPlayerProvider: () -> ExoPlayer?,
    accent: Color,
    showBackArrowInOverlay: Boolean,
    onBackOrExitFullscreen: () -> Unit,
    onToggleControls: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenCast: () -> Unit,
    onOpenSubtitles: () -> Unit,
    onOpenSpeedMenu: () -> Unit,
    onPlayInBackground: () -> Unit,
    onOpenMoreMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val player = remember(playbackState.currentVideo?.normalizedPath) { exoPlayerProvider() }
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .background(Color.Black)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onToggleControls
            )
            .testTag("video_surface_tap_area"),
        contentAlignment = Alignment.Center
    ) {
        if (castState.isCasting && castState.connectedDevice != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CastConnected,
                    contentDescription = "Casting to TV",
                    tint = accent,
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = "Casting to ${castState.connectedDevice.name}",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                playbackState.currentVideo?.let {
                    Text(
                        text = it.title,
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else if (player != null && playbackState.currentVideo != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        this.player = player
                        useController = false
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
        } else {
            Icon(
                imageVector = Icons.Default.VideoLibrary,
                contentDescription = "No video selected",
                tint = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.size(48.dp)
            )
        }

        if (playbackState.isBuffering) {
            CircularProgressIndicator(
                color = accent,
                modifier = Modifier.size(36.dp)
            )
        }

        // Auto-hiding overlay controls inside the surface
        AnimatedVisibility(
            visible = playbackState.controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.55f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.72f)
                            )
                        )
                    )
                    .padding(8.dp)
                    .testTag("video_overlay_controls")
            ) {
                // Top Overlay Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showBackArrowInOverlay) {
                        IconButton(
                            onClick = onBackOrExitFullscreen,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Exit full-screen",
                                tint = Color.White
                            )
                        }
                        Text(
                            text = playbackState.currentVideo?.title.orEmpty(),
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    IconButton(
                        onClick = onOpenCast,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (castState.isCasting) Icons.Default.CastConnected else Icons.Default.Cast,
                            contentDescription = "Cast to TV",
                            tint = if (castState.isCasting) accent else Color.White
                        )
                    }
                    IconButton(
                        onClick = onOpenSubtitles,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Subtitles,
                            contentDescription = "Subtitles",
                            tint = Color.White
                        )
                    }
                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (playbackState.isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            contentDescription = "Toggle full-screen",
                            tint = Color.White
                        )
                    }
                }

                // Center Play/Pause + Seek
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onSeekBy(-10_000L) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Replay10, contentDescription = "Rewind 10s", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Icon(
                            imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play or Pause",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    IconButton(
                        onClick = { onSeekBy(10_000L) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Forward10, contentDescription = "Forward 10s", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                }

                // Bottom overlay bar in Full-screen mode
                if (showBackArrowInOverlay) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 8.dp)
                    ) {
                        val dur = playbackState.durationMs.coerceAtLeast(1L)
                        Slider(
                            value = (playbackState.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
                            onValueChange = { onSeekTo((it * dur).toLong()) },
                            colors = SliderDefaults.colors(
                                thumbColor = accent,
                                activeTrackColor = accent,
                                inactiveTrackColor = Color.White.copy(alpha = 0.35f)
                            )
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${formatVideoDuration(playbackState.positionMs)} / ${formatVideoDuration(playbackState.durationMs)}",
                                color = Color.White,
                                fontSize = 12.sp
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = onOpenSpeedMenu, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.Speed, contentDescription = "Playback speed", tint = Color.White)
                                }
                                IconButton(onClick = onPlayInBackground, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.Headphones, contentDescription = "Play in Background", tint = Color.White)
                                }
                                IconButton(onClick = onOpenMoreMenu, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "More options", tint = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerMoreOptionsMenu(
    expanded: Boolean,
    currentVideo: VideoItem?,
    onDismiss: () -> Unit,
    onStartFromBeginning: () -> Unit,
    onOpenSubtitles: () -> Unit,
    onOpenSpeed: () -> Unit,
    onOpenCast: () -> Unit,
    onAssignCategory: (VideoCategory) -> Unit,
    onShare: () -> Unit,
    onShowDetails: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.video_start_from_beginning)) },
            onClick = {
                onDismiss()
                onStartFromBeginning()
            }
        )
        DropdownMenuItem(
            text = { Text("Playback Speed") },
            onClick = {
                onDismiss()
                onOpenSpeed()
            }
        )
        DropdownMenuItem(
            text = { Text("Subtitles") },
            onClick = {
                onDismiss()
                onOpenSubtitles()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.video_cast_to_tv)) },
            onClick = {
                onDismiss()
                onOpenCast()
            }
        )
        if (currentVideo != null) {
            HorizontalDivider()
            VideoCategory.entries.filter { it != currentVideo.category }.forEach { target ->
                val label = when (target) {
                    VideoCategory.FILMS -> "Add to Films"
                    VideoCategory.VIDEOS -> if (currentVideo.category == VideoCategory.FILMS) "Remove from Films" else "Move to Videos"
                    VideoCategory.SHORTS -> "Move to Shorts"
                }
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        onDismiss()
                        onAssignCategory(target)
                    }
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Share") },
                onClick = {
                    onDismiss()
                    onShare()
                }
            )
            DropdownMenuItem(
                text = { Text("Details") },
                onClick = {
                    onDismiss()
                    onShowDetails()
                }
            )
        }
    }
}
