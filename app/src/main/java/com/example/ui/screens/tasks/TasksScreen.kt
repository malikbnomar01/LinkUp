package com.example.ui.screens.tasks

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.model.TaskCategoryTab
import com.example.data.model.TaskDateTimeHelper
import com.example.data.model.TaskItem
import com.example.data.model.TaskPriority
import com.example.data.model.TaskRepeatRule
import com.example.share.util.ShareSoundManager
import com.example.ui.screens.toolpages.ToolPageLayout
import com.example.ui.search.UnifiedSearchEmptyState
import com.example.ui.search.UnifiedSearchMatcher
import com.example.ui.theme.DarkPrimaryBackground
import com.example.util.NotificationHelper
import com.example.widget.TasksWidgetPrefs
import com.example.widget.TasksWidgetUpdater
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun TasksScreen(
    tasks: List<TaskItem>,
    onCreateTask: (
        title: String,
        description: String,
        dueAtMillis: Long,
        hasDueTime: Boolean,
        priority: TaskPriority,
        reminderEnabled: Boolean,
        reminderAtMillis: Long?,
        repeatRule: TaskRepeatRule
    ) -> Unit,
    onUpdateTask: (TaskItem) -> Unit,
    onToggleComplete: (TaskItem) -> Unit,
    onDeleteTask: (TaskItem) -> Unit,
    onBack: () -> Unit,
    focusedTaskId: Long? = null,
    onConsumeFocusedTask: () -> Unit = {},
    initialCategory: TaskCategoryTab? = null,
    onConsumeInitialCategory: () -> Unit = {},
    openAddImmediately: Boolean = false,
    onConsumeOpenAdd: () -> Unit = {},
    externalSearchQuery: String = "",
    onClearExternalSearch: () -> Unit = {},
    isPremiumActive: Boolean = true,
    onOpenPremiumPaywall: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val isDark = MaterialTheme.colorScheme.background == DarkPrimaryBackground
    val cardBg = if (isDark) Color(0xFF071426).copy(alpha = 0.94f) else Color(0xFFFFFFFF)
    val tileBg = if (isDark) Color(0xFF0F2038) else Color(0xFFF8FAFC)
    val cardBorder = if (isDark) Color(0xFF142B4E) else Color(0xFFE2E8F0)
    val titleColor = if (isDark) Color.White else Color(0xFF0F172A)
    val subtextColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
    val brandBlue = Color(0xFF0284C7)
    val emerald = Color(0xFF10B981)
    val amber = Color(0xFFF59E0B)
    val dangerRed = Color(0xFFEF4444)

    var selectedCategory by remember { mutableStateOf(initialCategory ?: TaskCategoryTab.ALL) }
    var overdueOnlyFilter by remember { mutableStateOf(false) }
    var showEditorDialog by remember { mutableStateOf(false) }
    var showWidgetSettingsDialog by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<TaskItem?>(null) }
    var highlightedTaskId by remember { mutableStateOf<Long?>(null) }
    var hasNotifPermission by remember {
        mutableStateOf(NotificationHelper.hasNotificationPermission(context))
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    LaunchedEffect(initialCategory) {
        if (initialCategory != null) {
            overdueOnlyFilter = false
            selectedCategory = initialCategory
            onConsumeInitialCategory()
        }
    }

    LaunchedEffect(focusedTaskId, tasks, isPremiumActive) {
        if (!isPremiumActive) return@LaunchedEffect
        val targetId = focusedTaskId ?: return@LaunchedEffect
        val match = tasks.firstOrNull { it.id == targetId }
        if (match != null) {
            highlightedTaskId = match.id
            editingTask = match
            showEditorDialog = true
            onConsumeFocusedTask()
        }
    }

    LaunchedEffect(openAddImmediately, isPremiumActive) {
        if (!isPremiumActive) return@LaunchedEffect
        if (openAddImmediately) {
            editingTask = null
            showEditorDialog = true
            onConsumeOpenAdd()
        }
    }

    LaunchedEffect(isPremiumActive) {
        if (!isPremiumActive) {
            showEditorDialog = false
            showWidgetSettingsDialog = false
            editingTask = null
        }
    }

    val nowMillis = remember(tasks) { System.currentTimeMillis() }
    val summary = remember(tasks, nowMillis) {
        TaskDateTimeHelper.summarize(tasks, nowMillis)
    }

    val filteredTasks = remember(
        tasks,
        selectedCategory,
        overdueOnlyFilter,
        externalSearchQuery,
        nowMillis
    ) {
        val byCategory = TaskDateTimeHelper.filterByCategory(tasks, selectedCategory, nowMillis)
        val byOverdue = if (overdueOnlyFilter) {
            byCategory.filter { TaskDateTimeHelper.isOverdue(it, nowMillis) }
        } else {
            byCategory
        }
        if (externalSearchQuery.isBlank()) {
            byOverdue
        } else {
            byOverdue.filter {
                UnifiedSearchMatcher.matchesAnyField(externalSearchQuery, it.title, it.description)
            }
        }
    }

    ToolPageLayout(
        title = "Tasks",
        icon = Icons.Default.TaskAlt,
        iconBg = brandBlue,
        subtitle = TaskDateTimeHelper.formatTodayHeader(nowMillis),
        onBack = onBack,
        modifier = modifier.testTag("tasks_screen"),
        actions = {
            IconButton(
                enabled = isPremiumActive,
                onClick = {
                    ShareSoundManager.playClick()
                    if (isPremiumActive) showWidgetSettingsDialog = true else onOpenPremiumPaywall()
                },
                modifier = Modifier
                    .size(48.dp)
                    .alpha(if (isPremiumActive) 1f else 0.45f)
                    .testTag("tasks_widget_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = "Widget Settings",
                    tint = brandBlue,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                enabled = isPremiumActive,
                onClick = {
                    ShareSoundManager.playClick()
                    if (isPremiumActive) {
                        editingTask = null
                        showEditorDialog = true
                    } else {
                        onOpenPremiumPaywall()
                    }
                },
                modifier = Modifier
                    .size(48.dp)
                    .alpha(if (isPremiumActive) 1f else 0.45f)
                    .testTag("tasks_add_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (isPremiumActive) brandBlue else amber),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPremiumActive) Icons.Default.Add else Icons.Default.Lock,
                        contentDescription = if (isPremiumActive) "Add Task" else "Premium Locked",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!isPremiumActive) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDark) Color(0xFF2E1A0A) else Color(0xFFFFF7ED)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, amber.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                        .testTag("tasks_premium_locked_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(amber),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_crown),
                                    contentDescription = "Premium Crown",
                                    tint = Color.Black,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Tasks is a Premium Tool",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = titleColor
                                )
                                Text(
                                    text = "Upgrade or renew LinkUp Pro to manage tasks. Saved tasks remain safe.",
                                    fontSize = 11.sp,
                                    color = subtextColor
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onOpenPremiumPaywall,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = amber),
                            modifier = Modifier.testTag("tasks_upgrade_button")
                        ) {
                            Text(
                                text = "Upgrade",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black
                            )
                        }
                    }
                }
            }
            // Summary Header Card (Today's Date + Pending/Completed Counts + Progress)
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = cardBg),
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(cardBorder, cardBorder.copy(alpha = 0.6f))
                    )
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tasks_summary_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = TaskDateTimeHelper.formatTodayHeader(nowMillis),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = titleColor,
                                modifier = Modifier.testTag("tasks_today_date_text")
                            )
                            Text(
                                text = "${summary.pendingCount} pending • ${summary.completedCount} completed",
                                fontSize = 12.sp,
                                color = subtextColor,
                                modifier = Modifier.testTag("tasks_counts_text")
                            )
                        }

                        if (summary.overdueCount > 0) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (overdueOnlyFilter) dangerRed else dangerRed.copy(alpha = 0.14f)
                                    )
                                    .clickable {
                                        ShareSoundManager.playClick()
                                        overdueOnlyFilter = !overdueOnlyFilter
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                    .testTag("tasks_overdue_filter_pill"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = if (overdueOnlyFilter) Color.White else dangerRed,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "${summary.overdueCount} Overdue",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (overdueOnlyFilter) Color.White else dangerRed
                                )
                            }
                        }
                    }

                    LinearProgressIndicator(
                        progress = { summary.completionProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                        color = emerald,
                        trackColor = cardBorder.copy(alpha = 0.6f)
                    )
                }
            }

            if (!hasNotifPermission &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                tasks.any { it.reminderEnabled && !it.isCompleted }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(amber.copy(alpha = 0.14f))
                        .border(0.8.dp, amber.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .clickable {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsOff,
                            contentDescription = null,
                            tint = amber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Allow notifications so scheduled task reminders alert you on time.",
                            fontSize = 11.5.sp,
                            color = titleColor
                        )
                    }
                    Text(
                        text = "Allow",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = brandBlue,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }

            // Category Tabs: All Tasks, Today, Upcoming, Completed
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TaskCategoryTab.entries.forEach { tab ->
                    val isSelected = selectedCategory == tab && !overdueOnlyFilter
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            ShareSoundManager.playClick()
                            overdueOnlyFilter = false
                            selectedCategory = tab
                        },
                        label = {
                            Text(
                                text = tab.label,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = brandBlue,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("tasks_tab_${tab.name.lowercase()}")
                    )
                }
            }

            // Task List
            if (filteredTasks.isEmpty()) {
                if (externalSearchQuery.isNotBlank()) {
                    UnifiedSearchEmptyState(
                        query = externalSearchQuery,
                        onClearSearch = onClearExternalSearch
                    )
                } else {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = cardBg),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.Brush.linearGradient(
                                listOf(cardBorder, cardBorder.copy(alpha = 0.6f))
                            )
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tasks_empty_state")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.TaskAlt,
                                contentDescription = null,
                                tint = brandBlue,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = when {
                                    overdueOnlyFilter -> "No overdue tasks"
                                    selectedCategory == TaskCategoryTab.COMPLETED -> "No completed tasks yet"
                                    selectedCategory == TaskCategoryTab.TODAY -> "Nothing scheduled for today"
                                    selectedCategory == TaskCategoryTab.UPCOMING -> "No upcoming tasks"
                                    else -> "No tasks yet"
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = titleColor
                            )
                            Text(
                                text = "Tap + to create a task with due time, priority, reminders, and repeat rules.",
                                fontSize = 12.sp,
                                color = subtextColor
                            )
                            Button(
                                enabled = isPremiumActive,
                                onClick = {
                                    if (isPremiumActive) {
                                        editingTask = null
                                        showEditorDialog = true
                                    } else {
                                        onOpenPremiumPaywall()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = brandBlue),
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .testTag("tasks_empty_add_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add Task")
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tasks_list"),
                    contentPadding = PaddingValues(bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredTasks, key = { it.id }) { task ->
                        val isOverdue = TaskDateTimeHelper.isOverdue(task, nowMillis)
                        val isHighlighted = highlightedTaskId == task.id
                        TaskCardRow(
                            task = task,
                            isOverdue = isOverdue,
                            isHighlighted = isHighlighted,
                            isInteractive = isPremiumActive,
                            nowMillis = nowMillis,
                            tileBg = tileBg,
                            cardBorder = cardBorder,
                            titleColor = titleColor,
                            subtextColor = subtextColor,
                            brandBlue = brandBlue,
                            emerald = emerald,
                            amber = amber,
                            dangerRed = dangerRed,
                            onToggleComplete = {
                                ShareSoundManager.playClick()
                                if (isPremiumActive) onToggleComplete(task) else onOpenPremiumPaywall()
                            },
                            onClick = {
                                ShareSoundManager.playClick()
                                if (isPremiumActive) {
                                    editingTask = task
                                    showEditorDialog = true
                                } else {
                                    onOpenPremiumPaywall()
                                }
                            },
                            onDelete = {
                                ShareSoundManager.playClick()
                                if (isPremiumActive) onDeleteTask(task) else onOpenPremiumPaywall()
                            }
                        )
                    }
                }
            }
        }
    }

    if (showEditorDialog) {
        TaskEditorDialog(
            initialTask = editingTask,
            onDismiss = {
                showEditorDialog = false
                editingTask = null
            },
            onRequestNotifPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !NotificationHelper.hasNotificationPermission(context)
                ) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onSave = { title, description, dueAtMillis, hasDueTime, priority, reminderEnabled, reminderAtMillis, repeatRule ->
                val current = editingTask
                if (current == null) {
                    onCreateTask(
                        title,
                        description,
                        dueAtMillis,
                        hasDueTime,
                        priority,
                        reminderEnabled,
                        reminderAtMillis,
                        repeatRule
                    )
                } else {
                    onUpdateTask(
                        current.copy(
                            title = title,
                            description = description,
                            dueAtMillis = dueAtMillis,
                            hasDueTime = hasDueTime,
                            priority = priority,
                            reminderEnabled = reminderEnabled,
                            reminderAtMillis = reminderAtMillis,
                            repeatRule = repeatRule
                        )
                    )
                }
                showEditorDialog = false
                editingTask = null
            },
            onDelete = editingTask?.let { target ->
                {
                    onDeleteTask(target)
                    showEditorDialog = false
                    editingTask = null
                }
            }
        )
    }

    if (showWidgetSettingsDialog) {
        val currentConfig = remember { TasksWidgetPrefs.getConfig(context) }
        var taskCount by remember { mutableIntStateOf(currentConfig.taskCount) }
        var showProgressBar by remember { mutableStateOf(currentConfig.showProgressBar) }

        Dialog(
            onDismissRequest = { showWidgetSettingsDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                tonalElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .widthIn(max = 420.dp)
                    .testTag("tasks_widget_settings_dialog")
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Home Widget Settings",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Tasks displayed on home widget",
                        fontSize = 12.5.sp,
                        color = subtextColor
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(3, 4, 5).forEach { count ->
                            FilterChip(
                                selected = taskCount == count,
                                onClick = { taskCount = count },
                                label = { Text("$count tasks") },
                                modifier = Modifier.testTag("tasks_widget_count_$count")
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Show progress bar", fontSize = 13.sp)
                        Switch(
                            checked = showProgressBar,
                            onCheckedChange = { showProgressBar = it },
                            modifier = Modifier.testTag("tasks_widget_show_progress_switch")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showWidgetSettingsDialog = false }) {
                            Text("Cancel")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                TasksWidgetPrefs.setGlobalConfig(context, taskCount, showProgressBar)
                                scope.launch {
                                    TasksWidgetUpdater.updateAllWidgetsSync(context)
                                }
                                showWidgetSettingsDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = brandBlue),
                            modifier = Modifier.testTag("tasks_widget_settings_save")
                        ) {
                            Text("Save")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskCardRow(
    task: TaskItem,
    isOverdue: Boolean,
    isHighlighted: Boolean,
    isInteractive: Boolean,
    nowMillis: Long,
    tileBg: Color,
    cardBorder: Color,
    titleColor: Color,
    subtextColor: Color,
    brandBlue: Color,
    emerald: Color,
    amber: Color,
    dangerRed: Color,
    onToggleComplete: () -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val priorityColor = when (task.priority) {
        TaskPriority.HIGH -> dangerRed
        TaskPriority.MEDIUM -> amber
        TaskPriority.LOW -> emerald
    }
    val borderColor by animateColorAsState(
        targetValue = when {
            isHighlighted -> brandBlue
            isOverdue -> dangerRed.copy(alpha = 0.65f)
            else -> cardBorder
        },
        label = "task_card_border"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(tileBg)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .alpha(if (isInteractive) 1f else 0.65f)
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .testTag("task_item_card_${task.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            enabled = isInteractive,
            onClick = onToggleComplete,
            modifier = Modifier
                .size(48.dp)
                .testTag("task_checkbox_${task.id}")
        ) {
            Icon(
                imageVector = if (task.isCompleted) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                contentDescription = if (task.isCompleted) "Mark task incomplete" else "Mark task complete",
                tint = if (task.isCompleted) emerald else brandBlue,
                modifier = Modifier.size(24.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = task.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (task.isCompleted) subtextColor else titleColor,
                    textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(priorityColor.copy(alpha = 0.16f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = task.priority.label,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = priorityColor
                    )
                }

                if (isOverdue) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(dangerRed.copy(alpha = 0.16f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                            .testTag("task_overdue_badge_${task.id}")
                    ) {
                        Text(
                            text = "Overdue",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = dangerRed
                        )
                    }
                }
            }

            if (task.description.isNotBlank()) {
                Text(
                    text = task.description,
                    fontSize = 12.sp,
                    color = subtextColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = if (isOverdue) dangerRed else subtextColor,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = TaskDateTimeHelper.formatDueSummary(task, nowMillis),
                        fontSize = 11.sp,
                        color = if (isOverdue) dangerRed else subtextColor,
                        fontWeight = if (isOverdue) FontWeight.SemiBold else FontWeight.Normal
                    )
                }

                if (task.reminderEnabled) {
                    Icon(
                        imageVector = Icons.Default.NotificationsActive,
                        contentDescription = "Reminder active",
                        tint = brandBlue,
                        modifier = Modifier.size(13.dp)
                    )
                }

                if (task.repeatRule != TaskRepeatRule.NONE) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Repeat,
                            contentDescription = "Repeating",
                            tint = brandBlue,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = task.repeatRule.label,
                            fontSize = 10.5.sp,
                            color = brandBlue
                        )
                    }
                }
            }
        }

        IconButton(
            enabled = isInteractive,
            onClick = onDelete,
            modifier = Modifier
                .size(48.dp)
                .testTag("task_delete_${task.id}")
        ) {
            Icon(
                imageVector = Icons.Default.DeleteOutline,
                contentDescription = "Delete Task",
                tint = subtextColor,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun TaskEditorDialog(
    initialTask: TaskItem? = null,
    onDismiss: () -> Unit,
    onRequestNotifPermission: () -> Unit = {},
    onSave: (
        title: String,
        description: String,
        dueAtMillis: Long,
        hasDueTime: Boolean,
        priority: TaskPriority,
        reminderEnabled: Boolean,
        reminderAtMillis: Long?,
        repeatRule: TaskRepeatRule
    ) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val zoneId = remember { ZoneId.systemDefault() }
    val initialDue = remember(initialTask) {
        val millis = initialTask?.dueAtMillis ?: TaskDateTimeHelper.defaultDueAtMillisForToday()
        Instant.ofEpochMilli(millis).atZone(zoneId)
    }

    var title by remember(initialTask) { mutableStateOf(initialTask?.title.orEmpty()) }
    var description by remember(initialTask) { mutableStateOf(initialTask?.description.orEmpty()) }
    var selectedDate by remember(initialTask) { mutableStateOf(initialDue.toLocalDate()) }
    var selectedHour by remember(initialTask) { mutableIntStateOf(initialDue.hour) }
    var selectedMinute by remember(initialTask) { mutableIntStateOf(initialDue.minute) }
    var hasDueTime by remember(initialTask) { mutableStateOf(initialTask?.hasDueTime ?: true) }
    var priority by remember(initialTask) { mutableStateOf(initialTask?.priority ?: TaskPriority.MEDIUM) }
    var reminderEnabled by remember(initialTask) { mutableStateOf(initialTask?.reminderEnabled ?: false) }
    var repeatRule by remember(initialTask) { mutableStateOf(initialTask?.repeatRule ?: TaskRepeatRule.NONE) }

    val dateFormatter = remember { DateTimeFormatter.ofPattern("EEE, MMM d, yyyy") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 520.dp)
                .heightIn(max = 640.dp)
                .testTag("task_editor_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (initialTask == null) "New Task" else "Edit Task",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_editor_title_input")
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_editor_desc_input")
                )

                Text("Due Date", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val today = LocalDate.now()
                    FilterChip(
                        selected = selectedDate == today,
                        onClick = { selectedDate = today },
                        label = { Text("Today") }
                    )
                    FilterChip(
                        selected = selectedDate == today.plusDays(1),
                        onClick = { selectedDate = today.plusDays(1) },
                        label = { Text("Tomorrow") }
                    )
                    FilterChip(
                        selected = selectedDate == today.plusWeeks(1),
                        onClick = { selectedDate = today.plusWeeks(1) },
                        label = { Text("Next Week") }
                    )
                    OutlinedButton(
                        onClick = {
                            DatePickerDialog(
                                context,
                                { _, year, month, dayOfMonth ->
                                    selectedDate = LocalDate.of(year, month + 1, dayOfMonth)
                                },
                                selectedDate.year,
                                selectedDate.monthValue - 1,
                                selectedDate.dayOfMonth
                            ).show()
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(selectedDate.format(dateFormatter), fontSize = 11.sp)
                    }
                }

                Text("Time", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = !hasDueTime,
                        onClick = { hasDueTime = false },
                        label = { Text("Anytime") }
                    )
                    FilterChip(
                        selected = hasDueTime && selectedHour == 9 && selectedMinute == 0,
                        onClick = {
                            hasDueTime = true
                            selectedHour = 9
                            selectedMinute = 0
                        },
                        label = { Text("9:00 AM") }
                    )
                    FilterChip(
                        selected = hasDueTime && selectedHour == 14 && selectedMinute == 0,
                        onClick = {
                            hasDueTime = true
                            selectedHour = 14
                            selectedMinute = 0
                        },
                        label = { Text("2:00 PM") }
                    )
                    FilterChip(
                        selected = hasDueTime && selectedHour == 18 && selectedMinute == 0,
                        onClick = {
                            hasDueTime = true
                            selectedHour = 18
                            selectedMinute = 0
                        },
                        label = { Text("6:00 PM") }
                    )
                    OutlinedButton(
                        onClick = {
                            TimePickerDialog(
                                context,
                                { _, hourOfDay, minute ->
                                    hasDueTime = true
                                    selectedHour = hourOfDay
                                    selectedMinute = minute
                                },
                                selectedHour,
                                selectedMinute,
                                false
                            ).show()
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            if (hasDueTime) {
                                val h12 = if (selectedHour % 12 == 0) 12 else selectedHour % 12
                                val amPm = if (selectedHour < 12) "AM" else "PM"
                                String.format("%d:%02d %s", h12, selectedMinute, amPm)
                            } else {
                                "Pick Time"
                            },
                            fontSize = 11.sp
                        )
                    }
                }

                Text("Priority", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TaskPriority.entries.forEach { p ->
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(p.label) },
                            modifier = Modifier.testTag("task_priority_${p.name.lowercase()}")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = Color(0xFF0284C7),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Reminder notification", fontSize = 13.sp)
                    }
                    Switch(
                        checked = reminderEnabled,
                        onCheckedChange = { enabled ->
                            reminderEnabled = enabled
                            if (enabled) {
                                onRequestNotifPermission()
                            }
                        },
                        modifier = Modifier.testTag("task_editor_reminder_switch")
                    )
                }

                Text("Repeat", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TaskRepeatRule.entries.forEach { rule ->
                        FilterChip(
                            selected = repeatRule == rule,
                            onClick = { repeatRule = rule },
                            label = { Text(rule.label, fontSize = 11.5.sp) },
                            modifier = Modifier.testTag("task_repeat_${rule.name.lowercase()}")
                        )
                    }
                }

                if (onDelete != null) {
                    TextButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFEF4444)),
                        modifier = Modifier.testTag("task_editor_delete_button")
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Delete Task")
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    enabled = title.isNotBlank(),
                    onClick = {
                        val effectiveHour = if (hasDueTime) selectedHour else 23
                        val effectiveMinute = if (hasDueTime) selectedMinute else 59
                        val dueAtMillis = TaskDateTimeHelper.combineLocalDateAndTime(
                            date = selectedDate,
                            hour = effectiveHour,
                            minute = effectiveMinute,
                            zoneId = zoneId
                        )
                        val reminderMillis = if (reminderEnabled) {
                            if (hasDueTime) {
                                dueAtMillis
                            } else {
                                TaskDateTimeHelper.combineLocalDateAndTime(selectedDate, 9, 0, zoneId)
                            }
                        } else {
                            null
                        }
                        onSave(
                            title.trim(),
                            description.trim(),
                            dueAtMillis,
                            hasDueTime,
                            priority,
                            reminderEnabled,
                            reminderMillis,
                            repeatRule
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                    modifier = Modifier.testTag("task_editor_save_button")
                ) {
                    Text(if (initialTask == null) "Create Task" else "Save Changes")
                }
            }
        }
        }
    }
}
