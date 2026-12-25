package com.example.ui.screens.premium.tools

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.share.LinkUpShareManager
import com.example.share.engine.FileIntegrityVerifier
import com.example.share.model.DiscoveredPeer
import com.example.share.model.FileManifestItem
import com.example.share.model.TransferState
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.LocalUnifiedShareHandler
import com.example.ui.components.ToolOutputBanner
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import com.example.util.ShareActionResult
import com.example.util.ShareHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class TransferDirection {
    SEND,
    RECEIVE
}

@Composable
fun PremiumWifiTransferScreen(
    allFiles: List<FileItem>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val unifiedShareHandler = LocalUnifiedShareHandler.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val shareManager = remember { LinkUpShareManager(context) }
    DisposableEffect(Unit) {
        onDispose { shareManager.cleanup() }
    }

    val discoveredPeers by shareManager.nearbyEngine.discoveredPeers.collectAsState()
    val isDiscovering by shareManager.nearbyEngine.isDiscovering.collectAsState()
    val isAdvertising by shareManager.nearbyEngine.isAdvertising.collectAsState()
    val transferState by shareManager.nearbyEngine.transferState.collectAsState()
    val transferProgress by shareManager.nearbyEngine.progress.collectAsState()
    val pendingIncoming by shareManager.nearbyEngine.pendingIncomingManifest.collectAsState()
    val transferHistory by shareManager.historyRepository.allTransfers.collectAsState(initial = emptyList())

    var direction by remember { mutableStateOf(TransferDirection.SEND) }
    var activePeer by remember { mutableStateOf<DiscoveredPeer?>(null) }
    val selectedFiles = remember { mutableStateListOf<FileItem>() }
    var isSendingPreparation by remember { mutableStateOf(false) }
    var statusError by remember { mutableStateOf<String?>(null) }
    var statusSuccess by remember { mutableStateOf<String?>(null) }

    val availableFiles = remember(allFiles) {
        allFiles.filter { !it.isDirectory && File(it.path).exists() }
    }

    val nearbyPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.NEARBY_WIFI_DEVICES
    } else {
        Manifest.permission.ACCESS_FINE_LOCATION
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (direction == TransferDirection.SEND) {
                shareManager.nearbyEngine.startDiscovery()
            } else {
                shareManager.nearbyEngine.startAdvertising()
            }
            onShowMessage("mDNS Wi-Fi peer service started")
        } else {
            statusError = "Nearby Wi-Fi permission denied. You can still share files via the Android System Share Sheet below."
            onShowMessage("Permission denied for local mDNS discovery.")
        }
    }

    fun startDiscoveryOrReceive(mode: TransferDirection) {
        statusError = null
        val granted = ContextCompat.checkSelfPermission(context, nearbyPermission) == PackageManager.PERMISSION_GRANTED
        if (granted || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            if (mode == TransferDirection.SEND) {
                shareManager.nearbyEngine.stopAdvertising()
                shareManager.nearbyEngine.startDiscovery()
            } else {
                shareManager.nearbyEngine.stopDiscovery()
                shareManager.nearbyEngine.startAdvertising()
            }
        } else {
            permissionLauncher.launch(nearbyPermission)
        }
    }

    ToolPageLayout(
        title = "Wi-Fi Transfer",
        icon = Icons.Default.WifiTethering,
        iconBg = Color(0xFF0284C7),
        subtitle = "Local mDNS peer discovery, socket transfer & SHA-256 verification",
        onBack = onBack,
        actions = {
            IconButton(
                onClick = {
                    if (isDiscovering) shareManager.nearbyEngine.stopDiscovery() else startDiscoveryOrReceive(TransferDirection.SEND)
                }
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Scan Peers", tint = primaryColor)
            }
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("premium_wifi_transfer_screen"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenSurface else if (isDark) Color(0xFF0F1E36) else Color(0xFFE2EDF8))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (direction == TransferDirection.SEND) primaryColor else Color.Transparent)
                            .clickable {
                                direction = TransferDirection.SEND
                                startDiscoveryOrReceive(TransferDirection.SEND)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Upload, contentDescription = null, tint = if (direction == TransferDirection.SEND) Color.White else primaryColor, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Send Files", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = if (direction == TransferDirection.SEND) Color.White else MaterialTheme.colorScheme.onSurface)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (direction == TransferDirection.RECEIVE) Color(0xFF10B981) else Color.Transparent)
                            .clickable {
                                direction = TransferDirection.RECEIVE
                                startDiscoveryOrReceive(TransferDirection.RECEIVE)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Download, contentDescription = null, tint = if (direction == TransferDirection.RECEIVE) Color.White else Color(0xFF10B981), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Receive Mode", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = if (direction == TransferDirection.RECEIVE) Color.White else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }

            if (statusSuccess != null || statusError != null) {
                item {
                    ToolOutputBanner(
                        successMessage = statusSuccess,
                        errorMessage = statusError,
                        outputFile = null,
                        onShowMessage = onShowMessage
                    )
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Devices, contentDescription = null, tint = primaryColor, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (direction == TransferDirection.RECEIVE) "Receiver Advertising Status" else "Discovered LAN Peers (${discoveredPeers.size})",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            GlassmorphicBadge(
                                text = when {
                                    isAdvertising -> "LISTENING"
                                    isDiscovering -> "SCANNING mDNS"
                                    else -> "IDLE"
                                },
                                badgeColor = if (isAdvertising || isDiscovering) Color(0xFF10B981) else primaryColor
                            )
                        }

                        if (direction == TransferDirection.RECEIVE) {
                            Text(
                                if (isAdvertising) "Device is broadcasting LinkUp receiver service over local Wi-Fi. Incoming transfer requests will appear automatically."
                                else "Tap 'Start Receiver' below to accept incoming files from another LinkUp device on this Wi-Fi network.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = {
                                    if (isAdvertising) shareManager.nearbyEngine.stopAdvertising()
                                    else startDiscoveryOrReceive(TransferDirection.RECEIVE)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = if (isAdvertising) Color(0xFFEF4444) else Color(0xFF10B981))
                            ) {
                                Text(if (isAdvertising) "Stop Listening" else "Start Receiver", fontWeight = FontWeight.Bold)
                            }
                        } else {
                            if (discoveredPeers.isEmpty()) {
                                Text(
                                    if (isDiscovering) "Scanning local Wi-Fi via NSD/mDNS for another device running LinkUp in Receive Mode..."
                                    else "Tap Scan Peers to search for LinkUp devices on the same Wi-Fi network, or share directly via System Share Sheet.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                discoveredPeers.forEach { peer ->
                                    val isSelected = activePeer?.deviceId == peer.deviceId
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSelected) primaryColor.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                            .border(1.dp, if (isSelected) primaryColor else Color.Transparent, RoundedCornerShape(12.dp))
                                            .clickable { activePeer = peer }
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Default.Wifi, contentDescription = null, tint = primaryColor, modifier = Modifier.size(20.dp))
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(peer.deviceName, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                                Text("${peer.ipAddress}:${peer.port} • ${peer.transportType}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        GlassmorphicBadge(text = if (isSelected) "SELECTED" else "SELECT", badgeColor = primaryColor)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (direction == TransferDirection.SEND) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Select Files to Transfer (${selectedFiles.size})", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                                Text(StorageDevice.formatBytes(selectedFiles.sumOf { it.sizeBytes }), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }

                            if (availableFiles.isEmpty()) {
                                Text("No accessible files available in index.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    availableFiles.take(15).forEach { file ->
                                        val isChecked = selectedFiles.any { it.path == file.path }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isChecked) primaryColor.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                                                .clickable {
                                                    if (isChecked) selectedFiles.removeAll { it.path == file.path }
                                                    else selectedFiles.add(file)
                                                }
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = isChecked,
                                                onCheckedChange = { c ->
                                                    if (c) selectedFiles.add(file) else selectedFiles.removeAll { it.path == file.path }
                                                }
                                            )
                                            Text(file.name, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(file.formattedSize, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }

                            val snapshot = transferProgress
                            if (transferState == TransferState.TRANSFERRING || transferState == TransferState.CONNECTING || transferState == TransferState.AWAITING_ACCEPTANCE) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(
                                            snapshot?.currentFileName ?: transferState.name.replace("_", " "),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = primaryColor
                                        )
                                        Text("${((snapshot?.progressPercentage ?: 0f) * 100).toInt()}%", fontSize = 11.sp)
                                    }
                                    LinearProgressIndicator(
                                        progress = { (snapshot?.progressPercentage ?: 0f).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                                        color = primaryColor
                                    )
                                    Button(
                                        onClick = { shareManager.nearbyEngine.cancelTransfer() },
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                                    ) {
                                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Cancel Transfer")
                                    }
                                }
                            } else {
                                if (transferState == TransferState.COMPLETED) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF10B981).copy(alpha = 0.15f))
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Socket transfer completed & SHA-256 verified", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
                                    }
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            val peer = activePeer
                                            if (peer == null) {
                                                statusError = "Select a discovered mDNS peer first, or use Android Share Sheet."
                                                return@Button
                                            }
                                            if (selectedFiles.isEmpty()) {
                                                statusError = "Select at least one file to transfer."
                                                return@Button
                                            }
                                            scope.launch {
                                                isSendingPreparation = true
                                                statusError = null
                                                statusSuccess = null
                                                val manifestItems = withContext(Dispatchers.IO) {
                                                    selectedFiles.mapNotNull { item ->
                                                        val f = File(item.path)
                                                        if (!f.exists() || !f.isFile) return@mapNotNull null
                                                        val sha = f.inputStream().use { FileIntegrityVerifier.calculateSha256(it) }
                                                        FileManifestItem(
                                                            fileId = item.id,
                                                            fileName = item.name,
                                                            declaredSizeBytes = f.length(),
                                                            mimeType = ShareHelper.resolveMimeType(f),
                                                            sha256Checksum = sha,
                                                            localUriString = ShareHelper.getShareUri(context, f)?.toString(),
                                                            localFilePath = f.absolutePath
                                                        )
                                                    }
                                                }
                                                isSendingPreparation = false
                                                if (manifestItems.isEmpty()) {
                                                    statusError = "Selected files are not readable on storage."
                                                } else {
                                                    shareManager.nearbyEngine.sendFilesToPeer(peer, manifestItems)
                                                    statusSuccess = "Initiated Wi-Fi transfer of ${manifestItems.size} file(s) to ${peer.deviceName}."
                                                }
                                            }
                                        },
                                        enabled = !isSendingPreparation && activePeer != null && selectedFiles.isNotEmpty(),
                                        modifier = Modifier.weight(1f).testTag("start_wifi_transfer_button"),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                                    ) {
                                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (isSendingPreparation) "Hashing..." else "Send to Peer", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            if (selectedFiles.isEmpty()) {
                                                statusError = "Select at least one file to share."
                                            } else {
                                                val handler = unifiedShareHandler
                                                if (handler != null) {
                                                    handler(selectedFiles.toList())
                                                } else {
                                                    when (val res = ShareHelper.shareFiles(context, selectedFiles.toList())) {
                                                        is ShareActionResult.Launched -> onShowMessage(res.message)
                                                        is ShareActionResult.Failure -> statusError = res.error
                                                    }
                                                }
                                            }
                                        },
                                        enabled = selectedFiles.isNotEmpty(),
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Share Sheet", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text("Recorded Transfer History (${transferHistory.size})", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }

            if (transferHistory.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "No Wi-Fi transfers recorded yet. Completed transfers are persisted in Room.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                items(transferHistory, key = { it.id }) { rec ->
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${rec.direction}: ${rec.fileNamesSummary}", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${rec.peerName} • ${StorageDevice.formatBytes(rec.totalBytes)} • ${rec.state}",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (rec.verifiedChecksum) {
                                Icon(Icons.Default.Security, contentDescription = "Verified", tint = Color(0xFF10B981), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    pendingIncoming?.let { manifest ->
        AlertDialog(
            onDismissRequest = { shareManager.nearbyEngine.rejectIncomingTransfer() },
            title = { Text("Incoming Wi-Fi Transfer", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("'${manifest.senderDeviceName}' wants to send ${manifest.items.size} file(s).")
                    Text("Total size: ${manifest.formattedTotalSize}", fontWeight = FontWeight.Bold, color = primaryColor)
                    manifest.items.take(5).forEach {
                        Text("• ${it.fileName} (${it.formattedSize})", fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { shareManager.nearbyEngine.acceptIncomingTransfer() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                ) {
                    Text("Accept & Receive")
                }
            },
            dismissButton = {
                TextButton(onClick = { shareManager.nearbyEngine.rejectIncomingTransfer() }) {
                    Text("Decline")
                }
            }
        )
    }
}
