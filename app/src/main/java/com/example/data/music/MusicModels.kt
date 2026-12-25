package com.example.data.music

import androidx.annotation.StringRes
import com.example.R
import com.example.data.model.FileItem

enum class MusicSection(@StringRes val labelRes: Int, val label: String) {
    ALL_SONGS(R.string.music_tab_all_songs, "All Songs"),
    PLAYLISTS(R.string.music_tab_playlists, "Playlists"),
    FAVORITES(R.string.favorites_title, "Favorites"),
    RECENTLY_PLAYED(R.string.music_tab_recently_played, "Recently Played"),
    SETTINGS(R.string.nav_settings, "Settings")
}

enum class AllSongsSubTab(@StringRes val labelRes: Int, val label: String) {
    SONGS(R.string.music_subtab_songs, "Songs"),
    ARTISTS(R.string.music_subtab_artists, "Artists"),
    ALBUMS(R.string.music_subtab_albums, "Albums"),
    FOLDERS(R.string.music_subtab_folders, "Folders")
}

enum class MusicSortOption(@StringRes val labelRes: Int, val label: String) {
    TITLE(R.string.music_sort_title, "Title"),
    ARTIST(R.string.music_sort_artist, "Artist"),
    ALBUM(R.string.music_sort_album, "Album"),
    DATE_ADDED(R.string.music_sort_date_added, "Date Added"),
    DURATION(R.string.music_sort_duration, "Duration"),
    SIZE(R.string.music_sort_size, "File Size")
}

enum class MusicRepeatMode(@StringRes val labelRes: Int, val label: String) {
    OFF(R.string.music_repeat_off, "Repeat Off"),
    ALL(R.string.music_repeat_all, "Repeat All"),
    ONE(R.string.music_repeat_one, "Repeat One")
}

data class MusicTrack(
    val path: String,
    val fileName: String,
    val title: String,
    val artist: String,
    val album: String,
    val folderPath: String,
    val folderName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateModifiedMs: Long,
    val mimeType: String,
    val bitrateBps: Long = 0L,
    val artworkCachePath: String? = null,
    val lyricsText: String? = null,
    val isFavorite: Boolean = false,
    val contentUriString: String? = null
) {
    fun toFileItem(): FileItem = FileItem(
        id = path,
        name = fileName,
        path = path,
        sizeBytes = sizeBytes,
        modifiedTime = dateModifiedMs,
        isDirectory = false,
        extension = fileName.substringAfterLast('.', ""),
        category = com.example.data.model.FileCategory.AUDIO,
        isFavorite = isFavorite,
        mimeType = mimeType,
        contentUriString = contentUriString,
        parentDirectory = folderPath
    )
}

data class MusicArtist(
    val name: String,
    val tracks: List<MusicTrack>,
    val artworkCachePath: String? = tracks.firstOrNull { it.artworkCachePath != null }?.artworkCachePath
) {
    val trackCount: Int get() = tracks.size
}

data class MusicAlbum(
    val name: String,
    val artist: String,
    val tracks: List<MusicTrack>,
    val artworkCachePath: String? = tracks.firstOrNull { it.artworkCachePath != null }?.artworkCachePath
) {
    val trackCount: Int get() = tracks.size
}

data class MusicFolder(
    val name: String,
    val path: String,
    val tracks: List<MusicTrack>
) {
    val trackCount: Int get() = tracks.size
    val totalBytes: Long get() = tracks.sumOf { it.sizeBytes }
}

data class MusicPlaylist(
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val trackPaths: List<String>
)

data class RecentlyPlayedEntry(
    val trackPath: String,
    val playedAtMs: Long
)

data class MusicRecentlyPlayedItem(
    val track: MusicTrack,
    val playedAtMs: Long
)

data class MusicSettingsState(
    val playbackAnimationsEnabled: Boolean = true,
    val backgroundPlaybackEnabled: Boolean = true,
    val bluetoothAutoResume: Boolean = false,
    val pauseOnHeadphoneDisconnect: Boolean = true,
    val autoPlayOnHeadphoneConnect: Boolean = false,
    val lyricsDisplayEnabled: Boolean = true,
    val hideShortClipsUnder30s: Boolean = false,
    val hideSmallFilesUnder100Kb: Boolean = false,
    val excludeVoiceRecordings: Boolean = true,
    val crossfadeEnabled: Boolean = false,
    val crossfadeLengthMs: Int = 3000,
    val autoMatchOnlineLyrics: Boolean = false,
    val musicOnLockscreen: Boolean = true,
    val newMusicNotifications: Boolean = true,
    val showMusicVideosInAudioLists: Boolean = false,
    val playSimultaneouslyWithOtherApps: Boolean = false
)

data class BluetoothAudioStatus(
    val isBluetoothConnected: Boolean = false,
    val bluetoothDeviceNames: List<String> = emptyList(),
    val isWiredHeadsetConnected: Boolean = false,
    val activeOutputLabel: String = "Phone Speaker"
)

data class MusicPermissionState(
    val hasPermission: Boolean = true,
    val statusMessage: String? = null
)

data class MusicUiState(
    val rawTracksCount: Int = 0,
    val allTracks: List<MusicTrack> = emptyList(),
    val artists: List<MusicArtist> = emptyList(),
    val albums: List<MusicAlbum> = emptyList(),
    val folders: List<MusicFolder> = emptyList(),
    val playlists: List<MusicPlaylist> = emptyList(),
    val favoriteTracks: List<MusicTrack> = emptyList(),
    val recentlyPlayed: List<MusicRecentlyPlayedItem> = emptyList(),
    val currentTrack: MusicTrack? = null,
    val queue: List<MusicTrack> = emptyList(),
    val queueTitle: String = "Now Playing",
    val currentQueueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: MusicRepeatMode = MusicRepeatMode.OFF,
    val sleepTimerRemainingSec: Int? = null,
    val sleepTimerTotalSec: Int? = null,
    val settings: MusicSettingsState = MusicSettingsState(),
    val musicCacheSizeBytes: Long = 0L,
    val bluetoothStatus: BluetoothAudioStatus = BluetoothAudioStatus(),
    val isFullPlayerOpen: Boolean = false,
    val isMiniPlayerVisible: Boolean = false,
    val isLoadingLibrary: Boolean = false,
    val updateStatusMessage: String? = null,
    val permissionState: MusicPermissionState = MusicPermissionState()
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val shouldShowTopMiniPlayer: Boolean
        get() = currentTrack != null && (isMiniPlayerVisible || isPlaying)
}
