package com.callcopilot.app.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.concurrent.atomic.AtomicLong

class ContinuousSpeechListener(
    private val context: Context,
    private val onPartialText: (String) -> Unit,
    private val onFinalText: (String) -> Unit,
    private val onRmsChanged: (Float) -> Unit,
    private val onStatusChanged: (String) -> Unit,
    private val onFatalError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sessionGen = AtomicLong(0L)
    private var recognizer: SpeechRecognizer? = null
    @Volatile
    private var isListening = false
    private var languageTag: String = "en-IN"
    private var silenceTimeoutMs: Long = 1100L
    private var consecutiveErrors = 0

    private val restartRunnable = Runnable {
        if (isListening) {
            beginRecognitionSession()
        }
    }

    fun start(languageTag: String, silenceTimeoutMs: Long) {
        val myGen = sessionGen.incrementAndGet()
        this.languageTag = languageTag
        this.silenceTimeoutMs = silenceTimeoutMs.coerceIn(800L, 2500L)
        this.consecutiveErrors = 0
        this.isListening = true
        mainHandler.removeCallbacks(restartRunnable)

        mainHandler.post {
            if (sessionGen.get() != myGen || !isListening) return@post
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                isListening = false
                onFatalError("Speech recognition service is not available on this device. Install or enable Google Speech Services.")
                return@post
            }
            onStatusChanged("Listening...")
            ensureRecognizer()
            beginRecognitionSession()
        }
    }

    fun stop(notifyStatus: Boolean = true) {
        val myGen = sessionGen.incrementAndGet()
        isListening = false
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.post {
            // Do not cancel or overwrite status if a newer start() already happened.
            if (sessionGen.get() != myGen) return@post
            try {
                recognizer?.cancel()
            } catch (_: Exception) {
            }
            onRmsChanged(0f)
            if (notifyStatus) onStatusChanged("Paused")
        }
    }

    fun destroy() {
        sessionGen.incrementAndGet()
        isListening = false
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.post {
            try {
                recognizer?.destroy()
            } catch (_: Exception) {
            }
            recognizer = null
        }
    }

    fun updateConfig(languageTag: String, silenceTimeoutMs: Long) {
        this.languageTag = languageTag
        this.silenceTimeoutMs = silenceTimeoutMs.coerceIn(800L, 2500L)
    }

    private fun ensureRecognizer() {
        if (recognizer != null) return
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(listener)
        }
    }

    private fun beginRecognitionSession() {
        if (!isListening) return
        try {
            ensureRecognizer()
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceTimeoutMs)
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                    (silenceTimeoutMs * 0.85f).toLong().coerceAtLeast(650L)
                )
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 500L)
                if (languageTag.isNotBlank()) {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
                }
            }
            recognizer?.startListening(intent)
        } catch (_: Exception) {
            scheduleRestart(700L)
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (!isListening) return
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.postDelayed(restartRunnable, delayMs)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (isListening) onStatusChanged("Listening...")
        }

        override fun onBeginningOfSpeech() {
            if (isListening) onStatusChanged("Hearing speech...")
        }

        override fun onRmsChanged(rmsdB: Float) {
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            onRmsChanged(normalized)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            onRmsChanged(0f)
            if (isListening) onStatusChanged("Processing speech...")
        }

        override fun onError(error: Int) {
            onRmsChanged(0f)
            if (!isListening) return

            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    isListening = false
                    onFatalError("Microphone permission is required to listen.")
                }
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    consecutiveErrors = 0
                    onStatusChanged("Listening...")
                    scheduleRestart(220L)
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    consecutiveErrors++
                    if (consecutiveErrors >= 4) {
                        recreateRecognizer()
                        consecutiveErrors = 0
                    }
                    scheduleRestart(450L)
                }
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> {
                    onStatusChanged("Speech network issue — retrying...")
                    scheduleRestart(900L)
                }
                SpeechRecognizer.ERROR_AUDIO -> {
                    consecutiveErrors++
                    onStatusChanged("Mic busy (another app/call may hold it)...")
                    if (consecutiveErrors >= 3) {
                        recreateRecognizer()
                    }
                    scheduleRestart(900L)
                }
                else -> {
                    consecutiveErrors++
                    if (consecutiveErrors >= 4) {
                        recreateRecognizer()
                        consecutiveErrors = 0
                    }
                    scheduleRestart(600L)
                }
            }
        }

        override fun onResults(results: Bundle?) {
            consecutiveErrors = 0
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty()) {
                onFinalText(text)
            }
            if (isListening) {
                onStatusChanged("Listening...")
                scheduleRestart(180L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty()) {
                onPartialText(text)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun recreateRecognizer() {
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
        ensureRecognizer()
    }
}
