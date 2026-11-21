package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room Entity representing an AES-256-GCM encrypted item in the secure vault.
 * Supports sensitive photos, videos, documents, audio files, and confidential records.
 */
@Entity(tableName = "secured_vault_items")
data class SecureVaultItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val encryptedPayload: String, // Base64 AES-256-GCM encrypted data
    val iv: String,               // Base64 12-byte initialization vector
    val itemType: String,         // "IMAGE", "VIDEO", "DOCUMENT", "AUDIO", "NOTE", "FILE"
    val originalFileName: String? = null,
    val fileExtension: String? = null,
    val sizeBytes: Long = 0L,
    val category: String = "All", // "Photos", "Videos", "Documents", "Audio", "Other Files", "Notes"
    val folderName: String = "Personal", // "Personal", "Study", "Important Documents", or custom folders
    val timestamp: Long = System.currentTimeMillis(),
    val isBiometricRequired: Boolean = true,
    val isEncryptedVerified: Boolean = true
) {
    val formattedSize: String
        get() {
            if (sizeBytes <= 0) return "${encryptedPayload.length * 3 / 4} B"
            val kb = sizeBytes / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format("%.2f GB", gb)
                mb >= 1.0 -> String.format("%.1f MB", mb)
                kb >= 1.0 -> String.format("%.1f KB", kb)
                else -> "$sizeBytes B"
            }
        }
}
