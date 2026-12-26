package com.example.data.local

import android.content.ComponentCallbacks2
import android.content.Context
import android.provider.MediaStore
import com.example.MemoryTrimRegistry
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import com.example.util.DevicePerformanceManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Cached directory snapshot enabling incremental filesystem traversal:
 * when a directory's mtime and direct child count have not changed, the scanner
 * skips re-statting and re-classifying its direct entries and reuses cached items.
 */
data class CachedDirectorySnapshot(
    val canonicalPath: String,
    val lastModified: Long,
    val childCount: Int,
    val files: List<FileItem>,
    val subDirPaths: List<String>,
    val verifiedAtMs: Long
)

data class UnifiedIndexSnapshot(
    val allItems: List<FileItem> = emptyList(),
    val recentFiles: List<FileItem> = emptyList(),
    val images: List<FileItem> = emptyList(),
    val videos: List<FileItem> = emptyList(),
    val audio: List<FileItem> = emptyList(),
    val documents: List<FileItem> = emptyList(),
    val pdfs: List<FileItem> = emptyList(),
    val lastUpdatedMs: Long = 0L,
    val lastScanDurationMs: Long = 0L,
    val skippedUnchangedDirs: Int = 0,
    val scannedDirs: Int = 0
)

/**
 * Single shared file-reading, incremental scanning, and metadata caching engine
 * used across Home/Quick Access, Gallery, Music, Videos/Shorts/Films, Documents/PDF,
 * Recent Files, Favorites, Search, and Local Storage & SD Card.
 *
 * Guarantees:
 * - Single-flight coalescing so concurrent callers share one scan instead of duplicating I/O.
 * - Directory-level incremental caching so unchanged folders are skipped cleanly.
 * - Safe pruning of noisy system/cache directories without hiding user media.
 * - Automatic memory trimming via MemoryTrimRegistry with zero listener leaks (singleton).
 */
class UnifiedFileEngine private constructor(context: Context) {

    private val appContext = context.applicationContext ?: context
    val scannerEngine = StorageScannerEngine(appContext)

    private val dirCache = ConcurrentHashMap<String, CachedDirectorySnapshot>(256)
    private val dirReadableCache = ConcurrentHashMap<String, Boolean>(128)
    private val scanMutex = Mutex()

    @Volatile
    private var activeScanDeferred: Deferred<ScannedStorageResult>? = null

    @Volatile
    private var lastMediaStoreWatermark: String = ""

    @Volatile
    private var lastScanCompletedAtMs: Long = 0L

    private val _snapshot = MutableStateFlow(UnifiedIndexSnapshot())
    val snapshot: StateFlow<UnifiedIndexSnapshot> = _snapshot.asStateFlow()

    init {
        MemoryTrimRegistry.register { level ->
            when {
                level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                    dirCache.clear()
                    dirReadableCache.clear()
                    val cur = _snapshot.value
                    if (cur.allItems.size > 500) {
                        _snapshot.value = UnifiedIndexSnapshot(
                            lastUpdatedMs = cur.lastUpdatedMs,
                            lastScanDurationMs = cur.lastScanDurationMs
                        )
                    }
                }
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                    trimDirCacheToLimit(maxEntries = 128)
                    dirReadableCache.clear()
                }
            }
        }
    }

    private fun maxDirCacheEntries(): Int {
        val profile = DevicePerformanceManager.getProfile(appContext)
        return when (profile.tier) {
            com.example.util.DevicePerformanceTier.LOW_END -> 250
            com.example.util.DevicePerformanceTier.BALANCED -> 600
            com.example.util.DevicePerformanceTier.HIGH_END -> 1500
        }
    }

    private fun trimDirCacheToLimit(maxEntries: Int = maxDirCacheEntries()) {
        if (dirCache.size <= maxEntries) return
        val entriesToDrop = dirCache.entries
            .sortedBy { it.value.verifiedAtMs }
            .take((dirCache.size - maxEntries).coerceAtLeast(0))
        for (entry in entriesToDrop) {
            dirCache.remove(entry.key)
        }
    }

    fun getCachedDirectory(canonicalDirPath: String): CachedDirectorySnapshot? {
        return dirCache[canonicalDirPath]
    }

    fun putCachedDirectory(snapshot: CachedDirectorySnapshot) {
        if (dirCache.size >= maxDirCacheEntries()) {
            trimDirCacheToLimit((maxDirCacheEntries() * 3) / 4)
        }
        dirCache[snapshot.canonicalPath] = snapshot
    }

    fun invalidateDirectory(pathOrDir: String) {
        val key = StorageScannerEngine.normalizePathKey(
            StorageScannerEngine.safeCanonicalPath(File(pathOrDir))
        )
        dirCache.remove(key)
        dirReadableCache.remove(key)
        val parent = File(pathOrDir).parent
        if (!parent.isNullOrBlank()) {
            val parentKey = StorageScannerEngine.normalizePathKey(
                StorageScannerEngine.safeCanonicalPath(File(parent))
            )
            dirCache.remove(parentKey)
            dirReadableCache.remove(parentKey)
        }
    }

    fun clearDirectoryCache() {
        dirCache.clear()
        dirReadableCache.clear()
    }

    fun getDirCacheSize(): Int = dirCache.size

    fun isParentDirectoryReadableCached(filePath: String): Boolean {
        val parentPath = filePath.substringBeforeLast('/', "")
        if (parentPath.isBlank()) return false
        dirReadableCache[parentPath]?.let { return it }
        val readable = try {
            File(parentPath).canRead()
        } catch (_: Throwable) {
            false
        }
        if (dirReadableCache.size > 512) dirReadableCache.clear()
        dirReadableCache[parentPath] = readable
        return readable
    }

    /**
     * Scoped-storage safe MediaStore watermark using standard sort order (no SQLite aggregates
     * that throw IllegalArgumentException on Android 11+ ContentResolver).
     */
    fun readMediaStoreWatermark(): String {
        return try {
            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DATE_MODIFIED
            )
            val collection = MediaStore.Files.getContentUri("external")
            val cursor = appContext.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            ) ?: return ""
            cursor.use { c ->
                val count = c.count
                if (count > 0 && c.moveToFirst()) {
                    val topId = c.getLong(0)
                    val topMod = c.getLong(1)
                    "$count:$topId:$topMod"
                } else {
                    "0:0:0"
                }
            }
        } catch (_: Throwable) {
            ""
        }
    }

    fun getLastMediaStoreWatermark(): String = lastMediaStoreWatermark

    fun getLastScanCompletedAtMs(): Long = lastScanCompletedAtMs

    fun markScanCompleted(
        items: List<FileItem>,
        watermark: String,
        durationMs: Long,
        skippedDirs: Int,
        scannedDirs: Int
    ) {
        lastScanCompletedAtMs = System.currentTimeMillis()
        if (watermark.isNotEmpty()) {
            lastMediaStoreWatermark = watermark
        }
        publishSnapshot(items, durationMs, skippedDirs, scannedDirs)
    }

    fun publishSnapshot(
        items: List<FileItem>,
        durationMs: Long = 0L,
        skippedDirs: Int = 0,
        scannedDirs: Int = 0
    ) {
        val images = ArrayList<FileItem>()
        val videos = ArrayList<FileItem>()
        val audio = ArrayList<FileItem>()
        val pdfs = ArrayList<FileItem>()
        val documents = ArrayList<FileItem>()
        val filesOnly = ArrayList<FileItem>(items.size)

        for (item in items) {
            if (item.isDirectory) continue
            filesOnly.add(item)
            when (item.category) {
                FileCategory.IMAGES -> images.add(item)
                FileCategory.VIDEOS -> videos.add(item)
                FileCategory.AUDIO -> audio.add(item)
                FileCategory.PDF -> {
                    pdfs.add(item)
                    documents.add(item)
                }
                FileCategory.DOCUMENTS -> documents.add(item)
                else -> Unit
            }
        }

        val recent = filesOnly
            .asSequence()
            .filter { !it.isHidden }
            .sortedByDescending { it.modifiedTime }
            .take(120)
            .toList()

        _snapshot.value = UnifiedIndexSnapshot(
            allItems = items,
            recentFiles = recent,
            images = images,
            videos = videos,
            audio = audio,
            documents = documents,
            pdfs = pdfs,
            lastUpdatedMs = System.currentTimeMillis(),
            lastScanDurationMs = durationMs,
            skippedUnchangedDirs = skippedDirs,
            scannedDirs = scannedDirs
        )
    }

    fun notifyItemUpserted(item: FileItem) {
        invalidateDirectory(item.path)
        val cur = _snapshot.value
        if (cur.allItems.isEmpty()) return
        val key = StorageScannerEngine.normalizePathKey(item.path)
        val updated = cur.allItems.filterNot {
            StorageScannerEngine.normalizePathKey(it.path) == key
        } + item
        publishSnapshot(updated, cur.lastScanDurationMs, cur.skippedUnchangedDirs, cur.scannedDirs)
    }

    fun notifyItemDeleted(path: String) {
        invalidateDirectory(path)
        val key = StorageScannerEngine.normalizePathKey(path)
        val prefix = "$key/"
        val cur = _snapshot.value
        if (cur.allItems.isEmpty()) return
        val updated = cur.allItems.filterNot {
            val k = StorageScannerEngine.normalizePathKey(it.path)
            k == key || k.startsWith(prefix)
        }
        publishSnapshot(updated, cur.lastScanDurationMs, cur.skippedUnchangedDirs, cur.scannedDirs)
    }

    fun notifyItemRenamedOrMoved(oldPath: String, newItem: FileItem) {
        invalidateDirectory(oldPath)
        invalidateDirectory(newItem.path)
        val oldKey = StorageScannerEngine.normalizePathKey(oldPath)
        val oldPrefix = "$oldKey/"
        val newKey = StorageScannerEngine.normalizePathKey(newItem.path)
        val cur = _snapshot.value
        if (cur.allItems.isEmpty()) return
        val updated = cur.allItems.filterNot {
            val k = StorageScannerEngine.normalizePathKey(it.path)
            k == oldKey || k.startsWith(oldPrefix) || k == newKey
        } + newItem
        publishSnapshot(updated, cur.lastScanDurationMs, cur.skippedUnchangedDirs, cur.scannedDirs)
    }

    /**
     * Runs [block] using single-flight coalescing so simultaneous scan triggers
     * share a single active I/O operation instead of launching duplicate walks.
     */
    suspend fun runCoalescedScan(
        force: Boolean,
        block: suspend () -> ScannedStorageResult
    ): ScannedStorageResult = coroutineScope {
        val existing = if (!force) {
            scanMutex.withLock {
                activeScanDeferred?.takeIf { it.isActive }
            }
        } else {
            null
        }
        if (existing != null) {
            return@coroutineScope existing.await()
        }

        val deferred = scanMutex.withLock {
            if (!force) {
                activeScanDeferred?.takeIf { it.isActive }?.let { return@withLock it }
            }
            async(Dispatchers.IO) {
                block()
            }.also { activeScanDeferred = it }
        }
        try {
            deferred.await()
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            scanMutex.withLock {
                if (activeScanDeferred === deferred) {
                    activeScanDeferred = null
                }
            }
        }
    }

    suspend fun getSnapshotPaged(
        category: FileCategory? = null,
        offset: Int = 0,
        limit: Int = 100
    ): List<FileItem> = withContext(Dispatchers.Default) {
        val snap = _snapshot.value
        val source = when (category) {
            null, FileCategory.ALL -> snap.allItems
            FileCategory.IMAGES -> snap.images
            FileCategory.VIDEOS -> snap.videos
            FileCategory.AUDIO -> snap.audio
            FileCategory.PDF -> snap.pdfs
            FileCategory.DOCUMENTS -> snap.documents
            else -> snap.allItems.filter { !it.isDirectory && it.category == category }
        }
        if (offset >= source.size || limit <= 0) return@withContext emptyList()
        val end = (offset + limit).coerceAtMost(source.size)
        source.subList(offset.coerceAtLeast(0), end).toList()
    }

    companion object {
        @Volatile
        private var INSTANCE: UnifiedFileEngine? = null

        fun getInstance(context: Context): UnifiedFileEngine {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: UnifiedFileEngine(context.applicationContext ?: context).also {
                    INSTANCE = it
                }
            }
        }

        private val EXCLUDED_SYSTEM_DIR_NAMES = setOf(
            ".thumbnails",
            ".thumbcache",
            ".cache",
            "lost+found",
            ".trash",
            ".trashbin",
            ".linkup_trash",
            ".linkup_hidden",
            ".android_secure",
            "recycle.bin",
            "\$recycle.bin"
        )

        /**
         * Returns true for noisy system/app-private/cache directories that should be skipped
         * during broad storage indexing while preserving WhatsApp/Telegram media & user files.
         */
        fun shouldSkipDirectoryForIndexing(dir: File, isChildOfStorageRoot: Boolean = false): Boolean {
            val name = dir.name
            if (name.isEmpty()) return false
            val lower = name.lowercase(Locale.ROOT)
            if (lower in EXCLUDED_SYSTEM_DIR_NAMES) return true

            val pathLower = dir.path.replace('\\', '/').lowercase(Locale.ROOT)
            // Skip Android/data and Android/obb (scoped/inaccessible & full of app caches),
            // while still allowing Android/media (WhatsApp, Telegram, user media).
            if (pathLower.endsWith("/android/data") || pathLower.contains("/android/data/") ||
                pathLower.endsWith("/android/obb") || pathLower.contains("/android/obb/") ||
                pathLower.endsWith("/android/sandbox") || pathLower.contains("/android/sandbox/")
            ) {
                return true
            }
            if (pathLower.contains("/.thumbnails/") || pathLower.endsWith("/.thumbnails") ||
                pathLower.contains("/cache/image_cache") ||
                pathLower.contains("/cache/video_thumbs") ||
                pathLower.contains("/cache/music_art")
            ) {
                return true
            }
            return false
        }

        /**
         * Resets singleton state for isolated unit tests.
         */
        internal fun resetForTests() {
            INSTANCE?.clearDirectoryCache()
            INSTANCE = null
        }
    }
}
