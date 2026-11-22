package com.example.ui.screens.premium.tools

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.model.StorageSource
import com.example.data.processing.DuplicateGroupResult
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import kotlinx.coroutines.launch

@Composable
fun AdvancedStorageAnalyzerScreen(
    devices: List<StorageDevice>,
    allFiles: List<FileItem>,
    categorySizes: Map<FileCategory, Long> = emptyMap(),
    onRescan: () -> Unit = {},
    onScanDuplicates: suspend () -> List<DuplicateGroupResult> = { emptyList() },
    onDeleteFiles: (List<FileItem>) -> Unit = {},
    onOpenFile: (FileItem) -> Unit = {},
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val localDevice = devices.firstOrNull { it.source == StorageSource.LOCAL } ?: devices.firstOrNull()
    val totalBytes = localDevice?.totalBytes ?: 0L
    val freeBytes = localDevice?.freeBytes ?: 0L
    val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
    val usedRatio = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    var isScanning by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf("Dupli") }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }

    val duplicates = remember { mutableStateListOf<DuplicateGroupResult>() }
    val filesToDelete = remember { mutableStateListOf<FileItem>() }

    LaunchedEffect(allFiles.size) {
        isScanning = true
        val found = onScanDuplicates()
        duplicates.clear()
        duplicates.addAll(found)
        isScanning = false
    }

    val realCategoryBreakdown = remember(allFiles, categorySizes) {
        val computed = if (categorySizes.isNotEmpty()) {
            categorySizes
        } else {
            allFiles.filter { !it.isDirectory }.groupBy { it.category }.mapValues { (_, list) -> list.sumOf { it.sizeBytes } }
        }
        listOf(
            Triple("Images", computed[FileCategory.IMAGES] ?: 0L, Color(0xFF10B981)),
            Triple("Videos", computed[FileCategory.VIDEOS] ?: 0L, Color(0xFFF43F5E)),
            Triple("Documents & PDF", (computed[FileCategory.DOCUMENTS] ?: 0L) + (computed[FileCategory.PDF] ?: 0L), Color(0xFF3B82F6)),
            Triple("Archives", computed[FileCategory.ARCHIVES] ?: 0L, Color(0xFF8B5CF6)),
            Triple("Audio", computed[FileCategory.AUDIO] ?: 0L, Color(0xFFF59E0B)),
            Triple("APK & Other", (computed[FileCategory.APK] ?: 0L) + (computed[FileCategory.OTHER] ?: 0L) + (computed[FileCategory.DOWNLOADS] ?: 0L), Color(0xFF64748B))
        )
    }

    val largeFiles = remember(allFiles) {
        allFiles.filter { !it.isDirectory }.sortedByDescending { it.sizeBytes }.take(20)
    }

    ToolPageLayout(
        title = "Storage Analyzer",
        icon = Icons.Default.PieChart,
        iconBg = Color(0xFF0284C7),
        subtitle = "Real disk usage, SHA-256 duplicate discovery & largest files",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("advanced_storage_analyzer_screen"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Storage, contentDescription = null, tint = primaryColor)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(localDevice?.volumeLabel?.ifBlank { localDevice.source.displayName } ?: "Internal Storage", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                            GlassmorphicBadge(text = "${StorageDevice.formatBytes(freeBytes)} Free", badgeColor = Color(0xFF10B981))
                        }

                        LinearProgressIndicator(
                            progress = { usedRatio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape),
                            color = if (usedRatio > 0.85f) Color(0xFFEF4444) else primaryColor,
                            trackColor = primaryColor.copy(alpha = 0.2f)
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Used: ${StorageDevice.formatBytes(usedBytes)} (${(usedRatio * 100).toInt()}%)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Total: ${StorageDevice.formatBytes(totalBytes)}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${allFiles.count { !it.isDirectory }} files indexed", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedButton(
                                onClick = {
                                    onRescan()
                                    isScanning = true
                                    scope.launch {
                                        val found = onScanDuplicates()
                                        duplicates.clear()
                                        duplicates.addAll(found)
                                        isScanning = false
                                        onShowMessage("Storage & SHA-256 duplicate scan complete")
                                    }
                                },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isScanning) "Scanning..." else "Re-scan", fontSize = 11.sp)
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
                        Text("Indexed Category Usage", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)

                        realCategoryBreakdown.chunked(2).forEach { row ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { (cat, bytes, col) ->
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(col.copy(alpha = 0.12f))
                                            .padding(8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(col))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(cat, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text(StorageDevice.formatBytes(bytes), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = col)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Duplicates (${duplicates.size})", "Largest Files (${largeFiles.size})").forEach { tabName ->
                        val isSel = selectedTab.startsWith(tabName.take(5))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) primaryColor else primaryColor.copy(alpha = 0.1f))
                                .clickable { selectedTab = tabName }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(tabName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (isSel) Color.White else primaryColor)
                        }
                    }
                }
            }

            if (selectedTab.startsWith("Dupli")) {
                if (duplicates.isEmpty()) {
                    item {
                        Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = if (isScanning) "Hashing candidate files with SHA-256..." else "0 exact SHA-256 duplicates found across your accessible storage.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(duplicates, key = { it.sha256Hash + it.files.first().path }) { group ->
                        val original = group.files.first()
                        val copies = group.files.drop(1)
                        Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("SHA-256: ${group.sha256Hash.take(12)}...", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
                                    GlassmorphicBadge(text = "${StorageDevice.formatBytes(group.fileSizeBytes)} each", badgeColor = primaryColor)
                                }
                                Text("Keep: ${original.path}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                copies.forEach { dup ->
                                    val isChecked = filesToDelete.any { it.path == dup.path }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = isChecked,
                                            onCheckedChange = { chk ->
                                                if (chk) filesToDelete.add(dup) else filesToDelete.removeAll { it.path == dup.path }
                                            },
                                            colors = CheckboxDefaults.colors(checkedColor = Color(0xFFEF4444))
                                        )
                                        Text(
                                            text = "Duplicate: ${dup.name}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isChecked) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(onClick = { onOpenFile(dup) }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Default.OpenInNew, contentDescription = "Open duplicate", modifier = Modifier.size(14.dp), tint = primaryColor)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (filesToDelete.isNotEmpty()) {
                        item {
                            Button(
                                onClick = { showDeleteConfirmDialog = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("confirm_delete_duplicates_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Delete ${filesToDelete.size} Selected (${StorageDevice.formatBytes(filesToDelete.sumOf { it.sizeBytes })})")
                            }
                        }
                    }
                }
            } else {
                items(largeFiles, key = { it.path }) { lf ->
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenFile(lf) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(lf.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${lf.category.name} • ${lf.parentDirectory.ifBlank { lf.path }}",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            GlassmorphicBadge(text = lf.formattedSize, badgeColor = Color(0xFFF43F5E))
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = { Text("Move to Trash?", fontWeight = FontWeight.Bold) },
            text = {
                Text("Move ${filesToDelete.size} verified duplicate file(s) to Trash?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirmDialog = false
                        val targets = filesToDelete.toList()
                        onDeleteFiles(targets)
                        filesToDelete.clear()
                        scope.launch {
                            val updated = onScanDuplicates()
                            duplicates.clear()
                            duplicates.addAll(updated)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text("Move to Trash")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) { Text("Cancel") }
            }
        )
    }
}
