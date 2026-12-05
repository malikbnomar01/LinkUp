package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LinkupStorageManagerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `ensureLinkupStructure creates Linkup root directly in storage and all 8 subfolders without duplicates`() {
        val statusFirst = LinkupStorageManager.ensureLinkupStructure(context)
        assertTrue(statusFirst.rootDir.exists())
        assertTrue(statusFirst.rootDir.isDirectory)
        assertEquals("Linkup", statusFirst.rootDir.name)
        assertNotEquals("Download", statusFirst.rootDir.parentFile?.name)
        assertNotEquals("Downloads", statusFirst.rootDir.parentFile?.name)
        assertTrue(statusFirst.subfoldersReady)

        val expectedSubfolders = listOf(
            "Received", "Converted", "Compressed", "Extracted",
            "Edited", "Created", "Downloaded", "Other"
        )
        expectedSubfolders.forEach { name ->
            val sub = File(statusFirst.rootDir, name)
            assertTrue("Expected subfolder $name to exist", sub.exists() && sub.isDirectory)
        }

        // Calling again must reuse the exact same Linkup root without creating duplicates
        val statusSecond = LinkupStorageManager.ensureLinkupStructure(context)
        assertEquals(statusFirst.rootDir.absolutePath, statusSecond.rootDir.absolutePath)
        val matchingRoots = statusFirst.rootDir.parentFile?.listFiles()?.filter {
            it.isDirectory && it.name.startsWith("Linkup", ignoreCase = true)
        }.orEmpty()
        assertEquals(1, matchingRoots.size)
    }

    @Test
    fun `fromSubdirName maps all 8 operation folders and legacy aliases accurately`() {
        assertEquals(LinkupFolderCategory.RECEIVED, LinkupFolderCategory.fromSubdirName("Received"))
        assertEquals(LinkupFolderCategory.CONVERTED, LinkupFolderCategory.fromSubdirName("Linkup/Converted"))
        assertEquals(LinkupFolderCategory.COMPRESSED, LinkupFolderCategory.fromSubdirName("Compressed"))
        assertEquals(LinkupFolderCategory.COMPRESSED, LinkupFolderCategory.fromSubdirName("Archives"))
        assertEquals(LinkupFolderCategory.EXTRACTED, LinkupFolderCategory.fromSubdirName("Extracted"))
        assertEquals(LinkupFolderCategory.EDITED, LinkupFolderCategory.fromSubdirName("Edited"))
        assertEquals(LinkupFolderCategory.CREATED, LinkupFolderCategory.fromSubdirName("Created"))
        assertEquals(LinkupFolderCategory.DOWNLOADED, LinkupFolderCategory.fromSubdirName("Downloaded"))
        assertEquals(LinkupFolderCategory.DOWNLOADED, LinkupFolderCategory.fromSubdirName("Downloads"))
        assertEquals(LinkupFolderCategory.OTHER, LinkupFolderCategory.fromSubdirName("Other"))
    }

    @Test
    fun `isLegacyDownloadLinkupPath identifies Download LinkUp paths accurately`() {
        assertTrue(LinkupStorageManager.isLegacyDownloadLinkupPath("/storage/emulated/0/Download/LinkUp"))
        assertTrue(LinkupStorageManager.isLegacyDownloadLinkupPath("/storage/emulated/0/Downloads/Linkup/"))
        assertFalse(LinkupStorageManager.isLegacyDownloadLinkupPath("/storage/emulated/0/Linkup"))
        assertFalse(LinkupStorageManager.isLegacyDownloadLinkupPath("/storage/emulated/0/Linkup/Downloaded"))
        assertFalse(LinkupStorageManager.isLegacyDownloadLinkupPath(""))
    }

    @Test
    fun `resolveUniqueDirectory and resolveDestinationWithPolicy prevent overwrites while preserving names`() {
        val tempDir = File(context.cacheDir, "conflict_policy_test_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        try {
            val existing = File(tempDir, "report.pdf").apply { writeText("original") }
            assertTrue(LinkupStorageManager.hasConflict(tempDir, "report.pdf"))

            val renamed = LinkupStorageManager.resolveDestinationWithPolicy(
                targetDir = tempDir,
                rawFileName = "report.pdf",
                action = FileConflictAction.RENAME
            )
            assertEquals("report (1).pdf", renamed?.name)
            assertEquals("original", existing.readText())

            val replaced = LinkupStorageManager.resolveDestinationWithPolicy(
                targetDir = tempDir,
                rawFileName = "report.pdf",
                action = FileConflictAction.REPLACE
            )
            assertEquals("report.pdf", replaced?.name)

            val cancelled = LinkupStorageManager.resolveDestinationWithPolicy(
                targetDir = tempDir,
                rawFileName = "report.pdf",
                action = FileConflictAction.CANCEL
            )
            assertNull(cancelled)

            val extractBase = LinkupStorageManager.resolveUniqueDirectory(tempDir, "archive_bundle")
            assertEquals("archive_bundle", extractBase.name)
            extractBase.mkdirs()
            val extractSecond = LinkupStorageManager.resolveUniqueDirectory(tempDir, "archive_bundle")
            assertEquals("archive_bundle (1)", extractSecond.name)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `sanitizeFileName removes traversal and reserved characters`() {
        val sanitized = LinkupStorageManager.sanitizeFileName("../../secret:file*name?.txt")
        assertFalse(sanitized.contains(".."))
        assertFalse(sanitized.contains("/"))
        assertFalse(sanitized.contains(":"))
        assertFalse(sanitized.contains("*"))
        assertFalse(sanitized.contains("?"))
        assertTrue(sanitized.endsWith(".txt"))
    }

    @Test
    fun `SettingsRepository migrates legacy Download LinkUp path to Linkup Downloaded`(): Unit = runBlocking {
        val settingsRepo = SettingsRepository(context)
        settingsRepo.setDefaultDownloadPath("/storage/emulated/0/Download/LinkUp")
        val snapshot = settingsRepo.getSnapshot()
        assertFalse(LinkupStorageManager.isLegacyDownloadLinkupPath(snapshot.defaultDownloadPath))
        assertTrue(snapshot.defaultDownloadPath.endsWith("/Linkup/Downloaded"))
    }

    @Test
    fun `FileManagerRepository saves edited and converted outputs into Linkup operation subfolders`(): Unit = runBlocking {
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = FileManagerRepository(context, db.indexedFileDao())
        val tempSrcDir = File(context.cacheDir, "repo_routing_test_${System.currentTimeMillis()}").apply { mkdirs() }
        val textSrc = File(tempSrcDir, "sample_note.txt").apply {
            writeText("Hello Linkup storage system")
        }
        val imgSrc = File(tempSrcDir, "sample_photo.png").apply {
            val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            outputStream().use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        }

        try {
            val convertedResult = repo.convertFileDetailed(
                sourcePath = textSrc.absolutePath,
                targetFormat = "HTML",
                targetSubdir = "Auto (By File Type)"
            )
            assertTrue("Conversion should succeed", convertedResult is com.example.data.processing.ToolResult.Success)
            val convertedFile = (convertedResult as com.example.data.processing.ToolResult.Success).data
            assertTrue(convertedFile.exists())
            assertEquals("Converted", convertedFile.parentFile?.name)
            assertEquals("Linkup", convertedFile.parentFile?.parentFile?.name)
            convertedFile.delete()

            val editedSuccess = repo.saveEditedImage(
                sourcePath = imgSrc.absolutePath,
                filterName = "Original",
                newName = "edited_photo_test.png"
            )
            assertTrue(editedSuccess)
            val editedFile = File(
                LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.EDITED),
                "edited_photo_test.png"
            )
            assertTrue(editedFile.exists())
            assertEquals("Edited", editedFile.parentFile?.name)
            assertEquals("Linkup", editedFile.parentFile?.parentFile?.name)
            editedFile.delete()
        } finally {
            tempSrcDir.deleteRecursively()
            db.close()
        }
    }
}
