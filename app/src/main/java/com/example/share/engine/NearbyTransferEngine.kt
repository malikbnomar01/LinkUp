package com.example.share.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.OpenableColumns
import com.example.data.local.AppDatabase
import com.example.data.local.FileConflictAction
import com.example.data.local.FileManagerRepository
import com.example.data.local.LinkupStorageManager
import com.example.data.local.TransferHistoryRepository
import com.example.data.local.TransferRecordEntity
import com.example.share.model.DiscoveredPeer
import com.example.share.model.FileConflictPrompt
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
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.util.UUID
import kotlin.coroutines.resume

class NearbyTransferEngine(
    private val context: Context,
    private val historyRepository: TransferHistoryRepository,
    private val scope: CoroutineScope
) {

    companion object {
        const val DEFAULT_PORT = 8989
        const val UDP_DISCOVERY_PORT = 8990
        const val NSD_SERVICE_TYPE = "_linkupshare._tcp."
        const val PROTOCOL_VERSION = 1
        const val MAGIC_HEADER = "LINKUP_SHARE_V1"
        const val CHUNK_SIZE = 64 * 1024 // 64 KB streaming buffer
    }

    private val appContext = context.applicationContext
    private val fileRepository: FileManagerRepository by lazy {
        FileManagerRepository(appContext, AppDatabase.getDatabase(appContext).indexedFileDao())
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

    private val _pendingFileConflict = MutableStateFlow<FileConflictPrompt?>(null)
    val pendingFileConflict: StateFlow<FileConflictPrompt?> = _pendingFileConflict.asStateFlow()

    private val _lastCompletedManifest = MutableStateFlow<FileManifest?>(null)
    val lastCompletedManifest: StateFlow<FileManifest?> = _lastCompletedManifest.asStateFlow()

    private val _localIp = MutableStateFlow(computeLocalIpAddress())
    val localIp: StateFlow<String> = _localIp.asStateFlow()

    private val _boundPort = MutableStateFlow(DEFAULT_PORT)
    val boundPort: StateFlow<Int> = _boundPort.asStateFlow()

    private val _sessionPin = MutableStateFlow(generateSessionPin())
    val sessionPin: StateFlow<String> = _sessionPin.asStateFlow()

    // Test/non-interactive hook: when null, user is interactively prompted on collision.
    @Volatile
    var defaultConflictPolicy: FileConflictAction? = null

    @Volatile
    var enforceSessionPinValidation: Boolean = false

    // Internal socket & service variables
    private var serverSocket: ServerSocket? = null
    private var udpBeaconSocket: DatagramSocket? = null
    private var activeSocket: Socket? = null
    private var transferJob: Job? = null
    private var discoveryJob: Job? = null
    private var advertisingJob: Job? = null
    private var udpBeaconJob: Job? = null

    private var nsdManager: NsdManager? = null
    private var nsdRegistrationListener: NsdManager.RegistrationListener? = null
    private var nsdDiscoveryListener: NsdManager.DiscoveryListener? = null
    private var registeredServiceName: String? = null

    private var acceptanceCallback: ((Boolean) -> Unit)? = null
    private var fileConflictCallback: ((FileConflictAction) -> Unit)? = null
    @Volatile
    private var sessionBulkConflictAction: FileConflictAction? = null

    private var _customDeviceName: String =
        "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"

    val deviceName: String
        get() = _customDeviceName

    fun updateDeviceName(name: String) {
        val trimmed = name.trim()
        if (trimmed.isNotBlank()) {
            _customDeviceName = trimmed
        }
    }

    fun getLocalIpAddress(): String {
        val ip = computeLocalIpAddress()
        _localIp.value = ip
        return ip
    }

    fun isLocalNetworkConnected(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork
            val caps = if (network != null) cm.getNetworkCapabilities(network) else null
            val hasTransport = caps != null && (
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI_AWARE)
                )
            hasTransport || computeLocalIpAddress() != "127.0.0.1"
        } catch (_: Exception) {
            computeLocalIpAddress() != "127.0.0.1"
        }
    }

    private fun computeLocalIpAddress(): String {
        try {
            val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            val ipInt = wifiManager?.connectionInfo?.ipAddress ?: 0
            if (ipInt != 0) {
                val formatted = formatIpv4Int(ipInt)
                if (formatted != "0.0.0.0" && formatted != "127.0.0.1") {
                    return formatted
                }
            }
        } catch (_: Exception) {
        }

        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            var candidateSiteLocal: String? = null
            var candidateOther: String? = null
            while (interfaces != null && interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        if (addr.isSiteLocalAddress) {
                            // Prefer wlan / ap interfaces over cellular/tun
                            if (iface.name.startsWith("wlan") || iface.name.startsWith("ap") || iface.name.startsWith("eth")) {
                                return host
                            }
                            if (candidateSiteLocal == null) candidateSiteLocal = host
                        } else if (candidateOther == null) {
                            candidateOther = host
                        }
                    }
                }
            }
            candidateSiteLocal ?: candidateOther ?: "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }

    private fun formatIpv4Int(ip: Int): String {
        return "${ip and 0xff}.${ip shr 8 and 0xff}.${ip shr 16 and 0xff}.${ip shr 24 and 0xff}"
    }

    private fun generateSessionPin(): String {
        return (100000 + SecureRandom().nextInt(900000)).toString()
    }

    // ==========================================
    // DISCOVERY & ADVERTISING (OFFLINE WI-FI)
    // ==========================================

    fun startDiscovery() {
        if (_isDiscovering.value) return
        _isDiscovering.value = true
        _transferState.value = TransferState.DISCOVERING
        _discoveredPeers.value = emptyList()
        val myIp = getLocalIpAddress()

        startNsdDiscovery()

        discoveryJob = scope.launch(Dispatchers.IO) {
            try {
                // Run UDP LAN broadcast discovery & parallel TCP /24 probe concurrently
                val udpJob = launch { discoverPeersViaUdpBroadcast(myIp) }
                val tcpJob = launch { discoverPeersViaTcpSubnetProbe(myIp) }
                joinAll(udpJob, tcpJob)
            } catch (_: Exception) {
            } finally {
                _isDiscovering.value = false
                if (_transferState.value == TransferState.DISCOVERING) {
                    _transferState.value = TransferState.IDLE
                }
            }
        }
    }

    fun stopDiscovery() {
        _isDiscovering.value = false
        stopNsdDiscovery()
        discoveryJob?.cancel()
        discoveryJob = null
        if (_transferState.value == TransferState.DISCOVERING) {
            _transferState.value = TransferState.IDLE
        }
    }

    private fun startNsdDiscovery() {
        try {
            val manager = (appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager) ?: return
            nsdManager = manager
            stopNsdDiscovery()

            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    if (!serviceInfo.serviceType.contains("linkupshare")) return
                    if (registeredServiceName != null && serviceInfo.serviceName == registeredServiceName) return
                    @Suppress("DEPRECATION")
                    try {
                        manager.resolveService(
                            serviceInfo,
                            object : NsdManager.ResolveListener {
                                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                                override fun onServiceResolved(resolved: NsdServiceInfo) {
                                    @Suppress("DEPRECATION")
                                    val host = resolved.host?.hostAddress ?: return
                                    val port = resolved.port
                                    if (host == _localIp.value && _isAdvertising.value && port == _boundPort.value) return
                                    val friendlyName = resolved.serviceName
                                        .removePrefix("LinkUp_")
                                        .substringBeforeLast('_')
                                        .ifBlank { "LinkUp Device" }
                                    upsertDiscoveredPeer(
                                        DiscoveredPeer(
                                            deviceId = "$host:$port",
                                            deviceName = friendlyName,
                                            ipAddress = host,
                                            port = port,
                                            transportType = TransferMode.NEARBY_WIFI
                                        )
                                    )
                                }
                            }
                        )
                    } catch (_: Exception) {
                    }
                }

                override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    try { manager.stopServiceDiscovery(this) } catch (_: Exception) {}
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                    try { manager.stopServiceDiscovery(this) } catch (_: Exception) {}
                }
            }
            nsdDiscoveryListener = listener
            manager.discoverServices(NSD_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
            // Robolectric / unsupported NSD environments safely continue with UDP/TCP probe
        }
    }

    private fun stopNsdDiscovery() {
        val listener = nsdDiscoveryListener ?: return
        nsdDiscoveryListener = null
        try {
            nsdManager?.stopServiceDiscovery(listener)
        } catch (_: Exception) {
        }
    }

    private fun discoverPeersViaUdpBroadcast(myIp: String) {
        val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = try {
            wifi?.createMulticastLock("LinkUpShareDiscovery")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
            null
        }
        try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 350
                val payload = "LINKUP_DISCOVER".toByteArray(Charsets.UTF_8)
                val targets = linkedSetOf("255.255.255.255")
                if (myIp.contains('.')) {
                    targets.add("${myIp.substringBeforeLast('.')}.255")
                }
                for (target in targets) {
                    try {
                        val addr = InetAddress.getByName(target)
                        socket.send(DatagramPacket(payload, payload.size, addr, UDP_DISCOVERY_PORT))
                    } catch (_: Exception) {
                    }
                }
                val deadline = System.currentTimeMillis() + 2200L
                val buf = ByteArray(1024)
                while (System.currentTimeMillis() < deadline && _isDiscovering.value) {
                    try {
                        val resp = DatagramPacket(buf, buf.size)
                        socket.receive(resp)
                        val text = String(resp.data, 0, resp.length, Charsets.UTF_8).trim()
                        if (text.startsWith("LINKUP_BEACON|")) {
                            val parts = text.split("|")
                            val peerName = parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: "LinkUp Device"
                            val peerPort = parts.getOrNull(2)?.toIntOrNull() ?: DEFAULT_PORT
                            val peerIp = resp.address?.hostAddress ?: continue
                            if (peerIp == myIp && _isAdvertising.value && peerPort == _boundPort.value) continue
                            upsertDiscoveredPeer(
                                DiscoveredPeer(
                                    deviceId = "$peerIp:$peerPort",
                                    deviceName = peerName,
                                    ipAddress = peerIp,
                                    port = peerPort,
                                    transportType = TransferMode.NEARBY_WIFI
                                )
                            )
                        }
                    } catch (_: SocketTimeoutException) {
                        // Continue waiting until deadline
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                if (lock?.isHeld == true) lock.release()
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun discoverPeersViaTcpSubnetProbe(baseIp: String) = withContext(Dispatchers.IO) {
        if (baseIp == "127.0.0.1" || !baseIp.contains('.')) return@withContext
        val subnet = baseIp.substringBeforeLast('.')
        val myLastOctet = baseIp.substringAfterLast('.').toIntOrNull() ?: 0
        val semaphore = Semaphore(24)

        val jobs = (1..254).mapNotNull { octet ->
            if (octet == myLastOctet) return@mapNotNull null
            launch {
                semaphore.withPermit {
                    if (!isActive || !_isDiscovering.value) return@withPermit
                    val testIp = "$subnet.$octet"
                    try {
                        Socket().use { probeSocket ->
                            probeSocket.connect(InetSocketAddress(testIp, DEFAULT_PORT), 120)
                            probeSocket.soTimeout = 500
                            val dos = DataOutputStream(probeSocket.getOutputStream())
                            val dis = DataInputStream(probeSocket.getInputStream())
                            dos.writeUTF("PROBE_HELLO")
                            dos.flush()
                            val response = dis.readUTF()
                            if (response.startsWith("LINKUP_PEER:")) {
                                val raw = response.substringAfter("LINKUP_PEER:")
                                val name = raw.substringBefore("|")
                                val peerPort = raw.substringAfter("|", DEFAULT_PORT.toString()).toIntOrNull() ?: DEFAULT_PORT
                                upsertDiscoveredPeer(
                                    DiscoveredPeer(
                                        deviceId = "$testIp:$peerPort",
                                        deviceName = name.ifBlank { "LinkUp Device" },
                                        ipAddress = testIp,
                                        port = peerPort,
                                        transportType = TransferMode.NEARBY_WIFI
                                    )
                                )
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }
        jobs.joinAll()
    }

    private fun upsertDiscoveredPeer(peer: DiscoveredPeer) {
        synchronized(_discoveredPeers) {
            val current = _discoveredPeers.value.toMutableList()
            current.removeAll { it.ipAddress == peer.ipAddress && it.port == peer.port }
            current.add(0, peer)
            _discoveredPeers.value = current
        }
    }

    fun addManualPeer(
        ipAddress: String,
        name: String = "LinkUp Device",
        port: Int = DEFAULT_PORT,
        sessionPin: String = ""
    ) {
        val peer = DiscoveredPeer(
            deviceId = "$ipAddress:$port",
            deviceName = name.ifBlank { "LinkUp Device" },
            ipAddress = ipAddress.trim(),
            port = port,
            transportType = TransferMode.NEARBY_WIFI,
            pinRequired = sessionPin.isNotBlank(),
            sessionPin = sessionPin
        )
        upsertDiscoveredPeer(peer)
    }

    // ==========================================
    // RECEIVER (ADVERTISE & RECEIVE)
    // ==========================================

    fun startAdvertising(preferredPort: Int = DEFAULT_PORT) {
        if (_isAdvertising.value) return
        _isAdvertising.value = true
        _localIp.value = computeLocalIpAddress()
        _sessionPin.value = generateSessionPin()

        val boundSocket = try {
            ServerSocket(preferredPort)
        } catch (_: Exception) {
            try {
                ServerSocket(0)
            } catch (_: Exception) {
                _isAdvertising.value = false
                return
            }
        }
        serverSocket = boundSocket
        _boundPort.value = boundSocket.localPort

        registerNsdService(boundSocket.localPort)
        startUdpBeaconResponder(boundSocket.localPort)

        advertisingJob = scope.launch(Dispatchers.IO) {
            try {
                while (isActive && _isAdvertising.value) {
                    try {
                        val socket = boundSocket.accept()
                        handleIncomingConnection(socket)
                    } catch (_: Exception) {
                        if (!_isAdvertising.value) break
                    }
                }
            } finally {
                if (!_isAdvertising.value) {
                    try { boundSocket.close() } catch (_: Exception) {}
                }
            }
        }
    }

    private fun registerNsdService(port: Int) {
        try {
            val manager = (appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager) ?: return
            nsdManager = manager
            val serviceName = "LinkUp_${deviceName.replace(Regex("[^A-Za-z0-9 ]"), "").take(20)}_$port"
            val info = NsdServiceInfo().apply {
                this.serviceName = serviceName
                this.serviceType = NSD_SERVICE_TYPE
                this.port = port
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(nsdServiceInfo: NsdServiceInfo) {
                    registeredServiceName = nsdServiceInfo.serviceName
                }
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceUnregistered(arg0: NsdServiceInfo) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            }
            nsdRegistrationListener = listener
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
        }
    }

    private fun startUdpBeaconResponder(port: Int) {
        udpBeaconJob?.cancel()
        udpBeaconJob = scope.launch(Dispatchers.IO) {
            try {
                DatagramSocket(UDP_DISCOVERY_PORT).use { socket ->
                    udpBeaconSocket = socket
                    socket.broadcast = true
                    val buf = ByteArray(512)
                    while (isActive && _isAdvertising.value) {
                        val packet = DatagramPacket(buf, buf.size)
                        socket.receive(packet)
                        val msg = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                        if (msg == "LINKUP_DISCOVER") {
                            val replyBytes = "LINKUP_BEACON|$deviceName|$port".toByteArray(Charsets.UTF_8)
                            val reply = DatagramPacket(replyBytes, replyBytes.size, packet.address, packet.port)
                            socket.send(reply)
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                udpBeaconSocket = null
            }
        }
    }

    fun stopAdvertising() {
        _isAdvertising.value = false
        try {
            nsdRegistrationListener?.let { nsdManager?.unregisterService(it) }
        } catch (_: Exception) {}
        nsdRegistrationListener = null
        registeredServiceName = null
        try { udpBeaconSocket?.close() } catch (_: Exception) {}
        udpBeaconSocket = null
        udpBeaconJob?.cancel()
        udpBeaconJob = null
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
        advertisingJob?.cancel()
        advertisingJob = null
    }

    private suspend fun handleIncomingConnection(socket: Socket) = withContext(Dispatchers.IO) {
        sessionBulkConflictAction = null
        try {
            val dis = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val dos = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

            val header = dis.readUTF()
            if (header == "PROBE_HELLO") {
                dos.writeUTF("LINKUP_PEER:$deviceName|${_boundPort.value}")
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

            val manifestJson = dis.readUTF()
            val manifest = parseManifestJson(manifestJson)

            if (enforceSessionPinValidation &&
                manifest.sessionPin.isNotBlank() &&
                manifest.sessionPin != _sessionPin.value
            ) {
                dos.writeUTF("ERROR:INVALID_PIN")
                dos.flush()
                _transferState.value = TransferState.REJECTED
                recordHistory(manifest, TransferDirection.RECEIVE, TransferState.REJECTED, "Invalid QR session PIN")
                socket.close()
                return@withContext
            }

            val rootDir = LinkupStorageManager.getLinkupRootDirectory(appContext)
            if (!SafeStorageHelper.hasAvailableSpace(rootDir, manifest.totalBytes)) {
                dos.writeUTF("ERROR:INSUFFICIENT_SPACE")
                dos.flush()
                _transferState.value = TransferState.FAILED
                _progress.value = _progress.value.copy(
                    state = TransferState.FAILED,
                    statusMessage = "Not enough free device storage to receive files."
                )
                socket.close()
                return@withContext
            }

            _pendingIncomingManifest.value = manifest
            _transferState.value = TransferState.AWAITING_ACCEPTANCE

            val userAccepted = suspendCancellableCoroutine<Boolean> { continuation ->
                acceptanceCallback = { accepted ->
                    if (continuation.isActive) {
                        continuation.resume(accepted)
                    }
                }
            }

            if (!userAccepted) {
                dos.writeUTF("REJECTED")
                dos.flush()
                _transferState.value = TransferState.REJECTED
                recordHistory(manifest, TransferDirection.RECEIVE, TransferState.REJECTED, "User declined incoming files")
                socket.close()
                return@withContext
            }

            dos.writeUTF("ACCEPTED")
            dos.flush()
            _transferState.value = TransferState.TRANSFERRING

            LinkupStorageManager.ensureLinkupStructure(appContext)
            var totalBytesTransferred = 0L
            val startTime = System.currentTimeMillis()
            var speedLastSampleTime = startTime
            var bytesSinceLastSample = 0L
            var currentSpeed = 0L
            val updatedItems = mutableListOf<FileManifestItem>()
            val buffer = ByteArray(CHUNK_SIZE)

            for ((index, item) in manifest.items.withIndex()) {
                val targetDir = LinkupStorageManager.getDestinationDirectoryForFile(
                    context = appContext,
                    fileName = item.fileName,
                    mimeType = item.mimeType,
                    isDownload = false
                )
                val cleanName = LinkupStorageManager.sanitizeFileName(item.fileName)
                val existingCandidate = File(targetDir, cleanName)

                val chosenAction = if (existingCandidate.exists()) {
                    sessionBulkConflictAction
                        ?: defaultConflictPolicy
                        ?: promptUserForFileConflict(
                            FileConflictPrompt(
                                fileName = cleanName,
                                targetFolderDisplay = LinkupStorageManager.formatReadableLocation(appContext, targetDir),
                                existingFileSizeBytes = existingCandidate.length(),
                                remainingDuplicateHint = (manifest.items.size - 1 - index) > 0
                            )
                        )
                } else {
                    FileConflictAction.RENAME
                }

                val destFile = LinkupStorageManager.resolveDestinationWithPolicy(
                    targetDir = targetDir,
                    rawFileName = cleanName,
                    action = chosenAction
                )
                val targetSize = item.declaredSizeBytes

                if (destFile == null) {
                    // Drain this file's bytes from socket so remaining files align cleanly
                    var skippedBytes = 0L
                    while (skippedBytes < targetSize) {
                        val toSkip = minOf(buffer.size.toLong(), targetSize - skippedBytes).toInt()
                        val count = dis.read(buffer, 0, toSkip)
                        if (count == -1) break
                        skippedBytes += count
                        totalBytesTransferred += count
                    }
                    updatedItems.add(
                        item.copy(
                            status = "SKIPPED",
                            bytesTransferred = 0L,
                            failureReason = "Skipped to preserve existing file"
                        )
                    )
                    continue
                }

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

                var fileBytesRead = 0L
                FileOutputStream(destFile).use { fos ->
                    while (fileBytesRead < targetSize) {
                        val toRead = minOf(buffer.size.toLong(), targetSize - fileBytesRead).toInt()
                        val count = dis.read(buffer, 0, toRead)
                        if (count == -1) break
                        fos.write(buffer, 0, count)
                        fileBytesRead += count
                        totalBytesTransferred += count
                        bytesSinceLastSample += count

                        val now = System.currentTimeMillis()
                        val delta = now - speedLastSampleTime
                        if (delta >= 400 && manifest.totalBytes > 0L) {
                            currentSpeed = (bytesSinceLastSample * 1000L) / delta
                            val remainingBytes = maxOf(0L, manifest.totalBytes - totalBytesTransferred)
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
                }

                _transferState.value = TransferState.VERIFYING
                val isCompleteSize = fileBytesRead == targetSize
                val isChecksumValid = if (item.sha256Checksum.isNotBlank()) {
                    FileIntegrityVerifier.verifyChecksum(destFile, item.sha256Checksum)
                } else {
                    true
                }
                val isVerified = isCompleteSize && isChecksumValid

                if (isVerified) {
                    LinkupStorageManager.notifyFileCreated(appContext, destFile, fileRepository)
                }

                updatedItems.add(
                    item.copy(
                        localFilePath = destFile.absolutePath,
                        status = if (isVerified) "VERIFIED" else "FAILED",
                        bytesTransferred = fileBytesRead,
                        failureReason = when {
                            !isCompleteSize -> "Incomplete transfer ($fileBytesRead / $targetSize bytes)"
                            !isChecksumValid -> "SHA-256 verification mismatch"
                            else -> null
                        }
                    )
                )
            }

            val verifiedCount = updatedItems.count { it.status == "VERIFIED" }
            val skippedCount = updatedItems.count { it.status == "SKIPPED" }
            val finalState = when {
                verifiedCount == updatedItems.size -> TransferState.COMPLETED
                verifiedCount > 0 -> TransferState.PARTIALLY_COMPLETED
                skippedCount == updatedItems.size -> TransferState.CANCELLED
                else -> TransferState.FAILED
            }

            _transferState.value = finalState
            val completedManifest = manifest.copy(items = updatedItems)
            _lastCompletedManifest.value = completedManifest
            _progress.value = _progress.value.copy(
                state = finalState,
                progressPercentage = 1f,
                verifiedFilesCount = verifiedCount,
                statusMessage = when (finalState) {
                    TransferState.COMPLETED -> "Received & organized $verifiedCount file(s) in Linkup."
                    TransferState.PARTIALLY_COMPLETED -> "Completed with $verifiedCount/${updatedItems.size} file(s) saved."
                    TransferState.CANCELLED -> "Transfer skipped to keep existing files."
                    else -> "Transfer verification failed."
                }
            )

            dos.writeUTF(if (finalState == TransferState.COMPLETED) "TRANSFER_FINISHED" else "TRANSFER_PARTIAL")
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
                statusMessage = "Transfer failed: ${e.message ?: "Connection lost"}"
            )
        } finally {
            _pendingIncomingManifest.value = null
            _pendingFileConflict.value = null
            acceptanceCallback = null
            fileConflictCallback = null
            try { socket.close() } catch (_: Exception) {}
            activeSocket = null
        }
    }

    private suspend fun promptUserForFileConflict(prompt: FileConflictPrompt): FileConflictAction {
        _pendingFileConflict.value = prompt
        return suspendCancellableCoroutine { continuation ->
            fileConflictCallback = { action ->
                if (continuation.isActive) {
                    continuation.resume(action)
                }
            }
        }
    }

    fun resolveFileConflict(action: FileConflictAction, applyToRemaining: Boolean = false) {
        if (applyToRemaining) {
            sessionBulkConflictAction = action
        }
        _pendingFileConflict.value = null
        fileConflictCallback?.invoke(action)
        fileConflictCallback = null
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

        _transferState.value = TransferState.CONNECTING
        _progress.value = TransferProgressSnapshot(
            transferId = "",
            totalFiles = items.size,
            totalBytes = items.sumOf { it.declaredSizeBytes },
            state = TransferState.CONNECTING,
            statusMessage = "Connecting to ${peer.deviceName}..."
        )

        transferJob = scope.launch(Dispatchers.IO) {
            var socket: Socket? = null
            try {
                _transferState.value = TransferState.PREPARING
                val preparedItems = items.map { item ->
                    val resolvedSize = resolveItemSizeBytes(item)
                    val checksum = if (item.sha256Checksum.isBlank()) {
                        openItemInputStream(item)?.use { stream ->
                            FileIntegrityVerifier.calculateSha256(stream)
                        }.orEmpty()
                    } else {
                        item.sha256Checksum
                    }
                    item.copy(
                        declaredSizeBytes = resolvedSize,
                        sha256Checksum = checksum
                    )
                }

                val manifest = FileManifest(
                    transferId = UUID.randomUUID().toString(),
                    senderDeviceName = deviceName,
                    senderDeviceId = getLocalIpAddress(),
                    receiverDeviceName = peer.deviceName,
                    mode = peer.transportType,
                    items = preparedItems,
                    sessionPin = peer.sessionPin
                )

                _progress.value = _progress.value.copy(
                    transferId = manifest.transferId,
                    totalBytes = manifest.totalBytes,
                    state = TransferState.CONNECTING,
                    statusMessage = "Connecting to ${peer.deviceName}..."
                )

                socket = Socket()
                socket.connect(InetSocketAddress(peer.ipAddress, peer.port), 5000)
                activeSocket = socket

                val dos = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                val dis = DataInputStream(BufferedInputStream(socket.getInputStream()))

                dos.writeUTF(MAGIC_HEADER)
                dos.flush()
                dos.writeUTF(serializeManifestToJson(manifest))
                dos.flush()

                _transferState.value = TransferState.AWAITING_ACCEPTANCE
                _progress.value = _progress.value.copy(
                    state = TransferState.AWAITING_ACCEPTANCE,
                    statusMessage = "Waiting for ${peer.deviceName} to accept..."
                )

                socket.soTimeout = 45000
                val response = dis.readUTF()
                socket.soTimeout = 0

                if (response != "ACCEPTED") {
                    val rejectedState = if (response.startsWith("ERROR:")) TransferState.FAILED else TransferState.REJECTED
                    val msg = when (response) {
                        "ERROR:INVALID_PIN" -> "QR pairing PIN mismatch. Rescan receiver's QR code."
                        "ERROR:INSUFFICIENT_SPACE" -> "Receiver does not have enough free storage space."
                        else -> "Transfer declined by ${peer.deviceName}"
                    }
                    _transferState.value = rejectedState
                    _lastCompletedManifest.value = manifest
                    _progress.value = _progress.value.copy(state = rejectedState, statusMessage = msg)
                    recordHistory(manifest, TransferDirection.SEND, rejectedState, msg)
                    return@launch
                }

                _transferState.value = TransferState.TRANSFERRING
                var totalBytesTransferred = 0L
                val startTime = System.currentTimeMillis()
                var speedLastSampleTime = startTime
                var bytesSinceLastSample = 0L
                var currentSpeed = 0L
                val buffer = ByteArray(CHUNK_SIZE)
                val updatedItems = mutableListOf<FileManifestItem>()

                for ((index, item) in preparedItems.withIndex()) {
                    _progress.value = _progress.value.copy(
                        currentFileName = item.fileName,
                        currentFileIndex = index + 1,
                        state = TransferState.TRANSFERRING,
                        statusMessage = "Sending ${item.fileName} (${index + 1}/${preparedItems.size})"
                    )

                    val stream = openItemInputStream(item)
                    if (stream == null) {
                        updatedItems.add(
                            item.copy(
                                status = "FAILED",
                                bytesTransferred = 0L,
                                failureReason = "Source file inaccessible"
                            )
                        )
                        continue
                    }

                    var fileBytesRead = 0L
                    stream.use { input ->
                        var count: Int
                        while (input.read(buffer).also { count = it } != -1) {
                            dos.write(buffer, 0, count)
                            fileBytesRead += count
                            totalBytesTransferred += count
                            bytesSinceLastSample += count

                            val now = System.currentTimeMillis()
                            val delta = now - speedLastSampleTime
                            if (delta >= 400 && manifest.totalBytes > 0L) {
                                currentSpeed = (bytesSinceLastSample * 1000L) / delta
                                val remainingBytes = maxOf(0L, manifest.totalBytes - totalBytesTransferred)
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
                    }
                    dos.flush()
                    updatedItems.add(item.copy(status = "VERIFIED", bytesTransferred = fileBytesRead))
                }

                val finishAck = dis.readUTF()
                val allSent = updatedItems.all { it.status == "VERIFIED" }
                val finalState = when {
                    finishAck == "TRANSFER_FINISHED" && allSent -> TransferState.COMPLETED
                    updatedItems.any { it.status == "VERIFIED" } -> TransferState.PARTIALLY_COMPLETED
                    else -> TransferState.FAILED
                }

                _transferState.value = finalState
                val finalManifest = manifest.copy(items = updatedItems)
                _lastCompletedManifest.value = finalManifest
                _progress.value = _progress.value.copy(
                    state = finalState,
                    progressPercentage = 1f,
                    verifiedFilesCount = updatedItems.count { it.status == "VERIFIED" },
                    statusMessage = if (finalState == TransferState.COMPLETED) {
                        "Sent successfully to ${peer.deviceName}!"
                    } else {
                        "Transfer finished with status: ${finalState.name}"
                    }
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
                    statusMessage = "Transfer failed: ${e.message ?: "Connection failed"}"
                )
            } finally {
                try { socket?.close() } catch (_: Exception) {}
                activeSocket = null
            }
        }
    }

    private fun openItemInputStream(item: FileManifestItem): InputStream? {
        val localPath = item.localFilePath
        if (!localPath.isNullOrBlank()) {
            val f = File(localPath)
            if (f.exists() && f.isFile && f.canRead()) {
                return FileInputStream(f)
            }
        }
        val uriStr = item.localUriString
        if (!uriStr.isNullOrBlank()) {
            return try {
                appContext.contentResolver.openInputStream(Uri.parse(uriStr))
            } catch (_: Exception) {
                null
            }
        }
        return null
    }

    private fun resolveItemSizeBytes(item: FileManifestItem): Long {
        if (item.declaredSizeBytes > 0L) return item.declaredSizeBytes
        val localPath = item.localFilePath
        if (!localPath.isNullOrBlank()) {
            val f = File(localPath)
            if (f.exists() && f.isFile) return f.length()
        }
        val uriStr = item.localUriString
        if (!uriStr.isNullOrBlank()) {
            try {
                val uri = Uri.parse(uriStr)
                appContext.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (idx >= 0) {
                            val queried = cursor.getLong(idx)
                            if (queried > 0L) return queried
                        }
                    }
                }
                openItemInputStream(item)?.use { stream ->
                    var total = 0L
                    val buf = ByteArray(8192)
                    var read = stream.read(buf)
                    while (read != -1) {
                        total += read
                        read = stream.read(buf)
                    }
                    return total
                }
            } catch (_: Exception) {
            }
        }
        return 0L
    }

    fun cancelTransfer() {
        transferJob?.cancel()
        transferJob = null
        try { activeSocket?.close() } catch (_: Exception) {}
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
        _pendingFileConflict.value = null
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
        root.put("sessionPin", manifest.sessionPin)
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
            mode = try { TransferMode.valueOf(root.getString("mode")) } catch (_: Exception) { TransferMode.NEARBY_WIFI },
            items = itemsList,
            totalBytes = root.optLong("totalBytes", itemsList.sumOf { it.declaredSizeBytes }),
            sessionPin = root.optString("sessionPin", ""),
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
                    verifiedChecksum = manifest.items.isNotEmpty() && manifest.items.all { it.status == "VERIFIED" },
                    timestamp = System.currentTimeMillis(),
                    durationMs = durationMs
                )
            )
        } catch (_: Exception) {
        }
    }
}
