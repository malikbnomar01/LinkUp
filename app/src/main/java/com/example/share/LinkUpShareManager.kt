package com.example.share

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import com.example.data.local.AppDatabase
import com.example.data.local.FileConflictAction
import com.example.data.local.NotificationCategory
import com.example.data.local.NotificationRepository
import com.example.data.local.RemoteShareSessionEntity
import com.example.data.local.StorageScannerEngine
import com.example.data.local.TransferHistoryRepository
import com.example.data.local.TransferRecordEntity
import com.example.data.model.FileItem
import com.example.share.engine.NearbyTransferEngine
import com.example.share.engine.RemoteSessionAccessResult
import com.example.share.engine.RemoteShareEngine
import com.example.share.engine.SafeStorageHelper
import com.example.share.engine.TransferResumeRecord
import com.example.share.model.ConnectionMethod
import com.example.share.model.ConnectionStatus
import com.example.share.model.DiscoveredPeer
import com.example.share.model.FileConflictPrompt
import com.example.share.model.FileManifest
import com.example.share.model.FileManifestItem
import com.example.share.model.HotspotCredentials
import com.example.share.model.RemoteTransferInvitation
import com.example.share.model.TransferMode
import com.example.share.model.TransferProgressSnapshot
import com.example.share.model.TransferSavedFileRecord
import com.example.share.model.TransferState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class ShareScreenDestination {
    SHARE_HOME,
    FILE_SELECTION,
    NEARBY_DISCOVERY,
    NEARBY_RECEIVE,
    TRANSFER_PROGRESS,
    TRANSFER_RESULTS,
    TRANSFER_HISTORY,
    REMOTE_SHARE_CONFIG,
    REMOTE_SHARE_RECEIVE,
    SHARE_SETTINGS
}

class LinkUpShareManager(val context: Context) {

    private val supervisorJob = SupervisorJob()
    private val managerScope = CoroutineScope(supervisorJob + Dispatchers.Main)
    private val database = AppDatabase.getDatabase(context)
    val historyRepository = TransferHistoryRepository(database.transferRecordDao())
    private val notificationRepository = NotificationRepository.getInstance(context)

    val nearbyEngine = NearbyTransferEngine(context, historyRepository, managerScope)
    val remoteEngine = RemoteShareEngine(
        context = context,
        historyRepository = historyRepository,
        scope = managerScope,
        sessionDao = database.remoteShareSessionDao(),
        notificationRepository = notificationRepository
    )

    // Navigation Stack
    private val screenStack = mutableListOf(ShareScreenDestination.SHARE_HOME)
    private val _currentScreen = MutableStateFlow(ShareScreenDestination.SHARE_HOME)
    val currentScreen: StateFlow<ShareScreenDestination> = _currentScreen.asStateFlow()

    // Settings for this sharing tool
    private val _customDeviceName = MutableStateFlow(nearbyEngine.deviceName)
    val customDeviceName: StateFlow<String> = _customDeviceName.asStateFlow()

    private val _autoAcceptTrusted = MutableStateFlow(false)
    val autoAcceptTrusted: StateFlow<Boolean> = _autoAcceptTrusted.asStateFlow()

    private val _wifiOnlyRemote = MutableStateFlow(true)
    val wifiOnlyRemote: StateFlow<Boolean> = _wifiOnlyRemote.asStateFlow()

    fun updateCustomDeviceName(name: String) {
        if (name.isNotBlank()) {
            val trimmed = name.trim()
            _customDeviceName.value = trimmed
            nearbyEngine.updateDeviceName(trimmed)
        }
    }

    fun toggleAutoAcceptTrusted(enabled: Boolean) {
        _autoAcceptTrusted.value = enabled
    }

    fun toggleWifiOnlyRemote(enabled: Boolean) {
        _wifiOnlyRemote.value = enabled
    }

    // Selection & Staging
    private val _selectedFiles = MutableStateFlow<List<FileManifestItem>>(emptyList())
    val selectedFiles: StateFlow<List<FileManifestItem>> = _selectedFiles.asStateFlow()

    private val _activeTargetPeer = MutableStateFlow<DiscoveredPeer?>(null)
    val activeTargetPeer: StateFlow<DiscoveredPeer?> = _activeTargetPeer.asStateFlow()

    private val _activeMode = MutableStateFlow(TransferMode.NEARBY_WIFI)
    val activeMode: StateFlow<TransferMode> = _activeMode.asStateFlow()

    // History flows
    val recentTransfers: Flow<List<TransferRecordEntity>> = historyRepository.getRecentTransfers(5)
    val allTransfers: Flow<List<TransferRecordEntity>> = historyRepository.allTransfers
    val remoteSessions: Flow<List<RemoteShareSessionEntity>> = remoteEngine.sessionsHistory
    val activeRemoteSessions: Flow<List<RemoteShareSessionEntity>> = remoteEngine.activeSessions

    // Active Engine State & Progress combined
    val nearbyState: StateFlow<TransferState> = nearbyEngine.transferState
    val nearbyProgress: StateFlow<TransferProgressSnapshot> = nearbyEngine.progress
    val pendingIncomingManifest: StateFlow<FileManifest?> = nearbyEngine.pendingIncomingManifest
    val incomingStorageAvailableBytes: StateFlow<Long> = nearbyEngine.incomingStorageAvailableBytes
    val incomingStorageInsufficient: StateFlow<Boolean> = nearbyEngine.incomingStorageInsufficient
    val pendingFileConflict: StateFlow<FileConflictPrompt?> = nearbyEngine.pendingFileConflict
    val sessionPin: StateFlow<String> = nearbyEngine.sessionPin
    val sessionExpiresAtMs: StateFlow<Long> = nearbyEngine.sessionExpiresAtMs
    val boundPort: StateFlow<Int> = nearbyEngine.boundPort
    val localIp: StateFlow<String> = nearbyEngine.localIp

    val connectionStatus: StateFlow<ConnectionStatus> = nearbyEngine.connectionStatus
    val connectionMessage: StateFlow<String> = nearbyEngine.connectionMessage
    val connectionMethod: StateFlow<ConnectionMethod> = nearbyEngine.connectionMethod
    val connectedPeer: StateFlow<DiscoveredPeer?> = nearbyEngine.connectedPeer
    val isWifiEnabled: StateFlow<Boolean> = nearbyEngine.networkController.isWifiEnabled
    val activeHotspot: StateFlow<HotspotCredentials?> = nearbyEngine.networkController.activeHotspot
    val hotspotError: StateFlow<String?> = nearbyEngine.networkController.hotspotError
    val isStartingHotspot: StateFlow<Boolean> = nearbyEngine.networkController.isStartingHotspot
    val savedFilesByTransferId: StateFlow<Map<String, TransferSavedFileRecord>> = nearbyEngine.savedFilesByTransferId
    val resumableTransfer: StateFlow<TransferResumeRecord?> = nearbyEngine.resumableTransfer

    val remoteState: StateFlow<TransferState> = remoteEngine.transferState
    val remoteProgress: StateFlow<TransferProgressSnapshot> = remoteEngine.progress
    val activeRemoteInvitation: StateFlow<RemoteTransferInvitation?> = remoteEngine.activeInvitation
    val remoteReceiveState = remoteEngine.receiveState

    init {
        managerScope.launch(Dispatchers.IO) {
            var lastNearbyState = TransferState.IDLE
            nearbyEngine.transferState.collect { st ->
                if (st != lastNearbyState) {
                    lastNearbyState = st
                    if (st == TransferState.COMPLETED) {
                        val manifest = nearbyEngine.lastCompletedManifest.value
                        val count = manifest?.items?.size ?: _selectedFiles.value.size
                        notificationRepository.postNotification(
                            title = "Nearby transfer complete",
                            message = "$count file(s) transferred securely over LinkUp Share",
                            category = NotificationCategory.TRANSFER,
                            actionTargetRoute = "linkup_share"
                        )
                    } else if (st == TransferState.FAILED || st == TransferState.INTERRUPTED) {
                        notificationRepository.postNotification(
                            title = if (st == TransferState.INTERRUPTED) "Transfer interrupted" else "Nearby transfer failed",
                            message = nearbyEngine.progress.value.statusMessage.ifBlank { "Transfer was interrupted." },
                            category = NotificationCategory.TRANSFER,
                            actionTargetRoute = "linkup_share"
                        )
                    }
                }
            }
        }
    }

    fun navigateTo(dest: ShareScreenDestination) {
        if (_currentScreen.value != dest) {
            screenStack.add(dest)
            _currentScreen.value = dest
        }
    }

    fun navigateBack(): Boolean {
        if (screenStack.size > 1) {
            screenStack.removeAt(screenStack.size - 1)
            _currentScreen.value = screenStack.last()
            return true
        }
        return false
    }

    fun stageInitialShare(files: List<FileItem>, mode: TransferMode) {
        val manifestItems = files.filter { !it.isDirectory }.map { f ->
            val diskFile = File(f.path)
            val resolvedSize = if (f.sizeBytes > 0L) f.sizeBytes else if (diskFile.exists()) diskFile.length() else 0L
            val resolvedMime = f.mimeType.takeIf { it.isNotBlank() && it != "*/*" }
                ?: StorageScannerEngine.detectMimeType(f.name, f.extension, null)
            FileManifestItem(
                fileId = f.id.ifBlank { "staged_${f.path.hashCode()}" },
                fileName = f.name,
                declaredSizeBytes = resolvedSize,
                mimeType = resolvedMime,
                localFilePath = f.path.takeIf { it.isNotBlank() },
                localUriString = f.contentUriString
            )
        }
        _selectedFiles.value = manifestItems
        _activeMode.value = mode
        screenStack.clear()
        screenStack.add(ShareScreenDestination.SHARE_HOME)
        val startDest = when {
            mode == TransferMode.REMOTE_SECURE && manifestItems.isNotEmpty() -> ShareScreenDestination.REMOTE_SHARE_CONFIG
            else -> ShareScreenDestination.FILE_SELECTION
        }
        screenStack.add(startDest)
        _currentScreen.value = startDest
    }

    fun setSelectedFiles(items: List<FileManifestItem>) {
        _selectedFiles.value = items
    }

    fun addSelectedFiles(items: List<FileManifestItem>) {
        val currentById = _selectedFiles.value.associateBy { it.fileId }.toMutableMap()
        items.forEach { currentById[it.fileId] = it }
        _selectedFiles.value = currentById.values.toList()
    }

    fun clearSelectedFiles() {
        _selectedFiles.value = emptyList()
    }

    fun removeSelectedFile(fileId: String) {
        _selectedFiles.value = _selectedFiles.value.filter { it.fileId != fileId }
    }

    /**
     * Recursively collects all files inside a user-picked SAF folder URI while preserving
     * relative subfolder structure (e.g. "Vacation/Day1/photo.jpg").
     */
    fun addFolderFromTreeUri(treeUri: Uri, onComplete: (Int) -> Unit = {}) {
        managerScope.launch(Dispatchers.IO) {
            val collected = mutableListOf<FileManifestItem>()
            runCatching {
                val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
                val rootName = queryDocumentDisplayName(rootDocUri)
                    ?.let { SafeStorageHelper.sanitizeFileName(it) }
                    ?.ifBlank { "SharedFolder" } ?: "SharedFolder"
                traverseDocumentTree(treeUri, rootDocId, rootName, collected)
            }
            withContext(Dispatchers.Main) {
                if (collected.isNotEmpty()) {
                    addSelectedFiles(collected)
                }
                onComplete(collected.size)
            }
        }
    }

    private fun traverseDocumentTree(
        treeUri: Uri,
        parentDocId: String,
        parentRelPath: String,
        out: MutableList<FileManifestItem>
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            while (cursor.moveToNext()) {
                val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "file" else "file"
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "*/*" else "*/*"
                val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                val safeRel = SafeStorageHelper.sanitizeRelativePath("$parentRelPath/$name", name)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    traverseDocumentTree(treeUri, docId, safeRel, out)
                } else {
                    val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    out.add(
                        FileManifestItem(
                            fileId = "tree_${UUID.randomUUID().toString().take(10)}",
                            fileName = SafeStorageHelper.sanitizeFileName(name),
                            declaredSizeBytes = size.coerceAtLeast(0L),
                            mimeType = mime,
                            localUriString = fileUri.toString(),
                            relativePath = safeRel
                        )
                    )
                }
            }
        }
    }

    private fun queryDocumentDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    // --- Navigation Flows ---

    fun startNearbySendFlow(method: ConnectionMethod = ConnectionMethod.SAME_WIFI) {
        _activeMode.value = if (method == ConnectionMethod.NEARBY_DEVICES) TransferMode.NEARBY_P2P else TransferMode.NEARBY_WIFI
        nearbyEngine.setConnectionMethod(method)
        navigateTo(ShareScreenDestination.FILE_SELECTION)
    }

    fun startNearbyReceiveFlow(method: ConnectionMethod = ConnectionMethod.QR_CODE) {
        _activeMode.value = TransferMode.NEARBY_WIFI
        nearbyEngine.setConnectionMethod(method)
        nearbyEngine.startAdvertising()
        navigateTo(ShareScreenDestination.NEARBY_RECEIVE)
    }

    fun openNearbySendHome(method: ConnectionMethod = ConnectionMethod.SAME_WIFI) {
        _activeMode.value = if (method == ConnectionMethod.NEARBY_DEVICES) TransferMode.NEARBY_P2P else TransferMode.NEARBY_WIFI
        nearbyEngine.setConnectionMethod(method)
        screenStack.clear()
        screenStack.add(ShareScreenDestination.FILE_SELECTION)
        _currentScreen.value = ShareScreenDestination.FILE_SELECTION
    }

    fun openNearbyReceiveHome(method: ConnectionMethod = ConnectionMethod.QR_CODE) {
        _activeMode.value = TransferMode.NEARBY_WIFI
        nearbyEngine.setConnectionMethod(method)
        nearbyEngine.startAdvertising()
        screenStack.clear()
        screenStack.add(ShareScreenDestination.NEARBY_RECEIVE)
        _currentScreen.value = ShareScreenDestination.NEARBY_RECEIVE
    }

    fun startConnectionMethodFlow(method: ConnectionMethod) {
        nearbyEngine.setConnectionMethod(method)
        _activeMode.value = if (method == ConnectionMethod.NEARBY_DEVICES) TransferMode.NEARBY_P2P else TransferMode.NEARBY_WIFI
        if (_selectedFiles.value.isNotEmpty()) {
            nearbyEngine.startDiscovery(method)
            navigateTo(ShareScreenDestination.NEARBY_DISCOVERY)
        } else {
            navigateTo(ShareScreenDestination.FILE_SELECTION)
        }
    }

    fun startRemoteShareFlow() {
        _activeMode.value = TransferMode.REMOTE_SECURE
        remoteEngine.resetState()
        navigateTo(ShareScreenDestination.FILE_SELECTION)
    }

    fun startRemoteReceiveFlow() {
        _activeMode.value = TransferMode.REMOTE_SECURE
        remoteEngine.resetReceiveState()
        navigateTo(ShareScreenDestination.REMOTE_SHARE_RECEIVE)
    }

    fun openRemoteShareHub() {
        _activeMode.value = TransferMode.REMOTE_SECURE
        navigateTo(ShareScreenDestination.REMOTE_SHARE_CONFIG)
    }

    fun openRemoteShareHome() {
        _activeMode.value = TransferMode.REMOTE_SECURE
        screenStack.clear()
        screenStack.add(ShareScreenDestination.REMOTE_SHARE_CONFIG)
        _currentScreen.value = ShareScreenDestination.REMOTE_SHARE_CONFIG
    }

    fun resetRemoteToHome() {
        _activeMode.value = TransferMode.REMOTE_SECURE
        remoteEngine.resetState()
        if (screenStack.lastOrNull() == ShareScreenDestination.FILE_SELECTION) {
            screenStack.removeAt(screenStack.size - 1)
        }
        if (screenStack.lastOrNull() != ShareScreenDestination.REMOTE_SHARE_CONFIG) {
            screenStack.add(ShareScreenDestination.REMOTE_SHARE_CONFIG)
        }
        _currentScreen.value = ShareScreenDestination.REMOTE_SHARE_CONFIG
    }

    fun shareLinkWithSystemSheet(shareUrl: String, fileSummary: String = "Shared files via LinkUp") {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "LinkUp Remote Share: $fileSummary")
                putExtra(Intent.EXTRA_TEXT, "$fileSummary\n\nOpen in LinkUp Remote Share (link expires within 8 hours):\n$shareUrl")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "Share link via").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    fun proceedToFileDestination() {
        if (_selectedFiles.value.isEmpty()) return
        when (_activeMode.value) {
            TransferMode.NEARBY_WIFI, TransferMode.NEARBY_P2P -> {
                nearbyEngine.startDiscovery(nearbyEngine.connectionMethod.value)
                navigateTo(ShareScreenDestination.NEARBY_DISCOVERY)
            }
            TransferMode.REMOTE_SECURE -> {
                if (screenStack.lastOrNull() == ShareScreenDestination.FILE_SELECTION) {
                    screenStack.removeAt(screenStack.size - 1)
                }
                if (screenStack.lastOrNull() != ShareScreenDestination.REMOTE_SHARE_CONFIG) {
                    screenStack.add(ShareScreenDestination.REMOTE_SHARE_CONFIG)
                }
                _currentScreen.value = ShareScreenDestination.REMOTE_SHARE_CONFIG
                initiateRemoteUpload(
                    senderEmail = "LinkUp User",
                    recipientEmail = "Anyone with link",
                    expirationHours = RemoteShareEngine.MAX_EXPIRATION_HOURS,
                    downloadLimit = 0,
                    onSuccess = {},
                    onError = {}
                )
            }
        }
    }

    fun pairWithPeer(peer: DiscoveredPeer, onResult: (Result<DiscoveredPeer>) -> Unit = {}) {
        _activeTargetPeer.value = peer
        nearbyEngine.stopDiscovery()
        nearbyEngine.pairWithPeer(peer, onResult)
    }

    fun continueToSendConnectedPeer() {
        val peer = nearbyEngine.connectedPeer.value ?: _activeTargetPeer.value ?: return
        if (_selectedFiles.value.isEmpty()) {
            navigateTo(ShareScreenDestination.FILE_SELECTION)
            return
        }
        initiateNearbyTransferToPeer(peer)
    }

    fun initiateNearbyTransferToPeer(peer: DiscoveredPeer) {
        _activeTargetPeer.value = peer
        nearbyEngine.stopDiscovery()
        nearbyEngine.sendFilesToPeer(peer, _selectedFiles.value)
        navigateTo(ShareScreenDestination.TRANSFER_PROGRESS)
    }

    fun connectWithQrPayload(
        rawQrPayload: String,
        sendImmediately: Boolean = false
    ): Result<DiscoveredPeer> {
        val parsed = QrPairingHelper.parsePairingPayload(rawQrPayload)
            ?: return Result.failure(IllegalArgumentException("Invalid LinkUp QR code. Scan the QR code shown on the receiver's Receive screen."))
        if (parsed.isExpired()) {
            return Result.failure(IllegalArgumentException("This QR pairing code has expired. Ask the receiver to refresh their QR code."))
        }
        val peer = DiscoveredPeer(
            deviceId = "${parsed.ipAddress}:${parsed.port}",
            deviceName = parsed.deviceName,
            ipAddress = parsed.ipAddress,
            port = parsed.port,
            transportType = TransferMode.NEARBY_WIFI,
            pinRequired = parsed.sessionPin.isNotBlank(),
            sessionPin = parsed.sessionPin,
            connectionMethod = if (parsed.hasHotspotCredentials) ConnectionMethod.HOTSPOT else ConnectionMethod.QR_CODE,
            sessionId = parsed.sessionId,
            expiresAtEpochMs = parsed.expiresAtEpochMs,
            hotspotSsid = parsed.hotspotSsid,
            hotspotPassword = parsed.hotspotPassphrase,
            keyFingerprint = parsed.keyFingerprint
        )
        if (sendImmediately && _selectedFiles.value.isNotEmpty()) {
            initiateNearbyTransferToPeer(peer)
        } else {
            pairWithPeer(peer)
        }
        return Result.success(peer)
    }

    fun resolveIncomingFileConflict(action: FileConflictAction, applyToRemaining: Boolean = false) {
        nearbyEngine.resolveFileConflict(action, applyToRemaining)
    }

    fun initiateRemoteUpload(
        senderEmail: String,
        recipientEmail: String,
        expirationHours: Long = RemoteShareEngine.MAX_EXPIRATION_HOURS,
        downloadLimit: Int = 0,
        passcode: String? = null,
        onSuccess: (RemoteTransferInvitation) -> Unit,
        onError: (String) -> Unit
    ) {
        val cappedHours = expirationHours.coerceIn(1L, RemoteShareEngine.MAX_EXPIRATION_HOURS)
        remoteEngine.createRemoteTransfer(
            senderEmail = senderEmail,
            recipientEmail = recipientEmail,
            items = _selectedFiles.value,
            expirationHours = cappedHours,
            downloadLimit = downloadLimit,
            passcode = passcode,
            onSuccess = { inv ->
                onSuccess(inv)
            },
            onError = { err ->
                onError(err)
            }
        )
    }

    fun refreshRemoteSessions() {
        managerScope.launch(Dispatchers.IO) {
            remoteEngine.refreshActiveSessionsFromServer()
        }
    }

    fun revokeRemoteSession(invitationId: String, onComplete: (Boolean) -> Unit = {}) {
        managerScope.launch(Dispatchers.IO) {
            val ok = remoteEngine.revokeRemoteSession(invitationId)
            launch(Dispatchers.Main) { onComplete(ok) }
        }
    }

    suspend fun accessRemoteSession(codeOrUrl: String, passcode: String?): RemoteSessionAccessResult {
        return remoteEngine.verifyAndAccessSession(codeOrUrl, passcode)
    }

    fun pauseActiveTransfer() {
        nearbyEngine.pauseTransfer()
    }

    fun resumeActiveTransfer() {
        nearbyEngine.resumeTransfer()
    }

    fun reconnectActiveTransfer() {
        nearbyEngine.reconnectAndResume()
    }

    fun cancelActiveTransfer() {
        if (_activeMode.value == TransferMode.REMOTE_SECURE) {
            remoteEngine.cancelRemoteTransfer()
        } else {
            nearbyEngine.cancelTransfer()
        }
    }

    fun openFileExternally(filePath: String): Boolean {
        return runCatching {
            val file = File(filePath)
            if (!file.exists()) return false
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mime = StorageScannerEngine.detectMimeType(file.name, file.extension, null)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun getSavedFilesForTransfer(transferId: String): TransferSavedFileRecord? {
        return nearbyEngine.savedFilesByTransferId.value[transferId]
            ?: nearbyEngine.checkpointStore.getSavedFiles(transferId)
    }

    fun clearHistory() {
        managerScope.launch(Dispatchers.IO) {
            historyRepository.clearHistory()
        }
    }

    fun deleteHistoryItem(id: Long) {
        managerScope.launch(Dispatchers.IO) {
            historyRepository.deleteTransfer(id)
        }
    }

    fun cleanup() {
        nearbyEngine.stopDiscovery()
        if (!nearbyEngine.hasActiveTransferInBackground()) {
            nearbyEngine.stopAdvertising()
            nearbyEngine.networkController.stopNetworkMonitoring()
        }
    }

    fun dispose() {
        cleanup()
        supervisorJob.cancel()
    }
}
