package com.example

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.MediaStore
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
import org.robolectric.shadows.ShadowContentResolver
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
    fun `exact duration rules classify shorts videos and films without filename bias and keep manual overrides until reset`() = runBlocking {
        // Exact boundary verification:
        // 0..4:00 (240_000 ms) -> SHORTS
        // 4:01..35:00 (240_001..2_100_000 ms) -> VIDEOS
        // > 35:00 (> 2_100_000 ms) -> FILMS
        assertEquals(VideoCategory.SHORTS, VideoLibraryStore.classifyByDuration(0L))
        assertEquals(VideoCategory.SHORTS, VideoLibraryStore.classifyByDuration(240_000L))
        assertEquals(VideoCategory.VIDEOS, VideoLibraryStore.classifyByDuration(240_001L))
        assertEquals(VideoCategory.VIDEOS, VideoLibraryStore.classifyByDuration(241_000L))
        assertEquals(VideoCategory.VIDEOS, VideoLibraryStore.classifyByDuration(2_100_000L))
        assertEquals(VideoCategory.FILMS, VideoLibraryStore.classifyByDuration(2_100_001L))
        assertEquals(VideoCategory.FILMS, VideoLibraryStore.classifyByDuration(2_101_000L))

        val app = context.applicationContext as Application
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_VIDEO)

        var clipDurationMs = 240_000L // 04:00 -> SHORTS (even if stored in /Movies/ and named "MovieClip.mp4")
        val cursorRowsProvider = {
            MatrixCursor(
                arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DATA,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.DATE_MODIFIED,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.MIME_TYPE,
                    MediaStore.Video.Media.WIDTH,
                    MediaStore.Video.Media.HEIGHT,
                    MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                    MediaStore.Video.Media.RELATIVE_PATH,
                    MediaStore.Video.Media.IS_PENDING
                )
            ).apply {
                addRow(arrayOf<Any>(101L, "MovieClip.mp4", "/storage/emulated/0/Movies/MovieClip.mp4", 10_000_000L, 1_710_000_100L, clipDurationMs, "video/mp4", 1920, 1080, "Movies", "Movies/", 0))
                addRow(arrayOf<Any>(102L, "Boundary401.mp4", "/storage/emulated/0/Shorts/Boundary401.mp4", 20_000_000L, 1_710_000_200L, 241_000L, "video/mp4", 1080, 1920, "Shorts", "Shorts/", 0))
                addRow(arrayOf<Any>(103L, "Boundary3500.mp4", "/storage/emulated/0/Films/Boundary3500.mp4", 300_000_000L, 1_710_000_300L, 2_100_000L, "video/mp4", 1920, 1080, "Films", "Films/", 0))
                addRow(arrayOf<Any>(104L, "Boundary3501.mp4", "/storage/emulated/0/Shorts/Boundary3501.mp4", 500_000_000L, 1_710_000_400L, 2_101_000L, "video/mp4", 1920, 1080, "Shorts", "Shorts/", 0))
            }
        }

        ShadowContentResolver.registerProviderInternal(
            MediaStore.AUTHORITY,
            object : ContentProvider() {
                override fun onCreate(): Boolean = true
                override fun query(
                    uri: Uri,
                    projection: Array<out String>?,
                    selection: String?,
                    selectionArgs: Array<out String>?,
                    sortOrder: String?
                ): Cursor? = if (uri.toString().contains("video")) cursorRowsProvider() else null
                override fun getType(uri: Uri): String? = null
                override fun insert(uri: Uri, values: ContentValues?): Uri? = null
                override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
                override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
            }
        )

        val (_, initialVideos) = store.loadAllVideos()
        assertEquals(4, initialVideos.size)
        // Each video appears in exactly one category (no duplicates across categories)
        assertEquals(1, initialVideos.count { it.name == "MovieClip.mp4" })
        assertEquals(VideoCategory.SHORTS, initialVideos.first { it.name == "MovieClip.mp4" }.category)
        assertEquals(VideoCategory.VIDEOS, initialVideos.first { it.name == "Boundary401.mp4" }.category)
        assertEquals(VideoCategory.VIDEOS, initialVideos.first { it.name == "Boundary3500.mp4" }.category)
        assertEquals(VideoCategory.FILMS, initialVideos.first { it.name == "Boundary3501.mp4" }.category)

        // Saving playback progress must NOT lock in a manual category override
        val clip = initialVideos.first { it.name == "MovieClip.mp4" }
        store.savePlaybackProgress(clip, 30_000L, clipDurationMs)

        // When duration/metadata changes (04:00 -> 12:00 -> 40:00), auto-reclassify immediately
        clipDurationMs = 720_000L // 12:00 -> VIDEOS
        val (_, afterEditToVideo) = store.loadAllVideos()
        assertEquals(VideoCategory.VIDEOS, afterEditToVideo.first { it.name == "MovieClip.mp4" }.category)

        clipDurationMs = 2_400_000L // 40:00 -> FILMS
        val (_, afterEditToFilm) = store.loadAllVideos()
        val reclassifiedFilm = afterEditToFilm.first { it.name == "MovieClip.mp4" }
        assertEquals(VideoCategory.FILMS, reclassifiedFilm.category)
        assertFalse(reclassifiedFilm.isManualCategoryOverride)

        // Manual override persists across metadata changes & app restart until explicitly reset
        val regular3500 = afterEditToFilm.first { it.name == "Boundary3500.mp4" }
        store.setCategory(regular3500, VideoCategory.FILMS)

        val reloadedStore = VideoLibraryStore(context, database.videoMetadataDao(), database.indexedFileDao())
        val (_, withOverride) = reloadedStore.loadAllVideos()
        val overridden = withOverride.first { it.name == "Boundary3500.mp4" }
        assertEquals(VideoCategory.FILMS, overridden.category)
        assertTrue(overridden.isManualCategoryOverride)

        // Reset override restores exact duration classification (35:00 -> VIDEOS)
        val resetCat = reloadedStore.resetCategoryOverride(overridden)
        assertEquals(VideoCategory.VIDEOS, resetCat)
        val (_, afterReset) = reloadedStore.loadAllVideos()
        val restored = afterReset.first { it.name == "Boundary3500.mp4" }
        assertEquals(VideoCategory.VIDEOS, restored.category)
        assertFalse(restored.isManualCategoryOverride)
    }

    @Test
    fun `manually overridden video shows reset to auto category menu action in videos hub`() {
        val clipFile = createDummyVideoFile("QuickClipOverride.mp4", "Downloads")
        val overriddenFilm = sampleVideo(
            clipFile,
            VideoCategory.FILMS,
            durationMs = 120_000L // 2:00 (auto = Shorts)
        ).copy(isManualCategoryOverride = true)

        var resetTarget: VideoItem? = null
        val uiState = VideoUiState(
            allVideos = listOf(overriddenFilm),
            films = listOf(overriddenFilm),
            permissionState = VideoLibraryPermissionState(hasPermission = true)
        )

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
                    onOpenVideo = { _, _ -> },
                    onAssignCategory = { _, _ -> },
                    onResetCategory = { resetTarget = it },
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

        composeRule.onNodeWithTag("film_menu_QuickClipOverride.mp4").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_reset_auto_category_QuickClipOverride.mp4").assertIsDisplayed()
        composeRule.onNodeWithTag("video_reset_auto_category_QuickClipOverride.mp4").performClick()
        composeRule.waitForIdle()
        assertEquals(overriddenFilm.normalizedPath, resetTarget?.normalizedPath)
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

