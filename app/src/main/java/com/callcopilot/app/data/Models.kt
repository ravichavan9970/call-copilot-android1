package com.callcopilot.app.data

enum class AnswerMode(
    val id: String,
    val label: String,
    val shortDescription: String,
    val instruction: String
) {
    BULLETS(
        id = "bullets",
        label = "Bullets",
        shortDescription = "3–5 crisp points you can glance at fast",
        instruction = """
            Format strictly as 3 to 5 ultra-concise bullet points (start each line with "• ").
            Keep each bullet under 18 words so the user can glance at it during a live call.
            Lead immediately with the strongest direct answer—no intro or closing fluff.
        """.trimIndent()
    ),
    PARAGRAPH(
        id = "paragraph",
        label = "Paragraph",
        shortDescription = "Natural 2–4 sentence spoken reply",
        instruction = """
            Write a single short, natural spoken-style paragraph (2 to 4 sentences, under 75 words).
            Phrase it in first person if the uploaded document is the user's resume so it can be read smoothly.
            No headings, no markdown clutter, no intro filler.
        """.trimIndent()
    ),
    DETAILED(
        id = "detailed",
        label = "Detailed",
        shortDescription = "Structured answer with examples & key metrics",
        instruction = """
            Provide a well-structured detailed answer with:
            • Direct summary (1–2 sentences)
            • Key supporting points or concrete examples/metrics from the uploaded document (3–5 bullets)
            • One short follow-up or clarification tip at the end.
            Stay clear, accurate, and easy to scan.
        """.trimIndent()
    );

    companion object {
        fun fromId(id: String?): AnswerMode = entries.firstOrNull { it.id == id } ?: BULLETS
    }
}

enum class AnswerLanguage(val id: String, val label: String, val instruction: String) {
    MATCH_SPEAKER("match", "Match speaker", "Respond in the same language as the question."),
    ENGLISH("en", "English", "Respond in clear, simple English."),
    HINDI("hi", "Hindi", "Respond in natural Hindi (Devanagari script)."),
    HINGLISH("hinglish", "Hinglish", "Respond in natural Hinglish (Hindi written in Roman letters mixed with English technical terms).");

    companion object {
        fun fromId(id: String?): AnswerLanguage = entries.firstOrNull { it.id == id } ?: MATCH_SPEAKER
    }
}

enum class SpeechLanguage(val tag: String, val label: String) {
    ENGLISH_INDIA("en-IN", "English (India)"),
    ENGLISH_US("en-US", "English (US)"),
    ENGLISH_UK("en-GB", "English (UK)"),
    HINDI_INDIA("hi-IN", "Hindi (India)"),
    DEVICE_DEFAULT("", "Device default");

    companion object {
        fun fromTag(tag: String?): SpeechLanguage = entries.firstOrNull { it.tag == tag } ?: ENGLISH_INDIA
    }
}

enum class AudioCaptureEngineMode(
    val id: String,
    val label: String,
    val description: String
) {
    GEMINI_AUDIO_VAD(
        id = "gemini_audio_vad",
        label = "AudioRecord + VAD → Gemini Audio",
        description = "Recommended for live calls: no beep, hardware AEC/NS, single-hop transcript + answer"
    ),
    ANDROID_SPEECH_RECOGNIZER(
        id = "android_stt",
        label = "Android SpeechRecognizer → Text",
        description = "Zero audio bytes sent to Gemini; live partial text (may beep on some phones)"
    );

    companion object {
        fun fromId(id: String?): AudioCaptureEngineMode =
            entries.firstOrNull { it.id == id } ?: GEMINI_AUDIO_VAD
    }
}

enum class CallStatus {
    IDLE,
    RINGING,
    ACTIVE
}

enum class GeminiModelPreset(
    val modelId: String,
    val label: String,
    val description: String,
    val supportsMinimalThinking: Boolean
) {
    FLASH_35_LITE(
        modelId = "gemini-3.5-flash-lite",
        label = "Gemini 3.5 Flash-Lite",
        description = "Fastest on text · Free tier (Recommended default)",
        supportsMinimalThinking = true
    ),
    FLASH_31_LITE(
        modelId = "gemini-3.1-flash-lite",
        label = "Gemini 3.1 Flash-Lite",
        description = "Very fast on Audio VAD clips · Free tier",
        supportsMinimalThinking = true
    ),
    FLASH_38(
        modelId = "gemini-3.8-flash",
        label = "Gemini 3.8 Flash",
        description = "Smartest Flash · Free tier",
        supportsMinimalThinking = false
    );

    companion object {
        fun findById(modelId: String): GeminiModelPreset? =
            entries.firstOrNull { it.modelId.equals(modelId.trim(), ignoreCase = true) }
    }
}

data class DocumentItem(
    val id: String,
    val name: String,
    val extension: String,
    val charCount: Int,
    val wordCount: Int,
    val isActive: Boolean,
    val addedAtMillis: Long,
    val preview: String
)

data class QaEntry(
    val id: String,
    val question: String,
    val answer: String,
    val mode: AnswerMode,
    val modelUsed: String,
    val firstTokenMs: Long? = null,
    val totalMs: Long? = null,
    val docNamesUsed: List<String> = emptyList(),
    val timestampMillis: Long = System.currentTimeMillis()
)

data class AppSettings(
    val apiKey: String = "",
    val modelId: String = GeminiModelPreset.FLASH_35_LITE.modelId,
    val answerMode: AnswerMode = AnswerMode.BULLETS,
    val answerLanguage: AnswerLanguage = AnswerLanguage.MATCH_SPEAKER,
    val speechLanguage: SpeechLanguage = SpeechLanguage.ENGLISH_INDIA,
    val silenceTimeoutMs: Long = 1000L,
    val autoAnswer: Boolean = true,
    val customRoleContext: String = "",
    val tipDismissed: Boolean = false,
    // v1.1 Real-time live call settings
    val audioEngineMode: AudioCaptureEngineMode = AudioCaptureEngineMode.GEMINI_AUDIO_VAD,
    val enableAecAndNs: Boolean = true,
    val questionsOnly: Boolean = true,
    val ignoreOwnVoice: Boolean = false,
    val autoDetectCalls: Boolean = true,
    val autoPauseOnCallEnd: Boolean = true,
    val floatingHudEnabled: Boolean = false,
    val showVoipGuide: Boolean = false
)
