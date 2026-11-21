package com.example.ui.screens.toolpages

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.local.VaultManager
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.SecureVaultItem
import com.example.data.model.StorageDevice
import com.example.data.processing.ArchiveInspection
import com.example.data.processing.FileUtilityEngine
import com.example.data.processing.ToolResult
import com.example.share.LinkUpShareManager
import com.example.share.model.FileManifestItem
import com.example.share.model.TransferState
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.GlassmorphicLabel
import com.example.ui.components.LocalAuthPromptDialog
import com.example.ui.components.StorageBreakdownDonutDashboard
import com.example.ui.components.ToolOutputBanner
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import com.example.util.ShareActionResult
import com.example.util.ShareHelper
import kotlinx.coroutines.launch
import java.io.File

// 1. SHARE ANYTHING PAGE
@Composable
fun ShareAnythingPage(
    allFiles: List<FileItem>,
    onBack: () -> Unit,
    onOpenNearbyShare: () -> Unit = {},
    onOpenProtectedShare: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val regularFiles = remember(allFiles) { allFiles.filter { !it.isDirectory } }
    var selectedPaths by remember(regularFiles) {
        mutableStateOf(regularFiles.firstOrNull()?.let { setOf(it.path) } ?: emptySet())
    }
    var showQrSummary by remember { mutableStateOf(false) }

    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    val selectedList = regularFiles.filter { it.path in selectedPaths }
    val qrBitmap = remember(showQrSummary, selectedList) {
        if (!showQrSummary || selectedList.isEmpty()) null
        else {
            val payload = selectedList.joinToString("\n") { "${it.name} (${it.formattedSize})" }
            ShareHelper.generateQrCodeBitmap("LinkUp Share Manifest:\n$payload")
        }
    }

    ToolPageLayout(
        title = "Share Anything",
        subtitle = "Android Share Sheet via FileProvider & Nearby P2P",
        icon = Icons.Default.Share,
        iconBg = Color(0xFF3B82F6),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Select Files to Share (${selectedList.size}):", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                GlassmorphicLabel(
                    text = if (showQrSummary) "Hide QR" else "Manifest QR",
                    isSelected = showQrSummary,
                    accentColor = primaryAccent,
                    onClick = { showQrSummary = !showQrSummary }
                )
            }

            if (qrBitmap != null) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(bitmap = qrBitmap.asImageBitmap(), contentDescription = "Manifest QR", modifier = Modifier.size(130.dp))
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("${selectedList.size} file(s) • ${StorageDevice.formatBytes(selectedList.sumOf { it.sizeBytes })}", fontSize = 11.sp)
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(regularFiles, key = { it.path }) { file ->
                    val isSel = file.path in selectedPaths
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSel) primaryAccent.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedPaths = if (isSel) selectedPaths - file.path else selectedPaths + file.path
                            }
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = isSel,
                                onCheckedChange = { checked ->
                                    selectedPaths = if (checked) selectedPaths + file.path else selectedPaths - file.path
                                }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(file.formattedSize, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenNearbyShare, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Nearby Wi-Fi", fontSize = 11.sp)
                }
                OutlinedButton(onClick = onOpenProtectedShare, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Encrypt & Share", fontSize = 11.sp)
                }
            }

            Button(
                onClick = {
                    when (val res = ShareHelper.shareFiles(context, selectedList)) {
                        is ShareActionResult.Launched -> onShowMessage(res.message)
                        is ShareActionResult.Failure -> onShowMessage(res.error)
                    }
                },
                enabled = selectedList.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Share ${selectedList.size} File(s) via System Sheet", fontWeight = FontWeight.Bold)
            }
        }
    }
}

// 2. NEARBY DEVICES PAGE (Real mDNS / NSD Discovery)
@Composable
fun NearbyDevicesPage(
    allFiles: List<FileItem> = emptyList(),
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val shareManager = remember { LinkUpShareManager(context) }
    val peers by shareManager.nearbyEngine.discoveredPeers.collectAsState()
    val isDiscovering by shareManager.nearbyEngine.isDiscovering.collectAsState()
    val transferState by shareManager.nearbyState.collectAsState()
    val transferProgress by shareManager.nearbyProgress.collectAsState()

    val regularFiles = remember(allFiles) { allFiles.filter { !it.isDirectory } }
    var selectedFile by remember(regularFiles) { mutableStateOf(regularFiles.firstOrNull()) }

    val requiredPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }
    var hasWifiPerm by remember {
        mutableStateOf(
            requiredPermissions.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasWifiPerm = results.values.all { it }
        if (hasWifiPerm) {
            shareManager.nearbyEngine.startDiscovery()
        } else {
            onShowMessage("Nearby Wi-Fi / Location permission denied. System Share Sheet remains available.")
        }
    }

    LaunchedEffect(hasWifiPerm) {
        if (hasWifiPerm) {
            shareManager.nearbyEngine.startDiscovery()
        }
    }

    DisposableEffect(Unit) {
        onDispose { shareManager.cleanup() }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "radarPulse")
    val pulseRadius by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse"
    )

    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    ToolPageLayout(
        title = "Nearby Devices",
        subtitle = "Real mDNS (_linkupshare._tcp) local network discovery",
        icon = Icons.Default.Devices,
        iconBg = Color(0xFF3B82F6),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(155.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF0F172A))
                    .border(1.dp, primaryAccent.copy(alpha = 0.3f), RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (isDiscovering) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawCircle(
                            color = primaryAccent.copy(alpha = (1f - pulseRadius).coerceIn(0f, 0.4f)),
                            radius = size.minDimension / 2 * pulseRadius
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(12.dp)) {
                    Icon(Icons.Default.Devices, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(38.dp))
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = when {
                            !hasWifiPerm -> "Wi-Fi Discovery Permission Needed"
                            isDiscovering -> "Scanning LAN via NSD (_linkupshare._tcp)..."
                            else -> "Discovery Paused"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Device Name: ${shareManager.nearbyEngine.deviceName}",
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                }
            }

            if (regularFiles.isNotEmpty()) {
                selectedFile?.let { sf ->
                    Text("Ready to send: ${sf.name} (${sf.formattedSize})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (transferState == TransferState.TRANSFERRING || transferState == TransferState.CONNECTING) {
                LinearProgressIndicator(
                    progress = { transferProgress.progressPercentage.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text("Discovered Nearby Peers (${peers.size}):", fontSize = 14.sp, fontWeight = FontWeight.Bold)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (peers.isEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No LinkUp peers found on the same Wi-Fi network yet. Open Receive Nearby on another device, or use Android System Share Sheet below.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    items(peers, key = { it.deviceId }) { peer ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Devices, contentDescription = null, tint = primaryAccent)
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(peer.deviceName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text("${peer.ipAddress}:${peer.port}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Button(
                                    onClick = {
                                        val target = selectedFile
                                        if (target == null || !File(target.path).exists()) {
                                            onShowMessage("No readable local file selected to send.")
                                        } else {
                                            val f = File(target.path)
                                            val manifest = listOf(
                                                FileManifestItem(
                                                    fileId = target.id,
                                                    fileName = f.name,
                                                    declaredSizeBytes = f.length(),
                                                    mimeType = target.mimeType,
                                                    localFilePath = f.absolutePath
                                                )
                                            )
                                            shareManager.nearbyEngine.sendFilesToPeer(peer, manifest)
                                            onShowMessage("Sending ${f.name} to ${peer.deviceName}...")
                                        }
                                    },
                                    enabled = selectedFile != null,
                                    colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Text("Send", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        selectedFile?.let { sf ->
                            when (val res = ShareHelper.shareFiles(context, listOf(sf))) {
                                is ShareActionResult.Launched -> onShowMessage(res.message)
                                is ShareActionResult.Failure -> onShowMessage(res.error)
                            }
                        } ?: onShowMessage("No file available to share.")
                    },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("System Share", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        if (!hasWifiPerm) {
                            permLauncher.launch(requiredPermissions)
                        } else if (isDiscovering) {
                            shareManager.nearbyEngine.stopDiscovery()
                        } else {
                            shareManager.nearbyEngine.startDiscovery()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(
                        text = when {
                            !hasWifiPerm -> "Grant Wi-Fi Perm"
                            isDiscovering -> "Stop Scan"
                            else -> "Scan LAN"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

// 3. PRIVATE VAULT PAGE
@Composable
fun PrivateVaultPage(
    vaultManager: VaultManager,
    securedItems: List<SecureVaultItem>,
    onSaveNote: (String, String) -> Unit,
    onDelete: (SecureVaultItem) -> Unit,
    onRestore: (SecureVaultItem) -> Unit,
    onDecryptNote: suspend (SecureVaultItem) -> String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isUnlocked by remember { mutableStateOf(false) }
    var showAuthPrompt by remember { mutableStateOf(true) }
    var selectedCategoryFilter by remember { mutableIntStateOf(0) }
    var showAddNoteDialog by remember { mutableStateOf(false) }
    var newNoteTitle by remember { mutableStateOf("") }
    var newNoteContent by remember { mutableStateOf("") }
    var viewingDecryptedItem by remember { mutableStateOf<SecureVaultItem?>(null) }
    var decryptedContentText by remember { mutableStateOf<String?>(null) }
    var isDecrypting by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    val filteredItems = remember(securedItems, selectedCategoryFilter) {
        when (selectedCategoryFilter) {
            1 -> securedItems.filter { it.itemType == "NOTE" }
            2 -> securedItems.filter { it.itemType == "FILE" }
            else -> securedItems
        }
    }

    if (showAuthPrompt && !isUnlocked) {
        LocalAuthPromptDialog(
            title = "Hardware Vault Authentication",
            subtitle = "Authenticate to decrypt sensitive files & notes in encrypted Room table",
            storedPinHash = vaultManager.getStoredPin(),
            isBiometricsEnabled = vaultManager.isBiometricsEnabled(),
            onSuccess = {
                isUnlocked = true
                showAuthPrompt = false
            },
            onDismiss = {
                showAuthPrompt = false
                if (!isUnlocked) onBack()
            }
        )
    }

    if (showAddNoteDialog) {
        AlertDialog(
            onDismissRequest = { showAddNoteDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Secure Confidential Note", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Stored in encrypted Room table secured_vault_items using AES-256-GCM.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newNoteTitle,
                        onValueChange = { newNoteTitle = it },
                        label = { Text("Note Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedTextField(
                        value = newNoteContent,
                        onValueChange = { newNoteContent = it },
                        label = { Text("Confidential Body / Credentials") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp),
                        shape = RoundedCornerShape(10.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newNoteTitle.isNotBlank() && newNoteContent.isNotBlank()) {
                            onSaveNote(newNoteTitle.trim(), newNoteContent.trim())
                            newNoteTitle = ""
                            newNoteContent = ""
                            showAddNoteDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Encrypt & Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddNoteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (viewingDecryptedItem != null) {
        AlertDialog(
            onDismissRequest = {
                viewingDecryptedItem = null
                decryptedContentText = null
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.LockOpen, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(viewingDecryptedItem?.title ?: "Decrypted Record", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GlassmorphicBadge(text = "AES-256-GCM Verified", badgeColor = Color(0xFF10B981))
                        GlassmorphicBadge(text = viewingDecryptedItem?.category ?: "SECURE", badgeColor = primaryAccent)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .padding(top = 4.dp)
                    ) {
                        Box(modifier = Modifier.padding(12.dp)) {
                            if (isDecrypting) {
                                Text("Decrypting payload with AES-256 key...", fontSize = 13.sp)
                            } else {
                                Text(
                                    text = decryptedContentText ?: "No payload content",
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewingDecryptedItem = null
                    decryptedContentText = null
                }) {
                    Text("Close")
                }
            }
        )
    }

    ToolPageLayout(
        title = "Private Vault",
        subtitle = "Encrypted Room Table • AES-256-GCM",
        icon = Icons.Default.Lock,
        iconBg = Color(0xFFEF4444),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!isUnlocked) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444).copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(36.dp))
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Text("Encrypted Room Database Table", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Secured with AES-256-GCM encryption & local authentication prompt flow",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        Button(
                            onClick = { showAuthPrompt = true },
                            colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(0.75f).height(48.dp)
                        ) {
                            Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Authenticate to Unlock", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF10B981).copy(alpha = 0.12f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF10B981).copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.LockOpen, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(22.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Database Decrypted & Active", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Room Table: secured_vault_items (${securedItems.size} items)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { isUnlocked = false }) {
                            Icon(Icons.Default.Lock, contentDescription = "Lock Vault", tint = Color(0xFFEF4444))
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GlassmorphicLabel(
                            text = "All (${securedItems.size})",
                            isSelected = selectedCategoryFilter == 0,
                            accentColor = primaryAccent,
                            onClick = { selectedCategoryFilter = 0 }
                        )
                        GlassmorphicLabel(
                            text = "Notes (${securedItems.count { it.itemType == "NOTE" }})",
                            isSelected = selectedCategoryFilter == 1,
                            accentColor = primaryAccent,
                            onClick = { selectedCategoryFilter = 1 }
                        )
                        GlassmorphicLabel(
                            text = "Files (${securedItems.count { it.itemType == "FILE" }})",
                            isSelected = selectedCategoryFilter == 2,
                            accentColor = primaryAccent,
                            onClick = { selectedCategoryFilter = 2 }
                        )
                    }

                    Button(
                        onClick = { showAddNoteDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Note", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (filteredItems.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("No encrypted records in this category", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(onClick = { showAddNoteDialog = true }, shape = RoundedCornerShape(10.dp)) {
                                Text("Create Encrypted Note")
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredItems, key = { it.id }) { item ->
                            val isNote = item.itemType == "NOTE"
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        coroutineScope.launch {
                                            isDecrypting = true
                                            viewingDecryptedItem = item
                                            decryptedContentText = onDecryptNote(item)
                                            isDecrypting = false
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isNote) Color(0xFF0284C7).copy(alpha = 0.15f) else Color(0xFFEF4444).copy(alpha = 0.15f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isNote) Icons.Default.Description else Icons.Default.InsertDriveFile,
                                            contentDescription = null,
                                            tint = if (isNote) Color(0xFF0284C7) else Color(0xFFEF4444),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(10.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            GlassmorphicBadge(text = "AES-256", badgeColor = Color(0xFF10B981))
                                            GlassmorphicBadge(text = item.category, badgeColor = primaryAccent)
                                            GlassmorphicBadge(text = item.formattedSize, badgeColor = Color(0xFF8B5CF6))
                                        }
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Button(
                                            onClick = {
                                                coroutineScope.launch {
                                                    isDecrypting = true
                                                    viewingDecryptedItem = item
                                                    decryptedContentText = onDecryptNote(item)
                                                    isDecrypting = false
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = primaryAccent.copy(alpha = 0.15f)),
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Text("Decrypt", fontSize = 11.sp, color = primaryAccent, fontWeight = FontWeight.Bold)
                                        }

                                        if (!isNote) {
                                            IconButton(onClick = { onRestore(item) }, modifier = Modifier.size(32.dp)) {
                                                Icon(Icons.Default.Restore, contentDescription = "Restore", tint = primaryAccent, modifier = Modifier.size(18.dp))
                                            }
                                        }

                                        IconButton(onClick = { onDelete(item) }, modifier = Modifier.size(32.dp)) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// 4. APP LOCK PAGE
@Composable
fun AppLockPage(
    isAppLockEnabled: Boolean,
    isBiometricsEnabled: Boolean,
    onSaveSettings: (Boolean, Boolean, String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var appLockOn by remember { mutableStateOf(isAppLockEnabled) }
    var biometricsOn by remember { mutableStateOf(isBiometricsEnabled) }
    var pinCode by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    ToolPageLayout(
        title = "App Lock",
        subtitle = "Biometrics & Master Security PIN",
        icon = Icons.Default.Security,
        iconBg = Color(0xFF8B5CF6),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Enable App Lock", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Require authentication to unlock protected screens", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = appLockOn, onCheckedChange = { appLockOn = it })
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Biometric Authentication", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Unlock using Android BiometricPrompt", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = biometricsOn, onCheckedChange = { biometricsOn = it })
                    }

                    OutlinedTextField(
                        value = pinCode,
                        onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) pinCode = it },
                        label = { Text("New 4-6 Digit Master PIN") },
                        placeholder = { Text("Enter 4-6 digits to update PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }

            statusText?.let {
                Text(
                    text = it,
                    color = if (isError) Color(0xFFEF4444) else primaryAccent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = {
                    if (pinCode.isNotEmpty() && pinCode.length < 4) {
                        isError = true
                        statusText = "PIN must be 4 to 6 digits."
                    } else {
                        isError = false
                        onSaveSettings(appLockOn, biometricsOn, pinCode)
                        statusText = "App Lock settings saved successfully!"
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Save Security Preferences", fontWeight = FontWeight.Bold)
            }
        }
    }
}

// 5. SECURE TRANSFER PAGE (Real AES-256 ZIP encryption + SHA-256 + Share Sheet)
@Composable
fun SecureTransferPage(
    allFiles: List<FileItem>,
    onCreateEncryptedArchive: (suspend (List<FileItem>, String, String?) -> ToolResult<ArchiveInspection>)? = null,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val regularFiles = remember(allFiles) { allFiles.filter { !it.isDirectory } }
    var selectedFile by remember(regularFiles) { mutableStateOf(regularFiles.firstOrNull()) }
    var passphrase by remember { mutableStateOf("") }
    var sha256Digest by remember { mutableStateOf<String?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    val scope = rememberCoroutineScope()
    val utilityEngine = remember { FileUtilityEngine() }
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    LaunchedEffect(selectedFile) {
        val sf = selectedFile
        sha256Digest = if (sf != null && File(sf.path).exists()) {
            when (val info = utilityEngine.inspectForDeveloper(File(sf.path))) {
                is ToolResult.Success -> info.data.sha256
                is ToolResult.Error -> null
            }
        } else null
    }

    ToolPageLayout(
        title = "Secure Transfer",
        subtitle = "AES-256 Encrypted ZIP + SHA-256 Verification",
        icon = Icons.Default.Key,
        iconBg = Color(0xFF10B981),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = passphrase,
                onValueChange = { passphrase = it },
                label = { Text("Encryption Passphrase (min 4 chars)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            sha256Digest?.let { sha ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Source SHA-256 Checksum:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(sha, fontFamily = FontFamily.Monospace, fontSize = 10.sp, maxLines = 2)
                    }
                }
            }

            Text("Select File to Encrypt & Package (${regularFiles.size}):", fontSize = 13.sp, fontWeight = FontWeight.Bold)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(regularFiles, key = { it.path }) { file ->
                    val isSel = file.path == selectedFile?.path
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSel) primaryAccent.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedFile = file }
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Key, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(file.formattedSize, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (isSel) Text("Ready", color = primaryAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (successMsg != null || errorMsg != null) {
                ToolOutputBanner(successMsg, errorMsg, outputFile, onShowMessage)
            }

            Button(
                onClick = {
                    val target = selectedFile ?: return@Button
                    if (passphrase.length < 4) {
                        errorMsg = "Enter an encryption passphrase of at least 4 characters."
                        return@Button
                    }
                    scope.launch {
                        isProcessing = true
                        successMsg = null
                        errorMsg = null
                        outputFile = null
                        val outName = "${File(target.path).nameWithoutExtension}_Encrypted.zip"
                        val handler = onCreateEncryptedArchive
                        if (handler == null) {
                            errorMsg = "Encrypted packager is not configured."
                        } else {
                            when (val res = handler(listOf(target), outName, passphrase)) {
                                is ToolResult.Success -> {
                                    successMsg = "Created AES-256 protected archive ${res.data.archiveFile.name}"
                                    outputFile = res.outputFile ?: res.data.archiveFile
                                    onShowMessage(successMsg!!)
                                }
                                is ToolResult.Error -> errorMsg = res.message
                            }
                        }
                        isProcessing = false
                    }
                },
                enabled = selectedFile != null && !isProcessing,
                colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Encrypting...", fontWeight = FontWeight.Bold)
                } else {
                    Text("Encrypt & Ready to Share", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// 6. HIDDEN FILES PAGE
@Composable
fun HiddenFilesPage(
    hiddenFiles: List<FileItem> = emptyList(),
    showHidden: Boolean = false,
    onToggleShowHidden: (Boolean) -> Unit = {},
    onFileClick: (FileItem) -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    ToolPageLayout(
        title = "Hidden Files Manager",
        subtitle = "Dotfiles & Hidden System Folders",
        icon = Icons.Default.VisibilityOff,
        iconBg = Color(0xFF64748B),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Show Hidden Files Everywhere", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("Display dotfiles and hidden folders in browser lists", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = showHidden, onCheckedChange = onToggleShowHidden)
                }
            }

            Text("Detected Hidden Files & Folders (${hiddenFiles.size}):", fontSize = 14.sp, fontWeight = FontWeight.Bold)

            if (hiddenFiles.isEmpty()) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.VisibilityOff, contentDescription = null, tint = Color.Gray, modifier = Modifier.size(36.dp))
                        Text("No hidden files indexed", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Grant All Files Access or run a rescan to discover dotfiles in accessible directories.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(hiddenFiles, key = { it.id }) { item ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onFileClick(item) }
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (item.isDirectory) Icons.Default.Folder else Icons.Default.VisibilityOff,
                                    contentDescription = item.name,
                                    tint = primaryAccent,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${item.formattedSize} • ${item.parentDirectory.ifEmpty { item.path }}",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// 7. STORAGE ANALYZER PAGE
@Composable
fun StorageAnalyzerPage(
    breakdown: Map<FileCategory, Long>,
    storageDevice: StorageDevice?,
    onCleanCache: () -> Unit,
    onBack: () -> Unit,
    dashboardStats: com.example.data.model.StorageDashboardStats = com.example.data.model.StorageDashboardStats(),
    scanState: com.example.data.model.StorageScanState = com.example.data.model.StorageScanState(),
    onRescan: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    val orderedCategories = listOf(
        Triple(FileCategory.IMAGES, "Images", Color(0xFF10B981)),
        Triple(FileCategory.VIDEOS, "Videos", Color(0xFF8B5CF6)),
        Triple(FileCategory.AUDIO, "Audio", Color(0xFFF59E0B)),
        Triple(FileCategory.DOCUMENTS, "Documents", Color(0xFF0284C7)),
        Triple(FileCategory.PDF, "PDF", Color(0xFFEF4444)),
        Triple(FileCategory.APK, "APK", Color(0xFF84CC16)),
        Triple(FileCategory.ARCHIVES, "Archives", Color(0xFFEC4899)),
        Triple(FileCategory.APPLICATIONS, "Applications", Color(0xFF6366F1)),
        Triple(FileCategory.DOWNLOADS, "Downloads", Color(0xFF14B8A6)),
        Triple(FileCategory.OTHER, "Other Files", Color(0xFF64748B))
    )
    val totalIndexed = dashboardStats.totalIndexedBytes.coerceAtLeast(breakdown.values.sum()).coerceAtLeast(1L)

    ToolPageLayout(
        title = "Storage Dashboard",
        subtitle = "Capacity, Indexed Files & Category Usage",
        icon = Icons.Default.PieChart,
        iconBg = Color(0xFF3B82F6),
        onBack = onBack,
        actions = {
            IconButton(onClick = onRescan) {
                Icon(Icons.Default.Refresh, contentDescription = "Rescan Storage", tint = primaryAccent)
            }
        },
        modifier = modifier
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (scanState.isScanning) {
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = primaryAccent.copy(alpha = 0.10f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(scanState.statusMessage, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = primaryAccent)
                                Text("${scanState.discoveredFilesCount} files • ${scanState.discoveredFoldersCount} folders", fontSize = 11.sp)
                            }
                            LinearProgressIndicator(
                                progress = { scanState.progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = primaryAccent
                            )
                        }
                    }
                }
            }

            item {
                StorageBreakdownDonutDashboard(
                    breakdown = breakdown,
                    storageDevice = storageDevice,
                    dashboardStats = dashboardStats,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Storage Usage by Category", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${dashboardStats.totalFilesCount} files • ${dashboardStats.totalFoldersCount} folders",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        orderedCategories.forEach { (cat, label, color) ->
                            val bytes = breakdown[cat] ?: 0L
                            val count = dashboardStats.categoryCounts[cat] ?: 0
                            val fraction = (bytes.toFloat() / totalIndexed.toFloat()).coerceIn(0f, 1f)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(color))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("$label ($count)", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    }
                                    Text(
                                        StorageDevice.formatBytes(bytes),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                                    color = color,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onRescan,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Rescan", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onCleanCache,
                        colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clean Cache", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// 8. LARGE FILES PAGE
@Composable
fun LargeFilesPage(
    largeFiles: List<FileItem>,
    onDelete: (FileItem) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var filesList by remember(largeFiles) { mutableStateOf(largeFiles) }

    ToolPageLayout(
        title = "Large Files Cleaner",
        subtitle = "Free space by removing large items",
        icon = Icons.Default.DriveFileMove,
        iconBg = Color(0xFFF59E0B),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Large files (${filesList.size} found):", fontSize = 14.sp, fontWeight = FontWeight.Bold)

            if (filesList.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("No large files consuming extra space.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filesList, key = { it.path }) { file ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.DriveFileMove, contentDescription = null, tint = Color(0xFFF59E0B))
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(file.formattedSize, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = {
                                    onDelete(file)
                                    filesList = filesList - file
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFEF4444))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// 9. ALL TOOLS HUB PAGE
@Composable
fun AllToolsHubPage(
    onCleanDuplicates: () -> Unit,
    onCleanEmptyFolders: () -> Unit,
    onBatchRename: () -> Unit,
    onCalculateChecksum: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    ToolPageLayout(
        title = "All Files Tools",
        subtitle = "System utilities & file maintenance",
        icon = Icons.Default.CleaningServices,
        iconBg = Color(0xFF3B82F6),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val tools = listOf(
                Triple("Duplicate File Finder", "Scan SHA-256 hashes across storage to locate exact duplicates", onCleanDuplicates),
                Triple("Clean Empty Folders", "Remove empty directories in accessible storage", onCleanEmptyFolders),
                Triple("Batch File Studio", "Preview & apply bulk renames, moves, and category organization", onBatchRename),
                Triple("File Checksum & Integrity Inspector", "Compute SHA-256, SHA-1 & MD5 cryptographic digests", onCalculateChecksum)
            )

            tools.forEach { (tTitle, tDesc, tAction) ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { tAction() }
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CleaningServices, contentDescription = null, tint = primaryAccent)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tTitle, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(tDesc, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

// 10. ADVANCED TRANSFER PAGE (Interactive Launcher into Real Transfer Engines)
@Composable
fun AdvancedTransferPage(
    onOpenNearbyDiscovery: () -> Unit = {},
    onOpenProtectedShare: () -> Unit = {},
    onOpenSystemShare: () -> Unit = {},
    onOpenWifiTransfer: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    ToolPageLayout(
        title = "Advanced Transfer",
        subtitle = "Launch functional local P2P, encrypted packaging & share tools",
        icon = Icons.Default.Speed,
        iconBg = Color(0xFF3B82F6),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                Triple("LinkUp Wi-Fi / LAN Transfer", "Send & receive files over local TCP sockets + mDNS peer discovery", onOpenWifiTransfer),
                Triple("Nearby LAN Device Radar", "Scan _linkupshare._tcp peers on your current Wi-Fi network", onOpenNearbyDiscovery),
                Triple("Encrypted ZIP Share & QR", "Bundle files with AES-256 encryption and share via Android Share Sheet", onOpenProtectedShare),
                Triple("Android System Share Sheet", "Share individual or multiple files via FileProvider URIs", onOpenSystemShare)
            ).forEach { (name, desc, action) ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth().clickable { action() }
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Speed, contentDescription = null, tint = primaryAccent)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(desc, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

// 11. BATCH OPERATIONS PAGE (Interactive Launcher into Real Batch Processors)
@Composable
fun BatchOperationsPage(
    onOpenBatchStudio: () -> Unit = {},
    onOpenZipCompress: () -> Unit = {},
    onOpenDuplicateCleaner: () -> Unit = {},
    onCleanEmptyFolders: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    ToolPageLayout(
        title = "Batch Operations",
        subtitle = "Execute real multi-file rename, move, ZIP & cleanup tasks",
        icon = Icons.Default.SwapHoriz,
        iconBg = Color(0xFF8B5CF6),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                Triple("Batch Rename, Move & Organize", "Pattern rename, sequential numbering, batch copy/move, and category sort", onOpenBatchStudio),
                Triple("Batch Archive Bundler", "Compress multiple files or folders into a DEFLATE / AES-256 ZIP archive", onOpenZipCompress),
                Triple("Batch Exact Duplicate Cleaner", "Identify SHA-256 duplicate groups and delete selected copies safely", onOpenDuplicateCleaner),
                Triple("Clean Empty Directories", "Scan and remove empty directories across accessible shared storage", onCleanEmptyFolders)
            ).forEach { (name, desc, action) ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth().clickable { action() }
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = primaryAccent)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(desc, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
