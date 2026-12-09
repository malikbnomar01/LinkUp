package com.example.tasks

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AppSettings
import com.example.data.local.SettingsRepository
import com.example.data.local.TaskRepository
import com.example.data.local.VaultManager
import com.example.data.model.TaskDateTimeHelper
import com.example.data.model.TaskPriority
import com.example.data.model.TaskRepeatRule
import com.example.ui.theme.LinkUpTheme
import com.example.util.NotificationHelper
import com.example.widget.TasksWidgetUpdater
import kotlinx.coroutines.launch
import java.time.LocalDate

class TaskQuickAddActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val vaultManager = VaultManager(applicationContext)
        val settingsRepo = SettingsRepository(applicationContext, vaultManager)

        setContent {
            val appSettings by settingsRepo.settingsFlow.collectAsState(initial = AppSettings())
            val entitlementVersion by VaultManager.entitlementVersion.collectAsState()
            val isPremiumActive = remember(vaultManager, entitlementVersion) {
                vaultManager.isPremiumActive()
            }

            LinkUpTheme(themeMode = appSettings.themeMode, appSettings = appSettings) {
                if (!isPremiumActive) {
                    QuickAddLockedOverlay(
                        onRenew = {
                            startActivity(TasksWidgetUpdater.createOpenSubscriptionIntent(applicationContext))
                            finish()
                        },
                        onDismiss = { finish() }
                    )
                } else {
                    QuickAddTaskOverlay(
                        onDismiss = { finish() },
                        onSaveTask = { title, description, dueAtMillis, priority, reminderEnabled, repeatRule ->
                            TaskRepository.getInstance(applicationContext).createTask(
                                title = title,
                                description = description,
                                dueAtMillis = dueAtMillis,
                                hasDueTime = true,
                                priority = priority,
                                reminderEnabled = reminderEnabled,
                                reminderAtMillis = if (reminderEnabled) dueAtMillis else null,
                                repeatRule = repeatRule
                            )
                            finish()
                        }
                    )
                }
            }
        }
    }

    companion object {
        const val ACTION_QUICK_ADD_FROM_WIDGET = "com.example.tasks.ACTION_QUICK_ADD_FROM_WIDGET"
    }
}

@Composable
private fun QuickAddLockedOverlay(
    onRenew: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("quick_add_premium_locked_card"),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "LinkUp Pro Expired",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "Renew your LinkUp Pro subscription to add or manage tasks from the home-screen widget.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Close")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = onRenew,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                        modifier = Modifier.testTag("quick_add_renew_button")
                    ) {
                        Text("Renew LinkUp Pro")
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickAddTaskOverlay(
    onDismiss: () -> Unit,
    onSaveTask: suspend (
        title: String,
        description: String,
        dueAtMillis: Long,
        priority: TaskPriority,
        reminderEnabled: Boolean,
        repeatRule: TaskRepeatRule
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var useTomorrow by remember { mutableStateOf(false) }
    var selectedHour by remember { mutableStateOf(18) }
    var selectedMinute by remember { mutableStateOf(0) }
    var useDefaultSoon by remember { mutableStateOf(true) }
    var priority by remember { mutableStateOf(TaskPriority.MEDIUM) }
    var reminderEnabled by remember { mutableStateOf(true) }
    var repeatRule by remember { mutableStateOf(TaskRepeatRule.NONE) }
    var isSaving by remember { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Saved task works regardless; notification posts if granted */ }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("quick_add_task_dialog"),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.TaskAlt,
                            contentDescription = null,
                            tint = Color(0xFF0284C7),
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Quick Add Task",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Task title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_add_title_input")
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_add_description_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !useTomorrow,
                        onClick = { useTomorrow = false },
                        label = { Text("Today") },
                        leadingIcon = {
                            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                    FilterChip(
                        selected = useTomorrow,
                        onClick = {
                            useTomorrow = true
                            useDefaultSoon = false
                        },
                        label = { Text("Tomorrow") }
                    )
                    FilterChip(
                        selected = !useDefaultSoon && selectedHour == 9,
                        onClick = {
                            useDefaultSoon = false
                            selectedHour = 9
                            selectedMinute = 0
                        },
                        label = { Text("9:00 AM") }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TaskPriority.entries.forEach { p ->
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(p.label) },
                            modifier = Modifier.testTag("quick_add_priority_${p.name.lowercase()}")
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
                        Text(
                            text = "Reminder notification",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Switch(
                        checked = reminderEnabled,
                        onCheckedChange = { enabled ->
                            reminderEnabled = enabled
                            if (enabled &&
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !NotificationHelper.hasNotificationPermission(context)
                            ) {
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        enabled = title.isNotBlank() && !isSaving,
                        onClick = {
                            isSaving = true
                            val dueMillis = if (!useTomorrow && useDefaultSoon) {
                                TaskDateTimeHelper.defaultDueAtMillisForToday()
                            } else {
                                val date = if (useTomorrow) LocalDate.now().plusDays(1) else LocalDate.now()
                                TaskDateTimeHelper.combineLocalDateAndTime(date, selectedHour, selectedMinute)
                            }
                            scope.launch {
                                onSaveTask(
                                    title.trim(),
                                    description.trim(),
                                    dueMillis,
                                    priority,
                                    reminderEnabled,
                                    repeatRule
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                        modifier = Modifier.testTag("quick_add_save_button")
                    ) {
                        Text("Add Task")
                    }
                }
            }
        }
    }
}
