package com.example

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppSettings
import com.example.data.local.AuthManager
import com.example.data.local.AuthSessionStorage
import com.example.data.local.SettingsRepository
import com.example.util.LocaleHelper
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class MultilingualOnboardingTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        AuthManager.testTransportFactory = null
        AuthSessionStorage(context).apply {
            clearSession()
            setIntroCompleted(false)
        }
        LocaleHelper.persistLanguageTagSync(context, "en")
        runBlocking {
            SettingsRepository(context).setLanguageTag("en")
        }
    }

    @After
    fun tearDown() {
        AuthManager.testTransportFactory = null
        AuthSessionStorage(context).apply {
            clearSession()
            setIntroCompleted(false)
        }
        LocaleHelper.persistLanguageTagSync(context, "en")
    }

    @Test
    fun supportedLanguagesContainExact8LanguagesWithNativeNamesAndFallbackToEnglish() {
        val expectedCodes = listOf("en", "fr", "ar", "es", "de", "it", "ru", "bg")
        assertEquals(8, AppSettings.SUPPORTED_LANGUAGES.size)
        assertEquals(expectedCodes, AppSettings.SUPPORTED_LANGUAGES.map { it.first })
        assertEquals("English", AppSettings.SUPPORTED_LANGUAGES[0].second)
        assertEquals("Français", AppSettings.SUPPORTED_LANGUAGES[1].second)
        assertEquals("العربية", AppSettings.SUPPORTED_LANGUAGES[2].second)
        assertEquals("Български", AppSettings.SUPPORTED_LANGUAGES[7].second)

        assertTrue(LocaleHelper.isRtl("ar"))
        assertFalse(LocaleHelper.isRtl("ur"))
        assertFalse(LocaleHelper.isRtl("en"))
        assertFalse(LocaleHelper.isRtl("bg"))

        // Previously selected removed languages automatically fall back to English
        assertEquals("en", LocaleHelper.normalizeLanguageTag("ja"))
        assertEquals("en", LocaleHelper.normalizeLanguageTag("pt"))
        assertEquals("en", LocaleHelper.normalizeLanguageTag("zh-CN"))
        assertEquals("en", LocaleHelper.normalizeLanguageTag("ur"))
        assertEquals("en", LocaleHelper.normalizeLanguageTag("da"))
        context.getSharedPreferences("linkup_preferences", Context.MODE_PRIVATE)
            .edit()
            .putString("app_language_tag", "ja")
            .apply()
        assertEquals("en", LocaleHelper.getPersistedLanguageTag(context))
    }

    @Test
    fun firstLaunchShowsIntroThenLanguageSelectionThenAuthAndPersistsChosenLanguage() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()

            // Step 1: Intro screen
            composeRule.onNodeWithTag("intro_walkthrough_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("intro_skip_button").performClick()
            composeRule.waitForIdle()

            // Step 2: Dedicated Language Selection screen
            composeRule.onNodeWithTag("language_selection_onboarding_screen").assertIsDisplayed()
            composeRule.onNodeWithText("Default: English").assertIsDisplayed()
            composeRule.onNodeWithTag("onboarding_lang_option_en").assertIsDisplayed()

            // Filter & select Arabic -> immediate Arabic UI & RTL preview
            composeRule.onNodeWithTag("onboarding_language_search_input").performTextReplacement("العربية")
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("onboarding_lang_option_ar").performClick()
            composeRule.waitForIdle()

            // Verify Arabic translation is live on Continue button
            val arCtx = LocaleHelper.applyLocaleToContext(context, "ar")
            composeRule.onNodeWithText(arCtx.getString(R.string.action_continue)).assertIsDisplayed()

            // Verify RTL layout direction applied
            val rtlLayoutDir = composeRule.onNodeWithTag("language_selection_onboarding_screen")
                .fetchSemanticsNode()
                .layoutInfo
                .layoutDirection
            assertEquals(LayoutDirection.Rtl, rtlLayoutDir)

            // Search for French and pick Français, then Continue
            composeRule.onNodeWithTag("onboarding_language_search_input").performTextReplacement("Français")
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("onboarding_lang_option_fr").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("onboarding_language_continue_btn").performClick()
            composeRule.waitForIdle()

            // Transitions to Auth screen (Step 2 finished, intro persisted)
            composeRule.onNodeWithTag("auth_email_screen").assertIsDisplayed()
            composeRule.onAllNodesWithTag("language_selection_onboarding_screen").assertCountEquals(0)
        }

        assertTrue(AuthSessionStorage(context).isIntroCompleted())
        assertEquals("fr", LocaleHelper.getPersistedLanguageTag(context))

        // Relaunch skips intro & language selection and keeps French
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag("intro_walkthrough_screen").assertCountEquals(0)
            composeRule.onAllNodesWithTag("language_selection_onboarding_screen").assertCountEquals(0)
            composeRule.onNodeWithTag("auth_email_screen").assertIsDisplayed()
        }
    }

    @Test
    fun all8LanguageOptionsRenderCleanlyAndRemovedLanguagesAreHidden() {
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("intro_skip_button").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("onboarding_language_list")
                .performScrollToNode(hasTestTag("onboarding_lang_option_bg"))
            composeRule.onNodeWithTag("onboarding_lang_option_bg").assertIsDisplayed()
            composeRule.onNodeWithText("Български").assertIsDisplayed()
            composeRule.onAllNodesWithTag("onboarding_lang_option_ja").assertCountEquals(0)
            composeRule.onAllNodesWithTag("onboarding_lang_option_pt").assertCountEquals(0)
            composeRule.onAllNodesWithTag("onboarding_lang_option_da").assertCountEquals(0)
        }
    }

    @Test
    fun settingsLanguageSwitchToArabicAppliesRtlImmediatelyWithoutRestart() {
        AuthManager.seedAuthenticatedSessionForTesting(context)
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_tab_settings").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("setting_row_language").performClick()
            composeRule.waitForIdle()

            composeRule.onAllNodesWithTag("lang_option_ja").assertCountEquals(0)
            composeRule.onAllNodesWithTag("lang_option_ur").assertCountEquals(0)
            composeRule.onNodeWithTag("lang_option_ar")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            assertEquals("ar", LocaleHelper.getPersistedLanguageTag(context))
            assertEquals("ar", Locale.getDefault().language)
        }
    }
}
