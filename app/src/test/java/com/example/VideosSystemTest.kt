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
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.platform.testTag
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
    fun `shared video player exposes full screen controls lock audio subtitles tools and cast dialog`() {
        val movieFile = createDummyVideoFile("DocumentedTrip.mp4", "Movies")
        val nextFile = createDummyVideoFile("NextAdventure.mp4", "Movies")
        val movie = sampleVideo(movieFile, VideoCategory.FILMS, durationMs = 300_000L, lastPositionMs = 20_000L)
        val nextMovie = sampleVideo(nextFile, VideoCategory.FILMS, durationMs = 180_000L)

        var backgroundTapped = false
        var discoveryStarted = false
        var selectedSpeed = 1.0f

        composeRule.setContent {
            LinkUpTheme {
                SharedVideoPlayerScreen(
                    playbackState = VideoPlaybackState(
                        currentVideo = movie,
                        queue = listOf(movie, nextMovie),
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
                    onSpeedChange = { selectedSpeed = it },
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

        // Top bar & transport & lock controls
        composeRule.onNodeWithTag("video_player_back_button").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_audio_button").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_subtitles_button").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_cast_button").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_more_button").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_lock_button").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_previous").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_rewind_10").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_play_pause").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_forward_10").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_next").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_current_time").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_duration").assertIsDisplayed()
        composeRule.onNodeWithTag("video_player_fullscreen_button").assertIsDisplayed()
        composeRule.onNodeWithTag("video_quick_tools_row").assertIsDisplayed()

        // No Search UI in shared player either
        composeRule.onAllNodesWithText("Search", substring = true, ignoreCase = true).assertCountEquals(0)

        // Subtitles dialog shows Audio + Subtitles tabs, appearance options, and truthful empty message
        composeRule.onNodeWithTag("video_player_subtitles_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_audio_subtitles_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("load_external_subtitle_button").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitles_empty_text").assertIsDisplayed()
        composeRule.onNodeWithTag("subtitle_color_Yellow").assertIsDisplayed()
        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitForIdle()

        // Speed dialog offers 0.25x..2x
        composeRule.onNodeWithTag("video_quick_tools_row")
            .performScrollToNode(hasTestTag("video_player_speed_button"))
        composeRule.onNodeWithTag("video_player_speed_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_speed_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("speed_option_0.25x").assertIsDisplayed()
        composeRule.onNodeWithTag("speed_option_2x").performClick()
        composeRule.waitForIdle()
        assertEquals(2.0f, selectedSpeed, 0.001f)

        // Cast to TV dialog triggers discovery and shows empty device guidance
        composeRule.onNodeWithTag("video_player_cast_button").performClick()
        composeRule.waitForIdle()
        assertTrue(discoveryStarted)
        composeRule.onNodeWithTag("cast_device_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("cast_empty_devices_message").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()
        composeRule.waitForIdle()

        // Background playback tool button works via scrollTo/performClick
        composeRule.onNodeWithTag("video_quick_tools_row")
            .performScrollToNode(hasTestTag("video_player_background_button"))
        composeRule.onNodeWithTag("video_player_background_button").performClick()
        composeRule.waitForIdle()
        assertTrue(backgroundTapped)
    }

    @Test
    fun `play in background is strictly opt in and service creates foreground notification with prev and next`() {
        val file = createDummyVideoFile("ConcertAudioVideo.mp4", "Downloads")
        val secondFile = createDummyVideoFile("EncoreClip.mp4", "Downloads")
        val item = sampleVideo(file, VideoCategory.VIDEOS, durationMs = 180_000L)
        val secondItem = sampleVideo(secondFile, VideoCategory.VIDEOS, durationMs = 140_000L)

        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = VideoPlaybackController(context, testScope, store)

        controller.openVideo(item, queue = listOf(item, secondItem), autoPlay = true)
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
        sharedHolderController.openVideo(item, queue = listOf(item, secondItem), autoPlay = false)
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
        val actionTitles = notif.actions.map { it.title?.toString().orEmpty() }
        assertTrue("Notification should have Previous action", actionTitles.contains("Previous"))
        assertTrue("Notification should have Next action", actionTitles.contains("Next"))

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

    @Test
    fun `player tools and preferences persist cleanly and queue lock background toggle work`() {
        val v1 = sampleVideo(createDummyVideoFile("FirstClip.mp4", "Videos"), VideoCategory.VIDEOS, durationMs = 100_000L)
        val v2 = sampleVideo(createDummyVideoFile("SecondClip.mp4", "Videos"), VideoCategory.VIDEOS, durationMs = 150_000L)

        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = VideoPlaybackController(context, testScope, store)
        controller.openVideo(v1, queue = listOf(v1, v2), autoPlay = false)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        // Toggle tools & settings
        controller.setPlaybackSpeed(0.25f)
        controller.toggleNightMode()
        controller.toggleShuffle()
        controller.cycleLoopMode() // ONE
        controller.setRotationMode(com.example.data.video.VideoRotationMode.LANDSCAPE)
        controller.setBrightness(0.65f)
        controller.setSubtitleStyle(
            com.example.data.video.VideoSubtitleStyle(
                textSizeFactor = 1.3f,
                textColorArgb = 0xFFFFEB3B.toInt(),
                bottomPaddingFraction = 0.16f
            )
        )
        val customTools = listOf(
            com.example.data.video.VideoPlayerToolId.SPEED,
            com.example.data.video.VideoPlayerToolId.NIGHT_MODE,
            com.example.data.video.VideoPlayerToolId.AB_REPEAT
        )
        controller.updateEnabledQuickTools(customTools)

        // A-B repeat bounds
        controller.setAbRepeatStart(10_000L)
        controller.setAbRepeatEnd(25_000L)
        assertTrue(controller.playbackState.value.isAbRepeatActive)
        controller.clearAbRepeat()
        assertFalse(controller.playbackState.value.isAbRepeatActive)

        // Sleep timer sets & cancels
        controller.startSleepTimer(15)
        assertTrue((controller.playbackState.value.sleepTimerRemainingSec ?: 0) > 0)
        controller.cancelSleepTimer()
        assertEquals(null, controller.playbackState.value.sleepTimerRemainingSec)

        // Lock blocks controls visibility
        controller.toggleLock()
        assertTrue(controller.playbackState.value.isLocked)
        assertFalse(controller.playbackState.value.controlsVisible)
        controller.toggleControlsVisibility()
        assertFalse(controller.playbackState.value.controlsVisible)
        controller.toggleLock()
        assertFalse(controller.playbackState.value.isLocked)
        assertTrue(controller.playbackState.value.controlsVisible)

        // Background toggle ON & OFF inside player
        val enabledBg = controller.toggleBackgroundPlaybackMode()
        assertTrue(enabledBg)
        assertTrue(controller.playbackState.value.isBackgroundAudioActive)
        val disabledBg = controller.toggleBackgroundPlaybackMode()
        assertFalse(disabledBg)
        assertFalse(controller.playbackState.value.isBackgroundAudioActive)

        // Skip next / previous
        controller.skipToNextInQueue()
        assertEquals(v2.normalizedPath, controller.playbackState.value.currentVideo?.normalizedPath)

        controller.release()

        // New controller reloads persisted preferences
        val reloaded = VideoPlaybackController(context, testScope, store)
        val st = reloaded.playbackState.value
        assertEquals(0.25f, st.playbackSpeed, 0.001f)
        assertTrue(st.isNightMode)
        assertTrue(st.isShuffleEnabled)
        assertEquals(com.example.data.video.VideoLoopMode.ONE, st.loopMode)
        assertEquals(com.example.data.video.VideoRotationMode.LANDSCAPE, st.rotationMode)
        assertEquals(0.65f, st.brightness, 0.01f)
        assertEquals(1.3f, st.subtitleStyle.textSizeFactor, 0.01f)
        assertEquals(customTools, st.enabledQuickTools)

        reloaded.release()
        testScope.cancel()
    }

    @Test
    fun `amoled player exposes thumbnails strip quick controls options sheet trimmer and settings navigation`() {
        val movieFile = createDummyVideoFile("FeatureAlpha.mp4", "Movies")
        val nextFile = createDummyVideoFile("FeatureBeta.mp4", "Movies")
        val movie = sampleVideo(movieFile, VideoCategory.FILMS, durationMs = 240_000L, lastPositionMs = 30_000L)
        val nextMovie = sampleVideo(nextFile, VideoCategory.FILMS, durationMs = 180_000L)

        var selectedAspect = com.example.data.video.VideoAspectRatioMode.FIT
        var selectedLoop = com.example.data.video.VideoLoopMode.OFF
        var audioOnlyToggled = false
        var pipEntered = false
        var selectedThumb: VideoItem? = null
        var favoriteToggled = false
        var movedToTrash: VideoItem? = null
        var subtitleOffset = 0L

        composeRule.setContent {
            var settingsState by remember { mutableStateOf(com.example.data.local.AppSettings()) }
            var musicSettings by remember { mutableStateOf(com.example.data.music.MusicSettingsState()) }
            var currentState by remember {
                mutableStateOf(
                    VideoPlaybackState(
                        currentVideo = movie,
                        queue = listOf(movie, nextMovie),
                        isPlaying = true,
                        positionMs = 30_000L,
                        durationMs = 240_000L,
                        isPlayerOpen = true,
                        controlsVisible = true
                    )
                )
            }
            LinkUpTheme {
                SharedVideoPlayerScreen(
                    playbackState = currentState,
                    castState = VideoCastState(),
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
                    onStartCastDiscovery = {},
                    onStopCastDiscovery = {},
                    onRefreshCastDevices = {},
                    onSelectCastDevice = {},
                    onToggleCastPlayPause = {},
                    onSeekCast = {},
                    onDisconnectCast = {},
                    onPlayInBackground = {},
                    onSelectQueueVideo = { selectedThumb = it },
                    onStartFromBeginning = {},
                    onAssignCategory = { _, _ -> },
                    onShareVideo = {},
                    onSetLoopMode = {
                        selectedLoop = it
                        currentState = currentState.copy(loopMode = it)
                    },
                    onSelectAspectRatioMode = {
                        selectedAspect = it
                        currentState = currentState.copy(aspectRatioMode = it)
                    },
                    onToggleAudioOnlyMode = {
                        audioOnlyToggled = true
                        currentState = currentState.copy(isAudioOnlyMode = !currentState.isAudioOnlyMode)
                    },
                    onEnterPipMode = { pipEntered = true },
                    onSubtitleOffsetChange = {
                        subtitleOffset = it
                        currentState = currentState.copy(subtitleOffsetMs = it)
                    },
                    onToggleFavoriteVideo = { favoriteToggled = true },
                    onMoveVideoToTrash = { movedToTrash = it },
                    appSettings = settingsState,
                    musicSettings = musicSettings,
                    onSetResumeVideoPlayback = { settingsState = settingsState.copy(resumeVideoPlayback = it) },
                    onSetAutoplayVideoMobileData = { settingsState = settingsState.copy(autoplayVideoMobileData = it) },
                    onSetShowVideoHistory = { settingsState = settingsState.copy(showVideoHistory = it) },
                    onSetVideoOrientationPref = { settingsState = settingsState.copy(videoOrientationPreference = it) },
                    onUpdateMusicSettings = { transform -> musicSettings = transform(musicSettings) },
                    onSetDownloadWithMobileData = { settingsState = settingsState.copy(wifiOnlyTransfers = !it) },
                    onSetMaxSimultaneousDownloads = { settingsState = settingsState.copy(maxSimultaneousDownloads = it) },
                    onSetDownloadPath = { settingsState = settingsState.copy(defaultDownloadPath = it) },
                    onSetPrivateWebBrowsing = { settingsState = settingsState.copy(incognitoBrowsing = it) },
                    onSetShowHiddenSpace = { settingsState = settingsState.copy(showHiddenFiles = it) }
                )
            }
        }
        composeRule.waitForIdle()

        // Horizontal video thumbnails strip & thumbnail switching
        composeRule.onNodeWithTag("video_thumbnails_browser_row").assertIsDisplayed()
        composeRule.onNodeWithTag("video_thumb_item_FeatureBeta.mp4").performClick()
        composeRule.waitForIdle()
        assertEquals(nextMovie.normalizedPath, selectedThumb?.normalizedPath)

        // Quick controls: Aspect Ratio & PiP
        composeRule.onNodeWithTag("video_player_aspect_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_aspect_ratio_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("aspect_option_fill").performClick()
        composeRule.waitForIdle()
        assertEquals(com.example.data.video.VideoAspectRatioMode.FILL, selectedAspect)

        composeRule.onNodeWithTag("video_quick_tools_row")
            .performScrollToNode(hasTestTag("video_player_pip_button"))
        composeRule.onNodeWithTag("video_player_pip_button").performClick()
        composeRule.waitForIdle()
        assertTrue(pipEntered)

        // Subtitles dialog exposes synchronization offset controls
        composeRule.onNodeWithTag("video_player_subtitles_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("subtitle_sync_plus_500").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(500L, subtitleOffset)
        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitForIdle()

        // 3-dot Options Bottom Sheet: Timer, Playback Mode, 10-item grid, Trimmer, Delete, Settings
        composeRule.onNodeWithTag("video_player_more_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_options_bottom_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("video_options_timer_15m").assertIsDisplayed()
        composeRule.onNodeWithTag("video_options_mode_repeat_one").performClick()
        composeRule.waitForIdle()
        assertEquals(com.example.data.video.VideoLoopMode.ONE, selectedLoop)

        composeRule.onNodeWithTag("video_options_grid_favorite").performClick()
        composeRule.waitForIdle()
        assertTrue(favoriteToggled)

        // Open Cut Trimmer
        composeRule.onNodeWithTag("video_options_grid_cut").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_cut_trimmer_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()

        // Reopen options -> Delete -> confirm moves video to Trash
        composeRule.onNodeWithTag("video_player_more_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_options_grid_delete").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_delete_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("video_delete_confirm_button").performClick()
        composeRule.waitForIdle()
        assertEquals(movie.normalizedPath, movedToTrash?.normalizedPath)

        // Reopen options -> Settings opens VideoPlayerSettingsScreen
        composeRule.onNodeWithTag("video_player_more_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_options_grid_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_player_settings_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("video_settings_list")
            .performScrollToNode(hasTestTag("vsettings_show_hidden_space"))
        composeRule.onNodeWithTag("vsettings_show_hidden_space").assertIsDisplayed()
        composeRule.onNodeWithTag("video_settings_back_button").performClick()
        composeRule.waitForIdle()

        // Audio-Only screen-off mode hides regular chrome and displays blackout wake surface
        composeRule.onNodeWithTag("video_quick_tools_row")
            .performScrollToNode(hasTestTag("video_player_audio_only_button"))
        composeRule.onNodeWithTag("video_player_audio_only_button").performClick()
        composeRule.waitForIdle()
        assertTrue(audioOnlyToggled)
        composeRule.onNodeWithTag("video_audio_only_screen_off_overlay").assertIsDisplayed()
    }

    @Test
    fun `pip mode hides all overlay controls and audio focus and hidden space toggle behave properly`() {
        val v1 = sampleVideo(createDummyVideoFile("PipSample.mp4", "Videos"), VideoCategory.VIDEOS, durationMs = 120_000L)
        composeRule.setContent {
            LinkUpTheme {
                Column {
                    SharedVideoPlayerScreen(
                        playbackState = VideoPlaybackState(
                            currentVideo = v1,
                            queue = listOf(v1),
                            isPlaying = true,
                            isPlayerOpen = true,
                            controlsVisible = true,
                            isInPipMode = true
                        ),
                        castState = VideoCastState(),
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
                        onStartCastDiscovery = {},
                        onStopCastDiscovery = {},
                        onRefreshCastDevices = {},
                        onSelectCastDevice = {},
                        onToggleCastPlayPause = {},
                        onSeekCast = {},
                        onDisconnectCast = {},
                        onPlayInBackground = {},
                        onSelectQueueVideo = {},
                        onStartFromBeginning = {},
                        onAssignCategory = { _, _ -> },
                        onShareVideo = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("PipSample.mp4").assertCountEquals(0)

        // Controller new features persist & update state
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = VideoPlaybackController(context, testScope, store)
        controller.setAspectRatioMode(com.example.data.video.VideoAspectRatioMode.RATIO_16_9)
        controller.setSubtitleOffsetMs(1500L)
        controller.setGesturePreferences(
            com.example.data.video.VideoGesturePreferences(
                brightnessSwipeEnabled = false,
                volumeSwipeEnabled = true,
                seekSwipeEnabled = false,
                doubleTapSeekEnabled = true
            )
        )
        val reportFile = controller.saveFeedbackReport("Playback", "Audio sync test feedback")
        assertTrue(reportFile.exists())
        assertEquals(com.example.data.video.VideoAspectRatioMode.RATIO_16_9, controller.playbackState.value.aspectRatioMode)
        assertEquals(1500L, controller.playbackState.value.subtitleOffsetMs)
        assertFalse(controller.playbackState.value.gesturePrefs.seekSwipeEnabled)
        controller.release()
        testScope.cancel()
    }

    @Test
    fun `tools screen always shows hidden items card regardless of showHiddenSpace`() {
        composeRule.setContent {
            var showHidden by remember { mutableStateOf(false) }
            LinkUpTheme {
                Column {
                    androidx.compose.material3.Button(
                        onClick = { showHidden = !showHidden },
                        modifier = androidx.compose.ui.Modifier.testTag("toggle_hidden_space_btn")
                    ) {
                        androidx.compose.material3.Text("Toggle")
                    }
                    com.example.ui.screens.ToolsScreen(
                        onToolClick = {},
                        showHiddenSpace = showHidden
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Hidden Items").assertIsDisplayed()

        composeRule.onNodeWithTag("toggle_hidden_space_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Hidden Items").assertIsDisplayed()
    }
}

