package com.callcopilot.app.speech

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Process
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class AudioEffectsStatus(
    val aecActive: Boolean = false,
    val nsActive: Boolean = false,
    val agcActive: Boolean = false,
    val usingVoiceCommSource: Boolean = false,
    val micSilencedByOs: Boolean = false,
    val waitingForMic: Boolean = false,
    val sourceLabel: String = "Idle"
)

/**
 * Continuous 16 kHz mono PCM16 capture loop backed by AudioRecord with automatic
 * 1.5-second retry recovery whenever the Phone app briefly holds the mic or audio focus changes.
 *
 * Defaults to `MediaRecorder.AudioSource.VOICE_RECOGNITION` (fallback `MIC`) with
 * `NoiseSuppressor` + `AutomaticGainControl` ON and optional `AcousticEchoCanceler`
 * (kept OFF by default on speakerphone calls so the remote HR caller isn't cancelled out).
 */
class AudioRecordEngine(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onUtteranceReady: (wavBytes: ByteArray, durationMs: Long) -> Unit,
    private val onRmsLevel: (Float) -> Unit,
    private val onSpeechActive: (Boolean) -> Unit,
    private val onEffectsStatus: (AudioEffectsStatus) -> Unit,
    private val onStatusChanged: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val activeSessionId = AtomicLong(0L)
    private val stopFlag = AtomicBoolean(false)
    @Volatile
    private var captureJob: Job? = null
    @Volatile
    private var activeRecord: AudioRecord? = null
    @Volatile
    private var vad = VoiceActivityDetector()

    fun start(
        enableAec: Boolean,
        enableNoiseSuppressor: Boolean,
        silenceTimeoutMs: Long
    ) {
        val mySessionId = activeSessionId.incrementAndGet()
        val previousJob = captureJob
        val previousRecord = activeRecord
        stopFlag.set(false)
        vad = VoiceActivityDetector(silenceTimeoutMs = silenceTimeoutMs)

        runCatching { previousRecord?.stop() }
        previousJob?.cancel()

        captureJob = scope.launch(Dispatchers.IO) {
            if (previousJob != null) {
                withTimeoutOrNull(900L) { previousJob.join() }
            }
            if (!isActive || stopFlag.get() || activeSessionId.get() != mySessionId) {
                return@launch
            }

            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)

            val minBuf = AudioRecord.getMinBufferSize(
                WavEncoder.DEFAULT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) {
                if (activeSessionId.get() == mySessionId) {
                    onError("AudioRecord failed to query buffer size on this device.")
                }
                return@launch
            }
            val bufferSize = maxOf(minBuf * 2, VadFrameBytes)
            val sourceOrder = listOf(
                MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_REC",
                MediaRecorder.AudioSource.MIC to "MIC"
            )

            // Outer retry loop: never crash or permanently abort when Phone app briefly holds the mic.
            while (isActive && !stopFlag.get() && activeSessionId.get() == mySessionId) {
                var record: AudioRecord? = null
                var aec: AcousticEchoCanceler? = null
                var ns: NoiseSuppressor? = null
                var agc: AutomaticGainControl? = null
                var shouldRetryAfterCleanup = false

                try {
                    var chosenLabel = "MIC"
                    for ((source, label) in sourceOrder) {
                        val candidate = createAudioRecord(source, bufferSize)
                        if (candidate != null) {
                            record = candidate
                            chosenLabel = label
                            break
                        }
                    }

                    if (record == null) {
                        if (activeSessionId.get() == mySessionId && !stopFlag.get()) {
                            onEffectsStatus(AudioEffectsStatus(waitingForMic = true, sourceLabel = "Retry"))
                            onStatusChanged("Waiting for mic...")
                        }
                        delay(MIC_RETRY_DELAY_MS)
                        continue
                    }

                    activeRecord = record
                    var aecActive = false
                    var nsActive = false
                    var agcActive = false
                    val sessionId = record.audioSessionId

                    if (enableAec) {
                        runCatching {
                            if (AcousticEchoCanceler.isAvailable()) {
                                aec = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
                                aecActive = aec?.enabled == true
                            }
                        }
                    }
                    if (enableNoiseSuppressor) {
                        runCatching {
                            if (NoiseSuppressor.isAvailable()) {
                                ns = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
                                nsActive = ns?.enabled == true
                            }
                        }
                    }
                    runCatching {
                        if (AutomaticGainControl.isAvailable()) {
                            agc = AutomaticGainControl.create(sessionId)?.apply { enabled = true }
                            agcActive = agc?.enabled == true
                        }
                    }

                    record.startRecording()
                    if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                        if (activeSessionId.get() == mySessionId && !stopFlag.get()) {
                            onEffectsStatus(AudioEffectsStatus(waitingForMic = true, sourceLabel = chosenLabel))
                            onStatusChanged("Waiting for mic...")
                        }
                        shouldRetryAfterCleanup = true
                    } else {
                        if (activeSessionId.get() == mySessionId) {
                            onEffectsStatus(
                                AudioEffectsStatus(
                                    aecActive = aecActive,
                                    nsActive = nsActive,
                                    agcActive = agcActive,
                                    usingVoiceCommSource = false,
                                    micSilencedByOs = false,
                                    waitingForMic = false,
                                    sourceLabel = chosenLabel
                                )
                            )
                            onStatusChanged("Listening to HR...")
                        }

                        var lastSpeakingState = false
                        var zeroFramesStreak = 0
                        var lastSilenceCheckMs = 0L
                        var reportedSilenced = false
                        val frame = ShortArray(VoiceActivityDetector.DEFAULT_FRAME_SIZE)

                        while (isActive && !stopFlag.get() && activeSessionId.get() == mySessionId) {
                            val readCount = record.read(frame, 0, frame.size)
                            if (readCount < 0) {
                                // Phone app or audio focus change interrupted AudioRecord — cleanly retry in 1.5s.
                                if (activeSessionId.get() == mySessionId && !stopFlag.get()) {
                                    onEffectsStatus(AudioEffectsStatus(waitingForMic = true, sourceLabel = chosenLabel))
                                    onStatusChanged("Waiting for mic...")
                                }
                                shouldRetryAfterCleanup = true
                                break
                            }
                            if (readCount == 0) continue

                            val slice = if (readCount == frame.size) frame else frame.copyOf(readCount)
                            val isAllZero = isEffectivelyZero(slice)
                            zeroFramesStreak = if (isAllZero) zeroFramesStreak + 1 else 0

                            val now = System.currentTimeMillis()
                            if (now - lastSilenceCheckMs >= 1000L) {
                                lastSilenceCheckMs = now
                                val osSilenced = isClientSilencedByOs(sessionId) || zeroFramesStreak >= 120
                                if (osSilenced != reportedSilenced && activeSessionId.get() == mySessionId) {
                                    reportedSilenced = osSilenced
                                    onEffectsStatus(
                                        AudioEffectsStatus(
                                            aecActive = aecActive,
                                            nsActive = nsActive,
                                            agcActive = agcActive,
                                            usingVoiceCommSource = false,
                                            micSilencedByOs = osSilenced,
                                            waitingForMic = false,
                                            sourceLabel = chosenLabel
                                        )
                                    )
                                    onStatusChanged(
                                        if (osSilenced) "Mic muted by Android OS"
                                        else "Listening to HR..."
                                    )
                                }
                            }

                            val utterance = vad.processFrame(slice)
                            if (activeSessionId.get() == mySessionId) {
                                onRmsLevel(vad.lastNormalizedLevel)
                                if (vad.isSpeaking != lastSpeakingState && !reportedSilenced) {
                                    lastSpeakingState = vad.isSpeaking
                                    onSpeechActive(lastSpeakingState)
                                    onStatusChanged(
                                        if (lastSpeakingState) "Hearing HR..." else "Listening to HR..."
                                    )
                                }
                            }

                            if (utterance != null && activeSessionId.get() == mySessionId) {
                                val wav = WavEncoder.encodePcm16ToWav(
                                    samples = utterance.samples,
                                    normalizeQuietSpeech = true
                                )
                                onUtteranceReady(wav, utterance.durationMs)
                            }
                        }
                    }
                } catch (_: SecurityException) {
                    if (activeSessionId.get() == mySessionId) {
                        onError("Microphone permission is required for live listening.")
                    }
                    return@launch
                } catch (_: Exception) {
                    if (activeSessionId.get() == mySessionId && !stopFlag.get()) {
                        onEffectsStatus(AudioEffectsStatus(waitingForMic = true, sourceLabel = "Retry"))
                        onStatusChanged("Waiting for mic...")
                    }
                    shouldRetryAfterCleanup = true
                } finally {
                    if (activeRecord === record) activeRecord = null
                    runCatching { aec?.release() }
                    runCatching { ns?.release() }
                    runCatching { agc?.release() }
                    runCatching {
                        if (record?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                            record.stop()
                        }
                    }
                    runCatching { record?.release() }
                }

                if (!shouldRetryAfterCleanup) break
                delay(MIC_RETRY_DELAY_MS)
            }

            if (activeSessionId.get() == mySessionId) {
                onRmsLevel(0f)
                onSpeechActive(false)
                onEffectsStatus(AudioEffectsStatus())
            }
        }
    }

    private fun isEffectivelyZero(frame: ShortArray): Boolean {
        for (s in frame) {
            if (s.toInt() !in -1..1) return false
        }
        return true
    }

    private fun isClientSilencedByOs(audioSessionId: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val am = audioManager ?: return false
        return try {
            am.activeRecordingConfigurations.any { cfg ->
                cfg.clientAudioSessionId == audioSessionId && cfg.isClientSilenced
            }
        } catch (_: Exception) {
            false
        }
    }

    fun updateSilenceTimeout(timeoutMs: Long) {
        vad.setSilenceTimeoutMs(timeoutMs)
    }

    fun flushNow() {
        val utterance = vad.flush() ?: return
        val wav = WavEncoder.encodePcm16ToWav(
            samples = utterance.samples,
            normalizeQuietSpeech = true
        )
        onUtteranceReady(wav, utterance.durationMs)
    }

    fun stop(notifyStatus: Boolean = true) {
        stopFlag.set(true)
        activeSessionId.incrementAndGet()
        val job = captureJob
        val rec = activeRecord
        captureJob = null
        activeRecord = null
        runCatching { rec?.stop() }
        job?.cancel()
        vad.reset()
        onRmsLevel(0f)
        onSpeechActive(false)
        if (notifyStatus) onStatusChanged("Paused")
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(source: Int, bufferSize: Int): AudioRecord? {
        return try {
            val candidate = AudioRecord(
                source,
                WavEncoder.DEFAULT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
            if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                candidate
            } else {
                candidate.release()
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val VadFrameBytes = VoiceActivityDetector.DEFAULT_FRAME_SIZE * 2 * 4
        private const val MIC_RETRY_DELAY_MS = 1500L
    }
}
