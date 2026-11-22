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
    val isConnecting: Boolean = false,
    val isCasting: Boolean = false,
    val statusMessage: String? = null,
    val castPositionMs: Long = 0L,
    val castDurationMs: Long = 0L,
    val castIsPlaying: Boolean = false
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
    val isFullscreen: Boolean = false,
    val isBackgroundAudioActive: Boolean = false,
    val isPlayerOpen: Boolean = false,
    val controlsVisible: Boolean = true,
    val subtitleTracks: List<VideoSubtitleTrack> = emptyList(),
    val selectedSubtitleTrackId: String? = null,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

data class VideoUiState(
    val allVideos: List<VideoItem> = emptyList(),
    val films: List<VideoItem> = emptyList(),
    val regularVideos: List<VideoItem> = emptyList(),
    val shorts: List<VideoItem> = emptyList(),
    val isLoading: Boolean = false,
    val permissionState: VideoLibraryPermissionState = VideoLibraryPermissionState(),
    val statusMessage: String? = null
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
