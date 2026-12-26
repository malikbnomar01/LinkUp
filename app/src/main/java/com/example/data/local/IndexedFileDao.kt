package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class CategoryAggregateRow(
    val categoryName: String,
    val fileCount: Int,
    val totalBytes: Long
)

data class IndexedFileSignature(
    val path: String,
    val modifiedTime: Long,
    val sizeBytes: Long,
    val categoryName: String,
    val isDirectory: Boolean
)

@Dao
interface IndexedFileDao {

    @Query("SELECT * FROM indexed_files ORDER BY isDirectory DESC, modifiedTime DESC")
    fun observeAll(): Flow<List<IndexedFileEntity>>

    @Query("SELECT * FROM indexed_files ORDER BY isDirectory DESC, modifiedTime DESC")
    suspend fun getAllSnapshot(): List<IndexedFileEntity>

    @Query("SELECT path, modifiedTime, sizeBytes, categoryName, isDirectory FROM indexed_files")
    suspend fun getAllSignatures(): List<IndexedFileSignature>

    @Query("SELECT * FROM indexed_files WHERE parentDirectory = :parentDir ORDER BY isDirectory DESC, name COLLATE NOCASE ASC")
    suspend fun getByParentDirectory(parentDir: String): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files WHERE categoryName = :categoryName AND isDirectory = 0 ORDER BY modifiedTime DESC")
    suspend fun getByCategory(categoryName: String): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files WHERE categoryName = :categoryName AND isDirectory = 0 ORDER BY modifiedTime DESC LIMIT :limit OFFSET :offset")
    suspend fun getByCategoryPaged(categoryName: String, limit: Int, offset: Int): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files ORDER BY isDirectory DESC, modifiedTime DESC LIMIT :limit OFFSET :offset")
    suspend fun getFilesPaged(limit: Int, offset: Int): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files WHERE isDirectory = 0 AND LOWER(extension) = 'zip' ORDER BY modifiedTime DESC")
    suspend fun getZipFiles(): List<IndexedFileEntity>

    @Query("SELECT categoryName, COUNT(*) AS fileCount, COALESCE(SUM(sizeBytes), 0) AS totalBytes FROM indexed_files WHERE isDirectory = 0 GROUP BY categoryName")
    suspend fun getCategoryAggregates(): List<CategoryAggregateRow>

    @Query(
        """
        SELECT * FROM indexed_files
        WHERE isDirectory = 0
          AND (
            categoryName = 'DOWNLOADS'
            OR LOWER(path) LIKE '%/download/%'
            OR LOWER(path) LIKE '%/downloads/%'
            OR LOWER(path) LIKE '%/linkup/downloaded/%'
          )
        ORDER BY modifiedTime DESC
        """
    )
    suspend fun getDownloadFiles(): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files WHERE isHidden = 1 ORDER BY isDirectory DESC, name COLLATE NOCASE ASC")
    suspend fun getHiddenItems(): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files WHERE (name LIKE '%' || :query || '%' OR path LIKE '%' || :query || '%' OR extension LIKE '%' || :query || '%' OR mimeType LIKE '%' || :query || '%') ORDER BY isDirectory DESC, name COLLATE NOCASE ASC")
    suspend fun search(query: String): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files WHERE (name LIKE '%' || :query || '%' OR path LIKE '%' || :query || '%' OR extension LIKE '%' || :query || '%' OR mimeType LIKE '%' || :query || '%') ORDER BY isDirectory DESC, modifiedTime DESC LIMIT :limit")
    suspend fun searchLimited(query: String, limit: Int): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files WHERE isDirectory = 0 AND isHidden = 0 ORDER BY modifiedTime DESC LIMIT :limit")
    suspend fun getRecentFiles(limit: Int): List<IndexedFileEntity>

    @Query("SELECT * FROM indexed_files WHERE isDirectory = 0 ORDER BY modifiedTime DESC LIMIT :limit")
    suspend fun getRecentFilesIncludingHidden(limit: Int): List<IndexedFileEntity>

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

    @Query("DELETE FROM indexed_files WHERE path IN (:paths)")
    suspend fun deleteByPaths(paths: List<String>)

    @Query("DELETE FROM indexed_files WHERE path LIKE :pathPrefix || '%'")
    suspend fun deleteByPathPrefix(pathPrefix: String)

    @Query("DELETE FROM indexed_files")
    suspend fun clearAll()

    @Transaction
    suspend fun upsertBatches(items: List<IndexedFileEntity>) {
        items.chunked(300).forEach { batch ->
            upsertAll(batch)
        }
    }

    @Transaction
    suspend fun incrementalSync(items: List<IndexedFileEntity>) {
        val existingByPath = getAllSignatures().associateBy { it.path }
        val newPaths = items.mapTo(HashSet(items.size)) { it.path }
        val toDelete = existingByPath.keys.filter { it !in newPaths }
        val toUpsert = items.filter { item ->
            val prev = existingByPath[item.path]
            prev == null ||
                prev.modifiedTime != item.modifiedTime ||
                prev.sizeBytes != item.sizeBytes ||
                prev.categoryName != item.categoryName ||
                prev.isDirectory != item.isDirectory
        }
        toDelete.chunked(450).forEach { batch ->
            deleteByPaths(batch)
        }
        toUpsert.chunked(300).forEach { batch ->
            upsertAll(batch)
        }
    }

    @Transaction
    suspend fun replaceIndex(items: List<IndexedFileEntity>) {
        incrementalSync(items)
    }
}
