package com.example.ui.screens.videos

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.video.VideoLoopMode
import com.example.data.video.VideoPlaybackState

val VideoOrangeAccent = Color(0xFFFF7A00)
val VideoSheetBg = Color(0xFF0A0A0A)
val VideoTileBg = Color(0xFF161616)
val VideoDividerColor = Color(0xFF222222)
val VideoSecondaryText = Color(0xFF8E8E93)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPlayerOptionsSheet(
    playbackState: VideoPlaybackState,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onSelectSleepMinutes: (Int) -> Unit,
    onOpenCustomSleepTimer: () -> Unit,
    onSelectPlaybackModeRepeatPlaylist: () -> Unit,
    onSelectPlaybackModeSequence: () -> Unit,
    onSelectPlaybackModeRepeatOne: () -> Unit,
    onSelectPlaybackModeShuffle: () -> Unit,
    onOpenAudioTrack: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShare: () -> Unit,
    onOpenInfo: () -> Unit,
    onOpenGesture: () -> Unit,
    onOpenFeedback: () -> Unit,
    onOpenDelete: () -> Unit,
    onOpenCut: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val video = playbackState.currentVideo

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = VideoSheetBg,
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = Modifier.testTag("video_options_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Current Video Header
            if (video != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    VideoThumbnailImage(
                        video = video,
                        contentDescription = video.title,
                        modifier = Modifier
                            .size(width = 64.dp, height = 40.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = video.name,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = listOfNotNull(
                            video.resolutionLabel.takeIf { it.isNotBlank() },
                            video.formattedDuration,
                            video.formattedSize
                        ).joinToString(" • ")
                        Text(
                            text = meta,
                            color = VideoSecondaryText,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(color = VideoDividerColor)
            }

            // 1. Playback Timer
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = null,
                            tint = VideoOrangeAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Playback Timer",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    val activeSec = playbackState.sleepTimerRemainingSec
                    if (activeSec != null && activeSec > 0) {
                        Text(
                            text = "%02d:%02d left".format(activeSec / 60, activeSec % 60),
                            color = VideoOrangeAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                val remainingMinutesRounded = playbackState.sleepTimerRemainingSec?.let { (it + 59) / 60 }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TimerChip(
                        label = "Off",
                        selected = playbackState.sleepTimerRemainingSec == null,
                        testTag = "video_options_timer_off",
                        onClick = { onSelectSleepMinutes(0) }
                    )
                    listOf(15, 30, 45, 60).forEach { mins ->
                        TimerChip(
                            label = "${mins}m",
                            selected = remainingMinutesRounded == mins,
                            testTag = "video_options_timer_${mins}m",
                            onClick = { onSelectSleepMinutes(mins) }
                        )
                    }
                    TimerChip(
                        label = "Custom",
                        selected = remainingMinutesRounded != null && remainingMinutesRounded !in listOf(15, 30, 45, 60),
                        testTag = "video_options_timer_custom",
                        onClick = {
                            onDismiss()
                            onOpenCustomSleepTimer()
                        }
                    )
                }
            }

            // 2. Playback Mode (4 tiles)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Playback Mode",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                val isRepeatAll = playbackState.loopMode == VideoLoopMode.ALL && !playbackState.isShuffleEnabled
                val isSequence = playbackState.loopMode == VideoLoopMode.OFF && !playbackState.isShuffleEnabled
                val isRepeatOne = playbackState.loopMode == VideoLoopMode.ONE && !playbackState.isShuffleEnabled
                val isShuffle = playbackState.isShuffleEnabled

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PlaybackModeTile(
                        label = "Repeat List",
                        icon = Icons.Default.Repeat,
                        selected = isRepeatAll,
                        testTag = "video_options_mode_repeat_all",
                        onClick = onSelectPlaybackModeRepeatPlaylist,
                        modifier = Modifier.weight(1f)
                    )
                    PlaybackModeTile(
                        label = "Sequence",
                        icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                        selected = isSequence,
                        testTag = "video_options_mode_sequence",
                        onClick = onSelectPlaybackModeSequence,
                        modifier = Modifier.weight(1f)
                    )
                    PlaybackModeTile(
                        label = "Repeat One",
                        icon = Icons.Default.RepeatOne,
                        selected = isRepeatOne,
                        testTag = "video_options_mode_repeat_one",
                        onClick = onSelectPlaybackModeRepeatOne,
                        modifier = Modifier.weight(1f)
                    )
                    PlaybackModeTile(
                        label = "Shuffle",
                        icon = Icons.Default.Shuffle,
                        selected = isShuffle,
                        testTag = "video_options_mode_shuffle",
                        onClick = onSelectPlaybackModeShuffle,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            HorizontalDivider(color = VideoDividerColor)

            // 3. 10-Item Function Grid (2 rows × 5 columns)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Player Tools",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OptionGridItem(
                        icon = Icons.Default.Audiotrack,
                        label = "Audio Track",
                        testTag = "video_options_grid_audio",
                        onClick = { onDismiss(); onOpenAudioTrack() },
                        modifier = Modifier.weight(1f)
                    )
                    OptionGridItem(
                        icon = Icons.Default.Equalizer,
                        label = "Equalizer",
                        testTag = "video_options_grid_equalizer",
                        onClick = { onDismiss(); onOpenEqualizer() },
                        modifier = Modifier.weight(1f)
                    )
                    OptionGridItem(
                        icon = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        label = "Favorite",
                        isActive = isFavorite,
                        testTag = "video_options_grid_favorite",
                        onClick = onToggleFavorite,
                        modifier = Modifier.weight(1f)
                    )
                    OptionGridItem(
                        icon = Icons.Default.Share,
                        label = "Share",
                        testTag = "video_options_grid_share",
                        onClick = { onDismiss(); onShare() },
                        modifier = Modifier.weight(1f)
                    )
                    OptionGridItem(
                        icon = Icons.Default.Info,
                        label = "Info",
                        testTag = "video_options_grid_info",
                        onClick = { onDismiss(); onOpenInfo() },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OptionGridItem(
                        icon = Icons.Default.Swipe,
                        label = "Gesture",
                        testTag = "video_options_grid_gesture",
                        onClick = { onDismiss(); onOpenGesture() },
                        modifier = Modifier.weight(1f)
                    )
                    OptionGridItem(
                        icon = Icons.Default.Feedback,
                        label = "Feedback",
                        testTag = "video_options_grid_feedback",
                        onClick = { onDismiss(); onOpenFeedback() },
                        modifier = Modifier.weight(1f)
                    )
                    OptionGridItem(
                        icon = Icons.Default.DeleteOutline,
                        label = "Delete",
                        testTag = "video_options_grid_delete",
                        onClick = { onDismiss(); onOpenDelete() },
                        modifier = Modifier.weight(1f)
                    )
                    OptionGridItem(
                        icon = Icons.Default.ContentCut,
                        label = "Cut",
                        testTag = "video_options_grid_cut",
                        onClick = { onDismiss(); onOpenCut() },
                        modifier = Modifier.weight(1f)
                    )
                    OptionGridItem(
                        icon = Icons.Default.Settings,
                        label = "Settings",
                        testTag = "video_options_grid_settings",
                        onClick = { onDismiss(); onOpenSettings() },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun TimerChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) VideoOrangeAccent.copy(alpha = 0.2f) else VideoTileBg,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .height(48.dp)
            .border(
                width = 1.dp,
                color = if (selected) VideoOrangeAccent else Color(0xFF2C2C2E),
                shape = RoundedCornerShape(12.dp)
            )
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            Text(
                text = label,
                color = if (selected) VideoOrangeAccent else Color.White,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@Composable
private fun PlaybackModeTile(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) VideoOrangeAccent.copy(alpha = 0.18f) else VideoTileBg,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .height(68.dp)
            .border(
                width = 1.dp,
                color = if (selected) VideoOrangeAccent else Color(0xFF262629),
                shape = RoundedCornerShape(14.dp)
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) VideoOrangeAccent else Color.White,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                color = if (selected) VideoOrangeAccent else Color.White,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun OptionGridItem(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = false
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(if (isActive) VideoOrangeAccent.copy(alpha = 0.22f) else VideoTileBg)
                .border(
                    width = 1.dp,
                    color = if (isActive) VideoOrangeAccent else Color(0xFF262629),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isActive) VideoOrangeAccent else Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            color = if (isActive) VideoOrangeAccent else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
