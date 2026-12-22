package com.example.data.video

import android.net.Uri
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import java.io.File

enum class VideoCategory(val label: String) {
    FILMS("Films"),
    VIDEOS("Videos"),
    SHORTS("Shorts")
}

enum class VideoLoopMode(val label: String) {
    OFF("Off"),
    ONE("Loop One"),
    ALL("Loop All")
}

enum class VideoRotationMode(val label: String) {
    AUTO("Auto"),
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class VideoAspectRatioMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    STRETCH("Stretch"),
    RATIO_16_9("16:9"),
    RATIO_4_3("4:3")
}

data class VideoGesturePreferences(
    val brightnessSwipeEnabled: Boolean = true,
    val volumeSwipeEnabled: Boolean = true,
    val seekSwipeEnabled: Boolean = true,
    val doubleTapSeekEnabled: Boolean = true
)

enum class VideoPlayerToolId(
    val title: String,
    val shortLabel: String
) {
    NIGHT_MODE("Night Mode", "Night"),
    SHUFFLE("Shuffle", "Shuffle"),
    LOOP("Loop", "Loop"),
    MUTE("Mute", "Mute"),
    SLEEP_TIMER("Sleep Timer", "Sleep"),
    AB_REPEAT("A-B Repeat", "A-B"),
    EQUALIZER("Equalizer", "EQ"),
    SPEED("Speed", "Speed"),
    CUSTOMIZE_ITEMS("Customize Items", "Customize"),
    BACKGROUND_PLAYBACK("Background Play", "Background"),
    SCREEN_ROTATION("Screen Rotation", "Rotate")
}

data class VideoSubtitleStyle(
    val textSizeFactor: Float = 1.0f,
    val textColorArgb: Int = 0xFFFFFFFF.toInt(),
    val bottomPaddingFraction: Float = 0.08f
) {
    companion object {
        val PRESET_COLORS: List<Pair<String, Int>> = listOf(
            "White" to 0xFFFFFFFF.toInt(),
            "Yellow" to 0xFFFFEB3B.toInt(),
            "Cyan" to 0xFF4DD0E1.toInt(),
            "Green" to 0xFF81C784.toInt(),
            "Coral" to 0xFFFF8A65.toInt()
        )
    }
}

data class VideoPlayerPreferences(
    val playbackSpeed: Float = 1.0f,
    val volume: Float = 1.0f,
    val isMuted: Boolean = false,
    val brightness: Float = -1f, // -1f = follow system brightness
    val isNightMode: Boolean = false,
    val isShuffleEnabled: Boolean = false,
    val loopMode: VideoLoopMode = VideoLoopMode.OFF,
    val rotationMode: VideoRotationMode = VideoRotationMode.AUTO,
    val aspectRatioMode: VideoAspectRatioMode = VideoAspectRatioMode.FIT,
    val subtitleOffsetMs: Long = 0L,
    val gesturePrefs: VideoGesturePreferences = VideoGesturePreferences(),
    val subtitleStyle: VideoSubtitleStyle = VideoSubtitleStyle(),
    val enabledQuickTools: List<VideoPlayerToolId> = DEFAULT_QUICK_TOOLS
) {
    companion object {
        val DEFAULT_QUICK_TOOLS: List<VideoPlayerToolId> = listOf(
            VideoPlayerToolId.NIGHT_MODE,
            VideoPlayerToolId.SHUFFLE,
            VideoPlayerToolId.LOOP,
            VideoPlayerToolId.MUTE,
            VideoPlayerToolId.SLEEP_TIMER,
            VideoPlayerToolId.AB_REPEAT,
            VideoPlayerToolId.EQUALIZER,
            VideoPlayerToolId.SPEED,
            VideoPlayerToolId.BACKGROUND_PLAYBACK,
            VideoPlayerToolId.SCREEN_ROTATION,
            VideoPlayerToolId.CUSTOMIZE_ITEMS
        )

        val SUPPORTED_SPEEDS: List<Float> = listOf(
            0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f
        )
    }
}

data class VideoAudioTrack(
    val id: String,
    val label: String,
    val language: String?,
    val channelCount: Int = 0,
    val groupIndex: Int? = null,
    val trackIndex: Int? = null,
    val isSelected: Boolean = false
)

data class VideoSubtitleTrack(
    val id: String,
    val label: String,
    val language: String?,
    val groupIndex: Int? = null,
    val trackIndex: Int? = null,
    val sidecarUri: Uri? = null,
    val isSelected: Boolean = false
)

data class VideoItem(
    val normalizedPath: String,
    val path: String,
    val contentUriString: String?,
    val name: String,
    val title: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val modifiedTime: Long,
    val mimeType: String,
    val extension: String,
    val width: Int = 0,
    val height: Int = 0,
    val folderName: String = "",
    val category: VideoCategory = VideoCategory.VIDEOS,
    val isManualCategoryOverride: Boolean = false,
    val lastPositionMs: Long = 0L,
    val lastPlayedAt: Long = 0L,
    val sidecarSubtitles: List<String> = emptyList()
) {
    val playbackProgressFraction: Float
        get() = if (durationMs > 0L && lastPositionMs > 0L) {
            (lastPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else 0f

    val hasResumeProgress: Boolean
        get() = lastPositionMs > 2_000L && (durationMs <= 0L || lastPositionMs < durationMs - 2_000L)

    val formattedSize: String
        get() = StorageDevice.formatBytes(sizeBytes)

    val formattedDuration: String
        get() = formatVideoDuration(durationMs)

    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width}×${height}" else ""

    fun resolveUri(): Uri? {
        val localFile = File(path)
        return when {
            localFile.exists() && localFile.isFile -> Uri.fromFile(localFile)
            !contentUriString.isNullOrBlank() -> Uri.parse(contentUriString)
            else -> null
        }
    }

    fun toFileItem(): FileItem {
        return FileItem(
            id = path,
            name = name,
            path = path,
            sizeBytes = sizeBytes,
            modifiedTime = modifiedTime,
            isDirectory = false,
            extension = extension,
            category = FileCategory.VIDEOS,
            mimeType = mimeType.ifBlank { "video/mp4" },
            contentUriString = contentUriString,
            parentDirectory = File(path).parent.orEmpty()
        )
    }
}

data class VideoCastDevice(
    val id: String,
    val name: String,
    val description: String = "",
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false
)

data class VideoCastState(
    val isCastFrameworkAvailable: Boolean = true,
    val isDiscovering: Boolean = false,
    val devices: List<VideoCastDevice> = emptyList(),
    val connectedDevice: VideoCastDevice? = null,
    val lastConnectedDevice: VideoCastDevice? = null,
    val isConnecting: Boolean = false,
    val isCasting: Boolean = false,
    val statusMessage: String? = null,
    val castPositionMs: Long = 0L,
    val castDurationMs: Long = 0L,
    val castIsPlaying: Boolean = false,
    val castVolume: Float = 0.8f,
    val isCastMuted: Boolean = false,
    val castSubtitlesEnabled: Boolean = false
)

enum class VideosSortBy(val label: String) {
    DATE_DESC("Newest first"),
    NAME_ASC("Name (A–Z)"),
    DURATION_DESC("Duration"),
    SIZE_DESC("Size")
}

data class VideoLibraryPermissionState(
    val hasPermission: Boolean = true,
    val hasPartialAccessOnly: Boolean = false,
    val statusMessage: String? = null
)

data class VideoPlaybackState(
    val currentVideo: VideoItem? = null,
    val queue: List<VideoItem> = emptyList(),
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val volume: Float = 1.0f,
    val isMuted: Boolean = false,
    val brightness: Float = -1f,
    val isFullscreen: Boolean = false,
    val isLocked: Boolean = false,
    val isNightMode: Boolean = false,
    val isShuffleEnabled: Boolean = false,
    val loopMode: VideoLoopMode = VideoLoopMode.OFF,
    val rotationMode: VideoRotationMode = VideoRotationMode.AUTO,
    val aspectRatioMode: VideoAspectRatioMode = VideoAspectRatioMode.FIT,
    val subtitleOffsetMs: Long = 0L,
    val isAudioOnlyMode: Boolean = false,
    val isInPipMode: Boolean = false,
    val gesturePrefs: VideoGesturePreferences = VideoGesturePreferences(),
    val sleepTimerRemainingSec: Int? = null,
    val abRepeatStartMs: Long? = null,
    val abRepeatEndMs: Long? = null,
    val isBackgroundAudioActive: Boolean = false,
    val isBackgroundPlaybackArmed: Boolean = false,
    val isPlayerOpen: Boolean = false,
    val controlsVisible: Boolean = true,
    val audioTracks: List<VideoAudioTrack> = emptyList(),
    val selectedAudioTrackId: String? = null,
    val subtitleTracks: List<VideoSubtitleTrack> = emptyList(),
    val selectedSubtitleTrackId: String? = null,
    val subtitleStyle: VideoSubtitleStyle = VideoSubtitleStyle(),
    val enabledQuickTools: List<VideoPlayerToolId> = VideoPlayerPreferences.DEFAULT_QUICK_TOOLS,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val isAbRepeatActive: Boolean
        get() = abRepeatStartMs != null && abRepeatEndMs != null && abRepeatEndMs > abRepeatStartMs
}

data class VideoUiState(
    val allVideos: List<VideoItem> = emptyList(),
    val films: List<VideoItem> = emptyList(),
    val regularVideos: List<VideoItem> = emptyList(),
    val shorts: List<VideoItem> = emptyList(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val permissionState: VideoLibraryPermissionState = VideoLibraryPermissionState(),
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

data class VideoScanResult(
    val permissionState: VideoLibraryPermissionState,
    val videos: List<VideoItem>,
    val errorMessage: String? = null,
    val hasMediaStoreError: Boolean = false
)

fun formatVideoDuration(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSeconds = ms / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

fun formatPlaybackSpeedLabel(speed: Float): String {
    return when {
        kotlin.math.abs(speed - 1.0f) < 0.01f -> "1x"
        kotlin.math.abs(speed - 2.0f) < 0.01f -> "2x"
        kotlin.math.abs(speed - 0.5f) < 0.01f -> "0.5x"
        kotlin.math.abs(speed - 1.5f) < 0.01f -> "1.5x"
        kotlin.math.abs(speed - 0.25f) < 0.01f -> "0.25x"
        kotlin.math.abs(speed - 0.75f) < 0.01f -> "0.75x"
        kotlin.math.abs(speed - 1.25f) < 0.01f -> "1.25x"
        else -> "${speed}x"
    }
}
