package com.example.ui.screens.music

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.model.StorageDevice
import com.example.data.music.MusicSettingsState
import com.example.data.music.MusicUiState
import com.example.widget.MusicWidgetUpdater

@Composable
fun MusicSettingsScreen(
    state: MusicUiState,
    onUpdateSettings: ((MusicSettingsState) -> MusicSettingsState) -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onCancelSleepTimer: () -> Unit,
    onRefreshConnections: () -> Unit,
    onClearMusicCache: () -> Long,
    onCheckUpdates: () -> String,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showLibraryFiltersDialog by remember { mutableStateOf(false) }
    var showHeadphoneDialog by remember { mutableStateOf(false) }
    var showBluetoothDialog by remember { mutableStateOf(false) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }
    var showAppInfoDialog by remember { mutableStateOf(false) }
    var updateResult by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        onRefreshConnections()
    }

    val timerSubtitle = state.sleepTimerRemainingSec?.let { sec ->
        val m = sec / 60
        val s = sec % 60
        "Active • %d:%02d remaining".format(m, s)
    } ?: "Off"

    val activeFilterCount = listOf(
        state.settings.hideShortClipsUnder30s,
        state.settings.hideSmallFilesUnder100Kb,
        state.settings.excludeVoiceRecordings
    ).count { it }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("music_settings_screen"),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Settings", color = MusicPalette.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Playback, audio & cache", color = MusicPalette.TextSecondary, fontSize = 12.sp)
        }

        // 1. PLAYBACK
        item {
            SettingsGroupCard(title = "Playback") {
                SettingsSwitchRow(
                    icon = Icons.Default.Animation,
                    title = "Playback animations",
                    subtitle = "Artwork pulse & transitions",
                    checked = state.settings.playbackAnimationsEnabled,
                    testTag = "music_setting_animations",
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(playbackAnimationsEnabled = enabled) }
                    }
                )
                SettingsDivider()
                SettingsActionRow(
                    icon = Icons.Default.Bedtime,
                    title = "Sleep timer",
                    subtitle = timerSubtitle,
                    highlightSubtitle = state.sleepTimerRemainingSec != null,
                    testTag = "music_setting_sleep_timer",
                    onClick = { showSleepTimerDialog = true }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Default.PlayCircleOutline,
                    title = "Background playback",
                    subtitle = "Play in background",
                    checked = state.settings.backgroundPlaybackEnabled,
                    testTag = "music_setting_bg_playback",
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(backgroundPlaybackEnabled = enabled) }
                    }
                )
            }
        }

        // 2. CONNECTIONS
        item {
            SettingsGroupCard(title = "Connections") {
                val btSummary = if (state.bluetoothStatus.isBluetoothConnected) {
                    "Connected: ${state.bluetoothStatus.bluetoothDeviceNames.joinToString(", ")}"
                } else {
                    "Output: ${state.bluetoothStatus.activeOutputLabel}"
                }
                SettingsActionRow(
                    icon = Icons.Default.BluetoothAudio,
                    title = "Bluetooth audio",
                    subtitle = btSummary,
                    highlightSubtitle = state.bluetoothStatus.isBluetoothConnected,
                    testTag = "music_setting_bluetooth",
                    onClick = { showBluetoothDialog = true }
                )
                SettingsDivider()
                val hpSummary = buildString {
                    append(if (state.settings.pauseOnHeadphoneDisconnect) "Pause on unplug" else "Keep playing")
                    append(" • ")
                    append(if (state.settings.autoPlayOnHeadphoneConnect) "Auto-play" else "Manual")
                }
                SettingsActionRow(
                    icon = Icons.Default.Headphones,
                    title = "Headphone behavior",
                    subtitle = hpSummary,
                    testTag = "music_setting_headphone",
                    onClick = { showHeadphoneDialog = true }
                )
            }
        }

        // 3. DISPLAY
        item {
            SettingsGroupCard(title = "Display") {
                SettingsSwitchRow(
                    icon = Icons.Default.Lyrics,
                    title = "Lyrics display",
                    subtitle = "Show .lrc & embedded lyrics",
                    checked = state.settings.lyricsDisplayEnabled,
                    testTag = "music_setting_lyrics",
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(lyricsDisplayEnabled = enabled) }
                    }
                )
                SettingsDivider()
                SettingsActionRow(
                    icon = Icons.Default.FilterList,
                    title = "Library filters",
                    subtitle = if (activeFilterCount == 0) {
                        "All ${state.rawTracksCount} tracks"
                    } else {
                        "$activeFilterCount active • ${state.allTracks.size}/${state.rawTracksCount}"
                    },
                    highlightSubtitle = activeFilterCount > 0,
                    testTag = "music_setting_library_filters",
                    onClick = { showLibraryFiltersDialog = true }
                )
                SettingsDivider()
                SettingsActionRow(
                    icon = Icons.Default.Widgets,
                    title = "Home screen widget",
                    subtitle = "Pin music player to phone home",
                    testTag = "music_setting_home_widget",
                    onClick = {
                        val launched = MusicWidgetUpdater.requestPinMusicWidget(context)
                        onShowMessage(
                            if (launched) "Pin widget prompt opened"
                            else "Long-press home screen > Widgets > LinkUp Music to add."
                        )
                    }
                )
            }
        }

        // 4. STORAGE
        item {
            SettingsGroupCard(title = "Storage") {
                SettingsActionRow(
                    icon = Icons.Default.SdStorage,
                    title = "Music cache",
                    subtitle = StorageDevice.formatBytes(state.musicCacheSizeBytes),
                    showChevron = false,
                    onClick = {}
                )
                SettingsDivider()
                SettingsActionRow(
                    icon = Icons.Default.CleaningServices,
                    title = "Clear music cache",
                    subtitle = "Clear cached artwork",
                    testTag = "music_setting_clear_cache",
                    onClick = { showClearCacheConfirm = true }
                )
            }
        }

        // 5. ABOUT
        item {
            SettingsGroupCard(title = "About") {
                SettingsActionRow(
                    icon = Icons.Default.Info,
                    title = "App info",
                    subtitle = "Media3 ExoPlayer",
                    testTag = "music_setting_app_info",
                    onClick = { showAppInfoDialog = true }
                )
                SettingsDivider()
                SettingsActionRow(
                    icon = Icons.Default.Info,
                    title = "Version",
                    subtitle = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    showChevron = false,
                    onClick = {}
                )
                SettingsDivider()
                SettingsActionRow(
                    icon = Icons.Default.SystemUpdate,
                    title = "Check updates",
                    subtitle = updateResult ?: "Tap to check status",
                    highlightSubtitle = updateResult != null,
                    testTag = "music_setting_check_updates",
                    onClick = {
                        val msg = onCheckUpdates()
                        updateResult = msg
                        onShowMessage(msg)
                    }
                )
            }
        }
    }

    if (showSleepTimerDialog) {
        val options = listOf(0 to "Off", 10 to "10 min", 15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "60 min")
        AlertDialog(
            onDismissRequest = { showSleepTimerDialog = false },
            containerColor = MusicPalette.SurfaceOpaque,
            titleContentColor = MusicPalette.TextPrimary,
            title = { Text("Sleep Timer", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    options.forEach { (mins, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MusicPalette.SurfaceElevated)
                                .clickable {
                                    if (mins == 0) {
                                        onCancelSleepTimer()
                                        onShowMessage("Sleep timer cancelled")
                                    } else {
                                        onSetSleepTimer(mins)
                                        onShowMessage("Sleep timer: $label")
                                    }
                                    showSleepTimerDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(label, color = MusicPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            if (mins == 0 && state.sleepTimerRemainingSec == null) {
                                Text("Active", color = MusicPalette.RedAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSleepTimerDialog = false }) {
                    Text("Close", color = MusicPalette.RedAccent, fontSize = 13.sp)
                }
            }
        )
    }

    if (showBluetoothDialog) {
        AlertDialog(
            onDismissRequest = { showBluetoothDialog = false },
            containerColor = MusicPalette.SurfaceOpaque,
            titleContentColor = MusicPalette.TextPrimary,
            title = { Text("Bluetooth Audio", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (state.bluetoothStatus.isBluetoothConnected) {
                            "Connected: ${state.bluetoothStatus.bluetoothDeviceNames.joinToString(", ")}"
                        } else {
                            "Output: ${state.bluetoothStatus.activeOutputLabel}"
                        },
                        color = MusicPalette.TextSecondary,
                        fontSize = 13.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-resume", color = MusicPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("Resume on connect", color = MusicPalette.TextSecondary, fontSize = 12.sp)
                        }
                        Switch(
                            checked = state.settings.bluetoothAutoResume,
                            onCheckedChange = { enabled ->
                                onUpdateSettings { it.copy(bluetoothAutoResume = enabled) }
                            },
                            colors = musicSwitchColors()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBluetoothDialog = false
                        try {
                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                        } catch (_: Exception) {
                            onShowMessage("Open Android Settings > Bluetooth.")
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MusicPalette.RedAccent,
                        contentColor = MusicPalette.OnAccent
                    ),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text("Bluetooth", fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBluetoothDialog = false }) {
                    Text("Close", color = MusicPalette.TextSecondary, fontSize = 13.sp)
                }
            }
        )
    }

    if (showHeadphoneDialog) {
        AlertDialog(
            onDismissRequest = { showHeadphoneDialog = false },
            containerColor = MusicPalette.SurfaceOpaque,
            titleContentColor = MusicPalette.TextPrimary,
            title = { Text("Headphones", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Pause on unplug", color = MusicPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("Stop when unplugged", color = MusicPalette.TextSecondary, fontSize = 12.sp)
                        }
                        Switch(
                            checked = state.settings.pauseOnHeadphoneDisconnect,
                            onCheckedChange = { enabled ->
                                onUpdateSettings { it.copy(pauseOnHeadphoneDisconnect = enabled) }
                            },
                            colors = musicSwitchColors()
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-play", color = MusicPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("Play on connect", color = MusicPalette.TextSecondary, fontSize = 12.sp)
                        }
                        Switch(
                            checked = state.settings.autoPlayOnHeadphoneConnect,
                            onCheckedChange = { enabled ->
                                onUpdateSettings { it.copy(autoPlayOnHeadphoneConnect = enabled) }
                            },
                            colors = musicSwitchColors()
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHeadphoneDialog = false }) {
                    Text("Done", color = MusicPalette.RedAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showLibraryFiltersDialog) {
        AlertDialog(
            onDismissRequest = { showLibraryFiltersDialog = false },
            containerColor = MusicPalette.SurfaceOpaque,
            titleContentColor = MusicPalette.TextPrimary,
            title = { Text("Library Filters", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterToggleRow(
                        title = "Hide < 30s",
                        subtitle = "Skip short clips",
                        checked = state.settings.hideShortClipsUnder30s,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(hideShortClipsUnder30s = enabled) }
                        }
                    )
                    FilterToggleRow(
                        title = "Hide < 100 KB",
                        subtitle = "Skip tiny files",
                        checked = state.settings.hideSmallFilesUnder100Kb,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(hideSmallFilesUnder100Kb = enabled) }
                        }
                    )
                    FilterToggleRow(
                        title = "No voice notes",
                        subtitle = "Hide recordings",
                        checked = state.settings.excludeVoiceRecordings,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(excludeVoiceRecordings = enabled) }
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLibraryFiltersDialog = false }) {
                    Text("Apply", color = MusicPalette.RedAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showClearCacheConfirm) {
        AlertDialog(
            onDismissRequest = { showClearCacheConfirm = false },
            containerColor = MusicPalette.SurfaceOpaque,
            titleContentColor = MusicPalette.TextPrimary,
            textContentColor = MusicPalette.TextSecondary,
            title = { Text("Clear Cache?", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
            text = { Text("Frees ${StorageDevice.formatBytes(state.musicCacheSizeBytes)} without deleting audio.", fontSize = 14.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        val freed = onClearMusicCache()
                        showClearCacheConfirm = false
                        onShowMessage(
                            if (freed > 0L) "Cleared ${StorageDevice.formatBytes(freed)}"
                            else "Cache already empty"
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MusicPalette.RedAccent,
                        contentColor = MusicPalette.OnAccent
                    ),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text("Clear", fontSize = 13.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheConfirm = false }) {
                    Text("Cancel", color = MusicPalette.TextSecondary, fontSize = 13.sp)
                }
            }
        )
    }

    if (showAppInfoDialog) {
        AlertDialog(
            onDismissRequest = { showAppInfoDialog = false },
            containerColor = MusicPalette.SurfaceOpaque,
            titleContentColor = MusicPalette.TextPrimary,
            textContentColor = MusicPalette.TextSecondary,
            title = { Text("Music Engine", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Media3 ExoPlayer", color = MusicPalette.TextPrimary, fontSize = 14.sp)
                    Text("MP3, M4A, AAC, FLAC, WAV, OGG, Opus, ID3 & .lrc", fontSize = 12.sp)
                    Text("${state.allTracks.size} tracks • ${state.playlists.size} playlists", fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppInfoDialog = false }) {
                    Text("OK", color = MusicPalette.RedAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title.uppercase(),
            color = MusicPalette.RedAccent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MusicPalette.SurfaceDark)
                .border(1.dp, MusicPalette.BorderSubtle, RoundedCornerShape(14.dp))
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        color = MusicPalette.BorderSubtle,
        modifier = Modifier.padding(horizontal = 12.dp)
    )
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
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
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MusicPalette.SurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MusicPalette.RedAccent, modifier = Modifier.size(19.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MusicPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = MusicPalette.TextSecondary, fontSize = 12.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = musicSwitchColors(),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    highlightSubtitle: Boolean = false,
    showChevron: Boolean = true,
    testTag: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (testTag != null) it.testTag(testTag) else it }
            .clickable(enabled = showChevron, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MusicPalette.SurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MusicPalette.RedAccent, modifier = Modifier.size(19.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MusicPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = subtitle,
                color = if (highlightSubtitle) MusicPalette.RedAccent else MusicPalette.TextSecondary,
                fontSize = 12.sp
            )
        }
        if (showChevron) {
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MusicPalette.TextSecondary, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun FilterToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MusicPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = MusicPalette.TextSecondary, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, colors = musicSwitchColors())
    }
}

@Composable
private fun musicSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = MusicPalette.OnAccent,
    checkedTrackColor = MusicPalette.RedAccent,
    uncheckedThumbColor = MusicPalette.TextSecondary,
    uncheckedTrackColor = MusicPalette.SurfaceElevated,
    uncheckedBorderColor = MusicPalette.BorderSubtle
)
