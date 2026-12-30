package com.example.ui.screens.videos

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShortText
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.video.VideoCastDevice
import com.example.data.video.VideoCastState
import com.example.data.video.VideoCategory
import com.example.data.video.VideoItem
import com.example.data.video.VideoPlaybackState
import com.example.data.video.VideoUiState
import com.example.data.video.VideosSortBy
import com.example.data.video.formatVideoDuration
import com.example.ui.components.FileDestinationMode
import com.example.ui.components.FileDestinationPickerDialog
import com.example.ui.components.FileMoveToTrashConfirmDialog
import com.example.ui.components.FileRenameDialog
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.LocalAppPreferences
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideosHubScreen(
    libraryState: VideoUiState,
    playbackState: VideoPlaybackState,
    castState: VideoCastState,
    exoPlayerProvider: () -> ExoPlayer?,
    initialCategory: VideoCategory = VideoCategory.VIDEOS,
    onBack: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenVideo: (video: VideoItem, startFromBeginning: Boolean) -> Unit,
    onAssignCategory: (VideoItem, VideoCategory) -> Unit,
    onResetCategory: (VideoItem) -> Unit = {},
    onPlayShort: (VideoItem, List<VideoItem>) -> Unit,
    onPauseShortsWhenInactive: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleMute: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onPlayInBackground: () -> Unit,
    onStartCastDiscovery: () -> Unit,
    onStopCastDiscovery: () -> Unit,
    onRefreshCastDevices: () -> Unit,
    onSelectCastDevice: (VideoCastDevice) -> Unit,
    onToggleCastPlayPause: () -> Unit,
    onSeekCast: (Long) -> Unit,
    onDisconnectCast: () -> Unit,
    onShareVideo: (VideoItem) -> Unit,
    modifier: Modifier = Modifier,
    favoritePaths: Set<String> = emptySet(),
    confirmBeforeDelete: Boolean = true,
    showVideoHistory: Boolean = true,
    onToggleFavorite: (VideoItem) -> Unit = {},
    onRenameVideo: (VideoItem, String) -> Unit = { _, _ -> },
    onMoveVideo: (VideoItem, String) -> Unit = { _, _ -> },
    onCopyVideo: (VideoItem, String) -> Unit = { _, _ -> },
    onDeleteVideo: (VideoItem) -> Unit = {},
    getQuickFolders: () -> List<File> = { emptyList() },
    listSubdirectories: suspend (String) -> List<File> = { emptyList() },
    onCreateFolder: suspend (String, String) -> File? = { _, _ -> null },
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    onOpenAppSettings: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onRetry: () -> Unit = onRefresh,
    isVipActive: Boolean? = null,
    onOpenPremium: () -> Unit = {},
    onSeekShort: (Long) -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val resolvedIsVip = isVipActive ?: remember(context) {
        runCatching { com.example.data.local.VaultManager(context.applicationContext).isVipActive() }.getOrDefault(false)
    }
    var showBgVipPreview by remember { mutableStateOf(false) }
    var showCastVipPreview by remember { mutableStateOf(false) }

    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val accent = LocalAppPreferences.current.accentColor

    var selectedCategory by remember(initialCategory) { mutableStateOf(initialCategory) }
    var videosSortBy by remember { mutableStateOf(VideosSortBy.DATE_DESC) }
    val (videosViewMode, setVideosViewMode) = com.example.ui.components.rememberBrowseViewMode(
        com.example.ui.components.BrowseViewModePage.VIDEOS
    )
    val isVideosGridView = videosViewMode == com.example.ui.components.BrowseViewMode.ICON

    var pendingFilmResume by remember { mutableStateOf<VideoItem?>(null) }
    var detailsVideo by remember { mutableStateOf<VideoItem?>(null) }
    var pickerTargetCategory by remember { mutableStateOf<VideoCategory?>(null) }
    var showCastDialog by remember { mutableStateOf(false) }
    var renameVideo by remember { mutableStateOf<VideoItem?>(null) }
    var destinationTarget by remember { mutableStateOf<Pair<VideoItem, FileDestinationMode>?>(null) }
    var deleteConfirmVideo by remember { mutableStateOf<VideoItem?>(null) }
    var activeFullScreenShortIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(selectedCategory) {
        if (selectedCategory != VideoCategory.SHORTS) {
            activeFullScreenShortIndex = null
            onPauseShortsWhenInactive()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onPauseShortsWhenInactive()
        }
    }

    val filteredFilms = remember(libraryState.films, externalSearchQuery) {
        if (externalSearchQuery.isBlank()) libraryState.films
        else libraryState.films.filter {
            UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, it.title, it.name, it.folderName)
        }
    }

    val sortedRegularVideos = remember(libraryState.regularVideos, videosSortBy, externalSearchQuery) {
        val matching = if (externalSearchQuery.isBlank()) {
            libraryState.regularVideos
        } else {
            libraryState.regularVideos.filter {
                UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, it.title, it.name, it.folderName)
            }
        }
        when (videosSortBy) {
            VideosSortBy.DATE_DESC -> matching.sortedByDescending { it.modifiedTime }
            VideosSortBy.NAME_ASC -> matching.sortedBy { it.title.lowercase() }
            VideosSortBy.DURATION_DESC -> matching.sortedByDescending { it.durationMs }
            VideosSortBy.SIZE_DESC -> matching.sortedByDescending { it.sizeBytes }
        }
    }

    val filteredShorts = remember(libraryState.shorts, externalSearchQuery) {
        if (externalSearchQuery.isBlank()) libraryState.shorts
        else libraryState.shorts.filter {
            UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, it.title, it.name, it.folderName)
        }
    }

    val isVideoFavorite: (VideoItem) -> Boolean = { vid ->
        favoritePaths.contains(vid.normalizedPath) || favoritePaths.contains(vid.path)
    }

    val requestDeleteVideo: (VideoItem) -> Unit = { vid ->
        if (confirmBeforeDelete) {
            deleteConfirmVideo = vid
        } else {
            onDeleteVideo(vid)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        ToolPageLayout(
            title = stringResource(R.string.videos_title),
            subtitle = when {
                libraryState.isLoading && libraryState.allVideos.isEmpty() -> "Scanning device videos..."
                libraryState.errorMessage != null && libraryState.allVideos.isEmpty() -> "Unable to load videos"
                else -> "${libraryState.allVideos.size} videos on device"
            },
            icon = Icons.Default.VideoLibrary,
            iconBg = accent,
            onBack = onBack,
            modifier = Modifier
                .fillMaxSize()
                .testTag("videos_hub_screen")
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            if (libraryState.isLoading) {
                LinearProgressIndicator(
                    color = accent,
                    trackColor = accent.copy(alpha = 0.2f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .testTag("videos_loading_indicator")
                )
            }

            if (!libraryState.permissionState.hasPermission || libraryState.permissionState.hasPartialAccessOnly) {
                VideoPermissionCard(
                    message = libraryState.permissionState.statusMessage
                        ?: "Allow video storage access to load your device videos.",
                    isPartialAccess = libraryState.permissionState.hasPartialAccessOnly,
                    accent = accent,
                    isDark = isDark,
                    onRequestPermission = onRequestPermissions,
                    onOpenSettings = onOpenAppSettings
                )
            }

            // Strictly 3 categories: Films, Videos, Shorts using LinkUp's existing segmented pill UI
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenSurface else if (isDark) Color(0xFF0F1E36).copy(alpha = 0.85f)
                        else Color(0xFFE2EDF8).copy(alpha = 0.75f)
                    )
                    .border(
                        1.dp,
                        if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.6f)
                        else Color.White.copy(alpha = 0.85f),
                        RoundedCornerShape(14.dp)
                    )
                    .padding(4.dp)
                    .testTag("videos_category_tabs"),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VideoCategory.entries.forEach { category ->
                    val isSelected = selectedCategory == category
                    val count = when (category) {
                        VideoCategory.FILMS -> filteredFilms.size
                        VideoCategory.VIDEOS -> sortedRegularVideos.size
                        VideoCategory.SHORTS -> filteredShorts.size
                    }
                    val tabTag = when (category) {
                        VideoCategory.FILMS -> "videos_tab_films"
                        VideoCategory.VIDEOS -> "videos_tab_videos"
                        VideoCategory.SHORTS -> "videos_tab_shorts"
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) accent else Color.Transparent)
                            .clickable { selectedCategory = category }
                            .testTag(tabTag),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (count > 0) "${category.label} ($count)" else category.label,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (!libraryState.errorMessage.isNullOrBlank() && libraryState.allVideos.isNotEmpty()) {
                VideoErrorBanner(
                    message = libraryState.errorMessage,
                    accent = accent,
                    onRetry = onRetry
                )
            }

            PullToRefreshBox(
                isRefreshing = libraryState.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("videos_pull_to_refresh")
            ) {
                val activeError = libraryState.errorMessage
                if (!activeError.isNullOrBlank() && libraryState.allVideos.isEmpty() && !libraryState.isLoading) {
                    VideoErrorStateView(
                        message = activeError,
                        accent = accent,
                        onRetry = onRetry,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    when (selectedCategory) {
                        VideoCategory.FILMS -> if (libraryState.films.isNotEmpty() && filteredFilms.isEmpty() && externalSearchQuery.isNotBlank()) {
                            UnifiedSearchEmptyState(
                                query = externalSearchQuery,
                                onClearSearch = onClearExternalSearch,
                                testTag = "videos_search_empty_state",
                                accentColor = accent,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (libraryState.isLoading && filteredFilms.isEmpty()) {
                            VideoScanningStateView(accent = accent, modifier = Modifier.fillMaxSize())
                        } else {
                            FilmsSection(
                                films = filteredFilms,
                                hasAvailableToAdd = libraryState.allVideos.any { it.category != VideoCategory.FILMS },
                                hasPermission = libraryState.permissionState.hasPermission,
                                accent = accent,
                                isDark = isDark,
                                isFavorite = isVideoFavorite,
                                showVideoHistory = showVideoHistory,
                                onFilmTap = { film ->
                                    if (showVideoHistory && film.hasResumeProgress) {
                                        pendingFilmResume = film
                                    } else {
                                        onOpenVideo(film, false)
                                    }
                                },
                                onPlayContinue = { film -> onOpenVideo(film, false) },
                                onStartFromBeginning = { film -> onOpenVideo(film, true) },
                                onRemoveFromFilms = { film -> onAssignCategory(film, VideoCategory.VIDEOS) },
                                onMoveToShorts = { film -> onAssignCategory(film, VideoCategory.SHORTS) },
                                onResetToAuto = { film -> onResetCategory(film) },
                                onToggleFavorite = onToggleFavorite,
                                onRename = { renameVideo = it },
                                onMove = { destinationTarget = it to FileDestinationMode.MOVE },
                                onCopy = { destinationTarget = it to FileDestinationMode.COPY },
                                onDelete = requestDeleteVideo,
                                onShare = onShareVideo,
                                onShowDetails = { detailsVideo = it },
                                onAddFilmClick = { pickerTargetCategory = VideoCategory.FILMS },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        VideoCategory.VIDEOS -> if (libraryState.regularVideos.isNotEmpty() && sortedRegularVideos.isEmpty() && externalSearchQuery.isNotBlank()) {
                            UnifiedSearchEmptyState(
                                query = externalSearchQuery,
                                onClearSearch = onClearExternalSearch,
                                testTag = "videos_search_empty_state",
                                accentColor = accent,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (libraryState.isLoading && sortedRegularVideos.isEmpty()) {
                            VideoScanningStateView(accent = accent, modifier = Modifier.fillMaxSize())
                        } else {
                            RegularVideosSection(
                                videos = sortedRegularVideos,
                                hasPermission = libraryState.permissionState.hasPermission,
                                sortBy = videosSortBy,
                                isGridView = isVideosGridView,
                                accent = accent,
                                isDark = isDark,
                                isFavorite = isVideoFavorite,
                                onSortChange = { videosSortBy = it },
                                onToggleGrid = {
                                    setVideosViewMode(
                                        if (isVideosGridView) com.example.ui.components.BrowseViewMode.LIST
                                        else com.example.ui.components.BrowseViewMode.ICON
                                    )
                                },
                                onSelectViewMode = setVideosViewMode,
                                onPlayVideo = { vid -> onOpenVideo(vid, false) },
                                onAddToFilms = { vid -> onAssignCategory(vid, VideoCategory.FILMS) },
                                onMoveToShorts = { vid -> onAssignCategory(vid, VideoCategory.SHORTS) },
                                onResetToAuto = { vid -> onResetCategory(vid) },
                                onToggleFavorite = onToggleFavorite,
                                onRename = { renameVideo = it },
                                onMove = { destinationTarget = it to FileDestinationMode.MOVE },
                                onCopy = { destinationTarget = it to FileDestinationMode.COPY },
                                onDelete = requestDeleteVideo,
                                onShare = onShareVideo,
                                onShowDetails = { detailsVideo = it },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        VideoCategory.SHORTS -> if (libraryState.shorts.isNotEmpty() && filteredShorts.isEmpty() && externalSearchQuery.isNotBlank()) {
                            UnifiedSearchEmptyState(
                                query = externalSearchQuery,
                                onClearSearch = onClearExternalSearch,
                                testTag = "videos_search_empty_state",
                                accentColor = accent,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (libraryState.isLoading && filteredShorts.isEmpty()) {
                            VideoScanningStateView(accent = accent, modifier = Modifier.fillMaxSize())
                        } else {
                            ShortsFeedSection(
                                shorts = filteredShorts,
                                hasAvailableToAdd = libraryState.allVideos.any { it.category != VideoCategory.SHORTS },
                                hasPermission = libraryState.permissionState.hasPermission,
                                accent = accent,
                                onOpenShortAtIndex = { idx ->
                                    activeFullScreenShortIndex = idx
                                },
                                onAddShortClick = { pickerTargetCategory = VideoCategory.SHORTS },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
        }

        val fullScreenIdx = activeFullScreenShortIndex
        if (fullScreenIdx != null && filteredShorts.isNotEmpty()) {
            val safeIndex = fullScreenIdx.coerceIn(0, filteredShorts.lastIndex)
            ShortsFullScreenPlayer(
                shorts = filteredShorts,
                initialPage = safeIndex,
                playbackState = playbackState,
                exoPlayerProvider = exoPlayerProvider,
                accent = accent,
                onPlayShort = onPlayShort,
                onTogglePlayPause = onTogglePlayPause,
                onToggleMute = onToggleMute,
                onSeekTo = onSeekShort,
                onBack = {
                    activeFullScreenShortIndex = null
                    onPauseShortsWhenInactive()
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    pendingFilmResume?.let { film ->
        FilmResumeChoiceDialog(
            film = film,
            onContinueWatching = {
                pendingFilmResume = null
                onOpenVideo(film, false)
            },
            onStartFromBeginning = {
                pendingFilmResume = null
                onOpenVideo(film, true)
            },
            onDismiss = { pendingFilmResume = null }
        )
    }

    detailsVideo?.let { vid ->
        VideoDetailsDialog(
            video = vid,
            onDismiss = { detailsVideo = null }
        )
    }

    renameVideo?.let { vid ->
        FileRenameDialog(
            file = vid.toFileItem(),
            primaryAccent = accent,
            titleText = "Rename Video",
            onDismiss = { renameVideo = null },
            onConfirmRename = { newName ->
                onRenameVideo(vid, newName)
                renameVideo = null
            }
        )
    }

    destinationTarget?.let { (vid, mode) ->
        FileDestinationPickerDialog(
            file = vid.toFileItem(),
            mode = mode,
            primaryAccent = accent,
            getQuickFolders = getQuickFolders,
            listSubdirectories = listSubdirectories,
            onCreateFolder = onCreateFolder,
            onDismiss = { destinationTarget = null },
            onConfirmDestination = { destPath ->
                when (mode) {
                    FileDestinationMode.MOVE -> onMoveVideo(vid, destPath)
                    FileDestinationMode.COPY -> onCopyVideo(vid, destPath)
                }
                destinationTarget = null
            }
        )
    }

    deleteConfirmVideo?.let { vid ->
        FileMoveToTrashConfirmDialog(
            item = vid.toFileItem(),
            onDismiss = { deleteConfirmVideo = null },
            onConfirm = {
                onDeleteVideo(vid)
                deleteConfirmVideo = null
            }
        )
    }

    pickerTargetCategory?.let { target ->
        val candidates = libraryState.allVideos.filter { it.category != target }
        AssignCategoryPickerDialog(
            targetCategory = target,
            candidates = candidates,
            onPickVideo = { picked ->
                pickerTargetCategory = null
                onAssignCategory(picked, target)
            },
            onDismiss = { pickerTargetCategory = null }
        )
    }

    if (showCastDialog) {
        CastDevicePickerDialog(
            castState = castState,
            currentVideo = playbackState.currentVideo ?: libraryState.shorts.firstOrNull(),
            onStartDiscovery = onStartCastDiscovery,
            onStopDiscovery = onStopCastDiscovery,
            onRefreshDevices = onRefreshCastDevices,
            onSelectDevice = onSelectCastDevice,
            onToggleCastPlayPause = onToggleCastPlayPause,
            onSeekCast = onSeekCast,
            onDisconnect = onDisconnectCast,
            onDismiss = { showCastDialog = false }
        )
    }

    if (showBgVipPreview) {
        com.example.ui.screens.premium.VipExclusiveFeatureDialog(
            featureTitle = "Background Video Playback",
            featureSubtitle = "Keep videos playing continuously while switching apps or turning off your screen.",
            featureIcon = Icons.Default.Headphones,
            benefits = listOf(
                "Continuous audio playback in the background",
                "Android notification shade & lock-screen media controls",
                "Instant Play, Pause, Previous, Next & Close actions",
                "Screen-Off battery-saving listening mode"
            ),
            onBecomeVip = {
                showBgVipPreview = false
                onOpenPremium()
            },
            onDismiss = { showBgVipPreview = false },
            testTagPrefix = "vip_background_preview"
        )
    }

    if (showCastVipPreview) {
        com.example.ui.screens.premium.VipExclusiveFeatureDialog(
            featureTitle = "Video Casting to TV",
            featureSubtitle = "Cast local LinkUp videos directly to compatible Google Cast & Android TV devices on your Wi-Fi network.",
            featureIcon = Icons.Default.CastConnected,
            benefits = listOf(
                "Discover Google Cast & Android TV screens on the same Wi-Fi",
                "Play, pause, seek, volume, mute & TV subtitle controls",
                "Seamless reconnect and local resume on disconnect",
                "Compatible with MP4, WebM & MKV (receiver-dependent)"
            ),
            compatibilityNote = "Requires Google Play Services and both devices on the same Wi-Fi network.",
            onBecomeVip = {
                showCastVipPreview = false
                onOpenPremium()
            },
            onDismiss = { showCastVipPreview = false },
            testTagPrefix = "vip_cast_preview"
        )
    }
}

@Composable
private fun VideoPermissionCard(
    message: String,
    isPartialAccess: Boolean,
    accent: Color,
    isDark: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = accent.copy(alpha = if (isDark) 0.16f else 0.10f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .testTag("videos_permission_banner")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isPartialAccess) "Selected Videos Only" else "Video Permission Needed",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = message,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onRequestPermission,
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("videos_grant_permission_button")
                ) {
                    Text(stringResource(R.string.action_grant), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("videos_open_settings_button")
                ) {
                    Text("Settings", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun VideoScanningStateView(
    accent: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.testTag("videos_loading_state"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(color = accent)
            Text(
                text = "Loading device videos...",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun VideoErrorBanner(
    message: String,
    accent: Color,
    onRetry: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("videos_error_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onErrorContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = onRetry,
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("videos_retry_button")
            ) {
                Text("Retry", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent)
            }
        }
    }
}

@Composable
private fun VideoErrorStateView(
    message: String,
    accent: Color,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .testTag("videos_error_state"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(48.dp)
            )
            Text(
                text = "Could not load videos",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = message,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("videos_retry_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Retry", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun FilmsSection(
    films: List<VideoItem>,
    hasAvailableToAdd: Boolean,
    hasPermission: Boolean,
    accent: Color,
    isDark: Boolean,
    isFavorite: (VideoItem) -> Boolean,
    showVideoHistory: Boolean = true,
    onFilmTap: (VideoItem) -> Unit,
    onPlayContinue: (VideoItem) -> Unit,
    onStartFromBeginning: (VideoItem) -> Unit,
    onRemoveFromFilms: (VideoItem) -> Unit,
    onMoveToShorts: (VideoItem) -> Unit,
    onResetToAuto: (VideoItem) -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onRename: (VideoItem) -> Unit,
    onMove: (VideoItem) -> Unit,
    onCopy: (VideoItem) -> Unit,
    onDelete: (VideoItem) -> Unit,
    onShare: (VideoItem) -> Unit,
    onShowDetails: (VideoItem) -> Unit,
    onAddFilmClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("films_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Films (${films.size})",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            OutlinedButton(
                onClick = onAddFilmClick,
                enabled = hasAvailableToAdd,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag("films_add_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add Film", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (films.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .testTag("films_empty_state"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Movie,
                        contentDescription = null,
                        tint = accent.copy(alpha = 0.7f),
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (hasPermission) "No films added yet" else "Grant access to view films",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (hasPermission) {
                            "Videos longer than 35 minutes appear here automatically, or tap Add Film to include any video."
                        } else {
                            "Allow video storage access above or in Settings to scan films on your device."
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (hasAvailableToAdd) {
                        Button(
                            onClick = onAddFilmClick,
                            colors = ButtonDefaults.buttonColors(containerColor = accent),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Choose from Videos", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(bottom = 84.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(films, key = { it.normalizedPath }) { film ->
                    FilmPosterCard(
                        film = film,
                        accent = accent,
                        isDark = isDark,
                        isFavorite = isFavorite(film),
                        showVideoHistory = showVideoHistory,
                        onClick = { onFilmTap(film) },
                        onContinue = { onPlayContinue(film) },
                        onStartBeginning = { onStartFromBeginning(film) },
                        onRemoveFromFilms = { onRemoveFromFilms(film) },
                        onMoveToShorts = { onMoveToShorts(film) },
                        onResetToAuto = { onResetToAuto(film) },
                        onToggleFavorite = { onToggleFavorite(film) },
                        onRename = { onRename(film) },
                        onMove = { onMove(film) },
                        onCopy = { onCopy(film) },
                        onDelete = { onDelete(film) },
                        onShare = { onShare(film) },
                        onDetails = { onShowDetails(film) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FilmPosterCard(
    film: VideoItem,
    accent: Color,
    isDark: Boolean,
    isFavorite: Boolean,
    showVideoHistory: Boolean = true,
    onClick: () -> Unit,
    onContinue: () -> Unit,
    onStartBeginning: () -> Unit,
    onRemoveFromFilms: () -> Unit,
    onMoveToShorts: () -> Unit,
    onResetToAuto: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onDetails: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = if (isDark) 0.28f else 0.18f),
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .testTag("film_poster_card_${film.name}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.72f)
            ) {
                VideoThumbnailImage(
                    video = film,
                    contentDescription = film.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Top row: Duration badge + 3-dot options
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = film.formattedDuration,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f))
                                .testTag("film_menu_${film.name}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Film options",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            if (showVideoHistory && film.hasResumeProgress) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.video_continue_watching)) },
                                    onClick = {
                                        menuExpanded = false
                                        onContinue()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.video_start_from_beginning)) },
                                    onClick = {
                                        menuExpanded = false
                                        onStartBeginning()
                                    }
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text("Play") },
                                    onClick = {
                                        menuExpanded = false
                                        onContinue()
                                    }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Remove from Films") },
                                onClick = {
                                    menuExpanded = false
                                    onRemoveFromFilms()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Move to Shorts") },
                                onClick = {
                                    menuExpanded = false
                                    onMoveToShorts()
                                }
                            )
                            if (film.isManualCategoryOverride) {
                                val autoCat = com.example.data.video.VideoLibraryStore.classifyByDuration(film.durationMs)
                                DropdownMenuItem(
                                    text = { Text("Reset to Auto (${autoCat.label})") },
                                    modifier = Modifier.testTag("video_reset_auto_category_${film.name}"),
                                    onClick = {
                                        menuExpanded = false
                                        onResetToAuto()
                                    }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Share") },
                                onClick = {
                                    menuExpanded = false
                                    onShare()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Rename") },
                                onClick = {
                                    menuExpanded = false
                                    onRename()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Move") },
                                onClick = {
                                    menuExpanded = false
                                    onMove()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Copy") },
                                onClick = {
                                    menuExpanded = false
                                    onCopy()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(if (isFavorite) "Remove from Favorites" else "Add to Favorites")
                                },
                                onClick = {
                                    menuExpanded = false
                                    onToggleFavorite()
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Delete",
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Details") },
                                onClick = {
                                    menuExpanded = false
                                    onDetails()
                                }
                            )
                        }
                    }
                }

                // Playback progress overlay on poster bottom
                if (showVideoHistory && film.playbackProgressFraction > 0f) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                                )
                            )
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Resume • ${formatVideoDuration(film.lastPositionMs)}",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        LinearProgressIndicator(
                            progress = { film.playbackProgressFraction },
                            color = accent,
                            trackColor = Color.White.copy(alpha = 0.3f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                    }
                }
            }

            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = film.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(film.formattedDuration)
                        if (film.sizeBytes > 0L) append(" • ${film.formattedSize}")
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun RegularVideosSection(
    videos: List<VideoItem>,
    hasPermission: Boolean,
    sortBy: VideosSortBy,
    isGridView: Boolean,
    accent: Color,
    isDark: Boolean,
    isFavorite: (VideoItem) -> Boolean,
    onSortChange: (VideosSortBy) -> Unit,
    onToggleGrid: () -> Unit,
    onSelectViewMode: ((com.example.ui.components.BrowseViewMode) -> Unit)? = null,
    onPlayVideo: (VideoItem) -> Unit,
    onAddToFilms: (VideoItem) -> Unit,
    onMoveToShorts: (VideoItem) -> Unit,
    onResetToAuto: (VideoItem) -> Unit,
    onToggleFavorite: (VideoItem) -> Unit,
    onRename: (VideoItem) -> Unit,
    onMove: (VideoItem) -> Unit,
    onCopy: (VideoItem) -> Unit,
    onDelete: (VideoItem) -> Unit,
    onShare: (VideoItem) -> Unit,
    onShowDetails: (VideoItem) -> Unit,
    modifier: Modifier = Modifier
) {
    var showSortMenu by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("regular_videos_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "All Videos (${videos.size})",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("videos_sort_button")
                    ) {
                        Icon(Icons.Default.Sort, contentDescription = "Sort videos")
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        VideosSortBy.entries.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = option.label,
                                        fontWeight = if (sortBy == option) FontWeight.Bold else FontWeight.Normal,
                                        color = if (sortBy == option) accent else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    onSortChange(option)
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }

                com.example.ui.components.ViewModeSwitchButton(
                    currentMode = if (isGridView) {
                        com.example.ui.components.BrowseViewMode.ICON
                    } else {
                        com.example.ui.components.BrowseViewMode.LIST
                    },
                    onSelectMode = { chosen ->
                        if (onSelectViewMode != null) {
                            onSelectViewMode(chosen)
                        } else if ((chosen == com.example.ui.components.BrowseViewMode.ICON) != isGridView) {
                            onToggleGrid()
                        }
                    },
                    testTag = "videos_view_toggle_button"
                )
            }
        }

        if (videos.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .testTag("videos_empty_state"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.VideoLibrary,
                        contentDescription = null,
                        tint = accent.copy(alpha = 0.7f),
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (hasPermission) "No videos found" else "Video access required",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (hasPermission) {
                            "Videos between 4 and 35 minutes appear here automatically. Pull down to refresh."
                        } else {
                            "Tap Grant above or open Settings to allow LinkUp to load videos from your device."
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else if (isGridView) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(bottom = 84.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(videos, key = { it.normalizedPath }) { video ->
                    VideoGridCard(
                        video = video,
                        accent = accent,
                        isDark = isDark,
                        isFavorite = isFavorite(video),
                        onPlay = { onPlayVideo(video) },
                        onAddToFilms = { onAddToFilms(video) },
                        onMoveToShorts = { onMoveToShorts(video) },
                        onResetToAuto = { onResetToAuto(video) },
                        onToggleFavorite = { onToggleFavorite(video) },
                        onRename = { onRename(video) },
                        onMove = { onMove(video) },
                        onCopy = { onCopy(video) },
                        onDelete = { onDelete(video) },
                        onShare = { onShare(video) },
                        onDetails = { onShowDetails(video) }
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(videos, key = { it.normalizedPath }) { video ->
                    VideoListRowCard(
                        video = video,
                        accent = accent,
                        isDark = isDark,
                        isFavorite = isFavorite(video),
                        onPlay = { onPlayVideo(video) },
                        onAddToFilms = { onAddToFilms(video) },
                        onMoveToShorts = { onMoveToShorts(video) },
                        onResetToAuto = { onResetToAuto(video) },
                        onToggleFavorite = { onToggleFavorite(video) },
                        onRename = { onRename(video) },
                        onMove = { onMove(video) },
                        onCopy = { onCopy(video) },
                        onDelete = { onDelete(video) },
                        onShare = { onShare(video) },
                        onDetails = { onShowDetails(video) }
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoListRowCard(
    video: VideoItem,
    accent: Color,
    isDark: Boolean,
    isFavorite: Boolean,
    onPlay: () -> Unit,
    onAddToFilms: () -> Unit,
    onMoveToShorts: () -> Unit,
    onResetToAuto: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onDetails: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = if (isDark) 0.25f else 0.16f),
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onPlay)
            .testTag("video_row_card_${video.name}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 92.dp, height = 58.dp)
                    .clip(RoundedCornerShape(10.dp))
            ) {
                VideoThumbnailImage(
                    video = video,
                    contentDescription = video.title,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = video.formattedDuration,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = buildString {
                        append(video.formattedDuration)
                        if (video.sizeBytes > 0L) append(" • ${video.formattedSize}")
                        if (video.folderName.isNotBlank()) append(" • ${video.folderName}")
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (video.playbackProgressFraction > 0f) {
                    Spacer(modifier = Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { video.playbackProgressFraction },
                        color = accent,
                        trackColor = accent.copy(alpha = 0.2f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("video_menu_${video.name}")
                ) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Video options")
                }
                VideoItemOptionsMenu(
                    video = video,
                    expanded = menuExpanded,
                    isFavorite = isFavorite,
                    onDismiss = { menuExpanded = false },
                    onPlay = onPlay,
                    onAddToFilms = onAddToFilms,
                    onMoveToShorts = onMoveToShorts,
                    onResetToAuto = onResetToAuto,
                    onToggleFavorite = onToggleFavorite,
                    onRename = onRename,
                    onMove = onMove,
                    onCopy = onCopy,
                    onDelete = onDelete,
                    onShare = onShare,
                    onDetails = onDetails
                )
            }
        }
    }
}

@Composable
private fun VideoGridCard(
    video: VideoItem,
    accent: Color,
    isDark: Boolean,
    isFavorite: Boolean,
    onPlay: () -> Unit,
    onAddToFilms: () -> Unit,
    onMoveToShorts: () -> Unit,
    onResetToAuto: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onDetails: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = if (isDark) 0.25f else 0.16f),
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onPlay)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.45f)
            ) {
                VideoThumbnailImage(
                    video = video,
                    contentDescription = video.title,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(video.formattedDuration, color = Color.White, fontSize = 10.sp)
                }
                Box(modifier = Modifier.align(Alignment.TopEnd)) {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Video options", tint = Color.White)
                    }
                    VideoItemOptionsMenu(
                        video = video,
                        expanded = menuExpanded,
                        isFavorite = isFavorite,
                        onDismiss = { menuExpanded = false },
                        onPlay = onPlay,
                        onAddToFilms = onAddToFilms,
                        onMoveToShorts = onMoveToShorts,
                        onResetToAuto = onResetToAuto,
                        onToggleFavorite = onToggleFavorite,
                        onRename = onRename,
                        onMove = onMove,
                        onCopy = onCopy,
                        onDelete = onDelete,
                        onShare = onShare,
                        onDetails = onDetails
                    )
                }
            }
            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = video.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${video.formattedSize} • ${video.folderName}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun VideoItemOptionsMenu(
    video: VideoItem,
    expanded: Boolean,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onAddToFilms: () -> Unit,
    onMoveToShorts: () -> Unit,
    onResetToAuto: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onDetails: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("Play") },
            onClick = {
                onDismiss()
                onPlay()
            }
        )
        DropdownMenuItem(
            text = { Text("Add to Films") },
            onClick = {
                onDismiss()
                onAddToFilms()
            }
        )
        DropdownMenuItem(
            text = { Text("Move to Shorts") },
            onClick = {
                onDismiss()
                onMoveToShorts()
            }
        )
        if (video.isManualCategoryOverride) {
            val autoCat = com.example.data.video.VideoLibraryStore.classifyByDuration(video.durationMs)
            DropdownMenuItem(
                text = { Text("Reset to Auto (${autoCat.label})") },
                modifier = Modifier.testTag("video_reset_auto_category_${video.name}"),
                onClick = {
                    onDismiss()
                    onResetToAuto()
                }
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("Share") },
            onClick = {
                onDismiss()
                onShare()
            }
        )
        DropdownMenuItem(
            text = { Text("Rename") },
            onClick = {
                onDismiss()
                onRename()
            }
        )
        DropdownMenuItem(
            text = { Text("Move") },
            onClick = {
                onDismiss()
                onMove()
            }
        )
        DropdownMenuItem(
            text = { Text("Copy") },
            onClick = {
                onDismiss()
                onCopy()
            }
        )
        DropdownMenuItem(
            text = {
                Text(if (isFavorite) "Remove from Favorites" else "Add to Favorites")
            },
            onClick = {
                onDismiss()
                onToggleFavorite()
            }
        )
        DropdownMenuItem(
            text = {
                Text(
                    "Delete",
                    color = MaterialTheme.colorScheme.error
                )
            },
            onClick = {
                onDismiss()
                onDelete()
            }
        )
        DropdownMenuItem(
            text = { Text("Details") },
            onClick = {
                onDismiss()
                onDetails()
            }
        )
    }
}

private tailrec fun Context.findShortsActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findShortsActivity()
    else -> null
}

@Composable
private fun ShortsFeedSection(
    shorts: List<VideoItem>,
    hasAvailableToAdd: Boolean,
    hasPermission: Boolean,
    accent: Color,
    onOpenShortAtIndex: (Int) -> Unit,
    onAddShortClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (shorts.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .testTag("shorts_empty_state"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ShortText,
                    contentDescription = null,
                    tint = accent.copy(alpha = 0.75f),
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = if (hasPermission) "No Shorts yet" else "Grant access to view Shorts",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (hasPermission) {
                        "Videos up to 4 minutes appear here automatically. Tap any Short to watch full-screen."
                    } else {
                        "Allow video storage access above or in Settings to load Shorts from your device."
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (hasAvailableToAdd) {
                    Button(
                        onClick = onAddShortClick,
                        colors = ButtonDefaults.buttonColors(containerColor = accent),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("shorts_add_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Video to Shorts", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("shorts_feed_list"),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        itemsIndexed(
            items = shorts,
            key = { _, item -> item.normalizedPath }
        ) { index, item ->
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Black),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .clickable { onOpenShortAtIndex(index) }
                    .testTag("shorts_feed_item_${item.name}")
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    VideoThumbnailImage(
                        video = item,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        placeholderBg = Color.Black,
                        modifier = Modifier.fillMaxSize()
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                                )
                            )
                    )

                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .border(1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                            .align(Alignment.Center),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play Short",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = item.title,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            color = Color.Black.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = item.formattedDuration,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShortsFullScreenPlayer(
    shorts: List<VideoItem>,
    initialPage: Int,
    playbackState: VideoPlaybackState,
    exoPlayerProvider: () -> ExoPlayer?,
    accent: Color,
    onPlayShort: (VideoItem, List<VideoItem>) -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleMute: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findShortsActivity() }

    LaunchedEffect(activity) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    DisposableEffect(activity) {
        onDispose {
            activity?.window?.let { window ->
                WindowCompat.getInsetsController(window, view)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler(onBack = onBack)

    val pagerState = rememberPagerState(
        initialPage = initialPage.coerceIn(0, (shorts.size - 1).coerceAtLeast(0)),
        pageCount = { shorts.size }
    )

    // Automatically play the selected/settled Short
    LaunchedEffect(pagerState.settledPage, shorts) {
        val visibleShort = shorts.getOrNull(pagerState.settledPage)
        if (visibleShort != null) {
            onPlayShort(visibleShort, shorts)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("shorts_fullscreen_player")
    ) {
        VerticalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("shorts_vertical_pager")
        ) { page ->
            val item = shorts[page]
            val isCurrentActivePage = pagerState.currentPage == page
            val player = remember(item.normalizedPath, isCurrentActivePage) {
                if (isCurrentActivePage) exoPlayerProvider() else null
            }

            var isDraggingProgress by remember(page) { mutableStateOf(false) }
            var dragFraction by remember(page) { mutableFloatStateOf(0f) }

            val activeDurationMs = if (isCurrentActivePage && playbackState.durationMs > 0L) {
                playbackState.durationMs
            } else {
                item.durationMs.coerceAtLeast(1L)
            }
            val displayFraction = if (isDraggingProgress) {
                dragFraction
            } else if (isCurrentActivePage) {
                playbackState.progressFraction
            } else {
                0f
            }
            val displayPosMs = if (isDraggingProgress) {
                (dragFraction * activeDurationMs).toLong()
            } else if (isCurrentActivePage) {
                playbackState.positionMs
            } else {
                0L
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onTogglePlayPause
                    )
                    .testTag("shorts_page_${item.name}")
            ) {
                if (isCurrentActivePage && player != null) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                this.player = player
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                        },
                        update = { pv -> if (pv.player !== player) pv.player = player },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    VideoThumbnailImage(
                        video = item,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        placeholderBg = Color.Black,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Subtle top & bottom scrims for crisp control contrast
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                )

                // Back button (only top control)
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(start = 10.dp, top = 8.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f))
                        .testTag("shorts_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }

                // Centered Play indicator when paused
                if (isCurrentActivePage && !playbackState.isPlaying) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .align(Alignment.Center),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play Short",
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }

                // Only Play/Pause, Sound, and Progress controls at bottom
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconButton(
                            onClick = onTogglePlayPause,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f))
                                .testTag("shorts_play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (isCurrentActivePage && playbackState.isPlaying) {
                                    Icons.Default.Pause
                                } else {
                                    Icons.Default.PlayArrow
                                },
                                contentDescription = if (isCurrentActivePage && playbackState.isPlaying) "Pause" else "Play",
                                tint = Color.White
                            )
                        }

                        IconButton(
                            onClick = onToggleMute,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.55f))
                                .testTag("shorts_sound_button")
                        ) {
                            Icon(
                                imageVector = if (playbackState.isMuted) {
                                    Icons.AutoMirrored.Filled.VolumeOff
                                } else {
                                    Icons.AutoMirrored.Filled.VolumeUp
                                },
                                contentDescription = if (playbackState.isMuted) "Unmute" else "Mute",
                                tint = Color.White
                            )
                        }

                        Text(
                            text = item.title,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = formatVideoDuration(displayPosMs),
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Slider(
                            value = displayFraction,
                            onValueChange = { frac ->
                                isDraggingProgress = true
                                dragFraction = frac.coerceIn(0f, 1f)
                            },
                            onValueChangeFinished = {
                                isDraggingProgress = false
                                onSeekTo((dragFraction * activeDurationMs).toLong())
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = accent,
                                activeTrackColor = accent,
                                inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("shorts_progress_slider")
                        )
                        Text(
                            text = formatVideoDuration(activeDurationMs),
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BackgroundVideoMiniBar(
    playbackState: VideoPlaybackState,
    onOpenPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val video = playbackState.currentVideo ?: return
    val accent = LocalAppPreferences.current.accentColor
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenPlayer)
            .testTag("background_video_mini_bar"),
        color = if (isDark) Color(0xFF0E2340) else MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 4.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            LinearProgressIndicator(
                progress = { playbackState.progressFraction },
                color = accent,
                trackColor = accent.copy(alpha = 0.2f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = "Background video audio",
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = video.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Playing in background • ${formatVideoDuration(playbackState.positionMs)}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("background_video_mini_play_pause")
                ) {
                    Icon(
                        imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (playbackState.isPlaying) "Pause background video" else "Play background video",
                        tint = accent
                    )
                }
                IconButton(
                    onClick = onStop,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("background_video_mini_stop")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Stop background video"
                    )
                }
            }
        }
    }
}
