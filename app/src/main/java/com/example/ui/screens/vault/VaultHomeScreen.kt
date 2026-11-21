package com.example.ui.screens.vault

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Note
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.SecureVaultRepository
import com.example.data.local.VaultManager
import com.example.data.model.SecureVaultItem
import com.example.share.util.ShareSoundManager
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.screens.toolpages.ToolPageLayout
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Page 3: Vault Home Screen
 * Displays categorized personal files, private folders, search & sort, storage metrics,
 * multi-select bulk operations, and decrypted on-the-fly preview.
 */
@Composable
fun VaultHomeScreen(
    vaultManager: VaultManager,
    vaultRepository: SecureVaultRepository,
    onOpenImport: () -> Unit,
    onOpenSettings: () -> Unit,
    onLockVault: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val allItems by vaultRepository.allSecuredItems.collectAsState(initial = emptyList())
    val totalSizeBytes by vaultRepository.totalSize.collectAsState(initial = 0L)

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var selectedFolder by remember { mutableStateOf("All") }
    var sortBy by remember { mutableStateOf(VaultSortBy.DATE_DESC) }
    var isGridView by remember { mutableStateOf(false) }

    // Multi-select state
    var isMultiSelectMode by remember { mutableStateOf(false) }
    val selectedItemIds = remember { mutableStateListOf<Long>() }

    // Dialog states
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderNameInput by remember { mutableStateOf("") }
    var showMoveFolderDialog by remember { mutableStateOf(false) }
    var itemToMove by remember { mutableStateOf<SecureVaultItem?>(null) }
    var itemToDelete by remember { mutableStateOf<SecureVaultItem?>(null) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }

    // Preview state
    var previewItem by remember { mutableStateOf<SecureVaultItem?>(null) }
    var decryptedPreviewBytes by remember { mutableStateOf<ByteArray?>(null) }
    var decryptedPreviewText by remember { mutableStateOf<String?>(null) }
    var isDecryptingPreview by remember { mutableStateOf(false) }

    val categories = listOf("All", "Photos", "Videos", "Documents", "Audio", "Other Files")
    val privateFolders = remember(vaultManager.getPrivateFolders()) {
        listOf("All") + vaultManager.getPrivateFolders()
    }

    // Filter and sort items
    val filteredItems = remember(allItems, searchQuery, selectedCategory, selectedFolder, sortBy) {
        allItems.filter { item ->
            val matchesSearch = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                (item.originalFileName?.contains(searchQuery, ignoreCase = true) == true)

            val matchesCategory = when (selectedCategory) {
                "All" -> true
                "Photos" -> item.itemType == "IMAGE" || item.category == "Photos"
                "Videos" -> item.itemType == "VIDEO" || item.category == "Videos"
                "Documents" -> item.itemType == "DOCUMENT" || item.category == "Documents"
                "Audio" -> item.itemType == "AUDIO" || item.category == "Audio"
                "Other Files" -> item.itemType != "IMAGE" && item.itemType != "VIDEO" && item.itemType != "DOCUMENT" && item.itemType != "AUDIO"
                else -> true
            }

            val matchesFolder = selectedFolder == "All" || item.folderName == selectedFolder

            matchesSearch && matchesCategory && matchesFolder
        }.sortedWith { a, b ->
            when (sortBy) {
                VaultSortBy.DATE_DESC -> b.timestamp.compareTo(a.timestamp)
                VaultSortBy.DATE_ASC -> a.timestamp.compareTo(b.timestamp)
                VaultSortBy.NAME_ASC -> a.title.compareTo(b.title, ignoreCase = true)
                VaultSortBy.NAME_DESC -> b.title.compareTo(a.title, ignoreCase = true)
                VaultSortBy.SIZE_DESC -> b.sizeBytes.compareTo(a.sizeBytes)
                VaultSortBy.SIZE_ASC -> a.sizeBytes.compareTo(b.sizeBytes)
            }
        }
    }

    ToolPageLayout(
        title = "Private Vault",
        icon = Icons.Default.EnhancedEncryption,
        iconBg = Color(0xFF0D9488),
        subtitle = "Encrypted Hardware Protected Space",
        onBack = onLockVault
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("vault_home_screen")
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Top Action Row: Lock button, Settings button, Multi-select toggle
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlassmorphicBadge(
                                text = "AES-256-GCM SECURE",
                                badgeColor = Color(0xFF0D9488)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${allItems.size} items",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            // Multi-select toggle
                            IconButton(onClick = {
                                isMultiSelectMode = !isMultiSelectMode
                                if (!isMultiSelectMode) selectedItemIds.clear()
                                ShareSoundManager.playClick()
                            }) {
                                Icon(
                                    imageVector = if (isMultiSelectMode) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                    contentDescription = "Multi-select",
                                    tint = if (isMultiSelectMode) Color(0xFF0D9488) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            // Settings
                            IconButton(onClick = {
                                ShareSoundManager.playClick()
                                onOpenSettings()
                            }) {
                                Icon(Icons.Default.Settings, contentDescription = "Settings", modifier = Modifier.size(20.dp))
                            }

                            // Lock Now Button
                            IconButton(onClick = {
                                ShareSoundManager.playClick()
                                vaultManager.logAudit("Vault Locked", "SETTINGS", "User initiated manual lock")
                                onLockVault()
                            }) {
                                Icon(Icons.Default.Lock, contentDescription = "Lock Vault", tint = Color(0xFFEF4444), modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }

                // Storage Metrics Banner
                item {
                    VaultStorageMetricsCard(
                        totalFiles = allItems.size,
                        totalSizeBytes = totalSizeBytes ?: 0L
                    )
                }

                // Search Bar & Sorting
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search private files...", fontSize = 13.sp) },
                            leadingIcon = {
                                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF0D9488),
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                            )
                        )

                        // Grid vs List view toggle
                        IconButton(
                            onClick = { isGridView = !isGridView },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = if (isGridView) Icons.Default.ViewAgenda else Icons.Default.GridView,
                                contentDescription = "Toggle View",
                                tint = Color(0xFF0D9488),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Category Filter Pills
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(categories) { cat ->
                            val isSelected = selectedCategory == cat
                            val count = remember(allItems, cat) {
                                if (cat == "All") allItems.size
                                else allItems.count {
                                    when (cat) {
                                        "Photos" -> it.itemType == "IMAGE" || it.category == "Photos"
                                        "Videos" -> it.itemType == "VIDEO" || it.category == "Videos"
                                        "Documents" -> it.itemType == "DOCUMENT" || it.category == "Documents"
                                        "Audio" -> it.itemType == "AUDIO" || it.category == "Audio"
                                        else -> it.itemType != "IMAGE" && it.itemType != "VIDEO" && it.itemType != "DOCUMENT" && it.itemType != "AUDIO"
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isSelected) Color(0xFF0D9488)
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    )
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        selectedCategory = cat
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = cat,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "($count)",
                                        fontSize = 10.sp,
                                        color = if (isSelected) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Private Folders Horizontal Bar
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Private Folders", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            TextButton(
                                onClick = { showNewFolderDialog = true },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFF0D9488))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("New Folder", fontSize = 11.sp, color = Color(0xFF0D9488), fontWeight = FontWeight.Bold)
                            }
                        }

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(privateFolders) { folder ->
                                val isSelected = selectedFolder == folder
                                val count = remember(allItems, folder) {
                                    if (folder == "All") allItems.size
                                    else allItems.count { it.folderName == folder }
                                }

                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isSelected) Color(0xFF0D9488).copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface)
                                        .border(
                                            1.dp,
                                            if (isSelected) Color(0xFF0D9488) else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable {
                                            ShareSoundManager.playClick()
                                            selectedFolder = folder
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.Folder,
                                            contentDescription = null,
                                            tint = if (isSelected) Color(0xFF0D9488) else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = folder,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) Color(0xFF0D9488) else MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "($count)",
                                            fontSize = 9.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Multi-select Action Bar
                if (isMultiSelectMode && selectedItemIds.isNotEmpty()) {
                    item {
                        Card(
                            shape = RoundedCornerShape(10.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF0D9488).copy(alpha = 0.12f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${selectedItemIds.size} selected",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF0D9488)
                                )

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    // Export / Restore selected
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                val destDir = context.getExternalFilesDir(null) ?: context.filesDir
                                                var exportedCount = 0
                                                val toExport = allItems.filter { selectedItemIds.contains(it.id) }
                                                for (item in toExport) {
                                                    if (vaultRepository.restoreFileFromVault(item, destDir)) {
                                                        exportedCount++
                                                    }
                                                }
                                                ShareSoundManager.playTransferSuccess()
                                                vaultManager.logAudit("Bulk Export", "EXPORT", "Exported $exportedCount files")
                                                onShowMessage("Restored $exportedCount files to Downloads")
                                                selectedItemIds.clear()
                                                isMultiSelectMode = false
                                            }
                                        },
                                        shape = RoundedCornerShape(6.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D9488)),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Export", fontSize = 11.sp)
                                    }

                                    // Delete selected
                                    Button(
                                        onClick = {
                                            showDeleteConfirmation = true
                                        },
                                        shape = RoundedCornerShape(6.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Delete", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // File Items
                if (filteredItems.isEmpty()) {
                    item {
                        EmptyVaultState(
                            hasItemsInVault = allItems.isNotEmpty(),
                            onImportClick = onOpenImport
                        )
                    }
                } else {
                    items(filteredItems, key = { it.id }) { item ->
                        val isSelected = selectedItemIds.contains(item.id)
                        VaultFileItemRow(
                            item = item,
                            isMultiSelectMode = isMultiSelectMode,
                            isSelected = isSelected,
                            onToggleSelect = {
                                if (isSelected) selectedItemIds.remove(item.id)
                                else selectedItemIds.add(item.id)
                                ShareSoundManager.playClick()
                            },
                            onPreview = {
                                previewItem = item
                                isDecryptingPreview = true
                                scope.launch {
                                    if (item.itemType == "NOTE") {
                                        decryptedPreviewText = vaultRepository.decryptNote(item)
                                        decryptedPreviewBytes = null
                                    } else {
                                        val bytes = vaultRepository.decryptFileBytes(item)
                                        decryptedPreviewBytes = bytes
                                        decryptedPreviewText = if (bytes != null && (item.fileExtension == "txt" || item.fileExtension == "json")) {
                                            String(bytes, Charsets.UTF_8)
                                        } else null
                                    }
                                    isDecryptingPreview = false
                                }
                            },
                            onExport = {
                                scope.launch {
                                    val destDir = context.getExternalFilesDir(null) ?: context.filesDir
                                    val success = vaultRepository.restoreFileFromVault(item, destDir)
                                    if (success) {
                                        ShareSoundManager.playTransferSuccess()
                                        vaultManager.logAudit("Exported File", "EXPORT", item.title)
                                        onShowMessage("Decrypted & saved to storage: ${item.originalFileName ?: item.title}")
                                    } else {
                                        ShareSoundManager.playTransferError()
                                        onShowMessage("Export failed")
                                    }
                                }
                            },
                            onMoveToFolder = {
                                itemToMove = item
                                showMoveFolderDialog = true
                            },
                            onDelete = {
                                itemToDelete = item
                            }
                        )
                    }
                }
            }

            // Floating Action Button: Add Files
            FloatingActionButton(
                onClick = {
                    ShareSoundManager.playClick()
                    onOpenImport()
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .testTag("vault_add_files_fab"),
                containerColor = Color(0xFF0D9488),
                contentColor = Color.White,
                shape = CircleShape
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Files to Vault")
            }
        }
    }

    // Dialog: Create New Folder
    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("New Private Folder", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newFolderNameInput,
                    onValueChange = { newFolderNameInput = it },
                    placeholder = { Text("e.g. Taxes, Passports, Private Photos", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newFolderNameInput.isNotBlank()) {
                            vaultManager.addPrivateFolder(newFolderNameInput.trim())
                            ShareSoundManager.playTransferSuccess()
                            onShowMessage("Created folder: $newFolderNameInput")
                            newFolderNameInput = ""
                            showNewFolderDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D9488)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Dialog: Move to Folder
    if (showMoveFolderDialog && itemToMove != null) {
        val target = itemToMove!!
        AlertDialog(
            onDismissRequest = {
                showMoveFolderDialog = false
                itemToMove = null
            },
            title = { Text("Move to Private Folder", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(vaultManager.getPrivateFolders()) { f ->
                        Card(
                            shape = RoundedCornerShape(8.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (target.folderName == f) Color(0xFF0D9488).copy(alpha = 0.15f)
                                else MaterialTheme.colorScheme.surface
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch {
                                        vaultRepository.moveToFolder(target, f)
                                        ShareSoundManager.playClick()
                                        vaultManager.logAudit("Moved Folder", "SETTINGS", "${target.title} -> $f")
                                        onShowMessage("Moved to $f")
                                        showMoveFolderDialog = false
                                        itemToMove = null
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Folder, contentDescription = null, tint = Color(0xFF0D9488), modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(f, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = {
                    showMoveFolderDialog = false
                    itemToMove = null
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Dialog: Decrypted Preview Modal
    previewItem?.let { item ->
        AlertDialog(
            onDismissRequest = {
                previewItem = null
                decryptedPreviewBytes = null
                decryptedPreviewText = null
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Visibility, contentDescription = null, tint = Color(0xFF0D9488), modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = item.originalFileName ?: item.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isDecryptingPreview) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Color(0xFF0D9488))
                        Text("Decrypting in memory...", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (decryptedPreviewBytes != null && item.itemType == "IMAGE") {
                        val bitmap = remember(decryptedPreviewBytes) {
                            try {
                                BitmapFactory.decodeByteArray(decryptedPreviewBytes, 0, decryptedPreviewBytes!!.size)
                            } catch (e: Exception) {
                                null
                            }
                        }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "Decrypted photo",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(240.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        } else {
                            Text("Image preview format not supported.", fontSize = 12.sp)
                        }
                    } else if (decryptedPreviewText != null) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = decryptedPreviewText!!,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(10.dp),
                                maxLines = 10
                            )
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(resolveVaultIcon(item.itemType), contentDescription = null, tint = Color(0xFF0D9488), modifier = Modifier.size(48.dp))
                            Text("Protected File: ${item.formattedSize}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("Type: ${item.itemType} • Folder: ${item.folderName}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Encrypted with AES-256-GCM. Ready for safe export.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val destDir = context.getExternalFilesDir(null) ?: context.filesDir
                            vaultRepository.restoreFileFromVault(item, destDir)
                            ShareSoundManager.playTransferSuccess()
                            vaultManager.logAudit("Exported File", "EXPORT", item.title)
                            onShowMessage("Restored to storage: ${item.originalFileName ?: item.title}")
                            previewItem = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D9488)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    previewItem = null
                    decryptedPreviewBytes = null
                    decryptedPreviewText = null
                }) {
                    Text("Close")
                }
            }
        )
    }

    // Dialog: Delete Single Item
    itemToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Permanently Delete", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = { Text("Permanently remove \"${target.title}\" from Vault? The encrypted data will be shredded.", fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            vaultRepository.deleteSecuredItem(target)
                            ShareSoundManager.playTransferError()
                            vaultManager.logAudit("Deleted Item", "DELETE", target.title)
                            onShowMessage("Permanently deleted")
                            itemToDelete = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Dialog: Delete Bulk Items
    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text("Delete ${selectedItemIds.size} Items", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = { Text("Permanently destroy ${selectedItemIds.size} encrypted items? This cannot be undone.", fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            for (id in selectedItemIds) {
                                vaultRepository.deleteSecuredItemById(id)
                            }
                            ShareSoundManager.playTransferError()
                            vaultManager.logAudit("Bulk Delete", "DELETE", "Shredded ${selectedItemIds.size} files")
                            onShowMessage("Deleted ${selectedItemIds.size} items")
                            selectedItemIds.clear()
                            isMultiSelectMode = false
                            showDeleteConfirmation = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Delete All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun VaultStorageMetricsCard(totalFiles: Int, totalSizeBytes: Long) {
    val formattedTotal = remember(totalSizeBytes) {
        val mb = totalSizeBytes / (1024.0 * 1024.0)
        val kb = totalSizeBytes / 1024.0
        if (mb >= 1.0) String.format("%.2f MB", mb) else String.format("%.1f KB", kb)
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF0D9488).copy(alpha = 0.35f), RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Encrypted Storage Used", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formattedTotal, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text("$totalFiles private files protected", fontSize = 11.sp, color = Color(0xFF0D9488), fontWeight = FontWeight.SemiBold)
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0D9488).copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Security, contentDescription = null, tint = Color(0xFF0D9488), modifier = Modifier.size(24.dp))
            }
        }
    }
}

@Composable
private fun VaultFileItemRow(
    item: SecureVaultItem,
    isMultiSelectMode: Boolean,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onPreview: () -> Unit,
    onExport: () -> Unit,
    onMoveToFolder: () -> Unit,
    onDelete: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    val dateFormat = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }
    val dateStr = remember(item.timestamp) { dateFormat.format(Date(item.timestamp)) }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) Color(0xFF0D9488).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (isSelected) Color(0xFF0D9488) else MaterialTheme.colorScheme.outline.copy(alpha = 0.15f),
                RoundedCornerShape(12.dp)
            )
            .clickable {
                if (isMultiSelectMode) onToggleSelect() else onPreview()
            }
            .testTag("vault_item_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isMultiSelectMode) {
                IconButton(onClick = onToggleSelect, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = "Select",
                        tint = if (isSelected) Color(0xFF0D9488) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
            }

            // Thumbnail / Icon
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(resolveCategoryColor(item.itemType).copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = resolveVaultIcon(item.itemType),
                    contentDescription = null,
                    tint = resolveCategoryColor(item.itemType),
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.originalFileName ?: item.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(item.formattedSize, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("•", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(dateStr, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("•", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = item.folderName,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF0D9488)
                    )
                }
            }

            // 3-dot dropdown menu
            Box {
                IconButton(onClick = { showMenu = true }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Options", modifier = Modifier.size(18.dp))
                }

                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Preview", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        onClick = { showMenu = false; onPreview() }
                    )
                    DropdownMenuItem(
                        text = { Text("Export / Restore", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        onClick = { showMenu = false; onExport() }
                    )
                    DropdownMenuItem(
                        text = { Text("Move to Folder", fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Default.DriveFileMove, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        onClick = { showMenu = false; onMoveToFolder() }
                    )
                    DropdownMenuItem(
                        text = { Text("Permanently Delete", fontSize = 12.sp, color = Color(0xFFEF4444)) },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp)) },
                        onClick = { showMenu = false; onDelete() }
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyVaultState(hasItemsInVault: Boolean, onImportClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.EnhancedEncryption,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.size(54.dp)
            )
            Text(
                text = if (hasItemsInVault) "No files match filter" else "Your Vault is Empty",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Import personal photos, videos, and documents to encrypt them securely.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
            Button(
                onClick = onImportClick,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0D9488))
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Files to Vault", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun resolveVaultIcon(itemType: String): ImageVector {
    return when (itemType) {
        "IMAGE" -> Icons.Default.Image
        "VIDEO" -> Icons.Default.VideoLibrary
        "DOCUMENT" -> Icons.Default.Description
        "AUDIO" -> Icons.Default.Audiotrack
        "NOTE" -> Icons.Default.Note
        else -> Icons.Default.InsertDriveFile
    }
}

private fun resolveCategoryColor(itemType: String): Color {
    return when (itemType) {
        "IMAGE" -> Color(0xFF0284C7)
        "VIDEO" -> Color(0xFFEF4444)
        "DOCUMENT" -> Color(0xFF10B981)
        "AUDIO" -> Color(0xFFF59E0B)
        "NOTE" -> Color(0xFF6366F1)
        else -> Color(0xFF0D9488)
    }
}
