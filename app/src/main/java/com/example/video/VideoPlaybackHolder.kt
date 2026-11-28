package com.example.video

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.video.VideoLibraryStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

object VideoPlaybackHolder {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var controller: VideoPlaybackController? = null
    @Volatile
    private var controllerAppContext: Context? = null

    fun getController(context: Context): VideoPlaybackController {
        val appContext = context.applicationContext
        val existing = controller
        if (existing != null && controllerAppContext === appContext) return existing

        return synchronized(this) {
            val cur = controller
            if (cur != null && controllerAppContext === appContext) {
                cur
            } else {
                val db = AppDatabase.getDatabase(appContext)
                val store = VideoLibraryStore(
                    context = appContext,
                    videoMetadataDao = db.videoMetadataDao(),
                    indexedFileDao = db.indexedFileDao()
                )
                VideoPlaybackController(
                    context = appContext,
                    scope = appScope,
                    store = store
                ).also { created ->
                    controller = created
                    controllerAppContext = appContext
                }
            }
        }
    }
}
