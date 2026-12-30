package com.example.localshare.engine

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.localshare.model.LocalBrowserCategory
import com.example.localshare.model.LocalBrowserItem
import com.example.localshare.model.LocalBrowserSort
import com.example.localshare.model.LocalCompletedFile
import com.example.localshare.model.LocalManifestFile
import com.example.localshare.model.LocalNearbyDevice
import com.example.localshare.model.LocalQrPayload
import com.example.localshare.model.LocalSelectedFile
import com.example.localshare.model.LocalShareFormatters
import com.example.localshare.model.LocalShareManifest
import com.example.localshare.model.LocalShareStage
import com.example.localshare.model.LocalStorageVolume
import com.example.localshare.model.LocalTransferProgress
import com.example.localshare.model.LocalTransferRole
import com.example.localshare.model.LocalTransferStatus
import com.example.share.model.TransferDirection
import com.example.share.model.TransferProgressSnapshot
import com.example.share.model.TransferState
import com.example.share.service.LinkUpShareTransferService
import com.example.share.service.TransferServiceBridge
import com.example.sharecore.ConflictResolution
import com.example.sharecore.FolderScanner
import com.example.sharecore.TransferCheckpoint
import com.example.sharecore.TransferCheckpointStore
import com.example.sharecore.TransferConflict
import com.example.sharecore.TransferItemStatus
import com.example.sharecore.TransferSpeedMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
 * Self-contained controller for the rebuilt local-only LinkUp Share system.
 * - Uses ephemeral TLS 1.2/1.3 with SHA-256 certificate pinning.
 * - Full universal multi-category file & folder browser (incl. nested & empty folders).
 * - Live VIP membership speed control (3 Mbps Normal / Unlimited VIP) on outgoing transfers.
 * - Foreground service integration (LinkUpShareTransferService) with Pause / Resume / Cancel.
 * - Safe overwrite conflict confirmation (Keep Both / Overwrite / Cancel).
 * - Resumable Range downloads, checkpoint persistence, and per-file failed retries.
 */
class LocalShareController(
    private val context: Context,
    private val allowLoopback: Boolean = false,
    private val isVipProvider: () -> Boolean = { false }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val client = LocalShareClient(context, allowLoopback = allowLoopback)
    private val checkpointStore = TransferCheckpointStore(context)

    private var activeServer: LocalShareServer? = null
    private var senderNsdHandle: LocalShareNetwork.NsdRegistrationHandle? = null
    private var nearbyDiscoveryHandle: LocalShareNetwork.NsdDiscoveryHandle? = null
    private var receiveBeacon: LocalShareReceiveBeacon? = null
    private var receiverNsdHandle: LocalShareNetwork.NsdRegistrationHandle? = null
    private var activeJob: Job? = null
    private var browserJob: Job? = null

    private var completedReceiverFileIds: MutableSet<String> = mutableSetOf()
    private var topLevelFolderRemap: MutableMap<String, String> = mutableMapOf()
    private var receiverCompletedRecords: MutableList<LocalCompletedFile> = mutableListOf()
    private var chosenConflictResolution: ConflictResolution = ConflictResolution.KEEP_BOTH
    private var lastTransferId: String = ""

    private val _stage = MutableStateFlow(LocalShareStage.HOME)
    val stage: StateFlow<LocalShareStage> = _stage.asStateFlow()

    // --- File browser state ---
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

    // --- Transfer & pairing state ---
    private val _selectedFiles = MutableStateFlow<List<LocalSelectedFile>>(emptyList())
    val selectedFiles: StateFlow<List<LocalSelectedFile>> = _selectedFiles.asStateFlow()

    private val _nearbyDevices = MutableStateFlow<List<LocalNearbyDevice>>(emptyList())
    val nearbyDevices: StateFlow<List<LocalNearbyDevice>> = _nearbyDevices.asStateFlow()

    private val _connectingDeviceName = MutableStateFlow<String?>(null)
    val connectingDeviceName: StateFlow<String?> = _connectingDeviceName.asStateFlow()

    private val _qrBitmap = MutableStateFlow<Bitmap?>(null)
    val qrBitmap: StateFlow<Bitmap?> = _qrBitmap.asStateFlow()

    private val _activePayload = MutableStateFlow<LocalQrPayload?>(null)
    val activePayload: StateFlow<LocalQrPayload?> = _activePayload.asStateFlow()

    private val _incomingManifest = MutableStateFlow<LocalShareManifest?>(null)
    val incomingManifest: StateFlow<LocalShareManifest?> = _incomingManifest.asStateFlow()

    private val _pendingConflicts = MutableStateFlow<List<TransferConflict>>(emptyList())
    val pendingConflicts: StateFlow<List<TransferConflict>> = _pendingConflicts.asStateFlow()

    private val _availableStorageBytes = MutableStateFlow<Long>(-1L)
    val availableStorageBytes: StateFlow<Long> = _availableStorageBytes.asStateFlow()

    private val _preparationState = MutableStateFlow<com.example.localshare.model.LocalTransferPreparation?>(null)
    val preparationState: StateFlow<com.example.localshare.model.LocalTransferPreparation?> = _preparationState.asStateFlow()

    private val _progress = MutableStateFlow(
        LocalTransferProgress(
            role = LocalTransferRole.SENDER,
            speedMode = currentSpeedMode(),
            isVipUnlimited = isVipProvider()
        )
    )
    val progress: StateFlow<LocalTransferProgress> = _progress.asStateFlow()

    private val _completedFiles = MutableStateFlow<List<LocalCompletedFile>>(emptyList())
    val completedFiles: StateFlow<List<LocalCompletedFile>> = _completedFiles.asStateFlow()

    private val _errorMessage = MutableStateFlow("")
    val errorMessage: StateFlow<String> = _errorMessage.asStateFlow()

    private val _retryAction = MutableStateFlow<LocalTransferRole?>(null)
    val retryAction: StateFlow<LocalTransferRole?> = _retryAction.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    val isVipUnlimitedNow: Boolean
        get() = isVipProvider()

    fun currentSpeedMode(): TransferSpeedMode =
        if (isVipProvider()) TransferSpeedMode.UNLIMITED_VIP else TransferSpeedMode.LIMITED_3_MBPS

    private fun registerServiceBridge() {
        TransferServiceBridge.onPauseRequested = { pauseTransfer() }
        TransferServiceBridge.onResumeRequested = { resumeTransfer() }
        TransferServiceBridge.onCancelRequested = { cancelActiveTransfer() }
    }

    private fun clearServiceBridge() {
        TransferServiceBridge.onPauseRequested = null
        TransferServiceBridge.onResumeRequested = null
        TransferServiceBridge.onCancelRequested = null
        LinkUpShareTransferService.stop(context)
    }

    private fun syncForegroundNotification(snap: LocalTransferProgress) {
        val state = when (snap.status) {
            LocalTransferStatus.PAUSED -> TransferState.PAUSED
            LocalTransferStatus.CONNECTING -> TransferState.RECONNECTING
            LocalTransferStatus.COMPLETED -> TransferState.COMPLETED
            LocalTransferStatus.FAILED -> TransferState.FAILED
            LocalTransferStatus.CANCELLED -> TransferState.CANCELLED
            else -> TransferState.TRANSFERRING
        }
        val bridgeSnap = TransferProgressSnapshot(
            transferId = lastTransferId.ifBlank { "local" },
            direction = if (snap.role == LocalTransferRole.SENDER) TransferDirection.SEND else TransferDirection.RECEIVE,
            state = state,
            currentFileName = snap.currentFileName,
            currentFileIndex = snap.currentFileIndex,
            totalFiles = snap.totalFiles,
            bytesTransferred = snap.transferredBytes,
            totalBytes = snap.totalBytes,
            progressPercentage = snap.fraction,
            transferSpeedBytesPerSec = snap.bytesPerSecond,
            estimatedRemainingTimeSeconds = snap.etaSeconds,
            statusMessage = snap.message,
            verifiedFilesCount = snap.completedCount,
            isPaused = snap.status == LocalTransferStatus.PAUSED
        )
        LinkUpShareTransferService.startOrUpdate(context, bridgeSnap)
    }

    fun openSendPicker() {
        _errorMessage.value = ""
        stopReceiveBeacon()
        _stage.value = LocalShareStage.SENDER_SELECT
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

    fun updateBrowserQuery(query: String) {
        _browserQuery.value = query
    }

    fun updateBrowserSort(sort: LocalBrowserSort) {
        _browserSort.value = sort
    }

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
                        current.add(LocalShareFileBrowser.toSelectedFile(item))
                    }
                }
                _selectedFiles.value = current
                // Also prepend into Documents cache so user immediately sees picked files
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
                    // Timed out safely — keep any progressive results instead of spinning forever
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
            // Compute recursive folder size & counts off the main thread without blocking UI
            scope.launch {
                val selectedFolder = withContext(Dispatchers.IO) {
                    LocalShareFileBrowser.toSelectedFile(item)
                }
                val current = _selectedFiles.value
                if (current.any { it.dedupKey == selectedFolder.dedupKey }) return@launch
                // Remove any individual files that are already inside this newly selected folder
                val deduped = current.filterNot { child ->
                    !child.isFolder && FolderScanner.isPathInsideFolder(child.filePath, selectedFolder.filePath)
                }
                _selectedFiles.value = deduped + selectedFolder
            }
        } else {
            val candidate = LocalShareFileBrowser.toSelectedFile(item)
            // Skip duplicate if file already sits inside an already-selected folder
            if (existing.any { it.isFolder && FolderScanner.isPathInsideFolder(candidate.filePath, it.filePath) }) {
                return
            }
            _selectedFiles.value = existing + candidate
        }
    }

    fun openReceiveScanner() {
        _errorMessage.value = ""
        _incomingManifest.value = null
        _pendingConflicts.value = emptyList()
        _activePayload.value = null
        stopSenderServerAndDiscovery()
        _stage.value = LocalShareStage.RECEIVER_SCAN
        startReceiveBeacon()
    }

    private fun startReceiveBeacon() {
        stopReceiveBeacon()
        scope.launch {
            val localIp = withContext(Dispatchers.IO) { LocalShareNetwork.findBestLocalIpv4() }
            val deviceName = LocalShareNetwork.getLocalDeviceName()
            val beacon = LocalShareReceiveBeacon(
                deviceName = deviceName,
                allowLoopback = allowLoopback,
                onOfferReceived = { offer ->
                    scope.launch {
                        if (_stage.value == LocalShareStage.RECEIVER_SCAN) {
                            handleIncomingPayload(offer)
                        }
                    }
                }
            )
            val port = withContext(Dispatchers.IO) {
                runCatching { beacon.start(localIp) }.getOrNull()
                    ?: runCatching { beacon.start() }.getOrNull()
            } ?: return@launch
            receiveBeacon = beacon
            receiverNsdHandle = withContext(Dispatchers.IO) {
                LocalShareNetwork.registerNsdService(
                    context = context,
                    port = port,
                    deviceName = deviceName,
                    role = LocalShareNetwork.ROLE_RECEIVER,
                    certFingerprint = beacon.certFingerprint
                )
            }
        }
    }

    fun stageFilesFromPaths(paths: List<Pair<String, String>>) {
        scope.launch {
            val resolved = withContext(Dispatchers.IO) {
                paths.mapNotNull { (path, mime) ->
                    LocalShareStorage.resolveSelectedFileFromPath(path, mime)
                }
            }
            if (resolved.isNotEmpty()) {
                _selectedFiles.value = resolved.distinctBy { it.dedupKey }
                prepareTransfer()
            } else {
                _errorMessage.value = "Selected files could not be opened. Check permissions and try again."
                _stage.value = LocalShareStage.SENDER_SELECT
            }
        }
    }

    /**
     * Accepts shared items from the Android Share Menu (preserving both content:// URIs and file paths)
     * and transitions directly to Transfer Preparation instead of an empty file-selection screen.
     */
    fun stageSharedFiles(items: List<com.example.data.model.FileItem>) {
        scope.launch {
            val resolved = withContext(Dispatchers.IO) {
                items.mapNotNull { item ->
                    val contentUri = item.contentUriString?.takeIf { it.isNotBlank() }?.let { android.net.Uri.parse(it) }
                    val resolvedItem = when {
                        item.path.isNotBlank() && java.io.File(item.path).let { it.exists() && it.canRead() } ->
                            LocalShareStorage.resolveSelectedFileFromPath(item.path, item.mimeType)
                        contentUri != null ->
                            LocalShareStorage.resolveSelectedFileFromUri(context, contentUri)
                        item.path.startsWith("content://") ->
                            LocalShareStorage.resolveSelectedFileFromUri(context, android.net.Uri.parse(item.path))
                        else -> null
                    }
                    if (resolvedItem != null && !resolvedItem.isFolder && item.name.isNotBlank()) {
                        val preferred = LocalShareStorage.sanitizeFileName(item.name)
                        resolvedItem.copy(name = preferred, relativePath = preferred)
                    } else {
                        resolvedItem
                    }
                }
            }
            if (resolved.isNotEmpty()) {
                _selectedFiles.value = resolved.distinctBy { it.dedupKey }
                prepareTransfer()
            } else {
                _errorMessage.value = "Shared files could not be accessed. Please re-share them or grant storage access."
                _stage.value = LocalShareStage.ERROR
            }
        }
    }

    fun removeSelectedFile(id: String) {
        _selectedFiles.value = _selectedFiles.value.filterNot { it.id == id }
    }

    fun clearSelectedFiles() {
        _selectedFiles.value = emptyList()
        _preparationState.value = null
    }

    /**
     * Triggered immediately when the user taps Send.
     * Switches to SENDER_PREPARE right away, validates file permissions and network state,
     * expands folders using fast metadata (no full-file read), and computes 64-bit totals + ETA.
     */
    fun prepareTransfer() {
        val chosen = _selectedFiles.value
        if (chosen.isEmpty()) {
            _errorMessage.value = "Select at least one file or folder."
            return
        }
        activeJob?.cancel()
        _errorMessage.value = ""
        _retryAction.value = null
        val isVip = isVipProvider()
        val initialFolderCount = chosen.count { it.isFolder }
        val initialBytes = chosen.fold(0L) { acc, f -> acc + f.sizeBytes }
        _preparationState.value = com.example.localshare.model.LocalTransferPreparation(
            isChecking = true,
            selectedItemCount = chosen.size,
            fileCount = chosen.count { !it.isFolder },
            folderCount = initialFolderCount,
            totalBytes = initialBytes,
            isVipUnlimited = isVip,
            networkLabel = "Checking Wi-Fi / Hotspot…"
        )
        _stage.value = LocalShareStage.SENDER_PREPARE

        activeJob = scope.launch {
            val prep = withContext(Dispatchers.IO) {
                val localIp = LocalShareNetwork.findBestLocalIpv4()
                val dir = LocalShareStorage.resolveReceivedDir(context)
                val availBytes = LocalShareStorage.getAvailableBytes(dir)
                val (expanded, empties) = LocalShareStorage.expandSelectionToFilesAndEmptyFolders(context, chosen)

                var validationError = ""
                val validatedFiles = ArrayList<LocalSelectedFile>(expanded.size)
                for (file in expanded) {
                    val err = LocalShareStorage.validateReadable(context, file)
                    if (err != null) {
                        validationError = err
                        break
                    }
                    val size = LocalShareStorage.fastFileSizeBytes(context, file)
                    val relPath = LocalShareStorage.sanitizeRelativePath(file.effectiveRelativePath, file.name)
                    validatedFiles.add(file.copy(sizeBytes = size, relativePath = relPath))
                }

                if (validationError.isBlank() && validatedFiles.isEmpty() && empties.isEmpty()) {
                    validationError = "No readable files found in your selection."
                }

                val totalBytes = validatedFiles.fold(0L) { acc, f -> acc + f.sizeBytes }
                val estimatedSpeed = if (isVip) {
                    // Conservative local Wi-Fi estimate (~20 MB/s) for display only
                    20L * 1024L * 1024L
                } else {
                    com.example.sharecore.BandwidthThrottle.NORMAL_MAX_BYTES_PER_SEC
                }
                val etaSec = com.example.sharecore.ShareFormatters.formatEtaSeconds(totalBytes, estimatedSpeed)

                val networkReady = !localIp.isNullOrBlank()
                val networkLabel = if (networkReady) "Ready on $localIp" else "Connect to Wi-Fi or turn on a hotspot"
                val folderCount = chosen.count { it.isFolder }
                    .coerceAtLeast(
                        validatedFiles.mapNotNull { com.example.sharecore.TransferPathUtils.topLevelFolderName(it.effectiveRelativePath) }
                            .distinct().size
                    )

                com.example.localshare.model.LocalTransferPreparation(
                    isChecking = false,
                    selectedItemCount = chosen.size,
                    fileCount = validatedFiles.size,
                    folderCount = folderCount,
                    totalBytes = totalBytes,
                    availableLocalBytes = availBytes,
                    isNetworkReady = networkReady,
                    networkLabel = networkLabel,
                    estimatedDurationSec = etaSec,
                    isVipUnlimited = isVip,
                    validationError = validationError,
                    readableFiles = validatedFiles,
                    emptyFolders = empties
                )
            }
            _preparationState.value = prep
            _availableStorageBytes.value = prep.availableLocalBytes
        }
    }

    fun startSendingWithQr() {
        val chosen = _selectedFiles.value
        val existingPrep = _preparationState.value
        if (chosen.isEmpty() && existingPrep?.readableFiles.isNullOrEmpty()) {
            _errorMessage.value = "Select at least one file or folder."
            return
        }
        if (existingPrep != null && existingPrep.validationError.isNotBlank()) {
            _errorMessage.value = existingPrep.validationError
            _retryAction.value = LocalTransferRole.SENDER
            _stage.value = LocalShareStage.ERROR
            return
        }
        stopSenderServerAndDiscovery()
        activeJob?.cancel()
        _isBusy.value = true
        _isPaused.value = false
        _errorMessage.value = ""
        _retryAction.value = null
        _connectingDeviceName.value = null

        activeJob = scope.launch {
            try {
                val localIp = withContext(Dispatchers.IO) {
                    LocalShareNetwork.findBestLocalIpv4()
                }
                if (localIp.isNullOrBlank()) {
                    _isBusy.value = false
                    _errorMessage.value = "Connect to Wi-Fi or turn on a hotspot first."
                    _retryAction.value = LocalTransferRole.SENDER
                    _stage.value = LocalShareStage.ERROR
                    return@launch
                }

                // Use metadata-only preparation so even 10 GB+ files start immediately with zero pre-read stall.
                // SHA-256 is computed on-the-fly during streaming and verified via /v1/checksum/{fileId}.
                val (finalSources, manifestFiles, emptyFolders) = withContext(Dispatchers.IO) {
                    val (expanded, empties) = if (existingPrep != null && !existingPrep.isChecking && existingPrep.readableFiles.isNotEmpty()) {
                        existingPrep.readableFiles to existingPrep.emptyFolders
                    } else {
                        LocalShareStorage.expandSelectionToFilesAndEmptyFolders(context, chosen)
                    }
                    val preparedPairs = expanded.mapNotNull { file ->
                        val err = LocalShareStorage.validateReadable(context, file)
                        if (err != null) {
                            throw java.io.IOException(err)
                        }
                        val size = LocalShareStorage.fastFileSizeBytes(context, file)
                        val relPath = LocalShareStorage.sanitizeRelativePath(file.effectiveRelativePath, file.name)
                        val safeLeaf = LocalShareStorage.sanitizeFileName(relPath.substringAfterLast('/'))
                        file.copy(sizeBytes = size, relativePath = relPath) to LocalManifestFile(
                            id = file.id,
                            name = safeLeaf,
                            sizeBytes = size,
                            mimeType = file.mimeType,
                            sha256 = "", // Computed in single streaming pass by LocalShareServer
                            relativePath = relPath
                        )
                    }
                    Triple(
                        preparedPairs.map { it.first },
                        preparedPairs.map { it.second },
                        empties
                    )
                }

                val totalBytes = manifestFiles.fold(0L) { acc, f -> acc + f.sizeBytes }
                val senderName = LocalShareNetwork.getLocalDeviceName()
                val transferId = UUID.randomUUID().toString()
                lastTransferId = transferId
                val manifest = LocalShareManifest(
                    transferId = transferId,
                    senderName = senderName,
                    files = manifestFiles,
                    totalBytes = totalBytes,
                    emptyFolders = emptyFolders
                )

                val server = LocalShareServer(
                    context = context,
                    manifest = manifest,
                    sourceFiles = finalSources,
                    isVipProvider = isVipProvider,
                    onProgressUpdate = { snap ->
                        _progress.value = snap
                        _isPaused.value = snap.status == LocalTransferStatus.PAUSED
                        if (snap.status == LocalTransferStatus.TRANSFERRING || snap.status == LocalTransferStatus.PAUSED) {
                            syncForegroundNotification(snap)
                        }
                    },
                    onReceiverConnected = {
                        scope.launch { _connectingDeviceName.value = "Receiver connected — waiting for acceptance" }
                    },
                    onReceiverAccepted = {
                        scope.launch {
                            stopNearbyDiscovery()
                            _connectingDeviceName.value = null
                            registerServiceBridge()
                            _stage.value = LocalShareStage.SENDER_PROGRESS
                        }
                    },
                    onReceiverDeclined = {
                        scope.launch {
                            clearServiceBridge()
                            stopSenderServerAndDiscovery()
                            _errorMessage.value = "The receiving device declined the transfer."
                            _retryAction.value = LocalTransferRole.SENDER
                            _stage.value = LocalShareStage.ERROR
                        }
                    },
                    onTransferCompleted = {
                        scope.launch {
                            clearServiceBridge()
                            _completedFiles.value = manifestFiles.map {
                                LocalCompletedFile(
                                    name = it.name,
                                    sizeBytes = it.sizeBytes,
                                    savedPath = "",
                                    sha256Verified = true,
                                    relativePath = it.effectiveRelativePath
                                )
                            }
                            stopSenderServerAndDiscovery()
                            _stage.value = LocalShareStage.COMPLETED
                        }
                    }
                )
                val boundPort = withContext(Dispatchers.IO) { server.start() }
                activeServer = server

                val payload = LocalQrPayload(
                    ipAddress = localIp,
                    port = boundPort,
                    sessionToken = server.sessionToken,
                    senderName = senderName,
                    fileCount = manifestFiles.size,
                    totalBytes = totalBytes,
                    protocol = "https",
                    certFingerprint = server.certFingerprint
                )
                val qrUri = LocalShareQr.buildUri(payload)
                val bitmap = withContext(Dispatchers.Default) {
                    LocalShareQr.generateQrBitmap(qrUri, 640)
                }

                senderNsdHandle = withContext(Dispatchers.IO) {
                    LocalShareNetwork.registerNsdService(
                        context = context,
                        port = boundPort,
                        deviceName = senderName,
                        role = LocalShareNetwork.ROLE_SENDER,
                        certFingerprint = server.certFingerprint
                    )
                }
                startNearbyReceiverDiscovery(localIp)

                _activePayload.value = payload
                _qrBitmap.value = bitmap
                _progress.value = LocalTransferProgress(
                    role = LocalTransferRole.SENDER,
                    status = LocalTransferStatus.WAITING,
                    totalFiles = manifestFiles.size,
                    totalBytes = totalBytes,
                    pendingCount = manifestFiles.size,
                    speedMode = currentSpeedMode(),
                    isVipUnlimited = isVipProvider()
                )
                _isBusy.value = false
                _stage.value = LocalShareStage.SENDER_QR
            } catch (e: kotlinx.coroutines.CancellationException) {
                _isBusy.value = false
                throw e
            } catch (e: Exception) {
                clearServiceBridge()
                stopSenderServerAndDiscovery()
                _isBusy.value = false
                _errorMessage.value = e.message ?: "Unable to start local transfer."
                _retryAction.value = LocalTransferRole.SENDER
                _stage.value = LocalShareStage.ERROR
            }
        }
    }

    private fun startNearbyReceiverDiscovery(localIp: String) {
        stopNearbyDiscovery()
        _nearbyDevices.value = emptyList()
        nearbyDiscoveryHandle = LocalShareNetwork.discoverNearbyReceivers(
            context = context,
            localIp = localIp,
            onDeviceFound = { device ->
                scope.launch {
                    val current = _nearbyDevices.value
                    if (current.none { it.id == device.id }) {
                        _nearbyDevices.value = current + device
                    }
                }
            },
            onDeviceLost = { serviceName ->
                scope.launch {
                    _nearbyDevices.value = _nearbyDevices.value.filterNot { it.serviceName == serviceName }
                }
            }
        )
    }

    fun sendOfferToNearbyDevice(device: LocalNearbyDevice) {
        val offer = _activePayload.value ?: return
        _connectingDeviceName.value = "Connecting to ${device.deviceName}…"
        _errorMessage.value = ""
        scope.launch {
            val res = client.sendOfferToNearbyReceiver(device, offer)
            if (res.isSuccess) {
                _connectingDeviceName.value = "Waiting for ${device.deviceName} to accept…"
            } else {
                _connectingDeviceName.value = null
                _errorMessage.value = res.exceptionOrNull()?.message ?: "Could not connect to ${device.deviceName}."
            }
        }
    }

    fun onQrScanned(rawQr: String) {
        val payload = LocalShareQr.parseUri(rawQr, allowLoopback = allowLoopback)
        if (payload == null) {
            stopReceiveBeacon()
            _errorMessage.value = "Invalid LinkUp Share QR code. Make sure both devices use the latest LinkUp version."
            _retryAction.value = null
            _stage.value = LocalShareStage.ERROR
            return
        }
        handleIncomingPayload(payload)
    }

    private fun handleIncomingPayload(payload: LocalQrPayload) {
        stopReceiveBeacon()
        _activePayload.value = payload
        _errorMessage.value = ""
        _isBusy.value = true
        activeJob?.cancel()
        activeJob = scope.launch {
            val res = client.fetchManifest(payload)
            _isBusy.value = false
            if (res.isSuccess) {
                val manifest = res.getOrThrow()
                _incomingManifest.value = manifest
                lastTransferId = manifest.transferId
                // Restore any prior checkpoint for resuming an interrupted transfer
                val savedCp = checkpointStore.load("local_share", manifest.transferId)
                completedReceiverFileIds = savedCp?.completedFileIds?.toMutableSet() ?: mutableSetOf()
                topLevelFolderRemap = mutableMapOf()
                receiverCompletedRecords = mutableListOf()
                val avail = withContext(Dispatchers.IO) {
                    val dir = LocalShareStorage.resolveReceivedDir(context)
                    LocalShareStorage.getAvailableBytes(dir)
                }
                _availableStorageBytes.value = avail
                _stage.value = LocalShareStage.RECEIVER_CONFIRM
            } else {
                _errorMessage.value = res.exceptionOrNull()?.message ?: "Could not connect to sender."
                _retryAction.value = null
                _stage.value = LocalShareStage.ERROR
            }
        }
    }

    fun acceptIncoming(targetDir: File? = null) {
        val manifest = _incomingManifest.value ?: return
        scope.launch {
            val receivedDir = withContext(Dispatchers.IO) {
                (targetDir ?: LocalShareStorage.resolveReceivedDir(context)).apply { mkdirs() }
            }
            val conflicts = withContext(Dispatchers.IO) {
                LocalShareStorage.detectConflicts(receivedDir, manifest)
            }
            if (conflicts.isNotEmpty()) {
                _pendingConflicts.value = conflicts
                return@launch
            }
            startReceiverDownload(ConflictResolution.KEEP_BOTH, targetDir = receivedDir)
        }
    }

    fun resolveConflictsAndAccept(resolution: ConflictResolution, targetDir: File? = null) {
        _pendingConflicts.value = emptyList()
        if (resolution == ConflictResolution.CANCEL) {
            return
        }
        chosenConflictResolution = resolution
        startReceiverDownload(resolution, targetDir = targetDir)
    }

    private fun startReceiverDownload(
        resolution: ConflictResolution,
        onlyRetryFileIds: Set<String>? = null,
        targetDir: File? = null
    ) {
        val payload = _activePayload.value ?: return
        val manifest = _incomingManifest.value ?: return
        chosenConflictResolution = resolution
        _errorMessage.value = ""
        _retryAction.value = null
        _isPaused.value = false
        client.setPaused(false)
        registerServiceBridge()
        _progress.value = LocalTransferProgress(
            role = LocalTransferRole.RECEIVER,
            status = LocalTransferStatus.CONNECTING,
            totalFiles = manifest.files.size,
            totalBytes = manifest.totalBytes,
            pendingCount = manifest.files.size - completedReceiverFileIds.size,
            completedCount = completedReceiverFileIds.size
        )
        _stage.value = LocalShareStage.RECEIVER_PROGRESS

        activeJob?.cancel()
        activeJob = scope.launch {
            val acceptRes = client.sendDecision(payload, accept = true)
            if (acceptRes.isFailure) {
                clearServiceBridge()
                _errorMessage.value = acceptRes.exceptionOrNull()?.message ?: "Unable to accept transfer."
                _retryAction.value = LocalTransferRole.RECEIVER
                _stage.value = LocalShareStage.ERROR
                return@launch
            }
            val dlRes = client.downloadAll(
                payload = payload,
                manifest = manifest,
                targetDir = targetDir,
                conflictResolution = resolution,
                alreadyCompletedIds = completedReceiverFileIds,
                onlyRetryFileIds = onlyRetryFileIds,
                topLevelFolderRemap = topLevelFolderRemap,
                onFileVerified = { meta, doneRecord ->
                    receiverCompletedRecords.add(doneRecord)
                    checkpointStore.save(
                        TransferCheckpoint(
                            channel = "local_share",
                            transferId = manifest.transferId,
                            role = "receive",
                            completedFileIds = completedReceiverFileIds.toSet(),
                            totalBytes = manifest.totalBytes,
                            transferredBytes = receiverCompletedRecords.sumOf { it.sizeBytes }
                        )
                    )
                },
                onProgress = { snap ->
                    _progress.value = snap
                    _isPaused.value = snap.status == LocalTransferStatus.PAUSED
                    if (snap.status == LocalTransferStatus.TRANSFERRING || snap.status == LocalTransferStatus.PAUSED) {
                        syncForegroundNotification(snap)
                    }
                }
            )
            if (dlRes.isSuccess) {
                clearServiceBridge()
                checkpointStore.clear("local_share", manifest.transferId)
                _completedFiles.value = receiverCompletedRecords.toList().ifEmpty { dlRes.getOrThrow() }
                _stage.value = LocalShareStage.COMPLETED
            } else {
                clearServiceBridge()
                _errorMessage.value = dlRes.exceptionOrNull()?.message ?: "Transfer interrupted."
                _retryAction.value = LocalTransferRole.RECEIVER
                _stage.value = LocalShareStage.ERROR
            }
        }
    }

    fun pauseTransfer() {
        _isPaused.value = true
        val server = activeServer
        if (server != null) {
            server.pause()
            return
        }
        client.setPaused(true)
        val payload = _activePayload.value
        if (payload != null) {
            scope.launch { client.sendPauseState(payload, true) }
        }
        _progress.value = _progress.value.copy(status = LocalTransferStatus.PAUSED, message = "Transfer paused")
        syncForegroundNotification(_progress.value)
    }

    fun resumeTransfer() {
        _isPaused.value = false
        val server = activeServer
        if (server != null) {
            server.resume()
            return
        }
        client.setPaused(false)
        val payload = _activePayload.value
        if (payload != null) {
            scope.launch { client.sendPauseState(payload, false) }
        }
        _progress.value = _progress.value.copy(status = LocalTransferStatus.TRANSFERRING, message = "Resuming…")
        syncForegroundNotification(_progress.value)
    }

    fun retryFailedFile(fileId: String) {
        if (_incomingManifest.value == null) return
        startReceiverDownload(
            resolution = chosenConflictResolution,
            onlyRetryFileIds = setOf(fileId)
        )
    }

    fun retryFailedFiles() {
        val failedIds = _progress.value.files
            .filter { it.status == TransferItemStatus.FAILED }
            .map { it.fileId }
            .toSet()
        if (failedIds.isEmpty()) {
            acceptIncoming()
        } else {
            startReceiverDownload(
                resolution = chosenConflictResolution,
                onlyRetryFileIds = failedIds
            )
        }
    }

    fun declineIncoming() {
        val payload = _activePayload.value
        if (payload != null) {
            scope.launch {
                client.sendDecision(payload, accept = false)
            }
        }
        _pendingConflicts.value = emptyList()
        resetToHome()
    }

    fun cancelActiveTransfer(cleanPartialFiles: Boolean = true) {
        val manifest = _incomingManifest.value
        val wasReceiver = _stage.value == LocalShareStage.RECEIVER_PROGRESS
        activeJob?.cancel()
        activeJob = null
        client.cancelActiveCall()
        clearServiceBridge()
        stopSenderServerAndDiscovery()
        stopReceiveBeacon()
        if (cleanPartialFiles && wasReceiver && manifest != null) {
            checkpointStore.clear("local_share", manifest.transferId)
            scope.launch(Dispatchers.IO) {
                val dir = LocalShareStorage.resolveReceivedDir(context)
                LocalShareStorage.deletePartialFilesForTransfer(dir, manifest.transferId)
            }
        }
        _isBusy.value = false
        _isPaused.value = false
        _pendingConflicts.value = emptyList()
        resetToHome()
    }

    fun retry() {
        when (_retryAction.value) {
            LocalTransferRole.SENDER -> startSendingWithQr()
            LocalTransferRole.RECEIVER -> retryFailedFiles()
            null -> resetToHome()
        }
    }

    fun navigateBack(): Boolean {
        return when (_stage.value) {
            LocalShareStage.HOME -> false
            LocalShareStage.SENDER_SELECT -> {
                if (_browserCategory.value == LocalBrowserCategory.FOLDERS && _currentFolderPath.value != null) {
                    navigateBrowserFolderUp()
                    true
                } else {
                    _stage.value = LocalShareStage.HOME
                    true
                }
            }
            LocalShareStage.SENDER_PREPARE -> {
                activeJob?.cancel()
                _preparationState.value = null
                _stage.value = LocalShareStage.SENDER_SELECT
                true
            }
            LocalShareStage.SENDER_QR -> {
                stopSenderServerAndDiscovery()
                activeJob?.cancel()
                _qrBitmap.value = null
                _connectingDeviceName.value = null
                _stage.value = LocalShareStage.SENDER_PREPARE
                true
            }
            LocalShareStage.SENDER_PROGRESS, LocalShareStage.RECEIVER_PROGRESS -> {
                cancelActiveTransfer()
                true
            }
            LocalShareStage.RECEIVER_SCAN -> {
                stopReceiveBeacon()
                _stage.value = LocalShareStage.HOME
                true
            }
            LocalShareStage.RECEIVER_CONFIRM -> {
                declineIncoming()
                true
            }
            LocalShareStage.COMPLETED, LocalShareStage.ERROR -> {
                resetToHome()
                true
            }
        }
    }

    fun resetToHome() {
        activeJob?.cancel()
        activeJob = null
        client.cancelActiveCall()
        clearServiceBridge()
        stopSenderServerAndDiscovery()
        stopReceiveBeacon()
        _qrBitmap.value = null
        _activePayload.value = null
        _incomingManifest.value = null
        _pendingConflicts.value = emptyList()
        _connectingDeviceName.value = null
        _completedFiles.value = emptyList()
        _errorMessage.value = ""
        _retryAction.value = null
        _isBusy.value = false
        _isPaused.value = false
        _preparationState.value = null
        _progress.value = LocalTransferProgress(
            role = LocalTransferRole.SENDER,
            speedMode = currentSpeedMode(),
            isVipUnlimited = isVipProvider()
        )
        _stage.value = LocalShareStage.HOME
    }

    private fun stopNearbyDiscovery() {
        nearbyDiscoveryHandle?.stop()
        nearbyDiscoveryHandle = null
        _nearbyDevices.value = emptyList()
    }

    private fun stopSenderServerAndDiscovery() {
        stopNearbyDiscovery()
        senderNsdHandle?.unregister()
        senderNsdHandle = null
        activeServer?.stop()
        activeServer = null
    }

    private fun stopReceiveBeacon() {
        receiverNsdHandle?.unregister()
        receiverNsdHandle = null
        receiveBeacon?.stop()
        receiveBeacon = null
    }

    fun dispose() {
        browserJob?.cancel()
        cancelActiveTransfer(cleanPartialFiles = false)
        scope.cancel()
    }
}
