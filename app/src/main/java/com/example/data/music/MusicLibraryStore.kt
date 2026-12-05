package com.example.data.music

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.os.Build
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

class MusicLibraryStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("linkup_music_prefs", Context.MODE_PRIVATE)
    private val artCacheDir: File by lazy {
        File(context.cacheDir, "music_art").apply { if (!exists()) mkdirs() }
    }

    private val metadataCache = mutableMapOf<String, EnrichedMeta>()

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

        private val AUDIO_EXTENSIONS = setOf(
            "mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma", "amr", "3gp", "mid"
        )
        private val MUSIC_VIDEO_EXTENSIONS = setOf(
            "mp4", "mkv", "mov", "webm", "m4v"
        )
        private val VOICE_RECORDING_HINTS = listOf(
            "voice", "recording", "recorder", "call_rec", "callrec", "voicenote", "ptt-", "aud-"
        )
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
            excludeVoiceRecordings = prefs.getBoolean(KEY_EXCLUDE_VOICE, false),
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
        val trimmed = name.trim().ifBlank { "My Playlist" }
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
            val artPath = obj.optString("artworkCachePath", "").takeIf { it.isNotBlank() && File(it).exists() }
            val uriStr = obj.optString("contentUriString", "").takeIf { it.isNotBlank() }
            val track = MusicTrack(
                path = path,
                fileName = obj.optString("fileName", File(path).name),
                title = obj.optString("title", File(path).nameWithoutExtension),
                artist = obj.optString("artist", "Unknown Artist"),
                album = obj.optString("album", "Unknown Album"),
                folderPath = obj.optString("folderPath", File(path).parent ?: ""),
                folderName = obj.optString("folderName", File(path).parentFile?.name ?: "Folder"),
                durationMs = obj.optLong("durationMs", 0L),
                sizeBytes = obj.optLong("sizeBytes", 0L),
                dateModifiedMs = obj.optLong("dateModifiedMs", 0L),
                mimeType = obj.optString("mimeType", "audio/mpeg"),
                bitrateBps = obj.optLong("bitrateBps", 0L),
                artworkCachePath = artPath,
                isFavorite = favs.contains(path),
                contentUriString = uriStr
            )
            PlaybackSnapshot(
                track = track,
                positionMs = obj.optLong("positionMs", 0L).coerceAtLeast(0L)
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun buildTracksFromFiles(
        files: List<FileItem>,
        settings: MusicSettingsState
    ): Pair<Int, List<MusicTrack>> = withContext(Dispatchers.IO) {
        val favs = getFavoritePaths()
        val audioFiles = files.filter { item ->
            !item.isDirectory && (
                item.category == FileCategory.AUDIO ||
                    item.extension.lowercase() in AUDIO_EXTENSIONS ||
                    (settings.showMusicVideosInAudioLists &&
                        (item.category == FileCategory.VIDEOS || item.extension.lowercase() in MUSIC_VIDEO_EXTENSIONS))
                )
        }.distinctBy { it.path }

        val enriched = audioFiles.map { item ->
            enrichTrack(item, favs.contains(item.path))
        }

        val filtered = applyFilters(enriched, settings)
        enriched.size to filtered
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

    private fun enrichTrack(item: FileItem, isFavorite: Boolean): MusicTrack {
        val file = File(item.path)
        val folderFile = file.parentFile
        val folderPath = item.parentDirectory.ifBlank { folderFile?.absolutePath ?: "" }
        val folderName = folderFile?.name?.takeIf { it.isNotBlank() } ?: "Root"

        val cached = metadataCache[item.path]
        if (cached != null && cached.modifiedTime == item.modifiedTime && cached.sizeBytes == item.sizeBytes) {
            return MusicTrack(
                path = item.path,
                fileName = item.name,
                title = cached.title,
                artist = cached.artist,
                album = cached.album,
                folderPath = folderPath,
                folderName = folderName,
                durationMs = cached.durationMs,
                sizeBytes = item.sizeBytes,
                dateModifiedMs = item.modifiedTime,
                mimeType = cached.mimeType,
                bitrateBps = cached.bitrateBps,
                artworkCachePath = cached.artworkPath?.takeIf { File(it).exists() },
                lyricsText = cached.lyricsText,
                isFavorite = isFavorite,
                contentUriString = item.contentUriString
            )
        }

        var title = file.nameWithoutExtension.ifBlank { item.name }
        var artist = "Unknown Artist"
        var album = "Unknown Album"
        var durationMs = 0L
        var bitrateBps = 0L
        var mimeType = item.mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: "audio/${item.extension.lowercase().ifBlank { "mpeg" }}"
        var artworkPath: String? = null
        var lyricsText: String? = loadSidecarLyrics(file)

        if (file.exists() && file.canRead() && file.length() > 0L) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.trim()?.takeIf { it.isNotBlank() }?.let { title = it }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?.trim()?.takeIf { it.isNotBlank() }?.let { artist = it }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                    ?.trim()?.takeIf { it.isNotBlank() }?.let { album = it }
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toLongOrNull() ?: 0L
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                    ?.takeIf { it.isNotBlank() }?.let { mimeType = it }

                val artBytes = retriever.embeddedPicture
                if (artBytes != null && artBytes.isNotEmpty()) {
                    val hash = sha1Hex(item.path)
                    val outArt = File(artCacheDir, "$hash.jpg")
                    if (!outArt.exists()) {
                        FileOutputStream(outArt).use { it.write(artBytes) }
                    }
                    artworkPath = outArt.absolutePath
                }
            } catch (_: Exception) {
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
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
        metadataCache.replaceAll { _, meta -> meta.copy(artworkPath = null) }
        return freed
    }

    fun queryBluetoothAndAudioStatus(): BluetoothAudioStatus {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return BluetoothAudioStatus()
            val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val btDevices = mutableListOf<String>()
            var wired = false

            for (dev in devices) {
                when (dev.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> {
                        val name = dev.productName?.toString()?.trim().takeUnless { it.isNullOrBlank() }
                            ?: "Bluetooth Audio"
                        btDevices.add(name)
                    }
                    AudioDeviceInfo.TYPE_BLE_HEADSET,
                    AudioDeviceInfo.TYPE_BLE_SPEAKER -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val name = dev.productName?.toString()?.trim().takeUnless { it.isNullOrBlank() }
                                ?: "Bluetooth LE Audio"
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
                wired -> "Wired Headphones"
                else -> "Phone Speaker"
            }

            BluetoothAudioStatus(
                isBluetoothConnected = distinctBt.isNotEmpty(),
                bluetoothDeviceNames = distinctBt,
                isWiredHeadsetConnected = wired,
                activeOutputLabel = outputLabel
            )
        } catch (_: Exception) {
            BluetoothAudioStatus()
        }
    }

    private fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
