package com.example.ui.screens.toolpages

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.EmptyFolderItem
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.LargeFilesSortOption
import com.example.data.model.OldDownloadsSortOption
import com.example.data.model.RecentlyModifiedSortOption
import com.example.data.model.StorageDevice
import com.example.data.processing.DuplicateGroupResult
import com.example.ui.components.FolderPickerDialog
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.GlassmorphicLabel
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import com.example.util.LocalAppPreferences
import com.example.util.LocaleHelper
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

// =============================================================================
// 1. LARGE FILES DISCOVERY PAGE
// =============================================================================
@Composable
fun LargeFilesDiscoveryPage(
    onLoadLargeFiles: suspend (Long) -> List<FileItem>,
    hasStoragePermission: Boolean,
    onRequestStoragePermission: () -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onShareFiles: (List<FileItem>) -> Unit,
    onMoveFiles: suspend (List<FileItem>, File) -> Boolean,
    onDeleteFiles: (List<FileItem>) -> Unit,
    quickFolders: List<Pair<String, File>>,
    listSubdirectories: suspend (String) -> List<File>,
    onCreateFolder: suspend (String, String) -> Boolean,
    onBack: () -> Unit,
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val accent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    var minSizeMb by remember { mutableIntStateOf(1) }
    var sortOption by remember { mutableStateOf(LargeFilesSortOption.LARGEST) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var rawFiles by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    val selectedIds = remember { mutableStateListOf<String>() }
    var moveTargets by remember { mutableStateOf<List<FileItem>?>(null) }
    var deleteTargets by remember { mutableStateOf<List<FileItem>?>(null) }

    LaunchedEffect(minSizeMb, reloadNonce) {
        isLoading = true
        errorMessage = null
        try {
            rawFiles = onLoadLargeFiles(minSizeMb.toLong() * 1024L * 1024L)
        } catch (t: Throwable) {
            errorMessage = t.localizedMessage ?: context.getString(R.string.discovery_failed_large_files)
        } finally {
            isLoading = false
        }
    }

    val displayedFiles = remember(rawFiles, sortOption, externalSearchQuery, externalTypeFilter) {
        val filtered = rawFiles.filter {
            UnifiedSearchMatcher.matchesFileItem(it, externalSearchQuery, externalTypeFilter)
        }
        when (sortOption) {
            LargeFilesSortOption.LARGEST -> filtered.sortedByDescending { it.sizeBytes }
            LargeFilesSortOption.SMALLEST -> filtered.sortedBy { it.sizeBytes }
            LargeFilesSortOption.FILE_TYPE -> filtered.sortedWith(
                compareBy<FileItem>({ it.category.displayName }, { -it.sizeBytes })
            )
        }
    }

    val selectedFiles = remember(displayedFiles, selectedIds.size, selectedIds.toList()) {
        displayedFiles.filter { it.id in selectedIds }
    }
    val totalBytes = remember(displayedFiles) { displayedFiles.sumOf { it.sizeBytes } }

    ToolPageLayout(
        title = stringResource(R.string.explore_large_files_title),
        subtitle = stringResource(R.string.discovery_files_size_sub, displayedFiles.size, StorageDevice.formatBytes(totalBytes)),
        icon = Icons.Default.Storage,
        iconBg = Color(0xFFF59E0B),
        onBack = onBack,
        pageTagKey = "Large Files",
        actions = {
            IconButton(
                onClick = { reloadNonce++ },
                modifier = Modifier.testTag("large_files_refresh_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.discovery_refresh_large))
            }
        },
        modifier = modifier.testTag("discovery_large_files_page")
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!hasStoragePermission) {
                DiscoveryPermissionBanner(onRequestPermission = onRequestStoragePermission)
            }

            // Threshold filter pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.discovery_min_label), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                listOf(1, 10, 50, 100).forEach { mb ->
                    GlassmorphicLabel(
                        text = if (mb == 1) stringResource(R.string.discovery_all_gte_1mb) else stringResource(R.string.cleaner_size_gt_mb, mb),
                        isSelected = minSizeMb == mb,
                        accentColor = accent,
                        shape = RoundedCornerShape(8.dp),
                        fontSize = 11.sp,
                        horizontalPadding = 10.dp,
                        verticalPadding = 4.dp,
                        onClick = {
                            minSizeMb = mb
                            selectedIds.clear()
                        }
                    )
                }
            }

            // Sort chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.discovery_sort_label), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LargeFilesSortOption.entries.forEach { option ->
                    GlassmorphicLabel(
                        text = stringResource(option.labelRes),
                        isSelected = sortOption == option,
                        accentColor = Color(0xFFF59E0B),
                        shape = RoundedCornerShape(8.dp),
                        fontSize = 11.sp,
                        horizontalPadding = 10.dp,
                        verticalPadding = 4.dp,
                        modifier = Modifier.testTag("large_files_sort_${option.name}"),
                        onClick = { sortOption = option }
                    )
                }
            }

            DiscoverySelectionHeader(
                selectedCount = selectedFiles.size,
                totalCount = displayedFiles.size,
                selectedBytes = selectedFiles.sumOf { it.sizeBytes },
                accent = accent,
                isDark = isDark,
                onToggleSelectAll = {
                    if (selectedIds.size == displayedFiles.size) {
                        selectedIds.clear()
                    } else {
                        selectedIds.clear()
                        selectedIds.addAll(displayedFiles.map { it.id })
                    }
                }
            )

            when {
                isLoading -> DiscoveryLoadingView(stringResource(R.string.discovery_scanning_large), accent)
                errorMessage != null -> DiscoveryErrorView(errorMessage.orEmpty()) { reloadNonce++ }
                displayedFiles.isEmpty() -> {
                    if (rawFiles.isNotEmpty() && (externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL)) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            UnifiedSearchEmptyState(
                                query = externalSearchQuery,
                                onClearSearch = if (externalSearchQuery.isNotBlank()) onClearExternalSearch else null
                            )
                        }
                    } else {
                        DiscoveryEmptyView(
                            icon = Icons.Default.CheckCircle,
                            title = stringResource(R.string.discovery_no_large_found),
                            message = stringResource(R.string.discovery_no_large_msg, minSizeMb),
                            iconTint = Color(0xFF10B981)
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("large_files_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        items(displayedFiles, key = { it.path }) { file ->
                            val isSelected = file.id in selectedIds
                            val catLabel = stringResource(file.category.displayNameRes)
                            DiscoveryFileRowCard(
                                file = file,
                                isSelected = isSelected,
                                accent = accent,
                                isDark = isDark,
                                primaryBadgeText = file.formattedSize,
                                secondaryMetaText = if (file.extension.isNotBlank()) {
                                    stringResource(R.string.discovery_type_ext_fmt, catLabel, file.extension.uppercase())
                                } else {
                                    catLabel
                                },
                                locationText = file.parentDirectory.ifBlank { file.path },
                                onToggleSelect = {
                                    if (isSelected) selectedIds.remove(file.id) else selectedIds.add(file.id)
                                },
                                onOpen = { onOpenFile(file) },
                                onShare = { onShareFiles(listOf(file)) },
                                onMove = { moveTargets = listOf(file) },
                                onDelete = { deleteTargets = listOf(file) }
                            )
                        }
                    }
                }
            }

            DiscoveryBatchActionBar(
                visible = selectedFiles.isNotEmpty(),
                selectedCount = selectedFiles.size,
                accent = accent,
                onShare = { onShareFiles(selectedFiles) },
                onMove = { moveTargets = selectedFiles },
                onDelete = { deleteTargets = selectedFiles }
            )
        }
    }

    moveTargets?.let { targets ->
        val initial = targets.firstOrNull()?.parentDirectory?.let { File(it) }
            ?: quickFolders.firstOrNull()?.second
            ?: File("/")
        FolderPickerDialog(
            title = stringResource(R.string.discovery_move_n_files_title, targets.size),
            initialDir = initial,
            quickFolders = quickFolders,
            listSubdirectories = listSubdirectories,
            onCreateFolder = onCreateFolder,
            onConfirm = { dest ->
                scope.launch {
                    val ok = onMoveFiles(targets, dest)
                    if (ok) {
                        selectedIds.clear()
                        reloadNonce++
                    }
                }
                moveTargets = null
            },
            onDismiss = { moveTargets = null }
        )
    }

    deleteTargets?.let { targets ->
        DiscoveryDeleteConfirmDialog(
            title = stringResource(R.string.discovery_move_n_large_trash_title, targets.size),
            message = stringResource(R.string.discovery_move_n_trash_msg, StorageDevice.formatBytes(targets.sumOf { it.sizeBytes })),
            confirmLabel = stringResource(R.string.files_move_to_trash),
            onConfirm = {
                onDeleteFiles(targets)
                val deletedPaths = targets.map { it.path }.toSet()
                rawFiles = rawFiles.filterNot { it.path in deletedPaths }
                selectedIds.clear()
                deleteTargets = null
                reloadNonce++
            },
            onDismiss = { deleteTargets = null }
        )
    }
}

// =============================================================================
// 2. DUPLICATE FILES DISCOVERY PAGE
// =============================================================================
@Composable
fun DuplicateFilesDiscoveryPage(
    onScanDuplicates: suspend () -> List<DuplicateGroupResult>,
    hasStoragePermission: Boolean,
    onRequestStoragePermission: () -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onShareFiles: (List<FileItem>) -> Unit,
    onDeleteFiles: (List<FileItem>) -> Unit,
    onBack: () -> Unit,
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val accent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    var isScanning by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var groups by remember { mutableStateOf<List<DuplicateGroupResult>>(emptyList()) }
    var scanNonce by remember { mutableIntStateOf(0) }
    val selectedCopyPaths = remember { mutableStateListOf<String>() }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(scanNonce) {
        isScanning = true
        errorMessage = null
        try {
            groups = onScanDuplicates()
        } catch (t: Throwable) {
            errorMessage = t.localizedMessage ?: context.getString(R.string.discovery_failed_duplicates)
        } finally {
            isScanning = false
        }
    }

    val filteredGroups = remember(groups, externalSearchQuery, externalTypeFilter) {
        if (externalSearchQuery.isBlank() && externalTypeFilter == UnifiedSearchTypeFilter.ALL) {
            groups
        } else {
            groups.filter { grp ->
                grp.files.any { UnifiedSearchMatcher.matchesFileItem(it, externalSearchQuery, externalTypeFilter) }
            }
        }
    }

    val allCopyFiles = remember(filteredGroups) {
        filteredGroups.flatMap { it.files }
    }
    val selectedFiles = remember(allCopyFiles, selectedCopyPaths.size, selectedCopyPaths.toList()) {
        allCopyFiles.filter { it.path in selectedCopyPaths }
    }
    val reclaimableBytes = remember(filteredGroups) {
        filteredGroups.sumOf { it.fileSizeBytes * (it.files.size - 1).coerceAtLeast(0) }
    }

    ToolPageLayout(
        title = stringResource(R.string.explore_duplicate_files_title),
        subtitle = stringResource(R.string.discovery_dup_sub, filteredGroups.size, StorageDevice.formatBytes(reclaimableBytes)),
        icon = Icons.Default.ContentCopy,
        iconBg = Color(0xFF06B6D4),
        onBack = onBack,
        pageTagKey = "Duplicate Files",
        actions = {
            IconButton(
                onClick = {
                    selectedCopyPaths.clear()
                    scanNonce++
                },
                modifier = Modifier.testTag("duplicates_refresh_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.discovery_rescan_duplicates))
            }
        },
        modifier = modifier.testTag("discovery_duplicate_files_page")
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!hasStoragePermission) {
                DiscoveryPermissionBanner(onRequestPermission = onRequestStoragePermission)
            }

            // Verification rule info banner + safe helper action
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = if (isDark) 0.14f else 0.08f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.discovery_exact_sha_banner),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (filteredGroups.isNotEmpty()) {
                    GlassmorphicLabel(
                        text = stringResource(R.string.discovery_select_extras),
                        accentColor = Color(0xFF10B981),
                        shape = RoundedCornerShape(8.dp),
                        fontSize = 10.sp,
                        horizontalPadding = 8.dp,
                        verticalPadding = 4.dp,
                        leadingIcon = {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(13.dp))
                        },
                        onClick = {
                            selectedCopyPaths.clear()
                            filteredGroups.forEach { grp ->
                                grp.files.drop(1).forEach { selectedCopyPaths.add(it.path) }
                            }
                        }
                    )
                }
            }

            if (selectedFiles.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.discovery_selected_bytes_fmt, selectedFiles.size, StorageDevice.formatBytes(selectedFiles.sumOf { it.sizeBytes })),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                    TextButton(onClick = { selectedCopyPaths.clear() }) {
                        Text(stringResource(R.string.discovery_clear_selection), fontSize = 11.sp)
                    }
                }
            }

            when {
                isScanning -> DiscoveryLoadingView(stringResource(R.string.discovery_comparing_hashes), accent)
                errorMessage != null -> DiscoveryErrorView(errorMessage.orEmpty()) { scanNonce++ }
                filteredGroups.isEmpty() -> {
                    if (groups.isNotEmpty() && (externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL)) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            UnifiedSearchEmptyState(
                                query = externalSearchQuery,
                                onClearSearch = if (externalSearchQuery.isNotBlank()) onClearExternalSearch else null
                            )
                        }
                    } else {
                        DiscoveryEmptyView(
                            icon = Icons.Default.CheckCircle,
                            title = stringResource(R.string.discovery_no_duplicates_found),
                            message = stringResource(R.string.discovery_no_duplicates_msg),
                            iconTint = Color(0xFF10B981)
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("duplicates_list"),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        items(filteredGroups, key = { it.sha256Hash }) { group ->
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isDark) Color(0xFF0A192F) else Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        0.8.dp,
                                        if (isDark) Color(0xFF1B3860) else Color(0xFFE2E8F0),
                                        RoundedCornerShape(14.dp)
                                    )
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.discovery_identical_files_fmt, group.files.size, StorageDevice.formatBytes(group.fileSizeBytes)),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = accent
                                        )
                                        Text(
                                            text = stringResource(R.string.discovery_sha_short_fmt, group.sha256Hash.take(8)),
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    group.files.forEach { copy ->
                                        val isChecked = copy.path in selectedCopyPaths
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (isChecked) Color(0xFFEF4444).copy(alpha = 0.12f)
                                                    else if (isDark) Color(0xFF0F2038) else Color(0xFFF8FAFC)
                                                )
                                                .clickable {
                                                    if (isChecked) selectedCopyPaths.remove(copy.path)
                                                    else selectedCopyPaths.add(copy.path)
                                                }
                                                .padding(horizontal = 6.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = isChecked,
                                                onCheckedChange = { checked ->
                                                    if (checked) selectedCopyPaths.add(copy.path)
                                                    else selectedCopyPaths.remove(copy.path)
                                                },
                                                colors = CheckboxDefaults.colors(checkedColor = Color(0xFFEF4444)),
                                                modifier = Modifier.testTag("dup_checkbox_${copy.name}")
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = copy.name,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = copy.parentDirectory.ifBlank { copy.path },
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (isChecked) stringResource(R.string.discovery_marked_to_delete) else stringResource(R.string.discovery_keep_badge),
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isChecked) Color(0xFFEF4444) else Color(0xFF10B981)
                                                )
                                            }
                                            IconButton(
                                                onClick = { onOpenFile(copy) },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.OpenInNew,
                                                    contentDescription = stringResource(R.string.discovery_open_name_desc, copy.name),
                                                    tint = accent,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { onShareFiles(listOf(copy)) },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Share,
                                                    contentDescription = stringResource(R.string.discovery_share_name_desc, copy.name),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = selectedFiles.isNotEmpty()) {
                Button(
                    onClick = { showDeleteConfirm = true },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("duplicate_delete_selected_button")
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.discovery_delete_n_selected_fmt, selectedFiles.size, StorageDevice.formatBytes(selectedFiles.sumOf { it.sizeBytes })),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }

    if (showDeleteConfirm) {
        DiscoveryDeleteConfirmDialog(
            title = stringResource(R.string.discovery_delete_copies_title, selectedFiles.size),
            message = stringResource(R.string.discovery_delete_copies_msg, StorageDevice.formatBytes(selectedFiles.sumOf { it.sizeBytes })),
            confirmLabel = stringResource(R.string.files_move_to_trash),
            onConfirm = {
                val removed = selectedFiles.map { it.path }.toSet()
                onDeleteFiles(selectedFiles)
                groups = groups.mapNotNull { grp ->
                    val remaining = grp.files.filterNot { it.path in removed }
                    if (remaining.size >= 2) grp.copy(files = remaining) else null
                }
                selectedCopyPaths.clear()
                showDeleteConfirm = false
                scanNonce++
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

// =============================================================================
// 3. EMPTY FOLDERS DISCOVERY PAGE
// =============================================================================
@Composable
fun EmptyFoldersDiscoveryPage(
    onLoadEmptyFolders: suspend () -> List<EmptyFolderItem>,
    onDeleteFolders: suspend (List<EmptyFolderItem>) -> Int,
    onOpenFolder: (EmptyFolderItem) -> Unit,
    hasStoragePermission: Boolean,
    onRequestStoragePermission: () -> Unit,
    onBack: () -> Unit,
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val accent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var rawFolders by remember { mutableStateOf<List<EmptyFolderItem>>(emptyList()) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    val selectedPaths = remember { mutableStateListOf<String>() }
    var deleteTargets by remember { mutableStateOf<List<EmptyFolderItem>?>(null) }

    LaunchedEffect(reloadNonce) {
        isLoading = true
        errorMessage = null
        try {
            rawFolders = onLoadEmptyFolders()
        } catch (t: Throwable) {
            errorMessage = t.localizedMessage ?: context.getString(R.string.discovery_failed_empty_folders)
        } finally {
            isLoading = false
        }
    }

    val displayedFolders = remember(rawFolders, externalSearchQuery) {
        if (externalSearchQuery.isBlank()) rawFolders
        else rawFolders.filter {
            UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, it.name, it.path, it.parentDirectory)
        }
    }

    val selectedFolders = remember(displayedFolders, selectedPaths.size, selectedPaths.toList()) {
        displayedFolders.filter { it.path in selectedPaths }
    }

    ToolPageLayout(
        title = stringResource(R.string.explore_empty_folders_title),
        subtitle = stringResource(R.string.discovery_empty_folders_sub, displayedFolders.size),
        icon = Icons.Default.FolderOff,
        iconBg = Color(0xFF8B5CF6),
        onBack = onBack,
        pageTagKey = "Empty Folders",
        actions = {
            IconButton(
                onClick = { reloadNonce++ },
                modifier = Modifier.testTag("empty_folders_refresh_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.discovery_refresh_empty_folders))
            }
        },
        modifier = modifier.testTag("discovery_empty_folders_page")
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!hasStoragePermission) {
                DiscoveryPermissionBanner(onRequestPermission = onRequestStoragePermission)
            }

            DiscoverySelectionHeader(
                selectedCount = selectedFolders.size,
                totalCount = displayedFolders.size,
                selectedBytes = 0L,
                accent = accent,
                isDark = isDark,
                onToggleSelectAll = {
                    if (selectedPaths.size == displayedFolders.size) {
                        selectedPaths.clear()
                    } else {
                        selectedPaths.clear()
                        selectedPaths.addAll(displayedFolders.map { it.path })
                    }
                }
            )

            when {
                isLoading -> DiscoveryLoadingView(stringResource(R.string.discovery_checking_empty_folders), accent)
                errorMessage != null -> DiscoveryErrorView(errorMessage.orEmpty()) { reloadNonce++ }
                displayedFolders.isEmpty() -> {
                    if (rawFolders.isNotEmpty() && externalSearchQuery.isNotBlank()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            UnifiedSearchEmptyState(
                                query = externalSearchQuery,
                                onClearSearch = onClearExternalSearch
                            )
                        }
                    } else {
                        DiscoveryEmptyView(
                            icon = Icons.Default.CheckCircle,
                            title = stringResource(R.string.discovery_no_empty_folders),
                            message = stringResource(R.string.discovery_no_empty_folders_msg),
                            iconTint = Color(0xFF10B981)
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("empty_folders_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        items(displayedFolders, key = { it.path }) { folder ->
                            val isSelected = folder.path in selectedPaths
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) accent.copy(alpha = 0.14f)
                                    else if (isDark) Color(0xFF0A192F) else Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = if (isSelected) 1.2.dp else 0.8.dp,
                                        color = if (isSelected) accent
                                        else if (isDark) Color(0xFF1B3860) else Color(0xFFE2E8F0),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        if (isSelected) selectedPaths.remove(folder.path) else selectedPaths.add(folder.path)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = isSelected,
                                        onCheckedChange = { checked ->
                                            if (checked) selectedPaths.add(folder.path) else selectedPaths.remove(folder.path)
                                        },
                                        colors = CheckboxDefaults.colors(checkedColor = accent)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF8B5CF6).copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.FolderOff,
                                            contentDescription = null,
                                            tint = Color(0xFF8B5CF6),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = folder.name,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = folder.path,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { onOpenFolder(folder) },
                                        modifier = Modifier
                                            .size(40.dp)
                                            .testTag("empty_folder_open_${folder.name}")
                                    ) {
                                        Icon(
                                            Icons.Default.FolderOpen,
                                            contentDescription = stringResource(R.string.discovery_open_name_desc, folder.name),
                                            tint = accent,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { deleteTargets = listOf(folder) },
                                        modifier = Modifier
                                            .size(40.dp)
                                            .testTag("empty_folder_delete_${folder.name}")
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = stringResource(R.string.discovery_delete_name_desc, folder.name),
                                            tint = Color(0xFFEF4444),
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = selectedFolders.isNotEmpty()) {
                Button(
                    onClick = { deleteTargets = selectedFolders },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("empty_folders_delete_button")
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.discovery_delete_n_empty_btn, selectedFolders.size), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }

    deleteTargets?.let { targets ->
        DiscoveryDeleteConfirmDialog(
            title = stringResource(R.string.discovery_delete_n_empty_title, targets.size),
            message = stringResource(R.string.discovery_delete_n_empty_msg),
            confirmLabel = stringResource(R.string.discovery_delete_empty_confirm),
            onConfirm = {
                scope.launch {
                    val count = onDeleteFolders(targets)
                    if (count > 0) {
                        val removed = targets.map { it.path }.toSet()
                        rawFolders = rawFolders.filterNot { it.path in removed }
                    }
                    selectedPaths.clear()
                    deleteTargets = null
                    reloadNonce++
                }
            },
            onDismiss = { deleteTargets = null }
        )
    }
}

// =============================================================================
// 4. OLD DOWNLOADS DISCOVERY PAGE
// =============================================================================
@Composable
fun OldDownloadsDiscoveryPage(
    onLoadOldDownloads: suspend () -> List<FileItem>,
    hasStoragePermission: Boolean,
    onRequestStoragePermission: () -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onShareFiles: (List<FileItem>) -> Unit,
    onMoveFiles: suspend (List<FileItem>, File) -> Boolean,
    onDeleteFiles: (List<FileItem>) -> Unit,
    quickFolders: List<Pair<String, File>>,
    listSubdirectories: suspend (String) -> List<File>,
    onCreateFolder: suspend (String, String) -> Boolean,
    onBack: () -> Unit,
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val accent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    var minAgeDays by remember { mutableIntStateOf(0) }
    var sortOption by remember { mutableStateOf(OldDownloadsSortOption.DATE_OLDEST) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var rawFiles by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    val selectedIds = remember { mutableStateListOf<String>() }
    var moveTargets by remember { mutableStateOf<List<FileItem>?>(null) }
    var deleteTargets by remember { mutableStateOf<List<FileItem>?>(null) }

    LaunchedEffect(reloadNonce) {
        isLoading = true
        errorMessage = null
        try {
            rawFiles = onLoadOldDownloads()
        } catch (t: Throwable) {
            errorMessage = t.localizedMessage ?: context.getString(R.string.discovery_failed_downloads)
        } finally {
            isLoading = false
        }
    }

    val displayedFiles = remember(rawFiles, minAgeDays, sortOption, externalSearchQuery, externalTypeFilter) {
        val now = System.currentTimeMillis()
        val cutoffMs = minAgeDays.toLong() * 24L * 60L * 60L * 1000L
        val filtered = rawFiles.filter { file ->
            val matchesAge = if (minAgeDays <= 0) true else (now - file.modifiedTime) >= cutoffMs
            matchesAge && UnifiedSearchMatcher.matchesFileItem(file, externalSearchQuery, externalTypeFilter)
        }
        when (sortOption) {
            OldDownloadsSortOption.DATE_OLDEST -> filtered.sortedBy { it.modifiedTime }
            OldDownloadsSortOption.DATE_NEWEST -> filtered.sortedByDescending { it.modifiedTime }
            OldDownloadsSortOption.SIZE -> filtered.sortedByDescending { it.sizeBytes }
            OldDownloadsSortOption.FILE_TYPE -> filtered.sortedWith(
                compareBy<FileItem>({ it.category.displayName }, { it.modifiedTime })
            )
        }
    }

    val selectedFiles = remember(displayedFiles, selectedIds.size, selectedIds.toList()) {
        displayedFiles.filter { it.id in selectedIds }
    }

    ToolPageLayout(
        title = stringResource(R.string.explore_old_downloads_title),
        subtitle = stringResource(R.string.discovery_downloads_sub, displayedFiles.size),
        icon = Icons.Default.Download,
        iconBg = Color(0xFF14B8A6),
        onBack = onBack,
        pageTagKey = "Old Downloads",
        actions = {
            IconButton(
                onClick = { reloadNonce++ },
                modifier = Modifier.testTag("old_downloads_refresh_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.discovery_refresh_old_downloads))
            }
        },
        modifier = modifier.testTag("discovery_old_downloads_page")
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!hasStoragePermission) {
                DiscoveryPermissionBanner(onRequestPermission = onRequestStoragePermission)
            }

            // Age filter pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.discovery_age_label), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                listOf(0, 7, 30, 90).forEach { days ->
                    val label = if (days == 0) {
                        stringResource(R.string.search_filter_all)
                    } else {
                        stringResource(R.string.discovery_age_days_plus, days)
                    }
                    GlassmorphicLabel(
                        text = label,
                        isSelected = minAgeDays == days,
                        accentColor = Color(0xFF14B8A6),
                        shape = RoundedCornerShape(8.dp),
                        fontSize = 11.sp,
                        horizontalPadding = 10.dp,
                        verticalPadding = 4.dp,
                        onClick = {
                            minAgeDays = days
                            selectedIds.clear()
                        }
                    )
                }
            }

            // Sort options
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.discovery_sort_label), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OldDownloadsSortOption.entries.forEach { opt ->
                    GlassmorphicLabel(
                        text = stringResource(opt.labelRes),
                        isSelected = sortOption == opt,
                        accentColor = accent,
                        shape = RoundedCornerShape(8.dp),
                        fontSize = 11.sp,
                        horizontalPadding = 10.dp,
                        verticalPadding = 4.dp,
                        modifier = Modifier.testTag("old_downloads_sort_${opt.name}"),
                        onClick = { sortOption = opt }
                    )
                }
            }

            DiscoverySelectionHeader(
                selectedCount = selectedFiles.size,
                totalCount = displayedFiles.size,
                selectedBytes = selectedFiles.sumOf { it.sizeBytes },
                accent = accent,
                isDark = isDark,
                onToggleSelectAll = {
                    if (selectedIds.size == displayedFiles.size) {
                        selectedIds.clear()
                    } else {
                        selectedIds.clear()
                        selectedIds.addAll(displayedFiles.map { it.id })
                    }
                }
            )

            when {
                isLoading -> DiscoveryLoadingView(stringResource(R.string.discovery_scanning_downloads), accent)
                errorMessage != null -> DiscoveryErrorView(errorMessage.orEmpty()) { reloadNonce++ }
                displayedFiles.isEmpty() -> {
                    if (rawFiles.isNotEmpty() && (externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL)) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            UnifiedSearchEmptyState(
                                query = externalSearchQuery,
                                onClearSearch = if (externalSearchQuery.isNotBlank()) onClearExternalSearch else null
                            )
                        }
                    } else {
                        DiscoveryEmptyView(
                            icon = Icons.Default.Download,
                            title = stringResource(R.string.discovery_no_matching_downloads),
                            message = if (minAgeDays > 0) {
                                stringResource(R.string.discovery_no_downloads_older, minAgeDays)
                            } else {
                                stringResource(R.string.discovery_no_downloads_folder)
                            },
                            iconTint = Color(0xFF14B8A6)
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("old_downloads_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        items(displayedFiles, key = { it.path }) { file ->
                            val isSelected = file.id in selectedIds
                            DiscoveryFileRowCard(
                                file = file,
                                isSelected = isSelected,
                                accent = accent,
                                isDark = isDark,
                                primaryBadgeText = formatFileAge(file.modifiedTime),
                                secondaryMetaText = stringResource(R.string.discovery_type_ext_fmt, file.formattedSize, stringResource(file.category.displayNameRes)),
                                locationText = file.parentDirectory.ifBlank { file.path },
                                onToggleSelect = {
                                    if (isSelected) selectedIds.remove(file.id) else selectedIds.add(file.id)
                                },
                                onOpen = { onOpenFile(file) },
                                onShare = { onShareFiles(listOf(file)) },
                                onMove = { moveTargets = listOf(file) },
                                onDelete = { deleteTargets = listOf(file) }
                            )
                        }
                    }
                }
            }

            DiscoveryBatchActionBar(
                visible = selectedFiles.isNotEmpty(),
                selectedCount = selectedFiles.size,
                accent = accent,
                onShare = { onShareFiles(selectedFiles) },
                onMove = { moveTargets = selectedFiles },
                onDelete = { deleteTargets = selectedFiles }
            )
        }
    }

    moveTargets?.let { targets ->
        val initial = targets.firstOrNull()?.parentDirectory?.let { File(it) }
            ?: quickFolders.firstOrNull()?.second
            ?: File("/")
        FolderPickerDialog(
            title = stringResource(R.string.discovery_move_n_downloads_title, targets.size),
            initialDir = initial,
            quickFolders = quickFolders,
            listSubdirectories = listSubdirectories,
            onCreateFolder = onCreateFolder,
            onConfirm = { dest ->
                scope.launch {
                    val ok = onMoveFiles(targets, dest)
                    if (ok) {
                        selectedIds.clear()
                        reloadNonce++
                    }
                }
                moveTargets = null
            },
            onDismiss = { moveTargets = null }
        )
    }

    deleteTargets?.let { targets ->
        DiscoveryDeleteConfirmDialog(
            title = stringResource(R.string.discovery_move_n_downloads_trash_title, targets.size),
            message = stringResource(R.string.discovery_move_n_trash_msg, StorageDevice.formatBytes(targets.sumOf { it.sizeBytes })),
            confirmLabel = stringResource(R.string.files_move_to_trash),
            onConfirm = {
                onDeleteFiles(targets)
                val deleted = targets.map { it.path }.toSet()
                rawFiles = rawFiles.filterNot { it.path in deleted }
                selectedIds.clear()
                deleteTargets = null
                reloadNonce++
            },
            onDismiss = { deleteTargets = null }
        )
    }
}

// =============================================================================
// 5. RECENTLY MODIFIED DISCOVERY PAGE
// =============================================================================
@Composable
fun RecentlyModifiedDiscoveryPage(
    onLoadRecentlyModified: suspend () -> List<FileItem>,
    hasStoragePermission: Boolean,
    onRequestStoragePermission: () -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onShareFiles: (List<FileItem>) -> Unit,
    onMoveFiles: suspend (List<FileItem>, File) -> Boolean,
    onDeleteFiles: (List<FileItem>) -> Unit,
    quickFolders: List<Pair<String, File>>,
    listSubdirectories: suspend (String) -> List<File>,
    onCreateFolder: suspend (String, String) -> Boolean,
    onBack: () -> Unit,
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val accent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    var sortOption by remember { mutableStateOf(RecentlyModifiedSortOption.NEWEST) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var rawFiles by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    val selectedIds = remember { mutableStateListOf<String>() }
    var moveTargets by remember { mutableStateOf<List<FileItem>?>(null) }
    var deleteTargets by remember { mutableStateOf<List<FileItem>?>(null) }

    LaunchedEffect(reloadNonce) {
        isLoading = true
        errorMessage = null
        try {
            rawFiles = onLoadRecentlyModified()
        } catch (t: Throwable) {
            errorMessage = t.localizedMessage ?: context.getString(R.string.discovery_failed_recent_modified)
        } finally {
            isLoading = false
        }
    }

    val displayedFiles = remember(rawFiles, sortOption, externalSearchQuery, externalTypeFilter) {
        val filtered = rawFiles.filter {
            UnifiedSearchMatcher.matchesFileItem(it, externalSearchQuery, externalTypeFilter)
        }
        when (sortOption) {
            RecentlyModifiedSortOption.NEWEST -> filtered.sortedByDescending { it.modifiedTime }
            RecentlyModifiedSortOption.OLDEST -> filtered.sortedBy { it.modifiedTime }
        }
    }

    val selectedFiles = remember(displayedFiles, selectedIds.size, selectedIds.toList()) {
        displayedFiles.filter { it.id in selectedIds }
    }

    ToolPageLayout(
        title = stringResource(R.string.explore_recently_modified_title),
        subtitle = stringResource(R.string.discovery_recent_sub, displayedFiles.size),
        icon = Icons.Default.Update,
        iconBg = Color(0xFF3B82F6),
        onBack = onBack,
        pageTagKey = "Recently Modified",
        actions = {
            IconButton(
                onClick = { reloadNonce++ },
                modifier = Modifier.testTag("recently_modified_refresh_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.discovery_refresh_recent))
            }
        },
        modifier = modifier.testTag("discovery_recently_modified_page")
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!hasStoragePermission) {
                DiscoveryPermissionBanner(onRequestPermission = onRequestStoragePermission)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.discovery_sort_label), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                RecentlyModifiedSortOption.entries.forEach { opt ->
                    GlassmorphicLabel(
                        text = stringResource(opt.labelRes),
                        isSelected = sortOption == opt,
                        accentColor = accent,
                        shape = RoundedCornerShape(8.dp),
                        fontSize = 11.sp,
                        horizontalPadding = 12.dp,
                        verticalPadding = 5.dp,
                        modifier = Modifier.testTag("recent_modified_sort_${opt.name}"),
                        onClick = { sortOption = opt }
                    )
                }
            }

            DiscoverySelectionHeader(
                selectedCount = selectedFiles.size,
                totalCount = displayedFiles.size,
                selectedBytes = selectedFiles.sumOf { it.sizeBytes },
                accent = accent,
                isDark = isDark,
                onToggleSelectAll = {
                    if (selectedIds.size == displayedFiles.size) {
                        selectedIds.clear()
                    } else {
                        selectedIds.clear()
                        selectedIds.addAll(displayedFiles.map { it.id })
                    }
                }
            )

            when {
                isLoading -> DiscoveryLoadingView(stringResource(R.string.discovery_loading_recent), accent)
                errorMessage != null -> DiscoveryErrorView(errorMessage.orEmpty()) { reloadNonce++ }
                displayedFiles.isEmpty() -> {
                    if (rawFiles.isNotEmpty() && (externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL)) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            UnifiedSearchEmptyState(
                                query = externalSearchQuery,
                                onClearSearch = if (externalSearchQuery.isNotBlank()) onClearExternalSearch else null
                            )
                        }
                    } else {
                        DiscoveryEmptyView(
                            icon = Icons.Default.AccessTime,
                            title = stringResource(R.string.discovery_no_recent_title),
                            message = stringResource(R.string.discovery_no_recent_msg),
                            iconTint = accent
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("recently_modified_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        items(displayedFiles, key = { it.path }) { file ->
                            val isSelected = file.id in selectedIds
                            DiscoveryFileRowCard(
                                file = file,
                                isSelected = isSelected,
                                accent = accent,
                                isDark = isDark,
                                primaryBadgeText = formatModifiedDate(file.modifiedTime),
                                secondaryMetaText = stringResource(R.string.discovery_type_ext_fmt, stringResource(file.category.displayNameRes), file.formattedSize),
                                locationText = file.parentDirectory.ifBlank { file.path },
                                onToggleSelect = {
                                    if (isSelected) selectedIds.remove(file.id) else selectedIds.add(file.id)
                                },
                                onOpen = { onOpenFile(file) },
                                onShare = { onShareFiles(listOf(file)) },
                                onMove = { moveTargets = listOf(file) },
                                onDelete = { deleteTargets = listOf(file) }
                            )
                        }
                    }
                }
            }

            DiscoveryBatchActionBar(
                visible = selectedFiles.isNotEmpty(),
                selectedCount = selectedFiles.size,
                accent = accent,
                onShare = { onShareFiles(selectedFiles) },
                onMove = { moveTargets = selectedFiles },
                onDelete = { deleteTargets = selectedFiles }
            )
        }
    }

    moveTargets?.let { targets ->
        val initial = targets.firstOrNull()?.parentDirectory?.let { File(it) }
            ?: quickFolders.firstOrNull()?.second
            ?: File("/")
        FolderPickerDialog(
            title = stringResource(R.string.discovery_move_n_files_title, targets.size),
            initialDir = initial,
            quickFolders = quickFolders,
            listSubdirectories = listSubdirectories,
            onCreateFolder = onCreateFolder,
            onConfirm = { dest ->
                scope.launch {
                    val ok = onMoveFiles(targets, dest)
                    if (ok) {
                        selectedIds.clear()
                        reloadNonce++
                    }
                }
                moveTargets = null
            },
            onDismiss = { moveTargets = null }
        )
    }

    deleteTargets?.let { targets ->
        DiscoveryDeleteConfirmDialog(
            title = stringResource(R.string.discovery_move_n_trash_title, targets.size),
            message = stringResource(R.string.discovery_move_n_trash_msg, StorageDevice.formatBytes(targets.sumOf { it.sizeBytes })),
            confirmLabel = stringResource(R.string.files_move_to_trash),
            onConfirm = {
                onDeleteFiles(targets)
                val deleted = targets.map { it.path }.toSet()
                rawFiles = rawFiles.filterNot { it.path in deleted }
                selectedIds.clear()
                deleteTargets = null
                reloadNonce++
            },
            onDismiss = { deleteTargets = null }
        )
    }
}

// =============================================================================
// SHARED UI BUILDING BLOCKS FOR SMART DISCOVERY PAGES
// =============================================================================

@Composable
private fun DiscoveryFileRowCard(
    file: FileItem,
    isSelected: Boolean,
    accent: Color,
    isDark: Boolean,
    primaryBadgeText: String,
    secondaryMetaText: String,
    locationText: String,
    onToggleSelect: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val (icon, iconColor) = categoryVisual(file.category)

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) accent.copy(alpha = 0.13f)
            else if (isDark) Color(0xFF0A192F) else Color.White
        ),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isSelected) 1.2.dp else 0.8.dp,
                color = if (isSelected) accent
                else if (isDark) Color(0xFF1B3860) else Color(0xFFE2E8F0),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggleSelect() },
                colors = CheckboxDefaults.colors(checkedColor = accent)
            )
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(iconColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(20.dp))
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
                Text(
                    text = secondaryMetaText,
                    fontSize = 11.sp,
                    color = accent,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = locationText,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(horizontalAlignment = Alignment.End) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(accent.copy(alpha = 0.12f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = primaryBadgeText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        maxLines = 1
                    )
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("discovery_more_${file.name}")
                    ) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.discovery_actions_for_desc, file.name),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.documents_menu_open)) },
                            leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onOpen()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.documents_menu_share)) },
                            leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.documents_menu_move)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onMove()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.documents_menu_delete), color = Color(0xFFEF4444)) },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFEF4444)) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverySelectionHeader(
    selectedCount: Int,
    totalCount: Int,
    selectedBytes: Long,
    accent: Color,
    isDark: Boolean,
    onToggleSelectAll: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.cleaner_selected_of_fmt, selectedCount, totalCount),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (selectedBytes > 0L) {
                Spacer(modifier = Modifier.width(6.dp))
                GlassmorphicBadge(
                    text = StorageDevice.formatBytes(selectedBytes),
                    badgeColor = accent,
                    isDark = isDark,
                    fontSize = 10.sp
                )
            }
        }
        if (totalCount > 0) {
            TextButton(
                onClick = onToggleSelectAll,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Icon(
                    imageVector = if (selectedCount == totalCount) Icons.Default.Deselect else Icons.Default.SelectAll,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (selectedCount == totalCount) stringResource(R.string.cleaner_deselect_all) else stringResource(R.string.favorites_select_all),
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun DiscoveryBatchActionBar(
    visible: Boolean,
    selectedCount: Int,
    accent: Color,
    onShare: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    AnimatedVisibility(visible = visible) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onShare,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.documents_menu_share), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onMove,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.documents_menu_move), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = onDelete,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
            ) {
                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.discovery_delete_count_btn, selectedCount), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun DiscoveryPermissionBanner(onRequestPermission: () -> Unit) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF59E0B).copy(alpha = 0.14f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("discovery_permission_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.discovery_perm_limited),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(onClick = onRequestPermission) {
                Text(stringResource(R.string.action_grant), fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.DiscoveryLoadingView(
    message: String,
    accent: Color
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = accent, modifier = Modifier.size(34.dp))
            Spacer(modifier = Modifier.height(10.dp))
            Text(text = message, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.DiscoveryErrorView(
    message: String,
    onRetry: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(48.dp))
            Spacer(modifier = Modifier.height(10.dp))
            Text(text = message, fontSize = 13.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface)
            Spacer(modifier = Modifier.height(12.dp))
            Button(onClick = onRetry) {
                Text(stringResource(R.string.action_retry))
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.DiscoveryEmptyView(
    icon: ImageVector,
    title: String,
    message: String,
    iconTint: Color
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(iconTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(30.dp))
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = message,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DiscoveryDeleteConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFEF4444))
                Spacer(modifier = Modifier.width(8.dp))
                Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        },
        text = { Text(message, fontSize = 13.sp) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

private fun categoryVisual(category: FileCategory): Pair<ImageVector, Color> {
    return when (category) {
        FileCategory.IMAGES -> Icons.Default.Image to Color(0xFF10B981)
        FileCategory.VIDEOS -> Icons.Default.Movie to Color(0xFF8B5CF6)
        FileCategory.AUDIO -> Icons.Default.MusicNote to Color(0xFFF59E0B)
        FileCategory.PDF -> Icons.Default.PictureAsPdf to Color(0xFFEF4444)
        FileCategory.DOCUMENTS -> Icons.Default.Description to Color(0xFF0284C7)
        FileCategory.ARCHIVES -> Icons.Default.FolderZip to Color(0xFFEC4899)
        FileCategory.DOWNLOADS -> Icons.Default.Download to Color(0xFF14B8A6)
        else -> Icons.Default.InsertDriveFile to Color(0xFF64748B)
    }
}

@Composable
private fun formatFileAge(modifiedMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
    if (modifiedMillis <= 0L) return stringResource(R.string.discovery_age_unknown)
    val diff = (nowMillis - modifiedMillis).coerceAtLeast(0L)
    val dayMs = 24L * 60L * 60L * 1000L
    val days = (diff / dayMs).toInt()
    return when {
        days <= 0 -> stringResource(R.string.tasks_date_today)
        days == 1 -> stringResource(R.string.discovery_age_one_day)
        days < 30 -> stringResource(R.string.discovery_age_days_ago, days)
        days < 365 -> stringResource(R.string.discovery_age_months_ago, days / 30)
        else -> stringResource(R.string.discovery_age_years_ago, days / 365)
    }
}

@Composable
private fun formatModifiedDate(modifiedMillis: Long): String {
    if (modifiedMillis <= 0L) return stringResource(R.string.discovery_unknown)
    val appPrefs = LocalAppPreferences.current
    val locale = LocaleHelper.toLocale(appPrefs.languageTag)
    val now = System.currentTimeMillis()
    val diff = now - modifiedMillis
    val oneDay = 24L * 60L * 60L * 1000L
    return when {
        diff in 0 until oneDay -> {
            val timePattern = if (appPrefs.is24HourTime) "HH:mm" else "h:mm a"
            val formattedTime = remember(modifiedMillis, timePattern, locale) {
                SimpleDateFormat(timePattern, locale).format(Date(modifiedMillis))
            }
            stringResource(R.string.time_today_at, formattedTime)
        }
        diff in oneDay until (2 * oneDay) -> stringResource(R.string.time_yesterday)
        else -> remember(modifiedMillis, locale) {
            SimpleDateFormat("MMM d, yyyy", locale).format(Date(modifiedMillis))
        }
    }
}
