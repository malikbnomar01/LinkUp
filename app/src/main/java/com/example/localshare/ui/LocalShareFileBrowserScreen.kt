package com.example.localshare.ui

import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.local.InstalledAppsRepository
import com.example.localshare.engine.LocalShareFileBrowser
import com.example.localshare.model.LocalBrowserCategory
import com.example.localshare.model.LocalBrowserItem
import com.example.localshare.model.LocalBrowserSort
import com.example.localshare.model.LocalSelectedFile
import com.example.localshare.model.LocalShareFormatters
import com.example.util.StoragePermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalShareFileBrowserScreen(
    category: LocalBrowserCategory,
    items: List<LocalBrowserItem>,
    selectedFiles: List<LocalSelectedFile>,
    searchQuery: String,
    sortOrder: LocalBrowserSort,
    currentFolderPath: String?,
    isLoading: Boolean,
    accent: Color,
    onAccent: Color,
    onSelectCategory: (LocalBrowserCategory) -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (LocalBrowserSort) -> Unit,
    onOpenFolder: (String) -> Unit,
    onNavigateFolderUp: () -> Unit,
    onToggleItem: (LocalBrowserItem) -> Unit,
    onRemoveSelected: (String) -> Unit,
    onClearSelection: () -> Unit,
    onRefreshBrowser: () -> Unit,
    onContinue: () -> Unit,
    categories: List<LocalBrowserCategory> = LocalBrowserCategory.SHARE_SELECTION_TABS,
    errorMessage: String? = null,
    isRefreshing: Boolean = false,
    noticeMessage: String? = null,
    onConsumeNotice: () -> Unit = {},
    onSafDocumentsPicked: ((List<Uri>) -> Unit)? = null,
    onSafFolderPicked: ((Uri) -> Unit)? = null,
    onPermissionsChanged: (() -> Unit)? = null,
    continueLabel: String = "Send",
    viewModePageKey: String = com.example.ui.components.BrowseViewModePage.LINKUP_SHARE,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showReviewSheet by remember { mutableStateOf(false) }
    val (shareViewMode, setShareViewMode) = com.example.ui.components.rememberBrowseViewMode(viewModePageKey)

    fun readAccessState(): Pair<Boolean, Boolean> {
        val allFiles = StoragePermissionHelper.hasAllFilesAccess()
        val anyMedia = allFiles ||
            StoragePermissionHelper.hasMediaPermissions(context) ||
            StoragePermissionHelper.hasStoragePermission(context)
        return anyMedia to allFiles
    }

    var hasMediaOrStorageAccess by remember { mutableStateOf(readAccessState().first) }
    var hasAllFilesAccess by remember { mutableStateOf(readAccessState().second) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val (anyMedia, allFiles) = readAccessState()
        hasMediaOrStorageAccess = anyMedia
        hasAllFilesAccess = allFiles
        if (onPermissionsChanged != null) onPermissionsChanged() else onRefreshBrowser()
    }

    val safDocumentsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (!uris.isNullOrEmpty()) {
            onSafDocumentsPicked?.invoke(uris)
        }
    }

    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            onSafFolderPicked?.invoke(treeUri)
        }
    }

    // Re-check permissions when returning from Android Settings (e.g., All Files Access toggle)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val (anyMedia, allFiles) = readAccessState()
                val upgraded = (anyMedia && !hasMediaOrStorageAccess) || (allFiles && !hasAllFilesAccess)
                hasMediaOrStorageAccess = anyMedia
                hasAllFilesAccess = allFiles
                if (upgraded) {
                    if (onPermissionsChanged != null) onPermissionsChanged() else onRefreshBrowser()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val selectedKeys = remember(selectedFiles) {
        selectedFiles.map { it.dedupKey }.toSet()
    }
    val visibleItems = remember(items, searchQuery, sortOrder) {
        LocalShareFileBrowser.filterAndSort(items, searchQuery, sortOrder)
    }
    // Deduplicate total byte calculation with 64-bit Long precision
    val totalSelectedBytes = remember(selectedFiles) {
        selectedFiles.fold(0L) { acc, item -> acc + item.sizeBytes.coerceAtLeast(0L) }
    }
    val selectedFolderCount = remember(selectedFiles) {
        selectedFiles.count { it.isFolder }
    }
    val selectedFileCount = remember(selectedFiles) {
        selectedFiles.count { !it.isFolder }
    }
    val isAtVolumeRoot = category == LocalBrowserCategory.FOLDERS && currentFolderPath.isNullOrBlank()

    LaunchedEffect(Unit) {
        if (items.isEmpty() && !isLoading) {
            onRefreshBrowser()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("local_share_browser")
    ) {
        // 1. Category tabs row (Images, Videos, Music, Documents, Folders, Applications, All)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categories.forEach { cat ->
                val active = cat == category
                FilterChip(
                    selected = active,
                    onClick = { onSelectCategory(cat) },
                    label = {
                        Text(
                            text = cat.label,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = categoryIcon(cat),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = accent,
                        selectedLabelColor = onAccent,
                        selectedLeadingIconColor = onAccent
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("local_share_cat_${cat.name.lowercase()}")
                )
            }
        }

        // 2. Compact search + sort bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                singleLine = true,
                placeholder = { Text("Search ${category.label.lowercase()}", fontSize = 13.sp) },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("local_share_search_input")
            )

            IconButton(
                onClick = onRefreshBrowser,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("local_share_refresh_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh ${category.label}",
                    tint = accent
                )
            }

            Box {
                IconButton(
                    onClick = { sortMenuExpanded = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("local_share_sort_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Sort,
                        contentDescription = "Sort items",
                        tint = accent
                    )
                }
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false }
                ) {
                    LocalBrowserSort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option.label,
                                    fontWeight = if (option == sortOrder) FontWeight.Bold else FontWeight.Normal,
                                    color = if (option == sortOrder) accent else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = {
                                sortMenuExpanded = false
                                onSortChange(option)
                            }
                        )
                    }
                }
            }

            com.example.ui.components.ViewModeSwitchButton(
                currentMode = shareViewMode,
                onSelectMode = setShareViewMode,
                tint = accent,
                testTag = "local_share_view_mode_btn"
            )
        }

        // 3. Permission / SAF notice (shown when storage/all-files permission isn't granted yet for this category)
        val needsAllFilesForCategory = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            !hasAllFilesAccess &&
            (category == LocalBrowserCategory.DOCUMENTS || category == LocalBrowserCategory.FOLDERS)
        if ((!hasMediaOrStorageAccess && category != LocalBrowserCategory.APPLICATIONS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) ||
            needsAllFilesForCategory
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accent.copy(alpha = 0.12f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (needsAllFilesForCategory) {
                            "Allow All Files or use System Picker"
                        } else {
                            "Allow access to view all files & folders"
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (needsAllFilesForCategory &&
                        ((category == LocalBrowserCategory.DOCUMENTS && onSafDocumentsPicked != null) ||
                            (category == LocalBrowserCategory.FOLDERS && onSafFolderPicked != null))
                    ) {
                        TextButton(
                            onClick = {
                                if (category == LocalBrowserCategory.DOCUMENTS) {
                                    safDocumentsLauncher.launch(arrayOf("*/*"))
                                } else {
                                    safFolderLauncher.launch(null)
                                }
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("local_share_saf_picker_btn")
                        ) {
                            Text("Browse", fontWeight = FontWeight.SemiBold, color = accent, fontSize = 12.sp)
                        }
                    }
                    TextButton(
                        onClick = {
                            if (needsAllFilesForCategory) {
                                runCatching { context.startActivity(StoragePermissionHelper.createAllFilesAccessIntent(context)) }
                            } else {
                                val reqs = (StoragePermissionHelper.getRequiredMediaPermissions().toList() +
                                    StoragePermissionHelper.getRequiredAudioPermissions().toList() +
                                    StoragePermissionHelper.getRequiredVideoPermissions().toList()).distinct().toTypedArray()
                                if (reqs.isNotEmpty()) {
                                    permissionLauncher.launch(reqs)
                                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    runCatching { context.startActivity(StoragePermissionHelper.createAllFilesAccessIntent(context)) }
                                }
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("local_share_allow_storage_btn")
                    ) {
                        Text("Allow", fontWeight = FontWeight.Bold, color = accent, fontSize = 12.sp)
                    }
                }
            }
        }

        // Inline notice banner (e.g., restricted APK explanation or SAF import count)
        if (!noticeMessage.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 3.dp)
                    .testTag("local_share_notice_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = noticeMessage,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onConsumeNotice,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss notice",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // 4. Folder breadcrumb bar when inside a folder
        if (category == LocalBrowserCategory.FOLDERS && !currentFolderPath.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onNavigateFolderUp,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("local_share_folder_up_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Parent folder",
                        tint = accent
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = File(currentFolderPath).name.ifBlank { currentFolderPath },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = currentFolderPath,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Slim non-blocking progress bar during progressive loading or refresh
        if (isRefreshing || (isLoading && visibleItems.isNotEmpty())) {
            LinearProgressIndicator(
                color = accent,
                trackColor = accent.copy(alpha = 0.14f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .testTag("local_share_progress_bar")
            )
        }

        // 5. Real files & folders list / compact thumbnail grid
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when {
                isLoading && visibleItems.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            color = accent,
                            modifier = Modifier.testTag("local_share_loading_spinner")
                        )
                        Text(
                            text = "Scanning ${category.label.lowercase()}…",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                !errorMessage.isNullOrBlank() && visibleItems.isEmpty() -> {
                    val missingPerm = LocalShareFileBrowser.isMissingPermissionForCategory(context, category)
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = errorMessage,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (missingPerm) {
                                Button(
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                                            (category == LocalBrowserCategory.DOCUMENTS || category == LocalBrowserCategory.FOLDERS)
                                        ) {
                                            runCatching { context.startActivity(StoragePermissionHelper.createAllFilesAccessIntent(context)) }
                                        } else {
                                            val reqs = (StoragePermissionHelper.getRequiredMediaPermissions().toList() +
                                                StoragePermissionHelper.getRequiredAudioPermissions().toList() +
                                                StoragePermissionHelper.getRequiredVideoPermissions().toList()).distinct().toTypedArray()
                                            if (reqs.isNotEmpty()) permissionLauncher.launch(reqs)
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("local_share_grant_access_btn")
                                ) {
                                    Text("Grant Access", fontWeight = FontWeight.SemiBold)
                                }
                            }
                            OutlinedButton(
                                onClick = onRefreshBrowser,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("local_share_retry_btn")
                            ) {
                                Text("Retry", fontWeight = FontWeight.SemiBold, color = accent)
                            }
                        }
                        if ((category == LocalBrowserCategory.DOCUMENTS && onSafDocumentsPicked != null) ||
                            (category == LocalBrowserCategory.FOLDERS && onSafFolderPicked != null)
                        ) {
                            TextButton(
                                onClick = {
                                    if (category == LocalBrowserCategory.DOCUMENTS) {
                                        safDocumentsLauncher.launch(arrayOf("*/*"))
                                    } else {
                                        safFolderLauncher.launch(null)
                                    }
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("local_share_empty_saf_btn")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Browse via System Picker", color = accent, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }

                visibleItems.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = categoryIcon(category),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = if (searchQuery.isNotBlank()) "No matching items" else "No ${category.label.lowercase()} found",
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (searchQuery.isBlank()) {
                                OutlinedButton(
                                    onClick = onRefreshBrowser,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("local_share_empty_retry_btn")
                                ) {
                                    Text("Retry", fontWeight = FontWeight.SemiBold, color = accent)
                                }
                            }
                            if ((category == LocalBrowserCategory.DOCUMENTS && onSafDocumentsPicked != null) ||
                                (category == LocalBrowserCategory.FOLDERS && onSafFolderPicked != null)
                            ) {
                                Button(
                                    onClick = {
                                        if (category == LocalBrowserCategory.DOCUMENTS) {
                                            safDocumentsLauncher.launch(arrayOf("*/*"))
                                        } else {
                                            safFolderLauncher.launch(null)
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("local_share_empty_saf_btn")
                                ) {
                                    Text("System Picker", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                shareViewMode == com.example.ui.components.BrowseViewMode.ICON -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 108.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("local_share_icon_grid")
                    ) {
                        items(visibleItems, key = { it.key }) { item ->
                            if (item.category == LocalBrowserCategory.PICTURES) {
                                PictureGridTile(
                                    item = item,
                                    isSelected = item.key in selectedKeys,
                                    accent = accent,
                                    onAccent = onAccent,
                                    onClick = { onToggleItem(item) }
                                )
                            } else {
                                com.example.ui.components.BrowseIconGridTile(
                                    title = item.name,
                                    subtitle = if (item.isDirectory) {
                                        "${item.childCount} item(s)"
                                    } else {
                                        LocalShareFormatters.formatBytes(item.sizeBytes)
                                    },
                                    icon = categoryIcon(item.category),
                                    iconTint = accent,
                                    isFolder = item.isDirectory,
                                    isVideo = item.category == LocalBrowserCategory.VIDEOS,
                                    thumbnailModel = when (item.category) {
                                        LocalBrowserCategory.PICTURES,
                                        LocalBrowserCategory.VIDEOS -> item.uri ?: item.path
                                        else -> null
                                    },
                                    isSelected = item.key in selectedKeys,
                                    showSelectionIndicator = true,
                                    accentColor = accent,
                                    testTag = "local_share_grid_item_${item.key}",
                                    onClick = {
                                        if (item.isDirectory && isAtVolumeRoot) {
                                            onOpenFolder(item.path)
                                        } else {
                                            onToggleItem(item)
                                        }
                                    },
                                    onLongClick = if (item.isDirectory) {
                                        { onOpenFolder(item.path) }
                                    } else null
                                )
                            }
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(visibleItems, key = { it.key }) { item ->
                            val canSelectFolder = item.isDirectory && !isAtVolumeRoot
                            BrowserListRow(
                                item = item,
                                isSelected = item.key in selectedKeys,
                                showCheckbox = (!item.isDirectory && item.isSelectable) || canSelectFolder,
                                accent = accent,
                                onRowClick = {
                                    if (item.isDirectory) onOpenFolder(item.path)
                                    else onToggleItem(item)
                                },
                                onToggleSelect = {
                                    onToggleItem(item)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 6. Sticky bottom bar: selection summary (opens review sheet) + Continue button
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = selectedFiles.isNotEmpty()) { showReviewSheet = true }
                        .padding(vertical = 4.dp, horizontal = 4.dp)
                        .testTag("local_share_selection_summary"),
                    verticalArrangement = Arrangement.Center
                ) {
                    val summaryLabel = when {
                        selectedFiles.isEmpty() -> "0 selected"
                        selectedFolderCount > 0 && selectedFileCount > 0 ->
                            "$selectedFolderCount folder${if (selectedFolderCount == 1) "" else "s"}, $selectedFileCount file${if (selectedFileCount == 1) "" else "s"}"
                        selectedFolderCount > 0 ->
                            "$selectedFolderCount folder${if (selectedFolderCount == 1) "" else "s"} selected"
                        else -> "${selectedFiles.size} selected"
                    }
                    Text(
                        text = summaryLabel,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (selectedFiles.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else accent
                    )
                    if (selectedFiles.isNotEmpty()) {
                        Text(
                            text = "${LocalShareFormatters.formatBytes(totalSelectedBytes)} • Review",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = onContinue,
                    enabled = selectedFiles.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = onAccent
                    ),
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("local_share_continue_btn")
                ) {
                    Text(continueLabel, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showReviewSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showReviewSheet = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
                    .testTag("local_share_review_sheet"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Selected (${selectedFiles.size})",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(
                        onClick = {
                            onClearSelection()
                            showReviewSheet = false
                        },
                        modifier = Modifier.testTag("local_share_clear_all_btn")
                    ) {
                        Icon(
                            Icons.Default.DeleteSweep,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear All", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                    }
                }

                Text(
                    text = "Total: ${LocalShareFormatters.formatBytes(totalSelectedBytes)}",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(selectedFiles, key = { it.id }) { file ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (file.isFolder) Icons.Default.Folder else Icons.Default.Description,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitle = if (file.isFolder) {
                                    val countText = "${file.folderFileCount} file${if (file.folderFileCount == 1) "" else "s"}"
                                    val emptyText = if (file.folderEmptyCount > 0) " • ${file.folderEmptyCount} empty" else ""
                                    "Folder • $countText$emptyText • ${LocalShareFormatters.formatBytes(file.sizeBytes)}"
                                } else {
                                    LocalShareFormatters.formatBytes(file.sizeBytes)
                                }
                                Text(
                                    text = subtitle,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    onRemoveSelected(file.id)
                                    if (selectedFiles.size <= 1) showReviewSheet = false
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Remove ${file.name}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = { showReviewSheet = false },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Done", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun PictureGridTile(
    item: LocalBrowserItem,
    isSelected: Boolean,
    accent: Color,
    onAccent: Color,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val model: Any = remember(item) { item.uri ?: File(item.path) }
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(
                if (isSelected) Modifier.border(2.dp, accent, RoundedCornerShape(8.dp))
                else Modifier
            )
            .clickable(onClick = onClick)
            .testTag("local_share_item_${item.name}")
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(model)
                .size(220)
                .crossfade(false)
                .build(),
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(if (isSelected) accent else Color.Black.copy(alpha = 0.45f))
                .border(1.5.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (isSelected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Selected",
                    tint = onAccent,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun BrowserListRow(
    item: LocalBrowserItem,
    isSelected: Boolean,
    showCheckbox: Boolean,
    accent: Color,
    onRowClick: () -> Unit,
    onToggleSelect: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) accent.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (item.isSelectable || item.isDirectory) 1f else 0.68f)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onRowClick)
            .testTag("local_share_item_${item.name}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BrowserItemThumbnail(item = item, accent = accent)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val metaText = if (item.isDirectory) {
                    if (item.sizeBytes > 0L) {
                        "${item.subtitle} • ${LocalShareFormatters.formatBytes(item.sizeBytes)}"
                    } else {
                        item.subtitle
                    }
                } else if (!item.isSelectable) {
                    val sizeLabel = if (item.sizeBytes > 0L) LocalShareFormatters.formatBytes(item.sizeBytes) else ""
                    listOf(sizeLabel, item.subtitle.ifBlank { "APK not accessible" })
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                } else {
                    listOf(
                        LocalShareFormatters.formatBytes(item.sizeBytes),
                        item.subtitle
                    ).filter { it.isNotBlank() }.joinToString(" • ")
                }
                Text(
                    text = metaText,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (!item.isSelectable && !item.isDirectory) {
                        MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            if (showCheckbox) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    colors = CheckboxDefaults.colors(checkedColor = accent),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("local_share_check_${item.name}")
                )
            } else if (!item.isSelectable && !item.isDirectory) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = "Cannot share directly",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun BrowserItemThumbnail(item: LocalBrowserItem, accent: Color) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(10.dp)
    if (item.isDirectory) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(shape)
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Folder, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
        }
        return
    }
    when (item.category) {
        LocalBrowserCategory.PICTURES -> {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(item.uri ?: File(item.path))
                    .size(128)
                    .crossfade(false)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
        }

        LocalBrowserCategory.VIDEOS -> {
            val bitmap by produceState<Bitmap?>(initialValue = null, key1 = item.key) {
                value = withContext(Dispatchers.IO) { loadVideoThumb(context, item) }
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val bmp = bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Default.VideoFile, contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
                }
            }
        }

        LocalBrowserCategory.APPLICATIONS -> {
            if (item.packageName.isNotBlank()) {
                val repo = remember(context) { InstalledAppsRepository.getInstance(context) }
                val iconBitmap by produceState<ImageBitmap?>(
                    initialValue = repo.getCachedIcon(item.packageName),
                    key1 = item.packageName
                ) {
                    if (value == null) {
                        value = repo.loadAppIcon(item.packageName)
                    }
                }
                val bmp = iconBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = item.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(shape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(shape)
                            .background(accent.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Android, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(shape)
                        .background(accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Android, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
                }
            }
        }

        else -> {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(shape)
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = categoryIcon(item.category),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

private fun loadVideoThumb(context: android.content.Context, item: LocalBrowserItem): Bitmap? {
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            item.uri?.let { uri ->
                if (uri.scheme == "content") {
                    return@runCatching context.contentResolver.loadThumbnail(uri, Size(144, 144), null)
                }
            }
            val file = File(item.path)
            if (file.exists()) {
                ThumbnailUtils.createVideoThumbnail(file, Size(144, 144), null)
            } else null
        } else {
            @Suppress("DEPRECATION")
            ThumbnailUtils.createVideoThumbnail(item.path, MediaStore.Images.Thumbnails.MINI_KIND)
        }
    }.getOrNull()
}

private fun categoryIcon(category: LocalBrowserCategory): ImageVector = when (category) {
    LocalBrowserCategory.VIDEOS -> Icons.Default.VideoFile
    LocalBrowserCategory.MUSIC -> Icons.Default.AudioFile
    LocalBrowserCategory.PICTURES -> Icons.Default.Image
    LocalBrowserCategory.DOCUMENTS -> Icons.Default.Description
    LocalBrowserCategory.DOWNLOADS -> Icons.Default.Download
    LocalBrowserCategory.APPLICATIONS -> Icons.Default.Android
    LocalBrowserCategory.OTHER -> Icons.Default.Inventory2
    LocalBrowserCategory.FOLDERS -> Icons.Default.Folder
    LocalBrowserCategory.ALL -> Icons.Default.GridView
}
