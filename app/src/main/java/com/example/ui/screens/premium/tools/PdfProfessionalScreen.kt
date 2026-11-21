package com.example.ui.screens.premium.tools

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FileItem
import com.example.data.processing.PdfCompressionSummary
import com.example.data.processing.PdfDocumentInfo
import com.example.data.processing.ToolResult
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.ToolOutputBanner
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import kotlinx.coroutines.launch
import java.io.File

enum class PdfAction {
    MERGE,
    SPLIT,
    COMPRESS,
    ROTATE,
    WATERMARK
}

@Composable
fun PdfProfessionalScreen(
    allFiles: List<FileItem>,
    onInspectPdf: suspend (FileItem) -> ToolResult<PdfDocumentInfo>,
    onMergePdfs: suspend (List<FileItem>, String) -> ToolResult<PdfDocumentInfo>,
    onSplitPdf: suspend (FileItem, String, String?) -> ToolResult<List<File>>,
    onCompressPdf: suspend (FileItem, Float, Int, String?) -> ToolResult<PdfCompressionSummary>,
    onRotatePdf: suspend (FileItem, Int, String?, String) -> ToolResult<PdfDocumentInfo>,
    onWatermarkPdf: suspend (FileItem, String, String) -> ToolResult<PdfDocumentInfo>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val pdfFiles = remember(allFiles) {
        allFiles.filter { !it.isDirectory && (it.extension.lowercase() == "pdf" || it.name.endsWith(".pdf", ignoreCase = true)) }
    }

    var selectedPdf by remember(pdfFiles) { mutableStateOf(pdfFiles.firstOrNull()) }
    val selectedMergePaths = remember { mutableStateListOf<String>() }
    var inspectedInfo by remember { mutableStateOf<PdfDocumentInfo?>(null) }

    var activeAction by remember { mutableStateOf(PdfAction.MERGE) }
    var outputName by remember { mutableStateOf("Merged_${System.currentTimeMillis() % 10000}.pdf") }
    var pageRangeInput by remember { mutableStateOf("1") }
    var compressionQualityPct by remember { mutableFloatStateOf(55f) }
    var rotationDegrees by remember { mutableIntStateOf(90) }
    var watermarkText by remember { mutableStateOf("CONFIDENTIAL") }

    var isProcessing by remember { mutableStateOf(false) }
    var resultSuccess by remember { mutableStateOf<String?>(null) }
    var resultError by remember { mutableStateOf<String?>(null) }
    var resultOutputFile by remember { mutableStateOf<File?>(null) }
    val sessionHistory = remember { mutableStateListOf<String>() }

    LaunchedEffect(selectedPdf) {
        val target = selectedPdf
        if (target == null) {
            inspectedInfo = null
        } else {
            inspectedInfo = when (val res = onInspectPdf(target)) {
                is ToolResult.Success -> res.data
                is ToolResult.Error -> null
            }
        }
    }

    ToolPageLayout(
        title = "PDF Professional Toolkit",
        icon = Icons.Default.PictureAsPdf,
        iconBg = Color(0xFFEF4444),
        subtitle = "Real PDF merge, page range extract/split, image compression, rotate & watermark",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("pdf_professional_screen"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (activeAction == PdfAction.MERGE) "1. Select 2+ PDFs to Merge" else "1. Select Target PDF",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryColor
                            )
                            GlassmorphicBadge(text = "${pdfFiles.size} PDFs", badgeColor = primaryColor)
                        }

                        if (selectedPdf != null && activeAction != PdfAction.MERGE) {
                            val pdf = selectedPdf!!
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(primaryColor.copy(alpha = 0.12f))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(26.dp))
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pdf.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val pageLabel = inspectedInfo?.let { "${it.pageCount} page(s)" } ?: "Inspecting pages..."
                                    Text("$pageLabel • ${pdf.formattedSize}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }

                        if (pdfFiles.isEmpty()) {
                            Text("No PDF files indexed on device.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            LazyColumn(modifier = Modifier.height(140.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                items(pdfFiles, key = { it.path }) { p ->
                                    val isCur = if (activeAction == PdfAction.MERGE) {
                                        selectedMergePaths.contains(p.path)
                                    } else {
                                        selectedPdf?.path == p.path
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isCur) primaryColor.copy(alpha = 0.15f) else Color.Transparent)
                                            .clickable {
                                                if (activeAction == PdfAction.MERGE) {
                                                    if (isCur) selectedMergePaths.remove(p.path) else selectedMergePaths.add(p.path)
                                                } else {
                                                    selectedPdf = p
                                                }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (activeAction == PdfAction.MERGE) {
                                            Checkbox(
                                                checked = isCur,
                                                onCheckedChange = { chk ->
                                                    if (chk) selectedMergePaths.add(p.path) else selectedMergePaths.remove(p.path)
                                                },
                                                colors = CheckboxDefaults.colors(checkedColor = primaryColor)
                                            )
                                        }
                                        Text(p.name, fontSize = 12.sp, fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(p.formattedSize, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("2. PDF Operation", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)

                        val actions = listOf(
                            PdfAction.MERGE to "Merge",
                            PdfAction.SPLIT to "Split / Extract",
                            PdfAction.COMPRESS to "Compress",
                            PdfAction.ROTATE to "Rotate",
                            PdfAction.WATERMARK to "Watermark"
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            actions.take(3).forEach { (act, title) ->
                                val sel = activeAction == act
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (sel) primaryColor else primaryColor.copy(alpha = 0.1f))
                                        .clickable { activeAction = act }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else primaryColor)
                                }
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            actions.drop(3).forEach { (act, title) ->
                                val sel = activeAction == act
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (sel) primaryColor else primaryColor.copy(alpha = 0.1f))
                                        .clickable { activeAction = act }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else primaryColor)
                                }
                            }
                        }

                        when (activeAction) {
                            PdfAction.MERGE -> {
                                OutlinedTextField(
                                    value = outputName,
                                    onValueChange = { outputName = it },
                                    label = { Text("Merged Output Filename") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text("Selected for merge: ${selectedMergePaths.size} PDF(s)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            PdfAction.SPLIT -> {
                                OutlinedTextField(
                                    value = pageRangeInput,
                                    onValueChange = { pageRangeInput = it },
                                    label = { Text("Page Ranges (e.g. 1-3, 5) or blank for all pages") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = outputName,
                                    onValueChange = { outputName = it },
                                    label = { Text("Output Filename Base") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            PdfAction.COMPRESS -> {
                                Column {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("Embedded Image JPEG Quality", fontSize = 11.sp)
                                        Text("${compressionQualityPct.toInt()}%", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                                    }
                                    Slider(
                                        value = compressionQualityPct,
                                        onValueChange = { compressionQualityPct = it },
                                        valueRange = 20f..90f,
                                        colors = SliderDefaults.colors(thumbColor = primaryColor, activeTrackColor = primaryColor)
                                    )
                                }
                            }
                            PdfAction.ROTATE -> {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(90, 180, 270).forEach { deg ->
                                        val sel = rotationDegrees == deg
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (sel) primaryColor else primaryColor.copy(alpha = 0.1f))
                                                .clickable { rotationDegrees = deg }
                                                .padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("${deg}°", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else primaryColor)
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = outputName,
                                    onValueChange = { outputName = it },
                                    label = { Text("Rotated Output Filename") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            PdfAction.WATERMARK -> {
                                OutlinedTextField(
                                    value = watermarkText,
                                    onValueChange = { watermarkText = it },
                                    label = { Text("Diagonal Watermark Text") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = outputName,
                                    onValueChange = { outputName = it },
                                    label = { Text("Watermarked Output Filename") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (isProcessing) {
                            Text("Running PDFBox processor...", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = primaryColor)
                        } else {
                            Button(
                                onClick = {
                                    resultSuccess = null
                                    resultError = null
                                    resultOutputFile = null
                                    scope.launch {
                                        isProcessing = true
                                        when (activeAction) {
                                            PdfAction.MERGE -> {
                                                val chosen = pdfFiles.filter { selectedMergePaths.contains(it.path) }
                                                if (chosen.size < 2) {
                                                    resultError = "Select at least 2 PDF files to merge."
                                                    isProcessing = false
                                                    return@launch
                                                }
                                                when (val res = onMergePdfs(chosen, outputName.ifBlank { "Merged_${System.currentTimeMillis() % 10000}.pdf" })) {
                                                    is ToolResult.Success -> {
                                                        resultSuccess = res.message
                                                        resultOutputFile = res.outputFile
                                                        sessionHistory.add(0, res.message)
                                                        onShowMessage(res.message)
                                                    }
                                                    is ToolResult.Error -> {
                                                        resultError = res.message
                                                        onShowMessage(res.message)
                                                    }
                                                }
                                            }
                                            PdfAction.SPLIT -> {
                                                val pdf = selectedPdf
                                                if (pdf == null) {
                                                    resultError = "Select a target PDF."
                                                    isProcessing = false
                                                    return@launch
                                                }
                                                val outBase = outputName.ifBlank { "${File(pdf.path).nameWithoutExtension}_split" }
                                                when (val res = onSplitPdf(pdf, outBase, pageRangeInput.takeIf { it.isNotBlank() })) {
                                                    is ToolResult.Success -> {
                                                        resultSuccess = res.message
                                                        resultOutputFile = res.outputFile
                                                        sessionHistory.add(0, res.message)
                                                        onShowMessage(res.message)
                                                    }
                                                    is ToolResult.Error -> {
                                                        resultError = res.message
                                                        onShowMessage(res.message)
                                                    }
                                                }
                                            }
                                            PdfAction.COMPRESS -> {
                                                val pdf = selectedPdf
                                                if (pdf == null) {
                                                    resultError = "Select a target PDF."
                                                    isProcessing = false
                                                    return@launch
                                                }
                                                when (val res = onCompressPdf(pdf, compressionQualityPct / 100f, 1280, null)) {
                                                    is ToolResult.Success -> {
                                                        resultSuccess = res.message
                                                        resultOutputFile = res.outputFile
                                                        sessionHistory.add(0, res.message)
                                                        onShowMessage(res.message)
                                                    }
                                                    is ToolResult.Error -> {
                                                        resultError = res.message
                                                        onShowMessage(res.message)
                                                    }
                                                }
                                            }
                                            PdfAction.ROTATE -> {
                                                val pdf = selectedPdf
                                                if (pdf == null) {
                                                    resultError = "Select a target PDF."
                                                    isProcessing = false
                                                    return@launch
                                                }
                                                val out = outputName.ifBlank { "${File(pdf.path).nameWithoutExtension}_rot${rotationDegrees}.pdf" }
                                                when (val res = onRotatePdf(pdf, rotationDegrees, null, out)) {
                                                    is ToolResult.Success -> {
                                                        resultSuccess = res.message
                                                        resultOutputFile = res.outputFile
                                                        sessionHistory.add(0, res.message)
                                                        onShowMessage(res.message)
                                                    }
                                                    is ToolResult.Error -> {
                                                        resultError = res.message
                                                        onShowMessage(res.message)
                                                    }
                                                }
                                            }
                                            PdfAction.WATERMARK -> {
                                                val pdf = selectedPdf
                                                if (pdf == null) {
                                                    resultError = "Select a target PDF."
                                                    isProcessing = false
                                                    return@launch
                                                }
                                                val out = outputName.ifBlank { "${File(pdf.path).nameWithoutExtension}_watermarked.pdf" }
                                                when (val res = onWatermarkPdf(pdf, watermarkText, out)) {
                                                    is ToolResult.Success -> {
                                                        resultSuccess = res.message
                                                        resultOutputFile = res.outputFile
                                                        sessionHistory.add(0, res.message)
                                                        onShowMessage(res.message)
                                                    }
                                                    is ToolResult.Error -> {
                                                        resultError = res.message
                                                        onShowMessage(res.message)
                                                    }
                                                }
                                            }
                                        }
                                        isProcessing = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("execute_pdf_action_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Run ${activeAction.name} Operation", fontWeight = FontWeight.Bold)
                            }
                        }

                        ToolOutputBanner(
                            successMessage = resultSuccess,
                            errorMessage = resultError,
                            outputFile = resultOutputFile,
                            onShowMessage = onShowMessage
                        )
                    }
                }
            }

            if (sessionHistory.isNotEmpty()) {
                item {
                    Text("Completed Operations (${sessionHistory.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                items(sessionHistory) { op ->
                    Card(shape = RoundedCornerShape(10.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.6f else 0.85f)), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(op, fontSize = 11.sp, modifier = Modifier.weight(1f))
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}
