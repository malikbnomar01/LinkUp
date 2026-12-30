package com.example.data.local

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import com.example.util.StoragePermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.util.Locale

/**
 * Reliable, low-overhead incremental monitor for newly created, added, or downloaded items.
 *
 * Rules enforced:
 * - Establishes a one-time baseline of existing items so old files are NEVER reported as new.
 * - Uses MediaStore ContentObserver, FileObserver on key directories, SAF tree checks,
 *   and PackageManager app-install checks.
 * - Never continuously scans the entire phone; uses incremental MediaStore DATE_ADDED watermarks
 *   and targeted directory observers.
 * - Deduplicates items across all detection sources.
 * - Never records file opens or simple modifications as new items.
 * - Preserves reliable timestamps and never invents fake dates.
 */
class RecentItemsTracker private constructor(
    private val context: Context
) {
    private val appContext = context.applicationContext
    private val db = AppDatabase.getDatabase(appContext)
    private val recentRepo = RecentFilesRepository.getInstance(appContext)
    private val baselineDao = db.recentBaselineDao()
    private val recentDao = db.recentFileDao()
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mediaObserver: ContentObserver? = null
    private var packageReceiver: RecentItemsPackageReceiver? = null
    private val fileObservers = mutableListOf<FileObserver>()
    private var observersStarted = false

    private var pendingIncrementalJob: Job? = null
    private var lastForegroundSyncMs: Long = 0L

    private val _unmonitoredLocations = MutableStateFlow<List<String>>(emptyList())
    val unmonitoredLocations: StateFlow<List<String>> = _unmonitoredLocations.asStateFlow()

    private val _isMonitoringActive = MutableStateFlow(false)
    val isMonitoringActive: StateFlow<Boolean> = _isMonitoringActive.asStateFlow()

    @Volatile
    private var trackingEnabled: Boolean = true

    fun setTrackingEnabled(enabled: Boolean) {
        trackingEnabled = enabled
    }

    /**
     * Starts real-time observers (MediaStore, FileObserver, dynamic PackageReceiver) and
     * runs baseline setup / incremental sync asynchronously without blocking the UI thread.
     */
    fun startMonitoring() {
        scope.launch {
            runCatching {
                recentRepo.removeLegacyOpenedEntries()
                ensureBaselineEstablished()
                refreshUnmonitoredLocations()
                registerObserversIfNeeded()
                runIncrementalSync(force = false)
            }
        }
    }

    fun stopObservers() {
        synchronized(fileObservers) {
            fileObservers.forEach { runCatching { it.stopWatching() } }
            fileObservers.clear()
        }
        mediaObserver?.let { obs ->
            runCatching { appContext.contentResolver.unregisterContentObserver(obs) }
        }
        mediaObserver = null
        packageReceiver?.let { receiver ->
            runCatching { appContext.unregisterReceiver(receiver) }
        }
        packageReceiver = null
        observersStarted = false
        _isMonitoringActive.value = false
    }

    fun onAppForegrounded() {
        scope.launch {
            runCatching {
                ensureBaselineEstablished()
                refreshUnmonitoredLocations()
                registerObserversIfNeeded()
                val now = System.currentTimeMillis()
                if (now - lastForegroundSyncMs >= FOREGROUND_COOLDOWN_MS) {
                    runIncrementalSync(force = true)
                }
            }
        }
    }

    fun scheduleDebouncedIncrementalSync(delayMs: Long = 750L) {
        if (!trackingEnabled) return
        pendingIncrementalJob?.cancel()
        pendingIncrementalJob = scope.launch {
            delay(delayMs)
            runIncrementalSync(force = true)
        }
    }

    /**
     * Establishes the initial baseline of all accessible existing files, folders, SAF entries,
     * and installed apps so none of them are ever reported as newly added.
     */
    suspend fun ensureBaselineEstablished(): Boolean = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val currentState = baselineDao.getState()
            if (currentState?.baselineEstablished == true) {
                return@withLock false
            }

            val now = System.currentTimeMillis()
            val batch = ArrayList<RecentBaselineEntity>(512)
            var maxMediaDateAddedSec = now / 1000L

            suspend fun flushIfNeeded(force: Boolean = false) {
                if (batch.size >= BASELINE_BATCH_SIZE || (force && batch.isNotEmpty())) {
                    baselineDao.upsertBaselineEntries(batch.toList())
                    batch.clear()
                }
            }

            // 1. MediaStore baseline (fast cursor query)
            if (hasAnyMediaOrStoragePermission()) {
                val msMax = collectMediaStoreBaseline(now)
                if (msMax > maxMediaDateAddedSec) maxMediaDateAddedSec = msMax
            }

            // 2. Accessible internal & SD card key folders baseline (shallow + Download/Linkup recursive capped)
            val roots = getMonitoredDirectories()
            for ((dir, _) in roots) {
                if (!dir.exists() || !dir.isDirectory || !dir.canRead()) continue
                collectDirectoryBaseline(dir, maxDepth = 3, now = now, out = batch)
                flushIfNeeded(force = false)
            }
            flushIfNeeded(force = true)

            // 3. Persisted SAF document trees baseline
            val safUris = getPersistedSafTreeUris()
            for (treeUri in safUris) {
                collectSafTreeBaseline(treeUri, maxEntries = MAX_SAF_BASELINE_ENTRIES, now = now, out = batch)
                flushIfNeeded(force = false)
            }
            flushIfNeeded(force = true)

            // 4. Installed packages baseline
            collectInstalledAppsBaseline(now, batch)
            flushIfNeeded(force = true)

            baselineDao.upsertState(
                RecentTrackerStateEntity(
                    id = RecentTrackerStateEntity.SINGLETON_ID,
                    baselineEstablished = true,
                    installBaselineTimeMs = now,
                    lastMediaStoreDateAddedSec = maxMediaDateAddedSec,
                    lastFsSyncMs = now,
                    lastSafSyncMs = now,
                    lastPackageSyncMs = now,
                    unmonitoredLocationsJson = encodeStringList(_unmonitoredLocations.value)
                )
            )
            prefs.edit().putLong(KEY_BASELINE_TIME_MS, now).apply()
            true
        }
    }

    /**
     * Runs a lightweight incremental check across MediaStore, key folders, SAF trees,
     * and installed applications.
     * Returns the count of newly detected items added to Room.
     */
    suspend fun runIncrementalSync(force: Boolean = false): Int = withContext(Dispatchers.IO) {
        if (!trackingEnabled) return@withContext 0
        syncMutex.withLock {
            val state = baselineDao.getState()
            if (state == null || !state.baselineEstablished) {
                return@withLock 0
            }

            val now = System.currentTimeMillis()
            if (!force && (now - lastForegroundSyncMs) < MIN_SYNC_INTERVAL_MS) {
                return@withLock 0
            }
            lastForegroundSyncMs = now

            var addedCount = 0
            var newMediaWatermark = state.lastMediaStoreDateAddedSec

            // 1. Incremental MediaStore check (only rows with DATE_ADDED >= watermark - overlap)
            if (hasAnyMediaOrStoragePermission()) {
                val (msAdded, msMaxDate) = scanIncrementalMediaStore(
                    sinceDateAddedSec = (state.lastMediaStoreDateAddedSec - MEDIASTORE_OVERLAP_SEC).coerceAtLeast(0L),
                    detectedAtMs = now
                )
                addedCount += msAdded
                if (msMaxDate > newMediaWatermark) newMediaWatermark = msMaxDate
            }

            // 2. Incremental key directory check (catches newly created folders & non-media files)
            val monitoredDirs = getMonitoredDirectories()
            for ((dir, source) in monitoredDirs) {
                if (!dir.exists() || !dir.isDirectory || !dir.canRead()) continue
                addedCount += scanDirectoryIncremental(
                    rootDir = dir,
                    source = source,
                    maxDepth = 2,
                    detectedAtMs = now
                )
            }

            // 3. Incremental SAF tree check (SD cards / external USB granted by user)
            for (treeUri in getPersistedSafTreeUris()) {
                addedCount += scanSafTreeIncremental(
                    treeUri = treeUri,
                    maxEntries = MAX_SAF_INCREMENTAL_ENTRIES,
                    detectedAtMs = now
                )
            }

            // 4. Newly installed applications check
            addedCount += scanNewInstalledApps(detectedAtMs = now)

            // 5. Reconcile fileExists flags lightly for the newest 100 entries (never deletes history!)
            reconcileRecentExistence(limit = 100)

            val unmonitored = computeUnmonitoredLocations()
            _unmonitoredLocations.value = unmonitored

            baselineDao.upsertState(
                state.copy(
                    lastMediaStoreDateAddedSec = newMediaWatermark,
                    lastFsSyncMs = now,
                    lastSafSyncMs = now,
                    lastPackageSyncMs = now,
                    unmonitoredLocationsJson = encodeStringList(unmonitored)
                )
            )

            addedCount
        }
    }

    /**
     * Handles an ACTION_PACKAGE_ADDED broadcast for a newly installed app.
     */
    suspend fun onPackageInstalled(packageName: String) = withContext(Dispatchers.IO) {
        if (!trackingEnabled || packageName.isBlank()) return@withContext
        if (packageName == appContext.packageName) return@withContext
        val state = baselineDao.getState()
        if (state?.baselineEstablished != true) return@withContext

        recordSingleInstalledPackage(packageName, detectedAtMs = System.currentTimeMillis())
    }

    /**
     * Handles an immediate filesystem event from FileObserver.
     */
    private fun handleFileObserverEvent(parentDir: File, source: StorageSource, relativePath: String?, event: Int) {
        if (!trackingEnabled || relativePath.isNullOrBlank()) return
        val name = File(relativePath).name
        if (RecentFilesRepository.isTempFileName(name)) return

        val target = File(parentDir, relativePath)
        val masked = event and FileObserver.ALL_EVENTS
        scope.launch {
            runCatching {
                when (masked) {
                    FileObserver.CREATE, FileObserver.MOVED_TO -> {
                        if (!target.exists()) return@runCatching
                        if (target.isDirectory) {
                            recordDetectedLocalEntry(
                                file = target,
                                source = source,
                                actionType = RecentFileEntity.ACTION_FOLDER_CREATED,
                                sourceMethod = RecentFileEntity.SOURCE_FILE_OBSERVER,
                                detectedAtMs = System.currentTimeMillis()
                            )
                        } else {
                            // Small delay lets short writes flush size properly
                            delay(250L)
                            if (target.exists() && target.isFile) {
                                val action = if (StorageScannerEngine.isInDownloadsFolder(target.absolutePath)) {
                                    RecentFileEntity.ACTION_DOWNLOADED
                                } else {
                                    RecentFileEntity.ACTION_ADDED
                                }
                                recordDetectedLocalEntry(
                                    file = target,
                                    source = source,
                                    actionType = action,
                                    sourceMethod = RecentFileEntity.SOURCE_FILE_OBSERVER,
                                    detectedAtMs = System.currentTimeMillis()
                                )
                            }
                        }
                    }
                    FileObserver.DELETE, FileObserver.MOVED_FROM -> {
                        recentRepo.onDeleted(target.absolutePath)
                    }
                }
            }
        }
    }

    private suspend fun recordDetectedLocalEntry(
        file: File,
        source: StorageSource,
        actionType: String,
        sourceMethod: String,
        detectedAtMs: Long,
        contentUriString: String? = null,
        stableKey: String = ""
    ): Boolean {
        val isDir = file.isDirectory
        val ext = if (isDir) "" else file.extension.lowercase(Locale.US)
        val mime = if (isDir) {
            "vnd.android.document/directory"
        } else {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
        val fileModMs = file.lastModified().takeIf { it > 0L } ?: 0L
        val reliableAddedMs = fileModMs // Never invent a timestamp if OS returns 0L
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
            contentUriString = contentUriString,
            parentDirectory = file.parent.orEmpty(),
            isHidden = file.isHidden || file.name.startsWith(".")
        )
        return recentRepo.recordDetectedItem(
            RecentFileEntity.fromFileItem(
                item = item,
                actionType = if (isDir) RecentFileEntity.ACTION_FOLDER_CREATED else actionType,
                addedTime = reliableAddedMs,
                detectedAtMs = detectedAtMs,
                hasReliableTimestamp = reliableAddedMs > 0L,
                sourceMethod = sourceMethod,
                fileExists = true,
                isExternalStorage = source == StorageSource.SD_CARD || source == StorageSource.USB,
                stableKey = stableKey
            ),
            ignoreBaselineCheck = false
        )
    }

    private suspend fun collectMediaStoreBaseline(now: Long): Long {
        var maxDateAddedSec = 0L
        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.DISPLAY_NAME
        )
        val batch = ArrayList<RecentBaselineEntity>(BASELINE_BATCH_SIZE)
        runCatching {
            appContext.contentResolver.query(collection, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
                val dataIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val addedIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_ADDED)
                val modIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else -1L
                    val rawPath = if (dataIdx >= 0) cursor.getString(dataIdx) else null
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                    val addedSec = if (addedIdx >= 0) cursor.getLong(addedIdx).coerceAtLeast(0L) else 0L
                    val modSec = if (modIdx >= 0) cursor.getLong(modIdx).coerceAtLeast(0L) else 0L
                    if (addedSec > maxDateAddedSec) maxDateAddedSec = addedSec
                    val norm = if (!rawPath.isNullOrBlank()) {
                        RecentFileEntity.normalizeKeyForPath(rawPath)
                    } else if (id >= 0L) {
                        "ms://$id"
                    } else {
                        continue
                    }
                    batch.add(
                        RecentBaselineEntity(
                            normalizedPath = norm,
                            itemKind = RecentBaselineEntity.KIND_FILE,
                            lastKnownSize = size,
                            lastKnownModifiedMs = modSec * 1000L,
                            stableId = if (id >= 0L) "ms:$id" else "path:$norm",
                            recordedAtMs = now
                        )
                    )
                    if (batch.size >= BASELINE_BATCH_SIZE) {
                        baselineDao.upsertBaselineEntries(batch.toList())
                        batch.clear()
                    }
                }
            }
        }
        if (batch.isNotEmpty()) {
            baselineDao.upsertBaselineEntries(batch.toList())
        }
        return maxDateAddedSec
    }

    private suspend fun scanIncrementalMediaStore(
        sinceDateAddedSec: Long,
        detectedAtMs: Long
    ): Pair<Int, Long> {
        var added = 0
        var maxDateAddedSec = sinceDateAddedSec
        val collection = MediaStore.Files.getContentUri("external")
        val projection = buildList {
            add(MediaStore.Files.FileColumns._ID)
            add(MediaStore.Files.FileColumns.DISPLAY_NAME)
            add(MediaStore.Files.FileColumns.DATA)
            add(MediaStore.Files.FileColumns.SIZE)
            add(MediaStore.Files.FileColumns.MIME_TYPE)
            add(MediaStore.Files.FileColumns.DATE_ADDED)
            add(MediaStore.Files.FileColumns.DATE_MODIFIED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.IS_PENDING)
                add(MediaStore.MediaColumns.RELATIVE_PATH)
            }
        }.toTypedArray()

        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.Files.FileColumns.DATE_ADDED} >= ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0"
        } else {
            "${MediaStore.Files.FileColumns.DATE_ADDED} >= ?"
        }
        val args = arrayOf(sinceDateAddedSec.toString())
        val sortOrder = "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"

        runCatching {
            appContext.contentResolver.query(collection, projection, selection, args, sortOrder)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val dataIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val mimeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
                val addedIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_ADDED)
                val modIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val relIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else -1

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val addedSec = if (addedIdx >= 0) cursor.getLong(addedIdx).coerceAtLeast(0L) else 0L
                    if (addedSec > maxDateAddedSec) maxDateAddedSec = addedSec

                    val rawPath = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                    val contentUri = ContentUris.withAppendedId(collection, id).toString()
                    val displayName = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: if (rawPath.isNotBlank()) File(rawPath).name else continue
                    if (RecentFilesRepository.isTempFileName(displayName)) continue

                    val resolvedPath = rawPath.ifBlank { contentUri }
                    val fileObj = if (rawPath.isNotBlank()) File(rawPath) else null
                    val isDir = fileObj?.isDirectory == true
                    val mime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: if (isDir) "vnd.android.document/directory" else "application/octet-stream"
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                    val modSec = if (modIdx >= 0) cursor.getLong(modIdx).coerceAtLeast(0L) else 0L
                    val ext = if (isDir) "" else displayName.substringAfterLast('.', "").lowercase(Locale.US)
                    val relPath = if (relIdx >= 0) cursor.getString(relIdx).orEmpty() else ""
                    val parentDir = when {
                        rawPath.isNotBlank() -> File(rawPath).parent.orEmpty()
                        relPath.isNotBlank() -> relPath.trimEnd('/')
                        else -> ""
                    }

                    val source = detectStorageSourceForPath(resolvedPath)
                    val isDownload = StorageScannerEngine.isInDownloadsFolder(resolvedPath) ||
                        relPath.startsWith("Download", ignoreCase = true)
                    val reliableAddedMs = if (addedSec > 0L) addedSec * 1000L else 0L

                    val item = FileItem(
                        id = "ms_$id",
                        name = displayName,
                        path = resolvedPath,
                        sizeBytes = size,
                        modifiedTime = modSec * 1000L,
                        isDirectory = isDir,
                        extension = ext,
                        category = if (isDir) {
                            FileCategory.OTHER
                        } else {
                            StorageScannerEngine.determineCategory(ext, mime, resolvedPath, false)
                        },
                        source = source,
                        mimeType = mime,
                        contentUriString = contentUri,
                        parentDirectory = parentDir,
                        isHidden = displayName.startsWith(".")
                    )

                    val action = when {
                        isDir -> RecentFileEntity.ACTION_FOLDER_CREATED
                        isDownload -> RecentFileEntity.ACTION_DOWNLOADED
                        else -> RecentFileEntity.ACTION_ADDED
                    }
                    val inserted = recentRepo.recordDetectedItem(
                        RecentFileEntity.fromFileItem(
                            item = item,
                            actionType = action,
                            addedTime = reliableAddedMs,
                            detectedAtMs = detectedAtMs,
                            hasReliableTimestamp = reliableAddedMs > 0L,
                            sourceMethod = RecentFileEntity.SOURCE_MEDIA_STORE,
                            fileExists = fileObj?.exists() ?: true,
                            isExternalStorage = source == StorageSource.SD_CARD || source == StorageSource.USB,
                            stableKey = "ms:$id"
                        ),
                        ignoreBaselineCheck = false
                    )
                    if (inserted) added++
                }
            }
        }
        return added to maxDateAddedSec
    }

    private fun collectDirectoryBaseline(
        dir: File,
        maxDepth: Int,
        now: Long,
        out: MutableList<RecentBaselineEntity>,
        currentDepth: Int = 0
    ) {
        if (currentDepth > maxDepth || out.size >= MAX_FS_BASELINE_ENTRIES) return
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (child in children) {
            if (RecentFilesRepository.isTempFileName(child.name)) continue
            val norm = RecentFileEntity.normalizeKeyForPath(child.absolutePath)
            out.add(
                RecentBaselineEntity(
                    normalizedPath = norm,
                    itemKind = if (child.isDirectory) RecentBaselineEntity.KIND_FOLDER else RecentBaselineEntity.KIND_FILE,
                    lastKnownSize = if (child.isDirectory) 0L else child.length(),
                    lastKnownModifiedMs = child.lastModified().coerceAtLeast(0L),
                    stableId = "path:$norm",
                    recordedAtMs = now
                )
            )
            if (child.isDirectory && currentDepth < maxDepth && !child.name.equals("Android", ignoreCase = true)) {
                collectDirectoryBaseline(child, maxDepth, now, out, currentDepth + 1)
            }
        }
    }

    private suspend fun scanDirectoryIncremental(
        rootDir: File,
        source: StorageSource,
        maxDepth: Int,
        detectedAtMs: Long,
        currentDepth: Int = 0
    ): Int {
        if (currentDepth > maxDepth) return 0
        val children = runCatching { rootDir.listFiles() }.getOrNull() ?: return 0
        var added = 0
        for (child in children) {
            if (RecentFilesRepository.isTempFileName(child.name)) continue
            if (child.name.equals("Android", ignoreCase = true) && currentDepth == 0) continue

            val action = when {
                child.isDirectory -> RecentFileEntity.ACTION_FOLDER_CREATED
                StorageScannerEngine.isInDownloadsFolder(child.absolutePath) -> RecentFileEntity.ACTION_DOWNLOADED
                else -> RecentFileEntity.ACTION_ADDED
            }
            if (recordDetectedLocalEntry(
                    file = child,
                    source = source,
                    actionType = action,
                    sourceMethod = RecentFileEntity.SOURCE_INCREMENTAL_SYNC,
                    detectedAtMs = detectedAtMs
                )
            ) {
                added++
            }
            if (child.isDirectory && currentDepth < maxDepth) {
                added += scanDirectoryIncremental(child, source, maxDepth, detectedAtMs, currentDepth + 1)
            }
        }
        return added
    }

    private fun collectSafTreeBaseline(
        treeUri: Uri,
        maxEntries: Int,
        now: Long,
        out: MutableList<RecentBaselineEntity>
    ) {
        val queue = ArrayDeque<String>()
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return
        queue.add(rootDocId)
        var visited = 0
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        while (queue.isNotEmpty() && visited < maxEntries) {
            val docId = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            runCatching {
                appContext.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    while (cursor.moveToNext() && visited < maxEntries) {
                        visited++
                        val childId = if (idIdx >= 0) cursor.getString(idIdx) ?: continue else continue
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                        val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                        val mod = if (modIdx >= 0) cursor.getLong(modIdx).coerceAtLeast(0L) else 0L
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId).toString()
                        val norm = RecentFileEntity.normalizeKeyForPath(docUri)
                        out.add(
                            RecentBaselineEntity(
                                normalizedPath = norm,
                                itemKind = if (isDir) RecentBaselineEntity.KIND_FOLDER else RecentBaselineEntity.KIND_SAF,
                                lastKnownSize = size,
                                lastKnownModifiedMs = mod,
                                stableId = "saf:$childId",
                                recordedAtMs = now
                            )
                        )
                        if (isDir) queue.add(childId)
                    }
                }
            }
        }
    }

    private suspend fun scanSafTreeIncremental(
        treeUri: Uri,
        maxEntries: Int,
        detectedAtMs: Long
    ): Int {
        val queue = ArrayDeque<String>()
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return 0
        queue.add(rootDocId)
        var visited = 0
        var added = 0
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        while (queue.isNotEmpty() && visited < maxEntries) {
            val docId = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            runCatching {
                appContext.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    while (cursor.moveToNext() && visited < maxEntries) {
                        visited++
                        val childId = if (idIdx >= 0) cursor.getString(idIdx) ?: continue else continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
                        if (RecentFilesRepository.isTempFileName(name)) continue
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else "application/octet-stream"
                        val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                        val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                        val mod = if (modIdx >= 0) cursor.getLong(modIdx).coerceAtLeast(0L) else 0L
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId).toString()
                        val ext = if (isDir) "" else name.substringAfterLast('.', "").lowercase(Locale.US)
                        val item = FileItem(
                            id = "saf_${childId.hashCode()}",
                            name = name,
                            path = docUri,
                            sizeBytes = if (isDir) 0L else size,
                            modifiedTime = mod,
                            isDirectory = isDir,
                            extension = ext,
                            category = if (isDir) {
                                FileCategory.OTHER
                            } else {
                                StorageScannerEngine.determineCategory(ext, mime, name, false)
                            },
                            source = StorageSource.SD_CARD,
                            mimeType = mime,
                            contentUriString = docUri,
                            parentDirectory = treeUri.lastPathSegment?.substringAfter(':') ?: "External Storage",
                            isHidden = name.startsWith(".")
                        )
                        val inserted = recentRepo.recordDetectedItem(
                            RecentFileEntity.fromFileItem(
                                item = item,
                                actionType = if (isDir) RecentFileEntity.ACTION_FOLDER_CREATED else RecentFileEntity.ACTION_ADDED,
                                addedTime = mod,
                                detectedAtMs = detectedAtMs,
                                hasReliableTimestamp = mod > 0L,
                                sourceMethod = RecentFileEntity.SOURCE_SAF,
                                fileExists = true,
                                isExternalStorage = true,
                                stableKey = "saf:$childId"
                            ),
                            ignoreBaselineCheck = false
                        )
                        if (inserted) added++
                        if (isDir) queue.add(childId)
                    }
                }
            }
        }
        return added
    }

    private fun collectInstalledAppsBaseline(now: Long, out: MutableList<RecentBaselineEntity>) {
        val pm = appContext.packageManager
        val packages = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        }.getOrDefault(emptyList())

        for (pkg in packages) {
            val pkgName = pkg.packageName ?: continue
            val norm = "app://${pkgName.lowercase(Locale.US)}"
            out.add(
                RecentBaselineEntity(
                    normalizedPath = norm,
                    itemKind = RecentBaselineEntity.KIND_APP,
                    lastKnownSize = 0L,
                    lastKnownModifiedMs = pkg.firstInstallTime.coerceAtLeast(0L),
                    stableId = "pkg:${pkgName.lowercase(Locale.US)}",
                    recordedAtMs = now
                )
            )
        }
    }

    private suspend fun scanNewInstalledApps(detectedAtMs: Long): Int {
        val pm = appContext.packageManager
        val packages = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(0)
            }
        }.getOrDefault(emptyList())

        var added = 0
        val existingBaselineApps = baselineDao.getNormalizedPathsByKind(RecentBaselineEntity.KIND_APP).toHashSet()
        for (pkg in packages) {
            val pkgName = pkg.packageName ?: continue
            if (pkgName == appContext.packageName) continue
            val norm = "app://${pkgName.lowercase(Locale.US)}"
            if (norm in existingBaselineApps) continue
            val appInfo = pkg.applicationInfo ?: continue
            // Skip pre-installed system apps that weren't newly installed by the user
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            if (isSystem) continue
            if (recordSingleInstalledPackage(pkgName, detectedAtMs)) {
                added++
            }
        }
        return added
    }

    private suspend fun recordSingleInstalledPackage(packageName: String, detectedAtMs: Long): Boolean {
        val pm = appContext.packageManager
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
        }.getOrNull() ?: return false
        val appInfo = pkgInfo.applicationInfo ?: return false
        val appLabel = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(packageName)
        val apkFile = appInfo.sourceDir?.let { File(it) }
        val apkSize = apkFile?.takeIf { it.exists() }?.length() ?: 0L
        val firstInstallMs = pkgInfo.firstInstallTime.takeIf { it > 0L } ?: 0L

        val item = FileItem(
            id = "app_$packageName",
            name = appLabel,
            path = "app://$packageName",
            sizeBytes = apkSize,
            modifiedTime = pkgInfo.lastUpdateTime.takeIf { it > 0L } ?: firstInstallMs,
            isDirectory = false,
            extension = "apk",
            category = FileCategory.APK,
            source = StorageSource.LOCAL,
            mimeType = "application/vnd.android.package-archive",
            contentUriString = null,
            parentDirectory = "Installed Applications",
            isHidden = false
        )
        return recentRepo.recordDetectedItem(
            RecentFileEntity.fromFileItem(
                item = item,
                actionType = RecentFileEntity.ACTION_APP_INSTALLED,
                addedTime = firstInstallMs,
                detectedAtMs = detectedAtMs,
                hasReliableTimestamp = firstInstallMs > 0L,
                isApplication = true,
                packageName = packageName,
                sourceMethod = RecentFileEntity.SOURCE_PACKAGE_MANAGER,
                fileExists = true,
                isExternalStorage = false,
                stableKey = "pkg:${packageName.lowercase(Locale.US)}"
            ),
            ignoreBaselineCheck = false
        )
    }

    private suspend fun reconcileRecentExistence(limit: Int) {
        val recent = recentDao.getTopSnapshot(limit)
        for (entry in recent) {
            if (entry.isApplication && !entry.packageName.isNullOrBlank()) {
                val installed = runCatching {
                    appContext.packageManager.getPackageInfo(entry.packageName, 0)
                    true
                }.getOrDefault(false)
                if (installed != entry.fileExists) {
                    recentDao.updateFileExists(entry.normalizedPath, installed)
                }
            } else if (entry.path.startsWith("content://")) {
                val exists = runCatching {
                    val uri = Uri.parse(entry.path)
                    appContext.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { c ->
                        c.moveToFirst()
                    } ?: false
                }.getOrDefault(false)
                if (exists != entry.fileExists) {
                    recentDao.updateFileExists(entry.normalizedPath, exists)
                }
            } else {
                val exists = File(entry.path).exists()
                if (exists != entry.fileExists) {
                    recentDao.updateFileExists(entry.normalizedPath, exists)
                }
            }
        }
    }

    private fun registerObserversIfNeeded() {
        if (observersStarted) return
        synchronized(this) {
            if (observersStarted) return
            observersStarted = true

            // 1. MediaStore ContentObserver
            if (hasAnyMediaOrStoragePermission()) {
                val observer = object : ContentObserver(mainHandler) {
                    override fun onChange(selfChange: Boolean, uri: Uri?) {
                        scheduleDebouncedIncrementalSync(delayMs = 800L)
                    }
                }
                val registered = runCatching {
                    appContext.contentResolver.registerContentObserver(
                        MediaStore.Files.getContentUri("external"),
                        true,
                        observer
                    )
                    true
                }.getOrDefault(false)
                if (registered) {
                    mediaObserver = observer
                }
            }

            // 2. FileObservers on key accessible directories
            synchronized(fileObservers) {
                fileObservers.forEach { runCatching { it.stopWatching() } }
                fileObservers.clear()
                val mask = FileObserver.CREATE or FileObserver.MOVED_TO or FileObserver.MOVED_FROM or FileObserver.DELETE
                val observedPaths = HashSet<String>()
                for ((dir, source) in getMonitoredDirectories()) {
                    if (!dir.exists() || !dir.isDirectory || !dir.canRead()) continue
                    if (!observedPaths.add(dir.absolutePath)) continue
                    val observer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        object : FileObserver(dir, mask) {
                            override fun onEvent(event: Int, path: String?) {
                                handleFileObserverEvent(dir, source, path, event)
                            }
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        object : FileObserver(dir.absolutePath, mask) {
                            override fun onEvent(event: Int, path: String?) {
                                handleFileObserverEvent(dir, source, path, event)
                            }
                        }
                    }
                    runCatching {
                        observer.startWatching()
                        fileObservers.add(observer)
                    }
                }
            }

            // 3. Dynamic package added receiver (catches installs while LinkUp is alive)
            val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
                addDataScheme("package")
            }
            val receiver = RecentItemsPackageReceiver()
            runCatching {
                ContextCompat.registerReceiver(
                    appContext,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_EXPORTED
                )
                packageReceiver = receiver
            }

            _isMonitoringActive.value = true
        }
    }

    fun refreshUnmonitoredLocations() {
        _unmonitoredLocations.value = computeUnmonitoredLocations()
    }

    private fun computeUnmonitoredLocations(): List<String> {
        val list = mutableListOf<String>()
        if (!hasAnyMediaOrStoragePermission()) {
            list.add("Internal storage (storage/media permission not granted)")
        }
        val persistedUris = getPersistedSafTreeUris()
        runCatching {
            val sm = appContext.getSystemService(StorageManager::class.java) ?: return@runCatching
            for (volume in sm.storageVolumes) {
                if (!volume.isRemovable) continue
                val desc = volume.getDescription(appContext) ?: "External SD/USB"
                val uuid = volume.uuid
                val hasSaf = persistedUris.any { uri ->
                    uuid != null && uri.toString().contains(uuid, ignoreCase = true)
                }
                val directReadable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    volume.directory?.canRead() == true
                } else {
                    false
                }
                if (!hasSaf && !directReadable) {
                    list.add("$desc (grant folder access to monitor)")
                }
            }
        }
        return list.distinct()
    }

    private fun getMonitoredDirectories(): List<Pair<File, StorageSource>> {
        val result = mutableListOf<Pair<File, StorageSource>>()
        val primary = Environment.getExternalStorageDirectory()
        if (primary != null && primary.exists()) {
            result.add(primary to StorageSource.LOCAL)
            val subNames = listOf(
                Environment.DIRECTORY_DOWNLOADS,
                Environment.DIRECTORY_DCIM,
                "${Environment.DIRECTORY_DCIM}/Camera",
                Environment.DIRECTORY_PICTURES,
                Environment.DIRECTORY_MOVIES,
                Environment.DIRECTORY_MUSIC,
                Environment.DIRECTORY_DOCUMENTS,
                "Linkup",
                "Linkup/Received"
            )
            for (sub in subNames) {
                val f = File(primary, sub)
                if (f.exists() && f.isDirectory) {
                    result.add(f to StorageSource.LOCAL)
                }
            }
        }

        // Removable SD card roots accessible directly (if any)
        runCatching {
            val externalDirs = appContext.getExternalFilesDirs(null)
            for (i in 1 until externalDirs.size) {
                val appDir = externalDirs[i] ?: continue
                val sdRoot = appDir.absolutePath.substringBefore("/Android/data").let { File(it) }
                if (sdRoot.exists() && sdRoot.isDirectory && sdRoot.canRead()) {
                    result.add(sdRoot to StorageSource.SD_CARD)
                    for (sub in listOf("Download", "DCIM", "Pictures", "Movies", "Music", "Documents", "Linkup")) {
                        val subDir = File(sdRoot, sub)
                        if (subDir.exists() && subDir.isDirectory && subDir.canRead()) {
                            result.add(subDir to StorageSource.SD_CARD)
                        }
                    }
                }
            }
        }
        return result.distinctBy { it.first.absolutePath }
    }

    private fun getPersistedSafTreeUris(): List<Uri> {
        return runCatching {
            appContext.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri }
        }.getOrDefault(emptyList())
    }

    private fun hasAnyMediaOrStoragePermission(): Boolean {
        return StoragePermissionHelper.hasStoragePermission(appContext) ||
            StoragePermissionHelper.hasMediaPermissions(appContext)
    }

    private fun detectStorageSourceForPath(path: String): StorageSource {
        val primaryRoot = Environment.getExternalStorageDirectory()?.absolutePath.orEmpty()
        return if (primaryRoot.isNotEmpty() && path.startsWith(primaryRoot)) {
            StorageSource.LOCAL
        } else if (path.startsWith("/storage/")) {
            StorageSource.SD_CARD
        } else {
            StorageSource.LOCAL
        }
    }

    private fun encodeStringList(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }

    companion object {
        private const val PREFS_NAME = "linkup_recent_tracker"
        private const val KEY_BASELINE_TIME_MS = "baseline_time_ms"
        private const val BASELINE_BATCH_SIZE = 500
        private const val MAX_FS_BASELINE_ENTRIES = 12_000
        private const val MAX_SAF_BASELINE_ENTRIES = 4_000
        private const val MAX_SAF_INCREMENTAL_ENTRIES = 1_000
        private const val MEDIASTORE_OVERLAP_SEC = 5L
        private const val FOREGROUND_COOLDOWN_MS = 2_000L
        private const val MIN_SYNC_INTERVAL_MS = 1_000L

        @Volatile
        private var INSTANCE: RecentItemsTracker? = null

        fun getInstance(context: Context): RecentItemsTracker {
            val appCtx = context.applicationContext
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: RecentItemsTracker(appCtx).also { INSTANCE = it }
            }
        }

        fun resetInstanceForTesting() {
            synchronized(this) {
                INSTANCE?.stopObservers()
                INSTANCE = null
            }
        }
    }
}
