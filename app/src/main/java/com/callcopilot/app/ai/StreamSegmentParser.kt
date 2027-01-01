package com.callcopilot.app.ai

data class ParsedAudioStream(
    val skipped: Boolean,
    val transcript: String,
    val answer: String,
    val bufferingPrefix: Boolean = false
)

/**
 * Splits a streaming Gemini audio response formatted as:
 *   TRANSCRIPT: <what was heard>
 *   ANSWER:
 *   <answer text>
 * Or `[SKIP]` when noise / non-question utterances are filtered out.
 */
object StreamSegmentParser {
    private const val SKIP_TOKEN = "[SKIP]"
    private const val TRANSCRIPT_PREFIX = "TRANSCRIPT:"
    private const val ANSWER_MARKER = "ANSWER:"

    fun parse(accumulated: String): ParsedAudioStream {
        val trimmedStart = accumulated.trimStart()
        if (trimmedStart.isEmpty()) {
            return ParsedAudioStream(skipped = false, transcript = "", answer = "", bufferingPrefix = true)
        }

        // Check full [SKIP] first (handles trailing spaces/newlines), then buffer partial "[SK" prefixes.
        if (trimmedStart.startsWith(SKIP_TOKEN, ignoreCase = true)) {
            return ParsedAudioStream(skipped = true, transcript = "", answer = "")
        }
        if (SKIP_TOKEN.startsWith(trimmedStart, ignoreCase = true)) {
            return ParsedAudioStream(skipped = false, transcript = "", answer = "", bufferingPrefix = true)
        }

        if (trimmedStart.length < TRANSCRIPT_PREFIX.length &&
            TRANSCRIPT_PREFIX.startsWith(trimmedStart, ignoreCase = true)
        ) {
            return ParsedAudioStream(skipped = false, transcript = "", answer = "", bufferingPrefix = true)
        }

        if (!trimmedStart.startsWith(TRANSCRIPT_PREFIX, ignoreCase = true)) {
            // Model skipped header markers — show text directly as the answer.
            val answerIdx = trimmedStart.indexOf(ANSWER_MARKER, ignoreCase = true)
            return if (answerIdx >= 0) {
                val answerBody = trimmedStart.substring(answerIdx + ANSWER_MARKER.length).trimStart('\n', '\r', ' ')
                ParsedAudioStream(skipped = false, transcript = "", answer = answerBody)
            } else {
                ParsedAudioStream(skipped = false, transcript = "", answer = trimmedStart)
            }
        }

        val afterTranscript = trimmedStart.substring(TRANSCRIPT_PREFIX.length)
        val answerIdx = findAnswerMarker(afterTranscript)
        if (answerIdx >= 0) {
            val transcript = afterTranscript.substring(0, answerIdx).trim()
            val answerStart = answerIdx + ANSWER_MARKER.length
            val answer = if (answerStart <= afterTranscript.length) {
                afterTranscript.substring(answerStart).trimStart('\n', '\r', ' ')
            } else {
                ""
            }
            return ParsedAudioStream(skipped = false, transcript = transcript, answer = answer)
        }

        // Avoid flickering partial "ANSWE" at the end of transcript while streaming.
        val cleanTranscript = stripTrailingPartialMarker(afterTranscript).trim()
        return ParsedAudioStream(skipped = false, transcript = cleanTranscript, answer = "")
    }

    private fun findAnswerMarker(text: String): Int {
        val newlineMarker = Regex("(^|\\n)\\s*ANSWER:", RegexOption.IGNORE_CASE).find(text)
        if (newlineMarker != null) {
            return text.indexOf(ANSWER_MARKER, newlineMarker.range.first, ignoreCase = true)
        }
        return -1
    }

    private fun stripTrailingPartialMarker(text: String): String {
        val lastLineBreak = text.lastIndexOf('\n')
        if (lastLineBreak < 0) return text
        val tail = text.substring(lastLineBreak + 1).trimStart()
        return if (tail.isNotEmpty() && tail.length < ANSWER_MARKER.length &&
            ANSWER_MARKER.startsWith(tail, ignoreCase = true)
        ) {
            text.substring(0, lastLineBreak)
        } else {
            text
        }
    }
}
