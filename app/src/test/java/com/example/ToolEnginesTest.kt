package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.processing.ArchiveProcessingEngine
import com.example.data.processing.DiffLineType
import com.example.data.processing.FileUtilityEngine
import com.example.data.processing.ImageOutputFormat
import com.example.data.processing.ImageProcessConfig
import com.example.data.processing.MediaProcessingEngine
import com.example.data.processing.PdfProcessingEngine
import com.example.data.processing.ToolResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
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
@Config(sdk = [36])
class ToolEnginesTest {

    private lateinit var context: Context
    private lateinit var workDir: File
    private lateinit var pdfEngine: PdfProcessingEngine
    private lateinit var mediaEngine: MediaProcessingEngine
    private lateinit var archiveEngine: ArchiveProcessingEngine
    private lateinit var utilityEngine: FileUtilityEngine

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        workDir = Files.createTempDirectory("linkup_engines_test").toFile()
        pdfEngine = PdfProcessingEngine(context)
        mediaEngine = MediaProcessingEngine()
        archiveEngine = ArchiveProcessingEngine()
        utilityEngine = FileUtilityEngine()
    }

    @After
    fun teardown() {
        workDir.deleteRecursively()
    }

    private fun createTestBitmapFile(name: String, width: Int, height: Int, color: Int): File {
        val file = File(workDir, name)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        FileOutputStream(file).use { fos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bmp.recycle()
        return file
    }

    // =====================================================
    // PDF PROCESSING ENGINE TESTS
    // =====================================================

    @Test
    fun `pdfEngine textToPdf, inspectPdf, extractPageText, merge, split, rotate, watermark, compress and errors`() = runBlocking {
        // 1. Empty text error
        val emptyErr = pdfEngine.textToPdf("Empty", "   ", File(workDir, "empty.pdf"))
        assertTrue(emptyErr is ToolResult.Error)

        // 2. Create two real PDFs from text
        val pdf1 = File(workDir, "doc1.pdf")
        val longBody1 = (1..80).joinToString("\n") { "LinkUp test paragraph line $it for page extraction verification." }
        val create1 = pdfEngine.textToPdf("Report One", longBody1, pdf1)
        assertTrue("textToPdf 1 failed: ${(create1 as? ToolResult.Error)?.message}", create1 is ToolResult.Success)
        assertTrue(pdf1.exists() && pdf1.length() > 0L)

        val pdf2 = File(workDir, "doc2.pdf")
        val create2 = pdfEngine.textToPdf("Report Two", "Second document payload line.", pdf2)
        assertTrue("textToPdf 2 failed: ${(create2 as? ToolResult.Error)?.message}", create2 is ToolResult.Success)

        // 3. Inspect & Extract Text
        val info1 = pdfEngine.inspectPdf(pdf1)
        assertTrue(info1 is ToolResult.Success)
        val docInfo1 = (info1 as ToolResult.Success).data
        assertTrue(docInfo1.pageCount >= 2)

        val extractedPage1 = pdfEngine.extractPageText(pdf1, 1)
        assertTrue(extractedPage1 is ToolResult.Success)
        assertTrue((extractedPage1 as ToolResult.Success).data.contains("LinkUp test paragraph"))

        // 4. Merge PDFs
        val mergedFile = File(workDir, "merged.pdf")
        val mergedRes = pdfEngine.mergePdfs(listOf(pdf1, pdf2), mergedFile)
        assertTrue("merge failed: ${(mergedRes as? ToolResult.Error)?.message}", mergedRes is ToolResult.Success)
        val mergedInfo = (mergedRes as ToolResult.Success).data
        assertEquals(docInfo1.pageCount + 1, mergedInfo.pageCount)

        // 5. Extract specific page range
        val extractedRangeFile = File(workDir, "extracted.pdf")
        val rangeRes = pdfEngine.extractPages(mergedFile, "1-2", extractedRangeFile)
        assertTrue(rangeRes is ToolResult.Success)
        assertEquals(2, (rangeRes as ToolResult.Success).data.pageCount)

        // Invalid range error
        val badRangeRes = pdfEngine.extractPages(mergedFile, "999-1000", File(workDir, "bad_range.pdf"))
        assertTrue(badRangeRes is ToolResult.Error)

        // 6. Split into individual pages
        val splitDir = File(workDir, "split_out")
        val splitRes = pdfEngine.splitIntoIndividualPages(extractedRangeFile, splitDir, "SplitDoc")
        assertTrue(splitRes is ToolResult.Success)
        assertEquals(2, (splitRes as ToolResult.Success).data.size)

        // 7. Rotate PDF
        val rotatedFile = File(workDir, "rotated.pdf")
        val rotateRes = pdfEngine.rotatePdf(pdf2, 90, "1", rotatedFile)
        assertTrue(rotateRes is ToolResult.Success)
        assertTrue(rotatedFile.exists() && rotatedFile.length() > 0L)

        // 8. Watermark PDF
        val watermarkedFile = File(workDir, "watermarked.pdf")
        val wmRes = pdfEngine.addWatermark(pdf2, "CONFIDENTIAL", watermarkedFile)
        assertTrue(wmRes is ToolResult.Success)
        assertTrue(watermarkedFile.exists() && watermarkedFile.length() > 0L)

        // 9. Images to PDF + Compress PDF
        val imgA = createTestBitmapFile("slide_a.png", 300, 200, Color.BLUE)
        val imgB = createTestBitmapFile("slide_b.png", 200, 300, Color.GREEN)
        val imgPdf = File(workDir, "images.pdf")
        val imgPdfRes = pdfEngine.imagesToPdf(listOf(imgA, imgB), imgPdf)
        assertTrue("imagesToPdf failed: ${(imgPdfRes as? ToolResult.Error)?.message}", imgPdfRes is ToolResult.Success)
        assertEquals(2, (imgPdfRes as ToolResult.Success).data.pageCount)

        val compressedImgPdf = File(workDir, "images_compressed.pdf")
        val compRes = pdfEngine.compressPdf(imgPdf, compressedImgPdf, jpegQuality = 0.4f, maxImageDim = 256)
        assertTrue("compressPdf failed: ${(compRes as? ToolResult.Error)?.message}", compRes is ToolResult.Success)
        assertTrue(compressedImgPdf.exists() && compressedImgPdf.length() > 0L)

        // 10. Corrupted PDF error
        val corruptPdf = File(workDir, "corrupt.pdf").apply { writeText("NOT A PDF HEADER") }
        val corruptInspect = pdfEngine.inspectPdf(corruptPdf)
        assertTrue(corruptInspect is ToolResult.Error)
    }

    // =====================================================
    // MEDIA PROCESSING ENGINE (IMAGE) TESTS
    // =====================================================

    @Test
    fun `mediaEngine inspectImage and processImage resize, filter, rotate and format conversion`() = runBlocking {
        val srcImage = createTestBitmapFile("photo_orig.png", 240, 120, Color.RED)

        val inspected = mediaEngine.inspectImage(srcImage)
        assertTrue(inspected is ToolResult.Success)
        val meta = (inspected as ToolResult.Success).data
        assertEquals(240, meta.width)
        assertEquals(120, meta.height)

        // Resize 50%, Rotate 90 degrees (swaps width/height -> 60x120), Mono filter, JPEG format
        val outJpg = File(workDir, "photo_edited.jpg")
        val config = ImageProcessConfig(
            scalePercent = 50,
            rotationDegrees = 90f,
            brightness = 1.1f,
            contrast = 1.0f,
            filterName = "Mono",
            format = ImageOutputFormat.JPEG,
            quality = 80
        )
        val processed = mediaEngine.processImage(srcImage, outJpg, config)
        assertTrue("processImage failed: ${(processed as? ToolResult.Error)?.message}", processed is ToolResult.Success)
        val resData = (processed as ToolResult.Success).data
        assertTrue(outJpg.exists() && outJpg.length() > 0L)
        assertEquals(60, resData.width)
        assertEquals(120, resData.height)
        assertEquals(ImageOutputFormat.JPEG, resData.format)

        // Convert to WEBP
        val outWebp = File(workDir, "photo_edited.webp")
        val webpRes = mediaEngine.processImage(
            srcImage,
            outWebp,
            ImageProcessConfig(scalePercent = 100, format = ImageOutputFormat.WEBP, quality = 75)
        )
        assertTrue(webpRes is ToolResult.Success)
        assertTrue(outWebp.exists() && outWebp.length() > 0L)

        // Missing or empty image error
        val emptyImg = File(workDir, "empty.jpg").apply { writeBytes(ByteArray(0)) }
        val missingImg = File(workDir, "missing.jpg")
        assertTrue(mediaEngine.inspectImage(emptyImg) is ToolResult.Error)
        assertTrue(mediaEngine.inspectImage(missingImg) is ToolResult.Error)
        assertTrue(mediaEngine.processImage(emptyImg, File(workDir, "out.jpg"), ImageProcessConfig()) is ToolResult.Error)
        assertTrue(mediaEngine.processImage(missingImg, File(workDir, "out2.jpg"), ImageProcessConfig()) is ToolResult.Error)
    }

    // =====================================================
    // ARCHIVE PROCESSING ENGINE TESTS
    // =====================================================

    @Test
    fun `archiveEngine createZip, inspectZip, verifyIntegrity, extractZip with AES-256 and Zip-Slip protection`() = runBlocking {
        val sampleDir = File(workDir, "bundle_src").apply { mkdirs() }
        val f1 = File(sampleDir, "alpha.txt").apply { writeText("Alpha file contents for compression") }
        val sub = File(sampleDir, "nested").apply { mkdirs() }
        val f2 = File(sub, "beta.json").apply { writeText("{\"ok\": true}") }

        // 1. Standard ZIP creation + folder preservation
        val zipOut = File(workDir, "bundle.zip")
        val createRes = archiveEngine.createZip(listOf(sampleDir), zipOut, password = null, compressionLevel = 6)
        assertTrue("createZip failed: ${(createRes as? ToolResult.Error)?.message}", createRes is ToolResult.Success)
        val inspection = (createRes as ToolResult.Success).data
        assertFalse(inspection.isEncrypted)
        assertTrue(inspection.entries.any { it.name.contains("alpha.txt") })
        assertTrue(inspection.entries.any { it.name.contains("beta.json") })

        // 2. Verify & Extract Standard ZIP
        val verifyOk = archiveEngine.verifyIntegrity(zipOut)
        assertTrue(verifyOk is ToolResult.Success)

        val extractDir = File(workDir, "extracted_std")
        val extractRes = archiveEngine.extractZip(zipOut, extractDir)
        assertTrue(extractRes is ToolResult.Success)
        assertEquals(2, (extractRes as ToolResult.Success).data.extractedFileCount)
        assertTrue(File(extractDir, "bundle_src/nested/beta.json").exists())

        // 3. Encrypted AES-256 ZIP
        val encZip = File(workDir, "secret.zip")
        val encRes = archiveEngine.createZip(listOf(f1, f2), encZip, password = "MySecretPassword1")
        assertTrue(encRes is ToolResult.Success)
        assertTrue((encRes as ToolResult.Success).data.isEncrypted)

        // Wrong / missing password rejected
        val noPassErr = archiveEngine.extractZip(encZip, File(workDir, "enc_fail_1"), password = null)
        assertTrue(noPassErr is ToolResult.Error)
        val wrongPassErr = archiveEngine.extractZip(encZip, File(workDir, "enc_fail_2"), password = "wrong")
        assertTrue(wrongPassErr is ToolResult.Error)

        // Correct password succeeds
        val encOutDir = File(workDir, "enc_ok")
        val okExtract = archiveEngine.extractZip(encZip, encOutDir, password = "MySecretPassword1")
        assertTrue("AES extract failed: ${(okExtract as? ToolResult.Error)?.message}", okExtract is ToolResult.Success)
        assertEquals("Alpha file contents for compression", File(encOutDir, "alpha.txt").readText())

        // 4. Zip-Slip path traversal rejection
        val zipSlipArchive = File(workDir, "evil_slip.zip")
        ZipOutputStream(FileOutputStream(zipSlipArchive)).use { zos ->
            zos.putNextEntry(ZipEntry("../../outside_escape.txt"))
            zos.write("malicious".toByteArray())
            zos.closeEntry()
        }
        val slipDest = File(workDir, "slip_target")
        val slipResult = archiveEngine.extractZip(zipSlipArchive, slipDest)
        assertTrue(slipResult is ToolResult.Error)
        assertFalse(File(workDir, "outside_escape.txt").exists())

        // 5. Unsupported archive extension (.rar) & corrupt zip
        val fakeRar = File(workDir, "archive.rar").apply { writeText("Rar!") }
        assertTrue(archiveEngine.inspectZip(fakeRar) is ToolResult.Error)
        assertTrue(archiveEngine.extractZip(fakeRar, File(workDir, "rar_out")) is ToolResult.Error)

        val corruptZip = File(workDir, "broken.zip").apply { writeText("not a zip") }
        assertTrue(archiveEngine.inspectZip(corruptZip) is ToolResult.Error)
    }

    // =====================================================
    // FILE UTILITY ENGINE TESTS
    // =====================================================

    @Test
    fun `utilityEngine duplicates, file comparison, developer inspection, json validator and local assistant`() = runBlocking {
        // 1. Exact SHA-256 duplicates
        val dupA = File(workDir, "copy1.txt").apply { writeText("IDENTICAL PAYLOAD 12345") }
        val dupB = File(workDir, "copy2.txt").apply { writeText("IDENTICAL PAYLOAD 12345") }
        val uniqueC = File(workDir, "unique.txt").apply { writeText("DIFFERENT PAYLOAD 999") }

        val fileItems = listOf(dupA, dupB, uniqueC).map { f ->
            FileItem(
                id = f.absolutePath,
                name = f.name,
                path = f.absolutePath,
                sizeBytes = f.length(),
                modifiedTime = f.lastModified(),
                isDirectory = false,
                extension = f.extension,
                category = FileCategory.DOCUMENTS,
                parentDirectory = workDir.absolutePath
            )
        }

        val dupGroups = utilityEngine.findExactDuplicates(fileItems)
        assertEquals(1, dupGroups.size)
        assertEquals(2, dupGroups.first().files.size)

        // 2. Compare identical vs differing files
        val sameCmp = utilityEngine.compareFiles(dupA, dupB)
        assertTrue(sameCmp is ToolResult.Success)
        assertTrue((sameCmp as ToolResult.Success).data.isIdenticalBytes)

        val diffFileA = File(workDir, "v1.txt").apply { writeText("line1\nline2\nline3") }
        val diffFileB = File(workDir, "v2.txt").apply { writeText("line1\nline2_edited\nline3\nline4") }
        val diffCmp = utilityEngine.compareFiles(diffFileA, diffFileB)
        assertTrue(diffCmp is ToolResult.Success)
        val diffData = (diffCmp as ToolResult.Success).data
        assertFalse(diffData.isIdenticalBytes)
        assertTrue(diffData.isTextDiffAvailable)
        assertTrue(diffData.diffLines.any { it.type == DiffLineType.ADDED && it.content == "line4" })
        assertTrue(diffData.diffLines.any { it.type == DiffLineType.REMOVED && it.content == "line2" })

        val missingCmp = utilityEngine.compareFiles(dupA, File(workDir, "missing.txt"))
        assertTrue(missingCmp is ToolResult.Error)

        // 3. Developer Inspection (checksums + magic header)
        val pdfTest = File(workDir, "header.pdf").apply { writeText("%PDF-1.4\n%%EOF") }
        val devInfo = utilityEngine.inspectForDeveloper(pdfTest)
        assertTrue(devInfo is ToolResult.Success)
        val dev = (devInfo as ToolResult.Success).data
        assertTrue(dev.sha256.length == 64)
        assertTrue(dev.md5.length == 32)
        assertTrue(dev.sha1.length == 40)
        assertNotEquals("", dev.magicBytesHex)

        // 4. JSON Validation
        val validJson = utilityEngine.validateJson("{\"app\":\"LinkUp\",\"count\":3}")
        assertTrue(validJson.isValid)
        assertEquals("JSONObject", validJson.rootType)
        assertEquals(2, validJson.keyOrItemCount)
        assertNotNull(validJson.formattedJson)

        val invalidJson = utilityEngine.validateJson("{bad json:")
        assertFalse(invalidJson.isValid)
        assertNotNull(invalidJson.errorMessage)

        // 5. Local AI File Assistant analysis
        val dupInsight = utilityEngine.analyzeQueryLocally("Find duplicate files", fileItems, pdfEngine)
        assertTrue(dupInsight.matchedFiles.isNotEmpty())
        assertTrue(dupInsight.summary.contains("1"))

        val sumInsight = utilityEngine.analyzeQueryLocally("Summarize copy1.txt", fileItems, pdfEngine)
        assertTrue(sumInsight.details.any { it.contains("IDENTICAL PAYLOAD") })
    }
}
