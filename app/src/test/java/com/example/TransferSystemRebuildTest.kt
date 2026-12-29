package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.localshare.engine.LocalShareStorage
import com.example.localshare.model.LocalManifestFile
import com.example.localshare.model.LocalSelectedFile
import com.example.localshare.model.LocalShareManifest
import com.example.remoteshare.engine.RemoteShareHttpClient
import com.example.remoteshare.engine.RemoteShareStorage
import com.example.remoteshare.model.RemoteShareFileInfo
import com.example.remoteshare.ui.RemoteShareScreen
import com.example.share.service.RemoteShareServiceBridge
import com.example.share.service.TransferServiceBridge
import com.example.sharecore.BandwidthThrottle
import com.example.sharecore.ConflictResolution
import com.example.sharecore.FolderScanner
import com.example.sharecore.ShareFormatters
import com.example.sharecore.TransferCheckpoint
import com.example.sharecore.TransferCheckpointStore
import com.example.sharecore.TransferPathUtils
import com.example.sharecore.TransferSpeedMode
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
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
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TransferSystemRebuildTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.cacheDir, "transfer_rebuild_${UUID.randomUUID()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        TransferServiceBridge.onPauseRequested = null
        TransferServiceBridge.onResumeRequested = null
        TransferServiceBridge.onCancelRequested = null
        RemoteShareServiceBridge.onPauseRequested = null
        RemoteShareServiceBridge.onResumeRequested = null
        RemoteShareServiceBridge.onCancelRequested = null
        tempDir.deleteRecursively()
    }

    @Test
    fun formattersHandle64BitMultiGigabyteAndTerabyteValuesWithoutOverflow() {
        val mb500 = 500L * 1024L * 1024L
        val gb2 = 2L * 1024L * 1024L * 1024L
        val gb5 = 5L * 1024L * 1024L * 1024L
        val gb10 = 10L * 1024L * 1024L * 1024L
        val gb20 = 20L * 1024L * 1024L * 1024L
        val gb500 = 500L * 1024L * 1024L * 1024L
        val tb2 = 2L * 1024L * 1024L * 1024L * 1024L

        assertEquals("500.0 MB", ShareFormatters.formatBytes(mb500))
        assertEquals("2.00 GB", ShareFormatters.formatBytes(gb2))
        assertEquals("5.00 GB", ShareFormatters.formatBytes(gb5))
        assertEquals("10.00 GB", ShareFormatters.formatBytes(gb10))
        assertEquals("20.00 GB", ShareFormatters.formatBytes(gb20))
        assertEquals("500.00 GB", ShareFormatters.formatBytes(gb500))
        assertEquals("2.00 TB", ShareFormatters.formatBytes(tb2))

        val totalSum = gb2 + gb5 + gb10 + gb20 + gb500 + tb2
        assertTrue(totalSum > tb2)
        assertEquals(BandwidthThrottle.NORMAL_MAX_BYTES_PER_SEC, 375_000L)

        // ETA at 3 Mbps for 20 GB (~15.9 hours) must not overflow 32-bit Int
        val etaSec = ShareFormatters.formatEtaSeconds(gb20, 375_000L)
        assertNotNull(etaSec)
        assertTrue(etaSec!! > 50_000L)
        assertTrue(ShareFormatters.formatEta(etaSec).contains("h"))
    }

    @Test
    fun transferPathUtilsBlocksTraversalAndRemapsFolderConflictsCoherently() {
        assertEquals("secret/a/b.txt", TransferPathUtils.sanitizeRelativePath("../../secret/a/b.txt"))
        assertEquals("folder/sub/doc.pdf", TransferPathUtils.sanitizeRelativePath("C:\\..\\folder\\sub\\doc.pdf"))
        assertEquals("clean_file.txt", TransferPathUtils.sanitizeRelativePath("../../../", "clean_file.txt"))
        assertEquals("", TransferPathUtils.sanitizeFolderRelativePath("../../.."))

        val root = File(tempDir, "received").apply { mkdirs() }
        assertNull(TransferPathUtils.safeResolveChild(root, "../.."))
        val safe = TransferPathUtils.safeResolveChild(root, "../../Trip/photo.jpg")
        assertNotNull(safe)
        assertTrue(safe!!.canonicalPath.startsWith(root.canonicalPath + File.separator))

        // Existing folder & file conflict detection
        File(root, "Trip").mkdirs()
        File(root, "notes.txt").writeText("existing")
        val conflicts = TransferPathUtils.detectConflicts(
            receivedDir = root,
            relativePaths = listOf("Trip/Day1/a.jpg", "Trip/Day2/b.jpg", "notes.txt", "fresh.bin"),
            emptyFolders = listOf("Trip/Empty", "NewEmpty")
        )
        assertEquals(listOf("Trip", "notes.txt"), conflicts.map { it.displayName })

        // KEEP_BOTH remaps entire Trip folder coherently to "Trip (1)"
        val remap = mutableMapOf<String, String>()
        val destA = TransferPathUtils.resolveDestinationFile(root, "Trip/Day1/a.jpg", ConflictResolution.KEEP_BOTH, remap)
        val destB = TransferPathUtils.resolveDestinationFile(root, "Trip/Day2/b.jpg", ConflictResolution.KEEP_BOTH, remap)
        val destEmpty = TransferPathUtils.resolveDestinationEmptyFolder(root, "Trip/Empty", ConflictResolution.KEEP_BOTH, remap)
        assertEquals("Trip (1)", destA.parentFile?.parentFile?.name)
        assertEquals("Trip (1)", destB.parentFile?.parentFile?.name)
        assertEquals("Trip (1)", destEmpty?.parentFile?.name)

        val destNoteKeepBoth = TransferPathUtils.resolveDestinationFile(root, "notes.txt", ConflictResolution.KEEP_BOTH, remap)
        assertEquals("notes (1).txt", destNoteKeepBoth.name)

        val destNoteOverwrite = TransferPathUtils.resolveDestinationFile(root, "notes.txt", ConflictResolution.OVERWRITE, mutableMapOf())
        assertEquals("notes.txt", destNoteOverwrite.name)
    }

    @Test
    fun folderScannerHandlesNestedEmptyFoldersAnd2500FilesIteratively() {
        val root = File(tempDir, "BigFolder").apply { mkdirs() }
        val emptyA = File(root, "EmptyA").apply { mkdirs() }
        val nestedEmpty = File(root, "Level1/Level2/EmptyLeaf").apply { mkdirs() }
        assertTrue(emptyA.isDirectory && nestedEmpty.isDirectory)

        val expectedBytes = 2500L * 10L
        for (i in 0 until 2500) {
            val sub = File(root, "Bucket_${i % 10}").apply { mkdirs() }
            File(sub, "f_$i.txt").writeText("0123456789")
        }

        val result = FolderScanner.scanFolder(root)
        assertEquals("BigFolder", result.rootName)
        assertEquals(2500, result.fileCount)
        assertEquals(expectedBytes, result.totalBytes)
        assertTrue(result.emptyFolders.contains("BigFolder/EmptyA"))
        assertTrue(result.emptyFolders.contains("BigFolder/Level1/Level2/EmptyLeaf"))

        val summary = FolderScanner.computeFolderSummary(root.absolutePath)
        assertEquals(2500, summary.fileCount)
        assertEquals(2, summary.emptyFolderCount)
        assertEquals(expectedBytes, summary.totalBytes)

        assertTrue(FolderScanner.isPathInsideFolder(File(root, "Bucket_0/f_0.txt").absolutePath, root.absolutePath))
        assertFalse(FolderScanner.isPathInsideFolder(File(tempDir, "Other/f_0.txt").absolutePath, root.absolutePath))
    }

    @Test
    fun bandwidthThrottleEnforces3MbpsForNormalAndSwitchesLiveForVipActivationAndExpiry() {
        val isVip = AtomicBoolean(false)
        val fakeClockNanos = AtomicLong(0L)
        val sleptMs = mutableListOf<Long>()

        val throttle = BandwidthThrottle(
            maxBytesPerSecond = BandwidthThrottle.NORMAL_MAX_BYTES_PER_SEC,
            isUnlimitedProvider = { isVip.get() },
            clockNanos = { fakeClockNanos.get() },
            sleeper = { ms ->
                sleptMs.add(ms)
                fakeClockNanos.addAndGet(ms * 1_000_000L)
            }
        )

        // 1. Normal mode: 3 Mbps (375,000 B/s) -> sending 375,000 bytes twice must pace ~1000ms
        assertEquals(TransferSpeedMode.LIMITED_3_MBPS, throttle.currentMode())
        assertEquals(BandwidthThrottle.LIMITED_SLICE_BYTES, throttle.recommendedSliceSize(256 * 1024))
        throttle.consume(375_000)
        throttle.consume(375_000)
        val normalSleepTotal = sleptMs.sum()
        assertTrue("Expected ~1000ms pacing for 3 Mbps, got ${normalSleepTotal}ms", normalSleepTotal in 950L..1100L)

        // 2. Live upgrade to VIP mid-transfer -> ZERO sleep, full slice size
        isVip.set(true)
        sleptMs.clear()
        assertEquals(TransferSpeedMode.UNLIMITED_VIP, throttle.currentMode())
        assertEquals(256 * 1024, throttle.recommendedSliceSize(256 * 1024))
        throttle.consume(10 * 1024 * 1024)
        assertEquals(0L, sleptMs.sum())

        // 3. Live VIP expiration mid-transfer -> 3 Mbps limit immediately restored
        isVip.set(false)
        sleptMs.clear()
        assertEquals(TransferSpeedMode.LIMITED_3_MBPS, throttle.currentMode())
        assertEquals(BandwidthThrottle.LIMITED_SLICE_BYTES, throttle.recommendedSliceSize(256 * 1024))
        throttle.consume(375_000)
        throttle.consume(375_000)
        val expiredSleepTotal = sleptMs.sum()
        assertTrue("Expected throttle restored (~1000ms), got ${expiredSleepTotal}ms", expiredSleepTotal in 950L..1100L)
    }

    @Test
    fun checkpointStoreAndStorageFolderExpansionAndCleanupWork() {
        val store = TransferCheckpointStore(context)
        val cp = TransferCheckpoint(
            channel = "linkup_share",
            transferId = "tx-1",
            role = "receive",
            completedFileIds = setOf("f1", "f2"),
            totalBytes = 10_000L,
            transferredBytes = 5_000L
        )
        store.save(cp)
        val loaded = store.load("linkup_share", "tx-1")
        assertNotNull(loaded)
        assertEquals(setOf("f1", "f2"), loaded?.completedFileIds)
        store.clear("linkup_share", "tx-1")
        assertNull(store.load("linkup_share", "tx-1"))

        val srcFolder = File(tempDir, "Album").apply { mkdirs() }
        File(srcFolder, "cover.jpg").writeText("cover")
        File(srcFolder, "EmptyDisc").mkdirs()

        val selected = listOf(
            LocalSelectedFile(
                id = "dir-1",
                name = "Album",
                sizeBytes = 5L,
                mimeType = "inode/directory",
                filePath = srcFolder.absolutePath,
                relativePath = "Album",
                isFolder = true
            )
        )
        val (expandedFiles, emptyFolders) = LocalShareStorage.expandSelectionToFilesAndEmptyFolders(context, selected)
        assertEquals(1, expandedFiles.size)
        assertEquals("Album/cover.jpg", expandedFiles[0].relativePath)
        assertEquals(listOf("Album/EmptyDisc"), emptyFolders)

        // Verify conflict detection & partial cleanup
        val receivedDir = File(tempDir, "rx").apply { mkdirs() }
        val manifest = LocalShareManifest(
            transferId = "s-99",
            senderName = "Sender",
            files = listOf(
                LocalManifestFile("f1", "cover.jpg", 5L, "image/jpeg", "", "Album/cover.jpg")
            ),
            totalBytes = 5L,
            emptyFolders = emptyFolders
        )
        File(receivedDir, "Album").mkdirs()
        assertEquals(1, LocalShareStorage.detectConflicts(receivedDir, manifest).size)

        val part = LocalShareStorage.getPartialFile(receivedDir, "s-99", "f1").apply { writeText("partial") }
        assertTrue(part.exists())
        LocalShareStorage.deletePartialFilesForTransfer(receivedDir, "s-99")
        assertFalse(part.exists())

        // RemoteShareStorage equivalent sanity check
        val remotePart = RemoteShareStorage.getPartFile(receivedDir, "rs-1", "rf1").apply { writeText("partial") }
        assertTrue(remotePart.exists())
        RemoteShareStorage.deletePartialFilesForSession(receivedDir, "rs-1")
        assertFalse(remotePart.exists())
    }

    @Test
    fun remoteShareHttpClientPreservesHierarchyResumesAndVerifiesSha256() = runBlocking {
        val payload = ByteArray(100 * 1024) { idx -> ((idx * 19 + 7) and 0xFF).toByte() }
        val expectedSha = sha256Hex(payload)
        var capturedCreateJson: JSONObject? = null
        val corruptFirstAttempt = AtomicBoolean(false)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val baseUrl = "http://127.0.0.1:${server.address.port}"
        val shareToken = "T".repeat(44)
        val sessionId = "11111111-1111-1111-1111-111111111111"
        val fileId = "22222222-2222-2222-2222-222222222222"
        val emptyFileId = "33333333-3333-3333-3333-333333333333"

        server.createContext("/api/v1/shares") { ex ->
            val path = ex.requestURI.path
            val method = ex.requestMethod
            when {
                method == "POST" && path == "/api/v1/shares" -> {
                    val body = ex.requestBody.readBytes().toString(Charsets.UTF_8)
                    capturedCreateJson = JSONObject(body)
                    val resp = JSONObject().apply {
                        put("sessionId", sessionId)
                        put("uploadToken", "U".repeat(44))
                        put("chunkSizeBytes", 64 * 1024)
                        put("emptyFolders", capturedCreateJson!!.optJSONArray("emptyFolders") ?: JSONArray())
                        put("files", JSONArray().apply {
                            put(JSONObject().apply {
                                put("fileId", fileId)
                                put("clientFileId", "c1")
                                put("fileName", "photo.bin")
                                put("relativePath", "Holiday/Sub/photo.bin")
                                put("sizeBytes", payload.size)
                                put("mimeType", "application/octet-stream")
                                put("sha256", expectedSha)
                                put("receivedBytes", 0)
                                put("complete", false)
                            })
                        })
                    }.toString().toByteArray(Charsets.UTF_8)
                    ex.responseHeaders.add("Content-Type", "application/json")
                    ex.sendResponseHeaders(201, resp.size.toLong())
                    ex.responseBody.use { it.write(resp) }
                }

                method == "GET" && path == "/api/v1/shares/$shareToken" -> {
                    val resp = JSONObject().apply {
                        put("sessionId", sessionId)
                        put("fileCount", 2)
                        put("totalBytes", payload.size)
                        put("expiresAt", System.currentTimeMillis() + 3600_000L)
                        put("remainingMs", 3600_000L)
                        put("emptyFolders", JSONArray().put("Holiday/EmptyDir"))
                        put("items", JSONArray().apply {
                            put(JSONObject().apply {
                                put("fileId", fileId)
                                put("clientFileId", "c1")
                                put("fileName", "photo.bin")
                                put("relativePath", "Holiday/Sub/photo.bin")
                                put("sizeBytes", payload.size)
                                put("mimeType", "application/octet-stream")
                                put("sha256", expectedSha)
                            })
                            put(JSONObject().apply {
                                put("fileId", emptyFileId)
                                put("clientFileId", "c2")
                                put("fileName", "zero.txt")
                                put("relativePath", "Holiday/zero.txt")
                                put("sizeBytes", 0)
                                put("mimeType", "text/plain")
                                put("sha256", sha256Hex(ByteArray(0)))
                            })
                        })
                    }.toString().toByteArray(Charsets.UTF_8)
                    ex.responseHeaders.add("Content-Type", "application/json")
                    ex.sendResponseHeaders(200, resp.size.toLong())
                    ex.responseBody.use { it.write(resp) }
                }

                method == "GET" && path == "/api/v1/shares/$shareToken/files/$fileId/download" -> {
                    val range = ex.requestHeaders.getFirst("Range")
                    val start = range?.substringAfter("bytes=")?.substringBefore('-')?.trim()?.toIntOrNull() ?: 0
                    val slice = payload.copyOfRange(start, payload.size)
                    val outBytes = if (corruptFirstAttempt.getAndSet(false)) {
                        slice.copyOf().also { if (it.isNotEmpty()) it[0] = (it[0].toInt() xor 0xFF).toByte() }
                    } else {
                        slice
                    }
                    ex.responseHeaders.add("Accept-Ranges", "bytes")
                    ex.responseHeaders.add("X-Content-SHA256", expectedSha)
                    if (start > 0) {
                        ex.responseHeaders.add("Content-Range", "bytes $start-${payload.size - 1}/${payload.size}")
                        ex.sendResponseHeaders(206, outBytes.size.toLong())
                    } else {
                        ex.sendResponseHeaders(200, outBytes.size.toLong())
                    }
                    ex.responseBody.use { it.write(outBytes) }
                }

                method == "GET" && path == "/api/v1/shares/$shareToken/files/$emptyFileId/download" -> {
                    ex.responseHeaders.add("X-Content-SHA256", sha256Hex(ByteArray(0)))
                    ex.sendResponseHeaders(200, 0L)
                    ex.responseBody.close()
                }

                else -> {
                    ex.sendResponseHeaders(404, 0L)
                    ex.responseBody.close()
                }
            }
        }
        server.start()

        try {
            val client = RemoteShareHttpClient(
                baseUrlProvider = { baseUrl },
                allowLoopbackHttp = true
            )

            // 1. Upload manifest sends relativePath and emptyFolders
            val created = client.createUploadSession(
                files = listOf(
                    RemoteShareFileInfo(
                        fileId = "",
                        clientFileId = "c1",
                        name = "photo.bin",
                        sizeBytes = payload.size.toLong(),
                        mimeType = "application/octet-stream",
                        sha256 = expectedSha,
                        relativePath = "Holiday/Sub/photo.bin"
                    )
                ),
                emptyFolders = listOf("Holiday/EmptyDir")
            ).getOrThrow()
            assertEquals(listOf("Holiday/EmptyDir"), created.emptyFolders)
            assertEquals(
                "Holiday/Sub/photo.bin",
                capturedCreateJson!!.getJSONArray("files").getJSONObject(0).getString("relativePath")
            )

            // 2. Lookup preserves relativePath & emptyFolders
            val info = client.lookupShare(baseUrl, shareToken).getOrThrow()
            assertEquals(listOf("Holiday/EmptyDir"), info.emptyFolders)
            assertEquals("Holiday/Sub/photo.bin", info.files[0].effectiveRelativePath)

            // 3. Resume download from partial .part file
            val partFile = File(tempDir, "resume.part")
            partFile.writeBytes(payload.copyOfRange(0, 32 * 1024))
            val resumed = client.downloadFileWithResume(
                baseUrl = baseUrl,
                shareToken = shareToken,
                file = info.files[0],
                partFile = partFile,
                onBytes = {}
            ).getOrThrow()
            assertArrayEquals(payload, resumed.readBytes())

            // 4. SHA-256 mismatch rejects and deletes corrupted .part file
            val badPart = File(tempDir, "bad.part")
            corruptFirstAttempt.set(true)
            val badResult = client.downloadFileWithResume(
                baseUrl = baseUrl,
                shareToken = shareToken,
                file = info.files[0],
                partFile = badPart,
                onBytes = {}
            )
            assertTrue(badResult.isFailure)
            assertFalse(badPart.exists())

            // 5. Zero-byte file downloads & verifies cleanly
            val zeroPart = File(tempDir, "zero.part")
            val zeroRes = client.downloadFileWithResume(
                baseUrl = baseUrl,
                shareToken = shareToken,
                file = info.files[1],
                partFile = zeroPart,
                onBytes = {}
            ).getOrThrow()
            assertEquals(0L, zeroRes.length())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun foregroundServiceBridgesInvokePauseResumeCancelCallbacks() {
        val events = mutableListOf<String>()
        TransferServiceBridge.onPauseRequested = { events.add("local_pause") }
        TransferServiceBridge.onResumeRequested = { events.add("local_resume") }
        TransferServiceBridge.onCancelRequested = { events.add("local_cancel") }
        RemoteShareServiceBridge.onPauseRequested = { events.add("remote_pause") }
        RemoteShareServiceBridge.onResumeRequested = { events.add("remote_resume") }
        RemoteShareServiceBridge.onCancelRequested = { events.add("remote_cancel") }

        TransferServiceBridge.onPauseRequested?.invoke()
        TransferServiceBridge.onResumeRequested?.invoke()
        TransferServiceBridge.onCancelRequested?.invoke()
        RemoteShareServiceBridge.onPauseRequested?.invoke()
        RemoteShareServiceBridge.onResumeRequested?.invoke()
        RemoteShareServiceBridge.onCancelRequested?.invoke()

        assertEquals(
            listOf("local_pause", "local_resume", "local_cancel", "remote_pause", "remote_resume", "remote_cancel"),
            events
        )
    }

    @Test
    fun remoteShareScreenOpensDirectlyToSelectionWithAllTabsAndNoAddButtons() {
        composeTestRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                RemoteShareScreen(onBack = {})
            }
        }

        // Opens immediately into item selection (NOT an intermediate home or "+ Add" screen)
        composeTestRule.onNodeWithTag("local_share_browser").assertIsDisplayed()
        composeTestRule.onNodeWithTag("remote_share_receive_action_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("local_share_cat_pictures").assertExists()
        composeTestRule.onNodeWithTag("local_share_cat_videos").assertExists()
        composeTestRule.onNodeWithTag("local_share_cat_music").assertExists()
        composeTestRule.onNodeWithTag("local_share_cat_documents").assertExists()
        composeTestRule.onNodeWithTag("local_share_cat_folders").assertExists()
        composeTestRule.onNodeWithTag("local_share_cat_applications").assertExists()
        composeTestRule.onNodeWithTag("local_share_cat_all").assertExists()
        composeTestRule.onNodeWithTag("local_share_system_files_btn").assertDoesNotExist()
        composeTestRule.onNodeWithTag("local_share_system_folder_btn").assertDoesNotExist()
        composeTestRule.onNodeWithText("Pick Files").assertDoesNotExist()
        composeTestRule.onNodeWithText("Pick Folder").assertDoesNotExist()
        composeTestRule.onNodeWithText("+ Add").assertDoesNotExist()
        composeTestRule.onNodeWithTag("local_share_continue_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("local_share_continue_btn").assertIsNotEnabled()
        composeTestRule.onNodeWithText("3 Mbps", substring = true).assertDoesNotExist()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
