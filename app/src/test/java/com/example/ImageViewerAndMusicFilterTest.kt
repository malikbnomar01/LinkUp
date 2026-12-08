package com.example

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.gallery.GalleryImage
import com.example.data.gallery.GalleryImageInfo
import com.example.data.local.AppDatabase
import com.example.data.model.FavoriteItem
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.music.MusicFormatPolicy
import com.example.data.music.MusicLibraryStore
import com.example.data.music.MusicPlayerController
import com.example.data.music.MusicSettingsState
import com.example.data.music.MusicTrack
import com.example.data.video.VideoLibraryStore
import com.example.ui.components.FileActionSheet
import com.example.ui.components.ImageOpenWithDialog
import com.example.ui.screens.gallery.GalleryViewerOverlay
import com.example.ui.screens.quickaccess.DownloadsScreen
import com.example.ui.screens.quickaccess.FavoritesScreen
import com.example.ui.theme.LinkUpTheme
import com.example.util.CompatibleImageApp
import com.example.util.ImageIntentHelper
import com.example.util.ShareActionResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ImageViewerAndMusicFilterTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        MusicFormatPolicy.clearVideoProbeCache()
        ShadowMediaMetadataRetriever.reset()
        tempDir = File(context.cacheDir, "img_music_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        MusicFormatPolicy.clearVideoProbeCache()
        ShadowMediaMetadataRetriever.reset()
        tempDir.deleteRecursively()
    }

    private fun writeRealPng(name: String, width: Int = 24, height: Int = 18): File {
        val file = File(tempDir, name)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.CYAN)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }

    @Test
    fun galleryViewerAndFileMenusExposeOpenWithAndLaunchExplicitExternalAppWithoutOverridingDefault() {
        val imageFile = writeRealPng("sunset_photo.png")
        val siblingFile = writeRealPng("mountain_view.png")
        val galleryImg = ImageIntentHelper.fileItemToGalleryImage(
            FileItem(
                id = imageFile.absolutePath,
                name = imageFile.name,
                path = imageFile.absolutePath,
                sizeBytes = imageFile.length(),
                modifiedTime = imageFile.lastModified(),
                isDirectory = false,
                extension = "png",
                category = FileCategory.IMAGES,
                mimeType = "image/png",
                parentDirectory = tempDir.absolutePath
            )
        )
        val siblingImg = ImageIntentHelper.fileItemToGalleryImage(
            FileItem(
                id = siblingFile.absolutePath,
                name = siblingFile.name,
                path = siblingFile.absolutePath,
                sizeBytes = siblingFile.length(),
                modifiedTime = siblingFile.lastModified(),
                isDirectory = false,
                extension = "png",
                category = FileCategory.IMAGES,
                mimeType = "image/png",
                parentDirectory = tempDir.absolutePath
            )
        )

        var viewerOpenWithClicked: GalleryImage? = null
        composeRule.setContent {
            LinkUpTheme {
                GalleryViewerOverlay(
                    images = listOf(galleryImg, siblingImg),
                    initialIndex = 0,
                    onClose = {},
                    onToggleFavorite = {},
                    onShare = {},
                    onDelete = {},
                    onResolveInfo = { img ->
                        GalleryImageInfo(
                            image = img,
                            fileName = img.name,
                            formattedSize = "1 KB",
                            sizeBytes = img.sizeBytes,
                            resolutionText = "24 x 18",
                            dateTimeText = "Now",
                            storageLocation = tempDir.absolutePath,
                            mimeType = "image/png"
                        )
                    },
                    onOpenWith = { viewerOpenWithClicked = it }
                )
            }
        }

        composeRule.onNodeWithTag("viewer_more_button").performClick()
        composeRule.onNodeWithTag("viewer_open_with_menu_item").assertIsDisplayed().performClick()
        assertEquals(galleryImg.path, viewerOpenWithClicked?.path)

        // Register a mock external image viewer in ShadowPackageManager and verify query + explicit launch
        val shadowPm = Shadows.shadowOf(context.packageManager)
        val extComponent = android.content.ComponentName("com.external.gallery", "com.external.gallery.ViewerActivity")
        val extActivityInfo = ActivityInfo().apply {
            packageName = extComponent.packageName
            name = extComponent.className
            exported = true
        }
        val extResolveInfo = ResolveInfo().apply {
            activityInfo = extActivityInfo
            nonLocalizedLabel = "External Photo Viewer"
        }
        val viewImageFilter = IntentFilter(Intent.ACTION_VIEW).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addDataScheme("content")
            addDataType("image/*")
        }
        @Suppress("DEPRECATION")
        shadowPm.addActivityIfNotPresent(extComponent)
        @Suppress("DEPRECATION")
        shadowPm.addIntentFilterForActivity(extComponent, viewImageFilter)
        shadowPm.addResolveInfoForIntent(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse("content://com.example.fileprovider/external_files/test.png"), "image/png")
            },
            extResolveInfo
        )

        val shareableUri = ImageIntentHelper.resolveShareableImageUri(context, galleryImg)
        assertNotNull(shareableUri)
        val apps = ImageIntentHelper.queryCompatibleImageApps(context, shareableUri!!, "image/png")
        assertTrue(apps.any { it.packageName == "com.external.gallery" })
        assertTrue(apps.none { it.packageName == context.packageName })

        val chosen = apps.first { it.packageName == "com.external.gallery" }
        val launchRes = ImageIntentHelper.launchImageWithApp(context, shareableUri, "image/png", chosen)
        assertTrue(launchRes is ShareActionResult.Launched)
        val startedIntent = Shadows.shadowOf(context as android.app.Application).nextStartedActivity
        assertNotNull(startedIntent)
        assertEquals(Intent.ACTION_VIEW, startedIntent.action)
        assertEquals(extComponent, startedIntent.component)
        assertTrue((startedIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    }

    @Test
    fun openWithDialogDisplaysAppsAndDefaultSettingsButton() {
        val fakeApp = CompatibleImageApp(
            packageName = "org.foss.viewer",
            activityName = "org.foss.viewer.MainActivity",
            label = "FOSS Gallery",
            icon = ColorDrawable(Color.BLUE)
        )
        var pickedApp: CompatibleImageApp? = null
        var defaultSettingsClicked = false

        composeRule.setContent {
            LinkUpTheme {
                ImageOpenWithDialog(
                    fileName = "holiday.jpg",
                    imageUri = Uri.parse("content://example/holiday.jpg"),
                    mimeType = "image/jpeg",
                    onDismiss = {},
                    onSelectApp = { pickedApp = it },
                    onOpenDefaultSettings = { defaultSettingsClicked = true },
                    compatibleAppsOverride = listOf(fakeApp)
                )
            }
        }

        composeRule.onNodeWithTag("image_open_with_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("FOSS Gallery").assertIsDisplayed()
        composeRule.onNodeWithTag("open_with_default_settings_button").assertIsDisplayed().performClick()
        assertTrue(defaultSettingsClicked)

        composeRule.onNodeWithTag("open_with_app_org.foss.viewer").performClick()
        assertEquals("org.foss.viewer", pickedApp?.packageName)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun fileActionSheetFavoritesAndDownloadsMenusShowOpenWithForImages() {
        val imgFile = writeRealPng("portrait.png")
        val imgItem = FileItem(
            id = imgFile.absolutePath,
            name = imgFile.name,
            path = imgFile.absolutePath,
            sizeBytes = imgFile.length(),
            modifiedTime = imgFile.lastModified(),
            isDirectory = false,
            extension = "png",
            category = FileCategory.IMAGES,
            mimeType = "image/png",
            parentDirectory = tempDir.absolutePath
        )

        var sheetOpenWithCalled = false
        composeRule.setContent {
            LinkUpTheme {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                FileActionSheet(
                    fileItem = imgItem,
                    sheetState = sheetState,
                    onDismiss = {},
                    onOpen = {},
                    onShare = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onFavoriteToggle = {},
                    onMoveToVault = {},
                    onExtract = {},
                    onOpenWith = { sheetOpenWithCalled = true }
                )
            }
        }
        composeRule.onNodeWithTag("file_action_sheet_open_with").assertIsDisplayed().performClick()
        assertTrue(sheetOpenWithCalled)
    }

    @Test
    fun favoritesAndDownloadsThreeDotMenusExposeOpenWithOnlyForImages() {
        val imgFile = writeRealPng("fav_pic.png")
        val txtFile = File(tempDir, "notes.txt").apply { writeText("hello") }

        val favImage = FavoriteItem(
            normalizedPath = imgFile.absolutePath,
            path = imgFile.absolutePath,
            name = imgFile.name,
            parentPath = tempDir.absolutePath,
            isDirectory = false,
            sizeBytes = imgFile.length(),
            category = FileCategory.IMAGES,
            extension = "png",
            mimeType = "image/png",
            contentUriString = null,
            addedAt = System.currentTimeMillis(),
            modifiedTime = imgFile.lastModified(),
            isAvailable = true
        )
        val favDoc = FavoriteItem(
            normalizedPath = txtFile.absolutePath,
            path = txtFile.absolutePath,
            name = txtFile.name,
            parentPath = tempDir.absolutePath,
            isDirectory = false,
            sizeBytes = txtFile.length(),
            category = FileCategory.DOCUMENTS,
            extension = "txt",
            mimeType = "text/plain",
            contentUriString = null,
            addedAt = System.currentTimeMillis(),
            modifiedTime = txtFile.lastModified(),
            isAvailable = true
        )

        var favOpenWithTarget: FavoriteItem? = null
        composeRule.setContent {
            LinkUpTheme {
                FavoritesScreen(
                    favoriteItems = listOf(favImage, favDoc),
                    onOpenItem = {},
                    onShareItem = {},
                    onRemoveFavorite = {},
                    onRemoveSelected = {},
                    onBack = {},
                    onOpenWithItem = { favOpenWithTarget = it }
                )
            }
        }

        composeRule.onNodeWithTag("favorite_more_fav_pic.png").performClick()
        composeRule.onNodeWithTag("favorite_menu_open_with_fav_pic.png").assertIsDisplayed().performClick()
        assertEquals("fav_pic.png", favOpenWithTarget?.name)

        composeRule.onNodeWithTag("favorite_more_notes.txt").performClick()
        composeRule.onNodeWithTag("favorite_menu_open_with_notes.txt").assertDoesNotExist()
    }

    @Test
    fun downloadsThreeDotMenuExposesOpenWithForImages() {
        val imgFile = writeRealPng("dl_photo.png")
        val imgItem = FileItem(
            id = imgFile.absolutePath,
            name = imgFile.name,
            path = imgFile.absolutePath,
            sizeBytes = imgFile.length(),
            modifiedTime = imgFile.lastModified(),
            isDirectory = false,
            extension = "png",
            category = FileCategory.IMAGES,
            mimeType = "image/png",
            parentDirectory = tempDir.absolutePath
        )
        var dlOpenWith: FileItem? = null
        composeRule.setContent {
            LinkUpTheme {
                DownloadsScreen(
                    items = listOf(imgItem),
                    rootPath = tempDir.absolutePath,
                    currentPath = tempDir.absolutePath,
                    hasStoragePermission = true,
                    confirmBeforeDelete = true,
                    onRequestStoragePermission = {},
                    onRefresh = {},
                    onNavigateToFolder = {},
                    onNavigateUp = {},
                    onOpenItem = {},
                    onShareItem = {},
                    onRenameItem = { _, _ -> },
                    onMoveItem = { _, _ -> },
                    onCopyItem = { _, _ -> },
                    onDeleteItem = {},
                    onToggleFavorite = {},
                    getQuickFolders = { emptyList() },
                    listSubdirectories = { emptyList() },
                    onCreateFolder = { _, _ -> null },
                    onBack = {},
                    onOpenWithItem = { dlOpenWith = it }
                )
            }
        }

        composeRule.onNodeWithTag("download_more_dl_photo.png").performClick()
        composeRule.onNodeWithTag("download_menu_open_with_dl_photo.png").assertIsDisplayed().performClick()
        assertEquals("dl_photo.png", dlOpenWith?.name)
    }

    @Test
    fun incomingActionViewAndActionSendIntentsResolveImageWithoutModifyingFileAndManifestDeclaresFilters() {
        val imgFile = writeRealPng("shared_photo.png", 32, 24)
        val originalBytes = imgFile.readBytes().toList()

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.fromFile(imgFile), "image/png")
        }
        assertTrue(ImageIntentHelper.isIncomingImageIntent(context, viewIntent))
        val fromView = ImageIntentHelper.resolveGalleryImageFromIntent(context, viewIntent)
        assertNotNull(fromView)
        assertEquals("shared_photo.png", fromView?.name)
        assertEquals(32, fromView?.width)
        assertEquals(24, fromView?.height)

        val shareUri = ImageIntentHelper.resolveShareableImageUri(context, imgFile.absolutePath, null)
        assertNotNull(shareUri)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, shareUri)
        }
        assertTrue(ImageIntentHelper.isIncomingImageIntent(context, sendIntent))
        val fromSend = ImageIntentHelper.resolveGalleryImageFromIntent(context, sendIntent)
        assertNotNull(fromSend)
        assertEquals("shared_photo.png", fromSend?.name)

        // Ensure original image was not modified
        assertEquals(originalBytes, imgFile.readBytes().toList())

        // Verify AndroidManifest declares ACTION_VIEW and ACTION_SEND for image/* on MainActivity
        val pm = context.packageManager
        val resolvedView = pm.queryIntentActivities(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse("content://authority/pic.jpg"), "image/jpeg")
            },
            PackageManager.MATCH_DEFAULT_ONLY
        )
        assertTrue(resolvedView.any { it.activityInfo?.packageName == context.packageName })

        val resolvedSend = pm.queryIntentActivities(
            Intent(Intent.ACTION_SEND).apply { type = "image/jpeg" },
            PackageManager.MATCH_DEFAULT_ONLY
        )
        assertTrue(resolvedSend.any { it.activityInfo?.packageName == context.packageName })
    }

    @Test
    fun buildViewerListIncludesClickedFileAndFolderSiblingsPreservingSelectionIndex() {
        val first = writeRealPng("01_alpha.png")
        val second = writeRealPng("02_beta.png")
        val third = writeRealPng("03_gamma.png")
        val clicked = FileItem(
            id = second.absolutePath,
            name = second.name,
            path = second.absolutePath,
            sizeBytes = second.length(),
            modifiedTime = second.lastModified(),
            isDirectory = false,
            extension = "png",
            category = FileCategory.IMAGES,
            mimeType = "image/png",
            parentDirectory = tempDir.absolutePath
        )

        val (list, idx) = ImageIntentHelper.buildViewerListForFile(
            clickedFile = clicked,
            siblingCandidates = emptyList(),
            galleryImages = emptyList(),
            favoritePaths = emptySet()
        )
        assertEquals(listOf(first.name, second.name, third.name), list.map { it.name })
        assertEquals(1, idx)
    }

    @Test
    fun musicLibraryAllowsOnlyMp3Mp3HdWavDeduplicatesAndExcludesVideoTracks() = runBlocking {
        val store = MusicLibraryStore(context)

        val mp3File = File(tempDir, "01_song.mp3").apply { writeBytes(ByteArray(150_000)) }
        val mp3HdFile = File(tempDir, "02_master.mp3hd").apply { writeBytes(ByteArray(250_000)) }
        val wavFile = File(tempDir, "03_studio.wav").apply { writeBytes(ByteArray(300_000)) }
        val mixedVideoMp3 = File(tempDir, "04_music_video_muxed.mp3").apply { writeBytes(ByteArray(350_000)) }

        val unsupportedFiles = listOf(
            "bad.flac", "bad.m4a", "bad.aac", "bad.ogg", "bad.opus",
            "bad.wma", "bad.amr", "bad.mp4", "bad.mkv", "bad.mov"
        ).map { File(tempDir, it).apply { writeBytes(ByteArray(200_000)) } }

        // Simulate video track inside 04_music_video_muxed.mp3 via Robolectric retriever shadow
        ShadowMediaMetadataRetriever.addMetadata(
            mixedVideoMp3.absolutePath,
            MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO,
            "yes"
        )
        ShadowMediaMetadataRetriever.addMetadata(
            mixedVideoMp3.absolutePath,
            MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH,
            "1280"
        )
        ShadowMediaMetadataRetriever.addMetadata(
            mixedVideoMp3.absolutePath,
            MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT,
            "720"
        )

        val allCandidateFiles = (listOf(mp3File, mp3File, mp3HdFile, wavFile, mixedVideoMp3) + unsupportedFiles).map { f ->
            FileItem(
                id = f.absolutePath,
                name = f.name,
                path = f.absolutePath,
                sizeBytes = f.length(),
                modifiedTime = f.lastModified(),
                isDirectory = false,
                extension = f.extension,
                category = FileCategory.AUDIO,
                mimeType = "audio/mpeg",
                parentDirectory = tempDir.absolutePath
            )
        }

        val (rawCount, filteredTracks) = store.buildTracksFromFiles(
            allCandidateFiles,
            MusicSettingsState(showMusicVideosInAudioLists = true)
        )

        assertEquals(3, rawCount)
        assertEquals(
            setOf("01_song.mp3", "02_master.mp3hd", "03_studio.wav"),
            filteredTracks.map { it.fileName }.toSet()
        )
        assertFalse(filteredTracks.any { it.fileName == "04_music_video_muxed.mp3" })
        assertFalse(filteredTracks.any { it.fileName.startsWith("bad.") })

        // Video library discovers the video-stream .mp3 so it routes to Video Player instead
        val db = AppDatabase.getDatabase(context)
        val videoStore = VideoLibraryStore(context, db.videoMetadataDao(), db.indexedFileDao())
        val (_, discoveredVideos) = videoStore.loadAllVideos(indexedOverride = allCandidateFiles)
        assertTrue(discoveredVideos.any { it.name == "04_music_video_muxed.mp3" })
        assertFalse(discoveredVideos.any { it.name == "01_song.mp3" })
        assertFalse(discoveredVideos.any { it.name == "02_master.mp3hd" })
        assertFalse(discoveredVideos.any { it.name == "03_studio.wav" })

        // Playback controller rejects unsupported formats and video-stream files
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        val controller = MusicPlayerController(context, testScope, store)
        val unsupportedItem = allCandidateFiles.first { it.name == "bad.flac" }
        controller.playFileItem(unsupportedItem)
        assertNull(controller.state.value.currentTrack)

        val videoStreamMp3Item = allCandidateFiles.first { it.name == "04_music_video_muxed.mp3" }
        controller.playFileItem(videoStreamMp3Item)
        assertNull(controller.state.value.currentTrack)

        val validMp3HdTrack = MusicTrack(
            path = mp3HdFile.absolutePath,
            fileName = mp3HdFile.name,
            title = "HD Master",
            artist = "LinkUp",
            album = "HiRes",
            folderPath = tempDir.absolutePath,
            folderName = tempDir.name,
            durationMs = 120_000L,
            sizeBytes = mp3HdFile.length(),
            dateModifiedMs = mp3HdFile.lastModified(),
            mimeType = "audio/mp3hd"
        )
        assertTrue(MusicFormatPolicy.isAudioOnlySupportedMusicTrack(context, validMp3HdTrack))
        testScope.cancel()
    }
}
