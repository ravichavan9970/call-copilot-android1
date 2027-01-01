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
    val usingVoiceCommSource: Boolean = false
)

/**
 * Continuous 16 kHz mono PCM16 capture loop backed by AudioRecord with optional
 * hardware AcousticEchoCanceler, NoiseSuppressor, AutomaticGainControl, and VAD segmentation.
 * Uses per-session tokens and awaits previous AudioRecord release to prevent Stop->Start races.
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

        // Unblock any pending native read() immediately so previous session releases quickly.
        runCatching { previousRecord?.stop() }
        previousJob?.cancel()

        captureJob = scope.launch(Dispatchers.IO) {
            // Wait briefly for the previous AudioRecord instance to release hardware mic resources.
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

                val preferredSource = if (enableAecAndNs) {
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION
                } else {
                    MediaRecorder.AudioSource.MIC
                }

                var usingVoiceComm = enableAecAndNs
                // Retry briefly in case the OS is still releasing the mic from a previous session or call.
                for (attempt in 0 until 3) {
                    if (!isActive || stopFlag.get() || activeSessionId.get() != mySessionId) return@launch
                    record = createAudioRecord(preferredSource, bufferSize)
                    if (record == null && enableAecAndNs) {
                        usingVoiceComm = false
                        record = createAudioRecord(MediaRecorder.AudioSource.MIC, bufferSize)
                    }
                    if (record != null) break
                    delay(180L)
                }

                if (record == null) {
                    if (activeSessionId.get() == mySessionId) {
                        onError("Could not access microphone. Another app or call may hold exclusive audio focus.")
                    }
                    return@launch
                }
                activeRecord = record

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

                if (activeSessionId.get() == mySessionId) {
                    onEffectsStatus(
                        AudioEffectsStatus(
                            aecActive = aecActive,
                            nsActive = nsActive,
                            agcActive = agcActive,
                            usingVoiceCommSource = usingVoiceComm
                        )
                    )
                }

                record.startRecording()
                if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    if (activeSessionId.get() == mySessionId) {
                        onError("Microphone recording did not start (check permission or active call audio lock).")
                    }
                    return@launch
                }

                if (activeSessionId.get() == mySessionId) {
                    onStatusChanged("Listening (VAD ready)")
                }
                val frame = ShortArray(VoiceActivityDetector.DEFAULT_FRAME_SIZE)

                while (isActive && !stopFlag.get() && activeSessionId.get() == mySessionId) {
                    val readCount = record.read(frame, 0, frame.size)
                    if (readCount < 0) {
                        if (activeSessionId.get() == mySessionId && !stopFlag.get()) {
                            onStatusChanged("Mic interrupted ($readCount) — retrying...")
                            delay(250L)
                        }
                        continue
                    }
                    if (readCount == 0) continue

                    val slice = if (readCount == frame.size) frame else frame.copyOf(readCount)
                    val utterance = vad.processFrame(slice)
                    if (activeSessionId.get() == mySessionId) {
                        onRmsLevel(vad.lastNormalizedLevel)
                        if (vad.isSpeaking != lastSpeakingState) {
                            lastSpeakingState = vad.isSpeaking
                            onSpeechActive(lastSpeakingState)
                            onStatusChanged(if (lastSpeakingState) "Hearing speech..." else "Listening (VAD ready)")
                        }
                    }

                    if (utterance != null && activeSessionId.get() == mySessionId) {
                        val wav = WavEncoder.encodePcm16ToWav(utterance.samples)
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

                // Only clear shared UI state if no newer capture session has replaced this one.
                if (activeSessionId.get() == mySessionId) {
                    onRmsLevel(0f)
                    onSpeechActive(false)
                    onEffectsStatus(AudioEffectsStatus())
                }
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
