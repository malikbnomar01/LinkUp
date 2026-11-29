package com.example.share

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.TransferRecordDao
import com.example.data.local.TransferRecordEntity
import com.example.share.engine.FileIntegrityVerifier
import com.example.share.engine.SafeStorageHelper
import com.example.share.model.FileManifest
import com.example.share.model.FileManifestItem
import com.example.share.model.TransferDirection
import com.example.share.model.TransferMode
import com.example.share.model.TransferProgressSnapshot
import com.example.share.model.TransferState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LinkUpShareTest {

    private lateinit var database: AppDatabase
    private lateinit var transferDao: TransferRecordDao
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        transferDao = database.transferRecordDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `test SHA-256 calculation and verification`() {
        val testContent = "Hello LinkUp Share Peer Transport!"
        val stream = ByteArrayInputStream(testContent.toByteArray(StandardCharsets.UTF_8))
        val sha256 = FileIntegrityVerifier.calculateSha256(stream)

        assertNotNull(sha256)
        assertEquals(64, sha256.length) // 64 hex characters

        // Test with temporary file
        val tempFile = File.createTempFile("linkup_test_", ".txt")
        tempFile.writeText(testContent)

        assertTrue(FileIntegrityVerifier.verifyChecksum(tempFile, sha256))
        assertFalse(FileIntegrityVerifier.verifyChecksum(tempFile, "bad_checksum_12345"))

        tempFile.delete()
    }

    @Test
    fun `test filename sanitization and directory traversal prevention`() {
        val unsafeName1 = "../../../etc/passwd"
        val clean1 = SafeStorageHelper.sanitizeFileName(unsafeName1)
        assertFalse(clean1.contains(".."))
        assertFalse(clean1.contains("/"))
        assertEquals("passwd", clean1)

        val unsafeName2 = "my:file*name?with<bad>chars|.pdf"
        val clean2 = SafeStorageHelper.sanitizeFileName(unsafeName2)
        assertFalse(clean2.contains(":"))
        assertFalse(clean2.contains("*"))
        assertFalse(clean2.contains("?"))
        assertFalse(clean2.contains("<"))
        assertFalse(clean2.contains(">"))
        assertFalse(clean2.contains("|"))
        assertTrue(clean2.endsWith(".pdf"))
    }

    @Test
    fun `test collision-free destination file creation`() {
        val tempDir = File.createTempFile("linkup_dir_", "").apply {
            delete()
            mkdir()
        }

        val baseFile = SafeStorageHelper.createSafeDestinationFile(tempDir, "document.pdf")
        assertEquals("document.pdf", baseFile.name)
        baseFile.createNewFile()

        val secondFile = SafeStorageHelper.createSafeDestinationFile(tempDir, "document.pdf")
        assertEquals("document (1).pdf", secondFile.name)
        secondFile.createNewFile()

        val thirdFile = SafeStorageHelper.createSafeDestinationFile(tempDir, "document.pdf")
        assertEquals("document (2).pdf", thirdFile.name)

        tempDir.deleteRecursively()
    }

    @Test
    fun `test file manifest item and formatted size calculations`() {
        val item1 = FileManifestItem(
            fileId = "1",
            fileName = "movie.mp4",
            declaredSizeBytes = 1024L * 1024L * 500L, // 500 MB
            mimeType = "video/mp4"
        )
        assertEquals("500.0 MB", item1.formattedSize)

        val item2 = FileManifestItem(
            fileId = "2",
            fileName = "archive.zip",
            declaredSizeBytes = 1024L * 1024L * 1024L * 2L, // 2 GB
            mimeType = "application/zip"
        )
        assertEquals("2.00 GB", item2.formattedSize)

        val manifest = FileManifest(
            transferId = "tr_001",
            senderDeviceName = "Sender Phone",
            senderDeviceId = "192.168.1.10",
            mode = TransferMode.NEARBY_WIFI,
            items = listOf(item1, item2)
        )
        assertEquals(2, manifest.items.size)
        assertEquals(item1.declaredSizeBytes + item2.declaredSizeBytes, manifest.totalBytes)
        assertEquals("2.49 GB", manifest.formattedTotalSize)
    }

    @Test
    fun `test transfer progress snapshot formatting and eta`() {
        val progress = TransferProgressSnapshot(
            transferId = "tr_progress",
            currentFileName = "large_dataset.zip",
            currentFileIndex = 1,
            totalFiles = 3,
            bytesTransferred = 50 * 1024 * 1024L,
            totalBytes = 100 * 1024 * 1024L,
            progressPercentage = 0.5f,
            transferSpeedBytesPerSec = 10 * 1024 * 1024L, // 10 MB/s
            estimatedRemainingTimeSeconds = 5,
            state = TransferState.TRANSFERRING
        )

        assertEquals("10.00 MB/s", progress.formattedSpeed)
        assertEquals("5s remaining", progress.formattedRemainingTime)
        assertEquals(TransferState.TRANSFERRING, progress.state)
    }

    @Test
    fun `test Room transfer history persistence, filtering and deletion`() = runBlocking {
        val record1 = TransferRecordEntity(
            transferId = "tr_1",
            direction = TransferDirection.SEND.name,
            mode = TransferMode.NEARBY_WIFI.name,
            peerName = "Galaxy S24",
            peerAddress = "192.168.1.15",
            fileCount = 2,
            totalBytes = 2048000L,
            bytesTransferred = 2048000L,
            fileNamesSummary = "photo.jpg, video.mp4",
            state = TransferState.COMPLETED.name,
            verifiedChecksum = true,
            timestamp = System.currentTimeMillis() - 1000
        )

        val record2 = TransferRecordEntity(
            transferId = "tr_2",
            direction = TransferDirection.RECEIVE.name,
            mode = TransferMode.REMOTE_SECURE.name,
            peerName = "office@work.com",
            peerAddress = "https://linkup.app/share/inv_123",
            fileCount = 1,
            totalBytes = 102400L,
            bytesTransferred = 102400L,
            fileNamesSummary = "report.pdf",
            state = TransferState.COMPLETED.name,
            verifiedChecksum = true,
            timestamp = System.currentTimeMillis()
        )

        transferDao.insertTransfer(record1)
        transferDao.insertTransfer(record2)

        val all = transferDao.getAllTransfers().first()
        assertEquals(2, all.size)

        val sent = transferDao.getTransfersByDirection("SEND").first()
        assertEquals(1, sent.size)
        assertEquals("Galaxy S24", sent[0].peerName)

        val remote = transferDao.getTransfersByMode(TransferMode.REMOTE_SECURE.name).first()
        assertEquals(1, remote.size)
        assertEquals("office@work.com", remote[0].peerName)

        // Clear history test
        transferDao.clearAllHistory()
        val emptyList = transferDao.getAllTransfers().first()
        assertTrue(emptyList.isEmpty())
    }

    @Test
    fun `test share manager settings and navigation destinations`() {
        val manager = LinkUpShareManager(context)
        assertEquals(ShareScreenDestination.SHARE_HOME, manager.currentScreen.value)

        // Navigation
        manager.navigateTo(ShareScreenDestination.SHARE_SETTINGS)
        assertEquals(ShareScreenDestination.SHARE_SETTINGS, manager.currentScreen.value)

        manager.navigateTo(ShareScreenDestination.TRANSFER_HISTORY)
        assertEquals(ShareScreenDestination.TRANSFER_HISTORY, manager.currentScreen.value)

        val popped1 = manager.navigateBack()
        assertTrue(popped1)
        assertEquals(ShareScreenDestination.SHARE_SETTINGS, manager.currentScreen.value)

        val popped2 = manager.navigateBack()
        assertTrue(popped2)
        assertEquals(ShareScreenDestination.SHARE_HOME, manager.currentScreen.value)

        // Settings updates
        manager.updateCustomDeviceName("Pixel 9 Pro")
        assertEquals("Pixel 9 Pro", manager.customDeviceName.value)

        manager.toggleAutoAcceptTrusted(true)
        assertTrue(manager.autoAcceptTrusted.value)

        manager.toggleWifiOnlyRemote(false)
        assertFalse(manager.wifiOnlyRemote.value)
    }

    @Test
    fun `test QR pairing payload build parse and bitmap round-trip`() {
        val uri = QrPairingHelper.buildPairingUri(
            ipAddress = "192.168.1.88",
            port = 9123,
            deviceName = "Pixel Studio",
            sessionPin = "654321"
        )
        val parsedUri = QrPairingHelper.parsePairingPayload(uri)
        assertNotNull(parsedUri)
        assertEquals("192.168.1.88", parsedUri!!.ipAddress)
        assertEquals(9123, parsedUri.port)
        assertEquals("Pixel Studio", parsedUri.deviceName)
        assertEquals("654321", parsedUri.sessionPin)

        val qrBitmap = com.example.util.ShareHelper.generateQrCodeBitmap(uri, 320)
        assertNotNull(qrBitmap)
        val decoded = QrPairingHelper.decodeQrFromBitmap(qrBitmap!!)
        assertEquals(uri, decoded)

        val parsedJson = QrPairingHelper.parsePairingPayload(
            """{"ip":"10.0.0.5","port":8989,"name":"Tablet","pin":"112233"}"""
        )
        assertNotNull(parsedJson)
        assertEquals("10.0.0.5", parsedJson!!.ipAddress)
        assertEquals("Tablet", parsedJson.deviceName)
    }

    @Test
    fun `test loopback P2P transfer organizes files into Linkup subfolders and handles conflicts`(): Unit = runBlocking {
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        )
        val repo = com.example.data.local.TransferHistoryRepository(transferDao)
        val receiver = com.example.share.engine.NearbyTransferEngine(context, repo, scope)
        val sender = com.example.share.engine.NearbyTransferEngine(context, repo, scope)

        val sourceDir = File(context.cacheDir, "loopback_src_${System.currentTimeMillis()}").apply { mkdirs() }
        val docFile = File(sourceDir, "notes_${System.currentTimeMillis()}.txt").apply {
            writeText("Linkup loopback document content")
        }
        val imgFile = File(sourceDir, "snapshot_${System.currentTimeMillis()}.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4))
        }

        try {
            receiver.startAdvertising(preferredPort = 0)
            var waitAttempts = 0
            while ((!receiver.isAdvertising.value || receiver.boundPort.value <= 0) && waitAttempts < 40) {
                kotlinx.coroutines.delay(50)
                waitAttempts++
            }
            val listenPort = receiver.boundPort.value
            assertTrue("Receiver should bind a valid port, got $listenPort", listenPort > 0)

            val peer = com.example.share.model.DiscoveredPeer(
                deviceId = "127.0.0.1:$listenPort",
                deviceName = receiver.deviceName,
                ipAddress = "127.0.0.1",
                port = listenPort,
                transportType = TransferMode.NEARBY_WIFI,
                pinRequired = false,
                sessionPin = receiver.sessionPin.value
            )

            val manifestItems = listOf(
                FileManifestItem(
                    fileId = "doc_1",
                    fileName = docFile.name,
                    declaredSizeBytes = docFile.length(),
                    mimeType = "text/plain",
                    localFilePath = docFile.absolutePath
                ),
                FileManifestItem(
                    fileId = "img_1",
                    fileName = imgFile.name,
                    declaredSizeBytes = imgFile.length(),
                    mimeType = "image/jpeg",
                    localFilePath = imgFile.absolutePath
                )
            )

            sender.sendFilesToPeer(peer, manifestItems)

            var acceptAttempts = 0
            while (receiver.pendingIncomingManifest.value == null && acceptAttempts < 60) {
                kotlinx.coroutines.delay(50)
                acceptAttempts++
            }
            assertNotNull("Receiver should prompt incoming manifest", receiver.pendingIncomingManifest.value)
            receiver.acceptIncomingTransfer()

            var doneAttempts = 0
            while (
                receiver.transferState.value !in listOf(
                    TransferState.COMPLETED,
                    TransferState.FAILED,
                    TransferState.CANCELLED,
                    TransferState.REJECTED
                ) && doneAttempts < 100
            ) {
                kotlinx.coroutines.delay(50)
                doneAttempts++
            }
            assertEquals(TransferState.COMPLETED, receiver.transferState.value)

            val docsDest = File(
                com.example.data.local.LinkupStorageManager.getSubfolder(
                    context,
                    com.example.data.local.LinkupFolderCategory.DOCUMENTS
                ),
                docFile.name
            )
            val imgsDest = File(
                com.example.data.local.LinkupStorageManager.getSubfolder(
                    context,
                    com.example.data.local.LinkupFolderCategory.IMAGES
                ),
                imgFile.name
            )
            assertTrue("Document should be organized into Linkup/Documents", docsDest.exists())
            assertTrue("Image should be organized into Linkup/Images", imgsDest.exists())
            assertEquals("Linkup loopback document content", docsDest.readText())

            // Now send duplicate document and resolve interactively via RENAME
            receiver.resetState()
            sender.resetState()
            docFile.writeText("Second version")
            sender.sendFilesToPeer(
                peer,
                listOf(
                    FileManifestItem(
                        fileId = "doc_2",
                        fileName = docFile.name,
                        declaredSizeBytes = docFile.length(),
                        mimeType = "text/plain",
                        localFilePath = docFile.absolutePath
                    )
                )
            )

            var accept2 = 0
            while (receiver.pendingIncomingManifest.value == null && accept2 < 60) {
                kotlinx.coroutines.delay(50)
                accept2++
            }
            receiver.acceptIncomingTransfer()

            var conflictWait = 0
            while (receiver.pendingFileConflict.value == null && conflictWait < 60) {
                kotlinx.coroutines.delay(50)
                conflictWait++
            }
            assertNotNull("Receiver should trigger duplicate conflict prompt", receiver.pendingFileConflict.value)
            receiver.resolveFileConflict(com.example.data.local.FileConflictAction.RENAME)

            var done2 = 0
            while (receiver.transferState.value != TransferState.COMPLETED && done2 < 80) {
                kotlinx.coroutines.delay(50)
                done2++
            }
            assertEquals(TransferState.COMPLETED, receiver.transferState.value)

            val renamedCopy = File(
                docsDest.parentFile,
                "${docFile.nameWithoutExtension} (1).${docFile.extension}"
            )
            assertTrue("Renamed copy should exist alongside original", renamedCopy.exists())
            assertEquals("Linkup loopback document content", docsDest.readText())
            assertEquals("Second version", renamedCopy.readText())

            docsDest.delete()
            imgsDest.delete()
            renamedCopy.delete()
        } finally {
            receiver.stopAdvertising()
            sender.cancelTransfer()
            sourceDir.deleteRecursively()
        }
    }
}
