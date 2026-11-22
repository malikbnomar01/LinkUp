package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteDao {

    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    suspend fun getAllSnapshot(): List<FavoriteEntity>

    @Query("SELECT * FROM favorites WHERE normalizedPath = :normalizedPath LIMIT 1")
    suspend fun findByNormalizedPath(normalizedPath: String): FavoriteEntity?

    @Query("SELECT * FROM favorites WHERE contentUriString = :contentUri LIMIT 1")
    suspend fun findByContentUri(contentUri: String): FavoriteEntity?

    @Query("SELECT * FROM favorites WHERE originalPath LIKE :prefix || '%'")
    suspend fun findByPathPrefix(prefix: String): List<FavoriteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: FavoriteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<FavoriteEntity>)

    @Query("DELETE FROM favorites WHERE normalizedPath = :normalizedPath")
    suspend fun deleteByNormalizedPath(normalizedPath: String)

    @Query("DELETE FROM favorites WHERE normalizedPath IN (:normalizedPaths)")
    suspend fun deleteByNormalizedPaths(normalizedPaths: List<String>)

    @Query("DELETE FROM favorites WHERE originalPath LIKE :prefix || '%'")
    suspend fun deleteByPathPrefix(prefix: String)

    @Query("DELETE FROM favorites")
    suspend fun clearAll()
}
