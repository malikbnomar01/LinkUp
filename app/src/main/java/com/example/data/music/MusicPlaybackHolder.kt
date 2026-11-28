package com.example.data.music

import android.content.Context
import com.example.widget.MusicWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

object MusicPlaybackHolder {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var controller: MusicPlayerController? = null
    @Volatile
    private var controllerAppContext: Context? = null
    private var syncJob: Job? = null

    fun getController(context: Context): MusicPlayerController {
        val appContext = context.applicationContext
        val existing = controller
        if (existing != null && controllerAppContext === appContext) return existing

        return synchronized(this) {
            val cur = controller
            if (cur != null && controllerAppContext === appContext) {
                cur
            } else {
                MusicPlayerController(appContext, appScope).also { created ->
                    controller = created
                    controllerAppContext = appContext
                    startWidgetSync(appContext, created)
                }
            }
        }
    }

    private fun startWidgetSync(appContext: Context, instance: MusicPlayerController) {
        syncJob?.cancel()
        syncJob = appScope.launch(Dispatchers.Default) {
            instance.state
                .map { s ->
                    WidgetSyncKey(
                        trackPath = s.currentTrack?.path,
                        fallbackTrackPath = s.allTracks.firstOrNull()?.path,
                        isPlaying = s.isPlaying,
                        progressBucket = ((s.progressFraction * 50f).toInt()).coerceIn(0, 50),
                        isFavorite = s.currentTrack?.isFavorite == true
                    )
                }
                .distinctUntilChanged()
                .collect {
                    MusicWidgetUpdater.updateAllWidgets(appContext, instance.state.value)
                }
        }
    }

    private data class WidgetSyncKey(
        val trackPath: String?,
        val fallbackTrackPath: String?,
        val isPlaying: Boolean,
        val progressBucket: Int,
        val isFavorite: Boolean
    )
}
