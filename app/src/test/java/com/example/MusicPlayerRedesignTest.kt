package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.music.MusicAlbum
import com.example.data.music.MusicArtist
import com.example.data.music.MusicFolder
import com.example.data.music.MusicLibraryStore
import com.example.data.music.MusicPlaylist
import com.example.data.music.MusicRecentlyPlayedItem
import com.example.data.music.MusicRepeatMode
import com.example.data.music.MusicSettingsState
import com.example.data.music.MusicTrack
import com.example.data.music.MusicUiState
import com.example.ui.screens.music.FullScreenMusicPlayer
import com.example.ui.screens.music.MusicMainScreen
import com.example.ui.screens.music.MusicMiniPlayer
import com.example.ui.search.UnifiedSearchBarStrip
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MusicPlayerRedesignTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleTracks(): List<MusicTrack> = listOf(
        MusicTrack(
            path = "/storage/Music/track_one.mp3",
            fileName = "track_one.mp3",
            title = "Midnight Echoes",
            artist = "Neon Skyline",
            album = "After Hours",
            folderPath = "/storage/Music",
            folderName = "Music",
            durationMs = 215_000L,
            sizeBytes = 5_200_000L,
            dateModifiedMs = 1_700_000_000_000L,
            mimeType = "audio/mpeg",
            lyricsText = "Line 1: Walking through the night\nLine 2: Neon skyline glowing bright",
            isFavorite = true
        ),
        MusicTrack(
            path = "/storage/Downloads/track_two.flac",
            fileName = "track_two.flac",
            title = "Crimson Horizon",
            artist = "Solar Drift",
            album = "Horizon LP",
            folderPath = "/storage/Downloads",
            folderName = "Downloads",
            durationMs = 180_000L,
            sizeBytes = 14_000_000L,
            dateModifiedMs = 1_700_100_000_000L,
            mimeType = "audio/flac",
            isFavorite = false
        )
    )

    private fun sampleUiState(tracks: List<MusicTrack> = sampleTracks()): MusicUiState {
        return MusicUiState(
            rawTracksCount = tracks.size,
            allTracks = tracks,
            artists = listOf(
                MusicArtist("Neon Skyline", listOf(tracks[0])),
                MusicArtist("Solar Drift", listOf(tracks[1]))
            ),
            albums = listOf(
                MusicAlbum("After Hours", "Neon Skyline", listOf(tracks[0])),
                MusicAlbum("Horizon LP", "Solar Drift", listOf(tracks[1]))
            ),
            folders = listOf(
                MusicFolder("Music", "/storage/Music", listOf(tracks[0])),
                MusicFolder("Downloads", "/storage/Downloads", listOf(tracks[1]))
            ),
            playlists = listOf(
                MusicPlaylist("pl_1", "Late Night Mix", 1_700_000_000_000L, listOf(tracks[0].path))
            ),
            favoriteTracks = tracks.filter { it.isFavorite },
            recentlyPlayed = listOf(
                MusicRecentlyPlayedItem(tracks[0], System.currentTimeMillis() - 120_000L)
            ),
            currentTrack = tracks[0],
            queue = tracks,
            currentQueueIndex = 0,
            isPlaying = true,
            positionMs = 45_000L,
            durationMs = 215_000L,
            settings = MusicSettingsState()
        )
    }

    @Test
    fun musicLibraryStorePersistsPlaylistsFavoritesRecentsAndFilters() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val store = MusicLibraryStore(context)

            // Playlists CRUD
            val created = store.createPlaylist("Workout Beats", listOf("/a.mp3"))
            assertEquals(1, store.getPlaylists().size)
            store.addTrackToPlaylist(created.id, "/b.mp3")
            assertEquals(listOf("/a.mp3", "/b.mp3"), store.getPlaylists().first().trackPaths)
            store.moveTrackInPlaylist(created.id, 1, 0)
            assertEquals(listOf("/b.mp3", "/a.mp3"), store.getPlaylists().first().trackPaths)
            store.renamePlaylist(created.id, "Gym Mix")
            assertEquals("Gym Mix", store.getPlaylists().first().name)
            store.removeTrackFromPlaylist(created.id, "/a.mp3")
            assertEquals(listOf("/b.mp3"), store.getPlaylists().first().trackPaths)
            store.deletePlaylist(created.id)
            assertTrue(store.getPlaylists().isEmpty())

            // Favorites toggle
            assertTrue(store.toggleFavorite("/song.mp3"))
            assertTrue(store.getFavoritePaths().contains("/song.mp3"))
            assertFalse(store.toggleFavorite("/song.mp3"))
            assertFalse(store.getFavoritePaths().contains("/song.mp3"))

            // Recently played chronological
            store.clearRecentlyPlayed()
            store.recordRecentlyPlayed("/old.mp3", 1000L)
            store.recordRecentlyPlayed("/new.mp3", 2000L)
            val recents = store.getRecentlyPlayed()
            assertEquals(listOf("/new.mp3", "/old.mp3"), recents.map { it.trackPath })
            store.clearRecentlyPlayed()
            assertTrue(store.getRecentlyPlayed().isEmpty())

            // Library filters + sidecar .lrc parsing
            val tempDir = File(context.cacheDir, "music_test_${System.nanoTime()}").apply { mkdirs() }
            val audioFile = File(tempDir, "demo_song.mp3").apply { writeBytes(ByteArray(200_000)) }
            File(tempDir, "demo_song.lrc").writeText("[ti:Demo]\n[00:05.00]Hello Music World")
            val voiceFile = File(tempDir, "Voice_Recording_001.m4a").apply { writeBytes(ByteArray(200_000)) }
            val smallFile = File(tempDir, "tiny_ping.mp3").apply { writeBytes(ByteArray(12_000)) }

            val items = listOf(audioFile, voiceFile, smallFile).map { f ->
                FileItem(
                    id = f.absolutePath,
                    name = f.name,
                    path = f.absolutePath,
                    sizeBytes = f.length(),
                    modifiedTime = f.lastModified(),
                    isDirectory = false,
                    extension = f.extension,
                    category = FileCategory.AUDIO,
                    parentDirectory = tempDir.absolutePath
                )
            }
            val (rawCount, filtered) = store.buildTracksFromFiles(
                items,
                MusicSettingsState(hideSmallFilesUnder100Kb = true, excludeVoiceRecordings = true)
            )
            assertEquals(3, rawCount)
            assertEquals(1, filtered.size)
            assertEquals("Hello Music World", filtered.first().lyricsText)

            // Cache measurement & cleanup
            val artDir = File(context.cacheDir, "music_art").apply { mkdirs() }
            File(artDir, "fake_cover.jpg").writeBytes(ByteArray(4096))
            assertTrue(store.calculateMusicCacheBytes() >= 4096L)
            assertTrue(store.clearMusicCache() >= 4096L)
            assertEquals(0L, store.calculateMusicCacheBytes())
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun musicMainScreenDisplaysFiveCategoriesWithoutToolboxAndFourAllSongsTabs() {
        val state = sampleUiState()
        val tracksByPath = state.allTracks.associateBy { it.path }

        composeRule.setContent {
            var searchQuery by remember { mutableStateOf("") }
            Column {
                UnifiedSearchBarStrip(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    onClearQuery = { searchQuery = "" },
                    onClose = { searchQuery = "" },
                    placeholder = "Search music, artists & playlists",
                    showTypeFilters = false,
                    selectedFilter = UnifiedSearchTypeFilter.ALL,
                    onSelectFilter = {},
                    requestFocusOnMount = false
                )
                MusicMainScreen(
                    state = state,
                    resolvePlaylistTracks = { pl -> pl.trackPaths.mapNotNull { tracksByPath[it] } },
                    onBack = {},
                    onPlayTrack = { _, _ -> },
                    onPlayAll = { _, _ -> },
                    onPlayNext = {},
                    onAddToQueue = {},
                    onToggleFavorite = {},
                    onCreatePlaylist = { _, _ -> },
                    onRenamePlaylist = { _, _ -> },
                    onDeletePlaylist = {},
                    onAddTrackToPlaylist = { _, _ -> },
                    onRemoveTrackFromPlaylist = { _, _ -> },
                    onMoveTrackInPlaylist = { _, _, _ -> },
                    onClearRecentlyPlayed = {},
                    onUpdateSettings = {},
                    onSetSleepTimer = {},
                    onCancelSleepTimer = {},
                    onRefreshConnections = {},
                    onClearMusicCache = { 0L },
                    onCheckUpdates = { "Up to date" },
                    onOpenFullPlayer = {},
                    onShowMessage = {},
                    externalSearchQuery = searchQuery,
                    onClearExternalSearch = { searchQuery = "" }
                )
            }
        }

        // Verify strictly 5 categories and NO Toolbox
        composeRule.onNodeWithTag("music_category_all_songs").assertExists()
        composeRule.onNodeWithTag("music_category_playlists").assertExists()
        composeRule.onNodeWithTag("music_category_favorites").assertExists()
        composeRule.onNodeWithTag("music_category_recently_played").assertExists()
        composeRule.onNodeWithTag("music_category_settings").assertExists()
        assertTrue(composeRule.onAllNodesWithText("Toolbox").fetchSemanticsNodes().isEmpty())

        // Verify 4 All Songs sub-tabs & unified search filtering
        composeRule.onNodeWithTag("music_subtab_songs").assertExists()
        composeRule.onNodeWithTag("music_subtab_artists").assertExists()
        composeRule.onNodeWithTag("music_subtab_albums").assertExists()
        composeRule.onNodeWithTag("music_subtab_folders").assertExists()

        composeRule.onNodeWithText("Midnight Echoes").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_search_input").performTextInput("Crimson")
        composeRule.onNodeWithText("Crimson Horizon").assertIsDisplayed()
        composeRule.onNodeWithText("Midnight Echoes").assertDoesNotExist()
        composeRule.onNodeWithTag("unified_search_clear").performClick()
        composeRule.waitForIdle()

        // Switch through Artists, Albums, Folders
        composeRule.onNodeWithTag("music_subtab_artists").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Solar Drift").assertIsDisplayed()
        composeRule.onNodeWithTag("music_subtab_albums").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Horizon LP").assertIsDisplayed()
        composeRule.onNodeWithTag("music_subtab_folders").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Downloads").assertIsDisplayed()

        // Switch to Playlists, Favorites, Recently Played, Settings
        composeRule.onNodeWithTag("music_category_playlists").performScrollTo().performClick()
        composeRule.onNodeWithText("Late Night Mix").assertIsDisplayed()
        composeRule.onNodeWithTag("music_create_playlist_button").assertExists()

        composeRule.onNodeWithTag("music_category_favorites").performScrollTo().performClick()
        composeRule.onNodeWithTag("music_favorites_play_all").assertExists()
        composeRule.onNodeWithTag("music_favorites_shuffle").assertExists()
        composeRule.onNodeWithText("Midnight Echoes").assertIsDisplayed()

        composeRule.onNodeWithTag("music_category_recently_played").performScrollTo().performClick()
        composeRule.onNodeWithText("Midnight Echoes").assertIsDisplayed()

        composeRule.onNodeWithTag("music_category_settings").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("music_settings_screen").assertExists()
        composeRule.onNodeWithTag("music_setting_animations").assertExists()
        composeRule.onNodeWithTag("music_setting_sleep_timer").assertExists()
        composeRule.onNodeWithTag("music_setting_bg_playback").assertExists()
        composeRule.onNodeWithTag("music_settings_screen")
            .performScrollToNode(hasTestTag("music_setting_bluetooth"))
        composeRule.onNodeWithTag("music_setting_bluetooth").assertExists()
        composeRule.onNodeWithTag("music_settings_screen")
            .performScrollToNode(hasTestTag("music_setting_headphone"))
        composeRule.onNodeWithTag("music_setting_headphone").assertExists()
        composeRule.onNodeWithTag("music_settings_screen")
            .performScrollToNode(hasTestTag("music_setting_lyrics"))
        composeRule.onNodeWithTag("music_setting_lyrics").assertExists()
        composeRule.onNodeWithTag("music_settings_screen")
            .performScrollToNode(hasTestTag("music_setting_library_filters"))
        composeRule.onNodeWithTag("music_setting_library_filters").assertExists()
        composeRule.onNodeWithTag("music_settings_screen")
            .performScrollToNode(hasTestTag("music_setting_clear_cache"))
        composeRule.onNodeWithTag("music_setting_clear_cache").assertExists()
        composeRule.onNodeWithTag("music_settings_screen")
            .performScrollToNode(hasTestTag("music_setting_check_updates"))
        composeRule.onNodeWithTag("music_setting_check_updates").performClick()
        composeRule.onNodeWithText("Up to date").assertIsDisplayed()
    }

    @Test
    fun miniPlayerOpensFullScreenPlayerWithAllControls() {
        val baseState = sampleUiState().copy(queueTitle = "Late Night Mix")
        var currentState by mutableStateOf(baseState)
        var repeatMode by mutableStateOf(MusicRepeatMode.OFF)
        var shuffleEnabled by mutableStateOf(false)
        var lastMessage by mutableStateOf<String?>(null)

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                if (!currentState.isFullPlayerOpen) {
                    MusicMiniPlayer(
                        state = currentState,
                        onOpenFullPlayer = { currentState = currentState.copy(isFullPlayerOpen = true) },
                        onTogglePlayPause = { currentState = currentState.copy(isPlaying = !currentState.isPlaying) },
                        onSkipNext = {}
                    )
                } else {
                    FullScreenMusicPlayer(
                        state = currentState.copy(repeatMode = repeatMode, isShuffleEnabled = shuffleEnabled),
                        onCollapse = { currentState = currentState.copy(isFullPlayerOpen = false) },
                    onTogglePlayPause = { currentState = currentState.copy(isPlaying = !currentState.isPlaying) },
                    onSkipPrevious = {
                        val prevIdx = (currentState.currentQueueIndex - 1).coerceAtLeast(0)
                        currentState = currentState.copy(
                            currentQueueIndex = prevIdx,
                            currentTrack = currentState.queue[prevIdx]
                        )
                    },
                    onSkipNext = {
                        val nextIdx = (currentState.currentQueueIndex + 1) % currentState.queue.size
                        currentState = currentState.copy(
                            currentQueueIndex = nextIdx,
                            currentTrack = currentState.queue[nextIdx]
                        )
                    },
                    onSeekTo = { ms -> currentState = currentState.copy(positionMs = ms) },
                    onToggleShuffle = { shuffleEnabled = !shuffleEnabled },
                    onCycleRepeat = {
                        repeatMode = when (repeatMode) {
                            MusicRepeatMode.OFF -> MusicRepeatMode.ALL
                            MusicRepeatMode.ALL -> MusicRepeatMode.ONE
                            MusicRepeatMode.ONE -> MusicRepeatMode.OFF
                        }
                    },
                    onToggleFavorite = { trk ->
                        val toggled = !trk.isFavorite
                        val updatedQueue = currentState.queue.map {
                            if (it.path == trk.path) it.copy(isFavorite = toggled) else it
                        }
                        currentState = currentState.copy(
                            currentTrack = trk.copy(isFavorite = toggled),
                            queue = updatedQueue
                        )
                    },
                    onJumpToQueueIndex = { idx ->
                        currentState = currentState.copy(
                            currentQueueIndex = idx,
                            currentTrack = currentState.queue[idx]
                        )
                    },
                    onRemoveFromQueue = { idx ->
                        val mutable = currentState.queue.toMutableList()
                        mutable.removeAt(idx)
                        val newIdx = currentState.currentQueueIndex.coerceAtMost(mutable.lastIndex)
                        currentState = currentState.copy(
                            queue = mutable,
                            currentQueueIndex = newIdx,
                            currentTrack = mutable.getOrNull(newIdx)
                        )
                    },
                    onMoveQueueItem = { from, to ->
                        val mutable = currentState.queue.toMutableList()
                        val item = mutable.removeAt(from)
                        mutable.add(to, item)
                        val activePath = currentState.currentTrack?.path
                        val newIdx = mutable.indexOfFirst { it.path == activePath }
                        currentState = currentState.copy(queue = mutable, currentQueueIndex = newIdx)
                    },
                    onClearQueue = {
                        currentState = currentState.copy(queue = emptyList(), currentTrack = null)
                    },
                    onShowMessage = { msg -> lastMessage = msg },
                    audioSessionIdProvider = { -1 }
                )
                }
            }
        }

        // Mini-player renders and tapping opens full-screen player
        composeRule.onNodeWithTag("music_mini_player").assertIsDisplayed()
        composeRule.onNodeWithTag("mini_player_play_pause").assertExists()
        composeRule.onNodeWithTag("mini_player_next").assertExists()
        composeRule.onNodeWithTag("music_mini_player").performClick()
        composeRule.waitForIdle()

        // LinkUp background atmosphere, minimal top bar, artwork, title/artist, favorite heart, progress
        composeRule.onNodeWithTag("full_screen_music_player").assertIsDisplayed()
        composeRule.onNodeWithTag("full_player_linkup_background").assertExists()
        composeRule.onNodeWithTag("full_player_collapse").assertExists()
        composeRule.onNodeWithTag("full_player_more_button").assertExists()
        composeRule.onNodeWithTag("full_player_artwork").assertIsDisplayed()
        composeRule.onNodeWithTag("full_player_title").assertIsDisplayed()
        composeRule.onNodeWithTag("full_player_artist").assertIsDisplayed()
        composeRule.onNodeWithTag("full_player_current_time").assertIsDisplayed()
        composeRule.onNodeWithTag("full_player_total_time").assertIsDisplayed()
        composeRule.onNodeWithTag("full_player_progress_slider").assertExists()

        // Favorite toggle synchronizes state
        assertTrue(currentState.currentTrack!!.isFavorite)
        composeRule.onNodeWithTag("full_player_favorite_button").performClick()
        composeRule.waitForIdle()
        assertFalse(currentState.currentTrack!!.isFavorite)

        // Main horizontal playback controls
        composeRule.onNodeWithTag("full_player_repeat_button").performClick()
        assertEquals(MusicRepeatMode.ALL, repeatMode)
        composeRule.onNodeWithTag("full_player_previous_button").assertExists()
        composeRule.onNodeWithTag("full_player_play_pause_button").performClick()
        assertFalse(currentState.isPlaying)
        composeRule.onNodeWithTag("full_player_next_button").assertExists()

        // Minimal bottom controls: Equalizer + Volume icon + Volume slider
        composeRule.onNodeWithTag("full_player_equalizer_button").performClick()
        composeRule.waitForIdle()
        assertEquals("Equalizer is not supported on this device", lastMessage)
        composeRule.onNodeWithTag("full_player_volume_icon").assertExists()
        composeRule.onNodeWithTag("full_player_volume_slider").assertExists()

        // More options menu exposes Lyrics
        composeRule.onNodeWithTag("full_player_more_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("full_player_menu_lyrics").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Line 1: Walking through the night\nLine 2: Neon skyline glowing bright").assertIsDisplayed()

        // Queue bottom sheet shows playlist name, song count, shuffle/repeat, reorder, remove & jump-to-play
        composeRule.onNodeWithTag("full_player_queue_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("full_player_queue_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("queue_sheet_title").assertIsDisplayed()
        composeRule.onNodeWithText("Late Night Mix").assertIsDisplayed()
        composeRule.onNodeWithText("2 songs").assertIsDisplayed()

        composeRule.onNodeWithTag("full_player_shuffle_button").performClick()
        assertTrue(shuffleEnabled)
        composeRule.onNodeWithTag("full_player_queue_repeat_button").performClick()
        assertEquals(MusicRepeatMode.ONE, repeatMode)

        // Jump to second track
        composeRule.onNodeWithTag("queue_item_1").performClick()
        composeRule.waitForIdle()
        assertEquals("Crimson Horizon", currentState.currentTrack?.title)

        // Reorder and remove
        composeRule.onNodeWithTag("queue_move_down_0").performClick()
        composeRule.waitForIdle()
        assertEquals("Crimson Horizon", currentState.queue.first().title)

        composeRule.onNodeWithTag("queue_remove_1").performClick()
        composeRule.waitForIdle()
        assertEquals(1, currentState.queue.size)
    }

    @Test
    fun fullScreenMusicPlayerAdaptsToLinkUpLightTheme() {
        val state = sampleUiState().copy(isFullPlayerOpen = true)

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.LIGHT) {
                FullScreenMusicPlayer(
                    state = state,
                    onCollapse = {},
                    onTogglePlayPause = {},
                    onSkipPrevious = {},
                    onSkipNext = {},
                    onSeekTo = {},
                    onToggleShuffle = {},
                    onCycleRepeat = {},
                    onToggleFavorite = {},
                    onJumpToQueueIndex = {},
                    onRemoveFromQueue = {},
                    onMoveQueueItem = { _, _ -> },
                    onClearQueue = {},
                    onShowMessage = {}
                )
            }
        }

        composeRule.onNodeWithTag("full_screen_music_player").assertIsDisplayed()
        composeRule.onNodeWithTag("full_player_linkup_background").assertExists()
        composeRule.onNodeWithTag("full_player_artwork").assertIsDisplayed()
        composeRule.onNodeWithTag("full_player_title").assertIsDisplayed()
        composeRule.onNodeWithTag("full_player_play_pause_button").assertIsDisplayed()
        composeRule.onNodeWithTag("full_player_equalizer_button").assertIsDisplayed()
        composeRule.onNodeWithTag("full_player_volume_slider").assertIsDisplayed()
    }
}
