package com.example.ui.screens.premium.tools

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.processing.ImageOutputFormat
import com.example.data.processing.ImageProcessConfig
import com.example.data.processing.ImageProcessResult
import com.example.data.processing.PdfDocumentInfo
import com.example.data.processing.ToolResult
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.ToolOutputBanner
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import com.example.util.ShareActionResult
import com.example.util.ShareHelper
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

enum class ScanConvertStep {
    HOME,
    EDITOR,
    OCR,
    EXPORT
}

data class ScannedPage(
    val id: String,
    val title: String,
    val imageUri: Uri? = null,
    val filePath: String? = null,
    val sourcePdfItem: FileItem? = null,
    var filterType: String = "Original",
    var rotationAngle: Float = 0f,
    var pageOcrText: String = ""
)

@Composable
fun ScanConvertScreen(
    allFiles: List<FileItem>,
    isPremiumActive: Boolean = true,
    onOpenPremiumPaywall: () -> Unit = {},
    onImagesToPdf: suspend (List<FileItem>, String) -> ToolResult<PdfDocumentInfo>,
    onTextToPdf: suspend (String, String, String) -> ToolResult<PdfDocumentInfo>,
    onExtractPdfText: suspend (FileItem, Int) -> ToolResult<String>,
    onExportText: suspend (String, String) -> ToolResult<File>,
    onProcessImage: suspend (FileItem, ImageProcessConfig, String) -> ToolResult<ImageProcessResult>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    var currentStep by remember { mutableStateOf(ScanConvertStep.HOME) }
    val documentPages = remember { mutableStateListOf<ScannedPage>() }
    var selectedPageIndex by remember { mutableIntStateOf(0) }
    var showDeviceFilePicker by remember { mutableStateOf(false) }

    val selectableDeviceDocs = remember(allFiles) {
        allFiles.filter {
            !it.isDirectory && (
                it.category == FileCategory.IMAGES ||
                    it.category == FileCategory.PDF ||
                    it.extension.lowercase() in listOf("jpg", "jpeg", "png", "webp", "bmp", "pdf", "txt", "md")
                )
        }.sortedByDescending { it.modifiedTime }
    }

    val recentIndexedDocs = remember(allFiles) {
        allFiles.filter {
            !it.isDirectory && (
                it.extension.lowercase() in listOf("pdf", "txt", "jpg", "jpeg", "png") &&
                    (it.path.contains("LinkUp", ignoreCase = true) ||
                        it.path.contains("Scan", ignoreCase = true) ||
                        it.category == FileCategory.PDF)
                )
        }.sortedByDescending { it.modifiedTime }.take(12)
    }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    var editableOcrText by remember { mutableStateOf("") }
    var isOcrRunning by remember { mutableStateOf(false) }
    var ocrError by remember { mutableStateOf<String?>(null) }
    var ocrOutputMode by remember { mutableStateOf("Searchable PDF") }

    var exportFormat by remember { mutableStateOf("PDF") }
    var exportQuality by remember { mutableStateOf("High") }
    var exportFilename by remember {
        mutableStateOf("Scanned_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}")
    }
    var isExporting by remember { mutableStateOf(false) }
    var exportSuccess by remember { mutableStateOf<String?>(null) }
    var exportError by remember { mutableStateOf<String?>(null) }
    var exportOutputFile by remember { mutableStateOf<File?>(null) }

    fun addImageUriPage(uri: Uri, label: String, backingFile: File? = null) {
        val pageNum = documentPages.size + 1
        documentPages.add(
            ScannedPage(
                id = "page_${System.nanoTime()}",
                title = "Page $pageNum - $label",
                imageUri = uri,
                filePath = backingFile?.absolutePath
            )
        )
        selectedPageIndex = documentPages.lastIndex
        exportSuccess = null
        exportError = null
        exportOutputFile = null
        currentStep = ScanConvertStep.EDITOR
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { ok ->
        val uri = pendingCameraUri
        val f = pendingCameraFile
        if (ok && uri != null) {
            addImageUriPage(uri, f?.name ?: "Camera Capture", f)
        } else {
            onShowMessage("Camera capture cancelled.")
        }
    }

    fun launchCamera() {
        try {
            val dir = File(context.cacheDir, "scan_captures").apply { mkdirs() }
            val out = File(dir, "scan_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
            pendingCameraFile = out
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (e: Exception) {
            onShowMessage("Unable to open camera: ${e.message ?: "Unknown error"}")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCamera()
        } else {
            onShowMessage("Camera permission denied. Choose Gallery or Device Files instead.")
        }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            addImageUriPage(uri, uri.lastPathSegment?.substringAfterLast('/') ?: "Gallery Photo")
        }
    }

    fun runOcrForAllPages() {
        if (documentPages.isEmpty()) return
        scope.launch {
            isOcrRunning = true
            ocrError = null
            val sb = StringBuilder()
            val failures = mutableListOf<String>()
            for ((index, page) in documentPages.withIndex()) {
                val pageText = when {
                    page.pageOcrText.isNotBlank() -> page.pageOcrText
                    page.imageUri != null -> {
                        val res = runMlKitOcr(context, page.imageUri)
                        res.getOrElse { err ->
                            failures.add("Page ${index + 1}: ${err.message}")
                            ""
                        }
                    }
                    page.filePath != null && File(page.filePath).exists() -> {
                        val f = File(page.filePath)
                        if (f.extension.lowercase() == "pdf" && page.sourcePdfItem != null) {
                            when (val pdfRes = onExtractPdfText(page.sourcePdfItem, 1)) {
                                is ToolResult.Success -> pdfRes.data
                                is ToolResult.Error -> {
                                    failures.add("Page ${index + 1}: ${pdfRes.message}")
                                    ""
                                }
                            }
                        } else if (f.extension.lowercase() in listOf("txt", "md", "csv", "json")) {
                            withContext(Dispatchers.IO) { runCatching { f.readText() }.getOrDefault("") }
                        } else {
                            val res = runMlKitOcr(context, Uri.fromFile(f))
                            res.getOrElse { err ->
                                failures.add("Page ${index + 1}: ${err.message}")
                                ""
                            }
                        }
                    }
                    else -> ""
                }
                page.pageOcrText = pageText
                if (pageText.isNotBlank()) {
                    if (sb.isNotEmpty()) sb.append("\n\n--- Page ${index + 1} ---\n\n")
                    sb.append(pageText)
                }
            }
            editableOcrText = sb.toString()
            isOcrRunning = false
            if (editableOcrText.isBlank() && failures.isNotEmpty()) {
                ocrError = failures.first()
            } else if (editableOcrText.isBlank()) {
                ocrError = "No printed text was detected on the selected page(s). You can still export as PDF/Image or type notes manually."
            }
        }
    }

    suspend fun materializePageImageFile(page: ScannedPage, index: Int): File? = withContext(Dispatchers.IO) {
        val existingPath = page.filePath
        if (!existingPath.isNullOrBlank()) {
            val f = File(existingPath)
            if (f.exists() && f.isFile && f.length() > 0L) return@withContext f
        }
        val uri = page.imageUri ?: return@withContext null
        try {
            val mime = context.contentResolver.getType(uri)
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "jpg"
            val dir = File(context.cacheDir, "scan_export_tmp").apply { mkdirs() }
            val tempOut = File(dir, "page_${index + 1}_${System.currentTimeMillis()}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempOut.outputStream().use { output -> input.copyTo(output) }
            } ?: return@withContext null
            if (tempOut.exists() && tempOut.length() > 0L) tempOut else null
        } catch (_: Exception) {
            null
        }
    }

    BackHandler {
        when (currentStep) {
            ScanConvertStep.HOME -> onBack()
            ScanConvertStep.EDITOR -> currentStep = ScanConvertStep.HOME
            ScanConvertStep.OCR -> currentStep = ScanConvertStep.EDITOR
            ScanConvertStep.EXPORT -> currentStep = ScanConvertStep.OCR
        }
    }

    ToolPageLayout(
        title = "Scan & Convert",
        subtitle = when (currentStep) {
            ScanConvertStep.HOME -> "Capture documents, run ML Kit OCR & export PDF/Images"
            ScanConvertStep.EDITOR -> "Review, rotate, enhance & organize pages"
            ScanConvertStep.OCR -> "On-device ML Kit text recognition"
            ScanConvertStep.EXPORT -> "Export PDF, TXT, JPG or PNG"
        },
        icon = Icons.Default.DocumentScanner,
        iconBg = Color(0xFF2563EB),
        onBack = {
            when (currentStep) {
                ScanConvertStep.HOME -> onBack()
                ScanConvertStep.EDITOR -> currentStep = ScanConvertStep.HOME
                ScanConvertStep.OCR -> currentStep = ScanConvertStep.EDITOR
                ScanConvertStep.EXPORT -> currentStep = ScanConvertStep.OCR
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .testTag("scan_convert_screen")
        ) {
            if (!isPremiumActive) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = if (isDark) Color(0xFF2E1A0A) else Color(0xFFFFF7ED)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier.size(36.dp).clip(CircleShape).background(Color(0xFFF59E0B)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text("Premium Tool Locked", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text("Upgrade to unlock multi-page scanner & OCR export", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Button(
                            onClick = onOpenPremiumPaywall,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B))
                        ) {
                            Text("Unlock", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }
            }

            if (currentStep != ScanConvertStep.HOME) {
                StepBreadcrumbBar(
                    currentStep = currentStep,
                    primaryColor = primaryColor,
                    onStepClick = { step ->
                        if (step == ScanConvertStep.HOME || documentPages.isNotEmpty()) {
                            currentStep = step
                        }
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            when (currentStep) {
                ScanConvertStep.HOME -> {
                    ScanHomePage(
                        recentDocs = recentIndexedDocs,
                        pageCountInBuffer = documentPages.size,
                        primaryColor = primaryColor,
                        isDark = isDark,
                        onScanWithCamera = {
                            if (!isPremiumActive) {
                                onOpenPremiumPaywall()
                                return@ScanHomePage
                            }
                            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                                PackageManager.PERMISSION_GRANTED
                            if (granted) launchCamera() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        },
                        onImportGallery = {
                            if (!isPremiumActive) {
                                onOpenPremiumPaywall()
                                return@ScanHomePage
                            }
                            galleryPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onImportFiles = {
                            if (!isPremiumActive) {
                                onOpenPremiumPaywall()
                                return@ScanHomePage
                            }
                            showDeviceFilePicker = true
                        },
                        onResumeEditor = {
                            if (documentPages.isNotEmpty()) currentStep = ScanConvertStep.EDITOR
                        },
                        onOpenRecent = { item ->
                            when (val res = ShareHelper.openFileExternal(context, File(item.path))) {
                                is ShareActionResult.Launched -> onShowMessage(res.message)
                                is ShareActionResult.Failure -> onShowMessage(res.error)
                            }
                        },
                        onShareRecent = { item ->
                            when (val res = ShareHelper.shareFiles(context, listOf(item))) {
                                is ShareActionResult.Launched -> onShowMessage(res.message)
                                is ShareActionResult.Failure -> onShowMessage(res.error)
                            }
                        }
                    )
                }

                ScanConvertStep.EDITOR -> {
                    if (documentPages.isEmpty()) {
                        currentStep = ScanConvertStep.HOME
                    } else {
                        ScanEditorPage(
                            documentPages = documentPages,
                            selectedPageIndex = selectedPageIndex.coerceIn(0, documentPages.lastIndex),
                            onSelectPage = { idx -> selectedPageIndex = idx },
                            onAddPage = { showDeviceFilePicker = true },
                            onRemovePage = { idx ->
                                documentPages.removeAt(idx)
                                if (documentPages.isEmpty()) {
                                    currentStep = ScanConvertStep.HOME
                                } else {
                                    selectedPageIndex = selectedPageIndex.coerceAtMost(documentPages.lastIndex)
                                }
                            },
                            onReorderPage = { fromIdx, toIdx ->
                                if (fromIdx in documentPages.indices && toIdx in documentPages.indices) {
                                    val item = documentPages.removeAt(fromIdx)
                                    documentPages.add(toIdx, item)
                                    selectedPageIndex = toIdx
                                }
                            },
                            primaryColor = primaryColor,
                            isDark = isDark,
                            onNextStep = {
                                currentStep = ScanConvertStep.OCR
                                runOcrForAllPages()
                            }
                        )
                    }
                }

                ScanConvertStep.OCR -> {
                    ScanOcrPage(
                        editableText = editableOcrText,
                        onTextChange = { editableOcrText = it },
                        isRunning = isOcrRunning,
                        ocrError = ocrError,
                        outputMode = ocrOutputMode,
                        onOutputModeChange = { ocrOutputMode = it },
                        primaryColor = primaryColor,
                        isDark = isDark,
                        onRerunOcr = { runOcrForAllPages() },
                        onCopyText = {
                            if (editableOcrText.isNotBlank()) {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("OCR Text", editableOcrText))
                                onShowMessage("Recognized text copied to clipboard")
                            }
                        },
                        onNextStep = {
                            if (ocrOutputMode == "Editable Text") {
                                exportFormat = "TXT"
                            } else {
                                exportFormat = "PDF"
                            }
                            exportSuccess = null
                            exportError = null
                            exportOutputFile = null
                            currentStep = ScanConvertStep.EXPORT
                        }
                    )
                }

                ScanConvertStep.EXPORT -> {
                    ScanExportPage(
                        filename = exportFilename,
                        onFilenameChange = { exportFilename = it },
                        format = exportFormat,
                        onFormatChange = {
                            exportFormat = it
                            exportSuccess = null
                            exportError = null
                        },
                        quality = exportQuality,
                        onQualityChange = { exportQuality = it },
                        isExporting = isExporting,
                        exportSuccess = exportSuccess,
                        exportError = exportError,
                        exportOutputFile = exportOutputFile,
                        primaryColor = primaryColor,
                        isDark = isDark,
                        onShowMessage = onShowMessage,
                        onSaveToStorage = {
                            if (exportFilename.isBlank()) {
                                exportError = "Enter an output file name."
                                return@ScanExportPage
                            }
                            scope.launch {
                                isExporting = true
                                exportSuccess = null
                                exportError = null
                                exportOutputFile = null

                                val baseName = exportFilename.trim()
                                    .removeSuffix(".pdf")
                                    .removeSuffix(".txt")
                                    .removeSuffix(".jpg")
                                    .removeSuffix(".png")

                                when (exportFormat) {
                                    "PDF" -> {
                                        val imageFiles = mutableListOf<FileItem>()
                                        for (i in documentPages.indices) {
                                            val p = documentPages[i]
                                            if (p.imageUri != null || (p.filePath != null && File(p.filePath).extension.lowercase() in listOf("jpg", "jpeg", "png", "webp", "bmp"))) {
                                                val materialized = materializePageImageFile(p, i)
                                                if (materialized != null) {
                                                    imageFiles.add(
                                                        FileItem(
                                                            id = materialized.absolutePath,
                                                            name = materialized.name,
                                                            path = materialized.absolutePath,
                                                            sizeBytes = materialized.length(),
                                                            modifiedTime = materialized.lastModified(),
                                                            isDirectory = false
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                        if (imageFiles.isNotEmpty() && ocrOutputMode == "Searchable PDF") {
                                            when (val res = onImagesToPdf(imageFiles, "$baseName.pdf")) {
                                                is ToolResult.Success -> {
                                                    exportSuccess = res.message
                                                    exportOutputFile = res.outputFile
                                                    onShowMessage(res.message)
                                                }
                                                is ToolResult.Error -> {
                                                    exportError = res.message
                                                    onShowMessage(res.message)
                                                }
                                            }
                                        } else {
                                            val textBody = editableOcrText.ifBlank {
                                                documentPages.joinToString("\n\n") { it.title }
                                            }
                                            when (val res = onTextToPdf(baseName, textBody, "$baseName.pdf")) {
                                                is ToolResult.Success -> {
                                                    exportSuccess = res.message
                                                    exportOutputFile = res.outputFile
                                                    onShowMessage(res.message)
                                                }
                                                is ToolResult.Error -> {
                                                    exportError = res.message
                                                    onShowMessage(res.message)
                                                }
                                            }
                                        }
                                    }
                                    "TXT" -> {
                                        val textBody = editableOcrText
                                        if (textBody.isBlank()) {
                                            exportError = "Recognized text is empty. Run OCR or type text before exporting as TXT."
                                        } else {
                                            when (val res = onExportText("$baseName.txt", textBody)) {
                                                is ToolResult.Success -> {
                                                    exportSuccess = res.message
                                                    exportOutputFile = res.outputFile ?: res.data
                                                    onShowMessage(res.message)
                                                }
                                                is ToolResult.Error -> {
                                                    exportError = res.message
                                                    onShowMessage(res.message)
                                                }
                                            }
                                        }
                                    }
                                    "JPG", "PNG" -> {
                                        val activeIdx = selectedPageIndex.coerceIn(0, documentPages.lastIndex)
                                        val page = documentPages[activeIdx]
                                        val imgFile = materializePageImageFile(page, activeIdx)
                                        if (imgFile == null) {
                                            exportError = "Current page has no image source to export as $exportFormat."
                                        } else {
                                            val mappedFilter = when (page.filterType) {
                                                "Grayscale" -> "Grayscale"
                                                "B&W Text" -> "Grayscale"
                                                "Enhance" -> "Sharpen"
                                                else -> "None"
                                            }
                                            val fmt = if (exportFormat == "PNG") ImageOutputFormat.PNG else ImageOutputFormat.JPEG
                                            val q = when (exportQuality) {
                                                "High" -> 95
                                                "Medium" -> 80
                                                else -> 60
                                            }
                                            val item = FileItem(
                                                id = imgFile.absolutePath,
                                                name = imgFile.name,
                                                path = imgFile.absolutePath,
                                                sizeBytes = imgFile.length(),
                                                modifiedTime = imgFile.lastModified(),
                                                isDirectory = false
                                            )
                                            when (
                                                val res = onProcessImage(
                                                    item,
                                                    ImageProcessConfig(
                                                        rotationDegrees = page.rotationAngle,
                                                        filterName = mappedFilter,
                                                        format = fmt,
                                                        quality = q
                                                    ),
                                                    "$baseName.${fmt.ext}"
                                                )
                                            ) {
                                                is ToolResult.Success -> {
                                                    exportSuccess = res.message
                                                    exportOutputFile = res.outputFile ?: res.data.outputFile
                                                    onShowMessage(res.message)
                                                }
                                                is ToolResult.Error -> {
                                                    exportError = res.message
                                                    onShowMessage(res.message)
                                                }
                                            }
                                        }
                                    }
                                }
                                isExporting = false
                            }
                        },
                        onDone = {
                            currentStep = ScanConvertStep.HOME
                            exportSuccess = null
                            exportError = null
                        }
                    )
                }
            }
        }
    }

    if (showDeviceFilePicker) {
        AlertDialog(
            onDismissRequest = { showDeviceFilePicker = false },
            title = { Text("Select Image, PDF or Text File", fontWeight = FontWeight.Bold) },
            text = {
                if (selectableDeviceDocs.isEmpty()) {
                    Text(
                        "No accessible images, PDFs, or text documents found in storage yet. Capture with Camera or pick from Gallery.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.height(300.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(selectableDeviceDocs.take(40)) { doc ->
                            Card(
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showDeviceFilePicker = false
                                        val file = File(doc.path)
                                        val pageNum = documentPages.size + 1
                                        if (doc.extension.lowercase() in listOf("jpg", "jpeg", "png", "webp", "bmp")) {
                                            addImageUriPage(Uri.fromFile(file), doc.name, file)
                                        } else {
                                            documentPages.add(
                                                ScannedPage(
                                                    id = "page_${System.nanoTime()}",
                                                    title = "Page $pageNum - ${doc.name}",
                                                    filePath = doc.path,
                                                    sourcePdfItem = if (doc.extension.lowercase() == "pdf") doc else null
                                                )
                                            )
                                            selectedPageIndex = documentPages.lastIndex
                                            currentStep = ScanConvertStep.EDITOR
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (doc.extension.lowercase() == "pdf") Icons.Default.PictureAsPdf else Icons.Default.Description,
                                        contentDescription = null,
                                        tint = primaryColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(doc.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${doc.formattedSize} • ${doc.extension.uppercase()}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDeviceFilePicker = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun StepBreadcrumbBar(
    currentStep: ScanConvertStep,
    primaryColor: Color,
    onStepClick: (ScanConvertStep) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(primaryColor.copy(alpha = 0.08f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val steps = listOf(
            Triple(ScanConvertStep.HOME, "1. Input", Icons.Default.DocumentScanner),
            Triple(ScanConvertStep.EDITOR, "2. Edit", Icons.Default.Crop),
            Triple(ScanConvertStep.OCR, "3. OCR", Icons.Default.AutoAwesome),
            Triple(ScanConvertStep.EXPORT, "4. Export", Icons.Default.Save)
        )

        steps.forEach { (step, label, icon) ->
            val isActive = currentStep == step
            val isPassed = currentStep.ordinal > step.ordinal
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isActive) primaryColor else Color.Transparent)
                    .clickable { onStepClick(step) }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (isActive) Color.White else if (isPassed) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = label,
                    fontSize = 10.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                    color = if (isActive) Color.White else if (isPassed) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
        }
    }
}

@Composable
private fun ScanHomePage(
    recentDocs: List<FileItem>,
    pageCountInBuffer: Int,
    primaryColor: Color,
    isDark: Boolean,
    onScanWithCamera: () -> Unit,
    onImportGallery: () -> Unit,
    onImportFiles: () -> Unit,
    onResumeEditor: () -> Unit,
    onOpenRecent: (FileItem) -> Unit,
    onShareRecent: (FileItem) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isDark) Color(0xFF0F1E36).copy(alpha = 0.9f) else Color(0xFFF0F7FF)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFBFDBFE), RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Brush.linearGradient(listOf(Color(0xFF2563EB), Color(0xFF7C3AED)))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.DocumentScanner, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("Document Scanner & OCR", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text("Capture real pages or select photos/PDFs to run ML Kit OCR and export", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = primaryColor),
                            modifier = Modifier.weight(1f).clickable(onClick = onScanWithCamera)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("Camera", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }

                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)),
                            modifier = Modifier.weight(1f).clickable(onClick = onImportGallery)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = primaryColor, modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("Gallery", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0)),
                            modifier = Modifier.weight(1f).clickable(onClick = onImportFiles)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("Files", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (pageCountInBuffer > 0) {
                        Button(
                            onClick = onResumeEditor,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                        ) {
                            Text("Continue Current Session ($pageCountInBuffer page(s))", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Documents & Exports on Device", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                GlassmorphicBadge(text = "${recentDocs.size} files", badgeColor = primaryColor)
            }
        }

        if (recentDocs.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "No exported scans or PDFs found yet. Use Camera, Gallery, or Files above to start scanning.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(recentDocs, key = { it.id }) { doc ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenRecent(doc) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (doc.extension.lowercase() == "pdf") Icons.Default.PictureAsPdf else Icons.Default.Description,
                            contentDescription = null,
                            tint = if (doc.extension.lowercase() == "pdf") Color(0xFFEF4444) else primaryColor,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(doc.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${doc.formattedSize} • ${doc.parentDirectory}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { onShareRecent(doc) }) {
                            Icon(Icons.Default.Share, contentDescription = "Share", tint = primaryColor, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanEditorPage(
    documentPages: List<ScannedPage>,
    selectedPageIndex: Int,
    onSelectPage: (Int) -> Unit,
    onAddPage: () -> Unit,
    onRemovePage: (Int) -> Unit,
    onReorderPage: (from: Int, to: Int) -> Unit,
    primaryColor: Color,
    isDark: Boolean,
    onNextStep: () -> Unit
) {
    val currentPage = documentPages[selectedPageIndex]
    var rotationSteps by remember(currentPage.id) { mutableIntStateOf((currentPage.rotationAngle / 90f).toInt()) }
    var selectedFilter by remember(currentPage.id) { mutableStateOf(currentPage.filterType) }
    val filters = listOf("Original", "Enhance", "Grayscale", "B&W Text")

    val colorFilter = when (selectedFilter) {
        "Grayscale" -> ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
        "B&W Text" -> ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    1.5f, 1.5f, 1.5f, 0f, -255f,
                    1.5f, 1.5f, 1.5f, 0f, -255f,
                    1.5f, 1.5f, 1.5f, 0f, -255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        else -> null
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Document Pages (${documentPages.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { onReorderPage(selectedPageIndex, selectedPageIndex - 1) },
                                enabled = selectedPageIndex > 0,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Move Left", modifier = Modifier.size(16.dp))
                            }
                            IconButton(
                                onClick = { onReorderPage(selectedPageIndex, selectedPageIndex + 1) },
                                enabled = selectedPageIndex < documentPages.lastIndex,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Move Right", modifier = Modifier.size(16.dp))
                            }
                            Button(
                                onClick = onAddPage,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("Add Page", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(documentPages) { idx, _ ->
                            val isSelected = idx == selectedPageIndex
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) primaryColor.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant)
                                    .border(if (isSelected) 1.5.dp else 0.5.dp, if (isSelected) primaryColor else Color.Gray.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                                    .clickable { onSelectPage(idx) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("P${idx + 1}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (isSelected) primaryColor else MaterialTheme.colorScheme.onSurface)
                                    if (isSelected) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Delete Page",
                                            tint = Color(0xFFEF4444),
                                            modifier = Modifier.size(14.dp).clickable { onRemovePage(idx) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = if (isDark) Color(0xFF0B1424) else Color(0xFFF8FAFC)),
                modifier = Modifier.fillMaxWidth().height(260.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.Center) {
                    val model: Any? = currentPage.imageUri ?: currentPage.filePath?.let { File(it) }?.takeIf {
                        it.exists() && it.extension.lowercase() in listOf("jpg", "jpeg", "png", "webp", "bmp")
                    }
                    if (model != null) {
                        AsyncImage(
                            model = model,
                            contentDescription = currentPage.title,
                            colorFilter = colorFilter,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(10.dp))
                                .graphicsLayer { rotationZ = (rotationSteps * 90f) }
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(44.dp))
                            Text(currentPage.title, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("Ready for text extraction & export", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Orientation (${rotationSteps * 90}°)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        OutlinedButton(
                            onClick = {
                                rotationSteps = (rotationSteps + 1) % 4
                                currentPage.rotationAngle = (rotationSteps * 90).toFloat()
                            },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Rotate 90°", fontSize = 11.sp)
                        }
                    }

                    Text("Filter Mode", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        filters.forEach { filter ->
                            val isSelected = selectedFilter == filter
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) primaryColor else Color.Transparent)
                                    .border(1.dp, if (isSelected) primaryColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                    .clickable {
                                        selectedFilter = filter
                                        currentPage.filterType = filter
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = filter,
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = onNextStep,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Run OCR & Extract Text ->", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun ScanOcrPage(
    editableText: String,
    onTextChange: (String) -> Unit,
    isRunning: Boolean,
    ocrError: String?,
    outputMode: String,
    onOutputModeChange: (String) -> Unit,
    primaryColor: Color,
    isDark: Boolean,
    onRerunOcr: () -> Unit,
    onCopyText: () -> Unit,
    onNextStep: () -> Unit
) {
    val outputModes = listOf("Searchable PDF", "Editable Text")
    val wordCount = remember(editableText) {
        editableText.trim().split(Regex("\\s+")).count { it.isNotBlank() }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ML Kit On-Device OCR", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (isRunning) "Recognizing text from pages..." else "$wordCount words • ${editableText.length} characters",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = onRerunOcr, enabled = !isRunning, shape = RoundedCornerShape(8.dp)) {
                            Text("Re-scan", fontSize = 11.sp)
                        }
                        Button(
                            onClick = onCopyText,
                            enabled = editableText.isNotBlank(),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor.copy(alpha = 0.15f))
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, tint = primaryColor, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copy", fontSize = 11.sp, color = primaryColor, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (isRunning) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = primaryColor)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Running ML Kit text recognition...", fontSize = 12.sp)
                }
            }
        }

        if (!ocrError.isNullOrBlank()) {
            item {
                ToolOutputBanner(
                    successMessage = null,
                    errorMessage = ocrError,
                    outputFile = null,
                    onShowMessage = {}
                )
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Target Export Mode", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        outputModes.forEach { mode ->
                            val isSelected = outputMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) primaryColor else Color.Transparent)
                                    .border(1.dp, if (isSelected) primaryColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                    .clickable { onOutputModeChange(mode) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(mode, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = editableText,
                        onValueChange = onTextChange,
                        label = { Text("Recognized / Editable Text") },
                        modifier = Modifier.fillMaxWidth().height(210.dp),
                        shape = RoundedCornerShape(10.dp),
                        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                    )
                }
            }
        }

        item {
            Button(
                onClick = onNextStep,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
            ) {
                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Proceed to Export ->", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun ScanExportPage(
    filename: String,
    onFilenameChange: (String) -> Unit,
    format: String,
    onFormatChange: (String) -> Unit,
    quality: String,
    onQualityChange: (String) -> Unit,
    isExporting: Boolean,
    exportSuccess: String?,
    exportError: String?,
    exportOutputFile: File?,
    primaryColor: Color,
    isDark: Boolean,
    onShowMessage: (String) -> Unit,
    onSaveToStorage: () -> Unit,
    onDone: () -> Unit
) {
    val formats = listOf("PDF", "TXT", "JPG", "PNG")
    val qualities = listOf("High", "Medium", "Compact")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        if (exportSuccess != null || exportError != null) {
            item {
                ToolOutputBanner(
                    successMessage = exportSuccess,
                    errorMessage = exportError,
                    outputFile = exportOutputFile,
                    onShowMessage = onShowMessage
                )
            }
            if (exportSuccess != null) {
                item {
                    OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Text("Start Another Scan", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Output Format (Supported Formats Only)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        formats.forEach { fmt ->
                            val isSelected = format == fmt
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) primaryColor else Color.Transparent)
                                    .border(1.dp, if (isSelected) primaryColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                    .clickable { onFormatChange(fmt) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(fmt, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }

                    Text("Output Quality", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        qualities.forEach { q ->
                            val isSelected = quality == q
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) primaryColor else Color.Transparent)
                                    .border(1.dp, if (isSelected) primaryColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                    .clickable { onQualityChange(q) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(q, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = filename,
                        onValueChange = onFilenameChange,
                        label = { Text("Output File Name") },
                        trailingIcon = { Text(".${format.lowercase()}", fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 10.dp)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                }
            }
        }

        item {
            if (isExporting) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = primaryColor)
                Spacer(modifier = Modifier.height(6.dp))
            }
            Button(
                onClick = onSaveToStorage,
                enabled = !isExporting,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
            ) {
                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isExporting) "Generating ${format}..." else "Save Real $format to Storage", fontWeight = FontWeight.Bold)
            }
        }
    }
}

private suspend fun runMlKitOcr(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
    try {
        val image = InputImage.fromFilePath(context, uri)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    recognizer.close()
                    if (cont.isActive) cont.resume(Result.success(visionText.text))
                }
                .addOnFailureListener { e ->
                    recognizer.close()
                    if (cont.isActive) cont.resume(Result.failure(e))
                }
        }
    } catch (e: Exception) {
        Result.failure(e)
    }
}
