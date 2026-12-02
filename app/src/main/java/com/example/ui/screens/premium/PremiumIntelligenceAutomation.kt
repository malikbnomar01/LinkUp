package com.example.ui.screens.premium

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Shield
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
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.processing.DeveloperFileInspection
import com.example.data.processing.FileUtilityEngine
import com.example.data.processing.SmartFileInsight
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
fun AiFileAssistantPage(
    allFiles: List<FileItem>,
    onAskAi: suspend (String, FileItem?) -> SmartFileInsight,
    onApplyOrganization: suspend (List<FileItem>) -> ToolResult<Int>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    var userPrompt by remember { mutableStateOf("") }
    var attachedFile by remember { mutableStateOf<FileItem?>(null) }
    var isThinking by remember { mutableStateOf(false) }
    var lastInsight by remember { mutableStateOf<SmartFileInsight?>(null) }
    val chatMessages = remember {
        mutableStateListOf(
            "assistant" to "Ask me about your ${allFiles.size} indexed files: largest files, PDF text summaries, category stats, or folder organization."
        )
    }

    ToolPageLayout(
        title = "Smart File Assistant",
        icon = Icons.Default.AutoAwesome,
        iconBg = Color(0xFFF59E0B),
        subtitle = "On-device file index query, PDF text inspection & category organizer",
        onBack = onBack
    ) {
        Column(modifier = Modifier.fillMaxSize().testTag("ai_file_assistant_page")) {
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = if (isDark) Color(0xFF0F2644) else Color(0xFFE0F2FE)),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            ) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("On-Device Engine: Queries your actual indexed files and PDF text locally.", fontSize = 11.sp)
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                items(listOf("Show largest files", "Summarize PDF", "Find recent documents", "Storage summary")) { suggestion ->
                    GlassmorphicLabel(text = suggestion, onClick = { userPrompt = suggestion })
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(chatMessages) { (sender, text) ->
                    val isUser = sender == "user"
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isUser) primaryColor else MaterialTheme.colorScheme.surface
                            ),
                            modifier = Modifier.fillMaxWidth(0.88f)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (isUser) Icons.Default.Person else Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = if (isUser) Color.White else Color(0xFFF59E0B),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isUser) "You" else "Assistant", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (isUser) Color.White else primaryColor)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(text, fontSize = 12.sp, color = if (isUser) Color.White else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }

                lastInsight?.matchedFiles?.takeIf { it.isNotEmpty() }?.let { matches ->
                    item {
                        Button(
                            onClick = {
                                scope.launch {
                                    when (val res = onApplyOrganization(matches)) {
                                        is ToolResult.Success -> {
                                            chatMessages.add("assistant" to res.message)
                                            onShowMessage(res.message)
                                        }
                                        is ToolResult.Error -> {
                                            chatMessages.add("assistant" to res.message)
                                            onShowMessage(res.message)
                                        }
                                    }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                        ) {
                            Text("Organize ${matches.size} Matched File(s) by Category", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (isThinking) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = primaryColor)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Analyzing indexed storage...", fontSize = 11.sp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = userPrompt,
                    onValueChange = { userPrompt = it },
                    placeholder = { Text("Ask about your files or storage...") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        if (userPrompt.isNotBlank() && !isThinking) {
                            val prompt = userPrompt.trim()
                            chatMessages.add("user" to prompt)
                            userPrompt = ""
                            isThinking = true
                            scope.launch {
                                val insight = onAskAi(prompt, attachedFile)
                                lastInsight = insight
                                val reply = buildString {
                                    appendLine(insight.summary)
                                    insight.details.forEach { appendLine("• $it") }
                                }
                                chatMessages.add("assistant" to reply.trim())
                                isThinking = false
                            }
                        }
                    },
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(primaryColor)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White)
                }
            }
        }
    }
}

@Composable
fun StorageIntelligencePage(
    devices: List<StorageDevice>,
    allFiles: List<FileItem>,
    categorySizes: Map<FileCategory, Long>,
    onExportReport: suspend (String, String, Boolean) -> ToolResult<File>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val primaryDevice = devices.firstOrNull()
    val totalBytes = primaryDevice?.totalBytes ?: 0L
    val usedBytes = primaryDevice?.usedBytes ?: 0L
    val freeBytes = primaryDevice?.freeBytes ?: 0L
    val usedRatio = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val indexedSum = categorySizes.values.sum().coerceAtLeast(1L)

    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    ToolPageLayout(
        title = "Storage Intelligence",
        icon = Icons.Default.PieChart,
        iconBg = Color(0xFF0284C7),
        subtitle = "Real storage capacity & category breakdown report",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("storage_intelligence_page"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (successMsg != null || errorMsg != null) {
                item {
                    ToolOutputBanner(successMsg, errorMsg, outputFile, onShowMessage)
                }
            }

            item {
                Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(primaryDevice?.volumeLabel?.ifBlank { primaryDevice.source.displayName } ?: "Internal Storage", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            GlassmorphicBadge(
                                text = "${StorageDevice.formatBytes(usedBytes)} / ${StorageDevice.formatBytes(totalBytes)}",
                                badgeColor = primaryColor
                            )
                        }
                        LinearProgressIndicator(progress = { usedRatio }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), color = primaryColor)
                        Text("${StorageDevice.formatBytes(freeBytes)} available • ${allFiles.count { !it.isDirectory }} files indexed", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Indexed Category Usage", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = primaryColor)
                        FileCategory.entries.forEach { cat ->
                            val bytes = categorySizes[cat] ?: 0L
                            val ratio = (bytes.toFloat() / indexedSum.toFloat()).coerceIn(0f, 1f)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(cat.displayName, fontSize = 12.sp)
                                    Text(StorageDevice.formatBytes(bytes), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth().height(4.dp), color = primaryColor)
                            }
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        scope.launch {
                            val report = buildString {
                                appendLine("LinkUp Storage Intelligence Report")
                                appendLine("Primary Volume: ${primaryDevice?.volumeLabel?.ifBlank { primaryDevice.source.displayName } ?: "Internal"} (${primaryDevice?.mountPath ?: ""})")
                                appendLine("Capacity: ${StorageDevice.formatBytes(totalBytes)}, Used: ${StorageDevice.formatBytes(usedBytes)}, Free: ${StorageDevice.formatBytes(freeBytes)}")
                                appendLine("Indexed Files: ${allFiles.count { !it.isDirectory }}, Folders: ${allFiles.count { it.isDirectory }}")
                                appendLine("\nCategory Breakdown:")
                                FileCategory.entries.forEach { cat ->
                                    appendLine("- ${cat.displayName}: ${StorageDevice.formatBytes(categorySizes[cat] ?: 0L)}")
                                }
                            }
                            when (val res = onExportReport("Storage_Report_${System.currentTimeMillis() % 10000}.pdf", report, true)) {
                                is ToolResult.Success -> {
                                    successMsg = res.message
                                    errorMsg = null
                                    outputFile = res.outputFile ?: res.data
                                    onShowMessage(res.message)
                                }
                                is ToolResult.Error -> {
                                    errorMsg = res.message
                                    successMsg = null
                                    onShowMessage(res.message)
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                ) {
                    Icon(Icons.Default.Description, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export Real Storage Report (PDF)", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun AutomationCenterPage(
    allFiles: List<FileItem>,
    onOrganizeDownloads: suspend (List<FileItem>) -> ToolResult<Int>,
    onCleanEmptyFolders: () -> Unit,
    onCleanJunkCache: () -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val downloadsCandidates = remember(allFiles) {
        allFiles.filter { !it.isDirectory && it.path.contains("/Download", ignoreCase = true) }
    }
    var statusText by remember { mutableStateOf<String?>(null) }

    ToolPageLayout(
        title = "Automation Center",
        icon = Icons.Default.DriveFileMove,
        iconBg = Color(0xFF10B981),
        subtitle = "Execute real storage cleanup & organization tasks",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("automation_center_page"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            statusText?.let { msg ->
                item {
                    ToolOutputBanner(successMessage = msg, errorMessage = null, outputFile = null, onShowMessage = onShowMessage)
                }
            }

            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Organize Downloads Folder (${downloadsCandidates.size} files)", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("Moves PDFs/Docs to Documents, Photos to Pictures, Videos to Movies, and Audio to Music.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(
                            onClick = {
                                scope.launch {
                                    when (val res = onOrganizeDownloads(downloadsCandidates)) {
                                        is ToolResult.Success -> { statusText = res.message; onShowMessage(res.message) }
                                        is ToolResult.Error -> { statusText = res.message; onShowMessage(res.message) }
                                    }
                                }
                            },
                            enabled = downloadsCandidates.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) {
                            Text("Run Downloads Organizer Now", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Clean Empty Folders", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("Scans accessible storage and removes empty directories.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(
                            onClick = {
                                onCleanEmptyFolders()
                                statusText = "Executed empty folder cleanup"
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Run Empty Folder Cleanup", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Purge App & Temp Cache", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("Clears temporary cache files inside LinkUp cache directories.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(
                            onClick = {
                                onCleanJunkCache()
                                statusText = "App temporary cache purged"
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Clean App Cache Now", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DeveloperToolsPage(
    allFiles: List<FileItem>,
    onInspectDeveloperFile: suspend (FileItem) -> ToolResult<DeveloperFileInspection>,
    onExportReport: suspend (String, String, Boolean) -> ToolResult<File>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()
    val utilityEngine = remember { FileUtilityEngine() }

    val regularFiles = remember(allFiles) { allFiles.filter { !it.isDirectory } }
    var selectedFile by remember(regularFiles) { mutableStateOf(regularFiles.firstOrNull()) }
    var inspection by remember { mutableStateOf<DeveloperFileInspection?>(null) }
    var inspectError by remember { mutableStateOf<String?>(null) }

    var selectedTab by remember { mutableIntStateOf(0) }
    var jsonInput by remember { mutableStateOf("{\n  \"app\": \"LinkUp\",\n  \"status\": \"ok\"\n}") }
    var jsonStatus by remember { mutableStateOf<String?>(null) }
    var exportSuccess by remember { mutableStateOf<String?>(null) }
    var exportError by remember { mutableStateOf<String?>(null) }
    var exportFile by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(selectedFile) {
        val target = selectedFile ?: return@LaunchedEffect
        when (val res = onInspectDeveloperFile(target)) {
            is ToolResult.Success -> { inspection = res.data; inspectError = null }
            is ToolResult.Error -> { inspection = null; inspectError = res.message }
        }
    }

    ToolPageLayout(
        title = "Developer Tools",
        icon = Icons.Default.Code,
        iconBg = Color(0xFF64748B),
        subtitle = "Real SHA-256/SHA-1/MD5 digests, RFC 8259 JSON parser, magic bytes & runtime stats",
        onBack = onBack
    ) {
        Column(modifier = Modifier.fillMaxSize().testTag("developer_tools_page")) {
            TabRow(selectedTabIndex = selectedTab, containerColor = Color.Transparent, contentColor = primaryColor) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Hashes", fontSize = 11.sp) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("JSON", fontSize = 11.sp) })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Hex/POSIX", fontSize = 11.sp) })
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Runtime", fontSize = 11.sp) })
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (exportSuccess != null || exportError != null) {
                ToolOutputBanner(exportSuccess, exportError, exportFile, onShowMessage, modifier = Modifier.padding(bottom = 8.dp))
            }

            when (selectedTab) {
                0, 2 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(regularFiles.take(15), key = { it.path }) { f ->
                                    GlassmorphicLabel(
                                        text = f.name,
                                        isSelected = f.path == selectedFile?.path,
                                        onClick = { selectedFile = f }
                                    )
                                }
                            }
                        }
                        if (inspectError != null) {
                            item {
                                Text(inspectError ?: "", color = Color(0xFFEF4444), fontSize = 12.sp)
                            }
                        }
                        inspection?.let { info ->
                            item {
                                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Target: ${info.fileName} (${info.formattedSize})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        if (selectedTab == 0) {
                                            Text("SHA-256:\n${info.sha256}", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                            Text("SHA-1:\n${info.sha1}", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                            Text("MD5:\n${info.md5}", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                        } else {
                                            Text("Path: ${info.fullPath}", fontSize = 11.sp)
                                            Text("Detected Signature: ${info.detectedSignature}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            Text("Header Hex: ${info.magicBytesHex}", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                            Text("POSIX Mode: ${info.posixSummary}", fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                            Text("Readable=${info.isReadable}, Writable=${info.isWritable}, Exec=${info.isExecutable}, Hidden=${info.isHidden}", fontSize = 11.sp)
                                        }
                                    }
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
                            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("org.json RFC 8259 Validator & Formatter", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    OutlinedTextField(
                                        value = jsonInput,
                                        onValueChange = { jsonInput = it },
                                        modifier = Modifier.fillMaxWidth().height(160.dp),
                                        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                    )
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                val res = utilityEngine.validateJson(jsonInput)
                                                if (res.isValid) {
                                                    jsonInput = res.formattedJson ?: jsonInput
                                                    jsonStatus = "Valid ${res.rootType} (${res.keyOrItemCount} keys/items)"
                                                } else {
                                                    jsonStatus = "Invalid JSON: ${res.errorMessage}"
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                                        ) { Text("Validate & Format") }

                                        OutlinedButton(
                                            onClick = {
                                                val res = utilityEngine.validateJson(jsonInput)
                                                if (res.isValid && res.minifiedJson != null) {
                                                    jsonInput = res.minifiedJson
                                                    jsonStatus = "Minified (${jsonInput.length} chars)"
                                                } else {
                                                    jsonStatus = "Invalid JSON: ${res.errorMessage}"
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Minify") }
                                    }
                                    jsonStatus?.let {
                                        Text(
                                            text = it,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (it.startsWith("Invalid")) Color(0xFFEF4444) else Color(0xFF10B981)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    val rt = remember { Runtime.getRuntime() }
                    val usedHeapMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
                    val maxHeapMb = rt.maxMemory() / (1024 * 1024)
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        item {
                            Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Live Android Runtime Diagnostics", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("• Android Version: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})", fontSize = 11.sp)
                                    Text("• Device: ${Build.MANUFACTURER} ${Build.MODEL}", fontSize = 11.sp)
                                    Text("• JVM Heap: $usedHeapMb MB used / $maxHeapMb MB max", fontSize = 11.sp)
                                    Text("• Indexed Items: ${allFiles.size}", fontSize = 11.sp)

                                    Spacer(modifier = Modifier.height(6.dp))
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                val dump = buildString {
                                                    appendLine("LinkUp Runtime Diagnostics")
                                                    appendLine("Timestamp: ${java.util.Date()}")
                                                    appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                                                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                                                    appendLine("Heap: $usedHeapMb MB / $maxHeapMb MB")
                                                    appendLine("Indexed entries: ${allFiles.size}")
                                                }
                                                when (val res = onExportReport("LinkUp_Diagnostics.log", dump, false)) {
                                                    is ToolResult.Success -> {
                                                        exportSuccess = res.message
                                                        exportError = null
                                                        exportFile = res.outputFile ?: res.data
                                                        onShowMessage(res.message)
                                                    }
                                                    is ToolResult.Error -> {
                                                        exportError = res.message
                                                        exportSuccess = null
                                                    }
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                                    ) {
                                        Text("Export Real Diagnostics Log", fontWeight = FontWeight.Bold)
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
