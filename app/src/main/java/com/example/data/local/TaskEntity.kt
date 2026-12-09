package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.TaskItem
import com.example.data.model.TaskPriority
import com.example.data.model.TaskRepeatRule

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val description: String = "",
    val dueAtMillis: Long,
    val hasDueTime: Boolean = true,
    val priority: String = TaskPriority.MEDIUM.name,
    val isCompleted: Boolean = false,
    val completedAtMillis: Long? = null,
    val reminderEnabled: Boolean = false,
    val reminderAtMillis: Long? = null,
    val lastNotifiedTriggerMillis: Long? = null,
    val repeatRule: String = TaskRepeatRule.NONE.name,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    fun toTaskItem(): TaskItem {
        return TaskItem(
            id = id,
            title = title,
            description = description,
            dueAtMillis = dueAtMillis,
            hasDueTime = hasDueTime,
            priority = TaskPriority.fromRaw(priority),
            isCompleted = isCompleted,
            completedAtMillis = completedAtMillis,
            reminderEnabled = reminderEnabled,
            reminderAtMillis = reminderAtMillis,
            lastNotifiedTriggerMillis = lastNotifiedTriggerMillis,
            repeatRule = TaskRepeatRule.fromRaw(repeatRule),
            createdAtMillis = createdAtMillis,
            updatedAtMillis = updatedAtMillis
        )
    }

    companion object {
        fun fromTaskItem(item: TaskItem): TaskEntity {
            return TaskEntity(
                id = item.id,
                title = item.title,
                description = item.description,
                dueAtMillis = item.dueAtMillis,
                hasDueTime = item.hasDueTime,
                priority = item.priority.name,
                isCompleted = item.isCompleted,
                completedAtMillis = item.completedAtMillis,
                reminderEnabled = item.reminderEnabled,
                reminderAtMillis = item.reminderAtMillis,
                lastNotifiedTriggerMillis = item.lastNotifiedTriggerMillis,
                repeatRule = item.repeatRule.name,
                createdAtMillis = item.createdAtMillis,
                updatedAtMillis = item.updatedAtMillis
            )
        }
    }
}
