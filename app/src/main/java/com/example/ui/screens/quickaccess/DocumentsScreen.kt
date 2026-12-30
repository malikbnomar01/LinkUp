package com.example.ui.screens.quickaccess

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.local.StorageScannerEngine
import com.example.data.model.DocumentClassifier
import com.example.data.model.DocumentFilter
import com.example.data.model.FileItem
import com.example.ui.components.BrowseIconGridTile
import com.example.ui.components.BrowseViewMode
import com.example.ui.components.BrowseViewModePage
import com.example.ui.components.ViewModeSwitchButton
import com.example.ui.components.getFileIcon
import com.example.ui.components.rememberBrowseViewMode
import com.example.ui.components.responsiveIconGridColumns
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.AppFormatting
import com.example.util.LocalAppPreferences
import kotlinx.coroutines.launch
import java.io.File

private enum class FolderPickerMode {
    MOVE,
    COPY
}

private data class FolderPickerRequest(
    val file: FileItem,
    val mode: FolderPickerMode
)

@Composable
fun DocumentsScreen(
    allDocuments: List<FileItem>,
    hasStoragePermission: Boolean,
    confirmBeforeDelete: Boolean,
    onRequestStoragePermission: () -> Unit,
    onOpenDocument: (FileItem) -> Unit,
    onShareDocument: (FileItem) -> Unit,
    onRenameDocument: (FileItem, String) -> Unit,
    onMoveDocument: (FileItem, String) -> Unit,
    onCopyDocument: (FileItem, String) -> Unit,
    onDeleteDocument: (FileItem) -> Unit,
    getQuickFolders: () -> List<File>,
    listSubdirectories: suspend (String) -> List<File>,
    onCreateFolder: suspend (String, String) -> File?,
    onBack: () -> Unit,
    favoritePaths: Set<String> = emptySet(),
    onToggleFavorite: (FileItem) -> Unit = {},
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val appPrefs = LocalAppPreferences.current
    val primaryAccent = appPrefs.accentColor

    var selectedFilter by remember { mutableStateOf(DocumentFilter.ALL) }
    var docForRename by remember { mutableStateOf<FileItem?>(null) }
    var folderPickerRequest by remember { mutableStateOf<FolderPickerRequest?>(null) }
    var docForDeleteConfirm by remember { mutableStateOf<FileItem?>(null) }
    var docForDetails by remember { mutableStateOf<FileItem?>(null) }

    val documents = remember(allDocuments) {
        allDocuments
            .asSequence()
            .filter { DocumentClassifier.isDocument(it) }
            .distinctBy { it.path }
            .sortedByDescending { it.modifiedTime }
            .toList()
    }

    val filteredDocuments = remember(documents, selectedFilter, externalSearchQuery) {
        documents.filter { doc ->
            DocumentClassifier.matchesFilter(doc, selectedFilter) &&
                UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, doc.name, doc.extension, doc.path)
        }
    }

    val (viewMode, setViewMode) = rememberBrowseViewMode(BrowseViewModePage.DOCUMENTS)

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    LaunchedEffect(selectedFilter, externalSearchQuery) {
        listState.scrollToItem(0)
        gridState.scrollToItem(0)
    }

    ToolPageLayout(
        title = stringResource(R.string.documents_title),
        icon = Icons.Default.Description,
        iconBg = Color(0xFF0284C7),
        subtitle = null,
        onBack = onBack,
        pageTagKey = "Documents",
        modifier = modifier.testTag("documents_screen"),
        actions = {
            ViewModeSwitchButton(
                currentMode = viewMode,
                onSelectMode = setViewMode,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                testTag = "documents_view_mode_button"
            )
        }
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. Filter bar at the top
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("documents_filter_bar"),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(DocumentFilter.entries) { filter ->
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
                        modifier = Modifier.testTag("documents_filter_${filter.name.lowercase()}")
                    )
                }
            }

            // 2. Documents list directly underneath
            when {
                !hasStoragePermission && documents.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 80.dp)
                            .testTag("documents_permission_state"),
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
                                    contentDescription = stringResource(R.string.documents_permission_title),
                                    tint = primaryAccent,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.documents_permission_title),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.documents_permission_message),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = onRequestStoragePermission,
                                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("documents_grant_access_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.documents_grant_access),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                documents.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 80.dp)
                            .testTag("documents_empty_state"),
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
                                    imageVector = Icons.Outlined.Description,
                                    contentDescription = stringResource(R.string.documents_empty_title),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.documents_empty_title),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.documents_empty_message),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                filteredDocuments.isEmpty() && externalSearchQuery.isNotBlank() -> {
                    UnifiedSearchEmptyState(
                        query = externalSearchQuery,
                        onClearSearch = onClearExternalSearch,
                        testTag = "documents_search_empty_state",
                        accentColor = primaryAccent,
                        modifier = Modifier.fillMaxSize().padding(bottom = 80.dp)
                    )
                }

                filteredDocuments.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 80.dp)
                            .testTag("documents_filtered_empty_state"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = stringResource(R.string.documents_filtered_empty_title, stringResource(selectedFilter.labelRes)),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.documents_filtered_empty_msg),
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
                                .testTag("documents_grid"),
                            contentPadding = PaddingValues(bottom = 96.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            gridItems(filteredDocuments, key = { it.path }) { doc ->
                                val isFav = doc.isFavorite ||
                                    favoritePaths.contains(StorageScannerEngine.safeCanonicalPath(File(doc.path))) ||
                                    favoritePaths.contains(doc.path)
                                DocumentGridItemTile(
                                    item = doc,
                                    isFavorite = isFav,
                                    primaryAccent = primaryAccent,
                                    onOpen = { onOpenDocument(doc) },
                                    onShare = { onShareDocument(doc) },
                                    onToggleFavorite = { onToggleFavorite(doc) },
                                    onRename = { docForRename = doc },
                                    onMove = {
                                        folderPickerRequest = FolderPickerRequest(doc, FolderPickerMode.MOVE)
                                    },
                                    onCopy = {
                                        folderPickerRequest = FolderPickerRequest(doc, FolderPickerMode.COPY)
                                    },
                                    onDelete = {
                                        if (confirmBeforeDelete) {
                                            docForDeleteConfirm = doc
                                        } else {
                                            onDeleteDocument(doc)
                                        }
                                    },
                                    onDetails = { docForDetails = doc }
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
                            .testTag("documents_list"),
                        contentPadding = PaddingValues(bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredDocuments, key = { it.path }) { doc ->
                            val isFav = doc.isFavorite ||
                                favoritePaths.contains(StorageScannerEngine.safeCanonicalPath(File(doc.path))) ||
                                favoritePaths.contains(doc.path)
                            DocumentListItemRow(
                                item = doc,
                                isFavorite = isFav,
                                isDark = isDark,
                                primaryAccent = primaryAccent,
                                onOpen = { onOpenDocument(doc) },
                                onShare = { onShareDocument(doc) },
                                onToggleFavorite = { onToggleFavorite(doc) },
                                onRename = { docForRename = doc },
                                onMove = {
                                    folderPickerRequest = FolderPickerRequest(doc, FolderPickerMode.MOVE)
                                },
                                onCopy = {
                                    folderPickerRequest = FolderPickerRequest(doc, FolderPickerMode.COPY)
                                },
                                onDelete = {
                                    if (confirmBeforeDelete) {
                                        docForDeleteConfirm = doc
                                    } else {
                                        onDeleteDocument(doc)
                                    }
                                },
                                onDetails = { docForDetails = doc }
                            )
                        }
                    }
                }
            }
        }
    }

    // Rename Dialog
    docForRename?.let { targetDoc ->
        DocumentRenameDialog(
            file = targetDoc,
            primaryAccent = primaryAccent,
            onDismiss = { docForRename = null },
            onConfirmRename = { newName ->
                docForRename = null
                onRenameDocument(targetDoc, newName)
            }
        )
    }

    // Move / Copy Destination Folder Picker Dialog
    folderPickerRequest?.let { req ->
        DocumentFolderPickerDialog(
            file = req.file,
            mode = req.mode,
            primaryAccent = primaryAccent,
            getQuickFolders = getQuickFolders,
            listSubdirectories = listSubdirectories,
            onCreateFolder = onCreateFolder,
            onDismiss = { folderPickerRequest = null },
            onConfirmDestination = { destPath ->
                folderPickerRequest = null
                when (req.mode) {
                    FolderPickerMode.MOVE -> onMoveDocument(req.file, destPath)
                    FolderPickerMode.COPY -> onCopyDocument(req.file, destPath)
                }
            }
        )
    }

    // Delete Confirmation Dialog (moves document into LinkUp Trash)
    docForDeleteConfirm?.let { targetDoc ->
        AlertDialog(
            onDismissRequest = { docForDeleteConfirm = null },
            title = {
                Text(
                    text = stringResource(R.string.files_delete_confirm_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(stringResource(R.string.documents_move_trash_msg, targetDoc.name))
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toDelete = targetDoc
                        docForDeleteConfirm = null
                        onDeleteDocument(toDelete)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_document_delete_button")
                ) {
                    Text(stringResource(R.string.action_delete), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { docForDeleteConfirm = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Document Details Dialog
    docForDetails?.let { detailDoc ->
        DocumentDetailsDialog(
            item = detailDoc,
            primaryAccent = primaryAccent,
            onDismiss = { docForDetails = null },
            onOpen = {
                docForDetails = null
                onOpenDocument(detailDoc)
            }
        )
    }
}

@Composable
private fun DocumentListItemRow(
    item: FileItem,
    isFavorite: Boolean,
    isDark: Boolean,
    primaryAccent: Color,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onDetails: () -> Unit
) {
    val context = LocalContext.current
    val appPrefs = LocalAppPreferences.current
    val (icon, iconColor) = getFileIcon(item)
    val displayName = AppFormatting.formatDisplayFileName(item, appPrefs.showFileExtensions)
    val modifiedDateStr = AppFormatting.formatDateOnly(
        item.modifiedTime,
        appPrefs.dateFormatPattern,
        appPrefs.languageTag
    )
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
            .clickable(onClick = onOpen)
            .testTag("document_item_${item.name}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = DocumentClassifier.getTypeLabel(context, item),
                    tint = iconColor,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = displayName,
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
                            contentDescription = stringResource(R.string.documents_favorite_desc),
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.formattedSize,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = " • $modifiedDateStr",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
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
                        .testTag("document_more_${item.name}")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.documents_options_for_desc, item.name),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                DocumentItemDropdownMenu(
                    item = item,
                    expanded = menuExpanded,
                    onDismiss = { menuExpanded = false },
                    isFavorite = isFavorite,
                    primaryAccent = primaryAccent,
                    onOpen = onOpen,
                    onShare = onShare,
                    onRename = onRename,
                    onMove = onMove,
                    onToggleFavorite = onToggleFavorite,
                    onCopy = onCopy,
                    onDelete = onDelete,
                    onDetails = onDetails
                )
            }
        }
    }
}

@Composable
private fun DocumentGridItemTile(
    item: FileItem,
    isFavorite: Boolean,
    primaryAccent: Color,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onDetails: () -> Unit
) {
    val appPrefs = LocalAppPreferences.current
    val (icon, iconColor) = getFileIcon(item)
    val displayName = AppFormatting.formatDisplayFileName(item, appPrefs.showFileExtensions)
    var menuExpanded by remember { mutableStateOf(false) }

    Box {
        BrowseIconGridTile(
            title = displayName,
            subtitle = item.formattedSize,
            icon = icon,
            iconTint = iconColor,
            accentColor = primaryAccent,
            testTag = "document_item_${item.name}",
            moreButtonTestTag = "document_more_${item.name}",
            onClick = onOpen,
            onMoreClick = { menuExpanded = true },
            badgeContent = if (isFavorite) {
                {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = stringResource(R.string.documents_favorite_desc),
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else null
        )
        DocumentItemDropdownMenu(
            item = item,
            expanded = menuExpanded,
            onDismiss = { menuExpanded = false },
            isFavorite = isFavorite,
            primaryAccent = primaryAccent,
            onOpen = onOpen,
            onShare = onShare,
            onRename = onRename,
            onMove = onMove,
            onToggleFavorite = onToggleFavorite,
            onCopy = onCopy,
            onDelete = onDelete,
            onDetails = onDetails
        )
    }
}

@Composable
private fun DocumentItemDropdownMenu(
    item: FileItem,
    expanded: Boolean,
    onDismiss: () -> Unit,
    isFavorite: Boolean,
    primaryAccent: Color,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onDetails: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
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
            onClick = { onDismiss(); onOpen() },
            modifier = Modifier.testTag("document_menu_open_${item.name}")
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.documents_menu_share), fontWeight = FontWeight.Medium) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            onClick = { onDismiss(); onShare() },
            modifier = Modifier.testTag("document_menu_share_${item.name}")
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.documents_menu_rename), fontWeight = FontWeight.Medium) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.DriveFileRenameOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            onClick = { onDismiss(); onRename() },
            modifier = Modifier.testTag("document_menu_rename_${item.name}")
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
            onClick = { onDismiss(); onMove() },
            modifier = Modifier.testTag("document_menu_move_${item.name}")
        )
        DropdownMenuItem(
            text = {
                Text(
                    text = if (isFavorite) {
                        stringResource(R.string.documents_reader_menu_remove_favorite)
                    } else {
                        stringResource(R.string.documents_reader_menu_add_favorite)
                    },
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
            onClick = { onDismiss(); onToggleFavorite() },
            modifier = Modifier.testTag("document_menu_favorite_${item.name}")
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
            onClick = { onDismiss(); onCopy() },
            modifier = Modifier.testTag("document_menu_copy_${item.name}")
        )
        DropdownMenuItem(
            text = {
                Text(
                    text = stringResource(R.string.documents_menu_delete),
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
            onClick = { onDismiss(); onDelete() },
            modifier = Modifier.testTag("document_menu_delete_${item.name}")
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
            onClick = { onDismiss(); onDetails() },
            modifier = Modifier.testTag("document_menu_details_${item.name}")
        )
    }
}

@Composable
private fun DocumentRenameDialog(
    file: FileItem,
    primaryAccent: Color,
    onDismiss: () -> Unit,
    onConfirmRename: (String) -> Unit
) {
    val context = LocalContext.current
    var nameInput by remember(file.path) { mutableStateOf(file.name) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .fillMaxWidth()
            .widthIn(min = 280.dp, max = 560.dp),
        title = {
            Text(
                text = stringResource(R.string.documents_rename_title),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("document_rename_dialog_title")
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = {
                        nameInput = it
                        errorMsg = null
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.documents_file_name_label)) },
                    isError = errorMsg != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("document_rename_input")
                )
                errorMsg?.let { msg ->
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = nameInput.trim()
                    val parent = File(file.path).parentFile
                    when {
                        trimmed.isEmpty() -> errorMsg = context.getString(R.string.documents_err_empty_name)
                        trimmed.contains('/') -> errorMsg = context.getString(R.string.documents_err_slash)
                        trimmed == file.name -> errorMsg = context.getString(R.string.documents_err_unchanged)
                        parent != null && File(parent, trimmed).exists() ->
                            errorMsg = context.getString(R.string.documents_err_exists, trimmed)
                        else -> onConfirmRename(trimmed)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                modifier = Modifier.testTag("confirm_document_rename_button")
            ) {
                Text(stringResource(R.string.documents_menu_rename), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun DocumentFolderPickerDialog(
    file: FileItem,
    mode: FolderPickerMode,
    primaryAccent: Color,
    getQuickFolders: () -> List<File>,
    listSubdirectories: suspend (String) -> List<File>,
    onCreateFolder: suspend (String, String) -> File?,
    onDismiss: () -> Unit,
    onConfirmDestination: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val quickFolders = remember { getQuickFolders() }
    val defaultPath = remember(file, quickFolders) {
        val srcParent = File(file.path).parentFile
        quickFolders.firstOrNull {
            srcParent == null || it.absolutePath != srcParent.absolutePath
        }?.absolutePath
            ?: quickFolders.firstOrNull()?.absolutePath
            ?: File(file.path).parent
            ?: ""
    }

    var currentDirPath by remember { mutableStateOf(defaultPath) }
    var subdirectories by remember { mutableStateOf<List<File>>(emptyList()) }
    var showCreateFolderField by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var folderError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(currentDirPath) {
        if (currentDirPath.isNotBlank()) {
            subdirectories = listSubdirectories(currentDirPath)
        }
    }

    val currentDirFile = File(currentDirPath)
    val rootBoundary = quickFolders.firstOrNull()?.absolutePath?.trimEnd('/') ?: ""
    val canGoUp = currentDirFile.parentFile != null &&
        currentDirPath.trimEnd('/') != rootBoundary &&
        currentDirFile.parentFile?.canRead() == true

    val titleText = if (mode == FolderPickerMode.MOVE) {
        stringResource(R.string.documents_move_title)
    } else {
        stringResource(R.string.documents_copy_title)
    }
    val actionLabel = if (mode == FolderPickerMode.MOVE) {
        stringResource(R.string.documents_move_here)
    } else {
        stringResource(R.string.documents_copy_here)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .fillMaxWidth()
            .widthIn(min = 280.dp, max = 560.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = titleText,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("document_folder_picker_title")
                )
                Text(
                    text = file.name,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (quickFolders.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(quickFolders, key = { it.absolutePath }) { folder ->
                            val isSelected = currentDirPath == folder.absolutePath
                            val label = if (folder.absolutePath.trimEnd('/') == rootBoundary) {
                                stringResource(R.string.files_breadcrumb_storage)
                            } else {
                                folder.name
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = { currentDirPath = folder.absolutePath },
                                label = { Text(label, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = primaryAccent,
                                    selectedLabelColor = Color.White
                                ),
                                modifier = Modifier.testTag("picker_quick_${folder.name}")
                            )
                        }
                    }
                }

                // Current folder path + Up + New Folder
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (canGoUp) {
                            IconButton(
                                onClick = {
                                    currentDirFile.parentFile?.let { currentDirPath = it.absolutePath }
                                },
                                modifier = Modifier
                                    .size(40.dp)
                                    .testTag("picker_up_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.documents_parent_folder_desc),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Text(
                            text = currentDirFile.name.ifBlank { currentDirPath },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = {
                            showCreateFolderField = !showCreateFolderField
                            folderError = null
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("picker_new_folder_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CreateNewFolder,
                            contentDescription = stringResource(R.string.files_new_folder),
                            tint = primaryAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (showCreateFolderField) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = newFolderName,
                            onValueChange = {
                                newFolderName = it
                                folderError = null
                            },
                            singleLine = true,
                            label = { Text(stringResource(R.string.documents_folder_name_label), fontSize = 12.sp) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("picker_new_folder_input")
                        )
                        OutlinedButton(
                            onClick = {
                                val trimmed = newFolderName.trim()
                                if (trimmed.isEmpty() || trimmed.contains('/')) {
                                    folderError = context.getString(R.string.documents_err_folder_name)
                                } else {
                                    scope.launch {
                                        val created = onCreateFolder(currentDirPath, trimmed)
                                        if (created != null) {
                                            newFolderName = ""
                                            showCreateFolderField = false
                                            currentDirPath = created.absolutePath
                                        } else {
                                            folderError = context.getString(R.string.documents_err_create_folder)
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.testTag("picker_create_folder_button")
                        ) {
                            Text(stringResource(R.string.documents_create_btn), fontSize = 11.sp)
                        }
                    }
                    folderError?.let { msg ->
                        Text(msg, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                if (subdirectories.isEmpty()) {
                    Text(
                        text = stringResource(R.string.documents_no_subfolders),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .testTag("picker_subfolders_list"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(subdirectories, key = { it.absolutePath }) { subDir ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { currentDirPath = subDir.absolutePath }
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                                    .testTag("picker_folder_${subDir.name}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = Color(0xFFFFB300),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = subDir.name,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmDestination(currentDirPath) },
                enabled = currentDirPath.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                modifier = Modifier.testTag("confirm_document_folder_button")
            ) {
                Text(actionLabel, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun DocumentDetailsDialog(
    item: FileItem,
    primaryAccent: Color,
    onDismiss: () -> Unit,
    onOpen: () -> Unit
) {
    val context = LocalContext.current
    val appPrefs = LocalAppPreferences.current
    val (createdMs, modifiedMs) = remember(item.path, item.modifiedTime) {
        DocumentClassifier.readCreatedAndModifiedTimes(item)
    }
    val modifiedText = AppFormatting.formatDateTime(
        modifiedMs,
        appPrefs.dateFormatPattern,
        appPrefs.is24HourTime,
        appPrefs.languageTag
    )
    val createdText = createdMs?.let {
        AppFormatting.formatDateTime(
            it,
            appPrefs.dateFormatPattern,
            appPrefs.is24HourTime,
            appPrefs.languageTag
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.documents_details_title),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("document_details_dialog_title")
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                DocumentDetailField(label = stringResource(R.string.documents_detail_file_name), value = item.name)
                DocumentDetailField(
                    label = stringResource(R.string.documents_detail_file_type),
                    value = "${DocumentClassifier.getTypeLabel(context, item)} (${item.mimeType})"
                )
                DocumentDetailField(
                    label = stringResource(R.string.documents_detail_file_size),
                    value = stringResource(R.string.documents_size_bytes_fmt, item.formattedSize, item.sizeBytes)
                )
                DocumentDetailField(
                    label = stringResource(R.string.documents_detail_file_location),
                    value = item.path
                )
                if (createdText != null) {
                    DocumentDetailField(
                        label = stringResource(R.string.documents_detail_date_created),
                        value = createdText
                    )
                }
                DocumentDetailField(
                    label = stringResource(R.string.documents_detail_date_modified),
                    value = modifiedText
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onOpen) {
                Text(
                    text = stringResource(R.string.documents_menu_open),
                    color = primaryAccent,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_ok))
            }
        }
    )
}

@Composable
private fun DocumentDetailField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
