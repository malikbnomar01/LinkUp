package com.example.util

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

enum class DevicePerformanceTier {
    LOW_END,
    BALANCED,
    HIGH_END
}

enum class DeviceOemFamily {
    SAMSUNG,
    XIAOMI_REDMI,
    TRANSSION_TECNO_INFINIX_ITEL,
    GOOGLE_PIXEL,
    OPPO_REALME_ONEPLUS,
    VIVO_IQOO,
    GENERIC
}

data class DeviceHardwareSignals(
    val sdkInt: Int,
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val isLowRamDevice: Boolean,
    val memoryClassMb: Int,
    val largeMemoryClassMb: Int,
    val cpuCores: Int,
    val manufacturer: String,
    val brand: String
)

data class DevicePerformanceProfile(
    val tier: DevicePerformanceTier,
    val oemFamily: DeviceOemFamily,
    val sdkInt: Int,
    val androidVersionLabel: String,
    val totalRamMb: Long,
    val isLowRam: Boolean,
    val memoryClassMb: Int,
    val cpuCores: Int,
    val supportsGranularMediaPermissions: Boolean,
    val supportsPartialVisualMediaSelection: Boolean,
    val enforcesStrictForegroundServiceTypes: Boolean,
    val requiresConservativeBackgroundWork: Boolean,
    val coilMemoryCachePercent: Double,
    val coilDiskCacheMb: Long,
    val preferRgb565: Boolean,
    val allowHardwareBitmaps: Boolean,
    val thumbnailTargetPx: Int,
    val backgroundArtworkMaxPx: Int,
    val videoThumbCacheKb: Int,
    val videoThumbMaxDimPx: Int,
    val videoThumbConcurrency: Int,
    val pdfPageCacheKb: Int,
    val pdfThumbCacheKb: Int,
    val pdfMaxRenderWidthPx: Int,
    val musicMetaCacheMaxEntries: Int,
    val metadataProbeConcurrency: Int,
    val folderProgressiveChunkSize: Int,
    val archiveBufferBytes: Int,
    val enableComplexAnimations: Boolean,
    val enableCrossfade: Boolean,
    val isUnderMemoryPressure: Boolean = false
) {
    val preferredBitmapConfig: Bitmap.Config
        get() = if (preferRgb565 || isUnderMemoryPressure) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888

    companion object {
        fun balancedDefault(): DevicePerformanceProfile {
            return fromSignals(
                DeviceHardwareSignals(
                    sdkInt = Build.VERSION.SDK_INT,
                    totalRamBytes = 4L * 1024L * 1024L * 1024L,
                    availableRamBytes = 2L * 1024L * 1024L * 1024L,
                    isLowRamDevice = false,
                    memoryClassMb = 256,
                    largeMemoryClassMb = 512,
                    cpuCores = 6,
                    manufacturer = Build.MANUFACTURER.orEmpty(),
                    brand = Build.BRAND.orEmpty()
                )
            )
        }

        fun detectOemFamily(manufacturer: String, brand: String): DeviceOemFamily {
            val combined = "${manufacturer.lowercase(Locale.ROOT)} ${brand.lowercase(Locale.ROOT)}"
            return when {
                "samsung" in combined -> DeviceOemFamily.SAMSUNG
                "xiaomi" in combined || "redmi" in combined || "poco" in combined -> DeviceOemFamily.XIAOMI_REDMI
                "tecno" in combined || "infinix" in combined || "itel" in combined || "transsion" in combined ->
                    DeviceOemFamily.TRANSSION_TECNO_INFINIX_ITEL
                "google" in combined || "pixel" in combined -> DeviceOemFamily.GOOGLE_PIXEL
                "oppo" in combined || "realme" in combined || "oneplus" in combined ->
                    DeviceOemFamily.OPPO_REALME_ONEPLUS
                "vivo" in combined || "iqoo" in combined -> DeviceOemFamily.VIVO_IQOO
                else -> DeviceOemFamily.GENERIC
            }
        }

        fun androidLabelForSdk(sdkInt: Int): String = when {
            sdkInt >= 36 -> "Android 16+"
            sdkInt == 35 -> "Android 15"
            sdkInt == 34 -> "Android 14"
            sdkInt == 33 -> "Android 13"
            else -> "Android <=12"
        }

        fun fromSignals(signals: DeviceHardwareSignals, isUnderMemoryPressure: Boolean = false): DevicePerformanceProfile {
            val totalRamMb = (signals.totalRamBytes / (1024L * 1024L)).coerceAtLeast(0L)
            val oem = detectOemFamily(signals.manufacturer, signals.brand)
            val cores = signals.cpuCores.coerceAtLeast(1)

            val tier = when {
                signals.isLowRamDevice -> DevicePerformanceTier.LOW_END
                totalRamMb in 1L..3200L -> DevicePerformanceTier.LOW_END
                signals.memoryClassMb in 1..192 -> DevicePerformanceTier.LOW_END
                cores <= 4 && totalRamMb in 1L..4096L -> DevicePerformanceTier.LOW_END
                totalRamMb in 3201L..5600L -> DevicePerformanceTier.BALANCED
                cores in 5..6 && totalRamMb <= 6144L -> DevicePerformanceTier.BALANCED
                signals.memoryClassMb in 1..256 -> DevicePerformanceTier.BALANCED
                else -> DevicePerformanceTier.HIGH_END
            }

            val conservativeBackground = tier == DevicePerformanceTier.LOW_END ||
                oem == DeviceOemFamily.XIAOMI_REDMI ||
                oem == DeviceOemFamily.TRANSSION_TECNO_INFINIX_ITEL ||
                oem == DeviceOemFamily.OPPO_REALME_ONEPLUS ||
                oem == DeviceOemFamily.VIVO_IQOO ||
                oem == DeviceOemFamily.SAMSUNG

            return when (tier) {
                DevicePerformanceTier.LOW_END -> DevicePerformanceProfile(
                    tier = tier,
                    oemFamily = oem,
                    sdkInt = signals.sdkInt,
                    androidVersionLabel = androidLabelForSdk(signals.sdkInt),
                    totalRamMb = totalRamMb,
                    isLowRam = true,
                    memoryClassMb = signals.memoryClassMb,
                    cpuCores = cores,
                    supportsGranularMediaPermissions = signals.sdkInt >= Build.VERSION_CODES.TIRAMISU,
                    supportsPartialVisualMediaSelection = signals.sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                    enforcesStrictForegroundServiceTypes = signals.sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                    requiresConservativeBackgroundWork = conservativeBackground,
                    coilMemoryCachePercent = 0.12,
                    coilDiskCacheMb = 40L,
                    preferRgb565 = true,
                    allowHardwareBitmaps = false,
                    thumbnailTargetPx = 220,
                    backgroundArtworkMaxPx = 540,
                    videoThumbCacheKb = 6 * 1024,
                    videoThumbMaxDimPx = 280,
                    videoThumbConcurrency = 2,
                    pdfPageCacheKb = 10 * 1024,
                    pdfThumbCacheKb = 4 * 1024,
                    pdfMaxRenderWidthPx = 960,
                    musicMetaCacheMaxEntries = 600,
                    metadataProbeConcurrency = 2,
                    folderProgressiveChunkSize = 180,
                    archiveBufferBytes = 16 * 1024,
                    enableComplexAnimations = false,
                    enableCrossfade = false,
                    isUnderMemoryPressure = isUnderMemoryPressure
                )
                DevicePerformanceTier.BALANCED -> DevicePerformanceProfile(
                    tier = tier,
                    oemFamily = oem,
                    sdkInt = signals.sdkInt,
                    androidVersionLabel = androidLabelForSdk(signals.sdkInt),
                    totalRamMb = totalRamMb,
                    isLowRam = false,
                    memoryClassMb = signals.memoryClassMb,
                    cpuCores = cores,
                    supportsGranularMediaPermissions = signals.sdkInt >= Build.VERSION_CODES.TIRAMISU,
                    supportsPartialVisualMediaSelection = signals.sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                    enforcesStrictForegroundServiceTypes = signals.sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                    requiresConservativeBackgroundWork = conservativeBackground,
                    coilMemoryCachePercent = 0.18,
                    coilDiskCacheMb = 80L,
                    preferRgb565 = isUnderMemoryPressure,
                    allowHardwareBitmaps = oem != DeviceOemFamily.TRANSSION_TECNO_INFINIX_ITEL,
                    thumbnailTargetPx = 300,
                    backgroundArtworkMaxPx = 768,
                    videoThumbCacheKb = 12 * 1024,
                    videoThumbMaxDimPx = 384,
                    videoThumbConcurrency = 3,
                    pdfPageCacheKb = 20 * 1024,
                    pdfThumbCacheKb = 8 * 1024,
                    pdfMaxRenderWidthPx = 1280,
                    musicMetaCacheMaxEntries = 1500,
                    metadataProbeConcurrency = 3,
                    folderProgressiveChunkSize = 320,
                    archiveBufferBytes = 32 * 1024,
                    enableComplexAnimations = !isUnderMemoryPressure,
                    enableCrossfade = !isUnderMemoryPressure,
                    isUnderMemoryPressure = isUnderMemoryPressure
                )
                DevicePerformanceTier.HIGH_END -> DevicePerformanceProfile(
                    tier = tier,
                    oemFamily = oem,
                    sdkInt = signals.sdkInt,
                    androidVersionLabel = androidLabelForSdk(signals.sdkInt),
                    totalRamMb = totalRamMb,
                    isLowRam = false,
                    memoryClassMb = signals.memoryClassMb,
                    cpuCores = cores,
                    supportsGranularMediaPermissions = signals.sdkInt >= Build.VERSION_CODES.TIRAMISU,
                    supportsPartialVisualMediaSelection = signals.sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                    enforcesStrictForegroundServiceTypes = signals.sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                    requiresConservativeBackgroundWork = conservativeBackground,
                    coilMemoryCachePercent = 0.24,
                    coilDiskCacheMb = 140L,
                    preferRgb565 = isUnderMemoryPressure,
                    allowHardwareBitmaps = true,
                    thumbnailTargetPx = 360,
                    backgroundArtworkMaxPx = 900,
                    videoThumbCacheKb = 20 * 1024,
                    videoThumbMaxDimPx = 480,
                    videoThumbConcurrency = 4,
                    pdfPageCacheKb = 32 * 1024,
                    pdfThumbCacheKb = 12 * 1024,
                    pdfMaxRenderWidthPx = 1800,
                    musicMetaCacheMaxEntries = 4000,
                    metadataProbeConcurrency = 4,
                    folderProgressiveChunkSize = 500,
                    archiveBufferBytes = 64 * 1024,
                    enableComplexAnimations = !isUnderMemoryPressure,
                    enableCrossfade = !isUnderMemoryPressure,
                    isUnderMemoryPressure = isUnderMemoryPressure
                )
            }
        }
    }
}

object DevicePerformanceManager {
    @Volatile
    private var cachedProfile: DevicePerformanceProfile? = null

    fun collectHardwareSignals(context: Context): DeviceHardwareSignals {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val gotMemInfo = runCatching {
            am?.getMemoryInfo(memInfo)
            am != null
        }.getOrDefault(false)

        val totalMem = if (gotMemInfo && memInfo.totalMem > 0L) memInfo.totalMem else 4L * 1024L * 1024L * 1024L
        val availMem = if (gotMemInfo && memInfo.availMem > 0L) memInfo.availMem else totalMem / 2L
        val isLowRam = runCatching { am?.isLowRamDevice ?: false }.getOrDefault(false)
        val memClass = runCatching { am?.memoryClass ?: 256 }.getOrDefault(256).coerceAtLeast(64)
        val largeMemClass = runCatching { am?.largeMemoryClass ?: memClass * 2 }.getOrDefault(512).coerceAtLeast(memClass)
        val cores = runCatching { Runtime.getRuntime().availableProcessors() }.getOrDefault(4).coerceAtLeast(1)

        return DeviceHardwareSignals(
            sdkInt = Build.VERSION.SDK_INT,
            totalRamBytes = totalMem,
            availableRamBytes = availMem,
            isLowRamDevice = isLowRam,
            memoryClassMb = memClass,
            largeMemoryClassMb = largeMemClass,
            cpuCores = cores,
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty()
        )
    }

    fun getProfile(context: Context): DevicePerformanceProfile {
        val existing = cachedProfile
        if (existing != null) return existing
        val detected = DevicePerformanceProfile.fromSignals(collectHardwareSignals(context))
        cachedProfile = detected
        return detected
    }

    fun refreshProfile(context: Context): DevicePerformanceProfile {
        val detected = DevicePerformanceProfile.fromSignals(collectHardwareSignals(context))
        cachedProfile = detected
        return detected
    }

    fun overrideProfileForTesting(profile: DevicePerformanceProfile?) {
        cachedProfile = profile
    }

    fun onTrimMemory(level: Int) {
        @Suppress("DEPRECATION")
        val critical = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
        val cur = cachedProfile ?: return
        if (critical != cur.isUnderMemoryPressure) {
            cachedProfile = cur.copy(
                isUnderMemoryPressure = critical,
                enableComplexAnimations = if (critical) false else cur.tier != DevicePerformanceTier.LOW_END,
                enableCrossfade = if (critical) false else cur.tier != DevicePerformanceTier.LOW_END,
                preferRgb565 = cur.tier == DevicePerformanceTier.LOW_END || critical
            )
        }
    }
}

val LocalDevicePerformanceProfile = staticCompositionLocalOf {
    DevicePerformanceProfile.balancedDefault()
}
