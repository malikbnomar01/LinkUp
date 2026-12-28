package com.example.localshare.model

import android.net.Uri

enum class LocalShareStage {
    HOME,
    SENDER_SELECT,
    SENDER_QR,
    SENDER_PROGRESS,
    RECEIVER_SCAN,
    RECEIVER_CONFIRM,
    RECEIVER_PROGRESS,
    COMPLETED,
    ERROR
}

enum class LocalTransferRole {
    SENDER,
    RECEIVER
}

enum class LocalTransferStatus {
    IDLE,
    WAITING,
    CONNECTING,
    TRANSFERRING,
    VERIFYING,
    COMPLETED,
    DECLINED,
    CANCELLED,
    FAILED
}

enum class LocalBrowserCategory(val label: String) {
    VIDEOS("Videos"),
    MUSIC("Music"),
    PICTURES("Pictures"),
    DOCUMENTS("Documents"),
    OTHER("Other Files"),
    FOLDERS("Folders")
}

enum class LocalBrowserSort(val label: String) {
    DATE_DESC("Newest"),
    DATE_ASC("Oldest"),
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    SIZE_DESC("Largest"),
    SIZE_ASC("Smallest")
}

data class LocalBrowserItem(
    val key: String,
    val name: String,
    val path: String,
    val uri: Uri? = null,
    val isDirectory: Boolean = false,
    val sizeBytes: Long = 0L,
    val modifiedTimeMs: Long = 0L,
    val mimeType: String = "application/octet-stream",
    val category: LocalBrowserCategory = LocalBrowserCategory.OTHER,
    val durationMs: Long = 0L,
    val childCount: Int = 0,
    val subtitle: String = ""
)

data class LocalStorageVolume(
    val id: String,
    val label: String,
    val rootPath: String,
    val isRemovable: Boolean = false
)

data class LocalNearbyDevice(
    val id: String,
    val serviceName: String,
    val deviceName: String,
    val ipAddress: String,
    val port: Int,
    val certFingerprint: String,
    val protocol: String = "https"
)

data class LocalSelectedFile(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val uri: Uri? = null,
    val filePath: String? = null,
    val sourceKey: String = ""
) {
    val dedupKey: String
        get() = sourceKey.takeIf { it.isNotBlank() }
            ?: filePath?.takeIf { it.isNotBlank() }
            ?: uri?.toString().orEmpty().ifBlank { id }
}

data class LocalManifestFile(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val sha256: String
)

data class LocalShareManifest(
    val transferId: String,
    val senderName: String,
    val files: List<LocalManifestFile>,
    val totalBytes: Long
)

data class LocalQrPayload(
    val ipAddress: String,
    val port: Int,
    val sessionToken: String,
    val senderName: String,
    val fileCount: Int,
    val totalBytes: Long,
    val protocol: String = "https",
    val certFingerprint: String = ""
)

data class LocalFileProgress(
    val fileId: String,
    val name: String,
    val sizeBytes: Long,
    val transferredBytes: Long = 0L,
    val verified: Boolean = false
)

data class LocalTransferProgress(
    val role: LocalTransferRole,
    val status: LocalTransferStatus = LocalTransferStatus.IDLE,
    val currentFileName: String = "",
    val currentFileIndex: Int = 0,
    val totalFiles: Int = 0,
    val transferredBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val bytesPerSecond: Long = 0L,
    val files: List<LocalFileProgress> = emptyList(),
    val message: String = ""
) {
    val remainingBytes: Long
        get() = (totalBytes - transferredBytes).coerceAtLeast(0L)

    val fraction: Float
        get() = if (totalBytes > 0L) {
            (transferredBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else if (status == LocalTransferStatus.COMPLETED) {
            1f
        } else {
            0f
        }

    val percent: Int
        get() = (fraction * 100f).toInt().coerceIn(0, 100)
}

data class LocalCompletedFile(
    val name: String,
    val sizeBytes: Long,
    val savedPath: String,
    val sha256Verified: Boolean
)

object LocalShareFormatters {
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

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val totalSec = durationMs / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}
