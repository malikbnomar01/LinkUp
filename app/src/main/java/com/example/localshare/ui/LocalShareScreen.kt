package com.example.localshare.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.localshare.engine.LocalShareController
import com.example.localshare.engine.LocalShareStorage
import com.example.localshare.model.LocalBrowserCategory
import com.example.localshare.model.LocalCompletedFile
import com.example.localshare.model.LocalNearbyDevice
import com.example.localshare.model.LocalSelectedFile
import com.example.localshare.model.LocalShareFormatters
import com.example.localshare.model.LocalShareManifest
import com.example.localshare.model.LocalShareStage
import com.example.localshare.model.LocalTransferProgress
import com.example.localshare.model.LocalTransferRole
import com.example.localshare.model.LocalTransferStatus
import com.example.sharecore.TransferItemStatus
import com.example.sharecore.ui.InsufficientStorageBanner
import com.example.sharecore.ui.TransferConflictDialog
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.GoldenPrimary
import com.example.ui.theme.LightPrimaryBlue
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme

/**
 * Rebuilt LinkUp Share (strictly local encrypted TLS Wi-Fi / Hotspot sharing).
 * - Home screen intentionally shows ONLY two main buttons: Send and Receive.
 * - Live VIP membership speed badge (Normal: 3 Mbps max / VIP: Unlimited) on outgoing transfers.
 * - Native folder hierarchy sharing (including empty folders), pause/resume, per-file retry,
 *   conflict confirmation, and foreground service background execution.
 */
@Composable
fun LocalShareScreen(
    onBack: () -> Unit,
    onFilesChanged: () -> Unit = {},
    onOpenFolder: (String) -> Unit = {},
    initialStagedFilePaths: List<Pair<String, String>> = emptyList(),
    initialStagedFileItems: List<com.example.data.model.FileItem> = emptyList(),
    initialStage: LocalShareStage = LocalShareStage.HOME,
    isVipProvider: () -> Boolean = { false },
    controllerOverride: LocalShareController? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val accent = if (isGolden) GoldenPrimary else if (isDark) DarkElectricBlue else LightPrimaryBlue
    val onAccent = if (isGolden) Color(0xFF111111) else Color.White

    val controller = remember(controllerOverride) {
        controllerOverride ?: LocalShareController(
            context = context.applicationContext,
            isVipProvider = isVipProvider
        )
    }

    DisposableEffect(controller, controllerOverride) {
        onDispose {
            if (controllerOverride == null) {
                controller.dispose()
            }
        }
    }

    LaunchedEffect(controller, initialStagedFilePaths, initialStagedFileItems, initialStage) {
        if (initialStagedFileItems.isNotEmpty()) {
            controller.stageSharedFiles(initialStagedFileItems)
        } else if (initialStagedFilePaths.isNotEmpty()) {
            controller.stageFilesFromPaths(initialStagedFilePaths)
        } else if (initialStage == LocalShareStage.SENDER_SELECT) {
            controller.openSendPicker()
        } else if (initialStage == LocalShareStage.RECEIVER_SCAN) {
            controller.openReceiveScanner()
        }
    }

    val stage by controller.stage.collectAsState()
    val browserCategory by controller.browserCategory.collectAsState()
    val browserItems by controller.browserItems.collectAsState()
    val browserQuery by controller.browserQuery.collectAsState()
    val browserSort by controller.browserSort.collectAsState()
    val currentFolderPath by controller.currentFolderPath.collectAsState()
    val isBrowserLoading by controller.isBrowserLoading.collectAsState()
    val isBrowserRefreshing by controller.isBrowserRefreshing.collectAsState()
    val browserError by controller.browserError.collectAsState()
    val browserNotice by controller.browserNotice.collectAsState()
    val selectedFiles by controller.selectedFiles.collectAsState()
    val nearbyDevices by controller.nearbyDevices.collectAsState()
    val connectingDeviceName by controller.connectingDeviceName.collectAsState()
    val qrBitmap by controller.qrBitmap.collectAsState()
    val payload by controller.activePayload.collectAsState()
    val incomingManifest by controller.incomingManifest.collectAsState()
    val pendingConflicts by controller.pendingConflicts.collectAsState()
    val availableStorageBytes by controller.availableStorageBytes.collectAsState()
    val preparationState by controller.preparationState.collectAsState()
    val progress by controller.progress.collectAsState()
    val completedFiles by controller.completedFiles.collectAsState()
    val errorMessage by controller.errorMessage.collectAsState()
    val isBusy by controller.isBusy.collectAsState()
    val isPaused by controller.isPaused.collectAsState()
    val retryRole by controller.retryAction.collectAsState()

    LaunchedEffect(stage) {
        if (stage == LocalShareStage.COMPLETED && progress.role == LocalTransferRole.RECEIVER) {
            onFilesChanged()
        }
    }

    BackHandler {
        if (!controller.navigateBack()) {
            onBack()
        }
    }

    if (pendingConflicts.isNotEmpty()) {
        TransferConflictDialog(
            conflicts = pendingConflicts,
            accent = accent,
            onAccent = onAccent,
            onResolve = { resolution -> controller.resolveConflictsAndAccept(resolution) }
        )
    }

    ToolPageLayout(
        title = when (stage) {
            LocalShareStage.SENDER_SELECT -> "Select Files"
            LocalShareStage.SENDER_PREPARE -> "Prepare Transfer"
            LocalShareStage.SENDER_QR -> "Connect Device"
            else -> "LinkUp Share"
        },
        subtitle = null,
        icon = Icons.Default.Share,
        iconBg = if (isGolden) GoldenPrimary else Color(0xFF2563EB),
        onBack = {
            if (!controller.navigateBack()) {
                onBack()
            }
        },
        modifier = modifier
    ) {
        when (stage) {
            LocalShareStage.HOME -> {
                LocalShareHomeView(
                    accent = accent,
                    onAccent = onAccent,
                    onSendClick = { controller.openSendPicker() },
                    onReceiveClick = { controller.openReceiveScanner() }
                )
            }

            LocalShareStage.SENDER_SELECT -> {
                LocalShareFileBrowserScreen(
                    category = browserCategory,
                    items = browserItems,
                    selectedFiles = selectedFiles,
                    searchQuery = browserQuery,
                    sortOrder = browserSort,
                    currentFolderPath = currentFolderPath,
                    isLoading = isBrowserLoading,
                    accent = accent,
                    onAccent = onAccent,
                    onSelectCategory = { controller.selectBrowserCategory(it) },
                    onSearchChange = { controller.updateBrowserQuery(it) },
                    onSortChange = { controller.updateBrowserSort(it) },
                    onOpenFolder = { controller.openBrowserFolder(it) },
                    onNavigateFolderUp = { controller.navigateBrowserFolderUp() },
                    onToggleItem = { controller.toggleBrowserItem(it) },
                    onRemoveSelected = { controller.removeSelectedFile(it) },
                    onClearSelection = { controller.clearSelectedFiles() },
                    onRefreshBrowser = { controller.refreshBrowser() },
                    onContinue = { controller.prepareTransfer() },
                    categories = LocalBrowserCategory.SHARE_SELECTION_TABS,
                    errorMessage = browserError,
                    isRefreshing = isBrowserRefreshing,
                    noticeMessage = browserNotice,
                    onConsumeNotice = { controller.consumeBrowserNotice() },
                    onSafDocumentsPicked = { uris -> controller.addSafDocumentUris(uris) },
                    onSafFolderPicked = { treeUri -> controller.addSafFolderUri(treeUri) },
                    onPermissionsChanged = { controller.refreshBrowser(invalidateAll = true) },
                    continueLabel = "Send",
                    viewModePageKey = com.example.ui.components.BrowseViewModePage.LINKUP_SHARE
                )
            }

            LocalShareStage.SENDER_PREPARE -> {
                LocalSharePrepareView(
                    prep = preparationState,
                    accent = accent,
                    onAccent = onAccent,
                    onStart = { controller.startSendingWithQr() },
                    onCancel = { controller.navigateBack() }
                )
            }

            LocalShareStage.SENDER_QR -> {
                LocalShareConnectView(
                    qrBitmap = qrBitmap,
                    selectedFiles = selectedFiles,
                    nearbyDevices = nearbyDevices,
                    connectingStatus = connectingDeviceName,
                    errorText = errorMessage,
                    ipAddress = payload?.ipAddress.orEmpty(),
                    isVipUnlimited = controller.isVipUnlimitedNow,
                    isBusy = isBusy,
                    accent = accent,
                    onSelectNearbyDevice = { controller.sendOfferToNearbyDevice(it) },
                    onBackToSelection = { controller.navigateBack() },
                    onCancel = { controller.cancelActiveTransfer() }
                )
            }

            LocalShareStage.SENDER_PROGRESS,
            LocalShareStage.RECEIVER_PROGRESS -> {
                LocalShareProgressView(
                    progress = progress,
                    isPaused = isPaused,
                    accent = accent,
                    onPause = { controller.pauseTransfer() },
                    onResume = { controller.resumeTransfer() },
                    onRetryFile = { fileId -> controller.retryFailedFile(fileId) },
                    onCancel = { controller.cancelActiveTransfer() }
                )
            }

            LocalShareStage.RECEIVER_SCAN -> {
                LocalShareQrScanner(
                    accentColor = accent,
                    allowLoopback = false,
                    onQrScanned = { raw -> controller.onQrScanned(raw) },
                    onClose = { controller.resetToHome() }
                )
            }

            LocalShareStage.RECEIVER_CONFIRM -> {
                val manifest = incomingManifest
                if (manifest != null) {
                    LocalShareConfirmView(
                        manifest = manifest,
                        availableStorageBytes = availableStorageBytes,
                        accent = accent,
                        onAccent = onAccent,
                        onAccept = { controller.acceptIncoming() },
                        onDecline = { controller.declineIncoming() }
                    )
                }
            }

            LocalShareStage.COMPLETED -> {
                LocalShareCompletedView(
                    files = completedFiles,
                    isReceiver = progress.role == LocalTransferRole.RECEIVER,
                    accent = accent,
                    onAccent = onAccent,
                    onOpenReceivedFolder = {
                        val dir = LocalShareStorage.resolveReceivedDir(context)
                        onOpenFolder(dir.absolutePath)
                    },
                    onDone = { controller.resetToHome() }
                )
            }

            LocalShareStage.ERROR -> {
                LocalShareErrorView(
                    message = errorMessage.ifBlank { "Transfer failed." },
                    accent = accent,
                    onAccent = onAccent,
                    canRetry = retryRole != null,
                    onRetry = { controller.retry() },
                    onDone = { controller.resetToHome() }
                )
            }
        }
    }
}

@Composable
private fun LocalShareHomeView(
    accent: Color,
    onAccent: Color,
    onSendClick: () -> Unit,
    onReceiveClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .testTag("local_share_home"),
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Button(
            onClick = onSendClick,
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accent,
                contentColor = onAccent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .testTag("local_share_send_btn")
        ) {
            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Text("Send", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        OutlinedButton(
            onClick = onReceiveClick,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .testTag("local_share_receive_btn")
        ) {
            Icon(
                Icons.Default.Download,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text("Receive", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = accent)
        }
    }
}

@Composable
private fun LocalShareConnectView(
    qrBitmap: android.graphics.Bitmap?,
    selectedFiles: List<LocalSelectedFile>,
    nearbyDevices: List<LocalNearbyDevice>,
    connectingStatus: String?,
    errorText: String,
    ipAddress: String,
    isVipUnlimited: Boolean,
    isBusy: Boolean,
    accent: Color,
    onSelectNearbyDevice: (LocalNearbyDevice) -> Unit,
    onBackToSelection: () -> Unit,
    onCancel: () -> Unit
) {
    val totalBytes = selectedFiles.fold(0L) { acc, f -> acc + f.sizeBytes }
    val folderCount = selectedFiles.count { it.isFolder }
    val fileCount = selectedFiles.count { !it.isFolder }
    val readyText = when {
        folderCount > 0 && fileCount > 0 -> "$folderCount folder(s), $fileCount file(s) ready"
        folderCount > 0 -> "$folderCount folder(s) ready"
        else -> "${selectedFiles.size} file${if (selectedFiles.size == 1) "" else "s"} ready"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag("local_share_qr_view"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = readyText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (ipAddress.isNotBlank()) {
                        Text(
                            text = "Encrypted • $ipAddress",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = LocalShareFormatters.formatBytes(totalBytes),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            }
        }

        // Live VIP speed tier indicator (actual throttle enforced on server stream)
        SpeedTierBadge(isVipUnlimited = isVipUnlimited, accent = accent)

        Text(
            text = "Scan to receive",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Box(
            modifier = Modifier
                .size(232.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White)
                .border(2.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            if (qrBitmap != null && !isBusy) {
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = "LinkUp Share QR code",
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CircularProgressIndicator(color = accent)
            }
        }

        if (!connectingStatus.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accent.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(color = accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Text(
                        text = connectingStatus,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        if (errorText.isNotBlank()) {
            Text(
                text = errorText,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
                .testTag("local_share_nearby_section")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Devices, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Nearby devices on Wi-Fi",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (nearbyDevices.isEmpty()) {
                        CircularProgressIndicator(color = accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    }
                }

                if (nearbyDevices.isEmpty()) {
                    Text(
                        text = "Open Receive on the other phone to appear here",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    nearbyDevices.forEach { device ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent.copy(alpha = 0.1f))
                                .clickable { onSelectNearbyDevice(device) }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("local_share_device_${device.deviceName}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = device.deviceName,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = device.ipAddress,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "Send",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = accent
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onBackToSelection,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("local_share_back_to_files_btn")
            ) {
                Text("Edit Files", fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = onCancel,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("local_share_qr_cancel_btn")
            ) {
                Text("Cancel", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun SpeedTierBadge(isVipUnlimited: Boolean, accent: Color) {
    val bgColor = if (isVipUnlimited) GoldenPrimary.copy(alpha = 0.16f) else accent.copy(alpha = 0.10f)
    val contentColor = if (isVipUnlimited) GoldenPrimary else accent
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        modifier = Modifier.testTag("local_share_speed_badge")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (isVipUnlimited) Icons.Default.WorkspacePremium else Icons.Default.Speed,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = if (isVipUnlimited) "VIP Speed: Unlimited" else "Standard Speed: Max 3 Mbps",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = contentColor
            )
        }
    }
}

@Composable
private fun LocalShareConfirmView(
    manifest: LocalShareManifest,
    availableStorageBytes: Long,
    accent: Color,
    onAccent: Color,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    val hasInsufficientSpace = availableStorageBytes in 0L until manifest.totalBytes
    val folderNames = manifest.folderNames

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("local_share_confirm"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "From ${manifest.senderName}",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        if (hasInsufficientSpace) {
            InsufficientStorageBanner(
                requiredBytes = manifest.totalBytes,
                availableBytes = availableStorageBytes
            )
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Total (${manifest.files.size} file${if (manifest.files.size == 1) "" else "s"})",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (folderNames.isNotEmpty() || manifest.emptyFolders.isNotEmpty()) {
                        Text(
                            text = "${folderNames.size} folder(s) • structure preserved",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = LocalShareFormatters.formatBytes(manifest.totalBytes),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(manifest.files, key = { it.id }) { file ->
                val hasParent = file.effectiveRelativePath.contains('/')
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (hasParent) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = file.name,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (hasParent) {
                                Text(
                                    text = file.effectiveRelativePath,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = LocalShareFormatters.formatBytes(file.sizeBytes),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onDecline,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("local_share_decline_btn")
            ) {
                Text("Decline", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
            }
            Button(
                onClick = onAccept,
                enabled = !hasInsufficientSpace,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("local_share_accept_btn")
            ) {
                Text("Accept", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun LocalShareProgressView(
    progress: LocalTransferProgress,
    isPaused: Boolean,
    accent: Color,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetryFile: (String) -> Unit,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
            .testTag("local_share_progress"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = when {
                isPaused || progress.status == LocalTransferStatus.PAUSED -> "Paused"
                progress.role == LocalTransferRole.SENDER -> "Sending…"
                else -> "Receiving…"
            },
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        if (progress.role == LocalTransferRole.SENDER) {
            SpeedTierBadge(isVipUnlimited = progress.isVipUnlimited, accent = accent)
        }

        Text(
            text = "${progress.percent}%",
            fontSize = 36.sp,
            fontWeight = FontWeight.ExtraBold,
            color = accent
        )

        LinearProgressIndicator(
            progress = { progress.fraction },
            color = accent,
            trackColor = accent.copy(alpha = 0.2f),
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(6.dp))
        )

        if (progress.currentFileName.isNotBlank()) {
            Text(
                text = progress.currentFileName,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProgressMetricRow(
                    "Transferred",
                    "${LocalShareFormatters.formatBytes(progress.transferredBytes)} / ${LocalShareFormatters.formatBytes(progress.totalBytes)}"
                )
                ProgressMetricRow("Remaining", LocalShareFormatters.formatBytes(progress.remainingBytes))
                ProgressMetricRow(
                    "Items",
                    "${progress.completedCount} done • ${progress.pendingCount} left" +
                        if (progress.failedCount > 0) " • ${progress.failedCount} failed" else ""
                )
                if (progress.bytesPerSecond > 0L) {
                    ProgressMetricRow(
                        "Speed",
                        LocalShareFormatters.formatSpeed(progress.bytesPerSecond),
                        valueColor = accent
                    )
                }
                if (progress.etaSeconds != null && progress.status == LocalTransferStatus.TRANSFERRING) {
                    ProgressMetricRow("ETA", LocalShareFormatters.formatEta(progress.etaSeconds))
                }
            }
        }

        // Folder-level progress breakdown when sharing nested directories
        if (progress.folderProgress.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Folders",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    progress.folderProgress.forEach { fp ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = fp.folderName,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${fp.completedFiles}/${fp.totalFiles}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            LinearProgressIndicator(
                                progress = { fp.fraction },
                                color = accent,
                                trackColor = accent.copy(alpha = 0.16f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        }
                    }
                }
            }
        }

        // Show failed files with individual retry buttons
        val failedItems = progress.files.filter { it.status == TransferItemStatus.FAILED }
        if (failedItems.isNotEmpty() && progress.role == LocalTransferRole.RECEIVER) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Failed items", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                    failedItems.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.name,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = { onRetryFile(item.fileId) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Retry", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        if (progress.status != LocalTransferStatus.COMPLETED) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = if (isPaused || progress.status == LocalTransferStatus.PAUSED) onResume else onPause,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("local_share_pause_resume_btn")
                ) {
                    Icon(
                        imageVector = if (isPaused || progress.status == LocalTransferStatus.PAUSED) {
                            Icons.Default.PlayArrow
                        } else {
                            Icons.Default.Pause
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isPaused || progress.status == LocalTransferStatus.PAUSED) "Resume" else "Pause",
                        fontWeight = FontWeight.SemiBold,
                        color = accent
                    )
                }
                OutlinedButton(
                    onClick = onCancel,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("local_share_cancel_transfer_btn")
                ) {
                    Text("Cancel", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun ProgressMetricRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = valueColor)
    }
}

@Composable
private fun LocalShareCompletedView(
    files: List<LocalCompletedFile>,
    isReceiver: Boolean,
    accent: Color,
    onAccent: Color,
    onOpenReceivedFolder: () -> Unit,
    onDone: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag("local_share_completed"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = "Transfer complete",
            tint = Color(0xFF10B981),
            modifier = Modifier.size(64.dp)
        )

        Text(
            text = if (isReceiver) "Files received" else "Files sent",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        val totalBytes = files.fold(0L) { acc, f -> acc + f.sizeBytes }
        Text(
            text = "${files.size} file${if (files.size == 1) "" else "s"} • ${LocalShareFormatters.formatBytes(totalBytes)}",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (isReceiver) {
            Text(
                text = "Saved to Linkup/received",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onOpenReceivedFolder,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("local_share_open_folder_btn")
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Open Folder", color = accent, fontWeight = FontWeight.SemiBold)
            }
        }

        Button(
            onClick = onDone,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("local_share_done_btn")
        ) {
            Text("Done", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun LocalShareErrorView(
    message: String,
    accent: Color,
    onAccent: Color,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onDone: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag("local_share_error"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Icon(
            imageVector = Icons.Default.ErrorOutline,
            contentDescription = "Transfer error",
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(56.dp)
        )

        Text(
            text = message,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )

        if (canRetry) {
            Button(
                onClick = onRetry,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("local_share_retry_btn")
            ) {
                Text("Retry", fontWeight = FontWeight.Bold)
            }
        }

        OutlinedButton(
            onClick = onDone,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("local_share_error_done_btn")
        ) {
            Text("Close", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun LocalSharePrepareView(
    prep: com.example.localshare.model.LocalTransferPreparation?,
    accent: Color,
    onAccent: Color,
    onStart: () -> Unit,
    onCancel: () -> Unit
) {
    val state = prep ?: com.example.localshare.model.LocalTransferPreparation(isChecking = true)
    val hasError = state.validationError.isNotBlank()
    val canStart = !state.isChecking && !hasError && state.isNetworkReady && (state.fileCount > 0 || state.emptyFolders.isNotEmpty())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
            .testTag("local_share_prepare_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (state.isChecking) {
                        CircularProgressIndicator(
                            color = accent,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (hasError) Icons.Default.ErrorOutline else Icons.Default.Send,
                            contentDescription = null,
                            tint = if (hasError) MaterialTheme.colorScheme.error else accent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Text(
                        text = if (state.isChecking) "Validating selected files…" else if (hasError) "Cannot start transfer" else "Ready to transfer",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                ProgressMetricRow(
                    "Files",
                    if (state.folderCount > 0) "${state.fileCount} file(s) • ${state.folderCount} folder(s)"
                    else "${state.fileCount} file(s)"
                )
                ProgressMetricRow(
                    "Total Size",
                    LocalShareFormatters.formatBytes(state.totalBytes),
                    valueColor = accent
                )
                if (state.availableLocalBytes >= 0L) {
                    ProgressMetricRow(
                        "Device Storage Free",
                        LocalShareFormatters.formatBytes(state.availableLocalBytes)
                    )
                }
                ProgressMetricRow(
                    "Connection",
                    state.networkLabel,
                    valueColor = if (state.isNetworkReady) Color(0xFF10B981) else MaterialTheme.colorScheme.error
                )
                ProgressMetricRow(
                    "Transfer Speed",
                    if (state.isVipUnlimited) "VIP Unlimited" else "Free (max 3 Mbps)",
                    valueColor = if (state.isVipUnlimited) GoldenPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!state.isChecking && state.estimatedDurationSec != null) {
                    ProgressMetricRow(
                        "Estimated Time",
                        LocalShareFormatters.formatEta(state.estimatedDurationSec)
                    )
                }
            }
        }

        if (hasError) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("local_share_prepare_error")
            ) {
                Text(
                    text = state.validationError,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Button(
            onClick = onStart,
            enabled = canStart,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("local_share_prepare_start_btn")
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Start Transfer", fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }

        OutlinedButton(
            onClick = onCancel,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("local_share_prepare_cancel_btn")
        ) {
            Text("Cancel", fontWeight = FontWeight.SemiBold)
        }
    }
}

