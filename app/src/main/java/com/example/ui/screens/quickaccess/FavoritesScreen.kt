package com.example.ui.screens.quickaccess

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.FavoriteFilter
import com.example.data.model.FavoriteItem
import com.example.data.model.FavoriteSortBy
import com.example.data.model.FileCategory
import com.example.ui.components.BrowseIconGridTile
import com.example.ui.components.BrowseViewMode
import com.example.ui.components.BrowseViewModePage
import com.example.ui.components.EmptySearchResultsState
import com.example.ui.components.FileDestinationMode
import com.example.ui.components.FileDestinationPickerDialog
import com.example.ui.components.FileMoveToTrashConfirmDialog
import com.example.ui.components.FileRenameDialog
import com.example.ui.components.ViewModeSwitchButton
import com.example.ui.components.getFileIcon
import com.example.ui.components.rememberBrowseViewMode
import com.example.ui.components.responsiveIconGridColumns
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.LocalAppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun FavoritesScreen(
    favoriteItems: List<FavoriteItem>,
    onOpenItem: (FavoriteItem) -> Unit,
    onShareItem: (FavoriteItem) -> Unit,
    onRemoveFavorite: (FavoriteItem) -> Unit,
    onRemoveSelected: (List<FavoriteItem>) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onRenameItem: (FavoriteItem, String) -> Unit = { _, _ -> },
    onMoveItem: (FavoriteItem, String) -> Unit = { _, _ -> },
    onCopyItem: (FavoriteItem, String) -> Unit = { _, _ -> },
    onDeleteItem: (FavoriteItem) -> Unit = {},
    getQuickFolders: () -> List<File> = { emptyList() },
    listSubdirectories: suspend (String) -> List<File> = { emptyList() },
    onCreateFolder: suspend (String, String) -> File? = { _, _ -> null },
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    onOpenWithItem: (FavoriteItem) -> Unit = {}
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val appPrefs = LocalAppPreferences.current
    val primaryAccent = appPrefs.accentColor

    val isSearchFiltering = externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL
    var selectedFilter by remember { mutableStateOf(FavoriteFilter.ALL) }
    var sortBy by remember { mutableStateOf(FavoriteSortBy.NAME) }
    var sortAscending by remember { mutableStateOf(true) }
    var showSortMenu by remember { mutableStateOf(false) }

    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedKeys by remember { mutableStateOf(setOf<String>()) }

    var itemForDetails by remember { mutableStateOf<FavoriteItem?>(null) }
    var itemToRename by remember { mutableStateOf<FavoriteItem?>(null) }
    var itemToDelete by remember { mutableStateOf<FavoriteItem?>(null) }
    var destinationTarget by remember { mutableStateOf<Pair<FavoriteItem, FileDestinationMode>?>(null) }

    // Keep selected keys synchronized with active items
    val existingKeySet = remember(favoriteItems) { favoriteItems.map { it.normalizedPath }.toSet() }
    val activeSelectedKeys = remember(selectedKeys, existingKeySet) {
        selectedKeys.intersect(existingKeySet)
    }
    if (selectedKeys != activeSelectedKeys) {
        selectedKeys = activeSelectedKeys
    }
    if (isSelectionMode && favoriteItems.isEmpty()) {
        isSelectionMode = false
        selectedKeys = emptySet()
    }

    val filteredSortedItems = remember(favoriteItems, selectedFilter, externalSearchQuery, externalTypeFilter, sortBy, sortAscending) {
        val filtered = favoriteItems.filter { item ->
            item.matchesFilter(selectedFilter) &&
                UnifiedSearchMatcher.matchesFavoriteItem(item, externalSearchQuery, externalTypeFilter)
        }
        val comparator = Comparator<FavoriteItem> { a, b ->
            val cmp = when (sortBy) {
                FavoriteSortBy.NAME -> a.name.compareTo(b.name, ignoreCase = true)
                FavoriteSortBy.FILE_TYPE -> {
                    val typeCmp = a.fileTypeLabel.compareTo(b.fileTypeLabel, ignoreCase = true)
                    if (typeCmp != 0) typeCmp else a.name.compareTo(b.name, ignoreCase = true)
                }
                FavoriteSortBy.FILE_SIZE -> {
                    val sizeCmp = a.sizeBytes.compareTo(b.sizeBytes)
                    if (sizeCmp != 0) sizeCmp else a.name.compareTo(b.name, ignoreCase = true)
                }
            }
            if (sortAscending) cmp else -cmp
        }
        filtered.sortedWith(comparator)
    }

    val selectedItems = remember(favoriteItems, activeSelectedKeys) {
        favoriteItems.filter { activeSelectedKeys.contains(it.normalizedPath) }
    }

    val (viewMode, setViewMode) = rememberBrowseViewMode(BrowseViewModePage.FAVORITES)

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    LaunchedEffect(selectedFilter, externalSearchQuery, externalTypeFilter, sortBy, sortAscending) {
        listState.scrollToItem(0)
        gridState.scrollToItem(0)
    }

    BackHandler(enabled = isSelectionMode) {
        isSelectionMode = false
        selectedKeys = emptySet()
    }

    val subtitleText = if (favoriteItems.isEmpty()) {
        null
    } else {
        stringResource(R.string.items_count_fmt, favoriteItems.size)
    }

    ToolPageLayout(
        title = stringResource(R.string.favorites_title),
        pageTagKey = "Favorites",
        icon = Icons.Default.Star,
        iconBg = Color(0xFFF59E0B),
        subtitle = subtitleText,
        onBack = {
            if (isSelectionMode) {
                isSelectionMode = false
                selectedKeys = emptySet()
            } else {
                onBack()
            }
        },
        modifier = modifier.testTag("favorites_screen"),
        actions = {
            if (favoriteItems.isNotEmpty()) {
                if (!isSelectionMode) {
                    IconButton(
                        onClick = { isSelectionMode = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("favorites_enter_select_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckBox,
                            contentDescription = stringResource(R.string.favorites_select_desc),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                ViewModeSwitchButton(
                    currentMode = viewMode,
                    onSelectMode = setViewMode,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    testTag = "favorites_view_mode_button"
                )

                Box {
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("favorites_sort_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sort,
                            contentDescription = stringResource(R.string.favorites_sort_desc),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        FavoriteSortBy.entries.forEach { option ->
                            val isSelected = sortBy == option
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(option.labelRes),
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) primaryAccent else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                trailingIcon = {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = if (sortAscending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                                            contentDescription = stringResource(
                                                if (sortAscending) R.string.sort_ascending_desc else R.string.sort_descending_desc
                                            ),
                                            tint = primaryAccent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                },
                                onClick = {
                                    if (sortBy == option) {
                                        sortAscending = !sortAscending
                                    } else {
                                        sortBy = option
                                        sortAscending = when (option) {
                                            FavoriteSortBy.NAME, FavoriteSortBy.FILE_TYPE -> true
                                            FavoriteSortBy.FILE_SIZE -> false
                                        }
                                    }
                                    showSortMenu = false
                                },
                                modifier = Modifier.testTag("favorites_sort_${option.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Filter bar directly below the title
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("favorites_filter_bar"),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(FavoriteFilter.entries) { filter ->
                    val isSelected = selectedFilter == filter
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedFilter = filter },
                        label = {
                            Text(
                                text = stringResource(filter.labelRes),
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = primaryAccent,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("favorites_filter_${filter.name.lowercase()}")
                    )
                }
            }

            // Selection mode bar (Select All, Cancel, Remove selected from Favorites)
            if (isSelectionMode) {
                FavoritesSelectionActionBar(
                    selectedCount = activeSelectedKeys.size,
                    allSelected = filteredSortedItems.isNotEmpty() &&
                        filteredSortedItems.all { activeSelectedKeys.contains(it.normalizedPath) },
                    primaryAccent = primaryAccent,
                    onSelectAll = {
                        selectedKeys = filteredSortedItems.map { it.normalizedPath }.toSet()
                    },
                    onCancel = {
                        isSelectionMode = false
                        selectedKeys = emptySet()
                    },
                    onRemoveSelected = {
                        if (selectedItems.isNotEmpty()) {
                            onRemoveSelected(selectedItems)
                            isSelectionMode = false
                            selectedKeys = emptySet()
                        }
                    }
                )
            }

            // Favorites list or empty state underneath filter & selection bar
            when {
                favoriteItems.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 80.dp)
                            .testTag("favorites_empty_state"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 24.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.StarOutline,
                                    contentDescription = stringResource(R.string.favorites_empty_title),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.favorites_empty_title),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.favorites_empty_message),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                filteredSortedItems.isEmpty() && isSearchFiltering -> {
                    EmptySearchResultsState(
                        query = externalSearchQuery.trim(),
                        categoryLabel = stringResource(R.string.favorites_title),
                        accentColor = primaryAccent,
                        onClearSearch = onClearExternalSearch,
                        testTag = "favorites_search_empty_state",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 80.dp)
                    )
                }

                filteredSortedItems.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 80.dp)
                            .testTag("favorites_filtered_empty_state"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.StarOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = stringResource(
                                    R.string.favorites_filtered_empty_title,
                                    stringResource(selectedFilter.labelRes)
                                ),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.favorites_filtered_empty_msg),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                viewMode == BrowseViewMode.ICON -> {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val columns = responsiveIconGridColumns(maxWidth.value)
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            state = gridState,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("favorites_items_grid"),
                            contentPadding = PaddingValues(bottom = 96.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            gridItems(filteredSortedItems, key = { it.normalizedPath }) { item ->
                                val isSelected = activeSelectedKeys.contains(item.normalizedPath)
                                FavoriteItemGridTile(
                                    item = item,
                                    primaryAccent = primaryAccent,
                                    isSelectionMode = isSelectionMode,
                                    isSelected = isSelected,
                                    onToggleSelect = {
                                        isSelectionMode = true
                                        selectedKeys = if (isSelected) {
                                            selectedKeys - item.normalizedPath
                                        } else {
                                            selectedKeys + item.normalizedPath
                                        }
                                    },
                                    onClick = {
                                        if (isSelectionMode) {
                                            selectedKeys = if (isSelected) {
                                                selectedKeys - item.normalizedPath
                                            } else {
                                                selectedKeys + item.normalizedPath
                                            }
                                        } else {
                                            onOpenItem(item)
                                        }
                                    },
                                    onOpen = { onOpenItem(item) },
                                    onShare = { onShareItem(item) },
                                    onRename = { itemToRename = item },
                                    onMove = { destinationTarget = item to FileDestinationMode.MOVE },
                                    onCopy = { destinationTarget = item to FileDestinationMode.COPY },
                                    onDelete = { itemToDelete = item },
                                    onRemoveFavorite = { onRemoveFavorite(item) },
                                    onDetails = { itemForDetails = item },
                                    onOpenWith = { onOpenWithItem(item) }
                                )
                            }
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("favorites_items_list"),
                        contentPadding = PaddingValues(bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredSortedItems, key = { it.normalizedPath }) { item ->
                            val isSelected = activeSelectedKeys.contains(item.normalizedPath)
                            FavoriteItemRow(
                                item = item,
                                isDark = isDark,
                                primaryAccent = primaryAccent,
                                isSelectionMode = isSelectionMode,
                                isSelected = isSelected,
                                onToggleSelect = {
                                    isSelectionMode = true
                                    selectedKeys = if (isSelected) {
                                        selectedKeys - item.normalizedPath
                                    } else {
                                        selectedKeys + item.normalizedPath
                                    }
                                },
                                onClick = {
                                    if (isSelectionMode) {
                                        selectedKeys = if (isSelected) {
                                            selectedKeys - item.normalizedPath
                                        } else {
                                            selectedKeys + item.normalizedPath
                                        }
                                    } else {
                                        onOpenItem(item)
                                    }
                                },
                                onOpen = { onOpenItem(item) },
                                onShare = { onShareItem(item) },
                                onRename = { itemToRename = item },
                                onMove = { destinationTarget = item to FileDestinationMode.MOVE },
                                onCopy = { destinationTarget = item to FileDestinationMode.COPY },
                                onDelete = { itemToDelete = item },
                                onRemoveFavorite = { onRemoveFavorite(item) },
                                onDetails = { itemForDetails = item },
                                onOpenWith = { onOpenWithItem(item) }
                            )
                        }
                    }
                }
            }
        }
    }

    // Rename Dialog
    itemToRename?.let { target ->
        FileRenameDialog(
            file = target.toFileItem(),
            primaryAccent = primaryAccent,
            titleText = stringResource(R.string.downloads_rename_item_title),
            onDismiss = { itemToRename = null },
            onConfirmRename = { newName ->
                onRenameItem(target, newName)
                itemToRename = null
            }
        )
    }

    // Move / Copy Destination Picker
    destinationTarget?.let { (target, mode) ->
        FileDestinationPickerDialog(
            file = target.toFileItem(),
            mode = mode,
            primaryAccent = primaryAccent,
            getQuickFolders = getQuickFolders,
            listSubdirectories = listSubdirectories,
            onCreateFolder = onCreateFolder,
            onDismiss = { destinationTarget = null },
            onConfirmDestination = { destPath ->
                when (mode) {
                    FileDestinationMode.MOVE -> onMoveItem(target, destPath)
                    FileDestinationMode.COPY -> onCopyItem(target, destPath)
                }
                destinationTarget = null
            }
        )
    }

    // Move to Trash Confirmation Dialog
    itemToDelete?.let { target ->
        FileMoveToTrashConfirmDialog(
            item = target.toFileItem(),
            onDismiss = { itemToDelete = null },
            onConfirm = {
                onDeleteItem(target)
                itemToDelete = null
            }
        )
    }

    // Details Dialog (Name, File type, File size, Location)
    itemForDetails?.let { detailItem ->
        AlertDialog(
            onDismissRequest = { itemForDetails = null },
            title = {
                Text(
                    text = stringResource(R.string.favorites_details_title),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("favorites_details_dialog_title")
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    FavoriteDetailField(label = stringResource(R.string.detail_name), value = detailItem.name)
                    FavoriteDetailField(
                        label = stringResource(R.string.documents_detail_file_type),
                        value = if (detailItem.isDirectory) {
                            detailItem.fileTypeLabel
                        } else {
                            "${detailItem.fileTypeLabel} (${detailItem.mimeType})"
                        }
                    )
                    FavoriteDetailField(
                        label = stringResource(R.string.documents_detail_file_size),
                        value = if (detailItem.isDirectory) {
                            detailItem.formattedSize
                        } else {
                            stringResource(R.string.documents_size_bytes_fmt, detailItem.formattedSize, detailItem.sizeBytes)
                        }
                    )
                    FavoriteDetailField(
                        label = stringResource(R.string.detail_location),
                        value = detailItem.locationDisplay
                    )
                    if (!detailItem.isAvailable) {
                        FavoriteDetailField(
                            label = stringResource(R.string.detail_status),
                            value = stringResource(R.string.favorites_unavailable_msg)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = detailItem
                        itemForDetails = null
                        if (target.isAvailable) {
                            onOpenItem(target)
                        } else {
                            onRemoveFavorite(target)
                        }
                    }
                ) {
                    Text(
                        text = if (detailItem.isAvailable) {
                            stringResource(R.string.favorites_open)
                        } else {
                            stringResource(R.string.favorites_remove)
                        },
                        color = primaryAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { itemForDetails = null }) {
                    Text(stringResource(R.string.action_ok))
                }
            }
        )
    }
}

@Composable
private fun FavoritesSelectionActionBar(
    selectedCount: Int,
    allSelected: Boolean,
    primaryAccent: Color,
    onSelectAll: () -> Unit,
    onCancel: () -> Unit,
    onRemoveSelected: () -> Unit
) {
    Surface(
        color = primaryAccent.copy(alpha = 0.14f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, primaryAccent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .testTag("favorites_selection_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("favorites_cancel_selection_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.action_cancel),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.files_selected_count, selectedCount),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = onSelectAll,
                        enabled = !allSelected,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("favorites_select_all_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SelectAll,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.favorites_select_all),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("favorites_selection_cancel_text_button")
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (selectedCount > 0) {
                HorizontalDivider(color = primaryAccent.copy(alpha = 0.2f))
                Button(
                    onClick = onRemoveSelected,
                    colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("favorites_remove_selected_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.StarOutline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.favorites_remove_selected),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteItemRow(
    item: FavoriteItem,
    isDark: Boolean,
    primaryAccent: Color,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onClick: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onRemoveFavorite: () -> Unit,
    onDetails: () -> Unit,
    onOpenWith: () -> Unit = {}
) {
    val (icon, iconColor) = getFileIcon(item.toFileItem())
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = if (isSelected) {
            primaryAccent.copy(alpha = 0.14f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.78f else 0.90f)
        },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isSelected) 1.2.dp else 0.6.dp,
                color = if (isSelected) primaryAccent else MaterialTheme.colorScheme.outline.copy(alpha = 0.16f),
                shape = RoundedCornerShape(12.dp)
            )
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onToggleSelect
            )
            .testTag("favorite_item_${item.name}")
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
                    colors = CheckboxDefaults.colors(
                        checkedColor = primaryAccent,
                        uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }

            FavoriteItemThumbnail(
                item = item,
                fallbackIcon = icon,
                fallbackColor = iconColor
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.isAvailable) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!item.isAvailable) {
                        Surface(
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.favorites_unavailable_badge),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "${item.fileTypeLabel} • ${item.formattedSize}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(11.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = item.locationDisplay,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("favorite_more_${item.name}")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.downloads_more_options_desc, item.name),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                FavoriteItemDropdownMenu(
                    item = item,
                    expanded = menuExpanded,
                    onDismiss = { menuExpanded = false },
                    primaryAccent = primaryAccent,
                    onOpen = onOpen,
                    onOpenWith = onOpenWith,
                    onShare = onShare,
                    onRename = onRename,
                    onMove = onMove,
                    onCopy = onCopy,
                    onDelete = onDelete,
                    onRemoveFavorite = onRemoveFavorite,
                    onDetails = onDetails
                )
            }
        }
    }
}

@Composable
private fun FavoriteItemGridTile(
    item: FavoriteItem,
    primaryAccent: Color,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onClick: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onRemoveFavorite: () -> Unit,
    onDetails: () -> Unit,
    onOpenWith: () -> Unit = {}
) {
    val fileItem = remember(item) { item.toFileItem() }
    val (icon, iconColor) = getFileIcon(fileItem)
    val isMedia = !item.isDirectory && item.isAvailable &&
        (fileItem.category == FileCategory.IMAGES || fileItem.category == FileCategory.VIDEOS)
    val thumbModel: Any? = remember(item.path, item.contentUriString, isMedia) {
        if (!isMedia) null
        else item.contentUriString?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
            ?: File(item.path).takeIf { it.exists() }
    }
    var menuExpanded by remember { mutableStateOf(false) }

    Box {
        BrowseIconGridTile(
            title = item.name,
            subtitle = if (item.isDirectory) item.fileTypeLabel else item.formattedSize,
            icon = icon,
            iconTint = iconColor,
            isFolder = item.isDirectory,
            isVideo = fileItem.category == FileCategory.VIDEOS,
            thumbnailModel = thumbModel,
            isSelected = isSelected,
            showSelectionIndicator = isSelectionMode,
            accentColor = primaryAccent,
            testTag = "favorite_item_${item.name}",
            moreButtonTestTag = "favorite_more_${item.name}",
            onClick = onClick,
            onLongClick = onToggleSelect,
            onMoreClick = { menuExpanded = true },
            badgeContent = {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = Color(0xFFF59E0B),
                    modifier = Modifier.size(16.dp)
                )
            }
        )
        FavoriteItemDropdownMenu(
            item = item,
            expanded = menuExpanded,
            onDismiss = { menuExpanded = false },
            primaryAccent = primaryAccent,
            onOpen = onOpen,
            onOpenWith = onOpenWith,
            onShare = onShare,
            onRename = onRename,
            onMove = onMove,
            onCopy = onCopy,
            onDelete = onDelete,
            onRemoveFavorite = onRemoveFavorite,
            onDetails = onDetails
        )
    }
}

@Composable
private fun FavoriteItemDropdownMenu(
    item: FavoriteItem,
    expanded: Boolean,
    onDismiss: () -> Unit,
    primaryAccent: Color,
    onOpen: () -> Unit,
    onOpenWith: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onRemoveFavorite: () -> Unit,
    onDetails: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.favorites_open), fontWeight = FontWeight.Medium) },
            leadingIcon = {
                Icon(imageVector = Icons.Default.OpenInNew, contentDescription = null, tint = primaryAccent)
            },
            onClick = { onDismiss(); onOpen() },
            modifier = Modifier.testTag("favorite_menu_open_${item.name}")
        )
        if (!item.isDirectory && item.isAvailable &&
            com.example.util.ImageIntentHelper.isImageFileItem(item.toFileItem())
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_open_with), fontWeight = FontWeight.Medium) },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.OpenInNew, contentDescription = null, tint = primaryAccent)
                },
                onClick = { onDismiss(); onOpenWith() },
                modifier = Modifier.testTag("favorite_menu_open_with_${item.name}")
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.favorites_share), fontWeight = FontWeight.Medium) },
            leadingIcon = {
                Icon(imageVector = Icons.Default.Share, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            onClick = { onDismiss(); onShare() },
            modifier = Modifier.testTag("favorite_menu_share_${item.name}")
        )
        if (item.isAvailable) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.documents_menu_rename), fontWeight = FontWeight.Medium) },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                onClick = { onDismiss(); onRename() },
                modifier = Modifier.testTag("favorite_menu_rename_${item.name}")
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.documents_menu_move), fontWeight = FontWeight.Medium) },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.DriveFileMove, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                onClick = { onDismiss(); onMove() },
                modifier = Modifier.testTag("favorite_menu_move_${item.name}")
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.documents_menu_copy), fontWeight = FontWeight.Medium) },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.FileCopy, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                onClick = { onDismiss(); onCopy() },
                modifier = Modifier.testTag("favorite_menu_copy_${item.name}")
            )
            DropdownMenuItem(
                text = {
                    Text(stringResource(R.string.action_delete), fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.error)
                },
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                },
                onClick = { onDismiss(); onDelete() },
                modifier = Modifier.testTag("favorite_menu_delete_${item.name}")
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.favorites_remove), fontWeight = FontWeight.Medium) },
            leadingIcon = {
                Icon(imageVector = Icons.Default.StarOutline, contentDescription = null, tint = Color(0xFFF59E0B))
            },
            onClick = { onDismiss(); onRemoveFavorite() },
            modifier = Modifier.testTag("favorite_menu_remove_${item.name}")
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.favorites_details), fontWeight = FontWeight.Medium) },
            leadingIcon = {
                Icon(imageVector = Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            onClick = { onDismiss(); onDetails() },
            modifier = Modifier.testTag("favorite_menu_details_${item.name}")
        )
    }
}

@Composable
private fun FavoriteItemThumbnail(
    item: FavoriteItem,
    fallbackIcon: androidx.compose.ui.graphics.vector.ImageVector,
    fallbackColor: Color
) {
    val file = remember(item.path) { File(item.path) }
    val modelData: Any? = remember(item.path, item.contentUriString) {
        when {
            item.path.isNotBlank() && file.exists() -> file
            !item.contentUriString.isNullOrBlank() -> Uri.parse(item.contentUriString)
            else -> null
        }
    }

    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(fallbackColor.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = fallbackIcon,
            contentDescription = item.fileTypeLabel,
            tint = fallbackColor,
            modifier = Modifier.size(24.dp)
        )

        if (!item.isDirectory && item.category == FileCategory.IMAGES && modelData != null) {
            AsyncImage(
                model = modelData,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(10.dp))
            )
        } else if (!item.isDirectory && item.category == FileCategory.VIDEOS && file.exists()) {
            val videoThumb by produceState<Bitmap?>(initialValue = null, item.path) {
                value = withContext(Dispatchers.IO) {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(file.absolutePath)
                        retriever.getFrameAtTime(0)
                    } catch (_: Exception) {
                        null
                    } finally {
                        try {
                            retriever.release()
                        } catch (_: Exception) {
                        }
                    }
                }
            }
            videoThumb?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                )
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoriteDetailField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
