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
        shortDescription = "3–5 crisp first-person talking points",
        instruction = """
            Format strictly as 3 to 5 crisp, first-person spoken talking points (start each line with "• ").
            Write as the candidate speaking directly ("I built...", "I designed...", "I worked on...") — under 22 words per bullet.
            Lead immediately with the strongest point. No headings, no labels like "Direct summary:", no closing AI filler.
        """.trimIndent()
    ),
    PARAGRAPH(
        id = "paragraph",
        label = "Paragraph",
        shortDescription = "Smooth spoken 3–4 sentence interview reply",
        instruction = """
            Write one polished, natural first-person spoken paragraph (3 to 4 sentences, around 65 to 100 words) ready to say aloud to an interviewer.
            Sound confident, clear, and conversational.
            No headings, no bullets, no markdown clutter, no meta-labels, and no closing AI prompts.
        """.trimIndent()
    ),
    DETAILED(
        id = "detailed",
        label = "Detailed",
        shortDescription = "Polished, in-depth first-person interview answer",
        instruction = """
            Write a polished, professional, detailed first-person interview response (around 150 to 230 words) ready to speak aloud directly to the interviewer:
            • Open directly with a strong 1–2 sentence overview of my experience and core focus.
            • Follow with 3 to 5 concise, high-impact points or short paragraphs covering real projects, architecture, cloud/security, ownership, monitoring, and tech stack from the document — written naturally in first person ("I built...", "I designed...", "I implemented...").
            • Close with one confident natural sentence (e.g. "I'd be happy to walk through any part of that architecture or implementation in more detail.").
            NEVER include meta-labels like "Direct summary:", "Key supporting points:", "concrete details from the uploaded document:", or "Follow-up tip:".
            NEVER ask AI assistant questions like "Would you like to dive deeper into how he...?".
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
    val silenceTimeoutMs: Long = 900L,
    val autoAnswer: Boolean = true,
    val customRoleContext: String = "",
    val customSystemPrompt: String = "",
    val customSystemPromptEnabled: Boolean = false,
    val tipDismissed: Boolean = false,
    // v1.2+ call modes
    val hrLiveCallMode: Boolean = false,
    val secondDeviceMode: Boolean = false,
    val audioEngineMode: AudioCaptureEngineMode = AudioCaptureEngineMode.GEMINI_AUDIO_VAD,
    val enableNoiseSuppressor: Boolean = true,
    val enableAecAndNs: Boolean = false,
    val questionsOnly: Boolean = true,
    val ignoreOwnVoice: Boolean = false,
    val autoDetectCalls: Boolean = true,
    val autoPauseOnCallEnd: Boolean = true,
    val floatingHudEnabled: Boolean = true
)
