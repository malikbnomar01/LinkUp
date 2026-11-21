package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TransferRecordDao {

    @Query("SELECT * FROM transfer_history ORDER BY timestamp DESC")
    fun getAllTransfers(): Flow<List<TransferRecordEntity>>

    @Query("SELECT * FROM transfer_history ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentTransfers(limit: Int): Flow<List<TransferRecordEntity>>

    @Query("SELECT * FROM transfer_history WHERE direction = :direction ORDER BY timestamp DESC")
    fun getTransfersByDirection(direction: String): Flow<List<TransferRecordEntity>>

    @Query("SELECT * FROM transfer_history WHERE mode = :mode ORDER BY timestamp DESC")
    fun getTransfersByMode(mode: String): Flow<List<TransferRecordEntity>>

    @Query("SELECT * FROM transfer_history WHERE state = :state ORDER BY timestamp DESC")
    fun getTransfersByState(state: String): Flow<List<TransferRecordEntity>>

    @Query("SELECT * FROM transfer_history WHERE transferId = :transferId LIMIT 1")
    suspend fun getTransferById(transferId: String): TransferRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransfer(record: TransferRecordEntity): Long

    @Update
    suspend fun updateTransfer(record: TransferRecordEntity)

    @Query("DELETE FROM transfer_history WHERE id = :id")
    suspend fun deleteTransferById(id: Long)

    @Query("DELETE FROM transfer_history")
    suspend fun clearAllHistory()
}
