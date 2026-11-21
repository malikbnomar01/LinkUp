package com.example.data.local

import kotlinx.coroutines.flow.Flow

class TransferHistoryRepository(private val dao: TransferRecordDao) {

    val allTransfers: Flow<List<TransferRecordEntity>> = dao.getAllTransfers()

    fun getRecentTransfers(limit: Int = 5): Flow<List<TransferRecordEntity>> {
        return dao.getRecentTransfers(limit)
    }

    fun getTransfersByDirection(direction: String): Flow<List<TransferRecordEntity>> {
        return dao.getTransfersByDirection(direction)
    }

    fun getTransfersByMode(mode: String): Flow<List<TransferRecordEntity>> {
        return dao.getTransfersByMode(mode)
    }

    fun getTransfersByState(state: String): Flow<List<TransferRecordEntity>> {
        return dao.getTransfersByState(state)
    }

    suspend fun getTransferById(transferId: String): TransferRecordEntity? {
        return dao.getTransferById(transferId)
    }

    suspend fun recordTransfer(record: TransferRecordEntity): Long {
        return dao.insertTransfer(record)
    }

    suspend fun updateTransfer(record: TransferRecordEntity) {
        dao.updateTransfer(record)
    }

    suspend fun deleteTransfer(id: Long) {
        dao.deleteTransferById(id)
    }

    suspend fun clearHistory() {
        dao.clearAllHistory()
    }
}
