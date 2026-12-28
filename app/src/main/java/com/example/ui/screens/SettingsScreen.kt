package com.example.ui.screens

import com.example.data.firebase.signOutFirebase
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.AppSettings
import com.example.data.local.DevicePermissionAudit
import com.example.data.local.DiagnosticReport
import com.example.data.local.VaultManager
import com.example.data.model.FileCategory
import com.example.data.model.StorageDashboardStats
import com.example.data.model.StorageDevice
import com.example.data.model.StorageScanState
import com.example.ui.screens.account.AccountProfilePage
import com.example.ui.screens.settings.AboutSettingsPage
import com.example.ui.screens.settings.AppearanceSettingsPage
import com.example.ui.screens.settings.DataStorageSettingsPage
import com.example.ui.screens.settings.HelpSupportSettingsPage
import com.example.ui.screens.settings.HomeShortcutsSettingsPage
import com.example.ui.screens.settings.LanguageSettingsPage
import com.example.ui.screens.settings.NotificationsSettingsPage
import com.example.ui.screens.settings.PrivacySecuritySettingsPage
import com.example.ui.screens.settings.SettingsSubPage
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.DarkPrimaryBackground
import com.example.ui.viewmodel.FileSortBy
import com.example.ui.viewmodel.ViewMode
import com.example.util.LocalAppPreferences

@Composable
fun SettingsScreen(
    currentTheme: AppThemeMode,
    isBiometricsEnabled: Boolean,
    isAppLockEnabled: Boolean,
    onThemeChange: (AppThemeMode) -> Unit,
    onToggleBiometrics: (Boolean) -> Unit,
    onToggleAppLock: (Boolean) -> Unit,
    onOpenVaultPinChange: () -> Unit,
    onCleanCache: () -> Unit,
    onOpenPremium: () -> Unit,
    onOpenAccountProfile: () -> Unit = onOpenPremium,
    onOpenNotifications: () -> Unit = {},
    onOpenStorageAnalyzer: () -> Unit = {},
    onOpenCleaner: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    vaultManager: VaultManager? = null,
    storageDevices: List<StorageDevice> = emptyList(),
    authManager: com.example.data.local.AuthManager? = null,
    onOpenLogin: () -> Unit = {},
    onOpenSignUp: () -> Unit = {},
    onLogout: () -> Unit = {},
    onOpenIntro: () -> Unit = {},
    onOpenWhatsNew: () -> Unit = {},
    modifier: Modifier = Modifier,
    appSettings: AppSettings = AppSettings(),
    cacheSizeBytes: Long = 0L,
    permissionAudit: DevicePermissionAudit? = null,
    dashboardStats: StorageDashboardStats = StorageDashboardStats(),
    scanState: StorageScanState = StorageScanState(),
    categoryBreakdown: Map<FileCategory, Long> = emptyMap(),
    externalAccountsCount: Int = 0,
    isPinSet: Boolean = vaultManager?.isPinSet() ?: false,
    onAccentColorChange: (Long) -> Unit = {},
    onToggleFrostedGlass: (Boolean) -> Unit = {},
    onToggleAnimatedWaves: (Boolean) -> Unit = {},
    onFontScaleChange: (Float) -> Unit = {},
    onToggleAnimations: (Boolean) -> Unit = {},
    onLanguageChange: (String) -> Unit = {},
    onToggle24HourTime: (Boolean) -> Unit = {},
    onDateFormatChange: (String) -> Unit = {},
    onDefaultOpenLocationChange: (String) -> Unit = {},
    onViewModeChange: (ViewMode) -> Unit = {},
    onSortChange: (FileSortBy, Boolean) -> Unit = { _, _ -> },
    onToggleFolderFirst: (Boolean) -> Unit = {},
    onToggleShowHidden: (Boolean) -> Unit = {},
    onToggleShowExtensions: (Boolean) -> Unit = {},
    onToggleDisplaySizes: (Boolean) -> Unit = {},
    onToggleConfirmDelete: (Boolean) -> Unit = {},
    onToggleAutoScanStartup: (Boolean) -> Unit = {},
    onToggleBackgroundScan: (Boolean) -> Unit = {},
    onManualRescan: () -> Unit = {},
    onDefaultDownloadPathChange: (String) -> Unit = {},
    onToggleWifiOnlyTransfers: (Boolean) -> Unit = {},
    onToggleCompressBeforeShare: (Boolean) -> Unit = {},
    onDefaultHomeTabChange: (Int) -> Unit = {},
    onToggleTrackRecentFiles: (Boolean) -> Unit = {},
    onToggleOpenTextInApp: (Boolean) -> Unit = {},
    onToggleHapticFeedback: (Boolean) -> Unit = {},
    onClearSearchHistory: () -> Unit = {},
    onResetOnboarding: () -> Unit = {},
    onResetAllPreferences: () -> Unit = {},
    onCleanCacheAndMeasure: (suspend () -> Long)? = null,
    onTogglePrivateVaultEnabled: (Boolean) -> Unit = {},
    onToggleStealthMode: (Boolean) -> Unit = {},
    onToggleIncognitoBrowsing: (Boolean) -> Unit = {},
    onAutoLockTimeoutChange: (Long) -> Unit = {},
    onChangePin: (currentPin: String, newPin: String) -> Boolean = { _, _ -> false },
    onSelectAppLockMethod: (com.example.data.local.AppLockAuthMethod) -> Unit = {},
    onChangeAppLockCredential: (com.example.data.local.AppLockAuthMethod, String, String) -> Boolean = { _, _, _ -> false },
    onVerifyAppLockCredential: (String) -> Boolean = { false },
    onToggleFingerprint: (Boolean) -> Unit = {},
    onToggleFace: (Boolean) -> Unit = {},
    onRequestStoragePermission: () -> Unit = {},
    onToggleTwoFactor: (Boolean) -> Unit = {},
    onToggleNotificationsMaster: (Boolean) -> Unit = {},
    onToggleNotifyTasks: (Boolean) -> Unit = {},
    onToggleNotifyTransfers: (Boolean) -> Unit = {},
    onToggleNotifyRemoteShare: (Boolean) -> Unit = {},
    onToggleNotifyLowStorage: (Boolean) -> Unit = {},
    onToggleNotifySubscription: (Boolean) -> Unit = {},
    onToggleNotifyAppUpdates: (Boolean) -> Unit = {},
    onToggleNotifySecurity: (Boolean) -> Unit = {},
    onToggleNotifyJunk: (Boolean) -> Unit = {},
    onToggleNotifySound: (Boolean) -> Unit = {},
    onToggleNotifyVibrate: (Boolean) -> Unit = {},
    onSelectNotificationSoundId: (String) -> Unit = {},
    onSendTestNotification: () -> Unit = {},
    onPermissionUpdated: () -> Unit = {},
    onRunDiagnostics: (suspend () -> DiagnosticReport)? = null,
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    activeSubPage: SettingsSubPage? = null,
    onSelectSubPage: ((SettingsSubPage?) -> Unit)? = null,
    onSubPageChanged: (Boolean) -> Unit = {},
    requestedSubPage: SettingsSubPage? = null,
    onRequestedSubPageConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDark = com.example.ui.theme.LocalIsDarkTheme.current
    val primaryAccent = LocalAppPreferences.current.accentColor
    val currentUser = authManager?.currentUser?.collectAsState()?.value
    val entitlementVersion by VaultManager.entitlementVersion.collectAsState()
    val isVipActive = remember(vaultManager, entitlementVersion) {
        vaultManager?.isVipActive() == true
    }

    val displayFullName = currentUser?.fullName ?: stringResource(R.string.settings_guest_user)
    val displayUsername = currentUser?.let { "@${it.username}" } ?: stringResource(R.string.settings_tap_sign_in)
    val avatarInitials = remember(currentUser?.fullName) {
        currentUser?.fullName?.trim()
            ?.split(" ")
            ?.filter { it.isNotBlank() }
            ?.take(2)
            ?.joinToString("") { it.first().uppercase() }
            ?.ifBlank { "LU" }
            ?: "GU"
    }

    var localSubPage by remember { mutableStateOf<SettingsSubPage?>(null) }
    val currentSubPage = if (onSelectSubPage != null) activeSubPage else localSubPage
    val navigateToSubPage: (SettingsSubPage?) -> Unit = { target ->
        if (onSelectSubPage != null) {
            onSelectSubPage(target)
        } else {
            localSubPage = target
            onSubPageChanged(target != null)
        }
    }
    var showLogoutDialog by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(requestedSubPage) {
        if (requestedSubPage != null) {
            navigateToSubPage(requestedSubPage)
            onRequestedSubPageConsumed()
        }
    }

    // Intercept back press when inside a settings sub-page to smoothly return to the main Settings list
    BackHandler(enabled = currentSubPage != null) {
        navigateToSubPage(null)
    }

    AnimatedContent(
        targetState = currentSubPage,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "settings_page_transition"
    ) { subPage ->
        when (subPage) {
            SettingsSubPage.ACCOUNT -> {
                AccountProfilePage(
                    vaultManager = vaultManager ?: VaultManager(context),
                    storageDevices = storageDevices,
                    categoryBreakdown = categoryBreakdown,
                    onCleanCache = onCleanCache,
                    onOpenStorageAnalyzer = onOpenStorageAnalyzer,
                    onOpenPremium = onOpenPremium,
                    authManager = authManager,
                    onOpenLogin = onOpenLogin,
                    onOpenSignUp = onOpenSignUp,
                    onLogout = onLogout,
                    onBack = { navigateToSubPage(null) },
                    onShowMessage = onShowMessage,
                    twoFactorEnabled = appSettings.twoFactorEnabled,
                    onToggleTwoFactor = onToggleTwoFactor,
                    connectedExternalCount = externalAccountsCount
                )
            }

            SettingsSubPage.PRIVACY_SECURITY -> {
                PrivacySecuritySettingsPage(
                    isBiometricsEnabled = isBiometricsEnabled,
                    isAppLockEnabled = isAppLockEnabled,
                    onToggleBiometrics = onToggleBiometrics,
                    onToggleAppLock = onToggleAppLock,
                    onOpenVault = onOpenVaultPinChange,
                    onBack = { navigateToSubPage(null) },
                    onShowMessage = onShowMessage,
                    appSettings = appSettings,
                    permissionAudit = permissionAudit,
                    isPinSet = isPinSet,
                    onTogglePrivateVaultEnabled = onTogglePrivateVaultEnabled,
                    onToggleStealthMode = onToggleStealthMode,
                    onToggleIncognitoBrowsing = onToggleIncognitoBrowsing,
                    onAutoLockTimeoutChange = onAutoLockTimeoutChange,
                    onChangePin = onChangePin,
                    onSelectAppLockMethod = onSelectAppLockMethod,
                    onChangeAppLockCredential = onChangeAppLockCredential,
                    onVerifyAppLockCredential = onVerifyAppLockCredential,
                    onToggleFingerprint = onToggleFingerprint,
                    onToggleFace = onToggleFace,
                    onRequestStoragePermission = onRequestStoragePermission
                )
            }

            SettingsSubPage.NOTIFICATIONS -> {
                NotificationsSettingsPage(
                    onBack = { navigateToSubPage(null) },
                    onShowMessage = onShowMessage,
                    appSettings = appSettings,
                    onToggleMaster = onToggleNotificationsMaster,
                    onToggleTasks = onToggleNotifyTasks,
                    onToggleFileTransfers = onToggleNotifyTransfers,
                    onToggleRemoteShare = onToggleNotifyRemoteShare,
                    onToggleLowStorage = onToggleNotifyLowStorage,
                    onToggleSubscription = onToggleNotifySubscription,
                    onToggleAppUpdates = onToggleNotifyAppUpdates,
                    onToggleSecurityAlerts = onToggleNotifySecurity,
                    onToggleJunkSuggestions = onToggleNotifyJunk,
                    onToggleSound = onToggleNotifySound,
                    onToggleVibrate = onToggleNotifyVibrate,
                    onSelectSoundId = onSelectNotificationSoundId,
                    onSendTestNotification = onSendTestNotification,
                    onPermissionUpdated = onPermissionUpdated
                )
            }

            SettingsSubPage.APPEARANCE -> {
                AppearanceSettingsPage(
                    currentTheme = currentTheme,
                    onThemeChange = onThemeChange,
                    onBack = { navigateToSubPage(null) },
                    onShowMessage = onShowMessage,
                    appSettings = appSettings,
                    onAccentColorChange = onAccentColorChange,
                    onToggleFrostedGlass = onToggleFrostedGlass,
                    onToggleAnimatedWaves = onToggleAnimatedWaves,
                    onFontScaleChange = onFontScaleChange,
                    onToggleAnimations = onToggleAnimations,
                    isVipActive = isVipActive,
                    onOpenPremium = onOpenPremium
                )
            }

            SettingsSubPage.DATA_STORAGE -> {
                DataStorageSettingsPage(
                    onCleanCache = onCleanCache,
                    onOpenStorageAnalyzer = onOpenStorageAnalyzer,
                    onOpenCleaner = onOpenCleaner,
                    onBack = { navigateToSubPage(null) },
                    onShowMessage = onShowMessage,
                    appSettings = appSettings,
                    storageDevices = storageDevices,
                    cacheSizeBytes = cacheSizeBytes,
                    dashboardStats = dashboardStats,
                    scanState = scanState,
                    onCleanCacheAndMeasure = onCleanCacheAndMeasure,
                    onDefaultDownloadPathChange = onDefaultDownloadPathChange,
                    onToggleWifiOnlyTransfers = onToggleWifiOnlyTransfers,
                    onToggleCompressBeforeShare = onToggleCompressBeforeShare,
                    onDefaultOpenLocationChange = onDefaultOpenLocationChange,
                    onViewModeChange = onViewModeChange,
                    onSortChange = onSortChange,
                    onToggleFolderFirst = onToggleFolderFirst,
                    onToggleShowHidden = onToggleShowHidden,
                    onToggleShowExtensions = onToggleShowExtensions,
                    onToggleDisplaySizes = onToggleDisplaySizes,
                    onToggleConfirmDelete = onToggleConfirmDelete,
                    onToggleAutoScanStartup = onToggleAutoScanStartup,
                    onToggleBackgroundScan = onToggleBackgroundScan,
                    onManualRescan = onManualRescan,
                    onDefaultHomeTabChange = onDefaultHomeTabChange,
                    onToggleTrackRecentFiles = onToggleTrackRecentFiles,
                    onToggleOpenTextInApp = onToggleOpenTextInApp,
                    onToggleHapticFeedback = onToggleHapticFeedback,
                    onClearSearchHistory = onClearSearchHistory,
                    onResetOnboarding = onResetOnboarding,
                    onResetAllPreferences = onResetAllPreferences
                )
            }

            SettingsSubPage.HOME_SHORTCUTS -> {
                HomeShortcutsSettingsPage(
                    onBack = { navigateToSubPage(null) },
                    onShowMessage = onShowMessage
                )
            }

            SettingsSubPage.LANGUAGE -> {
                LanguageSettingsPage(
                    onBack = { navigateToSubPage(null) },
                    onShowMessage = onShowMessage,
                    appSettings = appSettings,
                    onLanguageChange = onLanguageChange,
                    onToggle24HourTime = onToggle24HourTime,
                    onDateFormatChange = onDateFormatChange
                )
            }

            SettingsSubPage.HELP_SUPPORT -> {
                HelpSupportSettingsPage(
                    onBack = { navigateToSubPage(null) },
                    onShowMessage = onShowMessage,
                    onRunDiagnostics = onRunDiagnostics
                )
            }

            SettingsSubPage.ABOUT -> {
                AboutSettingsPage(
                    onOpenIntro = onOpenIntro,
                    onOpenWhatsNew = onOpenWhatsNew,
                    onBack = { navigateToSubPage(null) },
                    onShowMessage = onShowMessage
                )
            }

            null -> {
                val isSearching = externalSearchQuery.isNotBlank()
                val matchesProfile = !isSearching || UnifiedSearchMatcher.matchesAnyField(
                    externalSearchQuery,
                    displayFullName,
                    displayUsername,
                    "Profile",
                    "Account"
                )
                val settingsRows = listOf(
                    Triple(
                        Triple(stringResource(R.string.settings_row_account), stringResource(R.string.settings_row_account_desc), Icons.Default.Person),
                        Color(0xFF0284C7) to "setting_row_account",
                        SettingsSubPage.ACCOUNT
                    ),
                    Triple(
                        Triple(stringResource(R.string.settings_row_privacy), stringResource(R.string.settings_row_privacy_desc), Icons.Default.Security),
                        Color(0xFF0D9488) to "setting_row_privacy_security",
                        SettingsSubPage.PRIVACY_SECURITY
                    ),
                    Triple(
                        Triple(stringResource(R.string.settings_row_notifications), stringResource(R.string.settings_row_notifications_desc), Icons.Default.Notifications),
                        Color(0xFF8B5CF6) to "setting_row_notifications",
                        SettingsSubPage.NOTIFICATIONS
                    ),
                    Triple(
                        Triple(stringResource(R.string.settings_row_appearance), stringResource(R.string.settings_row_appearance_desc), Icons.Default.Palette),
                        Color(0xFFF59E0B) to "setting_row_appearance",
                        SettingsSubPage.APPEARANCE
                    ),
                    Triple(
                        Triple(stringResource(R.string.settings_row_data_storage), stringResource(R.string.settings_row_data_storage_desc), Icons.Default.Storage),
                        Color(0xFF0284C7) to "setting_row_data_storage",
                        SettingsSubPage.DATA_STORAGE
                    ),
                    Triple(
                        Triple(stringResource(R.string.settings_row_home_shortcuts), stringResource(R.string.settings_row_home_shortcuts_desc), Icons.Default.AddToHomeScreen),
                        Color(0xFF10B981) to "setting_row_home_shortcuts",
                        SettingsSubPage.HOME_SHORTCUTS
                    ),
                    Triple(
                        Triple(stringResource(R.string.settings_row_language), stringResource(R.string.settings_row_language_desc), Icons.Default.Language),
                        Color(0xFF0D9488) to "setting_row_language",
                        SettingsSubPage.LANGUAGE
                    ),
                    Triple(
                        Triple(stringResource(R.string.settings_row_help), stringResource(R.string.settings_row_help_desc), Icons.Default.HelpOutline),
                        Color(0xFF10B981) to "setting_row_help_support",
                        SettingsSubPage.HELP_SUPPORT
                    ),
                    Triple(
                        Triple(
                            stringResource(R.string.settings_row_about),
                            stringResource(R.string.settings_row_about_desc, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                            Icons.Default.Info
                        ),
                        Color(0xFF64748B) to "setting_row_about",
                        SettingsSubPage.ABOUT
                    )
                )
                val matchingRows = if (!isSearching) settingsRows else settingsRows.filter { (info, _, _) ->
                    UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, info.first, info.second)
                }
                val isSignedIn = currentUser != null
                val authLabel = if (isSignedIn) stringResource(R.string.settings_logout) else stringResource(R.string.settings_sign_in)
                val matchesAuth = !isSearching || UnifiedSearchMatcher.matchesQuery(authLabel, externalSearchQuery)

                LazyColumn(
                    modifier = modifier
                        .fillMaxSize()
                        .testTag("settings_screen"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // A. Header
                    item {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(R.string.settings_title),
                                fontSize = 28.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                letterSpacing = (-0.5).sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.settings_subtitle),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (isSearching && !matchesProfile && matchingRows.isEmpty() && !matchesAuth) {
                        item {
                            UnifiedSearchEmptyState(
                                query = externalSearchQuery,
                                onClearSearch = onClearExternalSearch,
                                testTag = "settings_search_empty_state"
                            )
                        }
                    }

                    // B. User Profile Card -> Opens Account & Profile separate page
                    if (matchesProfile) {
                        item {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                                ),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        0.5.dp,
                                        if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.6f) else Color(0xFFD4E9F8),
                                        RoundedCornerShape(16.dp)
                                    )
                                    .clickable { navigateToSubPage(SettingsSubPage.ACCOUNT) }
                                    .testTag("settings_profile_card")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(Brush.linearGradient(listOf(primaryAccent, Color(0xFF0D9488)))),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(avatarInitials, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    }

                                    Spacer(modifier = Modifier.width(14.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = displayFullName,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = displayUsername,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Icon(
                                        imageVector = Icons.Default.ChevronRight,
                                        contentDescription = stringResource(R.string.settings_profile_details_desc),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    // C. Settings Features List -> Each opens its own dedicated separate page
                    if (matchingRows.isNotEmpty()) {
                        item {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                                ),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        0.5.dp,
                                        if (com.example.ui.theme.LocalIsGoldenTheme.current) com.example.ui.theme.GoldenDivider else if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.6f) else Color(0xFFD4E9F8),
                                        RoundedCornerShape(16.dp)
                                    )
                            ) {
                                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                    matchingRows.forEach { (info, meta, targetSubPage) ->
                                        SettingItemRow(
                                            title = info.first,
                                            desc = info.second,
                                            icon = info.third,
                                            iconColor = meta.first,
                                            tagKey = meta.second,
                                            onClick = { navigateToSubPage(targetSubPage) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // D. Log Out / Sign In row
                    if (matchesAuth) {
                        item {
                            val rowTint = if (isSignedIn) Color(0xFFEF4444) else primaryAccent
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.75f else 0.85f)
                                ),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        0.5.dp,
                                        rowTint.copy(alpha = 0.3f),
                                        RoundedCornerShape(16.dp)
                                    )
                                    .clickable {
                                        if (isSignedIn) {
                                            showLogoutDialog = true
                                        } else {
                                            onOpenLogin()
                                        }
                                    }
                                    .testTag("settings_logout_row")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(rowTint.copy(alpha = 0.15f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isSignedIn) Icons.Default.ExitToApp else Icons.AutoMirrored.Filled.Login,
                                            contentDescription = authLabel,
                                            tint = rowTint,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(14.dp))

                                    Text(
                                        text = authLabel,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = rowTint,
                                        modifier = Modifier.weight(1f)
                                    )

                                    Icon(
                                        imageVector = Icons.Default.ChevronRight,
                                        contentDescription = null,
                                        tint = rowTint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Logout Confirmation Dialog
    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text(stringResource(R.string.settings_logout), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.settings_logout_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutDialog = false
                        coroutineScope.launch {
                            signOutFirebase(context, coroutineScope)
                            authManager?.logout()
                            onLogout()
                            onShowMessage(context.getString(R.string.settings_logged_out_msg))
                        }
                    },
                    modifier = Modifier.testTag("confirm_logout_button")
                ) {
                    Text(stringResource(R.string.settings_logout), color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun SettingItemRow(
    title: String,
    desc: String,
    icon: ImageVector,
    iconColor: Color = Color(0xFF0284C7),
    tagKey: String = "setting_row_${title.lowercase().replace(" ", "_").replace("&_", "")}",
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp)
            .testTag(tagKey),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(iconColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = desc,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(16.dp)
        )
    }
}
