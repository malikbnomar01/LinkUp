package com.example.data.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.util.DevicePerformanceManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min
import kotlin.math.roundToInt

data class PdfDocumentInfo(
    val file: File,
    val pageCount: Int,
    val fileSizeBytes: Long,
    val title: String,
    val author: String,
    val producer: String,
    val isEncrypted: Boolean,
    val extractedPreviewText: String
)

data class PdfCompressionSummary(
    val outputFile: File,
    val originalBytes: Long,
    val compressedBytes: Long,
    val savedPercent: Int,
    val pageCount: Int,
    val recompressedImageCount: Int
)

class PdfProcessingEngine(context: Context) {

    private val appContext = context.applicationContext

    companion object {
        private val initialized = AtomicBoolean(false)

        fun ensureInitialized(context: Context) {
            if (initialized.compareAndSet(false, true)) {
                try {
                    PDFBoxResourceLoader.init(context.applicationContext)
                } catch (_: Throwable) {
                    // Safe guard if already initialized in test harness
                }
            }
        }
    }


    suspend fun inspectPdf(file: File): ToolResult<PdfDocumentInfo> = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile) {
            return@withContext ToolResult.Error("PDF file not found: ${file.name}")
        }
        if (file.length() == 0L) {
            return@withContext ToolResult.Error("PDF file is empty (0 bytes).")
        }
        ensureInitialized(appContext)
        try {
            PDDocument.load(file).use { doc ->
                val pageCount = doc.numberOfPages
                val info = doc.documentInformation
                val stripper = PDFTextStripper().apply {
                    startPage = 1
                    endPage = min(3, pageCount.coerceAtLeast(1))
                }
                val text = if (pageCount > 0) {
                    try {
                        stripper.getText(doc).trim()
                    } catch (_: Exception) {
                        ""
                    }
                } else ""

                ToolResult.Success(
                    data = PdfDocumentInfo(
                        file = file,
                        pageCount = pageCount,
                        fileSizeBytes = file.length(),
                        title = info?.title?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension,
                        author = info?.author?.takeIf { it.isNotBlank() } ?: "Unknown",
                        producer = info?.producer?.takeIf { it.isNotBlank() } ?: "Standard PDF",
                        isEncrypted = doc.isEncrypted,
                        extractedPreviewText = text
                    ),
                    message = "Loaded PDF ($pageCount pages)",
                    outputFile = file
                )
            }
        } catch (e: Exception) {
            ToolResult.Error("Cannot open PDF '${file.name}': ${e.message ?: "Invalid or corrupted PDF structure"}", e)
        }
    }

    suspend fun extractPageText(file: File, pageOneBased: Int): ToolResult<String> =
        withContext(Dispatchers.IO) {
            if (!file.exists()) return@withContext ToolResult.Error("PDF file does not exist.")
            ensureInitialized(appContext)
            try {
                PDDocument.load(file).use { doc ->
                    val total = doc.numberOfPages
                    if (total == 0) return@withContext ToolResult.Error("PDF contains 0 pages.")
                    val safePage = pageOneBased.coerceIn(1, total)
                    val stripper = PDFTextStripper().apply {
                        startPage = safePage
                        endPage = safePage
                    }
                    val text = stripper.getText(doc).trim()
                    ToolResult.Success(
                        data = text,
                        message = "Extracted text from page $safePage of $total"
                    )
                }
            } catch (e: Exception) {
                ToolResult.Error("Failed to read PDF page text: ${e.message ?: "Corrupted PDF"}", e)
            }
        }

    suspend fun renderPageBitmap(
        file: File,
        pageIndexZeroBased: Int,
        targetWidthPx: Int = 1080
    ): ToolResult<Bitmap> = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext ToolResult.Error("PDF file does not exist.")
        // Try native Android PdfRenderer first for crisp native rendering
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) {
                        return@withContext ToolResult.Error("PDF has 0 pages.")
                    }
                    val safeIdx = pageIndexZeroBased.coerceIn(0, renderer.pageCount - 1)
                    renderer.openPage(safeIdx).use { page ->
                        val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val maxRenderWidth = DevicePerformanceManager.getProfile(appContext)
                            .pdfMaxRenderWidthPx
                            .coerceIn(640, 2048)
                        val w = targetWidthPx.coerceIn(240, maxRenderWidth)
                        val h = (w * aspect).roundToInt().coerceAtLeast(240)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        return@withContext ToolResult.Success(bmp, "Rendered page ${safeIdx + 1}")
                    }
                }
            }
        } catch (_: Throwable) {
            // Fallback to PDFBox pure-Java renderer (also handles environments without native PdfRenderer)
        }

        ensureInitialized(appContext)
        try {
            PDDocument.load(file).use { doc ->
                if (doc.numberOfPages <= 0) return@withContext ToolResult.Error("PDF has 0 pages.")
                val safeIdx = pageIndexZeroBased.coerceIn(0, doc.numberOfPages - 1)
                val renderer = PDFRenderer(doc)
                val bmp = renderer.renderImageWithDPI(safeIdx, 120f)
                ToolResult.Success(bmp, "Rendered page ${safeIdx + 1}")
            }
        } catch (t: Throwable) {
            ToolResult.Error("Unable to render page: ${t.message ?: "Invalid PDF"}", t)
        }
    }

    suspend fun mergePdfs(
        sourceFiles: List<File>,
        outputFile: File,
        onProgress: (Float) -> Unit = {}
    ): ToolResult<PdfDocumentInfo> = withContext(Dispatchers.IO) {
        val validSources = sourceFiles.filter { it.exists() && it.isFile && it.length() > 0 }
        if (validSources.size < 2) {
            return@withContext ToolResult.Error("Select at least 2 valid PDF files to merge.")
        }
        val parent = outputFile.parentFile ?: return@withContext ToolResult.Error("Invalid output path.")
        val totalBytes = validSources.sumOf { it.length() }
        if (!StorageOutputHelper.hasSufficientSpace(parent, totalBytes)) {
            return@withContext ToolResult.Error("Insufficient storage space for merged PDF.")
        }

        ensureInitialized(appContext)
        val tempFile = File(parent, ".tmp_merge_${System.currentTimeMillis()}.pdf")
        try {
            // Validate every input PDF upfront so corrupted files produce explicit error before merging
            var expectedPages = 0
            validSources.forEachIndexed { idx, file ->
                PDDocument.load(file).use { doc ->
                    expectedPages += doc.numberOfPages
                }
                onProgress(0.2f * (idx + 1) / validSources.size)
            }

            val merger = PDFMergerUtility()
            merger.destinationFileName = tempFile.absolutePath
            validSources.forEach { merger.addSource(it) }
            merger.mergeDocuments(MemoryUsageSetting.setupMainMemoryOnly())
            onProgress(0.85f)

            if (!tempFile.exists() || tempFile.length() == 0L) {
                return@withContext ToolResult.Error("PDF merge produced empty output.")
            }
            if (outputFile.exists()) outputFile.delete()
            if (!tempFile.renameTo(outputFile)) {
                tempFile.copyTo(outputFile, overwrite = true)
                tempFile.delete()
            }
            onProgress(1f)

            when (val info = inspectPdf(outputFile)) {
                is ToolResult.Success -> ToolResult.Success(
                    data = info.data,
                    message = "Merged ${validSources.size} PDFs (${info.data.pageCount} pages, expected $expectedPages)",
                    outputFile = outputFile
                )
                is ToolResult.Error -> info
            }
        } catch (e: Exception) {
            if (tempFile.exists()) tempFile.delete()
            ToolResult.Error("Merge failed: ${e.message ?: "Corrupted or encrypted input PDF"}", e)
        }
    }

    suspend fun extractPages(
        sourceFile: File,
        pageRangeSpec: String,
        outputFile: File
    ): ToolResult<PdfDocumentInfo> = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            return@withContext ToolResult.Error("Source PDF file does not exist or is empty.")
        }
        ensureInitialized(appContext)
        try {
            PDDocument.load(sourceFile).use { sourceDoc ->
                val totalPages = sourceDoc.numberOfPages
                if (totalPages <= 0) {
                    return@withContext ToolResult.Error("Source PDF has 0 pages.")
                }
                val pagesToExtract = parsePageRanges(pageRangeSpec, totalPages)
                if (pagesToExtract.isEmpty()) {
                    return@withContext ToolResult.Error(
                        "Invalid page range '$pageRangeSpec'. Valid pages are 1..$totalPages (e.g. 1-3, 5)."
                    )
                }

                PDDocument().use { outDoc ->
                    for (pageNum in pagesToExtract) {
                        val imported = outDoc.importPage(sourceDoc.getPage(pageNum - 1))
                        imported.cropBox = sourceDoc.getPage(pageNum - 1).cropBox
                    }
                    outputFile.parentFile?.mkdirs()
                    outDoc.save(outputFile)
                }
            }
            inspectPdf(outputFile).let { result ->
                when (result) {
                    is ToolResult.Success -> ToolResult.Success(
                        data = result.data,
                        message = "Extracted ${result.data.pageCount} page(s) to ${outputFile.name}",
                        outputFile = outputFile
                    )
                    is ToolResult.Error -> result
                }
            }
        } catch (e: Exception) {
            if (outputFile.exists()) outputFile.delete()
            ToolResult.Error("Failed to extract pages: ${e.message ?: "Unknown error"}", e)
        }
    }

    suspend fun splitIntoIndividualPages(
        sourceFile: File,
        outputDir: File,
        baseName: String
    ): ToolResult<List<File>> = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            return@withContext ToolResult.Error("Source PDF file not found or empty.")
        }
        ensureInitialized(appContext)
        try {
            if (!outputDir.exists()) outputDir.mkdirs()
            val generated = mutableListOf<File>()
            PDDocument.load(sourceFile).use { sourceDoc ->
                val total = sourceDoc.numberOfPages
                if (total <= 0) return@withContext ToolResult.Error("Source PDF has 0 pages.")
                val cleanBase = baseName.removeSuffix(".pdf").ifBlank { sourceFile.nameWithoutExtension }
                for (i in 0 until total) {
                    val outFile = StorageOutputHelper.resolveUniqueFile(outputDir, "${cleanBase}_page_${i + 1}.pdf")
                    PDDocument().use { singleDoc ->
                        singleDoc.importPage(sourceDoc.getPage(i))
                        singleDoc.save(outFile)
                    }
                    if (outFile.exists() && outFile.length() > 0L) {
                        generated.add(outFile)
                    }
                }
            }
            ToolResult.Success(
                data = generated,
                message = "Split into ${generated.size} PDF file(s) inside ${outputDir.name}",
                outputFile = generated.firstOrNull()
            )
        } catch (e: Exception) {
            ToolResult.Error("Split failed: ${e.message ?: "Invalid PDF"}", e)
        }
    }

    suspend fun rotatePdf(
        sourceFile: File,
        degreesClockwise: Int,
        pageRangeSpec: String?,
        outputFile: File
    ): ToolResult<PdfDocumentInfo> = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            return@withContext ToolResult.Error("Source PDF file not found or empty.")
        }
        val normalizedDelta = ((degreesClockwise % 360) + 360) % 360
        if (normalizedDelta !in listOf(0, 90, 180, 270)) {
            return@withContext ToolResult.Error("Rotation angle must be 90, 180, or 270 degrees.")
        }
        ensureInitialized(appContext)
        try {
            PDDocument.load(sourceFile).use { doc ->
                val total = doc.numberOfPages
                if (total == 0) return@withContext ToolResult.Error("PDF has 0 pages.")
                val targets = if (pageRangeSpec.isNullOrBlank()) {
                    (1..total).toList()
                } else {
                    parsePageRanges(pageRangeSpec, total).ifEmpty {
                        return@withContext ToolResult.Error("Invalid page range '$pageRangeSpec' for $total-page PDF.")
                    }
                }
                for (pageNum in targets) {
                    val page = doc.getPage(pageNum - 1)
                    page.rotation = (page.rotation + normalizedDelta) % 360
                }
                outputFile.parentFile?.mkdirs()
                doc.save(outputFile)
            }
            when (val info = inspectPdf(outputFile)) {
                is ToolResult.Success -> ToolResult.Success(
                    data = info.data,
                    message = "Rotated PDF ($normalizedDelta°) saved as ${outputFile.name}",
                    outputFile = outputFile
                )
                is ToolResult.Error -> info
            }
        } catch (e: Exception) {
            if (outputFile.exists()) outputFile.delete()
            ToolResult.Error("Rotation failed: ${e.message ?: "Unknown error"}", e)
        }
    }

    suspend fun compressPdf(
        sourceFile: File,
        outputFile: File,
        jpegQuality: Float = 0.55f,
        maxImageDim: Int = 1280
    ): ToolResult<PdfCompressionSummary> = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            return@withContext ToolResult.Error("PDF file not found or empty.")
        }
        ensureInitialized(appContext)
        val origSize = sourceFile.length()
        val tempFile = File(outputFile.parentFile ?: sourceFile.parentFile, ".tmp_comp_${System.currentTimeMillis()}.pdf")
        try {
            var recompressedImages = 0
            var pageCount = 0
            PDDocument.load(sourceFile).use { doc ->
                pageCount = doc.numberOfPages
                if (pageCount == 0) return@withContext ToolResult.Error("PDF has 0 pages.")
                doc.isAllSecurityToBeRemoved = true

                for (page in doc.pages) {
                    val resources = page.resources ?: continue
                    val xObjNames = resources.xObjectNames?.toList().orEmpty()
                    for (name in xObjNames) {
                        val xObj = try {
                            resources.getXObject(name)
                        } catch (_: Exception) {
                            null
                        }
                        if (xObj is PDImageXObject) {
                            try {
                                val srcBmp = xObj.image ?: continue
                                val scaledBmp = downscaleBitmap(srcBmp, maxImageDim)
                                val reencoded = JPEGFactory.createFromImage(doc, scaledBmp, jpegQuality.coerceIn(0.2f, 0.95f))
                                if (scaledBmp !== srcBmp) scaledBmp.recycle()
                                resources.put(name, reencoded)
                                recompressedImages++
                            } catch (_: Throwable) {
                                // Keep original XObject if image decoding isn't supported for this color space
                            }
                        }
                    }
                }
                outputFile.parentFile?.mkdirs()
                doc.save(tempFile)
            }

            if (!tempFile.exists() || tempFile.length() == 0L) {
                return@withContext ToolResult.Error("Compression produced empty file.")
            }
            if (outputFile.exists()) outputFile.delete()
            if (!tempFile.renameTo(outputFile)) {
                tempFile.copyTo(outputFile, overwrite = true)
                tempFile.delete()
            }

            val compSize = outputFile.length()
            val savedPct = if (origSize > 0) (((origSize - compSize) * 100.0) / origSize).roundToInt() else 0
            val summary = PdfCompressionSummary(
                outputFile = outputFile,
                originalBytes = origSize,
                compressedBytes = compSize,
                savedPercent = savedPct,
                pageCount = pageCount,
                recompressedImageCount = recompressedImages
            )
            val msg = if (savedPct > 0) {
                "Compressed ${sourceFile.name} by $savedPct% ($recompressedImages embedded image(s) optimized)"
            } else {
                "Saved optimized ${outputFile.name} ($pageCount pages; text-only PDF already minimal)"
            }
            ToolResult.Success(summary, msg, outputFile)
        } catch (e: Exception) {
            if (tempFile.exists()) tempFile.delete()
            ToolResult.Error("PDF compression failed: ${e.message ?: "Unknown error"}", e)
        }
    }

    suspend fun imagesToPdf(
        imageFiles: List<File>,
        outputFile: File,
        onProgress: (Float) -> Unit = {}
    ): ToolResult<PdfDocumentInfo> = withContext(Dispatchers.IO) {
        val validImages = imageFiles.filter { it.exists() && it.isFile && it.length() > 0 }
        if (validImages.isEmpty()) {
            return@withContext ToolResult.Error("Select at least one valid image file.")
        }
        ensureInitialized(appContext)
        try {
            PDDocument().use { doc ->
                validImages.forEachIndexed { idx, imgFile ->
                    val bmp = BitmapFactory.decodeFile(imgFile.absolutePath)
                        ?: throw IllegalArgumentException("Cannot decode image: ${imgFile.name}")
                    try {
                        val pageRect = if (bmp.width > bmp.height) {
                            PDRectangle(PDRectangle.A4.height, PDRectangle.A4.width)
                        } else {
                            PDRectangle.A4
                        }
                        val page = PDPage(pageRect)
                        doc.addPage(page)

                        val margin = 24f
                        val availW = pageRect.width - 2 * margin
                        val availH = pageRect.height - 2 * margin
                        val scale = min(availW / bmp.width.toFloat(), availH / bmp.height.toFloat())
                        val drawW = bmp.width * scale
                        val drawH = bmp.height * scale
                        val drawX = (pageRect.width - drawW) / 2f
                        val drawY = (pageRect.height - drawH) / 2f

                        val pdImage = JPEGFactory.createFromImage(doc, bmp, 0.88f)
                        PDPageContentStream(doc, page).use { cs ->
                            cs.drawImage(pdImage, drawX, drawY, drawW, drawH)
                        }
                    } finally {
                        bmp.recycle()
                    }
                    onProgress((idx + 1).toFloat() / validImages.size)
                }
                outputFile.parentFile?.mkdirs()
                doc.save(outputFile)
            }
            when (val info = inspectPdf(outputFile)) {
                is ToolResult.Success -> ToolResult.Success(
                    data = info.data,
                    message = "Converted ${validImages.size} image(s) into ${outputFile.name}",
                    outputFile = outputFile
                )
                is ToolResult.Error -> info
            }
        } catch (e: Exception) {
            if (outputFile.exists()) outputFile.delete()
            ToolResult.Error("Images-to-PDF conversion failed: ${e.message ?: "Unknown error"}", e)
        }
    }

    suspend fun textToPdf(
        title: String,
        bodyText: String,
        outputFile: File
    ): ToolResult<PdfDocumentInfo> = withContext(Dispatchers.IO) {
        val cleanedBody = sanitizeWinAnsi(bodyText)
        if (cleanedBody.isBlank()) {
            return@withContext ToolResult.Error("Cannot create PDF from empty text.")
        }
        ensureInitialized(appContext)
        try {
            PDDocument().use { doc ->
                val font = PDType1Font.HELVETICA
                val boldFont = PDType1Font.HELVETICA_BOLD
                val fontSize = 11f
                val leading = 16f
                val margin = 48f
                val pageWidth = PDRectangle.A4.width
                val pageHeight = PDRectangle.A4.height
                val maxLineWidth = pageWidth - 2 * margin

                val wrappedLines = mutableListOf<String>()
                for (rawLine in cleanedBody.lines()) {
                    if (rawLine.isBlank()) {
                        wrappedLines.add("")
                    } else {
                        val words = rawLine.split(" ")
                        val lineBuf = StringBuilder()
                        for (word in words) {
                            val candidate = if (lineBuf.isEmpty()) word else "$lineBuf $word"
                            val w = try {
                                font.getStringWidth(candidate) / 1000f * fontSize
                            } catch (_: Exception) {
                                candidate.length * (fontSize * 0.55f)
                            }
                            if (w > maxLineWidth && lineBuf.isNotEmpty()) {
                                wrappedLines.add(lineBuf.toString())
                                lineBuf.clear()
                            }
                            if (lineBuf.isNotEmpty()) lineBuf.append(' ')
                            lineBuf.append(word)
                        }
                        if (lineBuf.isNotEmpty()) wrappedLines.add(lineBuf.toString())
                    }
                }

                val safeTitle = sanitizeWinAnsi(title).ifBlank { "Document" }
                var lineIndex = 0
                var pageIndex = 0
                while (lineIndex < wrappedLines.size || pageIndex == 0) {
                    val page = PDPage(PDRectangle.A4)
                    doc.addPage(page)
                    var y = pageHeight - margin
                    PDPageContentStream(doc, page).use { cs ->
                        if (pageIndex == 0) {
                            cs.beginText()
                            cs.setFont(boldFont, 15f)
                            cs.newLineAtOffset(margin, y)
                            cs.showText(safeTitle.take(80))
                            cs.endText()
                            y -= 28f
                        }
                        cs.beginText()
                        cs.setFont(font, fontSize)
                        cs.newLineAtOffset(margin, y)
                        while (lineIndex < wrappedLines.size && y > margin) {
                            val txt = wrappedLines[lineIndex]
                            if (txt.isNotEmpty()) {
                                cs.showText(txt)
                            }
                            cs.newLineAtOffset(0f, -leading)
                            y -= leading
                            lineIndex++
                        }
                        cs.endText()
                    }
                    pageIndex++
                }
                outputFile.parentFile?.mkdirs()
                doc.save(outputFile)
            }
            when (val info = inspectPdf(outputFile)) {
                is ToolResult.Success -> ToolResult.Success(
                    data = info.data,
                    message = "Created PDF ${outputFile.name} (${info.data.pageCount} page(s))",
                    outputFile = outputFile
                )
                is ToolResult.Error -> info
            }
        } catch (e: Exception) {
            if (outputFile.exists()) outputFile.delete()
            ToolResult.Error("Text-to-PDF failed: ${e.message ?: "Unknown error"}", e)
        }
    }

    suspend fun addWatermark(
        sourceFile: File,
        watermarkText: String,
        outputFile: File
    ): ToolResult<PdfDocumentInfo> = withContext(Dispatchers.IO) {
        val cleanText = sanitizeWinAnsi(watermarkText).trim()
        if (cleanText.isEmpty()) {
            return@withContext ToolResult.Error("Enter non-empty watermark text.")
        }
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            return@withContext ToolResult.Error("Source PDF file not found or empty.")
        }
        ensureInitialized(appContext)
        try {
            PDDocument.load(sourceFile).use { doc ->
                val font = PDType1Font.HELVETICA_BOLD
                val gs = PDExtendedGraphicsState().apply {
                    nonStrokingAlphaConstant = 0.22f
                }
                for (page in doc.pages) {
                    val box = page.mediaBox
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.setGraphicsStateParameters(gs)
                        cs.beginText()
                        cs.setFont(font, 36f)
                        cs.setNonStrokingColor(100, 116, 139)
                        val m = Matrix.getRotateInstance(Math.toRadians(35.0), box.width * 0.22f, box.height * 0.38f)
                        cs.setTextMatrix(m)
                        cs.showText(cleanText.take(40))
                        cs.endText()
                    }
                }
                outputFile.parentFile?.mkdirs()
                doc.save(outputFile)
            }
            when (val info = inspectPdf(outputFile)) {
                is ToolResult.Success -> ToolResult.Success(
                    data = info.data,
                    message = "Applied watermark to ${info.data.pageCount} page(s)",
                    outputFile = outputFile
                )
                is ToolResult.Error -> info
            }
        } catch (e: Exception) {
            if (outputFile.exists()) outputFile.delete()
            ToolResult.Error("Watermark failed: ${e.message ?: "Unknown error"}", e)
        }
    }

    fun parsePageRanges(spec: String, maxPage: Int): List<Int> {
        if (maxPage <= 0) return emptyList()
        val result = linkedSetOf<Int>()
        val tokens = spec.split(",", ";").map { it.trim() }.filter { it.isNotEmpty() }
        for (token in tokens) {
            if (token.contains('-')) {
                val parts = token.split('-').map { it.trim() }
                if (parts.size != 2) return emptyList()
                val start = parts[0].toIntOrNull() ?: return emptyList()
                val end = parts[1].toIntOrNull() ?: return emptyList()
                if (start < 1 || end > maxPage || start > end) return emptyList()
                for (p in start..end) result.add(p)
            } else {
                val p = token.toIntOrNull() ?: return emptyList()
                if (p < 1 || p > maxPage) return emptyList()
                result.add(p)
            }
        }
        return result.toList()
    }

    private fun downscaleBitmap(bmp: Bitmap, maxDim: Int): Bitmap {
        val largest = maxOf(bmp.width, bmp.height)
        if (largest <= maxDim) return bmp
        val scale = maxDim.toFloat() / largest.toFloat()
        val w = (bmp.width * scale).roundToInt().coerceAtLeast(1)
        val h = (bmp.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bmp, w, h, true)
    }

    private fun sanitizeWinAnsi(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when {
                ch == '\n' || ch == '\t' -> sb.append(ch)
                ch == '\r' -> {}
                ch.code in 32..126 -> sb.append(ch)
                ch.code in 160..255 -> sb.append(ch)
                else -> sb.append(' ')
            }
        }
        return sb.toString()
    }
}
