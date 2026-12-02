package com.example.ui.screens.premium.tools

import androidx.compose.runtime.Composable
import com.example.data.local.NoteRepository
import com.example.ui.screens.premium.blocknote.BlockNoteMainContainer
import com.example.ui.screens.premium.blocknote.BlockNoteScreen

/**
 * LinkUp Premium Block Note tool integration entry point.
 */
@Composable
fun DigitalNotesScreen(
    noteRepository: NoteRepository,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    onScreenChanged: (BlockNoteScreen) -> Unit = {}
) {
    BlockNoteMainContainer(
        noteRepository = noteRepository,
        onBackToTools = onBack,
        onShowMessage = onShowMessage,
        externalSearchQuery = externalSearchQuery,
        onClearExternalSearch = onClearExternalSearch,
        onScreenChanged = onScreenChanged
    )
}
