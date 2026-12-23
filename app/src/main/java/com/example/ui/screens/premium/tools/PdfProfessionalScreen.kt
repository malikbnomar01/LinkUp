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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.LinkupFolderCategory
import com.example.data.local.LinkupStorageManager
import com.example.data.model.FileItem
import com.example.data.processing.PdfCompressionSummary
import com.example.data.processing.PdfDocumentInfo
import com.example.data.processing.ToolResult
import com.example.ui.components.FolderPickerDialog
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.PdfDestinationFolderCard
import com.example.ui.components.PdfSelectionPanel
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
    WATERMARK,
    INSPECT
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
    onShowMessage: (String) -> Unit = {},
    initialBrowsePath: String = "",
    quickFolders: List<Pair<String, File>> = emptyList(),
    listDirectoryItems: (suspend (String) -> List<FileItem>)? = null,
    listSubdirectories: suspend (String) -> List<File> = { path ->
        File(path).listFiles()?.filter { it.isDirectory }?.sortedBy { it.name.lowercase() } ?: emptyList()
    },
    onCreateFolder: suspend (String, String) -> Boolean = { parent, name ->
        File(parent, name).mkdirs()
    },
    onMergePdfsToDir: (suspend (List<FileItem>, String, String?) -> ToolResult<PdfDocumentInfo>)? = null,
    onSplitPdfToDir: (suspend (FileItem, String, String?, String?) -> ToolResult<List<File>>)? = null,
    onCompressPdfToDir: (suspend (FileItem, Float, Int, String?, String?) -> ToolResult<PdfCompressionSummary>)? = null,
    onRotatePdfToDir: (suspend (FileItem, Int, String?, String, String?) -> ToolResult<PdfDocumentInfo>)? = null,
    onWatermarkPdfToDir: (suspend (FileItem, String, String, String?) -> ToolResult<PdfDocumentInfo>)? = null
) {
    val context = LocalContext.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val pdfFiles = remember(allFiles) {
        allFiles.filter { !it.isDirectory && (it.extension.lowercase() == "pdf" || it.name.endsWith(".pdf", ignoreCase = true)) }
    }

    var selectedPdfs by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var inspectedInfo by remember { mutableStateOf<PdfDocumentInfo?>(null) }

    var activeAction by remember { mutableStateOf(PdfAction.MERGE) }
    var outputName by remember { mutableStateOf("Merged_${System.currentTimeMillis() % 10000}.pdf") }
    var pageRangeInput by remember { mutableStateOf("1") }
    var compressionQualityPct by remember { mutableFloatStateOf(55f) }
    var rotationDegrees by remember { mutableIntStateOf(90) }
    var watermarkText by remember { mutableStateOf("CONFIDENTIAL") }

    var destinationDir by remember(quickFolders) {
        mutableStateOf(
            quickFolders.firstOrNull { it.first == "Linkup/Edited" || it.first == "Linkup/Documents" }?.second
                ?: LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.EDITED)
        )
    }
    var showDestPicker by remember { mutableStateOf(false) }

    var isProcessing by remember { mutableStateOf(false) }
    var resultSuccess by remember { mutableStateOf<String?>(null) }
    var resultError by remember { mutableStateOf<String?>(null) }
    var resultOutputFile by remember { mutableStateOf<File?>(null) }
    val sessionHistory = remember { mutableStateListOf<String>() }

    LaunchedEffect(selectedPdfs) {
        val target = selectedPdfs.singleOrNull()
        if (target == null) {
            inspectedInfo = null
        } else {
            inspectedInfo = when (val res = onInspectPdf(target)) {
                is ToolResult.Success -> res.data
                is ToolResult.Error -> null
            }
        }
    }

    val isActionEnabled = when (activeAction) {
        PdfAction.MERGE -> selectedPdfs.size >= 2
        else -> selectedPdfs.size == 1
    }

    if (showDestPicker) {
        FolderPickerDialog(
            title = stringResource(R.string.pdf_choose_output_folder_title),
            initialDir = destinationDir,
            quickFolders = quickFolders,
            listSubdirectories = listSubdirectories,
            onCreateFolder = onCreateFolder,
            onConfirm = { picked ->
                destinationDir = picked
                showDestPicker = false
            },
            onDismiss = { showDestPicker = false }
        )
    }

    ToolPageLayout(
        title = "PDF Professional Toolkit",
        icon = Icons.Default.PictureAsPdf,
        iconBg = Color(0xFFEF4444),
        subtitle = "Real PDF merge, split, compress, rotate, watermark & inspection",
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "1. Select PDF Documents",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryColor
                            )
                            GlassmorphicBadge(text = "${selectedPdfs.size} selected", badgeColor = primaryColor)
                        }

                        PdfSelectionPanel(
                            indexedPdfs = pdfFiles,
                            selectedPdfs = selectedPdfs,
                            onSelectionChanged = {
                                selectedPdfs = it
                                resultError = null
                            },
                            initialBrowsePath = initialBrowsePath,
                            listDirectoryItems = listDirectoryItems
                        )

                        val info = inspectedInfo
                        if (selectedPdfs.size == 1 && info != null) {
                            val pdf = selectedPdfs.first()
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
                                    Text(
                                        "${info.pageCount} page(s) • ${pdf.formattedSize}" +
                                            if (!info.author.isNullOrBlank()) " • ${info.author}" else "",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        PdfDestinationFolderCard(
                            destinationDir = destinationDir,
                            onChangeFolderClick = { showDestPicker = true }
                        )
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
                            PdfAction.WATERMARK to "Watermark",
                            PdfAction.INSPECT to "Inspect"
                        )

                        actions.chunked(3).forEach { rowActions ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowActions.forEach { (act, title) ->
                                    val sel = activeAction == act
                                    val eligible = if (act == PdfAction.MERGE) selectedPdfs.size >= 2 else selectedPdfs.size == 1
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                when {
                                                    sel -> primaryColor
                                                    eligible -> primaryColor.copy(alpha = 0.14f)
                                                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                                }
                                            )
                                            .clickable { activeAction = act }
                                            .padding(vertical = 10.dp)
                                            .testTag("pdf_op_tab_${act.name.lowercase()}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = title,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = when {
                                                sel -> Color.White
                                                eligible -> primaryColor
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (!isActionEnabled && selectedPdfs.isNotEmpty()) {
                            Text(
                                text = stringResource(
                                    if (activeAction == PdfAction.MERGE) R.string.pdf_err_select_two
                                    else R.string.pdf_err_select_exact_one
                                ),
                                fontSize = 12.sp,
                                color = Color(0xFFF59E0B),
                                fontWeight = FontWeight.SemiBold
                            )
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
                            PdfAction.INSPECT -> {
                                inspectedInfo?.let { info ->
                                    Text(
                                        text = "Pages: ${info.pageCount} • Title: ${info.title ?: selectedPdfs.firstOrNull()?.name.orEmpty()} • Encrypted: ${if (info.isEncrypted) "Yes" else "No"}",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                } ?: Text(
                                    text = "Select 1 PDF to inspect metadata & page count.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                        val destPath = destinationDir.absolutePath
                                        when (activeAction) {
                                            PdfAction.MERGE -> {
                                                if (selectedPdfs.size < 2) {
                                                    resultError = "Select at least 2 PDF files to merge."
                                                    isProcessing = false
                                                    return@launch
                                                }
                                                val name = outputName.ifBlank { "Merged_${System.currentTimeMillis() % 10000}.pdf" }
                                                val res = onMergePdfsToDir?.invoke(selectedPdfs, name, destPath)
                                                    ?: onMergePdfs(selectedPdfs, name)
                                                when (res) {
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
                                                val pdf = selectedPdfs.singleOrNull()
                                                if (pdf == null) {
                                                    resultError = "Select exactly 1 PDF."
                                                    isProcessing = false
                                                    return@launch
                                                }
                                                val outBase = outputName.ifBlank { "${File(pdf.path).nameWithoutExtension}_split" }
                                                val range = pageRangeInput.takeIf { it.isNotBlank() }
                                                val res = onSplitPdfToDir?.invoke(pdf, outBase, range, destPath)
                                                    ?: onSplitPdf(pdf, outBase, range)
                                                when (res) {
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
                                                val pdf = selectedPdfs.singleOrNull()
                                                if (pdf == null) {
                                                    resultError = "Select exactly 1 PDF."
                                                    isProcessing = false
                                                    return@launch
                                                }
                                                val res = onCompressPdfToDir?.invoke(pdf, compressionQualityPct / 100f, 1280, null, destPath)
                                                    ?: onCompressPdf(pdf, compressionQualityPct / 100f, 1280, null)
                                                when (res) {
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
                                                val pdf = selectedPdfs.singleOrNull()
                                                if (pdf == null) {
                                                    resultError = "Select exactly 1 PDF."
                                                    isProcessing = false
                                                    return@launch
                                                }
                                                val out = outputName.ifBlank { "${File(pdf.path).nameWithoutExtension}_rot${rotationDegrees}.pdf" }
                                                val res = onRotatePdfToDir?.invoke(pdf, rotationDegrees, null, out, destPath)
                                                    ?: onRotatePdf(pdf, rotationDegrees, null, out)
                                                when (res) {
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
                                                val pdf = selectedPdfs.singleOrNull()
                                                if (pdf == null) {
                                                    resultError = "Select exactly 1 PDF."
                                                    isProcessing = false
                                                    return@launch
                                                }
                                                val out = outputName.ifBlank { "${File(pdf.path).nameWithoutExtension}_watermarked.pdf" }
                                                val res = onWatermarkPdfToDir?.invoke(pdf, watermarkText, out, destPath)
                                                    ?: onWatermarkPdf(pdf, watermarkText, out)
                                                when (res) {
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
                                            PdfAction.INSPECT -> {
                                                val pdf = selectedPdfs.singleOrNull()
                                                if (pdf == null) {
                                                    resultError = "Select exactly 1 PDF."
                                                } else {
                                                    when (val res = onInspectPdf(pdf)) {
                                                        is ToolResult.Success -> {
                                                            inspectedInfo = res.data
                                                            val msg = "Verified ${res.data.pageCount} page(s) in ${pdf.name}"
                                                            resultSuccess = msg
                                                            resultOutputFile = File(pdf.path)
                                                            sessionHistory.add(0, msg)
                                                        }
                                                        is ToolResult.Error -> resultError = res.message
                                                    }
                                                }
                                            }
                                        }
                                        isProcessing = false
                                    }
                                },
                                enabled = isActionEnabled,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("execute_pdf_action_button"),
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
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.6f else 0.85f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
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
