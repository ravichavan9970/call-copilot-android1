package com.callcopilot.app.data

data class ActiveDocContent(
    val name: String,
    val content: String
)

object DocumentRetriever {
    const val DEFAULT_CHAR_BUDGET = 12_000
    private const val CHUNK_SIZE = 900

    private val STOP_WORDS = setOf(
        "a", "an", "the", "and", "or", "but", "in", "on", "at", "to", "for", "of", "with", "by",
        "is", "are", "was", "were", "be", "been", "being", "have", "has", "had", "do", "does",
        "did", "will", "would", "could", "should", "can", "may", "might", "shall", "must",
        "what", "which", "who", "whom", "where", "when", "why", "how", "tell", "me", "about",
        "your", "you", "my", "this", "that", "these", "those", "from", "into", "it", "its"
    )

    /**
     * Builds the document context block injected into the Gemini prompt.
     * Short resumes/docs are sent in full for maximum accuracy. Longer docs are split
     * into paragraph-aware chunks and ranked by keyword overlap with the live question.
     */
    fun buildContext(
        documents: List<ActiveDocContent>,
        question: String,
        charBudget: Int = DEFAULT_CHAR_BUDGET
    ): String {
        val nonEmpty = documents.filter { it.content.isNotBlank() }
        if (nonEmpty.isEmpty()) return ""

        val combinedLength = nonEmpty.sumOf { it.content.length + it.name.length + 24 }
        if (combinedLength <= charBudget) {
            return nonEmpty.joinToString("\n\n") { doc ->
                "=== DOCUMENT: ${doc.name} ===\n${doc.content.trim()}"
            }
        }

        val queryTokens = tokenize(question)
        val allChunks = mutableListOf<ScoredChunk>()
        var globalIndex = 0
        for (doc in nonEmpty) {
            for (chunk in chunkText(doc.content, CHUNK_SIZE)) {
                val score = scoreChunk(chunk, queryTokens, globalIndex)
                allChunks += ScoredChunk(
                    docName = doc.name,
                    text = chunk,
                    order = globalIndex++,
                    score = score
                )
            }
        }

        val selected = mutableListOf<ScoredChunk>()
        var usedChars = 0
        for (candidate in allChunks.sortedByDescending { it.score }) {
            val addition = candidate.text.length + candidate.docName.length + 32
            if (usedChars + addition > charBudget) {
                if (selected.isEmpty()) {
                    selected += candidate.copy(text = candidate.text.take((charBudget - 64).coerceAtLeast(100)))
                }
                continue
            }
            selected += candidate
            usedChars += addition
        }

        return selected
            .sortedBy { it.order }
            .groupBy { it.docName }
            .entries
            .joinToString("\n\n") { (docName, chunks) ->
                "=== DOCUMENT EXCERPTS: $docName ===\n" +
                    chunks.joinToString("\n[...]\n") { it.text.trim() }
            }
    }

    internal fun chunkText(text: String, maxChunkChars: Int = CHUNK_SIZE): List<String> {
        val paragraphs = text.split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }
        if (paragraphs.isEmpty()) return emptyList()

        val chunks = mutableListOf<String>()
        val current = StringBuilder()

        for (para in paragraphs) {
            if (para.length > maxChunkChars) {
                if (current.isNotEmpty()) {
                    chunks += current.toString().trim()
                    current.clear()
                }
                var start = 0
                while (start < para.length) {
                    val end = (start + maxChunkChars).coerceAtMost(para.length)
                    chunks += para.substring(start, end).trim()
                    if (end == para.length) break
                    start = (end - 120).coerceAtLeast(start + 1)
                }
                continue
            }

            if (current.isNotEmpty() && current.length + 2 + para.length > maxChunkChars) {
                chunks += current.toString().trim()
                current.clear()
            }
            if (current.isNotEmpty()) current.append("\n\n")
            current.append(para)
        }

        if (current.isNotEmpty()) {
            chunks += current.toString().trim()
        }
        return chunks
    }

    internal fun tokenize(text: String): Set<String> {
        return text.lowercase()
            .split(Regex("[^a-z0-9+#.]+"))
            .filter { it.length >= 2 && it !in STOP_WORDS }
            .toSet()
    }

    private fun scoreChunk(chunk: String, queryTokens: Set<String>, order: Int): Double {
        if (queryTokens.isEmpty()) {
            // Favor opening summary/header chunks when no specific query keywords exist.
            return 1.0 / (order + 1)
        }
        val chunkLower = chunk.lowercase()
        val chunkTokens = tokenize(chunk)
        var score = 0.0
        for (token in queryTokens) {
            if (token in chunkTokens) {
                score += 2.0
            } else if (token.length >= 4 && chunkLower.contains(token)) {
                score += 1.0
            }
        }
        // Slight boost for document header/summary chunks (order 0) so identity/role stays grounded.
        if (order == 0) score += 0.75
        return score + (0.01 / (order + 1))
    }

    private data class ScoredChunk(
        val docName: String,
        val text: String,
        val order: Int,
        val score: Double
    )
}
