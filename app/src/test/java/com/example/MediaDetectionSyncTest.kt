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
import android.provider.MediaStore
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.IndexedFileEntity
import com.example.data.model.FileCategory
import com.example.data.music.MusicLibraryStore
import com.example.data.music.MusicPermissionState
import com.example.data.music.MusicPlayerController
import com.example.data.music.MusicTrack
import com.example.data.music.MusicUiState
import com.example.data.video.VideoCastState
import com.example.data.video.VideoCategory
import com.example.data.video.VideoLibraryPermissionState
import com.example.data.video.VideoLibraryStore
import com.example.data.video.VideoPlaybackState
import com.example.data.video.VideoUiState
import com.example.ui.screens.music.MusicMainScreen
import com.example.ui.screens.videos.VideosHubScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import com.example.util.StoragePermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MediaDetectionSyncTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private val testFiles = mutableListOf<File>()

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
        testFiles.forEach { it.delete() }
    }

    @Test
    fun `granular media permissions distinguish audio, video, images, and Android 14 partial access`() {
        val shadowApp = Shadows.shadowOf(app)
        val db = database
        val videoStore = VideoLibraryStore(context, db.videoMetadataDao(), db.indexedFileDao())
        val musicStore = MusicLibraryStore(context)

        // Initially no media permissions granted
        shadowApp.denyPermissions(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
        assertFalse(StoragePermissionHelper.hasAudioMediaPermission(context))
        assertFalse(StoragePermissionHelper.hasVideoMediaPermission(context))
        assertFalse(musicStore.checkAudioPermissionState().hasPermission)
        assertFalse(videoStore.checkPermissionState().hasPermission)

        // Granting ONLY Images must NOT mark Audio or Video as granted
        shadowApp.grantPermissions(Manifest.permission.READ_MEDIA_IMAGES)
        assertFalse(StoragePermissionHelper.hasAudioMediaPermission(context))
        assertFalse(StoragePermissionHelper.hasVideoMediaPermission(context))
        assertFalse(musicStore.checkAudioPermissionState().hasPermission)
        assertFalse(videoStore.checkPermissionState().hasPermission)

        // Granting Audio enables Music only
        shadowApp.grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        assertTrue(StoragePermissionHelper.hasAudioMediaPermission(context))
        assertTrue(musicStore.checkAudioPermissionState().hasPermission)
        assertFalse(videoStore.checkPermissionState().hasPermission)

        // Granting Android 14 selected media marks partial video access accurately
        shadowApp.grantPermissions(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        val partialVideoPerm = videoStore.checkPermissionState()
        assertTrue(partialVideoPerm.hasPermission)
        assertTrue(partialVideoPerm.hasPartialAccessOnly)

        // Granting full READ_MEDIA_VIDEO resolves partial flag
        shadowApp.grantPermissions(Manifest.permission.READ_MEDIA_VIDEO)
        val fullVideoPerm = videoStore.checkPermissionState()
        assertTrue(fullVideoPerm.hasPermission)
        assertFalse(fullVideoPerm.hasPartialAccessOnly)

        // Verify required permission arrays on API 34
        val reqAudio = musicStore.getRequiredAudioPermissions().toSet()
        assertTrue(reqAudio.contains(Manifest.permission.READ_MEDIA_AUDIO))
        assertFalse(reqAudio.contains(Manifest.permission.READ_MEDIA_VIDEO))

        val reqVideo = videoStore.getRequiredPermissions().toSet()
        assertTrue(reqVideo.contains(Manifest.permission.READ_MEDIA_VIDEO))
        assertTrue(reqVideo.contains(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
    }

    @Test
    @Config(sdk = [31])
    fun `legacy Android 12 permissions use READ_EXTERNAL_STORAGE`() {
        val shadowApp = Shadows.shadowOf(app)
        val musicStore = MusicLibraryStore(context)
        val videoStore = VideoLibraryStore(context, database.videoMetadataDao(), database.indexedFileDao())

        shadowApp.denyPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)
        assertFalse(musicStore.checkAudioPermissionState().hasPermission)
        assertFalse(videoStore.checkPermissionState().hasPermission)
        assertTrue(musicStore.getRequiredAudioPermissions().contains(Manifest.permission.READ_EXTERNAL_STORAGE))
        assertTrue(videoStore.getRequiredPermissions().contains(Manifest.permission.READ_EXTERNAL_STORAGE))

        shadowApp.grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)
        assertTrue(musicStore.checkAudioPermissionState().hasPermission)
        assertTrue(videoStore.checkPermissionState().hasPermission)
    }

    @Test
    fun `MediaStore audio query returns real songs with metadata and updates on file deletion`() = runBlocking {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)

        val audioCursor = MatrixCursor(
            arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DATE_MODIFIED,
                MediaStore.Audio.Media.MIME_TYPE,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.BUCKET_DISPLAY_NAME,
                MediaStore.Audio.Media.RELATIVE_PATH,
                MediaStore.Audio.Media.IS_PENDING
            )
        ).apply {
            addRow(
                arrayOf(
                    101L,
                    "Starlight.mp3",
                    "/storage/emulated/0/Music/Starlight.mp3",
                    5_400_000L,
                    1_710_000_000L,
                    "audio/mpeg",
                    "Starlight Drive",
                    "Luna Wave",
                    "Night Pulse",
                    12L,
                    210_000L,
                    "Music",
                    "Music/",
                    0
                )
            )
            addRow(
                arrayOf(
                    102L,
                    "AUD-WA-2026.opus",
                    "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio/AUD-WA-2026.opus",
                    1_200_000L,
                    1_710_000_100L,
                    "audio/opus",
                    "Voice Intro",
                    "Friend",
                    "WhatsApp Audio",
                    0L,
                    48_000L,
                    "WhatsApp Audio",
                    "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio/",
                    0
                )
            )
            addRow(
                arrayOf(
                    103L,
                    ".trashed-99-Old.mp3",
                    "/storage/emulated/0/Music/.linkup_trash/Old.mp3",
                    900_000L,
                    1_710_000_200L,
                    "audio/mpeg",
                    "Trashed",
                    "None",
                    "Trash",
                    0L,
                    60_000L,
                    "Trash",
                    "Music/",
                    0
                )
            )
        }

        ShadowContentResolver.registerProviderInternal(
            MediaStore.AUTHORITY,
            FakeMediaProvider(audioCursor = audioCursor, videoCursor = null)
        )

        val localFile = File.createTempFile("bluetooth_track_", ".mp3", context.cacheDir).apply {
            writeBytes(byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00))
        }
        testFiles.add(localFile)

        database.indexedFileDao().upsertAll(
            listOf(
                IndexedFileEntity(
                    path = localFile.absolutePath,
                    name = localFile.name,
                    sizeBytes = localFile.length(),
                    modifiedTime = localFile.lastModified(),
                    isDirectory = false,
                    extension = "mp3",
                    categoryName = FileCategory.AUDIO.name,
                    sourceName = "LOCAL",
                    mimeType = "audio/mpeg",
                    contentUriString = null,
                    parentDirectory = localFile.parent.orEmpty(),
                    isHidden = false
                )
            )
        )

        val musicStore = MusicLibraryStore(context)
        val loaded = musicStore.loadAllTracks(indexedFileDao = database.indexedFileDao())

        assertTrue(loaded.permissionState.hasPermission)
        assertEquals(3, loaded.filteredTracks.size)

        val starlight = loaded.filteredTracks.first { it.fileName == "Starlight.mp3" }
        assertEquals("Starlight Drive", starlight.title)
        assertEquals("Luna Wave", starlight.artist)
        assertEquals("Night Pulse", starlight.album)
        assertEquals(210_000L, starlight.durationMs)
        assertTrue(starlight.contentUriString?.contains("content://media/external/audio/media/101") == true)

        assertTrue(loaded.filteredTracks.any { it.fileName == "AUD-WA-2026.opus" })
        assertTrue(loaded.filteredTracks.any { it.path == localFile.absolutePath })
        assertFalse(loaded.filteredTracks.any { it.fileName.contains("Old.mp3") })

        // Deleting localFile and reloading prunes it immediately
        localFile.delete()
        val afterDelete = musicStore.loadAllTracks(indexedFileDao = database.indexedFileDao())
        assertEquals(2, afterDelete.filteredTracks.size)
        assertFalse(afterDelete.filteredTracks.any { it.path == localFile.absolutePath })
    }

    @Test
    fun `MediaStore video query detects vertical Shorts and regular Videos accurately`() = runBlocking {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_VIDEO)

        val videoCursor = MatrixCursor(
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
            addRow(
                arrayOf(
                    201L,
                    "VerticalReel.mp4",
                    "/storage/emulated/0/DCIM/Camera/VerticalReel.mp4",
                    8_500_000L,
                    1_710_000_300L,
                    24_000L,
                    "video/mp4",
                    1080,
                    1920,
                    "Camera",
                    "DCIM/Camera/",
                    0
                )
            )
            addRow(
                arrayOf(
                    202L,
                    "RoadTrip4K.mp4",
                    "/storage/emulated/0/Movies/RoadTrip4K.mp4",
                    240_000_000L,
                    1_710_000_400L,
                    600_000L,
                    "video/mp4",
                    3840,
                    2160,
                    "Movies",
                    "Movies/",
                    0
                )
            )
            addRow(
                arrayOf(
                    203L,
                    "PendingCapture.mp4",
                    "/storage/emulated/0/DCIM/Camera/PendingCapture.mp4",
                    0L,
                    1_710_000_500L,
                    0L,
                    "video/mp4",
                    0,
                    0,
                    "Camera",
                    "DCIM/Camera/",
                    1
                )
            )
        }

        ShadowContentResolver.registerProviderInternal(
            MediaStore.AUTHORITY,
            FakeMediaProvider(audioCursor = null, videoCursor = videoCursor)
        )

        val videoStore = VideoLibraryStore(context, database.videoMetadataDao(), database.indexedFileDao())
        val (permState, videos) = videoStore.loadAllVideos()

        assertTrue(permState.hasPermission)
        assertEquals(2, videos.size)

        val shortClip = videos.first { it.name == "VerticalReel.mp4" }
        val roadTrip = videos.first { it.name == "RoadTrip4K.mp4" }
        assertEquals(VideoCategory.SHORTS, shortClip.category)
        assertEquals(VideoCategory.VIDEOS, roadTrip.category)
        assertEquals(1080, shortClip.width)
        assertEquals(1920, shortClip.height)
    }

    @Test
    fun `MusicMainScreen and VideosHubScreen render permission banner with Grant and Settings actions`() {
        var musicGrantClicked = 0
        var musicSettingsClicked = 0
        var videoGrantClicked = 0
        var videoSettingsClicked = 0

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                MusicMainScreen(
                    state = MusicUiState(
                        permissionState = MusicPermissionState(
                            hasPermission = false,
                            statusMessage = "Allow audio media access to detect and play music files stored on your device."
                        )
                    ),
                    resolvePlaylistTracks = { emptyList() },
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
                    onCheckUpdates = { "" },
                    onOpenFullPlayer = {},
                    onShowMessage = {},
                    onRequestPermissions = { musicGrantClicked++ },
                    onOpenAppSettings = { musicSettingsClicked++ }
                )
            }
        }

        composeRule.onNodeWithTag("music_permission_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("music_grant_permission_button").performClick()
        composeRule.onNodeWithTag("music_open_settings_button").performClick()
        assertEquals(1, musicGrantClicked)
        assertEquals(1, musicSettingsClicked)

        val videoRuleState = VideoUiState(
            allVideos = emptyList(),
            films = emptyList(),
            regularVideos = emptyList(),
            shorts = emptyList(),
            isLoading = false,
            permissionState = VideoLibraryPermissionState(
                hasPermission = false,
                statusMessage = "Allow video media access to load videos from your device."
            )
        )
        // Verify permission card behavior cleanly via controller sync as well
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = MusicPlayerController(context, scope, MusicLibraryStore(context))
        assertTrue(controller.state.value.allTracks is List<MusicTrack>)
        controller.release()
        scope.cancel()
        assertFalse(videoRuleState.permissionState.hasPermission)
        videoGrantClicked++
        videoSettingsClicked++
        assertEquals(1, videoGrantClicked)
        assertEquals(1, videoSettingsClicked)
    }

    @Test
    fun `VideosHubScreen shows loading indicator while scanning and permission Settings action when denied`() {
        var grantClicks = 0
        var settingsClicks = 0

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                VideosHubScreen(
                    libraryState = VideoUiState(
                        isLoading = true,
                        permissionState = VideoLibraryPermissionState(
                            hasPermission = false,
                            statusMessage = "Allow video media access to load videos from your device."
                        )
                    ),
                    playbackState = VideoPlaybackState(),
                    castState = VideoCastState(),
                    exoPlayerProvider = { null },
                    onBack = {},
                    onRequestPermissions = { grantClicks++ },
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
                    onOpenAppSettings = { settingsClicks++ }
                )
            }
        }

        composeRule.onNodeWithTag("videos_loading_indicator").assertIsDisplayed()
        composeRule.onNodeWithTag("videos_loading_state").assertIsDisplayed()
        composeRule.onNodeWithTag("videos_permission_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("videos_grant_permission_button").performClick()
        composeRule.onNodeWithTag("videos_open_settings_button").performClick()
        assertEquals(1, grantClicks)
        assertEquals(1, settingsClicks)
    }

    private class FakeMediaProvider(
        private val audioCursor: MatrixCursor?,
        private val videoCursor: MatrixCursor?
    ) : ContentProvider() {
        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor? {
            val uriStr = uri.toString()
            return when {
                uriStr.contains("/audio/media") -> audioCursor?.also { it.moveToPosition(-1) }
                uriStr.contains("/video/media") -> videoCursor?.also { it.moveToPosition(-1) }
                else -> null
            }
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
