package com.example.ui.screens.premium.blocknote

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.outlined.PushPin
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.BlockNoteBackupManager
import com.example.data.local.BlockNoteStorageManager
import com.example.data.local.NoteRepository
import com.example.data.model.Note
import com.example.data.model.Notebook
import com.example.share.util.ShareSoundManager
import com.example.ui.components.GlassmorphicBadge
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class BlocNoteHomeCategory(val label: String) {
    ALL("All"),
    PINNED("Pinned"),
    FAVORITES("Favorites"),
    MIND_MAPS("Mind Maps"),
    DRAWINGS("Drawings"),
    LOCKED("Locked")
}

@Composable
fun BlockNoteHomeScreen(
    allNotes: List<Note>,
    notebooks: List<Notebook>,
    noteRepository: NoteRepository,
    onBackToTools: () -> Unit,
    onOpenNote: (Note) -> Unit,
    onCreateChecklistNote: () -> Unit,
    onOpenDrawing: (String?) -> Unit,
    onOpenMindMap: (String?) -> Unit,
    onOpenNotebooks: () -> Unit,
    onOpenDataSecurity: () -> Unit,
    onOpenSettings: () -> Unit,
    onShowMessage: (String) -> Unit,
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    var localSearchQuery by remember { mutableStateOf("") }
    val activeQuery = if (externalSearchQuery.isNotBlank()) externalSearchQuery else localSearchQuery

    var selectedCategory by remember { mutableStateOf(BlocNoteHomeCategory.ALL) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var isGridView by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showCreateSpeedDial by remember { mutableStateOf(false) }

    // Multi-select bulk operations state
    val selectedNoteIds = remember { mutableStateListOf<Long>() }
    val isSelectionMode = selectedNoteIds.isNotEmpty()
    var showBulkMoveDialog by remember { mutableStateOf(false) }

    // SAF Document importer for .txt / .md files
    val importDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = BlockNoteStorageManager.importTextFileFromUri(context, uri)
                res.onSuccess { (fileTitle, fileBody) ->
                    val newNote = Note(
                        title = fileTitle,
                        content = fileBody,
                        category = "NOTES",
                        notebookName = selectedFolder ?: "General",
                        colorTag = 0xFF0284C7L,
                        timestamp = System.currentTimeMillis()
                    )
                    val newId = noteRepository.insertNote(newNote)
                    val richDoc = BlockNoteRichDocument(noteId = newId, bodyText = fileBody)
                    BlockNoteStorageManager.saveRichNoteDocument(context, newId, richDoc)
                    onShowMessage("Imported \"$fileTitle\"")
                    onOpenNote(newNote.copy(id = newId))
                }.onFailure {
                    onShowMessage("Unable to import file: ${it.localizedMessage}")
                }
            }
        }
    }

    val filteredNotes = remember(allNotes, activeQuery, selectedCategory, selectedFolder) {
        allNotes.filter { note ->
            val matchesSearch = UnifiedSearchMatcher.matchesAnyField(
                activeQuery,
                note.title,
                note.content,
                note.tags,
                note.notebookName
            )
            val matchesFolder = selectedFolder == null || note.notebookName == selectedFolder
            val matchesCategory = when (selectedCategory) {
                BlocNoteHomeCategory.ALL -> true
                BlocNoteHomeCategory.PINNED -> note.isPinned
                BlocNoteHomeCategory.FAVORITES -> note.isFavorite
                BlocNoteHomeCategory.MIND_MAPS -> note.category == "MIND_MAP"
                BlocNoteHomeCategory.DRAWINGS -> note.category == "DRAWING"
                BlocNoteHomeCategory.LOCKED -> note.isLocked || note.inVault
            }
            matchesSearch && matchesFolder && matchesCategory
        }
    }

    val pinnedNotes = remember(filteredNotes) { filteredNotes.filter { it.isPinned } }
    val unpinnedNotes = remember(filteredNotes) { filteredNotes.filterNot { it.isPinned } }
    val recentlyModified = remember(filteredNotes) {
        filteredNotes.sortedByDescending { it.timestamp }.take(4)
    }

    fun toggleSelectNote(noteId: Long) {
        if (selectedNoteIds.contains(noteId)) {
            selectedNoteIds.remove(noteId)
        } else {
            selectedNoteIds.add(noteId)
        }
        BlockNotePrefs.playClickIfEnabled(context)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("block_note_home_screen")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar (Standard or Multi-Select Bulk Action Bar)
            if (isSelectionMode) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    tonalElevation = 4.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("block_note_bulk_bar")
                ) {
                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { selectedNoteIds.clear() },
                                    modifier = Modifier.testTag("bulk_cancel_btn")
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Cancel selection")
                                }
                                Text(
                                    text = "${selectedNoteIds.size} selected",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = {
                                    if (selectedNoteIds.size == filteredNotes.size) {
                                        selectedNoteIds.clear()
                                    } else {
                                        selectedNoteIds.clear()
                                        selectedNoteIds.addAll(filteredNotes.map { it.id })
                                    }
                                }) {
                                    Icon(Icons.Default.SelectAll, contentDescription = "Select all")
                                }
                                IconButton(
                                    onClick = { showBulkMoveDialog = true },
                                    modifier = Modifier.testTag("bulk_move_btn")
                                ) {
                                    Icon(Icons.Default.DriveFileMove, contentDescription = "Move to folder")
                                }
                                IconButton(
                                    onClick = {
                                        val targetNotes = allNotes.filter { it.id in selectedNoteIds }
                                        scope.launch {
                                            noteRepository.bulkSetPinned(targetNotes, true)
                                            selectedNoteIds.clear()
                                            onShowMessage("Pinned ${targetNotes.size} notes")
                                        }
                                    },
                                    modifier = Modifier.testTag("bulk_pin_btn")
                                ) {
                                    Icon(Icons.Default.PushPin, contentDescription = "Pin selected")
                                }
                                IconButton(
                                    onClick = {
                                        val targetNotes = allNotes.filter { it.id in selectedNoteIds }
                                        scope.launch {
                                            noteRepository.bulkSetFavorite(targetNotes, true)
                                            selectedNoteIds.clear()
                                            onShowMessage("Added ${targetNotes.size} notes to favorites")
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.Favorite, contentDescription = "Favorite selected")
                                }
                                IconButton(
                                    onClick = {
                                        val targetNotes = allNotes.filter { it.id in selectedNoteIds }
                                        scope.launch {
                                            noteRepository.bulkTrash(targetNotes)
                                            selectedNoteIds.clear()
                                            onShowMessage("Moved ${targetNotes.size} notes to Trash")
                                        }
                                    },
                                    modifier = Modifier.testTag("bulk_trash_btn")
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Move selected to Trash", tint = Color(0xFFEF4444))
                                }
                            }
                        }

                        // Secondary Bulk Row (Archive, Export PDF, Backup ZIP)
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            item {
                                BulkQuickActionChip(
                                    icon = Icons.Default.Archive,
                                    label = "Archive"
                                ) {
                                    val targetNotes = allNotes.filter { it.id in selectedNoteIds }
                                    scope.launch {
                                        noteRepository.bulkArchive(targetNotes)
                                        selectedNoteIds.clear()
                                        onShowMessage("Archived ${targetNotes.size} notes")
                                    }
                                }
                            }
                            item {
                                BulkQuickActionChip(
                                    icon = Icons.Default.PictureAsPdf,
                                    label = "Export PDF"
                                ) {
                                    val targetNotes = allNotes.filter { it.id in selectedNoteIds }
                                    scope.launch {
                                        var exported = 0
                                        targetNotes.forEach { n ->
                                            val doc = BlockNoteStorageManager.loadRichNoteDocument(context, n)
                                            if (BlockNoteStorageManager.exportNoteToPdf(context, n, doc).isSuccess) {
                                                exported++
                                            }
                                        }
                                        selectedNoteIds.clear()
                                        onShowMessage("Exported $exported PDF(s) to Linkup/Bloc Note/Exports")
                                    }
                                }
                            }
                            item {
                                BulkQuickActionChip(
                                    icon = Icons.Default.Security,
                                    label = "Backup ZIP"
                                ) {
                                    val targetNotes = allNotes.filter { it.id in selectedNoteIds }
                                    scope.launch {
                                        BlockNoteBackupManager.backupSelectedNotes(
                                            context = context,
                                            notes = targetNotes,
                                            notebooks = notebooks,
                                            archivePrefix = "BlocNote_Selected_${targetNotes.size}"
                                        ).onSuccess { file ->
                                            onShowMessage("Backup created: ${file.name}")
                                        }.onFailure { err ->
                                            onShowMessage("Backup failed: ${err.localizedMessage}")
                                        }
                                        selectedNoteIds.clear()
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Standard Transsion-inspired Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = onBackToTools,
                            modifier = Modifier.testTag("block_note_back_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Tools")
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF0284C7), Color(0xFF6366F1))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Bloc Note",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                GlassmorphicBadge(text = "PRO", badgeColor = Color(0xFF0284C7))
                            }
                            Text(
                                text = "${allNotes.size} notes • Linkup/Bloc Note",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                BlockNotePrefs.playClickIfEnabled(context)
                                isGridView = !isGridView
                            },
                            modifier = Modifier.testTag("block_note_view_toggle")
                        ) {
                            Icon(
                                imageVector = if (isGridView) Icons.Default.ViewAgenda else Icons.Default.GridView,
                                contentDescription = "Toggle list or grid layout",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = {
                                BlockNotePrefs.playClickIfEnabled(context)
                                onOpenNotebooks()
                            },
                            modifier = Modifier.testTag("block_note_folders_btn")
                        ) {
                            Icon(
                                Icons.Default.CreateNewFolder,
                                contentDescription = "Manage Folders",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = {
                                BlockNotePrefs.playClickIfEnabled(context)
                                onOpenDataSecurity()
                            },
                            modifier = Modifier.testTag("block_note_security_btn")
                        ) {
                            Icon(
                                Icons.Default.Security,
                                contentDescription = "Backup, Vault and Trash",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { showOverflowMenu = true },
                                modifier = Modifier.testTag("block_note_more_btn")
                            ) {
                                Icon(Icons.Default.MoreVert, contentDescription = "More Bloc Note options")
                            }
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Handwriting & Drawings") },
                                    leadingIcon = { Icon(Icons.Default.Brush, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenDrawing(null)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Mind Maps") },
                                    leadingIcon = { Icon(Icons.Default.AccountTree, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenMindMap(null)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Import TXT / Markdown") },
                                    leadingIcon = { Icon(Icons.Default.UploadFile, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        importDocLauncher.launch(arrayOf("text/plain", "text/markdown", "text/*"))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Folders & Notebooks") },
                                    leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenNotebooks()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Bloc Note Settings") },
                                    leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenSettings()
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Search Bar (Instant Search across Notes & Folders)
            OutlinedTextField(
                value = activeQuery,
                onValueChange = { next ->
                    if (externalSearchQuery.isNotBlank() && next.isEmpty()) {
                        onClearExternalSearch()
                    }
                    localSearchQuery = next
                },
                placeholder = { Text("Search notes, tags, or folders…", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (activeQuery.isNotBlank()) {
                        IconButton(
                            onClick = {
                                localSearchQuery = ""
                                onClearExternalSearch()
                            }
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    focusedBorderColor = Color(0xFF0284C7),
                    unfocusedBorderColor = Color.Transparent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .testTag("block_note_search_input")
            )

            // Folder Pills Row
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
            ) {
                item {
                    FolderPill(
                        name = "All Folders",
                        color = Color(0xFF0284C7),
                        isSelected = selectedFolder == null,
                        onClick = { selectedFolder = null }
                    )
                }
                item {
                    FolderPill(
                        name = "General",
                        color = Color(0xFF2563EB),
                        isSelected = selectedFolder == "General",
                        onClick = {
                            selectedFolder = if (selectedFolder == "General") null else "General"
                        }
                    )
                }
                items(notebooks, key = { it.id }) { nb ->
                    FolderPill(
                        name = nb.name,
                        color = Color(nb.color),
                        isSelected = selectedFolder == nb.name,
                        onClick = {
                            selectedFolder = if (selectedFolder == nb.name) null else nb.name
                        }
                    )
                }
            }

            // Category Filter Chips (NO Tasks/TODO/Reminders!)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
            ) {
                items(BlocNoteHomeCategory.entries) { cat ->
                    val active = selectedCategory == cat
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (active) Color(0xFF0284C7) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable {
                                BlockNotePrefs.playClickIfEnabled(context)
                                selectedCategory = cat
                            }
                            .testTag("block_note_filter_${cat.name.lowercase()}")
                    ) {
                        Text(
                            text = cat.label,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // Notes Content Feed
            if (filteredNotes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (activeQuery.isNotBlank()) {
                        UnifiedSearchEmptyState(
                            query = activeQuery,
                            onClearSearch = {
                                localSearchQuery = ""
                                onClearExternalSearch()
                            },
                            testTag = "block_note_search_empty_state"
                        )
                    } else {
                        EmptyNotesStateCard(
                            onNewNote = {
                                onOpenNote(Note(title = "", content = "", notebookName = selectedFolder ?: "General"))
                            },
                            onOpenDrawing = { onOpenDrawing(null) },
                            onOpenMindMap = { onOpenMindMap(null) }
                        )
                    }
                }
            } else if (isGridView) {
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalItemSpacing = 10.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("block_note_grid")
                ) {
                    items(filteredNotes, key = { it.id }) { note ->
                        BlocNotePreviewCard(
                            note = note,
                            isDark = isDark,
                            isCompact = true,
                            isSelected = note.id in selectedNoteIds,
                            onClick = {
                                if (isSelectionMode) toggleSelectNote(note.id) else onOpenNote(note)
                            },
                            onLongClick = { toggleSelectNote(note.id) },
                            onTogglePin = { scope.launch { noteRepository.togglePin(note) } },
                            onToggleFavorite = { scope.launch { noteRepository.toggleFavorite(note) } }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("block_note_list")
                ) {
                    // Pinned Section
                    if (pinnedNotes.isNotEmpty() && selectedCategory != BlocNoteHomeCategory.PINNED) {
                        item(key = "section_pinned_header") {
                            SectionTitleRow(
                                title = "Pinned Notes",
                                count = pinnedNotes.size,
                                modifier = Modifier.testTag("block_note_pinned_section")
                            )
                        }
                        items(pinnedNotes, key = { "pin_${it.id}" }) { note ->
                            BlocNotePreviewCard(
                                note = note,
                                isDark = isDark,
                                isCompact = false,
                                isSelected = note.id in selectedNoteIds,
                                onClick = {
                                    if (isSelectionMode) toggleSelectNote(note.id) else onOpenNote(note)
                                },
                                onLongClick = { toggleSelectNote(note.id) },
                                onTogglePin = { scope.launch { noteRepository.togglePin(note) } },
                                onToggleFavorite = { scope.launch { noteRepository.toggleFavorite(note) } }
                            )
                        }
                    }

                    // Recently Modified Strip (Transsion Notepad quick-resume)
                    if (recentlyModified.isNotEmpty() && activeQuery.isBlank() && selectedCategory == BlocNoteHomeCategory.ALL) {
                        item(key = "section_recent") {
                            Column(modifier = Modifier.testTag("block_note_recent_section")) {
                                SectionTitleRow(title = "Recently Modified", count = recentlyModified.size)
                                Spacer(modifier = Modifier.height(6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(recentlyModified, key = { "rec_${it.id}" }) { note ->
                                        RecentMiniNoteCard(
                                            note = note,
                                            isDark = isDark,
                                            onClick = { onOpenNote(note) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // All Notes Section
                    val mainList = when {
                        selectedCategory == BlocNoteHomeCategory.PINNED -> pinnedNotes
                        pinnedNotes.isNotEmpty() -> unpinnedNotes
                        else -> filteredNotes
                    }
                    if (mainList.isNotEmpty()) {
                        item(key = "section_all_header") {
                            SectionTitleRow(
                                title = if (selectedCategory == BlocNoteHomeCategory.ALL) "All Notes" else selectedCategory.label,
                                count = mainList.size,
                                modifier = Modifier.testTag("block_note_all_section")
                            )
                        }
                        items(mainList, key = { "all_${it.id}" }) { note ->
                            BlocNotePreviewCard(
                                note = note,
                                isDark = isDark,
                                isCompact = false,
                                isSelected = note.id in selectedNoteIds,
                                onClick = {
                                    if (isSelectionMode) toggleSelectNote(note.id) else onOpenNote(note)
                                },
                                onLongClick = { toggleSelectNote(note.id) },
                                onTogglePin = { scope.launch { noteRepository.togglePin(note) } },
                                onToggleFavorite = { scope.launch { noteRepository.toggleFavorite(note) } }
                            )
                        }
                    }
                }
            }
        }

        // Speed Dial Create Menu + Floating Action Button
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp)
        ) {
            AnimatedVisibility(
                visible = showCreateSpeedDial,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CreateSpeedDialOption(
                        label = "Mind Map",
                        icon = Icons.Default.AccountTree,
                        color = Color(0xFF7C3AED),
                        tag = "fab_option_mind_map"
                    ) {
                        showCreateSpeedDial = false
                        onOpenMindMap(null)
                    }
                    CreateSpeedDialOption(
                        label = "Drawing Sketch",
                        icon = Icons.Default.Brush,
                        color = Color(0xFFF59E0B),
                        tag = "fab_option_drawing"
                    ) {
                        showCreateSpeedDial = false
                        onOpenDrawing(null)
                    }
                    CreateSpeedDialOption(
                        label = "Checklist Note",
                        icon = Icons.Default.CheckBox,
                        color = Color(0xFF10B981),
                        tag = "fab_option_checklist"
                    ) {
                        showCreateSpeedDial = false
                        onCreateChecklistNote()
                    }
                    CreateSpeedDialOption(
                        label = "Rich Text Note",
                        icon = Icons.Default.NoteAdd,
                        color = Color(0xFF0284C7),
                        tag = "fab_option_rich_note"
                    ) {
                        showCreateSpeedDial = false
                        onOpenNote(
                            Note(
                                title = "",
                                content = "",
                                category = "NOTES",
                                notebookName = selectedFolder ?: "General"
                            )
                        )
                    }
                }
            }

            FloatingActionButton(
                onClick = {
                    BlockNotePrefs.playClickIfEnabled(context)
                    showCreateSpeedDial = !showCreateSpeedDial
                },
                containerColor = Color(0xFF0284C7),
                contentColor = Color.White,
                shape = CircleShape,
                modifier = Modifier.testTag("block_note_fab")
            ) {
                Icon(
                    imageVector = if (showCreateSpeedDial) Icons.Default.Close else Icons.Default.Add,
                    contentDescription = "Create new note, drawing, or mind map"
                )
            }
        }
    }

    // Bulk Move to Folder Dialog
    if (showBulkMoveDialog) {
        val folders = listOf("General") + notebooks.map { it.name }.distinct()
        AlertDialog(
            onDismissRequest = { showBulkMoveDialog = false },
            title = { Text("Move ${selectedNoteIds.size} Note(s) to Folder", fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(folders) { folderName ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val targetNotes = allNotes.filter { it.id in selectedNoteIds }
                                    showBulkMoveDialog = false
                                    scope.launch {
                                        noteRepository.bulkMoveToNotebook(targetNotes, folderName)
                                        selectedNoteIds.clear()
                                        onShowMessage("Moved to \"$folderName\"")
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Folder, contentDescription = null, tint = Color(0xFF0284C7))
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(folderName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBulkMoveDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun BulkQuickActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp), tint = Color(0xFF0284C7))
            Spacer(modifier = Modifier.width(6.dp))
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun FolderPill(
    name: String,
    color: Color,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isSelected) color.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .border(
                width = 1.dp,
                color = if (isSelected) color else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                shape = RoundedCornerShape(10.dp)
            )
            .clip(RoundedCornerShape(10.dp))
            .clickable {
                BlockNotePrefs.playClickIfEnabled(context)
                onClick()
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Folder, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = name,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) color else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun SectionTitleRow(
    title: String,
    count: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "$count",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun RecentMiniNoteCard(
    note: Note,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val accent = Color(note.colorTag)
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenSurface else if (isDark) Color(0xFF0F1E36) else Color.White
        ),
        modifier = Modifier
            .width(156.dp)
            .border(1.dp, accent.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = note.title.ifBlank { "Untitled" },
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (note.isLocked) {
                    Icon(Icons.Default.Lock, contentDescription = "Locked", tint = Color(0xFFEF4444), modifier = Modifier.size(12.dp))
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (note.isLocked) "Protected note" else note.content.ifBlank { note.notebookName },
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BlocNotePreviewCard(
    note: Note,
    isDark: Boolean,
    isCompact: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val context = LocalContext.current
    val richDoc = remember(note.id, note.timestamp, note.content, note.checklistJson) {
        BlockNoteStorageManager.loadRichNoteDocument(context, note)
    }
    val accentColor = Color(note.colorTag)
    val baseBg = when {
        richDoc.customBgColorHex != 0L -> Color(richDoc.customBgColorHex)
        richDoc.paperStyle != BlockNotePaperStyle.SOLID -> Color(
            if (isDark) richDoc.paperStyle.defaultDarkBgHex else richDoc.paperStyle.defaultLightBgHex
        )
        else -> MaterialTheme.colorScheme.surface
    }
    val dateLabel = remember(note.timestamp) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(note.timestamp))
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = baseBg),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 4.dp else 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) Color(0xFF0284C7) else accentColor.copy(alpha = 0.25f),
                shape = RoundedCornerShape(14.dp)
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("block_note_card_${note.id}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isSelected) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = "Selected",
                            tint = Color(0xFF0284C7),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = note.title.ifBlank { "Untitled Note" },
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (note.isLocked) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = "Locked note",
                            tint = Color(0xFFEF4444),
                            modifier = Modifier
                                .size(16.dp)
                                .padding(end = 2.dp)
                        )
                    }
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.testTag("block_note_fav_${note.id}")
                    ) {
                        Icon(
                            imageVector = if (note.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = if (note.isFavorite) "Remove favorite" else "Add favorite",
                            tint = if (note.isFavorite) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onTogglePin,
                        modifier = Modifier.testTag("block_note_pin_${note.id}")
                    ) {
                        Icon(
                            imageVector = if (note.isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (note.isPinned) "Unpin note" else "Pin note",
                            tint = if (note.isPinned) Color(0xFF0284C7) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (note.isLocked) {
                Text(
                    text = "Protected note • Tap to verify with Fingerprint or Device PIN",
                    fontSize = 12.sp,
                    color = Color(0xFFEF4444),
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            } else {
                val preview = richDoc.bodyText.ifBlank { note.content }.trim()
                if (preview.isNotBlank()) {
                    Text(
                        text = preview,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (isCompact) 4 else 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 17.sp
                    )
                }

                // Inline meta badges (Checklist items, Images, Drawings, Mind Maps)
                val checkCount = richDoc.checklist.size
                val doneCheckCount = richDoc.checklist.count { it.isDone }
                val imgCount = richDoc.attachments.count { it.type == BlockNoteAttachmentType.IMAGE }
                val drawCount = richDoc.attachments.count { it.type == BlockNoteAttachmentType.DRAWING }
                val mapCount = richDoc.attachments.count { it.type == BlockNoteAttachmentType.MIND_MAP }

                if (checkCount > 0 || imgCount > 0 || drawCount > 0 || mapCount > 0 || note.category == "MIND_MAP" || note.category == "DRAWING") {
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (checkCount > 0) {
                            item {
                                MetaMiniBadge(
                                    icon = Icons.Default.CheckBox,
                                    label = "$doneCheckCount/$checkCount",
                                    color = Color(0xFF10B981)
                                )
                            }
                        }
                        if (imgCount > 0) {
                            item {
                                MetaMiniBadge(
                                    icon = Icons.Default.Image,
                                    label = "$imgCount",
                                    color = Color(0xFF0284C7)
                                )
                            }
                        }
                        if (drawCount > 0 || note.category == "DRAWING") {
                            item {
                                MetaMiniBadge(
                                    icon = Icons.Default.Brush,
                                    label = "Sketch",
                                    color = Color(0xFFF59E0B)
                                )
                            }
                        }
                        if (mapCount > 0 || note.category == "MIND_MAP") {
                            item {
                                MetaMiniBadge(
                                    icon = Icons.Default.AccountTree,
                                    label = "Mind Map",
                                    color = Color(0xFF7C3AED)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = accentColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = note.notebookName,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = dateLabel,
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MetaMiniBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    color: Color
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(12.dp))
            Spacer(modifier = Modifier.width(3.dp))
            Text(label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = color)
        }
    }
}

@Composable
private fun CreateSpeedDialOption(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    tag: String,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
        SmallFloatingActionButton(
            onClick = {
                BlockNotePrefs.playClickIfEnabled(context)
                onClick()
            },
            containerColor = color,
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier.testTag(tag)
        ) {
            Icon(icon, contentDescription = label)
        }
    }
}

@Composable
private fun EmptyNotesStateCard(
    onNewNote: () -> Unit,
    onOpenDrawing: () -> Unit,
    onOpenMindMap: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), RoundedCornerShape(18.dp))
            .testTag("block_note_empty_state")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Default.Description,
                contentDescription = null,
                tint = Color(0xFF0284C7),
                modifier = Modifier.size(44.dp)
            )
            Text("Start Creating in Bloc Note", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(
                "Write rich notes with checklists, sketch handwritten ideas, or map concepts visually — all saved automatically inside Linkup/Bloc Note.",
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onNewNote,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("New Note")
                }
                Button(
                    onClick = onOpenDrawing,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Sketch")
                }
                Button(
                    onClick = onOpenMindMap,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Mind Map")
                }
            }
        }
    }
}
