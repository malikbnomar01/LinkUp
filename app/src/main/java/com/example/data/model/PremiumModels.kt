package com.example.data.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SubscriptionTier(val displayName: String, val priceMonthly: String) {
    FREE("LinkUp Basic", "Free Forever"),
    TRIAL("LinkUp Pro (7-Day Trial)", "Free Trial"),
    PREMIUM("LinkUp Pro Unlimited", "$4.99 / month")
}

data class PremiumToolDefinition(
    val id: String,
    val title: String,
    val category: String, // "Core Utilities", "Documents & Media", "Security & Cloud", "Intelligence & Automation"
    val description: String,
    val iconName: String,
    val isPremiumOnly: Boolean = true,
    val capabilities: List<String>
)

data class AutomationRule(
    val id: String,
    val name: String,
    val description: String,
    val triggerType: String, // "FILE_ADDED", "DAILY_SCHEDULE", "STORAGE_LOW"
    val fileExtensionFilter: String = "*",
    val sourceFolder: String,
    val targetFolder: String,
    val actionType: String, // "MOVE", "COPY", "COMPRESS", "CLEAN"
    val isEnabled: Boolean = true,
    val lastRunTimestamp: Long = 0,
    val executionCount: Int = 0
) {
    val lastRunFormatted: String
        get() = if (lastRunTimestamp == 0L) "Never" else {
            SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).format(Date(lastRunTimestamp))
        }
}

data class FileHistoryItem(
    val id: String,
    val fileName: String,
    val originalPath: String,
    val sizeBytes: Long,
    val actionType: String, // "EDITED", "RENAMED", "MOVED_TO_TRASH", "RESTORED", "VERSION_CREATED"
    val timestamp: Long = System.currentTimeMillis(),
    val versionTag: String = "v1.0",
    val canRestore: Boolean = true
) {
    val timeFormatted: String
        get() = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).format(Date(timestamp))
}

data class CloudTransferJob(
    val id: String,
    val fileName: String,
    val sourceProvider: String, // "Local Storage", "Google Drive", "OneDrive", "SMB Share"
    val targetProvider: String,
    val totalBytes: Long,
    val transferredBytes: Long,
    val status: String, // "QUEUED", "TRANSFERRING", "PAUSED", "COMPLETED", "FAILED"
    val speedMbps: Float = 4.2f,
    val errorReason: String? = null
) {
    val progress: Float
        get() = if (totalBytes > 0) (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class NetworkConnectionProfile(
    val id: String,
    val name: String,
    val protocol: String, // "SMB (Windows Share)", "SFTP (SSH)", "WebDAV"
    val host: String,
    val port: Int = 445,
    val username: String = "",
    val sharedFolder: String = "public",
    val isConnected: Boolean = false,
    val lastConnectedTime: Long = 0
)

data class SecurityAuditItem(
    val id: String,
    val fileName: String,
    val path: String,
    val checkType: String, // "INTEGRITY", "EXTENSION_MISMATCH", "HASH_VERIFICATION", "PERMISSIONS"
    val sha256Hash: String,
    val md5Hash: String,
    val status: String, // "SECURE", "WARNING", "VERIFIED", "CORRUPTED"
    val details: String,
    val timestamp: Long = System.currentTimeMillis()
)
