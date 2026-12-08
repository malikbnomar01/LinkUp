package com.example.ui.screens.videos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Surface
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.processing.ToolResult
import com.example.data.video.VideoAspectRatioMode
import com.example.data.video.VideoGesturePreferences
import com.example.data.video.VideoItem
import com.example.data.video.formatVideoDuration
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@Composable
fun VideoVolumeControlDialog(
    volume: Float,
    isMuted: Boolean,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141414),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        modifier = Modifier.testTag("video_volume_dialog"),
        icon = {
            Icon(
                imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = null,
                tint = VideoOrangeAccent
            )
        },
        title = { Text("Volume", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isMuted) "Muted" else "Level: ${(volume * 100).roundToInt()}%",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                    TextButton(
                        onClick = onToggleMute,
                        modifier = Modifier.testTag("video_volume_mute_toggle")
                    ) {
                        Text(
                            text = if (isMuted) "Unmute" else "Mute",
                            color = VideoOrangeAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Slider(
                    value = if (isMuted) 0f else volume.coerceIn(0f, 1f),
                    onValueChange = { onVolumeChange(it) },
                    colors = SliderDefaults.colors(
                        thumbColor = VideoOrangeAccent,
                        activeTrackColor = VideoOrangeAccent,
                        inactiveTrackColor = Color(0xFF3A3A3C)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("video_volume_slider")
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = VideoOrangeAccent, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun VideoAspectRatioDialog(
    currentMode: VideoAspectRatioMode,
    onSelectMode: (VideoAspectRatioMode) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141414),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        modifier = Modifier.testTag("video_aspect_ratio_dialog"),
        icon = { Icon(Icons.Default.AspectRatio, contentDescription = null, tint = VideoOrangeAccent) },
        title = { Text("Aspect Ratio & Fit", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                VideoAspectRatioMode.entries.forEach { mode ->
                    val desc = when (mode) {
                        VideoAspectRatioMode.FIT -> "Best fit without cropping"
                        VideoAspectRatioMode.FILL -> "Zoom to fill screen"
                        VideoAspectRatioMode.STRETCH -> "Stretch to fill frame"
                        VideoAspectRatioMode.RATIO_16_9 -> "Lock 16:9 widescreen"
                        VideoAspectRatioMode.RATIO_4_3 -> "Lock 4:3 classic frame"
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
                            .testTag("aspect_option_${mode.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = currentMode == mode,
                            onClick = {
                                onSelectMode(mode)
                                onDismiss()
                            },
                            colors = RadioButtonDefaults.colors(selectedColor = VideoOrangeAccent)
                        )
                        Column {
                            Text(mode.label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(desc, color = VideoSecondaryText, fontSize = 11.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = VideoOrangeAccent)
            }
        }
    )
}

@Composable
fun VideoGestureSettingsDialog(
    prefs: VideoGesturePreferences,
    onUpdatePrefs: (VideoGesturePreferences) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141414),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        modifier = Modifier.testTag("video_gesture_dialog"),
        icon = { Icon(Icons.Default.Swipe, contentDescription = null, tint = VideoOrangeAccent) },
        title = { Text("Gesture Controls", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GestureToggleRow(
                    title = "Brightness Swipe",
                    subtitle = "Drag up/down on left side",
                    checked = prefs.brightnessSwipeEnabled,
                    testTag = "gesture_toggle_brightness",
                    onCheckedChange = { onUpdatePrefs(prefs.copy(brightnessSwipeEnabled = it)) }
                )
                GestureToggleRow(
                    title = "Volume Swipe",
                    subtitle = "Drag up/down on right side",
                    checked = prefs.volumeSwipeEnabled,
                    testTag = "gesture_toggle_volume",
                    onCheckedChange = { onUpdatePrefs(prefs.copy(volumeSwipeEnabled = it)) }
                )
                GestureToggleRow(
                    title = "Horizontal Seek Swipe",
                    subtitle = "Slide left/right across video",
                    checked = prefs.seekSwipeEnabled,
                    testTag = "gesture_toggle_seek",
                    onCheckedChange = { onUpdatePrefs(prefs.copy(seekSwipeEnabled = it)) }
                )
                GestureToggleRow(
                    title = "Double-Tap Skip (±10s)",
                    subtitle = "Double-tap left or right edge",
                    checked = prefs.doubleTapSeekEnabled,
                    testTag = "gesture_toggle_double_tap",
                    onCheckedChange = { onUpdatePrefs(prefs.copy(doubleTapSeekEnabled = it)) }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = VideoOrangeAccent, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun GestureToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = VideoSecondaryText, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = VideoOrangeAccent,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color(0xFF3A3A3C)
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoFeedbackDialog(
    onSubmitFeedback: (category: String, details: String) -> Unit,
    onDismiss: () -> Unit
) {
    val categories = listOf("Playback Issue", "Audio / Sync", "Subtitles", "UI / Controls")
    var selectedCategory by remember { mutableStateOf(categories.first()) }
    var details by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141414),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        modifier = Modifier.testTag("video_feedback_dialog"),
        icon = { Icon(Icons.Default.Feedback, contentDescription = null, tint = VideoOrangeAccent) },
        title = { Text("Feedback & Report", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Describe the issue so LinkUp can save a diagnostic log for sharing.",
                    color = VideoSecondaryText,
                    fontSize = 12.sp
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        val selected = selectedCategory == cat
                        FilterChip(
                            selected = selected,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = VideoOrangeAccent,
                                selectedLabelColor = Color.White,
                                containerColor = VideoTileBg,
                                labelColor = Color.White
                            )
                        )
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text("What happened?", color = VideoSecondaryText) },
                    minLines = 3,
                    maxLines = 5,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = VideoOrangeAccent,
                        unfocusedBorderColor = Color(0xFF3A3A3C)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("video_feedback_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmitFeedback(selectedCategory, details)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = VideoOrangeAccent),
                modifier = Modifier.testTag("video_feedback_submit_button")
            ) {
                Text("Save Report", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = VideoSecondaryText)
            }
        }
    )
}

@Composable
fun VideoDeleteConfirmDialog(
    video: VideoItem,
    onConfirmMoveToTrash: (VideoItem) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141414),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        modifier = Modifier.testTag("video_delete_confirm_dialog"),
        icon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = Color(0xFFFF453A)) },
        title = { Text("Move Video to Trash?", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Text(
                text = "\"${video.name}\" will be moved to LinkUp Trash. You can restore or permanently delete it later.",
                color = VideoSecondaryText,
                fontSize = 13.sp
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirmMoveToTrash(video)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF453A)),
                modifier = Modifier.testTag("video_delete_confirm_button")
            ) {
                Text("Move to Trash", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.White)
            }
        }
    )
}

@Composable
fun VideoCutTrimmerDialog(
    video: VideoItem,
    totalDurationMs: Long,
    onTrimVideo: suspend (VideoItem, Long, Long) -> ToolResult<File>,
    onDismiss: () -> Unit
) {
    val effectiveDuration = totalDurationMs.coerceAtLeast(video.durationMs).coerceAtLeast(2_000L)
    val scope = rememberCoroutineScope()
    var range by remember(video.normalizedPath, effectiveDuration) {
        mutableStateOf(0f..1f)
    }
    var isProcessing by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }

    val startMs = (range.start * effectiveDuration).toLong().coerceIn(0L, effectiveDuration - 500L)
    val endMs = (range.endInclusive * effectiveDuration).toLong().coerceIn(startMs + 500L, effectiveDuration)

    Dialog(
        onDismissRequest = { if (!isProcessing) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xFF141414),
            contentColor = Color.White,
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 380.dp)
                .testTag("video_cut_trimmer_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.ContentCut, contentDescription = null, tint = VideoOrangeAccent)
                    Text("Cut Video Clip", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                Text(
                    text = video.name,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Start: ${formatVideoDuration(startMs)}", color = VideoOrangeAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("Clip: ${formatVideoDuration(endMs - startMs)}", color = Color.White, fontSize = 12.sp)
                    Text("End: ${formatVideoDuration(endMs)}", color = VideoOrangeAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("video_cut_range_slider"),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val minSpan = (1_000f / effectiveDuration.toFloat()).coerceIn(0.02f, 0.25f)
                    Slider(
                        value = range.start,
                        onValueChange = { nextStart ->
                            val clampedStart = nextStart.coerceIn(0f, (range.endInclusive - minSpan).coerceAtLeast(0f))
                            range = clampedStart..range.endInclusive
                        },
                        enabled = !isProcessing,
                        colors = SliderDefaults.colors(
                            thumbColor = VideoOrangeAccent,
                            activeTrackColor = VideoOrangeAccent,
                            inactiveTrackColor = Color(0xFF3A3A3C)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Slider(
                        value = range.endInclusive,
                        onValueChange = { nextEnd ->
                            val clampedEnd = nextEnd.coerceIn((range.start + minSpan).coerceAtMost(1f), 1f)
                            range = range.start..clampedEnd
                        },
                        enabled = !isProcessing,
                        colors = SliderDefaults.colors(
                            thumbColor = VideoOrangeAccent,
                            activeTrackColor = VideoOrangeAccent,
                            inactiveTrackColor = Color(0xFF3A3A3C)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (isProcessing) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            color = VideoOrangeAccent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Trimming video…", color = VideoSecondaryText, fontSize = 12.sp)
                    }
                }
                statusText?.let { msg ->
                    Text(msg, color = VideoOrangeAccent, fontSize = 12.sp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !isProcessing
                    ) {
                        Text("Close", color = Color.White)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            isProcessing = true
                            statusText = null
                            scope.launch {
                                when (val res = onTrimVideo(video, startMs, endMs)) {
                                    is ToolResult.Success -> {
                                        statusText = "Saved trimmed clip: ${res.data.name}"
                                    }
                                    is ToolResult.Error -> {
                                        statusText = res.message
                                    }
                                }
                                isProcessing = false
                            }
                        },
                        enabled = !isProcessing,
                        colors = ButtonDefaults.buttonColors(containerColor = VideoOrangeAccent),
                        modifier = Modifier.testTag("video_cut_export_button")
                    ) {
                        Text("Export Trim", color = Color.White)
                    }
                }
            }
        }
    }
}
