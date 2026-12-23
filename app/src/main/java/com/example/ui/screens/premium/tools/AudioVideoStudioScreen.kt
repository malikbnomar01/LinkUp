package com.example.ui.screens.premium.tools

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.processing.AudioMetadataInfo
import com.example.data.processing.ToolResult
import com.example.data.processing.VideoMetadataInfo
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.ToolOutputBanner
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

enum class MediaStudioAction {
    EXTRACT_AUDIO,
    TRIM_MEDIA,
    EXTRACT_THUMBNAIL
}

@Composable
fun AudioVideoStudioScreen(
    allFiles: List<FileItem>,
    onInspectVideo: suspend (FileItem) -> ToolResult<VideoMetadataInfo> = { ToolResult.Error("Inspector unavailable") },
    onInspectAudio: suspend (FileItem) -> ToolResult<AudioMetadataInfo> = { ToolResult.Error("Inspector unavailable") },
    onExtractAudio: suspend (FileItem) -> ToolResult<File> = { ToolResult.Error("Audio extraction unavailable") },
    onTrimVideo: suspend (FileItem, Long, Long) -> ToolResult<File> = { _, _, _ -> ToolResult.Error("Trimming unavailable") },
    onExtractThumbnail: suspend (FileItem, Long) -> ToolResult<File> = { _, _ -> ToolResult.Error("Thumbnail extraction unavailable") },
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val mediaFiles = remember(allFiles) {
        allFiles.filter {
            !it.isDirectory && (it.category == FileCategory.VIDEOS || it.category == FileCategory.AUDIO)
        }
    }

    var selectedMedia by remember(mediaFiles) { mutableStateOf(mediaFiles.firstOrNull()) }
    var actionType by remember { mutableStateOf(MediaStudioAction.EXTRACT_AUDIO) }

    var videoInfo by remember { mutableStateOf<VideoMetadataInfo?>(null) }
    var audioInfo by remember { mutableStateOf<AudioMetadataInfo?>(null) }

    val durationSec = remember(videoInfo, audioInfo) {
        val ms = when {
            selectedMedia?.category == FileCategory.AUDIO -> audioInfo?.durationMs ?: 0L
            else -> videoInfo?.durationMs ?: 0L
        }
        (ms / 1000f).coerceAtLeast(1f)
    }

    var trimStartSec by remember { mutableFloatStateOf(0f) }
    var trimEndSec by remember { mutableFloatStateOf(1f) }
    var thumbnailSec by remember { mutableFloatStateOf(1f) }

    var isProcessing by remember { mutableStateOf(false) }
    var successMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }
    val recentAudioVideoOps = remember { mutableStateListOf<String>() }

    // Real ExoPlayer instance
    val exoPlayer = remember {
        runCatching { ExoPlayer.Builder(context).build() }.getOrNull()
    }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var playerDurationMs by remember { mutableLongStateOf(0L) }

    DisposableEffect(exoPlayer) {
        val player = exoPlayer ?: return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                isPlaying = false
                errorMessage = "Unable to preview media: ${error.errorCodeName}"
            }
        }
        player.addListener(listener)
        onDispose {
            runCatching { player.removeListener(listener) }
            runCatching { player.release() }
        }
    }

    LaunchedEffect(selectedMedia) {
        videoInfo = null
        audioInfo = null
        val med = selectedMedia
        if (med != null) {
            val f = File(med.path)
            if (f.exists()) {
                runCatching {
                    exoPlayer?.setMediaItem(MediaItem.fromUri(Uri.fromFile(f)))
                    exoPlayer?.prepare()
                }.onFailure { errorMessage = "Unable to load media file: ${it.localizedMessage ?: "unknown error"}" }
            } else {
                med.contentUriString?.let {
                    runCatching {
                        exoPlayer?.setMediaItem(MediaItem.fromUri(Uri.parse(it)))
                        exoPlayer?.prepare()
                    }.onFailure { err -> errorMessage = "Unable to load media URI: ${err.localizedMessage ?: "unknown error"}" }
                }
            }
            if (med.category == FileCategory.AUDIO) {
                when (val r = onInspectAudio(med)) {
                    is ToolResult.Success -> audioInfo = r.data
                    is ToolResult.Error -> errorMessage = r.message
                }
            } else {
                when (val r = onInspectVideo(med)) {
                    is ToolResult.Success -> {
                        videoInfo = r.data
                        val durS = (r.data.durationMs / 1000f).coerceAtLeast(1f)
                        trimStartSec = 0f
                        trimEndSec = durS
                        thumbnailSec = (durS * 0.25f).coerceAtMost(durS)
                    }
                    is ToolResult.Error -> errorMessage = r.message
                }
            }
        }
    }

    LaunchedEffect(isPlaying, selectedMedia, exoPlayer) {
        val player = exoPlayer ?: return@LaunchedEffect
        currentPosMs = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
        val initialDur = runCatching { player.duration }.getOrDefault(0L)
        if (initialDur > 0) playerDurationMs = initialDur
        while (isPlaying) {
            currentPosMs = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
            val d = runCatching { player.duration }.getOrDefault(0L)
            if (d > 0) playerDurationMs = d
            delay(350)
        }
    }

    ToolPageLayout(
        title = "Audio & Video Studio",
        icon = Icons.Default.GraphicEq,
        iconBg = Color(0xFFF43F5E),
        subtitle = "Real ExoPlayer playback, metadata inspection, audio extraction (.m4a), video trim (.mp4) & frame capture",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("audio_video_studio_screen"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // File Selector
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Select Media File", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                            GlassmorphicBadge(text = "${mediaFiles.size} media files", badgeColor = primaryColor)
                        }
                        if (mediaFiles.isEmpty()) {
                            Text("No audio or video files found in indexed device storage.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(mediaFiles) { med ->
                                    val isSel = selectedMedia?.path == med.path
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isSel) primaryColor else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                            .clickable { selectedMedia = med }
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = med.name,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Real Player & Metadata Inspector
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("1. Media Player & Inspector", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                            GlassmorphicBadge(
                                text = selectedMedia?.extension?.uppercase()?.ifBlank { "MEDIA" } ?: "NONE",
                                badgeColor = primaryColor
                            )
                        }

                        if (selectedMedia?.category == FileCategory.VIDEOS) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(190.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black)
                            ) {
                                AndroidView(
                                    factory = { ctx ->
                                        PlayerView(ctx).apply {
                                            useController = true
                                            player = exoPlayer
                                        }
                                    },
                                    update = { it.player = exoPlayer },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        val activeDurMs = playerDurationMs.takeIf { it > 0L }
                            ?: (videoInfo?.durationMs ?: audioInfo?.durationMs ?: 0L)
                        val progressFrac = if (activeDurMs > 0) (currentPosMs.toFloat() / activeDurMs.toFloat()).coerceIn(0f, 1f) else 0f

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenSurface else if (isDark) Color(0xFF0F1E36) else Color(0xFFE2EDF8))
                                .padding(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        if (selectedMedia?.category == FileCategory.AUDIO) Icons.Default.MusicNote else Icons.Default.Movie,
                                        contentDescription = null,
                                        tint = primaryColor,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(selectedMedia?.name ?: "No file selected", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val curVideoInfo = videoInfo
                                        val curAudioInfo = audioInfo
                                        val curMedia = selectedMedia
                                        val metaText = when {
                                            curVideoInfo != null -> "${curVideoInfo.width}×${curVideoInfo.height} • ${curVideoInfo.mimeType} • ${curVideoInfo.bitrateBps / 1000} kbps • ${curMedia?.formattedSize}"
                                            curAudioInfo != null -> "${curAudioInfo.artist} • ${curAudioInfo.mimeType} • ${curAudioInfo.bitrateBps / 1000} kbps • ${curMedia?.formattedSize}"
                                            curMedia != null -> "Size: ${curMedia.formattedSize}"
                                            else -> "Select a video or audio file"
                                        }
                                        Text(metaText, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(onClick = { exoPlayer?.let { p -> p.seekTo((p.currentPosition - 5000).coerceAtLeast(0)) } }) {
                                        Icon(Icons.Default.FastRewind, contentDescription = "Rewind 5s", tint = primaryColor)
                                    }
                                    IconButton(
                                        onClick = {
                                            exoPlayer?.let { p ->
                                                runCatching { if (p.isPlaying) p.pause() else p.play() }
                                            }
                                        },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(primaryColor)
                                    ) {
                                        Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Play/Pause", tint = Color.White)
                                    }
                                    IconButton(onClick = { exoPlayer?.let { p -> runCatching { p.seekTo(p.currentPosition + 5000) } } }) {
                                        Icon(Icons.Default.FastForward, contentDescription = "Forward 5s", tint = primaryColor)
                                    }
                                }

                                LinearProgressIndicator(
                                    progress = { progressFrac },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(CircleShape),
                                    color = primaryColor
                                )
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(formatDurationMs(currentPosMs), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(formatDurationMs(activeDurMs), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            // Supported Video Processing Actions
            if (selectedMedia?.category == FileCategory.VIDEOS) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("2. Video Processing Action", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    MediaStudioAction.EXTRACT_AUDIO to "Extract M4A",
                                    MediaStudioAction.TRIM_MEDIA to "Trim MP4",
                                    MediaStudioAction.EXTRACT_THUMBNAIL to "Frame JPG"
                                ).forEach { (act, label) ->
                                    val sel = actionType == act
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (sel) primaryColor else primaryColor.copy(alpha = 0.1f))
                                            .clickable { actionType = act }
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else primaryColor)
                                    }
                                }
                            }

                            when (actionType) {
                                MediaStudioAction.EXTRACT_AUDIO -> {
                                    Text(
                                        "Demuxes the native AAC/audio track into a standalone .m4a file using Android MediaExtractor & MediaMuxer.",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                MediaStudioAction.TRIM_MEDIA -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            "Trim Window: ${trimStartSec.toInt()}s → ${trimEndSec.toInt()}s (Max ${durationSec.toInt()}s)",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Slider(
                                            value = trimStartSec.coerceIn(0f, durationSec),
                                            onValueChange = { trimStartSec = it.coerceAtMost((trimEndSec - 1f).coerceAtLeast(0f)) },
                                            valueRange = 0f..durationSec
                                        )
                                        Slider(
                                            value = trimEndSec.coerceIn(0f, durationSec),
                                            onValueChange = { trimEndSec = it.coerceAtLeast((trimStartSec + 1f).coerceAtMost(durationSec)) },
                                            valueRange = 0f..durationSec
                                        )
                                    }
                                }
                                MediaStudioAction.EXTRACT_THUMBNAIL -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            "Capture Keyframe at ${thumbnailSec.toInt()}s",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Slider(
                                            value = thumbnailSec.coerceIn(0f, durationSec),
                                            onValueChange = { thumbnailSec = it },
                                            valueRange = 0f..durationSec
                                        )
                                    }
                                }
                            }

                            if (isProcessing) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = primaryColor, strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Processing media stream...", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Button(
                                    onClick = {
                                        val med = selectedMedia ?: return@Button
                                        isProcessing = true
                                        errorMessage = null
                                        successMessage = null
                                        scope.launch {
                                            val res = when (actionType) {
                                                MediaStudioAction.EXTRACT_AUDIO -> onExtractAudio(med)
                                                MediaStudioAction.TRIM_MEDIA -> onTrimVideo(med, (trimStartSec * 1000).toLong(), (trimEndSec * 1000).toLong())
                                                MediaStudioAction.EXTRACT_THUMBNAIL -> onExtractThumbnail(med, (thumbnailSec * 1000).toLong())
                                            }
                                            isProcessing = false
                                            when (res) {
                                                is ToolResult.Success -> {
                                                    outputFile = res.data
                                                    successMessage = res.message
                                                    recentAudioVideoOps.add(0, "${res.data.name} (${StorageDevice.formatBytes(res.data.length())})")
                                                    onShowMessage(res.message)
                                                }
                                                is ToolResult.Error -> {
                                                    outputFile = null
                                                    errorMessage = res.message
                                                    onShowMessage(res.message)
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("execute_media_studio_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                                ) {
                                    Icon(
                                        when (actionType) {
                                            MediaStudioAction.EXTRACT_AUDIO -> Icons.Default.Audiotrack
                                            MediaStudioAction.TRIM_MEDIA -> Icons.Default.ContentCut
                                            MediaStudioAction.EXTRACT_THUMBNAIL -> Icons.Default.PhotoCamera
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Run Operation", fontWeight = FontWeight.Bold)
                                }
                            }

                            ToolOutputBanner(
                                successMessage = successMessage,
                                errorMessage = errorMessage,
                                outputFile = outputFile,
                                onShowMessage = onShowMessage
                            )
                        }
                    }
                }
            }

            if (recentAudioVideoOps.isNotEmpty()) {
                item {
                    Text("Generated Outputs", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
                items(recentAudioVideoOps) { op ->
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.6f else 0.85f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(op, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                            Icon(Icons.Default.Movie, contentDescription = null, tint = Color(0xFFF43F5E), modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60
    val secs = totalSec % 60
    return "%02d:%02d".format(mins, secs)
}
