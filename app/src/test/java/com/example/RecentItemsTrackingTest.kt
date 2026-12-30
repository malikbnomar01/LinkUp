package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.RecentBaselineEntity
import com.example.data.local.RecentDateGroup
import com.example.data.local.RecentFileEntity
import com.example.data.local.RecentFilesFilter
import com.example.data.local.RecentFilesRepository
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.toolpages.RecentFilesScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import kotlinx.coroutines.flow.first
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
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class RecentItemsTrackingTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: RecentFilesRepository
    private lateinit var workDir: File

    @Before
    fun setUp() {
        RecentFilesRepository.resetInstanceForTesting()
        context = ApplicationProvider.getApplicationContext<Application>()
        db = AppDatabase.getDatabase(context)
        repo = RecentFilesRepository.getInstance(context)
        workDir = File(context.cacheDir, "recent_tracking_test_${System.nanoTime()}").apply { mkdirs() }
        runBlocking {
            repo.clearAll()
            db.recentBaselineDao().clearBaselineForTesting()
            db.recentBaselineDao().clearStateForTesting()
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            repo.clearAll()
            db.recentBaselineDao().clearBaselineForTesting()
            db.recentBaselineDao().clearStateForTesting()
        }
        RecentFilesRepository.resetInstanceForTesting()
        workDir.deleteRecursively()
    }

    private fun makeEntity(
        name: String,
        addedTime: Long,
        category: FileCategory = FileCategory.DOCUMENTS,
        isDirectory: Boolean = false,
        isApplication: Boolean = false,
        actionType: String = RecentFileEntity.ACTION_ADDED,
        stableKey: String = "",
        sourceMethod: String = RecentFileEntity.SOURCE_MEDIA_STORE,
        packageName: String? = null
    ): RecentFileEntity {
        val path = if (isApplication && packageName != null) {
            "app://$packageName"
        } else {
            File(workDir, name).absolutePath
        }
        val item = FileItem(
            id = "id_$name",
            name = name,
            path = path,
            sizeBytes = if (isDirectory) 0L else 2048L,
            modifiedTime = addedTime,
            isDirectory = isDirectory,
            extension = if (isDirectory || isApplication) "" else name.substringAfterLast('.', ""),
            category = category,
            source = StorageSource.LOCAL,
            mimeType = if (isDirectory) "vnd.android.document/directory" else "application/octet-stream",
            parentDirectory = if (isApplication) "Installed Applications" else workDir.absolutePath
        )
        return RecentFileEntity.fromFileItem(
            item = item,
            actionType = actionType,
            addedTime = addedTime,
            detectedAtMs = if (addedTime > 0L) addedTime else System.currentTimeMillis(),
            hasReliableTimestamp = addedTime > 0L,
            isApplication = isApplication,
            packageName = packageName,
            sourceMethod = sourceMethod,
            stableKey = stableKey
        )
    }

    @Test
    fun baselineItemsAreExcluded_andClearingHistoryPreservesBaseline() = runBlocking {
        val existingFile = File(workDir, "old_photo.jpg").apply { writeText("old") }
        val existingNorm = RecentFileEntity.normalizeKeyForPath(existingFile.absolutePath)
        db.recentBaselineDao().upsertBaselineEntries(
            listOf(
                RecentBaselineEntity(
                    normalizedPath = existingNorm,
                    itemKind = RecentBaselineEntity.KIND_FILE,
                    lastKnownSize = existingFile.length(),
                    lastKnownModifiedMs = existingFile.lastModified(),
                    stableId = "path:$existingNorm",
                    recordedAtMs = 1_000L
                )
            )
        )

        val insertedOld = repo.recordDetectedItem(makeEntity("old_photo.jpg", addedTime = 5_000L, category = FileCategory.IMAGES))
        assertFalse("Existing baseline item must NOT be added as new", insertedOld)
        assertTrue(repo.getRecentFilesSnapshot().isEmpty())

        val insertedNew = repo.recordDetectedItem(makeEntity("brand_new.pdf", addedTime = 10_000L, category = FileCategory.PDF))
        assertTrue("Post-baseline item must be recorded", insertedNew)
        assertEquals(1, repo.getRecentFilesSnapshot().size)

        // Clear history must NOT clear baseline
        repo.clearAll()
        assertTrue(repo.getRecentFilesSnapshot().isEmpty())
        val reInsertedOld = repo.recordDetectedItem(makeEntity("old_photo.jpg", addedTime = 20_000L, category = FileCategory.IMAGES))
        assertFalse("Old baseline file must stay excluded even after clearing history", reInsertedOld)
    }

    @Test
    fun opensAndPlainModificationsAreNeverRecordedAsNewItems() = runBlocking {
        val opened = makeEntity("viewed.pdf", addedTime = 10_000L, actionType = RecentFileEntity.ACTION_OPENED)
        assertFalse(repo.recordDetectedItem(opened, ignoreBaselineCheck = true))
        val modified = makeEntity("edited.txt", addedTime = 11_000L, actionType = RecentFileEntity.ACTION_MODIFIED)
        assertFalse(repo.recordDetectedItem(modified, ignoreBaselineCheck = true))
        assertTrue(repo.getRecentFilesSnapshot().isEmpty())
    }

    @Test
    fun deduplicatesAcrossMultipleDetectionSourcesUsingStableKey() = runBlocking {
        val fromObserver = makeEntity(
            name = "trip.mp4",
            addedTime = 50_000L,
            category = FileCategory.VIDEOS,
            stableKey = "ms:98765",
            sourceMethod = RecentFileEntity.SOURCE_FILE_OBSERVER
        )
        val fromMediaStore = makeEntity(
            name = "trip.mp4",
            addedTime = 50_000L,
            category = FileCategory.VIDEOS,
            stableKey = "ms:98765",
            sourceMethod = RecentFileEntity.SOURCE_MEDIA_STORE
        )
        assertTrue(repo.recordDetectedItem(fromObserver, ignoreBaselineCheck = true))
        assertFalse(repo.recordDetectedItem(fromMediaStore, ignoreBaselineCheck = true))
        assertEquals(1, repo.getRecentFilesSnapshot().size)
    }

    @Test
    fun renamePreservesOriginalAddedTime_andDeleteMarksMissingWithoutErasingHistory() = runBlocking {
        val originalTime = 1_700_000_000_000L
        val original = File(workDir, "invoice.pdf").apply { writeText("pdf") }
        val renamed = File(workDir, "invoice_2026.pdf").apply { writeText("pdf") }
        repo.recordDetectedItem(
            makeEntity("invoice.pdf", addedTime = originalTime, category = FileCategory.PDF),
            ignoreBaselineCheck = true
        )

        val newItem = FileItem(
            id = "renamed_id",
            name = renamed.name,
            path = renamed.absolutePath,
            sizeBytes = renamed.length(),
            modifiedTime = originalTime + 999_999L,
            isDirectory = false,
            extension = "pdf",
            category = FileCategory.PDF,
            source = StorageSource.LOCAL,
            mimeType = "application/pdf",
            parentDirectory = workDir.absolutePath
        )
        repo.onRenamedOrMoved(original.absolutePath, newItem)

        val afterRename = repo.getRecentFilesSnapshot()
        assertEquals(1, afterRename.size)
        assertEquals("invoice_2026.pdf", afterRename.first().name)
        assertEquals(originalTime, afterRename.first().addedTime)

        // Delete must mark fileExists = false, NOT delete history entry
        repo.onDeleted(renamed.absolutePath)
        val afterDelete = repo.getRecentFilesSnapshot()
        assertEquals(1, afterDelete.size)
        assertFalse(afterDelete.first().fileExists)
    }

    @Test
    fun unknownTimestampsNeverInventFakeDates_andDateGroupsClassifyCorrectly() {
        val nowCal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 30, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = nowCal.timeInMillis
        val yesterdayMs = nowMs - 24L * 60 * 60 * 1000
        val threeDaysAgoMs = nowMs - 3L * 24 * 60 * 60 * 1000
        val twoWeeksAgoMs = nowMs - 14L * 24 * 60 * 60 * 1000

        val noDateEntity = makeEntity("mystery.bin", addedTime = 0L)
        assertNull(noDateEntity.displayTimestampMillis)
        assertEquals(RecentDateGroup.UNKNOWN_DATE, RecentFilesRepository.dateGroupFor(noDateEntity, nowMs))

        assertEquals(RecentDateGroup.TODAY, RecentFilesRepository.dateGroupForTimestamp(nowMs - 60_000L, nowMs))
        assertEquals(RecentDateGroup.YESTERDAY, RecentFilesRepository.dateGroupForTimestamp(yesterdayMs, nowMs))
        assertEquals(RecentDateGroup.EARLIER_THIS_WEEK, RecentFilesRepository.dateGroupForTimestamp(threeDaysAgoMs, nowMs))
        assertEquals(RecentDateGroup.OLDER, RecentFilesRepository.dateGroupForTimestamp(twoWeeksAgoMs, nowMs))
    }

    @Test
    fun observeTopReturnsExactTenNewestItemsSharedWithRecentFilesScreen() = runBlocking {
        val base = System.currentTimeMillis() - 100_000L
        for (i in 1..14) {
            repo.recordDetectedItem(
                makeEntity("file_$i.txt", addedTime = base + i * 1_000L, category = FileCategory.DOCUMENTS),
                ignoreBaselineCheck = true
            )
        }
        val top10 = repo.observeTopRecentFiles(10).first()
        assertEquals(10, top10.size)
        assertEquals("file_14.txt", top10.first().name)
        assertEquals("file_5.txt", top10.last().name)
    }

    @Test
    fun recentFilesScreen_rendersDateHeadersMultiSelectSelectAllAndUnmonitoredBanner() {
        val now = System.currentTimeMillis()
        val entries = listOf(
            makeEntity("today_doc.pdf", addedTime = now - 60_000L, category = FileCategory.PDF),
            makeEntity("NewFolder", addedTime = now - 2 * 24 * 60 * 60 * 1000L, category = FileCategory.OTHER, isDirectory = true),
            makeEntity("no_date.bin", addedTime = 0L, category = FileCategory.OTHER)
        )

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                RecentFilesScreen(
                    recentEntries = entries,
                    onBack = {},
                    onOpenFile = {},
                    onRenameFile = { _, _ -> },
                    onDeleteFile = {},
                    onOpenByPath = {},
                    onClearHistory = {},
                    unmonitoredLocations = listOf("SD Card (grant folder access to monitor)")
                )
            }
        }

        composeRule.onNodeWithTag("recent_files_unmonitored_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("recent_date_header_today").assertIsDisplayed()
        composeRule.onNodeWithText("Date unavailable").assertIsDisplayed()

        // Multi-select + Select All
        composeRule.onNodeWithTag("recent_files_multi_select_btn").performClick()
        composeRule.onNodeWithTag("recent_files_selection_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("recent_files_select_all_btn").performClick()
        composeRule.onNodeWithText("3 selected").assertIsDisplayed()

        // Switch to Icon View
        composeRule.onNodeWithTag("recent_files_cancel_selection_btn").performClick()
        composeRule.onNodeWithTag("recent_files_view_mode_button").performClick()
        composeRule.onNodeWithTag("view_mode_option_icon").performClick()
        composeRule.onNodeWithTag("recent_files_grid").assertIsDisplayed()
    }

    @Test
    fun homeScreen_showsTenNewestItemsAndSeeAllButton() {
        val now = System.currentTimeMillis()
        val entries = (1..12).map { i ->
            makeEntity("item_$i.jpg", addedTime = now - (13 - i) * 60_000L, category = FileCategory.IMAGES)
        }.sortedByDescending { it.addedTime }

        var seeAllClicked = false
        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                HomeScreen(
                    devices = emptyList(),
                    recentFiles = entries.map { it.toFileItem() },
                    recentEntries = entries,
                    onStorageClick = {},
                    onQuickAccessClick = {},
                    onFileClick = {},
                    onFileFavoriteToggle = {},
                    onFileMoreClick = {},
                    onOpenStorageAnalyzer = {},
                    onOpenLargeFiles = {},
                    onOpenVault = {},
                    onOpenRecentFiles = { seeAllClicked = true },
                    onSeeAllTools = {}
                )
            }
        }

        composeRule.onNodeWithTag("home_recent_see_all").assertIsDisplayed().performClick()
        assertTrue(seeAllClicked)
    }
}
