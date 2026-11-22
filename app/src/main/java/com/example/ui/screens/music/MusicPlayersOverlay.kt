package com.example.ui.screens.music

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.example.data.music.MusicRepeatMode
import com.example.data.music.MusicTrack
import com.example.data.music.MusicUiState
import com.example.util.ShareActionResult
import com.example.util.ShareHelper

@Composable
fun MusicMiniPlayer(
    state: MusicUiState,
    onOpenFullPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = state.currentTrack ?: return

    val prefs = com.example.util.LocalAppPreferences.current
    val surfaceAlpha = if (prefs.frostedGlassEnabled) 0.90f else 0.98f

    Surface(
        color = MusicPalette.SurfaceDark.copy(alpha = surfaceAlpha),
        tonalElevation = 8.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MusicPalette.BorderSubtle.copy(alpha = 0.55f))
            .clickable(onClick = onOpenFullPlayer)
            .testTag("music_mini_player")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            LinearProgressIndicator(
                progress = { state.progressFraction },
                color = MusicPalette.RedAccent,
                trackColor = MusicPalette.BorderSubtle,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MusicArtworkImage(
                    artworkPath = track.artworkCachePath,
                    contentDescription = track.title,
                    size = 44.dp,
                    cornerRadius = 10.dp,
                    isPlayingPulse = state.isPlaying && state.settings.playbackAnimationsEnabled,
                    useMinimalIconFallback = true
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        color = MusicPalette.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        color = MusicPalette.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("mini_player_play_pause")
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                        tint = MusicPalette.TextPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                IconButton(
                    onClick = onSkipNext,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("mini_player_next")
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = "Next Track",
                        tint = MusicPalette.RedAccent,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullScreenMusicPlayer(
    state: MusicUiState,
    onCollapse: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
    onJumpToQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onClearQueue: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val track = state.currentTrack
    val context = LocalContext.current
    var showLyrics by remember(track?.path) { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        onCollapse()
    }

    if (track == null) {
        onCollapse()
        return
    }

    val hasLyrics = !track.lyricsText.isNullOrBlank()
    val lyricsSupported = state.settings.lyricsDisplayEnabled

    Surface(
        color = MusicPalette.Background,
        modifier = modifier
            .fillMaxSize()
            .testTag("full_screen_music_player")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MusicPalette.RedAccent.copy(alpha = 0.18f),
                            MusicPalette.Background,
                            MusicPalette.Background
                        )
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onCollapse,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("full_player_collapse")
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Collapse Player",
                            tint = MusicPalette.TextPrimary,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "NOW PLAYING",
                            color = MusicPalette.RedAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.9.sp
                        )
                        Text(
                            text = state.bluetoothStatus.activeOutputLabel,
                            color = MusicPalette.TextSecondary,
                            fontSize = 11.sp
                        )
                    }

                    if (lyricsSupported && hasLyrics) {
                        IconButton(
                            onClick = { showLyrics = !showLyrics },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("full_player_lyrics_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lyrics,
                                contentDescription = "Lyrics",
                                tint = if (showLyrics) MusicPalette.RedAccent else MusicPalette.TextPrimary
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                when (val res = ShareHelper.shareFiles(context, listOf(track.toFileItem()))) {
                                    is ShareActionResult.Launched -> onShowMessage(res.message)
                                    is ShareActionResult.Failure -> onShowMessage(res.error)
                                }
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share Track",
                                tint = MusicPalette.TextPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Artwork or Lyrics Stage
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    val artSize = min(maxWidth, maxHeight) * 0.88f

                    AnimatedContent(
                        targetState = showLyrics && lyricsSupported && hasLyrics,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "player_stage"
                    ) { displayingLyrics ->
                        if (displayingLyrics) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(MusicPalette.SurfaceDark)
                                    .border(1.dp, MusicPalette.BorderSubtle, RoundedCornerShape(20.dp))
                                    .padding(16.dp)
                            ) {
                                Text(
                                    text = track.lyricsText.orEmpty(),
                                    color = MusicPalette.TextPrimary,
                                    fontSize = 15.sp,
                                    lineHeight = 24.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                )
                            }
                        } else {
                            MusicArtworkImage(
                                artworkPath = track.artworkCachePath,
                                contentDescription = "${track.title} Cover Art",
                                size = artSize,
                                cornerRadius = 24.dp,
                                isPlayingPulse = state.isPlaying && state.settings.playbackAnimationsEnabled
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Song Title, Artist & Favorite Heart
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            color = MusicPalette.TextPrimary,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("full_player_title")
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = buildString {
                                append(track.artist)
                                if (track.album.isNotBlank() && track.album != "Unknown Album") {
                                    append(" • ")
                                    append(track.album)
                                }
                            },
                            color = MusicPalette.TextSecondary,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = { onToggleFavorite(track) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("full_player_favorite_button")
                    ) {
                        Icon(
                            imageVector = if (track.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = if (track.isFavorite) "Remove Favorite" else "Add Favorite",
                            tint = if (track.isFavorite) MusicPalette.RedAccent else MusicPalette.TextSecondary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Progress Slider + Time Indicators
                Slider(
                    value = state.progressFraction,
                    onValueChange = { frac ->
                        if (state.durationMs > 0L) {
                            onSeekTo((frac * state.durationMs).toLong())
                        }
                    },
                    enabled = state.durationMs > 0L,
                    colors = SliderDefaults.colors(
                        thumbColor = MusicPalette.RedAccent,
                        activeTrackColor = MusicPalette.RedAccent,
                        inactiveTrackColor = MusicPalette.SurfaceElevated,
                        disabledThumbColor = MusicPalette.TextMuted,
                        disabledActiveTrackColor = MusicPalette.TextMuted,
                        disabledInactiveTrackColor = MusicPalette.SurfaceElevated
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("full_player_progress_slider")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatMusicDuration(state.positionMs),
                        color = MusicPalette.TextSecondary,
                        fontSize = 12.sp
                    )
                    Text(
                        text = formatMusicDuration(state.durationMs),
                        color = MusicPalette.TextSecondary,
                        fontSize = 12.sp
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Primary Playback Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onToggleShuffle,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("full_player_shuffle_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (state.isShuffleEnabled) MusicPalette.RedAccent else MusicPalette.TextSecondary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    IconButton(
                        onClick = onSkipPrevious,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("full_player_previous_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = "Previous",
                            tint = MusicPalette.TextPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(70.dp)
                            .clip(CircleShape)
                            .background(MusicPalette.RedAccent)
                            .clickable(onClick = onTogglePlayPause)
                            .testTag("full_player_play_pause_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pause" else "Play",
                            tint = MusicPalette.OnAccent,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    IconButton(
                        onClick = onSkipNext,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("full_player_next_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "Next",
                            tint = MusicPalette.TextPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    IconButton(
                        onClick = onCycleRepeat,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("full_player_repeat_button")
                    ) {
                        Icon(
                            imageVector = if (state.repeatMode == MusicRepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                            contentDescription = state.repeatMode.label,
                            tint = if (state.repeatMode == MusicRepeatMode.OFF) MusicPalette.TextSecondary else MusicPalette.RedAccent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Bottom Utility Strip: Queue, Sleep Timer indicator, Lyrics / Share
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MusicPalette.SurfaceDark)
                        .border(1.dp, MusicPalette.BorderSubtle, RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { showQueueSheet = true },
                        modifier = Modifier.testTag("full_player_queue_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = "Playback Queue",
                            tint = MusicPalette.RedAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Queue (${state.queue.size})", color = MusicPalette.TextPrimary, fontSize = 12.sp)
                    }

                    state.sleepTimerRemainingSec?.let { rem ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Bedtime, contentDescription = "Sleep Timer", tint = MusicPalette.RedAccent, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "%d:%02d".format(rem / 60, rem % 60),
                                color = MusicPalette.RedAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (lyricsSupported && hasLyrics) {
                        TextButton(onClick = { showLyrics = !showLyrics }) {
                            Icon(
                                Icons.Default.Lyrics,
                                contentDescription = "Toggle Lyrics",
                                tint = if (showLyrics) MusicPalette.RedAccent else MusicPalette.TextSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (showLyrics) "Art" else "Lyrics",
                                color = MusicPalette.TextPrimary,
                                fontSize = 12.sp
                            )
                        }
                    } else {
                        TextButton(onClick = {
                            when (val res = ShareHelper.shareFiles(context, listOf(track.toFileItem()))) {
                                is ShareActionResult.Launched -> onShowMessage(res.message)
                                is ShareActionResult.Failure -> onShowMessage(res.error)
                            }
                        }) {
                            Icon(Icons.Default.Share, contentDescription = "Share", tint = MusicPalette.TextSecondary, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share", color = MusicPalette.TextPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }

    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            containerColor = MusicPalette.SurfaceOpaque,
            contentColor = MusicPalette.TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Playback Queue", color = MusicPalette.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("${state.queue.size} songs", color = MusicPalette.TextSecondary, fontSize = 12.sp)
                    }
                    if (state.queue.isNotEmpty()) {
                        TextButton(onClick = {
                            onClearQueue()
                            showQueueSheet = false
                        }) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = MusicPalette.RedAccent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Clear", color = MusicPalette.RedAccent, fontSize = 13.sp)
                        }
                    }
                }

                HorizontalDivider(color = MusicPalette.BorderSubtle, modifier = Modifier.padding(vertical = 8.dp))

                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(state.queue, key = { idx, item -> "${item.path}_$idx" }) { idx, qTrack ->
                        val isCurrent = idx == state.currentQueueIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isCurrent) MusicPalette.RedAccentSoft else MusicPalette.SurfaceElevated)
                                .border(
                                    1.dp,
                                    if (isCurrent) MusicPalette.RedAccent else MusicPalette.BorderSubtle,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { onJumpToQueueIndex(idx) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicArtworkImage(
                                artworkPath = qTrack.artworkCachePath,
                                contentDescription = qTrack.title,
                                size = 40.dp,
                                cornerRadius = 8.dp,
                                useMinimalIconFallback = true
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = qTrack.title,
                                    color = if (isCurrent) MusicPalette.RedAccent else MusicPalette.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = qTrack.artist,
                                    color = MusicPalette.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (idx > 0) {
                                IconButton(onClick = { onMoveQueueItem(idx, idx - 1) }, modifier = Modifier.size(40.dp)) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move Up", tint = MusicPalette.TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (idx < state.queue.lastIndex) {
                                IconButton(onClick = { onMoveQueueItem(idx, idx + 1) }, modifier = Modifier.size(40.dp)) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move Down", tint = MusicPalette.TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                            IconButton(onClick = { onRemoveFromQueue(idx) }, modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Remove", tint = MusicPalette.TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
