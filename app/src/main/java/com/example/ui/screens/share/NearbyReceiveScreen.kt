package com.example.ui.screens.share

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.example.share.model.ConnectionMethod
import com.example.share.model.ConnectionStatus
import com.example.share.model.FileManifest
import com.example.share.model.ShareFormatters
import com.example.share.model.TransferState
import com.example.share.util.ShareSoundManager
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.GoldenPrimary
import com.example.ui.theme.GoldenDivider
import com.example.ui.theme.LightPrimaryBlue
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.LocalIsGoldenTheme
import com.example.util.ShareHelper
import kotlinx.coroutines.delay

@Composable
fun NearbyReceiveScreen(
    shareManager: LinkUpShareManager,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val isDark = LocalIsDarkTheme.current
    val isGolden = LocalIsGoldenTheme.current
    val primaryAccent = if (isGolden) GoldenPrimary else if (isDark) DarkElectricBlue else LightPrimaryBlue
    val cardBorder = if (isGolden) GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.6f) else Color(0xFFE2E8F0)

    val isAdvertising by shareManager.nearbyEngine.isAdvertising.collectAsState()
    val localIp by shareManager.localIp.collectAsState()
    val boundPort by shareManager.boundPort.collectAsState()
    val sessionPin by shareManager.sessionPin.collectAsState()
    val sessionExpiresAtMs by shareManager.sessionExpiresAtMs.collectAsState()
    val deviceName by shareManager.customDeviceName.collectAsState()
    val pendingManifest by shareManager.pendingIncomingManifest.collectAsState()
    val availableBytes by shareManager.incomingStorageAvailableBytes.collectAsState()
    val storageInsufficient by shareManager.incomingStorageInsufficient.collectAsState()
    val transferState by shareManager.nearbyState.collectAsState()
    val connectionStatus by shareManager.connectionStatus.collectAsState()
    val connectedPeer by shareManager.connectedPeer.collectAsState()
    val activeHotspot by shareManager.activeHotspot.collectAsState()
    val hotspotError by shareManager.hotspotError.collectAsState()
    val isStartingHotspot by shareManager.isStartingHotspot.collectAsState()
    val isLocalConnected = remember(localIp, activeHotspot) { shareManager.nearbyEngine.isLocalNetworkConnected() }
    val storageStatus = remember { LinkupStorageManager.ensureLinkupStructure(context) }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showManualHotspotDialog by remember { mutableStateOf(false) }
    var manualSsid by remember { mutableStateOf("") }
    var manualPassword by remember { mutableStateOf("") }

    LaunchedEffect(sessionExpiresAtMs) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val remainingSeconds = ((sessionExpiresAtMs - nowMs) / 1000L).coerceAtLeast(0L)
    val isQrExpired = sessionExpiresAtMs > 0L && remainingSeconds <= 0L

    val pairingUri = remember(localIp, boundPort, deviceName, sessionPin, sessionExpiresAtMs, activeHotspot) {
        shareManager.nearbyEngine.buildCurrentPairingUri(
            method = if (activeHotspot != null) ConnectionMethod.HOTSPOT else ConnectionMethod.QR_CODE
        )
    }
    val qrBitmap = remember(pairingUri, isAdvertising, isQrExpired) {
        if (isAdvertising && !isQrExpired) ShareHelper.generateQrCodeBitmap(pairingUri, 440) else null
    }

    LaunchedEffect(Unit) {
        shareManager.nearbyEngine.getLocalIpAddress()
        if (!isAdvertising) {
            shareManager.nearbyEngine.startAdvertising()
        }
    }

    LaunchedEffect(pendingManifest) {
        if (pendingManifest != null) {
            ShareSoundManager.playIncomingRequest()
        }
    }

    LaunchedEffect(transferState) {
        if (transferState == TransferState.TRANSFERRING || transferState == TransferState.VERIFYING) {
            shareManager.navigateTo(ShareScreenDestination.TRANSFER_PROGRESS)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .testTag("nearby_receive_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Connected status badge when paired
        if (connectionStatus == ConnectionStatus.CONNECTED_SUCCESSFULLY && connectedPeer != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF10B981).copy(alpha = 0.16f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFF10B981).copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(22.dp))
                    Column {
                        Text("CONNECTED SUCCESSFULLY", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF10B981))
                        Text("Paired with ${connectedPeer?.deviceName.orEmpty()}. Waiting for files…", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Offline Wi-Fi notice if neither Wi-Fi nor Hotspot active
        if (!isLocalConnected && activeHotspot == null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFF59E0B).copy(alpha = 0.14f),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.WifiOff, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(20.dp))
                    Text(
                        text = "Connect to Wi-Fi or turn on a Hotspot below so the sender can reach you offline.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        lineHeight = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { shareManager.nearbyEngine.networkController.openWifiSystemControl() },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Wi-Fi", fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B))
                    }
                }
            }
        }

        // QR Code & Device Discovery Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.85f else 0.94f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.PhoneAndroid,
                        contentDescription = null,
                        tint = primaryAccent,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = deviceName,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassmorphicBadge(
                        text = when {
                            isQrExpired -> "SESSION EXPIRED"
                            isAdvertising -> "READY TO RECEIVE"
                            else -> "RECEIVER PAUSED"
                        },
                        badgeColor = when {
                            isQrExpired -> Color(0xFFF59E0B)
                            isAdvertising -> Color(0xFF10B981)
                            else -> Color(0xFFEF4444)
                        }
                    )
                    if (isAdvertising && !isQrExpired) {
                        val m = remainingSeconds / 60L
                        val s = remainingSeconds % 60L
                        Text(
                            text = "Expires ${m}:${String.format("%02d", s)}",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (qrBitmap != null && isAdvertising && !isQrExpired) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                        tonalElevation = 2.dp,
                        modifier = Modifier
                            .padding(vertical = 4.dp)
                            .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(16.dp))
                            .testTag("receive_qr_code")
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Receive pairing QR code",
                            modifier = Modifier
                                .size(210.dp)
                                .padding(12.dp)
                        )
                    }
                } else {
                    ReceivingPulseRadar(isAdvertising = isAdvertising && !isQrExpired, primaryAccent = primaryAccent)
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "IP: $localIp:$boundPort • PIN: $sessionPin",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryAccent
                    )
                    IconButton(
                        onClick = { shareManager.nearbyEngine.regenerateSessionCredentials() },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("refresh_qr_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh QR code and session PIN",
                            tint = primaryAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = if (isGolden) GoldenPrimary else Color(0xFFF59E0B),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Saved in ${storageStatus.displayPath}/Received • Folder structure preserved",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 15.sp
                    )
                }

                Button(
                    onClick = {
                        if (isAdvertising) shareManager.nearbyEngine.stopAdvertising()
                        else shareManager.nearbyEngine.startAdvertising()
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isAdvertising) Color(0xFFEF4444) else primaryAccent,
                        contentColor = if (!isAdvertising && isGolden) Color(0xFF111111) else Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("toggle_advertising_btn")
                ) {
                    Icon(
                        imageVector = if (isAdvertising) Icons.Default.Stop else Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isAdvertising) "Stop Receiving" else "Start Receiving",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Mobile Hotspot Connection Card (real LocalOnlyHotspot + honest Settings fallback)
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.78f else 0.92f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
                .testTag("hotspot_host_card")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.WifiTethering, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(20.dp))
                    Text("Mobile Hotspot Mode", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }

                val currentHotspot = activeHotspot
                if (currentHotspot != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF10B981).copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("SSID: ${currentHotspot.ssid}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Password: ${currentHotspot.passphrase.ifBlank { "(Open)" }}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { clipboard.setText(AnnotatedString(currentHotspot.passphrase)) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy hotspot password", modifier = Modifier.size(16.dp))
                                }
                            }
                            Text(
                                "Credentials are embedded in the QR code above.",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { shareManager.nearbyEngine.stopHotspotHost() },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Stop Hotspot", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                    }
                } else {
                    Text(
                        "No Wi-Fi router? Start a local hotspot so the sender can scan your QR code and connect directly.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 15.sp
                    )
                    val curHotspotErr = hotspotError
                    if (!curHotspotErr.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFEF4444).copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = curHotspotErr,
                                fontSize = 11.sp,
                                color = Color(0xFFEF4444),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { shareManager.nearbyEngine.startHotspotHost() },
                            enabled = !isStartingHotspot,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = primaryAccent,
                                contentColor = if (isGolden) Color(0xFF111111) else Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("start_hotspot_btn")
                        ) {
                            Text(
                                if (isStartingHotspot) "Starting…" else "Start Hotspot",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(
                            onClick = { shareManager.nearbyEngine.networkController.openHotspotSystemSettings() },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("open_hotspot_settings_btn")
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Settings", fontSize = 11.sp)
                        }
                    }
                    TextButton(
                        onClick = { showManualHotspotDialog = true },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Already turned on Hotspot? Enter SSID/password for QR", fontSize = 11.sp, color = primaryAccent)
                    }
                }
            }
        }

        // Security Notice
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.6f else 0.78f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = Color(0xFF10B981),
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "End-to-end AES-256-GCM encrypted. You can deselect individual files before accepting, and corrupted files are never saved.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 15.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (showManualHotspotDialog) {
        AlertDialog(
            onDismissRequest = { showManualHotspotDialog = false },
            title = { Text("Hotspot QR Credentials", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter the hotspot name and password currently active on this phone so LinkUp encodes them into your QR code:", fontSize = 12.sp)
                    OutlinedTextField(
                        value = manualSsid,
                        onValueChange = { manualSsid = it },
                        label = { Text("Hotspot Name (SSID)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = manualPassword,
                        onValueChange = { manualPassword = it },
                        label = { Text("Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        shareManager.nearbyEngine.networkController.setManualHotspotCredentials(manualSsid, manualPassword)
                        showManualHotspotDialog = false
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Update QR")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showManualHotspotDialog = false },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Explicit User Acceptance Modal with per-file selection & storage space check
    val activeManifest = pendingManifest
    if (activeManifest != null) {
        IncomingManifestAcceptanceModal(
            manifest = activeManifest,
            availableStorageBytes = availableBytes,
            isStorageInsufficient = storageInsufficient,
            isDark = isDark,
            primaryAccent = primaryAccent,
            onAcceptSelected = { selectedIds ->
                shareManager.nearbyEngine.acceptIncomingTransfer(selectedIds)
            },
            onReject = { shareManager.nearbyEngine.rejectIncomingTransfer() }
        )
    }
}

@Composable
fun IncomingManifestAcceptanceModal(
    manifest: FileManifest,
    isDark: Boolean,
    primaryAccent: Color,
    onAccept: () -> Unit,
    onReject: () -> Unit
) {
    IncomingManifestAcceptanceModal(
        manifest = manifest,
        availableStorageBytes = -1L,
        isStorageInsufficient = false,
        isDark = isDark,
        primaryAccent = primaryAccent,
        onAcceptSelected = { onAccept() },
        onReject = onReject
    )
}

@Composable
fun IncomingManifestAcceptanceModal(
    manifest: FileManifest,
    availableStorageBytes: Long,
    isStorageInsufficient: Boolean,
    isDark: Boolean,
    primaryAccent: Color,
    onAcceptSelected: (Set<String>) -> Unit,
    onReject: () -> Unit
) {
    val selectedState = remember(manifest.transferId) {
        mutableStateMapOf<String, Boolean>().apply {
            manifest.items.forEach { put(it.fileId, true) }
        }
    }
    val selectedItems = manifest.items.filter { selectedState[it.fileId] == true }
    val selectedTotalBytes = selectedItems.sumOf { it.declaredSizeBytes }
    val insufficientForSelected = availableStorageBytes >= 0L &&
        selectedTotalBytes + (5L * 1024L * 1024L) >= availableStorageBytes &&
        selectedTotalBytes > 0L

    AlertDialog(
        onDismissRequest = onReject,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = null,
                    tint = primaryAccent,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Incoming Transfer Request", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "From: ${manifest.senderDeviceName}",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Selected: ${selectedItems.size} of ${manifest.items.size} files • ${ShareFormatters.formatBytes(selectedTotalBytes)}",
                    fontSize = 12.sp,
                    color = primaryAccent,
                    fontWeight = FontWeight.Bold
                )

                if (availableStorageBytes >= 0L) {
                    Text(
                        text = "Free storage: ${ShareFormatters.formatBytes(availableStorageBytes)}",
                        fontSize = 11.sp,
                        color = if (insufficientForSelected || isStorageInsufficient) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (insufficientForSelected) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFFEF4444).copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp))
                            Text(
                                "Insufficient storage! Uncheck some files or free up space.",
                                fontSize = 11.sp,
                                color = Color(0xFFEF4444)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Text("Uncheck any file you don't want to receive:", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                ) {
                    items(manifest.items, key = { it.fileId }) { item ->
                        val checked = selectedState[item.fileId] == true
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedState[item.fileId] = !checked }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { selectedState[item.fileId] = it },
                                colors = CheckboxDefaults.colors(checkedColor = primaryAccent),
                                modifier = Modifier.testTag("incoming_file_checkbox_${item.fileId}")
                            )
                            Icon(
                                imageVector = Icons.Default.InsertDriveFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayPath,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.formattedSize,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAcceptSelected(selectedItems.map { it.fileId }.toSet()) },
                enabled = selectedItems.isNotEmpty() && !insufficientForSelected,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("accept_incoming_btn")
            ) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Accept (${selectedItems.size})")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onReject,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("reject_incoming_btn")
            ) {
                Icon(Icons.Default.Close, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Decline", color = Color(0xFFEF4444))
            }
        }
    )
}

@Composable
fun ReceivingPulseRadar(isAdvertising: Boolean, primaryAccent: Color) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scale"
    )
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.7f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "alpha"
    )

    Box(
        modifier = Modifier
            .size(110.dp)
            .padding(top = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isAdvertising) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = (size.minDimension / 2) * scale
                drawCircle(
                    color = Color(0xFF10B981).copy(alpha = alpha),
                    radius = radius,
                    style = Stroke(width = 3.dp.toPx())
                )
            }
        }

        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(if (isAdvertising) Color(0xFF10B981).copy(alpha = 0.18f) else Color.Gray.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Download,
                contentDescription = null,
                tint = if (isAdvertising) Color(0xFF10B981) else Color.Gray,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}
