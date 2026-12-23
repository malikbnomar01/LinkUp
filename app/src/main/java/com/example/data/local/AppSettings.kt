package com.example.data.local

import com.example.ui.theme.AppThemeMode
import com.example.ui.viewmodel.FileSortBy
import com.example.ui.viewmodel.ViewMode

data class AppSettings(
    // Appearance
    val themeMode: AppThemeMode = AppThemeMode.BLACK,
    val accentColorArgb: Long = 0xFF00A8FFL,
    val frostedGlassEnabled: Boolean = true,
    val animatedWavesEnabled: Boolean = true,
    val fontScale: Float = 1.0f,

    // Language & Region
    val languageTag: String = "en",
    val is24HourTime: Boolean = true,
    val dateFormatPattern: String = "YYYY-MM-DD",

    // File Manager
    val defaultOpenLocation: String = "",
    val viewMode: ViewMode = ViewMode.LIST,
    val sortBy: FileSortBy = FileSortBy.NAME,
    val sortAscending: Boolean = true,
    val folderFirstSorting: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val showFileExtensions: Boolean = true,
    val displayFileSizes: Boolean = true,
    val confirmBeforeDelete: Boolean = true,

    // Storage & Data
    val autoScanOnStartup: Boolean = true,
    val backgroundScanEnabled: Boolean = true,
    val defaultDownloadPath: String = "/storage/emulated/0/Linkup/Downloaded",
    val wifiOnlyTransfers: Boolean = true,
    val compressBeforeShare: Boolean = true,
    val searchHistory: List<String> = emptyList(),

    // Privacy & Security
    val privateVaultEnabled: Boolean = true,
    val biometricsEnabled: Boolean = false,
    val fingerprintEnabled: Boolean = false,
    val faceEnabled: Boolean = false,
    val appLockEnabled: Boolean = false,
    val appLockAuthMethod: AppLockAuthMethod = AppLockAuthMethod.PIN,
    val autoLockTimeoutMs: Long = 60_000L,
    val stealthPrivacyMode: Boolean = false,
    val incognitoBrowsing: Boolean = false,
    val twoFactorEnabled: Boolean = true,

    // Notifications
    val notificationsEnabled: Boolean = true,
    val notifyTasks: Boolean = true,
    val notifyFileTransfers: Boolean = true,
    val notifyRemoteShare: Boolean = true,
    val notifyLowStorage: Boolean = true,
    val notifySubscription: Boolean = true,
    val notifyAppUpdates: Boolean = true,
    val notifySecurityAlerts: Boolean = true,
    val notifyJunkSuggestions: Boolean = false,
    val notificationSoundEnabled: Boolean = true,
    val notificationVibrateEnabled: Boolean = true,
    val notificationSoundId: String = "aurora_ping",

    // Application Behavior
    val defaultHomeTab: Int = 2,
    val trackRecentFiles: Boolean = true,
    val openTextFilesInApp: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val animationsEnabled: Boolean = true,

    // Video Player & Downloads
    val resumeVideoPlayback: Boolean = true,
    val autoplayVideoMobileData: Boolean = false,
    val showVideoHistory: Boolean = true,
    val videoOrientationPreference: String = "AUTO",
    val maxSimultaneousDownloads: Int = 3
) {
    companion object {
        val SUPPORTED_ACCENTS: List<Pair<Long, String>> = listOf(
            0xFF00A8FFL to "Electric Blue",
            0xFF00E5FFL to "Cyber Cyan",
            0xFF8B5CF6L to "Neon Purple",
            0xFF10B981L to "Emerald Green",
            0xFFF59E0BL to "Solar Amber"
        )

        val SUPPORTED_LANGUAGES: List<Triple<String, String, String>> = listOf(
            Triple("en", "English", "English"),
            Triple("fr", "Français", "French"),
            Triple("ar", "العربية", "Arabic"),
            Triple("es", "Español", "Spanish"),
            Triple("de", "Deutsch", "German"),
            Triple("it", "Italiano", "Italian"),
            Triple("ru", "Русский", "Russian"),
            Triple("bg", "Български", "Bulgarian")
        )
    }
}
