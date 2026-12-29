package com.example.remoteshare.model

import android.net.Uri
import com.example.sharecore.FolderTransferProgress
import com.example.sharecore.ShareFormatters
import com.example.sharecore.TransferItemStatus

enum class RemoteShareStage {
    HOME,
    SENDER_SELECT,
    SENDER_PREPARE,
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
    val filePath: String? = null,
    val relativePath: String = "",
    val isFolder: Boolean = false,
    val folderFileCount: Int = 0,
    val folderEmptyCount: Int = 0,
    val sourceKey: String = ""
) {
    val dedupKey: String
        get() = sourceKey.takeIf { it.isNotBlank() }
            ?: filePath?.takeIf { it.isNotBlank() }
            ?: uri?.toString().orEmpty().ifBlank { id }

    val effectiveRelativePath: String
        get() = relativePath.ifBlank { name }
}

data class RemoteShareFileInfo(
    val fileId: String,
    val clientFileId: String,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val sha256: String,
    val receivedBytes: Long = 0L,
    val complete: Boolean = false,
    val relativePath: String = ""
) {
    val effectiveRelativePath: String
        get() = relativePath.ifBlank { name }
}

data class RemoteShareInfo(
    val baseUrl: String,
    val shareToken: String,
    val sessionId: String,
    val fileCount: Int,
    val totalBytes: Long,
    val expiresAtMs: Long,
    val remainingMs: Long,
    val files: List<RemoteShareFileInfo>,
    val emptyFolders: List<String> = emptyList()
) {
    val folderNames: List<String>
        get() {
            val tops = LinkedHashSet<String>()
            files.forEach { f ->
                val rel = f.effectiveRelativePath
                val slash = rel.indexOf('/')
                if (slash > 0) tops.add(rel.substring(0, slash))
            }
            emptyFolders.forEach { dir ->
                val clean = dir.trim('/')
                if (clean.isNotEmpty()) {
                    val slash = clean.indexOf('/')
                    tops.add(if (slash > 0) clean.substring(0, slash) else clean)
                }
            }
            return tops.toList()
        }
}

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

data class RemoteFileProgress(
    val fileId: String,
    val name: String,
    val relativePath: String,
    val sizeBytes: Long,
    val transferredBytes: Long = 0L,
    val status: TransferItemStatus = TransferItemStatus.PENDING,
    val errorMessage: String = ""
)

data class RemoteTransferProgress(
    val kind: RemoteTransferKind,
    val currentFileName: String = "",
    val currentFileIndex: Int = 0,
    val totalFiles: Int = 0,
    val transferredBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val bytesPerSecond: Long = 0L,
    val etaSeconds: Long? = null,
    val completedCount: Int = 0,
    val pendingCount: Int = 0,
    val failedCount: Int = 0,
    val isPaused: Boolean = false,
    val files: List<RemoteFileProgress> = emptyList(),
    val folderProgress: List<FolderTransferProgress> = emptyList(),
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
    val savedPath: String,
    val relativePath: String = ""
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

data class RemoteTransferPreparation(
    val isChecking: Boolean = true,
    val selectedItemCount: Int = 0,
    val fileCount: Int = 0,
    val folderCount: Int = 0,
    val totalBytes: Long = 0L,
    val availableLocalBytes: Long = -1L,
    val hasInternet: Boolean = false,
    val isServerConfigured: Boolean = false,
    val networkLabel: String = "Checking connection…",
    val estimatedDurationSec: Long? = null,
    val validationError: String = "",
    val readableFiles: List<RemoteSelectedFile> = emptyList(),
    val emptyFolders: List<String> = emptyList()
)

object RemoteFormatters {
    fun formatBytes(bytes: Long): String = ShareFormatters.formatBytes(bytes)
    fun formatEta(etaSeconds: Long?): String = ShareFormatters.formatEta(etaSeconds)
    fun formatSpeed(bytesPerSecond: Long): String = ShareFormatters.formatSpeed(bytesPerSecond)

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
