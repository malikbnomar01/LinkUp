package com.example.ui.screens.share

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.LinkupStorageManager
import com.example.data.local.TransferRecordEntity
import com.example.share.LinkUpShareManager
import com.example.share.ShareScreenDestination
import com.example.share.model.ConnectionMethod
import com.example.share.model.ShareFormatters
import com.example.share.util.ShareSoundManager
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.GoldenPrimary
import com.example.ui.theme.GoldenChampagne
import com.example.ui.theme.GoldenDivider
import com.example.ui.theme.LightPrimaryBlue
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme

@Composable
fun ShareHomeScreen(
    shareManager: LinkUpShareManager,
    onRequestStoragePermission: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val primaryAccent = if (isGolden) GoldenPrimary else if (isDark) DarkElectricBlue else LightPrimaryBlue
    val cardBorder = if (isGolden) GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.5f) else Color(0xFFE2E8F0)

    val recentTransfers by shareManager.recentTransfers.collectAsState(initial = emptyList())
    val customDeviceName by shareManager.customDeviceName.collectAsState()
    val localIp by shareManager.localIp.collectAsState()
    val isAdvertising by shareManager.nearbyEngine.isAdvertising.collectAsState()
    val isWifiEnabled by shareManager.isWifiEnabled.collectAsState()
    val activeHotspot by shareManager.activeHotspot.collectAsState()
    val resumable by shareManager.resumableTransfer.collectAsState()
    val activeRemoteSessions by shareManager.activeRemoteSessions.collectAsState(initial = emptyList())
    val isLocalConnected = remember(localIp, activeHotspot) { shareManager.nearbyEngine.isLocalNetworkConnected() }
    var storageStatus by remember { mutableStateOf(LinkupStorageManager.ensureLinkupStructure(context)) }

    LaunchedEffect(Unit) {
        shareManager.nearbyEngine.networkController.refreshWifiState()
        shareManager.nearbyEngine.getLocalIpAddress()
        storageStatus = LinkupStorageManager.ensureLinkupStructure(context)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("share_home_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Device Status & Wi-Fi Control Banner
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.78f else 0.9f),
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isLocalConnected || activeHotspot != null) Color(0xFF10B981).copy(alpha = 0.16f)
                                        else Color(0xFFF59E0B).copy(alpha = 0.16f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when {
                                        activeHotspot != null -> Icons.Default.WifiTethering
                                        isLocalConnected -> Icons.Default.Wifi
                                        else -> Icons.Default.WifiOff
                                    },
                                    contentDescription = null,
                                    tint = if (isLocalConnected || activeHotspot != null) Color(0xFF10B981) else Color(0xFFF59E0B),
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = customDeviceName,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = when {
                                            activeHotspot != null -> "• Hotspot"
                                            isAdvertising -> "• Ready"
                                            isLocalConnected -> "• Wi-Fi"
                                            else -> "• Offline"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (isLocalConnected || activeHotspot != null) Color(0xFF10B981) else Color(0xFFF59E0B)
                                    )
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = when {
                                        activeHotspot != null -> "Hotspot: ${activeHotspot?.ssid.orEmpty()}"
                                        isLocalConnected -> "Encrypted offline LAN • $localIp"
                                        else -> "Enable Wi-Fi or start a Hotspot (no internet needed)"
                                    },
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        IconButton(
                            onClick = { shareManager.startNearbyReceiveFlow(ConnectionMethod.QR_CODE) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("qr_pair_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCode,
                                contentDescription = "Show Receive QR Code",
                                tint = primaryAccent
                            )
                        }
                    }

                    if (!isWifiEnabled && activeHotspot == null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { shareManager.nearbyEngine.networkController.openWifiSystemControl() },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = primaryAccent,
                                    contentColor = if (isGolden) Color(0xFF111111) else Color.White
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("enable_wifi_btn")
                            ) {
                                Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Enable Wi-Fi", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { shareManager.startNearbyReceiveFlow(ConnectionMethod.HOTSPOT) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("quick_hotspot_btn")
                            ) {
                                Icon(Icons.Default.WifiTethering, contentDescription = null, modifier = Modifier.size(16.dp), tint = primaryAccent)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Hotspot", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = primaryAccent)
                            }
                        }
                    }
                }
            }
        }

        // 2. Interrupted Transfer Resume Banner (if checkpoint exists)
        resumable?.let { cp ->
            item {
                val totalSize = cp.fileCheckpoints.values.sumOf { it.declaredSizeBytes }
                val verifiedSize = cp.fileCheckpoints.values.sumOf { it.bytesVerified }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = primaryAccent.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, primaryAccent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .testTag("resume_transfer_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(22.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Paused transfer ready to resume",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${cp.peerName} • ${ShareFormatters.formatBytes(verifiedSize)} / ${ShareFormatters.formatBytes(totalSize)}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = {
                                shareManager.resumeActiveTransfer()
                                shareManager.navigateTo(ShareScreenDestination.TRANSFER_PROGRESS)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Resume", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 3. Storage Permission Recovery Banner (if needed)
        if (storageStatus.needsStoragePermission && storageStatus.permissionMessage != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFF59E0B).copy(alpha = 0.12f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = storageStatus.permissionMessage.orEmpty(),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 15.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = onRequestStoragePermission,
                            colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("share_grant_storage_btn")
                        ) {
                            Text("Grant", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 4. Primary Two Choices: SEND & RECEIVE
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HeroShareCard(
                    title = "SEND",
                    subtitle = "Files, apps & folders",
                    icon = Icons.Default.Send,
                    accentBrush = if (isGolden) {
                        Brush.linearGradient(listOf(GoldenPrimary, GoldenChampagne))
                    } else {
                        Brush.linearGradient(listOf(Color(0xFF2563EB), Color(0xFF3B82F6)))
                    },
                    iconTint = if (isGolden) Color(0xFF111111) else Color.White,
                    onClick = { shareManager.startNearbySendFlow() },
                    isDark = isDark,
                    cardBorder = cardBorder,
                    modifier = Modifier.weight(1f),
                    testTag = "action_send_nearby"
                )

                HeroShareCard(
                    title = "RECEIVE",
                    subtitle = "QR code, Wi-Fi & Hotspot",
                    icon = Icons.Default.Download,
                    accentBrush = if (isGolden) {
                        Brush.linearGradient(listOf(Color(0xFF1F2937), Color(0xFF374151)))
                    } else {
                        Brush.linearGradient(listOf(Color(0xFF059669), Color(0xFF10B981)))
                    },
                    iconTint = if (isGolden) GoldenPrimary else Color.White,
                    onClick = { shareManager.startNearbyReceiveFlow() },
                    isDark = isDark,
                    cardBorder = cardBorder,
                    modifier = Modifier.weight(1f),
                    testTag = "action_receive_nearby"
                )
            }
        }

        // 4b. Remote Share (Over the Internet)
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.8f else 0.94f),
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        if (isGolden) GoldenDivider else Color(0xFF7C3AED).copy(alpha = if (isDark) 0.55f else 0.3f),
                        RoundedCornerShape(16.dp)
                    )
                    .testTag("remote_share_home_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    (if (isGolden) GoldenPrimary else Color(0xFF7C3AED)).copy(alpha = 0.16f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Public,
                                contentDescription = null,
                                tint = if (isGolden) GoldenPrimary else Color(0xFF7C3AED),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Remote Share",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (activeRemoteSessions.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0xFF10B981).copy(alpha = 0.18f)
                                    ) {
                                        Text(
                                            text = "${activeRemoteSessions.size} Active",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF10B981),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Send or receive over the internet • Auto-deletes in up to 8h",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { shareManager.startRemoteShareFlow() },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isGolden) GoldenPrimary else Color(0xFF7C3AED),
                                contentColor = if (isGolden) Color(0xFF111111) else Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("remote_share_send_btn")
                        ) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Send", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { shareManager.startRemoteReceiveFlow() },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("remote_share_receive_btn")
                        ) {
                            Icon(
                                Icons.Default.ArrowDownward,
                                contentDescription = null,
                                tint = if (isGolden) GoldenPrimary else Color(0xFF7C3AED),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                "Receive",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isGolden) GoldenPrimary else Color(0xFF7C3AED)
                            )
                        }
                    }

                    if (activeRemoteSessions.isNotEmpty()) {
                        TextButton(
                            onClick = { shareManager.openRemoteShareHub() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("remote_share_manage_btn")
                        ) {
                            Text(
                                text = "Manage ${activeRemoteSessions.size} Active Share${if (activeRemoteSessions.size > 1) "s" else ""}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isGolden) GoldenPrimary else Color(0xFF7C3AED)
                            )
                        }
                    }
                }
            }
        }

        // 5. Three Connection Methods Section
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Connection Methods",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = Color(0xFF10B981),
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "AES-256 Encrypted",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF10B981)
                        )
                    }
                }

                ConnectionMethodCard(
                    title = "QR Code Connection",
                    subtitle = "Pair instantly with expiring QR & optional hotspot",
                    icon = Icons.Default.QrCodeScanner,
                    accentColor = primaryAccent,
                    cardBorder = cardBorder,
                    isDark = isDark,
                    testTag = "method_qr_code",
                    onClick = { shareManager.startConnectionMethodFlow(ConnectionMethod.QR_CODE) }
                )

                ConnectionMethodCard(
                    title = "Nearby Devices",
                    subtitle = "Discover phones via Wi-Fi Direct & local beacon",
                    icon = Icons.Default.Radar,
                    accentColor = if (isGolden) GoldenChampagne else Color(0xFF8B5CF6),
                    cardBorder = cardBorder,
                    isDark = isDark,
                    testTag = "method_nearby_devices",
                    onClick = { shareManager.startConnectionMethodFlow(ConnectionMethod.NEARBY_DEVICES) }
                )

                ConnectionMethodCard(
                    title = "Same Wi-Fi Network",
                    subtitle = "High-speed offline transfer over shared Wi-Fi",
                    icon = Icons.Default.Wifi,
                    accentColor = Color(0xFF10B981),
                    cardBorder = cardBorder,
                    isDark = isDark,
                    testTag = "method_same_wifi",
                    onClick = { shareManager.startConnectionMethodFlow(ConnectionMethod.SAME_WIFI) }
                )
            }
        }

        // 6. Saved Folder Info
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.55f else 0.78f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, cardBorder, RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = if (isGolden) GoldenPrimary else Color(0xFFF59E0B),
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Linkup/Received Storage",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Saved to ${storageStatus.displayPath}/Received • Folders preserved • SHA-256 verified",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 14.sp
                        )
                    }
                }
            }
        }

        // 7. Recent Transfers Header & List
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = primaryAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Recent Transfers",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                TextButton(
                    onClick = { shareManager.navigateTo(ShareScreenDestination.TRANSFER_HISTORY) },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("view_all_transfers_btn")
                ) {
                    Text(
                        text = "View All (${recentTransfers.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryAccent
                    )
                }
            }
        }

        if (recentTransfers.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "No transfers yet",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Files you send or receive appear here.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(recentTransfers) { record ->
                TransferHistoryItemRow(
                    record = record,
                    isDark = isDark,
                    onClick = {
                        shareManager.navigateTo(ShareScreenDestination.TRANSFER_HISTORY)
                    }
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ConnectionMethodCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    cardBorder: Color,
    isDark: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.72f else 0.88f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable {
                ShareSoundManager.playClick()
                onClick()
            }
            .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 14.sp
                )
            }
        }
    }
}

@Composable
private fun HeroShareCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentBrush: Brush,
    iconTint: Color,
    onClick: () -> Unit,
    isDark: Boolean,
    cardBorder: Color,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "hero_scale"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.82f else 0.92f),
        tonalElevation = 2.dp,
        modifier = modifier
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .clip(RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = {
                    ShareSoundManager.playClick()
                    onClick()
                }
            )
            .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accentBrush),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column {
                Text(
                    text = title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun TransferHistoryItemRow(
    record: TransferRecordEntity,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val isSend = record.direction == "SEND"
    val statusColor = when (record.state) {
        "COMPLETED" -> Color(0xFF10B981)
        "PAUSED", "INTERRUPTED", "PARTIALLY_COMPLETED" -> Color(0xFFF59E0B)
        else -> Color(0xFFEF4444)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.65f else 0.78f),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .border(
                1.dp,
                if (LocalIsGoldenTheme.current) GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.3f) else Color(0xFFE2E8F0),
                RoundedCornerShape(12.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSend) Color(0xFF2563EB).copy(alpha = 0.15f)
                        else Color(0xFF10B981).copy(alpha = 0.15f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isSend) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                    contentDescription = record.direction,
                    tint = if (isSend) Color(0xFF2563EB) else Color(0xFF10B981),
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.fileNamesSummary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${record.peerName} • ${record.formattedSize} • ${record.formattedDate}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(statusColor.copy(alpha = 0.15f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = record.state,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = statusColor
                )
            }
        }
    }
}
