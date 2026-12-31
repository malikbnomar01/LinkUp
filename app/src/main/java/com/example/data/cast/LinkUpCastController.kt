package com.example.data.cast

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.example.R
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata as CastSdkMediaMetadata
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.ArrayDeque

/**
 * Standalone VIP Cast controller supporting real device discovery and media casting for
 * Videos, Pictures, and Music across:
 * - Google Cast (MediaRouter + Cast SDK + RemoteMediaClient for images)
 * - DLNA / UPnP MediaRenderers (SSDP discovery + SOAP AVTransport/RenderingControl)
 * - Wireless Display / Miracast (DisplayManager + real Presentation + ExoPlayer/Bitmap)
 *
 * Never creates fake or simulated devices, and never reports connected/playing unless the
 * underlying operation actually succeeds.
 */
@OptIn(UnstableApi::class)
class LinkUpCastController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val isVipAllowedProvider: () -> Boolean,
    private val mediaServer: CastLocalMediaServer = CastLocalMediaServer(context.applicationContext, scope),
    private val dlnaClient: DlnaDiscoveryAndClient = DlnaDiscoveryAndClient()
) {
    private val appContext = context.applicationContext
    private val _state = MutableStateFlow(
        CastSessionState(
            isMiracastSupported = detectMiracastSupport(),
            isOnWifi = isOnWifiOrEthernet(),
            volume = readSystemMusicVolume()
        )
    )
    val state: StateFlow<CastSessionState> = _state.asStateFlow()

    private var castContext: CastContext? = null
    private var castPlayer: CastPlayer? = null
    private var mediaRouter: MediaRouter? = null
    private var routeSelector: MediaRouteSelector? = null
    private var nsdManager: NsdManager? = null
    private var displayManager: DisplayManager? = null
    private var connectivityManager: ConnectivityManager? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private var initialized = false
    private var routerDiscoveryActive = false
    private var nsdDiscoveryActive = false
    private var displayListenerRegistered = false
    private var networkCallbackRegistered = false
    private var sessionListenerRegistered = false

    private var progressJob: Job? = null
    private var dlnaDiscoveryJob: Job? = null
    private var connectTimeoutJob: Job? = null
    private var seekDebounceJob: Job? = null
    private var pendingSeekMs: Long = -1L

    private val nsdDiscoveredDevices = LinkedHashMap<String, CastDevice>()
    private val dlnaDiscoveredDevices = LinkedHashMap<String, CastDevice>()
    private val nsdResolveQueue = ArrayDeque<NsdServiceInfo>()
    private var nsdResolving = false
    private var consecutiveDlnaPollFailures = 0

    private var pendingMediaItem: CastMediaItem? = null
    private var pendingQueue: List<CastMediaItem> = emptyList()
    private var pendingQueueIndex: Int = -1

    private val miracastHelper by lazy {
        MiracastPresentationHelper(
            context = appContext,
            scope = scope,
            onPlayingChanged = { playing ->
                if (_state.value.connectedDevice?.protocol.isDisplayProtocol()) {
                    _state.value = _state.value.copy(isPlaying = playing)
                }
            },
            onPositionUpdated = { pos, dur ->
                if (_state.value.connectedDevice?.protocol.isDisplayProtocol()) {
                    _state.value = _state.value.copy(
                        positionMs = pos,
                        durationMs = if (dur > 0L) dur else _state.value.durationMs
                    )
                }
            },
            onMediaError = { msg ->
                _state.value = _state.value.copy(
                    isPlaying = false,
                    errorMessage = msg
                )
            },
            onDisplayDisconnected = {
                if (_state.value.connectedDevice?.protocol.isDisplayProtocol()) {
                    _state.value = _state.value.copy(
                        connectedDevice = null,
                        connectingDeviceId = null,
                        isPlaying = false,
                        positionMs = 0L,
                        statusMessage = appContext.getString(R.string.cast_session_ended)
                    )
                    refreshDevices()
                }
            }
        )
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            scope.launch(Dispatchers.Main.immediate) {
                val wifiReady = isOnWifiOrEthernet()
                if (wifiReady && !_state.value.isOnWifi) {
                    val wifiErr = appContext.getString(R.string.cast_error_wifi_required)
                    _state.value = _state.value.copy(
                        isOnWifi = true,
                        errorMessage = if (_state.value.errorMessage == wifiErr) null else _state.value.errorMessage
                    )
                    if (_state.value.isDiscovering && isVipAllowedProvider()) {
                        startNetworkDiscovery()
                    }
                    refreshDevices()
                }
            }
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            scope.launch(Dispatchers.Main.immediate) {
                val wifiReady = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                    isOnWifiOrEthernet()
                if (wifiReady != _state.value.isOnWifi) {
                    if (wifiReady) {
                        val wifiErr = appContext.getString(R.string.cast_error_wifi_required)
                        _state.value = _state.value.copy(
                            isOnWifi = true,
                            errorMessage = if (_state.value.errorMessage == wifiErr) null else _state.value.errorMessage
                        )
                        if (_state.value.isDiscovering && isVipAllowedProvider()) {
                            startNetworkDiscovery()
                        }
                        refreshDevices()
                    } else {
                        handleWifiLost()
                    }
                }
            }
        }

        override fun onLost(network: Network) {
            scope.launch(Dispatchers.Main.immediate) {
                if (!isOnWifiOrEthernet()) {
                    handleWifiLost()
                }
            }
        }
    }

    private val sessionManagerListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {
            val targetName = runCatching { session.castDevice?.friendlyName }.getOrNull()
                ?: _state.value.connectedDevice?.name
                ?: appContext.getString(R.string.cast_default_device_name)
            _state.value = _state.value.copy(
                connectingDeviceId = session.castDevice?.deviceId ?: _state.value.connectingDeviceId,
                errorMessage = null,
                statusMessage = appContext.getString(R.string.cast_connecting_to, targetName)
            )
        }

        override fun onSessionStarted(session: CastSession, sessionId: String) {
            cancelConnectTimeout()
            onCastSessionActive(session)
        }

        override fun onSessionStartFailed(session: CastSession, error: Int) {
            cancelConnectTimeout()
            mediaServer.stop()
            val name = runCatching { session.castDevice?.friendlyName }.getOrNull()
                ?: _state.value.connectedDevice?.name
                ?: appContext.getString(R.string.cast_default_device_name)
            _state.value = _state.value.copy(
                connectedDevice = null,
                connectingDeviceId = null,
                isPlaying = false,
                errorMessage = appContext.getString(
                    R.string.cast_error_connect_failed,
                    name,
                    "Cast error ($error)"
                )
            )
            refreshDevices()
        }

        override fun onSessionEnding(session: CastSession) = Unit

        override fun onSessionEnded(session: CastSession, error: Int) {
            cancelConnectTimeout()
            stopProgressPolling()
            mediaServer.stop()
            pendingMediaItem = null
            pendingQueue = emptyList()
            pendingQueueIndex = -1
            _state.value = _state.value.copy(
                connectedDevice = null,
                connectingDeviceId = null,
                isPlaying = false,
                positionMs = 0L,
                errorMessage = if (error != 0) {
                    appContext.getString(R.string.cast_error_playback_failed)
                } else {
                    _state.value.errorMessage
                },
                statusMessage = appContext.getString(R.string.cast_session_ended)
            )
            refreshDevices()
        }

        override fun onSessionResuming(session: CastSession, sessionId: String) {
            _state.value = _state.value.copy(
                connectingDeviceId = session.castDevice?.deviceId ?: _state.value.connectingDeviceId
            )
        }

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
            cancelConnectTimeout()
            onCastSessionActive(session)
        }

        override fun onSessionResumeFailed(session: CastSession, error: Int) {
            cancelConnectTimeout()
            stopProgressPolling()
            mediaServer.stop()
            _state.value = _state.value.copy(
                connectedDevice = null,
                connectingDeviceId = null,
                isPlaying = false,
                errorMessage = appContext.getString(R.string.cast_error_playback_failed)
            )
            refreshDevices()
        }

        override fun onSessionSuspended(session: CastSession, reason: Int) {
            stopProgressPolling()
            _state.value = _state.value.copy(
                isPlaying = false,
                statusMessage = appContext.getString(R.string.cast_session_ended)
            )
        }
    }

    private val routerCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshDevices()
        }

        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshDevices()
        }

        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshDevices()
        }

        override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
            refreshDevices()
        }

        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
            val connected = _state.value.connectedDevice
            if (connected?.isMediaRouterRoute == true && connected.id == route.id) {
                cancelConnectTimeout()
                stopProgressPolling()
                mediaServer.stop()
                pendingMediaItem = null
                _state.value = _state.value.copy(
                    connectedDevice = null,
                    connectingDeviceId = null,
                    isPlaying = false,
                    positionMs = 0L
                )
            }
            refreshDevices()
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refreshDevices()
        override fun onDisplayRemoved(displayId: Int) {
            val active = _state.value.connectedDevice
            if (active != null && active.id == "display:$displayId") {
                miracastHelper.release()
                _state.value = _state.value.copy(
                    connectedDevice = null,
                    connectingDeviceId = null,
                    isPlaying = false,
                    positionMs = 0L,
                    statusMessage = appContext.getString(R.string.cast_session_ended)
                )
            }
            refreshDevices()
        }

        override fun onDisplayChanged(displayId: Int) = refreshDevices()
    }

    private val nsdDiscoveryListener = object : NsdManager.DiscoveryListener {
        override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
            nsdDiscoveryActive = false
        }

        override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {
            nsdDiscoveryActive = false
        }

        override fun onDiscoveryStarted(serviceType: String?) {
            nsdDiscoveryActive = true
        }

        override fun onDiscoveryStopped(serviceType: String?) {
            nsdDiscoveryActive = false
        }

        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            synchronized(nsdResolveQueue) {
                nsdResolveQueue.addLast(serviceInfo)
            }
            drainNextNsdResolve()
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
            val lostName = serviceInfo.serviceName.orEmpty().trim()
            if (lostName.isBlank()) return
            val cleanedLost = lostName.replace(Regex("-[0-9a-fA-F]{16,}$"), "")
            synchronized(nsdDiscoveredDevices) {
                nsdDiscoveredDevices.entries.removeAll { (_, dev) ->
                    dev.name.equals(lostName, ignoreCase = true) ||
                        dev.name.equals(cleanedLost, ignoreCase = true)
                }
            }
            scope.launch(Dispatchers.Main.immediate) {
                refreshDevices()
            }
        }
    }

    private fun drainNextNsdResolve() {
        val next: NsdServiceInfo
        synchronized(nsdResolveQueue) {
            if (nsdResolving || nsdResolveQueue.isEmpty()) return
            next = nsdResolveQueue.removeFirst()
            nsdResolving = true
        }
        val manager = nsdManager
        if (manager == null) {
            synchronized(nsdResolveQueue) { nsdResolving = false }
            return
        }
        runCatching {
            @Suppress("DEPRECATION")
            manager.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo?, errorCode: Int) {
                    synchronized(nsdResolveQueue) {
                        nsdResolving = false
                    }
                    if (errorCode == NsdManager.FAILURE_ALREADY_ACTIVE && info != null) {
                        scope.launch(Dispatchers.IO) {
                            delay(250L)
                            synchronized(nsdResolveQueue) { nsdResolveQueue.addFirst(info) }
                            drainNextNsdResolve()
                        }
                    } else {
                        drainNextNsdResolve()
                    }
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    synchronized(nsdResolveQueue) { nsdResolving = false }
                    val rawName = info.serviceName.orEmpty().trim()
                    val host = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        info.hostAddresses.firstOrNull()?.hostAddress
                    } else {
                        @Suppress("DEPRECATION")
                        info.host?.hostAddress
                    }
                    if (rawName.isNotBlank()) {
                        val friendlyName = cleanServiceName(rawName, info)
                        val key = "nsd:${host ?: friendlyName}:${info.port}"
                        val device = CastDevice(
                            id = key,
                            name = friendlyName,
                            deviceType = resolveDeviceType(info),
                            protocol = CastProtocol.GOOGLE_CAST,
                            description = host.orEmpty(),
                            status = CastConnectionStatus.AVAILABLE,
                            hostAddress = host,
                            port = info.port.takeIf { it > 0 },
                            supportsRemoteControls = true,
                            isMediaRouterRoute = false
                        )
                        synchronized(nsdDiscoveredDevices) {
                            nsdDiscoveredDevices[key] = device
                        }
                        scope.launch(Dispatchers.Main.immediate) {
                            refreshDevices()
                        }
                    }
                    drainNextNsdResolve()
                }
            })
        }.onFailure {
            synchronized(nsdResolveQueue) { nsdResolving = false }
            drainNextNsdResolve()
        }
    }

    private fun onCastSessionActive(session: CastSession) {
        val deviceName = runCatching { session.castDevice?.friendlyName }.getOrNull()
            ?: _state.value.connectedDevice?.name
            ?: appContext.getString(R.string.cast_default_device_name)
        val deviceId = runCatching { session.castDevice?.deviceId }.getOrNull()
            ?: _state.value.connectedDevice?.id
            ?: "cast_session"
        val vol = runCatching { session.volume.toFloat().coerceIn(0f, 1f) }.getOrNull()
            ?: _state.value.volume
        val muted = runCatching { session.isMute }.getOrNull() ?: false

        val dev = CastDevice(
            id = deviceId,
            name = deviceName,
            deviceType = appContext.getString(R.string.cast_type_google_cast),
            protocol = CastProtocol.GOOGLE_CAST,
            status = CastConnectionStatus.CONNECTED,
            supportsRemoteControls = true,
            isMediaRouterRoute = true
        )

        _state.value = _state.value.copy(
            connectedDevice = dev,
            connectingDeviceId = null,
            volume = vol,
            isMuted = muted,
            errorMessage = null,
            statusMessage = appContext.getString(R.string.cast_connected_to, deviceName)
        )

        val pending = pendingMediaItem
        if (pending != null) {
            loadMediaOnCastPlayer(pending, pendingQueue, pendingQueueIndex)
        }
        startProgressPolling()
        refreshDevices()
    }

    private fun ensureInitialized(): Boolean {
        if (initialized) return castContext != null && mediaRouter != null
        initialized = true
        connectivityManager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        displayManager = appContext.getSystemService(DisplayManager::class.java)
        nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
        registerNetworkCallbackIfNeeded()

        return try {
            val selector = MediaRouteSelector.Builder()
                .addControlCategory(
                    CastMediaControlIntent.categoryForCast(
                        CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID
                    )
                )
                .build()
            routeSelector = selector
            mediaRouter = MediaRouter.getInstance(appContext)

            val ctx = CastContext.getSharedInstance(appContext)
            castContext = ctx
            val player = CastPlayer(ctx)
            castPlayer = player

            if (!sessionListenerRegistered) {
                runCatching {
                    ctx.sessionManager.addSessionManagerListener(sessionManagerListener, CastSession::class.java)
                    sessionListenerRegistered = true
                }
            }

            player.setSessionAvailabilityListener(object : SessionAvailabilityListener {
                override fun onCastSessionAvailable() {
                    val session = runCatching { ctx.sessionManager.currentCastSession }.getOrNull()
                    if (session != null) {
                        cancelConnectTimeout()
                        onCastSessionActive(session)
                    }
                }

                override fun onCastSessionUnavailable() {
                    if (_state.value.connectedDevice?.protocol == CastProtocol.GOOGLE_CAST) {
                        cancelConnectTimeout()
                        stopProgressPolling()
                        mediaServer.stop()
                        pendingMediaItem = null
                        pendingQueue = emptyList()
                        pendingQueueIndex = -1
                        _state.value = _state.value.copy(
                            connectedDevice = null,
                            connectingDeviceId = null,
                            isPlaying = false,
                            positionMs = 0L,
                            statusMessage = appContext.getString(R.string.cast_session_ended)
                        )
                        refreshDevices()
                    }
                }
            })

            player.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (_state.value.connectedDevice?.protocol == CastProtocol.GOOGLE_CAST) {
                        _state.value = _state.value.copy(isPlaying = isPlaying)
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (_state.value.connectedDevice?.protocol != CastProtocol.GOOGLE_CAST) return
                    when (playbackState) {
                        Player.STATE_ENDED -> {
                            _state.value = _state.value.copy(isPlaying = false)
                        }
                        Player.STATE_READY -> {
                            val dur = player.duration.takeIf { it > 0L } ?: _state.value.durationMs
                            _state.value = _state.value.copy(
                                durationMs = dur,
                                isPlaying = player.isPlaying
                            )
                        }
                        else -> Unit
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (_state.value.connectedDevice?.protocol == CastProtocol.GOOGLE_CAST) {
                        _state.value = _state.value.copy(
                            isPlaying = false,
                            errorMessage = error.localizedMessage
                                ?: appContext.getString(R.string.cast_error_playback_failed)
                        )
                    }
                }
            })

            _state.value = _state.value.copy(isCastFrameworkAvailable = true)
            true
        } catch (_: Throwable) {
            _state.value = _state.value.copy(
                isCastFrameworkAvailable = false,
                isMiracastSupported = detectMiracastSupport()
            )
            false
        }
    }

    private fun requireVip(): Boolean {
        if (isVipAllowedProvider()) return true
        // Stop any active session immediately when VIP expires or is revoked
        if (_state.value.isConnected || _state.value.isConnecting) {
            disconnectInternal(notifyDisconnected = false)
        }
        stopDiscovery()
        _state.value = _state.value.copy(
            isDiscovering = false,
            errorMessage = appContext.getString(R.string.cast_vip_required_error)
        )
        return false
    }

    fun startDiscovery() {
        if (!requireVip()) return

        val wifiReady = isOnWifiOrEthernet()
        val castReady = ensureInitialized()

        if (castReady) {
            val router = mediaRouter
            val selector = routeSelector
            if (router != null && selector != null && !routerDiscoveryActive) {
                runCatching {
                    router.addCallback(
                        selector,
                        routerCallback,
                        MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN or
                            MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY
                    )
                    routerDiscoveryActive = true
                }
            }
        }

        if (!displayListenerRegistered) {
            runCatching {
                displayManager?.registerDisplayListener(displayListener, null)
                displayListenerRegistered = true
            }
        }

        if (wifiReady) {
            startNetworkDiscovery()
        } else {
            stopNetworkDiscovery()
        }

        refreshDevices()
        _state.value = _state.value.copy(
            isDiscovering = true,
            isOnWifi = wifiReady,
            isMiracastSupported = detectMiracastSupport(),
            errorMessage = if (!wifiReady) appContext.getString(R.string.cast_error_wifi_required) else null
        )
    }

    private fun startNetworkDiscovery() {
        acquireMulticastLock()

        if (!nsdDiscoveryActive) {
            runCatching {
                nsdManager?.discoverServices(
                    "_googlecast._tcp.",
                    NsdManager.PROTOCOL_DNS_SD,
                    nsdDiscoveryListener
                )
            }
        }

        if (dlnaDiscoveryJob?.isActive != true) {
            dlnaDiscoveryJob = scope.launch(Dispatchers.IO) {
                dlnaClient.discoverRenderers { device ->
                    synchronized(dlnaDiscoveredDevices) {
                        dlnaDiscoveredDevices[device.id] = device
                    }
                    scope.launch(Dispatchers.Main.immediate) {
                        refreshDevices()
                    }
                }
            }
        }
    }

    private fun stopNetworkDiscovery() {
        dlnaDiscoveryJob?.cancel()
        dlnaDiscoveryJob = null
        synchronized(nsdResolveQueue) {
            nsdResolveQueue.clear()
        }
        stopNsdDiscovery()
        releaseMulticastLock()
    }

    private fun handleWifiLost() {
        stopNetworkDiscovery()
        val connected = _state.value.connectedDevice
        if (connected != null && !connected.protocol.isDisplayProtocol()) {
            cancelConnectTimeout()
            stopProgressPolling()
            mediaServer.stop()
            pendingMediaItem = null
            pendingQueue = emptyList()
            pendingQueueIndex = -1
            runCatching { castPlayer?.stop() }
            runCatching { castContext?.sessionManager?.endCurrentSession(false) }
            _state.value = _state.value.copy(
                isOnWifi = false,
                connectedDevice = null,
                connectingDeviceId = null,
                isPlaying = false,
                positionMs = 0L,
                errorMessage = appContext.getString(R.string.cast_error_wifi_required)
            )
        } else {
            _state.value = _state.value.copy(
                isOnWifi = false,
                errorMessage = appContext.getString(R.string.cast_error_wifi_required)
            )
        }
        refreshDevices()
    }

    fun refreshDevices() {
        val wifiReady = isOnWifiOrEthernet()
        val connectedId = _state.value.connectedDevice?.id
        val connectingId = _state.value.connectingDeviceId
        val result = mutableListOf<CastDevice>()
        val seenNames = mutableSetOf<String>()
        val seenHosts = mutableSetOf<String>()

        // 1. Real Google Cast routes via MediaRouter
        val router = mediaRouter
        val selector = routeSelector
        if (router != null && selector != null) {
            val routes = runCatching {
                router.routes.filter { route ->
                    !route.isDefault && route.isEnabled && route.matchesSelector(selector)
                }
            }.getOrDefault(emptyList())

            routes.forEach { route ->
                val isConnected = route.id == connectedId && _state.value.isConnected
                val isConnecting = route.id == connectingId
                val status = when {
                    isConnected -> CastConnectionStatus.CONNECTED
                    isConnecting -> CastConnectionStatus.CONNECTING
                    else -> CastConnectionStatus.AVAILABLE
                }
                result += CastDevice(
                    id = route.id,
                    name = route.name,
                    deviceType = route.description?.takeIf { it.isNotBlank() }
                        ?: appContext.getString(R.string.cast_type_google_cast),
                    protocol = CastProtocol.GOOGLE_CAST,
                    description = route.description.orEmpty(),
                    status = status,
                    supportsRemoteControls = true,
                    isMediaRouterRoute = true
                )
                seenNames += route.name.lowercase()
            }
        }

        // 2. Active Wireless Display / Miracast presentation displays
        val presentationDisplays = runCatching {
            displayManager?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
        }.getOrNull().orEmpty()

        presentationDisplays.forEach { display ->
            val id = "display:${display.displayId}"
            val name = display.name.orEmpty().ifBlank {
                appContext.getString(R.string.cast_type_wireless_display)
            }
            val isConnected = id == connectedId && _state.value.isConnected && miracastHelper.isConnectedTo(display.displayId)
            result += CastDevice(
                id = id,
                name = name,
                deviceType = appContext.getString(R.string.cast_type_miracast),
                protocol = CastProtocol.MIRACAST,
                description = appContext.getString(R.string.cast_wireless_display_connected_desc),
                status = if (isConnected) CastConnectionStatus.CONNECTED else CastConnectionStatus.AVAILABLE,
                supportsRemoteControls = true,
                isMediaRouterRoute = false
            )
            seenNames += name.lowercase()
        }

        // 3. Real DLNA / UPnP MediaRenderers discovered via SSDP
        val dlnaSnapshot = synchronized(dlnaDiscoveredDevices) { dlnaDiscoveredDevices.values.toList() }
        dlnaSnapshot.forEach { dev ->
            val hostKey = dev.hostAddress?.lowercase()
            val isConnected = dev.id == connectedId && _state.value.isConnected
            val isConnecting = dev.id == connectingId
            val status = when {
                isConnected -> CastConnectionStatus.CONNECTED
                isConnecting -> CastConnectionStatus.CONNECTING
                else -> CastConnectionStatus.AVAILABLE
            }
            result += dev.copy(status = status)
            seenNames += dev.name.lowercase()
            if (!hostKey.isNullOrBlank()) seenHosts += hostKey
        }

        // 4. Supplemental NSD (_googlecast._tcp.) receivers not yet matched by MediaRouter or DLNA
        val nsdSnapshot = synchronized(nsdDiscoveredDevices) { nsdDiscoveredDevices.values.toList() }
        nsdSnapshot.forEach { dev ->
            val hostKey = dev.hostAddress?.lowercase()
            val alreadyListed = dev.name.lowercase() in seenNames ||
                (!hostKey.isNullOrBlank() && hostKey in seenHosts)
            if (!alreadyListed) {
                val status = when {
                    dev.id == connectedId && _state.value.isConnected -> CastConnectionStatus.CONNECTED
                    dev.id == connectingId -> CastConnectionStatus.CONNECTING
                    else -> CastConnectionStatus.AVAILABLE
                }
                result += dev.copy(status = status)
                seenNames += dev.name.lowercase()
            }
        }

        _state.value = _state.value.copy(
            isOnWifi = wifiReady,
            devices = result,
            isMiracastSupported = detectMiracastSupport()
        )
    }

    fun refreshScan() {
        if (!requireVip()) return
        stopNetworkDiscovery()
        synchronized(nsdDiscoveredDevices) { nsdDiscoveredDevices.clear() }
        synchronized(dlnaDiscoveredDevices) { dlnaDiscoveredDevices.clear() }
        _state.value = _state.value.copy(errorMessage = null, statusMessage = null)
        startDiscovery()
    }

    fun connectToDevice(device: CastDevice) {
        if (!requireVip()) return

        when (device.protocol) {
            CastProtocol.MIRACAST, CastProtocol.WIRELESS_DISPLAY -> {
                val displayId = device.id.removePrefix("display:").toIntOrNull()
                val display = displayId?.let { runCatching { displayManager?.getDisplay(it) }.getOrNull() }
                if (display == null) {
                    _state.value = _state.value.copy(
                        connectingDeviceId = null,
                        connectedDevice = null,
                        errorMessage = appContext.getString(R.string.cast_error_device_unavailable, device.name)
                    )
                    refreshDevices()
                    return
                }
                // Tear down any previous Google Cast/DLNA session cleanly
                stopProgressPolling()
                mediaServer.stop()
                runCatching { castPlayer?.stop() }
                runCatching { castContext?.sessionManager?.endCurrentSession(true) }

                miracastHelper.connect(display)
                    .onSuccess {
                        val connected = device.copy(status = CastConnectionStatus.CONNECTED)
                        _state.value = _state.value.copy(
                            connectedDevice = connected,
                            connectingDeviceId = null,
                            volume = readSystemMusicVolume(),
                            errorMessage = null,
                            statusMessage = appContext.getString(R.string.cast_connected_to, device.name)
                        )
                        refreshDevices()
                    }
                    .onFailure { err ->
                        _state.value = _state.value.copy(
                            connectedDevice = null,
                            connectingDeviceId = null,
                            isPlaying = false,
                            errorMessage = appContext.getString(
                                R.string.cast_error_connect_failed,
                                device.name,
                                err.message ?: appContext.getString(R.string.cast_error_unknown)
                            )
                        )
                        refreshDevices()
                    }
            }

            CastProtocol.DLNA -> {
                if (!isOnWifiOrEthernet()) {
                    _state.value = _state.value.copy(
                        connectingDeviceId = null,
                        errorMessage = appContext.getString(R.string.cast_error_wifi_required)
                    )
                    return
                }
                if (device.avTransportControlUrl.isNullOrBlank()) {
                    _state.value = _state.value.copy(
                        connectingDeviceId = null,
                        errorMessage = appContext.getString(R.string.cast_error_device_unavailable, device.name)
                    )
                    return
                }
                // Tear down any previous session
                stopProgressPolling()
                miracastHelper.release()
                mediaServer.stop()
                runCatching { castPlayer?.stop() }
                runCatching { castContext?.sessionManager?.endCurrentSession(true) }

                _state.value = _state.value.copy(
                    connectingDeviceId = device.id,
                    connectedDevice = device.copy(status = CastConnectionStatus.CONNECTING),
                    errorMessage = null,
                    statusMessage = appContext.getString(R.string.cast_connecting_to, device.name)
                )

                scope.launch(Dispatchers.Main.immediate) {
                    val verifyResult = dlnaClient.getTransportInfo(device)
                    if (_state.value.connectingDeviceId != device.id) return@launch
                    verifyResult
                        .onSuccess {
                            val vol = dlnaClient.getVolume(device).getOrNull() ?: _state.value.volume
                            val muted = dlnaClient.getMute(device).getOrNull() ?: false
                            consecutiveDlnaPollFailures = 0
                            _state.value = _state.value.copy(
                                connectingDeviceId = null,
                                connectedDevice = device.copy(status = CastConnectionStatus.CONNECTED),
                                volume = vol,
                                isMuted = muted,
                                isPlaying = false,
                                positionMs = 0L,
                                errorMessage = null,
                                statusMessage = appContext.getString(R.string.cast_connected_to, device.name)
                            )
                            startProgressPolling()
                            refreshDevices()
                        }
                        .onFailure { err ->
                            _state.value = _state.value.copy(
                                connectingDeviceId = null,
                                connectedDevice = null,
                                isPlaying = false,
                                errorMessage = appContext.getString(
                                    R.string.cast_error_connect_failed,
                                    device.name,
                                    err.message ?: appContext.getString(R.string.cast_error_unknown)
                                )
                            )
                            refreshDevices()
                        }
                }
            }

            CastProtocol.GOOGLE_CAST -> {
                if (!isOnWifiOrEthernet()) {
                    _state.value = _state.value.copy(
                        connectingDeviceId = null,
                        errorMessage = appContext.getString(R.string.cast_error_wifi_required)
                    )
                    return
                }
                if (!ensureInitialized()) {
                    _state.value = _state.value.copy(
                        connectingDeviceId = null,
                        errorMessage = appContext.getString(R.string.cast_error_framework_unavailable)
                    )
                    return
                }
                val router = mediaRouter
                val matchingRoute = router?.routes?.firstOrNull { route ->
                    route.id == device.id ||
                        (!device.isMediaRouterRoute && route.name.equals(device.name, ignoreCase = true))
                }
                if (matchingRoute == null) {
                    _state.value = _state.value.copy(
                        connectingDeviceId = null,
                        errorMessage = appContext.getString(R.string.cast_error_device_unavailable, device.name)
                    )
                    refreshDevices()
                    return
                }

                // Tear down any active Miracast/DLNA session cleanly before selecting Cast route
                miracastHelper.release()
                stopProgressPolling()

                _state.value = _state.value.copy(
                    connectingDeviceId = device.id,
                    connectedDevice = device.copy(status = CastConnectionStatus.CONNECTING),
                    errorMessage = null,
                    statusMessage = appContext.getString(R.string.cast_connecting_to, device.name)
                )

                val currentSessionDeviceId = runCatching {
                    castContext?.sessionManager?.currentCastSession?.castDevice?.deviceId
                }.getOrNull()
                val selectedRouteId = runCatching { router.selectedRoute.id }.getOrNull()
                val isSameActiveSession = castPlayer?.isCastSessionAvailable == true &&
                    (currentSessionDeviceId == matchingRoute.id || selectedRouteId == matchingRoute.id)

                if (isSameActiveSession) {
                    cancelConnectTimeout()
                    _state.value = _state.value.copy(
                        connectingDeviceId = null,
                        connectedDevice = device.copy(status = CastConnectionStatus.CONNECTED),
                        statusMessage = appContext.getString(R.string.cast_connected_to, device.name)
                    )
                    startProgressPolling()
                    refreshDevices()
                } else {
                    startConnectTimeout(device)
                    runCatching {
                        router.selectRoute(matchingRoute)
                    }.onFailure { err ->
                        cancelConnectTimeout()
                        _state.value = _state.value.copy(
                            connectingDeviceId = null,
                            connectedDevice = null,
                            errorMessage = appContext.getString(
                                R.string.cast_error_connect_failed,
                                device.name,
                                err.message ?: appContext.getString(R.string.cast_error_unknown)
                            )
                        )
                        refreshDevices()
                    }
                }
            }
        }
    }

    private fun startConnectTimeout(device: CastDevice) {
        connectTimeoutJob?.cancel()
        connectTimeoutJob = scope.launch(Dispatchers.Main.immediate) {
            delay(CONNECT_TIMEOUT_MS)
            if (_state.value.connectingDeviceId == device.id && !_state.value.isConnected) {
                _state.value = _state.value.copy(
                    connectingDeviceId = null,
                    connectedDevice = null,
                    errorMessage = appContext.getString(
                        R.string.cast_error_connect_failed,
                        device.name,
                        appContext.getString(R.string.cast_error_unknown)
                    )
                )
                refreshDevices()
            }
        }
    }

    private fun cancelConnectTimeout() {
        connectTimeoutJob?.cancel()
        connectTimeoutJob = null
    }

    fun castMedia(item: CastMediaItem, queue: List<CastMediaItem> = listOf(item)) {
        if (!requireVip()) return

        val connected = _state.value.connectedDevice
        if (connected == null || connected.status != CastConnectionStatus.CONNECTED) {
            _state.value = _state.value.copy(
                errorMessage = appContext.getString(R.string.cast_error_connect_first)
            )
            return
        }

        val effectiveQueue = if (queue.isEmpty()) listOf(item) else queue
        val index = effectiveQueue.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
        pendingMediaItem = item
        pendingQueue = effectiveQueue
        pendingQueueIndex = index

        when (connected.protocol) {
            CastProtocol.MIRACAST, CastProtocol.WIRELESS_DISPLAY -> {
                miracastHelper.showMedia(item)
                    .onSuccess {
                        _state.value = _state.value.copy(
                            currentMedia = item,
                            mediaQueue = effectiveQueue,
                            currentQueueIndex = index,
                            isPlaying = false,
                            positionMs = 0L,
                            durationMs = item.durationMs,
                            errorMessage = null,
                            statusMessage = appContext.getString(R.string.cast_showing_on_display, item.title)
                        )
                    }
                    .onFailure { err ->
                        _state.value = _state.value.copy(
                            isPlaying = false,
                            errorMessage = err.message ?: appContext.getString(R.string.cast_error_playback_failed)
                        )
                    }
            }

            CastProtocol.DLNA -> loadMediaOnDlna(connected, item, effectiveQueue, index)

            CastProtocol.GOOGLE_CAST -> loadMediaOnCastPlayer(item, effectiveQueue, index)
        }
    }

    private fun loadMediaOnDlna(
        device: CastDevice,
        item: CastMediaItem,
        queue: List<CastMediaItem>,
        index: Int
    ) {
        if (!isOnWifiOrEthernet()) {
            _state.value = _state.value.copy(
                isPlaying = false,
                errorMessage = appContext.getString(R.string.cast_error_wifi_required)
            )
            return
        }
        val streamUrl = mediaServer.startForMedia(item)
        if (streamUrl == null) {
            _state.value = _state.value.copy(
                isPlaying = false,
                errorMessage = appContext.getString(R.string.cast_error_stream_failed)
            )
            return
        }

        scope.launch(Dispatchers.Main.immediate) {
            val setResult = dlnaClient.setAvTransportUri(device, streamUrl, item)
            if (setResult.isFailure) {
                mediaServer.stop()
                _state.value = _state.value.copy(
                    isPlaying = false,
                    errorMessage = setResult.exceptionOrNull()?.message
                        ?: appContext.getString(R.string.cast_error_playback_failed)
                )
                return@launch
            }
            val playResult = dlnaClient.play(device)
            if (playResult.isFailure && item.kind != CastMediaKind.PICTURE) {
                _state.value = _state.value.copy(
                    currentMedia = item,
                    mediaQueue = queue,
                    currentQueueIndex = index,
                    isPlaying = false,
                    positionMs = 0L,
                    durationMs = item.durationMs,
                    errorMessage = playResult.exceptionOrNull()?.message
                        ?: appContext.getString(R.string.cast_error_playback_failed)
                )
                return@launch
            }
            consecutiveDlnaPollFailures = 0
            _state.value = _state.value.copy(
                currentMedia = item,
                mediaQueue = queue,
                currentQueueIndex = index,
                isPlaying = item.kind != CastMediaKind.PICTURE && playResult.isSuccess,
                positionMs = 0L,
                durationMs = item.durationMs,
                errorMessage = null,
                statusMessage = appContext.getString(R.string.cast_casting_media, item.title)
            )
            startProgressPolling()
        }
    }

    private fun loadMediaOnCastPlayer(
        item: CastMediaItem,
        queue: List<CastMediaItem>,
        index: Int
    ) {
        if (!isOnWifiOrEthernet()) {
            _state.value = _state.value.copy(
                isPlaying = false,
                errorMessage = appContext.getString(R.string.cast_error_wifi_required)
            )
            return
        }
        val player = castPlayer
        if (player == null || !player.isCastSessionAvailable) {
            _state.value = _state.value.copy(
                errorMessage = appContext.getString(R.string.cast_error_session_not_ready)
            )
            return
        }

        val streamUrl = mediaServer.startForMedia(item)
        if (streamUrl == null) {
            _state.value = _state.value.copy(
                isPlaying = false,
                errorMessage = appContext.getString(R.string.cast_error_stream_failed)
            )
            return
        }

        val mime = item.mimeType.ifBlank { CastMediaItem.inferMimeType(item.extension, item.kind) }

        // Use RemoteMediaClient directly for pictures with STREAM_TYPE_NONE + MEDIA_TYPE_PHOTO
        if (item.kind == CastMediaKind.PICTURE) {
            val remoteClient = runCatching {
                castContext?.sessionManager?.currentCastSession?.remoteMediaClient
            }.getOrNull()
            if (remoteClient == null) {
                mediaServer.stop()
                _state.value = _state.value.copy(
                    errorMessage = appContext.getString(R.string.cast_error_session_not_ready)
                )
                return
            }
            runCatching {
                val meta = CastSdkMediaMetadata(CastSdkMediaMetadata.MEDIA_TYPE_PHOTO).apply {
                    putString(CastSdkMediaMetadata.KEY_TITLE, item.title)
                }
                val info = MediaInfo.Builder(streamUrl)
                    .setStreamType(MediaInfo.STREAM_TYPE_NONE)
                    .setContentType(mime)
                    .setMetadata(meta)
                    .build()
                val req = MediaLoadRequestData.Builder()
                    .setMediaInfo(info)
                    .setAutoplay(true)
                    .build()
                val pendingResult = remoteClient.load(req)
                pendingResult.setResultCallback { result ->
                    if (result.status.isSuccess) {
                        _state.value = _state.value.copy(
                            currentMedia = item,
                            mediaQueue = queue,
                            currentQueueIndex = index,
                            isPlaying = false,
                            positionMs = 0L,
                            durationMs = 0L,
                            errorMessage = null,
                            statusMessage = appContext.getString(R.string.cast_casting_media, item.title)
                        )
                    } else {
                        _state.value = _state.value.copy(
                            isPlaying = false,
                            errorMessage = result.status.statusMessage
                                ?: appContext.getString(R.string.cast_error_playback_failed)
                        )
                    }
                }
            }.onFailure { err ->
                mediaServer.stop()
                _state.value = _state.value.copy(
                    isPlaying = false,
                    errorMessage = err.message ?: appContext.getString(R.string.cast_error_playback_failed)
                )
            }
            return
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(item.title)
            .setDisplayTitle(item.title)
            .apply {
                if (item.kind == CastMediaKind.MUSIC && item.subtitle.isNotBlank()) {
                    setArtist(item.subtitle.substringBefore(" • ").trim())
                }
            }
            .build()

        val mediaItem = MediaItem.Builder()
            .setUri(streamUrl.toUri())
            .setMimeType(mime)
            .setMediaMetadata(metadata)
            .build()

        runCatching {
            player.setMediaItem(mediaItem, 0L)
            player.prepare()
            player.playWhenReady = true
            _state.value = _state.value.copy(
                currentMedia = item,
                mediaQueue = queue,
                currentQueueIndex = index,
                isPlaying = false,
                positionMs = 0L,
                durationMs = item.durationMs,
                errorMessage = null,
                statusMessage = appContext.getString(R.string.cast_casting_media, item.title)
            )
            startProgressPolling()
        }.onFailure { err ->
            mediaServer.stop()
            _state.value = _state.value.copy(
                isPlaying = false,
                errorMessage = err.message ?: appContext.getString(R.string.cast_error_playback_failed)
            )
        }
    }

    fun togglePlayPause() {
        if (!requireVip()) return
        val current = _state.value
        val device = current.connectedDevice ?: return
        if (current.currentMedia?.kind == CastMediaKind.PICTURE) return

        when (device.protocol) {
            CastProtocol.GOOGLE_CAST -> {
                val player = castPlayer ?: return
                if (!player.isCastSessionAvailable) {
                    _state.value = current.copy(
                        errorMessage = appContext.getString(R.string.cast_error_session_not_ready)
                    )
                    return
                }
                runCatching {
                    if (player.isPlaying) {
                        player.pause()
                    } else {
                        if (player.playbackState == Player.STATE_ENDED) {
                            player.seekTo(0L)
                        }
                        player.play()
                    }
                }.onFailure { err ->
                    _state.value = _state.value.copy(
                        errorMessage = err.message ?: appContext.getString(R.string.cast_error_playback_failed)
                    )
                }
            }

            CastProtocol.DLNA -> {
                val shouldPlay = !current.isPlaying
                scope.launch(Dispatchers.Main.immediate) {
                    val res = if (shouldPlay) dlnaClient.play(device) else dlnaClient.pause(device)
                    res.onSuccess {
                        _state.value = _state.value.copy(isPlaying = shouldPlay, errorMessage = null)
                    }.onFailure { err ->
                        _state.value = _state.value.copy(
                            errorMessage = err.message ?: appContext.getString(R.string.cast_error_playback_failed)
                        )
                    }
                }
            }

            CastProtocol.MIRACAST, CastProtocol.WIRELESS_DISPLAY -> {
                val playing = miracastHelper.togglePlayPause()
                if (playing != null) {
                    _state.value = _state.value.copy(isPlaying = playing)
                }
            }
        }
    }

    fun playPrevious() {
        if (!requireVip()) return
        val current = _state.value
        if (!current.hasPrevious) return
        val prevIndex = current.currentQueueIndex - 1
        val prevItem = current.mediaQueue.getOrNull(prevIndex) ?: return
        castMedia(prevItem, current.mediaQueue)
    }

    fun playNext() {
        if (!requireVip()) return
        val current = _state.value
        if (!current.hasNext) return
        val nextIndex = current.currentQueueIndex + 1
        val nextItem = current.mediaQueue.getOrNull(nextIndex) ?: return
        castMedia(nextItem, current.mediaQueue)
    }

    fun seekTo(positionMs: Long) {
        if (!requireVip()) return
        val current = _state.value
        val device = current.connectedDevice ?: return
        if (current.currentMedia?.kind == CastMediaKind.PICTURE) return
        val maxDur = current.durationMs
        val clamped = if (maxDur > 0L) positionMs.coerceIn(0L, maxDur) else positionMs.coerceAtLeast(0L)

        _state.value = current.copy(positionMs = clamped)
        pendingSeekMs = clamped
        seekDebounceJob?.cancel()
        seekDebounceJob = scope.launch(Dispatchers.Main.immediate) {
            delay(SEEK_DEBOUNCE_MS)
            val target = pendingSeekMs
            if (target < 0L) return@launch
            pendingSeekMs = -1L
            when (device.protocol) {
                CastProtocol.GOOGLE_CAST -> {
                    val player = castPlayer
                    if (player != null && player.isCastSessionAvailable) {
                        runCatching { player.seekTo(target) }
                            .onFailure { err ->
                                _state.value = _state.value.copy(
                                    errorMessage = err.message ?: appContext.getString(R.string.cast_error_playback_failed)
                                )
                            }
                    }
                }

                CastProtocol.DLNA -> {
                    dlnaClient.seek(device, target).onFailure { err ->
                        _state.value = _state.value.copy(
                            errorMessage = err.message ?: appContext.getString(R.string.cast_error_playback_failed)
                        )
                    }
                }

                CastProtocol.MIRACAST, CastProtocol.WIRELESS_DISPLAY -> {
                    miracastHelper.seekTo(target)
                }
            }
        }
    }

    fun setVolume(volume: Float) {
        if (!requireVip()) return
        val clamped = volume.coerceIn(0f, 1f)
        val connected = _state.value.connectedDevice ?: return
        when (connected.protocol) {
            CastProtocol.GOOGLE_CAST -> {
                val session = runCatching { castContext?.sessionManager?.currentCastSession }.getOrNull()
                if (session == null) {
                    _state.value = _state.value.copy(
                        errorMessage = appContext.getString(R.string.cast_error_session_not_ready)
                    )
                    return
                }
                runCatching {
                    session.volume = clamped.toDouble()
                    session.isMute = clamped == 0f
                }.onSuccess {
                    _state.value = _state.value.copy(volume = clamped, isMuted = clamped == 0f)
                }.onFailure { err ->
                    _state.value = _state.value.copy(
                        errorMessage = err.message ?: appContext.getString(R.string.cast_error_playback_failed)
                    )
                }
            }

            CastProtocol.DLNA -> {
                if (connected.renderingControlUrl.isNullOrBlank()) return
                scope.launch(Dispatchers.Main.immediate) {
                    dlnaClient.setVolume(connected, clamped)
                        .onSuccess {
                            val wantsMuted = clamped == 0f
                            val muteSynced = if (wantsMuted != _state.value.isMuted) {
                                dlnaClient.setMute(connected, wantsMuted).isSuccess
                            } else {
                                true
                            }
                            _state.value = _state.value.copy(
                                volume = clamped,
                                isMuted = if (muteSynced) wantsMuted else _state.value.isMuted
                            )
                        }
                        .onFailure { err ->
                            _state.value = _state.value.copy(
                                errorMessage = err.message ?: appContext.getString(R.string.cast_error_playback_failed)
                            )
                        }
                }
            }

            CastProtocol.MIRACAST, CastProtocol.WIRELESS_DISPLAY -> {
                runCatching {
                    val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    if (am != null) {
                        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, (clamped * max).toInt(), 0)
                    }
                    miracastHelper.setVolume(clamped)
                }.onSuccess {
                    _state.value = _state.value.copy(volume = clamped, isMuted = clamped == 0f)
                }.onFailure { err ->
                    _state.value = _state.value.copy(
                        errorMessage = err.message ?: appContext.getString(R.string.cast_error_playback_failed)
                    )
                }
            }
        }
    }

    fun toggleMute() {
        if (!requireVip()) return
        val nextMuted = !_state.value.isMuted
        val connected = _state.value.connectedDevice ?: return
        when (connected.protocol) {
            CastProtocol.GOOGLE_CAST -> {
                val session = runCatching { castContext?.sessionManager?.currentCastSession }.getOrNull()
                if (session == null) {
                    _state.value = _state.value.copy(
                        errorMessage = appContext.getString(R.string.cast_error_session_not_ready)
                    )
                    return
                }
                runCatching {
                    session.isMute = nextMuted
                }.onSuccess {
                    _state.value = _state.value.copy(isMuted = nextMuted)
                }.onFailure { err ->
                    _state.value = _state.value.copy(
                        errorMessage = err.message ?: appContext.getString(R.string.cast_error_playback_failed)
                    )
                }
            }

            CastProtocol.DLNA -> {
                if (connected.renderingControlUrl.isNullOrBlank()) return
                scope.launch(Dispatchers.Main.immediate) {
                    dlnaClient.setMute(connected, nextMuted)
                        .onSuccess {
                            _state.value = _state.value.copy(isMuted = nextMuted)
                        }
                        .onFailure { err ->
                            _state.value = _state.value.copy(
                                errorMessage = err.message ?: appContext.getString(R.string.cast_error_playback_failed)
                            )
                        }
                }
            }

            CastProtocol.MIRACAST, CastProtocol.WIRELESS_DISPLAY -> {
                runCatching {
                    val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    am?.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        if (nextMuted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE,
                        0
                    )
                    miracastHelper.setMuted(nextMuted, _state.value.volume)
                }.onSuccess {
                    _state.value = _state.value.copy(isMuted = nextMuted)
                }.onFailure { err ->
                    _state.value = _state.value.copy(
                        errorMessage = err.message ?: appContext.getString(R.string.cast_error_playback_failed)
                    )
                }
            }
        }
    }

    fun disconnect() {
        disconnectInternal(notifyDisconnected = true)
    }

    private fun disconnectInternal(notifyDisconnected: Boolean) {
        val active = _state.value.connectedDevice
        cancelConnectTimeout()
        seekDebounceJob?.cancel()
        seekDebounceJob = null
        pendingSeekMs = -1L
        stopProgressPolling()
        mediaServer.stop()
        pendingMediaItem = null
        pendingQueue = emptyList()
        pendingQueueIndex = -1

        if (active?.protocol == CastProtocol.DLNA) {
            scope.launch(Dispatchers.IO) {
                dlnaClient.stop(active)
            }
        }
        miracastHelper.release()
        runCatching { castPlayer?.stop() }
        runCatching { castContext?.sessionManager?.endCurrentSession(true) }
        runCatching { mediaRouter?.unselect(MediaRouter.UNSELECT_REASON_STOPPED) }

        _state.value = _state.value.copy(
            connectedDevice = null,
            connectingDeviceId = null,
            currentMedia = null,
            mediaQueue = emptyList(),
            currentQueueIndex = -1,
            isPlaying = false,
            positionMs = 0L,
            durationMs = 0L,
            errorMessage = if (notifyDisconnected) null else _state.value.errorMessage,
            statusMessage = if (notifyDisconnected) appContext.getString(R.string.cast_disconnected) else null
        )
        refreshDevices()
    }

    fun clearMessages() {
        _state.value = _state.value.copy(errorMessage = null, statusMessage = null)
    }

    fun openSystemCastSettings(activityContext: Context): Boolean {
        val intents = listOf(
            Intent(Settings.ACTION_CAST_SETTINGS),
            Intent("android.settings.WIFI_DISPLAY_SETTINGS"),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = intent.resolveActivity(activityContext.packageManager)
            if (resolved != null) {
                return runCatching {
                    activityContext.startActivity(intent)
                    true
                }.getOrDefault(false)
            }
        }
        return false
    }

    private fun startProgressPolling() {
        progressJob?.cancel()
        progressJob = scope.launch(Dispatchers.Main.immediate) {
            while (isActive && _state.value.isConnected) {
                val device = _state.value.connectedDevice ?: break
                when (device.protocol) {
                    CastProtocol.GOOGLE_CAST -> {
                        val player = castPlayer
                        if (player != null && player.isCastSessionAvailable) {
                            val dur = player.duration.takeIf { it > 0L } ?: _state.value.durationMs
                            val pos = player.currentPosition.coerceAtLeast(0L)
                            val session = runCatching { castContext?.sessionManager?.currentCastSession }.getOrNull()
                            val vol = runCatching { session?.volume?.toFloat()?.coerceIn(0f, 1f) }.getOrNull()
                                ?: _state.value.volume
                            val muted = runCatching { session?.isMute }.getOrNull() ?: _state.value.isMuted
                            _state.value = _state.value.copy(
                                positionMs = pos,
                                durationMs = dur,
                                isPlaying = player.isPlaying,
                                volume = vol,
                                isMuted = muted
                            )
                        }
                        delay(500L)
                    }

                    CastProtocol.DLNA -> {
                        val infoRes = dlnaClient.getTransportInfo(device)
                        if (infoRes.isFailure) {
                            consecutiveDlnaPollFailures++
                            if (consecutiveDlnaPollFailures >= MAX_DLNA_POLL_FAILURES) {
                                mediaServer.stop()
                                _state.value = _state.value.copy(
                                    connectedDevice = null,
                                    connectingDeviceId = null,
                                    isPlaying = false,
                                    errorMessage = appContext.getString(R.string.cast_error_device_unavailable, device.name)
                                )
                                refreshDevices()
                                break
                            }
                        } else {
                            consecutiveDlnaPollFailures = 0
                            val info = infoRes.getOrThrow()
                            if (info.hasError) {
                                _state.value = _state.value.copy(
                                    isPlaying = false,
                                    errorMessage = appContext.getString(R.string.cast_error_playback_failed)
                                )
                            } else {
                                val posInfo = dlnaClient.getPositionInfo(device).getOrNull()
                                val vol = if (!device.renderingControlUrl.isNullOrBlank()) {
                                    dlnaClient.getVolume(device).getOrNull() ?: _state.value.volume
                                } else _state.value.volume
                                val muted = if (!device.renderingControlUrl.isNullOrBlank()) {
                                    dlnaClient.getMute(device).getOrNull() ?: _state.value.isMuted
                                } else _state.value.isMuted
                                _state.value = _state.value.copy(
                                    isPlaying = info.isPlaying,
                                    positionMs = posInfo?.positionMs ?: _state.value.positionMs,
                                    durationMs = posInfo?.durationMs?.takeIf { it > 0L } ?: _state.value.durationMs,
                                    volume = vol,
                                    isMuted = muted
                                )
                            }
                        }
                        delay(1000L)
                    }

                    CastProtocol.MIRACAST, CastProtocol.WIRELESS_DISPLAY -> break
                }
            }
        }
    }

    private fun stopProgressPolling() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun stopNsdDiscovery() {
        if (nsdDiscoveryActive) {
            runCatching { nsdManager?.stopServiceDiscovery(nsdDiscoveryListener) }
            nsdDiscoveryActive = false
        }
    }

    private fun acquireMulticastLock() {
        runCatching {
            if (multicastLock == null) {
                val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                multicastLock = wifi?.createMulticastLock("linkup_cast_multicast")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) {
                multicastLock?.acquire()
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
    }

    private fun registerNetworkCallbackIfNeeded() {
        if (networkCallbackRegistered) return
        val cm = connectivityManager ?: return
        runCatching {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .build()
            cm.registerNetworkCallback(request, networkCallback)
            networkCallbackRegistered = true
        }
    }

    private fun unregisterNetworkCallback() {
        if (!networkCallbackRegistered) return
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
        networkCallbackRegistered = false
    }

    fun stopDiscovery() {
        if (routerDiscoveryActive) {
            runCatching { mediaRouter?.removeCallback(routerCallback) }
            routerDiscoveryActive = false
        }
        if (displayListenerRegistered) {
            runCatching { displayManager?.unregisterDisplayListener(displayListener) }
            displayListenerRegistered = false
        }
        stopNetworkDiscovery()
        _state.value = _state.value.copy(isDiscovering = false)
    }

    fun release() {
        stopDiscovery()
        cancelConnectTimeout()
        seekDebounceJob?.cancel()
        seekDebounceJob = null
        stopProgressPolling()
        unregisterNetworkCallback()
        if (sessionListenerRegistered) {
            runCatching {
                castContext?.sessionManager?.removeSessionManagerListener(
                    sessionManagerListener,
                    CastSession::class.java
                )
            }
            sessionListenerRegistered = false
        }
        miracastHelper.release()
        mediaServer.stop()
        runCatching { castPlayer?.release() }
        castPlayer = null
    }

    private fun detectMiracastSupport(): Boolean {
        val hasWifiDirect = appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)
        val hasCastSettings = Intent(Settings.ACTION_CAST_SETTINGS)
            .resolveActivity(appContext.packageManager) != null
        return hasWifiDirect || hasCastSettings
    }

    private fun readSystemMusicVolume(): Float {
        return runCatching {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return 0.7f
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            (am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max.toFloat()).coerceIn(0f, 1f)
        }.getOrDefault(0.7f)
    }

    private fun cleanServiceName(rawName: String, info: NsdServiceInfo): String {
        val friendlyAttr = runCatching {
            info.attributes["fn"]?.let { String(it, Charsets.UTF_8).trim() }
        }.getOrNull()
        if (!friendlyAttr.isNullOrBlank()) return friendlyAttr
        return rawName.replace(Regex("-[0-9a-fA-F]{16,}$"), "").ifBlank { rawName }
    }

    private fun resolveDeviceType(info: NsdServiceInfo): String {
        val model = runCatching {
            info.attributes["md"]?.let { String(it, Charsets.UTF_8).trim() }
        }.getOrNull()
        return model?.takeIf { it.isNotBlank() } ?: appContext.getString(R.string.cast_type_smart_tv)
    }

    private fun isOnWifiOrEthernet(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val net = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(net) ?: return false
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            } else {
                @Suppress("DEPRECATION")
                val info = cm.activeNetworkInfo
                @Suppress("DEPRECATION")
                info?.isConnected == true && info.type == ConnectivityManager.TYPE_WIFI
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun CastProtocol?.isDisplayProtocol(): Boolean =
        this == CastProtocol.MIRACAST || this == CastProtocol.WIRELESS_DISPLAY

    companion object {
        private const val CONNECT_TIMEOUT_MS = 20_000L
        private const val SEEK_DEBOUNCE_MS = 150L
        private const val MAX_DLNA_POLL_FAILURES = 3
    }
}
