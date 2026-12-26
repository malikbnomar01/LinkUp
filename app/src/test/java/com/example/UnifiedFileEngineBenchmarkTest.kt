package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import androidx.test.core.app.ApplicationProvider
import com.example.data.gallery.GalleryImage
import com.example.data.gallery.GalleryLibraryStore
import com.example.data.local.StorageScannerEngine
import com.example.data.local.UnifiedFileEngine
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import com.example.data.music.MusicFormatPolicy
import com.example.data.processing.DocumentContentEngine
import com.example.data.processing.DocumentLoadResult
import com.example.data.processing.PdfProcessingEngine
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.measureNanoTime

/**
 * Real JVM/Robolectric verification and wall-clock benchmark suite for LinkUp's
 * UnifiedFileEngine, incremental directory-cached scanning, Gallery date-grouping & info cache,
 * MusicFormatPolicy strict separation, and DocumentContentEngine PDF resilience/lazy sampling.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UnifiedFileEngineBenchmarkTest {

    private lateinit var app: Application
    private lateinit var tempRoot: File

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        UnifiedFileEngine.resetForTests()
        tempRoot = File(app.cacheDir, "unified_bench_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        UnifiedFileEngine.resetForTests()
        tempRoot.deleteRecursively()
    }

    @Test
    fun `incremental directory cache skips unchanged folders, detects CRUD changes, and prunes noisy dirs`() {
        val engine = UnifiedFileEngine.getInstance(app)
        val scanner = StorageScannerEngine(app)

        // Create 16 user folders x 100 files = 1,600 user files
        val folderCount = 16
        val filesPerFolder = 100
        for (f in 0 until folderCount) {
            val dir = File(tempRoot, "DCIM/Album_$f").apply { mkdirs() }
            for (i in 0 until filesPerFolder) {
                File(dir, "img_${f}_$i.jpg").writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), i.toByte()))
            }
        }
        // Empty folder and 0-byte file (must not crash scanner)
        File(tempRoot, "Documents/EmptyFolder").mkdirs()
        File(tempRoot, "Documents/zero_byte.pdf").createNewFile()

        // Noisy system/cache directories that must be pruned
        File(tempRoot, "Android/data/com.noisy/cache").apply { mkdirs() }
            .let { File(it, "junk.jpg").writeText("skip") }
        File(tempRoot, "Android/obb/com.game").apply { mkdirs() }
            .let { File(it, "asset.bin").writeText("skip") }
        File(tempRoot, ".thumbnails").apply { mkdirs() }
            .let { File(it, "thumb.jpg").writeText("skip") }

        // User media under Android/media must remain discoverable
        File(tempRoot, "Android/media/com.whatsapp/WhatsApp/Media").apply { mkdirs() }
            .let { File(it, "chat_photo.jpg").writeBytes(byteArrayOf(1, 2, 3, 4)) }

        val roots = listOf(tempRoot to StorageSource.LOCAL)

        // 1. Cold full scan
        val cold = scanner.scanAllStorage(
            customRoots = roots,
            includeMediaStore = false,
            incrementalEngine = engine,
            useDirectoryCache = true
        )
        val expectedInitialCount = folderCount * filesPerFolder + 2 // + zero_byte.pdf + chat_photo.jpg
        val coldPaths = cold.items.filter { !it.isDirectory }.map { it.name }.toSet()
        assertFalse("junk.jpg inside Android/data must be pruned", "junk.jpg" in coldPaths)
        assertFalse("asset.bin inside Android/obb must be pruned", "asset.bin" in coldPaths)
        assertFalse("thumb.jpg inside .thumbnails must be pruned", "thumb.jpg" in coldPaths)
        assertTrue("chat_photo.jpg inside Android/media must be preserved", "chat_photo.jpg" in coldPaths)
        assertTrue("zero_byte.pdf should be indexed safely without crashing", "zero_byte.pdf" in coldPaths)
        assertEquals(expectedInitialCount, cold.items.count { !it.isDirectory })
        assertEquals(0, cold.skippedUnchangedDirs)
        assertTrue("Directory cache should be populated", engine.getDirCacheSize() >= folderCount)

        // 2. Warm incremental scan with no changes
        val warm = scanner.scanAllStorage(
            customRoots = roots,
            includeMediaStore = false,
            incrementalEngine = engine,
            useDirectoryCache = true
        )
        assertEquals(expectedInitialCount, warm.items.count { !it.isDirectory })
        assertTrue(
            "Expected unchanged folders to be skipped, got ${warm.skippedUnchangedDirs}",
            warm.skippedUnchangedDirs >= folderCount
        )

        // 3. Mutate one folder (add, modify, delete) and ensure incremental scan catches all 3
        val targetDir = File(tempRoot, "DCIM/Album_3")
        val addedFile = File(targetDir, "brand_new.jpg").apply { writeBytes(byteArrayOf(9, 9, 9)) }
        val deletedFile = File(targetDir, "img_3_0.jpg").apply { delete() }
        val modifiedFile = File(targetDir, "img_3_1.jpg")
        val newBytes = ByteArray(128) { 42 }
        modifiedFile.writeBytes(newBytes)
        modifiedFile.setLastModified(System.currentTimeMillis() + 5_000L)
        // Force distinct parent mtime on filesystems with 1s granularity
        targetDir.setLastModified(targetDir.lastModified() + 5_000L)

        val delta = scanner.scanAllStorage(
            customRoots = roots,
            includeMediaStore = false,
            incrementalEngine = engine,
            useDirectoryCache = true
        )
        val deltaFiles = delta.items.filter { !it.isDirectory }.associateBy { it.name }
        assertTrue("Added file must be detected", addedFile.name in deltaFiles)
        assertFalse("Deleted file must be removed", deletedFile.name in deltaFiles)
        assertEquals("Modified file size must update", 128L, deltaFiles[modifiedFile.name]?.sizeBytes)
        assertTrue(
            "Unchanged folders should still be skipped during delta scan",
            delta.skippedUnchangedDirs >= folderCount - 1
        )

        println(
            "[BENCHMARK] Scan($expectedInitialCount files): cold=${cold.scanDurationMs}ms " +
                "(skipped=${cold.skippedUnchangedDirs}), warm=${warm.scanDurationMs}ms " +
                "(skipped=${warm.skippedUnchangedDirs}), delta=${delta.scanDurationMs}ms " +
                "(skipped=${delta.skippedUnchangedDirs})"
        )
    }

    @Test
    fun `single-flight coalescing shares one scan and mutation invalidation updates snapshot`() = runBlocking {
        val engine = UnifiedFileEngine.getInstance(app)
        val executions = AtomicInteger(0)

        val sampleItems = (1..250).map { idx ->
            FileItem(
                id = "id_$idx",
                name = if (idx % 5 == 0) "doc_$idx.pdf" else "photo_$idx.jpg",
                path = "${tempRoot.absolutePath}/item_$idx",
                sizeBytes = idx * 100L,
                modifiedTime = 1_700_000_000_000L + idx,
                isDirectory = false,
                category = if (idx % 5 == 0) FileCategory.PDF else FileCategory.IMAGES,
                extension = if (idx % 5 == 0) "pdf" else "jpg",
                mimeType = if (idx % 5 == 0) "application/pdf" else "image/jpeg"
            )
        }

        val results = (1..4).map {
            async {
                engine.runCoalescedScan(force = false) {
                    executions.incrementAndGet()
                    delay(80L)
                    com.example.data.local.ScannedStorageResult(
                        items = sampleItems,
                        devices = emptyList(),
                        scanState = com.example.data.model.StorageScanState(discoveredFilesCount = sampleItems.size),
                        dashboardStats = com.example.data.model.StorageDashboardStats(totalFilesCount = sampleItems.size),
                        skippedUnchangedDirs = 5,
                        scanDurationMs = 80L
                    )
                }
            }
        }.awaitAll()

        assertEquals("Concurrent non-forced scans must coalesce to 1 execution", 1, executions.get())
        assertTrue(results.all { it.items.size == 250 })

        engine.publishSnapshot(sampleItems, durationMs = 80L, skippedDirs = 5, scannedDirs = 10)
        assertEquals(200, engine.snapshot.value.images.size)
        assertEquals(50, engine.snapshot.value.pdfs.size)
        assertEquals(50, engine.getSnapshotPaged(FileCategory.IMAGES, offset = 20, limit = 50).size)
        assertEquals(0, engine.getSnapshotPaged(FileCategory.IMAGES, offset = 500, limit = 10).size)

        // Upsert / rename / delete keep snapshot consistent immediately
        val added = sampleItems.first().copy(id = "new_1", name = "added.jpg", path = "${tempRoot.absolutePath}/added.jpg")
        engine.notifyItemUpserted(added)
        assertEquals(201, engine.snapshot.value.images.size)

        val renamed = added.copy(name = "renamed.jpg", path = "${tempRoot.absolutePath}/renamed.jpg")
        engine.notifyItemRenamedOrMoved(added.path, renamed)
        assertEquals(201, engine.snapshot.value.images.size)
        assertTrue(engine.snapshot.value.images.any { it.name == "renamed.jpg" })
        assertFalse(engine.snapshot.value.images.any { it.name == "added.jpg" })

        engine.notifyItemDeleted(renamed.path)
        assertEquals(200, engine.snapshot.value.images.size)
    }

    @Test
    fun `gallery date grouping across 2000 photos and info cache work accurately`() {
        val now = 1_760_000_000_000L
        val dayMs = 24L * 60L * 60L * 1000L
        val images = (0 until 2_000).map { i ->
            GalleryImage(
                id = "g_$i",
                name = "IMG_$i.jpg",
                path = "${tempRoot.absolutePath}/IMG_$i.jpg",
                sizeBytes = 250_000L + i,
                dateTakenMs = now - (i % 45) * dayMs,
                dateModifiedMs = now - (i % 45) * dayMs,
                width = 1920,
                height = 1080
            )
        }

        val groupNs = measureNanoTime {
            val groups = GalleryLibraryStore.groupImagesByDate(images, nowMs = now)
            assertEquals(45, groups.size)
            assertEquals(2_000, groups.sumOf { it.images.size })
        }

        val store = GalleryLibraryStore(app)
        val firstInfo = store.resolveImageInfo(images.first())
        val cachedInfo = store.resolveImageInfo(images.first())
        assertEquals(firstInfo, cachedInfo)
        store.clearInfoCache()

        println("[BENCHMARK] GalleryLibraryStore.groupImagesByDate(2000 items)=${groupNs / 1_000_000.0}ms")
    }

    @Test
    fun `music policy separates real music from voice, call, notification, and alarm audio`() {
        val musicItem = FileItem(
            id = "m1",
            name = "Track_One.mp3",
            path = "/storage/emulated/0/Music/Album/Track_One.mp3",
            sizeBytes = 4_200_000L,
            modifiedTime = 1_700_000_000_000L,
            isDirectory = false,
            category = FileCategory.AUDIO,
            extension = "mp3",
            mimeType = "audio/mpeg"
        )
        val voiceItem = musicItem.copy(
            id = "v1",
            name = "PTT-20261226-WA0001.mp3",
            path = "/storage/emulated/0/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/PTT-20261226-WA0001.mp3"
        )
        val callItem = musicItem.copy(
            id = "c1",
            name = "Call_Mom.mp3",
            path = "/storage/emulated/0/CallRecordings/Call_Mom.mp3"
        )
        val notifItem = musicItem.copy(
            id = "n1",
            name = "ping.mp3",
            path = "/storage/emulated/0/Notifications/ping.mp3"
        )
        val alarmItem = musicItem.copy(
            id = "a1",
            name = "morning.wav",
            path = "/storage/emulated/0/Alarms/morning.wav",
            extension = "wav",
            mimeType = "audio/wav"
        )

        assertTrue(MusicFormatPolicy.isMusicLibraryCandidate(app, musicItem))
        assertFalse(MusicFormatPolicy.isMusicLibraryCandidate(app, voiceItem))
        assertFalse(MusicFormatPolicy.isMusicLibraryCandidate(app, callItem))
        assertFalse(MusicFormatPolicy.isMusicLibraryCandidate(app, notifItem))
        assertFalse(MusicFormatPolicy.isMusicLibraryCandidate(app, alarmItem))

        // Verify MemoryTrimRegistry safely trims UnifiedFileEngine without throwing
        val engine = UnifiedFileEngine.getInstance(app)
        engine.publishSnapshot(listOf(musicItem))
        @Suppress("DEPRECATION")
        MemoryTrimRegistry.dispatchTrim(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        assertEquals(0, engine.getDirCacheSize())
    }

    @Test
    fun `document engine handles missing, 0-byte, corrupted, and 40-page lazy PDF cleanly`() = runBlocking {
        PdfProcessingEngine.ensureInitialized(app)
        val engine = DocumentContentEngine(app, PdfProcessingEngine(app))

        val missing = engine.inspectAndLoad(
            FileItem(
                id = "miss",
                name = "missing.pdf",
                path = File(tempRoot, "missing.pdf").absolutePath,
                sizeBytes = 100L,
                modifiedTime = 0L,
                isDirectory = false,
                category = FileCategory.PDF,
                extension = "pdf",
                mimeType = "application/pdf"
            )
        )
        assertTrue(missing is DocumentLoadResult.UnsupportedOrError)

        val emptyFile = File(tempRoot, "empty.pdf").apply { createNewFile() }
        val emptyResult = engine.inspectAndLoad(
            FileItem(
                id = "emp",
                name = emptyFile.name,
                path = emptyFile.absolutePath,
                sizeBytes = 0L,
                modifiedTime = emptyFile.lastModified(),
                isDirectory = false,
                category = FileCategory.PDF,
                extension = "pdf",
                mimeType = "application/pdf"
            )
        )
        assertTrue(emptyResult is DocumentLoadResult.UnsupportedOrError)

        val corruptFile = File(tempRoot, "corrupt.pdf").apply { writeText("not a valid pdf header") }
        val corruptResult = engine.inspectAndLoad(
            FileItem(
                id = "cor",
                name = corruptFile.name,
                path = corruptFile.absolutePath,
                sizeBytes = corruptFile.length(),
                modifiedTime = corruptFile.lastModified(),
                isDirectory = false,
                category = FileCategory.PDF,
                extension = "pdf",
                mimeType = "application/pdf"
            )
        )
        assertTrue(corruptResult is DocumentLoadResult.UnsupportedOrError)

        // Generate a real 40-page PDF to exercise lazy dimension sampling (> 30 pages)
        val bigPdf = File(tempRoot, "manual_40p.pdf")
        PDDocument().use { doc ->
            repeat(40) { doc.addPage(PDPage(PDRectangle.A4)) }
            doc.save(bigPdf)
        }
        val bigItem = FileItem(
            id = "big",
            name = bigPdf.name,
            path = bigPdf.absolutePath,
            sizeBytes = bigPdf.length(),
            modifiedTime = bigPdf.lastModified(),
            isDirectory = false,
            category = FileCategory.PDF,
            extension = "pdf",
            mimeType = "application/pdf"
        )
        var loaded: DocumentLoadResult? = null
        val loadNs = measureNanoTime {
            loaded = engine.inspectAndLoad(bigItem)
        }
        assertTrue("Expected PdfReady, got $loaded", loaded is DocumentLoadResult.PdfReady)
        val ready = loaded as DocumentLoadResult.PdfReady
        assertEquals(40, ready.pageCount)
        assertEquals(40, ready.pageDimensions.size)
        println("[BENCHMARK] DocumentContentEngine.inspectAndLoad(40-page PDF)=${loadNs / 1_000_000.0}ms")

        engine.closeActivePdf()
    }
}
