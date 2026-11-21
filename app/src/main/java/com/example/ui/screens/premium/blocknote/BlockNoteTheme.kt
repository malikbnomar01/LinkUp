package com.example.ui.screens.premium.blocknote

import androidx.compose.ui.graphics.Color

object BlockNoteTheme {
    val PrimaryBlue = Color(0xFF2563EB)
    val IndigoAccent = Color(0xFF6366F1)
    val PurpleAccent = Color(0xFF7C3AED)
    val AmberAccent = Color(0xFFF59E0B)
    val EmeraldAccent = Color(0xFF10B981)
    val RoseAccent = Color(0xFFEF4444)

    val NoteColors = listOf(
        0xFF2563EB, // Electric Blue
        0xFF6366F1, // Indigo
        0xFF7C3AED, // Purple
        0xFF0D9488, // Teal
        0xFF10B981, // Emerald
        0xFFF59E0B, // Amber
        0xFFEF4444, // Rose
        0xFF475569  // Slate
    )
}

enum class BlockNoteScreen {
    HOME,
    ALL_NOTES,
    NOTE_EDITOR,
    CHECKLIST_EDITOR,
    DRAWING,
    NOTEBOOKS,
    DATA_SECURITY,
    SETTINGS
}

data class ChecklistItem(
    val id: String,
    val text: String,
    val isDone: Boolean = false
)
