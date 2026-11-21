package com.example.data.local

import com.example.data.model.Note
import com.example.data.model.Notebook
import com.example.data.model.NoteTag
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/**
 * Repository to handle full CRUD operations, organization, security, and backup
 * for the LinkUp Block Note application.
 */
class NoteRepository(private val noteDao: NoteDao) {

    val allNotes: Flow<List<Note>> = noteDao.getAllNotes()
    val pinnedNotes: Flow<List<Note>> = noteDao.getPinnedNotes()
    val archivedNotes: Flow<List<Note>> = noteDao.getArchivedNotes()
    val trashedNotes: Flow<List<Note>> = noteDao.getTrashedNotes()
    val privateNotes: Flow<List<Note>> = noteDao.getPrivateNotes()
    val checklists: Flow<List<Note>> = noteDao.getChecklists()
    val reminders: Flow<List<Note>> = noteDao.getNotesWithReminders()
    val allNotebooks: Flow<List<Notebook>> = noteDao.getAllNotebooks()
    val allTags: Flow<List<NoteTag>> = noteDao.getAllTags()

    fun getNoteById(id: Long): Flow<Note?> = noteDao.getNoteById(id)

    suspend fun getNoteByIdDirect(id: Long): Note? = noteDao.getNoteByIdDirect(id)

    fun getNotesByNotebook(notebookName: String): Flow<List<Note>> = noteDao.getNotesByNotebook(notebookName)

    fun getNotesByCategory(category: String): Flow<List<Note>> = noteDao.getNotesByCategory(category)

    fun searchNotes(query: String): Flow<List<Note>> = noteDao.searchNotes(query)

    suspend fun insertNote(note: Note): Long = noteDao.insertNote(note)

    suspend fun updateNote(note: Note) = noteDao.updateNote(note)

    suspend fun deleteNote(note: Note) = noteDao.deleteNote(note)

    suspend fun deleteNoteById(id: Long) = noteDao.deleteNoteById(id)

    // Soft delete to Trash
    suspend fun trashNote(note: Note) {
        noteDao.updateNote(note.copy(isTrashed = true, timestamp = System.currentTimeMillis()))
    }

    // Restore from Trash
    suspend fun restoreFromTrash(note: Note) {
        noteDao.updateNote(note.copy(isTrashed = false, timestamp = System.currentTimeMillis()))
    }

    // Empty Trash
    suspend fun emptyTrash() = noteDao.emptyTrash()

    // Archive / Unarchive
    suspend fun archiveNote(note: Note) {
        noteDao.updateNote(note.copy(isArchived = true, isPinned = false, timestamp = System.currentTimeMillis()))
    }

    suspend fun unarchiveNote(note: Note) {
        noteDao.updateNote(note.copy(isArchived = false, timestamp = System.currentTimeMillis()))
    }

    // Pinning & Completion
    suspend fun togglePin(note: Note) {
        noteDao.updateNote(note.copy(isPinned = !note.isPinned, timestamp = System.currentTimeMillis()))
    }

    suspend fun toggleDone(note: Note) {
        noteDao.updateNote(note.copy(isDone = !note.isDone, timestamp = System.currentTimeMillis()))
    }

    // Privacy / Lock
    suspend fun toggleLock(note: Note) {
        noteDao.updateNote(note.copy(isLocked = !note.isLocked, inVault = !note.isLocked, timestamp = System.currentTimeMillis()))
    }

    // Duplicate
    suspend fun duplicateNote(note: Note): Long {
        val copy = note.copy(
            id = 0,
            title = "${note.title} (Copy)",
            createdTimestamp = System.currentTimeMillis(),
            timestamp = System.currentTimeMillis()
        )
        return noteDao.insertNote(copy)
    }

    // Move to Notebook
    suspend fun moveNoteToNotebook(note: Note, notebookName: String) {
        noteDao.updateNote(note.copy(notebookName = notebookName, timestamp = System.currentTimeMillis()))
    }

    // Notebooks
    suspend fun insertNotebook(notebook: Notebook): Long = noteDao.insertNotebook(notebook)

    suspend fun updateNotebook(notebook: Notebook) = noteDao.updateNotebook(notebook)

    suspend fun deleteNotebook(notebook: Notebook) = noteDao.deleteNotebook(notebook)

    suspend fun deleteNotebookById(id: Long) = noteDao.deleteNotebookById(id)

    // Tags
    suspend fun insertTag(tag: NoteTag): Long = noteDao.insertTag(tag)

    suspend fun deleteTag(tag: NoteTag) = noteDao.deleteTag(tag)

    // Backup & Restore
    suspend fun exportBackupJson(): String {
        val notes = allNotes.first()
        val notebooks = allNotebooks.first()
        val tags = allTags.first()

        val root = JSONObject()
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())

        val notesArray = JSONArray()
        for (n in notes) {
            val obj = JSONObject()
            obj.put("title", n.title)
            obj.put("content", n.content)
            obj.put("category", n.category)
            obj.put("colorTag", n.colorTag)
            obj.put("notebookName", n.notebookName)
            obj.put("isPinned", n.isPinned)
            obj.put("isDone", n.isDone)
            obj.put("tags", n.tags)
            obj.put("checklistJson", n.checklistJson)
            obj.put("drawingData", n.drawingData)
            obj.put("reminderTime", n.reminderTime ?: -1L)
            notesArray.put(obj)
        }
        root.put("notes", notesArray)

        val notebooksArray = JSONArray()
        for (nb in notebooks) {
            val obj = JSONObject()
            obj.put("name", nb.name)
            obj.put("color", nb.color)
            obj.put("iconName", nb.iconName)
            notebooksArray.put(obj)
        }
        root.put("notebooks", notebooksArray)

        return root.toString(2)
    }

    suspend fun restoreBackupJson(jsonString: String): Int {
        return try {
            val root = JSONObject(jsonString)
            val notesArray = root.optJSONArray("notes") ?: return 0
            var imported = 0
            for (i in 0 until notesArray.length()) {
                val obj = notesArray.getJSONObject(i)
                val reminder = obj.optLong("reminderTime", -1L)
                val note = Note(
                    title = obj.optString("title", "Untitled"),
                    content = obj.optString("content", ""),
                    category = obj.optString("category", "NOTES"),
                    colorTag = obj.optLong("colorTag", 0xFF2563EB),
                    notebookName = obj.optString("notebookName", "General"),
                    isPinned = obj.optBoolean("isPinned", false),
                    isDone = obj.optBoolean("isDone", false),
                    tags = obj.optString("tags", ""),
                    checklistJson = obj.optString("checklistJson", ""),
                    drawingData = obj.optString("drawingData", ""),
                    reminderTime = if (reminder > 0) reminder else null,
                    timestamp = System.currentTimeMillis()
                )
                insertNote(note)
                imported++
            }
            imported
        } catch (e: Exception) {
            0
        }
    }
}
