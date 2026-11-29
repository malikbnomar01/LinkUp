package com.example.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `ensureLinkupStructure creates Linkup root and all 7 subfolders`() {
        val status = LinkupStorageManager.ensureLinkupStructure(context)
        assertTrue(status.rootDir.exists())
        assertTrue(status.rootDir.isDirectory)
        assertEquals("Linkup", status.rootDir.name)
        assertTrue(status.subfoldersReady)

        val expectedSubfolders = listOf(
            "Documents", "Images", "Videos", "Music", "Downloads", "Archives", "Other"
        )
        expectedSubfolders.forEach { name ->
            val sub = File(status.rootDir, name)
            assertTrue("Expected subfolder $name to exist", sub.exists() && sub.isDirectory)
        }
    }

    @Test
    fun `resolveCategoryForFile maps all file types accurately`() {
        assertEquals(
            LinkupFolderCategory.DOCUMENTS,
            LinkupStorageManager.resolveCategoryForFile("notes.pdf", "application/pdf")
        )
        assertEquals(
            LinkupFolderCategory.DOCUMENTS,
            LinkupStorageManager.resolveCategoryForFile("contract.docx", null)
        )
        assertEquals(
            LinkupFolderCategory.DOCUMENTS,
            LinkupStorageManager.resolveCategoryForFile("readme.txt", "text/plain")
        )
        assertEquals(
            LinkupFolderCategory.IMAGES,
            LinkupStorageManager.resolveCategoryForFile("photo.jpg", "image/jpeg")
        )
        assertEquals(
            LinkupFolderCategory.VIDEOS,
            LinkupStorageManager.resolveCategoryForFile("clip.mp4", "video/mp4")
        )
        assertEquals(
            LinkupFolderCategory.MUSIC,
            LinkupStorageManager.resolveCategoryForFile("song.mp3", "audio/mpeg")
        )
        assertEquals(
            LinkupFolderCategory.ARCHIVES,
            LinkupStorageManager.resolveCategoryForFile("backup.zip", "application/zip")
        )
        assertEquals(
            LinkupFolderCategory.DOWNLOADS,
            LinkupStorageManager.resolveCategoryForFile("installer.bin", null, isDownload = true)
        )
        assertEquals(
            LinkupFolderCategory.OTHER,
            LinkupStorageManager.resolveCategoryForFile("data.bin", null, isDownload = false)
        )
    }

    @Test
    fun `resolveDestinationWithPolicy handles Rename Replace and Cancel without silent overwrite`() {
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
}
