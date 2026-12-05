package com.example.data.local

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDashboardStats
import com.example.data.model.StorageDevice
import com.example.data.model.StorageScanState
import com.example.data.model.StorageSource
import com.example.util.StoragePermissionHelper
import java.io.File
import java.util.Locale

data class ScannedStorageResult(
    val items: List<FileItem>,
    val devices: List<StorageDevice>,
    val scanState: StorageScanState,
    val dashboardStats: StorageDashboardStats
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
        onProgress: (StorageScanState) -> Unit = {}
    ): ScannedStorageResult {
        val permStatus = StoragePermissionHelper.getPermissionStatus(context)
        val devices = if (customRoots == null) discoverStorageDevices() else emptyList()

        val rootsToScan: List<Pair<File, StorageSource>> = customRoots ?: run {
            val list = devices.map { File(it.mountPath) to it.source }.toMutableList()
            if (list.isEmpty()) {
                list.add(getPrimaryStorageRoot() to StorageSource.LOCAL)
            }
            list
        }

        val itemsByNormalizedPath = LinkedHashMap<String, FileItem>(1024)
        val visitedCanonicalDirs = HashSet<String>()
        var scannedDirs = 0
        var discoveredFiles = 0
        var discoveredFolders = 0
        var lastProgressEmit = 0L

        fun emitProgress(currentDir: String, finished: Boolean = false) {
            val now = System.currentTimeMillis()
            if (finished || scannedDirs == 1 || (now - lastProgressEmit >= 80L)) {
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

        // 1. Complete iterative BFS traversal of all accessible filesystem roots (no maxDepth limit)
        if (customRoots != null || permStatus.canBrowseFilesystem || permStatus.hasAnyAccess) {
            val queue = ArrayDeque<Triple<File, StorageSource, Boolean>>()
            for ((rootDir, source) in rootsToScan) {
                if (rootDir.exists() && rootDir.canRead()) {
                    queue.add(Triple(rootDir, source, rootDir.name.startsWith(".")))
                }
            }

            while (queue.isNotEmpty()) {
                val (dir, source, parentHidden) = queue.removeFirst()
                val canonicalDir = safeCanonicalPath(dir)
                if (!visitedCanonicalDirs.add(canonicalDir)) {
                    continue
                }

                scannedDirs++
                emitProgress(dir.name.ifBlank { dir.absolutePath })

                val children = try {
                    dir.listFiles()
                } catch (_: SecurityException) {
                    null
                } catch (_: Exception) {
                    null
                } ?: continue

                for (child in children) {
                    try {
                        if (child.name == ".linkup_trash" || child.name == ".linkup_hidden") continue
                        val isHidden = parentHidden || child.name.startsWith(".")
                        val childPath = child.absolutePath
                        val childCanonical = safeCanonicalPath(child)
                        val dedupKey = normalizePathKey(childCanonical)
                        if (isPathExcluded(dedupKey, excludedPathsNormalized)) continue

                        if (child.isDirectory) {
                            if (!itemsByNormalizedPath.containsKey(dedupKey)) {
                                itemsByNormalizedPath[dedupKey] = FileItem(
                                    id = childPath,
                                    name = child.name,
                                    path = childPath,
                                    sizeBytes = 0L,
                                    modifiedTime = child.lastModified(),
                                    isDirectory = true,
                                    extension = "",
                                    category = FileCategory.ALL,
                                    source = source,
                                    isFavorite = favoritesLookup(childPath),
                                    mimeType = "vnd.android.document/directory",
                                    parentDirectory = child.parent ?: "",
                                    isHidden = isHidden
                                )
                                discoveredFolders++
                            }
                            if (child.canRead() && !visitedCanonicalDirs.contains(childCanonical)) {
                                queue.add(Triple(child, source, isHidden))
                            }
                        } else {
                            if (!itemsByNormalizedPath.containsKey(dedupKey)) {
                                val ext = extractExtension(child.name)
                                val mime = detectMimeType(child.name, ext, null)
                                val category = determineCategory(ext, mime, childPath, isDirectory = false)
                                val size = try {
                                    child.length()
                                } catch (_: Exception) {
                                    0L
                                }
                                itemsByNormalizedPath[dedupKey] = FileItem(
                                    id = childPath,
                                    name = child.name,
                                    path = childPath,
                                    sizeBytes = size,
                                    modifiedTime = child.lastModified(),
                                    isDirectory = false,
                                    extension = ext,
                                    category = category,
                                    source = source,
                                    isFavorite = favoritesLookup(childPath),
                                    mimeType = mime,
                                    parentDirectory = child.parent ?: "",
                                    isHidden = isHidden
                                )
                                discoveredFiles++
                            }
                        }
                    } catch (_: SecurityException) {
                        // Skip inaccessible entry cleanly
                    } catch (_: Exception) {
                        // Skip malformed entry cleanly
                    }
                }
            }
        }

        // 2. Scoped Storage & MediaStore Merge (no LIMIT caps; handles Android 11+ scoped storage too)
        if (includeMediaStore && permStatus.canQueryMediaStore) {
            val mediaItems = queryAllMediaStoreEntries(favoritesLookup, excludedPathsNormalized)
            for (media in mediaItems) {
                val mediaFile = File(media.path)
                val canonicalKey = normalizePathKey(
                    if (mediaFile.exists()) safeCanonicalPath(mediaFile) else media.path
                )
                if (isPathExcluded(canonicalKey, excludedPathsNormalized)) continue
                val existing = itemsByNormalizedPath[canonicalKey]
                if (existing != null) {
                    // Enrich existing file entry with its MediaStore contentUri and mime if needed
                    if (existing.contentUriString == null && media.contentUriString != null) {
                        itemsByNormalizedPath[canonicalKey] = existing.copy(
                            contentUriString = media.contentUriString,
                            mimeType = if (existing.mimeType == "application/octet-stream") media.mimeType else existing.mimeType
                        )
                    }
                } else {
                    // File only accessible via MediaStore (e.g. under Scoped Storage without MANAGE_EXTERNAL_STORAGE)
                    itemsByNormalizedPath[canonicalKey] = media
                    if (media.isDirectory) discoveredFolders++ else discoveredFiles++
                }
            }
        }

        val allItems = itemsByNormalizedPath.values.toList()
        val stats = buildDashboardStats(allItems, devices)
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
            dashboardStats = stats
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
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            @Suppress("DEPRECATION")
            add(MediaStore.MediaColumns.DATA)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.MIME_TYPE)
            if (hasRelPath) add(MediaStore.MediaColumns.RELATIVE_PATH)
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
                    val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                    val relCol = if (hasRelPath) cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH) else -1

                    while (cursor.moveToNext()) {
                        val id = if (idCol >= 0) cursor.getLong(idCol) else continue
                        val data = if (dataCol >= 0) cursor.getString(dataCol) ?: "" else ""
                        val rel = if (relCol >= 0) cursor.getString(relCol) ?: "" else ""
                        val rawName = if (nameCol >= 0) cursor.getString(nameCol) else null
                        val name = rawName?.takeIf { it.isNotBlank() }
                            ?: data.substringAfterLast('/', "").ifBlank { "file_$id" }
                        val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                        val rawDate = if (dateCol >= 0) cursor.getLong(dateCol) else 0L
                        val modifiedMs = if (rawDate > 0L) rawDate * 1000L else System.currentTimeMillis()
                        val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null

                        val reconstructedPath = when {
                            data.isNotBlank() -> data
                            rel.isNotBlank() -> "$rootPath/${rel.trim('/')}/$name".replace("//", "/")
                            else -> "$rootPath/$name"
                        }

                        val fileObj = File(reconstructedPath)
                        if (fileObj.exists() && fileObj.isDirectory) continue

                        val ext = extractExtension(name)
                        val mime = detectMimeType(name, ext, rawMime)
                        val category = determineCategory(ext, mime, reconstructedPath, isDirectory = false)
                        val parentDir = fileObj.parent ?: reconstructedPath.substringBeforeLast('/', rootPath)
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
            val lower = path.lowercase(Locale.ROOT)
            return lower.contains("/download/") ||
                lower.contains("/downloads/") ||
                lower.contains("/linkup/downloaded/")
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
