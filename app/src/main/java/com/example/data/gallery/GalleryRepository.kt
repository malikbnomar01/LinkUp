package com.example.data.gallery

import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.exifinterface.media.ExifInterface
import com.example.data.local.FileManagerRepository
import com.example.data.local.StorageScannerEngine
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

sealed class GalleryDeleteOutcome {
    data class Completed(val deletedCount: Int, val failedCount: Int) : GalleryDeleteOutcome()
    data class RequiresConfirmation(
        val pendingIntent: PendingIntent,
        val pendingItems: List<GalleryItem>,
        val alreadyDeletedCount: Int
    ) : GalleryDeleteOutcome()
}

class GalleryRepository(
    private val context: Context,
    private val fileRepository: FileManagerRepository
) {
    private val thumbnailCache = object : LruCache<String, Bitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    suspend fun loadGalleryMedia(
        indexedFiles: List<FileItem>,
        includeHidden: Boolean = false
    ): List<GalleryItem> = withContext(Dispatchers.IO) {
        val mergedByKey = LinkedHashMap<String, GalleryItem>()
        val rootPath = fileRepository.getRootPath().trimEnd('/')

        // 1. Query MediaStore Images and Videos directly for full media metadata
        val mediaStoreItems = queryMediaStoreImages(rootPath, includeHidden) +
            queryMediaStoreVideos(rootPath, includeHidden)

        for (item in mediaStoreItems) {
            if (!isAccessibleMediaStillPresent(item)) continue
            val key = normalizeMediaKey(item.path, item.contentUriString)
            mergedByKey[key] = item
        }

        // 2. Reconcile with FileManagerRepository's Room-indexed files (e.g., files created/moved inside LinkUp)
        for (fileItem in indexedFiles) {
            if (fileItem.isDirectory) continue
            if (!includeHidden && fileItem.isHidden) continue
            val isImage = fileItem.category == FileCategory.IMAGES ||
                fileItem.extension.lowercase(Locale.ROOT) in IMAGE_EXTENSIONS
            val isVideo = fileItem.category == FileCategory.VIDEOS ||
                fileItem.extension.lowercase(Locale.ROOT) in VIDEO_EXTENSIONS
            if (!isImage && !isVideo) continue

            val f = File(fileItem.path)
            if (fileItem.path.startsWith("/") && !f.exists() && fileItem.contentUriString.isNullOrBlank()) {
                continue
            }

            val key = normalizeMediaKey(fileItem.path, fileItem.contentUriString)
            val existing = mergedByKey[key]
            val fav = fileRepository.isFavorite(fileItem.path)
            if (existing != null) {
                if (existing.isFavorite != fav || (existing.contentUriString == null && fileItem.contentUriString != null)) {
                    mergedByKey[key] = existing.copy(
                        isFavorite = fav,
                        contentUriString = existing.contentUriString ?: fileItem.contentUriString
                    )
                }
            } else {
                val parent = fileItem.parentDirectory.ifBlank { f.parent ?: "" }
                val folderName = parent.trimEnd('/').substringAfterLast('/').ifBlank { "Storage" }
                mergedByKey[key] = GalleryItem(
                    id = key,
                    name = fileItem.name,
                    path = fileItem.path,
                    contentUriString = fileItem.contentUriString,
                    mimeType = fileItem.mimeType,
                    sizeBytes = fileItem.sizeBytes,
                    dateModifiedMs = fileItem.modifiedTime,
                    dateTakenMs = fileItem.modifiedTime,
                    width = 0,
                    height = 0,
                    durationMs = 0L,
                    bucketId = parent,
                    bucketName = folderName,
                    parentDirectory = parent,
                    mediaType = if (isVideo) GalleryMediaType.VIDEO else GalleryMediaType.IMAGE,
                    isFavorite = fav
                )
            }
        }

        mergedByKey.values
            .sortedByDescending { it.effectiveTimestampMs }
    }

    private fun queryMediaStoreImages(rootPath: String, includeHidden: Boolean): List<GalleryItem> {
        val result = ArrayList<GalleryItem>()
        val hasQ = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val projection = buildList {
            add(MediaStore.Images.Media._ID)
            add(MediaStore.Images.Media.DISPLAY_NAME)
            @Suppress("DEPRECATION")
            add(MediaStore.Images.Media.DATA)
            add(MediaStore.Images.Media.SIZE)
            add(MediaStore.Images.Media.DATE_MODIFIED)
            add(MediaStore.Images.Media.DATE_TAKEN)
            add(MediaStore.Images.Media.MIME_TYPE)
            add(MediaStore.Images.Media.WIDTH)
            add(MediaStore.Images.Media.HEIGHT)
            add(MediaStore.Images.Media.BUCKET_ID)
            add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            if (hasQ) add(MediaStore.Images.Media.RELATIVE_PATH)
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
                val modCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
                val takenCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                val mimeCol = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
                val widthCol = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)
                val bucketIdCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val relCol = if (hasQ) cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH) else -1

                while (cursor.moveToNext()) {
                    val id = if (idCol >= 0) cursor.getLong(idCol) else continue
                    val data = if (dataCol >= 0) cursor.getString(dataCol) ?: "" else ""
                    val rel = if (relCol >= 0) cursor.getString(relCol) ?: "" else ""
                    val rawName = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val name = rawName?.takeIf { it.isNotBlank() }
                        ?: data.substringAfterLast('/', "").ifBlank { "IMG_$id.jpg" }
                    if (!includeHidden && name.startsWith(".")) continue

                    val reconstructedPath = when {
                        data.isNotBlank() -> data
                        rel.isNotBlank() -> "$rootPath/${rel.trim('/')}/$name".replace("//", "/")
                        else -> "$rootPath/$name"
                    }
                    val parentDir = File(reconstructedPath).parent
                        ?: reconstructedPath.substringBeforeLast('/', rootPath)
                    val bucketName = if (bucketNameCol >= 0) {
                        cursor.getString(bucketNameCol)?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    } ?: parentDir.trimEnd('/').substringAfterLast('/').ifBlank { "Photos" }
                    val bucketId = if (bucketIdCol >= 0) {
                        cursor.getString(bucketIdCol)?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    } ?: parentDir

                    val modSec = if (modCol >= 0) cursor.getLong(modCol) else 0L
                    val modMs = if (modSec > 0L) modSec * 1000L else System.currentTimeMillis()
                    val takenMs = if (takenCol >= 0) cursor.getLong(takenCol).coerceAtLeast(0L) else 0L
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val width = if (widthCol >= 0) cursor.getInt(widthCol).coerceAtLeast(0) else 0
                    val height = if (heightCol >= 0) cursor.getInt(heightCol).coerceAtLeast(0) else 0
                    val mime = if (mimeCol >= 0) {
                        cursor.getString(mimeCol)?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    } ?: StorageScannerEngine.detectMimeType(name, StorageScannerEngine.extractExtension(name), null)

                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        id
                    ).toString()

                    result.add(
                        GalleryItem(
                            id = normalizeMediaKey(reconstructedPath, contentUri),
                            name = name,
                            path = reconstructedPath,
                            contentUriString = contentUri,
                            mimeType = mime,
                            sizeBytes = size,
                            dateModifiedMs = modMs,
                            dateTakenMs = takenMs,
                            width = width,
                            height = height,
                            durationMs = 0L,
                            bucketId = bucketId,
                            bucketName = bucketName,
                            parentDirectory = parentDir,
                            mediaType = GalleryMediaType.IMAGE,
                            isFavorite = fileRepository.isFavorite(reconstructedPath)
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
        return result
    }

    private fun queryMediaStoreVideos(rootPath: String, includeHidden: Boolean): List<GalleryItem> {
        val result = ArrayList<GalleryItem>()
        val hasQ = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val projection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            @Suppress("DEPRECATION")
            add(MediaStore.Video.Media.DATA)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.DATE_MODIFIED)
            add(MediaStore.Video.Media.DATE_TAKEN)
            add(MediaStore.Video.Media.MIME_TYPE)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            add(MediaStore.Video.Media.DURATION)
            add(MediaStore.Video.Media.BUCKET_ID)
            add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            if (hasQ) add(MediaStore.Video.Media.RELATIVE_PATH)
        }.toTypedArray()

        try {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                @Suppress("DEPRECATION")
                val dataCol = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val modCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
                val takenCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_TAKEN)
                val mimeCol = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val durationCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val bucketIdCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val relCol = if (hasQ) cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH) else -1

                while (cursor.moveToNext()) {
                    val id = if (idCol >= 0) cursor.getLong(idCol) else continue
                    val data = if (dataCol >= 0) cursor.getString(dataCol) ?: "" else ""
                    val rel = if (relCol >= 0) cursor.getString(relCol) ?: "" else ""
                    val rawName = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val name = rawName?.takeIf { it.isNotBlank() }
                        ?: data.substringAfterLast('/', "").ifBlank { "VID_$id.mp4" }
                    if (!includeHidden && name.startsWith(".")) continue

                    val reconstructedPath = when {
                        data.isNotBlank() -> data
                        rel.isNotBlank() -> "$rootPath/${rel.trim('/')}/$name".replace("//", "/")
                        else -> "$rootPath/$name"
                    }
                    val parentDir = File(reconstructedPath).parent
                        ?: reconstructedPath.substringBeforeLast('/', rootPath)
                    val bucketName = if (bucketNameCol >= 0) {
                        cursor.getString(bucketNameCol)?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    } ?: parentDir.trimEnd('/').substringAfterLast('/').ifBlank { "Videos" }
                    val bucketId = if (bucketIdCol >= 0) {
                        cursor.getString(bucketIdCol)?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    } ?: parentDir

                    val modSec = if (modCol >= 0) cursor.getLong(modCol) else 0L
                    val modMs = if (modSec > 0L) modSec * 1000L else System.currentTimeMillis()
                    val takenMs = if (takenCol >= 0) cursor.getLong(takenCol).coerceAtLeast(0L) else 0L
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val width = if (widthCol >= 0) cursor.getInt(widthCol).coerceAtLeast(0) else 0
                    val height = if (heightCol >= 0) cursor.getInt(heightCol).coerceAtLeast(0) else 0
                    val durationMs = if (durationCol >= 0) cursor.getLong(durationCol).coerceAtLeast(0L) else 0L
                    val mime = if (mimeCol >= 0) {
                        cursor.getString(mimeCol)?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    } ?: StorageScannerEngine.detectMimeType(name, StorageScannerEngine.extractExtension(name), null)

                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        id
                    ).toString()

                    result.add(
                        GalleryItem(
                            id = normalizeMediaKey(reconstructedPath, contentUri),
                            name = name,
                            path = reconstructedPath,
                            contentUriString = contentUri,
                            mimeType = mime,
                            sizeBytes = size,
                            dateModifiedMs = modMs,
                            dateTakenMs = takenMs,
                            width = width,
                            height = height,
                            durationMs = durationMs,
                            bucketId = bucketId,
                            bucketName = bucketName,
                            parentDirectory = parentDir,
                            mediaType = GalleryMediaType.VIDEO,
                            isFavorite = fileRepository.isFavorite(reconstructedPath)
                        )
                    )
                }
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
        return result
    }

    private fun isAccessibleMediaStillPresent(item: GalleryItem): Boolean {
        val file = File(item.path)
        val parent = file.parentFile
        // If parent directory is directly readable by our process, verify the file was not removed externally
        return if (parent != null && parent.exists() && parent.canRead()) {
            file.exists() && file.isFile
        } else {
            // Under Scoped Storage without direct filesystem listing, rely on valid MediaStore row
            !item.contentUriString.isNullOrBlank() || file.exists()
        }
    }

    fun buildDateGroups(photos: List<GalleryItem>, nowMs: Long = System.currentTimeMillis()): List<GalleryDateGroup> {
        if (photos.isEmpty()) return emptyList()

        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMs
        resetToMidnight(cal)
        val todayStart = cal.timeInMillis
        val yesterdayStart = todayStart - ONE_DAY_MS
        val currentYear = cal.get(Calendar.YEAR)

        val dateFormatSameYear = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
        val dateFormatOtherYear = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())

        data class DayBucket(
            val label: String,
            val dayStartMs: Long,
            val items: MutableList<GalleryItem>
        )

        val buckets = LinkedHashMap<Long, DayBucket>()
        val dayCal = Calendar.getInstance()

        for (photo in photos.sortedByDescending { it.effectiveTimestampMs }) {
            val ts = photo.effectiveTimestampMs
            dayCal.timeInMillis = if (ts > 0L) ts else nowMs
            resetToMidnight(dayCal)
            val dayStart = dayCal.timeInMillis

            val existing = buckets[dayStart]
            if (existing != null) {
                existing.items.add(photo)
            } else {
                val label = when {
                    dayStart >= todayStart -> "Today"
                    dayStart >= yesterdayStart -> "Yesterday"
                    dayCal.get(Calendar.YEAR) == currentYear -> dateFormatSameYear.format(Date(dayStart))
                    else -> dateFormatOtherYear.format(Date(dayStart))
                }
                buckets[dayStart] = DayBucket(label, dayStart, mutableListOf(photo))
            }
        }

        return buckets.values
            .sortedByDescending { it.dayStartMs }
            .map { GalleryDateGroup(label = it.label, sortOrderKey = it.dayStartMs, items = it.items) }
    }

    fun buildPhotoAlbums(photos: List<GalleryItem>): List<GalleryAlbum> {
        if (photos.isEmpty()) return emptyList()
        return photos
            .groupBy { it.albumKey }
            .entries
            .mapNotNull { (key, list) ->
                val sorted = list.sortedByDescending { it.effectiveTimestampMs }
                val cover = sorted.firstOrNull() ?: return@mapNotNull null
                GalleryAlbum(
                    key = key,
                    name = cover.folderDisplayName,
                    folderPath = cover.parentDirectory,
                    coverItem = cover,
                    items = sorted
                )
            }
            .sortedWith(
                compareByDescending<GalleryAlbum> {
                    it.name.equals("Camera", ignoreCase = true)
                }.thenByDescending { it.coverItem.effectiveTimestampMs }
            )
    }

    fun toggleFavorite(item: GalleryItem): Boolean {
        return fileRepository.toggleFavorite(item.toFileItem())
    }

    suspend fun inspectItemDetails(item: GalleryItem): GalleryItemDetails = withContext(Dispatchers.IO) {
        var width = item.width
        var height = item.height
        var durationMs = item.durationMs
        var cameraModel: String? = null
        var mimeType = item.mimeType

        val file = File(item.path)
        if (item.mediaType == GalleryMediaType.IMAGE) {
            if (width <= 0 || height <= 0) {
                try {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    if (file.exists() && file.canRead()) {
                        BitmapFactory.decodeFile(file.absolutePath, opts)
                    } else if (!item.contentUriString.isNullOrBlank()) {
                        context.contentResolver.openInputStream(Uri.parse(item.contentUriString))?.use { stream ->
                            BitmapFactory.decodeStream(stream, null, opts)
                        }
                    }
                    if (opts.outWidth > 0 && opts.outHeight > 0) {
                        width = opts.outWidth
                        height = opts.outHeight
                    }
                    if (!opts.outMimeType.isNullOrBlank()) mimeType = opts.outMimeType
                } catch (_: Exception) {
                }
            }
            try {
                val exif = when {
                    file.exists() && file.canRead() -> ExifInterface(file.absolutePath)
                    !item.contentUriString.isNullOrBlank() ->
                        context.contentResolver.openInputStream(Uri.parse(item.contentUriString))?.use {
                            ExifInterface(it)
                        }
                    else -> null
                }
                if (exif != null) {
                    val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
                    val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
                    cameraModel = listOf(make, model)
                        .filter { it.isNotBlank() }
                        .distinct()
                        .joinToString(" ")
                        .takeIf { it.isNotBlank() }
                }
            } catch (_: Exception) {
            }
        } else {
            if (width <= 0 || height <= 0 || durationMs <= 0L) {
                val retriever = MediaMetadataRetriever()
                try {
                    if (file.exists() && file.canRead()) {
                        retriever.setDataSource(file.absolutePath)
                    } else if (!item.contentUriString.isNullOrBlank()) {
                        retriever.setDataSource(context, Uri.parse(item.contentUriString))
                    }
                    if (durationMs <= 0L) {
                        durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull() ?: 0L
                    }
                    if (width <= 0) {
                        width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                            ?.toIntOrNull() ?: 0
                    }
                    if (height <= 0) {
                        height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                            ?.toIntOrNull() ?: 0
                    }
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                        ?.takeIf { it.isNotBlank() }?.let { mimeType = it }
                } catch (_: Exception) {
                } finally {
                    try {
                        retriever.release()
                    } catch (_: Exception) {
                    }
                }
            }
        }

        GalleryItemDetails(
            item = item,
            width = width,
            height = height,
            durationMs = durationMs,
            cameraModel = cameraModel,
            mimeType = mimeType
        )
    }

    suspend fun loadVideoThumbnail(item: GalleryItem): Bitmap? = withContext(Dispatchers.IO) {
        val cacheKey = "${item.id}_${item.dateModifiedMs}"
        thumbnailCache.get(cacheKey)?.let { return@withContext it }

        var bmp: Bitmap? = null
        val contentUri = item.contentUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && contentUri != null) {
            bmp = try {
                context.contentResolver.loadThumbnail(contentUri, Size(360, 360), null)
            } catch (_: Throwable) {
                null
            }
        }
        if (bmp == null) {
            val retriever = MediaMetadataRetriever()
            try {
                val file = File(item.path)
                if (file.exists() && file.canRead()) {
                    retriever.setDataSource(file.absolutePath)
                } else if (contentUri != null) {
                    retriever.setDataSource(context, contentUri)
                }
                bmp = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } catch (_: Throwable) {
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        }

        if (bmp != null) {
            thumbnailCache.put(cacheKey, bmp)
        }
        bmp
    }

    suspend fun deleteItems(items: List<GalleryItem>): GalleryDeleteOutcome = withContext(Dispatchers.IO) {
        var deletedCount = 0
        var failedCount = 0
        val needsUserConsent = mutableListOf<GalleryItem>()

        for (item in items) {
            var directOk = fileRepository.deleteFile(item.path, item.contentUriString)
            if (!directOk && !item.contentUriString.isNullOrBlank()) {
                try {
                    val uri = Uri.parse(item.contentUriString)
                    directOk = context.contentResolver.delete(uri, null, null) > 0
                } catch (_: RecoverableSecurityException) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        needsUserConsent.add(item)
                        continue
                    }
                } catch (_: SecurityException) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        needsUserConsent.add(item)
                        continue
                    }
                } catch (_: Exception) {
                }
            } else if (directOk) {
                thumbnailCache.remove("${item.id}_${item.dateModifiedMs}")
                if (item.path.isNotBlank()) {
                    try {
                        MediaScannerConnection.scanFile(context, arrayOf(item.path), null, null)
                    } catch (_: Exception) {
                    }
                }
            }

            if (directOk) {
                deletedCount++
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !item.contentUriString.isNullOrBlank()) {
                needsUserConsent.add(item)
            } else {
                failedCount++
            }
        }

        if (needsUserConsent.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val uris = needsUserConsent.mapNotNull { runCatching { Uri.parse(it.contentUriString) }.getOrNull() }
            if (uris.isNotEmpty()) {
                try {
                    val pi = MediaStore.createDeleteRequest(context.contentResolver, uris)
                    return@withContext GalleryDeleteOutcome.RequiresConfirmation(
                        pendingIntent = pi,
                        pendingItems = needsUserConsent,
                        alreadyDeletedCount = deletedCount
                    )
                } catch (_: Exception) {
                    failedCount += needsUserConsent.size
                }
            } else {
                failedCount += needsUserConsent.size
            }
        }

        GalleryDeleteOutcome.Completed(deletedCount = deletedCount, failedCount = failedCount)
    }

    suspend fun finalizePendingDeletedItems(items: List<GalleryItem>) = withContext(Dispatchers.IO) {
        for (item in items) {
            fileRepository.deleteFile(item.path, null)
            thumbnailCache.remove("${item.id}_${item.dateModifiedMs}")
        }
    }

    companion object {
        private const val ONE_DAY_MS = 24L * 60L * 60L * 1000L

        private val IMAGE_EXTENSIONS = setOf(
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic", "heif", "raw", "dng", "tiff", "tif", "avif"
        )
        private val VIDEO_EXTENSIONS = setOf(
            "mp4", "mkv", "mov", "avi", "webm", "3gp", "flv", "wmv", "m4v", "ts", "mpg", "mpeg"
        )

        private fun resetToMidnight(cal: Calendar) {
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
        }

        fun normalizeMediaKey(path: String, contentUri: String?): String {
            return if (path.isNotBlank()) {
                StorageScannerEngine.normalizePathKey(path)
            } else {
                contentUri.orEmpty()
            }
        }
    }
}
