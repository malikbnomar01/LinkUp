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

    fun getOutputDirectory(context: Context, subfolder: String = "Documents"): File {
        val root = StorageScannerEngine(context).getPrimaryStorageRoot()
        val target = File(File(root, subfolder), "LinkUp")
        if (!target.exists()) {
            target.mkdirs()
        }
        return if (target.exists() && target.canWrite()) {
            target
        } else {
            File(context.filesDir, "LinkUp/$subfolder").apply { if (!exists()) mkdirs() }
        }
    }

    fun resolveUniqueFile(directory: File, desiredName: String, fallbackExt: String = ""): File {
        if (!directory.exists()) directory.mkdirs()
        val sanitized = desiredName.trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .ifBlank { "LinkUp_Output_${System.currentTimeMillis()}" }
        val finalName = if (fallbackExt.isNotBlank() && !sanitized.contains('.')) {
            "$sanitized.${fallbackExt.trimStart('.')}"
        } else {
            sanitized
        }
        var candidate = File(directory, finalName)
        if (!candidate.exists()) return candidate

        val dotIdx = finalName.lastIndexOf('.')
        val base = if (dotIdx > 0) finalName.substring(0, dotIdx) else finalName
        val ext = if (dotIdx > 0) finalName.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(directory, "${base}_$counter$ext")
            counter++
        }
        return candidate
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
        return getOutputDirectory(context, Environment.DIRECTORY_DOWNLOADS)
    }
}
