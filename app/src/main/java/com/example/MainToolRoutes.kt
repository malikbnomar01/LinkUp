package com.example

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.data.local.HideActionOutcome
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import com.example.data.model.TaskCategoryTab
import com.example.data.model.TaskItem
import com.example.data.music.MusicSection
import com.example.data.processing.ToolResult
import com.example.share.ShareScreenDestination
import com.example.share.model.TransferMode
import com.example.ui.screens.account.AccountProfilePage
import com.example.ui.screens.gallery.GalleryScreen
import com.example.ui.screens.intro.IntroWalkthroughScreen
import com.example.ui.screens.music.MusicMainScreen
import com.example.ui.screens.premium.*
import com.example.ui.screens.premium.blocknote.BlockNoteScreen
import com.example.ui.screens.premium.tools.*
import com.example.localshare.model.LocalShareStage
import com.example.localshare.ui.LocalShareScreen
import com.example.remoteshare.model.RemoteShareStage
import com.example.remoteshare.ui.RemoteShareScreen
import com.example.ui.screens.quickaccess.*
import com.example.ui.screens.tasks.TasksScreen
import com.example.ui.screens.toolpages.*
import com.example.ui.screens.vault.LinkUpVaultContainer
import com.example.ui.screens.vault.VaultScreenMode
import com.example.ui.screens.videos.VideosHubScreen
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.viewmodel.LinkUpViewModel
import java.io.File

@Composable
internal fun ActiveToolRouteHost(
    toolId: String,
    viewModel: LinkUpViewModel,
    allIndexedOrLoadedFiles: List<FileItem>,
    isPremiumActive: Boolean,
    activeGalleryInitialPath: String?,
    focusedTaskIdForScreen: Long?,
    initialTasksCategoryForScreen: TaskCategoryTab?,
    focusedNoteIdForScreen: Long? = null,
    openNewBlockNoteForScreen: Boolean = false,
    focusedWhatsNewVersionCode: Int? = null,
    stagedShareFiles: List<FileItem>,
    stagedShareMode: TransferMode,
    stagedShareRequestKey: Long,
    onSetActiveToolId: (String?) -> Unit,
    onClearLauncherShortcutSession: () -> Unit,
    onClearGalleryInitialPath: () -> Unit,
    onSetStandaloneVideoPlayerLaunched: (Boolean) -> Unit,
    onSetMusicActiveSection: (MusicSection) -> Unit,
    onSetShareDestination: (ShareScreenDestination) -> Unit,
    onSetZipActiveTab: (Int) -> Unit,
    onSetVaultMode: (VaultScreenMode) -> Unit,
    onSetBlockNoteScreen: (BlockNoteScreen) -> Unit,
    onSetArchiveManagerMode: (ArchiveMode) -> Unit,
    onClearFocusedTaskId: () -> Unit,
    onClearInitialTasksCategory: () -> Unit,
    onClearFocusedNoteId: () -> Unit = {},
    onClearOpenNewBlockNote: () -> Unit = {},
    onSetFocusedTaskId: (Long?) -> Unit,
    onSetRestrictedHideItems: (List<HideActionOutcome.ScopedStorageRestricted>) -> Unit,
    launchUnifiedShare: (List<FileItem>) -> Unit,
    requestStorageAccess: () -> Unit,
    openFileItem: (FileItem) -> Unit,
    openWithExternalApp: (String, String, String?, String) -> Unit,
    launchGoogleDriveSignIn: (String, String?) -> Unit,
    onRequestVideoPermissions: () -> Unit,
    onRequestMusicPermissions: () -> Unit,
    onRequestGalleryPermissions: () -> Unit,
    onPickSystemRestoreFolder: () -> Unit,
    onFileMoreClick: (FileItem) -> Unit = {},
    onNoteEditorFullScreenChanged: (Boolean) -> Unit = {}
) {
    when (toolId) {
        "linkup_share", "linkup_share_send", "linkup_share_receive", "nearby_devices", "share_anything",
        "video_player", "quick_videos", "videos",
        "music_player", "quick_music",
        "gallery", "quick_photos",
        "video_lecture",
        "pdf_tools", "compress_zip", "extract_archive",
        "file_converter", "image_editor", "text_editor",
        "storage_analyzer",
        "large_files", "discovery_large_files",
        "clean_duplicates", "discovery_duplicates",
        "discovery_empty_folders", "discovery_old_downloads", "discovery_recently_modified",
        "storage_cleaner", "all_tools",
        "private_vault", "app_lock", "secure_transfer", "hidden_files" -> {
            CoreAndMediaToolRoute(
                toolId = toolId,
                viewModel = viewModel,
                allIndexedOrLoadedFiles = allIndexedOrLoadedFiles,
                isPremiumActive = isPremiumActive,
                activeGalleryInitialPath = activeGalleryInitialPath,
                stagedShareFiles = stagedShareFiles,
                stagedShareMode = stagedShareMode,
                stagedShareRequestKey = stagedShareRequestKey,
                onSetActiveToolId = onSetActiveToolId,
                onClearGalleryInitialPath = onClearGalleryInitialPath,
                onSetStandaloneVideoPlayerLaunched = onSetStandaloneVideoPlayerLaunched,
                onSetMusicActiveSection = onSetMusicActiveSection,
                onSetShareDestination = onSetShareDestination,
                onSetZipActiveTab = onSetZipActiveTab,
                onSetVaultMode = onSetVaultMode,
                onSetRestrictedHideItems = onSetRestrictedHideItems,
                launchUnifiedShare = launchUnifiedShare,
                requestStorageAccess = requestStorageAccess,
                openFileItem = openFileItem,
                openWithExternalApp = openWithExternalApp,
                launchGoogleDriveSignIn = launchGoogleDriveSignIn,
                onRequestVideoPermissions = onRequestVideoPermissions,
                onRequestMusicPermissions = onRequestMusicPermissions,
                onRequestGalleryPermissions = onRequestGalleryPermissions,
                onFileMoreClick = onFileMoreClick
            )
        }

        "advanced_transfer", "batch_operations", "premium",
        "premium_converter", "premium_wifi_transfer", "remote_sharing",
        "batch_file_studio", "pdf_professional", "image_studio",
        "audio_video_studio", "advanced_storage_analyzer", "private_vault_plus",
        "cloud_backup_sync", "advanced_archive_manager", "ai_file_assistant",
        "scan_convert", "scan_pictures",
        "crypted",
        "block_note", "digital_notes", "notes",
        "tasks_tool", "tasks",
        "cast_tool", "cast",
        "account_profile", "user_profile",
        "intro_pages", "intro", "walkthrough", "onboarding",
        "whats_new", "update_notes", "release_notes",
        "subscription_page", "premium_subscription", "pro_subscription", "subscription", "premium_paywall",
        "ai_assistant", "smart_cleanup", "storage_intelligence",
        "cloud_transfer", "document_studio", "smart_photo_studio",
        "archive_master", "media_converter", "secure_sharing" -> {
            PremiumAndStudioToolRoute(
                toolId = toolId,
                viewModel = viewModel,
                allIndexedOrLoadedFiles = allIndexedOrLoadedFiles,
                isPremiumActive = isPremiumActive,
                focusedTaskIdForScreen = focusedTaskIdForScreen,
                initialTasksCategoryForScreen = initialTasksCategoryForScreen,
                focusedNoteIdForScreen = focusedNoteIdForScreen,
                openNewBlockNoteForScreen = openNewBlockNoteForScreen,
                stagedShareFiles = stagedShareFiles,
                stagedShareMode = stagedShareMode,
                stagedShareRequestKey = stagedShareRequestKey,
                onSetActiveToolId = onSetActiveToolId,
                onClearLauncherShortcutSession = onClearLauncherShortcutSession,
                onSetShareDestination = onSetShareDestination,
                onSetVaultMode = onSetVaultMode,
                onSetBlockNoteScreen = onSetBlockNoteScreen,
                onSetArchiveManagerMode = onSetArchiveManagerMode,
                onClearFocusedTaskId = onClearFocusedTaskId,
                onClearInitialTasksCategory = onClearInitialTasksCategory,
                onClearFocusedNoteId = onClearFocusedNoteId,
                onClearOpenNewBlockNote = onClearOpenNewBlockNote,
                requestStorageAccess = requestStorageAccess,
                openFileItem = openFileItem,
                onNoteEditorFullScreenChanged = onNoteEditorFullScreenChanged
            )
        }

        "file_history", "file_integrity", "network_storage",
        "automation_center", "file_comparison", "dual_pane_explorer",
        "developer_tools", "quick_applications", "applications_manager",
        "quick_downloads", "quick_documents", "documents", "documents_reader", "pdf_reader",
        "quick_trash", "trash", "quick_favorite", "favorites",
        "quick_cloud_storage", "recent_files" -> {
            QuickAccessAndUtilityToolRoute(
                toolId = toolId,
                viewModel = viewModel,
                allIndexedOrLoadedFiles = allIndexedOrLoadedFiles,
                onSetActiveToolId = onSetActiveToolId,
                launchUnifiedShare = launchUnifiedShare,
                requestStorageAccess = requestStorageAccess,
                openFileItem = openFileItem,
                openWithExternalApp = openWithExternalApp,
                launchGoogleDriveSignIn = launchGoogleDriveSignIn,
                onPickSystemRestoreFolder = onPickSystemRestoreFolder
            )
        }

        "whats_new", "update_notes", "release_notes" -> {
            com.example.update.WhatsNewScreen(
                focusedVersionCode = focusedWhatsNewVersionCode,
                onBack = { onSetActiveToolId(null) }
            )
        }

        else -> {
            LaunchedEffect(toolId) {
                viewModel.showSnackbar("This page is not available right now.")
                onSetActiveToolId(null)
            }
        }
    }
}

@Composable
private fun CoreAndMediaToolRoute(
    toolId: String,
    viewModel: LinkUpViewModel,
    allIndexedOrLoadedFiles: List<FileItem>,
    isPremiumActive: Boolean,
    activeGalleryInitialPath: String?,
    stagedShareFiles: List<FileItem>,
    stagedShareMode: TransferMode,
    stagedShareRequestKey: Long,
    onSetActiveToolId: (String?) -> Unit,
    onClearGalleryInitialPath: () -> Unit,
    onSetStandaloneVideoPlayerLaunched: (Boolean) -> Unit,
    onSetMusicActiveSection: (MusicSection) -> Unit,
    onSetShareDestination: (ShareScreenDestination) -> Unit,
    onSetZipActiveTab: (Int) -> Unit,
    onSetVaultMode: (VaultScreenMode) -> Unit,
    onSetRestrictedHideItems: (List<HideActionOutcome.ScopedStorageRestricted>) -> Unit,
    launchUnifiedShare: (List<FileItem>) -> Unit,
    requestStorageAccess: () -> Unit,
    openFileItem: (FileItem) -> Unit,
    openWithExternalApp: (String, String, String?, String) -> Unit,
    launchGoogleDriveSignIn: (String, String?) -> Unit,
    onRequestVideoPermissions: () -> Unit,
    onRequestMusicPermissions: () -> Unit,
    onRequestGalleryPermissions: () -> Unit,
    onFileMoreClick: (FileItem) -> Unit
) {
    val context = LocalContext.current
    val currentPath by viewModel.currentPath.collectAsState()
    val storageDevices by viewModel.storageDevices.collectAsState()
    val managedStorageSource by viewModel.managedStorageSource.collectAsState()
    val managedCloudAccountId by viewModel.managedCloudAccountId.collectAsState()
    val filesInCurrentDir by viewModel.filesInCurrentDir.collectAsState()
    val cloudAccounts by viewModel.cloudAccounts.collectAsState()
    val cloudBrowserState by viewModel.cloudBrowserState.collectAsState()
    val cloudTransfers by viewModel.cloudTransfers.collectAsState()
    val musicState by viewModel.musicState.collectAsState()
    val galleryUiState by viewModel.galleryUiState.collectAsState()
    val videoUiState by viewModel.videoUiState.collectAsState()
    val videoPlaybackState by viewModel.videoPlaybackState.collectAsState()
    val videoCastState by viewModel.videoCastState.collectAsState()
    val zipFiles by viewModel.zipFiles.collectAsState()
    val archiveProgress by viewModel.archiveProgress.collectAsState()
    val hiddenItems by viewModel.hiddenItems.collectAsState()
    val isScanningHiddenItems by viewModel.isScanningHiddenItems.collectAsState()
    val activeTextEditorFile by viewModel.activeTextEditorFile.collectAsState()
    val favoritePaths by viewModel.favoritePaths.collectAsState()
    val permissionStatus by viewModel.permissionStatus.collectAsState()
    val appSettings by viewModel.appSettings.collectAsState()
    val dashboardStats by viewModel.dashboardStats.collectAsState()
    val scanState by viewModel.scanState.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val searchTypeFilter by viewModel.searchTypeFilter.collectAsState()

    when (toolId) {
        "linkup_share", "linkup_share_send", "linkup_share_receive", "nearby_devices" -> {
            val localStagedItems = remember(stagedShareFiles, stagedShareMode, stagedShareRequestKey) {
                if (stagedShareMode == TransferMode.NEARBY_WIFI) stagedShareFiles else emptyList()
            }
            LocalShareScreen(
                onBack = { onSetActiveToolId(null) },
                onFilesChanged = {
                    viewModel.refreshStorage()
                    viewModel.galleryController.refresh(false)
                    viewModel.videoController.refreshLibrary(false)
                },
                onOpenFolder = { folderPath ->
                    viewModel.loadDirectory(folderPath)
                    onSetActiveToolId(null)
                    viewModel.selectTab(1)
                },
                initialStagedFileItems = localStagedItems,
                initialStage = when (toolId) {
                    "linkup_share_send" -> LocalShareStage.SENDER_SELECT
                    "linkup_share_receive" -> LocalShareStage.RECEIVER_SCAN
                    else -> LocalShareStage.HOME
                },
                isVipProvider = { viewModel.vaultManager.isVipActive() }
            )
        }

        "share_anything" -> ShareAnythingPage(
            allFiles = allIndexedOrLoadedFiles,
            onBack = { onSetActiveToolId(null) },
            onOpenNearbyShare = { onSetActiveToolId("linkup_share") },
            onOpenProtectedShare = { onSetActiveToolId("remote_sharing") },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
            externalSearchQuery = searchQuery,
            externalTypeFilter = searchTypeFilter,
            onClearExternalSearch = { viewModel.clearSearchQuery() }
        )

        "video_player", "quick_videos", "videos" -> {
            VideosHubScreen(
                libraryState = videoUiState,
                playbackState = videoPlaybackState,
                castState = videoCastState,
                exoPlayerProvider = { viewModel.videoController.getExoPlayer() },
                onBack = {
                    onSetStandaloneVideoPlayerLaunched(false)
                    onSetActiveToolId(null)
                },
                onRequestPermissions = onRequestVideoPermissions,
                onOpenVideo = { vid, startBeginning ->
                    onSetStandaloneVideoPlayerLaunched(false)
                    viewModel.videoController.openVideo(
                        vid,
                        startFromBeginning = startBeginning,
                        autoPlay = true
                    )
                },
                onAssignCategory = { vid, target ->
                    viewModel.videoController.setVideoCategory(vid, target)
                },
                onResetCategory = { vid ->
                    viewModel.videoController.resetVideoCategory(vid)
                },
                onPlayShort = { vid, list ->
                    viewModel.videoController.playShort(vid, list)
                },
                onPauseShortsWhenInactive = {
                    viewModel.videoController.pauseActiveVideoIfNotInBackground()
                },
                onTogglePlayPause = { viewModel.videoController.togglePlayPause() },
                onToggleMute = { viewModel.videoController.toggleMute() },
                onSpeedChange = { spd -> viewModel.videoController.setPlaybackSpeed(spd) },
                onPlayInBackground = {
                    viewModel.videoController.activateBackgroundPlayback()
                },
                onStartCastDiscovery = { viewModel.videoController.castController.startDiscovery() },
                onStopCastDiscovery = { viewModel.videoController.castController.stopDiscovery() },
                onRefreshCastDevices = { viewModel.videoController.castController.refreshRoutes() },
                onSelectCastDevice = { dev ->
                    val vid = videoPlaybackState.currentVideo ?: videoUiState.shorts.firstOrNull()
                    if (vid != null) {
                        viewModel.videoController.castController.connectAndCast(
                            dev,
                            vid,
                            videoPlaybackState.positionMs
                        )
                    }
                },
                onToggleCastPlayPause = { viewModel.videoController.castController.toggleCastPlayPause() },
                onSeekCast = { pos -> viewModel.videoController.castController.seekCastTo(pos) },
                onDisconnectCast = { viewModel.videoController.castController.disconnect() },
                onShareVideo = { vid -> launchUnifiedShare(listOf(vid.toFileItem())) },
                favoritePaths = favoritePaths,
                confirmBeforeDelete = appSettings.confirmBeforeDelete,
                showVideoHistory = appSettings.showVideoHistory,
                onToggleFavorite = { vid -> viewModel.toggleFavoriteVideo(vid) },
                onDeleteVideo = { vid -> viewModel.moveVideoToTrash(vid) },
                externalSearchQuery = searchQuery,
                onClearExternalSearch = { viewModel.clearSearchQuery() },
                onOpenAppSettings = {
                    try {
                        context.startActivity(com.example.util.StoragePermissionHelper.createAppDetailsSettingsIntent(context))
                    } catch (_: Exception) {
                        viewModel.showSnackbar(context.getString(R.string.msg_unable_open_app_settings))
                    }
                },
                onRefresh = { viewModel.videoController.onPullToRefresh() },
                onRetry = { viewModel.videoController.retryLoad() },
                isVipActive = isPremiumActive,
                onOpenPremium = { onSetActiveToolId("subscription_page") },
                onSeekShort = { pos -> viewModel.videoController.seekTo(pos) }
            )
        }

        "music_player", "quick_music" -> {
            MusicMainScreen(
                state = musicState,
                useTransparentBackground = true,
                resolvePlaylistTracks = { pl -> viewModel.resolvePlaylistTracks(pl) },
                onBack = { onSetActiveToolId(null) },
                onPlayTrack = { track, queue -> viewModel.playMusicTrack(track, queue) },
                onPlayAll = { tracks, shuffle -> viewModel.musicController.playAll(tracks, shuffle) },
                onPlayNext = { track -> viewModel.musicController.playNextInQueue(track) },
                onAddToQueue = { track -> viewModel.musicController.addToQueue(track) },
                onToggleFavorite = { track -> viewModel.toggleMusicFavorite(track) },
                onCreatePlaylist = { name, paths ->
                    if (!viewModel.musicController.canCreatePlaylist()) {
                        viewModel.showSnackbar("Free accounts can have up to ${com.example.data.vip.VipConstants.FREE_MAX_MUSIC_PLAYLISTS} playlists. Become a VIP Member for extended playlists.")
                        onSetActiveToolId("subscription_page")
                    } else {
                        viewModel.musicController.createPlaylist(name, paths)
                    }
                },
                onRenamePlaylist = { id, newName -> viewModel.musicController.renamePlaylist(id, newName) },
                onDeletePlaylist = { id -> viewModel.musicController.deletePlaylist(id) },
                onAddTrackToPlaylist = { pid, path -> viewModel.musicController.addTrackToPlaylist(pid, path) },
                onRemoveTrackFromPlaylist = { pid, path -> viewModel.musicController.removeTrackFromPlaylist(pid, path) },
                onMoveTrackInPlaylist = { pid, from, to -> viewModel.musicController.moveTrackInPlaylist(pid, from, to) },
                onClearRecentlyPlayed = { viewModel.musicController.clearRecentlyPlayed() },
                onUpdateSettings = { transform -> viewModel.musicController.updateSettings(transform) },
                onSetSleepTimer = { mins -> viewModel.musicController.startSleepTimer(mins) },
                onCancelSleepTimer = { viewModel.musicController.cancelSleepTimer() },
                onRefreshConnections = { viewModel.musicController.refreshAudioConnectionStatus() },
                onClearMusicCache = { viewModel.musicController.clearMusicCache() },
                onCheckUpdates = { viewModel.musicController.checkForUpdates() },
                onOpenFullPlayer = { viewModel.musicController.openFullPlayer() },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                externalSearchQuery = searchQuery,
                onClearExternalSearch = { viewModel.clearSearchQuery() },
                onSectionChanged = onSetMusicActiveSection,
                onRequestPermissions = onRequestMusicPermissions,
                onOpenAppSettings = {
                    try {
                        context.startActivity(com.example.util.StoragePermissionHelper.createAppDetailsSettingsIntent(context))
                    } catch (_: Exception) {
                        viewModel.showSnackbar(context.getString(R.string.msg_unable_open_app_settings))
                    }
                },
                onRefreshLibrary = {
                    viewModel.musicController.refreshLibrary(showLoading = true)
                }
            )
        }

        "gallery", "quick_photos" -> {
            GalleryScreen(
                state = galleryUiState,
                onBack = {
                    onClearGalleryInitialPath()
                    onSetActiveToolId(null)
                },
                onRefresh = { viewModel.galleryController.refresh(showIndicator = true) },
                onToggleFavorite = { img -> viewModel.galleryController.toggleFavorite(img) },
                onShareImages = { images -> launchUnifiedShare(images.map { it.toFileItem() }) },
                onDeleteImages = { images -> viewModel.deleteGalleryImages(images) },
                onResolveImageInfo = { img -> viewModel.galleryController.resolveImageInfo(img) },
                onRequestPermissions = onRequestGalleryPermissions,
                onOpenAppSettings = {
                    try {
                        context.startActivity(com.example.util.StoragePermissionHelper.createAppDetailsSettingsIntent(context))
                    } catch (_: Exception) {
                        viewModel.showSnackbar(context.getString(R.string.msg_unable_open_app_settings))
                    }
                },
                initialImagePath = activeGalleryInitialPath,
                applySystemBarInsets = false,
                useTransparentBackground = true,
                externalSearchQuery = searchQuery,
                onClearExternalSearch = { viewModel.clearSearchQuery() },
                onOpenWithImage = { img ->
                    openWithExternalApp(img.name, img.path, img.contentUriString, img.mimeType)
                }
            )
        }

        "video_lecture" -> {
            val videos = allIndexedOrLoadedFiles.filter { it.category == FileCategory.VIDEOS }
            VideoLecturePage(
                videoFile = videos.firstOrNull(),
                allVideos = videos,
                onExportNotes = { name, content -> viewModel.exportTextReportOp(name, content, false) },
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) }
            )
        }

        "pdf_tools" -> {
            val pdfs = allIndexedOrLoadedFiles.filter {
                !it.isDirectory && (it.extension.equals("pdf", true) || it.category == FileCategory.PDF)
            }
            PdfToolsPage(
                allPdfs = pdfs,
                onMerge = { list, name -> viewModel.mergePdfsOp(list, name) },
                onSplit = { file, name, range -> viewModel.splitPdfOp(file, name, range) },
                onCompress = { file -> viewModel.compressPdfOp(file) },
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                initialBrowsePath = currentPath,
                quickFolders = viewModel.getLabeledQuickDestinationFolders(),
                listDirectoryItems = { path -> viewModel.listBrowseItemsForZipTool(path) },
                listSubdirectories = { path -> viewModel.listSubdirectories(path) },
                onCreateFolder = { parent, name -> viewModel.createFolderAndReturnSuccess(parent, name) },
                onMergeToDir = { list, name, dir -> viewModel.mergePdfsOp(list, name, dir) },
                onSplitToDir = { file, name, range, dir -> viewModel.splitPdfOp(file, name, range, dir) },
                onCompressToDir = { file, dir -> viewModel.compressPdfOp(file, outputDirectoryPath = dir) }
            )
        }

        "compress_zip", "extract_archive" -> {
            ZipToolScreen(
                initialTab = if (toolId == "extract_archive") 1 else 0,
                zipFiles = zipFiles,
                initialBrowsePath = currentPath,
                quickFolders = viewModel.getLabeledQuickDestinationFolders(),
                listDirectoryItems = { path -> viewModel.listBrowseItemsForZipTool(path) },
                listSubdirectories = { path -> viewModel.listSubdirectories(path) },
                onCreateFolder = { parent, name -> viewModel.createFolderAndReturnSuccess(parent, name) },
                onCreateZip = { sources, destDir, name, pw, level, policy ->
                    viewModel.createZipToDestination(sources, destDir, name, pw, level, policy)
                },
                onInspectZip = { file, pw -> viewModel.inspectZipOp(file, pw) },
                onExtractZip = { archive, destDir, createSub, pw, policy ->
                    viewModel.extractZipToDestination(archive, destDir, createSub, pw, policy)
                },
                onRenameZip = { item, newName -> viewModel.renameZipFile(item, newName) },
                onShareZip = { item -> launchUnifiedShare(listOf(item)) },
                onDeleteZip = { item -> viewModel.deleteZipFilePermanently(item) },
                archiveProgress = archiveProgress,
                onRefreshZipList = { viewModel.refreshZipFilesList() },
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                externalSearchQuery = searchQuery,
                externalTypeFilter = searchTypeFilter,
                onClearExternalSearch = { viewModel.clearSearchQuery() },
                onActiveTabChanged = onSetZipActiveTab
            )
        }

        "file_converter" -> {
            PremiumConverterScreen(
                allFiles = allIndexedOrLoadedFiles,
                isLoading = scanState.isScanning,
                onEnsureFilesLoaded = {
                    viewModel.refreshStorage()
                    viewModel.triggerFullStorageScan(quiet = true)
                },
                onConvertFile = { file, fmt, subdir -> viewModel.convertFileOp(file, fmt, subdir) },
                onOpenFile = { outFile -> openFileItem(viewModel.toFileItem(outFile)) },
                onLocateFile = { outFile ->
                    val targetDir = outFile.parentFile?.absolutePath
                        ?: com.example.data.local.LinkupStorageManager.getSubfolder(
                            context,
                            com.example.data.local.LinkupFolderCategory.CONVERTED
                        ).absolutePath
                    viewModel.loadDirectory(targetDir)
                    onSetActiveToolId(null)
                    viewModel.selectTab(1)
                },
                onFilesChanged = {
                    viewModel.refreshStorage()
                    viewModel.galleryController.refresh(false)
                    viewModel.videoController.refreshLibrary(false)
                    viewModel.musicController.refreshLibrary(false)
                },
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) }
            )
        }

        "image_editor" -> {
            val images = allIndexedOrLoadedFiles.filter { it.category == FileCategory.IMAGES }
            ImageEditorPage(
                allImages = images,
                onSaveImage = { file, config, name, conflictAction ->
                    viewModel.processImageOp(file, config, name, conflictAction)
                },
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) }
            )
        }

        "text_editor" -> {
            val targetFile = activeTextEditorFile
            var loadedContent by remember(targetFile?.path) { mutableStateOf("") }
            var isLoadingFile by remember(targetFile?.path) { mutableStateOf(targetFile != null) }
            var loadError by remember(targetFile?.path) { mutableStateOf<String?>(null) }
            var retryNonce by remember(targetFile?.path) { mutableIntStateOf(0) }

            LaunchedEffect(targetFile?.path, retryNonce) {
                if (targetFile == null) {
                    loadedContent = ""
                    loadError = null
                    isLoadingFile = false
                    return@LaunchedEffect
                }
                isLoadingFile = true
                loadError = null
                val readResult = withContext(Dispatchers.IO) {
                    com.example.util.SafeTextLoader.readBoundedText(File(targetFile.path))
                }
                if (readResult.errorMessage != null) {
                    loadError = readResult.errorMessage
                } else {
                    loadedContent = readResult.text
                    if (readResult.truncated) {
                        viewModel.showSnackbar("File truncated to 512 KB for safe editing.")
                    }
                }
                isLoadingFile = false
            }

            when {
                isLoadingFile -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text("Opening file...", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                loadError != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Could not open file",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = loadError.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Button(onClick = { retryNonce++ }) {
                                Text("Retry")
                            }
                            OutlinedButton(
                                onClick = {
                                    viewModel.closeTextEditor()
                                    onSetActiveToolId(null)
                                }
                            ) {
                                Text("Go Back")
                            }
                        }
                    }
                }
                else -> {
                    TextEditorPage(
                        fileItem = targetFile,
                        initialContent = loadedContent,
                        onSave = { existing, name, content, conflictAction ->
                            viewModel.saveTextDocumentOp(existing, name, content, conflictAction)
                        },
                        onBack = {
                            viewModel.closeTextEditor()
                            onSetActiveToolId(null)
                        },
                        onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                    )
                }
            }
        }

        "storage_analyzer" -> {
            val selectedDevice = storageDevices.firstOrNull { it.source == managedStorageSource }
            val selectedCloudAccount = if (managedStorageSource == StorageSource.GOOGLE_DRIVE) {
                cloudAccounts.firstOrNull { acc ->
                    if (!managedCloudAccountId.isNullOrBlank()) acc.id == managedCloudAccountId
                    else acc.provider == com.example.data.cloud.CloudProvider.GOOGLE_DRIVE
                }
            } else {
                null
            }
            val (sourceBreakdown, sourceStats) = viewModel.getStorageBreakdownAndStatsFor(
                source = managedStorageSource,
                device = selectedDevice
            )
            StorageAnalyzerPage(
                managedSource = managedStorageSource,
                breakdown = sourceBreakdown,
                storageDevice = selectedDevice,
                dashboardStats = sourceStats,
                scanState = scanState,
                onRescan = { viewModel.manualRescan() },
                onCleanCache = { viewModel.cleanJunkCache() },
                onBack = {
                    viewModel.closeStorageAnalyzer()
                    onSetActiveToolId(null)
                },
                hasStoragePermission = permissionStatus.hasAnyAccess,
                onRequestStoragePermission = requestStorageAccess,
                currentPath = currentPath,
                files = filesInCurrentDir,
                onNavigateToFolder = { path -> viewModel.loadDirectory(path) },
                onNavigateUp = { viewModel.navigateUp() },
                onFileClick = openFileItem,
                onFileFavoriteToggle = { file -> viewModel.toggleFavorite(file) },
                onFileMoreClick = onFileMoreClick,
                onCreateFolder = { name -> viewModel.createFolder(name) },
                onOpenFullBrowser = {
                    viewModel.setSource(managedStorageSource)
                    onSetActiveToolId(null)
                    viewModel.selectTab(1)
                },
                cloudAccount = selectedCloudAccount,
                cloudBrowserState = cloudBrowserState,
                cloudTransfers = cloudTransfers,
                onNavigateIntoCloudFolder = { folder -> viewModel.cloudController.navigateIntoFolder(folder) },
                onNavigateBackCloudFolder = { viewModel.cloudController.navigateBackFolder() },
                onNavigateToCloudBreadcrumb = { idx -> viewModel.cloudController.navigateToBreadcrumb(idx) },
                onRefreshCloudFolder = { viewModel.cloudController.refreshCurrentFolder() },
                onReconnectCloudAccount = { acc -> launchGoogleDriveSignIn(acc.emailOrUsername, acc.id) },
                onOpenCloudFile = { item ->
                    viewModel.cloudController.prepareLocalCopyForOpenOrShare(item) { localCopy ->
                        openFileItem(localCopy)
                    }
                },
                onDownloadCloudFile = { item -> viewModel.cloudController.downloadCloudFile(item) },
                onShareCloudFile = { item ->
                    viewModel.cloudController.prepareLocalCopyForOpenOrShare(item) { localCopy ->
                        launchUnifiedShare(listOf(localCopy))
                    }
                },
                onUploadCloudUri = { accountId, uri, folderId ->
                    viewModel.cloudController.uploadUriToCloud(accountId, uri, folderId)
                },
                onCreateCloudFolder = { name -> viewModel.cloudController.createFolder(name) },
                onRenameCloudItem = { item, newName -> viewModel.cloudController.renameItem(item, newName) },
                onMoveCloudItem = { item, targetFolder -> viewModel.cloudController.moveItem(item, targetFolder) },
                onCopyCloudItem = { item, targetFolder -> viewModel.cloudController.copyItem(item, targetFolder) },
                onDeleteCloudItem = { item -> viewModel.cloudController.deleteItem(item) },
                onListCloudSubfoldersForPicker = { accountId, folderId ->
                    viewModel.cloudController.listSubfoldersForPicker(accountId, folderId)
                },
                onCancelCloudTransfer = { workId -> viewModel.cloudController.cancelTransfer(workId) },
                onDismissCloudTransfer = { workId -> viewModel.cloudController.dismissCompletedTransfer(workId) },
                onOpenCloudHub = {
                    viewModel.cloudController.closeBrowser()
                    onSetActiveToolId("quick_cloud_storage")
                },
                externalSearchQuery = searchQuery,
                externalTypeFilter = searchTypeFilter,
                onClearExternalSearch = { viewModel.clearSearchQuery() }
            )
        }

        "large_files", "discovery_large_files",
        "clean_duplicates", "discovery_duplicates",
        "discovery_empty_folders",
        "discovery_old_downloads",
        "discovery_recently_modified" -> {
            DiscoveryToolRoute(
                toolId = toolId,
                viewModel = viewModel,
                hasStoragePermission = permissionStatus.hasAnyAccess,
                requestStorageAccess = requestStorageAccess,
                openFileItem = openFileItem,
                onShareFiles = launchUnifiedShare,
                searchQuery = searchQuery,
                searchTypeFilter = searchTypeFilter,
                onNavigateToFolder = { path ->
                    viewModel.loadDirectory(path)
                    onSetActiveToolId(null)
                    viewModel.selectTab(1)
                },
                onBack = { onSetActiveToolId(null) }
            )
        }

        "storage_cleaner" -> {
            CleanerUtilityPage(
                allFiles = allIndexedOrLoadedFiles,
                onDeleteFiles = { filesToDelete -> viewModel.moveFilesToTrash(filesToDelete) },
                onBack = { onSetActiveToolId(null) },
                onScanDuplicates = { viewModel.findDuplicateGroupsOp() },
                onOpenFile = openFileItem,
                externalSearchQuery = searchQuery,
                externalTypeFilter = searchTypeFilter,
                onClearExternalSearch = { viewModel.clearSearchQuery() }
            )
        }

        "all_tools" -> {
            AllToolsHubPage(
                onCleanDuplicates = { onSetActiveToolId("clean_duplicates") },
                onCleanEmptyFolders = { viewModel.cleanEmptyFolders() },
                onBatchRename = { onSetActiveToolId("batch_file_studio") },
                onCalculateChecksum = { onSetActiveToolId("file_integrity") },
                onBack = { onSetActiveToolId(null) }
            )
        }

        "private_vault" -> {
            if (!appSettings.privateVaultEnabled) {
                LaunchedEffect(Unit) {
                    viewModel.showSnackbar(context.getString(R.string.msg_private_vault_disabled))
                    onSetActiveToolId(null)
                }
            } else {
                LinkUpVaultContainer(
                    availableFiles = allIndexedOrLoadedFiles,
                    vaultManager = viewModel.vaultManager,
                    vaultRepository = viewModel.secureVaultRepository,
                    onBackToTools = {
                        viewModel.closeVaultDialog()
                        onSetActiveToolId(null)
                    },
                    onOpenPremiumPaywall = { viewModel.openPremium() },
                    onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                    externalSearchQuery = searchQuery,
                    externalTypeFilter = searchTypeFilter,
                    onClearExternalSearch = { viewModel.clearSearchQuery() },
                    onModeChanged = onSetVaultMode
                )
            }
        }

        "app_lock" -> if (!isPremiumActive) {
            LinkUpSubscriptionPage(
                vaultManager = viewModel.vaultManager,
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) }
            )
        } else {
            AppLockPage(
                isAppLockEnabled = appSettings.appLockEnabled,
                isFingerprintEnabled = appSettings.fingerprintEnabled,
                isFaceEnabled = appSettings.faceEnabled,
                autoLockTimeoutMs = appSettings.autoLockTimeoutMs,
                onToggleAppLock = { enable ->
                    viewModel.setAppLockEnabled(enable)
                    viewModel.showSnackbar(context.getString(if (enable) R.string.msg_applock_activated else R.string.msg_applock_deactivated))
                },
                onToggleFingerprint = { enabled ->
                    viewModel.setFingerprintEnabled(enabled)
                    viewModel.showSnackbar(context.getString(if (enabled) R.string.msg_fingerprint_enabled else R.string.msg_fingerprint_disabled))
                },
                onToggleFace = { enabled ->
                    viewModel.setFaceEnabled(enabled)
                    viewModel.showSnackbar(context.getString(if (enabled) R.string.msg_face_enabled else R.string.msg_face_disabled))
                },
                onAutoLockTimeoutChange = { ms -> viewModel.setAutoLockTimeoutMs(ms) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                onBack = { onSetActiveToolId(null) }
            )
        }

        "secure_transfer" -> {
            SecureTransferPage(
                allFiles = allIndexedOrLoadedFiles,
                onCreateEncryptedArchive = { list, name, pw -> viewModel.compressToZipOp(list, name, pw) },
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                externalSearchQuery = searchQuery,
                externalTypeFilter = searchTypeFilter,
                onClearExternalSearch = { viewModel.clearSearchQuery() }
            )
        }

        "hidden_files" -> {
            HiddenFilesPage(
                hiddenRecords = hiddenItems,
                quickFolders = viewModel.getLabeledQuickDestinationFolders(),
                listSubdirectories = { path -> viewModel.listSubdirectories(path) },
                onCreateFolder = { parent, name -> viewModel.createFolderAndReturnSuccess(parent, name) },
                onOpenRecord = { rec ->
                    if (!viewModel.vaultManager.isPremiumActive()) {
                        onSetActiveToolId("subscription_page")
                    } else {
                        openFileItem(rec.toFileItem())
                    }
                },
                onUnhideRecord = { rec ->
                    if (!viewModel.vaultManager.isPremiumActive()) {
                        onSetActiveToolId("subscription_page")
                    } else {
                        viewModel.unhideItem(rec)
                    }
                },
                onRenameRecord = { rec, newName ->
                    if (!viewModel.vaultManager.isPremiumActive()) {
                        onSetActiveToolId("subscription_page")
                    } else {
                        viewModel.renameHiddenItem(rec, newName)
                    }
                },
                onMoveRecord = { rec, targetDir, keepHidden ->
                    if (!viewModel.vaultManager.isPremiumActive()) {
                        onSetActiveToolId("subscription_page")
                    } else {
                        viewModel.moveHiddenItem(rec, targetDir, keepHidden)
                    }
                },
                onShareRecord = { rec ->
                    if (!viewModel.vaultManager.isPremiumActive()) {
                        onSetActiveToolId("subscription_page")
                    } else {
                        launchUnifiedShare(listOf(rec.toFileItem()))
                    }
                },
                onDeleteRecord = { rec ->
                    if (!viewModel.vaultManager.isPremiumActive()) {
                        onSetActiveToolId("subscription_page")
                    } else {
                        viewModel.deleteHiddenItemPermanently(rec)
                    }
                },
                listFolderChildren = { rec -> viewModel.listHiddenFolderChildren(rec) },
                onBack = { onSetActiveToolId(null) },
                externalSearchQuery = searchQuery,
                externalTypeFilter = searchTypeFilter,
                onClearExternalSearch = { viewModel.clearSearchQuery() },
                hasStoragePermission = permissionStatus.hasAnyAccess || viewModel.hasStoragePermission(),
                onRequestStoragePermission = requestStorageAccess,
                isScanning = isScanningHiddenItems,
                onScanHiddenItems = { viewModel.scanHiddenItems() },
                isPremiumActive = isPremiumActive,
                onOpenPremiumPaywall = { onSetActiveToolId("subscription_page") }
            )
        }
    }
}

@Composable
private fun PremiumAndStudioToolRoute(
    toolId: String,
    viewModel: LinkUpViewModel,
    allIndexedOrLoadedFiles: List<FileItem>,
    isPremiumActive: Boolean,
    focusedTaskIdForScreen: Long?,
    initialTasksCategoryForScreen: TaskCategoryTab?,
    focusedNoteIdForScreen: Long? = null,
    openNewBlockNoteForScreen: Boolean = false,
    stagedShareFiles: List<FileItem>,
    stagedShareMode: TransferMode,
    stagedShareRequestKey: Long,
    onSetActiveToolId: (String?) -> Unit,
    onClearLauncherShortcutSession: () -> Unit,
    onSetShareDestination: (ShareScreenDestination) -> Unit,
    onSetVaultMode: (VaultScreenMode) -> Unit,
    onSetBlockNoteScreen: (BlockNoteScreen) -> Unit,
    onSetArchiveManagerMode: (ArchiveMode) -> Unit,
    onClearFocusedTaskId: () -> Unit,
    onClearInitialTasksCategory: () -> Unit,
    onClearFocusedNoteId: () -> Unit = {},
    onClearOpenNewBlockNote: () -> Unit = {},
    requestStorageAccess: () -> Unit,
    openFileItem: (FileItem) -> Unit,
    onNoteEditorFullScreenChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val currentPath by viewModel.currentPath.collectAsState()
    val storageDevices by viewModel.storageDevices.collectAsState()
    val externalAccounts by viewModel.externalAccounts.collectAsState()
    val allTasks by viewModel.allTasks.collectAsState()
    val appSettings by viewModel.appSettings.collectAsState()
    val scanState by viewModel.scanState.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val searchTypeFilter by viewModel.searchTypeFilter.collectAsState()

    when (toolId) {
        "advanced_transfer" -> AdvancedTransferPage(
            onOpenNearbyDiscovery = { onSetActiveToolId("nearby_devices") },
            onOpenProtectedShare = { onSetActiveToolId("secure_transfer") },
            onOpenSystemShare = { onSetActiveToolId("share_anything") },
            onOpenWifiTransfer = { onSetActiveToolId("premium_wifi_transfer") },
            onBack = { onSetActiveToolId(null) }
        )

        "batch_operations" -> BatchOperationsPage(
            onOpenBatchStudio = { onSetActiveToolId("batch_file_studio") },
            onOpenZipCompress = { onSetActiveToolId("compress_zip") },
            onOpenDuplicateCleaner = { onSetActiveToolId("clean_duplicates") },
            onCleanEmptyFolders = { viewModel.cleanEmptyFolders() },
            onBack = { onSetActiveToolId(null) }
        )

        "premium" -> PremiumDashboardPage(
            currentTier = if (isPremiumActive) com.example.data.model.SubscriptionTier.VIP
            else if (viewModel.vaultManager.isSubscriptionExpired()) com.example.data.model.SubscriptionTier.EXPIRED
            else com.example.data.model.SubscriptionTier.FREE,
            onOpenTool = { id -> onSetActiveToolId(id) },
            onManageSubscription = { viewModel.openPremium() },
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
        )

        "cast_tool", "cast" -> if (!isPremiumActive) {
            LinkUpSubscriptionPage(
                vaultManager = viewModel.vaultManager,
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) }
            )
        } else {
            val videoUiState by viewModel.videoUiState.collectAsState()
            val galleryUiState by viewModel.galleryUiState.collectAsState()
            val musicState by viewModel.musicState.collectAsState()
            LaunchedEffect(Unit) {
                if (videoUiState.allVideos.isEmpty()) {
                    viewModel.videoController.refreshLibrary(false)
                }
                if (galleryUiState.allImages.isEmpty()) {
                    viewModel.galleryController.refresh(false)
                }
                if (musicState.allTracks.isEmpty()) {
                    viewModel.musicController.refreshLibrary(false)
                }
            }
            CastToolScreen(
                videos = videoUiState.allVideos,
                pictures = galleryUiState.allImages,
                musicTracks = musicState.allTracks,
                isVipAllowed = { viewModel.vaultManager.isPremiumActive() },
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) }
            )
        }

        "premium_converter", "media_converter" -> if (!isPremiumActive) {
            LinkUpSubscriptionPage(
                vaultManager = viewModel.vaultManager,
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) }
            )
        } else {
            PremiumConverterScreen(
                allFiles = allIndexedOrLoadedFiles,
                isLoading = scanState.isScanning,
                onEnsureFilesLoaded = {
                    viewModel.refreshStorage()
                    viewModel.triggerFullStorageScan(quiet = true)
                },
                onConvertFile = { file, fmt, subdir -> viewModel.convertFileOp(file, fmt, subdir) },
                onOpenFile = { outFile -> openFileItem(viewModel.toFileItem(outFile)) },
                onLocateFile = { outFile ->
                    val targetDir = outFile.parentFile?.absolutePath
                        ?: com.example.data.local.LinkupStorageManager.getSubfolder(
                            context,
                            com.example.data.local.LinkupFolderCategory.CONVERTED
                        ).absolutePath
                    viewModel.loadDirectory(targetDir)
                    onSetActiveToolId(null)
                    viewModel.selectTab(1)
                },
                onFilesChanged = {
                    viewModel.refreshStorage()
                    viewModel.galleryController.refresh(false)
                    viewModel.videoController.refreshLibrary(false)
                    viewModel.musicController.refreshLibrary(false)
                },
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) }
            )
        }

        "premium_wifi_transfer" -> PremiumWifiTransferScreen(
            allFiles = allIndexedOrLoadedFiles,
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
        )

        "remote_sharing", "secure_sharing" -> {
            val remoteStagedItems = remember(stagedShareFiles, stagedShareMode, stagedShareRequestKey) {
                if (stagedShareMode == TransferMode.REMOTE_SECURE) stagedShareFiles else emptyList()
            }
            RemoteShareScreen(
                onBack = { onSetActiveToolId(null) },
                onFilesChanged = {
                    viewModel.refreshStorage()
                    viewModel.galleryController.refresh(false)
                    viewModel.videoController.refreshLibrary(false)
                },
                onOpenFolder = { folderPath ->
                    viewModel.loadDirectory(folderPath)
                    onSetActiveToolId(null)
                    viewModel.selectTab(1)
                },
                initialStagedFileItems = remoteStagedItems,
                initialStage = RemoteShareStage.SENDER_SELECT
            )
        }

        "batch_file_studio" -> BatchFileStudioScreen(
            allFiles = allIndexedOrLoadedFiles,
            onBatchRename = { items, find, repl, pre, suf, seq ->
                viewModel.batchRenameDetailedOp(items, find, repl, pre, suf, seq)
            },
            onBatchMoveOrCopy = { items, folder, move ->
                viewModel.batchCopyOrMoveOp(items, folder, move)
            },
            onBatchOrganize = { items -> viewModel.batchOrganizeByCategoryOp(items) },
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
            externalSearchQuery = searchQuery,
            externalTypeFilter = searchTypeFilter,
            onClearExternalSearch = { viewModel.clearSearchQuery() }
        )

        "pdf_professional", "document_studio" -> PdfProfessionalScreen(
            allFiles = allIndexedOrLoadedFiles,
            onInspectPdf = { file -> viewModel.inspectPdfOp(file) },
            onMergePdfs = { list, name -> viewModel.mergePdfsOp(list, name) },
            onSplitPdf = { file, name, range -> viewModel.splitPdfOp(file, name, range) },
            onCompressPdf = { file, quality, maxDim, out -> viewModel.compressPdfOp(file, quality, maxDim, out) },
            onRotatePdf = { file, degrees, range, out -> viewModel.rotatePdfOp(file, degrees, range, out) },
            onWatermarkPdf = { file, text, out -> viewModel.watermarkPdfOp(file, text, out) },
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
            initialBrowsePath = currentPath,
            quickFolders = viewModel.getLabeledQuickDestinationFolders(),
            listDirectoryItems = { path -> viewModel.listBrowseItemsForZipTool(path) },
            listSubdirectories = { path -> viewModel.listSubdirectories(path) },
            onCreateFolder = { parent, name -> viewModel.createFolderAndReturnSuccess(parent, name) },
            onMergePdfsToDir = { list, name, dir -> viewModel.mergePdfsOp(list, name, dir) },
            onSplitPdfToDir = { file, name, range, dir -> viewModel.splitPdfOp(file, name, range, dir) },
            onCompressPdfToDir = { file, quality, maxDim, out, dir -> viewModel.compressPdfOp(file, quality, maxDim, out, dir) },
            onRotatePdfToDir = { file, degrees, range, out, dir -> viewModel.rotatePdfOp(file, degrees, range, out, dir) },
            onWatermarkPdfToDir = { file, text, out, dir -> viewModel.watermarkPdfOp(file, text, out, dir) }
        )

        "image_studio", "smart_photo_studio" -> {
            val images = allIndexedOrLoadedFiles.filter { it.category == FileCategory.IMAGES }
            ImageStudioScreen(
                allFiles = images,
                onInspectImage = { file -> viewModel.inspectImageOp(file) },
                onSaveImage = { file, config, out -> viewModel.processImageOp(file, config, out) },
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) }
            )
        }

        "audio_video_studio" -> {
            val media = allIndexedOrLoadedFiles.filter {
                it.category == FileCategory.VIDEOS || it.category == FileCategory.AUDIO
            }
            AudioVideoStudioScreen(
                allFiles = media,
                onInspectVideo = { file -> viewModel.inspectVideoOp(file) },
                onInspectAudio = { file -> viewModel.inspectAudioOp(file) },
                onExtractAudio = { file -> viewModel.extractAudioFromVideoOp(file) },
                onTrimVideo = { file, startMs, endMs -> viewModel.trimVideoOp(file, startMs, endMs) },
                onExtractThumbnail = { file, tsMs -> viewModel.extractVideoThumbnailOp(file, tsMs) },
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) }
            )
        }

        "advanced_storage_analyzer", "smart_cleanup", "storage_intelligence" -> AdvancedStorageAnalyzerScreen(
            devices = storageDevices,
            allFiles = allIndexedOrLoadedFiles,
            categorySizes = viewModel.getCategoryStorageBreakdown(),
            onRescan = { viewModel.manualRescan() },
            onScanDuplicates = { viewModel.findDuplicateGroupsOp() },
            onDeleteFiles = { filesToDelete -> viewModel.moveFilesToTrash(filesToDelete) },
            onOpenFile = openFileItem,
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
        )

        "private_vault_plus" -> LinkUpVaultContainer(
            availableFiles = allIndexedOrLoadedFiles,
            vaultManager = viewModel.vaultManager,
            vaultRepository = viewModel.secureVaultRepository,
            onBackToTools = { onSetActiveToolId(null) },
            onOpenPremiumPaywall = { viewModel.openPremium() },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
            externalSearchQuery = searchQuery,
            externalTypeFilter = searchTypeFilter,
            onClearExternalSearch = { viewModel.clearSearchQuery() },
            onModeChanged = onSetVaultMode
        )

        "cloud_backup_sync", "cloud_transfer" -> CloudBackupSyncScreen(
            storageRootPath = viewModel.fileRepository.getRootPath(),
            externalAccounts = externalAccounts,
            onCreateBackupArchive = { paths, name, pw -> viewModel.createLocalBackupZipOp(paths, name, pw) },
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
        )

        "advanced_archive_manager", "archive_master" -> AdvancedArchiveManagerScreen(
            allFiles = allIndexedOrLoadedFiles,
            onCompress = { list, name, pw, level -> viewModel.compressToZipOp(list, name, pw, level) },
            onExtract = { file, pw -> viewModel.extractZipOp(file, pw) },
            onInspectZip = { file, pw -> viewModel.inspectZipOp(file, pw) },
            onVerifyZip = { file, pw -> viewModel.verifyArchiveOp(file, pw) },
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
            externalSearchQuery = searchQuery,
            externalTypeFilter = searchTypeFilter,
            onClearExternalSearch = { viewModel.clearSearchQuery() },
            onModeChanged = onSetArchiveManagerMode
        )

        "ai_file_assistant", "ai_assistant" -> AiFileAssistantScreen(
            allFiles = allIndexedOrLoadedFiles,
            onAskAi = { query, attached -> viewModel.runLocalAiAssistantOp(query, attached) },
            onApplyOrganization = { files -> viewModel.batchOrganizeByCategoryOp(files) },
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
        )

        "scan_convert", "scan_pictures" -> ScanConvertScreen(
            allFiles = allIndexedOrLoadedFiles,
            isPremiumActive = viewModel.vaultManager.isPremiumActive(),
            onOpenPremiumPaywall = { onSetActiveToolId("subscription_page") },
            onImagesToPdf = { imgs, outName -> viewModel.imagesToPdfOp(imgs, outName) },
            onTextToPdf = { title, body, outName -> viewModel.textToPdfOp(title, body, outName) },
            onExtractPdfText = { file, pageOneBased -> viewModel.extractPdfTextOp(file, pageOneBased) },
            onExportText = { name, content -> viewModel.exportTextReportOp(name, content, false) },
            onProcessImage = { file, config, outName -> viewModel.processImageOp(file, config, outName) },
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
        )

        "crypted" -> com.example.crypted.ui.CryptedScreen(
            isPremiumActive = viewModel.vaultManager.isPremiumActive(),
            stealthPrivacyMode = appSettings.stealthPrivacyMode,
            onOpenSubscription = { onSetActiveToolId("subscription_page") },
            onBack = { onSetActiveToolId(null) },
            onFilesChanged = {
                viewModel.refreshStorage(force = true)
                viewModel.refreshRecentFiles()
                viewModel.refreshDownloadsDirectory()
                viewModel.refreshDocumentsIfNeeded()
                viewModel.refreshExploreStorageInsights()
            },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
        )

        "block_note", "digital_notes", "notes" -> DigitalNotesScreen(
            noteRepository = viewModel.noteRepository,
            isPremiumActive = isPremiumActive,
            onOpenPremiumPaywall = { onSetActiveToolId("subscription_page") },
            initialNoteId = focusedNoteIdForScreen,
            onConsumeInitialNoteId = onClearFocusedNoteId,
            openNewNote = openNewBlockNoteForScreen,
            onConsumeOpenNewNote = onClearOpenNewBlockNote,
            onBack = {
                onClearFocusedNoteId()
                onClearOpenNewBlockNote()
                onSetActiveToolId(null)
            },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
            externalSearchQuery = searchQuery,
            onClearExternalSearch = { viewModel.clearSearchQuery() },
            onScreenChanged = onSetBlockNoteScreen,
            onFullScreenChanged = onNoteEditorFullScreenChanged
        )

        "tasks_tool", "tasks" -> TasksToolRoute(
            viewModel = viewModel,
            tasks = allTasks,
            focusedTaskId = focusedTaskIdForScreen,
            onConsumeFocusedTask = onClearFocusedTaskId,
            initialCategory = initialTasksCategoryForScreen,
            onConsumeInitialCategory = onClearInitialTasksCategory,
            searchQuery = searchQuery,
            isPremiumActive = isPremiumActive,
            onOpenPremiumPaywall = { onSetActiveToolId("subscription_page") },
            onBack = {
                onClearFocusedTaskId()
                onClearInitialTasksCategory()
                onSetActiveToolId(null)
            }
        )

        "account_profile", "user_profile" -> AccountProfilePage(
            vaultManager = viewModel.vaultManager,
            storageDevices = storageDevices,
            categoryBreakdown = viewModel.getCategoryStorageBreakdown(),
            onCleanCache = { viewModel.cleanJunkCache() },
            onOpenStorageAnalyzer = {
                viewModel.selectManagedStorage(StorageSource.LOCAL)
                onSetActiveToolId("storage_analyzer")
            },
            onOpenPremium = { onSetActiveToolId("subscription_page") },
            authManager = viewModel.authManager,
            onOpenLogin = {
                onSetActiveToolId(null)
                onClearLauncherShortcutSession()
                viewModel.selectTab(2)
                viewModel.authManager.exitGuestToLogin()
            },
            onOpenSignUp = {
                onSetActiveToolId(null)
                onClearLauncherShortcutSession()
                viewModel.selectTab(2)
                viewModel.authManager.exitGuestToLogin()
            },
            onLogout = {
                onSetActiveToolId(null)
                onClearLauncherShortcutSession()
                viewModel.closeProfile()
                viewModel.selectTab(2)
            },
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
            twoFactorEnabled = appSettings.twoFactorEnabled,
            onToggleTwoFactor = { viewModel.setTwoFactorEnabled(it) },
            connectedExternalCount = externalAccounts.size
        )

        "intro_pages", "intro", "walkthrough", "onboarding" -> IntroWalkthroughScreen(
            onCompleteIntro = {
                viewModel.authManager.setIntroCompleted(true)
                onSetActiveToolId(null)
            },
            onNavigateToAuth = {
                viewModel.authManager.setIntroCompleted(true)
                onSetActiveToolId(null)
            }
        )

        "subscription_page", "premium_subscription", "pro_subscription", "subscription", "premium_paywall" ->
            LinkUpSubscriptionPage(
                vaultManager = viewModel.vaultManager,
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) }
            )
    }
}

@Composable
private fun QuickAccessAndUtilityToolRoute(
    toolId: String,
    viewModel: LinkUpViewModel,
    allIndexedOrLoadedFiles: List<FileItem>,
    onSetActiveToolId: (String?) -> Unit,
    launchUnifiedShare: (List<FileItem>) -> Unit,
    requestStorageAccess: () -> Unit,
    openFileItem: (FileItem) -> Unit,
    openWithExternalApp: (String, String, String?, String) -> Unit,
    launchGoogleDriveSignIn: (String, String?) -> Unit,
    onPickSystemRestoreFolder: () -> Unit
) {
    val storageDevices by viewModel.storageDevices.collectAsState()
    val downloadsItems by viewModel.downloadsItems.collectAsState()
    val downloadsCurrentPath by viewModel.downloadsCurrentPath.collectAsState()
    val documentFiles by viewModel.documentFiles.collectAsState()
    val installedApps by viewModel.installedApps.collectAsState()
    val isLoadingInstalledApps by viewModel.isLoadingInstalledApps.collectAsState()
    val favoriteItems by viewModel.favoriteItems.collectAsState()
    val favoritePaths by viewModel.favoritePaths.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val recentFilesHistory by viewModel.recentFilesHistory.collectAsState()
    val recentUnmonitoredLocations by viewModel.recentUnmonitoredLocations.collectAsState()
    val recentExternalAccessLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.recentItemsTracker.onAppForegrounded()
        }
    }
    val missingLocationRestoreQueue by viewModel.missingLocationRestoreQueue.collectAsState()
    val cloudAccounts by viewModel.cloudAccounts.collectAsState()
    val cloudBrowserState by viewModel.cloudBrowserState.collectAsState()
    val cloudTransfers by viewModel.cloudTransfers.collectAsState()
    val isConnectingCloudAuth by viewModel.isConnectingCloudAuth.collectAsState()
    val cloudAuthError by viewModel.cloudAuthError.collectAsState()
    val permissionStatus by viewModel.permissionStatus.collectAsState()
    val appSettings by viewModel.appSettings.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val searchTypeFilter by viewModel.searchTypeFilter.collectAsState()

    when (toolId) {
        "file_history" -> {
            val trashList by viewModel.trashItems.collectAsState()
            FileHistoryRecoveryPage(
                trashItems = trashList,
                allFiles = allIndexedOrLoadedFiles,
                onRestoreItem = { item -> viewModel.restoreTrashItem(item) },
                onPermanentDeleteItem = { item -> viewModel.permanentlyDeleteTrashItem(item) },
                onEmptyTrash = { viewModel.emptyTrash() },
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) }
            )
        }

        "file_integrity" -> FileIntegritySecurityPage(
            allFiles = allIndexedOrLoadedFiles,
            onInspectSecurity = { file -> viewModel.inspectDeveloperFileOp(file) },
            onExportReport = { name, content, asPdf -> viewModel.exportTextReportOp(name, content, asPdf) },
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
        )

        "network_storage" -> NetworkStorageProPage(
            storageDevices = storageDevices,
            onOpenPath = { path ->
                viewModel.loadDirectory(path)
                onSetActiveToolId(null)
                viewModel.selectTab(1)
            },
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
        )

        "automation_center" -> AutomationCenterPage(
            allFiles = allIndexedOrLoadedFiles,
            onOrganizeDownloads = { files -> viewModel.batchOrganizeByCategoryOp(files) },
            onCleanEmptyFolders = { viewModel.cleanEmptyFolders() },
            onCleanJunkCache = { viewModel.cleanJunkCache() },
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
        )

        "file_comparison" -> FileComparisonPage(
            allFiles = allIndexedOrLoadedFiles,
            onCompareFiles = { a, b -> viewModel.compareFilesOp(a, b) },
            onExportReport = { name, content, asPdf -> viewModel.exportTextReportOp(name, content, asPdf) },
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
        )

        "dual_pane_explorer" -> DualPaneExplorerPage(
            onTransferBetweenPanes = { file, targetDir, move ->
                viewModel.batchCopyOrMoveOp(listOf(file), targetDir, move)
            },
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
        )

        "developer_tools" -> DeveloperToolsPage(
            allFiles = allIndexedOrLoadedFiles,
            onInspectDeveloperFile = { file -> viewModel.inspectDeveloperFileOp(file) },
            onExportReport = { name, content, asPdf -> viewModel.exportTextReportOp(name, content, asPdf) },
            onBack = { onSetActiveToolId(null) },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
        )

        "quick_applications", "applications_manager" ->
            com.example.ui.screens.apps.ApplicationsManagerScreen(
                repository = viewModel.installedAppsRepository,
                apps = installedApps,
                isLoading = isLoadingInstalledApps,
                onRefreshApps = { force -> viewModel.refreshInstalledApps(force) },
                onBack = { onSetActiveToolId(null) },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                externalSearchQuery = searchQuery,
                onClearExternalSearch = { viewModel.clearSearchQuery() }
            )

        "quick_downloads" -> {
            LaunchedEffect(permissionStatus.hasAnyAccess) {
                viewModel.refreshDownloadsDirectory()
            }
            DownloadsScreen(
                items = downloadsItems,
                rootPath = viewModel.downloadsRootPath,
                currentPath = downloadsCurrentPath.ifBlank { viewModel.downloadsRootPath },
                hasStoragePermission = permissionStatus.hasAnyAccess,
                confirmBeforeDelete = appSettings.confirmBeforeDelete,
                favoritePaths = favoritePaths,
                onRequestStoragePermission = requestStorageAccess,
                onRefresh = { viewModel.refreshDownloadsDirectory() },
                onNavigateToFolder = { path -> viewModel.loadDownloadsDirectory(path) },
                onNavigateUp = { viewModel.navigateUpDownloads() },
                onOpenItem = { file -> openFileItem(file) },
                onShareItem = { file -> launchUnifiedShare(listOf(file)) },
                onRenameItem = { file, newName -> viewModel.renameFile(file, newName) },
                onMoveItem = { file, destPath -> viewModel.moveFile(file, destPath) },
                onCopyItem = { file, destPath -> viewModel.copyFile(file, destPath) },
                onDeleteItem = { file -> viewModel.moveToTrash(file) },
                onToggleFavorite = { file -> viewModel.toggleFavorite(file) },
                getQuickFolders = { viewModel.getQuickDestinationFolders() },
                listSubdirectories = { path -> viewModel.listSubdirectories(path) },
                onCreateFolder = { parent, name -> viewModel.createFolderForPicker(parent, name) },
                onBack = { onSetActiveToolId(null) },
                externalSearchQuery = searchQuery,
                externalTypeFilter = searchTypeFilter,
                onClearExternalSearch = { viewModel.clearSearchQuery() },
                onOpenWithItem = { file ->
                    openWithExternalApp(file.name, file.path, file.contentUriString, file.mimeType)
                }
            )
        }

        "quick_documents", "documents", "documents_reader", "pdf_reader" -> {
            LaunchedEffect(permissionStatus.hasAnyAccess) {
                viewModel.refreshDocumentsIfNeeded()
            }
            DocumentsScreen(
                allDocuments = documentFiles,
                hasStoragePermission = permissionStatus.hasAnyAccess,
                confirmBeforeDelete = appSettings.confirmBeforeDelete,
                onRequestStoragePermission = requestStorageAccess,
                onOpenDocument = { doc -> openFileItem(doc) },
                onShareDocument = { doc -> launchUnifiedShare(listOf(doc)) },
                onRenameDocument = { doc, newName -> viewModel.renameFile(doc, newName) },
                onMoveDocument = { doc, destPath -> viewModel.moveFile(doc, destPath) },
                onCopyDocument = { doc, destPath -> viewModel.copyFile(doc, destPath) },
                onDeleteDocument = { doc -> viewModel.moveToTrash(doc) },
                getQuickFolders = { viewModel.getQuickDestinationFolders() },
                listSubdirectories = { path -> viewModel.listSubdirectories(path) },
                onCreateFolder = { parent, name -> viewModel.createFolderForPicker(parent, name) },
                favoritePaths = favoritePaths,
                onToggleFavorite = { doc -> viewModel.toggleFavorite(doc) },
                onBack = {
                    viewModel.closeDocumentReader()
                    onSetActiveToolId(null)
                },
                externalSearchQuery = searchQuery,
                onClearExternalSearch = { viewModel.clearSearchQuery() }
            )
        }

        "quick_trash", "trash" -> {
            val trashList by viewModel.trashItems.collectAsState()
            val accessibleFolders = remember(trashList, missingLocationRestoreQueue) {
                viewModel.getAccessibleRestoreFolders()
            }
            val safeDefaultPath = remember { viewModel.getSafeDefaultRestorePath() }
            TrashScreen(
                trashItems = trashList,
                missingLocationItems = missingLocationRestoreQueue,
                accessibleRestoreFolders = accessibleFolders,
                safeDefaultRestorePath = safeDefaultPath,
                onRestoreItem = { viewModel.restoreTrashItem(it) },
                onRestoreSelected = { viewModel.restoreSelectedTrashItems(it) },
                onPermanentDeleteItem = { viewModel.permanentlyDeleteTrashItem(it) },
                onPermanentDeleteSelected = { viewModel.permanentlyDeleteSelectedTrashItems(it) },
                onEmptyTrash = { viewModel.emptyTrash() },
                onRestoreMissingToFolder = { items, dir ->
                    viewModel.restoreMissingLocationToDirectory(items, dir)
                },
                onRestoreMissingToSafeDefault = { items ->
                    viewModel.restoreMissingLocationToSafeDefault(items)
                },
                onPickSystemRestoreFolder = onPickSystemRestoreFolder,
                onDismissMissingLocation = {
                    viewModel.dismissMissingLocationPrompt()
                },
                onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                onBack = { onSetActiveToolId(null) },
                externalSearchQuery = searchQuery,
                externalTypeFilter = searchTypeFilter,
                onClearExternalSearch = { viewModel.clearSearchQuery() }
            )
        }

        "quick_favorite", "favorites" -> FavoritesScreen(
            favoriteItems = favoriteItems,
            onOpenItem = { favItem ->
                if (!favItem.isAvailable) {
                    viewModel.showSnackbar("\"${favItem.name}\" is no longer available on this device. Remove it from Favorites or restore it first.")
                } else {
                    val asFileItem = favItem.toFileItem()
                    openFileItem(asFileItem)
                    if (favItem.isDirectory) {
                        onSetActiveToolId(null)
                    }
                }
            },
            onShareItem = { favItem ->
                when {
                    favItem.isDirectory ->
                        viewModel.showSnackbar("Folders cannot be shared directly.")
                    !favItem.isAvailable ->
                        viewModel.showSnackbar("\"${favItem.name}\" is unavailable on disk and cannot be shared.")
                    else -> launchUnifiedShare(listOf(favItem.toFileItem()))
                }
            },
            onRemoveFavorite = { favItem -> viewModel.removeFavoriteItem(favItem) },
            onRemoveSelected = { items -> viewModel.removeSelectedFavoriteItems(items) },
            onBack = { onSetActiveToolId(null) },
            externalSearchQuery = searchQuery,
            externalTypeFilter = searchTypeFilter,
            onClearExternalSearch = { viewModel.clearSearchQuery() },
            onOpenWithItem = { favItem ->
                openWithExternalApp(
                    favItem.name,
                    favItem.path,
                    null,
                    favItem.mimeType
                )
            }
        )

        "quick_cloud_storage" -> com.example.ui.screens.cloud.CloudStorageScreen(
            accounts = cloudAccounts,
            browserState = cloudBrowserState,
            activeTransfers = cloudTransfers,
            isConnectingAuth = isConnectingCloudAuth,
            authErrorMessage = cloudAuthError,
            onBackToQuickAccess = {
                viewModel.cloudController.closeBrowser()
                onSetActiveToolId(null)
            },
            onOpenAccountFolder = { account -> viewModel.cloudController.openAccountFolder(account) },
            onCloseAccountBrowser = { viewModel.cloudController.closeBrowser() },
            onNavigateIntoFolder = { folder -> viewModel.cloudController.navigateIntoFolder(folder) },
            onNavigateBackFolder = { viewModel.cloudController.navigateBackFolder() },
            onNavigateToBreadcrumb = { idx -> viewModel.cloudController.navigateToBreadcrumb(idx) },
            onRefreshCurrentFolder = { viewModel.cloudController.refreshCurrentFolder() },
            onRefreshAccount = { account -> viewModel.cloudController.refreshAccountConnection(account.id) },
            onDisconnectAccount = { account -> viewModel.cloudController.disconnectAccount(account.id) },
            onOpenCloudFile = { item ->
                viewModel.cloudController.prepareLocalCopyForOpenOrShare(item) { localCopy ->
                    openFileItem(localCopy)
                }
            },
            onDownloadCloudFile = { item -> viewModel.cloudController.downloadCloudFile(item) },
            onShareCloudFile = { item ->
                viewModel.cloudController.prepareLocalCopyForOpenOrShare(item) { localCopy ->
                    launchUnifiedShare(listOf(localCopy))
                }
            },
            onUploadSelectedUri = { accountId, uri, folderId ->
                viewModel.cloudController.uploadUriToCloud(accountId, uri, folderId)
            },
            onCreateCloudFolder = { name -> viewModel.cloudController.createFolder(name) },
            onRenameCloudItem = { item, newName -> viewModel.cloudController.renameItem(item, newName) },
            onMoveCloudItem = { item, targetFolder -> viewModel.cloudController.moveItem(item, targetFolder) },
            onCopyCloudItem = { item, targetFolder -> viewModel.cloudController.copyItem(item, targetFolder) },
            onDeleteCloudItem = { item -> viewModel.cloudController.deleteItem(item) },
            onListSubfoldersForPicker = { accountId, folderId ->
                viewModel.cloudController.listSubfoldersForPicker(accountId, folderId)
            },
            onCancelTransfer = { workId -> viewModel.cloudController.cancelTransfer(workId) },
            onDismissTransfer = { workId -> viewModel.cloudController.dismissCompletedTransfer(workId) },
            onSignInWithGoogle = launchGoogleDriveSignIn,
            onCancelGoogleAuth = { viewModel.cloudController.cancelPendingOAuth() },
            onClearAuthError = { viewModel.cloudController.clearAuthFeedback() },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
            externalSearchQuery = searchQuery,
            externalTypeFilter = searchTypeFilter,
            onClearExternalSearch = { viewModel.clearSearchQuery() }
        )

        "recent_files" -> RecentFilesScreen(
            recentEntries = recentFilesHistory,
            onBack = { onSetActiveToolId(null) },
            onOpenFile = openFileItem,
            onShareFile = { file -> launchUnifiedShare(listOf(file)) },
            onShareFiles = { files -> launchUnifiedShare(files) },
            onRenameFile = { f, n -> viewModel.renameFile(f, n) },
            onDeleteFile = { file -> viewModel.moveToTrash(file) },
            onDeleteFiles = { files -> viewModel.moveFilesToTrash(files) },
            onDeleteHistoryEntries = { keys -> viewModel.deleteRecentHistoryEntries(keys) },
            onOpenByPath = { file ->
                viewModel.openByPath(file)
                onSetActiveToolId(null)
            },
            onClearHistory = { viewModel.clearRecentHistory() },
            unmonitoredLocations = recentUnmonitoredLocations,
            onGrantExternalAccess = {
                if (!viewModel.hasStoragePermission()) {
                    requestStorageAccess()
                } else {
                    runCatching { recentExternalAccessLauncher.launch(null) }
                }
            },
            externalSearchQuery = searchQuery,
            onClearExternalSearch = { viewModel.clearSearchQuery() }
        )
    }
}

@Composable
internal fun TasksToolRoute(
    viewModel: LinkUpViewModel,
    tasks: List<TaskItem>,
    focusedTaskId: Long?,
    onConsumeFocusedTask: () -> Unit,
    initialCategory: TaskCategoryTab?,
    onConsumeInitialCategory: () -> Unit,
    searchQuery: String,
    isPremiumActive: Boolean,
    onOpenPremiumPaywall: () -> Unit,
    onBack: () -> Unit
) {
    TasksScreen(
        tasks = tasks,
        onCreateTask = { title, desc, dueAt, hasTime, priority, reminder, reminderAt, repeat ->
            viewModel.createTask(
                title = title,
                description = desc,
                dueAtMillis = dueAt,
                hasDueTime = hasTime,
                priority = priority,
                reminderEnabled = reminder,
                reminderAtMillis = reminderAt,
                repeatRule = repeat
            )
        },
        onUpdateTask = { updated -> viewModel.updateTask(updated) },
        onToggleComplete = { task -> viewModel.toggleTaskCompletion(task) },
        onDeleteTask = { task -> viewModel.deleteTask(task) },
        onBack = onBack,
        focusedTaskId = focusedTaskId,
        onConsumeFocusedTask = onConsumeFocusedTask,
        initialCategory = initialCategory,
        onConsumeInitialCategory = onConsumeInitialCategory,
        externalSearchQuery = searchQuery,
        onClearExternalSearch = { viewModel.clearSearchQuery() },
        isPremiumActive = isPremiumActive,
        onOpenPremiumPaywall = onOpenPremiumPaywall,
        onCreateTaskFull = { item ->
            viewModel.createTask(
                title = item.title,
                description = item.description,
                dueAtMillis = item.dueAtMillis,
                hasDueTime = item.hasDueTime,
                priority = item.priority,
                reminderEnabled = item.reminderEnabled,
                reminderAtMillis = item.reminderAtMillis,
                repeatRule = item.repeatRule,
                repeatIntervalDays = item.repeatIntervalDays,
                customSoundId = item.customSoundId
            )
        },
        onMoveTaskToDate = { task, targetDate ->
            viewModel.moveTaskToDate(task.id, targetDate)
        }
    )
}

@Composable
internal fun DiscoveryToolRoute(
    toolId: String,
    viewModel: LinkUpViewModel,
    hasStoragePermission: Boolean,
    requestStorageAccess: () -> Unit,
    openFileItem: (FileItem) -> Unit,
    onShareFiles: (List<FileItem>) -> Unit,
    searchQuery: String,
    searchTypeFilter: UnifiedSearchTypeFilter,
    onNavigateToFolder: (String) -> Unit,
    onBack: () -> Unit
) {
    when (toolId) {
        "large_files", "discovery_large_files" -> {
            LargeFilesDiscoveryPage(
                onLoadLargeFiles = { minBytes -> viewModel.loadLargeFilesOp(minBytes) },
                hasStoragePermission = hasStoragePermission,
                onRequestStoragePermission = requestStorageAccess,
                onOpenFile = openFileItem,
                onShareFiles = onShareFiles,
                onMoveFiles = { files, destDir ->
                    when (val res = viewModel.batchCopyOrMoveOp(files, destDir.absolutePath, move = true)) {
                        is ToolResult.Success -> {
                            viewModel.showSnackbar("Moved ${files.size} file(s) to ${destDir.name}")
                            true
                        }
                        is ToolResult.Error -> {
                            viewModel.showSnackbar(res.message)
                            false
                        }
                    }
                },
                onDeleteFiles = { filesToDelete ->
                    viewModel.moveFilesToTrash(filesToDelete)
                },
                quickFolders = viewModel.getLabeledQuickDestinationFolders(),
                listSubdirectories = { path -> viewModel.listSubdirectories(path) },
                onCreateFolder = { parent, name -> viewModel.createFolderAndReturnSuccess(parent, name) },
                onBack = onBack,
                externalSearchQuery = searchQuery,
                externalTypeFilter = searchTypeFilter,
                onClearExternalSearch = { viewModel.clearSearchQuery() }
            )
        }
        "clean_duplicates", "discovery_duplicates" -> {
            DuplicateFilesDiscoveryPage(
                onScanDuplicates = { viewModel.findDuplicateGroupsOp() },
                hasStoragePermission = hasStoragePermission,
                onRequestStoragePermission = requestStorageAccess,
                onOpenFile = openFileItem,
                onShareFiles = onShareFiles,
                onDeleteFiles = { filesToDelete ->
                    viewModel.moveFilesToTrash(filesToDelete)
                },
                onBack = onBack,
                externalSearchQuery = searchQuery,
                externalTypeFilter = searchTypeFilter,
                onClearExternalSearch = { viewModel.clearSearchQuery() }
            )
        }
        "discovery_empty_folders" -> {
            EmptyFoldersDiscoveryPage(
                onLoadEmptyFolders = { viewModel.loadEmptyFoldersOp() },
                onDeleteFolders = { folders -> viewModel.deleteEmptyFoldersOp(folders) },
                onOpenFolder = { folder -> onNavigateToFolder(folder.path) },
                hasStoragePermission = hasStoragePermission,
                onRequestStoragePermission = requestStorageAccess,
                onBack = onBack,
                externalSearchQuery = searchQuery,
                onClearExternalSearch = { viewModel.clearSearchQuery() }
            )
        }
        "discovery_old_downloads" -> {
            OldDownloadsDiscoveryPage(
                onLoadOldDownloads = { viewModel.loadOldDownloadsOp() },
                hasStoragePermission = hasStoragePermission,
                onRequestStoragePermission = requestStorageAccess,
                onOpenFile = openFileItem,
                onShareFiles = onShareFiles,
                onMoveFiles = { files, destDir ->
                    when (val res = viewModel.batchCopyOrMoveOp(files, destDir.absolutePath, move = true)) {
                        is ToolResult.Success -> {
                            viewModel.showSnackbar("Moved ${files.size} file(s) to ${destDir.name}")
                            true
                        }
                        is ToolResult.Error -> {
                            viewModel.showSnackbar(res.message)
                            false
                        }
                    }
                },
                onDeleteFiles = { filesToDelete ->
                    viewModel.moveFilesToTrash(filesToDelete)
                },
                quickFolders = viewModel.getLabeledQuickDestinationFolders(),
                listSubdirectories = { path -> viewModel.listSubdirectories(path) },
                onCreateFolder = { parent, name -> viewModel.createFolderAndReturnSuccess(parent, name) },
                onBack = onBack,
                externalSearchQuery = searchQuery,
                externalTypeFilter = searchTypeFilter,
                onClearExternalSearch = { viewModel.clearSearchQuery() }
            )
        }
        "discovery_recently_modified" -> {
            RecentlyModifiedDiscoveryPage(
                onLoadRecentlyModified = { viewModel.loadRecentlyModifiedOp() },
                hasStoragePermission = hasStoragePermission,
                onRequestStoragePermission = requestStorageAccess,
                onOpenFile = openFileItem,
                onShareFiles = onShareFiles,
                onMoveFiles = { files, destDir ->
                    when (val res = viewModel.batchCopyOrMoveOp(files, destDir.absolutePath, move = true)) {
                        is ToolResult.Success -> {
                            viewModel.showSnackbar("Moved ${files.size} file(s) to ${destDir.name}")
                            true
                        }
                        is ToolResult.Error -> {
                            viewModel.showSnackbar(res.message)
                            false
                        }
                    }
                },
                onDeleteFiles = { filesToDelete ->
                    viewModel.moveFilesToTrash(filesToDelete)
                },
                quickFolders = viewModel.getLabeledQuickDestinationFolders(),
                listSubdirectories = { path -> viewModel.listSubdirectories(path) },
                onCreateFolder = { parent, name -> viewModel.createFolderAndReturnSuccess(parent, name) },
                onBack = onBack,
                externalSearchQuery = searchQuery,
                externalTypeFilter = searchTypeFilter,
                onClearExternalSearch = { viewModel.clearSearchQuery() }
            )
        }
    }
}
