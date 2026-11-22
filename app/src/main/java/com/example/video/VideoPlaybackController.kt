package com.example.video

import android.content.Context
import android.net.Uri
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
import com.example.data.model.FileItem
import com.example.data.music.MusicPlaybackHolder
import com.example.data.video.VideoCategory
import com.example.data.video.VideoItem
import com.example.data.video.VideoLibraryStore
import com.example.data.video.VideoPlaybackState
import com.example.data.video.VideoSubtitleTrack
import com.example.data.video.VideoUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(UnstableApi::class)
class VideoPlaybackController(
    private val context: Context,
    private val scope: CoroutineScope,
    val store: VideoLibraryStore
) {
    private val _libraryState = MutableStateFlow(VideoUiState())
    val libraryState: StateFlow<VideoUiState> = _libraryState.asStateFlow()

    private val _playbackState = MutableStateFlow(VideoPlaybackState())
    val playbackState: StateFlow<VideoPlaybackState> = _playbackState.asStateFlow()

    val castController = VideoCastController(context, scope)
    val castState = castController.castState

    @Volatile
    private var latestIndexedFiles: List<FileItem> = emptyList()

    private var exoPlayer: ExoPlayer? = null
    private var refreshJob: Job? = null
    private var progressPollJob: Job? = null
    private var autoHideJob: Job? = null
    private var lastPersistedPosMs: Long = -1L

    fun getExoPlayer(): ExoPlayer? {
        if (exoPlayer != null) return exoPlayer
        return try {
            val attrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build()
            ExoPlayer.Builder(context)
                .setAudioAttributes(attrs, true)
                .setHandleAudioBecomingNoisy(true)
                .build()
                .apply {
                    addListener(playerListener)
                }
                .also { exoPlayer = it }
        } catch (_: Throwable) {
            null
        }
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
                if (_playbackState.value.isBackgroundAudioActive) {
                    VideoPlaybackService.startOrUpdate(context)
                }
            } else {
                persistProgressIfChanged(force = true)
                if (_playbackState.value.isBackgroundAudioActive) {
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
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = false,
                    controlsVisible = true
                )
                persistProgressIfChanged(force = true)
                if (_playbackState.value.isBackgroundAudioActive) {
                    VideoPlaybackService.startOrUpdate(context)
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            val discovered = extractSubtitleTracks(tracks)
            _playbackState.value = _playbackState.value.copy(
                subtitleTracks = discovered,
                selectedSubtitleTrackId = discovered.firstOrNull { it.isSelected }?.id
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
        refreshLibrary(showLoading = false)
    }

    fun refreshLibrary(showLoading: Boolean = true) {
        refreshJob?.cancel()
        refreshJob = scope.launch(Dispatchers.IO) {
            if (showLoading) {
                _libraryState.value = _libraryState.value.copy(isLoading = true)
            }
            val (permState, allVideos) = store.loadAllVideos(latestIndexedFiles)
            val films = allVideos.filter { it.category == VideoCategory.FILMS }
            val regularVideos = allVideos.filter { it.category == VideoCategory.VIDEOS }
            val shorts = allVideos.filter { it.category == VideoCategory.SHORTS }

            val curVideo = _playbackState.value.currentVideo
            val refreshedCur = curVideo?.let { cur ->
                allVideos.firstOrNull { it.normalizedPath == cur.normalizedPath } ?: cur
            }

            withContext(Dispatchers.Main.immediate) {
                _libraryState.value = VideoUiState(
                    allVideos = allVideos,
                    films = films,
                    regularVideos = regularVideos,
                    shorts = shorts,
                    isLoading = false,
                    permissionState = permState,
                    statusMessage = _libraryState.value.statusMessage
                )
                if (refreshedCur != null && refreshedCur != curVideo) {
                    _playbackState.value = _playbackState.value.copy(currentVideo = refreshedCur)
                }
            }
        }
    }

    fun setVideoCategory(video: VideoItem, targetCategory: VideoCategory) {
        scope.launch(Dispatchers.IO) {
            store.setCategory(video, targetCategory)
            val updatedAll = _libraryState.value.allVideos.map { item ->
                if (item.normalizedPath == video.normalizedPath) item.copy(category = targetCategory) else item
            }
            val updatedFinal = if (updatedAll.any { it.normalizedPath == video.normalizedPath }) {
                updatedAll
            } else {
                listOf(video.copy(category = targetCategory)) + updatedAll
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
                        currentVideo = cur.copy(category = targetCategory)
                    )
                }
            }
        }
    }

    fun openVideo(
        video: VideoItem,
        queue: List<VideoItem> = emptyList(),
        startFromBeginning: Boolean = false,
        autoPlay: Boolean = true
    ) {
        pauseMusicIfPlaying()
        val wasBg = _playbackState.value.isBackgroundAudioActive
        if (wasBg) {
            VideoPlaybackService.stop(context)
        }

        val initialPos = if (!startFromBeginning && video.hasResumeProgress) {
            video.lastPositionMs.coerceAtLeast(0L)
        } else {
            0L
        }

        val resolvedQueue = queue.ifEmpty {
            _libraryState.value.allVideos.filter { it.category == video.category }.ifEmpty { listOf(video) }
        }

        _playbackState.value = _playbackState.value.copy(
            currentVideo = video,
            queue = resolvedQueue,
            isPlayerOpen = true,
            isBackgroundAudioActive = false,
            positionMs = initialPos,
            durationMs = video.durationMs,
            controlsVisible = true,
            errorMessage = null
        )

        val player = getExoPlayer()
        if (player == null) {
            _playbackState.value = _playbackState.value.copy(
                isPlaying = autoPlay,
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
            player.setMediaItem(mediaItem, initialPos)
            player.prepare()
            player.setPlaybackSpeed(_playbackState.value.playbackSpeed)
            applyPlayerVolume(player)
            player.playWhenReady = autoPlay
            _playbackState.value = _playbackState.value.copy(
                isPlaying = autoPlay,
                errorMessage = null
            )
            startProgressPolling()
            scheduleControlsAutoHide()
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
        val target = existing ?: VideoItem(
            normalizedPath = normalized,
            path = fileItem.path,
            contentUriString = fileItem.contentUriString,
            name = fileItem.name,
            title = fileItem.name.substringBeforeLast('.').ifBlank { fileItem.name },
            durationMs = 0L,
            sizeBytes = fileItem.sizeBytes,
            modifiedTime = fileItem.modifiedTime,
            mimeType = fileItem.mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                ?: "video/${fileItem.extension.ifBlank { "mp4" }}",
            extension = fileItem.extension.ifBlank { fileItem.name.substringAfterLast('.', "mp4") },
            folderName = File(fileItem.path).parentFile?.name.orEmpty(),
            category = VideoCategory.VIDEOS,
            sidecarSubtitles = store.findSidecarSubtitles(fileItem.path)
        )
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
        if (state.isBackgroundAudioActive) return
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
            return
        }
        if (player.isPlaying || player.playWhenReady) {
            player.pause()
            _playbackState.value = _playbackState.value.copy(isPlaying = false, controlsVisible = true)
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
        if (_playbackState.value.isBackgroundAudioActive) {
            VideoPlaybackService.startOrUpdate(context)
        }
    }

    fun play() {
        pauseMusicIfPlaying()
        val player = getExoPlayer()
        if (player == null) {
            _playbackState.value = _playbackState.value.copy(isPlaying = true)
        } else {
            player.play()
            _playbackState.value = _playbackState.value.copy(isPlaying = true)
            scheduleControlsAutoHide()
        }
        if (_playbackState.value.isBackgroundAudioActive) {
            VideoPlaybackService.startOrUpdate(context)
        }
    }

    fun pause() {
        runCatching { exoPlayer?.pause() }
        _playbackState.value = _playbackState.value.copy(isPlaying = false, controlsVisible = true)
        autoHideJob?.cancel()
        persistProgressIfChanged(force = true)
        if (_playbackState.value.isBackgroundAudioActive) {
            VideoPlaybackService.startOrUpdate(context)
        }
    }

    fun seekTo(positionMs: Long) {
        val dur = _playbackState.value.durationMs
        val clamped = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        if (castState.value.isCasting) {
            castController.seekCastTo(clamped)
            _playbackState.value = _playbackState.value.copy(positionMs = clamped)
            return
        }
        runCatching { exoPlayer?.seekTo(clamped) }
        _playbackState.value = _playbackState.value.copy(positionMs = clamped)
        scheduleControlsAutoHide()
    }

    fun seekBy(deltaMs: Long) {
        val current = _playbackState.value.positionMs
        seekTo(current + deltaMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 3.0f)
        runCatching { exoPlayer?.setPlaybackSpeed(clamped) }
        _playbackState.value = _playbackState.value.copy(playbackSpeed = clamped)
        scheduleControlsAutoHide()
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        val muted = clamped == 0f
        _playbackState.value = _playbackState.value.copy(
            volume = if (clamped > 0f) clamped else _playbackState.value.volume,
            isMuted = muted
        )
        exoPlayer?.let { applyPlayerVolume(it) }
        scheduleControlsAutoHide()
    }

    fun toggleMute() {
        val nextMuted = !_playbackState.value.isMuted
        _playbackState.value = _playbackState.value.copy(isMuted = nextMuted)
        exoPlayer?.let { applyPlayerVolume(it) }
        scheduleControlsAutoHide()
    }

    fun toggleFullscreen() {
        _playbackState.value = _playbackState.value.copy(
            isFullscreen = !_playbackState.value.isFullscreen,
            controlsVisible = true
        )
        scheduleControlsAutoHide()
    }

    fun setFullscreen(fullscreen: Boolean) {
        _playbackState.value = _playbackState.value.copy(isFullscreen = fullscreen)
    }

    fun toggleControlsVisibility() {
        val next = !_playbackState.value.controlsVisible
        _playbackState.value = _playbackState.value.copy(controlsVisible = next)
        if (next) scheduleControlsAutoHide() else autoHideJob?.cancel()
    }

    fun showControlsTemporarily() {
        _playbackState.value = _playbackState.value.copy(controlsVisible = true)
        scheduleControlsAutoHide()
    }

    fun scheduleControlsAutoHide(timeoutMs: Long = 3500L) {
        autoHideJob?.cancel()
        val state = _playbackState.value
        if (!state.isPlaying || (!state.isPlayerOpen && !state.isFullscreen)) return
        autoHideJob = scope.launch(Dispatchers.Main.immediate) {
            delay(timeoutMs)
            val latest = _playbackState.value
            if (latest.isPlaying && (latest.isPlayerOpen || latest.isFullscreen)) {
                _playbackState.value = latest.copy(controlsVisible = false)
            }
        }
    }

    fun selectSubtitleTrack(trackId: String?) {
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

    /**
     * Strictly opt-in only: activates foreground background audio playback when
     * the user explicitly taps the "Play in Background" button.
     */
    fun activateBackgroundPlayback() {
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
     * Normal player close: MUST NOT start background playback.
     */
    fun exitPlayerWithoutBackground() {
        autoHideJob?.cancel()
        persistProgressIfChanged(force = true)
        if (!_playbackState.value.isBackgroundAudioActive) {
            runCatching { exoPlayer?.pause() }
            runCatching { exoPlayer?.repeatMode = Player.REPEAT_MODE_OFF }
            VideoPlaybackService.stop(context)
        }
        _playbackState.value = _playbackState.value.copy(
            isPlaying = if (_playbackState.value.isBackgroundAudioActive) _playbackState.value.isPlaying else false,
            isPlayerOpen = false,
            isFullscreen = false
        )
    }

    fun reopenPlayerFromBackground() {
        val current = _playbackState.value.currentVideo ?: return
        _playbackState.value = _playbackState.value.copy(
            isPlayerOpen = true,
            isFullscreen = false,
            controlsVisible = true
        )
        scheduleControlsAutoHide()
    }

    fun stopBackgroundPlayback() {
        autoHideJob?.cancel()
        persistProgressIfChanged(force = true)
        runCatching {
            exoPlayer?.pause()
            exoPlayer?.stop()
        }
        _playbackState.value = _playbackState.value.copy(
            isBackgroundAudioActive = false,
            isPlaying = false,
            isPlayerOpen = false,
            isFullscreen = false
        )
        VideoPlaybackService.stop(context)
    }

    fun skipToNextInQueue() {
        val queue = _playbackState.value.queue
        val cur = _playbackState.value.currentVideo ?: return
        val idx = queue.indexOfFirst { it.normalizedPath == cur.normalizedPath }
        if (idx >= 0 && idx + 1 < queue.size) {
            openVideo(queue[idx + 1], queue = queue, startFromBeginning = false, autoPlay = true)
        }
    }

    fun skipToPreviousInQueue() {
        val queue = _playbackState.value.queue
        val cur = _playbackState.value.currentVideo ?: return
        val idx = queue.indexOfFirst { it.normalizedPath == cur.normalizedPath }
        if (idx > 0) {
            openVideo(queue[idx - 1], queue = queue, startFromBeginning = false, autoPlay = true)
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

    private fun applyPlayerVolume(player: ExoPlayer) {
        val st = _playbackState.value
        player.volume = if (st.isMuted) 0f else st.volume.coerceIn(0f, 1f)
    }

    private fun buildMediaItem(video: VideoItem): MediaItem? {
        val uri = video.resolveUri() ?: return null
        val subtitles = video.sidecarSubtitles.mapNotNull { subPath ->
            val subFile = File(subPath)
            if (!subFile.exists() || !subFile.isFile) return@mapNotNull null
            val mime = when (subFile.extension.lowercase()) {
                "vtt" -> MimeTypes.TEXT_VTT
                "ass", "ssa" -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(subFile))
                .setMimeType(mime)
                .setLabel(subFile.nameWithoutExtension)
                .setSelectionFlags(0)
                .build()
        }
        return MediaItem.Builder()
            .setUri(uri)
            .setSubtitleConfigurations(subtitles)
            .build()
    }

    private fun extractSubtitleTracks(tracks: Tracks): List<VideoSubtitleTrack> {
        val result = mutableListOf<VideoSubtitleTrack>()
        tracks.groups.forEachIndexed { groupIdx, group ->
            if (group.type == C.TRACK_TYPE_TEXT) {
                for (trackIdx in 0 until group.length) {
                    val format = group.getTrackFormat(trackIdx)
                    val label = format.label?.takeIf { it.isNotBlank() }
                        ?: format.language?.takeIf { it.isNotBlank() }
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
                    if (pos != cur.positionMs || dur != cur.durationMs) {
                        _playbackState.value = cur.copy(positionMs = pos, durationMs = dur)
                    }
                    persistProgressIfChanged(force = false)
                }
                delay(450L)
            }
        }
    }

    private fun persistProgressIfChanged(force: Boolean) {
        val cur = _playbackState.value
        val vid = cur.currentVideo ?: return
        if (vid.category == VideoCategory.SHORTS) return
        val pos = cur.positionMs.coerceAtLeast(0L)
        val dur = maxOf(cur.durationMs, vid.durationMs)
        if (!force && kotlin.math.abs(pos - lastPersistedPosMs) < 3000L) return
        lastPersistedPosMs = pos

        scope.launch(Dispatchers.IO) {
            store.savePlaybackProgress(vid, pos, dur)
        }
        val updatedAll = _libraryState.value.allVideos.map { item ->
            if (item.normalizedPath == vid.normalizedPath) {
                item.copy(lastPositionMs = pos, durationMs = dur)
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
    }

    private fun pauseMusicIfPlaying() {
        runCatching {
            val music = MusicPlaybackHolder.getController(context)
            if (music.state.value.isPlaying) {
                music.pause()
            }
        }
    }

    fun release() {
        refreshJob?.cancel()
        progressPollJob?.cancel()
        autoHideJob?.cancel()
        castController.release()
        runCatching { exoPlayer?.release() }
        exoPlayer = null
    }
}
