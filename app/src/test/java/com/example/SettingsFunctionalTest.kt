package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppSettings
import com.example.data.local.AuthBackendTransport
import com.example.data.local.AuthManager
import com.example.data.local.AuthSessionPayload
import com.example.data.local.AuthSessionState
import com.example.data.local.AuthSessionStorage
import com.example.data.local.CodeRequestResult
import com.example.data.local.SettingsRepository
import com.example.data.local.VaultManager
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.ui.theme.AppThemeMode
import com.example.ui.viewmodel.FileSortBy
import com.example.ui.viewmodel.LinkUpViewModel
import com.example.ui.viewmodel.ViewMode
import com.example.util.AppFormatting
import com.example.util.LocaleHelper
import com.example.util.NotificationHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsFunctionalTest {

    @Test
    fun `settings repository persists preferences across separate repository instances and resets cleanly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vaultManager = VaultManager(context)
        val repo1 = SettingsRepository(context, vaultManager)

        repo1.setThemeMode(AppThemeMode.LIGHT)
        repo1.setAccentColorArgb(0xFF10B981L)
        repo1.setFrostedGlassEnabled(false)
        repo1.setAnimatedWavesEnabled(false)
        repo1.setFontScale(1.15f)
        repo1.setLanguageTag("es")
        repo1.setIs24HourTime(false)
        repo1.setDateFormatPattern("DD/MM/YYYY")
        repo1.setDefaultOpenLocation("/storage/emulated/0/Download")
        repo1.setViewMode(ViewMode.GRID)
        repo1.setSort(FileSortBy.SIZE, false)
        repo1.setFolderFirstSorting(false)
        repo1.setShowHiddenFiles(true)
        repo1.setShowFileExtensions(false)
        repo1.setDisplayFileSizes(false)
        repo1.setConfirmBeforeDelete(false)
        repo1.setAutoScanOnStartup(false)
        repo1.setBackgroundScanEnabled(false)
        repo1.setDefaultDownloadPath("/storage/emulated/0/Documents/Out")
        repo1.setWifiOnlyTransfers(false)
        repo1.setCompressBeforeShare(false)
        repo1.setPrivateVaultEnabled(false)
        repo1.setBiometricsEnabled(true)
        repo1.setAppLockEnabled(true)
        repo1.setAutoLockTimeoutMs(300_000L)
        repo1.setStealthPrivacyMode(true)
        repo1.setIncognitoBrowsing(false)
        repo1.setTwoFactorEnabled(false)
        repo1.setNotificationsEnabled(false)
        repo1.setNotifyFileTransfers(false)
        repo1.setNotifyLowStorage(false)
        repo1.setNotifySecurityAlerts(false)
        repo1.setNotifyJunkSuggestions(true)
        repo1.setNotificationSoundEnabled(false)
        repo1.setNotificationVibrateEnabled(false)
        repo1.setDefaultHomeTab(1)
        repo1.setTrackRecentFiles(false)
        repo1.setOpenTextFilesInApp(false)
        repo1.setHapticFeedbackEnabled(false)
        repo1.setAnimationsEnabled(false)
        repo1.addSearchQuery("budget_2026")
        repo1.addSearchQuery("vacation_photos")

        // Read back through a fresh SettingsRepository instance
        val repo2 = SettingsRepository(context, VaultManager(context))
        val snapshot = repo2.getSnapshot()

        assertEquals(AppThemeMode.LIGHT, snapshot.themeMode)
        assertEquals(0xFF10B981L, snapshot.accentColorArgb)
        assertFalse(snapshot.frostedGlassEnabled)
        assertFalse(snapshot.animatedWavesEnabled)
        assertEquals(1.15f, snapshot.fontScale, 0.001f)
        assertEquals("es", snapshot.languageTag)
        assertFalse(snapshot.is24HourTime)
        assertEquals("DD/MM/YYYY", snapshot.dateFormatPattern)
        assertEquals("/storage/emulated/0/Download", snapshot.defaultOpenLocation)
        assertEquals(ViewMode.GRID, snapshot.viewMode)
        assertEquals(FileSortBy.SIZE, snapshot.sortBy)
        assertFalse(snapshot.sortAscending)
        assertFalse(snapshot.folderFirstSorting)
        assertTrue(snapshot.showHiddenFiles)
        assertFalse(snapshot.showFileExtensions)
        assertFalse(snapshot.displayFileSizes)
        assertFalse(snapshot.confirmBeforeDelete)
        assertFalse(snapshot.autoScanOnStartup)
        assertFalse(snapshot.backgroundScanEnabled)
        assertEquals("/storage/emulated/0/Documents/Out", snapshot.defaultDownloadPath)
        assertFalse(snapshot.wifiOnlyTransfers)
        assertFalse(snapshot.compressBeforeShare)
        assertFalse(snapshot.privateVaultEnabled)
        assertTrue(snapshot.biometricsEnabled)
        assertTrue(snapshot.appLockEnabled)
        assertEquals(300_000L, snapshot.autoLockTimeoutMs)
        assertTrue(snapshot.stealthPrivacyMode)
        assertFalse(snapshot.twoFactorEnabled)
        assertFalse(snapshot.notificationsEnabled)
        assertFalse(snapshot.notifyFileTransfers)
        assertFalse(snapshot.notifyLowStorage)
        assertFalse(snapshot.notifySecurityAlerts)
        assertTrue(snapshot.notifyJunkSuggestions)
        assertFalse(snapshot.notificationSoundEnabled)
        assertFalse(snapshot.notificationVibrateEnabled)
        assertEquals(1, snapshot.defaultHomeTab)
        assertFalse(snapshot.trackRecentFiles)
        assertFalse(snapshot.openTextFilesInApp)
        assertFalse(snapshot.hapticFeedbackEnabled)
        assertFalse(snapshot.animationsEnabled)
        assertEquals(listOf("vacation_photos", "budget_2026"), snapshot.searchHistory)

        // Reset restores defaults
        repo2.resetAllPreferences()
        val afterReset = repo2.getSnapshot()
        assertEquals(AppThemeMode.BLACK, afterReset.themeMode)
        assertEquals("en", afterReset.languageTag)
        assertTrue(afterReset.showFileExtensions)
        assertTrue(afterReset.confirmBeforeDelete)
        assertEquals(2, afterReset.defaultHomeTab)
        assertTrue(afterReset.searchHistory.isEmpty())
    }

    @Test
    fun `locale helper resolves distinct translations for supported languages`() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val enCtx = LocaleHelper.applyLocaleToContext(base, "en")
        val frCtx = LocaleHelper.applyLocaleToContext(base, "fr")
        val arCtx = LocaleHelper.applyLocaleToContext(base, "ar")
        val esCtx = LocaleHelper.applyLocaleToContext(base, "es")
        val deCtx = LocaleHelper.applyLocaleToContext(base, "de")
        val itCtx = LocaleHelper.applyLocaleToContext(base, "it")
        val ruCtx = LocaleHelper.applyLocaleToContext(base, "ru")
        val bgCtx = LocaleHelper.applyLocaleToContext(base, "bg")

        val enTitle = enCtx.getString(R.string.settings_title)
        assertEquals("Settings", enTitle)
        assertNotEquals(enTitle, frCtx.getString(R.string.settings_title))
        assertNotEquals(enTitle, arCtx.getString(R.string.settings_title))
        assertNotEquals(enTitle, esCtx.getString(R.string.settings_title))
        assertNotEquals(enTitle, deCtx.getString(R.string.settings_title))
        assertNotEquals(enTitle, itCtx.getString(R.string.settings_title))
        assertNotEquals(enTitle, ruCtx.getString(R.string.settings_title))
        assertNotEquals(enTitle, bgCtx.getString(R.string.settings_title))
        assertEquals("en", LocaleHelper.normalizeLanguageTag("ja"))
        assertNotEquals(enCtx.getString(R.string.nav_files), esCtx.getString(R.string.nav_files))
    }

    @Test
    fun `cache measurement and safe clear remove cache without touching app user files`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = SettingsRepository(context)

        val cacheTemp = File(context.cacheDir, "thumb_temp_test.bin")
        cacheTemp.writeBytes(ByteArray(4096) { 1 })

        val importantUserFile = File(context.filesDir, "user_important_doc.txt")
        importantUserFile.writeText("Do not delete user files!")

        val measuredBefore = repo.calculateCacheSizeBytes()
        assertTrue(measuredBefore >= 4096L)

        val freed = repo.clearAppCacheSafely()
        assertTrue(freed >= 4096L)
        assertFalse(cacheTemp.exists())
        assertTrue(importantUserFile.exists())
        assertTrue(importantUserFile.delete())
    }

    @Test
    fun `app formatting respects extension visibility and date time formats`() {
        val pdfFile = FileItem(
            id = "1",
            name = "Quarterly_Report.pdf",
            path = "/storage/emulated/0/Documents/Quarterly_Report.pdf",
            sizeBytes = 2048L,
            modifiedTime = 0L,
            isDirectory = false,
            extension = "pdf",
            category = FileCategory.PDF
        )
        val dotFile = FileItem(
            id = "2",
            name = ".gitignore",
            path = "/storage/emulated/0/.gitignore",
            sizeBytes = 128L,
            modifiedTime = 0L,
            isDirectory = false,
            extension = "gitignore",
            category = FileCategory.OTHER
        )
        val folder = FileItem(
            id = "3",
            name = "Backup.v2",
            path = "/storage/emulated/0/Backup.v2",
            sizeBytes = 0L,
            modifiedTime = 0L,
            isDirectory = true,
            category = FileCategory.OTHER
        )

        assertEquals("Quarterly_Report.pdf", AppFormatting.formatDisplayFileName(pdfFile, showExtensions = true))
        assertEquals("Quarterly_Report", AppFormatting.formatDisplayFileName(pdfFile, showExtensions = false))
        assertEquals(".gitignore", AppFormatting.formatDisplayFileName(dotFile, showExtensions = false))
        assertEquals("Backup.v2", AppFormatting.formatDisplayFileName(folder, showExtensions = false))

        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 17, 15, 45, 0)
        }
        val formatted24 = AppFormatting.formatDateTime(cal.timeInMillis, "DD/MM/YYYY", is24HourTime = true, "en")
        val formatted12 = AppFormatting.formatDateTime(cal.timeInMillis, "YYYY-MM-DD", is24HourTime = false, "en")

        assertTrue(formatted24.startsWith("17/11/2026"))
        assertTrue(formatted24.contains("15:45"))
        assertTrue(formatted12.startsWith("2026-11-17"))
        assertTrue(formatted12.contains("03:45"))
    }

    @Test
    fun `notification helper enforces master and category toggles`() {
        val disabledAll = AppSettings(notificationsEnabled = false, notifyFileTransfers = true, notifySecurityAlerts = true)
        assertFalse(NotificationHelper.isCategoryAllowed(disabledAll, "TRANSFER"))
        assertFalse(NotificationHelper.isCategoryAllowed(disabledAll, "SECURITY"))

        val selective = AppSettings(
            notificationsEnabled = true,
            notifyFileTransfers = false,
            notifyLowStorage = true,
            notifySecurityAlerts = true,
            notifyJunkSuggestions = false
        )
        assertFalse(NotificationHelper.isCategoryAllowed(selective, "TRANSFER"))
        assertTrue(NotificationHelper.isCategoryAllowed(selective, "STORAGE"))
        assertTrue(NotificationHelper.isCategoryAllowed(selective, "SECURITY"))
        assertFalse(NotificationHelper.isCategoryAllowed(selective, "SUGGESTION"))
    }

    @Test
    fun `real hardware and engine diagnostics execute cleanly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = SettingsRepository(context)
        val report = repo.runRealDiagnostics(indexedCount = 42)
        assertTrue(report.cryptoOk)
        assertTrue(report.databaseOk)
        assertTrue(report.storageOk)
        assertTrue(report.allPassed)
        assertTrue(report.summaryText.contains("42"))
    }

    @Test
    fun `viewmodel settings actions enforce incognito mode, pin verification and auth updates`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = LinkUpViewModel(app)

        // Setup and change Master PIN via ViewModel
        assertTrue(vm.changeMasterPin("", "2468"))
        assertTrue(vm.vaultManager.isPinSet())
        assertTrue(vm.verifyAppLockPin("2468"))

        val beforeCount = vm.notifications.value.size
        assertFalse(vm.verifyAppLockPin("0000"))
        assertTrue(vm.notifications.value.size >= beforeCount)
        assertTrue(vm.notifications.value.first().type == "SECURITY")

        // Incognito suppresses search history & recent files
        vm.setIncognitoBrowsing(true)
        delay(80L)
        val sizeBefore = vm.appSettings.value.searchHistory.size
        vm.addSearchHistoryQuery("secret_query")
        delay(80L)
        assertEquals(sizeBefore, vm.appSettings.value.searchHistory.size)
        assertTrue(vm.recentFiles.value.isEmpty())

        // Passwordless Gmail OTP authentication + profile updates + logout
        AuthSessionStorage(app).clearSession()
        val fakeTransport = object : AuthBackendTransport {
            override suspend fun requestVerificationCode(email: String): Result<CodeRequestResult> =
                Result.success(CodeRequestResult(email = email, expiresInSeconds = 300, resendCooldownSeconds = 60))

            override suspend fun verifyCode(email: String, code: String): Result<AuthSessionPayload> {
                val now = System.currentTimeMillis()
                return Result.success(
                    AuthSessionPayload(
                        userId = "usr-elena",
                        email = email,
                        fullName = "Elena",
                        username = "elena",
                        dateJoined = "Nov 26, 2026",
                        accessToken = "acc-token",
                        refreshToken = "ref-token",
                        expiresAtEpochMs = now + 3_600_000L,
                        refreshExpiresAtEpochMs = now + 86_400_000L,
                        isNewUser = true
                    )
                )
            }

            override suspend fun refreshSession(refreshToken: String): Result<AuthSessionPayload> =
                verifyCode("elena@gmail.com", "12345678")

            override suspend fun logout(refreshToken: String): Result<Unit> = Result.success(Unit)
        }
        val auth = AuthManager(app, transport = fakeTransport)
        assertTrue(auth.authState.value is AuthSessionState.Unauthenticated)
        assertTrue(auth.requestVerificationCode("elena@gmail.com").isSuccess)
        assertTrue(auth.authState.value is AuthSessionState.AwaitingVerification)
        assertTrue(auth.verifyCode("elena@gmail.com", "12345678").isSuccess)
        assertTrue(auth.authState.value is AuthSessionState.Authenticated)
        val updated = auth.updateProfile("Elena Rostova", "erostova")
        assertTrue(updated.isSuccess)
        assertEquals("Elena Rostova", updated.getOrNull()?.fullName)
        assertEquals("erostova", updated.getOrNull()?.username)
        auth.logout()
        assertTrue(auth.authState.value is AuthSessionState.Unauthenticated)
        AuthSessionStorage(app).clearSession()
    }
}
