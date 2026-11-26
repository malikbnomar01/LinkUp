package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.data.cloud.CloudAccount
import com.example.data.cloud.CloudAccountProfile
import com.example.data.cloud.CloudAccountStore
import com.example.data.cloud.CloudBreadcrumb
import com.example.data.cloud.CloudBrowserError
import com.example.data.cloud.CloudBrowserUiState
import com.example.data.cloud.CloudConnectionStatus
import com.example.data.cloud.CloudFileItem
import com.example.data.cloud.CloudOAuthPendingSession
import com.example.data.cloud.CloudOperationResult
import com.example.data.cloud.CloudProvider
import com.example.data.cloud.CloudProviderClient
import com.example.data.cloud.CloudStorageRepository
import com.example.data.cloud.CloudTokenBundle
import com.example.data.cloud.CloudTokenVault
import com.example.data.cloud.EphemeralAesGcmTokenCipher
import com.example.data.cloud.NetworkConnectivityChecker
import com.example.data.cloud.OAuthCompletionResult
import com.example.data.cloud.OAuthPkceHelper
import com.example.ui.screens.cloud.CloudFileBrowserScreen
import com.example.ui.screens.cloud.CloudStorageScreen
import com.example.ui.theme.LinkUpTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.InputStream
import java.io.OutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class CloudStorageSystemTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.filesDir, "cloud_test_${System.nanoTime()}").apply { mkdirs() }
        context.getSharedPreferences("cloud_token_vault", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("cloud_accounts_store", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("cloud_oauth_pending", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
        context.getSharedPreferences("cloud_token_vault", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("cloud_accounts_store", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("cloud_oauth_pending", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun googleDrivePkceGenerationLoginHintAndRedirectValidationWork() {
        assertEquals(listOf(CloudProvider.GOOGLE_DRIVE), CloudProvider.entries)

        val pkce = OAuthPkceHelper.generatePkcePair()
        assertTrue(pkce.codeVerifier.length >= 43)
        assertEquals(pkce.codeChallenge, OAuthPkceHelper.computeS256Challenge(pkce.codeVerifier))

        val session = CloudOAuthPendingSession(
            providerId = CloudProvider.GOOGLE_DRIVE.id,
            state = "state_xyz_123",
            codeVerifier = pkce.codeVerifier,
            redirectUri = CloudProvider.GOOGLE_DRIVE.redirectUri,
            loginHint = "alex@gmail.com"
        )
        val authUri = OAuthPkceHelper.buildAuthorizationUri(
            provider = CloudProvider.GOOGLE_DRIVE,
            clientId = "sample_google_client",
            pendingSession = session
        )
        assertEquals("code", authUri.getQueryParameter("response_type"))
        assertEquals("sample_google_client", authUri.getQueryParameter("client_id"))
        assertEquals("S256", authUri.getQueryParameter("code_challenge_method"))
        assertEquals(pkce.codeChallenge, authUri.getQueryParameter("code_challenge"))
        assertEquals("offline", authUri.getQueryParameter("access_type"))
        assertEquals("consent select_account", authUri.getQueryParameter("prompt"))
        assertEquals("alex@gmail.com", authUri.getQueryParameter("login_hint"))

        val successRedirect = Uri.parse(
            "${CloudProvider.GOOGLE_DRIVE.redirectUri}?code=auth_code_99&state=state_xyz_123"
        )
        val parsed = OAuthPkceHelper.parseRedirectUri(successRedirect)
        assertNotNull(parsed)
        assertEquals(CloudProvider.GOOGLE_DRIVE, parsed!!.provider)
        assertEquals("auth_code_99", parsed.code)
        assertEquals("state_xyz_123", parsed.state)
        assertFalse(parsed.isCancelled)

        val cancelledRedirect = Uri.parse(
            "${CloudProvider.GOOGLE_DRIVE.redirectUri}?error=access_denied&state=state_xyz_123"
        )
        val parsedCancel = OAuthPkceHelper.parseRedirectUri(cancelledRedirect)
        assertNotNull(parsedCancel)
        assertTrue(parsedCancel!!.isCancelled)
    }

    @Test
    fun tokenVaultEncryptsTokensAndAuthModeAndExcludesFromBackups() {
        val vault = CloudTokenVault(context, EphemeralAesGcmTokenCipher())
        val rawAccess = "ya29.secret_access_token_value"
        val rawRefresh = "1//0g_secret_refresh_token"
        vault.saveTokens(
            accountId = "acc_1",
            bundle = CloudTokenBundle(
                accessToken = rawAccess,
                refreshToken = rawRefresh,
                expiresAtEpochMs = System.currentTimeMillis() + 3600_000L,
                loginUser = "alex@gmail.com",
                authMode = CloudTokenBundle.AUTH_MODE_GOOGLE_PLAY
            )
        )

        val prefs = context.getSharedPreferences("cloud_token_vault", Context.MODE_PRIVATE)
        val storedCipher = prefs.getString("tok_acc_1", "").orEmpty()
        assertTrue(storedCipher.isNotBlank())
        assertFalse(storedCipher.contains(rawAccess))
        assertFalse(storedCipher.contains(rawRefresh))

        val loaded = vault.getTokens("acc_1")
        assertNotNull(loaded)
        assertEquals(rawAccess, loaded!!.accessToken)
        assertEquals(rawRefresh, loaded.refreshToken)
        assertEquals("alex@gmail.com", loaded.loginUser)
        assertEquals(CloudTokenBundle.AUTH_MODE_GOOGLE_PLAY, loaded.authMode)

        vault.removeTokens("acc_1")
        assertNull(vault.getTokens("acc_1"))

        val backupXml = context.resources.getXml(R.xml.backup_rules)
        val backupText = readXmlResourceText(backupXml)
        assertTrue(backupText.contains("cloud_token_vault.xml"))
        assertTrue(backupText.contains("cloud_accounts_store.xml"))
        assertTrue(backupText.contains("cloud_oauth_pending.xml"))

        val extractionXml = context.resources.getXml(R.xml.data_extraction_rules)
        val extractionText = readXmlResourceText(extractionXml)
        assertTrue(extractionText.contains("cloud_token_vault.xml"))
        assertTrue(extractionText.contains("cloud_accounts_store.xml"))
        assertTrue(extractionText.contains("cloud_oauth_pending.xml"))
    }

    @Test
    fun repositoryConnectsWithGmailAccessTokenRefreshesSilentlyAndHandlesFileOps() = runBlocking {
        var online = true
        var silentRefreshCallCount = 0
        var silentRefreshedToken: String? = "silent_play_tok_2"
        val fakeClient = FakeCloudProviderClient(CloudProvider.GOOGLE_DRIVE)
        val vault = CloudTokenVault(context, EphemeralAesGcmTokenCipher())
        val store = CloudAccountStore(context)
        val repo = CloudStorageRepository(
            context = context,
            tokenVault = vault,
            accountStore = store,
            connectivityChecker = object : NetworkConnectivityChecker {
                override fun isOnline(): Boolean = online
            },
            silentGoogleTokenRefresher = { _ ->
                silentRefreshCallCount++
                silentRefreshedToken
            },
            clients = listOf(fakeClient)
        )

        // Direct Gmail Google Play token connection (no browser OAuth needed)
        val playConnected = repo.connectGoogleDriveWithAccessToken(
            accessToken = "ya29.native_play_token",
            loginHintEmail = "alex@gmail.com"
        )
        assertTrue(playConnected is OAuthCompletionResult.Connected)
        val account = (playConnected as OAuthCompletionResult.Connected).account
        assertEquals("alex@gmail.com", account.emailOrUsername)
        assertEquals(
            CloudTokenBundle.AUTH_MODE_GOOGLE_PLAY,
            vault.getTokens(account.id)?.authMode
        )

        // Upload a local file & download back
        val srcFile = File(tempDir, "notes.txt").apply { writeText("hello google drive") }
        val uploadRes = repo.uploadLocalFile(account.id, CloudProvider.GOOGLE_DRIVE.rootFolderId(), srcFile, "text/plain")
        assertTrue(uploadRes is CloudOperationResult.Success)
        val uploadedItem = (uploadRes as CloudOperationResult.Success).data
        assertEquals("notes.txt", uploadedItem.name)

        // Create folder, list, rename, copy, move, download, delete
        assertTrue(repo.createFolder(account.id, CloudProvider.GOOGLE_DRIVE.rootFolderId(), "Work") is CloudOperationResult.Success)
        val listRes = repo.listFolder(account.id, CloudProvider.GOOGLE_DRIVE.rootFolderId())
        assertTrue(listRes is CloudOperationResult.Success)
        val listed = (listRes as CloudOperationResult.Success).data
        assertEquals(2, listed.size)
        val workFolder = listed.first { it.isDirectory }
        val remoteDoc = listed.first { !it.isDirectory }

        val dlDir = File(tempDir, "downloads").apply { mkdirs() }
        val dlRes = repo.downloadCloudFile(account.id, remoteDoc, dlDir)
        assertTrue(dlRes is CloudOperationResult.Success)
        val downloadedLocal = (dlRes as CloudOperationResult.Success).data
        assertEquals("hello google drive", downloadedLocal.readText())
        assertEquals(downloadedLocal.absolutePath, repo.getDownloadedPath(account.id, remoteDoc.id))

        assertTrue(repo.renameItem(account.id, remoteDoc, "notes_renamed.txt") is CloudOperationResult.Success)
        assertTrue(repo.copyItem(account.id, remoteDoc.copy(name = "notes_renamed.txt"), workFolder.remotePath) is CloudOperationResult.Success)
        assertTrue(repo.moveItem(account.id, remoteDoc.copy(name = "notes_renamed.txt"), workFolder.remotePath) is CloudOperationResult.Success)
        assertTrue(repo.deleteItem(account.id, remoteDoc) is CloudOperationResult.Success)

        // Expired Google Play token silently refreshes via AuthorizationClient
        vault.saveTokens(
            account.id,
            CloudTokenBundle(
                accessToken = "old_play_tok",
                refreshToken = "",
                expiresAtEpochMs = System.currentTimeMillis() - 5_000L,
                loginUser = "alex@gmail.com",
                authMode = CloudTokenBundle.AUTH_MODE_GOOGLE_PLAY
            )
        )
        val silentRefreshRes = repo.listFolder(account.id, CloudProvider.GOOGLE_DRIVE.rootFolderId())
        assertTrue(silentRefreshRes is CloudOperationResult.Success)
        assertEquals(1, silentRefreshCallCount)
        assertEquals("silent_play_tok_2", vault.getTokens(account.id)?.accessToken)

        // Failed silent refresh marks account EXPIRED
        silentRefreshedToken = null
        vault.saveTokens(
            account.id,
            CloudTokenBundle(
                accessToken = "bad_tok",
                refreshToken = "",
                expiresAtEpochMs = System.currentTimeMillis() - 5_000L,
                loginUser = "alex@gmail.com",
                authMode = CloudTokenBundle.AUTH_MODE_GOOGLE_PLAY
            )
        )
        val expiredRes = repo.listFolder(account.id, CloudProvider.GOOGLE_DRIVE.rootFolderId())
        assertTrue(expiredRes is CloudOperationResult.SessionExpired)
        assertEquals(CloudConnectionStatus.EXPIRED, repo.accounts.value.first().status)

        // Offline failure returns Offline
        online = false
        val offlineRes = repo.listFolder(account.id, CloudProvider.GOOGLE_DRIVE.rootFolderId())
        assertTrue(offlineRes is CloudOperationResult.Offline)
        online = true

        // Access Revoked updates status to REVOKED
        fakeClient.simulateRevokedOnList = true
        vault.saveTokens(
            account.id,
            CloudTokenBundle(
                accessToken = "revoked_tok",
                refreshToken = "valid_refresh_tok",
                expiresAtEpochMs = System.currentTimeMillis() + 3600_000L,
                loginUser = "alex@gmail.com",
                authMode = CloudTokenBundle.AUTH_MODE_OAUTH_PKCE
            )
        )
        val revokedRes = repo.listFolder(account.id, CloudProvider.GOOGLE_DRIVE.rootFolderId())
        assertTrue(revokedRes is CloudOperationResult.AccessRevoked)
        assertEquals(CloudConnectionStatus.REVOKED, repo.accounts.value.first().status)

        // Disconnect removes tokens & account cleanly
        repo.disconnectAccount(account.id)
        assertTrue(repo.accounts.value.isEmpty())
        assertNull(vault.getTokens(account.id))
    }

    @Test
    fun cloudStorageScreenDisplaysGoogleDriveOnlyAndSimpleGmailSignIn() {
        var requestedGmailHint: String? = null
        var signInCount = 0

        composeRule.setContent {
            LinkUpTheme {
                CloudStorageScreen(
                    accounts = emptyList(),
                    browserState = CloudBrowserUiState(),
                    activeTransfers = emptyList(),
                    isConnectingAuth = false,
                    authErrorMessage = null,
                    onBackToQuickAccess = {},
                    onOpenAccountFolder = {},
                    onCloseAccountBrowser = {},
                    onNavigateIntoFolder = {},
                    onNavigateBackFolder = { false },
                    onNavigateToBreadcrumb = {},
                    onRefreshCurrentFolder = {},
                    onRefreshAccount = {},
                    onDisconnectAccount = {},
                    onOpenCloudFile = {},
                    onDownloadCloudFile = {},
                    onShareCloudFile = {},
                    onUploadSelectedUri = { _, _, _ -> },
                    onCreateCloudFolder = {},
                    onRenameCloudItem = { _, _ -> },
                    onMoveCloudItem = { _, _ -> },
                    onCopyCloudItem = { _, _ -> },
                    onDeleteCloudItem = {},
                    onListSubfoldersForPicker = { _, _ -> emptyList() },
                    onCancelTransfer = {},
                    onDismissTransfer = {},
                    onSignInWithGoogle = { hint, _ ->
                        requestedGmailHint = hint
                        signInCount++
                    },
                    onCancelGoogleAuth = {},
                    onClearAuthError = {},
                    onShowMessage = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cloud_empty_accounts_card").assertIsDisplayed()
        composeRule.onNodeWithTag("cloud_empty_gmail_input").assertIsDisplayed()
        composeRule.onNodeWithTag("cloud_add_storage_button").assertIsDisplayed()

        // Ensure other providers are completely removed
        listOf("Dropbox", "Microsoft OneDrive", "Yandex Disk", "MEGA", "Box", "Nextcloud").forEach { removed ->
            assertTrue(composeRule.onAllNodesWithText(removed).fetchSemanticsNodes().isEmpty())
        }

        // Invalid email shows inline validation and does not trigger sign-in
        composeRule.onNodeWithTag("cloud_empty_gmail_input").performTextInput("not-an-email")
        composeRule.onNodeWithTag("cloud_add_storage_button").performClick()
        composeRule.waitForIdle()
        assertEquals(0, signInCount)

        // Valid Gmail triggers Google Drive sign-in directly
        composeRule.onNodeWithTag("cloud_empty_gmail_input").performTextReplacement("user@gmail.com")
        composeRule.onNodeWithTag("cloud_add_storage_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, signInCount)
        assertEquals("user@gmail.com", requestedGmailHint)
    }

    @Test
    fun cloudConnectedAccountsReconnectAndDisconnectWork() {
        val account = CloudAccount(
            id = "acc_drive",
            provider = CloudProvider.GOOGLE_DRIVE,
            displayName = "Alex Mercer",
            emailOrUsername = "alex@gmail.com",
            storageName = "My Drive",
            quotaTotalBytes = 15L * 1024 * 1024 * 1024,
            quotaUsedBytes = 3L * 1024 * 1024 * 1024,
            status = CloudConnectionStatus.EXPIRED,
            statusDetail = "Your session has expired. Please reconnect."
        )
        var disconnectedId: String? = null
        var openedAccount: CloudAccount? = null
        var reconnectedAccountId: String? = null

        composeRule.setContent {
            LinkUpTheme {
                CloudStorageScreen(
                    accounts = listOf(account),
                    browserState = CloudBrowserUiState(),
                    activeTransfers = emptyList(),
                    isConnectingAuth = false,
                    authErrorMessage = null,
                    onBackToQuickAccess = {},
                    onOpenAccountFolder = { acc -> openedAccount = acc },
                    onCloseAccountBrowser = {},
                    onNavigateIntoFolder = {},
                    onNavigateBackFolder = { false },
                    onNavigateToBreadcrumb = {},
                    onRefreshCurrentFolder = {},
                    onRefreshAccount = {},
                    onDisconnectAccount = { acc -> disconnectedId = acc.id },
                    onOpenCloudFile = {},
                    onDownloadCloudFile = {},
                    onShareCloudFile = {},
                    onUploadSelectedUri = { _, _, _ -> },
                    onCreateCloudFolder = {},
                    onRenameCloudItem = { _, _ -> },
                    onMoveCloudItem = { _, _ -> },
                    onCopyCloudItem = { _, _ -> },
                    onDeleteCloudItem = {},
                    onListSubfoldersForPicker = { _, _ -> emptyList() },
                    onCancelTransfer = {},
                    onDismissTransfer = {},
                    onSignInWithGoogle = { _, reconnectId -> reconnectedAccountId = reconnectId },
                    onCancelGoogleAuth = {},
                    onClearAuthError = {},
                    onShowMessage = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cloud_account_card_${account.id}").assertIsDisplayed()
        composeRule.onNodeWithText("My Drive").assertIsDisplayed()
        composeRule.onNodeWithTag("cloud_account_reconnect_${account.id}").assertIsDisplayed()

        composeRule.onNodeWithTag("cloud_account_card_${account.id}").performClick()
        composeRule.waitForIdle()
        assertEquals(account.id, openedAccount?.id)

        // Open reconnect dialog and trigger sign-in
        composeRule.onNodeWithTag("cloud_account_reconnect_${account.id}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cloud_provider_selection_modal").assertIsDisplayed()
        composeRule.onNodeWithTag("cloud_provider_connect_button").performClick()
        composeRule.waitForIdle()
        assertEquals(account.id, reconnectedAccountId)

        composeRule.onNodeWithTag("cloud_provider_modal_close").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("cloud_account_more_${account.id}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Disconnect").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cloud_disconnect_confirm_button").performClick()
        composeRule.waitForIdle()
        assertEquals(account.id, disconnectedId)
    }

    @Test
    fun cloudFileBrowserCreateFolderRenameAndDeleteWork() {
        val account = CloudAccount(
            id = "acc_drive",
            provider = CloudProvider.GOOGLE_DRIVE,
            displayName = "Alex Mercer",
            emailOrUsername = "alex@gmail.com",
            storageName = "My Drive",
            quotaTotalBytes = 15L * 1024 * 1024 * 1024,
            quotaUsedBytes = 3L * 1024 * 1024 * 1024,
            status = CloudConnectionStatus.CONNECTED
        )
        var createdFolderName: String? = null
        var renamedTarget: Pair<String, String>? = null
        var deletedId: String? = null

        val localCached = File(tempDir, "cached.pdf").apply { writeText("pdf") }
        val items = listOf(
            CloudFileItem(
                id = "folder_1",
                accountId = account.id,
                provider = CloudProvider.GOOGLE_DRIVE,
                name = "Invoices",
                remotePath = "folder_1",
                parentId = "root",
                isDirectory = true,
                sizeBytes = 0L,
                modifiedTimeMs = 1_700_000_000_000L
            ),
            CloudFileItem(
                id = "file_1",
                accountId = account.id,
                provider = CloudProvider.GOOGLE_DRIVE,
                name = "Report.pdf",
                remotePath = "file_1",
                parentId = "root",
                isDirectory = false,
                sizeBytes = 2048L,
                modifiedTimeMs = 1_700_000_000_000L,
                mimeType = "application/pdf",
                localCachedPath = localCached.absolutePath
            )
        )

        composeRule.setContent {
            LinkUpTheme {
                CloudFileBrowserScreen(
                    account = account,
                    browserState = CloudBrowserUiState(
                        activeAccountId = account.id,
                        breadcrumbs = listOf(CloudBreadcrumb("root", "My Drive")),
                        items = items
                    ),
                    activeTransfers = emptyList(),
                    onNavigateBackFolderOrClose = {},
                    onNavigateIntoFolder = {},
                    onNavigateToBreadcrumb = {},
                    onRefresh = {},
                    onReconnectAccount = {},
                    onOpenFile = {},
                    onDownloadFile = {},
                    onShareFile = {},
                    onUploadSelectedUri = { _, _ -> },
                    onCreateFolder = { name -> createdFolderName = name },
                    onRenameItem = { item, name -> renamedTarget = item.id to name },
                    onMoveItem = { _, _ -> },
                    onCopyItem = { _, _ -> },
                    onDeleteItem = { item -> deletedId = item.id },
                    onListSubfoldersForPicker = { _, _ -> items.filter { it.isDirectory } },
                    onCancelTransfer = {},
                    onDismissTransfer = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cloud_browser_list").assertIsDisplayed()
        composeRule.onNodeWithText("Invoices").assertIsDisplayed()
        composeRule.onNodeWithText("Report.pdf").assertIsDisplayed()
        composeRule.onNodeWithText("Downloaded").assertIsDisplayed()

        composeRule.onNodeWithTag("cloud_browser_new_folder_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cloud_create_folder_input").performTextInput("Archive")
        composeRule.onNodeWithTag("cloud_create_folder_confirm").performClick()
        composeRule.waitForIdle()
        assertEquals("Archive", createdFolderName)

        composeRule.onNodeWithTag("cloud_file_more_file_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Rename").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cloud_rename_input").performTextReplacement("Report_v2.pdf")
        composeRule.onNodeWithTag("cloud_rename_confirm").performClick()
        composeRule.waitForIdle()
        assertEquals("file_1" to "Report_v2.pdf", renamedTarget)

        composeRule.onNodeWithTag("cloud_file_more_file_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Delete").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cloud_delete_confirm_button").performClick()
        composeRule.waitForIdle()
        assertEquals("file_1", deletedId)
    }

    @Test
    fun cloudFileBrowserDisplaysOfflineErrorAndRetry() {
        val account = CloudAccount(
            id = "acc_drive",
            provider = CloudProvider.GOOGLE_DRIVE,
            displayName = "Alex Mercer",
            emailOrUsername = "alex@gmail.com",
            storageName = "My Drive",
            status = CloudConnectionStatus.OFFLINE
        )
        composeRule.setContent {
            LinkUpTheme {
                CloudFileBrowserScreen(
                    account = account,
                    browserState = CloudBrowserUiState(
                        activeAccountId = account.id,
                        breadcrumbs = listOf(CloudBreadcrumb("root", "My Drive")),
                        items = emptyList(),
                        error = CloudBrowserError.Offline("Unable to connect. Check your internet connection and try again.")
                    ),
                    activeTransfers = emptyList(),
                    onNavigateBackFolderOrClose = {},
                    onNavigateIntoFolder = {},
                    onNavigateToBreadcrumb = {},
                    onRefresh = {},
                    onReconnectAccount = {},
                    onOpenFile = {},
                    onDownloadFile = {},
                    onShareFile = {},
                    onUploadSelectedUri = { _, _ -> },
                    onCreateFolder = {},
                    onRenameItem = { _, _ -> },
                    onMoveItem = { _, _ -> },
                    onCopyItem = { _, _ -> },
                    onDeleteItem = {},
                    onListSubfoldersForPicker = { _, _ -> emptyList() },
                    onCancelTransfer = {},
                    onDismissTransfer = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cloud_browser_error").assertIsDisplayed()
        composeRule.onNodeWithText("Connection Offline").assertIsDisplayed()
        composeRule.onNodeWithTag("cloud_error_retry_button").assertIsDisplayed()
    }

    private fun readXmlResourceText(parser: android.content.res.XmlResourceParser): String {
        val sb = StringBuilder()
        var event = parser.eventType
        while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            if (event == org.xmlpull.v1.XmlPullParser.START_TAG) {
                sb.append('<').append(parser.name)
                for (i in 0 until parser.attributeCount) {
                    sb.append(' ')
                        .append(parser.getAttributeName(i))
                        .append("=\"")
                        .append(parser.getAttributeValue(i))
                        .append('"')
                }
                sb.append('>')
            }
            event = parser.next()
        }
        return sb.toString()
    }

    private class FakeCloudProviderClient(
        override val provider: CloudProvider
    ) : CloudProviderClient {
        var failRefreshAsExpired = false
        var simulateRevokedOnList = false
        private val storedItems = mutableListOf<CloudFileItem>()
        private val storedContents = mutableMapOf<String, ByteArray>()
        private var idCounter = 1

        override suspend fun exchangeAuthorizationCode(
            code: String,
            pendingSession: CloudOAuthPendingSession
        ): CloudOperationResult<CloudTokenBundle> {
            return CloudOperationResult.Success(
                CloudTokenBundle(
                    accessToken = "initial_access_tok",
                    refreshToken = "valid_refresh_tok",
                    expiresAtEpochMs = System.currentTimeMillis() + 3600_000L
                )
            )
        }

        override suspend fun refreshToken(tokens: CloudTokenBundle): CloudOperationResult<CloudTokenBundle> {
            if (failRefreshAsExpired) {
                return CloudOperationResult.SessionExpired("Your session has expired. Please reconnect.")
            }
            return CloudOperationResult.Success(
                tokens.copy(
                    accessToken = "refreshed_access_tok",
                    expiresAtEpochMs = System.currentTimeMillis() + 3600_000L
                )
            )
        }

        override suspend fun fetchAccountProfile(
            account: CloudAccount,
            tokens: CloudTokenBundle
        ): CloudOperationResult<CloudAccountProfile> {
            return CloudOperationResult.Success(
                CloudAccountProfile(
                    displayName = "Test User",
                    emailOrUsername = tokens.loginUser.ifBlank { "user@gmail.com" },
                    storageName = "My Drive",
                    quotaTotalBytes = 10_000_000L,
                    quotaUsedBytes = 250_000L
                )
            )
        }

        override suspend fun listFolder(
            account: CloudAccount,
            tokens: CloudTokenBundle,
            folderIdOrPath: String
        ): CloudOperationResult<List<CloudFileItem>> {
            if (simulateRevokedOnList) {
                return CloudOperationResult.AccessRevoked("Access was revoked by Google. Please reconnect.")
            }
            return CloudOperationResult.Success(
                storedItems.filter { it.parentId == folderIdOrPath }
            )
        }

        override suspend fun createFolder(
            account: CloudAccount,
            tokens: CloudTokenBundle,
            parentFolderIdOrPath: String,
            folderName: String
        ): CloudOperationResult<CloudFileItem> {
            val id = "folder_${idCounter++}"
            val item = CloudFileItem(
                id = id,
                accountId = account.id,
                provider = provider,
                name = folderName,
                remotePath = id,
                parentId = parentFolderIdOrPath,
                isDirectory = true,
                sizeBytes = 0L,
                modifiedTimeMs = System.currentTimeMillis()
            )
            storedItems.add(item)
            return CloudOperationResult.Success(item)
        }

        override suspend fun renameItem(
            account: CloudAccount,
            tokens: CloudTokenBundle,
            item: CloudFileItem,
            newName: String
        ): CloudOperationResult<Unit> {
            val idx = storedItems.indexOfFirst { it.id == item.id }
            if (idx >= 0) {
                storedItems[idx] = storedItems[idx].copy(name = newName)
            }
            return CloudOperationResult.Success(Unit)
        }

        override suspend fun moveItem(
            account: CloudAccount,
            tokens: CloudTokenBundle,
            item: CloudFileItem,
            targetFolderIdOrPath: String
        ): CloudOperationResult<Unit> {
            val idx = storedItems.indexOfFirst { it.id == item.id }
            if (idx >= 0) {
                storedItems[idx] = storedItems[idx].copy(parentId = targetFolderIdOrPath)
            }
            return CloudOperationResult.Success(Unit)
        }

        override suspend fun copyItem(
            account: CloudAccount,
            tokens: CloudTokenBundle,
            item: CloudFileItem,
            targetFolderIdOrPath: String
        ): CloudOperationResult<Unit> {
            val copyId = "file_${idCounter++}"
            storedItems.add(item.copy(id = copyId, remotePath = copyId, parentId = targetFolderIdOrPath))
            storedContents[item.id]?.let { storedContents[copyId] = it }
            return CloudOperationResult.Success(Unit)
        }

        override suspend fun deleteItem(
            account: CloudAccount,
            tokens: CloudTokenBundle,
            item: CloudFileItem
        ): CloudOperationResult<Unit> {
            storedItems.removeAll { it.id == item.id }
            storedContents.remove(item.id)
            return CloudOperationResult.Success(Unit)
        }

        override suspend fun downloadFile(
            account: CloudAccount,
            tokens: CloudTokenBundle,
            item: CloudFileItem,
            outputStream: OutputStream,
            isCancelled: () -> Boolean,
            onProgress: (Long, Long) -> Unit
        ): CloudOperationResult<Long> {
            val bytes = storedContents[item.id] ?: ByteArray(0)
            outputStream.write(bytes)
            onProgress(bytes.size.toLong(), bytes.size.toLong())
            return CloudOperationResult.Success(bytes.size.toLong())
        }

        override suspend fun uploadFile(
            account: CloudAccount,
            tokens: CloudTokenBundle,
            targetFolderIdOrPath: String,
            fileName: String,
            mimeType: String,
            contentLength: Long,
            openInputStream: () -> InputStream?,
            isCancelled: () -> Boolean,
            onProgress: (Long, Long) -> Unit
        ): CloudOperationResult<CloudFileItem> {
            val bytes = openInputStream()?.use { it.readBytes() } ?: ByteArray(0)
            val id = "file_${idCounter++}"
            storedContents[id] = bytes
            val item = CloudFileItem(
                id = id,
                accountId = account.id,
                provider = provider,
                name = fileName,
                remotePath = id,
                parentId = targetFolderIdOrPath,
                isDirectory = false,
                sizeBytes = bytes.size.toLong(),
                modifiedTimeMs = System.currentTimeMillis(),
                mimeType = mimeType
            )
            storedItems.add(item)
            onProgress(bytes.size.toLong(), bytes.size.toLong())
            return CloudOperationResult.Success(item)
        }
    }
}
