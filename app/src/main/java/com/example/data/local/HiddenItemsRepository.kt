package com.example.data.local

import android.content.Context
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class HiddenItemRecord(
    val id: String,
    val displayName: String,
    val originalPath: String,
    val originalParentPath: String,
    val hiddenPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val mimeType: String,
    val categoryName: String,
    val hiddenAtMs: Long,
    val childCount: Int = 0,
    val isDeviceDotHidden: Boolean = false
) {
    val itemTypeLabel: String
        get() = if (isDirectory) {
            "Folder"
        } else {
            val cat = runCatching { FileCategory.valueOf(categoryName) }.getOrNull()
            when (cat) {
                FileCategory.IMAGES -> "Image"
                FileCategory.VIDEOS -> "Video"
                FileCategory.AUDIO -> "Audio"
                FileCategory.PDF -> "PDF"
                FileCategory.DOCUMENTS -> "Document"
                FileCategory.ARCHIVES -> "Archive"
                FileCategory.APK -> "APK"
                else -> {
                    val ext = displayName.substringAfterLast('.', "").uppercase()
                    if (ext.isNotBlank()) "$ext File" else "File"
                }
            }
        }

    val formattedSize: String
        get() = com.example.data.model.StorageDevice.formatBytes(sizeBytes)

    fun toFileItem(): FileItem {
        val ext = if (isDirectory) "" else StorageScannerEngine.extractExtension(displayName)
        val cat = runCatching { FileCategory.valueOf(categoryName) }.getOrDefault(FileCategory.OTHER)
        return FileItem(
            id = hiddenPath,
            name = displayName,
            path = hiddenPath,
            sizeBytes = sizeBytes,
            modifiedTime = hiddenAtMs,
            isDirectory = isDirectory,
            extension = ext,
            category = cat,
            mimeType = mimeType,
            parentDirectory = originalParentPath,
            isHidden = true
        )
    }
}

sealed class HideActionOutcome {
    data class Hidden(val record: HiddenItemRecord) : HideActionOutcome()
    data class ScopedStorageRestricted(
        val itemName: String,
        val reason: String,
        val intentSender: IntentSender? = null
    ) : HideActionOutcome()
    data class Error(val message: String) : HideActionOutcome()
}

data class HideBatchSummary(
    val hiddenRecords: List<HiddenItemRecord>,
    val restrictedItems: List<HideActionOutcome.ScopedStorageRestricted>,
    val errors: List<String>
)

sealed class UnhideActionOutcome {
    data class Restored(val restoredFile: File, val wasRenamedDueToCollision: Boolean) : UnhideActionOutcome()
    data class Error(val message: String) : UnhideActionOutcome()
}

class HiddenItemsRepository(
    private val context: Context,
    private val indexedFileDao: IndexedFileDao?,
    private val fileRepository: FileManagerRepository,
    deferInitialDiskLoad: Boolean = false
) {
    private val mutex = Mutex()
    private val registryFile: File by lazy {
        File(context.filesDir, ".linkup_hidden_registry.json")
    }
    private val appHiddenRoot: File by lazy {
        File(context.filesDir, ".linkup_hidden").apply {
            if (!exists()) mkdirs()
            ensureNoMediaFile(this)
        }
    }

    private val _hiddenItems = MutableStateFlow<List<HiddenItemRecord>>(emptyList())
    val hiddenItems: Flow<List<HiddenItemRecord>> = _hiddenItems.asStateFlow()

    private val _scannedHiddenItems = MutableStateFlow<List<HiddenItemRecord>>(emptyList())
    val allHiddenItems: Flow<List<HiddenItemRecord>> = combine(_hiddenItems, _scannedHiddenItems) { managed, scanned ->
        val managedOrigKeys = managed.map { StorageScannerEngine.normalizePathKey(it.originalPath) }.toSet()
        val managedHiddenKeys = managed.map { StorageScannerEngine.normalizePathKey(it.hiddenPath) }.toSet()
        val filteredScanned = scanned.filter { s ->
            val key = StorageScannerEngine.normalizePathKey(s.hiddenPath)
            key !in managedOrigKeys && key !in managedHiddenKeys
        }
        (managed + filteredScanned).distinctBy { StorageScannerEngine.normalizePathKey(it.hiddenPath) }
    }

    init {
        if (!deferInitialDiskLoad) {
            loadFromDiskSync()
        }
    }

    fun getHiddenSnapshot(): List<HiddenItemRecord> = _hiddenItems.value

    fun getHiddenOriginalPathsNormalized(): Set<String> {
        return _hiddenItems.value.map { StorageScannerEngine.normalizePathKey(it.originalPath) }.toSet()
    }

    fun isPathHidden(path: String): Boolean {
        val norm = StorageScannerEngine.normalizePathKey(path)
        return _hiddenItems.value.any { record ->
            val origNorm = StorageScannerEngine.normalizePathKey(record.originalPath)
            norm == origNorm || (record.isDirectory && norm.startsWith("$origNorm/"))
        }
    }

    suspend fun scanDeviceHiddenItems(customRoots: List<File>? = null): List<HiddenItemRecord> = withContext(Dispatchers.IO) {
        if (customRoots == null && !com.example.util.StoragePermissionHelper.hasStoragePermission(context)) {
            _scannedHiddenItems.value = emptyList()
            return@withContext emptyList()
        }

        val roots = (customRoots ?: runCatching {
            StorageScannerEngine(context).discoverStorageDevices().mapNotNull { device ->
                device.mountPath.takeIf { it.isNotBlank() }?.let(::File)
            }
        }.getOrDefault(emptyList()).ifEmpty { listOf(fileRepository.realStorageRoot) })
            .filter { it.exists() && it.isDirectory && it.canRead() }

        val discovered = mutableListOf<HiddenItemRecord>()
        val visitedDirs = HashSet<String>()
        val queue = ArrayDeque<File>()
        roots.forEach { queue.add(it) }

        val excludedDirNames = setOf(".linkup_hidden", ".linkup_trash", "lost+found")
        val maxEntriesToInspect = 30_000
        var inspectedCount = 0

        while (queue.isNotEmpty() && inspectedCount < maxEntriesToInspect) {
            val dir = queue.removeFirst()
            val canonical = StorageScannerEngine.safeCanonicalPath(dir)
            if (!visitedDirs.add(canonical)) continue

            val children = try {
                dir.listFiles()
            } catch (_: SecurityException) {
                null
            } catch (_: Exception) {
                null
            } ?: continue

            for (child in children) {
                inspectedCount++
                if (inspectedCount > maxEntriesToInspect) break
                val name = child.name
                if (name == "." || name == ".." || excludedDirNames.contains(name)) continue
                val childCanonical = StorageScannerEngine.safeCanonicalPath(child)
                val normPath = childCanonical.replace('\\', '/')
                if (normPath.contains("/Android/data") || normPath.contains("/Android/obb")) continue

                val isHiddenEntry = name.startsWith(".")
                if (isHiddenEntry) {
                    val isDir = child.isDirectory
                    val (sizeBytes, childCount) = if (isDir) {
                        calculateBoundedFolderStats(child)
                    } else {
                        (try { child.length() } catch (_: Exception) { 0L }) to 0
                    }
                    val ext = if (isDir) "" else StorageScannerEngine.extractExtension(name)
                    val mime = if (isDir) {
                        "vnd.android.document/directory"
                    } else {
                        StorageScannerEngine.detectMimeType(name, ext, null)
                    }
                    val cat = StorageScannerEngine.determineCategory(ext, mime, child.absolutePath, isDir)
                    discovered.add(
                        HiddenItemRecord(
                            id = "fs:$childCanonical",
                            displayName = name,
                            originalPath = child.absolutePath,
                            originalParentPath = child.parentFile?.absolutePath ?: "",
                            hiddenPath = child.absolutePath,
                            isDirectory = isDir,
                            sizeBytes = sizeBytes,
                            mimeType = mime,
                            categoryName = cat.name,
                            hiddenAtMs = child.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
                            childCount = childCount,
                            isDeviceDotHidden = true
                        )
                    )
                }

                if (child.isDirectory && child.canRead() && !visitedDirs.contains(childCanonical)) {
                    queue.add(child)
                }
            }
        }

        val sorted = discovered.sortedWith(compareBy({ !it.isDirectory }, { it.displayName.lowercase() }))
        _scannedHiddenItems.value = sorted
        sorted
    }

    fun clearScannedHiddenItems() {
        _scannedHiddenItems.value = emptyList()
    }

    suspend fun reloadAndReconcile() = withContext(Dispatchers.IO) {
        mutex.withLock {
            loadFromDiskSync()
            val valid = _hiddenItems.value.filter { File(it.hiddenPath).exists() }
            if (valid.size != _hiddenItems.value.size) {
                saveToDiskSync(valid)
            }
            for (record in valid) {
                indexedFileDao?.deleteByPath(record.originalPath)
                if (record.isDirectory) {
                    indexedFileDao?.deleteByPathPrefix("${record.originalPath.trimEnd('/')}/")
                }
            }
        }
    }

    suspend fun hideItems(items: List<FileItem>): HideBatchSummary = withContext(Dispatchers.IO) {
        if (items.isEmpty()) {
            return@withContext HideBatchSummary(emptyList(), emptyList(), emptyList())
        }
        val sortedByDepth = items.distinctBy { it.path }
            .sortedBy { it.path.trimEnd('/').count { c -> c == '/' } }
        val deduplicated = mutableListOf<FileItem>()
        val selectedDirs = mutableListOf<String>()
        for (item in sortedByDepth) {
            val clean = item.path.trimEnd('/')
            if (selectedDirs.any { d -> clean == d || clean.startsWith("$d/") }) continue
            deduplicated.add(item)
            if (item.isDirectory) selectedDirs.add(clean)
        }

        val hidden = mutableListOf<HiddenItemRecord>()
        val restricted = mutableListOf<HideActionOutcome.ScopedStorageRestricted>()
        val errors = mutableListOf<String>()

        for (item in deduplicated) {
            when (val res = hideSingleItem(item)) {
                is HideActionOutcome.Hidden -> hidden.add(res.record)
                is HideActionOutcome.ScopedStorageRestricted -> restricted.add(res)
                is HideActionOutcome.Error -> errors.add(res.message)
            }
        }
        HideBatchSummary(hidden, restricted, errors)
    }

    suspend fun hideSingleItem(item: FileItem): HideActionOutcome = withContext(Dispatchers.IO) {
        mutex.withLock {
            val src = File(item.path)
            if (!src.exists() && item.contentUriString.isNullOrBlank()) {
                return@withLock HideActionOutcome.Error("File not found: ${item.name}")
            }

            val normOrig = StorageScannerEngine.normalizePathKey(item.path)
            if (_hiddenItems.value.any { StorageScannerEngine.normalizePathKey(it.originalPath) == normOrig }) {
                return@withLock HideActionOutcome.Error("${item.name} is already hidden.")
            }

            val entryId = UUID.randomUUID().toString()
            val containerDir = selectHiddenContainerForSource(src, entryId)
                ?: return@withLock HideActionOutcome.Error("Cannot allocate hidden storage directory.")

            val hiddenDest = File(containerDir, src.name.ifBlank { item.name })
            val isDir = if (src.exists()) src.isDirectory else item.isDirectory
            val origParent = src.parentFile?.absolutePath ?: item.parentDirectory.ifBlank { fileRepository.getRootPath() }
            val (sizeBytes, childCount) = if (src.exists()) {
                calculateStats(src)
            } else {
                item.sizeBytes to 0
            }

            var moved = false
            if (src.exists()) {
                moved = try {
                    src.renameTo(hiddenDest)
                } catch (_: SecurityException) {
                    false
                } catch (_: Exception) {
                    false
                }
            }

            if (!moved) {
                val copied = try {
                    when {
                        src.exists() && src.isDirectory -> src.copyRecursively(hiddenDest, overwrite = true)
                        src.exists() -> {
                            src.inputStream().use { input ->
                                hiddenDest.outputStream().use { output -> input.copyTo(output) }
                            }
                            true
                        }
                        !item.contentUriString.isNullOrBlank() -> {
                            val uri = Uri.parse(item.contentUriString)
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                hiddenDest.outputStream().use { output -> input.copyTo(output) }
                            } != null
                        }
                        else -> false
                    }
                } catch (_: Exception) {
                    false
                }

                if (!copied || !hiddenDest.exists()) {
                    containerDir.deleteRecursively()
                    return@withLock HideActionOutcome.ScopedStorageRestricted(
                        itemName = item.name,
                        reason = "Android storage permissions blocked reading '${item.name}'. Grant All Files Access to hide this item."
                    )
                }

                // Now remove original so it disappears from normal storage without losing original contents
                var originalRemoved = false
                if (src.exists()) {
                    originalRemoved = try {
                        if (src.isDirectory) src.deleteRecursively() else src.delete()
                    } catch (_: SecurityException) {
                        false
                    } catch (_: Exception) {
                        false
                    }
                }

                if (!originalRemoved && !item.contentUriString.isNullOrBlank()) {
                    try {
                        val uri = Uri.parse(item.contentUriString)
                        originalRemoved = context.contentResolver.delete(uri, null, null) > 0
                    } catch (sec: SecurityException) {
                        containerDir.deleteRecursively()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val pending = MediaStore.createDeleteRequest(
                                context.contentResolver,
                                listOf(Uri.parse(item.contentUriString))
                            )
                            return@withLock HideActionOutcome.ScopedStorageRestricted(
                                itemName = item.name,
                                reason = "Android Scoped Storage requires All Files Access or OS confirmation to hide '${item.name}'.",
                                intentSender = pending.intentSender
                            )
                        }
                        return@withLock HideActionOutcome.ScopedStorageRestricted(
                            itemName = item.name,
                            reason = "Android Scoped Storage blocked removing the original '${item.name}'. Grant All Files Access to hide items in shared storage."
                        )
                    } catch (_: Exception) {
                        originalRemoved = false
                    }
                }

                if (!originalRemoved) {
                    containerDir.deleteRecursively()
                    return@withLock HideActionOutcome.ScopedStorageRestricted(
                        itemName = item.name,
                        reason = "Android Scoped Storage prevented moving '${item.name}' from shared storage. Grant All Files Access in Android Settings to hide files and folders here."
                    )
                }
            }

            val record = HiddenItemRecord(
                id = entryId,
                displayName = hiddenDest.name,
                originalPath = item.path,
                originalParentPath = origParent,
                hiddenPath = hiddenDest.absolutePath,
                isDirectory = isDir,
                sizeBytes = sizeBytes,
                mimeType = item.mimeType,
                categoryName = item.category.name,
                hiddenAtMs = System.currentTimeMillis(),
                childCount = childCount
            )
            val updated = listOf(record) + _hiddenItems.value.filterNot { it.id == record.id }
            saveToDiskSync(updated)

            indexedFileDao?.deleteByPath(item.path)
            if (isDir) {
                indexedFileDao?.deleteByPathPrefix("${item.path.trimEnd('/')}/")
            }
            notifyMediaScanner(item.path)

            HideActionOutcome.Hidden(record)
        }
    }

    suspend fun unhideItem(
        record: HiddenItemRecord,
        overrideTargetParent: File? = null
    ): UnhideActionOutcome = withContext(Dispatchers.IO) {
        mutex.withLock {
            val hiddenFile = File(record.hiddenPath)
            if (!hiddenFile.exists()) {
                if (record.isDeviceDotHidden) {
                    _scannedHiddenItems.value = _scannedHiddenItems.value.filterNot { it.id == record.id }
                } else {
                    saveToDiskSync(_hiddenItems.value.filterNot { it.id == record.id })
                }
                return@withLock UnhideActionOutcome.Error("Hidden source no longer exists on disk.")
            }

            if (record.isDeviceDotHidden) {
                val visibleName = hiddenFile.name.trimStart('.')
                if (visibleName.isEmpty()) {
                    return@withLock UnhideActionOutcome.Error("Cannot reveal '${record.displayName}' because stripping leading dots produces an empty name.")
                }
                val destParent = overrideTargetParent ?: hiddenFile.parentFile ?: File(record.originalParentPath)
                if (!destParent.exists() && !destParent.mkdirs()) {
                    return@withLock UnhideActionOutcome.Error(
                        "Cannot access destination directory '${destParent.absolutePath}'."
                    )
                }
                if (!destParent.canWrite()) {
                    return@withLock UnhideActionOutcome.Error(
                        "Destination directory '${destParent.name}' is read-only under Android storage permissions."
                    )
                }
                val rawTarget = File(destParent, visibleName)
                val hadCollision = rawTarget.exists()
                val finalTarget = if (hadCollision) resolveUniqueTarget(destParent, visibleName) else rawTarget
                val restored = moveFileOrDir(hiddenFile, finalTarget)
                if (!restored || !finalTarget.exists()) {
                    return@withLock UnhideActionOutcome.Error("Failed to reveal '${record.displayName}'.")
                }
                val oldPrefix = "${StorageScannerEngine.safeCanonicalPath(hiddenFile).trimEnd('/')}/"
                _scannedHiddenItems.value = _scannedHiddenItems.value.filterNot {
                    it.id == record.id || (record.isDirectory && StorageScannerEngine.safeCanonicalPath(File(it.hiddenPath)).startsWith(oldPrefix))
                }
                fileRepository.registerOutputFile(finalTarget)
                notifyMediaScanner(finalTarget.absolutePath)
                return@withLock UnhideActionOutcome.Restored(finalTarget, hadCollision)
            }

            val destParent = overrideTargetParent ?: File(record.originalParentPath)
            if (!destParent.exists() && !destParent.mkdirs()) {
                return@withLock UnhideActionOutcome.Error(
                    "Cannot access destination directory '${destParent.absolutePath}'. Grant storage permissions or choose another folder via Move."
                )
            }
            if (!destParent.canWrite()) {
                return@withLock UnhideActionOutcome.Error(
                    "Destination directory '${destParent.name}' is read-only under Android storage permissions. Use Move to choose a writable folder."
                )
            }

            val rawTarget = File(destParent, record.displayName)
            val hadCollision = rawTarget.exists()
            val finalTarget = if (hadCollision) {
                resolveUniqueTarget(destParent, record.displayName)
            } else {
                rawTarget
            }

            val restored = moveFileOrDir(hiddenFile, finalTarget)
            if (!restored || !finalTarget.exists()) {
                return@withLock UnhideActionOutcome.Error("Failed to restore '${record.displayName}' to ${destParent.name}.")
            }

            // Clean UUID container if empty
            val container = hiddenFile.parentFile
            if (container != null && container.name == record.id && container.listFiles().isNullOrEmpty()) {
                container.delete()
            }

            saveToDiskSync(_hiddenItems.value.filterNot { it.id == record.id })
            fileRepository.registerOutputFile(finalTarget)
            notifyMediaScanner(finalTarget.absolutePath)

            UnhideActionOutcome.Restored(finalTarget, hadCollision)
        }
    }

    suspend fun renameHiddenItem(record: HiddenItemRecord, newName: String): ToolResultCompat<HiddenItemRecord> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val trimmed = newName.trim()
                if (trimmed.isEmpty() || trimmed.contains('/') || trimmed.contains('\\')) {
                    return@withLock ToolResultCompat.Error("Enter a valid filename without slashes.")
                }
                val hiddenFile = File(record.hiddenPath)
                if (!hiddenFile.exists()) {
                    return@withLock ToolResultCompat.Error("Hidden item not found on disk.")
                }
                val parentContainer = hiddenFile.parentFile
                    ?: return@withLock ToolResultCompat.Error("Invalid hidden container.")
                val newHiddenFile = File(parentContainer, trimmed)
                if (newHiddenFile.exists()) {
                    return@withLock ToolResultCompat.Error("An item named '$trimmed' already exists.")
                }
                val renamed = hiddenFile.renameTo(newHiddenFile)
                if (!renamed) {
                    return@withLock ToolResultCompat.Error("Could not rename '${record.displayName}'.")
                }

                val newOriginalPath = File(record.originalParentPath, trimmed).absolutePath
                val ext = if (record.isDirectory) "" else StorageScannerEngine.extractExtension(trimmed)
                val mime = if (record.isDirectory) record.mimeType else StorageScannerEngine.detectMimeType(trimmed, ext, null)
                val cat = StorageScannerEngine.determineCategory(ext, mime, newOriginalPath, record.isDirectory)

                if (record.isDeviceDotHidden) {
                    val newCanonical = StorageScannerEngine.safeCanonicalPath(newHiddenFile)
                    val updatedRecord = record.copy(
                        id = "fs:$newCanonical",
                        displayName = trimmed,
                        hiddenPath = newHiddenFile.absolutePath,
                        originalPath = newHiddenFile.absolutePath,
                        mimeType = mime,
                        categoryName = cat.name
                    )
                    _scannedHiddenItems.value = if (trimmed.startsWith(".")) {
                        _scannedHiddenItems.value.map { if (it.id == record.id) updatedRecord else it }
                    } else {
                        _scannedHiddenItems.value.filterNot { it.id == record.id }
                    }
                    notifyMediaScanner(newHiddenFile.absolutePath)
                    return@withLock ToolResultCompat.Success(updatedRecord, "Renamed to $trimmed")
                }

                val updatedRecord = record.copy(
                    displayName = trimmed,
                    hiddenPath = newHiddenFile.absolutePath,
                    originalPath = newOriginalPath,
                    mimeType = mime,
                    categoryName = cat.name
                )
                saveToDiskSync(_hiddenItems.value.map { if (it.id == record.id) updatedRecord else it })
                ToolResultCompat.Success(updatedRecord, "Renamed to $trimmed")
            }
        }

    suspend fun moveHiddenItem(
        record: HiddenItemRecord,
        targetFolder: File,
        keepHidden: Boolean
    ): ToolResultCompat<String> {
        if (record.isDeviceDotHidden) {
            return if (keepHidden) {
                withContext(Dispatchers.IO) {
                    mutex.withLock {
                        val hiddenFile = File(record.hiddenPath)
                        if (!hiddenFile.exists()) {
                            return@withLock ToolResultCompat.Error("Hidden item not found on disk.")
                        }
                        if (!targetFolder.exists() && !targetFolder.mkdirs()) {
                            return@withLock ToolResultCompat.Error("Invalid target folder.")
                        }
                        val targetName = if (record.displayName.startsWith(".")) record.displayName else ".${record.displayName}"
                        val dest = resolveUniqueTarget(targetFolder, targetName)
                        if (!moveFileOrDir(hiddenFile, dest)) {
                            return@withLock ToolResultCompat.Error("Could not move '${record.displayName}'.")
                        }
                        val newCanonical = StorageScannerEngine.safeCanonicalPath(dest)
                        val updated = record.copy(
                            id = "fs:$newCanonical",
                            displayName = dest.name,
                            originalParentPath = targetFolder.absolutePath,
                            originalPath = dest.absolutePath,
                            hiddenPath = dest.absolutePath
                        )
                        _scannedHiddenItems.value = _scannedHiddenItems.value.map { if (it.id == record.id) updated else it }
                        ToolResultCompat.Success(dest.absolutePath, "Moved '${dest.name}' to ${targetFolder.name}")
                    }
                }
            } else {
                when (val res = unhideItem(record, overrideTargetParent = targetFolder)) {
                    is UnhideActionOutcome.Restored -> ToolResultCompat.Success(
                        res.restoredFile.absolutePath,
                        "Moved '${res.restoredFile.name}' to ${targetFolder.name}"
                    )
                    is UnhideActionOutcome.Error -> ToolResultCompat.Error(res.message)
                }
            }
        }
        return if (keepHidden) {
            withContext(Dispatchers.IO) {
                mutex.withLock {
                    if (!targetFolder.exists() && !targetFolder.mkdirs()) {
                        return@withLock ToolResultCompat.Error("Invalid target folder.")
                    }
                    val updated = record.copy(
                        originalParentPath = targetFolder.absolutePath,
                        originalPath = File(targetFolder, record.displayName).absolutePath
                    )
                    saveToDiskSync(_hiddenItems.value.map { if (it.id == record.id) updated else it })
                    ToolResultCompat.Success(
                        updated.originalPath,
                        "Updated restore location to ${targetFolder.absolutePath}"
                    )
                }
            }
        } else {
            when (val res = unhideItem(record, overrideTargetParent = targetFolder)) {
                is UnhideActionOutcome.Restored -> ToolResultCompat.Success(
                    res.restoredFile.absolutePath,
                    "Moved '${res.restoredFile.name}' to ${targetFolder.name}"
                )
                is UnhideActionOutcome.Error -> ToolResultCompat.Error(res.message)
            }
        }
    }

    suspend fun deleteHiddenItemPermanently(record: HiddenItemRecord): ToolResultCompat<Unit> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val hiddenFile = File(record.hiddenPath)
                val deleted = if (hiddenFile.exists()) {
                    if (hiddenFile.isDirectory) hiddenFile.deleteRecursively() else hiddenFile.delete()
                } else {
                    true
                }
                if (!deleted) {
                    return@withLock ToolResultCompat.Error("Could not delete '${record.displayName}'.")
                }
                if (record.isDeviceDotHidden) {
                    val prefix = "${StorageScannerEngine.safeCanonicalPath(hiddenFile).trimEnd('/')}/"
                    _scannedHiddenItems.value = _scannedHiddenItems.value.filterNot {
                        it.id == record.id || (record.isDirectory && StorageScannerEngine.safeCanonicalPath(File(it.hiddenPath)).startsWith(prefix))
                    }
                    notifyMediaScanner(hiddenFile.absolutePath)
                    return@withLock ToolResultCompat.Success(Unit, "Permanently deleted ${record.displayName}")
                }
                val container = hiddenFile.parentFile
                if (container != null && container.name == record.id && container.listFiles().isNullOrEmpty()) {
                    container.delete()
                }
                saveToDiskSync(_hiddenItems.value.filterNot { it.id == record.id })
                ToolResultCompat.Success(Unit, "Permanently deleted ${record.displayName}")
            }
        }

    fun listHiddenFolderChildren(folderRecord: HiddenItemRecord): List<FileItem> {
        val dir = File(folderRecord.hiddenPath)
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.map { fileRepository.mapToFileItem(it).copy(isHidden = true) }
            ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
            ?: emptyList()
    }

    private fun selectHiddenContainerForSource(source: File, entryId: String): File? {
        // Prefer volume-local .linkup_hidden for fast O(1) atomic rename on shared storage
        val root = fileRepository.realStorageRoot
        val srcCanonical = StorageScannerEngine.safeCanonicalPath(source)
        val rootCanonical = StorageScannerEngine.safeCanonicalPath(root)
        val baseHiddenDir = if (srcCanonical.startsWith("$rootCanonical/") || srcCanonical == rootCanonical) {
            val sharedHidden = File(root, ".linkup_hidden")
            val ready = (sharedHidden.exists() || sharedHidden.mkdirs()) && sharedHidden.canWrite()
            if (ready) {
                ensureNoMediaFile(sharedHidden)
                sharedHidden
            } else {
                appHiddenRoot
            }
        } else {
            appHiddenRoot
        }

        val container = File(baseHiddenDir, entryId)
        return if (container.exists() || container.mkdirs()) container else null
    }

    private fun ensureNoMediaFile(dir: File) {
        try {
            val nomedia = File(dir, ".nomedia")
            if (!nomedia.exists()) nomedia.createNewFile()
        } catch (_: Exception) {}
    }

    private fun moveFileOrDir(src: File, dest: File): Boolean {
        if (src.renameTo(dest)) return true
        val copied = try {
            if (src.isDirectory) {
                src.copyRecursively(dest, overwrite = false)
            } else {
                src.inputStream().use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
                true
            }
        } catch (_: Exception) {
            false
        }
        if (copied && dest.exists()) {
            if (src.isDirectory) src.deleteRecursively() else src.delete()
            return true
        }
        return false
    }

    private fun resolveUniqueTarget(parent: File, name: String): File {
        var candidate = File(parent, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(parent, "${base}_restored_$counter$ext")
            counter++
        }
        return candidate
    }

    private fun calculateBoundedFolderStats(dir: File, maxEntries: Int = 500): Pair<Long, Int> {
        if (!dir.exists() || !dir.isDirectory) return 0L to 0
        var total = 0L
        var count = 0
        val stack = ArrayDeque<File>()
        stack.add(dir)
        while (stack.isNotEmpty() && count < maxEntries) {
            val current = stack.removeLast()
            val children = try { current.listFiles() } catch (_: Exception) { null } ?: continue
            for (entry in children) {
                count++
                if (entry.isDirectory) {
                    stack.add(entry)
                } else {
                    total += try { entry.length() } catch (_: Exception) { 0L }
                }
                if (count >= maxEntries) break
            }
        }
        return total to count
    }

    private fun calculateStats(file: File): Pair<Long, Int> {
        if (!file.exists()) return 0L to 0
        if (!file.isDirectory) return file.length() to 0
        var total = 0L
        var count = 0
        file.walkTopDown().forEach { entry ->
            if (entry != file) {
                count++
                if (entry.isFile) total += entry.length()
            }
        }
        return total to count
    }

    private fun notifyMediaScanner(path: String) {
        try {
            MediaScannerConnection.scanFile(context, arrayOf(path), null, null)
        } catch (_: Exception) {}
    }

    private fun loadFromDiskSync() {
        if (!registryFile.exists()) {
            _hiddenItems.value = emptyList()
            return
        }
        val loaded = try {
            val raw = registryFile.readText()
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        HiddenItemRecord(
                            id = obj.getString("id"),
                            displayName = obj.getString("displayName"),
                            originalPath = obj.getString("originalPath"),
                            originalParentPath = obj.optString("originalParentPath", ""),
                            hiddenPath = obj.getString("hiddenPath"),
                            isDirectory = obj.optBoolean("isDirectory", false),
                            sizeBytes = obj.optLong("sizeBytes", 0L),
                            mimeType = obj.optString("mimeType", "*/*"),
                            categoryName = obj.optString("categoryName", FileCategory.OTHER.name),
                            hiddenAtMs = obj.optLong("hiddenAtMs", System.currentTimeMillis()),
                            childCount = obj.optInt("childCount", 0)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
        _hiddenItems.value = loaded
    }

    private fun saveToDiskSync(items: List<HiddenItemRecord>) {
        val arr = JSONArray()
        for (item in items) {
            val obj = JSONObject().apply {
                put("id", item.id)
                put("displayName", item.displayName)
                put("originalPath", item.originalPath)
                put("originalParentPath", item.originalParentPath)
                put("hiddenPath", item.hiddenPath)
                put("isDirectory", item.isDirectory)
                put("sizeBytes", item.sizeBytes)
                put("mimeType", item.mimeType)
                put("categoryName", item.categoryName)
                put("hiddenAtMs", item.hiddenAtMs)
                put("childCount", item.childCount)
            }
            arr.put(obj)
        }
        val tmp = File(registryFile.parentFile, "${registryFile.name}.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(registryFile)) {
            registryFile.writeText(arr.toString())
            tmp.delete()
        }
        _hiddenItems.value = items
    }

    sealed class ToolResultCompat<out T> {
        data class Success<T>(val data: T, val message: String) : ToolResultCompat<T>()
        data class Error(val message: String) : ToolResultCompat<Nothing>()
    }
}
