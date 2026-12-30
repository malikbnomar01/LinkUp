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
import com.example.crypted.model.CryptedAuthMethod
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
    fun defaultModes_imagesDefaultsToIcon_othersDefaultToList() {
        assertEquals(BrowseViewMode.ICON, BrowseViewModePage.defaultModeFor(BrowseViewModePage.IMAGES))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.LOCAL_STORAGE))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.SD_CARD))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.GOOGLE_DRIVE))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.CLOUD_STORAGE))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.VIDEOS))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.MUSIC))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.DOCUMENTS))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.DOWNLOADS))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.FAVORITES))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.RECENT_FILES))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.HIDDEN_ITEMS))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.CRYPTED))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.LINKUP_SHARE))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.REMOTE_SHARE))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.APPLICATIONS))
        assertEquals(BrowseViewMode.LIST, BrowseViewModePage.defaultModeFor(BrowseViewModePage.TRASH))
    }

    @Test
    fun perPagePersistence_isIsolatedAndSavedToSharedPreferences() {
        store.setMode(BrowseViewModePage.DOCUMENTS, BrowseViewMode.ICON)
        store.setMode(BrowseViewModePage.IMAGES, BrowseViewMode.LIST)
        store.setMode(BrowseViewModePage.LINKUP_SHARE, BrowseViewMode.ICON)

        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.DOCUMENTS))
        assertEquals(BrowseViewMode.LIST, store.getMode(BrowseViewModePage.IMAGES))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.LINKUP_SHARE))

        // Unmodified pages remain on their defaults
        assertEquals(BrowseViewMode.LIST, store.getMode(BrowseViewModePage.DOWNLOADS))
        assertEquals(BrowseViewMode.LIST, store.getMode(BrowseViewModePage.REMOTE_SHARE))
        assertEquals(BrowseViewMode.LIST, store.getMode(BrowseViewModePage.LOCAL_STORAGE))
        assertEquals(BrowseViewMode.LIST, store.getMode(BrowseViewModePage.SD_CARD))
        assertEquals(BrowseViewMode.LIST, store.getMode(BrowseViewModePage.CRYPTED))

        // Verify persisted directly in SharedPreferences (survives app restart)
        val prefs = context.getSharedPreferences("linkup_view_modes", Context.MODE_PRIVATE)
        assertEquals("ICON", prefs.getString("view_mode_${BrowseViewModePage.DOCUMENTS}", null))
        assertEquals("LIST", prefs.getString("view_mode_${BrowseViewModePage.IMAGES}", null))
        assertEquals("ICON", prefs.getString("view_mode_${BrowseViewModePage.LINKUP_SHARE}", null))
    }

    @Test
    fun viewModeSwitchButton_showsTwoOptionsAndSwitchesImmediately() {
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

        composeRule.onNodeWithTag("test_view_mode_btn").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("List View").assertIsDisplayed()
        composeRule.onNodeWithText("Icon View").assertIsDisplayed()
        composeRule.onNodeWithTag("view_mode_option_icon").performClick()

        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.DOCUMENTS))
        assertEquals(BrowseViewMode.LIST, store.getMode(BrowseViewModePage.DOWNLOADS))
    }

    @Test
    fun documentsScreen_switchesListAndIconViewWithoutAffectingDownloads() {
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

        // Switch Documents to Icon View
        composeRule.onNodeWithTag("documents_view_mode_button").performClick()
        composeRule.onNodeWithTag("view_mode_option_icon").performClick()

        composeRule.onNodeWithTag("documents_grid").assertIsDisplayed()
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.DOCUMENTS))
        assertEquals(BrowseViewMode.LIST, store.getMode(BrowseViewModePage.DOWNLOADS))
    }

    @Test
    fun downloadsScreen_switchesIndependentlyOfDocuments() {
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

        // Downloads still starts in List View even though Documents is ICON
        composeRule.onNodeWithTag("downloads_items_list").assertIsDisplayed()

        // Switch Downloads to Icon View
        composeRule.onNodeWithTag("downloads_view_mode_button").performClick()
        composeRule.onNodeWithTag("view_mode_option_icon").performClick()

        composeRule.onNodeWithTag("downloads_items_grid").assertIsDisplayed()
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.DOWNLOADS))
        assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.DOCUMENTS))
    }

    @Test
    fun cryptedScreen_switchesViewModeIndependently() {
        val workDir = File(context.cacheDir, "crypted_view_test_${System.nanoTime()}").apply { mkdirs() }
        val vaultDir = File(workDir, "vault").apply { mkdirs() }
        val tempDir = File(workDir, "tmp").apply { mkdirs() }
        val sourceFile = File(workDir, "Passport.pdf").apply { writeText("secret-pdf-content") }
        val repo = CryptedRepository(
            context = context,
            crypto = CryptedCryptoEngine(context),
            vaultRootOverride = vaultDir,
            tempRootOverride = tempDir
        )
        try {
            runBlocking {
                repo.setupCredentials("112233".toCharArray(), CryptedAuthMethod.PIN, enableBiometric = false)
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
            composeRule.onNodeWithTag("view_mode_option_icon").performClick()

            composeRule.onNodeWithTag("crypted_items_grid").assertIsDisplayed()
            assertEquals(BrowseViewMode.ICON, store.getMode(BrowseViewModePage.CRYPTED))
            assertEquals(BrowseViewMode.LIST, store.getMode(BrowseViewModePage.LOCAL_STORAGE))
        } finally {
            repo.wipeAllTempFiles()
            workDir.deleteRecursively()
        }
    }
}
