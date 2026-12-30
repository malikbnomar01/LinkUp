package com.example.crypted.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.crypted.model.CryptedAuthMethod
import com.example.crypted.model.CryptedItem
import com.example.crypted.model.CryptedLockTimeout
import com.example.crypted.model.CryptedPendingImport
import com.example.crypted.model.CryptedSettings
import com.example.crypted.model.CryptedStorageStats
import com.example.crypted.model.formatByteSize
import com.example.ui.theme.DarkWarning
import com.example.ui.theme.LightWarning
import com.example.ui.theme.LocalIsDarkTheme
import java.text.DateFormat
import java.util.Date

@Composable
fun CryptedImportConfirmDialog(
    pendingItems: List<CryptedPendingImport>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val totalSize = pendingItems.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = {
            Text(
                text = if (pendingItems.size == 1) "Confirm Encryption" else "Encrypt ${pendingItems.size} Items",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pendingItems.take(8).forEach { p ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(p.name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = buildString {
                                    append(if (p.isFolder) "Folder (${p.childCount} files)" else p.category.label)
                                    append(" • ")
                                    append(formatByteSize(p.sizeBytes))
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "From: ${p.originalLocation}",
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (pendingItems.size > 8) {
                    Text("+ ${pendingItems.size - 8} more item(s)", style = MaterialTheme.typography.bodySmall)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Total: ${formatByteSize(totalSize)}. Each file will be encrypted with AES-256-GCM and fully verified before CRYPTED attempts to remove the original copy. If Android blocks removing an original, you will be clearly notified.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("crypted_confirm_encrypt_button")
            ) {
                Text("Encrypt & Verify")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CryptedRestoreDialog(
    items: List<CryptedItem>,
    selectedDestinationLabel: String?,
    onPickDestinationFolder: () -> Unit,
    onConfirmRestore: (deleteEncryptedAfterVerify: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    // Default is FALSE: never destroy encrypted copy unless explicitly confirmed
    var removeEncryptedAfterRestore by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        icon = { Icon(Icons.Default.Restore, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = {
            Text(
                text = if (items.size == 1) "Decrypt & Restore" else "Restore ${items.size} Items",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (items.size == 1) {
                        "Restore \"${items.first().name}\" with its original filename and extension."
                    } else {
                        "Restore ${items.size} selected item(s) preserving original names, extensions, and folder structure."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedButton(
                    onClick = onPickDestinationFolder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("crypted_pick_restore_dest_button")
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = selectedDestinationLabel ?: "Choose Destination Folder",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = removeEncryptedAfterRestore,
                        onCheckedChange = { removeEncryptedAfterRestore = it },
                        modifier = Modifier.testTag("crypted_restore_remove_encrypted_checkbox")
                    )
                    Text(
                        text = "Remove encrypted copy only after verified restoration",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(
                    text = if (removeEncryptedAfterRestore) {
                        "Encrypted copy will be deleted ONLY after every restored file passes AES-256-GCM and SHA-256 verification."
                    } else {
                        "Your encrypted copy will stay safely inside CRYPTED after restoration."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmRestore(removeEncryptedAfterRestore) },
                enabled = selectedDestinationLabel != null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("crypted_confirm_restore_button")
            ) {
                Text("Decrypt & Verify")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CryptedDeleteConfirmDialog(
    items: List<CryptedItem>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    var acknowledged by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        icon = { Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text("Delete Encrypted Item(s)?", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "You are about to permanently delete ${items.size} encrypted item(s) from CRYPTED. This cannot be undone unless you have an encrypted backup.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = acknowledged,
                        onCheckedChange = { acknowledged = it },
                        modifier = Modifier.testTag("crypted_delete_ack_checkbox")
                    )
                    Text("I understand these encrypted items will be permanently removed", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = acknowledged,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("crypted_confirm_delete_button")
            ) {
                Text("Delete Permanently")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CryptedSecureSettingsDialog(
    settings: CryptedSettings,
    stats: CryptedStorageStats,
    biometricAvailable: Boolean,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleLockOnBackground: (Boolean) -> Unit,
    onChangeTimeout: (CryptedLockTimeout) -> Unit,
    onOpenChangeCredential: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onDismiss: () -> Unit
) {
    val lastBackupText = if (settings.lastBackupAtMs > 0L) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(settings.lastBackupAtMs))
    } else "Never"

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = { Text("Secure Settings", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("CRYPTED Storage Usage", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(
                            text = "${stats.itemCount} encrypted file(s) • ${stats.folderCount} folder(s)",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "Encrypted vault size: ${formatByteSize(stats.encryptedTotalBytes)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "Last encrypted backup: $lastBackupText",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (biometricAvailable) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Fingerprint Unlock", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("Require biometrics or credential", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = settings.biometricEnabled,
                            onCheckedChange = onToggleBiometric,
                            colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.primary)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Lock on Background", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Lock & wipe temp previews when leaving LinkUp", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.lockOnBackground,
                        onCheckedChange = onToggleLockOnBackground,
                        colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.primary)
                    )
                }

                Text("Inactivity Auto-Lock", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CryptedLockTimeout.entries.forEach { timeout ->
                        FilterChip(
                            selected = settings.autoLockTimeout == timeout,
                            onClick = { onChangeTimeout(timeout) },
                            label = { Text(timeout.label, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                                selectedLabelColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                HorizontalDivider()

                OutlinedButton(
                    onClick = onOpenChangeCredential,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Change PIN / Password")
                }

                Text("Offline Backup & Recovery", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    text = "Backups are saved offline as password-protected AES-256-GCM archives (.crptbak).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onExportBackup,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("crypted_export_backup_button")
                ) {
                    Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Export Encrypted Backup")
                }
                OutlinedButton(
                    onClick = onImportBackup,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("crypted_import_backup_button")
                ) {
                    Icon(Icons.Default.SettingsBackupRestore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Restore From Encrypted Backup")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
fun CryptedBackupPasswordDialog(
    isExport: Boolean,
    onConfirm: (password: String) -> Unit,
    onDismiss: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = { Text(if (isExport) "Protect Backup With Password" else "Enter Backup Password", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isExport) {
                        "Choose a strong password (8+ characters). You will need this exact password to restore the backup."
                    } else {
                        "Enter the password used when this backup archive was created."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; error = null },
                    label = { Text("Backup Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                if (isExport) {
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it; error = null },
                        label = { Text("Confirm Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                onClick = {
                    if (isExport && password.length < 8) {
                        error = "Password must be at least 8 characters."
                    } else if (isExport && password != confirmPassword) {
                        error = "Passwords do not match."
                    } else if (password.isEmpty()) {
                        error = "Enter the backup password."
                    } else {
                        onConfirm(password)
                    }
                }
            ) {
                Text(if (isExport) "Export" else "Restore")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CryptedChangeCredentialDialog(
    onConfirm: (current: String, newSecret: String, method: CryptedAuthMethod) -> Unit,
    onDismiss: () -> Unit
) {
    var current by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(CryptedAuthMethod.PIN) }
    var newSecret by remember { mutableStateOf("") }
    var confirmNew by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        title = { Text("Change PIN / Password", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = current,
                    onValueChange = { current = it; error = null },
                    label = { Text("Current PIN / Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = method == CryptedAuthMethod.PIN,
                        onClick = { method = CryptedAuthMethod.PIN; newSecret = ""; confirmNew = "" },
                        label = { Text("PIN") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                            selectedLabelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                    FilterChip(
                        selected = method == CryptedAuthMethod.PASSWORD,
                        onClick = { method = CryptedAuthMethod.PASSWORD; newSecret = ""; confirmNew = "" },
                        label = { Text("Password") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                            selectedLabelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
                OutlinedTextField(
                    value = newSecret,
                    onValueChange = {
                        newSecret = if (method == CryptedAuthMethod.PIN) it.filter { c -> c.isDigit() }.take(12) else it
                        error = null
                    },
                    label = { Text(if (method == CryptedAuthMethod.PIN) "New PIN (4–12 digits)" else "New Password (6+)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmNew,
                    onValueChange = {
                        confirmNew = if (method == CryptedAuthMethod.PIN) it.filter { c -> c.isDigit() }.take(12) else it
                        error = null
                    },
                    label = { Text("Confirm New") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                onClick = {
                    if (newSecret != confirmNew) {
                        error = "New entries do not match."
                    } else if (method == CryptedAuthMethod.PIN && newSecret.length !in 4..12) {
                        error = "PIN must be 4–12 digits."
                    } else if (method == CryptedAuthMethod.PASSWORD && newSecret.length < 6) {
                        error = "Password must be at least 6 characters."
                    } else {
                        onConfirm(current, newSecret, method)
                    }
                }
            ) { Text("Update") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CryptedOriginalExistsDialog(
    item: CryptedItem,
    onDismiss: () -> Unit
) {
    val warningColor = if (LocalIsDarkTheme.current) DarkWarning else LightWarning
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        icon = { Icon(Icons.Default.WarningAmber, contentDescription = null, tint = warningColor) },
        title = { Text("Original Copy Still Exists", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "\"${item.name}\" IS securely encrypted and verified inside CRYPTED.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = item.statusMessage
                        ?: "Android prevented removing the original unencrypted file from its original location because it is protected or owned by another app.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Original location:\n${item.originalPath}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Got It") }
        }
    )
}
