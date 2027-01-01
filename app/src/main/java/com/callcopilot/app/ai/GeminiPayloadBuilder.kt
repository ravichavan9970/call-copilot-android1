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
            AnswerMode.BULLETS -> 320
            AnswerMode.PARAGRAPH -> 260
            AnswerMode.DETAILED -> 700
        }
        val extra = (if (thinkingLevel == "LOW") 400 else 0) + (if (includeTranscriptHeader) 120 else 0)
        return base + extra
    }

    fun buildSystemPrompt(
        mode: AnswerMode,
        language: AnswerLanguage,
        customRoleContext: String,
        hasDocuments: Boolean
    ): String {
        return buildString {
            appendLine("You are Call Copilot, a real-time voice conversation and meeting assistant.")
            appendLine("The user is listening to a live call, interview practice, or meeting and needs an accurate, fast answer they can read immediately.")
            if (hasDocuments) {
                appendLine("Ground your answer directly in the provided UPLOADED DOCUMENTS (resume, notes, or reference files). Quote exact skills, projects, tools, metrics, dates, or facts from the documents whenever relevant.")
                appendLine("Never invent fake employers, degrees, numbers, or facts that contradict the documents. If a detail is not in the documents, answer helpfully using general knowledge and briefly note what isn't in the doc.")
            } else {
                appendLine("Give the strongest direct, practical answer possible.")
            }
            if (customRoleContext.isNotBlank()) {
                appendLine("User context / role: ${customRoleContext.trim()}")
            }
            appendLine("Formatting rule:")
            appendLine(mode.instruction)
            appendLine("Language rule: ${language.instruction}")
        }.trim()
    }

    fun buildAudioSystemPrompt(
        mode: AnswerMode,
        language: AnswerLanguage,
        customRoleContext: String,
        hasDocuments: Boolean,
        questionsOnly: Boolean,
        ignoreOwnVoice: Boolean
    ): String {
        return buildString {
            appendLine("You are Call Copilot, a real-time live call assistant listening to a short audio clip from a phone/speakerphone call.")
            if (hasDocuments) {
                appendLine("Ground your answer directly in the provided UPLOADED DOCUMENTS (resume, notes, or reference files). Use exact skills, projects, tools, metrics, dates, and facts from the documents whenever relevant.")
                appendLine("Never invent employers, degrees, or numbers that contradict the documents.")
            }
            if (customRoleContext.isNotBlank()) {
                appendLine("User context / role: ${customRoleContext.trim()}")
            }
            if (questionsOnly) {
                appendLine("Noise & small-talk filter: If the clip is silence, background noise, coughs, filler ('okay', 'yeah', 'hello', 'hmm'), or clearly NOT a question or prompt asking for an answer/explanation, respond with ONLY: [SKIP]")
            }
            if (ignoreOwnVoice) {
                appendLine("Echo / self-voice filter: Focus on incoming interviewer/caller questions or requests. If the clip sounds like the user briefly acknowledging ('sure', 'right', 'let me check', 'thank you') or stating a finished answer rather than asking a question, respond with ONLY: [SKIP]")
            }
            appendLine("Otherwise, respond STRICTLY in this exact two-part format (no extra preamble):")
            appendLine("TRANSCRIPT: <concise verbatim transcript of what was asked>")
            appendLine("ANSWER:")
            appendLine(mode.instruction)
            appendLine("Language rule: ${language.instruction}")
        }.trim()
    }

    fun buildUserPrompt(
        question: String,
        documentContext: String,
        recentHistory: List<Pair<String, String>> = emptyList()
    ): String {
        return buildString {
            if (documentContext.isNotBlank()) {
                appendLine("UPLOADED DOCUMENTS:")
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
            appendLine("CURRENT QUESTION / SPEAKER UTTERANCE:")
            append(question.trim())
        }.trim()
    }

    fun buildAudioUserContextText(
        documentContext: String,
        recentHistory: List<Pair<String, String>> = emptyList()
    ): String {
        return buildString {
            if (documentContext.isNotBlank()) {
                appendLine("UPLOADED DOCUMENTS:")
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
            append("Listen to the attached audio clip and respond using the exact required format.")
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
        includeThinkingConfig: Boolean = true
    ): String {
        val thinkingLevel = if (includeThinkingConfig) chooseThinkingLevel(modelId) else null
        val systemText = buildSystemPrompt(
            mode = mode,
            language = language,
            customRoleContext = customRoleContext,
            hasDocuments = documentContext.isNotBlank()
        )
        val userText = buildUserPrompt(question, documentContext, recentHistory)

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
        includeThinkingConfig: Boolean = true
    ): String {
        val thinkingLevel = if (includeThinkingConfig) chooseThinkingLevel(modelId) else null
        val systemText = buildAudioSystemPrompt(
            mode = mode,
            language = language,
            customRoleContext = customRoleContext,
            hasDocuments = documentContext.isNotBlank(),
            questionsOnly = questionsOnly,
            ignoreOwnVoice = ignoreOwnVoice
        )
        val userText = buildAudioUserContextText(documentContext, recentHistory)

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
