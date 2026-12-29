package com.example.localshare.engine

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.example.data.local.InstalledAppsRepository
import com.example.data.local.StorageScannerEngine
import com.example.data.model.InstalledAppInfo
import com.example.data.model.StorageSource
import com.example.localshare.model.LocalBrowserCategory
import com.example.localshare.model.LocalBrowserItem
import com.example.localshare.model.LocalBrowserSort
import com.example.localshare.model.LocalSelectedFile
import com.example.localshare.model.LocalShareFormatters
import com.example.localshare.model.LocalStorageVolume
import com.example.sharecore.FolderScanner
import com.example.util.StoragePermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext

/**
 * Universal Android filesystem & MediaStore discovery engine shared cleanly for browsing
 * Videos, Music, Pictures, Documents, Downloads, Applications, Other Files, and Folders
 * across internal storage and removable SD card / USB volumes without artificial size limits.
 *
 * Queries indexed MediaStore first with targeted SQL filters, emits progressive batches via
 * [onPartialResults], and bounds filesystem fallback walks with canonical-path cycle guards
 * and wall-clock deadlines so no category can ever hang or spin indefinitely.
 */
object LocalShareFileBrowser {

    private val VIDEO_EXTS = setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v", "wmv", "flv", "ts", "mts")
    private val AUDIO_EXTS = setOf("mp3", "wav", "aac", "flac", "m4a", "ogg", "opus", "wma", "amr", "mid", "aiff")
    private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "dng", "raw", "svg")
    private val APP_EXTS = setOf("apk", "apks", "xapk", "aab", "apkm")
    private val DOC_EXTS = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "rtf", "csv",
        "odt", "ods", "odp", "epub", "md", "json", "xml", "html", "htm", "log"
    )

    private val SKIP_DIRS = setOf("Android", ".thumbnails", ".trash", "lost+found", ".cache")
    private val PRIORITY_DOC_DIRS = listOf("Linkup", "LinkUp", "Documents", "Download", "Downloads", "Telegram", "WhatsApp")
    private val PRIORITY_APK_DIRS = listOf("Linkup", "LinkUp", "Download", "Downloads", "Bluetooth", "Telegram")

    private const val MAX_CATEGORY_SCAN_FILES = 3_500
    private const val MAX_FALLBACK_DEPTH = 6
    private const val FALLBACK_DEADLINE_MS = 5_000L
    private const val FALLBACK_MAX_DIRS_VISITED = 800
    private const val APPS_QUERY_TIMEOUT_MS = 8_000L

    private val DATE_FORMAT_LOCAL = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
    }

    suspend fun discoverVolumes(context: Context): List<LocalStorageVolume> = withContext(Dispatchers.IO) {
        try {
            val devices = StorageScannerEngine(context).discoverStorageDevices()
            devices
                .filter { it.mountPath.isNotBlank() && File(it.mountPath).exists() && File(it.mountPath).canRead() }
                .distinctBy { runCatching { File(it.mountPath).canonicalPath }.getOrDefault(it.mountPath) }
                .mapIndexed { idx, dev ->
                    val label = when (dev.source) {
                        StorageSource.LOCAL -> "Internal Storage"
                        StorageSource.SD_CARD -> if (idx <= 1) "SD Card" else "SD Card $idx"
                        StorageSource.USB -> "USB Storage"
                        else -> dev.source.displayName
                    }
                    LocalStorageVolume(
                        id = dev.mountPath,
                        label = label,
                        rootPath = dev.mountPath,
                        isRemovable = dev.source == StorageSource.SD_CARD || dev.source == StorageSource.USB
                    )
                }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun loadCategory(
        context: Context,
        category: LocalBrowserCategory,
        volumes: List<LocalStorageVolume> = emptyList(),
        currentFolderPath: String? = null,
        onPartialResults: ((List<LocalBrowserItem>) -> Unit)? = null,
        forceReload: Boolean = false
    ): List<LocalBrowserItem> = withContext(Dispatchers.IO) {
        when (category) {
            LocalBrowserCategory.VIDEOS -> loadVideos(context, volumes, onPartialResults)
            LocalBrowserCategory.MUSIC -> loadMusic(context, volumes, onPartialResults)
            LocalBrowserCategory.PICTURES -> loadPictures(context, volumes, onPartialResults)
            LocalBrowserCategory.DOCUMENTS -> loadDocuments(context, volumes, onPartialResults)
            LocalBrowserCategory.DOWNLOADS -> loadDownloads(context, volumes, onPartialResults)
            LocalBrowserCategory.APPLICATIONS -> loadApplications(context, volumes, onPartialResults, forceReload)
            LocalBrowserCategory.OTHER -> loadOtherFiles(context, volumes, onPartialResults)
            LocalBrowserCategory.FOLDERS -> loadFolderContents(context, currentFolderPath, volumes)
            LocalBrowserCategory.ALL -> loadAll(context, volumes, onPartialResults, forceReload)
        }
    }

    /**
     * Checks whether the requested category lacks the Android permission typically required
     * to discover items from shared device storage.
     */
    fun isMissingPermissionForCategory(context: Context, category: LocalBrowserCategory): Boolean {
        val status = StoragePermissionHelper.getPermissionStatus(context)
        return when (category) {
            LocalBrowserCategory.PICTURES -> !status.hasImagesPermission
            LocalBrowserCategory.VIDEOS -> !status.hasVideoPermission
            LocalBrowserCategory.MUSIC -> !status.hasAudioPermission
            LocalBrowserCategory.DOCUMENTS,
            LocalBrowserCategory.FOLDERS,
            LocalBrowserCategory.DOWNLOADS,
            LocalBrowserCategory.OTHER -> !status.canBrowseFilesystem && !status.canQueryMediaStore && !status.hasPersistedSafFolders
            LocalBrowserCategory.APPLICATIONS -> false // PackageManager works without storage permission
            LocalBrowserCategory.ALL -> !status.hasAnyAccess
        }
    }

    fun permissionHintForCategory(category: LocalBrowserCategory): String = when (category) {
        LocalBrowserCategory.PICTURES -> "Allow photo access to browse images stored on your device."
        LocalBrowserCategory.VIDEOS -> "Allow video access to browse videos stored on your device."
        LocalBrowserCategory.MUSIC -> "Allow audio access to browse music and recordings on your device."
        LocalBrowserCategory.DOCUMENTS -> "Allow All Files Access or use the System Picker (SAF) to browse documents stored anywhere on your device."
        LocalBrowserCategory.FOLDERS -> "Allow All Files Access or pick a folder with the System Picker to browse internal storage and SD cards."
        else -> "Allow storage access to display files stored on your device."
    }

    fun filterAndSort(
        items: List<LocalBrowserItem>,
        query: String,
        sort: LocalBrowserSort
    ): List<LocalBrowserItem> {
        val cleanQuery = query.trim().lowercase(Locale.ROOT)
        val filtered = if (cleanQuery.isEmpty()) {
            items
        } else {
            items.filter {
                it.name.lowercase(Locale.ROOT).contains(cleanQuery) ||
                    it.subtitle.lowercase(Locale.ROOT).contains(cleanQuery) ||
                    it.packageName.lowercase(Locale.ROOT).contains(cleanQuery)
            }
        }

        val comparator = when (sort) {
            LocalBrowserSort.DATE_DESC -> compareByDescending<LocalBrowserItem> { it.modifiedTimeMs }.thenBy { it.name.lowercase(Locale.ROOT) }
            LocalBrowserSort.DATE_ASC -> compareBy<LocalBrowserItem> { it.modifiedTimeMs }.thenBy { it.name.lowercase(Locale.ROOT) }
            LocalBrowserSort.NAME_ASC -> compareBy<LocalBrowserItem> { it.name.lowercase(Locale.ROOT) }
            LocalBrowserSort.NAME_DESC -> compareByDescending<LocalBrowserItem> { it.name.lowercase(Locale.ROOT) }
            LocalBrowserSort.SIZE_DESC -> compareByDescending<LocalBrowserItem> { it.sizeBytes }.thenBy { it.name.lowercase(Locale.ROOT) }
            LocalBrowserSort.SIZE_ASC -> compareBy<LocalBrowserItem> { it.sizeBytes }.thenBy { it.name.lowercase(Locale.ROOT) }
        }

        // Always keep directories before files when browsing folders
        return filtered.sortedWith(compareByDescending<LocalBrowserItem> { it.isDirectory }.then(comparator))
    }

    fun toSelectedFile(item: LocalBrowserItem): LocalSelectedFile {
        val cleanName = LocalShareStorage.sanitizeFileName(item.exportFileName.ifBlank { item.name })
        if (item.isDirectory) {
            val summary = if (item.path.isNotBlank()) FolderScanner.computeFolderSummary(item.path) else null
            return LocalSelectedFile(
                id = UUID.randomUUID().toString(),
                name = cleanName,
                sizeBytes = summary?.totalBytes ?: item.sizeBytes.coerceAtLeast(0L),
                mimeType = "inode/directory",
                uri = item.uri,
                filePath = item.path.takeIf { it.isNotBlank() },
                sourceKey = item.key,
                relativePath = cleanName,
                isFolder = true,
                folderFileCount = summary?.fileCount ?: item.childCount,
                folderEmptyCount = summary?.emptyFolderCount ?: 0
            )
        }
        val mime = item.mimeType.ifBlank { guessMimeType(item.name) }
        val filePath = item.path.takeIf { it.isNotBlank() && File(it).let { f -> f.exists() && f.isFile && f.canRead() } }
        return LocalSelectedFile(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            sizeBytes = item.sizeBytes.coerceAtLeast(0L),
            mimeType = mime,
            uri = item.uri,
            filePath = filePath,
            sourceKey = item.key,
            relativePath = cleanName
        )
    }

    /**
     * Resolves a SAF-picked document URI into a selectable [LocalBrowserItem] with real metadata.
     */
    fun resolveSafDocumentItem(context: Context, uri: Uri): LocalBrowserItem? {
        return runCatching {
            var name = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "document" } ?: "document"
            var size = 0L
            var modifiedMs = 0L
            val mime = context.contentResolver.getType(uri)?.takeIf { it.isNotBlank() } ?: guessMimeType(name)
            context.contentResolver.query(
                uri,
                arrayOf(
                    OpenableColumns.DISPLAY_NAME,
                    OpenableColumns.SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED
                ),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        name = cursor.getString(nameIdx).ifBlank { name }
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                    if (modIdx >= 0 && !cursor.isNull(modIdx)) {
                        modifiedMs = cursor.getLong(modIdx).coerceAtLeast(0L)
                    }
                }
            }
            val cat = classifyExtension(name)
            LocalBrowserItem(
                key = uri.toString(),
                name = name,
                path = "",
                uri = uri,
                isDirectory = false,
                sizeBytes = size,
                modifiedTimeMs = modifiedMs,
                mimeType = mime,
                category = cat,
                subtitle = formatFileSubtitle(name, modifiedMs, if (cat == LocalBrowserCategory.DOCUMENTS) "Document" else "File")
            )
        }.getOrNull()
    }

    /**
     * Collects selectable [LocalBrowserItem] entries directly from a SAF-granted folder tree URI
     * so users can pick documents/files inside restricted Android 13+ directories without All Files Access.
     */
    fun collectSafFolderItems(context: Context, treeUri: Uri, maxFiles: Int = 500): List<LocalBrowserItem> {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
        val results = linkedMapOf<String, LocalBrowserItem>()
        val stack = ArrayDeque<Pair<String, Int>>()
        stack.addLast(docId to 0)
        val visited = HashSet<String>()
        val deadline = SystemClock.elapsedRealtime() + FALLBACK_DEADLINE_MS

        while (stack.isNotEmpty() && results.size < maxFiles && SystemClock.elapsedRealtime() < deadline) {
            val (parentDocId, depth) = stack.removeLast()
            if (!visited.add(parentDocId) || depth > MAX_FALLBACK_DEPTH) continue
            val childrenUri = runCatching {
                DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            }.getOrNull() ?: continue
            runCatching {
                context.contentResolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_SIZE,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    while (cursor.moveToNext() && results.size < maxFiles) {
                        val childId = cursor.getString(idIdx) ?: continue
                        val name = cursor.getString(nameIdx).orEmpty().ifBlank { continue }
                        val mime = cursor.getString(mimeIdx).orEmpty()
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            stack.addLast(childId to (depth + 1))
                            continue
                        }
                        val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                        val size = if (!cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                        val modMs = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx).coerceAtLeast(0L) else 0L
                        val cat = classifyExtension(name)
                        results[childUri.toString()] = LocalBrowserItem(
                            key = childUri.toString(),
                            name = name,
                            path = "",
                            uri = childUri,
                            isDirectory = false,
                            sizeBytes = size,
                            modifiedTimeMs = modMs,
                            mimeType = mime.ifBlank { guessMimeType(name) },
                            category = cat,
                            subtitle = formatFileSubtitle(name, modMs, "File")
                        )
                    }
                }
            }
        }
        return results.values.toList()
    }

    fun classifyExtension(fileName: String): LocalBrowserCategory {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when {
            ext in VIDEO_EXTS -> LocalBrowserCategory.VIDEOS
            ext in AUDIO_EXTS -> LocalBrowserCategory.MUSIC
            ext in IMAGE_EXTS -> LocalBrowserCategory.PICTURES
            ext in APP_EXTS -> LocalBrowserCategory.APPLICATIONS
            ext in DOC_EXTS -> LocalBrowserCategory.DOCUMENTS
            else -> LocalBrowserCategory.OTHER
        }
    }

    fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isBlank()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: when (ext) {
                "apk", "apks", "xapk", "apkm" -> "application/vnd.android.package-archive"
                "mkv" -> "video/x-matroska"
                "md" -> "text/markdown"
                "json" -> "application/json"
                "7z" -> "application/x-7z-compressed"
                "rar" -> "application/vnd.rar"
                "rtf" -> "application/rtf"
                "epub" -> "application/epub+zip"
                else -> "application/octet-stream"
            }
    }

    fun formatDateShort(modifiedTimeMs: Long): String {
        if (modifiedTimeMs <= 0L) return ""
        return runCatching { DATE_FORMAT_LOCAL.get()?.format(Date(modifiedTimeMs)).orEmpty() }.getOrDefault("")
    }

    fun formatFileSubtitle(fileName: String, modifiedTimeMs: Long, fallbackType: String): String {
        val ext = fileName.substringAfterLast('.', "").uppercase(Locale.ROOT).ifBlank { fallbackType }
        val dateText = formatDateShort(modifiedTimeMs)
        return if (dateText.isNotBlank()) "$ext • $dateText" else ext
    }

    private suspend fun loadApplications(
        context: Context,
        volumes: List<LocalStorageVolume>,
        onPartialResults: ((List<LocalBrowserItem>) -> Unit)?,
        forceReload: Boolean
    ): List<LocalBrowserItem> {
        val results = linkedMapOf<String, LocalBrowserItem>()
        val seenPaths = mutableSetOf<String>()

        // 1. Fast PackageManager listing (skips slow StorageStatsManager & GET_META_DATA Binder IPC)
        val installedApps: List<InstalledAppInfo> = withTimeoutOrNull(APPS_QUERY_TIMEOUT_MS) {
            runCatching {
                InstalledAppsRepository.getInstance(context).getShareableAppsFast(forceReload = forceReload)
            }.getOrDefault(emptyList())
        }.orEmpty()

        coroutineContext.ensureActive()

        for (app in installedApps) {
            coroutineContext.ensureActive()
            val sourcePath = app.sourceDir
            val apkFile = if (sourcePath.isNotBlank()) File(sourcePath) else null
            val isAccessible = apkFile != null && apkFile.exists() && apkFile.isFile && apkFile.canRead()
            val apkSize = if (isAccessible) {
                apkFile.length().coerceAtLeast(0L)
            } else {
                app.apkSizeBytes.coerceAtLeast(0L)
            }
            val safeAppName = LocalShareStorage.sanitizeFileName(app.appName.ifBlank { app.packageName })
            val safeVer = LocalShareStorage.sanitizeFileName(app.versionName.ifBlank { "1.0" })
            val exportName = "${safeAppName}_${safeVer}.apk"
            val key = "app:${app.packageName}"
            if (isAccessible) {
                seenPaths.add(apkFile.absolutePath)
            }
            val typeTag = if (app.isSystemApp) "System" else "App"
            val subtitle = if (isAccessible) {
                "v${app.versionName.ifBlank { "1.0" }} • $typeTag"
            } else {
                "v${app.versionName.ifBlank { "1.0" }} • APK restricted"
            }
            results[key] = LocalBrowserItem(
                key = key,
                name = app.appName.ifBlank { app.packageName },
                path = if (isAccessible) apkFile.absolutePath else "",
                uri = if (isAccessible) Uri.fromFile(apkFile) else null,
                isDirectory = false,
                sizeBytes = apkSize,
                modifiedTimeMs = app.lastUpdateTimeMs.takeIf { it > 0L }
                    ?: (if (isAccessible) apkFile.lastModified() else 0L),
                mimeType = "application/vnd.android.package-archive",
                category = LocalBrowserCategory.APPLICATIONS,
                subtitle = subtitle,
                packageName = app.packageName,
                exportFileName = exportName,
                isSelectable = isAccessible,
                unavailableReason = if (isAccessible) "" else "APK file is not accessible on this device and cannot be shared directly."
            )
        }

        // Emit installed apps immediately before looking for standalone APK packages
        if (results.isNotEmpty()) {
            onPartialResults?.invoke(results.values.toList())
        }

        coroutineContext.ensureActive()

        // 2. Include standalone APK/XAPK/APKS packages via targeted MediaStore query + priority dirs
        val standaloneResults = linkedMapOf<String, LocalBrowserItem>()
        queryMediaStoreFilesFiltered(
            context = context,
            targetCategory = LocalBrowserCategory.APPLICATIONS,
            extensions = APP_EXTS,
            out = standaloneResults,
            maxItems = 500
        )
        coroutineContext.ensureActive()
        scanPriorityDirectories(
            context = context,
            volumes = volumes,
            priorityNames = PRIORITY_APK_DIRS,
            targetCategory = LocalBrowserCategory.APPLICATIONS,
            out = standaloneResults,
            maxItems = 500,
            deadlineMs = 2_000L
        )
        coroutineContext.ensureActive()
        if (standaloneResults.size < 500) {
            scanFilesystemFallback(
                context = context,
                volumes = volumes,
                targetCategory = LocalBrowserCategory.APPLICATIONS,
                out = standaloneResults,
                deadlineMs = 2_000L,
                maxDepth = 2
            )
        }
        for (apk in standaloneResults.values) {
            if (results.size >= MAX_CATEGORY_SCAN_FILES) break
            if (apk.path.isNotBlank() && apk.path in seenPaths) continue
            if (!results.containsKey(apk.key)) {
                results[apk.key] = apk
            }
        }
        return results.values.toList()
    }

    private suspend fun loadDocuments(
        context: Context,
        volumes: List<LocalStorageVolume>,
        onPartialResults: ((List<LocalBrowserItem>) -> Unit)?
    ): List<LocalBrowserItem> {
        val results = linkedMapOf<String, LocalBrowserItem>()

        // 1. Indexed MediaStore.Files query FIRST with targeted SQL extension filter for instant results
        queryMediaStoreFilesFiltered(
            context = context,
            targetCategory = LocalBrowserCategory.DOCUMENTS,
            extensions = DOC_EXTS,
            out = results,
            maxItems = MAX_CATEGORY_SCAN_FILES
        )
        if (results.isNotEmpty()) {
            onPartialResults?.invoke(results.values.toList())
        }

        coroutineContext.ensureActive()

        // 2. Fast scan of priority document directories (Linkup, Documents, Download, Downloads, etc.)
        val countBeforePriority = results.size
        scanPriorityDirectories(
            context = context,
            volumes = volumes,
            priorityNames = PRIORITY_DOC_DIRS,
            targetCategory = LocalBrowserCategory.DOCUMENTS,
            out = results,
            maxItems = MAX_CATEGORY_SCAN_FILES,
            deadlineMs = 3_000L
        )
        if (results.size > countBeforePriority) {
            onPartialResults?.invoke(results.values.toList())
        }

        coroutineContext.ensureActive()

        // 3. Bounded cycle-safe fallback walk across remaining top-level folders (only if room remains)
        if (results.size < MAX_CATEGORY_SCAN_FILES) {
            val countBeforeWalk = results.size
            scanFilesystemFallback(
                context = context,
                volumes = volumes,
                targetCategory = LocalBrowserCategory.DOCUMENTS,
                out = results,
                deadlineMs = FALLBACK_DEADLINE_MS,
                onBatch = {
                    if (results.size > countBeforeWalk) {
                        onPartialResults?.invoke(results.values.toList())
                    }
                }
            )
        }

        return results.values.toList()
    }

    private suspend fun loadOtherFiles(
        context: Context,
        volumes: List<LocalStorageVolume>,
        onPartialResults: ((List<LocalBrowserItem>) -> Unit)?
    ): List<LocalBrowserItem> {
        val results = linkedMapOf<String, LocalBrowserItem>()
        queryMediaStoreFilesFiltered(
            context = context,
            targetCategory = LocalBrowserCategory.OTHER,
            extensions = null,
            out = results,
            maxItems = MAX_CATEGORY_SCAN_FILES
        )
        if (results.isNotEmpty()) {
            onPartialResults?.invoke(results.values.toList())
        }
        coroutineContext.ensureActive()
        if (results.size < MAX_CATEGORY_SCAN_FILES) {
            scanPriorityDirectories(
                context = context,
                volumes = volumes,
                priorityNames = PRIORITY_DOC_DIRS,
                targetCategory = LocalBrowserCategory.OTHER,
                out = results,
                maxItems = MAX_CATEGORY_SCAN_FILES,
                deadlineMs = 3_000L
            )
        }
        return results.values.toList()
    }

    private suspend fun loadAll(
        context: Context,
        volumes: List<LocalStorageVolume>,
        onPartialResults: ((List<LocalBrowserItem>) -> Unit)?,
        forceReload: Boolean
    ): List<LocalBrowserItem> {
        val results = linkedMapOf<String, LocalBrowserItem>()
        fun mergeAndEmit(batch: List<LocalBrowserItem>) {
            var added = 0
            for (item in batch) {
                if (results.size >= MAX_CATEGORY_SCAN_FILES) break
                if (!item.isDirectory && !results.containsKey(item.key)) {
                    results[item.key] = item
                    added++
                }
            }
            if (added > 0) {
                onPartialResults?.invoke(results.values.toList())
            }
        }

        mergeAndEmit(loadPictures(context, volumes, null))
        coroutineContext.ensureActive()
        if (results.size < MAX_CATEGORY_SCAN_FILES) mergeAndEmit(loadVideos(context, volumes, null))
        coroutineContext.ensureActive()
        if (results.size < MAX_CATEGORY_SCAN_FILES) mergeAndEmit(loadMusic(context, volumes, null))
        coroutineContext.ensureActive()
        if (results.size < MAX_CATEGORY_SCAN_FILES) mergeAndEmit(loadDocuments(context, volumes, null))
        coroutineContext.ensureActive()
        if (results.size < MAX_CATEGORY_SCAN_FILES) mergeAndEmit(loadDownloads(context, volumes, null))
        coroutineContext.ensureActive()
        if (results.size < MAX_CATEGORY_SCAN_FILES) mergeAndEmit(loadApplications(context, volumes, null, forceReload))
        coroutineContext.ensureActive()
        if (results.size < MAX_CATEGORY_SCAN_FILES) mergeAndEmit(loadOtherFiles(context, volumes, null))

        return results.values.toList()
    }

    private suspend fun loadDownloads(
        context: Context,
        volumes: List<LocalStorageVolume>,
        onPartialResults: ((List<LocalBrowserItem>) -> Unit)?
    ): List<LocalBrowserItem> {
        val results = linkedMapOf<String, LocalBrowserItem>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val uri = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL)
                val projection = arrayOf(
                    MediaStore.Downloads._ID,
                    MediaStore.Downloads.DISPLAY_NAME,
                    MediaStore.Downloads.SIZE,
                    MediaStore.Downloads.DATE_MODIFIED,
                    MediaStore.Downloads.MIME_TYPE,
                    MediaStore.Downloads.DATA
                )
                context.contentResolver.query(
                    uri, projection, "${MediaStore.Downloads.SIZE} >= 0", null,
                    "${MediaStore.Downloads.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                    val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DATE_MODIFIED)
                    val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Downloads.MIME_TYPE)
                    val dataIdx = cursor.getColumnIndex(MediaStore.Downloads.DATA)
                    while (cursor.moveToNext() && results.size < MAX_CATEGORY_SCAN_FILES) {
                        coroutineContext.ensureActive()
                        val id = cursor.getLong(idIdx)
                        val name = cursor.getString(nameIdx).orEmpty().ifBlank { "download_$id" }
                        val size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                        val modMs = cursor.getLong(dateIdx) * 1000L
                        val mime = cursor.getString(mimeIdx).orEmpty().ifBlank { guessMimeType(name) }
                        val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                        val contentUri = ContentUris.withAppendedId(uri, id)
                        val key = path.ifBlank { contentUri.toString() }
                        results[key] = LocalBrowserItem(
                            key = key,
                            name = name,
                            path = path,
                            uri = contentUri,
                            sizeBytes = size,
                            modifiedTimeMs = modMs,
                            mimeType = mime,
                            category = classifyExtension(name),
                            subtitle = formatFileSubtitle(name, modMs, "Download")
                        )
                    }
                }
            }
        }
        if (results.isNotEmpty()) {
            onPartialResults?.invoke(results.values.toList())
        }

        // Also walk Download folders directly on every accessible volume (internal + SD card)
        val candidateDirs = buildList {
            runCatching { add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)) }
            volumes.forEach { vol ->
                add(File(vol.rootPath, "Download"))
                add(File(vol.rootPath, "Downloads"))
            }
        }.distinctBy { safeCanonical(it) }

        for (dir in candidateDirs) {
            coroutineContext.ensureActive()
            if (!dir.exists() || !dir.isDirectory || !dir.canRead()) continue
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                coroutineContext.ensureActive()
                if (child.name.startsWith('.') || results.size >= MAX_CATEGORY_SCAN_FILES) continue
                val key = child.absolutePath
                if (results.containsKey(key)) continue
                if (child.isDirectory) {
                    val count = runCatching { child.listFiles()?.size ?: 0 }.getOrDefault(0)
                    results[key] = LocalBrowserItem(
                        key = key,
                        name = child.name,
                        path = key,
                        isDirectory = true,
                        modifiedTimeMs = child.lastModified(),
                        category = LocalBrowserCategory.FOLDERS,
                        childCount = count,
                        subtitle = "$count item${if (count == 1) "" else "s"} • Folder"
                    )
                } else if (child.isFile && child.canRead()) {
                    val modMs = child.lastModified()
                    results[key] = LocalBrowserItem(
                        key = key,
                        name = child.name,
                        path = key,
                        uri = Uri.fromFile(child),
                        sizeBytes = child.length().coerceAtLeast(0L),
                        modifiedTimeMs = modMs,
                        mimeType = guessMimeType(child.name),
                        category = classifyExtension(child.name),
                        subtitle = formatFileSubtitle(child.name, modMs, "Download")
                    )
                }
            }
        }
        return results.values.toList()
    }

    private suspend fun loadVideos(
        context: Context,
        volumes: List<LocalStorageVolume>,
        onPartialResults: ((List<LocalBrowserItem>) -> Unit)?
    ): List<LocalBrowserItem> {
        val results = linkedMapOf<String, LocalBrowserItem>()
        runCatching {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.DATE_MODIFIED,
                MediaStore.Video.Media.MIME_TYPE,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.DATA
            )
            context.contentResolver.query(
                uri, projection, "${MediaStore.Video.Media.SIZE} > 0", null,
                "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
                val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val dataIdx = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                while (cursor.moveToNext() && results.size < MAX_CATEGORY_SCAN_FILES) {
                    coroutineContext.ensureActive()
                    val id = cursor.getLong(idIdx)
                    val contentUri = ContentUris.withAppendedId(uri, id)
                    val name = cursor.getString(nameIdx).orEmpty().ifBlank { "video_$id.mp4" }
                    val size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    val modMs = cursor.getLong(dateIdx) * 1000L
                    val mime = cursor.getString(mimeIdx).orEmpty().ifBlank { guessMimeType(name) }
                    val durMs = cursor.getLong(durIdx).coerceAtLeast(0L)
                    val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                    val key = path.ifBlank { contentUri.toString() }
                    val durText = LocalShareFormatters.formatDuration(durMs)
                    results[key] = LocalBrowserItem(
                        key = key,
                        name = name,
                        path = path,
                        uri = contentUri,
                        sizeBytes = size,
                        modifiedTimeMs = modMs,
                        mimeType = mime,
                        category = LocalBrowserCategory.VIDEOS,
                        durationMs = durMs,
                        subtitle = if (durText.isNotBlank()) durText else "Video"
                    )
                }
            }
        }
        if (results.isNotEmpty()) {
            onPartialResults?.invoke(results.values.toList())
        } else {
            scanFilesystemFallback(context, volumes, LocalBrowserCategory.VIDEOS, results, FALLBACK_DEADLINE_MS)
        }
        return results.values.toList()
    }

    private suspend fun loadMusic(
        context: Context,
        volumes: List<LocalStorageVolume>,
        onPartialResults: ((List<LocalBrowserItem>) -> Unit)?
    ): List<LocalBrowserItem> {
        val results = linkedMapOf<String, LocalBrowserItem>()
        runCatching {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DATE_MODIFIED,
                MediaStore.Audio.Media.MIME_TYPE,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.DATA
            )
            context.contentResolver.query(
                uri, projection, "${MediaStore.Audio.Media.SIZE} > 0", null,
                "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val artistIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dataIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                while (cursor.moveToNext() && results.size < MAX_CATEGORY_SCAN_FILES) {
                    coroutineContext.ensureActive()
                    val id = cursor.getLong(idIdx)
                    val contentUri = ContentUris.withAppendedId(uri, id)
                    val name = cursor.getString(nameIdx).orEmpty().ifBlank { "audio_$id.mp3" }
                    val artist = cursor.getString(artistIdx).orEmpty()
                        .takeIf { it.isNotBlank() && it != "<unknown>" }.orEmpty()
                    val size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    val modMs = cursor.getLong(dateIdx) * 1000L
                    val mime = cursor.getString(mimeIdx).orEmpty().ifBlank { guessMimeType(name) }
                    val durMs = cursor.getLong(durIdx).coerceAtLeast(0L)
                    val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                    val key = path.ifBlank { contentUri.toString() }
                    val durText = LocalShareFormatters.formatDuration(durMs)
                    val subtitle = listOf(artist, durText).filter { it.isNotBlank() }.joinToString(" • ")
                    results[key] = LocalBrowserItem(
                        key = key,
                        name = name,
                        path = path,
                        uri = contentUri,
                        sizeBytes = size,
                        modifiedTimeMs = modMs,
                        mimeType = mime,
                        category = LocalBrowserCategory.MUSIC,
                        durationMs = durMs,
                        subtitle = subtitle.ifBlank { "Audio" }
                    )
                }
            }
        }
        if (results.isNotEmpty()) {
            onPartialResults?.invoke(results.values.toList())
        } else {
            scanFilesystemFallback(context, volumes, LocalBrowserCategory.MUSIC, results, FALLBACK_DEADLINE_MS)
        }
        return results.values.toList()
    }

    private suspend fun loadPictures(
        context: Context,
        volumes: List<LocalStorageVolume>,
        onPartialResults: ((List<LocalBrowserItem>) -> Unit)?
    ): List<LocalBrowserItem> {
        val results = linkedMapOf<String, LocalBrowserItem>()
        runCatching {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.SIZE,
                MediaStore.Images.Media.DATE_MODIFIED,
                MediaStore.Images.Media.MIME_TYPE,
                MediaStore.Images.Media.DATA
            )
            context.contentResolver.query(
                uri, projection, "${MediaStore.Images.Media.SIZE} > 0", null,
                "${MediaStore.Images.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                val dataIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
                while (cursor.moveToNext() && results.size < MAX_CATEGORY_SCAN_FILES) {
                    coroutineContext.ensureActive()
                    val id = cursor.getLong(idIdx)
                    val contentUri = ContentUris.withAppendedId(uri, id)
                    val name = cursor.getString(nameIdx).orEmpty().ifBlank { "image_$id.jpg" }
                    val size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    val modMs = cursor.getLong(dateIdx) * 1000L
                    val mime = cursor.getString(mimeIdx).orEmpty().ifBlank { guessMimeType(name) }
                    val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                    val key = path.ifBlank { contentUri.toString() }
                    results[key] = LocalBrowserItem(
                        key = key,
                        name = name,
                        path = path,
                        uri = contentUri,
                        sizeBytes = size,
                        modifiedTimeMs = modMs,
                        mimeType = mime,
                        category = LocalBrowserCategory.PICTURES,
                        subtitle = name.substringAfterLast('.', "").uppercase(Locale.ROOT).ifBlank { "Image" }
                    )
                }
            }
        }
        if (results.isNotEmpty()) {
            onPartialResults?.invoke(results.values.toList())
        } else {
            scanFilesystemFallback(context, volumes, LocalBrowserCategory.PICTURES, results, FALLBACK_DEADLINE_MS)
        }
        return results.values.toList()
    }

    /**
     * Queries MediaStore.Files using a targeted SQL selection for known extensions when provided
     * so Android returns documents/APKs immediately without scanning unrelated rows.
     */
    private suspend fun queryMediaStoreFilesFiltered(
        context: Context,
        targetCategory: LocalBrowserCategory,
        extensions: Set<String>?,
        out: MutableMap<String, LocalBrowserItem>,
        maxItems: Int
    ) {
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.DATA
        )

        val (selection, selectionArgs) = if (!extensions.isNullOrEmpty()) {
            val extClauses = extensions.joinToString(" OR ") {
                "LOWER(${MediaStore.Files.FileColumns.DISPLAY_NAME}) LIKE ?"
            }
            val args = extensions.map { "%.$it" }.toTypedArray()
            "${MediaStore.Files.FileColumns.SIZE} > 0 AND ($extClauses)" to args
        } else {
            "${MediaStore.Files.FileColumns.SIZE} > 0" to null
        }

        // First attempt SQL-filtered query; fall back to broad query if a provider rejects LOWER/LIKE
        val queried = runCatching {
            queryFilesCursor(context, uri, projection, selection, selectionArgs, targetCategory, out, maxItems)
        }.isSuccess
        if (!queried && selectionArgs != null) {
            runCatching {
                queryFilesCursor(
                    context,
                    uri,
                    projection,
                    "${MediaStore.Files.FileColumns.SIZE} > 0",
                    null,
                    targetCategory,
                    out,
                    maxItems
                )
            }
        }
    }

    private suspend fun queryFilesCursor(
        context: Context,
        uri: Uri,
        projection: Array<String>,
        selection: String,
        selectionArgs: Array<String>?,
        targetCategory: LocalBrowserCategory,
        out: MutableMap<String, LocalBrowserItem>,
        maxItems: Int
    ) {
        context.contentResolver.query(
            uri,
            projection,
            selection,
            selectionArgs,
            "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
            val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
            val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
            val dataIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
            while (cursor.moveToNext() && out.size < maxItems) {
                coroutineContext.ensureActive()
                val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                val id = cursor.getLong(idIdx)
                val name = cursor.getString(nameIdx).orEmpty()
                    .ifBlank { path.substringAfterLast('/').ifBlank { "file_$id" } }
                val classified = classifyExtension(name)
                if (classified != targetCategory) continue
                // Skip directory rows without issuing unnecessary stat() when extension matches known file
                val contentUri = ContentUris.withAppendedId(uri, id)
                val key = path.ifBlank { contentUri.toString() }
                if (out.containsKey(key)) continue
                val size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                val modMs = cursor.getLong(dateIdx) * 1000L
                val mime = cursor.getString(mimeIdx).orEmpty().ifBlank { guessMimeType(name) }
                val fallbackType = if (targetCategory == LocalBrowserCategory.APPLICATIONS) "APK" else "File"
                out[key] = LocalBrowserItem(
                    key = key,
                    name = name,
                    path = path,
                    uri = contentUri,
                    sizeBytes = size,
                    modifiedTimeMs = modMs,
                    mimeType = mime,
                    category = targetCategory,
                    subtitle = formatFileSubtitle(name, modMs, fallbackType)
                )
            }
        }
    }

    private suspend fun loadFolderContents(
        context: Context,
        folderPath: String?,
        volumes: List<LocalStorageVolume>
    ): List<LocalBrowserItem> {
        val activeVolumes = if (volumes.isNotEmpty()) volumes else runCatching {
            StorageScannerEngine(context).discoverStorageDevices().map {
                LocalStorageVolume(it.mountPath, it.source.displayName, it.mountPath, it.source == StorageSource.SD_CARD)
            }
        }.getOrDefault(emptyList())

        if (folderPath.isNullOrBlank()) {
            return activeVolumes.mapNotNull { vol ->
                coroutineContext.ensureActive()
                val dir = File(vol.rootPath)
                if (!dir.exists() || !dir.isDirectory) return@mapNotNull null
                val count = runCatching { dir.listFiles()?.count { !it.name.startsWith('.') } ?: 0 }.getOrDefault(0)
                LocalBrowserItem(
                    key = dir.absolutePath,
                    name = vol.label,
                    path = dir.absolutePath,
                    isDirectory = true,
                    modifiedTimeMs = dir.lastModified(),
                    category = LocalBrowserCategory.FOLDERS,
                    childCount = count,
                    subtitle = "$count item${if (count == 1) "" else "s"}"
                )
            }
        }

        val dir = File(folderPath)
        if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return emptyList()
        val children = runCatching { dir.listFiles()?.toList().orEmpty() }.getOrDefault(emptyList())
        return children
            .filter { !it.name.startsWith('.') }
            .map { child ->
                coroutineContext.ensureActive()
                if (child.isDirectory) {
                    val count = runCatching { child.listFiles()?.count { !it.name.startsWith('.') } ?: 0 }.getOrDefault(0)
                    LocalBrowserItem(
                        key = child.absolutePath,
                        name = child.name,
                        path = child.absolutePath,
                        isDirectory = true,
                        modifiedTimeMs = child.lastModified(),
                        category = LocalBrowserCategory.FOLDERS,
                        childCount = count,
                        subtitle = "$count item${if (count == 1) "" else "s"}"
                    )
                } else {
                    val cat = classifyExtension(child.name)
                    val modMs = child.lastModified()
                    LocalBrowserItem(
                        key = child.absolutePath,
                        name = child.name,
                        path = child.absolutePath,
                        uri = Uri.fromFile(child),
                        isDirectory = false,
                        sizeBytes = child.length().coerceAtLeast(0L),
                        modifiedTimeMs = modMs,
                        mimeType = guessMimeType(child.name),
                        category = cat,
                        subtitle = formatFileSubtitle(child.name, modMs, "File")
                    )
                }
            }
    }

    private suspend fun scanPriorityDirectories(
        context: Context,
        volumes: List<LocalStorageVolume>,
        priorityNames: List<String>,
        targetCategory: LocalBrowserCategory,
        out: MutableMap<String, LocalBrowserItem>,
        maxItems: Int,
        deadlineMs: Long
    ) {
        val roots = resolveScanRoots(context, volumes)
        val candidates = ArrayDeque<Pair<File, Int>>()
        val visited = HashSet<String>()
        for (root in roots) {
            for (name in priorityNames) {
                val sub = File(root, name)
                if (sub.exists() && sub.isDirectory && sub.canRead()) {
                    candidates.addLast(sub to 0)
                }
            }
        }
        walkDirectoriesBounded(
            queue = candidates,
            visited = visited,
            targetCategory = targetCategory,
            out = out,
            maxItems = maxItems,
            maxDepth = MAX_FALLBACK_DEPTH,
            deadlineMs = deadlineMs,
            onBatch = null
        )
    }

    private suspend fun scanFilesystemFallback(
        context: Context,
        volumes: List<LocalStorageVolume>,
        targetCategory: LocalBrowserCategory,
        out: MutableMap<String, LocalBrowserItem>,
        deadlineMs: Long,
        maxDepth: Int = MAX_FALLBACK_DEPTH,
        onBatch: (() -> Unit)? = null
    ) {
        val roots = resolveScanRoots(context, volumes)
        val queue = ArrayDeque<Pair<File, Int>>()
        val visited = HashSet<String>()
        for (root in roots) {
            if (root.exists() && root.isDirectory && root.canRead()) {
                queue.addLast(root to 0)
            }
        }
        walkDirectoriesBounded(
            queue = queue,
            visited = visited,
            targetCategory = targetCategory,
            out = out,
            maxItems = MAX_CATEGORY_SCAN_FILES,
            maxDepth = maxDepth,
            deadlineMs = deadlineMs,
            onBatch = onBatch
        )
    }

    private suspend fun walkDirectoriesBounded(
        queue: ArrayDeque<Pair<File, Int>>,
        visited: MutableSet<String>,
        targetCategory: LocalBrowserCategory,
        out: MutableMap<String, LocalBrowserItem>,
        maxItems: Int,
        maxDepth: Int,
        deadlineMs: Long,
        onBatch: (() -> Unit)?
    ) {
        val endTime = SystemClock.elapsedRealtime() + deadlineMs
        var dirsVisited = 0
        var lastEmittedSize = out.size

        // Breadth-first traversal finds shallow user files before diving into deep cache trees
        while (queue.isNotEmpty() && out.size < maxItems && dirsVisited < FALLBACK_MAX_DIRS_VISITED) {
            coroutineContext.ensureActive()
            if (SystemClock.elapsedRealtime() >= endTime) break
            val (dir, depth) = queue.removeFirst()
            if (depth > maxDepth) continue
            val canonical = safeCanonical(dir)
            if (!visited.add(canonical)) continue
            dirsVisited++

            val files = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (f in files) {
                if (out.size >= maxItems) break
                val name = f.name
                if (name.startsWith('.') || name in SKIP_DIRS) continue
                if (f.isDirectory) {
                    if (depth < maxDepth) {
                        queue.addLast(f to (depth + 1))
                    }
                } else if (f.isFile && f.canRead()) {
                    val cat = classifyExtension(name)
                    if (cat == targetCategory) {
                        val key = f.absolutePath
                        if (!out.containsKey(key)) {
                            val modMs = f.lastModified()
                            val fallbackType = if (targetCategory == LocalBrowserCategory.APPLICATIONS) "APK" else "File"
                            out[key] = LocalBrowserItem(
                                key = key,
                                name = name,
                                path = key,
                                uri = Uri.fromFile(f),
                                isDirectory = false,
                                sizeBytes = f.length().coerceAtLeast(0L),
                                modifiedTimeMs = modMs,
                                mimeType = guessMimeType(name),
                                category = cat,
                                subtitle = formatFileSubtitle(name, modMs, fallbackType)
                            )
                        }
                    }
                }
            }

            if (onBatch != null && out.size - lastEmittedSize >= 40) {
                lastEmittedSize = out.size
                onBatch.invoke()
            }
        }
        if (onBatch != null && out.size > lastEmittedSize) {
            onBatch.invoke()
        }
    }

    private fun resolveScanRoots(context: Context, volumes: List<LocalStorageVolume>): List<File> {
        val raw = if (volumes.isNotEmpty()) {
            volumes.map { File(it.rootPath) }
        } else {
            runCatching { listOf(StorageScannerEngine(context).getPrimaryStorageRoot()) }.getOrDefault(emptyList())
        }
        return raw.distinctBy { safeCanonical(it) }
    }

    private fun safeCanonical(file: File): String =
        runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
}
