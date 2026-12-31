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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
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
import androidx.compose.ui.res.stringResource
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
import com.example.ui.navigation.LinkUpNavigationState
import com.example.ui.theme.LinkUpTheme
import com.example.ui.viewmodel.LinkUpViewModel
import com.example.util.LocaleHelper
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
    private val incomingFileCounter = mutableStateOf(0)
    private val pendingIncomingFileUri = mutableStateOf<Uri?>(null)
    private val pendingIncomingFileMime = mutableStateOf<String?>(null)
    private val incomingShareCounter = mutableStateOf(0)
    private val pendingIncomingShareIntent = mutableStateOf<Intent?>(null)
    private val openTasksCounter = mutableStateOf(0)
    private val pendingOpenTasksTaskId = mutableStateOf<Long?>(null)
    private val pendingOpenTasksCategory = mutableStateOf<com.example.data.model.TaskCategoryTab?>(null)
    private val openBlockNoteCounter = mutableStateOf(0)
    private val pendingOpenBlockNoteId = mutableStateOf<Long?>(null)
    private val pendingCreateNewBlockNote = mutableStateOf(false)
    private val openSubscriptionCounter = mutableStateOf(0)
    private val openRemoteShareCounter = mutableStateOf(0)
    private val openWhatsNewCounter = mutableStateOf(0)
    private val pendingWhatsNewVersionCode = mutableStateOf<Int?>(null)

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.example.util.LocaleHelper.withPersistedLocale(newBase))
    }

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
                        incomingFileCounter = incomingFileCounter.value,
                        pendingIncomingFileUri = pendingIncomingFileUri.value,
                        pendingIncomingFileMime = pendingIncomingFileMime.value,
                        onConsumeIncomingFile = {
                            pendingIncomingFileUri.value = null
                            pendingIncomingFileMime.value = null
                        },
                        incomingShareCounter = incomingShareCounter.value,
                        pendingIncomingShareIntent = pendingIncomingShareIntent.value,
                        onConsumeIncomingShare = {
                            pendingIncomingShareIntent.value = null
                        },
                        openTasksCounter = openTasksCounter.value,
                        pendingOpenTasksTaskId = pendingOpenTasksTaskId.value,
                        onConsumeOpenTasksTaskId = { pendingOpenTasksTaskId.value = null },
                        pendingOpenTasksCategory = pendingOpenTasksCategory.value,
                        onConsumeOpenTasksCategory = { pendingOpenTasksCategory.value = null },
                        openBlockNoteCounter = openBlockNoteCounter.value,
                        pendingOpenBlockNoteId = pendingOpenBlockNoteId.value,
                        onConsumeOpenBlockNoteId = { pendingOpenBlockNoteId.value = null },
                        pendingCreateNewBlockNote = pendingCreateNewBlockNote.value,
                        onConsumeCreateNewBlockNote = { pendingCreateNewBlockNote.value = false },
                        openSubscriptionCounter = openSubscriptionCounter.value,
                        openRemoteShareCounter = openRemoteShareCounter.value,
                        openWhatsNewCounter = openWhatsNewCounter.value,
                        pendingWhatsNewVersionCode = pendingWhatsNewVersionCode.value,
                        onConsumeWhatsNewVersionCode = { pendingWhatsNewVersionCode.value = null },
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
            val localized = com.example.util.LocaleHelper.applyLocaleToContext(this, viewModel.appSettings.value.languageTag)
            viewModel.showSnackbar(localized.getString(R.string.msg_pip_requires_oreo))
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        runCatching {
            val st = viewModel.videoController.playbackState.value
            if (st.isPlayerOpen && st.currentVideo != null && st.isPlaying &&
                android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
            ) {
                enterVideoPipMode()
            }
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
        if (launchIntent == null) return
        try {
        val remoteShareUri = launchIntent.data
        if (launchIntent.action == Intent.ACTION_VIEW &&
            remoteShareUri != null &&
            remoteShareUri.scheme.equals("linkup", ignoreCase = true) &&
            remoteShareUri.host.equals("remote-share", ignoreCase = true) &&
            remoteShareUri.isHierarchical
        ) {
            val token = remoteShareUri.getQueryParameter("token").orEmpty().trim()
            if (Regex("^[A-Za-z0-9_-]{32,128}$").matches(token)) {
                com.example.remoteshare.engine.RemoteShareIncomingLinkBridge.post(remoteShareUri.toString())
                openRemoteShareCounter.value++
            }
            launchIntent.data = null
            launchIntent.action = null
            return
        }
        if (launchIntent?.action == com.example.update.UpdateNotificationManager.ACTION_OPEN_WHATS_NEW ||
            launchIntent?.getBooleanExtra(com.example.update.UpdateNotificationManager.EXTRA_OPEN_WHATS_NEW, false) == true
        ) {
            val vc = launchIntent.getIntExtra(
                com.example.update.UpdateNotificationManager.EXTRA_WHATS_NEW_VERSION_CODE,
                -1
            )
            pendingWhatsNewVersionCode.value = vc.takeIf { it > 0 }
            openWhatsNewCounter.value++
            launchIntent.removeExtra(com.example.update.UpdateNotificationManager.EXTRA_OPEN_WHATS_NEW)
            launchIntent.removeExtra(com.example.update.UpdateNotificationManager.EXTRA_WHATS_NEW_VERSION_CODE)
            if (launchIntent.action == com.example.update.UpdateNotificationManager.ACTION_OPEN_WHATS_NEW) {
                launchIntent.action = null
            }
            return
        }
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
        val isBlockNoteLaunch = launchIntent?.action == com.example.widget.BlockNoteWidgetUpdater.ACTION_OPEN_BLOCK_NOTE_FROM_WIDGET ||
            launchIntent?.action == com.example.widget.BlockNoteWidgetUpdater.ACTION_CREATE_BLOCK_NOTE_FROM_WIDGET ||
            launchIntent?.getBooleanExtra(com.example.widget.BlockNoteWidgetUpdater.EXTRA_OPEN_BLOCK_NOTE_PAGE, false) == true
        if (isBlockNoteLaunch) {
            val widgetNoteId = launchIntent?.getLongExtra(com.example.widget.BlockNoteWidgetUpdater.EXTRA_BLOCK_NOTE_ID, -1L) ?: -1L
            pendingOpenBlockNoteId.value = widgetNoteId.takeIf { it > 0L }
            pendingCreateNewBlockNote.value =
                (launchIntent?.action == com.example.widget.BlockNoteWidgetUpdater.ACTION_CREATE_BLOCK_NOTE_FROM_WIDGET) ||
                (launchIntent?.getBooleanExtra(com.example.widget.BlockNoteWidgetUpdater.EXTRA_BLOCK_NOTE_CREATE_NEW, false) == true)
            openBlockNoteCounter.value++
            launchIntent?.removeExtra(com.example.widget.BlockNoteWidgetUpdater.EXTRA_OPEN_BLOCK_NOTE_PAGE)
            launchIntent?.removeExtra(com.example.widget.BlockNoteWidgetUpdater.EXTRA_BLOCK_NOTE_ID)
            launchIntent?.removeExtra(com.example.widget.BlockNoteWidgetUpdater.EXTRA_BLOCK_NOTE_CREATE_NEW)
            if (launchIntent?.action == com.example.widget.BlockNoteWidgetUpdater.ACTION_OPEN_BLOCK_NOTE_FROM_WIDGET ||
                launchIntent?.action == com.example.widget.BlockNoteWidgetUpdater.ACTION_CREATE_BLOCK_NOTE_FROM_WIDGET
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
        if (com.example.util.ExternalFileIntentHelper.isIncomingShareIntent(launchIntent)) {
            val captured = Intent(launchIntent)
            com.example.util.ExternalFileIntentHelper.extractIncomingShareUris(captured).forEach { uri ->
                com.example.util.ExternalFileIntentHelper.tryTakePersistableReadPermission(this, captured, uri)
            }
            pendingIncomingShareIntent.value = captured
            incomingShareCounter.value++
            launchIntent?.action = null
            launchIntent?.data = null
            launchIntent?.clipData = null
            launchIntent?.removeExtra(Intent.EXTRA_STREAM)
            return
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
                launchIntent?.action = null
                launchIntent?.data = null
            }
        } else if (com.example.util.ExternalFileIntentHelper.isIncomingFileViewIntent(launchIntent)) {
            val incomingUri = launchIntent?.data
            if (incomingUri != null) {
                com.example.util.ExternalFileIntentHelper.tryTakePersistableReadPermission(this, launchIntent, incomingUri)
                pendingIncomingFileUri.value = incomingUri
                pendingIncomingFileMime.value = launchIntent?.type
                incomingFileCounter.value++
                launchIntent?.action = null
                launchIntent?.data = null
            }
        }
        } catch (_: Throwable) {
            // Ignore malformed external/widget intents so launch never crashes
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
    incomingFileCounter: Int = 0,
    pendingIncomingFileUri: Uri? = null,
    pendingIncomingFileMime: String? = null,
    onConsumeIncomingFile: () -> Unit = {},
    incomingShareCounter: Int = 0,
    pendingIncomingShareIntent: Intent? = null,
    onConsumeIncomingShare: () -> Unit = {},
    openTasksCounter: Int = 0,
    pendingOpenTasksTaskId: Long? = null,
    onConsumeOpenTasksTaskId: () -> Unit = {},
    pendingOpenTasksCategory: com.example.data.model.TaskCategoryTab? = null,
    onConsumeOpenTasksCategory: () -> Unit = {},
    openBlockNoteCounter: Int = 0,
    pendingOpenBlockNoteId: Long? = null,
    onConsumeOpenBlockNoteId: () -> Unit = {},
    pendingCreateNewBlockNote: Boolean = false,
    onConsumeCreateNewBlockNote: () -> Unit = {},
    openSubscriptionCounter: Int = 0,
    openRemoteShareCounter: Int = 0,
    openWhatsNewCounter: Int = 0,
    pendingWhatsNewVersionCode: Int? = null,
    onConsumeWhatsNewVersionCode: () -> Unit = {},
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
    val notificationsHistory by viewModel.notificationsHistory.collectAsState()
    val unreadNotificationsCount by viewModel.unreadNotificationsCountFlow.collectAsState()
    val highlightedFilePath by viewModel.highlightedFilePath.collectAsState()
    val recentFilesHistory by viewModel.recentFilesHistory.collectAsState()
    val externalAccounts by viewModel.externalAccounts.collectAsState()
    val isPlayingAudio by viewModel.isPlayingAudio.collectAsState()
    val musicState by viewModel.musicState.collectAsState()
    val snackbarMessage by viewModel.snackbarMessage.collectAsState()
    val indexedFiles by viewModel.indexedFiles.collectAsState()
    val downloadsItems by viewModel.downloadsItems.collectAsState()
    val downloadsCurrentPath by viewModel.downloadsCurrentPath.collectAsState()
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
    val installedApps by viewModel.installedApps.collectAsState()
    val isLoadingInstalledApps by viewModel.isLoadingInstalledApps.collectAsState()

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
    val secondaryRouteStack by viewModel.secondaryRouteStack.collectAsState()
    val activeToolId by viewModel.activeToolId.collectAsState()
    val settingsSubPage by viewModel.settingsSubPage.collectAsState()
    var selectedToolCategoryTab by rememberSaveable { mutableStateOf(com.example.ui.screens.ToolCategoryTab.NORMAL) }
    val isLauncherShortcutSession by viewModel.isLauncherShortcutSession.collectAsState()
    var activeGalleryInitialPath by remember { mutableStateOf<String?>(null) }
    var standaloneVideoPlayerLaunched by remember { mutableStateOf(false) }
    var musicActiveSection by remember { mutableStateOf(MusicSection.ALL_SONGS) }
    var shareDestination by remember { mutableStateOf(ShareScreenDestination.SHARE_HOME) }
    var zipActiveTab by remember { mutableIntStateOf(0) }
    var vaultMode by remember { mutableStateOf(VaultScreenMode.ENTRY) }
    var blockNoteScreen by remember { mutableStateOf(BlockNoteScreen.HOME) }
    var isNoteEditorFullScreen by remember { mutableStateOf(false) }
    var archiveManagerMode by remember { mutableStateOf(ArchiveMode.CREATE) }
    var pendingUnifiedShareFiles by remember { mutableStateOf<List<FileItem>?>(null) }
    var stagedShareFiles by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var stagedShareMode by remember { mutableStateOf(com.example.share.model.TransferMode.NEARBY_WIFI) }
    var stagedShareRequestKey by remember { mutableLongStateOf(0L) }
    var pendingZipSelectionItems by remember { mutableStateOf<List<FileItem>?>(null) }
    var pendingExtractArchiveItem by remember { mutableStateOf<FileItem?>(null) }
    var pendingExtractEncrypted by remember { mutableStateOf(false) }
    var pendingRestrictedHideItems by remember { mutableStateOf<List<HideActionOutcome.ScopedStorageRestricted>?>(null) }

    val launchUnifiedShare: (List<FileItem>) -> Unit = { files ->
        if (files.isNotEmpty()) {
            pendingUnifiedShareFiles = files
        }
    }

    val authState by viewModel.authManager.authState.collectAsState()
    val currentUser by viewModel.currentUser.collectAsState()
    val entitlementVersion by com.example.data.local.VaultManager.entitlementVersion.collectAsState()
    val isPremiumActive = remember(viewModel.vaultManager, entitlementVersion) {
        viewModel.vaultManager.isPremiumActive()
    }
    androidx.compose.runtime.LaunchedEffect(entitlementVersion, isPremiumActive) {
        viewModel.enforceGoldenThemeEntitlement()
        if (!isPremiumActive) return@LaunchedEffect
        val expiryMs = viewModel.vaultManager.getOfferExpiryTime()
        if (expiryMs <= 0L) return@LaunchedEffect
        while (true) {
            val remainingMs = expiryMs - viewModel.vaultManager.getVerifiedNowMs()
            if (remainingMs <= 0L) {
                viewModel.vaultManager.getPaidVipStatus()
                viewModel.enforceGoldenThemeEntitlement()
                break
            }
            kotlinx.coroutines.delay(remainingMs.coerceAtMost(60_000L))
        }
    }
    var handledWidgetHomeCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var handledWidgetMusicCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var handledWidgetVideoCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var handledIncomingImageCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var handledIncomingFileCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var handledIncomingShareCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var handledOpenTasksCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var handledOpenBlockNoteCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var handledOpenSubscriptionCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var handledOpenWhatsNewCounter by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var focusedWhatsNewVersionCode by remember { mutableStateOf<Int?>(null) }
    var focusedTaskIdForScreen by remember { mutableStateOf<Long?>(null) }
    var initialTasksCategoryForScreen by remember { mutableStateOf<com.example.data.model.TaskCategoryTab?>(null) }
    var focusedNoteIdForScreen by remember { mutableStateOf<Long?>(null) }
    var openNewBlockNoteForScreen by remember { mutableStateOf(false) }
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
            viewModel.showSnackbar(context.getString(R.string.msg_hidden_permission_retry))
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
            if (selectedTab == 0) {
                viewModel.refreshExploreStorageInsights()
            }
        }
        if (activeToolId != "music_player" && activeToolId != "quick_music") {
            musicActiveSection = MusicSection.ALL_SONGS
        }
        if (activeToolId !in listOf("linkup_share", "linkup_share_send", "linkup_share_receive", "nearby_devices", "remote_sharing", "secure_sharing")) {
            shareDestination = ShareScreenDestination.SHARE_HOME
            stagedShareFiles = emptyList()
        }
        if (activeToolId != "compress_zip" && activeToolId != "extract_archive") {
            zipActiveTab = if (activeToolId == "extract_archive") 1 else 0
        }
        if (activeToolId != "private_vault" && activeToolId != "private_vault_plus") {
            vaultMode = VaultScreenMode.ENTRY
        }
        if (activeToolId != "block_note" && activeToolId != "digital_notes" && activeToolId != "notes") {
            blockNoteScreen = BlockNoteScreen.HOME
            isNoteEditorFullScreen = false
        }
        if (activeToolId != "advanced_archive_manager" && activeToolId != "archive_master") {
            archiveManagerMode = ArchiveMode.CREATE
        }
    }

    LaunchedEffect(
        zipActiveTab,
        shareDestination,
        vaultMode,
        blockNoteScreen,
        archiveManagerMode,
        musicActiveSection,
        settingsSubPage
    ) {
        viewModel.resetSearchState()
        if (blockNoteScreen != BlockNoteScreen.NOTE_EDITOR) {
            isNoteEditorFullScreen = false
        }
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
        viewModel.openSecondaryRoute(route, replaceRoot = true, isLauncherShortcut = true)
        onConsumeLauncherShortcut()
    }

    LaunchedEffect(pendingCloudOAuthRedirectUri, authState) {
        if (!authState.canAccessApp) return@LaunchedEffect
        val redirectUri = pendingCloudOAuthRedirectUri ?: return@LaunchedEffect
        viewModel.openSecondaryRoute("quick_cloud_storage", replaceRoot = true)
        viewModel.cloudController.handleOAuthRedirect(redirectUri) {
            viewModel.openSecondaryRoute("quick_cloud_storage", replaceRoot = true)
        }
        onConsumeCloudOAuthRedirect()
    }

    LaunchedEffect(widgetOpenMusicCounter, authState) {
        if (authState.canAccessApp && widgetOpenMusicCounter > handledWidgetMusicCounter) {
            handledWidgetMusicCounter = widgetOpenMusicCounter
            viewModel.openSecondaryRoute("music_player", replaceRoot = true)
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
            viewModel.openSecondaryRoute("video_player", replaceRoot = true)
        }
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                com.example.update.UpdateNotificationManager.evaluateAndNotifyIfUpdated(
                    context = context.applicationContext,
                    source = com.example.update.UpdateNotificationManager.TriggerSource.APP_LAUNCH
                )
            }
        }
    }

    LaunchedEffect(openWhatsNewCounter, authState) {
        if (authState.canAccessApp && openWhatsNewCounter > handledOpenWhatsNewCounter) {
            handledOpenWhatsNewCounter = openWhatsNewCounter
            viewModel.closeProfile()
            viewModel.closeNotificationCenter()
            viewModel.closeSearch()
            viewModel.closePremium()
            viewModel.closeVaultDialog()
            viewModel.closeStorageAnalyzer()
            sheetFileItem = null
            standaloneVideoPlayerLaunched = false
            activeGalleryInitialPath = null
            focusedWhatsNewVersionCode = pendingWhatsNewVersionCode
            onConsumeWhatsNewVersionCode()
            viewModel.openSecondaryRoute("whats_new", replaceRoot = true)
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
            focusedTaskIdForScreen = pendingOpenTasksTaskId
            onConsumeOpenTasksTaskId()
            initialTasksCategoryForScreen = pendingOpenTasksCategory
            onConsumeOpenTasksCategory()
            if (viewModel.vaultManager.isPremiumActive()) {
                viewModel.openSecondaryRoute("tasks_tool", replaceRoot = true)
            } else {
                focusedTaskIdForScreen = null
                initialTasksCategoryForScreen = null
                viewModel.openSecondaryRoute("subscription_page", replaceRoot = true)
            }
        }
    }

    LaunchedEffect(openBlockNoteCounter, authState) {
        if (authState.canAccessApp && openBlockNoteCounter > handledOpenBlockNoteCounter) {
            handledOpenBlockNoteCounter = openBlockNoteCounter
            viewModel.closeProfile()
            viewModel.closeNotificationCenter()
            viewModel.closeSearch()
            viewModel.closePremium()
            viewModel.closeVaultDialog()
            viewModel.closeStorageAnalyzer()
            sheetFileItem = null
            standaloneVideoPlayerLaunched = false
            activeGalleryInitialPath = null
            focusedNoteIdForScreen = pendingOpenBlockNoteId
            onConsumeOpenBlockNoteId()
            openNewBlockNoteForScreen = pendingCreateNewBlockNote
            onConsumeCreateNewBlockNote()
            if (viewModel.vaultManager.isPremiumActive()) {
                viewModel.openSecondaryRoute("block_note", replaceRoot = true)
            } else {
                focusedNoteIdForScreen = null
                openNewBlockNoteForScreen = false
                viewModel.openSecondaryRoute("subscription_page", replaceRoot = true)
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
            viewModel.openSecondaryRoute("subscription_page", replaceRoot = true)
        }
    }

    var handledOpenRemoteShareCounter by remember { mutableStateOf(0) }
    LaunchedEffect(openRemoteShareCounter, authState) {
        if (authState.canAccessApp && openRemoteShareCounter > handledOpenRemoteShareCounter) {
            handledOpenRemoteShareCounter = openRemoteShareCounter
            viewModel.closeProfile()
            viewModel.closeNotificationCenter()
            viewModel.closeSearch()
            viewModel.closePremium()
            viewModel.closeVaultDialog()
            viewModel.closeStorageAnalyzer()
            sheetFileItem = null
            standaloneVideoPlayerLaunched = false
            activeGalleryInitialPath = null
            viewModel.openSecondaryRoute("remote_sharing", replaceRoot = true)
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
                viewModel.showSnackbar(context.getString(R.string.msg_unable_open_external_uri))
            }
        }
    }

    LaunchedEffect(incomingFileCounter, pendingIncomingFileUri, authState) {
        if (authState.canAccessApp &&
            incomingFileCounter > handledIncomingFileCounter &&
            pendingIncomingFileUri != null
        ) {
            handledIncomingFileCounter = incomingFileCounter
            val targetUri = pendingIncomingFileUri
            val targetMime = pendingIncomingFileMime
            val resolved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.example.util.ExternalFileIntentHelper.resolveFileItemFromUri(
                    context = context,
                    uri = targetUri,
                    hintMimeType = targetMime,
                    copyNonMediaToCache = true
                )
            }
            onConsumeIncomingFile()
            if (resolved != null) {
                sheetFileItem = null
                viewModel.closeSearch()
                val ext = resolved.extension.lowercase()
                val hasMixedVideoStream = !resolved.isDirectory &&
                    com.example.data.music.MusicFormatPolicy.isSupportedMusicFileItem(resolved) &&
                    com.example.data.music.MusicFormatPolicy.containsVideoStream(
                        context = context,
                        path = resolved.path,
                        contentUriString = resolved.contentUriString,
                        modifiedMs = resolved.modifiedTime,
                        sizeBytes = resolved.sizeBytes
                    )
                when {
                    com.example.data.video.VideoLibraryStore.isVideoFileItem(resolved) || hasMixedVideoStream -> {
                        standaloneVideoPlayerLaunched = true
                        viewModel.videoController.openVideoFromFile(resolved)
                        viewModel.openSecondaryRoute("video_player")
                    }
                    com.example.data.music.MusicFormatPolicy.isAudioOnlySupportedMusicItem(context, resolved) -> {
                        viewModel.playAudio(resolved)
                        viewModel.musicController.openFullPlayer()
                    }
                    com.example.util.ImageIntentHelper.isImageFileItem(resolved) -> {
                        val img = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            com.example.util.ImageIntentHelper.resolveGalleryImageFromUri(context, targetUri, targetMime)
                        }
                        if (img != null) {
                            directImageViewerSession = DirectImageViewerSession(
                                images = listOf(img),
                                initialIndex = 0,
                                isExternalIntent = true
                            )
                        } else {
                            sheetFileItem = resolved
                        }
                    }
                    ext in listOf("txt", "json", "xml", "md", "csv", "log", "kt", "java", "html", "css", "js", "ini", "yaml", "yml", "properties") -> {
                        viewModel.openTextEditor(resolved)
                        viewModel.openSecondaryRoute("text_editor")
                    }
                    resolved.category == FileCategory.PDF ||
                        resolved.category == FileCategory.DOCUMENTS ||
                        ext in listOf("pdf", "doc", "docx", "odt", "rtf", "pptx", "xlsx", "ppt", "xls") -> {
                        viewModel.openDocumentReader(resolved)
                    }
                    resolved.category == FileCategory.ARCHIVES ||
                        ext in listOf("zip", "rar", "7z", "tar", "gz", "gzip") -> {
                        pendingExtractArchiveItem = resolved
                        pendingExtractEncrypted = false
                        viewModel.openSecondaryRoute("extract_archive")
                    }
                    else -> {
                        // Do not re-launch ACTION_VIEW chooser on incoming intents to avoid loops.
                        sheetFileItem = resolved
                    }
                }
            } else {
                viewModel.showSnackbar(context.getString(R.string.msg_unable_open_external_uri))
            }
        }
    }

    LaunchedEffect(incomingShareCounter, pendingIncomingShareIntent, authState) {
        if (authState.canAccessApp &&
            incomingShareCounter > handledIncomingShareCounter &&
            pendingIncomingShareIntent != null
        ) {
            handledIncomingShareCounter = incomingShareCounter
            val targetIntent = pendingIncomingShareIntent
            val resolved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.example.util.ExternalFileIntentHelper.resolveShareItemsFromIntent(context, targetIntent)
            }
            onConsumeIncomingShare()
            if (resolved.isNotEmpty()) {
                sheetFileItem = null
                viewModel.closeSearch()
                pendingUnifiedShareFiles = resolved
            } else {
                val sharedText = targetIntent?.getStringExtra(Intent.EXTRA_TEXT)
                if (!sharedText.isNullOrBlank()) {
                    val forward = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, sharedText)
                    }
                    val chooser = Intent.createChooser(forward, null).apply {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                            putExtra(
                                Intent.EXTRA_EXCLUDE_COMPONENTS,
                                arrayOf(android.content.ComponentName(context, MainActivity::class.java))
                            )
                        }
                    }
                    runCatching { context.startActivity(chooser) }
                        .onFailure { viewModel.showSnackbar(context.getString(R.string.msg_no_readable_files_to_share)) }
                } else {
                    viewModel.showSnackbar(context.getString(R.string.msg_no_readable_files_to_share))
                }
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
        viewModel.videoController.refreshLibrary(showLoading = true, force = true)
    }

    val musicPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissionStatus()
        viewModel.musicController.refreshLibrary(showLoading = true)
    }

    val musicNotificationPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && viewModel.musicController.state.value.isPlaying) {
            com.example.music.MusicPlaybackService.startOrUpdate(context)
        }
    }

    var hasAutoPromptedMusicPermission by remember { mutableStateOf(false) }
    var hasAutoPromptedMusicNotificationPermission by remember { mutableStateOf(false) }
    var hasAutoPromptedVideoPermission by remember { mutableStateOf(false) }

    LaunchedEffect(musicState.isPlaying) {
        if (musicState.isPlaying &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            !hasAutoPromptedMusicNotificationPermission &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            hasAutoPromptedMusicNotificationPermission = true
            musicNotificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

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
                } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                    !hasAutoPromptedMusicNotificationPermission &&
                    androidx.core.content.ContextCompat.checkSelfPermission(
                        context,
                        android.Manifest.permission.POST_NOTIFICATIONS
                    ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    hasAutoPromptedMusicNotificationPermission = true
                    musicNotificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            "video_player", "quick_videos", "videos" -> {
                viewModel.videoController.refreshOnOpenOrResume()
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
                        viewModel.openSecondaryRoute("quick_cloud_storage", replaceRoot = true)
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
            viewModel.showSnackbar(context.getString(R.string.msg_no_browser_signin))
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
                                viewModel.openSecondaryRoute("quick_cloud_storage", replaceRoot = true)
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
        if (!appSettings.appLockEnabled && !viewModel.vaultManager.isAppLockEnabled()) {
            isAppLocked = false
        }
    }
    val latestSettings by rememberUpdatedState(appSettings)

    // Enforce Stealth Mode privacy (FLAG_SECURE blocks screenshots and hides recents thumbnail)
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
        val isInstalledAppEntry = file.path.startsWith("app://")
        val isLocalPath = !isInstalledAppEntry && !file.path.startsWith("content://") && !file.path.startsWith("http")
        val isMissingLocalFile = isLocalPath && file.path.isNotBlank() && !File(file.path).exists()
        val hasMixedVideoStream = !isInstalledAppEntry && !isMissingLocalFile && !file.isDirectory &&
            com.example.data.music.MusicFormatPolicy.isSupportedMusicFileItem(file) &&
            com.example.data.music.MusicFormatPolicy.containsVideoStream(
                context = context,
                path = file.path,
                contentUriString = file.contentUriString,
                modifiedMs = file.modifiedTime,
                sizeBytes = file.sizeBytes
            )
        if (isInstalledAppEntry) {
            val pkgName = file.path.removePrefix("app://").trim()
            val launchIntent = runCatching { context.packageManager.getLaunchIntentForPackage(pkgName) }.getOrNull()
            if (launchIntent != null) {
                runCatching { context.startActivity(launchIntent) }
                    .onFailure { viewModel.showSnackbar(context.getString(R.string.recent_files_missing_msg)) }
            } else {
                viewModel.openSecondaryRoute("quick_applications")
            }
        } else if (isMissingLocalFile) {
            viewModel.showSnackbar(context.getString(R.string.recent_files_missing_msg))
        } else if (file.isDirectory) {
            viewModel.loadDirectory(file.path)
            viewModel.selectTab(1)
        } else if (com.example.data.video.VideoLibraryStore.isVideoFileItem(file) || hasMixedVideoStream) {
            standaloneVideoPlayerLaunched = true
            viewModel.videoController.openVideoFromFile(file)
            viewModel.openSecondaryRoute("video_player")
        } else if (com.example.data.music.MusicFormatPolicy.isAudioOnlySupportedMusicItem(context, file)) {
            viewModel.playAudio(file)
            viewModel.musicController.openFullPlayer()
        } else if (com.example.util.ImageIntentHelper.isImageFileItem(file)) {
            openImageInInternalViewer(file)
        } else if (appSettings.openTextFilesInApp &&
            file.extension.lowercase() in listOf("txt", "json", "xml", "md", "csv", "log", "kt", "java", "html", "css", "js", "ini", "yaml", "yml", "properties")
        ) {
            viewModel.openTextEditor(file)
            viewModel.openSecondaryRoute("text_editor")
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
                    context.startActivity(Intent.createChooser(viewIntent, context.getString(R.string.msg_open_chooser, file.name)))
                    openedWithIntent = true
                } catch (_: Exception) {}
            }
            if (!openedWithIntent) {
                when (file.category) {
                    FileCategory.IMAGES -> openImageInInternalViewer(file)
                    FileCategory.VIDEOS -> viewModel.openSecondaryRoute("video_player")
                    FileCategory.AUDIO -> viewModel.openSecondaryRoute("music_player")
                    FileCategory.PDF -> {
                        viewModel.openDocumentReader(file)
                    }
                    FileCategory.DOCUMENTS -> {
                        viewModel.openDocumentReader(file)
                    }
                    FileCategory.ARCHIVES -> viewModel.openSecondaryRoute("extract_archive")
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
                viewModel.recentItemsTracker.onAppForegrounded()
                viewModel.refreshPermissionStatus()
                viewModel.musicController.refreshAudioConnectionStatus()
                if (activeToolId == "video_player" || activeToolId == "quick_videos" || activeToolId == "videos") {
                    viewModel.videoController.refreshOnOpenOrResume()
                }
                com.example.widget.LinkUpWidgetScreenMonitor.ensureMonitoring(context)
                com.example.widget.TasksWidgetUpdater.refreshAllWidgetsAsync(context)
                com.example.widget.BlockNoteWidgetUpdater.refreshAllWidgetsAsync(context)
                viewModel.vaultManager.isPremiumActive()
                if (viewModel.vaultManager.isAppLockConfigured() &&
                    (isAppLocked || viewModel.vaultManager.shouldAutoLock(isColdLaunch = false))
                ) {
                    isAppLocked = true
                }
            } else if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                if (isAppLocked) {
                    viewModel.vaultManager.markAuthPending()
                }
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
                    viewModel.popSecondaryRoute()
                }
            }
        } else if (musicState.isFullPlayerOpen) {
            viewModel.musicController.closeFullPlayer()
        } else if (isSearchExpanded) {
            viewModel.resetSearchState()
        } else if (activeToolId != null) {
            activeGalleryInitialPath = null
            standaloneVideoPlayerLaunched = false
            viewModel.popSecondaryRoute()
        } else if (selectedTab == 4 && settingsSubPage != null) {
            viewModel.openSettingsSubPage(null)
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

    val isIntroCompleted by viewModel.isIntroCompleted.collectAsState()
    var onboardingStep by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(isIntroCompleted) {
        if (!isIntroCompleted) {
            onboardingStep = 0
        }
    }

    if (!isIntroCompleted) {
        val reducedMotion = com.example.util.rememberReducedMotion()
        AnimatedContent(
            targetState = onboardingStep,
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(animationSpec = androidx.compose.animation.core.snap()) togetherWith
                        fadeOut(animationSpec = androidx.compose.animation.core.snap())
                } else if (targetState > initialState) {
                    (fadeIn(animationSpec = androidx.compose.animation.core.tween(240)) +
                        androidx.compose.animation.slideInHorizontally(
                            animationSpec = androidx.compose.animation.core.tween(260)
                        ) { it / 5 }) togetherWith
                        (fadeOut(animationSpec = androidx.compose.animation.core.tween(180)) +
                            androidx.compose.animation.slideOutHorizontally(
                                animationSpec = androidx.compose.animation.core.tween(220)
                            ) { -it / 5 })
                } else {
                    (fadeIn(animationSpec = androidx.compose.animation.core.tween(240)) +
                        androidx.compose.animation.slideInHorizontally(
                            animationSpec = androidx.compose.animation.core.tween(260)
                        ) { -it / 5 }) togetherWith
                        (fadeOut(animationSpec = androidx.compose.animation.core.tween(180)) +
                            androidx.compose.animation.slideOutHorizontally(
                                animationSpec = androidx.compose.animation.core.tween(220)
                            ) { it / 5 })
                }
            },
            label = "onboarding_step_transition"
        ) { step ->
            if (step == 0) {
                IntroWalkthroughScreen(
                    onCompleteIntro = { onboardingStep = 1 },
                    onNavigateToAuth = { onboardingStep = 1 }
                )
            } else {
                BackHandler { onboardingStep = 0 }
                com.example.ui.screens.intro.LanguageSelectionOnboardingScreen(
                    selectedLanguageTag = appSettings.languageTag,
                    onSelectLanguage = { tag -> viewModel.setLanguageTag(tag) },
                    onContinue = {
                        viewModel.setLanguageTag(appSettings.languageTag)
                        viewModel.authManager.setIntroCompleted(true)
                    },
                    onBack = { onboardingStep = 0 }
                )
            }
        }
        return
    }

    if (!authState.canAccessApp) {
        AuthContainerPage(
            authManager = viewModel.authManager,
            onShowMessage = { msg -> viewModel.showSnackbar(msg) }
        )
        return
    }

    val isFullScreenDocReaderOpen = activeReaderDocument != null
    val isVideoPlayerShowing = (videoPlaybackState.isPlayerOpen || videoPlaybackState.isFullscreen) &&
        videoPlaybackState.currentVideo != null
    val isFullMusicPlayerShowing = musicState.isFullPlayerOpen && musicState.currentTrack != null
    val effectiveNoteEditorFullScreen = isNoteEditorFullScreen &&
        activeToolId in setOf("block_note", "digital_notes", "notes") &&
        blockNoteScreen == BlockNoteScreen.NOTE_EDITOR
    val navigationState = remember(
        selectedTab,
        secondaryRouteStack,
        settingsSubPage,
        isFullScreenDocReaderOpen,
        isVideoPlayerShowing,
        isFullMusicPlayerShowing,
        directImageViewerSession,
        isNotificationCenterOpen,
        isProfileOpen,
        isVaultDialogOpen,
        isAppLocked,
        effectiveNoteEditorFullScreen
    ) {
        LinkUpNavigationState(
            selectedTab = selectedTab,
            secondaryRouteStack = secondaryRouteStack,
            settingsSubPage = settingsSubPage,
            isDocumentReaderOpen = isFullScreenDocReaderOpen,
            isVideoPlayerOpen = isVideoPlayerShowing,
            isMusicFullPlayerOpen = isFullMusicPlayerShowing,
            isImageViewerOpen = directImageViewerSession != null,
            isNotificationCenterOpen = isNotificationCenterOpen,
            isProfileOverlayOpen = isProfileOpen,
            isVaultDialogOpen = isVaultDialogOpen,
            isAppLocked = isAppLocked,
            isNoteEditorFullScreen = effectiveNoteEditorFullScreen
        )
    }
    val isSettingsInSubPage = navigationState.isSettingsInSubPage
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
        effectiveNoteEditorFullScreen,
        cloudBrowserState.activeAccountId,
        activeCloudAccountName,
        musicActiveSection,
        shareDestination,
        zipActiveTab,
        vaultMode,
        blockNoteScreen,
        archiveManagerMode,
        isSettingsInSubPage,
        appSettings.privateVaultEnabled,
        appSettings.languageTag
    ) {
        if (isFullScreenDocReaderOpen || isVideoPlayerShowing || isFullMusicPlayerShowing || effectiveNoteEditorFullScreen) {
            UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
        } else if (activeToolId != null) {
            when (activeToolId) {
                "quick_favorite", "favorites" -> UnifiedSearchContext(context.getString(R.string.search_hint_favorites), showTypeFilters = true)
                "quick_trash", "trash" -> UnifiedSearchContext(context.getString(R.string.search_hint_trash), showTypeFilters = true)
                "quick_downloads" -> UnifiedSearchContext(context.getString(R.string.search_hint_downloads), showTypeFilters = true)
                "quick_applications", "applications_manager" -> UnifiedSearchContext(context.getString(R.string.search_hint_applications), showTypeFilters = false)
                "quick_cloud_storage" -> if (cloudBrowserState.activeAccountId != null) {
                    UnifiedSearchContext(
                        context.getString(
                            R.string.search_hint_cloud_files,
                            activeCloudAccountName.ifBlank { context.getString(R.string.search_hint_cloud_word) }
                        ),
                        showTypeFilters = true
                    )
                } else {
                    UnifiedSearchContext(context.getString(R.string.search_hint_cloud_accounts), showTypeFilters = false)
                }
                "compress_zip", "extract_archive" -> if (zipActiveTab == 0) {
                    UnifiedSearchContext(context.getString(R.string.search_hint_files_compress), showTypeFilters = true)
                } else {
                    UnifiedSearchContext(context.getString(R.string.search_hint_zip_archives), showTypeFilters = false)
                }
                "linkup_share", "linkup_share_send", "linkup_share_receive", "nearby_devices" -> when (shareDestination) {
                    ShareScreenDestination.FILE_SELECTION -> UnifiedSearchContext(context.getString(R.string.search_hint_files_share), showTypeFilters = true)
                    ShareScreenDestination.TRANSFER_HISTORY -> UnifiedSearchContext(context.getString(R.string.search_hint_transfer_history), showTypeFilters = false)
                    else -> UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
                }
                "share_anything" -> UnifiedSearchContext(context.getString(R.string.search_hint_files_share), showTypeFilters = true)
                "hidden_files" -> UnifiedSearchContext(context.getString(R.string.search_hint_hidden_items), showTypeFilters = true)
                "private_vault", "private_vault_plus" -> if (
                    appSettings.privateVaultEnabled &&
                    (vaultMode == VaultScreenMode.HOME || vaultMode == VaultScreenMode.IMPORT)
                ) {
                    UnifiedSearchContext(context.getString(R.string.search_hint_vault_items), showTypeFilters = true)
                } else {
                    UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
                }
                "private_vault_pro" -> UnifiedSearchContext(context.getString(R.string.search_hint_vault_items), showTypeFilters = true)
                "advanced_archive_manager", "archive_master" -> if (archiveManagerMode == ArchiveMode.CREATE) {
                    UnifiedSearchContext(context.getString(R.string.search_hint_files_archive), showTypeFilters = true)
                } else {
                    UnifiedSearchContext(context.getString(R.string.search_hint_zip_archives), showTypeFilters = false)
                }
                "remote_sharing", "secure_sharing" -> UnifiedSearchContext(context.getString(R.string.search_hint_files_share), showTypeFilters = true)
                "batch_file_studio" -> UnifiedSearchContext(context.getString(R.string.search_hint_batch_files), showTypeFilters = true)
                "storage_cleaner" -> UnifiedSearchContext(context.getString(R.string.search_hint_cleaner_files), showTypeFilters = true)
                "large_files", "discovery_large_files" -> UnifiedSearchContext(context.getString(R.string.search_hint_large_files), showTypeFilters = true)
                "clean_duplicates", "discovery_duplicates" -> UnifiedSearchContext(context.getString(R.string.search_hint_duplicate_files), showTypeFilters = true)
                "discovery_empty_folders" -> UnifiedSearchContext(context.getString(R.string.search_hint_empty_folders), showTypeFilters = false)
                "discovery_old_downloads" -> UnifiedSearchContext(context.getString(R.string.search_hint_old_downloads), showTypeFilters = true)
                "discovery_recently_modified" -> UnifiedSearchContext(context.getString(R.string.search_hint_recent_modified), showTypeFilters = true)
                "secure_transfer" -> UnifiedSearchContext(context.getString(R.string.search_hint_encrypted_transfer), showTypeFilters = true)
                "music_player", "quick_music" -> if (musicActiveSection != MusicSection.SETTINGS) {
                    UnifiedSearchContext(context.getString(R.string.search_hint_music_library), showTypeFilters = false)
                } else {
                    UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
                }
                "video_player", "quick_videos", "videos" -> UnifiedSearchContext(context.getString(R.string.search_hint_videos), showTypeFilters = false)
                "gallery", "quick_photos" -> UnifiedSearchContext(context.getString(R.string.search_hint_photos_albums), showTypeFilters = false)
                "quick_documents", "documents", "documents_reader", "pdf_reader" -> UnifiedSearchContext(context.getString(R.string.search_hint_documents), showTypeFilters = false)
                "block_note", "digital_notes", "notes" -> if (blockNoteScreen == BlockNoteScreen.HOME || blockNoteScreen == BlockNoteScreen.ALL_NOTES) {
                    UnifiedSearchContext(context.getString(R.string.search_hint_notes), showTypeFilters = false)
                } else {
                    UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
                }
                "tasks_tool", "tasks" -> UnifiedSearchContext(context.getString(R.string.search_hint_tasks), showTypeFilters = false)
                "recent_files" -> UnifiedSearchContext(context.getString(R.string.tool_recent_files), showTypeFilters = false)
                "storage_analyzer" -> UnifiedSearchContext(context.getString(R.string.search_hint_files_tab), showTypeFilters = true)
                else -> UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
            }
        } else {
            when (selectedTab) {
                0 -> UnifiedSearchContext(context.getString(R.string.search_hint_explore_tab), showTypeFilters = true)
                1 -> UnifiedSearchContext(
                    if (currentSource == StorageSource.GOOGLE_DRIVE) context.getString(R.string.search_hint_gdrive_tab)
                    else context.getString(R.string.search_hint_files_tab),
                    showTypeFilters = true
                )
                2 -> UnifiedSearchContext(context.getString(R.string.search_hint_home_tab), showTypeFilters = true)
                3 -> UnifiedSearchContext(context.getString(R.string.search_hint_tools_tab), showTypeFilters = false)
                4 -> if (!isSettingsInSubPage) {
                    UnifiedSearchContext(context.getString(R.string.search_hint_settings_tab), showTypeFilters = false)
                } else {
                    UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
                }
                else -> UnifiedSearchContext("", showTypeFilters = false, isSearchAvailable = false)
            }
        }
    }

    CompositionLocalProvider(
        LocalHapticFeedback provides effectiveHaptic,
        com.example.ui.components.LocalUnifiedShareHandler provides launchUnifiedShare
    ) {
    if (isAppLocked) {
        var lockFeedback by remember { mutableStateOf<String?>(null) }
        val triggerBiometricUnlock: () -> Unit = {
            BiometricAuthHelper.authenticate(
                context = context,
                title = context.getString(R.string.applock_unlock_title),
                subtitle = context.getString(R.string.applock_unlock_subtitle),
                negativeButtonText = context.getString(R.string.action_cancel),
                onSuccess = {
                    lockFeedback = null
                    viewModel.vaultManager.recordUnlock()
                    isAppLocked = false
                },
                onError = { err ->
                    viewModel.vaultManager.markAuthPending()
                    lockFeedback = err
                },
                onCancel = {
                    viewModel.vaultManager.markAuthPending()
                    lockFeedback = context.getString(R.string.applock_cancel_error)
                }
            )
        }
        AppLockGateOverlay(
            fingerprintEnabled = appSettings.fingerprintEnabled,
            faceEnabled = appSettings.faceEnabled,
            accentColor = Color(appSettings.accentColorArgb),
            authError = lockFeedback,
            onBiometricUnlock = triggerBiometricUnlock,
            credentialFallbackEnabled = viewModel.vaultManager.hasCredentialSet(),
            authMethod = viewModel.vaultManager.getAuthMethod(),
            onVerifyCredential = { secret ->
                val ok = viewModel.verifyAppLockCredential(secret)
                if (!ok) {
                    viewModel.vaultManager.markAuthPending()
                }
                ok
            },
            onCredentialUnlockSuccess = {
                lockFeedback = null
                viewModel.vaultManager.recordUnlock()
                isAppLocked = false
            },
            remainingCooldownMsProvider = { viewModel.vaultManager.getRemainingCooldownMs() }
        )
    } else {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AnimatedVisibility(
                visible = navigationState.shouldShowTopBarAndFooter,
                enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val filesViewPageKey = when (currentSource) {
                        StorageSource.SD_CARD -> com.example.ui.components.BrowseViewModePage.SD_CARD
                        StorageSource.GOOGLE_DRIVE -> com.example.ui.components.BrowseViewModePage.GOOGLE_DRIVE
                        else -> com.example.ui.components.BrowseViewModePage.LOCAL_STORAGE
                    }
                    val (sourceBrowseViewMode, setSourceBrowseViewMode) =
                        com.example.ui.components.rememberBrowseViewMode(filesViewPageKey)
                    val showTopBarViewSwitch = activeToolId == null && selectedTab == 1
                    LinkUpTopBar(
                        onThemeToggleClick = { viewModel.toggleTheme() },
                        onSearchClick = { viewModel.toggleSearch() },
                        onPremiumClick = { viewModel.openSecondaryRoute("subscription_page") },
                        onProfileClick = { viewModel.openSecondaryRoute("account_profile") },
                        unreadNotifications = unreadNotificationsCount,
                        onNotificationsClick = { viewModel.openNotificationCenter() },
                        isSearchActive = isSearchExpanded && searchContext.isSearchAvailable,
                        showSearchButton = searchContext.isSearchAvailable,
                        activeViewMode = if (showTopBarViewSwitch) sourceBrowseViewMode else null,
                        onSelectViewMode = if (showTopBarViewSwitch) { chosen ->
                            setSourceBrowseViewMode(chosen)
                            viewModel.setViewMode(
                                if (chosen == com.example.ui.components.BrowseViewMode.ICON) {
                                    com.example.ui.viewmodel.ViewMode.GRID
                                } else {
                                    com.example.ui.viewmodel.ViewMode.LIST
                                }
                            )
                        } else null,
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
                            onSelectFilter = { viewModel.setSearchTypeFilter(it) },
                            searchHistory = if (appSettings.incognitoBrowsing) emptyList() else appSettings.searchHistory,
                            onSubmitSearch = { viewModel.addSearchHistoryQuery(it) },
                            onClearSearchHistory = { viewModel.clearSearchHistory() }
                        )
                    }
                }
            }
        },
        bottomBar = {
            val showBgVideoMiniBar = videoPlaybackState.isBackgroundAudioActive &&
                videoPlaybackState.currentVideo != null &&
                !videoPlaybackState.isPlayerOpen &&
                !videoPlaybackState.isFullscreen
            if (navigationState.shouldShowTopBarAndFooter &&
                (showBgVideoMiniBar || navigationState.shouldShowBottomNav)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (showBgVideoMiniBar) {
                        com.example.ui.screens.videos.BackgroundVideoMiniBar(
                            playbackState = videoPlaybackState,
                            onOpenPlayer = {
                                standaloneVideoPlayerLaunched = true
                                viewModel.videoController.reopenPlayerFromBackground()
                                viewModel.openSecondaryRoute("video_player")
                            },
                            onTogglePlayPause = { viewModel.videoController.togglePlayPause() },
                            onStop = { viewModel.videoController.stopBackgroundPlayback() }
                        )
                    }
                    if (navigationState.shouldShowBottomNav) {
                        LinkUpBottomNav(
                            selectedTab = selectedTab,
                            onTabSelected = { tab ->
                                if (videoPlaybackState.isPlayerOpen && !videoPlaybackState.isBackgroundAudioActive) {
                                    viewModel.videoController.exitPlayerWithoutBackground()
                                }
                                standaloneVideoPlayerLaunched = false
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
                    .consumeWindowInsets(innerPadding)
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
            } else {
                val currentToolId = activeToolId
                if (currentToolId != null) {
                    ActiveToolRouteHost(
                        toolId = currentToolId,
                        viewModel = viewModel,
                    allIndexedOrLoadedFiles = allIndexedOrLoadedFiles,
                    isPremiumActive = isPremiumActive,
                    activeGalleryInitialPath = activeGalleryInitialPath,
                    focusedTaskIdForScreen = focusedTaskIdForScreen,
                    initialTasksCategoryForScreen = initialTasksCategoryForScreen,
                    focusedNoteIdForScreen = focusedNoteIdForScreen,
                    openNewBlockNoteForScreen = openNewBlockNoteForScreen,
                    focusedWhatsNewVersionCode = focusedWhatsNewVersionCode,
                    stagedShareFiles = stagedShareFiles,
                    stagedShareMode = stagedShareMode,
                    stagedShareRequestKey = stagedShareRequestKey,
                    onSetActiveToolId = { target ->
                        if (target == null) {
                            viewModel.popSecondaryRoute()
                        } else {
                            viewModel.openSecondaryRoute(target)
                        }
                    },
                    onClearLauncherShortcutSession = { viewModel.clearSecondaryRoutes() },
                    onClearGalleryInitialPath = { activeGalleryInitialPath = null },
                    onSetStandaloneVideoPlayerLaunched = { standaloneVideoPlayerLaunched = it },
                    onSetMusicActiveSection = { musicActiveSection = it },
                    onSetShareDestination = { shareDestination = it },
                    onSetZipActiveTab = { zipActiveTab = it },
                    onSetVaultMode = { vaultMode = it },
                    onSetBlockNoteScreen = { blockNoteScreen = it },
                    onSetArchiveManagerMode = { archiveManagerMode = it },
                    onClearFocusedTaskId = { focusedTaskIdForScreen = null },
                    onClearInitialTasksCategory = { initialTasksCategoryForScreen = null },
                    onClearFocusedNoteId = { focusedNoteIdForScreen = null },
                    onClearOpenNewBlockNote = { openNewBlockNoteForScreen = false },
                    onSetFocusedTaskId = { focusedTaskIdForScreen = it },
                    onSetRestrictedHideItems = { pendingRestrictedHideItems = it },
                    launchUnifiedShare = launchUnifiedShare,
                    requestStorageAccess = requestStorageAccess,
                    openFileItem = openFileItem,
                    openWithExternalApp = openWithExternalApp,
                    launchGoogleDriveSignIn = launchGoogleDriveSignIn,
                    onRequestVideoPermissions = {
                        videoPermissionLauncher.launch(viewModel.videoController.store.getRequiredPermissions())
                    },
                    onRequestMusicPermissions = {
                        musicPermissionLauncher.launch(viewModel.musicController.store.getRequiredAudioPermissions())
                    },
                    onRequestGalleryPermissions = {
                        galleryPermissionLauncher.launch(viewModel.galleryController.getRequiredPermissions())
                    },
                    onPickSystemRestoreFolder = {
                        restoreTreePickerLauncher.launch(null)
                    },
                    onFileMoreClick = { file -> sheetFileItem = file },
                    onNoteEditorFullScreenChanged = { isNoteEditorFullScreen = it }
                    )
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
                            onFreeUpSpace = { viewModel.openSecondaryRoute("discovery_large_files") },
                            onFindDuplicates = { viewModel.openSecondaryRoute("discovery_duplicates") },
                            onOrganizeDownloads = { viewModel.openSecondaryRoute("discovery_old_downloads") },
                            onProtectFiles = { viewModel.openSecondaryRoute("private_vault") },
                            onCategoryClick = { cat ->
                                viewModel.selectTab(1)
                                viewModel.setFilterCategory(cat)
                            },
                            onToggleAudio = { viewModel.toggleAudioPlayback() },
                            onOpenNote = { note ->
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    viewModel.openSecondaryRoute("subscription_page")
                                } else {
                                    focusedNoteIdForScreen = note.id.takeIf { it > 0L }
                                    viewModel.openSecondaryRoute("block_note")
                                }
                            },
                            onNewNote = {
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    viewModel.openSecondaryRoute("subscription_page")
                                } else {
                                    openNewBlockNoteForScreen = true
                                    viewModel.openSecondaryRoute("block_note")
                                }
                            },
                            onToggleNoteDone = { note -> viewModel.toggleNoteDone(note) },
                            onFileClick = { file -> openFileItem(file) },
                            onOpenStorageDashboard = {
                                viewModel.selectManagedStorage(StorageSource.LOCAL)
                                viewModel.openSecondaryRoute("storage_analyzer")
                            },
                            onOpenTool = { toolId ->
                                if ((toolId == "tasks_tool" || toolId == "hidden_files" || toolId == "app_lock" || toolId == "cast_tool" || toolId == "crypted" || toolId in setOf("block_note", "digital_notes", "notes")) && !viewModel.vaultManager.isPremiumActive()) {
                                    viewModel.openSecondaryRoute("subscription_page")
                                } else {
                                    viewModel.openSecondaryRoute(toolId)
                                }
                            },
                            onOpenPremium = { viewModel.openSecondaryRoute("subscription_page") },
                            vaultManager = viewModel.vaultManager,
                            musicUiState = musicState,
                            onMusicPrevious = { viewModel.musicController.skipPrevious() },
                            onMusicNext = { viewModel.musicController.skipNext() },
                            storageInsights = storageInsights,
                            onRefreshStorageInsights = { viewModel.refreshExploreStorageInsights() },
                            onAddTask = { title, details ->
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    viewModel.openSecondaryRoute("subscription_page")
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
                                    viewModel.openSecondaryRoute("subscription_page")
                                } else {
                                    initialTasksCategoryForScreen = null
                                    viewModel.openSecondaryRoute("tasks_tool")
                                }
                            },
                            onOpenUpcomingTasks = {
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    viewModel.openSecondaryRoute("subscription_page")
                                } else {
                                    initialTasksCategoryForScreen = com.example.data.model.TaskCategoryTab.UPCOMING
                                    viewModel.openSecondaryRoute("tasks_tool")
                                }
                            },
                            onOpenTaskDetails = { task ->
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    viewModel.openSecondaryRoute("subscription_page")
                                } else {
                                    focusedTaskIdForScreen = task.id
                                    viewModel.openSecondaryRoute("tasks_tool")
                                }
                            },
                            onToggleTaskComplete = { task ->
                                if (viewModel.vaultManager.isPremiumActive()) {
                                    viewModel.toggleTaskCompletion(task)
                                } else {
                                    viewModel.openSecondaryRoute("subscription_page")
                                }
                            },
                            onCreateTask = { title, desc, dueAt, hasTime, priority, reminder, reminderAt, repeat ->
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    viewModel.openSecondaryRoute("subscription_page")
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
                            onOpenLargeFiles = { viewModel.openSecondaryRoute("discovery_large_files") },
                            onOpenDuplicateFiles = { viewModel.openSecondaryRoute("discovery_duplicates") },
                            onOpenEmptyFolders = { viewModel.openSecondaryRoute("discovery_empty_folders") },
                            onOpenOldDownloads = { viewModel.openSecondaryRoute("discovery_old_downloads") },
                            onOpenRecentlyModified = { viewModel.openSecondaryRoute("discovery_recently_modified") },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() },
                            onCreateTaskFull = { item ->
                                if (!viewModel.vaultManager.isPremiumActive()) {
                                    viewModel.openSecondaryRoute("subscription_page")
                                } else {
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
                                }
                            }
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
                            val activeFilesViewKey = when (currentSource) {
                                StorageSource.SD_CARD -> com.example.ui.components.BrowseViewModePage.SD_CARD
                                StorageSource.GOOGLE_DRIVE -> com.example.ui.components.BrowseViewModePage.GOOGLE_DRIVE
                                else -> com.example.ui.components.BrowseViewModePage.LOCAL_STORAGE
                            }
                            val (persistedFilesViewMode, setPersistedFilesViewMode) =
                                com.example.ui.components.rememberBrowseViewMode(activeFilesViewKey)
                            val effectiveFilesViewMode = if (persistedFilesViewMode == com.example.ui.components.BrowseViewMode.ICON) {
                                com.example.ui.viewmodel.ViewMode.GRID
                            } else {
                                com.example.ui.viewmodel.ViewMode.LIST
                            }
                            FilesScreen(
                                currentSource = currentSource,
                                availableSources = availableFileSources,
                                currentPath = currentPath,
                                files = filesInCurrentDir,
                                viewMode = effectiveFilesViewMode,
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
                                            viewModel.openSecondaryRoute("quick_cloud_storage")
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
                                val next = if (persistedFilesViewMode == com.example.ui.components.BrowseViewMode.LIST) {
                                    com.example.ui.components.BrowseViewMode.ICON
                                } else {
                                    com.example.ui.components.BrowseViewMode.LIST
                                }
                                setPersistedFilesViewMode(next)
                                viewModel.setViewMode(
                                    if (next == com.example.ui.components.BrowseViewMode.ICON) com.example.ui.viewmodel.ViewMode.GRID
                                    else com.example.ui.viewmodel.ViewMode.LIST
                                )
                            },
                            onSelectViewMode = { chosen ->
                                setPersistedFilesViewMode(chosen)
                                viewModel.setViewMode(
                                    if (chosen == com.example.ui.components.BrowseViewMode.ICON) com.example.ui.viewmodel.ViewMode.GRID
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
                            onClearExternalSearch = { viewModel.clearSearchQuery() },
                            highlightedFilePath = highlightedFilePath,
                            onClearHighlightedFile = { viewModel.clearHighlightedFilePath() }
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
                            cloudAccounts = cloudAccounts,
                            onStorageClick = { dev ->
                                when (dev.source) {
                                    StorageSource.ADD_STORAGE -> viewModel.openSecondaryRoute("quick_cloud_storage")
                                    StorageSource.GOOGLE_DRIVE -> {
                                        val match = cloudAccounts.firstOrNull { acc ->
                                            (acc.id == dev.mountPath || acc.provider == com.example.data.cloud.CloudProvider.GOOGLE_DRIVE) &&
                                                (acc.status == com.example.data.cloud.CloudConnectionStatus.CONNECTED ||
                                                    acc.status == com.example.data.cloud.CloudConnectionStatus.REFRESHING)
                                        }
                                        if (match != null) {
                                            viewModel.selectManagedStorage(StorageSource.GOOGLE_DRIVE, match.id)
                                            viewModel.openSecondaryRoute("storage_analyzer")
                                        } else {
                                            viewModel.showSnackbar(context.getString(R.string.storage_mgmt_unavailable_desc))
                                            viewModel.openSecondaryRoute("quick_cloud_storage")
                                        }
                                    }
                                    else -> {
                                        val liveDevice = storageDevices.firstOrNull { it.source == dev.source && it.isConnected }
                                        if (liveDevice != null || dev.isConnected) {
                                            viewModel.selectManagedStorage(dev.source)
                                            viewModel.openSecondaryRoute("storage_analyzer")
                                        } else {
                                            viewModel.refreshStorageDevices()
                                            viewModel.showSnackbar(context.getString(R.string.storage_mgmt_unavailable_desc))
                                        }
                                    }
                                }
                            },
                            onQuickAccessClick = { toolId ->
                                viewModel.openSecondaryRoute(toolId, isLauncherShortcut = true)
                            },
                            onFileClick = { file -> openFileItem(file) },
                            onFileFavoriteToggle = { file -> viewModel.toggleFavorite(file) },
                            onFileMoreClick = { file -> sheetFileItem = file },
                            onOpenStorageAnalyzer = {
                                viewModel.selectManagedStorage(StorageSource.LOCAL)
                                viewModel.openSecondaryRoute("storage_analyzer")
                            },
                            onOpenLargeFiles = { viewModel.openSecondaryRoute("large_files") },
                            onOpenVault = { viewModel.openSecondaryRoute("private_vault") },
                            onOpenConverter = { viewModel.openSecondaryRoute("file_converter") },
                            onOpenWifiTransfer = { viewModel.openSecondaryRoute("nearby_devices") },
                            onOpenAiAssistant = { viewModel.openSecondaryRoute("ai_file_assistant") },
                            onOpenRecentFiles = { viewModel.openSecondaryRoute("recent_files") },
                            onSeeAllTools = { viewModel.selectTab(3) },
                            externalSearchQuery = searchQuery,
                            externalTypeFilter = searchTypeFilter,
                            onClearExternalSearch = { viewModel.clearSearchQuery() },
                            recentEntries = recentFilesHistory,
                            onRecentEntryClick = { entry ->
                                if (!entry.fileExists) {
                                    viewModel.showSnackbar(context.getString(R.string.recent_files_missing_msg))
                                } else {
                                    openFileItem(entry.toFileItem())
                                }
                            }
                        )

                        3 -> ToolsScreen(
                            onToolClick = { toolId ->
                                if ((toolId == "tasks_tool" || toolId == "hidden_files" || toolId == "app_lock" || toolId == "cast_tool" || toolId == "crypted" || toolId in setOf("block_note", "digital_notes", "notes")) && !viewModel.vaultManager.isPremiumActive()) {
                                    viewModel.openSecondaryRoute("subscription_page")
                                } else {
                                    if (toolId == "storage_analyzer") {
                                        viewModel.selectManagedStorage(StorageSource.LOCAL)
                                    }
                                    viewModel.openSecondaryRoute(toolId)
                                }
                            },
                            isPremiumActive = isPremiumActive,
                            onOpenPremiumPaywall = { viewModel.openSecondaryRoute("subscription_page") },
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
                                if (enabled && !viewModel.vaultManager.isPremiumActive()) {
                                    viewModel.openSecondaryRoute("subscription_page")
                                } else {
                                    viewModel.setAppLockEnabled(enabled)
                                    viewModel.showSnackbar(if (enabled) "App Lock enabled" else "App Lock disabled")
                                }
                            },
                            onOpenVaultPinChange = { viewModel.openSecondaryRoute("private_vault") },
                            onCleanCache = { viewModel.cleanJunkCache() },
                            onOpenPremium = { viewModel.openSecondaryRoute("subscription_page") },
                            onOpenAccountProfile = { viewModel.openSecondaryRoute("account_profile") },
                            onOpenNotifications = { viewModel.openNotificationCenter() },
                            onOpenStorageAnalyzer = {
                                viewModel.selectManagedStorage(StorageSource.LOCAL)
                                viewModel.openSecondaryRoute("storage_analyzer")
                            },
                            onOpenCleaner = { viewModel.openSecondaryRoute("clean_duplicates") },
                            onShowMessage = { msg -> viewModel.showSnackbar(msg) },
                            vaultManager = viewModel.vaultManager,
                            storageDevices = storageDevices,
                            authManager = viewModel.authManager,
                            onOpenLogin = {
                                viewModel.selectTab(2)
                                viewModel.authManager.exitGuestToLogin()
                            },
                            onOpenSignUp = {
                                viewModel.selectTab(2)
                                viewModel.authManager.exitGuestToLogin()
                            },
                            onLogout = {
                                viewModel.closeProfile()
                                viewModel.selectTab(2)
                            },
                            onOpenIntro = {
                                viewModel.openSecondaryRoute("intro_pages")
                            },
                            onOpenWhatsNew = {
                                focusedWhatsNewVersionCode = null
                                viewModel.openSecondaryRoute("whats_new")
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
                            onViewModeChange = { mode ->
                                viewModel.setViewMode(mode)
                                com.example.ui.components.BrowseViewModeStore.getInstance(context).setSharedMode(
                                    if (mode == com.example.ui.viewmodel.ViewMode.GRID) {
                                        com.example.ui.components.BrowseViewMode.ICON
                                    } else {
                                        com.example.ui.components.BrowseViewMode.LIST
                                    }
                                )
                            },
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
                                viewModel.showSnackbar(context.getString(if (enabled) R.string.msg_fingerprint_enabled else R.string.msg_fingerprint_disabled))
                            },
                            onToggleFace = { enabled ->
                                viewModel.setFaceEnabled(enabled)
                                viewModel.showSnackbar(context.getString(if (enabled) R.string.msg_face_enabled else R.string.msg_face_disabled))
                            },
                            onRequestStoragePermission = requestStorageAccess,
                            onToggleTwoFactor = { enabled -> viewModel.setTwoFactorEnabled(enabled) },
                            onToggleNotificationsMaster = { enabled -> viewModel.setNotificationsEnabled(enabled) },
                            onToggleNotifyTasks = { enabled -> viewModel.setNotifyTasks(enabled) },
                            onToggleNotifyTransfers = { enabled -> viewModel.setNotifyFileTransfers(enabled) },
                            onToggleNotifyRemoteShare = { enabled -> viewModel.setNotifyRemoteShare(enabled) },
                            onToggleNotifyLowStorage = { enabled -> viewModel.setNotifyLowStorage(enabled) },
                            onToggleNotifySubscription = { enabled -> viewModel.setNotifySubscription(enabled) },
                            onToggleNotifyAppUpdates = { enabled -> viewModel.setNotifyAppUpdates(enabled) },
                            onToggleNotifySecurity = { enabled -> viewModel.setNotifySecurityAlerts(enabled) },
                            onToggleNotifyJunk = { enabled -> viewModel.setNotifyJunkSuggestions(enabled) },
                            onToggleNotifySound = { enabled -> viewModel.setNotificationSoundEnabled(enabled) },
                            onToggleNotifyVibrate = { enabled -> viewModel.setNotificationVibrateEnabled(enabled) },
                            onSelectNotificationSoundId = { soundId -> viewModel.setNotificationSoundId(soundId) },
                            onSendTestNotification = { viewModel.sendTestNotification() },
                            onPermissionUpdated = { viewModel.refreshPermissionAudit() },
                            onRunDiagnostics = { viewModel.runDiagnosticsReport() },
                            externalSearchQuery = searchQuery,
                            onClearExternalSearch = { viewModel.clearSearchQuery() },
                            activeSubPage = settingsSubPage,
                            onSelectSubPage = { subPage -> viewModel.openSettingsSubPage(subPage) }
                        )
                    }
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
                launchUnifiedShare(listOf(file))
            },
            onCopy = { file ->
                viewModel.copyFileToClipboard(file)
                viewModel.selectTab(1)
            },
            onCut = { file ->
                viewModel.cutFileToClipboard(file)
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
                        viewModel.showSnackbar(context.getString(R.string.msg_connect_cloud_first))
                        viewModel.openSecondaryRoute("quick_cloud_storage")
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
            onOpenByPath = { file ->
                viewModel.openByPath(file)
                viewModel.clearSecondaryRoutes()
            },
            confirmBeforeDelete = appSettings.confirmBeforeDelete
        )
    }

    uploadToCloudFileCandidate?.let { uploadFile ->
        AlertDialog(
            onDismissRequest = { uploadToCloudFileCandidate = null },
            title = { Text(androidx.compose.ui.res.stringResource(R.string.msg_upload_to_title, uploadFile.name), fontWeight = FontWeight.Bold) },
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
                    Text(androidx.compose.ui.res.stringResource(R.string.action_cancel))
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

    // Full Notification Center Screen
    if (isNotificationCenterOpen) {
        com.example.ui.screens.NotificationCenterScreen(
            notifications = notificationsHistory,
            unreadCount = unreadNotificationsCount,
            onDismiss = { viewModel.closeNotificationCenter() },
            onMarkRead = { id -> viewModel.markNotificationRead(id) },
            onMarkAllRead = { viewModel.markAllNotificationsRead() },
            onDeleteNotification = { id -> viewModel.deleteNotification(id) },
            onClearAll = { viewModel.clearAllNotifications() },
            onOpenTarget = { entity ->
                val route = entity.targetRoute?.trim().orEmpty()
                when (route) {
                    "", "notification_center" -> viewModel.closeNotificationCenter()
                    "tasks_tool", "tasks" -> {
                        if (!viewModel.vaultManager.isPremiumActive()) {
                            viewModel.openSecondaryRoute("subscription_page", replaceRoot = true)
                        } else {
                            focusedTaskIdForScreen = entity.targetArg?.toLongOrNull()
                            viewModel.openSecondaryRoute("tasks_tool", replaceRoot = true)
                        }
                        viewModel.closeNotificationCenter()
                    }
                    "linkup_share", "nearby_devices" -> {
                        viewModel.openSecondaryRoute("linkup_share", replaceRoot = true)
                        viewModel.closeNotificationCenter()
                    }
                    "remote_sharing", "secure_sharing" -> {
                        viewModel.openSecondaryRoute("remote_sharing", replaceRoot = true)
                        viewModel.closeNotificationCenter()
                    }
                    "settings_about" -> {
                        viewModel.navigateToSettingsSubPage(com.example.ui.screens.settings.SettingsSubPage.ABOUT)
                        viewModel.closeNotificationCenter()
                    }
                    "settings_notifications" -> {
                        viewModel.navigateToSettingsSubPage(com.example.ui.screens.settings.SettingsSubPage.NOTIFICATIONS)
                        viewModel.closeNotificationCenter()
                    }
                    "home" -> {
                        viewModel.selectTab(2)
                        viewModel.closeNotificationCenter()
                    }
                    else -> {
                        viewModel.openSecondaryRoute(route, replaceRoot = true)
                        viewModel.closeNotificationCenter()
                    }
                }
            },
            onOpenSettings = {
                viewModel.navigateToSettingsSubPage(com.example.ui.screens.settings.SettingsSubPage.NOTIFICATIONS)
                viewModel.closeNotificationCenter()
            }
        )
    }

    pendingUnifiedShareFiles?.let { filesToShare ->
        val launchInLinkUp: (List<FileItem>, com.example.share.model.TransferMode) -> Unit = { chosen, mode ->
            coroutineScope.launch {
                val expanded = if (chosen.any { it.isDirectory }) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.example.util.ExternalFileIntentHelper.expandFoldersToShareableFiles(chosen)
                    }
                } else {
                    chosen
                }
                if (expanded.isEmpty()) {
                    viewModel.showSnackbar(context.getString(R.string.msg_no_readable_files_to_share))
                    return@launch
                }
                stagedShareFiles = expanded
                stagedShareMode = mode
                stagedShareRequestKey += 1L
                if (videoPlaybackState.isPlayerOpen && !videoPlaybackState.isBackgroundAudioActive) {
                    viewModel.videoController.exitPlayerWithoutBackground()
                }
                if (musicState.isFullPlayerOpen) {
                    viewModel.musicController.closeFullPlayer()
                }
                viewModel.closeDocumentReader()
                val targetRoute = if (mode == com.example.share.model.TransferMode.REMOTE_SECURE) {
                    "remote_sharing"
                } else {
                    "linkup_share"
                }
                viewModel.openSecondaryRoute(targetRoute)
            }
        }
        com.example.ui.components.UnifiedSharePickerDialog(
            files = filesToShare,
            onDismiss = { pendingUnifiedShareFiles = null },
            onSelectLinkUpShare = { chosen ->
                pendingUnifiedShareFiles = null
                launchInLinkUp(chosen, com.example.share.model.TransferMode.NEARBY_WIFI)
            },
            onSelectRemoteShare = { chosen ->
                pendingUnifiedShareFiles = null
                if (viewModel.vaultManager.isVipActive()) {
                    launchInLinkUp(chosen, com.example.share.model.TransferMode.REMOTE_SECURE)
                } else {
                    viewModel.showSnackbar(context.getString(R.string.unified_share_vip_required_msg))
                    viewModel.openSecondaryRoute("subscription_page")
                }
            },
            onSelectOtherApps = { chosen ->
                pendingUnifiedShareFiles = null
                coroutineScope.launch {
                    val expanded = if (chosen.any { it.isDirectory }) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            com.example.util.ExternalFileIntentHelper.expandFoldersToShareableFiles(chosen)
                        }
                    } else {
                        chosen
                    }
                    if (expanded.isEmpty()) {
                        viewModel.showSnackbar(context.getString(R.string.msg_no_readable_files_to_share))
                        return@launch
                    }
                    val result = com.example.util.ShareHelper.shareFilesWithOptionalCompression(
                        context = context,
                        fileItems = expanded,
                        compressBeforeShare = appSettings.compressBeforeShare
                    )
                    when (result) {
                        is com.example.util.ShareActionResult.Failure -> viewModel.showSnackbar(result.error)
                        is com.example.util.ShareActionResult.Launched -> {
                            if (appSettings.compressBeforeShare && result.message.startsWith("Compressed")) {
                                viewModel.showSnackbar(result.message)
                            }
                        }
                    }
                }
            }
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
                viewModel.selectManagedStorage(StorageSource.LOCAL)
                viewModel.openSecondaryRoute("storage_analyzer")
                viewModel.closeProfile()
            },
            onOpenPremium = {
                viewModel.openSecondaryRoute("subscription_page")
                viewModel.closeProfile()
            },
            authManager = viewModel.authManager,
            onOpenLogin = {
                viewModel.selectTab(2)
                viewModel.closeProfile()
                viewModel.authManager.exitGuestToLogin()
            },
            onOpenSignUp = {
                viewModel.selectTab(2)
                viewModel.closeProfile()
                viewModel.authManager.exitGuestToLogin()
            },
            onLogout = {
                viewModel.selectTab(2)
                viewModel.closeProfile()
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
            viewModel.openSecondaryRoute("subscription_page")
        }
    }

    if (showStoragePermissionDialog) {
        AlertDialog(
            onDismissRequest = { showStoragePermissionDialog = false },
            title = {
                Text(
                    text = androidx.compose.ui.res.stringResource(R.string.msg_storage_access_title, permissionStatus.mode.label),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = androidx.compose.ui.res.stringResource(R.string.msg_storage_access_body),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = {
                            showStoragePermissionDialog = false
                            try {
                                safFolderGrantLauncher.launch(null)
                            } catch (_: Exception) {
                                viewModel.showSnackbar(context.getString(R.string.msg_folder_picker_unavailable))
                            }
                        }
                    ) {
                        Text(androidx.compose.ui.res.stringResource(R.string.msg_select_folder_sd))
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
                    Text(androidx.compose.ui.res.stringResource(R.string.msg_all_files_access))
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showStoragePermissionDialog = false }) {
                        Text(androidx.compose.ui.res.stringResource(R.string.action_cancel))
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
                        Text(androidx.compose.ui.res.stringResource(R.string.msg_media_settings))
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
            onCreatePlaylistAndAdd = { name, path ->
                if (!viewModel.musicController.canCreatePlaylist()) {
                    viewModel.showSnackbar(
                        LocaleHelper.applyLocaleToContext(context, appSettings.languageTag).getString(
                            R.string.vip_playlist_limit_msg,
                            com.example.data.vip.VipConstants.FREE_MAX_MUSIC_PLAYLISTS
                        )
                    )
                } else {
                    viewModel.musicController.createPlaylist(name, listOf(path))
                }
            },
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
                    viewModel.popSecondaryRoute()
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
                launchUnifiedShare(listOf(vid.toFileItem()))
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
                    viewModel.popSecondaryRoute()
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
            },
            isVipActive = isPremiumActive,
            onOpenPremium = {
                viewModel.videoController.exitPlayerWithoutBackground()
                if (standaloneVideoPlayerLaunched) {
                    standaloneVideoPlayerLaunched = false
                    viewModel.popSecondaryRoute()
                }
                viewModel.openSecondaryRoute("subscription_page")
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
                    viewModel.showSnackbar(context.getString(R.string.msg_unable_media_consent))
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
                launchUnifiedShare(listOf(img.toFileItem()))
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
                    viewModel.showSnackbar(context.getString(R.string.msg_unable_share_external))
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

    }
    }
}

@Composable
internal fun AppLockGateOverlay(
    fingerprintEnabled: Boolean,
    faceEnabled: Boolean,
    accentColor: Color,
    authError: String? = null,
    onBiometricUnlock: () -> Unit,
    credentialFallbackEnabled: Boolean = false,
    authMethod: AppLockAuthMethod = AppLockAuthMethod.PIN,
    onVerifyCredential: ((String) -> Boolean)? = null,
    onCredentialUnlockSuccess: (() -> Unit)? = null,
    remainingCooldownMsProvider: () -> Long = { 0L }
) {
    val context = LocalContext.current
    var bioCapabilities by remember(context) { mutableStateOf(BiometricAuthHelper.getHardwareCapabilities(context)) }
    val canUseFingerprint = fingerprintEnabled && bioCapabilities.canUseFingerprint
    val canUseFace = faceEnabled && bioCapabilities.canUseFace
    var secretInput by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }
    val displayError = localError ?: authError

    LaunchedEffect(Unit) {
        if (bioCapabilities.canUseAnyBiometric && (canUseFingerprint || canUseFace)) {
            onBiometricUnlock()
        }
    }

    BackHandler(enabled = true) {
        // Strictly block back press while App Lock is active
    }

    fun submitCredential() {
        val verifier = onVerifyCredential ?: return
        val cooldownMs = remainingCooldownMsProvider()
        if (cooldownMs > 0L) {
            val seconds = ((cooldownMs + 999L) / 1000L).toInt().coerceAtLeast(1)
            localError = context.getString(R.string.applock_cooldown_error, seconds)
            secretInput = ""
            return
        }
        val candidate = secretInput
        if (candidate.isBlank()) {
            localError = context.getString(R.string.applock_credential_empty_error)
            return
        }
        if (verifier(candidate)) {
            localError = null
            secretInput = ""
            onCredentialUnlockSuccess?.invoke()
        } else {
            val postCooldownMs = remainingCooldownMsProvider()
            localError = if (postCooldownMs > 0L) {
                val seconds = ((postCooldownMs + 999L) / 1000L).toInt().coerceAtLeast(1)
                context.getString(R.string.applock_cooldown_error, seconds)
            } else {
                context.getString(R.string.applock_credential_incorrect_error)
            }
            secretInput = ""
        }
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

            Text(androidx.compose.ui.res.stringResource(R.string.applock_locked_title), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = androidx.compose.ui.res.stringResource(R.string.applock_locked_subtitle),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (!displayError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = displayError,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("app_lock_gate_error")
                )
            }

            if (credentialFallbackEnabled && onVerifyCredential != null) {
                Spacer(modifier = Modifier.height(18.dp))
                OutlinedTextField(
                    value = secretInput,
                    onValueChange = { value ->
                        val filtered = if (authMethod == AppLockAuthMethod.PIN) {
                            value.filter { it.isDigit() }.take(12)
                        } else {
                            value.take(64)
                        }
                        secretInput = filtered
                        localError = null
                    },
                    label = {
                        Text(
                            stringResource(
                                if (authMethod == AppLockAuthMethod.PIN) R.string.applock_pin_label
                                else R.string.applock_password_label
                            )
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (authMethod == AppLockAuthMethod.PIN) {
                            KeyboardType.NumberPassword
                        } else {
                            KeyboardType.Password
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("app_lock_gate_input")
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = { submitCredential() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("app_lock_gate_unlock_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                ) {
                    Text(stringResource(R.string.applock_unlock_button), fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            if (canUseFingerprint) {
                Button(
                    onClick = {
                        bioCapabilities = BiometricAuthHelper.getHardwareCapabilities(context)
                        localError = null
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
                    Text(androidx.compose.ui.res.stringResource(R.string.applock_btn_fingerprint), fontWeight = FontWeight.Bold)
                }
            }

            if (canUseFace) {
                if (canUseFingerprint) {
                    Spacer(modifier = Modifier.height(10.dp))
                }
                Button(
                    onClick = {
                        bioCapabilities = BiometricAuthHelper.getHardwareCapabilities(context)
                        localError = null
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
                    Text(androidx.compose.ui.res.stringResource(R.string.applock_btn_face), fontWeight = FontWeight.Bold)
                }
            }

            if (!canUseFingerprint && !canUseFace && bioCapabilities.canUseAnyBiometric) {
                Button(
                    onClick = {
                        bioCapabilities = BiometricAuthHelper.getHardwareCapabilities(context)
                        localError = null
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
                    Text(androidx.compose.ui.res.stringResource(R.string.applock_btn_biometric), fontWeight = FontWeight.Bold)
                }
            }

            if (!bioCapabilities.canUseAnyBiometric && !credentialFallbackEnabled) {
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
                        Text(androidx.compose.ui.res.stringResource(R.string.applock_btn_enroll), fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
                OutlinedButton(
                    onClick = {
                        bioCapabilities = BiometricAuthHelper.getHardwareCapabilities(context)
                        if (bioCapabilities.canUseAnyBiometric) {
                            localError = null
                            onBiometricUnlock()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("app_lock_gate_retry_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.app_lock_retry_biometric), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

