package com.example.remoteshare.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.example.localshare.engine.LocalShareFileBrowser
import com.example.localshare.model.LocalBrowserCategory
import com.example.localshare.model.LocalBrowserItem
import com.example.localshare.model.LocalBrowserSort
import com.example.localshare.model.LocalStorageVolume
import com.example.remoteshare.model.RemoteCompletedFile
import com.example.remoteshare.model.RemoteErrorReason
import com.example.remoteshare.model.RemoteFileProgress
import com.example.remoteshare.model.RemoteFormatters
import com.example.remoteshare.model.RemoteGeneratedLink
import com.example.remoteshare.model.RemoteSelectedFile
import com.example.remoteshare.model.RemoteShareException
import com.example.remoteshare.model.RemoteShareFileInfo
import com.example.remoteshare.model.RemoteShareInfo
import com.example.remoteshare.model.RemoteShareStage
import com.example.remoteshare.model.RemoteTransferKind
import com.example.remoteshare.model.RemoteTransferProgress
import com.example.share.service.RemoteShareServiceBridge
import com.example.share.service.RemoteShareTransferService
import com.example.sharecore.ConflictResolution
import com.example.sharecore.FolderScanner
import com.example.sharecore.FolderTransferProgress
import com.example.sharecore.ShareFormatters
import com.example.sharecore.TransferCheckpoint
import com.example.sharecore.TransferCheckpointStore
import com.example.sharecore.TransferConflict
import com.example.sharecore.TransferItemStatus
import com.example.sharecore.TransferPathUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Independent bridge passing incoming `linkup://remote-share?token=...` deep links
 * directly into the rebuilt Remote Share screen.
 */
object RemoteShareIncomingLinkBridge {
    private val _pendingLink = MutableStateFlow<String?>(null)
    val pendingLink: StateFlow<String?> = _pendingLink.asStateFlow()

    fun post(rawLink: String) {
        val clean = rawLink.trim()
        if (clean.isNotBlank()) _pendingLink.value = clean
    }

    fun consume(): String? {
        val value = _pendingLink.value
        _pendingLink.value = null
        return value
    }
}

/**
 * Self-contained controller for the rebuilt internet-based Remote Share system.
 * Completely independent from LinkUp Share (`com.example.localshare.*`).
 * - NO artificial speed limit or file/folder size limit.
 * - Full native folder hierarchy & empty folder sharing.
 * - Preserves pending server upload session on transient errors so interrupted uploads RESUME!
 * - Foreground service integration (`RemoteShareTransferService`) with Pause/Resume/Cancel.
 * - Safe overwrite conflict confirmation (Keep Both / Overwrite / Cancel).
 * - Per-file retry for failed downloads, checkpoint persistence, and SHA-256 verification.
 */
class RemoteShareController(
    private val context: Context,
    private val httpClient: RemoteShareHttpClient = RemoteShareHttpClient(),
    private val internetCheck: (() -> Boolean)? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val checkpointStore = TransferCheckpointStore(context)
    private var activeJob: Job? = null
    private var browserJob: Job? = null
    private var activeUploadRef: Triple<String, String, String>? = null // baseUrl, sessionId, uploadToken
    private var pendingPreparedUpload: Triple<List<RemoteSelectedFile>, List<RemoteShareFileInfo>, List<String>>? = null
    private var completedUploadClientIds: MutableSet<String> = mutableSetOf()
    private var completedDownloadFileIds: MutableSet<String> = mutableSetOf()
    private var topLevelFolderRemap: MutableMap<String, String> = mutableMapOf()
    private var completedDownloadRecords: MutableList<RemoteCompletedFile> = mutableListOf()
    private var chosenConflictResolution: ConflictResolution = ConflictResolution.KEEP_BOTH
    private var activeDownloadTargetDir: File? = null

    private var openedFromHome: Boolean = false
    private var receiverReturnStage: RemoteShareStage = RemoteShareStage.HOME

    private val _stage = MutableStateFlow(RemoteShareStage.HOME)
    val stage: StateFlow<RemoteShareStage> = _stage.asStateFlow()

    // --- Universal browser state (independent from LinkUp Share controller state) ---
    private val _browserCategory = MutableStateFlow(LocalBrowserCategory.PICTURES)
    val browserCategory: StateFlow<LocalBrowserCategory> = _browserCategory.asStateFlow()

    private val _browserItems = MutableStateFlow<List<LocalBrowserItem>>(emptyList())
    val browserItems: StateFlow<List<LocalBrowserItem>> = _browserItems.asStateFlow()

    private val _browserQuery = MutableStateFlow("")
    val browserQuery: StateFlow<String> = _browserQuery.asStateFlow()

    private val _browserSort = MutableStateFlow(LocalBrowserSort.DATE_DESC)
    val browserSort: StateFlow<LocalBrowserSort> = _browserSort.asStateFlow()

    private val _currentFolderPath = MutableStateFlow<String?>(null)
    val currentFolderPath: StateFlow<String?> = _currentFolderPath.asStateFlow()

    private val _storageVolumes = MutableStateFlow<List<LocalStorageVolume>>(emptyList())
    val storageVolumes: StateFlow<List<LocalStorageVolume>> = _storageVolumes.asStateFlow()

    private val _isBrowserLoading = MutableStateFlow(false)
    val isBrowserLoading: StateFlow<Boolean> = _isBrowserLoading.asStateFlow()

    private val _isBrowserRefreshing = MutableStateFlow(false)
    val isBrowserRefreshing: StateFlow<Boolean> = _isBrowserRefreshing.asStateFlow()

    private val _browserError = MutableStateFlow<String?>(null)
    val browserError: StateFlow<String?> = _browserError.asStateFlow()

    private val _browserNotice = MutableStateFlow<String?>(null)
    val browserNotice: StateFlow<String?> = _browserNotice.asStateFlow()

    private val categoryCache = ConcurrentHashMap<LocalBrowserCategory, List<LocalBrowserItem>>()
    private val folderCache = ConcurrentHashMap<String, List<LocalBrowserItem>>()
    private val volumeRootCacheKey = "__ROOT__"

    // --- Selection & transfer state ---
    private val _selectedFiles = MutableStateFlow<List<RemoteSelectedFile>>(emptyList())
    val selectedFiles: StateFlow<List<RemoteSelectedFile>> = _selectedFiles.asStateFlow()

    private val _linkInput = MutableStateFlow("")
    val linkInput: StateFlow<String> = _linkInput.asStateFlow()

    private val _generatedLink = MutableStateFlow<RemoteGeneratedLink?>(null)
    val generatedLink: StateFlow<RemoteGeneratedLink?> = _generatedLink.asStateFlow()

    private val _incomingInfo = MutableStateFlow<RemoteShareInfo?>(null)
    val incomingInfo: StateFlow<RemoteShareInfo?> = _incomingInfo.asStateFlow()

    private val _pendingConflicts = MutableStateFlow<List<TransferConflict>>(emptyList())
    val pendingConflicts: StateFlow<List<TransferConflict>> = _pendingConflicts.asStateFlow()

    private val _availableStorageBytes = MutableStateFlow<Long>(-1L)
    val availableStorageBytes: StateFlow<Long> = _availableStorageBytes.asStateFlow()

    private val _preparationState = MutableStateFlow<com.example.remoteshare.model.RemoteTransferPreparation?>(null)
    val preparationState: StateFlow<com.example.remoteshare.model.RemoteTransferPreparation?> = _preparationState.asStateFlow()

    private val _progress = MutableStateFlow(RemoteTransferProgress(kind = RemoteTransferKind.UPLOAD))
    val progress: StateFlow<RemoteTransferProgress> = _progress.asStateFlow()

    private val _completedFiles = MutableStateFlow<List<RemoteCompletedFile>>(emptyList())
    val completedFiles: StateFlow<List<RemoteCompletedFile>> = _completedFiles.asStateFlow()

    private val _errorMessage = MutableStateFlow("")
    val errorMessage: StateFlow<String> = _errorMessage.asStateFlow()

    private val _retryKind = MutableStateFlow<RemoteTransferKind?>(null)
    val retryKind: StateFlow<RemoteTransferKind?> = _retryKind.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private fun registerServiceBridge() {
        RemoteShareServiceBridge.onPauseRequested = { pauseTransfer() }
        RemoteShareServiceBridge.onResumeRequested = { resumeTransfer() }
        RemoteShareServiceBridge.onCancelRequested = { cancelActiveTransfer() }
    }

    private fun clearServiceBridge() {
        RemoteShareServiceBridge.onPauseRequested = null
        RemoteShareServiceBridge.onResumeRequested = null
        RemoteShareServiceBridge.onCancelRequested = null
        RemoteShareTransferService.stop(context)
    }

    private fun syncForegroundService(snap: RemoteTransferProgress) {
        val isUpload = snap.kind == RemoteTransferKind.UPLOAD
        val title = when {
            snap.isPaused -> "Remote Share paused • ${snap.percent}%"
            isUpload -> "Uploading • ${snap.percent}%"
            else -> "Downloading • ${snap.percent}%"
        }
        val text = buildString {
            if (snap.currentFileName.isNotBlank()) append(snap.currentFileName)
            if (snap.totalBytes > 0L) {
                if (isNotEmpty()) append(" • ")
                append("${RemoteFormatters.formatBytes(snap.transferredBytes)} / ${RemoteFormatters.formatBytes(snap.totalBytes)}")
            }
            if (snap.bytesPerSecond > 0L && !snap.isPaused) {
                if (isNotEmpty()) append(" • ")
                append(RemoteFormatters.formatSpeed(snap.bytesPerSecond))
            }
        }.ifBlank { snap.statusNote }
        RemoteShareTransferService.startOrUpdate(
            context = context,
            title = title,
            text = text,
            percent = snap.percent,
            isUpload = isUpload,
            isPaused = snap.isPaused
        )
    }

    fun openSendPicker(fromHome: Boolean = true) {
        openedFromHome = fromHome
        _errorMessage.value = ""
        _stage.value = RemoteShareStage.SENDER_SELECT
        val cat = _browserCategory.value
        val cached = getCachedBrowserItems(cat, _currentFolderPath.value)
        if (cached != null) {
            _browserItems.value = cached
            _isBrowserLoading.value = false
            _isBrowserRefreshing.value = false
        } else if (_browserItems.value.isEmpty()) {
            loadBrowserCategory(cat, _currentFolderPath.value, forceReload = false)
        }
    }

    fun selectBrowserCategory(category: LocalBrowserCategory) {
        if (_browserCategory.value == category && (_browserItems.value.isNotEmpty() || _isBrowserLoading.value)) return
        _browserCategory.value = category
        _browserQuery.value = ""
        _browserError.value = null
        _browserNotice.value = null
        val folderKey = if (category == LocalBrowserCategory.FOLDERS) _currentFolderPath.value else null
        val cached = getCachedBrowserItems(category, folderKey)
        if (cached != null) {
            browserJob?.cancel()
            _browserItems.value = cached
            _isBrowserLoading.value = false
            _isBrowserRefreshing.value = false
            return
        }
        _browserItems.value = emptyList()
        loadBrowserCategory(category, folderKey, forceReload = false)
    }

    fun updateBrowserQuery(query: String) { _browserQuery.value = query }
    fun updateBrowserSort(sort: LocalBrowserSort) { _browserSort.value = sort }

    fun openBrowserFolder(folderPath: String) {
        _browserCategory.value = LocalBrowserCategory.FOLDERS
        _currentFolderPath.value = folderPath
        _browserError.value = null
        val cached = folderCache[folderPath]
        if (cached != null) {
            browserJob?.cancel()
            _browserItems.value = cached
            _isBrowserLoading.value = false
            _isBrowserRefreshing.value = false
            return
        }
        _browserItems.value = emptyList()
        loadBrowserCategory(LocalBrowserCategory.FOLDERS, folderPath, forceReload = false)
    }

    fun navigateBrowserFolderUp() {
        val current = _currentFolderPath.value ?: return
        val isRoot = _storageVolumes.value.any {
            runCatching { File(it.rootPath).canonicalPath == File(current).canonicalPath }.getOrDefault(false)
        }
        val target = if (isRoot) {
            null
        } else {
            File(current).parentFile?.takeIf { it.exists() && it.canRead() }?.absolutePath
        }
        _currentFolderPath.value = target
        val cached = folderCache[target ?: volumeRootCacheKey]
        if (cached != null) {
            browserJob?.cancel()
            _browserItems.value = cached
            _isBrowserLoading.value = false
            _isBrowserRefreshing.value = false
        } else {
            loadBrowserCategory(LocalBrowserCategory.FOLDERS, target, forceReload = false)
        }
    }

    fun refreshBrowser(invalidateAll: Boolean = false) {
        if (invalidateAll) {
            categoryCache.clear()
            folderCache.clear()
        } else {
            val cat = _browserCategory.value
            if (cat == LocalBrowserCategory.FOLDERS) {
                folderCache.remove(_currentFolderPath.value ?: volumeRootCacheKey)
            } else {
                categoryCache.remove(cat)
            }
        }
        loadBrowserCategory(_browserCategory.value, _currentFolderPath.value, forceReload = true)
    }

    fun consumeBrowserNotice() {
        _browserNotice.value = null
    }

    fun addSafDocumentUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    LocalShareFileBrowser.resolveSafDocumentItem(context, uri)
                }
            }
            if (added.isNotEmpty()) {
                val current = _selectedFiles.value.toMutableList()
                val existingKeys = current.mapTo(mutableSetOf()) { it.dedupKey }
                for (item in added) {
                    if (existingKeys.add(item.key)) {
                        val clean = RemoteShareStorage.sanitizeName(item.exportFileName.ifBlank { item.name })
                        current.add(
                            RemoteSelectedFile(
                                id = UUID.randomUUID().toString(),
                                name = clean,
                                sizeBytes = item.sizeBytes.coerceAtLeast(0L),
                                mimeType = item.mimeType.ifBlank { LocalShareFileBrowser.guessMimeType(clean) },
                                uri = item.uri,
                                filePath = null,
                                relativePath = clean,
                                sourceKey = item.key
                            )
                        )
                    }
                }
                _selectedFiles.value = current
                val existingDocs = categoryCache[LocalBrowserCategory.DOCUMENTS].orEmpty()
                val docKeys = existingDocs.mapTo(mutableSetOf()) { it.key }
                val mergedDocs = added.filter { it.key !in docKeys } + existingDocs
                categoryCache[LocalBrowserCategory.DOCUMENTS] = mergedDocs
                if (_browserCategory.value == LocalBrowserCategory.DOCUMENTS) {
                    _browserItems.value = mergedDocs
                    _browserError.value = null
                }
                _browserNotice.value = "Added ${added.size} item${if (added.size == 1) "" else "s"} from System Picker"
            } else {
                _browserNotice.value = "Couldn't read the selected file(s). Try another location."
            }
        }
    }

    fun addSafFolderUri(treeUri: Uri) {
        scope.launch {
            _isBrowserRefreshing.value = true
            try {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        treeUri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                val discovered = withContext(Dispatchers.IO) {
                    LocalShareFileBrowser.collectSafFolderItems(context, treeUri)
                }
                if (discovered.isNotEmpty()) {
                    val cat = _browserCategory.value
                    val currentItems = _browserItems.value
                    val existingKeys = currentItems.mapTo(mutableSetOf()) { it.key }
                    val merged = discovered.filter { it.key !in existingKeys } + currentItems
                    if (cat == LocalBrowserCategory.FOLDERS) {
                        folderCache[_currentFolderPath.value ?: volumeRootCacheKey] = merged
                    } else {
                        categoryCache[cat] = merged
                    }
                    _browserItems.value = merged
                    _browserError.value = null
                    _browserNotice.value = "Loaded ${discovered.size} file${if (discovered.size == 1) "" else "s"} from selected folder"
                } else {
                    _browserNotice.value = "No readable files found inside the selected folder."
                }
            } finally {
                _isBrowserRefreshing.value = false
            }
        }
    }

    private fun getCachedBrowserItems(category: LocalBrowserCategory, folderPath: String?): List<LocalBrowserItem>? {
        return if (category == LocalBrowserCategory.FOLDERS) {
            folderCache[folderPath ?: volumeRootCacheKey]
        } else {
            categoryCache[category]
        }
    }

    private fun cacheBrowserItems(category: LocalBrowserCategory, folderPath: String?, items: List<LocalBrowserItem>) {
        if (category == LocalBrowserCategory.FOLDERS) {
            folderCache[folderPath ?: volumeRootCacheKey] = items
        } else {
            categoryCache[category] = items
        }
    }

    private fun loadBrowserCategory(
        category: LocalBrowserCategory,
        folderPath: String?,
        forceReload: Boolean
    ) {
        browserJob?.cancel()
        val hasVisibleItems = _browserItems.value.isNotEmpty() && _browserCategory.value == category
        _isBrowserLoading.value = !hasVisibleItems
        _isBrowserRefreshing.value = hasVisibleItems
        _browserError.value = null
        browserJob = scope.launch {
            var latestPartial: List<LocalBrowserItem> = emptyList()
            try {
                val vols = if (!forceReload && _storageVolumes.value.isNotEmpty()) {
                    _storageVolumes.value
                } else {
                    LocalShareFileBrowser.discoverVolumes(context).also { _storageVolumes.value = it }
                }
                val loaded = withTimeoutOrNull(15_000L) {
                    LocalShareFileBrowser.loadCategory(
                        context = context,
                        category = category,
                        volumes = vols,
                        currentFolderPath = folderPath,
                        forceReload = forceReload,
                        onPartialResults = { partial ->
                            latestPartial = partial
                            if (_browserCategory.value == category &&
                                (category != LocalBrowserCategory.FOLDERS || _currentFolderPath.value == folderPath)
                            ) {
                                _browserItems.value = partial
                                _isBrowserLoading.value = false
                                _isBrowserRefreshing.value = true
                            }
                        }
                    )
                }
                if (loaded != null) {
                    cacheBrowserItems(category, folderPath, loaded)
                    _browserItems.value = loaded
                    if (loaded.isEmpty() && LocalShareFileBrowser.isMissingPermissionForCategory(context, category)) {
                        _browserError.value = LocalShareFileBrowser.permissionHintForCategory(category)
                    }
                } else {
                    if (latestPartial.isNotEmpty()) {
                        cacheBrowserItems(category, folderPath, latestPartial)
                        _browserItems.value = latestPartial
                        _browserNotice.value = "Showing available ${category.label.lowercase()} — tap Refresh to scan again."
                    } else {
                        _browserItems.value = emptyList()
                        _browserError.value = "Scanning ${category.label.lowercase()} took too long. Tap Retry or use System Picker."
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (latestPartial.isNotEmpty()) {
                    _browserItems.value = latestPartial
                } else {
                    _browserItems.value = emptyList()
                    _browserError.value = e.message?.takeIf { it.isNotBlank() }
                        ?: "Couldn't load ${category.label.lowercase()}. Check permissions and try again."
                }
            } finally {
                _isBrowserLoading.value = false
                _isBrowserRefreshing.value = false
            }
        }
    }

    fun toggleBrowserItem(item: LocalBrowserItem) {
        if (!item.isSelectable) {
            _browserNotice.value = item.unavailableReason.ifBlank {
                "${item.name} cannot be shared directly on this device."
            }
            return
        }
        val existing = _selectedFiles.value
        val already = existing.firstOrNull {
            it.dedupKey == item.key ||
                (!item.path.isBlank() && it.filePath == item.path) ||
                (item.uri != null && it.uri == item.uri)
        }
        if (already != null) {
            _selectedFiles.value = existing.filterNot { it.id == already.id }
            return
        }
        if (item.isDirectory) {
            scope.launch {
                val summary = withContext(Dispatchers.IO) { FolderScanner.computeFolderSummary(item.path) }
                val clean = RemoteShareStorage.sanitizeName(item.name)
                val folderEntry = RemoteSelectedFile(
                    id = UUID.randomUUID().toString(),
                    name = clean,
                    sizeBytes = summary.totalBytes,
                    mimeType = "inode/directory",
                    filePath = item.path,
                    relativePath = clean,
                    isFolder = true,
                    folderFileCount = summary.fileCount,
                    folderEmptyCount = summary.emptyFolderCount,
                    sourceKey = item.key
                )
                val current = _selectedFiles.value
                val deduped = current.filterNot { child ->
                    !child.isFolder && FolderScanner.isPathInsideFolder(child.filePath, item.path)
                }
                if (deduped.none { it.filePath == item.path }) {
                    _selectedFiles.value = deduped + folderEntry
                }
            }
        } else {
            if (existing.any { it.isFolder && FolderScanner.isPathInsideFolder(item.path, it.filePath) }) {
                return
            }
            val clean = RemoteShareStorage.sanitizeName(item.exportFileName.ifBlank { item.name })
            val entry = RemoteSelectedFile(
                id = UUID.randomUUID().toString(),
                name = clean,
                sizeBytes = item.sizeBytes.coerceAtLeast(0L),
                mimeType = item.mimeType.ifBlank { LocalShareFileBrowser.guessMimeType(clean) },
                uri = item.uri,
                filePath = item.path.takeIf { it.isNotBlank() },
                relativePath = clean,
                sourceKey = item.key
            )
            _selectedFiles.value = existing + entry
        }
    }

    fun clearSelectedFiles() {
        _selectedFiles.value = emptyList()
        pendingPreparedUpload = null
        completedUploadClientIds.clear()
    }

    fun openReceiveInput(prefillLink: String? = null, returnTo: RemoteShareStage = _stage.value) {
        receiverReturnStage = if (returnTo == RemoteShareStage.SENDER_SELECT || returnTo == RemoteShareStage.HOME) {
            returnTo
        } else {
            if (openedFromHome) RemoteShareStage.HOME else RemoteShareStage.SENDER_SELECT
        }
        _errorMessage.value = ""
        _incomingInfo.value = null
        _pendingConflicts.value = emptyList()
        if (!prefillLink.isNullOrBlank()) {
            _linkInput.value = prefillLink.trim()
        }
        _stage.value = RemoteShareStage.RECEIVER_INPUT
    }

    fun updateLinkInput(value: String) {
        _linkInput.value = value
    }

    fun stageFilesFromPaths(paths: List<Pair<String, String>>) {
        scope.launch {
            val resolved = withContext(Dispatchers.IO) {
                paths.mapNotNull { (path, mime) -> RemoteShareStorage.resolveFromPath(path, mime) }
            }
            if (resolved.isNotEmpty()) {
                _selectedFiles.value = resolved
                prepareUpload()
            } else {
                _errorMessage.value = "Selected files could not be opened. Check permissions and try again."
                _stage.value = RemoteShareStage.SENDER_SELECT
            }
        }
    }

    fun stageSharedFiles(items: List<com.example.data.model.FileItem>) {
        scope.launch {
            val resolved = withContext(Dispatchers.IO) {
                items.mapNotNull { item ->
                    val contentUri = item.contentUriString?.takeIf { it.isNotBlank() }?.let { android.net.Uri.parse(it) }
                    val resolvedItem = when {
                        item.path.isNotBlank() && java.io.File(item.path).let { it.exists() && it.canRead() } ->
                            RemoteShareStorage.resolveFromPath(item.path, item.mimeType)
                        contentUri != null ->
                            RemoteShareStorage.resolveFromUri(context, contentUri)
                        item.path.startsWith("content://") ->
                            RemoteShareStorage.resolveFromUri(context, android.net.Uri.parse(item.path))
                        else -> null
                    }
                    if (resolvedItem != null && !resolvedItem.isFolder && item.name.isNotBlank()) {
                        val preferred = RemoteShareStorage.sanitizeName(item.name)
                        resolvedItem.copy(name = preferred, relativePath = preferred)
                    } else {
                        resolvedItem
                    }
                }
            }
            if (resolved.isNotEmpty()) {
                _selectedFiles.value = resolved.distinctBy { it.dedupKey }
                prepareUpload()
            } else {
                _errorMessage.value = "Shared files could not be accessed. Please re-share them or grant storage access."
                _stage.value = RemoteShareStage.ERROR
            }
        }
    }

    fun prepareUpload() {
        val chosen = _selectedFiles.value
        if (chosen.isEmpty()) {
            _errorMessage.value = "Select at least one file or folder."
            return
        }
        activeJob?.cancel()
        _errorMessage.value = ""
        _retryKind.value = null
        val initialBytes = chosen.fold(0L) { acc, f -> acc + f.sizeBytes }
        _preparationState.value = com.example.remoteshare.model.RemoteTransferPreparation(
            isChecking = true,
            selectedItemCount = chosen.size,
            fileCount = chosen.count { !it.isFolder },
            folderCount = chosen.count { it.isFolder },
            totalBytes = initialBytes,
            networkLabel = "Checking internet & server…"
        )
        _stage.value = RemoteShareStage.SENDER_PREPARE

        activeJob = scope.launch {
            val prep = withContext(Dispatchers.IO) {
                val online = hasInternet()
                val configured = httpClient.getConfiguredBaseUrl() != null
                val dir = RemoteShareStorage.resolveReceivedDir(context)
                val avail = RemoteShareStorage.getAvailableBytes(dir)
                val (expanded, empties) = RemoteShareStorage.expandSelectionToFilesAndEmptyFolders(context, chosen)

                var validationError = ""
                val validated = ArrayList<RemoteSelectedFile>(expanded.size)
                for (file in expanded) {
                    val err = RemoteShareStorage.validateReadable(context, file)
                    if (err != null) {
                        validationError = err
                        break
                    }
                    val size = RemoteShareStorage.fastFileSizeBytes(context, file)
                    val relPath = RemoteShareStorage.sanitizeRelativePath(file.effectiveRelativePath, file.name)
                    validated.add(file.copy(sizeBytes = size, relativePath = relPath))
                }
                if (validationError.isBlank() && validated.isEmpty() && empties.isEmpty()) {
                    validationError = "No readable files found in your selection."
                }
                val totalBytes = validated.fold(0L) { acc, f -> acc + f.sizeBytes }
                // Typical mobile/Wi-Fi upload estimate (5 MB/s) for display only
                val etaSec = com.example.sharecore.ShareFormatters.formatEtaSeconds(totalBytes, 5L * 1024L * 1024L)
                val netLabel = when {
                    !configured -> "Server URL not configured"
                    !online -> "No internet connection"
                    else -> "Connected — Ready to upload"
                }
                val folderCount = chosen.count { it.isFolder }
                    .coerceAtLeast(
                        validated.mapNotNull { TransferPathUtils.topLevelFolderName(it.effectiveRelativePath) }
                            .distinct().size
                    )
                com.example.remoteshare.model.RemoteTransferPreparation(
                    isChecking = false,
                    selectedItemCount = chosen.size,
                    fileCount = validated.size,
                    folderCount = folderCount,
                    totalBytes = totalBytes,
                    availableLocalBytes = avail,
                    hasInternet = online,
                    isServerConfigured = configured,
                    networkLabel = netLabel,
                    estimatedDurationSec = etaSec,
                    validationError = validationError,
                    readableFiles = validated,
                    emptyFolders = empties
                )
            }
            _preparationState.value = prep
            _availableStorageBytes.value = prep.availableLocalBytes
        }
    }

    fun removeSelectedFile(id: String) {
        _selectedFiles.value = _selectedFiles.value.filterNot { it.id == id }
    }

    fun hasInternet(): Boolean {
        internetCheck?.let { return it() }
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun pauseTransfer() {
        _isPaused.value = true
        httpClient.setPaused(true)
        _progress.value = _progress.value.copy(isPaused = true, statusNote = "Paused")
        syncForegroundService(_progress.value)
    }

    fun resumeTransfer() {
        _isPaused.value = false
        httpClient.setPaused(false)
        val note = if (_progress.value.kind == RemoteTransferKind.UPLOAD) "Uploading…" else "Downloading…"
        _progress.value = _progress.value.copy(isPaused = false, statusNote = note)
        syncForegroundService(_progress.value)
    }

    fun startUpload(resumeExisting: Boolean = false) {
        val chosen = _selectedFiles.value
        if (chosen.isEmpty()) {
            _errorMessage.value = "Select at least one file or folder."
            return
        }
        if (httpClient.getConfiguredBaseUrl() == null) {
            _errorMessage.value = "Remote Share server URL is not configured. Set LINKUP_REMOTE_SHARE_BASE_URL in AI Studio Secrets."
            _retryKind.value = null
            _stage.value = RemoteShareStage.ERROR
            return
        }
        if (!hasInternet()) {
            _errorMessage.value = "No internet connection. Connect to Wi-Fi or mobile data."
            _retryKind.value = RemoteTransferKind.UPLOAD
            _stage.value = RemoteShareStage.ERROR
            return
        }

        activeJob?.cancel()
        _errorMessage.value = ""
        _retryKind.value = null
        _isPaused.value = false
        httpClient.setPaused(false)
        registerServiceBridge()
        _progress.value = RemoteTransferProgress(
            kind = RemoteTransferKind.UPLOAD,
            totalFiles = chosen.size,
            totalBytes = chosen.fold(0L) { acc, f -> acc + f.sizeBytes },
            statusNote = if (resumeExisting) "Resuming upload…" else "Preparing…"
        )
        _stage.value = RemoteShareStage.SENDER_UPLOADING

        activeJob = scope.launch {
            try {
                // 1. Reuse prepared upload spec when resuming an interrupted session
                val (sources, specs, emptyFolders) = if (resumeExisting && pendingPreparedUpload != null) {
                    pendingPreparedUpload!!
                } else {
                    withContext(Dispatchers.IO) {
                        val existingPrep = _preparationState.value
                        val (expanded, empties) = if (existingPrep != null && !existingPrep.isChecking && existingPrep.readableFiles.isNotEmpty()) {
                            existingPrep.readableFiles to existingPrep.emptyFolders
                        } else {
                            RemoteShareStorage.expandSelectionToFilesAndEmptyFolders(context, chosen)
                        }
                        val prepared = expanded.mapIndexed { idx, file ->
                            coroutineContext.ensureActive()
                            val estSize = RemoteShareStorage.fastFileSizeBytes(context, file)
                            _progress.value = _progress.value.copy(
                                currentFileName = file.name,
                                currentFileIndex = idx + 1,
                                statusNote = "Verifying ${file.name}…"
                            )
                            val (size, sha) = RemoteShareStorage.computeSizeAndSha256(context, file) { readBytes ->
                                val pct = if (estSize > 0L) ((readBytes * 100L) / estSize).coerceIn(0L, 100L) else 0L
                                _progress.value = _progress.value.copy(
                                    currentFileName = file.name,
                                    currentFileIndex = idx + 1,
                                    statusNote = "Preparing ${file.name} ($pct%)…"
                                )
                            }
                            val relPath = RemoteShareStorage.sanitizeRelativePath(file.effectiveRelativePath, file.name)
                            val leaf = TransferPathUtils.leafName(relPath).ifBlank { RemoteShareStorage.sanitizeName(file.name) }
                            file.copy(sizeBytes = size, relativePath = relPath) to RemoteShareFileInfo(
                                fileId = "",
                                clientFileId = file.id,
                                name = leaf,
                                sizeBytes = size,
                                mimeType = file.mimeType,
                                sha256 = sha,
                                relativePath = relPath
                            )
                        }
                        Triple(prepared.map { it.first }, prepared.map { it.second }, empties)
                    }.also {
                        pendingPreparedUpload = it
                        completedUploadClientIds.clear()
                    }
                }

                val totalBytes = specs.fold(0L) { acc, f -> acc + f.sizeBytes }

                // 2. Resume existing server upload session if available, else create a new one
                val existingRef = if (resumeExisting) activeUploadRef else null
                val session: CreatedRemoteUpload = if (existingRef != null) {
                    val statusRes = httpClient.getUploadStatus(existingRef.first, existingRef.second, existingRef.third)
                    if (statusRes.isSuccess) {
                        CreatedRemoteUpload(
                            baseUrl = existingRef.first,
                            sessionId = existingRef.second,
                            uploadToken = existingRef.third,
                            chunkSizeBytes = RemoteShareHttpClient.DEFAULT_CHUNK_BYTES,
                            files = statusRes.getOrThrow(),
                            emptyFolders = emptyFolders
                        )
                    } else {
                        httpClient.createUploadSession(specs, emptyFolders).getOrElse { throw it }
                    }
                } else {
                    httpClient.createUploadSession(specs, emptyFolders).getOrElse { throw it }
                }
                activeUploadRef = Triple(session.baseUrl, session.sessionId, session.uploadToken)

                val fileStates = specs.map { spec ->
                    val serverMatch = session.files.firstOrNull {
                        it.clientFileId == spec.clientFileId || it.effectiveRelativePath == spec.effectiveRelativePath
                    }
                    RemoteFileProgress(
                        fileId = serverMatch?.fileId.orEmpty(),
                        name = spec.name,
                        relativePath = spec.effectiveRelativePath,
                        sizeBytes = spec.sizeBytes,
                        transferredBytes = serverMatch?.receivedBytes ?: 0L,
                        status = if (serverMatch?.complete == true) TransferItemStatus.COMPLETED else TransferItemStatus.PENDING
                    )
                }.toMutableList()

                val serverByClient = session.files.associateBy { it.clientFileId }
                val chunkBuf = ByteArray(session.chunkSizeBytes)
                val startMs = System.currentTimeMillis()
                val alreadySentAtStart = fileStates.sumOf { it.transferredBytes }

                fun emitUploadProgress(currentName: String, currentIdx: Int, note: String, paused: Boolean = false) {
                    val totalSent = fileStates.sumOf { it.transferredBytes }.coerceAtMost(totalBytes)
                    val delta = (totalSent - alreadySentAtStart).coerceAtLeast(0L)
                    val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    val speed = if (!paused) (delta * 1000L) / elapsed else 0L
                    val eta = if (!paused) ShareFormatters.formatEtaSeconds((totalBytes - totalSent).coerceAtLeast(0L), speed) else null
                    val doneCount = fileStates.count { it.status == TransferItemStatus.COMPLETED }
                    val failCount = fileStates.count { it.status == TransferItemStatus.FAILED }
                    val pendingCount = (fileStates.size - doneCount - failCount).coerceAtLeast(0)
                    val snap = RemoteTransferProgress(
                        kind = RemoteTransferKind.UPLOAD,
                        currentFileName = currentName,
                        currentFileIndex = currentIdx,
                        totalFiles = sources.size,
                        transferredBytes = totalSent,
                        totalBytes = totalBytes,
                        bytesPerSecond = speed,
                        etaSeconds = eta,
                        completedCount = doneCount,
                        pendingCount = pendingCount,
                        failedCount = failCount,
                        isPaused = paused,
                        files = fileStates.toList(),
                        folderProgress = buildFolderProgress(fileStates),
                        statusNote = note
                    )
                    _progress.value = snap
                    syncForegroundService(snap)
                }

                // 3. Stream each file in SHA-256 verified chunks with pause/resume & reconnect retry
                for ((idx, src) in sources.withIndex()) {
                    coroutineContext.ensureActive()
                    val serverFile = serverByClient[src.id] ?: session.files.getOrNull(idx)
                        ?: throw RemoteShareException(RemoteErrorReason.SERVER_ERROR, "Missing upload slot for ${src.name}.")

                    var offset = serverFile.receivedBytes
                    if (serverFile.complete || offset >= src.sizeBytes) {
                        completedUploadClientIds.add(src.id)
                        fileStates[idx] = fileStates[idx].copy(
                            transferredBytes = src.sizeBytes,
                            status = TransferItemStatus.COMPLETED
                        )
                        continue
                    }

                    fileStates[idx] = fileStates[idx].copy(status = TransferItemStatus.TRANSFERRING)
                    withContext(Dispatchers.IO) {
                        RemoteShareStorage.openStreamAtOffset(context, src, offset).use { input ->
                            while (offset < src.sizeBytes) {
                                coroutineContext.ensureActive()
                                while (_isPaused.value) {
                                    coroutineContext.ensureActive()
                                    fileStates[idx] = fileStates[idx].copy(status = TransferItemStatus.PAUSED)
                                    emitUploadProgress(src.name, idx + 1, "Paused", paused = true)
                                    delay(120L)
                                }
                                fileStates[idx] = fileStates[idx].copy(status = TransferItemStatus.TRANSFERRING)
                                val toRead = minOf(chunkBuf.size.toLong(), src.sizeBytes - offset).toInt()
                                val readCount = readFully(input, chunkBuf, toRead)
                                if (readCount <= 0) break

                                val chunkSha = RemoteShareStorage.sha256Bytes(chunkBuf, readCount)
                                var attempt = 0
                                var done = false
                                var lastErr: Throwable? = null

                                while (attempt < MAX_RETRIES && !done) {
                                    coroutineContext.ensureActive()
                                    val res = httpClient.uploadChunk(
                                        baseUrl = session.baseUrl,
                                        sessionId = session.sessionId,
                                        fileId = serverFile.fileId,
                                        offset = offset,
                                        data = chunkBuf,
                                        length = readCount,
                                        chunkSha256 = chunkSha,
                                        uploadToken = session.uploadToken
                                    )
                                    if (res.isSuccess) {
                                        done = true
                                    } else {
                                        lastErr = res.exceptionOrNull()
                                        attempt++
                                        if (attempt < MAX_RETRIES) {
                                            emitUploadProgress(src.name, idx + 1, "Reconnecting…")
                                            delay(450L * attempt)
                                            val remoteBytes = httpClient.getUploadStatus(
                                                session.baseUrl, session.sessionId, session.uploadToken
                                            ).getOrNull()?.firstOrNull { it.fileId == serverFile.fileId }?.receivedBytes
                                            if (remoteBytes != null && remoteBytes >= offset + readCount) {
                                                done = true
                                            }
                                        }
                                    }
                                }
                                if (!done) {
                                    fileStates[idx] = fileStates[idx].copy(
                                        status = TransferItemStatus.FAILED,
                                        errorMessage = lastErr?.message.orEmpty()
                                    )
                                    throw lastErr ?: RemoteShareException(
                                        RemoteErrorReason.NETWORK_INTERRUPTED,
                                        "Upload interrupted while sending ${src.name}. Tap Retry to resume."
                                    )
                                }
                                offset += readCount
                                fileStates[idx] = fileStates[idx].copy(transferredBytes = offset)
                                emitUploadProgress(src.name, idx + 1, "Uploading…")
                            }
                        }
                    }
                    completedUploadClientIds.add(src.id)
                    fileStates[idx] = fileStates[idx].copy(
                        transferredBytes = src.sizeBytes,
                        status = TransferItemStatus.COMPLETED
                    )
                }

                // 4. Finalize upload -> backend verifies SHA-256 and returns unpredictable HTTPS share link
                emitUploadProgress("", sources.size, "Finalizing link…")
                val link = httpClient.finalizeSession(
                    baseUrl = session.baseUrl,
                    sessionId = session.sessionId,
                    uploadToken = session.uploadToken
                ).getOrElse { throw it }

                clearServiceBridge()
                activeUploadRef = null
                pendingPreparedUpload = null
                completedUploadClientIds.clear()
                _generatedLink.value = link
                _stage.value = RemoteShareStage.SENDER_LINK_READY
                RemoteShareTransferService.postCompletionNotification(
                    context,
                    "Remote Share link ready",
                    "${link.fileCount} file(s) • ${RemoteFormatters.formatBytes(link.totalBytes)}"
                )
            } catch (_: CancellationException) {
                clearServiceBridge()
                _stage.value = RemoteShareStage.SENDER_SELECT
            } catch (e: Exception) {
                // CRITICAL FIX: DO NOT delete pending server session on transient error so Retry RESUMES!
                clearServiceBridge()
                _errorMessage.value = e.message ?: "Upload interrupted. Tap Retry to resume."
                _retryKind.value = if ((e as? RemoteShareException)?.reason == RemoteErrorReason.SERVER_NOT_CONFIGURED) {
                    null
                } else {
                    RemoteTransferKind.UPLOAD
                }
                _stage.value = RemoteShareStage.ERROR
            }
        }
    }

    fun deleteGeneratedLink() {
        val link = _generatedLink.value ?: return
        _isBusy.value = true
        scope.launch {
            httpClient.deleteSession(link.baseUrl, link.sessionId, link.uploadToken)
            _isBusy.value = false
            _generatedLink.value = null
            _selectedFiles.value = emptyList()
            _stage.value = RemoteShareStage.HOME
        }
    }

    fun lookupLink(rawInput: String = _linkInput.value) {
        _linkInput.value = rawInput.trim()
        if (!hasInternet()) {
            _errorMessage.value = "No internet connection. Connect to Wi-Fi or mobile data."
            _retryKind.value = null
            _stage.value = RemoteShareStage.ERROR
            return
        }
        val parsed = httpClient.parseShareLink(rawInput)
        if (parsed.isFailure) {
            _errorMessage.value = parsed.exceptionOrNull()?.message ?: "Invalid Remote Share link."
            _retryKind.value = null
            _stage.value = RemoteShareStage.ERROR
            return
        }
        val ref = parsed.getOrThrow()
        _isBusy.value = true
        _errorMessage.value = ""
        activeJob?.cancel()
        activeJob = scope.launch {
            val res = httpClient.lookupShare(ref.baseUrl, ref.shareToken)
            _isBusy.value = false
            if (res.isSuccess) {
                val info = res.getOrThrow()
                _incomingInfo.value = info
                val savedCp = checkpointStore.load("remote_share", info.sessionId)
                completedDownloadFileIds = savedCp?.completedFileIds?.toMutableSet() ?: mutableSetOf()
                topLevelFolderRemap = mutableMapOf()
                completedDownloadRecords = mutableListOf()
                val avail = withContext(Dispatchers.IO) {
                    val dir = RemoteShareStorage.resolveReceivedDir(context)
                    RemoteShareStorage.getAvailableBytes(dir)
                }
                _availableStorageBytes.value = avail
                _stage.value = RemoteShareStage.RECEIVER_CONFIRM
            } else {
                _errorMessage.value = res.exceptionOrNull()?.message ?: "Unable to retrieve transfer info."
                _retryKind.value = null
                _stage.value = RemoteShareStage.ERROR
            }
        }
    }

    fun declineIncoming() {
        val info = _incomingInfo.value
        if (info != null) {
            scope.launch {
                httpClient.submitDecision(info.baseUrl, info.shareToken, accept = false)
            }
        }
        _pendingConflicts.value = emptyList()
        resetToHome()
    }

    fun acceptAndDownload(targetDir: File? = null, onSaved: () -> Unit = {}) {
        val info = _incomingInfo.value ?: return
        activeDownloadTargetDir = targetDir
        scope.launch {
            val receivedDir = withContext(Dispatchers.IO) {
                (targetDir ?: RemoteShareStorage.resolveReceivedDir(context)).apply { mkdirs() }
            }
            val conflicts = withContext(Dispatchers.IO) {
                RemoteShareStorage.detectConflicts(receivedDir, info)
            }
            if (conflicts.isNotEmpty()) {
                _pendingConflicts.value = conflicts
                return@launch
            }
            startReceiverDownload(ConflictResolution.KEEP_BOTH, targetDir = receivedDir, onSaved = onSaved)
        }
    }

    fun resolveConflictsAndDownload(resolution: ConflictResolution, targetDir: File? = null, onSaved: () -> Unit = {}) {
        _pendingConflicts.value = emptyList()
        if (resolution == ConflictResolution.CANCEL) return
        chosenConflictResolution = resolution
        startReceiverDownload(resolution, targetDir = targetDir ?: activeDownloadTargetDir, onSaved = onSaved)
    }

    private fun startReceiverDownload(
        resolution: ConflictResolution,
        onlyRetryFileIds: Set<String>? = null,
        targetDir: File? = null,
        onSaved: () -> Unit = {}
    ) {
        val info = _incomingInfo.value ?: return
        chosenConflictResolution = resolution
        activeDownloadTargetDir = targetDir
        _errorMessage.value = ""
        _retryKind.value = null
        _isPaused.value = false
        httpClient.setPaused(false)
        registerServiceBridge()
        _progress.value = RemoteTransferProgress(
            kind = RemoteTransferKind.DOWNLOAD,
            totalFiles = info.files.size,
            totalBytes = info.totalBytes,
            pendingCount = info.files.size - completedDownloadFileIds.size,
            completedCount = completedDownloadFileIds.size,
            statusNote = "Connecting…"
        )
        _stage.value = RemoteShareStage.RECEIVER_DOWNLOADING

        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                httpClient.submitDecision(info.baseUrl, info.shareToken, accept = true)
                    .getOrElse { throw it }

                val receivedDir = withContext(Dispatchers.IO) {
                    (targetDir ?: RemoteShareStorage.resolveReceivedDir(context)).apply { mkdirs() }
                }
                val remainingBytes = info.files
                    .filter { it.fileId !in completedDownloadFileIds }
                    .fold(0L) { acc, f -> acc + f.sizeBytes }
                if (!RemoteShareStorage.hasEnoughSpace(receivedDir, remainingBytes)) {
                    throw RemoteShareException(
                        RemoteErrorReason.INSUFFICIENT_STORAGE,
                        "Not enough storage space for ${RemoteFormatters.formatBytes(remainingBytes)}."
                    )
                }

                withContext(Dispatchers.IO) {
                    RemoteShareStorage.recreateEmptyFolders(
                        receivedDir = receivedDir,
                        emptyFolders = info.emptyFolders,
                        resolution = resolution,
                        topLevelFolderRemap = topLevelFolderRemap
                    )
                }

                val fileStates = info.files.map { f ->
                    val done = f.fileId in completedDownloadFileIds
                    RemoteFileProgress(
                        fileId = f.fileId,
                        name = f.name,
                        relativePath = f.effectiveRelativePath,
                        sizeBytes = f.sizeBytes,
                        transferredBytes = if (done) f.sizeBytes else 0L,
                        status = if (done) TransferItemStatus.COMPLETED else TransferItemStatus.PENDING
                    )
                }.toMutableList()

                val startMs = System.currentTimeMillis()
                val failedIds = mutableListOf<String>()

                fun emitDownloadProgress(currentName: String, currentIdx: Int, note: String, paused: Boolean = false) {
                    val totalDone = fileStates.sumOf { it.transferredBytes }.coerceAtMost(info.totalBytes)
                    val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    val speed = if (!paused) (totalDone * 1000L) / elapsed else 0L
                    val eta = if (!paused) ShareFormatters.formatEtaSeconds((info.totalBytes - totalDone).coerceAtLeast(0L), speed) else null
                    val doneCount = fileStates.count { it.status == TransferItemStatus.COMPLETED }
                    val failCount = fileStates.count { it.status == TransferItemStatus.FAILED }
                    val pendingCount = (fileStates.size - doneCount - failCount).coerceAtLeast(0)
                    val snap = RemoteTransferProgress(
                        kind = RemoteTransferKind.DOWNLOAD,
                        currentFileName = currentName,
                        currentFileIndex = currentIdx,
                        totalFiles = info.files.size,
                        transferredBytes = totalDone,
                        totalBytes = info.totalBytes,
                        bytesPerSecond = speed,
                        etaSeconds = eta,
                        completedCount = doneCount,
                        pendingCount = pendingCount,
                        failedCount = failCount,
                        isPaused = paused,
                        files = fileStates.toList(),
                        folderProgress = buildFolderProgress(fileStates),
                        statusNote = note
                    )
                    _progress.value = snap
                    syncForegroundService(snap)
                }

                for ((idx, file) in info.files.withIndex()) {
                    coroutineContext.ensureActive()
                    if (file.fileId in completedDownloadFileIds) continue
                    if (onlyRetryFileIds != null && file.fileId !in onlyRetryFileIds) continue

                    while (_isPaused.value) {
                        coroutineContext.ensureActive()
                        fileStates[idx] = fileStates[idx].copy(status = TransferItemStatus.PAUSED)
                        emitDownloadProgress(file.name, idx + 1, "Paused", paused = true)
                        delay(120L)
                    }

                    val partFile = RemoteShareStorage.getPartFile(receivedDir, info.sessionId, file.fileId)
                    fileStates[idx] = fileStates[idx].copy(status = TransferItemStatus.TRANSFERRING)
                    var verifiedPart: File? = null
                    var attempt = 0
                    var lastErr: Throwable? = null

                    while (attempt < MAX_RETRIES && verifiedPart == null) {
                        coroutineContext.ensureActive()
                        val dl = httpClient.downloadFileWithResume(
                            baseUrl = info.baseUrl,
                            shareToken = info.shareToken,
                            file = file,
                            partFile = partFile,
                            onBytes = { fileBytes ->
                                fileStates[idx] = fileStates[idx].copy(
                                    transferredBytes = fileBytes.coerceAtMost(file.sizeBytes),
                                    status = if (_isPaused.value) TransferItemStatus.PAUSED else TransferItemStatus.TRANSFERRING
                                )
                                emitDownloadProgress(
                                    file.name,
                                    idx + 1,
                                    if (_isPaused.value) "Paused" else "Downloading…",
                                    paused = _isPaused.value
                                )
                            }
                        )
                        if (dl.isSuccess) {
                            verifiedPart = dl.getOrThrow()
                        } else {
                            lastErr = dl.exceptionOrNull()
                            val reason = (lastErr as? RemoteShareException)?.reason
                            if (reason == RemoteErrorReason.LINK_EXPIRED ||
                                reason == RemoteErrorReason.LINK_DELETED ||
                                reason == RemoteErrorReason.INVALID_LINK ||
                                reason == RemoteErrorReason.INTEGRITY_FAILED
                            ) {
                                break
                            }
                            attempt++
                            if (attempt < MAX_RETRIES) {
                                emitDownloadProgress(file.name, idx + 1, "Reconnecting…")
                                delay(500L * attempt)
                            }
                        }
                    }

                    if (verifiedPart == null) {
                        val errMsg = lastErr?.message ?: "Failed to download ${file.name}."
                        fileStates[idx] = fileStates[idx].copy(status = TransferItemStatus.FAILED, errorMessage = errMsg)
                        failedIds.add(file.fileId)
                        emitDownloadProgress(file.name, idx + 1, errMsg)
                        continue
                    }

                    fileStates[idx] = fileStates[idx].copy(status = TransferItemStatus.VERIFYING)
                    val dest = withContext(Dispatchers.IO) {
                        val target = RemoteShareStorage.resolveDestinationForRelativePath(
                            receivedDir = receivedDir,
                            relativePath = file.effectiveRelativePath,
                            resolution = resolution,
                            topLevelFolderRemap = topLevelFolderRemap
                        )
                        if (resolution == ConflictResolution.OVERWRITE && target.exists()) target.delete()
                        if (!verifiedPart.renameTo(target)) {
                            verifiedPart.copyTo(target, overwrite = resolution == ConflictResolution.OVERWRITE)
                            verifiedPart.delete()
                        }
                        RemoteShareStorage.notifyMediaScanner(context, target)
                        target
                    }
                    completedDownloadFileIds.add(file.fileId)
                    completedDownloadRecords.add(
                        RemoteCompletedFile(
                            name = dest.name,
                            sizeBytes = dest.length(),
                            savedPath = dest.absolutePath,
                            relativePath = file.effectiveRelativePath
                        )
                    )
                    fileStates[idx] = fileStates[idx].copy(
                        transferredBytes = dest.length(),
                        status = TransferItemStatus.COMPLETED,
                        errorMessage = ""
                    )
                    checkpointStore.save(
                        TransferCheckpoint(
                            channel = "remote_share",
                            transferId = info.sessionId,
                            role = "receive",
                            completedFileIds = completedDownloadFileIds.toSet(),
                            totalBytes = info.totalBytes,
                            transferredBytes = completedDownloadRecords.sumOf { it.sizeBytes }
                        )
                    )
                    emitDownloadProgress(file.name, idx + 1, "Downloading…")
                }

                if (failedIds.isNotEmpty()) {
                    clearServiceBridge()
                    val firstErr = fileStates.firstOrNull { it.status == TransferItemStatus.FAILED }?.errorMessage
                        ?: "${failedIds.size} file(s) failed."
                    _errorMessage.value = firstErr
                    _retryKind.value = RemoteTransferKind.DOWNLOAD
                    _stage.value = RemoteShareStage.ERROR
                    return@launch
                }

                withContext(Dispatchers.IO) {
                    RemoteShareStorage.cleanupPartDirIfEmpty(receivedDir)
                }
                clearServiceBridge()
                checkpointStore.clear("remote_share", info.sessionId)
                _completedFiles.value = completedDownloadRecords.toList()
                _stage.value = RemoteShareStage.COMPLETED
                RemoteShareTransferService.postCompletionNotification(
                    context,
                    "Remote Share received",
                    "${completedDownloadRecords.size} file(s) saved to Linkup/received"
                )
                onSaved()
            } catch (_: CancellationException) {
                clearServiceBridge()
                _stage.value = RemoteShareStage.RECEIVER_INPUT
            } catch (e: Exception) {
                clearServiceBridge()
                val reason = (e as? RemoteShareException)?.reason
                _errorMessage.value = e.message ?: "Download failed."
                _retryKind.value = if (reason == RemoteErrorReason.NETWORK_INTERRUPTED || reason == RemoteErrorReason.SERVER_ERROR) {
                    RemoteTransferKind.DOWNLOAD
                } else {
                    null
                }
                _stage.value = RemoteShareStage.ERROR
            }
        }
    }

    fun retryFailedFile(fileId: String) {
        if (_incomingInfo.value == null) return
        startReceiverDownload(
            resolution = chosenConflictResolution,
            onlyRetryFileIds = setOf(fileId),
            targetDir = activeDownloadTargetDir
        )
    }

    fun cancelActiveTransfer(cleanPartialFiles: Boolean = true) {
        val prevStage = _stage.value
        val info = _incomingInfo.value
        activeJob?.cancel()
        activeJob = null
        httpClient.cancelActiveCall()
        clearServiceBridge()
        _isPaused.value = false
        if (prevStage == RemoteShareStage.SENDER_UPLOADING) {
            scope.launch { cleanupPendingUpload() }
            pendingPreparedUpload = null
            _stage.value = RemoteShareStage.SENDER_SELECT
        } else {
            if (cleanPartialFiles && info != null) {
                checkpointStore.clear("remote_share", info.sessionId)
                scope.launch(Dispatchers.IO) {
                    val dir = activeDownloadTargetDir ?: RemoteShareStorage.resolveReceivedDir(context)
                    RemoteShareStorage.deletePartialFilesForSession(dir, info.sessionId)
                }
            }
            _stage.value = RemoteShareStage.HOME
        }
    }

    fun retry() {
        when (_retryKind.value) {
            RemoteTransferKind.UPLOAD -> startUpload(resumeExisting = true)
            RemoteTransferKind.DOWNLOAD -> startReceiverDownload(
                resolution = chosenConflictResolution,
                targetDir = activeDownloadTargetDir
            )
            null -> resetToHome()
        }
    }

    fun navigateBack(): Boolean {
        return when (_stage.value) {
            RemoteShareStage.HOME -> false
            RemoteShareStage.SENDER_SELECT -> {
                if (_browserCategory.value == LocalBrowserCategory.FOLDERS && _currentFolderPath.value != null) {
                    navigateBrowserFolderUp()
                    true
                } else if (openedFromHome) {
                    _stage.value = RemoteShareStage.HOME
                    true
                } else {
                    false
                }
            }
            RemoteShareStage.SENDER_PREPARE -> {
                activeJob?.cancel()
                _preparationState.value = null
                _stage.value = RemoteShareStage.SENDER_SELECT
                true
            }
            RemoteShareStage.SENDER_UPLOADING -> {
                cancelActiveTransfer()
                true
            }
            RemoteShareStage.SENDER_LINK_READY -> {
                resetToHome()
                true
            }
            RemoteShareStage.RECEIVER_INPUT -> {
                _stage.value = receiverReturnStage
                true
            }
            RemoteShareStage.RECEIVER_CONFIRM -> {
                declineIncoming()
                true
            }
            RemoteShareStage.RECEIVER_DOWNLOADING -> {
                cancelActiveTransfer()
                true
            }
            RemoteShareStage.COMPLETED, RemoteShareStage.ERROR -> {
                resetToHome()
                true
            }
        }
    }

    fun resetToHome() {
        activeJob?.cancel()
        activeJob = null
        httpClient.cancelActiveCall()
        clearServiceBridge()
        _incomingInfo.value = null
        _pendingConflicts.value = emptyList()
        _completedFiles.value = emptyList()
        _errorMessage.value = ""
        _retryKind.value = null
        _isBusy.value = false
        _isPaused.value = false
        _preparationState.value = null
        _stage.value = if (openedFromHome) RemoteShareStage.HOME else RemoteShareStage.SENDER_SELECT
    }

    private suspend fun cleanupPendingUpload() {
        val ref = activeUploadRef ?: return
        activeUploadRef = null
        runCatching { httpClient.deleteSession(ref.first, ref.second, ref.third) }
    }

    private fun buildFolderProgress(items: List<RemoteFileProgress>): List<FolderTransferProgress> {
        val grouped = LinkedHashMap<String, MutableList<RemoteFileProgress>>()
        items.forEach { fp ->
            val top = TransferPathUtils.topLevelFolderName(fp.relativePath) ?: return@forEach
            grouped.getOrPut(top) { mutableListOf() }.add(fp)
        }
        return grouped.map { (name, list) ->
            FolderTransferProgress(
                folderName = name,
                completedFiles = list.count { it.status == TransferItemStatus.COMPLETED },
                totalFiles = list.size,
                transferredBytes = list.sumOf { it.transferredBytes },
                totalBytes = list.sumOf { it.sizeBytes }
            )
        }
    }

    fun dispose() {
        browserJob?.cancel()
        activeJob?.cancel()
        httpClient.cancelActiveCall()
        clearServiceBridge()
        scope.cancel()
    }

    private fun readFully(input: java.io.InputStream, buffer: ByteArray, targetLen: Int): Int {
        var total = 0
        while (total < targetLen) {
            val read = input.read(buffer, total, targetLen - total)
            if (read <= 0) break
            total += read
        }
        return total
    }

    private fun skipFully(input: java.io.InputStream, count: Long) {
        var left = count
        val sink = ByteArray(16 * 1024)
        while (left > 0L) {
            val s = input.skip(left)
            if (s > 0L) left -= s
            else {
                val r = input.read(sink, 0, minOf(left, sink.size.toLong()).toInt())
                if (r <= 0) break
                left -= r
            }
        }
    }

    companion object {
        private const val MAX_RETRIES = 5
    }
}
