package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.NoteRepository
import com.example.data.model.Note
import com.example.data.model.Notebook
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("LinkUp", appName)
  }

  @Test
  fun `verify tool tabs and premium tools count`() {
    val tabs = com.example.ui.screens.ToolCategoryTab.values()
    assertEquals(2, tabs.size)
    assertEquals(com.example.ui.screens.ToolCategoryTab.NORMAL, tabs[0])
    assertEquals(com.example.ui.screens.ToolCategoryTab.PREMIUM, tabs[1])

    val premiumTools = com.example.ui.screens.premium.PremiumToolsCatalog.tools
    assertEquals(13, premiumTools.size)
    assertTrue(premiumTools.any { it.id == "block_note" || it.id == "digital_notes" })
  }

  @Test
  fun `verify note room crud operations via repository`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = AppDatabase.getDatabase(context)
    val noteDao = database.noteDao()
    val repository = NoteRepository(noteDao)

    val noteId = repository.insertNote(
      Note(
        title = "Block Note Architecture",
        content = "Testing Block Note repository CRUD",
        category = "NOTES",
        notebookName = "Engineering",
        isPinned = false
      )
    )
    assertTrue(noteId > 0)

    val note = repository.getNoteById(noteId).first()
    assertEquals("Block Note Architecture", note?.title)
    assertEquals("Testing Block Note repository CRUD", note?.content)
    assertEquals("Engineering", note?.notebookName)

    // Update Note
    repository.updateNote(note!!.copy(title = "Updated Block Note Title"))
    val updated = repository.getNoteById(noteId).first()
    assertEquals("Updated Block Note Title", updated?.title)

    // Toggle Pin
    repository.togglePin(updated!!)
    val pinned = repository.getNoteById(noteId).first()
    assertTrue(pinned?.isPinned == true)

    // Move to Notebook
    repository.moveNoteToNotebook(pinned!!, "Productivity")
    val moved = repository.getNoteById(noteId).first()
    assertEquals("Productivity", moved?.notebookName)

    // Delete
    repository.deleteNote(moved!!)
    val deleted = repository.getNoteById(noteId).first()
    assertEquals(null, deleted)
  }

  @Test
  fun `verify notebook crud operations`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = AppDatabase.getDatabase(context)
    val noteDao = database.noteDao()
    val repository = NoteRepository(noteDao)

    val nbId = repository.insertNotebook(
      Notebook(name = "Work Projects", color = 0xFF2563EB, description = "Client deliverables")
    )
    assertTrue(nbId > 0)

    val notebooks = repository.allNotebooks.first()
    assertTrue(notebooks.any { it.name == "Work Projects" })
  }

  @Test
  fun `verify vault manager pin, recovery, timeout and audit trail`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val vaultManager = com.example.data.local.VaultManager(context)

    // Test PIN setup and verification
    assertTrue(vaultManager.setPin("1234"))
    assertTrue(vaultManager.verifyPin("1234"))
    org.junit.Assert.assertFalse(vaultManager.verifyPin("9999"))

    // Test recovery passphrase
    val phrase = vaultManager.getRecoveryPassphrase()
    assertTrue(phrase.isNotBlank())
    assertTrue(vaultManager.verifyRecoveryPassphrase(phrase))
    org.junit.Assert.assertFalse(vaultManager.verifyRecoveryPassphrase("WRONG-PHRASE"))

    // Test timeout settings
    vaultManager.setAutoLockTimeoutMs(300_000L)
    assertEquals(300_000L, vaultManager.getAutoLockTimeoutMs())

    // Test audit log
    vaultManager.logAudit("Test Encryption Event", "IMPORT_COPY", "File encrypted successfully")
    val logs = vaultManager.getAuditLogs()
    assertTrue(logs.any { it.event == "Test Encryption Event" })
  }

  @Test
  fun `verify secure vault repository aes-256-gcm import and verification`() {
    runBlocking {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val database = AppDatabase.getDatabase(context)
      val dao = database.secureVaultDao()
      val vaultManager = com.example.data.local.VaultManager(context)
      val repository = com.example.data.local.SecureVaultRepository(dao)

      // Create a temporary plaintext file to import
      val testFile = java.io.File(context.cacheDir, "secret_document.pdf")
      testFile.writeText("Top Secret Content Encrypted With AES-256-GCM in LinkUp Vault")

      // Test Copy mode
      val outcome = repository.importFileToVault(
        file = testFile,
        folderName = "Important Documents",
        moveFile = false
      )

      assertTrue(outcome.success)
      assertEquals(false, outcome.isMoved)
      assertTrue(testFile.exists()) // Original should still exist in copy mode

      // Check Room query by folder
      val inFolder = repository.getItemsByFolder("Important Documents").first()
      assertTrue(inFolder.any { it.originalFileName == "secret_document.pdf" })
      val item = inFolder.first { it.originalFileName == "secret_document.pdf" }
      assertEquals("Documents", item.category)
      assertTrue(item.isEncryptedVerified)

      // Decrypt in-memory to verify integrity
      val decryptedBytes = repository.decryptFileBytes(item)
      org.junit.Assert.assertNotNull(decryptedBytes)
      assertEquals("Top Secret Content Encrypted With AES-256-GCM in LinkUp Vault", String(decryptedBytes!!))

      // Clean up
      repository.deleteSecuredItem(item)
      testFile.delete()
    }
  }

  @Test
  fun `verify 7-day default trial, offer locking and multi-device exception`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val vaultManager = com.example.data.local.VaultManager(context)

    // 1. By default on new account: 7-day free trial is running
    assertTrue(vaultManager.isTimeOfferActive())
    assertTrue(vaultManager.isPremiumActive())
    val remainingDays = vaultManager.getOfferRemainingDays()
    assertTrue(remainingDays in 6..7)

    val activeOffer = vaultManager.getActiveOfferId()

    // 2. Exception: Multi-device offer is ALWAYS available
    assertTrue(vaultManager.isPlanAvailable("PLAN_MULTI_DEVICE"))

    // 3. Current active offer is available
    assertTrue(vaultManager.isPlanAvailable(activeOffer))

    // 4. Other time offers are LOCKED while current offer is running
    val otherPlan = if (activeOffer == "PLAN_1_YEAR") "PLAN_1_MONTH" else "PLAN_1_YEAR"
    org.junit.Assert.assertFalse(vaultManager.isPlanAvailable(otherPlan))

    // 5. Expire the current offer -> ALL offers reopen!
    vaultManager.expireCurrentOfferForTesting()
    org.junit.Assert.assertFalse(vaultManager.isTimeOfferActive())
    org.junit.Assert.assertFalse(vaultManager.isPremiumActive())
    assertTrue(vaultManager.isPlanAvailable("PLAN_1_MONTH"))
    assertTrue(vaultManager.isPlanAvailable("PLAN_3_MONTHS"))
    assertTrue(vaultManager.isPlanAvailable("PLAN_6_MONTHS"))
    assertTrue(vaultManager.isPlanAvailable("PLAN_1_YEAR"))
    assertTrue(vaultManager.isPlanAvailable("PLAN_MULTI_DEVICE"))

    // 6. User selects and activates a new offer (e.g. 1 Year)
    vaultManager.activateOffer("PLAN_1_YEAR")
    assertTrue(vaultManager.isTimeOfferActive())
    assertEquals("PLAN_1_YEAR", vaultManager.getActiveOfferId())

    // 7. Other time offers are now locked again, while device offer remains open
    org.junit.Assert.assertFalse(vaultManager.isPlanAvailable("PLAN_1_MONTH"))
    org.junit.Assert.assertFalse(vaultManager.isPlanAvailable("PLAN_3_MONTHS"))
    assertTrue(vaultManager.isPlanAvailable("PLAN_1_YEAR"))
    assertTrue(vaultManager.isPlanAvailable("PLAN_MULTI_DEVICE"))

    // 8. Adding device slots works regardless
    val initialSlots = vaultManager.getDeviceSlotCount()
    vaultManager.addDeviceSlot()
    assertEquals(initialSlots + 1, vaultManager.getDeviceSlotCount())
  }
}

