package com.example.data.model

import androidx.compose.runtime.Immutable

enum class CloudInsightProvider(
    val displayName: String,
    val brandColorHex: Long
) {
    GOOGLE_DRIVE("Google Drive", 0xFF1A73E8L),
    DROPBOX("Dropbox", 0xFF0061FFL),
    ONEDRIVE("OneDrive", 0xFF0078D4L);

    companion object {
        fun fromRawProvider(raw: String?): CloudInsightProvider? {
            val normalized = raw?.trim()?.lowercase(java.util.Locale.ROOT).orEmpty()
            return when {
                normalized.contains("google") || normalized == "drive" -> GOOGLE_DRIVE
                normalized.contains("dropbox") -> DROPBOX
                normalized.contains("onedrive") || normalized.contains("one drive") || normalized.contains("microsoft") -> ONEDRIVE
                else -> null
            }
        }
    }
}

@Immutable
data class InternalStorageInsight(
    val isAvailable: Boolean = false,
    val volumeLabel: String = "Internal Storage",
    val mountPath: String = "",
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val indexedFilesCount: Int = 0,
    val categoryBreakdown: Map<FileCategory, Long> = emptyMap(),
    val categoryCounts: Map<FileCategory, Int> = emptyMap()
) {
    val usedRatio: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

@Immutable
data class SdCardStorageInsight(
    val isDetected: Boolean = false,
    val isMounted: Boolean = false,
    val isReadable: Boolean = false,
    val volumeLabel: String = "SD Card",
    val mountPath: String = "",
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val statusMessage: String = "No SD card detected",
    val categoryBreakdown: Map<FileCategory, Long> = emptyMap(),
    val categoryCounts: Map<FileCategory, Int> = emptyMap()
) {
    val usedRatio: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

@Immutable
data class CloudStorageInsight(
    val id: String,
    val provider: CloudInsightProvider,
    val accountName: String,
    val accountEmail: String,
    val totalQuotaBytes: Long,
    val usedBytes: Long,
    val availableBytes: Long,
    val hasQuotaMetadata: Boolean,
    val isConnected: Boolean,
    val statusLabel: String,
    val lastSyncLabel: String
) {
    val usedRatio: Float
        get() = if (totalQuotaBytes > 0L) (usedBytes.toFloat() / totalQuotaBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

@Immutable
data class StorageInsightsSummary(
    val internalStorage: InternalStorageInsight = InternalStorageInsight(),
    val sdCard: SdCardStorageInsight = SdCardStorageInsight(),
    val cloudAccounts: List<CloudStorageInsight> = emptyList(),
    val hasStoragePermission: Boolean = false,
    val isRefreshing: Boolean = false,
    val lastUpdatedMs: Long = 0L
)

@Immutable
data class EmptyFolderItem(
    val name: String,
    val path: String,
    val modifiedTime: Long,
    val parentDirectory: String,
    val source: StorageSource = StorageSource.LOCAL
)

enum class LargeFilesSortOption(val label: String) {
    LARGEST("Largest"),
    SMALLEST("Smallest"),
    FILE_TYPE("File Type")
}

enum class OldDownloadsSortOption(val label: String) {
    DATE_OLDEST("Oldest First"),
    DATE_NEWEST("Newest First"),
    SIZE("Size"),
    FILE_TYPE("File Type")
}

enum class RecentlyModifiedSortOption(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest")
}
