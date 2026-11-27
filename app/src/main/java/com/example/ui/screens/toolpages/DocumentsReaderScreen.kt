package com.example.ui.screens.toolpages

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.StorageScannerEngine
import com.example.data.model.DocumentClassifier
import com.example.data.model.FileItem
import com.example.data.processing.DocumentContentEngine
import com.example.data.processing.DocumentLoadResult
import com.example.data.processing.DocumentPageDimensions
import com.example.data.processing.DocumentReaderSortBy
import com.example.data.processing.DocumentReaderTypeFilter
import com.example.data.processing.DocumentReadingProgress
import com.example.data.processing.DocumentReadingProgressStore
import com.example.data.processing.DocumentTextSection
import com.example.data.processing.ToolResult
import com.example.ui.components.CategorySearchBar
import com.example.ui.components.EmptySearchResultsState
import com.example.ui.components.FileDestinationMode
import com.example.ui.components.FileDestinationPickerDialog
import com.example.ui.components.FileRenameDialog
import com.example.ui.components.getFileIcon
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.AppFormatting
import com.example.util.LocalAppPreferences
import com.example.util.ShareActionResult
import com.example.util.ShareHelper
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

@Composable
fun DocumentsReaderScreen(
    allDocuments: List<FileItem>,
    hasStoragePermission: Boolean,
    favoritePaths: Set<String>,
    contentEngine: DocumentContentEngine,
    progressStore: DocumentReadingProgressStore,
    onRequestStoragePermission: () -> Unit,
    onRefreshDocuments: () -> Unit,
    onOpenDocument: (FileItem) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val appPrefs = LocalAppPreferences.current
    val primaryAccent = appPrefs.accentColor

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf(DocumentReaderTypeFilter.ALL) }
    var sortBy by rememberSaveable { mutableStateOf(DocumentReaderSortBy.DATE_MODIFIED) }
    var sortAscending by rememberSaveable { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshDocuments()
    }

    val deduplicatedDocuments = remember(allDocuments) {
        val seenKeys = HashSet<String>()
        allDocuments.filter { item ->
            if (!DocumentClassifier.isDocument(item)) return@filter false
            val f = File(item.path)
            val existsOrUri = f.exists() || !item.contentUriString.isNullOrBlank()
            if (!existsOrUri) return@filter false
            val key = StorageScannerEngine.normalizePathKey(
                if (f.exists()) StorageScannerEngine.safeCanonicalPath(f) else item.path
            )
            seenKeys.add(key)
        }
    }

    val filteredSortedDocuments = remember(
        deduplicatedDocuments,
        selectedFilter,
        searchQuery,
        sortBy,
        sortAscending
    ) {
        val trimmed = searchQuery.trim().lowercase(Locale.ROOT)
        val filtered = deduplicatedDocuments.filter { doc ->
            selectedFilter.matches(doc) &&
                (trimmed.isEmpty() ||
                    doc.name.lowercase(Locale.ROOT).contains(trimmed) ||
                    doc.extension.lowercase(Locale.ROOT).contains(trimmed) ||
                    doc.path.lowercase(Locale.ROOT).contains(trimmed))
        }
        val comparator = Comparator<FileItem> { a, b ->
            val cmp = when (sortBy) {
                DocumentReaderSortBy.NAME -> a.name.compareTo(b.name, ignoreCase = true)
                DocumentReaderSortBy.DATE_MODIFIED -> {
                    val dateCmp = a.modifiedTime.compareTo(b.modifiedTime)
                    if (dateCmp != 0) dateCmp else a.name.compareTo(b.name, ignoreCase = true)
                }
                DocumentReaderSortBy.SIZE -> {
                    val sizeCmp = a.sizeBytes.compareTo(b.sizeBytes)
                    if (sizeCmp != 0) sizeCmp else a.name.compareTo(b.name, ignoreCase = true)
                }
            }
            if (sortAscending) cmp else -cmp
        }
        filtered.sortedWith(comparator)
    }

    val listState = rememberLazyListState()
    LaunchedEffect(selectedFilter, searchQuery, sortBy, sortAscending) {
        listState.scrollToItem(0)
    }

    val subtitleText = if (deduplicatedDocuments.isEmpty()) {
        null
    } else {
        "${deduplicatedDocuments.size} document(s)"
    }

    ToolPageLayout(
        title = stringResource(R.string.documents_reader_title),
        icon = Icons.AutoMirrored.Filled.MenuBook,
        iconBg = Color(0xFF0284C7),
        subtitle = subtitleText,
        onBack = onBack,
        modifier = modifier.testTag("documents_reader_screen"),
        actions = {
            if (deduplicatedDocuments.isNotEmpty()) {
                Box {
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("doc_reader_sort_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sort,
                            contentDescription = "Sort documents",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        DocumentReaderSortBy.entries.forEach { option ->
                            val isSelected = sortBy == option
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = option.label,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) primaryAccent else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                trailingIcon = {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = if (sortAscending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                                            contentDescription = if (sortAscending) "Ascending" else "Descending",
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
                                        sortAscending = option == DocumentReaderSortBy.NAME
                                    }
                                    showSortMenu = false
                                },
                                modifier = Modifier.testTag("doc_reader_sort_${option.name.lowercase()}")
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
            CategorySearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search documents...",
                testTagPrefix = "doc_reader_search",
                accentColor = primaryAccent
            )

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("doc_reader_filter_bar"),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(DocumentReaderTypeFilter.entries) { filter ->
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
                        modifier = Modifier.testTag("doc_reader_filter_${filter.name.lowercase()}")
                    )
                }
            }

            when {
                !hasStoragePermission && deduplicatedDocuments.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 80.dp)
                            .testTag("doc_reader_permission_state"),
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
                                    .testTag("doc_reader_grant_access_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.documents_grant_access),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                deduplicatedDocuments.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 80.dp)
                            .testTag("doc_reader_empty_state"),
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
                                    contentDescription = stringResource(R.string.documents_reader_empty_title),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.documents_reader_empty_title),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.documents_reader_empty_message),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                filteredSortedDocuments.isEmpty() && searchQuery.isNotBlank() -> {
                    EmptySearchResultsState(
                        query = searchQuery.trim(),
                        categoryLabel = "documents",
                        accentColor = primaryAccent,
                        onClearSearch = { searchQuery = "" },
                        testTag = "doc_reader_search_empty_state",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 80.dp)
                    )
                }

                filteredSortedDocuments.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 80.dp)
                            .testTag("doc_reader_filtered_empty_state"),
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
                                text = "No ${selectedFilter.label} documents found",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Try selecting another file type filter.",
                                fontSize = 12.sp,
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
                            .testTag("doc_reader_list"),
                        contentPadding = PaddingValues(bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredSortedDocuments, key = { it.path }) { doc ->
                            val isFav = doc.isFavorite ||
                                favoritePaths.contains(
                                    StorageScannerEngine.normalizePathKey(
                                        StorageScannerEngine.safeCanonicalPath(File(doc.path))
                                    )
                                ) ||
                                favoritePaths.contains(doc.path)
                            val savedProgress = remember(doc.path, doc.modifiedTime) {
                                progressStore.loadProgress(doc.path)
                            }
                            DocumentReaderListRow(
                                item = doc,
                                isFavorite = isFav,
                                isDark = isDark,
                                savedPageOneBased = savedProgress?.pageIndex?.plus(1),
                                contentEngine = contentEngine,
                                onClick = { onOpenDocument(doc) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DocumentReaderListRow(
    item: FileItem,
    isFavorite: Boolean,
    isDark: Boolean,
    savedPageOneBased: Int?,
    contentEngine: DocumentContentEngine,
    onClick: () -> Unit
) {
    val appPrefs = LocalAppPreferences.current
    val (icon, iconColor) = getFileIcon(item)
    val displayName = AppFormatting.formatDisplayFileName(item, appPrefs.showFileExtensions)
    val typeLabel = remember(item.path, item.extension, item.mimeType) {
        DocumentClassifier.getTypeLabel(item)
    }
    val modifiedDateStr = AppFormatting.formatDateOnly(
        item.modifiedTime,
        appPrefs.dateFormatPattern,
        appPrefs.languageTag
    )
    val folderDisplay = remember(item.path, item.parentDirectory) {
        val parentName = File(item.path).parentFile?.name
        parentName?.takeIf { it.isNotBlank() } ?: "Device Storage"
    }

    val isPdf = item.extension.equals("pdf", ignoreCase = true) ||
        item.mimeType.equals("application/pdf", ignoreCase = true)

    val pdfThumbnail by produceState<Bitmap?>(initialValue = null, item.path, item.modifiedTime) {
        value = if (isPdf) contentEngine.renderPdfThumbnail(item) else null
    }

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
            .testTag("doc_reader_item_${item.name}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconColor.copy(alpha = 0.15f))
                    .border(
                        width = 0.5.dp,
                        color = iconColor.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(10.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                val thumb = pdfThumbnail
                if (thumb != null && !thumb.isRecycled) {
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = typeLabel,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = typeLabel,
                        tint = iconColor,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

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
                            contentDescription = "Favorite",
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Text(
                    text = "$typeLabel • ${item.formattedSize}",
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
                        text = buildString {
                            append(modifiedDateStr)
                            append(" • ")
                            append(folderDisplay)
                            if (savedPageOneBased != null && savedPageOneBased > 1) {
                                append(" • Page ")
                                append(savedPageOneBased)
                            }
                        },
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun FullScreenDocumentReader(
    document: FileItem,
    isFavorite: Boolean,
    contentEngine: DocumentContentEngine,
    progressStore: DocumentReadingProgressStore,
    onToggleFavorite: (FileItem) -> Unit,
    onRenameDocument: suspend (FileItem, String) -> ToolResult<FileItem>,
    onMoveDocument: suspend (FileItem, String) -> ToolResult<FileItem>,
    getQuickFolders: () -> List<File>,
    listSubdirectories: suspend (String) -> List<File>,
    onCreateFolder: suspend (String, String) -> File?,
    onShowMessage: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appPrefs = LocalAppPreferences.current
    val primaryAccent = appPrefs.accentColor
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground

    var activeDoc by remember(document.path) { mutableStateOf(document) }
    var loadState by remember { mutableStateOf<DocumentLoadResult?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var reloadNonce by remember { mutableStateOf(0) }

    val initialProgress = remember(activeDoc.path) {
        progressStore.loadProgress(activeDoc.path) ?: DocumentReadingProgress()
    }
    var zoomScale by remember(activeDoc.path) { mutableFloatStateOf(initialProgress.zoomScale) }
    var fitToWidth by remember(activeDoc.path) { mutableStateOf(initialProgress.fitToWidth) }

    var showMoreMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    var restoredPositionForPath by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activeDoc.path, activeDoc.modifiedTime, reloadNonce) {
        isLoading = true
        loadState = contentEngine.inspectAndLoad(activeDoc)
        isLoading = false
    }

    val totalUnits = when (val state = loadState) {
        is DocumentLoadResult.PdfReady -> state.pageCount
        is DocumentLoadResult.TextSectionsReady -> state.sections.size
        else -> 0
    }

    LaunchedEffect(loadState, activeDoc.path) {
        val loaded = loadState
        if ((loaded is DocumentLoadResult.PdfReady || loaded is DocumentLoadResult.TextSectionsReady) &&
            restoredPositionForPath != activeDoc.path &&
            totalUnits > 0
        ) {
            val saved = progressStore.loadProgress(activeDoc.path)
            if (saved != null) {
                val targetIndex = saved.pageIndex.coerceIn(0, (totalUnits - 1).coerceAtLeast(0))
                listState.scrollToItem(targetIndex, saved.scrollOffsetPx.coerceAtLeast(0))
            } else {
                listState.scrollToItem(0, 0)
            }
            restoredPositionForPath = activeDoc.path
        }
    }

    val currentPageOneBased by remember(totalUnits) {
        derivedStateOf {
            if (totalUnits <= 0) 0 else (listState.firstVisibleItemIndex + 1).coerceIn(1, totalUnits)
        }
    }

    fun persistCurrentProgress() {
        if (totalUnits <= 0) return
        progressStore.saveProgress(
            activeDoc.path,
            DocumentReadingProgress(
                pageIndex = listState.firstVisibleItemIndex.coerceIn(0, totalUnits - 1),
                scrollOffsetPx = listState.firstVisibleItemScrollOffset.coerceAtLeast(0),
                zoomScale = zoomScale,
                fitToWidth = fitToWidth,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    LaunchedEffect(listState, activeDoc.path, totalUnits) {
        snapshotFlow {
            Triple(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                listState.isScrollInProgress
            )
        }
            .distinctUntilChanged()
            .collect { (_, _, scrolling) ->
                if (!scrolling && totalUnits > 0 && restoredPositionForPath == activeDoc.path) {
                    persistCurrentProgress()
                }
            }
    }

    LaunchedEffect(zoomScale, fitToWidth, activeDoc.path, totalUnits) {
        if (totalUnits > 0 && restoredPositionForPath == activeDoc.path) {
            persistCurrentProgress()
        }
    }

    DisposableEffect(activeDoc.path) {
        onDispose {
            persistCurrentProgress()
        }
    }

    BackHandler {
        persistCurrentProgress()
        scope.launch { contentEngine.closeActivePdf() }
        onClose()
    }

    fun launchOpenWithAnotherApp() {
        val file = (loadState as? DocumentLoadResult.PdfReady)?.resolvedFile
            ?: (loadState as? DocumentLoadResult.TextSectionsReady)?.resolvedFile
            ?: File(activeDoc.path)
        if (file.exists()) {
            when (val res = ShareHelper.openFileExternal(context, file)) {
                is ShareActionResult.Launched -> Unit
                is ShareActionResult.Failure -> onShowMessage(res.error)
            }
        } else if (!activeDoc.contentUriString.isNullOrBlank()) {
            try {
                val uri = android.net.Uri.parse(activeDoc.contentUriString)
                val mime = activeDoc.mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" } ?: "*/*"
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(android.content.Intent.createChooser(intent, "Open ${activeDoc.name}"))
            } catch (_: Exception) {
                onShowMessage("No installed application can open ${activeDoc.name}.")
            }
        } else {
            onShowMessage("File \"${activeDoc.name}\" is no longer accessible.")
        }
    }

    val readerBg = if (isDark) Color(0xFF0A111F) else Color(0xFFF3F6FB)
    val topBarBg = MaterialTheme.colorScheme.surface

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(readerBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("full_screen_document_reader")
    ) {
        // Simple, always-accessible Top Bar matching LinkUp theme
        Surface(
            color = topBarBg,
            tonalElevation = 2.dp,
            shadowElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reader_top_bar")
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            persistCurrentProgress()
                            scope.launch { contentEngine.closeActivePdf() }
                            onClose()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("reader_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Text(
                        text = activeDoc.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp)
                            .testTag("reader_title")
                    )

                    Box {
                        IconButton(
                            onClick = { showMoreMenu = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("reader_more_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Document options",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false }
                        ) {
                            // 1. Share document
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.documents_reader_menu_share),
                                        fontWeight = FontWeight.Medium
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Share,
                                        contentDescription = null,
                                        tint = primaryAccent
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    when (val res = ShareHelper.shareFiles(context, listOf(activeDoc))) {
                                        is ShareActionResult.Launched -> onShowMessage(res.message)
                                        is ShareActionResult.Failure -> onShowMessage(res.error)
                                    }
                                },
                                modifier = Modifier.testTag("reader_menu_share")
                            )

                            // 2. Rename document
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.documents_reader_menu_rename),
                                        fontWeight = FontWeight.Medium
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.DriveFileRenameOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    showRenameDialog = true
                                },
                                modifier = Modifier.testTag("reader_menu_rename")
                            )

                            // 3. Move document
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.documents_reader_menu_move),
                                        fontWeight = FontWeight.Medium
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.DriveFileMove,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    showMoveDialog = true
                                },
                                modifier = Modifier.testTag("reader_menu_move")
                            )

                            // 4. Add to Favorites / Remove from Favorites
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
                                onClick = {
                                    showMoreMenu = false
                                    onToggleFavorite(activeDoc)
                                },
                                modifier = Modifier.testTag("reader_menu_favorite")
                            )

                            // 5. Open with another application
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.documents_reader_menu_open_external),
                                        fontWeight = FontWeight.Medium
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    launchOpenWithAnotherApp()
                                },
                                modifier = Modifier.testTag("reader_menu_open_external")
                            )

                            // 6. View document information
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.documents_reader_menu_info),
                                        fontWeight = FontWeight.Medium
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    showInfoDialog = true
                                },
                                modifier = Modifier.testTag("reader_menu_info")
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
            }
        }

        // Document Content Area
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("reader_loading_state"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(color = primaryAccent)
                            Text(
                                text = "Loading ${activeDoc.name}...",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                loadState is DocumentLoadResult.PdfReady -> {
                    val pdfReady = loadState as DocumentLoadResult.PdfReady
                    PdfVerticalDocumentViewport(
                        pdfReady = pdfReady,
                        listState = listState,
                        zoomScale = zoomScale,
                        fitToWidth = fitToWidth,
                        contentEngine = contentEngine,
                        primaryAccent = primaryAccent
                    )
                }

                loadState is DocumentLoadResult.TextSectionsReady -> {
                    val textReady = loadState as DocumentLoadResult.TextSectionsReady
                    TextDocumentViewport(
                        textReady = textReady,
                        listState = listState,
                        zoomScale = zoomScale,
                        isDark = isDark,
                        primaryAccent = primaryAccent
                    )
                }

                loadState is DocumentLoadResult.UnsupportedOrError -> {
                    val err = loadState as DocumentLoadResult.UnsupportedOrError
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                            .testTag("reader_error_state"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = "Document error",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            Text(
                                text = err.message,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (err.canOpenExternal && File(activeDoc.path).exists()) {
                                    Button(
                                        onClick = { launchOpenWithAnotherApp() },
                                        colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = 48.dp)
                                            .testTag("reader_error_open_external_button")
                                    ) {
                                        Text(
                                            text = stringResource(R.string.documents_reader_menu_open_external),
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = { reloadNonce++ },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Retry")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Compact Reading Controls Footer (Page X / Y, Zoom In/Out, Fit Width)
        if (!isLoading && totalUnits > 0) {
            Surface(
                color = topBarBg,
                tonalElevation = 2.dp,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reader_controls_bar")
            ) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val unitPrefix = if (loadState is DocumentLoadResult.PdfReady) "Page" else "Section"
                        Text(
                            text = "$unitPrefix $currentPageOneBased / $totalUnits",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("reader_page_indicator")
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    fitToWidth = false
                                    zoomScale = (zoomScale - 0.25f).coerceAtLeast(0.75f)
                                },
                                enabled = zoomScale > 0.75f,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("reader_zoom_out")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ZoomOut,
                                    contentDescription = "Zoom out"
                                )
                            }

                            Text(
                                text = "${(zoomScale * 100).toInt()}%",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (fitToWidth) primaryAccent else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .testTag("reader_zoom_label")
                            )

                            IconButton(
                                onClick = {
                                    fitToWidth = false
                                    zoomScale = (zoomScale + 0.25f).coerceAtMost(2.5f)
                                },
                                enabled = zoomScale < 2.5f,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("reader_zoom_in")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ZoomIn,
                                    contentDescription = "Zoom in"
                                )
                            }

                            IconButton(
                                onClick = {
                                    fitToWidth = true
                                    zoomScale = 1f
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("reader_fit_width")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FitScreen,
                                    contentDescription = stringResource(R.string.documents_reader_fit_width),
                                    tint = if (fitToWidth) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        FileRenameDialog(
            file = activeDoc,
            primaryAccent = primaryAccent,
            titleText = stringResource(R.string.documents_rename_title),
            onDismiss = { showRenameDialog = false },
            onConfirmRename = { newName ->
                showRenameDialog = false
                scope.launch {
                    when (val res = onRenameDocument(activeDoc, newName)) {
                        is ToolResult.Success -> {
                            activeDoc = res.data
                        }
                        is ToolResult.Error -> {
                            onShowMessage(res.message)
                        }
                    }
                }
            }
        )
    }

    if (showMoveDialog) {
        FileDestinationPickerDialog(
            file = activeDoc,
            mode = FileDestinationMode.MOVE,
            primaryAccent = primaryAccent,
            getQuickFolders = getQuickFolders,
            listSubdirectories = listSubdirectories,
            onCreateFolder = onCreateFolder,
            onDismiss = { showMoveDialog = false },
            onConfirmDestination = { destPath ->
                showMoveDialog = false
                scope.launch {
                    when (val res = onMoveDocument(activeDoc, destPath)) {
                        is ToolResult.Success -> {
                            activeDoc = res.data
                        }
                        is ToolResult.Error -> {
                            onShowMessage(res.message)
                        }
                    }
                }
            }
        )
    }

    if (showInfoDialog) {
        DocumentReaderInfoDialog(
            item = activeDoc,
            loadResult = loadState,
            onDismiss = { showInfoDialog = false }
        )
    }
}

@Composable
private fun PdfVerticalDocumentViewport(
    pdfReady: DocumentLoadResult.PdfReady,
    listState: androidx.compose.foundation.lazy.LazyListState,
    zoomScale: Float,
    fitToWidth: Boolean,
    contentEngine: DocumentContentEngine,
    primaryAccent: Color
) {
    val density = LocalDensity.current
    val horizontalScrollState = rememberScrollState()

    LaunchedEffect(fitToWidth, zoomScale) {
        if (fitToWidth || zoomScale <= 1.01f) {
            horizontalScrollState.scrollTo(0)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("reader_pdf_viewport")
    ) {
        val viewportWidthDp = maxWidth
        val effectiveScale = if (fitToWidth) 1f else zoomScale.coerceIn(0.75f, 2.5f)
        val contentWidthDp = (viewportWidthDp * effectiveScale).coerceAtLeast(viewportWidthDp)
        val renderWidthPx = with(density) {
            (contentWidthDp.toPx() * 1.15f).toInt().coerceIn(480, 2200)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (effectiveScale > 1.01f) {
                        Modifier.horizontalScroll(horizontalScrollState)
                    } else {
                        Modifier
                    }
                )
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .width(contentWidthDp)
                    .fillMaxHeight()
                    .testTag("reader_pdf_pages_list"),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(
                    count = pdfReady.pageCount,
                    key = { idx -> "${pdfReady.resolvedFile.absolutePath}:$idx" }
                ) { pageIndex ->
                    val dims = pdfReady.pageDimensions.getOrNull(pageIndex)
                        ?: DocumentPageDimensions(595f, 842f)
                    PdfLazyPageCard(
                        pdfFile = pdfReady.resolvedFile,
                        pageIndex = pageIndex,
                        totalPages = pdfReady.pageCount,
                        aspectRatio = dims.aspectRatio,
                        renderWidthPx = renderWidthPx,
                        contentEngine = contentEngine,
                        primaryAccent = primaryAccent
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfLazyPageCard(
    pdfFile: File,
    pageIndex: Int,
    totalPages: Int,
    aspectRatio: Float,
    renderWidthPx: Int,
    contentEngine: DocumentContentEngine,
    primaryAccent: Color
) {
    val pageState by produceState<ToolResult<Bitmap>?>(
        initialValue = null,
        pdfFile.absolutePath,
        pdfFile.lastModified(),
        pageIndex,
        renderWidthPx
    ) {
        value = contentEngine.renderPdfPage(pdfFile, pageIndex, renderWidthPx)
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color.White,
        shadowElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f / aspectRatio)
            .border(
                width = 0.5.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                shape = RoundedCornerShape(8.dp)
            )
            .testTag("reader_pdf_page_${pageIndex + 1}")
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            when (val res = pageState) {
                null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            color = primaryAccent,
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.5.dp
                        )
                        Text(
                            text = "Page ${pageIndex + 1} of $totalPages",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B)
                        )
                    }
                }
                is ToolResult.Success -> {
                    if (!res.data.isRecycled) {
                        Image(
                            bitmap = res.data.asImageBitmap(),
                            contentDescription = "Page ${pageIndex + 1} of $totalPages",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                is ToolResult.Error -> {
                    Text(
                        text = res.message,
                        fontSize = 12.sp,
                        color = Color(0xFFDC2626),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TextDocumentViewport(
    textReady: DocumentLoadResult.TextSectionsReady,
    listState: androidx.compose.foundation.lazy.LazyListState,
    zoomScale: Float,
    isDark: Boolean,
    primaryAccent: Color
) {
    val fontSizeSp = (14.5f * zoomScale.coerceIn(0.75f, 2.2f)).sp
    val lineHeightSp = (22f * zoomScale.coerceIn(0.75f, 2.2f)).sp

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("reader_text_sections_list"),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        itemsIndexed(
            items = textReady.sections,
            key = { index, _ -> "${textReady.resolvedFile.absolutePath}:$index" }
        ) { _, section ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.9f else 0.98f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 0.5.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp)
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    section.heading?.takeIf { it.isNotBlank() }?.let { heading ->
                        Text(
                            text = heading,
                            fontSize = (fontSizeSp.value + 2f).sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryAccent
                        )
                    }
                    Text(
                        text = section.body,
                        fontSize = fontSizeSp,
                        lineHeight = lineHeightSp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun DocumentReaderInfoDialog(
    item: FileItem,
    loadResult: DocumentLoadResult?,
    onDismiss: () -> Unit
) {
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
                text = stringResource(R.string.documents_reader_info_title),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("reader_info_dialog_title")
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                ReaderInfoRow("Document name", item.name)
                ReaderInfoRow("Format", "${DocumentClassifier.getTypeLabel(item)} (${item.mimeType})")
                ReaderInfoRow("Size", "${item.formattedSize} (${item.sizeBytes} bytes)")
                ReaderInfoRow("Location", item.path)
                when (loadResult) {
                    is DocumentLoadResult.PdfReady -> {
                        ReaderInfoRow("Pages", "${loadResult.pageCount}")
                        if (loadResult.title.isNotBlank() && loadResult.title != item.name.substringBeforeLast('.')) {
                            ReaderInfoRow("PDF Title", loadResult.title)
                        }
                        if (loadResult.author != "Unknown") {
                            ReaderInfoRow("Author", loadResult.author)
                        }
                    }
                    is DocumentLoadResult.TextSectionsReady -> {
                        ReaderInfoRow("Sections", "${loadResult.sections.size}")
                        loadResult.author?.takeIf { it.isNotBlank() }?.let {
                            ReaderInfoRow("Author", it)
                        }
                    }
                    else -> Unit
                }
                if (createdText != null) {
                    ReaderInfoRow("Date created", createdText)
                }
                ReaderInfoRow("Date modified", modifiedText)
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("reader_info_close_button")
            ) {
                Text(stringResource(R.string.action_ok))
            }
        }
    )
}

@Composable
private fun ReaderInfoRow(label: String, value: String) {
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
