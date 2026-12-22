package com.example.share.model

import java.io.Serializable
import java.util.Locale

/**
 * 64-bit safe byte formatting utilities (supports multi-GB and TB files without overflow).
 */
object ShareFormatters {
    private const val KB = 1024.0
    private const val MB = KB * 1024.0
    private const val GB = MB * 1024.0
    private const val TB = GB * 1024.0

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val value = bytes.toDouble()
        return when {
            value >= TB -> String.format(Locale.US, "%.2f TB", value / TB)
            value >= GB -> String.format(Locale.US, "%.2f GB", value / GB)
            value >= MB -> String.format(Locale.US, "%.1f MB", value / MB)
            value >= KB -> String.format(Locale.US, "%.1f KB", value / KB)
            else -> "$bytes B"
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 KB/s"
        val value = bytesPerSec.toDouble()
        return when {
            value >= MB -> String.format(Locale.US, "%.2f MB/s", value / MB)
            else -> String.format(Locale.US, "%.1f KB/s", value / KB)
        }
    }

    fun formatDurationSeconds(secs: Long?): String {
        if (secs == null) return "Calculating..."
        if (secs <= 0L) return "Finishing..."
        val h = secs / 3600L
        val m = (secs % 3600L) / 60L
        val s = secs % 60L
        return when {
            h > 0L -> "${h}h ${m}m ${s}s remaining"
            m > 0L -> "${m}m ${s}s remaining"
            else -> "${s}s remaining"
        }
    }
}

/**
 * Explicit state machine for file transfers.
 * Valid transitions:
 * IDLE -> DISCOVERING -> CONNECTING -> AWAITING_ACCEPTANCE -> PREPARING -> TRANSFERRING -> VERIFYING -> COMPLETED
 * Pause/interruption transitions: TRANSFERRING <-> PAUSED / INTERRUPTED / RECONNECTING -> TRANSFERRING
 * Any state can transition to FAILED, CANCELLED, REJECTED, or EXPIRED.
 */
enum class TransferState {
    IDLE,
    DISCOVERING,
    CONNECTING,
    AWAITING_ACCEPTANCE,
    PREPARING,
    TRANSFERRING,
    PAUSED,
    INTERRUPTED,
    RECONNECTING,
    VERIFYING,
    COMPLETED,
    PARTIALLY_COMPLETED,
    FAILED,
    CANCELLED,
    REJECTED,
    EXPIRED
}

enum class ConnectionMethod(val label: String) {
    QR_CODE("QR Code"),
    NEARBY_DEVICES("Nearby Devices"),
    SAME_WIFI("Same Wi-Fi"),
    HOTSPOT("Hotspot")
}

/**
 * Granular connection lifecycle states displayed in the LinkUp Share pairing UI.
 */
enum class ConnectionStatus(val displayLabel: String) {
    IDLE("Ready"),
    PREPARING_CONNECTION("Preparing connection"),
    ENABLING_WIFI("Enabling Wi-Fi"),
    ACTIVATING_HOTSPOT("Activating hotspot"),
    WAITING_FOR_RECEIVER("Waiting for receiver"),
    SEARCHING_FOR_DEVICES("Searching for devices"),
    DEVICE_DETECTED("Device detected"),
    CONNECTING("Connecting"),
    AWAITING_APPROVAL("Awaiting approval"),
    CONNECTED_SUCCESSFULLY("Connected successfully"),
    CONNECTION_INTERRUPTED("Connection interrupted"),
    RECONNECTING("Reconnecting")
}

enum class TransferDirection {
    SEND,
    RECEIVE
}

enum class TransferMode {
    NEARBY_WIFI,      // Free nearby high-speed Wi-Fi / Hotspot socket transfer
    NEARBY_P2P,       // Free nearby Wi-Fi Direct peer connection
    REMOTE_SECURE     // VIP internet encrypted remote transfer
}

/**
 * Real hotspot credentials returned by Android LocalOnlyHotspot or provided by the user.
 */
data class HotspotCredentials(
    val ssid: String,
    val passphrase: String,
    val isSystemManaged: Boolean = true,
    val gatewayIp: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

/**
 * Manifest item representing an individual file (optionally inside a preserved folder path) to transfer.
 */
data class FileManifestItem(
    val fileId: String,
    val fileName: String,
    val declaredSizeBytes: Long,
    val mimeType: String,
    val sha256Checksum: String = "",
    val localUriString: String? = null,
    val localFilePath: String? = null,
    val status: String = "PENDING", // PENDING, TRANSFERRING, VERIFIED, FAILED, SKIPPED, PAUSED
    val bytesTransferred: Long = 0L,
    val failureReason: String? = null,
    val relativePath: String = "" // Preserved relative folder path e.g. "TripPhotos/Day1/img.jpg"
) : Serializable {
    val displayPath: String
        get() = relativePath.takeIf { it.isNotBlank() } ?: fileName

    val isApk: Boolean
        get() = fileName.endsWith(".apk", ignoreCase = true) ||
            mimeType.equals("application/vnd.android.package-archive", ignoreCase = true)

    val formattedSize: String
        get() = ShareFormatters.formatBytes(declaredSizeBytes)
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
    val isEncrypted: Boolean = true,
    val sessionId: String = "",
    val expiresAtEpochMs: Long = 0L,
    val chunkSizeBytes: Int = DEFAULT_CHUNK_SIZE_BYTES
) : Serializable {
    val isExpired: Boolean
        get() = expiresAtEpochMs > 0L && System.currentTimeMillis() > expiresAtEpochMs

    val formattedTotalSize: String
        get() = ShareFormatters.formatBytes(totalBytes)

    companion object {
        const val DEFAULT_CHUNK_SIZE_BYTES: Int = 4 * 1024 * 1024 // 4 MB chunks for fast resume & integrity
    }
}

/**
 * Discovered peer for nearby wireless sharing (LAN, NSD, UDP, QR, Hotspot, or Wi-Fi Direct).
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
    val lastSeenTimestamp: Long = System.currentTimeMillis(),
    val connectionMethod: ConnectionMethod = ConnectionMethod.SAME_WIFI,
    val sessionId: String = "",
    val expiresAtEpochMs: Long = 0L,
    val hotspotSsid: String = "",
    val hotspotPassword: String = "",
    val keyFingerprint: String = "",
    val isWifiDirect: Boolean = false,
    val wifiDirectDeviceAddress: String = ""
) {
    val isExpired: Boolean
        get() = expiresAtEpochMs > 0L && System.currentTimeMillis() > expiresAtEpochMs
}

data class FileConflictPrompt(
    val fileName: String,
    val targetFolderDisplay: String,
    val existingFileSizeBytes: Long,
    val remainingDuplicateHint: Boolean = false
)

/**
 * Live per-file progress row shown in the transfer screen for both sender and receiver.
 */
data class FileTransferItemProgress(
    val fileId: String,
    val fileName: String,
    val relativePath: String = "",
    val totalBytes: Long = 0L,
    val bytesTransferred: Long = 0L,
    val status: String = "PENDING", // PENDING, TRANSFERRING, PAUSED, VERIFYING, VERIFIED, FAILED, SKIPPED
    val failureReason: String? = null,
    val verifiedChecksum: Boolean = false,
    val savedFilePath: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (bytesTransferred.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f) else if (status == "VERIFIED") 1f else 0f

    val formattedTransferred: String
        get() = ShareFormatters.formatBytes(bytesTransferred)

    val formattedTotal: String
        get() = ShareFormatters.formatBytes(totalBytes)
}

/**
 * Persistent record of a completed/failed/interrupted transfer's saved files for History "Open File/Folder".
 */
data class TransferSavedFileRecord(
    val transferId: String,
    val filePaths: List<String>,
    val rootDirectory: String,
    val direction: String,
    val peerName: String,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Remote invitation for VIP cloud sharing across different networks.
 */
data class RemoteTransferInvitation(
    val invitationId: String,
    val senderUid: String,
    val senderEmail: String,
    val recipientEmailOrLink: String,
    val fileManifest: FileManifest,
    val createdAt: Long = System.currentTimeMillis(),
    val expiresAt: Long = System.currentTimeMillis() + (8 * 60 * 60 * 1000L), // Max 8 hours
    val downloadLimit: Int = 3,
    val downloadCount: Int = 0,
    val status: String = "ACTIVE", // ACTIVE, ACCEPTED, REJECTED, EXPIRED, REVOKED
    val isE2eEncrypted: Boolean = true,
    val shareUrl: String = "https://linkup.app/share/$invitationId",
    val accessCode: String = "",
    val hasPasscode: Boolean = false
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
    val verifiedFilesCount: Int = 0,
    val peerDeviceName: String = "",
    val bytesRemaining: Long = (totalBytes - bytesTransferred).coerceAtLeast(0L),
    val perFileProgress: List<FileTransferItemProgress> = emptyList(),
    val isPaused: Boolean = false,
    val canResume: Boolean = false,
    val isEncrypted: Boolean = true,
    val connectionMethod: ConnectionMethod = ConnectionMethod.SAME_WIFI,
    val direction: TransferDirection = TransferDirection.SEND,
    val lastVerifiedChunkIndex: Int = -1
) {
    val formattedSpeed: String
        get() = ShareFormatters.formatSpeed(transferSpeedBytesPerSec)

    val formattedRemainingTime: String
        get() = ShareFormatters.formatDurationSeconds(estimatedRemainingTimeSeconds)

    val formattedTransferred: String
        get() = ShareFormatters.formatBytes(bytesTransferred)

    val formattedTotal: String
        get() = ShareFormatters.formatBytes(totalBytes)

    val formattedRemainingBytes: String
        get() = ShareFormatters.formatBytes((totalBytes - bytesTransferred).coerceAtLeast(0L))
}
