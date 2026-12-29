package com.example

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.localshare.engine.LocalShareController
import com.example.localshare.engine.LocalShareFileBrowser
import com.example.localshare.model.LocalBrowserCategory
import com.example.localshare.model.LocalBrowserItem
import com.example.localshare.model.LocalShareStage
import com.example.localshare.model.LocalStorageVolume
import com.example.remoteshare.engine.RemoteShareController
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ShareFileDiscoveryTest {

    private lateinit var context: Context
    private lateinit var rootDir: File
    private lateinit var volume: LocalStorageVolume

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        rootDir = File(context.cacheDir, "discovery_test_${System.nanoTime()}").apply { mkdirs() }
        volume = LocalStorageVolume(
            id = rootDir.absolutePath,
            label = "Internal Storage",
            rootPath = rootDir.absolutePath,
            isRemovable = false
        )
    }

    @After
    fun tearDown() {
        rootDir.deleteRecursively()
    }

    @Test
    fun documentsDiscoveryFindsAllFormatsWithMetadataAndNestedLinkupDirs() = runBlocking {
        val docsDir = File(rootDir, "Documents").apply { mkdirs() }
        val linkupDir = File(rootDir, "Linkup/Work").apply { mkdirs() }
        val nestedDir = File(rootDir, "Projects/2026").apply { mkdirs() }

        val expectedNames = listOf(
            "report.pdf" to docsDir,
            "letter.doc" to docsDir,
            "contract.docx" to docsDir,
            "budget.xls" to docsDir,
            "sheet.xlsx" to linkupDir,
            "slides.ppt" to linkupDir,
            "deck.pptx" to linkupDir,
            "notes.txt" to nestedDir,
            "memo.rtf" to nestedDir
        )
        for ((name, dir) in expectedNames) {
            File(dir, name).writeText("content of $name")
        }
        // Non-document should not appear in DOCUMENTS
        File(docsDir, "photo.jpg").writeBytes(byteArrayOf(1, 2, 3))

        val partials = mutableListOf<Int>()
        val items = LocalShareFileBrowser.loadCategory(
            context = context,
            category = LocalBrowserCategory.DOCUMENTS,
            volumes = listOf(volume),
            onPartialResults = { partials.add(it.size) }
        )

        val names = items.map { it.name }.toSet()
        for ((name, _) in expectedNames) {
            assertTrue("Expected document $name to be discovered, got $names", name in names)
        }
        assertFalse("photo.jpg must not appear in DOCUMENTS", "photo.jpg" in names)

        val pdfItem = items.first { it.name == "report.pdf" }
        assertTrue("Subtitle should include PDF extension", pdfItem.subtitle.contains("PDF"))
        assertTrue("Subtitle should include formatted modified date", pdfItem.subtitle.contains("•"))
        assertTrue("Document size must be positive", pdfItem.sizeBytes > 0L)
        assertTrue("Document should be selectable", pdfItem.isSelectable)
    }

    @Test
    fun applicationsDiscoveryExposesAccessibleAndRestrictedApksTransparently() = runBlocking {
        val accessibleApk = File(rootDir, "accessible_app.apk").apply { writeBytes(ByteArray(2048) { 7 }) }
        val missingApkPath = File(rootDir, "restricted_system.apk").absolutePath // does not exist

        val shadowPm = shadowOf(context.packageManager)
        val accessiblePkg = PackageInfo().apply {
            packageName = "com.test.accessible"
            versionName = "2.1"
            applicationInfo = ApplicationInfo().apply {
                packageName = "com.test.accessible"
                name = "Accessible App"
                sourceDir = accessibleApk.absolutePath
                publicSourceDir = accessibleApk.absolutePath
            }
        }
        val restrictedPkg = PackageInfo().apply {
            packageName = "com.test.restricted"
            versionName = "1.0"
            applicationInfo = ApplicationInfo().apply {
                packageName = "com.test.restricted"
                name = "Restricted App"
                sourceDir = missingApkPath
                publicSourceDir = missingApkPath
            }
        }
        shadowPm.installPackage(accessiblePkg)
        shadowPm.installPackage(restrictedPkg)

        var emittedPartialCount = 0
        val apps = LocalShareFileBrowser.loadCategory(
            context = context,
            category = LocalBrowserCategory.APPLICATIONS,
            volumes = listOf(volume),
            forceReload = true,
            onPartialResults = { emittedPartialCount = maxOf(emittedPartialCount, it.size) }
        )

        val foundAccessible = apps.firstOrNull { it.packageName == "com.test.accessible" }
        val foundRestricted = apps.firstOrNull { it.packageName == "com.test.restricted" }
        assertNotNull("Accessible app must appear", foundAccessible)
        assertNotNull("Restricted app must still appear with explanation", foundRestricted)
        assertTrue("Accessible APK must be selectable", foundAccessible!!.isSelectable)
        assertEquals(2048L, foundAccessible.sizeBytes)
        assertFalse("Restricted APK must NOT be selectable", foundRestricted!!.isSelectable)
        assertTrue(
            "Restricted APK must explain why it cannot be shared",
            foundRestricted.unavailableReason.isNotBlank()
        )
        assertTrue("Progressive partial callback should emit installed apps before scanning storage", emittedPartialCount >= 2)
    }

    @Test
    fun restrictedAppSelectionIsRejectedWithClearNoticeInBothControllers() {
        val restrictedItem = LocalBrowserItem(
            key = "app:com.vendor.locked",
            name = "Locked App",
            path = "",
            uri = null,
            sizeBytes = 0L,
            mimeType = "application/vnd.android.package-archive",
            category = LocalBrowserCategory.APPLICATIONS,
            subtitle = "v1.0 • APK restricted",
            packageName = "com.vendor.locked",
            isSelectable = false,
            unavailableReason = "APK file is not accessible on this device and cannot be shared directly."
        )

        val localController = LocalShareController(context)
        localController.toggleBrowserItem(restrictedItem)
        assertTrue("Restricted item must not be selected in LinkUp Share", localController.selectedFiles.value.isEmpty())
        assertEquals(restrictedItem.unavailableReason, localController.browserNotice.value)
        localController.dispose()

        val remoteController = RemoteShareController(context)
        remoteController.toggleBrowserItem(restrictedItem)
        assertTrue("Restricted item must not be selected in Remote Share", remoteController.selectedFiles.value.isEmpty())
        assertEquals(restrictedItem.unavailableReason, remoteController.browserNotice.value)
        remoteController.dispose()
    }

    @Test
    fun documentFallbackWalkHandlesSymlinkCyclesWithoutHanging() = runBlocking {
        val docsDir = File(rootDir, "Documents").apply { mkdirs() }
        File(docsDir, "guide.pdf").writeText("hello")
        val loopLink = File(docsDir, "loop_to_root")
        runCatching { Files.createSymbolicLink(loopLink.toPath(), rootDir.toPath()) }

        val startedMs = System.currentTimeMillis()
        val items = LocalShareFileBrowser.loadCategory(
            context = context,
            category = LocalBrowserCategory.DOCUMENTS,
            volumes = listOf(volume)
        )
        val elapsedMs = System.currentTimeMillis() - startedMs
        assertTrue("Should complete quickly without looping (took ${elapsedMs}ms)", elapsedMs < 8_000L)
        assertTrue("Should find guide.pdf despite cycle", items.any { it.name == "guide.pdf" })
    }

    @Test
    fun applicationsCategoryDoesNotRequireStoragePermission() {
        assertFalse(
            "Applications use PackageManager and must not require storage permissions",
            LocalShareFileBrowser.isMissingPermissionForCategory(context, LocalBrowserCategory.APPLICATIONS)
        )
    }

    @Test
    fun folderBrowsingAndDocumentSelectionPrepareTransferCleanly() = runBlocking {
        val docsDir = File(rootDir, "Documents").apply { mkdirs() }
        val samplePdf = File(docsDir, "manual.pdf").apply { writeBytes(ByteArray(4096) { 1 }) }

        val folderItems = LocalShareFileBrowser.loadCategory(
            context = context,
            category = LocalBrowserCategory.FOLDERS,
            volumes = listOf(volume),
            currentFolderPath = rootDir.absolutePath
        )
        assertTrue("Folder listing should contain Documents folder", folderItems.any { it.isDirectory && it.name == "Documents" })

        val docItem = LocalBrowserItem(
            key = samplePdf.absolutePath,
            name = samplePdf.name,
            path = samplePdf.absolutePath,
            uri = Uri.fromFile(samplePdf),
            sizeBytes = samplePdf.length(),
            modifiedTimeMs = samplePdf.lastModified(),
            mimeType = "application/pdf",
            category = LocalBrowserCategory.DOCUMENTS,
            subtitle = LocalShareFileBrowser.formatFileSubtitle(samplePdf.name, samplePdf.lastModified(), "Document")
        )
        val controller = LocalShareController(context)
        controller.openSendPicker()
        controller.toggleBrowserItem(docItem)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, controller.selectedFiles.value.size)

        controller.prepareTransfer()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(LocalShareStage.SENDER_PREPARE, controller.stage.value)
        controller.dispose()
    }
}
