package com.example.ui.screens.premium.blocknote

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.BlockNoteStorageManager
import com.example.data.local.NoteRepository
import com.example.data.model.Note
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BlockNoteMainContainer(
    noteRepository: NoteRepository,
    isPremiumActive: Boolean = true,
    onOpenPremiumPaywall: () -> Unit = {},
    initialNoteId: Long? = null,
    onConsumeInitialNoteId: () -> Unit = {},
    openNewNote: Boolean = false,
    onConsumeOpenNewNote: () -> Unit = {},
    onBackToTools: () -> Unit,
    onShowMessage: (String) -> Unit,
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    onScreenChanged: (BlockNoteScreen) -> Unit = {},
    onFullScreenChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentScreen by remember { mutableStateOf(BlockNoteScreen.HOME) }
    var activeNote by remember { mutableStateOf<Note?>(null) }

    var drawingTargetNoteId by remember { mutableStateOf<Long?>(null) }
    var drawingExistingPath by remember { mutableStateOf<String?>(null) }
    var returnToEditorAfterDrawing by remember { mutableStateOf(false) }

    var mindMapTargetNoteId by remember { mutableStateOf<Long?>(null) }
    var mindMapExistingPath by remember { mutableStateOf<String?>(null) }
    var returnToEditorAfterMindMap by remember { mutableStateOf(false) }

    val allNotes by noteRepository.allNotes.collectAsState(initial = emptyList())
    val notebooks by noteRepository.allNotebooks.collectAsState(initial = emptyList())

    // Migrate pre-existing Room notes & legacy directories safely once without data loss
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            BlockNoteStorageManager.migrateExistingRoomNotes(context, noteRepository)
        }
    }

    // Handle deep-link from Home-Screen Widget to a specific note or new note
    LaunchedEffect(initialNoteId, openNewNote, isPremiumActive) {
        if (!isPremiumActive) return@LaunchedEffect
        if (initialNoteId != null && initialNoteId > 0L) {
            val match = withContext(Dispatchers.IO) { noteRepository.getNoteByIdDirect(initialNoteId) }
            if (match != null) {
                activeNote = match
                currentScreen = BlockNoteScreen.NOTE_EDITOR
            }
            onConsumeInitialNoteId()
        } else if (openNewNote) {
            activeNote = Note(title = "", content = "")
            currentScreen = BlockNoteScreen.NOTE_EDITOR
            onConsumeOpenNewNote()
        }
    }

    LaunchedEffect(currentScreen) {
        onScreenChanged(currentScreen)
        if (currentScreen != BlockNoteScreen.NOTE_EDITOR) {
            onFullScreenChanged(false)
        }
    }

    if (!isPremiumActive) {
        BackHandler { onBackToTools() }
        BlocNotePremiumLockedGate(
            preservedNotesCount = allNotes.size,
            onUpgrade = onOpenPremiumPaywall,
            onBack = onBackToTools
        )
        return
    }

    BackHandler {
        when (currentScreen) {
            BlockNoteScreen.DRAWING -> {
                if (returnToEditorAfterDrawing) {
                    val reloadId = drawingTargetNoteId
                    returnToEditorAfterDrawing = false
                    drawingTargetNoteId = null
                    drawingExistingPath = null
                    if (reloadId != null) {
                        scope.launch {
                            activeNote = withContext(Dispatchers.IO) { noteRepository.getNoteByIdDirect(reloadId) } ?: activeNote
                            currentScreen = BlockNoteScreen.NOTE_EDITOR
                        }
                    } else {
                        currentScreen = BlockNoteScreen.NOTE_EDITOR
                    }
                } else {
                    drawingTargetNoteId = null
                    drawingExistingPath = null
                    currentScreen = BlockNoteScreen.HOME
                }
            }
            BlockNoteScreen.MIND_MAP -> {
                if (returnToEditorAfterMindMap) {
                    val reloadId = mindMapTargetNoteId
                    returnToEditorAfterMindMap = false
                    mindMapTargetNoteId = null
                    mindMapExistingPath = null
                    if (reloadId != null) {
                        scope.launch {
                            activeNote = withContext(Dispatchers.IO) { noteRepository.getNoteByIdDirect(reloadId) } ?: activeNote
                            currentScreen = BlockNoteScreen.NOTE_EDITOR
                        }
                    } else {
                        currentScreen = BlockNoteScreen.NOTE_EDITOR
                    }
                } else {
                    mindMapTargetNoteId = null
                    mindMapExistingPath = null
                    currentScreen = BlockNoteScreen.HOME
                }
            }
            BlockNoteScreen.HOME, BlockNoteScreen.ALL_NOTES -> onBackToTools()
            else -> currentScreen = BlockNoteScreen.HOME
        }
    }

    AnimatedContent(
        targetState = currentScreen,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "block_note_screen_transition",
        modifier = Modifier.fillMaxSize()
    ) { screen ->
        when (screen) {
            BlockNoteScreen.HOME, BlockNoteScreen.ALL_NOTES -> {
                BlockNoteHomeScreen(
                    allNotes = allNotes,
                    notebooks = notebooks,
                    noteRepository = noteRepository,
                    onBackToTools = onBackToTools,
                    onOpenNote = { note ->
                        activeNote = note
                        currentScreen = BlockNoteScreen.NOTE_EDITOR
                    },
                    onCreateChecklistNote = {
                        activeNote = Note(title = "", content = "", category = "CHECKLIST")
                        currentScreen = BlockNoteScreen.NOTE_EDITOR
                    },
                    onOpenDrawing = { existingPath ->
                        drawingTargetNoteId = null
                        drawingExistingPath = existingPath
                        returnToEditorAfterDrawing = false
                        currentScreen = BlockNoteScreen.DRAWING
                    },
                    onOpenMindMap = { existingPath ->
                        mindMapTargetNoteId = null
                        mindMapExistingPath = existingPath
                        returnToEditorAfterMindMap = false
                        currentScreen = BlockNoteScreen.MIND_MAP
                    },
                    onOpenNotebooks = {
                        currentScreen = BlockNoteScreen.NOTEBOOKS
                    },
                    onOpenDataSecurity = {
                        currentScreen = BlockNoteScreen.DATA_SECURITY
                    },
                    onOpenSettings = {
                        currentScreen = BlockNoteScreen.SETTINGS
                    },
                    onShowMessage = onShowMessage,
                    externalSearchQuery = externalSearchQuery,
                    onClearExternalSearch = onClearExternalSearch
                )
            }
            BlockNoteScreen.NOTE_EDITOR -> {
                BlockNoteEditorScreen(
                    initialNote = activeNote ?: Note(title = "", content = ""),
                    notebooks = notebooks,
                    noteRepository = noteRepository,
                    onBack = { currentScreen = BlockNoteScreen.HOME },
                    onLaunchDrawingForNote = { targetId, existingJsonPath ->
                        drawingTargetNoteId = targetId
                        drawingExistingPath = existingJsonPath
                        returnToEditorAfterDrawing = true
                        currentScreen = BlockNoteScreen.DRAWING
                    },
                    onLaunchMindMapForNote = { targetId, existingMapPath ->
                        mindMapTargetNoteId = targetId
                        mindMapExistingPath = existingMapPath
                        returnToEditorAfterMindMap = true
                        currentScreen = BlockNoteScreen.MIND_MAP
                    },
                    onShowMessage = onShowMessage,
                    onFullScreenChanged = onFullScreenChanged
                )
            }
            BlockNoteScreen.DRAWING -> {
                BlockNoteDrawingScreen(
                    noteRepository = noteRepository,
                    attachToNoteId = drawingTargetNoteId,
                    existingDrawingJsonPath = drawingExistingPath,
                    onBack = {
                        if (returnToEditorAfterDrawing) {
                            val reloadId = drawingTargetNoteId
                            returnToEditorAfterDrawing = false
                            drawingTargetNoteId = null
                            drawingExistingPath = null
                            if (reloadId != null) {
                                scope.launch {
                                    activeNote = withContext(Dispatchers.IO) { noteRepository.getNoteByIdDirect(reloadId) } ?: activeNote
                                    currentScreen = BlockNoteScreen.NOTE_EDITOR
                                }
                            } else {
                                currentScreen = BlockNoteScreen.NOTE_EDITOR
                            }
                        } else {
                            drawingTargetNoteId = null
                            drawingExistingPath = null
                            currentScreen = BlockNoteScreen.HOME
                        }
                    },
                    onShowMessage = onShowMessage
                )
            }
            BlockNoteScreen.MIND_MAP -> {
                BlockNoteMindMapScreen(
                    noteRepository = noteRepository,
                    attachToNoteId = mindMapTargetNoteId,
                    existingMindMapPath = mindMapExistingPath,
                    onBack = {
                        if (returnToEditorAfterMindMap) {
                            val reloadId = mindMapTargetNoteId
                            returnToEditorAfterMindMap = false
                            mindMapTargetNoteId = null
                            mindMapExistingPath = null
                            if (reloadId != null) {
                                scope.launch {
                                    activeNote = withContext(Dispatchers.IO) { noteRepository.getNoteByIdDirect(reloadId) } ?: activeNote
                                    currentScreen = BlockNoteScreen.NOTE_EDITOR
                                }
                            } else {
                                currentScreen = BlockNoteScreen.NOTE_EDITOR
                            }
                        } else {
                            mindMapTargetNoteId = null
                            mindMapExistingPath = null
                            currentScreen = BlockNoteScreen.HOME
                        }
                    },
                    onShowMessage = onShowMessage
                )
            }
            BlockNoteScreen.NOTEBOOKS -> {
                BlockNoteNotebooksScreen(
                    notebooks = notebooks,
                    allNotes = allNotes,
                    noteRepository = noteRepository,
                    onBack = { currentScreen = BlockNoteScreen.HOME },
                    onShowMessage = onShowMessage
                )
            }
            BlockNoteScreen.DATA_SECURITY -> {
                BlockNoteDataSecurityScreen(
                    noteRepository = noteRepository,
                    onOpenNote = { note ->
                        activeNote = note
                        currentScreen = BlockNoteScreen.NOTE_EDITOR
                    },
                    onBack = { currentScreen = BlockNoteScreen.HOME },
                    onShowMessage = onShowMessage
                )
            }
            BlockNoteScreen.SETTINGS -> {
                BlockNoteSettingsScreen(
                    onBack = { currentScreen = BlockNoteScreen.HOME },
                    onShowMessage = onShowMessage
                )
            }
        }
    }
}

@Composable
private fun BlocNotePremiumLockedGate(
    preservedNotesCount: Int,
    onUpgrade: () -> Unit,
    onBack: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val amber = Color(0xFFF59E0B)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
            .testTag("block_note_premium_locked_screen")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("block_note_locked_back_btn")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Bloc Note",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isDark) Color(0xFF0E1C36) else Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .border(1.dp, amber.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
                    .testTag("block_note_premium_locked_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(amber.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "VIP Required",
                            tint = amber,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    Text(
                        text = "VIP Membership Required",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "Block Note is a LinkUp VIP Tool. Become a VIP Member or renew your VIP Subscription to create, edit, sketch, mind-map, export, and manage your notes.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF0D9488).copy(alpha = 0.12f))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = if (preservedNotesCount > 0) {
                                "$preservedNotesCount existing note(s) & files remain safely preserved on your device. Access restores automatically on renewal."
                            } else {
                                "All notes and attachments stay safely preserved on your device even when VIP Membership expires."
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF0D9488),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("block_note_preserved_count")
                        )
                    }

                    Button(
                        onClick = onUpgrade,
                        colors = ButtonDefaults.buttonColors(containerColor = amber),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("block_note_upgrade_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.WorkspacePremium,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Become a VIP Member",
                            color = Color.Black,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        onClick = onBack,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text("Back to Tools")
                    }
                }
            }
        }
    }
}
