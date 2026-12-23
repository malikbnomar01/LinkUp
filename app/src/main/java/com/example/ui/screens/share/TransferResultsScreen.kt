package com.example.ui.screens.share

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.LinkupStorageManager
import com.example.share.LinkUpShareManager
import com.example.share.ShareScreenDestination
import com.example.share.model.FileManifestItem
import com.example.share.model.TransferMode
import com.example.share.model.TransferState
import com.example.share.util.ShareSoundManager
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import java.io.File

@Composable
fun TransferResultsScreen(
    shareManager: LinkUpShareManager,
    onFilesChanged: () -> Unit = {},
    onOpenFolder: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    val activeMode by shareManager.activeMode.collectAsState()
    val isRemote = activeMode == TransferMode.REMOTE_SECURE

    val nearbyState by shareManager.nearbyState.collectAsState()
    val remoteState by shareManager.remoteState.collectAsState()
    val finalState = if (isRemote) remoteState else nearbyState

    val nearbyLastManifest by shareManager.nearbyEngine.lastCompletedManifest.collectAsState()
    val nearbyProgress by shareManager.nearbyProgress.collectAsState()
    val remoteInvitation by shareManager.activeRemoteInvitation.collectAsState()
    val selectedFiles by shareManager.selectedFiles.collectAsState()
    val localDeviceName by shareManager.customDeviceName.collectAsState()

    val fileItems: List<FileManifestItem> = nearbyLastManifest?.items
        ?: remoteInvitation?.fileManifest?.items
        ?: selectedFiles

    val isSender = remember(nearbyLastManifest, localDeviceName) {
        nearbyLastManifest?.senderDeviceName == localDeviceName
    }
    val linkupRootDisplay = remember { LinkupStorageManager.ensureLinkupStructure(context).displayPath }

    val isSuccess = finalState == TransferState.COMPLETED
    val isPartial = finalState == TransferState.PARTIALLY_COMPLETED
    val isCancelled = finalState == TransferState.CANCELLED || finalState == TransferState.REJECTED

    var iconVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        iconVisible = true
        if (isSuccess) {
            ShareSoundManager.playTransferSuccess()
            onFilesChanged()
        } else if (isPartial) {
            ShareSoundManager.playTransferSuccess()
            onFilesChanged()
        } else {
            ShareSoundManager.playTransferError()
        }
    }

    val iconScale by animateFloatAsState(
        targetValue = if (iconVisible) 1f else 0.2f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow),
        label = "result_icon_scale"
    )

    val badgeColor = when {
        isSuccess -> Color(0xFF10B981)
        isPartial -> Color(0xFFF59E0B)
        else -> Color(0xFFEF4444)
    }

    val statusIcon = when {
        isSuccess -> Icons.Default.CheckCircle
        isPartial -> Icons.Default.Error
        isCancelled -> Icons.Default.Cancel
        else -> Icons.Default.Error
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("transfer_results_screen"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Outcome Summary Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.85f else 0.95f)
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.7f) else Color(0xFFE2E8F0),
                    RoundedCornerShape(18.dp)
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .graphicsLayer(scaleX = iconScale, scaleY = iconScale)
                        .clip(CircleShape)
                        .background(badgeColor.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(34.dp)
                    )
                }

                Text(
                    text = when (finalState) {
                        TransferState.COMPLETED -> "Transfer Complete!"
                        TransferState.PARTIALLY_COMPLETED -> "Partially Completed"
                        TransferState.CANCELLED -> "Transfer Cancelled"
                        TransferState.REJECTED -> "Transfer Declined"
                        else -> "Transfer Failed"
                    },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                GlassmorphicBadge(
                    text = when {
                        isSuccess -> "SHA-256 INTEGRITY VERIFIED"
                        isPartial -> "SOME FILES SKIPPED OR FAILED"
                        else -> finalState.name
                    },
                    badgeColor = badgeColor
                )

                val inv = remoteInvitation
                Text(
                    text = when {
                        isRemote && inv != null ->
                            "Restricted link active: ${inv.shareUrl}\nCode: ${inv.accessCode} • Expires in 24h (Limit: ${inv.downloadLimit})"
                        !isSuccess && !isPartial && nearbyProgress.statusMessage.isNotBlank() ->
                            nearbyProgress.statusMessage
                        isSender ->
                            "Files sent directly over local Wi-Fi with SHA-256 verification."
                        else ->
                            "Received files are organized by file type inside $linkupRootDisplay."
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center
                )

                val activeRemote = remoteInvitation
                if (isRemote && activeRemote != null && activeRemote.status == com.example.data.local.RemoteShareSessionEntity.STATUS_ACTIVE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(
                                    AnnotatedString("${activeRemote.shareUrl} (Code: ${activeRemote.accessCode})")
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("result_copy_remote_link_btn")
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy Link", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { shareManager.revokeRemoteSession(activeRemote.invitationId) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("result_revoke_remote_link_btn")
                        ) {
                            Icon(Icons.Default.Block, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Revoke", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFEF4444))
                        }
                    }
                }
            }
        }

        // Per-File Results List Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Files (${fileItems.size})",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(fileItems) { item ->
                val itemStatus = item.status.uppercase()
                val itemBadgeColor = when (itemStatus) {
                    "VERIFIED" -> Color(0xFF10B981)
                    "SKIPPED" -> Color(0xFFF59E0B)
                    "FAILED" -> Color(0xFFEF4444)
                    else -> primaryAccent
                }
                val locationLabel = remember(item.localFilePath, item.status) {
                    val path = item.localFilePath
                    if (!path.isNullOrBlank()) {
                        LinkupStorageManager.formatReadableLocation(context, File(path))
                    } else null
                }
                val detailText = buildString {
                    append(item.formattedSize)
                    when (itemStatus) {
                        "VERIFIED" -> {
                            append(" • SHA-256 match")
                            if (!isSender && !locationLabel.isNullOrBlank()) {
                                append("\nSaved: $locationLabel")
                            }
                        }
                        "SKIPPED" -> append(" • ${item.failureReason ?: "Skipped"}")
                        "FAILED" -> append(" • ${item.failureReason ?: "Failed"}")
                        else -> if (!locationLabel.isNullOrBlank()) append(" • $locationLabel")
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.7f else 0.85f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.4f) else Color(0xFFE2E8F0),
                            RoundedCornerShape(12.dp)
                        )
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.InsertDriveFile,
                                contentDescription = null,
                                tint = itemBadgeColor,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayPath,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = detailText,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    lineHeight = 14.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(itemBadgeColor.copy(alpha = 0.18f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (itemStatus == "PENDING") finalState.name else itemStatus,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = itemBadgeColor
                                )
                            }
                        }
                        val itemPath = item.localFilePath
                        if (!isSender && itemStatus == "VERIFIED" && !itemPath.isNullOrBlank() && File(itemPath).exists()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { shareManager.openFileExternally(itemPath) },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Open File", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        File(itemPath).parent?.let { onOpenFolder(it) }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Open Folder", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Action Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = {
                    ShareSoundManager.playClick()
                    shareManager.nearbyEngine.resetState()
                    shareManager.remoteEngine.resetState()
                    shareManager.clearSelectedFiles()
                    shareManager.navigateTo(ShareScreenDestination.FILE_SELECTION)
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.Default.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Send Again", fontWeight = FontWeight.Bold)
            }

            Button(
                onClick = {
                    ShareSoundManager.playClick()
                    onFilesChanged()
                    shareManager.nearbyEngine.resetState()
                    shareManager.remoteEngine.resetState()
                    shareManager.clearSelectedFiles()
                    shareManager.navigateTo(ShareScreenDestination.SHARE_HOME)
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("transfer_done_btn")
            ) {
                Text("Done", fontWeight = FontWeight.Bold)
            }
        }
    }
}
