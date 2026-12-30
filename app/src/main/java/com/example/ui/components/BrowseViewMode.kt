package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

enum class BrowseViewMode(val label: String) {
    LIST("List View"),
    ICON("Icon View")
}

/**
 * Unique persistence keys for every browsing page in LinkUp.
 * Each page stores and restores its own preferred view mode independently.
 */
object BrowseViewModePage {
    const val LOCAL_STORAGE = "local_storage"
    const val SD_CARD = "sd_card"
    const val GOOGLE_DRIVE = "google_drive"
    const val CLOUD_STORAGE = "cloud_storage"
    const val IMAGES = "images"
    const val VIDEOS = "videos"
    const val MUSIC = "music"
    const val DOCUMENTS = "documents"
    const val DOWNLOADS = "downloads"
    const val FAVORITES = "favorites"
    const val RECENT_FILES = "recent_files"
    const val HIDDEN_ITEMS = "hidden_items"
    const val CRYPTED = "crypted"
    const val LINKUP_SHARE = "linkup_share"
    const val REMOTE_SHARE = "remote_share"
    const val APPLICATIONS = "applications"
    const val TRASH = "trash"
    const val CLEANER_CATEGORY = "cleaner_category"

    fun defaultModeFor(pageKey: String): BrowseViewMode = when (pageKey) {
        IMAGES -> BrowseViewMode.ICON
        else -> BrowseViewMode.LIST
    }
}

/**
 * Lightweight, thread-safe per-page view mode store backed by SharedPreferences.
 * Changes take effect immediately in memory without rescanning storage or affecting other pages.
 */
class BrowseViewModeStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val flows = ConcurrentHashMap<String, MutableStateFlow<BrowseViewMode>>()

    fun modeFlow(
        pageKey: String,
        defaultMode: BrowseViewMode = BrowseViewModePage.defaultModeFor(pageKey)
    ): StateFlow<BrowseViewMode> {
        return flows.getOrPut(pageKey) {
            MutableStateFlow(readPersistedMode(pageKey, defaultMode))
        }.asStateFlow()
    }

    fun getMode(
        pageKey: String,
        defaultMode: BrowseViewMode = BrowseViewModePage.defaultModeFor(pageKey)
    ): BrowseViewMode {
        return flows[pageKey]?.value ?: readPersistedMode(pageKey, defaultMode)
    }

    fun setMode(pageKey: String, mode: BrowseViewMode) {
        flows.getOrPut(pageKey) { MutableStateFlow(mode) }.value = mode
        prefs.edit().putString(keyFor(pageKey), mode.name).apply()
    }

    fun clearAllForTesting() {
        prefs.edit().clear().commit()
        flows.clear()
    }

    private fun readPersistedMode(pageKey: String, defaultMode: BrowseViewMode): BrowseViewMode {
        val raw = prefs.getString(keyFor(pageKey), null) ?: return defaultMode
        return runCatching { BrowseViewMode.valueOf(raw) }.getOrDefault(defaultMode)
    }

    private fun keyFor(pageKey: String): String = "view_mode_$pageKey"

    companion object {
        private const val PREFS_NAME = "linkup_view_modes"

        @Volatile
        private var instance: BrowseViewModeStore? = null

        fun getInstance(context: Context): BrowseViewModeStore {
            return instance ?: synchronized(this) {
                instance ?: BrowseViewModeStore(context.applicationContext).also { instance = it }
            }
        }

        fun resetForTesting() {
            synchronized(this) {
                instance?.clearAllForTesting()
                instance = null
            }
        }
    }
}

@Composable
fun rememberBrowseViewMode(
    pageKey: String,
    defaultMode: BrowseViewMode = BrowseViewModePage.defaultModeFor(pageKey)
): Pair<BrowseViewMode, (BrowseViewMode) -> Unit> {
    val context = LocalContext.current
    val store = remember(context) { BrowseViewModeStore.getInstance(context) }
    val flow = remember(store, pageKey, defaultMode) { store.modeFlow(pageKey, defaultMode) }
    val currentMode by flow.collectAsState()
    val setMode: (BrowseViewMode) -> Unit = remember(store, pageKey) {
        { mode -> store.setMode(pageKey, mode) }
    }
    return currentMode to setMode
}

/**
 * Small, unobtrusive universal View Mode icon button for LinkUp toolbars.
 * Tapping opens a compact dropdown menu with:
 *   1. List View
 *   2. Icon View
 */
@Composable
fun ViewModeSwitchButton(
    currentMode: BrowseViewMode,
    onSelectMode: (BrowseViewMode) -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    iconSize: Dp = 20.dp,
    testTag: String = "view_mode_switch_button"
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier
                .size(48.dp)
                .testTag(testTag)
        ) {
            Icon(
                imageVector = if (currentMode == BrowseViewMode.ICON) {
                    Icons.Default.GridView
                } else {
                    Icons.AutoMirrored.Filled.ViewList
                },
                contentDescription = "Change view mode (${currentMode.label})",
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.testTag("${testTag}_menu")
        ) {
            ViewModeMenuRow(
                label = "List View",
                icon = Icons.AutoMirrored.Filled.ViewList,
                selected = currentMode == BrowseViewMode.LIST,
                testTag = "view_mode_option_list",
                onClick = {
                    expanded = false
                    onSelectMode(BrowseViewMode.LIST)
                }
            )
            ViewModeMenuRow(
                label = "Icon View",
                icon = Icons.Default.GridView,
                selected = currentMode == BrowseViewMode.ICON,
                testTag = "view_mode_option_icon",
                onClick = {
                    expanded = false
                    onSelectMode(BrowseViewMode.ICON)
                }
            )
        }
    }
}

@Composable
private fun ViewModeMenuRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val activeColor = MaterialTheme.colorScheme.primary
    DropdownMenuItem(
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = if (selected) activeColor else MaterialTheme.colorScheme.onSurface
                )
                if (selected) {
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = activeColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        },
        onClick = onClick,
        modifier = Modifier.testTag(testTag)
    )
}

fun responsiveIconGridColumns(maxWidthDp: Float): Int = when {
    maxWidthDp >= 840f -> 5
    maxWidthDp >= 600f -> 4
    else -> 3
}
