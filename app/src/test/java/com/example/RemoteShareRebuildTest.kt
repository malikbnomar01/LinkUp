package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.remoteshare.engine.RemoteShareController
import com.example.remoteshare.engine.RemoteShareHttpClient
import com.example.remoteshare.engine.RemoteShareStorage
import com.example.remoteshare.model.RemoteErrorReason
import com.example.remoteshare.model.RemoteShareException
import com.example.remoteshare.model.RemoteShareFileInfo
import com.example.remoteshare.model.RemoteShareStage
import com.example.remoteshare.ui.RemoteShareScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RemoteShareRebuildTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var tempDir: File
    private lateinit var receivedDir: File
    private var server: HttpServer? = null
    private var baseUrl: String = ""

    private data class StoredFile(
        val fileId: String,
        val clientFileId: String,
        val fileName: String,
        val sizeBytes: Long,
        val mimeType: String,
        val expectedSha: String,
        val buffer: ByteArrayOutputStream = ByteArrayOutputStream()
    )

    private data class StoredSession(
        val sessionId: String,
        val uploadToken: String,
        var shareToken: String? = null,
        var status: String = "UPLOADING",
        var expiresAt: Long = System.currentTimeMillis() + 3600_000L,
        val files: MutableList<StoredFile> = mutableListOf()
    )

    private val sessions = ConcurrentHashMap<String, StoredSession>()
    private val byShareToken = ConcurrentHashMap<String, String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.cacheDir, "remoteshare_test_${UUID.randomUUID()}").apply { mkdirs() }
        receivedDir = File(tempDir, "received").apply { mkdirs() }
        sessions.clear()
        byShareToken.clear()
        startMockContractServer()
    }

    @After
    fun tearDown() {
        server?.stop(0)
        server = null
        tempDir.deleteRecursively()
    }

    private fun startMockContractServer() {
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = http.address.port
        baseUrl = "http://127.0.0.1:$port"

        http.createContext("/api/v1/shares") { ex ->
            val path = ex.requestURI.path
            val method = ex.requestMethod.uppercase()
            when {
                method == "POST" && path == "/api/v1/shares" -> handleCreate(ex)
                method == "PUT" && path.contains("/chunks/") -> handleChunk(ex)
                method == "POST" && path.endsWith("/finalize") -> handleFinalize(ex)
                method == "DELETE" && path.startsWith("/api/v1/shares/") -> handleDelete(ex)
                method == "POST" && path.endsWith("/decision") -> handleDecision(ex)
                method == "GET" && path.endsWith("/download") -> handleDownload(ex)
                method == "GET" && path.startsWith("/api/v1/shares/") -> handleLookup(ex)
                else -> sendJson(ex, 404, JSONObject().put("error", "NOT_FOUND"))
            }
        }
        http.start()
        server = http
    }

    private fun handleCreate(ex: HttpExchange) {
        val req = JSONObject(ex.requestBody.readBytes().toString(Charsets.UTF_8))
        val sessionId = UUID.randomUUID().toString()
        val uploadToken = "up_${UUID.randomUUID().toString().replace("-", "")}0123456789"
        val session = StoredSession(sessionId, uploadToken)
        val filesArr = req.getJSONArray("files")
        val respFiles = JSONArray()
        for (i in 0 until filesArr.length()) {
            val f = filesArr.getJSONObject(i)
            val fileId = UUID.randomUUID().toString()
            val sf = StoredFile(
                fileId = fileId,
                clientFileId = f.optString("clientFileId"),
                fileName = f.getString("fileName"),
                sizeBytes = f.getLong("sizeBytes"),
                mimeType = f.optString("mimeType", "application/octet-stream"),
                expectedSha = f.optString("sha256", "")
            )
            session.files.add(sf)
            respFiles.put(JSONObject().apply {
                put("fileId", sf.fileId)
                put("clientFileId", sf.clientFileId)
                put("fileName", sf.fileName)
                put("sizeBytes", sf.sizeBytes)
                put("mimeType", sf.mimeType)
                put("receivedBytes", 0L)
            })
        }
        sessions[sessionId] = session
        sendJson(
            ex,
            201,
            JSONObject().apply {
                put("sessionId", sessionId)
                put("uploadToken", uploadToken)
                put("chunkSizeBytes", 128 * 1024)
                put("files", respFiles)
            }
        )
    }

    private fun handleChunk(ex: HttpExchange) {
        val parts = ex.requestURI.path.split('/')
        // ["", "api", "v1", "shares", sessionId, "files", fileId, "chunks", offset]
        val sessionId = parts[4]
        val fileId = parts[6]
        val session = sessions[sessionId] ?: return sendJson(ex, 404, JSONObject().put("error", "NOT_FOUND"))
        val auth = ex.requestHeaders.getFirst("Authorization").orEmpty()
        if (auth != "Bearer ${session.uploadToken}") {
            return sendJson(ex, 401, JSONObject().put("error", "UNAUTHORIZED"))
        }
        val sf = session.files.firstOrNull { it.fileId == fileId }
            ?: return sendJson(ex, 404, JSONObject().put("error", "FILE_NOT_FOUND"))
        val chunkBytes = ex.requestBody.readBytes()
        sf.buffer.write(chunkBytes)
        sendJson(ex, 200, JSONObject().put("receivedBytes", sf.buffer.size().toLong()))
    }

    private fun handleFinalize(ex: HttpExchange) {
        val sessionId = ex.requestURI.path.split('/')[4]
        val session = sessions[sessionId] ?: return sendJson(ex, 404, JSONObject().put("error", "NOT_FOUND"))
        val token = "RS_${UUID.randomUUID().toString().replace("-", "")}${UUID.randomUUID().toString().replace("-", "").take(16)}"
        session.shareToken = token
        session.status = "ACTIVE"
        byShareToken[token] = sessionId
        val items = JSONArray()
        session.files.forEach { sf ->
            items.put(JSONObject().apply {
                put("fileId", sf.fileId)
                put("fileName", sf.fileName)
                put("sizeBytes", sf.sizeBytes)
                put("mimeType", sf.mimeType)
                put("sha256", sf.expectedSha)
            })
        }
        sendJson(
            ex,
            200,
            JSONObject().apply {
                put("sessionId", session.sessionId)
                put("shareToken", token)
                put("shareUrl", "$baseUrl/s/$token")
                put("totalBytes", session.files.sumOf { it.sizeBytes })
                put("expiresAt", session.expiresAt)
                put("items", items)
            }
        )
    }

    private fun handleDelete(ex: HttpExchange) {
        val sessionId = ex.requestURI.path.split('/')[4]
        val session = sessions[sessionId] ?: return sendJson(ex, 404, JSONObject().put("error", "NOT_FOUND"))
        session.status = "REVOKED"
        session.files.forEach { it.buffer.reset() }
        sendJson(ex, 200, JSONObject().put("status", "REVOKED"))
    }

    private fun handleLookup(ex: HttpExchange) {
        val token = ex.requestURI.path.split('/')[4]
        val sessionId = byShareToken[token] ?: return sendJson(ex, 404, JSONObject().put("error", "INVALID_LINK"))
        val session = sessions[sessionId] ?: return sendJson(ex, 404, JSONObject().put("error", "INVALID_LINK"))
        if (session.status == "REVOKED") return sendJson(ex, 410, JSONObject().put("error", "SHARE_REVOKED"))
        if (session.status == "EXPIRED" || System.currentTimeMillis() >= session.expiresAt) {
            return sendJson(ex, 410, JSONObject().put("error", "SHARE_EXPIRED"))
        }
        val items = JSONArray()
        session.files.forEach { sf ->
            items.put(JSONObject().apply {
                put("fileId", sf.fileId)
                put("fileName", sf.fileName)
                put("sizeBytes", sf.sizeBytes)
                put("mimeType", sf.mimeType)
                put("sha256", sf.expectedSha)
            })
        }
        sendJson(
            ex,
            200,
            JSONObject().apply {
                put("sessionId", session.sessionId)
                put("fileCount", session.files.size)
                put("totalBytes", session.files.sumOf { it.sizeBytes })
                put("expiresAt", session.expiresAt)
                put("remainingMs", (session.expiresAt - System.currentTimeMillis()).coerceAtLeast(0L))
                put("items", items)
            }
        )
    }

    private fun handleDecision(ex: HttpExchange) {
        val token = ex.requestURI.path.split('/')[4]
        val sessionId = byShareToken[token] ?: return sendJson(ex, 404, JSONObject().put("error", "INVALID_LINK"))
        val session = sessions[sessionId] ?: return sendJson(ex, 404, JSONObject().put("error", "INVALID_LINK"))
        if (session.status != "ACTIVE") return sendJson(ex, 410, JSONObject().put("error", "SHARE_REVOKED"))
        sendJson(ex, 200, JSONObject().put("ok", true))
    }

    private fun handleDownload(ex: HttpExchange) {
        val parts = ex.requestURI.path.split('/')
        val token = parts[4]
        val fileId = parts[6]
        val sessionId = byShareToken[token] ?: return sendJson(ex, 404, JSONObject().put("error", "INVALID_LINK"))
        val session = sessions[sessionId] ?: return sendJson(ex, 404, JSONObject().put("error", "INVALID_LINK"))
        if (session.status != "ACTIVE") return sendJson(ex, 410, JSONObject().put("error", "SHARE_REVOKED"))
        val sf = session.files.firstOrNull { it.fileId == fileId }
            ?: return sendJson(ex, 404, JSONObject().put("error", "FILE_NOT_FOUND"))
        val all = sf.buffer.toByteArray()
        val range = ex.requestHeaders.getFirst("Range")
        val start = if (range != null && range.startsWith("bytes=")) {
            range.removePrefix("bytes=").substringBefore('-').toIntOrNull() ?: 0
        } else 0
        val slice = all.copyOfRange(start.coerceIn(0, all.size), all.size)
        ex.responseHeaders.add("X-Content-SHA256", sf.expectedSha)
        if (start > 0) {
            ex.responseHeaders.add("Content-Range", "bytes $start-${all.size - 1}/${all.size}")
            ex.sendResponseHeaders(206, slice.size.toLong())
        } else {
            ex.sendResponseHeaders(200, slice.size.toLong())
        }
        ex.responseBody.use { it.write(slice) }
    }

    private fun sendJson(ex: HttpExchange, code: Int, json: JSONObject) {
        val body = json.toString().toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
        ex.sendResponseHeaders(code, body.size.toLong())
        ex.responseBody.use { it.write(body) }
    }

    @Test
    fun enforcesHttpsAndRejectsPlaceholderOrHttpUrls() {
        val prodClient = RemoteShareHttpClient(
            baseUrlProvider = { "YOUR_LINKUP_REMOTE_SHARE_BASE_URL" },
            allowLoopbackHttp = false
        )
        assertNull(prodClient.getConfiguredBaseUrl())
        assertNull(prodClient.validateBaseUrl("http://example.com"))
        assertNull(prodClient.validateBaseUrl("http://127.0.0.1:8080"))
        assertEquals("https://share.linkup.example", prodClient.validateBaseUrl("https://share.linkup.example/"))

        val parsedHttp = prodClient.parseShareLink("http://share.linkup.example/s/" + "a".repeat(40))
        assertTrue(parsedHttp.isFailure)
        assertEquals(RemoteErrorReason.INSECURE_URL, (parsedHttp.exceptionOrNull() as RemoteShareException).reason)
    }

    @Test
    fun endToEndChunkedUploadFinalizeLookupRangeResumeAndRevoke() = runBlocking {
        val client = RemoteShareHttpClient(baseUrlProvider = { baseUrl }, allowLoopbackHttp = true)
        val payloadBytes = ByteArray(300_000) { idx -> ((idx * 19 + 5) and 0xFF).toByte() }
        val sha = RemoteShareStorage.sha256Bytes(payloadBytes, payloadBytes.size)
        val spec = RemoteShareFileInfo(
            fileId = "",
            clientFileId = "c1",
            name = "backup.zip",
            sizeBytes = payloadBytes.size.toLong(),
            mimeType = "application/zip",
            sha256 = sha
        )

        // 1. Create upload session + chunked upload
        val created = client.createUploadSession(listOf(spec)).getOrThrow()
        val serverFile = created.files.single()
        var offset = 0L
        while (offset < payloadBytes.size) {
            val len = minOf(created.chunkSizeBytes, payloadBytes.size - offset.toInt())
            val chunk = payloadBytes.copyOfRange(offset.toInt(), offset.toInt() + len)
            val chunkSha = RemoteShareStorage.sha256Bytes(chunk, len)
            val up = client.uploadChunk(
                created.baseUrl, created.sessionId, serverFile.fileId,
                offset, chunk, len, chunkSha, created.uploadToken
            )
            assertTrue(up.isSuccess)
            offset += len
        }

        // 2. Finalize -> unique share URL
        val generated = client.finalizeSession(created.baseUrl, created.sessionId, created.uploadToken).getOrThrow()
        assertTrue(generated.shareUrl.contains(generated.shareToken))

        // 3. Parse link & lookup metadata before download
        val parsed = client.parseShareLink(generated.shareUrl).getOrThrow()
        val info = client.lookupShare(parsed.baseUrl, parsed.shareToken).getOrThrow()
        assertEquals(1, info.files.size)
        assertEquals("backup.zip", info.files.single().name)
        assertEquals(payloadBytes.size.toLong(), info.totalBytes)

        // 4. Pre-seed `.part` file to verify HTTP Range 206 resume & SHA-256 verification
        val part = RemoteShareStorage.getPartFile(receivedDir, info.sessionId, info.files.single().fileId)
        part.parentFile?.mkdirs()
        part.writeBytes(payloadBytes.copyOfRange(0, 100_000))

        assertTrue(client.submitDecision(info.baseUrl, info.shareToken, accept = true).isSuccess)
        val dl = client.downloadFileWithResume(info.baseUrl, info.shareToken, info.files.single(), part, onBytes = {})
        assertTrue("Expected download success: ${dl.exceptionOrNull()?.message}", dl.isSuccess)
        assertArrayEquals(payloadBytes, dl.getOrThrow().readBytes())

        // 5. Sender deletes link -> subsequent lookup returns LINK_DELETED
        assertTrue(client.deleteSession(generated.baseUrl, generated.sessionId, generated.uploadToken).isSuccess)
        val afterDelete = client.lookupShare(parsed.baseUrl, parsed.shareToken)
        assertTrue(afterDelete.isFailure)
        assertEquals(RemoteErrorReason.LINK_DELETED, (afterDelete.exceptionOrNull() as RemoteShareException).reason)
    }

    @Test
    fun expiredLinkIsRejectedWithoutSavingFiles() = runBlocking {
        val client = RemoteShareHttpClient(baseUrlProvider = { baseUrl }, allowLoopbackHttp = true)
        val token = "RS_expired_" + "b".repeat(36)
        val sid = UUID.randomUUID().toString()
        sessions[sid] = StoredSession(
            sessionId = sid,
            uploadToken = "up_unused",
            shareToken = token,
            status = "ACTIVE",
            expiresAt = System.currentTimeMillis() - 10_000L
        )
        byShareToken[token] = sid

        val res = client.lookupShare(baseUrl, token)
        assertTrue(res.isFailure)
        assertEquals(RemoteErrorReason.LINK_EXPIRED, (res.exceptionOrNull() as RemoteShareException).reason)
        assertTrue(receivedDir.listFiles().isNullOrEmpty())
    }

    @Test
    fun homeShowsOnlySendAndReceiveAndInputHasOneFieldWithContinue() {
        val client = RemoteShareHttpClient(baseUrlProvider = { baseUrl }, allowLoopbackHttp = true)
        val controller = RemoteShareController(context, httpClient = client, internetCheck = { true })
        try {
            composeTestRule.setContent {
                LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                    RemoteShareScreen(
                        onBack = {},
                        initialStage = RemoteShareStage.HOME,
                        controllerOverride = controller
                    )
                }
            }
            composeTestRule.onNodeWithTag("remote_share_home").assertIsDisplayed()
            composeTestRule.onNodeWithTag("remote_share_send_btn").assertIsDisplayed()
            composeTestRule.onNodeWithTag("remote_share_receive_btn").assertIsDisplayed()
            composeTestRule.onNodeWithText("Send").assertIsDisplayed()
            composeTestRule.onNodeWithText("Receive").assertIsDisplayed()

            controller.openReceiveInput()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("remote_share_link_input").assertIsDisplayed()
            composeTestRule.onNodeWithTag("remote_share_continue_btn").assertIsDisplayed()
            assertFalse(controller.isBusy.value)
            assertNotNull(controller.linkInput.value)
        } finally {
            controller.dispose()
        }
    }
}
