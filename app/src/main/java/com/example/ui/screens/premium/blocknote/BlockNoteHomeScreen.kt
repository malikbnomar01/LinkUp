package com.example.ui.screens.premium.blocknote

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.outlined.PushPin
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.NoteRepository
import com.example.data.model.Note
import com.example.data.model.Notebook
import com.example.share.util.ShareSoundManager
import com.example.ui.components.GlassmorphicBadge
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BlockNoteHomeScreen(
    allNotes: List<Note>,
    notebooks: List<Notebook>,
    noteRepository: NoteRepository,
    onOpenNote: (Note) -> Unit,
    onOpenChecklist: (Note?) -> Unit,
    onOpenDrawing: () -> Unit,
    onOpenNotebooks: () -> Unit,
    onOpenDataSecurity: () -> Unit,
    onOpenSettings: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }
    var selectedNotebookFilter by remember { mutableStateOf<String?>(null) }
    var isGridView by remember { mutableStateOf(false) }
    var showCreateMenu by remember { mutableStateOf(false) }

    val filterTabs = listOf("All", "Pinned", "Checklists", "Reminders", "Private")

    val filteredNotes = remember(allNotes, searchQuery, selectedFilter, selectedNotebookFilter) {
        allNotes.filter { note ->
            val matchesSearch = searchQuery.isBlank() ||
                note.title.contains(searchQuery, ignoreCase = true) ||
                note.content.contains(searchQuery, ignoreCase = true) ||
                note.tags.contains(searchQuery, ignoreCase = true)

            val matchesNotebook = selectedNotebookFilter == null || note.notebookName == selectedNotebookFilter

            val matchesTab = when (selectedFilter) {
                "All" -> true
                "Pinned" -> note.isPinned
                "Checklists" -> note.category == "CHECKLIST" || note.category == "TODO"
                "Reminders" -> note.reminderTime != null
                "Private" -> note.isLocked || note.inVault
                else -> true
            }

            matchesSearch && matchesNotebook && matchesTab
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            contentPadding = PaddingValues(top = 10.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Bar: Block Note Header & Quick Tools
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF6366F1)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Block Note",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                GlassmorphicBadge(text = "PRO", badgeColor = Color(0xFF6366F1))
                            }
                            Text(
                                text = "${allNotes.size} notes • ${notebooks.size + 1} notebooks",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = onOpenDataSecurity, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Security, contentDescription = "Security & Vault", modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = onOpenSettings, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings", modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            // Search Bar
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search notes, tags, or contents...", fontSize = 13.sp) },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = "Search", modifier = Modifier.size(18.dp))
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
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("block_note_search_field"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF6366F1),
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    )
                )
            }

            // Quick Create Strip: New Note, Checklist, Notebook, Drawing
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickActionTile(
                        icon = Icons.Default.Edit,
                        label = "Note",
                        color = Color(0xFF2563EB),
                        onClick = {
                            ShareSoundManager.playClick()
                            onOpenNote(Note(title = "", content = ""))
                        },
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionTile(
                        icon = Icons.Default.Checklist,
                        label = "Checklist",
                        color = Color(0xFF10B981),
                        onClick = {
                            ShareSoundManager.playClick()
                            onOpenChecklist(null)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionTile(
                        icon = Icons.Default.Brush,
                        label = "Drawing",
                        color = Color(0xFFF59E0B),
                        onClick = {
                            ShareSoundManager.playClick()
                            onOpenDrawing()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionTile(
                        icon = Icons.Default.Folder,
                        label = "Notebook",
                        color = Color(0xFF7C3AED),
                        onClick = {
                            ShareSoundManager.playClick()
                            onOpenNotebooks()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Notebooks Horizontal Strip
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Notebooks", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = onOpenNotebooks) {
                        Text("Manage >", fontSize = 12.sp, color = Color(0xFF6366F1))
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // All Notebooks chip
                    item {
                        NotebookChip(
                            name = "All",
                            count = allNotes.size,
                            color = Color(0xFF6366F1),
                            isSelected = selectedNotebookFilter == null,
                            onClick = {
                                ShareSoundManager.playClick()
                                selectedNotebookFilter = null
                            }
                        )
                    }

                    // Default General Notebook
                    val generalCount = allNotes.count { it.notebookName == "General" }
                    item {
                        NotebookChip(
                            name = "General",
                            count = generalCount,
                            color = Color(0xFF2563EB),
                            isSelected = selectedNotebookFilter == "General",
                            onClick = {
                                ShareSoundManager.playClick()
                                selectedNotebookFilter = if (selectedNotebookFilter == "General") null else "General"
                            }
                        )
                    }

                    items(notebooks) { nb ->
                        val count = allNotes.count { it.notebookName == nb.name }
                        NotebookChip(
                            name = nb.name,
                            count = count,
                            color = Color(nb.color),
                            isSelected = selectedNotebookFilter == nb.name,
                            onClick = {
                                ShareSoundManager.playClick()
                                selectedNotebookFilter = if (selectedNotebookFilter == nb.name) null else nb.name
                            }
                        )
                    }
                }
            }

            // Filter Tabs & View Toggle (List vs Grid)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(filterTabs) { tab ->
                            val isSelected = selectedFilter == tab
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isSelected) Color(0xFF6366F1)
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    )
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        selectedFilter = tab
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = tab,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { isGridView = !isGridView },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (isGridView) Icons.Default.ViewAgenda else Icons.Default.GridView,
                            contentDescription = "Toggle Grid/List",
                            tint = Color(0xFF6366F1),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Notes List
            if (filteredNotes.isEmpty()) {
                item {
                    EmptyBlockNoteState(
                        filter = selectedFilter,
                        onCreate = {
                            ShareSoundManager.playClick()
                            onOpenNote(Note(title = "", content = ""))
                        }
                    )
                }
            } else {
                items(filteredNotes, key = { it.id }) { note ->
                    BlockNoteCard(
                        note = note,
                        onOpen = {
                            ShareSoundManager.playClick()
                            if (note.category == "CHECKLIST") {
                                onOpenChecklist(note)
                            } else {
                                onOpenNote(note)
                            }
                        },
                        onTogglePin = {
                            ShareSoundManager.playClick()
                            scope.launch { noteRepository.togglePin(note) }
                        },
                        onToggleDone = {
                            ShareSoundManager.playDeviceFound()
                            scope.launch { noteRepository.toggleDone(note) }
                        },
                        onTrash = {
                            ShareSoundManager.playTransferError()
                            scope.launch { noteRepository.trashNote(note) }
                            onShowMessage("Moved to Trash")
                        },
                        onArchive = {
                            ShareSoundManager.playClick()
                            scope.launch { noteRepository.archiveNote(note) }
                            onShowMessage("Archived")
                        },
                        onDuplicate = {
                            ShareSoundManager.playClick()
                            scope.launch { noteRepository.duplicateNote(note) }
                            onShowMessage("Duplicated")
                        },
                        onShare = {
                            val sendIntent = Intent().apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_SUBJECT, note.title)
                                putExtra(Intent.EXTRA_TEXT, "${note.title}\n\n${note.content}")
                                type = "text/plain"
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Share Note"))
                        }
                    )
                }
            }
        }

        // Floating Action Button
        FloatingActionButton(
            onClick = { showCreateMenu = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("block_note_fab"),
            containerColor = Color(0xFF6366F1),
            contentColor = Color.White,
            shape = CircleShape
        ) {
            Icon(Icons.Default.Add, contentDescription = "Create")
        }

        // FAB Speed Dial Dropdown
        DropdownMenu(
            expanded = showCreateMenu,
            onDismissRequest = { showCreateMenu = false },
            modifier = Modifier.align(Alignment.BottomEnd)
        ) {
            DropdownMenuItem(
                text = { Text("New Note", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = Color(0xFF2563EB)) },
                onClick = {
                    showCreateMenu = false
                    ShareSoundManager.playClick()
                    onOpenNote(Note(title = "", content = ""))
                }
            )
            DropdownMenuItem(
                text = { Text("New Checklist", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Checklist, contentDescription = null, tint = Color(0xFF10B981)) },
                onClick = {
                    showCreateMenu = false
                    ShareSoundManager.playClick()
                    onOpenChecklist(null)
                }
            )
            DropdownMenuItem(
                text = { Text("Drawing Canvas", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Brush, contentDescription = null, tint = Color(0xFFF59E0B)) },
                onClick = {
                    showCreateMenu = false
                    ShareSoundManager.playClick()
                    onOpenDrawing()
                }
            )
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.12f)),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.height(4.dp))
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color)
        }
    }
}

@Composable
private fun NotebookChip(
    name: String,
    count: Int,
    color: Color,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) color else color.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = null,
                tint = if (isSelected) Color.White else color,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = name,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) Color.White else color
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "($count)",
                fontSize = 10.sp,
                color = if (isSelected) Color.White.copy(alpha = 0.8f) else color.copy(alpha = 0.8f)
            )
        }
    }
}

@Composable
private fun BlockNoteCard(
    note: Note,
    onOpen: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleDone: () -> Unit,
    onTrash: () -> Unit,
    onArchive: () -> Unit,
    onDuplicate: () -> Unit,
    onShare: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    val tagColor = Color(note.colorTag)
    val dateFormat = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }
    val formattedDate = remember(note.timestamp) { dateFormat.format(Date(note.timestamp)) }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (note.isPinned) tagColor.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.15f),
                RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onOpen)
            .testTag("block_note_card_${note.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(tagColor)
                    )

                    Text(
                        text = note.title.ifBlank { "Untitled Note" },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = if (note.isDone) TextDecoration.LineThrough else TextDecoration.None
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (note.isLocked) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Locked",
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(16.dp).padding(end = 4.dp)
                        )
                    }

                    IconButton(onClick = onTogglePin, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = if (note.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = "Pin",
                            tint = if (note.isPinned) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Box {
                        IconButton(onClick = { showMenu = true }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More", modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Duplicate", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                onClick = { showMenu = false; onDuplicate() }
                            )
                            DropdownMenuItem(
                                text = { Text("Archive", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                onClick = { showMenu = false; onArchive() }
                            )
                            DropdownMenuItem(
                                text = { Text("Share", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                onClick = { showMenu = false; onShare() }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete", fontSize = 12.sp, color = Color(0xFFEF4444)) },
                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(16.dp)) },
                                onClick = { showMenu = false; onTrash() }
                            )
                        }
                    }
                }
            }

            if (!note.isLocked && note.content.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = note.content,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (note.isLocked) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Content protected by security lock",
                    fontSize = 11.sp,
                    color = Color(0xFFEF4444).copy(alpha = 0.8f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = formattedDate,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                    Text("•", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                    Text(
                        text = note.notebookName,
                        fontSize = 10.sp,
                        color = tagColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (note.category == "CHECKLIST") {
                        GlassmorphicBadge(text = "Checklist", badgeColor = Color(0xFF10B981))
                    } else if (note.category == "DRAWING") {
                        GlassmorphicBadge(text = "Drawing", badgeColor = Color(0xFFF59E0B))
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyBlockNoteState(filter: String, onCreate: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.size(54.dp)
            )
            Text(
                text = if (filter == "All") "No notes yet" else "No $filter notes",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Capture thoughts, manage tasks, and organize ideas",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onCreate) {
                Text("+ Create Note", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF6366F1))
            }
        }
    }
}
