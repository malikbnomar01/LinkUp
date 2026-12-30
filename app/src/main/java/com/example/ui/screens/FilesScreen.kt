package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudQueue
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
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.cloud.CloudAccount
import com.example.data.cloud.CloudBrowserUiState
import com.example.data.cloud.CloudFileItem
import com.example.data.cloud.CloudTransferTask
import com.example.data.local.StorageScannerEngine
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageScanState
import com.example.data.model.StorageSource
import com.example.ui.components.FileItemRow
import com.example.ui.screens.cloud.CloudBrowserBody
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.viewmodel.FileSortBy
import com.example.ui.viewmodel.ViewMode
import com.example.util.LocalAppPreferences
import com.example.util.LocalDevicePerformanceProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

@Composable
fun FilesScreen(
    currentSource: StorageSource,
    availableSources: List<StorageSource> = listOf(StorageSource.LOCAL),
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
    onSelectViewMode: ((com.example.ui.components.BrowseViewMode) -> Unit)? = null,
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
    onExtractSelected: () -> Unit = {},
    canExtractSelected: Boolean = false,
    onHideSelected: () -> Unit = {},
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
    cloudAccounts: List<CloudAccount> = emptyList(),
    cloudBrowserState: CloudBrowserUiState = CloudBrowserUiState(),
    cloudTransfers: List<CloudTransferTask> = emptyList(),
    onOpenCloudConnect: () -> Unit = {},
    onSelectCloudAccount: (CloudAccount) -> Unit = {},
    onNavigateIntoCloudFolder: (CloudFileItem) -> Unit = {},
    onNavigateBackCloudFolder: () -> Boolean = { false },
    onNavigateToCloudBreadcrumb: (Int) -> Unit = {},
    onRefreshCloudFolder: () -> Unit = {},
    onReconnectCloudAccount: (CloudAccount) -> Unit = {},
    onOpenCloudFile: (CloudFileItem) -> Unit = {},
    onDownloadCloudFile: (CloudFileItem) -> Unit = {},
    onShareCloudFile: (CloudFileItem) -> Unit = {},
    onUploadCloudUri: (String, Uri, String) -> Unit = { _, _, _ -> },
    onCreateCloudFolder: (String) -> Unit = {},
    onRenameCloudItem: (CloudFileItem, String) -> Unit = { _, _ -> },
    onMoveCloudItem: (CloudFileItem, String) -> Unit = { _, _ -> },
    onCopyCloudItem: (CloudFileItem, String) -> Unit = { _, _ -> },
    onDeleteCloudItem: (CloudFileItem) -> Unit = {},
    onListCloudSubfoldersForPicker: suspend (String, String) -> List<CloudFileItem> = { _, _ -> emptyList() },
    onCancelCloudTransfer: (String) -> Unit = {},
    onDismissCloudTransfer: (String) -> Unit = {},
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    highlightedFilePath: String? = null,
    onClearHighlightedFile: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val visualPrefs = LocalAppPreferences.current
    val perfProfile = LocalDevicePerformanceProfile.current
    val primaryAccent = visualPrefs.accentColor

    var isCloudTabSelected by remember { mutableStateOf(currentSource == StorageSource.GOOGLE_DRIVE) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var newFileName by remember { mutableStateOf("") }
    var newFileContent by remember { mutableStateOf("") }
    var showSortMenu by remember { mutableStateOf(false) }
    var showCreateMenu by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(currentSource) {
        isCloudTabSelected = currentSource == StorageSource.GOOGLE_DRIVE
    }

    val localSources = remember(availableSources) {
        availableSources
            .filter {
                it == StorageSource.LOCAL ||
                    it == StorageSource.SD_CARD ||
                    it == StorageSource.USB
            }
            .ifEmpty { listOf(StorageSource.LOCAL) }
            .distinct()
    }

    LaunchedEffect(localSources, currentSource) {
        if (currentSource != StorageSource.LOCAL &&
            currentSource != StorageSource.GOOGLE_DRIVE &&
            currentSource !in localSources
        ) {
            onSourceChange(localSources.first())
        }
    }

    val activeCloudAccount = remember(cloudAccounts, cloudBrowserState.activeAccountId) {
        cloudBrowserState.activeAccountId?.let { accId ->
            cloudAccounts.firstOrNull { it.id == accId }
        } ?: cloudAccounts.firstOrNull()
    }

    LaunchedEffect(isCloudTabSelected, activeCloudAccount?.id) {
        val targetAcc = activeCloudAccount
        if (isCloudTabSelected && targetAcc != null && cloudBrowserState.activeAccountId != targetAcc.id) {
            onSelectCloudAccount(targetAcc)
        }
    }

    BackHandler(enabled = isCloudTabSelected && cloudBrowserState.breadcrumbs.size > 1) {
        onNavigateBackCloudFolder()
    }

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

    val isSearchFiltering = externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL
    val syncFilteredFiles = remember(baseList, sortBy, sortAscending, folderFirstSorting, externalSearchQuery, externalTypeFilter) {
        if (baseList.size <= 250) {
            filterAndSortFileItems(
                baseList = baseList,
                isSearchFiltering = isSearchFiltering,
                externalSearchQuery = externalSearchQuery,
                externalTypeFilter = externalTypeFilter,
                sortBy = sortBy,
                sortAscending = sortAscending,
                folderFirstSorting = folderFirstSorting
            )
        } else {
            null
        }
    }
    val asyncFilteredFiles by produceState<List<FileItem>>(
        initialValue = emptyList(),
        keys = arrayOf(
            baseList,
            sortBy,
            sortAscending,
            folderFirstSorting,
            externalSearchQuery,
            externalTypeFilter
        )
    ) {
        if (baseList.size > 250) {
            value = withContext(Dispatchers.Default) {
                filterAndSortFileItems(
                    baseList = baseList,
                    isSearchFiltering = isSearchFiltering,
                    externalSearchQuery = externalSearchQuery,
                    externalTypeFilter = externalTypeFilter,
                    sortBy = sortBy,
                    sortAscending = sortAscending,
                    folderFirstSorting = folderFirstSorting
                )
            }
        }
    }
    val filteredFiles = syncFilteredFiles ?: asyncFilteredFiles

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact Local Storage | Cloud Storage switcher
            StorageModeSwitcher(
                isCloudSelected = isCloudTabSelected,
                onSelectLocal = {
                    isCloudTabSelected = false
                    val targetLocal = if (currentSource in localSources) currentSource else localSources.first()
                    onSourceChange(targetLocal)
                },
                onSelectCloud = {
                    isCloudTabSelected = true
                    onSourceChange(StorageSource.GOOGLE_DRIVE)
                },
                primaryAccent = primaryAccent
            )

            if (!isCloudTabSelected && localSources.size > 1) {
                SecondaryLocalMountSelector(
                    currentSource = if (currentSource in localSources) currentSource else localSources.first(),
                    localSources = localSources,
                    onSourceChange = onSourceChange,
                    primaryAccent = primaryAccent
                )
            }

            if (isCloudTabSelected) {
                if (cloudAccounts.isEmpty()) {
                    CloudConnectPromptCard(
                        onConnectClick = onOpenCloudConnect,
                        primaryAccent = primaryAccent
                    )
                } else {
                    if (cloudAccounts.size > 1) {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(cloudAccounts, key = { it.id }) { acc ->
                                val selected = acc.id == activeCloudAccount?.id
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) primaryAccent.copy(alpha = 0.16f)
                                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                    border = BorderStroke(
                                        width = 0.8.dp,
                                        color = if (selected) primaryAccent else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                    ),
                                    modifier = Modifier
                                        .clickable { onSelectCloudAccount(acc) }
                                        .testTag("files_cloud_account_chip_${acc.id}")
                                ) {
                                    Text(
                                        text = acc.emailOrUsername.ifBlank { acc.storageName },
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) primaryAccent else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    val targetAcc = activeCloudAccount ?: cloudAccounts.first()
                    CloudBrowserBody(
                        account = targetAcc,
                        browserState = cloudBrowserState,
                        activeTransfers = cloudTransfers,
                        onNavigateIntoFolder = onNavigateIntoCloudFolder,
                        onNavigateToBreadcrumb = onNavigateToCloudBreadcrumb,
                        onRefresh = onRefreshCloudFolder,
                        onReconnectAccount = onReconnectCloudAccount,
                        onOpenFile = onOpenCloudFile,
                        onDownloadFile = onDownloadCloudFile,
                        onShareFile = onShareCloudFile,
                        onUploadSelectedUri = { uri, folderId ->
                            onUploadCloudUri(targetAcc.id, uri, folderId)
                        },
                        onCreateFolder = onCreateCloudFolder,
                        onRenameItem = onRenameCloudItem,
                        onMoveItem = onMoveCloudItem,
                        onCopyItem = onCopyCloudItem,
                        onDeleteItem = onDeleteCloudItem,
                        onListSubfoldersForPicker = onListCloudSubfoldersForPicker,
                        onCancelTransfer = onCancelCloudTransfer,
                        onDismissTransfer = onDismissCloudTransfer,
                        showInlineToolbar = true,
                        onNavigateUpFolder = onNavigateBackCloudFolder,
                        externalSearchQuery = externalSearchQuery,
                        externalTypeFilter = externalTypeFilter,
                        onClearExternalSearch = onClearExternalSearch,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                if (!hasStoragePermission) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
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
                                    text = stringResource(R.string.files_perm_required_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = stringResource(R.string.files_perm_required_desc),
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

            // Background indexing runs silently via FileManagerRepository & StorageScanWorker without cluttering the File header.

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
                    onExtractSelected = onExtractSelected,
                    canExtractSelected = canExtractSelected,
                    onHideSelected = onHideSelected,
                    primaryAccent = primaryAccent
                )
            } else {
                // B. Breadcrumb Navigation Bar & View Controls
                BreadcrumbAndControlsBar(
                    currentPath = if (selectedCategory == FileCategory.ALL) currentPath else "${selectedCategory.displayName} (${filteredFiles.size})",
                    viewMode = viewMode,
                    sortBy = sortBy,
                    showSortMenu = showSortMenu,
                    onToggleViewMode = onToggleViewMode,
                    onSelectViewMode = onSelectViewMode,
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
                    if (isSearchFiltering) {
                        UnifiedSearchEmptyState(
                            query = externalSearchQuery,
                            onClearSearch = onClearExternalSearch,
                            testTag = "files_search_empty_state"
                        )
                    } else if (!hasStoragePermission) {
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
                                    text = stringResource(R.string.files_access_required_title),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.files_access_required_desc),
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
                                    Text(stringResource(R.string.files_grant_storage_access), fontWeight = FontWeight.Bold)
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
                                text = stringResource(R.string.files_empty_hint),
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
                val listState = rememberLazyListState()
                val chunkSize = perfProfile.folderProgressiveChunkSize
                var visibleLimit by remember(
                    currentPath,
                    selectedCategory,
                    sortBy,
                    sortAscending,
                    externalSearchQuery,
                    chunkSize
                ) {
                    mutableIntStateOf(chunkSize)
                }
                val normalizedHighlight = remember(highlightedFilePath) {
                    highlightedFilePath?.trim()?.trimEnd('/')
                }

                LaunchedEffect(normalizedHighlight, filteredFiles) {
                    if (!normalizedHighlight.isNullOrBlank() && filteredFiles.isNotEmpty()) {
                        val targetIndex = filteredFiles.indexOfFirst {
                            it.path.trim().trimEnd('/').equals(normalizedHighlight, ignoreCase = true)
                        }
                        if (targetIndex >= 0) {
                            if (targetIndex >= visibleLimit) {
                                visibleLimit = (targetIndex + 10).coerceAtMost(filteredFiles.size)
                            }
                            listState.animateScrollToItem(targetIndex)
                        }
                    }
                }

                LaunchedEffect(normalizedHighlight) {
                    if (!normalizedHighlight.isNullOrBlank()) {
                        kotlinx.coroutines.delay(4500L)
                        onClearHighlightedFile()
                    }
                }

                val visibleFiles by remember(filteredFiles, visibleLimit) {
                    derivedStateOf {
                        if (filteredFiles.size <= visibleLimit) filteredFiles
                        else filteredFiles.take(visibleLimit)
                    }
                }

                LaunchedEffect(listState, filteredFiles.size, chunkSize) {
                    if (filteredFiles.size <= chunkSize) return@LaunchedEffect
                    snapshotFlow {
                        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        val totalVisible = visibleLimit
                        lastVisible >= (totalVisible - 24).coerceAtLeast(0) && totalVisible < filteredFiles.size
                    }
                        .distinctUntilChanged()
                        .collect { shouldLoadMore ->
                            if (shouldLoadMore) {
                                visibleLimit = (visibleLimit + chunkSize).coerceAtMost(filteredFiles.size)
                            }
                        }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = visibleFiles,
                        key = { it.id },
                        contentType = { if (it.isDirectory) "dir" else "file" }
                    ) { file ->
                        val isTargetHighlighted = !normalizedHighlight.isNullOrBlank() &&
                            file.path.trim().trimEnd('/').equals(normalizedHighlight, ignoreCase = true)
                        FileItemRow(
                            item = file,
                            isMultiSelectMode = isMultiSelectMode,
                            isSelected = selectedFiles.contains(file.id),
                            isHighlighted = isTargetHighlighted,
                            onClick = {
                                if (isTargetHighlighted) onClearHighlightedFile()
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
                    highlightedFilePath = highlightedFilePath,
                    onClearHighlightedFile = onClearHighlightedFile,
                    modifier = Modifier.fillMaxSize()
                )
            }
            }
        }

        // Floating Action Buttons (Local Storage only: New Folder & Paste if clipboard present)
        if (!isCloudTabSelected) {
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

                Box {
                    FloatingActionButton(
                        onClick = { showCreateMenu = true },
                        containerColor = primaryAccent,
                        contentColor = Color.White,
                        modifier = Modifier
                            .size(54.dp)
                            .testTag("fab_create_menu")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.action_add),
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showCreateMenu,
                        onDismissRequest = { showCreateMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.files_new_folder), fontWeight = FontWeight.Medium) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.CreateNewFolder,
                                    contentDescription = null,
                                    tint = primaryAccent
                                )
                            },
                            onClick = {
                                showCreateMenu = false
                                showNewFolderDialog = true
                            },
                            modifier = Modifier.testTag("fab_new_folder")
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.files_new_file), fontWeight = FontWeight.Medium) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.NoteAdd,
                                    contentDescription = null,
                                    tint = primaryAccent
                                )
                            },
                            onClick = {
                                showCreateMenu = false
                                showNewFileDialog = true
                            },
                            modifier = Modifier.testTag("fab_new_file")
                        )
                    }
                }
            }
        }
    }

    // Dialog: Create Folder
    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .widthIn(min = 280.dp, max = 560.dp),
            title = { Text(stringResource(R.string.files_new_folder), fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    placeholder = { Text(stringResource(R.string.files_folder_name_hint)) },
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
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .widthIn(min = 280.dp, max = 560.dp),
            title = { Text(stringResource(R.string.files_new_file), fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = newFileName,
                        onValueChange = { newFileName = it },
                        placeholder = { Text(stringResource(R.string.files_file_name_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newFileContent,
                        onValueChange = { newFileContent = it },
                        placeholder = { Text(stringResource(R.string.files_file_content_hint)) },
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
            title = { Text(stringResource(R.string.files_move_trash_title), fontWeight = FontWeight.Bold) },
            text = {
                Text(stringResource(R.string.files_move_trash_message, selectedFiles.size))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBatchDeleteConfirm = false
                        onDeleteSelected()
                    }
                ) {
                    Text(stringResource(R.string.files_move_to_trash), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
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
private fun StorageModeSwitcher(
    isCloudSelected: Boolean,
    onSelectLocal: () -> Unit,
    onSelectCloud: () -> Unit,
    primaryAccent: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (!isCloudSelected) primaryAccent else MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
            border = BorderStroke(
                width = 0.8.dp,
                color = if (!isCloudSelected) primaryAccent else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            ),
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onSelectLocal)
                .testTag("source_tab_local")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Storage,
                    contentDescription = null,
                    tint = if (!isCloudSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.home_local_storage),
                    fontSize = 12.sp,
                    fontWeight = if (!isCloudSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (!isCloudSelected) Color.White else MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isCloudSelected) primaryAccent else MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
            border = BorderStroke(
                width = 0.8.dp,
                color = if (isCloudSelected) primaryAccent else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            ),
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onSelectCloud)
                .testTag("source_tab_cloud_storage")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Cloud,
                    contentDescription = null,
                    tint = if (isCloudSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.explore_cloud_storage),
                    fontSize = 12.sp,
                    fontWeight = if (isCloudSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isCloudSelected) Color.White else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun SecondaryLocalMountSelector(
    currentSource: StorageSource,
    localSources: List<StorageSource>,
    onSourceChange: (StorageSource) -> Unit,
    primaryAccent: Color
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(localSources) { source ->
            val isSelected = currentSource == source
            val label = when (source) {
                StorageSource.LOCAL -> stringResource(R.string.files_source_internal)
                StorageSource.SD_CARD -> stringResource(R.string.explore_sd_card)
                StorageSource.USB -> stringResource(R.string.files_source_usb)
                else -> source.displayName
            }
            val icon = when (source) {
                StorageSource.SD_CARD -> Icons.Default.SdStorage
                StorageSource.USB -> Icons.Default.Usb
                else -> Icons.Default.Storage
            }
            val tag = if (source == StorageSource.LOCAL) "source_tab_local_internal" else "source_tab_${source.name.lowercase()}"
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = if (isSelected) primaryAccent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                border = BorderStroke(
                    width = 0.7.dp,
                    color = if (isSelected) primaryAccent else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                ),
                modifier = Modifier
                    .clickable { onSourceChange(source) }
                    .testTag(tag)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isSelected) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) primaryAccent else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun CloudConnectPromptCard(
    onConnectClick: () -> Unit,
    primaryAccent: Color
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 24.dp)
            .padding(bottom = 84.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ),
            border = BorderStroke(1.dp, primaryAccent.copy(alpha = 0.25f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("files_cloud_connect_card")
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(primaryAccent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudQueue,
                        contentDescription = null,
                        tint = primaryAccent,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.files_cloud_connect_title),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.files_cloud_connect_desc),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onConnectClick,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primaryAccent,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .testTag("files_cloud_connect_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Cloud,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.files_cloud_connect_btn), fontWeight = FontWeight.Bold)
                }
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
    onToggleViewMode: () -> Unit,
    onSelectViewMode: ((com.example.ui.components.BrowseViewMode) -> Unit)? = null,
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
                    contentDescription = stringResource(R.string.files_nav_up_desc),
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
                    text = stringResource(R.string.files_breadcrumb_storage),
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

            IconButton(onClick = onRefresh, modifier = Modifier.size(32.dp).testTag("rescan_files_button")) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.home_rescan_storage),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            Box {
                IconButton(onClick = onShowSortMenu, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Sort, contentDescription = stringResource(R.string.files_sort_files), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = showSortMenu, onDismissRequest = onDismissSortMenu) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.files_sort_name)) }, onClick = { onSortChange(FileSortBy.NAME); onDismissSortMenu() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.files_sort_date)) }, onClick = { onSortChange(FileSortBy.DATE); onDismissSortMenu() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.files_sort_size)) }, onClick = { onSortChange(FileSortBy.SIZE); onDismissSortMenu() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.files_sort_type)) }, onClick = { onSortChange(FileSortBy.TYPE); onDismissSortMenu() })
                }
            }

            com.example.ui.components.ViewModeSwitchButton(
                currentMode = if (viewMode == ViewMode.LIST) {
                    com.example.ui.components.BrowseViewMode.LIST
                } else {
                    com.example.ui.components.BrowseViewMode.ICON
                },
                onSelectMode = { chosen ->
                    if (onSelectViewMode != null) {
                        onSelectViewMode(chosen)
                    } else if ((chosen == com.example.ui.components.BrowseViewMode.LIST && viewMode != ViewMode.LIST) ||
                        (chosen == com.example.ui.components.BrowseViewMode.ICON && viewMode != ViewMode.GRID)
                    ) {
                        onToggleViewMode()
                    }
                },
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                iconSize = 18.dp,
                testTag = "files_view_mode_button"
            )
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
    onExtractSelected: () -> Unit,
    canExtractSelected: Boolean,
    onHideSelected: () -> Unit,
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
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.files_cancel_selection), modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.files_selected_count, selectedCount),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onSelectAll, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.SelectAll, contentDescription = stringResource(R.string.favorites_select_all), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onCopySelected, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.files_copy), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onCutSelected, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ContentCut, contentDescription = stringResource(R.string.files_cut), modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = onCompressSelected,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("multi_zip_button")
                ) {
                    Icon(Icons.Default.FolderZip, contentDescription = stringResource(R.string.files_compress_zip), modifier = Modifier.size(18.dp))
                }
                if (canExtractSelected) {
                    IconButton(
                        onClick = onExtractSelected,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("multi_extract_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Unarchive,
                            contentDescription = stringResource(R.string.files_extract_zip),
                            tint = Color(0xFF00A8FF),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onHideSelected,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("multi_hide_button")
                ) {
                    Icon(Icons.Default.VisibilityOff, contentDescription = stringResource(R.string.files_hide), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDeleteSelected, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

private fun filterAndSortFileItems(
    baseList: List<FileItem>,
    isSearchFiltering: Boolean,
    externalSearchQuery: String,
    externalTypeFilter: UnifiedSearchTypeFilter,
    sortBy: FileSortBy,
    sortAscending: Boolean,
    folderFirstSorting: Boolean
): List<FileItem> {
    val searchFiltered = if (isSearchFiltering) {
        baseList.filter { UnifiedSearchMatcher.matchesFileItem(it, externalSearchQuery, externalTypeFilter) }
    } else {
        baseList
    }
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
    return searchFiltered.sortedWith(itemComparator)
}

