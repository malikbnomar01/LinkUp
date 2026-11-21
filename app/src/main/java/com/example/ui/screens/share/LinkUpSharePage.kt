package com.example.ui.screens.share

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.filled.Settings
import com.example.ui.screens.share.ShareSettingsScreen

@Composable
fun LinkUpSharePage(
    allAvailableFiles: List<FileItem>,
    onBackToTools: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    val shareManager = remember { LinkUpShareManager(context) }
    val currentScreen by shareManager.currentScreen.collectAsState()

    DisposableEffect(Unit) {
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

    val pageTitle = when (currentScreen) {
        ShareScreenDestination.SHARE_HOME -> "Share"
        ShareScreenDestination.FILE_SELECTION -> "Select Files"
        ShareScreenDestination.NEARBY_DISCOVERY -> "Find Devices"
        ShareScreenDestination.NEARBY_RECEIVE -> "Receive"
        ShareScreenDestination.TRANSFER_PROGRESS -> "Transferring"
        ShareScreenDestination.TRANSFER_RESULTS -> "Results"
        ShareScreenDestination.TRANSFER_HISTORY -> "History"
        ShareScreenDestination.REMOTE_SHARE_CONFIG -> "Remote Link"
        ShareScreenDestination.SHARE_SETTINGS -> "Settings"
    }

    val pageSubtitle = when (currentScreen) {
        ShareScreenDestination.SHARE_HOME -> "Nearby & remote transfer"
        ShareScreenDestination.FILE_SELECTION -> "Choose files to share"
        ShareScreenDestination.NEARBY_DISCOVERY -> "Select a device"
        ShareScreenDestination.NEARBY_RECEIVE -> "Waiting for sender"
        ShareScreenDestination.TRANSFER_PROGRESS -> "Sending files"
        ShareScreenDestination.TRANSFER_RESULTS -> "Transfer complete"
        ShareScreenDestination.TRANSFER_HISTORY -> "Recent activity"
        ShareScreenDestination.REMOTE_SHARE_CONFIG -> "Set link options"
        ShareScreenDestination.SHARE_SETTINGS -> "Preferences"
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
            if (currentScreen != ShareScreenDestination.SHARE_SETTINGS) {
                IconButton(onClick = { shareManager.navigateTo(ShareScreenDestination.SHARE_SETTINGS) }) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = primaryAccent
                    )
                }
            }
            if (currentScreen != ShareScreenDestination.TRANSFER_HISTORY) {
                IconButton(onClick = { shareManager.navigateTo(ShareScreenDestination.TRANSFER_HISTORY) }) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = "History",
                        tint = primaryAccent
                    )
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
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                ShareScreenDestination.FILE_SELECTION -> {
                    ShareFileSelectionScreen(
                        shareManager = shareManager,
                        availableLocalFiles = allAvailableFiles,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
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
                        modifier = Modifier.fillMaxSize()
                    )
                }
                ShareScreenDestination.TRANSFER_HISTORY -> {
                    TransferHistoryScreen(
                        shareManager = shareManager,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                ShareScreenDestination.REMOTE_SHARE_CONFIG -> {
                    RemoteShareConfigScreen(
                        shareManager = shareManager,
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
}
