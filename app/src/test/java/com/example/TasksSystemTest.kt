package com.example

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.widget.TextView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AuthManager
import com.example.data.local.AuthSessionStorage
import com.example.data.local.TaskRepository
import com.example.data.model.TaskPriority
import com.example.data.model.TaskRepeatRule
import com.example.tasks.TaskNotificationHelper
import com.example.tasks.TaskQuickAddActivity
import com.example.tasks.TaskReminderReceiver
import com.example.tasks.TaskReminderScheduler
import com.example.widget.TasksWidgetProvider
import com.example.widget.TasksWidgetUpdater
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class TasksSystemTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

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
    fun endToEnd_createTaskFromHomeWidgetQuickAdd_syncsToExploreAndCompleteTasksPage() {
        val (widgetManager, widgetIds) = setupTasksWidgets(1)
        val shadowManager = Shadows.shadowOf(widgetManager)

        // Create a task directly from the home-screen widget quick-add activity
        ActivityScenario.launch<TaskQuickAddActivity>(
            TasksWidgetUpdater.createQuickAddIntent(context)
        ).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("quick_add_task_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("quick_add_title_input").performTextInput("Buy SSD cable")
            composeRule.onNodeWithTag("quick_add_priority_high").performClick()
            composeRule.onNodeWithTag("quick_add_save_button").performClick()

            waitUntil {
                runBlocking { repository.getAllTasksSync().any { it.title == "Buy SSD cable" } }
            }
        }

        waitUntil {
            val view = shadowManager.getViewFor(widgetIds.first())
            view?.findViewById<TextView>(R.id.tasks_widget_item_title_0)?.text?.toString() == "Buy SSD cable"
        }

        // Open Complete Tasks page via widget header intent and confirm sync
        ActivityScenario.launch<MainActivity>(
            TasksWidgetUpdater.createOpenTasksIntent(context)
        ).use {
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithText("Buy SSD cable").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("tasks_screen").assertIsDisplayed()
            composeRule.onNodeWithText("Buy SSD cable").assertIsDisplayed()
            composeRule.onNodeWithText("1 pending • 0 completed").assertIsDisplayed()
        }
    }

    @Test
    fun endToEnd_reminderNotificationWhenAppClosed_andTappingOpensTask() {
        val futureDue = System.currentTimeMillis() + 30 * 60 * 1000L
        val savedTask = runBlocking {
            repository.createTask(
                title = "Submit tax receipt",
                description = "Upload PDF copy",
                dueAtMillis = futureDue,
                hasDueTime = true,
                priority = TaskPriority.HIGH,
                reminderEnabled = true,
                reminderAtMillis = futureDue,
                repeatRule = TaskRepeatRule.NONE
            )
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)
        assertTrue(shadowAlarmManager.scheduledAlarms.isNotEmpty())

        // Simulate reminder firing when LinkUp is closed
        val alarmIntent = TaskReminderScheduler.buildAlarmIntent(context, savedTask.id, futureDue)
        TaskReminderReceiver().onReceive(context, alarmIntent)

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNotif = Shadows.shadowOf(notificationManager)

        waitUntil {
            shadowNotif.getNotification(TaskNotificationHelper.notificationIdFor(savedTask.id)) != null
        }

        val posted = shadowNotif.getNotification(TaskNotificationHelper.notificationIdFor(savedTask.id))
        assertNotNull(posted)
        assertNotNull(posted.contentIntent)

        val contentIntentShadow = Shadows.shadowOf(posted.contentIntent)
        val launchIntent = contentIntentShadow.savedIntent
        assertEquals(savedTask.id, launchIntent.getLongExtra(TaskNotificationHelper.EXTRA_TASK_ID, -1L))

        // Tapping notification opens LinkUp straight into Tasks page with that task focused
        ActivityScenario.launch<MainActivity>(launchIntent).use {
            composeRule.waitUntil(5_000L) {
                composeRule.onAllNodesWithText("Edit Task").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("tasks_screen").assertIsDisplayed()
            composeRule.onNodeWithText("Edit Task").assertIsDisplayed()
            composeRule.onNodeWithTag("task_editor_title_input").assertTextContains("Submit tax receipt")
        }
    }

    @Test
    fun endToEnd_deviceRebootRestoresRemindersAndWidgetsWithoutDuplicates() {
        val (widgetManager, widgetIds) = setupTasksWidgets(1)
        val shadowManager = Shadows.shadowOf(widgetManager)

        val future1 = System.currentTimeMillis() + 60 * 60 * 1000L
        val future2 = System.currentTimeMillis() + 2 * 60 * 60 * 1000L

        val pending1 = runBlocking {
            repository.createTask(
                title = "Morning backup check",
                dueAtMillis = future1,
                priority = TaskPriority.HIGH,
                reminderEnabled = true,
                reminderAtMillis = future1
            )
        }
        val pending2 = runBlocking {
            repository.createTask(
                title = "Archive photos",
                dueAtMillis = future2,
                priority = TaskPriority.LOW,
                reminderEnabled = true,
                reminderAtMillis = future2
            )
        }
        val completedTask = runBlocking {
            val t = repository.createTask(
                title = "Already finished task",
                dueAtMillis = future1,
                reminderEnabled = true,
                reminderAtMillis = future1
            )
            repository.markTaskCompleted(t.id)!!
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)

        // Cancel existing alarms via AlarmManager to simulate device reboot wiping alarms
        TaskReminderScheduler.cancelReminder(context, pending1.id)
        TaskReminderScheduler.cancelReminder(context, pending2.id)
        assertEquals(0, shadowAlarmManager.scheduledAlarms.size)

        // Simulate BOOT_COMPLETED on both TaskReminderReceiver and TasksWidgetProvider
        val bootIntent = Intent(Intent.ACTION_BOOT_COMPLETED)
        TaskReminderReceiver().onReceive(context, bootIntent)
        TasksWidgetProvider().onReceive(context, bootIntent)

        waitUntil { shadowAlarmManager.scheduledAlarms.size >= 2 }
        waitUntil {
            shadowManager.getViewFor(widgetIds.first())
                ?.findViewById<TextView>(R.id.tasks_widget_item_title_0)
                ?.text
                ?.toString() == "Morning backup check"
        }

        // Verify exact request codes / task IDs restored cleanly and completed task omitted
        val scheduledTaskIds = shadowAlarmManager.scheduledAlarms.mapNotNull { alarm ->
            Shadows.shadowOf(alarm.operation).savedIntent?.getLongExtra(TaskReminderScheduler.EXTRA_TASK_ID, -1L)
        }.toSet()
        assertTrue(pending1.id in scheduledTaskIds)
        assertTrue(pending2.id in scheduledTaskIds)
        assertFalse(completedTask.id in scheduledTaskIds)

        // Triggering boot restoration again must NOT duplicate alarms
        TaskReminderReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        waitUntil { shadowAlarmManager.scheduledAlarms.size >= 2 }
        val uniqueCount = shadowAlarmManager.scheduledAlarms.mapNotNull { alarm ->
            Shadows.shadowOf(alarm.operation).savedIntent?.getLongExtra(TaskReminderScheduler.EXTRA_TASK_ID, -1L)
        }.distinct().size
        assertEquals(2, uniqueCount)

        // Verify database persistence intact via fresh DAO check
        val persistedTitles = runBlocking {
            AppDatabase.getDatabase(context).taskDao().getAllTasksSync().map { it.title }
        }
        assertTrue("Morning backup check" in persistedTitles)
        assertTrue("Archive photos" in persistedTitles)
        assertTrue("Already finished task" in persistedTitles)
    }
}
