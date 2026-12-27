package com.example.ui.screens.premium.blocknote

import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.BackupValidationResult
import com.example.data.local.BlockNoteBackupEntry
import com.example.data.local.BlockNoteBackupManager
import com.example.data.local.BlockNoteStorageManager
import com.example.data.local.NoteRepository
import com.example.data.model.Note
import com.example.share.util.ShareSoundManager
import com.example.util.BiometricAuthHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BlockNoteDataSecurityScreen(
    noteRepository: NoteRepository,
    onOpenNote: (Note) -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Locked", "Archive", "Trash", "Backups")

    val privateNotes by noteRepository.privateNotes.collectAsState(initial = emptyList())
    val archivedNotes by noteRepository.archivedNotes.collectAsState(initial = emptyList())
    val trashedNotes by noteRepository.trashedNotes.collectAsState(initial = emptyList())

    var backups by remember { mutableStateOf<List<BlockNoteBackupEntry>>(emptyList()) }
    var showEmptyTrashDialog by remember { mutableStateOf(false) }
    var pendingRestoreFile by remember { mutableStateOf<File?>(null) }
    var pendingValidation by remember { mutableStateOf<BackupValidationResult?>(null) }
    var pendingDeleteBackup by remember { mutableStateOf<BlockNoteBackupEntry?>(null) }

    fun reloadBackups() {
        scope.launch {
            backups = withContext(Dispatchers.IO) { BlockNoteBackupManager.listBackups(context) }
        }
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == 3) {
            reloadBackups()
        }
    }

    val importZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val copied = withContext(Dispatchers.IO) {
                    val backupsDir = BlockNoteStorageManager.getSubfolder(context, com.example.data.local.BlocNoteSubfolder.BACKUPS)
                    val dest = File(backupsDir, "imported_backup_${System.currentTimeMillis()}.zip")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(dest).use { output -> input.copyTo(output) }
                    }
                    dest
                }
                val validation = BlockNoteBackupManager.validateBackup(copied)
                if (!validation.isValid) {
                    copied.delete()
                    onShowMessage("Invalid backup ZIP: ${validation.errorMessage}")
                } else {
                    reloadBackups()
                    pendingRestoreFile = copied
                    pendingValidation = validation
                }
            }
        }
    }

    BackHandler { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(14.dp)
            .testTag("block_note_data_security_screen")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("security_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text("Vault, Trash & Backups", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }

        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            containerColor = Color.Transparent,
            edgePadding = 0.dp,
            contentColor = Color(0xFF0284C7),
            modifier = Modifier.padding(vertical = 6.dp)
        ) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = {
                        BlockNotePrefs.playClickIfEnabled(context)
                        selectedTab = index
                    },
                    text = {
                        Text(
                            text = title,
                            fontSize = 12.5.sp,
                            fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    modifier = Modifier.testTag("security_tab_${title.lowercase()}")
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        when (selectedTab) {
            0 -> {
                // Tab 0: Locked Notes
                Column(modifier = Modifier.fillMaxSize()) {
                    Text(
                        text = "Locked notes require Fingerprint or Device PIN / Password to open or unlock individually.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    if (privateNotes.isEmpty()) {
                        EmptyStateNotice("No locked notes.")
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(privateNotes, key = { it.id }) { note ->
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, Color(0xFFEF4444).copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(note.title.ifBlank { "Untitled" }, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                                Text("Protected individually", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Row {
                                            TextButton(onClick = { onOpenNote(note) }) {
                                                Text("Open", fontSize = 12.sp, color = Color(0xFF0284C7))
                                            }
                                            IconButton(onClick = {
                                                BiometricAuthHelper.authenticate(
                                                    context = context,
                                                    title = "Unlock Note",
                                                    subtitle = "Verify identity to remove lock from \"${note.title.ifBlank { "Note" }}\"",
                                                    allowDeviceCredential = true,
                                                    onSuccess = {
                                                        scope.launch { noteRepository.setLocked(note, false) }
                                                        onShowMessage("Note unlocked")
                                                    },
                                                    onError = { onShowMessage(it) }
                                                )
                                            }) {
                                                Icon(Icons.Default.LockOpen, contentDescription = "Remove lock", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            1 -> {
                // Tab 1: Archive
                Column(modifier = Modifier.fillMaxSize()) {
                    Text(
                        text = "Archived notes hidden from main feed without deleting files.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    if (archivedNotes.isEmpty()) {
                        EmptyStateNotice("No archived notes.")
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(archivedNotes, key = { it.id }) { note ->
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(note.title.ifBlank { "Untitled" }, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                            Text(note.notebookName, fontSize = 11.sp, color = Color(0xFF0284C7))
                                        }
                                        Button(
                                            onClick = {
                                                scope.launch { noteRepository.unarchiveNote(note) }
                                                onShowMessage("Restored to ${note.notebookName}")
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                                        ) {
                                            Text("Restore", fontSize = 11.5.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            2 -> {
                // Tab 2: Trash & Recovery
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${trashedNotes.size} notes in trash", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (trashedNotes.isNotEmpty()) {
                            TextButton(
                                onClick = { showEmptyTrashDialog = true },
                                modifier = Modifier.testTag("empty_trash_btn")
                            ) {
                                Text("Empty Trash", fontSize = 12.sp, color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    if (trashedNotes.isEmpty()) {
                        EmptyStateNotice("Trash is empty.")
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(trashedNotes, key = { it.id }) { note ->
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(note.title.ifBlank { "Untitled" }, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                            Text("In Trash", fontSize = 11.sp, color = Color(0xFFEF4444))
                                        }
                                        Row {
                                            IconButton(onClick = {
                                                scope.launch { noteRepository.restoreFromTrash(note) }
                                                onShowMessage("Restored from Trash")
                                            }) {
                                                Icon(Icons.Default.Restore, contentDescription = "Restore note", tint = Color(0xFF10B981))
                                            }
                                            IconButton(onClick = {
                                                BiometricAuthHelper.authenticate(
                                                    context = context,
                                                    title = "Delete Note Permanently",
                                                    subtitle = "Confirm identity to permanently erase note",
                                                    allowDeviceCredential = true,
                                                    onSuccess = {
                                                        scope.launch {
                                                            noteRepository.deleteNote(note)
                                                            BlockNoteStorageManager.deleteRichNoteFiles(context, note.id)
                                                        }
                                                        onShowMessage("Permanently deleted")
                                                    },
                                                    onError = { onShowMessage(it) }
                                                )
                                            }) {
                                                Icon(Icons.Default.DeleteForever, contentDescription = "Delete forever", tint = Color(0xFFEF4444))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            3 -> {
                // Tab 3: Offline ZIP Backups (Linkup/Bloc Note/Backups/)
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF0284C7).copy(alpha = 0.12f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Offline ZIP Backup & Restore",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF0284C7)
                            )
                            Text(
                                "Bundles text, rich formatting, checklists, images, drawings, mind maps, folders, and appearance inside Linkup/Bloc Note/Backups/.",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            BlockNoteBackupManager.backupAllNotes(
                                                context = context,
                                                noteRepository = noteRepository
                                            ).onSuccess { file ->
                                                reloadBackups()
                                                BlockNotePrefs.playSuccessIfEnabled(context)
                                                onShowMessage("Backup created: ${file.name}")
                                            }.onFailure { err ->
                                                onShowMessage("Backup failed: ${err.localizedMessage}")
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                                    modifier = Modifier.testTag("backup_create_full_btn")
                                ) {
                                    Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Backup All", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = { importZipLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Import ZIP", fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    if (backups.isEmpty()) {
                        EmptyStateNotice("No backup ZIP files yet in Linkup/Bloc Note/Backups/.")
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(backups, key = { it.file.absolutePath }) { entry ->
                                val dateStr = remember(entry.createdAtMillis) {
                                    SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()).format(Date(entry.createdAtMillis))
                                }
                                val sizeStr = remember(entry.sizeBytes) {
                                    Formatter.formatShortFileSize(context, entry.sizeBytes)
                                }
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("backup_entry_${entry.name}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Icon(Icons.Default.FolderZip, contentDescription = null, tint = Color(0xFF0284C7))
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(entry.name, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                                Text("${entry.noteCount} notes • $sizeStr • $dateStr", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Row {
                                            TextButton(
                                                onClick = {
                                                    scope.launch {
                                                        val file = entry.file
                                                        val validation = BlockNoteBackupManager.validateBackup(file)
                                                        if (!validation.isValid) {
                                                            onShowMessage("Backup invalid: ${validation.errorMessage}")
                                                        } else {
                                                            pendingRestoreFile = file
                                                            pendingValidation = validation
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.testTag("backup_restore_${entry.name}")
                                            ) {
                                                Text("Restore", fontSize = 12.sp, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                                            }
                                            IconButton(onClick = { pendingDeleteBackup = entry }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete backup", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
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

    // Overwrite Confirmation Before Restoring Backup
    val restoreTarget = pendingRestoreFile
    val validation = pendingValidation
    if (restoreTarget != null && validation != null) {
        AlertDialog(
            onDismissRequest = {
                pendingRestoreFile = null
                pendingValidation = null
            },
            title = { Text("Restore Backup (${validation.noteCount} Notes)", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Do you want to overwrite existing notes that share the same title & notebook, or keep existing notes and restore only missing items?",
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val file = restoreTarget
                        pendingRestoreFile = null
                        pendingValidation = null
                        scope.launch {
                            BlockNoteBackupManager.restoreBackup(context, file, noteRepository, overwriteExisting = true)
                                .onSuccess { res ->
                                    BlockNotePrefs.playSuccessIfEnabled(context)
                                    onShowMessage("Restored ${res.restoredNotesCount} notes & ${res.restoredFoldersCount} folders")
                                }
                                .onFailure { onShowMessage("Restore failed: ${it.localizedMessage}") }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    modifier = Modifier.testTag("backup_overwrite_btn")
                ) {
                    Text("Overwrite Existing")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            val file = restoreTarget
                            pendingRestoreFile = null
                            pendingValidation = null
                            scope.launch {
                                BlockNoteBackupManager.restoreBackup(context, file, noteRepository, overwriteExisting = false)
                                    .onSuccess { res ->
                                        BlockNotePrefs.playSuccessIfEnabled(context)
                                        onShowMessage("Restored ${res.restoredNotesCount} new notes")
                                    }
                                    .onFailure { onShowMessage("Restore failed: ${it.localizedMessage}") }
                            }
                        },
                        modifier = Modifier.testTag("backup_keep_existing_btn")
                    ) {
                        Text("Keep Existing")
                    }
                    TextButton(onClick = {
                        pendingRestoreFile = null
                        pendingValidation = null
                    }) {
                        Text("Cancel")
                    }
                }
            },
            modifier = Modifier.testTag("backup_restore_confirm_dialog")
        )
    }

    pendingDeleteBackup?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDeleteBackup = null },
            title = { Text("Delete Backup?", fontWeight = FontWeight.Bold) },
            text = { Text("Delete \"${entry.name}\" from Linkup/Bloc Note/Backups/?") },
            confirmButton = {
                Button(
                    onClick = {
                        BlockNoteBackupManager.deleteBackup(entry.file)
                        pendingDeleteBackup = null
                        reloadBackups()
                        onShowMessage("Backup deleted")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteBackup = null }) { Text("Cancel") }
            }
        )
    }

    if (showEmptyTrashDialog) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashDialog = false },
            title = { Text("Empty Trash", fontWeight = FontWeight.Bold) },
            text = { Text("Permanently delete all notes in Trash? Requires Fingerprint or Device PIN.") },
            confirmButton = {
                Button(
                    onClick = {
                        showEmptyTrashDialog = false
                        BiometricAuthHelper.authenticate(
                            context = context,
                            title = "Empty Bloc Note Trash",
                            subtitle = "Verify identity to permanently delete trashed notes",
                            allowDeviceCredential = true,
                            onSuccess = {
                                scope.launch {
                                    trashedNotes.forEach { BlockNoteStorageManager.deleteRichNoteFiles(context, it.id) }
                                    noteRepository.emptyTrash()
                                }
                                onShowMessage("Trash emptied")
                            },
                            onError = { onShowMessage(it) }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text("Delete All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun EmptyStateNotice(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = message, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
