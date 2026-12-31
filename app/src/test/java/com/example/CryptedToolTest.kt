package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.crypted.crypto.CryptedCryptoEngine
import com.example.crypted.data.CryptedRepository
import com.example.crypted.model.CryptedCategory
import com.example.crypted.model.CryptedRestoreRequest
import com.example.crypted.model.CryptedStatus
import com.example.crypted.model.sanitizeSafeEntryName
import com.example.crypted.ui.CryptedFileBrowserHelper
import com.example.crypted.ui.CryptedFileBrowserScreen
import com.example.crypted.ui.CryptedScreen
import com.example.crypted.ui.CryptedStorageRoot
import com.example.crypted.ui.CryptedStorageRootType
import com.example.data.local.VaultManager
import com.example.data.vip.VipConstants
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import com.example.util.BiometricAuthHelper
import com.example.util.StrongFingerprintAuthResult
import com.example.util.StrongFingerprintStatus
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
    private lateinit var testKey: ByteArray
    private lateinit var repo: CryptedRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext<Application>()
        workDir = File(context.cacheDir, "crypted_test_${System.nanoTime()}").apply { mkdirs() }
        vaultDir = File(workDir, "vault").apply { mkdirs() }
        tempDir = File(workDir, "tmp").apply { mkdirs() }
        sourceDir = java.nio.file.Files.createTempDirectory("linkup_crypted_src_").toFile()
        restoreDir = File(workDir, "restore").apply { mkdirs() }
        testKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
        repo = createTestRepository(vaultDir, tempDir, testKey)
        BiometricAuthHelper.testStrongFingerprintStatusOverride = StrongFingerprintStatus.Ready
        BiometricAuthHelper.testStrongAuthenticateOverride = null
    }

    @After
    fun tearDown() {
        BiometricAuthHelper.testStrongFingerprintStatusOverride = null
        BiometricAuthHelper.testStrongAuthenticateOverride = null
        repo.wipeAllTempFiles()
        sourceDir.deleteRecursively()
        workDir.deleteRecursively()
    }

    private fun createTestRepository(
        vDir: File,
        tDir: File,
        key: ByteArray
    ): CryptedRepository = CryptedRepository(
        context = context,
        crypto = CryptedCryptoEngine(context, testKeyOverride = key),
        vaultRootOverride = vDir,
        tempRootOverride = tDir
    )

    private suspend fun setupFingerprintVault(target: CryptedRepository) {
        val wrapRes = target.crypto.createWrapCipher()
        assertTrue("Expected Ready wrap cipher", wrapRes is CryptedCryptoEngine.KeyCipherResult.Ready)
        val res = target.setupFingerprintVault((wrapRes as CryptedCryptoEngine.KeyCipherResult.Ready).cipher)
        assertTrue("Expected fingerprint vault setup to succeed", res.isSuccess)
    }

    private suspend fun unlockFingerprintVault(target: CryptedRepository) {
        val unwrapRes = target.crypto.createUnwrapCipher(target.vaultDir)
        assertTrue("Expected Ready unwrap cipher", unwrapRes is CryptedCryptoEngine.KeyCipherResult.Ready)
        val res = target.unlockFingerprintVault((unwrapRes as CryptedCryptoEngine.KeyCipherResult.Ready).cipher)
        assertTrue("Expected fingerprint vault unlock to succeed", res.isSuccess)
    }

    @Test
    fun chunkedAesGcm_largeFileMultiChunk_andTamperRejection_andEmptyFile() {
        val crypto = CryptedCryptoEngine(context, testKeyOverride = testKey)
        val wrapCipher = (crypto.createWrapCipher() as CryptedCryptoEngine.KeyCipherResult.Ready).cipher
        val masterKey = crypto.initAndStoreMasterKey(vaultDir, wrapCipher)

        // 1. Multi-chunk file (> 3.5 MiB -> 4 chunks of 1 MiB)
        val bigData = ByteArray(3 * 1024 * 1024 + 512 * 1024 + 137)
        SecureRandom().nextBytes(bigData)
        val encBig = File(vaultDir, "big.crpt")
        val encRes = crypto.encryptStreamToFile(
            input = ByteArrayInputStream(bigData),
            destFile = encBig,
            masterKey = masterKey,
            fileId = "file-big-1"
        )
        assertEquals(4, encRes.chunkCount)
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

        // 2. Single-bit tamper must fail GCM authentication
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
            // Expected
        }

        // 3. Empty 0-byte file round-trips cleanly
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
    fun encryption_neverDeletesOriginalFile_andCreatesUnreadableEncryptedBlob() = runBlocking {
        setupFingerprintVault(repo)
        val secretContent = "TOP_SECRET_LINKUP_PAYLOAD_987654321".toByteArray(StandardCharsets.UTF_8)
        val srcFile = File(sourceDir, "secret_note.txt").apply { writeBytes(secretContent) }

        // 1. Corrupted blob during verification fails safely and leaves original intact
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
        assertTrue("Original file must remain untouched on failure", srcFile.exists())
        assertArrayEquals(secretContent, srcFile.readBytes())
        assertTrue(repo.items.value.isEmpty())

        // 2. Successful encryption MUST also keep the original file untouched (never auto-delete)
        val okResult = repo.encryptLocalFile(sourceFile = srcFile)
        assertTrue(okResult.isSuccess)
        val item = okResult.getOrThrow()
        assertTrue("Original file must NEVER be auto-deleted during encryption", srcFile.exists())
        assertArrayEquals(secretContent, srcFile.readBytes())
        assertFalse(item.originalRemoved)
        assertEquals(CryptedStatus.ENCRYPTED_ORIGINAL_EXISTS, item.status)

        // Confirm blob on disk is unreadable ciphertext inside protected private storage + .nomedia
        val blobBytes = File(repo.blobsDir, "${item.blobId}.crpt").readBytes()
        val blobString = String(blobBytes, StandardCharsets.ISO_8859_1)
        assertFalse(blobString.contains("TOP_SECRET_LINKUP_PAYLOAD"))
        assertTrue(File(vaultDir, ".nomedia").exists())
        assertTrue(File(repo.blobsDir, ".nomedia").exists())
        assertTrue(File(tempDir, ".nomedia").exists())

        // Confirm auth.json contains NO PIN, NO password, NO recovery hash, NO fallback .test_kek
        val authRaw = File(vaultDir, "auth.json").readText()
        assertFalse(authRaw.contains("salt"))
        assertFalse(authRaw.contains("recoveryHash"))
        assertTrue(authRaw.contains("FINGERPRINT_ONLY"))
        assertFalse("No plaintext fallback key file may exist", File(vaultDir, ".test_kek").exists())
    }

    @Test
    fun lockedVault_blocksDecryptPreviewImportAndDeleteUntilFingerprintUnlocked() = runBlocking {
        setupFingerprintVault(repo)
        val src = File(sourceDir, "guarded.txt").apply { writeText("Protected secret") }
        val item = repo.encryptLocalFile(src).getOrThrow()

        // Lock vault -> key cleared from memory
        repo.onLockOrBackground()
        assertFalse(repo.isVaultUnlocked())

        // All protected operations MUST fail when locked
        assertTrue(repo.materializeTempFileForViewing(item).isFailure)
        assertTrue(repo.encryptLocalFile(File(sourceDir, "extra.txt").apply { writeText("x") }).isFailure)
        try {
            repo.deleteEncryptedItems(setOf(item.id))
            fail("Deleting encrypted items must require unlocked fingerprint key")
        } catch (_: SecurityException) {
            // Expected
        }
        try {
            repo.restoreItems(CryptedRestoreRequest(listOf(item), destinationPath = restoreDir.absolutePath))
            fail("Restoring encrypted items must require unlocked fingerprint key")
        } catch (_: SecurityException) {
            // Expected
        }

        // Simulate app restart with fresh repository instance -> existing encrypted items still load after fingerprint unlock
        val restartedRepo = createTestRepository(vaultDir, tempDir, testKey)
        assertFalse(restartedRepo.isVaultUnlocked())
        assertTrue(restartedRepo.isConfigured())
        unlockFingerprintVault(restartedRepo)
        assertTrue(restartedRepo.isVaultUnlocked())
        assertEquals(1, restartedRepo.items.value.size)
        assertEquals("guarded.txt", restartedRepo.items.value.first().name)
        val preview = restartedRepo.materializeTempFileForViewing(restartedRepo.items.value.first()).getOrThrow()
        assertEquals("Protected secret", preview.readText())
        restartedRepo.onLockOrBackground()
        assertFalse("Temp decrypted preview must be wiped on lock", preview.exists())
    }

    @Test
    fun folderImportAndRestore_preservesNestedHierarchyAndKeepsOriginals() = runBlocking {
        setupFingerprintVault(repo)
        val topFolder = File(sourceDir, "PrivateTrip").apply { mkdirs() }
        val nested = File(topFolder, "Receipts").apply { mkdirs() }
        val photoFile = File(topFolder, "photo.jpg").apply { writeBytes("FAKE_JPEG_DATA_12345".toByteArray()) }
        val pdfFile = File(nested, "hotel.pdf").apply { writeBytes("FAKE_PDF_DATA_67890".toByteArray()) }

        val pending = repo.inspectFileForImport(topFolder)!!
        assertTrue(pending.isFolder)
        assertEquals(2, pending.childCount)

        val encRes = repo.importPendingItems(listOf(pending))
        assertEquals(2, encRes.succeeded)
        assertEquals(0, encRes.originalsRemoved)
        assertEquals(2, encRes.originalsStillExist)
        assertEquals(0, encRes.failed)
        assertTrue("Original folder and files must remain intact", topFolder.exists())
        assertTrue(photoFile.exists())
        assertTrue(pdfFile.exists())

        val rootFolderItem = repo.items.value.first { it.isFolder && it.name == "PrivateTrip" }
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
        assertTrue("Encrypted copy must stay in vault", repo.items.value.isNotEmpty())
    }

    @Test
    fun duplicatePrevention_andCrashRecovery_workSafely() = runBlocking {
        setupFingerprintVault(repo)
        val f1 = File(sourceDir, "doc.txt").apply { writeText("Hello private world") }
        assertTrue(repo.encryptLocalFile(f1).isSuccess)

        // Same file imported again -> duplicate skipped
        assertTrue(repo.encryptLocalFile(f1).isFailure)
        assertEquals(1, repo.items.value.size)

        val staleTemp = File(tempDir, "stale_preview.jpg").apply { writeText("leaked") }
        val orphanPart = File(repo.blobsDir, "orphan.crpt.part").apply { writeText("partial") }
        val cleaned = repo.performStartupRecovery()
        assertTrue(cleaned >= 1)
        assertFalse(staleTemp.exists())
        assertFalse(orphanPart.exists())
        assertEquals(1, repo.items.value.size)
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
    fun encryptedBackupExportImport_rejectsWrongPassword_andRestoresIntoFreshVault() = runBlocking {
        setupFingerprintVault(repo)
        val src = File(sourceDir, "contract.pdf").apply { writeBytes("PDF_CONTRACT_BODY_2026".toByteArray()) }
        repo.encryptLocalFile(src).getOrThrow()

        val backupFile = File(workDir, "backup.crptbak")
        val exportRes = FileOutputStream(backupFile).use { out ->
            repo.exportEncryptedBackup(out, "StrongBackup#2026".toCharArray())
        }
        assertTrue(exportRes.success)

        val key2 = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val vault2Dir = File(workDir, "vault2").apply { mkdirs() }
        val tmp2Dir = File(workDir, "tmp2").apply { mkdirs() }
        val repo2 = createTestRepository(vault2Dir, tmp2Dir, key2)
        setupFingerprintVault(repo2)

        val badImport = backupFile.inputStream().use { repo2.importEncryptedBackup(it, "WrongPassword".toCharArray()) }
        assertFalse(badImport.success)
        assertTrue(repo2.items.value.isEmpty())

        val goodImport = backupFile.inputStream().use { repo2.importEncryptedBackup(it, "StrongBackup#2026".toCharArray()) }
        assertTrue(goodImport.success)
        assertEquals(1, repo2.items.value.size)
        val preview = repo2.materializeTempFileForViewing(repo2.items.value.first()).getOrThrow()
        assertEquals("PDF_CONTRACT_BODY_2026", preview.readText())
        repo2.wipeAllTempFiles()
    }

    @Test
    fun authScreen_noPinOrPasswordOffered_andCancelOrFailedNeverUnlocks() {
        runBlocking { setupFingerprintVault(repo) }
        repo.onLockOrBackground()
        var exited = false

        BiometricAuthHelper.testStrongAuthenticateOverride = { _, _, _, onResult ->
            onResult(StrongFingerprintAuthResult.Cancelled)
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
        assertTrue(
            "PIN input must NOT exist",
            composeRule.onAllNodesWithText("PIN", substring = false).fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            "Password input must NOT exist",
            composeRule.onAllNodesWithText("Password", substring = false).fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            "Recovery code option must NOT exist",
            composeRule.onAllNodesWithText("Recovery Code", substring = true).fetchSemanticsNodes().isEmpty()
        )
        assertFalse("Cancelled fingerprint must NEVER unlock vault", repo.isVaultUnlocked())

        // Failed fingerprint must NEVER unlock vault
        BiometricAuthHelper.testStrongAuthenticateOverride = { _, _, _, onResult ->
            onResult(StrongFingerprintAuthResult.Failed("Fingerprint not recognized."))
        }
        composeRule.onNodeWithTag("crypted_biometric_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("crypted_lock_screen").assertIsDisplayed()
        assertFalse("Failed fingerprint must NEVER unlock vault", repo.isVaultUnlocked())

        // Cancel & Exit closes Crypted without unlocking
        composeRule.onNodeWithTag("crypted_cancel_button").performClick()
        assertTrue("Cancel must exit CRYPTED", exited)
        assertFalse(repo.isVaultUnlocked())
    }

    @Test
    fun authScreen_whenNoFingerprintEnrolled_blocksAccessAndShowsSettingsButton() {
        BiometricAuthHelper.testStrongFingerprintStatusOverride = StrongFingerprintStatus.NoneEnrolled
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
                    initiallyUnlockedForTesting = false
                )
            }
        }
        composeRule.onNodeWithTag("crypted_setup_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("crypted_open_fingerprint_settings_button").assertIsDisplayed()
        assertFalse(repo.isVaultUnlocked())
    }

    @Test
    fun authScreen_whenFingerprintSucceeds_unlocksVaultWithCryptoCipher() {
        runBlocking { setupFingerprintVault(repo) }
        repo.onLockOrBackground()
        assertFalse(repo.isVaultUnlocked())

        BiometricAuthHelper.testStrongAuthenticateOverride = { _, _, cipher, onResult ->
            onResult(StrongFingerprintAuthResult.Succeeded(cipher))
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
                    initiallyUnlockedForTesting = false
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("crypted_import_button").assertIsDisplayed()
        assertTrue("Vault should unlock after strong fingerprint success", repo.isVaultUnlocked())
    }

    @Test
    fun importButton_opensInternalLinkUpFileBrowser_andNotSystemPicker() {
        runBlocking { setupFingerprintVault(repo) }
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
        composeRule.onNodeWithTag("crypted_import_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("crypted_file_browser_screen").assertIsDisplayed()
    }

    @Test
    fun internalFileBrowser_excludesProtectedDirs_andSupportsMultiFileAndFolderSelection() {
        val fakeInternal = File(workDir, "internal").apply { mkdirs() }
        val pics = File(fakeInternal, "Pictures").apply { mkdirs() }
        val docs = File(fakeInternal, "Documents").apply { mkdirs() }
        val nested = File(docs, "Tax").apply { mkdirs() }
        val fileA = File(fakeInternal, "notes.txt").apply { writeText("alpha") }
        val fileB = File(pics, "cat.jpg").apply { writeText("jpeg-bytes") }
        val fileC = File(nested, "2026.pdf").apply { writeText("pdf-bytes") }

        // Protected directories that MUST be excluded
        val androidData = File(fakeInternal, "Android/data").apply { mkdirs() }
        val vaultHidden = File(fakeInternal, ".crypted_vault").apply { mkdirs() }
        File(androidData, "secret.db").writeText("blocked")
        File(vaultHidden, "blob.crpt").writeText("blocked")

        assertTrue(CryptedFileBrowserHelper.isProtectedOrRestricted(androidData, emptySet()))
        assertTrue(CryptedFileBrowserHelper.isProtectedOrRestricted(vaultHidden, emptySet()))

        val loaded = CryptedFileBrowserHelper.listDirectory(fakeInternal, emptySet())
        assertTrue(loaded is com.example.crypted.ui.CryptedDirLoadState.Loaded)
        val names = (loaded as com.example.crypted.ui.CryptedDirLoadState.Loaded).entries.map { it.name }
        assertFalse(".crypted_vault must be excluded", names.contains(".crypted_vault"))
        assertTrue(names.contains("Documents"))
        assertTrue(names.contains("Pictures"))
        assertTrue(names.contains("notes.txt"))

        // Summary deduplicates nested selections inside selected folders
        val summary = CryptedFileBrowserHelper.summarizeSelection(
            selectedPaths = setOf(fileA.absolutePath, docs.absolutePath, fileC.absolutePath),
            appPrivateRoots = emptySet()
        )
        assertEquals(1, summary.folderCount)
        assertEquals(2, summary.fileCount) // fileA + fileC (not double-counted)
        assertEquals(2, summary.effectiveTargets.size)

        // Interactive Compose test: select individual file + entire folder and confirm
        var confirmed: List<File> = emptyList()
        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                CryptedFileBrowserScreen(
                    onConfirmSelection = { confirmed = it },
                    onCancel = {},
                    testRootsOverride = listOf(
                        CryptedStorageRoot(
                            id = fakeInternal.absolutePath,
                            label = "Internal Storage",
                            directory = fakeInternal,
                            type = CryptedStorageRootType.INTERNAL,
                            isReadable = true
                        )
                    )
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("crypted_browser_check_notes.txt").performClick()
        composeRule.onNodeWithTag("crypted_browser_check_Documents").performClick()
        composeRule.onNodeWithTag("crypted_browser_check_Pictures").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("3 file(s) • 2 folder(s)").assertIsDisplayed()
        composeRule.onNodeWithTag("crypted_browser_confirm_button").performClick()
        assertEquals(3, confirmed.size)
        assertTrue(confirmed.any { it.name == "notes.txt" })
        assertTrue(confirmed.any { it.name == "Documents" })
        assertTrue(confirmed.any { it.name == "Pictures" })
        assertTrue(fileB.exists())
    }

    @Test
    fun vipIntegration_registersCrypted_andPreservesDataWhenExpired() = runBlocking {
        val vaultManager = VaultManager(context)
        assertTrue("crypted" in VipConstants.OFFICIAL_VIP_TOOL_IDS)
        assertEquals(9, VipConstants.OFFICIAL_VIP_TOOL_IDS.size)
        assertTrue(vaultManager.isVipTool("crypted"))

        setupFingerprintVault(repo)
        val f = File(sourceDir, "vip_secret.txt").apply { writeText("Keep safe after expiry") }
        val item = repo.encryptLocalFile(f).getOrThrow()
        val blobFile = File(repo.blobsDir, "${item.blobId}.crpt")
        assertTrue(blobFile.exists())

        var upgradeClicked = false
        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                CryptedScreen(
                    isPremiumActive = false,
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
    fun unlockedScreen_displaysCategoriesSearchImportAndDecrypt() {
        runBlocking { setupFingerprintVault(repo) }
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
        assertEquals(0, window.attributes.flags and secureFlag)

        composeRule.runOnIdle { stealthState.value = true }
        composeRule.waitForIdle()
        assertNotEquals(0, window.attributes.flags and secureFlag)

        composeRule.runOnIdle { stealthState.value = false }
        composeRule.waitForIdle()
        assertEquals(0, window.attributes.flags and secureFlag)
    }
}
