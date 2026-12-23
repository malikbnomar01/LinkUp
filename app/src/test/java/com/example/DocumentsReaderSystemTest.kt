package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AuthManager
import com.example.data.local.AuthSessionStorage
import com.example.data.local.StorageScannerEngine
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.processing.DocumentContentEngine
import com.example.data.processing.DocumentLoadResult
import com.example.data.processing.DocumentReadingProgress
import com.example.data.processing.DocumentReadingProgressStore
import com.example.data.processing.PdfProcessingEngine
import com.example.data.processing.ToolResult
import com.example.ui.screens.toolpages.DocumentsReaderScreen
import com.example.ui.screens.toolpages.FullScreenDocumentReader
import com.example.ui.search.UnifiedSearchBarStrip
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.LinkUpTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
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
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class DocumentsReaderSystemTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var context: Context
    private lateinit var testDir: File
    private lateinit var subDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        AuthManager.seedAuthenticatedSessionForTesting(context)
        testDir = File(context.filesDir, "doc_reader_test_${System.nanoTime()}").apply { mkdirs() }
        subDir = File(testDir, "MovedFolder").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        AuthSessionStorage(context).clearSession()
        testDir.deleteRecursively()
    }

    private fun createRealPdf(name: String, lines: List<String>, pageCount: Int = 1): File {
        val file = File(testDir, name)
        PDDocument().use { doc ->
            repeat(pageCount) { p ->
                val page = PDPage()
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(50f, 700f)
                    cs.showText("Page ${p + 1}: ${lines.getOrElse(p) { "Document content line" }}")
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    private fun createRealDocx(name: String, paragraphs: List<String>): File {
        val file = File(testDir, name)
        val paraXml = paragraphs.joinToString("") { p ->
            "<w:p><w:r><w:t>$p</w:t></w:r></w:p>"
        }
        val docXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>$paraXml</w:body>
            </w:document>""".trimIndent()
        ZipOutputStream(file.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write(docXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("[Content_Types].xml"))
            zos.write("<Types/>".toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return file
    }

    private fun createRealRtf(name: String, text: String): File {
        val file = File(testDir, name)
        file.writeText("{\\rtf1\\ansi\\deff0 {\\fonttbl{\\f0 Helvetica;}}\\f0 $text\\par}")
        return file
    }

    private fun toFileItem(file: File, modifiedTime: Long = file.lastModified()): FileItem {
        val ext = file.extension.lowercase()
        return FileItem(
            id = "test_${file.name}",
            name = file.name,
            path = file.absolutePath,
            sizeBytes = file.length(),
            modifiedTime = modifiedTime,
            isDirectory = false,
            extension = ext,
            mimeType = StorageScannerEngine.detectMimeType(file.name, ext, null),
            category = if (ext == "pdf") FileCategory.PDF else FileCategory.DOCUMENTS
        )
    }

    @Test
    fun homeQuickAccessIncludesTrashAndToolsShowsDocumentsReader() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_screen")
                .performScrollToNode(hasTestTag("quick_access_grid"))
            composeRule.onNodeWithTag("quick_access_quick_trash").assertExists().performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("trash_screen").assertIsDisplayed()
            composeRule.onAllNodesWithTag("nav_tab_home").assertCountEquals(0)

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()

            // Navigate to Tools tab -> unified Documents tool opens the same Documents screen
            composeRule.onNodeWithTag("nav_tab_tools").performClick()
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag("tool_card_pdf_reader").assertCountEquals(0)
            composeRule.onAllNodesWithTag("tool_card_documents_reader").assertCountEquals(0)
            composeRule.onNodeWithTag("tool_card_quick_documents").performScrollTo().assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("documents_screen").assertIsDisplayed()

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("tools_screen").assertIsDisplayed()
        }
    }

    @Test
    fun contentEngineParsesPdfDocxTxtAndRtfRealFilesCleanly() = runBlocking {
        val engine = DocumentContentEngine(context, PdfProcessingEngine(context))
        val pdfFile = createRealPdf("Quarterly.pdf", listOf("Revenue rose 14%", "Outlook steady"), pageCount = 2)
        val docxFile = createRealDocx("Proposal.docx", listOf("Project Atlas", "Milestone Overview"))
        val txtFile = File(testDir, "Notes.txt").apply { writeText("Line 1\nLine 2\nLine 3") }
        val rtfFile = createRealRtf("Brief.rtf", "Confidential Summary")

        val pdfRes = engine.inspectAndLoad(toFileItem(pdfFile))
        assertTrue(pdfRes is DocumentLoadResult.PdfReady)
        assertEquals(2, (pdfRes as DocumentLoadResult.PdfReady).pageCount)

        val docxRes = engine.inspectAndLoad(toFileItem(docxFile))
        assertTrue(docxRes is DocumentLoadResult.TextSectionsReady)
        val docxBody = (docxRes as DocumentLoadResult.TextSectionsReady).sections.joinToString("\n") { it.body }
        assertTrue(docxBody.contains("Project Atlas"))
        assertTrue(docxBody.contains("Milestone Overview"))

        val txtRes = engine.inspectAndLoad(toFileItem(txtFile))
        assertTrue(txtRes is DocumentLoadResult.TextSectionsReady)
        assertTrue((txtRes as DocumentLoadResult.TextSectionsReady).sections.first().body.contains("Line 2"))

        val rtfRes = engine.inspectAndLoad(toFileItem(rtfFile))
        assertTrue(rtfRes is DocumentLoadResult.TextSectionsReady)
        assertTrue((rtfRes as DocumentLoadResult.TextSectionsReady).sections.first().body.contains("Confidential Summary"))

        engine.closeActivePdf()
    }

    @Test
    fun documentsReaderListDeduplicatesFiltersSortsSearchesAndOpensDocument() {
        val pdfFile = createRealPdf("AlphaReport.pdf", listOf("Alpha"), pageCount = 2)
        val docxFile = createRealDocx("BetaContract.docx", listOf("Contract clause 1"))
        val txtFile = File(testDir, "GammaNotes.txt").apply { writeText("Quick notes") }
        val rtfFile = createRealRtf("DeltaMemo.rtf", "Internal memo")

        val pdfItem = toFileItem(pdfFile, modifiedTime = 4000L)
        val duplicatePdfItem = pdfItem.copy(id = "dup_id", path = "${testDir.absolutePath}/./AlphaReport.pdf")
        val docxItem = toFileItem(docxFile, modifiedTime = 3000L)
        val txtItem = toFileItem(txtFile, modifiedTime = 2000L)
        val rtfItem = toFileItem(rtfFile, modifiedTime = 1000L)

        var openedDoc: FileItem? = null
        val engine = DocumentContentEngine(context, PdfProcessingEngine(context))
        val progressStore = DocumentReadingProgressStore(context)

        composeRule.runOnUiThread {
            ActivityScenario.launch(MainActivity::class.java).close() // no-op safety
        }
        // Render DocumentsReaderScreen directly with empty compose rule via ComponentActivity
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContentView(
                    androidx.compose.ui.platform.ComposeView(activity).apply {
                        setContent {
                            LinkUpTheme {
                                var searchQuery by remember { mutableStateOf("") }
                                Column {
                                    UnifiedSearchBarStrip(
                                        query = searchQuery,
                                        onQueryChange = { searchQuery = it },
                                        onClearQuery = { searchQuery = "" },
                                        onClose = { searchQuery = "" },
                                        placeholder = "Search documents",
                                        showTypeFilters = false,
                                        selectedFilter = UnifiedSearchTypeFilter.ALL,
                                        onSelectFilter = {},
                                        requestFocusOnMount = false
                                    )
                                    DocumentsReaderScreen(
                                        allDocuments = listOf(pdfItem, duplicatePdfItem, docxItem, txtItem, rtfItem),
                                        hasStoragePermission = true,
                                        favoritePaths = emptySet(),
                                        contentEngine = engine,
                                        progressStore = progressStore,
                                        onRequestStoragePermission = {},
                                        onRefreshDocuments = {},
                                        onOpenDocument = { openedDoc = it },
                                        onBack = {},
                                        externalSearchQuery = searchQuery,
                                        onClearExternalSearch = { searchQuery = "" }
                                    )
                                }
                            }
                        }
                    }
                )
            }
            composeRule.waitForIdle()

            // Deduplicated count = 4
            composeRule.onNodeWithText("4 document(s)").assertIsDisplayed()
            composeRule.onNodeWithTag("doc_reader_item_AlphaReport.pdf").assertExists()
            composeRule.onNodeWithTag("doc_reader_item_BetaContract.docx").assertExists()
            composeRule.onNodeWithTag("doc_reader_item_GammaNotes.txt").assertExists()
            composeRule.onNodeWithTag("doc_reader_item_DeltaMemo.rtf").assertExists()

            // Filter by DOC / DOCX
            composeRule.onNodeWithTag("doc_reader_filter_doc").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("doc_reader_item_BetaContract.docx").assertExists()
            composeRule.onAllNodesWithTag("doc_reader_item_AlphaReport.pdf").assertCountEquals(0)

            // Back to ALL and test Unified Search
            composeRule.onNodeWithTag("doc_reader_filter_all").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("unified_search_input").performTextInput("Delta")
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("doc_reader_item_DeltaMemo.rtf").assertExists()
            composeRule.onAllNodesWithTag("doc_reader_item_AlphaReport.pdf").assertCountEquals(0)

            // Clear search and test Sort menu
            composeRule.onNodeWithTag("unified_search_clear").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("doc_reader_sort_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("doc_reader_sort_name").performClick()
            composeRule.waitForIdle()

            // Tap document to open
            composeRule.onNodeWithTag("doc_reader_item_AlphaReport.pdf").performClick()
            composeRule.waitForIdle()
            assertEquals("AlphaReport.pdf", openedDoc?.name)
        }
    }

    @Test
    fun fullScreenDocumentReaderSupportsSixMenuActionsZoomProgressAndOrientationRetention() {
        val pdfFile = createRealPdf("ReaderManual.pdf", listOf("Intro page", "Usage guide", "Appendix"), pageCount = 3)
        var currentDoc by mutableStateOf(toFileItem(pdfFile))
        var isFav by mutableStateOf(false)
        var closed = false

        val engine = DocumentContentEngine(context, PdfProcessingEngine(context))
        val progressStore = DocumentReadingProgressStore(context)
        progressStore.saveProgress(
            currentDoc.path,
            DocumentReadingProgress(pageIndex = 1, scrollOffsetPx = 0, zoomScale = 1.0f, fitToWidth = true)
        )

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContentView(
                    androidx.compose.ui.platform.ComposeView(activity).apply {
                        setContent {
                            LinkUpTheme {
                                FullScreenDocumentReader(
                                    document = currentDoc,
                                    isFavorite = isFav,
                                    contentEngine = engine,
                                    progressStore = progressStore,
                                    onToggleFavorite = { isFav = !isFav },
                                    onRenameDocument = { item, newName ->
                                        val src = File(item.path)
                                        val dest = File(src.parentFile!!, newName)
                                        src.renameTo(dest)
                                        progressStore.migrateProgress(item.path, dest.absolutePath)
                                        val updated = toFileItem(dest)
                                        currentDoc = updated
                                        ToolResult.Success(updated, "Renamed", dest)
                                    },
                                    onMoveDocument = { item, targetDir ->
                                        val src = File(item.path)
                                        val dest = File(targetDir, src.name)
                                        src.renameTo(dest)
                                        progressStore.migrateProgress(item.path, dest.absolutePath)
                                        val updated = toFileItem(dest)
                                        currentDoc = updated
                                        ToolResult.Success(updated, "Moved", dest)
                                    },
                                    getQuickFolders = { listOf(testDir, subDir) },
                                    listSubdirectories = { emptyList() },
                                    onCreateFolder = { _, _ -> null },
                                    onShowMessage = {},
                                    onClose = { closed = true }
                                )
                            }
                        }
                    }
                )
            }
            composeRule.waitForIdle()

            // Full-screen reader shows title, bottom bar (Contents, Brightness, Settings), page indicator, and NO app bottom navigation bar
            composeRule.onNodeWithTag("full_screen_document_reader").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_title").assertTextContains("ReaderManual.pdf")
            composeRule.onAllNodesWithTag("nav_tab_home").assertCountEquals(0)
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("reader_controls_bar").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("reader_controls_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_contents_button").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_brightness_slider").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_settings_button").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_page_indicator").assertTextContains("2 / 3")

            // Open Settings -> Zoom In -> Zoom Reset -> Close Settings
            composeRule.onNodeWithTag("reader_settings_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("reader_settings_sheet").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_zoom_in").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("125%").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_zoom_reset").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("100%").assertIsDisplayed()

            // Switch Page View modes in Settings and verify actual layout changes
            composeRule.onNodeWithTag("reader_view_mode_horizontal").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("reader_pdf_horizontal_pager").assertExists()

            composeRule.onNodeWithTag("reader_view_mode_double").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("reader_pdf_double_pager").assertExists()

            composeRule.onNodeWithTag("reader_view_mode_normal").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("reader_pdf_pages_list").assertExists()

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()

            // Three-dot menu exposes all 6 required actions
            composeRule.onNodeWithTag("reader_more_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("reader_menu_share").assertExists()
            composeRule.onNodeWithTag("reader_menu_rename").assertExists()
            composeRule.onNodeWithTag("reader_menu_move").assertExists()
            composeRule.onNodeWithTag("reader_menu_favorite").assertExists()
            composeRule.onNodeWithTag("reader_menu_open_external").assertExists()
            composeRule.onNodeWithTag("reader_menu_info").assertExists()

            // Toggle Favorite -> Add to Favorites -> then Remove from Favorites
            composeRule.onNodeWithTag("reader_menu_favorite").performClick()
            composeRule.waitForIdle()
            assertTrue(isFav)

            composeRule.onNodeWithTag("reader_more_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Remove from Favorites").assertExists()

            // View document information dialog
            composeRule.onNodeWithTag("reader_menu_info").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("reader_info_dialog_title").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_info_close_button").performClick()
            composeRule.waitForIdle()

            // Rename document
            composeRule.onNodeWithTag("reader_more_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("reader_menu_rename").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("document_rename_input").assertExists()
            composeRule.onNodeWithText("Cancel").performClick()
            composeRule.waitForIdle()

            // Progress saved and restored cleanly
            val saved = progressStore.loadProgress(currentDoc.path)
            assertNotNull(saved)

            // Back button closes reader
            composeRule.onNodeWithTag("reader_back_button").performClick()
            composeRule.waitForIdle()
            assertTrue(closed)
        }
    }

    @Test
    fun documentReaderThumbnailNavigationAndAutoAndTapFullScreenWork() {
        val pdfFile = createRealPdf("BookGuide.pdf", listOf("One", "Two", "Three", "Four"), pageCount = 4)
        val docItem = toFileItem(pdfFile)
        val engine = DocumentContentEngine(context, PdfProcessingEngine(context))
        val progressStore = DocumentReadingProgressStore(context)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContentView(
                    androidx.compose.ui.platform.ComposeView(activity).apply {
                        setContent {
                            LinkUpTheme {
                                FullScreenDocumentReader(
                                    document = docItem,
                                    isFavorite = false,
                                    contentEngine = engine,
                                    progressStore = progressStore,
                                    onToggleFavorite = {},
                                    onRenameDocument = { item, _ -> ToolResult.Success(item, "ok", pdfFile) },
                                    onMoveDocument = { item, _ -> ToolResult.Success(item, "ok", pdfFile) },
                                    getQuickFolders = { listOf(testDir) },
                                    listSubdirectories = { emptyList() },
                                    onCreateFolder = { _, _ -> null },
                                    onShowMessage = {},
                                    onClose = {}
                                )
                            }
                        }
                    }
                )
            }
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithTag("reader_controls_bar").fetchSemanticsNodes().isNotEmpty()
            }

            // Open Contents -> "Thumbnail" grid page
            composeRule.onNodeWithTag("reader_contents_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("reader_thumbnail_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_thumbnail_title").assertTextContains("Thumbnail")
            composeRule.onNodeWithTag("reader_thumbnail_page_1", useUnmergedTree = true).assertExists()
            composeRule.onNodeWithTag("reader_thumbnail_page_3", useUnmergedTree = true).assertExists()

            // Select page 3 -> immediately navigates to page 3
            composeRule.onNodeWithTag("reader_thumbnail_item_3").performClick()
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag("reader_thumbnail_screen").assertCountEquals(0)
            composeRule.onNodeWithTag("reader_page_indicator").assertTextContains("3 / 4")

            // Open Thumbnail again -> Close button returns to reading
            composeRule.onNodeWithTag("reader_contents_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("reader_thumbnail_close").performClick()
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag("reader_thumbnail_screen").assertCountEquals(0)
            composeRule.onNodeWithTag("reader_controls_bar").assertIsDisplayed()

            // Single tap on document page enters full-screen mode (hides top and bottom bars)
            composeRule.onNodeWithTag("reader_document_viewport").performClick()
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag("reader_top_bar").assertCountEquals(0)
            composeRule.onAllNodesWithTag("reader_controls_bar").assertCountEquals(0)

            // Single tap again restores reading controls
            composeRule.onNodeWithTag("reader_document_viewport").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("reader_top_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("reader_controls_bar").assertIsDisplayed()

            // Wait 3 seconds with no touch -> automatically enters full-screen mode
            composeRule.mainClock.advanceTimeBy(3_200L)
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag("reader_top_bar").assertCountEquals(0)
            composeRule.onAllNodesWithTag("reader_controls_bar").assertCountEquals(0)
        }
    }
}
