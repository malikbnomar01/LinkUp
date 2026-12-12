package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AuthManager
import com.example.data.local.AuthSessionStorage
import com.example.data.local.TaskRepository
import com.example.data.local.VaultManager
import com.example.data.model.TaskDateTimeHelper
import com.example.data.model.TaskPriority
import com.example.ui.screens.ToolsScreen
import com.example.ui.screens.tasks.TasksScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ToolsTasksPremiumTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var vaultManager: VaultManager
    private lateinit var repository: TaskRepository

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        AuthManager.seedAuthenticatedSessionForTesting(context)
        vaultManager = VaultManager(context)
        vaultManager.resetDefaultSevenDayTrial()
        repository = TaskRepository.getInstance(context)
        runBlocking {
            repository.getAllTasksSync().forEach { repository.deleteTask(it.id) }
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        runBlocking {
            repository.getAllTasksSync().forEach { repository.deleteTask(it.id) }
        }
        vaultManager.resetDefaultSevenDayTrial()
        AuthSessionStorage(context).clearSession()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(25L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition was not satisfied within ${timeoutMs}ms", predicate())
    }

    @Test
    fun toolsScreen_removesVaultAudioVideoStudioImageStudioAndStorageMapCompletely() {
        var searchQuery by mutableStateOf("")

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                ToolsScreen(
                    onToolClick = {},
                    vaultManager = vaultManager,
                    externalSearchQuery = searchQuery
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Free tab: none of the 4 removed tools appear; Free tools remain intact
        val removedTitles = listOf("Vault", "Audio/Videos Studio", "Audio Video Studio", "Image Studio", "Storage Map")
        val removedIds = listOf("private_vault", "audio_video_studio", "image_studio", "advanced_storage_analyzer")

        removedTitles.forEach { title ->
            assertEquals(0, composeRule.onAllNodesWithText(title).fetchSemanticsNodes().size)
        }
        composeRule.onNodeWithTag("tool_card_storage_cleaner").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("tool_card_hidden_files").fetchSemanticsNodes().size)

        // 2. Premium tab: none of the 4 removed tools appear; Tasks, Hidden Items + 4 remaining Premium tools appear
        composeRule.onNodeWithTag("tool_tab_premium").performClick()
        composeRule.waitForIdle()

        removedTitles.forEach { title ->
            assertEquals("Removed tool '$title' must not appear on ToolsScreen", 0, composeRule.onAllNodesWithText(title).fetchSemanticsNodes().size)
        }
        removedIds.forEach { id ->
            assertEquals(0, composeRule.onAllNodesWithTag("premium_tool_card_$id").fetchSemanticsNodes().size)
            assertEquals(0, composeRule.onAllNodesWithTag("tool_card_$id").fetchSemanticsNodes().size)
        }

        // Remaining Premium tools + Tasks + Hidden Items are displayed cleanly
        composeRule.onNodeWithTag("premium_tool_card_tasks_tool").assertIsDisplayed()
        composeRule.onNodeWithTag("premium_tool_card_hidden_files").assertIsDisplayed()
        composeRule.onNodeWithTag("premium_tool_card_premium_converter").assertIsDisplayed()
        composeRule.onNodeWithTag("premium_tool_card_remote_sharing").assertIsDisplayed()
        composeRule.onNodeWithTag("premium_tool_card_block_note").assertIsDisplayed()
        composeRule.onNodeWithTag("premium_tool_card_scan_convert").assertIsDisplayed()

        // 3. Searching removed tool names shows empty state
        removedTitles.forEach { query ->
            searchQuery = query
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("tools_search_empty_state").assertIsDisplayed()
        }
    }

    @Test
    fun toolsScreen_freeUser_seesTasksWithCrownAndPremiumLabel_andClickOpensPaywallCallback() {
        vaultManager.setSubscriptionStatus("FREE")
        var clickedToolId: String? = null
        var paywallOpenedCount = 0

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                ToolsScreen(
                    onToolClick = { clickedToolId = it },
                    onOpenPremiumPaywall = { paywallOpenedCount++ },
                    vaultManager = vaultManager
                )
            }
        }
        composeRule.waitForIdle()

        // Switch to Premium tab
        composeRule.onNodeWithTag("tool_tab_premium").performClick()
        composeRule.waitForIdle()

        // Tasks tool is visible to Free users with Crown icon, Premium label, and lock icon
        composeRule.onNodeWithTag("premium_tool_card_tasks_tool").assertIsDisplayed()
        composeRule.onNodeWithText("Tasks").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_premium_crown_tasks_tool", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("tool_premium_label_tasks_tool", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("tool_locked_icon_tasks_tool", useUnmergedTree = true).assertIsDisplayed()

        // Clicking Tasks as a free user opens the subscription screen instead of Tasks
        composeRule.onNodeWithTag("premium_tool_card_tasks_tool").performClick()
        composeRule.waitForIdle()
        assertEquals(1, paywallOpenedCount)
        assertEquals(null, clickedToolId)
    }

    @Test
    fun mainActivity_freeUser_clickingTasksOpensSubscriptionScreen() {
        vaultManager.setSubscriptionStatus("FREE")

        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use {
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("nav_tab_tools").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("nav_tab_tools").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("tool_tab_premium").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("tool_tab_premium").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("premium_tool_card_tasks_tool").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("tool_premium_crown_tasks_tool", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("tool_premium_label_tasks_tool", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("tool_locked_icon_tasks_tool", useUnmergedTree = true).assertIsDisplayed()

            composeRule.onNodeWithTag("premium_tool_card_tasks_tool").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("linkup_subscription_page").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("linkup_subscription_page").assertIsDisplayed()
        }
    }

    @Test
    fun activePremiumUser_clicksTasksInToolsScreen_accessesFullTasksFunctionality() {
        vaultManager.activateOffer("PLAN_1_MONTH")

        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use {
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("nav_tab_tools").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("nav_tab_tools").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("tool_tab_premium").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("tool_tab_premium").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("premium_tool_card_tasks_tool").fetchSemanticsNodes().isNotEmpty()
            }

            // Active premium user sees Tasks with Crown + Premium label and NO lock icon
            composeRule.onNodeWithTag("tool_premium_crown_tasks_tool", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("tool_premium_label_tasks_tool", useUnmergedTree = true).assertIsDisplayed()
            assertEquals(0, composeRule.onAllNodesWithTag("tool_locked_icon_tasks_tool", useUnmergedTree = true).fetchSemanticsNodes().size)

            // Clicking Tasks opens TasksScreen with full access
            composeRule.onNodeWithTag("premium_tool_card_tasks_tool").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("tasks_screen").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("tasks_screen").assertIsDisplayed()
            assertEquals(0, composeRule.onAllNodesWithTag("tasks_premium_locked_card").fetchSemanticsNodes().size)
            composeRule.onNodeWithTag("tasks_add_button").assertIsEnabled()

            // Create a new task to verify full interactive access
            composeRule.onNodeWithTag("tasks_add_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("task_editor_title_input").performTextInput("Premium roadmap milestone")
            composeRule.onNodeWithTag("task_editor_save_button").performClick()

            waitUntil {
                runBlocking { repository.getAllTasksSync().any { it.title == "Premium roadmap milestone" } }
            }
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithText("Premium roadmap milestone").fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    @Test
    fun subscriptionExpirationAndRenewal_automaticallyDeactivatesAndRestoresTasksAccess() {
        val savedTask = runBlocking {
            repository.createTask(
                title = "Quarterly audit",
                dueAtMillis = TaskDateTimeHelper.defaultDueAtMillisForToday(),
                priority = TaskPriority.HIGH
            )
        }
        var paywallClicks = 0

        composeRule.setContent {
            val tasks by repository.allTasks.collectAsState(initial = emptyList())
            val entitlementVersion by VaultManager.entitlementVersion.collectAsState()
            val isPremiumActive = androidx.compose.runtime.remember(entitlementVersion) {
                vaultManager.isPremiumActive()
            }
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                TasksScreen(
                    tasks = tasks,
                    onCreateTask = { title, desc, dueAt, hasTime, priority, reminder, reminderAt, repeat ->
                        CoroutineScope(Dispatchers.IO).launch {
                            repository.createTask(title, desc, dueAt, hasTime, priority, reminder, reminderAt, repeat)
                        }
                    },
                    onUpdateTask = { updated ->
                        CoroutineScope(Dispatchers.IO).launch { repository.updateTask(updated) }
                    },
                    onToggleComplete = { t ->
                        CoroutineScope(Dispatchers.IO).launch { repository.toggleTaskCompletion(t.id) }
                    },
                    onDeleteTask = { t ->
                        CoroutineScope(Dispatchers.IO).launch { repository.deleteTask(t.id) }
                    },
                    onBack = {},
                    isPremiumActive = isPremiumActive,
                    onOpenPremiumPaywall = { paywallClicks++ }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Active premium: Tasks controls enabled
        composeRule.onNodeWithTag("tasks_add_button").assertIsEnabled()
        composeRule.onNodeWithTag("tasks_widget_settings_button").assertIsEnabled()
        composeRule.onNodeWithTag("task_checkbox_${savedTask.id}").assertIsEnabled()
        composeRule.onNodeWithTag("task_delete_${savedTask.id}").assertIsEnabled()
        assertEquals(0, composeRule.onAllNodesWithTag("tasks_premium_locked_card").fetchSemanticsNodes().size)

        // 2. Subscription expires -> automatically deactivates Tasks features without deleting tasks
        vaultManager.expireCurrentOfferForTesting()

        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("tasks_premium_locked_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("tasks_premium_locked_card").assertIsDisplayed()
        composeRule.onNodeWithTag("tasks_upgrade_button").assertIsDisplayed()
        composeRule.onNodeWithTag("tasks_add_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("tasks_widget_settings_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("task_checkbox_${savedTask.id}").assertIsNotEnabled()
        composeRule.onNodeWithTag("task_delete_${savedTask.id}").assertIsNotEnabled()
        composeRule.onNodeWithText("Quarterly audit").assertIsDisplayed()

        // Tapping Upgrade triggers subscription paywall
        composeRule.onNodeWithTag("tasks_upgrade_button").performClick()
        assertEquals(1, paywallClicks)

        // 3. Renew subscription -> automatically restores Tasks access & saved task can be completed
        vaultManager.activateOffer("PLAN_6_MONTHS")

        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("tasks_premium_locked_card").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("tasks_add_button").assertIsEnabled()
        composeRule.onNodeWithTag("tasks_widget_settings_button").assertIsEnabled()
        composeRule.onNodeWithTag("task_checkbox_${savedTask.id}").assertIsEnabled()
        composeRule.onNodeWithTag("task_delete_${savedTask.id}").assertIsEnabled()

        composeRule.onNodeWithTag("task_checkbox_${savedTask.id}").performClick()
        waitUntil {
            runBlocking { repository.getTaskById(savedTask.id)?.isCompleted == true }
        }
    }

    @Test
    fun mainActivity_expiredUserRenewingSubscription_restoresTasksAccessEndToEnd() {
        vaultManager.expireCurrentOfferForTesting()
        assertFalse(vaultManager.isPremiumActive())

        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use {
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("nav_tab_tools").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("nav_tab_tools").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("tool_tab_premium").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("tool_tab_premium").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("tool_locked_icon_tasks_tool", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }

            // Clicking locked Tasks opens subscription screen
            composeRule.onNodeWithTag("premium_tool_card_tasks_tool").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("linkup_subscription_page").fetchSemanticsNodes().isNotEmpty()
            }

            // Scroll to activate button in LazyColumn and activate subscription
            composeRule.onNodeWithTag("linkup_subscription_page")
                .performScrollToNode(hasTestTag("subscription_activate_button"))
            composeRule.onNodeWithTag("subscription_activate_button").performClick()
            waitUntil { vaultManager.isPremiumActive() }

            // Return to ToolsScreen -> Tasks is automatically unlocked
            composeRule.onNodeWithTag("linkup_subscription_page")
                .performScrollToIndex(0)
            composeRule.onNodeWithText("Done").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("premium_tool_card_tasks_tool").fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithTag("tool_locked_icon_tasks_tool", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            }

            // Clicking Tasks now opens the complete Tasks page
            composeRule.onNodeWithTag("premium_tool_card_tasks_tool").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("tasks_screen").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("tasks_screen").assertIsDisplayed()
        }
    }

    @Test
    fun explorePage_removesVaultAudioVideoStudioImageStudioAndStorageMapShortcuts_andKeepsTasksWidget() {
        val exploreRepo = com.example.data.local.ExploreRepository(context)
        val removedIds = setOf("private_vault", "audio_video_studio", "image_studio", "storage_map", "advanced_storage_analyzer")
        assertTrue(exploreRepo.allAvailableShortcuts.none { it.id in removedIds || it.toolId in removedIds })
        assertTrue(exploreRepo.getSavedShortcuts().none { it.id in removedIds || it.toolId in removedIds })

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                com.example.ui.screens.ExploreScreen(
                    storageDevice = null,
                    recentFiles = emptyList(),
                    notes = emptyList(),
                    isPlayingAudio = false,
                    onFreeUpSpace = {},
                    onFindDuplicates = {},
                    onOrganizeDownloads = {},
                    onProtectFiles = {},
                    onCategoryClick = {},
                    onToggleAudio = {},
                    onOpenNote = {},
                    onNewNote = {},
                    onToggleNoteDone = {},
                    onFileClick = {},
                    vaultManager = vaultManager
                )
            }
        }
        composeRule.waitForIdle()

        // Removed tools must not appear on Explore page or My Shortcuts
        listOf("Private Vault", "Audio Video Studio", "Audio/Videos Studio", "Image Studio", "Storage Map").forEach { label ->
            assertEquals(0, composeRule.onAllNodesWithText(label, ignoreCase = true).fetchSemanticsNodes().size)
        }
        assertEquals(0, composeRule.onAllNodesWithTag("explore_shortcut_private_vault").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("explore_shortcut_image_studio").fetchSemanticsNodes().size)

        // Tasks widget and My Shortcuts remain clean and interactive
        composeRule.onNodeWithTag("explore_tasks_card").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_my_shortcuts_widget").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_shortcut_storage_analyzer").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_shortcut_compress_zip").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_shortcut_secure_sharing").assertIsDisplayed()
    }

    @Test
    fun toolsScreen_freeUser_seesHiddenItemsWithCrownAndPremiumLabel_andClickOpensPaywall() {
        vaultManager.setSubscriptionStatus("FREE")
        var clickedToolId: String? = null
        var paywallOpenedCount = 0

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                ToolsScreen(
                    onToolClick = { clickedToolId = it },
                    onOpenPremiumPaywall = { paywallOpenedCount++ },
                    vaultManager = vaultManager
                )
            }
        }
        composeRule.waitForIdle()

        // Not in Free tab
        assertEquals(0, composeRule.onAllNodesWithTag("tool_card_hidden_files").fetchSemanticsNodes().size)

        // Present in Premium tab with Crown, Premium label, and Lock
        composeRule.onNodeWithTag("tool_tab_premium").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("premium_tool_card_hidden_files").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_premium_crown_hidden_files", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("tool_premium_label_hidden_files", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("tool_locked_icon_hidden_files", useUnmergedTree = true).assertIsDisplayed()

        // Clicking Hidden Items as free user opens subscription screen instead of Hidden Items
        composeRule.onNodeWithTag("premium_tool_card_hidden_files").performClick()
        composeRule.waitForIdle()
        assertEquals(1, paywallOpenedCount)
        assertEquals(null, clickedToolId)
    }

    @Test
    fun hiddenFilesPage_storagePermissionAndExpiredSubscriptionLifecycle_behavesCleanly() {
        val sampleRecord = com.example.data.local.HiddenItemRecord(
            id = "fs:/storage/emulated/0/.vault_note.txt",
            displayName = ".vault_note.txt",
            originalPath = "/storage/emulated/0/.vault_note.txt",
            originalParentPath = "/storage/emulated/0",
            hiddenPath = "/storage/emulated/0/.vault_note.txt",
            isDirectory = false,
            sizeBytes = 2048L,
            mimeType = "text/plain",
            categoryName = com.example.data.model.FileCategory.DOCUMENTS.name,
            hiddenAtMs = 1_700_000_000_000L,
            isDeviceDotHidden = true
        )
        var hasStoragePermission by mutableStateOf(false)
        var scanCalls = 0
        var permissionRequestCalls = 0
        var paywallCalls = 0

        composeRule.setContent {
            val entitlementVersion by VaultManager.entitlementVersion.collectAsState()
            val isPremiumActive = androidx.compose.runtime.remember(entitlementVersion) {
                vaultManager.isPremiumActive()
            }
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                com.example.ui.screens.toolpages.HiddenFilesPage(
                    hiddenRecords = listOf(sampleRecord),
                    onBack = {},
                    hasStoragePermission = hasStoragePermission,
                    onRequestStoragePermission = { permissionRequestCalls++ },
                    onScanHiddenItems = { scanCalls++ },
                    isPremiumActive = isPremiumActive,
                    onOpenPremiumPaywall = { paywallCalls++ }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Missing storage permission -> prompt card shown, scan NOT called, Grant triggers permission request
        composeRule.onNodeWithTag("hidden_files_permission_card").assertIsDisplayed()
        assertEquals(0, scanCalls)
        composeRule.onNodeWithTag("hidden_files_grant_permission_button").performClick()
        assertEquals(1, permissionRequestCalls)

        // 2. Grant storage permission while active premium -> auto-scans cleanly & controls enabled
        hasStoragePermission = true
        composeRule.waitForIdle()
        assertEquals(1, scanCalls)
        composeRule.onNodeWithTag("hidden_files_scan_button").assertIsEnabled()
        composeRule.onNodeWithTag("unhide_item_button_.vault_note.txt").assertIsEnabled()

        // 3. Expire subscription -> automatically locks Hidden Items without deleting item
        vaultManager.expireCurrentOfferForTesting()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("hidden_files_premium_locked_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("hidden_files_scan_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("unhide_item_button_.vault_note.txt").assertIsNotEnabled()
        composeRule.onNodeWithText(".vault_note.txt").assertIsDisplayed()
        composeRule.onNodeWithTag("hidden_files_upgrade_button").performClick()
        assertEquals(1, paywallCalls)

        // 4. Renew subscription -> automatically unlocks Hidden Items & restores controls
        vaultManager.activateOffer("PLAN_6_MONTHS")
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("hidden_files_premium_locked_card").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("hidden_files_scan_button").assertIsEnabled()
        composeRule.onNodeWithTag("unhide_item_button_.vault_note.txt").assertIsEnabled()
    }

    @Test
    fun mainActivity_freeUser_clickingHiddenItemsOpensSubscription_andRenewalRestoresAccess() {
        vaultManager.setSubscriptionStatus("FREE")

        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use {
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("nav_tab_tools").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("nav_tab_tools").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("tool_tab_premium").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("tool_tab_premium").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("premium_tool_card_hidden_files").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("tool_locked_icon_hidden_files", useUnmergedTree = true).assertIsDisplayed()

            // Clicking locked Hidden Items opens subscription page
            composeRule.onNodeWithTag("premium_tool_card_hidden_files").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("linkup_subscription_page").fetchSemanticsNodes().isNotEmpty()
            }

            // Activate subscription and return to Tools -> Hidden Items unlocks and opens
            composeRule.onNodeWithTag("linkup_subscription_page")
                .performScrollToNode(hasTestTag("subscription_activate_button"))
            composeRule.onNodeWithTag("subscription_activate_button").performClick()
            waitUntil { vaultManager.isPremiumActive() }

            composeRule.onNodeWithTag("linkup_subscription_page")
                .performScrollToIndex(0)
            composeRule.onNodeWithText("Done").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("premium_tool_card_hidden_files").fetchSemanticsNodes().isNotEmpty() &&
                    composeRule.onAllNodesWithTag("tool_locked_icon_hidden_files", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
            }

            composeRule.onNodeWithTag("premium_tool_card_hidden_files").performClick()
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("hidden_files_page").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("hidden_files_page").assertIsDisplayed()
        }
    }
}
