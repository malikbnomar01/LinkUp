package com.example.data.local

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AppThemeMode
import com.example.ui.viewmodel.FileSortBy
import com.example.ui.viewmodel.ViewMode
import com.example.util.BiometricAuthHelper
import com.example.util.BiometricCheckResult
import com.example.util.NotificationHelper
import com.example.util.StoragePermissionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

private val Context.linkUpSettingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "linkup_settings")

data class DevicePermissionAudit(
    val storageStatus: String,
    val storageGranted: Boolean,
    val biometricStatus: String,
    val biometricReady: Boolean,
    val networkStatus: String,
    val networkActive: Boolean,
    val notificationStatus: String,
    val notificationGranted: Boolean
)

data class DiagnosticReport(
    val allPassed: Boolean,
    val storageOk: Boolean,
    val cryptoOk: Boolean,
    val databaseOk: Boolean,
    val ramSummary: String,
    val summaryText: String
)

class SettingsRepository(
    private val context: Context,
    private val vaultManager: VaultManager = VaultManager(context)
) {

    private val dataStore = context.linkUpSettingsDataStore

    // Mirror to legacy SharedPreferences keys lazily for seamless backward compatibility
    private val legacyHiddenPrefs by lazy {
        context.getSharedPreferences("linkup_preferences", Context.MODE_PRIVATE)
    }
    private val defaultDownloadDir: String by lazy {
        LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.DOWNLOADED).absolutePath
    }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_COLOR = longPreferencesKey("accent_color_argb")
        val FROSTED_GLASS = booleanPreferencesKey("frosted_glass_enabled")
        val ANIMATED_WAVES = booleanPreferencesKey("animated_waves_enabled")
        val FONT_SCALE = floatPreferencesKey("font_scale")

        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
        val IS_24_HOUR = booleanPreferencesKey("is_24_hour_time")
        val DATE_FORMAT = stringPreferencesKey("date_format_pattern")

        val DEFAULT_OPEN_LOCATION = stringPreferencesKey("default_open_location")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val SORT_BY = stringPreferencesKey("sort_by")
        val SORT_ASCENDING = booleanPreferencesKey("sort_ascending")
        val FOLDER_FIRST = booleanPreferencesKey("folder_first_sorting")
        val SHOW_HIDDEN_FILES = booleanPreferencesKey("show_hidden_files")
        val SHOW_EXTENSIONS = booleanPreferencesKey("show_file_extensions")
        val DISPLAY_SIZES = booleanPreferencesKey("display_file_sizes")
        val CONFIRM_DELETE = booleanPreferencesKey("confirm_before_delete")

        val AUTO_SCAN_STARTUP = booleanPreferencesKey("auto_scan_startup")
        val BACKGROUND_SCAN = booleanPreferencesKey("background_scan_enabled")
        val DEFAULT_DOWNLOAD_PATH = stringPreferencesKey("default_download_path")
        val WIFI_ONLY_TRANSFERS = booleanPreferencesKey("wifi_only_transfers")
        val COMPRESS_BEFORE_SHARE = booleanPreferencesKey("compress_before_share")
        val SEARCH_HISTORY = stringPreferencesKey("search_history_json")

        val PRIVATE_VAULT_ENABLED = booleanPreferencesKey("private_vault_enabled")
        val BIOMETRICS_ENABLED = booleanPreferencesKey("biometrics_enabled")
        val FINGERPRINT_ENABLED = booleanPreferencesKey("fingerprint_enabled")
        val FACE_ENABLED = booleanPreferencesKey("face_enabled")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val APP_LOCK_AUTH_METHOD = stringPreferencesKey("app_lock_auth_method")
        val AUTO_LOCK_TIMEOUT = longPreferencesKey("auto_lock_timeout_ms")
        val STEALTH_MODE = booleanPreferencesKey("stealth_privacy_mode")
        val INCOGNITO_BROWSING = booleanPreferencesKey("incognito_browsing")
        val TWO_FACTOR_ENABLED = booleanPreferencesKey("two_factor_enabled")

        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val NOTIFY_TASKS = booleanPreferencesKey("notify_tasks")
        val NOTIFY_TRANSFERS = booleanPreferencesKey("notify_file_transfers")
        val NOTIFY_REMOTE_SHARE = booleanPreferencesKey("notify_remote_share")
        val NOTIFY_LOW_STORAGE = booleanPreferencesKey("notify_low_storage")
        val NOTIFY_SUBSCRIPTION = booleanPreferencesKey("notify_subscription")
        val NOTIFY_APP_UPDATES = booleanPreferencesKey("notify_app_updates")
        val NOTIFY_SECURITY = booleanPreferencesKey("notify_security_alerts")
        val NOTIFY_JUNK = booleanPreferencesKey("notify_junk_suggestions")
        val NOTIFY_SOUND = booleanPreferencesKey("notify_sound_enabled")
        val NOTIFY_VIBRATE = booleanPreferencesKey("notify_vibrate_enabled")
        val NOTIFY_SOUND_ID = stringPreferencesKey("notify_sound_id")

        val DEFAULT_HOME_TAB = intPreferencesKey("default_home_tab")
        val TRACK_RECENT_FILES = booleanPreferencesKey("track_recent_files")
        val OPEN_TEXT_IN_APP = booleanPreferencesKey("open_text_files_in_app")
        val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback_enabled")
        val ANIMATIONS_ENABLED = booleanPreferencesKey("animations_enabled")

        val RESUME_VIDEO_PLAYBACK = booleanPreferencesKey("resume_video_playback")
        val AUTOPLAY_VIDEO_MOBILE_DATA = booleanPreferencesKey("autoplay_video_mobile_data")
        val SHOW_VIDEO_HISTORY = booleanPreferencesKey("show_video_history")
        val VIDEO_ORIENTATION_PREF = stringPreferencesKey("video_orientation_pref")
        val MAX_SIMULTANEOUS_DOWNLOADS = intPreferencesKey("max_simultaneous_downloads")
    }

    val settingsFlow: Flow<AppSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs -> mapPreferences(prefs) }

    suspend fun getSnapshot(): AppSettings = settingsFlow.first()

    private fun mapPreferences(prefs: Preferences): AppSettings {

        val themeName = prefs[Keys.THEME_MODE] ?: AppThemeMode.BLACK.name
        val storedThemeMode = runCatching { AppThemeMode.valueOf(themeName) }.getOrDefault(AppThemeMode.BLACK)
        val themeMode = if (storedThemeMode == AppThemeMode.GOLDEN && !vaultManager.isVipActive()) {
            AppThemeMode.BLACK
        } else {
            storedThemeMode
        }

        val viewModeName = prefs[Keys.VIEW_MODE] ?: ViewMode.LIST.name
        val viewMode = runCatching { ViewMode.valueOf(viewModeName) }.getOrDefault(ViewMode.LIST)

        val sortByName = prefs[Keys.SORT_BY] ?: FileSortBy.NAME.name
        val sortBy = runCatching { FileSortBy.valueOf(sortByName) }.getOrDefault(FileSortBy.NAME)

        val historyRaw = prefs[Keys.SEARCH_HISTORY] ?: "[]"
        val searchHistory = parseStringList(historyRaw)

        val defaultHiddenFallback = legacyHiddenPrefs.getBoolean("show_hidden_files", false)

        val accentArgb = prefs[Keys.ACCENT_COLOR] ?: 0xFF00A8FFL
        val frostedGlass = prefs[Keys.FROSTED_GLASS] ?: true
        com.example.widget.WidgetThemePrefsStore.saveSync(context, themeMode, accentArgb, frostedGlass)

        return AppSettings(
            themeMode = themeMode,
            accentColorArgb = accentArgb,
            frostedGlassEnabled = frostedGlass,
            animatedWavesEnabled = prefs[Keys.ANIMATED_WAVES] ?: true,
            fontScale = prefs[Keys.FONT_SCALE] ?: 1.0f,

            languageTag = com.example.util.LocaleHelper.normalizeLanguageTag(prefs[Keys.LANGUAGE_TAG] ?: "en"),
            is24HourTime = prefs[Keys.IS_24_HOUR] ?: true,
            dateFormatPattern = prefs[Keys.DATE_FORMAT] ?: "YYYY-MM-DD",

            defaultOpenLocation = prefs[Keys.DEFAULT_OPEN_LOCATION] ?: "",
            viewMode = viewMode,
            sortBy = sortBy,
            sortAscending = prefs[Keys.SORT_ASCENDING] ?: true,
            folderFirstSorting = prefs[Keys.FOLDER_FIRST] ?: true,
            showHiddenFiles = prefs[Keys.SHOW_HIDDEN_FILES] ?: defaultHiddenFallback,
            showFileExtensions = prefs[Keys.SHOW_EXTENSIONS] ?: true,
            displayFileSizes = prefs[Keys.DISPLAY_SIZES] ?: true,
            confirmBeforeDelete = prefs[Keys.CONFIRM_DELETE] ?: true,

            autoScanOnStartup = prefs[Keys.AUTO_SCAN_STARTUP] ?: true,
            backgroundScanEnabled = prefs[Keys.BACKGROUND_SCAN] ?: true,
            defaultDownloadPath = prefs[Keys.DEFAULT_DOWNLOAD_PATH]
                ?.takeIf { it.isNotBlank() && !LinkupStorageManager.isLegacyDownloadLinkupPath(it) }
                ?: defaultDownloadDir,
            wifiOnlyTransfers = prefs[Keys.WIFI_ONLY_TRANSFERS] ?: true,
            compressBeforeShare = prefs[Keys.COMPRESS_BEFORE_SHARE] ?: true,
            searchHistory = searchHistory,

            privateVaultEnabled = prefs[Keys.PRIVATE_VAULT_ENABLED] ?: true,
            biometricsEnabled = prefs[Keys.BIOMETRICS_ENABLED] ?: vaultManager.isBiometricsEnabled(),
            fingerprintEnabled = prefs[Keys.FINGERPRINT_ENABLED] ?: vaultManager.isFingerprintEnabled(),
            faceEnabled = prefs[Keys.FACE_ENABLED] ?: vaultManager.isFaceEnabled(),
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: vaultManager.isAppLockEnabled(),
            appLockAuthMethod = runCatching {
                AppLockAuthMethod.valueOf(prefs[Keys.APP_LOCK_AUTH_METHOD] ?: vaultManager.getAuthMethod().name)
            }.getOrDefault(vaultManager.getAuthMethod()),
            autoLockTimeoutMs = prefs[Keys.AUTO_LOCK_TIMEOUT] ?: vaultManager.getAutoLockTimeoutMs(),
            stealthPrivacyMode = prefs[Keys.STEALTH_MODE] ?: false,
            incognitoBrowsing = prefs[Keys.INCOGNITO_BROWSING] ?: false,
            twoFactorEnabled = prefs[Keys.TWO_FACTOR_ENABLED] ?: true,

            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            notifyTasks = prefs[Keys.NOTIFY_TASKS] ?: true,
            notifyFileTransfers = prefs[Keys.NOTIFY_TRANSFERS] ?: true,
            notifyRemoteShare = prefs[Keys.NOTIFY_REMOTE_SHARE] ?: true,
            notifyLowStorage = prefs[Keys.NOTIFY_LOW_STORAGE] ?: true,
            notifySubscription = prefs[Keys.NOTIFY_SUBSCRIPTION] ?: true,
            notifyAppUpdates = prefs[Keys.NOTIFY_APP_UPDATES] ?: true,
            notifySecurityAlerts = prefs[Keys.NOTIFY_SECURITY] ?: true,
            notifyJunkSuggestions = prefs[Keys.NOTIFY_JUNK] ?: false,
            notificationSoundEnabled = prefs[Keys.NOTIFY_SOUND] ?: true,
            notificationVibrateEnabled = prefs[Keys.NOTIFY_VIBRATE] ?: true,
            notificationSoundId = prefs[Keys.NOTIFY_SOUND_ID] ?: "aurora_ping",

            defaultHomeTab = (prefs[Keys.DEFAULT_HOME_TAB] ?: 2).coerceIn(0, 3),
            trackRecentFiles = prefs[Keys.TRACK_RECENT_FILES] ?: true,
            openTextFilesInApp = prefs[Keys.OPEN_TEXT_IN_APP] ?: true,
            hapticFeedbackEnabled = prefs[Keys.HAPTIC_FEEDBACK] ?: true,
            animationsEnabled = prefs[Keys.ANIMATIONS_ENABLED] ?: true,

            resumeVideoPlayback = prefs[Keys.RESUME_VIDEO_PLAYBACK] ?: true,
            autoplayVideoMobileData = prefs[Keys.AUTOPLAY_VIDEO_MOBILE_DATA] ?: false,
            showVideoHistory = prefs[Keys.SHOW_VIDEO_HISTORY] ?: true,
            videoOrientationPreference = prefs[Keys.VIDEO_ORIENTATION_PREF] ?: "AUTO",
            maxSimultaneousDownloads = (prefs[Keys.MAX_SIMULTANEOUS_DOWNLOADS] ?: 3).coerceIn(1, 10)
        )
    }

    // --- Appearance Updates ---
    suspend fun setThemeMode(mode: AppThemeMode) {
        val effectiveMode = if (mode == AppThemeMode.GOLDEN && !vaultManager.isVipActive()) {
            AppThemeMode.BLACK
        } else {
            mode
        }
        com.example.widget.WidgetThemePrefsStore.updateThemeModeSync(context, effectiveMode)
        dataStore.edit { it[Keys.THEME_MODE] = effectiveMode.name }
        com.example.widget.LinkUpWidgetTheme.refreshAllAppWidgets(context)
        com.example.music.MusicPlaybackService.refreshThemeIfActive(context)
    }

    suspend fun setAccentColorArgb(argb: Long) {
        com.example.widget.WidgetThemePrefsStore.updateAccentColorSync(context, argb)
        dataStore.edit { it[Keys.ACCENT_COLOR] = argb }
        com.example.widget.LinkUpWidgetTheme.refreshAllAppWidgets(context)
        com.example.music.MusicPlaybackService.refreshThemeIfActive(context)
    }

    suspend fun setFrostedGlassEnabled(enabled: Boolean) {
        com.example.widget.WidgetThemePrefsStore.updateFrostedGlassSync(context, enabled)
        dataStore.edit { it[Keys.FROSTED_GLASS] = enabled }
        com.example.widget.LinkUpWidgetTheme.refreshAllAppWidgets(context)
        com.example.music.MusicPlaybackService.refreshThemeIfActive(context)
    }

    suspend fun setAnimatedWavesEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.ANIMATED_WAVES] = enabled }
    }

    suspend fun setFontScale(scale: Float) {
        dataStore.edit { it[Keys.FONT_SCALE] = scale.coerceIn(0.85f, 1.3f) }
    }

    // --- Language & Formatting Updates ---
    suspend fun setLanguageTag(tag: String) {
        val normalized = com.example.util.LocaleHelper.normalizeLanguageTag(tag)
        com.example.util.LocaleHelper.persistLanguageTagSync(context, normalized)
        dataStore.edit { it[Keys.LANGUAGE_TAG] = normalized }
    }

    suspend fun setIs24HourTime(is24Hour: Boolean) {
        dataStore.edit { it[Keys.IS_24_HOUR] = is24Hour }
    }

    suspend fun setDateFormatPattern(pattern: String) {
        dataStore.edit { it[Keys.DATE_FORMAT] = pattern }
    }

    // --- File Manager Updates ---
    suspend fun setDefaultOpenLocation(path: String) {
        dataStore.edit { it[Keys.DEFAULT_OPEN_LOCATION] = path.trim() }
    }

    suspend fun setViewMode(mode: ViewMode) {
        dataStore.edit { it[Keys.VIEW_MODE] = mode.name }
    }

    suspend fun setSort(sortBy: FileSortBy, ascending: Boolean) {
        dataStore.edit {
            it[Keys.SORT_BY] = sortBy.name
            it[Keys.SORT_ASCENDING] = ascending
        }
    }

    suspend fun setFolderFirstSorting(enabled: Boolean) {
        dataStore.edit { it[Keys.FOLDER_FIRST] = enabled }
    }

    suspend fun setShowHiddenFiles(enabled: Boolean) {
        legacyHiddenPrefs.edit().putBoolean("show_hidden_files", enabled).apply()
        dataStore.edit { it[Keys.SHOW_HIDDEN_FILES] = enabled }
    }

    suspend fun setShowFileExtensions(enabled: Boolean) {
        dataStore.edit { it[Keys.SHOW_EXTENSIONS] = enabled }
    }

    suspend fun setDisplayFileSizes(enabled: Boolean) {
        dataStore.edit { it[Keys.DISPLAY_SIZES] = enabled }
    }

    suspend fun setConfirmBeforeDelete(enabled: Boolean) {
        dataStore.edit { it[Keys.CONFIRM_DELETE] = enabled }
    }

    // --- Storage & Data Updates ---
    suspend fun setAutoScanOnStartup(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_SCAN_STARTUP] = enabled }
    }

    suspend fun setBackgroundScanEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.BACKGROUND_SCAN] = enabled }
    }

    suspend fun setDefaultDownloadPath(path: String) {
        val cleaned = path.trim()
        val resolved = if (cleaned.isBlank() || LinkupStorageManager.isLegacyDownloadLinkupPath(cleaned)) {
            defaultDownloadDir
        } else {
            cleaned
        }
        dataStore.edit { it[Keys.DEFAULT_DOWNLOAD_PATH] = resolved }
    }

    suspend fun setWifiOnlyTransfers(enabled: Boolean) {
        dataStore.edit { it[Keys.WIFI_ONLY_TRANSFERS] = enabled }
    }

    suspend fun setCompressBeforeShare(enabled: Boolean) {
        dataStore.edit { it[Keys.COMPRESS_BEFORE_SHARE] = enabled }
    }

    suspend fun addSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        dataStore.edit { prefs ->
            if (prefs[Keys.INCOGNITO_BROWSING] == true) return@edit
            val current = parseStringList(prefs[Keys.SEARCH_HISTORY] ?: "[]").toMutableList()
            current.removeAll { it.equals(clean, ignoreCase = true) }
            current.add(0, clean)
            if (current.size > 12) {
                while (current.size > 12) current.removeAt(current.lastIndex)
            }
            prefs[Keys.SEARCH_HISTORY] = JSONArray(current).toString()
        }
    }

    suspend fun clearSearchHistory() {
        dataStore.edit { it[Keys.SEARCH_HISTORY] = "[]" }
    }

    // --- Privacy & Security Updates ---
    suspend fun setPrivateVaultEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.PRIVATE_VAULT_ENABLED] = enabled }
    }

    suspend fun setBiometricsEnabled(enabled: Boolean) {
        vaultManager.setBiometricsEnabled(enabled)
        dataStore.edit {
            it[Keys.BIOMETRICS_ENABLED] = enabled
            it[Keys.FINGERPRINT_ENABLED] = vaultManager.isFingerprintEnabled()
            it[Keys.FACE_ENABLED] = vaultManager.isFaceEnabled()
        }
    }

    suspend fun setFingerprintEnabled(enabled: Boolean) {
        vaultManager.setFingerprintEnabled(enabled)
        dataStore.edit {
            it[Keys.FINGERPRINT_ENABLED] = enabled
            it[Keys.BIOMETRICS_ENABLED] = vaultManager.isBiometricsEnabled()
        }
    }

    suspend fun setFaceEnabled(enabled: Boolean) {
        vaultManager.setFaceEnabled(enabled)
        dataStore.edit {
            it[Keys.FACE_ENABLED] = enabled
            it[Keys.BIOMETRICS_ENABLED] = vaultManager.isBiometricsEnabled()
        }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        vaultManager.setAppLockEnabled(enabled)
        dataStore.edit { it[Keys.APP_LOCK_ENABLED] = enabled }
    }

    suspend fun setAppLockAuthMethod(method: AppLockAuthMethod) {
        vaultManager.setAuthMethod(method)
        dataStore.edit { it[Keys.APP_LOCK_AUTH_METHOD] = method.name }
    }

    suspend fun setAutoLockTimeoutMs(timeoutMs: Long) {
        vaultManager.setAutoLockTimeoutMs(timeoutMs)
        dataStore.edit { it[Keys.AUTO_LOCK_TIMEOUT] = timeoutMs }
    }

    suspend fun setStealthPrivacyMode(enabled: Boolean) {
        dataStore.edit { it[Keys.STEALTH_MODE] = enabled }
    }

    suspend fun setIncognitoBrowsing(enabled: Boolean) {
        dataStore.edit { it[Keys.INCOGNITO_BROWSING] = enabled }
    }

    suspend fun setTwoFactorEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.TWO_FACTOR_ENABLED] = enabled }
    }

    // --- Notifications Updates ---
    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setNotifyTasks(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFY_TASKS] = enabled }
    }

    suspend fun setNotifyFileTransfers(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFY_TRANSFERS] = enabled }
    }

    suspend fun setNotifyRemoteShare(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFY_REMOTE_SHARE] = enabled }
    }

    suspend fun setNotifyLowStorage(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFY_LOW_STORAGE] = enabled }
    }

    suspend fun setNotifySubscription(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFY_SUBSCRIPTION] = enabled }
    }

    suspend fun setNotifyAppUpdates(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFY_APP_UPDATES] = enabled }
    }

    suspend fun setNotifySecurityAlerts(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFY_SECURITY] = enabled }
    }

    suspend fun setNotifyJunkSuggestions(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFY_JUNK] = enabled }
    }

    suspend fun setNotificationSoundEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFY_SOUND] = enabled }
    }

    suspend fun setNotificationVibrateEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFY_VIBRATE] = enabled }
    }

    suspend fun setNotificationSoundId(soundId: String) {
        dataStore.edit { it[Keys.NOTIFY_SOUND_ID] = soundId }
    }

    // --- Behavior Updates ---
    suspend fun setDefaultHomeTab(tabIndex: Int) {
        dataStore.edit { it[Keys.DEFAULT_HOME_TAB] = tabIndex.coerceIn(0, 3) }
    }

    suspend fun setTrackRecentFiles(enabled: Boolean) {
        dataStore.edit { it[Keys.TRACK_RECENT_FILES] = enabled }
    }

    suspend fun setOpenTextFilesInApp(enabled: Boolean) {
        dataStore.edit { it[Keys.OPEN_TEXT_IN_APP] = enabled }
    }

    suspend fun setHapticFeedbackEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.HAPTIC_FEEDBACK] = enabled }
    }

    suspend fun setAnimationsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.ANIMATIONS_ENABLED] = enabled }
    }

    // --- Video Player & Download Queue Updates ---
    suspend fun setResumeVideoPlayback(enabled: Boolean) {
        dataStore.edit { it[Keys.RESUME_VIDEO_PLAYBACK] = enabled }
    }

    suspend fun setAutoplayVideoMobileData(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTOPLAY_VIDEO_MOBILE_DATA] = enabled }
    }

    suspend fun setShowVideoHistory(enabled: Boolean) {
        dataStore.edit { it[Keys.SHOW_VIDEO_HISTORY] = enabled }
    }

    suspend fun setVideoOrientationPreference(orientationPref: String) {
        dataStore.edit { it[Keys.VIDEO_ORIENTATION_PREF] = orientationPref }
    }

    suspend fun setMaxSimultaneousDownloads(count: Int) {
        dataStore.edit { it[Keys.MAX_SIMULTANEOUS_DOWNLOADS] = count.coerceIn(1, 10) }
    }

    suspend fun resetAllPreferences() {
        legacyHiddenPrefs.edit().putBoolean("show_hidden_files", false).apply()
        com.example.util.LocaleHelper.persistLanguageTagSync(context, "en")
        com.example.widget.WidgetThemePrefsStore.resetSync(context)
        vaultManager.setBiometricsEnabled(false)
        vaultManager.setFingerprintEnabled(false)
        vaultManager.setFaceEnabled(false)
        vaultManager.setAppLockEnabled(false)
        vaultManager.setAuthMethod(AppLockAuthMethod.PIN)
        vaultManager.setAutoLockTimeoutMs(60_000L)
        dataStore.edit { it.clear() }
        com.example.widget.LinkUpWidgetTheme.refreshAllAppWidgets(context)
    }

    // --- Real Device Computations ---

    suspend fun calculateCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        var total = 0L
        val dirs = listOfNotNull(
            context.cacheDir,
            context.codeCacheDir,
            context.externalCacheDir
        ).distinctBy { it.absolutePath }

        for (dir in dirs) {
            if (dir.exists()) {
                dir.walkTopDown().forEach { file ->
                    if (file.isFile) {
                        total += file.length()
                    }
                }
            }
        }
        total
    }

    suspend fun clearAppCacheSafely(): Long = withContext(Dispatchers.IO) {
        var freed = 0L
        val dirs = listOfNotNull(
            context.cacheDir,
            context.codeCacheDir,
            context.externalCacheDir
        ).distinctBy { it.absolutePath }

        for (dir in dirs) {
            if (dir.exists()) {
                dir.listFiles()?.forEach { child ->
                    val childSize = calculateDirOrFileSize(child)
                    val deleted = if (child.isDirectory) child.deleteRecursively() else child.delete()
                    if (deleted) {
                        freed += childSize
                    } else if (child.isDirectory) {
                        freed += deleteChildrenBestEffort(child)
                    }
                }
            }
        }
        freed
    }

    private fun calculateDirOrFileSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun deleteChildrenBestEffort(dir: File): Long {
        var freed = 0L
        dir.listFiles()?.forEach { f ->
            if (f.isDirectory) {
                freed += deleteChildrenBestEffort(f)
                f.delete()
            } else {
                val len = f.length()
                if (f.delete()) freed += len
            }
        }
        return freed
    }

    fun auditDevicePermissions(): DevicePermissionAudit {
        val storagePerm = StoragePermissionHelper.getPermissionStatus(context)
        val storageStatus = when {
            storagePerm.mode == com.example.util.StorageAccessMode.ALL_FILES -> "All Files Granted"
            storagePerm.mode == com.example.util.StorageAccessMode.FULL_MEDIA -> "Media Access Granted"
            storagePerm.mode == com.example.util.StorageAccessMode.PARTIAL_MEDIA -> "Partial Media Access"
            storagePerm.mode == com.example.util.StorageAccessMode.LEGACY_STORAGE -> "Legacy Storage Granted"
            else -> "Permission Needed"
        }

        val bioResult = BiometricAuthHelper.checkAvailability(context)
        val biometricReady = bioResult is BiometricCheckResult.Available
        val biometricStatus = when (bioResult) {
            BiometricCheckResult.Available -> "Hardware Ready"
            is BiometricCheckResult.Unavailable -> {
                if (bioResult.reason.contains("enrolled", ignoreCase = true)) "Not Enrolled"
                else "Unavailable"
            }
        }

        val networkActive = isNetworkConnected()
        val networkStatus = when {
            isWifiConnected() -> "Wi-Fi Connected"
            networkActive -> "Cellular / Metered"
            else -> "Offline"
        }

        val notificationGranted = NotificationHelper.hasNotificationPermission(context)
        val notificationStatus = if (notificationGranted) "Allowed" else "Permission Needed"

        return DevicePermissionAudit(
            storageStatus = storageStatus,
            storageGranted = storagePerm.hasAnyAccess,
            biometricStatus = biometricStatus,
            biometricReady = biometricReady,
            networkStatus = networkStatus,
            networkActive = networkActive,
            notificationStatus = notificationStatus,
            notificationGranted = notificationGranted
        )
    }

    fun isWifiConnected(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } catch (_: Exception) {
            false
        }
    }

    fun isNetworkConnected(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            false
        }
    }

    suspend fun runRealDiagnostics(indexedCount: Int): DiagnosticReport = withContext(Dispatchers.IO) {
        // 1. Storage Check
        val storageRoot = StorageScannerEngine(context).getPrimaryStorageRoot()
        val appFilesDirOk = context.filesDir.exists() && context.filesDir.canWrite()
        val storageOk = appFilesDirOk && (storageRoot.exists() && storageRoot.canRead())

        // 2. Cryptographic Cipher Check (AES-256-GCM roundtrip)
        val cryptoOk = try {
            val keyGen = KeyGenerator.getInstance("AES")
            keyGen.init(256)
            val key = keyGen.generateKey()
            val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val cipherEnc = Cipher.getInstance("AES/GCM/NoPadding")
            cipherEnc.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            val payload = "LinkUpDiagCheck".toByteArray()
            val encrypted = cipherEnc.doFinal(payload)

            val cipherDec = Cipher.getInstance("AES/GCM/NoPadding")
            cipherDec.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            val decrypted = cipherDec.doFinal(encrypted)
            decrypted.contentEquals(payload)
        } catch (_: Exception) {
            false
        }

        // 3. Room Database Integrity Check
        val (dbOk, dbNoteCount) = try {
            val db = AppDatabase.getDatabase(context)
            val dao = db.indexedFileDao()
            val dbIndexedCount = dao.getFileCount() + dao.getFolderCount()
            true to dbIndexedCount
        } catch (_: Exception) {
            false to 0
        }

        // 4. Real RAM stats from ActivityManager
        val ramSummary = try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            if (am != null) {
                am.getMemoryInfo(memInfo)
                val totalMb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
                val availMb = memInfo.availMem / (1024.0 * 1024.0 * 1024.0)
                val usedGb = (totalMb - availMb).coerceAtLeast(0.0)
                "%.1f GB / %.1f GB RAM used".format(usedGb, totalMb)
            } else {
                val rt = Runtime.getRuntime()
                val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
                "${usedMb} MB JVM heap used"
            }
        } catch (_: Exception) {
            "RAM check unavailable"
        }

        val allOk = storageOk && cryptoOk && dbOk
        val effectiveCount = maxOf(indexedCount, dbNoteCount)
        val summary = buildString {
            append(if (allOk) "Diagnostics Passed: " else "Diagnostics Warning: ")
            append("Storage ${if (storageOk) "OK" else "Restricted"}, ")
            append("AES-256-GCM ${if (cryptoOk) "OK" else "Error"}, ")
            append("Room Index ${if (dbOk) "OK ($effectiveCount items)" else "Error"}, ")
            append(ramSummary)
            append(".")
        }

        DiagnosticReport(
            allPassed = allOk,
            storageOk = storageOk,
            cryptoOk = cryptoOk,
            databaseOk = dbOk,
            ramSummary = ramSummary,
            summaryText = summary
        )
    }

    private fun parseStringList(rawJson: String): List<String> {
        return try {
            val arr = JSONArray(rawJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
