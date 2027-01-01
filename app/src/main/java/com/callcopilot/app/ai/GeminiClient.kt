package com.callcopilot.app.ai

import com.callcopilot.app.data.AnswerLanguage
import com.callcopilot.app.data.AnswerMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit

data class StreamResult(
    val fullText: String,
    val firstTokenMs: Long?,
    val totalMs: Long,
    val diagnostic: String? = null
)

data class AudioStreamResult(
    val skipped: Boolean,
    val transcript: String,
    val answer: String,
    val firstTokenMs: Long?,
    val totalMs: Long,
    val diagnostic: String? = null
)

data class ConnectionTestResult(
    val ok: Boolean,
    val message: String,
    val latencyMs: Long? = null
)

class GeminiClient {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .connectionPool(ConnectionPool(4, 5, TimeUnit.MINUTES))
        .retryOnConnectionFailure(true)
        .build()

    suspend fun streamAnswer(
        apiKey: String,
        modelId: String,
        question: String,
        documentContext: String,
        mode: AnswerMode,
        language: AnswerLanguage,
        customRoleContext: String,
        customSystemPrompt: String = "",
        recentHistory: List<Pair<String, String>>,
        onDelta: (accumulatedText: String, firstTokenMs: Long) -> Unit
    ): StreamResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            throw IllegalStateException("Please add your Gemini API key in Settings first.")
        }
        val cleanModel = GeminiPayloadBuilder.sanitizeModelId(modelId)
        val startedAt = System.nanoTime()

        val firstAttempt = executeRawStream(
            apiKey = cleanKey,
            modelId = cleanModel,
            bodyJson = GeminiPayloadBuilder.buildRequestJson(
                modelId = cleanModel,
                question = question,
                documentContext = documentContext,
                mode = mode,
                language = language,
                customRoleContext = customRoleContext,
                recentHistory = recentHistory,
                includeThinkingConfig = true,
                customSystemPrompt = customSystemPrompt
            ),
            includeThinkingConfig = true,
            startedAtNanos = startedAt,
            onDelta = onDelta
        )

        if (firstAttempt != null) return@withContext firstAttempt

        executeRawStream(
            apiKey = cleanKey,
            modelId = cleanModel,
            bodyJson = GeminiPayloadBuilder.buildRequestJson(
                modelId = cleanModel,
                question = question,
                documentContext = documentContext,
                mode = mode,
                language = language,
                customRoleContext = customRoleContext,
                recentHistory = recentHistory,
                includeThinkingConfig = false,
                customSystemPrompt = customSystemPrompt
            ),
            includeThinkingConfig = false,
            startedAtNanos = startedAt,
            onDelta = onDelta
        ) ?: throw IOException("Gemini returned an unsupported request error for $cleanModel.")
    }

    suspend fun streamAudioAnswer(
        apiKey: String,
        modelId: String,
        wavBytes: ByteArray,
        documentContext: String,
        mode: AnswerMode,
        language: AnswerLanguage,
        customRoleContext: String,
        customSystemPrompt: String = "",
        questionsOnly: Boolean,
        ignoreOwnVoice: Boolean,
        recentHistory: List<Pair<String, String>>,
        onSegmentUpdate: (ParsedAudioStream, firstTokenMs: Long) -> Unit
    ): AudioStreamResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            throw IllegalStateException("Please add your Gemini API key in Settings first.")
        }
        val cleanModel = GeminiPayloadBuilder.sanitizeModelId(modelId)
        val wavBase64 = Base64.getEncoder().encodeToString(wavBytes)
        val startedAt = System.nanoTime()

        val handleRawDelta: (String, Long) -> Unit = { accumulated, firstMs ->
            val parsed = StreamSegmentParser.parse(accumulated)
            if (!parsed.bufferingPrefix) {
                onSegmentUpdate(parsed, firstMs)
            }
        }

        val firstAttempt = executeRawStream(
            apiKey = cleanKey,
            modelId = cleanModel,
            bodyJson = GeminiPayloadBuilder.buildAudioRequestJson(
                modelId = cleanModel,
                wavBase64 = wavBase64,
                documentContext = documentContext,
                mode = mode,
                language = language,
                customRoleContext = customRoleContext,
                questionsOnly = questionsOnly,
                ignoreOwnVoice = ignoreOwnVoice,
                recentHistory = recentHistory,
                includeThinkingConfig = true,
                customSystemPrompt = customSystemPrompt
            ),
            includeThinkingConfig = true,
            startedAtNanos = startedAt,
            onDelta = handleRawDelta
        )

        val result = firstAttempt ?: executeRawStream(
            apiKey = cleanKey,
            modelId = cleanModel,
            bodyJson = GeminiPayloadBuilder.buildAudioRequestJson(
                modelId = cleanModel,
                wavBase64 = wavBase64,
                documentContext = documentContext,
                mode = mode,
                language = language,
                customRoleContext = customRoleContext,
                questionsOnly = questionsOnly,
                ignoreOwnVoice = ignoreOwnVoice,
                recentHistory = recentHistory,
                includeThinkingConfig = false,
                customSystemPrompt = customSystemPrompt
            ),
            includeThinkingConfig = false,
            startedAtNanos = startedAt,
            onDelta = handleRawDelta
        ) ?: throw IOException("Gemini returned an unsupported audio request error for $cleanModel.")

        val parsedFinal = StreamSegmentParser.parse(result.fullText)
        AudioStreamResult(
            skipped = parsedFinal.skipped,
            transcript = parsedFinal.transcript,
            answer = parsedFinal.answer.trim(),
            firstTokenMs = result.firstTokenMs,
            totalMs = result.totalMs,
            diagnostic = result.diagnostic
        )
    }

    private suspend fun executeRawStream(
        apiKey: String,
        modelId: String,
        bodyJson: String,
        includeThinkingConfig: Boolean,
        startedAtNanos: Long,
        onDelta: (accumulatedText: String, firstTokenMs: Long) -> Unit
    ): StreamResult? {
        val url = "$BASE_URL/v1beta/models/$modelId:streamGenerateContent?alt=sse"
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Accept", "text/event-stream")
            .post(bodyJson.toRequestBody(jsonMediaType))
            .build()

        val call: Call = client.newCall(request)
        val job = currentCoroutineContext()[kotlinx.coroutines.Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                call.cancel()
            }
        }

        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string().orEmpty()
                    if (includeThinkingConfig && response.code == 400 && errorBody.contains("thinking", ignoreCase = true)) {
                        return null
                    }
                    throw IOException(GeminiPayloadBuilder.extractErrorMessage(response.code, errorBody))
                }

                val source = response.body?.source()
                    ?: throw IOException("Gemini returned an empty response stream.")
                val accumulated = StringBuilder()
                var firstTokenMs: Long? = null
                var finishDiagnostic: String? = null

                while (!source.exhausted()) {
                    currentCoroutineContext().ensureActive()
                    val line = source.readUtf8Line() ?: break
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("data:")) continue
                    val payload = trimmed.removePrefix("data:").trim()
                    if (payload.isEmpty() || payload == "[DONE]") continue

                    val diag = GeminiPayloadBuilder.extractFinishDiagnostic(payload)
                    if (diag != null) finishDiagnostic = diag

                    val delta = GeminiPayloadBuilder.extractTextFromResponseJson(payload)
                    if (delta.isEmpty()) continue

                    if (firstTokenMs == null) {
                        firstTokenMs = ((System.nanoTime() - startedAtNanos) / 1_000_000L).coerceAtLeast(1L)
                    }
                    accumulated.append(delta)
                    onDelta(accumulated.toString(), firstTokenMs)
                }

                val totalMs = ((System.nanoTime() - startedAtNanos) / 1_000_000L).coerceAtLeast(1L)
                val finalText = accumulated.toString().trim()
                if (finalText.isEmpty()) {
                    throw IOException(finishDiagnostic ?: "No answer text was returned. Tap Test Key in Settings or switch model.")
                }
                return StreamResult(
                    fullText = finalText,
                    firstTokenMs = firstTokenMs,
                    totalMs = totalMs,
                    diagnostic = finishDiagnostic
                )
            }
        } catch (e: IOException) {
            if (call.isCanceled()) {
                throw CancellationException("Stream cancelled")
            }
            throw e
        } finally {
            cancelHandle?.dispose()
        }
    }

    suspend fun testConnection(apiKey: String, modelId: String): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) {
                return@withContext ConnectionTestResult(false, "Enter your Gemini API key first.")
            }
            val cleanModel = GeminiPayloadBuilder.sanitizeModelId(modelId)
            val startedAt = System.nanoTime()
            val payload = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().apply {
                            put("role", "user")
                            put("parts", JSONArray().put(JSONObject().put("text", "Reply with OK.")))
                        }
                    )
                )
                put("generationConfig", JSONObject().put("maxOutputTokens", 16))
            }.toString()

            val request = Request.Builder()
                .url("$BASE_URL/v1beta/models/$cleanModel:generateContent")
                .addHeader("x-goog-api-key", cleanKey)
                .post(payload.toRequestBody(jsonMediaType))
                .build()

            try {
                client.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    val latencyMs = ((System.nanoTime() - startedAt) / 1_000_000L).coerceAtLeast(1L)
                    if (!response.isSuccessful) {
                        return@withContext ConnectionTestResult(
                            ok = false,
                            message = GeminiPayloadBuilder.extractErrorMessage(response.code, body)
                        )
                    }
                    ConnectionTestResult(
                        ok = true,
                        message = "Connected to $cleanModel (${latencyMs} ms)",
                        latencyMs = latencyMs
                    )
                }
            } catch (e: Exception) {
                ConnectionTestResult(
                    ok = false,
                    message = e.message?.ifBlank { "Network error. Check internet connection." }
                        ?: "Network error. Check internet connection."
                )
            }
        }

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com"
    }
}
