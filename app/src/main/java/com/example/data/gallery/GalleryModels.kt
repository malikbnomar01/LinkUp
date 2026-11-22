package com.example.data.gallery

import android.content.IntentSender
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.model.StorageSource

/**
 * Extensible media type marker so future updates can introduce Video support
 * without reworking Gallery's core architecture. Currently IMAGES ONLY.
 */
enum class GalleryMediaType {
    IMAGE
}

enum class GalleryTopTab(val label: String) {
    PHOTOS("Photos"),
    ALBUMS("Albums")
}

enum class GalleryBottomSection(val label: String) {
    PHOTOS("Photos"),
    FAVORITES("Favorites")
}

enum class GalleryPermissionState {
    GRANTED_FULL,
    GRANTED_PARTIAL,
    DENIED
}

data class GalleryImage(
    val id: String,
    val mediaStoreId: Long? = null,
    val name: String,
    val path: String,
    val contentUriString: String? = null,
    val sizeBytes: Long = 0L,
    val dateTakenMs: Long = 0L,
    val dateModifiedMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val mimeType: String = "image/jpeg",
    val bucketId: String = "",
    val bucketName: String = "Pictures",
    val parentPath: String = "",
    val isFavorite: Boolean = false,
    val mediaType: GalleryMediaType = GalleryMediaType.IMAGE
) {
    val displayTimestampMs: Long
        get() = if (dateTakenMs > 0L) dateTakenMs else dateModifiedMs

    val formattedSize: String
        get() = StorageDevice.formatBytes(sizeBytes)

    val selectionKey: String
        get() = normalizeGalleryKey(path.ifBlank { contentUriString ?: id })

    val effectiveModelData: Any
        get() {
            val file = if (path.isNotBlank()) java.io.File(path) else null
            return when {
                file != null && file.exists() -> file
                !contentUriString.isNullOrBlank() -> android.net.Uri.parse(contentUriString)
                else -> path
            }
        }

    fun toFileItem(): FileItem = FileItem(
        id = path.ifBlank { contentUriString ?: id },
        name = name,
        path = path,
        sizeBytes = sizeBytes,
        modifiedTime = displayTimestampMs,
        isDirectory = false,
        extension = name.substringAfterLast('.', "").lowercase(),
        category = FileCategory.IMAGES,
        source = StorageSource.LOCAL,
        isFavorite = isFavorite,
        mimeType = mimeType,
        contentUriString = contentUriString,
        parentDirectory = parentPath,
        isHidden = name.startsWith(".")
    )

    companion object {
        fun normalizeGalleryKey(raw: String): String =
            raw.trim().trimEnd('/').ifEmpty { "/" }
    }
}

data class GalleryDateGroup(
    val key: String,
    val title: String,
    val images: List<GalleryImage>
) {
    val count: Int get() = images.size
}

data class GalleryAlbum(
    val id: String,
    val name: String,
    val folderPath: String,
    val coverImage: GalleryImage,
    val images: List<GalleryImage>
) {
    val count: Int get() = images.size
}

data class GalleryImageInfo(
    val image: GalleryImage,
    val fileName: String,
    val formattedSize: String,
    val sizeBytes: Long,
    val resolutionText: String,
    val dateTimeText: String,
    val storageLocation: String,
    val mimeType: String
)

data class GalleryDeletePromptRequest(
    val images: List<GalleryImage>,
    val intentSender: IntentSender
)

data class GalleryUiState(
    val allImages: List<GalleryImage> = emptyList(),
    val dateGroups: List<GalleryDateGroup> = emptyList(),
    val albums: List<GalleryAlbum> = emptyList(),
    val favoriteImages: List<GalleryImage> = emptyList(),
    val permissionState: GalleryPermissionState = GalleryPermissionState.GRANTED_FULL,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val lastSyncedAtMs: Long = 0L,
    val statusMessage: String? = null
)
