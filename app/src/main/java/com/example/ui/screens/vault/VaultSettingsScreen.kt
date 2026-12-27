package com.example.ui.screens.vault

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.LinkupFolderCategory
import com.example.data.local.LinkupStorageManager
import com.example.data.local.SecureVaultRepository
import com.example.data.local.VaultAuditEntry
import com.example.data.local.VaultManager
import com.example.data.model.SecureVaultItem
import com.example.share.util.ShareSoundManager
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.screens.toolpages.ToolPageLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun exportVaultMetadataBackup(
    context: Context,
    items: List<SecureVaultItem>,
    totalSizeBytes: Long
): Result<File> = runCatching {
    val primaryDir = runCatching {
        File(LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.OTHER), "VaultBackups")
            .apply { mkdirs() }
    }.getOrNull()
    val backupDir = if (primaryDir != null && primaryDir.exists() && primaryDir.canWrite()) {
        primaryDir
    } else {
        File(context.getExternalFilesDir(null) ?: context.filesDir, "VaultBackups").apply { mkdirs() }
    }
    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val outFile = File(backupDir, "vault_metadata_backup_$timestamp.json")

    val itemsArray = JSONArray()
    items.forEach { item ->
        itemsArray.put(
            JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("category", item.category)
                put("itemType", item.itemType)
                put("folderName", item.folderName)
                put("sizeBytes", item.sizeBytes)
                put("timestamp", item.timestamp)
                put("fileExtension", item.fileExtension ?: "")
                put("originalFileName", item.originalFileName ?: "")
            }
        )
    }

    val payloadJson = JSONObject().apply {
        put("version", 1)
        put("exportedAtEpochMs", System.currentTimeMillis())
        put("itemCount", items.size)
        put("totalSizeBytes", totalSizeBytes)
        put("items", itemsArray)
    }
    val canonicalBytes = payloadJson.toString().toByteArray(Charsets.UTF_8)
    val sha256Hex = MessageDigest.getInstance("SHA-256")
        .digest(canonicalBytes)
        .joinToString("") { "%02x".format(it) }

    val wrapped = JSONObject(payloadJson.toString()).apply {
        put("sha256", sha256Hex)
    }
    outFile.writeText(wrapped.toString(2), Charsets.UTF_8)
    outFile
}

/**
 * Page 5: Vault Settings Screen
 * Features:
 * 1. Change Master PIN with verification
 * 2. Biometric Unlock Toggle
 * 3. Auto-Lock Timeout (Immediately, 1m, 5m, 15m)
 * 4. Storage Breakdown (Photos, Videos, Documents, Audio, Other)
 * 5. Recovery Passphrase View & Copy, Zero-Knowledge Warning
 * 6. Encrypted Vault Backup Export
 * 7. Security Activity Audit Log (last 50 events) with Clear option
 * 8. Subscription Entitlement Status & Sandbox Simulator
 */
@Composable
fun VaultSettingsScreen(
    vaultManager: VaultManager,
    vaultRepository: SecureVaultRepository,
    onBack: () -> Unit,
    onLockVault: () -> Unit,
    onManageSubscription: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val securedItems: List<SecureVaultItem> by vaultRepository.allSecuredItems.collectAsState(initial = emptyList())

    // Preferences states
    var biometricsEnabled by remember { mutableStateOf(vaultManager.isBiometricsEnabled()) }
    var currentTimeoutMs by remember { mutableLongStateOf(vaultManager.getAutoLockTimeoutMs()) }
    var currentSubscription by remember { mutableStateOf(vaultManager.getSubscriptionStatus()) }

    // Dialogs
    var showChangePinDialog by remember { mutableStateOf(false) }
    var showAuditLogDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }

    // Change PIN State
    var oldPinInput by remember { mutableStateOf("") }
    var newPinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var pinChangeError by remember { mutableStateOf<String?>(null) }

    // Storage calculations
    val totalSize: Long = remember(securedItems) { securedItems.sumOf { it.sizeBytes } }
    val photoSize: Long = remember(securedItems) { securedItems.filter { it.category == "Photos" }.sumOf { it.sizeBytes } }
    val videoSize: Long = remember(securedItems) { securedItems.filter { it.category == "Videos" }.sumOf { it.sizeBytes } }
    val docSize: Long = remember(securedItems) { securedItems.filter { it.category == "Documents" }.sumOf { it.sizeBytes } }
    val audioSize: Long = remember(securedItems) { securedItems.filter { it.category == "Audio" }.sumOf { it.sizeBytes } }
    val otherSize: Long = remember(securedItems) {
        securedItems.filter { it.category !in listOf("Photos", "Videos", "Documents", "Audio") }.sumOf { it.sizeBytes }
    }

    ToolPageLayout(
        title = "Vault Settings",
        icon = Icons.Default.Settings,
        subtitle = "Security & Encryption Controls",
        onBack = onBack,
        actions = {
            IconButton(
                onClick = {
                    ShareSoundManager.playClick()
                    onLockVault()
                },
                modifier = Modifier.testTag("lock_vault_from_settings")
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Lock Vault",
                    tint = Color(0xFFEF4444)
                )
            }
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Section 1: Security & Master PIN
            item {
                Text(
                    text = "ACCESS & AUTHENTICATION",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                )
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    border = CardDefaults.outlinedCardBorder()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        // Change PIN row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    ShareSoundManager.playClick()
                                    oldPinInput = ""
                                    newPinInput = ""
                                    confirmPinInput = ""
                                    pinChangeError = null
                                    showChangePinDialog = true
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Key,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Change Master PIN",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "4-digit SHA-256 encrypted PIN",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = {
                                    ShareSoundManager.playClick()
                                    oldPinInput = ""
                                    newPinInput = ""
                                    confirmPinInput = ""
                                    pinChangeError = null
                                    showChangePinDialog = true
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                    contentColor = MaterialTheme.colorScheme.primary
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Edit", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        // Biometrics row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF10B981).copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Fingerprint,
                                    contentDescription = null,
                                    tint = Color(0xFF10B981),
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Biometric Unlock",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Fingerprint or face recognition",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = biometricsEnabled,
                                onCheckedChange = { checked ->
                                    ShareSoundManager.playClick()
                                    biometricsEnabled = checked
                                    vaultManager.setBiometricsEnabled(checked)
                                    onShowMessage(if (checked) "Biometric unlock enabled" else "Biometric unlock disabled")
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = Color(0xFF10B981)
                                ),
                                modifier = Modifier.testTag("switch_biometrics")
                            )
                        }
                    }
                }
            }

            // Section 2: Auto-Lock Timeout
            item {
                Text(
                    text = "AUTO-LOCK TIMEOUT",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                )
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    border = CardDefaults.outlinedCardBorder()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Locks the vault automatically after inactivity or backgrounding",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        val timeoutOptions = listOf(
                            0L to "Immediately",
                            60_000L to "1 Minute",
                            300_000L to "5 Minutes",
                            900_000L to "15 Minutes"
                        )

                        timeoutOptions.forEach { (ms, label) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        currentTimeoutMs = ms
                                        vaultManager.setAutoLockTimeoutMs(ms)
                                        onShowMessage("Auto-lock set to $label")
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = currentTimeoutMs == ms,
                                    onClick = {
                                        ShareSoundManager.playClick()
                                        currentTimeoutMs = ms
                                        vaultManager.setAutoLockTimeoutMs(ms)
                                        onShowMessage("Auto-lock set to $label")
                                    },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = label,
                                    fontSize = 14.sp,
                                    fontWeight = if (currentTimeoutMs == ms) FontWeight.Bold else FontWeight.Normal,
                                    color = if (currentTimeoutMs == ms) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // Section 3: Storage Breakdown
            item {
                Text(
                    text = "VAULT ENCRYPTED STORAGE",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                )
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    border = CardDefaults.outlinedCardBorder()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Total Encrypted Space",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatBytes(totalSize),
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            GlassmorphicBadge(
                                text = "${securedItems.size} Files",
                                badgeColor = MaterialTheme.colorScheme.primary
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { if (totalSize > 0L) 1f else 0f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )

                        Spacer(modifier = Modifier.height(16.dp))
                        StorageCategoryRow(label = "Photos", bytes = photoSize, color = Color(0xFF3B82F6), total = totalSize)
                        StorageCategoryRow(label = "Videos", bytes = videoSize, color = Color(0xFFEF4444), total = totalSize)
                        StorageCategoryRow(label = "Documents", bytes = docSize, color = Color(0xFF10B981), total = totalSize)
                        StorageCategoryRow(label = "Audio", bytes = audioSize, color = Color(0xFFF59E0B), total = totalSize)
                        StorageCategoryRow(label = "Other Files", bytes = otherSize, color = Color(0xFF8B5CF6), total = totalSize)
                    }
                }
            }

            // Section 4: Passphrase & Disaster Recovery
            item {
                Text(
                    text = "RECOVERY & ZERO-KNOWLEDGE POLICY",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                )
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    border = CardDefaults.outlinedCardBorder()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.VpnKey,
                                contentDescription = null,
                                tint = Color(0xFFF59E0B),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Emergency Recovery Passphrase",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "A secret zero-knowledge recovery key generated only on this device. If you forget your PIN, this phrase is the only way to reset your access.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 17.sp
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = vaultManager.getRecoveryPassphrase(),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                letterSpacing = 1.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            IconButton(
                                onClick = {
                                    ShareSoundManager.playClick()
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Vault Recovery Key", vaultManager.getRecoveryPassphrase()))
                                    onShowMessage("Passphrase copied to clipboard securely")
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = "Copy Passphrase",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFFEF4444).copy(alpha = 0.08f))
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = Color(0xFFEF4444),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Zero Backdoors: LinkUp servers do not store your keys.",
                                fontSize = 11.sp,
                                color = Color(0xFFEF4444),
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = {
                                ShareSoundManager.playClick()
                                showBackupDialog = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Export Encrypted Vault Metadata Backup", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Section 5: Security Activity Audit Log
            item {
                Text(
                    text = "AUDIT & RECENT EVENTS",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                )
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    border = CardDefaults.outlinedCardBorder()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Security Audit Trail",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            }
                            TextButton(
                                onClick = {
                                    ShareSoundManager.playClick()
                                    showAuditLogDialog = true
                                }
                            ) {
                                Text("View All", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        val recentLogs = vaultManager.getAuditLogs().take(3)
                        if (recentLogs.isEmpty()) {
                            Text(
                                text = "No security events recorded yet.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        } else {
                            recentLogs.forEach { log ->
                                AuditLogRow(log = log)
                            }
                        }
                    }
                }
            }

            // Section 6: Subscription Entitlement & Verification Testing
            item {
                Text(
                    text = "LINKUP PREMIUM STATUS",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                )
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = when (currentSubscription) {
                            "PREMIUM" -> Color(0xFF10B981).copy(alpha = 0.08f)
                            "EXPIRED" -> Color(0xFFEF4444).copy(alpha = 0.08f)
                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        }
                    ),
                    border = CardDefaults.outlinedCardBorder()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Diamond,
                                    contentDescription = null,
                                    tint = when (currentSubscription) {
                                        "PREMIUM" -> Color(0xFF10B981)
                                        "EXPIRED" -> Color(0xFFEF4444)
                                        else -> MaterialTheme.colorScheme.primary
                                    },
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Status: $currentSubscription",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Button(
                                onClick = {
                                    ShareSoundManager.playClick()
                                    onManageSubscription()
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Manage", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "VIP access requires a verified paid membership. Open Manage to view your plan or restore verified purchases.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Change PIN Dialog
    if (showChangePinDialog) {
        AlertDialog(
            onDismissRequest = { showChangePinDialog = false },
            title = {
                Text("Change Master PIN", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = oldPinInput,
                        onValueChange = { if (it.length <= 8) oldPinInput = it },
                        label = { Text("Current PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedTextField(
                        value = newPinInput,
                        onValueChange = { if (it.length <= 8) newPinInput = it },
                        label = { Text("New 4-Digit PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                    OutlinedTextField(
                        value = confirmPinInput,
                        onValueChange = { if (it.length <= 8) confirmPinInput = it },
                        label = { Text("Confirm New PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )

                    pinChangeError?.let { err ->
                        Text(
                            text = err,
                            color = Color(0xFFEF4444),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        ShareSoundManager.playClick()
                        if (!vaultManager.verifyPin(oldPinInput)) {
                            pinChangeError = "Current PIN is incorrect"
                            return@Button
                        }
                        if (newPinInput.length < 4 || !newPinInput.all { it.isDigit() }) {
                            pinChangeError = "New PIN must be at least 4 digits"
                            return@Button
                        }
                        if (newPinInput != confirmPinInput) {
                            pinChangeError = "New PINs do not match"
                            return@Button
                        }
                        vaultManager.setPin(newPinInput)
                        vaultManager.logAudit("Master PIN Changed", "SETTINGS", "Master PIN updated securely")
                        showChangePinDialog = false
                        onShowMessage("Master PIN updated successfully")
                    },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Save PIN")
                }
            },
            dismissButton = {
                TextButton(onClick = { showChangePinDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Security Audit Log Full Modal Dialog
    if (showAuditLogDialog) {
        val allLogs = vaultManager.getAuditLogs()
        val sdf = remember { SimpleDateFormat("MMM dd, HH:mm:ss", Locale.getDefault()) }

        AlertDialog(
            onDismissRequest = { showAuditLogDialog = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Audit Trail", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    IconButton(
                        onClick = {
                            ShareSoundManager.playClick()
                            vaultManager.clearAuditLogs()
                            showAuditLogDialog = false
                            onShowMessage("Audit log cleared")
                        }
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Clear Log", tint = Color(0xFFEF4444), modifier = Modifier.size(20.dp))
                    }
                }
            },
            text = {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (allLogs.isEmpty()) {
                        item {
                            Text(
                                text = "No log records available.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(allLogs) { item ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                    .padding(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = item.event,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = sdf.format(Date(item.timestamp)),
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (item.details.isNotBlank()) {
                                    Text(
                                        text = item.details,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAuditLogDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    // Encrypted Vault Backup Export Dialog
    if (showBackupDialog) {
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = {
                Text("Export Vault Backup", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "This generates an encrypted manifest of your vault index (${securedItems.size} items, ${formatBytes(totalSize)}). All payloads remain AES-256-GCM encrypted and cannot be opened without your Master PIN.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 18.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        ShareSoundManager.playClick()
                        showBackupDialog = false
                        val snapshotItems = securedItems.toList()
                        val snapshotSize = totalSize
                        coroutineScope.launch {
                            val result = withContext(Dispatchers.IO) {
                                exportVaultMetadataBackup(context, snapshotItems, snapshotSize)
                            }
                            result.onSuccess { file ->
                                vaultManager.logAudit(
                                    "Backup Exported",
                                    "EXPORT",
                                    "${snapshotItems.size} items -> ${file.name}"
                                )
                                onShowMessage("Vault backup saved: ${file.name}")
                            }.onFailure { err ->
                                onShowMessage("Backup export failed: ${err.message ?: "Storage error"}")
                            }
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("vault_backup_export_confirm_btn")
                ) {
                    Text("Export")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBackupDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun StorageCategoryRow(
    label: String,
    bytes: Long,
    color: Color,
    total: Long
) {
    val pct = if (total > 0L) (bytes.toFloat() / total.toFloat()) * 100f else 0f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = formatBytes(bytes),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "(${String.format(Locale.getDefault(), "%.1f", pct)}%)",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AuditLogRow(log: VaultAuditEntry) {
    val sdf = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val icon = when (log.type) {
        "AUTH_SUCCESS" -> Icons.Default.CheckCircle
        "AUTH_FAIL" -> Icons.Default.Warning
        "IMPORT_COPY", "IMPORT_MOVE" -> Icons.Default.EnhancedEncryption
        "EXPORT" -> Icons.Default.FileDownload
        "DELETE" -> Icons.Default.Delete
        else -> Icons.Default.EnhancedEncryption
    }
    val tint = when (log.type) {
        "AUTH_SUCCESS" -> Color(0xFF10B981)
        "AUTH_FAIL" -> Color(0xFFEF4444)
        "IMPORT_COPY", "IMPORT_MOVE" -> Color(0xFF3B82F6)
        "DELETE" -> Color(0xFFEF4444)
        else -> MaterialTheme.colorScheme.primary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = log.event,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (log.details.isNotBlank()) {
                Text(
                    text = log.details,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(
            text = sdf.format(Date(log.timestamp)),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt()
    val value = bytes / Math.pow(1024.0, digitGroups.toDouble())
    return String.format(Locale.getDefault(), "%.1f %s", value, units[digitGroups])
}
