package com.example

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.fragment.app.FragmentActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.example.data.local.AppLockAuthMethod
import com.example.data.local.HideActionOutcome
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.NoteItem
import com.example.data.model.SecureVaultItem
import com.example.data.model.StorageSource
import com.example.data.processing.ToolResult
import com.example.ui.components.ArchiveProgressOverlayDialog
import com.example.ui.components.BackgroundAtmosphere
import com.example.ui.components.CreateZipDialog
import com.example.ui.components.ExtractZipDialog
import com.example.ui.components.FileActionSheet
import com.example.ui.components.LinkUpBottomNav
import com.example.ui.components.LinkUpTopBar
import com.example.ui.components.ScopedStorageRestrictionDialog
import com.example.ui.modals.*
import com.example.ui.screens.ExploreScreen
import com.example.ui.screens.FileListScreen
import com.example.ui.screens.FilesScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.screens.account.AccountProfilePage
import com.example.ui.screens.toolpages.*
import com.example.ui.screens.premium.*
import com.example.ui.screens.premium.blocknote.BlockNoteScreen
import com.example.ui.screens.premium.tools.*
import com.example.ui.screens.quickaccess.*
import com.example.ui.screens.gallery.GalleryScreen
import com.example.data.music.MusicSection
import com.example.share.ShareScreenDestination
import com.example.ui.screens.share.LinkUpSharePage
import com.example.ui.screens.vault.LinkUpVaultContainer
import com.example.ui.screens.vault.VaultScreenMode
import com.example.ui.search.UnifiedSearchBarStrip
import com.example.ui.search.UnifiedSearchContext
import com.example.ui.theme.LinkUpTheme
import com.example.ui.viewmodel.LinkUpViewModel
import com.example.data.local.AuthSessionState
import com.example.data.local.canAccessApp
import com.example.ui.screens.auth.AuthContainerPage
import com.example.ui.screens.intro.IntroWalkthroughScreen
import com.example.ui.screens.music.FullScreenMusicPlayer
import com.example.ui.screens.music.MusicMainScreen
import com.example.util.BiometricAuthHelper
import com.example.util.ShareActionResult
import com.example.util.ShareHelper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : FragmentActivity() {

    private val viewModel: LinkUpViewModel by viewModels {
        object : androidx.lifecycle.ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return LinkUpViewModel(application) as T
            }
        }
    }
    private val widgetOpenHomeCounter = mutableStateOf(0)
    private val widgetOpenMusicCounter = mutableStateOf(0)
    private var widgetOpenFullPlayer = mutableStateOf(false)
    private val widgetOpenVideoCounter = mutableStateOf(0)
    private val pendingCloudOAuthRedirectUri = mutableStateOf<Uri?>(null)
    private val launcherShortcutCounter = mutableStateOf(0)
    private val pendingLauncherShortcutRoute = mutableStateOf<String?>(null)
    private val incomingImageCounter = mutableStateOf(0)
    private val pendingIncomingImageUri = mutableStateOf<Uri?>(null)
    private val pendingIncomingImageMime = mutableStateOf<String?>(null)
    private val openTasksCounter = mutableStateOf(0)
    private val pendingOpenTasksTaskId = mutableStateOf<Long?>(null)
    private val pendingOpenTasksCategory = mutableStateOf<com.example.data.model.TaskCategoryTab?>(null)
    private val openSubscriptionCounter = mutableStateOf(0)

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        com.example.shortcuts.LinkUpShortcutManager.registerDynamicShortcuts(this)
        com.example.widget.LinkUpWidgetScreenMonitor.ensureMonitoring(this)
        handleWidgetLaunchIntent(intent)

        setContent {
            val appSettings by viewModel.appSettings.collectAsState()
            val perfProfile = remember {
                com.example.util.DevicePerformanceManager.getProfile(applicationContext)
            }

            androidx.compose.runtime.CompositionLocalProvider(
                com.example.util.LocalDevicePerformanceProfile provides perfProfile
            ) {
                LinkUpTheme(themeMode = appSettings.themeMode, appSettings = appSettings) {
                    MainAppContent(
                        viewModel = viewModel,
                        widgetOpenHomeCounter = widgetOpenHomeCounter.value,
                        widgetOpenMusicCounter = widgetOpenMusicCounter.value,
                        widgetOpenFullPlayer = widgetOpenFullPlayer.value,
                        widgetOpenVideoCounter = widgetOpenVideoCounter.value,
                        pendingCloudOAuthRedirectUri = pendingCloudOAuthRedirectUri.value,
                        onConsumeCloudOAuthRedirect = { pendingCloudOAuthRedirectUri.value = null },
                        launcherShortcutCounter = launcherShortcutCounter.value,
                        pendingLauncherShortcutRoute = pendingLauncherShortcutRoute.value,
                        onConsumeLauncherShortcut = { pendingLauncherShortcutRoute.value = null },
                        incomingImageCounter = incomingImageCounter.value,
                        pendingIncomingImageUri = pendingIncomingImageUri.value,
                        pendingIncomingImageMime = pendingIncomingImageMime.value,
                        onConsumeIncomingImage = {
                            pendingIncomingImageUri.value = null
                            pendingIncomingImageMime.value = null
                        },
                        openTasksCounter = openTasksCounter.value,
                        pendingOpenTasksTaskId = pendingOpenTasksTaskId.value,
                        onConsumeOpenTasksTaskId = { pendingOpenTasksTaskId.value = null },
                        pendingOpenTasksCategory = pendingOpenTasksCategory.value,
                        onConsumeOpenTasksCategory = { pendingOpenTasksCategory.value = null },
                        openSubscriptionCounter = openSubscriptionCounter.value,
                        onEnterVideoPipMode = { enterVideoPipMode() }
                    )
                }
            }
        }
    }

    private fun enterVideoPipMode() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val st = viewModel.videoController.playbackState.value
            if (!st.isPlayerOpen || st.currentVideo == null) return
            val videoSize = viewModel.videoController.getExoPlayer()?.videoSize
            val w = videoSize?.width?.takeIf { it > 0 } ?: 16
            val h = videoSize?.height?.takeIf { it > 0 } ?: 9
            val rawNumeric = w.toFloat() / h.toFloat().coerceAtLeast(1f)
            val safeRatio = when {
                rawNumeric < 0.45f -> android.util.Rational(9, 20)
                rawNumeric > 2.35f -> android.util.Rational(21, 9)
                else -> android.util.Rational(w, h)
            }
            val builder = android.app.PictureInPictureParams.Builder()
                .setAspectRatio(safeRatio)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                builder.setAutoEnterEnabled(st.isPlaying)
            }
            val entered = runCatching { enterPictureInPictureMode(builder.build()) }.getOrDefault(false)
            if (entered) {
                viewModel.videoController.setPipMode(true)
            }
        } else {
            viewModel.showSnackbar("Picture-in-Picture requires Android 8.0 or higher")
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val st = viewModel.videoController.playbackState.value
        if (st.isPlayerOpen && st.currentVideo != null && st.isPlaying &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
        ) {
            enterVideoPipMode()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: android.content.res.Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        viewModel.videoController.setPipMode(isInPictureInPictureMode)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetLaunchIntent(intent)
    }

    private fun handleWidgetLaunchIntent(launchIntent: Intent?) {
        if (launchIntent?.getBooleanExtra(com.example.widget.LinkUpHomeWidgetUpdater.EXTRA_OPEN_HOME_SCREEN, false) == true ||
            launchIntent?.action == com.example.widget.LinkUpHomeWidgetUpdater.ACTION_OPEN_HOME_FROM_WIDGET
        ) {
            widgetOpenHomeCounter.value++
            launchIntent.removeExtra(com.example.widget.LinkUpHomeWidgetUpdater.EXTRA_OPEN_HOME_SCREEN)
            if (launchIntent.action == com.example.widget.LinkUpHomeWidgetUpdater.ACTION_OPEN_HOME_FROM_WIDGET) {
                launchIntent.action = null
            }
            return
        }
        if (launchIntent?.action == com.example.widget.TasksWidgetUpdater.ACTION_OPEN_SUBSCRIPTION_FROM_WIDGET ||
            launchIntent?.getBooleanExtra(com.example.widget.TasksWidgetUpdater.EXTRA_OPEN_SUBSCRIPTION_PAGE, false) == true
        ) {
            openSubscriptionCounter.value++
            launchIntent.removeExtra(com.example.widget.TasksWidgetUpdater.EXTRA_OPEN_SUBSCRIPTION_PAGE)
            if (launchIntent.action == com.example.widget.TasksWidgetUpdater.ACTION_OPEN_SUBSCRIPTION_FROM_WIDGET) {
                launchIntent.action = null
            }
            return
        }
        val isTasksLaunch = launchIntent?.action == com.example.widget.TasksWidgetUpdater.ACTION_OPEN_TASKS_FROM_WIDGET ||
            launchIntent?.action == com.example.tasks.TaskNotificationHelper.ACTION_OPEN_TASK_FROM_NOTIFICATION ||
            launchIntent?.getBooleanExtra(com.example.widget.TasksWidgetUpdater.EXTRA_OPEN_TASKS_PAGE, false) == true ||
            launchIntent?.getBooleanExtra(com.example.tasks.TaskNotificationHelper.EXTRA_OPEN_TASKS_PAGE, false) == true
        if (isTasksLaunch) {
            val widgetTaskId = launchIntent?.getLongExtra(com.example.widget.TasksWidgetUpdater.EXTRA_TASK_ID, -1L) ?: -1L
            val notifTaskId = launchIntent?.getLongExtra(com.example.tasks.TaskNotificationHelper.EXTRA_TASK_ID, -1L) ?: -1L
            val targetId = when {
                notifTaskId > 0L -> notifTaskId
                widgetTaskId > 0L -> widgetTaskId
                else -> null
            }
            val rawCategory = launchIntent?.getStringExtra(com.example.widget.TasksWidgetUpdater.EXTRA_TASK_CATEGORY)
            pendingOpenTasksCategory.value = rawCategory?.let { name ->
                com.example.data.model.TaskCategoryTab.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
            }
            pendingOpenTasksTaskId.value = targetId
            openTasksCounter.value++
            launchIntent?.removeExtra(com.example.widget.TasksWidgetUpdater.EXTRA_OPEN_TASKS_PAGE)
            launchIntent?.removeExtra(com.example.tasks.TaskNotificationHelper.EXTRA_OPEN_TASKS_PAGE)
            launchIntent?.removeExtra(com.example.widget.TasksWidgetUpdater.EXTRA_TASK_ID)
            launchIntent?.removeExtra(com.example.tasks.TaskNotificationHelper.EXTRA_TASK_ID)
            launchIntent?.removeExtra(com.example.widget.TasksWidgetUpdater.EXTRA_TASK_CATEGORY)
            if (launchIntent?.action == com.example.widget.TasksWidgetUpdater.ACTION_OPEN_TASKS_FROM_WIDGET ||
                launchIntent?.action == com.example.tasks.TaskNotificationHelper.ACTION_OPEN_TASK_FROM_NOTIFICATION
            ) {
                launchIntent.action = null
            }
            return
        }
        val shortcutRoute = com.example.shortcuts.LinkUpShortcutManager.extractShortcutRoute(launchIntent)
        if (shortcutRoute != null) {
            pendingLauncherShortcutRoute.value = shortcutRoute
            launcherShortcutCounter.value++
            com.example.shortcuts.LinkUpShortcutManager.clearShortcutExtras(launchIntent)
            return
        }
        val dataUri = launchIntent?.data
        if (launchIntent?.action == Intent.ACTION_VIEW &&
            dataUri != null &&
            dataUri.scheme == BuildConfig.APPLICATION_ID
        ) {
            pendingCloudOAuthRedirectUri.value = dataUri
            launchIntent.data = null
        }
        if (launchIntent?.getBooleanExtra(com.example.widget.MusicWidgetUpdater.EXTRA_OPEN_MUSIC_PLAYER, false) == true) {
            widgetOpenFullPlayer.value = launchIntent.getBooleanExtra(
                com.example.widget.MusicWidgetUpdater.EXTRA_OPEN_FULL_PLAYER,
                false
            )
            widgetOpenMusicCounter.value++
            launchIntent.removeExtra(com.example.widget.MusicWidgetUpdater.EXTRA_OPEN_MUSIC_PLAYER)
            launchIntent.removeExtra(com.example.widget.MusicWidgetUpdater.EXTRA_OPEN_FULL_PLAYER)
        }
        if (launchIntent?.getBooleanExtra(com.example.video.VideoPlaybackService.EXTRA_OPEN_VIDEO_PLAYER, false) == true) {
            widgetOpenVideoCounter.value++
            launchIntent.removeExtra(com.example.video.VideoPlaybackService.EXTRA_OPEN_VIDEO_PLAYER)
        }
        if (com.example.util.ImageIntentHelper.isIncomingImageIntent(this, launchIntent)) {
            val incomingUri = com.example.util.ImageIntentHelper.extractIncomingImageUri(launchIntent)
            if (incomingUri != null) {
                if (launchIntent?.action == Intent.ACTION_VIEW &&
                    (launchIntent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0
                ) {
                    runCatching {
                        contentResolver.takePersistableUriPermission(
                            incomingUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                }
                pendingIncomingImageUri.value = incomingUri
                pendingIncomingImageMime.value = launchIntent?.type
                incomingImageCounter.value++
            }
        }
    }
}

private data class DirectImageViewerSession(
    val images: List<com.example.data.gallery.GalleryImage>,
    val initialIndex: Int,
    val isExternalIntent: Boolean = false
)

private data class OpenWithImageRequest(
    val fileName: String,
    val path: String,
    val contentUriString: String?,
    val mimeType: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppContent(
    viewModel: LinkUpViewModel,
    widgetOpenHomeCounter: Int = 0,
    widgetOpenMusicCounter: Int = 0,
    widgetOpenFullPlayer: Boolean = false,
    widgetOpenVideoCounter: Int = 0,
    pendingCloudOAuthRedirectUri: Uri? = null,
    onConsumeCloudOAuthRedirect: () -> Unit = {},
    launcherShortcutCounter: Int = 0,
    pendingLauncherShortcutRoute: String? = null,
    onConsumeLauncherShortcut: () -> Unit = {},
    incomingImageCounter: Int = 0,
    pendingIncomingImageUri: Uri? = null,
    pendingIncomingImageMime: String? = null,
    onConsumeIncomingImage: () -> Unit = {},
    openTasksCounter: Int = 0,
    pendingOpenTasksTaskId: Long? = null,
    onConsumeOpenTasksTaskId: () -> Unit = {},
    pendingOpenTasksCategory: com.example.data.model.TaskCategoryTab? = null,
    onConsumeOpenTasksCategory: () -> Unit = {},
    openSubscriptionCounter: Int = 0,
    onEnterVideoPipMode: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val selectedTab by viewModel.selectedTab.collectAsState()
    val themeMode by viewModel.themeMode.collectAsState()
    val storageDevices by viewModel.storageDevices.collectAsState()
    val filesInCurrentDir by viewModel.filesInCurrentDir.collectAsState()
    val currentPath by viewModel.currentPath.collectAsState()
    val currentSource by viewModel.currentSource.collectAsState()
    val viewMode by viewModel.viewMode.collectAsState()
    val sortBy by viewModel.sortBy.collectAsState()
    val sortAscending by viewModel.sortAscending.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()
    val selectedFiles by viewModel.selectedFiles.collectAsState()
    val recentFiles by viewModel.recentFiles.collectAsState()
    val allNotes by viewModel.allNotes.collectAsState()
    val allTasks by viewModel.allTasks.collectAsState()
    val notifications by viewModel.notifications.collectAsState()
    val externalAccounts by viewModel.externalAccounts.collectAsState()
    val isPlayingAudio by viewModel.isPlayingAudio.collectAsState()
    val musicState by viewModel.musicState.collectAsState()
    val snackbarMessage by viewModel.snackbarMessage.collectAsState()
    val indexedFiles by viewModel.indexedFiles.collectAsState()
    val downloadFiles by viewModel.downloadFiles.collectAsState()
    val documentFiles by viewModel.documentFiles.collectAsState()
    val scanState by viewModel.scanState.collectAsState()
    val dashboardStats by viewModel.dashboardStats.collectAsState()
    val showHiddenFiles by viewModel.showHiddenFiles.collectAsState()
    val permissionStatus by viewModel.permissionStatus.collectAsState()
    val storageInsights by viewModel.storageInsights.collectAsState()
    val linkupStorageStatus by viewModel.linkupStorageStatus.collectAsState()
    val appSettings by viewModel.appSettings.collectAsState()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsState()
    val permissionAudit by viewModel.permissionAudit.collectAsState()
    val pendingTrashMediaConfirm by viewModel.pendingTrashMediaConfirm.collectAsState()
    val missingLocationRestoreQueue by viewModel.missingLocationRestoreQueue.collectAsState()
    val favoriteItems by viewModel.favoriteItems.collectAsState()
    val galleryUiState by viewModel.galleryUiState.collectAsState()
    val pendingGalleryDeleteRequest by viewModel.pendingGalleryDeleteRequest.collectAsState()
    val videoUiState by viewModel.videoUiState.collectAsState()
    val videoPlaybackState by viewModel.videoPlaybackState.collectAsState()
    val videoCastState by viewModel.videoCastState.collectAsState()
    val hiddenItems by viewModel.hiddenItems.collectAsState()
    val isScanningHiddenItems by viewModel.isScanningHiddenItems.collectAsState()
    val zipFiles by viewModel.zipFiles.collectAsState()
    val archiveProgress by viewModel.archiveProgress.collectAsState()

    val allIndexedOrLoadedFiles = remember(indexedFiles, filesInCurrentDir, recentFiles) {
        if (indexedFiles.isNotEmpty() && filesInCurrentDir.isEmpty() && recentFiles.isEmpty()) {
            indexedFiles
        } else if (indexedFiles.isNotEmpty()) {
            val seenPaths = HashSet<String>(indexedFiles.size)
            indexedFiles.forEach { seenPaths.add(it.path) }
            val extras = ArrayList<FileItem>()
            filesInCurrentDir.forEach { if (seenPaths.add(it.path)) extras.add(it) }
            recentFiles.forEach { if (seenPaths.add(it.path)) extras.add(it) }
            if (extras.isEmpty()) indexedFiles else indexedFiles + extras
        } else {
            (filesInCurrentDir + recentFiles).distinctBy { it.path }
        }
    }

    // Modals & Unified Search / Archive / Hidden Action State
    val isSearchExpanded by viewModel.isSearchExpanded.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val searchTypeFilter by viewModel.searchTypeFilter.collectAsState()
    val isNotificationCenterOpen by viewModel.isNotificationCenterOpen.collectAsState()
    val isProfileOpen by viewModel.isProfileOpen.collectAsState()
    val isPremiumOpen by viewModel.isPremiumOpen.collectAsState()
    val isVaultDialogOpen by viewModel.isVaultDialogOpen.collectAsState()
    val activeTextEditorFile by viewModel.activeTextEditorFile.collectAsState()
    val activePdfFile by viewModel.activePdfFile.collectAsState()
    val activeReaderDocument by viewModel.activeReaderDocument.collectAsState()
    val favoritePaths by viewModel.favoritePaths.collectAsState()
    val isStorageAnalyzerOpen by viewModel.isStorageAnalyzerOpen.collectAsState()
    var isNearbyDevicesOpen by remember { mutableStateOf(false) }
    var activeToolId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedToolCategoryTab by rememberSaveable { mutableStateOf(com.example.ui.screens.ToolCategoryTab.NORMAL) }
    var isLauncherShortcutSession by rememberSaveable { mutableStateOf(false) }
    var activeGalleryInitialPath by remember { mutableStateOf<String?>(null) }
    var standaloneVideoPlayerLaunched by remember { mutableStateOf(false) }
    var musicActiveSection by remember { mutableStateOf(MusicSection.ALL_SONGS) }
    var shareDestination by remember { mutableStateOf(ShareScreenDestination.SHARE_HOME) }
    var zipActiveTab by remember { mutableIntStateOf(0) }
    var vaultMode by remember { mutableStateOf(VaultScreenMode.ENTRY) }
    var blockNoteScreen by remember { mutableStateOf(BlockNoteScreen.HOME) }
    var archiveManagerMode by remember { mutableStateOf(ArchiveMode.CREATE) }
    var isSettingsInSubPage by remember { mutableStateOf(false) }
    var pendingZipSelectionItems by remember { mutableStateOf<List<FileItem>?>(null) }
    var pendingExtractArchiveItem by remember { mutableStateOf<FileItem?>(null) }
    var pendingExtractEncrypted by remember { mutableStateOf(false) }
    var pendingRestrictedHideItems by remember { mutableStateOf<List<HideActionOutcome.ScopedStorageRestricted>?>(null) }

    val authState by viewModel.authManager.authState.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val entitlementVersion by com.example.data.local.VaultManager.entitlementVersion.collectAsState()
    val isPremiumActive = remember(viewModel.vaultManager, entitlementVersion) {
        viewModel.vaultManager.isPremiumActive()
    }
    var handledWidgetHomeCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var handledWidgetMusicCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var handledWidgetVideoCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var handledIncomingImageCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var handledOpenTasksCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var handledOpenSubscriptionCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var focusedTaskIdForScreen by remember { mutableStateOf<Long?>(null) }
    var initialTasksCategoryForScreen by remember { mutableStateOf<com.example.data.model.TaskCategoryTab?>(null) }
    var directImageViewerSession by remember { mutableStateOf<DirectImageViewerSession?>(null) }
    var pendingOpenWithRequest by remember { mutableStateOf<OpenWithImageRequest?>(null) }

    val cloudAccounts by viewModel.cloudAccounts.collectAsState()
    val cloudBrowserState by viewModel.cloudBrowserState.collectAsState()
    val cloudTransfers by viewModel.cloudTransfers.collectAsState()
    val isConnectingCloudAuth by viewModel.isConnectingCloudAuth.collectAsState()
    val cloudAuthError by viewModel.cloudAuthError.collectAsState()
    var uploadToCloudFileCandidate by remember { mutableStateOf<FileItem?>(null) }
    var pendingGoogleReconnectAccountId by remember { mutableStateOf<String?>(null) }
    var pendingGoogleGmailHint by remember { mutableStateOf("") }

    // File Action Bottom Sheet
    var sheetFileItem by remember { mutableStateOf<FileItem?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val hiddenConsentLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.refreshStorage()
            viewModel.showSnackbar("Permission granted. Retry hiding the selected item.")
        }
    }

    // Snackbar listener
    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearSnackbar()
        }
    }

    LaunchedEffect(activeToolId, selectedTab) {
        viewModel.resetSearchState()
        if (activeToolId == null) {
            isLauncherShortcutSession = false
            if (selectedTab == 0) {
                viewModel.refreshExploreStorageInsights()
            }
        }
        if (activeToolId != "music_player" && activeToolId != "quick_music") {
            musicActiveSection = MusicSection.ALL_SONGS
        }
        if (activeToolId != "linkup_share" && activeToolId != "nearby_devices") {
            shareDestination = ShareScreenDestination.SHARE_HOME
        }
        if (activeToolId != "compress_zip" && activeToolId != "extract_archive") {
            zipActiveTab = if (activeToolId == "extract_archive") 1 else 0
        }
        if (activeToolId != "private_vault" && activeToolId != "private_vault_plus") {
            vaultMode = VaultScreenMode.ENTRY
        }
        if (activeToolId != "block_note" && activeToolId != "digital_notes" && activeToolId != "notes") {
            blockNoteScreen = BlockNoteScreen.HOME
        }
        if (activeToolId != "advanced_archive_manager" && activeToolId != "archive_master") {
            archiveManagerMode = ArchiveMode.CREATE
        }
        if (selectedTab != 4 || activeToolId != null) {
            isSettingsInSubPage = false
        }
    }

    LaunchedEffect(
        zipActiveTab,
        shareDestination,
        vaultMode,
        blockNoteScreen,
        archiveManagerMode,
        musicActiveSection,
        isSettingsInSubPage
    ) {
        viewModel.resetSearchState()
    }

    LaunchedEffect(widgetOpenHomeCounter, authState) {
        if (authState.canAccessApp && widgetOpenHomeCounter > handledWidgetHomeCounter) {
            handledWidgetHomeCounter = widgetOpenHomeCounter
            if (videoPlaybackState.isFullscreen) {
                viewModel.videoController.setFullscreen(false)
            }
            if (videoPlaybackState.isPlayerOpen && !videoPlaybackState.isBackgroundAudioActive) {
                viewModel.videoController.exitPlayerWithoutBackground()
            }
            if (musicState.isFullPlayerOpen) {
                viewModel.musicController.closeFullPlayer()
            }
            viewModel.closeProfile()
            viewModel.closeNotificationCenter()
            viewModel.closeSearch()
            viewModel.closePremium()
            viewModel.closeVaultDialog()
            viewModel.closeStorageAnalyzer()
            sheetFileItem = null
            standaloneVideoPlayerLaunched = false
            activeGalleryInitialPath = null
            isLauncherShortcutSession = false
            activeToolId = null
            viewModel.selectTab(2)
        }
    }

    LaunchedEffect(launcherShortcutCounter, pendingLauncherShortcutRoute, authState) {
        if (!authState.canAccessApp) return@LaunchedEffect
        val route = pendingLauncherShortcutRoute ?: return@LaunchedEffect
        if (videoPlaybackState.isFullscreen) {
            viewModel.videoController.setFullscreen(false)
        }
        if (videoPlaybackState.isPlayerOpen && route != "quick_videos") {
            viewModel.videoController.exitPlayerWithoutBackground()
        }
        if (musicState.isFullPlayerOpen && route != "quick_music") {
            viewModel.musicController.closeFullPlayer()
        }
        viewModel.closeProfile()
        viewModel.closeNotificationCenter()
        viewModel.closeSearch()
        sheetFileItem = null
        standaloneVideoPlayerLaunched = false
        activeGalleryInitialPath = null
        isLauncherShortcutSession = true
        activeToolId = route
        onConsumeLauncherShortcut()
    }

    LaunchedEffect(pendingCloudOAuthRedirectUri, authState) {
        if (!authState.canAccessApp) return@LaunchedEffect
        val redirectUri = pendingCloudOAuthRedirectUri ?: return@LaunchedEffect
        activeToolId = "quick_cloud_storage"
        viewModel.cloudController.handleOAuthRedirect(redirectUri) {
            activeToolId = "quick_cloud_storage"
        }
        onConsumeCloudOAuthRedirect()
    }

    LaunchedEffect(widgetOpenMusicCounter, authState) {
        if (authState.canAccessApp && widgetOpenMusicCounter > handledWidgetMusicCounter) {
            handledWidgetMusicCounter = widgetOpenMusicCounter
            activeToolId = "music_player"
            if (widgetOpenFullPlayer && viewModel.musicController.state.value.currentTrack != null) {
                viewModel.musicController.openFullPlayer()
            }
        }
    }

    LaunchedEffect(widgetOpenVideoCounter, authState) {
        if (authState.canAccessApp && widgetOpenVideoCounter > handledWidgetVideoCounter) {
            handledWidgetVideoCounter = widgetOpenVideoCounter
            standaloneVideoPlayerLaunched = true
            viewModel.videoController.reopenPlayerFromBackground()
            activeToolId = "video_player"
        }
    }

    LaunchedEffect(openTasksCounter, authState) {
        if (authState.canAccessApp && openTasksCounter > handledOpenTasksCounter) {
            handledOpenTasksCounter = openTasksCounter
            viewModel.closeProfile()
            viewModel.closeNotificationCenter()
            viewModel.closeSearch()
            viewModel.closePremium()
            viewModel.closeVaultDialog()
            viewModel.closeStorageAnalyzer()
            sheetFileItem = null
            standaloneVideoPlayerLaunched = false
            activeGalleryInitialPath = null
            isLauncherShortcutSession = false
            focusedTaskIdForScreen = pendingOpenTasksTaskId
            onConsumeOpenTasksTaskId()
            initialTasksCategoryForScreen = pendingOpenTasksCategory
            onConsumeOpenTasksCategory()
            activeToolId = if (viewModel.vaultManager.isPremiumActive()) {
                "tasks_tool"
            } else {
                focusedTaskIdForScreen = null
                initialTasksCategoryForScreen = null
                "subscription_page"
            }
        }
    }

    LaunchedEffect(openSubscriptionCounter, authState) {
        if (authState.canAccessApp && openSubscriptionCounter > handledOpenSubscriptionCounter) {
            handledOpenSubscriptionCounter = openSubscriptionCounter
            viewModel.closeProfile()
            viewModel.closeNotificationCenter()
            viewModel.closeSearch()
            viewModel.closePremium()
            viewModel.closeVaultDialog()
            viewModel.closeStorageAnalyzer()
            sheetFileItem = null
            standaloneVideoPlayerLaunched = false
            activeGalleryInitialPath = null
            isLauncherShortcutSession = false
            activeToolId = "subscription_page"
        }
    }

    LaunchedEffect(incomingImageCounter, pendingIncomingImageUri, authState) {
        if (authState.canAccessApp &&
            incomingImageCounter > handledIncomingImageCounter &&
            pendingIncomingImageUri != null
        ) {
            handledIncomingImageCounter = incomingImageCounter
            val targetUri = pendingIncomingImageUri
            val targetMime = pendingIncomingImageMime
            val resolved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.example.util.ImageIntentHelper.resolveGalleryImageFromUri(context, targetUri, targetMime)
            }
            onConsumeIncomingImage()
            if (resolved != null) {
                sheetFileItem = null
                viewModel.closeSearch()
                directImageViewerSession = DirectImageViewerSession(
                    images = listOf(resolved),
                    initialIndex = 0,
                    isExternalIntent = true
                )
            } else {
                viewModel.showSnackbar("Unable to open image from external URI")
            }
        }
    }

    var showStoragePermissionDialog by remember { mutableStateOf(false) }

    // Storage permission launcher and lifecycle reload
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsUpdated()
    }

    val safFolderGrantLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
            viewModel.onPermissionsUpdated()
        }
    }

    val requestStorageAccess: () -> Unit = {
        val neededPermissions = com.example.util.StoragePermissionHelper.getMissingRuntimePermissions(context)
        when {
            neededPermissions.isNotEmpty() -> {
                permissionLauncher.launch(neededPermissions)
            }
            com.example.util.StoragePermissionHelper.needsAllFilesAccess() -> {
                showStoragePermissionDialog = true
            }
            else -> {
                viewModel.onPermissionsUpdated()
            }
        }
    }

    LaunchedEffect(authState.canAccessApp) {
        if (!authState.canAccessApp) return@LaunchedEffect
        val prefs = context.getSharedPreferences("linkup_preferences", android.content.Context.MODE_PRIVATE)
        val alreadyPrompted = prefs.getBoolean("initial_storage_permission_requested", false)
        if (!alreadyPrompted) {
            prefs.edit().putBoolean("initial_storage_permission_requested", true).apply()
            val missing = com.example.util.StoragePermissionHelper.getMissingRuntimePermissions(context)
            if (missing.isNotEmpty()) {
                runCatching { permissionLauncher.launch(missing) }
            }
        }
    }

    val trashMediaConfirmLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.handleTrashMediaConfirmResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(pendingTrashMediaConfirm) {
        val pending = pendingTrashMediaConfirm ?: return@LaunchedEffect
        try {
            trashMediaConfirmLauncher.launch(
                androidx.activity.result.IntentSenderRequest.Builder(pending.intentSender).build()
            )
        } catch (_: Exception) {
            viewModel.handleTrashMediaConfirmResult(false)
        }
    }

    val restoreTreePickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {}
            viewModel.restoreMissingLocationToTreeUri(missingLocationRestoreQueue, treeUri)
        }
    }

    val galleryPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionStatus()
        viewModel.galleryController.refresh(showIndicator = true)
    }

    val galleryDeleteConsentLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.galleryController.onSystemDeleteConsentResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(pendingGalleryDeleteRequest) {
        val pending = pendingGalleryDeleteRequest ?: return@LaunchedEffect
        try {
            galleryDeleteConsentLauncher.launch(
                androidx.activity.result.IntentSenderRequest.Builder(pending.intentSender).build()
            )
        } catch (_: Exception) {
            viewModel.galleryController.onSystemDeleteConsentResult(false)
        }
    }

    LaunchedEffect(galleryUiState.statusMessage) {
        val msg = galleryUiState.statusMessage ?: return@LaunchedEffect
        viewModel.showSnackbar(msg)
        viewModel.galleryController.clearStatusMessage()
    }

    val videoPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionStatus()
        viewModel.videoController.refreshLibrary(showLoading = true)
    }

    val musicPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionStatus()
        viewModel.musicController.refreshLibrary(showLoading = true)
    }

    var hasAutoPromptedMusicPermission by remember { mutableStateOf(false) }
    var hasAutoPromptedVideoPermission by remember { mutableStateOf(false) }

    LaunchedEffect(activeToolId) {
        when (activeToolId) {
            "music_player", "quick_music" -> {
                viewModel.musicController.refreshLibrary(
                    showLoading = viewModel.musicController.state.value.allTracks.isEmpty()
                )
                if (!com.example.util.StoragePermissionHelper.hasAudioMediaPermission(context) &&
                    !hasAutoPromptedMusicPermission
                ) {
                    hasAutoPromptedMusicPermission = true
                    musicPermissionLauncher.launch(viewModel.musicController.store.getRequiredAudioPermissions())
                }
            }
            "video_player", "quick_videos", "videos" -> {
                viewModel.videoController.refreshLibrary(
                    showLoading = viewModel.videoController.libraryState.value.allVideos.isEmpty()
                )
                if (!com.example.util.StoragePermissionHelper.hasVideoMediaPermission(context) &&
                    !hasAutoPromptedVideoPermission
                ) {
                    hasAutoPromptedVideoPermission = true
                    videoPermissionLauncher.launch(viewModel.videoController.store.getRequiredPermissions())
                }
            }
        }
    }

    LaunchedEffect(videoUiState.statusMessage) {
        val msg = videoUiState.statusMessage ?: return@LaunchedEffect
        viewModel.showSnackbar(msg)
        viewModel.videoController.clearStatusMessage()
    }

    val googleDriveAuthLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val authActivity = BiometricAuthHelper.findFragmentActivity(context) ?: (context as? Activity)
        val dataIntent = result.data
        if (result.resultCode == Activity.RESULT_OK && dataIntent != null && authActivity != null) {
            try {
                val authResult = com.google.android.gms.auth.api.identity.Identity
                    .getAuthorizationClient(authActivity)
                    .getAuthorizationResultFromIntent(dataIntent)
                val accessToken = authResult.accessToken
                if (!accessToken.isNullOrBlank()) {
                    viewModel.cloudController.connectGoogleDriveWithAccessToken(
                        accessToken = accessToken,
                        loginHintEmail = pendingGoogleGmailHint,
                        reconnectAccountId = pendingGoogleReconnectAccountId
                    ) {
                        activeToolId = "quick_cloud_storage"
                    }
                } else {
                    viewModel.cloudController.onGoogleAuthFailed("Google did not return an access token for Drive.")
                }
            } catch (e: Exception) {
                viewModel.cloudController.onGoogleAuthFailed(
                    e.localizedMessage ?: "Google sign-in could not complete."
                )
            }
        } else if (result.resultCode == Activity.RESULT_CANCELED) {
            viewModel.cloudController.onGoogleAuthCancelled()
        } else {
            viewModel.cloudController.onGoogleAuthFailed("Google sign-in did not complete.")
        }
    }

    val launchAuthBrowser: (Uri) -> Unit = { authUri ->
        try {
            val browserIntent = Intent(Intent.ACTION_VIEW, authUri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                putExtras(Bundle().apply {
                    putBinder("android.support.customtabs.extra.SESSION", null)
                })
            }
            context.startActivity(browserIntent)
        } catch (_: Exception) {
            viewModel.showSnackbar("No web browser available to complete sign-in")
        }
    }

    val fallbackToGooglePkceBrowser: (String, String?, String?) -> Unit = { gmailHint, reconnectAccountId, playError ->
        when (val plan = viewModel.cloudController.prepareOAuthLaunch(reconnectAccountId, gmailHint)) {
            is com.example.data.cloud.OAuthLaunchPlan.LaunchBrowser -> {
                viewModel.cloudController.setConnectingAuth(true)
                launchAuthBrowser(plan.uri)
            }
            is com.example.data.cloud.OAuthLaunchPlan.RequiresConfiguration -> {
                val detail = if (!playError.isNullOrBlank()) {
                    "$playError\n\n${plan.message}"
                } else {
                    plan.message
                }
                viewModel.cloudController.onGoogleAuthFailed(detail)
            }
        }
    }

    val launchGoogleDriveSignIn: (String, String?) -> Unit = { gmailHint, reconnectAccountId ->
        val trimmedHint = gmailHint.trim()
        pendingGoogleGmailHint = trimmedHint
        pendingGoogleReconnectAccountId = reconnectAccountId
        val authActivity = BiometricAuthHelper.findFragmentActivity(context) ?: (context as? Activity)
        if (authActivity == null) {
            fallbackToGooglePkceBrowser(trimmedHint, reconnectAccountId, null)
        } else {
            viewModel.cloudController.setConnectingAuth(true)
            val scopes = com.example.data.cloud.CloudProvider.GOOGLE_DRIVE.scopes.map {
                com.google.android.gms.common.api.Scope(it)
            }
            val requestBuilder = com.google.android.gms.auth.api.identity.AuthorizationRequest.builder()
                .setRequestedScopes(scopes)
            if (trimmedHint.isNotBlank()) {
                requestBuilder.setAccount(android.accounts.Account(trimmedHint, "com.google"))
            }
            com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(authActivity)
                .authorize(requestBuilder.build())
                .addOnSuccessListener { authResult ->
                    if (authResult.hasResolution()) {
                        val pendingIntent = authResult.pendingIntent
                        if (pendingIntent != null) {
                            try {
                                googleDriveAuthLauncher.launch(
                                    androidx.activity.result.IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                                )
                            } catch (e: Exception) {
                                fallbackToGooglePkceBrowser(trimmedHint, reconnectAccountId, e.localizedMessage)
                            }
                        } else {
                            fallbackToGooglePkceBrowser(trimmedHint, reconnectAccountId, "Missing Google consent intent.")
                        }
                    } else {
                        val token = authResult.accessToken
                        if (!token.isNullOrBlank()) {
                            viewModel.cloudController.connectGoogleDriveWithAccessToken(
                                accessToken = token,
                                loginHintEmail = trimmedHint,
                                reconnectAccountId = reconnectAccountId
                            ) {
                                activeToolId = "quick_cloud_storage"
                            }
                        } else {
                            fallbackToGooglePkceBrowser(trimmedHint, reconnectAccountId, null)
                        }
                    }
                }
                .addOnFailureListener { exc ->
                    fallbackToGooglePkceBrowser(trimmedHint, reconnectAccountId, exc.localizedMessage)
                }
        }
    }

    var isAppLocked by remember { mutableStateOf(viewModel.vaultManager.shouldAutoLock(isColdLaunch = true)) }
    LaunchedEffect(appSettings.appLockEnabled) {
        if (!appSettings.appLockEnabled) {
            isAppLocked = false
        }
    }
    val latestSettings by rememberUpdatedState(appSettings)

    // Enforce Stealth Mode (FLAG_SECURE blocks screenshots and hides recents thumbnail)
    LaunchedEffect(appSettings.stealthPrivacyMode) {
        val activity = BiometricAuthHelper.findFragmentActivity(context)
            ?: (context as? Activity)
            ?: return@LaunchedEffect
        if (appSettings.stealthPrivacyMode) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    val openImageInInternalViewer: (FileItem) -> Unit = { file ->
        val (viewerList, initialIdx) = com.example.util.ImageIntentHelper.buildViewerListForFile(
            clickedFile = file,
            siblingCandidates = (filesInCurrentDir + allIndexedOrLoadedFiles).distinctBy { it.path },
            galleryImages = galleryUiState.allImages,
            favoritePaths = favoritePaths
        )
        directImageViewerSession = DirectImageViewerSession(
            images = viewerList,
            initialIndex = initialIdx,
            isExternalIntent = false
        )
    }

    val openWithExternalApp: (String, String, String?, String) -> Unit = { name, path, contentUri, mime ->
        pendingOpenWithRequest = OpenWithImageRequest(
            fileName = name,
            path = path,
            contentUriString = contentUri,
            mimeType = com.example.util.ImageIntentHelper.resolveImageMimeType(name, mime)
        )
    }

    val openFileItem: (FileItem) -> Unit = { file ->
        val hasMixedVideoStream = !file.isDirectory &&
            com.example.data.music.MusicFormatPolicy.isSupportedMusicFileItem(file) &&
            com.example.data.music.MusicFormatPolicy.containsVideoStream(
                context = context,
                path = file.path,
                contentUriString = file.contentUriString,
                modifiedMs = file.modifiedTime,
                sizeBytes = file.sizeBytes
            )
        if (file.isDirectory) {
            viewModel.loadDirectory(file.path)
            viewModel.selectTab(1)
        } else if (com.example.data.video.VideoLibraryStore.isVideoFileItem(file) || hasMixedVideoStream) {
            standaloneVideoPlayerLaunched = true
            viewModel.videoController.openVideoFromFile(file)
            activeToolId = "video_player"
        } else if (com.example.data.music.MusicFormatPolicy.isAudioOnlySupportedMusicItem(context, file)) {
            viewModel.playAudio(file)
            viewModel.musicController.openFullPlayer()
        } else if (com.example.util.ImageIntentHelper.isImageFileItem(file)) {
            openImageInInternalViewer(file)
        } else if (appSettings.openTextFilesInApp &&
            file.extension.lowercase() in listOf("txt", "json", "xml", "md", "csv", "log", "kt", "java", "html", "css", "js", "ini", "yaml", "yml", "properties")
        ) {
            viewModel.openTextEditor(file)
            activeToolId = "text_editor"
        } else if (file.category == FileCategory.PDF ||
            file.extension.lowercase() in listOf("pdf", "doc", "docx", "odt", "rtf", "pptx", "xlsx", "ppt", "xls")
        ) {
            viewModel.openDocumentReader(file)
        } else {
            val uri = viewModel.getFileUri(file)
            var openedWithIntent = false
            if (uri != null) {
                val mime = com.example.data.local.StorageScannerEngine.detectMimeType(
                    fileName = file.name,
                    extension = file.extension.ifBlank { file.name.substringAfterLast('.', "") },
                    existingMime = file.mimeType.takeIf { it.isNotBlank() && it != "*/*" }
                ).let { detected ->
                    if (detected != "application/octet-stream") detected
                    else when (file.category) {
                        FileCategory.IMAGES -> "image/*"
                        FileCategory.VIDEOS -> "video/*"
                        FileCategory.AUDIO -> "audio/*"
                        FileCategory.PDF -> "application/pdf"
                        FileCategory.APK -> "application/vnd.android.package-archive"
                        else -> "*/*"
                    }
                }
                try {
                    val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, mime)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(viewIntent, "Open ${file.name}"))
                    openedWithIntent = true
                } catch (_: Exception) {}
            }
            if (!openedWithIntent) {
                when (file.category) {
                    FileCategory.IMAGES -> openImageInInternalViewer(file)
                    FileCategory.VIDEOS -> activeToolId = "video_player"
                    FileCategory.AUDIO -> activeToolId = "music_player"
                    FileCategory.PDF -> {
                        viewModel.openDocumentReader(file)
                    }
                    FileCategory.DOCUMENTS -> {
                        viewModel.openDocumentReader(file)
                    }
                    FileCategory.ARCHIVES -> activeToolId = "extract_archive"
                    else -> sheetFileItem = file
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.authManager.ensureValidSession()
        viewModel.refreshStorage()
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                coroutineScope.launch {
                    viewModel.authManager.ensureValidSession()
                }
                viewModel.refreshStorage()
                viewModel.musicController.refreshAudioConnectionStatus()
                com.example.widget.LinkUpWidgetScreenMonitor.ensureMonitoring(context)
                com.example.widget.TasksWidgetUpdater.refreshAllWidgetsAsync(context)
                viewModel.vaultManager.isPremiumActive()
                if (latestSettings.appLockEnabled &&
                    viewModel.vaultManager.shouldAutoLock(isColdLaunch = false)
                ) {
                    isAppLocked = true
                }
            } else if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                viewModel.vaultManager.recordBackgrounded()
                viewModel.musicController.onAppBackgrounded()
                val curMusic = viewModel.musicController.state.value
                if (curMusic.isPlaying && curMusic.settings.backgroundPlaybackEnabled) {
                    com.example.music.MusicPlaybackService.startOrUpdate(context)
                }
                val curVideo = viewModel.videoController.playbackState.value
                if (curVideo.isBackgroundAudioActive && curVideo.currentVideo != null) {
                    com.example.video.VideoPlaybackService.startOrUpdate(context)
                } else {
                    viewModel.videoController.pauseActiveVideoIfNotInBackground()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Predictive Back Handling
    BackHandler {
        if (activeReaderDocument != null) {
            viewModel.closeDocumentReader()
        } else if (videoPlaybackState.isPlayerOpen || videoPlaybackState.isFullscreen) {
            if (videoPlaybackState.isLocked) {
                viewModel.videoController.toggleLock()
            } else {
                viewModel.videoController.exitPlayerWithoutBackground()
                if (standaloneVideoPlayerLaunched) {
                    standaloneVideoPlayerLaunched = false
                    activeToolId = null
                }
            }
        } else if (musicState.isFullPlayerOpen) {
            viewModel.musicController.closeFullPlayer()
        } else if (isSearchExpanded) {
            viewModel.resetSearchState()
        } else if (activeToolId != null) {
            activeGalleryInitialPath = null
            standaloneVideoPlayerLaunched = false
            isLauncherShortcutSession = false
            activeToolId = null
        } else if (viewModel.isMultiSelectMode) {
            viewModel.clearSelection()
        } else if (selectedTab == 1 && viewModel.navigateUp()) {
            // Handled back navigation in folder tree
        } else if (selectedTab != 2) {
            viewModel.selectTab(2) // Return to Home
        }
    }

    val baseHaptic = LocalHapticFeedback.current
    val effectiveHaptic = remember(baseHaptic, appSettings.hapticFeedbackEnabled) {
        if (appSettings.hapticFeedbackEnabled) {
            baseHaptic
        } else {
            object : HapticFeedback {
                override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
            }
        }
    }

    if (!authState.canAccessApp) {
        AuthContainerPage(
            authManager = viewModel.authManager,
            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
        )
        return
    }

    val hideBottomNavForShortcut = isLauncherShortcutSession && activeToolId != null
    val isFullScreenDocReaderOpen = activeReaderDocument != null
    val isVideoPlayerShowing = (videoPlaybackState.isPlayerOpen || videoPlaybackState.isFullscreen) &&
        videoPlaybackState.currentVideo != null
    val isFullMusicPlayerShowing = musicState.isFullPlayerOpen && musicState.currentTrack != null
    val activeCloudAccountName = cloudAccounts
        .firstOrNull { it.id == cloudBrowserState.activeAccountId }
        ?.storageName
        .orEmpty()
    val searchContext = remember(
        activeToolId,
        selectedTab,
        currentSource,
        isFullScreenDocReaderOpen,
        isVideoPlayerShowing,
        isFullMusicPlayerShowing,
        cloudBrowserState.activeAccountId,
        activeCloudAccountName,
        musicActiveSection,
        shareDestination,
        zipActiveTab,
        vaultMode,
        blockNoteScreen,
        archiveManagerMode,
        isSettingsInSubPage,
        appSettings.privateVaultEnabled
    ) {
        if (isFullScreenDocReaderOpen || isVideoPlayerShowing || isFullMusicPlayerShowing) {
            UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
        } else if (activeToolId != null) {
            when (activeToolId) {
                "quick_favorite", "favorites" -> UnifiedSearchContext("Search favorites", showTypeFilters = true)
                "quick_trash", "trash" -> UnifiedSearchContext("Search trash items", showTypeFilters = true)
                "quick_downloads" -> UnifiedSearchContext("Search downloads", showTypeFilters = true)
                "quick_cloud_storage" -> if (cloudBrowserState.activeAccountId != null) {
                    UnifiedSearchContext("Search ${activeCloudAccountName.ifBlank { "cloud" }} files", showTypeFilters = true)
                } else {
                    UnifiedSearchContext("Search cloud accounts", showTypeFilters = false)
                }
                "compress_zip", "extract_archive" -> if (zipActiveTab == 0) {
                    UnifiedSearchContext("Search files to compress", showTypeFilters = true)
                } else {
                    UnifiedSearchContext("Search ZIP archives", showTypeFilters = false)
                }
                "linkup_share", "nearby_devices" -> when (shareDestination) {
                    ShareScreenDestination.FILE_SELECTION -> UnifiedSearchContext("Search files to share", showTypeFilters = true)
                    ShareScreenDestination.TRANSFER_HISTORY -> UnifiedSearchContext("Search transfer history", showTypeFilters = false)
                    else -> UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
                }
                "share_anything" -> UnifiedSearchContext("Search files to share", showTypeFilters = true)
                "hidden_files" -> UnifiedSearchContext("Search hidden items", showTypeFilters = true)
                "private_vault", "private_vault_plus" -> if (
                    appSettings.privateVaultEnabled &&
                    (vaultMode == VaultScreenMode.HOME || vaultMode == VaultScreenMode.IMPORT)
                ) {
                    UnifiedSearchContext("Search vault items", showTypeFilters = true)
                } else {
                    UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
                }
                "private_vault_pro" -> UnifiedSearchContext("Search vault items", showTypeFilters = true)
                "advanced_archive_manager", "archive_master" -> if (archiveManagerMode == ArchiveMode.CREATE) {
                    UnifiedSearchContext("Search files to archive", showTypeFilters = true)
                } else {
                    UnifiedSearchContext("Search ZIP archives", showTypeFilters = false)
                }
                "remote_sharing", "secure_sharing" -> UnifiedSearchContext("Search files to share", showTypeFilters = true)
                "batch_file_studio" -> UnifiedSearchContext("Search files for batch operations", showTypeFilters = true)
                "storage_cleaner" -> UnifiedSearchContext("Search files in cleaner", showTypeFilters = true)
                "large_files", "discovery_large_files" -> UnifiedSearchContext("Search large files", showTypeFilters = true)
                "clean_duplicates", "discovery_duplicates" -> UnifiedSearchContext("Search duplicate files", showTypeFilters = true)
                "discovery_empty_folders" -> UnifiedSearchContext("Search empty folders", showTypeFilters = false)
                "discovery_old_downloads" -> UnifiedSearchContext("Search old downloads", showTypeFilters = true)
                "discovery_recently_modified" -> UnifiedSearchContext("Search recently modified files", showTypeFilters = true)
                "secure_transfer" -> UnifiedSearchContext("Search files for encrypted transfer", showTypeFilters = true)
                "music_player", "quick_music" -> if (musicActiveSection != MusicSection.SETTINGS) {
                    UnifiedSearchContext("Search music, artists & playlists", showTypeFilters = false)
                } else {
                    UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
                }
                "video_player", "quick_videos", "videos" -> UnifiedSearchContext("Search videos", showTypeFilters = false)
                "gallery", "quick_photos" -> UnifiedSearchContext("Search photos & albums", showTypeFilters = false)
                "quick_documents", "documents", "documents_reader", "pdf_reader" -> UnifiedSearchContext("Search documents", showTypeFilters = false)
                "block_note", "digital_notes", "notes" -> if (blockNoteScreen == BlockNoteScreen.HOME || blockNoteScreen == BlockNoteScreen.ALL_NOTES) {
                    UnifiedSearchContext("Search notes", showTypeFilters = false)
                } else {
                    UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
                }
                "tasks_tool", "tasks" -> UnifiedSearchContext("Search tasks", showTypeFilters = false)
                else -> UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
            }
        } else {
            when (selectedTab) {
                0 -> UnifiedSearchContext("Search recent files & notes", showTypeFilters = true)
                1 -> UnifiedSearchContext(
                    if (currentSource == StorageSource.GOOGLE_DRIVE) "Search Google Drive files"
                    else "Search current folder & category",
                    showTypeFilters = true
                )
                2 -> UnifiedSearchContext("Search recent files, quick access & storage", showTypeFilters = true)
                3 -> UnifiedSearchContext("Search tools", showTypeFilters = false)
                4 -> if (!isSettingsInSubPage) {
                    UnifiedSearchContext("Search settings", showTypeFilters = false)
                } else {
                    UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
                }
                else -> UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
            }
        }
    }

    CompositionLocalProvider(LocalHapticFeedback provides effectiveHaptic) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            if (!isFullScreenDocReaderOpen && !isVideoPlayerShowing) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LinkUpTopBar(
                        onThemeToggleClick = { viewModel.toggleTheme() },
                        onSearchClick = { viewModel.toggleSearch() },
                        onPremiumClick = { activeToolId = "subscription_page" },
                        onProfileClick = { activeToolId = "account_profile" },
                        unreadNotifications = viewModel.unreadNotificationCount,
                        onNotificationsClick = { viewModel.openNotificationCenter() },
                        isSearchActive = isSearchExpanded && searchContext.isSearchAvailable,
                        showSearchButton = searchContext.isSearchAvailable,
                        musicState = musicState,
                        onMusicOpenFullPlayer = { viewModel.musicController.openFullPlayer() },
                        onMusicTogglePlayPause = { viewModel.musicController.togglePlayPause() },
                        onMusicDismissMiniPlayer = { viewModel.musicController.stopAndDismissMiniPlayer() }
                    )
                    AnimatedVisibility(visible = isSearchExpanded && searchContext.isSearchAvailable) {
                        UnifiedSearchBarStrip(
                            query = searchQuery,
                            onQueryChange = { viewModel.updateSearchQuery(it) },
                            onClearQuery = { viewModel.clearSearchQuery() },
                            onClose = { viewModel.resetSearchState() },
                            placeholder = searchContext.placeholder,
                            showTypeFilters = searchContext.showTypeFilters,
                            selectedFilter = searchTypeFilter,
                            onSelectFilter = { viewModel.setSearchTypeFilter(it) }
                        )
                    }
                }
            }
        },
        bottomBar = {
            if (!isFullScreenDocReaderOpen && !isVideoPlayerShowing) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (videoPlaybackState.isBackgroundAudioActive &&
                        videoPlaybackState.currentVideo != null &&
                        !videoPlaybackState.isPlayerOpen &&
                        !videoPlaybackState.isFullscreen
                    ) {
                        com.example.ui.screens.videos.BackgroundVideoMiniBar(
                            playbackState = videoPlaybackState,
                            onOpenPlayer = {
                                standaloneVideoPlayerLaunched = true
                                viewModel.videoController.reopenPlayerFromBackground()
                                activeToolId = "video_player"
                            },
                            onTogglePlayPause = { viewModel.videoController.togglePlayPause() },
                            onStop = { viewModel.videoController.stopBackgroundPlayback() }
                        )
                    }
                    if (!hideBottomNavForShortcut) {
                        LinkUpBottomNav(
                            selectedTab = selectedTab,
                            onTabSelected = { tab ->
                                if (videoPlaybackState.isPlayerOpen && !videoPlaybackState.isBackgroundAudioActive) {
                                    viewModel.videoController.exitPlayerWithoutBackground()
                                }
                                viewModel.resetSearchState()
                                standaloneVideoPlayerLaunched = false
                                isLauncherShortcutSession = false
                                activeToolId = null
                                viewModel.selectTab(tab)
                            }
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = if (isFullScreenDocReaderOpen) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            }
        ) {
            BackgroundAtmosphere()

            val readerDoc = activeReaderDocument
            if (readerDoc != null) {
                val readerDocNorm = remember(readerDoc.path) {
                    val f = File(readerDoc.path)
                    com.example.data.local.StorageScannerEngine.normalizePathKey(
                        if (f.exists()) com.example.data.local.StorageScannerEngine.safeCanonicalPath(f) else readerDoc.path
                    )
                }
                val isDocFavorite = readerDoc.isFavorite ||
                    favoritePaths.contains(readerDocNorm) ||
                    favoritePaths.contains(readerDoc.path)
                FullScreenDocumentReader(
                    document = readerDoc,
                    isFavorite = isDocFavorite,
                    contentEngine = viewModel.documentContentEngine,
                    progressStore = viewModel.documentProgressStore,
                    onToggleFavorite = { doc -> viewModel.toggleFavorite(doc) },
                    onRenameDocument = { doc, newName -> viewModel.renameDocumentForReader(doc, newName) },
                    onMoveDocument = { doc, targetDir -> viewModel.moveDocumentForReader(doc, targetDir) },
                    getQuickFolders = { viewModel.getQuickDestinationFolders() },
                    listSubdirectories = { path -> viewModel.listSubdirectories(path) },
                    onCreateFolder = { parent, name -> viewModel.createFolderForPicker(parent, name) },
                    onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                    onClose = { viewModel.closeDocumentReader() }
                )
            } else if (activeToolId != null) {
                // Separate Page for Each Tool with CONSERVING BOTH NAVIGATION BARS
                when (activeToolId) {
                    "linkup_share", "nearby_devices" -> LinkUpSharePage(
                        allAvailableFiles = allIndexedOrLoadedFiles,
                        onBackToTools = { activeToolId = null },
                        onRequestStoragePermission = requestStorageAccess,
                        onFilesChanged = {
                            viewModel.refreshStorage()
                            viewModel.galleryController.refresh(false)
                            viewModel.videoController.refreshLibrary(false)
                        },
                        externalSearchQuery = searchQuery,
                        externalTypeFilter = searchTypeFilter,
                        onClearExternalSearch = { viewModel.clearSearchQuery() },
                        onDestinationChanged = { shareDestination = it }
                    )
                    "share_anything" -> ShareAnythingPage(
                        allFiles = allIndexedOrLoadedFiles,
                        onBack = { activeToolId = null },
                        onOpenNearbyShare = { activeToolId = "linkup_share" },
                        onOpenProtectedShare = { activeToolId = "remote_sharing" },
                        onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                        externalSearchQuery = searchQuery,
                        externalTypeFilter = searchTypeFilter,
                        onClearExternalSearch = { viewModel.clearSearchQuery() }
                    )
                    "video_player", "quick_videos", "videos" -> {
                        com.example.ui.screens.videos.VideosHubScreen(
                                libraryState = videoUiState,
                                playbackState = videoPlaybackState,
                                castState = videoCastState,
                                exoPlayerProvider = { viewModel.videoController.getExoPlayer() },
                                onBack = {
                                    standaloneVideoPlayerLaunched = false
                                    activeToolId = null
                                },
                                onRequestPermissions = {
                                    videoPermissionLauncher.launch(viewModel.videoController.store.getRequiredPermissions())
                                },
                                onOpenVideo = { vid, startBeginning ->
                                    standaloneVideoPlayerLaunched = false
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
                                onShareVideo = { vid ->
                                    when (val res = com.example.util.ShareHelper.shareFiles(context, listOf(vid.toFileItem()))) {
                                        is com.example.util.ShareActionResult.Failure -> viewModel.showSnackbar(res.error)
                                        is com.example.util.ShareActionResult.Launched -> Unit
                                    }
                                },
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
                                        viewModel.showSnackbar("Unable to open system app settings")
                                    }
                                }
                            )
                    }
                    "music_player", "quick_music" -> {
                        MusicMainScreen(
                            state = musicState,
                            useTransparentBackground = true,
                            resolvePlaylistTracks = { pl -> viewModel.resolvePlaylistTracks(pl) },
                            onBack = { activeToolId = null },
                            onPlayTrack = { track, queue -> viewModel.playMusicTrack(track, queue) },
                            onPlayAll = { tracks, shuffle -> viewModel.musicController.playAll(tracks, shuffle) },
                            onPlayNext = { track -> viewModel.musicController.playNextInQueue(track) },
                            onAddToQueue = { track -> viewModel.musicController.addToQueue(track) },
                            onToggleFavorite = { track -> viewModel.toggleMusicFavorite(track) },
                            onCreatePlaylist = { name, paths -> viewModel.musicController.createPlaylist(name, paths) },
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
                            onSectionChanged = { musicActiveSection = it },
                            onRequestPermissions = {
                                musicPermissionLauncher.launch(viewModel.musicController.store.getRequiredAudioPermissions())
                            },
                            onOpenAppSettings = {
                                try {
                                    context.startActivity(com.example.util.StoragePermissionHelper.createAppDetailsSettingsIntent(context))
                                } catch (_: Exception) {
                                    viewModel.showSnackbar("Unable to open system app settings")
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
                                activeGalleryInitialPath = null
                                activeToolId = null
                            },
                            onRefresh = { viewModel.galleryController.refresh(showIndicator = true) },
                            onToggleFavorite = { img -> viewModel.galleryController.toggleFavorite(img) },
                            onShareImages = { images ->
                                when (val res = com.example.util.ShareHelper.shareFiles(context, images.map { it.toFileItem() })) {
                                    is com.example.util.ShareActionResult.Failure -> viewModel.showSnackbar(res.error)
                                    is com.example.util.ShareActionResult.Launched -> Unit
                                }
                            },
                            onDeleteImages = { images -> viewModel.deleteGalleryImages(images) },
                            onResolveImageInfo = { img -> viewModel.galleryController.resolveImageInfo(img) },
                            onRequestPermissions = {
                                galleryPermissionLauncher.launch(viewModel.galleryController.getRequiredPermissions())
                            },
                            onOpenAppSettings = {
                                try {
                                    context.startActivity(com.example.util.StoragePermissionHelper.createAppDetailsSettingsIntent(context))
                                } catch (_: Exception) {
                                    viewModel.showSnackbar("Unable to open system app settings")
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
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "documents_reader", "pdf_reader" -> {
                        val readerDocuments = remember(allIndexedOrLoadedFiles) {
                            allIndexedOrLoadedFiles.filter {
                                com.example.data.model.DocumentClassifier.isDocument(it)
                            }
                        }
                        DocumentsReaderScreen(
                            allDocuments = readerDocuments,
                            hasStoragePermission = permissionStatus.hasAnyAccess,
                            favoritePaths = favoritePaths,
                            contentEngine = viewModel.documentContentEngine,
                            progressStore = viewModel.documentProgressStore,
                            onRequestStoragePermission = requestStorageAccess,
                            onRefreshDocuments = { viewModel.refreshDocumentsIfNeeded() },
                            onOpenDocument = { doc -> viewModel.openDocumentReader(doc) },
                            onBack = {
                                viewModel.closeDocumentReader()
                                activeToolId = null
                            },
                            externalSearchQuery = searchQuery,
                            onClearExternalSearch = { viewModel.clearSearchQuery() }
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
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "compress_zip", "extract_archive" -> {
                        ZipToolScreen(
                            initialTab = if (activeToolId == "extract_archive") 1 else 0,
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
                            onShareZip = { item ->
                                when (val res = ShareHelper.shareFiles(context, listOf(item))) {
                                    is ShareActionResult.Launched -> viewModel.showSnackbar(res.message)
                                    is ShareActionResult.Failure -> viewModel.showSnackbar(res.error)
                                }
                            },
                            onDeleteZip = { item -> viewModel.deleteZipFilePermanently(item) },
                            archiveProgress = archiveProgress,
                            onRefreshZipList = { viewModel.refreshZipFilesList() },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() },
                            onActiveTabChanged = { zipActiveTab = it }
                        )
                    }
                    "file_converter" -> {
                        PremiumConverterScreen(
                            allFiles = allIndexedOrLoadedFiles,
                            onConvertFile = { file, fmt, subdir -> viewModel.convertFileOp(file, fmt, subdir) },
                            onBack = { activeToolId = null },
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
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "text_editor" -> {
                        TextEditorPage(
                            fileItem = activeTextEditorFile,
                            initialContent = activeTextEditorFile?.let {
                                File(it.path).takeIf { f -> f.exists() && f.canRead() }?.readText()
                            } ?: "",
                            onSave = { existing, name, content, conflictAction ->
                                viewModel.saveTextDocumentOp(existing, name, content, conflictAction)
                            },
                            onBack = {
                                viewModel.closeTextEditor()
                                activeToolId = null
                            },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "storage_analyzer" -> {
                        StorageAnalyzerPage(
                            breakdown = viewModel.getCategoryStorageBreakdown(),
                            storageDevice = storageDevices.firstOrNull { it.source == StorageSource.LOCAL },
                            dashboardStats = dashboardStats,
                            scanState = scanState,
                            onRescan = { viewModel.manualRescan() },
                            onCleanCache = { viewModel.cleanJunkCache() },
                            onBack = {
                                viewModel.closeStorageAnalyzer()
                                activeToolId = null
                            }
                        )
                    }
                    "large_files", "discovery_large_files",
                    "clean_duplicates", "discovery_duplicates",
                    "discovery_empty_folders",
                    "discovery_old_downloads",
                    "discovery_recently_modified" -> {
                        DiscoveryToolRoute(
                            toolId = activeToolId!!,
                            viewModel = viewModel,
                            context = context,
                            hasStoragePermission = permissionStatus.hasAnyAccess,
                            requestStorageAccess = requestStorageAccess,
                            openFileItem = openFileItem,
                            searchQuery = searchQuery,
                            searchTypeFilter = searchTypeFilter,
                            onNavigateToFolder = { path ->
                                viewModel.loadDirectory(path)
                                activeToolId = null
                                viewModel.selectTab(1)
                            },
                            onBack = { activeToolId = null }
                        )
                    }
                    "storage_cleaner" -> {
                        CleanerUtilityPage(
                            allFiles = allIndexedOrLoadedFiles,
                            onDeleteFiles = { filesToDelete ->
                                viewModel.moveFilesToTrash(filesToDelete)
                            },
                            onBack = { activeToolId = null },
                            onScanDuplicates = { viewModel.findDuplicateGroupsOp() },
                            onOpenFile = openFileItem,
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() }
                        )
                    }
                    "all_tools" -> {
                        AllToolsHubPage(
                            onCleanDuplicates = { activeToolId = "clean_duplicates" },
                            onCleanEmptyFolders = { viewModel.cleanEmptyFolders() },
                            onBatchRename = { activeToolId = "batch_file_studio" },
                            onCalculateChecksum = { activeToolId = "file_integrity" },
                            onBack = { activeToolId = null }
                        )
                    }
                    "private_vault" -> {
                        if (!appSettings.privateVaultEnabled) {
                            LaunchedEffect(Unit) {
                                viewModel.showSnackbar("Private Vault is disabled in Privacy & Security settings")
                                activeToolId = null
                            }
                        } else {
                            LinkUpVaultContainer(
                                availableFiles = allIndexedOrLoadedFiles,
                                vaultManager = viewModel.vaultManager,
                                vaultRepository = viewModel.secureVaultRepository,
                                onBackToTools = {
                                    viewModel.closeVaultDialog()
                                    activeToolId = null
                                },
                                onOpenPremiumPaywall = { viewModel.openPremium() },
                                onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                                externalSearchQuery = searchQuery,
                                externalTypeFilter = searchTypeFilter,
                                onClearExternalSearch = { viewModel.clearSearchQuery() },
                                onModeChanged = { vaultMode = it }
                            )
                        }
                    }
                    "app_lock" -> {
                        AppLockPage(
                            isAppLockEnabled = appSettings.appLockEnabled,
                            isFingerprintEnabled = appSettings.fingerprintEnabled,
                            isFaceEnabled = appSettings.faceEnabled,
                            autoLockTimeoutMs = appSettings.autoLockTimeoutMs,
                            onToggleAppLock = { enable ->
                                viewModel.setAppLockEnabled(enable)
                                viewModel.showSnackbar(if (enable) "App Lock activated" else "App Lock deactivated")
                            },
                            onToggleFingerprint = { enabled ->
                                viewModel.setFingerprintEnabled(enabled)
                                viewModel.showSnackbar(if (enabled) "Fingerprint unlock enabled" else "Fingerprint unlock disabled")
                            },
                            onToggleFace = { enabled ->
                                viewModel.setFaceEnabled(enabled)
                                viewModel.showSnackbar(if (enabled) "Face ID unlock enabled" else "Face ID unlock disabled")
                            },
                            onAutoLockTimeoutChange = { ms -> viewModel.setAutoLockTimeoutMs(ms) },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                            onBack = { activeToolId = null }
                        )
                    }
                    "secure_transfer" -> {
                        SecureTransferPage(
                            allFiles = allIndexedOrLoadedFiles,
                            onCreateEncryptedArchive = { list, name, pw -> viewModel.compressToZipOp(list, name, pw) },
                            onBack = { activeToolId = null },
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
                                    activeToolId = "subscription_page"
                                } else {
                                    openFileItem(rec.toFileItem())
                                }
                            },
                            onUnhideRecord = { rec ->
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    activeToolId = "subscription_page"
                                } else {
                                    viewModel.unhideItem(rec)
                                }
                            },
                            onRenameRecord = { rec, newName ->
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    activeToolId = "subscription_page"
                                } else {
                                    viewModel.renameHiddenItem(rec, newName)
                                }
                            },
                            onMoveRecord = { rec, targetDir, keepHidden ->
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    activeToolId = "subscription_page"
                                } else {
                                    viewModel.moveHiddenItem(rec, targetDir, keepHidden)
                                }
                            },
                            onShareRecord = { rec ->
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    activeToolId = "subscription_page"
                                } else if (rec.isDirectory) {
                                    viewModel.showSnackbar("Folders cannot be shared directly. ZIP or unhide first.")
                                } else {
                                    when (val res = ShareHelper.shareFiles(context, listOf(rec.toFileItem()))) {
                                        is ShareActionResult.Launched -> viewModel.showSnackbar(res.message)
                                        is ShareActionResult.Failure -> viewModel.showSnackbar(res.error)
                                    }
                                }
                            },
                            onDeleteRecord = { rec ->
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    activeToolId = "subscription_page"
                                } else {
                                    viewModel.deleteHiddenItemPermanently(rec)
                                }
                            },
                            listFolderChildren = { rec -> viewModel.listHiddenFolderChildren(rec) },
                            onBack = { activeToolId = null },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() },
                            hasStoragePermission = permissionStatus.hasAnyAccess || viewModel.hasStoragePermission(),
                            onRequestStoragePermission = requestStorageAccess,
                            isScanning = isScanningHiddenItems,
                            onScanHiddenItems = { viewModel.scanHiddenItems() },
                            isPremiumActive = isPremiumActive,
                            onOpenPremiumPaywall = { activeToolId = "subscription_page" }
                        )
                    }
                    "advanced_transfer" -> {
                        AdvancedTransferPage(
                            onOpenNearbyDiscovery = { activeToolId = "nearby_devices" },
                            onOpenProtectedShare = { activeToolId = "secure_transfer" },
                            onOpenSystemShare = { activeToolId = "share_anything" },
                            onOpenWifiTransfer = { activeToolId = "premium_wifi_transfer" },
                            onBack = { activeToolId = null }
                        )
                    }
                    "batch_operations" -> {
                        BatchOperationsPage(
                            onOpenBatchStudio = { activeToolId = "batch_file_studio" },
                            onOpenZipCompress = { activeToolId = "compress_zip" },
                            onOpenDuplicateCleaner = { activeToolId = "clean_duplicates" },
                            onCleanEmptyFolders = { viewModel.cleanEmptyFolders() },
                            onBack = { activeToolId = null }
                        )
                    }
                    "premium" -> {
                        PremiumDashboardPage(
                            onOpenTool = { toolId -> activeToolId = toolId },
                            onManageSubscription = { viewModel.openPremium() },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    // 1. Advanced File Converter
                    "premium_converter" -> {
                        PremiumConverterScreen(
                            allFiles = allIndexedOrLoadedFiles,
                            onConvertFile = { file, fmt, subdir -> viewModel.convertFileOp(file, fmt, subdir) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    // 2. Premium Wi-Fi Transfer
                    "premium_wifi_transfer" -> {
                        PremiumWifiTransferScreen(
                            allFiles = allIndexedOrLoadedFiles,
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    // 3. Remote Sharing
                    "remote_sharing" -> {
                        RemoteSharingScreen(
                            allFiles = allIndexedOrLoadedFiles,
                            onCreateProtectedBundle = { list, name, pw -> viewModel.compressToZipOp(list, name, pw) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() }
                        )
                    }
                    // 4. Batch File Studio
                    "batch_file_studio" -> {
                        BatchFileStudioScreen(
                            allFiles = allIndexedOrLoadedFiles,
                            onBatchRename = { items, find, repl, pre, suf, seq ->
                                viewModel.batchRenameDetailedOp(items, find, repl, pre, suf, seq)
                            },
                            onBatchMoveOrCopy = { items, folder, move ->
                                viewModel.batchCopyOrMoveOp(items, folder, move)
                            },
                            onBatchOrganize = { items ->
                                viewModel.batchOrganizeByCategoryOp(items)
                            },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() }
                        )
                    }
                    // 5. PDF Professional Toolkit
                    "pdf_professional" -> {
                        PdfProfessionalScreen(
                            allFiles = allIndexedOrLoadedFiles,
                            onInspectPdf = { file -> viewModel.inspectPdfOp(file) },
                            onMergePdfs = { list, name -> viewModel.mergePdfsOp(list, name) },
                            onSplitPdf = { file, name, range -> viewModel.splitPdfOp(file, name, range) },
                            onCompressPdf = { file, quality, maxDim, out -> viewModel.compressPdfOp(file, quality, maxDim, out) },
                            onRotatePdf = { file, degrees, range, out -> viewModel.rotatePdfOp(file, degrees, range, out) },
                            onWatermarkPdf = { file, text, out -> viewModel.watermarkPdfOp(file, text, out) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    // 6. Image Studio
                    "image_studio" -> {
                        val images = allIndexedOrLoadedFiles.filter { it.category == FileCategory.IMAGES }
                        ImageStudioScreen(
                            allFiles = images,
                            onInspectImage = { file -> viewModel.inspectImageOp(file) },
                            onSaveImage = { file, config, out -> viewModel.processImageOp(file, config, out) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    // 7. Audio & Video Studio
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
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    // 8. Advanced Storage Analyzer
                    "advanced_storage_analyzer" -> {
                        AdvancedStorageAnalyzerScreen(
                            devices = storageDevices,
                            allFiles = allIndexedOrLoadedFiles,
                            categorySizes = viewModel.getCategoryStorageBreakdown(),
                            onRescan = { viewModel.manualRescan() },
                            onScanDuplicates = { viewModel.findDuplicateGroupsOp() },
                            onDeleteFiles = { filesToDelete ->
                                viewModel.moveFilesToTrash(filesToDelete)
                            },
                            onOpenFile = openFileItem,
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    // 9. Private Vault Plus
                    "private_vault_plus" -> {
                        LinkUpVaultContainer(
                            availableFiles = allIndexedOrLoadedFiles,
                            vaultManager = viewModel.vaultManager,
                            vaultRepository = viewModel.secureVaultRepository,
                            onBackToTools = { activeToolId = null },
                            onOpenPremiumPaywall = { viewModel.openPremium() },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() },
                            onModeChanged = { vaultMode = it }
                        )
                    }
                    // 10. Cloud Backup & Sync
                    "cloud_backup_sync" -> {
                        CloudBackupSyncScreen(
                            storageRootPath = viewModel.fileRepository.getRootPath(),
                            externalAccounts = externalAccounts,
                            onCreateBackupArchive = { paths, name, pw -> viewModel.createLocalBackupZipOp(paths, name, pw) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    // 11. Advanced Archive Manager
                    "advanced_archive_manager" -> {
                        AdvancedArchiveManagerScreen(
                            allFiles = allIndexedOrLoadedFiles,
                            onCompress = { list, name, pw, level -> viewModel.compressToZipOp(list, name, pw, level) },
                            onExtract = { file, pw -> viewModel.extractZipOp(file, pw) },
                            onInspectZip = { file, pw -> viewModel.inspectZipOp(file, pw) },
                            onVerifyZip = { file, pw -> viewModel.verifyArchiveOp(file, pw) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() },
                            onModeChanged = { archiveManagerMode = it }
                        )
                    }
                    // 12. AI File Assistant
                    "ai_file_assistant" -> {
                        AiFileAssistantScreen(
                            allFiles = allIndexedOrLoadedFiles,
                            onAskAi = { query, attached -> viewModel.runLocalAiAssistantOp(query, attached) },
                            onApplyOrganization = { files -> viewModel.batchOrganizeByCategoryOp(files) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    // 12.5. Scan & Convert (Premium Tool)
                    "scan_convert", "scan_pictures" -> {
                        ScanConvertScreen(
                            allFiles = allIndexedOrLoadedFiles,
                            isPremiumActive = viewModel.vaultManager.isPremiumActive(),
                            onOpenPremiumPaywall = { activeToolId = "subscription_page" },
                            onImagesToPdf = { imgs, outName -> viewModel.imagesToPdfOp(imgs, outName) },
                            onTextToPdf = { title, body, outName -> viewModel.textToPdfOp(title, body, outName) },
                            onExtractPdfText = { file, pageOneBased -> viewModel.extractPdfTextOp(file, pageOneBased) },
                            onExportText = { name, content -> viewModel.exportTextReportOp(name, content, false) },
                            onProcessImage = { file, config, outName -> viewModel.processImageOp(file, config, outName) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    // 13. Block Note (Premium Tool)
                    "block_note", "digital_notes", "notes" -> {
                        DigitalNotesScreen(
                            noteRepository = viewModel.noteRepository,
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                            externalSearchQuery = searchQuery,
                            onClearExternalSearch = { viewModel.clearSearchQuery() },
                            onScreenChanged = { blockNoteScreen = it }
                        )
                    }
                    // 14. Complete Tasks Tool (Premium)
                    "tasks_tool", "tasks" -> {
                        TasksToolRoute(
                            viewModel = viewModel,
                            tasks = allTasks,
                            focusedTaskId = focusedTaskIdForScreen,
                            onConsumeFocusedTask = { focusedTaskIdForScreen = null },
                            initialCategory = initialTasksCategoryForScreen,
                            onConsumeInitialCategory = { initialTasksCategoryForScreen = null },
                            searchQuery = searchQuery,
                            isPremiumActive = isPremiumActive,
                            onOpenPremiumPaywall = { activeToolId = "subscription_page" },
                            onBack = {
                                focusedTaskIdForScreen = null
                                initialTasksCategoryForScreen = null
                                activeToolId = null
                            }
                        )
                    }
                    // Account & Profile Page
                    "account_profile", "user_profile" -> {
                        AccountProfilePage(
                            vaultManager = viewModel.vaultManager,
                            storageDevices = storageDevices,
                            categoryBreakdown = viewModel.getCategoryStorageBreakdown(),
                            onCleanCache = { viewModel.cleanJunkCache() },
                            onOpenStorageAnalyzer = { activeToolId = "storage_analyzer" },
                            onOpenPremium = { activeToolId = "subscription_page" },
                            authManager = viewModel.authManager,
                            onOpenLogin = {
                                activeToolId = null
                                isLauncherShortcutSession = false
                                viewModel.authManager.exitGuestToLogin()
                            },
                            onOpenSignUp = {
                                activeToolId = null
                                isLauncherShortcutSession = false
                                viewModel.authManager.exitGuestToLogin()
                            },
                            onLogout = {
                                activeToolId = null
                                isLauncherShortcutSession = false
                                viewModel.closeProfile()
                                viewModel.selectTab(2)
                            },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                            twoFactorEnabled = appSettings.twoFactorEnabled,
                            onToggleTwoFactor = { viewModel.setTwoFactorEnabled(it) },
                            connectedExternalCount = externalAccounts.size
                        )
                    }
                    // Dedicated Intro / Walkthrough Pages
                    "intro_pages", "intro", "walkthrough", "onboarding" -> {
                        IntroWalkthroughScreen(
                            onCompleteIntro = {
                                viewModel.authManager.setIntroCompleted(true)
                                activeToolId = null
                            },
                            onNavigateToAuth = {
                                viewModel.authManager.setIntroCompleted(true)
                                activeToolId = null
                            }
                        )
                    }
                    // LinkUp Pro Subscription Single Page
                    "subscription_page", "premium_subscription", "pro_subscription", "subscription", "premium_paywall" -> {
                        LinkUpSubscriptionPage(
                            vaultManager = viewModel.vaultManager,
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    // Legacy & Alias mappings
                    "ai_assistant" -> {
                        AiFileAssistantScreen(
                            allFiles = allIndexedOrLoadedFiles,
                            onAskAi = { query, attached -> viewModel.runLocalAiAssistantOp(query, attached) },
                            onApplyOrganization = { files -> viewModel.batchOrganizeByCategoryOp(files) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "smart_cleanup", "storage_intelligence" -> {
                        AdvancedStorageAnalyzerScreen(
                            devices = storageDevices,
                            allFiles = allIndexedOrLoadedFiles,
                            categorySizes = viewModel.getCategoryStorageBreakdown(),
                            onRescan = { viewModel.manualRescan() },
                            onScanDuplicates = { viewModel.findDuplicateGroupsOp() },
                            onDeleteFiles = { filesToDelete ->
                                viewModel.moveFilesToTrash(filesToDelete)
                            },
                            onOpenFile = openFileItem,
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "private_vault_pro" -> {
                        val securedItems by viewModel.securedVaultItems.collectAsState()
                        PrivateVaultPlusScreen(
                            vaultManager = viewModel.vaultManager,
                            securedItems = securedItems,
                            allFiles = allIndexedOrLoadedFiles,
                            onSaveNote = { title, content, cat -> viewModel.saveSecuredNote(title, content, cat) },
                            onEncryptFile = { file -> viewModel.moveToVault(file) },
                            onDelete = { item -> viewModel.deleteSecuredItem(item) },
                            onRestore = { item -> viewModel.restoreSecuredItem(item) },
                            onDecryptNote = { item -> viewModel.decryptSecuredNote(item) },
                            onExportEncryptedBackup = { pw -> viewModel.exportEncryptedVaultBackupOp(pw) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() }
                        )
                    }
                    "cloud_transfer" -> {
                        CloudBackupSyncScreen(
                            storageRootPath = viewModel.fileRepository.getRootPath(),
                            externalAccounts = externalAccounts,
                            onCreateBackupArchive = { paths, name, pw -> viewModel.createLocalBackupZipOp(paths, name, pw) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "document_studio" -> {
                        PdfProfessionalScreen(
                            allFiles = allIndexedOrLoadedFiles,
                            onInspectPdf = { file -> viewModel.inspectPdfOp(file) },
                            onMergePdfs = { list, name -> viewModel.mergePdfsOp(list, name) },
                            onSplitPdf = { file, name, range -> viewModel.splitPdfOp(file, name, range) },
                            onCompressPdf = { file, quality, maxDim, out -> viewModel.compressPdfOp(file, quality, maxDim, out) },
                            onRotatePdf = { file, degrees, range, out -> viewModel.rotatePdfOp(file, degrees, range, out) },
                            onWatermarkPdf = { file, text, out -> viewModel.watermarkPdfOp(file, text, out) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "smart_photo_studio" -> {
                        val images = allIndexedOrLoadedFiles.filter { it.category == FileCategory.IMAGES }
                        ImageStudioScreen(
                            allFiles = images,
                            onInspectImage = { file -> viewModel.inspectImageOp(file) },
                            onSaveImage = { file, config, out -> viewModel.processImageOp(file, config, out) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "archive_master" -> {
                        AdvancedArchiveManagerScreen(
                            allFiles = allIndexedOrLoadedFiles,
                            onCompress = { list, name, pw, level -> viewModel.compressToZipOp(list, name, pw, level) },
                            onExtract = { file, pw -> viewModel.extractZipOp(file, pw) },
                            onInspectZip = { file, pw -> viewModel.inspectZipOp(file, pw) },
                            onVerifyZip = { file, pw -> viewModel.verifyArchiveOp(file, pw) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() },
                            onModeChanged = { archiveManagerMode = it }
                        )
                    }
                    "media_converter" -> {
                        PremiumConverterScreen(
                            allFiles = allIndexedOrLoadedFiles,
                            onConvertFile = { file, fmt, subdir -> viewModel.convertFileOp(file, fmt, subdir) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "secure_sharing" -> {
                        RemoteSharingScreen(
                            allFiles = allIndexedOrLoadedFiles,
                            onCreateProtectedBundle = { list, name, pw -> viewModel.compressToZipOp(list, name, pw) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() }
                        )
                    }
                    "file_history" -> {
                        val trashList by viewModel.trashItems.collectAsState()
                        FileHistoryRecoveryPage(
                            trashItems = trashList,
                            allFiles = allIndexedOrLoadedFiles,
                            onRestoreItem = { item -> viewModel.restoreTrashItem(item) },
                            onPermanentDeleteItem = { item -> viewModel.permanentlyDeleteTrashItem(item) },
                            onEmptyTrash = { viewModel.emptyTrash() },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "file_integrity" -> {
                        FileIntegritySecurityPage(
                            allFiles = allIndexedOrLoadedFiles,
                            onInspectSecurity = { file -> viewModel.inspectDeveloperFileOp(file) },
                            onExportReport = { name, content, asPdf -> viewModel.exportTextReportOp(name, content, asPdf) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "network_storage" -> {
                        NetworkStorageProPage(
                            storageDevices = storageDevices,
                            onOpenPath = { path ->
                                viewModel.loadDirectory(path)
                                activeToolId = null
                                viewModel.selectTab(1)
                            },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "automation_center" -> {
                        AutomationCenterPage(
                            allFiles = allIndexedOrLoadedFiles,
                            onOrganizeDownloads = { files -> viewModel.batchOrganizeByCategoryOp(files) },
                            onCleanEmptyFolders = { viewModel.cleanEmptyFolders() },
                            onCleanJunkCache = { viewModel.cleanJunkCache() },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "file_comparison" -> {
                        FileComparisonPage(
                            allFiles = allIndexedOrLoadedFiles,
                            onCompareFiles = { a, b -> viewModel.compareFilesOp(a, b) },
                            onExportReport = { name, content, asPdf -> viewModel.exportTextReportOp(name, content, asPdf) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "dual_pane_explorer" -> {
                        DualPaneExplorerPage(
                            onTransferBetweenPanes = { file, targetDir, move ->
                                viewModel.batchCopyOrMoveOp(listOf(file), targetDir, move)
                            },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "developer_tools" -> {
                        DeveloperToolsPage(
                            allFiles = allIndexedOrLoadedFiles,
                            onInspectDeveloperFile = { file -> viewModel.inspectDeveloperFileOp(file) },
                            onExportReport = { name, content, asPdf -> viewModel.exportTextReportOp(name, content, asPdf) },
                            onBack = { activeToolId = null },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
                        )
                    }
                    "quick_downloads" -> {
                        QuickAccessDownloadsPage(
                            allFiles = downloadFiles,
                            onClearCache = { viewModel.clearDownloadsCache() },
                            onCreateSampleDownload = { name -> viewModel.createSampleDownloadFile(name) },
                            onOpenFile = { file -> openFileItem(file) },
                            onBrowseFiles = {
                                viewModel.setFilterCategory(FileCategory.DOWNLOADS)
                                activeToolId = null
                                viewModel.selectTab(1)
                            },
                            onBack = { activeToolId = null },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() },
                            onOpenWithFile = { file ->
                                openWithExternalApp(file.name, file.path, file.contentUriString, file.mimeType)
                            }
                        )
                    }
                    // "quick_videos" is handled in the unified "video_player", "quick_videos", "videos" branch above.
                    "quick_documents", "documents" -> {
                        LaunchedEffect(permissionStatus.hasAnyAccess) {
                            viewModel.refreshDocumentsIfNeeded()
                        }
                        DocumentsScreen(
                            allDocuments = documentFiles,
                            hasStoragePermission = permissionStatus.hasAnyAccess,
                            confirmBeforeDelete = appSettings.confirmBeforeDelete,
                            onRequestStoragePermission = requestStorageAccess,
                            onOpenDocument = { doc -> openFileItem(doc) },
                            onShareDocument = { doc ->
                                when (val res = com.example.util.ShareHelper.shareFiles(context, listOf(doc))) {
                                    is com.example.util.ShareActionResult.Failure -> viewModel.showSnackbar(res.error)
                                    is com.example.util.ShareActionResult.Launched -> Unit
                                }
                            },
                            onRenameDocument = { doc, newName -> viewModel.renameFile(doc, newName) },
                            onMoveDocument = { doc, destPath -> viewModel.moveFile(doc, destPath) },
                            onCopyDocument = { doc, destPath -> viewModel.copyFile(doc, destPath) },
                            onDeleteDocument = { doc -> viewModel.moveToTrash(doc) },
                            getQuickFolders = { viewModel.getQuickDestinationFolders() },
                            listSubdirectories = { path -> viewModel.listSubdirectories(path) },
                            onCreateFolder = { parent, name -> viewModel.createFolderForPicker(parent, name) },
                            favoritePaths = favoritePaths,
                            onToggleFavorite = { doc -> viewModel.toggleFavorite(doc) },
                            onBack = { activeToolId = null },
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
                            onPickSystemRestoreFolder = {
                                restoreTreePickerLauncher.launch(null)
                            },
                            onDismissMissingLocation = {
                                viewModel.dismissMissingLocationPrompt()
                            },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                            onBack = { activeToolId = null },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() }
                        )
                    }
                    "quick_favorite", "favorites" -> {
                        FavoritesScreen(
                            favoriteItems = favoriteItems,
                            onOpenItem = { favItem ->
                                if (!favItem.isAvailable) {
                                    viewModel.showSnackbar("\"${favItem.name}\" is no longer available on this device. Remove it from Favorites or restore it first.")
                                } else {
                                    val asFileItem = favItem.toFileItem()
                                    openFileItem(asFileItem)
                                    if (favItem.isDirectory) {
                                        activeToolId = null
                                    }
                                }
                            },
                            onShareItem = { favItem ->
                                when {
                                    favItem.isDirectory ->
                                        viewModel.showSnackbar("Folders cannot be shared directly.")
                                    !favItem.isAvailable ->
                                        viewModel.showSnackbar("\"${favItem.name}\" is unavailable on disk and cannot be shared.")
                                    else -> {
                                        when (val res = com.example.util.ShareHelper.shareFiles(context, listOf(favItem.toFileItem()))) {
                                            is com.example.util.ShareActionResult.Failure -> viewModel.showSnackbar(res.error)
                                            is com.example.util.ShareActionResult.Launched -> Unit
                                        }
                                    }
                                }
                            },
                            onRemoveFavorite = { favItem ->
                                viewModel.removeFavoriteItem(favItem)
                            },
                            onRemoveSelected = { items ->
                                viewModel.removeSelectedFavoriteItems(items)
                            },
                            onBack = { activeToolId = null },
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
                    }
                    "quick_cloud_storage" -> {
                        com.example.ui.screens.cloud.CloudStorageScreen(
                            accounts = cloudAccounts,
                            browserState = cloudBrowserState,
                            activeTransfers = cloudTransfers,
                            isConnectingAuth = isConnectingCloudAuth,
                            authErrorMessage = cloudAuthError,
                            onBackToQuickAccess = {
                                viewModel.cloudController.closeBrowser()
                                activeToolId = null
                            },
                            onOpenAccountFolder = { account ->
                                viewModel.cloudController.openAccountFolder(account)
                            },
                            onCloseAccountBrowser = {
                                viewModel.cloudController.closeBrowser()
                            },
                            onNavigateIntoFolder = { folder ->
                                viewModel.cloudController.navigateIntoFolder(folder)
                            },
                            onNavigateBackFolder = {
                                viewModel.cloudController.navigateBackFolder()
                            },
                            onNavigateToBreadcrumb = { idx ->
                                viewModel.cloudController.navigateToBreadcrumb(idx)
                            },
                            onRefreshCurrentFolder = {
                                viewModel.cloudController.refreshCurrentFolder()
                            },
                            onRefreshAccount = { account ->
                                viewModel.cloudController.refreshAccountConnection(account.id)
                            },
                            onDisconnectAccount = { account ->
                                viewModel.cloudController.disconnectAccount(account.id)
                            },
                            onOpenCloudFile = { item ->
                                viewModel.cloudController.prepareLocalCopyForOpenOrShare(item) { localCopy ->
                                    openFileItem(localCopy)
                                }
                            },
                            onDownloadCloudFile = { item ->
                                viewModel.cloudController.downloadCloudFile(item)
                            },
                            onShareCloudFile = { item ->
                                viewModel.cloudController.prepareLocalCopyForOpenOrShare(item) { localCopy ->
                                    when (val res = com.example.util.ShareHelper.shareFiles(context, listOf(localCopy))) {
                                        is com.example.util.ShareActionResult.Failure -> viewModel.showSnackbar(res.error)
                                        is com.example.util.ShareActionResult.Launched -> Unit
                                    }
                                }
                            },
                            onUploadSelectedUri = { accountId, uri, folderId ->
                                viewModel.cloudController.uploadUriToCloud(accountId, uri, folderId)
                            },
                            onCreateCloudFolder = { name ->
                                viewModel.cloudController.createFolder(name)
                            },
                            onRenameCloudItem = { item, newName ->
                                viewModel.cloudController.renameItem(item, newName)
                            },
                            onMoveCloudItem = { item, targetFolder ->
                                viewModel.cloudController.moveItem(item, targetFolder)
                            },
                            onCopyCloudItem = { item, targetFolder ->
                                viewModel.cloudController.copyItem(item, targetFolder)
                            },
                            onDeleteCloudItem = { item ->
                                viewModel.cloudController.deleteItem(item)
                            },
                            onListSubfoldersForPicker = { accountId, folderId ->
                                viewModel.cloudController.listSubfoldersForPicker(accountId, folderId)
                            },
                            onCancelTransfer = { workId ->
                                viewModel.cloudController.cancelTransfer(workId)
                            },
                            onDismissTransfer = { workId ->
                                viewModel.cloudController.dismissCompletedTransfer(workId)
                            },
                            onSignInWithGoogle = launchGoogleDriveSignIn,
                            onCancelGoogleAuth = {
                                viewModel.cloudController.cancelPendingOAuth()
                            },
                            onClearAuthError = {
                                viewModel.cloudController.clearAuthFeedback()
                            },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() }
                        )
                    }
                    else -> {
                        activeToolId = null
                    }
                }
            } else {
                val perfProfile = com.example.util.LocalDevicePerformanceProfile.current
                val transitionDuration = if (perfProfile.enableComplexAnimations && appSettings.animationsEnabled) 180 else 0
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        if (transitionDuration == 0) {
                            fadeIn(animationSpec = androidx.compose.animation.core.snap()) togetherWith
                                fadeOut(animationSpec = androidx.compose.animation.core.snap())
                        } else {
                            fadeIn(animationSpec = androidx.compose.animation.core.tween(transitionDuration)) togetherWith
                                fadeOut(animationSpec = androidx.compose.animation.core.tween(transitionDuration))
                        }
                    },
                    label = "screen_transition"
                ) { tab ->
                    when (tab) {
                        0 -> ExploreScreen(
                            storageDevice = storageDevices.firstOrNull { it.source == StorageSource.LOCAL },
                            recentFiles = recentFiles,
                            notes = allNotes,
                            isPlayingAudio = isPlayingAudio,
                            onFreeUpSpace = { activeToolId = "discovery_large_files" },
                            onFindDuplicates = { activeToolId = "discovery_duplicates" },
                            onOrganizeDownloads = { activeToolId = "discovery_old_downloads" },
                            onProtectFiles = { activeToolId = "private_vault" },
                            onCategoryClick = { cat ->
                                viewModel.selectTab(1)
                                viewModel.setFilterCategory(cat)
                            },
                            onToggleAudio = { viewModel.toggleAudioPlayback() },
                            onOpenNote = { _ -> activeToolId = "block_note" },
                            onNewNote = {
                                viewModel.addNote("Quick Task ${System.currentTimeMillis() % 1000}", "Created from Explore tab", category = "TASKS")
                            },
                            onToggleNoteDone = { note -> viewModel.toggleNoteDone(note) },
                            onFileClick = { file -> openFileItem(file) },
                            onOpenStorageDashboard = { activeToolId = "storage_analyzer" },
                            onOpenTool = { toolId ->
                                if ((toolId == "tasks_tool" || toolId == "hidden_files") && !viewModel.vaultManager.isPremiumActive()) {
                                    activeToolId = "subscription_page"
                                } else {
                                    activeToolId = toolId
                                }
                            },
                            onOpenPremium = { activeToolId = "subscription_page" },
                            vaultManager = viewModel.vaultManager,
                            musicUiState = musicState,
                            onMusicPrevious = { viewModel.musicController.skipPrevious() },
                            onMusicNext = { viewModel.musicController.skipNext() },
                            storageInsights = storageInsights,
                            onRefreshStorageInsights = { viewModel.refreshExploreStorageInsights() },
                            onAddTask = { title, details ->
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    activeToolId = "subscription_page"
                                } else {
                                    viewModel.createTask(
                                        title = title,
                                        description = details,
                                        dueAtMillis = com.example.data.model.TaskDateTimeHelper.defaultDueAtMillisForToday()
                                    )
                                }
                            },
                            tasks = allTasks,
                            onOpenTasksPage = {
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    activeToolId = "subscription_page"
                                } else {
                                    initialTasksCategoryForScreen = null
                                    activeToolId = "tasks_tool"
                                }
                            },
                            onOpenUpcomingTasks = {
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    activeToolId = "subscription_page"
                                } else {
                                    initialTasksCategoryForScreen = com.example.data.model.TaskCategoryTab.UPCOMING
                                    activeToolId = "tasks_tool"
                                }
                            },
                            onOpenTaskDetails = { task ->
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    activeToolId = "subscription_page"
                                } else {
                                    focusedTaskIdForScreen = task.id
                                    activeToolId = "tasks_tool"
                                }
                            },
                            onToggleTaskComplete = { task ->
                                if (viewModel.vaultManager.isPremiumActive()) {
                                    viewModel.toggleTaskCompletion(task)
                                } else {
                                    activeToolId = "subscription_page"
                                }
                            },
                            onCreateTask = { title, desc, dueAt, hasTime, priority, reminder, reminderAt, repeat ->
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    activeToolId = "subscription_page"
                                } else {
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
                                }
                            },
                            onOpenLargeFiles = { activeToolId = "discovery_large_files" },
                            onOpenDuplicateFiles = { activeToolId = "discovery_duplicates" },
                            onOpenEmptyFolders = { activeToolId = "discovery_empty_folders" },
                            onOpenOldDownloads = { activeToolId = "discovery_old_downloads" },
                            onOpenRecentlyModified = { activeToolId = "discovery_recently_modified" },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() }
                        )

                        1 -> {
                            val availableFileSources = remember(storageDevices, cloudAccounts) {
                                val physical = storageDevices
                                    .filter { it.isConnected && it.totalBytes > 0L }
                                    .map { it.source }
                                    .distinct()
                                val base = if (physical.isNotEmpty()) physical else listOf(StorageSource.LOCAL)
                                val hasConnectedDrive = cloudAccounts.any {
                                    it.provider == com.example.data.cloud.CloudProvider.GOOGLE_DRIVE &&
                                        it.status == com.example.data.cloud.CloudConnectionStatus.CONNECTED
                                }
                                if (hasConnectedDrive && StorageSource.GOOGLE_DRIVE !in base) {
                                    base + StorageSource.GOOGLE_DRIVE
                                } else {
                                    base
                                }
                            }
                            val selectedItemsForBar = remember(selectedFiles, filesInCurrentDir, indexedFiles) {
                                (filesInCurrentDir + indexedFiles)
                                    .filter { selectedFiles.contains(it.id) }
                                    .distinctBy { it.path }
                            }
                            FilesScreen(
                                currentSource = currentSource,
                                availableSources = availableFileSources,
                                currentPath = currentPath,
                                files = filesInCurrentDir,
                                viewMode = viewMode,
                                sortBy = sortBy,
                                sortAscending = sortAscending,
                                selectedCategory = selectedCategory,
                                selectedFiles = selectedFiles,
                                isMultiSelectMode = viewModel.isMultiSelectMode,
                                hasClipboard = viewModel.hasClipboardContent,
                                onSourceChange = { source ->
                                    if (source == StorageSource.GOOGLE_DRIVE) {
                                        val match = cloudAccounts.firstOrNull {
                                            it.provider == com.example.data.cloud.CloudProvider.GOOGLE_DRIVE &&
                                                it.status == com.example.data.cloud.CloudConnectionStatus.CONNECTED
                                        } ?: cloudAccounts.firstOrNull {
                                            it.provider == com.example.data.cloud.CloudProvider.GOOGLE_DRIVE
                                        }
                                        if (match != null) {
                                            viewModel.cloudController.openAccountFolder(match)
                                            activeToolId = "quick_cloud_storage"
                                        } else {
                                            viewModel.setSource(source)
                                        }
                                    } else {
                                        viewModel.setSource(source)
                                    }
                                },
                            onNavigateTo = { path -> viewModel.loadDirectory(path) },
                            onNavigateUp = { viewModel.navigateUp() },
                            onToggleViewMode = {
                                viewModel.setViewMode(
                                    if (viewMode == com.example.ui.viewmodel.ViewMode.LIST) com.example.ui.viewmodel.ViewMode.GRID
                                    else com.example.ui.viewmodel.ViewMode.LIST
                                )
                            },
                            onSortChange = { sort -> viewModel.setSortBy(sort) },
                            onCategoryChange = { cat -> viewModel.setFilterCategory(cat) },
                            onFileClick = { file -> openFileItem(file) },
                            onFileLongClick = { file -> viewModel.toggleFileSelection(file.id) },
                            onFileFavoriteToggle = { file -> viewModel.toggleFavorite(file) },
                            onFileMoreClick = { file -> sheetFileItem = file },
                            onSelectAll = { viewModel.selectAll() },
                            onClearSelection = { viewModel.clearSelection() },
                            onDeleteSelected = { viewModel.moveSelectedToTrash() },
                            onCopySelected = { viewModel.copySelected() },
                            onCutSelected = { viewModel.cutSelected() },
                            onPasteClipboard = { viewModel.pasteClipboard() },
                            onCompressSelected = {
                                if (selectedItemsForBar.isNotEmpty()) {
                                    pendingZipSelectionItems = selectedItemsForBar
                                }
                            },
                            canExtractSelected = selectedItemsForBar.size == 1 &&
                                !selectedItemsForBar.first().isDirectory &&
                                selectedItemsForBar.first().extension.equals("zip", ignoreCase = true),
                            onExtractSelected = {
                                val target = selectedItemsForBar.firstOrNull()
                                if (target != null) {
                                    coroutineScope.launch {
                                        pendingExtractEncrypted = (viewModel.inspectZipOp(target, null) as? ToolResult.Success)?.data?.isEncrypted == true
                                        pendingExtractArchiveItem = target
                                    }
                                }
                            },
                            onHideSelected = {
                                viewModel.hideFiles(selectedItemsForBar) { restricted ->
                                    pendingRestrictedHideItems = restricted
                                }
                            },
                            onCreateFolder = { name -> viewModel.createFolder(name) },
                            onCreateTextFile = { name, content -> viewModel.createNewTextFile(name, content) },
                            hasStoragePermission = viewModel.hasStoragePermission(),
                            onRequestStoragePermission = requestStorageAccess,
                            onRefresh = { viewModel.refreshStorage() },
                            scanState = scanState,
                            showHiddenFiles = showHiddenFiles,
                            onToggleHiddenFiles = { viewModel.toggleShowHiddenFiles() },
                            indexedFiles = indexedFiles,
                            onRescan = { viewModel.manualRescan() },
                            folderFirstSorting = appSettings.folderFirstSorting,
                            confirmBeforeDelete = appSettings.confirmBeforeDelete,
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() }
                        )
                        }

                        2 -> HomeScreen(
                            devices = storageDevices,
                            recentFiles = recentFiles,
                            hasStoragePermission = viewModel.hasStoragePermission(),
                            linkupStorageStatus = linkupStorageStatus,
                            onRequestStoragePermission = requestStorageAccess,
                            scanState = scanState,
                            dashboardStats = dashboardStats,
                            onRescan = { viewModel.manualRescan() },
                            onStorageClick = { dev ->
                                when (dev.source) {
                                    StorageSource.ADD_STORAGE -> activeToolId = "quick_cloud_storage"
                                    StorageSource.GOOGLE_DRIVE -> {
                                        val match = cloudAccounts.firstOrNull {
                                            it.provider == com.example.data.cloud.CloudProvider.GOOGLE_DRIVE
                                        }
                                        if (match != null) {
                                            viewModel.cloudController.openAccountFolder(match)
                                        }
                                        activeToolId = "quick_cloud_storage"
                                    }
                                    else -> {
                                        viewModel.setSource(dev.source)
                                        viewModel.selectTab(1)
                                    }
                                }
                            },
                            onQuickAccessClick = { toolId ->
                                isLauncherShortcutSession = true
                                activeToolId = toolId
                            },
                            onFileClick = { file -> openFileItem(file) },
                            onFileFavoriteToggle = { file -> viewModel.toggleFavorite(file) },
                            onFileMoreClick = { file -> sheetFileItem = file },
                            onOpenStorageAnalyzer = { activeToolId = "storage_analyzer" },
                            onOpenLargeFiles = { activeToolId = "large_files" },
                            onOpenVault = { activeToolId = "private_vault" },
                            onOpenConverter = { activeToolId = "file_converter" },
                            onOpenWifiTransfer = { activeToolId = "nearby_devices" },
                            onOpenAiAssistant = { activeToolId = "ai_file_assistant" },
                            onSeeAllTools = { viewModel.selectTab(3) },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() }
                        )

                        3 -> ToolsScreen(
                            onToolClick = { toolId ->
                                if ((toolId == "tasks_tool" || toolId == "hidden_files") && !viewModel.vaultManager.isPremiumActive()) {
                                    activeToolId = "subscription_page"
                                } else {
                                    activeToolId = toolId
                                }
                            },
                            isPremiumActive = isPremiumActive,
                            onOpenPremiumPaywall = { activeToolId = "subscription_page" },
                            isPrivateVaultEnabled = appSettings.privateVaultEnabled,
                            showHiddenSpace = appSettings.showHiddenFiles,
                            externalSearchQuery = searchQuery,
                            onClearExternalSearch = { viewModel.clearSearchQuery() },
                            vaultManager = viewModel.vaultManager,
                            selectedCategoryTab = selectedToolCategoryTab,
                            onCategoryTabChange = { selectedToolCategoryTab = it }
                        )

                        4 -> SettingsScreen(
                            currentTheme = themeMode,
                            isBiometricsEnabled = appSettings.biometricsEnabled,
                            isAppLockEnabled = appSettings.appLockEnabled,
                            onThemeChange = { mode -> viewModel.setThemeMode(mode) },
                            onToggleBiometrics = { enabled ->
                                viewModel.setBiometricsEnabled(enabled)
                                viewModel.showSnackbar(if (enabled) "Biometrics enabled" else "Biometrics disabled")
                            },
                            onToggleAppLock = { enabled ->
                                viewModel.setAppLockEnabled(enabled)
                                viewModel.showSnackbar(if (enabled) "App Lock enabled" else "App Lock disabled")
                            },
                            onOpenVaultPinChange = { activeToolId = "private_vault" },
                            onCleanCache = { viewModel.cleanJunkCache() },
                            onOpenPremium = { activeToolId = "subscription_page" },
                            onOpenAccountProfile = { activeToolId = "account_profile" },
                            onOpenNotifications = { viewModel.openNotificationCenter() },
                            onOpenStorageAnalyzer = { activeToolId = "storage_analyzer" },
                            onOpenCleaner = { activeToolId = "clean_duplicates" },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                            vaultManager = viewModel.vaultManager,
                            storageDevices = storageDevices,
                            authManager = viewModel.authManager,
                            onOpenLogin = {
                                activeToolId = null
                                isLauncherShortcutSession = false
                                viewModel.authManager.exitGuestToLogin()
                            },
                            onOpenSignUp = {
                                activeToolId = null
                                isLauncherShortcutSession = false
                                viewModel.authManager.exitGuestToLogin()
                            },
                            onLogout = {
                                activeToolId = null
                                isLauncherShortcutSession = false
                                viewModel.closeProfile()
                                viewModel.selectTab(2)
                            },
                            onOpenIntro = {
                                activeToolId = "intro_pages"
                            },
                            appSettings = appSettings,
                            cacheSizeBytes = cacheSizeBytes,
                            permissionAudit = permissionAudit,
                            dashboardStats = dashboardStats,
                            scanState = scanState,
                            categoryBreakdown = viewModel.getCategoryStorageBreakdown(),
                            externalAccountsCount = externalAccounts.size,
                            isPinSet = viewModel.vaultManager.hasCredentialSet(),
                            onAccentColorChange = { argb -> viewModel.setAccentColor(argb) },
                            onToggleFrostedGlass = { enabled -> viewModel.setFrostedGlassEnabled(enabled) },
                            onToggleAnimatedWaves = { enabled -> viewModel.setAnimatedWavesEnabled(enabled) },
                            onFontScaleChange = { scale -> viewModel.setFontScale(scale) },
                            onToggleAnimations = { enabled -> viewModel.setAnimationsEnabled(enabled) },
                            onLanguageChange = { tag -> viewModel.setLanguageTag(tag) },
                            onToggle24HourTime = { enabled -> viewModel.set24HourTime(enabled) },
                            onDateFormatChange = { pattern -> viewModel.setDateFormatPattern(pattern) },
                            onDefaultOpenLocationChange = { path -> viewModel.setDefaultOpenLocation(path) },
                            onViewModeChange = { mode -> viewModel.setViewMode(mode) },
                            onSortChange = { sort, asc ->
                                viewModel.setSort(sort, asc)
                            },
                            onToggleFolderFirst = { enabled -> viewModel.setFolderFirstSorting(enabled) },
                            onToggleShowHidden = { enabled -> viewModel.toggleShowHiddenFiles(enabled) },
                            onToggleShowExtensions = { enabled -> viewModel.setShowFileExtensions(enabled) },
                            onToggleDisplaySizes = { enabled -> viewModel.setDisplayFileSizes(enabled) },
                            onToggleConfirmDelete = { enabled -> viewModel.setConfirmBeforeDelete(enabled) },
                            onToggleAutoScanStartup = { enabled -> viewModel.setAutoScanOnStartup(enabled) },
                            onToggleBackgroundScan = { enabled -> viewModel.setBackgroundScanEnabled(enabled) },
                            onManualRescan = { viewModel.manualRescan() },
                            onDefaultDownloadPathChange = { path -> viewModel.setDefaultDownloadPath(path) },
                            onToggleWifiOnlyTransfers = { enabled -> viewModel.setWifiOnlyTransfers(enabled) },
                            onToggleCompressBeforeShare = { enabled -> viewModel.setCompressBeforeShare(enabled) },
                            onDefaultHomeTabChange = { tab -> viewModel.setDefaultHomeTab(tab) },
                            onToggleTrackRecentFiles = { enabled -> viewModel.setTrackRecentFiles(enabled) },
                            onToggleOpenTextInApp = { enabled -> viewModel.setOpenTextFilesInApp(enabled) },
                            onToggleHapticFeedback = { enabled -> viewModel.setHapticFeedbackEnabled(enabled) },
                            onClearSearchHistory = { viewModel.clearSearchHistory() },
                            onResetOnboarding = { viewModel.resetOnboardingWalkthrough() },
                            onResetAllPreferences = { viewModel.resetAllPreferences() },
                            onCleanCacheAndMeasure = { viewModel.cleanJunkCacheAndReturnFreed() },
                            onTogglePrivateVaultEnabled = { enabled -> viewModel.setPrivateVaultEnabled(enabled) },
                            onToggleStealthMode = { enabled -> viewModel.setStealthPrivacyMode(enabled) },
                            onToggleIncognitoBrowsing = { enabled -> viewModel.setIncognitoBrowsing(enabled) },
                            onAutoLockTimeoutChange = { ms -> viewModel.setAutoLockTimeoutMs(ms) },
                            onChangePin = { cur, newPin -> viewModel.changeMasterPin(cur, newPin) },
                            onSelectAppLockMethod = { method -> viewModel.setAppLockAuthMethod(method) },
                            onChangeAppLockCredential = { method, cur, newSecret ->
                                viewModel.changeAppLockCredential(method, cur, newSecret)
                            },
                            onVerifyAppLockCredential = { secret -> viewModel.verifyAppLockCredential(secret) },
                            onToggleFingerprint = { enabled ->
                                viewModel.setFingerprintEnabled(enabled)
                                viewModel.showSnackbar(if (enabled) "Fingerprint enabled" else "Fingerprint disabled")
                            },
                            onToggleFace = { enabled ->
                                viewModel.setFaceEnabled(enabled)
                                viewModel.showSnackbar(if (enabled) "Face unlock enabled" else "Face unlock disabled")
                            },
                            onRequestStoragePermission = requestStorageAccess,
                            onToggleTwoFactor = { enabled -> viewModel.setTwoFactorEnabled(enabled) },
                            onToggleNotificationsMaster = { enabled -> viewModel.setNotificationsEnabled(enabled) },
                            onToggleNotifyTransfers = { enabled -> viewModel.setNotifyFileTransfers(enabled) },
                            onToggleNotifyLowStorage = { enabled -> viewModel.setNotifyLowStorage(enabled) },
                            onToggleNotifySecurity = { enabled -> viewModel.setNotifySecurityAlerts(enabled) },
                            onToggleNotifyJunk = { enabled -> viewModel.setNotifyJunkSuggestions(enabled) },
                            onToggleNotifySound = { enabled -> viewModel.setNotificationSoundEnabled(enabled) },
                            onToggleNotifyVibrate = { enabled -> viewModel.setNotificationVibrateEnabled(enabled) },
                            onSendTestNotification = { viewModel.sendTestNotification() },
                            onPermissionUpdated = { viewModel.refreshPermissionAudit() },
                            onRunDiagnostics = { viewModel.runDiagnosticsReport() },
                            externalSearchQuery = searchQuery,
                            onClearExternalSearch = { viewModel.clearSearchQuery() },
                            onSubPageChanged = { isSettingsInSubPage = it }
                        )
                    }
                }
            }
        }
    }

    // File Action Sheet
    if (sheetFileItem != null) {
        FileActionSheet(
            fileItem = sheetFileItem,
            sheetState = sheetState,
            onDismiss = { sheetFileItem = null },
            onOpen = { file -> openFileItem(file) },
            onShare = { file ->
                val uri = viewModel.getFileUri(file)
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    if (uri != null) {
                        putExtra(Intent.EXTRA_STREAM, uri)
                        val mime = file.mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" }
                            ?: when (file.category) {
                                FileCategory.IMAGES -> "image/*"
                                FileCategory.VIDEOS -> "video/*"
                                FileCategory.AUDIO -> "audio/*"
                                FileCategory.PDF -> "application/pdf"
                                FileCategory.APK -> "application/vnd.android.package-archive"
                                FileCategory.DOCUMENTS -> if (file.extension.equals("pdf", true)) "application/pdf" else "*/*"
                                else -> "*/*"
                            }
                        type = mime
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } else {
                        putExtra(Intent.EXTRA_TEXT, "File: ${file.name} (${file.formattedSize})")
                        type = "text/plain"
                    }
                }
                context.startActivity(Intent.createChooser(sendIntent, "Share ${file.name}"))
            },
            onCopy = { file ->
                viewModel.copyFileToClipboard(file)
                activeToolId = null
                viewModel.selectTab(1)
            },
            onCut = { file ->
                viewModel.cutFileToClipboard(file)
                activeToolId = null
                viewModel.selectTab(1)
            },
            onRename = { file, newName -> viewModel.renameFile(file, newName) },
            onMoveToTrash = { file -> viewModel.moveToTrash(file) },
            onDelete = { file -> viewModel.moveToTrash(file) },
            onFavoriteToggle = { file -> viewModel.toggleFavorite(file) },
            onMoveToVault = { file -> viewModel.moveToVault(file) },
            onExtract = { file ->
                coroutineScope.launch {
                    pendingExtractEncrypted = (viewModel.inspectZipOp(file, null) as? ToolResult.Success)?.data?.isEncrypted == true
                    pendingExtractArchiveItem = file
                }
            },
            onCompressToZip = { file ->
                pendingZipSelectionItems = listOf(file)
            },
            onHide = { file ->
                viewModel.hideFiles(listOf(file)) { restricted ->
                    pendingRestrictedHideItems = restricted
                }
            },
            onUploadToCloud = { file ->
                when {
                    cloudAccounts.isEmpty() -> {
                        viewModel.showSnackbar("Connect a cloud storage account first")
                        activeToolId = "quick_cloud_storage"
                    }
                    cloudAccounts.size == 1 -> {
                        viewModel.cloudController.uploadLocalFileToCloud(cloudAccounts.first().id, file)
                    }
                    else -> {
                        uploadToCloudFileCandidate = file
                    }
                }
            },
            onOpenWith = { file ->
                openWithExternalApp(file.name, file.path, file.contentUriString, file.mimeType)
            },
            confirmBeforeDelete = appSettings.confirmBeforeDelete
        )
    }

    uploadToCloudFileCandidate?.let { uploadFile ->
        AlertDialog(
            onDismissRequest = { uploadToCloudFileCandidate = null },
            title = { Text("Upload \"${uploadFile.name}\" to...", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    cloudAccounts.forEach { acc ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            TextButton(
                                onClick = {
                                    viewModel.cloudController.uploadLocalFileToCloud(acc.id, uploadFile)
                                    uploadToCloudFileCandidate = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "${acc.storageName} (${acc.emailOrUsername.ifBlank { acc.provider.displayName }})",
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { uploadToCloudFileCandidate = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (missingLocationRestoreQueue.isNotEmpty() && activeToolId != "quick_trash" && activeToolId != "trash") {
        val accessibleFolders = remember(missingLocationRestoreQueue) {
            viewModel.getAccessibleRestoreFolders()
        }
        val safeDefaultPath = remember { viewModel.getSafeDefaultRestorePath() }
        TrashMissingLocationDialog(
            missingLocationItems = missingLocationRestoreQueue,
            accessibleRestoreFolders = accessibleFolders,
            safeDefaultRestorePath = safeDefaultPath,
            primaryAccent = com.example.util.LocalAppPreferences.current.accentColor,
            onRestoreMissingToFolder = { items, dir ->
                viewModel.restoreMissingLocationToDirectory(items, dir)
            },
            onRestoreMissingToSafeDefault = { items ->
                viewModel.restoreMissingLocationToSafeDefault(items)
            },
            onPickSystemRestoreFolder = {
                restoreTreePickerLauncher.launch(null)
            },
            onDismiss = {
                viewModel.dismissMissingLocationPrompt()
            }
        )
    }

    // Notification Center Modal
    if (isNotificationCenterOpen) {
        NotificationCenterModal(
            notifications = notifications,
            onDismiss = { viewModel.closeNotificationCenter() }
        )
    }

    // User Profile Page (Same page as topbar avatar & settings)
    if (isProfileOpen) {
        AccountProfilePage(
            vaultManager = viewModel.vaultManager,
            storageDevices = storageDevices,
            categoryBreakdown = viewModel.getCategoryStorageBreakdown(),
            onCleanCache = { viewModel.cleanJunkCache() },
            onOpenStorageAnalyzer = {
                viewModel.closeProfile()
                activeToolId = "storage_analyzer"
            },
            onOpenPremium = {
                viewModel.closeProfile()
                activeToolId = "subscription_page"
            },
            authManager = viewModel.authManager,
            onOpenLogin = {
                viewModel.closeProfile()
                activeToolId = null
                isLauncherShortcutSession = false
                viewModel.authManager.exitGuestToLogin()
            },
            onOpenSignUp = {
                viewModel.closeProfile()
                activeToolId = null
                isLauncherShortcutSession = false
                viewModel.authManager.exitGuestToLogin()
            },
            onLogout = {
                viewModel.closeProfile()
                activeToolId = null
                isLauncherShortcutSession = false
                viewModel.selectTab(2)
            },
            onBack = { viewModel.closeProfile() },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
            twoFactorEnabled = appSettings.twoFactorEnabled,
            onToggleTwoFactor = { viewModel.setTwoFactorEnabled(it) },
            connectedExternalCount = externalAccounts.size
        )
    }

    // Subscription Page Trigger: Opens full single page whenever premium is requested
    LaunchedEffect(isPremiumOpen) {
        if (isPremiumOpen) {
            viewModel.closePremium()
            activeToolId = "subscription_page"
        }
    }

    if (showStoragePermissionDialog) {
        AlertDialog(
            onDismissRequest = { showStoragePermissionDialog = false },
            title = {
                Text(
                    text = "Storage Access (${permissionStatus.mode.label})",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "LinkUp needs storage permission to scan internal storage and accessible SD cards recursively, index all documents, downloads, images, music and videos, and manage files.\n\nChoose 'All Files Access' for full folder access in Android Settings, 'Select Folder' to grant a specific directory, or 'Media Access' for media permissions.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = {
                            showStoragePermissionDialog = false
                            try {
                                safFolderGrantLauncher.launch(null)
                            } catch (_: Exception) {
                                viewModel.showSnackbar("Folder picker unavailable on this device")
                            }
                        }
                    ) {
                        Text("Select Folder (SD Card / Documents)")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showStoragePermissionDialog = false
                        try {
                            val intent = com.example.util.StoragePermissionHelper.createAllFilesAccessIntent(context)
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            try {
                                context.startActivity(com.example.util.StoragePermissionHelper.createAppDetailsSettingsIntent(context))
                            } catch (_: Exception) {
                                permissionLauncher.launch(com.example.util.StoragePermissionHelper.getRequiredRuntimePermissions())
                            }
                        }
                    }
                ) {
                    Text("All Files Access")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showStoragePermissionDialog = false }) {
                        Text("Cancel")
                    }
                    TextButton(
                        onClick = {
                            showStoragePermissionDialog = false
                            val missing = com.example.util.StoragePermissionHelper.getMissingRuntimePermissions(context)
                            if (missing.isNotEmpty()) {
                                permissionLauncher.launch(missing)
                            } else {
                                try {
                                    context.startActivity(com.example.util.StoragePermissionHelper.createAppDetailsSettingsIntent(context))
                                } catch (_: Exception) {
                                    permissionLauncher.launch(com.example.util.StoragePermissionHelper.getRequiredMediaPermissions())
                                }
                            }
                        }
                    ) {
                        Text("Media / Settings")
                    }
                }
            }
        )
    }

    AnimatedVisibility(
        visible = musicState.isFullPlayerOpen && musicState.currentTrack != null,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
    ) {
        FullScreenMusicPlayer(
            state = musicState,
            onCollapse = { viewModel.musicController.closeFullPlayer() },
            onTogglePlayPause = { viewModel.musicController.togglePlayPause() },
            onSkipPrevious = { viewModel.musicController.skipPrevious() },
            onSkipNext = { viewModel.musicController.skipNext() },
            onSeekTo = { ms -> viewModel.musicController.seekTo(ms) },
            onToggleShuffle = { viewModel.musicController.toggleShuffle() },
            onCycleRepeat = { viewModel.musicController.cycleRepeatMode() },
            onToggleFavorite = { track -> viewModel.toggleMusicFavorite(track) },
            onJumpToQueueIndex = { idx -> viewModel.musicController.jumpToQueueIndex(idx) },
            onRemoveFromQueue = { idx -> viewModel.musicController.removeFromQueue(idx) },
            onMoveQueueItem = { from, to -> viewModel.musicController.moveQueueItem(from, to) },
            onClearQueue = { viewModel.musicController.clearQueue() },
            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
            onAddTrackToPlaylist = { pid, path -> viewModel.musicController.addTrackToPlaylist(pid, path) },
            onCreatePlaylistAndAdd = { name, path -> viewModel.musicController.createPlaylist(name, listOf(path)) },
            onSetSleepTimer = { mins -> viewModel.musicController.startSleepTimer(mins) },
            onCancelSleepTimer = { viewModel.musicController.cancelSleepTimer() },
            audioSessionIdProvider = { viewModel.musicController.getAudioSessionId() }
        )
    }

    if (isVideoPlayerShowing) {
        com.example.ui.screens.videos.SharedVideoPlayerScreen(
            playbackState = videoPlaybackState,
            castState = videoCastState,
            exoPlayerProvider = { viewModel.videoController.getExoPlayer() },
            onBackWithoutBackground = {
                viewModel.videoController.exitPlayerWithoutBackground()
                if (standaloneVideoPlayerLaunched) {
                    standaloneVideoPlayerLaunched = false
                    activeToolId = null
                }
            },
            onTogglePlayPause = { viewModel.videoController.togglePlayPause() },
            onSeekTo = { pos -> viewModel.videoController.seekTo(pos) },
            onSeekBy = { delta -> viewModel.videoController.seekBy(delta) },
            onVolumeChange = { vol -> viewModel.videoController.setVolume(vol, updateSystemStream = true) },
            onToggleMute = { viewModel.videoController.toggleMute() },
            onSpeedChange = { spd -> viewModel.videoController.setPlaybackSpeed(spd) },
            onToggleFullscreen = { viewModel.videoController.toggleFullscreen() },
            onToggleControls = { viewModel.videoController.toggleControlsVisibility() },
            onInteractionKeepAlive = { viewModel.videoController.showControlsTemporarily() },
            onSelectSubtitle = { id -> viewModel.videoController.selectSubtitleTrack(id) },
            onStartCastDiscovery = { viewModel.videoController.castController.startDiscovery() },
            onStopCastDiscovery = { viewModel.videoController.castController.stopDiscovery() },
            onRefreshCastDevices = { viewModel.videoController.castController.refreshRoutes() },
            onSelectCastDevice = { dev ->
                val vid = videoPlaybackState.currentVideo ?: return@SharedVideoPlayerScreen
                viewModel.videoController.castController.connectAndCast(
                    dev,
                    vid,
                    videoPlaybackState.positionMs
                )
            },
            onToggleCastPlayPause = { viewModel.videoController.castController.toggleCastPlayPause() },
            onSeekCast = { pos -> viewModel.videoController.castController.seekCastTo(pos) },
            onDisconnectCast = { viewModel.videoController.castController.disconnect() },
            onPlayInBackground = {
                viewModel.videoController.toggleBackgroundPlaybackMode()
            },
            onSelectQueueVideo = { item ->
                viewModel.videoController.openVideo(
                    item,
                    queue = videoPlaybackState.queue,
                    startFromBeginning = false,
                    autoPlay = true
                )
            },
            onStartFromBeginning = {
                val vid = videoPlaybackState.currentVideo ?: return@SharedVideoPlayerScreen
                viewModel.videoController.openVideo(
                    vid,
                    queue = videoPlaybackState.queue,
                    startFromBeginning = true,
                    autoPlay = true
                )
            },
            onAssignCategory = { vid, target ->
                viewModel.videoController.setVideoCategory(vid, target)
            },
            onShareVideo = { vid ->
                when (val res = com.example.util.ShareHelper.shareFiles(context, listOf(vid.toFileItem()))) {
                    is com.example.util.ShareActionResult.Failure -> viewModel.showSnackbar(res.error)
                    is com.example.util.ShareActionResult.Launched -> Unit
                }
            },
            audioSessionIdProvider = { viewModel.videoController.getAudioSessionId() },
            hasPreviousVideo = viewModel.videoController.hasPreviousVideoInQueue(),
            hasNextVideo = viewModel.videoController.hasNextVideoInQueue(),
            onSkipPrevious = { viewModel.videoController.skipToPreviousInQueue() },
            onSkipNext = { viewModel.videoController.skipToNextInQueue() },
            onBrightnessChange = { brightness -> viewModel.videoController.setBrightness(brightness) },
            onToggleLock = { viewModel.videoController.toggleLock() },
            onToggleNightMode = { viewModel.videoController.toggleNightMode() },
            onToggleShuffle = { viewModel.videoController.toggleShuffle() },
            onCycleLoopMode = { viewModel.videoController.cycleLoopMode() },
            onSetLoopMode = { mode -> viewModel.videoController.setLoopMode(mode) },
            onStartSleepTimer = { mins -> viewModel.videoController.startSleepTimer(mins) },
            onCancelSleepTimer = { viewModel.videoController.cancelSleepTimer() },
            onSetAbRepeatStart = { pos -> viewModel.videoController.setAbRepeatStart(pos) },
            onSetAbRepeatEnd = { pos -> viewModel.videoController.setAbRepeatEnd(pos) },
            onClearAbRepeat = { viewModel.videoController.clearAbRepeat() },
            onSelectRotationMode = { mode -> viewModel.videoController.setRotationMode(mode) },
            onSelectAspectRatioMode = { mode -> viewModel.videoController.setAspectRatioMode(mode) },
            onToggleAudioOnlyMode = { viewModel.videoController.toggleAudioOnlyMode() },
            onEnterPipMode = onEnterVideoPipMode,
            onSaveQuickTools = { tools -> viewModel.videoController.updateEnabledQuickTools(tools) },
            onSelectAudioTrack = { id -> viewModel.videoController.selectAudioTrack(id) },
            onAttachExternalSubtitle = { uri -> viewModel.videoController.attachExternalSubtitle(uri) },
            onSubtitleStyleChange = { style -> viewModel.videoController.setSubtitleStyle(style) },
            onSubtitleOffsetChange = { offsetMs -> viewModel.videoController.setSubtitleOffsetMs(offsetMs) },
            onUpdateGesturePrefs = { prefs -> viewModel.videoController.setGesturePreferences(prefs) },
            onSaveFeedbackReport = { category, details -> viewModel.videoController.saveFeedbackReport(category, details) },
            favoritePaths = favoritePaths,
            onToggleFavoriteVideo = { vid -> viewModel.toggleFavoriteVideo(vid) },
            onMoveVideoToTrash = { vid -> viewModel.moveVideoToTrash(vid) },
            onTrimVideo = { vid, startMs, endMs -> viewModel.trimVideoItemOp(vid, startMs, endMs) },
            appSettings = appSettings,
            musicSettings = musicState.settings,
            onSetResumeVideoPlayback = { enabled -> viewModel.setResumeVideoPlayback(enabled) },
            onSetAutoplayVideoMobileData = { enabled -> viewModel.setAutoplayVideoMobileData(enabled) },
            onSetShowVideoHistory = { enabled -> viewModel.setShowVideoHistory(enabled) },
            onSetVideoOrientationPref = { pref -> viewModel.setVideoOrientationPreference(pref) },
            onUpdateMusicSettings = { transform -> viewModel.musicController.updateSettings(transform) },
            onSetDownloadWithMobileData = { enabled -> viewModel.setWifiOnlyTransfers(!enabled) },
            onSetMaxSimultaneousDownloads = { count -> viewModel.setMaxSimultaneousDownloads(count) },
            onSetDownloadPath = { path -> viewModel.setDefaultDownloadPath(path) },
            onSetPrivateWebBrowsing = { enabled -> viewModel.setIncognitoBrowsing(enabled) },
            onSetShowHiddenSpace = { enabled -> viewModel.toggleShowHiddenFiles(enabled) },
            onMinimizeToBackground = {
                viewModel.videoController.activateBackgroundPlayback()
                if (standaloneVideoPlayerLaunched) {
                    standaloneVideoPlayerLaunched = false
                    activeToolId = null
                }
            },
            onReconnectCast = {
                val vid = videoPlaybackState.currentVideo ?: return@SharedVideoPlayerScreen
                viewModel.videoController.castController.reconnectLastDevice(vid, videoPlaybackState.positionMs)
            },
            onCastVolumeChange = { vol -> viewModel.videoController.castController.setCastVolume(vol) },
            onToggleCastMute = { viewModel.videoController.castController.toggleCastMute() },
            onToggleCastSubtitles = { enabled -> viewModel.videoController.castController.setCastSubtitlesEnabled(enabled) },
            onPauseAutoHideForDialog = { modalOpen ->
                if (modalOpen) {
                    viewModel.videoController.cancelControlsAutoHide()
                } else {
                    viewModel.videoController.showControlsTemporarily()
                }
            }
        )
    }

    pendingZipSelectionItems?.let { itemsToZip ->
        val defaultDest = remember(itemsToZip, linkupStorageStatus) {
            com.example.data.local.LinkupStorageManager.getSubfolder(
                context,
                com.example.data.local.LinkupFolderCategory.COMPRESSED
            )
        }
        CreateZipDialog(
            selectedItems = itemsToZip,
            defaultDestinationDir = defaultDest,
            quickFolders = viewModel.getLabeledQuickDestinationFolders(),
            listSubdirectories = { path -> viewModel.listSubdirectories(path) },
            onCreateFolder = { parent, name -> viewModel.createFolderAndReturnSuccess(parent, name) },
            onConfirm = { archiveName, destDir, password, compressionLevel, policy ->
                pendingZipSelectionItems = null
                viewModel.compressToZipFromSelection(
                    sources = itemsToZip,
                    destinationDir = destDir,
                    archiveName = archiveName,
                    password = password,
                    compressionLevel = compressionLevel,
                    duplicatePolicy = policy
                )
            },
            onDismiss = { pendingZipSelectionItems = null }
        )
    }

    pendingExtractArchiveItem?.let { archiveToExtract ->
        val defaultExtractDir = remember(archiveToExtract, linkupStorageStatus) {
            com.example.data.local.LinkupStorageManager.getSubfolder(
                context,
                com.example.data.local.LinkupFolderCategory.EXTRACTED
            )
        }
        ExtractZipDialog(
            archive = archiveToExtract,
            defaultDestinationDir = defaultExtractDir,
            isEncrypted = pendingExtractEncrypted,
            quickFolders = viewModel.getLabeledQuickDestinationFolders(),
            listSubdirectories = { path -> viewModel.listSubdirectories(path) },
            onCreateFolder = { parent, name -> viewModel.createFolderAndReturnSuccess(parent, name) },
            onConfirm = { destDir, createSubfolder, password, policy ->
                pendingExtractArchiveItem = null
                viewModel.extractZipFromSelection(
                    archive = archiveToExtract,
                    destinationDir = destDir,
                    createSubfolder = createSubfolder,
                    password = password,
                    duplicatePolicy = policy
                )
            },
            onDismiss = { pendingExtractArchiveItem = null }
        )
    }

    archiveProgress?.takeIf { activeToolId != "compress_zip" && activeToolId != "extract_archive" }?.let { progress ->
        ArchiveProgressOverlayDialog(progress = progress)
    }

    pendingRestrictedHideItems?.let { restricted ->
        ScopedStorageRestrictionDialog(
            restrictedItems = restricted,
            onOpenAllFilesAccess = {
                if (com.example.util.StoragePermissionHelper.needsAllFilesAccess()) {
                    try {
                        context.startActivity(com.example.util.StoragePermissionHelper.createAllFilesAccessIntent(context))
                    } catch (_: Exception) {
                        requestStorageAccess()
                    }
                } else {
                    requestStorageAccess()
                }
            },
            onLaunchSystemConsent = { sender ->
                try {
                    hiddenConsentLauncher.launch(
                        androidx.activity.result.IntentSenderRequest.Builder(sender).build()
                    )
                } catch (_: Exception) {
                    viewModel.showSnackbar("Unable to launch Android media consent dialog.")
                }
            },
            onDismiss = { pendingRestrictedHideItems = null }
        )
    }

    directImageViewerSession?.let { session ->
        val syncedImages = remember(session.images, favoritePaths) {
            session.images.map { img ->
                val key = com.example.data.gallery.GalleryImage.normalizeGalleryKey(
                    img.path.ifBlank { img.contentUriString ?: img.id }
                )
                val fav = (img.path.isNotBlank() && favoritePaths.contains(img.path)) ||
                    favoritePaths.contains(key) ||
                    img.isFavorite
                img.copy(isFavorite = fav)
            }
        }
        com.example.ui.screens.gallery.GalleryViewerOverlay(
            images = syncedImages,
            initialIndex = session.initialIndex,
            applySystemBarInsets = true,
            onClose = { directImageViewerSession = null },
            onToggleFavorite = { img ->
                val nowFav = viewModel.galleryController.toggleFavorite(img)
                directImageViewerSession = directImageViewerSession?.let { cur ->
                    cur.copy(
                        images = cur.images.map { item ->
                            if (item.selectionKey == img.selectionKey) item.copy(isFavorite = nowFav) else item
                        }
                    )
                }
            },
            onShare = { img ->
                when (val res = ShareHelper.shareFiles(context, listOf(img.toFileItem()))) {
                    is ShareActionResult.Failure -> viewModel.showSnackbar(res.error)
                    is ShareActionResult.Launched -> Unit
                }
            },
            onDelete = { img ->
                viewModel.galleryController.deleteImages(listOf(img))
                val remaining = session.images.filterNot { it.selectionKey == img.selectionKey }
                if (remaining.isEmpty()) {
                    directImageViewerSession = null
                } else {
                    directImageViewerSession = session.copy(
                        images = remaining,
                        initialIndex = session.initialIndex.coerceIn(0, remaining.lastIndex)
                    )
                }
            },
            onResolveInfo = { img -> viewModel.galleryController.resolveImageInfo(img) },
            onRename = { img, newName ->
                viewModel.renameFile(img.toFileItem(), newName)
                val newPath = File(img.parentPath, newName).absolutePath
                val updated = session.images.map { item ->
                    if (item.selectionKey == img.selectionKey) {
                        item.copy(id = newPath, name = newName, path = newPath)
                    } else {
                        item
                    }
                }
                directImageViewerSession = session.copy(images = updated)
            },
            onMove = { img, destPath ->
                viewModel.moveFile(img.toFileItem(), destPath)
                val newPath = File(destPath, img.name).absolutePath
                val updated = session.images.map { item ->
                    if (item.selectionKey == img.selectionKey) {
                        item.copy(id = newPath, path = newPath, parentPath = destPath)
                    } else {
                        item
                    }
                }
                directImageViewerSession = session.copy(images = updated)
            },
            onCopy = { img, destPath ->
                viewModel.copyFile(img.toFileItem(), destPath)
            },
            getQuickFolders = { viewModel.getQuickDestinationFolders() },
            listSubdirectories = { path -> viewModel.listSubdirectories(path) },
            onCreateFolder = { parent, name -> viewModel.createFolderForPicker(parent, name) },
            onOpenWith = { img ->
                openWithExternalApp(img.name, img.path, img.contentUriString, img.mimeType)
            }
        )
    }

    pendingOpenWithRequest?.let { req ->
        val uri = remember(req) {
            com.example.util.ImageIntentHelper.resolveShareableImageUri(
                context = context,
                path = req.path,
                contentUriString = req.contentUriString
            )
        }
        com.example.ui.components.ImageOpenWithDialog(
            fileName = req.fileName,
            imageUri = uri,
            mimeType = req.mimeType,
            onDismiss = { pendingOpenWithRequest = null },
            onSelectApp = { app ->
                pendingOpenWithRequest = null
                if (uri == null) {
                    viewModel.showSnackbar("Unable to share image URI for external viewer")
                } else {
                    when (val res = com.example.util.ImageIntentHelper.launchImageWithApp(
                        context = context,
                        uri = uri,
                        mimeType = req.mimeType,
                        app = app
                    )) {
                        is ShareActionResult.Failure -> viewModel.showSnackbar(res.error)
                        is ShareActionResult.Launched -> Unit
                    }
                }
            },
            onOpenDefaultSettings = {
                pendingOpenWithRequest = null
                when (val res = com.example.util.ImageIntentHelper.openDefaultAppSettings(context)) {
                    is ShareActionResult.Failure -> viewModel.showSnackbar(res.error)
                    is ShareActionResult.Launched -> Unit
                }
            }
        )
    }

    if (isAppLocked) {
        var lockFeedback by remember { mutableStateOf<String?>(null) }
        val triggerBiometricUnlock: () -> Unit = {
            BiometricAuthHelper.authenticate(
                context = context,
                title = "Unlock LinkUp",
                subtitle = "Confirm with Fingerprint or Face ID to open LinkUp",
                negativeButtonText = "Cancel",
                onSuccess = {
                    lockFeedback = null
                    viewModel.vaultManager.recordUnlock()
                    isAppLocked = false
                },
                onError = { err ->
                    lockFeedback = err
                },
                onCancel = {
                    lockFeedback = "Authentication cancelled. Use Fingerprint or Face ID to unlock."
                }
            )
        }
        AppLockGateOverlay(
            fingerprintEnabled = appSettings.fingerprintEnabled,
            faceEnabled = appSettings.faceEnabled,
            accentColor = Color(appSettings.accentColorArgb),
            authError = lockFeedback,
            onBiometricUnlock = triggerBiometricUnlock
        )
    }
    }
}

@Composable
internal fun AppLockGateOverlay(
    fingerprintEnabled: Boolean,
    faceEnabled: Boolean,
    accentColor: Color,
    authError: String? = null,
    onBiometricUnlock: () -> Unit
) {
    val context = LocalContext.current
    var bioCapabilities by remember(context) { mutableStateOf(BiometricAuthHelper.getHardwareCapabilities(context)) }
    val canUseFingerprint = fingerprintEnabled && bioCapabilities.canUseFingerprint
    val canUseFace = faceEnabled && bioCapabilities.canUseFace

    LaunchedEffect(Unit) {
        if (bioCapabilities.canUseAnyBiometric) {
            onBiometricUnlock()
        }
    }

    BackHandler(enabled = true) {
        // Block back press while locked
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("app_lock_gate_overlay"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = accentColor, modifier = Modifier.size(32.dp))
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text("LinkUp Locked", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Verify with Fingerprint or Face ID to access LinkUp",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (!authError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = authError,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("app_lock_gate_error")
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            if (canUseFingerprint) {
                Button(
                    onClick = {
                        bioCapabilities = BiometricAuthHelper.getHardwareCapabilities(context)
                        onBiometricUnlock()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("app_lock_gate_fingerprint_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                ) {
                    Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Unlock with Fingerprint", fontWeight = FontWeight.Bold)
                }
            }

            if (canUseFace) {
                if (canUseFingerprint) {
                    Spacer(modifier = Modifier.height(10.dp))
                }
                Button(
                    onClick = {
                        bioCapabilities = BiometricAuthHelper.getHardwareCapabilities(context)
                        onBiometricUnlock()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("app_lock_gate_face_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                ) {
                    Icon(Icons.Default.Face, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Unlock with Face ID", fontWeight = FontWeight.Bold)
                }
            }

            if (!canUseFingerprint && !canUseFace && bioCapabilities.canUseAnyBiometric) {
                Button(
                    onClick = {
                        bioCapabilities = BiometricAuthHelper.getHardwareCapabilities(context)
                        onBiometricUnlock()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("app_lock_gate_biometric_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                ) {
                    Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Unlock with Biometrics", fontWeight = FontWeight.Bold)
                }
            }

            if (!bioCapabilities.canUseAnyBiometric) {
                Text(
                    text = bioCapabilities.statusMessage,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (bioCapabilities.hasAnyHardware && !bioCapabilities.isBiometricEnrolled) {
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(BiometricAuthHelper.createBiometricEnrollIntent())
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("app_lock_gate_enroll_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                    ) {
                        Text("Enroll Fingerprint or Face ID", fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
                OutlinedButton(
                    onClick = {
                        bioCapabilities = BiometricAuthHelper.getHardwareCapabilities(context)
                        if (bioCapabilities.canUseAnyBiometric) {
                            onBiometricUnlock()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("app_lock_gate_retry_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Retry Biometric Check", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun TasksToolRoute(
    viewModel: LinkUpViewModel,
    tasks: List<com.example.data.model.TaskItem>,
    focusedTaskId: Long?,
    onConsumeFocusedTask: () -> Unit,
    initialCategory: com.example.data.model.TaskCategoryTab?,
    onConsumeInitialCategory: () -> Unit,
    searchQuery: String,
    isPremiumActive: Boolean,
    onOpenPremiumPaywall: () -> Unit,
    onBack: () -> Unit
) {
    com.example.ui.screens.tasks.TasksScreen(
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
        onOpenPremiumPaywall = onOpenPremiumPaywall
    )
}

@Composable
private fun DiscoveryToolRoute(
    toolId: String,
    viewModel: LinkUpViewModel,
    context: android.content.Context,
    hasStoragePermission: Boolean,
    requestStorageAccess: () -> Unit,
    openFileItem: (FileItem) -> Unit,
    searchQuery: String,
    searchTypeFilter: com.example.ui.search.UnifiedSearchTypeFilter,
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
                onShareFiles = { files ->
                    when (val res = ShareHelper.shareFiles(context, files)) {
                        is ShareActionResult.Launched -> viewModel.showSnackbar(res.message)
                        is ShareActionResult.Failure -> viewModel.showSnackbar(res.error)
                    }
                },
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
                onShareFiles = { files ->
                    when (val res = ShareHelper.shareFiles(context, files)) {
                        is ShareActionResult.Launched -> viewModel.showSnackbar(res.message)
                        is ShareActionResult.Failure -> viewModel.showSnackbar(res.error)
                    }
                },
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
                onShareFiles = { files ->
                    when (val res = ShareHelper.shareFiles(context, files)) {
                        is ShareActionResult.Launched -> viewModel.showSnackbar(res.message)
                        is ShareActionResult.Failure -> viewModel.showSnackbar(res.error)
                    }
                },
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
                onShareFiles = { files ->
                    when (val res = ShareHelper.shareFiles(context, files)) {
                        is ShareActionResult.Launched -> viewModel.showSnackbar(res.message)
                        is ShareActionResult.Failure -> viewModel.showSnackbar(res.error)
                    }
                },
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
