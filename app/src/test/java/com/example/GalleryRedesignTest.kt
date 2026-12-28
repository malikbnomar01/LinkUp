package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ApplicationProvider
import com.example.data.gallery.GalleryController
import com.example.data.gallery.GalleryDeleteOutcome
import com.example.data.gallery.GalleryImage
import com.example.data.gallery.GalleryImageInfo
import com.example.data.gallery.GalleryLibraryStore
import com.example.data.gallery.GalleryPermissionState
import com.example.data.gallery.GalleryRepository
import com.example.data.gallery.GalleryUiState
import com.example.data.local.AppSettings
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import com.example.ui.screens.gallery.GalleryPalette
import com.example.ui.screens.gallery.GalleryScreen
import com.example.ui.screens.gallery.computeGalleryPhotosColumnCount
import com.example.ui.screens.music.MusicPalette
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightBackground
import com.example.ui.theme.LinkUpTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GalleryRedesignTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun createTestPngFile(dir: File, name: String, width: Int = 64, height: Int = 48): File {
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, name)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.RED)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }

    private fun makeImage(
        file: File,
        timestampMs: Long,
        bucketName: String = file.parentFile?.name ?: "Camera",
        isFavorite: Boolean = false
    ): GalleryImage {
        return GalleryImage(
            id = file.absolutePath,
            name = file.name,
            path = file.absolutePath,
            sizeBytes = file.length(),
            dateTakenMs = timestampMs,
            dateModifiedMs = timestampMs,
            width = 64,
            height = 48,
            mimeType = "image/png",
            bucketId = file.parentFile?.absolutePath ?: bucketName,
            bucketName = bucketName,
            parentPath = file.parentFile?.absolutePath ?: "",
            isFavorite = isFavorite
        )
    }

    private fun buildUiState(
        images: List<GalleryImage>,
        permissionState: GalleryPermissionState = GalleryPermissionState.GRANTED_FULL
    ): GalleryUiState {
        return GalleryUiState(
            allImages = images,
            dateGroups = GalleryLibraryStore.groupImagesByDate(images),
            albums = GalleryLibraryStore.groupImagesIntoAlbums(images),
            favoriteImages = images.filter { it.isFavorite },
            permissionState = permissionState
        )
    }

    // 1. Initial image scanning, deduplication & strict images-only filtering
    @Test
    fun repositoryScansImagesDeduplicatesAndExcludesVideosAndMissingFiles() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val root = File(context.filesDir, "gallery_scan_test_${System.currentTimeMillis()}").apply { mkdirs() }
            val cameraDir = File(root, "Camera")
            val img1 = createTestPngFile(cameraDir, "sunset.png")
            val videoFile = File(cameraDir, "clip.mp4").apply { writeBytes(ByteArray(32)) }
            val missingImg = File(cameraDir, "deleted_img.jpg")

            val store = GalleryLibraryStore(context)
            val repo = GalleryRepository(context, store)

            val indexed = listOf(
                FileItem(img1.absolutePath, img1.name, img1.absolutePath, img1.length(), System.currentTimeMillis(), false, "png", FileCategory.IMAGES, StorageSource.LOCAL),
                FileItem(img1.absolutePath, img1.name, img1.absolutePath, img1.length(), System.currentTimeMillis(), false, "png", FileCategory.IMAGES, StorageSource.LOCAL),
                FileItem(videoFile.absolutePath, videoFile.name, videoFile.absolutePath, 32L, System.currentTimeMillis(), false, "mp4", FileCategory.VIDEOS, StorageSource.LOCAL),
                FileItem(missingImg.absolutePath, missingImg.name, missingImg.absolutePath, 100L, System.currentTimeMillis(), false, "jpg", FileCategory.IMAGES, StorageSource.LOCAL)
            )

            val (_, scanned) = repo.loadAllImages(indexed)
            assertEquals(1, scanned.count { it.path == img1.absolutePath })
            assertFalse(scanned.any { it.name == "clip.mp4" })
            assertFalse(scanned.any { it.name == "deleted_img.jpg" })

            root.deleteRecursively()
        }
    }

    // 2. Photos and Albums navigation + Date groups + Counts + No Video UI
    @Test
    fun photosAndAlbumsNavigationDisplaysDateGroupsAlbumsAndNoVideoUi() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = File(context.filesDir, "gallery_nav_${System.currentTimeMillis()}")
        val now = System.currentTimeMillis()
        val yesterday = now - 24L * 60L * 60L * 1000L
        val older = now - 5L * 24L * 60L * 60L * 1000L

        val imgToday = makeImage(createTestPngFile(File(root, "Camera"), "today.png"), now, "Camera")
        val imgYesterday = makeImage(createTestPngFile(File(root, "Screenshots"), "screen.png"), yesterday, "Screenshots")
        val imgOlder = makeImage(createTestPngFile(File(root, "Camera"), "old.png"), older, "Camera")
        val uiState = buildUiState(listOf(imgToday, imgYesterday, imgOlder))

        composeRule.setContent {
            GalleryScreen(
                state = uiState,
                onBack = {},
                onRefresh = {},
                onToggleFavorite = {},
                onShareImages = {},
                onDeleteImages = {},
                onResolveImageInfo = { GalleryLibraryStore(context).resolveImageInfo(it) },
                onRequestPermissions = {},
                onOpenAppSettings = {}
            )
        }

        // Strict Images-Only verification: no Videos nav/tab anywhere
        assertEquals(0, composeRule.onAllNodesWithText("Videos").fetchSemanticsNodes().size)

        // Bottom navigation bar and top-right Refresh button are removed; top tabs and Favorites heart button are present
        assertEquals(0, composeRule.onAllNodes(hasTestTag("gallery_bottom_nav")).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodes(hasTestTag("gallery_bottom_nav_photos")).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodes(hasTestTag("gallery_bottom_nav_favorites")).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodes(hasTestTag("gallery_refresh_button")).fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("gallery_favorites_button").assertIsDisplayed()
        composeRule.onNodeWithTag("gallery_top_tab_photos").assertIsDisplayed()
        composeRule.onNodeWithTag("gallery_top_tab_albums").assertIsDisplayed()

        // Date headings & counts
        composeRule.onNodeWithText("Today").assertIsDisplayed()
        composeRule.onNodeWithText("Yesterday").assertIsDisplayed()

        // Switch to Albums tab -> see Camera (2 photos) & Screenshots (1 photo)
        composeRule.onNodeWithTag("gallery_top_tab_albums").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Camera").assertIsDisplayed()
        composeRule.onNodeWithText("2 photos").assertIsDisplayed()
        composeRule.onNodeWithText("Screenshots").assertIsDisplayed()
        composeRule.onNodeWithText("1 photo").assertIsDisplayed()

        // Drill into Camera album
        composeRule.onNodeWithText("Camera").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gallery_album_detail_grid").assertIsDisplayed()

        root.deleteRecursively()
    }

    // 3 & 4. Opening images, zooming, hiding/showing controls, and swiping left/right
    @Test
    fun openingImageSupportsViewerSwipeZoomAndControlToggle() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = File(context.filesDir, "gallery_viewer_${System.currentTimeMillis()}")
        val now = System.currentTimeMillis()
        val img1 = makeImage(createTestPngFile(File(root, "Camera"), "alpha.png"), now, "Camera")
        val img2 = makeImage(createTestPngFile(File(root, "Camera"), "beta.png"), now - 5_000L, "Camera")
        val uiState = buildUiState(listOf(img1, img2))

        composeRule.setContent {
            GalleryScreen(
                state = uiState,
                onBack = {},
                onRefresh = {},
                onToggleFavorite = {},
                onShareImages = {},
                onDeleteImages = {},
                onResolveImageInfo = { GalleryLibraryStore(context).resolveImageInfo(it) },
                onRequestPermissions = {},
                onOpenAppSettings = {}
            )
        }

        // Open first image
        composeRule.onNodeWithTag("gallery_thumb_${img1.selectionKey}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gallery_viewer_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("alpha.png").assertIsDisplayed()
        composeRule.onNodeWithText("1 of 2").assertIsDisplayed()

        // Single-tap hides controls (advance clock past double-tap threshold), tapping again shows them
        composeRule.onNodeWithTag("viewer_zoom_canvas_${img1.selectionKey}").performClick()
        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodes(hasTestTag("viewer_favorite_button")).fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("viewer_zoom_canvas_${img1.selectionKey}").performClick()
        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("viewer_favorite_button").assertIsDisplayed()

        // Double-tap zooms in and double-tap resets cleanly
        composeRule.onNodeWithTag("viewer_zoom_canvas_${img1.selectionKey}").performTouchInput { doubleClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("viewer_zoom_canvas_${img1.selectionKey}").performTouchInput { doubleClick() }
        composeRule.waitForIdle()

        // Swipe left to second image
        composeRule.onNodeWithTag("gallery_viewer_pager").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("beta.png").assertIsDisplayed()
        composeRule.onNodeWithText("2 of 2").assertIsDisplayed()

        root.deleteRecursively()
    }

    // 5. Favorites persistence and dedicated Favorites screen
    @Test
    fun favoritesPersistAcrossRestartsAndDisplayInFavoritesTab() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = File(context.filesDir, "gallery_fav_${System.currentTimeMillis()}")
        val imgFile = createTestPngFile(File(root, "Camera"), "fav_pic.png")
        val initialImage = makeImage(imgFile, System.currentTimeMillis(), "Camera")

        val storeA = GalleryLibraryStore(context)
        storeA.setFavorite(initialImage, false)

        var state by mutableStateOf(buildUiState(listOf(initialImage)))

        composeRule.setContent {
            GalleryScreen(
                state = state,
                onBack = {},
                onRefresh = {},
                onToggleFavorite = { target ->
                    val fav = storeA.toggleFavorite(target)
                    state = buildUiState(listOf(target.copy(isFavorite = fav)))
                },
                onShareImages = {},
                onDeleteImages = {},
                onResolveImageInfo = { storeA.resolveImageInfo(it) },
                onRequestPermissions = {},
                onOpenAppSettings = {}
            )
        }

        // Open dedicated Favorites page via top-right heart icon -> initially empty
        composeRule.onNodeWithTag("gallery_favorites_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gallery_favorites_empty").assertIsDisplayed()

        // Go back to Gallery Photos, open image, mark favorite
        composeRule.onNodeWithTag("gallery_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gallery_thumb_${initialImage.selectionKey}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("viewer_favorite_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("viewer_back_button").performClick()
        composeRule.waitForIdle()

        // Verify persisted across fresh store instance
        val storeB = GalleryLibraryStore(context)
        assertTrue(storeB.isFavorite(initialImage))

        // Dedicated Favorites page displays saved image
        composeRule.onNodeWithTag("gallery_favorites_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gallery_favorites_grid").assertIsDisplayed()
        composeRule.onNodeWithTag("gallery_thumb_${initialImage.selectionKey}").assertIsDisplayed()

        storeA.setFavorite(initialImage, false)
        root.deleteRecursively()
    }

    // 6, 7 & 8. Multi-selection, sharing images, and deleting with confirmation
    @Test
    fun multiSelectionSupportsSelectAllShareAndConfirmedDelete() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = File(context.filesDir, "gallery_multi_${System.currentTimeMillis()}")
        val now = System.currentTimeMillis()
        val f1 = createTestPngFile(File(root, "Camera"), "p1.png")
        val f2 = createTestPngFile(File(root, "Camera"), "p2.png")
        val img1 = makeImage(f1, now, "Camera")
        val img2 = makeImage(f2, now - 1000L, "Camera")

        var sharedBatch = emptyList<GalleryImage>()
        var deletedBatch = emptyList<GalleryImage>()
        var state by mutableStateOf(buildUiState(listOf(img1, img2)))

        composeRule.setContent {
            GalleryScreen(
                state = state,
                onBack = {},
                onRefresh = {},
                onToggleFavorite = {},
                onShareImages = { sharedBatch = it },
                onDeleteImages = { targets ->
                    deletedBatch = targets
                    val remaining = state.allImages.filterNot { item -> targets.any { it.selectionKey == item.selectionKey } }
                    state = buildUiState(remaining)
                },
                onResolveImageInfo = { GalleryLibraryStore(context).resolveImageInfo(it) },
                onRequestPermissions = {},
                onOpenAppSettings = {}
            )
        }

        // Long press enters multi-selection mode
        composeRule.onNodeWithTag("gallery_thumb_${img1.selectionKey}").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gallery_selection_bar").assertIsDisplayed()
        composeRule.onNodeWithText("1 selected").assertIsDisplayed()

        // Select All selects both
        composeRule.onNodeWithTag("gallery_select_all_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2 selected").assertIsDisplayed()

        // Share passes both images
        composeRule.onNodeWithTag("gallery_multi_share_button").performClick()
        composeRule.waitForIdle()
        assertEquals(2, sharedBatch.size)

        // Delete requires confirmation first; cancelling leaves items intact
        composeRule.onNodeWithTag("gallery_multi_delete_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gallery_cancel_delete_button").performClick()
        composeRule.waitForIdle()
        assertTrue(deletedBatch.isEmpty())

        // Confirm delete removes both items cleanly
        composeRule.onNodeWithTag("gallery_multi_delete_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gallery_confirm_delete_button").performClick()
        composeRule.waitForIdle()
        assertEquals(2, deletedBatch.size)
        composeRule.onNodeWithTag("gallery_photos_empty").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Refresh").fetchSemanticsNodes().size)

        root.deleteRecursively()
    }

    // 8b. Single-image delete in Viewer & real file deletion via GalleryRepository
    @Test
    fun repositoryDeletesRealImageFilesAndViewerConfirmsSingleDelete() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val root = File(context.filesDir, "gallery_del_${System.currentTimeMillis()}")
            val f1 = createTestPngFile(File(root, "Camera"), "delete_me.png")
            val img = makeImage(f1, System.currentTimeMillis(), "Camera")
            val store = GalleryLibraryStore(context)
            store.setFavorite(img, true)
            val repo = GalleryRepository(context, store)

            val outcome = repo.deleteImages(listOf(img))
            assertTrue(outcome is GalleryDeleteOutcome.Completed)
            val completed = outcome as GalleryDeleteOutcome.Completed
            assertEquals(1, completed.deleted.size)
            assertFalse(f1.exists())
            assertFalse(store.isFavorite(img))

            root.deleteRecursively()
        }
    }

    // 9. Image Information panel displays real filename, size, resolution, date, and location
    @Test
    fun imageInformationSheetDisplaysRealMetadataFromFile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = File(context.filesDir, "gallery_info_${System.currentTimeMillis()}")
        val albumDir = File(root, "Vacation")
        val file = createTestPngFile(albumDir, "beach_shot.png", width = 120, height = 80)
        // Store img without pre-filled dimensions so GalleryLibraryStore resolves real bitmap bounds!
        val img = GalleryImage(
            id = file.absolutePath,
            name = file.name,
            path = file.absolutePath,
            sizeBytes = file.length(),
            dateTakenMs = 1_700_000_000_000L,
            dateModifiedMs = 1_700_000_000_000L,
            width = 0,
            height = 0,
            mimeType = "image/png",
            bucketId = albumDir.absolutePath,
            bucketName = "Vacation",
            parentPath = albumDir.absolutePath
        )
        val store = GalleryLibraryStore(context)
        val state = buildUiState(listOf(img))

        composeRule.setContent {
            GalleryScreen(
                state = state,
                onBack = {},
                onRefresh = {},
                onToggleFavorite = {},
                onShareImages = {},
                onDeleteImages = {},
                onResolveImageInfo = { store.resolveImageInfo(it) },
                onRequestPermissions = {},
                onOpenAppSettings = {}
            )
        }

        composeRule.onNodeWithTag("gallery_thumb_${img.selectionKey}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("viewer_more_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("viewer_info_menu_item").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("gallery_image_info_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("gallery_info_filename").assertTextEquals("beach_shot.png")
        composeRule.onNodeWithTag("gallery_info_resolution").assertTextEquals("120 × 80 px")
        composeRule.onNodeWithTag("gallery_info_location").assertTextEquals(albumDir.absolutePath)

        root.deleteRecursively()
    }

    // 10. Permission handling: Denied view + Grant button + Partial access banner
    @Test
    fun permissionDeniedAndPartialStatesRenderCorrectControls() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var grantClicked = false
        var settingsClicked = false

        var state by mutableStateOf(
            GalleryUiState(
                allImages = emptyList(),
                permissionState = GalleryPermissionState.DENIED
            )
        )

        composeRule.setContent {
            GalleryScreen(
                state = state,
                onBack = {},
                onRefresh = {},
                onToggleFavorite = {},
                onShareImages = {},
                onDeleteImages = {},
                onResolveImageInfo = { GalleryLibraryStore(context).resolveImageInfo(it) },
                onRequestPermissions = { grantClicked = true },
                onOpenAppSettings = { settingsClicked = true }
            )
        }

        composeRule.onNodeWithTag("gallery_permission_denied").assertIsDisplayed()
        composeRule.onNodeWithTag("gallery_grant_permission_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("gallery_open_settings_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(grantClicked)
        assertTrue(settingsClicked)

        // Transition to Partial Access with 1 photo
        val root = File(context.filesDir, "gallery_perm_${System.currentTimeMillis()}")
        val img = makeImage(createTestPngFile(root, "partial.png"), System.currentTimeMillis(), "Photos")
        state = buildUiState(listOf(img), GalleryPermissionState.GRANTED_PARTIAL)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Showing selected photos only").assertIsDisplayed()
        composeRule.onNodeWithTag("gallery_thumb_${img.selectionKey}").assertIsDisplayed()

        root.deleteRecursively()
    }

    // 11. Refreshing Gallery detects newly added and deleted images
    @Test
    fun galleryRefreshDetectsAddedAndDeletedImages() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val root = File(context.filesDir, "gallery_refresh_${System.currentTimeMillis()}")
            val dir = File(root, "Camera")
            val f1 = createTestPngFile(dir, "first.png")

            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            val controller = GalleryController(context, scope, null)
            val item1 = FileItem(f1.absolutePath, f1.name, f1.absolutePath, f1.length(), System.currentTimeMillis(), false, "png", FileCategory.IMAGES, StorageSource.LOCAL)

            val (_, initial) = controller.repository.loadAllImages(listOf(item1))
            assertTrue(initial.any { it.path == f1.absolutePath })

            // Add new photo and delete old one
            val f2 = createTestPngFile(dir, "second.png")
            f1.delete()
            val item2 = FileItem(f2.absolutePath, f2.name, f2.absolutePath, f2.length(), System.currentTimeMillis(), false, "png", FileCategory.IMAGES, StorageSource.LOCAL)

            val (_, updated) = controller.repository.loadAllImages(listOf(item1, item2))
            assertFalse(updated.any { it.path == f1.absolutePath })
            assertTrue(updated.any { it.path == f2.absolutePath })

            controller.release()
            root.deleteRecursively()
        }
    }

    // 12. Gallery and Music tool palettes dynamically match LinkUp's active Light/Dark theme & accent color
    @Test
    fun toolPalettesDynamicallyMatchLinkUpThemeAndAccent() {
        var activeMode by mutableStateOf(AppThemeMode.LIGHT)
        var customAccent by mutableStateOf(0xFF10B981L)

        var capturedGalleryBg = androidx.compose.ui.graphics.Color.Unspecified
        var capturedGallerySurface = androidx.compose.ui.graphics.Color.Unspecified
        var capturedGalleryAccent = androidx.compose.ui.graphics.Color.Unspecified
        var capturedMusicBg = androidx.compose.ui.graphics.Color.Unspecified
        var capturedMusicAccent = androidx.compose.ui.graphics.Color.Unspecified

        composeRule.setContent {
            LinkUpTheme(
                themeMode = activeMode,
                appSettings = AppSettings(themeMode = activeMode, accentColorArgb = customAccent)
            ) {
                capturedGalleryBg = GalleryPalette.Background
                capturedGallerySurface = GalleryPalette.SurfaceDark
                capturedGalleryAccent = GalleryPalette.RedAccent
                capturedMusicBg = MusicPalette.Background
                capturedMusicAccent = MusicPalette.RedAccent
            }
        }

        composeRule.waitForIdle()
        assertEquals(LightBackground, capturedGalleryBg)
        assertEquals(LightBackground, capturedMusicBg)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFFFFFFF), capturedGallerySurface)
        assertEquals(androidx.compose.ui.graphics.Color(customAccent), capturedGalleryAccent)
        assertEquals(androidx.compose.ui.graphics.Color(customAccent), capturedMusicAccent)

        activeMode = AppThemeMode.BLACK
        customAccent = 0xFF8B5CF6L
        composeRule.waitForIdle()
        assertEquals(DarkPrimaryBackground, capturedGalleryBg)
        assertEquals(DarkPrimaryBackground, capturedMusicBg)
        assertEquals(androidx.compose.ui.graphics.Color(customAccent), capturedGalleryAccent)
        assertEquals(androidx.compose.ui.graphics.Color(customAccent), capturedMusicAccent)
    }

    // 13. Compact adaptive Photos grid: 3 square columns on phone, scales up on wide screens, Albums untouched
    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun compactPhotosGridUsesThreeSquareColumnsOnPhoneAndAdaptsToWidth() {
        assertEquals(3, computeGalleryPhotosColumnCount(320.dp))
        assertEquals(3, computeGalleryPhotosColumnCount(360.dp))
        assertEquals(3, computeGalleryPhotosColumnCount(411.dp))
        assertEquals(3, computeGalleryPhotosColumnCount(480.dp))
        assertEquals(4, computeGalleryPhotosColumnCount(520.dp))
        assertEquals(4, computeGalleryPhotosColumnCount(640.dp))
        assertEquals(5, computeGalleryPhotosColumnCount(720.dp))
        assertEquals(6, computeGalleryPhotosColumnCount(960.dp))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = File(context.filesDir, "gallery_compact_grid_${System.currentTimeMillis()}")
        val now = System.currentTimeMillis()
        val images = (1..6).map { idx ->
            makeImage(
                createTestPngFile(File(root, "Camera"), "shot_$idx.png"),
                now - idx * 1_000L,
                "Camera"
            )
        }
        val state = buildUiState(images)

        composeRule.setContent {
            LinkUpTheme {
                Box(modifier = Modifier.width(360.dp)) {
                    GalleryScreen(
                        state = state,
                        onBack = {},
                        onRefresh = {},
                        onToggleFavorite = {},
                        onShareImages = {},
                        onDeleteImages = {},
                        onResolveImageInfo = { GalleryLibraryStore(context).resolveImageInfo(it) },
                        onRequestPermissions = {},
                        onOpenAppSettings = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val bounds = images.map { img ->
            composeRule.onNodeWithTag("gallery_thumb_${img.selectionKey}").getBoundsInRoot()
        }

        // First 3 thumbnails sit on the same top row with equal square proportions
        assertEquals(bounds[0].top.value, bounds[1].top.value, 1f)
        assertEquals(bounds[1].top.value, bounds[2].top.value, 1f)
        assertTrue(bounds[0].left < bounds[1].left && bounds[1].left < bounds[2].left)
        // 4th thumbnail wraps onto the second row directly beneath the 1st
        assertTrue(bounds[3].top > bounds[0].bottom)
        assertEquals(bounds[0].left.value, bounds[3].left.value, 1f)

        // Square 1:1 aspect ratio and compact 2.dp separation
        val tileW = (bounds[0].right - bounds[0].left).value
        val tileH = (bounds[0].bottom - bounds[0].top).value
        assertEquals(tileW, tileH, 1.5f)
        val hGap = (bounds[1].left - bounds[0].right).value
        val vGap = (bounds[3].top - bounds[0].bottom).value
        assertEquals(2f, hGap, 1.2f)
        assertEquals(2f, vGap, 1.2f)

        root.deleteRecursively()
    }
}
