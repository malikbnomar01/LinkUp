package com.example.data.gallery

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.example.data.model.StorageDevice
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Persists Gallery favorite selections cleanly across restarts and builds
 * date groups, albums, and detailed image metadata.
 */
class GalleryLibraryStore(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val imageInfoCache = object : android.util.LruCache<String, GalleryImageInfo>(160) {}

    fun getFavoriteKeys(): Set<String> {
        return prefs.getStringSet(KEY_FAVORITE_KEYS, emptySet())
            ?.map { GalleryImage.normalizeGalleryKey(it) }
            ?.toSet()
            ?: emptySet()
    }

    fun isFavorite(image: GalleryImage): Boolean {
        val keys = getFavoriteKeys()
        val pathKey = GalleryImage.normalizeGalleryKey(image.path)
        val uriKey = image.contentUriString?.let { GalleryImage.normalizeGalleryKey(it) }
        return keys.contains(pathKey) || (uriKey != null && keys.contains(uriKey))
    }

    fun toggleFavorite(image: GalleryImage): Boolean {
        val current = getFavoriteKeys().toMutableSet()
        val pathKey = GalleryImage.normalizeGalleryKey(image.path)
        val uriKey = image.contentUriString?.let { GalleryImage.normalizeGalleryKey(it) }

        val currentlyFav = current.contains(pathKey) || (uriKey != null && current.contains(uriKey))
        if (currentlyFav) {
            current.remove(pathKey)
            if (uriKey != null) current.remove(uriKey)
        } else {
            if (pathKey.isNotBlank() && pathKey != "/") {
                current.add(pathKey)
            } else if (uriKey != null) {
                current.add(uriKey)
            }
        }
        prefs.edit().putStringSet(KEY_FAVORITE_KEYS, current).apply()
        return !currentlyFav
    }

    fun setFavorite(image: GalleryImage, favorite: Boolean) {
        val current = getFavoriteKeys().toMutableSet()
        val pathKey = GalleryImage.normalizeGalleryKey(image.path)
        val uriKey = image.contentUriString?.let { GalleryImage.normalizeGalleryKey(it) }
        if (favorite) {
            if (pathKey.isNotBlank() && pathKey != "/") current.add(pathKey)
            else if (uriKey != null) current.add(uriKey)
        } else {
            current.remove(pathKey)
            if (uriKey != null) current.remove(uriKey)
        }
        prefs.edit().putStringSet(KEY_FAVORITE_KEYS, current).apply()
    }

    fun removeFavoriteKeysForDeleted(images: List<GalleryImage>) {
        if (images.isEmpty()) return
        val current = getFavoriteKeys().toMutableSet()
        var changed = false
        for (img in images) {
            if (current.remove(GalleryImage.normalizeGalleryKey(img.path))) changed = true
            img.contentUriString?.let {
                if (current.remove(GalleryImage.normalizeGalleryKey(it))) changed = true
            }
        }
        if (changed) {
            prefs.edit().putStringSet(KEY_FAVORITE_KEYS, current).apply()
        }
    }

    fun updateFavoriteKeyOnMoveOrRename(oldPath: String, newPath: String) {
        val oldKey = GalleryImage.normalizeGalleryKey(oldPath)
        val newKey = GalleryImage.normalizeGalleryKey(newPath)
        val current = getFavoriteKeys().toMutableSet()
        if (current.remove(oldKey)) {
            current.add(newKey)
            prefs.edit().putStringSet(KEY_FAVORITE_KEYS, current).apply()
        }
    }

    fun pruneMissingFavoritePaths(validImages: List<GalleryImage>) {
        if (validImages.isEmpty()) return
        val validKeys = HashSet<String>(validImages.size * 2)
        for (img in validImages) {
            if (img.path.isNotBlank()) validKeys.add(GalleryImage.normalizeGalleryKey(img.path))
            if (!img.contentUriString.isNullOrBlank()) {
                validKeys.add(GalleryImage.normalizeGalleryKey(img.contentUriString))
            }
        }
        val current = getFavoriteKeys()
        val retained = current.filter { key ->
            key in validKeys || (key.startsWith("/") && File(key).exists())
        }.toSet()
        if (retained.size != current.size) {
            prefs.edit().putStringSet(KEY_FAVORITE_KEYS, retained).apply()
        }
    }

    fun resolveImageInfo(image: GalleryImage): GalleryImageInfo {
        val cacheKey = "${image.selectionKey}|${image.dateModifiedMs}|${image.sizeBytes}|${image.width}x${image.height}"
        synchronized(imageInfoCache) {
            imageInfoCache.get(cacheKey)?.let { return it }
        }
        val file = if (image.path.isNotBlank()) File(image.path) else null
        var width = image.width
        var height = image.height
        var sizeBytes = image.sizeBytes

        if (file != null && file.exists() && file.isFile) {
            if (sizeBytes <= 0L) sizeBytes = file.length()
            if (width <= 0 || height <= 0) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                try {
                    BitmapFactory.decodeFile(file.absolutePath, opts)
                    if (opts.outWidth > 0 && opts.outHeight > 0) {
                        width = opts.outWidth
                        height = opts.outHeight
                    }
                } catch (_: Exception) {
                }
            }
            if (width <= 0 || height <= 0) {
                try {
                    val exif = ExifInterface(file.absolutePath)
                    val ew = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
                    val eh = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
                    if (ew > 0 && eh > 0) {
                        width = ew
                        height = eh
                    }
                } catch (_: Exception) {
                }
            }
        } else if ((width <= 0 || height <= 0 || sizeBytes <= 0L) && !image.contentUriString.isNullOrBlank()) {
            try {
                val uri = Uri.parse(image.contentUriString)
                if (width <= 0 || height <= 0) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeStream(stream, null, opts)
                        if (opts.outWidth > 0 && opts.outHeight > 0) {
                            width = opts.outWidth
                            height = opts.outHeight
                        }
                    }
                }
                if (sizeBytes <= 0L) {
                    context.contentResolver.query(
                        uri,
                        arrayOf(MediaStore.Images.Media.SIZE),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
                            if (idx >= 0) sizeBytes = cursor.getLong(idx).coerceAtLeast(0L)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        val resolutionText = if (width > 0 && height > 0) {
            "$width × $height px"
        } else {
            "Unavailable"
        }

        val formattedSize = if (sizeBytes > 0L) {
            "${StorageDevice.formatBytes(sizeBytes)} (${String.format(Locale.US, "%,d", sizeBytes)} bytes)"
        } else {
            "0 B"
        }

        val ts = image.displayTimestampMs
        val dateTimeText = if (ts > 0L) {
            SimpleDateFormat("MMM dd, yyyy • HH:mm", Locale.getDefault()).format(Date(ts))
        } else {
            "Unknown date"
        }

        val location = when {
            image.parentPath.isNotBlank() -> image.parentPath
            image.path.isNotBlank() -> File(image.path).parent ?: image.path
            image.bucketName.isNotBlank() -> image.bucketName
            else -> "Internal Storage"
        }

        val result = GalleryImageInfo(
            image = image.copy(width = width, height = height, sizeBytes = sizeBytes),
            fileName = image.name,
            formattedSize = formattedSize,
            sizeBytes = sizeBytes,
            resolutionText = resolutionText,
            dateTimeText = dateTimeText,
            storageLocation = location,
            mimeType = image.mimeType
        )
        synchronized(imageInfoCache) {
            imageInfoCache.put(cacheKey, result)
        }
        return result
    }

    fun clearInfoCache() {
        synchronized(imageInfoCache) {
            imageInfoCache.evictAll()
        }
    }

    companion object {
        private const val PREFS_NAME = "linkup_gallery_favorites"
        private const val KEY_FAVORITE_KEYS = "favorite_image_keys"

        fun groupImagesByDate(
            images: List<GalleryImage>,
            nowMs: Long = System.currentTimeMillis()
        ): List<GalleryDateGroup> {
            if (images.isEmpty()) return emptyList()

            // Reuse a single Calendar and Date instance across the entire loop to avoid GC churn
            // on large photo libraries (thousands of items).
            val cal = Calendar.getInstance()
            val reusableDate = Date(0L)

            val todayStart = dayStartMillis(cal, nowMs)
            cal.timeInMillis = todayStart
            cal.add(Calendar.DAY_OF_YEAR, -1)
            val yesterdayStart = cal.timeInMillis

            cal.timeInMillis = nowMs
            val currentYear = cal.get(Calendar.YEAR)

            val sameYearFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
            val otherYearFormat = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
            val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

            val grouped = LinkedHashMap<String, Pair<String, MutableList<GalleryImage>>>()
            val sorted = images.sortedByDescending { it.displayTimestampMs }
            val dayLabelCache = HashMap<Long, Pair<String, String>>(64)

            for (image in sorted) {
                val ts = image.displayTimestampMs
                val pair = if (ts <= 0L) {
                    "unknown" to "Unknown Date"
                } else {
                    val imgDayStart = dayStartMillis(cal, ts)
                    when {
                        imgDayStart >= todayStart -> "today" to "Today"
                        imgDayStart >= yesterdayStart -> "yesterday" to "Yesterday"
                        else -> dayLabelCache.getOrPut(imgDayStart) {
                            cal.timeInMillis = ts
                            reusableDate.time = ts
                            val label = if (cal.get(Calendar.YEAR) == currentYear) {
                                sameYearFormat.format(reusableDate)
                            } else {
                                otherYearFormat.format(reusableDate)
                            }
                            keyFormat.format(reusableDate) to label
                        }
                    }
                }
                val entry = grouped.getOrPut(pair.first) { pair.second to mutableListOf() }
                entry.second.add(image)
            }

            return grouped.entries.map { (key, value) ->
                GalleryDateGroup(
                    key = key,
                    title = value.first,
                    images = value.second
                )
            }
        }

        fun groupImagesIntoAlbums(images: List<GalleryImage>): List<GalleryAlbum> {
            if (images.isEmpty()) return emptyList()
            val buckets = LinkedHashMap<String, MutableList<GalleryImage>>()
            val sorted = images.sortedByDescending { it.displayTimestampMs }

            for (image in sorted) {
                val folderKey = when {
                    image.bucketId.isNotBlank() -> "${image.bucketId}:${image.bucketName}"
                    image.parentPath.isNotBlank() -> image.parentPath
                    else -> image.bucketName.ifBlank { "Pictures" }
                }
                buckets.getOrPut(folderKey) { mutableListOf() }.add(image)
            }

            return buckets.entries.map { (key, list) ->
                val first = list.first()
                val albumName = first.bucketName.ifBlank {
                    File(first.parentPath).name.ifBlank { "Pictures" }
                }
                GalleryAlbum(
                    id = key,
                    name = albumName,
                    folderPath = first.parentPath,
                    coverImage = first,
                    images = list
                )
            }.sortedByDescending { it.coverImage.displayTimestampMs }
        }

        private fun dayStartMillis(cal: Calendar, timeMs: Long): Long {
            cal.timeInMillis = timeMs
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }
    }
}
