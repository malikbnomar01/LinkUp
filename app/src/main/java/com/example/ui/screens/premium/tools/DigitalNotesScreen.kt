package com.example.ui.screens.premium.tools

import androidx.compose.runtime.Composable
import com.example.data.local.NoteRepository
import com.example.ui.screens.premium.blocknote.BlockNoteMainContainer
import com.example.ui.screens.premium.blocknote.BlockNoteScreen

/**
 * LinkUp Premium Bloc Note tool integration entry point.
 */
@Composable
fun DigitalNotesScreen(
    noteRepository: NoteRepository,
    isPremiumActive: Boolean = true,
    onOpenPremiumPaywall: () -> Unit = {},
    initialNoteId: Long? = null,
    onConsumeInitialNoteId: () -> Unit = {},
    openNewNote: Boolean = false,
    onConsumeOpenNewNote: () -> Unit = {},
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit = {},
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    onScreenChanged: (BlockNoteScreen) -> Unit = {},
    onFullScreenChanged: (Boolean) -> Unit = {}
) {
    BlockNoteMainContainer(
        noteRepository = noteRepository,
        isPremiumActive = isPremiumActive,
        onOpenPremiumPaywall = onOpenPremiumPaywall,
        initialNoteId = initialNoteId,
        onConsumeInitialNoteId = onConsumeInitialNoteId,
        openNewNote = openNewNote,
        onConsumeOpenNewNote = onConsumeOpenNewNote,
        onBackToTools = onBack,
        onShowMessage = onShowMessage,
        externalSearchQuery = externalSearchQuery,
        onClearExternalSearch = onClearExternalSearch,
        onScreenChanged = onScreenChanged,
        onFullScreenChanged = onFullScreenChanged
    )
}
