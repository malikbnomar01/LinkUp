package com.example

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AuthManager
import com.example.data.local.AuthSessionStorage
import com.example.data.local.TaskRepository
import com.example.data.local.VaultManager
import com.example.data.model.NoteItem
import com.example.data.model.TaskCategoryTab
import com.example.data.model.TaskDateTimeHelper
import com.example.data.model.TaskItem
import com.example.data.model.TaskPriority
import com.example.data.model.TaskRepeatRule
import com.example.tasks.TaskQuickAddActivity
import com.example.tasks.TaskReminderReceiver
import com.example.tasks.TaskReminderScheduler
import com.example.ui.screens.ExploreScreen
import com.example.ui.screens.tasks.TasksScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import com.example.widget.TasksWidgetConfigActivity
import com.example.widget.TasksWidgetPrefs
import com.example.widget.TasksWidgetProvider
import com.example.widget.TasksWidgetUpdater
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
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class TasksWidgetRedesignTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var repository: TaskRepository
    private lateinit var vaultManager: VaultManager

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        AuthManager.seedAuthenticatedSessionForTesting(context)
        vaultManager = VaultManager(context)
        vaultManager.resetDefaultSevenDayTrial()
        TasksWidgetPrefs.setGlobalConfig(
            context = context,
            taskCount = TasksWidgetPrefs.DEFAULT_TASK_COUNT,
            showProgressBar = TasksWidgetPrefs.DEFAULT_SHOW_PROGRESS_BAR
        )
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
        TasksWidgetPrefs.setGlobalConfig(
            context = context,
            taskCount = TasksWidgetPrefs.DEFAULT_TASK_COUNT,
            showProgressBar = TasksWidgetPrefs.DEFAULT_SHOW_PROGRESS_BAR
        )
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

    private fun setupTasksWidgets(count: Int = 1): Pair<AppWidgetManager, IntArray> {
        val manager = AppWidgetManager.getInstance(context)
        val shadowManager = Shadows.shadowOf(manager)
        shadowManager.createWidgets(
            TasksWidgetProvider::class.java,
            R.layout.widget_linkup_tasks,
            count
        )
        val ids = manager.getAppWidgetIds(ComponentName(context, TasksWidgetProvider::class.java))
        assertTrue(ids.isNotEmpty())
        return manager to ids
    }

    @Test
    fun homeWidget_supportsSmallMediumLargeSizes_configurableTaskCountAndOptionalProgressBar() {
        val (widgetManager, widgetIds) = setupTasksWidgets(1)
        val shadowManager = Shadows.shadowOf(widgetManager)
        val widgetId = widgetIds.first()
        val now = System.currentTimeMillis()

        runBlocking {
            for (idx in 1..6) {
                repository.createTask(
                    title = "Task Item $idx",
                    dueAtMillis = now + idx * 30 * 60 * 1000L,
                    priority = if (idx == 1) TaskPriority.HIGH else TaskPriority.MEDIUM
                )
            }
        }

        // Configure 5 tasks with progress bar enabled
        TasksWidgetPrefs.setWidgetConfig(context, widgetId, taskCount = 5, showProgressBar = true)
        val provider = TasksWidgetProvider()

        // 1. SMALL size -> hides date & footer, shows progress bar (no counts), caps at 3 tasks
        val smallOptions = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 150)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110)
        }
        widgetManager.updateAppWidgetOptions(widgetId, smallOptions)
        provider.onAppWidgetOptionsChanged(context, widgetManager, widgetId, smallOptions)
        waitUntil {
            val view = shadowManager.getViewFor(widgetId)
            view?.findViewById<LinearLayout>(R.id.tasks_widget_row_2)?.visibility == View.VISIBLE &&
                view.findViewById<LinearLayout>(R.id.tasks_widget_row_3)?.visibility == View.GONE &&
                view.findViewById<TextView>(R.id.tasks_widget_date)?.visibility == View.GONE
        }
        val smallView = shadowManager.getViewFor(widgetId)!!
        assertEquals(View.VISIBLE, smallView.findViewById<View>(R.id.tasks_widget_progress_container).visibility)
        assertEquals(View.GONE, smallView.findViewById<View>(R.id.tasks_widget_progress_counts).visibility)
        assertEquals(View.GONE, smallView.findViewById<View>(R.id.tasks_widget_footer_hint).visibility)

        // 2. MEDIUM size -> shows date & footer & counts, caps at 4 tasks
        val mediumOptions = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180)
        }
        widgetManager.updateAppWidgetOptions(widgetId, mediumOptions)
        provider.onAppWidgetOptionsChanged(context, widgetManager, widgetId, mediumOptions)
        waitUntil {
            val view = shadowManager.getViewFor(widgetId)
            view?.findViewById<LinearLayout>(R.id.tasks_widget_row_3)?.visibility == View.VISIBLE &&
                view.findViewById<LinearLayout>(R.id.tasks_widget_row_4)?.visibility == View.GONE
        }
        val mediumView = shadowManager.getViewFor(widgetId)!!
        assertEquals(View.VISIBLE, mediumView.findViewById<View>(R.id.tasks_widget_date).visibility)
        assertEquals(View.VISIBLE, mediumView.findViewById<View>(R.id.tasks_widget_progress_counts).visibility)
        assertEquals(View.VISIBLE, mediumView.findViewById<View>(R.id.tasks_widget_footer_hint).visibility)

        // 3. LARGE size -> shows all 5 configured tasks & full progress bar
        val largeOptions = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 280)
        }
        widgetManager.updateAppWidgetOptions(widgetId, largeOptions)
        provider.onAppWidgetOptionsChanged(context, widgetManager, widgetId, largeOptions)
        waitUntil {
            val view = shadowManager.getViewFor(widgetId)
            view?.findViewById<LinearLayout>(R.id.tasks_widget_row_4)?.visibility == View.VISIBLE
        }
        val largeView = shadowManager.getViewFor(widgetId)!!
        assertEquals("Task Item 5", largeView.findViewById<TextView>(R.id.tasks_widget_item_title_4).text.toString())
        assertEquals("+1 more • Open Tasks", largeView.findViewById<TextView>(R.id.tasks_widget_footer_hint).text.toString())

        // 4. Optional progress bar disabled + 3-task config via TasksWidgetConfigActivity
        val configIntent = Intent(context, TasksWidgetConfigActivity::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        }
        ActivityScenario.launch<TasksWidgetConfigActivity>(configIntent).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("widget_config_count_3").performClick()
            composeRule.onNodeWithTag("widget_config_progress_switch").performClick()
            composeRule.onNodeWithTag("widget_config_save_button").performClick()

            waitUntil {
                val cfg = TasksWidgetPrefs.getConfig(context, widgetId)
                cfg.taskCount == 3 && !cfg.showProgressBar
            }
        }

        waitUntil {
            val view = shadowManager.getViewFor(widgetId)
            view?.findViewById<View>(R.id.tasks_widget_progress_container)?.visibility == View.GONE &&
                view.findViewById<LinearLayout>(R.id.tasks_widget_row_2)?.visibility == View.VISIBLE &&
                view.findViewById<LinearLayout>(R.id.tasks_widget_row_3)?.visibility == View.GONE
        }
    }

    @Test
    fun exploreWidget_checkboxes_details_upcomingNavigation_andBidirectionalSyncWork() {
        val (widgetManager, widgetIds) = setupTasksWidgets(1)
        val shadowManager = Shadows.shadowOf(widgetManager)
        val now = System.currentTimeMillis()
        val tomorrowMillis = TaskDateTimeHelper.combineLocalDateAndTime(LocalDate.now().plusDays(1), 10, 30)

        val todayTask1 = runBlocking {
            repository.createTask(
                title = "Morning design review",
                dueAtMillis = now + 45 * 60 * 1000L,
                priority = TaskPriority.HIGH
            )
        }
        val todayTask2 = runBlocking {
            repository.createTask(
                title = "Send invoice PDF",
                dueAtMillis = now + 90 * 60 * 1000L,
                priority = TaskPriority.MEDIUM
            )
        }
        val tomorrowTask = runBlocking {
            repository.createTask(
                title = "Tomorrow cloud sync",
                dueAtMillis = tomorrowMillis,
                priority = TaskPriority.LOW
            )
        }

        var openedTaskDetail: TaskItem? = null
        var openedUpcoming = false

        composeRule.setContent {
            val tasks by repository.allTasks.collectAsState(initial = emptyList())
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                ExploreScreen(
                    storageDevice = null,
                    recentFiles = emptyList(),
                    notes = emptyList<NoteItem>(),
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
                    vaultManager = vaultManager,
                    tasks = tasks,
                    onOpenTasksPage = {},
                    onOpenUpcomingTasks = { openedUpcoming = true },
                    onOpenTaskDetails = { openedTaskDetail = it },
                    onToggleTaskComplete = { task ->
                        CoroutineScope(Dispatchers.IO).launch {
                            repository.toggleTaskCompletion(task.id)
                        }
                    },
                    onCreateTask = { title, desc, dueAt, hasTime, priority, reminder, reminderAt, repeat ->
                        CoroutineScope(Dispatchers.IO).launch {
                            repository.createTask(title, desc, dueAt, hasTime, priority, reminder, reminderAt, repeat)
                        }
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // Displays today's date, 0% daily progress, today's tasks, and upcoming preview
        composeRule.onNodeWithTag("explore_tasks_today_date", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("explore_tasks_daily_percent", useUnmergedTree = true).assertTextContains("0%")
        composeRule.onNodeWithText("Morning design review").assertIsDisplayed()
        composeRule.onNodeWithText("Send invoice PDF").assertIsDisplayed()
        composeRule.onNodeWithText("Tomorrow cloud sync").assertIsDisplayed()

        // Complete one today task directly via Explore checkbox -> 50% daily completion & syncs to widget
        composeRule.onNodeWithTag("explore_task_checkbox_${todayTask1.id}").performClick()
        waitUntil {
            runBlocking { repository.getTaskById(todayTask1.id)?.isCompleted == true }
        }
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithText("50%").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("1 done • 1 left today").assertIsDisplayed()

        waitUntil {
            val widgetView = shadowManager.getViewFor(widgetIds.first())
            widgetView?.findViewById<TextView>(R.id.tasks_widget_progress_percent)?.text?.toString() == "50%" &&
                widgetView.findViewById<ProgressBar>(R.id.tasks_widget_progress_bar)?.progress == 50
        }

        // Modify & postpone second today task to tomorrow -> Explore Today updates to 100% (1/1 today)
        runBlocking {
            repository.updateTask(
                todayTask2.copy(
                    title = "Send updated invoice PDF",
                    dueAtMillis = tomorrowMillis
                )
            )
        }
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithText("100%").fetchSemanticsNodes().isNotEmpty()
        }

        // Delete tomorrowTask -> Upcoming stays synced cleanly
        runBlocking {
            repository.deleteTask(tomorrowTask.id)
        }
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithText("Tomorrow cloud sync").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText("Send updated invoice PDF").assertIsDisplayed()

        // Click task row opens task details
        composeRule.onNodeWithTag("explore_task_row_${todayTask1.id}").performClick()
        assertEquals(todayTask1.id, openedTaskDetail?.id)

        // Click Upcoming section opens Upcoming tasks flow
        composeRule.onNodeWithTag("explore_upcoming_tasks_section").performClick()
        assertTrue(openedUpcoming)
    }

    @Test
    fun homeWidget_tapTaskOpensTaskDetails_andTapUpcomingLaunchesUpcomingTab() {
        val now = System.currentTimeMillis()
        val tomorrowMillis = TaskDateTimeHelper.combineLocalDateAndTime(LocalDate.now().plusDays(1), 14, 0)
        val targetTask = runBlocking {
            repository.createTask(
                title = "Widget focus target",
                description = "Inspect from home widget",
                dueAtMillis = now + 2 * 60 * 60 * 1000L,
                priority = TaskPriority.HIGH
            )
        }
        runBlocking {
            repository.createTask(
                title = "Future roadmap task",
                dueAtMillis = tomorrowMillis,
                priority = TaskPriority.MEDIUM
            )
        }

        // 1. Clicking task item on Home-Screen widget opens MainActivity straight to Edit Task dialog
        ActivityScenario.launch<MainActivity>(
            TasksWidgetUpdater.createOpenTasksIntent(context, taskId = targetTask.id)
        ).use {
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithText("Edit Task").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("tasks_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("task_editor_title_input").assertTextContains("Widget focus target")
        }

        // 2. Clicking Upcoming deep-link opens TasksScreen pre-filtered to Upcoming tab
        ActivityScenario.launch<MainActivity>(
            TasksWidgetUpdater.createOpenTasksIntent(context, category = TaskCategoryTab.UPCOMING)
        ).use {
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("tasks_tab_upcoming").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("tasks_tab_upcoming").assertIsSelected()
            composeRule.onNodeWithText("Future roadmap task").assertIsDisplayed()
        }
    }

    @Test
    fun appRestart_deviceReboot_andOfflineOperation_preserveSyncAndReminders() {
        // Simulate offline mode (no active network)
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        @Suppress("DEPRECATION")
        Shadows.shadowOf(cm).setDefaultNetworkActive(false)

        val (widgetManager, widgetIds) = setupTasksWidgets(1)
        val shadowManager = Shadows.shadowOf(widgetManager)
        val futureDue = System.currentTimeMillis() + 90 * 60 * 1000L

        val offlineTask = runBlocking {
            repository.createTask(
                title = "Offline persistence check",
                dueAtMillis = futureDue,
                priority = TaskPriority.HIGH,
                reminderEnabled = true,
                reminderAtMillis = futureDue
            )
        }

        // Close & reopen MainActivity (app restart simulation)
        ActivityScenario.launch<MainActivity>(
            TasksWidgetUpdater.createOpenTasksIntent(context)
        ).use {
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithText("Offline persistence check").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Offline persistence check").assertIsDisplayed()
        }

        // Simulate reboot wiping AlarmManager then BOOT_COMPLETED restoring reminders & widget
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)
        TaskReminderScheduler.cancelReminder(context, offlineTask.id)
        assertEquals(0, shadowAlarmManager.scheduledAlarms.size)

        val bootIntent = Intent(Intent.ACTION_BOOT_COMPLETED)
        TaskReminderReceiver().onReceive(context, bootIntent)
        TasksWidgetProvider().onReceive(context, bootIntent)

        waitUntil { shadowAlarmManager.scheduledAlarms.size == 1 }
        waitUntil {
            shadowManager.getViewFor(widgetIds.first())
                ?.findViewById<TextView>(R.id.tasks_widget_item_title_0)
                ?.text
                ?.toString() == "Offline persistence check"
        }
    }

    @Test
    fun subscriptionExpirationAndRenewal_locksAndRestoresBothWidgetsWithoutDeletingTasks() {
        val (widgetManager, widgetIds) = setupTasksWidgets(1)
        val shadowManager = Shadows.shadowOf(widgetManager)
        val widgetId = widgetIds.first()

        val savedTask = runBlocking {
            repository.createTask(
                title = "Protected pro task",
                dueAtMillis = TaskDateTimeHelper.defaultDueAtMillisForToday(),
                priority = TaskPriority.HIGH
            )
        }

        composeRule.setContent {
            val tasks by repository.allTasks.collectAsState(initial = emptyList())
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                ExploreScreen(
                    storageDevice = null,
                    recentFiles = emptyList(),
                    notes = emptyList<NoteItem>(),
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
                    vaultManager = vaultManager,
                    tasks = tasks,
                    onOpenTasksPage = {},
                    onToggleTaskComplete = { task ->
                        CoroutineScope(Dispatchers.IO).launch {
                            repository.toggleTaskCompletion(task.id)
                        }
                    },
                    onCreateTask = { title, desc, dueAt, hasTime, priority, reminder, reminderAt, repeat ->
                        CoroutineScope(Dispatchers.IO).launch {
                            repository.createTask(title, desc, dueAt, hasTime, priority, reminder, reminderAt, repeat)
                        }
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // Active trial initially: controls enabled
        composeRule.onNodeWithTag("explore_add_task_button").assertIsEnabled()
        composeRule.onNodeWithTag("explore_task_checkbox_${savedTask.id}").assertIsEnabled()

        // 1. Expire subscription
        vaultManager.expireCurrentOfferForTesting()

        // Explore widget shows locked banner and disables interactive controls WITHOUT deleting saved task
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("explore_tasks_locked_banner").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("explore_tasks_locked_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("explore_add_task_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("explore_task_checkbox_${savedTask.id}").assertIsNotEnabled()
        composeRule.onNodeWithText("Protected pro task").assertIsDisplayed()
        assertEquals(1, runBlocking { repository.getAllTasksSync().size })

        // Home-Screen widget shows locked banner and blocks checkbox toggle broadcast
        waitUntil {
            shadowManager.getViewFor(widgetId)
                ?.findViewById<View>(R.id.tasks_widget_locked_banner)
                ?.visibility == View.VISIBLE
        }
        TasksWidgetProvider().onReceive(
            context,
            TasksWidgetUpdater.createToggleTaskIntent(context, savedTask.id)
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(150L)
        assertFalse(runBlocking { repository.getTaskById(savedTask.id)!!.isCompleted })

        // Quick-add activity shows Premium Locked card when expired
        ActivityScenario.launch<TaskQuickAddActivity>(
            TasksWidgetUpdater.createQuickAddIntent(context)
        ).use {
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithTag("quick_add_premium_locked_card").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("quick_add_renew_button").assertIsDisplayed()
        }

        // 2. Renew subscription -> access immediately restores & saved tasks stay intact
        vaultManager.activateOffer("PLAN_3_MONTHS")

        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("explore_tasks_locked_banner").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("explore_add_task_button").assertIsEnabled()
        composeRule.onNodeWithTag("explore_task_checkbox_${savedTask.id}").assertIsEnabled()

        waitUntil {
            shadowManager.getViewFor(widgetId)
                ?.findViewById<View>(R.id.tasks_widget_locked_banner)
                ?.visibility == View.GONE
        }

        // Checkbox toggle works immediately again after renewal
        TasksWidgetProvider().onReceive(
            context,
            TasksWidgetUpdater.createToggleTaskIntent(context, savedTask.id)
        )
        waitUntil {
            runBlocking { repository.getTaskById(savedTask.id)?.isCompleted == true }
        }
    }
}
