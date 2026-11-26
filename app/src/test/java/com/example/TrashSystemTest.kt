package com.example

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.FileManagerRepository
import com.example.data.local.IndexedFileEntity
import com.example.data.local.TrashRepository
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import com.example.data.model.TrashItem
import com.example.data.model.TrashMoveResult
import com.example.data.model.TrashOpResult
import com.example.data.model.TrashRestoreResult
import com.example.ui.screens.quickaccess.TrashScreen
import com.example.ui.theme.LinkUpTheme
import com.example.util.BiometricAuthHelper
import com.example.util.BiometricHardwareCapabilities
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class TrashSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var fileRepository: FileManagerRepository
    private lateinit var trashRepository: TrashRepository
    private lateinit var testRoot: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = AppDatabase.getDatabase(context)
        fileRepository = FileManagerRepository(context, database.indexedFileDao())
        trashRepository = TrashRepository(
            context = context,
            trashDao = database.trashDao(),
            indexedFileDao = database.indexedFileDao(),
            fileRepository = fileRepository
        )
        testRoot = File(context.filesDir, "linkup_trash_test_${System.nanoTime()}").apply {
            mkdirs()
        }
        runBlocking {
            database.trashDao().clearAll()
            database.indexedFileDao().clearAll()
            trashRepository.trashRootDir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    @After
    fun tearDown() {
        BiometricAuthHelper.testCapabilitiesOverride = null
        BiometricAuthHelper.testAuthenticateOverride = null
        runBlocking {
            trashRepository.emptyTrash()
            database.trashDao().clearAll()
            database.indexedFileDao().clearAll()
        }
        testRoot.deleteRecursively()
    }

    private fun createSampleFile(parent: File, name: String, content: String = "sample"): FileItem {
        if (!parent.exists()) parent.mkdirs()
        val f = File(parent, name)
        f.writeText(content)
        return fileRepository.mapToFileItem(f)
    }

    @Test
    fun `move file to trash persists across repository restart and restores to original path`() = runBlocking {
        val docsDir = File(testRoot, "Documents").apply { mkdirs() }
        val fileItem = createSampleFile(docsDir, "budget.pdf", "PDF-DATA-12345")
        database.indexedFileDao().upsertOne(IndexedFileEntity.fromFileItem(fileItem))

        val moveResult = trashRepository.moveToTrash(fileItem)
        assertTrue(moveResult is TrashMoveResult.Moved)
        val trashed = (moveResult as TrashMoveResult.Moved).item

        assertFalse(File(fileItem.path).exists())
        assertTrue(File(trashed.trashedPath).exists())
        assertEquals(docsDir.absolutePath, trashed.originalParentPath)
        assertEquals(fileItem.path, trashed.originalPath)
        assertEquals(0, database.indexedFileDao().getAllSnapshot().size)

        // Recreate repository (simulating app restart) and verify persistence
        val reloadedRepo = TrashRepository(
            context = context,
            trashDao = database.trashDao(),
            indexedFileDao = database.indexedFileDao(),
            fileRepository = fileRepository
        )
        reloadedRepo.reconcileAndMigrateLegacyTrash()
        val snapshot = reloadedRepo.getTrashSnapshot()
        assertEquals(1, snapshot.size)
        assertEquals("budget.pdf", snapshot[0].name)
        assertEquals(docsDir.absolutePath, snapshot[0].originalParentPath)

        // Restore to original location
        val restoreResult = reloadedRepo.restoreToOriginalLocation(snapshot[0])
        assertTrue(restoreResult is TrashRestoreResult.Restored)
        assertTrue(File(fileItem.path).exists())
        assertEquals("PDF-DATA-12345", File(fileItem.path).readText())
        assertFalse(File(trashed.trashedPath).exists())
        assertTrue(reloadedRepo.getTrashSnapshot().isEmpty())
    }

    @Test
    fun `move folder with nested files preserves hierarchy size and restores cleanly`() = runBlocking {
        val projectDir = File(testRoot, "ProjectAlpha").apply { mkdirs() }
        val subDir = File(projectDir, "assets").apply { mkdirs() }
        val f1 = createSampleFile(projectDir, "readme.txt", "1234567890")
        val f2 = createSampleFile(subDir, "notes.md", "ABCDEFGHIJ")
        database.indexedFileDao().upsertOne(IndexedFileEntity.fromFileItem(f1))
        database.indexedFileDao().upsertOne(IndexedFileEntity.fromFileItem(f2))

        val folderItem = fileRepository.mapToFileItem(projectDir)
        val moveResult = trashRepository.moveToTrash(folderItem)
        assertTrue(moveResult is TrashMoveResult.Moved)
        val trashedFolder = (moveResult as TrashMoveResult.Moved).item

        assertTrue(trashedFolder.isDirectory)
        assertEquals(20L, trashedFolder.sizeBytes)
        assertEquals(3, trashedFolder.itemCount)
        assertFalse(projectDir.exists())
        assertTrue(database.indexedFileDao().getAllSnapshot().isEmpty())

        val restoreResult = trashRepository.restoreToOriginalLocation(trashedFolder)
        assertTrue(restoreResult is TrashRestoreResult.Restored)
        assertTrue(projectDir.exists())
        assertEquals("1234567890", File(projectDir, "readme.txt").readText())
        assertEquals("ABCDEFGHIJ", File(subDir, "notes.md").readText())
    }

    @Test
    fun `prevent duplicate entries when moving same item to trash multiple times`() = runBlocking {
        val dir = File(testRoot, "DupCheck").apply { mkdirs() }
        val item = createSampleFile(dir, "photo.jpg", "IMAGEBYTES")

        val first = trashRepository.moveToTrash(item)
        assertTrue(first is TrashMoveResult.Moved)

        val second = trashRepository.moveToTrash(item)
        assertTrue(second is TrashMoveResult.AlreadyInTrash)
        assertEquals(1, trashRepository.getTrashSnapshot().size)
    }

    @Test
    fun `missing original location prompts recovery and restores to user chosen or safe default folder`() = runBlocking {
        val ephemeralDir = File(testRoot, "TempFolder").apply { mkdirs() }
        val item1 = createSampleFile(ephemeralDir, "voice.mp3", "AUDIO1")
        val item2 = createSampleFile(ephemeralDir, "clip.mp4", "VIDEO2")

        val t1 = (trashRepository.moveToTrash(item1) as TrashMoveResult.Moved).item
        val t2 = (trashRepository.moveToTrash(item2) as TrashMoveResult.Moved).item

        // Original folder disappears before restore
        assertTrue(ephemeralDir.deleteRecursively())

        val restoreMissing = trashRepository.restoreToOriginalLocation(t1)
        assertTrue(restoreMissing is TrashRestoreResult.MissingOriginalLocation)
        assertEquals(2, trashRepository.getTrashSnapshot().size)

        // Restore t1 to user-selected folder
        val chosenDir = File(testRoot, "ChosenRestore").apply { mkdirs() }
        val toChosen = trashRepository.restoreToDirectory(t1, chosenDir)
        assertTrue(toChosen is TrashRestoreResult.Restored)
        assertTrue(File(chosenDir, "voice.mp3").exists())

        // Restore t2 to safe default folder
        val safeDir = trashRepository.getSafeDefaultRestoreDirectory()
        val toSafe = trashRepository.restoreToDirectory(t2, safeDir)
        assertTrue(toSafe is TrashRestoreResult.Restored)
        assertTrue(File(safeDir, "clip.mp4").exists())
        File(safeDir, "clip.mp4").delete()

        assertTrue(trashRepository.getTrashSnapshot().isEmpty())
    }

    @Test
    fun `permanent delete and empty trash erase files and database rows`() = runBlocking {
        val dir = File(testRoot, "PermDel").apply { mkdirs() }
        val a = createSampleFile(dir, "a.txt", "AAA")
        val b = createSampleFile(dir, "b.jpg", "BBB")
        val c = createSampleFile(dir, "c.zip", "CCC")

        val ta = (trashRepository.moveToTrash(a) as TrashMoveResult.Moved).item
        trashRepository.moveToTrash(b)
        trashRepository.moveToTrash(c)
        assertEquals(3, trashRepository.getTrashSnapshot().size)

        val delRes = trashRepository.permanentlyDelete(ta)
        assertTrue(delRes is TrashOpResult.Success)
        assertFalse(File(ta.trashedPath).exists())
        assertEquals(2, trashRepository.getTrashSnapshot().size)

        val emptyRes = trashRepository.emptyTrash()
        assertEquals(2, emptyRes.succeededCount)
        assertTrue(emptyRes.errors.isEmpty())
        assertTrue(trashRepository.getTrashSnapshot().isEmpty())
    }

    @Test
    fun `trashing non existent or system trash path returns error instead of faking success`() = runBlocking {
        val missingItem = FileItem(
            id = "missing",
            name = "ghost.txt",
            path = File(testRoot, "does_not_exist.txt").absolutePath,
            sizeBytes = 10,
            modifiedTime = System.currentTimeMillis(),
            isDirectory = false,
            category = FileCategory.DOCUMENTS
        )
        val missingRes = trashRepository.moveToTrash(missingItem)
        assertTrue(missingRes is TrashMoveResult.Error)
        assertTrue(trashRepository.getTrashSnapshot().isEmpty())

        val trashSelfItem = FileItem(
            id = "self",
            name = ".linkup_trash",
            path = trashRepository.trashRootDir.absolutePath,
            sizeBytes = 0,
            modifiedTime = System.currentTimeMillis(),
            isDirectory = true,
            category = FileCategory.OTHER
        )
        val selfRes = trashRepository.moveToTrash(trashSelfItem)
        assertTrue(selfRes is TrashMoveResult.Error)
    }

    @Test
    fun `trash screen empty state shows icon title and explanation without fake items`() {
        composeRule.setContent {
            LinkUpTheme {
                TrashScreen(
                    trashItems = emptyList(),
                    onRestoreItem = {},
                    onRestoreSelected = {},
                    onPermanentDeleteItem = {},
                    onPermanentDeleteSelected = {},
                    onEmptyTrash = {},
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithText("Trash").assertIsDisplayed()
        composeRule.onNodeWithTag("trash_filter_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("trash_empty_state").assertIsDisplayed()
        composeRule.onNodeWithText("Trash is empty").assertIsDisplayed()
        composeRule.onNodeWithText("Deleted files and folders will appear here.").assertIsDisplayed()
        composeRule.onNodeWithTag("trash_empty_button").assertDoesNotExist()
    }

    @Test
    fun `trash screen filters sorting menu actions selection mode and missing location prompt work end to end`() {
        BiometricAuthHelper.testCapabilitiesOverride = BiometricHardwareCapabilities(
            hasFingerprintHardware = true,
            hasFaceHardware = true,
            isBiometricEnrolled = true,
            statusMessage = "Biometric credentials ready",
            rawCanAuthenticateResult = BiometricManager.BIOMETRIC_SUCCESS
        )
        BiometricAuthHelper.testAuthenticateOverride = { _, _, onSuccess, _, _ ->
            onSuccess()
        }
        val sampleItems = listOf(
            TrashItem(
                id = "1",
                name = "alpha_photo.jpg",
                originalPath = "/storage/emulated/0/Pictures/alpha_photo.jpg",
                originalParentPath = "/storage/emulated/0/Pictures",
                trashedPath = File(testRoot, "t1").absolutePath,
                isDirectory = false,
                sizeBytes = 150_000,
                deletedAt = 1000L,
                extension = "jpg",
                mimeType = "image/jpeg",
                category = FileCategory.IMAGES
            ),
            TrashItem(
                id = "2",
                name = "bravo_clip.mp4",
                originalPath = "/storage/emulated/0/Movies/bravo_clip.mp4",
                originalParentPath = "/storage/emulated/0/Movies",
                trashedPath = File(testRoot, "t2").absolutePath,
                isDirectory = false,
                sizeBytes = 2_500_000,
                deletedAt = 3000L,
                extension = "mp4",
                mimeType = "video/mp4",
                category = FileCategory.VIDEOS
            ),
            TrashItem(
                id = "3",
                name = "charlie_song.mp3",
                originalPath = "/storage/emulated/0/Music/charlie_song.mp3",
                originalParentPath = "/storage/emulated/0/Music",
                trashedPath = File(testRoot, "t3").absolutePath,
                isDirectory = false,
                sizeBytes = 400_000,
                deletedAt = 2000L,
                extension = "mp3",
                mimeType = "audio/mpeg",
                category = FileCategory.AUDIO
            ),
            TrashItem(
                id = "4",
                name = "delta_report.pdf",
                originalPath = "/storage/emulated/0/Documents/delta_report.pdf",
                originalParentPath = "/storage/emulated/0/Documents",
                trashedPath = File(testRoot, "t4").absolutePath,
                isDirectory = false,
                sizeBytes = 85_000,
                deletedAt = 4000L,
                extension = "pdf",
                mimeType = "application/pdf",
                category = FileCategory.PDF
            ),
            TrashItem(
                id = "5",
                name = "echo_backup.zip",
                originalPath = "/storage/emulated/0/Download/echo_backup.zip",
                originalParentPath = "/storage/emulated/0/Download",
                trashedPath = File(testRoot, "t5").absolutePath,
                isDirectory = false,
                sizeBytes = 900_000,
                deletedAt = 5000L,
                extension = "zip",
                mimeType = "application/zip",
                category = FileCategory.ARCHIVES
            )
        )

        var itemsState by mutableStateOf(sampleItems)
        var missingQueue by mutableStateOf<List<TrashItem>>(emptyList())
        var lastRestored by mutableStateOf<List<String>>(emptyList())
        var lastPermDeleted by mutableStateOf<List<String>>(emptyList())
        var emptyTriggered by mutableStateOf(false)
        var safeDefaultUsed by mutableStateOf(false)

        composeRule.setContent {
            LinkUpTheme {
                TrashScreen(
                    trashItems = itemsState,
                    missingLocationItems = missingQueue,
                    accessibleRestoreFolders = listOf(File(testRoot, "Documents")),
                    safeDefaultRestorePath = "${testRoot.absolutePath}/Restored",
                    onRestoreItem = { item ->
                        lastRestored = listOf(item.id)
                    },
                    onRestoreSelected = { list ->
                        lastRestored = list.map { it.id }
                    },
                    onPermanentDeleteItem = { item ->
                        lastPermDeleted = listOf(item.id)
                        itemsState = itemsState.filterNot { it.id == item.id }
                    },
                    onPermanentDeleteSelected = { list ->
                        val ids = list.map { it.id }.toSet()
                        lastPermDeleted = ids.toList()
                        itemsState = itemsState.filterNot { ids.contains(it.id) }
                    },
                    onEmptyTrash = {
                        emptyTriggered = true
                        itemsState = emptyList()
                    },
                    onRestoreMissingToSafeDefault = {
                        safeDefaultUsed = true
                        missingQueue = emptyList()
                    },
                    onBack = {}
                )
            }
        }

        // Verify all filters work accurately
        composeRule.onNodeWithTag("trash_filter_images").performClick()
        composeRule.onNodeWithTag("trash_item_alpha_photo.jpg").assertIsDisplayed()
        composeRule.onNodeWithTag("trash_item_bravo_clip.mp4").assertDoesNotExist()

        composeRule.onNodeWithTag("trash_filter_videos").performClick()
        composeRule.onNodeWithTag("trash_item_bravo_clip.mp4").assertIsDisplayed()
        composeRule.onNodeWithTag("trash_item_alpha_photo.jpg").assertDoesNotExist()

        composeRule.onNodeWithTag("trash_filter_audio").performClick()
        composeRule.onNodeWithTag("trash_item_charlie_song.mp3").assertIsDisplayed()

        composeRule.onNodeWithTag("trash_filter_documents").performClick()
        composeRule.onNodeWithTag("trash_item_delta_report.pdf").assertIsDisplayed()

        composeRule.onNodeWithTag("trash_filter_other").performClick()
        composeRule.onNodeWithTag("trash_item_echo_backup.zip").assertIsDisplayed()

        composeRule.onNodeWithTag("trash_filter_all").performClick()

        // Open Sort Menu and switch to Name
        composeRule.onNodeWithTag("trash_sort_button").performClick()
        composeRule.onNodeWithTag("trash_sort_name").performClick()

        // Three-dot menu -> Details
        composeRule.onNodeWithTag("trash_more_alpha_photo.jpg").performClick()
        composeRule.onNodeWithTag("trash_menu_details_alpha_photo.jpg").performClick()
        composeRule.onNodeWithTag("trash_details_dialog_title").assertIsDisplayed()
        composeRule.onNodeWithText("/storage/emulated/0/Pictures/alpha_photo.jpg").assertIsDisplayed()
        composeRule.onNodeWithText("OK").performClick()

        // Three-dot menu -> Restore
        composeRule.onNodeWithTag("trash_more_alpha_photo.jpg").performClick()
        composeRule.onNodeWithTag("trash_menu_restore_alpha_photo.jpg").performClick()
        assertEquals(listOf("1"), lastRestored)

        // Three-dot menu -> Delete permanently with confirmation
        composeRule.onNodeWithTag("trash_more_bravo_clip.mp4").performClick()
        composeRule.onNodeWithTag("trash_menu_delete_bravo_clip.mp4").performClick()
        composeRule.onNodeWithTag("confirm_permanent_delete_button").performClick()
        assertEquals(listOf("2"), lastPermDeleted)
        composeRule.onNodeWithTag("trash_item_bravo_clip.mp4").assertDoesNotExist()

        // Enter multi-select mode -> Cancel -> Re-enter -> Select All -> Delete selected permanently
        composeRule.onNodeWithTag("trash_enter_select_button").performClick()
        composeRule.onNodeWithTag("trash_selection_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("trash_selection_cancel_text_button").performClick()
        composeRule.onNodeWithTag("trash_selection_bar").assertDoesNotExist()

        composeRule.onNodeWithTag("trash_enter_select_button").performClick()
        composeRule.onNodeWithTag("trash_selection_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("trash_select_all_button").performClick()
        composeRule.onNodeWithTag("trash_delete_selected_button").performClick()
        composeRule.onNodeWithTag("confirm_batch_permanent_delete_button").performClick()
        assertTrue(itemsState.isEmpty())

        // Re-populate item and test Empty Trash confirmation + Missing Location prompt
        itemsState = listOf(sampleItems.first())
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("trash_empty_button").performClick()
        composeRule.onNodeWithTag("confirm_empty_trash_button").performClick()
        assertTrue(emptyTriggered)
        assertTrue(itemsState.isEmpty())

        // Missing original location dialog
        missingQueue = listOf(sampleItems.first())
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Original Location Unavailable").assertIsDisplayed()
        composeRule.onNodeWithTag("restore_safe_default_button").performClick()
        assertTrue(safeDefaultUsed)
    }

    @Test
    fun `permanent delete batch delete and empty trash are blocked unless fingerprint or face authentication succeeds`() {
        BiometricAuthHelper.testCapabilitiesOverride = BiometricHardwareCapabilities(
            hasFingerprintHardware = true,
            hasFaceHardware = true,
            isBiometricEnrolled = true,
            statusMessage = "Biometric credentials ready",
            rawCanAuthenticateResult = BiometricManager.BIOMETRIC_SUCCESS
        )
        var shouldAuthenticate = false
        var authAttemptCount = 0
        BiometricAuthHelper.testAuthenticateOverride = { _, _, onSuccess, onError, _ ->
            authAttemptCount++
            if (shouldAuthenticate) {
                onSuccess()
            } else {
                onError("Fingerprint or Face ID not recognized.")
            }
        }

        val itemA = TrashItem(
            id = "a1",
            name = "secret_contract.pdf",
            originalPath = "/storage/emulated/0/Documents/secret_contract.pdf",
            originalParentPath = "/storage/emulated/0/Documents",
            trashedPath = File(testRoot, "secret_contract.pdf").absolutePath,
            isDirectory = false,
            sizeBytes = 50_000,
            deletedAt = 2000L,
            extension = "pdf",
            mimeType = "application/pdf",
            category = FileCategory.PDF
        )
        val itemB = TrashItem(
            id = "b2",
            name = "photo_vault.jpg",
            originalPath = "/storage/emulated/0/Pictures/photo_vault.jpg",
            originalParentPath = "/storage/emulated/0/Pictures",
            trashedPath = File(testRoot, "photo_vault.jpg").absolutePath,
            isDirectory = false,
            sizeBytes = 120_000,
            deletedAt = 1000L,
            extension = "jpg",
            mimeType = "image/jpeg",
            category = FileCategory.IMAGES
        )

        var itemsState by mutableStateOf(listOf(itemA, itemB))
        var singleDeleteCount = 0
        var batchDeleteCount = 0
        var emptyTrashCount = 0

        composeRule.setContent {
            LinkUpTheme {
                TrashScreen(
                    trashItems = itemsState,
                    onRestoreItem = {},
                    onRestoreSelected = {},
                    onPermanentDeleteItem = { target ->
                        singleDeleteCount++
                        itemsState = itemsState.filterNot { it.id == target.id }
                    },
                    onPermanentDeleteSelected = { list ->
                        batchDeleteCount++
                        val ids = list.map { it.id }.toSet()
                        itemsState = itemsState.filterNot { it.id in ids }
                    },
                    onEmptyTrash = {
                        emptyTrashCount++
                        itemsState = emptyList()
                    },
                    onBack = {}
                )
            }
        }

        // 1) Single permanent delete blocked when biometric fails
        composeRule.onNodeWithTag("trash_more_secret_contract.pdf").performClick()
        composeRule.onNodeWithTag("trash_menu_delete_secret_contract.pdf").performClick()
        composeRule.onNodeWithTag("confirm_permanent_delete_button").performClick()
        assertEquals(1, authAttemptCount)
        assertEquals(0, singleDeleteCount)
        assertEquals(2, itemsState.size)
        composeRule.onNodeWithTag("trash_biometric_error_banner").assertIsDisplayed()

        // 2) Batch permanent delete blocked when biometric fails
        composeRule.onNodeWithTag("trash_enter_select_button").performClick()
        composeRule.onNodeWithTag("trash_select_all_button").performClick()
        composeRule.onNodeWithTag("trash_delete_selected_button").performClick()
        composeRule.onNodeWithTag("confirm_batch_permanent_delete_button").performClick()
        assertEquals(2, authAttemptCount)
        assertEquals(0, batchDeleteCount)
        assertEquals(2, itemsState.size)

        // 3) Empty Trash blocked when biometric fails
        composeRule.onNodeWithTag("trash_empty_button").performClick()
        composeRule.onNodeWithTag("confirm_empty_trash_button").performClick()
        assertEquals(3, authAttemptCount)
        assertEquals(0, emptyTrashCount)
        assertEquals(2, itemsState.size)

        // 4) Once biometric authentication succeeds, permanent delete proceeds
        shouldAuthenticate = true
        composeRule.onNodeWithTag("trash_empty_button").performClick()
        composeRule.onNodeWithTag("confirm_empty_trash_button").performClick()
        assertEquals(4, authAttemptCount)
        assertEquals(1, emptyTrashCount)
        assertTrue(itemsState.isEmpty())
    }
}
