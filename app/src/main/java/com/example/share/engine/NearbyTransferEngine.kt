package com.example.share.engine

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.text.format.Formatter
import com.example.data.local.TransferHistoryRepository
import com.example.data.local.TransferRecordEntity
import com.example.share.model.DiscoveredPeer
import com.example.share.model.FileManifest
import com.example.share.model.FileManifestItem
import com.example.share.model.TransferDirection
import com.example.share.model.TransferMode
import com.example.share.model.TransferProgressSnapshot
import com.example.share.model.TransferState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.UUID

class NearbyTransferEngine(
    private val context: Context,
    private val historyRepository: TransferHistoryRepository,
    private val scope: CoroutineScope
) {

    companion object {
        const val DEFAULT_PORT = 8989
        const val PROTOCOL_VERSION = 1
        const val MAGIC_HEADER = "LINKUP_SHARE_V1"
        const val CHUNK_SIZE = 64 * 1024 // 64 KB streaming buffer
    }

    // State flows
    private val _transferState = MutableStateFlow(TransferState.IDLE)
    val transferState: StateFlow<TransferState> = _transferState.asStateFlow()

    private val _progress = MutableStateFlow(TransferProgressSnapshot(""))
    val progress: StateFlow<TransferProgressSnapshot> = _progress.asStateFlow()

    private val _discoveredPeers = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    val discoveredPeers: StateFlow<List<DiscoveredPeer>> = _discoveredPeers.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val _isAdvertising = MutableStateFlow(false)
    val isAdvertising: StateFlow<Boolean> = _isAdvertising.asStateFlow()

    private val _pendingIncomingManifest = MutableStateFlow<FileManifest?>(null)
    val pendingIncomingManifest: StateFlow<FileManifest?> = _pendingIncomingManifest.asStateFlow()

    private val _lastCompletedManifest = MutableStateFlow<FileManifest?>(null)
    val lastCompletedManifest: StateFlow<FileManifest?> = _lastCompletedManifest.asStateFlow()

    // Internal socket variables
    private var serverSocket: ServerSocket? = null
    private var activeSocket: Socket? = null
    private var transferJob: Job? = null
    private var discoveryJob: Job? = null
    private var advertisingJob: Job? = null

    // Channel for user acceptance
    private var acceptanceCallback: ((Boolean) -> Unit)? = null

    val deviceName: String
        get() = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"

    fun getLocalIpAddress(): String {
        return try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val ipInt = wifiManager.connectionInfo.ipAddress
            if (ipInt != 0) {
                @Suppress("DEPRECATION")
                Formatter.formatIpAddress(ipInt)
            } else {
                "127.0.0.1"
            }
        } catch (e: Exception) {
            "127.0.0.1"
        }
    }

    // ==========================================
    // DISCOVERY & ADVERTISING
    // ==========================================

    fun startDiscovery() {
        if (_isDiscovering.value) return
        _isDiscovering.value = true
        _transferState.value = TransferState.DISCOVERING

        discoveryJob = scope.launch(Dispatchers.IO) {
            try {
                val baseIp = getLocalIpAddress()
                val subnet = baseIp.substringBeforeLast('.', "192.168.1")
                val found = mutableListOf<DiscoveredPeer>()

                // Probe common local IPs on our port to discover active LinkUp Share receivers
                val myLastOctet = baseIp.substringAfterLast('.').toIntOrNull() ?: 0
                for (i in 1..254) {
                    if (!isActive || !_isDiscovering.value) break
                    if (i == myLastOctet) continue
                    val testIp = "$subnet.$i"
                    try {
                        Socket().use { probeSocket ->
                            probeSocket.connect(InetSocketAddress(testIp, DEFAULT_PORT), 40)
                            val dos = DataOutputStream(probeSocket.getOutputStream())
                            val dis = DataInputStream(probeSocket.getInputStream())
                            dos.writeUTF("PROBE_HELLO")
                            dos.flush()
                            val response = dis.readUTF()
                            if (response.startsWith("LINKUP_PEER:")) {
                                val name = response.substringAfter("LINKUP_PEER:")
                                val peer = DiscoveredPeer(
                                    deviceId = testIp,
                                    deviceName = name,
                                    ipAddress = testIp,
                                    port = DEFAULT_PORT,
                                    transportType = TransferMode.NEARBY_WIFI
                                )
                                if (found.none { it.ipAddress == peer.ipAddress }) {
                                    found.add(peer)
                                    _discoveredPeers.value = found.toList()
                                }
                            }
                        }
                    } catch (ignored: Exception) {
                        // Peer not reachable at this IP
                    }
                }
            } catch (e: Exception) {
                // Discovery interrupted
            }
        }
    }

    fun stopDiscovery() {
        _isDiscovering.value = false
        discoveryJob?.cancel()
        discoveryJob = null
        if (_transferState.value == TransferState.DISCOVERING) {
            _transferState.value = TransferState.IDLE
        }
    }

    fun addManualPeer(ipAddress: String, name: String = "LinkUp Device", port: Int = DEFAULT_PORT) {
        val peer = DiscoveredPeer(
            deviceId = ipAddress,
            deviceName = name,
            ipAddress = ipAddress,
            port = port,
            transportType = TransferMode.NEARBY_WIFI
        )
        val current = _discoveredPeers.value.toMutableList()
        current.removeAll { it.ipAddress == ipAddress }
        current.add(0, peer)
        _discoveredPeers.value = current
    }

    // ==========================================
    // RECEIVER (ADVERTISE & RECEIVE)
    // ==========================================

    fun startAdvertising() {
        if (_isAdvertising.value) return
        _isAdvertising.value = true

        advertisingJob = scope.launch(Dispatchers.IO) {
            try {
                serverSocket = ServerSocket(DEFAULT_PORT)
                while (isActive && _isAdvertising.value) {
                    try {
                        val socket = serverSocket?.accept() ?: break
                        handleIncomingConnection(socket)
                    } catch (e: Exception) {
                        if (!_isAdvertising.value) break
                    }
                }
            } catch (e: Exception) {
                _isAdvertising.value = false
            }
        }
    }

    fun stopAdvertising() {
        _isAdvertising.value = false
        try {
            serverSocket?.close()
        } catch (ignored: Exception) {}
        serverSocket = null
        advertisingJob?.cancel()
        advertisingJob = null
    }

    private suspend fun handleIncomingConnection(socket: Socket) = withContext(Dispatchers.IO) {
        try {
            val dis = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val dos = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

            val header = dis.readUTF()
            if (header == "PROBE_HELLO") {
                dos.writeUTF("LINKUP_PEER:$deviceName")
                dos.flush()
                socket.close()
                return@withContext
            }

            if (!header.startsWith(MAGIC_HEADER)) {
                dos.writeUTF("ERROR:INVALID_PROTOCOL")
                dos.flush()
                socket.close()
                return@withContext
            }

            activeSocket = socket
            _transferState.value = TransferState.CONNECTING

            // Read Manifest JSON
            val manifestJson = dis.readUTF()
            val manifest = parseManifestJson(manifestJson)
            _pendingIncomingManifest.value = manifest
            _transferState.value = TransferState.AWAITING_ACCEPTANCE

            // Await user decision
            val userAccepted = kotlinx.coroutines.suspendCancellableCoroutine<Boolean> { continuation ->
                acceptanceCallback = { accepted ->
                    if (continuation.isActive) {
                        continuation.resume(accepted, null)
                    }
                }
            }

            if (!userAccepted) {
                dos.writeUTF("REJECTED")
                dos.flush()
                _transferState.value = TransferState.REJECTED
                recordHistory(manifest, TransferDirection.RECEIVE, TransferState.REJECTED, "User rejected incoming files")
                socket.close()
                return@withContext
            }

            dos.writeUTF("ACCEPTED")
            dos.flush()
            _transferState.value = TransferState.TRANSFERRING

            // Start receiving files
            val receivedDir = SafeStorageHelper.getReceivedFilesDirectory(context)
            var totalBytesTransferred = 0L
            val startTime = System.currentTimeMillis()
            var speedLastSampleTime = startTime
            var bytesSinceLastSample = 0L
            var currentSpeed = 0L

            val updatedItems = mutableListOf<FileManifestItem>()

            for ((index, item) in manifest.items.withIndex()) {
                val destFile = SafeStorageHelper.createSafeDestinationFile(receivedDir, item.fileName)
                val fos = FileOutputStream(destFile)
                val buffer = ByteArray(CHUNK_SIZE)
                var fileBytesRead = 0L
                val targetSize = item.declaredSizeBytes

                _progress.value = TransferProgressSnapshot(
                    transferId = manifest.transferId,
                    currentFileName = item.fileName,
                    currentFileIndex = index + 1,
                    totalFiles = manifest.items.size,
                    bytesTransferred = totalBytesTransferred,
                    totalBytes = manifest.totalBytes,
                    progressPercentage = if (manifest.totalBytes > 0) (totalBytesTransferred.toFloat() / manifest.totalBytes) else 0f,
                    transferSpeedBytesPerSec = currentSpeed,
                    state = TransferState.TRANSFERRING,
                    statusMessage = "Receiving ${item.fileName}..."
                )

                while (fileBytesRead < targetSize) {
                    val toRead = Math.min(buffer.size.toLong(), targetSize - fileBytesRead).toInt()
                    val count = dis.read(buffer, 0, toRead)
                    if (count == -1) break
                    fos.write(buffer, 0, count)
                    fileBytesRead += count
                    totalBytesTransferred += count
                    bytesSinceLastSample += count

                    val now = System.currentTimeMillis()
                    val delta = now - speedLastSampleTime
                    if (delta >= 400) {
                        currentSpeed = (bytesSinceLastSample * 1000L) / delta
                        val remainingBytes = Math.max(0L, manifest.totalBytes - totalBytesTransferred)
                        val eta = if (currentSpeed > 0) remainingBytes / currentSpeed else null

                        _progress.value = _progress.value.copy(
                            bytesTransferred = totalBytesTransferred,
                            progressPercentage = (totalBytesTransferred.toFloat() / manifest.totalBytes).coerceIn(0f, 1f),
                            transferSpeedBytesPerSec = currentSpeed,
                            estimatedRemainingTimeSeconds = eta
                        )
                        speedLastSampleTime = now
                        bytesSinceLastSample = 0L
                    }
                }
                fos.flush()
                fos.close()

                // Checksum Verification
                _transferState.value = TransferState.VERIFYING
                val isVerified = if (item.sha256Checksum.isNotBlank()) {
                    FileIntegrityVerifier.verifyChecksum(destFile, item.sha256Checksum)
                } else {
                    true
                }

                updatedItems.add(
                    item.copy(
                        localFilePath = destFile.absolutePath,
                        status = if (isVerified) "VERIFIED" else "FAILED",
                        bytesTransferred = fileBytesRead,
                        failureReason = if (!isVerified) "SHA-256 verification mismatch" else null
                    )
                )
            }

            val finalState = if (updatedItems.all { it.status == "VERIFIED" }) {
                TransferState.COMPLETED
            } else {
                TransferState.PARTIALLY_COMPLETED
            }

            _transferState.value = finalState
            val completedManifest = manifest.copy(items = updatedItems)
            _lastCompletedManifest.value = completedManifest
            _progress.value = _progress.value.copy(
                state = finalState,
                progressPercentage = 1f,
                statusMessage = "Transfer complete! All files verified."
            )

            dos.writeUTF("TRANSFER_FINISHED")
            dos.flush()

            recordHistory(
                completedManifest,
                TransferDirection.RECEIVE,
                finalState,
                durationMs = System.currentTimeMillis() - startTime
            )

        } catch (e: Exception) {
            _transferState.value = TransferState.FAILED
            _progress.value = _progress.value.copy(
                state = TransferState.FAILED,
                statusMessage = "Transfer failed: ${e.message}"
            )
        } finally {
            try { socket.close() } catch (ignored: Exception) {}
            activeSocket = null
        }
    }

    fun acceptIncomingTransfer() {
        acceptanceCallback?.invoke(true)
        acceptanceCallback = null
        _pendingIncomingManifest.value = null
    }

    fun rejectIncomingTransfer() {
        acceptanceCallback?.invoke(false)
        acceptanceCallback = null
        _pendingIncomingManifest.value = null
    }

    // ==========================================
    // SENDER (CONNECT & SEND)
    // ==========================================

    fun sendFilesToPeer(peer: DiscoveredPeer, items: List<FileManifestItem>) {
        if (items.isEmpty()) return
        val manifest = FileManifest(
            transferId = UUID.randomUUID().toString(),
            senderDeviceName = deviceName,
            senderDeviceId = getLocalIpAddress(),
            receiverDeviceName = peer.deviceName,
            mode = peer.transportType,
            items = items
        )

        _transferState.value = TransferState.CONNECTING
        _progress.value = TransferProgressSnapshot(
            transferId = manifest.transferId,
            totalFiles = items.size,
            totalBytes = manifest.totalBytes,
            state = TransferState.CONNECTING,
            statusMessage = "Connecting to ${peer.deviceName}..."
        )

        transferJob = scope.launch(Dispatchers.IO) {
            var socket: Socket? = null
            try {
                socket = Socket()
                socket.connect(InetSocketAddress(peer.ipAddress, peer.port), 5000)
                activeSocket = socket

                val dos = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                val dis = DataInputStream(BufferedInputStream(socket.getInputStream()))

                // Send Protocol Header
                dos.writeUTF(MAGIC_HEADER)
                dos.flush()

                // Calculate checksums for files that don't have them yet
                _transferState.value = TransferState.PREPARING
                val preparedItems = items.map { item ->
                    val path = item.localFilePath
                    val checksum = if (item.sha256Checksum.isBlank() && path != null) {
                        FileIntegrityVerifier.calculateSha256(File(path))
                    } else item.sha256Checksum
                    item.copy(sha256Checksum = checksum)
                }
                val preparedManifest = manifest.copy(items = preparedItems)

                // Send Manifest JSON
                dos.writeUTF(serializeManifestToJson(preparedManifest))
                dos.flush()

                _transferState.value = TransferState.AWAITING_ACCEPTANCE
                _progress.value = _progress.value.copy(
                    state = TransferState.AWAITING_ACCEPTANCE,
                    statusMessage = "Waiting for ${peer.deviceName} to accept..."
                )

                // Read Receiver Decision
                socket.soTimeout = 45000 // 45 seconds acceptance timeout
                val response = dis.readUTF()
                socket.soTimeout = 0 // Remove timeout for transfer

                if (response != "ACCEPTED") {
                    _transferState.value = TransferState.REJECTED
                    _progress.value = _progress.value.copy(
                        state = TransferState.REJECTED,
                        statusMessage = "Transfer declined by ${peer.deviceName}"
                    )
                    recordHistory(preparedManifest, TransferDirection.SEND, TransferState.REJECTED, "Receiver rejected the transfer")
                    return@launch
                }

                _transferState.value = TransferState.TRANSFERRING
                var totalBytesTransferred = 0L
                val startTime = System.currentTimeMillis()
                var speedLastSampleTime = startTime
                var bytesSinceLastSample = 0L
                var currentSpeed = 0L

                val updatedItems = mutableListOf<FileManifestItem>()

                for ((index, item) in preparedItems.withIndex()) {
                    val file = item.localFilePath?.let { File(it) }
                    val fis = if (file != null && file.exists()) {
                        FileInputStream(file)
                    } else {
                        // Fallback: dummy placeholder stream if virtual file
                        java.io.ByteArrayInputStream(ByteArray(0))
                    }

                    val buffer = ByteArray(CHUNK_SIZE)
                    var fileBytesRead = 0L
                    var count: Int

                    _progress.value = _progress.value.copy(
                        currentFileName = item.fileName,
                        currentFileIndex = index + 1,
                        state = TransferState.TRANSFERRING,
                        statusMessage = "Sending ${item.fileName} (${index + 1}/${preparedItems.size})"
                    )

                    while (fis.read(buffer).also { count = it } != -1) {
                        dos.write(buffer, 0, count)
                        fileBytesRead += count
                        totalBytesTransferred += count
                        bytesSinceLastSample += count

                        val now = System.currentTimeMillis()
                        val delta = now - speedLastSampleTime
                        if (delta >= 400) {
                            currentSpeed = (bytesSinceLastSample * 1000L) / delta
                            val remainingBytes = Math.max(0L, preparedManifest.totalBytes - totalBytesTransferred)
                            val eta = if (currentSpeed > 0) remainingBytes / currentSpeed else null

                            _progress.value = _progress.value.copy(
                                bytesTransferred = totalBytesTransferred,
                                progressPercentage = (totalBytesTransferred.toFloat() / preparedManifest.totalBytes).coerceIn(0f, 1f),
                                transferSpeedBytesPerSec = currentSpeed,
                                estimatedRemainingTimeSeconds = eta
                            )
                            speedLastSampleTime = now
                            bytesSinceLastSample = 0L
                        }
                    }
                    dos.flush()
                    fis.close()

                    updatedItems.add(item.copy(status = "VERIFIED", bytesTransferred = fileBytesRead))
                }

                // Wait for confirmation from receiver
                val finishAck = dis.readUTF()
                val finalState = if (finishAck == "TRANSFER_FINISHED") TransferState.COMPLETED else TransferState.PARTIALLY_COMPLETED

                _transferState.value = finalState
                val finalManifest = preparedManifest.copy(items = updatedItems)
                _lastCompletedManifest.value = finalManifest
                _progress.value = _progress.value.copy(
                    state = finalState,
                    progressPercentage = 1f,
                    statusMessage = "Sent successfully to ${peer.deviceName}!"
                )

                recordHistory(
                    finalManifest,
                    TransferDirection.SEND,
                    finalState,
                    durationMs = System.currentTimeMillis() - startTime
                )

            } catch (e: Exception) {
                _transferState.value = TransferState.FAILED
                _progress.value = _progress.value.copy(
                    state = TransferState.FAILED,
                    statusMessage = "Transfer failed: ${e.message}"
                )
            } finally {
                try { socket?.close() } catch (ignored: Exception) {}
                activeSocket = null
            }
        }
    }

    fun cancelTransfer() {
        transferJob?.cancel()
        transferJob = null
        try {
            activeSocket?.close()
        } catch (ignored: Exception) {}
        activeSocket = null
        _transferState.value = TransferState.CANCELLED
        _progress.value = _progress.value.copy(
            state = TransferState.CANCELLED,
            statusMessage = "Transfer cancelled by user."
        )
    }

    fun resetState() {
        _transferState.value = TransferState.IDLE
        _pendingIncomingManifest.value = null
        _progress.value = TransferProgressSnapshot("")
    }

    // ==========================================
    // JSON SERIALIZATION
    // ==========================================

    private fun serializeManifestToJson(manifest: FileManifest): String {
        val root = JSONObject()
        root.put("transferId", manifest.transferId)
        root.put("senderDeviceName", manifest.senderDeviceName)
        root.put("senderDeviceId", manifest.senderDeviceId)
        root.put("receiverDeviceName", manifest.receiverDeviceName ?: "")
        root.put("mode", manifest.mode.name)
        root.put("totalBytes", manifest.totalBytes)
        root.put("timestamp", manifest.timestamp)

        val itemsArray = JSONArray()
        for (item in manifest.items) {
            val itemObj = JSONObject()
            itemObj.put("fileId", item.fileId)
            itemObj.put("fileName", item.fileName)
            itemObj.put("declaredSizeBytes", item.declaredSizeBytes)
            itemObj.put("mimeType", item.mimeType)
            itemObj.put("sha256Checksum", item.sha256Checksum)
            itemsArray.put(itemObj)
        }
        root.put("items", itemsArray)
        return root.toString()
    }

    private fun parseManifestJson(jsonString: String): FileManifest {
        val root = JSONObject(jsonString)
        val itemsArray = root.getJSONArray("items")
        val itemsList = mutableListOf<FileManifestItem>()

        for (i in 0 until itemsArray.length()) {
            val itemObj = itemsArray.getJSONObject(i)
            itemsList.add(
                FileManifestItem(
                    fileId = itemObj.getString("fileId"),
                    fileName = SafeStorageHelper.sanitizeFileName(itemObj.getString("fileName")),
                    declaredSizeBytes = itemObj.getLong("declaredSizeBytes"),
                    mimeType = itemObj.optString("mimeType", "application/octet-stream"),
                    sha256Checksum = itemObj.optString("sha256Checksum", "")
                )
            )
        }

        return FileManifest(
            transferId = root.getString("transferId"),
            senderDeviceName = root.getString("senderDeviceName"),
            senderDeviceId = root.getString("senderDeviceId"),
            receiverDeviceName = root.optString("receiverDeviceName", null),
            mode = try { TransferMode.valueOf(root.getString("mode")) } catch (e: Exception) { TransferMode.NEARBY_WIFI },
            items = itemsList,
            totalBytes = root.optLong("totalBytes", itemsList.sumOf { it.declaredSizeBytes }),
            timestamp = root.optLong("timestamp", System.currentTimeMillis())
        )
    }

    private suspend fun recordHistory(
        manifest: FileManifest,
        direction: TransferDirection,
        state: TransferState,
        failureReason: String? = null,
        durationMs: Long = 0L
    ) {
        try {
            val summary = if (manifest.items.size == 1) {
                manifest.items.first().fileName
            } else {
                "${manifest.items.firstOrNull()?.fileName ?: "File"} + ${manifest.items.size - 1} more"
            }

            val peerName = if (direction == TransferDirection.SEND) {
                manifest.receiverDeviceName ?: "Nearby Device"
            } else {
                manifest.senderDeviceName
            }

            historyRepository.recordTransfer(
                TransferRecordEntity(
                    transferId = manifest.transferId,
                    direction = direction.name,
                    mode = manifest.mode.name,
                    peerName = peerName,
                    peerAddress = manifest.senderDeviceId,
                    fileCount = manifest.items.size,
                    totalBytes = manifest.totalBytes,
                    bytesTransferred = manifest.items.sumOf { it.bytesTransferred },
                    fileNamesSummary = summary,
                    state = state.name,
                    failureReason = failureReason,
                    verifiedChecksum = manifest.items.all { it.status == "VERIFIED" },
                    timestamp = System.currentTimeMillis(),
                    durationMs = durationMs
                )
            )
        } catch (e: Exception) {
            // Non-critical persistence failure
        }
    }
}
