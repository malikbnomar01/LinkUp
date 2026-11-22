package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.FileCategory
import com.example.data.model.TrashItem

@Entity(
    tableName = "trash_items",
    indices = [
        Index(value = ["normalizedOriginalPath"]),
        Index(value = ["deletedAt"])
    ]
)
data class TrashItemEntity(
    @PrimaryKey val id: String,
    val name: String,
    val originalPath: String,
    val normalizedOriginalPath: String,
    val originalParentPath: String,
    val trashedPath: String,
    val contentUriString: String?,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val itemCount: Int,
    val fileTypeLabel: String,
    val extension: String,
    val mimeType: String,
    val categoryName: String,
    val deletedAt: Long,
    val originalModifiedTime: Long,
    val isHidden: Boolean
) {
    fun toDomain(): TrashItem {
        val category = try {
            FileCategory.valueOf(categoryName)
        } catch (_: Exception) {
            FileCategory.OTHER
        }
        return TrashItem(
            id = id,
            name = name,
            originalPath = originalPath,
            originalParentPath = originalParentPath,
            trashedPath = trashedPath,
            contentUriString = contentUriString,
            isDirectory = isDirectory,
            sizeBytes = sizeBytes,
            itemCount = itemCount,
            fileTypeLabel = fileTypeLabel,
            extension = extension,
            mimeType = mimeType,
            category = category,
            deletedAt = deletedAt,
            originalModifiedTime = originalModifiedTime,
            isHidden = isHidden
        )
    }

    companion object {
        fun fromDomain(item: TrashItem): TrashItemEntity {
            return TrashItemEntity(
                id = item.id,
                name = item.name,
                originalPath = item.originalPath,
                normalizedOriginalPath = StorageScannerEngine.normalizePathKey(item.originalPath),
                originalParentPath = item.originalParentPath,
                trashedPath = item.trashedPath,
                contentUriString = item.contentUriString,
                isDirectory = item.isDirectory,
                sizeBytes = item.sizeBytes,
                itemCount = item.itemCount,
                fileTypeLabel = item.fileTypeLabel,
                extension = item.extension,
                mimeType = item.mimeType,
                categoryName = item.category.name,
                deletedAt = item.deletedAt,
                originalModifiedTime = item.originalModifiedTime,
                isHidden = item.isHidden
            )
        }
    }
}
