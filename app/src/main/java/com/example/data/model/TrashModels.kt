package com.example.data.model

import android.content.IntentSender

enum class TrashFilter(val label: String) {
    ALL("All"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Documents"),
    OTHER("Other files")
}

enum class TrashSortBy(val label: String) {
    NAME("Name"),
    DATE_DELETED("Date deleted"),
    FILE_SIZE("File size"),
    FILE_TYPE("File type")
}

data class TrashItem(
    val id: String,
    val name: String,
    val originalPath: String,
    val originalParentPath: String,
    val trashedPath: String,
    val contentUriString: String? = null,
    val isDirectory: Boolean = false,
    val sizeBytes: Long = 0L,
    val itemCount: Int = 1,
    val fileTypeLabel: String = "File",
    val extension: String = "",
    val mimeType: String = "application/octet-stream",
    val category: FileCategory = FileCategory.OTHER,
    val deletedAt: Long = System.currentTimeMillis(),
    val originalModifiedTime: Long = deletedAt,
    val isHidden: Boolean = false
) {
    val formattedSize: String
        get() = StorageDevice.formatBytes(sizeBytes)

    fun matchesFilter(filter: TrashFilter): Boolean {
        return when (filter) {
            TrashFilter.ALL -> true
            TrashFilter.IMAGES -> !isDirectory && category == FileCategory.IMAGES
            TrashFilter.VIDEOS -> !isDirectory && category == FileCategory.VIDEOS
            TrashFilter.AUDIO -> !isDirectory && category == FileCategory.AUDIO
            TrashFilter.DOCUMENTS -> !isDirectory && (
                category == FileCategory.DOCUMENTS || category == FileCategory.PDF
                )
            TrashFilter.OTHER -> isDirectory || (
                category != FileCategory.IMAGES &&
                    category != FileCategory.VIDEOS &&
                    category != FileCategory.AUDIO &&
                    category != FileCategory.DOCUMENTS &&
                    category != FileCategory.PDF
                )
        }
    }

    fun toFileItem(): FileItem {
        return FileItem(
            id = trashedPath,
            name = name,
            path = trashedPath,
            sizeBytes = sizeBytes,
            modifiedTime = deletedAt,
            isDirectory = isDirectory,
            extension = extension,
            category = category,
            source = StorageSource.LOCAL,
            isFavorite = false,
            mimeType = mimeType,
            contentUriString = contentUriString,
            parentDirectory = originalParentPath,
            isHidden = isHidden
        )
    }
}

sealed class TrashMoveResult {
    data class Moved(val item: TrashItem) : TrashMoveResult()
    data class AlreadyInTrash(val existing: TrashItem) : TrashMoveResult()
    data class RequiresUserConfirmation(
        val stagedEntryId: String,
        val itemName: String,
        val intentSender: IntentSender
    ) : TrashMoveResult()
    data class Error(val message: String) : TrashMoveResult()
}

sealed class TrashRestoreResult {
    data class Restored(val item: TrashItem, val restoredPath: String) : TrashRestoreResult()
    data class MissingOriginalLocation(val item: TrashItem, val reason: String) : TrashRestoreResult()
    data class Error(val item: TrashItem, val message: String) : TrashRestoreResult()
}

sealed class TrashOpResult {
    data class Success(val message: String) : TrashOpResult()
    data class Error(val message: String) : TrashOpResult()
}

data class TrashBatchResult(
    val succeededCount: Int,
    val errors: List<String> = emptyList(),
    val missingLocationItems: List<TrashItem> = emptyList(),
    val pendingConfirmations: List<TrashMoveResult.RequiresUserConfirmation> = emptyList()
)

data class TrashPendingConfirmation(
    val stagedEntryId: String,
    val itemName: String,
    val intentSender: IntentSender
)
