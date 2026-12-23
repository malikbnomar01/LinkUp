package com.example.ui.modals

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.FileItem
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue

// 1. VIDEO PLAYER MODAL
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPlayerModal(
    videoFile: FileItem?,
    allVideos: List<FileItem>,
    onDismiss: () -> Unit
) {
    var currentVideo by remember { mutableStateOf(videoFile ?: allVideos.firstOrNull()) }
    var isPlaying by remember { mutableStateOf(true) }
    var progress by remember { mutableFloatStateOf(0.24f) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var isMuted by remember { mutableStateOf(false) }

    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    val infiniteTransition = rememberInfiniteTransition(label = "videoScanline")
    val scanY by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2500, easing = LinearEasing), RepeatMode.Restart),
        label = "scanline"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.92f)
            .testTag("video_player_modal"),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = primaryAccent)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = currentVideo?.name ?: stringResource(R.string.modal_video_player_title),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close))
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Video Viewport Simulator
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black)
                        .border(1.dp, primaryAccent.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                listOf(
                                    Color(0xFF0F172A),
                                    Color(0xFF0284C7).copy(alpha = 0.35f),
                                    Color(0xFF0F172A)
                                )
                            )
                        )
                        drawLine(
                            color = primaryAccent.copy(alpha = 0.6f),
                            start = androidx.compose.ui.geometry.Offset(0f, size.height * scanY),
                            end = androidx.compose.ui.geometry.Offset(size.width, size.height * scanY),
                            strokeWidth = 2.dp.toPx()
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(54.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isPlaying) {
                                stringResource(R.string.modal_video_playing_speed_fmt, playbackSpeed.toString())
                            } else {
                                stringResource(R.string.modal_video_paused)
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "1080p • 60 FPS • H.264",
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }
                }

                // Scrubber Slider
                Column {
                    Slider(
                        value = progress,
                        onValueChange = { progress = it },
                        modifier = Modifier.fillMaxWidth(),
                        colors = SliderDefaults.colors(thumbColor = primaryAccent, activeTrackColor = primaryAccent)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val currentSec = (progress * 380).toInt()
                        val totalSec = 380
                        Text("%02d:%02d".format(currentSec / 60, currentSec % 60), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("%02d:%02d".format(totalSec / 60, totalSec % 60), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                // Playback Controls Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { progress = (progress - 0.05f).coerceAtLeast(0f) }) {
                        Icon(Icons.Default.Replay10, contentDescription = stringResource(R.string.modal_video_rew_10s), tint = MaterialTheme.colorScheme.onSurface)
                    }
                    IconButton(onClick = {
                        val idx = allVideos.indexOf(currentVideo)
                        if (idx > 0) currentVideo = allVideos[idx - 1]
                    }) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.media_action_previous), tint = MaterialTheme.colorScheme.onSurface)
                    }

                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(primaryAccent)
                            .clickable { isPlaying = !isPlaying },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.modal_video_toggle_play),
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    IconButton(onClick = {
                        val idx = allVideos.indexOf(currentVideo)
                        if (idx >= 0 && idx < allVideos.size - 1) currentVideo = allVideos[idx + 1]
                    }) {
                        Icon(Icons.Default.SkipNext, contentDescription = stringResource(R.string.media_action_next), tint = MaterialTheme.colorScheme.onSurface)
                    }
                    IconButton(onClick = { progress = (progress + 0.05f).coerceAtMost(1f) }) {
                        Icon(Icons.Default.Forward10, contentDescription = stringResource(R.string.modal_video_fwd_10s), tint = MaterialTheme.colorScheme.onSurface)
                    }
                }

                // Speed Selector Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.modal_video_speed_label), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                        FilterChip(
                            selected = playbackSpeed == speed,
                            onClick = { playbackSpeed = speed },
                            label = { Text("${speed}x", fontSize = 10.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = primaryAccent,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                // Playlist Drawer
                Text(stringResource(R.string.modal_video_playlist_fmt, allVideos.size), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(allVideos) { video ->
                        val isSel = video.id == currentVideo?.id
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSel) primaryAccent.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { currentVideo = video }
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = if (isSel) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(video.name, fontSize = 12.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text(video.formattedSize, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

// 2. MUSIC PLAYER MODAL
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicPlayerModal(
    audioFile: FileItem?,
    allTracks: List<FileItem>,
    onDismiss: () -> Unit
) {
    var currentTrack by remember { mutableStateOf(audioFile ?: allTracks.firstOrNull()) }
    var isPlaying by remember { mutableStateOf(true) }
    var progress by remember { mutableFloatStateOf(0.35f) }
    var isShuffle by remember { mutableStateOf(false) }
    var isRepeat by remember { mutableStateOf(true) }

    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    val infiniteTransition = rememberInfiniteTransition(label = "audioBars")
    val wave1 by infiniteTransition.animateFloat(0.3f, 1f, infiniteRepeatable(tween(400, easing = LinearEasing), RepeatMode.Reverse), label = "w1")
    val wave2 by infiniteTransition.animateFloat(0.5f, 0.9f, infiniteRepeatable(tween(300, easing = LinearEasing), RepeatMode.Reverse), label = "w2")
    val wave3 by infiniteTransition.animateFloat(0.2f, 1f, infiniteRepeatable(tween(550, easing = LinearEasing), RepeatMode.Reverse), label = "w3")
    val wave4 by infiniteTransition.animateFloat(0.4f, 0.85f, infiniteRepeatable(tween(350, easing = LinearEasing), RepeatMode.Reverse), label = "w4")
    val wave5 by infiniteTransition.animateFloat(0.6f, 1f, infiniteRepeatable(tween(480, easing = LinearEasing), RepeatMode.Reverse), label = "w5")

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.9f)
            .testTag("music_player_modal"),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color(0xFF10B981))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.modal_hifi_audio_title), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close))
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Vinyl / Turntable Visualizer
                Box(
                    modifier = Modifier
                        .size(140.dp)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Color(0xFF0F172A), Color(0xFF0284C7), Color(0xFF0F172A))))
                        .border(3.dp, Color(0xFF10B981), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
                }

                // Audio Spectrum Equalizer Bars
                if (isPlaying) {
                    Row(
                        modifier = Modifier.height(28.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        listOf(wave1, wave2, wave3, wave4, wave5, wave2, wave4, wave1).forEach { h ->
                            Box(
                                modifier = Modifier
                                    .width(6.dp)
                                    .fillMaxHeight(h)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color(0xFF10B981))
                            )
                        }
                    }
                } else {
                    Text(stringResource(R.string.modal_video_paused), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                // Track Title & Info
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = currentTrack?.name ?: "Cyber Odyssey.mp3",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(stringResource(R.string.modal_hifi_subtitle), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                // Progress Bar
                Column(modifier = Modifier.fillMaxWidth()) {
                    Slider(
                        value = progress,
                        onValueChange = { progress = it },
                        modifier = Modifier.fillMaxWidth(),
                        colors = SliderDefaults.colors(thumbColor = Color(0xFF10B981), activeTrackColor = Color(0xFF10B981))
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val currentSec = (progress * 240).toInt()
                        Text("%02d:%02d".format(currentSec / 60, currentSec % 60), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("04:00", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                // Playback Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { isShuffle = !isShuffle }) {
                        Icon(Icons.Default.Shuffle, contentDescription = stringResource(R.string.qa_shuffle_desc), tint = if (isShuffle) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = {
                        val idx = allTracks.indexOf(currentTrack)
                        if (idx > 0) currentTrack = allTracks[idx - 1]
                    }) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.media_action_previous), modifier = Modifier.size(28.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF10B981))
                            .clickable { isPlaying = !isPlaying },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.modal_video_toggle_play),
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    IconButton(onClick = {
                        val idx = allTracks.indexOf(currentTrack)
                        if (idx >= 0 && idx < allTracks.size - 1) currentTrack = allTracks[idx + 1]
                    }) {
                        Icon(Icons.Default.SkipNext, contentDescription = stringResource(R.string.media_action_next), modifier = Modifier.size(28.dp))
                    }
                    IconButton(onClick = { isRepeat = !isRepeat }) {
                        Icon(Icons.Default.Repeat, contentDescription = stringResource(R.string.qa_repeat_desc), tint = if (isRepeat) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                // Playlist
                Text(stringResource(R.string.modal_playlist_items_fmt, allTracks.size), fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Start))
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(allTracks) { track ->
                        val isSel = track.id == currentTrack?.id
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSel) Color(0xFF10B981).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { currentTrack = track }
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.MusicNote, contentDescription = null, tint = if (isSel) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(track.name, fontSize = 12.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text(track.formattedSize, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

// 3. PHOTO GALLERY MODAL
@Composable
fun GalleryModal(
    allImages: List<FileItem>,
    onDismiss: () -> Unit,
    onDelete: (FileItem) -> Unit,
    onShare: (FileItem) -> Unit
) {
    var selectedImage by remember { mutableStateOf<FileItem?>(null) }
    var zoomLevel by remember { mutableFloatStateOf(1.0f) }
    var rotationAngle by remember { mutableFloatStateOf(0f) }

    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.92f)
            .testTag("gallery_modal"),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Image, contentDescription = null, tint = Color(0xFFF59E0B))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        selectedImage?.name ?: stringResource(R.string.modal_gallery_title_fmt, allImages.size),
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close))
                }
            }
        },
        text = {
            val activeImage = selectedImage
            if (activeImage != null) {
                // Fullscreen viewer with controls
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black)
                            .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .rotate(rotationAngle)
                                .size((160 * zoomLevel).dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Image,
                                contentDescription = null,
                                tint = Color(0xFFF59E0B),
                                modifier = Modifier.size(64.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(activeImage.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, textAlign = TextAlign.Center)
                            Text(activeImage.formattedSize, color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
                        }
                    }

                    // Viewer Controls Bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { zoomLevel = (zoomLevel - 0.25f).coerceAtLeast(0.5f) }) {
                            Icon(Icons.Default.ZoomOut, contentDescription = stringResource(R.string.modal_zoom_out_desc))
                        }
                        IconButton(onClick = { zoomLevel = 1.0f; rotationAngle = 0f }) {
                            Text("100%", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = { zoomLevel = (zoomLevel + 0.25f).coerceAtMost(2.5f) }) {
                            Icon(Icons.Default.ZoomIn, contentDescription = stringResource(R.string.modal_zoom_in_desc))
                        }
                        IconButton(onClick = { rotationAngle = (rotationAngle + 90f) % 360f }) {
                            Icon(Icons.Default.RotateRight, contentDescription = stringResource(R.string.modal_gallery_rotate_90))
                        }
                        IconButton(onClick = { onShare(activeImage) }) {
                            Icon(Icons.Default.Share, contentDescription = stringResource(R.string.documents_menu_share))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Button(
                            onClick = { selectedImage = null },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Text(stringResource(R.string.modal_gallery_back_grid), color = MaterialTheme.colorScheme.onSurface)
                        }

                        Button(
                            onClick = {
                                selectedImage = null
                                onDelete(activeImage)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.action_delete))
                        }
                    }
                }
            } else {
                // Grid of Photos
                if (allImages.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.modal_gallery_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(4.dp)
                    ) {
                        items(allImages) { img ->
                            Card(
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(100.dp)
                                    .clickable { selectedImage = img }
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(Icons.Default.Image, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(32.dp))
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(img.name, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(img.formattedSize, fontSize = 8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

// 4. VIDEO LECTURE MODAL
@Composable
fun VideoLectureModal(
    videoFile: FileItem?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedChapter by remember { mutableIntStateOf(1) }
    var noteInput by remember { mutableStateOf("") }
    val defaultNotes = listOf(
        stringResource(R.string.modal_lecture_sample_note_1),
        stringResource(R.string.modal_lecture_sample_note_2)
    )
    var savedNotes by remember { mutableStateOf(defaultNotes) }
    var speed by remember { mutableFloatStateOf(1.25f) }

    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.92f)
            .testTag("video_lecture_modal"),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Bookmark, contentDescription = null, tint = Color(0xFF8B5CF6))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.modal_lecture_title), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close))
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Lecture Player Box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1E1B4B))
                        .border(1.dp, Color(0xFF8B5CF6).copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.modal_lecture_chapter_fmt, selectedChapter), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(stringResource(R.string.modal_lecture_speed_fmt, speed.toString()), color = Color(0xFFA78BFA), fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1.0f, 1.25f, 1.5f, 2.0f).forEach { s ->
                                Text(
                                    "${s}x",
                                    color = if (speed == s) Color.White else Color(0xFFA78BFA),
                                    fontWeight = if (speed == s) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 11.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (speed == s) Color(0xFF8B5CF6) else Color.Transparent)
                                        .clickable { speed = s }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                // Chapters Selector
                Text(stringResource(R.string.modal_lecture_chapters_label), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        stringResource(R.string.modal_lecture_ch1),
                        stringResource(R.string.modal_lecture_ch2),
                        stringResource(R.string.modal_lecture_ch3),
                        stringResource(R.string.modal_lecture_ch4)
                    ).forEachIndexed { idx, ch ->
                        val chapNum = idx + 1
                        val isSel = selectedChapter == chapNum
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSel) Color(0xFF8B5CF6) else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedChapter = chapNum }
                        ) {
                            Text(
                                ch,
                                fontSize = 10.sp,
                                color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        }
                    }
                }

                // Lecture Notes Section
                Text(stringResource(R.string.modal_lecture_notes_fmt, savedNotes.size), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it },
                        placeholder = { Text(stringResource(R.string.modal_lecture_note_hint)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(
                        onClick = {
                            if (noteInput.isNotBlank()) {
                                savedNotes = savedNotes + context.getString(R.string.modal_lecture_ch_prefix_fmt, selectedChapter, noteInput)
                                noteInput = ""
                            }
                        }
                    ) {
                        Icon(Icons.Default.NoteAdd, contentDescription = stringResource(R.string.modal_lecture_add_note_desc), tint = Color(0xFF8B5CF6))
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(savedNotes) { note ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(note, fontSize = 11.sp, modifier = Modifier.padding(8.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) }
        }
    )
}
