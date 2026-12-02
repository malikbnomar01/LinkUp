package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.ui.search.UnifiedSearchBarStrip
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.data.cloud.CloudAccount
import com.example.data.cloud.CloudBreadcrumb
import com.example.data.cloud.CloudBrowserUiState
import com.example.data.cloud.CloudConnectionStatus
import com.example.data.cloud.CloudFileItem
import com.example.data.cloud.CloudProvider
import com.example.data.model.FileCategory
import com.example.data.model.StorageSource
import com.example.ui.screens.FilesScreen
import com.example.ui.theme.LinkUpTheme
import com.example.ui.viewmodel.FileSortBy
import com.example.ui.viewmodel.ViewMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class FilesScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun filesScreenShowsLocalAndCloudStorageSwitcherAndOmitsCategoryFilterLabels() {
        composeRule.setContent {
            LinkUpTheme {
                FilesScreen(
                    currentSource = StorageSource.LOCAL,
                    availableSources = listOf(StorageSource.LOCAL),
                    currentPath = "/storage/emulated/0",
                    files = emptyList(),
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
                    onFileClick = {},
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
                    onCreateTextFile = { _, _ -> }
                )
            }
        }

        composeRule.waitForIdle()

        // Compact Local Storage | Cloud Storage switcher is shown
        composeRule.onNodeWithTag("source_tab_local").assertIsDisplayed()
        composeRule.onNodeWithTag("source_tab_cloud_storage").assertIsDisplayed()
        composeRule.onNodeWithText("Local Storage").assertIsDisplayed()
        composeRule.onNodeWithText("Cloud Storage").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("SD Card").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("USB / OTG").fetchSemanticsNodes().isEmpty())

        // Category labels ("All Files", "Images", "Videos", "Documents", etc.) are removed
        val removedLabels = listOf(
            "All Files",
            "Images",
            "Videos",
            "Audio",
            "Documents",
            "PDF",
            "APK",
            "Archives",
            "Applications",
            "Downloads",
            "Other Files"
        )
        removedLabels.forEach { label ->
            assertTrue(
                "Expected category label '$label' to be absent on FilesScreen",
                composeRule.onAllNodesWithText(label).fetchSemanticsNodes().isEmpty()
            )
        }
    }

    @Test
    fun filesScreenShowsSecondaryMountOnlyWhenAvailableAndCloudConnectCardWhenEmpty() {
        var connectClicked = false
        composeRule.setContent {
            LinkUpTheme {
                FilesScreen(
                    currentSource = StorageSource.LOCAL,
                    availableSources = listOf(StorageSource.LOCAL, StorageSource.SD_CARD),
                    currentPath = "/storage/emulated/0",
                    files = emptyList(),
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
                    onFileClick = {},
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
                    cloudAccounts = emptyList(),
                    onOpenCloudConnect = { connectClicked = true }
                )
            }
        }

        composeRule.waitForIdle()

        composeRule.onNodeWithTag("source_tab_local").assertIsDisplayed()
        composeRule.onNodeWithTag("source_tab_cloud_storage").assertIsDisplayed()
        composeRule.onNodeWithTag("source_tab_sd_card").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("USB / OTG").fetchSemanticsNodes().isEmpty())

        // Switch to Cloud Storage with 0 accounts connected -> shows "Connect a cloud account" card
        composeRule.onNodeWithTag("source_tab_cloud_storage").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("files_cloud_connect_card").assertIsDisplayed()
        composeRule.onNodeWithText("Connect a cloud account").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("fab_new_folder").fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithTag("files_cloud_connect_button").performClick()
        composeRule.waitForIdle()
        assertTrue(connectClicked)
    }

    @Test
    fun filesScreenRendersInlineCloudBrowserWhenGoogleDriveConnected() {
        val driveAccount = CloudAccount(
            id = "gd_1",
            provider = CloudProvider.GOOGLE_DRIVE,
            displayName = "Alex Mercer",
            emailOrUsername = "alex@gmail.com",
            storageName = "Google Drive",
            quotaTotalBytes = 15_000_000_000L,
            quotaUsedBytes = 3_000_000_000L,
            status = CloudConnectionStatus.CONNECTED
        )
        val cloudFile = CloudFileItem(
            id = "file_1",
            accountId = "gd_1",
            provider = CloudProvider.GOOGLE_DRIVE,
            name = "DriveReport.pdf",
            remotePath = "/DriveReport.pdf",
            parentId = "root",
            isDirectory = false,
            sizeBytes = 2048L,
            modifiedTimeMs = 1_700_000_000_000L,
            mimeType = "application/pdf"
        )
        val browserState = CloudBrowserUiState(
            activeAccountId = "gd_1",
            breadcrumbs = listOf(CloudBreadcrumb("root", "Google Drive")),
            items = listOf(cloudFile),
            isLoading = false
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
                        placeholder = "Search cloud files",
                        showTypeFilters = true,
                        selectedFilter = filter,
                        onSelectFilter = { filter = it },
                        requestFocusOnMount = false
                    )
                    FilesScreen(
                        currentSource = StorageSource.GOOGLE_DRIVE,
                        availableSources = listOf(StorageSource.LOCAL),
                        currentPath = "/storage/emulated/0",
                        files = emptyList(),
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
                        onFileClick = {},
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
                        cloudAccounts = listOf(driveAccount),
                        cloudBrowserState = browserState,
                        externalSearchQuery = query,
                        externalTypeFilter = filter,
                        onClearExternalSearch = { query = "" }
                    )
                }
            }
        }

        composeRule.waitForIdle()

        assertTrue(composeRule.onAllNodesWithTag("cloud_search_input").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("DriveReport.pdf").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_search_input").performTextInput("DriveReport")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("DriveReport.pdf").assertIsDisplayed()
    }
}
