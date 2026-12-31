package com.callcopilot.app

import com.callcopilot.app.data.ActiveDocContent
import com.callcopilot.app.data.DocumentRetriever
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentRetrieverTest {

    @Test
    fun returnsEmptyWhenNoDocumentsProvided() {
        assertEquals("", DocumentRetriever.buildContext(emptyList(), "Tell me about yourself"))
    }

    @Test
    fun includesFullResumeWhenUnderBudget() {
        val resume = "Jane Doe\nKotlin Android Engineer\nBuilt payment app serving 2M users."
        val context = DocumentRetriever.buildContext(
            documents = listOf(ActiveDocContent("resume.pdf", resume)),
            question = "What apps have you built?"
        )
        assertTrue(context.contains("=== DOCUMENT: resume.pdf ==="))
        assertTrue(context.contains("2M users"))
    }

    @Test
    fun selectsMostRelevantChunksWhenOverBudget() {
        val filler = (1..20).joinToString("\n\n") { i ->
            "Section $i covers unrelated warehouse logistics inventory scheduling routines and safety checklists."
        }
        val target = "Special Achievement: Designed a GraphQL gateway in Kotlin reducing API latency by 62 percent for mobile checkout."
        val largeDoc = "$filler\n\n$target\n\n$filler"

        val context = DocumentRetriever.buildContext(
            documents = listOf(ActiveDocContent("career_notes.txt", largeDoc)),
            question = "How did you reduce API latency with GraphQL?",
            charBudget = 1800
        )

        assertTrue(context.contains("EXCERPTS: career_notes.txt"))
        assertTrue(context.contains("GraphQL gateway"))
        assertTrue(context.length <= 2100)
    }

    @Test
    fun tokenizerDropsCommonStopWordsAndPreservesTechTerms() {
        val tokens = DocumentRetriever.tokenize("What is your experience with C++ and Kotlin?")
        assertFalse(tokens.contains("what"))
        assertFalse(tokens.contains("your"))
        assertTrue(tokens.contains("c++"))
        assertTrue(tokens.contains("kotlin"))
    }
}
