package com.example.ui.screens.premium

import android.graphics.Bitmap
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.VaultManager
import com.example.data.model.ExternalStorageAccount
import com.example.data.model.FileItem
import com.example.data.model.SecureVaultItem
import com.example.data.model.StorageDevice
import com.example.data.processing.ArchiveInspection
import com.example.data.processing.ToolResult
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.GlassmorphicLabel
import com.example.ui.components.LocalAuthPromptDialog
import com.example.ui.components.LocalUnifiedShareHandler
import com.example.ui.components.ToolOutputBanner
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import com.example.util.ShareActionResult
import com.example.util.ShareHelper
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PrivateVaultProPage(
    vaultManager: VaultManager,
    securedItems: List<SecureVaultItem>,
    allFiles: List<FileItem>,
    onSaveNote: (String, String) -> Unit,
    onEncryptFile: suspend (FileItem) -> ToolResult<SecureVaultItem>,
    onDelete: (SecureVaultItem) -> Unit,
    onDecryptNote: suspend (SecureVaultItem) -> String?,
    onExportEncryptedBackup: suspend (String) -> ToolResult<File>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    var isUnlocked by remember { mutableStateOf(false) }
    var showAuthDialog by remember { mutableStateOf(false) }
    var showNewNoteModal by remember { mutableStateOf(false) }
    var showFileImportModal by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }

    var newNoteTitle by remember { mutableStateOf("") }
    var newNoteContent by remember { mutableStateOf("") }
    var backupPassword by remember { mutableStateOf("") }
    var decryptedContent by remember { mutableStateOf<String?>(null) }
    var viewingNoteTitle by remember { mutableStateOf("") }

    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    ToolPageLayout(
        title = "Private Vault Pro",
        icon = Icons.Default.Lock,
        iconBg = Color(0xFF0D9488),
        subtitle = "AES-256-GCM encrypted files & notes via AndroidKeyStore",
        onBack = onBack
    ) {
        if (!isUnlocked) {
            Column(
                modifier = Modifier.fillMaxSize().testTag("private_vault_locked_screen"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0D9488).copy(alpha = 0.15f))
                        .border(2.dp, Color(0xFF0D9488), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFF0D9488), modifier = Modifier.size(42.dp))
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text("Private Vault Pro Locked", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Authenticate with PIN or device biometrics to decrypt and manage vaulted files and notes.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 32.dp)
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = { showAuthDialog = true },
                    modifier = Modifier.fillMaxWidth(0.7f).height(48.dp).testTag("unlock_vault_pro_btn"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                ) {
                    Icon(Icons.Default.Fingerprint, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Authenticate & Unlock", fontWeight = FontWeight.Bold)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("private_vault_unlocked_screen"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                if (successMsg != null || errorMsg != null) {
                    item {
                        ToolOutputBanner(
                            successMessage = successMsg,
                            errorMessage = errorMsg,
                            outputFile = outputFile,
                            onShowMessage = onShowMessage
                        )
                    }
                }

                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = if (isDark) Color(0xFF0F2644) else Color(0xFFE0F2FE)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Shield, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Vault Unlocked (${securedItems.size} items)", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(onClick = { isUnlocked = false; onShowMessage("Vault locked") }, shape = RoundedCornerShape(8.dp)) {
                                    Text("Lock", fontSize = 11.sp)
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { showFileImportModal = true },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D9488))
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Encrypt File", fontSize = 11.sp)
                                }
                                Button(
                                    onClick = { showNewNoteModal = true },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Add Note", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                if (securedItems.isEmpty()) {
                    item {
                        Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Text(
                                "Vault is empty. Encrypt a file or create an encrypted note above.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(securedItems, key = { it.id }) { item ->
                        Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Key, contentDescription = null, tint = Color(0xFF0D9488), modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${item.itemType} • ${item.category} • AES-256-GCM", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (item.itemType == "NOTE") {
                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                val content = onDecryptNote(item)
                                                viewingNoteTitle = item.title
                                                decryptedContent = content ?: "Unable to decrypt content."
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.Visibility, contentDescription = "View", tint = primaryColor, modifier = Modifier.size(18.dp))
                                    }
                                }
                                IconButton(onClick = { onDelete(item) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                item {
                    Button(
                        onClick = { showBackupDialog = true },
                        enabled = securedItems.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D9488))
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export Password-Protected ZIP Backup", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showAuthDialog) {
        LocalAuthPromptDialog(
            storedPinHash = vaultManager.getStoredPin(),
            isBiometricsEnabled = vaultManager.isAnyBiometricEnabled(),
            onPinCreated = { vaultManager.setPin(it) },
            onVerifyCredential = { vaultManager.verifyCredential(it) },
            onDismiss = { showAuthDialog = false },
            onSuccess = {
                isUnlocked = true
                showAuthDialog = false
                onShowMessage("Vault unlocked")
            }
        )
    }

    if (showFileImportModal) {
        val candidates = remember(allFiles) { allFiles.filter { !it.isDirectory }.take(25) }
        AlertDialog(
            onDismissRequest = { showFileImportModal = false },
            title = { Text("Encrypt File into Vault", fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(candidates, key = { it.path }) { f ->
                        Card(
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth().clickable {
                                showFileImportModal = false
                                scope.launch {
                                    when (val res = onEncryptFile(f)) {
                                        is ToolResult.Success -> { successMsg = res.message; errorMsg = null }
                                        is ToolResult.Error -> { errorMsg = res.message; successMsg = null }
                                    }
                                }
                            }
                        ) {
                            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Description, contentDescription = null, tint = Color(0xFF0D9488), modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(f.name, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(f.formattedSize, fontSize = 10.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showFileImportModal = false }) { Text("Close") } }
        )
    }

    if (showNewNoteModal) {
        AlertDialog(
            onDismissRequest = { showNewNoteModal = false },
            title = { Text("Create Encrypted Note", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newNoteTitle, onValueChange = { newNoteTitle = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = newNoteContent, onValueChange = { newNoteContent = it }, label = { Text("Secret Content (AES-256-GCM)") }, modifier = Modifier.fillMaxWidth().height(110.dp))
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newNoteTitle.isNotBlank()) {
                            onSaveNote(newNoteTitle, newNoteContent)
                            newNoteTitle = ""
                            newNoteContent = ""
                            showNewNoteModal = false
                            successMsg = "Encrypted note saved to vault."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                ) { Text("Encrypt & Save") }
            },
            dismissButton = { TextButton(onClick = { showNewNoteModal = false }) { Text("Cancel") } }
        )
    }

    if (showBackupDialog) {
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text("Export Encrypted Backup", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = backupPassword,
                    onValueChange = { backupPassword = it },
                    label = { Text("AES-256 Archive Password (min 4 chars)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBackupDialog = false
                        scope.launch {
                            when (val res = onExportEncryptedBackup(backupPassword)) {
                                is ToolResult.Success -> {
                                    successMsg = res.message
                                    errorMsg = null
                                    outputFile = res.outputFile ?: res.data
                                }
                                is ToolResult.Error -> {
                                    errorMsg = res.message
                                    successMsg = null
                                }
                            }
                        }
                    }
                ) { Text("Export ZIP") }
            },
            dismissButton = { TextButton(onClick = { showBackupDialog = false }) { Text("Cancel") } }
        )
    }

    if (decryptedContent != null) {
        AlertDialog(
            onDismissRequest = { decryptedContent = null },
            title = { Text("Decrypted: $viewingNoteTitle", fontWeight = FontWeight.Bold) },
            text = { Text(decryptedContent ?: "", fontSize = 12.sp, fontFamily = FontFamily.Monospace) },
            confirmButton = { TextButton(onClick = { decryptedContent = null }) { Text("Close") } }
        )
    }
}

@Composable
fun FileHistoryRecoveryPage(
    trashItems: List<com.example.data.model.TrashItem>,
    allFiles: List<FileItem>,
    onRestoreItem: (com.example.data.model.TrashItem) -> Unit,
    onPermanentDeleteItem: (com.example.data.model.TrashItem) -> Unit,
    onEmptyTrash: () -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue

    var selectedTab by remember { mutableIntStateOf(0) }
    val recentFiles = remember(allFiles) {
        allFiles.filter { !it.isDirectory }.sortedByDescending { it.modifiedTime }.take(25)
    }
    val dateFormatter = remember { SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault()) }

    val authenticateTrashAction: (String, () -> Unit) -> Unit = { title, onAuthorized ->
        com.example.util.BiometricAuthHelper.authenticate(
            context = context,
            title = title,
            subtitle = "Confirm with Fingerprint or Face ID to permanently delete from Trash",
            negativeButtonText = "Cancel",
            onSuccess = onAuthorized,
            onError = { err -> onShowMessage(err) },
            onCancel = { onShowMessage("Fingerprint or Face ID authentication is required to delete from Trash.") }
        )
    }

    ToolPageLayout(
        title = "File History & Recovery",
        icon = Icons.Default.History,
        iconBg = Color(0xFF0284C7),
        subtitle = "Recover items from Trash or inspect recently modified files",
        onBack = onBack
    ) {
        Column(modifier = Modifier.fillMaxSize().testTag("file_history_page")) {
            TabRow(selectedTabIndex = selectedTab, containerColor = Color.Transparent, contentColor = primaryColor) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Trash (${trashItems.size})", fontSize = 12.sp) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Recent Changes (${recentFiles.size})", fontSize = 12.sp) })
            }

            Spacer(modifier = Modifier.height(10.dp))

            when (selectedTab) {
                0 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        item {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Recoverable Files in Trash", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                if (trashItems.isNotEmpty()) {
                                    TextButton(onClick = {
                                        authenticateTrashAction("Empty Trash") { onEmptyTrash() }
                                    }) {
                                        Text("Empty Trash", color = Color(0xFFEF4444), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        if (trashItems.isEmpty()) {
                            item {
                                Text("Trash is empty. Deleted files and folders will appear here.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
                            }
                        } else {
                            items(trashItems, key = { it.id }) { item ->
                                Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(22.dp))
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${item.formattedSize} • ${dateFormatter.format(Date(item.deletedAt))}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        IconButton(onClick = { onRestoreItem(item) }) {
                                            Icon(Icons.Default.Restore, contentDescription = "Restore", tint = Color(0xFF10B981))
                                        }
                                        IconButton(onClick = {
                                            authenticateTrashAction("Delete \"${item.name}\"") {
                                                onPermanentDeleteItem(item)
                                            }
                                        }) {
                                            Icon(Icons.Default.DeleteForever, contentDescription = "Permanent Delete", tint = Color(0xFFEF4444))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(recentFiles, key = { it.path }) { f ->
                            Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Description, contentDescription = null, tint = primaryColor, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(f.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("Modified: ${dateFormatter.format(Date(f.modifiedTime))} • ${f.parentDirectory}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    GlassmorphicBadge(text = f.formattedSize, badgeColor = primaryColor)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SecureSharingPage(
    allFiles: List<FileItem>,
    onCreateProtectedBundle: suspend (List<FileItem>, String, String?) -> ToolResult<ArchiveInspection>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val unifiedShareHandler = LocalUnifiedShareHandler.current
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val regularFiles = remember(allFiles) { allFiles.filter { !it.isDirectory } }
    val selectedFiles = remember { mutableStateListOf<FileItem>() }
    var passwordProtect by remember { mutableStateOf(true) }
    var passwordValue by remember { mutableStateOf("") }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }

    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    ToolPageLayout(
        title = "Secure Sharing",
        icon = Icons.Default.Share,
        iconBg = Color(0xFF0D9488),
        subtitle = "AES-256 encrypted ZIP packages & Android FileProvider sharing",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("secure_sharing_page"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (successMsg != null || errorMsg != null) {
                item {
                    ToolOutputBanner(
                        successMessage = successMsg,
                        errorMessage = errorMsg,
                        outputFile = outputFile,
                        onShowMessage = onShowMessage
                    )
                }
            }

            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Select Files (${selectedFiles.size} selected)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = primaryColor)
                        regularFiles.take(15).forEach { f ->
                            val isSelected = selectedFiles.any { it.path == f.path }
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (isSelected) selectedFiles.removeAll { it.path == f.path } else selectedFiles.add(f)
                                },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { c ->
                                        if (c) selectedFiles.add(f) else selectedFiles.removeAll { it.path == f.path }
                                    }
                                )
                                Text(f.name, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(f.formattedSize, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }

            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("AES-256 ZIP Password Protection", fontSize = 12.sp)
                            Switch(checked = passwordProtect, onCheckedChange = { passwordProtect = it })
                        }
                        if (passwordProtect) {
                            OutlinedTextField(
                                value = passwordValue,
                                onValueChange = { passwordValue = it },
                                label = { Text("Package Password") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Button(
                            onClick = {
                                if (selectedFiles.isEmpty()) {
                                    errorMsg = "Select at least one file."
                                    return@Button
                                }
                                if (passwordProtect && passwordValue.length < 4) {
                                    errorMsg = "Enter a password of at least 4 characters."
                                    return@Button
                                }
                                scope.launch {
                                    val name = "Protected_Share_${System.currentTimeMillis() % 10000}.zip"
                                    val pw = if (passwordProtect) passwordValue else null
                                    when (val res = onCreateProtectedBundle(selectedFiles.toList(), name, pw)) {
                                        is ToolResult.Success -> {
                                            val f = res.outputFile ?: res.data.archiveFile
                                            successMsg = res.message
                                            errorMsg = null
                                            outputFile = f
                                            qrBitmap = ShareHelper.generateQrCodeBitmap(
                                                "LINKUP_ARCHIVE:${f.name}|SIZE:${f.length()}|AES:${passwordProtect}"
                                            )
                                        }
                                        is ToolResult.Error -> {
                                            errorMsg = res.message
                                            successMsg = null
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) {
                            Text("Create Encrypted Bundle & Share", fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                if (selectedFiles.isEmpty()) {
                                    errorMsg = "Select files to share."
                                } else {
                                    val handler = unifiedShareHandler
                                    if (handler != null) {
                                        handler(selectedFiles.toList())
                                    } else {
                                        when (val res = ShareHelper.shareFiles(context, selectedFiles.toList())) {
                                            is ShareActionResult.Launched -> onShowMessage(res.message)
                                            is ShareActionResult.Failure -> errorMsg = res.error
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share Selected Directly via System Share")
                        }
                    }
                }
            }

            qrBitmap?.let { bmp ->
                item {
                    Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Bundle Verification QR Code", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(8.dp))
                            Image(bitmap = bmp.asImageBitmap(), contentDescription = "Verification QR Code", modifier = Modifier.size(160.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CloudTransferProPage(
    externalAccounts: List<ExternalStorageAccount>,
    allFiles: List<FileItem>,
    onCreateLocalBackupZip: suspend (List<String>, String, String?) -> ToolResult<ArchiveInspection>,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    val selectedPaths = remember { mutableStateListOf<String>() }
    var backupPassword by remember { mutableStateOf("") }
    var isBusy by remember { mutableStateOf(false) }
    var successMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outputFile by remember { mutableStateOf<File?>(null) }

    ToolPageLayout(
        title = "Backup & Transfer Archive",
        icon = Icons.Default.CloudSync,
        iconBg = Color(0xFF0284C7),
        subtitle = "Create portable encrypted backup ZIP archives for external sync",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("cloud_transfer_page"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (successMsg != null || errorMsg != null) {
                item {
                    ToolOutputBanner(
                        successMessage = successMsg,
                        errorMessage = errorMsg,
                        outputFile = outputFile,
                        onShowMessage = onShowMessage
                    )
                }
            }

            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Mounted Storage Profiles (${externalAccounts.size})", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = primaryColor)
                        if (externalAccounts.isEmpty()) {
                            Text("No external mounts configured. Create a portable ZIP archive below and share it to any installed Drive/Cloud app.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            externalAccounts.forEach { acc ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${acc.name} (${acc.provider})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    GlassmorphicBadge(text = "${acc.files.size} items", badgeColor = Color(0xFF10B981))
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Select Files for Backup Archive (${selectedPaths.size})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        allFiles.filter { !it.isDirectory }.take(15).forEach { f ->
                            val isSelected = selectedPaths.contains(f.path)
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (isSelected) selectedPaths.remove(f.path) else selectedPaths.add(f.path)
                                },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = isSelected, onCheckedChange = { c -> if (c) selectedPaths.add(f.path) else selectedPaths.remove(f.path) })
                                Text(f.name, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(f.formattedSize, fontSize = 10.sp)
                            }
                        }
                        OutlinedTextField(
                            value = backupPassword,
                            onValueChange = { backupPassword = it },
                            label = { Text("Optional Encryption Password") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                if (selectedPaths.isEmpty()) {
                                    errorMsg = "Select at least one file to back up."
                                    return@Button
                                }
                                scope.launch {
                                    isBusy = true; successMsg = null; errorMsg = null
                                    val name = "LinkUp_Backup_${System.currentTimeMillis() % 10000}.zip"
                                    when (val res = onCreateLocalBackupZip(selectedPaths.toList(), name, backupPassword.takeIf { it.isNotBlank() })) {
                                        is ToolResult.Success -> {
                                            successMsg = res.message
                                            outputFile = res.outputFile ?: res.data.archiveFile
                                            selectedPaths.clear()
                                        }
                                        is ToolResult.Error -> errorMsg = res.message
                                    }
                                    isBusy = false
                                }
                            },
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) {
                            Text("Build Portable Backup ZIP", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NetworkStorageProPage(
    storageDevices: List<StorageDevice> = emptyList(),
    onOpenPath: (String) -> Unit = {},
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    var customPathInput by remember { mutableStateOf("") }
    var checkMessage by remember { mutableStateOf<String?>(null) }

    ToolPageLayout(
        title = "Mounted Storage & Drives",
        icon = Icons.Default.NetworkCheck,
        iconBg = Color(0xFF8B5CF6),
        subtitle = "Inspect accessible internal & external / OTG volumes",
        onBack = onBack
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("network_storage_page"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Detected Device Volumes (${storageDevices.size})", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = primaryColor)
                        Text("LinkUp scans and mounts real accessible local volumes (Internal Shared Storage, SD Cards, and attached USB OTG roots).", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (storageDevices.isEmpty()) {
                item {
                    Text("No mounted volumes reported yet. Run a storage scan from the Home dashboard.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                items(storageDevices, key = { it.mountPath.ifBlank { it.source.name } }) { dev ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth().clickable {
                            if (dev.mountPath.isNotBlank()) onOpenPath(dev.mountPath)
                        }
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(dev.volumeLabel.ifBlank { dev.source.displayName }, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                GlassmorphicBadge(
                                    text = if (dev.source == com.example.data.model.StorageSource.SD_CARD || dev.source == com.example.data.model.StorageSource.USB) "REMOVABLE" else "INTERNAL",
                                    badgeColor = Color(0xFF10B981)
                                )
                            }
                            Text(dev.mountPath.ifBlank { dev.statusText }, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Free ${StorageDevice.formatBytes(dev.freeBytes)} of ${StorageDevice.formatBytes(dev.totalBytes)}", fontSize = 11.sp)
                        }
                    }
                }
            }

            item {
                Card(shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Verify Accessible Mount Path", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        OutlinedTextField(
                            value = customPathInput,
                            onValueChange = { customPathInput = it },
                            label = { Text("Filesystem Mount Path (e.g. /storage/emulated/0)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                val f = File(customPathInput.trim())
                                checkMessage = if (f.exists() && f.isDirectory && f.canRead()) {
                                    onOpenPath(f.absolutePath)
                                    "Accessible directory (${f.listFiles()?.size ?: 0} entries)"
                                } else {
                                    "Directory not accessible or does not exist. Note: remote SMB/SFTP mounting requires dedicated transport credentials/client support."
                                }
                            },
                            enabled = customPathInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) {
                            Text("Inspect Mount Path")
                        }
                        checkMessage?.let {
                            Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
