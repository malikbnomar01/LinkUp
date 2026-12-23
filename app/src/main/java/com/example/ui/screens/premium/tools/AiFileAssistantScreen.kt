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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FileItem
import com.example.data.processing.SmartFileInsight
import com.example.data.processing.ToolResult
import com.example.ui.components.ToolOutputBanner
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import com.example.util.ShareActionResult
import com.example.util.ShareHelper
import kotlinx.coroutines.launch
import java.io.File

data class AiMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val details: List<String> = emptyList(),
    val matchedFiles: List<FileItem> = emptyList(),
    val offerOrganizeAction: Boolean = false
)

@Composable
fun AiFileAssistantScreen(
    allFiles: List<FileItem>,
    onAskAi: suspend (String, FileItem?) -> SmartFileInsight,
    onApplyOrganization: suspend (List<FileItem>) -> ToolResult<Int>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val selectableFiles = remember(allFiles) { allFiles.filter { !it.isDirectory } }
    var inputQuery by remember { mutableStateOf("") }
    var attachedFile by remember {
        mutableStateOf(
            selectableFiles.firstOrNull { it.extension.lowercase() in listOf("pdf", "txt", "md", "json") }
                ?: selectableFiles.firstOrNull()
        )
    }
    var isThinking by remember { mutableStateOf(false) }
    var showContextPicker by remember { mutableStateOf(false) }
    var pickerSearch by remember { mutableStateOf("") }
    var showOrganizeConfirm by remember { mutableStateOf(false) }
    var isApplyingOrg by remember { mutableStateOf(false) }
    var orgSuccessMsg by remember { mutableStateOf<String?>(null) }
    var orgErrorMsg by remember { mutableStateOf<String?>(null) }
    var showPrivacyModal by remember { mutableStateOf(false) }

    val messages = remember {
        mutableStateListOf(
            AiMessage(
                id = "m0",
                isUser = false,
                text = "Local On-Device File Analyzer ready across ${selectableFiles.size} indexed file(s). Ask to summarize a document, find exact SHA-256 duplicates, list largest files, or search your storage.",
                details = if (selectableFiles.isEmpty()) {
                    listOf("No indexed files loaded yet. Grant storage permission and run a storage scan.")
                } else {
                    emptyList()
                },
                offerOrganizeAction = selectableFiles.isNotEmpty()
            )
        )
    }

    val promptSuggestions = listOf(
        "Summarize attached file",
        "Find duplicate files",
        "Find largest files consuming space",
        "Suggest folder organization",
        "Search PDF and document files"
    )

    ToolPageLayout(
        title = "AI File Assistant",
        icon = Icons.Default.AutoAwesome,
        iconBg = Color(0xFFF59E0B),
        subtitle = "On-device document text extraction, SHA-256 duplicate analysis & real storage search",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("ai_file_assistant_screen"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Shield, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("On-Device Processing Engine", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("Reads real file content & metadata locally without uploading.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        TextButton(onClick = { showPrivacyModal = true }) {
                            Text("Details", fontSize = 11.sp, color = primaryColor)
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Description, contentDescription = null, tint = primaryColor, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = attachedFile?.name ?: "All Indexed Files (${selectableFiles.size})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val currentAttached = attachedFile
                                if (currentAttached != null) {
                                    Text(
                                        text = "${currentAttached.formattedSize} • ${currentAttached.extension.uppercase()}",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = { showContextPicker = true },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.AttachFile, contentDescription = "Pick file", modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Choose", fontSize = 11.sp)
                            }
                            if (attachedFile != null) {
                                IconButton(onClick = { attachedFile = null }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear context", modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }

            if (orgSuccessMsg != null || orgErrorMsg != null) {
                item {
                    ToolOutputBanner(
                        successMessage = orgSuccessMsg,
                        errorMessage = orgErrorMsg,
                        outputFile = null,
                        onShowMessage = onShowMessage
                    )
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(promptSuggestions) { chip ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(primaryColor.copy(alpha = 0.12f))
                                .clickable { inputQuery = chip }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(chip, fontSize = 11.sp, color = primaryColor, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalAlignment = if (msg.isUser) Alignment.End else Alignment.Start
                ) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (msg.isUser) primaryColor else MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.85f else 0.95f)
                        ),
                        modifier = Modifier.fillMaxWidth(0.94f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (msg.isUser) Icons.Default.Description else Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (msg.isUser) Color.White else Color(0xFFF59E0B),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (msg.isUser) "You" else "LinkUp Analyzer",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (msg.isUser) Color.White else primaryColor
                                )
                            }

                            Text(
                                text = msg.text,
                                fontSize = 12.sp,
                                color = if (msg.isUser) Color.White else MaterialTheme.colorScheme.onSurface
                            )

                            if (msg.details.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    msg.details.forEach { line ->
                                        Text("• $line", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }

                            if (msg.matchedFiles.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Matched Files (tap to open):", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                                    msg.matchedFiles.take(5).forEach { file ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(primaryColor.copy(alpha = 0.08f))
                                                .clickable {
                                                    when (val r = ShareHelper.openFileExternal(context, File(file.path))) {
                                                        is ShareActionResult.Launched -> onShowMessage(r.message)
                                                        is ShareActionResult.Failure -> onShowMessage(r.error)
                                                    }
                                                }
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(file.name, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(file.formattedSize, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }

                            if (msg.offerOrganizeAction) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFFF59E0B).copy(alpha = 0.12f))
                                        .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                                        .padding(10.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Auto-Organize Files by Category", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFD97706))
                                        Text("Moves indexed loose files into Pictures/, Movies/, Music/, Documents/, and Archives/.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
                                        Button(
                                            onClick = { showOrganizeConfirm = true },
                                            enabled = !isApplyingOrg && selectableFiles.isNotEmpty(),
                                            shape = RoundedCornerShape(8.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706)),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text("Review & Organize Storage", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isThinking) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = primaryColor, strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Inspecting local files...", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = inputQuery,
                        onValueChange = { inputQuery = it },
                        placeholder = { Text("Ask about your real files...") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f).testTag("ai_assistant_input"),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = primaryColor)
                    )

                    IconButton(
                        onClick = {
                            if (inputQuery.isBlank() || isThinking) return@IconButton
                            val q = inputQuery.trim()
                            inputQuery = ""
                            messages.add(AiMessage(id = "u_${System.currentTimeMillis()}", isUser = true, text = q))
                            isThinking = true
                            scope.launch {
                                val insight = onAskAi(q, attachedFile)
                                isThinking = false
                                val wantsOrganize = q.contains("clean", ignoreCase = true) ||
                                    q.contains("organ", ignoreCase = true) ||
                                    q.contains("sort", ignoreCase = true)
                                messages.add(
                                    AiMessage(
                                        id = "a_${System.currentTimeMillis()}",
                                        isUser = false,
                                        text = insight.summary,
                                        details = insight.details,
                                        matchedFiles = insight.matchedFiles,
                                        offerOrganizeAction = wantsOrganize && selectableFiles.isNotEmpty()
                                    )
                                )
                            }
                        },
                        enabled = !isThinking,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(primaryColor)
                            .testTag("ai_send_button")
                    ) {
                        Icon(Icons.Default.Send, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }

    if (showContextPicker) {
        val filtered = remember(pickerSearch, selectableFiles) {
            val q = pickerSearch.trim().lowercase()
            if (q.isEmpty()) selectableFiles else selectableFiles.filter { it.name.lowercase().contains(q) }
        }
        AlertDialog(
            onDismissRequest = { showContextPicker = false },
            title = { Text("Choose Context File", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pickerSearch,
                        onValueChange = { pickerSearch = it },
                        placeholder = { Text("Filter files...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(filtered, key = { it.path }) { f ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        attachedFile = f
                                        showContextPicker = false
                                    }
                                    .padding(8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(f.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(f.formattedSize, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showContextPicker = false }) { Text("Close") }
            }
        )
    }

    if (showOrganizeConfirm) {
        AlertDialog(
            onDismissRequest = { if (!isApplyingOrg) showOrganizeConfirm = false },
            title = { Text("Organize Files by Category", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Move ${selectableFiles.size} indexed files into Pictures/, Movies/, Music/, Documents/, and Archives/?")
                    Text("Only accessible shared storage files with write permission will be moved.", fontSize = 11.sp, color = Color(0xFF10B981))
                }
            },
            confirmButton = {
                Button(
                    enabled = !isApplyingOrg,
                    onClick = {
                        isApplyingOrg = true
                        orgSuccessMsg = null
                        orgErrorMsg = null
                        scope.launch {
                            val res = onApplyOrganization(selectableFiles)
                            isApplyingOrg = false
                            showOrganizeConfirm = false
                            when (res) {
                                is ToolResult.Success -> {
                                    orgSuccessMsg = res.message
                                    onShowMessage(res.message)
                                }
                                is ToolResult.Error -> {
                                    orgErrorMsg = res.message
                                    onShowMessage(res.message)
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                ) {
                    Text(if (isApplyingOrg) "Organizing..." else "Confirm & Organize")
                }
            },
            dismissButton = {
                TextButton(onClick = { showOrganizeConfirm = false }, enabled = !isApplyingOrg) { Text("Cancel") }
            }
        )
    }

    if (showPrivacyModal) {
        AlertDialog(
            onDismissRequest = { showPrivacyModal = false },
            title = { Text("Local-First File Analyzer", fontWeight = FontWeight.Bold) },
            text = {
                Text("LinkUp inspects indexed file sizes, SHA-256 checksums, plain-text documents, and embedded PDF text strictly on-device. Private Vault items are excluded.")
            },
            confirmButton = {
                Button(onClick = { showPrivacyModal = false }) { Text("Got it") }
            }
        )
    }
}
