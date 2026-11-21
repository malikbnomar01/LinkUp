package com.example.ui.screens.vault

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.SecureVaultRepository
import com.example.data.local.VaultManager
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.share.util.ShareSoundManager
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.screens.toolpages.ToolPageLayout
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * Page 4: Import Files Screen
 * Allows users to select files, configure destination folder, choose between
 * Copy to Vault vs Move to Vault, performs AES-256-GCM encryption with integrity
 * verification, attempts original deletion if Move was chosen, and reports actual result.
 */
@Composable
fun VaultImportScreen(
    availableFiles: List<FileItem>,
    vaultManager: VaultManager,
    vaultRepository: SecureVaultRepository,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryFilter by remember { mutableStateOf("All") }
    var selectedDestinationFolder by remember { mutableStateOf("Personal") }
    var showFolderDropdown by remember { mutableStateOf(false) }

    val selectedFiles = remember { mutableStateListOf<FileItem>() }

    // Dialog state
    var showImportConfirmDialog by remember { mutableStateOf(false) }
    var shouldDeleteOriginal by remember { mutableStateOf(false) } // False = Copy, True = Move

    // Import execution progress state
    var isImporting by remember { mutableStateOf(false) }
    var currentImportingFileName by remember { mutableStateOf("") }
    var importProgress by remember { mutableFloatStateOf(0f) }
    var importOutcomeMessage by remember { mutableStateOf<String?>(null) }
    var showOutcomeDialog by remember { mutableStateOf(false) }

    val filterCategories = listOf("All", "Photos", "Videos", "Documents", "Audio", "Downloads")
    val privateFolders = vaultManager.getPrivateFolders()

    // Filter available files
    val filteredFiles = remember(availableFiles, searchQuery, selectedCategoryFilter) {
        availableFiles.filter { file ->
            val matchesSearch = searchQuery.isBlank() || file.name.contains(searchQuery, ignoreCase = true)
            val matchesCategory = when (selectedCategoryFilter) {
                "All" -> true
                "Photos" -> file.category == FileCategory.IMAGES
                "Videos" -> file.category == FileCategory.VIDEOS
                "Documents" -> file.category == FileCategory.DOCUMENTS
                "Audio" -> file.category == FileCategory.AUDIO
                "Downloads" -> file.path.contains("download", ignoreCase = true) || file.path.contains("Download", ignoreCase = true)
                else -> true
            }
            matchesSearch && matchesCategory
        }
    }

    val totalSelectedSize = remember(selectedFiles.toList()) {
        selectedFiles.sumOf { it.sizeBytes }
    }

    val formattedSelectedSize = remember(totalSelectedSize) {
        val mb = totalSelectedSize / (1024.0 * 1024.0)
        val kb = totalSelectedSize / 1024.0
        if (mb >= 1.0) String.format("%.2f MB", mb) else String.format("%.1f KB", kb)
    }

    ToolPageLayout(
        title = "Import to Vault",
        icon = Icons.Default.EnhancedEncryption,
        iconBg = Color(0xFF0D9488),
        subtitle = "Select files to encrypt and isolate in private storage",
        onBack = onBack
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("vault_import_screen")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Search & Filter
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search files to import...", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF0D9488),
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    )
                )

                // Category Filter Pills
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(filterCategories) { cat ->
                        val isSelected = selectedCategoryFilter == cat
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isSelected) Color(0xFF0D9488)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                )
                                .clickable {
                                    ShareSoundManager.playClick()
                                    selectedCategoryFilter = cat
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = cat,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Destination Folder Selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Target Private Folder:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    Box {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF0D9488).copy(alpha = 0.15f))
                                .clickable { showFolderDropdown = true }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Folder, contentDescription = null, tint = Color(0xFF0D9488), modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "$selectedDestinationFolder ▾",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF0D9488)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showFolderDropdown,
                            onDismissRequest = { showFolderDropdown = false }
                        ) {
                            privateFolders.forEach { f ->
                                DropdownMenuItem(
                                    text = { Text(f, fontSize = 12.sp) },
                                    leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    onClick = {
                                        selectedDestinationFolder = f
                                        showFolderDropdown = false
                                        ShareSoundManager.playClick()
                                    }
                                )
                            }
                        }
                    }
                }

                // Selection Header (Count, Select All, Clear)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${selectedFiles.size} selected ($formattedSelectedSize)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selectedFiles.isNotEmpty()) Color(0xFF0D9488) else MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row {
                        TextButton(
                            onClick = {
                                selectedFiles.clear()
                                selectedFiles.addAll(filteredFiles)
                                ShareSoundManager.playClick()
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) {
                            Text("Select All", fontSize = 11.sp, color = Color(0xFF0D9488))
                        }

                        if (selectedFiles.isNotEmpty()) {
                            TextButton(
                                onClick = {
                                    selectedFiles.clear()
                                    ShareSoundManager.playClick()
                                },
                                contentPadding = PaddingValues(horizontal = 6.dp)
                            ) {
                                Text("Clear", fontSize = 11.sp, color = Color(0xFFEF4444))
                            }
                        }
                    }
                }

                // Available Files List
                if (filteredFiles.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No matching files found in device storage.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filteredFiles, key = { it.id }) { file ->
                            val isSelected = selectedFiles.any { it.id == file.id }
                            Card(
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) Color(0xFF0D9488).copy(alpha = 0.12f)
                                    else MaterialTheme.colorScheme.surface
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        if (isSelected) Color(0xFF0D9488) else MaterialTheme.colorScheme.outline.copy(alpha = 0.15f),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        if (isSelected) selectedFiles.removeAll { it.id == file.id }
                                        else selectedFiles.add(file)
                                        ShareSoundManager.playClick()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconButton(
                                        onClick = {
                                            if (isSelected) selectedFiles.removeAll { it.id == file.id }
                                            else selectedFiles.add(file)
                                            ShareSoundManager.playClick()
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                            contentDescription = null,
                                            tint = if (isSelected) Color(0xFF0D9488) else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(6.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(file.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${file.formattedSize} • ${file.category.displayName}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }

                // Import Bottom Action
                Button(
                    onClick = {
                        ShareSoundManager.playClick()
                        showImportConfirmDialog = true
                    },
                    enabled = selectedFiles.isNotEmpty() && !isImporting,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D9488)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("vault_confirm_import_button")
                ) {
                    Icon(Icons.Default.EnhancedEncryption, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (selectedFiles.isEmpty()) "Select Files to Import"
                        else "Import ${selectedFiles.size} Files into Vault ($formattedSelectedSize)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // In-flight progress overlay
            if (isImporting) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth(0.85f)
                            .padding(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                progress = { importProgress },
                                color = Color(0xFF0D9488),
                                modifier = Modifier.size(48.dp)
                            )
                            Text("Encrypting & Verifying Integrity", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = currentImportingFileName,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "AES-256-GCM hardware protection. Verifying read-back decryption check...",
                                fontSize = 11.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    // Workflow Dialog: Copy to Vault vs Move to Vault
    if (showImportConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showImportConfirmDialog = false },
            icon = {
                Icon(Icons.Default.EnhancedEncryption, contentDescription = null, tint = Color(0xFF0D9488), modifier = Modifier.size(28.dp))
            },
            title = {
                Text("Confirm Vault Import", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Importing ${selectedFiles.size} files ($formattedSelectedSize) into folder \"$selectedDestinationFolder\".",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text(
                        text = "Choose original file handling:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    // Option A: Copy to Vault
                    Card(
                        shape = RoundedCornerShape(8.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (!shouldDeleteOriginal) Color(0xFF0D9488).copy(alpha = 0.15f)
                            else MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { shouldDeleteOriginal = false }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = !shouldDeleteOriginal,
                                onClick = { shouldDeleteOriginal = false },
                                colors = RadioButtonDefaults.colors(selectedColor = Color(0xFF0D9488))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column {
                                Text("Copy to Vault (Recommended)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("Keeps original file in device storage.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    // Option B: Move to Vault
                    Card(
                        shape = RoundedCornerShape(8.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (shouldDeleteOriginal) Color(0xFF0D9488).copy(alpha = 0.15f)
                            else MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { shouldDeleteOriginal = true }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = shouldDeleteOriginal,
                                onClick = { shouldDeleteOriginal = true },
                                colors = RadioButtonDefaults.colors(selectedColor = Color(0xFF0D9488))
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column {
                                Text("Move to Vault (Delete Original)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("Removes original file after verified encryption.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    Text(
                        text = "Note: If Android storage restrictions prevent original deletion, the file will be safely copied and reported.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showImportConfirmDialog = false
                        isImporting = true
                        scope.launch {
                            var successCount = 0
                            var movedCount = 0
                            val total = selectedFiles.size

                            for ((index, item) in selectedFiles.withIndex()) {
                                currentImportingFileName = item.name
                                importProgress = (index.toFloat() / total.toFloat()).coerceIn(0f, 0.95f)
                                delay(60)

                                val localFile = File(item.path)
                                val outcome = vaultRepository.importFileToVault(
                                    file = localFile,
                                    folderName = selectedDestinationFolder,
                                    moveFile = shouldDeleteOriginal
                                )

                                if (outcome.success) {
                                    successCount++
                                    if (outcome.isMoved) movedCount++
                                    vaultManager.logAudit(
                                        if (outcome.isMoved) "Imported (Moved)" else "Imported (Copied)",
                                        if (outcome.isMoved) "IMPORT_MOVE" else "IMPORT_COPY",
                                        "${item.name} (${item.formattedSize}) -> $selectedDestinationFolder"
                                    )
                                }
                            }

                            importProgress = 1.0f
                            delay(100)
                            isImporting = false

                            importOutcomeMessage = if (shouldDeleteOriginal) {
                                "Encrypted $successCount of $total files into $selectedDestinationFolder. Removed $movedCount original files from storage."
                            } else {
                                "Successfully copied & encrypted $successCount of $total files into $selectedDestinationFolder."
                            }

                            ShareSoundManager.playTransferSuccess()
                            showOutcomeDialog = true
                            selectedFiles.clear()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D9488)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Start Encrypted Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Outcome Dialog
    if (showOutcomeDialog) {
        AlertDialog(
            onDismissRequest = {
                showOutcomeDialog = false
                onBack()
            },
            icon = {
                Icon(Icons.Default.Verified, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(32.dp))
            },
            title = { Text("Import Complete", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Text(importOutcomeMessage.orEmpty(), fontSize = 13.sp)
            },
            confirmButton = {
                Button(
                    onClick = {
                        showOutcomeDialog = false
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D9488)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Back to Vault")
                }
            }
        )
    }
}
