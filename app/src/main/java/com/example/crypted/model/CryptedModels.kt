package com.example.crypted.model

import androidx.compose.runtime.Immutable
import java.util.Locale

enum class CryptedCategory(val label: String) {
    ALL("All"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    MUSIC("Music"),
    DOCUMENTS("Documents"),
    FOLDERS("Folders"),
    OTHERS("Others");

    companion object {
        fun fromFileNameAndMime(name: String, mimeType: String, isFolder: Boolean): CryptedCategory {
            if (isFolder) return FOLDERS
            val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
            val mime = mimeType.lowercase(Locale.US)
            return when {
                mime.startsWith("image/") || ext in IMAGE_EXTS -> IMAGES
                mime.startsWith("video/") || ext in VIDEO_EXTS -> VIDEOS
                mime.startsWith("audio/") || ext in AUDIO_EXTS -> MUSIC
                mime.startsWith("text/") || mime == "application/pdf" || ext in DOC_EXTS -> DOCUMENTS
                else -> OTHERS
            }
        }

        private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg", "tif", "tiff")
        private val VIDEO_EXTS = setOf("mp4", "mkv", "mov", "avi", "webm", "flv", "wmv", "3gp", "m4v", "ts", "mts")
        private val AUDIO_EXTS = setOf("mp3", "wav", "m4a", "aac", "flac", "ogg", "opus", "wma", "amr", "mid", "midi")
        private val DOC_EXTS = setOf(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
            "txt", "md", "rtf", "csv", "json", "xml", "html", "htm", "log", "epub", "odt", "ods", "odp"
        )
    }
}

enum class CryptedStatus(val displayLabel: String) {
    ENCRYPTED_HIDDEN("Encrypted • Hidden"),
    ENCRYPTED_ORIGINAL_EXISTS("Encrypted • Original still exists"),
    INTERRUPTED("Interrupted"),
    FAILED("Failed")
}

enum class CryptedAuthMethod {
    PIN,
    PASSWORD
}

enum class CryptedSort(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    NAME_ASC("Name A–Z"),
    SIZE_DESC("Largest"),
    SIZE_ASC("Smallest")
}

enum class CryptedLockTimeout(val label: String, val timeoutMs: Long) {
    IMMEDIATE("Immediately", 0L),
    SECONDS_30("30 seconds", 30_000L),
    MINUTES_1("1 minute", 60_000L),
    MINUTES_5("5 minutes", 5 * 60_000L),
    MINUTES_15("15 minutes", 15 * 60_000L)
}

@Immutable
data class CryptedItem(
    val id: String,
    val name: String,
    val extension: String,
    val mimeType: String,
    val category: CryptedCategory,
    val isFolder: Boolean = false,
    val parentFolderId: String? = null,
    val originalPath: String,
    val originalUri: String? = null,
    val originalSizeBytes: Long,
    val encryptedSizeBytes: Long,
    val sha256Hex: String,
    val blobId: String? = null,
    val encryptedAtMs: Long,
    val originalRemoved: Boolean,
    val status: CryptedStatus,
    val statusMessage: String? = null
) {
    val displaySize: String
        get() = formatByteSize(originalSizeBytes)

    val displayType: String
        get() = when {
            isFolder -> "Folder"
            extension.isNotBlank() -> extension.uppercase(Locale.US)
            mimeType.isNotBlank() -> mimeType.substringAfter('/').uppercase(Locale.US)
            else -> "FILE"
        }
}

@Immutable
data class CryptedSettings(
    val isConfigured: Boolean = false,
    val authMethod: CryptedAuthMethod = CryptedAuthMethod.PIN,
    val biometricEnabled: Boolean = false,
    val lockOnBackground: Boolean = true,
    val autoLockTimeout: CryptedLockTimeout = CryptedLockTimeout.MINUTES_1,
    val hasRecoveryCode: Boolean = false,
    val lastBackupAtMs: Long = 0L
)

@Immutable
data class CryptedPendingImport(
    val id: String,
    val name: String,
    val mimeType: String,
    val category: CryptedCategory,
    val sizeBytes: Long,
    val originalLocation: String,
    val isFolder: Boolean = false,
    val childCount: Int = 0,
    val sourceUri: String? = null,
    val sourcePath: String? = null
)

@Immutable
data class CryptedProgress(
    val operationLabel: String,
    val currentFileName: String,
    val processedBytes: Long,
    val totalBytes: Long,
    val processedItems: Int,
    val totalItems: Int
) {
    val fraction: Float
        get() = when {
            totalBytes > 0L -> (processedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
            totalItems > 0 -> (processedItems.toFloat() / totalItems.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

@Immutable
data class CryptedStorageStats(
    val itemCount: Int = 0,
    val folderCount: Int = 0,
    val encryptedTotalBytes: Long = 0L,
    val originalTotalBytes: Long = 0L,
    val originalStillExistsCount: Int = 0
)

@Immutable
data class CryptedOperationResult(
    val succeeded: Int,
    val originalsRemoved: Int,
    val originalsStillExist: Int,
    val duplicatesSkipped: Int,
    val failed: Int,
    val messages: List<String> = emptyList()
)

@Immutable
data class CryptedBackupResult(
    val success: Boolean,
    val itemsExportedOrImported: Int = 0,
    val bytesProcessed: Long = 0L,
    val message: String
)

enum class CryptedJournalState {
    ENCRYPTING,
    VERIFYING,
    REMOVING_ORIGINAL,
    DECRYPTING,
    COMPLETED,
    FAILED
}

data class CryptedJournalEntry(
    val opId: String,
    val itemId: String?,
    val blobId: String?,
    val state: CryptedJournalState,
    val startedAtMs: Long,
    val description: String
)

data class CryptedRestoreRequest(
    val items: List<CryptedItem>,
    val destinationPath: String? = null,
    val destinationTreeUri: String? = null,
    val deleteEncryptedAfterVerifiedRestore: Boolean = false
)

fun formatByteSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    if (safe < 1024L) return "$safe B"
    val kb = safe / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    if (gb < 1024.0) return String.format(Locale.US, "%.2f GB", gb)
    val tb = gb / 1024.0
    return String.format(Locale.US, "%.2f TB", tb)
}

/**
 * Sanitizes a relative file or folder name so restore operations can never escape
 * the chosen destination directory via path traversal segments.
 */
fun sanitizeSafeEntryName(rawName: String, fallback: String = "item"): String {
    val stripped = rawName
        .replace('\\', '/')
        .substringAfterLast('/')
        .replace("\u0000", "")
        .trim()
    val cleaned = stripped.filterNot { it == '/' || it == '\\' || it < ' ' }
    return when {
        cleaned.isBlank() || cleaned == "." || cleaned == ".." -> fallback
        else -> cleaned.take(200)
    }
}
