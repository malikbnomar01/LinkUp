package com.example.ui.screens.share

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.share.LinkUpShareManager
import com.example.share.QrPairingHelper
import com.example.share.model.ConnectionStatus
import com.example.share.model.DiscoveredPeer
import com.example.share.model.ShareFormatters
import com.example.share.util.ShareSoundManager
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.GoldenPrimary
import com.example.ui.theme.GoldenDivider
import com.example.ui.theme.LightPrimaryBlue
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme
import com.example.util.StoragePermissionHelper

@Composable
fun NearbyDiscoveryScreen(
    shareManager: LinkUpShareManager,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val primaryAccent = if (isGolden) GoldenPrimary else if (isDark) DarkElectricBlue else LightPrimaryBlue
    val cardBorder = if (isGolden) GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.6f) else Color(0xFFE2E8F0)

    val discoveredPeers by shareManager.nearbyEngine.discoveredPeers.collectAsState()
    val isDiscovering by shareManager.nearbyEngine.isDiscovering.collectAsState()
    val selectedFiles by shareManager.selectedFiles.collectAsState()
    val connectionStatus by shareManager.connectionStatus.collectAsState()
    val connectionMessage by shareManager.connectionMessage.collectAsState()
    val connectedPeer by shareManager.connectedPeer.collectAsState()
    val isWifiEnabled by shareManager.isWifiEnabled.collectAsState()
    val p2pStatus by shareManager.nearbyEngine.networkController.wifiDirectStatus.collectAsState()

    val totalBytes = remember(selectedFiles) { selectedFiles.sumOf { it.declaredSizeBytes } }

    val requiredDiscoveryPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    var hasDiscoveryPermission by remember {
        mutableStateOf(
            requiredDiscoveryPermissions.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }

    val discoveryPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasDiscoveryPermission = results.values.all { it }
        if (hasDiscoveryPermission) {
            shareManager.nearbyEngine.startDiscovery()
        }
    }

    var showQrScanner by remember { mutableStateOf(false) }
    var qrConnectionError by remember { mutableStateOf<String?>(null) }
    var showManualIpDialog by remember { mutableStateOf(false) }
    var manualIpInput by remember { mutableStateOf("") }
    var manualNameInput by remember { mutableStateOf("Receiving Device") }
    var manualPinInput by remember { mutableStateOf("") }
    var isLocalConnected by remember { mutableStateOf(shareManager.nearbyEngine.isLocalNetworkConnected()) }

    LaunchedEffect(hasDiscoveryPermission) {
        shareManager.nearbyEngine.networkController.refreshWifiState()
        isLocalConnected = shareManager.nearbyEngine.isLocalNetworkConnected()
        if (hasDiscoveryPermission) {
            shareManager.nearbyEngine.startDiscovery()
        } else {
            discoveryPermissionLauncher.launch(requiredDiscoveryPermissions)
        }
    }

    LaunchedEffect(discoveredPeers.size) {
        if (discoveredPeers.isNotEmpty()) {
            ShareSoundManager.playDeviceFound()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("nearby_discovery_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Live Connection Status & Post-Pairing Confirmation Panel
        val isConnected = connectionStatus == ConnectionStatus.CONNECTED_SUCCESSFULLY && connectedPeer != null
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (isConnected) Color(0xFF10B981).copy(alpha = 0.14f)
            else MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.8f else 0.92f),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    if (isConnected) Color(0xFF10B981).copy(alpha = 0.6f) else cardBorder,
                    RoundedCornerShape(16.dp)
                )
                .testTag("connection_status_panel")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = when {
                                isConnected -> Icons.Default.CheckCircle
                                connectionStatus == ConnectionStatus.CONNECTION_INTERRUPTED -> Icons.Default.WifiOff
                                else -> Icons.Default.Wifi
                            },
                            contentDescription = null,
                            tint = when {
                                isConnected -> Color(0xFF10B981)
                                connectionStatus == ConnectionStatus.CONNECTION_INTERRUPTED -> Color(0xFFEF4444)
                                else -> primaryAccent
                            },
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = if (isConnected) "CONNECTED SUCCESSFULLY" else connectionStatus.displayLabel,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isConnected) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = connectionMessage.ifBlank {
                                    "${selectedFiles.size} file(s) • ${ShareFormatters.formatBytes(totalBytes)} ready"
                                },
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { showManualIpDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("manual_ip_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("IP", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (isConnected) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { shareManager.continueToSendConnectedPeer() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isGolden) GoldenPrimary else Color(0xFF10B981),
                                contentColor = if (isGolden) Color(0xFF111111) else Color.White
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("continue_to_send_btn")
                        ) {
                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("CONTINUE TO SEND", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        OutlinedButton(
                            onClick = { shareManager.nearbyEngine.disconnectPeer() },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("disconnect_peer_btn")
                        ) {
                            Icon(Icons.Default.LinkOff, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Disconnect", color = Color(0xFFEF4444), fontSize = 12.sp)
                        }
                    }
                } else if (connectionStatus == ConnectionStatus.CONNECTION_INTERRUPTED ||
                    connectionStatus == ConnectionStatus.CONNECTING ||
                    connectionStatus == ConnectionStatus.RECONNECTING
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (connectionStatus == ConnectionStatus.CONNECTION_INTERRUPTED && shareManager.activeTargetPeer.value != null) {
                            Button(
                                onClick = {
                                    shareManager.activeTargetPeer.value?.let { shareManager.pairWithPeer(it) }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("reconnect_peer_btn")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Reconnect", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedButton(
                            onClick = { shareManager.nearbyEngine.disconnectPeer() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("cancel_connect_btn")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Cancel", color = Color(0xFFEF4444), fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // 2. Scan QR Code Action Card (supports Wi-Fi & Hotspot auto-join)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = primaryAccent.copy(alpha = if (isDark) 0.16f else 0.1f),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable {
                    qrConnectionError = null
                    showQrScanner = true
                }
                .border(1.dp, primaryAccent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                .testTag("scan_qr_connect_btn")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(primaryAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCodeScanner,
                        contentDescription = "Scan QR Code",
                        tint = if (isGolden) Color(0xFF111111) else Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Scan QR Code",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Connect directly via receiver QR (supports Hotspot auto-join & encrypted pairing)",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (!qrConnectionError.isNullOrBlank()) {
            Surface(
                color = Color(0xFFEF4444).copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = qrConnectionError.orEmpty(),
                    fontSize = 12.sp,
                    color = Color(0xFFEF4444),
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        // 3. Wi-Fi Off Warning + System Panel Control
        if (!isWifiEnabled || !isLocalConnected) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFF59E0B).copy(alpha = 0.12f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.WifiOff,
                        contentDescription = null,
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (!isWifiEnabled) "Wi-Fi is disabled. Turn on Wi-Fi to discover devices offline."
                        else "Not joined to Wi-Fi or Hotspot yet. No internet required.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { shareManager.nearbyEngine.networkController.openWifiSystemControl() },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B), contentColor = Color(0xFF111111)),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Wi-Fi", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 4. Nearby Devices Header + Refresh
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Nearby Devices",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(6.dp))
                GlassmorphicBadge(text = "${discoveredPeers.size} FOUND", badgeColor = primaryAccent)
            }

            OutlinedButton(
                onClick = {
                    shareManager.nearbyEngine.networkController.refreshWifiState()
                    isLocalConnected = shareManager.nearbyEngine.isLocalNetworkConnected()
                    if (!hasDiscoveryPermission) {
                        discoveryPermissionLauncher.launch(requiredDiscoveryPermissions)
                    } else {
                        shareManager.nearbyEngine.stopDiscovery()
                        shareManager.nearbyEngine.startDiscovery()
                    }
                },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("refresh_discovery_btn")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Refresh", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (!p2pStatus.isNullOrBlank()) {
            Text(
                text = p2pStatus.orEmpty(),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
        }

        if (!hasDiscoveryPermission) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Wifi,
                        contentDescription = null,
                        tint = primaryAccent,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = "Nearby Discovery Permission Required",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Allow Nearby Wi-Fi permission to find LinkUp devices automatically, or use Scan QR Code above.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        lineHeight = 16.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { discoveryPermissionLauncher.launch(requiredDiscoveryPermissions) },
                            colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("grant_nearby_permission_btn")
                        ) {
                            Text("Grant Permission", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(StoragePermissionHelper.createAppDetailsSettingsIntent(context))
                                }
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Settings", fontSize = 12.sp)
                        }
                    }
                }
            }
        } else {
            if (isDiscovering) {
                RadarScanAnimation(primaryAccent = primaryAccent)
            }

            if (discoveredPeers.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WifiTethering,
                            contentDescription = null,
                            tint = primaryAccent.copy(alpha = 0.7f),
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = if (isDiscovering) "Scanning Wi-Fi, Beacon & Wi-Fi Direct…" else "No nearby devices found",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Open LinkUp Share → Receive on the other phone, then tap Refresh or Scan QR Code.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            lineHeight = 16.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(discoveredPeers, key = { it.deviceId }) { peer ->
                        DiscoveredPeerRow(
                            peer = peer,
                            isDark = isDark,
                            primaryAccent = primaryAccent,
                            onClick = {
                                shareManager.initiateNearbyTransferToPeer(peer)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showQrScanner) {
        QrCodeScannerSheet(
            onQrScanned = { rawPayload ->
                showQrScanner = false
                val res = shareManager.connectWithQrPayload(rawPayload, sendImmediately = false)
                if (res.isFailure) {
                    qrConnectionError = res.exceptionOrNull()?.message ?: "Invalid pairing QR code."
                }
            },
            onDismiss = { showQrScanner = false }
        )
    }

    // Manual Direct IP + Optional Session PIN Dialog
    if (showManualIpDialog) {
        AlertDialog(
            onDismissRequest = { showManualIpDialog = false },
            title = { Text("Direct IP Connection", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter the IP address and 6-digit PIN shown on the receiver's screen:",
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = manualIpInput,
                        onValueChange = { manualIpInput = it },
                        label = { Text("Receiver IP Address") },
                        placeholder = { Text("192.168.43.1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = manualPinInput,
                        onValueChange = { manualPinInput = it },
                        label = { Text("Session PIN") },
                        placeholder = { Text("6-digit PIN") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = manualNameInput,
                        onValueChange = { manualNameInput = it },
                        label = { Text("Device Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (manualIpInput.isNotBlank()) {
                            val trimmed = manualIpInput.trim()
                            val parsed = QrPairingHelper.parsePairingPayload(trimmed)
                            if (parsed != null) {
                                shareManager.nearbyEngine.addManualPeer(
                                    ipAddress = parsed.ipAddress,
                                    name = manualNameInput.trim().ifBlank { parsed.deviceName },
                                    port = parsed.port,
                                    sessionPin = manualPinInput.trim().ifBlank { parsed.sessionPin }
                                )
                            } else {
                                shareManager.nearbyEngine.addManualPeer(
                                    ipAddress = trimmed,
                                    name = manualNameInput.trim(),
                                    sessionPin = manualPinInput.trim()
                                )
                            }
                            showManualIpDialog = false
                        }
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Add Device")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showManualIpDialog = false },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun DiscoveredPeerRow(
    peer: DiscoveredPeer,
    isDark: Boolean,
    primaryAccent: Color,
    onClick: () -> Unit
) {
    val isGolden = LocalIsGoldenTheme.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "peer_scale"
    )

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.8f else 0.92f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = {
                    ShareSoundManager.playSendStart()
                    onClick()
                }
            )
            .border(
                1.dp,
                if (isGolden) GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.6f) else Color(0xFFE2E8F0),
                RoundedCornerShape(14.dp)
            )
            .testTag("peer_item_${peer.ipAddress}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(primaryAccent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PhoneAndroid,
                    contentDescription = null,
                    tint = primaryAccent,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = peer.deviceName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    GlassmorphicBadge(
                        text = if (peer.isWifiDirect) "P2P" else "READY",
                        badgeColor = Color(0xFF10B981)
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (peer.isWifiDirect && peer.ipAddress.isBlank()) "Wi-Fi Direct peer"
                    else "${peer.ipAddress}:${peer.port} • ${peer.connectionMethod.label}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Button(
                onClick = {
                    ShareSoundManager.playSendStart()
                    onClick()
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = primaryAccent,
                    contentColor = if (isGolden) Color(0xFF111111) else Color.White
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.height(48.dp)
            ) {
                Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Send", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun RadarScanAnimation(primaryAccent: Color) {
    val infiniteTransition = rememberInfiniteTransition(label = "radar")
    val radiusRatio by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radius"
    )
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(60.dp)) {
            val maxRadius = size.minDimension / 2
            drawCircle(
                color = primaryAccent.copy(alpha = alpha),
                radius = maxRadius * radiusRatio,
                style = Stroke(width = 3.dp.toPx())
            )
            drawCircle(
                color = primaryAccent,
                radius = 6.dp.toPx()
            )
        }
    }
}
