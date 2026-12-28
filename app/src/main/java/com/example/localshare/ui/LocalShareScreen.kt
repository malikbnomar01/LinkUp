package com.example.localshare.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.example.localshare.model.LocalCompletedFile
import com.example.localshare.model.LocalSelectedFile
import com.example.localshare.model.LocalShareFormatters
import com.example.localshare.model.LocalShareManifest
import com.example.localshare.model.LocalShareStage
import com.example.localshare.model.LocalTransferProgress
import com.example.localshare.model.LocalTransferRole
import com.example.localshare.model.LocalTransferStatus
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.GoldenPrimary
import com.example.ui.theme.LightPrimaryBlue
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme

/**
 * Rebuilt LinkUp Share (strictly local Wi-Fi / Hotspot sharing).
 * Home screen intentionally shows ONLY two main buttons: Send and Receive.
 */
@Composable
fun LocalShareScreen(
    onBack: () -> Unit,
    onFilesChanged: () -> Unit = {},
    onOpenFolder: (String) -> Unit = {},
    initialStagedFilePaths: List<Pair<String, String>> = emptyList(),
    initialStage: LocalShareStage = LocalShareStage.HOME,
    controllerOverride: LocalShareController? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val accent = if (isGolden) GoldenPrimary else if (isDark) DarkElectricBlue else LightPrimaryBlue
    val onAccent = if (isGolden) Color(0xFF111111) else Color.White

    val controller = remember(controllerOverride) {
        controllerOverride ?: LocalShareController(context.applicationContext)
    }

    DisposableEffect(controller, controllerOverride) {
        onDispose {
            if (controllerOverride == null) {
                controller.dispose()
            }
        }
    }

    LaunchedEffect(controller, initialStagedFilePaths, initialStage) {
        if (initialStagedFilePaths.isNotEmpty()) {
            controller.stageFilesFromPaths(initialStagedFilePaths)
        } else if (initialStage == LocalShareStage.SENDER_SELECT) {
            controller.openSendPicker()
        } else if (initialStage == LocalShareStage.RECEIVER_SCAN) {
            controller.openReceiveScanner()
        }
    }

    val stage by controller.stage.collectAsState()
    val selectedFiles by controller.selectedFiles.collectAsState()
    val qrBitmap by controller.qrBitmap.collectAsState()
    val payload by controller.activePayload.collectAsState()
    val incomingManifest by controller.incomingManifest.collectAsState()
    val progress by controller.progress.collectAsState()
    val completedFiles by controller.completedFiles.collectAsState()
    val errorMessage by controller.errorMessage.collectAsState()
    val isBusy by controller.isBusy.collectAsState()
    val retryRole by controller.retryAction.collectAsState()

    val multiFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            controller.addSelectedUris(uris)
        }
    }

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

    ToolPageLayout(
        title = "LinkUp Share",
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
                    onSendClick = {
                        controller.openSendPicker()
                        multiFilePicker.launch(arrayOf("*/*"))
                    },
                    onReceiveClick = {
                        controller.openReceiveScanner()
                    }
                )
            }

            LocalShareStage.SENDER_SELECT -> {
                LocalShareSelectView(
                    files = selectedFiles,
                    accent = accent,
                    onAccent = onAccent,
                    isBusy = isBusy,
                    onAddFiles = { multiFilePicker.launch(arrayOf("*/*")) },
                    onRemoveFile = { controller.removeSelectedFile(it) },
                    onSend = { controller.startSendingWithQr() }
                )
            }

            LocalShareStage.SENDER_QR -> {
                LocalShareQrView(
                    qrBitmap = qrBitmap,
                    fileCount = selectedFiles.size,
                    totalBytes = selectedFiles.sumOf { it.sizeBytes },
                    ipAddress = payload?.ipAddress.orEmpty(),
                    accent = accent,
                    onCancel = { controller.cancelActiveTransfer() }
                )
            }

            LocalShareStage.SENDER_PROGRESS,
            LocalShareStage.RECEIVER_PROGRESS -> {
                LocalShareProgressView(
                    progress = progress,
                    accent = accent,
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
private fun LocalShareSelectView(
    files: List<LocalSelectedFile>,
    accent: Color,
    onAccent: Color,
    isBusy: Boolean,
    onAddFiles: () -> Unit,
    onRemoveFile: (String) -> Unit,
    onSend: () -> Unit
) {
    val totalBytes = files.sumOf { it.sizeBytes }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("local_share_select"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (files.isEmpty()) "No files selected"
                else "${files.size} file${if (files.size == 1) "" else "s"} • ${LocalShareFormatters.formatBytes(totalBytes)}",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            OutlinedButton(
                onClick = onAddFiles,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("local_share_add_files_btn")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add", color = accent, fontWeight = FontWeight.SemiBold)
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(files, key = { it.id }) { file ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.InsertDriveFile,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = file.name,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = LocalShareFormatters.formatBytes(file.sizeBytes),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { onRemoveFile(file.id) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("local_share_remove_${file.name}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Remove ${file.name}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Button(
            onClick = onSend,
            enabled = files.isNotEmpty() && !isBusy,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("local_share_confirm_send_btn")
        ) {
            if (isBusy) {
                CircularProgressIndicator(
                    color = onAccent,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(22.dp)
                )
            } else {
                Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Send", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun LocalShareQrView(
    qrBitmap: android.graphics.Bitmap?,
    fileCount: Int,
    totalBytes: Long,
    ipAddress: String,
    accent: Color,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag("local_share_qr_view"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Text(
            text = "Scan to receive",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Box(
            modifier = Modifier
                .size(260.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White)
                .border(2.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            if (qrBitmap != null) {
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = "LinkUp Share QR code",
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CircularProgressIndicator(color = accent)
            }
        }

        Text(
            text = "$fileCount file${if (fileCount == 1) "" else "s"} • ${LocalShareFormatters.formatBytes(totalBytes)}",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )

        if (ipAddress.isNotBlank()) {
            Text(
                text = ipAddress,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        OutlinedButton(
            onClick = onCancel,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("local_share_qr_cancel_btn")
        ) {
            Text("Cancel", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun LocalShareConfirmView(
    manifest: LocalShareManifest,
    accent: Color,
    onAccent: Color,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("local_share_confirm"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Incoming files",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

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
                Text(
                    text = "Total (${manifest.files.size} file${if (manifest.files.size == 1) "" else "s"})",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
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
                            imageVector = Icons.Default.InsertDriveFile,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = file.name,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.onSurface
                        )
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
    accent: Color,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag("local_share_progress"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Text(
            text = if (progress.role == LocalTransferRole.SENDER) "Sending…" else "Receiving…",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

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
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Transferred", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        LocalShareFormatters.formatBytes(progress.transferredBytes),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Remaining", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        LocalShareFormatters.formatBytes(progress.remainingBytes),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (progress.bytesPerSecond > 0L) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Speed", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "${LocalShareFormatters.formatBytes(progress.bytesPerSecond)}/s",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent
                        )
                    }
                }
            }
        }

        if (progress.status != LocalTransferStatus.COMPLETED) {
            OutlinedButton(
                onClick = onCancel,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("local_share_cancel_transfer_btn")
            ) {
                Text("Cancel", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
            }
        }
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

        val totalBytes = files.sumOf { it.sizeBytes }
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
