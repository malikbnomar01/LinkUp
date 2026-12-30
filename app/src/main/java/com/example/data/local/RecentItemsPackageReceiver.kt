package com.example.data.local

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Listens for newly installed applications (ignoring updates/replacements) and device boot
 * to keep Recent Items tracking accurate across restarts and reboots.
 */
class RecentItemsPackageReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        when (action) {
            Intent.ACTION_PACKAGE_ADDED -> {
                val isReplacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                if (isReplacing) return
                val pkgName = intent.data?.schemeSpecificPart ?: return
                val pending = goAsync()
                val appCtx = context.applicationContext
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        RecentItemsTracker.getInstance(appCtx).onPackageInstalled(pkgName)
                    } finally {
                        pending.finish()
                    }
                }
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                RecentItemsWorker.schedulePeriodicSync(context.applicationContext)
                RecentItemsWorker.enqueueImmediateSync(context.applicationContext)
            }
        }
    }
}
