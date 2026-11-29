package com.example.share

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.TransferHistoryRepository
import com.example.data.local.TransferRecordEntity
import com.example.share.engine.NearbyTransferEngine
import com.example.share.engine.RemoteShareEngine
import com.example.data.local.FileConflictAction
import com.example.share.model.DiscoveredPeer
import com.example.share.model.FileConflictPrompt
import com.example.share.model.FileManifest
import com.example.share.model.FileManifestItem
import com.example.share.model.RemoteTransferInvitation
import com.example.share.model.TransferMode
import com.example.share.model.TransferProgressSnapshot
import com.example.share.model.TransferState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class ShareScreenDestination {
    SHARE_HOME,
    FILE_SELECTION,
    NEARBY_DISCOVERY,
    NEARBY_RECEIVE,
    TRANSFER_PROGRESS,
    TRANSFER_RESULTS,
    TRANSFER_HISTORY,
    REMOTE_SHARE_CONFIG,
    SHARE_SETTINGS
}

class LinkUpShareManager(val context: Context) {

    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val database = AppDatabase.getDatabase(context)
    val historyRepository = TransferHistoryRepository(database.transferRecordDao())

    val nearbyEngine = NearbyTransferEngine(context, historyRepository, managerScope)
    val remoteEngine = RemoteShareEngine(context, historyRepository, managerScope)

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

    // Active Engine State & Progress combined
    val nearbyState: StateFlow<TransferState> = nearbyEngine.transferState
    val nearbyProgress: StateFlow<TransferProgressSnapshot> = nearbyEngine.progress
    val pendingIncomingManifest: StateFlow<FileManifest?> = nearbyEngine.pendingIncomingManifest
    val pendingFileConflict: StateFlow<FileConflictPrompt?> = nearbyEngine.pendingFileConflict
    val sessionPin: StateFlow<String> = nearbyEngine.sessionPin
    val boundPort: StateFlow<Int> = nearbyEngine.boundPort
    val localIp: StateFlow<String> = nearbyEngine.localIp

    val remoteState: StateFlow<TransferState> = remoteEngine.transferState
    val remoteProgress: StateFlow<TransferProgressSnapshot> = remoteEngine.progress
    val activeRemoteInvitation: StateFlow<RemoteTransferInvitation?> = remoteEngine.activeInvitation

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
        return false // Exits LinkUp Share back to Tools
    }

    fun setSelectedFiles(items: List<FileManifestItem>) {
        _selectedFiles.value = items
    }

    fun clearSelectedFiles() {
        _selectedFiles.value = emptyList()
    }

    fun removeSelectedFile(fileId: String) {
        _selectedFiles.value = _selectedFiles.value.filter { it.fileId != fileId }
    }

    fun startNearbySendFlow() {
        _activeMode.value = TransferMode.NEARBY_WIFI
        navigateTo(ShareScreenDestination.FILE_SELECTION)
    }

    fun startNearbyReceiveFlow() {
        _activeMode.value = TransferMode.NEARBY_WIFI
        nearbyEngine.startAdvertising()
        navigateTo(ShareScreenDestination.NEARBY_RECEIVE)
    }

    fun startRemoteShareFlow() {
        _activeMode.value = TransferMode.REMOTE_SECURE
        navigateTo(ShareScreenDestination.FILE_SELECTION)
    }

    fun proceedToFileDestination() {
        if (_selectedFiles.value.isEmpty()) return
        when (_activeMode.value) {
            TransferMode.NEARBY_WIFI, TransferMode.NEARBY_P2P -> {
                nearbyEngine.startDiscovery()
                navigateTo(ShareScreenDestination.NEARBY_DISCOVERY)
            }
            TransferMode.REMOTE_SECURE -> {
                navigateTo(ShareScreenDestination.REMOTE_SHARE_CONFIG)
            }
        }
    }

    fun initiateNearbyTransferToPeer(peer: DiscoveredPeer) {
        _activeTargetPeer.value = peer
        nearbyEngine.stopDiscovery()
        nearbyEngine.sendFilesToPeer(peer, _selectedFiles.value)
        navigateTo(ShareScreenDestination.TRANSFER_PROGRESS)
    }

    fun connectWithQrPayload(rawQrPayload: String): Result<DiscoveredPeer> {
        val parsed = QrPairingHelper.parsePairingPayload(rawQrPayload)
            ?: return Result.failure(IllegalArgumentException("Invalid LinkUp QR code. Scan the QR code shown on the receiver's Receive screen."))
        val peer = DiscoveredPeer(
            deviceId = "${parsed.ipAddress}:${parsed.port}",
            deviceName = parsed.deviceName,
            ipAddress = parsed.ipAddress,
            port = parsed.port,
            transportType = TransferMode.NEARBY_WIFI,
            pinRequired = parsed.sessionPin.isNotBlank(),
            sessionPin = parsed.sessionPin
        )
        initiateNearbyTransferToPeer(peer)
        return Result.success(peer)
    }

    fun resolveIncomingFileConflict(action: FileConflictAction, applyToRemaining: Boolean = false) {
        nearbyEngine.resolveFileConflict(action, applyToRemaining)
    }

    fun initiateRemoteUpload(senderEmail: String, recipientEmail: String, onSuccess: (RemoteTransferInvitation) -> Unit, onError: (String) -> Unit) {
        remoteEngine.createRemoteTransfer(
            senderEmail = senderEmail,
            recipientEmail = recipientEmail,
            items = _selectedFiles.value,
            onSuccess = { inv ->
                onSuccess(inv)
                navigateTo(ShareScreenDestination.TRANSFER_RESULTS)
            },
            onError = onError
        )
        navigateTo(ShareScreenDestination.TRANSFER_PROGRESS)
    }

    fun cancelActiveTransfer() {
        if (_activeMode.value == TransferMode.REMOTE_SECURE) {
            remoteEngine.cancelRemoteTransfer()
        } else {
            nearbyEngine.cancelTransfer()
        }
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
        nearbyEngine.stopAdvertising()
    }
}
