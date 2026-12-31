package com.example.video

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.example.data.local.VaultManager
import com.example.data.video.VideoCastDevice
import com.example.data.video.VideoCastState
import com.example.data.video.VideoItem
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
import java.io.File

@OptIn(UnstableApi::class)
class VideoCastController(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val _castState = MutableStateFlow(VideoCastState())
    val castState: StateFlow<VideoCastState> = _castState.asStateFlow()

    private val httpStreamer = CastMediaHttpStreamer(context, scope)

    private var castContext: CastContext? = null
    private var castPlayer: CastPlayer? = null
    private var mediaRouter: MediaRouter? = null
    private var routeSelector: MediaRouteSelector? = null
    private var pendingCastVideo: VideoItem? = null
    private var pendingStartPosMs: Long = 0L
    private var progressJob: Job? = null
    private var initialized = false
    private var discoveryRegistered = false

    private var onDisconnectSyncCallback: ((Long) -> Unit)? = null

    fun setOnDisconnectPositionSync(callback: (Long) -> Unit) {
        onDisconnectSyncCallback = callback
    }

    private val routerCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshRoutes()
        }

        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshRoutes()
        }

        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) {
            refreshRoutes()
        }

        override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
            refreshRoutes()
        }

        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
            val prevPos = _castState.value.castPositionMs
            val prevDev = _castState.value.connectedDevice?.copy(isConnected = false, isConnecting = false)
                ?: _castState.value.lastConnectedDevice
            _castState.value = _castState.value.copy(
                isCasting = false,
                isConnecting = false,
                connectedDevice = null,
                lastConnectedDevice = prevDev,
                castIsPlaying = false
            )
            httpStreamer.stop()
            if (prevPos > 0L) onDisconnectSyncCallback?.invoke(prevPos)
            refreshRoutes()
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
            mediaRouter = MediaRouter.getInstance(context)

            val ctx = CastContext.getSharedInstance(context)
            castContext = ctx
            val player = CastPlayer(ctx)
            castPlayer = player
            player.setSessionAvailabilityListener(object : SessionAvailabilityListener {
                override fun onCastSessionAvailable() {
                    val session = runCatching { ctx.sessionManager.currentCastSession }.getOrNull()
                    val deviceName = runCatching {
                        session?.castDevice?.friendlyName
                    }.getOrNull() ?: _castState.value.connectedDevice?.name ?: "Cast TV"
                    val deviceId = runCatching {
                        session?.castDevice?.deviceId
                    }.getOrNull() ?: _castState.value.connectedDevice?.id ?: "cast_session"
                    val dev = VideoCastDevice(
                        id = deviceId,
                        name = deviceName,
                        isConnected = true
                    )
                    val vol = runCatching { session?.volume?.toFloat()?.coerceIn(0f, 1f) }.getOrNull() ?: 0.8f
                    val muted = runCatching { session?.isMute }.getOrNull() ?: false

                    _castState.value = _castState.value.copy(
                        isConnecting = false,
                        isCasting = true,
                        connectedDevice = dev,
                        lastConnectedDevice = dev.copy(isConnected = false),
                        castVolume = vol,
                        isCastMuted = muted,
                        statusMessage = "Connected to $deviceName"
                    )
                    val target = pendingCastVideo
                    if (target != null) {
                        loadMediaOnCastPlayer(target, pendingStartPosMs)
                    }
                    startCastProgressPolling()
                }

                override fun onCastSessionUnavailable() {
                    val lastPos = _castState.value.castPositionMs
                    val prevDev = _castState.value.connectedDevice?.copy(isConnected = false, isConnecting = false)
                        ?: _castState.value.lastConnectedDevice
                    stopCastProgressPolling()
                    httpStreamer.stop()
                    _castState.value = _castState.value.copy(
                        isCasting = false,
                        isConnecting = false,
                        connectedDevice = null,
                        lastConnectedDevice = prevDev,
                        castIsPlaying = false,
                        statusMessage = "Cast session ended"
                    )
                    if (lastPos > 0L) onDisconnectSyncCallback?.invoke(lastPos)
                }
            })

            player.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _castState.value = _castState.value.copy(castIsPlaying = isPlaying)
                }
            })

            _castState.value = _castState.value.copy(isCastFrameworkAvailable = true)
            true
        } catch (_: Throwable) {
            _castState.value = _castState.value.copy(
                isCastFrameworkAvailable = false,
                statusMessage = "Google Cast framework is unavailable on this device."
            )
            false
        }
    }

    private fun isVipAllowed(): Boolean =
        runCatching { VaultManager(context.applicationContext).isVipActive() }.getOrDefault(false)

    fun startDiscovery() {
        if (!isVipAllowed()) {
            stopDiscovery()
            _castState.value = _castState.value.copy(
                isDiscovering = false,
                statusMessage = "Video casting is exclusive to LinkUp VIP Members."
            )
            return
        }
        val ready = ensureInitialized()
        if (!ready) return
        val router = mediaRouter ?: return
        val selector = routeSelector ?: return

        if (!discoveryRegistered) {
            runCatching {
                router.addCallback(
                    selector,
                    routerCallback,
                    MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN or
                        MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY
                )
                discoveryRegistered = true
            }
        }
        val wifiReady = isOnWifiOrEthernet()
        refreshRoutes()
        _castState.value = _castState.value.copy(
            isDiscovering = true,
            statusMessage = if (!wifiReady) {
                "Connect to a Wi-Fi network to discover Cast-compatible TVs."
            } else null
        )
    }

    fun stopDiscovery() {
        if (discoveryRegistered) {
            runCatching { mediaRouter?.removeCallback(routerCallback) }
            discoveryRegistered = false
        }
        _castState.value = _castState.value.copy(isDiscovering = false)
    }

    fun refreshRoutes() {
        val router = mediaRouter ?: return
        val selector = routeSelector ?: return
        val selectedId = runCatching { router.selectedRoute.id }.getOrNull()
        val matchingRoutes = runCatching {
            router.routes.filter { route ->
                !route.isDefault && route.isEnabled && route.matchesSelector(selector)
            }
        }.getOrDefault(emptyList())

        val devices = matchingRoutes.map { route ->
            VideoCastDevice(
                id = route.id,
                name = route.name,
                description = route.description.orEmpty(),
                isConnected = route.id == selectedId && _castState.value.isCasting,
                isConnecting = route.id == selectedId && _castState.value.isConnecting
            )
        }
        _castState.value = _castState.value.copy(devices = devices)
    }

    fun connectAndCast(
        device: VideoCastDevice,
        video: VideoItem,
        startPositionMs: Long
    ) {
        if (!isVipAllowed()) {
            _castState.value = _castState.value.copy(
                isConnecting = false,
                statusMessage = "Video casting is exclusive to LinkUp VIP Members."
            )
            return
        }
        if (!ensureInitialized()) return
        val router = mediaRouter ?: return
        val route = runCatching { router.routes.firstOrNull { it.id == device.id } }.getOrNull()
        if (route == null) {
            _castState.value = _castState.value.copy(
                isConnecting = false,
                statusMessage = "${device.name} is no longer available on this Wi-Fi network."
            )
            refreshRoutes()
            return
        }

        pendingCastVideo = video
        pendingStartPosMs = startPositionMs.coerceAtLeast(0L)

        _castState.value = _castState.value.copy(
            isConnecting = true,
            connectedDevice = device.copy(isConnecting = true),
            lastConnectedDevice = device.copy(isConnected = false, isConnecting = false),
            statusMessage = "Connecting to ${device.name}..."
        )

        val currentSessionDeviceId = runCatching {
            castContext?.sessionManager?.currentCastSession?.castDevice?.deviceId
        }.getOrNull()
        val selectedRouteId = runCatching { router.selectedRoute.id }.getOrNull()

        if (castPlayer?.isCastSessionAvailable == true &&
            (currentSessionDeviceId == route.id || selectedRouteId == route.id)
        ) {
            loadMediaOnCastPlayer(video, pendingStartPosMs)
        } else {
            runCatching {
                router.selectRoute(route)
            }.onFailure { err ->
                _castState.value = _castState.value.copy(
                    isConnecting = false,
                    connectedDevice = null,
                    statusMessage = "Could not connect to ${device.name}: ${err.message ?: "Unknown error"}"
                )
            }
        }
    }

    fun reconnectLastDevice(video: VideoItem, positionMs: Long) {
        if (!isVipAllowed()) {
            _castState.value = _castState.value.copy(
                isConnecting = false,
                statusMessage = "Video casting is exclusive to LinkUp VIP Members."
            )
            return
        }
        val last = _castState.value.lastConnectedDevice ?: _castState.value.devices.firstOrNull()
        if (last == null) {
            startDiscovery()
            _castState.value = _castState.value.copy(
                statusMessage = "No previously connected TV found. Scanning Wi-Fi..."
            )
            return
        }
        connectAndCast(last, video, positionMs)
    }

    private fun loadMediaOnCastPlayer(video: VideoItem, startPosMs: Long) {
        if (!isVipAllowed()) {
            disconnect()
            _castState.value = _castState.value.copy(
                statusMessage = "Video casting is exclusive to LinkUp VIP Members."
            )
            return
        }
        val player = castPlayer ?: return
        val streamUrl = httpStreamer.startForVideo(video)
        if (streamUrl == null) {
            _castState.value = _castState.value.copy(
                isConnecting = false,
                statusMessage = "Unable to serve local video over Wi-Fi for casting. Verify Wi-Fi connection."
            )
            return
        }

        val mime = video.mimeType.ifBlank { "video/mp4" }
        val subtitleConfigs = video.sidecarSubtitles.mapNotNull { subPath ->
            val file = File(subPath)
            if (!file.exists()) return@mapNotNull null
            val subMime = when (file.extension.lowercase()) {
                "vtt" -> MimeTypes.TEXT_VTT
                "ass", "ssa" -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            MediaItem.SubtitleConfiguration.Builder(android.net.Uri.fromFile(file))
                .setMimeType(subMime)
                .setLabel(file.nameWithoutExtension)
                .build()
        }

        val mediaItem = MediaItem.Builder()
            .setUri(streamUrl.toUri())
            .setMimeType(mime)
            .setSubtitleConfigurations(subtitleConfigs)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(video.title)
                    .setDisplayTitle(video.title)
                    .build()
            )
            .build()

        runCatching {
            player.setMediaItem(mediaItem, startPosMs)
            player.prepare()
            player.playWhenReady = true
            _castState.value = _castState.value.copy(
                isCasting = true,
                isConnecting = false,
                castIsPlaying = player.isPlaying,
                castDurationMs = video.durationMs,
                castPositionMs = startPosMs,
                statusMessage = "Casting \"${video.title}\""
            )
        }.onFailure { err ->
            httpStreamer.stop()
            _castState.value = _castState.value.copy(
                isCasting = false,
                isConnecting = false,
                castIsPlaying = false,
                statusMessage = "Cast playback failed: ${err.message ?: "Unsupported receiver format"}"
            )
        }
    }

    private fun enforceVipForControl(): Boolean {
        if (isVipAllowed()) return true
        disconnect()
        _castState.value = _castState.value.copy(
            statusMessage = "Video casting is exclusive to LinkUp VIP Members."
        )
        return false
    }

    fun toggleCastPlayPause() {
        if (!enforceVipForControl()) return
        val player = castPlayer ?: return
        if (!player.isCastSessionAvailable) return
        runCatching {
            if (player.isPlaying) {
                player.pause()
            } else {
                if (player.playbackState == Player.STATE_ENDED) {
                    player.seekTo(0L)
                }
                player.play()
            }
            _castState.value = _castState.value.copy(castIsPlaying = player.playWhenReady)
        }.onFailure { err ->
            _castState.value = _castState.value.copy(
                statusMessage = "Playback control failed: ${err.message ?: "Receiver unavailable"}"
            )
        }
    }

    fun pauseCast() {
        if (!enforceVipForControl()) return
        val player = castPlayer ?: return
        if (!player.isCastSessionAvailable) return
        runCatching {
            player.pause()
            _castState.value = _castState.value.copy(castIsPlaying = false)
        }
    }

    fun seekCastTo(positionMs: Long) {
        if (!enforceVipForControl()) return
        val player = castPlayer ?: return
        if (!player.isCastSessionAvailable) return
        val clamped = positionMs.coerceAtLeast(0L)
        runCatching {
            player.seekTo(clamped)
            _castState.value = _castState.value.copy(castPositionMs = clamped)
        }
    }

    fun setCastVolume(volume: Float) {
        if (!enforceVipForControl()) return
        val clamped = volume.coerceIn(0f, 1f)
        val session = runCatching { castContext?.sessionManager?.currentCastSession }.getOrNull() ?: return
        runCatching {
            session.volume = clamped.toDouble()
            session.isMute = clamped == 0f
            _castState.value = _castState.value.copy(
                castVolume = clamped,
                isCastMuted = clamped == 0f
            )
        }.onFailure { err ->
            _castState.value = _castState.value.copy(
                statusMessage = "Volume update failed: ${err.message ?: "Receiver unavailable"}"
            )
        }
    }

    fun toggleCastMute() {
        if (!enforceVipForControl()) return
        val session = runCatching { castContext?.sessionManager?.currentCastSession }.getOrNull() ?: return
        val nextMuted = !_castState.value.isCastMuted
        runCatching {
            session.isMute = nextMuted
            _castState.value = _castState.value.copy(isCastMuted = nextMuted)
        }.onFailure { err ->
            _castState.value = _castState.value.copy(
                statusMessage = "Mute toggle failed: ${err.message ?: "Receiver unavailable"}"
            )
        }
    }

    fun setCastSubtitlesEnabled(enabled: Boolean) {
        if (!enforceVipForControl()) return
        val player = castPlayer
        if (player != null && player.isCastSessionAvailable) {
            runCatching {
                val params = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled)
                    .build()
                player.trackSelectionParameters = params
                _castState.value = _castState.value.copy(castSubtitlesEnabled = enabled)
            }
        }
    }

    fun disconnect(): Long {
        val syncedPos = _castState.value.castPositionMs
        val prevDevice = _castState.value.connectedDevice?.copy(isConnected = false, isConnecting = false)
            ?: _castState.value.lastConnectedDevice
        stopCastProgressPolling()
        runCatching { castPlayer?.stop() }
        runCatching { castContext?.sessionManager?.endCurrentSession(true) }
        runCatching { mediaRouter?.unselect(MediaRouter.UNSELECT_REASON_STOPPED) }
        httpStreamer.stop()
        pendingCastVideo = null
        _castState.value = _castState.value.copy(
            isCasting = false,
            isConnecting = false,
            connectedDevice = null,
            lastConnectedDevice = prevDevice,
            castIsPlaying = false,
            castPositionMs = 0L,
            statusMessage = "Disconnected from TV"
        )
        if (syncedPos > 0L) onDisconnectSyncCallback?.invoke(syncedPos)
        refreshRoutes()
        return syncedPos
    }

    fun clearStatusMessage() {
        _castState.value = _castState.value.copy(statusMessage = null)
    }

    private fun startCastProgressPolling() {
        progressJob?.cancel()
        progressJob = scope.launch(Dispatchers.Main.immediate) {
            while (isActive && _castState.value.isCasting) {
                val p = castPlayer
                if (p != null && p.isCastSessionAvailable) {
                    val dur = p.duration.takeIf { it > 0L } ?: _castState.value.castDurationMs
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val session = runCatching { castContext?.sessionManager?.currentCastSession }.getOrNull()
                    val vol = runCatching { session?.volume?.toFloat()?.coerceIn(0f, 1f) }.getOrNull()
                        ?: _castState.value.castVolume
                    val muted = runCatching { session?.isMute }.getOrNull() ?: _castState.value.isCastMuted
                    _castState.value = _castState.value.copy(
                        castPositionMs = pos,
                        castDurationMs = dur,
                        castIsPlaying = p.isPlaying,
                        castVolume = vol,
                        isCastMuted = muted
                    )
                }
                delay(500L)
            }
        }
    }

    private fun stopCastProgressPolling() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun isOnWifiOrEthernet(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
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

    fun release() {
        stopDiscovery()
        stopCastProgressPolling()
        httpStreamer.stop()
        runCatching { castPlayer?.release() }
        castPlayer = null
    }
}
