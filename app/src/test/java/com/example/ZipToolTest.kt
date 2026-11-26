package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.processing.ArchiveDuplicatePolicy
import com.example.data.processing.ArchiveProcessingEngine
import com.example.data.processing.ArchiveProgress
import com.example.data.processing.ToolResult
import com.example.ui.screens.toolpages.ZipToolScreen
import com.example.ui.theme.LinkUpTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ZipToolTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val engine = ArchiveProcessingEngine()

    @Test
    fun `compresses multiple files and nested folder with progress and extracts to chosen destination`() = runBlocking {
        val sandbox = Files.createTempDirectory("linkup_zip_test").toFile()
        try {
            val fileA = File(sandbox, "alpha.txt").apply { writeText("Hello Alpha LinkUp") }
            val subDir = File(sandbox, "docs_folder").apply { mkdirs() }
            val nestedFile = File(subDir, "notes.md").apply { writeText("# Nested Notes\nLine 2") }
            val destFolder = File(sandbox, "archives_out").apply { mkdirs() }
            val outputZip = File(destFolder, "MyBundle.zip")

            val progressUpdates = mutableListOf<ArchiveProgress>()
            val zipResult = engine.createZip(
                sources = listOf(fileA, subDir),
                outputZip = outputZip,
                duplicatePolicy = ArchiveDuplicatePolicy.FAIL,
                onProgress = { progressUpdates.add(it) }
            )

            assertTrue("Expected ZIP creation success: $zipResult", zipResult is ToolResult.Success)
            assertTrue("Created ZIP file should exist", outputZip.exists() && outputZip.length() > 0L)
            assertTrue("Progress callback should reach 100%", progressUpdates.any { it.percent == 100 })

            val extractOut = File(sandbox, "extracted_target").apply { mkdirs() }
            val extractUpdates = mutableListOf<ArchiveProgress>()
            val extractResult = engine.extractZip(
                archiveFile = outputZip,
                outputDir = extractOut,
                duplicatePolicy = ArchiveDuplicatePolicy.FAIL,
                onProgress = { extractUpdates.add(it) }
            )

            assertTrue("Expected extraction success: $extractResult", extractResult is ToolResult.Success)
            assertEquals("Hello Alpha LinkUp", File(extractOut, "alpha.txt").readText())
            assertEquals("# Nested Notes\nLine 2", File(extractOut, "docs_folder/notes.md").readText())
            assertTrue("Extract progress should reach 100%", extractUpdates.any { it.percent == 100 })
        } finally {
            sandbox.deleteRecursively()
        }
    }

    @Test
    fun `duplicate policy FAIL rejects existing archive and RENAME creates unique name`() = runBlocking {
        val sandbox = Files.createTempDirectory("linkup_zip_dup").toFile()
        try {
            val src = File(sandbox, "sample.txt").apply { writeText("content-v1") }
            val outZip = File(sandbox, "Dup.zip")

            val first = engine.createZip(listOf(src), outZip, duplicatePolicy = ArchiveDuplicatePolicy.FAIL)
            assertTrue(first is ToolResult.Success)

            val failSecond = engine.createZip(listOf(src), outZip, duplicatePolicy = ArchiveDuplicatePolicy.FAIL)
            assertTrue("FAIL policy must return error on duplicate", failSecond is ToolResult.Error)

            val renamedSecond = engine.createZip(listOf(src), outZip, duplicatePolicy = ArchiveDuplicatePolicy.RENAME)
            assertTrue("RENAME policy must succeed with unique filename", renamedSecond is ToolResult.Success)
            val createdFile = (renamedSecond as ToolResult.Success).outputFile!!
            assertTrue(createdFile.exists())
            assertFalse(createdFile.absolutePath == outZip.absolutePath)
        } finally {
            sandbox.deleteRecursively()
        }
    }

    @Test
    fun `corrupt archive wrong password and zip slip traversal return explicit errors`() = runBlocking {
        val sandbox = Files.createTempDirectory("linkup_zip_errors").toFile()
        try {
            val corruptZip = File(sandbox, "corrupt.zip").apply { writeText("NOT A VALID ZIP") }
            val inspectCorrupt = engine.inspectZip(corruptZip)
            assertTrue("Corrupt ZIP must fail inspection", inspectCorrupt is ToolResult.Error)

            val extractCorrupt = engine.extractZip(corruptZip, File(sandbox, "out_corrupt"))
            assertTrue("Corrupt ZIP must fail extraction", extractCorrupt is ToolResult.Error)

            // Encrypted ZIP with wrong password
            val plain = File(sandbox, "secret.txt").apply { writeText("top-secret-data") }
            val encryptedZip = File(sandbox, "secret.zip")
            val encRes = engine.createZip(listOf(plain), encryptedZip, password = "correct-pw")
            assertTrue(encRes is ToolResult.Success)

            val wrongPwRes = engine.extractZip(encryptedZip, File(sandbox, "out_enc"), password = "wrong")
            assertTrue("Wrong password must fail extraction", wrongPwRes is ToolResult.Error)

            val rightPwRes = engine.extractZip(encryptedZip, File(sandbox, "out_enc_ok"), password = "correct-pw")
            assertTrue("Right password must extract cleanly", rightPwRes is ToolResult.Success)
            assertEquals("top-secret-data", File(sandbox, "out_enc_ok/secret.txt").readText())

            // Zip-Slip path traversal archive
            val traversalZip = File(sandbox, "zipslip.zip")
            ZipOutputStream(FileOutputStream(traversalZip)).use { zos ->
                zos.putNextEntry(ZipEntry("../../escaped.txt"))
                zos.write("malicious".toByteArray())
                zos.closeEntry()
            }
            val extractTarget = File(sandbox, "safe_dir/nested").apply { mkdirs() }
            val traversalRes = engine.extractZip(traversalZip, extractTarget)
            assertTrue("Zip-Slip traversal entry must be rejected", traversalRes is ToolResult.Error)
            assertFalse("No file may escape target directory", File(sandbox, "escaped.txt").exists())
        } finally {
            sandbox.deleteRecursively()
        }
    }

    @Test
    fun `zip tool UI displays Create ZIP browser and existing ZIP files list with actions`() {
        val sampleZip = FileItem(
            id = "/tmp/sample.zip",
            name = "ProjectBackup.zip",
            path = "/storage/emulated/0/Download/ProjectBackup.zip",
            sizeBytes = 2048L,
            modifiedTime = 1_700_000_000_000L,
            isDirectory = false,
            extension = "zip",
            category = FileCategory.ARCHIVES,
            mimeType = "application/zip",
            parentDirectory = "/storage/emulated/0/Download"
        )

        composeRule.setContent {
            LinkUpTheme {
                ZipToolScreen(
                    initialTab = 0,
                    zipFiles = listOf(sampleZip),
                    initialBrowsePath = "/storage/emulated/0",
                    quickFolders = listOf("Downloads" to File("/storage/emulated/0/Download")),
                    listDirectoryItems = { emptyList() },
                    listSubdirectories = { emptyList() },
                    onCreateFolder = { _, _ -> false },
                    onCreateZip = { _, _, _, _, _, _ -> ToolResult.Error("Stub") },
                    onInspectZip = { _, _ -> ToolResult.Error("Stub") },
                    onExtractZip = { _, _, _, _, _ -> ToolResult.Error("Stub") },
                    onRenameZip = { _, _ -> true },
                    onShareZip = {},
                    onDeleteZip = { true },
                    onBack = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("zip_tab_create").assertIsDisplayed()
        composeRule.onNodeWithTag("zip_tab_list").assertIsDisplayed()
        composeRule.onNodeWithTag("zip_tool_create_button").assertIsDisplayed()

        // Switch to ZIP Files tab and verify filename, size, location, and Extract action
        composeRule.onNodeWithTag("zip_tab_list").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ProjectBackup.zip").assertIsDisplayed()
        composeRule.onNodeWithText("/storage/emulated/0/Download").assertIsDisplayed()
        composeRule.onNodeWithTag("zip_quick_extract_${sampleZip.name}").assertIsDisplayed()
    }
}
