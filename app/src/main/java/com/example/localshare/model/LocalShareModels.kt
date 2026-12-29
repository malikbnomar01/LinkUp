package com.example.localshare.model

import android.net.Uri
import com.example.sharecore.FolderTransferProgress
import com.example.sharecore.ShareFormatters
import com.example.sharecore.TransferItemStatus
import com.example.sharecore.TransferSpeedMode

enum class LocalShareStage {
    HOME,
    SENDER_SELECT,
    SENDER_PREPARE,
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
    PAUSED,
    VERIFYING,
    COMPLETED,
    DECLINED,
    CANCELLED,
    FAILED
}

enum class LocalBrowserCategory(val label: String) {
    PICTURES("Images"),
    VIDEOS("Videos"),
    MUSIC("Music"),
    DOCUMENTS("Documents"),
    FOLDERS("Folders"),
    APPLICATIONS("Applications"),
    ALL("All"),
    DOWNLOADS("Downloads"),
    OTHER("Other Files");

    companion object {
        val SHARE_SELECTION_TABS = listOf(
            PICTURES,
            VIDEOS,
            MUSIC,
            DOCUMENTS,
            FOLDERS,
            APPLICATIONS,
            ALL
        )
    }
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
    val subtitle: String = "",
    val packageName: String = "",
    val exportFileName: String = "",
    val isSelectable: Boolean = true,
    val unavailableReason: String = ""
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
    val sourceKey: String = "",
    val relativePath: String = "",
    val isFolder: Boolean = false,
    val folderFileCount: Int = 0,
    val folderEmptyCount: Int = 0
) {
    val dedupKey: String
        get() = sourceKey.takeIf { it.isNotBlank() }
            ?: filePath?.takeIf { it.isNotBlank() }
            ?: uri?.toString().orEmpty().ifBlank { id }

    val effectiveRelativePath: String
        get() = relativePath.ifBlank { name }
}

data class LocalManifestFile(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val sha256: String,
    val relativePath: String = ""
) {
    val effectiveRelativePath: String
        get() = relativePath.ifBlank { name }
}

data class LocalShareManifest(
    val transferId: String,
    val senderName: String,
    val files: List<LocalManifestFile>,
    val totalBytes: Long,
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
    val verified: Boolean = false,
    val relativePath: String = "",
    val status: TransferItemStatus = TransferItemStatus.PENDING,
    val errorMessage: String = ""
) {
    val effectiveRelativePath: String
        get() = relativePath.ifBlank { name }

    val fraction: Float
        get() = if (sizeBytes > 0L) {
            (transferredBytes.toDouble() / sizeBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else if (status == TransferItemStatus.COMPLETED || verified) {
            1f
        } else {
            0f
        }
}

data class LocalTransferProgress(
    val role: LocalTransferRole,
    val status: LocalTransferStatus = LocalTransferStatus.IDLE,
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
    val files: List<LocalFileProgress> = emptyList(),
    val folderProgress: List<FolderTransferProgress> = emptyList(),
    val speedMode: TransferSpeedMode = TransferSpeedMode.LIMITED_3_MBPS,
    val isVipUnlimited: Boolean = false,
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
    val sha256Verified: Boolean,
    val relativePath: String = ""
)

data class LocalTransferPreparation(
    val isChecking: Boolean = true,
    val selectedItemCount: Int = 0,
    val fileCount: Int = 0,
    val folderCount: Int = 0,
    val totalBytes: Long = 0L,
    val availableLocalBytes: Long = -1L,
    val isNetworkReady: Boolean = false,
    val networkLabel: String = "Checking connection…",
    val estimatedDurationSec: Long? = null,
    val isVipUnlimited: Boolean = false,
    val validationError: String = "",
    val readableFiles: List<LocalSelectedFile> = emptyList(),
    val emptyFolders: List<String> = emptyList()
)

object LocalShareFormatters {
    fun formatBytes(bytes: Long): String = ShareFormatters.formatBytes(bytes)
    fun formatDuration(durationMs: Long): String = ShareFormatters.formatDuration(durationMs)
    fun formatEta(etaSeconds: Long?): String = ShareFormatters.formatEta(etaSeconds)
    fun formatSpeed(bytesPerSecond: Long): String = ShareFormatters.formatSpeed(bytesPerSecond)
}
