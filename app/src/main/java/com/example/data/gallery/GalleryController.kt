package com.example.data.gallery

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.example.data.local.FavoriteRepository
import com.example.data.local.IndexedFileDao
import com.example.data.model.FileItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Coordinates image scanning, MediaStore ContentObserver live updates,
 * LinkUp File Manager index synchronization, favorites, and deletion flows.
 */
class GalleryController(
    private val context: Context,
    private val scope: CoroutineScope,
    indexedFileDao: IndexedFileDao? = null,
    private val favoriteRepository: FavoriteRepository? = null
) {

    val libraryStore = GalleryLibraryStore(context)
    val repository = GalleryRepository(context, libraryStore, indexedFileDao)

    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    private val _pendingDeleteRequest = MutableStateFlow<GalleryDeletePromptRequest?>(null)
    val pendingDeleteRequest: StateFlow<GalleryDeletePromptRequest?> = _pendingDeleteRequest.asStateFlow()

    @Volatile
    private var latestIndexedFiles: List<FileItem> = emptyList()

    private var refreshJob: Job? = null
    private var observerRegistered = false

    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scheduleDebouncedRefresh()
        }
    }

    init {
        registerMediaStoreObserver()
    }

    private fun registerMediaStoreObserver() {
        if (observerRegistered) return
        try {
            context.contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaObserver
            )
            observerRegistered = true
        } catch (_: Exception) {
        }
    }

    fun release() {
        if (observerRegistered) {
            try {
                context.contentResolver.unregisterContentObserver(mediaObserver)
            } catch (_: Exception) {
            }
            observerRegistered = false
        }
    }

    fun syncIndexedFiles(files: List<FileItem>) {
        latestIndexedFiles = files
        refresh(showIndicator = false)
    }

    fun notifyFileMovedOrRenamed(oldPath: String, newPath: String) {
        libraryStore.updateFavoriteKeyOnMoveOrRename(oldPath, newPath)
        refresh(showIndicator = false)
    }

    fun refresh(showIndicator: Boolean = true) {
        refreshJob?.cancel()
        refreshJob = scope.launch(Dispatchers.IO) {
            val current = _uiState.value
            if (showIndicator) {
                _uiState.value = current.copy(
                    isRefreshing = true,
                    isLoading = current.allImages.isEmpty()
                )
            }

            val (permState, images) = repository.loadAllImages(latestIndexedFiles)
            val updatedState = buildUiState(
                images = images,
                permissionState = permState,
                existingMessage = _uiState.value.statusMessage
            )
            _uiState.value = updatedState
        }
    }

    private fun scheduleDebouncedRefresh() {
        refreshJob?.cancel()
        refreshJob = scope.launch(Dispatchers.IO) {
            delay(220L)
            val (permState, images) = repository.loadAllImages(latestIndexedFiles)
            _uiState.value = buildUiState(
                images = images,
                permissionState = permState,
                existingMessage = _uiState.value.statusMessage
            )
        }
    }

    fun syncFavoriteFlagsFromStore() {
        val current = _uiState.value
        if (current.allImages.isEmpty()) return
        val updatedImages = current.allImages.map { img ->
            val fav = libraryStore.isFavorite(img)
            if (img.isFavorite != fav) img.copy(isFavorite = fav) else img
        }
        _uiState.value = buildUiState(
            images = updatedImages,
            permissionState = current.permissionState,
            existingMessage = current.statusMessage
        )
    }

    fun toggleFavorite(image: GalleryImage): Boolean {
        val nowFavorite = libraryStore.toggleFavorite(image)
        favoriteRepository?.let { repo ->
            scope.launch(Dispatchers.IO) {
                repo.setFavorite(image.toFileItem(), nowFavorite)
            }
        }
        val targetKey = image.selectionKey
        val current = _uiState.value
        val updatedImages = current.allImages.map { item ->
            if (item.selectionKey == targetKey || (image.path.isNotBlank() && item.path == image.path)) {
                item.copy(isFavorite = nowFavorite)
            } else {
                item
            }
        }
        _uiState.value = buildUiState(
            images = updatedImages,
            permissionState = current.permissionState,
            existingMessage = if (nowFavorite) "Added to Favorites" else "Removed from Favorites"
        )
        return nowFavorite
    }

    fun resolveImageInfo(image: GalleryImage): GalleryImageInfo {
        return libraryStore.resolveImageInfo(image)
    }

    fun deleteImages(
        images: List<GalleryImage>,
        onCompleted: (deleted: List<GalleryImage>, message: String) -> Unit = { _, _ -> }
    ) {
        if (images.isEmpty()) return
        scope.launch {
            when (val outcome = repository.deleteImages(images)) {
                is GalleryDeleteOutcome.Completed -> {
                    val deletedKeys = outcome.deleted.map { it.selectionKey }.toSet()
                    if (deletedKeys.isNotEmpty()) {
                        val remaining = _uiState.value.allImages.filterNot { it.selectionKey in deletedKeys }
                        _uiState.value = buildUiState(
                            images = remaining,
                            permissionState = _uiState.value.permissionState,
                            existingMessage = null
                        )
                    }
                    val msg = when {
                        outcome.deleted.isNotEmpty() && outcome.failedCount == 0 ->
                            if (outcome.deleted.size == 1) "Deleted ${outcome.deleted.first().name}"
                            else "Deleted ${outcome.deleted.size} photos"
                        outcome.deleted.isNotEmpty() ->
                            "Deleted ${outcome.deleted.size} photo(s); ${outcome.failedCount} could not be deleted"
                        else -> "Unable to delete selected photo(s)"
                    }
                    _uiState.value = _uiState.value.copy(statusMessage = msg)
                    onCompleted(outcome.deleted, msg)
                    refresh(showIndicator = false)
                }

                is GalleryDeleteOutcome.NeedsSystemConsent -> {
                    if (outcome.alreadyDeleted.isNotEmpty()) {
                        val deletedKeys = outcome.alreadyDeleted.map { it.selectionKey }.toSet()
                        val remaining = _uiState.value.allImages.filterNot { it.selectionKey in deletedKeys }
                        _uiState.value = buildUiState(
                            images = remaining,
                            permissionState = _uiState.value.permissionState,
                            existingMessage = null
                        )
                    }
                    _pendingDeleteRequest.value = GalleryDeletePromptRequest(
                        images = outcome.pendingApproval,
                        intentSender = outcome.intentSender
                    )
                }
            }
        }
    }

    fun onSystemDeleteConsentResult(
        approved: Boolean,
        onCompleted: (deleted: List<GalleryImage>, message: String) -> Unit = { _, _ -> }
    ) {
        val pending = _pendingDeleteRequest.value ?: return
        _pendingDeleteRequest.value = null
        scope.launch {
            if (approved) {
                repository.completeAfterSystemDeleteConsent(pending.images)
                val deletedKeys = pending.images.map { it.selectionKey }.toSet()
                val remaining = _uiState.value.allImages.filterNot { it.selectionKey in deletedKeys }
                val msg = if (pending.images.size == 1) {
                    "Deleted ${pending.images.first().name}"
                } else {
                    "Deleted ${pending.images.size} photos"
                }
                _uiState.value = buildUiState(
                    images = remaining,
                    permissionState = _uiState.value.permissionState,
                    existingMessage = msg
                )
                onCompleted(pending.images, msg)
                refresh(showIndicator = false)
            } else {
                val msg = "Deletion cancelled"
                _uiState.value = _uiState.value.copy(statusMessage = msg)
                onCompleted(emptyList(), msg)
            }
        }
    }

    fun getRequiredPermissions(): Array<String> = repository.getImageRuntimePermissions()

    fun clearStatusMessage() {
        if (_uiState.value.statusMessage != null) {
            _uiState.value = _uiState.value.copy(statusMessage = null)
        }
    }

    private fun buildUiState(
        images: List<GalleryImage>,
        permissionState: GalleryPermissionState,
        existingMessage: String?
    ): GalleryUiState {
        val dateGroups = GalleryLibraryStore.groupImagesByDate(images)
        val albums = GalleryLibraryStore.groupImagesIntoAlbums(images)
        val favorites = images.filter { it.isFavorite }
        return GalleryUiState(
            allImages = images,
            dateGroups = dateGroups,
            albums = albums,
            favoriteImages = favorites,
            permissionState = permissionState,
            isLoading = false,
            isRefreshing = false,
            lastSyncedAtMs = System.currentTimeMillis(),
            statusMessage = existingMessage
        )
    }
}
