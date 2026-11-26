package com.example.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LinkUpHomeWidgetWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val appContext = applicationContext
        val ids = LinkUpHomeWidgetUpdater.getActiveWidgetIds(appContext)
        if (ids.isEmpty()) {
            LinkUpWidgetScreenMonitor.stopAll(appContext)
            return Result.success()
        }

        withContext(Dispatchers.Main) {
            LinkUpHomeWidgetUpdater.updateWidgets(
                context = appContext,
                appWidgetIds = ids,
                forceFullUpdate = true
            )
            LinkUpWidgetScreenMonitor.ensureMonitoring(appContext)
        }
        return Result.success()
    }
}
