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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items as lazyListItems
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
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.PhotoLibrary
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.gallery.GalleryAlbum
import com.example.data.gallery.GalleryDateGroup
import com.example.data.gallery.GalleryImage
import com.example.data.gallery.GalleryImageInfo
import com.example.data.gallery.GalleryLibraryStore
import com.example.data.gallery.GalleryPermissionState
import com.example.data.gallery.GalleryTopTab
import com.example.data.gallery.GalleryUiState
import com.example.ui.components.BrowseViewMode
import com.example.ui.components.BrowseViewModePage
import com.example.ui.components.ViewModeSwitchButton
import com.example.ui.components.rememberBrowseViewMode
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.util.LocalDevicePerformanceProfile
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
    onCreateFolder: suspend (String, String) -> File? = { _, _ -> null },
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    onOpenWithImage: (GalleryImage) -> Unit = {}
) {
    var showFavoritesPage by remember { mutableStateOf(false) }
    var topTab by remember { mutableStateOf(GalleryTopTab.PHOTOS) }
    var selectedAlbumId by remember { mutableStateOf<String?>(null) }

    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var showMultiDeleteConfirm by remember { mutableStateOf(false) }
    val (galleryViewMode, setGalleryViewMode) = rememberBrowseViewMode(BrowseViewModePage.IMAGES)

    // Viewer overlay state stores ordered selectionKeys so live updates (like Favorite) reflect instantly
    var viewerImageKeys by remember { mutableStateOf<List<String>?>(null) }
    var viewerInitialIndex by remember { mutableIntStateOf(0) }

    // Auto-open specific image if launched directly for an image item
    var consumedInitialPath by remember(initialImagePath) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(initialImagePath, state.allImages) {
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
    }

    // Hoisted LazyGridStates preserve scroll position across tabs, album drill-down, and viewer open/close
    val photosGridState = rememberLazyGridState()
    val albumsGridState = rememberLazyGridState()
    val favoritesGridState = rememberLazyGridState()
    val albumDetailGridState = remember(selectedAlbumId) { LazyGridState() }

    val filteredAllImages = remember(state.allImages, externalSearchQuery) {
        if (externalSearchQuery.isBlank()) state.allImages
        else state.allImages.filter {
            UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, it.name, it.bucketName)
        }
    }

    val baseDateGroups = remember(state.dateGroups, state.allImages) {
        if (state.dateGroups.isNotEmpty()) state.dateGroups
        else GalleryLibraryStore.groupImagesByDate(state.allImages)
    }

    val filteredDateGroups = remember(baseDateGroups, filteredAllImages, externalSearchQuery) {
        if (externalSearchQuery.isBlank()) baseDateGroups
        else GalleryLibraryStore.groupImagesByDate(filteredAllImages)
    }

    val filteredAlbums = remember(state.albums, externalSearchQuery) {
        if (externalSearchQuery.isBlank()) {
            state.albums
        } else {
            state.albums.mapNotNull { album ->
                val matchingImages = if (UnifiedSearchMatcher.matchesQuery(album.name, externalSearchQuery)) {
                    album.images
                } else {
                    album.images.filter { UnifiedSearchMatcher.matchesQuery(it.name, externalSearchQuery) }
                }
                if (matchingImages.isEmpty()) null else album.copy(images = matchingImages)
            }
        }
    }

    val filteredFavoriteImages = remember(state.favoriteImages, externalSearchQuery) {
        if (externalSearchQuery.isBlank()) state.favoriteImages
        else state.favoriteImages.filter {
            UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, it.name, it.bucketName)
        }
    }

    val activeAlbum: GalleryAlbum? = remember(filteredAlbums, selectedAlbumId) {
        selectedAlbumId?.let { id -> filteredAlbums.firstOrNull { it.id == id } }
    }

    // Resolve the current visible flat image list for "Select All" and Multi-Select actions
    val currentVisibleImages: List<GalleryImage> = remember(
        showFavoritesPage,
        topTab,
        activeAlbum,
        filteredAllImages,
        filteredFavoriteImages
    ) {
        when {
            showFavoritesPage -> filteredFavoriteImages
            activeAlbum != null -> activeAlbum.images
            topTab == GalleryTopTab.PHOTOS -> filteredAllImages
            else -> emptyList()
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
            showFavoritesPage -> showFavoritesPage = false
            selectedAlbumId != null -> selectedAlbumId = null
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
                                    contentDescription = stringResource(R.string.gallery_cancel_selection_desc),
                                    tint = GalleryPalette.TextPrimary
                                )
                            }

                            Text(
                                text = stringResource(R.string.gallery_selected_count_fmt, selectedCount),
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
                                    contentDescription = stringResource(
                                        if (allVisibleSelected) R.string.action_deselect_all else R.string.action_select_all
                                    ),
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
                                    contentDescription = stringResource(R.string.gallery_share_selected_desc),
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
                                    contentDescription = stringResource(R.string.gallery_delete_selected_desc),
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
                                    when {
                                        showFavoritesPage -> showFavoritesPage = false
                                        activeAlbum != null -> selectedAlbumId = null
                                        else -> onBack()
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("gallery_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.action_back),
                                    tint = GalleryPalette.TextPrimary
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                val headerTitle = when {
                                    showFavoritesPage -> stringResource(R.string.gallery_tab_favorites)
                                    activeAlbum != null -> activeAlbum.name
                                    else -> stringResource(R.string.gallery_title)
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
                                    showFavoritesPage ->
                                        if (state.favoriteImages.size == 1) {
                                            stringResource(R.string.gallery_favorites_count_one)
                                        } else {
                                            stringResource(R.string.gallery_favorites_count_many, state.favoriteImages.size)
                                        }
                                    activeAlbum != null ->
                                        if (activeAlbum.count == 1) {
                                            stringResource(R.string.gallery_photos_count_one)
                                        } else {
                                            stringResource(R.string.gallery_photos_count_many, activeAlbum.count)
                                        }
                                    topTab == GalleryTopTab.ALBUMS ->
                                        if (state.albums.size == 1) {
                                            stringResource(R.string.gallery_albums_count_one)
                                        } else {
                                            stringResource(R.string.gallery_albums_count_many, state.albums.size)
                                        }
                                    else ->
                                        if (state.allImages.size == 1) {
                                            stringResource(R.string.gallery_photos_header_one)
                                        } else {
                                            stringResource(R.string.gallery_photos_header_many, state.allImages.size)
                                        }
                                }
                                Text(
                                    text = subtitle,
                                    color = GalleryPalette.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            }

                            if (!showFavoritesPage) {
                                IconButton(
                                    onClick = {
                                        showFavoritesPage = true
                                        selectedAlbumId = null
                                        if (isSelectionMode) exitSelectionMode()
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("gallery_favorites_button")
                                ) {
                                    val hasFavorites = state.favoriteImages.isNotEmpty()
                                    Icon(
                                        imageVector = if (hasFavorites) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        contentDescription = stringResource(R.string.gallery_tab_favorites),
                                        tint = if (hasFavorites) GalleryPalette.RedAccent else GalleryPalette.TextPrimary,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }

                            ViewModeSwitchButton(
                                currentMode = galleryViewMode,
                                onSelectMode = setGalleryViewMode,
                                tint = GalleryPalette.TextPrimary,
                                testTag = "gallery_view_mode_button"
                            )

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
                                        contentDescription = stringResource(R.string.gallery_select_photos_desc),
                                        tint = GalleryPalette.TextPrimary
                                    )
                                }
                            }
                        }

                        // Primary top tabs: Photos | Albums
                        if (!showFavoritesPage && activeAlbum == null) {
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
                                            text = stringResource(
                                                if (tab == GalleryTopTab.PHOTOS) R.string.gallery_tab_photos else R.string.gallery_tab_albums
                                            ),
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
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .then(if (applySystemBarInsets) Modifier.navigationBarsPadding() else Modifier)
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
                                text = stringResource(R.string.gallery_partial_access_banner),
                                color = GalleryPalette.TextSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onRequestPermissions,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.gallery_allow_all),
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
                    AnimatedContent(
                        targetState = Triple(showFavoritesPage, topTab, activeAlbum?.id),
                        transitionSpec = {
                            fadeIn(tween(170)) togetherWith fadeOut(tween(140))
                        },
                        label = "gallery_section_transition",
                        modifier = Modifier.fillMaxSize()
                    ) { (isFavorites, tab, albumId) ->
                        if (isFavorites) {
                            when {
                                state.favoriteImages.isEmpty() -> {
                                    GalleryEmptyState(
                                        icon = Icons.Default.FavoriteBorder,
                                        title = stringResource(R.string.gallery_empty_favorites_title),
                                        subtitle = stringResource(R.string.gallery_empty_favorites_sub),
                                        modifier = Modifier.testTag("gallery_favorites_empty")
                                    )
                                }
                                filteredFavoriteImages.isEmpty() && externalSearchQuery.isNotBlank() -> {
                                    UnifiedSearchEmptyState(
                                        query = externalSearchQuery,
                                        onClearSearch = onClearExternalSearch,
                                        testTag = "gallery_search_empty_state",
                                        accentColor = GalleryPalette.RedAccent,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                else -> {
                                    if (galleryViewMode == BrowseViewMode.LIST) {
                                        GalleryImageList(
                                            images = filteredFavoriteImages,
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
                                            onToggleFavorite = onToggleFavorite,
                                            modifier = Modifier.testTag("gallery_favorites_list")
                                        )
                                    } else {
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
                        } else if (albumId != null) {
                            val album = filteredAlbums.firstOrNull { it.id == albumId }
                            when {
                                (album == null || album.images.isEmpty()) && externalSearchQuery.isNotBlank() -> {
                                    UnifiedSearchEmptyState(
                                        query = externalSearchQuery,
                                        onClearSearch = onClearExternalSearch,
                                        testTag = "gallery_search_empty_state",
                                        accentColor = GalleryPalette.RedAccent,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                album == null || album.images.isEmpty() -> {
                                    GalleryEmptyState(
                                        icon = Icons.Default.FolderOpen,
                                        title = stringResource(R.string.gallery_empty_album_title),
                                        subtitle = stringResource(R.string.gallery_empty_album_sub),
                                        actionLabel = stringResource(R.string.gallery_back_to_albums),
                                        onAction = { selectedAlbumId = null }
                                    )
                                }
                                else -> {
                                    if (galleryViewMode == BrowseViewMode.LIST) {
                                        GalleryImageList(
                                            images = album.images,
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
                                            onToggleFavorite = onToggleFavorite,
                                            modifier = Modifier.testTag("gallery_album_detail_list")
                                        )
                                    } else {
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
                            }
                        } else if (tab == GalleryTopTab.ALBUMS) {
                            when {
                                state.albums.isEmpty() -> {
                                    GalleryEmptyState(
                                        icon = Icons.Default.FolderOpen,
                                        title = stringResource(R.string.gallery_empty_albums_title),
                                        subtitle = stringResource(R.string.gallery_empty_albums_sub),
                                        modifier = Modifier.testTag("gallery_albums_empty")
                                    )
                                }
                                filteredAlbums.isEmpty() && externalSearchQuery.isNotBlank() -> {
                                    UnifiedSearchEmptyState(
                                        query = externalSearchQuery,
                                        onClearSearch = onClearExternalSearch,
                                        testTag = "gallery_search_empty_state",
                                        accentColor = GalleryPalette.RedAccent,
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
                                        title = stringResource(R.string.gallery_empty_photos_title),
                                        subtitle = stringResource(R.string.gallery_empty_photos_sub),
                                        modifier = Modifier.testTag("gallery_photos_empty")
                                    )
                                }
                                filteredDateGroups.isEmpty() && externalSearchQuery.isNotBlank() -> {
                                    UnifiedSearchEmptyState(
                                        query = externalSearchQuery,
                                        onClearSearch = onClearExternalSearch,
                                        testTag = "gallery_search_empty_state",
                                        accentColor = GalleryPalette.RedAccent,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                else -> {
                                    if (galleryViewMode == BrowseViewMode.LIST) {
                                        GalleryImageList(
                                            images = filteredAllImages,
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
                                            onToggleFavorite = onToggleFavorite,
                                            modifier = Modifier.testTag("gallery_photos_list")
                                        )
                                    } else {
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
                                            isCompactPhotosMode = true,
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
                    onCreateFolder = onCreateFolder,
                    onOpenWith = onOpenWithImage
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

internal fun computeGalleryPhotosColumnCount(availableWidthDp: Dp): Int {
    return when {
        availableWidthDp >= 900.dp -> 6
        availableWidthDp >= 700.dp -> 5
        availableWidthDp >= 520.dp -> 4
        else -> 3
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
    modifier: Modifier = Modifier,
    isCompactPhotosMode: Boolean = false
) {
    val perfProfile = LocalDevicePerformanceProfile.current
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val columnCount = if (isCompactPhotosMode) {
            computeGalleryPhotosColumnCount(maxWidth)
        } else {
            3
        }
        val horizontalPadding = if (isCompactPhotosMode) 4.dp else 8.dp
        val verticalPadding = if (isCompactPhotosMode) 4.dp else 6.dp
        val gridSpacing = if (isCompactPhotosMode) 2.dp else 3.dp
        val cornerRadius = if (isCompactPhotosMode) 6.dp else 10.dp
        val thumbnailTargetPx = if (isCompactPhotosMode) {
            val tileWidthDp = ((maxWidth - (horizontalPadding * 2) - (gridSpacing * (columnCount - 1))) / columnCount)
                .coerceAtLeast(64.dp)
            with(density) { tileWidthDp.roundToPx() }.coerceIn(140, perfProfile.thumbnailTargetPx)
        } else {
            null
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(columnCount),
            state = gridState,
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = verticalPadding),
            horizontalArrangement = Arrangement.spacedBy(gridSpacing),
            verticalArrangement = Arrangement.spacedBy(gridSpacing),
            modifier = Modifier.fillMaxSize()
        ) {
            dateGroups.forEachIndexed { groupIndex, group ->
                item(
                    key = "header_${group.key}",
                    span = { GridItemSpan(columnCount) }
                ) {
                    GalleryDateSectionHeader(
                        title = group.title,
                        count = group.count,
                        compact = isCompactPhotosMode,
                        isFirstGroup = groupIndex == 0,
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
                        onLongClick = { onImageLongClick(image) },
                        cornerRadius = cornerRadius,
                        compactOverlay = isCompactPhotosMode,
                        targetSizePx = thumbnailTargetPx
                    )
                }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GalleryImageList(
    images: List<GalleryImage>,
    isSelectionMode: Boolean,
    selectedKeys: Set<String>,
    onImageClick: (GalleryImage) -> Unit,
    onImageLongClick: (GalleryImage) -> Unit,
    onToggleFavorite: (GalleryImage) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        lazyListItems(
            items = images,
            key = { it.selectionKey }
        ) { image ->
            val isSelected = image.selectionKey in selectedKeys
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isSelected) {
                    GalleryPalette.RedAccent.copy(alpha = 0.16f)
                } else {
                    GalleryPalette.SurfaceDark
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickable(
                        onClick = { onImageClick(image) },
                        onLongClick = { onImageLongClick(image) }
                    )
                    .testTag("gallery_list_item_${image.name}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.size(54.dp)) {
                        GalleryImageThumbnail(
                            image = image,
                            isSelectionMode = isSelectionMode,
                            isSelected = isSelected,
                            onClick = { onImageClick(image) },
                            onLongClick = { onImageLongClick(image) },
                            cornerRadius = 8.dp,
                            compactOverlay = true,
                            targetSizePx = 144
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = image.name,
                            color = GalleryPalette.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${image.bucketName} • ${image.formattedSize}",
                            color = GalleryPalette.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val extLabel = image.name.substringAfterLast('.', "IMAGE").uppercase()
                        Text(
                            text = if (image.width > 0 && image.height > 0) {
                                "$extLabel • ${image.width}×${image.height}"
                            } else {
                                extLabel
                            },
                            color = GalleryPalette.TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                    IconButton(
                        onClick = { onToggleFavorite(image) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (image.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = if (image.isFavorite) "Remove from favorites" else "Add to favorites",
                            tint = if (image.isFavorite) GalleryPalette.RedAccent else GalleryPalette.TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
