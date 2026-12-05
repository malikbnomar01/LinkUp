package com.example.ui.screens.videos

import android.media.audiofx.Equalizer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.video.VideoAudioTrack
import com.example.data.video.VideoCastDevice
import com.example.data.video.VideoCastState
import com.example.data.video.VideoItem
import com.example.data.video.VideoPlaybackState
import com.example.data.video.VideoPlayerPreferences
import com.example.data.video.VideoPlayerToolId
import com.example.data.video.VideoRotationMode
import com.example.data.video.VideoSubtitleStyle
import com.example.data.video.VideoSubtitleTrack
import com.example.data.video.formatPlaybackSpeedLabel
import com.example.data.video.formatVideoDuration
import com.example.ui.components.GlassmorphicBadge
import com.example.util.LocalAppPreferences
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoSpeedPickerDialog(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppPreferences.current.accentColor
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("video_speed_dialog"),
        icon = { Icon(Icons.Default.Speed, contentDescription = null, tint = accent) },
        title = { Text("Playback Speed", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                VideoPlayerPreferences.SUPPORTED_SPEEDS.forEach { spd ->
                    val selected = abs(currentSpeed - spd) < 0.01f
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onSelectSpeed(spd)
                            onDismiss()
                        },
                        label = {
                            Text(
                                text = formatPlaybackSpeedLabel(spd),
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("speed_option_${formatPlaybackSpeedLabel(spd)}")
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_ok))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoAudioAndSubtitlesDialog(
    initialTab: Int,
    audioTracks: List<VideoAudioTrack>,
    selectedAudioTrackId: String?,
    subtitleTracks: List<VideoSubtitleTrack>,
    selectedSubtitleTrackId: String?,
    subtitleStyle: VideoSubtitleStyle,
    onSelectAudioTrack: (String?) -> Unit,
    onSelectSubtitleTrack: (String?) -> Unit,
    onPickExternalSubtitle: () -> Unit,
    onSubtitleStyleChange: (VideoSubtitleStyle) -> Unit,
    onDismiss: () -> Unit,
    subtitleOffsetMs: Long = 0L,
    onSubtitleOffsetChange: (Long) -> Unit = {}
) {
    val accent = LocalAppPreferences.current.accentColor
    var tabIndex by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("video_audio_subtitles_dialog"),
        icon = {
            Icon(
                imageVector = if (tabIndex == 0) Icons.Default.Audiotrack else Icons.Default.Subtitles,
                contentDescription = null,
                tint = accent
            )
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Audio & Subtitles", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = tabIndex == 0,
                        onClick = { tabIndex = 0 },
                        label = { Text("Audio (${audioTracks.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tab_audio_tracks")
                    )
                    FilterChip(
                        selected = tabIndex == 1,
                        onClick = { tabIndex = 1 },
                        label = { Text("Subtitles (${subtitleTracks.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tab_subtitle_tracks")
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (tabIndex == 0) {
                    if (audioTracks.isEmpty()) {
                        Text(
                            text = "Using default audio track from video file.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("audio_tracks_empty_text")
                        )
                    } else {
                        audioTracks.forEach { track ->
                            val isSelected = track.id == selectedAudioTrackId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectAudioTrack(track.id) }
                                    .padding(vertical = 6.dp, horizontal = 4.dp)
                                    .testTag("audio_track_${track.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { onSelectAudioTrack(track.id) },
                                    colors = RadioButtonDefaults.colors(selectedColor = accent)
                                )
                                Column {
                                    Text(track.label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    val meta = buildString {
                                        if (!track.language.isNullOrBlank()) append(track.language.uppercase())
                                        if (track.channelCount > 0) {
                                            if (isNotEmpty()) append(" • ")
                                            append("${track.channelCount}ch")
                                        }
                                    }
                                    if (meta.isNotBlank()) {
                                        Text(meta, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = onPickExternalSubtitle,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("load_external_subtitle_button")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Load Subtitle File (.srt / .vtt / .ass)", fontSize = 12.sp)
                    }

                    if (subtitleTracks.isEmpty()) {
                        Text(
                            text = stringResource(R.string.video_no_subtitles),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("subtitles_empty_text")
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectSubtitleTrack(null) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedSubtitleTrackId == null,
                                onClick = { onSelectSubtitleTrack(null) },
                                colors = RadioButtonDefaults.colors(selectedColor = accent)
                            )
                            Text("Off", fontSize = 14.sp)
                        }
                        subtitleTracks.forEach { track ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectSubtitleTrack(track.id) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = track.id == selectedSubtitleTrackId,
                                    onClick = { onSelectSubtitleTrack(track.id) },
                                    colors = RadioButtonDefaults.colors(selectedColor = accent)
                                )
                                Column {
                                    Text(track.label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    if (!track.language.isNullOrBlank()) {
                                        Text(track.language, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider()
                    Text("Subtitle Appearance", fontSize = 13.sp, fontWeight = FontWeight.Bold)

                    // Size
                    val sizes = listOf("Small" to 0.8f, "Normal" to 1.0f, "Large" to 1.3f, "XL" to 1.65f)
                    Text("Size", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        sizes.forEach { (label, factor) ->
                            val selected = abs(subtitleStyle.textSizeFactor - factor) < 0.08f
                            FilterChip(
                                selected = selected,
                                onClick = { onSubtitleStyleChange(subtitleStyle.copy(textSizeFactor = factor)) },
                                label = { Text(label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    // Color
                    Text("Color", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        VideoSubtitleStyle.PRESET_COLORS.forEach { (name, argb) ->
                            val selected = subtitleStyle.textColorArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) accent else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                                    .clickable { onSubtitleStyleChange(subtitleStyle.copy(textColorArgb = argb)) }
                                    .testTag("subtitle_color_$name"),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = "$name selected",
                                        tint = Color.Black,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Position
                    val positions = listOf("Bottom" to 0.08f, "Lower" to 0.16f, "Elevated" to 0.28f)
                    Text("Position", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        positions.forEach { (label, frac) ->
                            val selected = abs(subtitleStyle.bottomPaddingFraction - frac) < 0.03f
                            FilterChip(
                                selected = selected,
                                onClick = { onSubtitleStyleChange(subtitleStyle.copy(bottomPaddingFraction = frac)) },
                                label = { Text(label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    HorizontalDivider()
                    val offsetSec = subtitleOffsetMs / 1000.0
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Subtitle Synchronization", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (subtitleOffsetMs == 0L) "0.0s" else "%+.1fs".format(offsetSec),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            modifier = Modifier.testTag("subtitle_offset_value")
                        )
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = { onSubtitleOffsetChange(subtitleOffsetMs - 500L) },
                            label = { Text("-0.5s", fontSize = 12.sp) },
                            modifier = Modifier.testTag("subtitle_sync_minus_500")
                        )
                        FilterChip(
                            selected = false,
                            onClick = { onSubtitleOffsetChange(subtitleOffsetMs - 100L) },
                            label = { Text("-0.1s", fontSize = 12.sp) },
                            modifier = Modifier.testTag("subtitle_sync_minus_100")
                        )
                        FilterChip(
                            selected = subtitleOffsetMs == 0L,
                            onClick = { onSubtitleOffsetChange(0L) },
                            label = { Text("Reset", fontSize = 12.sp) },
                            modifier = Modifier.testTag("subtitle_sync_reset")
                        )
                        FilterChip(
                            selected = false,
                            onClick = { onSubtitleOffsetChange(subtitleOffsetMs + 100L) },
                            label = { Text("+0.1s", fontSize = 12.sp) },
                            modifier = Modifier.testTag("subtitle_sync_plus_100")
                        )
                        FilterChip(
                            selected = false,
                            onClick = { onSubtitleOffsetChange(subtitleOffsetMs + 500L) },
                            label = { Text("+0.5s", fontSize = 12.sp) },
                            modifier = Modifier.testTag("subtitle_sync_plus_500")
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_ok))
            }
        }
    )
}

@Composable
fun VideoAbRepeatDialog(
    playbackState: VideoPlaybackState,
    onSetStartA: (Long) -> Unit,
    onSetEndB: (Long) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppPreferences.current.accentColor
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("video_ab_repeat_dialog"),
        icon = { Icon(Icons.Default.Repeat, contentDescription = null, tint = accent) },
        title = { Text("A-B Scene Repeat", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Loop any section between Point A and Point B while watching.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onSetStartA(playbackState.positionMs) },
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ab_set_a_button")
                    ) {
                        Text(
                            text = playbackState.abRepeatStartMs?.let { "A: ${formatVideoDuration(it)}" }
                                ?: "Set A (${formatVideoDuration(playbackState.positionMs)})",
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                    Button(
                        onClick = { onSetEndB(playbackState.positionMs) },
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ab_set_b_button")
                    ) {
                        Text(
                            text = playbackState.abRepeatEndMs?.let { "B: ${formatVideoDuration(it)}" }
                                ?: "Set B (${formatVideoDuration(playbackState.positionMs)})",
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }
                if (playbackState.isAbRepeatActive) {
                    Text(
                        text = "Repeating ${formatVideoDuration(playbackState.abRepeatStartMs ?: 0L)} → ${formatVideoDuration(playbackState.abRepeatEndMs ?: 0L)}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        modifier = Modifier.testTag("ab_repeat_active_summary")
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            if (playbackState.abRepeatStartMs != null || playbackState.abRepeatEndMs != null) {
                TextButton(
                    onClick = {
                        onClear()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("ab_clear_button")
                ) {
                    Text("Clear A-B")
                }
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoSleepTimerDialog(
    remainingSec: Int?,
    onStartTimer: (Int) -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppPreferences.current.accentColor
    var customMinutes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("video_sleep_timer_dialog"),
        icon = { Icon(Icons.Default.Timer, contentDescription = null, tint = accent) },
        title = { Text("Sleep Timer", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (remainingSec != null && remainingSec > 0) {
                    val m = remainingSec / 60
                    val s = remainingSec % 60
                    Text(
                        text = "Pausing playback in %02d:%02d".format(m, s),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier.testTag("sleep_timer_countdown_text")
                    )
                } else {
                    Text(
                        text = "Automatically pause video playback after:",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(5, 10, 15, 30, 45, 60).forEach { mins ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                onStartTimer(mins)
                                onDismiss()
                            },
                            label = { Text("${mins}m") },
                            modifier = Modifier.testTag("sleep_preset_${mins}m")
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customMinutes,
                        onValueChange = { value -> customMinutes = value.filter { it.isDigit() }.take(3) },
                        label = { Text("Custom minutes") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val mins = customMinutes.toIntOrNull() ?: 0
                            if (mins > 0) {
                                onStartTimer(mins)
                                onDismiss()
                            }
                        },
                        enabled = (customMinutes.toIntOrNull() ?: 0) > 0,
                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                    ) {
                        Text("Set")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
        dismissButton = {
            if (remainingSec != null && remainingSec > 0) {
                TextButton(
                    onClick = {
                        onCancelTimer()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("sleep_timer_cancel_button")
                ) {
                    Text("Turn Off")
                }
            }
        }
    )
}

@Composable
fun VideoEqualizerDialog(
    audioSessionId: Int,
    onDismiss: () -> Unit
) {
    val accent = LocalAppPreferences.current.accentColor
    val eqInstance = remember(audioSessionId) {
        if (audioSessionId < 0) null
        else runCatching { Equalizer(0, audioSessionId) }.getOrNull()
    }

    DisposableEffect(eqInstance) {
        onDispose {
            runCatching { eqInstance?.release() }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("video_equalizer_dialog"),
        icon = { Icon(Icons.Default.Equalizer, contentDescription = null, tint = accent) },
        title = { Text("Audio Equalizer", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            if (eqInstance == null) {
                Text(
                    text = "Hardware equalizer attaches automatically once video audio playback is active on a supported audio output.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("video_equalizer_unavailable_text")
                )
            } else {
                val numBands = remember(eqInstance) { runCatching { eqInstance.numberOfBands.toInt() }.getOrDefault(0) }
                val range = remember(eqInstance) {
                    runCatching { eqInstance.bandLevelRange }.getOrNull() ?: shortArrayOf(-1500, 1500)
                }
                val minMb = range.getOrElse(0) { -1500 }.toFloat()
                val maxMb = range.getOrElse(1) { 1500 }.toFloat().coerceAtLeast(minMb + 1f)
                val presetCount = remember(eqInstance) { runCatching { eqInstance.numberOfPresets.toInt() }.getOrDefault(0) }
                val presetNames = remember(eqInstance, presetCount) {
                    (0 until presetCount).map { idx ->
                        runCatching { eqInstance.getPresetName(idx.toShort()) }.getOrDefault("Preset ${idx + 1}")
                    }
                }
                var isEnabled by remember(eqInstance) { mutableStateOf(runCatching { eqInstance.enabled }.getOrDefault(true)) }
                var selectedPreset by remember(eqInstance) {
                    mutableIntStateOf(runCatching { eqInstance.currentPreset.toInt() }.getOrDefault(-1))
                }
                val bandLevels = remember(eqInstance, numBands) {
                    mutableStateListOf<Float>().apply {
                        for (i in 0 until numBands) {
                            add(runCatching { eqInstance.getBandLevel(i.toShort()).toFloat() }.getOrDefault(0f))
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Equalizer Active", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { checked ->
                                isEnabled = checked
                                runCatching { eqInstance.enabled = checked }
                            },
                            colors = SwitchDefaults.colors(checkedTrackColor = accent)
                        )
                    }

                    if (presetNames.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(presetNames) { idx, presetName ->
                                FilterChip(
                                    selected = selectedPreset == idx,
                                    onClick = {
                                        selectedPreset = idx
                                        runCatching {
                                            eqInstance.usePreset(idx.toShort())
                                            for (b in 0 until numBands) {
                                                bandLevels[b] = eqInstance.getBandLevel(b.toShort()).toFloat()
                                            }
                                        }
                                    },
                                    label = { Text(presetName, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                    }

                    for (band in 0 until numBands) {
                        val centerHz = remember(eqInstance, band) {
                            runCatching { eqInstance.getCenterFreq(band.toShort()) / 1000 }.getOrDefault(0)
                        }
                        val label = if (centerHz >= 1000) "${centerHz / 1000} kHz" else "$centerHz Hz"
                        val levelDb = (bandLevels.getOrElse(band) { 0f } / 100f)
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("%.1f dB".format(levelDb), fontSize = 12.sp, color = accent)
                            }
                            Slider(
                                value = bandLevels.getOrElse(band) { 0f },
                                onValueChange = { value ->
                                    if (band < bandLevels.size) bandLevels[band] = value
                                    runCatching {
                                        eqInstance.setBandLevel(band.toShort(), value.roundToInt().toShort())
                                    }
                                },
                                valueRange = minMb..maxMb,
                                enabled = isEnabled,
                                colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun VideoRotationPickerDialog(
    currentMode: VideoRotationMode,
    onSelectMode: (VideoRotationMode) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppPreferences.current.accentColor
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("video_rotation_dialog"),
        icon = { Icon(Icons.Default.ScreenRotation, contentDescription = null, tint = accent) },
        title = { Text("Screen Orientation", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                VideoRotationMode.entries.forEach { mode ->
                    val desc = when (mode) {
                        VideoRotationMode.AUTO -> "Follow device sensor rotation"
                        VideoRotationMode.PORTRAIT -> "Lock upright portrait viewing"
                        VideoRotationMode.LANDSCAPE -> "Lock widescreen landscape viewing"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onSelectMode(mode)
                                onDismiss()
                            }
                            .padding(vertical = 6.dp, horizontal = 4.dp)
                            .testTag("rotation_option_${mode.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = currentMode == mode,
                            onClick = {
                                onSelectMode(mode)
                                onDismiss()
                            },
                            colors = RadioButtonDefaults.colors(selectedColor = accent)
                        )
                        Column {
                            Text(mode.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(desc, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun VideoCustomizeToolsDialog(
    enabledTools: List<VideoPlayerToolId>,
    onSaveTools: (List<VideoPlayerToolId>) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppPreferences.current.accentColor
    val orderedTools = remember(enabledTools) {
        val current = enabledTools.toMutableList()
        val missing = VideoPlayerToolId.entries.filter { it !in current }
        mutableStateListOf<Pair<VideoPlayerToolId, Boolean>>().apply {
            current.forEach { add(it to true) }
            missing.forEach { add(it to false) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("video_customize_tools_dialog"),
        icon = { Icon(Icons.Default.Tune, contentDescription = null, tint = accent) },
        title = { Text("Customize Quick Tools", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(orderedTools, key = { _, item -> item.first.name }) { idx, (tool, checked) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                orderedTools[idx] = tool to !checked
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked -> orderedTools[idx] = tool to isChecked },
                            colors = CheckboxDefaults.colors(checkedColor = accent),
                            modifier = Modifier.testTag("customize_tool_checkbox_${tool.name.lowercase()}")
                        )
                        Text(
                            text = tool.title,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                if (idx > 0) {
                                    val moved = orderedTools.removeAt(idx)
                                    orderedTools.add(idx - 1, moved)
                                }
                            },
                            enabled = idx > 0,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = "Move ${tool.title} up", modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = {
                                if (idx < orderedTools.lastIndex) {
                                    val moved = orderedTools.removeAt(idx)
                                    orderedTools.add(idx + 1, moved)
                                }
                            },
                            enabled = idx < orderedTools.lastIndex,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = "Move ${tool.title} down", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val selected = orderedTools.filter { it.second }.map { it.first }
                    onSaveTools(selected)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                modifier = Modifier.testTag("customize_tools_save_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = {
                        orderedTools.clear()
                        VideoPlayerPreferences.DEFAULT_QUICK_TOOLS.forEach { orderedTools.add(it to true) }
                    }
                ) {
                    Text("Reset")
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

@Composable
fun VideoQueueSheetDialog(
    playbackState: VideoPlaybackState,
    onSelectVideo: (VideoItem) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppPreferences.current.accentColor
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("video_queue_dialog"),
        icon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = accent) },
        title = { Text("Up Next (${playbackState.queue.size})", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            if (playbackState.queue.isEmpty()) {
                Text("No queued videos.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(playbackState.queue, key = { it.normalizedPath }) { item ->
                        val isCurrent = item.normalizedPath == playbackState.currentVideo?.normalizedPath
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isCurrent) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectVideo(item)
                                    onDismiss()
                                }
                                .testTag("video_queue_item_${item.name}")
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                VideoThumbnailImage(
                                    video = item,
                                    contentDescription = item.title,
                                    modifier = Modifier
                                        .size(width = 68.dp, height = 42.dp)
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
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun EnhancedCastRemoteDialog(
    castState: VideoCastState,
    currentVideo: VideoItem?,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit,
    onRefreshDevices: () -> Unit,
    onSelectDevice: (VideoCastDevice) -> Unit,
    onReconnectLastDevice: () -> Unit,
    onToggleCastPlayPause: () -> Unit,
    onSeekCast: (Long) -> Unit,
    onCastVolumeChange: (Float) -> Unit,
    onToggleCastMute: () -> Unit,
    onToggleCastSubtitles: (Boolean) -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAppPreferences.current.accentColor

    DisposableEffect(Unit) {
        onStartDiscovery()
        onDispose { onStopDiscovery() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("cast_device_dialog"),
        icon = {
            Icon(
                imageVector = if (castState.isCasting) Icons.Default.CastConnected else Icons.Default.Cast,
                contentDescription = null,
                tint = accent
            )
        },
        title = { Text(stringResource(R.string.video_cast_to_tv), fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (castState.isCasting && castState.connectedDevice != null) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.14f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Tv, contentDescription = null, tint = accent)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Casting to ${castState.connectedDevice.name}",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (currentVideo != null) {
                                        Text(
                                            text = currentVideo.title,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            val dur = castState.castDurationMs.coerceAtLeast(1L)
                            val frac = (castState.castPositionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                            Slider(
                                value = frac,
                                onValueChange = { onSeekCast((it * dur).toLong()) },
                                colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("cast_seek_slider")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(formatVideoDuration(castState.castPositionMs), fontSize = 11.sp)
                                Text(formatVideoDuration(castState.castDurationMs), fontSize = 11.sp)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { onSeekCast((castState.castPositionMs - 10_000L).coerceAtLeast(0L)) }
                                ) {
                                    Icon(Icons.Default.Replay10, contentDescription = "Rewind 10s on TV")
                                }
                                IconButton(
                                    onClick = onToggleCastPlayPause,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(accent)
                                        .testTag("cast_remote_play_pause")
                                ) {
                                    Icon(
                                        imageVector = if (castState.castIsPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "Play or pause on TV",
                                        tint = Color.White
                                    )
                                }
                                IconButton(
                                    onClick = { onSeekCast(castState.castPositionMs + 10_000L) }
                                ) {
                                    Icon(Icons.Default.FastForward, contentDescription = "Forward 10s on TV")
                                }
                            }

                            // TV Volume control
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = onToggleCastMute, modifier = Modifier.size(40.dp)) {
                                    Icon(
                                        imageVector = if (castState.isCastMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = "Mute TV",
                                        tint = accent
                                    )
                                }
                                Slider(
                                    value = if (castState.isCastMuted) 0f else castState.castVolume,
                                    onValueChange = onCastVolumeChange,
                                    colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("cast_volume_slider")
                                )
                            }

                            // TV Subtitles toggle
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Subtitles, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("TV Subtitles", fontSize = 13.sp)
                                }
                                Switch(
                                    checked = castState.castSubtitlesEnabled,
                                    onCheckedChange = onToggleCastSubtitles,
                                    colors = SwitchDefaults.colors(checkedTrackColor = accent),
                                    modifier = Modifier.testTag("cast_subtitles_switch")
                                )
                            }

                            OutlinedButton(
                                onClick = onDisconnect,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("cast_disconnect_button")
                            ) {
                                Text("Disconnect TV", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else {
                    castState.statusMessage?.let { msg ->
                        Text(
                            text = msg,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("cast_status_message")
                        )
                    }

                    castState.lastConnectedDevice?.let { last ->
                        OutlinedButton(
                            onClick = onReconnectLastDevice,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cast_reconnect_button")
                        ) {
                            Icon(Icons.Default.CastConnected, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reconnect to ${last.name}", fontSize = 12.sp)
                        }
                    }

                    if (!castState.isCastFrameworkAvailable || castState.devices.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (castState.isDiscovering && castState.isCastFrameworkAvailable) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.dp,
                                    color = accent
                                )
                            }
                            Text(
                                text = stringResource(R.string.video_no_cast_devices),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("cast_empty_devices_message")
                            )
                        }
                    } else {
                        HorizontalDivider()
                        castState.devices.forEach { dev ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                    .clickable { onSelectDevice(dev) }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Tv, contentDescription = null, tint = accent)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = dev.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (dev.description.isNotBlank()) {
                                        Text(
                                            text = dev.description,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                                if (dev.isConnected) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = "Connected", tint = accent)
                                } else if (dev.isConnecting) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("Cast", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!castState.isCasting) {
                TextButton(
                    onClick = onRefreshDevices,
                    modifier = Modifier.testTag("cast_refresh_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Scan")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
