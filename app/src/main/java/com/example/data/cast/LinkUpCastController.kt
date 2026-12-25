package com.example.data.cast

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import android.view.Display
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.example.R
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Standalone VIP Cast controller supporting real device discovery and media casting for
 * Videos, Pictures, and Music. Uses MediaRouter + Google Cast SDK when available, NSD
 * (_googlecast._tcp.) supplemental discovery, and real Android Wireless Display / Miracast
 * detection. Never creates fake or simulated devices.
 */
@OptIn(UnstableApi::class)
class LinkUpCastController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val isVipAllowedProvider: () -> Boolean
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

    private val mediaServer = CastLocalMediaServer(appContext, scope)
    private var castContext: CastContext? = null
    private var castPlayer: CastPlayer? = null
    private var mediaRouter: MediaRouter? = null
    private var routeSelector: MediaRouteSelector? = null
    private var nsdManager: NsdManager? = null
    private var displayManager: DisplayManager? = null

    private var initialized = false
    private var routerDiscoveryActive = false
    private var nsdDiscoveryActive = false
    private var displayListenerRegistered = false
    private var progressJob: Job? = null

    private val nsdDiscoveredDevices = LinkedHashMap<String, CastDevice>()
    private var pendingMediaItem: CastMediaItem? = null
    private var pendingQueue: List<CastMediaItem> = emptyList()
    private var pendingQueueIndex: Int = -1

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
                stopProgressPolling()
                mediaServer.stop()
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
                _state.value = _state.value.copy(
                    connectedDevice = null,
                    connectingDeviceId = null,
                    isPlaying = false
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
            val manager = nsdManager ?: return
            runCatching {
                manager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo?, errorCode: Int) = Unit

                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val rawName = info.serviceName.orEmpty().trim()
                        val host = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            info.hostAddresses.firstOrNull()?.hostAddress
                        } else {
                            @Suppress("DEPRECATION")
                            info.host?.hostAddress
                        }
                        if (rawName.isBlank()) return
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
                })
            }
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
            val name = serviceInfo.serviceName.orEmpty()
            synchronized(nsdDiscoveredDevices) {
                nsdDiscoveredDevices.entries.removeAll { (_, dev) ->
                    dev.name.equals(name, ignoreCase = true) ||
                        name.contains(dev.name, ignoreCase = true)
                }
            }
            scope.launch(Dispatchers.Main.immediate) {
                refreshDevices()
            }
        }
    }

    private fun ensureInitialized(): Boolean {
        if (initialized) return castContext != null && mediaRouter != null
        initialized = true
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
            nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
            displayManager = appContext.getSystemService(DisplayManager::class.java)

            val ctx = CastContext.getSharedInstance(appContext)
            castContext = ctx
            val player = CastPlayer(ctx)
            castPlayer = player

            player.setSessionAvailabilityListener(object : SessionAvailabilityListener {
                override fun onCastSessionAvailable() {
                    val session = runCatching { ctx.sessionManager.currentCastSession }.getOrNull()
                    val deviceName = runCatching { session?.castDevice?.friendlyName }.getOrNull()
                        ?: _state.value.connectedDevice?.name
                        ?: appContext.getString(R.string.cast_default_device_name)
                    val deviceId = runCatching { session?.castDevice?.deviceId }.getOrNull()
                        ?: _state.value.connectedDevice?.id
                        ?: "cast_session"
                    val vol = runCatching { session?.volume?.toFloat()?.coerceIn(0f, 1f) }.getOrNull()
                        ?: _state.value.volume
                    val muted = runCatching { session?.isMute }.getOrNull() ?: false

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

                override fun onCastSessionUnavailable() {
                    stopProgressPolling()
                    mediaServer.stop()
                    _state.value = _state.value.copy(
                        connectedDevice = null,
                        connectingDeviceId = null,
                        isPlaying = false,
                        positionMs = 0L,
                        statusMessage = appContext.getString(R.string.cast_session_ended)
                    )
                    refreshDevices()
                }
            })

            player.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.value = _state.value.copy(isPlaying = isPlaying)
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    _state.value = _state.value.copy(
                        isPlaying = false,
                        errorMessage = error.localizedMessage
                            ?: appContext.getString(R.string.cast_error_playback_failed)
                    )
                }
            })

            _state.value = _state.value.copy(isCastFrameworkAvailable = true)
            true
        } catch (_: Throwable) {
            // Even if Google Cast Play Services is unavailable on a device, keep Miracast / DisplayManager working
            displayManager = appContext.getSystemService(DisplayManager::class.java)
            nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
            _state.value = _state.value.copy(
                isCastFrameworkAvailable = false,
                isMiracastSupported = detectMiracastSupport()
            )
            false
        }
    }

    fun startDiscovery() {
        if (!isVipAllowedProvider()) {
            _state.value = _state.value.copy(
                isDiscovering = false,
                errorMessage = appContext.getString(R.string.cast_vip_required_error)
            )
            return
        }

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

        if (wifiReady && !nsdDiscoveryActive) {
            runCatching {
                nsdManager?.discoverServices(
                    "_googlecast._tcp.",
                    NsdManager.PROTOCOL_DNS_SD,
                    nsdDiscoveryListener
                )
            }
        }

        refreshDevices()
        _state.value = _state.value.copy(
            isDiscovering = true,
            isOnWifi = wifiReady,
            isMiracastSupported = detectMiracastSupport(),
            errorMessage = if (!wifiReady) appContext.getString(R.string.cast_error_wifi_required) else null
        )
    }

    fun refreshDevices() {
        val wifiReady = isOnWifiOrEthernet()
        val connectedId = _state.value.connectedDevice?.id
        val connectingId = _state.value.connectingDeviceId
        val result = mutableListOf<CastDevice>()
        val seenNames = mutableSetOf<String>()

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
            val isConnected = id == connectedId && _state.value.isConnected
            result += CastDevice(
                id = id,
                name = name,
                deviceType = appContext.getString(R.string.cast_type_miracast),
                protocol = CastProtocol.MIRACAST,
                description = appContext.getString(R.string.cast_wireless_display_connected_desc),
                status = if (isConnected) CastConnectionStatus.CONNECTED else CastConnectionStatus.AVAILABLE,
                supportsRemoteControls = false,
                isMediaRouterRoute = false
            )
            seenNames += name.lowercase()
        }

        // 3. Supplemental NSD (_googlecast._tcp.) receivers not yet matched by MediaRouter
        val nsdSnapshot = synchronized(nsdDiscoveredDevices) { nsdDiscoveredDevices.values.toList() }
        nsdSnapshot.forEach { dev ->
            if (dev.name.lowercase() !in seenNames) {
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
        stopNsdDiscovery()
        synchronized(nsdDiscoveredDevices) { nsdDiscoveredDevices.clear() }
        _state.value = _state.value.copy(errorMessage = null, statusMessage = null)
        startDiscovery()
    }

    fun connectToDevice(device: CastDevice) {
        if (!isVipAllowedProvider()) {
            _state.value = _state.value.copy(
                errorMessage = appContext.getString(R.string.cast_vip_required_error)
            )
            return
        }

        when (device.protocol) {
            CastProtocol.MIRACAST, CastProtocol.WIRELESS_DISPLAY -> {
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

            CastProtocol.GOOGLE_CAST, CastProtocol.DLNA -> {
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

                _state.value = _state.value.copy(
                    connectingDeviceId = device.id,
                    connectedDevice = device.copy(status = CastConnectionStatus.CONNECTING),
                    errorMessage = null,
                    statusMessage = appContext.getString(R.string.cast_connecting_to, device.name)
                )

                val currentSessionDeviceId = runCatching {
                    castContext?.sessionManager?.currentCastSession?.castDevice?.deviceId
                }.getOrNull()

                if (castPlayer?.isCastSessionAvailable == true &&
                    (currentSessionDeviceId == matchingRoute.id || _state.value.isConnected)
                ) {
                    _state.value = _state.value.copy(
                        connectingDeviceId = null,
                        connectedDevice = device.copy(status = CastConnectionStatus.CONNECTED),
                        statusMessage = appContext.getString(R.string.cast_connected_to, device.name)
                    )
                    refreshDevices()
                } else {
                    runCatching {
                        router.selectRoute(matchingRoute)
                    }.onFailure { err ->
                        _state.value = _state.value.copy(
                            connectingDeviceId = null,
                            connectedDevice = null,
                            errorMessage = appContext.getString(
                                R.string.cast_error_connect_failed,
                                device.name,
                                err.message ?: appContext.getString(R.string.cast_error_unknown)
                            )
                        )
                    }
                }
            }
        }
    }

    fun castMedia(item: CastMediaItem, queue: List<CastMediaItem> = listOf(item)) {
        if (!isVipAllowedProvider()) {
            _state.value = _state.value.copy(
                errorMessage = appContext.getString(R.string.cast_vip_required_error)
            )
            return
        }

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

        if (connected.protocol == CastProtocol.MIRACAST || connected.protocol == CastProtocol.WIRELESS_DISPLAY) {
            _state.value = _state.value.copy(
                currentMedia = item,
                mediaQueue = effectiveQueue,
                currentQueueIndex = index,
                isPlaying = item.kind != CastMediaKind.PICTURE,
                positionMs = 0L,
                durationMs = item.durationMs,
                errorMessage = null,
                statusMessage = appContext.getString(R.string.cast_showing_on_display, item.title)
            )
            return
        }

        loadMediaOnCastPlayer(item, effectiveQueue, index)
    }

    private fun loadMediaOnCastPlayer(
        item: CastMediaItem,
        queue: List<CastMediaItem>,
        index: Int
    ) {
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
                errorMessage = appContext.getString(R.string.cast_error_stream_failed)
            )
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
            .setMimeType(item.mimeType.ifBlank { CastMediaItem.inferMimeType(item.extension, item.kind) })
            .setMediaMetadata(metadata)
            .build()

        runCatching {
            player.setMediaItem(mediaItem, 0L)
            player.prepare()
            player.playWhenReady = item.kind != CastMediaKind.PICTURE
            _state.value = _state.value.copy(
                currentMedia = item,
                mediaQueue = queue,
                currentQueueIndex = index,
                isPlaying = item.kind != CastMediaKind.PICTURE,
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
        val current = _state.value
        val device = current.connectedDevice ?: return
        if (current.currentMedia?.kind == CastMediaKind.PICTURE) return

        if (device.protocol == CastProtocol.GOOGLE_CAST) {
            val player = castPlayer ?: return
            if (!player.isCastSessionAvailable) return
            runCatching {
                if (player.isPlaying) player.pause() else player.play()
                _state.value = _state.value.copy(isPlaying = player.playWhenReady)
            }
        } else {
            _state.value = _state.value.copy(isPlaying = !current.isPlaying)
        }
    }

    fun playPrevious() {
        val current = _state.value
        if (!current.hasPrevious) return
        val prevIndex = current.currentQueueIndex - 1
        val prevItem = current.mediaQueue.getOrNull(prevIndex) ?: return
        castMedia(prevItem, current.mediaQueue)
    }

    fun playNext() {
        val current = _state.value
        if (!current.hasNext) return
        val nextIndex = current.currentQueueIndex + 1
        val nextItem = current.mediaQueue.getOrNull(nextIndex) ?: return
        castMedia(nextItem, current.mediaQueue)
    }

    fun seekTo(positionMs: Long) {
        val current = _state.value
        if (current.currentMedia?.kind == CastMediaKind.PICTURE) return
        val clamped = positionMs.coerceAtLeast(0L)
        val player = castPlayer
        if (player != null && player.isCastSessionAvailable) {
            runCatching { player.seekTo(clamped) }
        }
        _state.value = _state.value.copy(positionMs = clamped)
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        val connected = _state.value.connectedDevice
        if (connected?.protocol == CastProtocol.GOOGLE_CAST) {
            runCatching {
                val session = castContext?.sessionManager?.currentCastSession
                if (session != null) {
                    session.volume = clamped.toDouble()
                    session.isMute = clamped == 0f
                }
            }
        } else {
            runCatching {
                val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (am != null) {
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, (clamped * max).toInt(), 0)
                }
            }
        }
        _state.value = _state.value.copy(
            volume = clamped,
            isMuted = clamped == 0f
        )
    }

    fun toggleMute() {
        val nextMuted = !_state.value.isMuted
        val connected = _state.value.connectedDevice
        if (connected?.protocol == CastProtocol.GOOGLE_CAST) {
            runCatching {
                castContext?.sessionManager?.currentCastSession?.isMute = nextMuted
            }
        } else {
            runCatching {
                val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    if (nextMuted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE,
                    0
                )
            }
        }
        _state.value = _state.value.copy(isMuted = nextMuted)
    }

    fun disconnect() {
        stopProgressPolling()
        mediaServer.stop()
        pendingMediaItem = null
        pendingQueue = emptyList()
        pendingQueueIndex = -1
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
            errorMessage = null,
            statusMessage = appContext.getString(R.string.cast_disconnected)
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

    fun stopDiscovery() {
        if (routerDiscoveryActive) {
            runCatching { mediaRouter?.removeCallback(routerCallback) }
            routerDiscoveryActive = false
        }
        if (displayListenerRegistered) {
            runCatching { displayManager?.unregisterDisplayListener(displayListener) }
            displayListenerRegistered = false
        }
        stopNsdDiscovery()
        _state.value = _state.value.copy(isDiscovering = false)
    }

    fun release() {
        stopDiscovery()
        stopProgressPolling()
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
}
