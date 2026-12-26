package com.example.data.video

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.example.data.local.IndexedFileDao
import com.example.data.local.StorageScannerEngine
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
        val hasVideoAccess = status.hasVideoPermission
        val hasPartialOnly = status.hasPartialVideoPermission
        return VideoLibraryPermissionState(
            hasPermission = hasVideoAccess,
            hasPartialAccessOnly = hasPartialOnly,
            statusMessage = when {
                !hasVideoAccess -> "Allow video media access to load videos from your device."
                hasPartialOnly ->
                    "Showing selected videos. Grant full video access to view all device videos."
                else -> null
            }
        )
    }

    fun getRequiredPermissions(): Array<String> {
        return StoragePermissionHelper.getRequiredVideoPermissions()
    }

    suspend fun scanDeviceVideosFast(indexedOverride: List<FileItem> = emptyList()): VideoScanResult {
        val permState = checkPermissionState()
        val canBrowseFs = StoragePermissionHelper.hasFullFilesystemAccess(context)
        val metadataMap = runCatching {
            videoMetadataDao.getAllSnapshot().associateBy { it.normalizedPath }
        }.getOrDefault(emptyMap())

        val combined = LinkedHashMap<String, RawVideoEntry>()
        var mediaStoreError: String? = null

        // 1. MediaStore real video query across internal & SD card volumes
        if (permState.hasPermission) {
            val msResult = queryMediaStoreVideosChecked()
            mediaStoreError = msResult.errorMessage
            msResult.entries.forEach { entry ->
                combined[entry.normalizedPath] = entry
            }
        }

        // 2. Direct accessible folders fallback (internal storage, SD card, DCIM/Camera, Movies, Downloads, WhatsApp, Bluetooth)
        // Skip blocking MediaMetadataRetriever muxed-audio probing during initial load.
        if (permState.hasPermission || canBrowseFs) {
            scanAccessibleVideoFolders(includeMuxedAudioProbe = false).forEach { entry ->
                if (!combined.containsKey(entry.normalizedPath)) {
                    combined[entry.normalizedPath] = entry
                }
            }
        }

        // 3. Direct video items passed in memory (or from shared UnifiedFileEngine snapshot)
        val unifiedVideos = com.example.data.local.UnifiedFileEngine.getInstance(context).snapshot.value.videos
        val effectiveOverride = indexedOverride.ifEmpty { unifiedVideos }
        effectiveOverride.filter { isVideoFileItem(it) }.forEach { item ->
            val entry = fromFileItem(item)
            if (entry != null) {
                val existing = combined[entry.normalizedPath]
                if (existing == null) {
                    combined[entry.normalizedPath] = entry
                } else if (existing.contentUriString.isNullOrBlank() && !entry.contentUriString.isNullOrBlank()) {
                    combined[entry.normalizedPath] = existing.copy(contentUriString = entry.contentUriString)
                }
            }
        }

        // 4. Direct video items persisted in Room
        val dao = indexedFileDao
        if (dao != null && effectiveOverride.isEmpty()) {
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

        val result = buildVideoItems(
            combined = combined,
            metadataMap = metadataMap,
            hasVideoPermission = permState.hasPermission,
            canBrowseFs = canBrowseFs,
            probeMissingSynchronously = false,
            scanSidecarSubtitles = false
        )

        val surfacedError = if (result.isEmpty() && !mediaStoreError.isNullOrBlank()) {
            mediaStoreError
        } else {
            null
        }

        return VideoScanResult(
            permissionState = permState,
            videos = result,
            errorMessage = surfacedError,
            hasMediaStoreError = !mediaStoreError.isNullOrBlank()
        )
    }

    suspend fun enrichVideoMetadataBatch(
        videos: List<VideoItem>,
        maxItems: Int = 25
    ): List<VideoItem> {
        if (videos.isEmpty()) return emptyList()
        val candidates = videos
            .filter { it.durationMs <= 0L || (it.width == 0 && it.height == 0) || it.sidecarSubtitles.isEmpty() }
            .take(maxItems)
        if (candidates.isEmpty()) return emptyList()

        val metadataMap = runCatching {
            videoMetadataDao.getAllSnapshot().associateBy { it.normalizedPath }
        }.getOrDefault(emptyMap())
        val updated = mutableListOf<VideoItem>()
        val entitiesToPersist = mutableListOf<VideoMetadataEntity>()

        for (video in candidates) {
            val probed = if (video.durationMs <= 0L || (video.width == 0 && video.height == 0)) {
                probeVideoDetails(video.path, video.contentUriString)
            } else {
                null
            }
            val resolvedDuration = if (video.durationMs > 0L) {
                video.durationMs
            } else {
                probed?.durationMs ?: 0L
            }
            val resolvedWidth = if (video.width > 0) video.width else probed?.width ?: 0
            val resolvedHeight = if (video.height > 0) video.height else probed?.height ?: 0
            val resolvedCategory = if (video.isManualCategoryOverride) {
                video.category
            } else {
                classifyByDuration(resolvedDuration)
            }
            val sidecars = if (video.sidecarSubtitles.isEmpty() && !video.path.startsWith("content://")) {
                findSidecarSubtitles(video.path)
            } else {
                video.sidecarSubtitles
            }

            if (resolvedDuration != video.durationMs ||
                resolvedWidth != video.width ||
                resolvedHeight != video.height ||
                resolvedCategory != video.category ||
                sidecars != video.sidecarSubtitles
            ) {
                val enriched = video.copy(
                    durationMs = resolvedDuration,
                    width = resolvedWidth,
                    height = resolvedHeight,
                    category = resolvedCategory,
                    sidecarSubtitles = sidecars
                )
                updated.add(enriched)

                val existing = metadataMap[video.normalizedPath]
                if (existing != null && (existing.durationMs != resolvedDuration || existing.category != resolvedCategory.name)) {
                    entitiesToPersist.add(
                        existing.copy(
                            category = resolvedCategory.name,
                            durationMs = resolvedDuration,
                            fileModifiedTime = video.modifiedTime,
                            fileSizeBytes = video.sizeBytes,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
        }

        if (entitiesToPersist.isNotEmpty()) {
            runCatching { videoMetadataDao.upsertAll(entitiesToPersist) }
        }
        return updated
    }

    suspend fun discoverMuxedVideoCandidates(
        indexedOverride: List<FileItem> = emptyList(),
        existingNormalizedPaths: Set<String> = emptySet(),
        maxProbeCount: Int = 40
    ): List<VideoItem> {
        val candidates = mutableListOf<FileItem>()
        indexedOverride.forEach { item ->
            if (!isVideoFileItem(item) && com.example.data.music.MusicFormatPolicy.isSupportedMusicFileItem(item)) {
                candidates.add(item)
            }
        }
        val dao = indexedFileDao
        if (dao != null) {
            runCatching { dao.getByCategory(FileCategory.AUDIO.name) }
                .getOrDefault(emptyList())
                .forEach { entity ->
                    val item = entity.toFileItem()
                    if (com.example.data.music.MusicFormatPolicy.isSupportedMusicFileItem(item)) {
                        candidates.add(item)
                    }
                }
        }
        if (candidates.isEmpty()) return emptyList()

        val metadataMap = runCatching {
            videoMetadataDao.getAllSnapshot().associateBy { it.normalizedPath }
        }.getOrDefault(emptyMap())
        val permState = checkPermissionState()
        val canBrowseFs = StoragePermissionHelper.hasFullFilesystemAccess(context)
        val combined = LinkedHashMap<String, RawVideoEntry>()
        var probed = 0

        for (item in candidates) {
            val norm = normalizePath(item.path.ifBlank { item.contentUriString.orEmpty() })
            if (norm.isBlank() || norm in existingNormalizedPaths || combined.containsKey(norm)) continue
            if (probed >= maxProbeCount) break
            probed++
            if (com.example.data.music.MusicFormatPolicy.containsVideoStream(
                    context = context,
                    path = item.path,
                    contentUriString = item.contentUriString,
                    modifiedMs = item.modifiedTime,
                    sizeBytes = item.sizeBytes
                )
            ) {
                fromFileItem(item)?.let { combined[it.normalizedPath] = it }
            }
        }

        if (combined.isEmpty()) return emptyList()
        return buildVideoItems(
            combined = combined,
            metadataMap = metadataMap,
            hasVideoPermission = permState.hasPermission,
            canBrowseFs = canBrowseFs,
            probeMissingSynchronously = true,
            scanSidecarSubtitles = false
        )
    }

    suspend fun loadAllVideos(indexedOverride: List<FileItem> = emptyList()): Pair<VideoLibraryPermissionState, List<VideoItem>> {
        val permState = checkPermissionState()
        val canBrowseFs = StoragePermissionHelper.hasFullFilesystemAccess(context)
        val metadataMap = runCatching {
            videoMetadataDao.getAllSnapshot().associateBy { it.normalizedPath }
        }.getOrDefault(emptyMap())

        val combined = LinkedHashMap<String, RawVideoEntry>()

        // 1. MediaStore real video query across internal & SD card volumes
        if (permState.hasPermission) {
            queryMediaStoreVideos().forEach { entry ->
                combined[entry.normalizedPath] = entry
            }
        }

        // 2. Direct accessible folders fallback (internal storage, SD card, DCIM/Camera, Movies, Downloads, WhatsApp, Bluetooth)
        if (permState.hasPermission || canBrowseFs) {
            scanAccessibleVideoFolders(includeMuxedAudioProbe = true).forEach { entry ->
                if (!combined.containsKey(entry.normalizedPath)) {
                    combined[entry.normalizedPath] = entry
                }
            }
        }

        // 3. Indexed files passed in memory (including music-extension containers with video streams)
        indexedOverride.filter { item ->
            isVideoFileItem(item) || (
                com.example.data.music.MusicFormatPolicy.isSupportedMusicFileItem(item) &&
                    com.example.data.music.MusicFormatPolicy.containsVideoStream(
                        context = context,
                        path = item.path,
                        contentUriString = item.contentUriString,
                        modifiedMs = item.modifiedTime,
                        sizeBytes = item.sizeBytes
                    )
                )
        }.forEach { item ->
            val entry = fromFileItem(item)
            if (entry != null) {
                val existing = combined[entry.normalizedPath]
                if (existing == null) {
                    combined[entry.normalizedPath] = entry
                } else if (existing.contentUriString.isNullOrBlank() && !entry.contentUriString.isNullOrBlank()) {
                    combined[entry.normalizedPath] = existing.copy(contentUriString = entry.contentUriString)
                }
            }
        }

        // 4. Indexed files persisted in Room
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
            runCatching {
                dao.getByCategory(FileCategory.AUDIO.name)
            }.getOrDefault(emptyList()).forEach { entity ->
                val item = entity.toFileItem()
                if (com.example.data.music.MusicFormatPolicy.isSupportedMusicFileItem(item) &&
                    com.example.data.music.MusicFormatPolicy.containsVideoStream(
                        context = context,
                        path = item.path,
                        contentUriString = item.contentUriString,
                        modifiedMs = item.modifiedTime,
                        sizeBytes = item.sizeBytes
                    )
                ) {
                    val entry = fromFileItem(item)
                    if (entry != null && !combined.containsKey(entry.normalizedPath)) {
                        combined[entry.normalizedPath] = entry
                    }
                }
            }
        }

        val result = buildVideoItems(
            combined = combined,
            metadataMap = metadataMap,
            hasVideoPermission = permState.hasPermission,
            canBrowseFs = canBrowseFs,
            probeMissingSynchronously = true,
            scanSidecarSubtitles = true
        )

        return permState to result
    }

    private suspend fun buildVideoItems(
        combined: Map<String, RawVideoEntry>,
        metadataMap: Map<String, VideoMetadataEntity>,
        hasVideoPermission: Boolean,
        canBrowseFs: Boolean,
        probeMissingSynchronously: Boolean,
        scanSidecarSubtitles: Boolean
    ): List<VideoItem> {
        // Classify strictly by exact duration rules, keeping manual overrides until reset
        val entitiesToPersist = mutableListOf<VideoMetadataEntity>()
        val result = combined.values
            .filter { entry ->
                !isHiddenOrTrashPath(entry.path) &&
                    isAccessibleEntry(entry, hasVideoPermission, canBrowseFs)
            }
            .map { entry ->
                val meta = metadataMap[entry.normalizedPath]
                val metadataChanged = meta != null && (
                    (meta.fileModifiedTime > 0L && entry.modifiedTime > 0L && entry.modifiedTime != meta.fileModifiedTime) ||
                    (meta.fileSizeBytes > 0L && entry.sizeBytes > 0L && entry.sizeBytes != meta.fileSizeBytes)
                )
                val shouldProbe = probeMissingSynchronously && (
                    entry.durationMs <= 0L || metadataChanged || (entry.width == 0 && entry.height == 0)
                )
                val probed = if (shouldProbe) {
                    probeVideoDetails(entry.path, entry.contentUriString)
                } else {
                    null
                }

                val probedDur = probed?.durationMs ?: 0L
                val resolvedDuration = when {
                    metadataChanged && probedDur > 0L -> probedDur
                    entry.durationMs > 0L -> entry.durationMs
                    probedDur > 0L -> probedDur
                    else -> meta?.durationMs ?: 0L
                }
                val resolvedWidth = if (entry.width > 0 && !metadataChanged) entry.width else probed?.width?.takeIf { it > 0 } ?: entry.width
                val resolvedHeight = if (entry.height > 0 && !metadataChanged) entry.height else probed?.height?.takeIf { it > 0 } ?: entry.height

                val isManualOverride = meta?.isManualCategoryOverride == true
                val persistedCategory = if (isManualOverride) {
                    meta?.category?.let { rawCat ->
                        runCatching { VideoCategory.valueOf(rawCat) }.getOrNull()
                    }
                } else {
                    null
                }
                val resolvedCategory = persistedCategory ?: classifyByDuration(resolvedDuration)

                if (meta != null && (
                    meta.durationMs != resolvedDuration ||
                    meta.category != resolvedCategory.name ||
                    meta.fileModifiedTime != entry.modifiedTime ||
                    meta.fileSizeBytes != entry.sizeBytes
                )) {
                    entitiesToPersist.add(
                        meta.copy(
                            category = resolvedCategory.name,
                            durationMs = resolvedDuration,
                            fileModifiedTime = entry.modifiedTime,
                            fileSizeBytes = entry.sizeBytes,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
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
                    width = resolvedWidth,
                    height = resolvedHeight,
                    folderName = entry.folderName,
                    category = resolvedCategory,
                    isManualCategoryOverride = isManualOverride,
                    lastPositionMs = meta?.lastPositionMs ?: 0L,
                    lastPlayedAt = meta?.lastPlayedAt ?: 0L,
                    sidecarSubtitles = if (scanSidecarSubtitles) findSidecarSubtitles(entry.path) else emptyList()
                )
            }
            .sortedByDescending { it.modifiedTime }

        if (entitiesToPersist.isNotEmpty()) {
            runCatching { videoMetadataDao.upsertAll(entitiesToPersist) }
        }
        return result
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
            updatedAt = System.currentTimeMillis(),
            isManualCategoryOverride = true,
            fileModifiedTime = video.modifiedTime.takeIf { it > 0L } ?: (existing?.fileModifiedTime ?: 0L),
            fileSizeBytes = video.sizeBytes.takeIf { it > 0L } ?: (existing?.fileSizeBytes ?: 0L)
        )
        videoMetadataDao.upsert(updated)
    }

    suspend fun resetCategoryOverride(video: VideoItem): VideoCategory {
        val existing = videoMetadataDao.getByPath(video.normalizedPath)
        val resolvedDuration = maxOf(existing?.durationMs ?: 0L, video.durationMs)
        val autoCategory = classifyByDuration(resolvedDuration)
        val updated = VideoMetadataEntity(
            normalizedPath = video.normalizedPath,
            originalPath = video.path,
            contentUriString = video.contentUriString ?: existing?.contentUriString,
            category = autoCategory.name,
            lastPositionMs = existing?.lastPositionMs ?: video.lastPositionMs,
            durationMs = resolvedDuration,
            lastPlayedAt = existing?.lastPlayedAt ?: video.lastPlayedAt,
            updatedAt = System.currentTimeMillis(),
            isManualCategoryOverride = false,
            fileModifiedTime = video.modifiedTime.takeIf { it > 0L } ?: (existing?.fileModifiedTime ?: 0L),
            fileSizeBytes = video.sizeBytes.takeIf { it > 0L } ?: (existing?.fileSizeBytes ?: 0L)
        )
        videoMetadataDao.upsert(updated)
        return autoCategory
    }

    suspend fun savePlaybackProgress(
        video: VideoItem,
        positionMs: Long,
        durationMs: Long
    ) {
        val clampedDuration = maxOf(durationMs, video.durationMs)
        val clampedPos = positionMs.coerceAtLeast(0L)
        val existing = videoMetadataDao.getByPath(video.normalizedPath)
        val keepOverride = existing?.isManualCategoryOverride ?: video.isManualCategoryOverride
        val effectiveCategory = if (keepOverride) {
            existing?.category ?: video.category.name
        } else {
            classifyByDuration(clampedDuration).name
        }
        val now = System.currentTimeMillis()
        if (existing != null) {
            videoMetadataDao.upsert(
                existing.copy(
                    category = effectiveCategory,
                    lastPositionMs = clampedPos,
                    durationMs = clampedDuration,
                    lastPlayedAt = now,
                    updatedAt = now,
                    isManualCategoryOverride = keepOverride,
                    fileModifiedTime = video.modifiedTime.takeIf { it > 0L } ?: existing.fileModifiedTime,
                    fileSizeBytes = video.sizeBytes.takeIf { it > 0L } ?: existing.fileSizeBytes
                )
            )
        } else {
            videoMetadataDao.upsert(
                VideoMetadataEntity(
                    normalizedPath = video.normalizedPath,
                    originalPath = video.path,
                    contentUriString = video.contentUriString,
                    category = effectiveCategory,
                    lastPositionMs = clampedPos,
                    durationMs = clampedDuration,
                    lastPlayedAt = now,
                    updatedAt = now,
                    isManualCategoryOverride = keepOverride,
                    fileModifiedTime = video.modifiedTime,
                    fileSizeBytes = video.sizeBytes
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

    private data class MediaStoreQueryResult(
        val entries: List<RawVideoEntry>,
        val errorMessage: String? = null
    )

    private fun queryMediaStoreVideos(): List<RawVideoEntry> {
        return queryMediaStoreVideosChecked().entries
    }

    private fun queryMediaStoreVideosChecked(): MediaStoreQueryResult {
        val hasRelPath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val baseProjection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            @Suppress("DEPRECATION")
            add(MediaStore.Video.Media.DATA)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.DATE_MODIFIED)
            add(MediaStore.Video.Media.DATE_ADDED)
            add(MediaStore.Video.Media.DURATION)
            add(MediaStore.Video.Media.MIME_TYPE)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            if (hasRelPath) {
                add(MediaStore.Video.Media.RELATIVE_PATH)
                add(MediaStore.Video.Media.IS_PENDING)
                add(MediaStore.Video.Media.VOLUME_NAME)
            }
        }.toTypedArray()

        val fallbackProjection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            @Suppress("DEPRECATION")
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME
        )

        val collections = buildList<Pair<Uri, String?>> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) to null)
            } else {
                add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI to null)
            }
        }.toMutableList()

        val collected = LinkedHashMap<String, RawVideoEntry>()
        var lastError: String? = null
        var anyQuerySucceeded = false

        fun executeCollectionQuery(collectionUri: Uri, defaultVolumeName: String?): Boolean {
            return try {
                val cursor = try {
                    context.contentResolver.query(
                        collectionUri,
                        baseProjection,
                        null,
                        null,
                        "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
                    )
                } catch (_: IllegalArgumentException) {
                    // Some OEM/legacy providers reject newer columns like VOLUME_NAME or IS_PENDING.
                    context.contentResolver.query(
                        collectionUri,
                        fallbackProjection,
                        null,
                        null,
                        "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
                    )
                }
                if (cursor == null) {
                    lastError = "Video media provider returned no response."
                    return false
                }
                cursor.use { c ->
                    readVideosFromCursor(c, collectionUri, defaultVolumeName, hasRelPath).forEach { entry ->
                        collected.putIfAbsent(entry.normalizedPath, entry)
                    }
                }
                anyQuerySucceeded = true
                true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (se: SecurityException) {
                lastError = "Video storage permission is required to read device videos."
                false
            } catch (t: Throwable) {
                lastError = t.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Failed to read device videos from MediaStore."
                false
            }
        }

        val primary = collections.first()
        val primaryOk = executeCollectionQuery(primary.first, primary.second)

        // On API 29+, if VOLUME_EXTERNAL query fails or throws, retry per external volume (internal + SD card) and EXTERNAL_CONTENT_URI.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !primaryOk) {
            val volumeNames = runCatching { MediaStore.getExternalVolumeNames(context) }.getOrDefault(emptySet())
            if (volumeNames.isNotEmpty()) {
                volumeNames.forEach { volName ->
                    val volUri = runCatching { MediaStore.Video.Media.getContentUri(volName) }.getOrNull()
                    if (volUri != null) {
                        executeCollectionQuery(volUri, volName)
                    }
                }
            }
            if (!anyQuerySucceeded) {
                executeCollectionQuery(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, null)
            }
        }

        return MediaStoreQueryResult(
            entries = collected.values.toList(),
            errorMessage = if (anyQuerySucceeded) null else lastError
        )
    }

    private fun readVideosFromCursor(
        cursor: android.database.Cursor,
        fallbackCollectionUri: Uri,
        defaultVolumeName: String?,
        hasRelPath: Boolean
    ): List<RawVideoEntry> {
        val list = mutableListOf<RawVideoEntry>()
        val idCol = cursor.getColumnIndex(MediaStore.Video.Media._ID)
        val nameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
        @Suppress("DEPRECATION")
        val dataCol = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
        val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
        val modCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
        val addedCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
        val durCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
        val mimeCol = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
        val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
        val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
        val bucketCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
        val relCol = if (hasRelPath) cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH) else -1
        val pendingCol = if (hasRelPath) cursor.getColumnIndex(MediaStore.Video.Media.IS_PENDING) else -1
        val volumeCol = if (hasRelPath) cursor.getColumnIndex(MediaStore.Video.Media.VOLUME_NAME) else -1

        while (cursor.moveToNext()) {
            if (idCol < 0 || cursor.isNull(idCol)) continue
            if (pendingCol >= 0 && !cursor.isNull(pendingCol) && cursor.getInt(pendingCol) == 1) continue

            val id = cursor.getLong(idCol)
            val rowVolume = if (volumeCol >= 0 && !cursor.isNull(volumeCol)) {
                cursor.getString(volumeCol)?.takeIf { it.isNotBlank() }
            } else {
                defaultVolumeName
            }
            val baseItemUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !rowVolume.isNullOrBlank()) {
                runCatching { MediaStore.Video.Media.getContentUri(rowVolume) }
                    .getOrDefault(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            } else if (fallbackCollectionUri == MediaStore.Video.Media.EXTERNAL_CONTENT_URI) {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            val contentUri = ContentUris.withAppendedId(baseItemUri, id).toString()

            val rawPath = if (dataCol >= 0 && !cursor.isNull(dataCol)) {
                cursor.getString(dataCol)?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            val relPath = if (relCol >= 0 && !cursor.isNull(relCol)) {
                cursor.getString(relCol)?.trim('/')?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            val name = (if (nameCol >= 0 && !cursor.isNull(nameCol)) cursor.getString(nameCol) else null)
                ?.takeIf { it.isNotBlank() }
                ?: rawPath?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                ?: "Video_$id.mp4"
            val path = rawPath ?: if (relPath != null) {
                val volRoot = if (!rowVolume.isNullOrBlank() && !rowVolume.equals(MediaStore.VOLUME_EXTERNAL_PRIMARY, ignoreCase = true)) {
                    "/storage/$rowVolume"
                } else {
                    "/storage/emulated/0"
                }
                "$volRoot/$relPath/$name"
            } else {
                contentUri
            }

            if (isHiddenOrTrashPath(path)) continue
            if (rawPath != null &&
                com.example.data.local.UnifiedFileEngine.getInstance(context).isParentDirectoryReadableCached(rawPath) &&
                !File(rawPath).exists()
            ) {
                continue
            }

            val ext = name.substringAfterLast('.', "mp4").lowercase()
            val mime = (if (mimeCol >= 0 && !cursor.isNull(mimeCol)) cursor.getString(mimeCol) else null)
                ?.takeIf { it.isNotBlank() } ?: "video/$ext"
            val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
            val rawMod = if (modCol >= 0 && !cursor.isNull(modCol)) cursor.getLong(modCol) else 0L
            val rawAdded = if (addedCol >= 0 && !cursor.isNull(addedCol)) cursor.getLong(addedCol) else 0L
            val modified = when {
                rawMod > 0L -> rawMod * 1000L
                rawAdded > 0L -> rawAdded * 1000L
                else -> System.currentTimeMillis()
            }
            val duration = if (durCol >= 0 && !cursor.isNull(durCol)) cursor.getLong(durCol).coerceAtLeast(0L) else 0L
            val width = if (widthCol >= 0 && !cursor.isNull(widthCol)) cursor.getInt(widthCol).coerceAtLeast(0) else 0
            val height = if (heightCol >= 0 && !cursor.isNull(heightCol)) cursor.getInt(heightCol).coerceAtLeast(0) else 0
            val bucket = (if (bucketCol >= 0 && !cursor.isNull(bucketCol)) cursor.getString(bucketCol) else null)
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
                    folderName = bucket,
                    fromMediaStore = true
                )
            )
        }
        return list
    }

    private fun scanAccessibleVideoFolders(includeMuxedAudioProbe: Boolean = false): List<RawVideoEntry> {
        val result = mutableListOf<RawVideoEntry>()
        val seen = HashSet<String>()
        val scanner = com.example.data.local.UnifiedFileEngine.getInstance(context).scannerEngine
        val roots = scanner.discoverStorageDevices()
            .filter { it.isConnected && it.mountPath.isNotBlank() }
            .map { File(it.mountPath) }
            .ifEmpty { listOf(scanner.getPrimaryStorageRoot()) }

        val folders = listOf(
            "Linkup",
            "DCIM",
            "Movies",
            "Pictures",
            "Download",
            "Downloads",
            "Bluetooth",
            "Recordings",
            "WhatsApp/Media/WhatsApp Video",
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video",
            "Telegram/Telegram Video"
        )

        fun visitDir(dir: File, depth: Int) {
            if (depth > 4 || !dir.exists() || !dir.isDirectory || !dir.canRead()) return
            if (isHiddenOrTrashPath(dir.absolutePath)) return
            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (child in children) {
                if (child.name == ".linkup_hidden" || child.name == ".linkup_trash" || (child.name == "Android" && depth == 0)) {
                    continue
                }
                if (child.isDirectory) {
                    visitDir(child, depth + 1)
                } else if (child.isFile) {
                    val ext = child.extension.lowercase()
                    val isDirectVideo = ext in VIDEO_EXTENSIONS
                    val isMixedVideoInAudioExt = includeMuxedAudioProbe && !isDirectVideo &&
                        ext in com.example.data.music.MusicFormatPolicy.SUPPORTED_MUSIC_EXTENSIONS &&
                        child.length() > 0L &&
                        com.example.data.music.MusicFormatPolicy.containsVideoStream(
                            context = context,
                            path = child.absolutePath,
                            contentUriString = null,
                            modifiedMs = child.lastModified(),
                            sizeBytes = child.length()
                        )
                    if ((isDirectVideo || isMixedVideoInAudioExt) && child.length() > 0L) {
                        val norm = normalizePath(child.absolutePath)
                        if (seen.add(norm)) {
                            result.add(
                                RawVideoEntry(
                                    normalizedPath = norm,
                                    path = child.absolutePath,
                                    contentUriString = null,
                                    name = child.name,
                                    durationMs = 0L,
                                    sizeBytes = child.length(),
                                    modifiedTime = child.lastModified(),
                                    mimeType = StorageScannerEngine.detectMimeType(child.name, ext, null),
                                    extension = ext,
                                    width = 0,
                                    height = 0,
                                    folderName = deriveFolderLabel(child.absolutePath)
                                )
                            )
                        }
                    }
                }
            }
        }

        for (root in roots) {
            if (!root.exists()) continue
            for (sub in folders) {
                val target = File(root, sub)
                if (target.exists() && target.isDirectory && target.canRead()) {
                    visitDir(target, 0)
                }
            }
        }
        return result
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

    private fun isHiddenOrTrashPath(path: String): Boolean {
        val lower = path.lowercase()
        return lower.contains(".linkup_trash") ||
            lower.contains(".linkup_hidden") ||
            lower.contains(".trashed-")
    }

    private fun isAccessibleEntry(
        entry: RawVideoEntry,
        hasVideoPermission: Boolean,
        canBrowseFs: Boolean
    ): Boolean {
        if (entry.fromMediaStore) return true
        val file = File(entry.path)
        if (file.exists() && file.isFile) return true
        if (!canBrowseFs && hasVideoPermission && !entry.contentUriString.isNullOrBlank()) {
            return runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(entry.contentUriString), "r")?.use {
                    true
                } ?: false
            }.getOrDefault(false)
        }
        return false
    }

    private data class ProbedVideoDetails(
        val durationMs: Long,
        val width: Int,
        val height: Int
    )

    fun probeVideoDurationMs(path: String, contentUriString: String? = null): Long {
        return probeVideoDetails(path, contentUriString)?.durationMs ?: 0L
    }

    private fun probeVideoDetails(path: String, contentUriString: String?): ProbedVideoDetails? {
        val file = File(path)
        val canReadFile = file.exists() && file.isFile && file.canRead() && file.length() > 0L
        if (!canReadFile && contentUriString.isNullOrBlank()) return null

        val retriever = MediaMetadataRetriever()
        return try {
            val configured = if (canReadFile && runCatching { retriever.setDataSource(file.absolutePath) }.isSuccess) {
                true
            } else if (!contentUriString.isNullOrBlank()) {
                runCatching { retriever.setDataSource(context, Uri.parse(contentUriString)) }.isSuccess
            } else {
                false
            }
            if (!configured) return null
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            ProbedVideoDetails(durationMs = dur, width = width, height = height)
        } catch (_: Throwable) {
            null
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
            lower.contains("whatsapp") -> "WhatsApp Video"
            lower.contains("bluetooth") -> "Bluetooth"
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
        val folderName: String,
        val fromMediaStore: Boolean = false
    )

    fun loadPlayerPreferences(): VideoPlayerPreferences {
        val prefs = context.getSharedPreferences(PLAYER_PREFS_NAME, Context.MODE_PRIVATE)
        val speed = prefs.getFloat(KEY_SPEED, 1.0f).coerceIn(0.25f, 2.0f)
        val volume = prefs.getFloat(KEY_VOLUME, 1.0f).coerceIn(0f, 1f)
        val isMuted = prefs.getBoolean(KEY_MUTED, false)
        val brightness = prefs.getFloat(KEY_BRIGHTNESS, -1f)
        val isNightMode = prefs.getBoolean(KEY_NIGHT_MODE, false)
        val isShuffle = prefs.getBoolean(KEY_SHUFFLE, false)
        val loopMode = prefs.getString(KEY_LOOP_MODE, VideoLoopMode.OFF.name)
            ?.let { runCatching { VideoLoopMode.valueOf(it) }.getOrNull() }
            ?: VideoLoopMode.OFF
        val rotationMode = prefs.getString(KEY_ROTATION_MODE, VideoRotationMode.AUTO.name)
            ?.let { runCatching { VideoRotationMode.valueOf(it) }.getOrNull() }
            ?: VideoRotationMode.AUTO
        val aspectRatioMode = prefs.getString(KEY_ASPECT_RATIO_MODE, VideoAspectRatioMode.FIT.name)
            ?.let { runCatching { VideoAspectRatioMode.valueOf(it) }.getOrNull() }
            ?: VideoAspectRatioMode.FIT
        val subtitleOffsetMs = prefs.getLong(KEY_SUB_OFFSET_MS, 0L).coerceIn(-10_000L, 10_000L)
        val gesturePrefs = VideoGesturePreferences(
            brightnessSwipeEnabled = prefs.getBoolean(KEY_GESTURE_BRIGHTNESS, true),
            volumeSwipeEnabled = prefs.getBoolean(KEY_GESTURE_VOLUME, true),
            seekSwipeEnabled = prefs.getBoolean(KEY_GESTURE_SEEK, true),
            doubleTapSeekEnabled = prefs.getBoolean(KEY_GESTURE_DOUBLE_TAP, true)
        )

        val subStyle = VideoSubtitleStyle(
            textSizeFactor = prefs.getFloat(KEY_SUB_SIZE, 1.0f).coerceIn(0.7f, 2.0f),
            textColorArgb = prefs.getInt(KEY_SUB_COLOR, 0xFFFFFFFF.toInt()),
            bottomPaddingFraction = prefs.getFloat(KEY_SUB_POS, 0.08f).coerceIn(0.04f, 0.36f)
        )

        val rawTools = prefs.getString(KEY_QUICK_TOOLS, null)
        val tools = if (rawTools.isNullOrBlank()) {
            VideoPlayerPreferences.DEFAULT_QUICK_TOOLS
        } else {
            val parsed = rawTools.split(",")
                .mapNotNull { token -> runCatching { VideoPlayerToolId.valueOf(token.trim()) }.getOrNull() }
                .distinct()
            // Always keep Customize Items accessible or ensure valid non-empty list
            if (parsed.isEmpty()) VideoPlayerPreferences.DEFAULT_QUICK_TOOLS else parsed
        }

        return VideoPlayerPreferences(
            playbackSpeed = speed,
            volume = volume,
            isMuted = isMuted,
            brightness = brightness,
            isNightMode = isNightMode,
            isShuffleEnabled = isShuffle,
            loopMode = loopMode,
            rotationMode = rotationMode,
            aspectRatioMode = aspectRatioMode,
            subtitleOffsetMs = subtitleOffsetMs,
            gesturePrefs = gesturePrefs,
            subtitleStyle = subStyle,
            enabledQuickTools = tools
        )
    }

    fun savePlayerPreferences(preferences: VideoPlayerPreferences) {
        val prefs = context.getSharedPreferences(PLAYER_PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putFloat(KEY_SPEED, preferences.playbackSpeed)
            .putFloat(KEY_VOLUME, preferences.volume)
            .putBoolean(KEY_MUTED, preferences.isMuted)
            .putFloat(KEY_BRIGHTNESS, preferences.brightness)
            .putBoolean(KEY_NIGHT_MODE, preferences.isNightMode)
            .putBoolean(KEY_SHUFFLE, preferences.isShuffleEnabled)
            .putString(KEY_LOOP_MODE, preferences.loopMode.name)
            .putString(KEY_ROTATION_MODE, preferences.rotationMode.name)
            .putString(KEY_ASPECT_RATIO_MODE, preferences.aspectRatioMode.name)
            .putLong(KEY_SUB_OFFSET_MS, preferences.subtitleOffsetMs)
            .putBoolean(KEY_GESTURE_BRIGHTNESS, preferences.gesturePrefs.brightnessSwipeEnabled)
            .putBoolean(KEY_GESTURE_VOLUME, preferences.gesturePrefs.volumeSwipeEnabled)
            .putBoolean(KEY_GESTURE_SEEK, preferences.gesturePrefs.seekSwipeEnabled)
            .putBoolean(KEY_GESTURE_DOUBLE_TAP, preferences.gesturePrefs.doubleTapSeekEnabled)
            .putFloat(KEY_SUB_SIZE, preferences.subtitleStyle.textSizeFactor)
            .putInt(KEY_SUB_COLOR, preferences.subtitleStyle.textColorArgb)
            .putFloat(KEY_SUB_POS, preferences.subtitleStyle.bottomPaddingFraction)
            .putString(KEY_QUICK_TOOLS, preferences.enabledQuickTools.joinToString(",") { it.name })
            .apply()
    }

    fun getAttachedSubtitleUris(normalizedVideoPath: String): List<String> {
        val prefs = context.getSharedPreferences(PLAYER_PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getStringSet("$KEY_ATTACHED_SUB_PREFIX$normalizedVideoPath", emptySet())
            ?.toList()
            ?.sorted()
            .orEmpty()
    }

    fun addAttachedSubtitleUri(normalizedVideoPath: String, uriString: String) {
        if (uriString.isBlank()) return
        val prefs = context.getSharedPreferences(PLAYER_PREFS_NAME, Context.MODE_PRIVATE)
        val key = "$KEY_ATTACHED_SUB_PREFIX$normalizedVideoPath"
        val current = prefs.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()
        current.add(uriString)
        prefs.edit().putStringSet(key, current).apply()
    }

    companion object {
        const val SHORTS_MAX_DURATION_MS = 240_000L   // 04:00 inclusive -> SHORTS
        const val VIDEOS_MAX_DURATION_MS = 2_100_000L // 35:00 inclusive -> VIDEOS (>35:00 -> FILMS)

        fun classifyByDuration(durationMs: Long): VideoCategory {
            val safeDuration = durationMs.coerceAtLeast(0L)
            return when {
                safeDuration <= SHORTS_MAX_DURATION_MS -> VideoCategory.SHORTS
                safeDuration <= VIDEOS_MAX_DURATION_MS -> VideoCategory.VIDEOS
                else -> VideoCategory.FILMS
            }
        }

        private const val PLAYER_PREFS_NAME = "linkup_video_player_prefs"
        private const val KEY_SPEED = "playback_speed"
        private const val KEY_VOLUME = "volume"
        private const val KEY_MUTED = "muted"
        private const val KEY_BRIGHTNESS = "brightness"
        private const val KEY_NIGHT_MODE = "night_mode"
        private const val KEY_SHUFFLE = "shuffle"
        private const val KEY_LOOP_MODE = "loop_mode"
        private const val KEY_ROTATION_MODE = "rotation_mode"
        private const val KEY_ASPECT_RATIO_MODE = "aspect_ratio_mode"
        private const val KEY_SUB_OFFSET_MS = "sub_offset_ms"
        private const val KEY_GESTURE_BRIGHTNESS = "gesture_brightness"
        private const val KEY_GESTURE_VOLUME = "gesture_volume"
        private const val KEY_GESTURE_SEEK = "gesture_seek"
        private const val KEY_GESTURE_DOUBLE_TAP = "gesture_double_tap"
        private const val KEY_SUB_SIZE = "sub_size"
        private const val KEY_SUB_COLOR = "sub_color"
        private const val KEY_SUB_POS = "sub_pos"
        private const val KEY_QUICK_TOOLS = "quick_tools"
        private const val KEY_ATTACHED_SUB_PREFIX = "attached_subtitles_"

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
