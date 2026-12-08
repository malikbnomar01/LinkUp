package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Entity(
    tableName = "transfer_history",
    indices = [
        Index(value = ["timestamp"])
    ]
)
data class TransferRecordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val transferId: String,
    val direction: String,        // "SEND" or "RECEIVE"
    val mode: String,             // "NEARBY_WIFI", "NEARBY_P2P", "REMOTE_SECURE"
    val peerName: String,
    val peerAddress: String = "",
    val fileCount: Int,
    val totalBytes: Long,
    val bytesTransferred: Long,
    val fileNamesSummary: String, // Comma separated or first file name + count
    val state: String,            // "COMPLETED", "PARTIALLY_COMPLETED", "FAILED", "CANCELLED", "REJECTED"
    val failureReason: String? = null,
    val verifiedChecksum: Boolean = true,
    val timestamp: Long = System.currentTimeMillis(),
    val durationMs: Long = 0L
) {
    val formattedDate: String
        get() {
            val sdf = SimpleDateFormat("MMM dd, yyyy • HH:mm", Locale.getDefault())
            return sdf.format(Date(timestamp))
        }

    val formattedSize: String
        get() {
            if (totalBytes <= 0) return "0 B"
            val kb = totalBytes / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format("%.2f GB", gb)
                mb >= 1.0 -> String.format("%.1f MB", mb)
                kb >= 1.0 -> String.format("%.1f KB", kb)
                else -> "$totalBytes B"
            }
        }
}
