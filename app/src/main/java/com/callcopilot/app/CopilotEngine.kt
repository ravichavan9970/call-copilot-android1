package com.callcopilot.app

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.callcopilot.app.ai.ConnectionTestResult
import com.callcopilot.app.ai.GeminiClient
import com.callcopilot.app.call.CallStateMonitor
import com.callcopilot.app.data.AnswerMode
import com.callcopilot.app.data.AppSettings
import com.callcopilot.app.data.AudioCaptureEngineMode
import com.callcopilot.app.data.CallStatus
import com.callcopilot.app.data.DocumentItem
import com.callcopilot.app.data.DocumentRepository
import com.callcopilot.app.data.DocumentRetriever
import com.callcopilot.app.data.QaEntry
import com.callcopilot.app.data.SecurePreferences
import com.callcopilot.app.overlay.FloatingHudController
import com.callcopilot.app.service.CallCopilotService
import com.callcopilot.app.speech.AudioEffectsStatus
import com.callcopilot.app.speech.AudioRecordEngine
import com.callcopilot.app.speech.ContinuousSpeechListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

data class CopilotUiState(
    val settings: AppSettings = AppSettings(),
    val documents: List<DocumentItem> = emptyList(),
    val isSessionActive: Boolean = false,
    val isHrServiceArmed: Boolean = false,
    val isListening: Boolean = false,
    val isSpeakingDetected: Boolean = false,
    val micLevel: Float = 0f,
    val listenerStatus: String = "Ready",
    val effectsStatus: AudioEffectsStatus = AudioEffectsStatus(),
    val callStatus: CallStatus = CallStatus.IDLE,
    val isSpeakerphoneOn: Boolean = false,
    val hasMicPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val hasPhoneStatePermission: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val isHudVisible: Boolean = false,
    val needsCallConsentPrompt: Boolean = false,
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

/**
 * App-scoped runtime coordinator shared by MainActivity, CallCopilotService,
 * CallStateMonitor, and FloatingHudController so live state survives switching apps.
 */
class CopilotEngine(private val application: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = SecurePreferences(application)
    private val docRepo = DocumentRepository(application)
    private val geminiClient = GeminiClient()

    private val _uiState = MutableStateFlow(
        CopilotUiState(settings = prefs.loadSettings())
    )
    val uiState: StateFlow<CopilotUiState> = _uiState.asStateFlow()

    private var answerJob: Job? = null
    private var speakerPollJob: Job? = null
    private var serviceWatchdogJob: Job? = null
    private val sessionToken = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    private var servicePromotedForToken: Long = -1L
    @Volatile
    private var pendingAutoShowHud: Boolean = false
    private var previousCallStatus: CallStatus = CallStatus.IDLE

    private val callStateMonitor = CallStateMonitor(application) { newStatus ->
        handleCallStatusChanged(newStatus)
    }

    private val hudController = FloatingHudController(
        context = application,
        onTogglePause = {
            if (_uiState.value.isListening) pauseListening() else resumeOrOpenApp()
        },
        onCycleMode = {
            val modes = AnswerMode.entries
            val next = modes[(modes.indexOf(_uiState.value.settings.answerMode) + 1) % modes.size]
            selectAnswerMode(next)
        },
        onConfirmConsentAndStart = {
            confirmCallConsentAndListenFromHud()
        },
        onOpenApp = {
            openMainActivity()
        },
        onDismissTemporarily = {
            dismissHudTemporarily()
        },
        onAttachStateChanged = { visible, errorMsg ->
            _uiState.update { current ->
                current.copy(
                    isHudVisible = visible,
                    errorMessage = errorMsg ?: current.errorMessage
                )
            }
        }
    )

    private val audioRecordEngine = AudioRecordEngine(
        context = application,
        scope = scope,
        onUtteranceReady = { wavBytes, durationMs ->
            handleVadUtterance(wavBytes, durationMs)
        },
        onRmsLevel = { level ->
            _uiState.update { it.copy(micLevel = level) }
        },
        onSpeechActive = { speaking ->
            _uiState.update { it.copy(isSpeakingDetected = speaking) }
        },
        onEffectsStatus = { effects ->
            _uiState.update { current ->
                // Let the single dedicated LiveScreen banner & collapsed HUD pill reflect micSilencedByOs
                // without duplicating a separate errorMessage card everywhere.
                val cleanedError = if (current.errorMessage?.startsWith("Your phone muted the mic") == true) {
                    null
                } else {
                    current.errorMessage
                }
                current.copy(
                    effectsStatus = effects,
                    errorMessage = cleanedError
                )
            }
        },
        onStatusChanged = { status ->
            _uiState.update { current ->
                // Preserve "Answering..." while Gemini is streaming unless OS muted or waiting for mic.
                if (current.isGenerating && (status == "Listening to HR..." || status == "Hearing HR...")) {
                    current
                } else {
                    current.copy(listenerStatus = status)
                }
            }
        },
        onError = { err ->
            _uiState.update {
                it.copy(
                    isListening = false,
                    micLevel = 0f,
                    listenerStatus = if (it.isHrServiceArmed) "Armed — Waiting for call" else "Stopped",
                    errorMessage = err
                )
            }
        }
    )

    private val speechListener = ContinuousSpeechListener(
        context = application,
        onPartialText = { partial ->
            _uiState.update { it.copy(partialTranscript = partial) }
        },
        onFinalText = { finalText ->
            handleRecognizedTextUtterance(finalText)
        },
        onRmsChanged = { rms ->
            _uiState.update { it.copy(micLevel = rms) }
        },
        onStatusChanged = { status ->
            _uiState.update { current ->
                if (current.isGenerating) current else current.copy(listenerStatus = status)
            }
        },
        onFatalError = { error ->
            _uiState.update {
                it.copy(
                    isListening = false,
                    micLevel = 0f,
                    listenerStatus = if (it.isHrServiceArmed) "Armed — Waiting for call" else "Stopped",
                    errorMessage = error
                )
            }
        }
    )

    init {
        refreshDocuments()
        refreshPermissionsAndAudioState()
        if (_uiState.value.settings.autoDetectCalls || _uiState.value.settings.hrLiveCallMode) {
            callStateMonitor.start()
        }
        startSpeakerphoneMonitor()

        scope.launch {
            _uiState.collect { state ->
                if (hudController.isShowing()) {
                    hudController.update(state)
                }
            }
        }
    }

    fun currentSessionToken(): Long = sessionToken.get()

    fun markServicePromoted() {
        servicePromotedForToken = sessionToken.get()
        serviceWatchdogJob?.cancel()
        _uiState.update { it.copy(isSessionActive = true, isHrServiceArmed = it.settings.hrLiveCallMode) }
    }

    fun markServiceArmed() {
        servicePromotedForToken = sessionToken.get()
        serviceWatchdogJob?.cancel()
        _uiState.update {
            it.copy(
                isSessionActive = true,
                isHrServiceArmed = true,
                isListening = false,
                listenerStatus = if (it.callStatus == CallStatus.ACTIVE) {
                    "Call active — starting..."
                } else {
                    "Armed — Waiting for call"
                }
            )
        }
        // If a call is already active when HR Live Call Mode finishes arming, begin capture right away.
        if (_uiState.value.callStatus == CallStatus.ACTIVE && hasMicPermission()) {
            startCaptureInternal()
        }
    }

    fun onForegroundServiceFailed(reason: String) {
        serviceWatchdogJob?.cancel()
        _uiState.update { it.copy(isHrServiceArmed = false, infoMessage = reason) }
        // Fall back to direct in-app capture so Start Live Listening still works.
        if (_uiState.value.isSessionActive && !_uiState.value.isListening && _uiState.value.callStatus == CallStatus.ACTIVE) {
            startCaptureInternal()
        }
    }

    fun markPendingAutoShowHud() {
        pendingAutoShowHud = true
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(application, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun hasNotificationPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(application, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    fun refreshPermissionsAndAudioState() {
        val hasMic = hasMicPermission()
        val hasNotif = hasNotificationPermission()
        val hasPhone = callStateMonitor.hasPhoneStatePermission()
        val hasOverlay = hudController.canDrawOverlays()
        val speakerOn = callStateMonitor.isSpeakerphoneOn()
        val showingNow = hudController.isShowing()
        _uiState.update {
            it.copy(
                hasMicPermission = hasMic,
                hasNotificationPermission = hasNotif,
                hasPhoneStatePermission = hasPhone,
                hasOverlayPermission = hasOverlay,
                isSpeakerphoneOn = speakerOn,
                isHudVisible = showingNow
            )
        }
        val state = _uiState.value
        if (hasPhone && (state.settings.autoDetectCalls || state.settings.hrLiveCallMode)) {
            callStateMonitor.start()
        }
        // Automatically enable & show HUD right after the user returns from granting overlay permission.
        if (hasOverlay && pendingAutoShowHud) {
            pendingAutoShowHud = false
            val updated = _uiState.value.settings.copy(floatingHudEnabled = true)
            prefs.setFloatingHudEnabled(true)
            _uiState.update { it.copy(settings = updated) }
            hudController.show(_uiState.value, resetPosition = true)
        } else if (hasOverlay && _uiState.value.settings.floatingHudEnabled && _uiState.value.isListening && !showingNow) {
            // Recover automatically if the OS/OEM silently killed the overlay while listening.
            hudController.show(_uiState.value, resetPosition = false)
        }
    }

    private fun startSpeakerphoneMonitor() {
        speakerPollJob?.cancel()
        speakerPollJob = scope.launch {
            while (isActive) {
                val state = _uiState.value
                if (state.isSessionActive || state.isHrServiceArmed || state.callStatus != CallStatus.IDLE || hudController.isShowing()) {
                    val spk = callStateMonitor.isSpeakerphoneOn()
                    if (spk != state.isSpeakerphoneOn) {
                        _uiState.update { it.copy(isSpeakerphoneOn = spk) }
                    }
                    // Self-heal Floating HUD if the OS detached it mid-session.
                    if (state.isListening && state.settings.floatingHudEnabled &&
                        hudController.canDrawOverlays() && !hudController.isShowing()
                    ) {
                        hudController.show(_uiState.value, resetPosition = false)
                    }
                }
                delay(1500L)
            }
        }
    }

    private fun handleCallStatusChanged(newStatus: CallStatus) {
        val prev = previousCallStatus
        previousCallStatus = newStatus
        val speakerOn = callStateMonitor.isSpeakerphoneOn()
        val state = _uiState.value

        // In 2nd Device / Laptop Mode, no SIM call is holding this phone's mic — bypass call-state pausing & prompts.
        if (state.settings.secondDeviceMode) {
            _uiState.update {
                it.copy(
                    callStatus = newStatus,
                    isSpeakerphoneOn = speakerOn,
                    needsCallConsentPrompt = false
                )
            }
            return
        }

        when (newStatus) {
            CallStatus.RINGING -> {
                _uiState.update {
                    it.copy(
                        callStatus = CallStatus.RINGING,
                        isSpeakerphoneOn = speakerOn,
                        listenerStatus = "Incoming call ringing..."
                    )
                }
                if (state.settings.hrLiveCallMode && state.settings.floatingHudEnabled && hudController.canDrawOverlays()) {
                    hudController.show(_uiState.value, resetPosition = false)
                }
            }

            CallStatus.ACTIVE -> {
                if (state.settings.hrLiveCallMode) {
                    val micOk = hasMicPermission()
                    if (state.isListening) {
                        _uiState.update {
                            it.copy(
                                callStatus = CallStatus.ACTIVE,
                                isSpeakerphoneOn = speakerOn,
                                needsCallConsentPrompt = false
                            )
                        }
                    } else if (micOk && (CallCopilotService.isServiceRunning || state.isHrServiceArmed)) {
                        // Service was armed from foreground — start AudioRecord with zero taps during the call!
                        CallCopilotService.cancelCallStartPromptNotification(application)
                        _uiState.update {
                            it.copy(
                                callStatus = CallStatus.ACTIVE,
                                isSpeakerphoneOn = speakerOn,
                                needsCallConsentPrompt = false,
                                listenerStatus = "Starting mic for HR call..."
                            )
                        }
                        startCaptureInternal()
                    } else if (micOk) {
                        // Best effort if app wasn't armed yet (Android 14+ may block background FGS start).
                        val token = sessionToken.incrementAndGet()
                        val started = CallCopilotService.startService(application, token)
                        if (started) {
                            _uiState.update {
                                it.copy(
                                    callStatus = CallStatus.ACTIVE,
                                    isSpeakerphoneOn = speakerOn,
                                    isSessionActive = true,
                                    needsCallConsentPrompt = false,
                                    listenerStatus = "Starting mic for HR call..."
                                )
                            }
                        } else {
                            CallCopilotService.showCallStartPromptNotification(application)
                            _uiState.update {
                                it.copy(
                                    callStatus = CallStatus.ACTIVE,
                                    isSpeakerphoneOn = speakerOn,
                                    needsCallConsentPrompt = true,
                                    listenerStatus = "Tap notification to start listening"
                                )
                            }
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                callStatus = CallStatus.ACTIVE,
                                isSpeakerphoneOn = speakerOn,
                                needsCallConsentPrompt = true,
                                listenerStatus = "Mic permission required"
                            )
                        }
                    }
                } else {
                    val shouldPromptConsent = !state.isListening
                    _uiState.update {
                        it.copy(
                            callStatus = CallStatus.ACTIVE,
                            isSpeakerphoneOn = speakerOn,
                            needsCallConsentPrompt = shouldPromptConsent,
                            listenerStatus = if (it.isListening) {
                                "Listening to HR..."
                            } else {
                                "Call detected — turn on speakerphone & confirm consent"
                            }
                        )
                    }
                }
                if (state.settings.floatingHudEnabled && hudController.canDrawOverlays()) {
                    hudController.show(_uiState.value, resetPosition = false)
                }
            }

            CallStatus.IDLE -> {
                CallCopilotService.cancelCallStartPromptNotification(application)
                val wasInCall = prev == CallStatus.ACTIVE || prev == CallStatus.RINGING
                val keepArmed = state.settings.hrLiveCallMode && CallCopilotService.isServiceRunning
                _uiState.update {
                    it.copy(
                        callStatus = CallStatus.IDLE,
                        isSpeakerphoneOn = speakerOn,
                        needsCallConsentPrompt = false
                    )
                }
                if (wasInCall && state.settings.autoPauseOnCallEnd && state.isListening) {
                    pauseListening(
                        if (keepArmed) "Call ended — Armed for next call"
                        else "Call ended — Listening paused"
                    )
                } else if (wasInCall && keepArmed && !state.isListening) {
                    _uiState.update { it.copy(listenerStatus = "Armed — Waiting for call") }
                }
            }
        }
    }

    fun setSecondDeviceMode(enabled: Boolean) {
        prefs.setSecondDeviceMode(enabled)
        if (enabled) {
            prefs.setHrLiveCallMode(false)
            CallCopilotService.cancelCallStartPromptNotification(application)
            // Tuck HUD away so the Live screen stays completely clear next to a laptop or 2nd phone.
            hudController.hide()
            val updated = _uiState.value.settings.copy(
                secondDeviceMode = true,
                hrLiveCallMode = false
            )
            _uiState.update {
                it.copy(
                    settings = updated,
                    isHrServiceArmed = false,
                    needsCallConsentPrompt = false,
                    isHudVisible = false,
                    errorMessage = null
                )
            }
            if (!hasMicPermission()) {
                _uiState.update {
                    it.copy(infoMessage = "Grant Microphone permission to start 2nd Device / Laptop Mode.")
                }
                return
            }
            startListeningFromForeground(showHud = false)
            _uiState.update {
                it.copy(infoMessage = "2nd Device / Laptop Mode ON — screen stays awake, call auto-pause bypassed.")
            }
        } else {
            val updated = _uiState.value.settings.copy(secondDeviceMode = false)
            _uiState.update { it.copy(settings = updated) }
            if (!_uiState.value.settings.hrLiveCallMode && _uiState.value.isSessionActive) {
                stopSession(fromService = false)
            }
            _uiState.update { it.copy(infoMessage = "2nd Device / Laptop Mode turned off.") }
        }
    }

    fun setHrLiveCallMode(enabled: Boolean) {
        prefs.setHrLiveCallMode(enabled)
        if (enabled) {
            prefs.setSecondDeviceMode(false)
            prefs.setAutoDetectCalls(true)
            prefs.setFloatingHudEnabled(true)
            val updated = _uiState.value.settings.copy(
                hrLiveCallMode = true,
                secondDeviceMode = false,
                autoDetectCalls = true,
                floatingHudEnabled = true
            )
            _uiState.update {
                it.copy(
                    settings = updated,
                    errorMessage = null
                )
            }
            if (callStateMonitor.hasPhoneStatePermission()) {
                callStateMonitor.start()
            }
            if (!hasMicPermission()) {
                _uiState.update {
                    it.copy(
                        isHrServiceArmed = false,
                        infoMessage = "Grant Microphone permission in Settings to arm HR Live Call Mode."
                    )
                }
                return
            }
            if (_uiState.value.callStatus == CallStatus.ACTIVE) {
                startListeningFromForeground(showHud = true)
                return
            }
            val token = sessionToken.incrementAndGet()
            servicePromotedForToken = -1L
            _uiState.update {
                it.copy(
                    isSessionActive = true,
                    isHrServiceArmed = true,
                    listenerStatus = "Arming HR Live Call Mode..."
                )
            }
            val armed = CallCopilotService.armService(application, token)
            if (armed) {
                serviceWatchdogJob?.cancel()
                serviceWatchdogJob = scope.launch {
                    delay(1200L)
                    if (sessionToken.get() == token && servicePromotedForToken != token && _uiState.value.settings.hrLiveCallMode) {
                        _uiState.update {
                            it.copy(
                                isHrServiceArmed = true,
                                listenerStatus = "Armed — Waiting for call"
                            )
                        }
                    }
                }
                _uiState.update {
                    it.copy(
                        infoMessage = if (hudController.canDrawOverlays()) {
                            "HR Live Call Mode armed — auto-starts on next call."
                        } else {
                            "HR Live Call Mode armed! Grant Floating HUD overlay for on-screen answers."
                        }
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isHrServiceArmed = false,
                        infoMessage = "System blocked standby service; open Battery → Unrestricted in App Info."
                    )
                }
            }
        } else {
            val updated = _uiState.value.settings.copy(hrLiveCallMode = false)
            _uiState.update {
                it.copy(
                    settings = updated,
                    isHrServiceArmed = false
                )
            }
            if (!_uiState.value.isListening) {
                stopSession(fromService = false)
            }
            _uiState.update { it.copy(infoMessage = "HR Live Call Mode turned off.") }
        }
    }

    fun startListeningFromForeground(showHud: Boolean = !_uiState.value.settings.secondDeviceMode) {
        CallCopilotService.cancelCallStartPromptNotification(application)
        val token = sessionToken.incrementAndGet()
        servicePromotedForToken = -1L
        val state = _uiState.value

        _uiState.update {
            it.copy(
                isSessionActive = true,
                isHrServiceArmed = state.settings.hrLiveCallMode,
                needsCallConsentPrompt = false,
                errorMessage = null,
                listenerStatus = "Starting microphone..."
            )
        }

        val startedService = CallCopilotService.startService(application, token)
        if (!startedService) {
            // Fall back cleanly to direct in-app capture if OEM/OS blocked startForegroundService.
            _uiState.update {
                it.copy(infoMessage = "Background service blocked by system; listening inside app.")
            }
            startCaptureInternal()
        } else {
            // Watchdog: if the service does not bind/promote within 1.2s, start capture directly.
            serviceWatchdogJob?.cancel()
            serviceWatchdogJob = scope.launch {
                delay(1200L)
                if (sessionToken.get() == token && servicePromotedForToken != token &&
                    _uiState.value.isSessionActive && !_uiState.value.isListening
                ) {
                    startCaptureInternal()
                }
            }
        }

        if (showHud && state.settings.floatingHudEnabled && hudController.canDrawOverlays()) {
            hudController.show(_uiState.value, resetPosition = false)
        }
    }

    internal fun startCaptureInternal() {
        val state = _uiState.value
        _uiState.update {
            it.copy(
                isSessionActive = true,
                isListening = true,
                needsCallConsentPrompt = false,
                errorMessage = null,
                partialTranscript = ""
            )
        }
        when (state.settings.audioEngineMode) {
            AudioCaptureEngineMode.GEMINI_AUDIO_VAD -> {
                speechListener.stop(notifyStatus = false)
                audioRecordEngine.start(
                    enableAec = state.settings.enableAecAndNs,
                    enableNoiseSuppressor = state.settings.enableNoiseSuppressor,
                    silenceTimeoutMs = state.settings.silenceTimeoutMs
                )
            }
            AudioCaptureEngineMode.ANDROID_SPEECH_RECOGNIZER -> {
                audioRecordEngine.stop(notifyStatus = false)
                speechListener.start(
                    languageTag = state.settings.speechLanguage.tag,
                    silenceTimeoutMs = state.settings.silenceTimeoutMs
                )
            }
        }
    }

    fun pauseListening(statusText: String = if (_uiState.value.isHrServiceArmed) "Armed — Waiting for call" else "Paused") {
        serviceWatchdogJob?.cancel()
        audioRecordEngine.stop(notifyStatus = false)
        speechListener.stop(notifyStatus = false)
        _uiState.update {
            it.copy(
                isListening = false,
                isSpeakingDetected = false,
                micLevel = 0f,
                partialTranscript = "",
                listenerStatus = statusText
            )
        }
    }

    fun resumeListening() {
        if (!_uiState.value.isSessionActive && !_uiState.value.isHrServiceArmed) {
            openMainActivity()
            return
        }
        startCaptureInternal()
    }

    private fun resumeOrOpenApp() {
        if (_uiState.value.isSessionActive || _uiState.value.isHrServiceArmed) {
            startCaptureInternal()
        } else {
            openMainActivity(autoPromptStart = true)
        }
    }

    private fun confirmCallConsentAndListenFromHud() {
        _uiState.update { it.copy(needsCallConsentPrompt = false) }
        if (_uiState.value.isSessionActive || _uiState.value.isHrServiceArmed) {
            startCaptureInternal()
        } else {
            // Android 14+ requires starting a new microphone foreground service from the foreground UI.
            openMainActivity(autoPromptStart = true)
        }
    }

    fun stopSession(fromService: Boolean = false) {
        val stopToken = sessionToken.incrementAndGet()
        serviceWatchdogJob?.cancel()
        CallCopilotService.cancelCallStartPromptNotification(application)
        // Keep any already-in-flight answer streaming cleanly instead of cutting it off mid-sentence.
        audioRecordEngine.stop(notifyStatus = false)
        speechListener.stop(notifyStatus = false)
        hudController.hide()
        if (!fromService) {
            CallCopilotService.stopService(application, stopToken)
        }
        _uiState.update {
            it.copy(
                isSessionActive = false,
                isHrServiceArmed = false,
                isListening = false,
                isSpeakingDetected = false,
                isHudVisible = false,
                micLevel = 0f,
                partialTranscript = "",
                needsCallConsentPrompt = false,
                listenerStatus = if (it.isGenerating) "Finishing answer..." else "Ready"
            )
        }
    }

    fun askNowMidUtterance() {
        if (_uiState.value.settings.audioEngineMode == AudioCaptureEngineMode.GEMINI_AUDIO_VAD) {
            audioRecordEngine.flushNow()
        } else {
            val text = _uiState.value.partialTranscript.ifBlank { _uiState.value.lastQuestion }
            if (text.isNotBlank()) askQuestion(text)
        }
    }

    fun forceShowFloatingHud() {
        if (!hudController.canDrawOverlays()) {
            _uiState.update {
                it.copy(
                    hasOverlayPermission = false,
                    infoMessage = "Grant 'Display over other apps' permission in Settings to show the Floating HUD."
                )
            }
            return
        }
        val updated = _uiState.value.settings.copy(floatingHudEnabled = true)
        prefs.setFloatingHudEnabled(true)
        _uiState.update { it.copy(settings = updated, hasOverlayPermission = true, errorMessage = null) }
        hudController.show(_uiState.value, resetPosition = true)
    }

    fun toggleFloatingHud() {
        if (!hudController.canDrawOverlays()) {
            pendingAutoShowHud = true
            _uiState.update {
                it.copy(
                    hasOverlayPermission = false,
                    infoMessage = "Grant 'Display over other apps' permission in Settings to show the Floating HUD."
                )
            }
            return
        }
        if (hudController.isShowing()) {
            hideFloatingHud()
        } else {
            forceShowFloatingHud()
        }
    }

    /** Called by the HUD's ✕ button: closes right now without disabling auto-show for future calls. */
    private fun dismissHudTemporarily() {
        hudController.hide()
        _uiState.update {
            it.copy(
                isHudVisible = false,
                infoMessage = if (it.isSessionActive) "HUD hidden — pull down notification & tap HUD to bring it back." else null
            )
        }
    }

    fun hideFloatingHud() {
        hudController.hide()
        prefs.setFloatingHudEnabled(false)
        _uiState.update {
            it.copy(
                settings = it.settings.copy(floatingHudEnabled = false),
                isHudVisible = false
            )
        }
    }

    fun setIgnoreOwnVoiceQuick(enabled: Boolean) {
        prefs.setIgnoreOwnVoice(enabled)
        _uiState.update {
            it.copy(settings = it.settings.copy(ignoreOwnVoice = enabled))
        }
    }

    fun setQuestionsOnlyQuick(enabled: Boolean) {
        prefs.setQuestionsOnly(enabled)
        _uiState.update {
            it.copy(settings = it.settings.copy(questionsOnly = enabled))
        }
    }

    fun setCustomSystemPromptEnabledQuick(enabled: Boolean) {
        val currentPrompt = _uiState.value.settings.customSystemPrompt.trim()
        if (enabled && currentPrompt.isBlank()) {
            _uiState.update {
                it.copy(infoMessage = "Add your custom system prompt in Settings first, then toggle it ON.")
            }
            return
        }
        prefs.setCustomSystemPromptEnabled(enabled)
        _uiState.update {
            it.copy(
                settings = it.settings.copy(customSystemPromptEnabled = enabled),
                infoMessage = if (enabled) {
                    "Custom prompt ON — overrides defaults on every answer."
                } else {
                    "Custom prompt OFF — using default interview instructions."
                }
            )
        }
    }

    fun saveCustomSystemPrompt(prompt: String, enabled: Boolean) {
        val trimmed = prompt.trim()
        val effectiveEnabled = enabled && trimmed.isNotBlank()
        prefs.setCustomSystemPrompt(trimmed, effectiveEnabled)
        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    customSystemPrompt = trimmed,
                    customSystemPromptEnabled = effectiveEnabled
                ),
                infoMessage = when {
                    trimmed.isBlank() -> "Custom system prompt cleared."
                    effectiveEnabled -> "Custom system prompt saved & active on every answer."
                    else -> "Custom system prompt saved (currently OFF)."
                }
            )
        }
    }

    private fun handleVadUtterance(wavBytes: ByteArray, durationMs: Long) {
        val state = _uiState.value
        if (!state.settings.autoAnswer) {
            _uiState.update { it.copy(listenerStatus = "Captured ${String.format("%.1f", durationMs / 1000.0)}s clip (auto-answer off)") }
            return
        }
        if (state.settings.apiKey.isBlank()) {
            _uiState.update {
                it.copy(errorMessage = "Add your free Gemini API key in Settings to generate instant answers.")
            }
            return
        }

        // Do not let a tiny cough/noise clip (< 1.2s) cancel an answer currently streaming.
        if (state.isGenerating && durationMs < 1200L) {
            return
        }

        answerJob?.cancel()
        val durationLabel = String.format("%.1f", durationMs / 1000.0)

        answerJob = scope.launch {
            _uiState.update {
                it.copy(
                    partialTranscript = "Sending ${durationLabel}s audio clip...",
                    listenerStatus = "Answering...",
                    isGenerating = true,
                    currentFirstTokenMs = null,
                    currentTotalMs = null,
                    errorMessage = null
                )
            }
            try {
                val activeDocs = docRepo.getActiveDocumentsContent()
                val docContext = DocumentRetriever.buildContext(activeDocs, state.settings.customRoleContext)
                val docNames = activeDocs.map { it.name }
                val recentPairs = _uiState.value.history.take(2).reversed().map { it.question to it.answer }
                val activeCustomPrompt = if (state.settings.customSystemPromptEnabled) {
                    state.settings.customSystemPrompt.trim()
                } else {
                    ""
                }

                _uiState.update { it.copy(currentDocsUsed = docNames) }

                val result = geminiClient.streamAudioAnswer(
                    apiKey = state.settings.apiKey,
                    modelId = state.settings.modelId,
                    wavBytes = wavBytes,
                    documentContext = docContext,
                    mode = state.settings.answerMode,
                    language = state.settings.answerLanguage,
                    customRoleContext = state.settings.customRoleContext,
                    customSystemPrompt = activeCustomPrompt,
                    questionsOnly = state.settings.questionsOnly,
                    ignoreOwnVoice = state.settings.ignoreOwnVoice,
                    recentHistory = recentPairs,
                    onSegmentUpdate = { parsed, firstMs ->
                        if (parsed.skipped) {
                            _uiState.update {
                                it.copy(
                                    partialTranscript = "",
                                    listenerStatus = "Skipped noise/small talk (${durationLabel}s)"
                                )
                            }
                        } else {
                            _uiState.update { current ->
                                current.copy(
                                    partialTranscript = if (parsed.answer.isBlank()) parsed.transcript else "",
                                    lastQuestion = parsed.transcript.ifBlank { current.lastQuestion },
                                    streamingAnswer = if (parsed.answer.isNotBlank()) parsed.answer else current.streamingAnswer,
                                    currentFirstTokenMs = firstMs
                                )
                            }
                        }
                    }
                )

                if (result.skipped) {
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            partialTranscript = "",
                            listenerStatus = when {
                                it.isListening -> "Listening to HR..."
                                it.isHrServiceArmed -> "Armed — Waiting for call"
                                else -> "Ready (last clip skipped by filter)"
                            }
                        )
                    }
                    return@launch
                }

                // Auto-fallback: if Gemini transcribed the question cleanly but omitted the answer section,
                // run a fast text-only answer call so the user is never left with an empty Answer card.
                if (result.answer.isBlank()) {
                    if (result.transcript.isNotBlank()) {
                        _uiState.update {
                            it.copy(
                                isGenerating = false,
                                partialTranscript = "",
                                lastQuestion = result.transcript,
                                listenerStatus = "Answering..."
                            )
                        }
                        askQuestion(result.transcript, state.settings.answerMode)
                    } else {
                        _uiState.update {
                            it.copy(
                                isGenerating = false,
                                partialTranscript = "",
                                errorMessage = result.diagnostic
                                    ?: "No answer returned for ${durationLabel}s clip. Try tapping Get Answer, switching to SpeechRecognizer in Settings, or checking Test Key."
                            )
                        }
                    }
                    return@launch
                }

                val questionText = result.transcript.ifBlank { "Live audio question (${durationLabel}s)" }
                val entry = QaEntry(
                    id = UUID.randomUUID().toString(),
                    question = questionText,
                    answer = result.answer,
                    mode = state.settings.answerMode,
                    modelUsed = state.settings.modelId,
                    firstTokenMs = result.firstTokenMs,
                    totalMs = result.totalMs,
                    docNamesUsed = docNames
                )

                _uiState.update { current ->
                    current.copy(
                        partialTranscript = "",
                        lastQuestion = questionText,
                        streamingAnswer = result.answer,
                        isGenerating = false,
                        currentFirstTokenMs = result.firstTokenMs,
                        currentTotalMs = result.totalMs,
                        listenerStatus = when {
                            current.isListening -> "Listening to HR..."
                            current.isHrServiceArmed -> "Armed — Waiting for call"
                            else -> "Ready"
                        },
                        history = (listOf(entry) + current.history).take(30)
                    )
                }
            } catch (_: CancellationException) {
                // Superseded by a newer live utterance.
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        partialTranscript = "",
                        listenerStatus = when {
                            it.isListening -> "Listening to HR..."
                            it.isHrServiceArmed -> "Armed — Waiting for call"
                            else -> "Ready"
                        },
                        errorMessage = e.message ?: "Audio streaming failed."
                    )
                }
            }
        }
    }

    private fun handleRecognizedTextUtterance(text: String) {
        val trimmed = text.trim()
        _uiState.update { it.copy(partialTranscript = "", lastQuestion = trimmed) }
        if (!_uiState.value.settings.autoAnswer) return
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

        answerJob = scope.launch {
            _uiState.update {
                it.copy(
                    lastQuestion = question,
                    partialTranscript = "",
                    streamingAnswer = "",
                    isGenerating = true,
                    currentFirstTokenMs = null,
                    currentTotalMs = null,
                    errorMessage = null,
                    listenerStatus = "Answering..."
                )
            }
            try {
                val activeDocs = docRepo.getActiveDocumentsContent()
                val docContext = DocumentRetriever.buildContext(
                    activeDocs,
                    "${state.settings.customRoleContext} $question".trim()
                )
                val docNames = activeDocs.map { it.name }
                val recentPairs = _uiState.value.history.take(2).reversed().map { it.question to it.answer }
                val activeCustomPrompt = if (state.settings.customSystemPromptEnabled) {
                    state.settings.customSystemPrompt.trim()
                } else {
                    ""
                }

                _uiState.update { it.copy(currentDocsUsed = docNames) }

                val result = geminiClient.streamAnswer(
                    apiKey = state.settings.apiKey,
                    modelId = state.settings.modelId,
                    question = question,
                    documentContext = docContext,
                    mode = mode,
                    language = state.settings.answerLanguage,
                    customRoleContext = state.settings.customRoleContext,
                    customSystemPrompt = activeCustomPrompt,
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
                        listenerStatus = when {
                            current.isListening -> "Listening to HR..."
                            current.isHrServiceArmed -> "Armed — Waiting for call"
                            else -> "Ready"
                        },
                        history = (listOf(entry) + current.history).take(30)
                    )
                }
            } catch (_: CancellationException) {
                // Superseded by a newer live question.
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isGenerating = false,
                        listenerStatus = when {
                            it.isListening -> "Listening to HR..."
                            it.isHrServiceArmed -> "Armed — Waiting for call"
                            else -> "Ready"
                        },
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
        val old = _uiState.value.settings
        prefs.saveSettings(updated)
        audioRecordEngine.updateSilenceTimeout(updated.silenceTimeoutMs)
        speechListener.updateConfig(updated.speechLanguage.tag, updated.silenceTimeoutMs)

        if (updated.autoDetectCalls || updated.hrLiveCallMode) {
            callStateMonitor.start()
        } else {
            callStateMonitor.stop()
        }

        _uiState.update {
            it.copy(
                settings = updated,
                hasOverlayPermission = hudController.canDrawOverlays(),
                infoMessage = "Settings saved on this device.",
                errorMessage = null
            )
        }

        if (old.hrLiveCallMode != updated.hrLiveCallMode) {
            setHrLiveCallMode(updated.hrLiveCallMode)
        }

        if (updated.floatingHudEnabled && !updated.secondDeviceMode && hudController.canDrawOverlays()) {
            hudController.show(_uiState.value, resetPosition = true)
        } else if ((!updated.floatingHudEnabled || updated.secondDeviceMode) && hudController.isShowing()) {
            hudController.hide()
        }

        // If the user switched audio engine, NoiseSuppressor, or AEC while actively listening, seamlessly restart capture.
        if (_uiState.value.isListening &&
            (old.audioEngineMode != updated.audioEngineMode ||
                old.enableAecAndNs != updated.enableAecAndNs ||
                old.enableNoiseSuppressor != updated.enableNoiseSuppressor)
        ) {
            pauseListening("Switching audio engine...")
            startCaptureInternal()
        }
    }

    fun testGeminiConnection(apiKey: String, modelId: String) {
        scope.launch {
            _uiState.update { it.copy(isTestingKey = true, connectionTestResult = null) }
            val result = geminiClient.testConnection(apiKey, modelId)
            _uiState.update { it.copy(isTestingKey = false, connectionTestResult = result) }
        }
    }

    fun refreshDocuments() {
        scope.launch {
            val docs = docRepo.listDocuments()
            _uiState.update { it.copy(documents = docs) }
        }
    }

    fun uploadDocument(uri: Uri) {
        scope.launch {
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
        scope.launch {
            val docs = docRepo.toggleActive(docId, active)
            _uiState.update { it.copy(documents = docs) }
        }
    }

    fun deleteDocument(docId: String) {
        scope.launch {
            val docs = docRepo.deleteDocument(docId)
            _uiState.update { it.copy(documents = docs, infoMessage = "Document removed.") }
        }
    }

    fun openDocumentPreview(doc: DocumentItem) {
        scope.launch {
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
        _uiState.update {
            it.copy(
                lastQuestion = "",
                partialTranscript = "",
                streamingAnswer = "",
                isGenerating = false,
                currentFirstTokenMs = null,
                currentTotalMs = null,
                errorMessage = null,
                listenerStatus = when {
                    it.isListening -> "Listening to HR..."
                    it.isHrServiceArmed -> "Armed — Waiting for call"
                    else -> "Ready"
                }
            )
        }
    }

    fun reportError(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    fun clearHistory() {
        _uiState.update { it.copy(history = emptyList()) }
    }

    private fun openMainActivity(autoPromptStart: Boolean = false) {
        val intent = Intent(application, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (autoPromptStart) putExtra(MainActivity.EXTRA_PROMPT_START_LISTENING, true)
        }
        runCatching { application.startActivity(intent) }
    }
}
