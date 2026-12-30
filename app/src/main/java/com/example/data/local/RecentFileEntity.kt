package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import java.io.File
import java.util.Locale

@Entity(
    tableName = "recent_files",
    indices = [
        Index(value = ["addedTime"]),
        Index(value = ["detectedAtMs"]),
        Index(value = ["stableKey"]),
        Index(value = ["parentDirectory"])
    ]
)
data class RecentFileEntity(
    @PrimaryKey val normalizedPath: String,
    val id: String,
    val name: String,
    val path: String,
    val parentDirectory: String,
    val sizeBytes: Long,
    val modifiedTime: Long,
    /**
     * Kept for schema compatibility; mirrors effective sort timestamp (addedTime if reliable, else detectedAtMs).
     */
    val accessedTime: Long,
    val extension: String,
    val categoryName: String,
    val sourceName: String,
    val mimeType: String,
    val contentUriString: String?,
    val isHidden: Boolean,
    val actionType: String = ACTION_ADDED,
    /**
     * Authoritative creation/addition epoch ms supplied by Android/source.
     * 0L means no reliable creation/addition timestamp was available — NEVER invent a date.
     */
    val addedTime: Long = 0L,
    /**
     * Epoch ms when LinkUp first detected this item (used strictly as fallback ordering key when addedTime == 0L).
     */
    val detectedAtMs: Long = 0L,
    val hasReliableTimestamp: Boolean = true,
    val isDirectory: Boolean = false,
    val isApplication: Boolean = false,
    val packageName: String? = null,
    val sourceMethod: String = SOURCE_LINKUP_ACTION,
    val fileExists: Boolean = true,
    val isExternalStorage: Boolean = false,
    val stableKey: String = ""
) {
    /**
     * Timestamp suitable for displaying "Added ..." in UI, or null if no reliable timestamp exists.
     */
    val displayTimestampMillis: Long?
        get() = when {
            hasReliableTimestamp && addedTime > 0L -> addedTime
            else -> null
        }

    /**
     * Ordering timestamp so items stay newest-first even when Android omits DATE_ADDED.
     */
    val effectiveSortMillis: Long
        get() = when {
            addedTime > 0L -> addedTime
            detectedAtMs > 0L -> detectedAtMs
            else -> accessedTime
        }

    val displayTypeLabel: String
        get() = when {
            isApplication -> "APP"
            isDirectory -> "FOLDER"
            extension.isNotBlank() -> extension.uppercase(Locale.US)
            categoryName == FileCategory.PDF.name -> "PDF"
            categoryName == FileCategory.IMAGES.name -> "IMAGE"
            categoryName == FileCategory.VIDEOS.name -> "VIDEO"
            categoryName == FileCategory.AUDIO.name -> "AUDIO"
            categoryName == FileCategory.DOCUMENTS.name -> "DOC"
            categoryName == FileCategory.ARCHIVES.name -> "ARCHIVE"
            mimeType.isNotBlank() && mimeType != "application/octet-stream" -> {
                mimeType.substringAfter('/').substringBefore(';').uppercase(Locale.US).take(10)
            }
            else -> "FILE"
        }

    fun toFileItem(): FileItem {
        val cat = when {
            isApplication -> FileCategory.APK
            isDirectory -> FileCategory.OTHER
            else -> runCatching { FileCategory.valueOf(categoryName) }.getOrDefault(FileCategory.OTHER)
        }
        val src = runCatching { StorageSource.valueOf(sourceName) }.getOrDefault(StorageSource.LOCAL)
        return FileItem(
            id = id,
            name = name,
            path = path,
            sizeBytes = sizeBytes,
            modifiedTime = modifiedTime.takeIf { it > 0L } ?: addedTime,
            isDirectory = isDirectory,
            extension = extension,
            category = cat,
            source = src,
            isFavorite = false,
            isInVault = false,
            isSelected = false,
            mimeType = mimeType,
            contentUriString = contentUriString,
            parentDirectory = parentDirectory,
            isHidden = isHidden
        )
    }

    companion object {
        const val ACTION_OPENED = "OPENED" // Legacy constant only; never written to new tracking history
        const val ACTION_MODIFIED = "MODIFIED"
        const val ACTION_CREATED = "CREATED"
        const val ACTION_ADDED = "ADDED"
        const val ACTION_DOWNLOADED = "DOWNLOADED"
        const val ACTION_EXTRACTED = "EXTRACTED"
        const val ACTION_FOLDER_CREATED = "FOLDER_CREATED"
        const val ACTION_APP_INSTALLED = "APP_INSTALLED"

        const val SOURCE_MEDIA_STORE = "MEDIA_STORE"
        const val SOURCE_FILE_OBSERVER = "FILE_OBSERVER"
        const val SOURCE_LINKUP_ACTION = "LINKUP_ACTION"
        const val SOURCE_SAF = "SAF"
        const val SOURCE_PACKAGE_MANAGER = "PACKAGE_MANAGER"
        const val SOURCE_INCREMENTAL_SYNC = "INCREMENTAL_SYNC"

        fun normalizeKeyForPath(path: String): String {
            return when {
                path.startsWith("app://") || path.startsWith("saf://") || path.startsWith("content://") -> {
                    path.trim().lowercase(Locale.US)
                }
                else -> StorageScannerEngine.normalizePathKey(path)
            }
        }

        fun fromFileItem(
            item: FileItem,
            accessedTime: Long = 0L,
            actionType: String = if (item.isDirectory) ACTION_FOLDER_CREATED else ACTION_ADDED,
            addedTime: Long = accessedTime,
            detectedAtMs: Long = System.currentTimeMillis(),
            hasReliableTimestamp: Boolean = addedTime > 0L,
            isApplication: Boolean = false,
            packageName: String? = null,
            sourceMethod: String = SOURCE_LINKUP_ACTION,
            fileExists: Boolean = true,
            isExternalStorage: Boolean = item.source == StorageSource.SD_CARD || item.source == StorageSource.USB,
            stableKey: String = ""
        ): RecentFileEntity {
            val normalized = when {
                isApplication && !packageName.isNullOrBlank() -> "app://${packageName.lowercase(Locale.US)}"
                else -> normalizeKeyForPath(item.path)
            }
            val parent = item.parentDirectory.ifBlank {
                if (item.path.startsWith("content://") || item.path.startsWith("app://")) ""
                else File(item.path).parent.orEmpty()
            }
            val effectiveAdded = if (hasReliableTimestamp && addedTime > 0L) addedTime else 0L
            val sortTs = if (effectiveAdded > 0L) effectiveAdded else detectedAtMs
            val effectiveStableKey = stableKey.ifBlank {
                when {
                    isApplication && !packageName.isNullOrBlank() -> "pkg:${packageName.lowercase(Locale.US)}"
                    item.path.startsWith("content://") -> "saf:${item.path}"
                    else -> "path:$normalized"
                }
            }
            return RecentFileEntity(
                normalizedPath = normalized,
                id = item.id.ifBlank { "recent_${normalized.hashCode()}" },
                name = item.name,
                path = item.path,
                parentDirectory = parent,
                sizeBytes = item.sizeBytes.coerceAtLeast(0L),
                modifiedTime = item.modifiedTime.coerceAtLeast(0L),
                accessedTime = sortTs,
                extension = item.extension.lowercase(Locale.US),
                categoryName = if (item.isDirectory) FileCategory.OTHER.name else item.category.name,
                sourceName = item.source.name,
                mimeType = item.mimeType.ifBlank {
                    when {
                        isApplication -> "application/vnd.android.package-archive"
                        item.isDirectory -> "vnd.android.document/directory"
                        else -> "application/octet-stream"
                    }
                },
                contentUriString = item.contentUriString,
                isHidden = item.isHidden,
                actionType = actionType,
                addedTime = effectiveAdded,
                detectedAtMs = detectedAtMs.coerceAtLeast(0L),
                hasReliableTimestamp = effectiveAdded > 0L,
                isDirectory = item.isDirectory,
                isApplication = isApplication,
                packageName = packageName,
                sourceMethod = sourceMethod,
                fileExists = fileExists,
                isExternalStorage = isExternalStorage,
                stableKey = effectiveStableKey
            )
        }
    }
}
