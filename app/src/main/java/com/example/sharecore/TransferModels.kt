package com.example.sharecore

import java.util.Locale

enum class TransferItemStatus {
    PENDING,
    TRANSFERRING,
    PAUSED,
    VERIFYING,
    COMPLETED,
    FAILED,
    SKIPPED
}

enum class ConflictResolution {
    KEEP_BOTH,
    OVERWRITE,
    CANCEL
}

data class TransferConflict(
    val relativePath: String,
    val displayName: String,
    val isFolder: Boolean,
    val existingSizeBytes: Long = 0L
)

data class FolderSummary(
    val folderPath: String,
    val fileCount: Int,
    val emptyFolderCount: Int,
    val totalBytes: Long
) {
    val itemCount: Int
        get() = fileCount + emptyFolderCount
}

enum class TransferSpeedMode(val label: String, val maxBytesPerSecond: Long) {
    LIMITED_3_MBPS("3 Mbps limit", BandwidthThrottle.NORMAL_MAX_BYTES_PER_SEC),
    UNLIMITED_VIP("Unlimited (VIP)", Long.MAX_VALUE)
}

data class FolderTransferProgress(
    val folderName: String,
    val completedFiles: Int,
    val totalFiles: Int,
    val transferredBytes: Long,
    val totalBytes: Long
) {
    val fraction: Float
        get() = if (totalBytes > 0L) {
            (transferredBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else if (totalFiles > 0) {
            (completedFiles.toFloat() / totalFiles.toFloat()).coerceIn(0f, 1f)
        } else {
            1f
        }
}

object ShareFormatters {
    private const val KB = 1024.0
    private const val MB = KB * 1024.0
    private const val GB = MB * 1024.0
    private const val TB = GB * 1024.0

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe < 1024L) return "$safe B"
        val value = safe.toDouble()
        return when {
            value < MB -> String.format(Locale.US, "%.1f KB", value / KB)
            value < GB -> String.format(Locale.US, "%.1f MB", value / MB)
            value < TB -> String.format(Locale.US, "%.2f GB", value / GB)
            else -> String.format(Locale.US, "%.2f TB", value / TB)
        }
    }

    fun formatSpeed(bytesPerSecond: Long): String {
        if (bytesPerSecond <= 0L) return "0 B/s"
        return "${formatBytes(bytesPerSecond)}/s"
    }

    fun formatEtaSeconds(remainingBytes: Long, bytesPerSecond: Long): Long? {
        if (remainingBytes <= 0L) return 0L
        if (bytesPerSecond <= 0L) return null
        return ((remainingBytes + bytesPerSecond - 1L) / bytesPerSecond).coerceAtLeast(1L)
    }

    fun formatEta(etaSeconds: Long?): String {
        if (etaSeconds == null || etaSeconds < 0L) return "--"
        if (etaSeconds == 0L) return "0s"
        val days = etaSeconds / 86_400L
        val hours = (etaSeconds % 86_400L) / 3_600L
        val mins = (etaSeconds % 3_600L) / 60L
        val secs = etaSeconds % 60L
        return when {
            days > 0L -> "${days}d ${hours}h"
            hours > 0L -> "${hours}h ${mins}m"
            mins > 0L -> "${mins}m ${secs}s"
            else -> "${secs}s"
        }
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val totalSec = durationMs / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }
}
