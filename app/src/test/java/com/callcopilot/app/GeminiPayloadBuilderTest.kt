package com.callcopilot.app

import com.callcopilot.app.ai.GeminiPayloadBuilder
import com.callcopilot.app.data.AnswerLanguage
import com.callcopilot.app.data.AnswerMode
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiPayloadBuilderTest {

    @Test
    fun flashLiteUsesMinimalThinkingAndOmitsDeprecatedSamplingFields() {
        val raw = GeminiPayloadBuilder.buildRequestJson(
            modelId = "gemini-3.5-flash-lite",
            question = "Explain your latest Android project",
            documentContext = "=== DOCUMENT: resume.pdf ===\nBuilt Call Copilot in Kotlin.",
            mode = AnswerMode.BULLETS,
            language = AnswerLanguage.ENGLISH,
            customRoleContext = "Android Engineer interview"
        )
        val json = JSONObject(raw)
        val genConfig = json.getJSONObject("generationConfig")

        assertEquals("MINIMAL", genConfig.getJSONObject("thinkingConfig").getString("thinkingLevel"))
        assertFalse(genConfig.has("thinkingBudget"))
        assertFalse(genConfig.has("temperature"))
        assertFalse(genConfig.has("topP"))
        assertFalse(genConfig.has("topK"))

        val systemText = json.getJSONObject("system_instruction").getJSONArray("parts").getJSONObject(0).getString("text")
        val userText = json.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(systemText.contains("first person"))
        assertTrue(systemText.contains("NEVER mention the candidate's own name"))
        assertTrue(systemText.contains("Direct summary:"))
        assertTrue(systemText.contains("Android Engineer interview"))
        assertTrue(userText.contains("TARGET ROLE / CONTEXT: Android Engineer interview"))
    }

    @Test
    fun audioRequestIncludesInlineWavDataAndFilterInstructions() {
        val raw = GeminiPayloadBuilder.buildAudioRequestJson(
            modelId = "gemini-3.5-flash-lite",
            wavBase64 = "UklGRg==",
            documentContext = "=== DOCUMENT: ravichavan_jav ===\nJava, Spring Boot, Microservices",
            mode = AnswerMode.BULLETS,
            language = AnswerLanguage.MATCH_SPEAKER,
            customRoleContext = "Java Backend interview",
            questionsOnly = true,
            ignoreOwnVoice = true
        )
        val json = JSONObject(raw)
        val parts = json.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals(2, parts.length())
        assertTrue(parts.getJSONObject(0).getString("text").contains("TARGET ROLE / CONTEXT: Java Backend interview"))
        val inline = parts.getJSONObject(1).getJSONObject("inlineData")
        assertEquals("audio/wav", inline.getString("mimeType"))
        assertEquals("UklGRg==", inline.getString("data"))

        val systemText = json.getJSONObject("system_instruction").getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(systemText.contains("[SKIP]"))
        assertTrue(systemText.contains("TRANSCRIPT:"))
        assertTrue(systemText.contains("ANSWER:"))
        assertTrue(systemText.contains("Echo / self-voice filter"))
        assertTrue(systemText.contains("GROUNDING PRIORITY"))
    }

    @Test
    fun flash38UsesLowThinkingInsteadOfMinimal() {
        assertEquals("LOW", GeminiPayloadBuilder.chooseThinkingLevel("gemini-3.8-flash"))
        assertEquals("MINIMAL", GeminiPayloadBuilder.chooseThinkingLevel("gemini-3.1-flash-lite"))

        val raw = GeminiPayloadBuilder.buildRequestJson(
            modelId = "gemini-3.8-flash",
            question = "Give me a detailed answer",
            documentContext = "",
            mode = AnswerMode.DETAILED,
            language = AnswerLanguage.HINGLISH,
            customRoleContext = ""
        )
        val genConfig = JSONObject(raw).getJSONObject("generationConfig")
        assertEquals("LOW", genConfig.getJSONObject("thinkingConfig").getString("thinkingLevel"))
        assertTrue(genConfig.getInt("maxOutputTokens") >= 1000)
    }

    @Test
    fun sseParserExtractsTextAndSkipsThoughtParts() {
        val sseWithThought = """data: {"candidates":[{"content":{"parts":[{"text":"internal plan","thought":true},{"text":"• Built Kotlin app"}]}}]}"""
        assertEquals("• Built Kotlin app", GeminiPayloadBuilder.parseSseLine(sseWithThought))

        assertNull(GeminiPayloadBuilder.parseSseLine("data: [DONE]"))
        assertNull(GeminiPayloadBuilder.parseSseLine("event: ping"))
        assertNull(GeminiPayloadBuilder.parseSseLine(""))
    }

    @Test
    fun errorMessagesAreActionable() {
        assertTrue(GeminiPayloadBuilder.extractErrorMessage(401, "{}").contains("API key"))
        assertTrue(GeminiPayloadBuilder.extractErrorMessage(429, "{}").contains("Rate limit"))
        assertTrue(GeminiPayloadBuilder.extractErrorMessage(404, "{}").contains("Model not found"))
    }

    @Test
    fun finishDiagnosticsExplainEmptyResponses() {
        assertNull(GeminiPayloadBuilder.extractFinishDiagnostic("""{"candidates":[{"finishReason":"STOP"}]}"""))
        assertTrue(
            GeminiPayloadBuilder.extractFinishDiagnostic("""{"candidates":[{"finishReason":"MAX_TOKENS"}]}""")
                .orEmpty().contains("token limit")
        )
        assertTrue(
            GeminiPayloadBuilder.extractFinishDiagnostic("""{"promptFeedback":{"blockReason":"SAFETY"}}""")
                .orEmpty().contains("SAFETY")
        )
    }

    @Test
    fun customSystemPromptTakesTopPriorityInTextAndAudioRequests() {
        val customRule = "Always reply in exactly 2 crisp sentences as a Principal Java Architect."
        val textRaw = GeminiPayloadBuilder.buildRequestJson(
            modelId = "gemini-3.5-flash-lite",
            question = "Explain garbage collection in Java",
            documentContext = "=== DOCUMENT: ravichavan_jav ===\nJava 17, Spring Boot",
            mode = AnswerMode.BULLETS,
            language = AnswerLanguage.ENGLISH,
            customRoleContext = "Java Backend",
            customSystemPrompt = customRule
        )
        val textJson = JSONObject(textRaw)
        val textSys = textJson.getJSONObject("system_instruction").getJSONArray("parts").getJSONObject(0).getString("text")
        val textUser = textJson.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(textSys.startsWith("HIGHEST-PRIORITY CUSTOM SYSTEM INSTRUCTION"))
        assertTrue(textSys.indexOf(customRule) < textSys.indexOf("FALLBACK DEFAULTS"))
        assertFalse(textSys.contains("STRICT PERSONA RULES"))
        assertFalse(textSys.contains("Format strictly as 3 to 5"))
        assertTrue(textSys.contains("PRIORITY RULE:"))
        assertTrue(textUser.startsWith("REMINDER: Strictly follow the highest-priority custom system instruction"))
        assertTrue(textUser.contains("REFERENCE BACKGROUND"))
        assertTrue(textUser.contains("USER QUESTION:"))

        val audioRaw = GeminiPayloadBuilder.buildAudioRequestJson(
            modelId = "gemini-3.5-flash-lite",
            wavBase64 = "UklGRg==",
            documentContext = "=== DOCUMENT: ravichavan_jav ===\nJava 17, Spring Boot",
            mode = AnswerMode.BULLETS,
            language = AnswerLanguage.MATCH_SPEAKER,
            customRoleContext = "Java Backend",
            questionsOnly = true,
            ignoreOwnVoice = false,
            recentHistory = listOf("Q1" to "A1", "Q2" to "A2"),
            customSystemPrompt = customRule
        )
        val audioJson = JSONObject(audioRaw)
        val audioSys = audioJson.getJSONObject("system_instruction").getJSONArray("parts").getJSONObject(0).getString("text")
        val audioUser = audioJson.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(audioSys.startsWith("HIGHEST-PRIORITY CUSTOM SYSTEM INSTRUCTION"))
        assertTrue(audioSys.indexOf(customRule) < audioSys.indexOf("FALLBACK DEFAULTS"))
        assertFalse(audioSys.contains("STRICT PERSONA RULES"))
        assertFalse(audioSys.contains("Format strictly as 3 to 5"))
        assertTrue(audioSys.contains("PRIORITY RULE:"))
        assertTrue(audioSys.contains("TRANSCRIPT:"))
        assertTrue(audioSys.contains("ANSWER:"))
        assertTrue(audioUser.startsWith("REMINDER: Strictly follow the highest-priority custom system instruction"))
        assertTrue(audioUser.contains("RECENT CONTEXT"))
        assertTrue(audioUser.contains("REFERENCE BACKGROUND"))
    }

    @Test
    fun blankCustomSystemPromptKeepsDefaultInstructionsClean() {
        val raw = GeminiPayloadBuilder.buildRequestJson(
            modelId = "gemini-3.5-flash-lite",
            question = "Tell me about yourself",
            documentContext = "",
            mode = AnswerMode.BULLETS,
            language = AnswerLanguage.ENGLISH,
            customRoleContext = "",
            customSystemPrompt = "   "
        )
        val json = JSONObject(raw)
        val sys = json.getJSONObject("system_instruction").getJSONArray("parts").getJSONObject(0).getString("text")
        val user = json.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        assertFalse(sys.contains("HIGHEST-PRIORITY CUSTOM SYSTEM INSTRUCTION"))
        assertFalse(user.contains("REMINDER: Strictly follow"))
        assertFalse(sys.contains("MODE PRIORITY OVERRIDE (DETAILED)"))
        assertFalse(user.contains("MODE REMINDER (DETAILED)"))
    }

    @Test
    fun flashLiteTokenLimitsMatchAnswerModes() {
        assertEquals(250, GeminiPayloadBuilder.maxOutputTokensFor(AnswerMode.BULLETS, "MINIMAL", false))
        assertEquals(400, GeminiPayloadBuilder.maxOutputTokensFor(AnswerMode.PARAGRAPH, "MINIMAL", false))
        assertEquals(1200, GeminiPayloadBuilder.maxOutputTokensFor(AnswerMode.DETAILED, "MINIMAL", false))
        assertEquals(1360, GeminiPayloadBuilder.maxOutputTokensFor(AnswerMode.DETAILED, "MINIMAL", true))

        val bulletsRaw = GeminiPayloadBuilder.buildRequestJson(
            modelId = "gemini-3.5-flash-lite",
            question = "What is Spring Boot?",
            documentContext = "",
            mode = AnswerMode.BULLETS,
            language = AnswerLanguage.ENGLISH,
            customRoleContext = ""
        )
        assertEquals(250, JSONObject(bulletsRaw).getJSONObject("generationConfig").getInt("maxOutputTokens"))

        val paraRaw = GeminiPayloadBuilder.buildRequestJson(
            modelId = "gemini-3.5-flash-lite",
            question = "What is Spring Boot?",
            documentContext = "",
            mode = AnswerMode.PARAGRAPH,
            language = AnswerLanguage.ENGLISH,
            customRoleContext = ""
        )
        assertEquals(400, JSONObject(paraRaw).getJSONObject("generationConfig").getInt("maxOutputTokens"))

        val detailedRaw = GeminiPayloadBuilder.buildRequestJson(
            modelId = "gemini-3.5-flash-lite",
            question = "Walk me through your microservices architecture",
            documentContext = "=== DOCUMENT: Ravindra_Chavan_Resume.pdf ===\nJava, Spring Boot, AWS",
            mode = AnswerMode.DETAILED,
            language = AnswerLanguage.ENGLISH,
            customRoleContext = "Java Backend"
        )
        val detailedJson = JSONObject(detailedRaw)
        assertTrue(detailedJson.getJSONObject("generationConfig").getInt("maxOutputTokens") >= 1000)
        val detailedSys = detailedJson.getJSONObject("system_instruction").getJSONArray("parts").getJSONObject(0).getString("text")
        val detailedUser = detailedJson.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(detailedSys.contains("MODE PRIORITY OVERRIDE (DETAILED)"))
        assertTrue(detailedSys.contains("150 to 250 words"))
        assertTrue(detailedSys.contains("5 to 7 detailed bullet points"))
        assertTrue(detailedSys.contains("Do NOT compress or skip details"))
        assertTrue(detailedUser.contains("MODE REMINDER (DETAILED)"))
    }

    @Test
    fun detailedModeOverrideAppliesInAudioAndCustomPromptRequests() {
        val raw = GeminiPayloadBuilder.buildAudioRequestJson(
            modelId = "gemini-3.5-flash-lite",
            wavBase64 = "UklGRg==",
            documentContext = "=== DOCUMENT: Ravindra_Chavan_Resume.pdf ===\nSpring Boot, Kafka, AWS",
            mode = AnswerMode.DETAILED,
            language = AnswerLanguage.MATCH_SPEAKER,
            customRoleContext = "Senior Java Developer",
            questionsOnly = true,
            ignoreOwnVoice = false,
            customSystemPrompt = "Answer in a confident senior engineering tone."
        )
        val json = JSONObject(raw)
        assertTrue(json.getJSONObject("generationConfig").getInt("maxOutputTokens") >= 1160)
        val sys = json.getJSONObject("system_instruction").getJSONArray("parts").getJSONObject(0).getString("text")
        val user = json.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue(sys.contains("MODE PRIORITY OVERRIDE (DETAILED)"))
        assertTrue(sys.contains("5 to 7 detailed bullet points"))
        assertTrue(sys.contains("TRANSCRIPT:"))
        assertTrue(user.contains("MODE REMINDER (DETAILED)"))
    }
}
