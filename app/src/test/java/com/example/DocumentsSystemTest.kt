package com.example

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.FileManagerRepository
import com.example.data.local.IndexedFileEntity
import com.example.data.local.TrashRepository
import com.example.data.model.DocumentClassifier
import com.example.data.model.DocumentFilter
import com.example.data.model.FileItem
import com.example.data.model.TrashMoveResult
import com.example.data.model.TrashRestoreResult
import com.example.ui.screens.quickaccess.DocumentsScreen
import com.example.ui.theme.LinkUpTheme
import kotlinx.coroutines.flow.map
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
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class DocumentsSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var fileRepository: FileManagerRepository
    private lateinit var trashRepository: TrashRepository
    private lateinit var testRoot: File
    private lateinit var docsFolder: File
    private lateinit var archiveFolder: File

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
        testRoot = File(context.filesDir, "linkup_docs_test_${System.nanoTime()}").apply { mkdirs() }
        docsFolder = File(testRoot, "Documents").apply { mkdirs() }
        archiveFolder = File(testRoot, "Exported").apply { mkdirs() }

        runBlocking {
            database.trashDao().clearAll()
            database.indexedFileDao().clearAll()
            trashRepository.trashRootDir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            trashRepository.emptyTrash()
            database.trashDao().clearAll()
            database.indexedFileDao().clearAll()
        }
        testRoot.deleteRecursively()
    }

    private fun createAndIndexFile(parent: File, name: String, content: String = "content-$name"): FileItem {
        if (!parent.exists()) parent.mkdirs()
        val f = File(parent, name)
        f.writeText(content)
        val item = fileRepository.mapToFileItem(f)
        runBlocking {
            database.indexedFileDao().upsertOne(IndexedFileEntity.fromFileItem(item))
        }
        return item
    }

    @Test
    fun `classifier accurately maps document extensions and excludes media and trash`() {
        val pdf = createAndIndexFile(docsFolder, "report.pdf", "%PDF-1.4")
        val word = createAndIndexFile(docsFolder, "contract.docx")
        val excel = createAndIndexFile(docsFolder, "budget.xlsx")
        val csv = createAndIndexFile(docsFolder, "metrics.csv")
        val ppt = createAndIndexFile(docsFolder, "deck.pptx")
        val txt = createAndIndexFile(docsFolder, "notes.txt")
        val photo = createAndIndexFile(docsFolder, "photo.jpg")
        val trashedPdf = createAndIndexFile(File(testRoot, ".linkup_trash/123"), "old.pdf")

        assertEquals(DocumentFilter.PDF, DocumentClassifier.classify(pdf))
        assertEquals(DocumentFilter.WORD, DocumentClassifier.classify(word))
        assertEquals(DocumentFilter.EXCEL, DocumentClassifier.classify(excel))
        assertEquals(DocumentFilter.EXCEL, DocumentClassifier.classify(csv))
        assertEquals(DocumentFilter.POWERPOINT, DocumentClassifier.classify(ppt))
        assertEquals(DocumentFilter.TEXT, DocumentClassifier.classify(txt))
        assertNull(DocumentClassifier.classify(photo))
        assertNull(DocumentClassifier.classify(trashedPdf))
    }

    @Test
    fun `filter bar filters real documents across all six tabs`() {
        createAndIndexFile(docsFolder, "quarterly.pdf", "pdf-bytes")
        createAndIndexFile(docsFolder, "proposal.docx", "word-bytes")
        createAndIndexFile(docsFolder, "ledger.xlsx", "excel-bytes")
        createAndIndexFile(docsFolder, "roadmap.pptx", "ppt-bytes")
        createAndIndexFile(docsFolder, "readme.txt", "text-bytes")
        createAndIndexFile(docsFolder, "wallpaper.png", "png-bytes")

        composeRule.setContent {
            LinkUpTheme {
                val items by database.indexedFileDao().observeAll()
                    .map { list -> list.map { it.toFileItem() } }
                    .collectAsState(initial = emptyList())
                DocumentsScreen(
                    allDocuments = items,
                    hasStoragePermission = true,
                    confirmBeforeDelete = true,
                    onRequestStoragePermission = {},
                    onOpenDocument = {},
                    onShareDocument = {},
                    onRenameDocument = { _, _ -> },
                    onMoveDocument = { _, _ -> },
                    onCopyDocument = { _, _ -> },
                    onDeleteDocument = {},
                    getQuickFolders = { listOf(testRoot, docsFolder, archiveFolder) },
                    listSubdirectories = { emptyList() },
                    onCreateFolder = { _, _ -> null },
                    onBack = {}
                )
            }
        }

        // All filter shows the 5 real documents, never the PNG
        composeRule.onNodeWithTag("documents_filter_all").assertIsDisplayed()
        composeRule.onNodeWithTag("documents_filter_pdf").assertIsDisplayed()
        composeRule.onNodeWithTag("documents_filter_word").assertIsDisplayed()
        composeRule.onNodeWithTag("documents_filter_excel").assertIsDisplayed()
        composeRule.onNodeWithTag("documents_filter_powerpoint").assertIsDisplayed()
        composeRule.onNodeWithTag("documents_filter_text").assertIsDisplayed()

        composeRule.onNodeWithText("quarterly.pdf").assertIsDisplayed()
        composeRule.onNodeWithText("proposal.docx").assertIsDisplayed()
        composeRule.onNodeWithText("ledger.xlsx").assertIsDisplayed()
        composeRule.onNodeWithText("roadmap.pptx").assertIsDisplayed()
        composeRule.onNodeWithText("readme.txt").assertIsDisplayed()
        composeRule.onNodeWithText("wallpaper.png").assertDoesNotExist()

        // PDF
        composeRule.onNodeWithTag("documents_filter_pdf").performClick()
        composeRule.onNodeWithText("quarterly.pdf").assertIsDisplayed()
        composeRule.onNodeWithText("proposal.docx").assertDoesNotExist()

        // Word
        composeRule.onNodeWithTag("documents_filter_word").performClick()
        composeRule.onNodeWithText("proposal.docx").assertIsDisplayed()
        composeRule.onNodeWithText("quarterly.pdf").assertDoesNotExist()

        // Excel
        composeRule.onNodeWithTag("documents_filter_excel").performClick()
        composeRule.onNodeWithText("ledger.xlsx").assertIsDisplayed()
        composeRule.onNodeWithText("proposal.docx").assertDoesNotExist()

        // PowerPoint
        composeRule.onNodeWithTag("documents_filter_powerpoint").performClick()
        composeRule.onNodeWithText("roadmap.pptx").assertIsDisplayed()
        composeRule.onNodeWithText("ledger.xlsx").assertDoesNotExist()

        // Text
        composeRule.onNodeWithTag("documents_filter_text").performClick()
        composeRule.onNodeWithText("readme.txt").assertIsDisplayed()
        composeRule.onNodeWithText("roadmap.pptx").assertDoesNotExist()
    }

    @Test
    fun `three dot menu executes open share details rename copy move and trash delete on real files`() {
        val doc = createAndIndexFile(docsFolder, "memo.txt", "Hello LinkUp Document")
        var openedDoc: FileItem? = null
        var sharedDoc: FileItem? = null

        composeRule.setContent {
            LinkUpTheme {
                val items by database.indexedFileDao().observeAll()
                    .map { list -> list.map { it.toFileItem() } }
                    .collectAsState(initial = emptyList())
                DocumentsScreen(
                    allDocuments = items,
                    hasStoragePermission = true,
                    confirmBeforeDelete = true,
                    onRequestStoragePermission = {},
                    onOpenDocument = { openedDoc = it },
                    onShareDocument = { sharedDoc = it },
                    onRenameDocument = { target, newName ->
                        runBlocking { fileRepository.renameFileReturningDest(target.path, newName) }
                    },
                    onMoveDocument = { target, dest ->
                        runBlocking { fileRepository.moveFileReturningDest(target.path, dest) }
                    },
                    onCopyDocument = { target, dest ->
                        runBlocking { fileRepository.copyFile(target.path, dest) }
                    },
                    onDeleteDocument = { target ->
                        runBlocking {
                            val res = trashRepository.moveToTrash(target)
                            assertTrue(res is TrashMoveResult.Moved)
                        }
                    },
                    getQuickFolders = { listOf(testRoot, docsFolder, archiveFolder) },
                    listSubdirectories = { path ->
                        File(path).listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }.orEmpty()
                    },
                    onCreateFolder = { parent, name ->
                        val created = File(parent, name)
                        if (created.mkdirs()) created else null
                    },
                    onBack = {}
                )
            }
        }

        // Open
        composeRule.onNodeWithTag("document_more_memo.txt").performClick()
        composeRule.onNodeWithTag("document_menu_open_memo.txt").performClick()
        assertEquals(doc.path, openedDoc?.path)

        // Share
        composeRule.onNodeWithTag("document_more_memo.txt").performClick()
        composeRule.onNodeWithTag("document_menu_share_memo.txt").performClick()
        assertEquals(doc.path, sharedDoc?.path)

        // Details
        composeRule.onNodeWithTag("document_more_memo.txt").performClick()
        composeRule.onNodeWithTag("document_menu_details_memo.txt").performClick()
        composeRule.onNodeWithTag("document_details_dialog_title").assertIsDisplayed()
        composeRule.onNodeWithText(doc.path).assertIsDisplayed()
        composeRule.onNodeWithText("OK").performClick()

        // Rename memo.txt -> memo_v2.txt
        composeRule.onNodeWithTag("document_more_memo.txt").performClick()
        composeRule.onNodeWithTag("document_menu_rename_memo.txt").performClick()
        composeRule.onNodeWithTag("document_rename_dialog_title").assertIsDisplayed()
        composeRule.onNodeWithTag("document_rename_input").performTextReplacement("memo_v2.txt")
        composeRule.onNodeWithTag("confirm_document_rename_button").performClick()
        composeRule.waitForIdle()
        assertFalse(File(docsFolder, "memo.txt").exists())
        val renamedFile = File(docsFolder, "memo_v2.txt")
        assertTrue(renamedFile.exists())
        composeRule.onNodeWithText("memo_v2.txt").assertIsDisplayed()

        // Create a target folder "MovedDocs" via picker and Move renamedFile into it
        composeRule.onNodeWithTag("document_more_memo_v2.txt").performClick()
        composeRule.onNodeWithTag("document_menu_move_memo_v2.txt").performClick()
        composeRule.onNodeWithTag("picker_quick_${testRoot.name}").performClick()
        composeRule.onNodeWithTag("picker_new_folder_toggle").performClick()
        composeRule.onNodeWithTag("picker_new_folder_input").performTextReplacement("MovedDocs")
        composeRule.onNodeWithTag("picker_create_folder_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_document_folder_button").performClick()
        composeRule.waitForIdle()
        assertFalse(renamedFile.exists())
        val movedDir = File(testRoot, "MovedDocs")
        val movedFile = File(movedDir, "memo_v2.txt")
        assertTrue(movedFile.exists())

        // Copy movedFile into Exported folder (now 2 real documents named memo_v2.txt exist)
        composeRule.onNodeWithTag("document_more_memo_v2.txt").performClick()
        composeRule.onNodeWithTag("document_menu_copy_memo_v2.txt").performClick()
        composeRule.onNodeWithTag("picker_quick_Exported").performClick()
        composeRule.onNodeWithTag("confirm_document_folder_button").performClick()
        composeRule.waitForIdle()
        assertTrue(movedFile.exists())
        val copiedFile = File(archiveFolder, "memo_v2.txt")
        assertTrue(copiedFile.exists())
        assertEquals("Hello LinkUp Document", copiedFile.readText())
        assertEquals(
            2,
            composeRule.onAllNodesWithTag("document_item_memo_v2.txt").fetchSemanticsNodes().size
        )

        // Delete one memo_v2.txt -> moves to LinkUp Trash and preserves original path
        composeRule.onAllNodesWithTag("document_more_memo_v2.txt").onFirst().performClick()
        composeRule.onNodeWithTag("document_menu_delete_memo_v2.txt").performClick()
        composeRule.onNodeWithTag("confirm_document_delete_button").performClick()
        composeRule.waitForIdle()
        assertEquals(
            1,
            composeRule.onAllNodesWithTag("document_item_memo_v2.txt").fetchSemanticsNodes().size
        )

        val trashItems = runBlocking { trashRepository.getTrashSnapshot() }
        assertEquals(1, trashItems.size)
        val restored = runBlocking { trashRepository.restoreToOriginalLocation(trashItems[0]) }
        assertTrue(restored is TrashRestoreResult.Restored)
        assertNotNull(File(trashItems[0].originalPath).takeIf { it.exists() })
    }

    @Test
    fun `missing permission shows permission gate instead of fake documents`() {
        var permissionRequested = false
        composeRule.setContent {
            LinkUpTheme {
                DocumentsScreen(
                    allDocuments = emptyList(),
                    hasStoragePermission = false,
                    confirmBeforeDelete = true,
                    onRequestStoragePermission = { permissionRequested = true },
                    onOpenDocument = {},
                    onShareDocument = {},
                    onRenameDocument = { _, _ -> },
                    onMoveDocument = { _, _ -> },
                    onCopyDocument = { _, _ -> },
                    onDeleteDocument = {},
                    getQuickFolders = { emptyList() },
                    listSubdirectories = { emptyList() },
                    onCreateFolder = { _, _ -> null },
                    onBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("documents_permission_state").assertIsDisplayed()
        composeRule.onNodeWithTag("documents_grant_access_button").performClick()
        assertTrue(permissionRequested)
    }
}
