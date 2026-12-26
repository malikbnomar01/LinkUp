package com.example.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import com.example.data.music.MusicPlaybackHolder
import com.example.music.MusicPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MusicWidgetProvider : AppWidgetProvider() {

    private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val appContext = context.applicationContext ?: context
        val controller = runCatching { MusicPlaybackHolder.getController(appContext) }.getOrNull() ?: return
        runCatching {
            MusicWidgetUpdater.updateAppWidgets(appContext, appWidgetManager, appWidgetIds, controller.state.value)
        }

        if (controller.state.value.allTracks.isEmpty()) {
            val pendingResult = runCatching { goAsync() }.getOrNull()
            receiverScope.launch {
                try {
                    controller.ensureLibraryLoadedFromStorage()
                    runCatching {
                        MusicWidgetUpdater.updateAppWidgets(
                            appContext,
                            appWidgetManager,
                            appWidgetIds,
                            controller.state.value
                        )
                    }
                } catch (_: Throwable) {
                    // Prevent uncaught exceptions from crashing the widget process
                } finally {
                    runCatching { pendingResult?.finish() }
                }
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val appContext = context.applicationContext ?: context
        runCatching {
            val controller = MusicPlaybackHolder.getController(appContext)
            MusicWidgetUpdater.updateAppWidgets(appContext, appWidgetManager, intArrayOf(appWidgetId), controller.state.value)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext ?: context
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == ACTION_QUICKBOOT_POWERON ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_CONFIGURATION_CHANGED
        ) {
            runCatching {
                val controller = MusicPlaybackHolder.getController(appContext)
                MusicWidgetUpdater.updateAllWidgets(appContext, controller.state.value)
            }
            runCatching { super.onReceive(context, intent) }
            return
        }
        if (action == MusicWidgetUpdater.ACTION_PLAY_PAUSE ||
            action == MusicWidgetUpdater.ACTION_NEXT ||
            action == MusicWidgetUpdater.ACTION_PREVIOUS
        ) {
            val pendingResult = runCatching { goAsync() }.getOrNull()
            receiverScope.launch {
                try {
                    val controller = MusicPlaybackHolder.getController(appContext)
                    if (controller.state.value.allTracks.isEmpty()) {
                        controller.ensureLibraryLoadedFromStorage()
                    }
                    when (action) {
                        MusicWidgetUpdater.ACTION_PLAY_PAUSE -> controller.togglePlayPause()
                        MusicWidgetUpdater.ACTION_NEXT -> controller.skipNext()
                        MusicWidgetUpdater.ACTION_PREVIOUS -> controller.skipPrevious()
                    }
                    val updatedState = controller.state.value
                    runCatching { MusicWidgetUpdater.updateAllWidgets(appContext, updatedState) }
                    runCatching {
                        if (updatedState.currentTrack != null && (updatedState.isPlaying || updatedState.isMiniPlayerVisible)) {
                            MusicPlaybackService.startOrUpdate(appContext)
                        } else {
                            MusicPlaybackService.stop(appContext)
                        }
                    }
                } catch (_: Throwable) {
                    // Prevent uncaught exceptions from crashing the widget process
                } finally {
                    runCatching { pendingResult?.finish() }
                }
            }
            return
        }
        runCatching { super.onReceive(context, intent) }
    }

    companion object {
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    }
}
