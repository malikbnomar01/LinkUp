package com.example.share.engine

import android.content.Context
import android.net.Network
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import com.example.data.local.FileConflictAction
import com.example.data.local.LinkupStorageManager
import com.example.data.local.TransferHistoryRepository
import com.example.data.local.TransferRecordEntity
import com.example.share.QrPairingHelper
import com.example.share.model.ConnectionMethod
import com.example.share.model.ConnectionStatus
import com.example.share.model.DiscoveredPeer
import com.example.share.model.FileConflictPrompt
import com.example.share.model.FileManifest
import com.example.share.model.FileManifestItem
import com.example.share.model.FileTransferItemProgress
import com.example.share.model.HotspotCredentials
import com.example.share.model.ShareFormatters
import com.example.share.model.TransferDirection
import com.example.share.model.TransferMode
import com.example.share.model.TransferProgressSnapshot
import com.example.share.model.TransferSavedFileRecord
import com.example.share.model.TransferState
import com.example.share.service.LinkUpShareTransferService
import com.example.share.service.TransferServiceBridge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * LinkUp Share V2 Offline High-Speed Transfer Engine.
 *
 * Capabilities:
 * - Encrypted AES-256-GCM framing with HKDF-SHA256 session key + mutual HMAC handshake
 * - Expiring session credentials (QR / PIN / sessionId / keyFingerprint)
 * - Real LAN discovery: NSD (_linkupshare._tcp.) + UDP multicast/broadcast beacon + TCP /24 probe + Wi-Fi Direct
 * - Real Android Wi-Fi / LocalOnlyHotspot / WifiNetworkSpecifier management via ShareNetworkController
 * - Chunked buffered streaming (1 MB verified wire chunks, 64-bit Long sizes, zero RAM buffering, >4 GB safe)
 * - Streaming SHA-256 (computes full-file hash in a single pass while sending — instant transfer start)
 * - Persistent chunk-level pause, resume & interrupted-transfer recovery (never restarts multi-GB files from 0)
 * - Receiver explicit approval with per-file selection/deselection & 64-bit storage space check
 * - Nested folder relativePath preservation with strict traversal protection
 * - Interactive duplicate conflict resolution (Rename / Replace / Skip)
 * - Background foreground-service integration (Pause / Resume / Cancel notification controls)
 */
class NearbyTransferEngine(
    context: Context,
    private val historyRepository: TransferHistoryRepository,
    private val scope: CoroutineScope
) {
    private val appContext = context.applicationContext
    val networkController = ShareNetworkController(appContext)
    val checkpointStore = ShareCheckpointStore(appContext)

    private val nsdManager: NsdManager? = try {
        appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    } catch (_: Exception) {
        null
    }
    private val wifiManager: WifiManager? = try {
        appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    } catch (_: Exception) {
        null
    }

    private var fileRepository: com.example.data.local.FileManagerRepository? = null

    fun setFileRepository(repo: com.example.data.local.FileManagerRepository) {
        this.fileRepository = repo
    }

    companion object {
        private const val TAG = "NearbyTransferEngine"
        const val SERVICE_TYPE = "_linkupshare._tcp."
        const val DEFAULT_PORT = 8989
        const val DISCOVERY_UDP_PORT = 45899
        const val MAGIC_HEADER_V2 = "LINKUP_SHARE_V2"
        const val WIRE_CHUNK_BYTES = 512 * 1024 // 512 KB verified chunk frames for crisp speed/resume & low RAM
        const val MAX_CHUNK_RETRIES = 4
        const val CHECKPOINT_INTERVAL_CHUNKS = 4 // ~2 MB per disk sync during active streaming
        const val CHECKPOINT_INTERVAL_MS = 1_500L
        const val PROGRESS_EMIT_INTERVAL_MS = 120L
        const val SOCKET_TIMEOUT_MS = 25_000
        const val ACCEPT_TIMEOUT_MS = 90_000
        const val CONNECT_TIMEOUT_MS = 5_000
        const val PROBE_TIMEOUT_MS = 320

        // Encrypted frame types
        private const val FRAME_PAIR_REQUEST: Byte = 0x01
        private const val FRAME_PAIR_RESPONSE: Byte = 0x02
        private const val FRAME_MANIFEST: Byte = 0x10
        private const val FRAME_ACCEPT_LIST: Byte = 0x11
        private const val FRAME_FILE_START: Byte = 0x20
        private const val FRAME_FILE_CHUNK: Byte = 0x21
        private const val FRAME_CHUNK_ACK: Byte = 0x22
        private const val FRAME_FILE_END: Byte = 0x23
        private const val FRAME_FILE_RESULT: Byte = 0x24
        private const val FRAME_PAUSE: Byte = 0x30
        private const val FRAME_CANCEL: Byte = 0x31
        private const val FRAME_TRANSFER_DONE: Byte = 0x40

        // Direction nonce tags (distinct so sender & receiver can never reuse a GCM nonce)
        private const val DIR_SENDER_TO_RECEIVER = 0x534E4432 // "SND2"
        private const val DIR_RECEIVER_TO_SENDER = 0x52435632 // "RCV2"

        private const val BEACON_PREFIX = "LINKUP_BEACON|"
    }

    var deviceName: String = Build.MODEL?.ifBlank { "LinkUp Device" } ?: "LinkUp Device"
        private set

    fun updateDeviceName(newName: String) {
        if (newName.isNotBlank()) {
            deviceName = newName.trim()
        }
    }

    val deviceId: String = "linkup_${UUID.randomUUID().toString().take(8)}"

    /**
     * When true, receivers enforce strict PIN/token match against the current session credentials.
     * Defaults to true for security; legacy same-Wi-Fi unauthenticated peers are rejected when mismatching.
     */
    @Volatile
    var enforceSessionPinValidation: Boolean = true

    // Core UI StateFlows
    private val _transferState = MutableStateFlow(TransferState.IDLE)
    val transferState: StateFlow<TransferState> = _transferState.asStateFlow()

    private val _connectionStatus = MutableStateFlow(ConnectionStatus.IDLE)
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private val _connectionMessage = MutableStateFlow("")
    val connectionMessage: StateFlow<String> = _connectionMessage.asStateFlow()

    private val _connectionMethod = MutableStateFlow(ConnectionMethod.SAME_WIFI)
    val connectionMethod: StateFlow<ConnectionMethod> = _connectionMethod.asStateFlow()

    private val _discoveredPeers = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    val discoveredPeers: StateFlow<List<DiscoveredPeer>> = _discoveredPeers.asStateFlow()

    private val _connectedPeer = MutableStateFlow<DiscoveredPeer?>(null)
    val connectedPeer: StateFlow<DiscoveredPeer?> = _connectedPeer.asStateFlow()

    private val _progress = MutableStateFlow(TransferProgressSnapshot(transferId = ""))
    val progress: StateFlow<TransferProgressSnapshot> = _progress.asStateFlow()

    private val _pendingIncomingManifest = MutableStateFlow<FileManifest?>(null)
    val pendingIncomingManifest: StateFlow<FileManifest?> = _pendingIncomingManifest.asStateFlow()

    private val _incomingStorageAvailableBytes = MutableStateFlow(-1L)
    val incomingStorageAvailableBytes: StateFlow<Long> = _incomingStorageAvailableBytes.asStateFlow()

    private val _incomingStorageInsufficient = MutableStateFlow(false)
    val incomingStorageInsufficient: StateFlow<Boolean> = _incomingStorageInsufficient.asStateFlow()

    private val _pendingFileConflict = MutableStateFlow<FileConflictPrompt?>(null)
    val pendingFileConflict: StateFlow<FileConflictPrompt?> = _pendingFileConflict.asStateFlow()

    private val _sessionPin = MutableStateFlow(LinkUpShareCrypto.generateSessionPin())
    val sessionPin: StateFlow<String> = _sessionPin.asStateFlow()

    private val _sessionId = MutableStateFlow(LinkUpShareCrypto.generateSessionId())
    val sessionId: StateFlow<String> = _sessionId.asStateFlow()

    private val _sessionExpiresAtMs = MutableStateFlow(System.currentTimeMillis() + QrPairingHelper.DEFAULT_SESSION_TTL_MS)
    val sessionExpiresAtMs: StateFlow<Long> = _sessionExpiresAtMs.asStateFlow()

    private val _boundPort = MutableStateFlow(DEFAULT_PORT)
    val boundPort: StateFlow<Int> = _boundPort.asStateFlow()

    private val _localIp = MutableStateFlow(networkController.getLocalIpv4Address())
    val localIp: StateFlow<String> = _localIp.asStateFlow()

    private val _isAdvertising = MutableStateFlow(false)
    val isAdvertising: StateFlow<Boolean> = _isAdvertising.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val _discoveryStatusMessage = MutableStateFlow("")
    val discoveryStatusMessage: StateFlow<String> = _discoveryStatusMessage.asStateFlow()

    private val _lastCompletedManifest = MutableStateFlow<FileManifest?>(null)
    val lastCompletedManifest: StateFlow<FileManifest?> = _lastCompletedManifest.asStateFlow()

    private val _lastTransferResults = MutableStateFlow<List<FileManifestItem>>(emptyList())
    val lastTransferResults: StateFlow<List<FileManifestItem>> = _lastTransferResults.asStateFlow()

    private val _savedFilesByTransferId = MutableStateFlow<Map<String, TransferSavedFileRecord>>(checkpointStore.getAllSavedFiles())
    val savedFilesByTransferId: StateFlow<Map<String, TransferSavedFileRecord>> = _savedFilesByTransferId.asStateFlow()

    private val _resumableTransfer = MutableStateFlow<TransferResumeRecord?>(checkpointStore.getLatestResumable("SEND"))
    val resumableTransfer: StateFlow<TransferResumeRecord?> = _resumableTransfer.asStateFlow()

    // Internal networking & concurrency state
    private val peerMap = ConcurrentHashMap<String, DiscoveredPeer>()
    private var serverSocket: ServerSocket? = null
    private var activeClientSocket: Socket? = null
    private var serverJob: Job? = null
    private var discoveryJob: Job? = null
    private var udpListenerJob: Job? = null
    private var udpBroadcasterJob: Job? = null
    private var subnetProbeJob: Job? = null
    private var activeTransferJob: Job? = null
    private var nsdRegistrationListener: NsdManager.RegistrationListener? = null
    private var nsdDiscoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var udpListenerSocket: DatagramSocket? = null
    private var discoveryTimeoutJob: Job? = null

    private val isCancelled = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)
    private val resumeSignal = CompletableDeferred<Unit>().apply { complete(Unit) }
    private var pauseGate: CompletableDeferred<Unit>? = null

    private var lastSentPeer: DiscoveredPeer? = null
    private var lastSentItems: List<FileManifestItem> = emptyList()
    private var lastSentTransferId: String = ""

    private var incomingApprovalDeferred: CompletableDeferred<List<String>?>? = null
    private var incomingConflictDeferred: CompletableDeferred<FileConflictAction>? = null
    private var applyConflictActionToAll: FileConflictAction? = null

    private var lastProgressNotificationMs = 0L

    init {
        TransferServiceBridge.onPauseRequested = { pauseTransfer() }
        TransferServiceBridge.onResumeRequested = { resumeTransfer() }
        TransferServiceBridge.onCancelRequested = { cancelTransfer() }
    }

    fun isSessionExpired(nowMs: Long = System.currentTimeMillis()): Boolean {
        return _sessionExpiresAtMs.value > 0L && nowMs > _sessionExpiresAtMs.value
    }

    /**
     * Regenerates a fresh temporary expiring QR session token & PIN.
     */
    fun regenerateSessionCredentials(ttlMs: Long = QrPairingHelper.DEFAULT_SESSION_TTL_MS) {
        _sessionPin.value = LinkUpShareCrypto.generateSessionPin()
        _sessionId.value = LinkUpShareCrypto.generateSessionId()
        _sessionExpiresAtMs.value = System.currentTimeMillis() + ttlMs
        _localIp.value = networkController.getLocalIpv4Address(
            preferHotspot = networkController.activeHotspot.value != null
        )
    }

    fun buildCurrentPairingUri(method: ConnectionMethod = ConnectionMethod.QR_CODE): String {
        val hotspot = networkController.activeHotspot.value
        val ip = networkController.getLocalIpv4Address(preferHotspot = hotspot != null)
        _localIp.value = ip
        val fingerprint = LinkUpShareCrypto.computeFingerprint(_sessionPin.value, _sessionId.value)
        return QrPairingHelper.buildPairingUri(
            ipAddress = ip,
            port = _boundPort.value,
            deviceName = deviceName,
            sessionPin = _sessionPin.value,
            sessionId = _sessionId.value,
            expiresAtEpochMs = _sessionExpiresAtMs.value,
            hotspotSsid = hotspot?.ssid.orEmpty(),
            hotspotPassphrase = hotspot?.passphrase.orEmpty(),
            method = if (hotspot != null) ConnectionMethod.HOTSPOT else method,
            keyFingerprint = fingerprint
        )
    }

    fun getLocalIpAddress(): String {
        val ip = networkController.getLocalIpv4Address(
            preferHotspot = networkController.activeHotspot.value != null
        )
        _localIp.value = ip
        return ip
    }

    fun isLocalNetworkConnected(): Boolean {
        val ip = networkController.getLocalIpv4Address(
            preferHotspot = networkController.activeHotspot.value != null
        )
        return (ip != "127.0.0.1" && ip.isNotBlank()) || networkController.activeHotspot.value != null
    }

    fun addManualPeer(
        ipAddress: String,
        name: String = "Receiving Device",
        port: Int = DEFAULT_PORT,
        sessionPin: String = ""
    ) {
        val cleanIp = ipAddress.trim()
        if (cleanIp.isBlank()) return
        val peer = DiscoveredPeer(
            deviceId = "$cleanIp:$port",
            deviceName = name.ifBlank { "Device ($cleanIp)" },
            ipAddress = cleanIp,
            port = port,
            transportType = TransferMode.NEARBY_WIFI,
            connectionMethod = ConnectionMethod.SAME_WIFI,
            pinRequired = sessionPin.isNotBlank(),
            sessionPin = sessionPin
        )
        registerDiscoveredPeer(peer)
    }

    fun setConnectionMethod(method: ConnectionMethod) {
        _connectionMethod.value = method
    }

    // --- Hotspot & Wi-Fi Convenience Wrappers ---

    fun startHotspotHost(onStarted: (HotspotCredentials) -> Unit = {}, onFailed: (String) -> Unit = {}) {
        _connectionStatus.value = ConnectionStatus.ACTIVATING_HOTSPOT
        _connectionMessage.value = "Starting local mobile hotspot…"
        networkController.startLocalOnlyHotspot(
            onStarted = { creds ->
                _connectionMethod.value = ConnectionMethod.HOTSPOT
                _localIp.value = networkController.getLocalIpv4Address(preferHotspot = true)
                _connectionStatus.value = ConnectionStatus.WAITING_FOR_RECEIVER
                _connectionMessage.value = "Hotspot \"${creds.ssid}\" active. Show QR code to connect."
                onStarted(creds)
            },
            onFailed = { error ->
                _connectionStatus.value = ConnectionStatus.CONNECTION_INTERRUPTED
                _connectionMessage.value = error
                onFailed(error)
            }
        )
    }

    fun stopHotspotHost() {
        networkController.stopLocalOnlyHotspot()
        _localIp.value = networkController.getLocalIpv4Address(preferHotspot = false)
    }

    /**
     * Explicit pairing handshake prior to sending files so UI can display
     * "CONNECTED SUCCESSFULLY" and enable "CONTINUE TO SEND".
     */
    fun pairWithPeer(
        peer: DiscoveredPeer,
        onResult: (Result<DiscoveredPeer>) -> Unit = {}
    ) {
        if (peer.isExpired) {
            val err = IllegalStateException("This QR pairing session has expired. Ask the receiver to refresh their QR code.")
            _connectionStatus.value = ConnectionStatus.CONNECTION_INTERRUPTED
            _connectionMessage.value = err.message.orEmpty()
            onResult(Result.failure(err))
            return
        }
        _connectionStatus.value = ConnectionStatus.CONNECTING
        _connectionMessage.value = "Connecting to ${peer.deviceName}…"
        _connectionMethod.value = peer.connectionMethod

        scope.launch(Dispatchers.IO) {
            // If hotspot credentials exist, join hotspot first on Android 10+
            if (peer.hotspotSsid.isNotBlank() && peer.hotspotPassword.isNotBlank() &&
                networkController.boundNetwork.value == null &&
                peer.ipAddress != "127.0.0.1"
            ) {
                val joinDeferred = CompletableDeferred<Result<Network>>()
                withContext(Dispatchers.Main) {
                    _connectionStatus.value = ConnectionStatus.PREPARING_CONNECTION
                    _connectionMessage.value = "Joining hotspot \"${peer.hotspotSsid}\"…"
                    networkController.connectToHotspot(
                        ssid = peer.hotspotSsid,
                        passphrase = peer.hotspotPassword,
                        onConnected = { net -> joinDeferred.complete(Result.success(net)) },
                        onFailed = { err -> joinDeferred.complete(Result.failure(IOException(err))) }
                    )
                }
                val joinRes = joinDeferred.await()
                if (joinRes.isFailure) {
                    val ex = joinRes.exceptionOrNull() ?: IOException("Failed to join hotspot")
                    _connectionStatus.value = ConnectionStatus.CONNECTION_INTERRUPTED
                    _connectionMessage.value = ex.message.orEmpty()
                    withContext(Dispatchers.Main) { onResult(Result.failure(ex)) }
                    return@launch
                }
                _connectionStatus.value = ConnectionStatus.CONNECTING
                _connectionMessage.value = "Connected to hotspot. Pairing with ${peer.deviceName}…"
            }

            // If Wi-Fi Direct peer without IP yet, initiate P2P connection
            val targetIp = if (peer.isWifiDirect && peer.ipAddress.isBlank()) {
                val p2pIp = CompletableDeferred<Result<String>>()
                withContext(Dispatchers.Main) {
                    networkController.connectWifiDirectPeer(
                        deviceAddress = peer.wifiDirectDeviceAddress,
                        onConnectedIp = { ip -> p2pIp.complete(Result.success(ip)) },
                        onFailed = { err -> p2pIp.complete(Result.failure(IOException(err))) }
                    )
                }
                val res = p2pIp.await()
                if (res.isFailure) {
                    val ex = res.exceptionOrNull() ?: IOException("Wi-Fi Direct connection failed")
                    _connectionStatus.value = ConnectionStatus.CONNECTION_INTERRUPTED
                    _connectionMessage.value = ex.message.orEmpty()
                    withContext(Dispatchers.Main) { onResult(Result.failure(ex)) }
                    return@launch
                }
                res.getOrThrow()
            } else peer.ipAddress

            var socket: Socket? = null
            try {
                socket = createSocketForPeer(targetIp, peer.port, CONNECT_TIMEOUT_MS)
                val dis = DataInputStream(BufferedInputStream(socket.getInputStream()))
                val dos = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

                val channel = performClientHandshake(dos, dis, peer.sessionPin, "PAIR")
                val pairReq = JSONObject().apply {
                    put("deviceName", deviceName)
                    put("deviceId", deviceId)
                    put("sessionId", peer.sessionId)
                }
                channel.writeEncryptedUtf8Frame(dos, FRAME_PAIR_REQUEST, pairReq.toString())

                val (respType, respBody) = channel.readEncryptedFrame(dis)
                if (respType != FRAME_PAIR_RESPONSE) {
                    throw IOException("Unexpected pairing response from peer.")
                }
                val respJson = JSONObject(String(respBody, Charsets.UTF_8))
                if (!respJson.optBoolean("accepted", false)) {
                    throw IOException(respJson.optString("reason", "Pairing rejected by receiver."))
                }
                val confirmedPeer = peer.copy(
                    ipAddress = targetIp,
                    deviceName = respJson.optString("deviceName", peer.deviceName).ifBlank { peer.deviceName }
                )
                _connectedPeer.value = confirmedPeer
                _connectionStatus.value = ConnectionStatus.CONNECTED_SUCCESSFULLY
                _connectionMessage.value = "Connected to ${confirmedPeer.deviceName}"
                withContext(Dispatchers.Main) { onResult(Result.success(confirmedPeer)) }
            } catch (e: Exception) {
                _connectionStatus.value = ConnectionStatus.CONNECTION_INTERRUPTED
                _connectionMessage.value = e.message ?: "Unable to connect to ${peer.deviceName}."
                withContext(Dispatchers.Main) { onResult(Result.failure(e)) }
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    fun disconnectPeer() {
        _connectedPeer.value = null
        _connectionStatus.value = ConnectionStatus.IDLE
        _connectionMessage.value = ""
        networkController.releaseBoundHotspotNetwork()
    }

    // --- Discovery (NSD + UDP Beacon + TCP Subnet Probe + Wi-Fi Direct) ---

    fun startDiscovery(method: ConnectionMethod = _connectionMethod.value) {
        stopDiscovery()
        _connectionMethod.value = method
        peerMap.clear()
        _discoveredPeers.value = emptyList()
        _localIp.value = networkController.getLocalIpv4Address(
            preferHotspot = networkController.activeHotspot.value != null
        )

        val wifiOn = networkController.refreshWifiState()
        _isDiscovering.value = true
        _transferState.value = TransferState.DISCOVERING
        _connectionStatus.value = if (!wifiOn) ConnectionStatus.ENABLING_WIFI else ConnectionStatus.SEARCHING_FOR_DEVICES
        _discoveryStatusMessage.value = if (!wifiOn) {
            "Wi-Fi is turned off. Enable Wi-Fi or scan a QR code to connect."
        } else {
            "Scanning local network and nearby devices…"
        }

        networkController.startNetworkMonitoring(
            onAvailable = {
                _localIp.value = networkController.getLocalIpv4Address()
                if (_isDiscovering.value && _connectionStatus.value == ConnectionStatus.ENABLING_WIFI) {
                    _connectionStatus.value = ConnectionStatus.SEARCHING_FOR_DEVICES
                    _discoveryStatusMessage.value = "Wi-Fi ready. Searching for LinkUp devices…"
                }
            },
            onLost = {
                if (_transferState.value == TransferState.TRANSFERRING) {
                    handleConnectionInterruption("Wi-Fi network connection was lost.")
                }
            }
        )

        acquireMulticastLock()
        startNsdDiscovery()
        startUdpDiscoveryListener()
        if (method == ConnectionMethod.NEARBY_DEVICES || method == ConnectionMethod.SAME_WIFI) {
            networkController.startWifiDirectDiscovery()
        }

        // Mirror Wi-Fi Direct peers into unified peer list
        discoveryJob = scope.launch(Dispatchers.IO) {
            networkController.wifiDirectPeers.collect { p2pPeers ->
                p2pPeers.forEach { p ->
                    peerMap[p.deviceId] = p
                }
                if (p2pPeers.isNotEmpty() && _connectionStatus.value == ConnectionStatus.SEARCHING_FOR_DEVICES) {
                    _connectionStatus.value = ConnectionStatus.DEVICE_DETECTED
                }
                _discoveredPeers.value = peerMap.values.sortedByDescending { it.lastSeenTimestamp }
            }
        }

        startSubnetTcpProbe()

        discoveryTimeoutJob = scope.launch {
            delay(35_000L)
            if (_isDiscovering.value && _discoveredPeers.value.isEmpty()) {
                _discoveryStatusMessage.value =
                    "No devices found yet. Ensure the receiver opened Receive on the same Wi-Fi, or scan its QR code."
            }
        }
    }

    fun stopDiscovery() {
        _isDiscovering.value = false
        discoveryTimeoutJob?.cancel()
        discoveryTimeoutJob = null
        discoveryJob?.cancel()
        discoveryJob = null
        udpListenerJob?.cancel()
        udpListenerJob = null
        subnetProbeJob?.cancel()
        subnetProbeJob = null
        runCatching { udpListenerSocket?.close() }
        udpListenerSocket = null
        networkController.stopWifiDirectDiscovery()

        nsdDiscoveryListener?.let { listener ->
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
            nsdDiscoveryListener = null
        }
        releaseMulticastLock()
        if (_transferState.value == TransferState.DISCOVERING) {
            _transferState.value = TransferState.IDLE
        }
    }

    private fun startNsdDiscovery() {
        val manager = nsdManager ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                Log.d(TAG, "NSD Discovery started: $regType")
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                if (service.serviceType.contains("linkupshare")) {
                    if (service.serviceName.contains(deviceName) && service.serviceName.contains(deviceId.take(4))) {
                        return
                    }
                    runCatching {
                        manager.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                                @Suppress("DEPRECATION")
                                val hostAddr = serviceInfo.host?.hostAddress ?: return
                                if (hostAddr == _localIp.value) return
                                val pinHint = runCatching {
                                    serviceInfo.attributes["pin"]?.let { String(it, Charsets.UTF_8) }.orEmpty()
                                }.getOrDefault("")
                                val sidHint = runCatching {
                                    serviceInfo.attributes["sid"]?.let { String(it, Charsets.UTF_8) }.orEmpty()
                                }.getOrDefault("")
                                registerDiscoveredPeer(
                                    DiscoveredPeer(
                                        deviceId = "$hostAddr:${serviceInfo.port}",
                                        deviceName = serviceInfo.serviceName
                                            .removePrefix("LinkUp_")
                                            .substringBeforeLast("_")
                                            .ifBlank { "LinkUp Device" },
                                        ipAddress = hostAddr,
                                        port = serviceInfo.port,
                                        transportType = TransferMode.NEARBY_WIFI,
                                        connectionMethod = ConnectionMethod.SAME_WIFI,
                                        sessionPin = pinHint,
                                        sessionId = sidHint,
                                        pinRequired = true
                                    )
                                )
                            }
                        })
                    }
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "NSD start failed ($errorCode); UDP & TCP subnet scan remain active.")
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        nsdDiscoveryListener = listener
        runCatching { manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun startUdpDiscoveryListener() {
        udpListenerJob = scope.launch(Dispatchers.IO) {
            try {
                val socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(DISCOVERY_UDP_PORT))
                    soTimeout = 2000
                }
                udpListenerSocket = socket
                val buf = ByteArray(1024)
                while (isActive && _isDiscovering.value) {
                    try {
                        val packet = DatagramPacket(buf, buf.size)
                        socket.receive(packet)
                        val msg = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        if (msg.startsWith(BEACON_PREFIX)) {
                            val parts = msg.removePrefix(BEACON_PREFIX).split("|")
                            if (parts.size >= 3) {
                                val remoteName = parts[0].ifBlank { "LinkUp Device" }
                                val remotePort = parts[1].toIntOrNull() ?: DEFAULT_PORT
                                val remoteId = parts[2]
                                val remotePin = parts.getOrNull(3).orEmpty()
                                val remoteSid = parts.getOrNull(4).orEmpty()
                                if (remoteId != deviceId) {
                                    val ip = packet.address.hostAddress ?: continue
                                    registerDiscoveredPeer(
                                        DiscoveredPeer(
                                            deviceId = "$ip:$remotePort",
                                            deviceName = remoteName,
                                            ipAddress = ip,
                                            port = remotePort,
                                            transportType = TransferMode.NEARBY_WIFI,
                                            connectionMethod = ConnectionMethod.SAME_WIFI,
                                            sessionPin = remotePin,
                                            sessionId = remoteSid,
                                            pinRequired = true
                                        )
                                    )
                                }
                            }
                        }
                    } catch (_: java.net.SocketTimeoutException) {
                        // Loop and check isActive
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "UDP listener unavailable: ${e.message}")
            } finally {
                runCatching { udpListenerSocket?.close() }
                udpListenerSocket = null
            }
        }
    }

    private fun startSubnetTcpProbe() {
        subnetProbeJob = scope.launch(Dispatchers.IO) {
            val myIp = networkController.getLocalIpv4Address(preferHotspot = false)
            _localIp.value = myIp
            if (myIp == "127.0.0.1" || !myIp.contains(".")) return@launch
            val prefix = myIp.substringBeforeLast(".")
            val semaphore = Semaphore(24)
            coroutineScope {
                val jobs = (1..254).map { octet ->
                    val candidate = "$prefix.$octet"
                    if (candidate == myIp) null
                    else async {
                        if (!isActive || !_isDiscovering.value) return@async
                        semaphore.withPermit {
                            probePeerOverTcp(candidate, DEFAULT_PORT)
                        }
                    }
                }.filterNotNull()
                jobs.awaitAll()
            }
        }
    }

    private fun probePeerOverTcp(ip: String, port: Int) {
        var socket: Socket? = null
        try {
            socket = Socket()
            socket.connect(InetSocketAddress(ip, port), PROBE_TIMEOUT_MS)
            socket.soTimeout = 1000
            val dos = DataOutputStream(socket.getOutputStream())
            val dis = DataInputStream(socket.getInputStream())
            dos.writeUTF(MAGIC_HEADER_V2)
            val emptySalt = ByteArray(16)
            val emptyChal = ByteArray(32)
            dos.write(emptySalt)
            dos.write(emptyChal)
            dos.writeUTF("PROBE")
            dos.flush()

            val tag = dis.readUTF()
            if (tag == "LINKUP_PEER") {
                val remoteName = dis.readUTF().ifBlank { "LinkUp Device" }
                val remotePort = dis.readInt()
                val remoteId = dis.readUTF()
                if (remoteId != deviceId) {
                    registerDiscoveredPeer(
                        DiscoveredPeer(
                            deviceId = "$ip:$remotePort",
                            deviceName = remoteName,
                            ipAddress = ip,
                            port = remotePort,
                            transportType = TransferMode.NEARBY_WIFI,
                            connectionMethod = ConnectionMethod.SAME_WIFI,
                            pinRequired = true
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Host unreachable / port closed — expected during LAN scan
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun registerDiscoveredPeer(peer: DiscoveredPeer) {
        peerMap[peer.deviceId] = peer
        _discoveredPeers.value = peerMap.values.sortedByDescending { it.lastSeenTimestamp }
        if (_connectionStatus.value == ConnectionStatus.SEARCHING_FOR_DEVICES) {
            _connectionStatus.value = ConnectionStatus.DEVICE_DETECTED
            _connectionMessage.value = "Found ${peer.deviceName}"
        }
        _discoveryStatusMessage.value = "${peerMap.size} device(s) detected on local network."
    }

    private fun acquireMulticastLock() {
        runCatching {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("LinkUpShareMulticastLock")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching { if (multicastLock?.isHeld == true) multicastLock?.release() }
        multicastLock = null
    }

    // --- Receiver Advertising & Incoming Server ---

    fun startAdvertising(preferredPort: Int = DEFAULT_PORT) {
        stopAdvertising()
        regenerateSessionCredentials()
        _boundPort.value = 0
        _isAdvertising.value = true
        _transferState.value = TransferState.IDLE
        _connectionStatus.value = ConnectionStatus.WAITING_FOR_RECEIVER
        _connectionMessage.value = "Ready to receive. Show QR code or wait on local Wi-Fi."

        networkController.startNetworkMonitoring(
            onAvailable = {
                _localIp.value = networkController.getLocalIpv4Address(
                    preferHotspot = networkController.activeHotspot.value != null
                )
            },
            onLost = {
                if (_transferState.value == TransferState.TRANSFERRING) {
                    handleConnectionInterruption("Network connection dropped while receiving.")
                }
            }
        )

        serverJob = scope.launch(Dispatchers.IO) {
            val socketServer = bindServerSocket(preferredPort)
            if (socketServer == null) {
                _isAdvertising.value = false
                _transferState.value = TransferState.FAILED
                _connectionStatus.value = ConnectionStatus.CONNECTION_INTERRUPTED
                _progress.value = TransferProgressSnapshot(
                    transferId = "",
                    state = TransferState.FAILED,
                    statusMessage = "Unable to open local receiver port."
                )
                return@launch
            }
            serverSocket = socketServer
            val actualPort = socketServer.localPort
            _boundPort.value = actualPort
            _localIp.value = networkController.getLocalIpv4Address(
                preferHotspot = networkController.activeHotspot.value != null
            )

            registerNsdService(actualPort)
            startUdpBeaconBroadcaster(actualPort)

            while (isActive && _isAdvertising.value) {
                val client = try {
                    socketServer.accept()
                } catch (_: Exception) {
                    break
                }
                scope.launch(Dispatchers.IO) {
                    handleIncomingClient(client)
                }
            }
        }
    }

    private fun bindServerSocket(preferredPort: Int): ServerSocket? {
        if (preferredPort == 0) {
            return runCatching { ServerSocket(0) }.getOrNull()
        }
        val candidates = listOf(preferredPort, preferredPort + 1, preferredPort + 2, 0)
        for (port in candidates) {
            try {
                return ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                }
            } catch (_: Exception) {
                continue
            }
        }
        return null
    }

    private fun registerNsdService(port: Int) {
        val manager = nsdManager ?: return
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "LinkUp_${deviceName.replace(" ", "_")}_${deviceId.takeLast(4)}"
            serviceType = SERVICE_TYPE
            setPort(port)
            runCatching {
                setAttribute("sid", _sessionId.value)
            }
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                Log.d(TAG, "NSD registered: ${info.serviceName} on port $port")
            }
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
        }
        nsdRegistrationListener = listener
        runCatching { manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun startUdpBeaconBroadcaster(port: Int) {
        udpBroadcasterJob?.cancel()
        udpBroadcasterJob = scope.launch(Dispatchers.IO) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply { broadcast = true }
                while (isActive && _isAdvertising.value) {
                    val payload = "${BEACON_PREFIX}${deviceName}|${port}|${deviceId}||${_sessionId.value}"
                    val bytes = payload.toByteArray(Charsets.UTF_8)
                    val broadcastTargets = resolveBroadcastAddresses()
                    for (addr in broadcastTargets) {
                        runCatching {
                            socket.send(DatagramPacket(bytes, bytes.size, addr, DISCOVERY_UDP_PORT))
                        }
                    }
                    delay(2000L)
                }
            } catch (_: Exception) {
                // Non-fatal
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    private fun resolveBroadcastAddresses(): List<InetAddress> {
        val targets = mutableSetOf<InetAddress>()
        runCatching { targets.add(InetAddress.getByName("255.255.255.255")) }
        runCatching {
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                for (ifa in intf.interfaceAddresses) {
                    val bcast = ifa.broadcast
                    if (bcast is Inet4Address) targets.add(bcast)
                }
            }
        }
        return targets.toList()
    }

    fun stopAdvertising() {
        _isAdvertising.value = false
        udpBroadcasterJob?.cancel()
        udpBroadcasterJob = null
        serverJob?.cancel()
        serverJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        nsdRegistrationListener?.let { listener ->
            runCatching { nsdManager?.unregisterService(listener) }
            nsdRegistrationListener = null
        }
        if (_transferState.value == TransferState.IDLE) {
            _connectionStatus.value = ConnectionStatus.IDLE
        }
    }

    // --- Handshake Helpers ---

    private fun performClientHandshake(
        dos: DataOutputStream,
        dis: DataInputStream,
        sessionPin: String,
        mode: String
    ): LinkUpShareCrypto.EncryptedChannel {
        val senderSalt = LinkUpShareCrypto.generateSalt()
        val senderChallenge = LinkUpShareCrypto.generateChallenge()

        dos.writeUTF(MAGIC_HEADER_V2)
        dos.write(senderSalt)
        dos.write(senderChallenge)
        dos.writeUTF(mode)
        dos.flush()

        val status = dis.readUTF()
        if (status == "EXPIRED") {
            throw SecurityException("Receiver pairing session expired. Refresh QR code and retry.")
        }
        if (status != "OK") {
            throw SecurityException("Receiver rejected connection ($status).")
        }
        val receiverSalt = ByteArray(16)
        dis.readFully(receiverSalt)
        val receiverChallenge = ByteArray(32)
        dis.readFully(receiverChallenge)
        val receiverProofLen = dis.readInt()
        if (receiverProofLen <= 0 || receiverProofLen > 128) throw SecurityException("Invalid receiver auth proof.")
        val receiverProof = ByteArray(receiverProofLen)
        dis.readFully(receiverProof)

        val expectedReceiverProof = LinkUpShareCrypto.computeAuthProof(sessionPin, senderChallenge, "RECEIVER")
        if (!LinkUpShareCrypto.verifyAuthProof(expectedReceiverProof, receiverProof)) {
            throw SecurityException("Authentication failed: invalid session PIN or untrusted peer.")
        }

        val senderProof = LinkUpShareCrypto.computeAuthProof(sessionPin, receiverChallenge, "SENDER")
        dos.writeInt(senderProof.size)
        dos.write(senderProof)
        dos.flush()

        val authStatus = dis.readUTF()
        if (authStatus != "AUTH_OK") {
            throw SecurityException("Peer rejected authentication: $authStatus")
        }

        val combinedSalt = senderSalt + receiverSalt
        val key = LinkUpShareCrypto.deriveSessionKey(sessionPin, combinedSalt)
        return LinkUpShareCrypto.EncryptedChannel(
            key = key,
            outboundDirectionTag = DIR_SENDER_TO_RECEIVER,
            inboundDirectionTag = DIR_RECEIVER_TO_SENDER
        )
    }

    private fun performServerHandshake(
        dos: DataOutputStream,
        dis: DataInputStream
    ): Pair<String, LinkUpShareCrypto.EncryptedChannel>? {
        val magic = dis.readUTF()
        if (magic != MAGIC_HEADER_V2) {
            dos.writeUTF("UNSUPPORTED_VERSION")
            dos.flush()
            return null
        }
        val senderSalt = ByteArray(16)
        dis.readFully(senderSalt)
        val senderChallenge = ByteArray(32)
        dis.readFully(senderChallenge)
        val mode = dis.readUTF()

        // Unauthenticated LAN discovery probe
        if (mode == "PROBE") {
            dos.writeUTF("LINKUP_PEER")
            dos.writeUTF(deviceName)
            dos.writeInt(_boundPort.value)
            dos.writeUTF(deviceId)
            dos.flush()
            return null
        }

        if (enforceSessionPinValidation && isSessionExpired()) {
            dos.writeUTF("EXPIRED")
            dos.flush()
            return null
        }

        val effectivePin = _sessionPin.value
        val receiverSalt = LinkUpShareCrypto.generateSalt()
        val receiverChallenge = LinkUpShareCrypto.generateChallenge()
        val receiverProof = LinkUpShareCrypto.computeAuthProof(effectivePin, senderChallenge, "RECEIVER")

        dos.writeUTF("OK")
        dos.write(receiverSalt)
        dos.write(receiverChallenge)
        dos.writeInt(receiverProof.size)
        dos.write(receiverProof)
        dos.flush()

        val senderProofLen = dis.readInt()
        if (senderProofLen <= 0 || senderProofLen > 128) {
            dos.writeUTF("BAD_AUTH")
            dos.flush()
            return null
        }
        val senderProof = ByteArray(senderProofLen)
        dis.readFully(senderProof)

        val expectedSenderProof = LinkUpShareCrypto.computeAuthProof(effectivePin, receiverChallenge, "SENDER")
        if (!LinkUpShareCrypto.verifyAuthProof(expectedSenderProof, senderProof)) {
            dos.writeUTF("BAD_AUTH")
            dos.flush()
            return null
        }

        dos.writeUTF("AUTH_OK")
        dos.flush()

        val combinedSalt = senderSalt + receiverSalt
        val key = LinkUpShareCrypto.deriveSessionKey(effectivePin, combinedSalt)
        val channel = LinkUpShareCrypto.EncryptedChannel(
            key = key,
            outboundDirectionTag = DIR_RECEIVER_TO_SENDER,
            inboundDirectionTag = DIR_SENDER_TO_RECEIVER
        )
        return mode to channel
    }

    // --- Receiver Transfer Handler ---

    private suspend fun handleIncomingClient(socket: Socket) {
        val remoteIp = socket.inetAddress?.hostAddress ?: "unknown"
        var transferId = ""
        var senderName = "Nearby Device"
        var totalBytesExpected = 0L
        var totalBytesReceived = 0L
        var receivedFiles = 0
        var totalFilesCount = 0
        val startTime = System.currentTimeMillis()
        val resultItems = mutableListOf<FileManifestItem>()
        val savedPaths = mutableListOf<String>()
        var receivedRootDir: File? = null

        try {
            socket.soTimeout = SOCKET_TIMEOUT_MS
            socket.tcpNoDelay = true
            val dis = DataInputStream(BufferedInputStream(socket.getInputStream(), WIRE_CHUNK_BYTES))
            val dos = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), WIRE_CHUNK_BYTES))

            val handshake = performServerHandshake(dos, dis) ?: return
            val (mode, channel) = handshake

            if (mode == "PAIR") {
                val (reqType, reqBody) = channel.readEncryptedFrame(dis)
                if (reqType == FRAME_PAIR_REQUEST) {
                    val reqJson = JSONObject(String(reqBody, Charsets.UTF_8))
                    val remoteName = reqJson.optString("deviceName", "Nearby Device")
                    _connectedPeer.value = DiscoveredPeer(
                        deviceId = "$remoteIp:${socket.port}",
                        deviceName = remoteName,
                        ipAddress = remoteIp,
                        port = _boundPort.value,
                        connectionMethod = _connectionMethod.value
                    )
                    _connectionStatus.value = ConnectionStatus.CONNECTED_SUCCESSFULLY
                    _connectionMessage.value = "Connected with $remoteName"
                    val resp = JSONObject().apply {
                        put("accepted", true)
                        put("deviceName", deviceName)
                    }
                    channel.writeEncryptedUtf8Frame(dos, FRAME_PAIR_RESPONSE, resp.toString())
                }
                return
            }

            // TRANSFER or RESUME mode
            activeClientSocket = socket
            isCancelled.set(false)
            isPaused.set(false)
            applyConflictActionToAll = null

            val (manifestFrameType, manifestBody) = channel.readEncryptedFrame(dis)
            if (manifestFrameType != FRAME_MANIFEST) {
                throw IOException("Expected encrypted file manifest frame.")
            }

            val manifest = parseManifestJson(String(manifestBody, Charsets.UTF_8))
            transferId = manifest.transferId
            senderName = manifest.senderDeviceName
            _connectedPeer.value = DiscoveredPeer(
                deviceId = "$remoteIp:${socket.port}",
                deviceName = senderName,
                ipAddress = remoteIp,
                port = _boundPort.value,
                connectionMethod = _connectionMethod.value
            )

            val receivedDir = SafeStorageHelper.getReceivedFilesDirectory(appContext)
            receivedRootDir = receivedDir
            val availableBytes = SafeStorageHelper.getAvailableBytes(receivedDir)
            _incomingStorageAvailableBytes.value = availableBytes
            _incomingStorageInsufficient.value =
                availableBytes >= 0L && !SafeStorageHelper.hasAvailableSpace(receivedDir, manifest.totalBytes)

            // Wait for explicit receiver approval (with optional per-file subset selection!)
            val approval = CompletableDeferred<List<String>?>()
            incomingApprovalDeferred = approval
            _pendingIncomingManifest.value = manifest
            _transferState.value = TransferState.AWAITING_ACCEPTANCE
            _connectionStatus.value = ConnectionStatus.AWAITING_APPROVAL
            _connectionMessage.value = "Waiting for your approval to receive ${manifest.items.size} file(s) from $senderName"

            val acceptedIds = kotlinx.coroutines.withTimeoutOrNull(ACCEPT_TIMEOUT_MS.toLong()) {
                approval.await()
            }
            incomingApprovalDeferred = null
            _pendingIncomingManifest.value = null

            if (acceptedIds == null || acceptedIds.isEmpty()) {
                val rejectJson = JSONObject().apply {
                    put("accepted", false)
                    put("reason", if (acceptedIds == null) "Transfer timed out or rejected by receiver." else "No files selected.")
                }
                runCatching { channel.writeEncryptedUtf8Frame(dos, FRAME_ACCEPT_LIST, rejectJson.toString()) }
                _transferState.value = TransferState.REJECTED
                _connectionStatus.value = ConnectionStatus.IDLE
                recordHistory(
                    transferId = transferId,
                    direction = TransferDirection.RECEIVE,
                    peerName = senderName,
                    peerAddress = remoteIp,
                    fileCount = manifest.items.size,
                    totalBytes = manifest.totalBytes,
                    bytesTransferred = 0L,
                    summary = summarizeNames(manifest.items),
                    state = TransferState.REJECTED,
                    durationMs = System.currentTimeMillis() - startTime
                )
                return
            }

            val acceptedItems = manifest.items.filter { it.fileId in acceptedIds }
            val acceptedBytes = acceptedItems.sumOf { it.declaredSizeBytes }

            // Load existing checkpoint for resume BEFORE checking free disk space
            val existingCheckpoint = checkpointStore.loadCheckpoint(transferId)
            val resumeOffsetsJson = JSONObject()
            val checkpointMap = mutableMapOf<String, FileChunkCheckpoint>()
            var alreadyVerifiedBytesTotal = 0L
            acceptedItems.forEach { item ->
                val cp = existingCheckpoint?.fileCheckpoints?.get(item.fileId)
                val partFile = if (cp != null && File(cp.partFilePath).exists()) {
                    File(cp.partFilePath)
                } else {
                    SafeStorageHelper.getPartFile(receivedDir, transferId, item.fileId)
                }
                val validResumeBytes = if (cp != null && partFile.exists() && partFile.length() >= cp.bytesVerified && cp.bytesVerified <= item.declaredSizeBytes) {
                    cp.bytesVerified
                } else {
                    0L
                }
                alreadyVerifiedBytesTotal += validResumeBytes
                val validLastChunk = if (validResumeBytes > 0L) cp?.lastVerifiedChunkIndex ?: -1 else -1
                if (validResumeBytes > 0L) {
                    resumeOffsetsJson.put(item.fileId, JSONObject().apply {
                        put("lastVerifiedChunkIndex", validLastChunk)
                        put("bytesVerified", validResumeBytes)
                    })
                }
                checkpointMap[item.fileId] = FileChunkCheckpoint(
                    fileId = item.fileId,
                    fileName = item.fileName,
                    relativePath = item.relativePath,
                    partFilePath = partFile.absolutePath,
                    declaredSizeBytes = item.declaredSizeBytes,
                    chunkSizeBytes = WIRE_CHUNK_BYTES,
                    lastVerifiedChunkIndex = validLastChunk,
                    bytesVerified = validResumeBytes
                )
            }

            // Check remaining bytes needed (accounts for verified partial resume files)
            val remainingNeededBytes = (acceptedBytes - alreadyVerifiedBytesTotal).coerceAtLeast(0L)
            if (!SafeStorageHelper.hasAvailableSpace(receivedDir, remainingNeededBytes)) {
                val availBytes = SafeStorageHelper.getAvailableBytes(receivedDir)
                val neededLabel = ShareFormatters.formatBytes(remainingNeededBytes)
                val availLabel = if (availBytes >= 0L) ShareFormatters.formatBytes(availBytes) else "unknown"
                val reasonMsg = "Not enough storage space to receive $neededLabel ($availLabel available)."
                val spaceErr = JSONObject().apply {
                    put("accepted", false)
                    put("reason", reasonMsg)
                }
                runCatching { channel.writeEncryptedUtf8Frame(dos, FRAME_ACCEPT_LIST, spaceErr.toString()) }
                _transferState.value = TransferState.FAILED
                emitProgress(
                    TransferProgressSnapshot(
                        transferId = transferId,
                        state = TransferState.FAILED,
                        totalBytes = acceptedBytes,
                        bytesTransferred = alreadyVerifiedBytesTotal,
                        statusMessage = reasonMsg
                    )
                )
                return
            }

            val acceptResp = JSONObject().apply {
                put("accepted", true)
                put("acceptedFileIds", JSONArray(acceptedItems.map { it.fileId }))
                put("resumeOffsets", resumeOffsetsJson)
                put("receiverDeviceName", deviceName)
            }
            channel.writeEncryptedUtf8Frame(dos, FRAME_ACCEPT_LIST, acceptResp.toString())

            totalBytesExpected = acceptedBytes
            totalFilesCount = acceptedItems.size
            val perFileProgress = acceptedItems.map { item ->
                val cp = checkpointMap[item.fileId]
                FileTransferItemProgress(
                    fileId = item.fileId,
                    fileName = item.fileName,
                    relativePath = item.relativePath,
                    totalBytes = item.declaredSizeBytes,
                    bytesTransferred = cp?.bytesVerified ?: 0L,
                    status = if ((cp?.bytesVerified ?: 0L) >= item.declaredSizeBytes && item.declaredSizeBytes > 0L) "VERIFYING" else "PENDING"
                )
            }.toMutableList()
            totalBytesReceived = perFileProgress.sumOf { it.bytesTransferred }

            _connectionStatus.value = ConnectionStatus.CONNECTED_SUCCESSFULLY
            _transferState.value = TransferState.TRANSFERRING
            val speedTracker = SpeedTracker(totalBytesReceived)

            emitProgress(
                TransferProgressSnapshot(
                    transferId = transferId,
                    currentFileName = acceptedItems.firstOrNull()?.fileName.orEmpty(),
                    currentFileIndex = 1,
                    totalFiles = totalFilesCount,
                    bytesTransferred = totalBytesReceived,
                    totalBytes = totalBytesExpected,
                    progressPercentage = computeFraction(totalBytesReceived, totalBytesExpected),
                    state = TransferState.TRANSFERRING,
                    statusMessage = "Receiving encrypted files from $senderName…",
                    peerDeviceName = senderName,
                    perFileProgress = perFileProgress.toList(),
                    isEncrypted = true,
                    connectionMethod = _connectionMethod.value,
                    direction = TransferDirection.RECEIVE
                )
            )

            // Process each accepted file sequentially with streaming chunk verification
            val itemsById = acceptedItems.associateBy { it.fileId }
            var completedAll = true

            for ((idx, item) in acceptedItems.withIndex()) {
                if (isCancelled.get()) {
                    completedAll = false
                    break
                }

                val cp = checkpointMap[item.fileId] ?: continue
                val partFile = File(cp.partFilePath)
                partFile.parentFile?.mkdirs()

                val (startType, startBody) = channel.readEncryptedFrame(dis)
                if (startType == FRAME_PAUSE) {
                    isPaused.set(true)
                    saveReceiveCheckpoint(transferId, senderName, remoteIp, checkpointMap)
                    _transferState.value = TransferState.PAUSED
                    emitProgress(
                        _progress.value.copy(
                            state = TransferState.PAUSED,
                            isPaused = true,
                            canResume = true,
                            statusMessage = "Transfer paused by sender. Ready to resume."
                        )
                    )
                    return
                }
                if (startType == FRAME_CANCEL) {
                    isCancelled.set(true)
                    _transferState.value = TransferState.CANCELLED
                    completedAll = false
                    break
                }
                if (startType != FRAME_FILE_START) {
                    throw IOException("Protocol mismatch: expected FILE_START for ${item.fileName}")
                }
                val startJson = JSONObject(String(startBody, Charsets.UTF_8))
                val startOffset = startJson.optLong("startOffset", 0L).coerceAtLeast(0L)
                var currentBytesVerified = startOffset

                // Build running SHA-256 digest (feeding any previously verified prefix when resuming)
                val digest = MessageDigest.getInstance("SHA-256")
                if (startOffset > 0L && partFile.exists()) {
                    FileIntegrityVerifier.feedFilePrefixIntoDigest(partFile, startOffset, digest)
                }

                updateFileProgress(perFileProgress, item.fileId) { it.copy(status = "TRANSFERRING", bytesTransferred = currentBytesVerified) }

                var lastChunkIdx = if (startOffset > 0L) cp.lastVerifiedChunkIndex else -1
                var fileExpectedFinalSha = ""
                var fileSucceeded = false
                var chunksSinceCheckpoint = 0
                var lastCheckpointMs = System.currentTimeMillis()
                var lastProgressEmitMs = 0L
                val chunkRetryCounts = mutableMapOf<Int, Int>()

                RandomAccessFile(partFile, "rw").use { raf ->
                    if (startOffset > 0L) {
                        raf.seek(startOffset)
                    } else {
                        raf.setLength(0L)
                        raf.seek(0L)
                    }

                    fileLoop@ while (true) {
                        val (frameType, frameBody) = channel.readEncryptedFrame(dis)
                        when (frameType) {
                            FRAME_FILE_CHUNK -> {
                                val buf = ByteBuffer.wrap(frameBody)
                                val fidLen = buf.short.toInt() and 0xFFFF
                                val fidBytes = ByteArray(fidLen)
                                buf.get(fidBytes)
                                val chunkIndex = buf.int
                                val chunkOffset = buf.long
                                val dataLen = buf.int
                                val shaBytes = ByteArray(64)
                                buf.get(shaBytes)
                                val expectedChunkSha = String(shaBytes, Charsets.US_ASCII)
                                val chunkData = ByteArray(dataLen)
                                buf.get(chunkData)

                                val actualChunkSha = FileIntegrityVerifier.calculateSha256Bytes(chunkData)
                                val chunkValid = actualChunkSha.equals(expectedChunkSha, ignoreCase = true) &&
                                    chunkOffset == currentBytesVerified

                                if (!chunkValid) {
                                    val attempts = (chunkRetryCounts[chunkIndex] ?: 0) + 1
                                    chunkRetryCounts[chunkIndex] = attempts
                                    val canRetry = attempts < MAX_CHUNK_RETRIES
                                    val nack = JSONObject().apply {
                                        put("fileId", item.fileId)
                                        put("chunkIndex", chunkIndex)
                                        put("ok", false)
                                        put("retry", canRetry)
                                        put("bytesVerified", currentBytesVerified)
                                    }
                                    channel.writeEncryptedUtf8Frame(dos, FRAME_CHUNK_ACK, nack.toString())
                                    if (canRetry) {
                                        continue@fileLoop
                                    }
                                    saveReceiveCheckpoint(transferId, senderName, remoteIp, checkpointMap)
                                    throw IOException("Corrupted chunk #$chunkIndex failed after $MAX_CHUNK_RETRIES retries for ${item.fileName}.")
                                }

                                chunkRetryCounts.remove(chunkIndex)
                                raf.seek(chunkOffset)
                                raf.write(chunkData)
                                digest.update(chunkData)
                                currentBytesVerified += dataLen.toLong()
                                lastChunkIdx = chunkIndex
                                totalBytesReceived += dataLen.toLong()

                                // Update in-memory checkpoint and flush to disk periodically for speed & battery
                                val nowMs = System.currentTimeMillis()
                                val updatedCp = cp.copy(
                                    lastVerifiedChunkIndex = lastChunkIdx,
                                    bytesVerified = currentBytesVerified,
                                    updatedAtEpochMs = nowMs
                                )
                                checkpointMap[item.fileId] = updatedCp
                                chunksSinceCheckpoint++
                                if (chunksSinceCheckpoint >= CHECKPOINT_INTERVAL_CHUNKS || nowMs - lastCheckpointMs >= CHECKPOINT_INTERVAL_MS) {
                                    saveReceiveCheckpoint(transferId, senderName, remoteIp, checkpointMap)
                                    chunksSinceCheckpoint = 0
                                    lastCheckpointMs = nowMs
                                }

                                val ack = JSONObject().apply {
                                    put("fileId", item.fileId)
                                    put("chunkIndex", chunkIndex)
                                    put("ok", true)
                                    put("bytesVerified", currentBytesVerified)
                                }
                                channel.writeEncryptedUtf8Frame(dos, FRAME_CHUNK_ACK, ack.toString())

                                updateFileProgress(perFileProgress, item.fileId) {
                                    it.copy(bytesTransferred = currentBytesVerified, status = "TRANSFERRING")
                                }
                                if (lastProgressEmitMs == 0L || nowMs - lastProgressEmitMs >= PROGRESS_EMIT_INTERVAL_MS) {
                                    lastProgressEmitMs = nowMs
                                    val (speed, eta) = speedTracker.sample(totalBytesReceived, totalBytesExpected)
                                    emitProgress(
                                        TransferProgressSnapshot(
                                            transferId = transferId,
                                            currentFileName = item.displayPath,
                                            currentFileIndex = idx + 1,
                                            totalFiles = totalFilesCount,
                                            bytesTransferred = totalBytesReceived,
                                            totalBytes = totalBytesExpected,
                                            progressPercentage = computeFraction(totalBytesReceived, totalBytesExpected),
                                            transferSpeedBytesPerSec = speed,
                                            estimatedRemainingTimeSeconds = eta,
                                            state = TransferState.TRANSFERRING,
                                            statusMessage = "Receiving ${item.fileName}…",
                                            verifiedFilesCount = receivedFiles,
                                            peerDeviceName = senderName,
                                            perFileProgress = perFileProgress.toList(),
                                            isEncrypted = true,
                                            connectionMethod = _connectionMethod.value,
                                            direction = TransferDirection.RECEIVE,
                                            lastVerifiedChunkIndex = lastChunkIdx
                                        )
                                    )
                                }
                            }
                            FRAME_FILE_END -> {
                                saveReceiveCheckpoint(transferId, senderName, remoteIp, checkpointMap)
                                val endJson = JSONObject(String(frameBody, Charsets.UTF_8))
                                fileExpectedFinalSha = endJson.optString("finalSha256", "")
                                break@fileLoop
                            }
                            FRAME_PAUSE -> {
                                saveReceiveCheckpoint(transferId, senderName, remoteIp, checkpointMap)
                                _transferState.value = TransferState.PAUSED
                                updateFileProgress(perFileProgress, item.fileId) { it.copy(status = "PAUSED") }
                                emitProgress(
                                    _progress.value.copy(
                                        state = TransferState.PAUSED,
                                        isPaused = true,
                                        canResume = true,
                                        statusMessage = "Transfer paused. Resume to continue from verified chunk.",
                                        perFileProgress = perFileProgress.toList()
                                    )
                                )
                                return
                            }
                            FRAME_CANCEL -> {
                                isCancelled.set(true)
                                completedAll = false
                                break@fileLoop
                            }
                        }
                    }
                }

                if (isCancelled.get()) {
                    resultItems.add(item.copy(status = "SKIPPED", bytesTransferred = currentBytesVerified))
                    break
                }

                // Final full-file SHA-256 verification before exposing file
                updateFileProgress(perFileProgress, item.fileId) { it.copy(status = "VERIFYING") }
                _transferState.value = TransferState.VERIFYING
                val computedSha = FileIntegrityVerifier.toHexString(digest.digest())
                val shaValid = fileExpectedFinalSha.isNotBlank() &&
                    computedSha.equals(fileExpectedFinalSha, ignoreCase = true) &&
                    currentBytesVerified == item.declaredSizeBytes

                if (!shaValid) {
                    // Never mark corrupted or incomplete files as received!
                    runCatching { partFile.delete() }
                    val failMsg = "SHA-256 verification failed for ${item.fileName}."
                    resultItems.add(item.copy(status = "FAILED", bytesTransferred = currentBytesVerified, failureReason = failMsg))
                    updateFileProgress(perFileProgress, item.fileId) { it.copy(status = "FAILED", failureReason = failMsg) }
                    val failRes = JSONObject().apply {
                        put("fileId", item.fileId)
                        put("ok", false)
                        put("reason", failMsg)
                    }
                    channel.writeEncryptedUtf8Frame(dos, FRAME_FILE_RESULT, failRes.toString())
                    completedAll = false
                    continue
                }

                // Resolve destination inside Linkup/Received (preserving nested folder relativePath!)
                val baseDest = SafeStorageHelper.resolveDestinationWithRelativePath(
                    targetDir = receivedDir,
                    rawFileName = item.fileName,
                    rawRelativePath = item.relativePath
                )
                val finalDest = resolveConflictIfNeeded(
                    targetDir = baseDest.parentFile ?: receivedDir,
                    desiredFile = baseDest,
                    remainingCount = totalFilesCount - idx - 1
                )

                if (finalDest == null) {
                    // Receiver chose SKIP on conflict dialog
                    runCatching { partFile.delete() }
                    resultItems.add(item.copy(status = "SKIPPED", bytesTransferred = currentBytesVerified, sha256Checksum = computedSha))
                    updateFileProgress(perFileProgress, item.fileId) { it.copy(status = "SKIPPED") }
                    channel.writeEncryptedUtf8Frame(
                        dos, FRAME_FILE_RESULT,
                        JSONObject().apply { put("fileId", item.fileId); put("ok", true); put("skipped", true) }.toString()
                    )
                    continue
                }

                finalDest.parentFile?.mkdirs()
                if (finalDest.exists()) finalDest.delete()
                val moved = partFile.renameTo(finalDest)
                if (!moved) {
                    partFile.copyTo(finalDest, overwrite = true)
                    partFile.delete()
                }

                // Index immediately into LinkUp storage manager
                runCatching {
                    LinkupStorageManager.notifyFileCreated(appContext, finalDest, fileRepository)
                }

                savedPaths.add(finalDest.absolutePath)
                receivedFiles++
                fileSucceeded = true
                resultItems.add(
                    item.copy(
                        status = "VERIFIED",
                        bytesTransferred = currentBytesVerified,
                        sha256Checksum = computedSha,
                        localFilePath = finalDest.absolutePath
                    )
                )
                updateFileProgress(perFileProgress, item.fileId) {
                    it.copy(
                        status = "VERIFIED",
                        bytesTransferred = currentBytesVerified,
                        verifiedChecksum = true,
                        savedFilePath = finalDest.absolutePath
                    )
                }
                channel.writeEncryptedUtf8Frame(
                    dos, FRAME_FILE_RESULT,
                    JSONObject().apply {
                        put("fileId", item.fileId)
                        put("ok", fileSucceeded)
                    }.toString()
                )
            }

            // Finish
            val doneFrame = JSONObject().apply {
                put("ok", completedAll)
                put("verifiedCount", receivedFiles)
                put("failedCount", resultItems.count { it.status == "FAILED" })
            }
            runCatching { channel.writeEncryptedUtf8Frame(dos, FRAME_TRANSFER_DONE, doneFrame.toString()) }

            val finalState = when {
                isCancelled.get() -> TransferState.CANCELLED
                receivedFiles == totalFilesCount && totalFilesCount > 0 -> TransferState.COMPLETED
                receivedFiles > 0 -> TransferState.PARTIALLY_COMPLETED
                else -> TransferState.FAILED
            }

            if (finalState == TransferState.COMPLETED || finalState == TransferState.PARTIALLY_COMPLETED) {
                checkpointStore.clearCheckpoint(transferId)
            }

            if (savedPaths.isNotEmpty()) {
                val savedRec = TransferSavedFileRecord(
                    transferId = transferId,
                    filePaths = savedPaths.toList(),
                    rootDirectory = receivedRootDir.absolutePath,
                    direction = TransferDirection.RECEIVE.name,
                    peerName = senderName
                )
                checkpointStore.recordSavedFiles(savedRec)
                _savedFilesByTransferId.value = checkpointStore.getAllSavedFiles()
            }

            _lastCompletedManifest.value = manifest.copy(items = resultItems)
            _lastTransferResults.value = resultItems.toList()
            _transferState.value = finalState
            emitProgress(
                _progress.value.copy(
                    state = finalState,
                    progressPercentage = if (finalState == TransferState.COMPLETED) 1f else computeFraction(totalBytesReceived, totalBytesExpected),
                    verifiedFilesCount = receivedFiles,
                    perFileProgress = perFileProgress.toList(),
                    statusMessage = when (finalState) {
                        TransferState.COMPLETED -> "Received $receivedFiles file(s) safely in Linkup/Received."
                        TransferState.PARTIALLY_COMPLETED -> "Received $receivedFiles of $totalFilesCount file(s)."
                        TransferState.CANCELLED -> "Transfer cancelled."
                        else -> "Transfer failed integrity check."
                    }
                )
            )
            LinkUpShareTransferService.stop(appContext)
            recordHistory(
                transferId = transferId,
                direction = TransferDirection.RECEIVE,
                peerName = senderName,
                peerAddress = remoteIp,
                fileCount = totalFilesCount,
                totalBytes = totalBytesExpected,
                bytesTransferred = totalBytesReceived,
                summary = summarizeNames(acceptedItems),
                state = finalState,
                durationMs = System.currentTimeMillis() - startTime
            )
        } catch (e: Exception) {
            Log.e(TAG, "Incoming transfer error: ${e.message}", e)
            val pausedState = isPaused.get()
            val interrupted = !isCancelled.get() && !pausedState && totalBytesReceived > 0L
            val nextState = when {
                isCancelled.get() -> TransferState.CANCELLED
                pausedState -> TransferState.PAUSED
                interrupted -> TransferState.INTERRUPTED
                else -> TransferState.FAILED
            }
            _transferState.value = nextState
            if (nextState == TransferState.INTERRUPTED || nextState == TransferState.PAUSED) {
                _connectionStatus.value = ConnectionStatus.CONNECTION_INTERRUPTED
            }
            emitProgress(
                _progress.value.copy(
                    state = nextState,
                    isPaused = pausedState,
                    canResume = nextState == TransferState.INTERRUPTED || nextState == TransferState.PAUSED,
                    statusMessage = formatFriendlyTransferError(e, isReceiver = true)
                )
            )
            LinkUpShareTransferService.stop(appContext)
            if (transferId.isNotBlank()) {
                recordHistory(
                    transferId = transferId,
                    direction = TransferDirection.RECEIVE,
                    peerName = senderName,
                    peerAddress = remoteIp,
                    fileCount = totalFilesCount,
                    totalBytes = totalBytesExpected,
                    bytesTransferred = totalBytesReceived,
                    summary = summarizeNames(resultItems),
                    state = nextState,
                    failureReason = e.message,
                    durationMs = System.currentTimeMillis() - startTime
                )
            }
        } finally {
            activeClientSocket = null
            runCatching { socket.close() }
        }
    }

    private suspend fun resolveConflictIfNeeded(
        targetDir: File,
        desiredFile: File,
        remainingCount: Int
    ): File? {
        if (!desiredFile.exists()) return desiredFile

        val existingAction = applyConflictActionToAll
        val chosen = if (existingAction != null) {
            existingAction
        } else {
            val deferred = CompletableDeferred<FileConflictAction>()
            incomingConflictDeferred = deferred
            _pendingFileConflict.value = FileConflictPrompt(
                fileName = desiredFile.name,
                targetFolderDisplay = "Linkup/Received",
                existingFileSizeBytes = desiredFile.length(),
                remainingDuplicateHint = remainingCount > 0
            )
            val result = deferred.await()
            incomingConflictDeferred = null
            _pendingFileConflict.value = null
            result
        }

        return when (chosen) {
            FileConflictAction.REPLACE -> desiredFile
            FileConflictAction.CANCEL -> null
            FileConflictAction.RENAME -> SafeStorageHelper.createSafeDestinationFile(targetDir, desiredFile.name)
        }
    }

    fun acceptIncomingTransfer(selectedFileIds: Set<String>? = null) {
        val manifest = _pendingIncomingManifest.value ?: return
        val ids = selectedFileIds?.toList() ?: manifest.items.map { it.fileId }
        incomingApprovalDeferred?.complete(ids)
    }

    fun rejectIncomingTransfer() {
        incomingApprovalDeferred?.complete(null)
    }

    fun resolveFileConflict(action: FileConflictAction, applyToRemaining: Boolean = false) {
        if (applyToRemaining) {
            applyConflictActionToAll = action
        }
        incomingConflictDeferred?.complete(action)
    }

    // --- Sender Transfer Flow (with Resume, Pause, Auto-Reconnect, Streaming SHA-256) ---

    fun sendFilesToPeer(
        peer: DiscoveredPeer,
        items: List<FileManifestItem>,
        resumeTransferId: String? = null
    ) {
        if (items.isEmpty()) return
        if (peer.isExpired) {
            _transferState.value = TransferState.EXPIRED
            _connectionStatus.value = ConnectionStatus.CONNECTION_INTERRUPTED
            _progress.value = TransferProgressSnapshot(
                transferId = "",
                state = TransferState.EXPIRED,
                statusMessage = "QR pairing session expired. Ask the receiver to regenerate their QR code."
            )
            return
        }

        activeTransferJob?.cancel()
        isCancelled.set(false)
        isPaused.set(false)
        pauseGate = null

        val transferId = resumeTransferId ?: "tr_${UUID.randomUUID().toString().take(12)}"
        lastSentPeer = peer
        lastSentItems = items
        lastSentTransferId = transferId
        _connectedPeer.value = peer
        _connectionMethod.value = peer.connectionMethod

        activeTransferJob = scope.launch(Dispatchers.IO) {
            val startTime = System.currentTimeMillis()
            val totalBytesAll = items.sumOf { it.declaredSizeBytes }
            val perFileProgress = items.map { item ->
                FileTransferItemProgress(
                    fileId = item.fileId,
                    fileName = item.fileName,
                    relativePath = item.relativePath,
                    totalBytes = item.declaredSizeBytes,
                    bytesTransferred = 0L,
                    status = "PENDING"
                )
            }.toMutableList()
            val resultItems = mutableListOf<FileManifestItem>()
            var sentBytesTotal = 0L
            var verifiedFiles = 0

            _transferState.value = TransferState.CONNECTING
            _connectionStatus.value = ConnectionStatus.CONNECTING
            emitProgress(
                TransferProgressSnapshot(
                    transferId = transferId,
                    currentFileName = items.firstOrNull()?.fileName.orEmpty(),
                    currentFileIndex = 1,
                    totalFiles = items.size,
                    bytesTransferred = 0L,
                    totalBytes = totalBytesAll,
                    state = TransferState.CONNECTING,
                    statusMessage = "Establishing encrypted link to ${peer.deviceName}…",
                    peerDeviceName = peer.deviceName,
                    perFileProgress = perFileProgress.toList(),
                    isEncrypted = true,
                    connectionMethod = peer.connectionMethod,
                    direction = TransferDirection.SEND
                )
            )

            var socket: Socket? = null
            try {
                // If QR payload includes hotspot credentials and we aren't bound yet, join hotspot first
                if (peer.hotspotSsid.isNotBlank() && peer.hotspotPassword.isNotBlank() &&
                    networkController.boundNetwork.value == null && peer.ipAddress != "127.0.0.1"
                ) {
                    val joinDeferred = CompletableDeferred<Result<Network>>()
                    withContext(Dispatchers.Main) {
                        networkController.connectToHotspot(
                            ssid = peer.hotspotSsid,
                            passphrase = peer.hotspotPassword,
                            onConnected = { net -> joinDeferred.complete(Result.success(net)) },
                            onFailed = { err -> joinDeferred.complete(Result.failure(IOException(err))) }
                        )
                    }
                    val joinRes = joinDeferred.await()
                    if (joinRes.isFailure) {
                        throw joinRes.exceptionOrNull() ?: IOException("Failed joining hotspot.")
                    }
                }

                socket = createSocketForPeer(peer.ipAddress, peer.port, CONNECT_TIMEOUT_MS)
                activeClientSocket = socket
                val dis = DataInputStream(BufferedInputStream(socket.getInputStream(), WIRE_CHUNK_BYTES))
                val dos = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), WIRE_CHUNK_BYTES))

                val modeLabel = if (resumeTransferId != null) "RESUME" else "TRANSFER"
                val channel = performClientHandshake(dos, dis, peer.sessionPin, modeLabel)

                // Send manifest immediately (NO blocking pre-scan SHA-256 pass on multi-GB files!)
                val manifest = FileManifest(
                    transferId = transferId,
                    senderDeviceName = deviceName,
                    senderDeviceId = deviceId,
                    receiverDeviceName = peer.deviceName,
                    mode = peer.transportType,
                    items = items,
                    totalBytes = totalBytesAll,
                    sessionPin = peer.sessionPin,
                    sessionId = _sessionId.value,
                    expiresAtEpochMs = peer.expiresAtEpochMs,
                    chunkSizeBytes = WIRE_CHUNK_BYTES
                )
                channel.writeEncryptedUtf8Frame(dos, FRAME_MANIFEST, buildManifestJson(manifest).toString())

                _transferState.value = TransferState.AWAITING_ACCEPTANCE
                _connectionStatus.value = ConnectionStatus.AWAITING_APPROVAL
                emitProgress(
                    _progress.value.copy(
                        state = TransferState.AWAITING_ACCEPTANCE,
                        statusMessage = "Waiting for ${peer.deviceName} to accept ${items.size} file(s)…"
                    )
                )

                val (acceptType, acceptBody) = channel.readEncryptedFrame(dis)
                if (acceptType != FRAME_ACCEPT_LIST) {
                    throw IOException("Unexpected response from receiver.")
                }
                val acceptJson = JSONObject(String(acceptBody, Charsets.UTF_8))
                if (!acceptJson.optBoolean("accepted", false)) {
                    val reason = acceptJson.optString("reason", "Transfer rejected by receiver.")
                    _transferState.value = TransferState.REJECTED
                    _connectionStatus.value = ConnectionStatus.IDLE
                    emitProgress(_progress.value.copy(state = TransferState.REJECTED, statusMessage = reason))
                    recordHistory(
                        transferId = transferId,
                        direction = TransferDirection.SEND,
                        peerName = peer.deviceName,
                        peerAddress = "${peer.ipAddress}:${peer.port}",
                        fileCount = items.size,
                        totalBytes = totalBytesAll,
                        bytesTransferred = 0L,
                        summary = summarizeNames(items),
                        state = TransferState.REJECTED,
                        failureReason = reason,
                        durationMs = System.currentTimeMillis() - startTime
                    )
                    return@launch
                }

                val acceptedIdsArr = acceptJson.optJSONArray("acceptedFileIds") ?: JSONArray()
                val acceptedIdSet = mutableSetOf<String>()
                for (i in 0 until acceptedIdsArr.length()) acceptedIdSet.add(acceptedIdsArr.getString(i))
                val acceptedItems = if (acceptedIdSet.isEmpty()) items else items.filter { it.fileId in acceptedIdSet }
                val resumeOffsetsJson = acceptJson.optJSONObject("resumeOffsets") ?: JSONObject()

                val acceptedBytesTotal = acceptedItems.sumOf { it.declaredSizeBytes }
                val senderCheckpoints = mutableMapOf<String, FileChunkCheckpoint>()

                // Account for already-verified chunks returned by receiver when resuming
                acceptedItems.forEach { item ->
                    val rObj = resumeOffsetsJson.optJSONObject(item.fileId)
                    val verifiedBytes = rObj?.optLong("bytesVerified", 0L) ?: 0L
                    val lastChunk = rObj?.optInt("lastVerifiedChunkIndex", -1) ?: -1
                    sentBytesTotal += verifiedBytes
                    senderCheckpoints[item.fileId] = FileChunkCheckpoint(
                        fileId = item.fileId,
                        fileName = item.fileName,
                        relativePath = item.relativePath,
                        partFilePath = item.localFilePath.orEmpty(),
                        declaredSizeBytes = item.declaredSizeBytes,
                        chunkSizeBytes = WIRE_CHUNK_BYTES,
                        lastVerifiedChunkIndex = lastChunk,
                        bytesVerified = verifiedBytes
                    )
                    updateFileProgress(perFileProgress, item.fileId) {
                        it.copy(bytesTransferred = verifiedBytes, status = if (verifiedBytes > 0L) "RESUMING" else "PENDING")
                    }
                }

                _connectionStatus.value = ConnectionStatus.CONNECTED_SUCCESSFULLY
                _transferState.value = TransferState.TRANSFERRING
                val speedTracker = SpeedTracker(sentBytesTotal)

                val chunkBuffer = ByteArray(WIRE_CHUNK_BYTES)
                for ((idx, item) in acceptedItems.withIndex()) {
                    if (isCancelled.get()) break
                    awaitIfPaused(dos, channel)
                    if (isCancelled.get()) break

                    val cp = senderCheckpoints[item.fileId] ?: continue
                    val startOffset = cp.bytesVerified.coerceAtLeast(0L)
                    var chunkIndex = if (startOffset > 0L) cp.lastVerifiedChunkIndex + 1 else 0

                    channel.writeEncryptedUtf8Frame(
                        dos,
                        FRAME_FILE_START,
                        JSONObject().apply {
                            put("fileId", item.fileId)
                            put("startOffset", startOffset)
                            put("startChunkIndex", chunkIndex)
                        }.toString()
                    )

                    updateFileProgress(perFileProgress, item.fileId) {
                        it.copy(status = "TRANSFERRING", bytesTransferred = startOffset)
                    }

                    val digest = MessageDigest.getInstance("SHA-256")
                    val input = openItemInputStream(item)
                        ?: throw IOException("Cannot read source file: ${item.fileName}")

                    var fileBytesSent = startOffset
                    input.use { stream ->
                        // If resuming mid-file, feed prefix bytes into running SHA-256 and advance to startOffset
                        if (startOffset > 0L) {
                            val localPath = item.localFilePath
                            if (!localPath.isNullOrBlank() && File(localPath).exists()) {
                                FileIntegrityVerifier.feedFilePrefixIntoDigest(File(localPath), startOffset, digest)
                                var remainingSkip = startOffset
                                while (remainingSkip > 0L) {
                                    val skipped = stream.skip(remainingSkip)
                                    if (skipped <= 0L) {
                                        val r = stream.read(chunkBuffer, 0, minOf(remainingSkip, chunkBuffer.size.toLong()).toInt())
                                        if (r <= 0) break
                                        remainingSkip -= r.toLong()
                                    } else {
                                        remainingSkip -= skipped
                                    }
                                }
                            } else {
                                // Content URI: read & hash prefix sequentially
                                var rem = startOffset
                                while (rem > 0L) {
                                    val r = stream.read(chunkBuffer, 0, minOf(rem, chunkBuffer.size.toLong()).toInt())
                                    if (r <= 0) break
                                    digest.update(chunkBuffer, 0, r)
                                    rem -= r.toLong()
                                }
                            }
                        }

                        var currentOffset = startOffset
                        var chunksSinceCheckpoint = 0
                        var lastCheckpointMs = System.currentTimeMillis()
                        var lastProgressEmitMs = 0L
                        while (true) {
                            if (isCancelled.get()) {
                                runCatching { channel.writeEncryptedUtf8Frame(dos, FRAME_CANCEL, "{}") }
                                break
                            }
                            if (isPaused.get()) {
                                saveSendCheckpoint(transferId, peer, senderCheckpoints)
                                runCatching { channel.writeEncryptedUtf8Frame(dos, FRAME_PAUSE, "{}") }
                                _transferState.value = TransferState.PAUSED
                                emitProgress(
                                    _progress.value.copy(
                                        state = TransferState.PAUSED,
                                        isPaused = true,
                                        canResume = true,
                                        statusMessage = "Paused at verified chunk #$chunkIndex. Tap Resume to continue.",
                                        perFileProgress = perFileProgress.toList()
                                    )
                                )
                                _resumableTransfer.value = checkpointStore.loadCheckpoint(transferId)
                                return@launch
                            }

                            val bytesRead = readFullChunk(stream, chunkBuffer)
                            if (bytesRead <= 0) break

                            val chunkSha = FileIntegrityVerifier.calculateSha256Bytes(chunkBuffer, 0, bytesRead)
                            val fidBytes = item.fileId.toByteArray(Charsets.UTF_8)
                            val frameBuf = ByteBuffer.allocate(2 + fidBytes.size + 4 + 8 + 4 + 64 + bytesRead)
                            frameBuf.putShort(fidBytes.size.toShort())
                            frameBuf.put(fidBytes)
                            frameBuf.putInt(chunkIndex)
                            frameBuf.putLong(currentOffset)
                            frameBuf.putInt(bytesRead)
                            frameBuf.put(chunkSha.toByteArray(Charsets.US_ASCII))
                            frameBuf.put(chunkBuffer, 0, bytesRead)
                            val frameBytes = frameBuf.array()

                            var chunkAcked = false
                            var attempt = 0
                            while (!chunkAcked && !isCancelled.get()) {
                                attempt++
                                channel.writeEncryptedFrame(dos, FRAME_FILE_CHUNK, frameBytes)

                                val (ackType, ackBody) = channel.readEncryptedFrame(dis)
                                if (ackType != FRAME_CHUNK_ACK) {
                                    throw IOException("Missing chunk acknowledgement from receiver.")
                                }
                                val ackJson = JSONObject(String(ackBody, Charsets.UTF_8))
                                if (ackJson.optBoolean("ok", false)) {
                                    chunkAcked = true
                                } else {
                                    val canRetry = ackJson.optBoolean("retry", false) && attempt < MAX_CHUNK_RETRIES
                                    if (!canRetry) {
                                        saveSendCheckpoint(transferId, peer, senderCheckpoints)
                                        throw IOException("Corrupted chunk #$chunkIndex for ${item.fileName} failed after $attempt attempt(s).")
                                    }
                                    emitProgress(
                                        _progress.value.copy(
                                            statusMessage = "Retrying chunk #$chunkIndex ($attempt/$MAX_CHUNK_RETRIES)…"
                                        )
                                    )
                                }
                            }
                            if (isCancelled.get()) break

                            // Update running SHA-256 only AFTER receiver confirms the chunk
                            digest.update(chunkBuffer, 0, bytesRead)

                            val nowMs = System.currentTimeMillis()
                            currentOffset += bytesRead.toLong()
                            fileBytesSent = currentOffset
                            sentBytesTotal += bytesRead.toLong()
                            senderCheckpoints[item.fileId] = cp.copy(
                                lastVerifiedChunkIndex = chunkIndex,
                                bytesVerified = currentOffset,
                                updatedAtEpochMs = nowMs
                            )
                            chunksSinceCheckpoint++
                            if (chunksSinceCheckpoint >= CHECKPOINT_INTERVAL_CHUNKS || nowMs - lastCheckpointMs >= CHECKPOINT_INTERVAL_MS) {
                                saveSendCheckpoint(transferId, peer, senderCheckpoints)
                                chunksSinceCheckpoint = 0
                                lastCheckpointMs = nowMs
                            }
                            chunkIndex++

                            updateFileProgress(perFileProgress, item.fileId) {
                                it.copy(bytesTransferred = fileBytesSent, status = "TRANSFERRING")
                            }
                            if (lastProgressEmitMs == 0L || nowMs - lastProgressEmitMs >= PROGRESS_EMIT_INTERVAL_MS) {
                                lastProgressEmitMs = nowMs
                                val (speed, eta) = speedTracker.sample(sentBytesTotal, acceptedBytesTotal)
                                emitProgress(
                                    TransferProgressSnapshot(
                                        transferId = transferId,
                                        currentFileName = item.displayPath,
                                        currentFileIndex = idx + 1,
                                        totalFiles = acceptedItems.size,
                                        bytesTransferred = sentBytesTotal,
                                        totalBytes = acceptedBytesTotal,
                                        progressPercentage = computeFraction(sentBytesTotal, acceptedBytesTotal),
                                        transferSpeedBytesPerSec = speed,
                                        estimatedRemainingTimeSeconds = eta,
                                        state = TransferState.TRANSFERRING,
                                        statusMessage = "Sending ${item.fileName}…",
                                        verifiedFilesCount = verifiedFiles,
                                        peerDeviceName = peer.deviceName,
                                        perFileProgress = perFileProgress.toList(),
                                        isEncrypted = true,
                                        connectionMethod = peer.connectionMethod,
                                        direction = TransferDirection.SEND,
                                        lastVerifiedChunkIndex = chunkIndex - 1
                                    )
                                )
                            }
                        }
                    }

                    saveSendCheckpoint(transferId, peer, senderCheckpoints)
                    if (isCancelled.get()) break

                    val finalSha = FileIntegrityVerifier.toHexString(digest.digest())
                    channel.writeEncryptedUtf8Frame(
                        dos,
                        FRAME_FILE_END,
                        JSONObject().apply {
                            put("fileId", item.fileId)
                            put("finalSha256", finalSha)
                            put("totalBytes", fileBytesSent)
                        }.toString()
                    )

                    val (resType, resBody) = channel.readEncryptedFrame(dis)
                    if (resType != FRAME_FILE_RESULT) {
                        throw IOException("Missing integrity result for ${item.fileName}.")
                    }
                    val resJson = JSONObject(String(resBody, Charsets.UTF_8))
                    if (resJson.optBoolean("ok", false)) {
                        verifiedFiles++
                        resultItems.add(item.copy(status = "VERIFIED", bytesTransferred = fileBytesSent, sha256Checksum = finalSha))
                        updateFileProgress(perFileProgress, item.fileId) {
                            it.copy(status = "VERIFIED", bytesTransferred = fileBytesSent, verifiedChecksum = true)
                        }
                    } else {
                        val reason = resJson.optString("reason", "Integrity verification failed on receiver.")
                        resultItems.add(item.copy(status = "FAILED", bytesTransferred = fileBytesSent, failureReason = reason))
                        updateFileProgress(perFileProgress, item.fileId) {
                            it.copy(status = "FAILED", failureReason = reason)
                        }
                    }
                }

                // Read receiver summary
                runCatching { channel.readEncryptedFrame(dis) }

                val finalState = when {
                    isCancelled.get() -> TransferState.CANCELLED
                    verifiedFiles == acceptedItems.size && acceptedItems.isNotEmpty() -> TransferState.COMPLETED
                    verifiedFiles > 0 -> TransferState.PARTIALLY_COMPLETED
                    else -> TransferState.FAILED
                }

                if (finalState == TransferState.COMPLETED) {
                    checkpointStore.clearCheckpoint(transferId)
                    _resumableTransfer.value = null
                }

                val sentPaths = acceptedItems.mapNotNull { it.localFilePath?.takeIf { p -> p.isNotBlank() } }
                if (sentPaths.isNotEmpty()) {
                    checkpointStore.recordSavedFiles(
                        TransferSavedFileRecord(
                            transferId = transferId,
                            filePaths = sentPaths,
                            rootDirectory = File(sentPaths.first()).parent.orEmpty(),
                            direction = TransferDirection.SEND.name,
                            peerName = peer.deviceName
                        )
                    )
                    _savedFilesByTransferId.value = checkpointStore.getAllSavedFiles()
                }

                _lastCompletedManifest.value = manifest.copy(items = resultItems)
                _lastTransferResults.value = resultItems.toList()
                _transferState.value = finalState
                emitProgress(
                    _progress.value.copy(
                        state = finalState,
                        progressPercentage = if (finalState == TransferState.COMPLETED) 1f else computeFraction(sentBytesTotal, acceptedBytesTotal),
                        verifiedFilesCount = verifiedFiles,
                        perFileProgress = perFileProgress.toList(),
                        statusMessage = when (finalState) {
                            TransferState.COMPLETED -> "Sent $verifiedFiles file(s) securely to ${peer.deviceName}."
                            TransferState.PARTIALLY_COMPLETED -> "Sent $verifiedFiles of ${acceptedItems.size} file(s)."
                            TransferState.CANCELLED -> "Transfer cancelled."
                            else -> "Transfer failed."
                        }
                    )
                )
                LinkUpShareTransferService.stop(appContext)
                recordHistory(
                    transferId = transferId,
                    direction = TransferDirection.SEND,
                    peerName = peer.deviceName,
                    peerAddress = "${peer.ipAddress}:${peer.port}",
                    fileCount = acceptedItems.size,
                    totalBytes = acceptedBytesTotal,
                    bytesTransferred = sentBytesTotal,
                    summary = summarizeNames(acceptedItems),
                    state = finalState,
                    durationMs = System.currentTimeMillis() - startTime
                )
            } catch (e: Exception) {
                Log.e(TAG, "Send transfer error: ${e.message}", e)
                val nextState = when {
                    isCancelled.get() -> TransferState.CANCELLED
                    isPaused.get() -> TransferState.PAUSED
                    sentBytesTotal > 0L -> TransferState.INTERRUPTED
                    else -> TransferState.FAILED
                }
                _transferState.value = nextState
                if (nextState == TransferState.INTERRUPTED) {
                    _connectionStatus.value = ConnectionStatus.CONNECTION_INTERRUPTED
                    _resumableTransfer.value = checkpointStore.loadCheckpoint(transferId)
                }
                emitProgress(
                    _progress.value.copy(
                        state = nextState,
                        isPaused = nextState == TransferState.PAUSED,
                        canResume = nextState == TransferState.INTERRUPTED || nextState == TransferState.PAUSED,
                        statusMessage = formatFriendlyTransferError(e, isReceiver = false)
                    )
                )
                LinkUpShareTransferService.stop(appContext)
                recordHistory(
                    transferId = transferId,
                    direction = TransferDirection.SEND,
                    peerName = peer.deviceName,
                    peerAddress = "${peer.ipAddress}:${peer.port}",
                    fileCount = items.size,
                    totalBytes = totalBytesAll,
                    bytesTransferred = sentBytesTotal,
                    summary = summarizeNames(items),
                    state = nextState,
                    failureReason = e.message,
                    durationMs = System.currentTimeMillis() - startTime
                )
            } finally {
                activeClientSocket = null
                runCatching { socket?.close() }
            }
        }
    }

    // --- Pause, Resume, Reconnect, Cancel ---

    fun pauseTransfer() {
        if (_transferState.value == TransferState.TRANSFERRING) {
            isPaused.set(true)
            _transferState.value = TransferState.PAUSED
            _progress.value = _progress.value.copy(
                state = TransferState.PAUSED,
                isPaused = true,
                canResume = true,
                statusMessage = "Pausing after current verified chunk…"
            )
            LinkUpShareTransferService.startOrUpdate(appContext, _progress.value)
        }
    }

    fun resumeTransfer() {
        val peer = lastSentPeer
        val items = lastSentItems
        if (peer != null && items.isNotEmpty() && lastSentTransferId.isNotBlank()) {
            _connectionStatus.value = ConnectionStatus.RECONNECTING
            _transferState.value = TransferState.RECONNECTING
            _progress.value = _progress.value.copy(
                state = TransferState.RECONNECTING,
                isPaused = false,
                statusMessage = "Reconnecting to resume from last verified chunk…"
            )
            sendFilesToPeer(peer = peer, items = items, resumeTransferId = lastSentTransferId)
        }
    }

    fun reconnectAndResume() = resumeTransfer()

    fun cancelTransfer() {
        isCancelled.set(true)
        isPaused.set(false)
        pauseGate?.complete(Unit)
        incomingApprovalDeferred?.complete(null)
        incomingConflictDeferred?.complete(FileConflictAction.CANCEL)
        runCatching { activeClientSocket?.close() }
        activeTransferJob?.cancel()
        _transferState.value = TransferState.CANCELLED
        _progress.value = _progress.value.copy(
            state = TransferState.CANCELLED,
            isPaused = false,
            canResume = false,
            statusMessage = "Transfer cancelled."
        )
        LinkUpShareTransferService.stop(appContext)
    }

    fun hasActiveTransferInBackground(): Boolean {
        return _transferState.value in listOf(
            TransferState.TRANSFERRING,
            TransferState.VERIFYING,
            TransferState.PAUSED,
            TransferState.RECONNECTING
        )
    }

    fun resetState() {
        isCancelled.set(false)
        isPaused.set(false)
        applyConflictActionToAll = null
        _pendingIncomingManifest.value = null
        _pendingFileConflict.value = null
        _transferState.value = TransferState.IDLE
        _progress.value = TransferProgressSnapshot(transferId = "")
    }

    private fun handleConnectionInterruption(reason: String) {
        _connectionStatus.value = ConnectionStatus.CONNECTION_INTERRUPTED
        _connectionMessage.value = reason
        if (_transferState.value == TransferState.TRANSFERRING) {
            _transferState.value = TransferState.INTERRUPTED
            _progress.value = _progress.value.copy(
                state = TransferState.INTERRUPTED,
                canResume = true,
                statusMessage = reason
            )
            LinkUpShareTransferService.startOrUpdate(appContext, _progress.value)
        }
    }

    private suspend fun awaitIfPaused(dos: DataOutputStream, channel: LinkUpShareCrypto.EncryptedChannel) {
        if (!isPaused.get()) return
        runCatching { channel.writeEncryptedUtf8Frame(dos, FRAME_PAUSE, "{}") }
    }

    private fun createSocketForPeer(ip: String, port: Int, timeoutMs: Int): Socket {
        val boundNet = networkController.boundNetwork.value
        val socket = if (boundNet != null && ip != "127.0.0.1") {
            boundNet.socketFactory.createSocket()
        } else {
            Socket()
        }
        socket.tcpNoDelay = true
        socket.soTimeout = SOCKET_TIMEOUT_MS
        socket.connect(InetSocketAddress(ip, port), timeoutMs)
        return socket
    }

    private fun openItemInputStream(item: FileManifestItem): java.io.InputStream? {
        item.localFilePath?.takeIf { it.isNotBlank() }?.let { path ->
            val f = File(path)
            if (f.exists() && f.canRead()) return FileInputStream(f)
        }
        item.localUriString?.takeIf { it.isNotBlank() }?.let { uriStr ->
            return runCatching {
                appContext.contentResolver.openInputStream(android.net.Uri.parse(uriStr))
            }.getOrNull()
        }
        return null
    }

    private fun readFullChunk(stream: java.io.InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = stream.read(buffer, total, buffer.size - total)
            if (read == -1) break
            total += read
        }
        return total
    }

    private fun formatFriendlyTransferError(error: Exception, isReceiver: Boolean): String {
        val raw = error.message.orEmpty()
        return when {
            raw.contains("storage space", ignoreCase = true) || raw.contains("ENOSPC", ignoreCase = true) ->
                if (raw.isNotBlank()) raw else "Insufficient storage space to complete the transfer."
            raw.contains("Corrupted chunk", ignoreCase = true) || raw.contains("SHA-256", ignoreCase = true) ->
                raw
            error is java.net.SocketTimeoutException ->
                "Connection timed out. Tap Resume to continue from the last verified chunk."
            error is java.net.ConnectException ->
                "Could not connect to the other device. Make sure both devices are on the same Wi-Fi or hotspot."
            error is EOFException ->
                if (isReceiver) "Sender disconnected unexpectedly. Saved progress can be resumed."
                else "Receiver disconnected unexpectedly. Tap Resume to continue."
            raw.isNotBlank() -> raw
            else -> "Connection interrupted. Tap Resume to continue from the last verified chunk."
        }
    }

    private fun emitProgress(snapshot: TransferProgressSnapshot) {
        _progress.value = snapshot
        val now = System.currentTimeMillis()
        if (snapshot.state == TransferState.TRANSFERRING && now - lastProgressNotificationMs > 450L) {
            lastProgressNotificationMs = now
            LinkUpShareTransferService.startOrUpdate(appContext, snapshot)
        }
    }

    private fun updateFileProgress(
        list: MutableList<FileTransferItemProgress>,
        fileId: String,
        transform: (FileTransferItemProgress) -> FileTransferItemProgress
    ) {
        val idx = list.indexOfFirst { it.fileId == fileId }
        if (idx >= 0) {
            list[idx] = transform(list[idx])
        }
    }

    private fun saveReceiveCheckpoint(
        transferId: String,
        peerName: String,
        peerIp: String,
        map: Map<String, FileChunkCheckpoint>
    ) {
        checkpointStore.saveCheckpoint(
            TransferResumeRecord(
                transferId = transferId,
                direction = TransferDirection.RECEIVE.name,
                peerName = peerName,
                peerIp = peerIp,
                peerPort = _boundPort.value,
                sessionPin = _sessionPin.value,
                chunkSizeBytes = WIRE_CHUNK_BYTES,
                fileCheckpoints = map
            )
        )
    }

    private fun saveSendCheckpoint(
        transferId: String,
        peer: DiscoveredPeer,
        map: Map<String, FileChunkCheckpoint>
    ) {
        checkpointStore.saveCheckpoint(
            TransferResumeRecord(
                transferId = transferId,
                direction = TransferDirection.SEND.name,
                peerName = peer.deviceName,
                peerIp = peer.ipAddress,
                peerPort = peer.port,
                sessionPin = peer.sessionPin,
                chunkSizeBytes = WIRE_CHUNK_BYTES,
                fileCheckpoints = map
            )
        )
    }

    private fun computeFraction(done: Long, total: Long): Float {
        if (total <= 0L) return 0f
        return (done.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
    }

    private fun summarizeNames(items: List<FileManifestItem>): String {
        if (items.isEmpty()) return ""
        return if (items.size == 1) items.first().fileName
        else "${items.first().fileName} +${items.size - 1} more"
    }

    private fun buildManifestJson(manifest: FileManifest): JSONObject {
        val arr = JSONArray()
        manifest.items.forEach { item ->
            arr.put(JSONObject().apply {
                put("fileId", item.fileId)
                put("fileName", item.fileName)
                put("declaredSizeBytes", item.declaredSizeBytes)
                put("mimeType", item.mimeType)
                put("relativePath", item.relativePath)
            })
        }
        return JSONObject().apply {
            put("transferId", manifest.transferId)
            put("senderDeviceName", manifest.senderDeviceName)
            put("senderDeviceId", manifest.senderDeviceId)
            put("totalBytes", manifest.totalBytes)
            put("sessionId", manifest.sessionId)
            put("expiresAtEpochMs", manifest.expiresAtEpochMs)
            put("chunkSizeBytes", manifest.chunkSizeBytes)
            put("items", arr)
        }
    }

    private fun parseManifestJson(raw: String): FileManifest {
        val json = JSONObject(raw)
        val arr = json.getJSONArray("items")
        val items = mutableListOf<FileManifestItem>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            items.add(
                FileManifestItem(
                    fileId = o.getString("fileId"),
                    fileName = o.getString("fileName"),
                    declaredSizeBytes = o.getLong("declaredSizeBytes"),
                    mimeType = o.optString("mimeType", "*/*"),
                    relativePath = o.optString("relativePath", "")
                )
            )
        }
        return FileManifest(
            transferId = json.getString("transferId"),
            senderDeviceName = json.optString("senderDeviceName", "Nearby Device"),
            senderDeviceId = json.optString("senderDeviceId", ""),
            mode = TransferMode.NEARBY_WIFI,
            items = items,
            totalBytes = json.optLong("totalBytes", items.sumOf { it.declaredSizeBytes }),
            sessionId = json.optString("sessionId", ""),
            expiresAtEpochMs = json.optLong("expiresAtEpochMs", 0L),
            chunkSizeBytes = json.optInt("chunkSizeBytes", WIRE_CHUNK_BYTES)
        )
    }

    private suspend fun recordHistory(
        transferId: String,
        direction: TransferDirection,
        peerName: String,
        peerAddress: String,
        fileCount: Int,
        totalBytes: Long,
        bytesTransferred: Long,
        summary: String,
        state: TransferState,
        failureReason: String? = null,
        durationMs: Long = 0L
    ) {
        runCatching {
            historyRepository.recordTransfer(
                TransferRecordEntity(
                    transferId = transferId,
                    direction = direction.name,
                    mode = TransferMode.NEARBY_WIFI.name,
                    peerName = peerName,
                    peerAddress = peerAddress,
                    fileCount = fileCount,
                    totalBytes = totalBytes,
                    bytesTransferred = bytesTransferred,
                    fileNamesSummary = summary,
                    state = state.name,
                    failureReason = failureReason,
                    verifiedChecksum = state == TransferState.COMPLETED,
                    durationMs = durationMs
                )
            )
        }
    }

    private class SpeedTracker(initialBytes: Long) {
        private var startTimeMs = System.currentTimeMillis()
        private var baseBytes = initialBytes
        private var lastSampleMs = startTimeMs
        private var lastBytes = initialBytes
        private var smoothedSpeed = 0L

        fun sample(currentBytes: Long, totalBytes: Long): Pair<Long, Long?> {
            val now = System.currentTimeMillis()
            val dtMs = (now - lastSampleMs).coerceAtLeast(1L)
            if (dtMs >= 200L || currentBytes >= totalBytes) {
                val instantSpeed = ((currentBytes - lastBytes) * 1000L) / dtMs
                smoothedSpeed = if (smoothedSpeed == 0L) instantSpeed
                else ((smoothedSpeed * 7L) + (instantSpeed * 3L)) / 10L
                lastSampleMs = now
                lastBytes = currentBytes
            }
            val elapsedTotal = (now - startTimeMs).coerceAtLeast(1L)
            val fallbackSpeed = ((currentBytes - baseBytes) * 1000L) / elapsedTotal
            val speed = maxOf(smoothedSpeed, fallbackSpeed, 0L)
            val remaining = (totalBytes - currentBytes).coerceAtLeast(0L)
            val eta = if (speed > 0L) remaining / speed else null
            return speed to eta
        }
    }
}
