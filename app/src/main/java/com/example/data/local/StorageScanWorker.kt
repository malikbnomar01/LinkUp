package com.example.data.local

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.util.StoragePermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class StorageScanWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            if (!StoragePermissionHelper.hasStoragePermission(applicationContext)) {
                return@withContext Result.success(
                    workDataOf(
                        KEY_FILES_COUNT to 0,
                        KEY_FOLDERS_COUNT to 0,
                        KEY_PERMISSION_GRANTED to false
                    )
                )
            }

            val database = AppDatabase.getDatabase(applicationContext)
            val repository = FileManagerRepository(applicationContext, database.indexedFileDao())
            val result = repository.scanAndIndexAll()

            Result.success(
                workDataOf(
                    KEY_FILES_COUNT to result.dashboardStats.totalFilesCount,
                    KEY_FOLDERS_COUNT to result.dashboardStats.totalFoldersCount,
                    KEY_PERMISSION_GRANTED to true
                )
            )
        } catch (e: SecurityException) {
            Result.success(workDataOf(KEY_PERMISSION_GRANTED to false))
        } catch (e: Exception) {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val UNIQUE_IMMEDIATE_SCAN = "linkup_immediate_storage_scan"
        const val UNIQUE_PERIODIC_SCAN = "linkup_periodic_storage_scan"
        const val KEY_FILES_COUNT = "files_count"
        const val KEY_FOLDERS_COUNT = "folders_count"
        const val KEY_PERMISSION_GRANTED = "permission_granted"

        fun enqueueImmediateScan(context: Context) {
            try {
                val request = OneTimeWorkRequestBuilder<StorageScanWorker>().build()
                WorkManager.getInstance(context).enqueueUniqueWork(
                    UNIQUE_IMMEDIATE_SCAN,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            } catch (_: Exception) {
                // WorkManager may not be initialized in custom test contexts
            }
        }

        fun schedulePeriodicScan(context: Context) {
            try {
                val request = PeriodicWorkRequestBuilder<StorageScanWorker>(6, TimeUnit.HOURS).build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_PERIODIC_SCAN,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            } catch (_: Exception) {
                // Ignored cleanly
            }
        }

        fun cancelPeriodicScan(context: Context) {
            try {
                WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_PERIODIC_SCAN)
            } catch (_: Exception) {
                // Ignored cleanly
            }
        }
    }
}
