package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "video_metadata",
    indices = [
        Index(value = ["category"]),
        Index(value = ["lastPlayedAt"]),
        Index(value = ["updatedAt"])
    ]
)
data class VideoMetadataEntity(
    @PrimaryKey val normalizedPath: String,
    val originalPath: String,
    val contentUriString: String? = null,
    val category: String = "VIDEOS",
    val lastPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastPlayedAt: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis(),
    val isManualCategoryOverride: Boolean = false,
    val fileModifiedTime: Long = 0L,
    val fileSizeBytes: Long = 0L
)

@Dao
interface VideoMetadataDao {

    @Query("SELECT * FROM video_metadata ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<VideoMetadataEntity>>

    @Query("SELECT * FROM video_metadata ORDER BY updatedAt DESC")
    suspend fun getAllSnapshot(): List<VideoMetadataEntity>

    @Query("SELECT * FROM video_metadata WHERE normalizedPath = :normalizedPath LIMIT 1")
    suspend fun getByPath(normalizedPath: String): VideoMetadataEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: VideoMetadataEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<VideoMetadataEntity>)

    @Query("UPDATE video_metadata SET category = :category, isManualCategoryOverride = :isManualOverride, updatedAt = :updatedAt WHERE normalizedPath = :normalizedPath")
    suspend fun updateCategory(
        normalizedPath: String,
        category: String,
        isManualOverride: Boolean = true,
        updatedAt: Long = System.currentTimeMillis()
    ): Int

    @Query("UPDATE video_metadata SET lastPositionMs = :positionMs, durationMs = :durationMs, lastPlayedAt = :lastPlayedAt, updatedAt = :updatedAt WHERE normalizedPath = :normalizedPath")
    suspend fun updateProgress(
        normalizedPath: String,
        positionMs: Long,
        durationMs: Long,
        lastPlayedAt: Long = System.currentTimeMillis(),
        updatedAt: Long = System.currentTimeMillis()
    ): Int

    @Query("DELETE FROM video_metadata WHERE normalizedPath = :normalizedPath")
    suspend fun deleteByPath(normalizedPath: String)

    @Query("DELETE FROM video_metadata")
    suspend fun clearAll()
}
