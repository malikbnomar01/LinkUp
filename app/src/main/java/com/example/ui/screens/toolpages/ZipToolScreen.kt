package com.example.ui.screens.toolpages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Unarchive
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.LinkupFolderCategory
import com.example.data.local.LinkupStorageManager
import com.example.data.model.FileItem
import com.example.data.model.StorageDevice
import com.example.data.processing.ArchiveDuplicatePolicy
import com.example.data.processing.ArchiveExtractResult
import com.example.data.processing.ArchiveInspection
import com.example.data.processing.ArchiveProgress
import com.example.data.processing.ToolResult
import com.example.ui.components.ArchiveProgressOverlayDialog
import com.example.ui.components.ExtractZipDialog
import com.example.ui.components.FolderPickerDialog
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.search.UnifiedSearchTypeFilter
import com.example.ui.theme.DarkElectricBlue
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.theme.LightPrimaryBlue
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun ZipToolScreen(
    initialTab: Int = 0,
    zipFiles: List<FileItem>,
    initialBrowsePath: String,
    quickFolders: List<Pair<String, File>>,
    listDirectoryItems: suspend (String) -> List<FileItem>,
    listSubdirectories: suspend (String) -> List<File>,
    onCreateFolder: suspend (String, String) -> Boolean,
    onCreateZip: suspend (
        sources: List<FileItem>,
        destinationDir: File,
        archiveName: String,
        password: String?,
        compressionLevel: Int,
        duplicatePolicy: ArchiveDuplicatePolicy
    ) -> ToolResult<ArchiveInspection>,
    onInspectZip: suspend (FileItem, String?) -> ToolResult<ArchiveInspection>,
    onExtractZip: suspend (
        archive: FileItem,
        destinationDir: File,
        createSubfolder: Boolean,
        password: String?,
        duplicatePolicy: ArchiveDuplicatePolicy
    ) -> ToolResult<ArchiveExtractResult>,
    onRenameZip: suspend (FileItem, String) -> Boolean,
    onShareZip: (FileItem) -> Unit,
    onDeleteZip: suspend (FileItem) -> Boolean,
    archiveProgress: ArchiveProgress? = null,
    onRefreshZipList: () -> Unit = {},
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    externalSearchQuery: String = "",
    externalTypeFilter: UnifiedSearchTypeFilter = UnifiedSearchTypeFilter.ALL,
    onClearExternalSearch: () -> Unit = {},
    onActiveTabChanged: (Int) -> Unit = {}
) {
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    val scope = rememberCoroutineScope()
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val primaryAccent = if (isDark) DarkElectricBlue else LightPrimaryBlue

    // Tab 0 state: Create ZIP
    val context = LocalContext.current
    var browsePath by remember(initialBrowsePath) { mutableStateOf(initialBrowsePath) }
    var directoryItems by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var isLoadingBrowse by remember { mutableStateOf(false) }
    val selectedSources = remember { mutableStateMapOf<String, FileItem>() }
    var destinationDir by remember(quickFolders, initialBrowsePath) {
        mutableStateOf(
            quickFolders.firstOrNull { it.first == "Linkup/Compressed" }?.second
                ?: LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.COMPRESSED)
        )
    }
    var archiveNameInput by remember { mutableStateOf("Archive.zip") }
    var userEditedName by remember { mutableStateOf(false) }
    var duplicatePolicy by remember { mutableStateOf(ArchiveDuplicatePolicy.RENAME) }
    var usePassword by remember { mutableStateOf(false) }
    var passwordInput by remember { mutableStateOf("") }
    var showDestPicker by remember { mutableStateOf(false) }
    var createStatusError by remember { mutableStateOf<String?>(null) }
    var createStatusSuccess by remember { mutableStateOf<String?>(null) }
    var isCreating by remember { mutableStateOf(false) }

    // Tab 1 state: Existing ZIP Files list
    var inspectingZipItem by remember { mutableStateOf<FileItem?>(null) }
    var inspectedInfo by remember { mutableStateOf<ArchiveInspection?>(null) }
    var inspectError by remember { mutableStateOf<String?>(null) }
    var inspectPassword by remember { mutableStateOf("") }
    var extractTargetZip by remember { mutableStateOf<FileItem?>(null) }
    var extractTargetEncrypted by remember { mutableStateOf(false) }
    var renameTargetZip by remember { mutableStateOf<FileItem?>(null) }
    var renameInputText by remember { mutableStateOf("") }
    var deleteTargetZip by remember { mutableStateOf<FileItem?>(null) }

    val filteredDirectoryItems = remember(directoryItems, externalSearchQuery, externalTypeFilter) {
        if (externalSearchQuery.isBlank() && externalTypeFilter == UnifiedSearchTypeFilter.ALL) {
            directoryItems
        } else {
            directoryItems.filter { UnifiedSearchMatcher.matchesFileItem(it, externalSearchQuery, externalTypeFilter) }
        }
    }

    LaunchedEffect(browsePath) {
        isLoadingBrowse = true
        directoryItems = listDirectoryItems(browsePath)
        isLoadingBrowse = false
    }

    LaunchedEffect(activeTab) {
        onActiveTabChanged(activeTab)
        if (activeTab == 1) {
            onRefreshZipList()
        }
    }

    LaunchedEffect(selectedSources.size) {
        if (!userEditedName) {
            archiveNameInput = when (selectedSources.size) {
                0 -> "Archive.zip"
                1 -> {
                    val only = selectedSources.values.first()
                    val stem = only.name.substringBeforeLast('.').ifBlank { only.name }
                    "$stem.zip"
                }
                else -> "LinkUp_Archive.zip"
            }
        }
    }

    archiveProgress?.let { prog ->
        ArchiveProgressOverlayDialog(progress = prog)
    }

    if (showDestPicker) {
        FolderPickerDialog(
            title = "ZIP Destination Folder",
            initialDir = destinationDir,
            quickFolders = quickFolders,
            listSubdirectories = listSubdirectories,
            onCreateFolder = onCreateFolder,
            onConfirm = { picked ->
                destinationDir = picked
                showDestPicker = false
            },
            onDismiss = { showDestPicker = false }
        )
    }

    extractTargetZip?.let { archive ->
        val defaultExtractDir = remember(quickFolders) {
            quickFolders.firstOrNull { it.first == "Linkup/Extracted" }?.second
                ?: LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.EXTRACTED)
        }
        ExtractZipDialog(
            archive = archive,
            defaultDestinationDir = defaultExtractDir,
            isEncrypted = extractTargetEncrypted,
            quickFolders = quickFolders,
            listSubdirectories = listSubdirectories,
            onCreateFolder = onCreateFolder,
            onConfirm = { destDir, createSubfolder, password, dupPolicy ->
                extractTargetZip = null
                scope.launch {
                    when (val res = onExtractZip(archive, destDir, createSubfolder, password, dupPolicy)) {
                        is ToolResult.Success -> {
                            onShowMessage(res.message)
                        }
                        is ToolResult.Error -> {
                            onShowMessage(res.message)
                        }
                    }
                }
            },
            onDismiss = { extractTargetZip = null }
        )
    }

    inspectingZipItem?.let { archive ->
        AlertDialog(
            onDismissRequest = {
                inspectingZipItem = null
                inspectedInfo = null
                inspectError = null
            },
            modifier = Modifier.testTag("zip_inspect_dialog"),
            shape = RoundedCornerShape(22.dp),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.FolderZip, contentDescription = null, tint = Color(0xFF10B981))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = archive.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = archive.parentDirectory.ifBlank { archive.path },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    inspectError?.let { err ->
                        Text(err, color = Color(0xFFEF4444), fontSize = 12.sp)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = inspectPassword,
                                onValueChange = { inspectPassword = it },
                                label = { Text("Password (if encrypted)") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    scope.launch {
                                        inspectError = null
                                        when (val r = onInspectZip(archive, inspectPassword.takeIf { it.isNotEmpty() })) {
                                            is ToolResult.Success -> inspectedInfo = r.data
                                            is ToolResult.Error -> inspectError = r.message
                                        }
                                    }
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Open")
                            }
                        }
                    }
                    inspectedInfo?.let { info ->
                        Text(
                            text = "${info.entryCount} entries • ${StorageDevice.formatBytes(info.totalUncompressedBytes)} uncompressed${if (info.isEncrypted) " • Encrypted" else ""}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryAccent
                        )
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(info.entries, key = { it.name }) { entry ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (entry.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                                        contentDescription = null,
                                        tint = if (entry.isDirectory) Color(0xFFF59E0B) else primaryAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = entry.name,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!entry.isDirectory) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = StorageDevice.formatBytes(entry.uncompressedSize),
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    } ?: if (inspectError == null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    } else Unit
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val enc = inspectedInfo?.isEncrypted == true
                        inspectingZipItem = null
                        extractTargetEncrypted = enc
                        extractTargetZip = archive
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Extract")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        inspectingZipItem = null
                        inspectedInfo = null
                        inspectError = null
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Close")
                }
            }
        )
    }

    renameTargetZip?.let { archive ->
        AlertDialog(
            onDismissRequest = { renameTargetZip = null },
            shape = RoundedCornerShape(20.dp),
            title = { Text("Rename ZIP Archive", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameInputText,
                    onValueChange = { renameInputText = it },
                    label = { Text("Archive Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("rename_zip_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val targetName = renameInputText.trim()
                        renameTargetZip = null
                        if (targetName.isNotEmpty()) {
                            scope.launch {
                                onRenameZip(archive, targetName)
                            }
                        }
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTargetZip = null }, modifier = Modifier.height(48.dp)) {
                    Text("Cancel")
                }
            }
        )
    }

    deleteTargetZip?.let { archive ->
        AlertDialog(
            onDismissRequest = { deleteTargetZip = null },
            shape = RoundedCornerShape(20.dp),
            title = { Text("Delete ZIP Archive?", fontWeight = FontWeight.Bold) },
            text = { Text("Delete '${archive.name}' from ${archive.parentDirectory}?") },
            confirmButton = {
                Button(
                    onClick = {
                        deleteTargetZip = null
                        scope.launch {
                            onDeleteZip(archive)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetZip = null }, modifier = Modifier.height(48.dp)) {
                    Text("Cancel")
                }
            }
        )
    }

    ToolPageLayout(
        title = "ZIP Tool",
        subtitle = "Create, browse & extract ZIP archives",
        icon = Icons.Default.FolderZip,
        iconBg = Color(0xFF10B981),
        onBack = onBack,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .testTag("zip_tool_screen"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Segmented Tabs: Create ZIP | ZIP Files
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    0 to "Create ZIP",
                    1 to "ZIP Files (${zipFiles.size})"
                ).forEach { (idx, label) ->
                    val selected = activeTab == idx
                    Surface(
                        color = if (selected) primaryAccent else Color.Transparent,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { activeTab = idx }
                            .testTag("zip_tool_tab_$idx")
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (activeTab == 0) {
                // Quick folder chips
                if (quickFolders.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        quickFolders.forEach { (label, folder) ->
                            FilterChip(
                                selected = browsePath == folder.absolutePath,
                                onClick = { browsePath = folder.absolutePath },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }
                }

                // Current browse bar
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val parentDir = File(browsePath).parentFile
                        IconButton(
                            onClick = {
                                if (parentDir != null && parentDir.canRead()) {
                                    browsePath = parentDir.absolutePath
                                }
                            },
                            enabled = parentDir != null && parentDir.canRead(),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Parent folder")
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = File(browsePath).name.ifBlank { "Storage" },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = browsePath,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (selectedSources.isNotEmpty()) {
                            TextButton(onClick = { selectedSources.clear() }) {
                                Text("Clear (${selectedSources.size})", fontSize = 11.sp)
                            }
                        }
                    }
                }

                // File & Folder Browser List
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (isLoadingBrowse) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else if (filteredDirectoryItems.isEmpty()) {
                        if (externalSearchQuery.isNotBlank() || externalTypeFilter != UnifiedSearchTypeFilter.ALL) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                UnifiedSearchEmptyState(
                                    query = externalSearchQuery,
                                    onClearSearch = onClearExternalSearch
                                )
                            }
                        } else {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "This folder is empty",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filteredDirectoryItems, key = { it.path }) { item ->
                                val isChecked = selectedSources.containsKey(item.path)
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isChecked) primaryAccent.copy(alpha = 0.14f)
                                        else MaterialTheme.colorScheme.surface
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (item.isDirectory) {
                                                browsePath = item.path
                                            } else {
                                                if (isChecked) selectedSources.remove(item.path)
                                                else selectedSources[item.path] = item
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = isChecked,
                                            onCheckedChange = { checked ->
                                                if (checked) selectedSources[item.path] = item
                                                else selectedSources.remove(item.path)
                                            }
                                        )
                                        Icon(
                                            imageVector = if (item.isDirectory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
                                            contentDescription = null,
                                            tint = if (item.isDirectory) Color(0xFFF59E0B) else primaryAccent,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.name,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (item.isDirectory) "Folder • Tap to open" else item.formattedSize,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Destination + Filename + Create ZIP action panel
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                .clickable { showDestPicker = true }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("zip_tool_destination_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = Color(0xFFF59E0B),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Destination Folder", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = destinationDir.absolutePath,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text("Choose", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = primaryAccent)
                        }

                        OutlinedTextField(
                            value = archiveNameInput,
                            onValueChange = {
                                archiveNameInput = it
                                userEditedName = true
                                createStatusError = null
                            },
                            label = { Text("ZIP Filename") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("zip_tool_filename_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(
                                ArchiveDuplicatePolicy.RENAME to "Rename",
                                ArchiveDuplicatePolicy.OVERWRITE to "Overwrite",
                                ArchiveDuplicatePolicy.FAIL to "Error"
                            ).forEach { (policy, label) ->
                                FilterChip(
                                    selected = duplicatePolicy == policy,
                                    onClick = { duplicatePolicy = policy },
                                    label = { Text(label, fontSize = 10.sp) }
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            FilterChip(
                                selected = usePassword,
                                onClick = { usePassword = !usePassword },
                                leadingIcon = {
                                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(14.dp))
                                },
                                label = { Text("AES", fontSize = 10.sp) }
                            )
                        }

                        if (usePassword) {
                            OutlinedTextField(
                                value = passwordInput,
                                onValueChange = { passwordInput = it },
                                label = { Text("Optional AES-256 Password") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        createStatusError?.let { msg ->
                            Text(msg, color = Color(0xFFEF4444), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        createStatusSuccess?.let { msg ->
                            Text(msg, color = Color(0xFF10B981), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }

                        Button(
                            onClick = {
                                val trimmedName = archiveNameInput.trim()
                                if (trimmedName.isEmpty() || trimmedName.contains('/')) {
                                    createStatusError = "Enter a valid ZIP filename."
                                    return@Button
                                }
                                if (usePassword && passwordInput.isBlank()) {
                                    createStatusError = "Enter a password or disable AES encryption."
                                    return@Button
                                }
                                val sourcesList = selectedSources.values.toList()
                                scope.launch {
                                    isCreating = true
                                    createStatusError = null
                                    createStatusSuccess = null
                                    val finalName = if (trimmedName.endsWith(".zip", ignoreCase = true)) trimmedName else "$trimmedName.zip"
                                    when (val res = onCreateZip(
                                        sourcesList,
                                        destinationDir,
                                        finalName,
                                        passwordInput.takeIf { usePassword && it.isNotBlank() },
                                        5,
                                        duplicatePolicy
                                    )) {
                                        is ToolResult.Success -> {
                                            createStatusSuccess = res.message
                                            selectedSources.clear()
                                            onShowMessage(res.message)
                                            onRefreshZipList()
                                        }
                                        is ToolResult.Error -> {
                                            createStatusError = res.message
                                        }
                                    }
                                    isCreating = false
                                }
                            },
                            enabled = selectedSources.isNotEmpty() && !isCreating,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("zip_tool_create_button")
                        ) {
                            Icon(Icons.Default.Archive, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "ZIP (${selectedSources.size} selected)",
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            } else {
                // Tab 1: Existing ZIP Files list
                val visibleZips = remember(zipFiles, externalSearchQuery) {
                    if (externalSearchQuery.isBlank()) zipFiles
                    else zipFiles.filter {
                        UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, it.name, it.parentDirectory)
                    }
                }

                if (visibleZips.isEmpty()) {
                    if (externalSearchQuery.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            UnifiedSearchEmptyState(
                                query = externalSearchQuery,
                                onClearSearch = onClearExternalSearch
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    imageVector = Icons.Default.FolderZip,
                                    contentDescription = null,
                                    tint = Color.Gray,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text("No ZIP files found", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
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
                        items(visibleZips, key = { it.path }) { zipItem ->
                            var menuExpanded by remember { mutableStateOf(false) }
                            val storageLocation = zipItem.parentDirectory.ifBlank {
                                File(zipItem.path).parent ?: ""
                            }
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        inspectingZipItem = zipItem
                                        inspectedInfo = null
                                        inspectError = null
                                        inspectPassword = ""
                                        scope.launch {
                                            when (val r = onInspectZip(zipItem, null)) {
                                                is ToolResult.Success -> inspectedInfo = r.data
                                                is ToolResult.Error -> inspectError = r.message
                                            }
                                        }
                                    }
                                    .testTag("zip_file_card_${zipItem.name}")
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
                                            .background(Color(0xFF10B981).copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.FolderZip,
                                            contentDescription = zipItem.name,
                                            tint = Color(0xFF10B981),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = zipItem.name,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = zipItem.formattedSize,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = primaryAccent
                                        )
                                        Text(
                                            text = storageLocation,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            scope.launch {
                                                val enc = (onInspectZip(zipItem, null) as? ToolResult.Success)?.data?.isEncrypted == true
                                                extractTargetEncrypted = enc
                                                extractTargetZip = zipItem
                                            }
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Unarchive,
                                            contentDescription = "Extract ${zipItem.name}",
                                            tint = Color(0xFF00A8FF)
                                        )
                                    }

                                    Box {
                                        IconButton(
                                            onClick = { menuExpanded = true },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Default.MoreVert, contentDescription = "More actions")
                                        }
                                        DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Open") },
                                                leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    inspectingZipItem = zipItem
                                                    inspectedInfo = null
                                                    inspectError = null
                                                    inspectPassword = ""
                                                    scope.launch {
                                                        when (val r = onInspectZip(zipItem, null)) {
                                                            is ToolResult.Success -> inspectedInfo = r.data
                                                            is ToolResult.Error -> inspectError = r.message
                                                        }
                                                    }
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Extract") },
                                                leadingIcon = { Icon(Icons.Default.Unarchive, contentDescription = null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    scope.launch {
                                                        val enc = (onInspectZip(zipItem, null) as? ToolResult.Success)?.data?.isEncrypted == true
                                                        extractTargetEncrypted = enc
                                                        extractTargetZip = zipItem
                                                    }
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Rename") },
                                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    renameInputText = zipItem.name
                                                    renameTargetZip = zipItem
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Share") },
                                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    onShareZip(zipItem)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                                leadingIcon = {
                                                    Icon(
                                                        Icons.Default.Delete,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                },
                                                onClick = {
                                                    menuExpanded = false
                                                    deleteTargetZip = zipItem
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
}
