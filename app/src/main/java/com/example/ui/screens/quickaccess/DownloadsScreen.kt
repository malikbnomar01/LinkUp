package com.example.ui.screens.quickaccess

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.ui.components.EmptySearchResultsState
import com.example.ui.components.FileDestinationMode
import com.example.ui.components.FileDestinationPickerDialog
import com.example.ui.components.FileDetailsDialog
import com.example.ui.components.FileMoveToTrashConfirmDialog
import com.example.ui.components.FileRenameDialog
import com.example.ui.components.getFileIcon
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.AppFormatting
import com.example.util.LocalAppPreferences
import java.io.File

private enum class DownloadsFilter(val label: String) {
    ALL("All"),
    FOLDERS("Folders"),
    DOCUMENTS("Documents"),
    MEDIA("Media"),
    ARCHIVES("Archives"),
    APK("APK")
}

@Composable
fun DownloadsScreen(
    items: List<FileItem>,
    rootPath: String,
    currentPath: String,
    hasStoragePermission: Boolean,
    confirmBeforeDelete: Boolean,
    favoritePaths: Set<String> = emptySet(),
    onRequestStoragePermission: () -> Unit,
    onRefresh: () -> Unit,
    onNavigateToFolder: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onOpenItem: (FileItem) -> Unit,
    onShareItem: (FileItem) -> Unit,
    onRenameItem: (FileItem, String) -> Unit,
    onMoveItem: (FileItem, String) -> Unit,
    onCopyItem: (FileItem, String) -> Unit,
    onDeleteItem: (FileItem) -> Unit,
    onToggleFavorite: (FileItem) -> Unit,
    getQuickFolders: () -> List<File>,
    listSubdirectories: suspend (String) -> List<File>,
    onCreateFolder: suspend (String, String) -> File?,
    onBack: () -> Unit,
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    onOpenWithItem: (FileItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val appPrefs = LocalAppPreferences.current
    val primaryAccent = appPrefs.accentColor

    var selectedFilter by remember { mutableStateOf(DownloadsFilter.ALL) }
    var itemForRename by remember { mutableStateOf<FileItem?>(null) }
    var destinationTarget by remember { mutableStateOf<Pair<FileItem, FileDestinationMode>?>(null) }
    var itemForDeleteConfirm by remember { mutableStateOf<FileItem?>(null) }
    var itemForDetails by remember { mutableStateOf<FileItem?>(null) }
    val isSearchFiltering = externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL

    val canNavigateUp = remember(rootPath, currentPath) {
        currentPath.isNotBlank() &&
            currentPath.trimEnd('/') != rootPath.trimEnd('/')
    }

    val currentFolderSubtitle = remember(rootPath, currentPath) {
        if (!canNavigateUp) {
            null
        } else {
            val rel = currentPath.removePrefix(rootPath).trimStart('/')
            if (rel.isBlank()) null else "Downloads / $rel"
        }
    }

    BackHandler(enabled = canNavigateUp) {
        onNavigateUp()
    }

    val filteredItems = remember(items, selectedFilter, externalSearchQuery, externalTypeFilter) {
        items
            .filter { item ->
                val matchesCategory = when (selectedFilter) {
                    DownloadsFilter.ALL -> true
                    DownloadsFilter.FOLDERS -> item.isDirectory
                    DownloadsFilter.DOCUMENTS -> !item.isDirectory && (
                        item.category == FileCategory.DOCUMENTS ||
                            item.category == FileCategory.PDF ||
                            item.extension.lowercase() in listOf(
                                "pdf", "doc", "docx", "txt", "xlsx", "xls", "pptx", "ppt", "md", "csv", "json", "xml", "log"
                            )
                        )
                    DownloadsFilter.MEDIA -> !item.isDirectory && (
                        item.category == FileCategory.IMAGES ||
                            item.category == FileCategory.VIDEOS ||
                            item.category == FileCategory.AUDIO
                        )
                    DownloadsFilter.ARCHIVES -> !item.isDirectory && (
                        item.category == FileCategory.ARCHIVES ||
                            item.extension.lowercase() in listOf("zip", "rar", "7z", "tar", "gz")
                        )
                    DownloadsFilter.APK -> !item.isDirectory && (
                        item.category == FileCategory.APK ||
                            item.extension.equals("apk", ignoreCase = true)
                        )
                }
                matchesCategory && UnifiedSearchMatcher.matchesFileItem(item, externalSearchQuery, externalTypeFilter)
            }
            .sortedWith(
                compareByDescending<FileItem> { it.isDirectory }
                    .thenBy { it.name.lowercase() }
            )
    }

    val listState = rememberLazyListState()
    LaunchedEffect(selectedFilter, externalSearchQuery, externalTypeFilter, currentPath) {
        listState.scrollToItem(0)
    }

    ToolPageLayout(
        title = "Downloads",
        icon = Icons.Default.Download,
        iconBg = Color(0xFF10B981),
        subtitle = currentFolderSubtitle,
        onBack = {
            if (canNavigateUp) onNavigateUp() else onBack()
        },
        modifier = modifier.testTag("downloads_screen"),
        actions = {
            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("downloads_refresh_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh Downloads",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {

            if (canNavigateUp) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigateUp() }
                        .testTag("downloads_up_bar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 44.dp)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Up to parent folder",
                            tint = primaryAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = currentFolderSubtitle ?: "Downloads",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Up",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryAccent
                        )
                    }
                }
            }

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("downloads_filter_bar"),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(DownloadsFilter.entries) { filter ->
                    val isSelected = selectedFilter == filter
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedFilter = filter },
                        label = {
                            Text(
                                text = filter.label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = primaryAccent,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("downloads_filter_${filter.name.lowercase()}")
                    )
                }
            }

            when {
                !hasStoragePermission && items.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 80.dp)
                            .testTag("downloads_permission_state"),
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
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "Storage permission required",
                                    tint = primaryAccent,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            Text(
                                text = "Storage Access Required",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Allow storage access so LinkUp can display files and folders from your Downloads directory.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = onRequestStoragePermission,
                                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("downloads_grant_permission_button")
                            ) {
                                Text("Grant Storage Access", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                filteredItems.isEmpty() && isSearchFiltering -> {
                    EmptySearchResultsState(
                        query = externalSearchQuery.trim(),
                        categoryLabel = "Downloads",
                        accentColor = primaryAccent,
                        onClearSearch = onClearExternalSearch,
                        testTag = "downloads_search_empty_state",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 80.dp)
                    )
                }

                filteredItems.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 80.dp)
                            .testTag("downloads_empty_state"),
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
                                    imageVector = Icons.Default.Download,
                                    contentDescription = "Downloads empty",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            Text(
                                text = if (selectedFilter == DownloadsFilter.ALL) {
                                    "No items in Downloads"
                                } else {
                                    "No ${selectedFilter.label.lowercase()} found"
                                },
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (canNavigateUp) {
                                    "This subfolder inside Downloads is empty."
                                } else {
                                    "Files and folders saved in your device Downloads folder will appear here."
                                },
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("downloads_items_list"),
                        contentPadding = PaddingValues(bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredItems, key = { it.path }) { item ->
                            val normalizedPath = remember(item.path) {
                                runCatching { File(item.path).canonicalPath }.getOrDefault(item.path)
                            }
                            val isFavorite = favoritePaths.contains(normalizedPath) ||
                                favoritePaths.contains(item.path)
                            DownloadItemRow(
                                item = item,
                                isDark = isDark,
                                primaryAccent = primaryAccent,
                                isFavorite = isFavorite,
                                onClick = {
                                    if (item.isDirectory) {
                                        onNavigateToFolder(item.path)
                                    } else {
                                        onOpenItem(item)
                                    }
                                },
                                onOpen = {
                                    if (item.isDirectory) {
                                        onNavigateToFolder(item.path)
                                    } else {
                                        onOpenItem(item)
                                    }
                                },
                                onShare = { onShareItem(item) },
                                onRename = { itemForRename = item },
                                onMove = { destinationTarget = item to FileDestinationMode.MOVE },
                                onCopy = { destinationTarget = item to FileDestinationMode.COPY },
                                onToggleFavorite = { onToggleFavorite(item) },
                                onDelete = {
                                    if (confirmBeforeDelete) {
                                        itemForDeleteConfirm = item
                                    } else {
                                        onDeleteItem(item)
                                    }
                                },
                                onDetails = { itemForDetails = item },
                                onOpenWith = { onOpenWithItem(item) }
                            )
                        }
                    }
                }
            }
        }
    }

    itemForRename?.let { target ->
        FileRenameDialog(
            file = target,
            primaryAccent = primaryAccent,
            titleText = "Rename Item",
            onDismiss = { itemForRename = null },
            onConfirmRename = { newName ->
                onRenameItem(target, newName)
                itemForRename = null
            }
        )
    }

    destinationTarget?.let { (target, mode) ->
        FileDestinationPickerDialog(
            file = target,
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

    itemForDeleteConfirm?.let { target ->
        FileMoveToTrashConfirmDialog(
            item = target,
            onDismiss = { itemForDeleteConfirm = null },
            onConfirm = {
                onDeleteItem(target)
                itemForDeleteConfirm = null
            }
        )
    }

    itemForDetails?.let { detail ->
        FileDetailsDialog(
            item = detail,
            primaryAccent = primaryAccent,
            onDismiss = { itemForDetails = null }
        )
    }
}

@Composable
private fun DownloadItemRow(
    item: FileItem,
    isDark: Boolean,
    primaryAccent: Color,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit,
    onDetails: () -> Unit,
    onOpenWith: () -> Unit = {}
) {
    val appPrefs = LocalAppPreferences.current
    val (icon, iconColor) = remember(item.path, item.isDirectory, item.extension) {
        if (item.isDirectory) Icons.Default.Folder to Color(0xFFF59E0B)
        else getFileIcon(item)
    }
    val dateLabel = remember(item.modifiedTime, appPrefs.dateFormatPattern, appPrefs.languageTag) {
        AppFormatting.formatDateOnly(item.modifiedTime, appPrefs.dateFormatPattern, appPrefs.languageTag)
    }
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.78f else 0.90f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 0.6.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f),
                shape = RoundedCornerShape(12.dp)
            )
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("download_item_${item.name}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = if (item.isDirectory) "Folder" else item.extension,
                    tint = iconColor,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = item.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isFavorite) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = "Favorite",
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Text(
                    text = if (item.isDirectory) {
                        "Folder • $dateLabel"
                    } else {
                        "${item.formattedSize} • $dateLabel"
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("download_more_${item.name}")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "More options for ${item.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.documents_menu_open), fontWeight = FontWeight.Medium) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                tint = primaryAccent
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onOpen()
                        },
                        modifier = Modifier.testTag("download_menu_open_${item.name}")
                    )
                    if (!item.isDirectory && com.example.util.ImageIntentHelper.isImageFileItem(item)) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_open_with), fontWeight = FontWeight.Medium) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = null,
                                    tint = primaryAccent
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenWith()
                            },
                            modifier = Modifier.testTag("download_menu_open_with_${item.name}")
                        )
                    }
                    if (!item.isDirectory) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.documents_menu_share), fontWeight = FontWeight.Medium) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            },
                            modifier = Modifier.testTag("download_menu_share_${item.name}")
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.documents_menu_rename), fontWeight = FontWeight.Medium) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.DriveFileRenameOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                        modifier = Modifier.testTag("download_menu_rename_${item.name}")
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.documents_menu_move), fontWeight = FontWeight.Medium) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onMove()
                        },
                        modifier = Modifier.testTag("download_menu_move_${item.name}")
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.documents_menu_copy), fontWeight = FontWeight.Medium) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onCopy()
                        },
                        modifier = Modifier.testTag("download_menu_copy_${item.name}")
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (isFavorite) "Remove from Favorites" else "Add to Favorites",
                                fontWeight = FontWeight.Medium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isFavorite) Icons.Default.Star else Icons.Outlined.StarBorder,
                                contentDescription = null,
                                tint = if (isFavorite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleFavorite()
                        },
                        modifier = Modifier.testTag("download_menu_favorite_${item.name}")
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.action_delete),
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.error
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                        modifier = Modifier.testTag("download_menu_delete_${item.name}")
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.documents_menu_details), fontWeight = FontWeight.Medium) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDetails()
                        },
                        modifier = Modifier.testTag("download_menu_details_${item.name}")
                    )
                }
            }
        }
    }
}
