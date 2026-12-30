package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AuthManager
import com.example.data.local.AuthSessionStorage
import com.example.data.local.RecentFileEntity
import com.example.data.local.RecentFilesFilter
import com.example.data.local.RecentFilesRepository
import com.example.data.local.RecentFilesSort
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import com.example.ui.components.FileActionSheet
import com.example.ui.screens.toolpages.RecentFilesScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import com.example.ui.viewmodel.LinkUpViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class RecentFilesAndOpenByPathTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var workDir: File
    private lateinit var recentRepo: RecentFilesRepository

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        AuthManager.seedAuthenticatedSessionForTesting(context)
        workDir = File(context.cacheDir, "recent_test_${System.nanoTime()}").apply { mkdirs() }
        recentRepo = RecentFilesRepository.getInstance(context)
        runBlocking { recentRepo.clearAll() }
    }

    @After
    fun tearDown() {
        runBlocking { recentRepo.clearAll() }
        AuthSessionStorage(context).clearSession()
        workDir.deleteRecursively()
    }

    private fun makeFileItem(file: File, cat: FileCategory): FileItem {
        return FileItem(
            id = "id_${file.name}",
            name = file.name,
            path = file.absolutePath,
            sizeBytes = file.length(),
            modifiedTime = file.lastModified(),
            isDirectory = false,
            extension = file.extension,
            category = cat,
            source = StorageSource.LOCAL,
            mimeType = "*/*",
            parentDirectory = file.parent.orEmpty()
        )
    }

    @Test
    fun recentFilesRepository_deduplicatesAndClearsHistoryWithoutDeletingDiskFiles() = runBlocking {
        val photo = File(workDir, "sunset.jpg").apply { writeText("img") }
        val doc = File(workDir, "notes.txt").apply { writeText("doc") }
        val itemPhoto = makeFileItem(photo, FileCategory.IMAGES)
        val itemDoc = makeFileItem(doc, FileCategory.DOCUMENTS)

        recentRepo.recordAccess(itemPhoto, RecentFileEntity.ACTION_OPENED, accessedAtMillis = 5000L)
        assertTrue("Opening files must NOT record into Recent Items history", recentRepo.getRecentFilesSnapshot().isEmpty())

        recentRepo.recordAccess(itemPhoto, RecentFileEntity.ACTION_CREATED, accessedAtMillis = 1000L)
        recentRepo.recordAccess(itemDoc, RecentFileEntity.ACTION_DOWNLOADED, accessedAtMillis = 2000L)
        // Duplicate detection & modification must NOT create duplicates or bump original addedTime
        recentRepo.recordAccess(itemPhoto, RecentFileEntity.ACTION_ADDED, accessedAtMillis = 3000L)
        recentRepo.recordAccess(itemPhoto, RecentFileEntity.ACTION_MODIFIED, accessedAtMillis = 4000L)

        val snapshot = recentRepo.getRecentFilesSnapshot()
        assertEquals(2, snapshot.size)
        assertEquals(doc.absolutePath, snapshot.first().path)
        assertEquals(1000L, snapshot.last().addedTime)

        recentRepo.clearAll()
        assertTrue(recentRepo.getRecentFilesSnapshot().isEmpty())
        assertTrue("Clearing recent history must preserve real file on disk", photo.exists() && doc.exists())
    }

    @Test
    fun recentFilesRepository_matchesAllRequiredCategoryFilters() {
        val samples = listOf(
            makeFileItem(File(workDir, "a.png"), FileCategory.IMAGES),
            makeFileItem(File(workDir, "b.mp4"), FileCategory.VIDEOS),
            makeFileItem(File(workDir, "c.mp3"), FileCategory.AUDIO),
            makeFileItem(File(workDir, "d.docx"), FileCategory.DOCUMENTS),
            makeFileItem(File(workDir, "e.pdf"), FileCategory.PDF),
            makeFileItem(File(workDir, "f.zip"), FileCategory.ARCHIVES),
            makeFileItem(File(workDir, "g.apk"), FileCategory.APK),
            makeFileItem(File(workDir, "h.bin"), FileCategory.OTHER),
            makeFileItem(File(workDir, "NewFolder"), FileCategory.OTHER).copy(isDirectory = true)
        )

        assertEquals(9, samples.count { RecentFilesRepository.matchesRecentFilter(it, RecentFilesFilter.ALL) })
        assertEquals(1, samples.count { RecentFilesRepository.matchesRecentFilter(it, RecentFilesFilter.IMAGES) })
        assertEquals(1, samples.count { RecentFilesRepository.matchesRecentFilter(it, RecentFilesFilter.VIDEOS) })
        assertEquals(1, samples.count { RecentFilesRepository.matchesRecentFilter(it, RecentFilesFilter.MUSIC) })
        assertEquals(2, samples.count { RecentFilesRepository.matchesRecentFilter(it, RecentFilesFilter.DOCUMENTS) })
        assertEquals(2, samples.count { RecentFilesRepository.matchesRecentFilter(it, RecentFilesFilter.FILES) })
        assertEquals(1, samples.count { RecentFilesRepository.matchesRecentFilter(it, RecentFilesFilter.FOLDERS) })
        assertEquals(1, samples.count { RecentFilesRepository.matchesRecentFilter(it, RecentFilesFilter.APPLICATIONS) })
    }

    @Test
    fun recentFilesScreen_supportsFiltersSortsOpenByPathAndClearHistory() {
        val pdfFile = File(workDir, "contract.pdf").apply { writeText("pdf") }
        val imgFile = File(workDir, "avatar.jpg").apply { writeText("jpg") }
        val entries = mutableStateOf(
            listOf(
                RecentFileEntity.fromFileItem(makeFileItem(pdfFile, FileCategory.PDF), accessedTime = 1000L),
                RecentFileEntity.fromFileItem(makeFileItem(imgFile, FileCategory.IMAGES), accessedTime = 2000L)
            )
        )
        var openByPathTarget: FileItem? = null
        var cleared = false

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                RecentFilesScreen(
                    recentEntries = entries.value,
                    onBack = {},
                    onOpenFile = {},
                    onRenameFile = { _, _ -> },
                    onDeleteFile = {},
                    onOpenByPath = { openByPathTarget = it },
                    onClearHistory = {
                        cleared = true
                        entries.value = emptyList()
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // Filter to Documents (includes PDFs)
        composeRule.onNodeWithTag("recent_files_filter_row")
            .performScrollToNode(hasTestTag("recent_filter_${RecentFilesFilter.DOCUMENTS.name.lowercase()}"))
        composeRule.onNodeWithTag("recent_filter_${RecentFilesFilter.DOCUMENTS.name.lowercase()}").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("recent_file_row_contract.pdf").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("recent_file_row_avatar.jpg").fetchSemanticsNodes().size)

        // Open by Path from item menu
        composeRule.onNodeWithTag("recent_file_more_contract.pdf").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recent_menu_open_by_path_contract.pdf").performClick()
        composeRule.waitForIdle()
        assertEquals(pdfFile.absolutePath, openByPathTarget?.path)

        // Switch sort option cleanly
        composeRule.onNodeWithTag("recent_files_sort_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recent_files_sort_${RecentFilesSort.NAME.name.lowercase()}").performClick()
        composeRule.waitForIdle()

        // Clear history via confirmation dialog
        composeRule.onNodeWithTag("recent_files_clear_history_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("recent_files_confirm_clear_btn").performClick()
        composeRule.waitForIdle()

        assertTrue(cleared)
        composeRule.onNodeWithTag("recent_files_empty_state").assertIsDisplayed()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun fileActionSheet_andViewModel_openByPathAndHonorTrackingPrivacySettings() {
        val nestedDir = File(workDir, "SubFolder").apply { mkdirs() }
        val nestedFile = File(nestedDir, "target_report.txt").apply { writeText("hello") }
        val fileItem = makeFileItem(nestedFile, FileCategory.DOCUMENTS)

        var sheetOpenByPathTarget: FileItem? = null
        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                FileActionSheet(
                    fileItem = fileItem,
                    sheetState = sheetState,
                    onDismiss = {},
                    onOpen = {},
                    onShare = {},
                    onRename = { _, _ -> },
                    onDelete = {},
                    onFavoriteToggle = {},
                    onMoveToVault = {},
                    onExtract = {},
                    onOpenByPath = { sheetOpenByPathTarget = it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("file_action_sheet_open_by_path").performClick()
        composeRule.waitForIdle()
        assertEquals(fileItem.path, sheetOpenByPathTarget?.path)

        // Verify LinkUpViewModel.openByPath updates tab=1, currentPath=parentDirectory, highlightedFilePath=file.path
        val vm = LinkUpViewModel(app)
        vm.openByPath(fileItem)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, vm.selectedTab.value)
        assertEquals(nestedDir.absolutePath, vm.currentPath.value)
        assertEquals(fileItem.path, vm.highlightedFilePath.value)

        vm.clearHighlightedFilePath()
        assertNull(vm.highlightedFilePath.value)

        // Verify incognito / trackRecentFiles=false blocks recording
        runBlocking { recentRepo.clearAll() }
        vm.setTrackRecentFiles(false)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        vm.recordRecentAccess(fileItem)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(runBlocking { recentRepo.getRecentFilesSnapshot() }.any { it.path == fileItem.path })

        vm.setTrackRecentFiles(true)
        vm.setIncognitoBrowsing(true)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        vm.recordRecentAccess(fileItem)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(runBlocking { recentRepo.getRecentFilesSnapshot() }.any { it.path == fileItem.path })
    }
}
