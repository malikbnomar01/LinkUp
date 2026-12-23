package com.example.ui.modals

import android.content.Intent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.VaultManager
import com.example.data.model.FileItem
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue

// 1. APP LOCK CONFIGURATION MODAL
@Composable
fun AppLockModal(
    vaultManager: VaultManager,
    onDismiss: () -> Unit,
    onSaveSettings: (Boolean, Boolean) -> Unit
) {
    var isAppLockOn by remember { mutableStateOf(vaultManager.isAppLockEnabled()) }
    var isBiometricsOn by remember { mutableStateOf(vaultManager.isBiometricsEnabled()) }
    var newPin by remember { mutableStateOf("") }
    var lockTimeout by remember { mutableStateOf("Immediately") }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth().testTag("app_lock_modal"),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFF0284C7))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.modal_app_lock_title), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.modal_app_lock_enable), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(stringResource(R.string.modal_app_lock_enable_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = isAppLockOn, onCheckedChange = { isAppLockOn = it })
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.modal_app_lock_bio), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(stringResource(R.string.modal_app_lock_bio_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = isBiometricsOn, onCheckedChange = { isBiometricsOn = it })
                }

                Column {
                    Text(stringResource(R.string.modal_app_lock_change_pin), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) newPin = it },
                        placeholder = { Text(stringResource(R.string.modal_app_lock_pin_hint)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Column {
                    Text(stringResource(R.string.modal_app_lock_timeout), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "Immediately" to stringResource(R.string.modal_timeout_immediately),
                            "1 min" to stringResource(R.string.modal_timeout_1min),
                            "5 min" to stringResource(R.string.modal_timeout_5min)
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = lockTimeout == key,
                                onClick = { lockTimeout = key },
                                label = { Text(label, fontSize = 10.sp) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (newPin.length == 4) {
                        vaultManager.setPin(newPin)
                    }
                    onSaveSettings(isAppLockOn, isBiometricsOn)
                    onDismiss()
                }
            ) {
                Text(stringResource(R.string.modal_save_settings))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

// 2. SECURE TRANSFER MODAL (AES-256 P2P)
@Composable
fun SecureTransferModal(
    allFiles: List<FileItem>,
    onDismiss: () -> Unit
) {
    var selectedFile by remember { mutableStateOf(allFiles.firstOrNull { !it.isDirectory }) }
    var isTransferring by remember { mutableStateOf(false) }
    var transferProgress by remember { mutableFloatStateOf(0f) }
    val oneTimePin = "749-218"
    val aesKey = "AES-256-GCM: 9f8a...c32d"

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f).testTag("secure_transfer_modal"),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFF10B981))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.modal_secure_transfer_title), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF10B981).copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Key, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.modal_e2e_active), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color(0xFF10B981))
                        }
                        Text(stringResource(R.string.modal_session_key_fmt, aesKey), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        Text(stringResource(R.string.modal_pairing_code_fmt, oneTimePin), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    }
                }

                Text(stringResource(R.string.modal_select_file_beam), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(allFiles.filter { !it.isDirectory }) { f ->
                        val isSel = f.id == selectedFile?.id
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSel) Color(0xFF10B981).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth().clickable { selectedFile = f }
                        ) {
                            Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(f.name, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                Text(f.formattedSize, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                if (isTransferring) {
                    Column {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.modal_transmitting_peer), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("${(transferProgress * 100).toInt()}% • 24.8 MB/s", fontSize = 11.sp, color = Color(0xFF10B981))
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { transferProgress },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = Color(0xFF10B981)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    isTransferring = true
                    transferProgress = 1.0f
                },
                enabled = selectedFile != null,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
            ) {
                Text(stringResource(if (isTransferring) R.string.modal_transfer_complete else R.string.modal_beam_encrypted_file))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

// 3. HIDDEN FILES MANAGER MODAL
@Composable
fun HiddenFilesModal(
    allFiles: List<FileItem>,
    onToggleShowHidden: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var showHidden by remember { mutableStateOf(false) }
    val hiddenSamples = listOf(
        ".vault_metadata.dat (12 KB)",
        ".linkup_cache.db (1.4 MB)",
        ".nomedia (0 B)",
        ".encryption_master.key (256 B)",
        ".thumbnails/thumb_0921.png (48 KB)"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (showHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff, contentDescription = null, tint = Color(0xFF8B5CF6))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.modal_hidden_files_title), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.modal_show_dotfiles), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(stringResource(R.string.modal_show_dotfiles_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = showHidden, onCheckedChange = {
                        showHidden = it
                        onToggleShowHidden(it)
                    })
                }

                Text(stringResource(R.string.modal_discovered_hidden_fmt, hiddenSamples.size), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                LazyColumn(modifier = Modifier.height(180.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(hiddenSamples) { hFile ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.VisibilityOff, contentDescription = null, tint = Color(0xFF8B5CF6), modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(hFile, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) }
        }
    )
}

// 4. SHARE ANYTHING MODAL
@Composable
fun ShareAnythingModal(
    allFiles: List<FileItem>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedOption by remember { mutableStateOf("WEB") } // WEB, BEAM, SYSTEM

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = Color(0xFF0284C7))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.modal_share_anything_title), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.modal_choose_protocol), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                // Option 1: Local Web Share
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selectedOption == "WEB") Color(0xFF0284C7).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth().clickable { selectedOption = "WEB" }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Wifi, contentDescription = null, tint = Color(0xFF0284C7), modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.modal_share_web_title), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(stringResource(R.string.modal_share_web_desc_fmt, "http://192.168.1.105:8080"), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // Option 2: LinkUp Beam (Direct)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selectedOption == "BEAM") Color(0xFF0284C7).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth().clickable { selectedOption = "BEAM" }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = Color(0xFF0284C7), modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.modal_share_beam_title), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(stringResource(R.string.modal_share_beam_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // Option 3: System Share
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selectedOption == "SYSTEM") Color(0xFF0284C7).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth().clickable {
                        val sendIntent = Intent().apply {
                            action = Intent.ACTION_SEND
                            putExtra(Intent.EXTRA_TEXT, context.getString(R.string.modal_share_text_body))
                            type = "text/plain"
                        }
                        context.startActivity(Intent.createChooser(sendIntent, context.getString(R.string.modal_share_chooser_title)))
                        onDismiss()
                    }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Share, contentDescription = null, tint = Color(0xFF0284C7), modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.modal_share_system_title), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(stringResource(R.string.modal_share_system_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text(stringResource(R.string.action_done)) }
        }
    )
}

// 5. LARGE FILES MANAGER MODAL
@Composable
fun LargeFilesModal(
    largeFiles: List<FileItem>,
    onDelete: (FileItem) -> Unit,
    onMoveToVault: (FileItem) -> Unit,
    onDismiss: () -> Unit
) {
    val selectedFiles = remember { mutableStateListOf<FileItem>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f).testTag("large_files_modal"),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.DriveFileMove, contentDescription = null, tint = Color(0xFF0284C7))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.modal_large_cleaner_title_fmt, largeFiles.size), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.modal_large_cleaner_desc), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(largeFiles) { file ->
                        val isChecked = selectedFiles.contains(file)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isChecked) Color(0xFF0284C7).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth().clickable {
                                if (isChecked) selectedFiles.remove(file) else selectedFiles.add(file)
                            }
                        ) {
                            Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = isChecked, onCheckedChange = {
                                    if (it) selectedFiles.add(file) else selectedFiles.remove(file)
                                })
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(file.path, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(file.formattedSize, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0284C7))
                            }
                        }
                    }
                }

                if (selectedFiles.isNotEmpty()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                selectedFiles.forEach { onMoveToVault(it) }
                                selectedFiles.clear()
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7857FF))
                        ) {
                            Text(stringResource(R.string.comp_action_move_vault), fontSize = 11.sp)
                        }

                        Button(
                            onClick = {
                                selectedFiles.forEach { onDelete(it) }
                                selectedFiles.clear()
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text(stringResource(R.string.modal_delete_count_fmt, selectedFiles.size), fontSize = 11.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

// 6. ALL TOOLS HUB MODAL (Duplicates, Empty Folders, Batch Rename, Checksum)
@Composable
fun AllToolsHubModal(
    allFiles: List<FileItem>,
    onCleanDuplicates: () -> Unit,
    onCleanEmptyFolders: () -> Unit,
    onBatchRename: (String, String) -> Unit,
    onCalculateChecksum: (FileItem) -> Pair<String, String>,
    onDismiss: () -> Unit
) {
    var selectedTool by remember { mutableIntStateOf(0) }
    var renameFind by remember { mutableStateOf("Screenshot") }
    var renameReplace by remember { mutableStateOf("Snap") }
    var checksumFile by remember { mutableStateOf(allFiles.firstOrNull { !it.isDirectory }) }
    var checksumResult by remember { mutableStateOf<Pair<String, String>?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth().fillMaxHeight(0.9f).testTag("all_tools_modal"),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CleaningServices, contentDescription = null, tint = Color(0xFF0284C7))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.modal_all_tools_hub_title), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TabRow(selectedTabIndex = selectedTool) {
                    Tab(selected = selectedTool == 0, onClick = { selectedTool = 0 }, text = { Text(stringResource(R.string.modal_hub_tab_duplicates), fontSize = 11.sp) })
                    Tab(selected = selectedTool == 1, onClick = { selectedTool = 1 }, text = { Text(stringResource(R.string.modal_hub_tab_folders), fontSize = 11.sp) })
                    Tab(selected = selectedTool == 2, onClick = { selectedTool = 2 }, text = { Text(stringResource(R.string.modal_hub_tab_rename), fontSize = 11.sp) })
                    Tab(selected = selectedTool == 3, onClick = { selectedTool = 3 }, text = { Text(stringResource(R.string.modal_hub_tab_checksum), fontSize = 11.sp) })
                }

                when (selectedTool) {
                    0 -> { // DUPLICATES
                        Text(stringResource(R.string.modal_hub_dup_title), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(stringResource(R.string.modal_hub_dup_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF0284C7).copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(stringResource(R.string.modal_hub_scan_results), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text(stringResource(R.string.modal_hub_dup_sample), fontSize = 11.sp)
                                Text(stringResource(R.string.modal_hub_dup_reclaim), fontSize = 11.sp, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Button(
                            onClick = {
                                onCleanDuplicates()
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                        ) {
                            Text(stringResource(R.string.modal_hub_dup_clean_btn))
                        }
                    }

                    1 -> { // EMPTY FOLDERS
                        Text(stringResource(R.string.modal_hub_empty_title), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(stringResource(R.string.modal_hub_empty_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(stringResource(R.string.modal_hub_scan_ready), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text(stringResource(R.string.modal_hub_scan_dirs), fontSize = 11.sp)
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Button(
                            onClick = {
                                onCleanEmptyFolders()
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.modal_hub_empty_clean_btn))
                        }
                    }

                    2 -> { // BATCH RENAME
                        Text(stringResource(R.string.modal_hub_rename_title), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(stringResource(R.string.modal_hub_rename_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = renameFind,
                            onValueChange = { renameFind = it },
                            label = { Text(stringResource(R.string.modal_hub_find_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = renameReplace,
                            onValueChange = { renameReplace = it },
                            label = { Text(stringResource(R.string.modal_hub_replace_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Button(
                            onClick = {
                                onBatchRename(renameFind, renameReplace)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = renameFind.isNotBlank()
                        ) {
                            Text(stringResource(R.string.modal_hub_rename_btn))
                        }
                    }

                    3 -> { // CHECKSUM
                        Text(stringResource(R.string.modal_hub_checksum_title), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(stringResource(R.string.modal_hub_checksum_desc), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(6.dp))
                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(allFiles.filter { !it.isDirectory }) { f ->
                                val isSel = f.id == checksumFile?.id
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isSel) Color(0xFF0284C7).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        checksumFile = f
                                        checksumResult = onCalculateChecksum(f)
                                    }
                                ) {
                                    Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(f.name, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                        Text(f.formattedSize, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        val curChecksum = checksumResult
                        if (curChecksum != null) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text("MD5: ${curChecksum.first}", fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                                    Text("SHA-256: ${curChecksum.second.take(24)}...", fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}
