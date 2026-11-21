package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.SecureVaultItem
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for the encrypted Room database table secured_vault_items.
 */
@Dao
interface SecureVaultDao {
    @Query("SELECT * FROM secured_vault_items ORDER BY timestamp DESC")
    fun getAllSecuredItems(): Flow<List<SecureVaultItem>>

    @Query("SELECT * FROM secured_vault_items WHERE itemType = :type ORDER BY timestamp DESC")
    fun getSecuredItemsByType(type: String): Flow<List<SecureVaultItem>>

    @Query("SELECT * FROM secured_vault_items WHERE category = :category ORDER BY timestamp DESC")
    fun getSecuredItemsByCategory(category: String): Flow<List<SecureVaultItem>>

    @Query("SELECT * FROM secured_vault_items WHERE folderName = :folder ORDER BY timestamp DESC")
    fun getSecuredItemsByFolder(folder: String): Flow<List<SecureVaultItem>>

    @Query("SELECT * FROM secured_vault_items WHERE id = :id LIMIT 1")
    suspend fun getSecuredItemById(id: Long): SecureVaultItem?

    @Query("SELECT COUNT(*) FROM secured_vault_items")
    fun getSecuredItemsCount(): Flow<Int>

    @Query("SELECT SUM(sizeBytes) FROM secured_vault_items")
    fun getTotalVaultSizeBytes(): Flow<Long?>

    @Query("SELECT * FROM secured_vault_items WHERE title LIKE '%' || :query || '%' OR originalFileName LIKE '%' || :query || '%' ORDER BY timestamp DESC")
    fun searchSecuredItems(query: String): Flow<List<SecureVaultItem>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSecuredItem(item: SecureVaultItem): Long

    @Update
    suspend fun updateSecuredItem(item: SecureVaultItem)

    @Delete
    suspend fun deleteSecuredItem(item: SecureVaultItem)

    @Query("DELETE FROM secured_vault_items WHERE id = :id")
    suspend fun deleteSecuredItemById(id: Long)

    @Query("DELETE FROM secured_vault_items")
    suspend fun clearAllSecuredItems()
}
