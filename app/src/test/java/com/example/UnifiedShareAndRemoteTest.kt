package com.example

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.RemoteShareSessionEntity
import com.example.data.local.TransferHistoryRepository
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.StorageSource
import com.example.share.LinkUpShareManager
import com.example.share.ShareScreenDestination
import com.example.share.engine.RemoteSessionAccessResult
import com.example.share.engine.RemoteShareEngine
import com.example.share.model.FileManifestItem
import com.example.share.model.TransferMode
import com.example.share.model.TransferState
import com.example.ui.components.UnifiedSharePickerDialog
import com.example.ui.screens.share.RemoteShareConfigScreen
import com.example.ui.screens.share.TransferResultsScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class UnifiedShareAndRemoteTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var testDb: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var tempFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Application>()
        testDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        tempFile = File(context.cacheDir, "share_payload_${System.nanoTime()}.txt").apply {
            writeText("LinkUp Unified Share Payload Content")
        }
    }

    @After
    fun tearDown() {
        scope.cancel()
        testDb.close()
        tempFile.delete()
    }

    private fun setOnline(online: Boolean) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = Shadows.shadowOf(cm)
        val activeNetwork = cm.activeNetwork
        if (online && activeNetwork != null) {
            val caps = ShadowNetworkCapabilities.newInstance()
            Shadows.shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            shadowCm.setNetworkCapabilities(activeNetwork, caps)
        } else if (activeNetwork != null) {
            shadowCm.setNetworkCapabilities(activeNetwork, null)
        }
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, label: () -> String = { "" }, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(25L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val extra = label()
        assertTrue(
            if (extra.isNotBlank()) "Condition was not satisfied within ${timeoutMs}ms ($extra)"
            else "Condition was not satisfied within ${timeoutMs}ms",
            predicate()
        )
    }

    @Test
    fun unifiedSharePickerDialog_neverAutoSelects_andRoutesBothModes() {
        val sampleItem = FileItem(
            id = "sample_1",
            name = tempFile.name,
            path = tempFile.absolutePath,
            sizeBytes = tempFile.length(),
            modifiedTime = tempFile.lastModified(),
            isDirectory = false,
            extension = "txt",
            category = FileCategory.DOCUMENTS,
            source = StorageSource.LOCAL,
            mimeType = "text/plain",
            parentDirectory = tempFile.parent.orEmpty()
        )

        val dialogFiles = mutableStateOf<List<FileItem>?>(listOf(sampleItem))
        var linkUpChosenCount = 0
        var remoteChosenCount = 0
        var otherAppsChosenCount = 0

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                dialogFiles.value?.let { files ->
                    UnifiedSharePickerDialog(
                        files = files,
                        onDismiss = { dialogFiles.value = null },
                        onSelectLinkUpShare = { linkUpChosenCount += it.size },
                        onSelectRemoteShare = { remoteChosenCount += it.size },
                        onSelectOtherApps = { otherAppsChosenCount += it.size }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // No option is auto-selected before user interaction
        assertEquals(0, linkUpChosenCount)
        assertEquals(0, remoteChosenCount)
        assertEquals(0, otherAppsChosenCount)
        val linkupBounds = composeRule.onNodeWithTag("unified_share_linkup_option")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val remoteBounds = composeRule.onNodeWithTag("unified_share_remote_option")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val otherBounds = composeRule.onNodeWithTag("unified_share_other_apps_option")
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot

        // Enforce exact vertical order: Linkup Share -> Remote Share -> Other apps
        assertTrue(linkupBounds.top < remoteBounds.top)
        assertTrue(remoteBounds.top < otherBounds.top)

        // Clicking LinkUp Share selects it and dismisses dialog
        composeRule.onNodeWithTag("unified_share_linkup_option").performClick()
        composeRule.waitForIdle()
        assertEquals(1, linkUpChosenCount)
        assertEquals(0, remoteChosenCount)
        assertEquals(0, otherAppsChosenCount)
        assertEquals(0, composeRule.onAllNodesWithTag("unified_share_dialog").fetchSemanticsNodes().size)

        // Re-open and click Remote Share
        dialogFiles.value = listOf(sampleItem)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("unified_share_remote_option").performClick()
        composeRule.waitForIdle()
        assertEquals(1, linkUpChosenCount)
        assertEquals(1, remoteChosenCount)
        assertEquals(0, otherAppsChosenCount)

        // Re-open and click Share with other apps
        dialogFiles.value = listOf(sampleItem)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("unified_share_other_apps_option").performClick()
        composeRule.waitForIdle()
        assertEquals(1, linkUpChosenCount)
        assertEquals(1, remoteChosenCount)
        assertEquals(1, otherAppsChosenCount)
    }

    @Test
    fun linkUpShareManager_stageInitialShare_routesCorrectlyForBothModes() {
        val manager = LinkUpShareManager(context)
        val item = FileItem(
            id = "staged_1",
            name = tempFile.name,
            path = tempFile.absolutePath,
            sizeBytes = tempFile.length(),
            modifiedTime = tempFile.lastModified(),
            isDirectory = false,
            extension = "txt",
            category = FileCategory.DOCUMENTS,
            source = StorageSource.LOCAL,
            mimeType = "text/plain",
            parentDirectory = tempFile.parent.orEmpty()
        )

        manager.stageInitialShare(listOf(item), TransferMode.NEARBY_WIFI)
        assertEquals(TransferMode.NEARBY_WIFI, manager.activeMode.value)
        assertEquals(ShareScreenDestination.FILE_SELECTION, manager.currentScreen.value)
        assertEquals(1, manager.selectedFiles.value.size)

        manager.stageInitialShare(listOf(item), TransferMode.REMOTE_SECURE)
        assertEquals(TransferMode.REMOTE_SECURE, manager.activeMode.value)
        assertEquals(ShareScreenDestination.REMOTE_SHARE_CONFIG, manager.currentScreen.value)
        assertEquals(1, manager.selectedFiles.value.size)
        manager.cleanup()
    }

    @Test
    fun remoteShareEngine_enforcesConnectivityPasscodeExpirationLimitAndRevocation() {
        val historyRepo = TransferHistoryRepository(testDb.transferRecordDao())
        val engine = RemoteShareEngine(
            context = context,
            historyRepository = historyRepo,
            scope = scope,
            sessionDao = testDb.remoteShareSessionDao()
        )
        engine.setPremiumStatus(true)

        val manifestItems = listOf(
            FileManifestItem(
                fileId = "m1",
                fileName = tempFile.name,
                declaredSizeBytes = tempFile.length(),
                mimeType = "text/plain",
                localFilePath = tempFile.absolutePath
            )
        )

        // 1. Offline attempt must fail cleanly
        setOnline(false)
        var offlineErr: String? = null
        engine.createRemoteTransfer(
            senderEmail = "sender@linkup.app",
            recipientEmail = "peer@linkup.app",
            items = manifestItems,
            onSuccess = {},
            onError = { offlineErr = it }
        )
        assertTrue(!offlineErr.isNullOrBlank())

        // 2. Online creation with passcode and download limit = 1 succeeds and persists to Room
        setOnline(true)
        var createdAccessCode: String? = null
        var createdInvitationId: String? = null
        engine.createRemoteTransfer(
            senderEmail = "sender@linkup.app",
            recipientEmail = "peer@linkup.app",
            items = manifestItems,
            expirationHours = 12L,
            downloadLimit = 1,
            passcode = "4829",
            onSuccess = {
                createdAccessCode = it.accessCode
                createdInvitationId = it.invitationId
            },
            onError = {}
        )

        waitUntil { createdAccessCode != null && engine.transferState.value == TransferState.COMPLETED }
        val code = createdAccessCode!!
        val invId = createdInvitationId!!

        runBlocking {
            // Wrong passcode denied
            val wrongPass = engine.verifyAndAccessSession(code, "0000")
            assertTrue(wrongPass is RemoteSessionAccessResult.Denied)

            // Correct passcode succeeds and increments download count to 1
            val validAccess = engine.verifyAndAccessSession(code, "4829")
            assertTrue(validAccess is RemoteSessionAccessResult.Valid)

            // Download limit (1) now reached -> next attempt denied
            val overLimit = engine.verifyAndAccessSession(code, "4829")
            assertTrue(overLimit is RemoteSessionAccessResult.Denied)

            // Revoking a separate active session blocks access
            val secondSession = RemoteShareSessionEntity(
                invitationId = "inv_revoke_check",
                transferId = "tr_revoke",
                shareUrl = "https://linkup.share/r/inv_revoke_check",
                accessCode = "REVOKE1",
                senderLabel = "sender@linkup.app",
                recipientLabel = "",
                fileNamesSummary = tempFile.name,
                fileManifestJson = RemoteShareEngine.serializeManifestItems(manifestItems),
                totalBytes = tempFile.length(),
                fileCount = 1,
                createdAtMillis = System.currentTimeMillis() - 10_000L,
                expiresAtMillis = System.currentTimeMillis() + 3_600_000L,
                maxDownloads = 5,
                downloadCount = 0,
                status = RemoteShareSessionEntity.STATUS_ACTIVE,
                passcodeHash = null
            )
            testDb.remoteShareSessionDao().upsert(secondSession)
            assertTrue(engine.revokeRemoteSession("inv_revoke_check"))
            val afterRevoke = engine.verifyAndAccessSession("REVOKE1")
            assertTrue(afterRevoke is RemoteSessionAccessResult.Denied)

            // Expired session check
            testDb.remoteShareSessionDao().upsert(
                secondSession.copy(
                    invitationId = "inv_expired_check",
                    accessCode = "EXPIRE1",
                    status = RemoteShareSessionEntity.STATUS_ACTIVE,
                    expiresAtMillis = System.currentTimeMillis() - 1_000L
                )
            )
            val afterExpiry = engine.verifyAndAccessSession("EXPIRE1")
            assertTrue(afterExpiry is RemoteSessionAccessResult.Denied)
            assertEquals(RemoteShareSessionEntity.STATUS_ACTIVE, testDb.remoteShareSessionDao().getById(invId)?.status)
        }
    }

    @Test
    fun remoteShareScreens_exposeCopyAndRevokeActions() {
        setOnline(true)
        val manager = LinkUpShareManager(context)
        manager.remoteEngine.setPremiumStatus(true)
        val manifestItem = FileManifestItem(
            fileId = "ui_m1",
            fileName = tempFile.name,
            declaredSizeBytes = tempFile.length(),
            mimeType = "text/plain",
            localFilePath = tempFile.absolutePath
        )

        var createdInvId: String? = null
        manager.remoteEngine.createRemoteTransfer(
            senderEmail = "sender@linkup.app",
            recipientEmail = "receiver@linkup.app",
            items = listOf(manifestItem),
            onSuccess = { createdInvId = it.invitationId },
            onError = {}
        )
        waitUntil { createdInvId != null && manager.remoteState.value == TransferState.COMPLETED }
        manager.setSelectedFiles(listOf(manifestItem))
        manager.navigateTo(ShareScreenDestination.TRANSFER_RESULTS)

        val showConfig = mutableStateOf(false)
        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                if (showConfig.value) {
                    RemoteShareConfigScreen(shareManager = manager)
                } else {
                    TransferResultsScreen(shareManager = manager)
                }
            }
        }
        composeRule.waitForIdle()

        // Force remote mode UI active on TransferResultsScreen
        manager.stageInitialShare(
            listOf(
                FileItem(
                    id = "ui_m1",
                    name = tempFile.name,
                    path = tempFile.absolutePath,
                    sizeBytes = tempFile.length(),
                    modifiedTime = tempFile.lastModified(),
                    isDirectory = false,
                    extension = "txt",
                    category = FileCategory.DOCUMENTS,
                    mimeType = "text/plain",
                    parentDirectory = tempFile.parent.orEmpty()
                )
            ),
            TransferMode.REMOTE_SECURE
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("result_copy_remote_link_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("result_revoke_remote_link_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("result_copy_remote_link_btn").performClick()

        // Verify RemoteShareConfigScreen shows persisted session card with Copy button
        showConfig.value = true
        composeRule.waitForIdle()

        val invId = createdInvId!!
        waitUntil {
            composeRule.onNodeWithTag("remote_share_config_screen")
                .let { list ->
                    runCatching { list.performScrollToNode(hasTestTag("copy_remote_link_$invId")) }.isSuccess
                }
        }
        composeRule.onNodeWithTag("copy_remote_link_$invId").assertIsDisplayed()
        composeRule.onNodeWithTag("copy_remote_link_$invId").performClick()
        manager.cleanup()
    }
}
