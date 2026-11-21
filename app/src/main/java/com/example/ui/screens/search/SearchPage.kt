package com.example.ui.screens.search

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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.ExternalStorageAccount
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import com.example.ui.components.CloudFileActionModal
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.getFileIcon
import com.example.ui.components.getProviderColor
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.AppFormatting
import com.example.util.LocalAppPreferences

enum class SimpleSearchFilter(
    val label: String,
    val icon: ImageVector,
    val color: Color
) {
    ALL("All", Icons.Default.FilterAlt, Color(0xFF3B82F6)),
    FOLDERS("Folders", Icons.Default.Folder, Color(0xFFF59E0B)),
    FILES("Files", Icons.Default.InsertDriveFile, Color(0xFF0284C7)),
    MUSIC("Music", Icons.Default.MusicNote, Color(0xFFF97316)),
    PICTURES("Pictures", Icons.Default.Image, Color(0xFF8B5CF6)),
    VIDEOS("Videos", Icons.Default.Movie, Color(0xFFEC4899)),
    DOCUMENTS("Documents", Icons.Default.Description, Color(0xFF10B981)),
    CLOUD("Cloud", Icons.Default.Cloud, Color(0xFF06B6D4))
}

@Composable
fun SearchPage(
    allFiles: List<FileItem>,
    externalAccounts: List<ExternalStorageAccount> = emptyList(),
    initialQuery: String = "",
    onFileClick: (FileItem) -> Unit,
    onFolderClick: (FileItem) -> Unit,
    onDownloadCloudFile: (FileItem) -> Unit = {},
    onShareCloudFile: (FileItem) -> Unit = {},
    searchHistory: List<String> = emptyList(),
    incognitoMode: Boolean = false,
    onSubmitSearch: (String) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val visualPrefs = LocalAppPreferences.current
    val primaryAccent = visualPrefs.accentColor

    var query by remember { mutableStateOf(initialQuery) }
    var selectedFilter by remember { mutableStateOf(SimpleSearchFilter.ALL) }
    var selectedCloudFile by remember { mutableStateOf<FileItem?>(null) }
    var selectedCloudAccount by remember { mutableStateOf<ExternalStorageAccount?>(null) }

    // Combine local items and connected cloud accounts
    val allSearchableItemsWithAccount = remember(allFiles, externalAccounts) {
        val localItems = allFiles.distinctBy { it.path }.map { it to null }
        val cloudItems = externalAccounts.flatMap { acc -> acc.files.map { file -> file to acc } }
        localItems + cloudItems
    }

    // Filter results according to query and the selected simple filter
    val filteredResults = remember(query, selectedFilter, allSearchableItemsWithAccount) {
        val q = query.trim().lowercase()

        allSearchableItemsWithAccount.filter { (item, account) ->
            // 1. Query match
            val matchesQuery = q.isEmpty() ||
                item.name.lowercase().contains(q) ||
                item.extension.lowercase().contains(q) ||
                item.path.lowercase().contains(q) ||
                (account?.provider?.lowercase()?.contains(q) == true) ||
                (account?.name?.lowercase()?.contains(q) == true)

            // 2. Simple filter match (Folders vs Files vs Music vs Pictures vs Videos vs Documents vs Cloud)
            val matchesFilter = when (selectedFilter) {
                SimpleSearchFilter.ALL -> true
                SimpleSearchFilter.FOLDERS -> item.isDirectory
                SimpleSearchFilter.FILES -> !item.isDirectory
                SimpleSearchFilter.MUSIC -> item.category == FileCategory.AUDIO && !item.isDirectory
                SimpleSearchFilter.PICTURES -> item.category == FileCategory.IMAGES && !item.isDirectory
                SimpleSearchFilter.VIDEOS -> item.category == FileCategory.VIDEOS && !item.isDirectory
                SimpleSearchFilter.DOCUMENTS -> (item.category == FileCategory.DOCUMENTS || item.category == FileCategory.PDF) && !item.isDirectory
                SimpleSearchFilter.CLOUD -> item.source == StorageSource.GOOGLE_DRIVE || item.source == StorageSource.ONEDRIVE
            }

            matchesQuery && matchesFilter
        }.sortedWith { a, b ->
            val itemA = a.first
            val itemB = b.first
            if (itemA.isDirectory != itemB.isDirectory) {
                if (itemA.isDirectory) -1 else 1
            } else {
                itemA.name.compareTo(itemB.name, ignoreCase = true)
            }
        }
    }

    // Precalculate counts for each filter pill based on current query
    val countsMap = remember(query, allSearchableItemsWithAccount) {
        val q = query.trim().lowercase()
        val queryFiltered = allSearchableItemsWithAccount.filter { (item, account) ->
            q.isEmpty() ||
                item.name.lowercase().contains(q) ||
                item.extension.lowercase().contains(q) ||
                item.path.lowercase().contains(q) ||
                (account?.provider?.lowercase()?.contains(q) == true) ||
                (account?.name?.lowercase()?.contains(q) == true)
        }
        mapOf(
            SimpleSearchFilter.ALL to queryFiltered.size,
            SimpleSearchFilter.FOLDERS to queryFiltered.count { it.first.isDirectory },
            SimpleSearchFilter.FILES to queryFiltered.count { !it.first.isDirectory },
            SimpleSearchFilter.MUSIC to queryFiltered.count { it.first.category == FileCategory.AUDIO && !it.first.isDirectory },
            SimpleSearchFilter.PICTURES to queryFiltered.count { it.first.category == FileCategory.IMAGES && !it.first.isDirectory },
            SimpleSearchFilter.VIDEOS to queryFiltered.count { it.first.category == FileCategory.VIDEOS && !it.first.isDirectory },
            SimpleSearchFilter.DOCUMENTS to queryFiltered.count { (it.first.category == FileCategory.DOCUMENTS || it.first.category == FileCategory.PDF) && !it.first.isDirectory },
            SimpleSearchFilter.CLOUD to queryFiltered.count { it.first.source == StorageSource.GOOGLE_DRIVE || it.first.source == StorageSource.ONEDRIVE }
        )
    }

    val isFilterActive = query.isNotBlank() || selectedFilter != SimpleSearchFilter.ALL

    ToolPageLayout(
        title = stringResource(R.string.action_search),
        subtitle = if (incognitoMode) "Incognito browsing active • History paused" else "Search folders, files, music & photos",
        icon = Icons.Default.Search,
        iconBg = primaryAccent,
        onBack = onBack,
        actions = {
            if (isFilterActive) {
                IconButton(
                    onClick = {
                        query = ""
                        selectedFilter = SimpleSearchFilter.ALL
                    },
                    modifier = Modifier.testTag("reset_search_filter_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reset Filters",
                        tint = primaryAccent
                    )
                }
            }
        },
        modifier = modifier
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("search_page_content"),
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // A. Search Bar
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            text = "Search by name, path or extension...",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = stringResource(R.string.action_search),
                            tint = primaryAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            if (query.isNotBlank() && !incognitoMode) {
                                onSubmitSearch(query.trim())
                            }
                        }
                    ),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = primaryAccent,
                        unfocusedBorderColor = if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.6f) else Color(0xFFCCE4F7),
                        focusedContainerColor = if (isDark) Color(0xFF0D1B2A).copy(alpha = 0.85f) else Color(0xFFFFFFFF).copy(alpha = 0.9f),
                        unfocusedContainerColor = if (isDark) Color(0xFF0D1B2A).copy(alpha = 0.7f) else Color(0xFFFFFFFF).copy(alpha = 0.75f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_page_query_input")
                )
            }

            if (!incognitoMode && searchHistory.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Recent Searches",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = onClearHistory,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("Clear", fontSize = 11.sp, color = primaryAccent)
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(searchHistory) { past ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = primaryAccent.copy(alpha = 0.12f),
                                    modifier = Modifier
                                        .clickable { query = past }
                                        .testTag("search_history_chip_$past")
                                ) {
                                    Text(
                                        text = past,
                                        fontSize = 11.sp,
                                        color = primaryAccent,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // B. Simple Single-Row Filter Chips (All, Folders, Files, Music, Pictures, Videos, Docs, Cloud)
            item {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp)
                ) {
                    items(SimpleSearchFilter.values()) { filter ->
                        val isSelected = selectedFilter == filter
                        val count = countsMap[filter] ?: 0

                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedFilter = filter },
                            leadingIcon = {
                                Icon(
                                    imageVector = filter.icon,
                                    contentDescription = filter.label,
                                    tint = if (isSelected) Color.White else filter.color,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = filter.label,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "($count)",
                                        fontSize = 10.sp,
                                        color = if (isSelected) Color.White.copy(alpha = 0.85f) else filter.color,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = filter.color,
                                selectedLabelColor = Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("simple_filter_${filter.name}")
                        )
                    }
                }
            }

            // C. Clean Results Status
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${filteredResults.size} Results",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (selectedFilter != SimpleSearchFilter.ALL) {
                        GlassmorphicBadge(
                            text = "Filtered: ${selectedFilter.label}",
                            badgeColor = selectedFilter.color
                        )
                    }
                }
            }

            // D. Search Results List
            if (filteredResults.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = if (query.isNotBlank()) "No items matching \"$query\"" else "No ${selectedFilter.label.lowercase()} found",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Try selecting \"All\" or clearing the search query.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (isFilterActive) {
                                TextButton(
                                    onClick = {
                                        query = ""
                                        selectedFilter = SimpleSearchFilter.ALL
                                    }
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Reset Filter", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            } else {
                items(filteredResults, key = { it.first.id + it.first.path }) { (item, account) ->
                    SearchPageItemRow(
                        item = item,
                        account = account,
                        onClick = {
                            if (query.isNotBlank() && !incognitoMode) {
                                onSubmitSearch(query.trim())
                            }
                            if (item.isDirectory) {
                                onFolderClick(item)
                            } else if (item.source != StorageSource.LOCAL) {
                                selectedCloudFile = item
                                selectedCloudAccount = account
                            } else {
                                onFileClick(item)
                            }
                        },
                        onCloudDownload = if (item.source != StorageSource.LOCAL) {
                            { onDownloadCloudFile(item) }
                        } else null
                    )
                }
            }
        }
    }

    // Cloud file action dialog
    if (selectedCloudFile != null) {
        CloudFileActionModal(
            file = selectedCloudFile!!,
            account = selectedCloudAccount,
            onDismiss = { selectedCloudFile = null },
            onDownloadToLocal = { onDownloadCloudFile(it) },
            onShareLink = { onShareCloudFile(it) }
        )
    }
}

@Composable
private fun SearchPageItemRow(
    item: FileItem,
    account: ExternalStorageAccount?,
    onClick: () -> Unit,
    onCloudDownload: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val (icon, iconColor) = getFileIcon(item)
    val isFolder = item.isDirectory
    val isCloud = item.source != StorageSource.LOCAL
    val providerColor = getProviderColor(account?.provider ?: item.source.displayName)

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) {
                if (isFolder) Color(0xFF0F2338) else MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
            } else {
                if (isFolder) Color(0xFFF0FDF4) else Color(0xFFFFFFFF).copy(alpha = 0.9f)
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = if (isFolder) 1.dp else 0.5.dp,
                color = if (isFolder) Color(0xFFF59E0B).copy(alpha = 0.45f) else if (isDark) providerColor.copy(alpha = 0.3f) else Color(0xFFD4E9F8),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .testTag("search_page_result_${item.name}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Icon squircle with distinctive folder/media styling
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isFolder) Color(0xFFF59E0B).copy(alpha = 0.18f)
                        else iconColor.copy(alpha = 0.16f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isFolder) Icons.Default.Folder else icon,
                    contentDescription = item.extension,
                    tint = if (isFolder) Color(0xFFF59E0B) else iconColor,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = AppFormatting.formatDisplayFileName(item, LocalAppPreferences.current.showFileExtensions),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    // Type tag: Folder vs Category
                    if (isFolder) {
                        GlassmorphicBadge(text = "FOLDER", badgeColor = Color(0xFFF59E0B))
                    } else {
                        when (item.category) {
                            FileCategory.IMAGES -> GlassmorphicBadge(text = "IMAGE", badgeColor = Color(0xFF8B5CF6))
                            FileCategory.AUDIO -> GlassmorphicBadge(text = "AUDIO", badgeColor = Color(0xFFF97316))
                            FileCategory.VIDEOS -> GlassmorphicBadge(text = "VIDEO", badgeColor = Color(0xFFEC4899))
                            FileCategory.DOCUMENTS -> GlassmorphicBadge(text = "DOC", badgeColor = Color(0xFF10B981))
                            FileCategory.PDF -> GlassmorphicBadge(text = "PDF", badgeColor = Color(0xFFEF4444))
                            FileCategory.ARCHIVES -> GlassmorphicBadge(text = "ARCHIVE", badgeColor = Color(0xFF64748B))
                            FileCategory.APK -> GlassmorphicBadge(text = "APK", badgeColor = Color(0xFF84CC16))
                            FileCategory.APPLICATIONS -> GlassmorphicBadge(text = "APP", badgeColor = Color(0xFF6366F1))
                            FileCategory.DOWNLOADS -> GlassmorphicBadge(text = "DOWNLOAD", badgeColor = Color(0xFF14B8A6))
                            FileCategory.NOTES -> GlassmorphicBadge(text = "NOTE", badgeColor = Color(0xFFF59E0B))
                            else -> GlassmorphicBadge(text = "OTHER", badgeColor = Color(0xFF64748B))
                        }
                    }

                    // Storage Origin Tag
                    val sourceName = when (item.source) {
                        StorageSource.LOCAL -> "Local"
                        StorageSource.GOOGLE_DRIVE -> "Drive"
                        StorageSource.ONEDRIVE -> "OneDrive"
                        else -> account?.provider ?: item.source.displayName
                    }
                    GlassmorphicBadge(text = sourceName, badgeColor = providerColor)
                }

                Spacer(modifier = Modifier.height(3.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isFolder || LocalAppPreferences.current.displayFileSizes) {
                        Text(
                            text = if (isFolder) "Folder Directory" else item.formattedSize,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isFolder) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "•",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = item.path,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }

            // Quick action on right
            if (isFolder) {
                IconButton(onClick = onClick) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = "Open Folder",
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else if (isCloud && onCloudDownload != null) {
                IconButton(onClick = onCloudDownload) {
                    Icon(
                        imageVector = Icons.Default.CloudDownload,
                        contentDescription = "Download",
                        tint = providerColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
