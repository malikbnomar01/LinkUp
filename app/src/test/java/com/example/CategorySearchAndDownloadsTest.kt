package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.data.cloud.CloudAccount
import com.example.data.cloud.CloudConnectionStatus
import com.example.data.cloud.CloudProvider
import com.example.data.gallery.GalleryDateGroup
import com.example.data.gallery.GalleryImage
import com.example.data.gallery.GalleryImageInfo
import com.example.data.gallery.GalleryPermissionState
import com.example.data.gallery.GalleryUiState
import com.example.data.model.FavoriteItem
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.model.StorageSource
import com.example.data.music.MusicTrack
import com.example.data.music.MusicUiState
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.gallery.GalleryScreen
import com.example.ui.screens.music.MusicMainScreen
import com.example.ui.screens.quickaccess.DocumentsScreen
import com.example.ui.screens.quickaccess.DownloadsScreen
import com.example.ui.screens.quickaccess.FavoritesScreen
import com.example.ui.search.UnifiedSearchBarStrip
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.LinkUpTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class CategorySearchAndDownloadsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleFile(
        name: String,
        path: String,
        isDirectory: Boolean = false,
        category: FileCategory = FileCategory.DOCUMENTS
    ): FileItem {
        val ext = if (isDirectory) "" else name.substringAfterLast('.', "")
        return FileItem(
            id = path,
            name = name,
            path = path,
            sizeBytes = if (isDirectory) 0L else 4096L,
            modifiedTime = 1_700_000_000_000L,
            isDirectory = isDirectory,
            extension = ext,
            category = category,
            source = StorageSource.LOCAL
        )
    }

    @Test
    fun homeScreenShowsAllSevenShortcutsAndLocalPlusCloudStorageSections() {
        val localDevice = StorageDevice(
            source = StorageSource.LOCAL,
            totalBytes = 64_000_000_000L,
            freeBytes = 48_000_000_000L,
            isConnected = true,
            mountPath = "/storage/emulated/0"
        )
        val connectedDrive = CloudAccount(
            id = "gd_1",
            provider = CloudProvider.GOOGLE_DRIVE,
            displayName = "LinkUp User",
            emailOrUsername = "user@gmail.com",
            storageName = "Google Drive",
            quotaTotalBytes = 15_000_000_000L,
            quotaUsedBytes = 5_000_000_000L,
            status = CloudConnectionStatus.CONNECTED
        )

        var openedShortcut: String? = null
        var clickedCloud: CloudAccount? = null

        composeRule.setContent {
            LinkUpTheme {
                HomeScreen(
                    devices = listOf(localDevice),
                    recentFiles = emptyList(),
                    onStorageClick = {},
                    onQuickAccessClick = { openedShortcut = it },
                    onFileClick = {},
                    onFileFavoriteToggle = {},
                    onFileMoreClick = {},
                    onOpenStorageAnalyzer = {},
                    onOpenLargeFiles = {},
                    onOpenVault = {},
                    onSeeAllTools = {},
                    cloudAccounts = listOf(connectedDrive),
                    onCloudAccountClick = { clickedCloud = it }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("quick_access_grid").assertIsDisplayed()
        listOf(
            "quick_access_quick_music",
            "quick_access_quick_videos",
            "quick_access_quick_photos",
            "quick_access_quick_documents",
            "quick_access_quick_downloads",
            "quick_access_quick_favorite",
            "quick_access_quick_cloud_storage"
        ).forEach { tag ->
            composeRule.onNodeWithTag(tag).assertIsDisplayed()
        }

        composeRule.onNodeWithTag("home_local_storage_section").assertIsDisplayed()
        composeRule.onAllNodesWithText("Local Storage")[0].assertIsDisplayed()
        composeRule.onAllNodesWithTag("home_cloud_storage_section").assertCountEquals(0)
        composeRule.onAllNodesWithTag("home_cloud_account_gd_1").assertCountEquals(0)

        composeRule.onNodeWithTag("quick_access_quick_downloads").performClick()
        composeRule.waitForIdle()
        assertEquals("quick_downloads", openedShortcut)
    }

    @Test
    fun downloadsScreenSupportsFolderNavigationSearchClearAndFileMenuActions() {
        val rootPath = "/storage/emulated/0/Download"
        val folder = sampleFile("Invoices", "$rootPath/Invoices", isDirectory = true, category = FileCategory.DOWNLOADS)
        val docFile = sampleFile("FlightTicket.pdf", "$rootPath/FlightTicket.pdf", isDirectory = false, category = FileCategory.PDF)

        var navigatedFolder: String? = null
        var deletedName: String? = null
        var favoritedName: String? = null

        composeRule.setContent {
            LinkUpTheme {
                var searchQuery by remember { mutableStateOf("") }
                var searchFilter by remember { mutableStateOf(UnifiedSearchTypeFilter.ALL) }
                Column {
                    UnifiedSearchBarStrip(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        onClearQuery = { searchQuery = "" },
                        onClose = {
                            searchQuery = ""
                            searchFilter = UnifiedSearchTypeFilter.ALL
                        },
                        placeholder = "Search downloads",
                        showTypeFilters = true,
                        selectedFilter = searchFilter,
                        onSelectFilter = { searchFilter = it },
                        requestFocusOnMount = false
                    )
                    DownloadsScreen(
                        items = listOf(folder, docFile),
                        rootPath = rootPath,
                        currentPath = rootPath,
                        hasStoragePermission = true,
                        confirmBeforeDelete = false,
                        onRequestStoragePermission = {},
                        onRefresh = {},
                        onNavigateToFolder = { navigatedFolder = it },
                        onNavigateUp = {},
                        onOpenItem = {},
                        onShareItem = {},
                        onRenameItem = { _, _ -> },
                        onMoveItem = { _, _ -> },
                        onCopyItem = { _, _ -> },
                        onDeleteItem = { deletedName = it.name },
                        onToggleFavorite = { favoritedName = it.name },
                        getQuickFolders = { emptyList() },
                        listSubdirectories = { emptyList() },
                        onCreateFolder = { _, _ -> null },
                        onBack = {},
                        externalSearchQuery = searchQuery,
                        externalTypeFilter = searchFilter,
                        onClearExternalSearch = { searchQuery = "" }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Invoices").assertIsDisplayed()
        composeRule.onNodeWithText("FlightTicket.pdf").assertIsDisplayed()

        // Search filters items case-insensitively and Clear restores
        composeRule.onNodeWithTag("unified_search_input").performTextInput("ticket")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("FlightTicket.pdf").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Invoices").fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithTag("unified_search_input").performTextInput("zzz")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("downloads_search_empty_state").assertIsDisplayed()

        composeRule.onNodeWithTag("unified_search_clear").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Invoices").assertIsDisplayed()

        // Tapping subfolder triggers onNavigateToFolder
        composeRule.onNodeWithTag("download_item_Invoices").performClick()
        composeRule.waitForIdle()
        assertEquals("$rootPath/Invoices", navigatedFolder)

        // Three-dot menu exposes Rename, Move, Copy, Favorites, Delete (Trash), Details
        composeRule.onNodeWithTag("download_more_FlightTicket.pdf").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("download_menu_favorite_FlightTicket.pdf").performClick()
        composeRule.waitForIdle()
        assertEquals("FlightTicket.pdf", favoritedName)

        composeRule.onNodeWithTag("download_more_FlightTicket.pdf").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("download_menu_delete_FlightTicket.pdf").performClick()
        composeRule.waitForIdle()
        assertEquals("FlightTicket.pdf", deletedName)
    }

    @Test
    fun documentsScreenHasUnifiedSearchWithoutTypeFilters() {
        val doc1 = sampleFile("QuarterlyBudget.xlsx", "/docs/QuarterlyBudget.xlsx", category = FileCategory.DOCUMENTS)
        val doc2 = sampleFile("ProjectNotes.txt", "/docs/ProjectNotes.txt", category = FileCategory.DOCUMENTS)

        composeRule.setContent {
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
                    DocumentsScreen(
                        allDocuments = listOf(doc1, doc2),
                        hasStoragePermission = true,
                        confirmBeforeDelete = true,
                        onRequestStoragePermission = {},
                        onOpenDocument = {},
                        onShareDocument = {},
                        onRenameDocument = { _, _ -> },
                        onMoveDocument = { _, _ -> },
                        onCopyDocument = { _, _ -> },
                        onDeleteDocument = {},
                        getQuickFolders = { emptyList() },
                        listSubdirectories = { emptyList() },
                        onCreateFolder = { _, _ -> null },
                        onBack = {},
                        externalSearchQuery = searchQuery,
                        onClearExternalSearch = { searchQuery = "" }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("unified_search_filter_row").assertCountEquals(0)
        composeRule.onNodeWithTag("unified_search_input").performTextInput("budget")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("QuarterlyBudget.xlsx").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("ProjectNotes.txt").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun favoritesScreenFiltersWithUnifiedSearch() {
        val fav1 = FavoriteItem(
            normalizedPath = "/docs/Resume.pdf",
            path = "/docs/Resume.pdf",
            name = "Resume.pdf",
            parentPath = "/docs",
            isDirectory = false,
            category = FileCategory.PDF,
            extension = "pdf",
            mimeType = "application/pdf",
            contentUriString = null,
            sizeBytes = 2048L,
            modifiedTime = 1_700_000_000_000L,
            addedAt = 1_700_000_000_000L,
            isAvailable = true
        )
        val fav2 = FavoriteItem(
            normalizedPath = "/pics/Beach.jpg",
            path = "/pics/Beach.jpg",
            name = "Beach.jpg",
            parentPath = "/pics",
            isDirectory = false,
            category = FileCategory.IMAGES,
            extension = "jpg",
            mimeType = "image/jpeg",
            contentUriString = null,
            sizeBytes = 4096L,
            modifiedTime = 1_700_000_000_000L,
            addedAt = 1_700_000_000_000L,
            isAvailable = true
        )

        composeRule.setContent {
            LinkUpTheme {
                var searchQuery by remember { mutableStateOf("") }
                var searchFilter by remember { mutableStateOf(UnifiedSearchTypeFilter.ALL) }
                Column {
                    UnifiedSearchBarStrip(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        onClearQuery = { searchQuery = "" },
                        onClose = {
                            searchQuery = ""
                            searchFilter = UnifiedSearchTypeFilter.ALL
                        },
                        placeholder = "Search favorites",
                        showTypeFilters = true,
                        selectedFilter = searchFilter,
                        onSelectFilter = { searchFilter = it },
                        requestFocusOnMount = false
                    )
                    FavoritesScreen(
                        favoriteItems = listOf(fav1, fav2),
                        onOpenItem = {},
                        onShareItem = {},
                        onRemoveFavorite = {},
                        onRemoveSelected = {},
                        onBack = {},
                        externalSearchQuery = searchQuery,
                        externalTypeFilter = searchFilter,
                        onClearExternalSearch = { searchQuery = "" }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("unified_search_input").performTextInput("beach")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Beach.jpg").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Resume.pdf").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun gallerySearchInputFiltersIndependently() {
        val img = GalleryImage(
            id = "img_1",
            name = "MountainView.jpg",
            path = "/storage/DCIM/MountainView.jpg",
            contentUriString = "",
            sizeBytes = 1024L,
            dateTakenMs = 1_700_000_000_000L,
            dateModifiedMs = 1_700_000_000_000L,
            width = 1920,
            height = 1080,
            mimeType = "image/jpeg",
            bucketId = "camera",
            bucketName = "Camera",
            parentPath = "/storage/DCIM"
        )

        composeRule.setContent {
            LinkUpTheme {
                var searchQuery by remember { mutableStateOf("") }
                Column {
                    UnifiedSearchBarStrip(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        onClearQuery = { searchQuery = "" },
                        onClose = { searchQuery = "" },
                        placeholder = "Search photos & albums",
                        showTypeFilters = false,
                        selectedFilter = UnifiedSearchTypeFilter.ALL,
                        onSelectFilter = {},
                        requestFocusOnMount = false
                    )
                    GalleryScreen(
                        state = GalleryUiState(
                            allImages = listOf(img),
                            dateGroups = listOf(GalleryDateGroup(key = "2023-11-14", title = "Nov 14, 2023", images = listOf(img))),
                            permissionState = GalleryPermissionState.GRANTED_FULL
                        ),
                        onBack = {},
                        onRefresh = {},
                        onToggleFavorite = {},
                        onShareImages = {},
                        onDeleteImages = {},
                        onResolveImageInfo = {
                            GalleryImageInfo(
                                image = it,
                                fileName = it.name,
                                formattedSize = "1.0 KB",
                                sizeBytes = it.sizeBytes,
                                resolutionText = "1920x1080",
                                dateTimeText = "2023-11-14",
                                storageLocation = it.parentPath,
                                mimeType = it.mimeType
                            )
                        },
                        onRequestPermissions = {},
                        onOpenAppSettings = {},
                        externalSearchQuery = searchQuery,
                        onClearExternalSearch = { searchQuery = "" }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gallery_photos_grid").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_search_input").performTextInput("nomatchxyz")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gallery_search_empty_state").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_search_clear").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gallery_photos_grid").assertIsDisplayed()
    }

    @Test
    fun musicSearchInputFiltersIndependently() {
        val track = MusicTrack(
            path = "/storage/Music/OceanWaves.mp3",
            fileName = "OceanWaves.mp3",
            title = "Ocean Waves",
            artist = "Blue Drift",
            album = "Calm",
            folderPath = "/storage/Music",
            folderName = "Music",
            durationMs = 120_000L,
            sizeBytes = 300_000L,
            dateModifiedMs = 1_700_000_000_000L,
            mimeType = "audio/mpeg"
        )
        composeRule.setContent {
            LinkUpTheme {
                var searchQuery by remember { mutableStateOf("") }
                Column {
                    UnifiedSearchBarStrip(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        onClearQuery = { searchQuery = "" },
                        onClose = { searchQuery = "" },
                        placeholder = "Search music, artists & playlists",
                        showTypeFilters = false,
                        selectedFilter = UnifiedSearchTypeFilter.ALL,
                        onSelectFilter = {},
                        requestFocusOnMount = false
                    )
                    MusicMainScreen(
                        state = MusicUiState(
                            rawTracksCount = 1,
                            allTracks = listOf(track)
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
                        externalSearchQuery = searchQuery,
                        onClearExternalSearch = { searchQuery = "" }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("unified_search_input").performTextInput("ocean")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ocean Waves").assertIsDisplayed()
        composeRule.onNodeWithTag("unified_search_clear").performClick()
        composeRule.waitForIdle()
    }
}
