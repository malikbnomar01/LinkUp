package com.example.ui.screens.videos

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.local.AppSettings
import com.example.data.music.MusicSettingsState
import com.example.data.processing.ToolResult
import com.example.data.video.VideoAspectRatioMode
import com.example.data.video.VideoCastDevice
import com.example.data.video.VideoCastState
import com.example.data.video.VideoCategory
import com.example.data.video.VideoGesturePreferences
import com.example.data.video.VideoItem
import com.example.data.video.VideoLoopMode
import com.example.data.video.VideoPlaybackState
import com.example.data.video.VideoPlayerToolId
import com.example.data.video.VideoRotationMode
import com.example.data.video.VideoSubtitleStyle
import com.example.util.ShareHelper
import java.io.File

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun SharedVideoPlayerScreen(
    playbackState: VideoPlaybackState,
    castState: VideoCastState,
    exoPlayerProvider: () -> ExoPlayer?,
    onBackWithoutBackground: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleControls: () -> Unit,
    onInteractionKeepAlive: () -> Unit,
    onSelectSubtitle: (String?) -> Unit,
    onStartCastDiscovery: () -> Unit,
    onStopCastDiscovery: () -> Unit,
    onRefreshCastDevices: () -> Unit,
    onSelectCastDevice: (VideoCastDevice) -> Unit,
    onToggleCastPlayPause: () -> Unit,
    onSeekCast: (Long) -> Unit,
    onDisconnectCast: () -> Unit,
    onPlayInBackground: () -> Unit,
    onSelectQueueVideo: (VideoItem) -> Unit,
    onStartFromBeginning: () -> Unit,
    onAssignCategory: (VideoItem, VideoCategory) -> Unit,
    onShareVideo: (VideoItem) -> Unit,
    modifier: Modifier = Modifier,
    audioSessionIdProvider: () -> Int = { C.AUDIO_SESSION_ID_UNSET },
    hasPreviousVideo: Boolean = playbackState.queue.size > 1,
    hasNextVideo: Boolean = playbackState.queue.size > 1,
    onSkipPrevious: () -> Unit = {},
    onSkipNext: () -> Unit = {},
    onBrightnessChange: (Float) -> Unit = {},
    onToggleLock: () -> Unit = {},
    onToggleNightMode: () -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onCycleLoopMode: () -> Unit = {},
    onSetLoopMode: (VideoLoopMode) -> Unit = {},
    onStartSleepTimer: (Int) -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    onSetAbRepeatStart: (Long) -> Unit = {},
    onSetAbRepeatEnd: (Long) -> Unit = {},
    onClearAbRepeat: () -> Unit = {},
    onSelectRotationMode: (VideoRotationMode) -> Unit = {},
    onSelectAspectRatioMode: (VideoAspectRatioMode) -> Unit = {},
    onToggleAudioOnlyMode: () -> Unit = {},
    onEnterPipMode: () -> Unit = {},
    onSaveQuickTools: (List<VideoPlayerToolId>) -> Unit = {},
    onSelectAudioTrack: (String?) -> Unit = {},
    onAttachExternalSubtitle: (Uri) -> Unit = {},
    onSubtitleStyleChange: (VideoSubtitleStyle) -> Unit = {},
    onSubtitleOffsetChange: (Long) -> Unit = {},
    onUpdateGesturePrefs: (VideoGesturePreferences) -> Unit = {},
    onSaveFeedbackReport: (String, String) -> File? = { _, _ -> null },
    favoritePaths: Set<String> = emptySet(),
    onToggleFavoriteVideo: (VideoItem) -> Unit = {},
    onMoveVideoToTrash: (VideoItem) -> Unit = {},
    onTrimVideo: suspend (VideoItem, Long, Long) -> ToolResult<File> = { _, _, _ -> ToolResult.Error("Trimming unavailable") },
    appSettings: AppSettings = AppSettings(),
    musicSettings: MusicSettingsState = MusicSettingsState(),
    onSetResumeVideoPlayback: (Boolean) -> Unit = {},
    onSetAutoplayVideoMobileData: (Boolean) -> Unit = {},
    onSetShowVideoHistory: (Boolean) -> Unit = {},
    onSetVideoOrientationPref: (String) -> Unit = {},
    onUpdateMusicSettings: ((MusicSettingsState) -> MusicSettingsState) -> Unit = {},
    onSetDownloadWithMobileData: (Boolean) -> Unit = {},
    onSetMaxSimultaneousDownloads: (Int) -> Unit = {},
    onSetDownloadPath: (String) -> Unit = {},
    onSetPrivateWebBrowsing: (Boolean) -> Unit = {},
    onSetShowHiddenSpace: (Boolean) -> Unit = {},
    onMinimizeToBackground: () -> Unit = onPlayInBackground,
    onReconnectCast: () -> Unit = {},
    onCastVolumeChange: (Float) -> Unit = {},
    onToggleCastMute: () -> Unit = {},
    onToggleCastSubtitles: (Boolean) -> Unit = {},
    onPauseAutoHideForDialog: (Boolean) -> Unit = {}
) {
    val currentVideo = playbackState.currentVideo
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }

    var showSpeedDialog by remember { mutableStateOf(false) }
    var showOptionsBottomSheet by remember { mutableStateOf(false) }
    var showAudioSubDialog by remember { mutableStateOf(false) }
    var audioSubInitialTab by remember { mutableIntStateOf(1) }
    var showCastDialog by remember { mutableStateOf(false) }
    var showDetailsDialog by remember { mutableStateOf(false) }
    var showAbRepeatDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showEqualizerDialog by remember { mutableStateOf(false) }
    var showRotationDialog by remember { mutableStateOf(false) }
    var showAspectRatioDialog by remember { mutableStateOf(false) }
    var showVolumeDialog by remember { mutableStateOf(false) }
    var showGestureDialog by remember { mutableStateOf(false) }
    var showFeedbackDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showCutTrimmerDialog by remember { mutableStateOf(false) }
    var showCustomizeToolsDialog by remember { mutableStateOf(false) }
    var showQueueDialog by remember { mutableStateOf(false) }
    var showVideoSettingsScreen by remember { mutableStateOf(false) }

    val anyModalOpen = showSpeedDialog || showOptionsBottomSheet || showAudioSubDialog ||
        showCastDialog || showDetailsDialog || showAbRepeatDialog || showSleepTimerDialog ||
        showEqualizerDialog || showRotationDialog || showAspectRatioDialog || showVolumeDialog ||
        showGestureDialog || showFeedbackDialog || showDeleteConfirmDialog || showCutTrimmerDialog ||
        showCustomizeToolsDialog || showQueueDialog || showVideoSettingsScreen

    LaunchedEffect(anyModalOpen) {
        onPauseAutoHideForDialog(anyModalOpen)
    }

    val subtitleFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            onAttachExternalSubtitle(uri)
        }
    }

    // Apply Activity orientation preference cleanly
    LaunchedEffect(playbackState.rotationMode, appSettings.videoOrientationPreference) {
        activity?.let { act ->
            val effectiveMode = if (playbackState.rotationMode != VideoRotationMode.AUTO) {
                playbackState.rotationMode
            } else {
                when (appSettings.videoOrientationPreference) {
                    "PORTRAIT" -> VideoRotationMode.PORTRAIT
                    "LANDSCAPE" -> VideoRotationMode.LANDSCAPE
                    else -> VideoRotationMode.AUTO
                }
            }
            act.requestedOrientation = when (effectiveMode) {
                VideoRotationMode.AUTO -> if (appSettings.videoOrientationPreference == "FOLLOW_SYSTEM") {
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                }
                VideoRotationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                VideoRotationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
    }

    // Apply window brightness and immersive bars while watching
    LaunchedEffect(
        playbackState.brightness,
        playbackState.controlsVisible,
        playbackState.isFullscreen,
        playbackState.isLocked,
        showVideoSettingsScreen
    ) {
        val window = activity?.window ?: return@LaunchedEffect
        val lp = window.attributes
        val targetBrightness = if (playbackState.brightness < 0f) {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        } else {
            playbackState.brightness.coerceIn(0.02f, 1.0f)
        }
        if (lp.screenBrightness != targetBrightness) {
            lp.screenBrightness = targetBrightness
            window.attributes = lp
        }

        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (!showVideoSettingsScreen && (!playbackState.controlsVisible || playbackState.isLocked || playbackState.isFullscreen)) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activity?.let { act ->
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                val lp = act.window.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                act.window.attributes = lp
                val controller = WindowCompat.getInsetsController(act.window, view)
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler(enabled = !showVideoSettingsScreen) {
        if (playbackState.isAudioOnlyMode) {
            onToggleAudioOnlyMode()
        } else if (playbackState.isLocked) {
            onToggleLock()
        } else {
            onBackWithoutBackground()
        }
    }

    val handleToolSelected: (VideoPlayerToolId) -> Unit = { tool ->
        when (tool) {
            VideoPlayerToolId.NIGHT_MODE -> onToggleNightMode()
            VideoPlayerToolId.SHUFFLE -> onToggleShuffle()
            VideoPlayerToolId.LOOP -> onCycleLoopMode()
            VideoPlayerToolId.MUTE -> onToggleMute()
            VideoPlayerToolId.SLEEP_TIMER -> showSleepTimerDialog = true
            VideoPlayerToolId.AB_REPEAT -> showAbRepeatDialog = true
            VideoPlayerToolId.EQUALIZER -> showEqualizerDialog = true
            VideoPlayerToolId.SPEED -> showSpeedDialog = true
            VideoPlayerToolId.CUSTOMIZE_ITEMS -> showCustomizeToolsDialog = true
            VideoPlayerToolId.BACKGROUND_PLAYBACK -> onPlayInBackground()
            VideoPlayerToolId.SCREEN_ROTATION -> showRotationDialog = true
        }
    }

    if (showVideoSettingsScreen) {
        VideoPlayerSettingsScreen(
            appSettings = appSettings,
            musicSettings = musicSettings,
            onBack = { showVideoSettingsScreen = false },
            onSetResumeVideoPlayback = onSetResumeVideoPlayback,
            onSetAutoplayVideoMobileData = onSetAutoplayVideoMobileData,
            onSetShowVideoHistory = onSetShowVideoHistory,
            onSetVideoOrientationPref = onSetVideoOrientationPref,
            onUpdateMusicSettings = onUpdateMusicSettings,
            onSetDownloadWithMobileData = onSetDownloadWithMobileData,
            onSetMaxSimultaneousDownloads = onSetMaxSimultaneousDownloads,
            onSetDownloadPath = onSetDownloadPath,
            onSetPrivateWebBrowsing = onSetPrivateWebBrowsing,
            onSetShowHiddenSpace = onSetShowHiddenSpace
        )
        return
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("shared_video_player_screen"),
        color = Color.Black
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            FullScreenVideoPlayerViewport(
                playbackState = playbackState,
                castState = castState,
                exoPlayerProvider = exoPlayerProvider,
                hasPreviousVideo = hasPreviousVideo,
                hasNextVideo = hasNextVideo,
                onBackClick = onBackWithoutBackground,
                onToggleControls = onToggleControls,
                onInteractionKeepAlive = onInteractionKeepAlive,
                onToggleLock = onToggleLock,
                onTogglePlayPause = onTogglePlayPause,
                onSkipPrevious = onSkipPrevious,
                onSkipNext = onSkipNext,
                onSeekTo = onSeekTo,
                onSeekBy = onSeekBy,
                onVolumeChange = onVolumeChange,
                onBrightnessChange = onBrightnessChange,
                onToggleFullscreen = onToggleFullscreen,
                onOpenAudio = {
                    audioSubInitialTab = 0
                    showAudioSubDialog = true
                },
                onOpenSubtitles = {
                    audioSubInitialTab = 1
                    showAudioSubDialog = true
                },
                onOpenCast = { showCastDialog = true },
                onOpenSpeed = { showSpeedDialog = true },
                onOpenQueue = { showQueueDialog = true },
                onOpenVolumeDialog = { showVolumeDialog = true },
                onOpenAspectRatioDialog = { showAspectRatioDialog = true },
                onToggleAudioOnly = onToggleAudioOnlyMode,
                onEnterPipMode = onEnterPipMode,
                onSelectThumbnailVideo = onSelectQueueVideo,
                onToolSelected = handleToolSelected,
                onOpenMoreOptions = { showOptionsBottomSheet = true },
                modifier = Modifier.fillMaxSize()
            )

            playbackState.errorMessage?.let { err ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 72.dp, start = 16.dp, end = 16.dp)
                ) {
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }

    if (showOptionsBottomSheet) {
        val isFav = currentVideo != null && favoritePaths.contains(
            com.example.data.video.VideoLibraryStore.normalizePath(currentVideo.path)
        )
        VideoPlayerOptionsSheet(
            playbackState = playbackState,
            isFavorite = isFav,
            onDismiss = { showOptionsBottomSheet = false },
            onSelectSleepMinutes = { mins ->
                if (mins <= 0) onCancelSleepTimer() else onStartSleepTimer(mins)
            },
            onOpenCustomSleepTimer = { showSleepTimerDialog = true },
            onSelectPlaybackModeRepeatPlaylist = {
                if (playbackState.isShuffleEnabled) onToggleShuffle()
                onSetLoopMode(VideoLoopMode.ALL)
            },
            onSelectPlaybackModeSequence = {
                if (playbackState.isShuffleEnabled) onToggleShuffle()
                onSetLoopMode(VideoLoopMode.OFF)
            },
            onSelectPlaybackModeRepeatOne = {
                if (playbackState.isShuffleEnabled) onToggleShuffle()
                onSetLoopMode(VideoLoopMode.ONE)
            },
            onSelectPlaybackModeShuffle = {
                if (!playbackState.isShuffleEnabled) onToggleShuffle() else onToggleShuffle()
            },
            onOpenAudioTrack = {
                audioSubInitialTab = 0
                showAudioSubDialog = true
            },
            onOpenEqualizer = { showEqualizerDialog = true },
            onToggleFavorite = {
                if (currentVideo != null) onToggleFavoriteVideo(currentVideo)
            },
            onShare = {
                if (currentVideo != null) onShareVideo(currentVideo)
            },
            onOpenInfo = { showDetailsDialog = true },
            onOpenGesture = { showGestureDialog = true },
            onOpenFeedback = { showFeedbackDialog = true },
            onOpenDelete = {
                if (currentVideo != null) showDeleteConfirmDialog = true
            },
            onOpenCut = {
                if (currentVideo != null) showCutTrimmerDialog = true
            },
            onOpenSettings = { showVideoSettingsScreen = true }
        )
    }

    if (showVolumeDialog) {
        VideoVolumeControlDialog(
            volume = playbackState.volume,
            isMuted = playbackState.isMuted,
            onVolumeChange = onVolumeChange,
            onToggleMute = onToggleMute,
            onDismiss = { showVolumeDialog = false }
        )
    }

    if (showAspectRatioDialog) {
        VideoAspectRatioDialog(
            currentMode = playbackState.aspectRatioMode,
            onSelectMode = onSelectAspectRatioMode,
            onDismiss = { showAspectRatioDialog = false }
        )
    }

    if (showGestureDialog) {
        VideoGestureSettingsDialog(
            prefs = playbackState.gesturePrefs,
            onUpdatePrefs = onUpdateGesturePrefs,
            onDismiss = { showGestureDialog = false }
        )
    }

    if (showFeedbackDialog) {
        VideoFeedbackDialog(
            onSubmitFeedback = { cat, details ->
                val reportFile = onSaveFeedbackReport(cat, details)
                if (reportFile != null && reportFile.exists()) {
                    Toast.makeText(context, "Saved feedback log: ${reportFile.name}", Toast.LENGTH_SHORT).show()
                    runCatching {
                        val reportItem = com.example.data.model.FileItem(
                            id = reportFile.absolutePath,
                            name = reportFile.name,
                            path = reportFile.absolutePath,
                            sizeBytes = reportFile.length(),
                            modifiedTime = reportFile.lastModified(),
                            isDirectory = false,
                            extension = reportFile.extension,
                            category = com.example.data.model.FileCategory.DOCUMENTS,
                            mimeType = "text/plain",
                            parentDirectory = reportFile.parent.orEmpty()
                        )
                        ShareHelper.shareFiles(context, listOf(reportItem))
                    }
                } else {
                    Toast.makeText(context, "Feedback saved", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showFeedbackDialog = false }
        )
    }

    if (showDeleteConfirmDialog && currentVideo != null) {
        VideoDeleteConfirmDialog(
            video = currentVideo,
            onConfirmMoveToTrash = { vid ->
                onMoveVideoToTrash(vid)
            },
            onDismiss = { showDeleteConfirmDialog = false }
        )
    }

    if (showCutTrimmerDialog && currentVideo != null) {
        VideoCutTrimmerDialog(
            video = currentVideo,
            totalDurationMs = maxOf(playbackState.durationMs, currentVideo.durationMs),
            onTrimVideo = onTrimVideo,
            onDismiss = { showCutTrimmerDialog = false }
        )
    }

    if (showSpeedDialog) {
        VideoSpeedPickerDialog(
            currentSpeed = playbackState.playbackSpeed,
            onSelectSpeed = onSpeedChange,
            onDismiss = { showSpeedDialog = false }
        )
    }

    if (showAudioSubDialog) {
        VideoAudioAndSubtitlesDialog(
            initialTab = audioSubInitialTab,
            audioTracks = playbackState.audioTracks,
            selectedAudioTrackId = playbackState.selectedAudioTrackId,
            subtitleTracks = playbackState.subtitleTracks,
            selectedSubtitleTrackId = playbackState.selectedSubtitleTrackId,
            subtitleStyle = playbackState.subtitleStyle,
            onSelectAudioTrack = onSelectAudioTrack,
            onSelectSubtitleTrack = onSelectSubtitle,
            onPickExternalSubtitle = {
                subtitleFilePicker.launch(arrayOf("*/*"))
            },
            onSubtitleStyleChange = onSubtitleStyleChange,
            onDismiss = { showAudioSubDialog = false },
            subtitleOffsetMs = playbackState.subtitleOffsetMs,
            onSubtitleOffsetChange = onSubtitleOffsetChange
        )
    }

    if (showAbRepeatDialog) {
        VideoAbRepeatDialog(
            playbackState = playbackState,
            onSetStartA = onSetAbRepeatStart,
            onSetEndB = onSetAbRepeatEnd,
            onClear = onClearAbRepeat,
            onDismiss = { showAbRepeatDialog = false }
        )
    }

    if (showSleepTimerDialog) {
        VideoSleepTimerDialog(
            remainingSec = playbackState.sleepTimerRemainingSec,
            onStartTimer = onStartSleepTimer,
            onCancelTimer = onCancelSleepTimer,
            onDismiss = { showSleepTimerDialog = false }
        )
    }

    if (showEqualizerDialog) {
        VideoEqualizerDialog(
            audioSessionId = audioSessionIdProvider(),
            onDismiss = { showEqualizerDialog = false }
        )
    }

    if (showRotationDialog) {
        VideoRotationPickerDialog(
            currentMode = playbackState.rotationMode,
            onSelectMode = onSelectRotationMode,
            onDismiss = { showRotationDialog = false }
        )
    }

    if (showCustomizeToolsDialog) {
        VideoCustomizeToolsDialog(
            enabledTools = playbackState.enabledQuickTools,
            onSaveTools = onSaveQuickTools,
            onDismiss = { showCustomizeToolsDialog = false }
        )
    }

    if (showQueueDialog) {
        VideoQueueSheetDialog(
            playbackState = playbackState,
            onSelectVideo = onSelectQueueVideo,
            onDismiss = { showQueueDialog = false }
        )
    }

    if (showCastDialog) {
        EnhancedCastRemoteDialog(
            castState = castState,
            currentVideo = currentVideo,
            onStartDiscovery = onStartCastDiscovery,
            onStopDiscovery = onStopCastDiscovery,
            onRefreshDevices = onRefreshCastDevices,
            onSelectDevice = { dev ->
                if (currentVideo != null) {
                    onSelectCastDevice(dev)
                }
            },
            onReconnectLastDevice = onReconnectCast,
            onToggleCastPlayPause = onToggleCastPlayPause,
            onSeekCast = onSeekCast,
            onCastVolumeChange = onCastVolumeChange,
            onToggleCastMute = onToggleCastMute,
            onToggleCastSubtitles = onToggleCastSubtitles,
            onDisconnect = onDisconnectCast,
            onDismiss = { showCastDialog = false }
        )
    }

    if (showDetailsDialog && currentVideo != null) {
        VideoDetailsDialog(
            video = currentVideo,
            onDismiss = { showDetailsDialog = false }
        )
    }
}
