package com.example.data.processing

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.example.data.local.StorageScannerEngine
import java.io.File

sealed class ToolResult<out T> {
    data class Success<T>(
        val data: T,
        val message: String,
        val outputFile: File? = null
    ) : ToolResult<T>()

    data class Error(
        val message: String,
        val cause: Throwable? = null
    ) : ToolResult<Nothing>()
}

object StorageOutputHelper {

    fun getOutputDirectory(context: Context, subfolder: String = "Created"): File {
        return com.example.data.local.LinkupStorageManager.getSubfolder(context, subfolder)
    }

    fun getOperationDirectory(
        context: Context,
        category: com.example.data.local.LinkupFolderCategory
    ): File {
        return com.example.data.local.LinkupStorageManager.getSubfolder(context, category)
    }

    fun resolveUniqueFile(directory: File, desiredName: String, fallbackExt: String = ""): File {
        return com.example.data.local.LinkupStorageManager.resolveUniqueFile(directory, desiredName, fallbackExt)
    }

    fun hasSufficientSpace(targetDir: File, requiredBytes: Long): Boolean {
        return try {
            if (!targetDir.exists()) targetDir.mkdirs()
            val usable = try {
                StatFs(targetDir.absolutePath).availableBytes
            } catch (_: Exception) {
                targetDir.usableSpace
            }
            usable <= 0L || usable >= requiredBytes + (1024L * 1024L)
        } catch (_: Exception) {
            true
        }
    }

    fun getDefaultDownloadsDir(context: Context): File {
        return com.example.data.local.LinkupStorageManager.getSubfolder(
            context,
            com.example.data.local.LinkupFolderCategory.DOWNLOADED
        )
    }
}
