package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.localshare.engine.LocalShareClient
import com.example.localshare.engine.LocalShareController
import com.example.localshare.engine.LocalShareFileBrowser
import com.example.localshare.engine.LocalShareNetwork
import com.example.localshare.engine.LocalShareQr
import com.example.localshare.engine.LocalShareStorage
import com.example.localshare.engine.LocalShareTls
import com.example.localshare.model.LocalBrowserCategory
import com.example.localshare.model.LocalBrowserItem
import com.example.localshare.model.LocalBrowserSort
import com.example.localshare.model.LocalQrPayload
import com.example.localshare.model.LocalShareStage
import com.example.localshare.model.LocalStorageVolume
import com.example.localshare.ui.LocalShareScreen
import com.example.ui.theme.AppThemeMode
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
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LocalShareSystemTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.cacheDir, "localshare_test_${UUID.randomUUID()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun qrPayloadRoundTripEnforcesHttpsFingerprintAndPrivateAddress() {
        val fp = "0123456789abcdef".repeat(4)
        val payload = LocalQrPayload(
            ipAddress = "192.168.43.1",
            port = 45678,
            sessionToken = "0123456789abcdef0123456789abcdef",
            senderName = "Pixel Test",
            fileCount = 3,
            totalBytes = 10_485_760L,
            protocol = "https",
            certFingerprint = fp
        )
        val uri = LocalShareQr.buildUri(payload)
        val parsed = LocalShareQr.parseUri(uri, allowLoopback = false)
        assertNotNull(parsed)
        assertEquals("https", parsed?.protocol)
        assertEquals(fp, parsed?.certFingerprint)
        assertEquals(payload.ipAddress, parsed?.ipAddress)
        assertEquals(payload.port, parsed?.port)
        assertEquals(payload.sessionToken, parsed?.sessionToken)
        assertEquals(payload.senderName, parsed?.senderName)
        assertEquals(payload.fileCount, parsed?.fileCount)
        assertEquals(payload.totalBytes, parsed?.totalBytes)

        // Reject cleartext HTTP QR URIs
        assertNull(LocalShareQr.parseUri(uri.replace("proto=https", "proto=http"), allowLoopback = true))

        // Reject missing/invalid certificate fingerprint
        assertNull(LocalShareQr.parseUri(uri.replace("&fp=$fp", ""), allowLoopback = true))
        assertFalse(LocalShareTls.isValidFingerprint("not-a-hex-fingerprint"))

        // Reject public internet IP addresses (strictly local!)
        assertFalse(LocalShareNetwork.isLocalPrivateIpv4("8.8.8.8"))
        assertNull(LocalShareQr.parseUri(uri.replace("192.168.43.1", "8.8.8.8"), allowLoopback = true))

        // Reject loopback when allowLoopback = false
        val loopbackUri = uri.replace("192.168.43.1", "127.0.0.1")
        assertNull(LocalShareQr.parseUri(loopbackUri, allowLoopback = false))
        assertNotNull(LocalShareQr.parseUri(loopbackUri, allowLoopback = true))
    }

    @Test
    fun clientRejectsCleartextHttpAndInvalidFingerprintBeforeConnecting() = runBlocking {
        val client = LocalShareClient(context, allowLoopback = true)
        val httpPayload = LocalQrPayload(
            ipAddress = "192.168.1.100",
            port = 8080,
            sessionToken = "0123456789abcdef0123456789abcdef",
            senderName = "Sender",
            fileCount = 1,
            totalBytes = 100L,
            protocol = "http",
            certFingerprint = "a".repeat(64)
        )
        val httpRes = client.fetchManifest(httpPayload)
        assertTrue(httpRes.isFailure)
        assertTrue(httpRes.exceptionOrNull()?.message.orEmpty().contains("Insecure", ignoreCase = true))

        val missingFpPayload = httpPayload.copy(protocol = "https", certFingerprint = "")
        val fpRes = client.fetchManifest(missingFpPayload)
        assertTrue(fpRes.isFailure)
        assertTrue(fpRes.exceptionOrNull()?.message.orEmpty().contains("fingerprint", ignoreCase = true))
    }

    @Test
    fun storageComputesSha256AndCreatesUniqueDestinationsWithoutOverwriting() {
        val src = File(tempDir, "sample.bin")
        val data = ByteArray(300_000) { idx -> ((idx * 17 + 3) and 0xFF).toByte() }
        src.writeBytes(data)

        val sha1 = LocalShareStorage.computeFileSha256(src)
        assertEquals(64, sha1.length)

        val received = File(tempDir, "received").apply { mkdirs() }
        val first = LocalShareStorage.createUniqueDestination(received, "report.pdf")
        first.writeBytes("one".toByteArray())
        val second = LocalShareStorage.createUniqueDestination(received, "report.pdf")
        assertTrue(first.absolutePath != second.absolutePath)
        assertTrue(second.name.endsWith(".pdf"))
    }

    @Test
    fun fileBrowserClassifiesFiltersSortsAndNavigatesRealFolders() = runBlocking {
        val browseRoot = File(tempDir, "browse_root").apply { mkdirs() }
        val subDir = File(browseRoot, "Docs").apply { mkdirs() }
        File(browseRoot, "clip.mp4").writeBytes(ByteArray(1200))
        File(browseRoot, "song.mp3").writeBytes(ByteArray(2400))
        File(browseRoot, "photo.jpg").writeBytes(ByteArray(600))
        File(subDir, "report.pdf").writeBytes(ByteArray(5000))
        File(browseRoot, "app.apk").writeBytes(ByteArray(9000))

        val vols = listOf(LocalStorageVolume(browseRoot.absolutePath, "Internal Storage", browseRoot.absolutePath))

        val docs = LocalShareFileBrowser.loadCategory(context, LocalBrowserCategory.DOCUMENTS, vols)
        assertTrue(docs.any { it.name == "report.pdf" })

        val apps = LocalShareFileBrowser.loadCategory(context, LocalBrowserCategory.APPLICATIONS, vols)
        assertTrue(apps.any { it.name == "app.apk" })

        val other = LocalShareFileBrowser.loadCategory(context, LocalBrowserCategory.OTHER, vols)
        assertFalse(other.any { it.name == "app.apk" })

        val roots = LocalShareFileBrowser.loadCategory(context, LocalBrowserCategory.FOLDERS, vols, null)
        assertEquals(1, roots.size)
        assertEquals("Internal Storage", roots.single().name)

        val entries = LocalShareFileBrowser.loadCategory(context, LocalBrowserCategory.FOLDERS, vols, browseRoot.absolutePath)
        val sortedBySize = LocalShareFileBrowser.filterAndSort(entries, "", LocalBrowserSort.SIZE_DESC)
        assertTrue(sortedBySize.first().isDirectory)
        assertEquals("app.apk", sortedBySize[1].name)

        val searched = LocalShareFileBrowser.filterAndSort(entries, "song", LocalBrowserSort.NAME_ASC)
        assertEquals(1, searched.size)
        assertEquals("song.mp3", searched.single().name)
    }

    @Test
    fun homeShowsOnlySendAndReceiveAndSendOpensCategoryBrowser() {
        val controller = LocalShareController(context, allowLoopback = true)
        try {
            composeTestRule.setContent {
                LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                    LocalShareScreen(
                        onBack = {},
                        initialStage = LocalShareStage.HOME,
                        controllerOverride = controller
                    )
                }
            }
            composeTestRule.onNodeWithTag("local_share_home").assertIsDisplayed()
            composeTestRule.onNodeWithTag("local_share_send_btn").assertIsDisplayed()
            composeTestRule.onNodeWithTag("local_share_receive_btn").assertIsDisplayed()
            composeTestRule.onNodeWithText("Send").assertIsDisplayed()
            composeTestRule.onNodeWithText("Receive").assertIsDisplayed()

            // Tap Send -> immediately opens full multi-category browser (NOT empty add page)
            composeTestRule.onNodeWithTag("local_share_send_btn").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("local_share_browser").assertIsDisplayed()
            composeTestRule.onNodeWithTag("local_share_cat_pictures").assertExists()
            composeTestRule.onNodeWithTag("local_share_cat_videos").assertExists()
            composeTestRule.onNodeWithTag("local_share_cat_music").assertExists()
            composeTestRule.onNodeWithTag("local_share_cat_documents").assertExists()
            composeTestRule.onNodeWithTag("local_share_cat_folders").assertExists()
            composeTestRule.onNodeWithTag("local_share_cat_applications").assertExists()
            composeTestRule.onNodeWithTag("local_share_cat_all").assertExists()
            composeTestRule.onNodeWithTag("local_share_system_files_btn").assertDoesNotExist()
            composeTestRule.onNodeWithTag("local_share_system_folder_btn").assertDoesNotExist()
            composeTestRule.onNodeWithTag("local_share_search_input").assertIsDisplayed()
            composeTestRule.onNodeWithTag("local_share_sort_btn").assertIsDisplayed()
            composeTestRule.onNodeWithTag("local_share_continue_btn").assertIsNotEnabled()

            // Selecting an item enables Continue and prevents duplicates
            val sample = LocalBrowserItem(
                key = "/tmp/sample.pdf",
                name = "sample.pdf",
                path = "/tmp/sample.pdf",
                sizeBytes = 2048L,
                mimeType = "application/pdf",
                category = LocalBrowserCategory.DOCUMENTS
            )
            controller.toggleBrowserItem(sample)
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("local_share_continue_btn").assertIsEnabled()
            assertEquals(1, controller.selectedFiles.value.size)

            // Toggling again removes it cleanly and disables Continue
            controller.toggleBrowserItem(sample)
            composeTestRule.waitForIdle()
            assertEquals(0, controller.selectedFiles.value.size)
            composeTestRule.onNodeWithTag("local_share_continue_btn").assertIsNotEnabled()
        } finally {
            controller.dispose()
        }
    }

    @Test
    fun shareSelectionTabsAllCategoryAndAppApkExportWork() = runBlocking {
        assertEquals(
            listOf("Images", "Videos", "Music", "Documents", "Folders", "Applications", "All"),
            LocalBrowserCategory.SHARE_SELECTION_TABS.map { it.label }
        )

        val browseRoot = File(tempDir, "all_root").apply { mkdirs() }
        File(browseRoot, "pic.jpg").writeBytes(ByteArray(300))
        File(browseRoot, "vid.mp4").writeBytes(ByteArray(400))
        File(browseRoot, "doc.pdf").writeBytes(ByteArray(500))
        File(browseRoot, "pkg.apk").writeBytes(ByteArray(600))
        val vols = listOf(LocalStorageVolume(browseRoot.absolutePath, "Internal Storage", browseRoot.absolutePath))

        val allItems = LocalShareFileBrowser.loadCategory(context, LocalBrowserCategory.ALL, vols)
        assertTrue(allItems.any { it.name == "pic.jpg" })
        assertTrue(allItems.any { it.name == "vid.mp4" })
        assertTrue(allItems.any { it.name == "doc.pdf" })
        assertTrue(allItems.any { it.name == "pkg.apk" })

        val fakeApp = LocalBrowserItem(
            key = "app:com.example.demo",
            name = "Demo App",
            path = File(browseRoot, "pkg.apk").absolutePath,
            sizeBytes = 600L,
            mimeType = "application/vnd.android.package-archive",
            category = LocalBrowserCategory.APPLICATIONS,
            subtitle = "v2.0 • App",
            packageName = "com.example.demo",
            exportFileName = "Demo App_2.0.apk"
        )
        val filteredByPkg = LocalShareFileBrowser.filterAndSort(listOf(fakeApp), "com.example.demo", LocalBrowserSort.NAME_ASC)
        assertEquals(1, filteredByPkg.size)

        val selectedApp = LocalShareFileBrowser.toSelectedFile(fakeApp)
        assertEquals("Demo App_2.0.apk", selectedApp.name)
        assertEquals("application/vnd.android.package-archive", selectedApp.mimeType)
        assertEquals("app:com.example.demo", selectedApp.sourceKey)
    }
}
