package com.freeenterprise.ff4

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The release notes a player reads in the menu, flattened from markdown. */
class Ff4ReleaseNotesTest {

    @Test
    fun stripsTheMarkupAFixedWidthMenuCannotUse() {
        val notes = """
            ## Trackers

            **Alternative objectives** now tick in the tracker, see [the notes](https://example.com/x).
            - `ff4dump` reads states
            > quoted
            ---
        """.trimIndent()
        val lines = Ff4ReleaseNotes.lines(notes)
        assertEquals("Trackers", lines.first())
        // Wrapping position is not worth pinning; the content is.
        assertTrue(lines.joinToString(" ").contains("see the notes."))
        assertFalse(lines.joinToString(" ").contains("https://"))
        assertTrue(lines.any { it.startsWith("- ff4dump reads states") })
        assertFalse("no markdown survives", lines.any { it.contains("**") || it.contains("#") || it.contains("](") })
        assertFalse("blank lines are dropped", lines.any { it.isBlank() })
    }

    @Test
    fun wrapsLongLinesWithoutSplittingWords() {
        val lines = Ff4ReleaseNotes.lines("word ".repeat(30).trim(), width = 20)
        assertTrue(lines.all { it.length <= 20 })
        assertTrue("a long word is broken rather than dropped",
            Ff4ReleaseNotes.lines("x".repeat(50), width = 10).all { it.length <= 10 })
    }

    @Test
    fun aHugeReleaseCannotBuildAThousandRows() {
        val lines = Ff4ReleaseNotes.lines("- item\n".repeat(500), maxLines = 40)
        assertEquals(40, lines.size)
    }

    @Test
    fun codeBlocksAreSkipped() {
        val lines = Ff4ReleaseNotes.lines("Intro\n```\ncode only\n```\nOutro")
        assertEquals(listOf("Intro", "Outro"), lines)
    }
}
