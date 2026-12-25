package com.example.ui.screens.share

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.model.FileItem
import com.example.share.LinkUpShareManager
import com.example.share.ShareScreenDestination
import com.example.share.model.TransferMode
import com.example.ui.components.FileConflictDialog
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue

@Composable
fun LinkUpSharePage(
    allAvailableFiles: List<FileItem>,
    onBackToTools: () -> Unit,
    onRequestStoragePermission: () -> Unit = {},
    onFilesChanged: () -> Unit = {},
    onOpenFolder: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    onDestinationChanged: (ShareScreenDestination) -> Unit = {},
    initialStagedFiles: List<FileItem> = emptyList(),
    initialMode: TransferMode = TransferMode.NEARBY_WIFI,
    stagedRequestKey: Long = 0L,
    startInRemoteConfig: Boolean = false,
    initialDestination: ShareScreenDestination? = null
) {
    val context = LocalContext.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    val shareManager = remember(initialDestination) {
        LinkUpShareManager(context).also { mgr ->
            if (initialStagedFiles.isEmpty() && !startInRemoteConfig) {
                when (initialDestination) {
                    ShareScreenDestination.FILE_SELECTION -> mgr.openNearbySendHome()
                    ShareScreenDestination.NEARBY_RECEIVE -> mgr.openNearbyReceiveHome()
                    else -> Unit
                }
            }
        }
    }
    val currentScreen by shareManager.currentScreen.collectAsState()
    val pendingConflict by shareManager.pendingFileConflict.collectAsState()

    val activeMode by shareManager.activeMode.collectAsState()
    val pendingDeepLink by com.example.share.engine.RemoteShareDeepLinkBridge.pendingLink.collectAsState()

    LaunchedEffect(shareManager, stagedRequestKey, initialMode, startInRemoteConfig, initialDestination) {
        if (initialStagedFiles.isNotEmpty()) {
            shareManager.stageInitialShare(initialStagedFiles, initialMode)
        } else if (startInRemoteConfig && pendingDeepLink == null) {
            shareManager.openRemoteShareHome()
        }
    }

    LaunchedEffect(pendingDeepLink) {
        if (!pendingDeepLink.isNullOrBlank()) {
            shareManager.startRemoteReceiveFlow()
        }
    }

    LaunchedEffect(currentScreen) {
        onDestinationChanged(currentScreen)
    }

    DisposableEffect(shareManager) {
        onDispose {
            shareManager.cleanup()
        }
    }

    // Intercept hardware and gesture back button
    BackHandler {
        if (!shareManager.navigateBack()) {
            onBackToTools()
        }
    }

    val isRemoteFlowScreen = currentScreen == ShareScreenDestination.REMOTE_SHARE_CONFIG ||
        currentScreen == ShareScreenDestination.REMOTE_SHARE_RECEIVE ||
        (currentScreen == ShareScreenDestination.FILE_SELECTION && activeMode == TransferMode.REMOTE_SECURE)

    val pageTitle = when {
        isRemoteFlowScreen -> "Remote Share"
        currentScreen == ShareScreenDestination.SHARE_HOME -> "Share"
        currentScreen == ShareScreenDestination.FILE_SELECTION -> "Select Files"
        currentScreen == ShareScreenDestination.NEARBY_DISCOVERY -> "Choose Device"
        currentScreen == ShareScreenDestination.NEARBY_RECEIVE -> "Receive"
        currentScreen == ShareScreenDestination.TRANSFER_PROGRESS -> "Transferring"
        currentScreen == ShareScreenDestination.TRANSFER_RESULTS -> "Results"
        currentScreen == ShareScreenDestination.TRANSFER_HISTORY -> "History"
        currentScreen == ShareScreenDestination.SHARE_SETTINGS -> "Settings"
        else -> "Remote Share"
    }

    val pageSubtitle = if (isRemoteFlowScreen) {
        null
    } else {
        when (currentScreen) {
            ShareScreenDestination.SHARE_HOME -> "Send or receive files offline"
            ShareScreenDestination.FILE_SELECTION -> "Filter and select files to send"
            ShareScreenDestination.NEARBY_DISCOVERY -> "Scan QR code or select nearby device"
            ShareScreenDestination.NEARBY_RECEIVE -> "Show QR code or wait on local Wi-Fi"
            ShareScreenDestination.TRANSFER_PROGRESS -> "Transfer in progress"
            ShareScreenDestination.TRANSFER_RESULTS -> "Transfer summary"
            ShareScreenDestination.TRANSFER_HISTORY -> "Recent activity"
            ShareScreenDestination.SHARE_SETTINGS -> "Preferences"
            else -> null
        }
    }

    ToolPageLayout(
        title = pageTitle,
        subtitle = pageSubtitle,
        icon = Icons.Default.Share,
        iconBg = Color(0xFF2563EB),
        onBack = {
            if (!shareManager.navigateBack()) {
                onBackToTools()
            }
        },
        actions = {
            if (!isRemoteFlowScreen) {
                if (currentScreen != ShareScreenDestination.SHARE_SETTINGS) {
                    IconButton(
                        onClick = { shareManager.navigateTo(ShareScreenDestination.SHARE_SETTINGS) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Share Settings",
                            tint = primaryAccent
                        )
                    }
                }
                if (currentScreen != ShareScreenDestination.TRANSFER_HISTORY) {
                    IconButton(
                        onClick = { shareManager.navigateTo(ShareScreenDestination.TRANSFER_HISTORY) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = "Transfer History",
                            tint = primaryAccent
                        )
                    }
                }
            }
        },
        modifier = modifier
    ) {
        AnimatedContent(
            targetState = currentScreen,
            transitionSpec = {
                (slideInHorizontally(
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                    initialOffsetX = { fullWidth -> (fullWidth * 0.25f).toInt() }
                ) + fadeIn(animationSpec = tween(220))) togetherWith
                    (slideOutHorizontally(
                        animationSpec = tween(180),
                        targetOffsetX = { fullWidth -> (-fullWidth * 0.25f).toInt() }
                    ) + fadeOut(animationSpec = tween(180)))
            },
            label = "ScreenTransition"
        ) { targetScreen ->
            when (targetScreen) {
                ShareScreenDestination.SHARE_HOME -> {
                    ShareHomeScreen(
                        shareManager = shareManager,
                        onRequestStoragePermission = onRequestStoragePermission,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                ShareScreenDestination.FILE_SELECTION -> {
                    ShareFileSelectionScreen(
                        shareManager = shareManager,
                        availableLocalFiles = allAvailableFiles,
                        onRequestStoragePermission = onRequestStoragePermission,
                        modifier = Modifier.padding(horizontal = if (isRemoteFlowScreen) 0.dp else 16.dp, vertical = 8.dp),
                        externalSearchQuery = externalSearchQuery,
                        externalTypeFilter = externalTypeFilter,
                        onClearExternalSearch = onClearExternalSearch,
                        isRemoteMode = activeMode == TransferMode.REMOTE_SECURE
                    )
                }
                ShareScreenDestination.NEARBY_DISCOVERY -> {
                    NearbyDiscoveryScreen(
                        shareManager = shareManager,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                ShareScreenDestination.NEARBY_RECEIVE -> {
                    NearbyReceiveScreen(
                        shareManager = shareManager,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                ShareScreenDestination.TRANSFER_PROGRESS -> {
                    TransferProgressScreen(
                        shareManager = shareManager,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                ShareScreenDestination.TRANSFER_RESULTS -> {
                    TransferResultsScreen(
                        shareManager = shareManager,
                        onFilesChanged = onFilesChanged,
                        onOpenFolder = onOpenFolder,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                ShareScreenDestination.TRANSFER_HISTORY -> {
                    TransferHistoryScreen(
                        shareManager = shareManager,
                        onOpenFolder = onOpenFolder,
                        modifier = Modifier.fillMaxSize(),
                        externalSearchQuery = externalSearchQuery,
                        onClearExternalSearch = onClearExternalSearch
                    )
                }
                ShareScreenDestination.REMOTE_SHARE_CONFIG -> {
                    RemoteShareConfigScreen(
                        shareManager = shareManager,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                ShareScreenDestination.REMOTE_SHARE_RECEIVE -> {
                    RemoteShareReceiveScreen(
                        shareManager = shareManager,
                        onFilesChanged = onFilesChanged,
                        onOpenFolder = onOpenFolder,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                ShareScreenDestination.SHARE_SETTINGS -> {
                    ShareSettingsScreen(
                        shareManager = shareManager,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    // Host incoming file-name conflict prompt at top level so it stays visible across screen transitions
    pendingConflict?.let { conflict ->
        FileConflictDialog(
            fileName = conflict.fileName,
            targetFolderDisplay = conflict.targetFolderDisplay,
            existingFileSizeBytes = conflict.existingFileSizeBytes,
            showApplyToAll = conflict.remainingDuplicateHint,
            onResolve = { action, applyToRemaining ->
                shareManager.resolveIncomingFileConflict(action, applyToRemaining)
            }
        )
    }
}
