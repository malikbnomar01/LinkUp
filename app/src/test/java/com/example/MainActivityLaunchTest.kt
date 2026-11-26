package com.example

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34, 36])
class MainActivityLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivityLaunchesRendersHomeAndNavigatesAllTabs() {
        val activity = composeRule.activity
        assertNotNull(activity)

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_screen").assertExists()

        composeRule.onNodeWithTag("nav_tab_files").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_tab_tools").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_tab_settings").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_tab_explore").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_tab_home").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun settingsSubpagesIncludingNotificationsAndLanguageOpenCleanly() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_tab_settings").performClick()
        composeRule.waitForIdle()

        // Open Notifications (uses rememberLauncherForActivityResult inside localized theme)
        composeRule.onNodeWithTag("setting_row_notifications").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Allow Push Notifications").assertExists()

        // Go back to Settings hub via system back
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        // Open Language & Region
        composeRule.onNodeWithTag("setting_row_language").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Español (España)").performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun homeSevenShortcutsOpenDedicatedPagesHideBottomNavAndRestoreOnBack() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_screen").assertExists()

        // Home screen has the 7-shortcut grid and Storage overview cards
        composeRule.onNodeWithTag("home_screen")
            .performScrollToNode(hasTestTag("quick_access_grid"))
        composeRule.onNodeWithTag("quick_access_grid").assertExists()

        val shortcutAssertions = listOf(
            "quick_access_quick_music" to "music_main_screen",
            "quick_access_quick_videos" to "videos_hub_screen",
            "quick_access_quick_photos" to "gallery_screen",
            "quick_access_quick_documents" to "documents_screen",
            "quick_access_quick_downloads" to "downloads_screen",
            "quick_access_quick_favorite" to "favorites_screen",
            "quick_access_quick_cloud_storage" to "cloud_empty_accounts_card"
        )

        shortcutAssertions.forEach { (shortcutTag, screenTag) ->
            composeRule.onNodeWithTag("home_screen")
                .performScrollToNode(hasTestTag("quick_access_grid"))
            composeRule.onNodeWithTag(shortcutTag).performClick()
            composeRule.waitForIdle()

            // Dedicated screen opens and bottom navigation bar is hidden
            composeRule.onNodeWithTag(screenTag).assertExists()
            assertTrue(
                "Bottom nav bar must be hidden on $screenTag",
                composeRule.onAllNodesWithTag("nav_tab_home").fetchSemanticsNodes().isEmpty()
            )
            assertTrue(
                "Bottom nav tools must be hidden on $screenTag",
                composeRule.onAllNodesWithTag("nav_tab_tools").fetchSemanticsNodes().isEmpty()
            )

            // Back returns to Home with bottom navigation bar restored
            composeRule.runOnUiThread {
                composeRule.activity.onBackPressedDispatcher.onBackPressed()
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_screen").assertExists()
            composeRule.onNodeWithTag("nav_tab_home").assertExists()
        }
    }
}
