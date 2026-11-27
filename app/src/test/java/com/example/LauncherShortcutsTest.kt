package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.local.AuthManager
import com.example.data.local.AuthSessionStorage
import com.example.shortcuts.LinkUpShortcutManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class LauncherShortcutsTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Before
    fun seedAuthSession() {
        val context: Context = ApplicationProvider.getApplicationContext()
        AuthManager.seedAuthenticatedSessionForTesting(context)
    }

    @After
    fun clearAuthSession() {
        val context: Context = ApplicationProvider.getApplicationContext()
        AuthSessionStorage(context).clearSession()
    }

    private val expectedRouteMappings = listOf(
        "shortcut_music" to "quick_music",
        "shortcut_videos" to "quick_videos",
        "shortcut_images" to "quick_photos",
        "shortcut_documents" to "quick_documents",
        "shortcut_downloads" to "quick_downloads",
        "shortcut_favorites" to "quick_favorite",
        "shortcut_cloud_storage" to "quick_cloud_storage"
    )

    @Test
    fun allSevenShortcutSpecsMapToExactExistingRoutesAndResolveCleanly() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val specs = LinkUpShortcutManager.shortcuts
        assertEquals(7, specs.size)
        assertEquals(expectedRouteMappings, specs.map { it.id to it.routeId })
        assertEquals(7, specs.map { LinkUpShortcutManager.createShortcutUri(it.routeId).toString() }.distinct().size)

        specs.forEach { spec ->
            val intent = LinkUpShortcutManager.createShortcutIntent(context, spec)
            assertEquals(spec.routeId, LinkUpShortcutManager.extractShortcutRoute(intent))

            // Even if launcher strips extras, data URI still resolves the route
            val uriOnlyIntent = Intent(LinkUpShortcutManager.ACTION_OPEN_SHORTCUT).apply {
                data = intent.data
            }
            assertEquals(spec.routeId, LinkUpShortcutManager.extractShortcutRoute(uriOnlyIntent))
        }

        // Unknown / untrusted routes must be ignored
        val invalidIntent = Intent(LinkUpShortcutManager.ACTION_OPEN_SHORTCUT).apply {
            putExtra(LinkUpShortcutManager.EXTRA_SHORTCUT_ROUTE, "unknown_route")
            data = Uri.parse("${BuildConfig.APPLICATION_ID}://shortcut/unknown_route")
        }
        assertNull(LinkUpShortcutManager.extractShortcutRoute(invalidIntent))
    }

    @Test
    fun allSevenShortcutsAreDiscoverableViaCreateShortcutIntentForWidgetsTray() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val queryIntent = Intent(Intent.ACTION_CREATE_SHORTCUT).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            `package` = context.packageName
        }
        @Suppress("DEPRECATION")
        val resolved = context.packageManager.queryIntentActivities(queryIntent, 0)
        val resolvedClasses = resolved.map { it.activityInfo.name }.toSet()

        assertEquals(7, LinkUpShortcutManager.shortcuts.size)
        LinkUpShortcutManager.shortcuts.forEach { spec ->
            assertTrue(
                "Expected ${spec.aliasClassName} to be discoverable via ACTION_CREATE_SHORTCUT",
                spec.aliasClassName in resolvedClasses
            )
            val found = LinkUpShortcutManager.findShortcutForComponent(spec.aliasClassName)
            assertEquals(spec.routeId, found?.routeId)
        }
    }

    @Test
    fun coldStartShortcutOpensMusicDirectlyWithBottomBarHiddenAndBackRestoresBottomBar() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val musicSpec = LinkUpShortcutManager.shortcuts.first { it.routeId == "quick_music" }
        val launchIntent = LinkUpShortcutManager.createShortcutIntent(context, musicSpec)

        ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
            composeRule.waitForIdle()

            // Cold start must land directly on Music without showing Home first, with bottom bar hidden
            composeRule.onAllNodesWithTag("home_screen").assertCountEquals(0)
            composeRule.onAllNodesWithTag("nav_tab_home").assertCountEquals(0)
            composeRule.onAllNodesWithTag("nav_tab_files").assertCountEquals(0)
            composeRule.onAllNodesWithTag("nav_tab_tools").assertCountEquals(0)
            composeRule.onAllNodesWithTag("nav_tab_settings").assertCountEquals(0)
            composeRule.onNodeWithTag("music_main_screen").assertIsDisplayed()

            // Back returns to normal navigation and restores bottom navigation bar
            scenario.onActivity { activity ->
                activity.onBackPressedDispatcher.onBackPressed()
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()
            composeRule.onNodeWithTag("home_screen").assertIsDisplayed()
        }
    }

    @Test
    fun allSevenShortcutsNavigateDirectlyWithoutDuplicateActivityAndHideBottomBar() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val expectedNodeChecks: Map<String, () -> Unit> = mapOf(
            "quick_music" to { composeRule.onNodeWithTag("music_main_screen").assertIsDisplayed() },
            "quick_videos" to { composeRule.onNodeWithTag("videos_hub_screen").assertIsDisplayed() },
            "quick_photos" to { composeRule.onNodeWithTag("gallery_screen").assertIsDisplayed() },
            "quick_documents" to { composeRule.onNodeWithTag("documents_screen").assertIsDisplayed() },
            "quick_downloads" to { composeRule.onNodeWithText("Downloads Center").assertIsDisplayed() },
            "quick_favorite" to { composeRule.onNodeWithTag("favorites_screen").assertIsDisplayed() },
            "quick_cloud_storage" to { composeRule.onNodeWithTag("cloud_storage_accounts_list").assertExists() }
        )

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("home_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()

            var firstActivityRef: MainActivity? = null
            scenario.onActivity { firstActivityRef = it }

            LinkUpShortcutManager.shortcuts.forEach { spec ->
                scenario.onActivity { activity ->
                    assertTrue(activity === firstActivityRef)
                    instrumentation.callActivityOnNewIntent(
                        activity,
                        LinkUpShortcutManager.createShortcutIntent(context, spec)
                    )
                }
                composeRule.waitForIdle()

                expectedNodeChecks.getValue(spec.routeId).invoke()
                composeRule.onAllNodesWithTag("nav_tab_home").assertCountEquals(0)
                composeRule.onAllNodesWithTag("nav_tab_tools").assertCountEquals(0)
            }

            // Back from shortcut returns to normal screen with bottom navigation restored
            scenario.onActivity { activity ->
                activity.onBackPressedDispatcher.onBackPressed()
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_tab_home").assertIsDisplayed()
        }
    }

    @Test
    fun settingsHomeShortcutsPageListsAllSevenLauncherShortcuts() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_tab_settings").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("setting_row_home_shortcuts").performScrollTo().performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("home_shortcuts_settings_page").assertIsDisplayed()
            LinkUpShortcutManager.shortcuts.forEach { spec ->
                composeRule.onNodeWithTag("shortcut_install_card_${spec.id}").assertExists()
                composeRule.onNodeWithTag("shortcut_add_button_${spec.id}").assertExists()
            }
        }
    }
}
