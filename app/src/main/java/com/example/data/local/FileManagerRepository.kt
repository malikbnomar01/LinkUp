package com.example.data.local

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDashboardStats
import com.example.data.model.StorageDevice
import com.example.data.model.StorageScanState
import com.example.data.model.StorageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

class FileManagerRepository(
    private val context: Context,
    private val indexedFileDao: IndexedFileDao? = null
) {

    val scannerEngine = StorageScannerEngine(context)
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

    suspend fun scanAndIndexAll(
        customRoots: List<Pair<File, StorageSource>>? = null,
        includeMediaStore: Boolean = customRoots == null,
        onProgress: (StorageScanState) -> Unit = {}
    ): ScannedStorageResult = withContext(Dispatchers.IO) {
        val hiddenPaths = hiddenPathsProvider()
        val result = scannerEngine.scanAllStorage(
            customRoots = customRoots,
            includeMediaStore = includeMediaStore,
            favoritesLookup = { path -> isFavorite(path) },
            excludedPathsNormalized = hiddenPaths,
            onProgress = onProgress
        )
        indexedFileDao?.replaceIndex(result.items.map { IndexedFileEntity.fromFileItem(it) })
        result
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
        val ext = if (file.isDirectory) "" else StorageScannerEngine.extractExtension(file.name)
        val mime = if (file.isDirectory) {
            "vnd.android.document/directory"
        } else {
            StorageScannerEngine.detectMimeType(file.name, ext, null)
        }
        val category = StorageScannerEngine.determineCategory(ext, mime, file.absolutePath, file.isDirectory)
        val isFav = isFavorite(file.absolutePath)
        return FileItem(
            id = file.absolutePath,
            name = file.name,
            path = file.absolutePath,
            sizeBytes = if (file.isDirectory) getFolderSize(file) else file.length(),
            modifiedTime = file.lastModified(),
            isDirectory = file.isDirectory,
            extension = ext,
            category = category,
            source = StorageSource.LOCAL,
            isFavorite = isFav,
            mimeType = mime,
            parentDirectory = file.parent ?: "",
            isHidden = file.name.startsWith(".")
        )
    }

    private fun getFolderSize(dir: File): Long {
        var size = 0L
        try {
            dir.listFiles()?.forEach { child ->
                size += if (child.isDirectory) 0L else child.length()
            }
        } catch (_: Exception) {}
        return size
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
        val indexed = kotlinx.coroutines.runBlocking {
            indexedFileDao?.getAllSnapshot()
        }
        return if (!indexed.isNullOrEmpty()) {
            indexed
                .asSequence()
                .filter { !it.isDirectory }
                .filter { !isPathHiddenNormalized(StorageScannerEngine.normalizePathKey(it.path), hiddenPaths) }
                .sortedByDescending { it.modifiedTime }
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
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapToFileItem(folder)))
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
                indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapToFileItem(file)))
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
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapToFileItem(target)))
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
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapToFileItem(dest)))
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
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapToFileItem(dest)))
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
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapToFileItem(dest)))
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
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapToFileItem(outZip)))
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
                    indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapToFileItem(extracted)))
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

    fun getLargeFiles(minSizeBytes: Long = 100 * 1024): List<FileItem> {
        val pool = kotlinx.coroutines.runBlocking { getPersistedIndex() }.ifEmpty { getAllFilesRecursive() }
        return pool.filter { !it.isDirectory && it.sizeBytes >= minSizeBytes }
            .sortedByDescending { it.sizeBytes }
    }

    fun getCategoryStorageBreakdown(): Map<FileCategory, Long> {
        val result = LinkedHashMap<FileCategory, Long>()
        FileCategory.values().forEach { result[it] = 0L }
        val pool = kotlinx.coroutines.runBlocking { getPersistedIndex() }.ifEmpty { getAllFilesRecursive() }
        pool.filter { !it.isDirectory }.forEach { item ->
            result[item.category] = (result[item.category] ?: 0L) + item.sizeBytes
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
        val outDir = if (!targetSubdir.isNullOrBlank() &&
            !targetSubdir.equals("Auto (By File Type)", ignoreCase = true) &&
            !targetSubdir.equals("Linkup/Converted", ignoreCase = true)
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

        val imageExts = setOf("png", "jpg", "jpeg", "webp", "bmp")
        val textExts = setOf("txt", "md", "json", "csv", "log", "xml", "html", "htm")

        val result: com.example.data.processing.ToolResult<File> = when {
            srcExt in imageExts && dstExt in listOf("png", "jpg", "jpeg", "webp") -> {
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
            srcExt in imageExts && dstExt == "pdf" -> {
                when (val pdfRes = pdfEngine.imagesToPdf(listOf(src), outFile)) {
                    is com.example.data.processing.ToolResult.Success ->
                        com.example.data.processing.ToolResult.Success(outFile, pdfRes.message, outFile)
                    is com.example.data.processing.ToolResult.Error -> pdfRes
                }
            }
            srcExt in textExts && dstExt == "pdf" -> {
                val text = src.readText()
                when (val pdfRes = pdfEngine.textToPdf(src.nameWithoutExtension, text, outFile)) {
                    is com.example.data.processing.ToolResult.Success ->
                        com.example.data.processing.ToolResult.Success(outFile, pdfRes.message, outFile)
                    is com.example.data.processing.ToolResult.Error -> pdfRes
                }
            }
            srcExt in textExts && dstExt in listOf("txt", "md", "html") -> {
                val text = src.readText()
                val converted = if (dstExt == "html") {
                    "<!doctype html><html><head><meta charset=\"utf-8\"><title>${src.name}</title></head>" +
                        "<body><pre>${text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")}</pre></body></html>"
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
            srcExt in setOf("mp4", "mkv", "mov", "3gp", "webm") && dstExt == "m4a" -> {
                mediaEngine.extractAudioFromVideo(src, outFile)
            }
            dstExt == "zip" -> {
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

        if (result is com.example.data.processing.ToolResult.Success && outFile.exists()) {
            LinkupStorageManager.notifyMediaScanner(context, outFile)
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(mapToFileItem(outFile)))
        }
        result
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
