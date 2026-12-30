package com.example.data.local

import android.content.Context
import android.webkit.MimeTypeMap
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Locale

class RecentFilesRepository private constructor(
    private val dao: RecentFileDao,
    private val baselineDao: RecentBaselineDao
) {

    fun observeRecentFiles(): Flow<List<RecentFileEntity>> = dao.observeAll()

    fun observeTopRecentFiles(limit: Int = HOME_WIDGET_LIMIT): Flow<List<RecentFileEntity>> =
        dao.observeTop(limit)

    suspend fun getRecentFilesSnapshot(): List<RecentFileEntity> = withContext(Dispatchers.IO) {
        dao.getAllSnapshot()
    }

    suspend fun getTopRecentFilesSnapshot(limit: Int = HOME_WIDGET_LIMIT): List<RecentFileEntity> =
        withContext(Dispatchers.IO) {
            dao.getTopSnapshot(limit)
        }

    /**
     * Records a newly created, added, downloaded, or extracted item.
     * STRICT RULES:
     * - Never records ACTION_OPENED or plain modifications as new items.
     * - Never adds items already present in the baseline or already tracked (deduplicates by normalizedPath & stableKey).
     * - Preserves original reliable timestamp when provided; never invents fake dates (uses 0L when unavailable).
     */
    suspend fun recordDetectedItem(
        entity: RecentFileEntity,
        ignoreBaselineCheck: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        if (entity.actionType == RecentFileEntity.ACTION_OPENED) return@withContext false
        if (entity.actionType == RecentFileEntity.ACTION_MODIFIED) {
            // Modifications never create a new recent item; update metadata if already tracked.
            val existing = dao.getByNormalizedPath(entity.normalizedPath)
                ?: entity.stableKey.takeIf { it.isNotBlank() }?.let { dao.getByStableKey(it) }
            if (existing != null) {
                dao.updateMetadataOnly(
                    normalizedPath = existing.normalizedPath,
                    sizeBytes = entity.sizeBytes,
                    modifiedTime = entity.modifiedTime,
                    fileExists = entity.fileExists,
                    contentUriString = entity.contentUriString
                )
            }
            return@withContext false
        }
        if (entity.path.isBlank() || isTempFileName(entity.name)) return@withContext false

        // Deduplicate against existing tracked history by path or stableKey
        val existingByPath = dao.getByNormalizedPath(entity.normalizedPath)
        if (existingByPath != null) {
            if (!existingByPath.fileExists && entity.fileExists) {
                dao.updateMetadataOnly(
                    normalizedPath = existingByPath.normalizedPath,
                    sizeBytes = entity.sizeBytes,
                    modifiedTime = entity.modifiedTime,
                    fileExists = true,
                    contentUriString = entity.contentUriString
                )
            }
            return@withContext false
        }
        if (entity.stableKey.isNotBlank()) {
            val existingByStable = dao.getByStableKey(entity.stableKey)
            if (existingByStable != null) {
                // Same underlying item seen via another monitoring source (e.g. FileObserver + MediaStore)
                if (!existingByStable.fileExists && entity.fileExists) {
                    dao.updateMetadataOnly(
                        normalizedPath = existingByStable.normalizedPath,
                        sizeBytes = entity.sizeBytes,
                        modifiedTime = entity.modifiedTime,
                        fileExists = true,
                        contentUriString = entity.contentUriString
                    )
                }
                return@withContext false
            }
        }

        // Never treat pre-existing baseline items as newly added
        if (!ignoreBaselineCheck) {
            val baselineHit = baselineDao.getByNormalizedPath(entity.normalizedPath)
                ?: entity.stableKey.takeIf { it.isNotBlank() }?.let { baselineDao.getByStableId(it) }
            if (baselineHit != null) {
                baselineDao.updateBaselineMetadata(
                    normalizedPath = baselineHit.normalizedPath,
                    sizeBytes = entity.sizeBytes,
                    modifiedMs = entity.modifiedTime
                )
                return@withContext false
            }
        }

        val inserted = dao.insertIfAbsent(entity)
        if (inserted != -1L) {
            val kind = when {
                entity.isApplication -> RecentBaselineEntity.KIND_APP
                entity.isDirectory -> RecentBaselineEntity.KIND_FOLDER
                entity.path.startsWith("content://") -> RecentBaselineEntity.KIND_SAF
                else -> RecentBaselineEntity.KIND_FILE
            }
            baselineDao.insertBaselineEntryIgnore(
                RecentBaselineEntity(
                    normalizedPath = entity.normalizedPath,
                    itemKind = kind,
                    lastKnownSize = entity.sizeBytes,
                    lastKnownModifiedMs = entity.modifiedTime,
                    stableId = entity.stableKey,
                    recordedAtMs = entity.detectedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
                )
            )
            true
        } else {
            false
        }
    }

    /**
     * Kept for call-site compatibility.
     * IMPORTANT: Opening/viewing a file (ACTION_OPENED) is intentionally a NO-OP because Recent Files
     * tracks newly created and added items — NOT opened items.
     */
    suspend fun recordAccess(
        item: FileItem,
        actionType: String = RecentFileEntity.ACTION_OPENED,
        accessedAtMillis: Long = 0L
    ) {
        if (actionType == RecentFileEntity.ACTION_OPENED || actionType == RecentFileEntity.ACTION_MODIFIED) {
            return
        }
        if (item.path.isBlank()) return
        val reliableTs = when {
            accessedAtMillis > 0L -> accessedAtMillis
            item.modifiedTime > 0L -> item.modifiedTime
            else -> 0L
        }
        recordDetectedItem(
            RecentFileEntity.fromFileItem(
                item = item,
                actionType = if (item.isDirectory && actionType == RecentFileEntity.ACTION_ADDED) {
                    RecentFileEntity.ACTION_FOLDER_CREATED
                } else {
                    actionType
                },
                addedTime = reliableTs,
                detectedAtMs = System.currentTimeMillis(),
                hasReliableTimestamp = reliableTs > 0L,
                sourceMethod = RecentFileEntity.SOURCE_LINKUP_ACTION
            ),
            ignoreBaselineCheck = true
        )
    }

    suspend fun recordLocalFile(
        file: File,
        source: StorageSource = StorageSource.LOCAL,
        actionType: String = RecentFileEntity.ACTION_CREATED,
        addedTimeMillis: Long = 0L
    ) {
        if (actionType == RecentFileEntity.ACTION_OPENED) return
        if (!file.exists()) return
        val isDir = file.isDirectory
        if (isTempFileName(file.name)) return

        val ext = if (isDir) "" else file.extension.lowercase(Locale.US)
        val mime = if (isDir) {
            "vnd.android.document/directory"
        } else {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
        val fileModMs = file.lastModified().takeIf { it > 0L } ?: 0L
        val reliableAddedMs = when {
            addedTimeMillis > 0L -> addedTimeMillis
            fileModMs > 0L -> fileModMs
            else -> System.currentTimeMillis()
        }
        val item = FileItem(
            id = "local_${file.absolutePath.hashCode()}",
            name = file.name,
            path = file.absolutePath,
            sizeBytes = if (isDir) 0L else file.length(),
            modifiedTime = fileModMs,
            isDirectory = isDir,
            extension = ext,
            category = if (isDir) {
                FileCategory.OTHER
            } else {
                StorageScannerEngine.determineCategory(ext, mime, file.absolutePath, false)
            },
            source = source,
            mimeType = mime,
            parentDirectory = file.parent.orEmpty(),
            isHidden = file.isHidden || file.name.startsWith(".")
        )
        val resolvedAction = when {
            isDir -> RecentFileEntity.ACTION_FOLDER_CREATED
            actionType == RecentFileEntity.ACTION_MODIFIED -> RecentFileEntity.ACTION_MODIFIED
            else -> actionType
        }
        val entity = RecentFileEntity.fromFileItem(
            item = item,
            actionType = resolvedAction,
            addedTime = reliableAddedMs,
            detectedAtMs = System.currentTimeMillis(),
            hasReliableTimestamp = reliableAddedMs > 0L,
            sourceMethod = RecentFileEntity.SOURCE_LINKUP_ACTION,
            fileExists = true,
            isExternalStorage = source == StorageSource.SD_CARD || source == StorageSource.USB
        )
        recordDetectedItem(
            entity = entity,
            ignoreBaselineCheck = resolvedAction == RecentFileEntity.ACTION_CREATED ||
                resolvedAction == RecentFileEntity.ACTION_DOWNLOADED ||
                resolvedAction == RecentFileEntity.ACTION_EXTRACTED ||
                resolvedAction == RecentFileEntity.ACTION_FOLDER_CREATED
        )
    }

    suspend fun recordCreatedFolder(
        folder: File,
        source: StorageSource = StorageSource.LOCAL
    ) {
        recordLocalFile(
            file = folder,
            source = source,
            actionType = RecentFileEntity.ACTION_FOLDER_CREATED,
            addedTimeMillis = folder.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
        )
    }

    /**
     * Previously seeded old files into recent_files on first launch.
     * NOW: Never adds old existing files into recent_files! Only populates the baseline if missing.
     */
    suspend fun seedFromIndexedFilesIfEmpty(indexedFiles: List<FileItem>, maxCount: Int = 0) {
        // Intentionally does NOT insert old files into recent_files history.
        // Baseline establishment is handled by RecentItemsTracker.
        if (indexedFiles.isEmpty()) return
        withContext(Dispatchers.IO) {
            val state = baselineDao.getState()
            if (state?.baselineEstablished == true) return@withContext
            val now = System.currentTimeMillis()
            val entries = indexedFiles.mapNotNull { item ->
                if (item.path.isBlank()) return@mapNotNull null
                val norm = RecentFileEntity.normalizeKeyForPath(item.path)
                RecentBaselineEntity(
                    normalizedPath = norm,
                    itemKind = if (item.isDirectory) RecentBaselineEntity.KIND_FOLDER else RecentBaselineEntity.KIND_FILE,
                    lastKnownSize = item.sizeBytes,
                    lastKnownModifiedMs = item.modifiedTime,
                    stableId = "path:$norm",
                    recordedAtMs = now
                )
            }
            entries.chunked(500).forEach { chunk ->
                baselineDao.upsertBaselineEntries(chunk)
            }
        }
    }

    /**
     * Updates an existing history entry's path/name/location when moved or renamed,
     * WITHOUT removing the entry or changing its original addedTime / detectedAtMs!
     */
    suspend fun onRenamedOrMoved(oldPath: String, newItem: FileItem) {
        if (oldPath.isBlank() || newItem.path.isBlank()) return
        withContext(Dispatchers.IO) {
            val oldNorm = RecentFileEntity.normalizeKeyForPath(oldPath)
            val newNorm = RecentFileEntity.normalizeKeyForPath(newItem.path)

            // Update baseline entry so the moved/renamed file isn't treated as brand new
            val oldBaseline = baselineDao.getByNormalizedPath(oldNorm)
            if (oldBaseline != null) {
                if (oldNorm != newNorm) {
                    baselineDao.deleteByNormalizedPath(oldNorm)
                }
                baselineDao.insertBaselineEntryIgnore(
                    oldBaseline.copy(
                        normalizedPath = newNorm,
                        lastKnownSize = newItem.sizeBytes,
                        lastKnownModifiedMs = newItem.modifiedTime,
                        stableId = if (oldBaseline.stableId.startsWith("path:")) "path:$newNorm" else oldBaseline.stableId
                    )
                )
            } else {
                baselineDao.insertBaselineEntryIgnore(
                    RecentBaselineEntity(
                        normalizedPath = newNorm,
                        itemKind = if (newItem.isDirectory) RecentBaselineEntity.KIND_FOLDER else RecentBaselineEntity.KIND_FILE,
                        lastKnownSize = newItem.sizeBytes,
                        lastKnownModifiedMs = newItem.modifiedTime,
                        stableId = "path:$newNorm",
                        recordedAtMs = System.currentTimeMillis()
                    )
                )
            }

            // Preserve original addedTime & detectedAtMs in recent_files if tracked
            val existing = dao.getByNormalizedPath(oldNorm)
            if (existing != null) {
                val updated = existing.copy(
                    normalizedPath = newNorm,
                    id = newItem.id.ifBlank { existing.id },
                    name = newItem.name,
                    path = newItem.path,
                    parentDirectory = newItem.parentDirectory.ifBlank { File(newItem.path).parent.orEmpty() },
                    sizeBytes = newItem.sizeBytes.coerceAtLeast(existing.sizeBytes),
                    modifiedTime = newItem.modifiedTime.takeIf { it > 0L } ?: existing.modifiedTime,
                    extension = newItem.extension.lowercase(Locale.US),
                    categoryName = if (newItem.isDirectory) FileCategory.OTHER.name else newItem.category.name,
                    sourceName = newItem.source.name,
                    mimeType = newItem.mimeType.ifBlank { existing.mimeType },
                    contentUriString = newItem.contentUriString ?: existing.contentUriString,
                    isHidden = newItem.isHidden,
                    isDirectory = newItem.isDirectory,
                    fileExists = true
                )
                if (oldNorm != newNorm) {
                    dao.deleteByNormalizedPath(oldNorm)
                }
                dao.upsert(updated)
            }

            // Also update any child entries if a tracked folder was moved/renamed
            if (newItem.isDirectory && oldNorm != newNorm) {
                val oldPrefix = oldPath.trimEnd('/') + "/"
                val all = dao.getAllSnapshot()
                for (child in all) {
                    if (child.path.startsWith(oldPrefix)) {
                        val rel = child.path.removePrefix(oldPrefix)
                        val newChildPath = newItem.path.trimEnd('/') + "/" + rel
                        val newChildNorm = RecentFileEntity.normalizeKeyForPath(newChildPath)
                        val newParent = File(newChildPath).parent.orEmpty()
                        dao.deleteByNormalizedPath(child.normalizedPath)
                        dao.upsert(
                            child.copy(
                                normalizedPath = newChildNorm,
                                path = newChildPath,
                                parentDirectory = newParent,
                                fileExists = File(newChildPath).exists()
                            )
                        )
                    }
                }
            }
        }
    }

    /**
     * Marks history entries as missing/unavailable instead of erasing permanent history.
     */
    suspend fun onDeleted(path: String) {
        if (path.isBlank()) return
        withContext(Dispatchers.IO) {
            val norm = RecentFileEntity.normalizeKeyForPath(path)
            val prefix = path.trimEnd('/') + "/"
            dao.markMissingByPathOrPrefix(path, norm, prefix)
        }
    }

    /**
     * Explicitly removes specific records from tracking history (without touching files on disk).
     */
    suspend fun deleteHistoryEntries(normalizedPaths: List<String>) {
        if (normalizedPaths.isEmpty()) return
        withContext(Dispatchers.IO) {
            normalizedPaths.chunked(200).forEach { chunk ->
                dao.deleteByNormalizedPaths(chunk)
            }
        }
    }

    /**
     * Clears tracking history records while preserving the baseline snapshot so old existing files
     * are NOT re-added as new items after clearing.
     */
    suspend fun clearAll() {
        withContext(Dispatchers.IO) {
            dao.clearAll()
        }
    }

    suspend fun removeLegacyOpenedEntries() {
        withContext(Dispatchers.IO) {
            dao.deleteLegacyOpenedEntries()
        }
    }

    companion object {
        const val HOME_WIDGET_LIMIT = 10

        @Volatile
        private var INSTANCE: RecentFilesRepository? = null
        @Volatile
        private var instanceDbRef: AppDatabase? = null

        fun getInstance(context: Context): RecentFilesRepository {
            val db = AppDatabase.getDatabase(context.applicationContext)
            val existing = INSTANCE
            if (existing != null && instanceDbRef === db) return existing
            return synchronized(this) {
                val cur = INSTANCE
                if (cur != null && instanceDbRef === db) return@synchronized cur
                RecentFilesRepository(
                    dao = db.recentFileDao(),
                    baselineDao = db.recentBaselineDao()
                ).also {
                    INSTANCE = it
                    instanceDbRef = db
                }
            }
        }

        fun resetInstanceForTesting() {
            synchronized(this) {
                INSTANCE = null
                instanceDbRef = null
            }
        }

        fun isTempFileName(name: String): Boolean {
            val lower = name.lowercase(Locale.US)
            return lower.isBlank() ||
                lower == ".nomedia" ||
                lower.startsWith(".pending-") ||
                lower.startsWith(".trashed-") ||
                lower.endsWith(".tmp") ||
                lower.endsWith(".part") ||
                lower.endsWith(".crdownload") ||
                lower.endsWith(".partial")
        }

        fun matchesRecentFilter(entity: RecentFileEntity, filter: RecentFilesFilter): Boolean {
            if (filter == RecentFilesFilter.ALL) return true
            if (entity.isApplication) return filter == RecentFilesFilter.APPLICATIONS
            if (entity.isDirectory) return filter == RecentFilesFilter.FOLDERS
            return matchesRecentFilter(entity.toFileItem(), filter)
        }

        fun matchesRecentFilter(item: FileItem, filter: RecentFilesFilter): Boolean {
            val ext = item.extension.lowercase(Locale.US).ifBlank { item.name.substringAfterLast('.', "").lowercase(Locale.US) }
            val isFolder = item.isDirectory
            val isApp = item.category == FileCategory.APK || item.category == FileCategory.APPLICATIONS || ext in APP_EXTS
            val isImage = !isFolder && (item.category == FileCategory.IMAGES || ext in IMAGE_EXTS)
            val isVideo = !isFolder && (item.category == FileCategory.VIDEOS || ext in VIDEO_EXTS)
            val isMusic = !isFolder && (item.category == FileCategory.AUDIO || ext in AUDIO_EXTS)
            val isDoc = !isFolder && (
                item.category == FileCategory.DOCUMENTS ||
                    item.category == FileCategory.PDF ||
                    item.category == FileCategory.NOTES ||
                    ext in DOC_EXTS ||
                    ext == "pdf"
                )
            return when (filter) {
                RecentFilesFilter.ALL -> true
                RecentFilesFilter.IMAGES -> isImage
                RecentFilesFilter.VIDEOS -> isVideo
                RecentFilesFilter.MUSIC -> isMusic
                RecentFilesFilter.DOCUMENTS -> isDoc
                RecentFilesFilter.FILES -> !isFolder && !isApp && !isImage && !isVideo && !isMusic && !isDoc
                RecentFilesFilter.FOLDERS -> isFolder
                RecentFilesFilter.APPLICATIONS -> isApp
            }
        }

        fun dateGroupFor(
            entity: RecentFileEntity,
            nowMillis: Long = System.currentTimeMillis()
        ): RecentDateGroup {
            val ts = entity.displayTimestampMillis ?: return RecentDateGroup.UNKNOWN_DATE
            return dateGroupForTimestamp(ts, nowMillis)
        }

        fun dateGroupForTimestamp(
            timestampMillis: Long,
            nowMillis: Long = System.currentTimeMillis()
        ): RecentDateGroup {
            if (timestampMillis <= 0L) return RecentDateGroup.UNKNOWN_DATE
            val startOfToday = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val todayStartMs = startOfToday.timeInMillis
            val yesterdayStartMs = (startOfToday.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, -1)
            }.timeInMillis
            val weekStartMs = (startOfToday.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, -6)
            }.timeInMillis

            return when {
                timestampMillis >= todayStartMs -> RecentDateGroup.TODAY
                timestampMillis >= yesterdayStartMs -> RecentDateGroup.YESTERDAY
                timestampMillis >= weekStartMs -> RecentDateGroup.EARLIER_THIS_WEEK
                else -> RecentDateGroup.OLDER
            }
        }

        private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "svg", "avif")
        private val VIDEO_EXTS = setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v", "ts")
        private val AUDIO_EXTS = setOf("mp3", "aac", "wav", "flac", "ogg", "m4a", "opus", "wma", "amr")
        private val DOC_EXTS = setOf("pdf", "doc", "docx", "txt", "md", "rtf", "odt", "xls", "xlsx", "csv", "ppt", "pptx", "epub", "ods", "odp")
        private val APP_EXTS = setOf("apk", "apks", "xapk", "aab")
    }
}

enum class RecentDateGroup {
    TODAY,
    YESTERDAY,
    EARLIER_THIS_WEEK,
    OLDER,
    UNKNOWN_DATE
}

enum class RecentFilesFilter {
    ALL,
    IMAGES,
    VIDEOS,
    MUSIC,
    DOCUMENTS,
    FILES,
    FOLDERS,
    APPLICATIONS
}

enum class RecentFilesSort {
    NEWEST_ADDED,
    NAME,
    SIZE,
    FILE_TYPE
}
