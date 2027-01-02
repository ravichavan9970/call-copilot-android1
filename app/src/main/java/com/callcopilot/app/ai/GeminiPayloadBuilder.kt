package com.callcopilot.app.ai

import com.callcopilot.app.data.AnswerLanguage
import com.callcopilot.app.data.AnswerMode
import com.callcopilot.app.data.GeminiModelPreset
import org.json.JSONArray
import org.json.JSONObject

object GeminiPayloadBuilder {
    fun sanitizeModelId(modelId: String): String {
        val cleaned = modelId.trim().removePrefix("models/")
        return cleaned.ifBlank { GeminiModelPreset.FLASH_35_LITE.modelId }
    }

    fun chooseThinkingLevel(modelId: String): String? {
        val normalized = sanitizeModelId(modelId).lowercase()
        val preset = GeminiModelPreset.findById(normalized)
        if (preset != null) {
            return if (preset.supportsMinimalThinking) "MINIMAL" else "LOW"
        }
        return when {
            normalized.contains("flash-lite") -> "MINIMAL"
            normalized.startsWith("gemini-3") || normalized.startsWith("gemini-4") || normalized.contains("helium") -> "LOW"
            else -> null
        }
    }

    fun maxOutputTokensFor(mode: AnswerMode, thinkingLevel: String?, includeTranscriptHeader: Boolean = false): Int {
        val base = when (mode) {
            AnswerMode.BULLETS -> 250
            AnswerMode.PARAGRAPH -> 400
            AnswerMode.DETAILED -> 1200
        }
        val extra = (if (thinkingLevel == "LOW") 400 else 0) + (if (includeTranscriptHeader) 160 else 0)
        return base + extra
    }

    private fun detailedOverrideDirective(): String =
        "MODE PRIORITY OVERRIDE (DETAILED): This selected Detailed tab OVERRIDES any 'keep it short', 'be brief', 'concise', '10–15 seconds', or short-bullet rules inside the base prompt. Do NOT compress or skip details — always deliver a full, complete, thorough answer (at least 150–250 words)."

    fun buildSystemPrompt(
        mode: AnswerMode,
        language: AnswerLanguage,
        customRoleContext: String,
        hasDocuments: Boolean,
        customSystemPrompt: String = ""
    ): String {
        val custom = customSystemPrompt.trim()
        return buildString {
            if (custom.isNotBlank()) {
                appendLine("HIGHEST-PRIORITY CUSTOM SYSTEM INSTRUCTION (strictly obey every rule, tone, length, persona, and format below across every turn; this OVERRIDES any conflicting default rules below):")
                appendLine(custom)
                appendLine()
                appendLine("FALLBACK DEFAULTS (apply ONLY where the custom system instruction above does not specify otherwise):")
                appendLine("- If the custom instruction does not define a persona or voice, answer directly as the user/candidate in natural first person ('I', 'I've', 'my', 'we').")
                appendLine("- If the custom instruction does not specify otherwise, avoid mentioning 'the resume', 'the uploaded document', or robotic AI labels.")
                if (hasDocuments) {
                    appendLine("- Use the provided background facts when relevant; do not invent contradictory facts.")
                }
                if (customRoleContext.isNotBlank()) {
                    appendLine("- Role context (only if compatible with the custom instruction): ${customRoleContext.trim()}")
                }
                appendLine("- Default formatting (selected mode: ${mode.label} — apply ONLY where the custom instruction does not specify otherwise):")
                appendLine(mode.instruction)
                appendLine("- Default language (ONLY if the custom instruction does not specify language): ${language.instruction}")
                if (mode == AnswerMode.DETAILED) {
                    appendLine()
                    appendLine(detailedOverrideDirective())
                }
                appendLine()
                appendLine("PRIORITY RULE: Whenever any fallback default conflicts with the custom system instruction above, ALWAYS follow the custom system instruction (except Detailed mode overrides any base 'keep it short' / '10–15 seconds' brevity rules unless the custom instruction explicitly demands a shorter cap).")
                return@buildString
            }
            appendLine("You are answering a live interview or professional call directly AS the user/candidate.")
            appendLine("ALWAYS write in confident, polished, natural first person ('I', 'I've', 'my', 'we') as if speaking directly to the interviewer.")
            appendLine("STRICT PERSONA RULES:")
            appendLine("- NEVER mention the candidate's own name from the resume/document (do NOT say '<Name> has...' or 'My name is <Name>' unless the question specifically asks 'What is your name?').")
            appendLine("- NEVER refer to the user in third person ('he', 'she', 'his', 'her', 'they', 'the candidate', 'the applicant').")
            appendLine("- NEVER mention 'the resume', 'the CV', 'the uploaded document', or 'based on the provided document'.")
            appendLine("- NEVER add robotic AI labels or prompts such as 'Direct summary:', 'Key supporting points:', 'Follow-up tip:', or 'Would you like to dive deeper...'.")
            if (hasDocuments) {
                appendLine("GROUNDING PRIORITY: Anchor every answer directly in the concrete roles, companies, timelines, skills, architecture, projects, tools, and metrics from the background below — presented naturally as your own hands-on experience. Prefer specific project examples over generic textbook definitions.")
                appendLine("Never invent fake employers, degrees, numbers, or facts that contradict the background.")
            } else {
                appendLine("Give the strongest, most articulate professional answer possible.")
            }
            if (customRoleContext.isNotBlank()) {
                appendLine("TARGET ROLE & FOCUS (tailor terminology, depth, and examples specifically to this role): ${customRoleContext.trim()}")
            }
            appendLine("Language rule: ${language.instruction}")
            if (mode == AnswerMode.DETAILED) {
                appendLine()
                appendLine(detailedOverrideDirective())
            }
            appendLine("Formatting rule (selected mode: ${mode.label}):")
            appendLine(mode.instruction)
        }.trim()
    }

    fun buildAudioSystemPrompt(
        mode: AnswerMode,
        language: AnswerLanguage,
        customRoleContext: String,
        hasDocuments: Boolean,
        questionsOnly: Boolean,
        ignoreOwnVoice: Boolean,
        customSystemPrompt: String = ""
    ): String {
        val custom = customSystemPrompt.trim()
        return buildString {
            if (custom.isNotBlank()) {
                appendLine("HIGHEST-PRIORITY CUSTOM SYSTEM INSTRUCTION (strictly obey every rule, tone, length, persona, and format for the ANSWER below across every turn; this OVERRIDES any conflicting default rules below, while keeping the TRANSCRIPT:/ANSWER: wrapper required for parsing):")
                appendLine(custom)
                appendLine()
                appendLine("FALLBACK DEFAULTS (apply ONLY where the custom system instruction above does not specify otherwise):")
                appendLine("- If the custom instruction does not define a persona or voice, write the ANSWER directly as the user/candidate in natural first person ('I', 'I've', 'my', 'we').")
                appendLine("- If the custom instruction does not specify otherwise, avoid mentioning 'the resume', 'the uploaded document', or robotic AI labels.")
                if (hasDocuments) {
                    appendLine("- Use the provided background facts when relevant; do not invent contradictory facts.")
                }
                if (customRoleContext.isNotBlank()) {
                    appendLine("- Role context (only if compatible with the custom instruction): ${customRoleContext.trim()}")
                }
                if (questionsOnly) {
                    appendLine("Noise & small-talk filter: Respond with ONLY [SKIP] if the clip is pure silence, background noise, coughs, or 1–3 word greetings/fillers ('okay', 'yeah', 'hello', 'hmm', 'can you hear me').")
                    appendLine("IMPORTANT: Treat interview prompts and requests WITHOUT a question mark—such as 'tell me about yourself', 'tell me your professional experience', 'walk me through your resume', 'introduce yourself', 'explain Spring Boot', 'describe your project'—as valid questions and ALWAYS answer them!")
                }
                if (ignoreOwnVoice) {
                    appendLine("Echo / self-voice filter: Only return [SKIP] if the clip is clearly a brief acknowledgment ('sure', 'right', 'got it', 'thank you', 'let me check'). Never skip real questions or interview prompts.")
                }
                appendLine("- Default ANSWER formatting (selected mode: ${mode.label} — apply ONLY where the custom instruction does not specify otherwise):")
                appendLine(mode.instruction)
                appendLine("- Default ANSWER language (ONLY if the custom instruction does not specify language): ${language.instruction}")
                if (mode == AnswerMode.DETAILED) {
                    appendLine(detailedOverrideDirective())
                }
                appendLine("PRIORITY RULE: Whenever any fallback default conflicts with the custom system instruction above, ALWAYS follow the custom system instruction inside ANSWER (while Detailed mode overrides any base 'keep it short' / '10–15 seconds' brevity rules unless the custom instruction explicitly demands a shorter cap).")
                appendLine("Output wrapper (required for parsing; do NOT wrap labels in markdown **bold** or ### headings):")
                appendLine("TRANSCRIPT: <concise verbatim transcript of what was asked>")
                appendLine("ANSWER:")
                appendLine("<your response strictly following the custom system instruction>")
                return@buildString
            }
            appendLine("You are answering a live interview or professional call directly AS the user/candidate from the attached audio clip.")
            appendLine("ALWAYS write the ANSWER in confident, polished, natural first person ('I', 'I've', 'my', 'we') as if speaking directly to the interviewer.")
            appendLine("STRICT PERSONA RULES:")
            appendLine("- NEVER mention the candidate's own name from the resume/document (unless specifically asked 'What is your name?').")
            appendLine("- NEVER refer to the user in third person ('he', 'she', 'his', 'her', 'they', 'the candidate').")
            appendLine("- NEVER mention 'the resume', 'the uploaded document', or add AI labels like 'Direct summary:', 'Key supporting points:', 'Follow-up tip:', or 'Would you like to dive deeper...'.")
            if (hasDocuments) {
                appendLine("GROUNDING PRIORITY: Anchor every answer directly in the concrete roles, companies, timelines, skills, architecture, projects, tools, and metrics from the background below as your own hands-on experience. Prefer specific project examples over generic textbook definitions.")
                appendLine("Never invent employers, degrees, or numbers that contradict the background.")
            }
            if (customRoleContext.isNotBlank()) {
                appendLine("TARGET ROLE & FOCUS (tailor terminology, depth, and examples specifically to this role): ${customRoleContext.trim()}")
            }
            if (questionsOnly) {
                appendLine("Noise & small-talk filter: Respond with ONLY [SKIP] if the clip is pure silence, background noise, coughs, or 1–3 word greetings/fillers ('okay', 'yeah', 'hello', 'hmm', 'can you hear me').")
                appendLine("IMPORTANT: Treat interview prompts and requests WITHOUT a question mark—such as 'tell me about yourself', 'tell me your professional experience', 'walk me through your resume', 'introduce yourself', 'explain Spring Boot', 'describe your project'—as valid questions and ALWAYS answer them!")
            }
            if (ignoreOwnVoice) {
                appendLine("Echo / self-voice filter: Only return [SKIP] if the clip is clearly a brief acknowledgment ('sure', 'right', 'got it', 'thank you', 'let me check'). Never skip real questions or interview prompts.")
            }
            appendLine("Language rule: ${language.instruction}")
            if (mode == AnswerMode.DETAILED) {
                appendLine()
                appendLine(detailedOverrideDirective())
            }
            appendLine("Otherwise, respond STRICTLY in plain text using this exact two-part format (do NOT wrap labels in markdown **bold** or ### headings):")
            appendLine("TRANSCRIPT: <concise verbatim transcript of what was asked>")
            appendLine("ANSWER:")
            appendLine(mode.instruction)
        }.trim()
    }

    fun buildUserPrompt(
        question: String,
        documentContext: String,
        recentHistory: List<Pair<String, String>> = emptyList(),
        customRoleContext: String = "",
        hasCustomSystemPrompt: Boolean = false,
        mode: AnswerMode = AnswerMode.BULLETS
    ): String {
        return buildString {
            if (hasCustomSystemPrompt) {
                appendLine("REMINDER: Strictly follow the highest-priority custom system instruction above on this turn.")
                appendLine()
            }
            if (mode == AnswerMode.DETAILED) {
                appendLine("MODE REMINDER (DETAILED): Deliver a full, comprehensive, un-compressed answer (at least 150–250 words: short opening summary + 5–7 detailed bullets with exact resume examples/tools/how + short closing on impact/results). Override any 'keep it short' / '10–15 seconds' base rules.")
                appendLine()
            }
            if (customRoleContext.isNotBlank()) {
                appendLine("TARGET ROLE / CONTEXT: ${customRoleContext.trim()}")
                appendLine()
            }
            if (documentContext.isNotBlank()) {
                if (hasCustomSystemPrompt) {
                    appendLine("REFERENCE BACKGROUND (use when relevant to the custom system instruction above):")
                } else {
                    appendLine("MY EXPERIENCE & BACKGROUND (speak naturally in first person; use these exact facts; never mention this label or my name):")
                }
                appendLine(documentContext)
                appendLine()
            }
            if (recentHistory.isNotEmpty()) {
                appendLine("RECENT CONTEXT (for follow-up questions):")
                recentHistory.takeLast(2).forEach { (q, a) ->
                    appendLine("Q: ${q.take(220)}")
                    appendLine("A: ${a.take(260)}")
                }
                appendLine()
            }
            appendLine(if (hasCustomSystemPrompt) "USER QUESTION:" else "INTERVIEWER QUESTION:")
            append(question.trim())
        }.trim()
    }

    fun buildAudioUserContextText(
        documentContext: String,
        recentHistory: List<Pair<String, String>> = emptyList(),
        customRoleContext: String = "",
        hasCustomSystemPrompt: Boolean = false,
        mode: AnswerMode = AnswerMode.BULLETS
    ): String {
        return buildString {
            if (hasCustomSystemPrompt) {
                appendLine("REMINDER: Strictly follow the highest-priority custom system instruction above on this turn.")
                appendLine()
            }
            if (mode == AnswerMode.DETAILED) {
                appendLine("MODE REMINDER (DETAILED): Deliver a full, comprehensive, un-compressed ANSWER (at least 150–250 words: short opening summary + 5–7 detailed bullets with exact resume examples/tools/how + short closing on impact/results). Override any 'keep it short' / '10–15 seconds' base rules.")
                appendLine()
            }
            if (customRoleContext.isNotBlank()) {
                appendLine("TARGET ROLE / CONTEXT: ${customRoleContext.trim()}")
                appendLine()
            }
            if (documentContext.isNotBlank()) {
                if (hasCustomSystemPrompt) {
                    appendLine("REFERENCE BACKGROUND (use when relevant to the custom system instruction above):")
                } else {
                    appendLine("MY EXPERIENCE & BACKGROUND (speak naturally in first person; use these exact facts; never mention this label or my name):")
                }
                appendLine(documentContext)
                appendLine()
            }
            if (recentHistory.isNotEmpty()) {
                appendLine("RECENT CONTEXT (for follow-up questions):")
                recentHistory.takeLast(2).forEach { (q, a) ->
                    appendLine("Q: ${q.take(200)}")
                    appendLine("A: ${a.take(220)}")
                }
                appendLine()
            }
            append(
                if (hasCustomSystemPrompt) {
                    "Listen to the attached audio clip and respond using the required TRANSCRIPT:/ANSWER: wrapper while strictly obeying the custom system instruction above."
                } else {
                    "Listen to the attached audio clip and answer directly as me using the exact required format."
                }
            )
        }.trim()
    }

    fun buildRequestJson(
        modelId: String,
        question: String,
        documentContext: String,
        mode: AnswerMode,
        language: AnswerLanguage,
        customRoleContext: String,
        recentHistory: List<Pair<String, String>> = emptyList(),
        includeThinkingConfig: Boolean = true,
        customSystemPrompt: String = ""
    ): String {
        val thinkingLevel = if (includeThinkingConfig) chooseThinkingLevel(modelId) else null
        val systemText = buildSystemPrompt(
            mode = mode,
            language = language,
            customRoleContext = customRoleContext,
            hasDocuments = documentContext.isNotBlank(),
            customSystemPrompt = customSystemPrompt
        )
        val userText = buildUserPrompt(
            question = question,
            documentContext = documentContext,
            recentHistory = recentHistory,
            customRoleContext = customRoleContext,
            hasCustomSystemPrompt = customSystemPrompt.isNotBlank(),
            mode = mode
        )

        val generationConfig = JSONObject().apply {
            put("maxOutputTokens", maxOutputTokensFor(mode, thinkingLevel, includeTranscriptHeader = false))
            if (thinkingLevel != null) {
                put("thinkingConfig", JSONObject().put("thinkingLevel", thinkingLevel))
            }
        }

        val payload = JSONObject().apply {
            put(
                "system_instruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemText)))
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", userText)))
                    }
                )
            )
            put("generationConfig", generationConfig)
        }
        return payload.toString()
    }

    fun buildAudioRequestJson(
        modelId: String,
        wavBase64: String,
        documentContext: String,
        mode: AnswerMode,
        language: AnswerLanguage,
        customRoleContext: String,
        questionsOnly: Boolean,
        ignoreOwnVoice: Boolean,
        recentHistory: List<Pair<String, String>> = emptyList(),
        includeThinkingConfig: Boolean = true,
        customSystemPrompt: String = ""
    ): String {
        val thinkingLevel = if (includeThinkingConfig) chooseThinkingLevel(modelId) else null
        val systemText = buildAudioSystemPrompt(
            mode = mode,
            language = language,
            customRoleContext = customRoleContext,
            hasDocuments = documentContext.isNotBlank(),
            questionsOnly = questionsOnly,
            ignoreOwnVoice = ignoreOwnVoice,
            customSystemPrompt = customSystemPrompt
        )
        val userText = buildAudioUserContextText(
            documentContext = documentContext,
            recentHistory = recentHistory,
            customRoleContext = customRoleContext,
            hasCustomSystemPrompt = customSystemPrompt.isNotBlank(),
            mode = mode
        )

        val generationConfig = JSONObject().apply {
            put("maxOutputTokens", maxOutputTokensFor(mode, thinkingLevel, includeTranscriptHeader = true))
            if (thinkingLevel != null) {
                put("thinkingConfig", JSONObject().put("thinkingLevel", thinkingLevel))
            }
        }

        val parts = JSONArray()
            .put(JSONObject().put("text", userText))
            .put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", "audio/wav")
                        .put("data", wavBase64)
                )
            )

        val payload = JSONObject().apply {
            put(
                "system_instruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemText)))
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", parts)
                    }
                )
            )
            put("generationConfig", generationConfig)
        }
        return payload.toString()
    }

    /**
     * Extracts visible response text from one Gemini SSE JSON payload, ignoring thought parts.
     */
    fun extractTextFromResponseJson(jsonString: String): String {
        return try {
            val root = JSONObject(jsonString)
            val candidates = root.optJSONArray("candidates") ?: return ""
            if (candidates.length() == 0) return ""
            val content = candidates.getJSONObject(0).optJSONObject("content") ?: return ""
            val parts = content.optJSONArray("parts") ?: return ""
            val out = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                val text = part.optString("text", "")
                if (text.isNotEmpty()) out.append(text)
            }
            out.toString()
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Extracts any blockReason or finishReason from a Gemini SSE chunk for clear empty-response diagnostics.
     */
    fun extractFinishDiagnostic(jsonString: String): String? {
        return try {
            val root = JSONObject(jsonString)
            val blockReason = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            if (blockReason.isNotBlank() && blockReason != "BLOCK_REASON_UNSPECIFIED") {
                return "Blocked by Gemini safety filter ($blockReason)."
            }
            val candidates = root.optJSONArray("candidates") ?: return null
            if (candidates.length() == 0) return null
            val finishReason = candidates.getJSONObject(0).optString("finishReason", "")
            when {
                finishReason.isBlank() || finishReason == "STOP" -> null
                finishReason == "MAX_TOKENS" -> "Response hit token limit before finishing — try Bullets or Paragraph mode."
                else -> "Gemini stopped early ($finishReason)."
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses one SSE line (e.g. `data: {...}`) and returns text delta, or null if non-data/empty.
     */
    fun parseSseLine(line: String): String? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return null
        val payload = trimmed.removePrefix("data:").trim()
        if (payload.isEmpty() || payload == "[DONE]") return null
        val text = extractTextFromResponseJson(payload)
        return text.ifEmpty { null }
    }

    fun extractErrorMessage(code: Int, errorBody: String): String {
        val apiMessage = try {
            JSONObject(errorBody).optJSONObject("error")?.optString("message").orEmpty()
        } catch (_: Exception) {
            ""
        }
        return when (code) {
            400 -> if (apiMessage.isNotBlank()) "Request error: $apiMessage" else "Invalid request or unsupported model configuration."
            401, 403 -> "Invalid or unauthorized Gemini API key. Check your key in Settings."
            404 -> "Model not found. Select Gemini 3.5 Flash-Lite or verify the custom model name."
            429 -> "Rate limit reached on your Gemini API key. Wait a few seconds and try again."
            in 500..599 -> "Gemini service is temporarily busy ($code). Try again in a moment."
            else -> if (apiMessage.isNotBlank()) "API error ($code): $apiMessage" else "Request failed with HTTP $code."
        }
    }
}
