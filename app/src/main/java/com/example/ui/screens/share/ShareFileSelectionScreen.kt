package com.example.ui.screens.share

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.share.LinkUpShareManager
import com.example.share.model.FileManifestItem
import com.example.share.util.ShareSoundManager
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import java.io.File
import java.util.UUID

@Composable
fun ShareFileSelectionScreen(
    shareManager: LinkUpShareManager,
    availableLocalFiles: List<FileItem>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    val selectedItems by shareManager.selectedFiles.collectAsState()
    var selectedCategoryFilter by remember { mutableStateOf<FileCategory?>(null) }

    // Storage Access Framework Launcher
    val safPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val newItems = uris.mapNotNull { uri ->
                try {
                    var displayName = "file_${System.currentTimeMillis()}"
                    var size = 0L
                    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                            if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                        }
                    }
                    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    FileManifestItem(
                        fileId = UUID.randomUUID().toString(),
                        fileName = displayName,
                        declaredSizeBytes = size,
                        mimeType = mime,
                        localUriString = uri.toString()
                    )
                } catch (e: Exception) {
                    null
                }
            }
            val combined = (selectedItems + newItems).distinctBy { it.fileName + it.declaredSizeBytes }
            shareManager.setSelectedFiles(combined)
        }
    }

    val totalBytes = selectedItems.sumOf { it.declaredSizeBytes }
    val formattedTotalSize = remember(totalBytes) {
        val kb = totalBytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        when {
            gb >= 1.0 -> String.format("%.2f GB", gb)
            mb >= 1.0 -> String.format("%.1f MB", mb)
            kb >= 1.0 -> String.format("%.1f KB", kb)
            else -> "$totalBytes B"
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("share_file_selection_screen")
    ) {
        // Selection Summary Header Banner
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f),
            tonalElevation = 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .border(
                    1.dp,
                    if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.4f) else Color(0xFFE2E8F0),
                    RoundedCornerShape(14.dp)
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (selectedItems.isEmpty()) "Select Files" else "${selectedItems.size} Selected",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (selectedItems.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "($formattedTotalSize)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryAccent
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "All file formats",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { safPickerLauncher.launch(arrayOf("*/*")) },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("saf_pick_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Browse", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    if (selectedItems.isNotEmpty()) {
                        IconButton(
                            onClick = { shareManager.clearSelectedFiles() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Clear", tint = Color(0xFFEF4444), modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }

        // Quick Category Filter Chips
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                FilterChip(
                    selected = selectedCategoryFilter == null,
                    onClick = { selectedCategoryFilter = null },
                    label = { Text("All (${availableLocalFiles.size})", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = primaryAccent,
                        selectedLabelColor = Color.White
                    )
                )
            }
            val categories = listOf(
                Pair(FileCategory.IMAGES, "Images"),
                Pair(FileCategory.VIDEOS, "Videos"),
                Pair(FileCategory.AUDIO, "Audio"),
                Pair(FileCategory.DOCUMENTS, "Docs"),
                Pair(FileCategory.PDF, "PDF"),
                Pair(FileCategory.ARCHIVES, "Archives"),
                Pair(FileCategory.APK, "APKs")
            )
            items(categories) { pair ->
                val cat = pair.first
                val label = pair.second
                val count = availableLocalFiles.count {
                    when (cat) {
                        FileCategory.APK -> it.category == FileCategory.APK || it.category == FileCategory.APPLICATIONS
                        else -> it.category == cat
                    }
                }
                FilterChip(
                    selected = selectedCategoryFilter == cat,
                    onClick = {
                        selectedCategoryFilter = if (selectedCategoryFilter == cat) null else cat
                    },
                    label = { Text("$label ($count)", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = primaryAccent,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        val filteredLocalFiles = remember(availableLocalFiles, selectedCategoryFilter) {
            when (selectedCategoryFilter) {
                null -> availableLocalFiles
                FileCategory.APK -> availableLocalFiles.filter {
                    it.category == FileCategory.APK || it.category == FileCategory.APPLICATIONS
                }
                else -> availableLocalFiles.filter { it.category == selectedCategoryFilter }
            }
        }

        // List of Available Files with Toggle
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Section 1: Selected via SAF that might not be in standard directory
            if (selectedItems.any { it.localUriString != null }) {
                item {
                    Text(
                        text = "External SAF Picked Files",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryAccent
                    )
                }
                items(selectedItems.filter { it.localUriString != null }) { item ->
                    SelectedManifestItemRow(
                        item = item,
                        isDark = isDark,
                        onRemove = { shareManager.removeSelectedFile(item.fileId) }
                    )
                }
            }

            // Section 2: Local Files
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Device Storage Files",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    TextButton(
                        onClick = {
                            val allMapped = filteredLocalFiles.map { f ->
                                FileManifestItem(
                                    fileId = f.id,
                                    fileName = f.name,
                                    declaredSizeBytes = f.sizeBytes,
                                    mimeType = "application/octet-stream",
                                    localFilePath = f.path
                                )
                            }
                            shareManager.setSelectedFiles(allMapped)
                        }
                    ) {
                        Text("Select All", fontSize = 11.sp, color = primaryAccent)
                    }
                }
            }

            items(filteredLocalFiles) { file ->
                val isSelected = selectedItems.any { it.localFilePath == file.path || it.fileName == file.name }
                LocalFileSelectableRow(
                    file = file,
                    isSelected = isSelected,
                    isDark = isDark,
                    onToggle = {
                        ShareSoundManager.playClick()
                        if (isSelected) {
                            shareManager.setSelectedFiles(selectedItems.filterNot { it.localFilePath == file.path || it.fileName == file.name })
                        } else {
                            val newItem = FileManifestItem(
                                fileId = file.id,
                                fileName = file.name,
                                declaredSizeBytes = file.sizeBytes,
                                mimeType = "application/octet-stream",
                                localFilePath = file.path
                            )
                            shareManager.setSelectedFiles(selectedItems + newItem)
                        }
                    }
                )
            }
        }

        // Bottom Continue Button
        Button(
            onClick = {
                ShareSoundManager.playClick()
                shareManager.proceedToFileDestination()
            },
            enabled = selectedItems.isNotEmpty(),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 4.dp)
                .height(48.dp)
                .testTag("continue_selection_btn")
        ) {
            Text(
                text = if (selectedItems.isNotEmpty()) "Continue (${selectedItems.size} files • $formattedTotalSize)" else "Select Files to Continue",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun LocalFileSelectableRow(
    file: FileItem,
    isSelected: Boolean,
    isDark: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = if (isSelected) (if (isDark) 0.85f else 0.95f) else (if (isDark) 0.6f else 0.75f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .border(
                1.dp,
                if (isSelected) Color(0xFF2563EB) else (if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.4f) else Color(0xFFE2E8F0)),
                RoundedCornerShape(12.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(checkedColor = Color(0xFF2563EB))
            )

            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(getCategoryColor(file.category).copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = getCategoryIcon(file.category),
                    contentDescription = null,
                    tint = getCategoryColor(file.category),
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(2.dp))
                val dateStr = remember(file.modifiedTime) {
                    java.text.SimpleDateFormat("MMM dd, yyyy", java.util.Locale.getDefault()).format(java.util.Date(file.modifiedTime))
                }
                Text(
                    text = "${file.formattedSize} • $dateStr",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun SelectedManifestItemRow(
    item: FileManifestItem,
    isDark: Boolean,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.7f else 0.85f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF2563EB).copy(alpha = 0.5f), RoundedCornerShape(10.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.InsertDriveFile,
                contentDescription = null,
                tint = Color(0xFF2563EB),
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.fileName,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = item.formattedSize,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Remove", tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp))
            }
        }
    }
}

private fun getCategoryIcon(category: FileCategory): ImageVector {
    return when (category) {
        FileCategory.IMAGES -> Icons.Default.Image
        FileCategory.VIDEOS -> Icons.Default.Movie
        FileCategory.AUDIO -> Icons.Default.Audiotrack
        FileCategory.DOCUMENTS, FileCategory.PDF -> Icons.Default.Description
        FileCategory.ARCHIVES -> Icons.Default.FolderZip
        FileCategory.APK, FileCategory.APPLICATIONS -> Icons.Default.Android
        else -> Icons.Default.InsertDriveFile
    }
}

private fun getCategoryColor(category: FileCategory): Color {
    return when (category) {
        FileCategory.IMAGES -> Color(0xFF10B981)
        FileCategory.VIDEOS -> Color(0xFF8B5CF6)
        FileCategory.AUDIO -> Color(0xFFEC4899)
        FileCategory.DOCUMENTS -> Color(0xFF0284C7)
        FileCategory.PDF -> Color(0xFFEF4444)
        FileCategory.ARCHIVES -> Color(0xFFF59E0B)
        FileCategory.APK, FileCategory.APPLICATIONS -> Color(0xFF22C55E)
        else -> Color(0xFF6B7280)
    }
}
