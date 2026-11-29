package com.example.share.model

import java.io.Serializable

/**
 * Explicit state machine for file transfers.
 * Valid transitions:
 * IDLE -> DISCOVERING -> CONNECTING -> AWAITING_ACCEPTANCE -> PREPARING -> TRANSFERRING -> VERIFYING -> COMPLETED
 * Any state can transition to FAILED, CANCELLED, REJECTED, or EXPIRED.
 */
enum class TransferState {
    IDLE,
    DISCOVERING,
    CONNECTING,
    AWAITING_ACCEPTANCE,
    PREPARING,
    TRANSFERRING,
    VERIFYING,
    COMPLETED,
    PARTIALLY_COMPLETED,
    FAILED,
    CANCELLED,
    REJECTED,
    EXPIRED
}

enum class TransferDirection {
    SEND,
    RECEIVE
}

enum class TransferMode {
    NEARBY_WIFI,      // Free nearby high-speed Wi-Fi / Hotspot socket transfer
    NEARBY_P2P,       // Free nearby peer direct connection
    REMOTE_SECURE     // Premium internet encrypted remote transfer
}

/**
 * Manifest item representing an individual file to transfer.
 */
data class FileManifestItem(
    val fileId: String,
    val fileName: String,
    val declaredSizeBytes: Long,
    val mimeType: String,
    val sha256Checksum: String = "",
    val localUriString: String? = null,
    val localFilePath: String? = null,
    val status: String = "PENDING", // PENDING, TRANSFERRING, VERIFIED, FAILED, SKIPPED
    val bytesTransferred: Long = 0L,
    val failureReason: String? = null
) : Serializable {
    val formattedSize: String
        get() {
            if (declaredSizeBytes <= 0) return "0 B"
            val kb = declaredSizeBytes / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format("%.2f GB", gb)
                mb >= 1.0 -> String.format("%.1f MB", mb)
                kb >= 1.0 -> String.format("%.1f KB", kb)
                else -> "$declaredSizeBytes B"
            }
        }
}

/**
 * File manifest exchanged between sender and receiver before transfer begins.
 */
data class FileManifest(
    val transferId: String,
    val senderDeviceName: String,
    val senderDeviceId: String,
    val receiverDeviceName: String? = null,
    val mode: TransferMode = TransferMode.NEARBY_WIFI,
    val items: List<FileManifestItem>,
    val totalBytes: Long = items.sumOf { it.declaredSizeBytes },
    val sessionPin: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val isEncrypted: Boolean = true
) : Serializable {
    val formattedTotalSize: String
        get() {
            if (totalBytes <= 0) return "0 B"
            val kb = totalBytes / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format("%.2f GB", gb)
                mb >= 1.0 -> String.format("%.1f MB", mb)
                kb >= 1.0 -> String.format("%.1f KB", kb)
                else -> "$totalBytes B"
            }
        }
}

/**
 * Discovered peer for nearby wireless sharing.
 */
data class DiscoveredPeer(
    val deviceId: String,
    val deviceName: String,
    val ipAddress: String,
    val port: Int = 8989,
    val transportType: TransferMode = TransferMode.NEARBY_WIFI,
    val signalStrengthDbm: Int = -50,
    val pinRequired: Boolean = true,
    val sessionPin: String = "",
    val lastSeenTimestamp: Long = System.currentTimeMillis()
)

data class FileConflictPrompt(
    val fileName: String,
    val targetFolderDisplay: String,
    val existingFileSizeBytes: Long,
    val remainingDuplicateHint: Boolean = false
)

/**
 * Remote invitation for premium cloud sharing across different networks.
 */
data class RemoteTransferInvitation(
    val invitationId: String,
    val senderUid: String,
    val senderEmail: String,
    val recipientEmailOrLink: String,
    val fileManifest: FileManifest,
    val createdAt: Long = System.currentTimeMillis(),
    val expiresAt: Long = System.currentTimeMillis() + (24 * 60 * 60 * 1000L), // 24 hours
    val downloadLimit: Int = 3,
    val downloadCount: Int = 0,
    val status: String = "ACTIVE", // ACTIVE, ACCEPTED, REJECTED, EXPIRED, REVOKED
    val isE2eEncrypted: Boolean = true,
    val shareUrl: String = "https://linkup.app/share/$invitationId"
) {
    val isExpired: Boolean get() = System.currentTimeMillis() > expiresAt
}

/**
 * Live progress snapshot calculated from real bytes transferred.
 */
data class TransferProgressSnapshot(
    val transferId: String,
    val currentFileName: String = "",
    val currentFileIndex: Int = 0,
    val totalFiles: Int = 0,
    val bytesTransferred: Long = 0L,
    val totalBytes: Long = 0L,
    val progressPercentage: Float = 0f,
    val transferSpeedBytesPerSec: Long = 0L,
    val estimatedRemainingTimeSeconds: Long? = null,
    val state: TransferState = TransferState.IDLE,
    val statusMessage: String = "",
    val verifiedFilesCount: Int = 0
) {
    val formattedSpeed: String
        get() {
            if (transferSpeedBytesPerSec <= 0) return "0 KB/s"
            val kb = transferSpeedBytesPerSec / 1024.0
            val mb = kb / 1024.0
            return when {
                mb >= 1.0 -> String.format("%.2f MB/s", mb)
                else -> String.format("%.1f KB/s", kb)
            }
        }

    val formattedRemainingTime: String
        get() {
            val secs = estimatedRemainingTimeSeconds ?: return "Calculating..."
            if (secs <= 0) return "Finishing..."
            val m = secs / 60
            val s = secs % 60
            return if (m > 0) "${m}m ${s}s remaining" else "${s}s remaining"
        }
}
