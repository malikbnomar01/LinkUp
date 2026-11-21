package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.os.Environment
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.TestListenableWorkerBuilder
import com.example.data.local.AppDatabase
import com.example.data.local.FileManagerRepository
import com.example.data.local.StorageScanWorker
import com.example.data.local.StorageScannerEngine
import com.example.data.model.FileCategory
import com.example.data.model.StorageSource
import com.example.util.StorageAccessMode
import com.example.util.StoragePermissionHelper
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StorageFileManagerTest {

    private lateinit var context: Context
    private lateinit var application: Application
    private lateinit var database: AppDatabase
    private lateinit var repository: FileManagerRepository
    private lateinit var testRoot: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        application = ApplicationProvider.getApplicationContext()
        database = AppDatabase.getDatabase(context)
        repository = FileManagerRepository(context, database.indexedFileDao())
        testRoot = File(context.filesDir, "linkup_test_storage_${System.nanoTime()}").apply {
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            database.indexedFileDao().clearAll()
        }
        testRoot.deleteRecursively()
    }

    @Test
    @Config(sdk = [29])
    fun `api 29 denied and granted legacy storage permissions are checked accurately`() {
        val deniedStatus = StoragePermissionHelper.getPermissionStatus(context)
        assertEquals(StorageAccessMode.NONE, deniedStatus.mode)
        assertFalse(deniedStatus.hasAnyAccess)
        assertFalse(deniedStatus.canBrowseFilesystem)
        assertEquals(2, deniedStatus.missingRuntimePermissions.size)

        shadowOf(application).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val grantedStatus = StoragePermissionHelper.getPermissionStatus(context)
        assertEquals(StorageAccessMode.LEGACY_STORAGE, grantedStatus.mode)
        assertTrue(grantedStatus.hasAnyAccess)
        assertTrue(grantedStatus.canBrowseFilesystem)
        assertTrue(grantedStatus.missingRuntimePermissions.isEmpty())
    }

    @Test
    @Config(sdk = [33])
    fun `api 33 granular media permissions and denied state handled safely`() {
        val denied = StoragePermissionHelper.getPermissionStatus(context)
        assertEquals(StorageAccessMode.NONE, denied.mode)
        assertFalse(denied.hasAnyAccess)
        assertEquals(3, denied.missingRuntimePermissions.size)

        shadowOf(application).grantPermissions(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO
        )
        val granted = StoragePermissionHelper.getPermissionStatus(context)
        assertEquals(StorageAccessMode.FULL_MEDIA, granted.mode)
        assertTrue(granted.hasFullMediaAccess)
        assertTrue(granted.canQueryMediaStore)
        assertTrue(granted.missingRuntimePermissions.isEmpty())
    }

    @Test
    @Config(sdk = [36])
    fun `api 36 selected photos permission reports partial media access`() {
        shadowOf(application).grantPermissions(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        val partial = StoragePermissionHelper.getPermissionStatus(context)
        assertEquals(StorageAccessMode.PARTIAL_MEDIA, partial.mode)
        assertTrue(partial.hasPartialMediaAccess)
        assertTrue(partial.canQueryMediaStore)
    }

    @Test
    fun `denied permissions scan and worker finish gracefully without crashing`() = runBlocking {
        // Without permissions granted on API 36, scanning default shared storage should not crash
        val result = repository.scanAndIndexAll(customRoots = null, includeMediaStore = true)
        assertFalse(result.scanState.isScanning)
        assertEquals(0, result.dashboardStats.totalFilesCount)

        val worker = TestListenableWorkerBuilder<StorageScanWorker>(context).build()
        val workerResult = worker.doWork()
        assertTrue(workerResult is androidx.work.ListenableWorker.Result.Success)
        assertFalse(
            workerResult.outputData.getBoolean(StorageScanWorker.KEY_PERMISSION_GRANTED, true)
        )
    }

    @Test
    fun `deep recursive scan discovers nested directories, extensionless files, hidden files, and avoids duplicates`() =
        runBlocking {
            // Create deep nesting beyond old maxDepth=2 limit (depth 6)
            val deepDir = File(testRoot, "Downloads/Project/2025/Q1/Reports/Final").apply { mkdirs() }
            val deepPdf = File(deepDir, "quarterly.pdf").apply { writeBytes(ByteArray(1200) { 1 }) }

            val dcimDir = File(testRoot, "DCIM/Camera").apply { mkdirs() }
            val photo = File(dcimDir, "vacation.jpg").apply { writeBytes(ByteArray(500) { 2 }) }

            val moviesDir = File(testRoot, "Movies").apply { mkdirs() }
            val video = File(moviesDir, "trailer.mp4").apply { writeBytes(ByteArray(900) { 3 }) }

            val musicDir = File(testRoot, "Music").apply { mkdirs() }
            val audio = File(musicDir, "song.mp3").apply { writeBytes(ByteArray(400) { 4 }) }

            val docsDir = File(testRoot, "Documents").apply { mkdirs() }
            val docFile = File(docsDir, "notes.docx").apply { writeBytes(ByteArray(300) { 5 }) }
            val extensionless = File(docsDir, "Makefile").apply { writeText("all:\n\techo ok\n") }

            val bluetoothDir = File(testRoot, "Bluetooth").apply { mkdirs() }
            val apkFile = File(bluetoothDir, "app-release.apk").apply { writeBytes(ByteArray(700) { 6 }) }
            val archiveFile = File(bluetoothDir, "bundle.zip").apply { writeBytes(ByteArray(250) { 7 }) }
            val installerFile = File(bluetoothDir, "tool.exe").apply { writeBytes(ByteArray(350) { 8 }) }

            val unknownFile = File(testRoot, "Downloads/raw_data.customext").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(180) { 9 })
            }
            val downloadOnly = File(testRoot, "Downloads/downloaded.bin").apply {
                writeBytes(ByteArray(220) { 10 })
            }

            // Hidden dotfile inside hidden directory
            val hiddenDir = File(testRoot, ".hidden_vault").apply { mkdirs() }
            val hiddenFile = File(hiddenDir, ".nomedia").apply { writeText("secret") }

            // Create a cyclic symlink back to testRoot if filesystem supports symlinks
            try {
                val loopLink = File(deepDir, "loop_back").toPath()
                Files.createSymbolicLink(loopLink, testRoot.toPath())
            } catch (_: UnsupportedOperationException) {
            } catch (_: Exception) {
            }

            val result = repository.scanAndIndexAll(
                customRoots = listOf(testRoot to StorageSource.LOCAL),
                includeMediaStore = false
            )

            val discoveredPaths = result.items.map { it.path }
            // Verify uniqueness (zero duplicates)
            assertEquals(discoveredPaths.size, discoveredPaths.toSet().size)

            // Verify deep nesting, hidden, and extensionless files are all indexed
            assertTrue(discoveredPaths.contains(deepPdf.absolutePath))
            assertTrue(discoveredPaths.contains(photo.absolutePath))
            assertTrue(discoveredPaths.contains(video.absolutePath))
            assertTrue(discoveredPaths.contains(audio.absolutePath))
            assertTrue(discoveredPaths.contains(docFile.absolutePath))
            assertTrue(discoveredPaths.contains(extensionless.absolutePath))
            assertTrue(discoveredPaths.contains(apkFile.absolutePath))
            assertTrue(discoveredPaths.contains(archiveFile.absolutePath))
            assertTrue(discoveredPaths.contains(installerFile.absolutePath))
            assertTrue(discoveredPaths.contains(unknownFile.absolutePath))
            assertTrue(discoveredPaths.contains(downloadOnly.absolutePath))
            assertTrue(discoveredPaths.contains(hiddenDir.absolutePath))
            assertTrue(discoveredPaths.contains(hiddenFile.absolutePath))

            // Verify categorization accuracy across all 10 categories
            val byPath = result.items.associateBy { it.path }
            assertEquals(FileCategory.IMAGES, byPath[photo.absolutePath]?.category)
            assertEquals(FileCategory.VIDEOS, byPath[video.absolutePath]?.category)
            assertEquals(FileCategory.AUDIO, byPath[audio.absolutePath]?.category)
            assertEquals(FileCategory.DOCUMENTS, byPath[docFile.absolutePath]?.category)
            assertEquals(FileCategory.PDF, byPath[deepPdf.absolutePath]?.category)
            assertEquals(FileCategory.APK, byPath[apkFile.absolutePath]?.category)
            assertEquals(FileCategory.ARCHIVES, byPath[archiveFile.absolutePath]?.category)
            assertEquals(FileCategory.APPLICATIONS, byPath[installerFile.absolutePath]?.category)
            assertEquals(FileCategory.DOWNLOADS, byPath[downloadOnly.absolutePath]?.category)
            assertEquals(FileCategory.DOWNLOADS, byPath[unknownFile.absolutePath]?.category)
            assertEquals(FileCategory.OTHER, byPath[extensionless.absolutePath]?.category)

            // Verify hidden flag & metadata
            assertTrue(byPath[hiddenDir.absolutePath]?.isHidden == true)
            assertTrue(byPath[hiddenFile.absolutePath]?.isHidden == true)
            assertEquals(docsDir.absolutePath, byPath[docFile.absolutePath]?.parentDirectory)
            assertTrue((byPath[photo.absolutePath]?.mimeType ?: "").startsWith("image/"))

            // Verify accurate counts & byte totals on DashboardStats
            val fileItems = result.items.filter { !it.isDirectory }
            val folderItems = result.items.filter { it.isDirectory }
            assertEquals(fileItems.size, result.dashboardStats.totalFilesCount)
            assertEquals(folderItems.size, result.dashboardStats.totalFoldersCount)
            assertEquals(
                fileItems.sumOf { it.sizeBytes },
                result.dashboardStats.totalIndexedBytes
            )
            assertEquals(
                result.items.count { it.isHidden },
                result.dashboardStats.hiddenItemsCount
            )
        }

    @Test
    fun `real file operations create copy move rename zip delete work and sync room index`() =
        runBlocking {
            val srcDir = File(testRoot, "Source").apply { mkdirs() }
            val dstDir = File(testRoot, "Dest").apply { mkdirs() }

            // 1. Create folder & file
            assertTrue(repository.createFolder(srcDir.absolutePath, "SubFolder"))
            assertTrue(File(srcDir, "SubFolder").isDirectory)

            assertTrue(repository.createFile(srcDir.absolutePath, "hello.txt", "LinkUp Content 123"))
            val createdFile = File(srcDir, "hello.txt")
            assertTrue(createdFile.exists())
            assertEquals("LinkUp Content 123", createdFile.readText())

            // Verify FileProvider URI generation
            val mappedItem = repository.mapToFileItem(createdFile)
            val uri = repository.getFileUri(mappedItem)
            assertNotNull(uri)

            // 2. Copy & collision handling
            assertTrue(repository.copyFile(createdFile.absolutePath, dstDir.absolutePath))
            val copied = File(dstDir, "hello.txt")
            assertTrue(copied.exists())
            assertEquals("LinkUp Content 123", copied.readText())

            // Copy again to same dest -> creates hello_(1).txt instead of overwriting
            assertTrue(repository.copyFile(createdFile.absolutePath, dstDir.absolutePath))
            assertTrue(File(dstDir, "hello_(1).txt").exists())

            // 3. Rename
            assertTrue(repository.renameFile(copied.absolutePath, "renamed_doc.txt"))
            val renamed = File(dstDir, "renamed_doc.txt")
            assertFalse(copied.exists())
            assertTrue(renamed.exists())

            // 4. Move
            val moveTarget = File(testRoot, "MovedHere").apply { mkdirs() }
            assertTrue(repository.moveFile(renamed.absolutePath, moveTarget.absolutePath))
            val moved = File(moveTarget, "renamed_doc.txt")
            assertFalse(renamed.exists())
            assertTrue(moved.exists())
            assertEquals("LinkUp Content 123", moved.readText())

            // 5. ZIP Compress & Extract
            val zipOut = File(testRoot, "pack.zip")
            assertTrue(repository.compressFiles(listOf(repository.mapToFileItem(moved)), zipOut.absolutePath))
            assertTrue(zipOut.exists() && zipOut.length() > 0)

            val extractTarget = File(testRoot, "Extracted")
            assertTrue(repository.extractZip(zipOut.absolutePath, extractTarget.absolutePath))
            assertTrue(File(extractTarget, "renamed_doc.txt").exists())

            // 6. Delete file & recursive folder
            assertTrue(repository.deleteFile(moved.absolutePath))
            assertFalse(moved.exists())
            assertTrue(repository.deleteFile(extractTarget.absolutePath))
            assertFalse(extractTarget.exists())

            // 7. Re-index and verify persisted DB reflects current disk truth across fresh repository instance
            repository.scanAndIndexAll(
                customRoots = listOf(testRoot to StorageSource.LOCAL),
                includeMediaStore = false
            )
            val freshRepo = FileManagerRepository(context, database.indexedFileDao())
            val persisted = freshRepo.getPersistedIndex()
            assertTrue(persisted.any { it.name == "hello.txt" })
            assertTrue(persisted.any { it.name == "pack.zip" })
            assertFalse(persisted.any { it.name == "renamed_doc.txt" })
        }

    @Test
    fun `hidden files preference toggles cleanly and listFiles respects it`() = runBlocking {
        File(testRoot, "visible.txt").writeText("a")
        File(testRoot, ".secret.txt").writeText("b")

        val withoutHidden = repository.listFiles(testRoot.absolutePath, includeHidden = false)
        assertTrue(withoutHidden.any { it.name == "visible.txt" })
        assertFalse(withoutHidden.any { it.name == ".secret.txt" })

        val withHidden = repository.listFiles(testRoot.absolutePath, includeHidden = true)
        assertTrue(withHidden.any { it.name == "visible.txt" })
        assertTrue(withHidden.any { it.name == ".secret.txt" && it.isHidden })
    }
}
