package com.example.data.music

import android.content.ComponentCallbacks2
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import com.example.MemoryTrimRegistry
import com.example.R
import com.example.data.local.IndexedFileDao
import com.example.data.local.StorageScannerEngine
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.util.DevicePerformanceManager
import com.example.util.StoragePermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Collections
import java.util.UUID

class MusicLibraryStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("linkup_music_prefs", Context.MODE_PRIVATE)
    private val artCacheDir: File by lazy {
        File(context.cacheDir, "music_art").apply { if (!exists()) mkdirs() }
    }

    private val metadataCacheMaxEntries: Int
        get() = DevicePerformanceManager.getProfile(context).musicMetaCacheMaxEntries.coerceAtLeast(250)

    private val metadataCache: MutableMap<String, EnrichedMeta> = Collections.synchronizedMap(
        object : LinkedHashMap<String, EnrichedMeta>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, EnrichedMeta>?): Boolean {
                return size > metadataCacheMaxEntries
            }
        }
    )

    private val noArtFingerprintCache = java.util.concurrent.ConcurrentHashMap<String, String>(256)

    init {
        val weakSelf = java.lang.ref.WeakReference(this)
        var listenerRef: ((Int) -> Unit)? = null
        val listener: (Int) -> Unit = { level ->
            val store = weakSelf.get()
            if (store == null) {
                listenerRef?.let { MemoryTrimRegistry.unregister(it) }
            } else {
                when {
                    level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                        synchronized(store.metadataCache) { store.metadataCache.clear() }
                        store.noArtFingerprintCache.clear()
                    }
                    level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                        synchronized(store.metadataCache) {
                            val targetSize = (store.metadataCacheMaxEntries / 4).coerceAtLeast(64)
                            val iter = store.metadataCache.entries.iterator()
                            while (store.metadataCache.size > targetSize && iter.hasNext()) {
                                iter.next()
                                iter.remove()
                            }
                        }
                    }
                }
            }
        }
        listenerRef = listener
        MemoryTrimRegistry.register(listener)
    }

    private data class EnrichedMeta(
        val modifiedTime: Long,
        val sizeBytes: Long,
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
        val bitrateBps: Long,
        val mimeType: String,
        val artworkPath: String?,
        val lyricsText: String?
    )

    private data class RawAudioCandidate(
        val fileItem: FileItem,
        val mediaTitle: String? = null,
        val mediaArtist: String? = null,
        val mediaAlbum: String? = null,
        val mediaAlbumId: Long = 0L,
        val mediaDurationMs: Long = 0L,
        val mediaFolderName: String? = null,
        val fromMediaStore: Boolean = false
    )

    companion object {
        private const val KEY_PLAYLISTS = "playlists_json"
        private const val KEY_FAVORITES = "favorite_track_paths"
        private const val KEY_RECENTLY_PLAYED = "recently_played_json"

        private const val KEY_ANIMATIONS = "music_playback_animations"
        private const val KEY_BG_PLAYBACK = "music_bg_playback"
        private const val KEY_BT_AUTO_RESUME = "music_bt_auto_resume"
        private const val KEY_PAUSE_HEADPHONE = "music_pause_headphone"
        private const val KEY_AUTO_PLAY_HEADPHONE = "music_autoplay_headphone"
        private const val KEY_LYRICS_ENABLED = "music_lyrics_enabled"
        private const val KEY_HIDE_SHORT = "music_hide_short_30s"
        private const val KEY_HIDE_SMALL = "music_hide_small_100kb"
        private const val KEY_EXCLUDE_VOICE = "music_exclude_voice"
        private const val KEY_CROSSFADE_ENABLED = "music_crossfade_enabled"
        private const val KEY_CROSSFADE_LENGTH_MS = "music_crossfade_length_ms"
        private const val KEY_AUTO_MATCH_LYRICS = "music_auto_match_lyrics"
        private const val KEY_MUSIC_ON_LOCKSCREEN = "music_on_lockscreen"
        private const val KEY_NEW_MUSIC_NOTIFS = "music_new_notifications"
        private const val KEY_SHOW_MV_IN_AUDIO = "music_show_mv_in_audio"
        private const val KEY_PLAY_SIMULTANEOUSLY = "music_play_simultaneously"
        private const val KEY_LAST_PLAYBACK_SNAPSHOT = "music_last_playback_snapshot"

        val AUDIO_EXTENSIONS = MusicFormatPolicy.SUPPORTED_MUSIC_EXTENSIONS
        private val VOICE_RECORDING_HINTS = listOf(
            "voice", "recording", "recorder", "call_rec", "callrec", "voicenote", "ptt-", "aud-"
        )

        private val COMMON_AUDIO_SUBFOLDERS = listOf(
            "Music",
            "Download",
            "Downloads",
            "Bluetooth",
            "Audio"
        )

        fun isHiddenOrTrashPath(path: String): Boolean {
            val lower = path.lowercase()
            return lower.contains("/.linkup_hidden/") ||
                lower.endsWith("/.linkup_hidden") ||
                lower.contains("/.linkup_trash/") ||
                lower.endsWith("/.linkup_trash") ||
                lower.contains("/.trashed-")
        }

        fun normalizePath(path: String): String {
            val trimmed = path.trim()
            if (trimmed.startsWith("content://")) return trimmed
            val resolved = runCatching { File(trimmed).canonicalPath }.getOrElse { trimmed }
            val collapsed = resolved.replace(Regex("/+"), "/")
            return if (collapsed.startsWith("/sdcard/")) {
                "/storage/emulated/0/" + collapsed.removePrefix("/sdcard/")
            } else {
                collapsed
            }.trim()
        }
    }

    fun checkAudioPermissionState(): MusicPermissionState {
        val granted = StoragePermissionHelper.hasAudioMediaPermission(context)
        return if (granted) {
            MusicPermissionState(hasPermission = true, statusMessage = null)
        } else {
            MusicPermissionState(
                hasPermission = false,
                statusMessage = context.getString(R.string.music_permission_message)
            )
        }
    }

    fun getRequiredAudioPermissions(): Array<String> {
        return StoragePermissionHelper.getRequiredAudioPermissions()
    }

    fun loadSettings(): MusicSettingsState {
        return MusicSettingsState(
            playbackAnimationsEnabled = prefs.getBoolean(KEY_ANIMATIONS, true),
            backgroundPlaybackEnabled = prefs.getBoolean(KEY_BG_PLAYBACK, true),
            bluetoothAutoResume = prefs.getBoolean(KEY_BT_AUTO_RESUME, false),
            pauseOnHeadphoneDisconnect = prefs.getBoolean(KEY_PAUSE_HEADPHONE, true),
            autoPlayOnHeadphoneConnect = prefs.getBoolean(KEY_AUTO_PLAY_HEADPHONE, false),
            lyricsDisplayEnabled = prefs.getBoolean(KEY_LYRICS_ENABLED, true),
            hideShortClipsUnder30s = prefs.getBoolean(KEY_HIDE_SHORT, false),
            hideSmallFilesUnder100Kb = prefs.getBoolean(KEY_HIDE_SMALL, false),
            excludeVoiceRecordings = prefs.getBoolean(KEY_EXCLUDE_VOICE, true),
            crossfadeEnabled = prefs.getBoolean(KEY_CROSSFADE_ENABLED, false),
            crossfadeLengthMs = prefs.getInt(KEY_CROSSFADE_LENGTH_MS, 3000).coerceIn(500, 12000),
            autoMatchOnlineLyrics = prefs.getBoolean(KEY_AUTO_MATCH_LYRICS, false),
            musicOnLockscreen = prefs.getBoolean(KEY_MUSIC_ON_LOCKSCREEN, true),
            newMusicNotifications = prefs.getBoolean(KEY_NEW_MUSIC_NOTIFS, true),
            showMusicVideosInAudioLists = prefs.getBoolean(KEY_SHOW_MV_IN_AUDIO, false),
            playSimultaneouslyWithOtherApps = prefs.getBoolean(KEY_PLAY_SIMULTANEOUSLY, false)
        )
    }

    fun saveSettings(settings: MusicSettingsState) {
        prefs.edit()
            .putBoolean(KEY_ANIMATIONS, settings.playbackAnimationsEnabled)
            .putBoolean(KEY_BG_PLAYBACK, settings.backgroundPlaybackEnabled)
            .putBoolean(KEY_BT_AUTO_RESUME, settings.bluetoothAutoResume)
            .putBoolean(KEY_PAUSE_HEADPHONE, settings.pauseOnHeadphoneDisconnect)
            .putBoolean(KEY_AUTO_PLAY_HEADPHONE, settings.autoPlayOnHeadphoneConnect)
            .putBoolean(KEY_LYRICS_ENABLED, settings.lyricsDisplayEnabled)
            .putBoolean(KEY_HIDE_SHORT, settings.hideShortClipsUnder30s)
            .putBoolean(KEY_HIDE_SMALL, settings.hideSmallFilesUnder100Kb)
            .putBoolean(KEY_EXCLUDE_VOICE, settings.excludeVoiceRecordings)
            .putBoolean(KEY_CROSSFADE_ENABLED, settings.crossfadeEnabled)
            .putInt(KEY_CROSSFADE_LENGTH_MS, settings.crossfadeLengthMs.coerceIn(500, 12000))
            .putBoolean(KEY_AUTO_MATCH_LYRICS, settings.autoMatchOnlineLyrics)
            .putBoolean(KEY_MUSIC_ON_LOCKSCREEN, settings.musicOnLockscreen)
            .putBoolean(KEY_NEW_MUSIC_NOTIFS, settings.newMusicNotifications)
            .putBoolean(KEY_SHOW_MV_IN_AUDIO, settings.showMusicVideosInAudioLists)
            .putBoolean(KEY_PLAY_SIMULTANEOUSLY, settings.playSimultaneouslyWithOtherApps)
            .apply()
    }

    fun getFavoritePaths(): Set<String> {
        return prefs.getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()
    }

    fun toggleFavorite(trackPath: String): Boolean {
        val current = getFavoritePaths().toMutableSet()
        val nowFav = if (current.contains(trackPath)) {
            current.remove(trackPath)
            false
        } else {
            current.add(trackPath)
            true
        }
        prefs.edit().putStringSet(KEY_FAVORITES, current).apply()
        return nowFav
    }

    fun setFavorite(trackPath: String, favorite: Boolean) {
        val current = getFavoritePaths().toMutableSet()
        if (favorite) current.add(trackPath) else current.remove(trackPath)
        prefs.edit().putStringSet(KEY_FAVORITES, current).apply()
    }

    fun getPlaylists(): List<MusicPlaylist> {
        val raw = prefs.getString(KEY_PLAYLISTS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val pathsJson = obj.optJSONArray("tracks") ?: JSONArray()
                    val paths = buildList {
                        for (j in 0 until pathsJson.length()) {
                            add(pathsJson.getString(j))
                        }
                    }
                    add(
                        MusicPlaylist(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            createdAtMs = obj.optLong("createdAt", System.currentTimeMillis()),
                            trackPaths = paths
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun savePlaylists(playlists: List<MusicPlaylist>) {
        val arr = JSONArray()
        playlists.forEach { pl ->
            val tracksArr = JSONArray()
            pl.trackPaths.forEach { tracksArr.put(it) }
            arr.put(
                JSONObject().apply {
                    put("id", pl.id)
                    put("name", pl.name)
                    put("createdAt", pl.createdAtMs)
                    put("tracks", tracksArr)
                }
            )
        }
        prefs.edit().putString(KEY_PLAYLISTS, arr.toString()).apply()
    }

    fun createPlaylist(name: String, initialTrackPaths: List<String> = emptyList()): MusicPlaylist {
        val trimmed = name.trim().ifBlank { context.getString(R.string.music_default_playlist_name) }
        val created = MusicPlaylist(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            createdAtMs = System.currentTimeMillis(),
            trackPaths = initialTrackPaths.distinct()
        )
        savePlaylists(listOf(created) + getPlaylists())
        return created
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        savePlaylists(getPlaylists().map { if (it.id == playlistId) it.copy(name = trimmed) else it })
    }

    fun deletePlaylist(playlistId: String) {
        savePlaylists(getPlaylists().filterNot { it.id == playlistId })
    }

    fun addTrackToPlaylist(playlistId: String, trackPath: String) {
        savePlaylists(
            getPlaylists().map { pl ->
                if (pl.id == playlistId && !pl.trackPaths.contains(trackPath)) {
                    pl.copy(trackPaths = pl.trackPaths + trackPath)
                } else {
                    pl
                }
            }
        )
    }

    fun removeTrackFromPlaylist(playlistId: String, trackPath: String) {
        savePlaylists(
            getPlaylists().map { pl ->
                if (pl.id == playlistId) {
                    pl.copy(trackPaths = pl.trackPaths.filterNot { it == trackPath })
                } else {
                    pl
                }
            }
        )
    }

    fun moveTrackInPlaylist(playlistId: String, fromIndex: Int, toIndex: Int) {
        savePlaylists(
            getPlaylists().map { pl ->
                if (pl.id == playlistId &&
                    fromIndex in pl.trackPaths.indices &&
                    toIndex in pl.trackPaths.indices &&
                    fromIndex != toIndex
                ) {
                    val mutable = pl.trackPaths.toMutableList()
                    val moved = mutable.removeAt(fromIndex)
                    mutable.add(toIndex, moved)
                    pl.copy(trackPaths = mutable)
                } else {
                    pl
                }
            }
        )
    }

    fun getRecentlyPlayed(): List<RecentlyPlayedEntry> {
        val raw = prefs.getString(KEY_RECENTLY_PLAYED, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        RecentlyPlayedEntry(
                            trackPath = obj.getString("path"),
                            playedAtMs = obj.optLong("playedAt", 0L)
                        )
                    )
                }
            }.sortedByDescending { it.playedAtMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun recordRecentlyPlayed(trackPath: String, timestampMs: Long = System.currentTimeMillis()) {
        val updated = (listOf(RecentlyPlayedEntry(trackPath, timestampMs)) +
            getRecentlyPlayed().filterNot { it.trackPath == trackPath }).take(100)
        val arr = JSONArray()
        updated.forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("path", entry.trackPath)
                    put("playedAt", entry.playedAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_RECENTLY_PLAYED, arr.toString()).apply()
    }

    fun clearRecentlyPlayed() {
        prefs.edit().remove(KEY_RECENTLY_PLAYED).apply()
    }

    data class PlaybackSnapshot(
        val track: MusicTrack,
        val positionMs: Long
    )

    fun savePlaybackSnapshot(track: MusicTrack?, positionMs: Long = 0L) {
        if (track == null) {
            prefs.edit().remove(KEY_LAST_PLAYBACK_SNAPSHOT).apply()
            return
        }
        val obj = JSONObject().apply {
            put("path", track.path)
            put("fileName", track.fileName)
            put("title", track.title)
            put("artist", track.artist)
            put("album", track.album)
            put("folderPath", track.folderPath)
            put("folderName", track.folderName)
            put("durationMs", track.durationMs)
            put("sizeBytes", track.sizeBytes)
            put("dateModifiedMs", track.dateModifiedMs)
            put("mimeType", track.mimeType)
            put("bitrateBps", track.bitrateBps)
            put("artworkCachePath", track.artworkCachePath ?: "")
            put("contentUriString", track.contentUriString ?: "")
            put("positionMs", positionMs.coerceAtLeast(0L))
        }
        prefs.edit().putString(KEY_LAST_PLAYBACK_SNAPSHOT, obj.toString()).apply()
    }

    fun loadPlaybackSnapshot(): PlaybackSnapshot? {
        val raw = prefs.getString(KEY_LAST_PLAYBACK_SNAPSHOT, null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val path = obj.optString("path", "").takeIf { it.isNotBlank() } ?: return null
            val favs = getFavoritePaths()
            val artRaw = obj.optString("artworkCachePath", "").takeIf { it.isNotBlank() }
            val artPath = artRaw?.takeIf {
                it.startsWith("content://") || it.startsWith("file://") || File(it).exists()
            }
            val uriStr = obj.optString("contentUriString", "").takeIf { it.isNotBlank() }
            val track = MusicTrack(
                path = path,
                fileName = obj.optString("fileName", File(path).name),
                title = obj.optString("title", File(path).nameWithoutExtension),
                artist = obj.optString("artist", context.getString(R.string.music_unknown_artist)),
                album = obj.optString("album", context.getString(R.string.music_unknown_album)),
                folderPath = obj.optString("folderPath", File(path).parent ?: ""),
                folderName = obj.optString("folderName", File(path).parentFile?.name ?: context.getString(R.string.music_folder_default)),
                durationMs = obj.optLong("durationMs", 0L),
                sizeBytes = obj.optLong("sizeBytes", 0L),
                dateModifiedMs = obj.optLong("dateModifiedMs", 0L),
                mimeType = obj.optString("mimeType", "audio/mpeg"),
                bitrateBps = obj.optLong("bitrateBps", 0L),
                artworkCachePath = artPath,
                isFavorite = favs.contains(path),
                contentUriString = uriStr
            )
            if (!MusicFormatPolicy.isAudioOnlySupportedMusicTrack(context, track)) {
                return null
            }
            PlaybackSnapshot(
                track = track,
                positionMs = obj.optLong("positionMs", 0L).coerceAtLeast(0L)
            )
        } catch (_: Exception) {
            null
        }
    }

    data class LoadedAudioLibrary(
        val permissionState: MusicPermissionState,
        val rawTracks: List<MusicTrack>,
        val filteredTracks: List<MusicTrack>
    )

    suspend fun loadAllTracks(
        indexedOverride: List<FileItem> = emptyList(),
        settings: MusicSettingsState = loadSettings(),
        indexedFileDao: IndexedFileDao? = null
    ): LoadedAudioLibrary = withContext(Dispatchers.IO) {
        val permState = checkAudioPermissionState()
        val favs = getFavoritePaths()
        val canBrowseFs = StoragePermissionHelper.hasFullFilesystemAccess(context)
        val candidates = LinkedHashMap<String, RawAudioCandidate>()
        val seenContentUris = HashSet<String>()
        val seenFingerprints = HashSet<String>()

        fun fingerprintFor(item: FileItem, durationMs: Long): String? {
            if (item.sizeBytes <= 0L) return null
            val name = item.name.trim().lowercase()
            if (name.isBlank()) return null
            return if (durationMs > 0L) {
                "$name|${item.sizeBytes}|$durationMs"
            } else {
                val parent = normalizePath(item.parentDirectory.ifBlank { File(item.path).parent.orEmpty() }).lowercase()
                "$parent|$name|${item.sizeBytes}"
            }
        }

        fun addIfUniqueMusic(candidate: RawAudioCandidate) {
            val item = candidate.fileItem
            if (isHiddenOrTrashPath(item.path)) return
            if (MusicFormatPolicy.isNonMusicAudioFile(item.path, item.name)) return

            val key = normalizePath(item.path)
            val uriKey = item.contentUriString?.trim()?.takeIf { it.isNotBlank() }
            val existing = candidates[key]
            if (existing != null) {
                if (existing.fileItem.contentUriString.isNullOrBlank() && uriKey != null) {
                    candidates[key] = existing.copy(
                        fileItem = existing.fileItem.copy(contentUriString = uriKey)
                    )
                    seenContentUris.add(uriKey)
                }
                return
            }
            if (uriKey != null && uriKey in seenContentUris) return
            val fp = fingerprintFor(item, candidate.mediaDurationMs)
            if (fp != null && fp in seenFingerprints) return

            candidates[key] = candidate
            if (uriKey != null) seenContentUris.add(uriKey)
            if (fp != null) seenFingerprints.add(fp)
        }

        // 1. Direct MediaStore audio query across internal & SD card volumes (actual music only)
        if (permState.hasPermission) {
            queryMediaStoreAudio().forEach { candidate ->
                addIfUniqueMusic(candidate)
            }
        }

        // 2. Direct accessible music folders fallback (internal storage, SD card, Music, Downloads, Bluetooth, Audio)
        if (permState.hasPermission || canBrowseFs) {
            scanAccessibleAudioFolders().forEach { candidate ->
                addIfUniqueMusic(candidate)
            }
        }

        // 3. In-memory indexed files from repository or shared UnifiedFileEngine snapshot (strictly music-only)
        val unifiedAudio = com.example.data.local.UnifiedFileEngine.getInstance(context).snapshot.value.audio
        val effectiveIndexed = indexedOverride.ifEmpty { unifiedAudio }
        effectiveIndexed
            .filter { isMusicLibraryItem(it) }
            .forEach { item ->
                if (isAccessibleCandidate(item, permState.hasPermission, canBrowseFs)) {
                    addIfUniqueMusic(RawAudioCandidate(fileItem = item))
                }
            }

        // 4. Persisted Room index fallback (strictly music-only)
        if (indexedFileDao != null && effectiveIndexed.isEmpty()) {
            runCatching { indexedFileDao.getByCategory(FileCategory.AUDIO.name) }
                .getOrDefault(emptyList())
                .map { it.toFileItem() }
                .filter { isMusicLibraryItem(it) }
                .forEach { item ->
                    if (isAccessibleCandidate(item, permState.hasPermission, canBrowseFs)) {
                        addIfUniqueMusic(RawAudioCandidate(fileItem = item))
                    }
                }
        }

        val enrichedRaw = candidates.values.map { candidate ->
            val path = candidate.fileItem.path
            enrichTrack(
                item = candidate.fileItem,
                isFavorite = favs.contains(path) || favs.contains(normalizePath(path)),
                candidate = candidate
            )
        }.distinctBy { normalizePath(it.path) }

        val filtered = applyFilters(enrichedRaw, settings)
        LoadedAudioLibrary(
            permissionState = permState,
            rawTracks = enrichedRaw,
            filteredTracks = filtered
        )
    }

    suspend fun buildTracksFromFiles(
        files: List<FileItem>,
        settings: MusicSettingsState
    ): Pair<Int, List<MusicTrack>> = withContext(Dispatchers.IO) {
        val favs = getFavoritePaths()
        val audioFiles = files.filter { item ->
            isAudioCandidateItem(item)
        }.distinctBy { normalizePath(it.path) }

        val enriched = audioFiles.map { item ->
            enrichTrack(
                item = item,
                isFavorite = favs.contains(item.path) || favs.contains(normalizePath(item.path)),
                candidate = null
            )
        }

        val filtered = applyFilters(enriched, settings)
        enriched.size to filtered
    }

    private fun isAudioCandidateItem(item: FileItem): Boolean {
        if (item.isDirectory || isHiddenOrTrashPath(item.path)) return false
        return MusicFormatPolicy.isAudioOnlySupportedMusicItem(context, item)
    }

    private fun isMusicLibraryItem(item: FileItem): Boolean {
        if (!isAudioCandidateItem(item)) return false
        return !MusicFormatPolicy.isNonMusicAudioFile(path = item.path, fileName = item.name)
    }

    private fun isAccessibleCandidate(
        item: FileItem,
        hasAudioPermission: Boolean,
        canBrowseFs: Boolean
    ): Boolean {
        if (isHiddenOrTrashPath(item.path)) return false
        val file = File(item.path)
        if (file.exists() && file.isFile) return true
        // Under Scoped Storage without filesystem browse access, a MediaStore-backed contentUri may still be readable
        if (!canBrowseFs && hasAudioPermission && !item.contentUriString.isNullOrBlank()) {
            return runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(item.contentUriString), "r")?.use {
                    true
                } ?: false
            }.getOrDefault(false)
        }
        return false
    }

    private fun queryMediaStoreAudio(): List<RawAudioCandidate> {
        val list = mutableListOf<RawAudioCandidate>()
        val hasRelativePath = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val hasAudiobookCol = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val hasRecordingCol = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            @Suppress("DEPRECATION")
            add(MediaStore.Audio.Media.DATA)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.IS_MUSIC)
            add(MediaStore.Audio.Media.IS_NOTIFICATION)
            add(MediaStore.Audio.Media.IS_ALARM)
            add(MediaStore.Audio.Media.IS_RINGTONE)
            add(MediaStore.Audio.Media.IS_PODCAST)
            if (hasAudiobookCol) {
                add(MediaStore.Audio.Media.IS_AUDIOBOOK)
            }
            if (hasRecordingCol) {
                add(MediaStore.Audio.Media.IS_RECORDING)
            }
            if (hasRelativePath) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
                add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                add(MediaStore.Audio.Media.IS_PENDING)
            }
        }.toTypedArray()

        try {
            val collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }
            context.contentResolver.query(
                collectionUri,
                projection,
                null,
                null,
                "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                @Suppress("DEPRECATION")
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val modCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
                val addedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val isMusicCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_MUSIC)
                val isNotifCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_NOTIFICATION)
                val isAlarmCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_ALARM)
                val isRingtoneCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_RINGTONE)
                val isPodcastCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_PODCAST)
                val isAudiobookCol = if (hasAudiobookCol) cursor.getColumnIndex(MediaStore.Audio.Media.IS_AUDIOBOOK) else -1
                val isRecordingCol = if (hasRecordingCol) cursor.getColumnIndex(MediaStore.Audio.Media.IS_RECORDING) else -1
                val relCol = if (hasRelativePath) cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH) else -1
                val bucketCol = if (hasRelativePath) cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME) else -1
                val pendingCol = if (hasRelativePath) cursor.getColumnIndex(MediaStore.Audio.Media.IS_PENDING) else -1

                while (cursor.moveToNext()) {
                    if (idCol < 0) continue
                    if (pendingCol >= 0 && cursor.getInt(pendingCol) == 1) continue

                    // Exclude notifications, alarms, ringtones, podcasts, audiobooks, recordings, and non-music rows
                    if (isNotifCol >= 0 && cursor.getInt(isNotifCol) == 1) continue
                    if (isAlarmCol >= 0 && cursor.getInt(isAlarmCol) == 1) continue
                    if (isRingtoneCol >= 0 && cursor.getInt(isRingtoneCol) == 1) continue
                    if (isPodcastCol >= 0 && cursor.getInt(isPodcastCol) == 1) continue
                    if (isAudiobookCol >= 0 && cursor.getInt(isAudiobookCol) == 1) continue
                    if (isRecordingCol >= 0 && cursor.getInt(isRecordingCol) == 1) continue
                    if (isMusicCol >= 0 && cursor.getInt(isMusicCol) == 0) continue

                    val id = cursor.getLong(idCol)
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id
                    ).toString()

                    val rawPath = if (dataCol >= 0) cursor.getString(dataCol)?.takeIf { it.isNotBlank() } else null
                    val relPath = if (relCol >= 0) cursor.getString(relCol)?.trim('/')?.takeIf { it.isNotBlank() } else null
                    val rawTitle = if (titleCol >= 0) cursor.getString(titleCol)?.trim()?.takeIf { it.isNotBlank() } else null
                    val displayName = (if (nameCol >= 0) cursor.getString(nameCol) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: rawPath?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                        ?: rawTitle?.let { "$it.mp3" }
                        ?: "Track_$id.mp3"

                    val path = rawPath ?: if (relPath != null) {
                        "/storage/emulated/0/$relPath/$displayName"
                    } else {
                        contentUri
                    }

                    if (isHiddenOrTrashPath(path)) continue
                    if (MusicFormatPolicy.isNonMusicAudioFile(path, displayName, relPath)) continue

                    // If we have direct filesystem read permission on that directory and file was removed, skip stale row
                    if (rawPath != null &&
                        com.example.data.local.UnifiedFileEngine.getInstance(context).isParentDirectoryReadableCached(rawPath) &&
                        !File(rawPath).exists()
                    ) {
                        continue
                    }

                    val ext = displayName.substringAfterLast('.', "").lowercase()
                    val mime = (if (mimeCol >= 0) cursor.getString(mimeCol) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: when (ext) {
                            "mp3" -> "audio/mpeg"
                            "mp3hd" -> "audio/mp3hd"
                            "wav", "wave" -> "audio/wav"
                            else -> if (ext.isNotBlank()) "audio/$ext" else "audio/mpeg"
                        }

                    if (!MusicFormatPolicy.isSupportedMusicFormat(ext, displayName, mime)) continue

                    val sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val rawMod = if (modCol >= 0) cursor.getLong(modCol) else 0L
                    val rawAdded = if (addedCol >= 0) cursor.getLong(addedCol) else 0L
                    val modifiedMs = when {
                        rawMod > 0L -> rawMod * 1000L
                        rawAdded > 0L -> rawAdded * 1000L
                        else -> System.currentTimeMillis()
                    }
                    if (MusicFormatPolicy.containsVideoStream(context, path, contentUri, modifiedMs, sizeBytes)) {
                        continue
                    }
                    val durationMs = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L
                    val rawArtist = if (artistCol >= 0) cursor.getString(artistCol)?.trim() else null
                    val cleanArtist = rawArtist?.takeIf {
                        it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) && !it.equals("unknown", ignoreCase = true)
                    }
                    val rawAlbum = if (albumCol >= 0) cursor.getString(albumCol)?.trim() else null
                    val cleanAlbum = rawAlbum?.takeIf {
                        it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) && !it.equals("unknown", ignoreCase = true)
                    }
                    val albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol).coerceAtLeast(0L) else 0L
                    val bucketName = if (bucketCol >= 0) cursor.getString(bucketCol)?.trim()?.takeIf { it.isNotBlank() } else null

                    val parentDir = when {
                        rawPath != null -> File(rawPath).parent ?: ""
                        relPath != null -> "/storage/emulated/0/$relPath"
                        else -> ""
                    }
                    val folderLabel = File(parentDir).name.takeIf { parentDir.isNotBlank() && it.isNotBlank() }
                        ?: bucketName
                        ?: context.getString(R.string.shortcut_music_short)

                    val item = FileItem(
                        id = path,
                        name = displayName,
                        path = path,
                        sizeBytes = sizeBytes,
                        modifiedTime = modifiedMs,
                        isDirectory = false,
                        extension = ext.ifBlank { "mp3" },
                        category = FileCategory.AUDIO,
                        mimeType = mime,
                        contentUriString = contentUri,
                        parentDirectory = parentDir,
                        isHidden = displayName.startsWith(".")
                    )
                    list.add(
                        RawAudioCandidate(
                            fileItem = item,
                            mediaTitle = rawTitle,
                            mediaArtist = cleanArtist,
                            mediaAlbum = cleanAlbum,
                            mediaAlbumId = albumId,
                            mediaDurationMs = durationMs,
                            mediaFolderName = folderLabel,
                            fromMediaStore = true
                        )
                    )
                }
            }
        } catch (_: Throwable) {
        }
        return list
    }

    private fun scanAccessibleAudioFolders(): List<RawAudioCandidate> {
        val result = mutableListOf<RawAudioCandidate>()
        val seen = HashSet<String>()
        val scanner = com.example.data.local.UnifiedFileEngine.getInstance(context).scannerEngine
        val roots = scanner.discoverStorageDevices()
            .filter { it.isConnected && it.mountPath.isNotBlank() }
            .map { File(it.mountPath) }
            .ifEmpty { listOf(scanner.getPrimaryStorageRoot()) }

        fun visitDir(dir: File, depth: Int) {
            if (depth > 4 || !dir.exists() || !dir.isDirectory || !dir.canRead()) return
            if (isHiddenOrTrashPath(dir.absolutePath)) return
            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (child in children) {
                if (child.name == ".linkup_hidden" || child.name == ".linkup_trash" || child.name == "Android" && depth == 0) {
                    continue
                }
                if (child.isDirectory) {
                    visitDir(child, depth + 1)
                } else if (child.isFile) {
                    val ext = child.extension.lowercase()
                    if (ext in MusicFormatPolicy.SUPPORTED_MUSIC_EXTENSIONS &&
                        child.length() > 0L &&
                        !MusicFormatPolicy.isNonMusicAudioFile(child.absolutePath, child.name) &&
                        !MusicFormatPolicy.containsVideoStream(
                            context = context,
                            path = child.absolutePath,
                            contentUriString = null,
                            modifiedMs = child.lastModified(),
                            sizeBytes = child.length()
                        )
                    ) {
                        val canonical = normalizePath(child.absolutePath)
                        if (seen.add(canonical)) {
                            val item = FileItem(
                                id = child.absolutePath,
                                name = child.name,
                                path = child.absolutePath,
                                sizeBytes = child.length(),
                                modifiedTime = child.lastModified(),
                                isDirectory = false,
                                extension = ext,
                                category = FileCategory.AUDIO,
                                mimeType = StorageScannerEngine.detectMimeType(child.name, ext, null),
                                parentDirectory = child.parent.orEmpty(),
                                isHidden = child.name.startsWith(".")
                            )
                            result.add(RawAudioCandidate(fileItem = item))
                        }
                    }
                }
            }
        }

        for (root in roots) {
            if (!root.exists()) continue
            for (sub in COMMON_AUDIO_SUBFOLDERS) {
                val target = File(root, sub)
                if (target.exists() && target.isDirectory && target.canRead()) {
                    visitDir(target, 0)
                }
            }
        }
        return result
    }

    fun applyFilters(
        tracks: List<MusicTrack>,
        settings: MusicSettingsState
    ): List<MusicTrack> {
        return tracks.filter { track ->
            if (settings.hideShortClipsUnder30s && track.durationMs in 1L..29_999L) {
                return@filter false
            }
            if (settings.hideSmallFilesUnder100Kb && track.sizeBytes in 1L until 102_400L) {
                return@filter false
            }
            if (settings.excludeVoiceRecordings) {
                val lowerPath = track.path.lowercase()
                val lowerName = track.fileName.lowercase()
                val isVoice = VOICE_RECORDING_HINTS.any { hint ->
                    lowerName.contains(hint) || lowerPath.contains("/recordings/") || lowerPath.contains("/voice")
                }
                if (isVoice) return@filter false
            }
            true
        }
    }

    private fun enrichTrack(
        item: FileItem,
        isFavorite: Boolean,
        candidate: RawAudioCandidate?
    ): MusicTrack {
        val file = File(item.path)
        val folderFile = file.parentFile
        val folderPath = item.parentDirectory.ifBlank { folderFile?.absolutePath ?: "" }
        val defaultFolder = context.getString(R.string.shortcut_music_short)
        val unknownArtist = context.getString(R.string.music_unknown_artist)
        val unknownAlbum = context.getString(R.string.music_unknown_album)
        val folderName = candidate?.mediaFolderName?.takeIf { it.isNotBlank() }
            ?: folderFile?.name?.takeIf { it.isNotBlank() && !item.path.startsWith("content://") }
            ?: defaultFolder

        val cached = metadataCache[item.path]
        if (cached != null && cached.modifiedTime == item.modifiedTime && cached.sizeBytes == item.sizeBytes) {
            val resolvedArt = cached.artworkPath?.takeIf {
                it.startsWith("content://") || File(it).exists()
            }
            val resolvedTitle = cached.title.ifBlank {
                candidate?.mediaTitle ?: file.nameWithoutExtension.ifBlank { item.name }
            }
            val isUnknownCachedArtist = cached.artist.equals("Unknown Artist", ignoreCase = true) ||
                cached.artist == unknownArtist
            val resolvedArtist = if (isUnknownCachedArtist) {
                candidate?.mediaArtist?.takeIf { it.isNotBlank() } ?: unknownArtist
            } else {
                cached.artist
            }
            val isUnknownCachedAlbum = cached.album.equals("Unknown Album", ignoreCase = true) ||
                cached.album == unknownAlbum
            val resolvedAlbum = if (isUnknownCachedAlbum) {
                candidate?.mediaAlbum?.takeIf { it.isNotBlank() } ?: unknownAlbum
            } else {
                cached.album
            }
            val resolvedDuration = if (cached.durationMs > 0L) cached.durationMs else candidate?.mediaDurationMs ?: 0L
            return MusicTrack(
                path = item.path,
                fileName = item.name,
                title = resolvedTitle,
                artist = resolvedArtist,
                album = resolvedAlbum,
                folderPath = folderPath,
                folderName = folderName,
                durationMs = resolvedDuration,
                sizeBytes = item.sizeBytes,
                dateModifiedMs = item.modifiedTime,
                mimeType = cached.mimeType,
                bitrateBps = cached.bitrateBps,
                artworkCachePath = resolvedArt,
                lyricsText = cached.lyricsText,
                isFavorite = isFavorite,
                contentUriString = item.contentUriString
            )
        }

        var title = candidate?.mediaTitle?.takeIf { it.isNotBlank() }
            ?: file.nameWithoutExtension.ifBlank { item.name }
        var artist = candidate?.mediaArtist?.takeIf { it.isNotBlank() } ?: unknownArtist
        var album = candidate?.mediaAlbum?.takeIf { it.isNotBlank() } ?: unknownAlbum
        var durationMs = candidate?.mediaDurationMs?.takeIf { it > 0L } ?: 0L
        var bitrateBps = 0L
        var mimeType = item.mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: "audio/${item.extension.lowercase().ifBlank { "mpeg" }}"
        var artworkPath: String? = null
        // Defer sidecar lyrics disk I/O until track playback/detail open so bulk scanning stays fast
        val lyricsText: String? = null

        val hash = sha1Hex(item.path)
        val existingArtFile = File(artCacheDir, "$hash.jpg")
        val noArtMarker = File(artCacheDir, "$hash.noart")
        val fileFingerprint = "${item.modifiedTime}:${item.sizeBytes}"
        val cachedNoArtFp = noArtFingerprintCache[hash]
        val alreadyCheckedNoArt = if (cachedNoArtFp == fileFingerprint) {
            true
        } else if (noArtMarker.exists()) {
            val stored = runCatching { noArtMarker.readText() }.getOrDefault("")
            if (stored.isNotEmpty()) noArtFingerprintCache[hash] = stored
            stored == fileFingerprint
        } else {
            false
        }

        if (existingArtFile.exists() && existingArtFile.length() > 0L) {
            artworkPath = existingArtFile.absolutePath
        }

        // 1. Prefer MediaStore album art / thumbnailer first so we avoid invoking native getEmbeddedPicture unnecessarily
        if (artworkPath == null && !alreadyCheckedNoArt) {
            artworkPath = tryCacheMediaStoreArtwork(
                contentUriString = item.contentUriString,
                albumId = candidate?.mediaAlbumId ?: 0L,
                outArt = existingArtFile
            )
        }

        val canReadFileDirectly = file.exists() && file.canRead() && file.length() > 0L
        val hasContentUri = !item.contentUriString.isNullOrBlank()
        val hasMediaStoreMetadata = candidate?.fromMediaStore == true &&
            !candidate.mediaTitle.isNullOrBlank() &&
            durationMs > 0L
        val shouldProbeEmbeddedArt = artworkPath == null &&
            !alreadyCheckedNoArt &&
            canReadFileDirectly &&
            hasEmbeddedArtworkHeader(file, item.extension)

        if ((canReadFileDirectly || hasContentUri) && (!hasMediaStoreMetadata || shouldProbeEmbeddedArt)) {
            val retriever = MediaMetadataRetriever()
            try {
                val configured = configureRetrieverDataSource(
                    retriever = retriever,
                    file = if (canReadFileDirectly) file else null,
                    contentUriString = item.contentUriString
                )
                if (configured) {
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                        ?.trim()?.takeIf { it.isNotBlank() }?.let { title = it }
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                        ?.trim()?.takeIf { it.isNotBlank() }?.let { artist = it }
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                        ?.trim()?.takeIf { it.isNotBlank() }?.let { album = it }
                    val retDur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L
                    if (retDur > 0L) durationMs = retDur
                    bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                        ?.toLongOrNull() ?: 0L
                    val retMime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                        ?.takeIf { it.isNotBlank() }
                    if (retMime != null) mimeType = retMime

                    if (shouldProbeEmbeddedArt && (retDur > 0L || retMime != null)) {
                        val artBytes = runCatching { retriever.embeddedPicture }.getOrNull()
                        if (artBytes != null && artBytes.isNotEmpty()) {
                            FileOutputStream(existingArtFile).use { it.write(artBytes) }
                            artworkPath = existingArtFile.absolutePath
                            runCatching { if (noArtMarker.exists()) noArtMarker.delete() }
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        }

        if (artworkPath == null && !alreadyCheckedNoArt) {
            noArtFingerprintCache[hash] = fileFingerprint
            runCatching { noArtMarker.writeText(fileFingerprint) }
        }

        val entry = EnrichedMeta(
            modifiedTime = item.modifiedTime,
            sizeBytes = item.sizeBytes,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            bitrateBps = bitrateBps,
            mimeType = mimeType,
            artworkPath = artworkPath,
            lyricsText = lyricsText
        )
        metadataCache[item.path] = entry

        return MusicTrack(
            path = item.path,
            fileName = item.name,
            title = title,
            artist = artist,
            album = album,
            folderPath = folderPath,
            folderName = folderName,
            durationMs = durationMs,
            sizeBytes = item.sizeBytes,
            dateModifiedMs = item.modifiedTime,
            mimeType = mimeType,
            bitrateBps = bitrateBps,
            artworkCachePath = artworkPath,
            lyricsText = lyricsText,
            isFavorite = isFavorite,
            contentUriString = item.contentUriString
        )
    }

    private fun configureRetrieverDataSource(
        retriever: MediaMetadataRetriever,
        file: File?,
        contentUriString: String?
    ): Boolean {
        if (file != null) {
            val ok = runCatching { retriever.setDataSource(file.absolutePath) }.isSuccess
            if (ok) return true
        }
        if (!contentUriString.isNullOrBlank()) {
            return runCatching {
                retriever.setDataSource(context, Uri.parse(contentUriString))
            }.isSuccess
        }
        return false
    }

    private fun hasEmbeddedArtworkHeader(file: File, rawExtension: String): Boolean {
        val ext = rawExtension.ifBlank { file.extension }.lowercase()
        if (ext !in setOf("mp3", "mp3hd")) {
            return false
        }
        return runCatching {
            file.inputStream().use { input ->
                when (ext) {
                    "mp3", "mp3hd" -> {
                        val header = ByteArray(10)
                        if (input.read(header) < 10) return@use false
                        if (header[0] != 'I'.code.toByte() ||
                            header[1] != 'D'.code.toByte() ||
                            header[2] != '3'.code.toByte()
                        ) {
                            return@use false
                        }
                        val tagSize = ((header[6].toInt() and 0x7F) shl 21) or
                            ((header[7].toInt() and 0x7F) shl 14) or
                            ((header[8].toInt() and 0x7F) shl 7) or
                            (header[9].toInt() and 0x7F)
                        val bytesToScan = tagSize.coerceIn(0, 524_288)
                        if (bytesToScan == 0) return@use false
                        val buf = ByteArray(bytesToScan)
                        var totalRead = 0
                        while (totalRead < bytesToScan) {
                            val n = input.read(buf, totalRead, bytesToScan - totalRead)
                            if (n <= 0) break
                            totalRead += n
                        }
                        containsAsciiMarker(buf, totalRead, "APIC") ||
                            containsAsciiMarker(buf, totalRead, "PIC")
                    }

                    "flac" -> {
                        val magic = ByteArray(4)
                        if (input.read(magic) < 4) return@use false
                        if (magic[0] != 'f'.code.toByte() ||
                            magic[1] != 'L'.code.toByte() ||
                            magic[2] != 'a'.code.toByte() ||
                            magic[3] != 'C'.code.toByte()
                        ) {
                            return@use false
                        }
                        val blockHeader = ByteArray(4)
                        repeat(64) {
                            if (input.read(blockHeader) < 4) return@use false
                            val flags = blockHeader[0].toInt() and 0xFF
                            val isLast = (flags and 0x80) != 0
                            val blockType = flags and 0x7F
                            if (blockType == 6) return@use true
                            val blockLen = ((blockHeader[1].toInt() and 0xFF) shl 16) or
                                ((blockHeader[2].toInt() and 0xFF) shl 8) or
                                (blockHeader[3].toInt() and 0xFF)
                            if (isLast || blockLen < 0) return@use false
                            var remaining = blockLen.toLong()
                            while (remaining > 0L) {
                                val skipped = input.skip(remaining)
                                if (skipped <= 0L) return@use false
                                remaining -= skipped
                            }
                        }
                        false
                    }

                    "m4a", "m4b", "alac", "mp4" -> {
                        val head = ByteArray(262_144)
                        val headLen = readUpTo(input, head)
                        if (containsAsciiMarker(head, headLen, "covr")) return@use true
                        val fileLen = file.length()
                        if (fileLen > headLen) {
                            val tailSize = minOf(262_144L, fileLen - headLen).toInt()
                            val skipBytes = fileLen - headLen - tailSize
                            if (skipBytes > 0L) {
                                var rem = skipBytes
                                while (rem > 0L) {
                                    val s = input.skip(rem)
                                    if (s <= 0L) break
                                    rem -= s
                                }
                            }
                            val tail = ByteArray(tailSize)
                            val tailLen = readUpTo(input, tail)
                            if (containsAsciiMarker(tail, tailLen, "covr")) return@use true
                        }
                        false
                    }

                    "ogg", "opus" -> {
                        val buf = ByteArray(262_144)
                        val len = readUpTo(input, buf)
                        containsAsciiMarker(buf, len, "METADATA_BLOCK_PICTURE")
                    }

                    else -> false
                }
            }
        }.getOrDefault(false)
    }

    private fun readUpTo(input: java.io.InputStream, dest: ByteArray): Int {
        var total = 0
        while (total < dest.size) {
            val n = input.read(dest, total, dest.size - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun containsAsciiMarker(bytes: ByteArray, length: Int, marker: String): Boolean {
        val mLen = marker.length
        if (length < mLen) return false
        val limit = length - mLen
        for (i in 0..limit) {
            var matched = true
            for (j in 0 until mLen) {
                if (bytes[i + j] != marker[j].code.toByte()) {
                    matched = false
                    break
                }
            }
            if (matched) return true
        }
        return false
    }

    private fun tryCacheMediaStoreArtwork(
        contentUriString: String?,
        albumId: Long,
        outArt: File
    ): String? {
        if (outArt.exists() && outArt.length() > 0L) return outArt.absolutePath
        if (albumId > 0L) {
            val albumArtUri = ContentUris.withAppendedId(
                Uri.parse("content://media/external/audio/albumart"),
                albumId
            )
            val copied = runCatching {
                context.contentResolver.openInputStream(albumArtUri)?.use { input ->
                    val bytes = input.readBytes()
                    if (bytes.isNotEmpty()) {
                        FileOutputStream(outArt).use { it.write(bytes) }
                        outArt.absolutePath
                    } else null
                }
            }.getOrNull()
            if (!copied.isNullOrBlank()) return copied
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !contentUriString.isNullOrBlank()) {
            val loaded = runCatching {
                val targetDim = DevicePerformanceManager.getProfile(context)
                    .thumbnailTargetPx
                    .coerceIn(160, 480)
                val bmp = context.contentResolver.loadThumbnail(
                    Uri.parse(contentUriString),
                    Size(targetDim, targetDim),
                    null
                )
                FileOutputStream(outArt).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                }
                bmp.recycle()
                outArt.absolutePath
            }.getOrNull()
            if (!loaded.isNullOrBlank()) return loaded
        }
        return null
    }

    private fun loadSidecarLyrics(audioFile: File): String? {
        val parent = audioFile.parentFile ?: return null
        val base = audioFile.nameWithoutExtension
        val lrcFile = File(parent, "$base.lrc")
        val txtLyrics = File(parent, "$base.lyrics.txt")
        val source = when {
            lrcFile.exists() && lrcFile.canRead() && lrcFile.length() in 1L..256_000L -> lrcFile
            txtLyrics.exists() && txtLyrics.canRead() && txtLyrics.length() in 1L..256_000L -> txtLyrics
            else -> return null
        }
        return try {
            val raw = source.readText()
            val cleaned = raw.lines()
                .map { line ->
                    line.replace(Regex("\\[\\d{1,2}:\\d{2}(?:[.:]\\d{1,3})?\\]"), "").trim()
                }
                .filter { line ->
                    line.isNotBlank() && !line.startsWith("[ti:") && !line.startsWith("[ar:") &&
                        !line.startsWith("[al:") && !line.startsWith("[by:")
                }
                .joinToString("\n")
            cleaned.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    fun calculateMusicCacheBytes(): Long {
        if (!artCacheDir.exists()) return 0L
        return artCacheDir.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }

    fun clearMusicCache(): Long {
        var freed = 0L
        if (artCacheDir.exists()) {
            artCacheDir.listFiles()?.forEach { file ->
                if (file.isFile) {
                    val len = file.length()
                    if (file.delete()) freed += len
                }
            }
        }
        synchronized(metadataCache) {
            metadataCache.replaceAll { _, meta -> meta.copy(artworkPath = null) }
        }
        return freed
    }

    fun queryBluetoothAndAudioStatus(): BluetoothAudioStatus {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return BluetoothAudioStatus(
                    activeOutputLabel = context.getString(R.string.music_output_phone_speaker)
                )
            val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val btDevices = mutableListOf<String>()
            var wired = false

            for (dev in devices) {
                when (dev.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> {
                        val name = dev.productName?.toString()?.trim().takeUnless { it.isNullOrBlank() }
                            ?: context.getString(R.string.music_output_bluetooth)
                        btDevices.add(name)
                    }
                    AudioDeviceInfo.TYPE_BLE_HEADSET,
                    AudioDeviceInfo.TYPE_BLE_SPEAKER -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val name = dev.productName?.toString()?.trim().takeUnless { it.isNullOrBlank() }
                                ?: context.getString(R.string.music_output_bluetooth_le)
                            btDevices.add(name)
                        }
                    }
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_USB_HEADSET -> {
                        wired = true
                    }
                }
            }

            val distinctBt = btDevices.distinct()
            val outputLabel = when {
                distinctBt.isNotEmpty() -> distinctBt.first()
                wired -> context.getString(R.string.music_output_wired_headphones)
                else -> context.getString(R.string.music_output_phone_speaker)
            }

            BluetoothAudioStatus(
                isBluetoothConnected = distinctBt.isNotEmpty(),
                bluetoothDeviceNames = distinctBt,
                isWiredHeadsetConnected = wired,
                activeOutputLabel = outputLabel
            )
        } catch (_: Exception) {
            BluetoothAudioStatus(
                activeOutputLabel = context.getString(R.string.music_output_phone_speaker)
            )
        }
    }

    private fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
