package com.example.data.cloud

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase
import com.example.data.local.FileManagerRepository
import java.io.File

/**
 * Background WorkManager worker for large cloud uploads & downloads with real byte progress
 * and cancellation support.
 */
class CloudTransferWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = CloudStorageLocator.getRepository(applicationContext)
        val directionName = inputData.getString(KEY_DIRECTION) ?: return Result.failure()
        val accountId = inputData.getString(KEY_ACCOUNT_ID) ?: return Result.failure()
        val fileName = inputData.getString(KEY_FILE_NAME) ?: "cloud_file"

        return when (directionName) {
            CloudTransferDirection.DOWNLOAD.name -> {
                val remoteId = inputData.getString(KEY_REMOTE_ID) ?: return Result.failure()
                val remotePath = inputData.getString(KEY_REMOTE_PATH) ?: remoteId
                val providerId = inputData.getString(KEY_PROVIDER_ID) ?: return Result.failure()
                val provider = CloudProvider.fromId(providerId) ?: return Result.failure()
                val sizeBytes = inputData.getLong(KEY_TOTAL_BYTES, 0L)
                val mimeType = inputData.getString(KEY_MIME_TYPE) ?: "application/octet-stream"
                val destDirPath = inputData.getString(KEY_DEST_DIR)
                    ?: repo.getDefaultCloudDownloadDir().absolutePath

                val item = CloudFileItem(
                    id = remoteId,
                    accountId = accountId,
                    provider = provider,
                    name = fileName,
                    remotePath = remotePath,
                    parentId = "",
                    isDirectory = false,
                    sizeBytes = sizeBytes,
                    modifiedTimeMs = System.currentTimeMillis(),
                    mimeType = mimeType
                )

                var lastReportMs = 0L
                val result = repo.downloadCloudFile(
                    accountId = accountId,
                    item = item,
                    destinationDir = File(destDirPath),
                    isCancelled = { isStopped },
                    onProgress = { bytesRead, total ->
                        val now = System.currentTimeMillis()
                        if (now - lastReportMs >= 150L || bytesRead == total) {
                            lastReportMs = now
                            setProgressAsync(
                                Data.Builder()
                                    .putLong(KEY_BYTES_TRANSFERRED, bytesRead)
                                    .putLong(KEY_TOTAL_BYTES, total)
                                    .build()
                            )
                        }
                    }
                )

                when (result) {
                    is CloudOperationResult.Success -> {
                        val db = AppDatabase.getDatabase(applicationContext)
                        val fileRepo = FileManagerRepository(applicationContext, db.indexedFileDao())
                        repo.indexDownloadedLocalFile(result.data, db.indexedFileDao(), fileRepo)
                        Result.success(
                            Data.Builder()
                                .putString(KEY_RESULT_LOCAL_PATH, result.data.absolutePath)
                                .putString(KEY_FILE_NAME, result.data.name)
                                .build()
                        )
                    }
                    is CloudOperationResult.Offline -> Result.failure(errorData(result.message))
                    is CloudOperationResult.SessionExpired -> Result.failure(errorData(result.message))
                    is CloudOperationResult.AccessRevoked -> Result.failure(errorData(result.message))
                    is CloudOperationResult.Error -> Result.failure(errorData(result.message))
                }
            }

            CloudTransferDirection.UPLOAD.name -> {
                val targetFolderId = inputData.getString(KEY_TARGET_FOLDER_ID) ?: ""
                val localPath = inputData.getString(KEY_LOCAL_PATH)
                val uriString = inputData.getString(KEY_CONTENT_URI)
                val totalBytes = inputData.getLong(KEY_TOTAL_BYTES, 0L)
                val mimeType = inputData.getString(KEY_MIME_TYPE) ?: "application/octet-stream"

                var lastReportMs = 0L
                val onProg: (Long, Long) -> Unit = { written, total ->
                    val now = System.currentTimeMillis()
                    if (now - lastReportMs >= 150L || written == total) {
                        lastReportMs = now
                        setProgressAsync(
                            Data.Builder()
                                .putLong(KEY_BYTES_TRANSFERRED, written)
                                .putLong(KEY_TOTAL_BYTES, if (total > 0) total else totalBytes)
                                .build()
                        )
                    }
                }

                val result = when {
                    !uriString.isNullOrBlank() -> repo.uploadContentUri(
                        accountId = accountId,
                        targetFolderIdOrPath = targetFolderId,
                        sourceUri = Uri.parse(uriString),
                        isCancelled = { isStopped },
                        onProgress = onProg
                    )
                    !localPath.isNullOrBlank() -> repo.uploadLocalFile(
                        accountId = accountId,
                        targetFolderIdOrPath = targetFolderId,
                        localFile = File(localPath),
                        mimeType = mimeType,
                        isCancelled = { isStopped },
                        onProgress = onProg
                    )
                    else -> CloudOperationResult.Error("No source file provided for upload.")
                }

                when (result) {
                    is CloudOperationResult.Success -> Result.success(
                        Data.Builder()
                            .putString(KEY_FILE_NAME, result.data.name)
                            .build()
                    )
                    is CloudOperationResult.Offline -> Result.failure(errorData(result.message))
                    is CloudOperationResult.SessionExpired -> Result.failure(errorData(result.message))
                    is CloudOperationResult.AccessRevoked -> Result.failure(errorData(result.message))
                    is CloudOperationResult.Error -> Result.failure(errorData(result.message))
                }
            }

            else -> Result.failure()
        }
    }

    private fun errorData(message: String): Data = Data.Builder()
        .putString(KEY_ERROR_MESSAGE, message)
        .build()

    companion object {
        const val KEY_DIRECTION = "direction"
        const val KEY_ACCOUNT_ID = "account_id"
        const val KEY_PROVIDER_ID = "provider_id"
        const val KEY_FILE_NAME = "file_name"
        const val KEY_REMOTE_ID = "remote_id"
        const val KEY_REMOTE_PATH = "remote_path"
        const val KEY_MIME_TYPE = "mime_type"
        const val KEY_DEST_DIR = "dest_dir"
        const val KEY_TARGET_FOLDER_ID = "target_folder_id"
        const val KEY_LOCAL_PATH = "local_path"
        const val KEY_CONTENT_URI = "content_uri"
        const val KEY_TOTAL_BYTES = "total_bytes"
        const val KEY_BYTES_TRANSFERRED = "bytes_transferred"
        const val KEY_RESULT_LOCAL_PATH = "result_local_path"
        const val KEY_ERROR_MESSAGE = "error_message"
    }
}
