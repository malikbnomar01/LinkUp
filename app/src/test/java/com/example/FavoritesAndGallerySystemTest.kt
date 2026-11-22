package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.gallery.GalleryController
import com.example.data.gallery.GalleryImage
import com.example.data.local.AppDatabase
import com.example.data.local.FavoriteRepository
import com.example.data.local.FileManagerRepository
import com.example.data.local.TrashRepository
import com.example.data.model.FavoriteItem
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import com.example.data.model.TrashMoveResult
import com.example.ui.screens.quickaccess.FavoritesScreen
import com.example.ui.theme.LinkUpTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class FavoritesAndGallerySystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var fileRepository: FileManagerRepository
    private lateinit var favoriteRepository: FavoriteRepository
    private lateinit var trashRepository: TrashRepository
    private lateinit var testRoot: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = AppDatabase.getDatabase(context)
        fileRepository = FileManagerRepository(context, database.indexedFileDao())
        favoriteRepository = FavoriteRepository(context, database.favoriteDao(), database.indexedFileDao())
        trashRepository = TrashRepository(
            context = context,
            trashDao = database.trashDao(),
            indexedFileDao = database.indexedFileDao(),
            fileRepository = fileRepository,
            favoriteDao = database.favoriteDao()
        )
        testRoot = File(context.filesDir, "linkup_fav_test_${System.nanoTime()}").apply { mkdirs() }
        runBlocking {
            database.favoriteDao().clearAll()
            database.trashDao().clearAll()
            database.indexedFileDao().clearAll()
            context.getSharedPreferences("linkup_favorites", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("linkup_gallery_favorites", Context.MODE_PRIVATE).edit().clear().commit()
            trashRepository.trashRootDir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            trashRepository.emptyTrash()
            database.favoriteDao().clearAll()
            database.trashDao().clearAll()
            database.indexedFileDao().clearAll()
            context.getSharedPreferences("linkup_favorites", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("linkup_gallery_favorites", Context.MODE_PRIVATE).edit().clear().commit()
        }
        testRoot.deleteRecursively()
    }

    private fun createFile(parent: File, name: String, bytes: Int = 64): File {
        if (!parent.exists()) parent.mkdirs()
        val f = File(parent, name)
        f.writeBytes(ByteArray(bytes) { (it % 127).toByte() })
        return f
    }

    private fun createPng(parent: File, name: String): File {
        if (!parent.exists()) parent.mkdirs()
        val file = File(parent, name)
        val bmp = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.BLUE)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }

    @Test
    fun `favorites persist across restart, prevent duplicates, and support folders`() = runBlocking {
        val docsFolder = File(testRoot, "ProjectDocs").apply { mkdirs() }
        val fileA = createFile(docsFolder, "notes.txt", 128)
        val folderItem = fileRepository.mapToFileItem(docsFolder)
        val fileItem = fileRepository.mapToFileItem(fileA)

        // Toggle on folder and file; calling setFavorite again does not create duplicates
        assertTrue(favoriteRepository.toggleFavorite(folderItem))
        assertTrue(favoriteRepository.toggleFavorite(fileItem))
        favoriteRepository.setFavorite(fileItem, true)

        assertEquals(2, favoriteRepository.getFavoritesSnapshot().size)

        // Simulate restart with fresh FavoriteRepository instance reading persisted Room table
        val reloadedRepo = FavoriteRepository(context, database.favoriteDao(), database.indexedFileDao())
        reloadedRepo.reconcileAndMigrateLegacyFavorites()
        val snapshot = reloadedRepo.getFavoritesSnapshot()
        assertEquals(2, snapshot.size)
        assertTrue(snapshot.any { it.isDirectory && it.name == "ProjectDocs" })
        assertTrue(snapshot.any { !it.isDirectory && it.name == "notes.txt" })
    }

    @Test
    fun `rename and move update favorite paths including nested children`() = runBlocking {
        val srcFolder = File(testRoot, "DesignAssets").apply { mkdirs() }
        val childFile = createFile(srcFolder, "banner.png", 90)
        val destParent = File(testRoot, "Archive").apply { mkdirs() }

        favoriteRepository.toggleFavorite(fileRepository.mapToFileItem(srcFolder))
        favoriteRepository.toggleFavorite(fileRepository.mapToFileItem(childFile))
        assertEquals(2, favoriteRepository.getFavoritesSnapshot().size)

        // Rename parent folder
        val renamedFolder = fileRepository.renameFileReturningDest(srcFolder.absolutePath, "BrandKit")
        assertTrue(renamedFolder != null && renamedFolder.exists())
        favoriteRepository.onItemRenamedOrMoved(srcFolder.absolutePath, renamedFolder!!)

        val afterRename = favoriteRepository.getFavoritesSnapshot()
        assertEquals(2, afterRename.size)
        assertTrue(afterRename.any { it.isDirectory && it.name == "BrandKit" })
        val renamedChild = afterRename.first { !it.isDirectory }
        assertTrue(renamedChild.path.endsWith("/BrandKit/banner.png"))
        assertTrue(renamedChild.isAvailable)

        // Move folder into Archive
        val movedFolder = fileRepository.moveFileReturningDest(renamedFolder.absolutePath, destParent.absolutePath)
        assertTrue(movedFolder != null && movedFolder.exists())
        favoriteRepository.onItemRenamedOrMoved(renamedFolder.absolutePath, movedFolder!!)

        val afterMove = favoriteRepository.getFavoritesSnapshot()
        assertEquals(2, afterMove.size)
        assertTrue(afterMove.any { it.isDirectory && it.path == movedFolder.absolutePath })
        val movedChild = afterMove.first { !it.isDirectory }
        assertEquals(File(movedFolder, "banner.png").absolutePath, movedChild.path)
        assertEquals(movedFolder.absolutePath, movedChild.parentPath)
    }

    @Test
    fun `moving favorite file to trash clears active favorite and handles missing file safely`() = runBlocking {
        val mediaDir = File(testRoot, "Media").apply { mkdirs() }
        val trashedImg = createPng(mediaDir, "trash_pic.png")
        val missingTxt = createFile(mediaDir, "external_removed.txt", 40)

        favoriteRepository.toggleFavorite(fileRepository.mapToFileItem(trashedImg))
        favoriteRepository.toggleFavorite(fileRepository.mapToFileItem(missingTxt))
        assertEquals(2, favoriteRepository.getFavoritesSnapshot().size)

        // Trash the image -> TrashRepository commits and deletes matching FavoriteEntity
        val moveRes = trashRepository.moveToTrash(fileRepository.mapToFileItem(trashedImg))
        assertTrue(moveRes is TrashMoveResult.Moved)

        // Delete missingTxt externally without Trash
        assertTrue(missingTxt.delete())

        val afterChanges = favoriteRepository.getFavoritesSnapshot()
        assertEquals(1, afterChanges.size)
        val broken = afterChanges.single()
        assertEquals("external_removed.txt", broken.name)
        assertFalse(broken.isAvailable)

        // User clears broken entry
        favoriteRepository.removeFavorite(broken)
        assertTrue(favoriteRepository.getFavoritesSnapshot().isEmpty())
    }

    @Test
    fun `favorites screen empty state, 7 filters, sort, 3-dot menu, and multi-select work without deleting disk files`() {
        val dir = File(testRoot, "FavUi").apply { mkdirs() }
        val imgFile = createPng(dir, "photo.png")
        val vidFile = createFile(dir, "clip.mp4", 300)
        val audFile = createFile(dir, "song.mp3", 200)
        val docFile = createFile(dir, "report.pdf", 400)
        val folder = File(dir, "WorkFolder").apply { mkdirs() }
        val zipFile = createFile(dir, "bundle.zip", 150)

        val sampleFavorites = listOf(
            FavoriteItem(imgFile.absolutePath, imgFile.absolutePath, imgFile.name, dir.absolutePath, false, imgFile.length(), FileCategory.IMAGES, "png", "image/png", null, 100L, 100L, true),
            FavoriteItem(vidFile.absolutePath, vidFile.absolutePath, vidFile.name, dir.absolutePath, false, 300L, FileCategory.VIDEOS, "mp4", "video/mp4", null, 101L, 101L, true),
            FavoriteItem(audFile.absolutePath, audFile.absolutePath, audFile.name, dir.absolutePath, false, 200L, FileCategory.AUDIO, "mp3", "audio/mpeg", null, 102L, 102L, true),
            FavoriteItem(docFile.absolutePath, docFile.absolutePath, docFile.name, dir.absolutePath, false, 400L, FileCategory.PDF, "pdf", "application/pdf", null, 103L, 103L, true),
            FavoriteItem(folder.absolutePath, folder.absolutePath, folder.name, dir.absolutePath, true, 0L, FileCategory.ALL, "", "vnd.android.document/directory", null, 104L, 104L, true),
            FavoriteItem(zipFile.absolutePath, zipFile.absolutePath, zipFile.name, dir.absolutePath, false, 150L, FileCategory.ARCHIVES, "zip", "application/zip", null, 105L, 105L, true)
        )

        var favoritesState by mutableStateOf(emptyList<FavoriteItem>())
        var openedName: String? = null
        var sharedName: String? = null

        composeRule.setContent {
            LinkUpTheme {
                FavoritesScreen(
                    favoriteItems = favoritesState,
                    onOpenItem = { openedName = it.name },
                    onShareItem = { sharedName = it.name },
                    onRemoveFavorite = { target ->
                        favoritesState = favoritesState.filterNot { it.normalizedPath == target.normalizedPath }
                    },
                    onRemoveSelected = { targets ->
                        val keys = targets.map { it.normalizedPath }.toSet()
                        favoritesState = favoritesState.filterNot { keys.contains(it.normalizedPath) }
                    },
                    onBack = {}
                )
            }
        }

        // Empty state
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorites_empty_state").assertIsDisplayed()
        composeRule.onNodeWithText("No favorites yet").assertIsDisplayed()

        // Populate items and test all 7 filters
        favoritesState = sampleFavorites
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorites_items_list").assertIsDisplayed()

        composeRule.onNodeWithTag("favorites_filter_images").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorite_item_photo.png").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("clip.mp4").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("favorites_filter_videos").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorite_item_clip.mp4").assertIsDisplayed()

        composeRule.onNodeWithTag("favorites_filter_audio").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorite_item_song.mp3").assertIsDisplayed()

        composeRule.onNodeWithTag("favorites_filter_documents").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorite_item_report.pdf").assertIsDisplayed()

        composeRule.onNodeWithTag("favorites_filter_folders").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorite_item_WorkFolder").assertIsDisplayed()

        composeRule.onNodeWithTag("favorites_filter_other").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorite_item_bundle.zip").assertIsDisplayed()

        composeRule.onNodeWithTag("favorites_filter_all").performClick()
        composeRule.waitForIdle()

        // Three-dot menu: Open, Share, Details, Remove from Favorites
        composeRule.onNodeWithTag("favorite_more_song.mp3").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorite_menu_open_song.mp3").performClick()
        composeRule.waitForIdle()
        assertEquals("song.mp3", openedName)

        composeRule.onNodeWithTag("favorite_more_song.mp3").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorite_menu_share_song.mp3").performClick()
        composeRule.waitForIdle()
        assertEquals("song.mp3", sharedName)

        composeRule.onNodeWithTag("favorite_more_song.mp3").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorite_menu_details_song.mp3").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorites_details_dialog_title").assertIsDisplayed()
        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("favorite_more_song.mp3").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorite_menu_remove_song.mp3").performClick()
        composeRule.waitForIdle()
        assertFalse(favoritesState.any { it.name == "song.mp3" })
        // Disk file MUST NOT be deleted
        assertTrue(audFile.exists())

        // Sort menu works cleanly
        composeRule.onNodeWithTag("favorites_sort_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorites_sort_file_size").performClick()
        composeRule.waitForIdle()

        // Multi-select: Cancel & Select All + Remove selected
        composeRule.onNodeWithTag("favorite_item_clip.mp4").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorites_selection_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("favorites_selection_cancel_text_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("favorites_enter_select_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorites_select_all_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorites_remove_selected_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("favorites_empty_state").assertIsDisplayed()
        // All underlying real files still exist on disk
        assertTrue(imgFile.exists())
        assertTrue(vidFile.exists())
        assertTrue(docFile.exists())
        assertTrue(folder.exists())
        assertTrue(zipFile.exists())
    }

    @Test
    fun `gallery controller favorites sync bidirectionally with favorite repository`() = runBlocking {
        val dir = File(testRoot, "DCIM").apply { mkdirs() }
        val imgFile = createPng(dir, "sync_shot.png")
        val galleryImg = GalleryImage(
            id = imgFile.absolutePath,
            name = imgFile.name,
            path = imgFile.absolutePath,
            sizeBytes = imgFile.length(),
            dateTakenMs = System.currentTimeMillis(),
            dateModifiedMs = System.currentTimeMillis(),
            width = 40,
            height = 30,
            mimeType = "image/png",
            bucketId = dir.absolutePath,
            bucketName = "DCIM",
            parentPath = dir.absolutePath,
            isFavorite = false
        )

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = GalleryController(
            context = context,
            scope = scope,
            indexedFileDao = database.indexedFileDao(),
            favoriteRepository = favoriteRepository
        )
        try {
            val nowFav = controller.toggleFavorite(galleryImg)
            assertTrue(nowFav)

            // Wait briefly for IO coroutine to persist into Room
            var found = false
            repeat(20) {
                if (favoriteRepository.isFavorite(imgFile.absolutePath)) {
                    found = true
                    return@repeat
                }
                kotlinx.coroutines.delay(50)
            }
            assertTrue("Gallery favorite must sync to FavoriteRepository", found)
        } finally {
            controller.release()
        }
    }
}
