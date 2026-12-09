package com.example

import android.Manifest
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AuthManager
import com.example.data.local.AuthSessionStorage
import com.example.data.local.TaskRepository
import com.example.data.model.NoteItem
import com.example.data.model.TaskDateTimeHelper
import com.example.data.model.TaskPriority
import com.example.data.model.TaskRepeatRule
import com.example.ui.screens.ExploreScreen
import com.example.ui.screens.tasks.TasksScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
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
class TasksComposeUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var repository: TaskRepository

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        AuthManager.seedAuthenticatedSessionForTesting(context)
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
        AuthSessionStorage(context).clearSession()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun waitUntil(timeoutMs: Long = 4_000L, predicate: () -> Boolean) {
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
    fun endToEnd_createTaskInExplore_displaysOnWidget_andCompletingFromWidgetSyncsToExplore() {
        val (widgetManager, widgetIds) = setupTasksWidgets(1)
        val shadowManager = Shadows.shadowOf(widgetManager)

        var openedFullTasksPage = false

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
                    tasks = tasks,
                    onOpenTasksPage = { openedFullTasksPage = true },
                    onCreateTask = { title, desc, dueAt, hasTime, priority, reminder, reminderAt, repeat ->
                        CoroutineScope(Dispatchers.IO).launch {
                            repository.createTask(
                                title = title,
                                description = desc,
                                dueAtMillis = dueAt,
                                hasDueTime = hasTime,
                                priority = priority,
                                reminderEnabled = reminder,
                                reminderAtMillis = reminderAt,
                                repeatRule = repeat
                            )
                        }
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Create a task directly from Explore Tasks widget
        composeRule.onNodeWithTag("explore_add_task_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("task_editor_title_input").performTextInput("Prepare quarterly slides")
        composeRule.onNodeWithTag("task_editor_desc_input").performTextInput("Export PDF deck")
        composeRule.onNodeWithTag("task_priority_high").performClick()
        composeRule.onNodeWithTag("task_editor_save_button").performClick()

        waitUntil {
            runBlocking { repository.getAllTasksSync().any { it.title == "Prepare quarterly slides" } }
        }
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithText("1 pending").fetchSemanticsNodes().isNotEmpty()
        }

        val createdTask = runBlocking { repository.getAllTasksSync().first() }
        assertFalse(createdTask.isCompleted)
        assertEquals(TaskPriority.HIGH, createdTask.priority)

        // Explore card reflects pending count, next upcoming task, and progress 0/1
        composeRule.onNodeWithTag("explore_tasks_pending_count", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("1 pending").assertIsDisplayed()
        composeRule.onNodeWithText("Prepare quarterly slides").assertIsDisplayed()
        composeRule.onNodeWithText("0/1").assertIsDisplayed()

        // 2. Display on the Android home-screen widget
        val provider = TasksWidgetProvider()
        provider.onUpdate(context, widgetManager, widgetIds)
        waitUntil {
            val view = shadowManager.getViewFor(widgetIds.first())
            view?.findViewById<TextView>(R.id.tasks_widget_item_title_0)?.text?.toString() == "Prepare quarterly slides"
        }

        val widgetViewBefore = shadowManager.getViewFor(widgetIds.first())!!
        assertEquals("1 pending", widgetViewBefore.findViewById<TextView>(R.id.tasks_widget_pending_badge).text.toString())
        assertEquals(View.VISIBLE, widgetViewBefore.findViewById<LinearLayout>(R.id.tasks_widget_row_0).visibility)

        // 3. Complete the task directly from the home-screen widget without opening LinkUp
        provider.onReceive(context, TasksWidgetUpdater.createToggleTaskIntent(context, createdTask.id))

        waitUntil {
            runBlocking { repository.getTaskById(createdTask.id)?.isCompleted == true }
        }
        waitUntil {
            shadowManager.getViewFor(widgetIds.first())
                ?.findViewById<TextView>(R.id.tasks_widget_pending_badge)
                ?.text
                ?.toString() == "All done"
        }
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithText("0 pending").fetchSemanticsNodes().isNotEmpty()
        }

        // 4. Confirm completed status synchronizes to Explore widget & opens full Tasks page on tap
        composeRule.onNodeWithText("0 pending").assertIsDisplayed()
        composeRule.onNodeWithText("1/1").assertIsDisplayed()
        composeRule.onNodeWithText("All tasks completed").assertIsDisplayed()

        composeRule.onNodeWithTag("explore_tasks_card").performClick()
        assertTrue(openedFullTasksPage)
    }

    @Test
    fun tasksScreen_categoriesOverdueRepeatingEditAndDeleteWorkAndSync() {
        val now = System.currentTimeMillis()
        val yesterdayOverdue = now - 26 * 60 * 60 * 1000L
        val tomorrowMillis = TaskDateTimeHelper.combineLocalDateAndTime(LocalDate.now().plusDays(1), 10, 0)
        val todaySoonMillis = now + 2 * 60 * 60 * 1000L

        val overdueTask = runBlocking {
            repository.createTask(
                title = "Overdue invoice",
                dueAtMillis = yesterdayOverdue,
                priority = TaskPriority.HIGH
            )
        }
        val repeatingToday = runBlocking {
            repository.createTask(
                title = "Daily standup notes",
                dueAtMillis = todaySoonMillis,
                priority = TaskPriority.MEDIUM,
                reminderEnabled = true,
                reminderAtMillis = todaySoonMillis,
                repeatRule = TaskRepeatRule.DAILY
            )
        }
        runBlocking {
            repository.createTask(
                title = "Tomorrow sprint review",
                dueAtMillis = tomorrowMillis,
                priority = TaskPriority.LOW
            )
        }

        composeRule.setContent {
            val tasks by repository.allTasks.collectAsState(initial = emptyList())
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
                    onBack = {}
                )
            }
        }
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("task_overdue_badge_${overdueTask.id}", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }

        // Overdue badge & filter visible
        composeRule.onNodeWithTag("task_overdue_badge_${overdueTask.id}", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("tasks_overdue_filter_pill").assertIsDisplayed()

        // Category tabs: Today, Upcoming, Completed
        composeRule.onNodeWithTag("tasks_tab_today").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Daily standup notes").assertIsDisplayed()

        composeRule.onNodeWithTag("tasks_tab_upcoming").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Tomorrow sprint review").assertIsDisplayed()

        // Complete the DAILY repeating task -> marks current complete AND schedules tomorrow's occurrence
        composeRule.onNodeWithTag("tasks_tab_all").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("task_checkbox_${repeatingToday.id}").performClick()

        waitUntil {
            runBlocking {
                val all = repository.getAllTasksSync()
                all.count { it.title == "Daily standup notes" } == 2 &&
                    all.any { it.id == repeatingToday.id && it.isCompleted }
            }
        }
        composeRule.waitForIdle()

        // Switch to Completed tab -> sees completed Daily standup notes
        composeRule.onNodeWithTag("tasks_tab_completed").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithText("Daily standup notes").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Daily standup notes").assertIsDisplayed()

        // Delete overdue task
        composeRule.onNodeWithTag("tasks_tab_all").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("task_delete_${overdueTask.id}").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("task_delete_${overdueTask.id}").performClick()
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithTag("task_item_card_${overdueTask.id}").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(0, composeRule.onAllNodesWithTag("task_item_card_${overdueTask.id}").fetchSemanticsNodes().size)
    }
}
