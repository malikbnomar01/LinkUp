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
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.NoteRepository
import com.example.data.model.Note
import com.example.share.util.ShareSoundManager
import kotlinx.coroutines.launch

data class DrawPath(
    val points: List<Offset>,
    val color: Color,
    val strokeWidth: Float,
    val isHighlighter: Boolean = false
)

enum class DrawTool {
    PEN,
    PENCIL,
    HIGHLIGHTER,
    ERASER
}

@Composable
fun BlockNoteDrawingScreen(
    noteRepository: NoteRepository,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()

    var drawingTitle by remember { mutableStateOf("Quick Sketch") }
    val paths = remember { mutableStateListOf<DrawPath>() }
    val undonePaths = remember { mutableStateListOf<DrawPath>() }

    var currentTool by remember { mutableStateOf(DrawTool.PEN) }
    var selectedColor by remember { mutableStateOf(Color(0xFF2563EB)) }
    var strokeWidth by remember { mutableFloatStateOf(6f) }

    val currentPoints = remember { mutableStateListOf<Offset>() }

    val colors = listOf(
        Color(0xFF0F172A), // Charcoal
        Color(0xFF2563EB), // Blue
        Color(0xFF10B981), // Emerald
        Color(0xFFEF4444), // Red
        Color(0xFFF59E0B), // Amber
        Color(0xFF7C3AED)  // Purple
    )

    fun saveDrawing() {
        scope.launch {
            val note = Note(
                title = drawingTitle.ifBlank { "Drawing Sketch" },
                content = "[Handwritten Drawing with ${paths.size} strokes]",
                category = "DRAWING",
                drawingData = "strokes:${paths.size}",
                colorTag = 0xFFF59E0B,
                timestamp = System.currentTimeMillis()
            )
            noteRepository.insertNote(note)
            ShareSoundManager.playTransferSuccess()
            onShowMessage("Drawing saved to notes")
            onBack()
        }
    }

    BackHandler {
        onBack()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(14.dp)
            .testTag("block_note_drawing_screen")
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text("Handwriting & Drawing", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }

            Button(
                onClick = { saveDrawing() },
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B))
            ) {
                Text("Save", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Title
        OutlinedTextField(
            value = drawingTitle,
            onValueChange = { drawingTitle = it },
            placeholder = { Text("Drawing Title", fontSize = 15.sp) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        )

        // Tool Palette (Pen, Pencil, Highlighter, Eraser) & Undo/Redo/Clear
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ToolButton(icon = Icons.Default.Edit, isSelected = currentTool == DrawTool.PEN) {
                    currentTool = DrawTool.PEN
                    strokeWidth = 6f
                    ShareSoundManager.playClick()
                }
                ToolButton(icon = Icons.Default.Brush, isSelected = currentTool == DrawTool.PENCIL) {
                    currentTool = DrawTool.PENCIL
                    strokeWidth = 3f
                    ShareSoundManager.playClick()
                }
                ToolButton(icon = Icons.Default.Highlight, isSelected = currentTool == DrawTool.HIGHLIGHTER) {
                    currentTool = DrawTool.HIGHLIGHTER
                    strokeWidth = 18f
                    ShareSoundManager.playClick()
                }
            }

            // Color Palette
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(colors) { c ->
                    val isSelected = selectedColor == c
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(c)
                            .clickable {
                                selectedColor = c
                                ShareSoundManager.playClick()
                            }
                            .border(
                                width = if (isSelected) 2.dp else 0.dp,
                                color = if (isSelected) Color.White else Color.Transparent,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                        }
                    }
                }
            }

            // Undo / Clear
            Row {
                IconButton(
                    onClick = {
                        if (paths.isNotEmpty()) {
                            undonePaths.add(paths.removeAt(paths.lastIndex))
                            ShareSoundManager.playClick()
                        }
                    },
                    enabled = paths.isNotEmpty(),
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = {
                        paths.clear()
                        undonePaths.clear()
                        ShareSoundManager.playClick()
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Drawing Canvas
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(currentTool, selectedColor, strokeWidth) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                currentPoints.clear()
                                currentPoints.add(offset)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                currentPoints.add(change.position)
                            },
                            onDragEnd = {
                                if (currentPoints.isNotEmpty()) {
                                    paths.add(
                                        DrawPath(
                                            points = currentPoints.toList(),
                                            color = if (currentTool == DrawTool.HIGHLIGHTER) selectedColor.copy(alpha = 0.35f) else selectedColor,
                                            strokeWidth = strokeWidth,
                                            isHighlighter = currentTool == DrawTool.HIGHLIGHTER
                                        )
                                    )
                                    currentPoints.clear()
                                    undonePaths.clear()
                                }
                            }
                        )
                    }
            ) {
                // Draw existing paths
                for (drawPath in paths) {
                    if (drawPath.points.size > 1) {
                        val path = Path().apply {
                            moveTo(drawPath.points.first().x, drawPath.points.first().y)
                            for (p in drawPath.points) {
                                lineTo(p.x, p.y)
                            }
                        }
                        drawPath(
                            path = path,
                            color = drawPath.color,
                            style = Stroke(
                                width = drawPath.strokeWidth,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                }

                // Draw current stroke in progress
                if (currentPoints.size > 1) {
                    val activePath = Path().apply {
                        moveTo(currentPoints.first().x, currentPoints.first().y)
                        for (p in currentPoints) {
                            lineTo(p.x, p.y)
                        }
                    }
                    drawPath(
                        path = activePath,
                        color = if (currentTool == DrawTool.HIGHLIGHTER) selectedColor.copy(alpha = 0.35f) else selectedColor,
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
private fun ToolButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (isSelected) Color(0xFF6366F1) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(16.dp)
        )
    }
}
