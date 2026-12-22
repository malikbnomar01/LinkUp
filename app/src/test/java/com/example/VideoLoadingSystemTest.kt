package com.example

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.video.VideoCastState
import com.example.data.video.VideoCategory
import com.example.data.video.VideoLibraryPermissionState
import com.example.data.video.VideoLibraryStore
import com.example.data.video.VideoPlaybackState
import com.example.data.video.VideoUiState
import com.example.ui.screens.videos.VideosHubScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import com.example.video.VideoPlaybackController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class VideoLoadingSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var app: Application
    private lateinit var database: AppDatabase
    private lateinit var store: VideoLibraryStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        app = context.applicationContext as Application
        database = AppDatabase.getDatabase(context)
        store = VideoLibraryStore(context, database.videoMetadataDao(), database.indexedFileDao())
        runBlocking {
            database.videoMetadataDao().clearAll()
            database.indexedFileDao().clearAll()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        runBlocking {
            database.videoMetadataDao().clearAll()
            database.indexedFileDao().clearAll()
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun videoColumns() = arrayOf(
        MediaStore.Video.Media._ID,
        MediaStore.Video.Media.DISPLAY_NAME,
        MediaStore.Video.Media.DATA,
        MediaStore.Video.Media.SIZE,
        MediaStore.Video.Media.DATE_MODIFIED,
        MediaStore.Video.Media.DATE_ADDED,
        MediaStore.Video.Media.DURATION,
        MediaStore.Video.Media.MIME_TYPE,
        MediaStore.Video.Media.WIDTH,
        MediaStore.Video.Media.HEIGHT,
        MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
        MediaStore.Video.Media.RELATIVE_PATH,
        MediaStore.Video.Media.IS_PENDING,
        MediaStore.Video.Media.VOLUME_NAME
    )

    private fun registerVideoProvider(
        queryCounter: AtomicInteger = AtomicInteger(0),
        onQuery: (Uri) -> Cursor?
    ) {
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
                ): Cursor? {
                    if (!uri.toString().contains("video")) return null
                    queryCounter.incrementAndGet()
                    return onQuery(uri)
                }
                override fun getType(uri: Uri): String? = null
                override fun insert(uri: Uri, values: ContentValues?): Uri? = null
                override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
                override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
            }
        )
    }

    private suspend fun awaitControllerIdle(controller: VideoPlaybackController, timeoutMs: Long = 5000L) {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val state = controller.libraryState.value
            if (state.hasLoadedOnce && !state.isLoading && !state.isRefreshing) return
            delay(25L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `single MediaStore scan populates Films Videos and Shorts accurately with null safety and SD card URIs`() = runBlocking {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_VIDEO)
        val queries = AtomicInteger(0)

        registerVideoProvider(queries) {
            MatrixCursor(videoColumns()).apply {
                // Short (<= 4 min): 2:00
                addRow(arrayOf<Any?>(1L, "ShortClip.mp4", "/storage/emulated/0/DCIM/ShortClip.mp4", 4_000_000L, 1_720_000_100L, 1_720_000_100L, 120_000L, "video/mp4", 1080, 1920, "Camera", "DCIM/", 0, MediaStore.VOLUME_EXTERNAL_PRIMARY))
                // Video (> 4 min and <= 35 min): 15:00
                addRow(arrayOf<Any?>(2L, "MidVideo.mp4", "/storage/emulated/0/Movies/MidVideo.mp4", 55_000_000L, 1_720_000_200L, 1_720_000_200L, 900_000L, "video/mp4", 1920, 1080, "Movies", "Movies/", 0, MediaStore.VOLUME_EXTERNAL_PRIMARY))
                // Film (> 35 min): 50:00 on SD card volume
                addRow(arrayOf<Any?>(3L, "SdFeature.mkv", "/storage/1234-ABCD/Movies/SdFeature.mkv", 900_000_000L, 1_720_000_300L, 1_720_000_300L, 3_000_000L, "video/x-matroska", 1920, 1080, "Movies", "Movies/", 0, "1234-abcd"))
                // Pending video must be excluded
                addRow(arrayOf<Any?>(4L, "Pending.mp4", "/storage/emulated/0/DCIM/Pending.mp4", 1_000_000L, 1_720_000_400L, 1_720_000_400L, 30_000L, "video/mp4", 1080, 1920, "Camera", "DCIM/", 1, MediaStore.VOLUME_EXTERNAL_PRIMARY))
                // Nullable fields must NOT crash
                addRow(arrayOf<Any?>(5L, null, null, null, null, 1_720_000_500L, null, null, null, null, null, null, null, null))
            }
        }

        val scanResult = store.scanDeviceVideosFast()
        assertEquals(1, queries.get())
        assertNull(scanResult.errorMessage)
        assertEquals(4, scanResult.videos.size)

        val shorts = scanResult.videos.filter { it.category == VideoCategory.SHORTS }
        val regular = scanResult.videos.filter { it.category == VideoCategory.VIDEOS }
        val films = scanResult.videos.filter { it.category == VideoCategory.FILMS }

        assertEquals(2, shorts.size) // ShortClip.mp4 + nullable Video_5.mp4 (duration 0)
        assertEquals(listOf("MidVideo.mp4"), regular.map { it.name })
        assertEquals(listOf("SdFeature.mkv"), films.map { it.name })

        // Verify SD card video keeps its true volume content URI when available
        val sdFilm = films.first()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            assertTrue(sdFilm.contentUriString.orEmpty().contains("1234-abcd"))
        }
    }

    @Test
    fun `denied permission stops loading immediately with empty list and no error hang`() = runBlocking {
        Shadows.shadowOf(app).denyPermissions(
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            Manifest.permission.READ_EXTERNAL_STORAGE
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = VideoPlaybackController(context, scope, store)
        try {
            controller.refreshOnOpenOrResume()
            awaitControllerIdle(controller)

            val st = controller.libraryState.value
            assertFalse(st.isLoading)
            assertFalse(st.isRefreshing)
            assertTrue(st.hasLoadedOnce)
            assertFalse(st.permissionState.hasPermission)
            assertTrue(st.allVideos.isEmpty())
            assertNull(st.errorMessage)
        } finally {
            controller.release()
            scope.cancel()
        }
    }

    @Test
    fun `partial Android 14 visual permission is recognized and allows loading selected videos`() = runBlocking {
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.READ_MEDIA_VIDEO)
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        registerVideoProvider {
            MatrixCursor(videoColumns()).apply {
                addRow(arrayOf<Any?>(11L, "SelectedClip.mp4", "/storage/emulated/0/DCIM/SelectedClip.mp4", 2_000_000L, 1_720_000_100L, 1_720_000_100L, 300_000L, "video/mp4", 1280, 720, "Camera", "DCIM/", 0, MediaStore.VOLUME_EXTERNAL_PRIMARY))
            }
        }

        val scan = store.scanDeviceVideosFast()
        assertTrue(scan.permissionState.hasPermission)
        assertTrue(scan.permissionState.hasPartialAccessOnly)
        assertEquals(1, scan.videos.size)
        assertEquals("SelectedClip.mp4", scan.videos.first().name)
    }

    @Test
    fun `empty device library finishes scanning and displays empty state without spinner`() {
        val state = VideoUiState(
            allVideos = emptyList(),
            films = emptyList(),
            regularVideos = emptyList(),
            shorts = emptyList(),
            isLoading = false,
            hasLoadedOnce = true,
            permissionState = VideoLibraryPermissionState(hasPermission = true)
        )

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                VideosHubScreen(
                    libraryState = state,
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
                    onShareVideo = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("videos_empty_state").assertIsDisplayed()
        composeRule.onNodeWithText("No videos found").assertIsDisplayed()
    }

    @Test
    fun `error state displays actual error message and Retry recovers cleanly`() = runBlocking {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_VIDEO)
        var shouldThrow = true
        registerVideoProvider {
            if (shouldThrow) throw RuntimeException("MediaStore disk unavailable")
            MatrixCursor(videoColumns()).apply {
                addRow(arrayOf<Any?>(21L, "Recovered.mp4", "/storage/emulated/0/Movies/Recovered.mp4", 12_000_000L, 1_720_000_900L, 1_720_000_900L, 480_000L, "video/mp4", 1920, 1080, "Movies", "Movies/", 0, MediaStore.VOLUME_EXTERNAL_PRIMARY))
            }
        }

        val failedScan = store.scanDeviceVideosFast()
        assertFalse(failedScan.errorMessage.isNullOrBlank())
        assertTrue(failedScan.errorMessage!!.contains("MediaStore disk unavailable"))

        var retryClicked = 0
        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                VideosHubScreen(
                    libraryState = VideoUiState(
                        isLoading = false,
                        hasLoadedOnce = true,
                        permissionState = failedScan.permissionState,
                        errorMessage = failedScan.errorMessage
                    ),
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
                    onRetry = { retryClicked++ }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("videos_error_state").assertIsDisplayed()
        composeRule.onNodeWithText("MediaStore disk unavailable").assertIsDisplayed()
        composeRule.onNodeWithTag("videos_retry_button").performClick()
        assertEquals(1, retryClicked)

        shouldThrow = false
        val recoveredScan = store.scanDeviceVideosFast()
        assertNull(recoveredScan.errorMessage)
        assertEquals(listOf("Recovered.mp4"), recoveredScan.videos.map { it.name })
    }

    @Test
    fun `refresh reflects newly added and deleted videos while switching tabs never rescans`() = runBlocking {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_VIDEO)
        val queries = AtomicInteger(0)
        val rows = mutableListOf(
            arrayOf<Any?>(31L, "Initial.mp4", "/storage/emulated/0/Movies/Initial.mp4", 10_000_000L, 1_720_000_100L, 1_720_000_100L, 600_000L, "video/mp4", 1920, 1080, "Movies", "Movies/", 0, MediaStore.VOLUME_EXTERNAL_PRIMARY)
        )
        registerVideoProvider(queries) {
            MatrixCursor(videoColumns()).apply {
                rows.forEach { addRow(it) }
            }
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = VideoPlaybackController(context, scope, store)
        try {
            controller.refreshOnOpenOrResume()
            awaitControllerIdle(controller)
            assertEquals(listOf("Initial.mp4"), controller.libraryState.value.regularVideos.map { it.name })
            val scansAfterInitial = queries.get()
            assertEquals(1, scansAfterInitial)

            // Re-calling refreshOnOpenOrResume when unchanged should keep session cache (no extra scan)
            controller.refreshOnOpenOrResume()
            awaitControllerIdle(controller)
            assertEquals(scansAfterInitial, queries.get())

            // Simulate adding a video & deleting the original, then pull-to-refresh
            rows.clear()
            rows.add(arrayOf<Any?>(32L, "AddedLater.mp4", "/storage/emulated/0/Movies/AddedLater.mp4", 20_000_000L, 1_720_000_200L, 1_720_000_200L, 700_000L, "video/mp4", 1920, 1080, "Movies", "Movies/", 0, MediaStore.VOLUME_EXTERNAL_PRIMARY))
            controller.onPullToRefresh()
            awaitControllerIdle(controller)
            assertEquals(listOf("AddedLater.mp4"), controller.libraryState.value.regularVideos.map { it.name })
            assertNotNull(controller.libraryState.value.allVideos.firstOrNull { it.name == "AddedLater.mp4" })

            // Verify switching tabs in VideosHubScreen never invokes onRefresh
            var refreshCalls = 0
            composeRule.setContent {
                LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                    VideosHubScreen(
                        libraryState = controller.libraryState.value,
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
                        onRefresh = { refreshCalls++ }
                    )
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("videos_tab_films").performClick()
            composeRule.onNodeWithTag("videos_tab_shorts").performClick()
            composeRule.onNodeWithTag("videos_tab_videos").performClick()
            composeRule.waitForIdle()
            assertEquals(0, refreshCalls)
        } finally {
            controller.release()
            scope.cancel()
        }
    }
}
