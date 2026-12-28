package com.example.localshare.engine

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.nsd.NsdManager
import com.example.localshare.model.LocalCompletedFile
import com.example.localshare.model.LocalManifestFile
import com.example.localshare.model.LocalQrPayload
import com.example.localshare.model.LocalSelectedFile
import com.example.localshare.model.LocalShareManifest
import com.example.localshare.model.LocalShareStage
import com.example.localshare.model.LocalTransferProgress
import com.example.localshare.model.LocalTransferRole
import com.example.localshare.model.LocalTransferStatus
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
import java.util.UUID

/**
 * Self-contained controller for the rebuilt local-only LinkUp Share system.
 * Completely independent from Remote Share and all legacy share code.
 */
class LocalShareController(
    private val context: Context,
    private val allowLoopback: Boolean = false
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val client = LocalShareClient(context, allowLoopback = allowLoopback)

    private var activeServer: LocalShareServer? = null
    private var nsdHandle: Pair<NsdManager, NsdManager.RegistrationListener>? = null
    private var activeJob: Job? = null

    private val _stage = MutableStateFlow(LocalShareStage.HOME)
    val stage: StateFlow<LocalShareStage> = _stage.asStateFlow()

    private val _selectedFiles = MutableStateFlow<List<LocalSelectedFile>>(emptyList())
    val selectedFiles: StateFlow<List<LocalSelectedFile>> = _selectedFiles.asStateFlow()

    private val _qrBitmap = MutableStateFlow<Bitmap?>(null)
    val qrBitmap: StateFlow<Bitmap?> = _qrBitmap.asStateFlow()

    private val _activePayload = MutableStateFlow<LocalQrPayload?>(null)
    val activePayload: StateFlow<LocalQrPayload?> = _activePayload.asStateFlow()

    private val _incomingManifest = MutableStateFlow<LocalShareManifest?>(null)
    val incomingManifest: StateFlow<LocalShareManifest?> = _incomingManifest.asStateFlow()

    private val _progress = MutableStateFlow(LocalTransferProgress(role = LocalTransferRole.SENDER))
    val progress: StateFlow<LocalTransferProgress> = _progress.asStateFlow()

    private val _completedFiles = MutableStateFlow<List<LocalCompletedFile>>(emptyList())
    val completedFiles: StateFlow<List<LocalCompletedFile>> = _completedFiles.asStateFlow()

    private val _errorMessage = MutableStateFlow("")
    val errorMessage: StateFlow<String> = _errorMessage.asStateFlow()

    private val _retryAction = MutableStateFlow<LocalTransferRole?>(null)
    val retryAction: StateFlow<LocalTransferRole?> = _retryAction.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    fun openSendPicker() {
        _errorMessage.value = ""
        _stage.value = LocalShareStage.SENDER_SELECT
    }

    fun openReceiveScanner() {
        _errorMessage.value = ""
        _incomingManifest.value = null
        _activePayload.value = null
        _stage.value = LocalShareStage.RECEIVER_SCAN
    }

    fun stageFilesFromPaths(paths: List<Pair<String, String>>) {
        scope.launch {
            val resolved = withContext(Dispatchers.IO) {
                paths.mapNotNull { (path, mime) ->
                    LocalShareStorage.resolveSelectedFileFromPath(path, mime)
                }
            }
            if (resolved.isNotEmpty()) {
                _selectedFiles.value = resolved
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
            val existingKeys = _selectedFiles.value.map { it.uri?.toString() ?: it.filePath.orEmpty() }.toSet()
            val unique = added.filter { (it.uri?.toString() ?: it.filePath.orEmpty()) !in existingKeys }
            _selectedFiles.value = _selectedFiles.value + unique
            _stage.value = LocalShareStage.SENDER_SELECT
        }
    }

    fun removeSelectedFile(id: String) {
        _selectedFiles.value = _selectedFiles.value.filterNot { it.id == id }
    }

    fun startSendingWithQr() {
        val chosen = _selectedFiles.value
        if (chosen.isEmpty()) {
            _errorMessage.value = "Select at least one file."
            return
        }
        stopServer()
        activeJob?.cancel()
        _isBusy.value = true
        _errorMessage.value = ""
        _retryAction.value = null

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

                // Stream-compute exact sizes & SHA-256 without loading entire files into RAM
                val preparedPairs = withContext(Dispatchers.IO) {
                    chosen.map { file ->
                        val (size, sha) = LocalShareStorage.computeSizeAndSha256(context, file)
                        file.copy(sizeBytes = size) to LocalManifestFile(
                            id = file.id,
                            name = LocalShareStorage.sanitizeFileName(file.name),
                            sizeBytes = size,
                            mimeType = file.mimeType,
                            sha256 = sha
                        )
                    }
                }
                val finalSources = preparedPairs.map { it.first }
                val manifestFiles = preparedPairs.map { it.second }
                val totalBytes = manifestFiles.sumOf { it.sizeBytes }
                val senderName = LocalShareNetwork.getLocalDeviceName()
                val manifest = LocalShareManifest(
                    transferId = UUID.randomUUID().toString(),
                    senderName = senderName,
                    files = manifestFiles,
                    totalBytes = totalBytes
                )

                val server = LocalShareServer(
                    context = context,
                    manifest = manifest,
                    sourceFiles = finalSources,
                    onProgressUpdate = { snap ->
                        _progress.value = snap
                    },
                    onReceiverAccepted = {
                        _stage.value = LocalShareStage.SENDER_PROGRESS
                    },
                    onReceiverDeclined = {
                        stopServer()
                        _errorMessage.value = "The receiving device declined the transfer."
                        _retryAction.value = LocalTransferRole.SENDER
                        _stage.value = LocalShareStage.ERROR
                    },
                    onTransferCompleted = {
                        _completedFiles.value = manifestFiles.map {
                            LocalCompletedFile(
                                name = it.name,
                                sizeBytes = it.sizeBytes,
                                savedPath = "",
                                sha256Verified = true
                            )
                        }
                        stopServer()
                        _stage.value = LocalShareStage.COMPLETED
                    }
                )
                val boundPort = withContext(Dispatchers.IO) { server.start() }
                activeServer = server
                nsdHandle = withContext(Dispatchers.IO) {
                    LocalShareNetwork.registerNsdService(context, boundPort, senderName)
                }

                val payload = LocalQrPayload(
                    ipAddress = localIp,
                    port = boundPort,
                    sessionToken = server.sessionToken,
                    senderName = senderName,
                    fileCount = manifestFiles.size,
                    totalBytes = totalBytes
                )
                val qrUri = LocalShareQr.buildUri(payload)
                val bitmap = withContext(Dispatchers.Default) {
                    LocalShareQr.generateQrBitmap(qrUri, 640)
                }

                _selectedFiles.value = finalSources
                _activePayload.value = payload
                _qrBitmap.value = bitmap
                _progress.value = LocalTransferProgress(
                    role = LocalTransferRole.SENDER,
                    status = LocalTransferStatus.WAITING,
                    totalFiles = manifestFiles.size,
                    totalBytes = totalBytes
                )
                _isBusy.value = false
                _stage.value = LocalShareStage.SENDER_QR
            } catch (e: kotlinx.coroutines.CancellationException) {
                _isBusy.value = false
                throw e
            } catch (e: Exception) {
                stopServer()
                _isBusy.value = false
                _errorMessage.value = e.message ?: "Unable to start local transfer."
                _retryAction.value = LocalTransferRole.SENDER
                _stage.value = LocalShareStage.ERROR
            }
        }
    }

    fun onQrScanned(rawQr: String) {
        val payload = LocalShareQr.parseUri(rawQr, allowLoopback = allowLoopback)
        if (payload == null) {
            _errorMessage.value = "Invalid LinkUp Share QR code."
            _retryAction.value = null
            _stage.value = LocalShareStage.ERROR
            return
        }
        _activePayload.value = payload
        _errorMessage.value = ""
        _isBusy.value = true
        activeJob?.cancel()
        activeJob = scope.launch {
            val res = client.fetchManifest(payload)
            _isBusy.value = false
            if (res.isSuccess) {
                _incomingManifest.value = res.getOrThrow()
                _stage.value = LocalShareStage.RECEIVER_CONFIRM
            } else {
                _errorMessage.value = res.exceptionOrNull()?.message ?: "Could not connect to sender."
                _retryAction.value = null
                _stage.value = LocalShareStage.ERROR
            }
        }
    }

    fun acceptIncoming() {
        val payload = _activePayload.value ?: return
        val manifest = _incomingManifest.value ?: return
        _errorMessage.value = ""
        _retryAction.value = null
        _progress.value = LocalTransferProgress(
            role = LocalTransferRole.RECEIVER,
            status = LocalTransferStatus.CONNECTING,
            totalFiles = manifest.files.size,
            totalBytes = manifest.totalBytes
        )
        _stage.value = LocalShareStage.RECEIVER_PROGRESS

        activeJob?.cancel()
        activeJob = scope.launch {
            val acceptRes = client.sendDecision(payload, accept = true)
            if (acceptRes.isFailure) {
                _errorMessage.value = acceptRes.exceptionOrNull()?.message ?: "Unable to accept transfer."
                _retryAction.value = LocalTransferRole.RECEIVER
                _stage.value = LocalShareStage.ERROR
                return@launch
            }
            val dlRes = client.downloadAll(
                payload = payload,
                manifest = manifest,
                onProgress = { snap -> _progress.value = snap }
            )
            if (dlRes.isSuccess) {
                _completedFiles.value = dlRes.getOrThrow()
                _stage.value = LocalShareStage.COMPLETED
            } else {
                _errorMessage.value = dlRes.exceptionOrNull()?.message ?: "Transfer interrupted."
                _retryAction.value = LocalTransferRole.RECEIVER
                _stage.value = LocalShareStage.ERROR
            }
        }
    }

    fun declineIncoming() {
        val payload = _activePayload.value
        if (payload != null) {
            scope.launch {
                client.sendDecision(payload, accept = false)
            }
        }
        resetToHome()
    }

    fun cancelActiveTransfer() {
        activeJob?.cancel()
        activeJob = null
        client.cancelActiveCall()
        stopServer()
        _isBusy.value = false
        resetToHome()
    }

    fun retry() {
        when (_retryAction.value) {
            LocalTransferRole.SENDER -> startSendingWithQr()
            LocalTransferRole.RECEIVER -> acceptIncoming()
            null -> resetToHome()
        }
    }

    fun navigateBack(): Boolean {
        return when (_stage.value) {
            LocalShareStage.HOME -> false
            LocalShareStage.SENDER_SELECT -> {
                _stage.value = LocalShareStage.HOME
                true
            }
            LocalShareStage.SENDER_QR -> {
                stopServer()
                activeJob?.cancel()
                _qrBitmap.value = null
                _stage.value = LocalShareStage.SENDER_SELECT
                true
            }
            LocalShareStage.SENDER_PROGRESS, LocalShareStage.RECEIVER_PROGRESS -> {
                cancelActiveTransfer()
                true
            }
            LocalShareStage.RECEIVER_SCAN -> {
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
        stopServer()
        _qrBitmap.value = null
        _activePayload.value = null
        _incomingManifest.value = null
        _completedFiles.value = emptyList()
        _errorMessage.value = ""
        _retryAction.value = null
        _isBusy.value = false
        _progress.value = LocalTransferProgress(role = LocalTransferRole.SENDER)
        _stage.value = LocalShareStage.HOME
    }

    private fun stopServer() {
        LocalShareNetwork.unregisterNsdService(nsdHandle)
        nsdHandle = null
        activeServer?.stop()
        activeServer = null
    }

    fun dispose() {
        cancelActiveTransfer()
        scope.cancel()
    }
}
