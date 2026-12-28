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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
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
    private val vaultManager: VaultManager = VaultManager(context),
    initialAccountId: String? = null
) {

    companion object {
        const val DEFAULT_ACCOUNT_SCOPE = "default"

        fun sanitizeAccountScope(userId: String?): String {
            val cleaned = userId?.trim()?.takeIf { it.isNotEmpty() } ?: return DEFAULT_ACCOUNT_SCOPE
            return "acct_" + cleaned.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        }
    }

    private val dataStore = context.linkUpSettingsDataStore

    // Mirror to legacy SharedPreferences keys lazily for seamless backward compatibility
    private val legacyHiddenPrefs by lazy {
        context.getSharedPreferences("linkup_preferences", Context.MODE_PRIVATE)
    }
    private val defaultDownloadDir: String by lazy {
        LinkupStorageManager.getSubfolder(context, LinkupFolderCategory.DOWNLOADED).absolutePath
    }

    private val activeAccountScopeFlow = MutableStateFlow(sanitizeAccountScope(initialAccountId))

    fun getActiveAccountScope(): String = activeAccountScopeFlow.value

    fun setActiveAccountId(userId: String?): Boolean {
        val nextScope = sanitizeAccountScope(userId)
        val changed = activeAccountScopeFlow.value != nextScope
        if (changed) {
            activeAccountScopeFlow.value = nextScope
        }
        return changed
    }

    private class ScopedKeys(scope: String) {
        private val prefix = if (scope == DEFAULT_ACCOUNT_SCOPE) "" else "${scope}_"
        private fun key(name: String): String = prefix + name

        val THEME_MODE = stringPreferencesKey(key("theme_mode"))
        val ACCENT_COLOR = longPreferencesKey(key("accent_color_argb"))
        val FROSTED_GLASS = booleanPreferencesKey(key("frosted_glass_enabled"))
        val ANIMATED_WAVES = booleanPreferencesKey(key("animated_waves_enabled"))
        val FONT_SCALE = floatPreferencesKey(key("font_scale"))

        val LANGUAGE_TAG = stringPreferencesKey(key("language_tag"))
        val IS_24_HOUR = booleanPreferencesKey(key("is_24_hour_time"))
        val DATE_FORMAT = stringPreferencesKey(key("date_format_pattern"))

        val DEFAULT_OPEN_LOCATION = stringPreferencesKey(key("default_open_location"))
        val VIEW_MODE = stringPreferencesKey(key("view_mode"))
        val SORT_BY = stringPreferencesKey(key("sort_by"))
        val SORT_ASCENDING = booleanPreferencesKey(key("sort_ascending"))
        val FOLDER_FIRST = booleanPreferencesKey(key("folder_first_sorting"))
        val SHOW_HIDDEN_FILES = booleanPreferencesKey(key("show_hidden_files"))
        val SHOW_EXTENSIONS = booleanPreferencesKey(key("show_file_extensions"))
        val DISPLAY_SIZES = booleanPreferencesKey(key("display_file_sizes"))
        val CONFIRM_DELETE = booleanPreferencesKey(key("confirm_before_delete"))

        val AUTO_SCAN_STARTUP = booleanPreferencesKey(key("auto_scan_startup"))
        val BACKGROUND_SCAN = booleanPreferencesKey(key("background_scan_enabled"))
        val DEFAULT_DOWNLOAD_PATH = stringPreferencesKey(key("default_download_path"))
        val WIFI_ONLY_TRANSFERS = booleanPreferencesKey(key("wifi_only_transfers"))
        val COMPRESS_BEFORE_SHARE = booleanPreferencesKey(key("compress_before_share"))
        val SEARCH_HISTORY = stringPreferencesKey(key("search_history_json"))

        val PRIVATE_VAULT_ENABLED = booleanPreferencesKey(key("private_vault_enabled"))
        val BIOMETRICS_ENABLED = booleanPreferencesKey(key("biometrics_enabled"))
        val FINGERPRINT_ENABLED = booleanPreferencesKey(key("fingerprint_enabled"))
        val FACE_ENABLED = booleanPreferencesKey(key("face_enabled"))
        val APP_LOCK_ENABLED = booleanPreferencesKey(key("app_lock_enabled"))
        val APP_LOCK_AUTH_METHOD = stringPreferencesKey(key("app_lock_auth_method"))
        val AUTO_LOCK_TIMEOUT = longPreferencesKey(key("auto_lock_timeout_ms"))
        val STEALTH_MODE = booleanPreferencesKey(key("stealth_privacy_mode"))
        val INCOGNITO_BROWSING = booleanPreferencesKey(key("incognito_browsing"))
        val TWO_FACTOR_ENABLED = booleanPreferencesKey(key("two_factor_enabled"))

        val NOTIFICATIONS_ENABLED = booleanPreferencesKey(key("notifications_enabled"))
        val NOTIFY_TASKS = booleanPreferencesKey(key("notify_tasks"))
        val NOTIFY_TRANSFERS = booleanPreferencesKey(key("notify_file_transfers"))
        val NOTIFY_REMOTE_SHARE = booleanPreferencesKey(key("notify_remote_share"))
        val NOTIFY_LOW_STORAGE = booleanPreferencesKey(key("notify_low_storage"))
        val NOTIFY_SUBSCRIPTION = booleanPreferencesKey(key("notify_subscription"))
        val NOTIFY_APP_UPDATES = booleanPreferencesKey(key("notify_app_updates"))
        val NOTIFY_SECURITY = booleanPreferencesKey(key("notify_security_alerts"))
        val NOTIFY_JUNK = booleanPreferencesKey(key("notify_junk_suggestions"))
        val NOTIFY_SOUND = booleanPreferencesKey(key("notify_sound_enabled"))
        val NOTIFY_VIBRATE = booleanPreferencesKey(key("notify_vibrate_enabled"))
        val NOTIFY_SOUND_ID = stringPreferencesKey(key("notify_sound_id"))

        val DEFAULT_HOME_TAB = intPreferencesKey(key("default_home_tab"))
        val TRACK_RECENT_FILES = booleanPreferencesKey(key("track_recent_files"))
        val OPEN_TEXT_IN_APP = booleanPreferencesKey(key("open_text_files_in_app"))
        val HAPTIC_FEEDBACK = booleanPreferencesKey(key("haptic_feedback_enabled"))
        val ANIMATIONS_ENABLED = booleanPreferencesKey(key("animations_enabled"))

        val RESUME_VIDEO_PLAYBACK = booleanPreferencesKey(key("resume_video_playback"))
        val AUTOPLAY_VIDEO_MOBILE_DATA = booleanPreferencesKey(key("autoplay_video_mobile_data"))
        val SHOW_VIDEO_HISTORY = booleanPreferencesKey(key("show_video_history"))
        val VIDEO_ORIENTATION_PREF = stringPreferencesKey(key("video_orientation_pref"))
        val MAX_SIMULTANEOUS_DOWNLOADS = intPreferencesKey(key("max_simultaneous_downloads"))

        val allKeys: Set<Preferences.Key<*>> = setOf(
            THEME_MODE, ACCENT_COLOR, FROSTED_GLASS, ANIMATED_WAVES, FONT_SCALE,
            LANGUAGE_TAG, IS_24_HOUR, DATE_FORMAT,
            DEFAULT_OPEN_LOCATION, VIEW_MODE, SORT_BY, SORT_ASCENDING, FOLDER_FIRST,
            SHOW_HIDDEN_FILES, SHOW_EXTENSIONS, DISPLAY_SIZES, CONFIRM_DELETE,
            AUTO_SCAN_STARTUP, BACKGROUND_SCAN, DEFAULT_DOWNLOAD_PATH, WIFI_ONLY_TRANSFERS,
            COMPRESS_BEFORE_SHARE, SEARCH_HISTORY,
            PRIVATE_VAULT_ENABLED, BIOMETRICS_ENABLED, FINGERPRINT_ENABLED, FACE_ENABLED,
            APP_LOCK_ENABLED, APP_LOCK_AUTH_METHOD, AUTO_LOCK_TIMEOUT, STEALTH_MODE,
            INCOGNITO_BROWSING, TWO_FACTOR_ENABLED,
            NOTIFICATIONS_ENABLED, NOTIFY_TASKS, NOTIFY_TRANSFERS, NOTIFY_REMOTE_SHARE,
            NOTIFY_LOW_STORAGE, NOTIFY_SUBSCRIPTION, NOTIFY_APP_UPDATES, NOTIFY_SECURITY,
            NOTIFY_JUNK, NOTIFY_SOUND, NOTIFY_VIBRATE, NOTIFY_SOUND_ID,
            DEFAULT_HOME_TAB, TRACK_RECENT_FILES, OPEN_TEXT_IN_APP, HAPTIC_FEEDBACK,
            ANIMATIONS_ENABLED, RESUME_VIDEO_PLAYBACK, AUTOPLAY_VIDEO_MOBILE_DATA,
            SHOW_VIDEO_HISTORY, VIDEO_ORIENTATION_PREF, MAX_SIMULTANEOUS_DOWNLOADS
        )
    }

    private fun currentKeys(): ScopedKeys = ScopedKeys(activeAccountScopeFlow.value)

    @OptIn(ExperimentalCoroutinesApi::class)
    val settingsFlow: Flow<AppSettings> = activeAccountScopeFlow.flatMapLatest { scope ->
        dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .map { prefs -> mapPreferences(prefs, scope) }
    }

    suspend fun getSnapshot(): AppSettings = settingsFlow.first()

    private fun syncNotificationMirror(settings: AppSettings) {
        NotificationHelper.saveMirroredSettings(
            context = context,
            notificationsEnabled = settings.notificationsEnabled,
            notifyTasks = settings.notifyTasks,
            notificationSoundEnabled = settings.notificationSoundEnabled,
            notificationVibrateEnabled = settings.notificationVibrateEnabled,
            notificationSoundId = settings.notificationSoundId,
            notifyAppUpdates = settings.notifyAppUpdates
        )
    }

    private fun mapPreferences(prefs: Preferences, scope: String): AppSettings {
        val k = ScopedKeys(scope)
        val isDefaultScope = scope == DEFAULT_ACCOUNT_SCOPE

        val themeName = prefs[k.THEME_MODE] ?: AppThemeMode.BLACK.name
        val storedThemeMode = runCatching { AppThemeMode.valueOf(themeName) }.getOrDefault(AppThemeMode.BLACK)
        val themeMode = if (storedThemeMode == AppThemeMode.GOLDEN && !vaultManager.isVipActive()) {
            AppThemeMode.BLACK
        } else {
            storedThemeMode
        }

        val viewModeName = prefs[k.VIEW_MODE] ?: ViewMode.LIST.name
        val viewMode = runCatching { ViewMode.valueOf(viewModeName) }.getOrDefault(ViewMode.LIST)

        val sortByName = prefs[k.SORT_BY] ?: FileSortBy.NAME.name
        val sortBy = runCatching { FileSortBy.valueOf(sortByName) }.getOrDefault(FileSortBy.NAME)

        val historyRaw = prefs[k.SEARCH_HISTORY] ?: "[]"
        val searchHistory = parseStringList(historyRaw)

        val defaultHiddenFallback = if (isDefaultScope) {
            legacyHiddenPrefs.getBoolean("show_hidden_files", false)
        } else {
            false
        }

        val accentArgb = prefs[k.ACCENT_COLOR] ?: 0xFF00A8FFL
        val frostedGlass = prefs[k.FROSTED_GLASS] ?: true
        val languageTag = com.example.util.LocaleHelper.normalizeLanguageTag(prefs[k.LANGUAGE_TAG] ?: "en")
        val showHidden = prefs[k.SHOW_HIDDEN_FILES] ?: defaultHiddenFallback

        // Sync runtime mirrors only for the currently active account scope
        if (scope == activeAccountScopeFlow.value) {
            com.example.widget.WidgetThemePrefsStore.saveSync(context, themeMode, accentArgb, frostedGlass)
            com.example.util.LocaleHelper.persistLanguageTagSync(context, languageTag)
            legacyHiddenPrefs.edit().putBoolean("show_hidden_files", showHidden).apply()
        }

        val notificationsEnabled = prefs[k.NOTIFICATIONS_ENABLED] ?: true
        val notifyTasks = prefs[k.NOTIFY_TASKS] ?: true
        val notifySoundEnabled = prefs[k.NOTIFY_SOUND] ?: true
        val notifyVibrateEnabled = prefs[k.NOTIFY_VIBRATE] ?: true
        val notifySoundId = prefs[k.NOTIFY_SOUND_ID] ?: "aurora_ping"

        val mapped = AppSettings(
            themeMode = themeMode,
            accentColorArgb = accentArgb,
            frostedGlassEnabled = frostedGlass,
            animatedWavesEnabled = prefs[k.ANIMATED_WAVES] ?: true,
            fontScale = prefs[k.FONT_SCALE] ?: 1.0f,

            languageTag = languageTag,
            is24HourTime = prefs[k.IS_24_HOUR] ?: true,
            dateFormatPattern = prefs[k.DATE_FORMAT] ?: "YYYY-MM-DD",

            defaultOpenLocation = prefs[k.DEFAULT_OPEN_LOCATION] ?: "",
            viewMode = viewMode,
            sortBy = sortBy,
            sortAscending = prefs[k.SORT_ASCENDING] ?: true,
            folderFirstSorting = prefs[k.FOLDER_FIRST] ?: true,
            showHiddenFiles = showHidden,
            showFileExtensions = prefs[k.SHOW_EXTENSIONS] ?: true,
            displayFileSizes = prefs[k.DISPLAY_SIZES] ?: true,
            confirmBeforeDelete = prefs[k.CONFIRM_DELETE] ?: true,

            autoScanOnStartup = prefs[k.AUTO_SCAN_STARTUP] ?: true,
            backgroundScanEnabled = prefs[k.BACKGROUND_SCAN] ?: true,
            defaultDownloadPath = prefs[k.DEFAULT_DOWNLOAD_PATH]
                ?.takeIf { it.isNotBlank() && !LinkupStorageManager.isLegacyDownloadLinkupPath(it) }
                ?: defaultDownloadDir,
            wifiOnlyTransfers = prefs[k.WIFI_ONLY_TRANSFERS] ?: true,
            compressBeforeShare = prefs[k.COMPRESS_BEFORE_SHARE] ?: true,
            searchHistory = searchHistory,

            privateVaultEnabled = prefs[k.PRIVATE_VAULT_ENABLED] ?: true,
            biometricsEnabled = prefs[k.BIOMETRICS_ENABLED]
                ?: if (isDefaultScope) vaultManager.isBiometricsEnabled() else false,
            fingerprintEnabled = prefs[k.FINGERPRINT_ENABLED]
                ?: if (isDefaultScope) vaultManager.isFingerprintEnabled() else false,
            faceEnabled = prefs[k.FACE_ENABLED]
                ?: if (isDefaultScope) vaultManager.isFaceEnabled() else false,
            appLockEnabled = prefs[k.APP_LOCK_ENABLED]
                ?: if (isDefaultScope) vaultManager.isAppLockEnabled() else false,
            appLockAuthMethod = runCatching {
                val fallback = if (isDefaultScope) vaultManager.getAuthMethod() else AppLockAuthMethod.PIN
                AppLockAuthMethod.valueOf(prefs[k.APP_LOCK_AUTH_METHOD] ?: fallback.name)
            }.getOrDefault(if (isDefaultScope) vaultManager.getAuthMethod() else AppLockAuthMethod.PIN),
            autoLockTimeoutMs = prefs[k.AUTO_LOCK_TIMEOUT]
                ?: if (isDefaultScope) vaultManager.getAutoLockTimeoutMs() else 60_000L,
            stealthPrivacyMode = prefs[k.STEALTH_MODE] ?: false,
            incognitoBrowsing = prefs[k.INCOGNITO_BROWSING] ?: false,
            twoFactorEnabled = prefs[k.TWO_FACTOR_ENABLED] ?: true,

            notificationsEnabled = notificationsEnabled,
            notifyTasks = notifyTasks,
            notifyFileTransfers = prefs[k.NOTIFY_TRANSFERS] ?: true,
            notifyRemoteShare = prefs[k.NOTIFY_REMOTE_SHARE] ?: true,
            notifyLowStorage = prefs[k.NOTIFY_LOW_STORAGE] ?: true,
            notifySubscription = prefs[k.NOTIFY_SUBSCRIPTION] ?: true,
            notifyAppUpdates = prefs[k.NOTIFY_APP_UPDATES] ?: true,
            notifySecurityAlerts = prefs[k.NOTIFY_SECURITY] ?: true,
            notifyJunkSuggestions = prefs[k.NOTIFY_JUNK] ?: false,
            notificationSoundEnabled = notifySoundEnabled,
            notificationVibrateEnabled = notifyVibrateEnabled,
            notificationSoundId = notifySoundId,

            defaultHomeTab = (prefs[k.DEFAULT_HOME_TAB] ?: 2).coerceIn(0, 3),
            trackRecentFiles = prefs[k.TRACK_RECENT_FILES] ?: true,
            openTextFilesInApp = prefs[k.OPEN_TEXT_IN_APP] ?: true,
            hapticFeedbackEnabled = prefs[k.HAPTIC_FEEDBACK] ?: true,
            animationsEnabled = prefs[k.ANIMATIONS_ENABLED] ?: true,

            resumeVideoPlayback = prefs[k.RESUME_VIDEO_PLAYBACK] ?: true,
            autoplayVideoMobileData = prefs[k.AUTOPLAY_VIDEO_MOBILE_DATA] ?: false,
            showVideoHistory = prefs[k.SHOW_VIDEO_HISTORY] ?: true,
            videoOrientationPreference = prefs[k.VIDEO_ORIENTATION_PREF] ?: "AUTO",
            maxSimultaneousDownloads = (prefs[k.MAX_SIMULTANEOUS_DOWNLOADS] ?: 3).coerceIn(1, 10)
        )

        if (scope == activeAccountScopeFlow.value) {
            syncNotificationMirror(mapped)
        }
        return mapped
    }

    // --- Appearance Updates ---
    suspend fun setThemeMode(mode: AppThemeMode) {
        val k = currentKeys()
        val effectiveMode = if (mode == AppThemeMode.GOLDEN && !vaultManager.isVipActive()) {
            AppThemeMode.BLACK
        } else {
            mode
        }
        com.example.widget.WidgetThemePrefsStore.updateThemeModeSync(context, effectiveMode)
        dataStore.edit { it[k.THEME_MODE] = effectiveMode.name }
        com.example.widget.LinkUpWidgetTheme.refreshAllAppWidgets(context)
        com.example.music.MusicPlaybackService.refreshThemeIfActive(context)
    }

    suspend fun setAccentColorArgb(argb: Long) {
        val k = currentKeys()
        com.example.widget.WidgetThemePrefsStore.updateAccentColorSync(context, argb)
        dataStore.edit { it[k.ACCENT_COLOR] = argb }
        com.example.widget.LinkUpWidgetTheme.refreshAllAppWidgets(context)
        com.example.music.MusicPlaybackService.refreshThemeIfActive(context)
    }

    suspend fun setFrostedGlassEnabled(enabled: Boolean) {
        val k = currentKeys()
        com.example.widget.WidgetThemePrefsStore.updateFrostedGlassSync(context, enabled)
        dataStore.edit { it[k.FROSTED_GLASS] = enabled }
        com.example.widget.LinkUpWidgetTheme.refreshAllAppWidgets(context)
        com.example.music.MusicPlaybackService.refreshThemeIfActive(context)
    }

    suspend fun setAnimatedWavesEnabled(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.ANIMATED_WAVES] = enabled }
    }

    suspend fun setFontScale(scale: Float) {
        val k = currentKeys()
        dataStore.edit { it[k.FONT_SCALE] = scale.coerceIn(0.85f, 1.3f) }
    }

    // --- Language & Formatting Updates ---
    suspend fun setLanguageTag(tag: String) {
        val k = currentKeys()
        val normalized = com.example.util.LocaleHelper.normalizeLanguageTag(tag)
        com.example.util.LocaleHelper.persistLanguageTagSync(context, normalized)
        dataStore.edit { it[k.LANGUAGE_TAG] = normalized }
    }

    suspend fun setIs24HourTime(is24Hour: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.IS_24_HOUR] = is24Hour }
    }

    suspend fun setDateFormatPattern(pattern: String) {
        val k = currentKeys()
        dataStore.edit { it[k.DATE_FORMAT] = pattern }
    }

    // --- File Manager Updates ---
    suspend fun setDefaultOpenLocation(path: String) {
        val k = currentKeys()
        dataStore.edit { it[k.DEFAULT_OPEN_LOCATION] = path.trim() }
    }

    suspend fun setViewMode(mode: ViewMode) {
        val k = currentKeys()
        dataStore.edit { it[k.VIEW_MODE] = mode.name }
    }

    suspend fun setSort(sortBy: FileSortBy, ascending: Boolean) {
        val k = currentKeys()
        dataStore.edit {
            it[k.SORT_BY] = sortBy.name
            it[k.SORT_ASCENDING] = ascending
        }
    }

    suspend fun setFolderFirstSorting(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.FOLDER_FIRST] = enabled }
    }

    suspend fun setShowHiddenFiles(enabled: Boolean) {
        val k = currentKeys()
        legacyHiddenPrefs.edit().putBoolean("show_hidden_files", enabled).apply()
        dataStore.edit { it[k.SHOW_HIDDEN_FILES] = enabled }
    }

    suspend fun setShowFileExtensions(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.SHOW_EXTENSIONS] = enabled }
    }

    suspend fun setDisplayFileSizes(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.DISPLAY_SIZES] = enabled }
    }

    suspend fun setConfirmBeforeDelete(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.CONFIRM_DELETE] = enabled }
    }

    // --- Storage & Data Updates ---
    suspend fun setAutoScanOnStartup(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.AUTO_SCAN_STARTUP] = enabled }
    }

    suspend fun setBackgroundScanEnabled(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.BACKGROUND_SCAN] = enabled }
    }

    suspend fun setDefaultDownloadPath(path: String) {
        val k = currentKeys()
        val cleaned = path.trim()
        val resolved = if (cleaned.isBlank() || LinkupStorageManager.isLegacyDownloadLinkupPath(cleaned)) {
            defaultDownloadDir
        } else {
            cleaned
        }
        dataStore.edit { it[k.DEFAULT_DOWNLOAD_PATH] = resolved }
    }

    suspend fun setWifiOnlyTransfers(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.WIFI_ONLY_TRANSFERS] = enabled }
    }

    suspend fun setCompressBeforeShare(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.COMPRESS_BEFORE_SHARE] = enabled }
    }

    suspend fun addSearchQuery(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        val k = currentKeys()
        dataStore.edit { prefs ->
            if (prefs[k.INCOGNITO_BROWSING] == true) return@edit
            val current = parseStringList(prefs[k.SEARCH_HISTORY] ?: "[]").toMutableList()
            current.removeAll { it.equals(clean, ignoreCase = true) }
            current.add(0, clean)
            if (current.size > 12) {
                while (current.size > 12) current.removeAt(current.lastIndex)
            }
            prefs[k.SEARCH_HISTORY] = JSONArray(current).toString()
        }
    }

    suspend fun clearSearchHistory() {
        val k = currentKeys()
        dataStore.edit { it[k.SEARCH_HISTORY] = "[]" }
    }

    // --- Privacy & Security Updates ---
    suspend fun setPrivateVaultEnabled(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.PRIVATE_VAULT_ENABLED] = enabled }
    }

    suspend fun setBiometricsEnabled(enabled: Boolean) {
        val k = currentKeys()
        vaultManager.setBiometricsEnabled(enabled)
        dataStore.edit {
            it[k.BIOMETRICS_ENABLED] = enabled
            it[k.FINGERPRINT_ENABLED] = vaultManager.isFingerprintEnabled()
            it[k.FACE_ENABLED] = vaultManager.isFaceEnabled()
        }
    }

    suspend fun setFingerprintEnabled(enabled: Boolean) {
        val k = currentKeys()
        vaultManager.setFingerprintEnabled(enabled)
        dataStore.edit {
            it[k.FINGERPRINT_ENABLED] = enabled
            it[k.BIOMETRICS_ENABLED] = vaultManager.isBiometricsEnabled()
        }
    }

    suspend fun setFaceEnabled(enabled: Boolean) {
        val k = currentKeys()
        vaultManager.setFaceEnabled(enabled)
        dataStore.edit {
            it[k.FACE_ENABLED] = enabled
            it[k.BIOMETRICS_ENABLED] = vaultManager.isBiometricsEnabled()
        }
    }

    suspend fun setAppLockEnabled(enabled: Boolean) {
        val k = currentKeys()
        vaultManager.setAppLockEnabled(enabled)
        dataStore.edit { it[k.APP_LOCK_ENABLED] = enabled }
    }

    suspend fun setAppLockAuthMethod(method: AppLockAuthMethod) {
        val k = currentKeys()
        vaultManager.setAuthMethod(method)
        dataStore.edit { it[k.APP_LOCK_AUTH_METHOD] = method.name }
    }

    suspend fun setAutoLockTimeoutMs(timeoutMs: Long) {
        val k = currentKeys()
        vaultManager.setAutoLockTimeoutMs(timeoutMs)
        dataStore.edit { it[k.AUTO_LOCK_TIMEOUT] = timeoutMs }
    }

    suspend fun setStealthPrivacyMode(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.STEALTH_MODE] = enabled }
    }

    suspend fun setIncognitoBrowsing(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.INCOGNITO_BROWSING] = enabled }
    }

    suspend fun setTwoFactorEnabled(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.TWO_FACTOR_ENABLED] = enabled }
    }

    // --- Notifications Updates ---
    private fun updateMirrorFromCurrent(block: (NotificationHelper.MirroredNotificationSettings) -> NotificationHelper.MirroredNotificationSettings) {
        val updated = block(NotificationHelper.getMirroredSettings(context))
        NotificationHelper.saveMirroredSettings(
            context = context,
            notificationsEnabled = updated.notificationsEnabled,
            notifyTasks = updated.notifyTasks,
            notificationSoundEnabled = updated.notificationSoundEnabled,
            notificationVibrateEnabled = updated.notificationVibrateEnabled,
            notificationSoundId = updated.notificationSoundId,
            notifyAppUpdates = updated.notifyAppUpdates
        )
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        val k = currentKeys()
        updateMirrorFromCurrent { it.copy(notificationsEnabled = enabled) }
        dataStore.edit { it[k.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setNotifyTasks(enabled: Boolean) {
        val k = currentKeys()
        updateMirrorFromCurrent { it.copy(notifyTasks = enabled) }
        dataStore.edit { it[k.NOTIFY_TASKS] = enabled }
    }

    suspend fun setNotifyFileTransfers(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.NOTIFY_TRANSFERS] = enabled }
    }

    suspend fun setNotifyRemoteShare(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.NOTIFY_REMOTE_SHARE] = enabled }
    }

    suspend fun setNotifyLowStorage(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.NOTIFY_LOW_STORAGE] = enabled }
    }

    suspend fun setNotifySubscription(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.NOTIFY_SUBSCRIPTION] = enabled }
    }

    suspend fun setNotifyAppUpdates(enabled: Boolean) {
        val k = currentKeys()
        updateMirrorFromCurrent { it.copy(notifyAppUpdates = enabled) }
        dataStore.edit { it[k.NOTIFY_APP_UPDATES] = enabled }
    }

    suspend fun setNotifySecurityAlerts(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.NOTIFY_SECURITY] = enabled }
    }

    suspend fun setNotifyJunkSuggestions(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.NOTIFY_JUNK] = enabled }
    }

    suspend fun setNotificationSoundEnabled(enabled: Boolean) {
        val k = currentKeys()
        updateMirrorFromCurrent { it.copy(notificationSoundEnabled = enabled) }
        dataStore.edit { it[k.NOTIFY_SOUND] = enabled }
    }

    suspend fun setNotificationVibrateEnabled(enabled: Boolean) {
        val k = currentKeys()
        updateMirrorFromCurrent { it.copy(notificationVibrateEnabled = enabled) }
        dataStore.edit { it[k.NOTIFY_VIBRATE] = enabled }
    }

    suspend fun setNotificationSoundId(soundId: String) {
        val k = currentKeys()
        updateMirrorFromCurrent { it.copy(notificationSoundId = soundId) }
        dataStore.edit { it[k.NOTIFY_SOUND_ID] = soundId }
    }

    // --- Behavior Updates ---
    suspend fun setDefaultHomeTab(tabIndex: Int) {
        val k = currentKeys()
        dataStore.edit { it[k.DEFAULT_HOME_TAB] = tabIndex.coerceIn(0, 3) }
    }

    suspend fun setTrackRecentFiles(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.TRACK_RECENT_FILES] = enabled }
    }

    suspend fun setOpenTextFilesInApp(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.OPEN_TEXT_IN_APP] = enabled }
    }

    suspend fun setHapticFeedbackEnabled(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.HAPTIC_FEEDBACK] = enabled }
    }

    suspend fun setAnimationsEnabled(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.ANIMATIONS_ENABLED] = enabled }
    }

    // --- Video Player & Download Queue Updates ---
    suspend fun setResumeVideoPlayback(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.RESUME_VIDEO_PLAYBACK] = enabled }
    }

    suspend fun setAutoplayVideoMobileData(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.AUTOPLAY_VIDEO_MOBILE_DATA] = enabled }
    }

    suspend fun setShowVideoHistory(enabled: Boolean) {
        val k = currentKeys()
        dataStore.edit { it[k.SHOW_VIDEO_HISTORY] = enabled }
    }

    suspend fun setVideoOrientationPreference(orientationPref: String) {
        val k = currentKeys()
        dataStore.edit { it[k.VIDEO_ORIENTATION_PREF] = orientationPref }
    }

    suspend fun setMaxSimultaneousDownloads(count: Int) {
        val k = currentKeys()
        dataStore.edit { it[k.MAX_SIMULTANEOUS_DOWNLOADS] = count.coerceIn(1, 10) }
    }

    suspend fun resetAllPreferences() {
        val k = currentKeys()
        legacyHiddenPrefs.edit().putBoolean("show_hidden_files", false).apply()
        com.example.util.LocaleHelper.persistLanguageTagSync(context, "en")
        com.example.widget.WidgetThemePrefsStore.resetSync(context)
        NotificationHelper.saveMirroredSettings(
            context = context,
            notificationsEnabled = true,
            notifyTasks = true,
            notificationSoundEnabled = true,
            notificationVibrateEnabled = true,
            notificationSoundId = "aurora_ping",
            notifyAppUpdates = true
        )
        vaultManager.setBiometricsEnabled(false)
        vaultManager.setFingerprintEnabled(false)
        vaultManager.setFaceEnabled(false)
        vaultManager.setAppLockEnabled(false)
        vaultManager.setAuthMethod(AppLockAuthMethod.PIN)
        vaultManager.setAutoLockTimeoutMs(60_000L)
        dataStore.edit { prefs ->
            k.allKeys.forEach { key -> prefs.remove(key) }
        }
        com.example.widget.LinkUpWidgetTheme.refreshAllAppWidgets(context)
        com.example.music.MusicPlaybackService.refreshThemeIfActive(context)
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
