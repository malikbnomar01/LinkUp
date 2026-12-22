package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "remote_share_sessions")
data class RemoteShareSessionEntity(
    @PrimaryKey val invitationId: String,
    val transferId: String,
    val shareUrl: String,
    val accessCode: String,
    val senderLabel: String,
    val recipientLabel: String,
    val fileNamesSummary: String,
    val fileManifestJson: String,
    val totalBytes: Long,
    val fileCount: Int,
    val createdAtMillis: Long,
    val expiresAtMillis: Long,
    val maxDownloads: Int,
    val downloadCount: Int = 0,
    val status: String = STATUS_ACTIVE,
    val passcodeHash: String? = null,
    val direction: String = DIRECTION_SEND,
    val remoteSessionId: String = "",
    val shareToken: String = "",
    val uploadToken: String = "",
    val serverBaseUrl: String = "",
    val uploadStatus: String = UPLOAD_STATUS_COMPLETED
) {
    val isExpiredNow: Boolean
        get() = expiresAtMillis > 0L && System.currentTimeMillis() > expiresAtMillis

    val remainingMillis: Long
        get() = if (expiresAtMillis > 0L) (expiresAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) else 0L

    val effectiveStatus: String
        get() = when {
            status == STATUS_REVOKED -> STATUS_REVOKED
            isExpiredNow -> STATUS_EXPIRED
            maxDownloads > 0 && downloadCount >= maxDownloads -> STATUS_COMPLETED
            else -> status
        }

    companion object {
        const val STATUS_ACTIVE = "ACTIVE"
        const val STATUS_REVOKED = "REVOKED"
        const val STATUS_EXPIRED = "EXPIRED"
        const val STATUS_COMPLETED = "COMPLETED"

        const val UPLOAD_STATUS_UPLOADING = "UPLOADING"
        const val UPLOAD_STATUS_COMPLETED = "COMPLETED"
        const val UPLOAD_STATUS_FAILED = "FAILED"
        const val UPLOAD_STATUS_CANCELLED = "CANCELLED"

        const val DIRECTION_SEND = "SEND"
        const val DIRECTION_RECEIVE = "RECEIVE"
    }
}

@Dao
interface RemoteShareSessionDao {

    @Query("SELECT * FROM remote_share_sessions ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<RemoteShareSessionEntity>>

    @Query("SELECT * FROM remote_share_sessions ORDER BY createdAtMillis DESC")
    suspend fun getAllSnapshot(): List<RemoteShareSessionEntity>

    @Query("SELECT * FROM remote_share_sessions WHERE invitationId = :invitationId LIMIT 1")
    suspend fun getById(invitationId: String): RemoteShareSessionEntity?

    @Query("SELECT * FROM remote_share_sessions WHERE UPPER(accessCode) = UPPER(:accessCode) LIMIT 1")
    suspend fun getByAccessCode(accessCode: String): RemoteShareSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: RemoteShareSessionEntity)

    @Query("UPDATE remote_share_sessions SET status = :status WHERE invitationId = :invitationId")
    suspend fun updateStatus(invitationId: String, status: String)

    @Query("UPDATE remote_share_sessions SET downloadCount = downloadCount + 1 WHERE invitationId = :invitationId")
    suspend fun incrementDownloadCount(invitationId: String)

    @Query("DELETE FROM remote_share_sessions WHERE invitationId = :invitationId")
    suspend fun deleteById(invitationId: String)
}
