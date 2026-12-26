package com.example.data.gallery

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.example.data.local.IndexedFileDao
import com.example.data.local.StorageScannerEngine
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

sealed class GalleryDeleteOutcome {
    data class Completed(
        val deleted: List<GalleryImage>,
        val failedCount: Int
    ) : GalleryDeleteOutcome()

    data class NeedsSystemConsent(
        val alreadyDeleted: List<GalleryImage>,
        val pendingApproval: List<GalleryImage>,
        val intentSender: IntentSender
    ) : GalleryDeleteOutcome()
}

/**
 * Discovers, deduplicates, inspects, and deletes device images via Android MediaStore
 * and LinkUp's local index while keeping Favorites and File Manager synchronized.
 * Strictly handles IMAGES ONLY.
 */
class GalleryRepository(
    private val context: Context,
    private val libraryStore: GalleryLibraryStore,
    private val indexedFileDao: IndexedFileDao? = null
) {

    fun checkImagePermissionState(): GalleryPermissionState {
        val sdk = Build.VERSION.SDK_INT
        val hasAllFiles = if (sdk >= Build.VERSION_CODES.R) {
            try {
                Environment.isExternalStorageManager()
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
        if (hasAllFiles) return GalleryPermissionState.GRANTED_FULL

        return when {
            sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                val full = isPermissionGranted(Manifest.permission.READ_MEDIA_IMAGES)
                val selectedOnly = isPermissionGranted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                when {
                    full -> GalleryPermissionState.GRANTED_FULL
                    selectedOnly -> GalleryPermissionState.GRANTED_PARTIAL
                    else -> GalleryPermissionState.DENIED
                }
            }
            sdk >= Build.VERSION_CODES.TIRAMISU -> {
                if (isPermissionGranted(Manifest.permission.READ_MEDIA_IMAGES)) {
                    GalleryPermissionState.GRANTED_FULL
                } else {
                    GalleryPermissionState.DENIED
                }
            }
            else -> {
                if (isPermissionGranted(Manifest.permission.READ_EXTERNAL_STORAGE)) {
                    GalleryPermissionState.GRANTED_FULL
                } else {
                    GalleryPermissionState.DENIED
                }
            }
        }
    }

    fun getImageRuntimePermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES
            )
            else -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE
            )
        }
    }

    private fun isPermissionGranted(permission: String): Boolean {
        return try {
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
    }

    suspend fun loadAllImages(
        indexedFileItems: List<FileItem> = emptyList()
    ): Pair<GalleryPermissionState, List<GalleryImage>> = withContext(Dispatchers.IO) {
        val permState = checkImagePermissionState()
        val favoriteKeys = libraryStore.getFavoriteKeys()

        val imagesByKey = LinkedHashMap<String, GalleryImage>(256)
        val seenUris = HashSet<String>(256)
        val rootPath = resolvePrimaryStorageRoot().absolutePath.trimEnd('/')

        // 1. Query real device images directly from MediaStore.Images (IMAGES ONLY)
        if (permState != GalleryPermissionState.DENIED) {
            val mediaStoreImages = queryMediaStoreImages(rootPath, favoriteKeys)
            for (img in mediaStoreImages) {
                val key = dedupKeyForImage(img)
                if (!imagesByKey.containsKey(key) &&
                    (img.contentUriString == null || seenUris.add(img.contentUriString))
                ) {
                    imagesByKey[key] = img
                }
            }
        }

        // 2. Reconcile with LinkUp's shared UnifiedFileEngine snapshot or verified local filesystem index
        val unifiedImages = com.example.data.local.UnifiedFileEngine.getInstance(context).snapshot.value.images
        val effectiveIndexed = indexedFileItems.ifEmpty {
            unifiedImages.ifEmpty {
                runCatching {
                    indexedFileDao?.getByCategory(FileCategory.IMAGES.name)?.map { it.toFileItem() } ?: emptyList()
                }.getOrDefault(emptyList())
            }
        }
        for (fileItem in effectiveIndexed) {
            if (fileItem.isDirectory) continue
            if (!isStrictImageFileItem(fileItem)) continue
            if (isInternalHiddenGalleryExclusion(fileItem.path)) continue

            val fileObj = File(fileItem.path)
            if (fileItem.path.startsWith("/") &&
                fileItem.contentUriString.isNullOrBlank() &&
                (!fileObj.exists() || !fileObj.isFile || fileObj.length() <= 0L)
            ) {
                // Skip deleted, moved, or empty ghost entries
                continue
            }

            val normalizedKey = dedupKeyForPath(fileItem.path)
            val existing = imagesByKey[normalizedKey]
            val isFav = isPathOrUriFavorite(fileItem.path, fileItem.contentUriString, favoriteKeys)

            if (existing != null) {
                if (existing.contentUriString == null && fileItem.contentUriString != null) {
                    imagesByKey[normalizedKey] = existing.copy(
                        contentUriString = fileItem.contentUriString,
                        isFavorite = existing.isFavorite || isFav
                    )
                }
            } else if (permState != GalleryPermissionState.DENIED || isAppPrivateStorage(fileItem.path)) {
                val parentFile = fileObj.parentFile
                val parentPath = parentFile?.absolutePath ?: fileItem.parentDirectory
                val bucketName = parentFile?.name?.ifBlank { "Pictures" } ?: "Pictures"
                val uriStr = fileItem.contentUriString
                if (uriStr == null || seenUris.add(uriStr)) {
                    imagesByKey[normalizedKey] = GalleryImage(
                        id = fileItem.path.ifBlank { fileItem.id },
                        mediaStoreId = null,
                        name = fileItem.name,
                        path = fileItem.path,
                        contentUriString = uriStr,
                        sizeBytes = if (fileObj.exists()) fileObj.length() else fileItem.sizeBytes,
                        dateTakenMs = fileItem.modifiedTime,
                        dateModifiedMs = if (fileObj.exists()) fileObj.lastModified() else fileItem.modifiedTime,
                        mimeType = fileItem.mimeType.takeIf { it.startsWith("image/") } ?: "image/jpeg",
                        bucketId = parentPath,
                        bucketName = bucketName,
                        parentPath = parentPath,
                        isFavorite = isFav
                    )
                }
            }
        }

        val sorted = imagesByKey.values.sortedByDescending { it.displayTimestampMs }
        permState to sorted
    }

    private fun queryMediaStoreImages(
        rootPath: String,
        favoriteKeys: Set<String>
    ): List<GalleryImage> {
        val result = ArrayList<GalleryImage>()
        val hasQ = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

        val projection = buildList {
            add(MediaStore.Images.Media._ID)
            add(MediaStore.Images.Media.DISPLAY_NAME)
            @Suppress("DEPRECATION")
            add(MediaStore.Images.Media.DATA)
            add(MediaStore.Images.Media.SIZE)
            add(MediaStore.Images.Media.DATE_MODIFIED)
            add(MediaStore.Images.Media.DATE_TAKEN)
            add(MediaStore.Images.Media.WIDTH)
            add(MediaStore.Images.Media.HEIGHT)
            add(MediaStore.Images.Media.MIME_TYPE)
            add(MediaStore.Images.Media.BUCKET_ID)
            add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            if (hasQ) {
                add(MediaStore.Images.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        try {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Images.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                @Suppress("DEPRECATION")
                val dataCol = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                val sizeCol = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
                val dateModCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
                val dateTakenCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                val widthCol = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)
                val mimeCol = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
                val bucketIdCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val relPathCol = if (hasQ) cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH) else -1

                while (cursor.moveToNext()) {
                    val id = if (idCol >= 0) cursor.getLong(idCol) else continue
                    val data = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
                    val relPath = if (relPathCol >= 0) cursor.getString(relPathCol).orEmpty() else ""
                    val rawName = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val name = rawName?.takeIf { it.isNotBlank() }
                        ?: data.substringAfterLast('/', "").ifBlank { "image_$id.jpg" }

                    val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                    val ext = StorageScannerEngine.extractExtension(name)
                    if (!isStrictImageExtensionOrMime(ext, rawMime)) continue

                    val reconstructedPath = when {
                        data.isNotBlank() -> data
                        relPath.isNotBlank() -> "$rootPath/${relPath.trim('/')}/$name".replace("//", "/")
                        else -> ""
                    }
                    if (isInternalHiddenGalleryExclusion(reconstructedPath)) continue

                    val cursorSizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    // Skip redundant File.exists()/isDirectory/length syscalls when MediaStore already
                    // provides a valid positive size; only verify on disk when size is missing or 0.
                    val sizeBytes: Long
                    if (cursorSizeBytes > 0L) {
                        sizeBytes = cursorSizeBytes
                    } else {
                        val fileObj = if (reconstructedPath.isNotBlank()) File(reconstructedPath) else null
                        if (fileObj != null && fileObj.exists()) {
                            if (fileObj.isDirectory || fileObj.length() <= 0L) continue
                            sizeBytes = fileObj.length()
                        } else {
                            continue
                        }
                    }
                    val dateModSec = if (dateModCol >= 0) cursor.getLong(dateModCol) else 0L
                    val dateModMs = when {
                        dateModSec > 10_000_000_000L -> dateModSec // already ms in some providers
                        dateModSec > 0L -> dateModSec * 1000L
                        else -> 0L
                    }
                    val dateTakenMs = if (dateTakenCol >= 0) cursor.getLong(dateTakenCol).coerceAtLeast(0L) else 0L
                    val width = if (widthCol >= 0) cursor.getInt(widthCol).coerceAtLeast(0) else 0
                    val height = if (heightCol >= 0) cursor.getInt(heightCol).coerceAtLeast(0) else 0

                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        id
                    ).toString()

                    val parentPath = when {
                        reconstructedPath.contains('/') -> reconstructedPath.substringBeforeLast('/')
                        relPath.isNotBlank() -> "$rootPath/${relPath.trim('/')}".replace("//", "/")
                        else -> ""
                    }
                    val bucketName = (if (bucketNameCol >= 0) cursor.getString(bucketNameCol) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: parentPath.substringAfterLast('/', "").ifBlank { "Pictures" }
                    val bucketId = (if (bucketIdCol >= 0) cursor.getString(bucketIdCol) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: parentPath.ifBlank { bucketName }

                    val mimeType = rawMime?.takeIf { it.startsWith("image/") }
                        ?: StorageScannerEngine.detectMimeType(name, ext, null)

                    result.add(
                        GalleryImage(
                            id = reconstructedPath.ifBlank { contentUri },
                            mediaStoreId = id,
                            name = name,
                            path = reconstructedPath,
                            contentUriString = contentUri,
                            sizeBytes = sizeBytes,
                            dateTakenMs = dateTakenMs,
                            dateModifiedMs = dateModMs,
                            width = width,
                            height = height,
                            mimeType = mimeType,
                            bucketId = bucketId,
                            bucketName = bucketName,
                            parentPath = parentPath,
                            isFavorite = isPathOrUriFavorite(reconstructedPath, contentUri, favoriteKeys)
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
            // Permission denied
        } catch (_: Exception) {
            // MediaStore unavailable
        }
        return result
    }

    suspend fun deleteImages(images: List<GalleryImage>): GalleryDeleteOutcome = withContext(Dispatchers.IO) {
        if (images.isEmpty()) return@withContext GalleryDeleteOutcome.Completed(emptyList(), 0)

        val deleted = mutableListOf<GalleryImage>()
        val needsApproval = mutableListOf<GalleryImage>()
        var failedCount = 0

        for (image in images) {
            var itemDeleted = false

            val file = if (image.path.isNotBlank()) File(image.path) else null
            if (file != null && file.exists()) {
                itemDeleted = try {
                    file.delete()
                } catch (_: SecurityException) {
                    false
                } catch (_: Exception) {
                    false
                }
            }

            if (!image.contentUriString.isNullOrBlank()) {
                val uri = Uri.parse(image.contentUriString)
                try {
                    val rows = context.contentResolver.delete(uri, null, null)
                    if (rows > 0 || (file == null || !file.exists())) {
                        itemDeleted = true
                    }
                } catch (sec: SecurityException) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        needsApproval.add(image)
                        continue
                    } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                        return@withContext GalleryDeleteOutcome.NeedsSystemConsent(
                            alreadyDeleted = deleted,
                            pendingApproval = listOf(image),
                            intentSender = sec.userAction.actionIntent.intentSender
                        )
                    } else if (file == null || !file.exists()) {
                        itemDeleted = true
                    }
                } catch (_: Exception) {
                    if (file == null) itemDeleted = false
                }
            } else if (file != null && !file.exists()) {
                itemDeleted = true
            }

            if (itemDeleted) {
                deleted.add(image)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !image.contentUriString.isNullOrBlank()) {
                needsApproval.add(image)
            } else {
                failedCount++
            }
        }

        if (deleted.isNotEmpty()) {
            cleanupIndexAndFavorites(deleted)
        }

        if (needsApproval.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val uris = needsApproval.mapNotNull { it.contentUriString?.let(Uri::parse) }
            if (uris.isNotEmpty()) {
                try {
                    val pi = MediaStore.createDeleteRequest(context.contentResolver, uris)
                    return@withContext GalleryDeleteOutcome.NeedsSystemConsent(
                        alreadyDeleted = deleted,
                        pendingApproval = needsApproval,
                        intentSender = pi.intentSender
                    )
                } catch (_: Exception) {
                    failedCount += needsApproval.size
                }
            } else {
                failedCount += needsApproval.size
            }
        }

        GalleryDeleteOutcome.Completed(deleted = deleted, failedCount = failedCount)
    }

    suspend fun completeAfterSystemDeleteConsent(images: List<GalleryImage>) = withContext(Dispatchers.IO) {
        cleanupIndexAndFavorites(images)
    }

    private suspend fun cleanupIndexAndFavorites(images: List<GalleryImage>) {
        libraryStore.removeFavoriteKeysForDeleted(images)
        for (img in images) {
            if (img.path.isNotBlank()) {
                try {
                    indexedFileDao?.deleteByPath(img.path)
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun resolvePrimaryStorageRoot(): File {
        val ext = try {
            Environment.getExternalStorageDirectory()
        } catch (_: Exception) {
            null
        }
        return if (ext != null && ext.exists()) ext else File(context.filesDir, "storage_root")
    }

    private fun isAppPrivateStorage(path: String): Boolean {
        if (path.isBlank()) return false
        return path.startsWith(context.filesDir.absolutePath) ||
            (context.getExternalFilesDir(null)?.let { path.startsWith(it.absolutePath) } == true)
    }

    private fun isInternalHiddenGalleryExclusion(path: String): Boolean {
        if (path.isBlank()) return false
        val lower = path.lowercase(Locale.ROOT)
        return lower.contains("/.linkup_trash/") ||
            lower.endsWith("/.linkup_trash") ||
            lower.contains("/.linkup_hidden/") ||
            lower.endsWith("/.linkup_hidden") ||
            lower.contains("/secure_vault/") ||
            lower.contains("/.thumbnails/")
    }

    private fun dedupKeyForImage(image: GalleryImage): String {
        return if (image.path.isNotBlank()) {
            dedupKeyForPath(image.path)
        } else {
            GalleryImage.normalizeGalleryKey(image.contentUriString ?: image.id)
        }
    }

    private fun dedupKeyForPath(path: String): String {
        return StorageScannerEngine.normalizePathKey(path)
    }

    private fun isPathOrUriFavorite(path: String, uri: String?, favoriteKeys: Set<String>): Boolean {
        if (favoriteKeys.isEmpty()) return false
        if (path.isNotBlank() && favoriteKeys.contains(GalleryImage.normalizeGalleryKey(path))) return true
        if (!uri.isNullOrBlank() && favoriteKeys.contains(GalleryImage.normalizeGalleryKey(uri))) return true
        return false
    }

    companion object {
        private val STRICT_IMAGE_EXTENSIONS = setOf(
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "dng", "raw", "tiff", "tif"
        )

        fun isStrictImageExtensionOrMime(extension: String, mimeType: String?): Boolean {
            val ext = extension.lowercase(Locale.ROOT)
            val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
            if (mime.startsWith("video/") || mime.startsWith("audio/")) return false
            return ext in STRICT_IMAGE_EXTENSIONS || mime.startsWith("image/")
        }

        fun isStrictImageFileItem(item: FileItem): Boolean {
            if (item.isDirectory) return false
            if (item.category == FileCategory.VIDEOS || item.category == FileCategory.AUDIO) return false
            return item.category == FileCategory.IMAGES ||
                isStrictImageExtensionOrMime(item.extension, item.mimeType)
        }
    }
}
