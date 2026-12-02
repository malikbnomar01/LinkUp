package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AuthManager
import com.example.data.local.AuthSessionStorage
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageScanState
import com.example.data.model.StorageSource
import com.example.data.model.TrashItem
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.quickaccess.TrashScreen
import com.example.ui.search.UnifiedSearchBarStrip
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.LinkUpTheme
import com.example.ui.viewmodel.FileSortBy
import com.example.ui.viewmodel.ViewMode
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class UnifiedSearchTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AuthManager.seedAuthenticatedSessionForTesting(context)
    }

    @After
    fun tearDown() {
        AuthSessionStorage(context).clearSession()
    }

    private fun sampleItem(
        name: String,
        category: FileCategory,
        isDirectory: Boolean = false
    ): FileItem {
        val ext = if (isDirectory) "" else name.substringAfterLast('.', "")
        return FileItem(
            id = "/storage/emulated/0/$name",
            name = name,
            path = "/storage/emulated/0/$name",
            sizeBytes = if (isDirectory) 0L else 2048L,
            modifiedTime = 1_700_000_000_000L,
            isDirectory = isDirectory,
            extension = ext,
            category = category,
            source = StorageSource.LOCAL
        )
    }

    @Test
    fun mainActivitySingleSearchEntryPointAdaptsDynamicallyAcrossMultiAndSingleTypePages() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitForIdle()

            // Exactly one top-bar search button on Home, zero inline duplicate search inputs
            composeRule.onAllNodesWithTag("topbar_search_button").assertCountEquals(1)
            composeRule.onAllNodesWithTag("unified_search_bar").assertCountEquals(0)

            // Expand search on Home (multi-type) -> shows bar and 6 filter chips
            composeRule.onNodeWithTag("topbar_search_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("unified_search_bar").assertIsDisplayed()
            composeRule.onNodeWithTag("unified_search_filter_row").assertIsDisplayed()
            UnifiedSearchTypeFilter.entries.forEach { filter ->
                composeRule.onNodeWithTag("unified_search_filter_${filter.name.lowercase()}").assertExists()
            }

            // Switching to Tools resets search state and single-type Tools hides filter row
            composeRule.onNodeWithTag("nav_tab_tools").performClick()
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag("unified_search_bar").assertCountEquals(0)
            composeRule.onAllNodesWithTag("topbar_search_button").assertCountEquals(1)

            composeRule.onNodeWithTag("topbar_search_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("unified_search_bar").assertIsDisplayed()
            composeRule.onAllNodesWithTag("unified_search_filter_row").assertCountEquals(0)

            // Typing matches tools case-insensitively, empty state on miss, clear restores
            composeRule.onNodeWithTag("unified_search_input").performTextInput("reader")
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Documents Reader").assertIsDisplayed()

            composeRule.onNodeWithTag("unified_search_input").performTextInput("zzznomatch")
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("tools_search_empty_state").assertIsDisplayed()
            composeRule.onNodeWithText("No results found").assertIsDisplayed()

            composeRule.onNodeWithTag("unified_search_clear").performClick()
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag("tools_search_empty_state").assertCountEquals(0)

            // Closing search bar preserves current page (Tools)
            composeRule.onNodeWithTag("unified_search_close").performClick()
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag("unified_search_bar").assertCountEquals(0)
            composeRule.onNodeWithTag("tools_screen").assertIsDisplayed()

            // Navigate to Home -> Quick Access -> Favorites (multi-type: filter chips visible)
            composeRule.onNodeWithTag("nav_tab_home").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("quick_access_quick_favorite").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("topbar_search_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("unified_search_filter_row").assertIsDisplayed()

            // Return from Favorites sub-page to Home -> Quick Access -> Music (single-type: no filter chips)
            composeRule.onNodeWithTag("unified_search_close").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("quick_access_quick_music").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("topbar_search_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("unified_search_bar").assertIsDisplayed()
            composeRule.onAllNodesWithTag("unified_search_filter_row").assertCountEquals(0)
        }
    }

    @Test
    fun multiTypeFilesScreenFiltersByAllSixChipsCaseInsensitiveAndOpensClickedResult() {
        val folder = sampleItem("WorkProjects", FileCategory.OTHER, isDirectory = true)
        val song = sampleItem("SunsetMelody.mp3", FileCategory.AUDIO)
        val video = sampleItem("HolidayClip.mp4", FileCategory.VIDEOS)
        val image = sampleItem("SunsetBeach.png", FileCategory.IMAGES)
        val doc = sampleItem("SunsetReport.pdf", FileCategory.PDF)

        var openedPath: String? = null

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    LinkUpTheme {
                        var query by remember { mutableStateOf("") }
                        var selectedFilter by remember { mutableStateOf(UnifiedSearchTypeFilter.ALL) }
                        Column {
                            UnifiedSearchBarStrip(
                                query = query,
                                onQueryChange = { query = it },
                                onClearQuery = { query = "" },
                                onClose = {
                                    query = ""
                                    selectedFilter = UnifiedSearchTypeFilter.ALL
                                },
                                placeholder = "Search current folder & category",
                                showTypeFilters = true,
                                selectedFilter = selectedFilter,
                                onSelectFilter = { selectedFilter = it },
                                requestFocusOnMount = false
                            )
                            FilesScreen(
                                currentSource = StorageSource.LOCAL,
                                availableSources = listOf(StorageSource.LOCAL),
                                currentPath = "/storage/emulated/0",
                                files = listOf(folder, song, video, image, doc),
                                viewMode = ViewMode.LIST,
                                sortBy = FileSortBy.NAME,
                                sortAscending = true,
                                selectedCategory = FileCategory.ALL,
                                selectedFiles = emptySet(),
                                isMultiSelectMode = false,
                                hasClipboard = false,
                                onSourceChange = {},
                                onNavigateTo = {},
                                onNavigateUp = {},
                                onToggleViewMode = {},
                                onSortChange = {},
                                onCategoryChange = {},
                                onFileClick = { openedPath = it.path },
                                onFileLongClick = {},
                                onFileFavoriteToggle = {},
                                onFileMoreClick = {},
                                onSelectAll = {},
                                onClearSelection = {},
                                onDeleteSelected = {},
                                onCopySelected = {},
                                onCutSelected = {},
                                onPasteClipboard = {},
                                onCompressSelected = {},
                                onCreateFolder = {},
                                onCreateTextFile = { _, _ -> },
                                hasStoragePermission = true,
                                onRequestStoragePermission = {},
                                onRefresh = {},
                                scanState = StorageScanState(),
                                externalSearchQuery = query,
                                externalTypeFilter = selectedFilter,
                                onClearExternalSearch = { query = "" }
                            )
                        }
                    }
                }
            }
            composeRule.waitForIdle()

        // Partial case-insensitive query "sunset" matches Music, Image, and PDF under All
        composeRule.onNodeWithTag("unified_search_input").performTextInput("sunset")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("SunsetMelody.mp3").assertIsDisplayed()
        composeRule.onNodeWithText("SunsetBeach.png").assertIsDisplayed()
        composeRule.onNodeWithText("SunsetReport.pdf").assertIsDisplayed()
        composeRule.onAllNodesWithText("HolidayClip.mp4").assertCountEquals(0)

        // Filter -> Music shows only SunsetMelody.mp3
        composeRule.onNodeWithTag("unified_search_filter_music").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("SunsetMelody.mp3").assertIsDisplayed()
        composeRule.onAllNodesWithText("SunsetBeach.png").assertCountEquals(0)
        composeRule.onAllNodesWithText("SunsetReport.pdf").assertCountEquals(0)

        // Filter -> Images shows only SunsetBeach.png
        composeRule.onNodeWithTag("unified_search_filter_images").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("SunsetBeach.png").assertIsDisplayed()
        composeRule.onAllNodesWithText("SunsetMelody.mp3").assertCountEquals(0)

        // Filter -> Documents shows only SunsetReport.pdf and clicking opens it normally
        composeRule.onNodeWithTag("unified_search_filter_documents").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("SunsetReport.pdf").assertIsDisplayed()
        composeRule.onNodeWithText("SunsetReport.pdf").performClick()
        composeRule.waitForIdle()
        assertEquals("/storage/emulated/0/SunsetReport.pdf", openedPath)

            // Clear query and switch back to All + Folders filter
            composeRule.onNodeWithTag("unified_search_clear").performClick()
            composeRule.onNodeWithTag("unified_search_filter_folders").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("WorkProjects").assertIsDisplayed()
            composeRule.onAllNodesWithText("HolidayClip.mp4").assertCountEquals(0)
        }
    }

    @Test
    fun trashScreenSearchRespectsContextIsolationAndEmptyState() {
        val trashDoc = TrashItem(
            id = "t1",
            name = "DeletedContract.docx",
            originalPath = "/docs/DeletedContract.docx",
            originalParentPath = "/docs",
            trashedPath = "/trash/DeletedContract.docx",
            isDirectory = false,
            sizeBytes = 1024L,
            extension = "docx",
            mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            category = FileCategory.DOCUMENTS,
            deletedAt = 1_700_000_000_000L,
            originalModifiedTime = 1_700_000_000_000L
        )
        val trashVideo = TrashItem(
            id = "t2",
            name = "DeletedClip.mp4",
            originalPath = "/videos/DeletedClip.mp4",
            originalParentPath = "/videos",
            trashedPath = "/trash/DeletedClip.mp4",
            isDirectory = false,
            sizeBytes = 4096L,
            extension = "mp4",
            mimeType = "video/mp4",
            category = FileCategory.VIDEOS,
            deletedAt = 1_700_000_000_000L,
            originalModifiedTime = 1_700_000_000_000L
        )

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    LinkUpTheme {
                        var query by remember { mutableStateOf("") }
                        var selectedFilter by remember { mutableStateOf(UnifiedSearchTypeFilter.ALL) }
                        Column {
                            UnifiedSearchBarStrip(
                                query = query,
                                onQueryChange = { query = it },
                                onClearQuery = { query = "" },
                                onClose = {
                                    query = ""
                                    selectedFilter = UnifiedSearchTypeFilter.ALL
                                },
                                placeholder = "Search trash items",
                                showTypeFilters = true,
                                selectedFilter = selectedFilter,
                                onSelectFilter = { selectedFilter = it },
                                requestFocusOnMount = false
                            )
                            TrashScreen(
                                trashItems = listOf(trashDoc, trashVideo),
                                missingLocationItems = emptyList(),
                                accessibleRestoreFolders = emptyList(),
                                safeDefaultRestorePath = "/storage/emulated/0",
                                onRestoreItem = {},
                                onRestoreSelected = {},
                                onPermanentDeleteItem = {},
                                onPermanentDeleteSelected = {},
                                onEmptyTrash = {},
                                onRestoreMissingToFolder = { _, _ -> },
                                onRestoreMissingToSafeDefault = {},
                                onPickSystemRestoreFolder = {},
                                onDismissMissingLocation = {},
                                onShowMessage = {},
                                onBack = {},
                                externalSearchQuery = query,
                                externalTypeFilter = selectedFilter,
                                onClearExternalSearch = { query = "" }
                            )
                        }
                    }
                }
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("unified_search_input").performTextInput("contract")
            composeRule.waitForIdle()
            composeRule.onNodeWithText("DeletedContract.docx").assertIsDisplayed()
            composeRule.onAllNodesWithText("DeletedClip.mp4").assertCountEquals(0)

            // Switching to Videos filter hides the docx and shows empty state
            composeRule.onNodeWithTag("unified_search_filter_videos").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("trash_search_empty_state").assertIsDisplayed()
            composeRule.onNodeWithText("No results found").assertIsDisplayed()

            // Restoring All + clearing brings back all deleted items
            composeRule.onNodeWithTag("unified_search_filter_all").performClick()
            composeRule.onNodeWithTag("unified_search_clear").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("DeletedContract.docx").assertIsDisplayed()
            composeRule.onNodeWithText("DeletedClip.mp4").assertIsDisplayed()
        }
    }

    @Test
    fun unifiedSearchMatcherHandlesAllSupportedCategoriesAndCaseInsensitiveQueries() {
        val folder = sampleItem("Taxes", FileCategory.OTHER, isDirectory = true)
        val song = sampleItem("Track01.flac", FileCategory.AUDIO)
        val vid = sampleItem("Trip.mkv", FileCategory.VIDEOS)
        val pic = sampleItem("Cover.webp", FileCategory.IMAGES)
        val doc = sampleItem("Notes.md", FileCategory.DOCUMENTS)

        assertTrue(UnifiedSearchMatcher.matchesFileItem(folder, "tax", UnifiedSearchTypeFilter.FOLDERS))
        assertFalse(UnifiedSearchMatcher.matchesFileItem(doc, "notes", UnifiedSearchTypeFilter.FOLDERS))
        assertTrue(UnifiedSearchMatcher.matchesFileItem(song, "TRACK01.FLAC", UnifiedSearchTypeFilter.MUSIC))
        assertTrue(UnifiedSearchMatcher.matchesFileItem(vid, "trip", UnifiedSearchTypeFilter.VIDEOS))
        assertTrue(UnifiedSearchMatcher.matchesFileItem(pic, "cover", UnifiedSearchTypeFilter.IMAGES))
        assertTrue(UnifiedSearchMatcher.matchesFileItem(doc, "md", UnifiedSearchTypeFilter.DOCUMENTS))
    }
}
