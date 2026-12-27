package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.NoteRepository
import com.example.data.model.Note
import com.example.data.model.Notebook
import com.example.ui.navigation.LinkUpNavigationState
import com.example.ui.navigation.MainNavDestination
import com.example.ui.screens.premium.blocknote.BlockNoteEditorScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LinkUpTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class BlockNoteEditorFullScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var noteRepository: NoteRepository

    @Before
    fun setup() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        context = app
        val db = AppDatabase.getDatabase(context)
        noteRepository = NoteRepository(db.noteDao())
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun navigationState_hidesTopBarAndFooterWhenNoteEditorFullScreen() {
        val normal = LinkUpNavigationState(
            selectedTab = MainNavDestination.TOOLS.tabIndex,
            secondaryRouteStack = listOf("block_note"),
            isNoteEditorFullScreen = false
        )
        assertTrue(normal.shouldShowTopBarAndFooter)
        assertFalse(normal.shouldShowBottomNav)

        val fullScreen = normal.copy(isNoteEditorFullScreen = true)
        assertFalse(fullScreen.shouldShowTopBarAndFooter)
        assertFalse(fullScreen.shouldShowBottomNav)
        assertFalse(fullScreen.isMainDestination)

        val restored = fullScreen.copy(isNoteEditorFullScreen = false)
        assertTrue(restored.shouldShowTopBarAndFooter)
    }

    @Test
    fun editorFullScreen_togglesCleanly_preservesContent_andKeepsSingleToolbar() {
        val events = mutableListOf<Boolean>()
        val initial = Note(
            id = 42L,
            title = "Trip Plan",
            content = "Packing list",
            notebookName = "General"
        )

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.BLACK) {
                BlockNoteEditorScreen(
                    initialNote = initial,
                    notebooks = listOf(Notebook(id = 1L, name = "General")),
                    noteRepository = noteRepository,
                    onBack = {},
                    onLaunchDrawingForNote = { _, _ -> },
                    onLaunchMindMapForNote = { _, _ -> },
                    onShowMessage = {},
                    onFullScreenChanged = { events.add(it) }
                )
            }
        }
        composeRule.waitForIdle()

        // Normal mode: top bar with expand button and exactly ONE formatting toolbar
        composeRule.onNodeWithTag("editor_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("editor_fullscreen_btn").assertIsDisplayed()
        composeRule.onAllNodesWithTag("editor_formatting_toolbar").assertCountEquals(1)
        composeRule.onNodeWithTag("editor_formatting_toolbar").assertIsDisplayed()

        // Verify all required formatting buttons exist in the toolbar
        listOf(
            "editor_undo_btn",
            "editor_redo_btn",
            "editor_bold_btn",
            "editor_italic_btn",
            "editor_underline_btn",
            "editor_strike_btn",
            "editor_heading_btn",
            "editor_text_color_btn",
            "editor_highlight_btn"
        ).forEachIndexed { index, tag ->
            composeRule.onNodeWithTag("editor_toolbar_list").performScrollToIndex(index)
            composeRule.onNodeWithTag(tag).assertIsDisplayed()
        }

        // Type new text before switching to full-screen
        composeRule.onNodeWithTag("block_note_body_input").performClick()
        composeRule.onNodeWithTag("block_note_body_input").performTextInput(" - shoes")
        composeRule.waitForIdle()

        // Enter full-screen mode
        composeRule.onNodeWithTag("editor_fullscreen_btn").performClick()
        composeRule.waitForIdle()

        assertTrue("Full-screen callback must fire true", events.lastOrNull() == true)
        composeRule.onNodeWithTag("editor_fullscreen_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("editor_exit_fullscreen_btn").assertIsDisplayed()
        composeRule.onAllNodesWithTag("editor_formatting_toolbar").assertCountEquals(1)
        composeRule.onNodeWithTag("block_note_title_input").assertTextContains("Trip Plan")
        composeRule.onNodeWithTag("block_note_body_input").assertTextContains("Packing list", substring = true)
        composeRule.onNodeWithTag("block_note_body_input").assertTextContains("shoes", substring = true)

        // Continue editing in full-screen mode and exercise Undo/Redo
        composeRule.onNodeWithTag("block_note_body_input").performClick()
        composeRule.onNodeWithTag("block_note_body_input").performTextInput(" hat")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("block_note_body_input").assertTextContains("hat", substring = true)

        composeRule.onNodeWithTag("editor_toolbar_list").performScrollToIndex(0)
        composeRule.onNodeWithTag("editor_undo_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor_redo_btn").performClick()
        composeRule.waitForIdle()

        // Exit full-screen mode and confirm top bar restores with content preserved
        composeRule.onNodeWithTag("editor_exit_fullscreen_btn").performClick()
        composeRule.waitForIdle()

        assertEquals(false, events.lastOrNull())
        composeRule.onNodeWithTag("editor_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("editor_fullscreen_btn").assertIsDisplayed()
        composeRule.onAllNodesWithTag("editor_formatting_toolbar").assertCountEquals(1)
        composeRule.onNodeWithTag("block_note_title_input").assertTextContains("Trip Plan")
        composeRule.onNodeWithTag("block_note_body_input").assertTextContains("shoes", substring = true)
        composeRule.onNodeWithTag("block_note_body_input").assertTextContains("hat", substring = true)
    }

    @Test
    fun editorFullScreen_onCompactPhone_keepsFullscreenButtonAndToolbarAccessible() {
        val initial = Note(
            id = 43L,
            title = "Quick Note",
            content = "Compact screen check",
            notebookName = "Very Long Notebook Name"
        )

        composeRule.setContent {
            LinkUpTheme(themeMode = AppThemeMode.LIGHT) {
                BlockNoteEditorScreen(
                    initialNote = initial,
                    notebooks = listOf(Notebook(id = 1L, name = "Very Long Notebook Name")),
                    noteRepository = noteRepository,
                    onBack = {},
                    onLaunchDrawingForNote = { _, _ -> },
                    onLaunchMindMapForNote = { _, _ -> },
                    onShowMessage = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("editor_fullscreen_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("editor_more_menu_btn").assertIsDisplayed()
        composeRule.onAllNodesWithTag("editor_formatting_toolbar").assertCountEquals(1)
    }
}
