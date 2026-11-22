package com.example.data.local

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.TrashBatchResult
import com.example.data.model.TrashItem
import com.example.data.model.TrashMoveResult
import com.example.data.model.TrashOpResult
import com.example.data.model.TrashRestoreResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class TrashRepository(
    private val context: Context,
    private val trashDao: TrashDao,
    private val indexedFileDao: IndexedFileDao?,
    private val fileRepository: FileManagerRepository,
    private val favoriteDao: FavoriteDao? = null
) {
    private val mutex = Mutex()

    val trashRootDir: File by lazy {
        File(context.filesDir, ".linkup_trash").apply {
            if (!exists()) mkdirs()
        }
    }

    private val legacyOriginPrefs by lazy {
        context.getSharedPreferences("linkup_trash_origins", Context.MODE_PRIVATE)
    }

    private val favoritesPrefs by lazy {
        context.getSharedPreferences("linkup_favorites", Context.MODE_PRIVATE)
    }

    private val galleryFavoritesPrefs by lazy {
        context.getSharedPreferences("linkup_gallery_favorites", Context.MODE_PRIVATE)
    }

    private data class PendingTrashStage(
        val entryContainer: File,
        val trashItem: TrashItem,
        val originalPath: String
    )

    private val pendingStages = ConcurrentHashMap<String, PendingTrashStage>()

    fun observeTrashItems(): Flow<List<TrashItem>> =
        trashDao.observeAll().map { entities -> entities.map { it.toDomain() } }

    suspend fun getTrashSnapshot(): List<TrashItem> = withContext(Dispatchers.IO) {
        trashDao.getAllSnapshot().map { it.toDomain() }
    }

    suspend fun reconcileAndMigrateLegacyTrash() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!trashRootDir.exists()) {
                trashRootDir.mkdirs()
            }

            // 1. Prune DB records whose staged trash files no longer exist
            val existingRows = trashDao.getAllSnapshot()
            val trackedEntryIds = HashSet<String>()
            for (row in existingRows) {
                val stagedFile = File(row.trashedPath)
                if (!stagedFile.exists()) {
                    trashDao.deleteById(row.id)
                } else {
                    trackedEntryIds.add(row.id)
                }
            }

            // 2. Migrate any legacy files left directly under .linkup_trash or orphaned entry containers
            val children = trashRootDir.listFiles()?.toList().orEmpty()
            for (child in children) {
                // New-format UUID container already tracked in DB
                if (child.isDirectory && trackedEntryIds.contains(child.name)) {
                    continue
                }

                // Check if this is an untracked UUID container with a single item inside
                if (child.isDirectory && child.name.length >= 32) {
                    val inner = child.listFiles()?.firstOrNull()
                    if (inner == null) {
                        child.deleteRecursively()
                        continue
                    }
                    val existingByPath = trashDao.findByTrashedPath(inner.absolutePath)
                    if (existingByPath != null) continue

                    val fallbackParent = legacyOriginPrefs.getString(inner.absolutePath, null)
                        ?: legacyOriginPrefs.getString(child.absolutePath, null)
                        ?: fileRepository.getRootPath()
                    val entity = buildEntityFromDisk(
                        entryId = child.name,
                        stagedFile = inner,
                        originalParentPath = fallbackParent,
                        deletedAt = inner.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                    trashDao.upsert(entity)
                    continue
                }

                // Legacy direct file/folder directly inside .linkup_trash
                val oldPath = child.absolutePath
                val alreadyTracked = trashDao.findByTrashedPath(oldPath)
                if (alreadyTracked != null) continue

                val originParent = legacyOriginPrefs.getString(oldPath, null)
                    ?: fileRepository.getRootPath()
                val newId = UUID.randomUUID().toString()
                val container = File(trashRootDir, newId).apply { mkdirs() }
                val movedFile = File(container, child.name)
                val relocated = child.renameTo(movedFile) || run {
                    val copied = copyEntryRecursively(child, movedFile)
                    if (copied) child.deleteRecursively()
                    copied
                }
                if (relocated && movedFile.exists()) {
                    val entity = buildEntityFromDisk(
                        entryId = newId,
                        stagedFile = movedFile,
                        originalParentPath = originParent,
                        deletedAt = movedFile.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                    )
                    trashDao.upsert(entity)
                    legacyOriginPrefs.edit().remove(oldPath).apply()
                }
            }
        }
    }

    suspend fun moveToTrash(item: FileItem): TrashMoveResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val rawPath = item.path.trim()
            if (rawPath.isBlank()) {
                return@withLock TrashMoveResult.Error("Invalid file path for ${item.name}.")
            }

            val srcFile = File(rawPath)
            val trashCanonical = StorageScannerEngine.safeCanonicalPath(trashRootDir)
            val srcCanonical = StorageScannerEngine.safeCanonicalPath(srcFile)

            // Guard against trashing the Trash directory itself or any ancestor containing it
            if (srcCanonical == trashCanonical ||
                srcCanonical.startsWith("$trashCanonical/") ||
                trashCanonical.startsWith("$srcCanonical/")
            ) {
                return@withLock TrashMoveResult.Error("Cannot move system Trash directory to Trash.")
            }

            val normOriginal = StorageScannerEngine.normalizePathKey(rawPath)

            // Duplicate prevention: do not create duplicate Trash entries for the same source
            val existingMatches = trashDao.findByNormalizedOriginalPath(normOriginal)
            val activeExisting = existingMatches.firstOrNull { File(it.trashedPath).exists() }
            if (activeExisting != null) {
                if (!srcFile.exists()) {
                    return@withLock TrashMoveResult.AlreadyInTrash(activeExisting.toDomain())
                }
                val (currentSize, _) = calculateRecursiveStats(srcFile)
                if (activeExisting.originalModifiedTime == srcFile.lastModified() &&
                    activeExisting.sizeBytes == currentSize
                ) {
                    return@withLock TrashMoveResult.AlreadyInTrash(activeExisting.toDomain())
                }
            }

            // Also guard if a MediaStore confirmation is already pending for this path
            val alreadyPending = pendingStages.values.firstOrNull {
                StorageScannerEngine.normalizePathKey(it.originalPath) == normOriginal
            }
            if (alreadyPending != null) {
                return@withLock TrashMoveResult.AlreadyInTrash(alreadyPending.trashItem)
            }

            val entryId = UUID.randomUUID().toString()
            val entryContainer = File(trashRootDir, entryId)
            if (!entryContainer.exists() && !entryContainer.mkdirs()) {
                return@withLock TrashMoveResult.Error("Unable to initialize Trash storage.")
            }

            val cleanName = item.name.ifBlank { srcFile.name }.ifBlank { "trashed_item" }
            val stagedDest = File(entryContainer, cleanName)
            val now = System.currentTimeMillis()

            val originalParent = item.parentDirectory.takeIf { it.isNotBlank() }
                ?: srcFile.parentFile?.absolutePath
                ?: fileRepository.getRootPath()

            // Case 1: Physical filesystem entry exists
            if (srcFile.exists()) {
                val (recursiveSize, itemCount) = calculateRecursiveStats(srcFile)
                val isDir = srcFile.isDirectory
                val origModified = srcFile.lastModified().takeIf { it > 0L } ?: item.modifiedTime

                // Prevent partial folder deletion when nested items aren't writable
                if (isDir && !canDeleteRecursively(srcFile)) {
                    entryContainer.deleteRecursively()
                    return@withLock TrashMoveResult.Error(
                        "Permission denied: Cannot move folder \"$cleanName\" because some items inside cannot be deleted."
                    )
                }

                // Attempt fast atomic rename first (instant when on same mount)
                val renamed = try {
                    srcFile.renameTo(stagedDest)
                } catch (_: Exception) {
                    false
                }

                if (renamed && stagedDest.exists() && !srcFile.exists()) {
                    val domainItem = createTrashItemDomain(
                        id = entryId,
                        name = cleanName,
                        originalPath = rawPath,
                        originalParentPath = originalParent,
                        trashedPath = stagedDest.absolutePath,
                        contentUriString = item.contentUriString,
                        isDirectory = isDir,
                        sizeBytes = recursiveSize,
                        itemCount = itemCount,
                        extension = item.extension,
                        mimeType = item.mimeType,
                        category = item.category,
                        deletedAt = now,
                        originalModifiedTime = origModified,
                        isHidden = item.isHidden || cleanName.startsWith(".")
                    )
                    commitMovedItem(domainItem, isDir)
                    cleanupStaleMediaStoreRow(rawPath, item.contentUriString)
                    return@withLock TrashMoveResult.Moved(domainItem)
                }

                // Cross-filesystem move: copy to staged container, verify, then delete original
                val copied = copyEntryRecursively(srcFile, stagedDest)
                if (!copied || !stagedDest.exists()) {
                    entryContainer.deleteRecursively()
                    return@withLock TrashMoveResult.Error(
                        "Cannot move \"$cleanName\" to Trash: failed to read source file or folder."
                    )
                }

                val originalDeleted = if (isDir) {
                    try {
                        srcFile.deleteRecursively() && !srcFile.exists()
                    } catch (_: Exception) {
                        false
                    }
                } else {
                    try {
                        srcFile.delete() && !srcFile.exists()
                    } catch (_: Exception) {
                        false
                    }
                }

                if (originalDeleted) {
                    val domainItem = createTrashItemDomain(
                        id = entryId,
                        name = cleanName,
                        originalPath = rawPath,
                        originalParentPath = originalParent,
                        trashedPath = stagedDest.absolutePath,
                        contentUriString = item.contentUriString,
                        isDirectory = isDir,
                        sizeBytes = recursiveSize,
                        itemCount = itemCount,
                        extension = item.extension,
                        mimeType = item.mimeType,
                        category = item.category,
                        deletedAt = now,
                        originalModifiedTime = origModified,
                        isHidden = item.isHidden || cleanName.startsWith(".")
                    )
                    commitMovedItem(domainItem, isDir)
                    cleanupStaleMediaStoreRow(rawPath, item.contentUriString)
                    return@withLock TrashMoveResult.Moved(domainItem)
                }

                // Direct File.delete failed; for files, attempt MediaStore delete (with RecoverableSecurityException / createDeleteRequest)
                if (!isDir) {
                    val mediaUri = resolveContentUri(rawPath, item.contentUriString)
                    if (mediaUri != null) {
                        val domainItem = createTrashItemDomain(
                            id = entryId,
                            name = cleanName,
                            originalPath = rawPath,
                            originalParentPath = originalParent,
                            trashedPath = stagedDest.absolutePath,
                            contentUriString = mediaUri.toString(),
                            isDirectory = false,
                            sizeBytes = recursiveSize,
                            itemCount = 1,
                            extension = item.extension,
                            mimeType = item.mimeType,
                            category = item.category,
                            deletedAt = now,
                            originalModifiedTime = origModified,
                            isHidden = item.isHidden || cleanName.startsWith(".")
                        )
                        return@withLock attemptMediaStoreDeleteAfterStage(
                            entryId = entryId,
                            entryContainer = entryContainer,
                            domainItem = domainItem,
                            mediaUri = mediaUri,
                            rawOriginalPath = rawPath
                        )
                    }
                }

                // Roll back staged copy so we never pretend a move succeeded when permissions blocked it
                entryContainer.deleteRecursively()
                return@withLock TrashMoveResult.Error(
                    "Permission denied: Android prevented removing \"$cleanName\". Grant All Files Access to move it to Trash."
                )
            }

            // Case 2: Scoped MediaStore URI only (file path not directly accessible)
            val contentUriStr = item.contentUriString
            if (!contentUriStr.isNullOrBlank()) {
                val uri = try {
                    Uri.parse(contentUriStr)
                } catch (_: Exception) {
                    null
                }
                if (uri == null) {
                    entryContainer.deleteRecursively()
                    return@withLock TrashMoveResult.Error("Invalid media URI for \"$cleanName\".")
                }

                val copiedFromUri = try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        stagedDest.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    } != null
                } catch (_: Exception) {
                    false
                }

                if (!copiedFromUri || !stagedDest.exists()) {
                    entryContainer.deleteRecursively()
                    return@withLock TrashMoveResult.Error(
                        "Cannot read \"$cleanName\" from device storage. Check media permissions."
                    )
                }

                val finalSize = stagedDest.length().takeIf { it > 0L } ?: item.sizeBytes
                val domainItem = createTrashItemDomain(
                    id = entryId,
                    name = cleanName,
                    originalPath = rawPath,
                    originalParentPath = originalParent,
                    trashedPath = stagedDest.absolutePath,
                    contentUriString = contentUriStr,
                    isDirectory = false,
                    sizeBytes = finalSize,
                    itemCount = 1,
                    extension = item.extension,
                    mimeType = item.mimeType,
                    category = item.category,
                    deletedAt = now,
                    originalModifiedTime = item.modifiedTime,
                    isHidden = item.isHidden || cleanName.startsWith(".")
                )

                return@withLock attemptMediaStoreDeleteAfterStage(
                    entryId = entryId,
                    entryContainer = entryContainer,
                    domainItem = domainItem,
                    mediaUri = uri,
                    rawOriginalPath = rawPath
                )
            }

            entryContainer.deleteRecursively()
            return@withLock TrashMoveResult.Error("File or folder not found: $cleanName")
        }
    }

    private suspend fun attemptMediaStoreDeleteAfterStage(
        entryId: String,
        entryContainer: File,
        domainItem: TrashItem,
        mediaUri: Uri,
        rawOriginalPath: String
    ): TrashMoveResult {
        try {
            val rows = context.contentResolver.delete(mediaUri, null, null)
            if (rows > 0) {
                commitMovedItem(domainItem, isDirectory = false)
                return TrashMoveResult.Moved(domainItem)
            }
        } catch (securityException: SecurityException) {
            val sender: IntentSender? = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                    try {
                        MediaStore.createDeleteRequest(context.contentResolver, listOf(mediaUri)).intentSender
                    } catch (_: Exception) {
                        null
                    }
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                    (securityException as? RecoverableSecurityException)?.userAction?.actionIntent?.intentSender
                }
                else -> null
            }
            if (sender != null) {
                pendingStages[entryId] = PendingTrashStage(
                    entryContainer = entryContainer,
                    trashItem = domainItem,
                    originalPath = rawOriginalPath
                )
                return TrashMoveResult.RequiresUserConfirmation(
                    stagedEntryId = entryId,
                    itemName = domainItem.name,
                    intentSender = sender
                )
            }
        } catch (_: Exception) {
        }

        // Could not delete via ContentResolver and no OS prompt available -> roll back
        entryContainer.deleteRecursively()
        return TrashMoveResult.Error(
            "Permission denied: Could not delete \"${domainItem.name}\" from device storage."
        )
    }

    suspend fun finalizePendingMoveToTrash(stagedEntryId: String): TrashMoveResult =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val pending = pendingStages.remove(stagedEntryId)
                    ?: return@withLock TrashMoveResult.Error("Pending trash confirmation expired.")
                val stagedFile = File(pending.trashItem.trashedPath)
                if (!stagedFile.exists()) {
                    pending.entryContainer.deleteRecursively()
                    return@withLock TrashMoveResult.Error("Staged file for \"${pending.trashItem.name}\" is missing.")
                }
                commitMovedItem(pending.trashItem, isDirectory = pending.trashItem.isDirectory)
                TrashMoveResult.Moved(pending.trashItem)
            }
        }

    suspend fun cancelPendingMoveToTrash(stagedEntryId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val pending = pendingStages.remove(stagedEntryId)
            pending?.entryContainer?.deleteRecursively()
        }
    }

    private suspend fun commitMovedItem(item: TrashItem, isDirectory: Boolean) {
        trashDao.upsert(TrashItemEntity.fromDomain(item))

        val normOrig = StorageScannerEngine.normalizePathKey(item.originalPath)
        val favEditor = favoritesPrefs.edit()
            .remove(item.originalPath)
            .remove(normOrig)

        val currentGalleryKeys = (galleryFavoritesPrefs.getStringSet("favorite_image_keys", emptySet()) ?: emptySet())
            .map { com.example.data.gallery.GalleryImage.normalizeGalleryKey(it) }
            .toMutableSet()
        var galleryChanged = false
        if (item.originalPath.isNotBlank() &&
            currentGalleryKeys.remove(com.example.data.gallery.GalleryImage.normalizeGalleryKey(item.originalPath))
        ) {
            galleryChanged = true
        }
        if (!item.contentUriString.isNullOrBlank() &&
            currentGalleryKeys.remove(com.example.data.gallery.GalleryImage.normalizeGalleryKey(item.contentUriString))
        ) {
            galleryChanged = true
        }

        val favKey = FavoriteEntity.normalizeKey(item.originalPath, item.contentUriString)
        if (favKey.isNotBlank()) {
            favoriteDao?.deleteByNormalizedPath(favKey)
        }
        if (!item.contentUriString.isNullOrBlank()) {
            favoriteDao?.findByContentUri(item.contentUriString)?.let { matched ->
                favoriteDao.deleteByNormalizedPath(matched.normalizedPath)
            }
        }

        if (isDirectory) {
            val prefix = "${item.originalPath.trimEnd('/')}/"
            favoriteDao?.findByPathPrefix(prefix)?.forEach { child ->
                favEditor.remove(child.originalPath)
                favEditor.remove(child.normalizedPath)
                if (currentGalleryKeys.remove(com.example.data.gallery.GalleryImage.normalizeGalleryKey(child.originalPath))) {
                    galleryChanged = true
                }
                if (!child.contentUriString.isNullOrBlank() &&
                    currentGalleryKeys.remove(com.example.data.gallery.GalleryImage.normalizeGalleryKey(child.contentUriString))
                ) {
                    galleryChanged = true
                }
            }
            favoriteDao?.deleteByPathPrefix(prefix)
        }

        favEditor.apply()
        if (galleryChanged) {
            galleryFavoritesPrefs.edit().putStringSet("favorite_image_keys", currentGalleryKeys).apply()
        }

        indexedFileDao?.deleteByPath(item.originalPath)
        if (isDirectory) {
            indexedFileDao?.deleteByPathPrefix("${item.originalPath.trimEnd('/')}/")
        }
    }

    suspend fun restoreToOriginalLocation(item: TrashItem): TrashRestoreResult =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val staged = File(item.trashedPath)
                if (!staged.exists()) {
                    trashDao.deleteById(item.id)
                    return@withLock TrashRestoreResult.Error(
                        item,
                        "Deleted data for \"${item.name}\" could not be found."
                    )
                }

                val parentPath = item.originalParentPath.trim()
                val parentDir = if (parentPath.isNotBlank()) File(parentPath) else null

                if (parentDir == null || !parentDir.exists() || !parentDir.isDirectory) {
                    return@withLock TrashRestoreResult.MissingOriginalLocation(
                        item = item,
                        reason = "Original folder no longer exists:\n$parentPath"
                    )
                }

                if (parentDir.canWrite()) {
                    return@withLock restoreToDirectoryLocked(item, staged, parentDir)
                }

                // Under Android Scoped Storage without All Files Access, try MediaStore insert for media files
                if (!item.isDirectory && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val mediaRestoredPath = tryRestoreViaMediaStore(staged, item, parentDir)
                    if (mediaRestoredPath != null) {
                        cleanupTrashContainer(staged, item.id)
                        return@withLock TrashRestoreResult.Restored(item, mediaRestoredPath)
                    }
                }

                return@withLock TrashRestoreResult.MissingOriginalLocation(
                    item = item,
                    reason = "Cannot write to original folder ($parentPath) with current storage permissions. Choose another location or restore to the safe default folder."
                )
            }
        }

    suspend fun restoreToDirectory(item: TrashItem, targetDir: File): TrashRestoreResult =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val staged = File(item.trashedPath)
                if (!staged.exists()) {
                    trashDao.deleteById(item.id)
                    return@withLock TrashRestoreResult.Error(
                        item,
                        "Deleted data for \"${item.name}\" could not be found."
                    )
                }
                if (!targetDir.exists() && !targetDir.mkdirs()) {
                    return@withLock TrashRestoreResult.Error(
                        item,
                        "Cannot access destination folder: ${targetDir.absolutePath}"
                    )
                }
                if (!targetDir.isDirectory || !targetDir.canWrite()) {
                    return@withLock TrashRestoreResult.Error(
                        item,
                        "Destination folder is not writable: ${targetDir.absolutePath}"
                    )
                }
                restoreToDirectoryLocked(item, staged, targetDir)
            }
        }

    suspend fun restoreToTreeUri(item: TrashItem, treeUri: Uri): TrashRestoreResult =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val staged = File(item.trashedPath)
                if (!staged.exists()) {
                    trashDao.deleteById(item.id)
                    return@withLock TrashRestoreResult.Error(
                        item,
                        "Deleted data for \"${item.name}\" could not be found."
                    )
                }
                try {
                    val docId = DocumentsContract.getTreeDocumentId(treeUri)
                    val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val restoredOk = copyToDocumentTreeRecursively(staged, rootDocUri, item.mimeType)
                    if (!restoredOk) {
                        return@withLock TrashRestoreResult.Error(
                            item,
                            "Permission denied or write failed while restoring \"${item.name}\" to the selected folder."
                        )
                    }
                    cleanupTrashContainer(staged, item.id)
                    val displayDest = treeUri.lastPathSegment?.substringAfter(':') ?: "Selected folder"
                    TrashRestoreResult.Restored(item, "$displayDest/${item.name}")
                } catch (e: Exception) {
                    TrashRestoreResult.Error(
                        item,
                        "Failed to restore \"${item.name}\": ${e.message ?: "Unknown storage error"}"
                    )
                }
            }
        }

    private suspend fun restoreToDirectoryLocked(
        item: TrashItem,
        staged: File,
        targetDir: File
    ): TrashRestoreResult {
        val dest = resolveUniqueDestination(targetDir, item.name)
        val restored = try {
            staged.renameTo(dest)
        } catch (_: Exception) {
            false
        } || copyEntryRecursively(staged, dest)

        if (!restored || !dest.exists()) {
            return TrashRestoreResult.Error(
                item,
                "Failed to restore \"${item.name}\" to ${targetDir.absolutePath}."
            )
        }

        cleanupTrashContainer(staged, item.id)
        registerRestoredInIndexAndMediaStore(dest)
        return TrashRestoreResult.Restored(item, dest.absolutePath)
    }

    private suspend fun cleanupTrashContainer(staged: File, entryId: String) {
        val parent = staged.parentFile
        if (parent != null && parent.parentFile?.absolutePath == trashRootDir.absolutePath) {
            parent.deleteRecursively()
        } else {
            if (staged.isDirectory) staged.deleteRecursively() else staged.delete()
        }
        trashDao.deleteById(entryId)
        legacyOriginPrefs.edit().remove(staged.absolutePath).apply()
    }

    private suspend fun registerRestoredInIndexAndMediaStore(restored: File) {
        val pathsToScan = mutableListOf<String>()
        if (restored.isDirectory) {
            restored.walkTopDown().forEach { entry ->
                if (entry.exists()) {
                    indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(fileRepository.mapToFileItem(entry)))
                    if (entry.isFile) pathsToScan.add(entry.absolutePath)
                }
            }
        } else {
            indexedFileDao?.upsertOne(IndexedFileEntity.fromFileItem(fileRepository.mapToFileItem(restored)))
            pathsToScan.add(restored.absolutePath)
        }
        if (pathsToScan.isNotEmpty()) {
            try {
                MediaScannerConnection.scanFile(context, pathsToScan.toTypedArray(), null, null)
            } catch (_: Exception) {
            }
        }
    }

    suspend fun permanentlyDelete(item: TrashItem): TrashOpResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            permanentlyDeleteLocked(item)
        }
    }

    suspend fun permanentlyDeleteBatch(items: List<TrashItem>): TrashBatchResult =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                var deletedCount = 0
                val errors = mutableListOf<String>()
                for (item in items) {
                    when (val res = permanentlyDeleteLocked(item)) {
                        is TrashOpResult.Success -> deletedCount++
                        is TrashOpResult.Error -> errors.add(res.message)
                    }
                }
                TrashBatchResult(succeededCount = deletedCount, errors = errors)
            }
        }

    suspend fun emptyTrash(): TrashBatchResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val all = trashDao.getAllSnapshot().map { it.toDomain() }
            var deletedCount = 0
            val errors = mutableListOf<String>()
            for (item in all) {
                when (val res = permanentlyDeleteLocked(item)) {
                    is TrashOpResult.Success -> deletedCount++
                    is TrashOpResult.Error -> errors.add(res.message)
                }
            }
            TrashBatchResult(succeededCount = deletedCount, errors = errors)
        }
    }

    private suspend fun permanentlyDeleteLocked(item: TrashItem): TrashOpResult {
        val staged = File(item.trashedPath)
        val deletedFromDisk = if (!staged.exists()) {
            true
        } else {
            val parent = staged.parentFile
            val ok = try {
                if (staged.isDirectory) staged.deleteRecursively() else staged.delete()
            } catch (_: Exception) {
                false
            }
            if (ok && parent != null && parent.parentFile?.absolutePath == trashRootDir.absolutePath) {
                parent.deleteRecursively()
            }
            !staged.exists()
        }

        return if (deletedFromDisk) {
            trashDao.deleteById(item.id)
            legacyOriginPrefs.edit().remove(item.trashedPath).apply()
            TrashOpResult.Success("Permanently deleted ${item.name}")
        } else {
            TrashOpResult.Error("Could not permanently delete \"${item.name}\".")
        }
    }

    fun getSafeDefaultRestoreDirectory(): File {
        val primaryRoot = fileRepository.realStorageRoot
        val docsCandidate = File(primaryRoot, Environment.DIRECTORY_DOCUMENTS)
        if (primaryRoot.canWrite()) {
            val restoredInDocs = File(docsCandidate, "Restored")
            if (restoredInDocs.exists() || restoredInDocs.mkdirs()) {
                return restoredInDocs
            }
        }
        val appExternal = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
        if (appExternal != null) {
            val restoredExt = File(appExternal, "Restored")
            if (restoredExt.exists() || restoredExt.mkdirs()) {
                return restoredExt
            }
        }
        return File(context.filesDir, "storage_root/Restored").apply {
            if (!exists()) mkdirs()
        }
    }

    fun getAccessibleRestoreDirectories(): List<File> {
        val candidates = linkedSetOf<File>()
        val root = fileRepository.realStorageRoot
        listOf(
            root,
            File(root, Environment.DIRECTORY_DOCUMENTS),
            File(root, Environment.DIRECTORY_DOWNLOADS),
            File(root, Environment.DIRECTORY_PICTURES),
            File(root, Environment.DIRECTORY_MOVIES),
            File(root, Environment.DIRECTORY_MUSIC)
        ).forEach { dir ->
            if (dir.exists() && dir.isDirectory && dir.canWrite()) {
                candidates.add(dir)
            }
        }
        candidates.add(getSafeDefaultRestoreDirectory())
        return candidates.toList()
    }

    private fun tryRestoreViaMediaStore(staged: File, item: TrashItem, parentDir: File): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val collection: Uri = when (item.category) {
            FileCategory.IMAGES -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            FileCategory.VIDEOS -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            FileCategory.AUDIO -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val primaryPath = fileRepository.realStorageRoot.absolutePath.trimEnd('/')
        val parentAbs = parentDir.absolutePath
        val relative = if (parentAbs.startsWith("$primaryPath/")) {
            parentAbs.removePrefix("$primaryPath/").trimEnd('/') + "/"
        } else {
            when (item.category) {
                FileCategory.IMAGES -> Environment.DIRECTORY_PICTURES + "/"
                FileCategory.VIDEOS -> Environment.DIRECTORY_MOVIES + "/"
                FileCategory.AUDIO -> Environment.DIRECTORY_MUSIC + "/"
                else -> Environment.DIRECTORY_DOWNLOADS + "/"
            }
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, item.name)
            put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        return try {
            val insertedUri = context.contentResolver.insert(collection, values) ?: return null
            context.contentResolver.openOutputStream(insertedUri)?.use { out ->
                staged.inputStream().use { input -> input.copyTo(out) }
            } ?: return null
            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            context.contentResolver.update(insertedUri, publishValues, null, null)
            File(parentDir, item.name).absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun copyToDocumentTreeRecursively(source: File, parentDocUri: Uri, defaultMime: String): Boolean {
        return try {
            if (source.isDirectory) {
                val createdDirUri = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentDocUri,
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    source.name
                ) ?: return false
                val children = source.listFiles().orEmpty()
                for (child in children) {
                    val ext = StorageScannerEngine.extractExtension(child.name)
                    val mime = if (child.isDirectory) {
                        DocumentsContract.Document.MIME_TYPE_DIR
                    } else {
                        StorageScannerEngine.detectMimeType(child.name, ext, null)
                    }
                    if (!copyToDocumentTreeRecursively(child, createdDirUri, mime)) {
                        return false
                    }
                }
                true
            } else {
                val mime = defaultMime.takeIf { it.isNotBlank() && it != "vnd.android.document/directory" }
                    ?: "application/octet-stream"
                val createdFileUri = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentDocUri,
                    mime,
                    source.name
                ) ?: return false
                context.contentResolver.openOutputStream(createdFileUri)?.use { out ->
                    source.inputStream().use { input -> input.copyTo(out) }
                } != null
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun copyEntryRecursively(src: File, dest: File): Boolean {
        return try {
            if (src.isDirectory) {
                if (!dest.exists() && !dest.mkdirs()) return false
                val children = src.listFiles() ?: return true
                for (child in children) {
                    val childDest = File(dest, child.name)
                    if (!copyEntryRecursively(child, childDest)) {
                        return false
                    }
                }
                true
            } else {
                src.inputStream().use { input ->
                    dest.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                dest.exists() && dest.length() == src.length()
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun canDeleteRecursively(file: File): Boolean {
        if (!file.exists()) return false
        if (!file.canWrite()) return false
        if (file.isDirectory) {
            val children = try {
                file.listFiles()
            } catch (_: Exception) {
                return false
            } ?: return false
            for (child in children) {
                if (!canDeleteRecursively(child)) return false
            }
        }
        return true
    }

    private fun resolveContentUri(path: String, existingUriStr: String?): Uri? {
        if (!existingUriStr.isNullOrBlank()) {
            try {
                return Uri.parse(existingUriStr)
            } catch (_: Exception) {
            }
        }
        try {
            val projection = arrayOf(MediaStore.MediaColumns._ID)
            @Suppress("DEPRECATION")
            val selection = "${MediaStore.MediaColumns.DATA} = ?"
            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                projection,
                selection,
                arrayOf(path),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                    return ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id)
                }
            }
        } catch (_: Exception) {
        }
        return null
    }

    private fun cleanupStaleMediaStoreRow(path: String, uriStr: String?) {
        try {
            val uri = resolveContentUri(path, uriStr)
            if (uri != null) {
                context.contentResolver.delete(uri, null, null)
            }
        } catch (_: Exception) {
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

    private fun buildEntityFromDisk(
        entryId: String,
        stagedFile: File,
        originalParentPath: String,
        deletedAt: Long
    ): TrashItemEntity {
        val isDir = stagedFile.isDirectory
        val ext = if (isDir) "" else StorageScannerEngine.extractExtension(stagedFile.name)
        val mime = if (isDir) {
            "vnd.android.document/directory"
        } else {
            StorageScannerEngine.detectMimeType(stagedFile.name, ext, null)
        }
        val category = StorageScannerEngine.determineCategory(ext, mime, stagedFile.absolutePath, isDir)
        val (size, count) = calculateRecursiveStats(stagedFile)
        val origPath = File(originalParentPath, stagedFile.name).absolutePath
        val item = createTrashItemDomain(
            id = entryId,
            name = stagedFile.name,
            originalPath = origPath,
            originalParentPath = originalParentPath,
            trashedPath = stagedFile.absolutePath,
            contentUriString = null,
            isDirectory = isDir,
            sizeBytes = size,
            itemCount = count,
            extension = ext,
            mimeType = mime,
            category = category,
            deletedAt = deletedAt,
            originalModifiedTime = stagedFile.lastModified().takeIf { it > 0L } ?: deletedAt,
            isHidden = stagedFile.name.startsWith(".")
        )
        return TrashItemEntity.fromDomain(item)
    }

    private fun createTrashItemDomain(
        id: String,
        name: String,
        originalPath: String,
        originalParentPath: String,
        trashedPath: String,
        contentUriString: String?,
        isDirectory: Boolean,
        sizeBytes: Long,
        itemCount: Int,
        extension: String,
        mimeType: String,
        category: FileCategory,
        deletedAt: Long,
        originalModifiedTime: Long,
        isHidden: Boolean
    ): TrashItem {
        val ext = if (isDirectory) "" else extension.ifBlank { StorageScannerEngine.extractExtension(name) }
        val resolvedMime = if (isDirectory) {
            "vnd.android.document/directory"
        } else if (mimeType.isBlank() || mimeType == "application/octet-stream") {
            StorageScannerEngine.detectMimeType(name, ext, null)
        } else {
            mimeType
        }
        val resolvedCategory = if (isDirectory) {
            FileCategory.ALL
        } else {
            StorageScannerEngine.determineCategory(ext, resolvedMime, originalPath, false).let {
                if (it == FileCategory.OTHER) category else it
            }
        }
        val label = buildFileTypeLabel(isDirectory, itemCount, ext, resolvedCategory)

        return TrashItem(
            id = id,
            name = name,
            originalPath = originalPath,
            originalParentPath = originalParentPath,
            trashedPath = trashedPath,
            contentUriString = contentUriString,
            isDirectory = isDirectory,
            sizeBytes = sizeBytes,
            itemCount = itemCount,
            fileTypeLabel = label,
            extension = ext,
            mimeType = resolvedMime,
            category = resolvedCategory,
            deletedAt = deletedAt,
            originalModifiedTime = originalModifiedTime,
            isHidden = isHidden
        )
    }

    companion object {
        fun calculateRecursiveStats(file: File): Pair<Long, Int> {
            if (!file.exists()) return 0L to 0
            if (!file.isDirectory) return file.length() to 1
            var totalSize = 0L
            var totalItems = 0
            val children = try {
                file.listFiles()
            } catch (_: Exception) {
                null
            }.orEmpty()
            for (child in children) {
                if (child.isDirectory) {
                    val (subSize, subCount) = calculateRecursiveStats(child)
                    totalSize += subSize
                    totalItems += 1 + subCount
                } else {
                    totalSize += child.length()
                    totalItems += 1
                }
            }
            return totalSize to totalItems
        }

        fun buildFileTypeLabel(
            isDirectory: Boolean,
            itemCount: Int,
            extension: String,
            category: FileCategory
        ): String {
            if (isDirectory) {
                return if (itemCount == 1) "Folder (1 item)" else "Folder ($itemCount items)"
            }
            val ext = extension.lowercase(Locale.ROOT)
            return when (ext) {
                "jpg", "jpeg" -> "JPEG Image"
                "png" -> "PNG Image"
                "webp" -> "WebP Image"
                "gif" -> "GIF Image"
                "heic", "heif" -> "HEIC Image"
                "svg" -> "SVG Image"
                "mp4" -> "MP4 Video"
                "mkv" -> "MKV Video"
                "mov" -> "MOV Video"
                "avi" -> "AVI Video"
                "webm" -> "WebM Video"
                "mp3" -> "MP3 Audio"
                "m4a" -> "M4A Audio"
                "wav" -> "WAV Audio"
                "flac" -> "FLAC Audio"
                "ogg", "opus" -> "Audio File"
                "pdf" -> "PDF Document"
                "doc", "docx" -> "Word Document"
                "xls", "xlsx" -> "Excel Spreadsheet"
                "ppt", "pptx" -> "PowerPoint Presentation"
                "txt" -> "Text Document"
                "md" -> "Markdown Document"
                "csv" -> "CSV Spreadsheet"
                "json" -> "JSON File"
                "xml" -> "XML File"
                "zip" -> "ZIP Archive"
                "rar" -> "RAR Archive"
                "7z" -> "7z Archive"
                "tar", "gz", "tgz" -> "Compressed Archive"
                "apk", "apks", "xapk" -> "Android APK"
                else -> when {
                    ext.isNotBlank() -> "${ext.uppercase(Locale.ROOT)} File"
                    category == FileCategory.IMAGES -> "Image"
                    category == FileCategory.VIDEOS -> "Video"
                    category == FileCategory.AUDIO -> "Audio"
                    category == FileCategory.DOCUMENTS || category == FileCategory.PDF -> "Document"
                    else -> "File"
                }
            }
        }
    }
}
