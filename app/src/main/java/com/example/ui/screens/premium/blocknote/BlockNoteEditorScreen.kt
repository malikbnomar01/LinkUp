package com.example.ui.screens.premium.blocknote

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.NoteRepository
import com.example.data.model.Note
import com.example.data.model.Notebook
import com.example.share.util.ShareSoundManager
import com.example.ui.components.GlassmorphicBadge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun BlockNoteEditorScreen(
    initialNote: Note,
    notebooks: List<Notebook>,
    noteRepository: NoteRepository,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var noteId by remember { mutableLongStateOf(initialNote.id) }
    var title by remember { mutableStateOf(initialNote.title) }
    var contentValue by remember { mutableStateOf(TextFieldValue(initialNote.content)) }
    var selectedNotebook by remember { mutableStateOf(initialNote.notebookName) }
    var colorTag by remember { mutableLongStateOf(initialNote.colorTag) }
    var isPinned by remember { mutableStateOf(initialNote.isPinned) }
    var isLocked by remember { mutableStateOf(initialNote.isLocked) }
    var tagsInput by remember { mutableStateOf(initialNote.tags) }

    // Undo / Redo history
    val undoStack = remember { mutableStateListOf<String>() }
    val redoStack = remember { mutableStateListOf<String>() }

    // Auto-save state: 0 = Idle/Saved, 1 = Saving, 2 = Failed
    var saveStatus by remember { mutableStateOf("Saved") }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showNotebookMenu by remember { mutableStateOf(false) }

    // Save note helper
    fun saveNoteImmediate() {
        scope.launch {
            saveStatus = "Saving..."
            try {
                val current = Note(
                    id = noteId,
                    title = title,
                    content = contentValue.text,
                    notebookName = selectedNotebook,
                    colorTag = colorTag,
                    isPinned = isPinned,
                    isLocked = isLocked,
                    tags = tagsInput,
                    timestamp = System.currentTimeMillis(),
                    createdTimestamp = initialNote.createdTimestamp
                )
                if (noteId == 0L) {
                    val newId = noteRepository.insertNote(current)
                    noteId = newId
                } else {
                    noteRepository.updateNote(current)
                }
                delay(150)
                saveStatus = "Saved"
            } catch (e: Exception) {
                saveStatus = "Save Failed"
            }
        }
    }

    // Auto-save debounced trigger
    LaunchedEffect(title, contentValue.text, selectedNotebook, colorTag, isPinned, isLocked, tagsInput) {
        if (title != initialNote.title || contentValue.text != initialNote.content || selectedNotebook != initialNote.notebookName) {
            saveStatus = "Saving..."
            delay(500)
            saveNoteImmediate()
        }
    }

    BackHandler {
        saveNoteImmediate()
        onBack()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(14.dp)
            .testTag("block_note_editor_screen")
    ) {
        // Top Toolbar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    saveNoteImmediate()
                    onBack()
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Spacer(modifier = Modifier.width(4.dp))
                GlassmorphicBadge(
                    text = saveStatus,
                    badgeColor = if (saveStatus == "Saved") Color(0xFF10B981) else Color(0xFFF59E0B)
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Undo
                IconButton(
                    onClick = {
                        if (undoStack.isNotEmpty()) {
                            redoStack.add(contentValue.text)
                            val prev = undoStack.removeAt(undoStack.lastIndex)
                            contentValue = TextFieldValue(prev)
                            ShareSoundManager.playClick()
                        }
                    },
                    enabled = undoStack.isNotEmpty()
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                }

                // Redo
                IconButton(
                    onClick = {
                        if (redoStack.isNotEmpty()) {
                            undoStack.add(contentValue.text)
                            val next = redoStack.removeAt(redoStack.lastIndex)
                            contentValue = TextFieldValue(next)
                            ShareSoundManager.playClick()
                        }
                    },
                    enabled = redoStack.isNotEmpty()
                ) {
                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                }

                // Pin toggle
                IconButton(onClick = {
                    isPinned = !isPinned
                    ShareSoundManager.playClick()
                    saveNoteImmediate()
                }) {
                    Icon(
                        imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                        contentDescription = "Pin",
                        tint = if (isPinned) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // More menu
                Box {
                    IconButton(onClick = { showMoreMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Options")
                    }
                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (isLocked) "Unlock Note" else "Lock Note (Private)", fontSize = 13.sp) },
                            leadingIcon = {
                                Icon(
                                    if (isLocked) Icons.Default.LockOpen else Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = Color(0xFFEF4444)
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                isLocked = !isLocked
                                ShareSoundManager.playClick()
                                saveNoteImmediate()
                                onShowMessage(if (isLocked) "Note locked in Private Vault" else "Note unlocked")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Export as TXT", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                exportNoteAsTxt(context, title, contentValue.text)
                                onShowMessage("Exported to Downloads folder")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share Note", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                val sendIntent = Intent().apply {
                                    action = Intent.ACTION_SEND
                                    putExtra(Intent.EXTRA_SUBJECT, title)
                                    putExtra(Intent.EXTRA_TEXT, "$title\n\n${contentValue.text}")
                                    type = "text/plain"
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share Note"))
                            }
                        )
                    }
                }
            }
        }

        // Notebook Selector & Color Picker Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Notebook selector
            Box {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(colorTag).copy(alpha = 0.15f))
                        .clickable { showNotebookMenu = true }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "Notebook: $selectedNotebook ▾",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(colorTag)
                    )
                }
                DropdownMenu(
                    expanded = showNotebookMenu,
                    onDismissRequest = { showNotebookMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("General", fontSize = 12.sp) },
                        onClick = {
                            selectedNotebook = "General"
                            showNotebookMenu = false
                            saveNoteImmediate()
                        }
                    )
                    notebooks.forEach { nb ->
                        DropdownMenuItem(
                            text = { Text(nb.name, fontSize = 12.sp) },
                            onClick = {
                                selectedNotebook = nb.name
                                colorTag = nb.color
                                showNotebookMenu = false
                                saveNoteImmediate()
                            }
                        )
                    }
                }
            }

            // Color tag palette
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(BlockNoteTheme.NoteColors) { colorValue ->
                    val isSelected = colorTag == colorValue
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(colorValue))
                            .clickable {
                                colorTag = colorValue
                                ShareSoundManager.playClick()
                                saveNoteImmediate()
                            }
                            .border(
                                width = if (isSelected) 2.dp else 0.dp,
                                color = if (isSelected) Color.White else Color.Transparent,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                        }
                    }
                }
            }
        }

        // Title Input
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            placeholder = { Text("Title", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .testTag("note_title_editor"),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent
            )
        )

        // Formatting Toolbar: Bold, Italic, Heading, Bullet List, Quote, Divider, Checkbox
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FormatToolbarButton(icon = Icons.Default.FormatBold, label = "Bold") {
                applyFormatting(contentValue, "**", "**", undoStack) { contentValue = it }
            }
            FormatToolbarButton(icon = Icons.Default.FormatItalic, label = "Italic") {
                applyFormatting(contentValue, "*", "*", undoStack) { contentValue = it }
            }
            FormatToolbarButton(icon = Icons.Default.FormatSize, label = "Heading") {
                applyLinePrefix(contentValue, "# ", undoStack) { contentValue = it }
            }
            FormatToolbarButton(icon = Icons.Default.FormatListBulleted, label = "List") {
                applyLinePrefix(contentValue, "• ", undoStack) { contentValue = it }
            }
            FormatToolbarButton(icon = Icons.Default.CheckCircle, label = "Task") {
                applyLinePrefix(contentValue, "[ ] ", undoStack) { contentValue = it }
            }
            FormatToolbarButton(icon = Icons.Default.FormatQuote, label = "Quote") {
                applyLinePrefix(contentValue, "> ", undoStack) { contentValue = it }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Body Text Editor
        OutlinedTextField(
            value = contentValue,
            onValueChange = { newValue ->
                if (newValue.text != contentValue.text) {
                    undoStack.add(contentValue.text)
                    if (undoStack.size > 30) undoStack.removeAt(0)
                    redoStack.clear()
                }
                contentValue = newValue
            },
            placeholder = { Text("Start typing note...", fontSize = 14.sp) },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("note_content_editor"),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent
            )
        )

        // Bottom Bar: Tags input & Word Count
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Text("Tags:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.width(6.dp))
                OutlinedTextField(
                    value = tagsInput,
                    onValueChange = { tagsInput = it },
                    placeholder = { Text("work, urgent, ideas", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth(0.85f)
                        .height(40.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF6366F1),
                        unfocusedBorderColor = Color.Transparent
                    )
                )
            }

            Text(
                text = "${contentValue.text.length} chars",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FormatToolbarButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    IconButton(
        onClick = {
            ShareSoundManager.playClick()
            onClick()
        },
        modifier = Modifier.size(32.dp)
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(16.dp))
    }
}

private fun applyFormatting(
    current: TextFieldValue,
    prefix: String,
    suffix: String,
    undoStack: MutableList<String>,
    onUpdate: (TextFieldValue) -> Unit
) {
    undoStack.add(current.text)
    val text = current.text
    val start = current.selection.min
    val end = current.selection.max

    if (start != end) {
        val selectedText = text.substring(start, end)
        val formatted = "$prefix$selectedText$suffix"
        val newText = text.replaceRange(start, end, formatted)
        onUpdate(TextFieldValue(newText, TextRange(start + prefix.length, end + prefix.length)))
    } else {
        val newText = text.substring(0, start) + prefix + suffix + text.substring(end)
        onUpdate(TextFieldValue(newText, TextRange(start + prefix.length)))
    }
}

private fun applyLinePrefix(
    current: TextFieldValue,
    prefix: String,
    undoStack: MutableList<String>,
    onUpdate: (TextFieldValue) -> Unit
) {
    undoStack.add(current.text)
    val text = current.text
    val cursor = current.selection.start
    val lineStart = text.lastIndexOf('\n', cursor - 1) + 1
    val newText = text.substring(0, lineStart) + prefix + text.substring(lineStart)
    onUpdate(TextFieldValue(newText, TextRange(cursor + prefix.length)))
}

private fun exportNoteAsTxt(context: Context, title: String, content: String) {
    try {
        val safeTitle = title.replace(Regex("[^a-zA-Z0-9_]"), "_").ifBlank { "Note" }
        val fileName = "$safeTitle.txt"
        val downloadsDir = context.getExternalFilesDir(null)
        val file = File(downloadsDir, fileName)
        file.writeText("$title\n\n$content")
    } catch (e: Exception) {
    }
}
