package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.Note
import com.example.data.model.Notebook
import com.example.data.model.NoteTag
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {

    // Active Notes (not archived, not in trash)
    @Query("SELECT * FROM notes WHERE isTrashed = 0 AND isArchived = 0 AND inVault = 0 ORDER BY isPinned DESC, timestamp DESC")
    fun getAllNotes(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE id = :id")
    fun getNoteById(id: Long): Flow<Note?>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun getNoteByIdDirect(id: Long): Note?

    @Query("SELECT * FROM notes WHERE isPinned = 1 AND isTrashed = 0 AND isArchived = 0 ORDER BY timestamp DESC")
    fun getPinnedNotes(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE notebookName = :notebookName AND isTrashed = 0 AND isArchived = 0 ORDER BY isPinned DESC, timestamp DESC")
    fun getNotesByNotebook(notebookName: String): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE isArchived = 1 AND isTrashed = 0 ORDER BY timestamp DESC")
    fun getArchivedNotes(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE isTrashed = 1 ORDER BY timestamp DESC")
    fun getTrashedNotes(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE (isLocked = 1 OR inVault = 1) AND isTrashed = 0 ORDER BY timestamp DESC")
    fun getPrivateNotes(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE inVault = 1 ORDER BY timestamp DESC")
    fun getVaultNotes(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE (category = 'CHECKLIST' OR category = 'TODO') AND isTrashed = 0 AND isArchived = 0 ORDER BY isDone ASC, timestamp DESC")
    fun getChecklists(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE reminderTime IS NOT NULL AND isTrashed = 0 ORDER BY reminderTime ASC")
    fun getNotesWithReminders(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE category = :category AND isTrashed = 0 AND isArchived = 0 ORDER BY timestamp DESC")
    fun getNotesByCategory(category: String): Flow<List<Note>>

    @Query("""
        SELECT * FROM notes 
        WHERE isTrashed = 0 AND isArchived = 0 
          AND (title LIKE '%' || :query || '%' OR content LIKE '%' || :query || '%' OR tags LIKE '%' || :query || '%')
        ORDER BY isPinned DESC, timestamp DESC
    """)
    fun searchNotes(query: String): Flow<List<Note>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: Note): Long

    @Update
    suspend fun updateNote(note: Note)

    @Delete
    suspend fun deleteNote(note: Note)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteNoteById(id: Long)

    @Query("DELETE FROM notes WHERE isTrashed = 1")
    suspend fun emptyTrash()

    // Notebooks
    @Query("SELECT * FROM notebooks ORDER BY name ASC")
    fun getAllNotebooks(): Flow<List<Notebook>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotebook(notebook: Notebook): Long

    @Update
    suspend fun updateNotebook(notebook: Notebook)

    @Delete
    suspend fun deleteNotebook(notebook: Notebook)

    @Query("DELETE FROM notebooks WHERE id = :id")
    suspend fun deleteNotebookById(id: Long)

    // Note Tags
    @Query("SELECT * FROM note_tags ORDER BY name ASC")
    fun getAllTags(): Flow<List<NoteTag>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTag(tag: NoteTag): Long

    @Delete
    suspend fun deleteTag(tag: NoteTag)
}
