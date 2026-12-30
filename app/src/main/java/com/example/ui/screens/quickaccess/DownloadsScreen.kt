package com.example.ui.screens.quickaccess

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.ui.components.BrowseIconGridTile
import com.example.ui.components.BrowseViewMode
import com.example.ui.components.BrowseViewModePage
import com.example.ui.components.EmptySearchResultsState
import com.example.ui.components.FileDestinationMode
import com.example.ui.components.FileDestinationPickerDialog
import com.example.ui.components.FileDetailsDialog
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
import com.example.util.AppFormatting
import com.example.util.ImageIntentHelper
import com.example.util.LocalAppPreferences
import com.example.util.LocalDevicePerformanceProfile
import java.io.File
import java.util.Locale

internal enum class DownloadsFilter(val label: String, @param:StringRes val labelRes: Int) {
    ALL("All", R.string.search_filter_all),
    IMAGES("Images", R.string.search_filter_images),
    VIDEOS("Videos", R.string.search_filter_videos),
    MUSIC("Music", R.string.search_filter_music),
    DOCUMENTS("Documents", R.string.search_filter_documents),
    APK_APPLICATIONS("APK / Applications", R.string.downloads_filter_apk_apps),
    ARCHIVES("Archives", R.string.category_archives),
    OTHER("Other files", R.string.downloads_filter_other)
}

internal object DownloadsFileFilterHelper {
    private val IMAGE_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic", "heif", "raw", "dng", "ico", "tiff", "tif", "avif"
    )
    private val VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "mov", "avi", "webm", "3gp", "flv", "wmv", "m4v", "ts", "mpg", "mpeg"
    )
    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "wav", "flac", "aac", "ogg", "m4a", "opus", "wma", "mid", "midi", "amr", "aiff"
    )
    private val DOCUMENT_EXTENSIONS = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "rtf", "md", "markdown",
        "csv", "tsv", "json", "xml", "html", "htm", "odt", "ods", "odp", "epub", "log",
        "ini", "cfg", "conf", "yaml", "yml", "toml", "properties"
    )
    private val APK_APP_EXTENSIONS = setOf(
        "apk", "apks", "apkm", "xapk", "aab", "exe", "msi", "dmg", "deb", "rpm", "appimage", "bat", "sh"
    )
    private val ARCHIVE_EXTENSIONS = setOf(
        "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz", "zst", "iso", "cab", "lz", "lzma"
    )
    private val DOCUMENT_MIMES = setOf(
        "application/pdf",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/json",
        "application/xml",
        "application/rtf",
        "application/epub+zip"
    )
    private val ARCHIVE_MIMES = setOf(
        "application/zip",
        "application/x-rar-compressed",
        "application/vnd.rar",
        "application/x-7z-compressed",
        "application/x-tar",
        "application/gzip",
        "application/x-bzip2",
        "application/x-xz"
    )

    private fun normalizedExtension(item: FileItem): String {
        return item.extension.ifBlank { item.name.substringAfterLast('.', "") }
            .lowercase(Locale.ROOT)
    }

    private fun isImage(item: FileItem, ext: String, mime: String): Boolean =
        item.category == FileCategory.IMAGES || ext in IMAGE_EXTENSIONS || mime.startsWith("image/")

    private fun isVideo(item: FileItem, ext: String, mime: String): Boolean =
        item.category == FileCategory.VIDEOS || ext in VIDEO_EXTENSIONS || mime.startsWith("video/")

    private fun isMusic(item: FileItem, ext: String, mime: String): Boolean =
        item.category == FileCategory.AUDIO || ext in AUDIO_EXTENSIONS || mime.startsWith("audio/")

    private fun isDocument(item: FileItem, ext: String, mime: String): Boolean =
        item.category == FileCategory.DOCUMENTS ||
            item.category == FileCategory.PDF ||
            ext in DOCUMENT_EXTENSIONS ||
            mime.startsWith("text/") ||
            mime in DOCUMENT_MIMES

    private fun isApkOrApp(item: FileItem, ext: String, mime: String): Boolean =
        item.category == FileCategory.APK ||
            item.category == FileCategory.APPLICATIONS ||
            ext in APK_APP_EXTENSIONS ||
            mime == "application/vnd.android.package-archive"

    private fun isArchive(item: FileItem, ext: String, mime: String): Boolean =
        item.category == FileCategory.ARCHIVES ||
            ext in ARCHIVE_EXTENSIONS ||
            mime in ARCHIVE_MIMES

    fun matches(item: FileItem, filter: DownloadsFilter): Boolean {
        if (filter == DownloadsFilter.ALL) return true
        if (item.isDirectory) return false
        val ext = normalizedExtension(item)
        val mime = item.mimeType.lowercase(Locale.ROOT)
        return when (filter) {
            DownloadsFilter.ALL -> true
            DownloadsFilter.IMAGES -> isImage(item, ext, mime)
            DownloadsFilter.VIDEOS -> isVideo(item, ext, mime)
            DownloadsFilter.MUSIC -> isMusic(item, ext, mime)
            DownloadsFilter.DOCUMENTS -> isDocument(item, ext, mime)
            DownloadsFilter.APK_APPLICATIONS -> isApkOrApp(item, ext, mime)
            DownloadsFilter.ARCHIVES -> isArchive(item, ext, mime)
            DownloadsFilter.OTHER -> !isImage(item, ext, mime) &&
                !isVideo(item, ext, mime) &&
                !isMusic(item, ext, mime) &&
                !isDocument(item, ext, mime) &&
                !isApkOrApp(item, ext, mime) &&
                !isArchive(item, ext, mime)
        }
    }

    fun sortNewestFirst(items: List<FileItem>): List<FileItem> {
        return items.sortedWith(
            compareByDescending<FileItem> { it.isDirectory }
                .thenByDescending { it.modifiedTime }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )
    }

    fun formatItemLocation(item: FileItem, rootPath: String, rootLabel: String): String? {
        val parent = item.parentDirectory.ifBlank {
            item.path.substringBeforeLast('/', "")
        }.trimEnd('/')
        if (parent.isBlank()) return null

        val normalizedRoot = rootPath.trimEnd('/')
        if (normalizedRoot.isNotBlank()) {
            if (parent.equals(normalizedRoot, ignoreCase = true)) {
                return rootLabel
            }
            if (parent.startsWith("$normalizedRoot/", ignoreCase = true)) {
                val rel = parent.substring(normalizedRoot.length + 1).trim('/')
                return if (rel.isBlank()) rootLabel else "$rootLabel / $rel"
            }
        }

        val lowerParent = parent.lowercase(Locale.ROOT)
        val dlIdx = listOf("/download/", "/downloads/").firstNotNullOfOrNull { marker ->
            val idx = lowerParent.indexOf(marker)
            if (idx >= 0) idx to marker.length else null
        }
        if (dlIdx != null) {
            val tail = parent.substring(dlIdx.first + dlIdx.second).trim('/')
            return if (tail.isBlank()) rootLabel else "$rootLabel / $tail"
        }
        if (lowerParent.endsWith("/download") || lowerParent.endsWith("/downloads")) {
            return rootLabel
        }
        return parent.substringAfterLast('/').takeIf { it.isNotBlank() }
    }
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
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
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

    val context = LocalContext.current
    val currentFolderSubtitle = remember(rootPath, currentPath, appPrefs.languageTag) {
        if (!canNavigateUp) {
            null
        } else {
            val rel = currentPath.removePrefix(rootPath).trimStart('/')
            if (rel.isBlank()) null else context.getString(R.string.downloads_subtitle_rel, rel)
        }
    }

    BackHandler(enabled = canNavigateUp) {
        onNavigateUp()
    }

    val filteredItems = remember(items, selectedFilter, externalSearchQuery, externalTypeFilter) {
        val matching = items.filter { item ->
            DownloadsFileFilterHelper.matches(item, selectedFilter) &&
                UnifiedSearchMatcher.matchesFileItem(item, externalSearchQuery, externalTypeFilter)
        }
        DownloadsFileFilterHelper.sortNewestFirst(matching)
    }

    val (viewMode, setViewMode) = rememberBrowseViewMode(BrowseViewModePage.DOWNLOADS)

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    LaunchedEffect(selectedFilter, externalSearchQuery, externalTypeFilter, currentPath) {
        listState.scrollToItem(0)
        gridState.scrollToItem(0)
    }

    val rootLocationLabel = stringResource(R.string.downloads_location_root)

    ToolPageLayout(
        title = stringResource(R.string.downloads_title),
        icon = Icons.Default.Download,
        iconBg = Color(0xFF10B981),
        subtitle = currentFolderSubtitle,
        onBack = {
            if (canNavigateUp) onNavigateUp() else onBack()
        },
        pageTagKey = "Downloads",
        modifier = modifier.testTag("downloads_screen"),
        actions = {
            ViewModeSwitchButton(
                currentMode = viewMode,
                onSelectMode = setViewMode,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                testTag = "downloads_view_mode_button"
            )
            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("downloads_refresh_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.downloads_refresh_desc),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // A. Top Section – File Filters (pinned directly below header, non-scrolling)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("downloads_top_filter_section"),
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
                                contentDescription = stringResource(R.string.downloads_up_desc),
                                tint = primaryAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = currentFolderSubtitle ?: stringResource(R.string.downloads_title),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = stringResource(R.string.downloads_up_label),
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(DownloadsFilter.entries) { filter ->
                        val isSelected = selectedFilter == filter
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedFilter = filter },
                            label = {
                                Text(
                                    text = stringResource(filter.labelRes),
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = primaryAccent,
                                selectedLabelColor = Color.White,
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.7f else 0.85f),
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                                selectedBorderColor = primaryAccent
                            ),
                            modifier = Modifier.testTag("downloads_filter_${filter.name.lowercase(Locale.ROOT)}")
                        )
                    }
                }

                HorizontalDivider(
                    thickness = 0.8.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
                )
            }

            // B. Bottom Section – Independently Scrollable Downloaded Items
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 8.dp)
                    .testTag("downloads_items_section")
            ) {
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
                                        contentDescription = stringResource(R.string.downloads_perm_desc),
                                        tint = primaryAccent,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.files_access_required_title),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.downloads_perm_message),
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
                                    Text(stringResource(R.string.files_grant_storage_access), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    filteredItems.isEmpty() && isSearchFiltering -> {
                        EmptySearchResultsState(
                            query = externalSearchQuery.trim(),
                            categoryLabel = stringResource(R.string.downloads_title),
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
                                        contentDescription = stringResource(R.string.downloads_empty_desc),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                                Text(
                                    text = if (selectedFilter == DownloadsFilter.ALL) {
                                        stringResource(R.string.downloads_empty_title)
                                    } else {
                                        stringResource(R.string.downloads_filtered_empty_title, stringResource(selectedFilter.labelRes))
                                    },
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (canNavigateUp) {
                                        stringResource(R.string.downloads_subfolder_empty_msg)
                                    } else {
                                        stringResource(R.string.downloads_root_empty_msg)
                                    },
                                    fontSize = 13.sp,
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
                                    .testTag("downloads_items_grid"),
                                contentPadding = PaddingValues(top = 2.dp, bottom = 96.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                gridItems(filteredItems, key = { it.path }) { item ->
                                    val normalizedPath = remember(item.path) {
                                        runCatching { File(item.path).canonicalPath }.getOrDefault(item.path)
                                    }
                                    val isFavorite = favoritePaths.contains(normalizedPath) ||
                                        favoritePaths.contains(item.path)
                                    DownloadItemGridTile(
                                        item = item,
                                        primaryAccent = primaryAccent,
                                        isFavorite = isFavorite,
                                        onClick = {
                                            if (item.isDirectory) onNavigateToFolder(item.path)
                                            else onOpenItem(item)
                                        },
                                        onOpen = {
                                            if (item.isDirectory) onNavigateToFolder(item.path)
                                            else onOpenItem(item)
                                        },
                                        onShare = { onShareItem(item) },
                                        onRename = { itemForRename = item },
                                        onMove = { destinationTarget = item to FileDestinationMode.MOVE },
                                        onCopy = { destinationTarget = item to FileDestinationMode.COPY },
                                        onToggleFavorite = { onToggleFavorite(item) },
                                        onDelete = {
                                            if (confirmBeforeDelete) itemForDeleteConfirm = item
                                            else onDeleteItem(item)
                                        },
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
                                .testTag("downloads_items_list"),
                            contentPadding = PaddingValues(top = 2.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredItems, key = { it.path }) { item ->
                                val normalizedPath = remember(item.path) {
                                    runCatching { File(item.path).canonicalPath }.getOrDefault(item.path)
                                }
                                val isFavorite = favoritePaths.contains(normalizedPath) ||
                                    favoritePaths.contains(item.path)
                                val locationLabel = remember(item.path, item.parentDirectory, rootPath, rootLocationLabel) {
                                    DownloadsFileFilterHelper.formatItemLocation(item, rootPath, rootLocationLabel)
                                }
                                DownloadItemRow(
                                    item = item,
                                    locationLabel = locationLabel,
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
    }

    itemForRename?.let { target ->
        FileRenameDialog(
            file = target,
            primaryAccent = primaryAccent,
            titleText = stringResource(R.string.downloads_rename_item_title),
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
    locationLabel: String?,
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
    val context = LocalContext.current
    val appPrefs = LocalAppPreferences.current
    val perfProfile = LocalDevicePerformanceProfile.current
    val (icon, iconColor) = remember(item.path, item.isDirectory, item.extension) {
        if (item.isDirectory) Icons.Default.Folder to Color(0xFFF59E0B)
        else getFileIcon(item)
    }
    val isImageFile = remember(item.path, item.isDirectory, item.extension, item.mimeType) {
        !item.isDirectory && ImageIntentHelper.isImageFileItem(item)
    }
    val thumbnailData = remember(item.path, item.contentUriString) {
        item.contentUriString?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
            ?: File(item.path).takeIf { it.exists() }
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
                if (isImageFile && thumbnailData != null) {
                    SubcomposeAsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(thumbnailData)
                            .crossfade(perfProfile.enableCrossfade)
                            .size(128)
                            .allowRgb565(perfProfile.preferRgb565)
                            .build(),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp))
                            .testTag("download_thumb_${item.name}"),
                        loading = {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = item.extension,
                                    tint = iconColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        },
                        error = {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = item.extension,
                                    tint = iconColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = if (item.isDirectory) stringResource(R.string.files_folder_badge) else item.extension,
                        tint = iconColor,
                        modifier = Modifier.size(22.dp)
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
                            contentDescription = stringResource(R.string.documents_favorite_desc),
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Text(
                    text = if (item.isDirectory) {
                        stringResource(R.string.downloads_folder_date_fmt, dateLabel)
                    } else {
                        "${item.formattedSize} • $dateLabel"
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!locationLabel.isNullOrBlank()) {
                    Text(
                        text = locationLabel,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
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
                        .testTag("download_more_${item.name}")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.downloads_more_options_desc, item.name),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                DownloadItemDropdownMenu(
                    item = item,
                    expanded = menuExpanded,
                    onDismiss = { menuExpanded = false },
                    isImageFile = isImageFile,
                    isFavorite = isFavorite,
                    primaryAccent = primaryAccent,
                    onOpen = onOpen,
                    onOpenWith = onOpenWith,
                    onShare = onShare,
                    onRename = onRename,
                    onMove = onMove,
                    onCopy = onCopy,
                    onToggleFavorite = onToggleFavorite,
                    onDelete = onDelete,
                    onDetails = onDetails
                )
            }
        }
    }
}

@Composable
private fun DownloadItemGridTile(
    item: FileItem,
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
    val (icon, iconColor) = remember(item.path, item.isDirectory, item.extension) {
        if (item.isDirectory) Icons.Default.Folder to Color(0xFFF59E0B)
        else getFileIcon(item)
    }
    val isImageFile = remember(item.path, item.isDirectory, item.extension, item.mimeType) {
        !item.isDirectory && ImageIntentHelper.isImageFileItem(item)
    }
    val isVideoFile = remember(item.path, item.isDirectory, item.category, item.mimeType) {
        !item.isDirectory && (item.category == FileCategory.VIDEOS || item.mimeType.startsWith("video/"))
    }
    val thumbnailData = remember(item.path, item.contentUriString, isImageFile, isVideoFile) {
        if (!isImageFile && !isVideoFile) null
        else item.contentUriString?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
            ?: File(item.path).takeIf { it.exists() }
    }
    var menuExpanded by remember { mutableStateOf(false) }

    Box {
        BrowseIconGridTile(
            title = item.name,
            subtitle = if (item.isDirectory) stringResource(R.string.files_folder_badge) else item.formattedSize,
            icon = icon,
            iconTint = iconColor,
            isFolder = item.isDirectory,
            isVideo = isVideoFile,
            thumbnailModel = thumbnailData,
            accentColor = primaryAccent,
            testTag = "download_item_${item.name}",
            moreButtonTestTag = "download_more_${item.name}",
            onClick = onClick,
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
        DownloadItemDropdownMenu(
            item = item,
            expanded = menuExpanded,
            onDismiss = { menuExpanded = false },
            isImageFile = isImageFile,
            isFavorite = isFavorite,
            primaryAccent = primaryAccent,
            onOpen = onOpen,
            onOpenWith = onOpenWith,
            onShare = onShare,
            onRename = onRename,
            onMove = onMove,
            onCopy = onCopy,
            onToggleFavorite = onToggleFavorite,
            onDelete = onDelete,
            onDetails = onDetails
        )
    }
}

@Composable
private fun DownloadItemDropdownMenu(
    item: FileItem,
    expanded: Boolean,
    onDismiss: () -> Unit,
    isImageFile: Boolean,
    isFavorite: Boolean,
    primaryAccent: Color,
    onOpen: () -> Unit,
    onOpenWith: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onToggleFavorite: () -> Unit,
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
            modifier = Modifier.testTag("download_menu_open_${item.name}")
        )
        if (isImageFile) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_open_with), fontWeight = FontWeight.Medium) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        tint = primaryAccent
                    )
                },
                onClick = { onDismiss(); onOpenWith() },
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
                onClick = { onDismiss(); onShare() },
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
            onClick = { onDismiss(); onRename() },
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
            onClick = { onDismiss(); onMove() },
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
            onClick = { onDismiss(); onCopy() },
            modifier = Modifier.testTag("download_menu_copy_${item.name}")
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
            onClick = { onDismiss(); onDelete() },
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
            onClick = { onDismiss(); onDetails() },
            modifier = Modifier.testTag("download_menu_details_${item.name}")
        )
    }
}
