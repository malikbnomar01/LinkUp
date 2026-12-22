package com.example.ui.screens.share

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.RemoteShareSessionEntity
import com.example.share.LinkUpShareManager
import com.example.share.ShareScreenDestination
import com.example.share.engine.RemoteShareEngine
import com.example.share.model.ShareFormatters
import com.example.share.model.TransferState
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.GoldenDivider
import com.example.ui.theme.GoldenPrimary
import com.example.ui.theme.LightPrimaryBlue
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme
import kotlinx.coroutines.delay

@Composable
fun RemoteShareConfigScreen(
    shareManager: LinkUpShareManager,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val accent = if (isGolden) GoldenPrimary else Color(0xFF7C3AED)
    val primaryAccent = if (isGolden) GoldenPrimary else if (isDark) DarkElectricBlue else LightPrimaryBlue
    val cardBorder = if (isGolden) GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.55f) else Color(0xFFE2E8F0)
    val clipboard = LocalClipboardManager.current

    val selectedFiles by shareManager.selectedFiles.collectAsState()
    val remoteState by shareManager.remoteState.collectAsState()
    val remoteProgress by shareManager.remoteProgress.collectAsState()
    val activeInvitation by shareManager.activeRemoteInvitation.collectAsState()
    val rawActiveSessions by shareManager.activeRemoteSessions.collectAsState(initial = emptyList())

    val isServerConfigured = remember { shareManager.remoteEngine.isServerConfigured() }

    var expirationHours by remember { mutableLongStateOf(RemoteShareEngine.MAX_EXPIRATION_HOURS) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var copiedFeedbackId by remember { mutableStateOf<String?>(null) }
    var pendingRevokeSession by remember { mutableStateOf<RemoteShareSessionEntity?>(null) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val isOnline = remember(remoteState, nowMillis / 2000L) { shareManager.remoteEngine.isNetworkAvailable() }

    // Live 1-second countdown ticker & server sync on enter
    LaunchedEffect(Unit) {
        shareManager.refreshRemoteSessions()
        while (true) {
            delay(1000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    LaunchedEffect(copiedFeedbackId) {
        if (copiedFeedbackId != null) {
            delay(2000L)
            copiedFeedbackId = null
        }
    }

    val activeSessions = remember(rawActiveSessions, nowMillis) {
        rawActiveSessions.filter {
            it.status == RemoteShareSessionEntity.STATUS_ACTIVE &&
                (it.expiresAtMillis == 0L || it.expiresAtMillis > nowMillis)
        }
    }

    val isUploading = remoteState == TransferState.PREPARING ||
        remoteState == TransferState.TRANSFERRING ||
        remoteState == TransferState.VERIFYING

    val totalBytes = selectedFiles.sumOf { it.declaredSizeBytes.coerceAtLeast(0L) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("remote_share_config_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Send / Receive quick switch tabs
        item {
            RemoteShareModeToggle(
                isSendSelected = true,
                accentColor = accent,
                onSelectSend = {},
                onSelectReceive = { shareManager.startRemoteReceiveFlow() }
            )
        }

        // Server configuration notice
        if (!isServerConfigured) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("remote_server_unconfigured_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.CloudOff, contentDescription = null, tint = Color(0xFFF59E0B))
                        Text(
                            text = "Remote Share server URL is not configured yet. Deploy the LinkUp Remote Share backend and set LINKUP_REMOTE_SHARE_BASE_URL in AI Studio Secrets.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }

        // Offline banner
        if (!isOnline) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFEF4444).copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("remote_offline_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.WifiOff, contentDescription = null, tint = Color(0xFFEF4444))
                        Text(
                            text = "No internet connection detected. Connect to Wi-Fi or mobile data to upload files.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Live Upload Progress Card
        item {
            AnimatedVisibility(visible = isUploading) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.9f else 0.98f)
                    ),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("remote_upload_progress_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val pct = (remoteProgress.progressPercentage * 100f).toInt().coerceIn(0, 100)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = when (remoteState) {
                                    TransferState.PREPARING -> "Preparing files…"
                                    TransferState.VERIFYING -> "Generating secure link…"
                                    else -> "Uploading • $pct%"
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "$pct%",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = accent
                            )
                        }

                        LinearProgressIndicator(
                            progress = { remoteProgress.progressPercentage.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = accent
                        )

                        if (remoteProgress.currentFileName.isNotBlank()) {
                            Text(
                                text = remoteProgress.currentFileName,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${remoteProgress.formattedTransferred} / ${remoteProgress.formattedTotal}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = remoteProgress.formattedRemainingTime,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (remoteProgress.transferSpeedBytesPerSec > 0L) {
                            Text(
                                text = "Speed: ${remoteProgress.formattedSpeed}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OutlinedButton(
                            onClick = { shareManager.cancelActiveTransfer() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("remote_cancel_upload_btn")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Cancel Upload", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Upload Complete — Generated Secure Share Link Card
        activeInvitation?.takeIf {
            remoteState == TransferState.COMPLETED &&
                it.status == RemoteShareSessionEntity.STATUS_ACTIVE &&
                it.expiresAt > nowMillis
        }?.let { inv ->
            item {
                val remaining = (inv.expiresAt - nowMillis).coerceAtLeast(0L)
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF10B981).copy(alpha = 0.12f)),
                    border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("remote_link_ready_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Secure Share Link Ready",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Expires in ${RemoteShareEngine.formatRemainingShort(remaining)} (auto-deleted)",
                                    fontSize = 12.sp,
                                    color = Color(0xFF10B981),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, cardBorder, RoundedCornerShape(10.dp))
                        ) {
                            Text(
                                text = inv.shareUrl,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(12.dp)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(inv.shareUrl))
                                    copiedFeedbackId = inv.invitationId
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("remote_copy_link_btn")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (copiedFeedbackId == inv.invitationId) "Copied!" else "Copy Link",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Button(
                                onClick = {
                                    shareManager.shareLinkWithSystemSheet(
                                        inv.shareUrl,
                                        inv.fileManifest.items.firstOrNull()?.fileName ?: "Shared files"
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent,
                                    contentColor = if (isGolden) Color(0xFF111111) else Color.White
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("remote_share_system_btn")
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Send Files Setup Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.85f else 0.96f)
                ),
                border = BorderStroke(1.dp, cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Public, contentDescription = null, tint = accent)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Send via Internet Link",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${selectedFiles.size} file(s) selected • ${ShareFormatters.formatBytes(totalBytes)}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = { shareManager.startRemoteShareFlow() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("remote_add_files_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (selectedFiles.isEmpty()) "Select" else "Add", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (selectedFiles.isEmpty()) {
                        Text(
                            text = "Select images, videos, music, documents, PDFs, ZIP archives, or any other files to upload securely.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            selectedFiles.take(8).forEach { file ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.InsertDriveFile,
                                            contentDescription = null,
                                            tint = primaryAccent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = file.fileName,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = ShareFormatters.formatBytes(file.declaredSizeBytes),
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = { shareManager.removeSelectedFile(file.fileId) },
                                            enabled = !isUploading,
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Remove ${file.fileName}",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            if (selectedFiles.size > 8) {
                                Text(
                                    text = "+ ${selectedFiles.size - 8} more file(s)",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                    }

                    // Expiration selector — strictly capped at 8 hours max
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Schedule, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Link Expiration (max 8 hours)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(1L to "1h", 2L to "2h", 4L to "4h", 8L to "8h (Max)")) { (hrs, label) ->
                                FilterChip(
                                    selected = expirationHours == hrs,
                                    onClick = { expirationHours = hrs },
                                    label = { Text(label, fontSize = 12.sp) },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("remote_ttl_${hrs}h")
                                )
                            }
                        }
                        Text(
                            text = "Countdown starts after upload finishes. Server permanently deletes files when expired.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    errorMessage?.let { err ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFEF4444).copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("remote_upload_error")
                        ) {
                            Text(
                                text = err,
                                fontSize = 12.sp,
                                color = Color(0xFFEF4444),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            errorMessage = null
                            if (selectedFiles.isEmpty()) {
                                errorMessage = "Select at least one file before sending."
                                return@Button
                            }
                            shareManager.initiateRemoteUpload(
                                senderEmail = "LinkUp User",
                                recipientEmail = "Anyone with link",
                                expirationHours = expirationHours.coerceAtMost(RemoteShareEngine.MAX_EXPIRATION_HOURS),
                                downloadLimit = 0,
                                onSuccess = { errorMessage = null },
                                onError = { msg -> errorMessage = msg }
                            )
                        },
                        enabled = !isUploading && selectedFiles.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = if (isGolden) Color(0xFF111111) else Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("remote_send_upload_btn")
                    ) {
                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isUploading) "Uploading…" else "Send & Generate Link",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(14.dp))
                        Text(
                            text = "HTTPS encrypted • Unguessable 256-bit links • SHA-256 verified",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Active Sharing Management Section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Link, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Active Shares (${activeSessions.size})",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = { shareManager.refreshRemoteSessions() },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("remote_refresh_sessions_btn")
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "Refresh active shares",
                        tint = primaryAccent
                    )
                }
            }
        }

        if (activeSessions.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                ) {
                    Text(
                        text = "No active remote shares. Expired or cancelled links are automatically removed.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(activeSessions, key = { it.invitationId }) { session ->
                val remaining = (session.expiresAtMillis - nowMillis).coerceAtLeast(0L)
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.85f else 0.96f)
                    ),
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("active_remote_session_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = session.fileNamesSummary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${session.fileCount} file(s) • ${ShareFormatters.formatBytes(session.totalBytes)}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF10B981).copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = session.uploadStatus,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF10B981),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Schedule, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Expires in ${RemoteShareEngine.formatRemainingShort(remaining)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFF59E0B)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(session.shareUrl))
                                    copiedFeedbackId = session.invitationId
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    if (copiedFeedbackId == session.invitationId) "Copied" else "Copy",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    shareManager.shareLinkWithSystemSheet(session.shareUrl, session.fileNamesSummary)
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Share", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            IconButton(
                                onClick = { pendingRevokeSession = session },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFFEF4444).copy(alpha = 0.14f))
                                    .testTag("cancel_remote_session_btn")
                            ) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "Cancel sharing and delete files",
                                    tint = Color(0xFFEF4444)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingRevokeSession?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRevokeSession = null },
            title = { Text("Cancel Sharing?") },
            text = {
                Text("This immediately invalidates the link and permanently deletes \"${target.fileNamesSummary}\" from the server.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = target.invitationId
                        pendingRevokeSession = null
                        shareManager.revokeRemoteSession(id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text("Cancel & Delete", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRevokeSession = null }) {
                    Text("Keep Active")
                }
            }
        )
    }
}

@Composable
internal fun RemoteShareModeToggle(
    isSendSelected: Boolean,
    accentColor: Color,
    onSelectSend: () -> Unit,
    onSelectReceive: () -> Unit
) {
    val isGolden = LocalIsGoldenTheme.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Button(
                onClick = onSelectSend,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isSendSelected) accentColor else Color.Transparent,
                    contentColor = if (isSendSelected) {
                        if (isGolden) Color(0xFF111111) else Color.White
                    } else MaterialTheme.colorScheme.onSurfaceVariant
                ),
                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("remote_mode_send_tab")
            ) {
                Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Send", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = onSelectReceive,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (!isSendSelected) accentColor else Color.Transparent,
                    contentColor = if (!isSendSelected) {
                        if (isGolden) Color(0xFF111111) else Color.White
                    } else MaterialTheme.colorScheme.onSurfaceVariant
                ),
                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("remote_mode_receive_tab")
            ) {
                Icon(Icons.Default.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Receive", fontWeight = FontWeight.Bold)
            }
        }
    }
}
