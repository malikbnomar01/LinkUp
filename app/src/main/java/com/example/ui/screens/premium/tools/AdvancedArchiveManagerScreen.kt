package com.example.ui.screens.premium.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.processing.ArchiveExtractResult
import com.example.data.processing.ArchiveInspection
import com.example.data.processing.ToolResult
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.ToolOutputBanner
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import kotlinx.coroutines.launch
import java.io.File

enum class ArchiveMode {
    CREATE,
    EXTRACT
}

@Composable
fun AdvancedArchiveManagerScreen(
    allFiles: List<FileItem>,
    onCompress: suspend (List<FileItem>, String, String?, Int) -> ToolResult<ArchiveInspection> = { _, _, _, _ ->
        ToolResult.Error("Compression engine unavailable")
    },
    onExtract: suspend (FileItem, String?) -> ToolResult<ArchiveExtractResult> = { _, _ ->
        ToolResult.Error("Extraction engine unavailable")
    },
    onInspectZip: suspend (FileItem, String?) -> ToolResult<ArchiveInspection> = { _, _ ->
        ToolResult.Error("Archive inspection unavailable")
    },
    onVerifyZip: suspend (FileItem, String?) -> ToolResult<String> = { _, _ ->
        ToolResult.Error("Integrity check unavailable")
    },
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    onModeChanged: (ArchiveMode) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(ArchiveMode.CREATE) }
    LaunchedEffect(mode) { onModeChanged(mode) }

    var archiveName by remember { mutableStateOf("LinkUp_Archive_${System.currentTimeMillis() % 1000}") }
    var compressionLevel by remember { mutableIntStateOf(6) } // 2=Fast, 6=Normal, 9=Ultra
    var isPasswordEnabled by remember { mutableStateOf(false) }
    var passwordInput by remember { mutableStateOf("") }
    var extractPassword by remember { mutableStateOf("") }

    val selectableFiles = remember(allFiles, externalSearchQuery, externalTypeFilter) {
        allFiles.filter { !it.isDirectory && UnifiedSearchMatcher.matchesFileItem(it, externalSearchQuery, externalTypeFilter) }
    }
    val selectedFiles = remember { mutableStateListOf<FileItem>() }

    val allZipArchives = remember(allFiles) {
        allFiles.filter { !it.isDirectory && it.extension.equals("zip", ignoreCase = true) }
    }
    val zipArchives = remember(allZipArchives, externalSearchQuery) {
        allZipArchives.filter { UnifiedSearchMatcher.matchesQuery(it.name, externalSearchQuery) }
    }
    var selectedArchiveForExtract by remember(zipArchives) {
        mutableStateOf(zipArchives.firstOrNull())
    }
    var inspectedArchive by remember { mutableStateOf<ArchiveInspection?>(null) }

    var isRunning by remember { mutableStateOf(false) }
    var successMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    ToolPageLayout(
        title = "Archive Manager",
        icon = Icons.Default.FolderZip,
        iconBg = Color(0xFF8B5CF6),
        subtitle = "ZIP creation & extraction with AES-256 encryption, CRC verification & Zip-Slip defense",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("advanced_archive_manager_screen"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isDark) Color(0xFF0F1E36) else Color(0xFFE2EDF8))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (mode == ArchiveMode.CREATE) primaryColor else Color.Transparent)
                            .clickable {
                                mode = ArchiveMode.CREATE
                                errorMessage = null
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Archive, contentDescription = null, tint = if (mode == ArchiveMode.CREATE) Color.White else primaryColor, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Create ZIP", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = if (mode == ArchiveMode.CREATE) Color.White else MaterialTheme.colorScheme.onSurface)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (mode == ArchiveMode.EXTRACT) Color(0xFF8B5CF6) else Color.Transparent)
                            .clickable {
                                mode = ArchiveMode.EXTRACT
                                errorMessage = null
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Unarchive, contentDescription = null, tint = if (mode == ArchiveMode.EXTRACT) Color.White else Color(0xFF8B5CF6), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Inspect & Extract ZIP", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = if (mode == ArchiveMode.EXTRACT) Color.White else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }

            if (mode == ArchiveMode.CREATE) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Select Files (${selectedFiles.size})", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                                Text(
                                    text = StorageDevice.formatBytes(selectedFiles.sumOf { it.sizeBytes }),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (selectableFiles.isEmpty()) {
                                if (allFiles.any { !it.isDirectory } && (externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL)) {
                                    UnifiedSearchEmptyState(
                                        query = externalSearchQuery,
                                        onClearSearch = if (externalSearchQuery.isNotBlank()) onClearExternalSearch else null,
                                        testTag = "archive_manager_search_empty_state"
                                    )
                                } else {
                                    Text("No matching files in indexed storage.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.height(190.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    items(selectableFiles.take(80), key = { it.path }) { f ->
                                        val isSel = selectedFiles.any { it.path == f.path }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    if (isSel) selectedFiles.removeAll { it.path == f.path }
                                                    else selectedFiles.add(f)
                                                }
                                                .padding(vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = isSel,
                                                onCheckedChange = { chk ->
                                                    if (chk) selectedFiles.add(f) else selectedFiles.removeAll { it.path == f.path }
                                                },
                                                colors = CheckboxDefaults.colors(checkedColor = primaryColor)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(f.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            Text(f.formattedSize, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                            Text("ZIP Configuration", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)

                            OutlinedTextField(
                                value = archiveName,
                                onValueChange = { archiveName = it },
                                label = { Text("ZIP Filename") },
                                trailingIcon = { Text(".zip", fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 10.dp)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Fast" to 2, "Normal" to 6, "Maximum" to 9).forEach { (label, lvl) ->
                                    val isSel = compressionLevel == lvl
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isSel) primaryColor else primaryColor.copy(alpha = 0.1f))
                                            .clickable { compressionLevel = lvl }
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (isSel) Color.White else primaryColor)
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = primaryColor, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("AES-256 Password Protection", fontSize = 12.sp)
                                }
                                Switch(
                                    checked = isPasswordEnabled,
                                    onCheckedChange = { isPasswordEnabled = it },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = primaryColor)
                                )
                            }

                            if (isPasswordEnabled) {
                                OutlinedTextField(
                                    value = passwordInput,
                                    onValueChange = { passwordInput = it },
                                    label = { Text("Archive Password") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            } else {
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
                                Text("Select ZIP Archive", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF8B5CF6))
                                GlassmorphicBadge(text = "${zipArchives.size} found", badgeColor = Color(0xFF8B5CF6))
                            }

                            if (zipArchives.isEmpty()) {
                                if (allZipArchives.isNotEmpty() && externalSearchQuery.isNotBlank()) {
                                    UnifiedSearchEmptyState(
                                        query = externalSearchQuery,
                                        onClearSearch = onClearExternalSearch,
                                        testTag = "archive_extract_search_empty_state"
                                    )
                                } else {
                                    Text(
                                        "No .zip files found in indexed storage. Create a ZIP archive first or rescan storage.",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.height(170.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    items(zipArchives, key = { it.path }) { arc ->
                                        val isSel = selectedArchiveForExtract?.path == arc.path
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (isSel) Color(0xFF8B5CF6).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
                                                .border(1.dp, if (isSel) Color(0xFF8B5CF6) else Color.Transparent, RoundedCornerShape(10.dp))
                                                .clickable {
                                                    selectedArchiveForExtract = arc
                                                    inspectedArchive = null
                                                    errorMessage = null
                                                }
                                                .padding(10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                Icon(Icons.Default.FolderZip, contentDescription = null, tint = Color(0xFF8B5CF6))
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Column {
                                                    Text(arc.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(arc.formattedSize, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                            GlassmorphicBadge(text = "ZIP", badgeColor = Color(0xFF10B981))
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = extractPassword,
                                    onValueChange = { extractPassword = it },
                                    label = { Text("Password (if encrypted)") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            val arc = selectedArchiveForExtract ?: return@OutlinedButton
                                            isRunning = true
                                            errorMessage = null
                                            scope.launch {
                                                val res = onInspectZip(arc, extractPassword.takeIf { it.isNotEmpty() })
                                                isRunning = false
                                                when (res) {
                                                    is ToolResult.Success -> {
                                                        inspectedArchive = res.data
                                                        successMessage = res.message
                                                        outputFile = arc.path.let(::File)
                                                    }
                                                    is ToolResult.Error -> errorMessage = res.message
                                                }
                                            }
                                        },
                                        enabled = !isRunning && selectedArchiveForExtract != null,
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Browse Entries", fontSize = 11.sp)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            val arc = selectedArchiveForExtract ?: return@OutlinedButton
                                            isRunning = true
                                            errorMessage = null
                                            scope.launch {
                                                val res = onVerifyZip(arc, extractPassword.takeIf { it.isNotEmpty() })
                                                isRunning = false
                                                when (res) {
                                                    is ToolResult.Success -> {
                                                        successMessage = res.data
                                                        outputFile = File(arc.path)
                                                    }
                                                    is ToolResult.Error -> errorMessage = res.message
                                                }
                                            }
                                        },
                                        enabled = !isRunning && selectedArchiveForExtract != null,
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Verify CRC", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                inspectedArchive?.let { info ->
                    item {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "Contents (${info.entryCount} entries • ${StorageDevice.formatBytes(info.totalUncompressedBytes)} uncompressed)",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryColor
                                )
                                info.entries.take(15).forEach { entry ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (entry.isDirectory) "📁 ${entry.name}" else entry.name,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = if (entry.isEncrypted) "AES • ${StorageDevice.formatBytes(entry.uncompressedSize)}" else StorageDevice.formatBytes(entry.uncompressedSize),
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (info.entries.size > 15) {
                                    Text("...and ${info.entries.size - 15} more entries", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            // Execute Action Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (isRunning) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = primaryColor, strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (mode == ArchiveMode.CREATE) "Writing ZIP archive..." else "Processing ZIP archive...", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Button(
                                onClick = {
                                    errorMessage = null
                                    successMessage = null
                                    if (mode == ArchiveMode.CREATE) {
                                        if (selectedFiles.isEmpty()) {
                                            errorMessage = "Select at least one file to compress."
                                            return@Button
                                        }
                                        if (isPasswordEnabled && passwordInput.isBlank()) {
                                            errorMessage = "Enter a password or disable AES encryption."
                                            return@Button
                                        }
                                        isRunning = true
                                        scope.launch {
                                            val pwd = if (isPasswordEnabled) passwordInput else null
                                            val res = onCompress(selectedFiles.toList(), archiveName, pwd, compressionLevel)
                                            isRunning = false
                                            when (res) {
                                                is ToolResult.Success -> {
                                                    outputFile = res.outputFile ?: res.data.archiveFile
                                                    successMessage = res.message
                                                    onShowMessage(res.message)
                                                }
                                                is ToolResult.Error -> {
                                                    outputFile = null
                                                    errorMessage = res.message
                                                    onShowMessage(res.message)
                                                }
                                            }
                                        }
                                    } else {
                                        val arc = selectedArchiveForExtract
                                        if (arc == null) {
                                            errorMessage = "Select a .zip archive to extract."
                                            return@Button
                                        }
                                        isRunning = true
                                        scope.launch {
                                            val res = onExtract(arc, extractPassword.takeIf { it.isNotEmpty() })
                                            isRunning = false
                                            when (res) {
                                                is ToolResult.Success -> {
                                                    outputFile = res.data.extractedFiles.firstOrNull() ?: res.data.outputDirectory
                                                    successMessage = res.message
                                                    onShowMessage(res.message)
                                                }
                                                is ToolResult.Error -> {
                                                    outputFile = null
                                                    errorMessage = res.message
                                                    onShowMessage(res.message)
                                                }
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("execute_archive_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = if (mode == ArchiveMode.CREATE) primaryColor else Color(0xFF8B5CF6))
                            ) {
                                Icon(if (mode == ArchiveMode.CREATE) Icons.Default.Archive else Icons.Default.Unarchive, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (mode == ArchiveMode.CREATE) "Create ZIP Archive" else "Extract ZIP Safely", fontWeight = FontWeight.Bold)
                            }
                        }

                        ToolOutputBanner(
                            successMessage = successMessage,
                            errorMessage = errorMessage,
                            outputFile = outputFile,
                            onShowMessage = onShowMessage
                        )
                    }
                }
            }
        }
    }
}
