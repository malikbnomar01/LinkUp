package com.example.data.local

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.model.EmptyFolderItem
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDashboardStats
import com.example.data.model.StorageDevice
import com.example.data.model.StorageScanState
import com.example.data.model.StorageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

class FileManagerRepository(
    private val context: Context,
    private val indexedFileDao: IndexedFileDao? = null
) {

    val unifiedEngine: UnifiedFileEngine = UnifiedFileEngine.getInstance(context)
    val scannerEngine: StorageScannerEngine get() = unifiedEngine.scannerEngine
    val pdfEngine = com.example.data.processing.PdfProcessingEngine(context)
    val mediaEngine = com.example.data.processing.MediaProcessingEngine()
    val archiveEngine = com.example.data.processing.ArchiveProcessingEngine()
    val utilityEngine = com.example.data.processing.FileUtilityEngine()

    @Volatile
    var hiddenPathsProvider: () -> Set<String> = { emptySet() }

    val realStorageRoot: File by lazy {
        scannerEngine.getPrimaryStorageRoot()
    }

    private val favoritesPrefs = context.getSharedPreferences("linkup_favorites", Context.MODE_PRIVATE)
    private val hiddenPrefs = context.getSharedPreferences("linkup_preferences", Context.MODE_PRIVATE)

    fun isShowHiddenFilesEnabled(): Boolean {
        return hiddenPrefs.getBoolean("show_hidden_files", false)
    }

    fun setShowHiddenFilesEnabled(enabled: Boolean) {
        hiddenPrefs.edit().putBoolean("show_hidden_files", enabled).apply()
    }

    fun getRootPath(): String = realStorageRoot.absolutePath

    fun getStorageDevices(): List<StorageDevice> {
        return scannerEngine.discoverStorageDevices()
    }

    fun isFavorite(path: String): Boolean {
        val norm = StorageScannerEngine.normalizePathKey(path)
        return favoritesPrefs.getBoolean(path, false) || favoritesPrefs.getBoolean(norm, false)
    }

    @Volatile
    private var lastFullScanAtMs: Long = 0L

    @Volatile
    private var lastMediaSignature: String? = null

    @Volatile
    private var cachedCategoryBreakdown: Map<FileCategory, Long> = emptyMap()

    private fun readMediaStoreWatermark(): String {
        return unifiedEngine.readMediaStoreWatermark()
    }

    suspend fun scanAndIndexAll(
        customRoots: List<Pair<File, StorageSource>>? = null,
        includeMediaStore: Boolean = customRoots == null,
        force: Boolean = false,
        onProgress: (StorageScanState) -> Unit = {}
    ): ScannedStorageResult = withContext(Dispatchers.IO) {
        val hiddenPaths = hiddenPathsProvider()
        val now = System.currentTimeMillis()
        val currentWatermark = if (!force && customRoots == null && includeMediaStore) {
            readMediaStoreWatermark()
        } else {
            ""
        }
        val withinCooldown = (now - lastFullScanAtMs) < 25_000L
        val watermarkUnchanged = currentWatermark.isNotEmpty() && currentWatermark == lastMediaSignature
        if (!force && customRoots == null && (withinCooldown || watermarkUnchanged) && lastFullScanAtMs > 0L) {
            val cached = getPersistedIndex()
            if (cached.isNotEmpty()) {
                val devices = scannerEngine.discoverStorageDevices()
                val stats = scannerEngine.buildDashboardStats(cached, devices)
                cachedCategoryBreakdown = stats.categorySizes
                unifiedEngine.publishSnapshot(cached, 0L, stats.totalFoldersCount, 0)
                val state = StorageScanState(
                    isScanning = false,
                    progressFraction = 1f,
                    scannedDirectories = stats.totalFoldersCount,
                    discoveredFilesCount = stats.totalFilesCount,
                    discoveredFoldersCount = stats.totalFoldersCount,
                    lastScanTimeMillis = lastFullScanAtMs,
                    statusMessage = "Indexed ${stats.totalFilesCount} files in ${stats.totalFoldersCount} folders"
                )
                onProgress(state)
                return@withContext ScannedStorageResult(cached, devices, state, stats)
            }
        }

        if (force) {
            unifiedEngine.clearDirectoryCache()
        }

        val runner: suspend () -> ScannedStorageResult = {
            val existingSignatures = indexedFileDao?.getAllSignatures()?.associateBy { it.path }.orEmpty()

            val result = coroutineScope {
                val batchChannel = Channel<List<IndexedFileEntity>>(Channel.UNLIMITED)
                val writerJob = launch(Dispatchers.IO) {
                    for (batch in batchChannel) {
                        indexedFileDao?.upsertBatches(batch)
                    }
                }
                val scanned = scannerEngine.scanAllStorage(
                    customRoots = customRoots,
                    includeMediaStore = includeMediaStore,
                    favoritesLookup = { path -> isFavorite(path) },
                    excludedPathsNormalized = hiddenPaths,
                    incrementalEngine = unifiedEngine,
                    useDirectoryCache = !force,
                    onProgress = onProgress,
                    onBatchDiscovered = { batch ->
                        if (existingSignatures.isEmpty()) {
                            batchChannel.trySend(batch.map { IndexedFileEntity.fromFileItem(it) })
                        } else {
                            val delta = ArrayList<IndexedFileEntity>(batch.size)
                            for (item in batch) {
                                val entity = IndexedFileEntity.fromFileItem(item)
                                val prev = existingSignatures[entity.path]
                                if (prev == null ||
                                    prev.modifiedTime != entity.modifiedTime ||
                                    prev.sizeBytes != entity.sizeBytes ||
                                    prev.categoryName != entity.categoryName ||
                                    prev.isDirectory != entity.isDirectory
                                ) {
                                    delta.add(entity)
                                }
                            }
                            if (delta.isNotEmpty()) {
                                batchChannel.trySend(delta)
                            }
                        }
                    }
                )
                batchChannel.close()
                writerJob.join()
                scanned
            }

            if (indexedFileDao != null && existingSignatures.isNotEmpty()) {
                val scannedPaths = result.items.mapTo(HashSet(result.items.size)) { it.path }
                val toDelete = existingSignatures.keys.filter { it !in scannedPaths }
                toDelete.chunked(450).forEach { chunk ->
                    indexedFileDao.deleteByPaths(chunk)
                }
            }
            cachedCategoryBreakdown = result.dashboardStats.categorySizes
            if (customRoots == null) {
                lastFullScanAtMs = System.currentTimeMillis()
                val wm = if (includeMediaStore) readMediaStoreWatermark() else ""
                if (wm.isNotEmpty()) {
                    lastMediaSignature = wm
                }
                unifiedEngine.markScanCompleted(
                    items = result.items,
                    watermark = wm,
                    durationMs = result.scanDurationMs,
                    skippedDirs = result.skippedUnchangedDirs,
                    scannedDirs = result.scanState.scannedDirectories
                )
            }
            result
        }

        if (customRoots == null) {
            unifiedEngine.runCoalescedScan(force = force, block = runner)
        } else {
            runner()
        }
    }

    suspend fun getZipFilesIndexed(): List<FileItem> = withContext(Dispatchers.IO) {
        val hiddenPaths = hiddenPathsProvider()
        indexedFileDao?.getZipFiles()
            ?.asSequence()
            ?.filter { !isPathHiddenNormalized(StorageScannerEngine.normalizePathKey(it.path), hiddenPaths) }
            ?.map { it.toFileItem(isFavorite(it.path)) }
            ?.toList()
            ?: emptyList()
    }

    suspend fun getPersistedIndex(): List<FileItem> = withContext(Dispatchers.IO) {
        indexedFileDao?.getAllSnapshot()?.map { entity ->
            entity.toFileItem(isFavorite = isFavorite(entity.path))
        } ?: emptyList()
    }

    suspend fun buildDashboardStats(items: List<FileItem>, devices: List<StorageDevice>): StorageDashboardStats {
        return withContext(Dispatchers.IO) {
            scannerEngine.buildDashboardStats(items, devices)
        }
    }

    fun getFileUri(fileItem: FileItem): Uri? {
        if (!fileItem.contentUriString.isNullOrBlank()) {
            try {
                return Uri.parse(fileItem.contentUriString)
            } catch (_: Exception) {}
        }
        val file = File(fileItem.path)
        if (file.exists()) {
            try {
                return FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
            } catch (_: Exception) {}
        }
        try {
            val projection = arrayOf(MediaStore.MediaColumns._ID)
            @Suppress("DEPRECATION")
            val selection = "${MediaStore.MediaColumns.DATA} = ? OR ${MediaStore.MediaColumns.DISPLAY_NAME} = ?"
            val args = arrayOf(fileItem.path, fileItem.name)
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                projection,
                selection,
                args,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                    return ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id)
                }
            }
        } catch (_: Exception) {}
        return null
    }

    suspend fun listFiles(directoryPath: String, includeHidden: Boolean = isShowHiddenFilesEnabled()): List<FileItem> =
        withContext(Dispatchers.IO) {
            val targetDir = File(directoryPath)
            val items = mutableListOf<FileItem>()
            val seenKeys = HashSet<String>()

            val hiddenPaths = hiddenPathsProvider()

            // 1. Direct physical storage listing
            if (targetDir.exists() && targetDir.isDirectory) {
                val files = try {
                    targetDir.listFiles()
                } catch (_: SecurityException) {
                    null
                } catch (_: Exception) {
                    null
                }
                if (files != null) {
                    for (f in files) {
                        if (f.name == ".linkup_trash" || f.name == ".linkup_hidden") continue
                        val hidden = f.name.startsWith(".")
                        if (hidden && !includeHidden) continue
                        val key = StorageScannerEngine.normalizePathKey(f.absolutePath)
                        if (isPathHiddenNormalized(key, hiddenPaths)) continue
                        if (seenKeys.add(key)) {
                            items.add(mapToFileItem(f))
                        }
                    }
                }
            }

            // 2. Supplement from persisted index / MediaStore when scoped storage restricts raw directory reads
            val normalizedTarget = StorageScannerEngine.normalizePathKey(targetDir.absolutePath)
            val persistedChildren = indexedFileDao?.getByParentDirectory(normalizedTarget) ?: emptyList()
            for (entity in persistedChildren) {
                val name = File(entity.path).name
                if (name == ".linkup_trash" || name == ".linkup_hidden") continue
                if (entity.isHidden && !includeHidden) continue
                val key = StorageScannerEngine.normalizePathKey(entity.path)
                if (isPathHiddenNormalized(key, hiddenPaths)) continue
                if (seenKeys.add(key)) {
                    items.add(entity.toFileItem(isFavorite(entity.path)))
                }
            }

            items.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
        }

    fun mapToFileItem(file: File): FileItem {
        val isDir = file.isDirectory
        val ext = if (isDir) "" else StorageScannerEngine.extractExtension(file.name)
        val mime = if (isDir) {
            "vnd.android.document/directory"
        } else {
            StorageScannerEngine.detectMimeType(file.name, ext, null)
        }
        val category = StorageScannerEngine.determineCategory(ext, mime, file.absolutePath, isDir)
        val isFav = isFavorite(file.absolutePath)
        return FileItem(
            id = file.absolutePath,
            name = file.name,
            path = file.absolutePath,
            sizeBytes = if (isDir) 0L else file.length(),
            modifiedTime = file.lastModified(),
            isDirectory = isDir,
            extension = ext,
            category = category,
            source = StorageSource.LOCAL,
            isFavorite = isFav,
            mimeType = mime,
            parentDirectory = file.parent ?: "",
            isHidden = file.name.startsWith(".")
        )
    }

    private fun isPathHiddenNormalized(normalizedPath: String, hiddenPaths: Set<String>): Boolean {
        if (normalizedPath.contains("/.linkup_hidden/") || normalizedPath.endsWith("/.linkup_hidden") ||
            normalizedPath.contains("/.linkup_trash/") || normalizedPath.endsWith("/.linkup_trash")
        ) {
            return true
        }
        return hiddenPaths.any { hidden ->
            normalizedPath == hidden || normalizedPath.startsWith("$hidden/")
        }
    }

    /**
     * Legacy helper retained for compatibility: delegates to complete scanner engine (no maxDepth cap).
     */
    fun getAllFilesRecursive(
        dir: File = realStorageRoot,
        @Suppress("UNUSED_PARAMETER") maxDepth: Int = Int.MAX_VALUE
    ): List<FileItem> {
        return scannerEngine.scanAllStorage(
            customRoots = listOf(dir to StorageSource.LOCAL),
            includeMediaStore = dir.absolutePath == realStorageRoot.absolutePath,
            favoritesLookup = { path -> favoritesPrefs.getBoolean(path, false) },
            excludedPathsNormalized = hiddenPathsProvider()
        ).items
    }

    fun getRecentFiles(limit: Int = 20): List<FileItem> {
        val hiddenPaths = hiddenPathsProvider()
        val snapRecent = unifiedEngine.snapshot.value.recentFiles
        if (snapRecent.isNotEmpty()) {
            return snapRecent
                .asSequence()
                .filter { !isPathHiddenNormalized(StorageScannerEngine.normalizePathKey(it.path), hiddenPaths) }
                .take(limit)
                .map { it.copy(isFavorite = isFavorite(it.path)) }
                .toList()
        }
        val queryLimit = (limit * 2).coerceAtLeast(40)
        val indexed = kotlinx.coroutines.runBlocking {
            indexedFileDao?.getRecentFilesIncludingHidden(queryLimit)
        }
        return if (!indexed.isNullOrEmpty()) {
            indexed
                .asSequence()
                .filter { !isPathHiddenNormalized(StorageScannerEngine.normalizePathKey(it.path), hiddenPaths) }
                .take(limit)
                .map { it.toFileItem(isFavorite(it.path)) }
                .toList()
        } else {
            scannerEngine.queryAllMediaStoreEntries(
                favoritesLookup = { isFavorite(it) },
                excludedPathsNormalized = hiddenPaths
            )
                .sortedByDescending { it.modifiedTime }
                .take(limit)
        }
    }

    fun getFavoriteFiles(): List<FileItem> {
        val hiddenPaths = hiddenPathsProvider()
        val indexed = kotlinx.coroutines.runBlocking { getPersistedIndex() }
        val pool = indexed.ifEmpty { getAllFilesRecursive() }
        return pool.filter {
            it.isFavorite && !isPathHiddenNormalized(StorageScannerEngine.normalizePathKey(it.path), hiddenPaths)
        }
    }

    fun getFilesByCategory(category: FileCategory): List<FileItem> {
        val hiddenPaths = hiddenPathsProvider()
        if (category == FileCategory.DOWNLOADS) {
            val fromDao = kotlinx.coroutines.runBlocking {
                indexedFileDao?.getDownloadFiles()?.map { it.toFileItem(isFavorite(it.path)) }
            }
            if (!fromDao.isNullOrEmpty()) {
                return fromDao.filterNot {
                    isPathHiddenNormalized(StorageScannerEngine.normalizePathKey(it.path), hiddenPaths)
                }
            }
        }
        val indexed = kotlinx.coroutines.runBlocking { getPersistedIndex() }
        val pool = indexed.ifEmpty { getAllFilesRecursive() }
            .filterNot { isPathHiddenNormalized(StorageScannerEngine.normalizePathKey(it.path), hiddenPaths) }
        return when (category) {
            FileCategory.ALL -> pool
            FileCategory.DOWNLOADS -> pool.filter {
                !it.isDirectory && (it.category == FileCategory.DOWNLOADS || StorageScannerEngine.isInDownloadsFolder(it.path))
            }
            else -> pool.filter { !it.isDirectory && it.category == category }
        }.sortedByDescending { it.modifiedTime }
    }

    fun getDownloadFiles(): List<FileItem> {
        return getFilesByCategory(FileCategory.DOWNLOADS)
    }

    fun toggleFavorite(fileItem: FileItem): Boolean {
        val newState = !fileItem.isFavorite
        favoritesPrefs.edit().putBoolean(fileItem.path, newState).apply()
        return newState
    }

    suspend fun createFolder(parentPath: String, folderName: String): Boolean = withContext(Dispatchers.IO) {
        val sanitized = folderName.trim()
        if (sanitized.isEmpty() || sanitized.contains('/')) return@withContext false
        val parent = File(parentPath)
        if (!parent.exists() && !parent.mkdirs()) return@withContext false
        val folder = File(parent, sanitized)
        if (folder.exists()) return@withContext false
        val created = try {
            folder.mkdirs()
        } catch (_: Exception) {
            false
        }
        if (created) {
            val mapped = mapToFileItem(folder)
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapped))
            unifiedEngine.notifyItemUpserted(mapped)
        }
        created
    }

    suspend fun createFile(parentPath: String, fileName: String, content: String = ""): Boolean =
        withContext(Dispatchers.IO) {
            val sanitized = fileName.trim()
            if (sanitized.isEmpty() || sanitized.contains('/')) return@withContext false
            val parent = File(parentPath)
            if (!parent.exists() && !parent.mkdirs()) return@withContext false
            val file = File(parent, sanitized)
            val created = try {
                file.writeText(content)
                true
            } catch (_: Exception) {
                false
            }
            if (created) {
                val mapped = mapToFileItem(file)
                indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapped))
                unifiedEngine.notifyItemUpserted(mapped)
            }
            created
        }

    suspend fun updateTextFile(
        existingPath: String,
        content: String
    ): com.example.data.processing.ToolResult<File> = withContext(Dispatchers.IO) {
        val target = File(existingPath)
        if (!target.exists() || !target.isFile) {
            return@withContext com.example.data.processing.ToolResult.Error("File not found: ${target.name}")
        }
        try {
            target.writeText(content)
            val mapped = mapToFileItem(target)
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapped))
            unifiedEngine.notifyItemUpserted(mapped)
            com.example.data.processing.ToolResult.Success(
                data = target,
                message = "Updated ${target.name}",
                outputFile = target
            )
        } catch (e: Exception) {
            com.example.data.processing.ToolResult.Error("Could not write to ${target.name}: ${e.message}", e)
        }
    }

    suspend fun renameFile(path: String, newName: String): Boolean =
        renameFileReturningDest(path, newName) != null

    suspend fun renameFileReturningDest(path: String, newName: String): File? = withContext(Dispatchers.IO) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed.contains('/')) return@withContext null
        val file = File(path)
        if (!file.exists()) return@withContext null
        val parent = file.parentFile ?: return@withContext null
        val dest = File(parent, trimmed)
        if (dest.exists()) return@withContext null

        val ok = try {
            file.renameTo(dest)
        } catch (_: Exception) {
            false
        }
        if (ok) {
            val isFav = isFavorite(path)
            if (isFav) {
                favoritesPrefs.edit()
                    .remove(path)
                    .remove(StorageScannerEngine.normalizePathKey(path))
                    .putBoolean(dest.absolutePath, true)
                    .putBoolean(StorageScannerEngine.normalizePathKey(dest.absolutePath), true)
                    .apply()
            }
            indexedFileDao?.deleteByPath(path)
            if (dest.isDirectory) {
                indexedFileDao?.deleteByPathPrefix("${path.trimEnd('/')}/")
            }
            val mapped = mapToFileItem(dest)
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapped))
            unifiedEngine.notifyItemRenamedOrMoved(path, mapped)
            dest
        } else {
            null
        }
    }

    suspend fun deleteFile(path: String, contentUriString: String? = null): Boolean = withContext(Dispatchers.IO) {
        val file = File(path)
        var deleted = false
        if (file.exists()) {
            deleted = try {
                if (file.isDirectory) file.deleteRecursively() else file.delete()
            } catch (_: Exception) {
                false
            }
        }
        if (!deleted && !contentUriString.isNullOrBlank()) {
            try {
                val uri = Uri.parse(contentUriString)
                deleted = context.contentResolver.delete(uri, null, null) > 0
            } catch (_: Exception) {}
        }
        if (deleted) {
            favoritesPrefs.edit()
                .remove(path)
                .remove(StorageScannerEngine.normalizePathKey(path))
                .apply()
            indexedFileDao?.deleteByPath(path)
            indexedFileDao?.deleteByPathPrefix("${path.trimEnd('/')}/")
            unifiedEngine.notifyItemDeleted(path)
        }
        deleted
    }

    suspend fun copyFile(
        sourcePath: String,
        targetDir: String,
        contentUriString: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val targetFolder = File(targetDir)
        if (!targetFolder.exists() && !targetFolder.mkdirs()) return@withContext false

        val source = File(sourcePath)
        val baseName = source.name.ifBlank { "copied_file" }
        var dest = resolveUniqueDestination(targetFolder, baseName)

        // Prevent copying a directory into itself
        if (source.exists() && source.isDirectory) {
            val srcCanonical = StorageScannerEngine.safeCanonicalPath(source)
            val dstCanonical = StorageScannerEngine.safeCanonicalPath(targetFolder)
            if (dstCanonical == srcCanonical || dstCanonical.startsWith("$srcCanonical/")) {
                return@withContext false
            }
        }

        val ok = try {
            when {
                source.exists() && source.isDirectory -> source.copyRecursively(dest, overwrite = false)
                source.exists() -> {
                    source.copyTo(dest, overwrite = false)
                    true
                }
                !contentUriString.isNullOrBlank() -> {
                    val uri = Uri.parse(contentUriString)
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { output -> input.copyTo(output) }
                    } != null
                }
                else -> false
            }
        } catch (_: Exception) {
            false
        }

        if (ok && dest.exists()) {
            val mapped = mapToFileItem(dest)
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapped))
            unifiedEngine.notifyItemUpserted(mapped)
        }
        ok
    }

    suspend fun moveFile(
        sourcePath: String,
        targetDir: String,
        contentUriString: String? = null
    ): Boolean = moveFileReturningDest(sourcePath, targetDir, contentUriString) != null

    suspend fun moveFileReturningDest(
        sourcePath: String,
        targetDir: String,
        contentUriString: String? = null
    ): File? = withContext(Dispatchers.IO) {
        val targetFolder = File(targetDir)
        if (!targetFolder.exists() && !targetFolder.mkdirs()) return@withContext null

        val source = File(sourcePath)
        if (source.exists() && source.isDirectory) {
            val srcCanonical = StorageScannerEngine.safeCanonicalPath(source)
            val dstCanonical = StorageScannerEngine.safeCanonicalPath(targetFolder)
            if (dstCanonical == srcCanonical || dstCanonical.startsWith("$srcCanonical/")) {
                return@withContext null
            }
        }

        val targetSameParent = source.parentFile?.let {
            StorageScannerEngine.safeCanonicalPath(it) == StorageScannerEngine.safeCanonicalPath(targetFolder)
        } == true
        if (targetSameParent) return@withContext source

        val dest = resolveUniqueDestination(targetFolder, source.name.ifBlank { "moved_file" })

        val moved = try {
            if (source.exists() && source.renameTo(dest)) {
                true
            } else if (source.exists()) {
                val copied = if (source.isDirectory) {
                    source.copyRecursively(dest, overwrite = false)
                } else {
                    source.copyTo(dest, overwrite = false)
                    true
                }
                if (copied) {
                    if (source.isDirectory) source.deleteRecursively() else source.delete()
                }
                copied
            } else if (!contentUriString.isNullOrBlank()) {
                val uri = Uri.parse(contentUriString)
                val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } != null
                if (copied) {
                    try { context.contentResolver.delete(uri, null, null) } catch (_: Exception) {}
                }
                copied
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }

        if (moved && dest.exists()) {
            if (isFavorite(sourcePath)) {
                favoritesPrefs.edit()
                    .remove(sourcePath)
                    .remove(StorageScannerEngine.normalizePathKey(sourcePath))
                    .putBoolean(dest.absolutePath, true)
                    .putBoolean(StorageScannerEngine.normalizePathKey(dest.absolutePath), true)
                    .apply()
            }
            indexedFileDao?.deleteByPath(sourcePath)
            if (dest.isDirectory) {
                indexedFileDao?.deleteByPathPrefix("${sourcePath.trimEnd('/')}/")
            }
            val mapped = mapToFileItem(dest)
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapped))
            unifiedEngine.notifyItemRenamedOrMoved(sourcePath, mapped)
            dest
        } else {
            null
        }
    }

    private fun resolveUniqueDestination(targetDir: File, fileName: String): File {
        var candidate = File(targetDir, fileName)
        if (!candidate.exists()) return candidate
        val base = fileName.substringBeforeLast('.', fileName)
        val ext = if (fileName.contains('.') && !fileName.startsWith('.')) {
            ".${fileName.substringAfterLast('.')}"
        } else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(targetDir, "${base}_($counter)$ext")
            counter++
        }
        return candidate
    }

    suspend fun compressFiles(
        files: List<FileItem>,
        outputZipPath: String,
        password: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val outZip = File(outputZipPath)
        val result = archiveEngine.createZip(
            sources = files.map { File(it.path) },
            outputZip = outZip,
            password = password
        )
        if (result is com.example.data.processing.ToolResult.Success && outZip.exists()) {
            val mapped = mapToFileItem(outZip)
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapped))
            unifiedEngine.notifyItemUpserted(mapped)
            true
        } else {
            false
        }
    }

    suspend fun extractZip(
        zipFilePath: String,
        outputDirPath: String,
        password: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val result = archiveEngine.extractZip(
            archiveFile = File(zipFilePath),
            outputDir = File(outputDirPath),
            password = password
        )
        if (result is com.example.data.processing.ToolResult.Success) {
            result.data.extractedFiles.forEach { extracted ->
                if (extracted.exists()) {
                    val mapped = mapToFileItem(extracted)
                    indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapped))
                    unifiedEngine.notifyItemUpserted(mapped)
                }
            }
            true
        } else {
            false
        }
    }

    suspend fun registerOutputFile(file: File): FileItem? = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext null
        LinkupStorageManager.notifyMediaScanner(context, file)
        val mapped = mapToFileItem(file)
        indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapped))
        unifiedEngine.notifyItemUpserted(mapped)
        mapped
    }

    suspend fun scanDuplicates(): List<Pair<FileItem, FileItem>> = withContext(Dispatchers.IO) {
        val all = getPersistedIndex().ifEmpty { getAllFilesRecursive() }
        val groups = utilityEngine.findExactDuplicates(all)
        val duplicates = mutableListOf<Pair<FileItem, FileItem>>()
        for (group in groups) {
            val original = group.files.first()
            for (dup in group.files.drop(1)) {
                duplicates.add(original to dup)
            }
        }
        duplicates
    }

    suspend fun findDuplicateGroups(
        indexedPool: List<FileItem>? = null
    ): List<com.example.data.processing.DuplicateGroupResult> = withContext(Dispatchers.IO) {
        val hiddenPaths = hiddenPathsProvider()
        val pool = (indexedPool?.takeIf { it.isNotEmpty() } ?: getPersistedIndex().ifEmpty { getAllFilesRecursive() })
            .filter {
                !it.isDirectory &&
                    it.sizeBytes > 0L &&
                    !isPathHiddenNormalized(StorageScannerEngine.normalizePathKey(it.path), hiddenPaths)
            }
        utilityEngine.findExactDuplicates(pool)
    }

    suspend fun findLargeFiles(
        minSizeBytes: Long = 1024L * 1024L,
        indexedPool: List<FileItem>? = null
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val hiddenPaths = hiddenPathsProvider()
        val pool = indexedPool?.takeIf { it.isNotEmpty() } ?: getPersistedIndex().ifEmpty { getAllFilesRecursive() }
        pool.filter {
            !it.isDirectory &&
                it.sizeBytes >= minSizeBytes &&
                !isPathHiddenNormalized(StorageScannerEngine.normalizePathKey(it.path), hiddenPaths) &&
                (File(it.path).exists() || !it.contentUriString.isNullOrBlank())
        }.sortedByDescending { it.sizeBytes }
    }

    suspend fun findOldDownloads(
        indexedPool: List<FileItem>? = null
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val hiddenPaths = hiddenPathsProvider()
        val merged = LinkedHashMap<String, FileItem>()
        val basePool = indexedPool?.takeIf { it.isNotEmpty() } ?: getPersistedIndex().ifEmpty { getAllFilesRecursive() }

        for (item in basePool) {
            if (!item.isDirectory &&
                (item.category == FileCategory.DOWNLOADS || StorageScannerEngine.isInDownloadsFolder(item.path)) &&
                !isPathHiddenNormalized(StorageScannerEngine.normalizePathKey(item.path), hiddenPaths)
            ) {
                val key = StorageScannerEngine.normalizePathKey(item.path)
                merged.putIfAbsent(key, item)
            }
        }

        val candidateDownloadDirs = buildList {
            add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
            add(File(realStorageRoot, Environment.DIRECTORY_DOWNLOADS))
            add(File(realStorageRoot, "Downloads"))
            add(LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.DOWNLOADED))
            scannerEngine.discoverStorageDevices()
                .filter { it.source == StorageSource.SD_CARD && it.mountPath.isNotBlank() }
                .forEach { dev ->
                    add(File(dev.mountPath, Environment.DIRECTORY_DOWNLOADS))
                    add(File(dev.mountPath, "Downloads"))
                }
        }.filter { it.exists() && it.isDirectory && it.canRead() }
            .distinctBy { StorageScannerEngine.safeCanonicalPath(it) }

        for (dlDir in candidateDownloadDirs) {
            val scanned = scannerEngine.scanAllStorage(
                customRoots = listOf(dlDir to StorageSource.LOCAL),
                includeMediaStore = false,
                favoritesLookup = { path -> isFavorite(path) },
                excludedPathsNormalized = hiddenPaths
            ).items
            for (item in scanned) {
                if (!item.isDirectory &&
                    !isPathHiddenNormalized(StorageScannerEngine.normalizePathKey(item.path), hiddenPaths)
                ) {
                    val key = StorageScannerEngine.normalizePathKey(
                        File(item.path).takeIf { it.exists() }?.let { StorageScannerEngine.safeCanonicalPath(it) } ?: item.path
                    )
                    merged.putIfAbsent(key, item)
                }
            }
        }

        merged.values.sortedBy { it.modifiedTime }
    }

    /**
     * Reads real downloaded files directly from Android's Downloads directories and MediaStore.Downloads
     * (supporting Android 13+ scoped storage and All Files access), deduplicated and sorted newest first.
     */
    suspend fun loadRealDownloadsFeed(
        targetPath: String,
        rootPath: String,
        includeHidden: Boolean
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val hiddenPaths = hiddenPathsProvider()
        val targetCanonical = StorageScannerEngine.safeCanonicalPath(File(targetPath.ifBlank { rootPath }))
        val rootCanonical = StorageScannerEngine.safeCanonicalPath(File(rootPath))
        val isAtRoot = targetCanonical == rootCanonical

        if (!isAtRoot) {
            val dir = File(targetPath)
            if (!dir.exists() || !dir.isDirectory || !dir.canRead()) {
                return@withContext emptyList()
            }
            return@withContext dir.listFiles()
                ?.filter { child ->
                    child.name != ".linkup_trash" &&
                        child.name != ".linkup_hidden" &&
                        (includeHidden || !child.name.startsWith(".")) &&
                        !isPathHiddenNormalized(
                            StorageScannerEngine.normalizePathKey(StorageScannerEngine.safeCanonicalPath(child)),
                            hiddenPaths
                        )
                }
                ?.map { mapToFileItem(it) }
                ?.sortedWith(
                    compareByDescending<FileItem> { it.isDirectory }
                        .thenByDescending { it.modifiedTime }
                        .thenBy { it.name.lowercase(java.util.Locale.ROOT) }
                )
                ?: emptyList()
        }

        val merged = LinkedHashMap<String, FileItem>()
        val candidateDownloadDirs = buildList {
            add(File(rootPath))
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)?.let { add(it) }
            add(File(realStorageRoot, Environment.DIRECTORY_DOWNLOADS))
            add(File(realStorageRoot, "Downloads"))
            add(LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.DOWNLOADED))
            scannerEngine.discoverStorageDevices()
                .filter { it.source == StorageSource.SD_CARD && it.mountPath.isNotBlank() }
                .forEach { dev ->
                    add(File(dev.mountPath, Environment.DIRECTORY_DOWNLOADS))
                    add(File(dev.mountPath, "Downloads"))
                }
        }.filter { it.exists() && it.isDirectory && it.canRead() }
            .distinctBy { StorageScannerEngine.safeCanonicalPath(it) }

        val visitedDirs = HashSet<String>()
        val queue = ArrayDeque<File>()
        candidateDownloadDirs.forEach { dir ->
            val canon = StorageScannerEngine.safeCanonicalPath(dir)
            if (visitedDirs.add(canon)) {
                queue.add(dir)
            }
        }

        while (queue.isNotEmpty()) {
            val currentDir = queue.removeFirst()
            val children = try {
                currentDir.listFiles()
            } catch (_: SecurityException) {
                null
            } ?: continue

            for (child in children) {
                val name = child.name
                if (name == ".linkup_trash" || name == ".linkup_hidden") continue
                if (!includeHidden && name.startsWith(".")) continue
                val childCanonical = StorageScannerEngine.safeCanonicalPath(child)
                val normKey = StorageScannerEngine.normalizePathKey(childCanonical)
                if (isPathHiddenNormalized(normKey, hiddenPaths)) continue

                if (child.isDirectory) {
                    if (child.canRead() && visitedDirs.add(childCanonical)) {
                        queue.add(child)
                    }
                } else {
                    merged.putIfAbsent(normKey, mapToFileItem(child))
                }
            }
        }

        val mediaItems = scannerEngine.queryDownloadsMediaStoreEntries(
            favoritesLookup = { path -> isFavorite(path) },
            excludedPathsNormalized = hiddenPaths
        )
        for (media in mediaItems) {
            if (!includeHidden && media.isHidden) continue
            val mediaFile = File(media.path)
            val normKey = StorageScannerEngine.normalizePathKey(
                if (mediaFile.exists()) StorageScannerEngine.safeCanonicalPath(mediaFile) else media.path
            )
            if (isPathHiddenNormalized(normKey, hiddenPaths)) continue
            val existing = merged[normKey]
            if (existing == null) {
                merged[normKey] = media
            } else if (existing.contentUriString.isNullOrBlank() && !media.contentUriString.isNullOrBlank()) {
                merged[normKey] = existing.copy(contentUriString = media.contentUriString)
            }
        }

        merged.values.sortedWith(
            compareByDescending<FileItem> { it.modifiedTime }
                .thenBy { it.name.lowercase(java.util.Locale.ROOT) }
        )
    }

    suspend fun findRecentlyModifiedFiles(
        limit: Int = 250,
        indexedPool: List<FileItem>? = null
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val hiddenPaths = hiddenPathsProvider()
        val pool = indexedPool?.takeIf { it.isNotEmpty() } ?: getPersistedIndex().ifEmpty { getAllFilesRecursive() }
        pool.asSequence()
            .filter {
                !it.isDirectory &&
                    !isPathHiddenNormalized(StorageScannerEngine.normalizePathKey(it.path), hiddenPaths) &&
                    (File(it.path).exists() || !it.contentUriString.isNullOrBlank())
            }
            .sortedByDescending { it.modifiedTime }
            .take(limit)
            .toList()
    }

    suspend fun findEmptyFolders(
        customRoots: List<Pair<File, StorageSource>>? = null
    ): List<EmptyFolderItem> = withContext(Dispatchers.IO) {
        scannerEngine.scanEmptyFolders(
            customRoots = customRoots,
            excludedPathsNormalized = hiddenPathsProvider()
        )
    }

    suspend fun deleteVerifiedEmptyFolders(paths: List<String>): Int = withContext(Dispatchers.IO) {
        var deletedCount = 0
        val deletedPaths = mutableListOf<String>()
        for (path in paths.distinct()) {
            val dir = File(path)
            val children = try {
                if (dir.exists() && dir.isDirectory && dir.canRead()) dir.listFiles() else null
            } catch (_: Exception) {
                null
            }
            // Strict safety check: NEVER delete unless truly empty (no hidden/nested files)
            if (children != null && children.isEmpty()) {
                val ok = runCatching { dir.delete() }.getOrDefault(false)
                if (ok) {
                    deletedCount++
                    deletedPaths.add(path)
                }
            }
        }
        if (deletedPaths.isNotEmpty()) {
            deletedPaths.chunked(450).forEach { chunk ->
                indexedFileDao?.deleteByPaths(chunk)
            }
        }
        deletedCount
    }

    fun getLargeFiles(minSizeBytes: Long = 100 * 1024): List<FileItem> {
        val pool = kotlinx.coroutines.runBlocking { getPersistedIndex() }.ifEmpty { getAllFilesRecursive() }
        return pool.filter { !it.isDirectory && it.sizeBytes >= minSizeBytes }
            .sortedByDescending { it.sizeBytes }
    }

    suspend fun getCategoryStorageBreakdownSuspend(): Map<FileCategory, Long> = withContext(Dispatchers.IO) {
        val result = LinkedHashMap<FileCategory, Long>()
        FileCategory.values().forEach { result[it] = 0L }
        val dao = indexedFileDao
        if (dao != null) {
            val rows = runCatching { dao.getCategoryAggregates() }.getOrDefault(emptyList())
            if (rows.isNotEmpty()) {
                rows.forEach { row ->
                    val cat = runCatching { FileCategory.valueOf(row.categoryName) }.getOrNull()
                    if (cat != null) {
                        result[cat] = (result[cat] ?: 0L) + row.totalBytes
                    }
                }
                cachedCategoryBreakdown = result
                return@withContext result
            }
        }
        val pool = getPersistedIndex().ifEmpty { getAllFilesRecursive() }
        pool.filter { !it.isDirectory }.forEach { item ->
            result[item.category] = (result[item.category] ?: 0L) + item.sizeBytes
        }
        cachedCategoryBreakdown = result
        result
    }

    fun getCategoryStorageBreakdown(): Map<FileCategory, Long> {
        val cached = cachedCategoryBreakdown
        if (cached.isNotEmpty()) return cached
        val result = LinkedHashMap<FileCategory, Long>()
        FileCategory.values().forEach { result[it] = 0L }
        val dao = indexedFileDao
        if (dao != null) {
            val rows = runCatching {
                kotlinx.coroutines.runBlocking { dao.getCategoryAggregates() }
            }.getOrDefault(emptyList())
            if (rows.isNotEmpty()) {
                rows.forEach { row ->
                    val cat = runCatching { FileCategory.valueOf(row.categoryName) }.getOrNull()
                    if (cat != null) {
                        result[cat] = (result[cat] ?: 0L) + row.totalBytes
                    }
                }
                cachedCategoryBreakdown = result
                return result
            }
        }
        return result
    }

    fun cleanCacheFiles(): Long {
        var freed = 0L
        val cacheDir = context.cacheDir
        cacheDir.listFiles()?.forEach { file ->
            freed += calculateDirOrFileSize(file)
            file.deleteRecursively()
        }
        return freed
    }

    private fun calculateDirOrFileSize(file: File): Long {
        if (!file.exists()) return 0L
        if (!file.isDirectory) return file.length()
        return file.listFiles()?.sumOf { calculateDirOrFileSize(it) } ?: 0L
    }

    suspend fun convertFileDetailed(
        sourcePath: String,
        targetFormat: String,
        targetSubdir: String? = null
    ): com.example.data.processing.ToolResult<File> = withContext(Dispatchers.IO) {
        val src = File(sourcePath)
        if (!src.exists() || !src.isFile || src.length() == 0L) {
            return@withContext com.example.data.processing.ToolResult.Error("Source file is missing or empty.")
        }
        val srcExt = src.extension.lowercase()
        val dstExt = targetFormat.trim().lowercase().trimStart('.')
        if (dstExt.isBlank()) {
            return@withContext com.example.data.processing.ToolResult.Error("Select a valid target format.")
        }
        if (normalizeFormatExt(srcExt) == normalizeFormatExt(dstExt)) {
            return@withContext com.example.data.processing.ToolResult.Error(
                "Choose a different format than .${srcExt.uppercase()}."
            )
        }
        val outDir = if (!targetSubdir.isNullOrBlank() &&
            !targetSubdir.equals("Auto (By File Type)", ignoreCase = true) &&
            !targetSubdir.equals("Linkup/Converted", ignoreCase = true) &&
            !targetSubdir.equals("Linkup/converted", ignoreCase = true)
        ) {
            val cleaned = targetSubdir.trim().trimStart('/')
            val candidate = if (targetSubdir.startsWith("/")) {
                File(targetSubdir).apply { if (!exists()) mkdirs() }
            } else {
                LinkupStorageManager.getSubfolder(context, cleaned)
            }
            if (candidate.exists() && candidate.canWrite()) candidate
            else LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.CONVERTED)
        } else {
            LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.CONVERTED)
        }
        val outFile = LinkupStorageManager.resolveUniqueFile(
            outDir,
            "${src.nameWithoutExtension}_converted.$dstExt"
        )

        val result: com.example.data.processing.ToolResult<File> = try {
            when {
                srcExt in IMAGE_CONVERSION_EXTS && dstExt in listOf("png", "jpg", "jpeg", "webp") -> {
                    val fmt = when (dstExt) {
                        "png" -> com.example.data.processing.ImageOutputFormat.PNG
                        "webp" -> com.example.data.processing.ImageOutputFormat.WEBP
                        else -> com.example.data.processing.ImageOutputFormat.JPEG
                    }
                    when (val imgRes = mediaEngine.processImage(
                        src,
                        outFile,
                        com.example.data.processing.ImageProcessConfig(format = fmt, quality = 92)
                    )) {
                        is com.example.data.processing.ToolResult.Success ->
                            com.example.data.processing.ToolResult.Success(outFile, imgRes.message, outFile)
                        is com.example.data.processing.ToolResult.Error -> imgRes
                    }
                }
                srcExt in IMAGE_CONVERSION_EXTS && dstExt == "pdf" -> {
                    when (val pdfRes = pdfEngine.imagesToPdf(listOf(src), outFile)) {
                        is com.example.data.processing.ToolResult.Success ->
                            com.example.data.processing.ToolResult.Success(outFile, pdfRes.message, outFile)
                        is com.example.data.processing.ToolResult.Error -> pdfRes
                    }
                }
                srcExt in TEXT_CONVERSION_EXTS && dstExt == "pdf" -> {
                    val text = src.readText()
                    when (val pdfRes = pdfEngine.textToPdf(src.nameWithoutExtension, text, outFile)) {
                        is com.example.data.processing.ToolResult.Success ->
                            com.example.data.processing.ToolResult.Success(outFile, pdfRes.message, outFile)
                        is com.example.data.processing.ToolResult.Error -> pdfRes
                    }
                }
                srcExt in TEXT_CONVERSION_EXTS && dstExt in listOf("txt", "md", "html") -> {
                    val text = src.readText()
                    val converted = if (dstExt == "html") {
                        val escapedTitle = escapeHtml(src.name)
                        val escapedBody = escapeHtml(text)
                        "<!doctype html><html><head><meta charset=\"utf-8\"><title>$escapedTitle</title></head>" +
                            "<body><pre>$escapedBody</pre></body></html>"
                    } else text
                    outFile.writeText(converted)
                    com.example.data.processing.ToolResult.Success(outFile, "Converted ${src.name} to .$dstExt", outFile)
                }
                srcExt == "pdf" && dstExt == "txt" -> {
                    when (val info = pdfEngine.inspectPdf(src)) {
                        is com.example.data.processing.ToolResult.Success -> {
                            val extracted = buildString {
                                for (p in 1..info.data.pageCount) {
                                    when (val pageTxt = pdfEngine.extractPageText(src, p)) {
                                        is com.example.data.processing.ToolResult.Success -> {
                                            if (pageTxt.data.isNotBlank()) {
                                                append("--- Page ").append(p).append(" ---\n")
                                                append(pageTxt.data).append("\n\n")
                                            }
                                        }
                                        is com.example.data.processing.ToolResult.Error -> {}
                                    }
                                }
                            }
                            if (extracted.isBlank()) {
                                com.example.data.processing.ToolResult.Error("PDF contains no embedded text layer to export as TXT.")
                            } else {
                                outFile.writeText(extracted)
                                com.example.data.processing.ToolResult.Success(outFile, "Extracted ${info.data.pageCount} PDF pages to ${outFile.name}", outFile)
                            }
                        }
                        is com.example.data.processing.ToolResult.Error -> info
                    }
                }
                srcExt == "pdf" && dstExt in listOf("png", "jpg", "jpeg") -> {
                    when (val rendered = pdfEngine.renderPageBitmap(src, pageIndexZeroBased = 0, targetWidthPx = 1440)) {
                        is com.example.data.processing.ToolResult.Success -> {
                            val bmp = rendered.data
                            try {
                                val compressFmt = if (dstExt == "png") {
                                    android.graphics.Bitmap.CompressFormat.PNG
                                } else {
                                    android.graphics.Bitmap.CompressFormat.JPEG
                                }
                                outFile.outputStream().use { os ->
                                    if (!bmp.compress(compressFmt, 92, os)) {
                                        throw IllegalStateException("Failed to encode page image.")
                                    }
                                }
                                if (!outFile.exists() || outFile.length() == 0L) {
                                    if (outFile.exists()) outFile.delete()
                                    com.example.data.processing.ToolResult.Error("Could not save converted image.")
                                } else {
                                    com.example.data.processing.ToolResult.Success(
                                        outFile,
                                        "Converted page 1 of ${src.name} to ${outFile.name}",
                                        outFile
                                    )
                                }
                            } catch (e: Exception) {
                                if (outFile.exists()) outFile.delete()
                                com.example.data.processing.ToolResult.Error("PDF image export failed: ${e.message ?: "Unknown error"}", e)
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }
                        is com.example.data.processing.ToolResult.Error -> rendered
                    }
                }
                srcExt in VIDEO_CONVERSION_EXTS && dstExt == "m4a" -> {
                    mediaEngine.extractAudioFromVideo(src, outFile)
                }
                srcExt in AUDIO_CONVERSION_EXTS && srcExt != "wav" && dstExt == "wav" -> {
                    mediaEngine.convertAudioToWav(src, outFile)
                }
                dstExt == "zip" && srcExt != "zip" -> {
                    when (val zipRes = archiveEngine.createZip(listOf(src), outFile)) {
                        is com.example.data.processing.ToolResult.Success ->
                            com.example.data.processing.ToolResult.Success(outFile, zipRes.message, outFile)
                        is com.example.data.processing.ToolResult.Error -> zipRes
                    }
                }
                else -> com.example.data.processing.ToolResult.Error(
                    "Unsupported conversion: .${srcExt.uppercase()} to .${dstExt.uppercase()}."
                )
            }
        } catch (e: Exception) {
            if (outFile.exists() && outFile.absolutePath != src.absolutePath) {
                outFile.delete()
            }
            com.example.data.processing.ToolResult.Error(
                "Conversion failed: ${e.message ?: "Could not process file"}",
                e
            )
        }

        if (result is com.example.data.processing.ToolResult.Success && outFile.exists()) {
            LinkupStorageManager.notifyMediaScanner(context, outFile)
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapToFileItem(outFile)))
        }
        result
    }

    private fun escapeHtml(raw: String): String {
        return raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }

    companion object {
        val IMAGE_CONVERSION_EXTS = setOf("png", "jpg", "jpeg", "webp", "bmp")
        val TEXT_CONVERSION_EXTS = setOf("txt", "md", "json", "csv", "log", "xml", "html", "htm")
        val VIDEO_CONVERSION_EXTS = setOf("mp4", "mkv", "mov", "3gp", "webm")
        val AUDIO_CONVERSION_EXTS = setOf("mp3", "m4a", "wav", "aac", "ogg", "flac", "amr", "opus")

        fun normalizeFormatExt(ext: String): String {
            return when (val clean = ext.trim().lowercase().trimStart('.')) {
                "jpeg" -> "jpg"
                "htm" -> "html"
                else -> clean
            }
        }

        fun getCompatibleTargetFormats(file: FileItem): List<String> {
            val rawExt = file.extension.ifBlank { File(file.path).extension }
            val ext = rawExt.trim().lowercase().trimStart('.')
            val normalized = normalizeFormatExt(ext)
            val candidates = when {
                ext in IMAGE_CONVERSION_EXTS -> listOf("png", "jpg", "webp", "pdf", "zip")
                ext in VIDEO_CONVERSION_EXTS -> listOf("m4a", "zip")
                ext in AUDIO_CONVERSION_EXTS -> if (ext == "wav") listOf("zip") else listOf("wav", "zip")
                ext == "pdf" -> listOf("txt", "png", "jpg", "zip")
                ext in TEXT_CONVERSION_EXTS -> listOf("pdf", "html", "md", "txt", "zip")
                else -> listOf("zip")
            }
            return candidates.filter { normalizeFormatExt(it) != normalized }
        }
    }

    suspend fun convertFile(sourcePath: String, targetFormat: String): Boolean {
        return convertFileDetailed(sourcePath, targetFormat) is com.example.data.processing.ToolResult.Success
    }

    suspend fun mergePdfs(files: List<FileItem>, outputName: String): Boolean {
        val docsDir = LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.EDITED)
        val outFile = LinkupStorageManager.resolveUniqueFile(docsDir, outputName, "pdf")
        val res = pdfEngine.mergePdfs(files.map { File(it.path) }, outFile)
        if (res is com.example.data.processing.ToolResult.Success && outFile.exists()) {
            LinkupStorageManager.notifyMediaScanner(context, outFile)
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapToFileItem(outFile)))
            return true
        }
        return false
    }

    suspend fun splitPdf(fileItem: FileItem, outputName: String, pageRangeSpec: String? = null): Boolean {
        val docsDir = LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.EDITED)
        val src = File(fileItem.path)
        if (!pageRangeSpec.isNullOrBlank()) {
            val outFile = LinkupStorageManager.resolveUniqueFile(docsDir, outputName, "pdf")
            val res = pdfEngine.extractPages(src, pageRangeSpec, outFile)
            if (res is com.example.data.processing.ToolResult.Success && outFile.exists()) {
                LinkupStorageManager.notifyMediaScanner(context, outFile)
                indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapToFileItem(outFile)))
                return true
            }
            return false
        }
        val res = pdfEngine.splitIntoIndividualPages(src, docsDir, outputName)
        if (res is com.example.data.processing.ToolResult.Success) {
            res.data.forEach { f ->
                LinkupStorageManager.notifyMediaScanner(context, f)
                indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapToFileItem(f)))
            }
            return res.data.isNotEmpty()
        }
        return false
    }

    suspend fun compressPdf(fileItem: FileItem): Boolean {
        val src = File(fileItem.path)
        val outDir = LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.COMPRESSED)
        val outFile = LinkupStorageManager.resolveUniqueFile(
            outDir,
            "${src.nameWithoutExtension}_compressed.pdf"
        )
        val res = pdfEngine.compressPdf(src, outFile)
        if (res is com.example.data.processing.ToolResult.Success && outFile.exists()) {
            LinkupStorageManager.notifyMediaScanner(context, outFile)
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapToFileItem(outFile)))
            return true
        }
        return false
    }

    suspend fun saveEditedImage(
        sourcePath: String,
        filterName: String,
        newName: String,
        config: com.example.data.processing.ImageProcessConfig? = null
    ): Boolean {
        val src = File(sourcePath)
        if (!src.exists()) return false
        val editedDir = LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.EDITED)
        val effectiveConfig = config ?: com.example.data.processing.ImageProcessConfig(
            filterName = filterName,
            format = when (File(newName).extension.lowercase()) {
                "png" -> com.example.data.processing.ImageOutputFormat.PNG
                "webp" -> com.example.data.processing.ImageOutputFormat.WEBP
                else -> com.example.data.processing.ImageOutputFormat.JPEG
            }
        )
        val outFile = LinkupStorageManager.resolveUniqueFile(
            editedDir,
            newName,
            effectiveConfig.format.ext
        )
        val res = mediaEngine.processImage(src, outFile, effectiveConfig)
        if (res is com.example.data.processing.ToolResult.Success && outFile.exists()) {
            LinkupStorageManager.notifyMediaScanner(context, outFile)
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapToFileItem(outFile)))
            return true
        }
        return false
    }

    fun cleanEmptyFolders(dir: File = realStorageRoot): Int {
        var count = 0
        val files = dir.listFiles() ?: return 0
        for (f in files) {
            if (f.isDirectory) {
                count += cleanEmptyFolders(f)
                val children = f.listFiles()
                if (children != null && children.isEmpty() && f.parentFile != null && f.parentFile != context.filesDir) {
                    if (f.delete()) count++
                }
            }
        }
        return count
    }

    suspend fun batchRenameFiles(directoryPath: String, findText: String, replaceWith: String): Int =
        withContext(Dispatchers.IO) {
            if (findText.isEmpty()) return@withContext 0
            var renamedCount = 0
            val dir = File(directoryPath)
            val files = dir.listFiles() ?: return@withContext 0
            for (f in files) {
                if (f.name.contains(findText)) {
                    val newName = f.name.replace(findText, replaceWith)
                    if (renameFile(f.absolutePath, newName)) {
                        renamedCount++
                    }
                }
            }
            renamedCount
        }

    fun calculateSha256(file: File): String {
        if (!file.exists() || !file.isFile) return ""
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { stream ->
                val buffer = ByteArray(8192)
                var bytesRead = stream.read(buffer)
                while (bytesRead != -1) {
                    md.update(buffer, 0, bytesRead)
                    bytesRead = stream.read(buffer)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            ""
        }
    }
}
