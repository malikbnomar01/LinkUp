package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TrashDao {

    @Query("SELECT * FROM trash_items ORDER BY deletedAt DESC")
    fun observeAll(): Flow<List<TrashItemEntity>>

    @Query("SELECT * FROM trash_items ORDER BY deletedAt DESC")
    suspend fun getAllSnapshot(): List<TrashItemEntity>

    @Query("SELECT * FROM trash_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TrashItemEntity?

    @Query("SELECT * FROM trash_items WHERE normalizedOriginalPath = :normalizedPath ORDER BY deletedAt DESC")
    suspend fun findByNormalizedOriginalPath(normalizedPath: String): List<TrashItemEntity>

    @Query("SELECT * FROM trash_items WHERE trashedPath = :trashedPath LIMIT 1")
    suspend fun findByTrashedPath(trashedPath: String): TrashItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: TrashItemEntity)

    @Query("DELETE FROM trash_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM trash_items WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM trash_items")
    suspend fun clearAll()
}
