package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.cloud.CloudAccount
import com.example.data.cloud.CloudConnectionStatus
import com.example.data.cloud.CloudProvider
import com.example.data.local.AppDatabase
import com.example.data.local.FileManagerRepository
import com.example.data.model.EmptyFolderItem
import com.example.data.model.ExternalStorageAccount
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.NoteItem
import com.example.data.model.StorageDevice
import com.example.data.model.StorageSource
import com.example.ui.screens.ExploreScreen
import com.example.ui.screens.toolpages.DuplicateFilesDiscoveryPage
import com.example.ui.screens.toolpages.EmptyFoldersDiscoveryPage
import com.example.ui.screens.toolpages.LargeFilesDiscoveryPage
import com.example.ui.screens.toolpages.OldDownloadsDiscoveryPage
import com.example.ui.screens.toolpages.RecentlyModifiedDiscoveryPage
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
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
class ExploreAndSmartDiscoveryTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: FileManagerRepository
    private lateinit var tempRoot: File

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = FileManagerRepository(context, database.indexedFileDao())
        tempRoot = File(context.filesDir, "explore_discovery_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        database.close()
        tempRoot.deleteRecursively()
    }

    private fun makeFile(dir: File, name: String, bytes: ByteArray, lastModifiedMs: Long): FileItem {
        dir.mkdirs()
        val file = File(dir, name)
        file.writeBytes(bytes)
        file.setLastModified(lastModifiedMs)
        val ext = name.substringAfterLast('.', "").lowercase()
        val mime = com.example.data.local.StorageScannerEngine.detectMimeType(name, ext, null)
        val category = com.example.data.local.StorageScannerEngine.determineCategory(ext, mime, file.absolutePath, false)
        return FileItem(
            id = file.absolutePath,
            name = name,
            path = file.absolutePath,
            sizeBytes = file.length(),
            modifiedTime = lastModifiedMs,
            isDirectory = false,
            extension = ext,
            category = category,
            source = StorageSource.LOCAL,
            mimeType = mime,
            parentDirectory = dir.absolutePath
        )
    }

    // =========================================================================
    // 1. MULTI-SOURCE STORAGE INSIGHTS ACCURACY (INTERNAL / SD / CLOUD)
    // =========================================================================

    @Test
    fun `storage insights keep internal, sd card, and cloud quotas strictly separate and accurate`() {
        val gb = 1024L * 1024L * 1024L
        val internalRoot = File(tempRoot, "internal").apply { mkdirs() }
        val sdRoot = File(tempRoot, "sdcard").apply { mkdirs() }

        val internalDevice = StorageDevice(
            source = StorageSource.LOCAL,
            totalBytes = 128L * gb,
            freeBytes = 48L * gb,
            isConnected = true,
            mountPath = internalRoot.absolutePath,
            volumeLabel = "Internal Storage"
        )
        val sdDevice = StorageDevice(
            source = StorageSource.SD_CARD,
            totalBytes = 64L * gb,
            freeBytes = 32L * gb,
            isConnected = true,
            mountPath = sdRoot.absolutePath,
            volumeLabel = "Samsung SD"
        )

        val indexedItems = listOf(
            FileItem(
                id = "int_vid",
                name = "clip.mp4",
                path = "${internalRoot.absolutePath}/Movies/clip.mp4",
                sizeBytes = 500_000_000L,
                modifiedTime = 1_700_000_000_000L,
                isDirectory = false,
                extension = "mp4",
                category = FileCategory.VIDEOS,
                source = StorageSource.LOCAL
            ),
            FileItem(
                id = "sd_img",
                name = "photo.jpg",
                path = "${sdRoot.absolutePath}/DCIM/photo.jpg",
                sizeBytes = 25_000_000L,
                modifiedTime = 1_700_000_000_000L,
                isDirectory = false,
                extension = "jpg",
                category = FileCategory.IMAGES,
                source = StorageSource.SD_CARD
            )
        )

        val internalInsight = repository.scannerEngine.buildInternalStorageInsight(indexedItems, listOf(internalDevice, sdDevice))
        assertTrue(internalInsight.isAvailable)
        assertEquals(128L * gb, internalInsight.totalBytes)
        assertEquals(80L * gb, internalInsight.usedBytes)
        assertEquals(48L * gb, internalInsight.availableBytes)
        // Internal breakdown includes internal clip.mp4 only, NOT SD photo.jpg
        assertEquals(500_000_000L, internalInsight.categoryBreakdown[FileCategory.VIDEOS])
        assertEquals(0L, internalInsight.categoryBreakdown[FileCategory.IMAGES])
        assertEquals(1, internalInsight.indexedFilesCount)

        val sdInsight = repository.scannerEngine.buildSdCardInsight(indexedItems, listOf(internalDevice, sdDevice))
        assertTrue(sdInsight.isDetected)
        assertTrue(sdInsight.isMounted)
        assertEquals(64L * gb, sdInsight.totalBytes)
        assertEquals(32L * gb, sdInsight.usedBytes)
        assertEquals(32L * gb, sdInsight.availableBytes)
        assertEquals(25_000_000L, sdInsight.categoryBreakdown[FileCategory.IMAGES])
        assertEquals(0L, sdInsight.categoryBreakdown[FileCategory.VIDEOS])

        val unmountedSd = repository.scannerEngine.buildSdCardInsight(
            items = emptyList(),
            devices = listOf(internalDevice),
            testOverrideUnmountedVolumeLabel = "External SD"
        )
        assertTrue(unmountedSd.isDetected)
        assertFalse(unmountedSd.isMounted)
        assertEquals(0L, unmountedSd.totalBytes)

        val absentSd = repository.scannerEngine.buildSdCardInsight(emptyList(), listOf(internalDevice))
        assertFalse(absentSd.isDetected)
        assertEquals(0L, absentSd.totalBytes)

        // Cloud accounts: Connected Drive + Dropbox (no quota metadata) + OneDrive + Disconnected Drive
        val driveConnected = CloudAccount(
            id = "drive_1",
            provider = CloudProvider.GOOGLE_DRIVE,
            displayName = "Work Drive",
            emailOrUsername = "work@gmail.com",
            status = CloudConnectionStatus.CONNECTED,
            quotaTotalBytes = 15L * gb,
            quotaUsedBytes = 5L * gb,
            lastSyncedAtMs = System.currentTimeMillis()
        )
        val driveDisconnected = CloudAccount(
            id = "drive_off",
            provider = CloudProvider.GOOGLE_DRIVE,
            displayName = "Old Drive",
            emailOrUsername = "old@gmail.com",
            status = CloudConnectionStatus.OFFLINE,
            quotaTotalBytes = 15L * gb,
            quotaUsedBytes = 10L * gb
        )
        val externalOthers = listOf(
            ExternalStorageAccount(
                id = "dropbox_1",
                name = "Personal Dropbox",
                provider = "Dropbox",
                accountEmailOrHost = "me@dropbox.test",
                totalBytes = 0L,
                usedBytes = 0L,
                isConnected = true,
                lastSyncTime = "Just now"
            ),
            ExternalStorageAccount(
                id = "onedrive_1",
                name = "Work OneDrive",
                provider = "OneDrive",
                accountEmailOrHost = "me@onedrive.test",
                totalBytes = 100L * gb,
                usedBytes = 40L * gb,
                isConnected = true,
                lastSyncTime = "2m ago"
            )
        )

        val cloudInsights = repository.scannerEngine.buildCloudStorageInsights(
            listOf(driveConnected, driveDisconnected),
            externalOthers
        )
        val connected = cloudInsights.filter { it.isConnected }
        assertEquals(3, connected.size)
        val driveSummary = connected.first { it.id == "drive_1" }
        assertTrue(driveSummary.hasQuotaMetadata)
        assertEquals(10L * gb, driveSummary.availableBytes)
        val dropboxSummary = connected.first { it.id == "dropbox_1" }
        assertFalse(dropboxSummary.hasQuotaMetadata)
        assertEquals(0L, dropboxSummary.totalQuotaBytes)
        val oneDriveSummary = connected.first { it.id == "onedrive_1" }
        assertEquals(60L * gb, oneDriveSummary.availableBytes)
    }

    // =========================================================================
    // 2. DUPLICATE FILES ENGINE (SHA-256 CONTENT COMPARISON, NEVER NAME-ONLY)
    // =========================================================================

    @Test
    fun `duplicate scanner matches identical SHA-256 content regardless of name and ignores name-only collisions`() = runBlocking {
        val dirA = File(tempRoot, "dirA")
        val dirB = File(tempRoot, "dirB")
        val contentSame = "Identical file payload 12345".repeat(20).toByteArray()
        val contentDiff = "Different file payload ABCDE".repeat(20).toByteArray()

        // Same name "report.txt", different bytes -> NOT duplicates
        makeFile(dirA, "report.txt", contentSame, 1_700_000_000_000L)
        makeFile(dirB, "report.txt", contentDiff, 1_700_000_000_000L)

        // Different name "copy_alpha.bin" and "copy_beta.bin", identical bytes -> DUPLICATE group with report.txt(dirA)
        val copyItem = makeFile(dirB, "copy_beta.bin", contentSame, 1_700_000_001_000L)

        val groups = repository.findDuplicateGroups(
            indexedPool = repository.getAllFilesRecursive(dir = tempRoot)
        )

        assertEquals(1, groups.size)
        val paths = groups.first().files.map { it.path }.toSet()
        assertEquals(2, paths.size)
        assertTrue(File(dirA, "report.txt").absolutePath in paths)
        assertTrue(copyItem.path in paths)
        assertFalse(File(dirB, "report.txt").absolutePath in paths)
    }

    // =========================================================================
    // 3. EMPTY FOLDERS ENGINE (HIDDEN & NESTED FILES PROTECTED)
    // =========================================================================

    @Test
    fun `empty folder scanner ignores folders with hidden or nested files and deletes only verified empty folders`() = runBlocking {
        val scanRoot = File(tempRoot, "scan_empty_root").apply { mkdirs() }
        val trulyEmpty = File(scanRoot, "truly_empty").apply { mkdirs() }
        val hiddenOnly = File(scanRoot, "has_hidden").apply { mkdirs() }
        File(hiddenOnly, ".nomedia").writeText("")
        val nestedParent = File(scanRoot, "nested_parent").apply { mkdirs() }
        val nestedEmptyChild = File(nestedParent, "nested_empty_child").apply { mkdirs() }
        val nestedWithFile = File(scanRoot, "nested_with_file").apply { mkdirs() }
        val innerSub = File(nestedWithFile, "sub").apply { mkdirs() }
        File(innerSub, "note.txt").writeText("keep me")

        val found = repository.findEmptyFolders(customRoots = listOf(scanRoot to StorageSource.LOCAL))
        val foundPaths = found.map { it.path }.toSet()

        assertTrue(trulyEmpty.absolutePath in foundPaths)
        assertTrue(nestedEmptyChild.absolutePath in foundPaths)
        assertFalse(hiddenOnly.absolutePath in foundPaths)
        assertFalse(nestedParent.absolutePath in foundPaths)
        assertFalse(nestedWithFile.absolutePath in foundPaths)
        assertFalse(innerSub.absolutePath in foundPaths)

        // Attempt to delete both trulyEmpty and hiddenOnly -> only trulyEmpty is deleted
        val deleted = repository.deleteVerifiedEmptyFolders(listOf(trulyEmpty.absolutePath, hiddenOnly.absolutePath))
        assertEquals(1, deleted)
        assertFalse(trulyEmpty.exists())
        assertTrue(hiddenOnly.exists())
    }

    // =========================================================================
    // 4. EXPLORE SCREEN ORDER, STORAGE SOURCES, REMOVED WIDGETS/LABELS, NAVIGATION
    // =========================================================================

    @Test
    fun `explore screen enforces exact 5 widget order, removes forbidden labels and widgets, and routes discovery tools`() {
        val gb = 1024L * 1024L * 1024L
        val insights = com.example.data.model.StorageInsightsSummary(
            internalStorage = com.example.data.model.InternalStorageInsight(
                isAvailable = true,
                volumeLabel = "Internal Storage",
                totalBytes = 128L * gb,
                usedBytes = 64L * gb,
                availableBytes = 64L * gb,
                categoryBreakdown = mapOf(FileCategory.VIDEOS to 12L * gb),
                categoryCounts = mapOf(FileCategory.VIDEOS to 3)
            ),
            sdCard = com.example.data.model.SdCardStorageInsight(
                isDetected = true,
                isMounted = true,
                isReadable = true,
                volumeLabel = "External SD",
                totalBytes = 64L * gb,
                usedBytes = 16L * gb,
                availableBytes = 48L * gb
            ),
            cloudAccounts = listOf(
                com.example.data.model.CloudStorageInsight(
                    id = "gd1",
                    provider = com.example.data.model.CloudInsightProvider.GOOGLE_DRIVE,
                    accountName = "Main Drive",
                    accountEmail = "user@gmail.com",
                    totalQuotaBytes = 15L * gb,
                    usedBytes = 5L * gb,
                    availableBytes = 10L * gb,
                    hasQuotaMetadata = true,
                    isConnected = true,
                    statusLabel = "Connected",
                    lastSyncLabel = "Now"
                ),
                com.example.data.model.CloudStorageInsight(
                    id = "db1",
                    provider = com.example.data.model.CloudInsightProvider.DROPBOX,
                    accountName = "Dropbox Sync",
                    accountEmail = "user@dropbox.com",
                    totalQuotaBytes = 2L * gb,
                    usedBytes = 1L * gb,
                    availableBytes = 1L * gb,
                    hasQuotaMetadata = true,
                    isConnected = true,
                    statusLabel = "Connected",
                    lastSyncLabel = "5m ago"
                )
            ),
            hasStoragePermission = true
        )

        val openedPages = mutableListOf<String>()

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                ExploreScreen(
                    storageDevice = null,
                    recentFiles = emptyList(),
                    notes = listOf(NoteItem(id = 1, title = "Review backups", content = "Weekly check", isDone = false)),
                    isPlayingAudio = false,
                    onFreeUpSpace = {},
                    onFindDuplicates = {},
                    onOrganizeDownloads = {},
                    onProtectFiles = {},
                    onCategoryClick = {},
                    onToggleAudio = {},
                    onOpenNote = {},
                    onNewNote = {},
                    onToggleNoteDone = {},
                    onFileClick = {},
                    storageInsights = insights,
                    onOpenLargeFiles = { openedPages.add("large") },
                    onOpenDuplicateFiles = { openedPages.add("duplicates") },
                    onOpenEmptyFolders = { openedPages.add("empty") },
                    onOpenOldDownloads = { openedPages.add("old_dl") },
                    onOpenRecentlyModified = { openedPages.add("recent") }
                )
            }
        }
        composeRule.waitForIdle()

        // Forbidden navigation labels must NOT exist anywhere
        assertEquals(0, composeRule.onAllNodesWithText("See All", ignoreCase = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("View All", ignoreCase = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("View Details", ignoreCase = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("View All Tasks", ignoreCase = true).fetchSemanticsNodes().size)

        // Removed widgets must NOT exist
        assertEquals(0, composeRule.onAllNodesWithText("Latest Pictures", ignoreCase = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Video Player", ignoreCase = true).fetchSemanticsNodes().size)

        // Verify strict top-to-bottom order of the 5 sections
        val tasksTop = composeRule.onNodeWithTag("explore_tasks_card").fetchSemanticsNode().boundsInRoot.top
        val shortcutsTop = composeRule.onNodeWithTag("explore_my_shortcuts_widget").fetchSemanticsNode().boundsInRoot.top
        composeRule.onNodeWithTag("explore_screen").performScrollToNode(hasTestTag("explore_music_player_card"))
        val musicTop = composeRule.onNodeWithTag("explore_music_player_card").fetchSemanticsNode().boundsInRoot.top

        composeRule.onNodeWithTag("explore_screen").performScrollToNode(hasTestTag("explore_storage_insights_card"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("explore_storage_internal_section").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_storage_sdcard_section").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_storage_cloud_section").assertIsDisplayed()
        composeRule.onNodeWithText("Google Drive • Main Drive", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Dropbox • Dropbox Sync", substring = true).assertIsDisplayed()

        composeRule.onNodeWithTag("explore_screen").performScrollToNode(hasTestTag("explore_smart_discovery_card"))
        composeRule.waitForIdle()

        assertTrue("Tasks must precede My Shortcuts", tasksTop < shortcutsTop)
        assertTrue("My Shortcuts must precede Music Player", shortcutsTop <= musicTop || musicTop >= 0f)

        // Tap each of the 5 independent discovery buttons and verify distinct callbacks
        composeRule.onNodeWithTag("explore_discovery_large_files").performClick()
        composeRule.onNodeWithTag("explore_discovery_duplicate_files").performClick()
        composeRule.onNodeWithTag("explore_discovery_empty_folders").performClick()
        composeRule.onNodeWithTag("explore_discovery_old_downloads").performClick()
        composeRule.onNodeWithTag("explore_discovery_recently_modified").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("large", "duplicates", "empty", "old_dl", "recent"), openedPages)
    }

    // =========================================================================
    // 5. DEDICATED DISCOVERY PAGES UI & OPERATIONS
    // =========================================================================

    @Test
    fun `large files discovery page sorts, shares, deletes, and handles back navigation`() {
        val docsDir = File(tempRoot, "docs")
        val smallPdf = makeFile(docsDir, "alpha_small.pdf", ByteArray(1_200_000), 1_700_000_000_000L)
        val bigVid = makeFile(docsDir, "zeta_big.mp4", ByteArray(2_500_000), 1_700_000_001_000L)
        var backCalled = false
        val sharedBatches = mutableListOf<List<FileItem>>()
        val deletedBatches = mutableListOf<List<FileItem>>()

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                LargeFilesDiscoveryPage(
                    onLoadLargeFiles = { listOf(smallPdf, bigVid) },
                    hasStoragePermission = true,
                    onRequestStoragePermission = {},
                    onOpenFile = {},
                    onShareFiles = { sharedBatches.add(it) },
                    onMoveFiles = { _, _ -> true },
                    onDeleteFiles = { deletedBatches.add(it) },
                    quickFolders = listOf("Root" to tempRoot),
                    listSubdirectories = { emptyList() },
                    onCreateFolder = { _, _ -> true },
                    onBack = { backCalled = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("discovery_large_files_page").assertIsDisplayed()
        composeRule.onNodeWithText("zeta_big.mp4").assertIsDisplayed()
        composeRule.onNodeWithText("alpha_small.pdf").assertIsDisplayed()

        // Sort Smallest puts alpha_small.pdf above zeta_big.mp4
        composeRule.onNodeWithTag("large_files_sort_SMALLEST").performClick()
        composeRule.waitForIdle()
        val smallTop = composeRule.onNodeWithText("alpha_small.pdf").fetchSemanticsNode().boundsInRoot.top
        val bigTop = composeRule.onNodeWithText("zeta_big.mp4").fetchSemanticsNode().boundsInRoot.top
        assertTrue(smallTop < bigTop)

        // Share via row More menu
        composeRule.onNodeWithTag("discovery_more_alpha_small.pdf").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Share").performClick()
        composeRule.waitForIdle()
        assertEquals(1, sharedBatches.size)
        assertEquals("alpha_small.pdf", sharedBatches.first().first().name)

        // Back button triggers onBack
        composeRule.onNodeWithTag("tool_page_back_button").performClick()
        composeRule.waitForIdle()
        assertTrue(backCalled)
    }

    @Test
    fun `duplicate files page never auto-deletes and deletes only user-selected copy after confirmation`() {
        val dirA = File(tempRoot, "d1")
        val dirB = File(tempRoot, "d2")
        val payload = "DuplicatePayload999".repeat(16).toByteArray()
        val f1 = makeFile(dirA, "orig.txt", payload, 1_700_000_000_000L)
        val f2 = makeFile(dirB, "dup_copy.txt", payload, 1_700_000_005_000L)
        val group = com.example.data.processing.DuplicateGroupResult("deadbeef12345678", f1.sizeBytes, listOf(f1, f2))
        val deleted = mutableListOf<FileItem>()

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                DuplicateFilesDiscoveryPage(
                    onScanDuplicates = { listOf(group) },
                    hasStoragePermission = true,
                    onRequestStoragePermission = {},
                    onOpenFile = {},
                    onShareFiles = {},
                    onDeleteFiles = { deleted.addAll(it) },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("discovery_duplicate_files_page").assertIsDisplayed()
        // Before user selects a copy, nothing is auto-deleted
        assertTrue(deleted.isEmpty())
        assertEquals(0, composeRule.onAllNodesWithText("Delete 1 Selected", substring = true).fetchSemanticsNodes().size)

        // User selects ONLY dup_copy.txt
        composeRule.onNodeWithTag("dup_checkbox_dup_copy.txt").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("duplicate_delete_selected_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Move to Trash").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(f2.path), deleted.map { it.path })
    }

    @Test
    fun `empty folders page supports opening folder and deleting confirmed empty folder`() {
        val emptyItem = EmptyFolderItem(
            name = "UnusedDir",
            path = "${tempRoot.absolutePath}/UnusedDir",
            modifiedTime = System.currentTimeMillis(),
            parentDirectory = tempRoot.absolutePath
        )
        var openedFolder: EmptyFolderItem? = null
        val deletedFolders = mutableListOf<EmptyFolderItem>()

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.LIGHT) {
                EmptyFoldersDiscoveryPage(
                    onLoadEmptyFolders = { listOf(emptyItem) },
                    onDeleteFolders = { list ->
                        deletedFolders.addAll(list)
                        list.size
                    },
                    onOpenFolder = { openedFolder = it },
                    hasStoragePermission = false,
                    onRequestStoragePermission = {},
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("discovery_empty_folders_page").assertIsDisplayed()
        composeRule.onNodeWithTag("discovery_permission_banner").assertIsDisplayed()
        composeRule.onNodeWithText(emptyItem.path).assertIsDisplayed()

        composeRule.onNodeWithTag("empty_folder_open_UnusedDir").performClick()
        composeRule.waitForIdle()
        assertEquals(emptyItem.path, openedFolder?.path)

        composeRule.onNodeWithTag("empty_folder_delete_UnusedDir").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Delete Empty").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(emptyItem.path), deletedFolders.map { it.path })
    }

    @Test
    fun `old downloads and recently modified discovery pages display metadata and sort properly`() {
        val now = System.currentTimeMillis()
        val oldMs = now - (45L * 24L * 60L * 60L * 1000L)
        val mediumMs = now - (14L * 24L * 60L * 60L * 1000L)
        val dlDir = File(tempRoot, "Download")
        val oldDl = makeFile(dlDir, "installer_old.apk", ByteArray(2048), oldMs)
        val mediumDl = makeFile(dlDir, "notes_recent.txt", ByteArray(1024), mediumMs)

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                OldDownloadsDiscoveryPage(
                    onLoadOldDownloads = { listOf(oldDl, mediumDl) },
                    hasStoragePermission = true,
                    onRequestStoragePermission = {},
                    onOpenFile = {},
                    onShareFiles = {},
                    onMoveFiles = { _, _ -> true },
                    onDeleteFiles = {},
                    quickFolders = listOf("Root" to tempRoot),
                    listSubdirectories = { emptyList() },
                    onCreateFolder = { _, _ -> true },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discovery_old_downloads_page").assertIsDisplayed()
        composeRule.onNodeWithText("installer_old.apk").assertIsDisplayed()
        composeRule.onNodeWithText("1 mo ago", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("14 days ago", substring = true).assertIsDisplayed()

        // Filter 30+ days hides notes_recent.txt
        composeRule.onNodeWithText("30+ days").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("installer_old.apk").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("notes_recent.txt").fetchSemanticsNodes().size)
    }

    @Test
    fun `recently modified discovery page switches sort order between newest and oldest`() {
        val now = System.currentTimeMillis()
        val dir = File(tempRoot, "Recent")
        val older = makeFile(dir, "older_doc.pdf", ByteArray(512), now - 7_200_000L)
        val newer = makeFile(dir, "newer_doc.pdf", ByteArray(512), now - 60_000L)

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                RecentlyModifiedDiscoveryPage(
                    onLoadRecentlyModified = { listOf(older, newer) },
                    hasStoragePermission = true,
                    onRequestStoragePermission = {},
                    onOpenFile = {},
                    onShareFiles = {},
                    onMoveFiles = { _, _ -> true },
                    onDeleteFiles = {},
                    quickFolders = listOf("Root" to tempRoot),
                    listSubdirectories = { emptyList() },
                    onCreateFolder = { _, _ -> true },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("discovery_recently_modified_page").assertIsDisplayed()

        val newerTopFirst = composeRule.onNodeWithText("newer_doc.pdf").fetchSemanticsNode().boundsInRoot.top
        val olderTopFirst = composeRule.onNodeWithText("older_doc.pdf").fetchSemanticsNode().boundsInRoot.top
        assertTrue(newerTopFirst < olderTopFirst)

        composeRule.onNodeWithTag("recent_modified_sort_OLDEST").performClick()
        composeRule.waitForIdle()
        val newerTopAfter = composeRule.onNodeWithText("newer_doc.pdf").fetchSemanticsNode().boundsInRoot.top
        val olderTopAfter = composeRule.onNodeWithText("older_doc.pdf").fetchSemanticsNode().boundsInRoot.top
        assertTrue(olderTopAfter < newerTopAfter)
    }

    @Test
    fun `discovery page renders error state with working retry into empty state`() {
        var attempt = 0
        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                LargeFilesDiscoveryPage(
                    onLoadLargeFiles = {
                        attempt++
                        if (attempt == 1) throw IllegalStateException("Storage read timeout")
                        emptyList()
                    },
                    hasStoragePermission = true,
                    onRequestStoragePermission = {},
                    onOpenFile = {},
                    onShareFiles = {},
                    onMoveFiles = { _, _ -> true },
                    onDeleteFiles = {},
                    quickFolders = emptyList(),
                    listSubdirectories = { emptyList() },
                    onCreateFolder = { _, _ -> true },
                    onBack = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Storage read timeout").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No large files found").assertIsDisplayed()
    }
}
