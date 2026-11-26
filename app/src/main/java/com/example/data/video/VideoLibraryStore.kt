package com.example.data.video

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.example.data.local.IndexedFileDao
import com.example.data.local.VideoMetadataDao
import com.example.data.local.VideoMetadataEntity
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.util.StoragePermissionHelper
import java.io.File

class VideoLibraryStore(
    private val context: Context,
    private val videoMetadataDao: VideoMetadataDao,
    private val indexedFileDao: IndexedFileDao? = null
) {

    fun checkPermissionState(): VideoLibraryPermissionState {
        val status = StoragePermissionHelper.getPermissionStatus(context)
        val hasVideoAccess = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            status.hasAllFilesAccess ||
                status.canBrowseFilesystem ||
                status.canQueryMediaStore
        } else {
            status.hasAnyAccess
        }
        return VideoLibraryPermissionState(
            hasPermission = hasVideoAccess,
            hasPartialAccessOnly = status.hasPartialMediaAccess && !status.hasAllFilesAccess && !status.hasFullMediaAccess,
            statusMessage = when {
                !hasVideoAccess -> "Allow video media access to load videos from your device."
                status.hasPartialMediaAccess && !status.hasAllFilesAccess && !status.hasFullMediaAccess ->
                    "Showing selected videos. Grant full media access to view all device videos."
                else -> null
            }
        )
    }

    fun getRequiredPermissions(): Array<String> {
        return StoragePermissionHelper.getRequiredMediaPermissions()
    }

    suspend fun loadAllVideos(indexedOverride: List<FileItem> = emptyList()): Pair<VideoLibraryPermissionState, List<VideoItem>> {
        val permState = checkPermissionState()
        val metadataMap = runCatching {
            videoMetadataDao.getAllSnapshot().associateBy { it.normalizedPath }
        }.getOrDefault(emptyMap())

        val combined = LinkedHashMap<String, RawVideoEntry>()

        // 1. MediaStore real video query
        if (permState.hasPermission) {
            queryMediaStoreVideos().forEach { entry ->
                combined[entry.normalizedPath] = entry
            }
        }

        // 2. Indexed files passed in memory
        indexedOverride.filter { isVideoFileItem(it) }.forEach { item ->
            val entry = fromFileItem(item)
            if (entry != null && !combined.containsKey(entry.normalizedPath)) {
                combined[entry.normalizedPath] = entry
            } else if (entry != null) {
                val existing = combined[entry.normalizedPath]!!
                if (existing.contentUriString.isNullOrBlank() && !entry.contentUriString.isNullOrBlank()) {
                    combined[entry.normalizedPath] = existing.copy(contentUriString = entry.contentUriString)
                }
            }
        }

        // 3. Indexed files persisted in Room
        val dao = indexedFileDao
        if (dao != null) {
            runCatching {
                dao.getByCategory(FileCategory.VIDEOS.name)
            }.getOrDefault(emptyList()).forEach { entity ->
                val item = entity.toFileItem()
                if (isVideoFileItem(item)) {
                    val entry = fromFileItem(item)
                    if (entry != null && !combined.containsKey(entry.normalizedPath)) {
                        combined[entry.normalizedPath] = entry
                    }
                }
            }
        }

        // Merge persisted category & playback progress (never auto-classify long videos as Films)
        val result = combined.values
            .filter { entry ->
                !entry.path.contains(".linkup_trash", ignoreCase = true) &&
                    !entry.path.contains(".linkup_hidden", ignoreCase = true) &&
                    isAccessibleEntry(entry)
            }
            .map { entry ->
                val meta = metadataMap[entry.normalizedPath]
                val resolvedCategory = meta?.category?.let { rawCat ->
                    runCatching { VideoCategory.valueOf(rawCat) }.getOrNull()
                } ?: VideoCategory.VIDEOS

                val resolvedDuration = when {
                    entry.durationMs > 0L -> entry.durationMs
                    (meta?.durationMs ?: 0L) > 0L -> meta!!.durationMs
                    else -> probeDurationMs(entry.path)
                }

                VideoItem(
                    normalizedPath = entry.normalizedPath,
                    path = entry.path,
                    contentUriString = entry.contentUriString ?: meta?.contentUriString,
                    name = entry.name,
                    title = entry.name.substringBeforeLast('.').ifBlank { entry.name },
                    durationMs = resolvedDuration,
                    sizeBytes = entry.sizeBytes,
                    modifiedTime = entry.modifiedTime,
                    mimeType = entry.mimeType,
                    extension = entry.extension,
                    width = entry.width,
                    height = entry.height,
                    folderName = entry.folderName,
                    category = resolvedCategory,
                    lastPositionMs = meta?.lastPositionMs ?: 0L,
                    lastPlayedAt = meta?.lastPlayedAt ?: 0L,
                    sidecarSubtitles = findSidecarSubtitles(entry.path)
                )
            }
            .sortedByDescending { it.modifiedTime }

        return permState to result
    }

    suspend fun setCategory(video: VideoItem, targetCategory: VideoCategory) {
        val existing = videoMetadataDao.getByPath(video.normalizedPath)
        val updated = VideoMetadataEntity(
            normalizedPath = video.normalizedPath,
            originalPath = video.path,
            contentUriString = video.contentUriString ?: existing?.contentUriString,
            category = targetCategory.name,
            lastPositionMs = existing?.lastPositionMs ?: video.lastPositionMs,
            durationMs = maxOf(existing?.durationMs ?: 0L, video.durationMs),
            lastPlayedAt = existing?.lastPlayedAt ?: video.lastPlayedAt,
            updatedAt = System.currentTimeMillis()
        )
        videoMetadataDao.upsert(updated)
    }

    suspend fun savePlaybackProgress(
        video: VideoItem,
        positionMs: Long,
        durationMs: Long
    ) {
        val clampedDuration = maxOf(durationMs, video.durationMs)
        val clampedPos = positionMs.coerceAtLeast(0L)
        val existing = videoMetadataDao.getByPath(video.normalizedPath)
        if (existing != null) {
            videoMetadataDao.updateProgress(
                normalizedPath = video.normalizedPath,
                positionMs = clampedPos,
                durationMs = clampedDuration,
                lastPlayedAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
        } else {
            videoMetadataDao.upsert(
                VideoMetadataEntity(
                    normalizedPath = video.normalizedPath,
                    originalPath = video.path,
                    contentUriString = video.contentUriString,
                    category = video.category.name,
                    lastPositionMs = clampedPos,
                    durationMs = clampedDuration,
                    lastPlayedAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun clearProgress(video: VideoItem) {
        val existing = videoMetadataDao.getByPath(video.normalizedPath) ?: return
        videoMetadataDao.updateProgress(
            normalizedPath = video.normalizedPath,
            positionMs = 0L,
            durationMs = existing.durationMs,
            lastPlayedAt = existing.lastPlayedAt,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun updatePathOnRenameOrMove(oldPath: String, newPath: String) {
        val oldKey = normalizePath(oldPath)
        val newKey = normalizePath(newPath)
        if (oldKey == newKey) return
        val existing = videoMetadataDao.getByPath(oldKey) ?: return
        videoMetadataDao.deleteByPath(oldKey)
        videoMetadataDao.upsert(
            existing.copy(
                normalizedPath = newKey,
                originalPath = newPath,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private fun queryMediaStoreVideos(): List<RawVideoEntry> {
        val list = mutableListOf<RawVideoEntry>()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME
        )
        try {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                val dataCol = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val modCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
                val durCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val mimeCol = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val bucketCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)

                while (cursor.moveToNext() && list.size < 600) {
                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        id
                    ).toString()
                    val rawPath = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val path = rawPath?.takeIf { it.isNotBlank() } ?: contentUri
                    val name = (if (nameCol >= 0) cursor.getString(nameCol) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: File(path).name.ifBlank { "Video_$id.mp4" }
                    val ext = name.substringAfterLast('.', "mp4").lowercase()
                    val mime = (if (mimeCol >= 0) cursor.getString(mimeCol) else null)
                        ?.takeIf { it.isNotBlank() } ?: "video/$ext"
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val modified = if (modCol >= 0) cursor.getLong(modCol) * 1000L else 0L
                    val duration = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L
                    val width = if (widthCol >= 0) cursor.getInt(widthCol).coerceAtLeast(0) else 0
                    val height = if (heightCol >= 0) cursor.getInt(heightCol).coerceAtLeast(0) else 0
                    val bucket = (if (bucketCol >= 0) cursor.getString(bucketCol) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: deriveFolderLabel(path)

                    list.add(
                        RawVideoEntry(
                            normalizedPath = normalizePath(path),
                            path = path,
                            contentUriString = contentUri,
                            name = name,
                            durationMs = duration,
                            sizeBytes = size,
                            modifiedTime = modified,
                            mimeType = mime,
                            extension = ext,
                            width = width,
                            height = height,
                            folderName = bucket
                        )
                    )
                }
            }
        } catch (_: Throwable) {
        }
        return list
    }

    private fun fromFileItem(fileItem: FileItem): RawVideoEntry? {
        if (fileItem.isDirectory) return null
        val path = fileItem.path.takeIf { it.isNotBlank() } ?: fileItem.contentUriString ?: return null
        val ext = fileItem.extension.ifBlank { fileItem.name.substringAfterLast('.', "") }.lowercase()
        val mime = fileItem.mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: "video/${ext.ifBlank { "mp4" }}"
        return RawVideoEntry(
            normalizedPath = normalizePath(path),
            path = path,
            contentUriString = fileItem.contentUriString,
            name = fileItem.name,
            durationMs = 0L,
            sizeBytes = fileItem.sizeBytes,
            modifiedTime = fileItem.modifiedTime,
            mimeType = mime,
            extension = ext,
            width = 0,
            height = 0,
            folderName = deriveFolderLabel(path)
        )
    }

    private fun isAccessibleEntry(entry: RawVideoEntry): Boolean {
        if (!entry.contentUriString.isNullOrBlank()) return true
        val file = File(entry.path)
        return file.exists() && file.isFile
    }

    private fun probeDurationMs(path: String): Long {
        val file = File(path)
        if (!file.exists() || !file.isFile || !file.canRead()) return 0L
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun findSidecarSubtitles(videoPath: String): List<String> {
        val videoFile = File(videoPath)
        val parent = videoFile.parentFile ?: return emptyList()
        if (!parent.exists() || !parent.isDirectory) return emptyList()
        val baseName = videoFile.nameWithoutExtension
        if (baseName.isBlank()) return emptyList()
        val children = parent.listFiles() ?: return emptyList()
        return children.filter { child ->
            if (!child.isFile) return@filter false
            val ext = child.extension.lowercase()
            if (ext !in SUBTITLE_EXTENSIONS) return@filter false
            val childBase = child.nameWithoutExtension
            childBase.equals(baseName, ignoreCase = true) ||
                childBase.startsWith("$baseName.", ignoreCase = true)
        }.map { it.absolutePath }
    }

    private fun deriveFolderLabel(path: String): String {
        val lower = path.lowercase()
        return when {
            lower.contains("dcim") || lower.contains("camera") -> "Camera"
            lower.contains("screen") && lower.contains("record") -> "Screen Recordings"
            lower.contains("download") -> "Downloads"
            lower.startsWith("content://") -> "Device Media"
            else -> File(path).parentFile?.name?.takeIf { it.isNotBlank() } ?: "Videos"
        }
    }

    private data class RawVideoEntry(
        val normalizedPath: String,
        val path: String,
        val contentUriString: String?,
        val name: String,
        val durationMs: Long,
        val sizeBytes: Long,
        val modifiedTime: Long,
        val mimeType: String,
        val extension: String,
        val width: Int,
        val height: Int,
        val folderName: String
    )

    companion object {
        val VIDEO_EXTENSIONS = setOf(
            "mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts", "flv", "wmv"
        )
        val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa")

        fun isVideoFileItem(item: FileItem): Boolean {
            if (item.isDirectory) return false
            if (item.category == FileCategory.VIDEOS) return true
            val ext = item.extension.ifBlank { item.name.substringAfterLast('.', "") }.lowercase()
            return ext in VIDEO_EXTENSIONS || item.mimeType.startsWith("video/", ignoreCase = true)
        }

        fun normalizePath(path: String): String {
            if (path.startsWith("content://")) return path.trim()
            return runCatching { File(path).canonicalPath }.getOrElse { path }.trim()
        }
    }
}
