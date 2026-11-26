package com.example.ui.screens.gallery

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.gallery.GalleryAlbum
import com.example.data.gallery.GalleryBottomSection
import com.example.data.gallery.GalleryDateGroup
import com.example.data.gallery.GalleryImage
import com.example.data.gallery.GalleryImageInfo
import com.example.data.gallery.GalleryLibraryStore
import com.example.data.gallery.GalleryPermissionState
import com.example.data.gallery.GalleryTopTab
import com.example.data.gallery.GalleryUiState
import com.example.ui.components.CategorySearchBar
import com.example.ui.components.EmptySearchResultsState
import java.io.File

/**
 * Minimalist dark-grey & red-accent Image Gallery integrated into LinkUp.
 * Strictly IMAGES ONLY (no video tabs, video lists, or video player controls).
 */
@Composable
fun GalleryScreen(
    state: GalleryUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onToggleFavorite: (GalleryImage) -> Unit,
    onShareImages: (List<GalleryImage>) -> Unit,
    onDeleteImages: (List<GalleryImage>) -> Unit,
    onResolveImageInfo: (GalleryImage) -> GalleryImageInfo,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    initialImagePath: String? = null,
    applySystemBarInsets: Boolean = false,
    useTransparentBackground: Boolean = false,
    modifier: Modifier = Modifier,
    onRenameImage: (GalleryImage, String) -> Unit = { _, _ -> },
    onMoveImage: (GalleryImage, String) -> Unit = { _, _ -> },
    onCopyImage: (GalleryImage, String) -> Unit = { _, _ -> },
    getQuickFolders: () -> List<File> = { emptyList() },
    listSubdirectories: suspend (String) -> List<File> = { emptyList() },
    onCreateFolder: suspend (String, String) -> File? = { _, _ -> null }
) {
    var searchQuery by remember { mutableStateOf("") }
    var bottomSection by remember { mutableStateOf(GalleryBottomSection.PHOTOS) }
    var topTab by remember { mutableStateOf(GalleryTopTab.PHOTOS) }
    var selectedAlbumId by remember { mutableStateOf<String?>(null) }

    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var showMultiDeleteConfirm by remember { mutableStateOf(false) }

    // Viewer overlay state stores ordered selectionKeys so live updates (like Favorite) reflect instantly
    var viewerImageKeys by remember { mutableStateOf<List<String>?>(null) }
    var viewerInitialIndex by remember { mutableIntStateOf(0) }

    // Auto-open specific image if launched directly for an image item
    var consumedInitialPath by remember(initialImagePath) { mutableStateOf(false) }
    if (!consumedInitialPath && !initialImagePath.isNullOrBlank() && state.allImages.isNotEmpty()) {
        val targetIdx = state.allImages.indexOfFirst {
            it.path == initialImagePath || it.selectionKey == GalleryImage.normalizeGalleryKey(initialImagePath)
        }
        consumedInitialPath = true
        if (targetIdx >= 0) {
            viewerImageKeys = state.allImages.map { it.selectionKey }
            viewerInitialIndex = targetIdx
        }
    }

    // Hoisted LazyGridStates preserve scroll position across tabs, album drill-down, and viewer open/close
    val photosGridState = rememberLazyGridState()
    val albumsGridState = rememberLazyGridState()
    val favoritesGridState = rememberLazyGridState()
    val albumDetailGridState = remember(selectedAlbumId) { LazyGridState() }

    val filteredAllImages = remember(state.allImages, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) state.allImages
        else state.allImages.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.bucketName.contains(q, ignoreCase = true)
        }
    }

    val baseDateGroups = remember(state.dateGroups, state.allImages) {
        if (state.dateGroups.isNotEmpty()) state.dateGroups
        else GalleryLibraryStore.groupImagesByDate(state.allImages)
    }

    val filteredDateGroups = remember(baseDateGroups, filteredAllImages, searchQuery) {
        if (searchQuery.isBlank()) baseDateGroups
        else GalleryLibraryStore.groupImagesByDate(filteredAllImages)
    }

    val filteredAlbums = remember(state.albums, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            state.albums
        } else {
            state.albums.mapNotNull { album ->
                val matchingImages = if (album.name.contains(q, ignoreCase = true)) {
                    album.images
                } else {
                    album.images.filter { it.name.contains(q, ignoreCase = true) }
                }
                if (matchingImages.isEmpty()) null else album.copy(images = matchingImages)
            }
        }
    }

    val filteredFavoriteImages = remember(state.favoriteImages, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) state.favoriteImages
        else state.favoriteImages.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.bucketName.contains(q, ignoreCase = true)
        }
    }

    val activeAlbum: GalleryAlbum? = remember(filteredAlbums, selectedAlbumId) {
        selectedAlbumId?.let { id -> filteredAlbums.firstOrNull { it.id == id } }
    }

    // Resolve the current visible flat image list for "Select All" and Multi-Select actions
    val currentVisibleImages: List<GalleryImage> = remember(
        bottomSection,
        topTab,
        activeAlbum,
        filteredAllImages,
        filteredFavoriteImages
    ) {
        when (bottomSection) {
            GalleryBottomSection.FAVORITES -> filteredFavoriteImages
            GalleryBottomSection.PHOTOS -> when {
                activeAlbum != null -> activeAlbum.images
                topTab == GalleryTopTab.PHOTOS -> filteredAllImages
                else -> emptyList()
            }
        }
    }

    val imagesByKey = remember(state.allImages) {
        state.allImages.associateBy { it.selectionKey }
    }

    val exitSelectionMode: () -> Unit = {
        isSelectionMode = false
        selectedKeys = emptySet()
    }

    val toggleImageSelection: (GalleryImage) -> Unit = { image ->
        val key = image.selectionKey
        selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key
        if (!isSelectionMode && selectedKeys.isNotEmpty()) {
            isSelectionMode = true
        }
    }

    val openImageInViewer: (GalleryImage, List<GalleryImage>) -> Unit = { image, contextList ->
        val idx = contextList.indexOfFirst { it.selectionKey == image.selectionKey }.coerceAtLeast(0)
        viewerImageKeys = contextList.map { it.selectionKey }
        viewerInitialIndex = idx
    }

    BackHandler(enabled = true) {
        when {
            viewerImageKeys != null -> viewerImageKeys = null
            isSelectionMode -> exitSelectionMode()
            selectedAlbumId != null -> selectedAlbumId = null
            bottomSection != GalleryBottomSection.PHOTOS -> bottomSection = GalleryBottomSection.PHOTOS
            else -> onBack()
        }
    }

    val screenBackground = if (useTransparentBackground) Color.Transparent else GalleryPalette.Background
    val barBackground = GalleryPalette.SurfaceDark.copy(
        alpha = if (useTransparentBackground) 0.86f else 1f
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(screenBackground)
            .testTag("gallery_screen")
    ) {
        Scaffold(
            containerColor = screenBackground,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(barBackground)
                        .then(if (applySystemBarInsets) Modifier.statusBarsPadding() else Modifier)
                ) {
                    if (isSelectionMode) {
                        val selectedCount = selectedKeys.count { key ->
                            currentVisibleImages.any { it.selectionKey == key } || imagesByKey.containsKey(key)
                        }
                        val allVisibleSelected = currentVisibleImages.isNotEmpty() &&
                            currentVisibleImages.all { it.selectionKey in selectedKeys }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .padding(horizontal = 6.dp)
                                .testTag("gallery_selection_bar"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = exitSelectionMode,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("gallery_selection_close")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Cancel selection",
                                    tint = GalleryPalette.TextPrimary
                                )
                            }

                            Text(
                                text = "$selectedCount selected",
                                color = GalleryPalette.TextPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )

                            IconButton(
                                onClick = {
                                    selectedKeys = if (allVisibleSelected) {
                                        emptySet()
                                    } else {
                                        currentVisibleImages.map { it.selectionKey }.toSet()
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("gallery_select_all_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SelectAll,
                                    contentDescription = if (allVisibleSelected) "Deselect all" else "Select all",
                                    tint = if (allVisibleSelected) GalleryPalette.RedAccent else GalleryPalette.TextPrimary
                                )
                            }

                            IconButton(
                                onClick = {
                                    val chosen = selectedKeys.mapNotNull { imagesByKey[it] }
                                    if (chosen.isNotEmpty()) {
                                        onShareImages(chosen)
                                    }
                                },
                                enabled = selectedCount > 0,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("gallery_multi_share_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = "Share selected",
                                    tint = if (selectedCount > 0) GalleryPalette.TextPrimary else GalleryPalette.TextMuted
                                )
                            }

                            IconButton(
                                onClick = { showMultiDeleteConfirm = true },
                                enabled = selectedCount > 0,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("gallery_multi_delete_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete selected",
                                    tint = if (selectedCount > 0) GalleryPalette.DeleteAccent else GalleryPalette.TextMuted
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    if (bottomSection == GalleryBottomSection.PHOTOS && activeAlbum != null) {
                                        selectedAlbumId = null
                                    } else {
                                        onBack()
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("gallery_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = GalleryPalette.TextPrimary
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                val headerTitle = when {
                                    activeAlbum != null -> activeAlbum.name
                                    else -> "Gallery"
                                }
                                Text(
                                    text = headerTitle,
                                    color = GalleryPalette.TextPrimary,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitle = when {
                                    bottomSection == GalleryBottomSection.FAVORITES ->
                                        "Favorites • ${state.favoriteImages.size} favorite" + if (state.favoriteImages.size == 1) "" else "s"
                                    activeAlbum != null ->
                                        "${activeAlbum.count} photo" + if (activeAlbum.count == 1) "" else "s"
                                    topTab == GalleryTopTab.ALBUMS ->
                                        "Albums • ${state.albums.size} album" + if (state.albums.size == 1) "" else "s"
                                    else ->
                                        "Photos • ${state.allImages.size} photo" + if (state.allImages.size == 1) "" else "s"
                                }
                                Text(
                                    text = subtitle,
                                    color = GalleryPalette.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            }

                            IconButton(
                                onClick = onRefresh,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("gallery_refresh_button")
                            ) {
                                if (state.isRefreshing) {
                                    CircularProgressIndicator(
                                        color = GalleryPalette.RedAccent,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Refresh gallery",
                                        tint = GalleryPalette.TextPrimary
                                    )
                                }
                            }

                            if (currentVisibleImages.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        isSelectionMode = true
                                        selectedKeys = emptySet()
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("gallery_select_mode_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Checklist,
                                        contentDescription = "Select photos",
                                        tint = GalleryPalette.TextPrimary
                                    )
                                }
                            }
                        }

                        // Primary top tabs: Photos | Albums
                        if (bottomSection == GalleryBottomSection.PHOTOS && activeAlbum == null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                            ) {
                                GalleryTopTab.values().forEach { tab ->
                                    val isSelected = topTab == tab
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                                            .clickable {
                                                topTab = tab
                                                if (isSelectionMode) exitSelectionMode()
                                            }
                                            .padding(top = 10.dp)
                                            .testTag("gallery_top_tab_${tab.name.lowercase()}")
                                    ) {
                                        Text(
                                            text = tab.label,
                                            color = if (isSelected) GalleryPalette.TextPrimary else GalleryPalette.TextSecondary,
                                            fontSize = 14.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(0.55f)
                                                .height(2.5.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(
                                                    if (isSelected) GalleryPalette.RedAccent else Color.Transparent
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = GalleryPalette.BorderSubtle, thickness = 0.8.dp)
                }
            },
            bottomBar = {
                if (!isSelectionMode) {
                    GalleryBottomBar(
                        selectedSection = bottomSection,
                        surfaceColor = barBackground,
                        applyNavigationBarInsets = applySystemBarInsets,
                        onSelectSection = { section ->
                            bottomSection = section
                            if (section == GalleryBottomSection.FAVORITES) {
                                selectedAlbumId = null
                            }
                        }
                    )
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(screenBackground)
            ) {
                if (state.permissionState == GalleryPermissionState.GRANTED_PARTIAL) {
                    Surface(
                        color = GalleryPalette.SurfaceDark,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Showing selected photos only",
                                color = GalleryPalette.TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onRequestPermissions,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Allow all",
                                    color = GalleryPalette.RedAccent,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                if (state.permissionState == GalleryPermissionState.DENIED && state.allImages.isEmpty()) {
                    GalleryPermissionDeniedView(
                        onGrantPermission = onRequestPermissions,
                        onOpenSettings = onOpenAppSettings
                    )
                } else {
                    if (!isSelectionMode) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            CategorySearchBar(
                                query = searchQuery,
                                onQueryChange = { searchQuery = it },
                                placeholder = "Search images...",
                                testTagPrefix = "gallery_search",
                                accentColor = GalleryPalette.RedAccent
                            )
                        }
                    }

                    AnimatedContent(
                        targetState = Triple(bottomSection, topTab, activeAlbum?.id),
                        transitionSpec = {
                            fadeIn(tween(170)) togetherWith fadeOut(tween(140))
                        },
                        label = "gallery_section_transition",
                        modifier = Modifier.fillMaxSize()
                    ) { (section, tab, albumId) ->
                        when (section) {
                            GalleryBottomSection.FAVORITES -> {
                                when {
                                    state.favoriteImages.isEmpty() -> {
                                        GalleryEmptyState(
                                            icon = Icons.Default.FavoriteBorder,
                                            title = "No Favorites Yet",
                                            subtitle = "Tap the heart button while viewing any photo to save it to Favorites.",
                                            modifier = Modifier.testTag("gallery_favorites_empty")
                                        )
                                    }
                                    filteredFavoriteImages.isEmpty() && searchQuery.isNotBlank() -> {
                                        EmptySearchResultsState(
                                            query = searchQuery.trim(),
                                            categoryLabel = "favorite images",
                                            accentColor = GalleryPalette.RedAccent,
                                            onClearSearch = { searchQuery = "" },
                                            testTag = "gallery_search_empty_state",
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    else -> {
                                        FlatImageThreeColumnGrid(
                                            images = filteredFavoriteImages,
                                            gridState = favoritesGridState,
                                            isSelectionMode = isSelectionMode,
                                            selectedKeys = selectedKeys,
                                            onImageClick = { img ->
                                                if (isSelectionMode) toggleImageSelection(img)
                                                else openImageInViewer(img, filteredFavoriteImages)
                                            },
                                            onImageLongClick = { img ->
                                                isSelectionMode = true
                                                toggleImageSelection(img)
                                            },
                                            modifier = Modifier.testTag("gallery_favorites_grid")
                                        )
                                    }
                                }
                            }

                            GalleryBottomSection.PHOTOS -> {
                                if (albumId != null) {
                                    val album = filteredAlbums.firstOrNull { it.id == albumId }
                                    when {
                                        (album == null || album.images.isEmpty()) && searchQuery.isNotBlank() -> {
                                            EmptySearchResultsState(
                                                query = searchQuery.trim(),
                                                categoryLabel = "images",
                                                accentColor = GalleryPalette.RedAccent,
                                                onClearSearch = { searchQuery = "" },
                                                testTag = "gallery_search_empty_state",
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        album == null || album.images.isEmpty() -> {
                                            GalleryEmptyState(
                                                icon = Icons.Default.FolderOpen,
                                                title = "Album Empty",
                                                subtitle = "No images remain in this folder.",
                                                actionLabel = "Back to Albums",
                                                onAction = { selectedAlbumId = null }
                                            )
                                        }
                                        else -> {
                                            val albumDateGroups = remember(album.images) {
                                                GalleryLibraryStore.groupImagesByDate(album.images)
                                            }
                                            DateGroupedThreeColumnGrid(
                                                dateGroups = albumDateGroups,
                                                gridState = albumDetailGridState,
                                                isSelectionMode = isSelectionMode,
                                                selectedKeys = selectedKeys,
                                                onImageClick = { img ->
                                                    if (isSelectionMode) toggleImageSelection(img)
                                                    else openImageInViewer(img, album.images)
                                                },
                                                onImageLongClick = { img ->
                                                    isSelectionMode = true
                                                    toggleImageSelection(img)
                                                },
                                                modifier = Modifier.testTag("gallery_album_detail_grid")
                                            )
                                        }
                                    }
                                } else if (tab == GalleryTopTab.ALBUMS) {
                                    when {
                                        state.albums.isEmpty() -> {
                                            GalleryEmptyState(
                                                icon = Icons.Default.FolderOpen,
                                                title = "No Albums Found",
                                                subtitle = "Image folders on your device will appear here automatically.",
                                                actionLabel = "Refresh",
                                                onAction = onRefresh,
                                                modifier = Modifier.testTag("gallery_albums_empty")
                                            )
                                        }
                                        filteredAlbums.isEmpty() && searchQuery.isNotBlank() -> {
                                            EmptySearchResultsState(
                                                query = searchQuery.trim(),
                                                categoryLabel = "albums",
                                                accentColor = GalleryPalette.RedAccent,
                                                onClearSearch = { searchQuery = "" },
                                                testTag = "gallery_search_empty_state",
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        else -> {
                                            LazyVerticalGrid(
                                                columns = GridCells.Fixed(2),
                                                state = albumsGridState,
                                                contentPadding = PaddingValues(12.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .testTag("gallery_albums_grid")
                                            ) {
                                                items(
                                                    items = filteredAlbums,
                                                    key = { it.id }
                                                ) { album ->
                                                    GalleryAlbumCard(
                                                        album = album,
                                                        onClick = { selectedAlbumId = album.id }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    when {
                                        baseDateGroups.isEmpty() -> {
                                            GalleryEmptyState(
                                                icon = Icons.Outlined.PhotoLibrary,
                                                title = "No Photos Found",
                                                subtitle = "Photos stored on your device will appear here once scanned.",
                                                actionLabel = "Refresh",
                                                onAction = onRefresh,
                                                modifier = Modifier.testTag("gallery_photos_empty")
                                            )
                                        }
                                        filteredDateGroups.isEmpty() && searchQuery.isNotBlank() -> {
                                            EmptySearchResultsState(
                                                query = searchQuery.trim(),
                                                categoryLabel = "images",
                                                accentColor = GalleryPalette.RedAccent,
                                                onClearSearch = { searchQuery = "" },
                                                testTag = "gallery_search_empty_state",
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        else -> {
                                            DateGroupedThreeColumnGrid(
                                                dateGroups = filteredDateGroups,
                                                gridState = photosGridState,
                                                isSelectionMode = isSelectionMode,
                                                selectedKeys = selectedKeys,
                                                onImageClick = { img ->
                                                    if (isSelectionMode) toggleImageSelection(img)
                                                    else openImageInViewer(img, filteredAllImages)
                                                },
                                                onImageLongClick = { img ->
                                                    isSelectionMode = true
                                                    toggleImageSelection(img)
                                                },
                                                modifier = Modifier.testTag("gallery_photos_grid")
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

        // Full-Screen Image Viewer Overlay (keeps grid mounted underneath so scroll position is never lost)
        AnimatedVisibility(
            visible = viewerImageKeys != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160))
        ) {
            val activeKeys = viewerImageKeys.orEmpty()
            val viewerImages = remember(activeKeys, imagesByKey) {
                activeKeys.mapNotNull { imagesByKey[it] }
            }
            if (viewerImages.isNotEmpty()) {
                GalleryViewerOverlay(
                    images = viewerImages,
                    initialIndex = viewerInitialIndex,
                    onClose = { viewerImageKeys = null },
                    onToggleFavorite = onToggleFavorite,
                    onShare = { img -> onShareImages(listOf(img)) },
                    onDelete = { img ->
                        val deletedKey = img.selectionKey
                        onDeleteImages(listOf(img))
                        val remainingKeys = activeKeys.filterNot { it == deletedKey }
                        if (remainingKeys.isEmpty()) {
                            viewerImageKeys = null
                        } else {
                            val removedIdx = activeKeys.indexOf(deletedKey)
                            if (removedIdx >= 0 && removedIdx < viewerInitialIndex) {
                                viewerInitialIndex = (viewerInitialIndex - 1).coerceAtLeast(0)
                            } else if (viewerInitialIndex >= remainingKeys.size) {
                                viewerInitialIndex = (remainingKeys.size - 1).coerceAtLeast(0)
                            }
                            viewerImageKeys = remainingKeys
                        }
                    },
                    onResolveInfo = onResolveImageInfo,
                    applySystemBarInsets = applySystemBarInsets,
                    onRename = { img, newName ->
                        onRenameImage(img, newName)
                        val newKey = GalleryImage.normalizeGalleryKey(
                            File(img.parentPath, newName).absolutePath
                        )
                        viewerImageKeys = activeKeys.map { k -> if (k == img.selectionKey) newKey else k }
                    },
                    onMove = { img, destPath ->
                        onMoveImage(img, destPath)
                        val newKey = GalleryImage.normalizeGalleryKey(
                            File(destPath, img.name).absolutePath
                        )
                        viewerImageKeys = activeKeys.map { k -> if (k == img.selectionKey) newKey else k }
                    },
                    onCopy = onCopyImage,
                    getQuickFolders = getQuickFolders,
                    listSubdirectories = listSubdirectories,
                    onCreateFolder = onCreateFolder
                )
            } else if (viewerImageKeys != null) {
                viewerImageKeys = null
            }
        }
    }

    if (showMultiDeleteConfirm) {
        val chosen = selectedKeys.mapNotNull { imagesByKey[it] }
        GalleryDeleteConfirmationDialog(
            count = chosen.size,
            singleFileName = chosen.singleOrNull()?.name,
            onConfirm = {
                showMultiDeleteConfirm = false
                if (chosen.isNotEmpty()) {
                    onDeleteImages(chosen)
                }
                exitSelectionMode()
            },
            onDismiss = { showMultiDeleteConfirm = false }
        )
    }
}

@Composable
private fun DateGroupedThreeColumnGrid(
    dateGroups: List<GalleryDateGroup>,
    gridState: LazyGridState,
    isSelectionMode: Boolean,
    selectedKeys: Set<String>,
    onImageClick: (GalleryImage) -> Unit,
    onImageLongClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = gridState,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier.fillMaxSize()
    ) {
        dateGroups.forEach { group ->
            item(
                key = "header_${group.key}",
                span = { GridItemSpan(3) }
            ) {
                GalleryDateSectionHeader(
                    title = group.title,
                    count = group.count,
                    modifier = Modifier.testTag("gallery_date_header_${group.key}")
                )
            }
            items(
                items = group.images,
                key = { "${group.key}_${it.selectionKey}" }
            ) { image ->
                GalleryImageThumbnail(
                    image = image,
                    isSelectionMode = isSelectionMode,
                    isSelected = image.selectionKey in selectedKeys,
                    onClick = { onImageClick(image) },
                    onLongClick = { onImageLongClick(image) }
                )
            }
        }
    }
}

@Composable
private fun FlatImageThreeColumnGrid(
    images: List<GalleryImage>,
    gridState: LazyGridState,
    isSelectionMode: Boolean,
    selectedKeys: Set<String>,
    onImageClick: (GalleryImage) -> Unit,
    onImageLongClick: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = gridState,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier.fillMaxSize()
    ) {
        items(
            items = images,
            key = { it.selectionKey }
        ) { image ->
            GalleryImageThumbnail(
                image = image,
                isSelectionMode = isSelectionMode,
                isSelected = image.selectionKey in selectedKeys,
                onClick = { onImageClick(image) },
                onLongClick = { onImageLongClick(image) }
            )
        }
    }
}

@Composable
private fun GalleryBottomBar(
    selectedSection: GalleryBottomSection,
    surfaceColor: Color,
    applyNavigationBarInsets: Boolean,
    onSelectSection: (GalleryBottomSection) -> Unit
) {
    Surface(
        color = surfaceColor,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("gallery_bottom_nav")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = GalleryPalette.BorderSubtle, thickness = 0.8.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (applyNavigationBarInsets) Modifier.navigationBarsPadding() else Modifier)
                    .height(58.dp)
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GalleryBottomNavItem(
                    label = GalleryBottomSection.PHOTOS.label,
                    icon = if (selectedSection == GalleryBottomSection.PHOTOS) {
                        Icons.Default.PhotoLibrary
                    } else {
                        Icons.Outlined.PhotoLibrary
                    },
                    selected = selectedSection == GalleryBottomSection.PHOTOS,
                    onClick = { onSelectSection(GalleryBottomSection.PHOTOS) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gallery_bottom_nav_photos")
                )

                GalleryBottomNavItem(
                    label = GalleryBottomSection.FAVORITES.label,
                    icon = if (selectedSection == GalleryBottomSection.FAVORITES) {
                        Icons.Default.Favorite
                    } else {
                        Icons.Default.FavoriteBorder
                    },
                    selected = selectedSection == GalleryBottomSection.FAVORITES,
                    onClick = { onSelectSection(GalleryBottomSection.FAVORITES) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gallery_bottom_nav_favorites")
                )
            }
        }
    }
}

@Composable
private fun GalleryBottomNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentColor = if (selected) GalleryPalette.RedAccent else GalleryPalette.TextSecondary
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = contentColor,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}
