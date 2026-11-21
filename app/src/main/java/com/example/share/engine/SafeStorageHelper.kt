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
            val stat = StatFs(directory.path)
            val available = stat.availableBlocksLong * stat.blockSizeLong
            available > (requiredBytes + 5 * 1024 * 1024) // Buffer of at least 5MB
        } catch (e: Exception) {
            true // Fallback if stat fails
        }
    }

    /**
     * Resolves a destination directory in user-accessible storage.
     * Uses `Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)/LinkUpShare`
     * or fallback to app-specific external files.
     */
    fun getReceivedFilesDirectory(context: Context): File {
        val baseDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val linkUpDir = File(baseDownloads, "LinkUpShare")
        if (!linkUpDir.exists()) {
            val created = linkUpDir.mkdirs()
            if (!created && !linkUpDir.exists()) {
                val appDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "LinkUpShare")
                if (!appDir.exists()) appDir.mkdirs()
                return appDir
            }
        }
        return linkUpDir
    }

    /**
     * Generates a safe destination file preventing overwrite collisions.
     */
    fun createSafeDestinationFile(targetDir: File, rawFileName: String): File {
        val cleanName = sanitizeFileName(rawFileName)
        val nameWithoutExt = cleanName.substringBeforeLast('.', cleanName)
        val ext = if (cleanName.contains('.')) "." + cleanName.substringAfterLast('.') else ""

        var candidate = File(targetDir, cleanName)
        var counter = 1
        while (candidate.exists()) {
            candidate = File(targetDir, "$nameWithoutExt ($counter)$ext")
            counter++
        }
        return candidate
    }
}
