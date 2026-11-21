package com.example.ui.screens.premium

import android.os.Environment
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.processing.ImageMetadataInfo
import com.example.data.processing.ImageOutputFormat
import com.example.data.processing.ImageProcessConfig
import com.example.data.processing.ImageProcessResult
import com.example.data.processing.PdfCompressionSummary
import com.example.data.processing.PdfDocumentInfo
import com.example.data.processing.ToolResult
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.GlassmorphicLabel
import com.example.ui.components.ToolOutputBanner
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun DocumentStudioProPage(
    allFiles: List<FileItem>,
    onMergePdfs: suspend (List<FileItem>, String) -> ToolResult<PdfDocumentInfo>,
    onSplitPdf: suspend (FileItem, String, String?) -> ToolResult<List<File>>,
    onCompressPdf: suspend (FileItem, Float, Int, String?) -> ToolResult<PdfCompressionSummary>,
    onExtractPdfText: suspend (FileItem, Int) -> ToolResult<String>,
    onWatermarkPdf: suspend (FileItem, String, String) -> ToolResult<PdfDocumentInfo>,
    onSaveTextNote: suspend (String, String) -> ToolResult<File>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) }
    val pdfFiles = remember(allFiles) {
        allFiles.filter { !it.isDirectory && it.extension.lowercase() == "pdf" }
    }

    val selectedPdfs = remember { mutableStateListOf<FileItem>() }
    var targetPdf by remember(pdfFiles) { mutableStateOf(pdfFiles.firstOrNull()) }
    var splitRangeInput by remember { mutableStateOf("1-2") }
    var watermarkText by remember { mutableStateOf("CONFIDENTIAL - LINKUP") }
    var compressionQuality by remember { mutableFloatStateOf(0.55f) }
    var pageToExtract by remember { mutableStateOf("1") }
    var extractedText by remember { mutableStateOf("") }

    var isBusy by remember { mutableStateOf(false) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    ToolPageLayout(
        title = "Document Studio Pro",
        icon = Icons.Default.PictureAsPdf,
        iconBg = Color(0xFFEF4444),
        subtitle = "Real PDF merge, split, compress, text extraction & watermark",
        onBack = onBack
    ) {
        Column(modifier = Modifier.fillMaxSize().testTag("document_studio_page")) {
            TabRow(selectedTabIndex = selectedTab, containerColor = Color.Transparent, contentColor = primaryColor) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Merge/Split", fontSize = 11.sp) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Compress", fontSize = 11.sp) })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Extract Text", fontSize = 11.sp) })
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Watermark", fontSize = 11.sp) })
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = primaryColor)
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (successMsg != null || errorMsg != null) {
                ToolOutputBanner(
                    successMessage = successMsg,
                    errorMessage = errorMsg,
                    outputFile = outputFile,
                    onShowMessage = onShowMessage,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            when (selectedTab) {
                0 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        item {
                            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Merge Selected PDFs (${selectedPdfs.size} chosen)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Button(
                                        onClick = {
                                            if (selectedPdfs.size < 2) {
                                                errorMsg = "Select at least 2 PDF files below to merge."
                                                return@Button
                                            }
                                            scope.launch {
                                                isBusy = true; successMsg = null; errorMsg = null
                                                when (val res = onMergePdfs(selectedPdfs.toList(), "Merged_${System.currentTimeMillis() % 10000}.pdf")) {
                                                    is ToolResult.Success -> {
                                                        successMsg = res.message
                                                        outputFile = res.outputFile ?: res.data.file
                                                        selectedPdfs.clear()
                                                    }
                                                    is ToolResult.Error -> errorMsg = res.message
                                                }
                                                isBusy = false
                                            }
                                        },
                                        enabled = !isBusy,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                                    ) {
                                        Text("Merge Selected PDFs")
                                    }
                                }
                            }
                        }

                        item {
                            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Split PDF (${targetPdf?.name ?: "Select below"})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    OutlinedTextField(
                                        value = splitRangeInput,
                                        onValueChange = { splitRangeInput = it },
                                        label = { Text("Page Range (e.g., 1-2 or 1,3)") },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    Button(
                                        onClick = {
                                            val pdf = targetPdf
                                            if (pdf == null) {
                                                errorMsg = "No PDF selected."
                                                return@Button
                                            }
                                            scope.launch {
                                                isBusy = true; successMsg = null; errorMsg = null
                                                val base = File(pdf.path).nameWithoutExtension
                                                when (val res = onSplitPdf(pdf, "${base}_split", splitRangeInput.takeIf { it.isNotBlank() })) {
                                                    is ToolResult.Success -> {
                                                        successMsg = res.message
                                                        outputFile = res.outputFile ?: res.data.firstOrNull()
                                                    }
                                                    is ToolResult.Error -> errorMsg = res.message
                                                }
                                                isBusy = false
                                            }
                                        },
                                        enabled = !isBusy && targetPdf != null,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                                    ) {
                                        Text("Extract / Split Pages")
                                    }
                                }
                            }
                        }

                        item { Text("PDF Files on Device (${pdfFiles.size}):", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        items(pdfFiles, key = { it.path }) { doc ->
                            val isPicked = selectedPdfs.any { it.path == doc.path }
                            Card(
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isPicked || targetPdf?.path == doc.path) primaryColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface
                                ),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    targetPdf = doc
                                    if (isPicked) selectedPdfs.removeAll { it.path == doc.path } else selectedPdfs.add(doc)
                                }
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = isPicked,
                                        onCheckedChange = { c ->
                                            targetPdf = doc
                                            if (c) selectedPdfs.add(doc) else selectedPdfs.removeAll { it.path == doc.path }
                                        }
                                    )
                                    Text(doc.name, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    GlassmorphicBadge(text = doc.formattedSize, badgeColor = primaryColor)
                                }
                            }
                        }
                    }
                }

                1 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(pdfFiles, key = { it.path }) { doc ->
                                    GlassmorphicLabel(
                                        text = doc.name,
                                        isSelected = doc.path == targetPdf?.path,
                                        onClick = { targetPdf = doc }
                                    )
                                }
                            }
                        }
                        item {
                            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Compress: ${targetPdf?.name ?: "No PDF selected"}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("Embedded JPEG Quality: ${(compressionQuality * 100).toInt()}%", fontSize = 12.sp)
                                    Slider(
                                        value = compressionQuality,
                                        onValueChange = { compressionQuality = it },
                                        valueRange = 0.25f..0.95f,
                                        colors = SliderDefaults.colors(thumbColor = primaryColor, activeTrackColor = primaryColor)
                                    )
                                    Button(
                                        onClick = {
                                            val pdf = targetPdf ?: return@Button
                                            scope.launch {
                                                isBusy = true; successMsg = null; errorMsg = null
                                                when (val res = onCompressPdf(pdf, compressionQuality, 1280, null)) {
                                                    is ToolResult.Success -> {
                                                        successMsg = res.message
                                                        outputFile = res.outputFile ?: res.data.outputFile
                                                    }
                                                    is ToolResult.Error -> errorMsg = res.message
                                                }
                                                isBusy = false
                                            }
                                        },
                                        enabled = !isBusy && targetPdf != null,
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                                    ) {
                                        Text("Compress Real PDF")
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(pdfFiles, key = { it.path }) { doc ->
                                    GlassmorphicLabel(
                                        text = doc.name,
                                        isSelected = doc.path == targetPdf?.path,
                                        onClick = { targetPdf = doc }
                                    )
                                }
                            }
                        }
                        item {
                            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Extract Real PDF Text (${targetPdf?.name ?: "None"})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedTextField(
                                            value = pageToExtract,
                                            onValueChange = { pageToExtract = it.filter { ch -> ch.isDigit() } },
                                            label = { Text("Page #") },
                                            singleLine = true,
                                            modifier = Modifier.width(100.dp)
                                        )
                                        Button(
                                            onClick = {
                                                val pdf = targetPdf ?: return@Button
                                                val pageNum = pageToExtract.toIntOrNull()?.coerceAtLeast(1) ?: 1
                                                scope.launch {
                                                    isBusy = true; errorMsg = null
                                                    when (val res = onExtractPdfText(pdf, pageNum)) {
                                                        is ToolResult.Success -> {
                                                            extractedText = res.data
                                                            successMsg = "Extracted text from page $pageNum (${res.data.length} chars)"
                                                        }
                                                        is ToolResult.Error -> errorMsg = res.message
                                                    }
                                                    isBusy = false
                                                }
                                            },
                                            enabled = !isBusy && targetPdf != null,
                                            modifier = Modifier.weight(1f).height(48.dp)
                                        ) {
                                            Text("Extract Page Text")
                                        }
                                    }

                                    OutlinedTextField(
                                        value = extractedText,
                                        onValueChange = { extractedText = it },
                                        modifier = Modifier.fillMaxWidth().height(180.dp),
                                        placeholder = { Text("Select a PDF and tap Extract Page Text...") },
                                        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                    )

                                    Button(
                                        onClick = {
                                            if (extractedText.isBlank()) {
                                                errorMsg = "Nothing to export."
                                                return@Button
                                            }
                                            scope.launch {
                                                isBusy = true; successMsg = null; errorMsg = null
                                                val name = "${File(targetPdf?.path ?: "Extracted").nameWithoutExtension}_text.txt"
                                                when (val res = onSaveTextNote(name, extractedText)) {
                                                    is ToolResult.Success -> {
                                                        successMsg = res.message
                                                        outputFile = res.outputFile ?: res.data
                                                    }
                                                    is ToolResult.Error -> errorMsg = res.message
                                                }
                                                isBusy = false
                                            }
                                        },
                                        enabled = !isBusy && extractedText.isNotBlank(),
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                                    ) {
                                        Icon(Icons.Default.Save, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Save Extracted Text (.txt)")
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(pdfFiles, key = { it.path }) { doc ->
                                    GlassmorphicLabel(
                                        text = doc.name,
                                        isSelected = doc.path == targetPdf?.path,
                                        onClick = { targetPdf = doc }
                                    )
                                }
                            }
                        }
                        item {
                            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Watermark PDF (${targetPdf?.name ?: "None"})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    OutlinedTextField(
                                        value = watermarkText,
                                        onValueChange = { watermarkText = it },
                                        label = { Text("Watermark Overlay Text") },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    Button(
                                        onClick = {
                                            val pdf = targetPdf ?: return@Button
                                            scope.launch {
                                                isBusy = true; successMsg = null; errorMsg = null
                                                val outName = "${File(pdf.path).nameWithoutExtension}_watermarked.pdf"
                                                when (val res = onWatermarkPdf(pdf, watermarkText, outName)) {
                                                    is ToolResult.Success -> {
                                                        successMsg = res.message
                                                        outputFile = res.outputFile ?: res.data.file
                                                    }
                                                    is ToolResult.Error -> errorMsg = res.message
                                                }
                                                isBusy = false
                                            }
                                        },
                                        enabled = !isBusy && targetPdf != null && watermarkText.isNotBlank(),
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                                    ) {
                                        Text("Apply Watermark & Save PDF")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SmartPhotoStudioPage(
    allImages: List<FileItem>,
    onInspectImage: suspend (FileItem) -> ToolResult<ImageMetadataInfo>,
    onSaveImage: suspend (FileItem, ImageProcessConfig, String) -> ToolResult<ImageProcessResult>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    var selectedImage by remember(allImages) { mutableStateOf(allImages.firstOrNull()) }
    var imageMeta by remember { mutableStateOf<ImageMetadataInfo?>(null) }
    var rotationAngle by remember { mutableIntStateOf(0) }
    var outputFormat by remember { mutableStateOf(ImageOutputFormat.WEBP) }
    var scalePercent by remember { mutableIntStateOf(100) }
    var qualityPercent by remember { mutableFloatStateOf(88f) }

    var isBusy by remember { mutableStateOf(false) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(selectedImage) {
        val img = selectedImage
        if (img != null) {
            when (val res = onInspectImage(img)) {
                is ToolResult.Success -> imageMeta = res.data
                is ToolResult.Error -> imageMeta = null
            }
        } else {
            imageMeta = null
        }
    }

    ToolPageLayout(
        title = "Smart Photo Studio",
        icon = Icons.Default.Image,
        iconBg = Color(0xFF0284C7),
        subtitle = "Real EXIF inspection, resize, rotate & WEBP/JPEG/PNG conversion",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("smart_photo_studio_page"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (successMsg != null || errorMsg != null) {
                item {
                    ToolOutputBanner(
                        successMessage = successMsg,
                        errorMessage = errorMsg,
                        outputFile = outputFile,
                        onShowMessage = onShowMessage
                    )
                }
            }

            item {
                Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isDark) Color(0xFF0F2644) else Color(0xFFE2E8F0)),
                            contentAlignment = Alignment.Center
                        ) {
                            val imgFile = selectedImage?.let { File(it.path) }?.takeIf { it.exists() }
                            if (imgFile != null) {
                                AsyncImage(
                                    model = imgFile,
                                    contentDescription = selectedImage?.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().graphicsLayer { rotationZ = rotationAngle.toFloat() }
                                )
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = primaryColor, modifier = Modifier.size(44.dp))
                                    Text("No accessible image selected", fontSize = 12.sp)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { rotationAngle = (rotationAngle + 90) % 360 },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Rotate (${rotationAngle}°)", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    scalePercent = when (scalePercent) {
                                        100 -> 75
                                        75 -> 50
                                        else -> 100
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Scale: $scalePercent%", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Real Image & EXIF Metadata", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = primaryColor)
                        val meta = imageMeta
                        if (meta == null) {
                            Text("Select an accessible image file to inspect metadata.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Text("• Resolution: ${meta.width} × ${meta.height} px", fontSize = 11.sp)
                            Text("• Camera / Source: ${meta.cameraModel}", fontSize = 11.sp)
                            Text("• Date Taken: ${meta.dateTaken}", fontSize = 11.sp)
                            Text("• Size & MIME: ${meta.formattedSize} • ${meta.mimeType}", fontSize = 11.sp)
                        }
                    }
                }
            }

            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Output Format & Quality (${qualityPercent.toInt()}%)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Slider(
                            value = qualityPercent,
                            onValueChange = { qualityPercent = it },
                            valueRange = 25f..100f
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ImageOutputFormat.entries.forEach { fmt ->
                                OutlinedButton(
                                    onClick = { outputFormat = fmt },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = if (outputFormat == fmt) ButtonDefaults.outlinedButtonColors(containerColor = primaryColor.copy(alpha = 0.15f)) else ButtonDefaults.outlinedButtonColors()
                                ) {
                                    Text(fmt.label, fontSize = 11.sp, fontWeight = if (outputFormat == fmt) FontWeight.Bold else FontWeight.Normal)
                                }
                            }
                        }

                        Button(
                            onClick = {
                                val img = selectedImage ?: return@Button
                                scope.launch {
                                    isBusy = true; successMsg = null; errorMsg = null
                                    val base = File(img.path).nameWithoutExtension
                                    val config = ImageProcessConfig(
                                        scalePercent = scalePercent,
                                        rotationDegrees = rotationAngle.toFloat(),
                                        format = outputFormat,
                                        quality = qualityPercent.toInt()
                                    )
                                    when (val res = onSaveImage(img, config, "${base}_studio.${outputFormat.ext}")) {
                                        is ToolResult.Success -> {
                                            successMsg = res.message
                                            outputFile = res.outputFile ?: res.data.outputFile
                                            onShowMessage(res.message)
                                        }
                                        is ToolResult.Error -> {
                                            errorMsg = res.message
                                            onShowMessage(res.message)
                                        }
                                    }
                                    isBusy = false
                                }
                            },
                            enabled = !isBusy && selectedImage != null,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isBusy) "Processing..." else "Save Processed Image", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item {
                Text("Device Photos (${allImages.size}):", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    items(allImages.take(20), key = { it.path }) { img ->
                        GlassmorphicLabel(
                            text = img.name,
                            isSelected = img.path == selectedImage?.path,
                            onClick = { selectedImage = img }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MediaConversionStudioPage(
    allFiles: List<FileItem>,
    onConvertFile: suspend (FileItem, String) -> ToolResult<File>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val convertibleFiles = remember(allFiles) {
        allFiles.filter { !it.isDirectory }
    }
    var selectedFile by remember(convertibleFiles) {
        mutableStateOf(
            convertibleFiles.firstOrNull {
                it.category == FileCategory.IMAGES || it.extension.lowercase() in listOf("pdf", "txt", "md")
            } ?: convertibleFiles.firstOrNull()
        )
    }

    val formatOptions = remember(selectedFile) {
        val ext = selectedFile?.extension?.lowercase().orEmpty()
        when {
            selectedFile?.category == FileCategory.IMAGES || ext in listOf("jpg", "jpeg", "png", "webp", "bmp") ->
                listOf("PNG", "JPEG", "WEBP", "PDF")
            ext == "pdf" -> listOf("TXT", "ZIP")
            ext in listOf("txt", "md", "csv", "log", "json") -> listOf("PDF", "ZIP")
            else -> listOf("ZIP")
        }
    }

    var targetFormat by remember(formatOptions) { mutableStateOf(formatOptions.first()) }
    var isConverting by remember { mutableStateOf(false) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    ToolPageLayout(
        title = "Format Conversion Studio",
        icon = Icons.Default.Sync,
        iconBg = Color(0xFF0D9488),
        subtitle = "Convert real images (PNG/JPG/WEBP/PDF), extract PDF text & archive to ZIP",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("media_converter_page"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (successMsg != null || errorMsg != null) {
                item {
                    ToolOutputBanner(
                        successMessage = successMsg,
                        errorMessage = errorMsg,
                        outputFile = outputFile,
                        onShowMessage = onShowMessage
                    )
                }
            }

            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Source File", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = primaryColor)
                        Text(selectedFile?.name ?: "No accessible file selected", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        selectedFile?.let {
                            Text("${it.formattedSize} • ${it.path}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                            items(convertibleFiles.take(20), key = { it.path }) { f ->
                                GlassmorphicLabel(
                                    text = f.name,
                                    isSelected = f.path == selectedFile?.path,
                                    onClick = { selectedFile = f; successMsg = null; errorMsg = null }
                                )
                            }
                        }
                    }
                }
            }

            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Supported Target Formats", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            formatOptions.forEach { fmt ->
                                OutlinedButton(
                                    onClick = { targetFormat = fmt },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = if (targetFormat == fmt) ButtonDefaults.outlinedButtonColors(containerColor = primaryColor.copy(alpha = 0.15f)) else ButtonDefaults.outlinedButtonColors()
                                ) {
                                    Text(fmt, fontSize = 11.sp, fontWeight = if (targetFormat == fmt) FontWeight.Bold else FontWeight.Normal)
                                }
                            }
                        }
                    }
                }
            }

            item {
                if (isConverting) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = primaryColor)
                    Spacer(modifier = Modifier.height(6.dp))
                }
                Button(
                    onClick = {
                        val sf = selectedFile ?: return@Button
                        scope.launch {
                            isConverting = true; successMsg = null; errorMsg = null
                            when (val res = onConvertFile(sf, targetFormat)) {
                                is ToolResult.Success -> {
                                    successMsg = res.message
                                    outputFile = res.outputFile ?: res.data
                                    onShowMessage(res.message)
                                }
                                is ToolResult.Error -> {
                                    errorMsg = res.message
                                    onShowMessage(res.message)
                                }
                            }
                            isConverting = false
                        }
                    },
                    enabled = !isConverting && selectedFile != null,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                ) {
                    Icon(Icons.Default.Sync, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isConverting) "Converting..." else "Convert to $targetFormat", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun DualPaneExplorerPage(
    onTransferBetweenPanes: suspend (FileItem, String, Boolean) -> ToolResult<Int>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val storageRoot = remember { Environment.getExternalStorageDirectory() }
    val initialA = remember {
        File(storageRoot, Environment.DIRECTORY_DOCUMENTS).takeIf { it.exists() } ?: storageRoot
    }
    val initialB = remember {
        File(storageRoot, Environment.DIRECTORY_DOWNLOADS).takeIf { it.exists() } ?: storageRoot
    }

    var activePane by remember { mutableIntStateOf(0) }
    var paneADir by remember { mutableStateOf(initialA) }
    var paneBDir by remember { mutableStateOf(initialB) }
    var selectedFileInA by remember { mutableStateOf<FileItem?>(null) }
    var selectedFileInB by remember { mutableStateOf<FileItem?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }

    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun listDirItems(dir: File): List<FileItem> {
        return dir.listFiles()
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            ?.map { f ->
                FileItem(
                    id = f.absolutePath,
                    name = f.name,
                    path = f.absolutePath,
                    sizeBytes = if (f.isDirectory) 0L else f.length(),
                    modifiedTime = f.lastModified(),
                    isDirectory = f.isDirectory,
                    parentDirectory = dir.absolutePath,
                    extension = f.extension.lowercase()
                )
            }.orEmpty()
    }

    val filesInPaneA = remember(paneADir, refreshTick) { listDirItems(paneADir) }
    val filesInPaneB = remember(paneBDir, refreshTick) { listDirItems(paneBDir) }

    ToolPageLayout(
        title = "Dual-Pane Explorer",
        icon = Icons.Default.ViewColumn,
        iconBg = Color(0xFF2563EB),
        subtitle = "Browse two live directories side-by-side & copy or move files",
        onBack = onBack
    ) {
        Column(modifier = Modifier.fillMaxSize().testTag("dual_pane_explorer_page")) {
            TabRow(selectedTabIndex = activePane, containerColor = Color.Transparent, contentColor = primaryColor) {
                Tab(selected = activePane == 0, onClick = { activePane = 0 }, text = { Text("A: ${paneADir.name}", fontSize = 12.sp, maxLines = 1) })
                Tab(selected = activePane == 1, onClick = { activePane = 1 }, text = { Text("B: ${paneBDir.name}", fontSize = 12.sp, maxLines = 1) })
            }

            Spacer(modifier = Modifier.height(8.dp))

            val currentDir = if (activePane == 0) paneADir else paneBDir
            val otherDir = if (activePane == 0) paneBDir else paneADir
            val selectedFile = if (activePane == 0) selectedFileInA else selectedFileInB
            val activeList = if (activePane == 0) filesInPaneA else filesInPaneB

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(
                        onClick = {
                            val parent = currentDir.parentFile
                            if (parent != null && parent.canRead()) {
                                if (activePane == 0) { paneADir = parent; selectedFileInA = null }
                                else { paneBDir = parent; selectedFileInB = null }
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Up Folder")
                    }
                    Text(currentDir.absolutePath, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (successMsg != null || errorMsg != null) {
                ToolOutputBanner(
                    successMessage = successMsg,
                    errorMessage = errorMsg,
                    outputFile = null,
                    onShowMessage = onShowMessage,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val cf = selectedFile ?: return@Button
                        scope.launch {
                            when (val res = onTransferBetweenPanes(cf, otherDir.absolutePath, false)) {
                                is ToolResult.Success -> {
                                    successMsg = res.message; errorMsg = null; refreshTick++
                                }
                                is ToolResult.Error -> {
                                    errorMsg = res.message; successMsg = null
                                }
                            }
                        }
                    },
                    enabled = selectedFile != null,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Copy -> ${otherDir.name}", fontSize = 11.sp, maxLines = 1)
                }

                OutlinedButton(
                    onClick = {
                        val cf = selectedFile ?: return@OutlinedButton
                        scope.launch {
                            when (val res = onTransferBetweenPanes(cf, otherDir.absolutePath, true)) {
                                is ToolResult.Success -> {
                                    successMsg = res.message; errorMsg = null
                                    if (activePane == 0) selectedFileInA = null else selectedFileInB = null
                                    refreshTick++
                                }
                                is ToolResult.Error -> {
                                    errorMsg = res.message; successMsg = null
                                }
                            }
                        }
                    },
                    enabled = selectedFile != null,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.DriveFileMove, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Move -> ${otherDir.name}", fontSize = 11.sp, maxLines = 1)
                }
            }

            if (activeList.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Directory is empty or unreadable (grant storage permission).", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(activeList, key = { it.path }) { item ->
                        val isSelected = selectedFile?.path == item.path
                        Card(
                            shape = RoundedCornerShape(10.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) primaryColor.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface
                            ),
                            modifier = Modifier.fillMaxWidth().clickable {
                                if (item.isDirectory) {
                                    val sub = File(item.path)
                                    if (sub.canRead()) {
                                        if (activePane == 0) { paneADir = sub; selectedFileInA = null }
                                        else { paneBDir = sub; selectedFileInB = null }
                                    }
                                } else {
                                    if (activePane == 0) selectedFileInA = item else selectedFileInB = item
                                }
                            }
                        ) {
                            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (item.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                                    contentDescription = null,
                                    tint = if (item.isDirectory) Color(0xFFF59E0B) else primaryColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(item.name, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (!item.isDirectory) {
                                    Text(StorageDevice.formatBytes(item.sizeBytes), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
