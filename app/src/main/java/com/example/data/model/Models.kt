package com.example.data.model

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey

enum class StorageSource(val displayName: String) {
    LOCAL("Local Storage"),
    SD_CARD("SD Card"),
    USB("USB / OTG"),
    GOOGLE_DRIVE("Google Drive"),
    ADD_STORAGE("Add Storage")
}

enum class FileCategory(val displayName: String) {
    ALL("All Files"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Documents"),
    PDF("PDF"),
    APK("APK"),
    ARCHIVES("Archives"),
    APPLICATIONS("Applications"),
    DOWNLOADS("Downloads"),
    OTHER("Other Files"),
    NOTES("Notes")
}

@Immutable
data class FileItem(
    val id: String,
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val modifiedTime: Long,
    val isDirectory: Boolean,
    val extension: String = "",
    val category: FileCategory = FileCategory.OTHER,
    val source: StorageSource = StorageSource.LOCAL,
    val isFavorite: Boolean = false,
    val isInVault: Boolean = false,
    val isSelected: Boolean = false,
    val mimeType: String = "application/octet-stream",
    val contentUriString: String? = null,
    val parentDirectory: String = "",
    val isHidden: Boolean = false
) {
    val formattedSize: String
        get() {
            if (isDirectory) return "Folder"
            return StorageDevice.formatBytes(sizeBytes)
        }
}

@Immutable
data class StorageDevice(
    val source: StorageSource,
    val totalBytes: Long,
    val freeBytes: Long,
    val isConnected: Boolean,
    val mountPath: String = "",
    val statusText: String = "Ready",
    val volumeLabel: String = ""
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0)
    val usedRatio: Float get() = if (totalBytes > 0) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val formattedTotal: String get() = formatBytes(totalBytes)
    val formattedFree: String get() = formatBytes(freeBytes)
    val formattedUsed: String get() = formatBytes(usedBytes)

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val kb = bytes / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format(java.util.Locale.US, "%.2f GB", gb)
                mb >= 1.0 -> String.format(java.util.Locale.US, "%.1f MB", mb)
                kb >= 1.0 -> String.format(java.util.Locale.US, "%.1f KB", kb)
                else -> "$bytes B"
            }
        }
    }
}

@Immutable
data class StorageScanState(
    val isScanning: Boolean = false,
    val progressFraction: Float = 0f,
    val scannedDirectories: Int = 0,
    val discoveredFilesCount: Int = 0,
    val discoveredFoldersCount: Int = 0,
    val currentDirectory: String = "",
    val lastScanTimeMillis: Long = 0L,
    val statusMessage: String = "Idle",
    val errorMessage: String? = null
)

@Immutable
data class StorageDashboardStats(
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val totalFilesCount: Int = 0,
    val totalFoldersCount: Int = 0,
    val hiddenItemsCount: Int = 0,
    val totalIndexedBytes: Long = 0L,
    val categorySizes: Map<FileCategory, Long> = emptyMap(),
    val categoryCounts: Map<FileCategory, Int> = emptyMap()
)

@Entity(tableName = "notes")
data class Note(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val category: String = "NOTES", // "NOTES", "TODO", "IDEAS", "CHECKLIST", "DRAWING"
    val isPinned: Boolean = false,
    val isDone: Boolean = false,
    val inVault: Boolean = false,
    val colorTag: Long = 0xFF2563EB,
    val notebookName: String = "General",
    val isFavorite: Boolean = false,
    val isArchived: Boolean = false,
    val isTrashed: Boolean = false,
    val isLocked: Boolean = false,
    val tags: String = "",
    val checklistJson: String = "",
    val drawingData: String = "",
    val attachments: String = "",
    val reminderTime: Long? = null,
    val createdTimestamp: Long = System.currentTimeMillis()
)

typealias NoteItem = Note

@Entity(tableName = "notebooks")
data class Notebook(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val color: Long = 0xFF6366F1,
    val iconName: String = "Folder",
    val description: String = "",
    val createdTimestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "note_tags")
data class NoteTag(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val color: Long = 0xFF2563EB
)


@Immutable
data class ToolItem(
    val id: String,
    val title: String,
    val description: String,
    val category: String, // "Share & Connect", "Media", "File & Document Tools", "Security"
    val iconName: String,
    val isPro: Boolean = false
)

@Immutable
data class NotificationItem(
    val id: String,
    val title: String,
    val message: String,
    val timeFormatted: String,
    val isRead: Boolean = false,
    val type: String = "INFO" // "INFO", "SECURITY", "STORAGE", "TRANSFER"
)

@Immutable
data class ExternalStorageAccount(
    val id: String,
    val name: String,
    val provider: String,
    val accountEmailOrHost: String,
    val totalBytes: Long = 15L * 1024 * 1024 * 1024,
    val usedBytes: Long = 3L * 1024 * 1024 * 1024,
    val isConnected: Boolean = true,
    val lastSyncTime: String = "Just now",
    val files: List<FileItem> = emptyList(),
    val mountedPath: String = ""
)

