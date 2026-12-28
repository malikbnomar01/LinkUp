package com.example.remoteshare.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.remoteshare.engine.RemoteShareController
import com.example.remoteshare.engine.RemoteShareIncomingLinkBridge
import com.example.remoteshare.engine.RemoteShareStorage
import com.example.remoteshare.model.RemoteCompletedFile
import com.example.remoteshare.model.RemoteFormatters
import com.example.remoteshare.model.RemoteGeneratedLink
import com.example.remoteshare.model.RemoteSelectedFile
import com.example.remoteshare.model.RemoteShareInfo
import com.example.remoteshare.model.RemoteShareStage
import com.example.remoteshare.model.RemoteTransferKind
import com.example.remoteshare.model.RemoteTransferProgress
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.GoldenPrimary
import com.example.ui.theme.LightPrimaryBlue
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme
import kotlinx.coroutines.delay

/**
 * Rebuilt Remote Share (strictly internet-based HTTPS file sharing).
 * Completely independent from LinkUp Share (`com.example.localshare.*`) and legacy code.
 * Home screen intentionally shows ONLY two main buttons: Send and Receive.
 */
@Composable
fun RemoteShareScreen(
    onBack: () -> Unit,
    onFilesChanged: () -> Unit = {},
    onOpenFolder: (String) -> Unit = {},
    initialStagedFilePaths: List<Pair<String, String>> = emptyList(),
    initialStage: RemoteShareStage = RemoteShareStage.HOME,
    controllerOverride: RemoteShareController? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val accent = if (isGolden) GoldenPrimary else if (isDark) DarkElectricBlue else LightPrimaryBlue
    val onAccent = if (isGolden) Color(0xFF111111) else Color.White

    val controller = remember(controllerOverride) {
        controllerOverride ?: RemoteShareController(context.applicationContext)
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
        } else if (initialStage == RemoteShareStage.SENDER_SELECT) {
            controller.openSendPicker()
        } else if (initialStage == RemoteShareStage.RECEIVER_INPUT) {
            controller.openReceiveInput()
        }
    }

    val pendingIncomingLink by RemoteShareIncomingLinkBridge.pendingLink.collectAsState()
    LaunchedEffect(pendingIncomingLink, controller) {
        val incoming = RemoteShareIncomingLinkBridge.consume()
        if (!incoming.isNullOrBlank()) {
            controller.openReceiveInput(prefillLink = incoming)
            controller.lookupLink(incoming)
        }
    }

    val stage by controller.stage.collectAsState()
    val selectedFiles by controller.selectedFiles.collectAsState()
    val linkInput by controller.linkInput.collectAsState()
    val generatedLink by controller.generatedLink.collectAsState()
    val incomingInfo by controller.incomingInfo.collectAsState()
    val progress by controller.progress.collectAsState()
    val completedFiles by controller.completedFiles.collectAsState()
    val errorMessage by controller.errorMessage.collectAsState()
    val retryKind by controller.retryKind.collectAsState()
    val isBusy by controller.isBusy.collectAsState()

    val multiFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            controller.addSelectedUris(uris)
        }
    }

    LaunchedEffect(stage) {
        if (stage == RemoteShareStage.COMPLETED) {
            onFilesChanged()
        }
    }

    BackHandler {
        if (!controller.navigateBack()) {
            onBack()
        }
    }

    ToolPageLayout(
        title = "Remote Share",
        subtitle = null,
        icon = Icons.Default.CloudUpload,
        iconBg = if (isGolden) GoldenPrimary else Color(0xFF0EA5E9),
        onBack = {
            if (!controller.navigateBack()) {
                onBack()
            }
        },
        modifier = modifier
    ) {
        when (stage) {
            RemoteShareStage.HOME -> {
                RemoteShareHomeView(
                    accent = accent,
                    onAccent = onAccent,
                    onSendClick = {
                        controller.openSendPicker()
                        multiFilePicker.launch(arrayOf("*/*"))
                    },
                    onReceiveClick = {
                        controller.openReceiveInput()
                    }
                )
            }

            RemoteShareStage.SENDER_SELECT -> {
                RemoteShareSelectView(
                    files = selectedFiles,
                    accent = accent,
                    onAccent = onAccent,
                    isBusy = isBusy,
                    onAddFiles = { multiFilePicker.launch(arrayOf("*/*")) },
                    onRemoveFile = { controller.removeSelectedFile(it) },
                    onSend = { controller.startUpload() }
                )
            }

            RemoteShareStage.SENDER_UPLOADING,
            RemoteShareStage.RECEIVER_DOWNLOADING -> {
                RemoteShareProgressView(
                    progress = progress,
                    accent = accent,
                    onCancel = { controller.cancelActiveTransfer() }
                )
            }

            RemoteShareStage.SENDER_LINK_READY -> {
                val link = generatedLink
                if (link != null) {
                    RemoteShareLinkReadyView(
                        link = link,
                        accent = accent,
                        onAccent = onAccent,
                        isBusy = isBusy,
                        onCopy = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Remote Share Link", link.shareUrl))
                        },
                        onShare = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, link.shareUrl)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(shareIntent, "Share Link"))
                            }
                        },
                        onDeleteLink = { controller.deleteGeneratedLink() },
                        onDone = { controller.resetToHome() }
                    )
                }
            }

            RemoteShareStage.RECEIVER_INPUT -> {
                RemoteShareInputView(
                    linkInput = linkInput,
                    isBusy = isBusy,
                    accent = accent,
                    onAccent = onAccent,
                    onLinkChange = { controller.updateLinkInput(it) },
                    onContinue = { controller.lookupLink(linkInput) }
                )
            }

            RemoteShareStage.RECEIVER_CONFIRM -> {
                val info = incomingInfo
                if (info != null) {
                    RemoteShareConfirmView(
                        info = info,
                        accent = accent,
                        onAccent = onAccent,
                        onAccept = { controller.acceptAndDownload() },
                        onDecline = { controller.declineIncoming() }
                    )
                }
            }

            RemoteShareStage.COMPLETED -> {
                RemoteShareCompletedView(
                    files = completedFiles,
                    accent = accent,
                    onAccent = onAccent,
                    onOpenFolder = {
                        val dir = RemoteShareStorage.resolveReceivedDir(context)
                        onOpenFolder(dir.absolutePath)
                    },
                    onDone = { controller.resetToHome() }
                )
            }

            RemoteShareStage.ERROR -> {
                RemoteShareErrorView(
                    message = errorMessage.ifBlank { "Transfer failed." },
                    accent = accent,
                    onAccent = onAccent,
                    canRetry = retryKind != null,
                    onRetry = { controller.retry() },
                    onClose = { controller.resetToHome() }
                )
            }
        }
    }
}

@Composable
private fun RemoteShareHomeView(
    accent: Color,
    onAccent: Color,
    onSendClick: () -> Unit,
    onReceiveClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .testTag("remote_share_home"),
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
                .testTag("remote_share_send_btn")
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
                .testTag("remote_share_receive_btn")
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
private fun RemoteShareSelectView(
    files: List<RemoteSelectedFile>,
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
            .testTag("remote_share_select"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (files.isEmpty()) "No files selected"
                else "${files.size} file${if (files.size == 1) "" else "s"} • ${RemoteFormatters.formatBytes(totalBytes)}",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            OutlinedButton(
                onClick = onAddFiles,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("remote_share_add_files_btn")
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
                                text = RemoteFormatters.formatBytes(file.sizeBytes),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { onRemoveFile(file.id) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("remote_share_remove_${file.name}")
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
                .testTag("remote_share_confirm_send_btn")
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
private fun RemoteShareLinkReadyView(
    link: RemoteGeneratedLink,
    accent: Color,
    onAccent: Color,
    isBusy: Boolean,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDeleteLink: () -> Unit,
    onDone: () -> Unit
) {
    var copied by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2000L)
            copied = false
        }
    }

    LaunchedEffect(link.expiresAtMs) {
        while (nowMs < link.expiresAtMs) {
            delay(15_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag("remote_share_link_ready"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = "Link ready",
            tint = Color(0xFF10B981),
            modifier = Modifier.size(56.dp)
        )

        Text(
            text = "${link.fileCount} file${if (link.fileCount == 1) "" else "s"} • ${RemoteFormatters.formatBytes(link.totalBytes)}",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Text(
            text = "Expires in ${RemoteFormatters.formatRemaining(link.expiresAtMs, nowMs)}",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
        ) {
            Text(
                text = link.shareUrl,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(14.dp)
                    .testTag("remote_share_generated_url")
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = {
                    onCopy()
                    copied = true
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("remote_share_copy_btn")
            ) {
                Icon(
                    imageVector = if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (copied) "Copied" else "Copy", color = accent, fontWeight = FontWeight.Bold)
            }

            Button(
                onClick = onShare,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("remote_share_system_share_btn")
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Share", fontWeight = FontWeight.Bold)
            }
        }

        OutlinedButton(
            onClick = onDeleteLink,
            enabled = !isBusy,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("remote_share_delete_link_btn")
        ) {
            Icon(
                imageVector = Icons.Default.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Delete Link", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
        }

        OutlinedButton(
            onClick = onDone,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("remote_share_link_done_btn")
        ) {
            Text("Done", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun RemoteShareInputView(
    linkInput: String,
    isBusy: Boolean,
    accent: Color,
    onAccent: Color,
    onLinkChange: (String) -> Unit,
    onContinue: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag("remote_share_input"),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        OutlinedTextField(
            value = linkInput,
            onValueChange = onLinkChange,
            singleLine = true,
            label = { Text("Paste link") },
            shape = RoundedCornerShape(14.dp),
            enabled = !isBusy,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("remote_share_link_input")
        )

        Button(
            onClick = onContinue,
            enabled = linkInput.isNotBlank() && !isBusy,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("remote_share_continue_btn")
        ) {
            if (isBusy) {
                CircularProgressIndicator(
                    color = onAccent,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(22.dp)
                )
            } else {
                Text("Continue", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun RemoteShareConfirmView(
    info: RemoteShareInfo,
    accent: Color,
    onAccent: Color,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("remote_share_confirm"),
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
                    text = "Total (${info.files.size} file${if (info.files.size == 1) "" else "s"})",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = RemoteFormatters.formatBytes(info.totalBytes),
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
            items(info.files, key = { it.fileId.ifBlank { it.name } }) { file ->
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
                            text = RemoteFormatters.formatBytes(file.sizeBytes),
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
                    .testTag("remote_share_decline_btn")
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
                    .testTag("remote_share_accept_btn")
            ) {
                Text("Accept", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun RemoteShareProgressView(
    progress: RemoteTransferProgress,
    accent: Color,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag("remote_share_progress"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Text(
            text = progress.statusNote.ifBlank {
                if (progress.kind == RemoteTransferKind.UPLOAD) "Uploading…" else "Downloading…"
            },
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
                        RemoteFormatters.formatBytes(progress.transferredBytes),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Remaining", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        RemoteFormatters.formatBytes(progress.remainingBytes),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (progress.bytesPerSecond > 0L) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Speed", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "${RemoteFormatters.formatBytes(progress.bytesPerSecond)}/s",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent
                        )
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onCancel,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("remote_share_cancel_transfer_btn")
        ) {
            Text("Cancel", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun RemoteShareCompletedView(
    files: List<RemoteCompletedFile>,
    accent: Color,
    onAccent: Color,
    onOpenFolder: () -> Unit,
    onDone: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag("remote_share_completed"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = "Download complete",
            tint = Color(0xFF10B981),
            modifier = Modifier.size(64.dp)
        )

        Text(
            text = "Files received",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        val totalBytes = files.sumOf { it.sizeBytes }
        Text(
            text = "${files.size} file${if (files.size == 1) "" else "s"} • ${RemoteFormatters.formatBytes(totalBytes)}",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Text(
            text = "Saved to Linkup/received",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedButton(
            onClick = onOpenFolder,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("remote_share_open_folder_btn")
        ) {
            Icon(Icons.Default.FolderOpen, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Open Folder", color = accent, fontWeight = FontWeight.SemiBold)
        }

        Button(
            onClick = onDone,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("remote_share_done_btn")
        ) {
            Text("Done", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun RemoteShareErrorView(
    message: String,
    accent: Color,
    onAccent: Color,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag("remote_share_error"),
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
                    .testTag("remote_share_retry_btn")
            ) {
                Text("Retry", fontWeight = FontWeight.Bold)
            }
        }

        OutlinedButton(
            onClick = onClose,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("remote_share_error_close_btn")
        ) {
            Text("Close", fontWeight = FontWeight.SemiBold)
        }
    }
}
