package com.example

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.ui.search.UnifiedSearchBarStrip
import com.example.ui.search.UnifiedSearchTypeFilter
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.IndexedFileEntity
import com.example.data.model.FileCategory
import com.example.data.video.VideoCastState
import com.example.data.video.VideoCategory
import com.example.data.video.VideoItem
import com.example.data.video.VideoLibraryPermissionState
import com.example.data.video.VideoLibraryStore
import com.example.data.video.VideoPlaybackState
import com.example.data.video.VideoUiState
import com.example.ui.screens.videos.BackgroundVideoMiniBar
import com.example.ui.screens.videos.SharedVideoPlayerScreen
import com.example.ui.screens.videos.VideosHubScreen
import com.example.ui.theme.LinkUpTheme
import com.example.video.VideoPlaybackController
import com.example.video.VideoPlaybackHolder
import com.example.video.VideoPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class VideosSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var store: VideoLibraryStore
    private lateinit var testRoot: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = AppDatabase.getDatabase(context)
        store = VideoLibraryStore(context, database.videoMetadataDao(), database.indexedFileDao())
        testRoot = File(context.filesDir, "linkup_video_test_${System.nanoTime()}").apply { mkdirs() }
        runBlocking {
            database.videoMetadataDao().clearAll()
            database.indexedFileDao().clearAll()
        }
        VideoPlaybackHolder.getController(context).stopBackgroundPlayback()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        VideoPlaybackHolder.getController(context).stopBackgroundPlayback()
        runBlocking {
            database.videoMetadataDao().clearAll()
            database.indexedFileDao().clearAll()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        testRoot.deleteRecursively()
    }

    private fun createDummyVideoFile(name: String, subdir: String = "Movies"): File {
        val dir = File(testRoot, subdir).apply { mkdirs() }
        val file = File(dir, name)
        file.writeBytes(byteArrayOf(0x00, 0x00, 0x00, 0x18, 0x66, 0x74, 0x79, 0x70))
        return file
    }

    private fun sampleVideo(
        file: File,
        category: VideoCategory = VideoCategory.VIDEOS,
        durationMs: Long = 120_000L,
        lastPositionMs: Long = 0L,
        folderName: String = "Movies"
    ): VideoItem {
        val norm = VideoLibraryStore.normalizePath(file.absolutePath)
        return VideoItem(
            normalizedPath = norm,
            path = file.absolutePath,
            contentUriString = null,
            name = file.name,
            title = file.nameWithoutExtension,
            durationMs = durationMs,
            sizeBytes = file.length(),
            modifiedTime = file.lastModified(),
            mimeType = "video/mp4",
            extension = "mp4",
            folderName = folderName,
            category = category,
            lastPositionMs = lastPositionMs
        )
    }

    @Test
    fun `videos hub has three categories and independent videos search`() {
        val f1 = createDummyVideoFile("SunsetRide.mp4", "Camera")
        val f2 = createDummyVideoFile("FeatureFilm.mp4", "Movies")
        val f3 = createDummyVideoFile("QuickClip.mp4", "Shorts")

        val film = sampleVideo(f2, VideoCategory.FILMS, durationMs = 5_400_000L, lastPositionMs = 45_000L)
        val regular = sampleVideo(f1, VideoCategory.VIDEOS, durationMs = 90_000L)
        val shortItem = sampleVideo(f3, VideoCategory.SHORTS, durationMs = 25_000L)

        val uiState = VideoUiState(
            allVideos = listOf(film, regular, shortItem),
            films = listOf(film),
            regularVideos = listOf(regular),
            shorts = listOf(shortItem),
            permissionState = VideoLibraryPermissionState(hasPermission = true)
        )

        composeRule.setContent {
            LinkUpTheme {
                var query by remember { mutableStateOf("") }
                Column {
                    UnifiedSearchBarStrip(
                        query = query,
                        onQueryChange = { query = it },
                        onClearQuery = { query = "" },
                        onClose = { query = "" },
                        placeholder = "Search videos",
                        showTypeFilters = false,
                        selectedFilter = UnifiedSearchTypeFilter.ALL,
                        onSelectFilter = {},
                        requestFocusOnMount = false
                    )
                    VideosHubScreen(
                        libraryState = uiState,
                        playbackState = VideoPlaybackState(),
                        castState = VideoCastState(),
                        exoPlayerProvider = { null },
                        onBack = {},
                        onRequestPermissions = {},
                        onOpenVideo = { _, _ -> },
                        onAssignCategory = { _, _ -> },
                        onPlayShort = { _, _ -> },
                        onPauseShortsWhenInactive = {},
                        onTogglePlayPause = {},
                        onToggleMute = {},
                        onSpeedChange = {},
                        onPlayInBackground = {},
                        onStartCastDiscovery = {},
                        onStopCastDiscovery = {},
                        onRefreshCastDevices = {},
                        onSelectCastDevice = {},
                        onToggleCastPlayPause = {},
                        onSeekCast = {},
                        onDisconnectCast = {},
                        onShareVideo = {},
                        externalSearchQuery = query,
                        onClearExternalSearch = { query = "" }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Exactly 3 categories + unified top search
        composeRule.onNodeWithTag("videos_tab_films").assertIsDisplayed()
        composeRule.onNodeWithTag("videos_tab_videos").assertIsDisplayed()
        composeRule.onNodeWithTag("videos_tab_shorts").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_search_input").assertIsDisplayed()
        composeRule.onNodeWithText("SunsetRide.mp4").assertIsDisplayed()

        // Partial case-insensitive search filtering
        composeRule.onNodeWithTag("unified_search_input").performTextInput("sunset")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("SunsetRide.mp4").assertIsDisplayed()

        // Non-matching query shows empty search state
        composeRule.onNodeWithTag("unified_search_clear").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("unified_search_input").performTextInput("zzznonexistent")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("videos_search_empty_state").assertIsDisplayed()

        // Clearing search restores items
        composeRule.onNodeWithTag("unified_search_clear").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("SunsetRide.mp4").assertIsDisplayed()

        composeRule.onNodeWithTag("videos_tab_films").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("films_section").assertIsDisplayed()

        composeRule.onNodeWithTag("videos_tab_shorts").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("shorts_vertical_pager").assertIsDisplayed()
    }

    @Test
    fun `long videos are never auto classified as films and manual category plus progress persist`() = runBlocking {
        val longFile = createDummyVideoFile("ThreeHourRecording.mp4", "Downloads")
        val shortFile = createDummyVideoFile("DanceClip.mp4", "Camera")

        database.indexedFileDao().upsertAll(
            listOf(
                IndexedFileEntity(
                    path = longFile.absolutePath,
                    name = longFile.name,
                    sizeBytes = longFile.length(),
                    modifiedTime = longFile.lastModified(),
                    isDirectory = false,
                    extension = "mp4",
                    categoryName = FileCategory.VIDEOS.name,
                    sourceName = "LOCAL",
                    mimeType = "video/mp4",
                    contentUriString = null,
                    parentDirectory = longFile.parent.orEmpty(),
                    isHidden = false
                ),
                IndexedFileEntity(
                    path = shortFile.absolutePath,
                    name = shortFile.name,
                    sizeBytes = shortFile.length(),
                    modifiedTime = shortFile.lastModified(),
                    isDirectory = false,
                    extension = "mp4",
                    categoryName = FileCategory.VIDEOS.name,
                    sourceName = "LOCAL",
                    mimeType = "video/mp4",
                    contentUriString = null,
                    parentDirectory = shortFile.parent.orEmpty(),
                    isHidden = false
                )
            )
        )

        val (_, initialVideos) = store.loadAllVideos()
        assertEquals(2, initialVideos.size)
        // Even long videos must default to VIDEOS unless user manually assigns them to Films
        assertTrue(initialVideos.all { it.category == VideoCategory.VIDEOS })

        val targetLong = initialVideos.first { it.name == "ThreeHourRecording.mp4" }
        val targetShort = initialVideos.first { it.name == "DanceClip.mp4" }

        store.setCategory(targetLong, VideoCategory.FILMS)
        store.savePlaybackProgress(targetLong, 95_000L, 10_800_000L)
        store.setCategory(targetShort, VideoCategory.SHORTS)

        // Fresh store instance simulating app restart
        val reloadedStore = VideoLibraryStore(context, database.videoMetadataDao(), database.indexedFileDao())
        val (_, reloaded) = reloadedStore.loadAllVideos()

        val reloadedFilm = reloaded.first { it.name == "ThreeHourRecording.mp4" }
        val reloadedShort = reloaded.first { it.name == "DanceClip.mp4" }

        assertEquals(VideoCategory.FILMS, reloadedFilm.category)
        assertEquals(95_000L, reloadedFilm.lastPositionMs)
        assertEquals(10_800_000L, reloadedFilm.durationMs)
        assertEquals(VideoCategory.SHORTS, reloadedShort.category)

        // Manually remove from Films back to Videos
        reloadedStore.setCategory(reloadedFilm, VideoCategory.VIDEOS)
        val (_, afterRemoval) = reloadedStore.loadAllVideos()
        assertEquals(VideoCategory.VIDEOS, afterRemoval.first { it.name == "ThreeHourRecording.mp4" }.category)
    }

    @Test
    fun `films poster card shows progress and supports continue watching or start from beginning`() {
        val filmFile = createDummyVideoFile("InceptionCut.mp4", "Movies")
        val film = sampleVideo(filmFile, VideoCategory.FILMS, durationMs = 200_000L, lastPositionMs = 45_000L)

        val uiState = VideoUiState(
            allVideos = listOf(film),
            films = listOf(film),
            permissionState = VideoLibraryPermissionState(hasPermission = true)
        )

        var lastOpenedStartFromBeginning: Boolean? = null

        composeRule.setContent {
            LinkUpTheme {
                VideosHubScreen(
                    libraryState = uiState,
                    playbackState = VideoPlaybackState(),
                    castState = VideoCastState(),
                    exoPlayerProvider = { null },
                    initialCategory = VideoCategory.FILMS,
                    onBack = {},
                    onRequestPermissions = {},
                    onOpenVideo = { _, startFromBeginning ->
                        lastOpenedStartFromBeginning = startFromBeginning
                    },
                    onAssignCategory = { _, _ -> },
                    onPlayShort = { _, _ -> },
                    onPauseShortsWhenInactive = {},
                    onTogglePlayPause = {},
                    onToggleMute = {},
                    onSpeedChange = {},
                    onPlayInBackground = {},
                    onStartCastDiscovery = {},
                    onStopCastDiscovery = {},
                    onRefreshCastDevices = {},
                    onSelectCastDevice = {},
                    onToggleCastPlayPause = {},
                    onSeekCast = {},
                    onDisconnectCast = {},
                    onShareVideo = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("film_poster_card_InceptionCut.mp4").assertIsDisplayed()
        composeRule.onNodeWithText("Resume • 00:45").assertIsDisplayed()

        // Tap film card -> prompts Continue watching or Start from the beginning
        composeRule.onNodeWithTag("film_poster_card_InceptionCut.mp4").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("film_continue_watching_button").assertIsDisplayed()
        composeRule.onNodeWithTag("film_start_beginning_button").assertIsDisplayed()

        composeRule.onNodeWithTag("film_continue_watching_button").performClick()
        composeRule.waitForIdle()
        assertEquals(false, lastOpenedStartFromBeginning)

        // Tap again and choose Start from the beginning
        composeRule.onNodeWithTag("film_poster_card_InceptionCut.mp4").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("film_start_beginning_button").performClick()
        composeRule.waitForIdle()
        assertEquals(true, lastOpenedStartFromBeginning)
    }

    @Test
    fun `shared video player exposes all required controls subtitles cast dialog and play in background`() {
        val movieFile = createDummyVideoFile("DocumentedTrip.mp4", "Movies")
        val movie = sampleVideo(movieFile, VideoCategory.FILMS, durationMs = 300_000L, lastPositionMs = 20_000L)

        var backgroundTapped = false
        var discoveryStarted = false

        composeRule.setContent {
            LinkUpTheme {
                SharedVideoPlayerScreen(
                    playbackState = VideoPlaybackState(
                        currentVideo = movie,
                        queue = listOf(movie),
                        isPlaying = true,
                        positionMs = 20_000L,
                        durationMs = 300_000L,
                        isPlayerOpen = true,
                        controlsVisible = true
                    ),
                    castState = VideoCastState(
                        isCastFrameworkAvailable = true,
                        devices = emptyList()
                    ),
                    exoPlayerProvider = { null },
                    onBackWithoutBackground = {},
                    onTogglePlayPause = {},
                    onSeekTo = {},
                    onSeekBy = {},
                    onVolumeChange = {},
                    onToggleMute = {},
                    onSpeedChange = {},
                    onToggleFullscreen = {},
                    onToggleControls = {},
                    onInteractionKeepAlive = {},
                    onSelectSubtitle = {},
                    onStartCastDiscovery = { discoveryStarted = true },
                    onStopCastDiscovery = {},
                    onRefreshCastDevices = {},
                    onSelectCastDevice = {},
                    onToggleCastPlayPause = {},
                    onSeekCast = {},
                    onDisconnectCast = {},
                    onPlayInBackground = { backgroundTapped = true },
                    onSelectQueueVideo = {},
                    onStartFromBeginning = {},
                    onAssignCategory = { _, _ -> },
                    onShareVideo = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Assert every required player control is rendered
        composeRule.onNodeWithTag("video_player_play_pause").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_current_time").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_duration").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_rewind_10").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_forward_10").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_mute_button").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_volume_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_fullscreen_button").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_speed_button").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_subtitles_button").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_cast_button").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_background_button").assertIsDisplayed()
        composeRule.onNodeWithText("Play in Background").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_more_button").assertIsDisplayed()

        // No Search UI in shared player either
        composeRule.onAllNodesWithText("Search", substring = true, ignoreCase = true).assertCountEquals(0)

        // Subtitles dialog shows truthful message when none available
        composeRule.onNodeWithTag("video_player_subtitles_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("subtitles_empty_text").assertIsDisplayed()
        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitForIdle()

        // Cast to TV dialog triggers real discovery and shows empty device guidance
        composeRule.onNodeWithTag("video_player_cast_button").performClick()
        composeRule.waitForIdle()
        assertTrue(discoveryStarted)
        composeRule.onNodeWithTag("cast_device_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("cast_empty_devices_message").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()
        composeRule.waitForIdle()

        // Play in Background button works explicitly
        composeRule.onNodeWithTag("video_player_background_button").performClick()
        composeRule.waitForIdle()
        assertTrue(backgroundTapped)
    }

    @Test
    fun `play in background is strictly opt in and service creates foreground notification`() {
        val file = createDummyVideoFile("ConcertAudioVideo.mp4", "Downloads")
        val item = sampleVideo(file, VideoCategory.VIDEOS, durationMs = 180_000L)

        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = VideoPlaybackController(context, testScope, store)

        controller.openVideo(item, autoPlay = true)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(controller.playbackState.value.isPlayerOpen)
        assertFalse(controller.playbackState.value.isBackgroundAudioActive)

        // Normal exit MUST NOT activate background audio
        controller.exitPlayerWithoutBackground()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(controller.playbackState.value.isPlayerOpen)
        assertFalse(controller.playbackState.value.isBackgroundAudioActive)
        assertFalse(controller.playbackState.value.isPlaying)

        // Explicit Play in Background via shared VideoPlaybackHolder activates background audio & Service
        val sharedHolderController = VideoPlaybackHolder.getController(context)
        sharedHolderController.openVideo(item, autoPlay = false)
        sharedHolderController.activateBackgroundPlayback()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertTrue(sharedHolderController.playbackState.value.isBackgroundAudioActive)
        assertFalse(sharedHolderController.playbackState.value.isPlayerOpen)

        val serviceController = Robolectric.buildService(
            VideoPlaybackService::class.java,
            Intent(context, VideoPlaybackService::class.java).apply {
                action = VideoPlaybackService.ACTION_SYNC
            }
        ).create().startCommand(0, 1)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notifications = Shadows.shadowOf(nm).allNotifications
        assertTrue(notifications.isNotEmpty())
        val notif = notifications.last()
        assertEquals("ConcertAudioVideo", notif.extras.getString("android.title"))

        // Mini bar renders when background playback is active
        composeRule.setContent {
            LinkUpTheme {
                BackgroundVideoMiniBar(
                    playbackState = sharedHolderController.playbackState.value,
                    onOpenPlayer = {},
                    onTogglePlayPause = {},
                    onStop = { sharedHolderController.stopBackgroundPlayback() }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("background_video_mini_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("background_video_mini_play_pause").assertIsDisplayed()
        composeRule.onNodeWithTag("background_video_mini_stop").performClick()
        composeRule.waitForIdle()

        assertFalse(sharedHolderController.playbackState.value.isBackgroundAudioActive)
        assertNotNull(serviceController.get())
        controller.release()
        testScope.cancel()
    }
}
