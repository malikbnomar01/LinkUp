package com.example.ui.navigation

import androidx.compose.runtime.Immutable
import com.example.ui.screens.settings.SettingsSubPage

/**
 * The five top-level LinkUp sections that display the bottom navigation bar.
 */
enum class MainNavDestination(val tabIndex: Int) {
    EXPLORE(0),
    FILES(1),
    HOME(2),
    TOOLS(3),
    SETTINGS(4);

    companion object {
        fun fromTabIndex(index: Int): MainNavDestination? =
            entries.firstOrNull { it.tabIndex == index }
    }
}

/**
 * Single centralized navigation & chrome-visibility state for LinkUp.
 *
 * The bottom navigation bar is visible ONLY when the user is on one of the five
 * primary sections (Explore, Files, Home, Tools, or Settings root) with no active
 * secondary route, Settings submenu, media player, reader, or full-screen overlay.
 */
@Immutable
data class LinkUpNavigationState(
    val selectedTab: Int = MainNavDestination.HOME.tabIndex,
    val secondaryRouteStack: List<String> = emptyList(),
    val settingsSubPage: SettingsSubPage? = null,
    val isDocumentReaderOpen: Boolean = false,
    val isVideoPlayerOpen: Boolean = false,
    val isMusicFullPlayerOpen: Boolean = false,
    val isImageViewerOpen: Boolean = false,
    val isNotificationCenterOpen: Boolean = false,
    val isProfileOverlayOpen: Boolean = false,
    val isVaultDialogOpen: Boolean = false,
    val isAppLocked: Boolean = false,
    val isNoteEditorFullScreen: Boolean = false
) {
    val activeToolId: String?
        get() = secondaryRouteStack.lastOrNull()

    val isSettingsInSubPage: Boolean
        get() = selectedTab == MainNavDestination.SETTINGS.tabIndex && settingsSubPage != null

    val isMainDestination: Boolean
        get() = MainNavDestination.fromTabIndex(selectedTab) != null &&
            activeToolId == null &&
            !isSettingsInSubPage &&
            !isDocumentReaderOpen &&
            !isVideoPlayerOpen &&
            !isMusicFullPlayerOpen &&
            !isImageViewerOpen &&
            !isNotificationCenterOpen &&
            !isProfileOverlayOpen &&
            !isVaultDialogOpen &&
            !isAppLocked &&
            !isNoteEditorFullScreen

    val shouldShowBottomNav: Boolean
        get() = isMainDestination

    val shouldShowTopBarAndFooter: Boolean
        get() = !isDocumentReaderOpen && !isVideoPlayerOpen && !isNoteEditorFullScreen
}
