package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.localshare.engine.LocalShareClient
import com.example.localshare.engine.LocalShareController
import com.example.localshare.engine.LocalShareNetwork
import com.example.localshare.engine.LocalShareQr
import com.example.localshare.engine.LocalShareServer
import com.example.localshare.engine.LocalShareStorage
import com.example.localshare.model.LocalManifestFile
import com.example.localshare.model.LocalQrPayload
import com.example.localshare.model.LocalSelectedFile
import com.example.localshare.model.LocalShareManifest
import com.example.localshare.model.LocalShareStage
import com.example.localshare.ui.LocalShareScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertArrayEquals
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
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LocalShareSystemTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var tempDir: File
    private lateinit var receivedDir: File
    private var activeServer: LocalShareServer? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.cacheDir, "localshare_test_${UUID.randomUUID()}").apply { mkdirs() }
        receivedDir = File(tempDir, "received").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        activeServer?.stop()
        activeServer = null
        tempDir.deleteRecursively()
    }

    private fun createSourceFile(name: String, bytes: ByteArray): Pair<LocalSelectedFile, LocalManifestFile> {
        val file = File(tempDir, name)
        file.writeBytes(bytes)
        val sha = LocalShareStorage.computeFileSha256(file)
        val id = UUID.randomUUID().toString()
        val selected = LocalSelectedFile(
            id = id,
            name = name,
            sizeBytes = file.length(),
            mimeType = "application/octet-stream",
            filePath = file.absolutePath
        )
        val meta = LocalManifestFile(
            id = id,
            name = name,
            sizeBytes = file.length(),
            mimeType = "application/octet-stream",
            sha256 = sha
        )
        return selected to meta
    }

    @Test
    fun qrPayloadRoundTripAndPrivateAddressEnforcement() {
        val payload = LocalQrPayload(
            ipAddress = "192.168.43.1",
            port = 45678,
            sessionToken = "0123456789abcdef0123456789abcdef",
            senderName = "Pixel Test",
            fileCount = 3,
            totalBytes = 10_485_760L
        )
        val uri = LocalShareQr.buildUri(payload)
        val parsed = LocalShareQr.parseUri(uri, allowLoopback = false)
        assertNotNull(parsed)
        assertEquals(payload.ipAddress, parsed?.ipAddress)
        assertEquals(payload.port, parsed?.port)
        assertEquals(payload.sessionToken, parsed?.sessionToken)
        assertEquals(payload.senderName, parsed?.senderName)
        assertEquals(payload.fileCount, parsed?.fileCount)
        assertEquals(payload.totalBytes, parsed?.totalBytes)

        // Reject public internet IP addresses (strictly local!)
        assertFalse(LocalShareNetwork.isLocalPrivateIpv4("8.8.8.8"))
        assertFalse(LocalShareNetwork.isLocalPrivateIpv4("1.1.1.1"))
        val publicUri = uri.replace("192.168.43.1", "8.8.8.8")
        assertNull(LocalShareQr.parseUri(publicUri, allowLoopback = true))

        // Reject loopback when allowLoopback = false
        val loopbackUri = uri.replace("192.168.43.1", "127.0.0.1")
        assertNull(LocalShareQr.parseUri(loopbackUri, allowLoopback = false))
        assertNotNull(LocalShareQr.parseUri(loopbackUri, allowLoopback = true))
    }

    @Test
    fun serverBlocksDownloadsBeforeAcceptAndRejectsInvalidToken() = runBlocking {
        val data = "Secret local transfer payload".toByteArray()
        val (src, meta) = createSourceFile("secret.txt", data)
        val manifest = LocalShareManifest("tx-auth", "Sender", listOf(meta), meta.sizeBytes)
        val server = LocalShareServer(context, manifest, listOf(src), onProgressUpdate = {})
        activeServer = server
        val port = server.start("127.0.0.1")
        val http = OkHttpClient()

        // Wrong token -> 403
        http.newCall(
            Request.Builder()
                .url("http://127.0.0.1:$port/v1/manifest")
                .header("X-LinkUp-Token", "wrongtokenwrongtokenwrongtoken00")
                .get()
                .build()
        ).execute().use { res ->
            assertEquals(403, res.code)
        }

        // Valid token but file requested before /v1/accept -> 403
        http.newCall(
            Request.Builder()
                .url("http://127.0.0.1:$port/v1/file/${meta.id}")
                .header("X-LinkUp-Token", server.sessionToken)
                .get()
                .build()
        ).execute().use { res ->
            assertEquals(403, res.code)
        }
    }

    @Test
    fun multiFileAndLargeFileStreamingTransferSucceedsWithSha256Verification() = runBlocking {
        val smallBytes = "Hello LinkUp Share!".toByteArray()
        // 3.2 MB deterministic payload to exercise multi-chunk 256 KB streaming
        val largeBytes = ByteArray(3 * 1024 * 1024 + 200_000) { idx -> ((idx * 31 + 17) and 0xFF).toByte() }
        val (src1, meta1) = createSourceFile("notes.txt", smallBytes)
        val (src2, meta2) = createSourceFile("archive.bin", largeBytes)
        val total = meta1.sizeBytes + meta2.sizeBytes
        val manifest = LocalShareManifest("tx-multi", "Sender Phone", listOf(meta1, meta2), total)

        val completedOnSender = AtomicBoolean(false)
        val server = LocalShareServer(
            context = context,
            manifest = manifest,
            sourceFiles = listOf(src1, src2),
            onProgressUpdate = {},
            onTransferCompleted = { completedOnSender.set(true) }
        )
        activeServer = server
        val port = server.start("127.0.0.1")
        val payload = LocalQrPayload("127.0.0.1", port, server.sessionToken, "Sender Phone", 2, total)
        val client = LocalShareClient(context, allowLoopback = true)

        val fetched = client.fetchManifest(payload)
        assertTrue(fetched.isSuccess)
        assertEquals(2, fetched.getOrThrow().files.size)

        val accept = client.sendDecision(payload, accept = true)
        assertTrue(accept.isSuccess)

        val result = client.downloadAll(payload, fetched.getOrThrow(), targetDir = receivedDir, onProgress = {})
        assertTrue("Expected download success but got: ${result.exceptionOrNull()?.message}", result.isSuccess)
        val saved = result.getOrThrow()
        assertEquals(2, saved.size)
        assertTrue(saved.all { it.sha256Verified })
        assertArrayEquals(smallBytes, File(saved[0].savedPath).readBytes())
        assertArrayEquals(largeBytes, File(saved[1].savedPath).readBytes())
        assertEquals("notes.txt", saved[0].name)
        assertEquals("archive.bin", saved[1].name)
        assertTrue(completedOnSender.get())
    }

    @Test
    fun partialFileResumesViaHttpRangeAndCorruptedChecksumIsRejected() = runBlocking {
        val fullBytes = ByteArray(1024 * 1024 + 12345) { idx -> ((idx * 13 + 7) and 0xFF).toByte() }
        val (src, meta) = createSourceFile("video.mp4", fullBytes)
        val manifest = LocalShareManifest("tx-resume", "Sender", listOf(meta), meta.sizeBytes)
        val server = LocalShareServer(context, manifest, listOf(src), onProgressUpdate = {})
        activeServer = server
        val port = server.start("127.0.0.1")
        val payload = LocalQrPayload("127.0.0.1", port, server.sessionToken, "Sender", 1, meta.sizeBytes)
        val client = LocalShareClient(context, allowLoopback = true)

        // Pre-seed valid first 400 KB into `.part` file to verify HTTP Range 206 resume
        val partFile = LocalShareStorage.getPartialFile(receivedDir, manifest.transferId, meta.id)
        partFile.parentFile?.mkdirs()
        partFile.writeBytes(fullBytes.copyOfRange(0, 400_000))

        assertTrue(client.sendDecision(payload, accept = true).isSuccess)
        val resumed = client.downloadAll(payload, manifest, targetDir = receivedDir, onProgress = {})
        assertTrue(resumed.isSuccess)
        assertArrayEquals(fullBytes, File(resumed.getOrThrow().single().savedPath).readBytes())

        // Now verify corrupted checksum is rejected and `.part` is deleted
        val badManifest = manifest.copy(
            transferId = "tx-corrupt",
            files = listOf(meta.copy(sha256 = "0".repeat(64)))
        )
        val badDir = File(tempDir, "bad_received").apply { mkdirs() }
        val badResult = client.downloadAll(payload, badManifest, targetDir = badDir, onProgress = {})
        assertTrue(badResult.isFailure)
        val badPart = LocalShareStorage.getPartialFile(badDir, badManifest.transferId, meta.id)
        assertFalse("Corrupted .part file must be deleted", badPart.exists())
        assertTrue("No final file should be written on checksum failure", badDir.listFiles()?.none { it.isFile } == true)
    }

    @Test
    fun declineNotifiesSenderAndSavesZeroBytes() = runBlocking {
        val (src, meta) = createSourceFile("doc.pdf", "PDF-BYTES".toByteArray())
        val manifest = LocalShareManifest("tx-decline", "Sender", listOf(meta), meta.sizeBytes)
        val declinedFlag = AtomicBoolean(false)
        val server = LocalShareServer(
            context = context,
            manifest = manifest,
            sourceFiles = listOf(src),
            onProgressUpdate = {},
            onReceiverDeclined = { declinedFlag.set(true) }
        )
        activeServer = server
        val port = server.start("127.0.0.1")
        val payload = LocalQrPayload("127.0.0.1", port, server.sessionToken, "Sender", 1, meta.sizeBytes)
        val client = LocalShareClient(context, allowLoopback = true)

        assertTrue(client.sendDecision(payload, accept = false).isSuccess)
        assertTrue(declinedFlag.get())
        assertTrue(receivedDir.listFiles().isNullOrEmpty())
    }

    @Test
    fun homeScreenShowsOnlySendAndReceiveButtons() {
        val controller = LocalShareController(context)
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
        } finally {
            controller.dispose()
        }
    }
}
