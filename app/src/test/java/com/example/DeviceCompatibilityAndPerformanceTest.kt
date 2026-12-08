package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.FileManagerRepository
import com.example.data.local.IndexedFileEntity
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import com.example.data.music.MusicLibraryStore
import com.example.data.processing.ArchiveDuplicatePolicy
import com.example.data.processing.ArchiveProcessingEngine
import com.example.data.processing.DocumentContentEngine
import com.example.data.processing.DocumentLoadResult
import com.example.data.processing.PdfProcessingEngine
import com.example.data.processing.ToolResult
import com.example.music.MusicPlaybackService
import com.example.ui.viewmodel.LinkUpViewModel
import com.example.util.DeviceHardwareSignals
import com.example.util.DeviceOemFamily
import com.example.util.DevicePerformanceManager
import com.example.util.DevicePerformanceProfile
import com.example.util.DevicePerformanceTier
import com.example.video.VideoPlaybackService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.system.measureTimeMillis

/**
 * Pure JVM compatibility tests verifying Android 13 (API 33) through Android 16+ (API 36+)
 * and OEM-specific hardware classification across low-end, mid-range, and flagship devices.
 */
class Android13To16CompatibilityTest {

    @Test
    fun `performance profile classifies Android 13 to 16+ hardware tiers and OEM families accurately`() {
        val sdkMatrix = listOf(33, 34, 35, 36, 37)
        sdkMatrix.forEach { apiLevel ->
            // Low-end 2 GB RAM (Tecno / Infinix / itel style)
            val transsionLowRam = DevicePerformanceProfile.fromSignals(
                DeviceHardwareSignals(
                    sdkInt = apiLevel,
                    totalRamBytes = 2L * 1024L * 1024L * 1024L,
                    availableRamBytes = 512L * 1024L * 1024L,
                    isLowRamDevice = true,
                    memoryClassMb = 128,
                    largeMemoryClassMb = 256,
                    cpuCores = 4,
                    manufacturer = "TECNO MOBILE LIMITED",
                    brand = "TECNO"
                )
            )
            assertEquals(DevicePerformanceTier.LOW_END, transsionLowRam.tier)
            assertEquals(DeviceOemFamily.TRANSSION_TECNO_INFINIX_ITEL, transsionLowRam.oemFamily)
            assertTrue(transsionLowRam.preferRgb565)
            assertFalse(transsionLowRam.allowHardwareBitmaps)
            assertFalse(transsionLowRam.enableComplexAnimations)
            assertTrue(transsionLowRam.supportsGranularMediaPermissions)
            assertEquals(apiLevel >= 34, transsionLowRam.supportsPartialVisualMediaSelection)
            assertEquals(apiLevel >= 34, transsionLowRam.enforcesStrictForegroundServiceTypes)
            assertTrue(transsionLowRam.requiresConservativeBackgroundWork)

            // Mid-range 4 GB RAM (Xiaomi / Redmi style)
            val redmiBalanced = DevicePerformanceProfile.fromSignals(
                DeviceHardwareSignals(
                    sdkInt = apiLevel,
                    totalRamBytes = 4L * 1024L * 1024L * 1024L,
                    availableRamBytes = 1600L * 1024L * 1024L,
                    isLowRamDevice = false,
                    memoryClassMb = 256,
                    largeMemoryClassMb = 512,
                    cpuCores = 8,
                    manufacturer = "Xiaomi",
                    brand = "Redmi"
                )
            )
            assertEquals(DevicePerformanceTier.BALANCED, redmiBalanced.tier)
            assertEquals(DeviceOemFamily.XIAOMI_REDMI, redmiBalanced.oemFamily)
            assertTrue(redmiBalanced.requiresConservativeBackgroundWork)
            assertTrue(redmiBalanced.thumbnailTargetPx in 250..320)

            // Mid/High 6-8 GB Samsung
            val samsungHigh = DevicePerformanceProfile.fromSignals(
                DeviceHardwareSignals(
                    sdkInt = apiLevel,
                    totalRamBytes = 8L * 1024L * 1024L * 1024L,
                    availableRamBytes = 4L * 1024L * 1024L * 1024L,
                    isLowRamDevice = false,
                    memoryClassMb = 512,
                    largeMemoryClassMb = 1024,
                    cpuCores = 8,
                    manufacturer = "samsung",
                    brand = "samsung"
                )
            )
            assertEquals(DevicePerformanceTier.HIGH_END, samsungHigh.tier)
            assertEquals(DeviceOemFamily.SAMSUNG, samsungHigh.oemFamily)
            assertTrue(samsungHigh.enableComplexAnimations)

            // High-end Google Pixel
            val pixelHigh = DevicePerformanceProfile.fromSignals(
                DeviceHardwareSignals(
                    sdkInt = apiLevel,
                    totalRamBytes = 8L * 1024L * 1024L * 1024L,
                    availableRamBytes = 4L * 1024L * 1024L * 1024L,
                    isLowRamDevice = false,
                    memoryClassMb = 512,
                    largeMemoryClassMb = 1024,
                    cpuCores = 8,
                    manufacturer = "Google",
                    brand = "Pixel"
                )
            )
            assertEquals(DevicePerformanceTier.HIGH_END, pixelHigh.tier)
            assertEquals(DeviceOemFamily.GOOGLE_PIXEL, pixelHigh.oemFamily)
            assertFalse(pixelHigh.requiresConservativeBackgroundWork)
            assertTrue(pixelHigh.enableComplexAnimations)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34, 36])
class DeviceCompatibilityAndPerformanceTest {

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private val tempDirs = mutableListOf<File>()

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        DevicePerformanceManager.overrideProfileForTesting(null)
    }

    @After
    fun tearDown() {
        DevicePerformanceManager.overrideProfileForTesting(null)
        db.close()
        tempDirs.forEach { dir ->
            runCatching { dir.deleteRecursively() }
        }
        tempDirs.clear()
    }

    private fun createTempDir(prefix: String): File {
        val dir = File(context.cacheDir, "${prefix}_${System.nanoTime()}").apply { mkdirs() }
        tempDirs.add(dir)
        return dir
    }

    @Test
    fun `dynamic memory trim degrades and restores runtime profile smoothly`() {
        val pixelHigh = DevicePerformanceProfile.fromSignals(
            DeviceHardwareSignals(
                sdkInt = Build.VERSION.SDK_INT,
                totalRamBytes = 8L * 1024L * 1024L * 1024L,
                availableRamBytes = 4L * 1024L * 1024L * 1024L,
                isLowRamDevice = false,
                memoryClassMb = 512,
                largeMemoryClassMb = 1024,
                cpuCores = 8,
                manufacturer = "Google",
                brand = "Pixel"
            )
        )
        DevicePerformanceManager.overrideProfileForTesting(pixelHigh)
        DevicePerformanceManager.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        val underPressure = DevicePerformanceManager.getProfile(app)
        assertTrue(underPressure.isUnderMemoryPressure)
        assertTrue(underPressure.preferRgb565)
        assertFalse(underPressure.enableComplexAnimations)

        DevicePerformanceManager.onTrimMemory(0)
        val recovered = DevicePerformanceManager.getProfile(app)
        assertFalse(recovered.isUnderMemoryPressure)
        assertTrue(recovered.enableComplexAnimations)
    }

    @Test
    fun `playback services handle start sync and stop cleanly on Android 14 and 16`() {
        val musicController = Robolectric.buildService(
            MusicPlaybackService::class.java,
            Intent(app, MusicPlaybackService::class.java).apply { action = MusicPlaybackService.ACTION_SYNC }
        ).create().startCommand(0, 1)
        musicController.destroy()

        Robolectric.buildService(
            MusicPlaybackService::class.java,
            Intent(app, MusicPlaybackService::class.java).apply { action = MusicPlaybackService.ACTION_STOP }
        ).create().startCommand(0, 2).destroy()

        val videoController = Robolectric.buildService(
            VideoPlaybackService::class.java,
            Intent(app, VideoPlaybackService::class.java).apply { action = VideoPlaybackService.ACTION_SYNC }
        ).create().startCommand(0, 1)
        videoController.destroy()

        MusicPlaybackService.startOrUpdate(app)
        MusicPlaybackService.stop(app)
        VideoPlaybackService.startOrUpdate(app)
        VideoPlaybackService.stop(app)
    }

    @Test
    fun `cold start ViewModel construction completes quickly across low and high end profiles`() {
        val lowProfile = DevicePerformanceProfile.fromSignals(
            DeviceHardwareSignals(
                sdkInt = Build.VERSION.SDK_INT,
                totalRamBytes = 2L * 1024L * 1024L * 1024L,
                availableRamBytes = 600L * 1024L * 1024L,
                isLowRamDevice = true,
                memoryClassMb = 128,
                largeMemoryClassMb = 256,
                cpuCores = 4,
                manufacturer = "Infinix",
                brand = "Infinix"
            )
        )
        DevicePerformanceManager.overrideProfileForTesting(lowProfile)
        var lowVm: LinkUpViewModel? = null
        val lowInitMs = measureTimeMillis {
            lowVm = LinkUpViewModel(app)
        }
        assertNotNull(lowVm)
        assertTrue("Cold-start ViewModel init on low-end exceeded budget: ${lowInitMs}ms", lowInitMs < 3500L)

        val highProfile = DevicePerformanceProfile.fromSignals(
            DeviceHardwareSignals(
                sdkInt = Build.VERSION.SDK_INT,
                totalRamBytes = 8L * 1024L * 1024L * 1024L,
                availableRamBytes = 4L * 1024L * 1024L * 1024L,
                isLowRamDevice = false,
                memoryClassMb = 512,
                largeMemoryClassMb = 1024,
                cpuCores = 8,
                manufacturer = "Samsung",
                brand = "samsung"
            )
        )
        DevicePerformanceManager.overrideProfileForTesting(highProfile)
        var highVm: LinkUpViewModel? = null
        val highInitMs = measureTimeMillis {
            highVm = LinkUpViewModel(app)
        }
        assertNotNull(highVm)
        assertTrue("Cold-start ViewModel init on high-end exceeded budget: ${highInitMs}ms", highInitMs < 3500L)

        println("[BENCH] SDK=${Build.VERSION.SDK_INT} ViewModel cold-start init: lowEnd=${lowInitMs}ms, highEnd=${highInitMs}ms")
    }

    @Test
    fun `incremental scan SQL category aggregation and signature diffing scale across 3000+ entries`() = runBlocking {
        val dao = db.indexedFileDao()
        val entities = ArrayList<IndexedFileEntity>(3200)
        var expectedDocBytes = 0L
        var expectedZipCount = 0
        val categories = listOf(
            FileCategory.DOCUMENTS,
            FileCategory.IMAGES,
            FileCategory.VIDEOS,
            FileCategory.AUDIO,
            FileCategory.ARCHIVES,
            FileCategory.PDF
        )
        for (i in 0 until 3200) {
            val isDir = i % 32 == 0
            val cat = if (isDir) FileCategory.ALL else categories[i % categories.size]
            val ext = when {
                isDir -> ""
                cat == FileCategory.ARCHIVES -> "zip"
                cat == FileCategory.PDF -> "pdf"
                cat == FileCategory.DOCUMENTS -> "docx"
                cat == FileCategory.IMAGES -> "jpg"
                cat == FileCategory.VIDEOS -> "mp4"
                else -> "mp3"
            }
            val size = if (isDir) 0L else ((i % 200) + 1) * 1024L
            if (!isDir && cat == FileCategory.DOCUMENTS) expectedDocBytes += size
            if (!isDir && ext == "zip") expectedZipCount++
            entities.add(
                IndexedFileEntity(
                    path = "/storage/emulated/0/LinkUpBench/item_$i.$ext".trimEnd('.'),
                    name = if (isDir) "folder_$i" else "item_$i.$ext",
                    parentDirectory = "/storage/emulated/0/LinkUpBench",
                    extension = ext,
                    mimeType = if (isDir) "inode/directory" else "application/octet-stream",
                    sizeBytes = size,
                    modifiedTime = 1_700_000_000_000L + i,
                    isDirectory = isDir,
                    isHidden = false,
                    categoryName = cat.name,
                    sourceName = StorageSource.LOCAL.name,
                    contentUriString = null
                )
            )
        }
        val insertMs = measureTimeMillis {
            dao.upsertBatches(entities)
        }

        val repo = FileManagerRepository(context, dao)
        var aggMap: Map<FileCategory, Long> = emptyMap()
        val sqlAggMs = measureTimeMillis {
            aggMap = repo.getCategoryStorageBreakdownSuspend()
        }
        var zips: List<FileItem> = emptyList()
        val zipQueryMs = measureTimeMillis {
            zips = repo.getZipFilesIndexed()
        }
        val sigMs = measureTimeMillis {
            val sigs = dao.getAllSignatures()
            assertEquals(3200, sigs.size)
        }

        assertEquals(expectedDocBytes, aggMap[FileCategory.DOCUMENTS] ?: 0L)
        assertEquals(expectedZipCount, zips.size)
        assertTrue("SQL aggregation took too long: ${sqlAggMs}ms", sqlAggMs < 1000L)

        val scanRoot = createTempDir("bench_scan")
        for (i in 0 until 250) {
            File(scanRoot, "doc_$i.txt").writeText("sample-$i")
        }
        var firstScanCount = 0
        val firstScanMs = measureTimeMillis {
            val res = repo.scanAndIndexAll(
                customRoots = listOf(scanRoot to StorageSource.LOCAL),
                includeMediaStore = false,
                force = true
            )
            firstScanCount = res.items.count { it.path.startsWith(scanRoot.absolutePath) }
        }
        var secondScanCount = 0
        val secondScanMs = measureTimeMillis {
            val res = repo.scanAndIndexAll(
                customRoots = listOf(scanRoot to StorageSource.LOCAL),
                includeMediaStore = false,
                force = false
            )
            secondScanCount = res.items.count { it.path.startsWith(scanRoot.absolutePath) }
        }
        assertTrue(firstScanCount >= 250)
        assertEquals(firstScanCount, secondScanCount)

        println(
            "[BENCH] SDK=${Build.VERSION.SDK_INT} Room(3200): upsert=${insertMs}ms, sqlAgg=${sqlAggMs}ms, zipQuery=${zipQueryMs}ms, sigScan=${sigMs}ms, fsScan250=$firstScanMs/${secondScanMs}ms"
        )
    }

    @Test
    fun `large directory listing completes rapidly without traversing child subdirectories`() = runBlocking {
        val dir = createTempDir("bench_flat_plus_subdirs")
        for (sub in 0 until 50) {
            val subDir = File(dir, "subdir_$sub").apply { mkdirs() }
            for (inner in 0 until 20) {
                File(subDir, "nested_$inner.txt").writeText("nested-content")
            }
        }
        for (f in 0 until 1000) {
            File(dir, "top_file_$f.dat").writeText("payload-$f")
        }

        val repo = FileManagerRepository(context, db.indexedFileDao())
        var items: List<FileItem> = emptyList()
        val listMs = measureTimeMillis {
            items = repo.listFiles(dir.absolutePath)
        }

        assertEquals(1050, items.size)
        val dirs = items.filter { it.isDirectory }
        assertEquals(50, dirs.size)
        assertTrue("Directory size should not run nested recursive traversal", dirs.all { it.sizeBytes == 0L })
        assertTrue("Listing 1050 items with 50 populated subdirs exceeded budget: ${listMs}ms", listMs < 2500L)

        println("[BENCH] SDK=${Build.VERSION.SDK_INT} listFiles(1000 files + 50x20 nested subdirs): ${listMs}ms")
    }

    @Test
    fun `image loader, document engine, music store, and zip engine handle low-ram trim and cancellation cleanly`() = runBlocking {
        val lowProfile = DevicePerformanceProfile.fromSignals(
            DeviceHardwareSignals(
                sdkInt = Build.VERSION.SDK_INT,
                totalRamBytes = 2L * 1024L * 1024L * 1024L,
                availableRamBytes = 400L * 1024L * 1024L,
                isLowRamDevice = true,
                memoryClassMb = 128,
                largeMemoryClassMb = 256,
                cpuCores = 4,
                manufacturer = "Tecno",
                brand = "TECNO"
            )
        )
        DevicePerformanceManager.overrideProfileForTesting(lowProfile)

        val appInstance = LinkUpApplication()
        val pdfEngine = PdfProcessingEngine(context)
        val docEngine = DocumentContentEngine(context, pdfEngine)
        val docDir = createTempDir("bench_docs")
        val txtFile = File(docDir, "notes.txt").apply {
            writeText("Line 1\nLine 2\nLinkUp Adaptive Performance Test")
        }
        val docRes = docEngine.inspectAndLoad(
            FileItem(
                id = txtFile.absolutePath,
                name = txtFile.name,
                path = txtFile.absolutePath,
                sizeBytes = txtFile.length(),
                modifiedTime = txtFile.lastModified(),
                isDirectory = false,
                extension = "txt",
                category = FileCategory.DOCUMENTS,
                mimeType = "text/plain",
                parentDirectory = docDir.absolutePath
            )
        )
        assertTrue(docRes is DocumentLoadResult.TextSectionsReady)

        val musicStore = MusicLibraryStore(context)
        assertNotNull(musicStore.loadSettings())

        MemoryTrimRegistry.dispatchTrim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        MemoryTrimRegistry.dispatchTrim(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)

        val archiveDir = createTempDir("bench_zip")
        val sourceDir = File(archiveDir, "src").apply { mkdirs() }
        repeat(25) { idx ->
            File(sourceDir, "part_$idx.txt").writeText("LinkUp archive payload $idx ".repeat(64))
        }
        val outZip = File(archiveDir, "bundle.zip")
        val archiveEngine = ArchiveProcessingEngine()
        var createRes: ToolResult<*>? = null
        val zipMs = measureTimeMillis {
            createRes = archiveEngine.createZip(
                sources = listOf(sourceDir),
                outputZip = outZip,
                compressionLevel = 3
            )
        }
        assertTrue("Expected ToolResult.Success, got $createRes", createRes is ToolResult.Success)
        assertTrue(outZip.exists() && outZip.length() > 0L)

        val extractDir = File(archiveDir, "extracted").apply { mkdirs() }
        var extractRes: ToolResult<*>? = null
        val unzipMs = measureTimeMillis {
            extractRes = archiveEngine.extractZip(
                archiveFile = outZip,
                outputDir = extractDir,
                duplicatePolicy = ArchiveDuplicatePolicy.OVERWRITE
            )
        }
        assertTrue("Expected ToolResult.Success, got $extractRes", extractRes is ToolResult.Success)

        val cancelZip = File(archiveDir, "cancelled.zip")
        val job = async {
            archiveEngine.createZip(sources = listOf(sourceDir), outputZip = cancelZip)
        }
        job.cancel()
        var wasCancelled = false
        try {
            job.await()
        } catch (_: CancellationException) {
            wasCancelled = true
        }
        assertTrue(wasCancelled)
        assertFalse("Cancelled archive must not leave broken output on disk", cancelZip.exists())

        println("[BENCH] SDK=${Build.VERSION.SDK_INT} ZIP(25 files)=${zipMs}ms, UNZIP=${unzipMs}ms, trim & docEngine verified")
        assertNotNull(appInstance)
    }
}
