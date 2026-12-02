package com.example.share.engine

import android.content.Context
import android.os.Environment
import android.os.StatFs
import java.io.File
import java.io.IOException

object SafeStorageHelper {

    /**
     * Sanitizes an incoming filename against directory traversal, control characters, and OS-reserved characters.
     */
    fun sanitizeFileName(rawName: String): String {
        var clean = rawName.trim()
        // Strip path traversal attempts
        clean = clean.replace("\\", "/")
        clean = clean.substringAfterLast("/")
        clean = clean.replace("..", "")
        // Remove illegal characters
        clean = clean.replace(Regex("[\\\\/:*?\"<>|\u0000-\u001F]"), "_")
        if (clean.isBlank()) {
            clean = "received_file_${System.currentTimeMillis()}"
        }
        return clean
    }

    /**
     * Checks if target storage has enough free space for the declared byte size.
     */
    fun hasAvailableSpace(directory: File, requiredBytes: Long): Boolean {
        return try {
            val probeDir = if (directory.exists()) directory else (directory.parentFile ?: directory)
            val stat = StatFs(probeDir.path)
            if (stat.blockCountLong <= 0L || stat.totalBytes <= 0L) {
                val usable = probeDir.usableSpace
                if (usable > 0L) usable > (requiredBytes + 5 * 1024 * 1024) else true
            } else {
                val available = stat.availableBlocksLong * stat.blockSizeLong
                available > (requiredBytes + 5 * 1024 * 1024) // Buffer of at least 5MB
            }
        } catch (e: Exception) {
            true // Fallback if stat fails
        }
    }

    /**
     * Resolves the Linkup root directory for received files in real device storage.
     */
    fun getReceivedFilesDirectory(context: Context): File {
        return com.example.data.local.LinkupStorageManager.getLinkupRootDirectory(context)
    }

    /**
     * Resolves the type-appropriate Linkup subfolder (Documents, Images, Videos, Music, Archives, Downloads, Other)
     * for an incoming shared file.
     */
    fun getReceivedDirectoryForFile(context: Context, fileName: String, mimeType: String? = null): File {
        return com.example.data.local.LinkupStorageManager.getDestinationDirectoryForFile(
            context = context,
            fileName = fileName,
            mimeType = mimeType,
            isDownload = false
        )
    }

    /**
     * Generates a safe destination file preventing overwrite collisions.
     */
    fun createSafeDestinationFile(targetDir: File, rawFileName: String): File {
        val cleanName = sanitizeFileName(rawFileName)
        return com.example.data.local.LinkupStorageManager.resolveUniqueFile(targetDir, cleanName)
    }
}
