package com.example.ui.screens.premium.blocknote

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.data.local.NoteRepository
import com.example.data.model.Note

@Composable
fun BlockNoteMainContainer(
    noteRepository: NoteRepository,
    onBackToTools: () -> Unit,
    onShowMessage: (String) -> Unit,
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    onScreenChanged: (BlockNoteScreen) -> Unit = {}
) {
    var currentScreen by remember { mutableStateOf(BlockNoteScreen.HOME) }
    var activeNote by remember { mutableStateOf<Note?>(null) }

    val allNotes by noteRepository.allNotes.collectAsState(initial = emptyList())
    val notebooks by noteRepository.allNotebooks.collectAsState(initial = emptyList())

    LaunchedEffect(currentScreen) {
        onScreenChanged(currentScreen)
    }

    BackHandler {
        if (currentScreen != BlockNoteScreen.HOME) {
            currentScreen = BlockNoteScreen.HOME
        } else {
            onBackToTools()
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
                    onOpenNote = { note ->
                        activeNote = note
                        currentScreen = BlockNoteScreen.NOTE_EDITOR
                    },
                    onOpenChecklist = { note ->
                        activeNote = note
                        currentScreen = BlockNoteScreen.CHECKLIST_EDITOR
                    },
                    onOpenDrawing = {
                        currentScreen = BlockNoteScreen.DRAWING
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
                    onShowMessage = onShowMessage
                )
            }
            BlockNoteScreen.CHECKLIST_EDITOR -> {
                BlockNoteChecklistScreen(
                    initialNote = activeNote,
                    noteRepository = noteRepository,
                    onBack = { currentScreen = BlockNoteScreen.HOME },
                    onShowMessage = onShowMessage
                )
            }
            BlockNoteScreen.DRAWING -> {
                BlockNoteDrawingScreen(
                    noteRepository = noteRepository,
                    onBack = { currentScreen = BlockNoteScreen.HOME },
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
