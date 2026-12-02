package com.example.ui.screens.quickaccess

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.outlined.DeleteOutline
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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.FileCategory
import com.example.data.model.StorageDevice
import com.example.data.model.TrashFilter
import com.example.data.model.TrashItem
import com.example.data.model.TrashSortBy
import com.example.ui.components.getFileIcon
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.AppFormatting
import com.example.util.BiometricAuthHelper
import com.example.util.LocalAppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun TrashScreen(
    trashItems: List<TrashItem>,
    missingLocationItems: List<TrashItem> = emptyList(),
    accessibleRestoreFolders: List<File> = emptyList(),
    safeDefaultRestorePath: String = "",
    onRestoreItem: (TrashItem) -> Unit,
    onRestoreSelected: (List<TrashItem>) -> Unit,
    onPermanentDeleteItem: (TrashItem) -> Unit,
    onPermanentDeleteSelected: (List<TrashItem>) -> Unit,
    onEmptyTrash: () -> Unit,
    onRestoreMissingToFolder: (List<TrashItem>, File) -> Unit = { _, _ -> },
    onRestoreMissingToSafeDefault: (List<TrashItem>) -> Unit = {},
    onPickSystemRestoreFolder: () -> Unit = {},
    onDismissMissingLocation: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onBack: () -> Unit,
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val isSearchFiltering = externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL
    val appPrefs = LocalAppPreferences.current
    val primaryAccent = appPrefs.accentColor
    val bioCapabilities = remember(context) { BiometricAuthHelper.getHardwareCapabilities(context) }

    var selectedFilter by remember { mutableStateOf(TrashFilter.ALL) }
    var sortBy by remember { mutableStateOf(TrashSortBy.DATE_DELETED) }
    var sortAscending by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }

    var itemForDetails by remember { mutableStateOf<TrashItem?>(null) }
    var itemPendingPermanentDelete by remember { mutableStateOf<TrashItem?>(null) }
    var showBatchPermanentDeleteConfirm by remember { mutableStateOf(false) }
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }
    var biometricAuthFeedback by remember { mutableStateOf<String?>(null) }

    val authenticateTrashDeletion: (String, () -> Unit) -> Unit = { actionLabel, onAuthorized ->
        BiometricAuthHelper.authenticate(
            context = context,
            title = actionLabel,
            subtitle = "Confirm with Fingerprint or Face ID to permanently delete from Trash",
            negativeButtonText = "Cancel",
            onSuccess = {
                biometricAuthFeedback = null
                onAuthorized()
            },
            onError = { err ->
                biometricAuthFeedback = err
                onShowMessage(err)
            },
            onCancel = {
                val msg = "Fingerprint or Face ID authentication is required to permanently delete items from Trash."
                biometricAuthFeedback = msg
                onShowMessage(msg)
            }
        )
    }

    // Keep selected IDs synchronized with existing items
    val existingIdSet = remember(trashItems) { trashItems.map { it.id }.toSet() }
    val activeSelectedIds = remember(selectedIds, existingIdSet) {
        selectedIds.intersect(existingIdSet)
    }
    if (selectedIds != activeSelectedIds) {
        selectedIds = activeSelectedIds
    }
    if (isSelectionMode && trashItems.isEmpty()) {
        isSelectionMode = false
        selectedIds = emptySet()
    }

    val filteredSortedItems = remember(trashItems, selectedFilter, externalSearchQuery, externalTypeFilter, sortBy, sortAscending) {
        val filtered = trashItems.filter {
            it.matchesFilter(selectedFilter) &&
                UnifiedSearchMatcher.matchesTrashItem(it, externalSearchQuery, externalTypeFilter)
        }
        val comparator = Comparator<TrashItem> { a, b ->
            val cmp = when (sortBy) {
                TrashSortBy.NAME -> a.name.compareTo(b.name, ignoreCase = true)
                TrashSortBy.DATE_DELETED -> a.deletedAt.compareTo(b.deletedAt)
                TrashSortBy.FILE_SIZE -> a.sizeBytes.compareTo(b.sizeBytes)
                TrashSortBy.FILE_TYPE -> {
                    val typeCmp = a.fileTypeLabel.compareTo(b.fileTypeLabel, ignoreCase = true)
                    if (typeCmp != 0) typeCmp else a.name.compareTo(b.name, ignoreCase = true)
                }
            }
            if (sortAscending) cmp else -cmp
        }
        filtered.sortedWith(comparator)
    }

    val selectedItems = remember(filteredSortedItems, trashItems, activeSelectedIds) {
        trashItems.filter { activeSelectedIds.contains(it.id) }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(selectedFilter, externalSearchQuery, externalTypeFilter, sortBy, sortAscending) {
        listState.scrollToItem(0)
    }

    BackHandler(enabled = isSelectionMode) {
        isSelectionMode = false
        selectedIds = emptySet()
    }

    val subtitleText = if (trashItems.isEmpty()) {
        null
    } else {
        val totalBytes = StorageDevice.formatBytes(trashItems.sumOf { it.sizeBytes })
        "${trashItems.size} item(s) • $totalBytes"
    }

    ToolPageLayout(
        title = stringResource(R.string.trash_title),
        icon = Icons.Default.Delete,
        iconBg = Color(0xFF64748B),
        subtitle = subtitleText,
        onBack = {
            if (isSelectionMode) {
                isSelectionMode = false
                selectedIds = emptySet()
            } else {
                onBack()
            }
        },
        modifier = modifier.testTag("trash_screen"),
        actions = {
            if (trashItems.isNotEmpty()) {
                if (!isSelectionMode) {
                    IconButton(
                        onClick = { isSelectionMode = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("trash_enter_select_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckBox,
                            contentDescription = "Select items",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Box {
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("trash_sort_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sort,
                            contentDescription = "Sort deleted items",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        TrashSortBy.entries.forEach { option ->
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
                                        sortAscending = when (option) {
                                            TrashSortBy.NAME, TrashSortBy.FILE_TYPE -> true
                                            TrashSortBy.DATE_DELETED, TrashSortBy.FILE_SIZE -> false
                                        }
                                    }
                                    showSortMenu = false
                                },
                                modifier = Modifier.testTag("trash_sort_${option.name.lowercase()}")
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { showEmptyTrashConfirm = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("trash_empty_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = stringResource(R.string.trash_empty_action),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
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
                    .testTag("trash_filter_bar"),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(TrashFilter.entries) { filter ->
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
                        modifier = Modifier.testTag("trash_filter_${filter.name.lowercase()}")
                    )
                }
            }

            biometricAuthFeedback?.let { feedback ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("trash_biometric_error_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = feedback,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        if (bioCapabilities.hasAnyHardware && !bioCapabilities.isBiometricEnrolled) {
                            TextButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(BiometricAuthHelper.createBiometricEnrollIntent())
                                    }.onFailure {
                                        onShowMessage("Open Android Security Settings to enroll Fingerprint or Face ID.")
                                    }
                                }
                            ) {
                                Text("Enroll", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        IconButton(
                            onClick = { biometricAuthFeedback = null },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.action_cancel),
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Selection mode bar (with Select All, Cancel, Restore selected, Delete permanently)
            if (isSelectionMode) {
                TrashSelectionActionBar(
                    selectedCount = activeSelectedIds.size,
                    allSelected = filteredSortedItems.isNotEmpty() &&
                        filteredSortedItems.all { activeSelectedIds.contains(it.id) },
                    primaryAccent = primaryAccent,
                    onSelectAll = {
                        selectedIds = filteredSortedItems.map { it.id }.toSet()
                    },
                    onCancel = {
                        isSelectionMode = false
                        selectedIds = emptySet()
                    },
                    onRestoreSelected = {
                        if (selectedItems.isNotEmpty()) {
                            onRestoreSelected(selectedItems)
                            isSelectionMode = false
                            selectedIds = emptySet()
                        }
                    },
                    onDeleteSelectedPermanently = {
                        if (selectedItems.isNotEmpty()) {
                            showBatchPermanentDeleteConfirm = true
                        }
                    }
                )
            }

            // Main content underneath filter & selection bars
            when {
                trashItems.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 80.dp)
                            .testTag("trash_empty_state"),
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
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = stringResource(R.string.trash_empty_title),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                            Text(
                                text = stringResource(R.string.trash_empty_title),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.trash_empty_message),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                filteredSortedItems.isEmpty() && isSearchFiltering -> {
                    UnifiedSearchEmptyState(
                        query = externalSearchQuery,
                        onClearSearch = onClearExternalSearch,
                        testTag = "trash_search_empty_state",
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
                            .testTag("trash_filtered_empty_state"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = "No ${selectedFilter.label.lowercase()} in Trash",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Try selecting another filter to view deleted items.",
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
                            .testTag("trash_items_list"),
                        contentPadding = PaddingValues(bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredSortedItems, key = { it.id }) { item ->
                            val isSelected = activeSelectedIds.contains(item.id)
                            TrashItemRow(
                                item = item,
                                isDark = isDark,
                                primaryAccent = primaryAccent,
                                isSelectionMode = isSelectionMode,
                                isSelected = isSelected,
                                onToggleSelect = {
                                    isSelectionMode = true
                                    selectedIds = if (isSelected) {
                                        selectedIds - item.id
                                    } else {
                                        selectedIds + item.id
                                    }
                                },
                                onClick = {
                                    if (isSelectionMode) {
                                        selectedIds = if (isSelected) {
                                            selectedIds - item.id
                                        } else {
                                            selectedIds + item.id
                                        }
                                    } else {
                                        itemForDetails = item
                                    }
                                },
                                onRestore = { onRestoreItem(item) },
                                onDeletePermanently = { itemPendingPermanentDelete = item },
                                onDetails = { itemForDetails = item }
                            )
                        }
                    }
                }
            }
        }
    }

    // Single Item Details Dialog
    itemForDetails?.let { detailItem ->
        val deletedDateFormatted = AppFormatting.formatDateTime(
            detailItem.deletedAt,
            appPrefs.dateFormatPattern,
            appPrefs.is24HourTime,
            appPrefs.languageTag
        )
        AlertDialog(
            onDismissRequest = { itemForDetails = null },
            title = {
                Text(
                    text = "Deleted Item Details",
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("trash_details_dialog_title")
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    TrashDetailField(label = "Name", value = detailItem.name)
                    TrashDetailField(
                        label = "File type",
                        value = if (detailItem.isDirectory) {
                            detailItem.fileTypeLabel
                        } else {
                            "${detailItem.fileTypeLabel} (${detailItem.mimeType})"
                        }
                    )
                    TrashDetailField(
                        label = "File size",
                        value = "${detailItem.formattedSize} (${detailItem.sizeBytes} bytes)"
                    )
                    TrashDetailField(
                        label = "Original location",
                        value = detailItem.originalPath
                    )
                    TrashDetailField(
                        label = "Date deleted",
                        value = deletedDateFormatted
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = detailItem
                        itemForDetails = null
                        onRestoreItem(target)
                    }
                ) {
                    Text(
                        text = stringResource(R.string.trash_restore),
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

    // Single Item Permanent Delete Confirmation (requires Fingerprint or Face ID)
    itemPendingPermanentDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { itemPendingPermanentDelete = null },
            title = { Text("Delete Permanently?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "\"${target.name}\" (${target.formattedSize}) will be permanently deleted and cannot be recovered."
                    )
                    Text(
                        text = "Authentication with Fingerprint or Face ID is required.",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryAccent
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        itemPendingPermanentDelete = null
                        authenticateTrashDeletion("Delete \"${target.name}\"") {
                            onPermanentDeleteItem(target)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_permanent_delete_button")
                ) {
                    Text(stringResource(R.string.trash_delete_permanently), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { itemPendingPermanentDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Batch Permanent Delete Confirmation (requires Fingerprint or Face ID)
    if (showBatchPermanentDeleteConfirm && selectedItems.isNotEmpty()) {
        val selectedBytes = StorageDevice.formatBytes(selectedItems.sumOf { it.sizeBytes })
        AlertDialog(
            onDismissRequest = { showBatchPermanentDeleteConfirm = false },
            title = { Text("Delete Selected Permanently?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${selectedItems.size} selected item(s) ($selectedBytes) will be permanently deleted. This action cannot be undone."
                    )
                    Text(
                        text = "Authentication with Fingerprint or Face ID is required.",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryAccent
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toDelete = selectedItems.toList()
                        showBatchPermanentDeleteConfirm = false
                        authenticateTrashDeletion("Delete ${toDelete.size} Item(s) Permanently") {
                            isSelectionMode = false
                            selectedIds = emptySet()
                            onPermanentDeleteSelected(toDelete)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_batch_permanent_delete_button")
                ) {
                    Text(stringResource(R.string.trash_delete_permanently), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchPermanentDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Empty Trash Confirmation (requires Fingerprint or Face ID)
    if (showEmptyTrashConfirm && trashItems.isNotEmpty()) {
        val totalBytes = StorageDevice.formatBytes(trashItems.sumOf { it.sizeBytes })
        AlertDialog(
            onDismissRequest = { showEmptyTrashConfirm = false },
            title = { Text("Empty Trash?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "All ${trashItems.size} item(s) in Trash ($totalBytes) will be permanently deleted. This cannot be undone."
                    )
                    Text(
                        text = "Authentication with Fingerprint or Face ID is required.",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryAccent
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEmptyTrashConfirm = false
                        authenticateTrashDeletion("Empty Trash") {
                            isSelectionMode = false
                            selectedIds = emptySet()
                            onEmptyTrash()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_empty_trash_button")
                ) {
                    Text(stringResource(R.string.trash_empty_action), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Missing Original Location Dialog (choose another folder or safe default location)
    if (missingLocationItems.isNotEmpty()) {
        TrashMissingLocationDialog(
            missingLocationItems = missingLocationItems,
            accessibleRestoreFolders = accessibleRestoreFolders,
            safeDefaultRestorePath = safeDefaultRestorePath,
            primaryAccent = primaryAccent,
            onRestoreMissingToFolder = onRestoreMissingToFolder,
            onRestoreMissingToSafeDefault = onRestoreMissingToSafeDefault,
            onPickSystemRestoreFolder = onPickSystemRestoreFolder,
            onDismiss = onDismissMissingLocation
        )
    }
}

@Composable
fun TrashMissingLocationDialog(
    missingLocationItems: List<TrashItem>,
    accessibleRestoreFolders: List<File>,
    safeDefaultRestorePath: String,
    primaryAccent: Color,
    onRestoreMissingToFolder: (List<TrashItem>, File) -> Unit,
    onRestoreMissingToSafeDefault: (List<TrashItem>) -> Unit,
    onPickSystemRestoreFolder: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstMissing = missingLocationItems.firstOrNull() ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Original Location Unavailable",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                val itemLabel = if (missingLocationItems.size == 1) {
                    "\"${firstMissing.name}\""
                } else {
                    "${missingLocationItems.size} items"
                }
                Text(
                    text = "The original folder for $itemLabel no longer exists or is not writable:\n${firstMissing.originalParentPath}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Choose another destination folder or restore to the safe default location:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )

                if (accessibleRestoreFolders.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        accessibleRestoreFolders.forEach { folder ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onRestoreMissingToFolder(missingLocationItems, folder)
                                    }
                                    .testTag("restore_folder_option_${folder.name}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FolderOpen,
                                        contentDescription = null,
                                        tint = primaryAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = folder.name,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = folder.absolutePath,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onPickSystemRestoreFolder,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("pick_system_restore_folder_button")
                ) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose Custom Folder", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                if (safeDefaultRestorePath.isNotBlank()) {
                    Text(
                        text = "Safe default: $safeDefaultRestorePath",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onRestoreMissingToSafeDefault(missingLocationItems) },
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                modifier = Modifier.testTag("restore_safe_default_button")
            ) {
                Text("Restore to Safe Default", fontWeight = FontWeight.Bold, fontSize = 12.sp)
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
private fun TrashSelectionActionBar(
    selectedCount: Int,
    allSelected: Boolean,
    primaryAccent: Color,
    onSelectAll: () -> Unit,
    onCancel: () -> Unit,
    onRestoreSelected: () -> Unit,
    onDeleteSelectedPermanently: () -> Unit
) {
    Surface(
        color = primaryAccent.copy(alpha = 0.14f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, primaryAccent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .testTag("trash_selection_bar")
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
                            .testTag("trash_cancel_selection_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.action_cancel),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = "$selectedCount selected",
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
                            .testTag("trash_select_all_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.SelectAll,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.trash_select_all),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("trash_selection_cancel_text_button")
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onRestoreSelected,
                        colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("trash_restore_selected_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Restore,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.trash_restore_selected),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Button(
                        onClick = onDeleteSelectedPermanently,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("trash_delete_selected_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteForever,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.trash_delete_selected),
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrashItemRow(
    item: TrashItem,
    isDark: Boolean,
    primaryAccent: Color,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onClick: () -> Unit,
    onRestore: () -> Unit,
    onDeletePermanently: () -> Unit,
    onDetails: () -> Unit
) {
    val appPrefs = LocalAppPreferences.current
    val (icon, iconColor) = getFileIcon(item.toFileItem())
    val deletedTimeStr = AppFormatting.formatDateTime(
        item.deletedAt,
        appPrefs.dateFormatPattern,
        appPrefs.is24HourTime,
        appPrefs.languageTag
    )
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
            .testTag("trash_item_${item.name}")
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
                    onCheckedChange = { onToggleSelect() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = primaryAccent,
                        uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("trash_checkbox_${item.name}")
                )
            }

            // Thumbnail or File/Folder Icon
            TrashItemThumbnail(
                item = item,
                fallbackIcon = icon,
                fallbackColor = iconColor
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = item.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "${item.fileTypeLabel} • ${item.formattedSize}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "Original: ${item.originalParentPath.ifBlank { item.originalPath }}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "Deleted: $deletedTimeStr",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("trash_more_${item.name}")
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
                        text = { Text(stringResource(R.string.trash_restore), fontWeight = FontWeight.Medium) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Restore,
                                contentDescription = null,
                                tint = primaryAccent
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRestore()
                        },
                        modifier = Modifier.testTag("trash_menu_restore_${item.name}")
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.trash_delete_permanently),
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.error
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.DeleteForever,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDeletePermanently()
                        },
                        modifier = Modifier.testTag("trash_menu_delete_${item.name}")
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.trash_details), fontWeight = FontWeight.Medium) },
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
                        modifier = Modifier.testTag("trash_menu_details_${item.name}")
                    )
                }
            }
        }
    }
}

@Composable
private fun TrashItemThumbnail(
    item: TrashItem,
    fallbackIcon: androidx.compose.ui.graphics.vector.ImageVector,
    fallbackColor: Color
) {
    val stagedFile = remember(item.trashedPath) { File(item.trashedPath) }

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

        if (!item.isDirectory && item.category == FileCategory.IMAGES && stagedFile.exists()) {
            AsyncImage(
                model = stagedFile,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(10.dp))
            )
        } else if (!item.isDirectory && item.category == FileCategory.VIDEOS && stagedFile.exists()) {
            val videoThumb by produceState<Bitmap?>(initialValue = null, item.trashedPath) {
                value = withContext(Dispatchers.IO) {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(stagedFile.absolutePath)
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
private fun TrashDetailField(label: String, value: String) {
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
