package com.example.data.processing

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.util.Xml
import com.example.MemoryTrimRegistry
import com.example.data.local.StorageScannerEngine
import com.example.data.model.DocumentClassifier
import com.example.data.model.FileItem
import com.example.util.DevicePerformanceManager
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.rendering.PDFRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.Charset
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.roundToInt

enum class DocumentReaderTypeFilter(val label: String) {
    ALL("All"),
    PDF("PDF"),
    DOC("DOC / DOCX"),
    TXT("TXT"),
    RTF("RTF"),
    OTHER("Other");

    fun matches(item: FileItem): Boolean {
        if (!DocumentClassifier.isDocument(item)) return false
        if (this == ALL) return true
        val ext = item.extension.ifBlank {
            item.name.substringAfterLast('.', "")
        }.lowercase(Locale.ROOT)
        val mime = item.mimeType.lowercase(Locale.ROOT)
        return when (this) {
            ALL -> true
            PDF -> ext == "pdf" || mime == "application/pdf"
            DOC -> ext in setOf("doc", "docx", "odt") ||
                mime == "application/msword" ||
                mime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" ||
                mime == "application/vnd.oasis.opendocument.text"
            TXT -> ext in setOf("txt", "md", "markdown", "log", "csv", "tsv") ||
                mime == "text/plain" || mime == "text/markdown" || mime == "text/csv"
            RTF -> ext == "rtf" || mime == "application/rtf" || mime == "text/rtf"
            OTHER -> !PDF.matches(item) && !DOC.matches(item) && !TXT.matches(item) && !RTF.matches(item)
        }
    }
}

enum class DocumentReaderSortBy(val label: String) {
    NAME("Name"),
    DATE_MODIFIED("Date modified"),
    SIZE("Size")
}

enum class DocumentPageViewMode(val label: String) {
    NORMAL("Normal"),
    HORIZONTAL("Horizontal"),
    DOUBLE("Double")
}

data class DocumentReadingProgress(
    val pageIndex: Int = 0,
    val scrollOffsetPx: Int = 0,
    val zoomScale: Float = 1f,
    val fitToWidth: Boolean = true,
    val pageViewMode: DocumentPageViewMode = DocumentPageViewMode.NORMAL,
    val updatedAtMs: Long = System.currentTimeMillis()
)

class DocumentReadingProgressStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun canonicalKey(path: String): String {
        val f = File(path)
        val canonical = StorageScannerEngine.safeCanonicalPath(f)
        return StorageScannerEngine.normalizePathKey(canonical)
    }

    fun loadProgress(path: String): DocumentReadingProgress? {
        val raw = prefs.getString(canonicalKey(path), null) ?: return null
        return try {
            val json = JSONObject(raw)
            val modeName = json.optString("pageViewMode", DocumentPageViewMode.NORMAL.name)
            val mode = DocumentPageViewMode.entries.firstOrNull { it.name == modeName }
                ?: DocumentPageViewMode.NORMAL
            DocumentReadingProgress(
                pageIndex = json.optInt("pageIndex", 0).coerceAtLeast(0),
                scrollOffsetPx = json.optInt("scrollOffsetPx", 0).coerceAtLeast(0),
                zoomScale = json.optDouble("zoomScale", 1.0).toFloat().coerceIn(0.75f, 3.0f),
                fitToWidth = json.optBoolean("fitToWidth", true),
                pageViewMode = mode,
                updatedAtMs = json.optLong("updatedAtMs", 0L)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun saveProgress(path: String, progress: DocumentReadingProgress) {
        val payload = JSONObject().apply {
            put("pageIndex", progress.pageIndex.coerceAtLeast(0))
            put("scrollOffsetPx", progress.scrollOffsetPx.coerceAtLeast(0))
            put("zoomScale", progress.zoomScale.toDouble())
            put("fitToWidth", progress.fitToWidth)
            put("pageViewMode", progress.pageViewMode.name)
            put("updatedAtMs", progress.updatedAtMs)
        }.toString()
        prefs.edit().putString(canonicalKey(path), payload).commit()
    }

    fun migrateProgress(oldPath: String, newPath: String) {
        val oldKey = canonicalKey(oldPath)
        val newKey = canonicalKey(newPath)
        if (oldKey == newKey) return
        val existing = prefs.getString(oldKey, null) ?: return
        prefs.edit()
            .remove(oldKey)
            .putString(newKey, existing)
            .commit()
    }

    fun clearProgress(path: String) {
        prefs.edit().remove(canonicalKey(path)).commit()
    }

    companion object {
        private const val PREFS_NAME = "linkup_doc_reader_progress_v1"
    }
}

data class DocumentPageDimensions(
    val widthPt: Float,
    val heightPt: Float
) {
    val aspectRatio: Float
        get() = (heightPt / widthPt.coerceAtLeast(1f)).coerceIn(0.35f, 3.2f)
}

data class DocumentTextSection(
    val index: Int,
    val heading: String?,
    val body: String
)

sealed class DocumentLoadResult {
    data class PdfReady(
        val resolvedFile: File,
        val pageCount: Int,
        val pageDimensions: List<DocumentPageDimensions>,
        val title: String,
        val author: String,
        val producer: String
    ) : DocumentLoadResult()

    data class TextSectionsReady(
        val resolvedFile: File,
        val formatLabel: String,
        val sections: List<DocumentTextSection>,
        val title: String,
        val author: String? = null
    ) : DocumentLoadResult()

    data class UnsupportedOrError(
        val message: String,
        val canOpenExternal: Boolean = true
    ) : DocumentLoadResult()
}

class DocumentContentEngine(
    private val context: Context,
    private val pdfEngine: PdfProcessingEngine
) {
    private val appContext = context.applicationContext
    private val pdfMutex = Mutex()
    private var openPdfPathKey: String? = null
    private var openPdfLastModified: Long = -1L
    private var openPfd: ParcelFileDescriptor? = null
    private var openRenderer: PdfRenderer? = null

    private val initialProfile = DevicePerformanceManager.getProfile(appContext)
    private val pageCacheLimitKb = initialProfile.pdfPageCacheKb.coerceAtLeast(4 * 1024)
    private val thumbCacheLimitKb = initialProfile.pdfThumbCacheKb.coerceAtLeast(2 * 1024)

    private val pageBitmapCache = object : LruCache<String, Bitmap>(pageCacheLimitKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    private val thumbnailCache = object : LruCache<String, Bitmap>(thumbCacheLimitKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    private var openPdfBoxDoc: PDDocument? = null
    private var openPdfBoxPathKey: String? = null
    private var openPdfBoxLastModified: Long = -1L

    init {
        val weakSelf = java.lang.ref.WeakReference(this)
        var listenerRef: ((Int) -> Unit)? = null
        val listener: (Int) -> Unit = { level ->
            val engine = weakSelf.get()
            if (engine == null) {
                listenerRef?.let { MemoryTrimRegistry.unregister(it) }
            } else {
                when {
                    level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                        synchronized(engine.pageBitmapCache) { engine.pageBitmapCache.evictAll() }
                        synchronized(engine.thumbnailCache) { engine.thumbnailCache.evictAll() }
                        runCatching { engine.openPdfBoxDoc?.close() }
                        engine.openPdfBoxDoc = null
                        engine.openPdfBoxPathKey = null
                        engine.openPdfBoxLastModified = -1L
                    }
                    level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                        synchronized(engine.pageBitmapCache) { engine.pageBitmapCache.trimToSize(engine.pageCacheLimitKb / 4) }
                        synchronized(engine.thumbnailCache) { engine.thumbnailCache.trimToSize(engine.thumbCacheLimitKb / 4) }
                    }
                }
            }
        }
        listenerRef = listener
        MemoryTrimRegistry.register(listener)
    }

    suspend fun inspectAndLoad(item: FileItem): DocumentLoadResult = withContext(Dispatchers.IO) {
        val resolved = resolveReadableFile(item)
            ?: return@withContext DocumentLoadResult.UnsupportedOrError(
                message = "Document \"${item.name}\" could not be opened. It may have been deleted, moved, or access was denied.",
                canOpenExternal = false
            )

        if (resolved.length() == 0L) {
            return@withContext DocumentLoadResult.UnsupportedOrError(
                message = "\"${item.name}\" is empty (0 bytes).",
                canOpenExternal = true
            )
        }

        val ext = item.extension.ifBlank {
            resolved.extension.ifBlank { item.name.substringAfterLast('.', "") }
        }.lowercase(Locale.ROOT)
        val mime = item.mimeType.lowercase(Locale.ROOT)

        when {
            ext == "pdf" || mime == "application/pdf" -> loadPdfDocument(resolved, item.name)
            ext == "docx" || mime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" ->
                loadDocxDocument(resolved, item.name)
            ext == "odt" || mime == "application/vnd.oasis.opendocument.text" ->
                loadOdtDocument(resolved, item.name)
            ext == "pptx" || mime == "application/vnd.openxmlformats-officedocument.presentationml.presentation" ->
                loadPptxDocument(resolved, item.name)
            ext == "xlsx" || mime == "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" ->
                loadXlsxDocument(resolved, item.name)
            ext == "rtf" || mime == "application/rtf" || mime == "text/rtf" ->
                loadRtfDocument(resolved, item.name)
            ext == "doc" || mime == "application/msword" ->
                loadLegacyDocDocument(resolved, item.name)
            ext in setOf("html", "htm") || mime == "text/html" ->
                loadHtmlDocument(resolved, item.name)
            DocumentClassifier.isDocument(item) || mime.startsWith("text/") ->
                loadPlainTextDocument(resolved, item.name, ext)
            else -> DocumentLoadResult.UnsupportedOrError(
                message = "The format \".${ext.ifBlank { "unknown" }}\" is not supported for inline preview. You can open it with another installed application.",
                canOpenExternal = true
            )
        }
    }

    suspend fun renderPdfPage(
        file: File,
        pageIndexZeroBased: Int,
        targetWidthPx: Int
    ): ToolResult<Bitmap> = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile || !file.canRead()) {
            return@withContext ToolResult.Error("PDF file is missing or unreadable.")
        }
        val maxRenderWidth = DevicePerformanceManager.getProfile(appContext).pdfMaxRenderWidthPx
            .coerceIn(720, 2200)
        val bucketWidth = ((targetWidthPx.coerceIn(320, maxRenderWidth) + 63) / 64) * 64
        val canonical = StorageScannerEngine.safeCanonicalPath(file)
        val cacheKey = "$canonical|${file.lastModified()}|$pageIndexZeroBased|$bucketWidth"
        synchronized(pageBitmapCache) {
            pageBitmapCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { cached ->
                return@withContext ToolResult.Success(cached, "Cached page ${pageIndexZeroBased + 1}")
            }
        }

        val rendered = pdfMutex.withLock {
            // Double check cache after acquiring lock
            synchronized(pageBitmapCache) {
                pageBitmapCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { cached ->
                    return@withLock ToolResult.Success(cached, "Cached page ${pageIndexZeroBased + 1}")
                }
            }
            renderWithActivePdfRenderer(file, canonical, pageIndexZeroBased, bucketWidth)
                ?: renderWithPdfBoxFallback(file, pageIndexZeroBased, bucketWidth)
        }

        if (rendered is ToolResult.Success && !rendered.data.isRecycled) {
            synchronized(pageBitmapCache) {
                pageBitmapCache.put(cacheKey, rendered.data)
            }
        }
        rendered
    }

    suspend fun renderPdfPageThumbnail(
        file: File,
        pageIndexZeroBased: Int,
        targetWidthPx: Int = 260
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile || !file.canRead() || file.length() == 0L) {
            return@withContext null
        }
        val bucketWidth = targetWidthPx.coerceIn(96, 360)
        val canonical = StorageScannerEngine.safeCanonicalPath(file)
        val cacheKey = "thumb|$canonical|${file.lastModified()}|$pageIndexZeroBased|$bucketWidth"
        synchronized(thumbnailCache) {
            thumbnailCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withContext it }
        }
        val bmp = pdfMutex.withLock {
            synchronized(thumbnailCache) {
                thumbnailCache.get(cacheKey)?.takeIf { !it.isRecycled }?.let { return@withLock it }
            }
            val res = renderWithActivePdfRenderer(file, canonical, pageIndexZeroBased, bucketWidth)
                ?: renderWithPdfBoxFallback(file, pageIndexZeroBased, bucketWidth)
            (res as? ToolResult.Success)?.data
        }
        if (bmp != null && !bmp.isRecycled) {
            synchronized(thumbnailCache) {
                thumbnailCache.put(cacheKey, bmp)
            }
        }
        bmp
    }

    suspend fun renderPdfThumbnail(item: FileItem, targetWidthPx: Int = 128): Bitmap? =
        withContext(Dispatchers.IO) {
            val ext = item.extension.ifBlank { item.name.substringAfterLast('.', "") }.lowercase(Locale.ROOT)
            if (ext != "pdf" && !item.mimeType.equals("application/pdf", ignoreCase = true)) {
                return@withContext null
            }
            val file = File(item.path)
            renderPdfPageThumbnail(file, 0, targetWidthPx.coerceIn(72, 200))
        }

    suspend fun closeActivePdf() {
        pdfMutex.withLock {
            closeActivePdfLocked()
        }
    }

    private fun closeActivePdfLocked() {
        try {
            openRenderer?.close()
        } catch (_: Throwable) {}
        try {
            openPfd?.close()
        } catch (_: Throwable) {}
        try {
            openPdfBoxDoc?.close()
        } catch (_: Throwable) {}
        openRenderer = null
        openPfd = null
        openPdfPathKey = null
        openPdfLastModified = -1L
        openPdfBoxDoc = null
        openPdfBoxPathKey = null
        openPdfBoxLastModified = -1L
    }

    private fun ensureActivePdfRendererLocked(file: File, canonical: String): PdfRenderer? {
        val mtime = file.lastModified()
        if (openRenderer != null && openPdfPathKey == canonical && openPdfLastModified == mtime) {
            return openRenderer
        }
        closeActivePdfLocked()
        return try {
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            openPfd = pfd
            openRenderer = renderer
            openPdfPathKey = canonical
            openPdfLastModified = mtime
            renderer
        } catch (_: Throwable) {
            closeActivePdfLocked()
            null
        }
    }

    private fun renderWithActivePdfRenderer(
        file: File,
        canonical: String,
        pageIndexZeroBased: Int,
        targetWidthPx: Int
    ): ToolResult<Bitmap>? {
        return try {
            val renderer = ensureActivePdfRendererLocked(file, canonical) ?: return null
            if (renderer.pageCount <= 0) {
                return ToolResult.Error("PDF contains 0 pages.")
            }
            val safeIdx = pageIndexZeroBased.coerceIn(0, renderer.pageCount - 1)
            renderer.openPage(safeIdx).use { page ->
                val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                val w = targetWidthPx.coerceIn(72, 2800)
                val h = (w * aspect).roundToInt().coerceAtLeast(72)
                val config = DevicePerformanceManager.getProfile(appContext).preferredBitmapConfig
                val bmp = Bitmap.createBitmap(w, h, config)
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                ToolResult.Success(bmp, "Rendered page ${safeIdx + 1}")
            }
        } catch (_: Throwable) {
            closeActivePdfLocked()
            null
        }
    }

    private fun ensureActivePdfBoxDocLocked(file: File): PDDocument? {
        val canonical = StorageScannerEngine.safeCanonicalPath(file)
        val mtime = file.lastModified()
        if (openPdfBoxDoc != null && openPdfBoxPathKey == canonical && openPdfBoxLastModified == mtime) {
            return openPdfBoxDoc
        }
        try {
            openPdfBoxDoc?.close()
        } catch (_: Throwable) {}
        openPdfBoxDoc = null
        return try {
            val doc = PDDocument.load(file)
            openPdfBoxDoc = doc
            openPdfBoxPathKey = canonical
            openPdfBoxLastModified = mtime
            doc
        } catch (_: Throwable) {
            openPdfBoxPathKey = null
            openPdfBoxLastModified = -1L
            null
        }
    }

    private fun renderWithPdfBoxFallback(
        file: File,
        pageIndexZeroBased: Int,
        targetWidthPx: Int
    ): ToolResult<Bitmap> {
        PdfProcessingEngine.ensureInitialized(appContext)
        return try {
            val doc = ensureActivePdfBoxDocLocked(file)
                ?: return ToolResult.Error("Unable to open PDF document.")
            if (doc.numberOfPages <= 0) {
                return ToolResult.Error("PDF contains 0 pages.")
            }
            val safeIdx = pageIndexZeroBased.coerceIn(0, doc.numberOfPages - 1)
            val page = doc.getPage(safeIdx)
            val mediaBox = page?.mediaBox
            val widthPts = mediaBox?.width?.takeIf { it > 0f } ?: 595f
            val dpi = ((targetWidthPx.toFloat() / widthPts) * 72f).coerceIn(36f, 280f)
            val renderer = PDFRenderer(doc)
            val bmp = renderer.renderImageWithDPI(safeIdx, dpi)
            ToolResult.Success(bmp, "Rendered page ${safeIdx + 1}")
        } catch (t: Throwable) {
            try {
                openPdfBoxDoc?.close()
            } catch (_: Throwable) {}
            openPdfBoxDoc = null
            openPdfBoxPathKey = null
            openPdfBoxLastModified = -1L
            if (t is OutOfMemoryError) {
                synchronized(pageBitmapCache) { pageBitmapCache.evictAll() }
                synchronized(thumbnailCache) { thumbnailCache.evictAll() }
            }
            ToolResult.Error("Unable to render PDF page: ${t.message ?: "Insufficient memory or invalid PDF"}", t)
        }
    }

    private suspend fun loadPdfDocument(file: File, displayName: String): DocumentLoadResult {
        val canonical = StorageScannerEngine.safeCanonicalPath(file)
        val nativeDims = pdfMutex.withLock {
            try {
                val renderer = ensureActivePdfRendererLocked(file, canonical)
                if (renderer != null && renderer.pageCount > 0) {
                    val count = renderer.pageCount
                    val dims = ArrayList<DocumentPageDimensions>(count)
                    if (count <= 30) {
                        for (i in 0 until count) {
                            renderer.openPage(i).use { p ->
                                dims.add(
                                    DocumentPageDimensions(
                                        widthPt = p.width.toFloat().coerceAtLeast(1f),
                                        heightPt = p.height.toFloat().coerceAtLeast(1f)
                                    )
                                )
                            }
                        }
                    } else {
                        // Lazy dimension sampling for large PDFs so opening stays instant
                        // without sequentially opening hundreds/thousands of pages.
                        val fallbackDim = renderer.openPage(0).use { p ->
                            DocumentPageDimensions(
                                widthPt = p.width.toFloat().coerceAtLeast(1f),
                                heightPt = p.height.toFloat().coerceAtLeast(1f)
                            )
                        }
                        val sampled = HashMap<Int, DocumentPageDimensions>(8)
                        sampled[0] = fallbackDim
                        for (idx in listOf(1, 2, count / 2, count - 1)) {
                            if (idx in 0 until count && idx !in sampled) {
                                runCatching {
                                    renderer.openPage(idx).use { p ->
                                        sampled[idx] = DocumentPageDimensions(
                                            widthPt = p.width.toFloat().coerceAtLeast(1f),
                                            heightPt = p.height.toFloat().coerceAtLeast(1f)
                                        )
                                    }
                                }
                            }
                        }
                        for (i in 0 until count) {
                            dims.add(sampled[i] ?: fallbackDim)
                        }
                    }
                    dims
                } else null
            } catch (_: Throwable) {
                closeActivePdfLocked()
                null
            }
        }

        if (nativeDims != null && nativeDims.isNotEmpty()) {
            return DocumentLoadResult.PdfReady(
                resolvedFile = file,
                pageCount = nativeDims.size,
                pageDimensions = nativeDims,
                title = file.nameWithoutExtension.ifBlank { displayName },
                author = "Unknown",
                producer = "PDF Document"
            )
        }

        // Fallback to PDFBox inspection (also covers Robolectric JVM environment)
        PdfProcessingEngine.ensureInitialized(appContext)
        return try {
            pdfMutex.withLock {
                val doc = ensureActivePdfBoxDocLocked(file)
                    ?: return@withLock DocumentLoadResult.UnsupportedOrError(
                        "Unable to open PDF document.",
                        canOpenExternal = true
                    )
                val count = doc.numberOfPages
                if (count <= 0) {
                    return@withLock DocumentLoadResult.UnsupportedOrError("PDF contains 0 pages.", canOpenExternal = true)
                }
                val dims = ArrayList<DocumentPageDimensions>(count)
                if (count <= 30) {
                    for (i in 0 until count) {
                        val box = doc.getPage(i)?.mediaBox
                        dims.add(
                            DocumentPageDimensions(
                                widthPt = box?.width?.takeIf { it > 0f } ?: 595f,
                                heightPt = box?.height?.takeIf { it > 0f } ?: 842f
                            )
                        )
                    }
                } else {
                    val firstBox = doc.getPage(0)?.mediaBox
                    val fallbackDim = DocumentPageDimensions(
                        widthPt = firstBox?.width?.takeIf { it > 0f } ?: 595f,
                        heightPt = firstBox?.height?.takeIf { it > 0f } ?: 842f
                    )
                    for (i in 0 until count) {
                        dims.add(fallbackDim)
                    }
                }
                val info = doc.documentInformation
                DocumentLoadResult.PdfReady(
                    resolvedFile = file,
                    pageCount = count,
                    pageDimensions = dims,
                    title = info?.title?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension,
                    author = info?.author?.takeIf { it.isNotBlank() } ?: "Unknown",
                    producer = info?.producer?.takeIf { it.isNotBlank() } ?: "Standard PDF"
                )
            }
        } catch (e: Exception) {
            DocumentLoadResult.UnsupportedOrError(
                message = "Cannot open PDF \"${file.name}\": ${e.message ?: "File is corrupted or password-protected."}",
                canOpenExternal = true
            )
        }
    }

    private fun loadDocxDocument(file: File, displayName: String): DocumentLoadResult {
        return try {
            var documentXmlBytes: ByteArray? = null
            var coreXmlBytes: ByteArray? = null
            ZipInputStream(file.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        when (entry.name) {
                            "word/document.xml" -> documentXmlBytes = readBoundedBytes(zis, MAX_XML_ENTRY_BYTES)
                            "docProps/core.xml" -> coreXmlBytes = readBoundedBytes(zis, 128 * 1024)
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            val xmlBytes = documentXmlBytes
                ?: return DocumentLoadResult.UnsupportedOrError(
                    "Invalid DOCX archive: missing word/document.xml.",
                    canOpenExternal = true
                )

            val paragraphs = parseWordXmlParagraphs(xmlBytes)
            val meta = coreXmlBytes?.let { parseCoreXmlMeta(it) }
            val sections = chunkParagraphsIntoSections(paragraphs, "(Empty DOCX document)")
            DocumentLoadResult.TextSectionsReady(
                resolvedFile = file,
                formatLabel = "Word Document (.DOCX)",
                sections = sections,
                title = meta?.first?.takeIf { it.isNotBlank() } ?: displayName,
                author = meta?.second
            )
        } catch (e: Exception) {
            DocumentLoadResult.UnsupportedOrError(
                "Unable to parse DOCX file \"${file.name}\": ${e.message ?: "Corrupted archive"}",
                canOpenExternal = true
            )
        }
    }

    private fun loadOdtDocument(file: File, displayName: String): DocumentLoadResult {
        return try {
            var contentXmlBytes: ByteArray? = null
            ZipInputStream(file.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name == "content.xml") {
                        contentXmlBytes = readBoundedBytes(zis, MAX_XML_ENTRY_BYTES)
                        break
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            val xmlBytes = contentXmlBytes
                ?: return DocumentLoadResult.UnsupportedOrError(
                    "Invalid ODT document: missing content.xml.",
                    canOpenExternal = true
                )
            val paragraphs = parseXmlParagraphTags(xmlBytes, setOf("p", "h"))
            DocumentLoadResult.TextSectionsReady(
                resolvedFile = file,
                formatLabel = "OpenDocument Text (.ODT)",
                sections = chunkParagraphsIntoSections(paragraphs, "(Empty ODT document)"),
                title = displayName
            )
        } catch (e: Exception) {
            DocumentLoadResult.UnsupportedOrError(
                "Unable to parse ODT file \"${file.name}\": ${e.message ?: "Corrupted archive"}",
                canOpenExternal = true
            )
        }
    }

    private fun loadPptxDocument(file: File, displayName: String): DocumentLoadResult {
        return try {
            val slides = mutableListOf<Pair<Int, ByteArray>>()
            ZipInputStream(file.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.startsWith("ppt/slides/slide") && entry.name.endsWith(".xml")) {
                        val num = entry.name.removePrefix("ppt/slides/slide").removeSuffix(".xml").toIntOrNull() ?: 9999
                        slides.add(num to readBoundedBytes(zis, 512 * 1024))
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            if (slides.isEmpty()) {
                return DocumentLoadResult.UnsupportedOrError("No readable slides found in ${file.name}.", true)
            }
            val sections = slides.sortedBy { it.first }.mapIndexed { idx, (slideNum, xmlBytes) ->
                val lines = parseXmlParagraphTags(xmlBytes, setOf("p"))
                DocumentTextSection(
                    index = idx,
                    heading = "Slide $slideNum",
                    body = lines.joinToString("\n\n").ifBlank { "(No text on slide $slideNum)" }
                )
            }
            DocumentLoadResult.TextSectionsReady(
                resolvedFile = file,
                formatLabel = "PowerPoint (.PPTX)",
                sections = sections,
                title = displayName
            )
        } catch (e: Exception) {
            DocumentLoadResult.UnsupportedOrError(
                "Unable to parse PPTX file \"${file.name}\": ${e.message ?: "Corrupted archive"}",
                true
            )
        }
    }

    private fun loadXlsxDocument(file: File, displayName: String): DocumentLoadResult {
        return try {
            var sharedStringsBytes: ByteArray? = null
            val sheets = mutableListOf<Pair<String, ByteArray>>()
            ZipInputStream(file.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        when {
                            entry.name == "xl/sharedStrings.xml" ->
                                sharedStringsBytes = readBoundedBytes(zis, MAX_XML_ENTRY_BYTES)
                            entry.name.startsWith("xl/worksheets/sheet") && entry.name.endsWith(".xml") ->
                                sheets.add(entry.name.substringAfterLast('/').removeSuffix(".xml") to readBoundedBytes(zis, MAX_XML_ENTRY_BYTES))
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            if (sheets.isEmpty()) {
                return DocumentLoadResult.UnsupportedOrError("No readable worksheets found in ${file.name}.", true)
            }
            val sharedStrings = sharedStringsBytes?.let { parseXlsxSharedStrings(it) } ?: emptyList()
            val sections = sheets.sortedBy { it.first }.mapIndexed { idx, (sheetName, bytes) ->
                val rows = parseXlsxSheetRows(bytes, sharedStrings)
                DocumentTextSection(
                    index = idx,
                    heading = sheetName.replaceFirstChar { it.uppercase() },
                    body = rows.joinToString("\n").ifBlank { "(Empty worksheet)" }
                )
            }
            DocumentLoadResult.TextSectionsReady(
                resolvedFile = file,
                formatLabel = "Excel Spreadsheet (.XLSX)",
                sections = sections,
                title = displayName
            )
        } catch (e: Exception) {
            DocumentLoadResult.UnsupportedOrError(
                "Unable to parse XLSX file \"${file.name}\": ${e.message ?: "Corrupted archive"}",
                true
            )
        }
    }

    private fun loadRtfDocument(file: File, displayName: String): DocumentLoadResult {
        return try {
            val rawBytes = file.inputStream().use { readBoundedBytes(it, MAX_TEXT_BYTES) }
            val raw = String(rawBytes, Charsets.ISO_8859_1)
            val plain = parseRtfToPlainText(raw)
            val paragraphs = plain.split(Regex("\n{2,}")).map { it.trim() }.filter { it.isNotEmpty() }
            DocumentLoadResult.TextSectionsReady(
                resolvedFile = file,
                formatLabel = "Rich Text Format (.RTF)",
                sections = chunkParagraphsIntoSections(paragraphs, "(Empty RTF document)"),
                title = displayName
            )
        } catch (e: Exception) {
            DocumentLoadResult.UnsupportedOrError(
                "Unable to read RTF document \"${file.name}\": ${e.message ?: "Read error"}",
                true
            )
        }
    }

    private fun loadLegacyDocDocument(file: File, displayName: String): DocumentLoadResult {
        return try {
            val bytes = file.inputStream().use { readBoundedBytes(it, MAX_TEXT_BYTES) }
            if (bytes.isEmpty()) {
                return DocumentLoadResult.UnsupportedOrError("Document \"${file.name}\" is empty.", true)
            }
            val headerStr = String(bytes, 0, minOf(bytes.size, 64), Charsets.ISO_8859_1).trimStart()
            if (headerStr.startsWith("{\\rtf", ignoreCase = true)) {
                val plain = parseRtfToPlainText(String(bytes, Charsets.ISO_8859_1))
                val paragraphs = plain.split(Regex("\n{2,}")).map { it.trim() }.filter { it.isNotEmpty() }
                return DocumentLoadResult.TextSectionsReady(
                    resolvedFile = file,
                    formatLabel = "Word Document (.DOC)",
                    sections = chunkParagraphsIntoSections(paragraphs, "(Empty document)"),
                    title = displayName
                )
            }
            if (headerStr.startsWith("<html", ignoreCase = true) || headerStr.startsWith("<!doctype", ignoreCase = true)) {
                val plain = stripHtmlToText(String(bytes, Charsets.UTF_8))
                val paragraphs = plain.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
                return DocumentLoadResult.TextSectionsReady(
                    resolvedFile = file,
                    formatLabel = "Word Document (.DOC)",
                    sections = chunkParagraphsIntoSections(paragraphs, "(Empty document)"),
                    title = displayName
                )
            }
            // Check OLE2 magic signature D0 CF 11 E0 A1 B1 1A E1
            val isOle2 = bytes.size >= 8 &&
                (bytes[0].toInt() and 0xFF) == 0xD0 &&
                (bytes[1].toInt() and 0xFF) == 0xCF &&
                (bytes[2].toInt() and 0xFF) == 0x11 &&
                (bytes[3].toInt() and 0xFF) == 0xE0
            if (isOle2) {
                val extracted = extractReadableRunsFromBinaryDoc(bytes)
                return if (extracted.isNotEmpty()) {
                    DocumentLoadResult.TextSectionsReady(
                        resolvedFile = file,
                        formatLabel = "Word Document (.DOC)",
                        sections = chunkParagraphsIntoSections(extracted, "(No readable text)"),
                        title = displayName
                    )
                } else {
                    DocumentLoadResult.UnsupportedOrError(
                        "Legacy binary .doc formatting in \"${file.name}\" requires an external Office viewer.",
                        canOpenExternal = true
                    )
                }
            }
            // Plain text saved with .doc extension
            val text = String(bytes, detectCharset(bytes))
            val lines = text.lines()
            DocumentLoadResult.TextSectionsReady(
                resolvedFile = file,
                formatLabel = "Word Document (.DOC)",
                sections = chunkLinesIntoSections(lines),
                title = displayName
            )
        } catch (e: Exception) {
            DocumentLoadResult.UnsupportedOrError(
                "Unable to open \"${file.name}\": ${e.message ?: "Unsupported .doc file"}",
                true
            )
        }
    }

    private fun loadHtmlDocument(file: File, displayName: String): DocumentLoadResult {
        return try {
            val bytes = file.inputStream().use { readBoundedBytes(it, MAX_TEXT_BYTES) }
            val plain = stripHtmlToText(String(bytes, detectCharset(bytes)))
            val paragraphs = plain.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            DocumentLoadResult.TextSectionsReady(
                resolvedFile = file,
                formatLabel = "HTML Document",
                sections = chunkParagraphsIntoSections(paragraphs, "(Empty HTML document)"),
                title = displayName
            )
        } catch (e: Exception) {
            DocumentLoadResult.UnsupportedOrError("Unable to read HTML file \"${file.name}\".", true)
        }
    }

    private fun loadPlainTextDocument(file: File, displayName: String, ext: String): DocumentLoadResult {
        return try {
            val bytes = file.inputStream().use { readBoundedBytes(it, MAX_TEXT_BYTES) }
            val charset = detectCharset(bytes)
            val lines = BufferedReader(InputStreamReader(ByteArrayInputStream(bytes), charset)).use { reader ->
                val out = ArrayList<String>()
                var totalChars = 0
                var line = reader.readLine()
                while (line != null && totalChars < MAX_DISPLAY_CHARS) {
                    out.add(line)
                    totalChars += line.length + 1
                    line = reader.readLine()
                }
                if (line != null) {
                    out.add("")
                    out.add("… [Document truncated for preview; use Open With for full large-file editor]")
                }
                out
            }
            val label = when (ext) {
                "md", "markdown" -> "Markdown Document"
                "csv" -> "CSV Document"
                "json" -> "JSON File"
                "xml" -> "XML Document"
                "log" -> "Log File"
                else -> "Text Document (.${ext.ifBlank { "txt" }.uppercase(Locale.ROOT)})"
            }
            DocumentLoadResult.TextSectionsReady(
                resolvedFile = file,
                formatLabel = label,
                sections = chunkLinesIntoSections(lines),
                title = displayName
            )
        } catch (e: Exception) {
            DocumentLoadResult.UnsupportedOrError("Unable to read \"${file.name}\": ${e.message ?: "Read error"}", true)
        }
    }

    private fun resolveReadableFile(item: FileItem): File? {
        if (item.path.isNotBlank()) {
            val direct = File(item.path)
            if (direct.exists() && direct.isFile && direct.canRead()) {
                return direct
            }
        }
        val uriStr = item.contentUriString?.takeIf { it.isNotBlank() } ?: return null
        return try {
            val uri = Uri.parse(uriStr)
            val cacheDir = File(appContext.cacheDir, "doc_reader_cache").apply { if (!exists()) mkdirs() }
            val safeName = item.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "document" }
            val staged = File(cacheDir, "${uriStr.hashCode()}_$safeName")
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                staged.outputStream().use { output ->
                    val buf = ByteArray(16 * 1024)
                    var copied = 0L
                    while (copied < MAX_SCOPED_COPY_BYTES) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        output.write(buf, 0, r)
                        copied += r
                    }
                }
            } ?: return null
            staged.takeIf { it.exists() && it.canRead() }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseWordXmlParagraphs(xmlBytes: ByteArray): List<String> {
        val result = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        val currentParagraph = StringBuilder()
        var inParagraph = false
        var inText = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "p" -> {
                            inParagraph = true
                            currentParagraph.clear()
                        }
                        "t" -> if (inParagraph) inText = true
                        "tab" -> if (inParagraph) currentParagraph.append("    ")
                        "br", "cr" -> if (inParagraph) currentParagraph.append('\n')
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inParagraph && inText) {
                        currentParagraph.append(parser.text ?: "")
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> inText = false
                        "p" -> {
                            if (inParagraph) {
                                val text = currentParagraph.toString().trim()
                                if (text.isNotEmpty()) {
                                    result.add(text)
                                }
                                inParagraph = false
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseCoreXmlMeta(xmlBytes: ByteArray): Pair<String?, String?> {
        var title: String? = null
        var creator: String? = null
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
            var currentTag: String? = null
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> currentTag = parser.name
                    XmlPullParser.TEXT -> {
                        val txt = parser.text?.trim()
                        if (!txt.isNullOrBlank()) {
                            when (currentTag) {
                                "title" -> if (title == null) title = txt
                                "creator" -> if (creator == null) creator = txt
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> currentTag = null
                }
                event = parser.next()
            }
        } catch (_: Exception) {}
        return title to creator
    }

    private fun parseXmlParagraphTags(xmlBytes: ByteArray, paraTags: Set<String>): List<String> {
        val result = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        val sb = StringBuilder()
        var depth = 0
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name in paraTags && depth == 0) {
                        depth = 1
                        sb.clear()
                    } else if (depth > 0) {
                        depth++
                        if (parser.name == "tab") sb.append("    ")
                        if (parser.name == "line-break" || parser.name == "br") sb.append('\n')
                    }
                }
                XmlPullParser.TEXT -> {
                    if (depth > 0) sb.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> {
                    if (depth > 0) {
                        depth--
                        if (depth == 0) {
                            val txt = sb.toString().trim()
                            if (txt.isNotEmpty()) result.add(txt)
                        }
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseXlsxSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        val sb = StringBuilder()
        var inSi = false
        var inText = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "si") {
                        inSi = true
                        sb.clear()
                    } else if (inSi && parser.name == "t") {
                        inText = true
                    }
                }
                XmlPullParser.TEXT -> if (inSi && inText) sb.append(parser.text ?: "")
                XmlPullParser.END_TAG -> {
                    if (parser.name == "t") inText = false
                    else if (parser.name == "si") {
                        list.add(sb.toString())
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseXlsxSheetRows(xmlBytes: ByteArray, sharedStrings: List<String>): List<String> {
        val rows = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        val currentCells = mutableListOf<String>()
        var cellType: String? = null
        var inValue = false
        var inInlineText = false
        val cellBuf = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && rows.size < 2000) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> currentCells.clear()
                        "c" -> {
                            cellType = parser.getAttributeValue(null, "t")
                            cellBuf.clear()
                        }
                        "v" -> inValue = true
                        "t" -> if (cellType == "inlineStr") inInlineText = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inValue || inInlineText) cellBuf.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "v" -> inValue = false
                        "t" -> inInlineText = false
                        "c" -> {
                            val raw = cellBuf.toString().trim()
                            val value = if (cellType == "s") {
                                raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                            } else {
                                raw
                            }
                            if (value.isNotEmpty()) currentCells.add(value)
                            cellType = null
                        }
                        "row" -> if (currentCells.isNotEmpty()) rows.add(currentCells.joinToString(" | "))
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun chunkParagraphsIntoSections(
        paragraphs: List<String>,
        emptyPlaceholder: String
    ): List<DocumentTextSection> {
        if (paragraphs.isEmpty()) {
            return listOf(DocumentTextSection(0, null, emptyPlaceholder))
        }
        val sections = mutableListOf<DocumentTextSection>()
        val buf = StringBuilder()
        var sectionIdx = 0
        for (p in paragraphs) {
            if (buf.isNotEmpty() && buf.length + p.length > 1600) {
                sections.add(DocumentTextSection(sectionIdx++, null, buf.toString().trim()))
                buf.clear()
            }
            if (buf.isNotEmpty()) buf.append("\n\n")
            buf.append(p)
        }
        if (buf.isNotEmpty()) {
            sections.add(DocumentTextSection(sectionIdx, null, buf.toString().trim()))
        }
        return sections
    }

    private fun chunkLinesIntoSections(lines: List<String>): List<DocumentTextSection> {
        if (lines.isEmpty() || (lines.size == 1 && lines[0].isEmpty())) {
            return listOf(DocumentTextSection(0, null, "(Empty text file)"))
        }
        val sections = mutableListOf<DocumentTextSection>()
        var idx = 0
        var sectionIdx = 0
        while (idx < lines.size) {
            val end = minOf(idx + 50, lines.size)
            val body = lines.subList(idx, end).joinToString("\n")
            sections.add(DocumentTextSection(sectionIdx++, null, body))
            idx = end
        }
        return sections
    }

    private fun readBoundedBytes(stream: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (total < maxBytes) {
            val toRead = minOf(buf.size, maxBytes - total)
            val r = stream.read(buf, 0, toRead)
            if (r <= 0) break
            out.write(buf, 0, r)
            total += r
        }
        return out.toByteArray()
    }

    private fun detectCharset(bytes: ByteArray): Charset {
        return when {
            bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xFF) == 0xFE ->
                Charsets.UTF_16LE
            bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0xFE && (bytes[1].toInt() and 0xFF) == 0xFF ->
                Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
    }

    companion object {
        private const val MAX_PAGE_CACHE_KB = 32 * 1024
        private const val MAX_THUMB_CACHE_KB = 12 * 1024
        private const val MAX_XML_ENTRY_BYTES = 4 * 1024 * 1024
        private const val MAX_TEXT_BYTES = 2 * 1024 * 1024
        private const val MAX_DISPLAY_CHARS = 450_000
        private const val MAX_SCOPED_COPY_BYTES = 64L * 1024 * 1024

        private val RTF_SKIP_DESTINATIONS = setOf(
            "fonttbl", "colortbl", "stylesheet", "info", "pict", "object",
            "header", "footer", "headerl", "headerr", "headerf", "footerl",
            "footerr", "footerf", "footnote", "fldinst", "datastore", "themedata",
            "colorschememapping", "latentstyles", "xmlopen", "listtable", "listoverridetable"
        )

        fun parseRtfToPlainText(rtf: String): String {
            val out = StringBuilder()
            val stack = ArrayDeque<Pair<Int, Boolean>>() // (ucSkipCount, ignorableGroup)
            var ucSkip = 1
            var ignorable = false
            var skipNextChars = 0
            var i = 0
            val len = rtf.length

            while (i < len) {
                val ch = rtf[i]
                when (ch) {
                    '{' -> {
                        stack.addLast(ucSkip to ignorable)
                        i++
                    }
                    '}' -> {
                        if (stack.isNotEmpty()) {
                            val prev = stack.removeLast()
                            ucSkip = prev.first
                            ignorable = prev.second
                        }
                        i++
                    }
                    '\\' -> {
                        i++
                        if (i >= len) break
                        val next = rtf[i]
                        when (next) {
                            '\\', '{', '}' -> {
                                if (!ignorable && skipNextChars == 0) out.append(next)
                                if (skipNextChars > 0) skipNextChars--
                                i++
                            }
                            '*' -> {
                                ignorable = true
                                i++
                            }
                            '~' -> {
                                if (!ignorable) out.append(' ')
                                i++
                            }
                            '-', '_' -> {
                                if (!ignorable && next == '_') out.append('-')
                                i++
                            }
                            '\'' -> {
                                // Hex escape \'hh
                                if (i + 2 < len) {
                                    val hex = rtf.substring(i + 1, i + 3)
                                    val code = hex.toIntOrNull(16)
                                    if (!ignorable && code != null) {
                                        if (skipNextChars > 0) skipNextChars-- else out.append(code.toChar())
                                    }
                                    i += 3
                                } else {
                                    i++
                                }
                            }
                            '\r', '\n' -> {
                                if (!ignorable) out.append('\n')
                                i++
                            }
                            else -> {
                                val wordStart = i
                                while (i < len && rtf[i].isLetter()) i++
                                val word = rtf.substring(wordStart, i)
                                val paramStart = i
                                if (i < len && (rtf[i] == '-' || rtf[i].isDigit())) {
                                    i++
                                    while (i < len && rtf[i].isDigit()) i++
                                }
                                val param = rtf.substring(paramStart, i).toIntOrNull()
                                if (i < len && rtf[i] == ' ') i++

                                if (word in RTF_SKIP_DESTINATIONS) {
                                    ignorable = true
                                } else if (!ignorable) {
                                    when (word) {
                                        "par", "line" -> out.append("\n\n")
                                        "tab" -> out.append("    ")
                                        "emdash" -> out.append('—')
                                        "endash" -> out.append('–')
                                        "lquote" -> out.append('‘')
                                        "rquote" -> out.append('’')
                                        "ldblquote" -> out.append('“')
                                        "rdblquote" -> out.append('”')
                                        "bullet" -> out.append("• ")
                                        "uc" -> if (param != null) ucSkip = param.coerceAtLeast(0)
                                        "u" -> {
                                            if (param != null) {
                                                val cp = if (param < 0) param + 65536 else param
                                                out.append(cp.toChar())
                                                skipNextChars = ucSkip
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    '\r', '\n' -> i++
                    else -> {
                        if (!ignorable) {
                            if (skipNextChars > 0) {
                                skipNextChars--
                            } else {
                                out.append(ch)
                            }
                        }
                        i++
                    }
                }
            }
            return out.toString().replace(Regex("\n{3,}"), "\n\n").trim()
        }

        private fun stripHtmlToText(html: String): String {
            return html
                .replace(Regex("<script[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), "")
                .replace(Regex("<style[^>]*>[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), "")
                .replace(Regex("<(br|p|div|li|tr|h[1-6])[^>]*>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<[^>]+>"), "")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace(Regex("\n{3,}"), "\n\n")
                .trim()
        }

        private fun extractReadableRunsFromBinaryDoc(bytes: ByteArray): List<String> {
            // Try UTF-16LE sequences typical of Word 97-2003 FIB text runs and ASCII runs
            val paragraphs = mutableListOf<String>()
            val current = StringBuilder()
            var i = 0
            while (i + 1 < bytes.size) {
                val lo = bytes[i].toInt() and 0xFF
                val hi = bytes[i + 1].toInt() and 0xFF
                val chInt = (hi shl 8) or lo
                if (hi == 0 && (lo in 32..126 || lo == 9 || lo == 10 || lo == 13)) {
                    val ch = chInt.toChar()
                    if (ch == '\r' || ch == '\n') {
                        val s = current.toString().trim()
                        if (s.length >= 12 && s.count { it.isLetterOrDigit() } >= 6) {
                            paragraphs.add(s)
                        }
                        current.clear()
                    } else {
                        current.append(ch)
                    }
                    i += 2
                } else {
                    val s = current.toString().trim()
                    if (s.length >= 16 && s.count { it.isLetterOrDigit() } >= 8 && !s.contains("Root Entry")) {
                        paragraphs.add(s)
                    }
                    current.clear()
                    i += 2
                }
            }
            if (paragraphs.isNotEmpty()) return paragraphs.distinct()

            // Fallback: ASCII runs >= 18 printable chars excluding OLE stream headers
            val ascii = StringBuilder()
            for (b in bytes) {
                val c = (b.toInt() and 0xFF)
                if (c in 32..126 || c == 9) {
                    ascii.append(c.toChar())
                } else {
                    val s = ascii.toString().trim()
                    if (s.length >= 18 && s.count { it.isLetter() } >= 8 &&
                        !s.contains("Microsoft") && !s.contains("WordDocument") && !s.contains("Root Entry")
                    ) {
                        paragraphs.add(s)
                    }
                    ascii.clear()
                }
            }
            return paragraphs.distinct()
        }
    }
}
