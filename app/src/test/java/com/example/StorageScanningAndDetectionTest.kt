package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.provider.MediaStore
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.FileManagerRepository
import com.example.data.local.LinkupStorageStatus
import com.example.data.model.FileCategory
import com.example.data.model.StorageDashboardStats
import com.example.data.model.StorageDevice
import com.example.data.model.StorageScanState
import com.example.data.model.StorageSource
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import com.example.util.StorageAccessMode
import com.example.util.StoragePermissionHelper
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StorageScanningAndDetectionTest {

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
        tempRoot = File(context.filesDir, "linkup_scan_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        database.close()
        tempRoot.deleteRecursively()
    }

    @Test
    fun `home screen hides scanning text and progress bar while keeping Local Storage card`() {
        val localDevice = StorageDevice(
            source = StorageSource.LOCAL,
            totalBytes = 128L * 1024L * 1024L * 1024L,
            freeBytes = 64L * 1024L * 1024L * 1024L,
            isConnected = true,
            mountPath = tempRoot.absolutePath,
            statusText = "Internal Storage (64 GB used)",
            volumeLabel = "Internal Storage"
        )
        val scanState = StorageScanState(
            isScanning = true,
            progressFraction = 0.45f,
            scannedDirectories = 12,
            discoveredFilesCount = 639,
            discoveredFoldersCount = 42,
            statusMessage = "Scanning NCS"
        )
        val stats = StorageDashboardStats(
            totalBytes = localDevice.totalBytes,
            usedBytes = 64L * 1024L * 1024L * 1024L,
            availableBytes = localDevice.freeBytes,
            totalFilesCount = 639,
            totalFoldersCount = 42
        )

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                HomeScreen(
                    devices = listOf(localDevice),
                    recentFiles = emptyList(),
                    hasStoragePermission = true,
                    linkupStorageStatus = LinkupStorageStatus(
                        rootDir = tempRoot,
                        displayPath = tempRoot.absolutePath,
                        isPrimaryRootLocation = true,
                        isAppSandboxFallback = false,
                        subfoldersReady = true,
                        needsStoragePermission = false,
                        permissionMessage = null
                    ),
                    onRequestStoragePermission = {},
                    scanState = scanState,
                    dashboardStats = stats,
                    onRescan = {},
                    onStorageClick = {},
                    onQuickAccessClick = {},
                    onFileClick = {},
                    onFileFavoriteToggle = {},
                    onFileMoreClick = {},
                    onOpenStorageAnalyzer = {},
                    onOpenLargeFiles = {},
                    onOpenVault = {},
                    onOpenConverter = {},
                    onOpenWifiTransfer = {},
                    onOpenAiAssistant = {},
                    onSeeAllTools = {}
                )
            }
        }

        composeRule.onNodeWithTag("home_local_storage_section").assertIsDisplayed()
        composeRule.onNodeWithText("639 files • 42 folders").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Scanning NCS (639 files)", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("indexed", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun `recursive scanner detects all media and document categories without duplicates and resolves file uris`() = runBlocking {
        val dcim = File(tempRoot, "DCIM/Camera").apply { mkdirs() }
        val movies = File(tempRoot, "Movies/Clips").apply { mkdirs() }
        val music = File(tempRoot, "Music/Albums").apply { mkdirs() }
        val docs = File(tempRoot, "Documents").apply { mkdirs() }
        val downloads = File(tempRoot, "Download").apply { mkdirs() }

        val img1 = File(dcim, "photo1.jpg").apply { writeBytes(ByteArray(128) { 1 }) }
        val img2 = File(dcim, "diagram.webp").apply { writeBytes(ByteArray(96) { 2 }) }
        val vid1 = File(movies, "trailer.mp4").apply { writeBytes(ByteArray(512) { 3 }) }
        val vid2 = File(movies, "clip.mkv").apply { writeBytes(ByteArray(256) { 4 }) }
        val aud1 = File(music, "track1.mp3").apply { writeBytes(ByteArray(320) { 5 }) }
        val aud2 = File(music, "lossless.flac").apply { writeBytes(ByteArray(640) { 6 }) }
        val pdf1 = File(docs, "manual.pdf").apply { writeText("%PDF-1.4 sample") }
        val docx1 = File(docs, "notes.docx").apply { writeText("docx bytes") }
        val dlTxt = File(downloads, "readme.txt").apply { writeText("downloaded text") }

        val result = repository.scanAndIndexAll(
            customRoots = listOf(tempRoot to StorageSource.LOCAL),
            includeMediaStore = false,
            force = true
        )

        val persisted = database.indexedFileDao().getAllSnapshot()
        val filesOnly = persisted.filter { !it.isDirectory }
        assertEquals(9, filesOnly.size)
        assertEquals(9, result.dashboardStats.totalFilesCount)
        assertEquals(filesOnly.map { it.path }.distinct().size, filesOnly.size)

        assertEquals(2, filesOnly.count { it.categoryName == FileCategory.IMAGES.name })
        assertEquals(2, filesOnly.count { it.categoryName == FileCategory.VIDEOS.name })
        assertEquals(2, filesOnly.count { it.categoryName == FileCategory.AUDIO.name })
        assertEquals(1, filesOnly.count { it.categoryName == FileCategory.PDF.name })
        assertEquals(2, filesOnly.count { it.categoryName == FileCategory.DOCUMENTS.name })

        val downloadEntries = database.indexedFileDao().getDownloadFiles()
        assertEquals(1, downloadEntries.size)
        assertEquals(dlTxt.absolutePath, downloadEntries.first().path)

        val pagedFirst = database.indexedFileDao().getFilesPaged(limit = 4, offset = 0)
        val pagedSecond = database.indexedFileDao().getFilesPaged(limit = 4, offset = 4)
        assertEquals(4, pagedFirst.size)
        assertEquals(4, pagedSecond.size)
        assertTrue(pagedFirst.map { it.path }.intersect(pagedSecond.map { it.path }.toSet()).isEmpty())

        // Verify URI resolution for opening/playing real files
        listOf(img1, img2, vid1, vid2, aud1, aud2, pdf1, docx1, dlTxt).forEach { file ->
            val fileItem = repository.mapToFileItem(file)
            val resolvedUri = repository.getFileUri(fileItem)
            assertNotNull("Expected valid URI for ${file.name}", resolvedUri)
            assertEquals(file.absolutePath, fileItem.path)
            assertTrue(fileItem.sizeBytes > 0L)
            assertTrue(fileItem.extension.isNotBlank())
            assertTrue(fileItem.mimeType != "application/octet-stream")
        }
    }

    @Test
    fun `incremental sync adds new files and removes deleted files cleanly`() = runBlocking {
        val dl = File(tempRoot, "Download").apply { mkdirs() }
        val first = File(dl, "first.pdf").apply { writeText("v1") }
        val transient = File(dl, "temp.mp3").apply { writeText("audio") }

        repository.scanAndIndexAll(
            customRoots = listOf(tempRoot to StorageSource.LOCAL),
            includeMediaStore = false,
            force = true
        )
        assertEquals(2, database.indexedFileDao().getFileCount())

        // Simulate external delete and new file arrival
        assertTrue(transient.delete())
        val added = File(dl, "second.png").apply { writeBytes(ByteArray(64)) }

        repository.scanAndIndexAll(
            customRoots = listOf(tempRoot to StorageSource.LOCAL),
            includeMediaStore = false,
            force = true
        )
        val remainingPaths = database.indexedFileDao().getAllSnapshot()
            .filter { !it.isDirectory }
            .map { it.path }
            .toSet()

        assertEquals(setOf(first.absolutePath, added.absolutePath), remainingPaths)
        assertFalse(remainingPaths.contains(transient.absolutePath))
    }

    @Test
    fun `android 14 partial media access grants media query without full denial`() {
        val shadowApp = shadowOf(app)
        shadowApp.denyPermissions(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
        assertEquals(StorageAccessMode.NONE, StoragePermissionHelper.getPermissionStatus(context).mode)

        shadowApp.grantPermissions(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        val partialStatus = StoragePermissionHelper.getPermissionStatus(context)
        assertEquals(StorageAccessMode.PARTIAL_MEDIA, partialStatus.mode)
        assertTrue(partialStatus.hasPartialMediaAccess)
        assertTrue(partialStatus.canQueryMediaStore)
        assertTrue(partialStatus.hasAnyAccess)
    }
}
