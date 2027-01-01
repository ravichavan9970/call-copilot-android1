package com.callcopilot.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import com.callcopilot.app.data.AnswerMode
import com.callcopilot.app.data.AppSettings
import com.callcopilot.app.data.DocumentItem
import kotlinx.coroutines.flow.StateFlow

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val engine: CopilotEngine = (application as CallCopilotApp).copilotEngine
    val uiState: StateFlow<CopilotUiState> = engine.uiState

    fun startListening() = engine.startListeningFromForeground()
    fun pauseListening(statusText: String? = null) {
        if (statusText != null) engine.pauseListening(statusText) else engine.pauseListening()
    }
    fun stopSession() = engine.stopSession()
    fun askNow() = engine.askNowMidUtterance()
    fun askQuestion(question: String, overrideMode: AnswerMode? = null) =
        engine.askQuestion(question, overrideMode)
    fun selectAnswerMode(mode: AnswerMode) = engine.selectAnswerMode(mode)
    fun dismissTipBanner() = engine.dismissTipBanner()
    fun toggleFloatingHud() = engine.toggleFloatingHud()
    fun markPendingAutoShowHud() = engine.markPendingAutoShowHud()
    fun setIgnoreOwnVoiceQuick(enabled: Boolean) = engine.setIgnoreOwnVoiceQuick(enabled)
    fun setQuestionsOnlyQuick(enabled: Boolean) = engine.setQuestionsOnlyQuick(enabled)
    fun setCustomSystemPromptEnabledQuick(enabled: Boolean) = engine.setCustomSystemPromptEnabledQuick(enabled)
    fun saveCustomSystemPrompt(prompt: String, enabled: Boolean) = engine.saveCustomSystemPrompt(prompt, enabled)
    fun setHrLiveCallMode(enabled: Boolean) = engine.setHrLiveCallMode(enabled)
    fun setSecondDeviceMode(enabled: Boolean) = engine.setSecondDeviceMode(enabled)
    fun saveSettings(updated: AppSettings) = engine.saveSettings(updated)
    fun testGeminiConnection(apiKey: String, modelId: String) =
        engine.testGeminiConnection(apiKey, modelId)
    fun uploadDocument(uri: Uri) = engine.uploadDocument(uri)
    fun toggleDocument(docId: String, active: Boolean) = engine.toggleDocument(docId, active)
    fun deleteDocument(docId: String) = engine.deleteDocument(docId)
    fun openDocumentPreview(doc: DocumentItem) = engine.openDocumentPreview(doc)
    fun closeDocumentPreview() = engine.closeDocumentPreview()
    fun clearAnswer() = engine.clearAnswer()
    fun clearHistory() = engine.clearHistory()
    fun clearMessages() = engine.clearMessages()
    fun refreshPermissions() = engine.refreshPermissionsAndAudioState()
}
