package com.callcopilot.app

import com.callcopilot.app.ai.StreamSegmentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamSegmentParserTest {

    @Test
    fun buffersPartialPrefixesAndDetectsSkip() {
        assertTrue(StreamSegmentParser.parse("[SK").bufferingPrefix)
        assertTrue(StreamSegmentParser.parse("[SKIP]").skipped)
        assertTrue(StreamSegmentParser.parse("  [skip] ").skipped)
        assertTrue(StreamSegmentParser.parse("**[SKIP]**").skipped)
        assertTrue(StreamSegmentParser.parse("TRANS").bufferingPrefix)
        assertTrue(StreamSegmentParser.parse("**TRANS").bufferingPrefix)
    }

    @Test
    fun splitsTranscriptAndStreamingAnswerCleanly() {
        val partial = "TRANSCRIPT: Explain Spring Boot auto-config\nANSW"
        val mid = StreamSegmentParser.parse(partial)
        assertFalse(mid.skipped)
        assertEquals("Explain Spring Boot auto-config", mid.transcript)
        assertEquals("", mid.answer)

        val full = "TRANSCRIPT: Explain Spring Boot auto-config\nANSWER:\n• Automatically configures beans based on classpath."
        val done = StreamSegmentParser.parse(full)
        assertFalse(done.skipped)
        assertEquals("Explain Spring Boot auto-config", done.transcript)
        assertEquals("• Automatically configures beans based on classpath.", done.answer)
    }

    @Test
    fun handlesBoldAndHeadingAndInlineMarkers() {
        val bold = "**TRANSCRIPT:** tell me about yourself\n**ANSWER:**\n• Java backend developer with Spring Boot experience."
        val parsedBold = StreamSegmentParser.parse(bold)
        assertEquals("tell me about yourself", parsedBold.transcript)
        assertEquals("• Java backend developer with Spring Boot experience.", parsedBold.answer)

        val heading = "### TRANSCRIPT: Tell me about yourself\n### ANSWER:\n• Built REST microservices."
        val parsedHeading = StreamSegmentParser.parse(heading)
        assertEquals("Tell me about yourself", parsedHeading.transcript)
        assertEquals("• Built REST microservices.", parsedHeading.answer)

        val inline = "TRANSCRIPT: Tell me about yourself ANSWER: I am a Java developer."
        val parsedInline = StreamSegmentParser.parse(inline)
        assertEquals("Tell me about yourself", parsedInline.transcript)
        assertEquals("I am a Java developer.", parsedInline.answer)
    }

    @Test
    fun fallsBackToDirectAnswerWhenModelOmitsTranscriptHeader() {
        val parsed = StreamSegmentParser.parse("• Use @SpringBootApplication for auto-configuration.")
        assertFalse(parsed.skipped)
        assertEquals("", parsed.transcript)
        assertEquals("• Use @SpringBootApplication for auto-configuration.", parsed.answer)
    }
}
