package com.example.remoteshare.model

import android.net.Uri

enum class RemoteShareStage {
    HOME,
    SENDER_SELECT,
    SENDER_UPLOADING,
    SENDER_LINK_READY,
    RECEIVER_INPUT,
    RECEIVER_CONFIRM,
    RECEIVER_DOWNLOADING,
    COMPLETED,
    ERROR
}

enum class RemoteTransferKind {
    UPLOAD,
    DOWNLOAD
}

data class RemoteSelectedFile(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val uri: Uri? = null,
    val filePath: String? = null
)

data class RemoteShareFileInfo(
    val fileId: String,
    val clientFileId: String,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val sha256: String,
    val receivedBytes: Long = 0L,
    val complete: Boolean = false
)

data class RemoteShareInfo(
    val baseUrl: String,
    val shareToken: String,
    val sessionId: String,
    val fileCount: Int,
    val totalBytes: Long,
    val expiresAtMs: Long,
    val remainingMs: Long,
    val files: List<RemoteShareFileInfo>
)

data class RemoteGeneratedLink(
    val baseUrl: String,
    val sessionId: String,
    val uploadToken: String,
    val shareToken: String,
    val shareUrl: String,
    val fileCount: Int,
    val totalBytes: Long,
    val expiresAtMs: Long
)

data class RemoteTransferProgress(
    val kind: RemoteTransferKind,
    val currentFileName: String = "",
    val currentFileIndex: Int = 0,
    val totalFiles: Int = 0,
    val transferredBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val bytesPerSecond: Long = 0L,
    val statusNote: String = ""
) {
    val remainingBytes: Long
        get() = (totalBytes - transferredBytes).coerceAtLeast(0L)

    val fraction: Float
        get() = if (totalBytes > 0L) {
            (transferredBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }

    val percent: Int
        get() = (fraction * 100f).toInt().coerceIn(0, 100)
}

data class RemoteCompletedFile(
    val name: String,
    val sizeBytes: Long,
    val savedPath: String
)

enum class RemoteErrorReason {
    SERVER_NOT_CONFIGURED,
    INSECURE_URL,
    INVALID_LINK,
    LINK_EXPIRED,
    LINK_DELETED,
    NO_INTERNET,
    INSUFFICIENT_STORAGE,
    INTEGRITY_FAILED,
    NETWORK_INTERRUPTED,
    SERVER_ERROR
}

class RemoteShareException(
    val reason: RemoteErrorReason,
    override val message: String,
    val httpCode: Int = 0
) : java.io.IOException(message)

object RemoteFormatters {
    fun formatBytes(bytes: Long): String {
        val value = bytes.coerceAtLeast(0L).toDouble()
        if (value < 1024.0) return "${value.toLong()} B"
        val kb = value / 1024.0
        if (kb < 1024.0) return "%.1f KB".format(kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return "%.1f MB".format(mb)
        val gb = mb / 1024.0
        return "%.2f GB".format(gb)
    }

    fun formatRemaining(expiresAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diffSec = ((expiresAtMs - nowMs) / 1000L).coerceAtLeast(0L)
        if (diffSec <= 0L) return "Expired"
        val hours = diffSec / 3600L
        val mins = (diffSec % 3600L) / 60L
        return when {
            hours > 0L -> "${hours}h ${mins}m"
            mins > 0L -> "${mins}m"
            else -> "${diffSec}s"
        }
    }
}
