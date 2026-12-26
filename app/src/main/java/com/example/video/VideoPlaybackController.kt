package com.example.video

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.example.BuildConfig
import com.example.data.local.LinkupFolderCategory
import com.example.data.local.LinkupStorageManager
import com.example.data.model.FileItem
import com.example.data.music.MusicPlaybackHolder
import com.example.data.video.VideoAspectRatioMode
import com.example.data.video.VideoAudioTrack
import com.example.data.video.VideoCategory
import com.example.data.video.VideoGesturePreferences
import com.example.data.video.VideoItem
import com.example.data.video.VideoLibraryStore
import com.example.data.video.VideoLoopMode
import com.example.data.video.VideoPlaybackState
import com.example.data.video.VideoPlayerPreferences
import com.example.data.video.VideoPlayerToolId
import com.example.data.video.VideoRotationMode
import com.example.data.video.VideoSubtitleStyle
import com.example.data.video.VideoSubtitleTrack
import com.example.data.video.VideoUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

@OptIn(UnstableApi::class)
class VideoPlaybackController(
    private val context: Context,
    private val scope: CoroutineScope,
    val store: VideoLibraryStore
) {
    private val _libraryState = MutableStateFlow(
        VideoUiState(permissionState = store.checkPermissionState())
    )
    val libraryState: StateFlow<VideoUiState> = _libraryState.asStateFlow()

    private val initialPrefs = store.loadPlayerPreferences()

    private val _playbackState = MutableStateFlow(
        VideoPlaybackState(
            playbackSpeed = initialPrefs.playbackSpeed,
            volume = initialPrefs.volume,
            isMuted = initialPrefs.isMuted,
            brightness = initialPrefs.brightness,
            isNightMode = initialPrefs.isNightMode,
            isShuffleEnabled = initialPrefs.isShuffleEnabled,
            loopMode = initialPrefs.loopMode,
            rotationMode = initialPrefs.rotationMode,
            aspectRatioMode = initialPrefs.aspectRatioMode,
            subtitleOffsetMs = initialPrefs.subtitleOffsetMs,
            gesturePrefs = initialPrefs.gesturePrefs,
            subtitleStyle = initialPrefs.subtitleStyle,
            enabledQuickTools = initialPrefs.enabledQuickTools
        )
    )
    val playbackState: StateFlow<VideoPlaybackState> = _playbackState.asStateFlow()

    val castController = VideoCastController(context, scope).also { cast ->
        cast.setOnDisconnectPositionSync { castPosMs ->
            val current = _playbackState.value
            val dur = current.durationMs
            val targetPos = if (dur > 0L) castPosMs.coerceIn(0L, dur) else castPosMs.coerceAtLeast(0L)
            runCatching { exoPlayer?.seekTo(targetPos) }
            _playbackState.value = current.copy(positionMs = targetPos)
            persistProgressIfChanged(force = true)
        }
    }
    val castState = castController.castState

    private var entitlementObserverJob: Job? = null

    init {
        entitlementObserverJob = scope.launch(Dispatchers.Main.immediate) {
            com.example.data.local.VaultManager.entitlementVersion.collect {
                enforceVipEntitlementIfNeeded()
            }
        }
    }

    /**
     * Gracefully disables VIP-exclusive playback features (Background Video Playback,
     * Screen-Off Audio Mode, and active Video Casting) if the user's VIP subscription
     * has expired or exited, without deleting user data or breaking normal video playback.
     */
    fun enforceVipEntitlementIfNeeded(): Boolean {
        val isVip = runCatching {
            com.example.data.local.VaultManager(context.applicationContext).isVipActive()
        }.getOrDefault(false)
        if (isVip) return true

        val cur = _playbackState.value
        val hadBg = cur.isBackgroundAudioActive || cur.isBackgroundPlaybackArmed || cur.isAudioOnlyMode
        if (hadBg) {
            persistProgressIfChanged(force = true)
            if (!cur.isPlayerOpen && !cur.isFullscreen) {
                runCatching { exoPlayer?.pause() }
            }
            _playbackState.value = cur.copy(
                isBackgroundAudioActive = false,
                isBackgroundPlaybackArmed = false,
                isAudioOnlyMode = false,
                isPlaying = if (!cur.isPlayerOpen && !cur.isFullscreen) false else cur.isPlaying,
                controlsVisible = if (cur.isAudioOnlyMode) !cur.isLocked else cur.controlsVisible
            )
            VideoPlaybackService.stop(context)
        }
        val cast = castState.value
        if (cast.isCasting || cast.isConnecting) {
            castController.disconnect()
        }
        return false
    }

    @Volatile
    private var latestIndexedFiles: List<FileItem> = emptyList()

    @Volatile
    private var resumeVideoPlaybackSetting: Boolean = true

    @Volatile
    private var autoplayMobileDataSetting: Boolean = false

    @Volatile
    private var showVideoHistorySetting: Boolean = true

    @Volatile
    private var playSimultaneouslySetting: Boolean = false

    private var exoPlayer: ExoPlayer? = null
    private var refreshJob: Job? = null
    private var enrichJob: Job? = null
    private var mediaObserverDebounceJob: Job? = null
    private var progressPollJob: Job? = null
    private var autoHideJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var lastPersistedPosMs: Long = -1L
    private var videoObserverRegistered = false
    @Volatile
    private var pendingRescan = false
    @Volatile
    private var pendingRescanShowLoading = false
    @Volatile
    private var dirtySinceLastLoad = true
    @Volatile
    private var lastPermissionSnapshot: com.example.data.video.VideoLibraryPermissionState? = null
    @Volatile
    private var lastIndexedVideoSignature: Int = 0

    private val videoMediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            dirtySinceLastLoad = true
            scheduleDebouncedVideoRefresh()
        }
    }

    init {
        registerMediaStoreObserver()
    }

    private fun registerMediaStoreObserver() {
        if (videoObserverRegistered) return
        try {
            val observeUri = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                runCatching { MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) }
                    .getOrDefault(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            context.contentResolver.registerContentObserver(
                observeUri,
                true,
                videoMediaObserver
            )
            videoObserverRegistered = true
        } catch (_: Throwable) {
            try {
                context.contentResolver.registerContentObserver(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    true,
                    videoMediaObserver
                )
                videoObserverRegistered = true
            } catch (_: Throwable) {
            }
        }
    }

    private fun scheduleDebouncedVideoRefresh() {
        mediaObserverDebounceJob?.cancel()
        mediaObserverDebounceJob = scope.launch {
            delay(500L)
            refreshLibrary(showLoading = false, force = false, isUserPullToRefresh = false)
        }
    }

    private fun buildVideoAudioAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .build()

    fun syncExternalSettings(
        resumeVideoPlayback: Boolean,
        autoplayMobileData: Boolean,
        showVideoHistory: Boolean,
        playSimultaneouslyWithOtherApps: Boolean
    ) {
        resumeVideoPlaybackSetting = resumeVideoPlayback
        autoplayMobileDataSetting = autoplayMobileData
        showVideoHistorySetting = showVideoHistory
        playSimultaneouslySetting = playSimultaneouslyWithOtherApps
        runCatching {
            exoPlayer?.setAudioAttributes(buildVideoAudioAttributes(), !playSimultaneouslyWithOtherApps)
        }
    }

    fun getExoPlayer(): ExoPlayer? {
        if (exoPlayer != null) return exoPlayer
        return try {
            val attrs = buildVideoAudioAttributes()
            val profile = com.example.util.DevicePerformanceManager.getProfile(context)
            val isLowRam = profile.isLowRam || profile.isUnderMemoryPressure
            val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ if (isLowRam) 5_000 else 10_000,
                    /* maxBufferMs = */ if (isLowRam) 15_000 else 30_000,
                    /* bufferForPlaybackMs = */ 1_000,
                    /* bufferForPlaybackAfterRebufferMs = */ 2_000
                )
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
            val renderersFactory = androidx.media3.exoplayer.DefaultRenderersFactory(context)
                .setEnableDecoderFallback(true)
            ExoPlayer.Builder(context, renderersFactory)
                .setLoadControl(loadControl)
                .setAudioAttributes(attrs, !playSimultaneouslySetting)
                .setHandleAudioBecomingNoisy(true)
                .build()
                .apply {
                    setWakeMode(C.WAKE_MODE_LOCAL)
                    addListener(playerListener)
                }
                .also { exoPlayer = it }
        } catch (_: Throwable) {
            null
        }
    }

    fun getAudioSessionId(): Int {
        return runCatching { exoPlayer?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET }
            .getOrDefault(C.AUDIO_SESSION_ID_UNSET)
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val current = _playbackState.value
            val dur = exoPlayer?.duration?.takeIf { it > 0L } ?: current.durationMs
            val pos = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: current.positionMs
            _playbackState.value = current.copy(
                isPlaying = isPlaying,
                positionMs = pos,
                durationMs = dur
            )
            if (isPlaying) {
                startProgressPolling()
                scheduleControlsAutoHide()
                if (_playbackState.value.isBackgroundAudioActive || _playbackState.value.isBackgroundPlaybackArmed) {
                    VideoPlaybackService.startOrUpdate(context)
                }
            } else {
                persistProgressIfChanged(force = true)
                if (_playbackState.value.isBackgroundAudioActive || _playbackState.value.isBackgroundPlaybackArmed) {
                    VideoPlaybackService.startOrUpdate(context)
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            val dur = exoPlayer?.duration?.takeIf { it > 0L } ?: _playbackState.value.durationMs
            _playbackState.value = _playbackState.value.copy(
                isBuffering = buffering,
                durationMs = dur
            )
            if (playbackState == Player.STATE_ENDED) {
                val st = _playbackState.value
                when (st.loopMode) {
                    VideoLoopMode.ONE -> {
                        runCatching {
                            exoPlayer?.seekTo(0L)
                            exoPlayer?.play()
                        }
                    }
                    VideoLoopMode.ALL -> {
                        if (st.queue.size > 1) {
                            skipToNextInQueue(wrapAround = true)
                        } else {
                            runCatching {
                                exoPlayer?.seekTo(0L)
                                exoPlayer?.play()
                            }
                        }
                    }
                    VideoLoopMode.OFF -> {
                        val hasNext = hasNextVideoInQueue()
                        if (hasNext && (st.isPlayerOpen || st.isFullscreen || st.isBackgroundAudioActive)) {
                            skipToNextInQueue(wrapAround = false)
                        } else {
                            _playbackState.value = st.copy(
                                isPlaying = false,
                                controlsVisible = true
                            )
                            persistProgressIfChanged(force = true)
                            if (st.isBackgroundAudioActive || st.isBackgroundPlaybackArmed) {
                                VideoPlaybackService.startOrUpdate(context)
                            }
                        }
                    }
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val discoveredSubs = extractSubtitleTracks(tracks)
            val discoveredAudio = extractAudioTracks(tracks)
            _playbackState.value = _playbackState.value.copy(
                subtitleTracks = discoveredSubs,
                selectedSubtitleTrackId = discoveredSubs.firstOrNull { it.isSelected }?.id,
                audioTracks = discoveredAudio,
                selectedAudioTrackId = discoveredAudio.firstOrNull { it.isSelected }?.id
            )
        }

        override fun onPlayerError(error: PlaybackException) {
            _playbackState.value = _playbackState.value.copy(
                isPlaying = false,
                isBuffering = false,
                controlsVisible = true,
                errorMessage = "Playback error: ${error.localizedMessage ?: "Unsupported video format"}"
            )
        }
    }

    fun syncIndexedFiles(files: List<FileItem>) {
        latestIndexedFiles = files
        val videoSig = files
            .filter { VideoLibraryStore.isVideoFileItem(it) }
            .fold(17) { acc, item -> 31 * acc + item.path.hashCode() + item.modifiedTime.hashCode() }
        val videoListChanged = videoSig != lastIndexedVideoSignature
        lastIndexedVideoSignature = videoSig

        if (!_libraryState.value.hasLoadedOnce) {
            refreshLibrary(
                showLoading = _libraryState.value.allVideos.isEmpty() && files.isNotEmpty(),
                force = false
            )
        } else if (videoListChanged) {
            dirtySinceLastLoad = true
            refreshLibrary(showLoading = false, force = false)
        }
    }

    fun refreshOnOpenOrResume() {
        val currentPerm = store.checkPermissionState()
        val prevPerm = lastPermissionSnapshot
        val permChanged = prevPerm == null ||
            prevPerm.hasPermission != currentPerm.hasPermission ||
            prevPerm.hasPartialAccessOnly != currentPerm.hasPartialAccessOnly
        val state = _libraryState.value

        if (permChanged) {
            // If permission was revoked, clear inaccessible list & stop loading immediately.
            if (!currentPerm.hasPermission &&
                !com.example.util.StoragePermissionHelper.hasFullFilesystemAccess(context) &&
                state.allVideos.isNotEmpty()
            ) {
                refreshLibrary(showLoading = false, force = true)
            } else {
                refreshLibrary(showLoading = state.allVideos.isEmpty() && currentPerm.hasPermission, force = true)
            }
        } else if (!state.hasLoadedOnce || state.errorMessage != null || dirtySinceLastLoad) {
            refreshLibrary(showLoading = state.allVideos.isEmpty(), force = false)
        } else {
            _libraryState.value = state.copy(permissionState = currentPerm)
        }
    }

    fun retryLoad() {
        refreshLibrary(
            showLoading = _libraryState.value.allVideos.isEmpty(),
            force = true,
            isUserPullToRefresh = false
        )
    }

    fun onPullToRefresh() {
        refreshLibrary(
            showLoading = false,
            force = true,
            isUserPullToRefresh = true
        )
    }

    fun refreshLibrary(
        showLoading: Boolean = true,
        force: Boolean = false,
        isUserPullToRefresh: Boolean = false
    ) {
        val immediatePerm = store.checkPermissionState()
        val canBrowseFs = com.example.util.StoragePermissionHelper.hasFullFilesystemAccess(context)

        // Coalesce automatic background triggers instead of cancelling an in-flight scan repeatedly.
        if (!force && !isUserPullToRefresh && refreshJob?.isActive == true) {
            pendingRescan = true
            pendingRescanShowLoading = pendingRescanShowLoading || showLoading
            _libraryState.value = _libraryState.value.copy(permissionState = immediatePerm)
            return
        }

        pendingRescan = false
        pendingRescanShowLoading = false

        val hasAnyIndexedVideo = latestIndexedFiles.any { VideoLibraryStore.isVideoFileItem(it) }
        if (!immediatePerm.hasPermission && !canBrowseFs && !hasAnyIndexedVideo) {
            // Avoid showing an endless loading spinner when permission is denied.
            refreshJob?.cancel()
            enrichJob?.cancel()
            lastPermissionSnapshot = immediatePerm
            dirtySinceLastLoad = false
            _libraryState.value = VideoUiState(
                allVideos = emptyList(),
                films = emptyList(),
                regularVideos = emptyList(),
                shorts = emptyList(),
                isLoading = false,
                isRefreshing = false,
                hasLoadedOnce = true,
                permissionState = immediatePerm,
                errorMessage = null,
                statusMessage = _libraryState.value.statusMessage
            )
            return
        }

        val currentState = _libraryState.value
        _libraryState.value = currentState.copy(
            isLoading = showLoading && !isUserPullToRefresh,
            isRefreshing = isUserPullToRefresh,
            permissionState = immediatePerm,
            errorMessage = if (showLoading || isUserPullToRefresh || force) null else currentState.errorMessage
        )

        if (force || isUserPullToRefresh) {
            refreshJob?.cancel()
        }

        refreshJob = scope.launch(Dispatchers.IO) {
            try {
                val snapshotFiles = latestIndexedFiles
                val scanResult = store.scanDeviceVideosFast(snapshotFiles)
                val allVideos = scanResult.videos
                val films = allVideos.filter { it.category == VideoCategory.FILMS }
                val regularVideos = allVideos.filter { it.category == VideoCategory.VIDEOS }
                val shorts = allVideos.filter { it.category == VideoCategory.SHORTS }

                val curVideo = _playbackState.value.currentVideo
                val refreshedCur = curVideo?.let { cur ->
                    allVideos.firstOrNull { it.normalizedPath == cur.normalizedPath } ?: cur
                }

                lastPermissionSnapshot = scanResult.permissionState
                dirtySinceLastLoad = false

                withContext(Dispatchers.Main.immediate) {
                    _libraryState.value = VideoUiState(
                        allVideos = allVideos,
                        films = films,
                        regularVideos = regularVideos,
                        shorts = shorts,
                        isLoading = false,
                        isRefreshing = false,
                        hasLoadedOnce = true,
                        permissionState = scanResult.permissionState,
                        errorMessage = scanResult.errorMessage,
                        statusMessage = _libraryState.value.statusMessage
                    )
                    if (refreshedCur != null && refreshedCur != curVideo) {
                        _playbackState.value = _playbackState.value.copy(currentVideo = refreshedCur)
                    }
                }

                // Run non-blocking metadata enrichment & muxed audio-container discovery after UI is already populated.
                scheduleBackgroundEnrichment(allVideos, snapshotFiles)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                val msg = t.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Unable to load device videos. Please try again."
                withContext(Dispatchers.Main.immediate) {
                    _libraryState.value = _libraryState.value.copy(
                        isLoading = false,
                        isRefreshing = false,
                        hasLoadedOnce = true,
                        permissionState = store.checkPermissionState(),
                        errorMessage = msg
                    )
                }
            } finally {
                val shouldFollowUp = pendingRescan && currentCoroutineContext()[Job] === refreshJob &&
                    currentCoroutineContext()[Job]?.isCancelled != true
                if (shouldFollowUp) {
                    val followUpShowLoading = pendingRescanShowLoading
                    pendingRescan = false
                    pendingRescanShowLoading = false
                    refreshJob = null
                    scope.launch(Dispatchers.Main.immediate) {
                        refreshLibrary(
                            showLoading = followUpShowLoading && _libraryState.value.allVideos.isEmpty(),
                            force = false,
                            isUserPullToRefresh = false
                        )
                    }
                }
            }
        }
    }

    private fun scheduleBackgroundEnrichment(
        initialVideos: List<VideoItem>,
        snapshotFiles: List<FileItem>
    ) {
        enrichJob?.cancel()
        enrichJob = scope.launch(Dispatchers.IO) {
            try {
                // 1. Probe missing duration/resolution & sidecar subtitles in small chunks without flipping isLoading.
                val videosNeedingMeta = initialVideos.filter { it.durationMs <= 0L || (it.width == 0 && it.height == 0) }
                if (videosNeedingMeta.isNotEmpty()) {
                    val enrichedUpdates = store.enrichVideoMetadataBatch(videosNeedingMeta, maxItems = 25)
                    if (enrichedUpdates.isNotEmpty()) {
                        val updateMap = enrichedUpdates.associateBy { it.normalizedPath }
                        withContext(Dispatchers.Main.immediate) {
                            val curAll = _libraryState.value.allVideos
                            val merged = curAll.map { item -> updateMap[item.normalizedPath] ?: item }
                                .sortedByDescending { it.modifiedTime }
                            _libraryState.value = _libraryState.value.copy(
                                allVideos = merged,
                                films = merged.filter { it.category == VideoCategory.FILMS },
                                regularVideos = merged.filter { it.category == VideoCategory.VIDEOS },
                                shorts = merged.filter { it.category == VideoCategory.SHORTS }
                            )
                        }
                    }
                }

                // 2. Discover any muxed audio-extension containers carrying a video track (bounded so it never stalls).
                val existingPaths = _libraryState.value.allVideos.map { it.normalizedPath }.toSet()
                val muxedVideos = store.discoverMuxedVideoCandidates(
                    indexedOverride = snapshotFiles,
                    existingNormalizedPaths = existingPaths,
                    maxProbeCount = 40
                )
                if (muxedVideos.isNotEmpty()) {
                    withContext(Dispatchers.Main.immediate) {
                        val currentMap = LinkedHashMap<String, VideoItem>()
                        _libraryState.value.allVideos.forEach { currentMap[it.normalizedPath] = it }
                        muxedVideos.forEach { currentMap.putIfAbsent(it.normalizedPath, it) }
                        val merged = currentMap.values.sortedByDescending { it.modifiedTime }
                        _libraryState.value = _libraryState.value.copy(
                            allVideos = merged,
                            films = merged.filter { it.category == VideoCategory.FILMS },
                            regularVideos = merged.filter { it.category == VideoCategory.VIDEOS },
                            shorts = merged.filter { it.category == VideoCategory.SHORTS }
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Background enrichment failures must never disrupt already-displayed videos.
            }
        }
    }

    fun setVideoCategory(video: VideoItem, targetCategory: VideoCategory) {
        scope.launch(Dispatchers.IO) {
            store.setCategory(video, targetCategory)
            val updatedItem = video.copy(category = targetCategory, isManualCategoryOverride = true)
            val updatedAll = _libraryState.value.allVideos.map { item ->
                if (item.normalizedPath == video.normalizedPath) {
                    item.copy(category = targetCategory, isManualCategoryOverride = true)
                } else {
                    item
                }
            }
            val updatedFinal = if (updatedAll.any { it.normalizedPath == video.normalizedPath }) {
                updatedAll
            } else {
                listOf(updatedItem) + updatedAll
            }
            val cur = _playbackState.value.currentVideo
            withContext(Dispatchers.Main.immediate) {
                _libraryState.value = _libraryState.value.copy(
                    allVideos = updatedFinal,
                    films = updatedFinal.filter { it.category == VideoCategory.FILMS },
                    regularVideos = updatedFinal.filter { it.category == VideoCategory.VIDEOS },
                    shorts = updatedFinal.filter { it.category == VideoCategory.SHORTS },
                    statusMessage = "Moved \"${video.title}\" to ${targetCategory.label}"
                )
                if (cur?.normalizedPath == video.normalizedPath) {
                    _playbackState.value = _playbackState.value.copy(
                        currentVideo = cur.copy(category = targetCategory, isManualCategoryOverride = true)
                    )
                }
            }
        }
    }

    fun resetVideoCategory(video: VideoItem) {
        scope.launch(Dispatchers.IO) {
            val autoCategory = store.resetCategoryOverride(video)
            val updatedAll = _libraryState.value.allVideos.map { item ->
                if (item.normalizedPath == video.normalizedPath) {
                    item.copy(category = autoCategory, isManualCategoryOverride = false)
                } else {
                    item
                }
            }
            val cur = _playbackState.value.currentVideo
            withContext(Dispatchers.Main.immediate) {
                _libraryState.value = _libraryState.value.copy(
                    allVideos = updatedAll,
                    films = updatedAll.filter { it.category == VideoCategory.FILMS },
                    regularVideos = updatedAll.filter { it.category == VideoCategory.VIDEOS },
                    shorts = updatedAll.filter { it.category == VideoCategory.SHORTS },
                    statusMessage = "Reset \"${video.title}\" to ${autoCategory.label}"
                )
                if (cur?.normalizedPath == video.normalizedPath) {
                    _playbackState.value = _playbackState.value.copy(
                        currentVideo = cur.copy(category = autoCategory, isManualCategoryOverride = false)
                    )
                }
            }
        }
    }

    fun openVideo(
        video: VideoItem,
        queue: List<VideoItem> = emptyList(),
        startFromBeginning: Boolean = false,
        autoPlay: Boolean = true,
        overrideStartPositionMs: Long? = null
    ) {
        pauseMusicIfPlaying()
        val keepBackground = _playbackState.value.isBackgroundPlaybackArmed
        val wasBg = _playbackState.value.isBackgroundAudioActive
        if (wasBg && !keepBackground) {
            VideoPlaybackService.stop(context)
        }

        val initialPos = overrideStartPositionMs?.coerceAtLeast(0L)
            ?: if (resumeVideoPlaybackSetting && !startFromBeginning && video.hasResumeProgress) {
                video.lastPositionMs.coerceAtLeast(0L)
            } else {
                0L
            }

        val resolvedQueue = queue.ifEmpty {
            _libraryState.value.allVideos.filter { it.category == video.category }.ifEmpty { listOf(video) }
        }

        val shouldHoldForMobileData = autoPlay &&
            !autoplayMobileDataSetting &&
            isNetworkStreamVideo(video) &&
            isOnMeteredCellular()
        val effectiveAutoPlay = autoPlay && !shouldHoldForMobileData
        if (shouldHoldForMobileData) {
            Toast.makeText(
                context,
                "Autoplay paused on mobile data. Tap Play to stream.",
                Toast.LENGTH_SHORT
            ).show()
        }

        _playbackState.value = _playbackState.value.copy(
            currentVideo = video,
            queue = resolvedQueue,
            isPlayerOpen = true,
            isAudioOnlyMode = false,
            isBackgroundAudioActive = keepBackground,
            abRepeatStartMs = null,
            abRepeatEndMs = null,
            positionMs = initialPos,
            durationMs = video.durationMs,
            controlsVisible = !_playbackState.value.isLocked,
            errorMessage = null
        )

        val player = getExoPlayer()
        if (player == null) {
            _playbackState.value = _playbackState.value.copy(
                isPlaying = effectiveAutoPlay,
                errorMessage = null
            )
            return
        }

        val mediaItem = buildMediaItem(video)
        if (mediaItem == null) {
            _playbackState.value = _playbackState.value.copy(
                isPlaying = false,
                errorMessage = "Unable to open \"${video.name}\". Verify storage permissions or file existence."
            )
            return
        }

        runCatching {
            player.setAudioAttributes(buildVideoAudioAttributes(), !playSimultaneouslySetting)
            player.setMediaItem(mediaItem, initialPos)
            applyLoopModeToPlayer(player, _playbackState.value.loopMode)
            player.prepare()
            player.setPlaybackSpeed(_playbackState.value.playbackSpeed)
            applyPlayerVolume(player)
            player.playWhenReady = effectiveAutoPlay
            _playbackState.value = _playbackState.value.copy(
                isPlaying = effectiveAutoPlay,
                errorMessage = null
            )
            startProgressPolling()
            scheduleControlsAutoHide()
            if (keepBackground) {
                VideoPlaybackService.startOrUpdate(context)
            }
        }.onFailure { err ->
            _playbackState.value = _playbackState.value.copy(
                isPlaying = false,
                errorMessage = "Cannot play video: ${err.message ?: "Unknown media error"}"
            )
        }

        if (startFromBeginning) {
            scope.launch(Dispatchers.IO) { store.clearProgress(video) }
        }
    }

    fun openVideoFromFile(fileItem: FileItem) {
        val normalized = VideoLibraryStore.normalizePath(fileItem.path)
        val existing = _libraryState.value.allVideos.firstOrNull {
            it.normalizedPath == normalized || it.path == fileItem.path
        }
        val target = existing ?: run {
            val probedDur = store.probeVideoDurationMs(fileItem.path, fileItem.contentUriString)
            VideoItem(
                normalizedPath = normalized,
                path = fileItem.path,
                contentUriString = fileItem.contentUriString,
                name = fileItem.name,
                title = fileItem.name.substringBeforeLast('.').ifBlank { fileItem.name },
                durationMs = probedDur,
                sizeBytes = fileItem.sizeBytes,
                modifiedTime = fileItem.modifiedTime,
                mimeType = fileItem.mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                    ?: "video/${fileItem.extension.ifBlank { "mp4" }}",
                extension = fileItem.extension.ifBlank { fileItem.name.substringAfterLast('.', "mp4") },
                folderName = File(fileItem.path).parentFile?.name.orEmpty(),
                category = VideoLibraryStore.classifyByDuration(probedDur),
                isManualCategoryOverride = false,
                sidecarSubtitles = store.findSidecarSubtitles(fileItem.path)
            )
        }
        openVideo(target, startFromBeginning = false, autoPlay = true)
    }

    fun playShort(video: VideoItem, shortsList: List<VideoItem>) {
        pauseMusicIfPlaying()
        if (_playbackState.value.isBackgroundAudioActive) {
            VideoPlaybackService.stop(context)
        }

        val currentLoaded = _playbackState.value.currentVideo
        val sameShort = currentLoaded?.normalizedPath == video.normalizedPath

        _playbackState.value = _playbackState.value.copy(
            currentVideo = video,
            queue = shortsList,
            isBackgroundAudioActive = false,
            isBackgroundPlaybackArmed = false,
            isPlayerOpen = false,
            isFullscreen = false,
            durationMs = video.durationMs,
            errorMessage = null
        )

        val player = getExoPlayer()
        if (player == null) {
            _playbackState.value = _playbackState.value.copy(isPlaying = true)
            return
        }

        if (sameShort && player.currentMediaItem != null) {
            player.playWhenReady = true
            _playbackState.value = _playbackState.value.copy(isPlaying = true)
            startProgressPolling()
            return
        }

        val mediaItem = buildMediaItem(video) ?: return
        runCatching {
            player.setMediaItem(mediaItem, 0L)
            player.repeatMode = Player.REPEAT_MODE_ONE
            player.prepare()
            player.setPlaybackSpeed(_playbackState.value.playbackSpeed)
            applyPlayerVolume(player)
            player.playWhenReady = true
            _playbackState.value = _playbackState.value.copy(
                isPlaying = true,
                positionMs = 0L,
                errorMessage = null
            )
            startProgressPolling()
        }
    }

    fun pauseActiveVideoIfNotInBackground() {
        val state = _playbackState.value
        if (state.isBackgroundAudioActive || state.isBackgroundPlaybackArmed) return
        runCatching { exoPlayer?.pause() }
        _playbackState.value = state.copy(isPlaying = false)
        persistProgressIfChanged(force = true)
    }

    fun togglePlayPause() {
        if (castState.value.isCasting) {
            castController.toggleCastPlayPause()
            return
        }
        val player = getExoPlayer()
        if (player == null) {
            val next = !_playbackState.value.isPlaying
            _playbackState.value = _playbackState.value.copy(isPlaying = next)
            if (next) scheduleControlsAutoHide() else autoHideJob?.cancel()
            return
        }
        if (player.isPlaying || player.playWhenReady) {
            player.pause()
            _playbackState.value = _playbackState.value.copy(
                isPlaying = false,
                controlsVisible = !_playbackState.value.isLocked
            )
            autoHideJob?.cancel()
        } else {
            pauseMusicIfPlaying()
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            player.play()
            _playbackState.value = _playbackState.value.copy(isPlaying = true)
            scheduleControlsAutoHide()
        }
        if (_playbackState.value.isBackgroundAudioActive || _playbackState.value.isBackgroundPlaybackArmed) {
            VideoPlaybackService.startOrUpdate(context)
        }
    }

    fun play() {
        if (castState.value.isCasting) {
            if (!castState.value.castIsPlaying) castController.toggleCastPlayPause()
            return
        }
        pauseMusicIfPlaying()
        val player = getExoPlayer()
        if (player == null) {
            _playbackState.value = _playbackState.value.copy(isPlaying = true)
            scheduleControlsAutoHide()
        } else {
            player.play()
            _playbackState.value = _playbackState.value.copy(isPlaying = true)
            scheduleControlsAutoHide()
        }
        if (_playbackState.value.isBackgroundAudioActive || _playbackState.value.isBackgroundPlaybackArmed) {
            VideoPlaybackService.startOrUpdate(context)
        }
    }

    fun pause() {
        if (castState.value.isCasting) {
            castController.pauseCast()
            return
        }
        runCatching { exoPlayer?.pause() }
        _playbackState.value = _playbackState.value.copy(
            isPlaying = false,
            controlsVisible = !_playbackState.value.isLocked
        )
        autoHideJob?.cancel()
        persistProgressIfChanged(force = true)
        if (_playbackState.value.isBackgroundAudioActive || _playbackState.value.isBackgroundPlaybackArmed) {
            VideoPlaybackService.startOrUpdate(context)
        }
    }

    fun seekTo(positionMs: Long) {
        val dur = _playbackState.value.durationMs
        val clamped = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        if (castState.value.isCasting) {
            castController.seekCastTo(clamped)
            _playbackState.value = _playbackState.value.copy(positionMs = clamped)
            scheduleControlsAutoHide()
            return
        }
        runCatching { exoPlayer?.seekTo(clamped) }
        _playbackState.value = _playbackState.value.copy(positionMs = clamped)
        scheduleControlsAutoHide()
    }

    fun seekBy(deltaMs: Long) {
        val current = if (castState.value.isCasting) castState.value.castPositionMs else _playbackState.value.positionMs
        seekTo(current + deltaMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 2.0f)
        runCatching { exoPlayer?.setPlaybackSpeed(clamped) }
        _playbackState.value = _playbackState.value.copy(playbackSpeed = clamped)
        persistPlayerPreferences()
        scheduleControlsAutoHide()
    }

    fun setVolume(volume: Float, updateSystemStream: Boolean = false) {
        val clamped = volume.coerceIn(0f, 1f)
        val muted = clamped == 0f
        _playbackState.value = _playbackState.value.copy(
            volume = if (clamped > 0f) clamped else _playbackState.value.volume,
            isMuted = muted
        )
        if (castState.value.isCasting) {
            castController.setCastVolume(clamped)
        } else {
            exoPlayer?.let { applyPlayerVolume(it) }
            if (updateSystemStream) {
                runCatching {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    if (am != null) {
                        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        val idx = (clamped * max).toInt().coerceIn(0, max)
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, idx, 0)
                    }
                }
            }
        }
        persistPlayerPreferences()
        scheduleControlsAutoHide()
    }

    fun toggleMute() {
        if (castState.value.isCasting) {
            castController.toggleCastMute()
        } else {
            val nextMuted = !_playbackState.value.isMuted
            _playbackState.value = _playbackState.value.copy(isMuted = nextMuted)
            exoPlayer?.let { applyPlayerVolume(it) }
            persistPlayerPreferences()
        }
        scheduleControlsAutoHide()
    }

    fun setBrightness(brightness: Float) {
        val normalized = if (brightness < 0f) -1f else brightness.coerceIn(0.02f, 1.0f)
        _playbackState.value = _playbackState.value.copy(brightness = normalized)
        persistPlayerPreferences()
    }

    fun toggleFullscreen() {
        _playbackState.value = _playbackState.value.copy(
            isFullscreen = !_playbackState.value.isFullscreen,
            controlsVisible = !_playbackState.value.isLocked
        )
        scheduleControlsAutoHide()
    }

    fun setFullscreen(fullscreen: Boolean) {
        _playbackState.value = _playbackState.value.copy(isFullscreen = fullscreen)
    }

    fun toggleLock() {
        val nextLocked = !_playbackState.value.isLocked
        _playbackState.value = _playbackState.value.copy(
            isLocked = nextLocked,
            controlsVisible = !nextLocked
        )
        if (!nextLocked) {
            scheduleControlsAutoHide()
        } else {
            autoHideJob?.cancel()
        }
    }

    fun setLocked(locked: Boolean) {
        _playbackState.value = _playbackState.value.copy(
            isLocked = locked,
            controlsVisible = !locked
        )
        if (!locked) scheduleControlsAutoHide() else autoHideJob?.cancel()
    }

    fun toggleNightMode() {
        _playbackState.value = _playbackState.value.copy(isNightMode = !_playbackState.value.isNightMode)
        persistPlayerPreferences()
        scheduleControlsAutoHide()
    }

    fun toggleShuffle() {
        _playbackState.value = _playbackState.value.copy(isShuffleEnabled = !_playbackState.value.isShuffleEnabled)
        persistPlayerPreferences()
        scheduleControlsAutoHide()
    }

    fun cycleLoopMode() {
        val next = when (_playbackState.value.loopMode) {
            VideoLoopMode.OFF -> VideoLoopMode.ONE
            VideoLoopMode.ONE -> VideoLoopMode.ALL
            VideoLoopMode.ALL -> VideoLoopMode.OFF
        }
        setLoopMode(next)
    }

    fun setLoopMode(mode: VideoLoopMode) {
        _playbackState.value = _playbackState.value.copy(loopMode = mode)
        exoPlayer?.let { applyLoopModeToPlayer(it, mode) }
        persistPlayerPreferences()
        scheduleControlsAutoHide()
    }

    fun setRotationMode(mode: VideoRotationMode) {
        _playbackState.value = _playbackState.value.copy(rotationMode = mode)
        persistPlayerPreferences()
        scheduleControlsAutoHide()
    }

    fun cycleRotationMode() {
        val next = when (_playbackState.value.rotationMode) {
            VideoRotationMode.AUTO -> VideoRotationMode.LANDSCAPE
            VideoRotationMode.LANDSCAPE -> VideoRotationMode.PORTRAIT
            VideoRotationMode.PORTRAIT -> VideoRotationMode.AUTO
        }
        setRotationMode(next)
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _playbackState.value = _playbackState.value.copy(sleepTimerRemainingSec = null)
            return
        }
        var remaining = minutes * 60
        _playbackState.value = _playbackState.value.copy(sleepTimerRemainingSec = remaining)
        sleepTimerJob = scope.launch(Dispatchers.Main.immediate) {
            while (isActive && remaining > 0) {
                delay(1_000L)
                remaining--
                _playbackState.value = _playbackState.value.copy(sleepTimerRemainingSec = remaining)
            }
            if (isActive && remaining <= 0) {
                _playbackState.value = _playbackState.value.copy(sleepTimerRemainingSec = null)
                pause()
                Toast.makeText(context, "Sleep timer finished — playback paused", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _playbackState.value = _playbackState.value.copy(sleepTimerRemainingSec = null)
    }

    fun setAbRepeatStart(positionMs: Long = _playbackState.value.positionMs) {
        val pos = positionMs.coerceAtLeast(0L)
        val curEnd = _playbackState.value.abRepeatEndMs
        _playbackState.value = _playbackState.value.copy(
            abRepeatStartMs = pos,
            abRepeatEndMs = if (curEnd != null && curEnd > pos) curEnd else null
        )
    }

    fun setAbRepeatEnd(positionMs: Long = _playbackState.value.positionMs) {
        val curStart = _playbackState.value.abRepeatStartMs ?: 0L
        val pos = positionMs.coerceAtLeast(curStart + 500L)
        _playbackState.value = _playbackState.value.copy(
            abRepeatStartMs = curStart,
            abRepeatEndMs = pos
        )
    }

    fun clearAbRepeat() {
        _playbackState.value = _playbackState.value.copy(
            abRepeatStartMs = null,
            abRepeatEndMs = null
        )
    }

    fun setAspectRatioMode(mode: VideoAspectRatioMode) {
        _playbackState.value = _playbackState.value.copy(aspectRatioMode = mode)
        persistPlayerPreferences()
        scheduleControlsAutoHide()
    }

    fun cycleAspectRatioMode(): VideoAspectRatioMode {
        val values = VideoAspectRatioMode.entries
        val next = values[(values.indexOf(_playbackState.value.aspectRatioMode) + 1) % values.size]
        setAspectRatioMode(next)
        return next
    }

    fun setGesturePreferences(prefs: VideoGesturePreferences) {
        _playbackState.value = _playbackState.value.copy(gesturePrefs = prefs)
        persistPlayerPreferences()
    }

    fun toggleAudioOnlyMode(): Boolean {
        val next = !_playbackState.value.isAudioOnlyMode
        return setAudioOnlyMode(next)
    }

    fun setAudioOnlyMode(enabled: Boolean): Boolean {
        val cur = _playbackState.value
        val vid = cur.currentVideo ?: return false
        if (enabled) {
            if (!com.example.data.local.VaultManager(context.applicationContext).isVipActive()) {
                Toast.makeText(
                    context,
                    "Screen-off background playback is a VIP benefit. Become a VIP Member to unlock it.",
                    Toast.LENGTH_SHORT
                ).show()
                return false
            }
            _playbackState.value = cur.copy(
                isAudioOnlyMode = true,
                isBackgroundPlaybackArmed = true,
                isBackgroundAudioActive = true,
                controlsVisible = false
            )
            VideoPlaybackService.startOrUpdate(context)
            Toast.makeText(context, "Audio-only screen-off mode active for \"${vid.title}\"", Toast.LENGTH_SHORT).show()
            return true
        } else {
            _playbackState.value = cur.copy(
                isAudioOnlyMode = false,
                controlsVisible = !cur.isLocked
            )
            if (!cur.isLocked) scheduleControlsAutoHide()
            return false
        }
    }

    fun setPipMode(inPip: Boolean) {
        val cur = _playbackState.value
        if (cur.isInPipMode == inPip) return
        _playbackState.value = cur.copy(
            isInPipMode = inPip,
            isAudioOnlyMode = if (inPip) false else cur.isAudioOnlyMode,
            controlsVisible = if (inPip) false else !cur.isLocked
        )
        if (!inPip && !cur.isLocked) scheduleControlsAutoHide()
    }

    fun setSubtitleOffsetMs(offsetMs: Long) {
        val clamped = offsetMs.coerceIn(-10_000L, 10_000L)
        _playbackState.value = _playbackState.value.copy(subtitleOffsetMs = clamped)
        persistPlayerPreferences()
        val cur = _playbackState.value.currentVideo ?: return
        if (cur.sidecarSubtitles.isEmpty() && store.getAttachedSubtitleUris(cur.normalizedPath).isEmpty()) {
            return
        }
        val player = exoPlayer ?: return
        val resumePos = player.currentPosition.coerceAtLeast(0L)
        val wasPlaying = player.isPlaying || player.playWhenReady
        val mediaItem = buildMediaItem(cur) ?: return
        runCatching {
            player.setMediaItem(mediaItem, resumePos)
            player.prepare()
            player.setPlaybackSpeed(_playbackState.value.playbackSpeed)
            applyPlayerVolume(player)
            player.playWhenReady = wasPlaying
        }
    }

    fun saveFeedbackReport(category: String, details: String): File {
        val dir = LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.OTHER)
        val outFile = File(dir, "linkup_video_feedback_${System.currentTimeMillis()}.txt")
        val vid = _playbackState.value.currentVideo
        val report = buildString {
            appendLine("LinkUp Video Player Problem Report")
            appendLine("Timestamp: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())}")
            appendLine("App Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Category: $category")
            appendLine("Video: ${vid?.name ?: "None"} (${vid?.resolutionLabel ?: "N/A"})")
            appendLine("Speed: ${_playbackState.value.playbackSpeed}x | Aspect: ${_playbackState.value.aspectRatioMode.label}")
            appendLine("Details:")
            appendLine(details.trim().ifBlank { "No additional comments provided." })
        }
        runCatching { outFile.writeText(report) }
        return outFile
    }

    fun updateEnabledQuickTools(tools: List<VideoPlayerToolId>) {
        val normalized = tools.distinct().ifEmpty { listOf(VideoPlayerToolId.CUSTOMIZE_ITEMS) }
        _playbackState.value = _playbackState.value.copy(enabledQuickTools = normalized)
        persistPlayerPreferences()
    }

    fun setSubtitleStyle(style: VideoSubtitleStyle) {
        _playbackState.value = _playbackState.value.copy(subtitleStyle = style)
        persistPlayerPreferences()
    }

    fun toggleControlsVisibility() {
        if (_playbackState.value.isLocked) return
        val next = !_playbackState.value.controlsVisible
        _playbackState.value = _playbackState.value.copy(controlsVisible = next)
        if (next) scheduleControlsAutoHide() else autoHideJob?.cancel()
    }

    fun showControlsTemporarily() {
        if (_playbackState.value.isLocked) return
        _playbackState.value = _playbackState.value.copy(controlsVisible = true)
        scheduleControlsAutoHide()
    }

    fun cancelControlsAutoHide() {
        autoHideJob?.cancel()
    }

    fun scheduleControlsAutoHide(timeoutMs: Long = 3000L) {
        autoHideJob?.cancel()
        val state = _playbackState.value
        if (state.isLocked || !state.isPlaying || (!state.isPlayerOpen && !state.isFullscreen)) return
        autoHideJob = scope.launch(Dispatchers.Main.immediate) {
            delay(timeoutMs)
            val latest = _playbackState.value
            if (!latest.isLocked && latest.isPlaying && (latest.isPlayerOpen || latest.isFullscreen)) {
                _playbackState.value = latest.copy(controlsVisible = false)
            }
        }
    }

    fun selectAudioTrack(trackId: String?) {
        val player = exoPlayer
        val tracks = _playbackState.value.audioTracks
        if (player == null) {
            _playbackState.value = _playbackState.value.copy(
                audioTracks = tracks.map { it.copy(isSelected = it.id == trackId) },
                selectedAudioTrackId = trackId
            )
            return
        }
        val target = tracks.firstOrNull { it.id == trackId }
        val builder = player.trackSelectionParameters.buildUpon()
        if (target == null || target.groupIndex == null || target.trackIndex == null) {
            builder.clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        } else {
            val group = player.currentTracks.groups.getOrNull(target.groupIndex)
            if (group != null) {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, target.trackIndex))
            }
        }
        player.trackSelectionParameters = builder.build()
        _playbackState.value = _playbackState.value.copy(
            audioTracks = tracks.map { it.copy(isSelected = it.id == trackId) },
            selectedAudioTrackId = trackId
        )
    }

    fun selectSubtitleTrack(trackId: String?) {
        if (castState.value.isCasting) {
            castController.setCastSubtitlesEnabled(trackId != null)
        }
        val player = exoPlayer
        if (player == null) {
            val updated = _playbackState.value.subtitleTracks.map {
                it.copy(isSelected = it.id == trackId)
            }
            _playbackState.value = _playbackState.value.copy(
                subtitleTracks = updated,
                selectedSubtitleTrackId = trackId
            )
            return
        }

        val currentTracks = _playbackState.value.subtitleTracks
        val target = currentTracks.firstOrNull { it.id == trackId }
        val builder = player.trackSelectionParameters.buildUpon()
        if (target == null || target.groupIndex == null || target.trackIndex == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        } else {
            val group = player.currentTracks.groups.getOrNull(target.groupIndex)
            if (group != null) {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, target.trackIndex))
            }
        }
        player.trackSelectionParameters = builder.build()

        val updated = currentTracks.map { it.copy(isSelected = it.id == trackId) }
        _playbackState.value = _playbackState.value.copy(
            subtitleTracks = updated,
            selectedSubtitleTrackId = trackId
        )
    }

    fun attachExternalSubtitle(uri: Uri) {
        val current = _playbackState.value.currentVideo ?: return
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        store.addAttachedSubtitleUri(current.normalizedPath, uri.toString())

        val resumePos = _playbackState.value.positionMs
        val wasPlaying = _playbackState.value.isPlaying
        val player = getExoPlayer()
        val mediaItem = buildMediaItem(current) ?: return
        if (player != null) {
            runCatching {
                player.setMediaItem(mediaItem, resumePos)
                player.prepare()
                player.setPlaybackSpeed(_playbackState.value.playbackSpeed)
                applyPlayerVolume(player)
                player.playWhenReady = wasPlaying
            }
        } else {
            val label = resolveUriDisplayName(uri)
            val newTrack = VideoSubtitleTrack(
                id = "ext_${uri.toString().hashCode()}",
                label = label,
                language = null,
                sidecarUri = uri,
                isSelected = true
            )
            val updated = _playbackState.value.subtitleTracks.map { it.copy(isSelected = false) } + newTrack
            _playbackState.value = _playbackState.value.copy(
                subtitleTracks = updated,
                selectedSubtitleTrackId = newTrack.id
            )
        }
        Toast.makeText(context, "Added subtitle: ${resolveUriDisplayName(uri)}", Toast.LENGTH_SHORT).show()
    }

    /**
     * Toggle background playback inside the player screen without forcibly dismissing the player UI.
     * When enabled, keeps audio alive in the foreground service when screen turns off or app backgrounds.
     * When disabled, returns cleanly to normal foreground-only video playback.
     */
    fun toggleBackgroundPlaybackMode(): Boolean {
        val nextArmed = !_playbackState.value.isBackgroundPlaybackArmed && !_playbackState.value.isBackgroundAudioActive
        return if (nextArmed) {
            if (!com.example.data.local.VaultManager(context.applicationContext).isVipActive()) {
                Toast.makeText(
                    context,
                    "Background video playback is a VIP benefit. Become a VIP Member to unlock it.",
                    Toast.LENGTH_SHORT
                ).show()
                return false
            }
            val current = _playbackState.value.currentVideo ?: return false
            val player = getExoPlayer()
            if (player != null && player.currentMediaItem == null) {
                buildMediaItem(current)?.let { item ->
                    player.setMediaItem(item, _playbackState.value.positionMs)
                    player.prepare()
                }
            }
            _playbackState.value = _playbackState.value.copy(
                isBackgroundPlaybackArmed = true,
                isBackgroundAudioActive = true
            )
            VideoPlaybackService.startOrUpdate(context)
            Toast.makeText(context, "Background playback enabled for \"${current.title}\"", Toast.LENGTH_SHORT).show()
            true
        } else {
            deactivateBackgroundPlayback()
            false
        }
    }

    fun deactivateBackgroundPlayback() {
        _playbackState.value = _playbackState.value.copy(
            isBackgroundPlaybackArmed = false,
            isBackgroundAudioActive = false
        )
        VideoPlaybackService.stop(context)
        Toast.makeText(context, "Background playback disabled", Toast.LENGTH_SHORT).show()
    }

    /**
     * Strictly opt-in only: activates foreground background audio playback and minimizes
     * the player overlay (e.g., from Shorts or "Minimize to Background").
     * Requires active VIP Membership.
     */
    fun activateBackgroundPlayback() {
        if (!com.example.data.local.VaultManager(context.applicationContext).isVipActive()) {
            Toast.makeText(
                context,
                "Background video playback is a VIP benefit. Become a VIP Member to unlock it.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val current = _playbackState.value.currentVideo ?: return
        pauseMusicIfPlaying()
        val player = getExoPlayer()
        if (player != null) {
            if (player.currentMediaItem == null) {
                buildMediaItem(current)?.let { item ->
                    player.setMediaItem(item, _playbackState.value.positionMs)
                    player.prepare()
                }
            }
            applyPlayerVolume(player)
            player.playWhenReady = true
            player.play()
        }
        _playbackState.value = _playbackState.value.copy(
            isBackgroundAudioActive = true,
            isBackgroundPlaybackArmed = true,
            isPlaying = true,
            isPlayerOpen = false,
            isFullscreen = false,
            controlsVisible = false
        )
        startProgressPolling()
        VideoPlaybackService.startOrUpdate(context)
        Toast.makeText(context, "Playing \"${current.title}\" in background", Toast.LENGTH_SHORT).show()
    }

    /**
     * Normal player close: pauses unless user explicitly armed/activated Background Playback.
     */
    fun exitPlayerWithoutBackground() {
        autoHideJob?.cancel()
        persistProgressIfChanged(force = true)
        val keepBg = _playbackState.value.isBackgroundPlaybackArmed || _playbackState.value.isBackgroundAudioActive
        if (!keepBg) {
            runCatching { exoPlayer?.pause() }
            runCatching { exoPlayer?.repeatMode = Player.REPEAT_MODE_OFF }
            VideoPlaybackService.stop(context)
        } else {
            VideoPlaybackService.startOrUpdate(context)
        }
        _playbackState.value = _playbackState.value.copy(
            isPlaying = if (keepBg) _playbackState.value.isPlaying else false,
            isBackgroundAudioActive = keepBg,
            isAudioOnlyMode = false,
            isInPipMode = false,
            isPlayerOpen = false,
            isFullscreen = false,
            isLocked = false
        )
    }

    fun reopenPlayerFromBackground() {
        if (_playbackState.value.currentVideo == null) return
        _playbackState.value = _playbackState.value.copy(
            isPlayerOpen = true,
            isFullscreen = false,
            controlsVisible = true
        )
        scheduleControlsAutoHide()
    }

    fun stopBackgroundPlayback() {
        autoHideJob?.cancel()
        sleepTimerJob?.cancel()
        persistProgressIfChanged(force = true)
        runCatching {
            exoPlayer?.pause()
            exoPlayer?.stop()
        }
        _playbackState.value = _playbackState.value.copy(
            isBackgroundAudioActive = false,
            isBackgroundPlaybackArmed = false,
            isPlaying = false,
            isPlayerOpen = false,
            isFullscreen = false,
            isLocked = false,
            sleepTimerRemainingSec = null,
            abRepeatStartMs = null,
            abRepeatEndMs = null
        )
        VideoPlaybackService.stop(context)
    }

    fun hasNextVideoInQueue(): Boolean {
        val queue = _playbackState.value.queue
        val cur = _playbackState.value.currentVideo ?: return false
        if (queue.size <= 1) return false
        if (_playbackState.value.isShuffleEnabled || _playbackState.value.loopMode == VideoLoopMode.ALL) return true
        val idx = queue.indexOfFirst { it.normalizedPath == cur.normalizedPath }
        return idx >= 0 && idx + 1 < queue.size
    }

    fun hasPreviousVideoInQueue(): Boolean {
        val queue = _playbackState.value.queue
        val cur = _playbackState.value.currentVideo ?: return false
        if (queue.size <= 1) return false
        if (_playbackState.value.isShuffleEnabled || _playbackState.value.loopMode == VideoLoopMode.ALL) return true
        val idx = queue.indexOfFirst { it.normalizedPath == cur.normalizedPath }
        return idx > 0
    }

    fun skipToNextInQueue(wrapAround: Boolean = _playbackState.value.loopMode == VideoLoopMode.ALL) {
        val queue = _playbackState.value.queue
        val cur = _playbackState.value.currentVideo ?: return
        if (queue.isEmpty()) return
        val nextItem = if (_playbackState.value.isShuffleEnabled && queue.size > 1) {
            val candidates = queue.filter { it.normalizedPath != cur.normalizedPath }
            candidates.randomOrNull()
        } else {
            val idx = queue.indexOfFirst { it.normalizedPath == cur.normalizedPath }
            when {
                idx >= 0 && idx + 1 < queue.size -> queue[idx + 1]
                wrapAround && queue.isNotEmpty() -> queue.first()
                else -> null
            }
        } ?: return

        openVideo(
            nextItem,
            queue = queue,
            startFromBeginning = true,
            autoPlay = true,
            overrideStartPositionMs = 0L
        )
        if (_playbackState.value.isBackgroundAudioActive || _playbackState.value.isBackgroundPlaybackArmed) {
            _playbackState.value = _playbackState.value.copy(
                isPlayerOpen = _playbackState.value.isPlayerOpen,
                isBackgroundAudioActive = true
            )
            VideoPlaybackService.startOrUpdate(context)
        }
    }

    fun skipToPreviousInQueue(wrapAround: Boolean = _playbackState.value.loopMode == VideoLoopMode.ALL) {
        val queue = _playbackState.value.queue
        val cur = _playbackState.value.currentVideo ?: return
        if (queue.isEmpty()) return
        if (_playbackState.value.positionMs > 4_000L && queue.size == 1) {
            seekTo(0L)
            return
        }
        val prevItem = if (_playbackState.value.isShuffleEnabled && queue.size > 1) {
            val candidates = queue.filter { it.normalizedPath != cur.normalizedPath }
            candidates.randomOrNull()
        } else {
            val idx = queue.indexOfFirst { it.normalizedPath == cur.normalizedPath }
            when {
                idx > 0 -> queue[idx - 1]
                wrapAround && queue.isNotEmpty() -> queue.last()
                else -> null
            }
        } ?: return

        openVideo(
            prevItem,
            queue = queue,
            startFromBeginning = true,
            autoPlay = true,
            overrideStartPositionMs = 0L
        )
        if (_playbackState.value.isBackgroundAudioActive || _playbackState.value.isBackgroundPlaybackArmed) {
            VideoPlaybackService.startOrUpdate(context)
        }
    }

    fun notifyFileRenamedOrMoved(oldPath: String, newPath: String) {
        scope.launch(Dispatchers.IO) {
            store.updatePathOnRenameOrMove(oldPath, newPath)
            refreshLibrary(showLoading = false)
        }
    }

    fun clearStatusMessage() {
        _libraryState.value = _libraryState.value.copy(statusMessage = null)
    }

    fun clearPlaybackError() {
        _playbackState.value = _playbackState.value.copy(errorMessage = null)
    }

    private fun applyLoopModeToPlayer(player: ExoPlayer, mode: VideoLoopMode) {
        player.repeatMode = when (mode) {
            VideoLoopMode.ONE -> Player.REPEAT_MODE_ONE
            VideoLoopMode.OFF, VideoLoopMode.ALL -> Player.REPEAT_MODE_OFF
        }
    }

    private fun applyPlayerVolume(player: ExoPlayer) {
        val st = _playbackState.value
        player.volume = if (st.isMuted) 0f else st.volume.coerceIn(0f, 1f)
    }

    private fun persistPlayerPreferences() {
        val st = _playbackState.value
        store.savePlayerPreferences(
            VideoPlayerPreferences(
                playbackSpeed = st.playbackSpeed,
                volume = st.volume,
                isMuted = st.isMuted,
                brightness = st.brightness,
                isNightMode = st.isNightMode,
                isShuffleEnabled = st.isShuffleEnabled,
                loopMode = st.loopMode,
                rotationMode = st.rotationMode,
                aspectRatioMode = st.aspectRatioMode,
                subtitleOffsetMs = st.subtitleOffsetMs,
                gesturePrefs = st.gesturePrefs,
                subtitleStyle = st.subtitleStyle,
                enabledQuickTools = st.enabledQuickTools
            )
        )
    }

    private fun buildMediaItem(video: VideoItem): MediaItem? {
        val uri = video.resolveUri() ?: return null
        val offsetMs = _playbackState.value.subtitleOffsetMs
        val sidecars = video.sidecarSubtitles.mapNotNull { subPath ->
            val subFile = File(subPath)
            if (!subFile.exists() || !subFile.isFile) return@mapNotNull null
            val effectiveUri = maybeShiftSubtitleFileUri(subFile, offsetMs) ?: Uri.fromFile(subFile)
            MediaItem.SubtitleConfiguration.Builder(effectiveUri)
                .setMimeType(subtitleMimeFromName(subFile.name))
                .setLabel(subFile.nameWithoutExtension)
                .setSelectionFlags(0)
                .build()
        }
        val externalUris = store.getAttachedSubtitleUris(video.normalizedPath).mapNotNull { raw ->
            val subUri = runCatching { Uri.parse(raw) }.getOrNull() ?: return@mapNotNull null
            val display = resolveUriDisplayName(subUri)
            val effectiveUri = maybeShiftSubtitleContentUri(subUri, display, offsetMs) ?: subUri
            MediaItem.SubtitleConfiguration.Builder(effectiveUri)
                .setMimeType(subtitleMimeFromName(display))
                .setLabel(display.substringBeforeLast('.').ifBlank { "External Subtitle" })
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
        }
        return MediaItem.Builder()
            .setUri(uri)
            .setSubtitleConfigurations(sidecars + externalUris)
            .build()
    }

    private fun maybeShiftSubtitleFileUri(subFile: File, offsetMs: Long): Uri? {
        if (offsetMs == 0L) return null
        val ext = subFile.extension.lowercase()
        if (ext != "srt" && ext != "vtt") return null
        return runCatching {
            val raw = subFile.readText()
            val shifted = shiftSrtOrVttTimestamps(raw, offsetMs, isVtt = ext == "vtt")
            val outDir = File(context.cacheDir, "shifted_subs").apply { mkdirs() }
            val outFile = File(outDir, "shift_${subFile.name.hashCode()}_${offsetMs}.$ext")
            outFile.writeText(shifted)
            Uri.fromFile(outFile)
        }.getOrNull()
    }

    private fun maybeShiftSubtitleContentUri(uri: Uri, displayName: String, offsetMs: Long): Uri? {
        if (offsetMs == 0L) return null
        val ext = displayName.substringAfterLast('.', "srt").lowercase()
        if (ext != "srt" && ext != "vtt") return null
        return runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return null
            val shifted = shiftSrtOrVttTimestamps(raw, offsetMs, isVtt = ext == "vtt")
            val outDir = File(context.cacheDir, "shifted_subs").apply { mkdirs() }
            val outFile = File(outDir, "shift_${uri.toString().hashCode()}_${offsetMs}.$ext")
            outFile.writeText(shifted)
            Uri.fromFile(outFile)
        }.getOrNull()
    }

    private fun shiftSrtOrVttTimestamps(raw: String, offsetMs: Long, isVtt: Boolean): String {
        val pattern = Regex("(\\d{2}:)?(\\d{2}):(\\d{2})([,.])(\\d{3})")
        return pattern.replace(raw) { m ->
            val hours = m.groupValues[1].removeSuffix(":").toLongOrNull() ?: 0L
            val mins = m.groupValues[2].toLongOrNull() ?: 0L
            val secs = m.groupValues[3].toLongOrNull() ?: 0L
            val sep = if (isVtt) "." else m.groupValues[4]
            val millis = m.groupValues[5].toLongOrNull() ?: 0L
            val total = (hours * 3600_000L + mins * 60_000L + secs * 1000L + millis + offsetMs).coerceAtLeast(0L)
            val nh = total / 3600_000L
            val nm = (total % 3600_000L) / 60_000L
            val ns = (total % 60_000L) / 1000L
            val nms = total % 1000L
            if (m.groupValues[1].isNotEmpty()) {
                "%02d:%02d:%02d%s%03d".format(nh, nm, ns, sep, nms)
            } else {
                "%02d:%02d%s%03d".format(nh * 60L + nm, ns, sep, nms)
            }
        }
    }

    private fun isNetworkStreamVideo(video: VideoItem): Boolean {
        val uri = video.contentUriString ?: video.path
        return uri.startsWith("http://", ignoreCase = true) ||
            uri.startsWith("https://", ignoreCase = true) ||
            uri.startsWith("rtsp://", ignoreCase = true)
    }

    private fun isOnMeteredCellular(): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }.getOrDefault(false)
    }

    private fun subtitleMimeFromName(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            lower.endsWith(".ass") || lower.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    private fun resolveUriDisplayName(uri: Uri): String {
        if (uri.scheme == "file") {
            return File(uri.path.orEmpty()).name.ifBlank { "Subtitle" }
        }
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = c.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "External Subtitle"
    }

    private fun extractAudioTracks(tracks: Tracks): List<VideoAudioTrack> {
        val result = mutableListOf<VideoAudioTrack>()
        tracks.groups.forEachIndexed { groupIdx, group ->
            if (group.type == C.TRACK_TYPE_AUDIO) {
                for (trackIdx in 0 until group.length) {
                    val format = group.getTrackFormat(trackIdx)
                    val lang = format.language?.takeIf { it.isNotBlank() && it != "und" }
                    val channels = if (format.channelCount > 0) format.channelCount else 0
                    val label = format.label?.takeIf { it.isNotBlank() }
                        ?: lang?.uppercase()
                        ?: "Audio Track ${result.size + 1}"
                    result.add(
                        VideoAudioTrack(
                            id = "a_g${groupIdx}_t${trackIdx}",
                            label = label,
                            language = lang,
                            channelCount = channels,
                            groupIndex = groupIdx,
                            trackIndex = trackIdx,
                            isSelected = group.isTrackSelected(trackIdx)
                        )
                    )
                }
            }
        }
        return result
    }

    private fun extractSubtitleTracks(tracks: Tracks): List<VideoSubtitleTrack> {
        val result = mutableListOf<VideoSubtitleTrack>()
        tracks.groups.forEachIndexed { groupIdx, group ->
            if (group.type == C.TRACK_TYPE_TEXT) {
                for (trackIdx in 0 until group.length) {
                    val format = group.getTrackFormat(trackIdx)
                    val label = format.label?.takeIf { it.isNotBlank() }
                        ?: format.language?.takeIf { it.isNotBlank() && it != "und" }
                        ?: "Subtitle ${result.size + 1}"
                    result.add(
                        VideoSubtitleTrack(
                            id = "g${groupIdx}_t${trackIdx}",
                            label = label,
                            language = format.language,
                            groupIndex = groupIdx,
                            trackIndex = trackIdx,
                            isSelected = group.isTrackSelected(trackIdx)
                        )
                    )
                }
            }
        }
        return result
    }

    private fun startProgressPolling() {
        progressPollJob?.cancel()
        progressPollJob = scope.launch(Dispatchers.Main.immediate) {
            while (isActive) {
                val player = exoPlayer
                if (player != null) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration.takeIf { it > 0L } ?: _playbackState.value.durationMs
                    val cur = _playbackState.value

                    // Enforce A-B Repeat loop
                    val a = cur.abRepeatStartMs
                    val b = cur.abRepeatEndMs
                    if (a != null && b != null && b > a && pos >= b && cur.isPlaying) {
                        player.seekTo(a)
                        _playbackState.value = cur.copy(positionMs = a, durationMs = dur)
                    } else if (pos != cur.positionMs || dur != cur.durationMs) {
                        _playbackState.value = cur.copy(positionMs = pos, durationMs = dur)
                    }
                    persistProgressIfChanged(force = false)
                }
                delay(350L)
            }
        }
    }

    private fun persistProgressIfChanged(force: Boolean) {
        if (!showVideoHistorySetting) return
        val cur = _playbackState.value
        val vid = cur.currentVideo ?: return
        val dur = maxOf(cur.durationMs, vid.durationMs)
        val autoReclassifyNeeded = !vid.isManualCategoryOverride &&
            dur > 0L &&
            VideoLibraryStore.classifyByDuration(dur) != vid.category
        if (vid.category == VideoCategory.SHORTS && !autoReclassifyNeeded) return
        val pos = if (vid.category == VideoCategory.SHORTS) 0L else cur.positionMs.coerceAtLeast(0L)
        if (!force && !autoReclassifyNeeded && abs(pos - lastPersistedPosMs) < 3000L) return
        lastPersistedPosMs = pos

        val updatedCat = if (vid.isManualCategoryOverride) {
            vid.category
        } else {
            VideoLibraryStore.classifyByDuration(dur)
        }

        scope.launch(Dispatchers.IO) {
            store.savePlaybackProgress(vid, pos, dur)
        }
        val updatedAll = _libraryState.value.allVideos.map { item ->
            if (item.normalizedPath == vid.normalizedPath) {
                val resolvedCat = if (item.isManualCategoryOverride) item.category else updatedCat
                item.copy(lastPositionMs = pos, durationMs = dur, category = resolvedCat)
            } else {
                item
            }
        }
        _libraryState.value = _libraryState.value.copy(
            allVideos = updatedAll,
            films = updatedAll.filter { it.category == VideoCategory.FILMS },
            regularVideos = updatedAll.filter { it.category == VideoCategory.VIDEOS },
            shorts = updatedAll.filter { it.category == VideoCategory.SHORTS }
        )
        if (updatedCat != vid.category) {
            _playbackState.value = cur.copy(
                currentVideo = vid.copy(category = updatedCat, durationMs = dur, lastPositionMs = pos)
            )
        }
    }

    private fun pauseMusicIfPlaying() {
        runCatching {
            val music = MusicPlaybackHolder.getController(context)
            if (playSimultaneouslySetting || music.state.value.settings.playSimultaneouslyWithOtherApps) {
                return
            }
            if (music.state.value.isPlaying) {
                music.pause()
            }
        }
    }

    fun release() {
        refreshJob?.cancel()
        enrichJob?.cancel()
        mediaObserverDebounceJob?.cancel()
        progressPollJob?.cancel()
        autoHideJob?.cancel()
        sleepTimerJob?.cancel()
        if (videoObserverRegistered) {
            try {
                context.contentResolver.unregisterContentObserver(videoMediaObserver)
            } catch (_: Throwable) {
            }
            videoObserverRegistered = false
        }
        castController.release()
        runCatching { exoPlayer?.release() }
        exoPlayer = null
    }
}
