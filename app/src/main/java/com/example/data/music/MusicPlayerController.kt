package com.example.data.music

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.BuildConfig
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.local.IndexedFileDao
import com.example.data.model.FileItem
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

class MusicPlayerController(
    private val context: Context,
    private val scope: CoroutineScope,
    val store: MusicLibraryStore = MusicLibraryStore(context)
) {
    private val _state = MutableStateFlow(
        MusicUiState(
            playlists = store.getPlaylists(),
            settings = store.loadSettings(),
            permissionState = store.checkAudioPermissionState()
        )
    )
    val state: StateFlow<MusicUiState> = _state.asStateFlow()

    private var allRawTracks: List<MusicTrack> = emptyList()
    @Volatile
    private var latestSourceFiles: List<FileItem> = emptyList()

    private var exoPlayer: ExoPlayer? = null
    private var refreshJob: Job? = null
    private var mediaObserverDebounceJob: Job? = null
    private var progressJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var crossfadeJob: Job? = null
    private var lyricsFetchJob: Job? = null
    private var receiverRegistered = false
    private var mediaObserverRegistered = false

    private val audioMediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scheduleDebouncedAudioRefresh()
        }
    }

    private val audioConnectionReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val settings = _state.value.settings
            when (action) {
                AudioManager.ACTION_AUDIO_BECOMING_NOISY -> {
                    if (settings.pauseOnHeadphoneDisconnect && _state.value.isPlaying) {
                        pause()
                    }
                    refreshAudioConnectionStatus()
                }
                Intent.ACTION_HEADSET_PLUG -> {
                    val plugged = intent.getIntExtra("state", 0) == 1
                    refreshAudioConnectionStatus()
                    if (plugged && settings.autoPlayOnHeadphoneConnect && _state.value.currentTrack != null && !_state.value.isPlaying) {
                        resume()
                    } else if (!plugged && settings.pauseOnHeadphoneDisconnect && _state.value.isPlaying) {
                        pause()
                    }
                }
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                    val btState = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED)
                    refreshAudioConnectionStatus()
                    if (btState == BluetoothProfile.STATE_CONNECTED &&
                        settings.bluetoothAutoResume &&
                        _state.value.currentTrack != null &&
                        !_state.value.isPlaying
                    ) {
                        resume()
                    } else if (btState == BluetoothProfile.STATE_DISCONNECTED &&
                        settings.pauseOnHeadphoneDisconnect &&
                        _state.value.isPlaying
                    ) {
                        pause()
                    }
                }
            }
        }
    }

    init {
        registerReceivers()
        registerMediaStoreObserver()
        restorePlaybackSnapshotIfIdle()
        scope.launch(Dispatchers.IO) {
            val cacheBytes = store.calculateMusicCacheBytes()
            val btStatus = store.queryBluetoothAndAudioStatus()
            val permState = store.checkAudioPermissionState()
            _state.value = _state.value.copy(
                musicCacheSizeBytes = cacheBytes,
                bluetoothStatus = btStatus,
                permissionState = permState
            )
        }
        refreshLibrary(showLoading = false)
    }

    private fun restorePlaybackSnapshotIfIdle() {
        if (_state.value.currentTrack != null) return
        val snapshot = store.loadPlaybackSnapshot() ?: return
        _state.value = _state.value.copy(
            currentTrack = snapshot.track,
            queue = listOf(snapshot.track),
            queueTitle = context.getString(R.string.status_now_playing),
            currentQueueIndex = 0,
            positionMs = snapshot.positionMs,
            durationMs = snapshot.track.durationMs.coerceAtLeast(0L),
            isPlaying = false,
            isMiniPlayerVisible = false
        )
    }

    fun getAudioSessionId(): Int {
        return try {
            ensurePlayer()?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET
        } catch (_: Throwable) {
            C.AUDIO_SESSION_ID_UNSET
        }
    }

    private fun safeIndexedFileDao(): IndexedFileDao? {
        return try {
            AppDatabase.getDatabase(context).indexedFileDao()
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun ensureLibraryLoadedFromStorage() {
        if (allRawTracks.isNotEmpty()) return
        val currentSettings = _state.value.settings
        val loaded = store.loadAllTracks(
            indexedOverride = latestSourceFiles,
            settings = currentSettings,
            indexedFileDao = safeIndexedFileDao()
        )
        allRawTracks = loaded.rawTracks
        _state.value = _state.value.copy(permissionState = loaded.permissionState)
        rebuildDerivedCollections()
    }

    fun refreshLibrary(showLoading: Boolean = true) {
        val immediatePerm = store.checkAudioPermissionState()
        if (showLoading) {
            _state.value = _state.value.copy(
                isLoadingLibrary = true,
                permissionState = immediatePerm
            )
        } else {
            _state.value = _state.value.copy(permissionState = immediatePerm)
        }
        refreshJob?.cancel()
        refreshJob = scope.launch(Dispatchers.IO) {
            val currentSettings = _state.value.settings
            val loaded = store.loadAllTracks(
                indexedOverride = latestSourceFiles,
                settings = currentSettings,
                indexedFileDao = safeIndexedFileDao()
            )
            val cacheBytes = store.calculateMusicCacheBytes()
            withContext(Dispatchers.Main.immediate) {
                allRawTracks = loaded.rawTracks
                _state.value = _state.value.copy(
                    permissionState = loaded.permissionState,
                    isLoadingLibrary = false,
                    musicCacheSizeBytes = cacheBytes
                )
                rebuildDerivedCollections()
            }
        }
    }

    private fun scheduleDebouncedAudioRefresh() {
        mediaObserverDebounceJob?.cancel()
        mediaObserverDebounceJob = scope.launch {
            delay(250L)
            refreshLibrary(showLoading = false)
        }
    }

    private fun registerMediaStoreObserver() {
        if (mediaObserverRegistered) return
        try {
            context.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                audioMediaObserver
            )
            mediaObserverRegistered = true
        } catch (_: Throwable) {
        }
    }

    private fun isHiddenAudioPath(path: String): Boolean {
        return MusicLibraryStore.isHiddenOrTrashPath(path)
    }

    private fun registerReceivers() {
        if (receiverRegistered) return
        try {
            val filter = IntentFilter().apply {
                addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
                addAction(Intent.ACTION_HEADSET_PLUG)
                addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(audioConnectionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                ContextCompat.registerReceiver(
                    context,
                    audioConnectionReceiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
            }
            receiverRegistered = true
        } catch (_: Throwable) {
        }
    }

    private fun buildMusicAudioAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    private fun applyAudioFocusPolicy(player: ExoPlayer) {
        val simultaneous = _state.value.settings.playSimultaneouslyWithOtherApps
        runCatching {
            player.setAudioAttributes(buildMusicAudioAttributes(), !simultaneous)
        }
    }

    private fun ensurePlayer(): ExoPlayer? {
        if (exoPlayer != null) return exoPlayer
        return try {
            val attrs = buildMusicAudioAttributes()
            val simultaneous = _state.value.settings.playSimultaneouslyWithOtherApps
            ExoPlayer.Builder(context)
                .setAudioAttributes(attrs, !simultaneous)
                .setHandleAudioBecomingNoisy(true)
                .build().also { player ->
                    player.addListener(object : Player.Listener {
                        override fun onIsPlayingChanged(isPlaying: Boolean) {
                            _state.value = _state.value.copy(isPlaying = isPlaying)
                            if (isPlaying) startProgressLoop() else stopProgressLoop()
                        }

                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_READY) {
                                val d = player.duration
                                if (d > 0L) {
                                    _state.value = _state.value.copy(durationMs = d)
                                }
                            } else if (playbackState == Player.STATE_ENDED) {
                                handleTrackEnded()
                            }
                        }
                    })
                    exoPlayer = player
                }
        } catch (_: Throwable) {
            null
        }
    }

    fun syncIndexedAudioFiles(files: List<FileItem>) {
        val visibleFiles = files.filterNot { isHiddenAudioPath(it.path) }
        latestSourceFiles = visibleFiles
        refreshLibrary(showLoading = allRawTracks.isEmpty() && visibleFiles.isNotEmpty())
    }

    private fun rebuildDerivedCollections() {
        val current = _state.value
        val favPaths = store.getFavoritePaths()
        val tracksWithFav = allRawTracks.map { it.copy(isFavorite = favPaths.contains(it.path)) }
        allRawTracks = tracksWithFav

        val filtered = store.applyFilters(tracksWithFav, current.settings)
        val byPath = tracksWithFav.associateBy { it.path }

        val unknownArtist = context.getString(R.string.music_unknown_artist)
        val unknownAlbum = context.getString(R.string.music_unknown_album)
        val defaultFolder = context.getString(R.string.music_folder_default)

        val artists = filtered
            .groupBy { it.artist.ifBlank { unknownArtist } }
            .entries
            .sortedBy { it.key.lowercase() }
            .map { (name, list) ->
                MusicArtist(
                    name = name,
                    tracks = list.sortedBy { it.title.lowercase() }
                )
            }

        val albums = filtered
            .groupBy { it.album.ifBlank { unknownAlbum } }
            .entries
            .sortedBy { it.key.lowercase() }
            .map { (albumName, list) ->
                val primaryArtist = list
                    .groupingBy { it.artist }
                    .eachCount()
                    .maxByOrNull { it.value }?.key ?: unknownArtist
                MusicAlbum(
                    name = albumName,
                    artist = primaryArtist,
                    tracks = list.sortedBy { it.title.lowercase() }
                )
            }

        val folders = filtered
            .groupBy { it.folderPath }
            .entries
            .sortedBy { it.value.firstOrNull()?.folderName?.lowercase() ?: "" }
            .map { (folderPath, list) ->
                MusicFolder(
                    name = list.firstOrNull()?.folderName ?: File(folderPath).name.ifBlank { defaultFolder },
                    path = folderPath,
                    tracks = list.sortedBy { it.title.lowercase() }
                )
            }

        val playlists = store.getPlaylists()
        val favorites = tracksWithFav.filter { it.isFavorite }
        val recents = store.getRecentlyPlayed()
            .mapNotNull { entry ->
                byPath[entry.trackPath]?.let { track ->
                    MusicRecentlyPlayedItem(track = track, playedAtMs = entry.playedAtMs)
                }
            }

        val updatedCurrentTrack = current.currentTrack?.let { cur ->
            byPath[cur.path] ?: cur.copy(isFavorite = favPaths.contains(cur.path))
        }
        var updatedQueue = current.queue.map { q ->
            byPath[q.path] ?: q.copy(isFavorite = favPaths.contains(q.path))
        }
        var updatedQueueIndex = current.currentQueueIndex
        if (updatedCurrentTrack != null && updatedQueue.size <= 1 && filtered.size > 1) {
            val foundIdx = filtered.indexOfFirst { it.path == updatedCurrentTrack.path }
            if (foundIdx >= 0) {
                updatedQueue = filtered
                updatedQueueIndex = foundIdx
            }
        }

        _state.value = current.copy(
            rawTracksCount = tracksWithFav.size,
            allTracks = filtered,
            artists = artists,
            albums = albums,
            folders = folders,
            playlists = playlists,
            favoriteTracks = favorites,
            recentlyPlayed = recents,
            currentTrack = updatedCurrentTrack,
            queue = updatedQueue,
            currentQueueIndex = updatedQueueIndex
        )
    }

    fun setQueueTitle(title: String) {
        if (title.isNotBlank()) {
            _state.value = _state.value.copy(queueTitle = title)
        }
    }

    private fun inferQueueTitle(queueSource: List<MusicTrack>): String {
        val st = _state.value
        val nowPlayingTitle = context.getString(R.string.status_now_playing)
        val unknownAlbum = context.getString(R.string.music_unknown_album)
        if (queueSource.isEmpty()) return nowPlayingTitle
        val sourcePaths = queueSource.map { it.path }
        if (st.favoriteTracks.isNotEmpty() && sourcePaths == st.favoriteTracks.map { it.path }) {
            return context.getString(R.string.favorites_title)
        }
        st.playlists.firstOrNull { pl ->
            val resolved = resolvePlaylistTracks(pl).map { it.path }
            resolved.isNotEmpty() && resolved == sourcePaths
        }?.let { return it.name }
        st.albums.firstOrNull { alb ->
            alb.tracks.isNotEmpty() && alb.tracks.map { it.path } == sourcePaths
        }?.let { return it.name }
        st.artists.firstOrNull { art ->
            art.tracks.isNotEmpty() && art.tracks.map { it.path } == sourcePaths
        }?.let { return it.name }
        st.folders.firstOrNull { folder ->
            folder.tracks.isNotEmpty() && folder.tracks.map { it.path } == sourcePaths
        }?.let { return it.name }
        if (st.recentlyPlayed.isNotEmpty() && sourcePaths == st.recentlyPlayed.map { it.track.path }) {
            return context.getString(R.string.music_tab_recently_played)
        }
        if (st.allTracks.isNotEmpty() && sourcePaths == st.allTracks.map { it.path }) {
            return context.getString(R.string.music_tab_all_songs)
        }
        return if (queueSource.size == 1) queueSource.first().album.takeIf {
            it.isNotBlank() && it != "Unknown Album" && it != unknownAlbum
        } ?: nowPlayingTitle else nowPlayingTitle
    }

    fun playTrack(
        track: MusicTrack,
        queueSource: List<MusicTrack> = _state.value.allTracks,
        queueTitle: String = inferQueueTitle(queueSource)
    ) {
        if (!MusicFormatPolicy.isAudioOnlySupportedMusicTrack(context, track)) {
            return
        }
        val filteredSource = queueSource.filter { MusicFormatPolicy.isAudioOnlySupportedMusicTrack(context, it) }
        val activeQueue = if (filteredSource.any { it.path == track.path }) {
            filteredSource
        } else {
            listOf(track) + filteredSource
        }
        val index = activeQueue.indexOfFirst { it.path == track.path }.coerceAtLeast(0)
        loadAndStartTrack(
            track = activeQueue[index],
            queue = activeQueue,
            index = index,
            queueTitle = queueTitle
        )
    }

    fun playFileItem(fileItem: FileItem) {
        if (!MusicFormatPolicy.isAudioOnlySupportedMusicItem(context, fileItem)) {
            return
        }
        val normalizedTarget = MusicLibraryStore.normalizePath(fileItem.path)
        val existing = allRawTracks.firstOrNull { MusicLibraryStore.normalizePath(it.path) == normalizedTarget }
        if (existing != null) {
            playTrack(existing, _state.value.allTracks.ifEmpty { listOf(existing) }, context.getString(R.string.music_tab_all_songs))
            return
        }
        val folderFile = File(fileItem.path).parentFile
        val fallbackTrack = MusicTrack(
            path = fileItem.path,
            fileName = fileItem.name,
            title = File(fileItem.path).nameWithoutExtension.ifBlank { fileItem.name },
            artist = context.getString(R.string.music_unknown_artist),
            album = context.getString(R.string.music_unknown_album),
            folderPath = fileItem.parentDirectory.ifBlank { folderFile?.absolutePath ?: "" },
            folderName = folderFile?.name ?: context.getString(R.string.music_folder_default),
            durationMs = 0L,
            sizeBytes = fileItem.sizeBytes,
            dateModifiedMs = fileItem.modifiedTime,
            mimeType = fileItem.mimeType,
            isFavorite = store.getFavoritePaths().contains(fileItem.path),
            contentUriString = fileItem.contentUriString
        )
        // Play manually opened non-music audio files cleanly without mixing them into the Music library queue/history.
        loadAndStartTrack(
            track = fallbackTrack,
            queue = listOf(fallbackTrack),
            index = 0,
            queueTitle = context.getString(R.string.status_now_playing),
            recordInLibraryHistory = false
        )
    }

    fun playAll(
        tracks: List<MusicTrack>,
        shuffle: Boolean = false,
        queueTitle: String = inferQueueTitle(tracks)
    ) {
        val supported = tracks.filter { MusicFormatPolicy.isAudioOnlySupportedMusicTrack(context, it) }
        if (supported.isEmpty()) return
        val ordered = if (shuffle) supported.shuffled() else supported
        if (shuffle && !_state.value.isShuffleEnabled) {
            _state.value = _state.value.copy(isShuffleEnabled = true)
        }
        loadAndStartTrack(track = ordered.first(), queue = ordered, index = 0, queueTitle = queueTitle)
    }

    private fun loadAndStartTrack(
        track: MusicTrack,
        queue: List<MusicTrack>,
        index: Int,
        queueTitle: String = _state.value.queueTitle,
        recordInLibraryHistory: Boolean = true
    ) {
        if (recordInLibraryHistory) {
            store.recordRecentlyPlayed(track.path)
            store.savePlaybackSnapshot(track, 0L)
        }
        val player = ensurePlayer()
        val mediaItem = buildMediaItem(track)

        _state.value = _state.value.copy(
            currentTrack = track,
            queue = queue,
            queueTitle = queueTitle.ifBlank { context.getString(R.string.status_now_playing) },
            currentQueueIndex = index,
            positionMs = 0L,
            durationMs = track.durationMs.coerceAtLeast(0L),
            isPlaying = mediaItem != null,
            isMiniPlayerVisible = true
        )

        if (player != null && mediaItem != null) {
            try {
                applyAudioFocusPolicy(player)
                crossfadeJob?.cancel()
                val curSettings = _state.value.settings
                player.volume = if (curSettings.crossfadeEnabled) 0.15f else 1.0f
                player.setMediaItem(mediaItem)
                player.prepare()
                player.playWhenReady = true
                player.play()
                startProgressLoop()
                if (curSettings.crossfadeEnabled) {
                    val durationMs = curSettings.crossfadeLengthMs.coerceIn(500, 12000)
                    crossfadeJob = scope.launch {
                        val steps = 16
                        val stepDelay = (durationMs.toLong() / steps).coerceAtLeast(30L)
                        for (step in 1..steps) {
                            delay(stepDelay)
                            val fraction = step / steps.toFloat()
                            runCatching { player.volume = (0.15f + 0.85f * fraction).coerceIn(0f, 1f) }
                        }
                        runCatching { player.volume = 1f }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        rebuildDerivedCollections()
        if (_state.value.isPlaying) {
            com.example.music.MusicPlaybackService.startOrUpdate(context)
        }
        maybeFetchOnlineLyricsIfNeeded(track)
    }

    private fun maybeFetchOnlineLyricsIfNeeded(track: MusicTrack) {
        val curSettings = _state.value.settings
        if (!curSettings.autoMatchOnlineLyrics || !track.lyricsText.isNullOrBlank()) return
        lyricsFetchJob?.cancel()
        lyricsFetchJob = scope.launch(Dispatchers.IO) {
            val fetched = fetchOnlineLyricsFromLrcLib(track.artist, track.title)
            if (!fetched.isNullOrBlank()) {
                allRawTracks = allRawTracks.map { item ->
                    if (item.path == track.path) item.copy(lyricsText = fetched) else item
                }
                withContext(Dispatchers.Main.immediate) {
                    val cur = _state.value.currentTrack
                    if (cur?.path == track.path) {
                        _state.value = _state.value.copy(
                            currentTrack = cur.copy(lyricsText = fetched)
                        )
                    }
                    rebuildDerivedCollections()
                }
            }
        }
    }

    private fun fetchOnlineLyricsFromLrcLib(artist: String, title: String): String? {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return null
        val cleanArtist = if (artist.equals("Unknown Artist", ignoreCase = true) ||
            artist.equals(context.getString(R.string.music_unknown_artist), ignoreCase = true)
        ) "" else artist.trim()
        var conn: java.net.HttpURLConnection? = null
        return try {
            val encTitle = java.net.URLEncoder.encode(cleanTitle, "UTF-8")
            val encArtist = java.net.URLEncoder.encode(cleanArtist, "UTF-8")
            val urlStr = "https://lrclib.net/api/get?track_name=$encTitle&artist_name=$encArtist"
            conn = (java.net.URL(urlStr).openConnection() as? java.net.HttpURLConnection) ?: return null
            conn.connectTimeout = 4_000
            conn.readTimeout = 4_000
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", "LinkUpMediaPlayer/${BuildConfig.VERSION_NAME}")
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = org.json.JSONObject(body)
            val plain = json.optString("plainLyrics", "").trim()
            if (plain.isNotBlank()) return plain
            val synced = json.optString("syncedLyrics", "").trim()
            if (synced.isNotBlank()) {
                synced.lines()
                    .map { it.replace(Regex("\\[\\d{1,2}:\\d{2}(?:[.:]\\d{1,3})?\\]"), "").trim() }
                    .filter { it.isNotBlank() }
                    .joinToString("\n")
                    .takeIf { it.isNotBlank() }
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun buildMediaItem(track: MusicTrack): MediaItem? {
        val file = File(track.path)
        return when {
            file.exists() && file.canRead() -> MediaItem.fromUri(Uri.fromFile(file))
            !track.contentUriString.isNullOrBlank() -> MediaItem.fromUri(Uri.parse(track.contentUriString))
            track.path.startsWith("content://") -> MediaItem.fromUri(Uri.parse(track.path))
            else -> null
        }
    }

    fun togglePlayPause() {
        val current = _state.value.currentTrack
        if (current == null) {
            val first = _state.value.allTracks.firstOrNull() ?: return
            playTrack(first, _state.value.allTracks)
            return
        }
        if (_state.value.isPlaying) {
            pause()
        } else {
            resume()
        }
    }

    fun pause() {
        try {
            exoPlayer?.pause()
        } catch (_: Throwable) {
        }
        _state.value = _state.value.copy(isPlaying = false)
        store.savePlaybackSnapshot(_state.value.currentTrack, _state.value.positionMs)
        stopProgressLoop()
    }

    fun resume() {
        val current = _state.value.currentTrack ?: return
        val player = ensurePlayer()
        if (player != null) {
            try {
                if (player.mediaItemCount == 0) {
                    buildMediaItem(current)?.let {
                        player.setMediaItem(it)
                        player.prepare()
                        if (_state.value.positionMs > 0L) {
                            player.seekTo(_state.value.positionMs)
                        }
                    }
                }
                player.play()
            } catch (_: Throwable) {
            }
        }
        _state.value = _state.value.copy(
            isPlaying = true,
            isMiniPlayerVisible = true
        )
        store.savePlaybackSnapshot(current, _state.value.positionMs)
        startProgressLoop()
        com.example.music.MusicPlaybackService.startOrUpdate(context)
    }

    fun skipNext() {
        var queue = _state.value.queue
        if (queue.size <= 1 && _state.value.allTracks.size > 1) {
            queue = _state.value.allTracks
        }
        if (queue.isEmpty()) {
            val tracks = _state.value.allTracks
            if (tracks.isNotEmpty()) {
                loadAndStartTrack(tracks.first(), tracks, 0)
            }
            return
        }
        val currentPath = _state.value.currentTrack?.path
        val currentIdx = if (currentPath != null) {
            queue.indexOfFirst { it.path == currentPath }.takeIf { it >= 0 } ?: _state.value.currentQueueIndex
        } else {
            _state.value.currentQueueIndex
        }
        val nextIdx = if (_state.value.isShuffleEnabled && queue.size > 1) {
            queue.indices.filter { it != currentIdx }.random()
        } else if (currentIdx + 1 < queue.size) {
            currentIdx + 1
        } else {
            0
        }
        loadAndStartTrack(queue[nextIdx], queue, nextIdx)
    }

    fun skipPrevious() {
        var queue = _state.value.queue
        if (queue.size <= 1 && _state.value.allTracks.size > 1) {
            queue = _state.value.allTracks
        }
        if (queue.isEmpty()) {
            val tracks = _state.value.allTracks
            if (tracks.isNotEmpty()) {
                loadAndStartTrack(tracks.first(), tracks, 0)
            }
            return
        }
        if (_state.value.positionMs > 4000L) {
            seekTo(0L)
            return
        }
        val currentPath = _state.value.currentTrack?.path
        val currentIdx = if (currentPath != null) {
            queue.indexOfFirst { it.path == currentPath }.takeIf { it >= 0 } ?: _state.value.currentQueueIndex
        } else {
            _state.value.currentQueueIndex
        }
        val prevIdx = if (currentIdx > 0) currentIdx - 1 else queue.lastIndex
        loadAndStartTrack(queue[prevIdx], queue, prevIdx)
    }

    private fun handleTrackEnded() {
        val state = _state.value
        val queue = state.queue
        when (state.repeatMode) {
            MusicRepeatMode.ONE -> {
                state.currentTrack?.let { loadAndStartTrack(it, queue, state.currentQueueIndex) }
            }
            MusicRepeatMode.ALL -> {
                if (queue.isNotEmpty()) skipNext()
            }
            MusicRepeatMode.OFF -> {
                if (state.isShuffleEnabled && queue.size > 1) {
                    skipNext()
                } else if (state.currentQueueIndex + 1 < queue.size) {
                    val nextIdx = state.currentQueueIndex + 1
                    loadAndStartTrack(queue[nextIdx], queue, nextIdx)
                } else {
                    _state.value = state.copy(
                        isPlaying = false,
                        positionMs = 0L,
                        isMiniPlayerVisible = false
                    )
                    try {
                        exoPlayer?.seekTo(0L)
                        exoPlayer?.pause()
                    } catch (_: Throwable) {
                    }
                    com.example.music.MusicPlaybackService.stop(context)
                }
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        try {
            exoPlayer?.seekTo(clamped)
        } catch (_: Throwable) {
        }
        _state.value = _state.value.copy(positionMs = clamped)
        store.savePlaybackSnapshot(_state.value.currentTrack, clamped)
    }

    fun toggleShuffle() {
        val next = !_state.value.isShuffleEnabled
        _state.value = _state.value.copy(isShuffleEnabled = next)
    }

    fun cycleRepeatMode() {
        val next = when (_state.value.repeatMode) {
            MusicRepeatMode.OFF -> MusicRepeatMode.ALL
            MusicRepeatMode.ALL -> MusicRepeatMode.ONE
            MusicRepeatMode.ONE -> MusicRepeatMode.OFF
        }
        _state.value = _state.value.copy(repeatMode = next)
    }

    fun openFullPlayer() {
        _state.value = _state.value.copy(isFullPlayerOpen = true)
    }

    fun closeFullPlayer() {
        _state.value = _state.value.copy(isFullPlayerOpen = false)
    }

    // Queue Manipulation
    fun playNextInQueue(track: MusicTrack) {
        val curState = _state.value
        if (curState.currentTrack == null) {
            playTrack(track, listOf(track))
            return
        }
        val mutable = curState.queue.toMutableList()
        val insertIndex = (curState.currentQueueIndex + 1).coerceIn(0, mutable.size)
        mutable.add(insertIndex, track)
        _state.value = curState.copy(queue = mutable)
    }

    fun addToQueue(track: MusicTrack) {
        val curState = _state.value
        if (curState.currentTrack == null) {
            playTrack(track, listOf(track))
            return
        }
        _state.value = curState.copy(queue = curState.queue + track)
    }

    fun removeFromQueue(index: Int) {
        val curState = _state.value
        if (index !in curState.queue.indices) return
        val mutable = curState.queue.toMutableList()
        mutable.removeAt(index)
        if (mutable.isEmpty()) {
            clearQueue()
            return
        }
        when {
            index < curState.currentQueueIndex -> {
                _state.value = curState.copy(
                    queue = mutable,
                    currentQueueIndex = curState.currentQueueIndex - 1
                )
            }
            index == curState.currentQueueIndex -> {
                val nextIdx = index.coerceAtMost(mutable.lastIndex)
                loadAndStartTrack(mutable[nextIdx], mutable, nextIdx)
            }
            else -> {
                _state.value = curState.copy(queue = mutable)
            }
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val curState = _state.value
        if (fromIndex !in curState.queue.indices || toIndex !in curState.queue.indices || fromIndex == toIndex) return
        val mutable = curState.queue.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        val currentPath = curState.currentTrack?.path
        val newCurrentIdx = if (currentPath != null) mutable.indexOfFirst { it.path == currentPath } else curState.currentQueueIndex
        _state.value = curState.copy(queue = mutable, currentQueueIndex = newCurrentIdx)
    }

    fun jumpToQueueIndex(index: Int) {
        val queue = _state.value.queue
        if (index in queue.indices) {
            loadAndStartTrack(queue[index], queue, index)
        }
    }

    fun stopAndDismissMiniPlayer() {
        clearQueue()
    }

    fun clearQueue(stopService: Boolean = true) {
        try {
            exoPlayer?.stop()
            exoPlayer?.clearMediaItems()
        } catch (_: Throwable) {
        }
        stopProgressLoop()
        if (stopService) {
            com.example.music.MusicPlaybackService.stop(context)
        }
        store.savePlaybackSnapshot(null, 0L)
        _state.value = _state.value.copy(
            currentTrack = null,
            queue = emptyList(),
            queueTitle = context.getString(R.string.status_now_playing),
            currentQueueIndex = -1,
            isPlaying = false,
            positionMs = 0L,
            durationMs = 0L,
            isFullPlayerOpen = false,
            isMiniPlayerVisible = false
        )
    }

    // Favorites & Playlists & History
    fun toggleFavorite(trackPath: String): Boolean {
        val nowFav = store.toggleFavorite(trackPath)
        rebuildDerivedCollections()
        return nowFav
    }

    fun setFavorite(trackPath: String, favorite: Boolean) {
        store.setFavorite(trackPath, favorite)
        rebuildDerivedCollections()
    }

    fun mergeExternalFavoritePaths(favoritePaths: Set<String>) {
        if (favoritePaths.isEmpty()) return
        var changed = false
        val currentFavs = store.getFavoritePaths()
        favoritePaths.forEach { path ->
            if (path.isNotBlank() && !currentFavs.contains(path)) {
                store.setFavorite(path, true)
                changed = true
            }
        }
        if (changed) {
            rebuildDerivedCollections()
        }
    }

    fun canCreatePlaylist(): Boolean {
        val vaultManager = com.example.data.local.VaultManager(context.applicationContext)
        return vaultManager.canCreateMusicPlaylist(store.getPlaylists().size)
    }

    fun createPlaylist(name: String, initialTrackPaths: List<String> = emptyList()): MusicPlaylist {
        val created = store.createPlaylist(name, initialTrackPaths)
        rebuildDerivedCollections()
        return created
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        store.renamePlaylist(playlistId, newName)
        rebuildDerivedCollections()
    }

    fun deletePlaylist(playlistId: String) {
        store.deletePlaylist(playlistId)
        rebuildDerivedCollections()
    }

    fun addTrackToPlaylist(playlistId: String, trackPath: String) {
        store.addTrackToPlaylist(playlistId, trackPath)
        rebuildDerivedCollections()
    }

    fun removeTrackFromPlaylist(playlistId: String, trackPath: String) {
        store.removeTrackFromPlaylist(playlistId, trackPath)
        rebuildDerivedCollections()
    }

    fun moveTrackInPlaylist(playlistId: String, fromIndex: Int, toIndex: Int) {
        store.moveTrackInPlaylist(playlistId, fromIndex, toIndex)
        rebuildDerivedCollections()
    }

    fun clearRecentlyPlayed() {
        store.clearRecentlyPlayed()
        rebuildDerivedCollections()
    }

    fun resolvePlaylistTracks(playlist: MusicPlaylist): List<MusicTrack> {
        val byPath = allRawTracks.associateBy { it.path }
        return playlist.trackPaths.mapNotNull { byPath[it] }
    }

    fun notifyFileRenamedOrMoved(oldPath: String, newPath: String) {
        val newFile = File(newPath)
        allRawTracks = allRawTracks.map { track ->
            if (track.path == oldPath) {
                val parent = newFile.parentFile
                track.copy(
                    path = newFile.absolutePath,
                    fileName = newFile.name,
                    title = if (track.title == File(oldPath).nameWithoutExtension) newFile.nameWithoutExtension else track.title,
                    folderPath = parent?.absolutePath ?: track.folderPath,
                    folderName = parent?.name ?: track.folderName,
                    dateModifiedMs = newFile.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                )
            } else {
                track
            }
        }
        val cur = _state.value
        val updatedCurrent = cur.currentTrack?.let { curTrack ->
            if (curTrack.path == oldPath) allRawTracks.firstOrNull { it.path == newFile.absolutePath } ?: curTrack
            else curTrack
        }
        val updatedQueue = cur.queue.map { q ->
            if (q.path == oldPath) allRawTracks.firstOrNull { it.path == newFile.absolutePath } ?: q
            else q
        }
        _state.value = cur.copy(currentTrack = updatedCurrent, queue = updatedQueue)
        rebuildDerivedCollections()
    }

    fun notifyFileDeleted(path: String) {
        allRawTracks = allRawTracks.filterNot { it.path == path }
        val cur = _state.value
        if (cur.currentTrack?.path == path) {
            clearQueue()
        } else {
            val updatedQueue = cur.queue.filterNot { it.path == path }
            _state.value = cur.copy(queue = updatedQueue)
        }
        rebuildDerivedCollections()
    }

    // Sleep Timer
    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _state.value = _state.value.copy(sleepTimerRemainingSec = null, sleepTimerTotalSec = null)
            return
        }
        val totalSec = minutes * 60
        _state.value = _state.value.copy(sleepTimerRemainingSec = totalSec, sleepTimerTotalSec = totalSec)
        sleepTimerJob = scope.launch {
            var remaining = totalSec
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining--
                _state.value = _state.value.copy(sleepTimerRemainingSec = remaining)
            }
            if (isActive && remaining <= 0) {
                pause()
                _state.value = _state.value.copy(sleepTimerRemainingSec = null, sleepTimerTotalSec = null)
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _state.value = _state.value.copy(sleepTimerRemainingSec = null, sleepTimerTotalSec = null)
    }

    // Settings
    fun updateSettings(transform: (MusicSettingsState) -> MusicSettingsState) {
        val prev = _state.value.settings
        val updated = transform(prev)
        store.saveSettings(updated)
        _state.value = _state.value.copy(settings = updated)
        if (prev.playSimultaneouslyWithOtherApps != updated.playSimultaneouslyWithOtherApps) {
            exoPlayer?.let { applyAudioFocusPolicy(it) }
        }
        if (prev.musicOnLockscreen != updated.musicOnLockscreen && _state.value.isPlaying) {
            com.example.music.MusicPlaybackService.startOrUpdate(context)
        }
        if (prev.autoMatchOnlineLyrics != updated.autoMatchOnlineLyrics && updated.autoMatchOnlineLyrics) {
            _state.value.currentTrack?.let { maybeFetchOnlineLyricsIfNeeded(it) }
        }
        if (prev.showMusicVideosInAudioLists != updated.showMusicVideosInAudioLists) {
            refreshLibrary(showLoading = false)
        } else {
            rebuildDerivedCollections()
        }
    }

    fun refreshAudioConnectionStatus() {
        _state.value = _state.value.copy(bluetoothStatus = store.queryBluetoothAndAudioStatus())
    }

    fun refreshCacheSize() {
        _state.value = _state.value.copy(musicCacheSizeBytes = store.calculateMusicCacheBytes())
    }

    fun clearMusicCache(): Long {
        val freed = store.clearMusicCache()
        rebuildDerivedCollections()
        _state.value = _state.value.copy(musicCacheSizeBytes = store.calculateMusicCacheBytes())
        return freed
    }

    fun checkForUpdates(): String {
        val msg = context.getString(
            R.string.music_update_up_to_date_fmt,
            BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE
        )
        _state.value = _state.value.copy(updateStatusMessage = msg)
        return msg
    }

    fun onAppBackgrounded() {
        if (!_state.value.settings.backgroundPlaybackEnabled && _state.value.isPlaying) {
            pause()
            com.example.music.MusicPlaybackService.stop(context)
        }
    }

    private fun startProgressLoop() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (isActive) {
                val player = exoPlayer
                if (player != null) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration.takeIf { it > 0L } ?: _state.value.durationMs
                    val effectivePlaying = if (player.playbackState == Player.STATE_READY) {
                        player.isPlaying
                    } else {
                        _state.value.isPlaying
                    }
                    _state.value = _state.value.copy(
                        positionMs = pos,
                        durationMs = dur,
                        isPlaying = effectivePlaying
                    )
                }
                delay(350L)
            }
        }
    }

    private fun stopProgressLoop() {
        progressJob?.cancel()
        progressJob = null
    }

    fun release() {
        refreshJob?.cancel()
        mediaObserverDebounceJob?.cancel()
        stopProgressLoop()
        sleepTimerJob?.cancel()
        crossfadeJob?.cancel()
        lyricsFetchJob?.cancel()
        if (mediaObserverRegistered) {
            try {
                context.contentResolver.unregisterContentObserver(audioMediaObserver)
            } catch (_: Throwable) {
            }
            mediaObserverRegistered = false
        }
        if (receiverRegistered) {
            try {
                context.unregisterReceiver(audioConnectionReceiver)
            } catch (_: Throwable) {
            }
            receiverRegistered = false
        }
        try {
            exoPlayer?.release()
        } catch (_: Throwable) {
        }
        exoPlayer = null
    }
}
