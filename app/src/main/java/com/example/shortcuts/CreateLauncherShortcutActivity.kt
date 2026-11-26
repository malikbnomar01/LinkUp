package com.example.shortcuts

import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.core.content.pm.ShortcutManagerCompat

/**
 * Handles android.intent.action.CREATE_SHORTCUT requests from the Android Home screen
 * Widgets/Shortcuts picker for each of the 7 launcher shortcut <activity-alias> entries.
 */
class CreateLauncherShortcutActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val routeFromMetadata = try {
            val info = packageManager.getActivityInfo(componentName, PackageManager.GET_META_DATA)
            info.metaData?.getString(META_SHORTCUT_ROUTE_ID)?.trim()
        } catch (_: Throwable) {
            null
        }

        val spec = LinkUpShortcutManager.findShortcutForComponent(
            className = componentName.className,
            metadataRouteId = routeFromMetadata
        )

        if (spec != null) {
            val shortcutInfo = LinkUpShortcutManager.buildShortcutInfo(this, spec)
            val resultIntent = ShortcutManagerCompat.createShortcutResultIntent(this, shortcutInfo)
            setResult(RESULT_OK, resultIntent)
        } else {
            setResult(RESULT_CANCELED)
        }
        finish()
    }

    companion object {
        const val META_SHORTCUT_ROUTE_ID = "com.example.shortcut.ROUTE_ID"
    }
}
