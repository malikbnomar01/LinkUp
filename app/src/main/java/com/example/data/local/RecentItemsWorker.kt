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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Lightweight background WorkManager worker that runs strictly incremental Recent Items checks.
 * Never performs full-device scans in the background.
 */
class RecentItemsWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val tracker = RecentItemsTracker.getInstance(applicationContext)
            tracker.ensureBaselineEstablished()
            val added = tracker.runIncrementalSync(force = true)
            Result.success(workDataOf(KEY_ADDED_COUNT to added))
        } catch (_: SecurityException) {
            Result.success(workDataOf(KEY_ADDED_COUNT to 0))
        } catch (_: Exception) {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val UNIQUE_IMMEDIATE_SYNC = "linkup_recent_items_immediate_sync"
        const val UNIQUE_PERIODIC_SYNC = "linkup_recent_items_periodic_sync"
        const val KEY_ADDED_COUNT = "added_count"

        fun enqueueImmediateSync(context: Context) {
            try {
                val request = OneTimeWorkRequestBuilder<RecentItemsWorker>().build()
                WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    UNIQUE_IMMEDIATE_SYNC,
                    ExistingWorkPolicy.KEEP,
                    request
                )
            } catch (_: Exception) {
                // WorkManager may not be initialized in Robolectric tests
            }
        }

        fun schedulePeriodicSync(context: Context) {
            try {
                val request = PeriodicWorkRequestBuilder<RecentItemsWorker>(15, TimeUnit.MINUTES).build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    UNIQUE_PERIODIC_SYNC,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            } catch (_: Exception) {
                // Ignored in tests without WorkManager initialization
            }
        }
    }
}
