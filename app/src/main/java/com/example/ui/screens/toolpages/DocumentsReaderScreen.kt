package com.example.ui.screens.toolpages

import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Description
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.R
import com.example.data.local.StorageScannerEngine
import com.example.data.model.DocumentClassifier
import com.example.data.model.FileItem
import com.example.data.processing.DocumentContentEngine
import com.example.data.processing.DocumentReaderSortBy
import com.example.data.processing.DocumentReaderTypeFilter
import com.example.data.processing.DocumentReadingProgressStore
import com.example.ui.components.getFileIcon
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.AppFormatting
import com.example.util.LocalAppPreferences
import java.io.File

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
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val appPrefs = LocalAppPreferences.current
    val primaryAccent = appPrefs.accentColor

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
        externalSearchQuery,
        sortBy,
        sortAscending
    ) {
        val filtered = deduplicatedDocuments.filter { doc ->
            selectedFilter.matches(doc) &&
                UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, doc.name, doc.extension, doc.path)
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
    LaunchedEffect(selectedFilter, externalSearchQuery, sortBy, sortAscending) {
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

                filteredSortedDocuments.isEmpty() && externalSearchQuery.isNotBlank() -> {
                    UnifiedSearchEmptyState(
                        query = externalSearchQuery,
                        onClearSearch = onClearExternalSearch,
                        testTag = "doc_reader_search_empty_state",
                        accentColor = primaryAccent,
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
