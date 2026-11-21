package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.StorageScannerEngine
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageScanState
import com.example.data.model.StorageSource
import com.example.ui.components.FileItemGrid
import com.example.ui.components.FileItemRow
import com.example.ui.components.GlassmorphicLabel
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.glassmorphicSurface
import com.example.ui.theme.DarkCyan
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightCyan
import com.example.ui.theme.LightPrimaryBlue
import com.example.ui.viewmodel.FileSortBy
import com.example.ui.viewmodel.ViewMode
import com.example.util.LocalAppPreferences

@Composable
fun FilesScreen(
    currentSource: StorageSource,
    currentPath: String,
    files: List<FileItem>,
    viewMode: ViewMode,
    sortBy: FileSortBy,
    sortAscending: Boolean,
    selectedCategory: FileCategory,
    selectedFiles: Set<String>,
    isMultiSelectMode: Boolean,
    hasClipboard: Boolean,
    onSourceChange: (StorageSource) -> Unit,
    onNavigateTo: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onToggleViewMode: () -> Unit,
    onSortChange: (FileSortBy) -> Unit,
    onCategoryChange: (FileCategory) -> Unit,
    onFileClick: (FileItem) -> Unit,
    onFileLongClick: (FileItem) -> Unit,
    onFileFavoriteToggle: (FileItem) -> Unit,
    onFileMoreClick: (FileItem) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onDeleteSelected: () -> Unit,
    onCopySelected: () -> Unit,
    onCutSelected: () -> Unit,
    onPasteClipboard: () -> Unit,
    onCompressSelected: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onCreateTextFile: (String, String) -> Unit,
    hasStoragePermission: Boolean = true,
    onRequestStoragePermission: () -> Unit = {},
    onRefresh: () -> Unit = {},
    scanState: StorageScanState = StorageScanState(),
    showHiddenFiles: Boolean = false,
    onToggleHiddenFiles: () -> Unit = {},
    indexedFiles: List<FileItem> = emptyList(),
    onRescan: () -> Unit = onRefresh,
    folderFirstSorting: Boolean = true,
    confirmBeforeDelete: Boolean = true,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val visualPrefs = LocalAppPreferences.current
    val primaryAccent = visualPrefs.accentColor
    val cyanAccent = if (isDark) DarkCyan else LightCyan

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var newFileName by remember { mutableStateOf("") }
    var newFileContent by remember { mutableStateOf("") }
    var showSortMenu by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    val baseList = remember(selectedCategory, files, indexedFiles, showHiddenFiles) {
        val raw = if (selectedCategory == FileCategory.ALL) {
            files
        } else {
            val pool = indexedFiles.ifEmpty { files }
            when (selectedCategory) {
                FileCategory.DOWNLOADS -> pool.filter {
                    !it.isDirectory &&
                        (it.category == FileCategory.DOWNLOADS || StorageScannerEngine.isInDownloadsFolder(it.path))
                }
                FileCategory.DOCUMENTS -> pool.filter {
                    !it.isDirectory && (it.category == FileCategory.DOCUMENTS || it.category == FileCategory.PDF)
                }
                else -> pool.filter { !it.isDirectory && it.category == selectedCategory }
            }
        }
        if (showHiddenFiles) raw else raw.filter { !it.isHidden }
    }

    val filteredFiles = remember(baseList, sortBy, sortAscending, folderFirstSorting) {
        val itemComparator = Comparator<FileItem> { a, b ->
            if (folderFirstSorting && a.isDirectory != b.isDirectory) {
                return@Comparator if (a.isDirectory) -1 else 1
            }
            val cmp = when (sortBy) {
                FileSortBy.NAME -> a.name.compareTo(b.name, ignoreCase = true)
                FileSortBy.DATE -> a.modifiedTime.compareTo(b.modifiedTime)
                FileSortBy.SIZE -> a.sizeBytes.compareTo(b.sizeBytes)
                FileSortBy.TYPE -> a.extension.compareTo(b.extension, ignoreCase = true)
            }
            if (sortAscending) cmp else -cmp
        }
        baseList.sortedWith(itemComparator)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (!hasStoragePermission) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Storage Permission Required",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = "Grant full storage access to manage all files and folders on your phone.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
                            )
                        }
                        Button(
                            onClick = onRequestStoragePermission,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = primaryAccent,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(stringResource(R.string.action_grant), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            // A. Storage Source Selector Tabs
            StorageSourceSelector(
                currentSource = currentSource,
                onSourceChange = onSourceChange,
                primaryAccent = primaryAccent
            )

            // Category Filter Chips Bar
            val filterCategories = listOf(
                FileCategory.ALL,
                FileCategory.IMAGES,
                FileCategory.VIDEOS,
                FileCategory.AUDIO,
                FileCategory.DOCUMENTS,
                FileCategory.PDF,
                FileCategory.APK,
                FileCategory.ARCHIVES,
                FileCategory.APPLICATIONS,
                FileCategory.DOWNLOADS,
                FileCategory.OTHER
            )
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filterCategories) { cat ->
                    val isSelected = selectedCategory == cat
                    FilterChip(
                        selected = isSelected,
                        onClick = { onCategoryChange(cat) },
                        label = {
                            Text(
                                text = cat.displayName,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = primaryAccent,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("category_chip_${cat.name.lowercase()}")
                    )
                }
            }

            if (scanState.isScanning) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = scanState.statusMessage,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryAccent
                        )
                        Text(
                            text = "${scanState.discoveredFilesCount} files • ${scanState.discoveredFoldersCount} folders",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { scanState.progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = primaryAccent
                    )
                }
            }

            // Multi-Select Action Bar (if active)
            if (isMultiSelectMode) {
                MultiSelectActionBar(
                    selectedCount = selectedFiles.size,
                    onSelectAll = onSelectAll,
                    onClearSelection = onClearSelection,
                    onDeleteSelected = {
                        if (confirmBeforeDelete) {
                            showBatchDeleteConfirm = true
                        } else {
                            onDeleteSelected()
                        }
                    },
                    onCopySelected = onCopySelected,
                    onCutSelected = onCutSelected,
                    onCompressSelected = onCompressSelected,
                    primaryAccent = primaryAccent
                )
            } else {
                // B. Breadcrumb Navigation Bar & View Controls
                BreadcrumbAndControlsBar(
                    currentPath = if (selectedCategory == FileCategory.ALL) currentPath else "${selectedCategory.displayName} (${filteredFiles.size})",
                    viewMode = viewMode,
                    sortBy = sortBy,
                    showSortMenu = showSortMenu,
                    showHiddenFiles = showHiddenFiles,
                    onToggleHiddenFiles = onToggleHiddenFiles,
                    onToggleViewMode = onToggleViewMode,
                    onShowSortMenu = { showSortMenu = true },
                    onDismissSortMenu = { showSortMenu = false },
                    onSortChange = onSortChange,
                    onNavigateUp = {
                        if (selectedCategory != FileCategory.ALL) onCategoryChange(FileCategory.ALL)
                        else onNavigateUp()
                    },
                    onRefresh = onRescan,
                    primaryAccent = primaryAccent
                )
            }

            // File items: List or Grid
            if (filteredFiles.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 96.dp, start = 24.dp, end = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (!hasStoragePermission) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.8f else 0.95f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, primaryAccent.copy(alpha = 0.35f)),
                            shadowElevation = 4.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(primaryAccent.copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Storage,
                                        contentDescription = null,
                                        tint = primaryAccent,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                                Text(
                                    text = "Storage Access Required",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Grant storage access to browse your device files, folders, and downloads.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                                Button(
                                    onClick = onRequestStoragePermission,
                                    colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.padding(top = 4.dp)
                                ) {
                                    Text("Grant Storage Access", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(56.dp)
                            )
                            Text(
                                text = stringResource(R.string.files_folder_empty),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Create a folder or add a new file below.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onRefresh,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.padding(top = 6.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_refresh), fontSize = 12.sp)
                            }
                        }
                    }
                }
            } else if (viewMode == ViewMode.LIST) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredFiles, key = { it.id }) { file ->
                        FileItemRow(
                            item = file,
                            isMultiSelectMode = isMultiSelectMode,
                            isSelected = selectedFiles.contains(file.id),
                            onClick = {
                                if (isMultiSelectMode) onFileLongClick(file)
                                else onFileClick(file)
                            },
                            onLongClick = { onFileLongClick(file) },
                            onFavoriteToggle = { onFileFavoriteToggle(file) },
                            onMoreClick = { onFileMoreClick(file) }
                        )
                    }
                }
            } else {
                FileListScreen(
                    currentPath = currentPath,
                    files = filteredFiles,
                    onFileClick = onFileClick,
                    onFolderClick = { folder -> onNavigateTo(folder.path) },
                    onNavigateUp = onNavigateUp,
                    onRefresh = onRescan,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Floating Action Buttons (New Folder & Paste if clipboard present)
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 96.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (hasClipboard) {
                ExtendedFloatingActionButton(
                    text = { Text(stringResource(R.string.files_paste_here), fontWeight = FontWeight.Bold) },
                    icon = { Icon(Icons.Default.ContentPaste, contentDescription = stringResource(R.string.files_paste_here)) },
                    onClick = onPasteClipboard,
                    containerColor = primaryAccent,
                    contentColor = Color.White,
                    modifier = Modifier.testTag("fab_paste")
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FloatingActionButton(
                    onClick = { showNewFileDialog = true },
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = primaryAccent,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("fab_new_file")
                ) {
                    Icon(Icons.Default.NoteAdd, contentDescription = "New Text File", modifier = Modifier.size(22.dp))
                }

                FloatingActionButton(
                    onClick = { showNewFolderDialog = true },
                    containerColor = primaryAccent,
                    contentColor = Color.White,
                    modifier = Modifier
                        .size(54.dp)
                        .testTag("fab_new_folder")
                ) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = "New Folder", modifier = Modifier.size(26.dp))
                }
            }
        }
    }

    // Dialog: Create Folder
    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text(stringResource(R.string.files_new_folder), fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    placeholder = { Text("Enter folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newFolderName.isNotBlank()) {
                            onCreateFolder(newFolderName)
                            newFolderName = ""
                            showNewFolderDialog = false
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_confirm), color = primaryAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Dialog: Create Text File
    if (showNewFileDialog) {
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            title = { Text(stringResource(R.string.files_new_file), fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = newFileName,
                        onValueChange = { newFileName = it },
                        placeholder = { Text("File name (e.g. notes.txt)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newFileContent,
                        onValueChange = { newFileContent = it },
                        placeholder = { Text("File content...") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newFileName.isNotBlank()) {
                            onCreateTextFile(newFileName, newFileContent)
                            newFileName = ""
                            newFileContent = ""
                            showNewFileDialog = false
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_save), color = primaryAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text(stringResource(R.string.files_delete_confirm_title), fontWeight = FontWeight.Bold) },
            text = {
                Text("Delete ${selectedFiles.size} selected item(s) permanently from storage?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBatchDeleteConfirm = false
                        onDeleteSelected()
                    }
                ) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun StorageSourceSelector(
    currentSource: StorageSource,
    onSourceChange: (StorageSource) -> Unit,
    primaryAccent: Color
) {
    val sources = listOf(
        StorageSource.LOCAL,
        StorageSource.SD_CARD,
        StorageSource.GOOGLE_DRIVE,
        StorageSource.ONEDRIVE,
        StorageSource.USB
    )

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(sources) { source ->
            val isSelected = currentSource == source
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) primaryAccent else MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                modifier = Modifier
                    .border(
                        width = 0.5.dp,
                        color = if (isSelected) primaryAccent else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable { onSourceChange(source) }
                    .testTag("source_tab_${source.name.lowercase()}")
            ) {
                Text(
                    text = source.displayName,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun BreadcrumbAndControlsBar(
    currentPath: String,
    viewMode: ViewMode,
    sortBy: FileSortBy,
    showSortMenu: Boolean,
    showHiddenFiles: Boolean = false,
    onToggleHiddenFiles: () -> Unit = {},
    onToggleViewMode: () -> Unit,
    onShowSortMenu: () -> Unit,
    onDismissSortMenu: () -> Unit,
    onSortChange: (FileSortBy) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit = {},
    primaryAccent: Color
) {
    val segments = currentPath.split("/").filter { it.isNotEmpty() }

    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onNavigateUp,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Navigate Up",
                    tint = primaryAccent,
                    modifier = Modifier.size(18.dp)
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Storage",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = primaryAccent
                )
                segments.takeLast(3).forEach { segment ->
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = segment,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            IconButton(onClick = onToggleHiddenFiles, modifier = Modifier.size(32.dp).testTag("toggle_hidden_button")) {
                Icon(
                    imageVector = if (showHiddenFiles) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                    contentDescription = if (showHiddenFiles) "Hide Hidden Files" else "Show Hidden Files",
                    tint = if (showHiddenFiles) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(onClick = onRefresh, modifier = Modifier.size(32.dp).testTag("rescan_files_button")) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Rescan Storage",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            Box {
                IconButton(onClick = onShowSortMenu, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Sort, contentDescription = "Sort Files", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = showSortMenu, onDismissRequest = onDismissSortMenu) {
                    DropdownMenuItem(text = { Text("Name") }, onClick = { onSortChange(FileSortBy.NAME); onDismissSortMenu() })
                    DropdownMenuItem(text = { Text("Date Modified") }, onClick = { onSortChange(FileSortBy.DATE); onDismissSortMenu() })
                    DropdownMenuItem(text = { Text("Size") }, onClick = { onSortChange(FileSortBy.SIZE); onDismissSortMenu() })
                    DropdownMenuItem(text = { Text("Type") }, onClick = { onSortChange(FileSortBy.TYPE); onDismissSortMenu() })
                }
            }

            IconButton(onClick = onToggleViewMode, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = if (viewMode == ViewMode.LIST) Icons.Default.GridView else Icons.Default.ViewList,
                    contentDescription = "Toggle View Mode",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}



@Composable
private fun MultiSelectActionBar(
    selectedCount: Int,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onDeleteSelected: () -> Unit,
    onCopySelected: () -> Unit,
    onCutSelected: () -> Unit,
    onCompressSelected: () -> Unit,
    primaryAccent: Color
) {
    Surface(
        color = primaryAccent.copy(alpha = 0.15f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClearSelection, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Cancel Selection", modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "$selectedCount selected",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onSelectAll, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.SelectAll, contentDescription = "Select All", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onCopySelected, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onCutSelected, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ContentCut, contentDescription = "Cut", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onCompressSelected, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.FolderZip, contentDescription = "Compress into Zip", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDeleteSelected, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
