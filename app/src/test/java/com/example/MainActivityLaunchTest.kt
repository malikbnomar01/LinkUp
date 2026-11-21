package com.example

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertNotNull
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
}
