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
}
