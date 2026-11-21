package com.example.data.local

import com.example.data.model.SecureVaultItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

data class VaultImportOutcome(
    val success: Boolean,
    val itemId: Long,
    val fileName: String,
    val isMoved: Boolean, // true if original was successfully removed
    val message: String
)

/**
 * Repository abstracting encrypted Room database operations for sensitive files and notes.
 * Enforces AES-256-GCM encryption, integrity verification on import, and safe file export.
 */
class SecureVaultRepository(private val secureVaultDao: SecureVaultDao) {

    val allSecuredItems: Flow<List<SecureVaultItem>> = secureVaultDao.getAllSecuredItems()
    val securedNotes: Flow<List<SecureVaultItem>> = secureVaultDao.getSecuredItemsByType("NOTE")
    val securedFiles: Flow<List<SecureVaultItem>> = secureVaultDao.getSecuredItemsByType("FILE")
    val count: Flow<Int> = secureVaultDao.getSecuredItemsCount()
    val totalSize: Flow<Long?> = secureVaultDao.getTotalVaultSizeBytes()

    fun getItemsByCategory(category: String): Flow<List<SecureVaultItem>> =
        secureVaultDao.getSecuredItemsByCategory(category)

    fun getItemsByFolder(folder: String): Flow<List<SecureVaultItem>> =
        secureVaultDao.getSecuredItemsByFolder(folder)

    fun searchItems(query: String): Flow<List<SecureVaultItem>> =
        secureVaultDao.searchSecuredItems(query)

    suspend fun saveSecuredNote(
        title: String,
        content: String,
        folderName: String = "Personal",
        category: String = "Notes"
    ): Long = withContext(Dispatchers.IO) {
        val enc = SecurityEncryptionHelper.encrypt(content)
        val item = SecureVaultItem(
            title = title,
            encryptedPayload = enc.cipherTextBase64,
            iv = enc.ivBase64,
            itemType = "NOTE",
            category = category,
            folderName = folderName,
            sizeBytes = content.toByteArray(Charsets.UTF_8).size.toLong(),
            isEncryptedVerified = true
        )
        secureVaultDao.insertSecuredItem(item)
    }

    /**
     * Imports a file into the encrypted Vault with AES-256-GCM, verifies decryption integrity,
     * and handles Move vs Copy behavior reporting actual result.
     */
    suspend fun importFileToVault(
        file: File,
        folderName: String = "Personal",
        moveFile: Boolean = false
    ): VaultImportOutcome = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.canRead()) {
            return@withContext VaultImportOutcome(
                success = false,
                itemId = -1L,
                fileName = file.name,
                isMoved = false,
                message = "File does not exist or cannot be read"
            )
        }

        try {
            val bytes = file.readBytes()
            val enc = SecurityEncryptionHelper.encryptBytes(bytes)

            // Step 3: Integrity verification — test decrypt the stored payload before confirming
            val testDecrypted = SecurityEncryptionHelper.decryptBytes(enc.cipherTextBase64, enc.ivBase64)
            if (testDecrypted == null || testDecrypted.size != bytes.size) {
                return@withContext VaultImportOutcome(
                    success = false,
                    itemId = -1L,
                    fileName = file.name,
                    isMoved = false,
                    message = "Integrity check failed: Encrypted copy failed verification"
                )
            }

            val ext = file.extension.lowercase()
            val (itemType, category) = resolveFileTypeAndCategory(ext)

            val item = SecureVaultItem(
                title = file.name,
                encryptedPayload = enc.cipherTextBase64,
                iv = enc.ivBase64,
                itemType = itemType,
                originalFileName = file.name,
                fileExtension = ext,
                sizeBytes = file.length(),
                category = category,
                folderName = folderName,
                isEncryptedVerified = true
            )

            val id = secureVaultDao.insertSecuredItem(item)
            if (id <= 0) {
                return@withContext VaultImportOutcome(
                    success = false,
                    itemId = -1L,
                    fileName = file.name,
                    isMoved = false,
                    message = "Failed to store encrypted record in database"
                )
            }

            var isOriginalDeleted = false
            if (moveFile) {
                // Attempt deletion of original file
                isOriginalDeleted = try {
                    file.delete()
                } catch (e: Exception) {
                    false
                }
            }

            val resultMsg = when {
                moveFile && isOriginalDeleted -> "Moved to Vault (Original removed from storage)"
                moveFile && !isOriginalDeleted -> "Copied to Vault (Original kept — deletion restricted by Android permissions)"
                else -> "Copied to Vault safely"
            }

            VaultImportOutcome(
                success = true,
                itemId = id,
                fileName = file.name,
                isMoved = isOriginalDeleted,
                message = resultMsg
            )
        } catch (e: Exception) {
            VaultImportOutcome(
                success = false,
                itemId = -1L,
                fileName = file.name,
                isMoved = false,
                message = "Import error: ${e.localizedMessage ?: "Unknown error"}"
            )
        }
    }

    suspend fun saveSecuredFile(
        file: File,
        category: String = "VAULT_FILE",
        deleteOriginal: Boolean = false
    ): Long = withContext(Dispatchers.IO) {
        val outcome = importFileToVault(file, "Personal", deleteOriginal)
        outcome.itemId
    }

    suspend fun decryptNote(item: SecureVaultItem): String = withContext(Dispatchers.Default) {
        SecurityEncryptionHelper.decrypt(item.encryptedPayload, item.iv)
    }

    suspend fun decryptFileBytes(item: SecureVaultItem): ByteArray? = withContext(Dispatchers.Default) {
        SecurityEncryptionHelper.decryptBytes(item.encryptedPayload, item.iv)
    }

    suspend fun restoreFileFromVault(
        item: SecureVaultItem,
        destinationDir: File
    ): Boolean = withContext(Dispatchers.IO) {
        val decrypted = decryptFileBytes(item) ?: return@withContext false
        val destFile = File(destinationDir, item.originalFileName ?: item.title)
        try {
            destFile.writeBytes(decrypted)
            true
        } catch (e: Exception) {
            false
        }
    }

    suspend fun exportAndRemoveFromVault(
        item: SecureVaultItem,
        destinationDir: File
    ): Boolean = withContext(Dispatchers.IO) {
        val success = restoreFileFromVault(item, destinationDir)
        if (success) {
            secureVaultDao.deleteSecuredItem(item)
        }
        success
    }

    suspend fun moveToFolder(item: SecureVaultItem, newFolder: String) = withContext(Dispatchers.IO) {
        secureVaultDao.updateSecuredItem(item.copy(folderName = newFolder))
    }

    suspend fun renameItem(item: SecureVaultItem, newTitle: String) = withContext(Dispatchers.IO) {
        secureVaultDao.updateSecuredItem(item.copy(title = newTitle))
    }

    suspend fun deleteSecuredItem(item: SecureVaultItem) = withContext(Dispatchers.IO) {
        secureVaultDao.deleteSecuredItem(item)
    }

    suspend fun deleteSecuredItemById(id: Long) = withContext(Dispatchers.IO) {
        secureVaultDao.deleteSecuredItemById(id)
    }

    private fun resolveFileTypeAndCategory(extension: String): Pair<String, String> {
        return when (extension) {
            "jpg", "jpeg", "png", "webp", "gif", "bmp", "svg" -> Pair("IMAGE", "Photos")
            "mp4", "mkv", "avi", "mov", "3gp", "webm" -> Pair("VIDEO", "Videos")
            "pdf", "doc", "docx", "txt", "xlsx", "xls", "ppt", "pptx", "csv" -> Pair("DOCUMENT", "Documents")
            "mp3", "wav", "m4a", "flac", "aac", "ogg", "opus" -> Pair("AUDIO", "Audio")
            else -> Pair("FILE", "Other Files")
        }
    }
}
