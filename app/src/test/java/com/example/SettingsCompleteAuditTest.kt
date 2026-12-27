package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppLockAuthMethod
import com.example.data.local.SettingsRepository
import com.example.data.local.VaultManager
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.SecureVaultItem
import com.example.data.model.TaskItem
import com.example.tasks.TaskNotificationHelper
import com.example.ui.screens.premium.blocknote.BlockNotePrefs
import com.example.ui.screens.vault.exportVaultMetadataBackup
import com.example.ui.theme.AppThemeMode
import com.example.ui.viewmodel.FileSortBy
import com.example.ui.viewmodel.ViewMode
import com.example.util.NotificationHelper
import com.example.util.ShareHelper
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsCompleteAuditTest {

    @Test
    fun `per account settings stay completely isolated across users and guest`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vaultManager = VaultManager(context)
        val repo = SettingsRepository(context, vaultManager, initialAccountId = "user_alpha")

        // Configure User A
        repo.setThemeMode(AppThemeMode.LIGHT)
        repo.setAccentColorArgb(0xFF10B981L)
        repo.setLanguageTag("fr")
        repo.setViewMode(ViewMode.GRID)
        repo.setSort(FileSortBy.DATE, false)
        repo.setShowHiddenFiles(true)
        repo.setNotificationsEnabled(false)
        repo.setNotifyTasks(false)
        repo.setCompressBeforeShare(false)
        repo.setAppLockAuthMethod(AppLockAuthMethod.PASSWORD)
        repo.addSearchQuery("quarterly report")

        // Switch to User B
        assertTrue(repo.setActiveAccountId("user_beta"))
        val userBDefaults = repo.getSnapshot()
        assertEquals(AppThemeMode.BLACK, userBDefaults.themeMode)
        assertEquals("en", userBDefaults.languageTag)
        assertEquals(ViewMode.LIST, userBDefaults.viewMode)
        assertEquals(FileSortBy.NAME, userBDefaults.sortBy)
        assertFalse(userBDefaults.showHiddenFiles)
        assertTrue(userBDefaults.notificationsEnabled)
        assertTrue(userBDefaults.notifyTasks)
        assertTrue(userBDefaults.compressBeforeShare)
        assertEquals(AppLockAuthMethod.PIN, userBDefaults.appLockAuthMethod)
        assertTrue(userBDefaults.searchHistory.isEmpty())

        // Configure User B differently
        repo.setThemeMode(AppThemeMode.BLACK)
        repo.setLanguageTag("es")
        repo.setAccentColorArgb(0xFF8B5CF6L)
        repo.setNotifyTasks(true)
        repo.addSearchQuery("vacation photos")

        // Switch to Guest (default)
        assertTrue(repo.setActiveAccountId(null))
        val guestSettings = repo.getSnapshot()
        assertEquals("en", guestSettings.languageTag)
        assertTrue(guestSettings.searchHistory.isEmpty())

        // Reset User A and confirm User B is untouched
        repo.setActiveAccountId("user_alpha")
        repo.resetAllPreferences()
        val resetAlpha = repo.getSnapshot()
        assertEquals(AppThemeMode.BLACK, resetAlpha.themeMode)
        assertEquals("en", resetAlpha.languageTag)
        assertTrue(resetAlpha.notificationsEnabled)
        assertTrue(resetAlpha.searchHistory.isEmpty())

        // Recreate repository pointing at User B to simulate app restart
        val restartedRepo = SettingsRepository(context, vaultManager, initialAccountId = "user_beta")
        val reloadedBeta = restartedRepo.getSnapshot()
        assertEquals("es", reloadedBeta.languageTag)
        assertEquals(0xFF8B5CF6L, reloadedBeta.accentColorArgb)
        assertEquals(listOf("vacation photos"), reloadedBeta.searchHistory)
    }

    @Test
    fun `task notification helper obeys master and task toggles and sound settings`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val task = TaskItem(
            id = 42L,
            title = "Pay rent",
            dueAtMillis = System.currentTimeMillis() + 3_600_000L,
            reminderEnabled = true
        )

        NotificationHelper.saveMirroredSettings(
            context = app,
            notificationsEnabled = false,
            notifyTasks = true,
            notificationSoundEnabled = true,
            notificationVibrateEnabled = true,
            notificationSoundId = "aurora_ping"
        )
        assertFalse(TaskNotificationHelper.showTaskReminder(app, task))

        NotificationHelper.saveMirroredSettings(
            context = app,
            notificationsEnabled = true,
            notifyTasks = false,
            notificationSoundEnabled = true,
            notificationVibrateEnabled = true,
            notificationSoundId = "aurora_ping"
        )
        assertFalse(TaskNotificationHelper.showTaskReminder(app, task))

        NotificationHelper.saveMirroredSettings(
            context = app,
            notificationsEnabled = true,
            notifyTasks = true,
            notificationSoundEnabled = false,
            notificationVibrateEnabled = false,
            notificationSoundId = "aurora_ping"
        )
        assertTrue(TaskNotificationHelper.showTaskReminder(app, task))
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val posted = shadowOf(nm).getNotification(TaskNotificationHelper.notificationIdFor(task.id))
        assertNotNull(posted)
    }

    @Test
    fun `share archive creates valid zip without modifying originals and skips already compressed single file`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempDir = File(context.cacheDir, "share_test_${System.currentTimeMillis()}").apply { mkdirs() }
        val file1 = File(tempDir, "notes.txt").apply { writeText("Hello LinkUp! ".repeat(200)) }
        val file2 = File(tempDir, "readme.txt").apply { writeText("Archive test content ".repeat(150)) }
        val orig1Len = file1.length()
        val orig2Len = file2.length()

        val item1 = FileItem(
            id = file1.absolutePath,
            name = file1.name,
            path = file1.absolutePath,
            sizeBytes = orig1Len,
            modifiedTime = file1.lastModified(),
            isDirectory = false,
            category = FileCategory.DOCUMENTS,
            extension = "txt",
            mimeType = "text/plain"
        )
        val item2 = FileItem(
            id = file2.absolutePath,
            name = file2.name,
            path = file2.absolutePath,
            sizeBytes = orig2Len,
            modifiedTime = file2.lastModified(),
            isDirectory = false,
            category = FileCategory.DOCUMENTS,
            extension = "txt",
            mimeType = "text/plain"
        )

        val multiZip = ShareHelper.prepareShareArchive(context, listOf(item1, item2))
        assertNotNull(multiZip)
        ZipFile(multiZip!!).use { zf ->
            assertNotNull(zf.getEntry("notes.txt"))
            assertNotNull(zf.getEntry("readme.txt"))
        }
        // Originals remain untouched
        assertTrue(file1.exists() && file1.length() == orig1Len)
        assertTrue(file2.exists() && file2.length() == orig2Len)

        // Single compressible file shrinks and zips
        val singleZip = ShareHelper.prepareShareArchive(context, listOf(item1))
        assertNotNull(singleZip)
        assertTrue(singleZip!!.length() < orig1Len)

        // Single already-compressed jpg skips re-zipping
        val jpgFile = File(tempDir, "photo.jpg").apply { writeBytes(ByteArray(128) { it.toByte() }) }
        val jpgItem = FileItem(
            id = jpgFile.absolutePath,
            name = jpgFile.name,
            path = jpgFile.absolutePath,
            sizeBytes = jpgFile.length(),
            modifiedTime = jpgFile.lastModified(),
            isDirectory = false,
            category = FileCategory.IMAGES,
            extension = "jpg",
            mimeType = "image/jpeg"
        )
        assertNull(ShareHelper.prepareShareArchive(context, listOf(jpgItem)))

        multiZip.delete()
        singleZip.delete()
        tempDir.deleteRecursively()
    }

    @Test
    fun `search history respects incognito browsing and clears cleanly`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = SettingsRepository(context, VaultManager(context), initialAccountId = "search_user")
        repo.resetAllPreferences()

        repo.addSearchQuery("invoice")
        repo.addSearchQuery("INVOICE")
        repo.addSearchQuery("budget")
        assertEquals(listOf("budget", "INVOICE"), repo.getSnapshot().searchHistory)

        repo.setIncognitoBrowsing(true)
        repo.addSearchQuery("secret_query")
        assertEquals(listOf("budget", "INVOICE"), repo.getSnapshot().searchHistory)

        repo.clearSearchHistory()
        assertTrue(repo.getSnapshot().searchHistory.isEmpty())
    }

    @Test
    fun `vault metadata backup writes real json manifest with valid sha256 checksum`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val items = listOf(
            SecureVaultItem(
                id = 7L,
                title = "Passport Scan",
                encryptedPayload = "ZW5jcnlwdGVk",
                iv = "aXY=",
                itemType = "DOCUMENT",
                originalFileName = "passport.pdf",
                fileExtension = "pdf",
                sizeBytes = 2048L,
                category = "Documents",
                folderName = "Important Documents",
                timestamp = 1_700_000_000_000L
            )
        )

        val result = exportVaultMetadataBackup(context, items, 2048L)
        assertTrue(result.isSuccess)
        val file = result.getOrThrow()
        assertTrue(file.exists() && file.length() > 0L)

        val json = JSONObject(file.readText(Charsets.UTF_8))
        assertEquals(1, json.getInt("version"))
        assertEquals(1, json.getInt("itemCount"))
        assertEquals(2048L, json.getLong("totalSizeBytes"))
        val recordedSha = json.getString("sha256")
        assertEquals(64, recordedSha.length)
        // Verify checksum matches canonical payload without sha256 key and no raw encrypted payload leaked
        json.remove("sha256")
        assertFalse(json.toString().contains("ZW5jcnlwdGVk"))
        val expectedSha = MessageDigest.getInstance("SHA-256")
            .digest(json.toString().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        assertEquals(expectedSha, recordedSha)
        file.delete()
    }

    @Test
    fun `block note prefs persist autosave and sound toggles`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        BlockNotePrefs.setAutosaveEnabled(context, false)
        BlockNotePrefs.setSoundEnabled(context, false)
        assertFalse(BlockNotePrefs.isAutosaveEnabled(context))
        assertFalse(BlockNotePrefs.isSoundEnabled(context))

        BlockNotePrefs.setAutosaveEnabled(context, true)
        BlockNotePrefs.setSoundEnabled(context, true)
        assertTrue(BlockNotePrefs.isAutosaveEnabled(context))
        assertTrue(BlockNotePrefs.isSoundEnabled(context))
    }
}
