package com.example.ui.screens.premium.blocknote

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.BlockNoteStorageManager
import com.example.data.local.NoteRepository
import com.example.data.model.Note
import com.example.share.util.ShareSoundManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun BlockNoteMindMapScreen(
    noteRepository: NoteRepository,
    attachToNoteId: Long? = null,
    existingMindMapPath: String? = null,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    var mindMapDoc by remember(existingMindMapPath) { mutableStateOf(MindMapDocument()) }
    var selectedNodeId by remember(existingMindMapPath) { mutableStateOf("root") }
    var panOffsetX by remember { mutableFloatStateOf(0f) }
    var panOffsetY by remember { mutableFloatStateOf(0f) }

    var savedMaps by remember { mutableStateOf<List<MindMapDocument>>(emptyList()) }
    var showSavedMenu by remember { mutableStateOf(false) }
    var showNodeEditDialog by remember { mutableStateOf(false) }
    var showAddChildDialog by remember { mutableStateOf(false) }
    var showStyleDialog by remember { mutableStateOf(false) }

    LaunchedEffect(existingMindMapPath) {
        val loadedList = withContext(Dispatchers.IO) {
            BlockNoteStorageManager.listMindMaps(context)
        }
        savedMaps = loadedList
        if (!existingMindMapPath.isNullOrBlank()) {
            val loaded = withContext(Dispatchers.IO) {
                BlockNoteStorageManager.loadMindMap(existingMindMapPath)
            }
            if (loaded != null) {
                mindMapDoc = loaded
                selectedNodeId = loaded.nodes.firstOrNull()?.id ?: "root"
            }
        }
    }

    val selectedNode = remember(mindMapDoc, selectedNodeId) {
        mindMapDoc.nodes.firstOrNull { it.id == selectedNodeId } ?: mindMapDoc.nodes.first()
    }

    fun saveMindMap() {
        scope.launch {
            BlockNoteStorageManager.saveMindMapDocument(context, mindMapDoc)
                .onSuccess { saved ->
                    mindMapDoc = saved
                    if (attachToNoteId != null && attachToNoteId > 0L) {
                        val note = noteRepository.getNoteByIdDirect(attachToNoteId)
                        if (note != null) {
                            val rich = BlockNoteStorageManager.loadRichNoteDocument(context, note)
                            val updatedAttachments = rich.attachments
                                .filterNot { it.filePath == saved.filePath && it.type == BlockNoteAttachmentType.MIND_MAP } +
                                BlockNoteAttachment(
                                    type = BlockNoteAttachmentType.MIND_MAP,
                                    filePath = saved.filePath,
                                    caption = "${saved.title} (${saved.nodes.size} nodes)"
                                )
                            BlockNoteStorageManager.saveRichNoteDocument(
                                context,
                                note.id,
                                rich.copy(attachments = updatedAttachments)
                            )
                            noteRepository.updateNote(note.copy(timestamp = System.currentTimeMillis()))
                        }
                    } else {
                        val existing = noteRepository.getAllNotesDirect().firstOrNull {
                            it.category == "MIND_MAP" && it.attachments == saved.filePath
                        }
                        val summaryText = saved.nodes.joinToString(" • ") { it.text }.take(240)
                        val note = Note(
                            id = existing?.id ?: 0L,
                            title = saved.title,
                            content = "Mind Map (${saved.nodes.size} nodes): $summaryText",
                            category = "MIND_MAP",
                            notebookName = existing?.notebookName ?: "General",
                            attachments = saved.filePath,
                            colorTag = 0xFF7C3AED,
                            isPinned = existing?.isPinned ?: false,
                            isFavorite = existing?.isFavorite ?: false,
                            timestamp = System.currentTimeMillis()
                        )
                        val noteId = if (note.id == 0L) noteRepository.insertNote(note) else {
                            noteRepository.updateNote(note)
                            note.id
                        }
                        val rich = BlockNoteStorageManager.loadRichNoteDocument(context, note.copy(id = noteId))
                        val att = BlockNoteAttachment(
                            type = BlockNoteAttachmentType.MIND_MAP,
                            filePath = saved.filePath,
                            caption = "${saved.title} (${saved.nodes.size} nodes)"
                        )
                        val nextAttachments = rich.attachments.filterNot {
                            it.type == BlockNoteAttachmentType.MIND_MAP && it.filePath == saved.filePath
                        } + att
                        BlockNoteStorageManager.saveRichNoteDocument(
                            context,
                            noteId,
                            rich.copy(attachments = nextAttachments)
                        )
                    }
                    BlockNotePrefs.playSuccessIfEnabled(context)
                    onShowMessage("Saved to Linkup/Bloc Note/Mind Maps")
                    onBack()
                }
                .onFailure { err ->
                    onShowMessage("Failed saving Mind Map: ${err.localizedMessage}")
                }
        }
    }

    BackHandler { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(12.dp)
            .testTag("block_note_mind_map_screen")
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("mindmap_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text("Mind Map Builder", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(
                        onClick = { showSavedMenu = true },
                        modifier = Modifier.testTag("mindmap_open_saved_btn")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Open saved mind maps")
                    }
                    DropdownMenu(expanded = showSavedMenu, onDismissRequest = { showSavedMenu = false }) {
                        if (savedMaps.isEmpty()) {
                            DropdownMenuItem(text = { Text("No saved mind maps yet") }, onClick = { showSavedMenu = false })
                        } else {
                            savedMaps.forEach { m ->
                                DropdownMenuItem(
                                    text = { Text("${m.title} (${m.nodes.size} nodes)") },
                                    onClick = {
                                        showSavedMenu = false
                                        mindMapDoc = m
                                        selectedNodeId = m.nodes.firstOrNull()?.id ?: "root"
                                    }
                                )
                            }
                        }
                    }
                }
                IconButton(
                    onClick = {
                        mindMapDoc = mindMapDoc.copy(useCurvedConnectors = !mindMapDoc.useCurvedConnectors)
                    },
                    modifier = Modifier.testTag("mindmap_connector_toggle")
                ) {
                    Icon(
                        Icons.Default.Timeline,
                        contentDescription = "Toggle curved or straight lines",
                        tint = if (mindMapDoc.useCurvedConnectors) Color(0xFF7C3AED) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = { saveMindMap() },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                    modifier = Modifier.testTag("mindmap_save_btn")
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Map Title Input
        OutlinedTextField(
            value = mindMapDoc.title,
            onValueChange = { mindMapDoc = mindMapDoc.copy(title = it) },
            label = { Text("Mind Map Title") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .testTag("mindmap_title_input")
        )

        // Selected Node Action Strip
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
        ) {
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
                    Icon(Icons.Default.AccountTree, contentDescription = null, tint = Color(selectedNode.colorHex), modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = selectedNode.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { showAddChildDialog = true },
                        modifier = Modifier.testTag("mindmap_add_child_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add subtopic", tint = Color(0xFF10B981))
                    }
                    IconButton(
                        onClick = { showNodeEditDialog = true },
                        modifier = Modifier.testTag("mindmap_edit_node_btn")
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit node text")
                    }
                    IconButton(
                        onClick = { showStyleDialog = true },
                        modifier = Modifier.testTag("mindmap_style_btn")
                    ) {
                        Icon(Icons.Default.Palette, contentDescription = "Customize node style")
                    }
                    if (selectedNode.parentId != null) {
                        IconButton(
                            onClick = {
                                val nextDoc = mindMapDoc.deleteNodeAndDescendants(selectedNode.id)
                                mindMapDoc = nextDoc
                                selectedNodeId = nextDoc.nodes.firstOrNull()?.id ?: "root"
                                BlockNotePrefs.playClickIfEnabled(context)
                            },
                            modifier = Modifier.testTag("mindmap_delete_branch_btn")
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete branch", tint = Color(0xFFEF4444))
                        }
                    }
                }
            }
        }

        // Interactive Canvas + Draggable Nodes
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(if (isDark) Color(0xFF0A1426) else Color(0xFFF8FAFC))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        panOffsetX += dragAmount.x
                        panOffsetY += dragAmount.y
                    }
                }
                .testTag("mindmap_canvas")
        ) {
            // Connecting Lines / Bezier Curves
            Canvas(modifier = Modifier.fillMaxSize()) {
                val dotGap = 28.dp.toPx()
                val gridColor = if (isDark) Color(0x1894A3B8) else Color(0x1A64748B)
                var gx = (panOffsetX % dotGap)
                while (gx < size.width) {
                    var gy = (panOffsetY % dotGap)
                    while (gy < size.height) {
                        drawCircle(gridColor, radius = 1.4.dp.toPx(), center = Offset(gx, gy))
                        gy += dotGap
                    }
                    gx += dotGap
                }

                val nodeMap = mindMapDoc.nodes.associateBy { it.id }
                val nodeCenterOffsetX = with(density) { 58.dp.toPx() }
                val nodeCenterOffsetY = with(density) { 22.dp.toPx() }

                mindMapDoc.nodes.forEach { child ->
                    val parent = child.parentId?.let { nodeMap[it] } ?: return@forEach
                    val start = Offset(parent.x + panOffsetX + nodeCenterOffsetX, parent.y + panOffsetY + nodeCenterOffsetY)
                    val end = Offset(child.x + panOffsetX + nodeCenterOffsetX, child.y + panOffsetY + nodeCenterOffsetY)
                    val lineColor = Color(child.colorHex).copy(alpha = 0.85f)

                    if (mindMapDoc.useCurvedConnectors) {
                        val ctrlX = (start.x + end.x) / 2f
                        val path = Path().apply {
                            moveTo(start.x, start.y)
                            cubicTo(ctrlX, start.y, ctrlX, end.y, end.x, end.y)
                        }
                        drawPath(
                            path = path,
                            color = lineColor,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        )
                    } else {
                        drawLine(
                            color = lineColor,
                            start = start,
                            end = end,
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            // Draggable Topic Nodes
            mindMapDoc.nodes.forEach { node ->
                val isSelected = node.id == selectedNode.id
                val shape = when (node.shape) {
                    MindMapNodeShape.ROUNDED -> RoundedCornerShape(14.dp)
                    MindMapNodeShape.PILL -> RoundedCornerShape(50)
                    MindMapNodeShape.BOX -> RectangleShape
                    MindMapNodeShape.DIAMOND -> CutCornerShape(14.dp)
                }
                val nodeBg = Color(node.colorHex)
                Surface(
                    shape = shape,
                    color = nodeBg.copy(alpha = if (isSelected) 0.96f else 0.84f),
                    tonalElevation = if (isSelected) 6.dp else 2.dp,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (node.x + panOffsetX).roundToInt(),
                                (node.y + panOffsetY).roundToInt()
                            )
                        }
                        .widthIn(min = 96.dp, max = 180.dp)
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.4f),
                            shape = shape
                        )
                        .clickable {
                            selectedNodeId = node.id
                            BlockNotePrefs.playClickIfEnabled(context)
                        }
                        .pointerInput(node.id) {
                            detectDragGestures(
                                onDragStart = { selectedNodeId = node.id },
                                onDrag = { change, drag ->
                                    change.consume()
                                    mindMapDoc = mindMapDoc.moveNode(node.id, drag.x, drag.y)
                                }
                            )
                        }
                        .testTag("mindmap_node_${node.id}")
                ) {
                    Text(
                        text = node.text,
                        color = Color.White,
                        fontSize = if (node.parentId == null) 14.sp else 12.5.sp,
                        fontWeight = if (node.parentId == null) FontWeight.ExtraBold else FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }

    // Add Subtopic Dialog
    if (showAddChildDialog) {
        var childText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddChildDialog = false },
            title = { Text("Add Subtopic under \"${selectedNode.text}\"", fontWeight = FontWeight.Bold, fontSize = 15.sp) },
            text = {
                OutlinedTextField(
                    value = childText,
                    onValueChange = { childText = it },
                    label = { Text("Topic Title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mindmap_child_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val updated = mindMapDoc.addChildNode(selectedNode.id, childText.trim())
                        mindMapDoc = updated
                        selectedNodeId = updated.nodes.last().id
                        showAddChildDialog = false
                        BlockNotePrefs.playClickIfEnabled(context)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED)),
                    modifier = Modifier.testTag("mindmap_child_confirm_btn")
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddChildDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Edit Node Text Dialog
    if (showNodeEditDialog) {
        var editedText by remember(selectedNode.id) { mutableStateOf(selectedNode.text) }
        AlertDialog(
            onDismissRequest = { showNodeEditDialog = false },
            title = { Text("Edit Topic", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    label = { Text("Topic Label") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mindmap_edit_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editedText.isNotBlank()) {
                            mindMapDoc = mindMapDoc.updateNode(selectedNode.id, text = editedText.trim())
                        }
                        showNodeEditDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                    modifier = Modifier.testTag("mindmap_edit_confirm_btn")
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNodeEditDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Style Node (Color & Shape) Dialog
    if (showStyleDialog) {
        var pickedColor by remember(selectedNode.id) { mutableLongStateOf(selectedNode.colorHex) }
        var pickedShape by remember(selectedNode.id) { mutableStateOf(selectedNode.shape) }
        AlertDialog(
            onDismissRequest = { showStyleDialog = false },
            title = { Text("Customize Node Style", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Node Color", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(BlockNoteTheme.NoteColors) { hex ->
                            val selected = pickedColor == hex
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .border(if (selected) 2.dp else 0.dp, Color.White, CircleShape)
                                    .clickable { pickedColor = hex },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                    Text("Node Shape", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(MindMapNodeShape.entries) { sh ->
                            OutlinedButton(
                                onClick = { pickedShape = sh },
                                colors = if (pickedShape == sh) {
                                    ButtonDefaults.outlinedButtonColors(
                                        containerColor = Color(0xFF7C3AED).copy(alpha = 0.16f)
                                    )
                                } else {
                                    ButtonDefaults.outlinedButtonColors()
                                }
                            ) {
                                Text(sh.displayName, fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        mindMapDoc = mindMapDoc.updateNode(
                            selectedNode.id,
                            colorHex = pickedColor,
                            shape = pickedShape
                        )
                        showStyleDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C3AED))
                ) {
                    Text("Apply Style")
                }
            },
            dismissButton = {
                TextButton(onClick = { showStyleDialog = false }) { Text("Cancel") }
            }
        )
    }
}
