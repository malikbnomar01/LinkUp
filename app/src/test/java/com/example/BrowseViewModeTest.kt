package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.crypted.crypto.CryptedCryptoEngine
import com.example.crypted.data.CryptedRepository
import com.example.crypted.ui.CryptedScreen
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import kotlinx.coroutines.runBlocking
import com.example.ui.components.BrowseViewMode
import com.example.ui.components.BrowseViewModePage
import com.example.ui.components.BrowseViewModeStore
import com.example.ui.components.ViewModeSwitchButton
import com.example.ui.components.rememberBrowseViewMode
import com.example.ui.screens.quickaccess.DocumentsScreen
import com.example.ui.screens.quickaccess.DownloadsScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class BrowseViewModeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var store: BrowseViewModeStore

    @Before
    fun setup() {
        BrowseViewModeStore.resetForTesting()
        context = ApplicationProvider.getApplicationContext<Application>()
        store = BrowseViewModeStore.getInstance(context)
        store.clearAllForTesting()
    }

    @After
    fun tearDown() {
        BrowseViewModeStore.resetForTesting()
    }

    @Test
    fun defaultModes_allPagesDefaultToList() {
        val allPages = listOf(
            BrowseViewModePage.IMAGES,
            BrowseViewModePage.LOCAL_STORAGE,
            BrowseViewModePage.SD_CARD,
            BrowseViewModePage.GOOGLE_DRIVE,
            BrowseViewModePage.CLOUD_STORAGE,
            BrowseViewModePage.VIDEOS,
            BrowseViewModePage.MUSIC,
            BrowseViewModePage.DOCUMENTS,
            BrowseViewModePage.DOWNLOADS,
            BrowseViewModePage.FAVORITES,
            BrowseViewModePage.RECENT_FILES,
            BrowseViewModePage.HIDDEN_ITEMS,
            BrowseViewModePage.CRYPTED,
            BrowseViewModePage.LINKUP_SHARE,
            BrowseViewModePage.REMOTE_SHARE,
            BrowseViewModePage.APPLICATIONS,
            BrowseViewModePage.TRASH
        )
        allPages.forEach { page ->
            assertEquals("Expected LIST default for $page", BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(page))
            assertEquals("Expected LIST initial shared mode for $page", BrowseViewMode.LIST, store.getMode(page))
        }
    }

    @Test
    fun sharedPersistence_syncsAcrossAllPagesAndSurvivesRestart() {
        store.setMode(BrowseViewModePage.DOCUMENTS, BrowseViewMode.ICON)

        // Every browsing page reflects the single shared selection immediately
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.DOCUMENTS))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.DOWNLOADS))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.IMAGES))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.VIDEOS))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.MUSIC))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.FAVORITES))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.RECENT_FILES))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.HIDDEN_ITEMS))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.LOCAL_STORAGE))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.SD_CARD))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.CLOUD_STORAGE))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.CRYPTED))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.LINKUP_SHARE))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.REMOTE_SHARE))

        val prefs = context.getSharedPreferences(BrowseViewModeStore.PREFS_NAME, Context.MODE_PRIVATE)
        assertEquals("ICON", prefs.getString(BrowseViewModeStore.KEY_SHARED_VIEW_MODE, null))

        // Simulate app restart (drop in-memory singleton without clearing SharedPreferences)
        BrowseViewModeStore.resetInstanceOnlyForTesting()
        val reloaded = BrowseViewModeStore.getInstance(context)
        assertEquals(BrowseViewMode.ICON, reloaded.getSharedMode())
        assertEquals(BrowseViewMode.ICON, reloaded.getMode(BrowseViewModePage.LOCAL_STORAGE))

        // Toggling from another page switches all pages back to LIST and persists
        assertEquals(BrowseViewMode.LIST, reloaded.toggleSharedMode())
        assertEquals(BrowseViewMode.LIST, reloaded.getMode(BrowseViewModePage.DOCUMENTS))
        assertEquals("LIST", prefs.getString(BrowseViewModeStore.KEY_SHARED_VIEW_MODE, null))
    }

    @Test
    fun viewModeSwitchButton_togglesDirectlyOnSingleClickWithoutMenu() {
        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                val (mode, setMode) = rememberBrowseViewMode(BrowseViewModePage.DOCUMENTS)
                ViewModeSwitchButton(
                    currentMode = mode,
                    onSelectMode = setMode,
                    testTag = "test_view_mode_btn"
                )
            }
        }

        // First click toggles LIST -> ICON immediately with no menu/dialog/options
        composeRule.onNodeWithTag("test_view_mode_btn").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("test_view_mode_btn_menu").assertDoesNotExist()
        composeRule.onNodeWithTag("view_mode_option_list").assertDoesNotExist()
        composeRule.onNodeWithTag("view_mode_option_icon").assertDoesNotExist()
        composeRule.onNodeWithText("List View").assertDoesNotExist()
        composeRule.onNodeWithText("Icon View").assertDoesNotExist()
        assertEquals(BrowseViewMode.ICON, store.getSharedMode())
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.DOWNLOADS))

        // Second click toggles ICON -> LIST immediately
        composeRule.onNodeWithTag("test_view_mode_btn").performClick()
        assertEquals(BrowseViewMode.LIST, store.getSharedMode())
        assertEquals(BrowseViewMode.LIST, store.getMode(BrowseViewModePage.DOWNLOADS))
    }

    @Test
    fun documentsScreen_singleClickTogglesAndUpdatesSharedMode() {
        val sampleDocs = listOf(
            FileItem(
                id = "doc_1",
                name = "Report.pdf",
                path = "/storage/emulated/0/Documents/Report.pdf",
                sizeBytes = 2048L,
                modifiedTime = 1_700_000_000_000L,
                isDirectory = false,
                extension = "pdf",
                mimeType = "application/pdf",
                category = FileCategory.DOCUMENTS
            ),
            FileItem(
                id = "doc_2",
                name = "Notes.txt",
                path = "/storage/emulated/0/Documents/Notes.txt",
                sizeBytes = 512L,
                modifiedTime = 1_700_000_100_000L,
                isDirectory = false,
                extension = "txt",
                mimeType = "text/plain",
                category = FileCategory.DOCUMENTS
            )
        )

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                DocumentsScreen(
                    allDocuments = sampleDocs,
                    hasStoragePermission = true,
                    confirmBeforeDelete = true,
                    onRequestStoragePermission = {},
                    onOpenDocument = {},
                    onShareDocument = {},
                    onRenameDocument = { _, _ -> },
                    onMoveDocument = { _, _ -> },
                    onCopyDocument = { _, _ -> },
                    onDeleteDocument = {},
                    getQuickFolders = { emptyList<File>() },
                    listSubdirectories = { emptyList() },
                    onCreateFolder = { _, _ -> null },
                    onBack = {}
                )
            }
        }

        // Starts in List View
        composeRule.onNodeWithTag("documents_list").assertIsDisplayed()

        // Single click switches Documents straight to Icon View and updates shared state
        composeRule.onNodeWithTag("documents_view_mode_button").performClick()
        composeRule.onNodeWithTag("documents_grid").assertIsDisplayed()
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.DOCUMENTS))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.DOWNLOADS))

        // Second single click switches straight back to List View
        composeRule.onNodeWithTag("documents_view_mode_button").performClick()
        composeRule.onNodeWithTag("documents_list").assertIsDisplayed()
        assertEquals(BrowseViewMode.LIST, store.getSharedMode())
    }

    @Test
    fun downloadsScreen_inheritsSharedModeAndTogglesOnSingleClick() {
        store.setMode(BrowseViewModePage.DOCUMENTS, BrowseViewMode.ICON)

        val sampleDownloads = listOf(
            FileItem(
                id = "dl_1",
                name = "Archive.zip",
                path = "/storage/emulated/0/Download/Archive.zip",
                sizeBytes = 10_240L,
                modifiedTime = 1_700_000_000_000L,
                isDirectory = false,
                extension = "zip",
                mimeType = "application/zip",
                category = FileCategory.ARCHIVES
            )
        )

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                DownloadsScreen(
                    items = sampleDownloads,
                    rootPath = "/storage/emulated/0/Download",
                    currentPath = "/storage/emulated/0/Download",
                    hasStoragePermission = true,
                    confirmBeforeDelete = true,
                    onRequestStoragePermission = {},
                    onRefresh = {},
                    onNavigateToFolder = {},
                    onNavigateUp = {},
                    onOpenItem = {},
                    onShareItem = {},
                    onRenameItem = { _, _ -> },
                    onMoveItem = { _, _ -> },
                    onCopyItem = { _, _ -> },
                    onDeleteItem = {},
                    onToggleFavorite = {},
                    getQuickFolders = { emptyList() },
                    listSubdirectories = { emptyList() },
                    onCreateFolder = { _, _ -> null },
                    onBack = {}
                )
            }
        }

        // Downloads opens in Icon View because Documents switched the shared mode to ICON
        composeRule.onNodeWithTag("downloads_items_grid").assertIsDisplayed()

        // Single click switches Downloads and all other pages back to List View
        composeRule.onNodeWithTag("downloads_view_mode_button").performClick()
        composeRule.onNodeWithTag("downloads_items_list").assertIsDisplayed()
        assertEquals(BrowseViewMode.LIST, store.getMode(BrowseViewModePage.DOWNLOADS))
        assertEquals(BrowseViewMode.LIST, store.getMode(BrowseViewModePage.DOCUMENTS))
    }

    @Test
    fun cryptedScreen_singleClickTogglesSharedViewMode() {
        val workDir = File(context.cacheDir, "crypted_view_test_${System.nanoTime()}").apply { mkdirs() }
        val vaultDir = File(workDir, "vault").apply { mkdirs() }
        val tempDir = File(workDir, "tmp").apply { mkdirs() }
        val sourceFile = File(workDir, "Passport.pdf").apply { writeText("secret-pdf-content") }
        val testKey = ByteArray(32) { (it + 7).toByte() }
        val repo = CryptedRepository(
            context = context,
            crypto = CryptedCryptoEngine(context, testKeyOverride = testKey),
            vaultRootOverride = vaultDir,
            tempRootOverride = tempDir
        )
        try {
            runBlocking {
                val cipher = (repo.crypto.createWrapCipher() as CryptedCryptoEngine.KeyCipherResult.Ready).cipher
                repo.setupFingerprintVault(cipher)
                repo.encryptLocalFile(sourceFile)
            }

            composeRule.setContent {
                LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                    CryptedScreen(
                        isPremiumActive = true,
                        stealthPrivacyMode = false,
                        onOpenSubscription = {},
                        onBack = {},
                        onFilesChanged = {},
                        onShowMessage = {},
                        repositoryOverride = repo,
                        initiallyUnlockedForTesting = true
                    )
                }
            }

            composeRule.onNodeWithTag("crypted_view_mode_button").assertIsDisplayed().performClick()
            composeRule.onNodeWithTag("crypted_items_grid").assertIsDisplayed()
            assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.CRYPTED))
            assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.LOCAL_STORAGE))

            composeRule.onNodeWithTag("crypted_view_mode_button").performClick()
            assertEquals(BrowseViewMode.LIST, store.getMode(BrowseViewModePage.CRYPTED))
            assertEquals(BrowseViewMode.LIST, store.getMode(BrowseViewModePage.LOCAL_STORAGE))
        } finally {
            repo.wipeAllTempFiles()
            workDir.deleteRecursively()
        }
    }
}
