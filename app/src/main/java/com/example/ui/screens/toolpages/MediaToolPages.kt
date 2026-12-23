package com.example.ui.screens.toolpages

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.FileItem
import com.example.data.processing.AudioMetadataInfo
import com.example.data.processing.ImageMetadataInfo
import com.example.data.processing.MediaProcessingEngine
import com.example.data.processing.ToolResult
import com.example.data.processing.VideoMetadataInfo
import com.example.ui.components.GlassmorphicLabel
import com.example.ui.components.ToolOutputBanner
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import com.example.util.ShareActionResult
import com.example.util.ShareHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private fun formatDurationMs(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSec = ms / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%02d:%02d".format(mins, secs)
}

private fun buildMediaItem(file: FileItem): MediaItem? {
    val f = File(file.path)
    return when {
        f.exists() && f.isFile -> MediaItem.fromUri(Uri.fromFile(f))
        !file.contentUriString.isNullOrBlank() -> MediaItem.fromUri(Uri.parse(file.contentUriString))
        else -> null
    }
}

// 1. VIDEO PLAYER PAGE
@Composable
fun VideoPlayerPage(
    videoFile: FileItem?,
    allVideos: List<FileItem>,
    onInspectVideo: (suspend (FileItem) -> ToolResult<VideoMetadataInfo>)? = null,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val unifiedShareHandler = com.example.ui.components.LocalUnifiedShareHandler.current
    val mediaEngine = remember { MediaProcessingEngine() }
    val realVideos = remember(allVideos) { allVideos.filter { !it.isDirectory } }
    var currentVideo by remember(videoFile, realVideos) {
        mutableStateOf(videoFile ?: realVideos.firstOrNull())
    }

    var isPlaying by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var videoInfo by remember { mutableStateOf<VideoMetadataInfo?>(null) }

    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    val exoPlayer = remember {
        runCatching { ExoPlayer.Builder(context).build() }.getOrNull()
    }

    DisposableEffect(exoPlayer) {
        val player = exoPlayer ?: return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                isPlaying = false
                onShowMessage("Unable to play video: ${error.errorCodeName}")
            }
        }
        player.addListener(listener)
        onDispose {
            runCatching { player.removeListener(listener) }
            runCatching { player.release() }
        }
    }

    LaunchedEffect(currentVideo, exoPlayer) {
        videoInfo = null
        currentPosMs = 0L
        durationMs = 0L
        val target = currentVideo ?: return@LaunchedEffect
        val item = runCatching { buildMediaItem(target) }.getOrNull()
        if (item != null) {
            runCatching {
                exoPlayer?.setMediaItem(item)
                exoPlayer?.prepare()
                exoPlayer?.setPlaybackSpeed(playbackSpeed)
            }.onFailure { onShowMessage("Unable to open video: ${it.localizedMessage ?: "unknown error"}") }
        }
        val infoRes = runCatching {
            if (onInspectVideo != null) {
                onInspectVideo(target)
            } else {
                mediaEngine.inspectVideo(File(target.path))
            }
        }.getOrNull()
        if (infoRes is ToolResult.Success) {
            videoInfo = infoRes.data
            if (infoRes.data.durationMs > 0L) durationMs = infoRes.data.durationMs
        }
    }

    LaunchedEffect(isPlaying, currentVideo, exoPlayer) {
        val player = exoPlayer ?: return@LaunchedEffect
        currentPosMs = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
        val initialDur = runCatching { player.duration }.getOrDefault(0L)
        if (initialDur > 0L) durationMs = initialDur
        while (isPlaying) {
            currentPosMs = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
            val d = runCatching { player.duration }.getOrDefault(0L)
            if (d > 0L) durationMs = d
            delay(300)
        }
    }

    ToolPageLayout(
        title = stringResource(R.string.media_video_player_title),
        subtitle = currentVideo?.name ?: stringResource(R.string.media_no_video_selected),
        icon = Icons.Default.VideoLibrary,
        iconBg = Color(0xFF8B5CF6),
        onBack = onBack,
        actions = {
            currentVideo?.let { vid ->
                IconButton(onClick = {
                    if (unifiedShareHandler != null) {
                        unifiedShareHandler(listOf(vid))
                    } else {
                        when (val res = ShareHelper.shareFiles(context, listOf(vid))) {
                            is ShareActionResult.Launched -> onShowMessage(res.message)
                            is ShareActionResult.Failure -> onShowMessage(res.error)
                        }
                    }
                }) {
                    Icon(Icons.Default.Share, contentDescription = stringResource(R.string.media_share_video_desc), tint = primaryAccent)
                }
            }
        },
        modifier = modifier
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black)
                        .border(1.dp, primaryAccent.copy(alpha = 0.4f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (currentVideo != null) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    player = exoPlayer
                                    useController = true
                                }
                            },
                            update = { pv -> pv.player = exoPlayer },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(stringResource(R.string.media_no_videos_indexed), color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
                    }
                }
            }

            videoInfo?.let { meta ->
                item {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (meta.width > 0) "${meta.width}×${meta.height} • ${meta.mimeType}" else meta.mimeType,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${if (meta.bitrateBps > 0) "${meta.bitrateBps / 1000} kbps • " else ""}${formatDurationMs(durationMs)}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        val sliderFraction = if (durationMs > 0L) (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                        Slider(
                            value = sliderFraction,
                            onValueChange = { frac ->
                                if (durationMs > 0L) {
                                    exoPlayer?.let { p -> runCatching { p.seekTo((frac * durationMs).toLong()) } }
                                }
                            },
                            enabled = currentVideo != null && durationMs > 0L,
                            modifier = Modifier.fillMaxWidth(),
                            colors = SliderDefaults.colors(thumbColor = primaryAccent, activeTrackColor = primaryAccent)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(formatDurationMs(currentPosMs), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatDurationMs(durationMs), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { exoPlayer?.let { p -> runCatching { p.seekTo((p.currentPosition - 10_000L).coerceAtLeast(0L)) } } }) {
                                Icon(Icons.Default.Replay10, contentDescription = stringResource(R.string.media_rewind_10s_desc))
                            }
                            IconButton(onClick = {
                                val idx = realVideos.indexOfFirst { it.path == currentVideo?.path }
                                if (idx > 0) currentVideo = realVideos[idx - 1]
                            }) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.media_prev_video_desc))
                            }
                            IconButton(
                                onClick = {
                                    exoPlayer?.let { p -> runCatching { if (p.isPlaying) p.pause() else p.play() } }
                                },
                                enabled = currentVideo != null,
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(primaryAccent)
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = stringResource(R.string.common_play_pause),
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            IconButton(onClick = {
                                val idx = realVideos.indexOfFirst { it.path == currentVideo?.path }
                                if (idx >= 0 && idx < realVideos.size - 1) currentVideo = realVideos[idx + 1]
                            }) {
                                Icon(Icons.Default.SkipNext, contentDescription = stringResource(R.string.media_next_video_desc))
                            }
                            IconButton(onClick = { exoPlayer?.let { p -> runCatching { p.seekTo(p.currentPosition + 10_000L) } } }) {
                                Icon(Icons.Default.FastForward, contentDescription = stringResource(R.string.media_forward_10s_desc))
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(16.dp), tint = primaryAccent)
                    Text(stringResource(R.string.common_speed_label), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                        GlassmorphicLabel(
                            text = stringResource(R.string.common_speed_fmt, speed.toString()),
                            isSelected = playbackSpeed == speed,
                            accentColor = primaryAccent,
                            shape = RoundedCornerShape(8.dp),
                            fontSize = 11.sp,
                            horizontalPadding = 8.dp,
                            verticalPadding = 4.dp,
                            onClick = {
                                playbackSpeed = speed
                                exoPlayer?.let { p -> runCatching { p.setPlaybackSpeed(speed) } }
                            }
                        )
                    }
                }
            }

            item {
                Text(stringResource(R.string.media_playlist_videos_fmt, realVideos.size), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }

            if (realVideos.isEmpty()) {
                item {
                    Text(stringResource(R.string.media_no_videos_detected), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                items(realVideos, key = { it.path }) { vid ->
                    val isSelected = vid.path == currentVideo?.path
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) primaryAccent.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                currentVideo = vid
                                exoPlayer?.let { p -> runCatching { p.playWhenReady = true } }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = if (isSelected) primaryAccent else Color.Gray)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(vid.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(vid.formattedSize, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (isSelected) {
                                Text(stringResource(if (isPlaying) R.string.status_playing else R.string.status_loaded), fontSize = 11.sp, color = primaryAccent, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

// 2. MUSIC PLAYER PAGE
@Composable
fun MusicPlayerPage(
    audioFile: FileItem?,
    allTracks: List<FileItem>,
    onInspectAudio: (suspend (FileItem) -> ToolResult<AudioMetadataInfo>)? = null,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val unifiedShareHandler = com.example.ui.components.LocalUnifiedShareHandler.current
    val mediaEngine = remember { MediaProcessingEngine() }
    val realTracks = remember(allTracks) { allTracks.filter { !it.isDirectory } }
    var currentTrack by remember(audioFile, realTracks) {
        mutableStateOf(audioFile ?: realTracks.firstOrNull())
    }
    var isPlaying by remember { mutableStateOf(false) }
    var isShuffle by remember { mutableStateOf(false) }
    var isRepeat by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var audioInfo by remember { mutableStateOf<AudioMetadataInfo?>(null) }

    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val exoPlayer = remember {
        runCatching { ExoPlayer.Builder(context).build() }.getOrNull()
    }

    DisposableEffect(exoPlayer) {
        val player = exoPlayer ?: return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                isPlaying = false
                onShowMessage("Unable to play audio: ${error.errorCodeName}")
            }
        }
        player.addListener(listener)
        onDispose {
            runCatching { player.removeListener(listener) }
            runCatching { player.release() }
        }
    }

    LaunchedEffect(currentTrack, exoPlayer) {
        audioInfo = null
        currentPosMs = 0L
        durationMs = 0L
        val track = currentTrack ?: return@LaunchedEffect
        val item = runCatching { buildMediaItem(track) }.getOrNull()
        if (item != null) {
            runCatching {
                exoPlayer?.setMediaItem(item)
                exoPlayer?.prepare()
            }.onFailure { onShowMessage("Unable to open track: ${it.localizedMessage ?: "unknown error"}") }
        }
        val infoRes = runCatching {
            if (onInspectAudio != null) {
                onInspectAudio(track)
            } else {
                mediaEngine.inspectAudio(File(track.path))
            }
        }.getOrNull()
        if (infoRes is ToolResult.Success) {
            audioInfo = infoRes.data
            if (infoRes.data.durationMs > 0L) durationMs = infoRes.data.durationMs
        }
    }

    LaunchedEffect(isPlaying, currentTrack, exoPlayer) {
        val player = exoPlayer ?: return@LaunchedEffect
        currentPosMs = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
        val initialDur = runCatching { player.duration }.getOrDefault(0L)
        if (initialDur > 0L) durationMs = initialDur
        while (isPlaying) {
            currentPosMs = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
            val d = runCatching { player.duration }.getOrDefault(0L)
            if (d > 0L) durationMs = d
            delay(300)
        }
    }

    ToolPageLayout(
        title = stringResource(R.string.media_music_player_title),
        subtitle = audioInfo?.title ?: currentTrack?.name ?: stringResource(R.string.media_no_audio_tracks),
        icon = Icons.Default.MusicNote,
        iconBg = Color(0xFFEC4899),
        onBack = onBack,
        actions = {
            currentTrack?.let { trk ->
                IconButton(onClick = {
                    if (unifiedShareHandler != null) {
                        unifiedShareHandler(listOf(trk))
                    } else {
                        when (val res = ShareHelper.shareFiles(context, listOf(trk))) {
                            is ShareActionResult.Launched -> onShowMessage(res.message)
                            is ShareActionResult.Failure -> onShowMessage(res.error)
                        }
                    }
                }) {
                    Icon(Icons.Default.Share, contentDescription = stringResource(R.string.media_share_audio_desc), tint = primaryAccent)
                }
            }
        },
        modifier = modifier
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF1E1B4B), Color(0xFF312E81), Color(0xFF0F172A))
                            )
                        )
                        .border(1.dp, primaryAccent.copy(alpha = 0.3f), RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(primaryAccent.copy(alpha = 0.2f))
                                .border(2.dp, primaryAccent, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = primaryAccent,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = audioInfo?.title ?: currentTrack?.name ?: stringResource(R.string.media_no_audio_loaded),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = audioInfo?.let { info ->
                            val kbps = if (info.bitrateBps > 0) "${info.bitrateBps / 1000} kbps • " else ""
                            "${info.artist} • $kbps${info.mimeType}"
                        } ?: currentTrack?.formattedSize.orEmpty()
                        Text(
                            text = sub,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.75f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        val sliderFraction = if (durationMs > 0L) (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                        Slider(
                            value = sliderFraction,
                            onValueChange = { frac ->
                                if (durationMs > 0L) exoPlayer?.let { p -> runCatching { p.seekTo((frac * durationMs).toLong()) } }
                            },
                            enabled = currentTrack != null && durationMs > 0L,
                            modifier = Modifier.fillMaxWidth(),
                            colors = SliderDefaults.colors(thumbColor = primaryAccent, activeTrackColor = primaryAccent)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(formatDurationMs(currentPosMs), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatDurationMs(durationMs), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                isShuffle = !isShuffle
                                exoPlayer?.let { p -> runCatching { p.shuffleModeEnabled = isShuffle } }
                            }) {
                                Icon(Icons.Default.Shuffle, contentDescription = stringResource(R.string.media_shuffle_desc), tint = if (isShuffle) primaryAccent else Color.Gray)
                            }
                            IconButton(onClick = {
                                val idx = realTracks.indexOfFirst { it.path == currentTrack?.path }
                                if (idx > 0) currentTrack = realTracks[idx - 1]
                            }) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.common_previous))
                            }
                            IconButton(
                                onClick = {
                                    exoPlayer?.let { p -> runCatching { if (p.isPlaying) p.pause() else p.play() } }
                                },
                                enabled = currentTrack != null,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(primaryAccent)
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = stringResource(R.string.common_play_pause),
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            IconButton(onClick = {
                                val idx = realTracks.indexOfFirst { it.path == currentTrack?.path }
                                if (isShuffle && realTracks.size > 1) {
                                    currentTrack = realTracks.filter { it.path != currentTrack?.path }.random()
                                } else if (idx >= 0 && idx < realTracks.size - 1) {
                                    currentTrack = realTracks[idx + 1]
                                }
                            }) {
                                Icon(Icons.Default.SkipNext, contentDescription = stringResource(R.string.action_next))
                            }
                            IconButton(onClick = {
                                isRepeat = !isRepeat
                                exoPlayer?.let { p -> runCatching { p.repeatMode = if (isRepeat) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF } }
                            }) {
                                Icon(Icons.Default.Repeat, contentDescription = stringResource(R.string.media_repeat_desc), tint = if (isRepeat) primaryAccent else Color.Gray)
                            }
                        }
                    }
                }
            }

            item {
                Text(stringResource(R.string.media_playlist_tracks_fmt, realTracks.size), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }

            if (realTracks.isEmpty()) {
                item {
                    Text(stringResource(R.string.media_no_audio_detected), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                items(realTracks, key = { it.path }) { track ->
                    val isSelected = track.path == currentTrack?.path
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) primaryAccent.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                currentTrack = track
                                exoPlayer?.let { p -> runCatching { p.playWhenReady = true } }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = if (isSelected) primaryAccent else Color.Gray)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(track.formattedSize, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (isSelected) {
                                Text(stringResource(if (isPlaying) R.string.status_now_playing else R.string.status_loaded), fontSize = 11.sp, color = primaryAccent, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

// 3. GALLERY PAGE
@Composable
fun GalleryPage(
    allImages: List<FileItem>,
    onBack: () -> Unit,
    onDelete: (FileItem) -> Unit = {},
    onShare: (FileItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val unifiedShareHandler = com.example.ui.components.LocalUnifiedShareHandler.current
    val mediaEngine = remember { MediaProcessingEngine() }
    val realImages = remember(allImages) { allImages.filter { !it.isDirectory } }
    var filterType by remember { mutableStateOf("All") }

    val filteredImages = remember(realImages, filterType) {
        when (filterType) {
            "Photos" -> realImages.filter { it.path.contains("DCIM", true) || it.path.contains("Camera", true) }
            "Screenshots" -> realImages.filter { it.path.contains("Screenshot", true) || it.name.contains("Screenshot", true) }
            "Edited" -> realImages.filter { it.name.startsWith("Edited_", true) || it.name.startsWith("Scan_", true) }
            else -> realImages
        }
    }

    var selectedImage by remember(filteredImages) { mutableStateOf(filteredImages.firstOrNull()) }
    var imageMeta by remember { mutableStateOf<ImageMetadataInfo?>(null) }
    var rotation by remember { mutableFloatStateOf(0f) }

    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    LaunchedEffect(selectedImage) {
        rotation = 0f
        imageMeta = selectedImage?.let { img ->
            when (val res = mediaEngine.inspectImage(File(img.path))) {
                is ToolResult.Success -> res.data
                is ToolResult.Error -> null
            }
        }
    }

    val filterOptions = listOf(
        "All" to R.string.common_all,
        "Photos" to R.string.gallery_tab_photos,
        "Screenshots" to R.string.media_filter_screenshots,
        "Edited" to R.string.media_filter_edited
    )

    ToolPageLayout(
        title = stringResource(R.string.media_gallery_title),
        subtitle = stringResource(R.string.media_images_indexed_fmt, filteredImages.size),
        icon = Icons.Default.Image,
        iconBg = Color(0xFF10B981),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filterOptions) { (catKey, labelRes) ->
                    GlassmorphicLabel(
                        text = stringResource(labelRes),
                        isSelected = filterType == catKey,
                        accentColor = primaryAccent,
                        shape = RoundedCornerShape(8.dp),
                        fontSize = 11.sp,
                        horizontalPadding = 10.dp,
                        verticalPadding = 4.dp,
                        onClick = { filterType = catKey }
                    )
                }
            }

            selectedImage?.let { img ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF0F172A))
                                .border(1.dp, Color(0xFF10B981).copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = img.contentUriString ?: File(img.path),
                                contentDescription = img.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .rotate(rotation)
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(img.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val dimText = imageMeta?.let { "${it.width} × ${it.height} • " } ?: ""
                        Text("$dimText${img.formattedSize}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row {
                                IconButton(onClick = { rotation = (rotation + 90f) % 360f }) {
                                    Icon(Icons.Default.RotateRight, contentDescription = stringResource(R.string.media_rotate_preview_desc))
                                }
                                IconButton(onClick = {
                                    if (unifiedShareHandler != null) {
                                        unifiedShareHandler(listOf(img))
                                    } else {
                                        onShare(img)
                                    }
                                }) {
                                    Icon(Icons.Default.Share, contentDescription = stringResource(R.string.file_action_share))
                                }
                            }

                            IconButton(onClick = {
                                onDelete(img)
                                selectedImage = filteredImages.firstOrNull { it.path != img.path }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete), tint = Color(0xFFEF4444))
                            }
                        }
                    }
                }
            }

            Text(stringResource(R.string.media_gallery_items_fmt, filteredImages.size), fontSize = 13.sp, fontWeight = FontWeight.Bold)

            if (filteredImages.isEmpty()) {
                val activeFilterLabel = stringResource(
                    filterOptions.firstOrNull { it.first == filterType }?.second ?: R.string.common_all
                )
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.media_no_images_for_filter_fmt, activeFilterLabel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(95.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredImages, key = { it.path }) { item ->
                        val isSel = item.path == selectedImage?.path
                        Box(
                            modifier = Modifier
                                .height(95.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(
                                    if (isSel) 2.dp else 1.dp,
                                    if (isSel) primaryAccent else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable { selectedImage = item }
                        ) {
                            AsyncImage(
                                model = item.contentUriString ?: File(item.path),
                                contentDescription = item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }
}

// 4. VIDEO LECTURE PAGE
data class TimestampedStudyNote(
    val id: String,
    val timestampMs: Long,
    val label: String,
    val text: String
)

@Composable
fun VideoLecturePage(
    videoFile: FileItem?,
    allVideos: List<FileItem> = emptyList(),
    onExportNotes: (suspend (String, String) -> ToolResult<File>)? = null,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val selectableVideos = remember(allVideos, videoFile) {
        (listOfNotNull(videoFile) + allVideos).filter { !it.isDirectory }.distinctBy { it.path }
    }
    var currentVideo by remember(selectableVideos) { mutableStateOf(selectableVideos.firstOrNull()) }

    var speed by remember { mutableFloatStateOf(1.25f) }
    var noteText by remember { mutableStateOf("") }
    val notesList = remember { mutableStateListOf<TimestampedStudyNote>() }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var exportSuccess by remember { mutableStateOf<String?>(null) }
    var exportError by remember { mutableStateOf<String?>(null) }
    var exportedFile by remember { mutableStateOf<File?>(null) }

    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val exoPlayer = remember {
        runCatching { ExoPlayer.Builder(context).build() }.getOrNull()
    }
    var isPlaying by remember { mutableStateOf(false) }

    DisposableEffect(exoPlayer) {
        val player = exoPlayer ?: return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                isPlaying = false
                onShowMessage("Unable to play lecture video: ${error.errorCodeName}")
            }
        }
        player.addListener(listener)
        onDispose {
            runCatching { player.removeListener(listener) }
            runCatching { player.release() }
        }
    }

    LaunchedEffect(currentVideo, exoPlayer) {
        currentVideo?.let { v ->
            runCatching { buildMediaItem(v) }.getOrNull()?.let {
                runCatching {
                    exoPlayer?.setMediaItem(it)
                    exoPlayer?.prepare()
                    exoPlayer?.setPlaybackSpeed(speed)
                }.onFailure { err -> onShowMessage("Unable to load video: ${err.localizedMessage ?: "unknown error"}") }
            }
        }
    }

    LaunchedEffect(isPlaying, currentVideo, exoPlayer) {
        val player = exoPlayer ?: return@LaunchedEffect
        currentPosMs = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
        while (isPlaying) {
            currentPosMs = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
            delay(400)
        }
    }

    ToolPageLayout(
        title = stringResource(R.string.media_video_lecture_title),
        subtitle = currentVideo?.name ?: stringResource(R.string.media_video_lecture_subtitle),
        icon = Icons.Default.Bookmark,
        iconBg = Color(0xFF0284C7),
        onBack = onBack,
        modifier = modifier
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (selectableVideos.size > 1) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(selectableVideos.take(15), key = { it.path }) { v ->
                            GlassmorphicLabel(
                                text = v.name,
                                isSelected = v.path == currentVideo?.path,
                                accentColor = primaryAccent,
                                onClick = { currentVideo = v }
                            )
                        }
                    }
                }
            }

            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black)
                        .border(1.dp, primaryAccent.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (currentVideo != null) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    player = exoPlayer
                                    useController = true
                                }
                            },
                            update = { pv -> pv.player = exoPlayer },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(stringResource(R.string.media_no_video_storage), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.common_speed_label), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { s ->
                        GlassmorphicLabel(
                            text = stringResource(R.string.common_speed_fmt, s.toString()),
                            isSelected = speed == s,
                            accentColor = primaryAccent,
                            shape = RoundedCornerShape(8.dp),
                            fontSize = 11.sp,
                            horizontalPadding = 8.dp,
                            verticalPadding = 4.dp,
                            onClick = {
                                speed = s
                                exoPlayer?.let { p -> runCatching { p.setPlaybackSpeed(s) } }
                            }
                        )
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        placeholder = { Text(stringResource(R.string.media_note_at_hint_fmt, formatDurationMs(currentPosMs)), fontSize = 12.sp) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Button(
                        onClick = {
                            if (noteText.isNotBlank()) {
                                val pos = exoPlayer?.let { p -> runCatching { p.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L) } ?: currentPosMs
                                notesList.add(
                                    TimestampedStudyNote(
                                        id = "n_${System.currentTimeMillis()}",
                                        timestampMs = pos,
                                        label = formatDurationMs(pos),
                                        text = noteText.trim()
                                    )
                                )
                                noteText = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.NoteAdd, contentDescription = stringResource(R.string.media_add_bookmark_desc))
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.media_study_bookmarks_fmt, notesList.size), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    if (notesList.isNotEmpty() && onExportNotes != null) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                val baseName = currentVideo?.let { File(it.path).nameWithoutExtension } ?: "Lecture"
                                val sessionName = currentVideo?.name ?: context.getString(R.string.media_session_fallback)
                                val body = buildString {
                                    appendLine(context.getString(R.string.media_study_notes_header_fmt, sessionName))
                                    appendLine()
                                    notesList.forEach { n -> appendLine("[${n.label}] ${n.text}") }
                                }
                                when (val res = onExportNotes("${baseName}_Notes.txt", body)) {
                                    is ToolResult.Success -> {
                                        exportSuccess = res.message
                                        exportError = null
                                        exportedFile = res.outputFile ?: res.data
                                        onShowMessage(res.message)
                                    }
                                    is ToolResult.Error -> {
                                        exportError = res.message
                                        exportSuccess = null
                                    }
                                }
                            }
                        }) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.media_export_txt), fontSize = 11.sp)
                        }
                    }
                }
            }

            if (exportSuccess != null || exportError != null) {
                item { ToolOutputBanner(exportSuccess, exportError, exportedFile, onShowMessage) }
            }

            if (notesList.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.media_bookmarks_empty_hint),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(notesList, key = { it.id }) { note ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                exoPlayer?.let { p ->
                                    runCatching {
                                        p.seekTo(note.timestampMs)
                                        p.play()
                                    }
                                }
                            }
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Bookmark, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("${note.label} — ${note.text}", fontSize = 13.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
