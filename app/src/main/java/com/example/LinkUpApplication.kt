package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.util.DevicePerformanceManager
import com.example.util.LocaleHelper
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

object MemoryTrimRegistry {
    private val listeners = CopyOnWriteArrayList<(Int) -> Unit>()

    fun register(listener: (Int) -> Unit) {
        listeners.addIfAbsent(listener)
    }

    fun unregister(listener: (Int) -> Unit) {
        listeners.remove(listener)
    }

    fun dispatchTrim(level: Int) {
        listeners.forEach { listener ->
            runCatching { listener(level) }
        }
    }
}

class LinkUpApplication : Application(), ImageLoaderFactory {

    @Volatile
    private var sharedImageLoader: ImageLoader? = null

    override fun attachBaseContext(base: Context) {
        // Keep Android's raw ContextImpl as Application's base context so ActivityThread.handleReceiver
        // never throws ClassCastException when dispatching BroadcastReceivers (e.g., widgets).
        super.attachBaseContext(base)
    }

    override fun onCreate() {
        super.onCreate()
        runCatching {
            val tag = LocaleHelper.getPersistedLanguageTag(this)
            java.util.Locale.setDefault(LocaleHelper.toLocale(tag))
        }
        DevicePerformanceManager.getProfile(this)
        com.example.data.local.NoteRepository.setPrimaryMutationListener {
            com.example.widget.BlockNoteWidgetUpdater.refreshAllWidgetsAsync(this)
        }
        com.example.data.local.RecentItemsWorker.schedulePeriodicSync(this)
    }

    override fun newImageLoader(): ImageLoader {
        sharedImageLoader?.let { return it }
        val profile = DevicePerformanceManager.getProfile(this)
        val loader = ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(profile.coilMemoryCachePercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes(profile.coilDiskCacheMb * 1024L * 1024L)
                    .build()
            }
            .allowRgb565(profile.preferRgb565)
            .allowHardware(profile.allowHardwareBitmaps)
            .crossfade(profile.enableCrossfade)
            .respectCacheHeaders(false)
            .build()
        sharedImageLoader = loader
        return loader
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        DevicePerformanceManager.onTrimMemory(level)
        handleImageLoaderTrim(level)
        MemoryTrimRegistry.dispatchTrim(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        @Suppress("DEPRECATION")
        val critical = ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        DevicePerformanceManager.onTrimMemory(critical)
        handleImageLoaderTrim(critical)
        MemoryTrimRegistry.dispatchTrim(critical)
    }

    private fun handleImageLoaderTrim(level: Int) {
        val loader = sharedImageLoader ?: return
        @Suppress("DEPRECATION")
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                runCatching { loader.memoryCache?.clear() }
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                runCatching {
                    val mc = loader.memoryCache ?: return@runCatching
                    val target = (mc.maxSize / 4).coerceAtLeast(0)
                    mc.trimMemory(level)
                    if (mc.size > target) {
                        mc.clear()
                    }
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val tag = LocaleHelper.getPersistedLanguageTag(this)
        java.util.Locale.setDefault(LocaleHelper.toLocale(tag))
    }
}
