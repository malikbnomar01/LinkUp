package com.example.ui.screens.toolpages

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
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
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.processing.DuplicateGroupResult
import com.example.data.processing.FileUtilityEngine
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.GlassmorphicLabel
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import kotlinx.coroutines.launch

enum class CleanerMode {
    LARGE_FILES,
    DUPLICATE_ENTRIES
}

/**
 * Storage cleaner utility page backed by real file size filtering and SHA-256 duplicate scanning.
 */
@Composable
fun CleanerUtilityPage(
    allFiles: List<FileItem>,
    onDeleteFiles: (List<FileItem>) -> Unit,
    onBack: () -> Unit,
    initialMode: CleanerMode = CleanerMode.LARGE_FILES,
    onScanDuplicates: (suspend () -> List<DuplicateGroupResult>)? = null,
    onOpenFile: (FileItem) -> Unit = {},
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val coroutineScope = rememberCoroutineScope()
    val fallbackUtilityEngine = remember { FileUtilityEngine() }

    var activeMode by remember { mutableStateOf(initialMode) }
    var minSizeThresholdMb by remember { mutableIntStateOf(10) }
    var isScanning by remember { mutableStateOf(false) }
    val selectedItemIds = remember { mutableStateListOf<String>() }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    val duplicateGroups = remember { mutableStateListOf<DuplicateGroupResult>() }
    var scanNonce by remember { mutableIntStateOf(0) }

    val baseLargeFiles = remember(allFiles, minSizeThresholdMb) {
        val minBytes = minSizeThresholdMb.toLong() * 1024L * 1024L
        allFiles.filter { !it.isDirectory && it.sizeBytes >= minBytes }
            .sortedByDescending { it.sizeBytes }
    }
    val largeFiles = remember(baseLargeFiles, externalSearchQuery, externalTypeFilter) {
        baseLargeFiles.filter { UnifiedSearchMatcher.matchesFileItem(it, externalSearchQuery, externalTypeFilter) }
    }

    LaunchedEffect(allFiles, activeMode, scanNonce) {
        if (activeMode == CleanerMode.DUPLICATE_ENTRIES) {
            isScanning = true
            val found = if (onScanDuplicates != null) {
                onScanDuplicates()
            } else {
                fallbackUtilityEngine.findExactDuplicates(allFiles)
            }
            duplicateGroups.clear()
            duplicateGroups.addAll(found)
            isScanning = false
        }
    }

    val filteredDuplicateGroups = remember(duplicateGroups.size, duplicateGroups.toList(), externalSearchQuery, externalTypeFilter) {
        if (externalSearchQuery.isBlank() && externalTypeFilter == UnifiedSearchTypeFilter.ALL) {
            duplicateGroups.toList()
        } else {
            duplicateGroups.filter { group ->
                group.files.any { UnifiedSearchMatcher.matchesFileItem(it, externalSearchQuery, externalTypeFilter) }
            }
        }
    }

    val duplicateExtraFiles = remember(filteredDuplicateGroups) {
        filteredDuplicateGroups.flatMap { group -> group.files.drop(1) }
    }

    val activeDisplayFiles = when (activeMode) {
        CleanerMode.LARGE_FILES -> largeFiles
        CleanerMode.DUPLICATE_ENTRIES -> duplicateExtraFiles
    }

    val selectedFiles = activeDisplayFiles.filter { it.id in selectedItemIds }
    val selectedBytesSum = selectedFiles.sumOf { it.sizeBytes }

    fun triggerRescan() {
        selectedItemIds.clear()
        if (activeMode == CleanerMode.DUPLICATE_ENTRIES) {
            scanNonce++
        } else {
            coroutineScope.launch {
                isScanning = true
                val found = if (onScanDuplicates != null) {
                    onScanDuplicates()
                } else {
                    fallbackUtilityEngine.findExactDuplicates(allFiles)
                }
                duplicateGroups.clear()
                duplicateGroups.addAll(found)
                isScanning = false
            }
        }
    }

    ToolPageLayout(
        title = "Storage Cleaner Utility",
        subtitle = "Real large files & SHA-256 exact duplicate scan",
        icon = Icons.Default.CleaningServices,
        iconBg = Color(0xFFF59E0B),
        onBack = onBack,
        actions = {
            IconButton(onClick = { triggerRescan() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Rescan", tint = MaterialTheme.colorScheme.onSurface)
            }
        },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TabRow(
                selectedTabIndex = if (activeMode == CleanerMode.LARGE_FILES) 0 else 1,
                containerColor = if (isDark) Color(0xFF0F1E33) else Color(0xFFFFFFFF).copy(alpha = 0.30f),
                contentColor = primaryAccent,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .border(
                        1.dp,
                        if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFFFFFFF).copy(alpha = 0.85f),
                        RoundedCornerShape(12.dp)
                    )
            ) {
                Tab(
                    selected = activeMode == CleanerMode.LARGE_FILES,
                    onClick = {
                        activeMode = CleanerMode.LARGE_FILES
                        selectedItemIds.clear()
                    },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.DriveFileMove, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Large Files (${largeFiles.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                )
                Tab(
                    selected = activeMode == CleanerMode.DUPLICATE_ENTRIES,
                    onClick = {
                        activeMode = CleanerMode.DUPLICATE_ENTRIES
                        selectedItemIds.clear()
                    },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Duplicates (${duplicateGroups.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                )
            }

            if (activeMode == CleanerMode.LARGE_FILES) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Min Size:", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    listOf(5, 10, 25, 50, 100).forEach { sizeMb ->
                        GlassmorphicLabel(
                            text = ">${sizeMb}MB",
                            isSelected = minSizeThresholdMb == sizeMb,
                            accentColor = Color(0xFFF59E0B),
                            shape = RoundedCornerShape(8.dp),
                            fontSize = 11.sp,
                            horizontalPadding = 8.dp,
                            verticalPadding = 4.dp,
                            onClick = {
                                minSizeThresholdMb = sizeMb
                                selectedItemIds.clear()
                            }
                        )
                    }
                }
            } else {
                val reclaimable = duplicateGroups.sumOf { it.fileSizeBytes * (it.files.size - 1) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${duplicateGroups.size} SHA-256 groups (${StorageDevice.formatBytes(reclaimable)} extra)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (duplicateExtraFiles.isNotEmpty()) {
                        GlassmorphicLabel(
                            text = "Select Extra Copies",
                            accentColor = Color(0xFF10B981),
                            shape = RoundedCornerShape(8.dp),
                            fontSize = 11.sp,
                            horizontalPadding = 8.dp,
                            verticalPadding = 4.dp,
                            leadingIcon = {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(14.dp))
                            },
                            onClick = {
                                selectedItemIds.clear()
                                selectedItemIds.addAll(duplicateExtraFiles.map { it.id })
                            }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${selectedItemIds.size} of ${activeDisplayFiles.size} selected",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (selectedBytesSum > 0) {
                        Spacer(modifier = Modifier.width(6.dp))
                        GlassmorphicBadge(
                            text = "${StorageDevice.formatBytes(selectedBytesSum)} to free",
                            badgeColor = Color(0xFFEF4444),
                            isDark = isDark,
                            fontSize = 10.sp
                        )
                    }
                }

                if (activeDisplayFiles.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            if (selectedItemIds.size == activeDisplayFiles.size) {
                                selectedItemIds.clear()
                            } else {
                                selectedItemIds.clear()
                                selectedItemIds.addAll(activeDisplayFiles.map { it.id })
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = if (selectedItemIds.size == activeDisplayFiles.size) Icons.Default.Deselect else Icons.Default.SelectAll,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (selectedItemIds.size == activeDisplayFiles.size) "Deselect All" else "Select All", fontSize = 11.sp)
                    }
                }
            }

            if (isScanning) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = primaryAccent, modifier = Modifier.size(36.dp))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Computing SHA-256 digests across indexed files...", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else if (activeDisplayFiles.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val hasSourceItems = if (activeMode == CleanerMode.LARGE_FILES) baseLargeFiles.isNotEmpty() else duplicateGroups.isNotEmpty()
                    if (hasSourceItems && (externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL)) {
                        UnifiedSearchEmptyState(
                            query = externalSearchQuery,
                            onClearSearch = if (externalSearchQuery.isNotBlank()) onClearExternalSearch else null,
                            testTag = "cleaner_search_empty_state"
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF10B981),
                                modifier = Modifier.size(54.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (activeMode == CleanerMode.LARGE_FILES) "No files above ${minSizeThresholdMb}MB" else "No exact SHA-256 duplicates detected",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (allFiles.isEmpty()) "Grant storage permission and rescan your device to analyze files." else "No redundant items matched this filter.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else if (activeMode == CleanerMode.DUPLICATE_ENTRIES) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("cleaner_items_list"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredDuplicateGroups, key = { it.sha256Hash }) { group ->
                        val keepFile = group.files.first()
                        val copies = group.files.drop(1)
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isDark) Color(0xFF112136) else Color(0xFFFFFFFF).copy(alpha = 0.85f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${group.files.size} copies • ${StorageDevice.formatBytes(group.fileSizeBytes)} each",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = primaryAccent
                                    )
                                    Text(
                                        text = "SHA-256: ${group.sha256Hash.take(12)}…",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "Keep: ${keepFile.name} (${keepFile.parentDirectory})",
                                    fontSize = 11.sp,
                                    color = Color(0xFF10B981),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                copies.forEach { dup ->
                                    val isSel = dup.id in selectedItemIds
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isSel) primaryAccent.copy(alpha = 0.12f) else Color.Transparent)
                                            .clickable {
                                                if (isSel) selectedItemIds.remove(dup.id) else selectedItemIds.add(dup.id)
                                            }
                                            .padding(vertical = 4.dp, horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = isSel,
                                            onCheckedChange = { checked ->
                                                if (checked) selectedItemIds.add(dup.id) else selectedItemIds.remove(dup.id)
                                            },
                                            colors = CheckboxDefaults.colors(checkedColor = primaryAccent)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(dup.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(dup.path, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        TextButton(onClick = { onOpenFile(dup) }) {
                                            Text("Open", fontSize = 10.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("cleaner_items_list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(largeFiles, key = { it.id }) { file ->
                        val isSelected = file.id in selectedItemIds

                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) primaryAccent.copy(alpha = 0.12f)
                                else if (isDark) Color(0xFF112136) else Color(0xFFFFFFFF).copy(alpha = 0.85f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .border(
                                    width = if (isSelected) 1.2.dp else 0.8.dp,
                                    color = if (isSelected) primaryAccent
                                    else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.4f) else Color(0xFFD4E9F8),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    if (isSelected) selectedItemIds.remove(file.id)
                                    else selectedItemIds.add(file.id)
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { checked ->
                                        if (checked) selectedItemIds.add(file.id)
                                        else selectedItemIds.remove(file.id)
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = primaryAccent)
                                )

                                Spacer(modifier = Modifier.width(6.dp))

                                val (icon, iconColor) = when (file.category) {
                                    FileCategory.IMAGES -> Icons.Default.Image to Color(0xFF10B981)
                                    FileCategory.VIDEOS -> Icons.Default.Movie to Color(0xFF8B5CF6)
                                    FileCategory.AUDIO -> Icons.Default.MusicNote to Color(0xFFF59E0B)
                                    FileCategory.DOCUMENTS, FileCategory.PDF -> Icons.Default.Description to Color(0xFF0284C7)
                                    FileCategory.ARCHIVES -> Icons.Default.FolderZip to Color(0xFFEC4899)
                                    else -> Icons.Default.InsertDriveFile to Color(0xFF64748B)
                                }

                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(iconColor.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(20.dp))
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = file.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = file.path,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = file.formattedSize,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (file.sizeBytes >= 50 * 1024 * 1024) Color(0xFFEF4444) else primaryAccent
                                    )
                                    TextButton(
                                        onClick = { onOpenFile(file) },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                    ) {
                                        Text("Open", fontSize = 10.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = selectedItemIds.isNotEmpty()) {
                Button(
                    onClick = { showDeleteConfirmDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("delete_selected_button")
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Delete ${selectedItemIds.size} Files (Free ${StorageDevice.formatBytes(selectedBytesSum)})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }

    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFEF4444))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Move Selected Files to Trash?", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text(
                    text = "${selectedFiles.size} item(s) (${StorageDevice.formatBytes(selectedBytesSum)}) will be moved to Trash. You can restore or permanently delete them later.",
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteFiles(selectedFiles)
                        selectedItemIds.clear()
                        showDeleteConfirmDialog = false
                        scanNonce++
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text("Move to Trash")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
