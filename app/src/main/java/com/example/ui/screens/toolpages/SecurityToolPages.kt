package com.example.ui.screens.toolpages

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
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
import androidx.annotation.StringRes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.VaultManager
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.SecureVaultItem
import com.example.data.model.StorageDevice
import com.example.data.model.StorageSource
import com.example.data.processing.ArchiveInspection
import com.example.data.processing.FileUtilityEngine
import com.example.data.processing.ToolResult
import com.example.share.LinkUpShareManager
import com.example.share.model.FileManifestItem
import com.example.share.model.TransferState
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.GlassmorphicLabel
import com.example.ui.components.LocalAuthPromptDialog
import com.example.ui.components.LocalUnifiedShareHandler
import com.example.ui.components.StorageBreakdownDonutDashboard
import com.example.ui.components.ToolOutputBanner
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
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
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val unifiedShareHandler = LocalUnifiedShareHandler.current
    val baseRegularFiles = remember(allFiles) { allFiles.filter { !it.isDirectory } }
    val regularFiles = remember(baseRegularFiles, externalSearchQuery, externalTypeFilter) {
        baseRegularFiles.filter { UnifiedSearchMatcher.matchesFileItem(it, externalSearchQuery, externalTypeFilter) }
    }
    var selectedPaths by remember(baseRegularFiles) {
        mutableStateOf(baseRegularFiles.firstOrNull()?.let { setOf(it.path) } ?: emptySet())
    }
    var showQrSummary by remember { mutableStateOf(false) }

    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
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
        title = stringResource(R.string.sec_share_anything_title),
        subtitle = stringResource(R.string.sec_share_anything_subtitle),
        icon = Icons.Default.Share,
        iconBg = Color(0xFF3B82F6),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.sec_select_share_fmt, selectedList.size), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                GlassmorphicLabel(
                    text = if (showQrSummary) stringResource(R.string.sec_hide_qr) else stringResource(R.string.sec_manifest_qr),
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
                        Image(bitmap = qrBitmap.asImageBitmap(), contentDescription = stringResource(R.string.sec_manifest_qr), modifier = Modifier.size(130.dp))
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(stringResource(R.string.sec_qr_summary_fmt, selectedList.size, StorageDevice.formatBytes(selectedList.sumOf { it.sizeBytes })), fontSize = 11.sp)
                    }
                }
            }

            if (regularFiles.isEmpty() && (externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    UnifiedSearchEmptyState(
                        query = externalSearchQuery,
                        onClearSearch = if (externalSearchQuery.isNotBlank()) onClearExternalSearch else null,
                        testTag = "share_anything_search_empty_state"
                    )
                }
            } else {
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
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenNearbyShare, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.sec_nearby_wifi), fontSize = 11.sp)
                }
                OutlinedButton(onClick = onOpenProtectedShare, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.sec_encrypt_share), fontSize = 11.sp)
                }
            }

            Button(
                onClick = {
                    val handler = unifiedShareHandler
                    if (handler != null) {
                        handler(selectedList)
                    } else {
                        when (val res = ShareHelper.shareFiles(context, selectedList)) {
                            is ShareActionResult.Launched -> onShowMessage(res.message)
                            is ShareActionResult.Failure -> onShowMessage(res.error)
                        }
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
                Text(stringResource(R.string.sec_share_via_sheet_fmt, selectedList.size), fontWeight = FontWeight.Bold)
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
    val unifiedShareHandler = LocalUnifiedShareHandler.current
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
            onShowMessage(context.getString(R.string.sec_nearby_perm_denied))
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

    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    ToolPageLayout(
        title = stringResource(R.string.sec_nearby_title),
        subtitle = stringResource(R.string.sec_nearby_subtitle),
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
                            !hasWifiPerm -> stringResource(R.string.sec_nearby_perm_needed)
                            isDiscovering -> stringResource(R.string.sec_nearby_scanning_lan)
                            else -> stringResource(R.string.sec_nearby_discovery_paused)
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.sec_nearby_device_name_fmt, shareManager.nearbyEngine.deviceName),
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                }
            }

            if (regularFiles.isNotEmpty()) {
                selectedFile?.let { sf ->
                    Text(stringResource(R.string.sec_nearby_ready_send_fmt, sf.name, sf.formattedSize), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (transferState == TransferState.TRANSFERRING || transferState == TransferState.CONNECTING) {
                LinearProgressIndicator(
                    progress = { transferProgress.progressPercentage.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(stringResource(R.string.sec_nearby_peers_fmt, peers.size), fontSize = 14.sp, fontWeight = FontWeight.Bold)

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
                                text = stringResource(R.string.sec_nearby_no_peers),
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
                                            onShowMessage(context.getString(R.string.sec_nearby_no_readable_file))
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
                                            onShowMessage(context.getString(R.string.sec_nearby_sending_fmt, f.name, peer.deviceName))
                                        }
                                    },
                                    enabled = selectedFile != null,
                                    colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Text(stringResource(R.string.sec_nearby_send_btn), fontSize = 11.sp)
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
                            val handler = unifiedShareHandler
                            if (handler != null) {
                                handler(listOf(sf))
                            } else {
                                when (val res = ShareHelper.shareFiles(context, listOf(sf))) {
                                    is ShareActionResult.Launched -> onShowMessage(res.message)
                                    is ShareActionResult.Failure -> onShowMessage(res.error)
                                }
                            }
                        } ?: onShowMessage(context.getString(R.string.sec_nearby_no_file_share))
                    },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.sec_nearby_system_share), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                            !hasWifiPerm -> stringResource(R.string.sec_nearby_grant_wifi_perm)
                            isDiscovering -> stringResource(R.string.sec_nearby_stop_scan)
                            else -> stringResource(R.string.sec_nearby_scan_lan)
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

    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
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
            title = stringResource(R.string.sec_vault_auth_title),
            subtitle = stringResource(R.string.sec_vault_auth_sub),
            storedPinHash = vaultManager.getStoredPin(),
            isBiometricsEnabled = vaultManager.isAnyBiometricEnabled(),
            onPinCreated = { vaultManager.setPin(it) },
            onVerifyCredential = { vaultManager.verifyCredential(it) },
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
                    Text(stringResource(R.string.sec_vault_note_dialog_title), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.sec_vault_note_dialog_sub),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = newNoteTitle,
                        onValueChange = { newNoteTitle = it },
                        label = { Text(stringResource(R.string.sec_vault_note_title_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedTextField(
                        value = newNoteContent,
                        onValueChange = { newNoteContent = it },
                        label = { Text(stringResource(R.string.sec_vault_note_body_label)) },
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
                    Text(stringResource(R.string.sec_vault_encrypt_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddNoteDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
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
                    Text(viewingDecryptedItem?.title ?: stringResource(R.string.sec_vault_decrypted_fallback), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GlassmorphicBadge(text = stringResource(R.string.sec_vault_verified_badge), badgeColor = Color(0xFF10B981))
                        GlassmorphicBadge(text = viewingDecryptedItem?.category ?: stringResource(R.string.sec_vault_secure_fallback), badgeColor = primaryAccent)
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
                                Text(stringResource(R.string.sec_vault_decrypting), fontSize = 13.sp)
                            } else {
                                Text(
                                    text = decryptedContentText ?: stringResource(R.string.sec_vault_no_payload),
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
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }

    ToolPageLayout(
        title = stringResource(R.string.sec_vault_title),
        subtitle = stringResource(R.string.sec_vault_subtitle),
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
                        Text(stringResource(R.string.sec_vault_locked_title), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(
                            stringResource(R.string.sec_vault_locked_sub),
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
                            Text(stringResource(R.string.sec_vault_auth_unlock), fontWeight = FontWeight.Bold)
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
                            Text(stringResource(R.string.sec_vault_active_title), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(stringResource(R.string.sec_vault_active_sub_fmt, securedItems.size), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { isUnlocked = false }) {
                            Icon(Icons.Default.Lock, contentDescription = stringResource(R.string.sec_vault_lock_desc), tint = Color(0xFFEF4444))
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
                            text = stringResource(R.string.sec_vault_filter_all_fmt, securedItems.size),
                            isSelected = selectedCategoryFilter == 0,
                            accentColor = primaryAccent,
                            onClick = { selectedCategoryFilter = 0 }
                        )
                        GlassmorphicLabel(
                            text = stringResource(R.string.sec_vault_filter_notes_fmt, securedItems.count { it.itemType == "NOTE" }),
                            isSelected = selectedCategoryFilter == 1,
                            accentColor = primaryAccent,
                            onClick = { selectedCategoryFilter = 1 }
                        )
                        GlassmorphicLabel(
                            text = stringResource(R.string.sec_vault_filter_files_fmt, securedItems.count { it.itemType == "FILE" }),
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
                        Text(stringResource(R.string.sec_vault_add_note), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                            Text(stringResource(R.string.sec_vault_empty_cat), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(onClick = { showAddNoteDialog = true }, shape = RoundedCornerShape(10.dp)) {
                                Text(stringResource(R.string.sec_vault_create_note))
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
                                            Text(stringResource(R.string.sec_vault_decrypt_btn), fontSize = 11.sp, color = primaryAccent, fontWeight = FontWeight.Bold)
                                        }

                                        if (!isNote) {
                                            IconButton(onClick = { onRestore(item) }, modifier = Modifier.size(32.dp)) {
                                                Icon(Icons.Default.Restore, contentDescription = stringResource(R.string.sec_vault_restore_desc), tint = primaryAccent, modifier = Modifier.size(18.dp))
                                            }
                                        }

                                        IconButton(onClick = { onDelete(item) }, modifier = Modifier.size(32.dp)) {
                                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete), tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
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

// 4. APP LOCK PAGE (Biometrics-Only: Fingerprint or Face ID)
@Composable
fun AppLockPage(
    isAppLockEnabled: Boolean,
    isFingerprintEnabled: Boolean = false,
    isFaceEnabled: Boolean = false,
    autoLockTimeoutMs: Long = 0L,
    onToggleAppLock: (Boolean) -> Unit = {},
    onToggleFingerprint: (Boolean) -> Unit = {},
    onToggleFace: (Boolean) -> Unit = {},
    onAutoLockTimeoutChange: (Long) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bioCapabilities = remember(context) { com.example.util.BiometricAuthHelper.getHardwareCapabilities(context) }

    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    val timeoutOptions = listOf(
        0L to R.string.timeout_immediate,
        60_000L to R.string.timeout_1_min,
        300_000L to R.string.timeout_5_min,
        900_000L to R.string.timeout_15_min
    )

    ToolPageLayout(
        title = stringResource(R.string.sec_applock_title),
        subtitle = stringResource(R.string.sec_applock_subtitle),
        icon = Icons.Default.Security,
        iconBg = Color(0xFF8B5CF6),
        onBack = onBack,
        modifier = modifier
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("app_lock_page"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(stringResource(R.string.sec_applock_activate_title), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Text(
                                    text = when {
                                        isAppLockEnabled -> stringResource(R.string.sec_applock_status_locked)
                                        bioCapabilities.canUseAnyBiometric -> stringResource(R.string.sec_applock_status_ready)
                                        bioCapabilities.hasAnyHardware -> stringResource(R.string.sec_applock_status_enroll)
                                        else -> stringResource(R.string.sec_applock_status_no_hw)
                                    },
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = isAppLockEnabled,
                                onCheckedChange = { enable ->
                                    if (enable) {
                                        if (!bioCapabilities.canUseAnyBiometric) {
                                            val msg = if (bioCapabilities.hasAnyHardware) {
                                                context.getString(R.string.sec_applock_err_enroll)
                                            } else {
                                                context.getString(R.string.sec_applock_err_hw)
                                            }
                                            onShowMessage(msg)
                                        } else {
                                            if (!isFingerprintEnabled && !isFaceEnabled) {
                                                if (bioCapabilities.canUseFingerprint) onToggleFingerprint(true)
                                                if (bioCapabilities.canUseFace) onToggleFace(true)
                                            }
                                            onToggleAppLock(true)
                                        }
                                    } else {
                                        com.example.util.BiometricAuthHelper.authenticate(
                                            context = context,
                                            title = context.getString(R.string.sec_applock_deactivate_title),
                                            subtitle = context.getString(R.string.sec_applock_deactivate_sub),
                                            negativeButtonText = context.getString(R.string.action_cancel),
                                            onSuccess = {
                                                onToggleAppLock(false)
                                                onShowMessage(context.getString(R.string.sec_applock_deactivated))
                                            },
                                            onError = { err -> onShowMessage(err) },
                                            onCancel = { onShowMessage(context.getString(R.string.sec_applock_cancelled_msg)) }
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("app_lock_activate_switch")
                            )
                        }

                        if (!bioCapabilities.canUseAnyBiometric && bioCapabilities.hasAnyHardware) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(com.example.util.BiometricAuthHelper.createBiometricEnrollIntent())
                                    }.onFailure {
                                        onShowMessage(context.getString(R.string.sec_applock_open_sec_settings))
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("app_lock_enroll_biometrics_button")
                            ) {
                                Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.sec_applock_enroll_btn), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Hardware-gated Biometric Options (Fingerprint & Face ID only)
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(stringResource(R.string.sec_applock_biometric_unlock), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = primaryAccent)

                        if (bioCapabilities.hasFingerprintHardware) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("app_lock_fingerprint_row"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Fingerprint, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(22.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(stringResource(R.string.sec_applock_fp_title), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text(
                                            text = if (bioCapabilities.isBiometricEnrolled) stringResource(R.string.sec_applock_fp_ready)
                                            else stringResource(R.string.sec_applock_fp_enroll),
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (bioCapabilities.isBiometricEnrolled) {
                                    Switch(
                                        checked = isFingerprintEnabled,
                                        onCheckedChange = { enable ->
                                            if (isAppLockEnabled && !enable && !isFaceEnabled) {
                                                onShowMessage(context.getString(R.string.sec_applock_fp_keep_active))
                                            } else {
                                                onToggleFingerprint(enable)
                                            }
                                        },
                                        modifier = Modifier.testTag("app_lock_fingerprint_switch")
                                    )
                                } else {
                                    TextButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(com.example.util.BiometricAuthHelper.createBiometricEnrollIntent())
                                            }.onFailure {
                                                onShowMessage(context.getString(R.string.sec_applock_fp_open_settings))
                                            }
                                        },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text(stringResource(R.string.action_enroll))
                                    }
                                }
                            }
                        }

                        if (bioCapabilities.hasFaceHardware) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("app_lock_face_row"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Face, contentDescription = null, tint = primaryAccent, modifier = Modifier.size(22.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(stringResource(R.string.sec_applock_face_title), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text(
                                            text = if (bioCapabilities.isBiometricEnrolled) stringResource(R.string.sec_applock_face_ready)
                                            else stringResource(R.string.sec_applock_face_enroll),
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (bioCapabilities.isBiometricEnrolled) {
                                    Switch(
                                        checked = isFaceEnabled,
                                        onCheckedChange = { enable ->
                                            if (isAppLockEnabled && !enable && !isFingerprintEnabled) {
                                                onShowMessage(context.getString(R.string.sec_applock_fp_keep_active))
                                            } else {
                                                onToggleFace(enable)
                                            }
                                        },
                                        modifier = Modifier.testTag("app_lock_face_switch")
                                    )
                                } else {
                                    TextButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(com.example.util.BiometricAuthHelper.createBiometricEnrollIntent())
                                            }.onFailure {
                                                onShowMessage(context.getString(R.string.sec_applock_face_open_settings))
                                            }
                                        },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text(stringResource(R.string.action_enroll))
                                    }
                                }
                            }
                        }

                        if (!bioCapabilities.hasFingerprintHardware && !bioCapabilities.hasFaceHardware) {
                            Text(
                                text = stringResource(R.string.sec_applock_no_sensors),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("app_lock_no_biometrics_notice")
                            )
                        }
                    }
                }
            }

            // Auto-Lock Timing
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(stringResource(R.string.sec_applock_autolock_delay), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = primaryAccent)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            timeoutOptions.forEach { (ms, labelRes) ->
                                val selected = autoLockTimeoutMs == ms
                                FilterChip(
                                    selected = selected,
                                    onClick = { onAutoLockTimeoutChange(ms) },
                                    label = { Text(stringResource(labelRes), fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                }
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
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val baseRegularFiles = remember(allFiles) { allFiles.filter { !it.isDirectory } }
    val regularFiles = remember(baseRegularFiles, externalSearchQuery, externalTypeFilter) {
        baseRegularFiles.filter { UnifiedSearchMatcher.matchesFileItem(it, externalSearchQuery, externalTypeFilter) }
    }
    var selectedFile by remember(baseRegularFiles) { mutableStateOf(baseRegularFiles.firstOrNull()) }
    var passphrase by remember { mutableStateOf("") }
    var sha256Digest by remember { mutableStateOf<String?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val utilityEngine = remember { FileUtilityEngine() }
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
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
        title = stringResource(R.string.sec_transfer_title),
        subtitle = stringResource(R.string.sec_transfer_subtitle),
        icon = Icons.Default.Key,
        iconBg = Color(0xFF10B981),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = passphrase,
                onValueChange = { passphrase = it },
                label = { Text(stringResource(R.string.sec_transfer_passphrase_label)) },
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
                        Text(stringResource(R.string.sec_transfer_sha_label), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(sha, fontFamily = FontFamily.Monospace, fontSize = 10.sp, maxLines = 2)
                    }
                }
            }

            Text(stringResource(R.string.sec_transfer_select_fmt, regularFiles.size), fontSize = 13.sp, fontWeight = FontWeight.Bold)

            if (regularFiles.isEmpty() && (externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    UnifiedSearchEmptyState(
                        query = externalSearchQuery,
                        onClearSearch = if (externalSearchQuery.isNotBlank()) onClearExternalSearch else null,
                        testTag = "secure_transfer_search_empty_state"
                    )
                }
            } else {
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
                                if (isSel) Text(stringResource(R.string.status_ready), color = primaryAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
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
                        errorMsg = context.getString(R.string.sec_transfer_passphrase_short)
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
                            errorMsg = context.getString(R.string.sec_transfer_not_configured)
                        } else {
                            when (val res = handler(listOf(target), outName, passphrase)) {
                                is ToolResult.Success -> {
                                    val msg = context.getString(R.string.sec_transfer_created_fmt, res.data.archiveFile.name)
                                    successMsg = msg
                                    outputFile = res.outputFile ?: res.data.archiveFile
                                    onShowMessage(msg)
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
                    Text(stringResource(R.string.sec_transfer_encrypting), fontWeight = FontWeight.Bold)
                } else {
                    Text(stringResource(R.string.sec_transfer_btn), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// 6. HIDDEN ITEMS PAGE
private enum class HiddenItemsFilter(@StringRes val labelRes: Int) {
    ALL(R.string.common_all),
    FILES(R.string.sec_hidden_filter_files),
    FOLDERS(R.string.sec_hidden_filter_folders),
    IMAGES(R.string.category_images),
    VIDEOS(R.string.category_videos),
    DOCUMENTS(R.string.category_documents)
}

@Composable
fun HiddenFilesPage(
    hiddenRecords: List<com.example.data.local.HiddenItemRecord> = emptyList(),
    quickFolders: List<Pair<String, File>> = emptyList(),
    listSubdirectories: suspend (String) -> List<File> = { emptyList() },
    onCreateFolder: suspend (String, String) -> Boolean = { _, _ -> false },
    onOpenRecord: (com.example.data.local.HiddenItemRecord) -> Unit = {},
    onUnhideRecord: (com.example.data.local.HiddenItemRecord) -> Unit = {},
    onRenameRecord: (com.example.data.local.HiddenItemRecord, String) -> Unit = { _, _ -> },
    onMoveRecord: (com.example.data.local.HiddenItemRecord, File, Boolean) -> Unit = { _, _, _ -> },
    onShareRecord: (com.example.data.local.HiddenItemRecord) -> Unit = {},
    onDeleteRecord: (com.example.data.local.HiddenItemRecord) -> Unit = {},
    listFolderChildren: (com.example.data.local.HiddenItemRecord) -> List<FileItem> = { emptyList() },
    onBack: () -> Unit,
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    hasStoragePermission: Boolean = true,
    onRequestStoragePermission: () -> Unit = {},
    isScanning: Boolean = false,
    onScanHiddenItems: () -> Unit = {},
    isPremiumActive: Boolean = true,
    onOpenPremiumPaywall: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    var activeFilter by remember { mutableStateOf(HiddenItemsFilter.ALL) }

    var folderInspectRecord by remember { mutableStateOf<com.example.data.local.HiddenItemRecord?>(null) }
    var renameRecord by remember { mutableStateOf<com.example.data.local.HiddenItemRecord?>(null) }
    var renameText by remember { mutableStateOf("") }
    var moveRecord by remember { mutableStateOf<com.example.data.local.HiddenItemRecord?>(null) }
    var keepHiddenAfterMove by remember { mutableStateOf(false) }
    var showMovePicker by remember { mutableStateOf(false) }
    var deleteRecord by remember { mutableStateOf<com.example.data.local.HiddenItemRecord?>(null) }
    val (viewMode, setViewMode) = com.example.ui.components.rememberBrowseViewMode(
        com.example.ui.components.BrowseViewModePage.HIDDEN_ITEMS
    )

    LaunchedEffect(isPremiumActive) {
        if (!isPremiumActive) {
            folderInspectRecord = null
            renameRecord = null
            moveRecord = null
            showMovePicker = false
            deleteRecord = null
        }
    }

    LaunchedEffect(isPremiumActive, hasStoragePermission) {
        if (isPremiumActive && hasStoragePermission) {
            onScanHiddenItems()
        }
    }

    val filteredRecords = remember(hiddenRecords, externalSearchQuery, externalTypeFilter, activeFilter) {
        hiddenRecords.filter { rec ->
            val matchesFilter = when (activeFilter) {
                HiddenItemsFilter.ALL -> true
                HiddenItemsFilter.FILES -> !rec.isDirectory
                HiddenItemsFilter.FOLDERS -> rec.isDirectory
                HiddenItemsFilter.IMAGES -> !rec.isDirectory && rec.categoryName == FileCategory.IMAGES.name
                HiddenItemsFilter.VIDEOS -> !rec.isDirectory && rec.categoryName == FileCategory.VIDEOS.name
                HiddenItemsFilter.DOCUMENTS -> !rec.isDirectory &&
                    (rec.categoryName == FileCategory.DOCUMENTS.name || rec.categoryName == FileCategory.PDF.name)
            }
            val matchesUnifiedType = UnifiedSearchMatcher.matchesFileType(rec.toFileItem(), externalTypeFilter)
            val matchesSearch = UnifiedSearchMatcher.matchesAnyField(
                externalSearchQuery,
                rec.displayName,
                rec.originalPath,
                rec.itemTypeLabel
            )
            matchesFilter && matchesUnifiedType && matchesSearch
        }
    }

    folderInspectRecord?.let { folderRec ->
        val children = remember(folderRec.id, hiddenRecords) { listFolderChildren(folderRec) }
        AlertDialog(
            onDismissRequest = { folderInspectRecord = null },
            shape = RoundedCornerShape(20.dp),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Folder, contentDescription = null, tint = Color(0xFFF59E0B))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(folderRec.displayName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.sec_hidden_original_path_fmt, folderRec.originalPath),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (children.isEmpty()) {
                        Text(stringResource(R.string.sec_hidden_folder_empty), fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp))
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(children, key = { it.path }) { child ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (child.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                                        contentDescription = null,
                                        tint = if (child.isDirectory) Color(0xFFF59E0B) else primaryAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = child.name,
                                        fontSize = 13.sp,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!child.isDirectory) {
                                        Text(child.formattedSize, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        folderInspectRecord = null
                        onUnhideRecord(folderRec)
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(stringResource(R.string.sec_hidden_unhide_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = { folderInspectRecord = null }, modifier = Modifier.height(48.dp)) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }

    renameRecord?.let { rec ->
        AlertDialog(
            onDismissRequest = { renameRecord = null },
            shape = RoundedCornerShape(20.dp),
            title = { Text(stringResource(R.string.sec_hidden_rename_title), fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text(stringResource(R.string.common_name)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_hidden_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = renameText.trim()
                        renameRecord = null
                        if (trimmed.isNotEmpty()) {
                            onRenameRecord(rec, trimmed)
                        }
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(stringResource(R.string.file_action_rename))
                }
            },
            dismissButton = {
                TextButton(onClick = { renameRecord = null }, modifier = Modifier.height(48.dp)) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    moveRecord?.let { rec ->
        if (showMovePicker) {
            com.example.ui.components.FolderPickerDialog(
                title = stringResource(R.string.sec_hidden_choose_target),
                initialDir = File(rec.originalParentPath).takeIf { it.exists() && it.isDirectory }
                    ?: quickFolders.firstOrNull()?.second
                    ?: File("/"),
                quickFolders = quickFolders,
                listSubdirectories = listSubdirectories,
                onCreateFolder = onCreateFolder,
                onConfirm = { pickedDir ->
                    showMovePicker = false
                    moveRecord = null
                    onMoveRecord(rec, pickedDir, keepHiddenAfterMove)
                },
                onDismiss = {
                    showMovePicker = false
                    moveRecord = null
                }
            )
        } else {
            AlertDialog(
                onDismissRequest = { moveRecord = null },
                shape = RoundedCornerShape(20.dp),
                title = { Text(stringResource(R.string.sec_hidden_move_title_fmt, rec.displayName), fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.sec_hidden_move_prompt),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { keepHiddenAfterMove = !keepHiddenAfterMove }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = keepHiddenAfterMove,
                                onCheckedChange = { keepHiddenAfterMove = it }
                            )
                            Text(stringResource(R.string.sec_hidden_keep_hidden), fontSize = 13.sp)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { showMovePicker = true },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(stringResource(R.string.sec_hidden_choose_folder))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { moveRecord = null }, modifier = Modifier.height(48.dp)) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }
    }

    deleteRecord?.let { rec ->
        AlertDialog(
            onDismissRequest = { deleteRecord = null },
            shape = RoundedCornerShape(20.dp),
            title = { Text(stringResource(R.string.sec_hidden_delete_perm_title), fontWeight = FontWeight.Bold) },
            text = {
                Text(stringResource(R.string.sec_hidden_delete_perm_msg_fmt, rec.displayName))
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteRecord = null
                        onDeleteRecord(rec)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteRecord = null }, modifier = Modifier.height(48.dp)) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    ToolPageLayout(
        title = stringResource(R.string.sec_hidden_title),
        subtitle = if (!isPremiumActive) stringResource(R.string.sec_hidden_pro_required)
        else if (isScanning) stringResource(R.string.sec_hidden_scanning)
        else if (hiddenRecords.size == 1) stringResource(R.string.sec_hidden_count_one)
        else stringResource(R.string.sec_hidden_count_many, hiddenRecords.size),
        icon = Icons.Default.VisibilityOff,
        iconBg = Color(0xFF64748B),
        onBack = onBack,
        actions = {
            com.example.ui.components.ViewModeSwitchButton(
                currentMode = viewMode,
                onSelectMode = setViewMode,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                testTag = "hidden_files_view_mode_button"
            )
            IconButton(
                enabled = isPremiumActive && !isScanning,
                onClick = {
                    if (!isPremiumActive) {
                        onOpenPremiumPaywall()
                    } else if (!hasStoragePermission) {
                        onRequestStoragePermission()
                    } else {
                        onScanHiddenItems()
                    }
                },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("hidden_files_scan_button")
            ) {
                if (isScanning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = primaryAccent
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.sec_hidden_scan_desc),
                        tint = if (isPremiumActive) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .testTag("hidden_files_page"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!isPremiumActive) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF59E0B).copy(alpha = 0.14f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hidden_files_premium_locked_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_crown),
                            contentDescription = stringResource(R.string.explore_action_premium),
                            tint = Color(0xFFD97706),
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.sec_hidden_pro_card_title),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.sec_hidden_pro_card_desc),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = onOpenPremiumPaywall,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("hidden_files_upgrade_button")
                        ) {
                            Text(stringResource(R.string.explore_action_upgrade))
                        }
                    }
                }
            }

            if (isPremiumActive && !hasStoragePermission) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = primaryAccent.copy(alpha = 0.12f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hidden_files_permission_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = stringResource(R.string.sec_hidden_perm_title),
                            tint = primaryAccent,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.sec_hidden_perm_title),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.sec_hidden_perm_desc),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = onRequestStoragePermission,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("hidden_files_grant_permission_button")
                        ) {
                            Text(stringResource(R.string.action_grant))
                        }
                    }
                }
            }

            if (isScanning) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HiddenItemsFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = activeFilter == filter,
                        onClick = { activeFilter = filter },
                        label = { Text(stringResource(filter.labelRes), fontSize = 11.sp) }
                    )
                }
            }

            if (filteredRecords.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    if (hiddenRecords.isNotEmpty() && (externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL)) {
                        UnifiedSearchEmptyState(
                            query = externalSearchQuery,
                            onClearSearch = if (externalSearchQuery.isNotBlank()) onClearExternalSearch else null,
                            testTag = "hidden_files_search_empty_state"
                        )
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VisibilityOff,
                                contentDescription = null,
                                tint = Color.Gray,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = if (hiddenRecords.isEmpty()) stringResource(R.string.sec_hidden_empty_title) else stringResource(R.string.sec_hidden_empty_filtered),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (hiddenRecords.isEmpty() && isPremiumActive && hasStoragePermission && !isScanning) {
                                OutlinedButton(
                                    onClick = onScanHiddenItems,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("hidden_files_empty_scan_button")
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.sec_hidden_scan_device_btn))
                                }
                            }
                        }
                    }
                }
            } else if (viewMode == com.example.ui.components.BrowseViewMode.ICON) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    val columns = com.example.ui.components.responsiveIconGridColumns(maxWidth.value)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("hidden_items_grid"),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        gridItems(filteredRecords, key = { it.id }) { rec ->
                            var menuExpanded by remember { mutableStateOf(false) }
                            val isMedia = !rec.isDirectory &&
                                (rec.categoryName == FileCategory.IMAGES.name || rec.categoryName == FileCategory.VIDEOS.name)
                            val thumbModel: Any? = if (isMedia) File(rec.hiddenPath).takeIf { it.exists() } else null
                            Box {
                                com.example.ui.components.BrowseIconGridTile(
                                    title = rec.displayName,
                                    subtitle = "${rec.itemTypeLabel} • ${rec.formattedSize}",
                                    icon = if (rec.isDirectory) Icons.Default.Folder else Icons.Default.VisibilityOff,
                                    iconTint = if (rec.isDirectory) Color(0xFFF59E0B) else primaryAccent,
                                    isFolder = rec.isDirectory,
                                    isVideo = rec.categoryName == FileCategory.VIDEOS.name,
                                    thumbnailModel = thumbModel,
                                    accentColor = primaryAccent,
                                    testTag = "hidden_item_card_${rec.displayName}",
                                    onClick = {
                                        if (!isPremiumActive) onOpenPremiumPaywall()
                                        else if (rec.isDirectory) folderInspectRecord = rec
                                        else onOpenRecord(rec)
                                    },
                                    onMoreClick = if (isPremiumActive) {
                                        { menuExpanded = true }
                                    } else null
                                )
                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.file_action_open)) },
                                        leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            if (!isPremiumActive) onOpenPremiumPaywall()
                                            else if (rec.isDirectory) folderInspectRecord = rec
                                            else onOpenRecord(rec)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.sec_hidden_reveal_unhide)) },
                                        leadingIcon = { Icon(Icons.Default.Visibility, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            if (!isPremiumActive) onOpenPremiumPaywall()
                                            else onUnhideRecord(rec)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.file_action_rename)) },
                                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            renameText = rec.displayName
                                            renameRecord = rec
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.file_action_move)) },
                                        leadingIcon = { Icon(Icons.Default.DriveFileMove, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            keepHiddenAfterMove = false
                                            moveRecord = rec
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.file_action_share)) },
                                        leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onShareRecord(rec)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.sec_hidden_delete_perm_action), color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            deleteRecord = rec
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("hidden_items_list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredRecords, key = { it.id }) { rec ->
                        var menuExpanded by remember { mutableStateOf(false) }
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (!isPremiumActive) {
                                        onOpenPremiumPaywall()
                                    } else if (rec.isDirectory) {
                                        folderInspectRecord = rec
                                    } else {
                                        onOpenRecord(rec)
                                    }
                                }
                                .testTag("hidden_item_card_${rec.displayName}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            (if (rec.isDirectory) Color(0xFFF59E0B) else primaryAccent).copy(alpha = 0.14f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (rec.isDirectory) Icons.Default.Folder else Icons.Default.VisibilityOff,
                                        contentDescription = rec.displayName,
                                        tint = if (rec.isDirectory) Color(0xFFF59E0B) else primaryAccent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rec.displayName,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${rec.itemTypeLabel} • ${rec.formattedSize}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = primaryAccent
                                    )
                                    Text(
                                        text = rec.originalPath,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                IconButton(
                                    enabled = isPremiumActive,
                                    onClick = {
                                        if (!isPremiumActive) onOpenPremiumPaywall()
                                        else onUnhideRecord(rec)
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("unhide_item_button_${rec.displayName}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Visibility,
                                        contentDescription = stringResource(R.string.sec_hidden_unhide_named_desc, rec.displayName),
                                        tint = if (isPremiumActive) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Box {
                                    IconButton(
                                        enabled = isPremiumActive,
                                        onClick = {
                                            if (!isPremiumActive) onOpenPremiumPaywall()
                                            else menuExpanded = true
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more_actions))
                                    }
                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.file_action_open)) },
                                            leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                                            onClick = {
                                                menuExpanded = false
                                                if (!isPremiumActive) onOpenPremiumPaywall()
                                                else if (rec.isDirectory) folderInspectRecord = rec
                                                else onOpenRecord(rec)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.sec_hidden_reveal_unhide)) },
                                            leadingIcon = { Icon(Icons.Default.Visibility, contentDescription = null) },
                                            onClick = {
                                                menuExpanded = false
                                                if (!isPremiumActive) onOpenPremiumPaywall()
                                                else onUnhideRecord(rec)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.file_action_rename)) },
                                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                            onClick = {
                                                menuExpanded = false
                                                renameText = rec.displayName
                                                renameRecord = rec
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.file_action_move)) },
                                            leadingIcon = { Icon(Icons.Default.DriveFileMove, contentDescription = null) },
                                            onClick = {
                                                menuExpanded = false
                                                keepHiddenAfterMove = false
                                                moveRecord = rec
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.file_action_share)) },
                                            leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                            onClick = {
                                                menuExpanded = false
                                                onShareRecord(rec)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.sec_hidden_delete_perm_action), color = MaterialTheme.colorScheme.error) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            },
                                            onClick = {
                                                menuExpanded = false
                                                deleteRecord = rec
                                            }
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
}

// 7. STORAGE ANALYZER / MANAGEMENT PAGE
@Composable
fun StorageAnalyzerPage(
    breakdown: Map<FileCategory, Long>,
    storageDevice: StorageDevice?,
    onCleanCache: () -> Unit,
    onBack: () -> Unit,
    dashboardStats: com.example.data.model.StorageDashboardStats = com.example.data.model.StorageDashboardStats(),
    scanState: com.example.data.model.StorageScanState = com.example.data.model.StorageScanState(),
    onRescan: () -> Unit = {},
    managedSource: StorageSource = StorageSource.LOCAL,
    hasStoragePermission: Boolean = true,
    onRequestStoragePermission: () -> Unit = {},
    currentPath: String = "",
    files: List<FileItem> = emptyList(),
    onNavigateToFolder: (String) -> Unit = {},
    onNavigateUp: () -> Boolean = { false },
    onFileClick: (FileItem) -> Unit = {},
    onFileFavoriteToggle: (FileItem) -> Unit = {},
    onFileMoreClick: (FileItem) -> Unit = {},
    onCreateFolder: (String) -> Unit = {},
    onOpenFullBrowser: () -> Unit = {},
    cloudAccount: com.example.data.cloud.CloudAccount? = null,
    cloudBrowserState: com.example.data.cloud.CloudBrowserUiState = com.example.data.cloud.CloudBrowserUiState(),
    cloudTransfers: List<com.example.data.cloud.CloudTransferTask> = emptyList(),
    onNavigateIntoCloudFolder: (com.example.data.cloud.CloudFileItem) -> Unit = {},
    onNavigateBackCloudFolder: () -> Boolean = { false },
    onNavigateToCloudBreadcrumb: (Int) -> Unit = {},
    onRefreshCloudFolder: () -> Unit = {},
    onReconnectCloudAccount: (com.example.data.cloud.CloudAccount) -> Unit = {},
    onOpenCloudFile: (com.example.data.cloud.CloudFileItem) -> Unit = {},
    onDownloadCloudFile: (com.example.data.cloud.CloudFileItem) -> Unit = {},
    onShareCloudFile: (com.example.data.cloud.CloudFileItem) -> Unit = {},
    onUploadCloudUri: (String, android.net.Uri, String) -> Unit = { _, _, _ -> },
    onCreateCloudFolder: (String) -> Unit = {},
    onRenameCloudItem: (com.example.data.cloud.CloudFileItem, String) -> Unit = { _, _ -> },
    onMoveCloudItem: (com.example.data.cloud.CloudFileItem, String) -> Unit = { _, _ -> },
    onCopyCloudItem: (com.example.data.cloud.CloudFileItem, String) -> Unit = { _, _ -> },
    onDeleteCloudItem: (com.example.data.cloud.CloudFileItem) -> Unit = {},
    onListCloudSubfoldersForPicker: suspend (String, String) -> List<com.example.data.cloud.CloudFileItem> = { _, _ -> emptyList() },
    onCancelCloudTransfer: (String) -> Unit = {},
    onDismissCloudTransfer: (String) -> Unit = {},
    onOpenCloudHub: () -> Unit = {},
    externalSearchQuery: String = "",
    externalTypeFilter: com.example.ui.search.UnifiedSearchTypeFilter = com.example.ui.search.UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    StorageManagementScreen(
        managedSource = managedSource,
        breakdown = breakdown,
        storageDevice = storageDevice,
        onCleanCache = onCleanCache,
        onBack = onBack,
        dashboardStats = dashboardStats,
        scanState = scanState,
        onRescan = onRescan,
        hasStoragePermission = hasStoragePermission,
        onRequestStoragePermission = onRequestStoragePermission,
        currentPath = currentPath,
        files = files,
        onNavigateToFolder = onNavigateToFolder,
        onNavigateUp = onNavigateUp,
        onFileClick = onFileClick,
        onFileFavoriteToggle = onFileFavoriteToggle,
        onFileMoreClick = onFileMoreClick,
        onCreateFolder = onCreateFolder,
        onOpenFullBrowser = onOpenFullBrowser,
        cloudAccount = cloudAccount,
        cloudBrowserState = cloudBrowserState,
        cloudTransfers = cloudTransfers,
        onNavigateIntoCloudFolder = onNavigateIntoCloudFolder,
        onNavigateBackCloudFolder = onNavigateBackCloudFolder,
        onNavigateToCloudBreadcrumb = onNavigateToCloudBreadcrumb,
        onRefreshCloudFolder = onRefreshCloudFolder,
        onReconnectCloudAccount = onReconnectCloudAccount,
        onOpenCloudFile = onOpenCloudFile,
        onDownloadCloudFile = onDownloadCloudFile,
        onShareCloudFile = onShareCloudFile,
        onUploadCloudUri = onUploadCloudUri,
        onCreateCloudFolder = onCreateCloudFolder,
        onRenameCloudItem = onRenameCloudItem,
        onMoveCloudItem = onMoveCloudItem,
        onCopyCloudItem = onCopyCloudItem,
        onDeleteCloudItem = onDeleteCloudItem,
        onListCloudSubfoldersForPicker = onListCloudSubfoldersForPicker,
        onCancelCloudTransfer = onCancelCloudTransfer,
        onDismissCloudTransfer = onDismissCloudTransfer,
        onOpenCloudHub = onOpenCloudHub,
        externalSearchQuery = externalSearchQuery,
        externalTypeFilter = externalTypeFilter,
        onClearExternalSearch = onClearExternalSearch,
        modifier = modifier
    )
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
        title = stringResource(R.string.sec_large_cleaner_title),
        subtitle = stringResource(R.string.sec_large_cleaner_sub),
        icon = Icons.Default.DriveFileMove,
        iconBg = Color(0xFFF59E0B),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.sec_large_cleaner_count_fmt, filesList.size), fontSize = 14.sp, fontWeight = FontWeight.Bold)

            if (filesList.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.sec_large_cleaner_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete), tint = Color(0xFFEF4444))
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
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    ToolPageLayout(
        title = stringResource(R.string.sec_all_tools_title),
        subtitle = stringResource(R.string.sec_all_tools_sub),
        icon = Icons.Default.CleaningServices,
        iconBg = Color(0xFF3B82F6),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val tools = listOf(
                Triple(stringResource(R.string.sec_tool_dup_finder_title), stringResource(R.string.sec_tool_dup_finder_desc), onCleanDuplicates),
                Triple(stringResource(R.string.sec_tool_empty_folders_title), stringResource(R.string.sec_tool_empty_folders_desc), onCleanEmptyFolders),
                Triple(stringResource(R.string.sec_tool_batch_studio_title), stringResource(R.string.sec_tool_batch_studio_desc), onBatchRename),
                Triple(stringResource(R.string.sec_tool_checksum_title), stringResource(R.string.sec_tool_checksum_desc), onCalculateChecksum)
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
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    ToolPageLayout(
        title = stringResource(R.string.sec_adv_transfer_title),
        subtitle = stringResource(R.string.sec_adv_transfer_sub),
        icon = Icons.Default.Speed,
        iconBg = Color(0xFF3B82F6),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                Triple(stringResource(R.string.sec_adv_wifi_title), stringResource(R.string.sec_adv_wifi_desc), onOpenWifiTransfer),
                Triple(stringResource(R.string.sec_adv_radar_title), stringResource(R.string.sec_adv_radar_desc), onOpenNearbyDiscovery),
                Triple(stringResource(R.string.sec_adv_enc_zip_title), stringResource(R.string.sec_adv_enc_zip_desc), onOpenProtectedShare),
                Triple(stringResource(R.string.sec_adv_sys_share_title), stringResource(R.string.sec_adv_sys_share_desc), onOpenSystemShare)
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
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    ToolPageLayout(
        title = stringResource(R.string.sec_batch_ops_title),
        subtitle = stringResource(R.string.sec_batch_ops_sub),
        icon = Icons.Default.SwapHoriz,
        iconBg = Color(0xFF8B5CF6),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                Triple(stringResource(R.string.sec_batch_rename_title), stringResource(R.string.sec_batch_rename_desc), onOpenBatchStudio),
                Triple(stringResource(R.string.sec_batch_archive_title), stringResource(R.string.sec_batch_archive_desc), onOpenZipCompress),
                Triple(stringResource(R.string.sec_batch_dup_title), stringResource(R.string.sec_batch_dup_desc), onOpenDuplicateCleaner),
                Triple(stringResource(R.string.sec_batch_empty_title), stringResource(R.string.sec_batch_empty_desc), onCleanEmptyFolders)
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
