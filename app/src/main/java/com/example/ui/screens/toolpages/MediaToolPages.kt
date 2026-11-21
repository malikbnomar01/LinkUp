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

    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    val exoPlayer = remember { ExoPlayer.Builder(context).build() }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(currentVideo) {
        videoInfo = null
        currentPosMs = 0L
        durationMs = 0L
        val target = currentVideo ?: return@LaunchedEffect
        val item = buildMediaItem(target)
        if (item != null) {
            exoPlayer.setMediaItem(item)
            exoPlayer.prepare()
            exoPlayer.setPlaybackSpeed(playbackSpeed)
        }
        val infoRes = if (onInspectVideo != null) {
            onInspectVideo(target)
        } else {
            mediaEngine.inspectVideo(File(target.path))
        }
        if (infoRes is ToolResult.Success) {
            videoInfo = infoRes.data
            if (infoRes.data.durationMs > 0L) durationMs = infoRes.data.durationMs
        }
    }

    LaunchedEffect(isPlaying, currentVideo) {
        while (true) {
            currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val d = exoPlayer.duration
            if (d > 0L) durationMs = d
            delay(300)
        }
    }

    ToolPageLayout(
        title = "Video Player",
        subtitle = currentVideo?.name ?: "No video files selected",
        icon = Icons.Default.VideoLibrary,
        iconBg = Color(0xFF8B5CF6),
        onBack = onBack,
        actions = {
            currentVideo?.let { vid ->
                IconButton(onClick = {
                    when (val res = ShareHelper.shareFiles(context, listOf(vid))) {
                        is ShareActionResult.Launched -> onShowMessage(res.message)
                        is ShareActionResult.Failure -> onShowMessage(res.error)
                    }
                }) {
                    Icon(Icons.Default.Share, contentDescription = "Share Video", tint = primaryAccent)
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
                        Text("No video files indexed in storage.", color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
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
                                    exoPlayer.seekTo((frac * durationMs).toLong())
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
                            IconButton(onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) }) {
                                Icon(Icons.Default.Replay10, contentDescription = "Rewind 10s")
                            }
                            IconButton(onClick = {
                                val idx = realVideos.indexOfFirst { it.path == currentVideo?.path }
                                if (idx > 0) currentVideo = realVideos[idx - 1]
                            }) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous Video")
                            }
                            IconButton(
                                onClick = {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                },
                                enabled = currentVideo != null,
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(primaryAccent)
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Play/Pause",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            IconButton(onClick = {
                                val idx = realVideos.indexOfFirst { it.path == currentVideo?.path }
                                if (idx >= 0 && idx < realVideos.size - 1) currentVideo = realVideos[idx + 1]
                            }) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Next Video")
                            }
                            IconButton(onClick = { exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L) }) {
                                Icon(Icons.Default.FastForward, contentDescription = "Forward 10s")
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
                    Text("Speed:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                        GlassmorphicLabel(
                            text = "${speed}x",
                            isSelected = playbackSpeed == speed,
                            accentColor = primaryAccent,
                            shape = RoundedCornerShape(8.dp),
                            fontSize = 11.sp,
                            horizontalPadding = 8.dp,
                            verticalPadding = 4.dp,
                            onClick = {
                                playbackSpeed = speed
                                exoPlayer.setPlaybackSpeed(speed)
                            }
                        )
                    }
                }
            }

            item {
                Text("Playlist (${realVideos.size} Videos)", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }

            if (realVideos.isEmpty()) {
                item {
                    Text("No video files detected in indexed storage.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                exoPlayer.playWhenReady = true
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
                                Text(if (isPlaying) "Playing" else "Loaded", fontSize = 11.sp, color = primaryAccent, fontWeight = FontWeight.Bold)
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

    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val exoPlayer = remember { ExoPlayer.Builder(context).build() }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(currentTrack) {
        audioInfo = null
        currentPosMs = 0L
        durationMs = 0L
        val track = currentTrack ?: return@LaunchedEffect
        val item = buildMediaItem(track)
        if (item != null) {
            exoPlayer.setMediaItem(item)
            exoPlayer.prepare()
        }
        val infoRes = if (onInspectAudio != null) {
            onInspectAudio(track)
        } else {
            mediaEngine.inspectAudio(File(track.path))
        }
        if (infoRes is ToolResult.Success) {
            audioInfo = infoRes.data
            if (infoRes.data.durationMs > 0L) durationMs = infoRes.data.durationMs
        }
    }

    LaunchedEffect(isPlaying, currentTrack) {
        while (true) {
            currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val d = exoPlayer.duration
            if (d > 0L) durationMs = d
            delay(300)
        }
    }

    ToolPageLayout(
        title = "Music Player",
        subtitle = audioInfo?.title ?: currentTrack?.name ?: "No audio tracks",
        icon = Icons.Default.MusicNote,
        iconBg = Color(0xFFEC4899),
        onBack = onBack,
        actions = {
            currentTrack?.let { trk ->
                IconButton(onClick = {
                    when (val res = ShareHelper.shareFiles(context, listOf(trk))) {
                        is ShareActionResult.Launched -> onShowMessage(res.message)
                        is ShareActionResult.Failure -> onShowMessage(res.error)
                    }
                }) {
                    Icon(Icons.Default.Share, contentDescription = "Share Audio", tint = primaryAccent)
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
                            text = audioInfo?.title ?: currentTrack?.name ?: "No Audio Track Loaded",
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
                                if (durationMs > 0L) exoPlayer.seekTo((frac * durationMs).toLong())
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
                                exoPlayer.shuffleModeEnabled = isShuffle
                            }) {
                                Icon(Icons.Default.Shuffle, contentDescription = "Shuffle", tint = if (isShuffle) primaryAccent else Color.Gray)
                            }
                            IconButton(onClick = {
                                val idx = realTracks.indexOfFirst { it.path == currentTrack?.path }
                                if (idx > 0) currentTrack = realTracks[idx - 1]
                            }) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous")
                            }
                            IconButton(
                                onClick = {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                },
                                enabled = currentTrack != null,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(primaryAccent)
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Play/Pause",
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
                                Icon(Icons.Default.SkipNext, contentDescription = "Next")
                            }
                            IconButton(onClick = {
                                isRepeat = !isRepeat
                                exoPlayer.repeatMode = if (isRepeat) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                            }) {
                                Icon(Icons.Default.Repeat, contentDescription = "Repeat", tint = if (isRepeat) primaryAccent else Color.Gray)
                            }
                        }
                    }
                }
            }

            item {
                Text("Playlist (${realTracks.size} Tracks)", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }

            if (realTracks.isEmpty()) {
                item {
                    Text("No audio files detected in indexed storage.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                exoPlayer.playWhenReady = true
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
                                Text(if (isPlaying) "Now Playing" else "Loaded", fontSize = 11.sp, color = primaryAccent, fontWeight = FontWeight.Bold)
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

    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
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

    ToolPageLayout(
        title = "Media Gallery",
        subtitle = "${filteredImages.size} Images indexed",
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
                items(listOf("All", "Photos", "Screenshots", "Edited")) { cat ->
                    GlassmorphicLabel(
                        text = cat,
                        isSelected = filterType == cat,
                        accentColor = primaryAccent,
                        shape = RoundedCornerShape(8.dp),
                        fontSize = 11.sp,
                        horizontalPadding = 10.dp,
                        verticalPadding = 4.dp,
                        onClick = { filterType = cat }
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
                                    Icon(Icons.Default.RotateRight, contentDescription = "Rotate Preview")
                                }
                                IconButton(onClick = {
                                    onShare(img)
                                    ShareHelper.shareFiles(context, listOf(img))
                                }) {
                                    Icon(Icons.Default.Share, contentDescription = "Share")
                                }
                            }

                            IconButton(onClick = {
                                onDelete(img)
                                selectedImage = filteredImages.firstOrNull { it.path != img.path }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFEF4444))
                            }
                        }
                    }
                }
            }

            Text("Gallery Items (${filteredImages.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold)

            if (filteredImages.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No images found for filter \"$filterType\".", color = MaterialTheme.colorScheme.onSurfaceVariant)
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

    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val exoPlayer = remember { ExoPlayer.Builder(context).build() }

    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }

    LaunchedEffect(currentVideo) {
        currentVideo?.let { v ->
            buildMediaItem(v)?.let {
                exoPlayer.setMediaItem(it)
                exoPlayer.prepare()
                exoPlayer.setPlaybackSpeed(speed)
            }
        }
    }

    LaunchedEffect(currentVideo) {
        while (true) {
            currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            delay(400)
        }
    }

    ToolPageLayout(
        title = "Video Lecture",
        subtitle = currentVideo?.name ?: "Select a video file for timestamped notes",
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
                        Text("No video files found in storage.", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Speed:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { s ->
                        GlassmorphicLabel(
                            text = "${s}x",
                            isSelected = speed == s,
                            accentColor = primaryAccent,
                            shape = RoundedCornerShape(8.dp),
                            fontSize = 11.sp,
                            horizontalPadding = 8.dp,
                            verticalPadding = 4.dp,
                            onClick = {
                                speed = s
                                exoPlayer.setPlaybackSpeed(s)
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
                        placeholder = { Text("Note at ${formatDurationMs(currentPosMs)}...", fontSize = 12.sp) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Button(
                        onClick = {
                            if (noteText.isNotBlank()) {
                                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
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
                        Icon(Icons.Default.NoteAdd, contentDescription = "Add Bookmark")
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Study Bookmarks (${notesList.size})", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    if (notesList.isNotEmpty() && onExportNotes != null) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                val baseName = currentVideo?.let { File(it.path).nameWithoutExtension } ?: "Lecture"
                                val body = buildString {
                                    appendLine("Study Notes — ${currentVideo?.name ?: "Session"}")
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
                            Text("Export TXT", fontSize = 11.sp)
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
                        "Tap the add button while watching to create clickable timestamp bookmarks.",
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
                                exoPlayer.seekTo(note.timestampMs)
                                exoPlayer.play()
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
