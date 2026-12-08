package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.collectAsState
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.data.local.AppSettings
import com.example.data.music.MusicPlayerController
import com.example.ui.components.BackgroundAtmosphere
import com.example.ui.components.LinkUpTopBar
import com.example.ui.screens.music.FullScreenMusicPlayer
import com.example.ui.screens.music.MusicMainScreen
import com.example.ui.screens.music.MusicPalette
import com.example.ui.search.UnifiedSearchBarStrip
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.DarkPrimaryText
import com.example.ui.theme.LightBackground
import com.example.ui.theme.LightPrimaryText
import com.example.ui.theme.LinkUpTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
            val voiceFile = File(tempDir, "Voice_Recording_001.wav").apply { writeBytes(ByteArray(200_000)) }
            val smallFile = File(tempDir, "tiny_ping.mp3").apply { writeBytes(ByteArray(12_000)) }
            val unsupportedFlac = File(tempDir, "unsupported_track.flac").apply { writeBytes(ByteArray(300_000)) }
            val unsupportedM4a = File(tempDir, "unsupported_audio.m4a").apply { writeBytes(ByteArray(300_000)) }

            val items = listOf(audioFile, voiceFile, smallFile, unsupportedFlac, unsupportedM4a).map { f ->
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
                    LinkUpTopBar(
                        onThemeToggleClick = {},
                        onSearchClick = {},
                        onPremiumClick = {},
                        onProfileClick = {},
                        musicState = currentState.copy(isMiniPlayerVisible = true),
                        onMusicOpenFullPlayer = { currentState = currentState.copy(isFullPlayerOpen = true) },
                        onMusicTogglePlayPause = { currentState = currentState.copy(isPlaying = !currentState.isPlaying) },
                        onMusicDismissMiniPlayer = {
                            currentState = currentState.copy(
                                currentTrack = null,
                                isPlaying = false,
                                isMiniPlayerVisible = false
                            )
                        }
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

        // Top-bar mini-player renders and tapping opens full-screen player
        composeRule.onNodeWithTag("top_nav_music_mini_player").assertIsDisplayed()
        composeRule.onNodeWithTag("top_mini_player_play_pause").assertExists()
        composeRule.onNodeWithTag("top_mini_player_close").assertExists()
        composeRule.onNodeWithTag("top_mini_player_title_area").performClick()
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

    @Test
    fun topBarMiniPlayerShowsBetweenLogoAndSearchControlsPlaybackAndDismisses() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = MusicPlayerController(context, scope, MusicLibraryStore(context))
        controller.clearQueue()

        val tempFile1 = File.createTempFile("mini_track_1_", ".mp3", context.cacheDir).apply {
            writeBytes(byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00))
        }
        val tempFile2 = File.createTempFile("mini_track_2_", ".mp3", context.cacheDir).apply {
            writeBytes(byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00))
        }
        val baseTracks = sampleTracks()
        val tracks = listOf(
            baseTracks[0].copy(path = tempFile1.absolutePath, fileName = tempFile1.name),
            baseTracks[1].copy(path = tempFile2.absolutePath, fileName = tempFile2.name)
        )
        composeRule.setContent {
            val currentState by controller.state.collectAsState()
            LinkUpTheme(themeMode = AppThemeMode.LIGHT) {
                LinkUpTopBar(
                    onThemeToggleClick = {},
                    onSearchClick = {},
                    onPremiumClick = {},
                    onProfileClick = {},
                    musicState = currentState,
                    onMusicOpenFullPlayer = {
                        controller.openFullPlayer()
                    },
                    onMusicTogglePlayPause = {
                        controller.togglePlayPause()
                    },
                    onMusicDismissMiniPlayer = {
                        controller.stopAndDismissMiniPlayer()
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Hidden when no music is playing
        composeRule.onNodeWithTag("top_nav_music_mini_player").assertDoesNotExist()
        composeRule.onNodeWithTag("music_mini_player").assertDoesNotExist()

        // 2. Playing a track displays the compact mini-player between LinkUp logo/name and Search
        composeRule.runOnUiThread {
            controller.playTrack(tracks[0], tracks)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("top_nav_music_mini_player").assertIsDisplayed()
        composeRule.onNodeWithTag("top_mini_player_icon", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("top_mini_player_title", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Midnight Echoes").assertIsDisplayed()
        composeRule.onNodeWithTag("top_mini_player_play_pause").assertIsDisplayed()
        composeRule.onNodeWithTag("top_mini_player_close").assertIsDisplayed()

        // Verify horizontal ordering: LinkUp < mini-player < Search < Premium < Theme < Profile
        val logoBounds = composeRule.onNodeWithText("LinkUp").getUnclippedBoundsInRoot()
        val miniBounds = composeRule.onNodeWithTag("top_nav_music_mini_player").getUnclippedBoundsInRoot()
        val searchBounds = composeRule.onNodeWithTag("topbar_search_button").getUnclippedBoundsInRoot()
        assertTrue(logoBounds.right <= miniBounds.left)
        assertTrue(miniBounds.right <= searchBounds.left)
        composeRule.onNodeWithTag("topbar_premium_button").assertIsDisplayed()
        composeRule.onNodeWithTag("topbar_theme_toggle_button").assertIsDisplayed()
        composeRule.onNodeWithTag("topbar_profile_button").assertIsDisplayed()

        // 3. Play/Pause toggles controller playback state immediately while staying visible
        assertTrue(controller.state.value.isPlaying)
        composeRule.onNodeWithTag("top_mini_player_play_pause").performClick()
        composeRule.waitForIdle()
        assertFalse(controller.state.value.isPlaying)
        composeRule.onNodeWithTag("top_nav_music_mini_player").assertIsDisplayed()

        composeRule.onNodeWithTag("top_mini_player_play_pause").performClick()
        composeRule.waitForIdle()
        assertTrue(controller.state.value.isPlaying)

        // 4. Starting another song updates mini-player title automatically
        composeRule.runOnUiThread {
            controller.playTrack(tracks[1], tracks)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Crimson Horizon").assertIsDisplayed()

        // 5. Close (X) stops playback and dismisses mini-player
        composeRule.onNodeWithTag("top_mini_player_close").performClick()
        composeRule.waitForIdle()
        assertFalse(controller.state.value.isPlaying)
        assertNull(controller.state.value.currentTrack)
        composeRule.onNodeWithTag("top_nav_music_mini_player").assertDoesNotExist()

        controller.release()
        scope.cancel()
        tempFile1.delete()
        tempFile2.delete()
    }

    @Test
    fun topBarMiniPlayerRemainsResponsiveWithoutIncreasingHeaderHeightOnSmallPhone() {
        val longTrack = sampleTracks().first().copy(
            title = "Very Long Track Title For Small Phone Screen Truncation Check"
        )
        var showMusic by mutableStateOf(false)
        var idleHeightPx = 0
        var activeHeightPx = 0

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.LIGHT) {
                Box(modifier = Modifier.width(360.dp)) {
                    LinkUpTopBar(
                        onThemeToggleClick = {},
                        onSearchClick = {},
                        onPremiumClick = {},
                        onProfileClick = {},
                        musicState = if (showMusic) {
                            MusicUiState(
                                currentTrack = longTrack,
                                isPlaying = true,
                                isMiniPlayerVisible = true
                            )
                        } else {
                            MusicUiState()
                        },
                        modifier = Modifier.onSizeChanged { size ->
                            if (showMusic) {
                                activeHeightPx = size.height
                            } else {
                                idleHeightPx = size.height
                            }
                        }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue(idleHeightPx > 0)

        showMusic = true
        composeRule.waitForIdle()

        assertTrue(activeHeightPx > 0)
        assertTrue(
            "Header height must not increase when mini-player is visible ($activeHeightPx vs $idleHeightPx)",
            activeHeightPx <= idleHeightPx
        )
        composeRule.onNodeWithTag("top_nav_music_mini_player").assertIsDisplayed()
        composeRule.onNodeWithTag("top_mini_player_play_pause").assertIsDisplayed()
        composeRule.onNodeWithTag("top_mini_player_close").assertIsDisplayed()
        composeRule.onNodeWithTag("topbar_search_button").assertIsDisplayed()
        composeRule.onNodeWithTag("topbar_premium_button").assertIsDisplayed()
        composeRule.onNodeWithTag("topbar_theme_toggle_button").assertIsDisplayed()
        composeRule.onNodeWithTag("topbar_profile_button").assertIsDisplayed()
    }

    @Test
    fun fullScreenMusicPlayerEntersBlackScreenModeAfter30sInactivityAndRestoresOnTouch() {
        var currentState by mutableStateOf(
            sampleUiState().copy(
                isFullPlayerOpen = true,
                isPlaying = false,
                positionMs = 45_000L,
                durationMs = 215_000L
            )
        )
        var repeatMode by mutableStateOf(MusicRepeatMode.OFF)

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.LIGHT) {
                FullScreenMusicPlayer(
                    state = currentState.copy(repeatMode = repeatMode),
                    onCollapse = {},
                    onTogglePlayPause = { currentState = currentState.copy(isPlaying = !currentState.isPlaying) },
                    onSkipPrevious = {},
                    onSkipNext = {},
                    onSeekTo = {},
                    onToggleShuffle = {},
                    onCycleRepeat = {
                        repeatMode = when (repeatMode) {
                            MusicRepeatMode.OFF -> MusicRepeatMode.ALL
                            MusicRepeatMode.ALL -> MusicRepeatMode.ONE
                            MusicRepeatMode.ONE -> MusicRepeatMode.OFF
                        }
                    },
                    onToggleFavorite = {},
                    onJumpToQueueIndex = {},
                    onRemoveFromQueue = {},
                    onMoveQueueItem = { _, _ -> },
                    onClearQueue = {},
                    onShowMessage = {},
                    inactivityTimeoutMs = 30_000L
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Must NOT enter black-screen mode while music is paused
        composeRule.mainClock.advanceTimeBy(31_000L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("full_player_black_screen_mode").assertDoesNotExist()
        composeRule.onNodeWithTag("full_player_linkup_background").assertExists()

        // 2. Start playing; interaction resets the 30-second timer
        currentState = currentState.copy(isPlaying = true)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(20_000L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("full_player_black_screen_mode").assertDoesNotExist()

        // Tap a control -> resets 30s countdown
        composeRule.onNodeWithTag("full_player_repeat_button").performClick()
        composeRule.waitForIdle()
        assertEquals(MusicRepeatMode.ALL, repeatMode)

        composeRule.mainClock.advanceTimeBy(20_000L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("full_player_black_screen_mode").assertDoesNotExist()

        // 3. Complete 30 consecutive seconds of inactivity while playing -> switches to black-screen artwork mode
        composeRule.mainClock.advanceTimeBy(11_000L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("full_player_black_screen_mode").assertIsDisplayed()
        composeRule.onNodeWithTag("full_player_black_screen_artwork").assertIsDisplayed()
        composeRule.onNodeWithTag("full_player_linkup_background").assertDoesNotExist()
        composeRule.onNodeWithTag("full_player_title").assertDoesNotExist()
        composeRule.onNodeWithTag("full_player_artist").assertDoesNotExist()
        composeRule.onNodeWithTag("full_player_play_pause_button").assertDoesNotExist()
        composeRule.onNodeWithTag("full_player_progress_slider").assertDoesNotExist()
        composeRule.onNodeWithTag("full_player_volume_slider").assertDoesNotExist()
        assertTrue(currentState.isPlaying)
        assertEquals(45_000L, currentState.positionMs)

        // 4. Touching anywhere on the black screen immediately restores player layout without pausing or changing position
        composeRule.onNodeWithTag("full_player_black_screen_mode").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("full_player_black_screen_mode").assertDoesNotExist()
        composeRule.onNodeWithTag("full_player_linkup_background").assertExists()
        composeRule.onNodeWithTag("full_player_title").assertIsDisplayed()
        composeRule.onNodeWithTag("full_player_play_pause_button").assertIsDisplayed()
        composeRule.onNodeWithTag("full_player_volume_slider").assertIsDisplayed()
        assertTrue(currentState.isPlaying)
        assertEquals(45_000L, currentState.positionMs)
        assertEquals(MusicRepeatMode.ALL, repeatMode)
    }

    @Test
    fun musicListScreenAdaptsDynamicallyToAppTheme() {
        val state = sampleUiState()
        val tracksByPath = state.allTracks.associateBy { it.path }
        var themeMode by mutableStateOf(AppThemeMode.LIGHT)
        var frostedEnabled by mutableStateOf(true)
        var customAccent by mutableStateOf(Color(0xFF087CF0))
        var observedDark: Boolean? = null
        var observedBg: Color? = null
        var observedText: Color? = null
        var observedAccent: Color? = null

        composeRule.setContent {
            LinkUpTheme(
                themeMode = themeMode,
                appSettings = AppSettings(
                    themeMode = themeMode,
                    accentColorArgb = customAccent.toArgb().toLong() and 0xFFFFFFFFL,
                    frostedGlassEnabled = frostedEnabled
                )
            ) {
                Box {
                    BackgroundAtmosphere()
                    MusicMainScreen(
                        state = state,
                        useTransparentBackground = true,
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
                        onShowMessage = {}
                    )
                    observedDark = MusicPalette.isDark
                    observedBg = MusicPalette.Background
                    observedText = MusicPalette.TextPrimary
                    observedAccent = MusicPalette.RedAccent
                }
            }
        }
        composeRule.waitForIdle()

        // Light mode assertions
        assertEquals(false, observedDark)
        assertEquals(LightBackground, observedBg)
        assertEquals(LightPrimaryText, observedText)
        assertEquals(Color(0xFF087CF0), observedAccent)
        composeRule.onNodeWithTag("music_main_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Midnight Echoes").assertIsDisplayed()

        // Switch dynamically to BLACK mode + custom accent + frosted off
        themeMode = AppThemeMode.BLACK
        frostedEnabled = false
        customAccent = Color(0xFF00C2FF)
        composeRule.waitForIdle()

        assertEquals(true, observedDark)
        assertEquals(DarkPrimaryBackground, observedBg)
        assertEquals(DarkPrimaryText, observedText)
        assertEquals(Color(0xFF00C2FF), observedAccent)
        composeRule.onNodeWithTag("music_main_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Midnight Echoes").assertIsDisplayed()

        // Navigate across tabs in dark theme cleanly
        composeRule.onNodeWithTag("music_category_playlists").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Late Night Mix").assertIsDisplayed()

        composeRule.onNodeWithTag("music_category_settings").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("music_settings_screen").assertIsDisplayed()
    }
}
