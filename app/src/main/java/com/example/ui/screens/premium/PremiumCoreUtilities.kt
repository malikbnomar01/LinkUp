package com.example.ui.screens.premium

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
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.material3.TextButton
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
import com.example.data.processing.ArchiveExtractResult
import com.example.data.processing.ArchiveInspection
import com.example.data.processing.DeveloperFileInspection
import com.example.data.processing.DiffLineType
import com.example.data.processing.DuplicateGroupResult
import com.example.data.processing.FileComparisonResult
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
fun AdvancedSearchPage(
    allFiles: List<FileItem>,
    onFileClick: (FileItem) -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue

    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<FileCategory?>(null) }
    var sizeFilter by remember { mutableStateOf("ALL") }
    var sortBy by remember { mutableStateOf("DATE") }

    val savedSearches = listOf("Large Videos", "Recent PDFs", "Downloaded Archives", "Documents")

    val filteredFiles = remember(query, selectedCategory, sizeFilter, sortBy, allFiles) {
        allFiles.filter { file ->
            val matchQuery = query.isBlank() || file.name.contains(query, ignoreCase = true) || file.path.contains(query, ignoreCase = true)
            val matchCat = selectedCategory == null || file.category == selectedCategory
            val matchSize = when (sizeFilter) {
                "SMALL" -> file.sizeBytes < 1024 * 1024
                "MEDIUM" -> file.sizeBytes in (1024 * 1024)..(10 * 1024 * 1024)
                "LARGE" -> file.sizeBytes > 10 * 1024 * 1024
                else -> true
            }
            matchQuery && matchCat && matchSize
        }.sortedWith(
            when (sortBy) {
                "NAME" -> compareBy { it.name.lowercase() }
                "SIZE" -> compareByDescending { it.sizeBytes }
                else -> compareByDescending { it.modifiedTime }
            }
        )
    }

    ToolPageLayout(
        title = "Advanced Search",
        icon = Icons.Default.ManageSearch,
        iconBg = Color(0xFF0284C7),
        subtitle = "Multi-faceted search across indexed storage",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("advanced_search_page"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search filename, extension or path...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = primaryColor) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("adv_search_input")
                )
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(savedSearches) { preset ->
                        GlassmorphicLabel(
                            text = preset,
                            leadingIcon = { Icon(Icons.Default.Bookmark, contentDescription = null, modifier = Modifier.size(12.dp)) },
                            onClick = {
                                query = when (preset) {
                                    "Large Videos" -> { sizeFilter = "LARGE"; selectedCategory = FileCategory.VIDEOS; "" }
                                    "Recent PDFs" -> { selectedCategory = FileCategory.PDF; "" }
                                    "Downloaded Archives" -> { selectedCategory = FileCategory.ARCHIVES; "" }
                                    else -> { selectedCategory = FileCategory.DOCUMENTS; "" }
                                }
                                onShowMessage("Applied filter: $preset")
                            }
                        )
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        GlassmorphicLabel(
                            text = "All Categories",
                            isSelected = selectedCategory == null,
                            accentColor = primaryColor,
                            onClick = { selectedCategory = null }
                        )
                    }
                    items(listOf(FileCategory.DOCUMENTS, FileCategory.PDF, FileCategory.IMAGES, FileCategory.VIDEOS, FileCategory.AUDIO, FileCategory.ARCHIVES)) { cat ->
                        GlassmorphicLabel(
                            text = cat.displayName,
                            isSelected = selectedCategory == cat,
                            accentColor = primaryColor,
                            onClick = { selectedCategory = cat }
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("ALL" to "Any", "SMALL" to "<1MB", "MEDIUM" to "1-10MB", "LARGE" to ">10MB").forEach { (key, label) ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (sizeFilter == key) primaryColor.copy(alpha = 0.2f) else Color.Transparent)
                                    .border(0.8.dp, if (sizeFilter == key) primaryColor else Color.Gray.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                    .clickable { sizeFilter = key }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(label, fontSize = 10.sp, fontWeight = if (sizeFilter == key) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable {
                            sortBy = when (sortBy) {
                                "DATE" -> "SIZE"
                                "SIZE" -> "NAME"
                                else -> "DATE"
                            }
                        }
                    ) {
                        Icon(Icons.Default.Sort, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Sort: $sortBy", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                    }
                }
            }

            item {
                Text("Matching Files (${filteredFiles.size})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (filteredFiles.isEmpty()) {
                item {
                    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Search, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(36.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("No files matched your filter criteria", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else {
                items(filteredFiles, key = { it.id }) { file ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth().clickable { onFileClick(file) }
                    ) {
                        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (file.isDirectory) Icons.Default.Folder else Icons.Default.Description,
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(file.path, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            GlassmorphicBadge(text = file.formattedSize, badgeColor = primaryColor)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SmartCleanupProPage(
    allFiles: List<FileItem>,
    onScanDuplicates: suspend () -> List<DuplicateGroupResult>,
    onDeleteFiles: (List<FileItem>) -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) }
    val selectedFiles = remember { mutableStateListOf<FileItem>() }
    var showConfirmDialog by remember { mutableStateOf(false) }

    var isScanningDupes by remember { mutableStateOf(false) }
    var duplicateGroups by remember { mutableStateOf<List<DuplicateGroupResult>>(emptyList()) }

    LaunchedEffect(allFiles) {
        isScanningDupes = true
        duplicateGroups = onScanDuplicates()
        isScanningDupes = false
    }

    val duplicateCandidates = remember(duplicateGroups) {
        duplicateGroups.flatMap { it.files.drop(1) }
    }
    val largeFiles = remember(allFiles) {
        allFiles.filter { !it.isDirectory && it.sizeBytes >= 10L * 1024L * 1024L }.sortedByDescending { it.sizeBytes }
    }
    val junkFiles = remember(allFiles) {
        allFiles.filter { !it.isDirectory && (it.name.startsWith("temp_") || it.extension.lowercase() in listOf("tmp", "log", "cache")) }
    }
    val emptyFolders = remember(allFiles) {
        allFiles.filter { it.isDirectory && (File(it.path).listFiles()?.isEmpty() == true) }
    }

    val activeList = when (selectedTab) {
        0 -> duplicateCandidates
        1 -> largeFiles
        2 -> junkFiles
        else -> emptyFolders
    }
    val totalRecoverableBytes = selectedFiles.sumOf { it.sizeBytes }

    ToolPageLayout(
        title = "Smart Cleanup Pro",
        icon = Icons.Default.CleaningServices,
        iconBg = Color(0xFFEF4444),
        subtitle = "SHA-256 verified duplicates, large files & empty folders",
        onBack = onBack,
        actions = {
            IconButton(
                onClick = {
                    scope.launch {
                        isScanningDupes = true
                        duplicateGroups = onScanDuplicates()
                        isScanningDupes = false
                    }
                }
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Rescan Duplicates", tint = primaryColor)
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxSize().testTag("smart_cleanup_pro_page")) {
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = if (isDark) Color(0xFF0F2644) else Color(0xFFE0F2FE)),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            ) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Duplicates are verified via byte-length + SHA-256 content digest before deletion.",
                        fontSize = 11.sp
                    )
                }
            }

            TabRow(selectedTabIndex = selectedTab, containerColor = Color.Transparent, contentColor = primaryColor) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0; selectedFiles.clear() }, text = { Text("Dupes (${duplicateCandidates.size})", fontSize = 11.sp) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1; selectedFiles.clear() }, text = { Text("Large (${largeFiles.size})", fontSize = 11.sp) })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2; selectedFiles.clear() }, text = { Text("Temp (${junkFiles.size})", fontSize = 11.sp) })
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3; selectedFiles.clear() }, text = { Text("Empty (${emptyFolders.size})", fontSize = 11.sp) })
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (isScanningDupes && selectedTab == 0) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = primaryColor)
                Spacer(modifier = Modifier.height(8.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Selected: ${selectedFiles.size} (${StorageDevice.formatBytes(totalRecoverableBytes)})",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryColor
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (selectedFiles.size == activeList.size) selectedFiles.clear()
                            else {
                                selectedFiles.clear()
                                selectedFiles.addAll(activeList)
                            }
                        },
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(if (selectedFiles.size == activeList.size && activeList.isNotEmpty()) "Deselect All" else "Select All", fontSize = 11.sp)
                    }
                    Button(
                        onClick = { if (selectedFiles.isNotEmpty()) showConfirmDialog = true },
                        enabled = selectedFiles.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clean", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (activeList.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(42.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("No cleanup items in this category", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(activeList, key = { it.path }) { item ->
                        val isChecked = selectedFiles.any { it.path == item.path }
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isChecked) primaryColor.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface
                            ),
                            modifier = Modifier.fillMaxWidth().clickable {
                                if (isChecked) selectedFiles.removeAll { it.path == item.path } else selectedFiles.add(item)
                            }
                        ) {
                            Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { c ->
                                        if (c) selectedFiles.add(item) else selectedFiles.removeAll { it.path == item.path }
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = Color(0xFFEF4444))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(item.path, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                GlassmorphicBadge(text = item.formattedSize, badgeColor = Color(0xFFEF4444))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = { Text("Confirm Deletion", fontWeight = FontWeight.Bold) },
            text = {
                Text("Delete ${selectedFiles.size} selected item(s) freeing ${StorageDevice.formatBytes(totalRecoverableBytes)}?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toDel = selectedFiles.toList()
                        onDeleteFiles(toDel)
                        selectedFiles.clear()
                        showConfirmDialog = false
                        onShowMessage("Deleted ${toDel.size} item(s)")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text("Delete", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun ArchiveMasterPage(
    allFiles: List<FileItem>,
    onCompress: suspend (List<FileItem>, String, String?) -> ToolResult<ArchiveInspection>,
    onExtract: suspend (FileItem, String?) -> ToolResult<ArchiveExtractResult>,
    onVerifyIntegrity: suspend (FileItem, String?) -> ToolResult<String>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) }
    var archiveName by remember { mutableStateOf("Archive_${System.currentTimeMillis() % 10000}") }
    var password by remember { mutableStateOf("") }
    var extractPassword by remember { mutableStateOf("") }
    val selectedFilesToZip = remember { mutableStateListOf<FileItem>() }
    var isProcessing by remember { mutableStateOf(false) }
    var resultSuccess by remember { mutableStateOf<String?>(null) }
    var resultError by remember { mutableStateOf<String?>(null) }
    var resultFile by remember { mutableStateOf<File?>(null) }

    val zipArchives = remember(allFiles) {
        allFiles.filter { !it.isDirectory && it.extension.lowercase() == "zip" }
    }

    ToolPageLayout(
        title = "Archive Master (ZIP)",
        icon = Icons.Default.FolderZip,
        iconBg = Color(0xFFF59E0B),
        subtitle = "Create AES-256 ZIPs, extract with Zip-Slip protection & verify CRC32",
        onBack = onBack
    ) {
        Column(modifier = Modifier.fillMaxSize().testTag("archive_master_page")) {
            TabRow(selectedTabIndex = selectedTab, containerColor = Color.Transparent, contentColor = primaryColor) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Create ZIP", fontSize = 12.sp) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Extract (${zipArchives.size})", fontSize = 12.sp) })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Verify CRC", fontSize = 12.sp) })
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (isProcessing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = primaryColor)
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (resultSuccess != null || resultError != null) {
                ToolOutputBanner(
                    successMessage = resultSuccess,
                    errorMessage = resultError,
                    outputFile = resultFile,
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
                            OutlinedTextField(
                                value = archiveName,
                                onValueChange = { archiveName = it },
                                label = { Text("Archive Name (.zip)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                        item {
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("Optional AES-256 Password") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                        item {
                            Text("Select Files (${selectedFilesToZip.size} chosen):", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        items(allFiles.filter { !it.isDirectory }.take(30), key = { it.path }) { file ->
                            val isChecked = selectedFilesToZip.any { it.path == file.path }
                            Card(
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isChecked) primaryColor.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface
                                ),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (isChecked) selectedFilesToZip.removeAll { it.path == file.path } else selectedFilesToZip.add(file)
                                }
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { c ->
                                            if (c) selectedFilesToZip.add(file) else selectedFilesToZip.removeAll { it.path == file.path }
                                        }
                                    )
                                    Text(file.name, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    GlassmorphicBadge(text = file.formattedSize, badgeColor = primaryColor)
                                }
                            }
                        }
                        item {
                            Button(
                                onClick = {
                                    if (selectedFilesToZip.isEmpty()) {
                                        resultError = "Select at least one file to compress."
                                        return@Button
                                    }
                                    scope.launch {
                                        isProcessing = true
                                        resultSuccess = null
                                        resultError = null
                                        val cleanName = if (archiveName.endsWith(".zip", true)) archiveName else "$archiveName.zip"
                                        when (val res = onCompress(selectedFilesToZip.toList(), cleanName, password.takeIf { it.isNotBlank() })) {
                                            is ToolResult.Success -> {
                                                resultSuccess = res.message
                                                resultFile = res.outputFile ?: res.data.archiveFile
                                                selectedFilesToZip.clear()
                                                onShowMessage(res.message)
                                            }
                                            is ToolResult.Error -> {
                                                resultError = res.message
                                                onShowMessage(res.message)
                                            }
                                        }
                                        isProcessing = false
                                    }
                                },
                                enabled = !isProcessing,
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                            ) {
                                Icon(Icons.Default.Archive, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Create ZIP Archive", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                1, 2 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        item {
                            OutlinedTextField(
                                value = extractPassword,
                                onValueChange = { extractPassword = it },
                                label = { Text("Archive Password (if encrypted)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp)
                            )
                        }
                        if (zipArchives.isEmpty()) {
                            item {
                                Text("No .zip archives indexed on storage.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                            }
                        } else {
                            items(zipArchives, key = { it.path }) { arch ->
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.FolderZip, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(30.dp))
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(arch.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(arch.formattedSize, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    isProcessing = true
                                                    resultSuccess = null
                                                    resultError = null
                                                    val pw = extractPassword.takeIf { it.isNotBlank() }
                                                    if (selectedTab == 1) {
                                                        when (val res = onExtract(arch, pw)) {
                                                            is ToolResult.Success -> {
                                                                resultSuccess = res.message
                                                                resultFile = res.outputFile ?: res.data.outputDirectory
                                                                onShowMessage(res.message)
                                                            }
                                                            is ToolResult.Error -> {
                                                                resultError = res.message
                                                                onShowMessage(res.message)
                                                            }
                                                        }
                                                    } else {
                                                        when (val res = onVerifyIntegrity(arch, pw)) {
                                                            is ToolResult.Success -> {
                                                                resultSuccess = res.data
                                                                resultFile = File(arch.path)
                                                                onShowMessage(res.data)
                                                            }
                                                            is ToolResult.Error -> {
                                                                resultError = res.message
                                                                onShowMessage(res.message)
                                                            }
                                                        }
                                                    }
                                                    isProcessing = false
                                                }
                                            },
                                            enabled = !isProcessing,
                                            shape = RoundedCornerShape(8.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = if (selectedTab == 1) primaryColor else Color(0xFF10B981))
                                        ) {
                                            Text(if (selectedTab == 1) "Extract" else "Verify", fontSize = 11.sp)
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
}

@Composable
fun FileComparisonPage(
    allFiles: List<FileItem>,
    onCompareFiles: suspend (FileItem, FileItem) -> ToolResult<FileComparisonResult>,
    onExportReport: suspend (String, String, Boolean) -> ToolResult<File>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val regularFiles = remember(allFiles) { allFiles.filter { !it.isDirectory } }
    var fileA by remember(regularFiles) { mutableStateOf(regularFiles.firstOrNull()) }
    var fileB by remember(regularFiles) { mutableStateOf(regularFiles.getOrNull(1) ?: regularFiles.firstOrNull()) }
    var selectingSlot by remember { mutableStateOf("A") }

    var isComparing by remember { mutableStateOf(false) }
    var comparisonResult by remember { mutableStateOf<FileComparisonResult?>(null) }
    var compareError by remember { mutableStateOf<String?>(null) }
    var exportSuccess by remember { mutableStateOf<String?>(null) }
    var exportError by remember { mutableStateOf<String?>(null) }
    var exportFile by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(fileA, fileB) {
        val a = fileA
        val b = fileB
        if (a != null && b != null) {
            isComparing = true
            compareError = null
            when (val res = onCompareFiles(a, b)) {
                is ToolResult.Success -> comparisonResult = res.data
                is ToolResult.Error -> {
                    comparisonResult = null
                    compareError = res.message
                }
            }
            isComparing = false
        }
    }

    ToolPageLayout(
        title = "File Comparison",
        icon = Icons.Default.Compare,
        iconBg = Color(0xFF8B5CF6),
        subtitle = "Real SHA-256 byte comparison & line-by-line text diff",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("file_comparison_page"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(if (selectingSlot == "A") 1.5.dp else 0.5.dp, if (selectingSlot == "A") primaryColor else Color.Transparent, RoundedCornerShape(12.dp))
                            .clickable { selectingSlot = "A" },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Target File A (tap to set)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(fileA?.name ?: "None", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(fileA?.formattedSize ?: "", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    Card(
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(if (selectingSlot == "B") 1.5.dp else 0.5.dp, if (selectingSlot == "B") primaryColor else Color.Transparent, RoundedCornerShape(12.dp))
                            .clickable { selectingSlot = "B" },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Target File B (tap to set)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(fileB?.name ?: "None", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(fileB?.formattedSize ?: "", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                Text("Assign to File $selectingSlot:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    items(regularFiles.take(20), key = { it.path }) { f ->
                        GlassmorphicLabel(
                            text = f.name,
                            isSelected = (selectingSlot == "A" && f.path == fileA?.path) || (selectingSlot == "B" && f.path == fileB?.path),
                            onClick = { if (selectingSlot == "A") fileA = f else fileB = f }
                        )
                    }
                }
            }

            if (isComparing) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Computing digests and diff...", fontSize = 12.sp)
                    }
                }
            }

            if (compareError != null || exportSuccess != null || exportError != null) {
                item {
                    ToolOutputBanner(
                        successMessage = exportSuccess,
                        errorMessage = compareError ?: exportError,
                        outputFile = exportFile,
                        onShowMessage = onShowMessage
                    )
                }
            }

            comparisonResult?.let { res ->
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("SHA-256 Byte Comparison", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                GlassmorphicBadge(
                                    text = if (res.isIdenticalBytes) "BYTE IDENTICAL" else "DIFFERENT",
                                    badgeColor = if (res.isIdenticalBytes) Color(0xFF10B981) else Color(0xFFF59E0B)
                                )
                            }
                            Text("SHA-256 A: ${res.sha256A}", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            Text("SHA-256 B: ${res.sha256B}", fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            Text(
                                "Size delta: ${kotlin.math.abs(res.fileA.length() - res.fileB.length())} bytes",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            res.note?.let { Text(it, fontSize = 11.sp, color = Color(0xFFF59E0B)) }
                        }
                    }
                }

                if (res.isTextDiffAvailable && res.diffLines.isNotEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "Text Diff (+${res.addedLines} / -${res.removedLines} / =${res.unchangedLines})",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                res.diffLines.take(60).forEach { line ->
                                    val prefix = when (line.type) {
                                        DiffLineType.ADDED -> "+ "
                                        DiffLineType.REMOVED -> "- "
                                        DiffLineType.EQUAL -> "  "
                                    }
                                    DiffLine(type = line.type, text = "$prefix${line.content}")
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
                                    appendLine("LinkUp File Comparison Report")
                                    appendLine("File A: ${res.fileA.absolutePath} (${res.fileA.length()} bytes)")
                                    appendLine("SHA-256 A: ${res.sha256A}")
                                    appendLine("File B: ${res.fileB.absolutePath} (${res.fileB.length()} bytes)")
                                    appendLine("SHA-256 B: ${res.sha256B}")
                                    appendLine("Identical Bytes: ${res.isIdenticalBytes}")
                                    appendLine("Added: ${res.addedLines}, Removed: ${res.removedLines}, Equal: ${res.unchangedLines}")
                                    res.diffLines.take(200).forEach { dl ->
                                        val sym = when (dl.type) {
                                            DiffLineType.ADDED -> "+"
                                            DiffLineType.REMOVED -> "-"
                                            DiffLineType.EQUAL -> " "
                                        }
                                        appendLine("$sym ${dl.content}")
                                    }
                                }
                                when (val out = onExportReport("Diff_${res.fileA.nameWithoutExtension}_vs_${res.fileB.nameWithoutExtension}.txt", report, false)) {
                                    is ToolResult.Success -> {
                                        exportSuccess = out.message
                                        exportError = null
                                        exportFile = out.outputFile ?: out.data
                                        onShowMessage(out.message)
                                    }
                                    is ToolResult.Error -> {
                                        exportError = out.message
                                        exportSuccess = null
                                        onShowMessage(out.message)
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                    ) {
                        Icon(Icons.Default.Difference, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export Diff Report (.txt)", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DiffLine(type: DiffLineType, text: String) {
    val bg = when (type) {
        DiffLineType.ADDED -> Color(0xFF10B981).copy(alpha = 0.15f)
        DiffLineType.REMOVED -> Color(0xFFEF4444).copy(alpha = 0.15f)
        DiffLineType.EQUAL -> Color.Transparent
    }
    val textColor = when (type) {
        DiffLineType.ADDED -> Color(0xFF10B981)
        DiffLineType.REMOVED -> Color(0xFFEF4444)
        DiffLineType.EQUAL -> MaterialTheme.colorScheme.onSurface
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(text, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = textColor)
    }
}

@Composable
fun FileIntegritySecurityPage(
    allFiles: List<FileItem>,
    onInspectSecurity: suspend (FileItem) -> ToolResult<DeveloperFileInspection>,
    onExportReport: suspend (String, String, Boolean) -> ToolResult<File>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val regularFiles = remember(allFiles) { allFiles.filter { !it.isDirectory } }
    var selectedFile by remember(regularFiles) { mutableStateOf(regularFiles.firstOrNull()) }
    var inspection by remember { mutableStateOf<DeveloperFileInspection?>(null) }
    var inspectError by remember { mutableStateOf<String?>(null) }
    var isCalculating by remember { mutableStateOf(false) }

    var expectedHashInput by remember { mutableStateOf("") }
    var verifyResult by remember { mutableStateOf<Boolean?>(null) }
    var exportSuccess by remember { mutableStateOf<String?>(null) }
    var exportError by remember { mutableStateOf<String?>(null) }
    var exportFile by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(selectedFile) {
        val target = selectedFile ?: return@LaunchedEffect
        isCalculating = true
        inspectError = null
        verifyResult = null
        when (val res = onInspectSecurity(target)) {
            is ToolResult.Success -> inspection = res.data
            is ToolResult.Error -> {
                inspection = null
                inspectError = res.message
            }
        }
        isCalculating = false
    }

    ToolPageLayout(
        title = "File Integrity Center",
        icon = Icons.Default.Security,
        iconBg = Color(0xFF10B981),
        subtitle = "Full-file SHA-256 / SHA-1 / MD5, magic bytes & permissions",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("file_integrity_page"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Selected Target File", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = primaryColor)
                        Text(selectedFile?.name ?: "No file selected", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(selectedFile?.path ?: "", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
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
                }
            }

            if (isCalculating) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Computing full-stream SHA-256, SHA-1, MD5...", fontSize = 12.sp)
                    }
                }
            }

            if (inspectError != null || exportSuccess != null || exportError != null) {
                item {
                    ToolOutputBanner(
                        successMessage = exportSuccess,
                        errorMessage = inspectError ?: exportError,
                        outputFile = exportFile,
                        onShowMessage = onShowMessage
                    )
                }
            }

            inspection?.let { info ->
                item {
                    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Cryptographic Checksums", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                GlassmorphicBadge(text = info.formattedSize, badgeColor = Color(0xFF10B981))
                            }
                            Text("SHA-256:\n${info.sha256}", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            Text("SHA-1:\n${info.sha1}", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            Text("MD5:\n${info.md5}", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            Text("Magic Signature: ${info.detectedSignature} (${info.magicBytesHex})", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Permissions: ${info.posixSummary}", fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }

                item {
                    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Verify Expected Checksum", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            OutlinedTextField(
                                value = expectedHashInput,
                                onValueChange = { expectedHashInput = it; verifyResult = null },
                                placeholder = { Text("Paste expected SHA-256, SHA-1, or MD5") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp)
                            )
                            Button(
                                onClick = {
                                    val clean = expectedHashInput.trim().lowercase()
                                    verifyResult = clean.isNotEmpty() && (
                                        clean == info.sha256.lowercase() ||
                                            clean == info.sha1.lowercase() ||
                                            clean == info.md5.lowercase()
                                        )
                                    onShowMessage(if (verifyResult == true) "Checksum matched!" else "Checksum mismatch!")
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                            ) {
                                Text("Verify Integrity")
                            }

                            verifyResult?.let { matched ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (matched) Icons.Default.CheckCircle else Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = if (matched) Color(0xFF10B981) else Color(0xFFEF4444)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        if (matched) "MATCH CONFIRMED: Authentic file digest." else "MISMATCH: Expected hash does not match file.",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (matched) Color(0xFF10B981) else Color(0xFFEF4444)
                                    )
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
                                    appendLine("LinkUp File Integrity & Security Report")
                                    appendLine("File: ${info.fileName}")
                                    appendLine("Path: ${info.fullPath}")
                                    appendLine("Size: ${info.formattedSize} (${info.sizeBytes} bytes)")
                                    appendLine("SHA-256: ${info.sha256}")
                                    appendLine("SHA-1: ${info.sha1}")
                                    appendLine("MD5: ${info.md5}")
                                    appendLine("Signature: ${info.detectedSignature} [${info.magicBytesHex}]")
                                    appendLine("Permissions: ${info.posixSummary}")
                                    verifyResult?.let { appendLine("Expected Hash Check Passed: $it") }
                                }
                                when (val out = onExportReport("Integrity_${info.fileName}.txt", report, false)) {
                                    is ToolResult.Success -> {
                                        exportSuccess = out.message
                                        exportError = null
                                        exportFile = out.outputFile ?: out.data
                                        onShowMessage(out.message)
                                    }
                                    is ToolResult.Error -> {
                                        exportError = out.message
                                        exportSuccess = null
                                        onShowMessage(out.message)
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                    ) {
                        Icon(Icons.Default.Description, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export Security Audit Report", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
