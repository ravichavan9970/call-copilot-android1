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
 * Robustly handles Markdown decoration (**ANSWER:**, ### Answer:, same-line markers)
 * and `[SKIP]` when noise / non-question utterances are filtered out.
 */
object StreamSegmentParser {
    private const val SKIP_TOKEN = "[SKIP]"
    private val TRANSCRIPT_HEADER_REGEX = Regex(
        "^\\s*(?:#{1,3}\\s*)?(?:\\*\\*)?TRANSCRIPT(?:\\*\\*)?\\s*:\\s*(?:\\*\\*)?\\s*",
        RegexOption.IGNORE_CASE
    )
    private val ANSWER_LINE_MARKER_REGEX = Regex(
        "(?:^|\\n)\\s*(?:#{1,3}\\s*)?(?:\\*\\*)?ANSWER(?:\\*\\*)?\\s*:\\s*(?:\\*\\*)?\\s*",
        RegexOption.IGNORE_CASE
    )
    private val ANSWER_INLINE_MARKER_REGEX = Regex(
        "\\s+(?:\\*\\*)?ANSWER(?:\\*\\*)?\\s*:\\s*(?:\\*\\*)?\\s*",
        RegexOption.IGNORE_CASE
    )
    private val PARTIAL_TRANSCRIPT_PREFIXES = listOf("TRANSCRIPT:", "**TRANSCRIPT:**", "### TRANSCRIPT:")

    fun parse(accumulated: String): ParsedAudioStream {
        val trimmedStart = accumulated.trimStart()
        if (trimmedStart.isEmpty()) {
            return ParsedAudioStream(skipped = false, transcript = "", answer = "", bufferingPrefix = true)
        }

        // Check full [SKIP] first (handles trailing spaces/newlines), then buffer partial "[SK" prefixes.
        if (trimmedStart.startsWith(SKIP_TOKEN, ignoreCase = true) ||
            trimmedStart.startsWith("**$SKIP_TOKEN**", ignoreCase = true)
        ) {
            return ParsedAudioStream(skipped = true, transcript = "", answer = "")
        }
        if (SKIP_TOKEN.startsWith(trimmedStart, ignoreCase = true)) {
            return ParsedAudioStream(skipped = false, transcript = "", answer = "", bufferingPrefix = true)
        }

        if (PARTIAL_TRANSCRIPT_PREFIXES.any { prefix ->
                trimmedStart.length < prefix.length && prefix.startsWith(trimmedStart, ignoreCase = true)
            }
        ) {
            return ParsedAudioStream(skipped = false, transcript = "", answer = "", bufferingPrefix = true)
        }

        val transcriptMatch = TRANSCRIPT_HEADER_REGEX.find(trimmedStart)
        if (transcriptMatch == null) {
            // Model skipped TRANSCRIPT header — strip ANSWER: header if present and display as answer.
            val answerMatch = ANSWER_LINE_MARKER_REGEX.find(trimmedStart)
            return if (answerMatch != null) {
                val body = trimmedStart.substring(answerMatch.range.last + 1).trimStart('\n', '\r', ' ')
                ParsedAudioStream(skipped = false, transcript = "", answer = body)
            } else {
                ParsedAudioStream(skipped = false, transcript = "", answer = trimmedStart)
            }
        }

        val afterTranscript = trimmedStart.substring(transcriptMatch.range.last + 1)
        val answerMatch = ANSWER_LINE_MARKER_REGEX.find(afterTranscript)
            ?: ANSWER_INLINE_MARKER_REGEX.find(afterTranscript)

        if (answerMatch != null) {
            val transcript = afterTranscript.substring(0, answerMatch.range.first).trim()
            val answer = afterTranscript.substring(answerMatch.range.last + 1).trimStart('\n', '\r', ' ')
            return ParsedAudioStream(skipped = false, transcript = transcript, answer = answer)
        }

        // Avoid flickering partial "ANSW" / "**ANS" at the end of transcript while streaming.
        val cleanTranscript = stripTrailingPartialMarker(afterTranscript).trim()
        return ParsedAudioStream(skipped = false, transcript = cleanTranscript, answer = "")
    }

    private fun stripTrailingPartialMarker(text: String): String {
        val lastLineBreak = text.lastIndexOf('\n')
        if (lastLineBreak < 0) return text
        val tail = text.substring(lastLineBreak + 1).trimStart().removePrefix("###").trimStart().removePrefix("**")
        return if (tail.isNotEmpty() && tail.length < 8 && "ANSWER:".startsWith(tail, ignoreCase = true)) {
            text.substring(0, lastLineBreak)
        } else {
            text
        }
    }
}
