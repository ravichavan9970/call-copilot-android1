package com.callcopilot.app.speech

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

data class AudioEffectsStatus(
    val aecActive: Boolean = false,
    val nsActive: Boolean = false,
    val agcActive: Boolean = false,
    val usingVoiceCommSource: Boolean = false
)

/**
 * Continuous 16 kHz mono PCM16 capture loop backed by AudioRecord with optional
 * hardware AcousticEchoCanceler, NoiseSuppressor, AutomaticGainControl, and VAD segmentation.
 */
class AudioRecordEngine(
    private val scope: CoroutineScope,
    private val onUtteranceReady: (wavBytes: ByteArray, durationMs: Long) -> Unit,
    private val onRmsLevel: (Float) -> Unit,
    private val onSpeechActive: (Boolean) -> Unit,
    private val onEffectsStatus: (AudioEffectsStatus) -> Unit,
    private val onStatusChanged: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private var captureJob: Job? = null
    private var vad = VoiceActivityDetector()

    fun start(enableAecAndNs: Boolean, silenceTimeoutMs: Long) {
        if (running.getAndSet(true)) return
        vad = VoiceActivityDetector(silenceTimeoutMs = silenceTimeoutMs)

        captureJob = scope.launch(Dispatchers.IO) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            var record: AudioRecord? = null
            var aec: AcousticEchoCanceler? = null
            var ns: NoiseSuppressor? = null
            var agc: AutomaticGainControl? = null
            var lastSpeakingState = false

            try {
                val minBuf = AudioRecord.getMinBufferSize(
                    WavEncoder.DEFAULT_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuf <= 0) {
                    onError("AudioRecord failed to query buffer size on this device.")
                    return@launch
                }
                val bufferSize = maxOf(minBuf * 2, VadFrameBytes)

                val preferredSource = if (enableAecAndNs) {
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION
                } else {
                    MediaRecorder.AudioSource.MIC
                }

                var usingVoiceComm = enableAecAndNs
                record = createAudioRecord(preferredSource, bufferSize)
                if (record == null && enableAecAndNs) {
                    usingVoiceComm = false
                    record = createAudioRecord(MediaRecorder.AudioSource.MIC, bufferSize)
                }

                if (record == null) {
                    onError("Could not access microphone. Another app may hold exclusive audio focus.")
                    return@launch
                }

                var aecActive = false
                var nsActive = false
                var agcActive = false
                if (enableAecAndNs) {
                    val sessionId = record.audioSessionId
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
                    runCatching {
                        if (AutomaticGainControl.isAvailable()) {
                            agc = AutomaticGainControl.create(sessionId)?.apply { enabled = true }
                            agcActive = agc?.enabled == true
                        }
                    }
                }

                onEffectsStatus(
                    AudioEffectsStatus(
                        aecActive = aecActive,
                        nsActive = nsActive,
                        agcActive = agcActive,
                        usingVoiceCommSource = usingVoiceComm
                    )
                )

                record.startRecording()
                if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    onError("Microphone recording did not start (check permission or active call audio lock).")
                    return@launch
                }

                onStatusChanged("Listening (VAD ready)")
                val frame = ShortArray(VoiceActivityDetector.DEFAULT_FRAME_SIZE)

                while (isActive && running.get()) {
                    val readCount = record.read(frame, 0, frame.size)
                    if (readCount < 0) {
                        onStatusChanged("Mic interrupted ($readCount) — retrying...")
                        kotlinx.coroutines.delay(250)
                        continue
                    }
                    if (readCount == 0) continue

                    val slice = if (readCount == frame.size) frame else frame.copyOf(readCount)
                    val utterance = vad.processFrame(slice)
                    onRmsLevel(vad.lastNormalizedLevel)

                    if (vad.isSpeaking != lastSpeakingState) {
                        lastSpeakingState = vad.isSpeaking
                        onSpeechActive(lastSpeakingState)
                        onStatusChanged(if (lastSpeakingState) "Hearing speech..." else "Listening (VAD ready)")
                    }

                    if (utterance != null) {
                        val wav = WavEncoder.encodePcm16ToWav(utterance.samples)
                        onUtteranceReady(wav, utterance.durationMs)
                    }
                }
            } catch (se: SecurityException) {
                onError("Microphone permission is required for live listening.")
            } catch (e: Exception) {
                onError(e.message ?: "Live audio capture stopped unexpectedly.")
            } finally {
                running.set(false)
                onRmsLevel(0f)
                onSpeechActive(false)
                onEffectsStatus(AudioEffectsStatus())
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
        }
    }

    fun updateSilenceTimeout(timeoutMs: Long) {
        vad.setSilenceTimeoutMs(timeoutMs)
    }

    fun flushNow() {
        val utterance = vad.flush() ?: return
        val wav = WavEncoder.encodePcm16ToWav(utterance.samples)
        onUtteranceReady(wav, utterance.durationMs)
    }

    fun stop(notifyStatus: Boolean = true) {
        running.set(false)
        captureJob?.cancel()
        captureJob = null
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
