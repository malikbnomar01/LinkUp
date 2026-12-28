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
import java.io.File
import java.util.UUID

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
            progressPercentage = snap.fraction * 100f,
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
        if (_browserItems.value.isEmpty()) {
            loadBrowserCategory(_browserCategory.value, _currentFolderPath.value)
        }
    }

    fun selectBrowserCategory(category: LocalBrowserCategory) {
        if (_browserCategory.value == category && _browserItems.value.isNotEmpty()) return
        _browserCategory.value = category
        _browserQuery.value = ""
        if (category != LocalBrowserCategory.FOLDERS) {
            loadBrowserCategory(category, null)
        } else {
            loadBrowserCategory(category, _currentFolderPath.value)
        }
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
        loadBrowserCategory(LocalBrowserCategory.FOLDERS, folderPath)
    }

    fun navigateBrowserFolderUp() {
        val current = _currentFolderPath.value ?: return
        val isRoot = _storageVolumes.value.any {
            runCatching { File(it.rootPath).canonicalPath == File(current).canonicalPath }.getOrDefault(false)
        }
        if (isRoot) {
            _currentFolderPath.value = null
            loadBrowserCategory(LocalBrowserCategory.FOLDERS, null)
        } else {
            val parent = File(current).parentFile?.takeIf { it.exists() && it.canRead() }
            _currentFolderPath.value = parent?.absolutePath
            loadBrowserCategory(LocalBrowserCategory.FOLDERS, parent?.absolutePath)
        }
    }

    fun refreshBrowser() {
        loadBrowserCategory(_browserCategory.value, _currentFolderPath.value)
    }

    private fun loadBrowserCategory(category: LocalBrowserCategory, folderPath: String?) {
        browserJob?.cancel()
        _isBrowserLoading.value = true
        browserJob = scope.launch {
            val vols = _storageVolumes.value.ifEmpty {
                LocalShareFileBrowser.discoverVolumes(context).also { _storageVolumes.value = it }
            }
            val loaded = LocalShareFileBrowser.loadCategory(
                context = context,
                category = category,
                volumes = vols,
                currentFolderPath = folderPath
            )
            _browserItems.value = loaded
            _isBrowserLoading.value = false
        }
    }

    fun toggleBrowserItem(item: LocalBrowserItem) {
        val existing = _selectedFiles.value
        val already = existing.firstOrNull { it.dedupKey == item.key || (!item.path.isBlank() && it.filePath == item.path) }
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

    fun addSelectedFolderTreeUri(treeUri: Uri) {
        scope.launch {
            _isBusy.value = true
            val scanned = withContext(Dispatchers.IO) {
                FolderScanner.scanDocumentTree(
                    context = context,
                    treeUri = treeUri,
                    mimeGuesser = { LocalShareFileBrowser.guessMimeType(it) }
                )
            }
            _isBusy.value = false
            val folderEntry = LocalSelectedFile(
                id = UUID.randomUUID().toString(),
                name = scanned.rootName,
                sizeBytes = scanned.totalBytes,
                mimeType = "inode/directory",
                uri = treeUri,
                sourceKey = treeUri.toString(),
                relativePath = scanned.rootName,
                isFolder = true,
                folderFileCount = scanned.fileCount,
                folderEmptyCount = scanned.emptyFolders.size
            )
            val existing = _selectedFiles.value
            if (existing.none { it.dedupKey == folderEntry.dedupKey }) {
                _selectedFiles.value = existing + folderEntry
            }
            _stage.value = LocalShareStage.SENDER_SELECT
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
                _stage.value = LocalShareStage.SENDER_SELECT
            }
        }
    }

    fun addSelectedUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { LocalShareStorage.resolveSelectedFileFromUri(context, it) }
            }
            if (added.isEmpty()) return@launch
            val existingKeys = _selectedFiles.value.map { it.dedupKey }.toSet()
            val unique = added.filter { it.dedupKey !in existingKeys }
            _selectedFiles.value = _selectedFiles.value + unique
            _stage.value = LocalShareStage.SENDER_SELECT
        }
    }

    fun removeSelectedFile(id: String) {
        _selectedFiles.value = _selectedFiles.value.filterNot { it.id == id }
    }

    fun clearSelectedFiles() {
        _selectedFiles.value = emptyList()
    }

    fun startSendingWithQr() {
        val chosen = _selectedFiles.value
        if (chosen.isEmpty()) {
            _errorMessage.value = "Select at least one file or folder."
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

                // Expand selected folders natively (preserving nested paths & empty folders) and compute SHA-256 streams
                val (finalSources, manifestFiles, emptyFolders) = withContext(Dispatchers.IO) {
                    val (expanded, empties) = LocalShareStorage.expandSelectionToFilesAndEmptyFolders(context, chosen)
                    val preparedPairs = expanded.map { file ->
                        val (size, sha) = LocalShareStorage.computeSizeAndSha256(context, file)
                        val relPath = LocalShareStorage.sanitizeRelativePath(file.effectiveRelativePath, file.name)
                        val safeLeaf = LocalShareStorage.sanitizeFileName(relPath.substringAfterLast('/'))
                        file.copy(sizeBytes = size, relativePath = relPath) to LocalManifestFile(
                            id = file.id,
                            name = safeLeaf,
                            sizeBytes = size,
                            mimeType = file.mimeType,
                            sha256 = sha,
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
            LocalShareStage.SENDER_QR -> {
                stopSenderServerAndDiscovery()
                activeJob?.cancel()
                _qrBitmap.value = null
                _connectingDeviceName.value = null
                _stage.value = LocalShareStage.SENDER_SELECT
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
