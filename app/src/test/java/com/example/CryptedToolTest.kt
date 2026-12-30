package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.crypted.crypto.CryptedCryptoEngine
import com.example.crypted.data.CryptedRepository
import com.example.crypted.model.CryptedAuthMethod
import com.example.crypted.model.CryptedCategory
import com.example.crypted.model.CryptedPendingImport
import com.example.crypted.model.CryptedRestoreRequest
import com.example.crypted.model.CryptedStatus
import com.example.crypted.model.sanitizeSafeEntryName
import com.example.crypted.ui.CryptedScreen
import com.example.data.local.VaultManager
import com.example.data.vip.VipConstants
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.AEADBadTagException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class CryptedToolTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var workDir: File
    private lateinit var vaultDir: File
    private lateinit var tempDir: File
    private lateinit var sourceDir: File
    private lateinit var restoreDir: File
    private lateinit var repo: CryptedRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext<Application>()
        workDir = File(context.cacheDir, "crypted_test_${System.nanoTime()}").apply { mkdirs() }
        vaultDir = File(workDir, "vault").apply { mkdirs() }
        tempDir = File(workDir, "tmp").apply { mkdirs() }
        sourceDir = File(workDir, "src").apply { mkdirs() }
        restoreDir = File(workDir, "restore").apply { mkdirs() }
        repo = CryptedRepository(
            context = context,
            crypto = CryptedCryptoEngine(context),
            vaultRootOverride = vaultDir,
            tempRootOverride = tempDir
        )
    }

    @After
    fun tearDown() {
        repo.wipeAllTempFiles()
        workDir.deleteRecursively()
    }

    @Test
    fun chunkedAesGcm_roundTripAndMultiChunkAndEmptyFile() {
        val crypto = CryptedCryptoEngine(context)
        val masterKey = crypto.getOrCreateMasterKey(vaultDir)

        // 1. Multi-chunk file (> 2.5 MiB -> 3 chunks of 1 MiB)
        val bigData = ByteArray(2 * 1024 * 1024 + 512 * 1024 + 137)
        SecureRandom().nextBytes(bigData)
        val encBig = File(vaultDir, "big.crpt")
        val encRes = crypto.encryptStreamToFile(
            input = ByteArrayInputStream(bigData),
            destFile = encBig,
            masterKey = masterKey,
            fileId = "file-big-1"
        )
        assertEquals(3, encRes.chunkCount)
        assertEquals(bigData.size.toLong(), encRes.plaintextSizeBytes)
        val outBig = ByteArrayOutputStream()
        crypto.decryptFileToStream(
            sourceFile = encBig,
            output = outBig,
            masterKey = masterKey,
            expectedFileId = "file-big-1",
            expectedSizeBytes = encRes.plaintextSizeBytes,
            expectedSha256Hex = encRes.sha256Hex
        )
        assertArrayEquals(bigData, outBig.toByteArray())

        // 2. Tampering a single ciphertext byte MUST fail authentication
        RandomAccessFile(encBig, "rw").use { raf ->
            raf.seek(encBig.length() - 25)
            val b = raf.read()
            raf.seek(encBig.length() - 25)
            raf.write(b xor 0x01)
        }
        try {
            crypto.verifyEncryptedFile(
                sourceFile = encBig,
                masterKey = masterKey,
                expectedFileId = "file-big-1",
                expectedSizeBytes = encRes.plaintextSizeBytes,
                expectedSha256Hex = encRes.sha256Hex
            )
            fail("Tampered ciphertext must fail GCM authentication")
        } catch (_: AEADBadTagException) {
            // Expected!
        }

        // 3. Empty 0-byte file round-trips cleanly with authenticated chunk
        val encEmpty = File(vaultDir, "empty.crpt")
        val emptyRes = crypto.encryptStreamToFile(
            input = ByteArrayInputStream(ByteArray(0)),
            destFile = encEmpty,
            masterKey = masterKey,
            fileId = "file-empty-1"
        )
        assertEquals(0L, emptyRes.plaintextSizeBytes)
        assertEquals(1, emptyRes.chunkCount)
        val outEmpty = ByteArrayOutputStream()
        crypto.decryptFileToStream(encEmpty, outEmpty, masterKey, "file-empty-1", 0L, emptyRes.sha256Hex)
        assertEquals(0, outEmpty.size())
    }

    @Test
    fun verifyBeforeDelete_keepsOriginalWhenVerificationFails_andRemovesAfterVerified() = runBlocking {
        repo.setupCredentials("123456".toCharArray(), CryptedAuthMethod.PIN, enableBiometric = false)
        val secretContent = "TOP_SECRET_LINKUP_PAYLOAD_987654321".toByteArray(StandardCharsets.UTF_8)
        val srcFile = File(sourceDir, "secret_note_тест.txt").apply { writeBytes(secretContent) }

        // 1. Simulate corruption before verification -> original MUST NOT be deleted
        val failedResult = repo.encryptLocalFile(
            sourceFile = srcFile,
            onBeforeVerifyHook = { blob ->
                RandomAccessFile(blob, "rw").use { raf ->
                    raf.seek(blob.length() - 10)
                    val b = raf.read()
                    raf.seek(blob.length() - 10)
                    raf.write(b xor 0xFF)
                }
            }
        )
        assertTrue(failedResult.isFailure)
        assertTrue("Original file MUST remain when verification fails", srcFile.exists())
        assertArrayEquals(secretContent, srcFile.readBytes())
        assertTrue(repo.items.value.isEmpty())

        // 2. Normal encrypt -> blob verified, plaintext NOT visible in blob, original removed
        var refreshed = false
        val okResult = repo.encryptLocalFile(
            sourceFile = srcFile,
            onFilesChanged = { refreshed = true }
        )
        assertTrue(okResult.isSuccess)
        val item = okResult.getOrThrow()
        assertFalse("Original file should be removed only after verification", srcFile.exists())
        assertTrue(item.originalRemoved)
        assertEquals(CryptedStatus.ENCRYPTED_HIDDEN, item.status)
        assertTrue(refreshed)

        // Confirm blob on disk contains NO plaintext bytes
        val blobBytes = File(repo.blobsDir, "${item.blobId}.crpt").readBytes()
        val blobString = String(blobBytes, StandardCharsets.ISO_8859_1)
        assertFalse(blobString.contains("TOP_SECRET_LINKUP_PAYLOAD"))
        // Confirm .nomedia exists in vault, blobs, and temp directories
        assertTrue(File(vaultDir, ".nomedia").exists())
        assertTrue(File(repo.blobsDir, ".nomedia").exists())
        assertTrue(File(tempDir, ".nomedia").exists())
    }

    @Test
    fun duplicatePrevention_andCrashRecovery_workSafely() = runBlocking {
        repo.setupCredentials("246810".toCharArray(), CryptedAuthMethod.PIN, enableBiometric = false)
        val f1 = File(sourceDir, "doc.txt").apply { writeText("Hello private world") }
        val r1 = repo.encryptLocalFile(f1)
        assertTrue(r1.isSuccess)

        // Recreate exact same filename + content at same path -> duplicate must be skipped
        File(sourceDir, "doc.txt").writeText("Hello private world")
        val dup = repo.encryptLocalFile(File(sourceDir, "doc.txt"))
        assertTrue(dup.isFailure)
        assertEquals(1, repo.items.value.size)

        // Create stale temp file and orphaned .part file -> startup recovery cleans both
        val staleTemp = File(tempDir, "stale_preview.jpg").apply { writeText("leaked") }
        val orphanPart = File(repo.blobsDir, "orphan.crpt.part").apply { writeText("partial") }
        val cleaned = repo.performStartupRecovery()
        assertTrue(cleaned >= 1)
        assertFalse(staleTemp.exists())
        assertFalse(orphanPart.exists())
        assertEquals(1, repo.items.value.size)
    }

    @Test
    fun folderImportAndRestore_preservesHierarchyAndKeepsEncryptedCopyByDefault() = runBlocking {
        repo.setupCredentials("myStrongPass!".toCharArray(), CryptedAuthMethod.PASSWORD, enableBiometric = false)
        val topFolder = File(sourceDir, "PrivateTrip").apply { mkdirs() }
        val nested = File(topFolder, "Receipts").apply { mkdirs() }
        File(topFolder, "photo.jpg").writeBytes("FAKE_JPEG_DATA_12345".toByteArray())
        File(nested, "hotel.pdf").writeBytes("FAKE_PDF_DATA_67890".toByteArray())

        val pending = repo.inspectFileForImport(topFolder)!!
        assertTrue(pending.isFolder)
        assertEquals(2, pending.childCount)

        val encRes = repo.importPendingItems(listOf(pending))
        assertEquals(2, encRes.succeeded)
        assertEquals(2, encRes.originalsRemoved)
        assertEquals(0, encRes.failed)
        assertFalse("Original folder removed once empty", topFolder.exists())

        val rootFolderItem = repo.items.value.first { it.isFolder && it.name == "PrivateTrip" }
        // Restore keeping encrypted copy (default false)
        val restoreKeep = repo.restoreItems(
            CryptedRestoreRequest(
                items = listOf(rootFolderItem),
                destinationPath = restoreDir.absolutePath,
                deleteEncryptedAfterVerifiedRestore = false
            )
        )
        assertEquals(2, restoreKeep.succeeded)
        assertEquals(0, restoreKeep.failed)
        assertEquals("FAKE_JPEG_DATA_12345", File(restoreDir, "PrivateTrip/photo.jpg").readText())
        assertEquals("FAKE_PDF_DATA_67890", File(restoreDir, "PrivateTrip/Receipts/hotel.pdf").readText())
        assertTrue("Encrypted copy must remain when deleteEncryptedAfterVerifiedRestore=false", repo.items.value.isNotEmpty())

        // Restore again with deleteEncryptedAfterVerifiedRestore=true -> vault cleans up after verified restore
        val restore2Dir = File(workDir, "restore2").apply { mkdirs() }
        val restoreDelete = repo.restoreItems(
            CryptedRestoreRequest(
                items = listOf(rootFolderItem),
                destinationPath = restore2Dir.absolutePath,
                deleteEncryptedAfterVerifiedRestore = true
            )
        )
        assertEquals(2, restoreDelete.succeeded)
        assertTrue(repo.items.value.isEmpty())
    }

    @Test
    fun pathTraversalSanitizer_blocksEscapeSegments() {
        assertEquals("evil.txt", sanitizeSafeEntryName("../../evil.txt"))
        assertEquals("item", sanitizeSafeEntryName(".."))
        assertEquals("item", sanitizeSafeEntryName("."))
        assertEquals("win.pdf", sanitizeSafeEntryName("C:\\secret\\..\\win.pdf"))
        assertEquals("clean.mp4", sanitizeSafeEntryName("clean\u0000.mp4"))
    }

    @Test
    fun authentication_hashesSecrets_enforcesLockout_andSupportsRecoveryCode() = runBlocking {
        val secret = "987654"
        val setupRes = repo.setupCredentials(secret.toCharArray(), CryptedAuthMethod.PIN, enableBiometric = false)
        assertTrue(setupRes.isSuccess)
        val recoveryCode = setupRes.getOrThrow()

        // Ensure PIN is NEVER stored in plaintext in auth.json
        val authRaw = File(vaultDir, "auth.json").readText()
        assertFalse(authRaw.contains(secret))
        assertFalse(authRaw.contains(recoveryCode))

        // Correct PIN succeeds
        assertTrue(repo.verifyCredentials(secret.toCharArray()) is CryptedRepository.AuthResult.Success)

        // 5 wrong attempts trigger lockout cooldown
        val now = 1_000_000L
        repeat(4) { idx ->
            val r = repo.verifyCredentials("000000".toCharArray(), nowMs = now)
            assertTrue(r is CryptedRepository.AuthResult.Invalid)
            assertEquals(4 - idx, (r as CryptedRepository.AuthResult.Invalid).attemptsRemainingBeforeLockout)
        }
        val locked = repo.verifyCredentials("000000".toCharArray(), nowMs = now)
        assertTrue(locked is CryptedRepository.AuthResult.LockedOut)
        // Even correct PIN is blocked during cooldown
        assertTrue(repo.verifyCredentials(secret.toCharArray(), nowMs = now + 1000L) is CryptedRepository.AuthResult.LockedOut)

        // Recovery code rejects wrong code and accepts real code
        assertTrue(repo.resetCredentialsWithRecoveryCode("XXXX-YYYY-ZZZZ", "112233".toCharArray(), CryptedAuthMethod.PIN).isFailure)
        val resetRes = repo.resetCredentialsWithRecoveryCode(recoveryCode, "112233".toCharArray(), CryptedAuthMethod.PIN)
        assertTrue(resetRes.isSuccess)
        assertTrue(repo.verifyCredentials("112233".toCharArray()) is CryptedRepository.AuthResult.Success)
    }

    @Test
    fun tempViewerMaterialization_wipesCleanlyOnLockOrBackground() = runBlocking {
        repo.setupCredentials("4321".toCharArray(), CryptedAuthMethod.PIN, enableBiometric = false)
        val src = File(sourceDir, "memo.txt").apply { writeText("Sensitive memo text") }
        val item = repo.encryptLocalFile(src).getOrThrow()

        val tempRes = repo.materializeTempFileForViewing(item)
        assertTrue(tempRes.isSuccess)
        val tempFile = tempRes.getOrThrow()
        assertTrue(tempFile.exists())
        assertEquals("Sensitive memo text", tempFile.readText())

        repo.onLockOrBackground()
        assertFalse("Temp decrypted file must be wiped on lock/background", tempFile.exists())
    }

    @Test
    fun encryptedBackupExportImport_rejectsWrongPassword_andRestoresIntoFreshVault() = runBlocking {
        repo.setupCredentials("556677".toCharArray(), CryptedAuthMethod.PIN, enableBiometric = false)
        val src = File(sourceDir, "contract.pdf").apply { writeBytes("PDF_CONTRACT_BODY_2026".toByteArray()) }
        repo.encryptLocalFile(src).getOrThrow()

        val backupFile = File(workDir, "backup.crptbak")
        val exportRes = FileOutputStream(backupFile).use { out ->
            repo.exportEncryptedBackup(out, "StrongBackup#2026".toCharArray())
        }
        assertTrue(exportRes.success)
        assertEquals(1, exportRes.itemsExportedOrImported)

        // Fresh second vault
        val vault2Dir = File(workDir, "vault2").apply { mkdirs() }
        val tmp2Dir = File(workDir, "tmp2").apply { mkdirs() }
        val repo2 = CryptedRepository(context, CryptedCryptoEngine(context), vault2Dir, tmp2Dir)
        repo2.setupCredentials("998877".toCharArray(), CryptedAuthMethod.PIN, enableBiometric = false)

        // Wrong password fails cleanly
        val badImport = backupFile.inputStream().use { repo2.importEncryptedBackup(it, "WrongPassword".toCharArray()) }
        assertFalse(badImport.success)
        assertTrue(repo2.items.value.isEmpty())

        // Correct password restores and re-encrypts under vault2's key
        val goodImport = backupFile.inputStream().use { repo2.importEncryptedBackup(it, "StrongBackup#2026".toCharArray()) }
        assertTrue(goodImport.success)
        assertEquals(1, repo2.items.value.size)
        val restoredItem = repo2.items.value.first()
        assertEquals("contract.pdf", restoredItem.name)
        val preview = repo2.materializeTempFileForViewing(restoredItem).getOrThrow()
        assertEquals("PDF_CONTRACT_BODY_2026", preview.readText())
        repo2.wipeAllTempFiles()
    }

    @Test
    fun vipIntegration_registersCrypted_andPreservesDataWhenExpired() = runBlocking {
        val vaultManager = VaultManager(context)
        assertTrue("crypted" in VipConstants.OFFICIAL_VIP_TOOL_IDS)
        assertEquals(9, VipConstants.OFFICIAL_VIP_TOOL_IDS.size)
        assertTrue(vaultManager.isVipTool("crypted"))

        // Setup & store encrypted file while VIP is active
        repo.setupCredentials("135790".toCharArray(), CryptedAuthMethod.PIN, enableBiometric = false)
        val f = File(sourceDir, "vip_secret.txt").apply { writeText("Keep safe after expiry") }
        val item = repo.encryptLocalFile(f).getOrThrow()
        val blobFile = File(repo.blobsDir, "${item.blobId}.crpt")
        assertTrue(blobFile.exists())

        var upgradeClicked = false
        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                CryptedScreen(
                    isPremiumActive = false, // VIP expired
                    stealthPrivacyMode = false,
                    onOpenSubscription = { upgradeClicked = true },
                    onBack = {},
                    onFilesChanged = {},
                    onShowMessage = {},
                    repositoryOverride = repo
                )
            }
        }
        composeRule.onNodeWithTag("crypted_vip_locked_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("crypted_renew_vip_button").performClick()
        assertTrue(upgradeClicked)
        assertTrue("Encrypted data must NEVER be deleted when VIP expires", blobFile.exists())
        assertTrue(repo.getEncryptedBlobStorageBytesOnly() > 0L)
    }

    @Test
    fun authGate_cancelExitsWithoutUnlocking_andMainScreenShowsCategories() {
        var exited = false
        runBlocking {
            repo.setupCredentials("778899".toCharArray(), CryptedAuthMethod.PIN, enableBiometric = false)
        }
        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                CryptedScreen(
                    isPremiumActive = true,
                    stealthPrivacyMode = false,
                    onOpenSubscription = {},
                    onBack = { exited = true },
                    onFilesChanged = {},
                    onShowMessage = {},
                    repositoryOverride = repo,
                    initiallyUnlockedForTesting = false
                )
            }
        }
        composeRule.onNodeWithTag("crypted_lock_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("crypted_cancel_button").performClick()
        assertTrue("Cancel must exit CRYPTED instead of unlocking", exited)
    }

    @Test
    fun unlockedScreen_displaysCategoriesSearchImportAndDecrypt() {
        runBlocking {
            repo.setupCredentials("112233".toCharArray(), CryptedAuthMethod.PIN, enableBiometric = false)
        }
        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                CryptedScreen(
                    isPremiumActive = true,
                    stealthPrivacyMode = false,
                    onOpenSubscription = {},
                    onBack = {},
                    onFilesChanged = {},
                    onShowMessage = {},
                    repositoryOverride = repo,
                    initiallyUnlockedForTesting = true
                )
            }
        }
        composeRule.onNodeWithTag("crypted_import_button").assertIsDisplayed()
        composeRule.onNodeWithTag("crypted_decrypt_button").assertIsDisplayed()
        composeRule.onNodeWithTag("crypted_search_input").assertIsDisplayed()
        CryptedCategory.entries.forEach { cat ->
            assertNotEquals(
                0,
                composeRule.onNodeWithTag("crypted_cat_${cat.name.lowercase()}").fetchSemanticsNode().id
            )
        }
    }

    @Test
    fun flagSecure_followsStealthPrivacyMode() {
        val stealthState = androidx.compose.runtime.mutableStateOf(false)
        var hostActivity: android.app.Activity? = null
        composeRule.setContent {
            hostActivity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                CryptedScreen(
                    isPremiumActive = true,
                    stealthPrivacyMode = stealthState.value,
                    onOpenSubscription = {},
                    onBack = {},
                    onFilesChanged = {},
                    onShowMessage = {},
                    repositoryOverride = repo,
                    initiallyUnlockedForTesting = false
                )
            }
        }
        composeRule.onNodeWithTag("crypted_setup_screen").assertIsDisplayed()
        composeRule.waitForIdle()
        val window = requireNotNull(hostActivity?.window) { "Expected hosting Activity window" }
        val secureFlag = android.view.WindowManager.LayoutParams.FLAG_SECURE
        assertEquals("FLAG_SECURE must NOT be forced when Stealth Privacy Mode is off", 0, window.attributes.flags and secureFlag)

        composeRule.runOnIdle { stealthState.value = true }
        composeRule.waitForIdle()
        assertNotEquals("FLAG_SECURE must be set when Stealth Privacy Mode is on", 0, window.attributes.flags and secureFlag)

        composeRule.runOnIdle { stealthState.value = false }
        composeRule.waitForIdle()
        assertEquals("FLAG_SECURE must clear when Stealth Privacy Mode is turned off", 0, window.attributes.flags and secureFlag)
    }
}
