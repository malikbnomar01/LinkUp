package com.example.data.local

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.example.data.cloud.CloudAccount
import com.example.data.cloud.CloudConnectionStatus
import com.example.data.model.CloudInsightProvider
import com.example.data.model.CloudStorageInsight
import com.example.data.model.EmptyFolderItem
import com.example.data.model.ExternalStorageAccount
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.InternalStorageInsight
import com.example.data.model.SdCardStorageInsight
import com.example.data.model.StorageDashboardStats
import com.example.data.model.StorageDevice
import com.example.data.model.StorageScanState
import com.example.data.model.StorageSource
import com.example.util.StoragePermissionHelper
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ScannedStorageResult(
    val items: List<FileItem>,
    val devices: List<StorageDevice>,
    val scanState: StorageScanState,
    val dashboardStats: StorageDashboardStats,
    val skippedUnchangedDirs: Int = 0,
    val scanDurationMs: Long = 0L
)

class StorageScannerEngine(private val context: Context) {

    fun getPrimaryStorageRoot(): File {
        val ext = try {
            Environment.getExternalStorageDirectory()
        } catch (_: Exception) {
            null
        }
        return if (ext != null && ext.exists()) {
            ext
        } else {
            val fallback = File(context.filesDir, "storage_root")
            if (!fallback.exists()) fallback.mkdirs()
            fallback
        }
    }

    /**
     * Discovers all accessible physical storage volumes (Primary Internal, Removable SD Cards, USB / OTG).
     */
    fun discoverStorageDevices(): List<StorageDevice> {
        val devices = mutableListOf<StorageDevice>()
        val addedRoots = HashSet<String>()

        // 1. Primary Shared Internal Storage
        val primaryRoot = getPrimaryStorageRoot()
        addDeviceStat(
            root = primaryRoot,
            source = StorageSource.LOCAL,
            label = "Internal Storage",
            devices = devices,
            addedRoots = addedRoots
        )

        // 2. Discover StorageVolumes via Android StorageManager (SD Card & USB OTG)
        try {
            val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            val volumes: List<StorageVolume> = storageManager?.storageVolumes ?: emptyList()
            for (volume in volumes) {
                if (volume.state != Environment.MEDIA_MOUNTED && volume.state != Environment.MEDIA_MOUNTED_READ_ONLY) {
                    continue
                }
                val rootFile = resolveVolumeDirectory(volume) ?: continue
                if (!rootFile.exists() || !rootFile.canRead()) continue
                val canonical = safeCanonicalPath(rootFile)
                if (addedRoots.contains(canonical)) continue

                val desc = try {
                    volume.getDescription(context) ?: ""
                } catch (_: Exception) {
                    ""
                }
                val source = when {
                    volume.isPrimary -> StorageSource.LOCAL
                    desc.contains("usb", ignoreCase = true) ||
                        desc.contains("otg", ignoreCase = true) ||
                        rootFile.path.contains("usb", ignoreCase = true) -> StorageSource.USB
                    volume.isRemovable -> StorageSource.SD_CARD
                    else -> StorageSource.SD_CARD
                }
                addDeviceStat(
                    root = rootFile,
                    source = source,
                    label = desc.ifBlank { source.displayName },
                    devices = devices,
                    addedRoots = addedRoots
                )
            }
        } catch (_: Exception) {
            // Fall through cleanly
        }

        // 3. Fallback via getExternalFilesDirs(null) for secondary removable volumes when volume.directory is unavailable
        try {
            val externalDirs = context.getExternalFilesDirs(null)
            for (i in 1 until externalDirs.size) {
                val appDir = externalDirs[i] ?: continue
                if (!appDir.exists()) continue
                // Walk up from .../Android/data/<pkg>/files if readable, otherwise use readable ancestor
                val volumeRoot = findReadableVolumeRoot(appDir)
                val canonical = safeCanonicalPath(volumeRoot)
                if (!addedRoots.contains(canonical) && volumeRoot.canRead()) {
                    addDeviceStat(
                        root = volumeRoot,
                        source = StorageSource.SD_CARD,
                        label = "SD Card",
                        devices = devices,
                        addedRoots = addedRoots
                    )
                }
            }
        } catch (_: Exception) {
            // Ignored
        }

        return devices
    }

    private fun resolveVolumeDirectory(volume: StorageVolume): File? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                volume.directory
            } else {
                val method = volume.javaClass.getMethod("getPathFile")
                method.invoke(volume) as? File
            }
        } catch (_: Exception) {
            try {
                val pathMethod = volume.javaClass.getMethod("getPath")
                val path = pathMethod.invoke(volume) as? String
                if (!path.isNullOrBlank()) File(path) else null
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun findReadableVolumeRoot(appExternalDir: File): File {
        var current: File? = appExternalDir
        var bestReadable = appExternalDir
        while (current != null) {
            if (current.name == "Android") {
                val parent = current.parentFile
                if (parent != null && parent.exists() && parent.canRead()) {
                    return parent
                }
                break
            }
            if (current.canRead()) {
                bestReadable = current
            }
            current = current.parentFile
        }
        return bestReadable
    }

    private fun addDeviceStat(
        root: File,
        source: StorageSource,
        label: String,
        devices: MutableList<StorageDevice>,
        addedRoots: MutableSet<String>
    ) {
        try {
            val canonical = safeCanonicalPath(root)
            if (!addedRoots.add(canonical)) return
            val stat = StatFs(root.path)
            val blockSize = stat.blockSizeLong
            val totalBytes = stat.blockCountLong * blockSize
            val freeBytes = stat.availableBlocksLong * blockSize
            if (totalBytes > 0L) {
                val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
                devices.add(
                    StorageDevice(
                        source = source,
                        totalBytes = totalBytes,
                        freeBytes = freeBytes,
                        isConnected = true,
                        mountPath = root.absolutePath,
                        statusText = "$label (${StorageDevice.formatBytes(usedBytes)} used)",
                        volumeLabel = label
                    )
                )
            }
        } catch (_: Exception) {
            // Skip unreadable mount
        }
    }

    /**
     * Performs a complete device storage scan across all accessible shared directories,
     * removable volumes (when accessible), hidden files, extensionless files, and MediaStore entries.
     */
    fun scanAllStorage(
        customRoots: List<Pair<File, StorageSource>>? = null,
        includeMediaStore: Boolean = true,
        favoritesLookup: (String) -> Boolean = { false },
        excludedPathsNormalized: Set<String> = emptySet(),
        incrementalEngine: UnifiedFileEngine? = null,
        useDirectoryCache: Boolean = true,
        onProgress: (StorageScanState) -> Unit = {},
        onBatchDiscovered: (List<FileItem>) -> Unit = {}
    ): ScannedStorageResult {
        val scanStartedAtMs = System.currentTimeMillis()
        val permStatus = StoragePermissionHelper.getPermissionStatus(context)
        val devices = if (customRoots == null) discoverStorageDevices() else emptyList()

        val rootsToScan: List<Pair<File, StorageSource>> = customRoots ?: run {
            val list = devices.map { File(it.mountPath) to it.source }.toMutableList()
            if (list.isEmpty()) {
                list.add(getPrimaryStorageRoot() to StorageSource.LOCAL)
            }
            // Ensure standard well-known shared directories are explicitly queued even if primary root listing is restricted
            val primaryRoot = getPrimaryStorageRoot()
            val wellKnownSubdirs = listOf(
                Environment.DIRECTORY_DCIM,
                Environment.DIRECTORY_PICTURES,
                Environment.DIRECTORY_MOVIES,
                Environment.DIRECTORY_MUSIC,
                Environment.DIRECTORY_DOCUMENTS,
                Environment.DIRECTORY_DOWNLOADS,
                "Downloads",
                "Podcasts",
                "Audiobooks",
                "Bluetooth",
                "Recordings",
                "WhatsApp/Media",
                "Android/media/com.whatsapp/WhatsApp/Media",
                "Telegram"
            )
            for (rel in wellKnownSubdirs) {
                val candidate = File(primaryRoot, rel)
                if (candidate.exists() && candidate.isDirectory && candidate.canRead()) {
                    list.add(candidate to StorageSource.LOCAL)
                }
            }
            list
        }

        val itemsByNormalizedPath = LinkedHashMap<String, FileItem>(1024)
        val visitedCanonicalDirs = HashSet<String>()
        val batchBuffer = ArrayList<FileItem>(200)
        var scannedDirs = 0
        var skippedUnchangedDirs = 0
        var discoveredFiles = 0
        var discoveredFolders = 0
        var lastProgressEmit = 0L

        fun flushBatch(force: Boolean = false) {
            if (batchBuffer.size >= 200 || (force && batchBuffer.isNotEmpty())) {
                onBatchDiscovered(batchBuffer.toList())
                batchBuffer.clear()
            }
        }

        fun emitProgress(currentDir: String, finished: Boolean = false) {
            val now = System.currentTimeMillis()
            if (finished || scannedDirs <= 1 || (now - lastProgressEmit >= 80L)) {
                lastProgressEmit = now
                onProgress(
                    StorageScanState(
                        isScanning = !finished,
                        progressFraction = if (finished) 1f else ((scannedDirs % 100) / 100f).coerceIn(0.05f, 0.95f),
                        scannedDirectories = scannedDirs,
                        discoveredFilesCount = discoveredFiles,
                        discoveredFoldersCount = discoveredFolders,
                        currentDirectory = currentDir,
                        lastScanTimeMillis = if (finished) now else 0L,
                        statusMessage = if (finished) {
                            "Indexed $discoveredFiles files in $discoveredFolders folders"
                        } else {
                            "Scanning $currentDir"
                        }
                    )
                )
            }
        }

        // 1. MediaStore FIRST for immediate availability on Android 10–14+ Scoped Storage & All Files
        if (includeMediaStore && (permStatus.canQueryMediaStore || permStatus.canBrowseFilesystem)) {
            emitProgress("Media Library")
            val mediaItems = queryAllMediaStoreEntries(favoritesLookup, excludedPathsNormalized)
            for (media in mediaItems) {
                val canonicalKey = normalizePathKey(media.path)
                if (isPathExcluded(canonicalKey, excludedPathsNormalized)) continue
                if (!itemsByNormalizedPath.containsKey(canonicalKey)) {
                    itemsByNormalizedPath[canonicalKey] = media
                    if (media.isDirectory) discoveredFolders++ else discoveredFiles++
                    batchBuffer.add(media)
                    flushBatch()
                }
            }
            flushBatch(force = true)
            emitProgress("Media Library")
        }

        // 2. Complete iterative BFS traversal of all accessible filesystem roots (no depth or count caps)
        if (customRoots != null || permStatus.canBrowseFilesystem || permStatus.hasAnyAccess) {
            val queue = ArrayDeque<Triple<File, StorageSource, Boolean>>()
            for ((rootDir, source) in rootsToScan) {
                if (rootDir.exists() && rootDir.isDirectory && rootDir.canRead()) {
                    queue.add(Triple(rootDir, source, rootDir.name.startsWith(".")))
                }
            }

            while (queue.isNotEmpty()) {
                val (dir, source, parentHidden) = queue.removeFirst()
                if (UnifiedFileEngine.shouldSkipDirectoryForIndexing(dir)) {
                    continue
                }
                val canonicalDir = safeCanonicalPath(dir)
                val canonicalDirKey = normalizePathKey(canonicalDir)
                if (!visitedCanonicalDirs.add(canonicalDirKey)) {
                    continue
                }
                if (isPathExcluded(canonicalDirKey, excludedPathsNormalized)) {
                    continue
                }

                scannedDirs++
                emitProgress(dir.name.ifBlank { dir.absolutePath })

                val dirLastMod = try {
                    dir.lastModified()
                } catch (_: Exception) {
                    0L
                }
                val dirNames = try {
                    dir.list()
                } catch (_: SecurityException) {
                    null
                } catch (_: Exception) {
                    null
                } ?: continue

                // Incremental skip: if directory mtime and direct entry count match cached snapshot,
                // reuse cached file items without re-statting or re-classifying every file.
                val cachedDir = if (useDirectoryCache && incrementalEngine != null && dirLastMod > 0L) {
                    incrementalEngine.getCachedDirectory(canonicalDirKey)
                } else {
                    null
                }
                if (cachedDir != null &&
                    cachedDir.lastModified == dirLastMod &&
                    cachedDir.childCount == dirNames.size
                ) {
                    skippedUnchangedDirs++
                    for (cachedFile in cachedDir.files) {
                        val dedupKey = normalizePathKey(cachedFile.path)
                        if (isPathExcluded(dedupKey, excludedPathsNormalized)) continue
                        val existing = itemsByNormalizedPath[dedupKey]
                        if (existing == null) {
                            val favUpdated = favoritesLookup(cachedFile.path)
                            val item = if (favUpdated != cachedFile.isFavorite) {
                                cachedFile.copy(isFavorite = favUpdated)
                            } else {
                                cachedFile
                            }
                            itemsByNormalizedPath[dedupKey] = item
                            if (item.isDirectory) discoveredFolders++ else discoveredFiles++
                            batchBuffer.add(item)
                            flushBatch()
                        }
                    }
                    for (subPath in cachedDir.subDirPaths) {
                        val sub = File(subPath)
                        if (!UnifiedFileEngine.shouldSkipDirectoryForIndexing(sub) &&
                            !visitedCanonicalDirs.contains(normalizePathKey(subPath))
                        ) {
                            val subHidden = parentHidden || sub.name.startsWith(".")
                            queue.add(Triple(sub, source, subHidden))
                        }
                    }
                    continue
                }

                val children = try {
                    dir.listFiles()
                } catch (_: SecurityException) {
                    null
                } catch (_: Exception) {
                    null
                } ?: continue

                val cachedDirFiles = ArrayList<FileItem>(children.size)
                val cachedSubDirs = ArrayList<String>()

                for (child in children) {
                    try {
                        val childName = child.name
                        if (childName == ".linkup_trash" || childName == ".linkup_hidden") continue
                        val isHidden = parentHidden || childName.startsWith(".")
                        val childPath = child.absolutePath
                        val composedKey = if (canonicalDirKey == "/") "/$childName" else "$canonicalDirKey/$childName"
                        if (isPathExcluded(composedKey, excludedPathsNormalized)) continue

                        if (child.isDirectory) {
                            if (UnifiedFileEngine.shouldSkipDirectoryForIndexing(child)) continue
                            val folderItem = FileItem(
                                id = childPath,
                                name = childName,
                                path = childPath,
                                sizeBytes = 0L,
                                modifiedTime = child.lastModified(),
                                isDirectory = true,
                                extension = "",
                                category = FileCategory.ALL,
                                source = source,
                                isFavorite = favoritesLookup(childPath),
                                mimeType = "vnd.android.document/directory",
                                parentDirectory = canonicalDirKey,
                                isHidden = isHidden
                            )
                            cachedDirFiles.add(folderItem)
                            if (!itemsByNormalizedPath.containsKey(composedKey)) {
                                itemsByNormalizedPath[composedKey] = folderItem
                                discoveredFolders++
                                batchBuffer.add(folderItem)
                                flushBatch()
                            }
                            if (child.canRead() && !visitedCanonicalDirs.contains(composedKey)) {
                                cachedSubDirs.add(childPath)
                                queue.add(Triple(child, source, isHidden))
                            }
                        } else {
                            val existing = itemsByNormalizedPath[composedKey]
                            val ext = extractExtension(childName)
                            val mime = detectMimeType(childName, ext, existing?.mimeType)
                            val category = determineCategory(ext, mime, childPath, isDirectory = false)
                            val size = try {
                                child.length()
                            } catch (_: Exception) {
                                existing?.sizeBytes ?: 0L
                            }
                            val modTime = child.lastModified().takeIf { it > 0L } ?: (existing?.modifiedTime ?: 0L)
                            val fileItem = FileItem(
                                id = childPath,
                                name = childName,
                                path = childPath,
                                sizeBytes = if (size > 0L) size else (existing?.sizeBytes ?: 0L),
                                modifiedTime = modTime,
                                isDirectory = false,
                                extension = ext,
                                category = category,
                                source = source,
                                isFavorite = favoritesLookup(childPath) || (existing?.isFavorite == true),
                                mimeType = mime,
                                contentUriString = existing?.contentUriString,
                                parentDirectory = canonicalDirKey,
                                isHidden = isHidden
                            )
                            cachedDirFiles.add(fileItem)
                            if (existing == null) {
                                discoveredFiles++
                                itemsByNormalizedPath[composedKey] = fileItem
                                batchBuffer.add(fileItem)
                                flushBatch()
                            } else if (existing.source != source || existing.sizeBytes != fileItem.sizeBytes) {
                                itemsByNormalizedPath[composedKey] = fileItem
                            }
                        }
                    } catch (_: SecurityException) {
                        // Skip inaccessible entry cleanly
                    } catch (_: Exception) {
                        // Skip malformed entry cleanly
                    }
                }

                if (incrementalEngine != null && dirLastMod > 0L) {
                    incrementalEngine.putCachedDirectory(
                        CachedDirectorySnapshot(
                            canonicalPath = canonicalDirKey,
                            lastModified = dirLastMod,
                            childCount = dirNames.size,
                            files = cachedDirFiles,
                            subDirPaths = cachedSubDirs,
                            verifiedAtMs = System.currentTimeMillis()
                        )
                    )
                }
            }
            flushBatch(force = true)
        }

        // 3. SAF Persisted Document Trees (user-granted SD cards / folders via OpenDocumentTree)
        if (customRoots == null && permStatus.hasPersistedSafFolders) {
            val safItems = scanPersistedSafTrees(favoritesLookup, excludedPathsNormalized)
            for (safItem in safItems) {
                val dedupKey = normalizePathKey(safItem.path)
                if (isPathExcluded(dedupKey, excludedPathsNormalized)) continue
                val existing = itemsByNormalizedPath[dedupKey]
                if (existing == null) {
                    itemsByNormalizedPath[dedupKey] = safItem
                    if (safItem.isDirectory) discoveredFolders++ else discoveredFiles++
                    batchBuffer.add(safItem)
                    flushBatch()
                }
            }
            flushBatch(force = true)
        }

        val allItems = itemsByNormalizedPath.values.toList()
        val stats = buildDashboardStats(allItems, devices)
        val scanDurationMs = (System.currentTimeMillis() - scanStartedAtMs).coerceAtLeast(0L)
        val finalState = StorageScanState(
            isScanning = false,
            progressFraction = 1f,
            scannedDirectories = scannedDirs,
            discoveredFilesCount = stats.totalFilesCount,
            discoveredFoldersCount = stats.totalFoldersCount,
            currentDirectory = "",
            lastScanTimeMillis = System.currentTimeMillis(),
            statusMessage = "Scan complete: ${stats.totalFilesCount} files in ${stats.totalFoldersCount} folders",
            errorMessage = null
        )
        onProgress(finalState)

        return ScannedStorageResult(
            items = allItems,
            devices = devices,
            scanState = finalState,
            dashboardStats = stats,
            skippedUnchangedDirs = skippedUnchangedDirs,
            scanDurationMs = scanDurationMs
        )
    }

    /**
     * Queries all accessible MediaStore collections without artificial LIMIT caps.
     */
    fun queryAllMediaStoreEntries(
        favoritesLookup: (String) -> Boolean = { false },
        excludedPathsNormalized: Set<String> = emptySet()
    ): List<FileItem> {
        val result = ArrayList<FileItem>()
        val seenKeys = HashSet<String>()
        val rootPath = getPrimaryStorageRoot().absolutePath.trimEnd('/')

        val collections = mutableListOf<Uri>(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                collections.add(MediaStore.Downloads.EXTERNAL_CONTENT_URI)
            } catch (_: Exception) {}
        }
        try {
            collections.add(MediaStore.Files.getContentUri("external"))
        } catch (_: Exception) {}

        val hasRelPath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val hasPending = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            @Suppress("DEPRECATION")
            add(MediaStore.MediaColumns.DATA)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.MIME_TYPE)
            if (hasRelPath) add(MediaStore.MediaColumns.RELATIVE_PATH)
            if (hasPending) add(MediaStore.MediaColumns.IS_PENDING)
        }.toTypedArray()

        for (collectionUri in collections) {
            try {
                context.contentResolver.query(
                    collectionUri,
                    projection,
                    null,
                    null,
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                    val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    @Suppress("DEPRECATION")
                    val dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                    val dateCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                    val dateAddedCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                    val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                    val relCol = if (hasRelPath) cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH) else -1
                    val pendingCol = if (hasPending) cursor.getColumnIndex(MediaStore.MediaColumns.IS_PENDING) else -1

                    while (cursor.moveToNext()) {
                        val isPending = if (pendingCol >= 0) cursor.getInt(pendingCol) == 1 else false
                        if (isPending) continue

                        val id = if (idCol >= 0) cursor.getLong(idCol) else continue
                        val data = if (dataCol >= 0) cursor.getString(dataCol) ?: "" else ""
                        val rel = if (relCol >= 0) cursor.getString(relCol) ?: "" else ""
                        val rawName = if (nameCol >= 0) cursor.getString(nameCol) else null
                        val name = rawName?.takeIf { it.isNotBlank() }
                            ?: data.substringAfterLast('/', "").ifBlank { "file_$id" }
                        val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                        val rawDate = if (dateCol >= 0) cursor.getLong(dateCol) else 0L
                        val rawAdded = if (dateAddedCol >= 0) cursor.getLong(dateAddedCol) else 0L
                        val bestEpoch = if (rawDate > 0L) rawDate else rawAdded
                        val modifiedMs = when {
                            bestEpoch > 10_000_000_000L -> bestEpoch
                            bestEpoch > 0L -> bestEpoch * 1000L
                            else -> System.currentTimeMillis()
                        }
                        val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null

                        val reconstructedPath = when {
                            data.isNotBlank() -> data
                            rel.isNotBlank() -> "$rootPath/${rel.trim('/')}/$name".replace("//", "/")
                            else -> "$rootPath/$name"
                        }

                        if (rawMime?.equals("vnd.android.document/directory", ignoreCase = true) == true) continue
                        val ext = extractExtension(name)
                        val mime = detectMimeType(name, ext, rawMime)
                        val category = determineCategory(ext, mime, reconstructedPath, isDirectory = false)
                        val parentDir = reconstructedPath.substringBeforeLast('/', rootPath)
                        val contentUri = ContentUris.withAppendedId(collectionUri, id).toString()

                        val dedupKey = normalizePathKey(reconstructedPath)
                        if (isPathExcluded(dedupKey, excludedPathsNormalized)) continue
                        if (seenKeys.add(dedupKey)) {
                            result.add(
                                FileItem(
                                    id = reconstructedPath,
                                    name = name,
                                    path = reconstructedPath,
                                    sizeBytes = size,
                                    modifiedTime = modifiedMs,
                                    isDirectory = false,
                                    extension = ext,
                                    category = category,
                                    source = StorageSource.LOCAL,
                                    isFavorite = favoritesLookup(reconstructedPath),
                                    mimeType = mime,
                                    contentUriString = contentUri,
                                    parentDirectory = parentDir,
                                    isHidden = name.startsWith(".")
                                )
                            )
                        }
                    }
                }
            } catch (_: SecurityException) {
                // Skip collection if permission denied
            } catch (_: Exception) {
                // Skip unavailable collection cleanly
            }
        }
        return result
    }

    /**
     * Fast, Downloads-scoped MediaStore query for Android 10–13+ Scoped Storage & All Files access.
     * Queries MediaStore.Downloads and Downloads-scoped MediaStore.Files without scanning all media.
     */
    fun queryDownloadsMediaStoreEntries(
        favoritesLookup: (String) -> Boolean = { false },
        excludedPathsNormalized: Set<String> = emptySet()
    ): List<FileItem> {
        val result = ArrayList<FileItem>()
        val seenKeys = HashSet<String>()
        val rootPath = getPrimaryStorageRoot().absolutePath.trimEnd('/')

        val hasRelPath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val hasPending = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            @Suppress("DEPRECATION")
            add(MediaStore.MediaColumns.DATA)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.MIME_TYPE)
            if (hasRelPath) add(MediaStore.MediaColumns.RELATIVE_PATH)
            if (hasPending) add(MediaStore.MediaColumns.IS_PENDING)
        }.toTypedArray()

        data class DownloadsCollectionQuery(
            val uri: Uri,
            val selection: String?,
            val selectionArgs: Array<String>?
        )

        val queries = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching {
                    add(
                        DownloadsCollectionQuery(
                            uri = MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                            selection = "${MediaStore.MediaColumns.IS_PENDING} = 0",
                            selectionArgs = null
                        )
                    )
                }
                runCatching {
                    add(
                        DownloadsCollectionQuery(
                            uri = MediaStore.Files.getContentUri("external"),
                            selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0",
                            selectionArgs = arrayOf("Download%")
                        )
                    )
                }
            } else {
                runCatching {
                    @Suppress("DEPRECATION")
                    add(
                        DownloadsCollectionQuery(
                            uri = MediaStore.Files.getContentUri("external"),
                            selection = "${MediaStore.MediaColumns.DATA} LIKE ? OR ${MediaStore.MediaColumns.DATA} LIKE ?",
                            selectionArgs = arrayOf("%/Download/%", "%/Downloads/%")
                        )
                    )
                }
            }
        }

        for (query in queries) {
            try {
                context.contentResolver.query(
                    query.uri,
                    projection,
                    query.selection,
                    query.selectionArgs,
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                    val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    @Suppress("DEPRECATION")
                    val dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                    val dateCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                    val dateAddedCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                    val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                    val relCol = if (hasRelPath) cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH) else -1
                    val pendingCol = if (hasPending) cursor.getColumnIndex(MediaStore.MediaColumns.IS_PENDING) else -1

                    while (cursor.moveToNext()) {
                        val isPending = if (pendingCol >= 0) cursor.getInt(pendingCol) == 1 else false
                        if (isPending) continue

                        val id = if (idCol >= 0) cursor.getLong(idCol) else continue
                        val data = if (dataCol >= 0) cursor.getString(dataCol) ?: "" else ""
                        val rel = if (relCol >= 0) cursor.getString(relCol) ?: "" else ""
                        val rawName = if (nameCol >= 0) cursor.getString(nameCol) else null
                        val name = rawName?.takeIf { it.isNotBlank() }
                            ?: data.substringAfterLast('/', "").ifBlank { "file_$id" }
                        val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                        val rawDate = if (dateCol >= 0) cursor.getLong(dateCol) else 0L
                        val rawAdded = if (dateAddedCol >= 0) cursor.getLong(dateAddedCol) else 0L
                        val bestEpoch = if (rawDate > 0L) rawDate else rawAdded
                        val modifiedMs = when {
                            bestEpoch > 10_000_000_000L -> bestEpoch
                            bestEpoch > 0L -> bestEpoch * 1000L
                            else -> System.currentTimeMillis()
                        }
                        val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null

                        val reconstructedPath = when {
                            data.isNotBlank() -> data
                            rel.isNotBlank() -> "$rootPath/${rel.trim('/')}/$name".replace("//", "/")
                            else -> "$rootPath/${Environment.DIRECTORY_DOWNLOADS}/$name"
                        }

                        if (!isInDownloadsFolder(reconstructedPath)) continue

                        val fileObj = File(reconstructedPath)
                        if (fileObj.exists() && fileObj.isDirectory) continue
                        val parentDirObj = fileObj.parentFile
                        if (parentDirObj != null && parentDirObj.exists() && parentDirObj.canRead() && !fileObj.exists()) {
                            // Stale MediaStore entry whose file was removed from disk
                            continue
                        }

                        val ext = extractExtension(name)
                        val mime = detectMimeType(name, ext, rawMime)
                        val category = determineCategory(ext, mime, reconstructedPath, isDirectory = false)
                        val parentDir = fileObj.parent ?: reconstructedPath.substringBeforeLast('/', rootPath)
                        val contentUri = ContentUris.withAppendedId(query.uri, id).toString()

                        val dedupKey = normalizePathKey(
                            if (fileObj.exists()) safeCanonicalPath(fileObj) else reconstructedPath
                        )
                        if (isPathExcluded(dedupKey, excludedPathsNormalized)) continue
                        if (seenKeys.add(dedupKey)) {
                            result.add(
                                FileItem(
                                    id = reconstructedPath,
                                    name = name,
                                    path = reconstructedPath,
                                    sizeBytes = size,
                                    modifiedTime = modifiedMs,
                                    isDirectory = false,
                                    extension = ext,
                                    category = category,
                                    source = StorageSource.LOCAL,
                                    isFavorite = favoritesLookup(reconstructedPath),
                                    mimeType = mime,
                                    contentUriString = contentUri,
                                    parentDirectory = parentDir,
                                    isHidden = name.startsWith(".")
                                )
                            )
                        }
                    }
                }
            } catch (_: SecurityException) {
                // Skip collection if permission denied
            } catch (_: Exception) {
                // Skip unavailable collection cleanly
            }
        }
        return result
    }

    private fun scanPersistedSafTrees(
        favoritesLookup: (String) -> Boolean,
        excludedPathsNormalized: Set<String>
    ): List<FileItem> {
        val result = ArrayList<FileItem>()
        val persistedUris = try {
            context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri }
        } catch (_: Exception) {
            emptyList()
        }
        if (persistedUris.isEmpty()) return emptyList()

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        for (treeUri in persistedUris) {
            try {
                val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val queue = ArrayDeque<Pair<String, String>>()
                queue.add(rootDocId to treeUri.toString())
                val visitedDocIds = HashSet<String>()

                while (queue.isNotEmpty()) {
                    val (docId, parentUriStr) = queue.removeFirst()
                    if (!visitedDocIds.add(docId)) continue

                    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                    context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                        val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                        val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                        val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                        val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                        while (cursor.moveToNext()) {
                            val childDocId = if (idCol >= 0) cursor.getString(idCol) ?: continue else continue
                            val name = if (nameCol >= 0) cursor.getString(nameCol) ?: childDocId else childDocId
                            if (name == ".linkup_trash" || name == ".linkup_hidden") continue
                            val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                            val isDir = rawMime == DocumentsContract.Document.MIME_TYPE_DIR
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childDocId).toString()
                            val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                            val mod = if (modCol >= 0) cursor.getLong(modCol).takeIf { it > 0L } ?: System.currentTimeMillis() else System.currentTimeMillis()
                            val safPath = "saf://$childDocId/$name"
                            if (isPathExcluded(normalizePathKey(safPath), excludedPathsNormalized)) continue

                            if (isDir) {
                                queue.add(childDocId to docUri)
                                result.add(
                                    FileItem(
                                        id = docUri,
                                        name = name,
                                        path = docUri,
                                        sizeBytes = 0L,
                                        modifiedTime = mod,
                                        isDirectory = true,
                                        extension = "",
                                        category = FileCategory.ALL,
                                        source = StorageSource.SD_CARD,
                                        isFavorite = favoritesLookup(docUri),
                                        mimeType = "vnd.android.document/directory",
                                        contentUriString = docUri,
                                        parentDirectory = parentUriStr,
                                        isHidden = name.startsWith(".")
                                    )
                                )
                            } else {
                                val ext = extractExtension(name)
                                val mime = detectMimeType(name, ext, rawMime)
                                val category = determineCategory(ext, mime, safPath, isDirectory = false)
                                result.add(
                                    FileItem(
                                        id = docUri,
                                        name = name,
                                        path = docUri,
                                        sizeBytes = size,
                                        modifiedTime = mod,
                                        isDirectory = false,
                                        extension = ext,
                                        category = category,
                                        source = StorageSource.SD_CARD,
                                        isFavorite = favoritesLookup(docUri),
                                        mimeType = mime,
                                        contentUriString = docUri,
                                        parentDirectory = parentUriStr,
                                        isHidden = name.startsWith(".")
                                    )
                                )
                            }
                        }
                    }
                }
            } catch (_: SecurityException) {
                // Skip revoked tree grant
            } catch (_: Exception) {
                // Skip malformed SAF provider response
            }
        }
        return result
    }

    fun buildDashboardStats(
        items: List<FileItem>,
        devices: List<StorageDevice>
    ): StorageDashboardStats {
        val primary = devices.firstOrNull { it.source == StorageSource.LOCAL } ?: devices.firstOrNull()
        val totalBytes = primary?.totalBytes ?: 0L
        val availableBytes = primary?.freeBytes ?: 0L
        val usedBytes = (totalBytes - availableBytes).coerceAtLeast(0L)

        var filesCount = 0
        var foldersCount = 0
        var hiddenCount = 0
        var totalIndexedBytes = 0L

        val catSizes = EnumMapHelper.createLongMap()
        val catCounts = EnumMapHelper.createIntMap()

        for (item in items) {
            if (item.isHidden) hiddenCount++
            if (item.isDirectory) {
                foldersCount++
            } else {
                filesCount++
                totalIndexedBytes += item.sizeBytes
                catSizes[item.category] = (catSizes[item.category] ?: 0L) + item.sizeBytes
                catCounts[item.category] = (catCounts[item.category] ?: 0) + 1
            }
        }

        return StorageDashboardStats(
            totalBytes = totalBytes,
            usedBytes = usedBytes,
            availableBytes = availableBytes,
            totalFilesCount = filesCount,
            totalFoldersCount = foldersCount,
            hiddenItemsCount = hiddenCount,
            totalIndexedBytes = totalIndexedBytes,
            categorySizes = catSizes,
            categoryCounts = catCounts
        )
    }

    fun buildInternalStorageInsight(
        items: List<FileItem>,
        devices: List<StorageDevice>
    ): InternalStorageInsight {
        val localDevice = devices.firstOrNull { it.source == StorageSource.LOCAL && it.totalBytes > 0L }
            ?: return InternalStorageInsight(isAvailable = false)
        val sdMountPrefix = devices.firstOrNull { it.source == StorageSource.SD_CARD }?.mountPath?.trimEnd('/').orEmpty()
        val usbMountPrefix = devices.firstOrNull { it.source == StorageSource.USB }?.mountPath?.trimEnd('/').orEmpty()

        val catSizes = EnumMapHelper.createLongMap()
        val catCounts = EnumMapHelper.createIntMap()
        var count = 0

        for (item in items) {
            if (item.isDirectory) continue
            val isOnOtherPhysical = (sdMountPrefix.isNotEmpty() && item.path.startsWith(sdMountPrefix)) ||
                (usbMountPrefix.isNotEmpty() && item.path.startsWith(usbMountPrefix)) ||
                item.source == StorageSource.SD_CARD ||
                item.source == StorageSource.USB ||
                item.source == StorageSource.GOOGLE_DRIVE
            if (isOnOtherPhysical) continue
            count++
            catSizes[item.category] = (catSizes[item.category] ?: 0L) + item.sizeBytes
            catCounts[item.category] = (catCounts[item.category] ?: 0) + 1
        }

        return InternalStorageInsight(
            isAvailable = true,
            volumeLabel = localDevice.volumeLabel.ifBlank { "Internal Storage" },
            mountPath = localDevice.mountPath,
            totalBytes = localDevice.totalBytes,
            usedBytes = localDevice.usedBytes,
            availableBytes = localDevice.freeBytes,
            indexedFilesCount = count,
            categoryBreakdown = catSizes,
            categoryCounts = catCounts
        )
    }

    fun buildSdCardInsight(
        items: List<FileItem>,
        devices: List<StorageDevice>,
        testOverrideUnmountedVolumeLabel: String? = null
    ): SdCardStorageInsight {
        val sdDevice = devices.firstOrNull { it.source == StorageSource.SD_CARD && it.totalBytes > 0L }
        if (sdDevice != null) {
            val mountPrefix = sdDevice.mountPath.trimEnd('/')
            val catSizes = EnumMapHelper.createLongMap()
            val catCounts = EnumMapHelper.createIntMap()
            for (item in items) {
                if (item.isDirectory) continue
                val belongsToSd = item.source == StorageSource.SD_CARD ||
                    (mountPrefix.isNotEmpty() && item.path.startsWith(mountPrefix))
                if (!belongsToSd) continue
                catSizes[item.category] = (catSizes[item.category] ?: 0L) + item.sizeBytes
                catCounts[item.category] = (catCounts[item.category] ?: 0) + 1
            }
            val readable = mountPrefix.isEmpty() || File(mountPrefix).let { !it.exists() || it.canRead() }
            return SdCardStorageInsight(
                isDetected = true,
                isMounted = true,
                isReadable = readable,
                volumeLabel = sdDevice.volumeLabel.ifBlank { "SD Card" },
                mountPath = sdDevice.mountPath,
                totalBytes = sdDevice.totalBytes,
                usedBytes = sdDevice.usedBytes,
                availableBytes = sdDevice.freeBytes,
                statusMessage = if (readable) "Mounted and accessible" else "Mounted (limited permission)",
                categoryBreakdown = catSizes,
                categoryCounts = catCounts
            )
        }

        if (!testOverrideUnmountedVolumeLabel.isNullOrBlank()) {
            return SdCardStorageInsight(
                isDetected = true,
                isMounted = false,
                isReadable = false,
                volumeLabel = testOverrideUnmountedVolumeLabel,
                statusMessage = "SD card detected but not mounted"
            )
        }

        try {
            val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            val volumes = storageManager?.storageVolumes ?: emptyList()
            for (vol in volumes) {
                if (vol.isPrimary) continue
                val desc = runCatching { vol.getDescription(context) }.getOrNull().orEmpty()
                val isUsb = desc.contains("usb", ignoreCase = true) || desc.contains("otg", ignoreCase = true)
                if (!isUsb && (vol.isRemovable || desc.contains("sd", ignoreCase = true))) {
                    val state = vol.state
                    val isMounted = state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY
                    val label = desc.ifBlank { "SD Card" }
                    return if (isMounted) {
                        val rootFile = resolveVolumeDirectory(vol)
                        val stat = rootFile?.takeIf { it.exists() }?.let { runCatching { StatFs(it.path) }.getOrNull() }
                        val total = stat?.let { it.blockCountLong * it.blockSizeLong } ?: 0L
                        val free = stat?.let { it.availableBlocksLong * it.blockSizeLong } ?: 0L
                        SdCardStorageInsight(
                            isDetected = true,
                            isMounted = true,
                            isReadable = rootFile?.canRead() == true,
                            volumeLabel = label,
                            mountPath = rootFile?.absolutePath.orEmpty(),
                            totalBytes = total,
                            usedBytes = (total - free).coerceAtLeast(0L),
                            availableBytes = free,
                            statusMessage = if (total > 0L) "Permission needed to index SD card" else "Mounted ($label)"
                        )
                    } else {
                        SdCardStorageInsight(
                            isDetected = true,
                            isMounted = false,
                            isReadable = false,
                            volumeLabel = label,
                            statusMessage = when (state) {
                                Environment.MEDIA_REMOVED, Environment.MEDIA_BAD_REMOVAL -> "SD card removed"
                                Environment.MEDIA_EJECTING -> "SD card ejecting"
                                Environment.MEDIA_UNMOUNTABLE -> "SD card cannot be mounted"
                                else -> "SD card unmounted ($state)"
                            }
                        )
                    }
                }
            }
        } catch (_: Exception) {
            // Fall through gracefully on restricted ROMs
        }

        return SdCardStorageInsight(
            isDetected = false,
            isMounted = false,
            isReadable = false,
            volumeLabel = "SD Card",
            statusMessage = "No SD card detected on this device"
        )
    }

    fun buildCloudStorageInsights(
        cloudAccounts: List<CloudAccount>,
        externalAccounts: List<ExternalStorageAccount>
    ): List<CloudStorageInsight> {
        val result = ArrayList<CloudStorageInsight>()
        val seenIds = HashSet<String>()

        for (account in cloudAccounts) {
            val provider = when (account.provider) {
                com.example.data.cloud.CloudProvider.GOOGLE_DRIVE -> CloudInsightProvider.GOOGLE_DRIVE
            }
            seenIds.add(account.id)
            val hasQuota = account.quotaTotalBytes > 0L || account.quotaUsedBytes > 0L
            val available = if (account.quotaTotalBytes > 0L) {
                (account.quotaTotalBytes - account.quotaUsedBytes).coerceAtLeast(0L)
            } else 0L
            val syncLabel = if (account.lastSyncedAtMs > 0L) {
                SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(account.lastSyncedAtMs))
            } else {
                account.statusDetail ?: "Connected"
            }
            result.add(
                CloudStorageInsight(
                    id = account.id,
                    provider = provider,
                    accountName = account.displayName.ifBlank { account.storageName },
                    accountEmail = account.emailOrUsername,
                    totalQuotaBytes = account.quotaTotalBytes,
                    usedBytes = account.quotaUsedBytes,
                    availableBytes = available,
                    hasQuotaMetadata = hasQuota,
                    isConnected = account.status == CloudConnectionStatus.CONNECTED ||
                        account.status == CloudConnectionStatus.REFRESHING,
                    statusLabel = account.status.label,
                    lastSyncLabel = syncLabel
                )
            )
        }

        for (ext in externalAccounts) {
            if (!seenIds.add(ext.id)) continue
            val provider = CloudInsightProvider.fromRawProvider(ext.provider) ?: continue
            val hasQuota = ext.totalBytes > 0L || ext.usedBytes > 0L
            val available = if (ext.totalBytes > 0L) (ext.totalBytes - ext.usedBytes).coerceAtLeast(0L) else 0L
            result.add(
                CloudStorageInsight(
                    id = ext.id,
                    provider = provider,
                    accountName = ext.name.ifBlank { provider.displayName },
                    accountEmail = ext.accountEmailOrHost,
                    totalQuotaBytes = ext.totalBytes,
                    usedBytes = ext.usedBytes,
                    availableBytes = available,
                    hasQuotaMetadata = hasQuota,
                    isConnected = ext.isConnected,
                    statusLabel = if (ext.isConnected) "Connected" else "Offline",
                    lastSyncLabel = ext.lastSyncTime
                )
            )
        }

        return result
    }

    /**
     * Scans accessible directories and returns ONLY genuinely empty folders.
     * Any directory containing hidden files (dot-files), nested files, or subdirectories is NOT empty.
     */
    fun scanEmptyFolders(
        customRoots: List<Pair<File, StorageSource>>? = null,
        excludedPathsNormalized: Set<String> = emptySet()
    ): List<EmptyFolderItem> {
        val permStatus = StoragePermissionHelper.getPermissionStatus(context)
        if (customRoots == null && !permStatus.canBrowseFilesystem && !permStatus.hasAnyAccess) {
            return emptyList()
        }

        val devices = if (customRoots == null) discoverStorageDevices() else emptyList()
        val roots: List<Pair<File, StorageSource>> = customRoots ?: run {
            val discovered = devices
                .filter { it.mountPath.isNotBlank() }
                .map { File(it.mountPath) to it.source }
            discovered.ifEmpty { listOf(getPrimaryStorageRoot() to StorageSource.LOCAL) }
        }
        val protectedRootKeys = roots.mapTo(HashSet()) { normalizePathKey(safeCanonicalPath(it.first)) }
        val visited = HashSet<String>()
        val queue = ArrayDeque<Pair<File, StorageSource>>()
        val emptyFolders = ArrayList<EmptyFolderItem>()

        for ((root, source) in roots) {
            if (root.exists() && root.isDirectory && root.canRead()) {
                queue.add(root to source)
            }
        }

        while (queue.isNotEmpty()) {
            val (dir, source) = queue.removeFirst()
            val canonical = safeCanonicalPath(dir)
            if (!visited.add(canonical)) continue
            val normKey = normalizePathKey(canonical)
            if (isPathExcluded(normKey, excludedPathsNormalized)) continue

            val dirName = dir.name
            if (dirName == ".linkup_trash" || dirName == ".linkup_hidden" ||
                dirName == "Android" && dir.parentFile?.let { normalizePathKey(safeCanonicalPath(it)) } in protectedRootKeys
            ) {
                continue
            }

            val children = try {
                dir.listFiles()
            } catch (_: SecurityException) {
                null
            } catch (_: Exception) {
                null
            } ?: continue

            if (children.isEmpty()) {
                if (normKey !in protectedRootKeys) {
                    emptyFolders.add(
                        EmptyFolderItem(
                            name = dir.name.ifBlank { dir.absolutePath },
                            path = dir.absolutePath,
                            modifiedTime = dir.lastModified(),
                            parentDirectory = dir.parent ?: "",
                            source = source
                        )
                    )
                }
            } else {
                for (child in children) {
                    if (child.isDirectory && child.canRead()) {
                        queue.add(child to source)
                    }
                }
            }
        }

        return emptyFolders.sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    companion object {
        fun safeCanonicalPath(file: File): String {
            return try {
                file.canonicalPath
            } catch (_: Exception) {
                file.absolutePath
            }
        }

        fun normalizePathKey(path: String): String {
            return path.trimEnd('/').ifEmpty { "/" }
        }

        fun isPathExcluded(normalizedPath: String, excludedNormalized: Set<String>): Boolean {
            if (normalizedPath.contains("/.linkup_hidden/") || normalizedPath.endsWith("/.linkup_hidden") ||
                normalizedPath.contains("/.linkup_trash/") || normalizedPath.endsWith("/.linkup_trash")
            ) {
                return true
            }
            return excludedNormalized.any { ex ->
                normalizedPath == ex || normalizedPath.startsWith("$ex/")
            }
        }

        fun extractExtension(fileName: String): String {
            val dotIdx = fileName.lastIndexOf('.')
            // Avoid treating ".nomedia" or ".gitignore" (single leading dot) as an extension
            if (dotIdx <= 0 || dotIdx == fileName.length - 1) return ""
            return fileName.substring(dotIdx + 1).lowercase(Locale.ROOT)
        }

        fun detectMimeType(fileName: String, extension: String, existingMime: String?): String {
            if (!existingMime.isNullOrBlank() && existingMime != "application/octet-stream") {
                return existingMime
            }
            if (extension.isNotBlank()) {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)?.let { return it }
            }
            return when (extension) {
                "pdf" -> "application/pdf"
                "apk" -> "application/vnd.android.package-archive"
                "apks", "apkm", "xapk", "aab" -> "application/vnd.android.package-archive"
                "zip" -> "application/zip"
                "rar" -> "application/vnd.rar"
                "7z" -> "application/x-7z-compressed"
                "tar" -> "application/x-tar"
                "gz", "tgz" -> "application/gzip"
                "bz2" -> "application/x-bzip2"
                "xz" -> "application/x-xz"
                "mkv" -> "video/x-matroska"
                "mp4", "m4v" -> "video/mp4"
                "mov" -> "video/quicktime"
                "webm" -> "video/webm"
                "avi" -> "video/x-msvideo"
                "flac" -> "audio/flac"
                "opus" -> "audio/opus"
                "m4a" -> "audio/mp4"
                "mp3" -> "audio/mpeg"
                "wav" -> "audio/wav"
                "ogg" -> "audio/ogg"
                "webp" -> "image/webp"
                "heic" -> "image/heic"
                "heif" -> "image/heif"
                "svg" -> "image/svg+xml"
                "md", "markdown", "log", "ini", "cfg", "conf", "yaml", "yml", "toml", "properties" -> "text/plain"
                "txt" -> "text/plain"
                "json" -> "application/json"
                "xml" -> "application/xml"
                "html", "htm" -> "text/html"
                "css" -> "text/css"
                "csv" -> "text/csv"
                "tsv" -> "text/tab-separated-values"
                "doc" -> "application/msword"
                "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                "rtf" -> "application/rtf"
                "odt" -> "application/vnd.oasis.opendocument.text"
                "xls" -> "application/vnd.ms-excel"
                "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
                "ppt" -> "application/vnd.ms-powerpoint"
                "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                "odp" -> "application/vnd.oasis.opendocument.presentation"
                "kt", "kts", "java", "py", "js", "ts", "c", "cpp", "h", "hpp", "sql" -> "text/plain"
                else -> "application/octet-stream"
            }
        }

        fun determineCategory(
            extension: String,
            mimeType: String,
            path: String,
            isDirectory: Boolean
        ): FileCategory {
            if (isDirectory) return FileCategory.ALL
            val ext = extension.lowercase(Locale.ROOT)
            val mime = mimeType.lowercase(Locale.ROOT)

            return when {
                ext == "pdf" || mime == "application/pdf" -> FileCategory.PDF
                ext == "apk" -> FileCategory.APK
                ext in APPLICATION_EXTENSIONS -> FileCategory.APPLICATIONS
                ext in ARCHIVE_EXTENSIONS || mime in ARCHIVE_MIMES -> FileCategory.ARCHIVES
                ext in IMAGE_EXTENSIONS || mime.startsWith("image/") -> FileCategory.IMAGES
                ext in VIDEO_EXTENSIONS || mime.startsWith("video/") -> FileCategory.VIDEOS
                ext in AUDIO_EXTENSIONS || mime.startsWith("audio/") -> FileCategory.AUDIO
                ext in DOCUMENT_EXTENSIONS || mime.startsWith("text/") || mime in DOCUMENT_MIMES -> FileCategory.DOCUMENTS
                isInDownloadsFolder(path) -> FileCategory.DOWNLOADS
                else -> FileCategory.OTHER
            }
        }

        fun isInDownloadsFolder(path: String): Boolean {
            val lower = path.lowercase(Locale.ROOT).replace('\\', '/')
            return lower.contains("/download/") ||
                lower.contains("/downloads/") ||
                lower.contains("/downloaded/") ||
                lower.contains("/linkup/downloaded/") ||
                lower.endsWith("/download") ||
                lower.endsWith("/downloads")
        }

        private val IMAGE_EXTENSIONS = setOf(
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic", "heif", "raw", "dng", "ico", "tiff", "tif", "avif"
        )
        private val VIDEO_EXTENSIONS = setOf(
            "mp4", "mkv", "mov", "avi", "webm", "3gp", "flv", "wmv", "m4v", "ts", "mpg", "mpeg"
        )
        private val AUDIO_EXTENSIONS = setOf(
            "mp3", "wav", "flac", "aac", "ogg", "m4a", "opus", "wma", "mid", "midi", "amr", "aiff"
        )
        private val ARCHIVE_EXTENSIONS = setOf(
            "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz", "zst", "iso", "cab", "lz", "lzma"
        )
        private val APPLICATION_EXTENSIONS = setOf(
            "apks", "apkm", "xapk", "aab", "exe", "msi", "dmg", "deb", "rpm", "appimage", "bat", "sh"
        )
        private val DOCUMENT_EXTENSIONS = setOf(
            "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "rtf", "md", "markdown",
            "csv", "tsv", "json", "xml", "html", "htm", "odt", "ods", "odp", "epub",
            "log", "ini", "cfg", "conf", "yaml", "yml", "toml", "properties",
            "kt", "kts", "java", "py", "js", "ts", "c", "cpp", "h", "hpp", "sql"
        )
        private val ARCHIVE_MIMES = setOf(
            "application/zip", "application/x-rar-compressed", "application/vnd.rar",
            "application/x-7z-compressed", "application/x-tar", "application/gzip", "application/x-bzip2"
        )
        private val DOCUMENT_MIMES = setOf(
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/json",
            "application/xml",
            "application/rtf"
        )
    }

    private object EnumMapHelper {
        fun createLongMap(): MutableMap<FileCategory, Long> {
            val map = LinkedHashMap<FileCategory, Long>()
            for (cat in FileCategory.values()) {
                if (cat != FileCategory.ALL && cat != FileCategory.NOTES) {
                    map[cat] = 0L
                }
            }
            return map
        }

        fun createIntMap(): MutableMap<FileCategory, Int> {
            val map = LinkedHashMap<FileCategory, Int>()
            for (cat in FileCategory.values()) {
                if (cat != FileCategory.ALL && cat != FileCategory.NOTES) {
                    map[cat] = 0
                }
            }
            return map
        }
    }
}
