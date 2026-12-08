package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource

@Entity(
    tableName = "indexed_files",
    indices = [
        Index(value = ["categoryName"]),
        Index(value = ["parentDirectory"]),
        Index(value = ["isDirectory"]),
        Index(value = ["isHidden"]),
        Index(value = ["extension"]),
        Index(value = ["isDirectory", "modifiedTime"]),
        Index(value = ["categoryName", "isDirectory", "modifiedTime"]),
        Index(value = ["parentDirectory", "isDirectory", "name"]),
        Index(value = ["isDirectory", "isHidden"])
    ]
)
data class IndexedFileEntity(
    @PrimaryKey
    val path: String,
    val name: String,
    val parentDirectory: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val modifiedTime: Long,
    val isDirectory: Boolean,
    val isHidden: Boolean,
    val categoryName: String,
    val sourceName: String,
    val contentUriString: String?
) {
    fun toFileItem(isFavorite: Boolean = false): FileItem {
        val parsedCategory = try {
            FileCategory.valueOf(categoryName)
        } catch (_: Exception) {
            FileCategory.OTHER
        }
        val parsedSource = try {
            StorageSource.valueOf(sourceName)
        } catch (_: Exception) {
            StorageSource.LOCAL
        }
        return FileItem(
            id = path,
            name = name,
            path = path,
            sizeBytes = sizeBytes,
            modifiedTime = modifiedTime,
            isDirectory = isDirectory,
            extension = extension,
            category = parsedCategory,
            source = parsedSource,
            isFavorite = isFavorite,
            mimeType = mimeType,
            contentUriString = contentUriString,
            parentDirectory = parentDirectory,
            isHidden = isHidden
        )
    }

    companion object {
        fun fromFileItem(item: FileItem): IndexedFileEntity {
            return IndexedFileEntity(
                path = item.path,
                name = item.name,
                parentDirectory = item.parentDirectory,
                extension = item.extension,
                mimeType = item.mimeType,
                sizeBytes = item.sizeBytes,
                modifiedTime = item.modifiedTime,
                isDirectory = item.isDirectory,
                isHidden = item.isHidden,
                categoryName = item.category.name,
                sourceName = item.source.name,
                contentUriString = item.contentUriString
            )
        }
    }
}
