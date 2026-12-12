package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.ui.search.UnifiedSearchBarStrip
import com.example.ui.search.UnifiedSearchTypeFilter
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.FileManagerRepository
import com.example.data.local.HiddenItemRecord
import com.example.data.local.HiddenItemsRepository
import com.example.data.local.UnhideActionOutcome
import com.example.data.model.FileCategory
import com.example.data.model.StorageSource
import com.example.ui.screens.toolpages.HiddenFilesPage
import com.example.ui.theme.LinkUpTheme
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
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class HiddenItemsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `hide preserves content and original path excludes from listings and restores across restart`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sandbox = Files.createTempDirectory("linkup_hidden_test").toFile()
        try {
            File(context.filesDir, ".linkup_hidden_registry.json").delete()
            File(context.filesDir, ".linkup_hidden").deleteRecursively()

            val fileRepo = FileManagerRepository(context, indexedFileDao = null)
            val hiddenRepo = HiddenItemsRepository(context, indexedFileDao = null, fileRepository = fileRepo)
            fileRepo.hiddenPathsProvider = { hiddenRepo.getHiddenOriginalPathsNormalized() }

            val secretFile = File(sandbox, "tax_return.txt").apply { writeText("Tax Details 2026") }
            val visibleFile = File(sandbox, "public.txt").apply { writeText("Public File") }
            val secretFolder = File(sandbox, "PrivateAlbum").apply { mkdirs() }
            val insideFolderFile = File(secretFolder, "photo_note.txt").apply { writeText("Album Memory") }

            val itemFile = fileRepo.mapToFileItem(secretFile)
            val itemFolder = fileRepo.mapToFileItem(secretFolder)

            val summary = hiddenRepo.hideItems(listOf(itemFile, itemFolder))
            assertEquals(2, summary.hiddenRecords.size)
            assertFalse("Hidden file must not remain at original path", secretFile.exists())
            assertFalse("Hidden folder must not remain at original path", secretFolder.exists())
            assertTrue("Visible file must stay untouched", visibleFile.exists())

            // Normal directory listing & storage scan must exclude hidden items
            val listed = fileRepo.listFiles(sandbox.absolutePath, includeHidden = true)
            assertEquals(listOf("public.txt"), listed.map { it.name })

            val scanRes = fileRepo.scanAndIndexAll(
                customRoots = listOf(sandbox to StorageSource.LOCAL),
                includeMediaStore = false
            )
            assertFalse(scanRes.items.any { it.name == "tax_return.txt" || it.name == "photo_note.txt" })

            // Simulate app restart with fresh HiddenItemsRepository instance
            val restartedHiddenRepo = HiddenItemsRepository(context, indexedFileDao = null, fileRepository = fileRepo)
            val persisted = restartedHiddenRepo.getHiddenSnapshot()
            assertEquals(2, persisted.size)
            assertTrue(persisted.any { it.originalPath == secretFile.absolutePath })
            assertTrue(persisted.any { it.originalPath == secretFolder.absolutePath && it.isDirectory })
            assertTrue(restartedHiddenRepo.isPathHidden(secretFile.absolutePath))
            assertTrue(restartedHiddenRepo.isPathHidden(insideFolderFile.absolutePath))

            // Rename hidden file before restore
            val fileRecord = persisted.first { !it.isDirectory }
            val renameRes = restartedHiddenRepo.renameHiddenItem(fileRecord, "tax_2026_renamed.txt")
            assertTrue(renameRes is HiddenItemsRepository.ToolResultCompat.Success)

            // Restore hidden folder and verify nested file content is preserved
            val folderRecord = persisted.first { it.isDirectory }
            val restoreFolder = restartedHiddenRepo.unhideItem(folderRecord)
            assertTrue(restoreFolder is UnhideActionOutcome.Restored)
            assertTrue(secretFolder.exists())
            assertEquals("Album Memory", File(secretFolder, "photo_note.txt").readText())

            // Restore renamed file to original parent folder
            val updatedFileRecord = restartedHiddenRepo.getHiddenSnapshot().first { !it.isDirectory }
            val restoreFile = restartedHiddenRepo.unhideItem(updatedFileRecord)
            assertTrue(restoreFile is UnhideActionOutcome.Restored)
            assertEquals("Tax Details 2026", File(sandbox, "tax_2026_renamed.txt").readText())
            assertTrue(restartedHiddenRepo.getHiddenSnapshot().isEmpty())
        } finally {
            File(context.filesDir, ".linkup_hidden_registry.json").delete()
            File(context.filesDir, ".linkup_hidden").deleteRecursively()
            sandbox.deleteRecursively()
        }
    }

    @Test
    fun `move and permanently delete hidden items behave cleanly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sandbox = Files.createTempDirectory("linkup_hidden_move").toFile()
        try {
            File(context.filesDir, ".linkup_hidden_registry.json").delete()
            File(context.filesDir, ".linkup_hidden").deleteRecursively()

            val fileRepo = FileManagerRepository(context, indexedFileDao = null)
            val hiddenRepo = HiddenItemsRepository(context, indexedFileDao = null, fileRepository = fileRepo)

            val doc = File(sandbox, "draft.txt").apply { writeText("Draft Body") }
            val altDir = File(sandbox, "MovedTarget").apply { mkdirs() }
            val delFile = File(sandbox, "discard.txt").apply { writeText("Trash me") }

            val summary = hiddenRepo.hideItems(listOf(fileRepo.mapToFileItem(doc), fileRepo.mapToFileItem(delFile)))
            assertEquals(2, summary.hiddenRecords.size)

            val draftRec = summary.hiddenRecords.first { it.displayName == "draft.txt" }
            val moveKeepHidden = hiddenRepo.moveHiddenItem(draftRec, altDir, keepHidden = true)
            assertTrue(moveKeepHidden is HiddenItemsRepository.ToolResultCompat.Success)
            val updatedRec = hiddenRepo.getHiddenSnapshot().first { it.id == draftRec.id }
            assertEquals(altDir.absolutePath, updatedRec.originalParentPath)
            assertFalse("Keeping hidden should not reveal file yet", File(altDir, "draft.txt").exists())

            val unhideNow = hiddenRepo.unhideItem(updatedRec)
            assertTrue(unhideNow is UnhideActionOutcome.Restored)
            assertEquals("Draft Body", File(altDir, "draft.txt").readText())

            val discardRec = summary.hiddenRecords.first { it.displayName == "discard.txt" }
            val delRes = hiddenRepo.deleteHiddenItemPermanently(discardRec)
            assertTrue(delRes is HiddenItemsRepository.ToolResultCompat.Success)
            assertFalse(File(discardRec.hiddenPath).exists())
            assertTrue(hiddenRepo.getHiddenSnapshot().isEmpty())
        } finally {
            File(context.filesDir, ".linkup_hidden_registry.json").delete()
            File(context.filesDir, ".linkup_hidden").deleteRecursively()
            sandbox.deleteRecursively()
        }
    }

    @Test
    fun `hidden items page displays original path and filters search results`() {
        val records = listOf(
            HiddenItemRecord(
                id = "id-1",
                displayName = "PassportScan.pdf",
                originalPath = "/storage/emulated/0/Documents/PassportScan.pdf",
                originalParentPath = "/storage/emulated/0/Documents",
                hiddenPath = "/data/user/0/com.example/files/.linkup_hidden/id-1/PassportScan.pdf",
                isDirectory = false,
                sizeBytes = 4096L,
                mimeType = "application/pdf",
                categoryName = FileCategory.PDF.name,
                hiddenAtMs = 1_700_000_000_000L
            ),
            HiddenItemRecord(
                id = "id-2",
                displayName = "VacationPhotos",
                originalPath = "/storage/emulated/0/DCIM/VacationPhotos",
                originalParentPath = "/storage/emulated/0/DCIM",
                hiddenPath = "/data/user/0/com.example/files/.linkup_hidden/id-2/VacationPhotos",
                isDirectory = true,
                sizeBytes = 102400L,
                mimeType = "inode/directory",
                categoryName = FileCategory.OTHER.name,
                hiddenAtMs = 1_700_000_000_000L,
                childCount = 12
            )
        )

        composeRule.setContent {
            LinkUpTheme {
                var query by remember { mutableStateOf("") }
                var filter by remember { mutableStateOf(UnifiedSearchTypeFilter.ALL) }
                Column {
                    UnifiedSearchBarStrip(
                        query = query,
                        onQueryChange = { query = it },
                        onClearQuery = { query = "" },
                        onClose = { query = "" },
                        placeholder = "Search hidden items",
                        showTypeFilters = true,
                        selectedFilter = filter,
                        onSelectFilter = { filter = it },
                        requestFocusOnMount = false
                    )
                    HiddenFilesPage(
                        hiddenRecords = records,
                        onBack = {},
                        externalSearchQuery = query,
                        externalTypeFilter = filter,
                        onClearExternalSearch = { query = "" }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithText("PassportScan.pdf").assertIsDisplayed()
        composeRule.onNodeWithText("/storage/emulated/0/Documents/PassportScan.pdf").assertIsDisplayed()
        composeRule.onNodeWithText("VacationPhotos").assertIsDisplayed()

        composeRule.onNodeWithTag("unified_search_input").performTextInput("Passport")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("PassportScan.pdf").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("VacationPhotos").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `tools screen shows Hidden Items in Premium tab with crown and opens hidden_files when active`() {
        var clickedToolId: String? = null
        composeRule.setContent {
            LinkUpTheme {
                com.example.ui.screens.ToolsScreen(
                    onToolClick = { clickedToolId = it },
                    isPremiumActive = true,
                    showHiddenSpace = false
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("Hidden Items").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("tool_tab_premium").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("premium_tool_card_hidden_files").assertIsDisplayed()
        composeRule.onNodeWithText("Hidden Items").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_premium_crown_hidden_files", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("tool_premium_label_hidden_files", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("premium_tool_card_hidden_files").performClick()
        composeRule.waitForIdle()
        assertEquals("hidden_files", clickedToolId)
    }

    @Test
    fun `scanDeviceHiddenItems discovers dot-hidden files and folders without modifying them and reveals only on explicit unhide`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sandbox = Files.createTempDirectory("linkup_dot_hidden_scan").toFile()
        try {
            File(context.filesDir, ".linkup_hidden_registry.json").delete()
            File(context.filesDir, ".linkup_hidden").deleteRecursively()

            val fileRepo = FileManagerRepository(context, indexedFileDao = null)
            val hiddenRepo = HiddenItemsRepository(context, indexedFileDao = null, fileRepository = fileRepo)

            val dotFile = File(sandbox, ".secret_notes.txt").apply { writeText("Top secret notes") }
            val dotFolder = File(sandbox, ".private_vault_dir").apply { mkdirs() }
            val nestedVisible = File(dotFolder, "receipt.pdf").apply { writeText("PDF_BYTES") }
            val normalFile = File(sandbox, "visible.txt").apply { writeText("Normal file") }

            val discovered = hiddenRepo.scanDeviceHiddenItems(customRoots = listOf(sandbox))
            assertTrue(discovered.any { it.displayName == ".secret_notes.txt" && !it.isDirectory && it.isDeviceDotHidden })
            assertTrue(discovered.any { it.displayName == ".private_vault_dir" && it.isDirectory && it.isDeviceDotHidden })
            assertFalse(discovered.any { it.displayName == "visible.txt" })

            // Verify scanning never modified, deleted, or revealed any file
            assertTrue(dotFile.exists())
            assertTrue(dotFolder.exists())
            assertTrue(nestedVisible.exists())
            assertTrue(normalFile.exists())

            val fileRec = discovered.first { it.displayName == ".secret_notes.txt" }
            assertEquals(dotFile.absolutePath, fileRec.originalPath)
            assertTrue(fileRec.sizeBytes > 0L)
            assertEquals("Document", fileRec.itemTypeLabel)

            // Folder children listing works cleanly
            val folderRec = discovered.first { it.displayName == ".private_vault_dir" }
            val children = hiddenRepo.listHiddenFolderChildren(folderRec)
            assertEquals(listOf("receipt.pdf"), children.map { it.name })

            // Explicit unhide/reveal strips leading dot safely
            val revealRes = hiddenRepo.unhideItem(fileRec)
            assertTrue(revealRes is UnhideActionOutcome.Restored)
            val restored = (revealRes as UnhideActionOutcome.Restored).restoredFile
            assertEquals("secret_notes.txt", restored.name)
            assertEquals("Top secret notes", restored.readText())
            assertFalse(dotFile.exists())
        } finally {
            File(context.filesDir, ".linkup_hidden_registry.json").delete()
            File(context.filesDir, ".linkup_hidden").deleteRecursively()
            sandbox.deleteRecursively()
        }
    }
}
