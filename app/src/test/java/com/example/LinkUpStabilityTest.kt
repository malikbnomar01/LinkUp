package com.example

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.tasks.TaskReminderReceiver
import com.example.ui.viewmodel.LinkUpViewModel
import com.example.util.SafeTextLoader
import com.example.widget.BlockNoteWidgetProvider
import com.example.widget.LinkUpHomeWidgetProvider
import com.example.widget.MusicWidgetProvider
import com.example.widget.TasksWidgetProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LinkUpStabilityTest {

    @Test
    fun safeTextLoader_handlesMissingDirectoryEmptyNormalAndOversizedFiles() {
        val tempDir = createTempDir(prefix = "linkup_safe_text_test_")
        try {
            val missing = SafeTextLoader.readBoundedText(File(tempDir, "does_not_exist.txt"))
            assertEquals("", missing.text)
            assertFalse(missing.truncated)
            assertNotNull(missing.errorMessage)

            val dirResult = SafeTextLoader.readBoundedText(tempDir)
            assertEquals("", dirResult.text)
            assertNotNull(dirResult.errorMessage)

            val emptyFile = File(tempDir, "empty.txt").apply { writeText("") }
            val emptyResult = SafeTextLoader.readBoundedText(emptyFile)
            assertEquals("", emptyResult.text)
            assertFalse(emptyResult.truncated)
            assertNull(emptyResult.errorMessage)

            val normalFile = File(tempDir, "note.txt").apply { writeText("Hello LinkUp") }
            val normalResult = SafeTextLoader.readBoundedText(normalFile, maxChars = 64)
            assertEquals("Hello LinkUp", normalResult.text)
            assertFalse(normalResult.truncated)
            assertNull(normalResult.errorMessage)

            val bigFile = File(tempDir, "big.txt").apply { writeText("A".repeat(120)) }
            val bigResult = SafeTextLoader.readBoundedText(bigFile, maxChars = 50)
            assertEquals(50, bigResult.text.length)
            assertTrue(bigResult.truncated)
            assertNull(bigResult.errorMessage)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun safeTextLoader_decodeSampledBitmapFromEmptyOrCorruptBytesReturnsNull() {
        assertNull(SafeTextLoader.decodeSampledBitmapFromBytes(ByteArray(0)))
        assertNull(SafeTextLoader.decodeSampledBitmapFromBytes(byteArrayOf(1, 2, 3, 4, 5)))
    }

    @Test
    fun appDatabase_initializesWithoutCrashing() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.getDatabase(app)
        assertNotNull(db)
        assertNotNull(db.indexedFileDao())
        assertNotNull(db.taskDao())
    }

    @Test
    fun widgetAndReminderReceivers_surviveEmptyAndMalformedIntents() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val emptyIntent = Intent()
        val unknownActionIntent = Intent("com.example.UNKNOWN_TEST_ACTION")

        TasksWidgetProvider().onReceive(app, emptyIntent)
        TasksWidgetProvider().onReceive(app, unknownActionIntent)

        BlockNoteWidgetProvider().onReceive(app, emptyIntent)
        BlockNoteWidgetProvider().onReceive(app, unknownActionIntent)

        MusicWidgetProvider().onReceive(app, emptyIntent)
        MusicWidgetProvider().onReceive(app, unknownActionIntent)

        LinkUpHomeWidgetProvider().onReceive(app, emptyIntent)
        LinkUpHomeWidgetProvider().onReceive(app, unknownActionIntent)

        TaskReminderReceiver().onReceive(app, emptyIntent)
        TaskReminderReceiver().onReceive(
            app,
            Intent("com.example.tasks.ACTION_TASK_REMINDER_TRIGGER")
                .putExtra("extra_task_id", -999L)
        )
    }

    @Test
    fun viewModel_navigationGuardsStackingAndDirectoryErrorHandling() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = LinkUpViewModel(app)

        // Blank route is ignored
        vm.openSecondaryRoute("   ")
        assertNull(vm.activeToolId.value)

        // Open route and ensure rapid duplicate open does not duplicate stack
        vm.openSecondaryRoute("file_converter")
        vm.openSecondaryRoute("file_converter")
        assertEquals("file_converter", vm.activeToolId.value)

        // Stack another route and pop back cleanly
        vm.openSecondaryRoute("settings")
        assertEquals("settings", vm.activeToolId.value)
        assertTrue(vm.popSecondaryRoute())
        assertEquals("file_converter", vm.activeToolId.value)

        // Tab switch clears secondary stack
        vm.selectTab(0)
        assertNull(vm.activeToolId.value)
        assertFalse(vm.popSecondaryRoute())

        // All Documents entry-point aliases canonicalize to the single quick_documents destination
        vm.openSecondaryRoute("documents_reader")
        assertEquals("quick_documents", vm.activeToolId.value)
        vm.openSecondaryRoute("quick_documents")
        assertEquals("quick_documents", vm.activeToolId.value)
        assertTrue(vm.popSecondaryRoute())
        assertNull(vm.activeToolId.value)
        vm.openSecondaryRoute("pdf_reader")
        assertEquals("quick_documents", vm.activeToolId.value)
        assertTrue(vm.popSecondaryRoute())
        assertNull(vm.activeToolId.value)
        vm.openSecondaryRoute("documents")
        assertEquals("quick_documents", vm.activeToolId.value)
        assertTrue(vm.popSecondaryRoute())
        assertNull(vm.activeToolId.value)

        // Nonexistent directory should not throw
        vm.loadDirectory("/definitely/missing/linkup_path_xyz")
    }
}
