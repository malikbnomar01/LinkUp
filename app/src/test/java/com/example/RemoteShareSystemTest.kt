package com.example

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.RemoteShareSessionEntity
import com.example.data.local.TransferHistoryRepository
import com.example.share.engine.RemoteReceiveUiState
import com.example.share.engine.RemoteShareApiClient
import com.example.share.engine.RemoteShareEngine
import com.example.share.engine.RemoteShareErrorCode
import com.example.share.engine.SafeStorageHelper
import com.example.share.model.FileManifestItem
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RemoteShareSystemTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private lateinit var tempDir: File

    private val storedBlobs = ConcurrentHashMap<String, ByteArray>()
    private val revokedSessions = ConcurrentHashMap.newKeySet<String>()
    private val uploadTokenBySession = ConcurrentHashMap<String, String>()
    private val sessionByShareToken = ConcurrentHashMap<String, String>()
    private val fileMetaBySession = ConcurrentHashMap<String, MutableList<JSONObject>>()
    private val fileBytesById = ConcurrentHashMap<String, ByteArray>()
    private val downloadAttempts = AtomicInteger(0)
    private val simulatePartialInterruptOnce = AtomicBoolean(false)
    private val tamperNextDownload = AtomicBoolean(false)
    private var lastDecision: String? = null

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempDir = File(context.cacheDir, "rs_test_${UUID.randomUUID()}").apply { mkdirs() }

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex -> handleRequest(ex) }
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun tearDown() {
        server.stop(0)
        db.close()
        tempDir.deleteRecursively()
    }

    private fun handleRequest(ex: HttpExchange) {
        val path = ex.requestURI.path
        val method = ex.requestMethod
        try {
            when {
                method == "POST" && path == "/api/v1/shares" -> {
                    val body = JSONObject(ex.requestBody.bufferedReader().readText())
                    val files = body.getJSONArray("files")
                    val sid = UUID.randomUUID().toString()
                    val uploadTok = "u_${UUID.randomUUID().toString().replace("-", "")}${UUID.randomUUID().toString().replace("-", "")}"
                    uploadTokenBySession[sid] = uploadTok
                    val outFiles = JSONArray()
                    val savedMeta = mutableListOf<JSONObject>()
                    for (i in 0 until files.length()) {
                        val f = files.getJSONObject(i)
                        val fid = UUID.randomUUID().toString()
                        val entry = JSONObject().apply {
                            put("fileId", fid)
                            put("clientFileId", f.optString("clientFileId"))
                            put("fileName", f.getString("fileName"))
                            put("sizeBytes", f.getLong("sizeBytes"))
                            put("mimeType", f.optString("mimeType", "application/octet-stream"))
                            put("sha256", f.optString("sha256"))
                            put("receivedBytes", 0L)
                            put("complete", false)
                        }
                        savedMeta.add(entry)
                        outFiles.put(entry)
                        fileBytesById[fid] = ByteArray(f.getLong("sizeBytes").toInt())
                    }
                    fileMetaBySession[sid] = savedMeta
                    val maxTtl = 8L * 3600L * 1000L
                    val resp = JSONObject().apply {
                        put("sessionId", sid)
                        put("uploadToken", uploadTok)
                        put("chunkSizeBytes", 16 * 1024)
                        put("maxTtlMs", maxTtl)
                        put("requestedTtlMs", minOf(body.optLong("ttlMs", maxTtl), maxTtl))
                        put("files", outFiles)
                    }
                    respondJson(ex, 201, resp)
                }
                method == "PUT" && path.contains("/chunks/") -> {
                    val parts = path.split("/")
                    val sid = parts[4]
                    val fid = parts[6]
                    val offset = parts[8].toInt()
                    val bytes = ex.requestBody.readBytes()
                    val buf = fileBytesById[fid] ?: ByteArray(offset + bytes.size)
                    System.arraycopy(bytes, 0, buf, offset, bytes.size)
                    fileBytesById[fid] = buf
                    val meta = fileMetaBySession[sid]?.first { it.getString("fileId") == fid }
                    meta?.put("receivedBytes", (offset + bytes.size).toLong())
                    meta?.put("complete", (offset + bytes.size).toLong() == meta.getLong("sizeBytes"))
                    respondJson(
                        ex,
                        200,
                        JSONObject().put("fileId", fid).put("receivedBytes", offset + bytes.size).put("complete", true)
                    )
                }
                method == "POST" && path.endsWith("/finalize") -> {
                    val sid = path.split("/")[4]
                    val shareTok = "s_${UUID.randomUUID().toString().replace("-", "")}${UUID.randomUUID().toString().replace("-", "")}"
                    sessionByShareToken[shareTok] = sid
                    val now = System.currentTimeMillis()
                    val ttl = 8L * 3600L * 1000L
                    val items = JSONArray()
                    fileMetaBySession[sid]?.forEach { m ->
                        val fid = m.getString("fileId")
                        val raw = fileBytesById[fid] ?: ByteArray(0)
                        val sha = sha256(raw)
                        storedBlobs[fid] = raw
                        m.put("sha256", sha)
                        items.put(m)
                    }
                    val resp = JSONObject().apply {
                        put("sessionId", sid)
                        put("shareToken", shareTok)
                        put("shareUrl", "$baseUrl/s/$shareTok")
                        put("finalizedAt", now)
                        put("expiresAt", now + ttl)
                        put("ttlMs", ttl)
                        put("items", items)
                    }
                    respondJson(ex, 200, resp)
                }
                method == "DELETE" && path.startsWith("/api/v1/shares/") -> {
                    val sid = path.split("/")[4]
                    revokedSessions.add(sid)
                    fileMetaBySession[sid]?.forEach { storedBlobs.remove(it.getString("fileId")) }
                    respondJson(ex, 200, JSONObject().put("status", "REVOKED").put("filesDeleted", true))
                }
                method == "GET" && path.endsWith("/download") -> {
                    val parts = path.split("/")
                    val shareTok = parts[4]
                    val fid = parts[6]
                    val sid = sessionByShareToken[shareTok]
                    if (sid == null || revokedSessions.contains(sid)) {
                        respondJson(ex, 410, JSONObject().put("error", "SHARE_REVOKED").put("message", "Revoked"))
                        return
                    }
                    val raw = storedBlobs[fid] ?: run {
                        respondJson(ex, 404, JSONObject().put("error", "NOT_FOUND"))
                        return
                    }
                    val attempt = downloadAttempts.incrementAndGet()
                    val data = if (tamperNextDownload.getAndSet(false)) {
                        raw.copyOf().also { if (it.isNotEmpty()) it[0] = (it[0].toInt() xor 0xFF).toByte() }
                    } else raw
                    val rangeHeader = ex.requestHeaders.getFirst("Range")
                    val start = if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                        rangeHeader.removePrefix("bytes=").substringBefore("-").toIntOrNull() ?: 0
                    } else 0
                    val slice = data.copyOfRange(start, data.size)
                    ex.responseHeaders.set("Accept-Ranges", "bytes")
                    ex.responseHeaders.set("X-Content-SHA256", sha256(raw))
                    if (simulatePartialInterruptOnce.getAndSet(false) && attempt == 1) {
                        val half = slice.size / 2
                        ex.sendResponseHeaders(200, slice.size.toLong())
                        ex.responseBody.use { it.write(slice, 0, half) }
                        return
                    }
                    val code = if (start > 0) 206 else 200
                    if (start > 0) {
                        ex.responseHeaders.set("Content-Range", "bytes $start-${data.size - 1}/${data.size}")
                    }
                    ex.sendResponseHeaders(code, slice.size.toLong())
                    ex.responseBody.use { it.write(slice) }
                }
                method == "POST" && path.endsWith("/decision") -> {
                    val body = JSONObject(ex.requestBody.bufferedReader().readText())
                    lastDecision = body.optString("decision")
                    respondJson(ex, 200, JSONObject().put("decision", lastDecision))
                }
                method == "GET" && path.endsWith("/manage") -> {
                    val sid = path.split("/")[4]
                    val status = if (revokedSessions.contains(sid)) "REVOKED" else "ACTIVE"
                    respondJson(ex, 200, JSONObject().put("sessionId", sid).put("status", status))
                }
                method == "GET" && path.startsWith("/api/v1/shares/") -> {
                    val shareTok = path.split("/")[4]
                    val sid = sessionByShareToken[shareTok]
                    if (sid == null) {
                        respondJson(ex, 404, JSONObject().put("error", "INVALID_LINK").put("message", "Invalid link"))
                        return
                    }
                    if (revokedSessions.contains(sid)) {
                        respondJson(ex, 410, JSONObject().put("error", "SHARE_REVOKED").put("message", "Revoked by sender"))
                        return
                    }
                    val list = fileMetaBySession[sid].orEmpty()
                    val arr = JSONArray()
                    var total = 0L
                    list.forEach {
                        total += it.getLong("sizeBytes")
                        arr.put(it)
                    }
                    val now = System.currentTimeMillis()
                    respondJson(
                        ex,
                        200,
                        JSONObject().apply {
                            put("sessionId", sid)
                            put("status", "ACTIVE")
                            put("fileCount", list.size)
                            put("totalBytes", total)
                            put("expiresAt", now + 8L * 3600L * 1000L)
                            put("remainingMs", 8L * 3600L * 1000L)
                            put("items", arr)
                        }
                    )
                }
                else -> respondJson(ex, 404, JSONObject().put("error", "NOT_FOUND"))
            }
        } catch (e: Exception) {
            respondJson(ex, 500, JSONObject().put("error", e.message ?: "ERR"))
        }
    }

    private fun respondJson(ex: HttpExchange, code: Int, json: JSONObject) {
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        ex.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
        ex.sendResponseHeaders(code, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun enforcesHttpsAndRejectsUnconfiguredPlaceholder() {
        val unconfigured = RemoteShareApiClient(baseUrlProvider = { "YOUR_LINKUP_REMOTE_SHARE_BASE_URL" })
        assertEquals(null, unconfigured.resolveConfiguredBaseUrl())

        val insecure = RemoteShareApiClient(baseUrlProvider = { "http://example.com" })
        assertEquals(null, insecure.resolveConfiguredBaseUrl())
        val parsedInsecure = insecure.parseShareInput("http://example.com/s/${"A".repeat(43)}")
        assertTrue(parsedInsecure.isFailure)
        assertEquals(
            RemoteShareErrorCode.INSECURE_URL,
            (parsedInsecure.exceptionOrNull() as com.example.share.engine.RemoteShareApiException).code
        )
    }

    @Test
    fun uploadDownloadResumeNonOverwriteAndRevokeEndToEnd(): Unit = runBlocking {
        val payloadBytes = ByteArray(40 * 1024) { (it * 31 % 251).toByte() }
        val sourceFile = File(tempDir, "report.pdf").apply { writeBytes(payloadBytes) }

        val receivedDir = SafeStorageHelper.getReceivedFilesDirectory(context).apply { mkdirs() }
        // Pre-create an existing file with the same name to verify non-overwriting save
        val preExisting = File(receivedDir, "report.pdf").apply { writeText("existing-content") }

        val apiClient = RemoteShareApiClient(baseUrlProvider = { baseUrl }, allowLoopbackHttp = true)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val engine = RemoteShareEngine(
            context = context,
            historyRepository = TransferHistoryRepository(db.transferRecordDao()),
            scope = scope,
            sessionDao = db.remoteShareSessionDao(),
            apiClient = apiClient,
            networkAvailabilityCheck = { true }
        )

        var createdUrl = ""
        var createdSessionId = ""
        engine.createRemoteTransfer(
            senderEmail = "sender",
            recipientEmail = "receiver",
            items = listOf(
                FileManifestItem(
                    fileId = "local_1",
                    fileName = "report.pdf",
                    declaredSizeBytes = payloadBytes.size.toLong(),
                    mimeType = "application/pdf",
                    localFilePath = sourceFile.absolutePath
                )
            ),
            expirationHours = 24L, // Must be clamped to <= 8h
            onSuccess = { inv ->
                createdUrl = inv.shareUrl
                createdSessionId = inv.invitationId
                assertTrue(inv.expiresAt - inv.createdAt <= RemoteShareEngine.MAX_EXPIRATION_MS)
            },
            onError = { msg -> throw AssertionError("Unexpected upload error: $msg") }
        )

        // Wait briefly for IO coroutine and dispatch Main callbacks
        var waited = 0
        while (createdUrl.isEmpty() && waited < 100) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(50)
            waited++
        }
        assertTrue(
            "Share URL should be generated after upload (state=${engine.transferState.value}, msg=${engine.progress.value.statusMessage})",
            createdUrl.isNotEmpty()
        )
        assertEquals(1, engine.activeSessions.first().size)

        // Lookup metadata & simulate interrupted download that resumes via HTTP Range
        simulatePartialInterruptOnce.set(true)
        engine.lookupShareLink(createdUrl)
        waited = 0
        while (engine.receiveState.value !is RemoteReceiveUiState.Review && waited < 100) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(50)
            waited++
        }
        assertTrue(engine.receiveState.value is RemoteReceiveUiState.Review)

        engine.acceptAndDownloadIncomingShare()
        waited = 0
        while (engine.receiveState.value !is RemoteReceiveUiState.Completed && waited < 120) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(50)
            waited++
        }
        val completed = engine.receiveState.value as RemoteReceiveUiState.Completed
        assertEquals("accept", lastDecision)
        assertEquals(1, completed.files.size)
        assertEquals("existing-content", preExisting.readText())
        assertNotEquals("report.pdf", completed.files.first().fileName)
        assertTrue(File(completed.files.first().savedPath).readBytes().contentEquals(payloadBytes))
        assertTrue("Download should have resumed after interruption", downloadAttempts.get() >= 2)

        // Verify SHA-256 mismatch rejects corrupt payload cleanly
        val parsed = apiClient.parseShareInput(createdUrl).getOrThrow()
        val firstFileId = fileMetaBySession[createdSessionId]!!.first().getString("fileId")
        val corruptPart = File(tempDir, "corrupt.part")
        tamperNextDownload.set(true)
        val corruptRes = apiClient.downloadFileWithResume(
            baseUrl = parsed.baseUrl,
            shareToken = parsed.shareToken,
            fileId = firstFileId,
            expectedSizeBytes = payloadBytes.size.toLong(),
            expectedSha256 = sha256(payloadBytes),
            partFile = corruptPart,
            onProgress = {}
        )
        assertTrue(corruptRes.isFailure)
        assertEquals(
            RemoteShareErrorCode.CHECKSUM_MISMATCH,
            (corruptRes.exceptionOrNull() as com.example.share.engine.RemoteShareApiException).code
        )
        assertFalse(corruptPart.exists())

        // Revoke removes active session immediately and invalidates link on server
        assertTrue(engine.revokeRemoteSession(createdSessionId))
        assertEquals(0, engine.activeSessions.first().size)
        assertTrue(revokedSessions.contains(createdSessionId))
        assertFalse(db.remoteShareSessionDao().getAllSnapshot().any { it.status == RemoteShareSessionEntity.STATUS_ACTIVE })

        preExisting.delete()
        File(completed.files.first().savedPath).delete()
    }
}
