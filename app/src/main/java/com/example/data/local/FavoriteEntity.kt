package com.example.data.local

import android.content.Context
import android.net.Uri
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.FavoriteItem
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import java.io.File

@Entity(
    tableName = "favorites",
    indices = [
        Index(value = ["normalizedPath"], unique = true)
    ]
)
data class FavoriteEntity(
    @PrimaryKey
    val normalizedPath: String,
    val originalPath: String,
    val name: String,
    val parentPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val categoryName: String,
    val extension: String,
    val mimeType: String,
    val contentUriString: String?,
    val addedAt: Long,
    val modifiedTime: Long
) {
    fun toDomain(context: Context? = null, checkAvailability: Boolean = true): FavoriteItem {
        val resolvedCategory = FileCategory.values().firstOrNull { it.name == categoryName }
            ?: FileCategory.OTHER

        val file = if (originalPath.isNotBlank() && originalPath.startsWith("/")) {
            File(originalPath)
        } else {
            null
        }

        val available = if (!checkAvailability) {
            true
        } else when {
            file != null && file.exists() -> true
            !contentUriString.isNullOrBlank() && context != null -> {
                try {
                    context.contentResolver.query(
                        Uri.parse(contentUriString),
                        arrayOf("_id"),
                        null,
                        null,
                        null
                    )?.use { cursor -> cursor.moveToFirst() } ?: false
                } catch (_: Exception) {
                    false
                }
            }
            else -> false
        }

        val liveSize = if (file != null && file.exists() && !isDirectory) {
            file.length()
        } else {
            sizeBytes
        }

        val liveModified = if (file != null && file.exists()) {
            file.lastModified().takeIf { it > 0L } ?: modifiedTime
        } else {
            modifiedTime
        }

        return FavoriteItem(
            normalizedPath = normalizedPath,
            path = originalPath,
            name = name,
            parentPath = parentPath,
            isDirectory = isDirectory,
            sizeBytes = liveSize,
            category = resolvedCategory,
            extension = extension,
            mimeType = mimeType,
            contentUriString = contentUriString,
            addedAt = addedAt,
            modifiedTime = liveModified,
            isAvailable = available
        )
    }

    companion object {
        fun normalizeKey(path: String, contentUriString: String? = null): String {
            val cleanedPath = path.trim()
            return if (cleanedPath.isNotBlank()) {
                StorageScannerEngine.normalizePathKey(cleanedPath)
            } else {
                contentUriString?.trim().orEmpty()
            }
        }

        fun fromFileItem(item: FileItem, addedAt: Long = System.currentTimeMillis()): FavoriteEntity {
            val file = if (item.path.isNotBlank()) File(item.path) else null
            val isDir = item.isDirectory || (file?.exists() == true && file.isDirectory)
            val resolvedName = item.name.ifBlank { file?.name ?: "Favorite" }
            val resolvedExt = if (isDir) {
                ""
            } else {
                item.extension.ifBlank { StorageScannerEngine.extractExtension(resolvedName) }
            }
            val resolvedMime = if (isDir) {
                "vnd.android.document/directory"
            } else {
                item.mimeType.ifBlank { StorageScannerEngine.detectMimeType(resolvedName, resolvedExt, null) }
            }
            val resolvedCategory = if (isDir) {
                FileCategory.ALL
            } else {
                item.category.takeIf { it != FileCategory.ALL }
                    ?: StorageScannerEngine.determineCategory(resolvedExt, resolvedMime, item.path, false)
            }
            val resolvedParent = item.parentDirectory.ifBlank {
                file?.parent ?: ""
            }
            val resolvedSize = when {
                file != null && file.exists() && !isDir -> file.length()
                else -> item.sizeBytes
            }
            val resolvedModified = when {
                file != null && file.exists() -> file.lastModified().takeIf { it > 0L } ?: item.modifiedTime
                else -> item.modifiedTime
            }

            return FavoriteEntity(
                normalizedPath = normalizeKey(item.path, item.contentUriString),
                originalPath = item.path.ifBlank { item.contentUriString.orEmpty() },
                name = resolvedName,
                parentPath = resolvedParent,
                isDirectory = isDir,
                sizeBytes = resolvedSize,
                categoryName = resolvedCategory.name,
                extension = resolvedExt,
                mimeType = resolvedMime,
                contentUriString = item.contentUriString,
                addedAt = addedAt,
                modifiedTime = resolvedModified
            )
        }
    }
}
