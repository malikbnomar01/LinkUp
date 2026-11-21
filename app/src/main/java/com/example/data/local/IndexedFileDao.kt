package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface IndexedFileDao {

    @Query("SELECT * FROM indexed_files ORDER BY isDirectory DESC, modifiedTime DESC")
    fun observeAll(): Flow<List<IndexedFileEntity>>

    @Query("SELECT * FROM indexed_files ORDER BY isDirectory DESC, modifiedTime DESC")
    suspend fun getAllSnapshot(): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files WHERE parentDirectory = :parentDir ORDER BY isDirectory DESC, name COLLATE NOCASE ASC")
    suspend fun getByParentDirectory(parentDir: String): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files WHERE categoryName = :categoryName AND isDirectory = 0 ORDER BY modifiedTime DESC")
    suspend fun getByCategory(categoryName: String): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files WHERE isHidden = 1 ORDER BY isDirectory DESC, name COLLATE NOCASE ASC")
    suspend fun getHiddenItems(): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files WHERE (name LIKE '%' || :query || '%' OR path LIKE '%' || :query || '%' OR extension LIKE '%' || :query || '%' OR mimeType LIKE '%' || :query || '%') ORDER BY isDirectory DESC, name COLLATE NOCASE ASC")
    suspend fun search(query: String): List<IndexedFileEntity>

    @Query("SELECT COUNT(*) FROM indexed_files WHERE isDirectory = 0")
    suspend fun getFileCount(): Int

    @Query("SELECT COUNT(*) FROM indexed_files WHERE isDirectory = 1")
    suspend fun getFolderCount(): Int

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM indexed_files WHERE isDirectory = 0")
    suspend fun getTotalIndexedBytes(): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOne(item: IndexedFileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<IndexedFileEntity>)

    @Query("DELETE FROM indexed_files WHERE path = :path")
    suspend fun deleteByPath(path: String)

    @Query("DELETE FROM indexed_files WHERE path LIKE :pathPrefix || '%'")
    suspend fun deleteByPathPrefix(pathPrefix: String)

    @Query("DELETE FROM indexed_files")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceIndex(items: List<IndexedFileEntity>) {
        clearAll()
        items.chunked(500).forEach { batch ->
            upsertAll(batch)
        }
    }
}
