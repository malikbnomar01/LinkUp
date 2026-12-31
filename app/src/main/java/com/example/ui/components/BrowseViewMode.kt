package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class BrowseViewMode(val label: String) {
    LIST("List View"),
    ICON("Icon View")
}

/**
 * Browsing page identifiers kept for API compatibility across LinkUp screens.
 * All browsing pages share a single persisted view mode.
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

    @Suppress("UNUSED_PARAMETER")
    fun defaultModeFor(pageKey: String): BrowseViewMode = BrowseViewMode.LIST
}

/**
 * Lightweight, thread-safe shared view mode store backed by SharedPreferences.
 * One single persisted display mode is shared across all LinkUp file and folder
 * browsing pages so toggling on any screen updates every other screen immediately.
 */
class BrowseViewModeStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val sharedFlow = MutableStateFlow(readPersistedMode())

    fun sharedModeFlow(): StateFlow<BrowseViewMode> = sharedFlow.asStateFlow()

    fun getSharedMode(): BrowseViewMode = sharedFlow.value

    fun setSharedMode(mode: BrowseViewMode) {
        sharedFlow.value = mode
        prefs.edit().putString(KEY_SHARED_VIEW_MODE, mode.name).apply()
    }

    fun toggleSharedMode(): BrowseViewMode {
        val next = if (sharedFlow.value == BrowseViewMode.ICON) {
            BrowseViewMode.LIST
        } else {
            BrowseViewMode.ICON
        }
        setSharedMode(next)
        return next
    }

    @Suppress("UNUSED_PARAMETER")
    fun modeFlow(
        pageKey: String,
        defaultMode: BrowseViewMode = BrowseViewMode.LIST
    ): StateFlow<BrowseViewMode> = sharedFlow.asStateFlow()

    @Suppress("UNUSED_PARAMETER")
    fun getMode(
        pageKey: String,
        defaultMode: BrowseViewMode = BrowseViewMode.LIST
    ): BrowseViewMode = sharedFlow.value

    @Suppress("UNUSED_PARAMETER")
    fun setMode(pageKey: String, mode: BrowseViewMode) {
        setSharedMode(mode)
    }

    fun clearAllForTesting() {
        prefs.edit().clear().commit()
        sharedFlow.value = BrowseViewMode.LIST
    }

    private fun readPersistedMode(): BrowseViewMode {
        val raw = prefs.getString(KEY_SHARED_VIEW_MODE, null) ?: return BrowseViewMode.LIST
        return runCatching { BrowseViewMode.valueOf(raw) }.getOrDefault(BrowseViewMode.LIST)
    }

    companion object {
        internal const val PREFS_NAME = "linkup_view_modes"
        internal const val KEY_SHARED_VIEW_MODE = "shared_view_mode"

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

        /** Drops only the in-memory singleton so tests can verify disk reload across app restarts. */
        fun resetInstanceOnlyForTesting() {
            synchronized(this) {
                instance = null
            }
        }
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun rememberBrowseViewMode(
    pageKey: String,
    defaultMode: BrowseViewMode = BrowseViewMode.LIST
): Pair<BrowseViewMode, (BrowseViewMode) -> Unit> {
    val context = LocalContext.current
    val store = remember(context) { BrowseViewModeStore.getInstance(context) }
    val currentMode by store.sharedModeFlow().collectAsState()
    val setMode: (BrowseViewMode) -> Unit = remember(store) {
        { mode -> store.setSharedMode(mode) }
    }
    return currentMode to setMode
}

/**
 * Small, unobtrusive universal View Mode toggle button for LinkUp toolbars.
 * Single tap immediately switches between List View and Icon/Grid View without
 * opening any menu, popup, or dialog.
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
    val nextMode = if (currentMode == BrowseViewMode.ICON) {
        BrowseViewMode.LIST
    } else {
        BrowseViewMode.ICON
    }

    IconButton(
        onClick = { onSelectMode(nextMode) },
        modifier = modifier
            .size(48.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = if (currentMode == BrowseViewMode.ICON) {
                Icons.Default.GridView
            } else {
                Icons.AutoMirrored.Filled.ViewList
            },
            contentDescription = "Switch to ${nextMode.label}",
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

fun responsiveIconGridColumns(maxWidthDp: Float): Int = when {
    maxWidthDp >= 840f -> 5
    maxWidthDp >= 600f -> 4
    else -> 3
}
