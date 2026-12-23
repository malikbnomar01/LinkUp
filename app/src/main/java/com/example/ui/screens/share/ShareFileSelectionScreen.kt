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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.StorageScannerEngine
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.share.LinkUpShareManager
import com.example.share.model.FileManifestItem
import com.example.share.util.ShareSoundManager
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import java.io.File
import java.util.UUID

enum class ShareFileFilter(val label: String) {
    ALL("All"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    MUSIC("Music"),
    DOCUMENTS("Documents"),
    APKS("APKs"),
    DOWNLOADS("Downloads"),
    OTHER("Other")
}

@Composable
fun ShareFileSelectionScreen(
    shareManager: LinkUpShareManager,
    availableLocalFiles: List<FileItem>,
    onRequestStoragePermission: () -> Unit = {},
    modifier: Modifier = Modifier,
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    isRemoteMode: Boolean = false
) {
    val context = LocalContext.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val isGolden = com.example.ui.theme.LocalIsGoldenTheme.current
    val primaryAccent = if (isGolden) com.example.ui.theme.GoldenPrimary else if (isDark) DarkElectricBlue else LightPrimaryBlue
    val onPrimaryAccent = if (isGolden) Color(0xFF111111) else Color.White

    val selectedItems by shareManager.selectedFiles.collectAsState()
    var selectedFilter by remember { mutableStateOf(ShareFileFilter.ALL) }

    val regularFiles = remember(availableLocalFiles) {
        availableLocalFiles.filter { !it.isDirectory }
    }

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
                            if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                            if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                        }
                    }
                    val mime = context.contentResolver.getType(uri)
                        ?: StorageScannerEngine.detectMimeType(displayName, StorageScannerEngine.extractExtension(displayName), null)
                    FileManifestItem(
                        fileId = UUID.randomUUID().toString(),
                        fileName = displayName,
                        declaredSizeBytes = size,
                        mimeType = mime,
                        localUriString = uri.toString()
                    )
                } catch (_: Exception) {
                    null
                }
            }
            val combined = (selectedItems + newItems).distinctBy {
                it.localUriString ?: it.localFilePath ?: "${it.fileName}_${it.declaredSizeBytes}"
            }
            shareManager.setSelectedFiles(combined)
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            shareManager.addFolderFromTreeUri(treeUri)
        }
    }

    val totalBytes = selectedItems.sumOf { it.declaredSizeBytes }
    val formattedTotalSize = remember(totalBytes) {
        com.example.share.model.ShareFormatters.formatBytes(totalBytes)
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
                .padding(bottom = 10.dp)
                .border(
                    1.dp,
                    if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.4f) else Color(0xFFE2E8F0),
                    RoundedCornerShape(14.dp)
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = if (isRemoteMode) 6.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (isRemoteMode) {
                                "${selectedItems.size} • $formattedTotalSize"
                            } else if (selectedItems.isEmpty()) {
                                "Select Files"
                            } else {
                                "${selectedItems.size} Selected"
                            },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (!isRemoteMode && selectedItems.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "($formattedTotalSize)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryAccent
                            )
                        }
                    }
                    if (!isRemoteMode) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${regularFiles.size} accessible files on device",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (isRemoteMode) {
                        IconButton(
                            onClick = { safPickerLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("saf_pick_button")
                        ) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = "Add files",
                                tint = primaryAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = { folderPickerLauncher.launch(null) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("saf_pick_folder_button")
                        ) {
                            Icon(Icons.Default.FolderZip, contentDescription = "Add Folder", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Folder", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }

                        OutlinedButton(
                            onClick = { safPickerLauncher.launch(arrayOf("*/*")) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("saf_pick_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Files", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (selectedItems.isNotEmpty()) {
                        IconButton(
                            onClick = { shareManager.clearSelectedFiles() },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("clear_selection_button")
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Clear selected files",
                                tint = Color(0xFFEF4444),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Top Filter Chips: All, Images, Videos, Music, Documents, APKs, Downloads, Other
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp)
                .testTag("share_file_filter_row"),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(ShareFileFilter.entries) { filter ->
                val count = remember(regularFiles, filter) {
                    if (filter == ShareFileFilter.ALL) regularFiles.size
                    else regularFiles.count { matchesShareFilter(it, filter) }
                }
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { selectedFilter = filter },
                    label = { Text("${filter.label} ($count)", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = primaryAccent,
                        selectedLabelColor = onPrimaryAccent
                    ),
                    modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                )
            }
        }

        val filteredLocalFiles = remember(regularFiles, selectedFilter, externalSearchQuery, externalTypeFilter) {
            regularFiles.filter { file ->
                (selectedFilter == ShareFileFilter.ALL || matchesShareFilter(file, selectedFilter)) &&
                    UnifiedSearchMatcher.matchesFileItem(file, externalSearchQuery, externalTypeFilter)
            }
        }
        val pickedUriItems = remember(selectedItems, externalSearchQuery) {
            selectedItems.filter {
                it.localUriString != null && UnifiedSearchMatcher.matchesQuery(it.fileName, externalSearchQuery)
            }
        }

        // File List
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // SAF Picked Files
            if (pickedUriItems.isNotEmpty()) {
                if (!isRemoteMode) {
                    item {
                        Text(
                            text = "Picked via System Browser",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryAccent
                        )
                    }
                }
                items(pickedUriItems, key = { it.fileId }) { item ->
                    SelectedManifestItemRow(
                        item = item,
                        isDark = isDark,
                        onRemove = { shareManager.removeSelectedFile(item.fileId) }
                    )
                }
            }

            // Local Files Header (hidden in minimal Remote Share selection mode)
            if (!isRemoteMode) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${selectedFilter.label} Files",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        if (filteredLocalFiles.isNotEmpty()) {
                            TextButton(
                                onClick = {
                                    val existingKeys = selectedItems.mapTo(HashSet()) {
                                        it.localFilePath ?: it.localUriString ?: it.fileId
                                    }
                                    val added = filteredLocalFiles.filter { f ->
                                        f.path !in existingKeys && f.id !in existingKeys
                                    }.map { it.toManifestItem() }
                                    shareManager.setSelectedFiles(selectedItems + added)
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Select All", fontSize = 11.sp, color = primaryAccent)
                            }
                        }
                    }
                }
            }

            if (filteredLocalFiles.isEmpty()) {
                item {
                    if (externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL) {
                        UnifiedSearchEmptyState(
                            query = externalSearchQuery,
                            onClearSearch = onClearExternalSearch
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.InsertDriveFile,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    text = if (isRemoteMode) "No files" else "No ${selectedFilter.label.lowercase()} files found",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (!isRemoteMode) {
                                    Text(
                                        text = "Use Browse above to pick any file, or grant storage access to scan device folders.",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (regularFiles.isEmpty()) {
                                    OutlinedButton(
                                        onClick = onRequestStoragePermission,
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text(if (isRemoteMode) "Allow Access" else "Grant Storage Permission", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                items(filteredLocalFiles, key = { it.path }) { file ->
                    val isSelected = selectedItems.any {
                        it.fileId == file.id || (it.localFilePath != null && it.localFilePath == file.path)
                    }
                    LocalFileSelectableRow(
                        file = file,
                        isSelected = isSelected,
                        isDark = isDark,
                        minimalInfo = isRemoteMode,
                        onToggle = {
                            ShareSoundManager.playClick()
                            if (isSelected) {
                                shareManager.setSelectedFiles(
                                    selectedItems.filterNot {
                                        it.fileId == file.id || (it.localFilePath != null && it.localFilePath == file.path)
                                    }
                                )
                            } else {
                                shareManager.setSelectedFiles(selectedItems + file.toManifestItem())
                            }
                        }
                    )
                }
            }
        }

        // Bottom Send Button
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
                .height(50.dp)
                .testTag("continue_selection_btn")
        ) {
            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isRemoteMode) {
                    "Send"
                } else if (selectedItems.isNotEmpty()) {
                    "Send (${selectedItems.size} • $formattedTotalSize)"
                } else {
                    "Select Files to Send"
                },
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun matchesShareFilter(file: FileItem, filter: ShareFileFilter): Boolean {
    return when (filter) {
        ShareFileFilter.ALL -> true
        ShareFileFilter.IMAGES -> file.category == FileCategory.IMAGES
        ShareFileFilter.VIDEOS -> file.category == FileCategory.VIDEOS
        ShareFileFilter.MUSIC -> file.category == FileCategory.AUDIO
        ShareFileFilter.DOCUMENTS -> file.category == FileCategory.DOCUMENTS ||
            file.category == FileCategory.PDF ||
            file.category == FileCategory.NOTES
        ShareFileFilter.APKS -> file.category == FileCategory.APK ||
            file.category == FileCategory.APPLICATIONS ||
            file.name.endsWith(".apk", ignoreCase = true)
        ShareFileFilter.DOWNLOADS -> file.category == FileCategory.DOWNLOADS ||
            StorageScannerEngine.isInDownloadsFolder(file.path)
        ShareFileFilter.OTHER -> file.category != FileCategory.IMAGES &&
            file.category != FileCategory.VIDEOS &&
            file.category != FileCategory.AUDIO &&
            file.category != FileCategory.DOCUMENTS &&
            file.category != FileCategory.PDF &&
            file.category != FileCategory.NOTES &&
            file.category != FileCategory.APK &&
            file.category != FileCategory.APPLICATIONS &&
            !file.name.endsWith(".apk", ignoreCase = true) &&
            file.category != FileCategory.DOWNLOADS &&
            !StorageScannerEngine.isInDownloadsFolder(file.path)
    }
}

private fun FileItem.toManifestItem(): FileManifestItem {
    val resolvedMime = mimeType.takeIf { it.isNotBlank() && it != "*/*" }
        ?: StorageScannerEngine.detectMimeType(name, extension, null)
    val f = File(path)
    return FileManifestItem(
        fileId = id,
        fileName = name,
        declaredSizeBytes = if (sizeBytes > 0L) sizeBytes else if (f.exists()) f.length() else 0L,
        mimeType = resolvedMime,
        localFilePath = path.takeIf { it.isNotBlank() },
        localUriString = contentUriString
    )
}

@Composable
fun LocalFileSelectableRow(
    file: FileItem,
    isSelected: Boolean,
    isDark: Boolean,
    minimalInfo: Boolean = false,
    onToggle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(
            alpha = if (isSelected) (if (isDark) 0.85f else 0.95f) else (if (isDark) 0.6f else 0.75f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .border(
                1.dp,
                if (isSelected) Color(0xFF2563EB) else (if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.4f) else Color(0xFFE2E8F0)),
                RoundedCornerShape(12.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggle() },
                colors = CheckboxDefaults.colors(checkedColor = Color(0xFF2563EB))
            )

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(getCategoryColor(file.category).copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = getCategoryIcon(file.category),
                    contentDescription = null,
                    tint = getCategoryColor(file.category),
                    modifier = Modifier.size(20.dp)
                )
                if (file.category == FileCategory.IMAGES || file.category == FileCategory.VIDEOS) {
                    val model: Any = file.contentUriString?.let { Uri.parse(it) } ?: File(file.path)
                    AsyncImage(
                        model = model,
                        contentDescription = file.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp))
                    )
                }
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
                if (minimalInfo) {
                    Text(
                        text = file.formattedSize,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    val typeTag = file.extension.uppercase().ifBlank { file.category.displayName }
                    val dateStr = remember(file.modifiedTime) {
                        java.text.SimpleDateFormat("MMM dd, yyyy", java.util.Locale.getDefault())
                            .format(java.util.Date(file.modifiedTime))
                    }
                    Text(
                        text = "$typeTag • ${file.formattedSize} • $dateStr",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.formattedSize,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Remove file", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
            }
        }
    }
}

private fun getCategoryIcon(category: FileCategory): ImageVector {
    return when (category) {
        FileCategory.IMAGES -> Icons.Default.Image
        FileCategory.VIDEOS -> Icons.Default.Movie
        FileCategory.AUDIO -> Icons.Default.Audiotrack
        FileCategory.DOCUMENTS, FileCategory.PDF, FileCategory.NOTES -> Icons.Default.Description
        FileCategory.DOWNLOADS -> Icons.Default.Download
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
        FileCategory.DOWNLOADS -> Color(0xFF0EA5E9)
        FileCategory.ARCHIVES -> Color(0xFFF59E0B)
        FileCategory.APK, FileCategory.APPLICATIONS -> Color(0xFF22C55E)
        else -> Color(0xFF6B7280)
    }
}
