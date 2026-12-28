package com.example.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Triggered by Android immediately after Linkup is upgraded to a new version.
 * Posts the localized "Linkup has been updated!" notification once per version.
 */
class AppUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        runCatching {
            UpdateNotificationManager.evaluateAndNotifyIfUpdated(
                context = context.applicationContext,
                source = UpdateNotificationManager.TriggerSource.PACKAGE_REPLACED
            )
        }
    }
}
