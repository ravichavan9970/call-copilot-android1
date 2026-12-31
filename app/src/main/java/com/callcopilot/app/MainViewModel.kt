package com.callcopilot.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.callcopilot.app.ai.ConnectionTestResult
import com.callcopilot.app.ai.GeminiClient
import com.callcopilot.app.data.AnswerMode
import com.callcopilot.app.data.AppSettings
import com.callcopilot.app.data.DocumentItem
import com.callcopilot.app.data.DocumentRepository
import com.callcopilot.app.data.DocumentRetriever
import com.callcopilot.app.data.QaEntry
import com.callcopilot.app.data.SecurePreferences
import com.callcopilot.app.speech.ContinuousSpeechListener
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

data class MainUiState(
    val settings: AppSettings = AppSettings(),
    val documents: List<DocumentItem> = emptyList(),
    val isListening: Boolean = false,
    val micLevel: Float = 0f,
    val listenerStatus: String = "Ready",
    val partialTranscript: String = "",
    val lastQuestion: String = "",
    val streamingAnswer: String = "",
    val isGenerating: Boolean = false,
    val currentFirstTokenMs: Long? = null,
    val currentTotalMs: Long? = null,
    val currentDocsUsed: List<String> = emptyList(),
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val history: List<QaEntry> = emptyList(),
    val isUploadingDoc: Boolean = false,
    val isTestingKey: Boolean = false,
    val connectionTestResult: ConnectionTestResult? = null,
    val previewDocTitle: String? = null,
    val previewDocText: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = SecurePreferences(application)
    private val docRepo = DocumentRepository(application)
    private val geminiClient = GeminiClient()

    private val _uiState = MutableStateFlow(MainUiState(settings = prefs.loadSettings()))
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var answerJob: Job? = null

    private val speechListener = ContinuousSpeechListener(
        context = application,
        onPartialText = { partial ->
            _uiState.update { it.copy(partialTranscript = partial) }
        },
        onFinalText = { finalText ->
            handleRecognizedUtterance(finalText)
        },
        onRmsChanged = { rms ->
            _uiState.update { it.copy(micLevel = rms) }
        },
        onStatusChanged = { status ->
            _uiState.update { it.copy(listenerStatus = status) }
        },
        onFatalError = { error ->
            _uiState.update {
                it.copy(
                    isListening = false,
                    micLevel = 0f,
                    listenerStatus = "Stopped",
                    errorMessage = error
                )
            }
        }
    )

    init {
        refreshDocuments()
    }

    fun refreshDocuments() {
        viewModelScope.launch {
            val docs = docRepo.listDocuments()
            _uiState.update { it.copy(documents = docs) }
        }
    }

    fun startListening() {
        val state = _uiState.value
        if (state.isListening) return
        _uiState.update {
            it.copy(
                isListening = true,
                errorMessage = null,
                partialTranscript = "",
                listenerStatus = "Starting mic..."
            )
        }
        speechListener.start(
            languageTag = state.settings.speechLanguage.tag,
            silenceTimeoutMs = state.settings.silenceTimeoutMs
        )
    }

    fun stopListening() {
        if (!_uiState.value.isListening) return
        speechListener.stop()
        _uiState.update {
            it.copy(
                isListening = false,
                micLevel = 0f,
                partialTranscript = "",
                listenerStatus = "Paused"
            )
        }
    }

    fun onAppBackgrounded() {
        if (_uiState.value.isListening) {
            stopListening()
            _uiState.update { it.copy(listenerStatus = "Paused (app minimized)") }
        }
    }

    private fun handleRecognizedUtterance(text: String) {
        val trimmed = text.trim()
        _uiState.update { it.copy(partialTranscript = "", lastQuestion = trimmed) }
        if (!_uiState.value.settings.autoAnswer) return
        // Skip tiny filler sounds like "uh", "yeah", "ok" to save latency and free-tier quota.
        val wordCount = trimmed.split(Regex("\\s+")).count { it.isNotBlank() }
        if (trimmed.length < 8 && wordCount < 2) return
        askQuestion(trimmed)
    }

    fun askQuestion(rawQuestion: String, overrideMode: AnswerMode? = null) {
        val question = rawQuestion.trim()
        if (question.isEmpty()) return

        val state = _uiState.value
        val mode = overrideMode ?: state.settings.answerMode
        if (state.settings.apiKey.isBlank()) {
            _uiState.update {
                it.copy(
                    lastQuestion = question,
                    errorMessage = "Add your free Gemini API key in Settings to generate instant answers."
                )
            }
            return
        }

        answerJob?.cancel()
        geminiClient.cancelActiveStream()

        answerJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    lastQuestion = question,
                    streamingAnswer = "",
                    isGenerating = true,
                    currentFirstTokenMs = null,
                    currentTotalMs = null,
                    errorMessage = null
                )
            }
            try {
                val activeDocs = docRepo.getActiveDocumentsContent()
                val docContext = DocumentRetriever.buildContext(activeDocs, question)
                val docNames = activeDocs.map { it.name }
                val recentPairs = _uiState.value.history.take(2).reversed().map { it.question to it.answer }

                _uiState.update { it.copy(currentDocsUsed = docNames) }

                val result = geminiClient.streamAnswer(
                    apiKey = state.settings.apiKey,
                    modelId = state.settings.modelId,
                    question = question,
                    documentContext = docContext,
                    mode = mode,
                    language = state.settings.answerLanguage,
                    customRoleContext = state.settings.customRoleContext,
                    recentHistory = recentPairs,
                    onDelta = { accumulated, firstMs ->
                        _uiState.update {
                            it.copy(
                                streamingAnswer = accumulated,
                                currentFirstTokenMs = firstMs
                            )
                        }
                    }
                )

                val entry = QaEntry(
                    id = UUID.randomUUID().toString(),
                    question = question,
                    answer = result.fullText,
                    mode = mode,
                    modelUsed = state.settings.modelId,
                    firstTokenMs = result.firstTokenMs,
                    totalMs = result.totalMs,
                    docNamesUsed = docNames
                )

                _uiState.update { current ->
                    current.copy(
                        streamingAnswer = result.fullText,
                        isGenerating = false,
                        currentFirstTokenMs = result.firstTokenMs,
                        currentTotalMs = result.totalMs,
                        history = (listOf(entry) + current.history).take(25)
                    )
                }
            } catch (_: CancellationException) {
                // Superseded by a newer live question.
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        errorMessage = e.message ?: "Failed to get answer from Gemini."
                    )
                }
            }
        }
    }

    fun selectAnswerMode(mode: AnswerMode) {
        prefs.setAnswerMode(mode)
        _uiState.update { it.copy(settings = it.settings.copy(answerMode = mode)) }
    }

    fun dismissTipBanner() {
        prefs.setTipDismissed(true)
        _uiState.update { it.copy(settings = it.settings.copy(tipDismissed = true)) }
    }

    fun saveSettings(updated: AppSettings) {
        prefs.saveSettings(updated)
        speechListener.updateConfig(updated.speechLanguage.tag, updated.silenceTimeoutMs)
        _uiState.update {
            it.copy(
                settings = updated,
                infoMessage = "Settings saved on this device.",
                errorMessage = null
            )
        }
    }

    fun testGeminiConnection(apiKey: String, modelId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingKey = true, connectionTestResult = null) }
            val result = geminiClient.testConnection(apiKey, modelId)
            _uiState.update { it.copy(isTestingKey = false, connectionTestResult = result) }
        }
    }

    fun uploadDocument(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isUploadingDoc = true, errorMessage = null, infoMessage = null) }
            try {
                val added = docRepo.addDocumentFromUri(uri)
                val docs = docRepo.listDocuments()
                _uiState.update {
                    it.copy(
                        documents = docs,
                        isUploadingDoc = false,
                        infoMessage = "Added \"${added.name}\" (${added.wordCount} words)."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isUploadingDoc = false,
                        errorMessage = e.message ?: "Could not read that document."
                    )
                }
            }
        }
    }

    fun toggleDocument(docId: String, active: Boolean) {
        viewModelScope.launch {
            val docs = docRepo.toggleActive(docId, active)
            _uiState.update { it.copy(documents = docs) }
        }
    }

    fun deleteDocument(docId: String) {
        viewModelScope.launch {
            val docs = docRepo.deleteDocument(docId)
            _uiState.update { it.copy(documents = docs, infoMessage = "Document removed.") }
        }
    }

    fun openDocumentPreview(doc: DocumentItem) {
        viewModelScope.launch {
            val text = docRepo.readDocumentText(doc.id)
            _uiState.update {
                it.copy(
                    previewDocTitle = doc.name,
                    previewDocText = text.ifBlank { doc.preview }
                )
            }
        }
    }

    fun closeDocumentPreview() {
        _uiState.update { it.copy(previewDocTitle = null, previewDocText = null) }
    }

    fun clearAnswer() {
        answerJob?.cancel()
        geminiClient.cancelActiveStream()
        _uiState.update {
            it.copy(
                lastQuestion = "",
                partialTranscript = "",
                streamingAnswer = "",
                isGenerating = false,
                currentFirstTokenMs = null,
                currentTotalMs = null,
                errorMessage = null
            )
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    fun clearHistory() {
        _uiState.update { it.copy(history = emptyList()) }
    }

    override fun onCleared() {
        answerJob?.cancel()
        geminiClient.cancelActiveStream()
        speechListener.destroy()
        super.onCleared()
    }
}
