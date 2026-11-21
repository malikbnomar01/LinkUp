package com.example.ui.screens.premium.tools

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.FilePresent
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.VaultManager
import com.example.data.model.FileItem
import com.example.data.model.SecureVaultItem
import com.example.data.processing.ToolResult
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.components.ToolOutputBanner
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import com.example.util.BiometricAuthHelper
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun PrivateVaultPlusScreen(
    vaultManager: VaultManager,
    securedItems: List<SecureVaultItem>,
    allFiles: List<FileItem> = emptyList(),
    onSaveNote: (String, String, String) -> Unit,
    onEncryptFile: (FileItem) -> Unit = {},
    onDelete: (SecureVaultItem) -> Unit,
    onRestore: (SecureVaultItem) -> Unit,
    onDecryptNote: suspend (SecureVaultItem) -> String,
    onExportEncryptedBackup: suspend (String) -> ToolResult<File> = {
        ToolResult.Error("Encrypted backup handler not configured.")
    },
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryColor = if (isDark) DarkElectricBlue else LightPrimaryBlue
    val scope = rememberCoroutineScope()

    var isUnlocked by remember { mutableStateOf(!vaultManager.isPinSet()) }
    var enteredPin by remember { mutableStateOf("") }
    var pinVisible by remember { mutableStateOf(false) }
    var pinError by remember { mutableStateOf(false) }

    var selectedCategory by remember { mutableStateOf("All") }
    var showAddNoteDialog by remember { mutableStateOf(false) }
    var showImportFileDialog by remember { mutableStateOf(false) }
    var fileImportQuery by remember { mutableStateOf("") }
    var noteTitle by remember { mutableStateOf("") }
    var noteBody by remember { mutableStateOf("") }
    var noteCategory by remember { mutableStateOf("Confidential") }

    var selectedDecryptedItem by remember { mutableStateOf<SecureVaultItem?>(null) }
    var decryptedNoteContent by remember { mutableStateOf<String?>(null) }

    var showExportDialog by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf("") }
    var isExporting by remember { mutableStateOf(false) }
    var backupSuccess by remember { mutableStateOf<String?>(null) }
    var backupError by remember { mutableStateOf<String?>(null) }
    var backupFile by remember { mutableStateOf<File?>(null) }

    val categories = listOf("All", "Confidential", "Files", "Notes")
    val filteredItems = remember(securedItems, selectedCategory) {
        when (selectedCategory) {
            "All" -> securedItems
            "Confidential" -> securedItems.filter {
                it.category.contains("CONFIDENTIAL", ignoreCase = true) ||
                    it.category.contains("FINANCIAL", ignoreCase = true) ||
                    it.category.contains("KEY", ignoreCase = true)
            }
            "Files" -> securedItems.filter { it.itemType != "NOTE" }
            "Notes" -> securedItems.filter { it.itemType == "NOTE" }
            else -> securedItems
        }
    }

    ToolPageLayout(
        title = "Private Vault Plus",
        icon = Icons.Default.Lock,
        iconBg = Color(0xFF0D9488),
        subtitle = "AES-256-GCM hardware-backed Keystore vault with biometric gate & encrypted ZIP backup",
        onBack = onBack
    ) {
        if (!isUnlocked) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
                    .testTag("vault_unlock_view"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(primaryColor.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = primaryColor, modifier = Modifier.size(36.dp))
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text("Private Vault Plus Locked", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Protected with Android Keystore AES-256-GCM", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                Spacer(modifier = Modifier.height(20.dp))
                OutlinedTextField(
                    value = enteredPin,
                    onValueChange = {
                        enteredPin = it
                        pinError = false
                    },
                    label = { Text("Enter Master PIN") },
                    singleLine = true,
                    isError = pinError,
                    visualTransformation = if (pinVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { pinVisible = !pinVisible }) {
                            Icon(if (pinVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff, contentDescription = "Toggle PIN visibility")
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(0.85f)
                )

                if (pinError) {
                    Text("Incorrect PIN. Please try again.", fontSize = 11.sp, color = Color(0xFFEF4444), modifier = Modifier.padding(top = 4.dp))
                }

                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = {
                        if (vaultManager.verifyPin(enteredPin)) {
                            isUnlocked = true
                            pinError = false
                            enteredPin = ""
                        } else {
                            pinError = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(0.85f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                ) {
                    Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Unlock Vault", fontWeight = FontWeight.Bold)
                }

                if (vaultManager.isBiometricsEnabled()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            BiometricAuthHelper.authenticate(
                                context = context,
                                title = "Unlock Private Vault Plus",
                                subtitle = "Authenticate with your device biometric sensor",
                                negativeButtonText = "Use PIN",
                                onSuccess = {
                                    isUnlocked = true
                                    pinError = false
                                    onShowMessage("Biometric authentication succeeded")
                                },
                                onError = { reason ->
                                    onShowMessage(reason)
                                }
                            )
                        },
                        modifier = Modifier.fillMaxWidth(0.85f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null, tint = primaryColor, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Use Biometric Key")
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("vault_unlocked_view"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Security Engine: Active", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                                Text("Android Keystore AES-256-GCM • ${securedItems.size} secured entries", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Button(
                                onClick = { isUnlocked = false },
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor.copy(alpha = 0.2f)),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Lock Now", fontSize = 11.sp, color = primaryColor, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        categories.forEach { cat ->
                            val sel = selectedCategory == cat
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (sel) primaryColor else primaryColor.copy(alpha = 0.1f))
                                    .clickable { selectedCategory = cat }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(cat, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else primaryColor)
                            }
                        }
                    }
                }

                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { showAddNoteDialog = true },
                            modifier = Modifier.weight(1f).testTag("add_vault_item_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Encrypt Note", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        if (allFiles.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { showImportFileDialog = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.FilePresent, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Import File", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                item {
                    Text("Encrypted Items (${filteredItems.size})", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }

                if (filteredItems.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("No encrypted entries in '$selectedCategory'.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    items(filteredItems, key = { it.id }) { item ->
                        Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Default.Lock, contentDescription = null, tint = primaryColor, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(item.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    GlassmorphicBadge(text = "AES-256-GCM", badgeColor = Color(0xFF10B981))
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (item.itemType == "NOTE") "Encrypted Note • ${item.category}" else "Encrypted File (${item.originalFileName ?: item.title})",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (item.itemType == "NOTE") {
                                        TextButton(onClick = {
                                            selectedDecryptedItem = item
                                            decryptedNoteContent = null
                                            scope.launch {
                                                decryptedNoteContent = onDecryptNote(item)
                                            }
                                        }) {
                                            Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Decrypt", fontSize = 11.sp)
                                        }
                                    }
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(onClick = { onRestore(item) }) {
                                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(if (item.itemType == "NOTE") "Remove" else "Restore to Storage", fontSize = 11.sp)
                                    }
                                    TextButton(onClick = { onDelete(item) }) {
                                        Text("Delete", fontSize = 11.sp, color = Color(0xFFEF4444))
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.6f else 0.85f)), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.Backup, contentDescription = null, tint = primaryColor)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column {
                                        Text("Encrypted Vault Backup (ZIP AES-256)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Text("Exports real AES-256 encrypted ZIP archive to Documents/LinkUp/", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Button(
                                    onClick = { showExportDialog = true },
                                    enabled = !isExporting && securedItems.isNotEmpty(),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                                ) {
                                    if (isExporting) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), color = Color.White, strokeWidth = 2.dp)
                                    } else {
                                        Text("Export", fontSize = 11.sp)
                                    }
                                }
                            }
                            ToolOutputBanner(
                                successMessage = backupSuccess,
                                errorMessage = backupError,
                                outputFile = backupFile,
                                onShowMessage = onShowMessage
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddNoteDialog) {
        AlertDialog(
            onDismissRequest = { showAddNoteDialog = false },
            title = { Text("New Hardware-Encrypted Secret", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = noteTitle,
                        onValueChange = { noteTitle = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = noteBody,
                        onValueChange = { noteBody = it },
                        label = { Text("Confidential Note / Key Content") },
                        modifier = Modifier.fillMaxWidth().height(100.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (noteTitle.isNotBlank() && noteBody.isNotBlank()) {
                            onSaveNote(noteTitle.trim(), noteBody, noteCategory.uppercase())
                            showAddNoteDialog = false
                            noteTitle = ""
                            noteBody = ""
                        } else {
                            onShowMessage("Enter both a title and secret content.")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                ) {
                    Text("Encrypt & Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddNoteDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showImportFileDialog) {
        val candidates = remember(allFiles, fileImportQuery) {
            val q = fileImportQuery.trim().lowercase()
            allFiles.filter { !it.isDirectory && (q.isEmpty() || it.name.lowercase().contains(q)) }.take(40)
        }
        AlertDialog(
            onDismissRequest = { showImportFileDialog = false },
            title = { Text("Encrypt File into Vault", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fileImportQuery,
                        onValueChange = { fileImportQuery = it },
                        placeholder = { Text("Search indexed files...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 240.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(candidates, key = { it.path }) { f ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        onEncryptFile(f)
                                        showImportFileDialog = false
                                    }
                                    .padding(8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(f.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(f.formattedSize, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showImportFileDialog = false }) { Text("Close") }
            }
        )
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { if (!isExporting) showExportDialog = false },
            title = { Text("Backup Vault Password", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Set an AES-256 ZIP password (minimum 4 characters) to protect the exported vault archive.", fontSize = 12.sp)
                    OutlinedTextField(
                        value = exportPassword,
                        onValueChange = { exportPassword = it },
                        label = { Text("Archive Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isExporting,
                    onClick = {
                        if (exportPassword.length < 4) {
                            onShowMessage("Enter at least 4 characters.")
                            return@Button
                        }
                        val pwd = exportPassword
                        isExporting = true
                        backupSuccess = null
                        backupError = null
                        scope.launch {
                            when (val res = onExportEncryptedBackup(pwd)) {
                                is ToolResult.Success -> {
                                    backupSuccess = res.message
                                    backupFile = res.outputFile
                                    exportPassword = ""
                                    showExportDialog = false
                                    onShowMessage(res.message)
                                }
                                is ToolResult.Error -> {
                                    backupError = res.message
                                    showExportDialog = false
                                    onShowMessage(res.message)
                                }
                            }
                            isExporting = false
                        }
                    }
                ) {
                    Text("Create Encrypted Backup")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportDialog = false }, enabled = !isExporting) { Text("Cancel") }
            }
        )
    }

    if (selectedDecryptedItem != null) {
        AlertDialog(
            onDismissRequest = {
                selectedDecryptedItem = null
                decryptedNoteContent = null
            },
            title = { Text("Decrypted: ${selectedDecryptedItem?.title}") },
            text = {
                Text(
                    text = decryptedNoteContent ?: "Decrypting...",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        selectedDecryptedItem = null
                        decryptedNoteContent = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                ) {
                    Text("Close")
                }
            }
        )
    }
}
