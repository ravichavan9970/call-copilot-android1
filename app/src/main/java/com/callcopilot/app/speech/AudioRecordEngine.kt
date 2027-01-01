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
    val sourceLabel: String = "Idle"
)

/**
 * Continuous 16 kHz mono PCM16 capture loop backed by AudioRecord.
 *
 * IMPORTANT FOR SPEAKERPHONE CALLS:
 * When `enableAecAndNs` is FALSE (default), this uses `VOICE_RECOGNITION` (falling back to `MIC`)
 * WITHOUT AcousticEchoCanceler—because AEC is specifically designed to ERASE speakerphone output
 * (the caller's voice!) from the microphone stream.
 *
 * Also detects Android 10+ concurrent-capture silencing (`isClientSilenced` / pure-zero frames)
 * and notifies the UI immediately instead of silently pretending to listen.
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

    fun start(enableAecAndNs: Boolean, silenceTimeoutMs: Long) {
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
            var record: AudioRecord? = null
            var aec: AcousticEchoCanceler? = null
            var ns: NoiseSuppressor? = null
            var agc: AutomaticGainControl? = null
            var lastSpeakingState = false
            var zeroFramesStreak = 0
            var lastSilenceCheckMs = 0L
            var reportedSilenced = false

            try {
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

                // Speakerphone caller capture MUST prefer VOICE_RECOGNITION / MIC without AEC,
                // otherwise Android's echo canceler strips out the caller's voice from the speaker.
                val sourceOrder = if (enableAecAndNs) {
                    listOf(
                        MediaRecorder.AudioSource.VOICE_COMMUNICATION to "VOICE_COMM",
                        MediaRecorder.AudioSource.MIC to "MIC"
                    )
                } else {
                    listOf(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_REC",
                        MediaRecorder.AudioSource.MIC to "MIC"
                    )
                }

                var chosenLabel = "MIC"
                var usingVoiceComm = false
                for (attempt in 0 until 3) {
                    if (!isActive || stopFlag.get() || activeSessionId.get() != mySessionId) return@launch
                    for ((source, label) in sourceOrder) {
                        record = createAudioRecord(source, bufferSize)
                        if (record != null) {
                            chosenLabel = label
                            usingVoiceComm = source == MediaRecorder.AudioSource.VOICE_COMMUNICATION
                            break
                        }
                    }
                    if (record != null) break
                    delay(180L)
                }

                if (record == null) {
                    if (activeSessionId.get() == mySessionId) {
                        onError("Microphone blocked by another app or active call. On Android 10+, use a second device on speaker if your phone locks the mic during calls.")
                    }
                    return@launch
                }
                activeRecord = record

                var aecActive = false
                var nsActive = false
                var agcActive = false
                val sessionId = record.audioSessionId
                if (enableAecAndNs) {
                    runCatching {
                        if (AcousticEchoCanceler.isAvailable()) {
                            aec = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
                            aecActive = aec?.enabled == true
                        }
                    }
                    runCatching {
                        if (NoiseSuppressor.isAvailable()) {
                            ns = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
                            nsActive = ns?.enabled == true
                        }
                    }
                }
                // Mild AGC helps lift distant speakerphone voices without cancelling speaker audio.
                runCatching {
                    if (AutomaticGainControl.isAvailable()) {
                        agc = AutomaticGainControl.create(sessionId)?.apply { enabled = true }
                        agcActive = agc?.enabled == true
                    }
                }

                if (activeSessionId.get() == mySessionId) {
                    onEffectsStatus(
                        AudioEffectsStatus(
                            aecActive = aecActive,
                            nsActive = nsActive,
                            agcActive = agcActive,
                            usingVoiceCommSource = usingVoiceComm,
                            micSilencedByOs = false,
                            sourceLabel = chosenLabel
                        )
                    )
                }

                record.startRecording()
                if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    if (activeSessionId.get() == mySessionId) {
                        onError("Microphone recording did not start. Your phone may lock the mic during active cellular calls.")
                    }
                    return@launch
                }

                if (activeSessionId.get() == mySessionId) {
                    onStatusChanged(
                        if (aecActive) "Listening (AEC ON — may mute speaker caller)"
                        else "Listening (Speakerphone caller mode)"
                    )
                }
                val frame = ShortArray(VoiceActivityDetector.DEFAULT_FRAME_SIZE)

                while (isActive && !stopFlag.get() && activeSessionId.get() == mySessionId) {
                    val readCount = record.read(frame, 0, frame.size)
                    if (readCount < 0) {
                        if (activeSessionId.get() == mySessionId && !stopFlag.get()) {
                            onStatusChanged("Mic busy during call ($readCount) — retrying...")
                            delay(250L)
                        }
                        continue
                    }
                    if (readCount == 0) continue

                    val slice = if (readCount == frame.size) frame else frame.copyOf(readCount)
                    val isAllZero = isEffectivelyZero(slice)
                    zeroFramesStreak = if (isAllZero) zeroFramesStreak + 1 else 0

                    // Check Android 10+ concurrent capture silencing roughly once per second.
                    val now = System.currentTimeMillis()
                    if (now - lastSilenceCheckMs >= 1000L) {
                        lastSilenceCheckMs = now
                        val osSilenced = isClientSilencedByOs(sessionId) || zeroFramesStreak >= 120 // ~2.4s pure zeros
                        if (osSilenced != reportedSilenced && activeSessionId.get() == mySessionId) {
                            reportedSilenced = osSilenced
                            onEffectsStatus(
                                AudioEffectsStatus(
                                    aecActive = aecActive,
                                    nsActive = nsActive,
                                    agcActive = agcActive,
                                    usingVoiceCommSource = usingVoiceComm,
                                    micSilencedByOs = osSilenced,
                                    sourceLabel = chosenLabel
                                )
                            )
                            onStatusChanged(
                                if (osSilenced) {
                                    "Android muted mic during call (OS restriction)"
                                } else {
                                    if (aecActive) "Listening (AEC ON)" else "Listening (Speakerphone caller mode)"
                                }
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
                                if (lastSpeakingState) "Hearing speech..."
                                else if (aecActive) "Listening (AEC ON)"
                                else "Listening (Speakerphone caller mode)"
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
            } catch (_: SecurityException) {
                if (activeSessionId.get() == mySessionId) {
                    onError("Microphone permission is required for live listening.")
                }
            } catch (e: Exception) {
                if (activeSessionId.get() == mySessionId && !stopFlag.get()) {
                    onError(e.message ?: "Live audio capture stopped unexpectedly.")
                }
            } finally {
                if (activeRecord === record) {
                    activeRecord = null
                }
                runCatching { aec?.release() }
                runCatching { ns?.release() }
                runCatching { agc?.release() }
                runCatching {
                    if (record?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        record.stop()
                    }
                }
                runCatching { record?.release() }

                if (activeSessionId.get() == mySessionId) {
                    onRmsLevel(0f)
                    onSpeechActive(false)
                    onEffectsStatus(AudioEffectsStatus())
                }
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
    }
}
