package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import com.example.data.model.ExploreActivityRecord
import com.example.data.model.ExploreShortcutConfig
import org.json.JSONArray
import org.json.JSONObject

class ExploreRepository(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("linkup_explore_prefs", Context.MODE_PRIVATE)

    // All possible tools that can be added to My Shortcuts
    val allAvailableShortcuts: List<ExploreShortcutConfig> = listOf(
        ExploreShortcutConfig("storage_analyzer", "Storage\nAnalyzer", "storage_analyzer", false, "PIE", 0xFF10B981),
        ExploreShortcutConfig("compress_zip", "ZIP\nArchive", "compress_zip", false, "ARCHIVE", 0xFFF59E0B),
        ExploreShortcutConfig("private_vault", "Private\nVault", "private_vault", true, "LOCK", 0xFF0284C7),
        ExploreShortcutConfig("pdf_converter", "PDF\nConverter", "premium_converter", true, "DOC", 0xFFF43F5E),
        ExploreShortcutConfig("batch_rename", "Batch\nRename", "batch_file_studio", false, "EDIT", 0xFF8B5CF6),
        ExploreShortcutConfig("secure_sharing", "Secure\nSharing", "linkup_share", false, "SHARE", 0xFF06B6D4),
        ExploreShortcutConfig("block_note", "Block\nNote", "block_note", true, "NOTE", 0xFF3B82F6),
        ExploreShortcutConfig("image_studio", "Image\nStudio", "image_studio", false, "IMAGE", 0xFFEC4899),
        ExploreShortcutConfig("ai_file_assistant", "AI File\nAssistant", "ai_file_assistant", true, "AI", 0xFF6366F1)
    )

    // Get current shortcuts (default: Analyzer, ZIP, Vault)
    fun getSavedShortcuts(): List<ExploreShortcutConfig> {
        val raw = prefs.getString(KEY_SHORTCUTS, null) ?: return listOf(
            allAvailableShortcuts.first { it.id == "storage_analyzer" },
            allAvailableShortcuts.first { it.id == "compress_zip" },
            allAvailableShortcuts.first { it.id == "private_vault" }
        )
        return try {
            val jsonArr = JSONArray(raw)
            val ids = mutableListOf<String>()
            for (i in 0 until jsonArr.length()) {
                ids.add(jsonArr.getString(i))
            }
            val mapped = ids.mapNotNull { id -> allAvailableShortcuts.find { it.id == id } }
            if (mapped.isEmpty()) {
                listOf(
                    allAvailableShortcuts.first { it.id == "storage_analyzer" },
                    allAvailableShortcuts.first { it.id == "compress_zip" },
                    allAvailableShortcuts.first { it.id == "private_vault" }
                )
            } else mapped
        } catch (e: Exception) {
            listOf(
                allAvailableShortcuts.first { it.id == "storage_analyzer" },
                allAvailableShortcuts.first { it.id == "compress_zip" },
                allAvailableShortcuts.first { it.id == "private_vault" }
            )
        }
    }

    fun saveShortcuts(shortcuts: List<ExploreShortcutConfig>) {
        val jsonArr = JSONArray()
        shortcuts.forEach { jsonArr.put(it.id) }
        prefs.edit().putString(KEY_SHORTCUTS, jsonArr.toString()).apply()
    }

    // Recent Activity Management
    fun getActivities(isPremiumActive: Boolean): List<ExploreActivityRecord> {
        val now = System.currentTimeMillis()
        val oneDayMillis = 24 * 60 * 60 * 1000L
        val sevenDaysMillis = 7 * oneDayMillis

        val defaultList = listOf(
            ExploreActivityRecord(
                id = "act_1",
                action = "File renamed",
                fileName = "Project.pdf",
                filePath = "/storage/emulated/0/Documents/Project.pdf",
                timestampMillis = now - (35 * 60 * 1000L), // Today, 35m ago
                isSuccess = true,
                iconType = "DOC",
                fileSizeFormatted = "2.4 MB",
                description = "Renamed from draft_v1.pdf to Project.pdf"
            ),
            ExploreActivityRecord(
                id = "act_2",
                action = "File shared",
                fileName = "Photo.jpg",
                filePath = "/storage/emulated/0/DCIM/Camera/Photo.jpg",
                timestampMillis = now - (2 * 60 * 60 * 1000L), // Today, 2h ago
                isSuccess = true,
                iconType = "IMAGE",
                fileSizeFormatted = "4.8 MB",
                description = "Transferred via LinkUp Share Nearby"
            ),
            ExploreActivityRecord(
                id = "act_3",
                action = "Archive created",
                fileName = "Backup.zip",
                filePath = "/storage/emulated/0/Download/Backup.zip",
                timestampMillis = now - (22 * 60 * 60 * 1000L), // Yesterday
                isSuccess = true,
                iconType = "ARCHIVE",
                fileSizeFormatted = "18.2 MB",
                description = "Compressed 14 files into ZIP archive"
            ),
            ExploreActivityRecord(
                id = "act_4",
                action = "PDF converted",
                fileName = "Contract_Final.docx",
                filePath = "/storage/emulated/0/Documents/Contract_Final.docx",
                timestampMillis = now - (2 * oneDayMillis), // 2 days ago
                isSuccess = true,
                iconType = "DOC",
                fileSizeFormatted = "1.1 MB",
                description = "Converted PDF document to editable Word docx"
            ),
            ExploreActivityRecord(
                id = "act_5",
                action = "Vault import",
                fileName = "Tax_Return_2025.pdf",
                filePath = "/storage/emulated/0/Vault/Tax_Return_2025.pdf.enc",
                timestampMillis = now - (3 * oneDayMillis), // 3 days ago
                isSuccess = true,
                iconType = "VAULT",
                fileSizeFormatted = "3.6 MB",
                description = "Encrypted with AES-256-GCM in Private Vault"
            ),
            ExploreActivityRecord(
                id = "act_6",
                action = "Network sync failed",
                fileName = "Project_Video_Raw.mov",
                filePath = "/storage/emulated/0/Videos/Project_Video_Raw.mov",
                timestampMillis = now - (4 * oneDayMillis), // 4 days ago
                isSuccess = false,
                iconType = "VIDEO",
                fileSizeFormatted = "142 MB",
                description = "Sync interrupted due to timeout"
            )
        )

        // Read stored custom activities if any
        val raw = prefs.getString(KEY_ACTIVITIES, null)
        val combined = if (raw != null) {
            try {
                val jsonArr = JSONArray(raw)
                val stored = mutableListOf<ExploreActivityRecord>()
                for (i in 0 until jsonArr.length()) {
                    val obj = jsonArr.getJSONObject(i)
                    stored.add(
                        ExploreActivityRecord(
                            id = obj.getString("id"),
                            action = obj.getString("action"),
                            fileName = obj.getString("fileName"),
                            filePath = obj.getString("filePath"),
                            timestampMillis = obj.getLong("timestampMillis"),
                            isSuccess = obj.getBoolean("isSuccess"),
                            iconType = obj.getString("iconType"),
                            fileSizeFormatted = obj.optString("fileSizeFormatted", "1.0 MB"),
                            description = obj.optString("description", "")
                        )
                    )
                }
                (stored + defaultList).distinctBy { it.id }
            } catch (e: Exception) {
                defaultList
            }
        } else {
            defaultList
        }

        // Apply history limits:
        // Free & Expired: 24 hours
        // Premium: 7 days
        return if (isPremiumActive) {
            combined.filter { now - it.timestampMillis <= sevenDaysMillis }
        } else {
            combined.filter { now - it.timestampMillis <= oneDayMillis }
        }
    }

    fun getAllActivitiesUnfiltered(): List<ExploreActivityRecord> {
        return getActivities(isPremiumActive = true)
    }

    fun recordActivity(activity: ExploreActivityRecord) {
        val current = getAllActivitiesUnfiltered().toMutableList()
        current.add(0, activity)
        val jsonArr = JSONArray()
        current.take(30).forEach { item ->
            val obj = JSONObject().apply {
                put("id", item.id)
                put("action", item.action)
                put("fileName", item.fileName)
                put("filePath", item.filePath)
                put("timestampMillis", item.timestampMillis)
                put("isSuccess", item.isSuccess)
                put("iconType", item.iconType)
                put("fileSizeFormatted", item.fileSizeFormatted)
                put("description", item.description)
            }
            jsonArr.put(obj)
        }
        prefs.edit().putString(KEY_ACTIVITIES, jsonArr.toString()).apply()
    }

    companion object {
        private const val KEY_SHORTCUTS = "explore_saved_shortcuts_json"
        private const val KEY_ACTIVITIES = "explore_recent_activities_json"
    }
}
