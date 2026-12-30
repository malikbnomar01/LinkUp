package com.example.ui.screens.toolpages

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.RecentDateGroup
import com.example.data.local.RecentFileEntity
import com.example.data.local.RecentFilesFilter
import com.example.data.local.RecentFilesRepository
import com.example.data.local.RecentFilesSort
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.ui.components.BrowseIconGridTile
import com.example.ui.components.BrowseViewMode
import com.example.ui.components.BrowseViewModePage
import com.example.ui.components.GlassmorphicLabel
import com.example.ui.components.LocalUnifiedShareHandler
import com.example.ui.components.ViewModeSwitchButton
import com.example.ui.components.getFileIcon
import com.example.ui.components.rememberBrowseViewMode
import com.example.ui.components.responsiveIconGridColumns
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.theme.GoldenDivider
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme
import com.example.util.AppFormatting
import com.example.util.LocalAppPreferences
import java.io.File

@Composable
fun RecentFilesScreen(
    recentEntries: List<RecentFileEntity>,
    onBack: () -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onShareFile: (FileItem) -> Unit = {},
    onShareFiles: (List<FileItem>) -> Unit = { files -> files.firstOrNull()?.let(onShareFile) },
    onRenameFile: (FileItem, String) -> Unit,
    onDeleteFile: (FileItem) -> Unit,
    onDeleteFiles: (List<FileItem>) -> Unit = { files -> files.forEach(onDeleteFile) },
    onDeleteHistoryEntries: (List<String>) -> Unit = {},
    onOpenByPath: (FileItem) -> Unit,
    onClearHistory: () -> Unit,
    unmonitoredLocations: List<String> = emptyList(),
    onGrantExternalAccess: () -> Unit = {},
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val appPrefs = LocalAppPreferences.current
    val accent = appPrefs.accentColor
    val unifiedShareHandler = LocalUnifiedShareHandler.current

    var selectedFilter by remember { mutableStateOf(RecentFilesFilter.ALL) }
    var selectedSort by remember { mutableStateOf(RecentFilesSort.NEWEST_ADDED) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<RecentFileEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTargets by remember { mutableStateOf<List<RecentFileEntity>?>(null) }
    var detailsTarget by remember { mutableStateOf<RecentFileEntity?>(null) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    val (viewMode, setViewMode) = rememberBrowseViewMode(BrowseViewModePage.RECENT_FILES)

    val filteredEntries = remember(recentEntries, selectedFilter, selectedSort, externalSearchQuery) {
        val base = recentEntries.filter { entry ->
            val matchesFilter = RecentFilesRepository.matchesRecentFilter(entry, selectedFilter)
            val matchesSearch = if (externalSearchQuery.isBlank()) {
                true
            } else {
                UnifiedSearchMatcher.matchesAnyField(
                    externalSearchQuery,
                    entry.name,
                    entry.path,
                    entry.extension,
                    entry.displayTypeLabel
                )
            }
            matchesFilter && matchesSearch
        }

        when (selectedSort) {
            RecentFilesSort.NEWEST_ADDED -> base.sortedWith(
                compareByDescending<RecentFileEntity> { it.effectiveSortMillis }
                    .thenByDescending { it.detectedAtMs }
            )
            RecentFilesSort.NAME -> base.sortedBy { it.name.lowercase() }
            RecentFilesSort.SIZE -> base.sortedByDescending { it.sizeBytes }
            RecentFilesSort.FILE_TYPE -> base.sortedWith(
                compareBy<RecentFileEntity> { it.displayTypeLabel.lowercase() }.thenBy { it.name.lowercase() }
            )
        }
    }

    val groupedEntries = remember(filteredEntries, selectedSort) {
        if (selectedSort == RecentFilesSort.NEWEST_ADDED) {
            val now = System.currentTimeMillis()
            val buckets = linkedMapOf<RecentDateGroup, MutableList<RecentFileEntity>>()
            for (group in RecentDateGroup.entries) {
                buckets[group] = mutableListOf()
            }
            for (entry in filteredEntries) {
                buckets[RecentFilesRepository.dateGroupFor(entry, now)]?.add(entry)
            }
            buckets.filterValues { it.isNotEmpty() }.toList()
        } else {
            emptyList()
        }
    }

    val exitSelectionMode = {
        isSelectionMode = false
        selectedKeys = emptySet()
    }

    val toggleSelection: (RecentFileEntity) -> Unit = { entry ->
        val next = if (entry.normalizedPath in selectedKeys) {
            selectedKeys - entry.normalizedPath
        } else {
            selectedKeys + entry.normalizedPath
        }
        selectedKeys = next
        if (next.isEmpty()) isSelectionMode = false
    }

    val selectedEntities = remember(filteredEntries, selectedKeys) {
        filteredEntries.filter { it.normalizedPath in selectedKeys }
    }

    val shareItems: (List<FileItem>) -> Unit = { items ->
        val readable = items.filter { !it.path.startsWith("app://") && !it.isDirectory }
        if (readable.isNotEmpty()) {
            if (unifiedShareHandler != null) {
                unifiedShareHandler.invoke(readable)
            } else {
                onShareFiles(readable)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("recent_files_screen")
    ) {
        // Header or Multi-Selection Bar
        if (isSelectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(accent.copy(alpha = if (isDark) 0.16f else 0.10f))
                    .padding(horizontal = 8.dp, vertical = 8.dp)
                    .testTag("recent_files_selection_bar"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = exitSelectionMode,
                    modifier = Modifier.testTag("recent_files_cancel_selection_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = stringResource(R.string.recent_files_selected_fmt, selectedEntities.size),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        selectedKeys = if (selectedKeys.size == filteredEntries.size) {
                            emptySet()
                        } else {
                            filteredEntries.map { it.normalizedPath }.toSet()
                        }
                    },
                    modifier = Modifier.testTag("recent_files_select_all_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.SelectAll,
                        contentDescription = stringResource(R.string.recent_files_select_all),
                        tint = accent
                    )
                }
                IconButton(
                    enabled = selectedEntities.any { !it.isApplication && !it.isDirectory && it.fileExists },
                    onClick = {
                        shareItems(selectedEntities.map { it.toFileItem() })
                        exitSelectionMode()
                    },
                    modifier = Modifier.testTag("recent_files_share_selected_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = stringResource(R.string.documents_menu_share),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    enabled = selectedEntities.isNotEmpty(),
                    onClick = { deleteTargets = selectedEntities },
                    modifier = Modifier.testTag("recent_files_delete_selected_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("recent_files_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.recent_files_title),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.recent_files_count_fmt, filteredEntries.size),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (filteredEntries.isNotEmpty()) {
                    IconButton(
                        onClick = { isSelectionMode = true },
                        modifier = Modifier.testTag("recent_files_multi_select_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Checklist,
                            contentDescription = stringResource(R.string.recent_files_select_all),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                ViewModeSwitchButton(
                    currentMode = viewMode,
                    onSelectMode = setViewMode,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    testTag = "recent_files_view_mode_button"
                )

                Box {
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier.testTag("recent_files_sort_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = stringResource(R.string.recent_files_sort_desc),
                            tint = accent
                        )
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        RecentFilesSort.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(stringResource(sortLabelRes(option))) },
                                leadingIcon = {
                                    if (selectedSort == option) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = accent
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("recent_files_sort_${option.name.lowercase()}"),
                                onClick = {
                                    selectedSort = option
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }

                if (recentEntries.isNotEmpty()) {
                    IconButton(
                        onClick = { showClearHistoryDialog = true },
                        modifier = Modifier.testTag("recent_files_clear_history_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = stringResource(R.string.recent_files_clear_history),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // Unmonitored external storage notice (only shown when a location lacks permission/SAF access)
        if (unmonitoredLocations.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = if (isDark) 0.35f else 0.65f),
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("recent_files_unmonitored_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.recent_files_unmonitored_title),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = unmonitoredLocations.joinToString(" • "),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = onGrantExternalAccess,
                        modifier = Modifier.testTag("recent_files_grant_access_btn")
                    ) {
                        Text(
                            text = stringResource(R.string.recent_files_unmonitored_action),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent
                        )
                    }
                }
            }
        }

        // Filter row: All, Images, Videos, Music, Documents, Files, Folders, Applications
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 8.dp)
                .testTag("recent_files_filter_row"),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(RecentFilesFilter.entries) { filter ->
                val isSelected = selectedFilter == filter
                GlassmorphicLabel(
                    text = stringResource(filterLabelRes(filter)),
                    isSelected = isSelected,
                    accentColor = accent,
                    fontSize = 12.sp,
                    horizontalPadding = 12.dp,
                    verticalPadding = 8.dp,
                    modifier = Modifier.testTag("recent_filter_${filter.name.lowercase()}"),
                    onClick = { selectedFilter = filter }
                )
            }
        }

        if (filteredEntries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                if (externalSearchQuery.isNotBlank()) {
                    UnifiedSearchEmptyState(
                        query = externalSearchQuery,
                        onClearSearch = onClearExternalSearch,
                        testTag = "recent_files_search_empty_state"
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("recent_files_empty_state")
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = accent.copy(alpha = 0.65f),
                            modifier = Modifier.size(56.dp)
                        )
                        Text(
                            text = stringResource(R.string.recent_files_empty_title),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.recent_files_empty_desc),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (viewMode == BrowseViewMode.ICON) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val columns = responsiveIconGridColumns(maxWidth.value)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("recent_files_grid"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (groupedEntries.isNotEmpty()) {
                        groupedEntries.forEach { (group, entriesInGroup) ->
                            item(
                                key = "header_${group.name}",
                                span = { GridItemSpan(maxLineSpan) }
                            ) {
                                RecentDateSectionHeader(group = group, count = entriesInGroup.size, accent = accent)
                            }
                            gridItems(
                                items = entriesInGroup,
                                key = { it.normalizedPath }
                            ) { entry ->
                                val asItem = remember(entry) { entry.toFileItem() }
                                val isSelected = entry.normalizedPath in selectedKeys
                                RecentFileGridTile(
                                    entry = entry,
                                    fileItem = asItem,
                                    accent = accent,
                                    isSelected = isSelected,
                                    isSelectionMode = isSelectionMode,
                                    onClick = {
                                        if (isSelectionMode) toggleSelection(entry) else onOpenFile(asItem)
                                    },
                                    onLongClick = {
                                        if (!isSelectionMode) isSelectionMode = true
                                        toggleSelection(entry)
                                    },
                                    onOpen = { onOpenFile(asItem) },
                                    onShare = { shareItems(listOf(asItem)) },
                                    onRename = {
                                        renameText = entry.name
                                        renameTarget = entry
                                    },
                                    onDelete = { deleteTargets = listOf(entry) },
                                    onOpenByPath = { onOpenByPath(asItem) },
                                    onViewDetails = { detailsTarget = entry }
                                )
                            }
                        }
                    } else {
                        gridItems(
                            items = filteredEntries,
                            key = { it.normalizedPath }
                        ) { entry ->
                            val asItem = remember(entry) { entry.toFileItem() }
                            val isSelected = entry.normalizedPath in selectedKeys
                            RecentFileGridTile(
                                entry = entry,
                                fileItem = asItem,
                                accent = accent,
                                isSelected = isSelected,
                                isSelectionMode = isSelectionMode,
                                onClick = {
                                    if (isSelectionMode) toggleSelection(entry) else onOpenFile(asItem)
                                },
                                onLongClick = {
                                    if (!isSelectionMode) isSelectionMode = true
                                    toggleSelection(entry)
                                },
                                onOpen = { onOpenFile(asItem) },
                                onShare = { shareItems(listOf(asItem)) },
                                onRename = {
                                    renameText = entry.name
                                    renameTarget = entry
                                },
                                onDelete = { deleteTargets = listOf(entry) },
                                onOpenByPath = { onOpenByPath(asItem) },
                                onViewDetails = { detailsTarget = entry }
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("recent_files_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (groupedEntries.isNotEmpty()) {
                    groupedEntries.forEach { (group, entriesInGroup) ->
                        item(key = "header_${group.name}") {
                            RecentDateSectionHeader(group = group, count = entriesInGroup.size, accent = accent)
                        }
                        items(
                            items = entriesInGroup,
                            key = { it.normalizedPath }
                        ) { entry ->
                            val asItem = remember(entry) { entry.toFileItem() }
                            val isSelected = entry.normalizedPath in selectedKeys
                            RecentFileHistoryRow(
                                entry = entry,
                                fileItem = asItem,
                                isDark = isDark,
                                accent = accent,
                                isSelectionMode = isSelectionMode,
                                isSelected = isSelected,
                                onClick = {
                                    if (isSelectionMode) toggleSelection(entry) else onOpenFile(asItem)
                                },
                                onLongClick = {
                                    if (!isSelectionMode) isSelectionMode = true
                                    toggleSelection(entry)
                                },
                                onOpen = { onOpenFile(asItem) },
                                onShare = { shareItems(listOf(asItem)) },
                                onRename = {
                                    renameText = entry.name
                                    renameTarget = entry
                                },
                                onDelete = { deleteTargets = listOf(entry) },
                                onOpenByPath = { onOpenByPath(asItem) },
                                onViewDetails = { detailsTarget = entry }
                            )
                        }
                    }
                } else {
                    items(
                        items = filteredEntries,
                        key = { it.normalizedPath }
                    ) { entry ->
                        val asItem = remember(entry) { entry.toFileItem() }
                        val isSelected = entry.normalizedPath in selectedKeys
                        RecentFileHistoryRow(
                            entry = entry,
                            fileItem = asItem,
                            isDark = isDark,
                            accent = accent,
                            isSelectionMode = isSelectionMode,
                            isSelected = isSelected,
                            onClick = {
                                if (isSelectionMode) toggleSelection(entry) else onOpenFile(asItem)
                            },
                            onLongClick = {
                                if (!isSelectionMode) isSelectionMode = true
                                toggleSelection(entry)
                            },
                            onOpen = { onOpenFile(asItem) },
                            onShare = { shareItems(listOf(asItem)) },
                            onRename = {
                                renameText = entry.name
                                renameTarget = entry
                            },
                            onDelete = { deleteTargets = listOf(entry) },
                            onOpenByPath = { onOpenByPath(asItem) },
                            onViewDetails = { detailsTarget = entry }
                        )
                    }
                }
            }
        }
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text(stringResource(R.string.recent_files_clear_history_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.recent_files_clear_history_msg)) },
            confirmButton = {
                TextButton(
                    modifier = Modifier.testTag("recent_files_confirm_clear_btn"),
                    onClick = {
                        showClearHistoryDialog = false
                        exitSelectionMode()
                        onClearHistory()
                    }
                ) {
                    Text(
                        stringResource(R.string.recent_files_clear_action),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(R.string.documents_menu_rename), fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = renameText.trim()
                        renameTarget = null
                        if (trimmed.isNotEmpty() && trimmed != target.name) {
                            onRenameFile(target.toFileItem(), trimmed)
                        }
                    }
                ) {
                    Text(stringResource(R.string.documents_menu_rename), color = accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    deleteTargets?.let { targets ->
        val hasDeletableFiles = targets.any { !it.isApplication && it.fileExists }
        AlertDialog(
            onDismissRequest = { deleteTargets = null },
            title = {
                Text(
                    text = stringResource(R.string.recent_files_delete_selected_title, targets.size),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(stringResource(R.string.recent_files_delete_selected_msg))
            },
            confirmButton = {
                if (hasDeletableFiles) {
                    TextButton(
                        onClick = {
                            deleteTargets = null
                            exitSelectionMode()
                            onDeleteFiles(targets.filter { !it.isApplication && it.fileExists }.map { it.toFileItem() })
                        }
                    ) {
                        Text(
                            stringResource(R.string.action_delete),
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            deleteTargets = null
                            exitSelectionMode()
                            onDeleteHistoryEntries(targets.map { it.normalizedPath })
                        },
                        modifier = Modifier.testTag("recent_files_remove_record_btn")
                    ) {
                        Text(
                            stringResource(R.string.recent_files_remove_record),
                            color = accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TextButton(onClick = { deleteTargets = null }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            }
        )
    }

    detailsTarget?.let { entry ->
        val addedFormatted = formatRecentAddedTimestamp(entry, appPrefs)
        val modifiedFormatted = if (entry.modifiedTime > 0L) {
            AppFormatting.formatDateTime(
                entry.modifiedTime,
                appPrefs.dateFormatPattern,
                appPrefs.is24HourTime,
                appPrefs.languageTag
            )
        } else {
            stringResource(R.string.recent_files_date_unavailable)
        }
        val asItem = entry.toFileItem()
        AlertDialog(
            onDismissRequest = { detailsTarget = null },
            title = { Text(stringResource(R.string.comp_action_file_properties), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RecentDetailRow(stringResource(R.string.detail_name), entry.name)
                    RecentDetailRow(stringResource(R.string.comp_prop_full_path), entry.path)
                    RecentDetailRow(stringResource(R.string.comp_prop_size), formatRecentItemSize(entry, asItem))
                    RecentDetailRow(stringResource(R.string.comp_prop_mime_type), entry.mimeType)
                    RecentDetailRow(stringResource(R.string.recent_files_last_accessed), addedFormatted)
                    RecentDetailRow(stringResource(R.string.comp_prop_modified), modifiedFormatted)
                    RecentDetailRow(stringResource(R.string.recent_files_source_label), formatSourceLabel(entry.sourceMethod))
                    RecentDetailRow(stringResource(R.string.recent_files_action_label), formatActionLabel(entry.actionType))
                }
            },
            confirmButton = {
                TextButton(onClick = { detailsTarget = null }) {
                    Text(stringResource(R.string.action_ok), color = accent, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun RecentDateSectionHeader(
    group: RecentDateGroup,
    count: Int,
    accent: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp)
            .testTag("recent_date_header_${group.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = stringResource(dateGroupLabelRes(group)),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = accent
        )
        Text(
            text = count.toString(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentFileHistoryRow(
    entry: RecentFileEntity,
    fileItem: FileItem,
    isDark: Boolean,
    accent: Color,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onOpenByPath: () -> Unit,
    onViewDetails: () -> Unit
) {
    val isGolden = LocalIsGoldenTheme.current
    val appPrefs = LocalAppPreferences.current
    val displayName = AppFormatting.formatDisplayFileName(fileItem, appPrefs.showFileExtensions)
    val timestampText = formatRecentAddedTimestamp(entry, appPrefs)
    val sizeText = formatRecentItemSize(entry, fileItem)
    var showMenu by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = when {
            isSelected -> accent.copy(alpha = if (isDark) 0.22f else 0.14f)
            isDark -> Color(0xFF10203A).copy(alpha = 0.85f)
            else -> Color.White.copy(alpha = 0.90f)
        },
        border = BorderStroke(
            if (isSelected) 1.5.dp else 0.8.dp,
            when {
                isSelected -> accent
                isGolden -> GoldenDivider
                isDark -> Color(0xFF1E3A8A).copy(alpha = 0.45f)
                else -> Color(0xFFE2E8F0)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("recent_file_row_${entry.name}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() },
                    colors = CheckboxDefaults.colors(checkedColor = accent),
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            RecentItemThumbnail(entry = entry, fileItem = fileItem, size = 46.dp)

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = displayName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (entry.fileExists) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = accent.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = entry.displayTypeLabel,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            maxLines = 1
                        )
                    }
                    if (!entry.fileExists) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = stringResource(R.string.recent_files_missing_badge),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                maxLines = 1
                            )
                        }
                    }
                }
                Text(
                    text = entry.parentDirectory.ifBlank { entry.path },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (appPrefs.displayFileSizes || entry.isDirectory || entry.isApplication) {
                        Text(
                            text = sizeText,
                            fontSize = 11.sp,
                            color = accent,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "•",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = timestampText,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!isSelectionMode) {
                Box {
                    IconButton(
                        onClick = { showMenu = true },
                        modifier = Modifier.testTag("recent_file_more_${entry.name}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.documents_options_for_desc, entry.name),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    RecentFileDropdownMenu(
                        entry = entry,
                        expanded = showMenu,
                        onDismiss = { showMenu = false },
                        accent = accent,
                        onOpen = onOpen,
                        onOpenByPath = onOpenByPath,
                        onShare = onShare,
                        onRename = onRename,
                        onViewDetails = onViewDetails,
                        onDelete = onDelete
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentFileGridTile(
    entry: RecentFileEntity,
    fileItem: FileItem,
    accent: Color,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onOpenByPath: () -> Unit,
    onViewDetails: () -> Unit
) {
    val appPrefs = LocalAppPreferences.current
    val (icon, iconColor) = when {
        entry.isApplication -> Icons.Default.Android to Color(0xFF10B981)
        entry.isDirectory -> Icons.Default.Folder to Color(0xFFF59E0B)
        else -> getFileIcon(fileItem)
    }
    val displayName = AppFormatting.formatDisplayFileName(fileItem, appPrefs.showFileExtensions)
    val subtitle = if (!entry.fileExists) {
        stringResource(R.string.recent_files_missing_badge)
    } else if (appPrefs.displayFileSizes || entry.isDirectory || entry.isApplication) {
        formatRecentItemSize(entry, fileItem)
    } else {
        entry.displayTypeLabel
    }
    var showMenu by remember { mutableStateOf(false) }

    val showThumbnail = !entry.isDirectory &&
        !entry.isApplication &&
        entry.fileExists &&
        (fileItem.category == FileCategory.IMAGES || fileItem.category == FileCategory.VIDEOS) &&
        (fileItem.contentUriString != null || File(fileItem.path).exists())
    val thumbModel: Any? = if (showThumbnail) (fileItem.contentUriString ?: File(fileItem.path)) else null

    Box {
        BrowseIconGridTile(
            title = displayName,
            subtitle = subtitle,
            icon = icon,
            iconTint = iconColor,
            isFolder = entry.isDirectory,
            isVideo = fileItem.category == FileCategory.VIDEOS,
            isSelected = isSelected,
            showSelectionIndicator = isSelectionMode,
            thumbnailModel = thumbModel,
            accentColor = accent,
            testTag = "recent_file_row_${entry.name}",
            moreButtonTestTag = "recent_file_more_${entry.name}",
            thumbnailSlot = if (entry.isApplication) {
                { RecentItemThumbnail(entry = entry, fileItem = fileItem, size = 48.dp) }
            } else null,
            onClick = onClick,
            onLongClick = onLongClick,
            onMoreClick = if (!isSelectionMode) ({ showMenu = true }) else null
        )
        RecentFileDropdownMenu(
            entry = entry,
            expanded = showMenu,
            onDismiss = { showMenu = false },
            accent = accent,
            onOpen = onOpen,
            onOpenByPath = onOpenByPath,
            onShare = onShare,
            onRename = onRename,
            onViewDetails = onViewDetails,
            onDelete = onDelete
        )
    }
}

@Composable
private fun RecentFileDropdownMenu(
    entry: RecentFileEntity,
    expanded: Boolean,
    onDismiss: () -> Unit,
    accent: Color,
    onOpen: () -> Unit,
    onOpenByPath: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onViewDetails: () -> Unit,
    onDelete: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.documents_menu_open)) },
            leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = null) },
            onClick = { onDismiss(); onOpen() }
        )
        if (!entry.isApplication) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_open_by_path)) },
                leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null, tint = accent) },
                modifier = Modifier.testTag("recent_menu_open_by_path_${entry.name}"),
                onClick = { onDismiss(); onOpenByPath() }
            )
        }
        if (!entry.isApplication && !entry.isDirectory && entry.fileExists) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.documents_menu_share)) },
                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                modifier = Modifier.testTag("recent_menu_share_${entry.name}"),
                onClick = { onDismiss(); onShare() }
            )
        }
        if (!entry.isApplication && entry.fileExists) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.documents_menu_rename)) },
                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                onClick = { onDismiss(); onRename() }
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.recent_files_view_details)) },
            leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
            onClick = { onDismiss(); onViewDetails() }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            onClick = { onDismiss(); onDelete() }
        )
    }
}

@Composable
private fun RecentDetailRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun dateGroupLabelRes(group: RecentDateGroup): Int = when (group) {
    RecentDateGroup.TODAY -> R.string.recent_date_today
    RecentDateGroup.YESTERDAY -> R.string.recent_date_yesterday
    RecentDateGroup.EARLIER_THIS_WEEK -> R.string.recent_date_this_week
    RecentDateGroup.OLDER -> R.string.recent_date_older
    RecentDateGroup.UNKNOWN_DATE -> R.string.recent_date_unknown
}

private fun filterLabelRes(filter: RecentFilesFilter): Int = when (filter) {
    RecentFilesFilter.ALL -> R.string.downloads_filter_all
    RecentFilesFilter.IMAGES -> R.string.downloads_filter_images
    RecentFilesFilter.VIDEOS -> R.string.downloads_filter_videos
    RecentFilesFilter.MUSIC -> R.string.downloads_filter_music
    RecentFilesFilter.DOCUMENTS -> R.string.downloads_filter_documents
    RecentFilesFilter.FILES -> R.string.recent_filter_files
    RecentFilesFilter.FOLDERS -> R.string.recent_filter_folders
    RecentFilesFilter.APPLICATIONS -> R.string.downloads_filter_apks
}

private fun sortLabelRes(sort: RecentFilesSort): Int = when (sort) {
    RecentFilesSort.NEWEST_ADDED -> R.string.recent_sort_newest_added
    RecentFilesSort.NAME -> R.string.sort_name
    RecentFilesSort.SIZE -> R.string.recent_sort_size
    RecentFilesSort.FILE_TYPE -> R.string.sort_type
}

private fun formatSourceLabel(sourceMethod: String): String = when (sourceMethod) {
    RecentFileEntity.SOURCE_MEDIA_STORE -> "MediaStore"
    RecentFileEntity.SOURCE_FILE_OBSERVER -> "File Monitor"
    RecentFileEntity.SOURCE_LINKUP_ACTION -> "LinkUp"
    RecentFileEntity.SOURCE_SAF -> "External Storage (SAF)"
    RecentFileEntity.SOURCE_PACKAGE_MANAGER -> "Package Manager"
    RecentFileEntity.SOURCE_INCREMENTAL_SYNC -> "Incremental Sync"
    else -> sourceMethod
}

private fun formatActionLabel(actionType: String): String = when (actionType) {
    RecentFileEntity.ACTION_DOWNLOADED -> "Downloaded"
    RecentFileEntity.ACTION_CREATED -> "Created"
    RecentFileEntity.ACTION_EXTRACTED -> "Extracted"
    RecentFileEntity.ACTION_FOLDER_CREATED -> "Folder created"
    RecentFileEntity.ACTION_APP_INSTALLED -> "App installed"
    RecentFileEntity.ACTION_ADDED -> "Added"
    else -> actionType
}
