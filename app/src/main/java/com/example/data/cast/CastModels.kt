package com.example.data.cast

import android.net.Uri
import com.example.data.gallery.GalleryImage
import com.example.data.model.StorageDevice
import com.example.data.music.MusicTrack
import com.example.data.video.VideoItem
import com.example.data.video.formatVideoDuration
import java.io.File

enum class CastProtocol {
    GOOGLE_CAST,
    MIRACAST,
    WIRELESS_DISPLAY,
    DLNA
}

enum class CastConnectionStatus {
    AVAILABLE,
    CONNECTING,
    CONNECTED,
    FAILED
}

enum class CastMediaKind {
    VIDEO,
    PICTURE,
    MUSIC
}

data class CastDevice(
    val id: String,
    val name: String,
    val deviceType: String,
    val protocol: CastProtocol,
    val description: String = "",
    val status: CastConnectionStatus = CastConnectionStatus.AVAILABLE,
    val hostAddress: String? = null,
    val port: Int? = null,
    val supportsRemoteControls: Boolean = true,
    val isMediaRouterRoute: Boolean = false,
    val avTransportControlUrl: String? = null,
    val renderingControlUrl: String? = null,
    val avTransportServiceType: String = "urn:schemas-upnp-org:service:AVTransport:1",
    val renderingServiceType: String = "urn:schemas-upnp-org:service:RenderingControl:1",
    val descriptionUrl: String? = null
)

data class CastMediaItem(
    val id: String,
    val kind: CastMediaKind,
    val title: String,
    val subtitle: String,
    val path: String,
    val contentUriString: String?,
    val mimeType: String,
    val extension: String,
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L
) {
    val formattedSize: String
        get() = StorageDevice.formatBytes(sizeBytes)

    val formattedDuration: String
        get() = if (durationMs > 0L) formatVideoDuration(durationMs) else ""

    val thumbnailModel: Any?
        get() {
            val file = if (path.isNotBlank()) File(path) else null
            return when {
                file != null && file.exists() -> file
                !contentUriString.isNullOrBlank() -> runCatching { Uri.parse(contentUriString) }.getOrNull()
                else -> null
            }
        }

    companion object {
        fun fromVideo(video: VideoItem): CastMediaItem {
            val ext = video.extension.ifBlank {
                video.name.substringAfterLast('.', "mp4")
            }.lowercase()
            val mime = video.mimeType.ifBlank { inferMimeType(ext, CastMediaKind.VIDEO) }
            val sub = buildList {
                if (video.durationMs > 0L) add(video.formattedDuration)
                if (video.sizeBytes > 0L) add(video.formattedSize)
            }.joinToString(" • ")
            return CastMediaItem(
                id = "video:${video.normalizedPath.ifBlank { video.contentUriString ?: video.name }}",
                kind = CastMediaKind.VIDEO,
                title = video.title.ifBlank { video.name },
                subtitle = sub,
                path = video.path,
                contentUriString = video.contentUriString,
                mimeType = mime,
                extension = ext,
                sizeBytes = video.sizeBytes,
                durationMs = video.durationMs
            )
        }

        fun fromPicture(image: GalleryImage): CastMediaItem {
            val ext = image.name.substringAfterLast('.', "jpg").lowercase()
            val mime = image.mimeType.ifBlank { inferMimeType(ext, CastMediaKind.PICTURE) }
            val sub = buildList {
                if (image.width > 0 && image.height > 0) add("${image.width}×${image.height}")
                if (image.sizeBytes > 0L) add(image.formattedSize)
            }.joinToString(" • ")
            return CastMediaItem(
                id = "image:${image.selectionKey}",
                kind = CastMediaKind.PICTURE,
                title = image.name.substringBeforeLast('.').ifBlank { image.name },
                subtitle = sub,
                path = image.path,
                contentUriString = image.contentUriString,
                mimeType = mime,
                extension = ext,
                sizeBytes = image.sizeBytes,
                durationMs = 0L
            )
        }

        fun fromMusic(track: MusicTrack): CastMediaItem {
            val ext = track.fileName.substringAfterLast('.', "mp3").lowercase()
            val mime = track.mimeType.ifBlank { inferMimeType(ext, CastMediaKind.MUSIC) }
            val sub = buildList {
                if (track.artist.isNotBlank() && !track.artist.equals("<unknown>", true)) {
                    add(track.artist)
                }
                if (track.durationMs > 0L) add(formatVideoDuration(track.durationMs))
            }.joinToString(" • ")
            return CastMediaItem(
                id = "music:${track.path.ifBlank { track.contentUriString ?: track.fileName }}",
                kind = CastMediaKind.MUSIC,
                title = track.title.ifBlank { track.fileName.substringBeforeLast('.') },
                subtitle = sub,
                path = track.path,
                contentUriString = track.contentUriString,
                mimeType = mime,
                extension = ext,
                sizeBytes = track.sizeBytes,
                durationMs = track.durationMs
            )
        }

        fun inferMimeType(extension: String, kind: CastMediaKind): String {
            val ext = extension.lowercase()
            return when (kind) {
                CastMediaKind.VIDEO -> when (ext) {
                    "mp4", "m4v" -> "video/mp4"
                    "mkv" -> "video/x-matroska"
                    "webm" -> "video/webm"
                    "mov" -> "video/quicktime"
                    "avi" -> "video/x-msvideo"
                    "3gp" -> "video/3gpp"
                    else -> "video/mp4"
                }

                CastMediaKind.PICTURE -> when (ext) {
                    "jpg", "jpeg" -> "image/jpeg"
                    "png" -> "image/png"
                    "webp" -> "image/webp"
                    "gif" -> "image/gif"
                    "bmp" -> "image/bmp"
                    "heic", "heif" -> "image/heic"
                    else -> "image/jpeg"
                }

                CastMediaKind.MUSIC -> when (ext) {
                    "mp3" -> "audio/mpeg"
                    "wav" -> "audio/wav"
                    "m4a", "aac" -> "audio/mp4"
                    "flac" -> "audio/flac"
                    "ogg", "opus" -> "audio/ogg"
                    else -> "audio/mpeg"
                }
            }
        }
    }
}

data class CastSessionState(
    val isDiscovering: Boolean = false,
    val isCastFrameworkAvailable: Boolean = false,
    val isMiracastSupported: Boolean = false,
    val isOnWifi: Boolean = true,
    val devices: List<CastDevice> = emptyList(),
    val connectedDevice: CastDevice? = null,
    val connectingDeviceId: String? = null,
    val currentMedia: CastMediaItem? = null,
    val mediaQueue: List<CastMediaItem> = emptyList(),
    val currentQueueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val volume: Float = 0.7f,
    val isMuted: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val errorMessage: String? = null,
    val statusMessage: String? = null
) {
    val isConnected: Boolean
        get() = connectedDevice?.status == CastConnectionStatus.CONNECTED

    val isConnecting: Boolean
        get() = connectingDeviceId != null || connectedDevice?.status == CastConnectionStatus.CONNECTING

    val hasPrevious: Boolean
        get() = mediaQueue.isNotEmpty() && currentQueueIndex > 0

    val hasNext: Boolean
        get() = mediaQueue.isNotEmpty() && currentQueueIndex in 0 until mediaQueue.lastIndex
}
