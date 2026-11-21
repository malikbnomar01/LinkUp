package com.example

import com.example.data.model.Note
import com.example.ui.screens.premium.PremiumToolsCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun verifyPremiumToolsCatalogHasBlockNote() {
        val tools = PremiumToolsCatalog.tools
        assertEquals("Must contain 13 Premium Tools", 13, tools.size)

        val uniqueIds = tools.map { it.id }.toSet()
        assertEquals("All tools must have unique IDs", 13, uniqueIds.size)

        val expectedCategories = setOf(
            "Media & Documents",
            "Sharing & Connectivity",
            "Productivity & Utilities",
            "Security & Cloud",
            "Intelligence & Automation"
        )
        val catalogCategories = tools.map { it.category }.toSet()
        assertEquals(expectedCategories, catalogCategories)

        assertTrue("Must include block_note tool", tools.any { it.id == "block_note" || it.id == "digital_notes" })

        for (tool in tools) {
            assertTrue("Tool ${tool.id} title must not be blank", tool.title.isNotBlank())
            assertTrue("Tool ${tool.id} description must not be blank", tool.description.isNotBlank())
            assertTrue("Tool ${tool.id} capabilities must not be empty", tool.capabilities.isNotEmpty())
            assertNotNull("Tool icon must resolve", PremiumToolsCatalog.getToolIcon(tool.id))
            assertNotNull("Tool color must resolve", PremiumToolsCatalog.getToolColor(tool.category))
        }
    }

    @Test
    fun verifyNoteEntityProperties() {
        val note = Note(
            id = 1L,
            title = "Sprint Planning",
            content = "Review LinkUp Share and Block Note feature requirements.",
            category = "NOTES",
            notebookName = "Engineering",
            isPinned = true,
            isDone = false,
            colorTag = 0xFF6366F1
        )
        assertEquals(1L, note.id)
        assertEquals("Sprint Planning", note.title)
        assertEquals("Engineering", note.notebookName)
        assertTrue(note.isPinned)
        assertEquals(0xFF6366F1, note.colorTag)
    }
}
