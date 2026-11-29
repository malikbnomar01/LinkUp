package com.example.ui.screens.premium.tools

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
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.processing.ToolResult
import com.example.share.util.ShareSoundManager
import com.example.ui.components.ToolOutputBanner
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import com.example.util.ShareActionResult
import com.example.util.ShareHelper
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ConversionRecord(
    val id: String,
    val sourceName: String,
    val targetName: String,
    val sourceFormat: String,
    val targetFormat: String,
    val timestamp: String,
    val outputSize: String,
    val destinationFolder: String,
    val outputFile: File
)

@Composable
fun PremiumConverterScreen(
    allFiles: List<FileItem>,
    onConvertFile: suspend (FileItem, String, String) -> ToolResult<File> = { _, _, _ ->
        ToolResult.Error("Converter service unavailable")
    },
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val brandBlue = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val cardBorder = if (isDark) Color(0xFF1E3A8A) else Color(0xFFE2E8F0)
    val cardBg = if (isDark) Color(0xFF071426).copy(alpha = 0.92f) else Color.White

    val regularFiles = remember(allFiles) { allFiles.filter { !it.isDirectory } }
    var selectedFile by remember { mutableStateOf(regularFiles.firstOrNull()) }
    var selectedTargetFormat by remember { mutableStateOf("pdf") }
    var destinationFolder by remember { mutableStateOf("Auto (By File Type)") }

    var showFolderBrowserDialog by remember { mutableStateOf(false) }
    var showDestinationChooserDialog by remember { mutableStateOf(false) }

    var isRunning by remember { mutableStateOf(false) }
    var lastSuccessMsg by remember { mutableStateOf<String?>(null) }
    var lastErrorMsg by remember { mutableStateOf<String?>(null) }
    var lastOutputFile by remember { mutableStateOf<File?>(null) }

    val history = remember { mutableStateListOf<ConversionRecord>() }

    // Formats strictly supported by FileManagerRepository.convertFileDetailed
    val supportedTargets = remember(selectedFile) {
        val ext = selectedFile?.extension?.lowercase() ?: ""
        when (ext) {
            "jpg", "jpeg", "png", "webp", "bmp" -> listOf("png", "jpg", "webp", "pdf", "zip")
            "mp4", "mkv", "mov", "3gp", "webm" -> listOf("m4a", "zip")
            "pdf" -> listOf("txt", "zip")
            "txt", "md", "json", "csv", "log", "xml", "html", "htm" -> listOf("pdf", "html", "md", "txt", "zip")
            else -> listOf("zip")
        }
    }

    if (selectedTargetFormat !in supportedTargets && supportedTargets.isNotEmpty()) {
        selectedTargetFormat = supportedTargets.first()
    }

    ToolPageLayout(
        title = "Advanced File Converter",
        icon = Icons.Default.Sync,
        iconBg = Color(0xFF2563EB),
        subtitle = "On-device format conversion for images, PDFs, text documents, video audio & ZIP",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("simplified_converter_screen"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // 1. Source File
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = Brush.linearGradient(listOf(cardBorder, cardBorder.copy(alpha = 0.5f)))
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "1. Source File",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = brandBlue
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(brandBlue.copy(alpha = 0.12f))
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        showFolderBrowserDialog = true
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = brandBlue, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Browse Files", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = brandBlue)
                            }
                        }

                        if (selectedFile != null) {
                            val file = selectedFile!!
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isDark) Color(0xFF0F2038) else Color(0xFFF1F5F9))
                                    .border(1.dp, brandBlue.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(brandBlue),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(getCategoryIcon(file.category), contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = file.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) Color.White else Color(0xFF0F172A),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${file.extension.uppercase().ifBlank { "FILE" }} • ${file.formattedSize}",
                                        fontSize = 11.sp,
                                        color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
                                    )
                                }

                                IconButton(
                                    onClick = { showFolderBrowserDialog = true },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Sync, contentDescription = "Change File", tint = brandBlue, modifier = Modifier.size(18.dp))
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isDark) Color(0xFF0F2038) else Color(0xFFF8FAFC))
                                    .border(1.dp, cardBorder, RoundedCornerShape(12.dp))
                                    .clickable { showFolderBrowserDialog = true }
                                    .padding(20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = brandBlue, modifier = Modifier.size(32.dp))
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text("Select a file to convert", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = brandBlue)
                                    Text("Tap to browse indexed device storage", fontSize = 11.sp, color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B))
                                }
                            }
                        }

                        if (regularFiles.isNotEmpty()) {
                            Text(
                                text = "Quick-select file:",
                                fontSize = 11.sp,
                                color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
                            )

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(regularFiles.take(10)) { f ->
                                    val isChosen = selectedFile?.path == f.path
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isChosen) brandBlue else cardBorder.copy(alpha = 0.4f))
                                            .clickable {
                                                ShareSoundManager.playClick()
                                                selectedFile = f
                                                lastSuccessMsg = null
                                                lastErrorMsg = null
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = f.name,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isChosen) Color.White else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Output Type & Destination
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = Brush.linearGradient(listOf(cardBorder, cardBorder.copy(alpha = 0.5f)))
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "2. Choose Supported Output Format",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = brandBlue
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            supportedTargets.forEach { fmt ->
                                val selected = selectedTargetFormat == fmt
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) brandBlue else brandBlue.copy(alpha = 0.1f))
                                        .border(1.dp, if (selected) brandBlue else Color.Transparent, RoundedCornerShape(10.dp))
                                        .clickable {
                                            ShareSoundManager.playClick()
                                            selectedTargetFormat = fmt
                                        }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = fmt.uppercase(),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) Color.White else brandBlue
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(cardBorder.copy(alpha = 0.5f))
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("3. Output Folder", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = brandBlue)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Folder, contentDescription = null, tint = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B), modifier = Modifier.size(13.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = destinationFolder,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (isDark) Color.White else Color(0xFF0F172A)
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(cardBorder.copy(alpha = 0.4f))
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        showDestinationChooserDialog = true
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("Change", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = brandBlue)
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, contentDescription = null, tint = brandBlue, modifier = Modifier.size(9.dp))
                            }
                        }

                        if (isRunning) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = brandBlue, strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Converting to ${selectedTargetFormat.uppercase()}...", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Button(
                                onClick = {
                                    val src = selectedFile
                                    if (src == null) {
                                        lastErrorMsg = "Please select a source file first."
                                        onShowMessage("Please select a file to convert")
                                        return@Button
                                    }
                                    isRunning = true
                                    lastSuccessMsg = null
                                    lastErrorMsg = null
                                    scope.launch {
                                        val res = onConvertFile(src, selectedTargetFormat, destinationFolder)
                                        isRunning = false
                                        when (res) {
                                            is ToolResult.Success -> {
                                                val outFile = res.data
                                                lastOutputFile = outFile
                                                lastSuccessMsg = res.message
                                                val timeLabel = SimpleDateFormat("hh:mm a", Locale.US).format(Date())
                                                history.add(
                                                    0,
                                                    ConversionRecord(
                                                        id = System.currentTimeMillis().toString(),
                                                        sourceName = src.name,
                                                        targetName = outFile.name,
                                                        sourceFormat = src.extension.uppercase().ifBlank { "FILE" },
                                                        targetFormat = selectedTargetFormat.uppercase(),
                                                        timestamp = timeLabel,
                                                        outputSize = StorageDevice.formatBytes(outFile.length()),
                                                        destinationFolder = outFile.parentFile?.name ?: destinationFolder,
                                                        outputFile = outFile
                                                    )
                                                )
                                                ShareSoundManager.playTransferSuccess()
                                                onShowMessage(res.message)
                                            }
                                            is ToolResult.Error -> {
                                                lastOutputFile = null
                                                lastErrorMsg = res.message
                                                onShowMessage(res.message)
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("convert_file_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = brandBlue)
                            ) {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Convert File Now", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }

                        ToolOutputBanner(
                            successMessage = lastSuccessMsg,
                            errorMessage = lastErrorMsg,
                            outputFile = lastOutputFile,
                            onShowMessage = onShowMessage
                        )
                    }
                }
            }

            // 3. Session Converted Files List
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Converted Output Files",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) Color.White else Color(0xFF0F172A)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(brandBlue.copy(alpha = 0.15f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("${history.size}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = brandBlue)
                        }
                    }

                    if (history.isNotEmpty()) {
                        TextButton(onClick = { history.clear() }) {
                            Text("Clear List", fontSize = 11.sp, color = Color(0xFFEF4444))
                        }
                    }
                }
            }

            if (history.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No conversions run yet in this session.",
                            fontSize = 12.sp,
                            color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
                        )
                    }
                }
            } else {
                items(history, key = { it.id }) { rec ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = cardBg),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = Brush.linearGradient(listOf(cardBorder, cardBorder.copy(alpha = 0.5f)))
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rec.targetName,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) Color.White else Color(0xFF0F172A),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "From: ${rec.sourceName} • ${rec.timestamp}",
                                        fontSize = 11.sp,
                                        color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(brandBlue.copy(alpha = 0.15f))
                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "${rec.sourceFormat} → ${rec.targetFormat}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = brandBlue
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = rec.outputFile.absolutePath,
                                    fontSize = 10.sp,
                                    color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = rec.outputSize,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF10B981)
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = {
                                    when (val r = ShareHelper.openFileExternal(context, rec.outputFile)) {
                                        is ShareActionResult.Launched -> onShowMessage(r.message)
                                        is ShareActionResult.Failure -> onShowMessage(r.error)
                                    }
                                }) {
                                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Open", fontSize = 11.sp, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                                }
                                TextButton(onClick = {
                                    when (val r = ShareHelper.shareRawFiles(context, listOf(rec.outputFile))) {
                                        is ShareActionResult.Launched -> onShowMessage(r.message)
                                        is ShareActionResult.Failure -> onShowMessage(r.error)
                                    }
                                }) {
                                    Icon(Icons.Default.Share, contentDescription = null, tint = brandBlue, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Share", fontSize = 11.sp, color = brandBlue, fontWeight = FontWeight.Bold)
                                }
                                IconButton(
                                    onClick = { history.remove(rec) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove from list", tint = Color(0xFF64748B), modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFolderBrowserDialog) {
        val folderCategories = listOf(
            "All Files" to regularFiles,
            "Documents" to regularFiles.filter { it.category == FileCategory.DOCUMENTS || it.category == FileCategory.PDF },
            "Images" to regularFiles.filter { it.category == FileCategory.IMAGES },
            "Videos" to regularFiles.filter { it.category == FileCategory.VIDEOS },
            "Downloads" to regularFiles.filter { it.path.contains("download", ignoreCase = true) || it.category == FileCategory.DOWNLOADS }
        )
        var selectedCategoryTab by remember { mutableStateOf("All Files") }
        val filtered = folderCategories.firstOrNull { it.first == selectedCategoryTab }?.second.orEmpty()

        Dialog(onDismissRequest = { showFolderBrowserDialog = false }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isDark) Color(0xFF071426) else Color.White,
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = Brush.linearGradient(listOf(cardBorder, brandBlue.copy(alpha = 0.5f)))
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("folder_browser_dialog")
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, tint = brandBlue, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Select Source File", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (isDark) Color.White else Color(0xFF0F172A))
                        }
                        IconButton(onClick = { showFolderBrowserDialog = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(folderCategories) { cat ->
                            val isSel = cat.first == selectedCategoryTab
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSel) brandBlue else cardBorder.copy(alpha = 0.3f))
                                    .clickable { selectedCategoryTab = cat.first }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(cat.first, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    LazyColumn(
                        modifier = Modifier.height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (filtered.isEmpty()) {
                            item {
                                Text("No files found in this category.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp))
                            }
                        } else {
                            items(filtered) { file ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isDark) Color(0xFF0F2038) else Color(0xFFF8FAFC))
                                        .border(1.dp, cardBorder, RoundedCornerShape(10.dp))
                                        .clickable {
                                            ShareSoundManager.playClick()
                                            selectedFile = file
                                            showFolderBrowserDialog = false
                                        }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(getCategoryIcon(file.category), contentDescription = null, tint = brandBlue, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(file.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${file.extension.uppercase()} • ${file.formattedSize}", fontSize = 10.sp, color = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDestinationChooserDialog) {
        val standardFolders = listOf(
            "Auto (By File Type)",
            "Linkup/Documents",
            "Linkup/Images",
            "Linkup/Music",
            "Linkup/Archives",
            "Linkup/Downloads"
        )

        Dialog(onDismissRequest = { showDestinationChooserDialog = false }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isDark) Color(0xFF071426) else Color.White,
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = Brush.linearGradient(listOf(cardBorder, brandBlue.copy(alpha = 0.5f)))
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("destination_chooser_dialog")
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Choose Output Folder", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (isDark) Color.White else Color(0xFF0F172A))
                        IconButton(onClick = { showDestinationChooserDialog = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    LazyColumn(
                        modifier = Modifier.height(210.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(standardFolders) { folder ->
                            val isSel = destinationFolder == folder
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSel) brandBlue.copy(alpha = 0.15f) else if (isDark) Color(0xFF0F2038) else Color(0xFFF8FAFC))
                                    .border(1.dp, if (isSel) brandBlue else cardBorder, RoundedCornerShape(10.dp))
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        destinationFolder = folder
                                        showDestinationChooserDialog = false
                                    }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Folder, contentDescription = null, tint = if (isSel) brandBlue else Color(0xFF64748B), modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = folder,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSel) brandBlue else if (isDark) Color.White else Color(0xFF0F172A),
                                    modifier = Modifier.weight(1f)
                                )
                                if (isSel) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = brandBlue, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun getCategoryIcon(category: FileCategory): androidx.compose.ui.graphics.vector.ImageVector {
    return when (category) {
        FileCategory.IMAGES -> Icons.Default.Image
        FileCategory.VIDEOS -> Icons.Default.Movie
        FileCategory.AUDIO -> Icons.Default.MusicNote
        FileCategory.DOCUMENTS, FileCategory.PDF -> Icons.Default.PictureAsPdf
        else -> Icons.Default.Description
    }
}
