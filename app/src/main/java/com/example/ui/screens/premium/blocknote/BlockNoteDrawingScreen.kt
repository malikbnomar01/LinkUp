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
import androidx.compose.material.icons.filled.AutoFixNormal
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.BlockNoteStorageManager
import com.example.data.local.NoteRepository
import com.example.data.model.Note
import com.example.share.util.ShareSoundManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
fun BlockNoteDrawingScreen(
    noteRepository: NoteRepository,
    attachToNoteId: Long? = null,
    existingDrawingJsonPath: String? = null,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var drawingId by remember(existingDrawingJsonPath) { mutableStateOf(UUID.randomUUID().toString()) }
    var drawingTitle by remember(existingDrawingJsonPath) { mutableStateOf("Quick Sketch") }
    var existingPngPath by remember(existingDrawingJsonPath) { mutableStateOf("") }
    var existingJsonPathState by remember(existingDrawingJsonPath) { mutableStateOf(existingDrawingJsonPath.orEmpty()) }
    var canvasBgHex by remember(existingDrawingJsonPath) { mutableLongStateOf(0xFFFFFFFFL) }

    val strokes = remember { mutableStateListOf<DrawStroke>() }
    val undoneStrokes = remember { mutableStateListOf<DrawStroke>() }
    val currentPoints = remember { mutableStateListOf<DrawPoint>() }

    var currentTool by remember { mutableStateOf(DrawTool.PEN) }
    var selectedColorHex by remember { mutableLongStateOf(0xFF2563EBL) }
    var strokeWidth by remember { mutableFloatStateOf(7f) }
    var savedDrawings by remember { mutableStateOf<List<DrawingDocument>>(emptyList()) }
    var showSavedPicker by remember { mutableStateOf(false) }

    val penColors = remember {
        listOf(
            0xFF0F172AL,
            0xFF0284C7L,
            0xFF2563EBL,
            0xFF10B981L,
            0xFFEF4444L,
            0xFFF59E0BL,
            0xFF7C3AEDL,
            0xFFEC4899L
        )
    }
    val canvasBgs = remember {
        listOf(0xFFFFFFFFL, 0xFFFEF6E4L, 0xFFECFDF5L, 0xFFEFF6FFL, 0xFF0F172AL)
    }

    fun loadDrawing(doc: DrawingDocument) {
        drawingId = doc.id
        drawingTitle = doc.title
        canvasBgHex = doc.backgroundColorHex
        existingPngPath = doc.pngPath
        existingJsonPathState = doc.jsonPath
        strokes.clear()
        strokes.addAll(doc.strokes)
        undoneStrokes.clear()
    }

    LaunchedEffect(existingDrawingJsonPath) {
        val allSaved = withContext(Dispatchers.IO) {
            BlockNoteStorageManager.listDrawings(context)
        }
        savedDrawings = allSaved
        if (!existingDrawingJsonPath.isNullOrBlank()) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val f = File(existingDrawingJsonPath)
                    if (!f.exists()) return@runCatching null
                    val read = com.example.util.SafeTextLoader.readBoundedText(f, maxChars = 2 * 1024 * 1024)
                    if (read.errorMessage != null || read.text.isBlank()) null
                    else DrawingDocument.fromJson(read.text)?.copy(jsonPath = f.absolutePath)
                }.getOrNull()
            }
            if (loaded != null) loadDrawing(loaded)
        }
    }

    fun saveDrawing() {
        scope.launch {
            val doc = DrawingDocument(
                id = drawingId,
                title = drawingTitle.ifBlank { "Sketch" },
                backgroundColorHex = canvasBgHex,
                strokes = strokes.toList(),
                pngPath = existingPngPath,
                jsonPath = existingJsonPathState,
                updatedAt = System.currentTimeMillis()
            )
            BlockNoteStorageManager.saveDrawingDocument(context, doc)
                .onSuccess { saved ->
                    existingPngPath = saved.pngPath
                    existingJsonPathState = saved.jsonPath
                    if (attachToNoteId != null && attachToNoteId > 0L) {
                        val note = noteRepository.getNoteByIdDirect(attachToNoteId)
                        if (note != null) {
                            val rich = BlockNoteStorageManager.loadRichNoteDocument(context, note)
                            val updatedAttachments = rich.attachments
                                .filterNot { it.metaPath == saved.jsonPath && it.type == BlockNoteAttachmentType.DRAWING } +
                                BlockNoteAttachment(
                                    type = BlockNoteAttachmentType.DRAWING,
                                    filePath = saved.pngPath,
                                    metaPath = saved.jsonPath,
                                    caption = saved.title
                                )
                            BlockNoteStorageManager.saveRichNoteDocument(
                                context,
                                note.id,
                                rich.copy(attachments = updatedAttachments)
                            )
                            noteRepository.updateNote(note.copy(timestamp = System.currentTimeMillis()))
                        }
                    } else {
                        // Save/update standalone drawing note so it appears in Bloc Note feed & reopens editable
                        val existingNote = noteRepository.getAllNotesDirect().firstOrNull {
                            it.drawingData == saved.jsonPath
                        }
                        val note = Note(
                            id = existingNote?.id ?: 0L,
                            title = saved.title,
                            content = "Handwritten drawing (${saved.strokes.size} strokes)",
                            category = "DRAWING",
                            notebookName = existingNote?.notebookName ?: "General",
                            drawingData = saved.jsonPath,
                            colorTag = 0xFFF59E0B,
                            isPinned = existingNote?.isPinned ?: false,
                            isFavorite = existingNote?.isFavorite ?: false,
                            timestamp = System.currentTimeMillis()
                        )
                        val noteId = if (note.id == 0L) noteRepository.insertNote(note) else {
                            noteRepository.updateNote(note)
                            note.id
                        }
                        val rich = BlockNoteStorageManager.loadRichNoteDocument(context, note.copy(id = noteId))
                        val att = BlockNoteAttachment(
                            type = BlockNoteAttachmentType.DRAWING,
                            filePath = saved.pngPath,
                            metaPath = saved.jsonPath,
                            caption = saved.title
                        )
                        val nextAttachments = rich.attachments.filterNot {
                            it.type == BlockNoteAttachmentType.DRAWING && it.metaPath == saved.jsonPath
                        } + att
                        BlockNoteStorageManager.saveRichNoteDocument(
                            context,
                            noteId,
                            rich.copy(attachments = nextAttachments)
                        )
                    }
                    BlockNotePrefs.playSuccessIfEnabled(context)
                    onShowMessage("Saved to Linkup/Bloc Note/Drawings")
                    onBack()
                }
                .onFailure { err ->
                    onShowMessage("Failed to save drawing: ${err.localizedMessage}")
                }
        }
    }

    BackHandler { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(12.dp)
            .testTag("block_note_drawing_screen")
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("drawing_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text("Drawing Studio", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(
                        onClick = { showSavedPicker = true },
                        modifier = Modifier.testTag("drawing_open_saved_btn")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Open saved drawings")
                    }
                    DropdownMenu(expanded = showSavedPicker, onDismissRequest = { showSavedPicker = false }) {
                        if (savedDrawings.isEmpty()) {
                            DropdownMenuItem(text = { Text("No saved sketches yet") }, onClick = { showSavedPicker = false })
                        } else {
                            savedDrawings.forEach { d ->
                                DropdownMenuItem(
                                    text = { Text("${d.title} (${d.strokes.size} strokes)") },
                                    onClick = {
                                        showSavedPicker = false
                                        loadDrawing(d)
                                    }
                                )
                            }
                        }
                    }
                }
                Button(
                    onClick = { saveDrawing() },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B)),
                    modifier = Modifier.testTag("drawing_save_btn")
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            }
        }

        OutlinedTextField(
            value = drawingTitle,
            onValueChange = { drawingTitle = it },
            label = { Text("Sketch Title") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .testTag("drawing_title_input")
        )

        // Tools Row: Pen / Pencil / Highlighter / Eraser + Undo / Redo / Clear
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                DrawToolChip(Icons.Default.Edit, "Pen", currentTool == DrawTool.PEN, "draw_tool_pen") {
                    currentTool = DrawTool.PEN
                    strokeWidth = 7f
                }
                DrawToolChip(Icons.Default.Brush, "Pencil", currentTool == DrawTool.PENCIL, "draw_tool_pencil") {
                    currentTool = DrawTool.PENCIL
                    strokeWidth = 3.5f
                }
                DrawToolChip(Icons.Default.Highlight, "Highlight", currentTool == DrawTool.HIGHLIGHTER, "draw_tool_highlighter") {
                    currentTool = DrawTool.HIGHLIGHTER
                    strokeWidth = 22f
                }
                DrawToolChip(Icons.Default.AutoFixNormal, "Eraser", currentTool == DrawTool.ERASER, "draw_tool_eraser") {
                    currentTool = DrawTool.ERASER
                    strokeWidth = 26f
                }
            }

            Row {
                IconButton(
                    onClick = {
                        if (strokes.isNotEmpty()) {
                            undoneStrokes.add(strokes.removeAt(strokes.lastIndex))
                        }
                    },
                    enabled = strokes.isNotEmpty(),
                    modifier = Modifier.testTag("drawing_undo_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo stroke")
                }
                IconButton(
                    onClick = {
                        if (undoneStrokes.isNotEmpty()) {
                            strokes.add(undoneStrokes.removeAt(undoneStrokes.lastIndex))
                        }
                    },
                    enabled = undoneStrokes.isNotEmpty(),
                    modifier = Modifier.testTag("drawing_redo_btn")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo stroke")
                }
                IconButton(
                    onClick = {
                        strokes.clear()
                        undoneStrokes.clear()
                    },
                    modifier = Modifier.testTag("drawing_clear_btn")
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = "Clear canvas")
                }
            }
        }

        // Color & Background Palette + Brush Width
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(penColors) { cHex ->
                    val selected = selectedColorHex == cHex && currentTool != DrawTool.ERASER
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(cHex))
                            .border(if (selected) 2.dp else 1.dp, Color.White, CircleShape)
                            .clickable {
                                selectedColorHex = cHex
                                if (currentTool == DrawTool.ERASER) currentTool = DrawTool.PEN
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(Icons.Default.Check, contentDescription = "Selected ink color", tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
            Text("Bg:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            canvasBgs.forEach { bg ->
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color(bg))
                        .border(if (canvasBgHex == bg) 2.dp else 1.dp, Color(0xFF0284C7), CircleShape)
                        .clickable { canvasBgHex = bg }
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Size: ${strokeWidth.toInt()}px", fontSize = 11.sp, modifier = Modifier.width(68.dp))
            Slider(
                value = strokeWidth.coerceIn(2f, 36f),
                onValueChange = { strokeWidth = it },
                valueRange = 2f..36f,
                modifier = Modifier.weight(1f)
            )
        }

        // Interactive Canvas
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(canvasBgHex)),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("drawing_canvas")
                    .pointerInput(currentTool, selectedColorHex, strokeWidth, canvasBgHex) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                currentPoints.clear()
                                currentPoints.add(DrawPoint(offset.x, offset.y))
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                currentPoints.add(DrawPoint(change.position.x, change.position.y))
                            },
                            onDragEnd = {
                                if (currentPoints.isNotEmpty()) {
                                    val effectiveColor = if (currentTool == DrawTool.ERASER) canvasBgHex else selectedColorHex
                                    val effectiveAlpha = when (currentTool) {
                                        DrawTool.HIGHLIGHTER -> 0.35f
                                        DrawTool.PENCIL -> 0.72f
                                        else -> 1.0f
                                    }
                                    strokes.add(
                                        DrawStroke(
                                            points = currentPoints.toList(),
                                            colorHex = effectiveColor,
                                            strokeWidth = strokeWidth,
                                            tool = currentTool,
                                            alpha = effectiveAlpha
                                        )
                                    )
                                    currentPoints.clear()
                                    undoneStrokes.clear()
                                }
                            }
                        )
                    }
            ) {
                for (st in strokes) {
                    if (st.points.isEmpty()) continue
                    val path = Path().apply {
                        moveTo(st.points.first().x, st.points.first().y)
                        for (p in st.points) {
                            lineTo(p.x, p.y)
                        }
                    }
                    val drawColor = if (st.tool == DrawTool.ERASER) Color(canvasBgHex) else Color(st.colorHex).copy(alpha = st.alpha)
                    drawPath(
                        path = path,
                        color = drawColor,
                        style = Stroke(
                            width = st.strokeWidth,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                if (currentPoints.isNotEmpty()) {
                    val activePath = Path().apply {
                        moveTo(currentPoints.first().x, currentPoints.first().y)
                        for (p in currentPoints) {
                            lineTo(p.x, p.y)
                        }
                    }
                    val activeColor = when (currentTool) {
                        DrawTool.ERASER -> Color(canvasBgHex)
                        DrawTool.HIGHLIGHTER -> Color(selectedColorHex).copy(alpha = 0.35f)
                        DrawTool.PENCIL -> Color(selectedColorHex).copy(alpha = 0.72f)
                        DrawTool.PEN -> Color(selectedColorHex)
                    }
                    drawPath(
                        path = activePath,
                        color = activeColor,
                        style = Stroke(
                            width = strokeWidth,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawToolChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isSelected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isSelected) Color(0xFF0284C7) else Color.Transparent,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable {
                BlockNotePrefs.playClickIfEnabled(context)
                onClick()
            }
            .testTag(tag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(8.dp)
                .size(18.dp)
        )
    }
}
