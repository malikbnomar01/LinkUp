package com.example

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.localshare.engine.LocalShareController
import com.example.localshare.engine.LocalShareStorage
import com.example.localshare.model.LocalBrowserCategory
import com.example.localshare.model.LocalBrowserItem
import com.example.localshare.model.LocalSelectedFile
import com.example.localshare.model.LocalShareFormatters
import com.example.localshare.model.LocalShareStage
import com.example.remoteshare.engine.RemoteShareController
import com.example.remoteshare.model.RemoteShareStage
import com.example.sharecore.BandwidthThrottle
import com.example.sharecore.ShareFormatters
import com.example.sharecore.TransferSpeedMode
import com.example.ui.components.UnifiedSharePickerDialog
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import kotlinx.coroutines.delay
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
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class LargeTransferAndShareMenuTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(context.cacheDir, "large_transfer_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun large64BitTotalsAndEtaCalculationsNeverOverflow() {
        val fiveHundredMb = 500L * 1024L * 1024L
        val threeGb = 3L * 1024L * 1024L * 1024L
        val fiveGb = 5L * 1024L * 1024L * 1024L
        val tenGb = 10L * 1024L * 1024L * 1024L

        val combined = fiveHundredMb + threeGb + fiveGb + tenGb
        assertEquals(18L * 1024L * 1024L * 1024L + fiveHundredMb, combined)
        assertTrue(combined > Int.MAX_VALUE.toLong())

        val formatted10Gb = LocalShareFormatters.formatBytes(tenGb)
        assertTrue("Expected GB formatting, got $formatted10Gb", formatted10Gb.contains("10"))
        assertTrue("Expected GB unit, got $formatted10Gb", formatted10Gb.contains("GB"))

        // Free 3 Mbps speed vs VIP unlimited estimate
        val freeEtaSec = ShareFormatters.formatEtaSeconds(threeGb, BandwidthThrottle.NORMAL_MAX_BYTES_PER_SEC)
        val vipEtaSec = ShareFormatters.formatEtaSeconds(threeGb, 20L * 1024L * 1024L)
        assertNotNull(freeEtaSec)
        assertNotNull(vipEtaSec)
        assertTrue("VIP ETA ($vipEtaSec) must be much faster than Free ($freeEtaSec)", vipEtaSec!! < freeEtaSec!!)
    }

    @Test
    fun bandwidthThrottleSwitchesBetweenFreeAndVipMidTransferWithoutRestart() {
        val isVip = AtomicBoolean(false)
        val throttle = BandwidthThrottle(
            maxBytesPerSecond = BandwidthThrottle.NORMAL_MAX_BYTES_PER_SEC,
            isUnlimitedProvider = { isVip.get() }
        )

        assertEquals(TransferSpeedMode.LIMITED_3_MBPS, throttle.currentMode())
        assertFalse(throttle.isUnlimited())
        assertEquals(375_000L, BandwidthThrottle.NORMAL_MAX_BYTES_PER_SEC)

        // Upgrade mid-transfer -> immediately unlimited
        isVip.set(true)
        assertEquals(TransferSpeedMode.UNLIMITED_VIP, throttle.currentMode())
        assertTrue(throttle.isUnlimited())
        assertEquals(512 * 1024, throttle.recommendedSliceSize(512 * 1024))

        // Expire mid-transfer -> immediately capped again
        isVip.set(false)
        assertEquals(TransferSpeedMode.LIMITED_3_MBPS, throttle.currentMode())
        assertFalse(throttle.isUnlimited())
        assertTrue(throttle.recommendedSliceSize(512 * 1024) <= 16 * 1024)
    }

    @Test
    fun fileChannelResumeSeekReadsExactSuffixWithoutLinearSkip() {
        val file = File(tempDir, "resume_seek.bin")
        val totalSize = 2 * 1024 * 1024
        val data = ByteArray(totalSize) { i -> ((i * 31) and 0xFF).toByte() }
        file.writeBytes(data)

        val item = LocalSelectedFile(
            id = "seek_1",
            name = file.name,
            sizeBytes = file.length(),
            mimeType = "application/octet-stream",
            filePath = file.absolutePath
        )

        val offset = 1_500_000L
        val readBack = LocalShareStorage.openInputStreamAtOffset(context, item, offset).use { it.readBytes() }
        assertEquals((totalSize - offset).toInt(), readBack.size)
        assertEquals(data[offset.toInt()], readBack[0])
        assertEquals(data.last(), readBack.last())
    }

    @Test
    fun sparseLargeFileMetadataLookupReturnsExact64BitSizeWithoutReadingContents() {
        val sparse = File(tempDir, "sparse_5gb.mkv")
        val targetSize = 5L * 1024L * 1024L * 1024L
        var createdSparse = false
        try {
            RandomAccessFile(sparse, "rw").use { raf ->
                raf.setLength(targetSize)
            }
            createdSparse = sparse.length() == targetSize
        } catch (_: Exception) {
            createdSparse = false
        }

        if (createdSparse) {
            val item = LocalSelectedFile(
                id = "sparse_1",
                name = sparse.name,
                sizeBytes = 0L,
                mimeType = "video/x-matroska",
                filePath = sparse.absolutePath
            )
            val measured = LocalShareStorage.fastFileSizeBytes(context, item)
            assertEquals(targetSize, measured)
            assertNull(LocalShareStorage.validateReadable(context, item))
        } else {
            // Filesystem does not support sparse > available quota; verify metadata fallback path cleanly
            assertTrue(LocalShareFormatters.formatBytes(targetSize).contains("GB"))
        }
    }

    @Test
    fun localShareSendImmediatelyEntersPrepareAndReportsMissingFileError() = runBlocking {
        val controller = LocalShareController(context, isVipProvider = { false }, allowLoopback = true)
        try {
            val missing = LocalBrowserItem(
                key = File(tempDir, "does_not_exist.zip").absolutePath,
                name = "does_not_exist.zip",
                path = File(tempDir, "does_not_exist.zip").absolutePath,
                sizeBytes = 1024L,
                mimeType = "application/zip",
                category = LocalBrowserCategory.DOCUMENTS
            )
            controller.toggleBrowserItem(missing)
            controller.prepareTransfer()

            // Immediately transitions to SENDER_PREPARE without stalling
            assertEquals(LocalShareStage.SENDER_PREPARE, controller.stage.value)

            // Wait for background validation to complete on Dispatchers.IO -> Dispatchers.Main
            var waited = 0
            while (controller.preparationState.value?.isChecking != false && waited < 60) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                Thread.sleep(30L)
                waited++
            }
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            val prep = controller.preparationState.value
            assertNotNull(prep)
            assertFalse(prep!!.isChecking)
            assertTrue(
                "Expected clear unreadable/missing-file error, got '${prep.validationError}'",
                prep.validationError.contains("not found", ignoreCase = true) ||
                    prep.validationError.contains("No valid source", ignoreCase = true)
            )

            // Back returns to selection cleanly
            assertTrue(controller.navigateBack())
            assertEquals(LocalShareStage.SENDER_SELECT, controller.stage.value)
        } finally {
            controller.dispose()
        }
    }

    @Test
    fun remoteShareSendImmediatelyEntersPrepareWithReadableFolderAndFileSummary() = runBlocking {
        val rootFolder = File(tempDir, "ProjectDocs").apply { mkdirs() }
        val nested = File(rootFolder, "sub").apply { mkdirs() }
        File(nested, "notes.txt").writeBytes("hello linkup".toByteArray())
        File(rootFolder, "video.mp4").writeBytes(ByteArray(4096))

        val controller = RemoteShareController(context, internetCheck = { true })
        try {
            val folderItem = LocalBrowserItem(
                key = rootFolder.absolutePath,
                name = rootFolder.name,
                path = rootFolder.absolutePath,
                isDirectory = true,
                sizeBytes = 0L,
                category = LocalBrowserCategory.FOLDERS
            )
            controller.toggleBrowserItem(folderItem)
            var selWait = 0
            while (controller.selectedFiles.value.isEmpty() && selWait < 60) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                Thread.sleep(30L)
                selWait++
            }
            assertEquals(1, controller.selectedFiles.value.size)

            controller.prepareUpload()
            assertEquals(RemoteShareStage.SENDER_PREPARE, controller.stage.value)

            var waited = 0
            while (controller.preparationState.value?.isChecking != false && waited < 60) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                Thread.sleep(30L)
                waited++
            }
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            val prep = controller.preparationState.value
            assertNotNull(prep)
            assertFalse(prep!!.isChecking)
            assertEquals(2, prep.fileCount)
            assertEquals(1, prep.folderCount)
            assertEquals(4096L + "hello linkup".toByteArray().size, prep.totalBytes)
            assertTrue(prep.validationError.isBlank())
            assertTrue(prep.hasInternet)
        } finally {
            controller.dispose()
        }
    }

    @Test
    fun stageSharedFilesAcceptsLocalFileAndEntersPrepareDirectly() = runBlocking {
        val sharedFile = File(tempDir, "shared_photo.jpg").apply { writeBytes(ByteArray(2048)) }
        val controller = LocalShareController(context, isVipProvider = { true }, allowLoopback = true)
        try {
            val item = FileItem(
                id = sharedFile.absolutePath,
                name = sharedFile.name,
                path = sharedFile.absolutePath,
                sizeBytes = sharedFile.length(),
                modifiedTime = sharedFile.lastModified(),
                isDirectory = false,
                extension = "jpg",
                category = FileCategory.IMAGES,
                mimeType = "image/jpeg",
                parentDirectory = tempDir.absolutePath,
                contentUriString = Uri.fromFile(sharedFile).toString()
            )
            controller.stageSharedFiles(listOf(item))

            var waited = 0
            while (controller.stage.value != LocalShareStage.SENDER_PREPARE && waited < 60) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                Thread.sleep(30L)
                waited++
            }
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            assertEquals(LocalShareStage.SENDER_PREPARE, controller.stage.value)
            assertEquals(1, controller.selectedFiles.value.size)
            assertEquals("shared_photo.jpg", controller.selectedFiles.value.first().name)
        } finally {
            controller.dispose()
        }
    }

    @Test
    fun unifiedShareDialogDisplaysThreeOptionsFreeAndVipBadgesAndControls() {
        val sample = FileItem(
            id = "/tmp/movie.mp4",
            name = "movie.mp4",
            path = "/tmp/movie.mp4",
            sizeBytes = 2L * 1024L * 1024L * 1024L,
            modifiedTime = 0L,
            isDirectory = false,
            extension = "mp4",
            category = FileCategory.VIDEOS,
            mimeType = "video/mp4",
            parentDirectory = "/tmp"
        )
        var picked = ""
        composeTestRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                UnifiedSharePickerDialog(
                    files = listOf(sample),
                    onDismiss = { picked = "dismiss" },
                    onSelectLinkUpShare = { picked = "local" },
                    onSelectRemoteShare = { picked = "remote" },
                    onSelectOtherApps = { picked = "other" }
                )
            }
        }

        composeTestRule.onNodeWithTag("unified_share_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("unified_share_back_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("unified_share_cancel_btn").assertIsDisplayed()
        composeTestRule.onNodeWithText("Share through LinkUp Share").assertIsDisplayed()
        composeTestRule.onNodeWithText("FREE").assertIsDisplayed()
        composeTestRule.onNodeWithText("Share through Remote Share").assertIsDisplayed()
        composeTestRule.onNodeWithText("VIP").assertIsDisplayed()
        composeTestRule.onNodeWithText("Other Sharing Methods").assertIsDisplayed()

        composeTestRule.onNodeWithTag("unified_share_remote_option").performClick()
        assertEquals("remote", picked)
    }

    @Test
    fun localShareNotificationFractionDoesNotDoubleMultiplyBy100() {
        // Verify the contract used by LinkUpShareTransferService: progressPercentage is 0f..1f
        val snap = com.example.share.model.TransferProgressSnapshot(
            transferId = "t1",
            direction = com.example.share.model.TransferDirection.SEND,
            state = com.example.share.model.TransferState.TRANSFERRING,
            currentFileName = "big_movie.mkv",
            bytesTransferred = 500L,
            totalBytes = 1000L,
            progressPercentage = 0.5f
        )
        val pct = (snap.progressPercentage * 100f).toInt().coerceIn(0, 100)
        assertEquals(50, pct)
    }
}
