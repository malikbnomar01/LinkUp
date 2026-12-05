package com.example.ui.screens.videos

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AppSettings
import com.example.data.music.MusicSettingsState
import java.io.File

private val SettingsDividerColor = Color(0xFF1F1F1F)

@Composable
fun VideoPlayerSettingsScreen(
    appSettings: AppSettings,
    musicSettings: MusicSettingsState,
    onBack: () -> Unit,
    onSetResumeVideoPlayback: (Boolean) -> Unit,
    onSetAutoplayVideoMobileData: (Boolean) -> Unit,
    onSetShowVideoHistory: (Boolean) -> Unit,
    onSetVideoOrientationPref: (String) -> Unit,
    onUpdateMusicSettings: ((MusicSettingsState) -> MusicSettingsState) -> Unit,
    onSetDownloadWithMobileData: (Boolean) -> Unit,
    onSetMaxSimultaneousDownloads: (Int) -> Unit,
    onSetDownloadPath: (String) -> Unit,
    onSetPrivateWebBrowsing: (Boolean) -> Unit,
    onSetShowHiddenSpace: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showOrientationDialog by remember { mutableStateOf(false) }
    var showSimultaneousDialog by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val resolvedPath = resolveTreeUriToPath(treeUri)
            onSetDownloadPath(resolvedPath)
        }
    }

    BackHandler(enabled = true) { onBack() }

    Surface(
        color = Color.Black,
        contentColor = Color.White,
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("video_player_settings_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            // Fixed Top Navigation Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("video_settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Text(
                    text = "Settings",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            HorizontalDivider(color = SettingsDividerColor)

            // Vertically Scrollable Sections
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("video_settings_list")
            ) {
                // SECTION A: PLAY
                item {
                    SettingsSectionHeader("Play")
                    VideoSettingsSwitchRow(
                        title = "Resume Playing Video",
                        subtitle = "Continue from the last watched position",
                        checked = appSettings.resumeVideoPlayback,
                        testTag = "vsettings_resume_video",
                        onCheckedChange = onSetResumeVideoPlayback
                    )
                    SettingsRowDivider()
                    VideoSettingsSwitchRow(
                        title = "Autoplay Videos with Mobile Data",
                        subtitle = "Allow automatic playback when on cellular network",
                        checked = appSettings.autoplayVideoMobileData,
                        testTag = "vsettings_autoplay_mobile",
                        onCheckedChange = onSetAutoplayVideoMobileData
                    )
                    SettingsRowDivider()
                    VideoSettingsSwitchRow(
                        title = "Show Video Playback History",
                        subtitle = "Display watch progress & recently played indicators",
                        checked = appSettings.showVideoHistory,
                        testTag = "vsettings_show_history",
                        onCheckedChange = onSetShowVideoHistory
                    )
                    SettingsRowDivider()
                    val orientationLabel = when (appSettings.videoOrientationPreference) {
                        "FOLLOW_SYSTEM" -> "Follow System"
                        "PORTRAIT" -> "Portrait"
                        "LANDSCAPE" -> "Landscape"
                        else -> "Auto Rotate"
                    }
                    VideoSettingsActionRow(
                        title = "Video Playback Orientation",
                        subtitle = orientationLabel,
                        testTag = "vsettings_orientation",
                        onClick = { showOrientationDialog = true }
                    )
                    HorizontalDivider(color = SettingsDividerColor)
                }

                // SECTION B: MUSIC
                item {
                    SettingsSectionHeader("Music")
                    VideoSettingsSwitchRow(
                        title = "Crossfade",
                        subtitle = "Smooth volume fade transitions between tracks",
                        checked = musicSettings.crossfadeEnabled,
                        testTag = "vsettings_music_crossfade",
                        onCheckedChange = { enabled ->
                            onUpdateMusicSettings { it.copy(crossfadeEnabled = enabled) }
                        }
                    )
                    SettingsRowDivider()

                    // Crossfade Length Slider
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Crossfade Length",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "%.1fs".format(musicSettings.crossfadeLengthMs / 1000f),
                                color = if (musicSettings.crossfadeEnabled) VideoOrangeAccent else VideoSecondaryText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.testTag("vsettings_crossfade_length_value")
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Slider(
                            value = musicSettings.crossfadeLengthMs.toFloat(),
                            onValueChange = { ms ->
                                onUpdateMusicSettings { it.copy(crossfadeLengthMs = ms.toInt().coerceIn(500, 12000)) }
                            },
                            valueRange = 500f..12000f,
                            enabled = musicSettings.crossfadeEnabled,
                            colors = SliderDefaults.colors(
                                thumbColor = VideoOrangeAccent,
                                activeTrackColor = VideoOrangeAccent,
                                inactiveTrackColor = Color(0xFF3A3A3C),
                                disabledThumbColor = VideoSecondaryText,
                                disabledActiveTrackColor = Color(0xFF3A3A3C)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("vsettings_crossfade_slider")
                        )
                    }
                    SettingsRowDivider()

                    VideoSettingsSwitchRow(
                        title = "Auto Match Online Lyrics",
                        subtitle = "Automatically retrieve missing song lyrics online",
                        checked = musicSettings.autoMatchOnlineLyrics,
                        testTag = "vsettings_music_online_lyrics",
                        onCheckedChange = { enabled ->
                            onUpdateMusicSettings { it.copy(autoMatchOnlineLyrics = enabled) }
                        }
                    )
                    SettingsRowDivider()
                    VideoSettingsSwitchRow(
                        title = "Music on Lockscreen",
                        subtitle = "Show playback controls on lock screen",
                        checked = musicSettings.musicOnLockscreen,
                        testTag = "vsettings_music_lockscreen",
                        onCheckedChange = { enabled ->
                            onUpdateMusicSettings { it.copy(musicOnLockscreen = enabled) }
                        }
                    )
                    SettingsRowDivider()
                    VideoSettingsSwitchRow(
                        title = "Notifications for New Music Files",
                        subtitle = "Alert when new audio files are detected",
                        checked = musicSettings.newMusicNotifications,
                        testTag = "vsettings_music_new_notifications",
                        onCheckedChange = { enabled ->
                            onUpdateMusicSettings { it.copy(newMusicNotifications = enabled) }
                        }
                    )
                    SettingsRowDivider()
                    VideoSettingsSwitchRow(
                        title = "Show Music Videos in Audio Lists",
                        subtitle = "Include video soundtracks alongside music library",
                        checked = musicSettings.showMusicVideosInAudioLists,
                        testTag = "vsettings_music_show_mv",
                        onCheckedChange = { enabled ->
                            onUpdateMusicSettings { it.copy(showMusicVideosInAudioLists = enabled) }
                        }
                    )
                    SettingsRowDivider()
                    VideoSettingsSwitchRow(
                        title = "Play Simultaneously with Other Apps",
                        subtitle = "Keep audio playing alongside other media apps",
                        checked = musicSettings.playSimultaneouslyWithOtherApps,
                        testTag = "vsettings_music_simultaneous",
                        onCheckedChange = { enabled ->
                            onUpdateMusicSettings { it.copy(playSimultaneouslyWithOtherApps = enabled) }
                        }
                    )
                    HorizontalDivider(color = SettingsDividerColor)
                }

                // SECTION C: DOWNLOAD
                item {
                    SettingsSectionHeader("Download")
                    VideoSettingsSwitchRow(
                        title = "Download with Mobile Data",
                        subtitle = "Allow file & media downloads over cellular connection",
                        checked = !appSettings.wifiOnlyTransfers,
                        testTag = "vsettings_download_mobile_data",
                        onCheckedChange = onSetDownloadWithMobileData
                    )
                    SettingsRowDivider()
                    VideoSettingsActionRow(
                        title = "Simultaneous Downloads",
                        subtitle = "${appSettings.maxSimultaneousDownloads} active transfers",
                        testTag = "vsettings_simultaneous_downloads",
                        onClick = { showSimultaneousDialog = true }
                    )
                    SettingsRowDivider()
                    VideoSettingsActionRow(
                        title = "Download Path",
                        subtitle = appSettings.defaultDownloadPath.ifBlank { "/storage/emulated/0/Linkup/Downloaded" },
                        testTag = "vsettings_download_path",
                        onClick = {
                            runCatching { folderPicker.launch(null) }
                        }
                    )
                    HorizontalDivider(color = SettingsDividerColor)
                }

                // SECTION D: PRIVATE
                item {
                    SettingsSectionHeader("Private")
                    VideoSettingsSwitchRow(
                        title = "Private Web Browsing",
                        subtitle = "Do not record search or browsing history",
                        checked = appSettings.incognitoBrowsing,
                        testTag = "vsettings_private_browsing",
                        onCheckedChange = onSetPrivateWebBrowsing
                    )
                    SettingsRowDivider()
                    VideoSettingsSwitchRow(
                        title = "Show Hidden Files",
                        subtitle = "Display dot-prefixed hidden files and folders in file browser",
                        checked = appSettings.showHiddenFiles,
                        testTag = "vsettings_show_hidden_space",
                        onCheckedChange = onSetShowHiddenSpace
                    )
                    Spacer(modifier = Modifier.height(32.dp))
                }
            }
        }
    }

    if (showOrientationDialog) {
        val options = listOf(
            "FOLLOW_SYSTEM" to "Follow System",
            "AUTO" to "Auto Rotate",
            "PORTRAIT" to "Portrait",
            "LANDSCAPE" to "Landscape"
        )
        AlertDialog(
            onDismissRequest = { showOrientationDialog = false },
            containerColor = Color(0xFF141414),
            titleContentColor = Color.White,
            textContentColor = Color.White,
            modifier = Modifier.testTag("vsettings_orientation_dialog"),
            title = { Text("Video Playback Orientation", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    options.forEach { (key, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onSetVideoOrientationPref(key)
                                    showOrientationDialog = false
                                }
                                .padding(vertical = 6.dp)
                                .testTag("vsettings_orientation_opt_${key.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = appSettings.videoOrientationPreference == key,
                                onClick = {
                                    onSetVideoOrientationPref(key)
                                    showOrientationDialog = false
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = VideoOrangeAccent)
                            )
                            Text(label, color = Color.White, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOrientationDialog = false }) {
                    Text("Close", color = VideoOrangeAccent)
                }
            }
        )
    }

    if (showSimultaneousDialog) {
        val counts = listOf(1, 2, 3, 5, 10)
        AlertDialog(
            onDismissRequest = { showSimultaneousDialog = false },
            containerColor = Color(0xFF141414),
            titleContentColor = Color.White,
            textContentColor = Color.White,
            modifier = Modifier.testTag("vsettings_simultaneous_dialog"),
            title = { Text("Simultaneous Downloads", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    counts.forEach { count ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onSetMaxSimultaneousDownloads(count)
                                    showSimultaneousDialog = false
                                }
                                .padding(vertical = 6.dp)
                                .testTag("vsettings_simultaneous_opt_$count"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = appSettings.maxSimultaneousDownloads == count,
                                onClick = {
                                    onSetMaxSimultaneousDownloads(count)
                                    showSimultaneousDialog = false
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = VideoOrangeAccent)
                            )
                            Text(
                                text = if (count == 1) "1 file at a time" else "$count files simultaneously",
                                color = Color.White,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSimultaneousDialog = false }) {
                    Text("Close", color = VideoOrangeAccent)
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        color = VideoOrangeAccent,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp)
    )
}

@Composable
private fun SettingsRowDivider() {
    HorizontalDivider(
        color = SettingsDividerColor,
        modifier = Modifier.padding(horizontal = 20.dp)
    )
}

@Composable
private fun VideoSettingsSwitchRow(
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
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = VideoSecondaryText,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = VideoOrangeAccent,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color(0xFF3A3A3C),
                uncheckedBorderColor = Color.Transparent
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun VideoSettingsActionRow(
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = VideoSecondaryText,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = title,
            tint = VideoSecondaryText
        )
    }
}

private fun resolveTreeUriToPath(treeUri: Uri): String {
    return runCatching {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val split = docId.split(":")
        val type = split.getOrNull(0).orEmpty()
        val relPath = split.getOrNull(1).orEmpty()
        if (type.equals("primary", ignoreCase = true)) {
            val base = Environment.getExternalStorageDirectory().absolutePath
            if (relPath.isBlank()) base else File(base, relPath).absolutePath
        } else {
            treeUri.toString()
        }
    }.getOrElse { treeUri.toString() }
}
