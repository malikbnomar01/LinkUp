package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RecentFileDao {

    @Query("SELECT * FROM recent_files ORDER BY CASE WHEN addedTime > 0 THEN addedTime ELSE detectedAtMs END DESC, detectedAtMs DESC")
    fun observeAll(): Flow<List<RecentFileEntity>>

    @Query("SELECT * FROM recent_files ORDER BY CASE WHEN addedTime > 0 THEN addedTime ELSE detectedAtMs END DESC, detectedAtMs DESC LIMIT :limit")
    fun observeTop(limit: Int): Flow<List<RecentFileEntity>>

    @Query("SELECT * FROM recent_files ORDER BY CASE WHEN addedTime > 0 THEN addedTime ELSE detectedAtMs END DESC, detectedAtMs DESC")
    suspend fun getAllSnapshot(): List<RecentFileEntity>

    @Query("SELECT * FROM recent_files ORDER BY CASE WHEN addedTime > 0 THEN addedTime ELSE detectedAtMs END DESC, detectedAtMs DESC LIMIT :limit")
    suspend fun getTopSnapshot(limit: Int): List<RecentFileEntity>

    @Query("SELECT * FROM recent_files WHERE normalizedPath = :normalizedPath LIMIT 1")
    suspend fun getByNormalizedPath(normalizedPath: String): RecentFileEntity?

    @Query("SELECT * FROM recent_files WHERE stableKey = :stableKey AND stableKey != '' LIMIT 1")
    suspend fun getByStableKey(stableKey: String): RecentFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: RecentFileEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(item: RecentFileEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfAbsent(items: List<RecentFileEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<RecentFileEntity>)

    @Query(
        """
        UPDATE recent_files
        SET sizeBytes = :sizeBytes,
            modifiedTime = :modifiedTime,
            fileExists = :fileExists,
            contentUriString = COALESCE(:contentUriString, contentUriString)
        WHERE normalizedPath = :normalizedPath
        """
    )
    suspend fun updateMetadataOnly(
        normalizedPath: String,
        sizeBytes: Long,
        modifiedTime: Long,
        fileExists: Boolean,
        contentUriString: String?
    )

    @Query("UPDATE recent_files SET fileExists = :exists WHERE normalizedPath = :normalizedPath")
    suspend fun updateFileExists(normalizedPath: String, exists: Boolean)

    @Query("UPDATE recent_files SET fileExists = 0 WHERE path = :path OR normalizedPath = :normalizedPath OR path LIKE :pathPrefix || '%'")
    suspend fun markMissingByPathOrPrefix(path: String, normalizedPath: String, pathPrefix: String)

    @Query("DELETE FROM recent_files WHERE normalizedPath = :normalizedPath")
    suspend fun deleteByNormalizedPath(normalizedPath: String)

    @Query("DELETE FROM recent_files WHERE normalizedPath IN (:normalizedPaths)")
    suspend fun deleteByNormalizedPaths(normalizedPaths: List<String>)

    @Query("DELETE FROM recent_files WHERE path = :path OR normalizedPath = :normalizedPath")
    suspend fun deleteByPath(path: String, normalizedPath: String)

    @Query("DELETE FROM recent_files WHERE path LIKE :pathPrefix || '%'")
    suspend fun deleteByPathPrefix(pathPrefix: String)

    @Query("DELETE FROM recent_files WHERE actionType = 'OPENED'")
    suspend fun deleteLegacyOpenedEntries()

    @Query("DELETE FROM recent_files")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM recent_files")
    suspend fun count(): Int
}
