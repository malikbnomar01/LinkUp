package com.example.ui.screens.toolpages

import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.data.local.FileConflictAction
import com.example.data.local.LinkupFolderCategory
import com.example.data.local.LinkupStorageManager
import com.example.ui.components.FileConflictDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.processing.ArchiveExtractResult
import com.example.data.processing.ArchiveInspection
import com.example.data.processing.ImageOutputFormat
import com.example.data.processing.ImageProcessConfig
import com.example.data.processing.ImageProcessResult
import com.example.data.processing.PdfCompressionSummary
import com.example.data.processing.PdfDocumentInfo
import com.example.data.processing.ToolResult
import com.example.ui.components.GlassmorphicLabel
import com.example.ui.components.ToolOutputBanner
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import com.example.util.ShareActionResult
import com.example.util.ShareHelper
import kotlinx.coroutines.launch
import java.io.File

// 1. PDF READER PAGE
@Composable
fun PdfReaderPage(
    pdfFile: FileItem?,
    allPdfs: List<FileItem>,
    onInspectPdf: suspend (FileItem) -> ToolResult<PdfDocumentInfo> = { ToolResult.Error("PDF inspector unavailable") },
    onRenderPage: suspend (FileItem, Int, Int) -> ToolResult<Bitmap> = { _, _, _ -> ToolResult.Error("PDF renderer unavailable") },
    onExtractText: suspend (FileItem, Int) -> ToolResult<String> = { _, _ -> ToolResult.Error("PDF text extractor unavailable") },
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val unifiedShareHandler = com.example.ui.components.LocalUnifiedShareHandler.current
    val realPdfs = remember(allPdfs) {
        allPdfs.filter { !it.isDirectory && it.extension.equals("pdf", ignoreCase = true) }
    }
    var currentPdf by remember(pdfFile, realPdfs) {
        mutableStateOf(
            pdfFile?.takeIf { it.extension.equals("pdf", ignoreCase = true) } ?: realPdfs.firstOrNull()
        )
    }
    var currentPage by remember { mutableIntStateOf(1) }
    var totalPages by remember { mutableIntStateOf(0) }
    var zoomLevel by remember { mutableFloatStateOf(1.0f) }
    var showTextMode by remember { mutableStateOf(false) }

    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var extractedPageText by remember { mutableStateOf("") }
    var pdfInfo by remember { mutableStateOf<PdfDocumentInfo?>(null) }

    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    LaunchedEffect(currentPdf) {
        val target = currentPdf
        renderedBitmap = null
        extractedPageText = ""
        errorMsg = null
        currentPage = 1
        if (target == null) {
            pdfInfo = null
            totalPages = 0
            return@LaunchedEffect
        }
        isLoading = true
        when (val res = onInspectPdf(target)) {
            is ToolResult.Success -> {
                pdfInfo = res.data
                totalPages = res.data.pageCount
            }
            is ToolResult.Error -> {
                pdfInfo = null
                totalPages = 0
                errorMsg = res.message
            }
        }
        isLoading = false
    }

    LaunchedEffect(currentPdf, currentPage, zoomLevel, showTextMode, totalPages) {
        val target = currentPdf ?: return@LaunchedEffect
        if (totalPages <= 0) return@LaunchedEffect
        isLoading = true
        errorMsg = null
        if (showTextMode) {
            when (val res = onExtractText(target, currentPage)) {
                is ToolResult.Success -> extractedPageText = res.data
                is ToolResult.Error -> errorMsg = res.message
            }
        } else {
            val widthPx = (900 * zoomLevel).toInt().coerceIn(540, 2000)
            when (val res = onRenderPage(target, currentPage - 1, widthPx)) {
                is ToolResult.Success -> renderedBitmap = res.data
                is ToolResult.Error -> errorMsg = res.message
            }
        }
        isLoading = false
    }

    ToolPageLayout(
        title = stringResource(R.string.pdf_reader_title),
        subtitle = currentPdf?.name ?: stringResource(R.string.pdf_reader_subtitle_fallback),
        icon = Icons.Default.PictureAsPdf,
        iconBg = Color(0xFFEF4444),
        onBack = onBack,
        actions = {
            currentPdf?.let { pdf ->
                IconButton(onClick = {
                    if (unifiedShareHandler != null) {
                        unifiedShareHandler(listOf(pdf))
                    } else {
                        when (val res = ShareHelper.shareFiles(context, listOf(pdf))) {
                            is ShareActionResult.Launched -> onShowMessage(res.message)
                            is ShareActionResult.Failure -> onShowMessage(res.error)
                        }
                    }
                }) {
                    Icon(Icons.Default.Share, contentDescription = stringResource(R.string.pdf_share_desc), tint = primaryAccent)
                }
            }
        },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassmorphicLabel(
                    text = stringResource(R.string.pdf_page_view),
                    isSelected = !showTextMode,
                    accentColor = primaryAccent,
                    onClick = { showTextMode = false }
                )
                GlassmorphicLabel(
                    text = stringResource(R.string.pdf_extracted_text),
                    isSelected = showTextMode,
                    accentColor = primaryAccent,
                    onClick = { showTextMode = true }
                )
                Spacer(modifier = Modifier.weight(1f))
                if (totalPages > 0) {
                    Text(
                        text = stringResource(R.string.qa_page_of_short_fmt, currentPage, totalPages),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC))
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            currentPdf == null -> {
                                Text(
                                    text = stringResource(R.string.pdf_none_indexed),
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                            isLoading -> {
                                CircularProgressIndicator(color = primaryAccent)
                            }
                            errorMsg != null -> {
                                Text(
                                    text = errorMsg ?: stringResource(R.string.pdf_unable_render),
                                    fontSize = 12.sp,
                                    color = Color(0xFFEF4444),
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                            showTextMode -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(14.dp)
                                ) {
                                    Text(
                                        text = extractedPageText.ifBlank { stringResource(R.string.pdf_no_embedded_text_fmt, currentPage) },
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            renderedBitmap != null -> {
                                renderedBitmap?.let { bmp ->
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = stringResource(R.string.pdf_page_alt_fmt, currentPage),
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().padding(4.dp)
                                    )
                                }
                            }
                            else -> {
                                Text(stringResource(R.string.pdf_select_below), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { zoomLevel = (zoomLevel - 0.25f).coerceAtLeast(0.75f) },
                                enabled = !showTextMode
                            ) {
                                Icon(Icons.Default.ZoomOut, contentDescription = stringResource(R.string.pdf_zoom_out_desc))
                            }
                            Text("${(zoomLevel * 100).toInt()}%", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            IconButton(
                                onClick = { zoomLevel = (zoomLevel + 0.25f).coerceAtMost(2.0f) },
                                enabled = !showTextMode
                            ) {
                                Icon(Icons.Default.ZoomIn, contentDescription = stringResource(R.string.pdf_zoom_in_desc))
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = { if (currentPage > 1) currentPage-- },
                                enabled = currentPage > 1,
                                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(stringResource(R.string.pdf_prev_btn))
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = { if (currentPage < totalPages) currentPage++ },
                                enabled = currentPage < totalPages,
                                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(stringResource(R.string.action_next))
                            }
                        }
                    }
                }
            }

            if (realPdfs.isNotEmpty()) {
                Text(stringResource(R.string.pdf_files_count_fmt, realPdfs.size), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(realPdfs, key = { it.path }) { pdf ->
                        val isSel = pdf.path == currentPdf?.path
                        Card(
                            shape = RoundedCornerShape(10.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSel) primaryAccent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    currentPdf = pdf
                                    currentPage = 1
                                }
                        ) {
                            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(pdf.name, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(pdf.formattedSize, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

// 2. PDF TOOLS PAGE
@Composable
fun PdfToolsPage(
    allPdfs: List<FileItem>,
    onMerge: suspend (List<FileItem>, String) -> ToolResult<PdfDocumentInfo>,
    onSplit: suspend (FileItem, String, String?) -> ToolResult<List<File>>,
    onCompress: suspend (FileItem) -> ToolResult<PdfCompressionSummary>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    initialBrowsePath: String = "",
    quickFolders: List<Pair<String, File>> = emptyList(),
    listDirectoryItems: (suspend (String) -> List<FileItem>)? = null,
    listSubdirectories: suspend (String) -> List<File> = { path ->
        File(path).listFiles()?.filter { it.isDirectory }?.sortedBy { it.name.lowercase() } ?: emptyList()
    },
    onCreateFolder: suspend (String, String) -> Boolean = { parent, name ->
        File(parent, name).mkdirs()
    },
    onMergeToDir: (suspend (List<FileItem>, String, String?) -> ToolResult<PdfDocumentInfo>)? = null,
    onSplitToDir: (suspend (FileItem, String, String?, String?) -> ToolResult<List<File>>)? = null,
    onCompressToDir: (suspend (FileItem, String?) -> ToolResult<PdfCompressionSummary>)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    val realPdfs = remember(allPdfs) {
        allPdfs.filter { !it.isDirectory && (it.extension.equals("pdf", ignoreCase = true) || it.name.endsWith(".pdf", true)) }
    }
    var activeTab by remember { mutableIntStateOf(0) }
    var selectedPdfs by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var outputName by remember { mutableStateOf("Merged_${System.currentTimeMillis() % 10000}.pdf") }
    var splitRange by remember { mutableStateOf("") }
    var destinationDir by remember(quickFolders) {
        mutableStateOf(
            quickFolders.firstOrNull { it.first == "Linkup/Edited" || it.first == "Linkup/Documents" }?.second
                ?: LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.EDITED)
        )
    }
    var showDestPicker by remember { mutableStateOf(false) }
    var isProcessing by remember { mutableStateOf(false) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    val canRunOperation = when (activeTab) {
        0 -> selectedPdfs.size >= 2
        else -> selectedPdfs.size == 1
    }

    if (showDestPicker) {
        com.example.ui.components.FolderPickerDialog(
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
        title = stringResource(R.string.pdf_tools_title),
        subtitle = stringResource(R.string.pdf_tools_subtitle),
        icon = Icons.Default.AutoFixHigh,
        iconBg = Color(0xFFEF4444),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TabRow(
                selectedTabIndex = activeTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = primaryAccent
            ) {
                Tab(selected = activeTab == 0, onClick = { activeTab = 0; errorMsg = null }, text = { Text(stringResource(R.string.pdf_tab_merge)) })
                Tab(selected = activeTab == 1, onClick = { activeTab = 1; errorMsg = null }, text = { Text(stringResource(R.string.pdf_tab_split)) })
                Tab(selected = activeTab == 2, onClick = { activeTab = 2; errorMsg = null }, text = { Text(stringResource(R.string.pdf_tab_compress)) })
            }

            com.example.ui.components.PdfSelectionPanel(
                indexedPdfs = realPdfs,
                selectedPdfs = selectedPdfs,
                onSelectionChanged = { selectedPdfs = it; errorMsg = null },
                initialBrowsePath = initialBrowsePath,
                listDirectoryItems = listDirectoryItems
            )

            com.example.ui.components.PdfDestinationFolderCard(
                destinationDir = destinationDir,
                onChangeFolderClick = { showDestPicker = true }
            )

            if (activeTab != 2) {
                OutlinedTextField(
                    value = outputName,
                    onValueChange = { outputName = it },
                    label = { Text(stringResource(if (activeTab == 0) R.string.pdf_merged_output_label else R.string.pdf_split_output_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }

            if (activeTab == 1) {
                OutlinedTextField(
                    value = splitRange,
                    onValueChange = { splitRange = it },
                    label = { Text(stringResource(R.string.pdf_split_range_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }

            if (selectedPdfs.isNotEmpty() && !canRunOperation) {
                Text(
                    text = stringResource(
                        if (activeTab == 0) R.string.pdf_err_select_two
                        else R.string.pdf_err_select_exact_one
                    ),
                    fontSize = 12.sp,
                    color = Color(0xFFF59E0B),
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (isProcessing) {
                androidx.compose.material3.LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = primaryAccent
                )
            }

            if (successMsg != null || errorMsg != null) {
                ToolOutputBanner(successMsg, errorMsg, outputFile, onShowMessage)
            }

            Button(
                onClick = {
                    val sel = selectedPdfs
                    if (sel.isEmpty()) {
                        errorMsg = context.getString(R.string.pdf_err_select_one)
                        return@Button
                    }
                    if (activeTab == 0 && sel.size < 2) {
                        errorMsg = context.getString(R.string.pdf_err_select_two)
                        return@Button
                    }
                    if (activeTab != 0 && sel.size != 1) {
                        errorMsg = context.getString(R.string.pdf_err_select_exact_one)
                        return@Button
                    }
                    scope.launch {
                        isProcessing = true
                        successMsg = null
                        errorMsg = null
                        outputFile = null
                        val targetDirPath = destinationDir.absolutePath
                        when (activeTab) {
                            0 -> {
                                val res = onMergeToDir?.invoke(sel, outputName, targetDirPath)
                                    ?: onMerge(sel, outputName)
                                when (res) {
                                    is ToolResult.Success -> {
                                        successMsg = res.message
                                        outputFile = res.outputFile ?: res.data.file
                                        onShowMessage(res.message)
                                    }
                                    is ToolResult.Error -> errorMsg = res.message
                                }
                            }
                            1 -> {
                                val res = onSplitToDir?.invoke(sel.first(), outputName, splitRange.takeIf { it.isNotBlank() }, targetDirPath)
                                    ?: onSplit(sel.first(), outputName, splitRange.takeIf { it.isNotBlank() })
                                when (res) {
                                    is ToolResult.Success -> {
                                        successMsg = res.message
                                        outputFile = res.outputFile ?: res.data.firstOrNull()
                                        onShowMessage(res.message)
                                    }
                                    is ToolResult.Error -> errorMsg = res.message
                                }
                            }
                            else -> {
                                val res = onCompressToDir?.invoke(sel.first(), targetDirPath)
                                    ?: onCompress(sel.first())
                                when (res) {
                                    is ToolResult.Success -> {
                                        successMsg = res.message
                                        outputFile = res.outputFile ?: res.data.outputFile
                                        onShowMessage(res.message)
                                    }
                                    is ToolResult.Error -> errorMsg = res.message
                                }
                            }
                        }
                        isProcessing = false
                    }
                },
                enabled = canRunOperation && !isProcessing,
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.pdf_processing), fontWeight = FontWeight.Bold)
                } else {
                    Text(
                        stringResource(
                            when (activeTab) {
                                0 -> R.string.pdf_merge_action
                                1 -> R.string.pdf_split_action
                                else -> R.string.pdf_compress_btn
                            }
                        ),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

// 3. ZIP COMPRESS PAGE
@Composable
fun ZipCompressPage(
    allFiles: List<FileItem>,
    onCompress: suspend (List<FileItem>, String, String?) -> ToolResult<ArchiveInspection>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val regularFiles = remember(allFiles) { allFiles.filter { !it.isDirectory } }
    var archiveName by remember { mutableStateOf("Archive_${System.currentTimeMillis() % 10000}.zip") }
    var password by remember { mutableStateOf("") }
    var enablePassword by remember { mutableStateOf(false) }
    var selectedPaths by remember { mutableStateOf(setOf<String>()) }
    var isProcessing by remember { mutableStateOf(false) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    ToolPageLayout(
        title = stringResource(R.string.zip_compress_title),
        subtitle = stringResource(R.string.zip_compress_subtitle),
        icon = Icons.Default.FolderZip,
        iconBg = Color(0xFFF59E0B),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = archiveName,
                onValueChange = { archiveName = it },
                label = { Text(stringResource(R.string.zip_archive_name_zip_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = enablePassword,
                    onCheckedChange = { enablePassword = it },
                    colors = CheckboxDefaults.colors(checkedColor = primaryAccent)
                )
                Text(stringResource(R.string.zip_protect_aes_label), fontSize = 13.sp)
            }

            if (enablePassword) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.zip_password_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }

            Text(stringResource(R.string.zip_select_files_count_fmt, selectedPaths.size), fontSize = 13.sp, fontWeight = FontWeight.Bold)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(regularFiles, key = { it.path }) { file ->
                    val isChecked = selectedPaths.contains(file.path)
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedPaths = if (isChecked) selectedPaths - file.path else selectedPaths + file.path
                            }
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    selectedPaths = if (checked) selectedPaths + file.path else selectedPaths - file.path
                                },
                                colors = CheckboxDefaults.colors(checkedColor = primaryAccent)
                            )
                            Icon(Icons.Default.Description, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(file.formattedSize, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            if (successMsg != null || errorMsg != null) {
                ToolOutputBanner(successMsg, errorMsg, outputFile, onShowMessage)
            }

            Button(
                onClick = {
                    val sel = regularFiles.filter { selectedPaths.contains(it.path) }
                    if (enablePassword && password.isBlank()) {
                        errorMsg = context.getString(R.string.zip_err_enter_password_or_disable)
                        return@Button
                    }
                    scope.launch {
                        isProcessing = true
                        successMsg = null
                        errorMsg = null
                        outputFile = null
                        when (val res = onCompress(sel, archiveName, if (enablePassword) password else null)) {
                            is ToolResult.Success -> {
                                successMsg = res.message
                                outputFile = res.outputFile ?: res.data.archiveFile
                                onShowMessage(res.message)
                            }
                            is ToolResult.Error -> errorMsg = res.message
                        }
                        isProcessing = false
                    }
                },
                enabled = selectedPaths.isNotEmpty() && !isProcessing,
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.zip_compressing), fontWeight = FontWeight.Bold)
                } else {
                    Text(stringResource(R.string.zip_create_btn), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// 4. ZIP EXTRACT PAGE
@Composable
fun ZipExtractPage(
    archives: List<FileItem>,
    onInspectZip: suspend (FileItem, String?) -> ToolResult<ArchiveInspection> = { _, _ -> ToolResult.Error("Inspector unavailable") },
    onExtract: suspend (FileItem, String?) -> ToolResult<ArchiveExtractResult>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val zipArchives = remember(archives) {
        archives.filter { !it.isDirectory && it.extension.equals("zip", ignoreCase = true) }
    }
    var selectedArchive by remember(zipArchives) { mutableStateOf(zipArchives.firstOrNull()) }
    var passwordInput by remember { mutableStateOf("") }
    var inspection by remember { mutableStateOf<ArchiveInspection?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputDir by remember { mutableStateOf<File?>(null) }

    val scope = rememberCoroutineScope()
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    LaunchedEffect(selectedArchive) {
        val arch = selectedArchive
        inspection = null
        errorMsg = null
        if (arch != null) {
            when (val res = onInspectZip(arch, passwordInput.takeIf { it.isNotBlank() })) {
                is ToolResult.Success -> inspection = res.data
                is ToolResult.Error -> errorMsg = res.message
            }
        }
    }

    ToolPageLayout(
        title = stringResource(R.string.zip_extract_title),
        subtitle = stringResource(R.string.zip_extract_subtitle),
        icon = Icons.Default.FolderOpen,
        iconBg = Color(0xFFF59E0B),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.zip_select_extract_fmt, zipArchives.size), fontSize = 14.sp, fontWeight = FontWeight.Bold)

            if (zipArchives.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.zip_none_indexed), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(zipArchives, key = { it.path }) { arch ->
                        val isSel = arch.path == selectedArchive?.path
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSel) primaryAccent.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedArchive = arch }
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.FolderZip, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(arch.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(arch.formattedSize, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (isSel) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = primaryAccent)
                                }
                            }
                        }
                    }
                }
            }

            selectedArchive?.let { arch ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.zip_target_folder_fmt, File(arch.path).nameWithoutExtension), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        inspection?.let { info ->
                            val sizeStr = StorageDevice.formatBytes(info.totalUncompressedBytes)
                            Text(
                                if (info.isEncrypted) {
                                    stringResource(R.string.zip_entries_info_protected_fmt, info.entryCount, sizeStr)
                                } else {
                                    stringResource(R.string.zip_entries_info_fmt, info.entryCount, sizeStr)
                                },
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (inspection?.isEncrypted == true) {
                            OutlinedTextField(
                                value = passwordInput,
                                onValueChange = { passwordInput = it },
                                label = { Text(stringResource(R.string.zip_archive_password_label)) },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            if (successMsg != null || errorMsg != null) {
                ToolOutputBanner(successMsg, errorMsg, outputDir, onShowMessage)
            }

            Button(
                onClick = {
                    val target = selectedArchive ?: return@Button
                    scope.launch {
                        isProcessing = true
                        successMsg = null
                        errorMsg = null
                        outputDir = null
                        when (val res = onExtract(target, passwordInput.takeIf { it.isNotBlank() })) {
                            is ToolResult.Success -> {
                                successMsg = res.message
                                outputDir = res.outputFile ?: res.data.outputDirectory
                                onShowMessage(res.message)
                            }
                            is ToolResult.Error -> errorMsg = res.message
                        }
                        isProcessing = false
                    }
                },
                enabled = selectedArchive != null && !isProcessing,
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.zip_extracting), fontWeight = FontWeight.Bold)
                } else {
                    Text(stringResource(R.string.zip_extract_now), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// 5. FILE CONVERTER PAGE
@Composable
fun FileConverterPage(
    allFiles: List<FileItem>,
    onConvert: suspend (FileItem, String) -> ToolResult<File>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val regularFiles = remember(allFiles) { allFiles.filter { !it.isDirectory } }
    var selectedFile by remember(regularFiles) { mutableStateOf(regularFiles.firstOrNull()) }
    var targetFormat by remember { mutableStateOf("pdf") }
    var isProcessing by remember { mutableStateOf(false) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    val scope = rememberCoroutineScope()
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    ToolPageLayout(
        title = stringResource(R.string.converter_title),
        subtitle = stringResource(R.string.converter_subtitle),
        icon = Icons.Default.Sync,
        iconBg = Color(0xFF06B6D4),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.converter_step1_fmt, regularFiles.size), fontSize = 13.sp, fontWeight = FontWeight.Bold)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(regularFiles, key = { it.path }) { file ->
                    val isSel = file.path == selectedFile?.path
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSel) primaryAccent.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedFile = file }
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Description, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${file.extension.uppercase()} • ${file.formattedSize}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (isSel) Icon(Icons.Default.Check, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            Text(stringResource(R.string.converter_step2), fontSize = 13.sp, fontWeight = FontWeight.Bold)

            val formats = listOf("pdf", "txt", "png", "jpg", "webp", "zip")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(formats) { fmt ->
                    GlassmorphicLabel(
                        text = fmt.uppercase(),
                        isSelected = targetFormat == fmt,
                        accentColor = primaryAccent,
                        shape = RoundedCornerShape(8.dp),
                        fontSize = 11.sp,
                        horizontalPadding = 12.dp,
                        verticalPadding = 6.dp,
                        onClick = { targetFormat = fmt }
                    )
                }
            }

            selectedFile?.let { sf ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(stringResource(R.string.converter_task_label), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${sf.name}  ➔  ${sf.name.substringBeforeLast(".")}.$targetFormat", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            if (successMsg != null || errorMsg != null) {
                ToolOutputBanner(successMsg, errorMsg, outputFile, onShowMessage)
            }

            Button(
                onClick = {
                    val src = selectedFile ?: return@Button
                    scope.launch {
                        isProcessing = true
                        successMsg = null
                        errorMsg = null
                        outputFile = null
                        when (val res = onConvert(src, targetFormat)) {
                            is ToolResult.Success -> {
                                successMsg = res.message
                                outputFile = res.outputFile ?: res.data
                                onShowMessage(res.message)
                            }
                            is ToolResult.Error -> errorMsg = res.message
                        }
                        isProcessing = false
                    }
                },
                enabled = selectedFile != null && !isProcessing,
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.converter_converting), fontWeight = FontWeight.Bold)
                } else {
                    Text(stringResource(R.string.converter_start_btn), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// 6. IMAGE EDITOR PAGE
@Composable
fun ImageEditorPage(
    allImages: List<FileItem>,
    onSaveImage: suspend (FileItem, ImageProcessConfig, String, FileConflictAction) -> ToolResult<ImageProcessResult>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val realImages = remember(allImages) { allImages.filter { !it.isDirectory } }
    var selectedImage by remember(realImages) { mutableStateOf(realImages.firstOrNull()) }
    var rotation by remember { mutableFloatStateOf(0f) }
    var brightness by remember { mutableFloatStateOf(1.0f) }
    var contrast by remember { mutableFloatStateOf(1.0f) }
    var activeFilter by remember { mutableStateOf("None") }
    var outputFormat by remember { mutableStateOf(ImageOutputFormat.JPEG) }

    var isProcessing by remember { mutableStateOf(false) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }
    var pendingConflictRequest by remember {
        mutableStateOf<Triple<FileItem, ImageProcessConfig, String>?>(null)
    }
    var pendingExistingSize by remember { mutableStateOf(-1L) }

    val scope = rememberCoroutineScope()
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    fun runSaveImage(img: FileItem, cfg: ImageProcessConfig, outBase: String, policy: FileConflictAction) {
        scope.launch {
            isProcessing = true
            successMsg = null
            errorMsg = null
            outputFile = null
            when (val res = onSaveImage(img, cfg, outBase, policy)) {
                is ToolResult.Success -> {
                    successMsg = res.message
                    outputFile = res.outputFile ?: res.data.outputFile
                    onShowMessage(res.message)
                }
                is ToolResult.Error -> errorMsg = res.message
            }
            isProcessing = false
        }
    }

    ToolPageLayout(
        title = stringResource(R.string.img_editor_title),
        subtitle = stringResource(R.string.img_editor_subtitle),
        icon = Icons.Default.Edit,
        iconBg = Color(0xFF10B981),
        onBack = onBack,
        modifier = modifier
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (realImages.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(realImages.take(20), key = { it.path }) { img ->
                            GlassmorphicLabel(
                                text = img.name,
                                isSelected = img.path == selectedImage?.path,
                                accentColor = primaryAccent,
                                onClick = { selectedImage = img }
                            )
                        }
                    }
                }
            }

            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF0F172A))
                        .border(1.dp, primaryAccent.copy(alpha = 0.3f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val img = selectedImage
                    if (img != null) {
                        val model = img.contentUriString ?: File(img.path)
                        AsyncImage(
                            model = model,
                            contentDescription = img.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .rotate(rotation)
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Image, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(48.dp))
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(stringResource(R.string.img_editor_none_indexed), fontSize = 13.sp, color = Color.White)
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
                    Button(
                        onClick = { rotation = (rotation + 90f) % 360f },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.img_editor_rotate_fmt, rotation.toInt()), fontSize = 12.sp)
                    }

                    Button(
                        onClick = {
                            rotation = 0f
                            brightness = 1.0f
                            contrast = 1.0f
                            activeFilter = "None"
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(stringResource(R.string.action_reset), fontSize = 12.sp)
                    }
                }
            }

            item {
                Text(stringResource(R.string.img_editor_filters_label), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "None" to R.string.img_filter_none,
                        "Vivid" to R.string.img_filter_vivid,
                        "Mono" to R.string.img_filter_mono,
                        "Warm" to R.string.img_filter_warm,
                        "Cyber" to R.string.img_filter_cyber
                    ).forEach { (filterKey, labelRes) ->
                        GlassmorphicLabel(
                            text = stringResource(labelRes),
                            isSelected = activeFilter == filterKey,
                            accentColor = primaryAccent,
                            shape = RoundedCornerShape(8.dp),
                            fontSize = 11.sp,
                            horizontalPadding = 10.dp,
                            verticalPadding = 4.dp,
                            onClick = { activeFilter = filterKey }
                        )
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.img_editor_output_label), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    ImageOutputFormat.entries.forEach { fmt ->
                        GlassmorphicLabel(
                            text = fmt.label,
                            isSelected = outputFormat == fmt,
                            accentColor = primaryAccent,
                            onClick = { outputFormat = fmt }
                        )
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(stringResource(R.string.img_editor_brightness_fmt, (brightness * 100).toInt()), fontSize = 12.sp)
                        Slider(
                            value = brightness,
                            onValueChange = { brightness = it },
                            valueRange = 0.5f..1.5f,
                            colors = SliderDefaults.colors(thumbColor = primaryAccent, activeTrackColor = primaryAccent)
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(stringResource(R.string.img_editor_contrast_fmt, (contrast * 100).toInt()), fontSize = 12.sp)
                        Slider(
                            value = contrast,
                            onValueChange = { contrast = it },
                            valueRange = 0.5f..1.5f,
                            colors = SliderDefaults.colors(thumbColor = primaryAccent, activeTrackColor = primaryAccent)
                        )
                    }
                }
            }

            if (successMsg != null || errorMsg != null) {
                item { ToolOutputBanner(successMsg, errorMsg, outputFile, onShowMessage) }
            }

            item {
                Button(
                    onClick = {
                        val img = selectedImage ?: return@Button
                        val cfg = ImageProcessConfig(
                            rotationDegrees = rotation,
                            brightness = brightness,
                            contrast = contrast,
                            filterName = activeFilter,
                            format = outputFormat,
                            quality = 92
                        )
                        val outBase = "Edited_${File(img.path).nameWithoutExtension}"
                        val editedDir = LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.EDITED)
                        val candidateName = LinkupStorageManager.sanitizeFileName(outBase, cfg.format.ext)
                        val existingFile = File(editedDir, candidateName)
                        if (existingFile.exists()) {
                            pendingExistingSize = existingFile.length()
                            pendingConflictRequest = Triple(img, cfg, outBase)
                        } else {
                            runSaveImage(img, cfg, outBase, FileConflictAction.RENAME)
                        }
                    },
                    enabled = selectedImage != null && !isProcessing,
                    colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    if (isProcessing) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.img_editor_processing), fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.img_editor_save_btn), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    pendingConflictRequest?.let { (img, cfg, outBase) ->
        val candidateName = LinkupStorageManager.sanitizeFileName(outBase, cfg.format.ext)
        FileConflictDialog(
            fileName = candidateName,
            targetFolderDisplay = "Linkup/${LinkupFolderCategory.EDITED.folderName}",
            existingFileSizeBytes = pendingExistingSize,
            onResolve = { action, _ ->
                pendingConflictRequest = null
                if (action != FileConflictAction.CANCEL) {
                    runSaveImage(img, cfg, outBase, action)
                }
            }
        )
    }
}

// 7. TEXT EDITOR PAGE
@Composable
fun TextEditorPage(
    fileItem: FileItem?,
    initialContent: String,
    onSave: suspend (FileItem?, String, String, FileConflictAction) -> ToolResult<File>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var fileName by remember(fileItem) { mutableStateOf(fileItem?.name ?: "New_Note.txt") }
    var content by remember(fileItem, initialContent) { mutableStateOf(initialContent) }
    var isSaving by remember { mutableStateOf(false) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var savedFile by remember { mutableStateOf<File?>(null) }
    var pendingConflictFile by remember { mutableStateOf<File?>(null) }

    val scope = rememberCoroutineScope()
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    fun runSave(action: FileConflictAction) {
        scope.launch {
            isSaving = true
            successMsg = null
            errorMsg = null
            when (val res = onSave(fileItem, fileName.trim(), content, action)) {
                is ToolResult.Success -> {
                    successMsg = res.message
                    savedFile = res.outputFile ?: res.data
                    onShowMessage(res.message)
                }
                is ToolResult.Error -> errorMsg = res.message
            }
            isSaving = false
        }
    }

    fun executeSave() {
        val trimmed = fileName.trim()
        if (trimmed.isBlank()) {
            errorMsg = context.getString(R.string.text_editor_err_valid_name)
            return
        }
        val finalName = LinkupStorageManager.sanitizeFileName(
            if (trimmed.contains('.')) trimmed else "$trimmed.txt",
            fallbackExt = "txt"
        )
        val targetCategory = if (fileItem == null) LinkupFolderCategory.CREATED else LinkupFolderCategory.EDITED
        val docsDir = LinkupStorageManager.getSubfolder(context, targetCategory)
        val candidateInLinkup = File(docsDir, finalName)
        if (candidateInLinkup.exists()) {
            pendingConflictFile = candidateInLinkup
        } else {
            runSave(FileConflictAction.RENAME)
        }
    }

    ToolPageLayout(
        title = stringResource(R.string.text_editor_title),
        subtitle = fileName,
        icon = Icons.Default.Edit,
        iconBg = Color(0xFF3B82F6),
        onBack = onBack,
        modifier = modifier,
        actions = {
            IconButton(onClick = { executeSave() }, enabled = !isSaving) {
                Icon(Icons.Default.Save, contentDescription = stringResource(R.string.text_editor_save_desc), tint = primaryAccent)
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = fileName,
                onValueChange = { fileName = it },
                label = { Text(stringResource(R.string.text_editor_filename_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                shape = RoundedCornerShape(12.dp)
            )

            if (successMsg != null || errorMsg != null) {
                ToolOutputBanner(successMsg, errorMsg, savedFile, onShowMessage)
            }

            Button(
                onClick = { executeSave() },
                enabled = !isSaving,
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.text_editor_saving), fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.text_editor_save_doc_btn), fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    pendingConflictFile?.let { existing ->
        FileConflictDialog(
            fileName = existing.name,
            targetFolderDisplay = LinkupStorageManager.formatReadableLocation(context, existing.parentFile ?: existing),
            existingFileSizeBytes = existing.length(),
            onResolve = { action, _ ->
                pendingConflictFile = null
                if (action != FileConflictAction.CANCEL) {
                    runSave(action)
                }
            }
        )
    }
}
