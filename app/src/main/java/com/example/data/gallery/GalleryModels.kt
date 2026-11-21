package com.example.data.gallery

import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.model.StorageSource

enum class GalleryMediaType {
    IMAGE,
    VIDEO
}

enum class GallerySection(val label: String) {
    PHOTOS("All Photos"),
    ALBUMS("Albums"),
    VIDEOS("Videos"),
    FAVORITES("Favorites")
}

data class GalleryItem(
    val id: String,
    val name: String,
    val path: String,
    val contentUriString: String? = null,
    val mimeType: String = "image/jpeg",
    val sizeBytes: Long = 0L,
    val dateModifiedMs: Long = 0L,
    val dateTakenMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val bucketId: String = "",
    val bucketName: String = "",
    val parentDirectory: String = "",
    val mediaType: GalleryMediaType = GalleryMediaType.IMAGE,
    val isFavorite: Boolean = false
) {
    val effectiveTimestampMs: Long
        get() = when {
            dateTakenMs > 0L -> dateTakenMs
            dateModifiedMs > 0L -> dateModifiedMs
            else -> 0L
        }

    val formattedSize: String
        get() = StorageDevice.formatBytes(sizeBytes)

    val folderDisplayName: String
        get() = bucketName.takeIf { it.isNotBlank() }
            ?: parentDirectory.trimEnd('/').substringAfterLast('/').ifBlank { "Storage" }

    val albumKey: String
        get() = parentDirectory.trimEnd('/').ifBlank { bucketId.ifBlank { folderDisplayName } }

    fun toFileItem(): FileItem = FileItem(
        id = path,
        name = name,
        path = path,
        sizeBytes = sizeBytes,
        modifiedTime = effectiveTimestampMs.takeIf { it > 0L } ?: dateModifiedMs,
        isDirectory = false,
        extension = name.substringAfterLast('.', ""),
        category = if (mediaType == GalleryMediaType.VIDEO) FileCategory.VIDEOS else FileCategory.IMAGES,
        source = StorageSource.LOCAL,
        isFavorite = isFavorite,
        mimeType = mimeType,
        contentUriString = contentUriString,
        parentDirectory = parentDirectory,
        isHidden = name.startsWith(".")
    )
}

data class GalleryAlbum(
    val key: String,
    val name: String,
    val folderPath: String,
    val coverItem: GalleryItem,
    val items: List<GalleryItem>
) {
    val itemCount: Int get() = items.size
}

data class GalleryDateGroup(
    val label: String,
    val sortOrderKey: Long,
    val items: List<GalleryItem>
)

data class GalleryItemDetails(
    val item: GalleryItem,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val cameraModel: String? = null,
    val mimeType: String = item.mimeType
) {
    val resolutionText: String
        get() = if (width > 0 && height > 0) "$width × $height px" else "Unknown"
}
