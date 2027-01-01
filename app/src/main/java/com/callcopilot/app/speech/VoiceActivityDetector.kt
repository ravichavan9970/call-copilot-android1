package com.callcopilot.app.speech

import kotlin.math.sqrt

data class VadUtterance(
    val samples: ShortArray,
    val durationMs: Long
)

/**
 * Lightweight frame-based Voice Activity Detector (energy + zero-crossing rate + adaptive noise floor)
 * with a 300ms pre-roll ring buffer so opening consonants are never clipped.
 */
class VoiceActivityDetector(
    val sampleRate: Int = WavEncoder.DEFAULT_SAMPLE_RATE,
    val frameSize: Int = DEFAULT_FRAME_SIZE,
    silenceTimeoutMs: Long = 1000L,
    private val minSpeechDurationMs: Long = 450L,
    private val maxUtteranceDurationMs: Long = 12_000L,
    private val minRmsThreshold: Double = 0.016
) {
    private val frameDurationMs: Long = ((frameSize * 1000L) / sampleRate).coerceAtLeast(1L)
    private val preRollMaxFrames: Int = (300L / frameDurationMs).toInt().coerceAtLeast(5)

    private var silenceFramesLimit: Int = computeSilenceFrames(silenceTimeoutMs)
    private val preRollFrames = ArrayDeque<ShortArray>(preRollMaxFrames + 1)
    private val activeSamples = mutableListOf<Short>()

    private var noiseFloorRms = 0.006
    private var consecutiveSpeechFrames = 0
    private var silenceFrames = 0
    private var speechFramesCount = 0
    var isSpeaking: Boolean = false
        private set
    var lastNormalizedLevel: Float = 0f
        private set

    fun setSilenceTimeoutMs(timeoutMs: Long) {
        silenceFramesLimit = computeSilenceFrames(timeoutMs)
    }

    private fun computeSilenceFrames(timeoutMs: Long): Int {
        val clamped = timeoutMs.coerceIn(700L, 2500L)
        return (clamped / frameDurationMs).toInt().coerceAtLeast(10)
    }

    fun processFrame(frame: ShortArray): VadUtterance? {
        val rms = computeRms(frame)
        val zcr = computeZeroCrossingRate(frame)
        // Map RMS smoothly onto 0..1 for the live waveform visualizer.
        lastNormalizedLevel = ((rms - 0.004) / 0.14).toFloat().coerceIn(0f, 1f)

        val speechThreshold = maxOf(minRmsThreshold, noiseFloorRms * 3.0)
        // Human speech typically has ZCR between 0.01 and 0.45; reject flat DC hum & broadband hiss extremes.
        val isVoiceLike = rms >= speechThreshold && zcr in 0.005..0.55

        if (!isSpeaking) {
            // Update adaptive noise floor slowly while idle.
            if (!isVoiceLike) {
                val target = rms.coerceIn(0.002, 0.045)
                noiseFloorRms = noiseFloorRms * 0.95 + target * 0.05
            }

            if (preRollFrames.size >= preRollMaxFrames) {
                preRollFrames.removeFirst()
            }
            preRollFrames.addLast(frame.copyOf())

            if (isVoiceLike) {
                consecutiveSpeechFrames++
                if (consecutiveSpeechFrames >= START_CONFIRM_FRAMES) {
                    isSpeaking = true
                    silenceFrames = 0
                    speechFramesCount = consecutiveSpeechFrames
                    activeSamples.clear()
                    preRollFrames.forEach { buffered ->
                        for (s in buffered) activeSamples.add(s)
                    }
                    preRollFrames.clear()
                }
            } else {
                consecutiveSpeechFrames = 0
            }
            return null
        }

        // Currently in an active utterance.
        for (s in frame) activeSamples.add(s)
        if (isVoiceLike) {
            silenceFrames = 0
            speechFramesCount++
        } else {
            silenceFrames++
        }

        val currentDurationMs = (activeSamples.size * 1000L) / sampleRate
        val reachedMax = currentDurationMs >= maxUtteranceDurationMs
        val reachedEndSilence = silenceFrames >= silenceFramesLimit

        if (reachedMax || reachedEndSilence) {
            return emitAndReset()
        }
        return null
    }

    fun flush(): VadUtterance? {
        if (!isSpeaking || activeSamples.isEmpty()) return null
        return emitAndReset()
    }

    fun reset() {
        isSpeaking = false
        consecutiveSpeechFrames = 0
        silenceFrames = 0
        speechFramesCount = 0
        activeSamples.clear()
        preRollFrames.clear()
        lastNormalizedLevel = 0f
    }

    private fun emitAndReset(): VadUtterance? {
        val voicedMs = speechFramesCount * frameDurationMs
        val samples = activeSamples.toShortArray()
        val durationMs = (samples.size * 1000L) / sampleRate
        reset()
        return if (voicedMs >= minSpeechDurationMs && samples.isNotEmpty()) {
            VadUtterance(samples = samples, durationMs = durationMs)
        } else {
            null
        }
    }

    internal fun computeRms(frame: ShortArray): Double {
        if (frame.isEmpty()) return 0.0
        var sumSq = 0.0
        for (s in frame) {
            val normalized = s / 32768.0
            sumSq += normalized * normalized
        }
        return sqrt(sumSq / frame.size)
    }

    internal fun computeZeroCrossingRate(frame: ShortArray): Double {
        if (frame.size < 2) return 0.0
        var crossings = 0
        for (i in 1 until frame.size) {
            val prev = frame[i - 1] >= 0
            val curr = frame[i] >= 0
            if (prev != curr) crossings++
        }
        return crossings.toDouble() / (frame.size - 1)
    }

    companion object {
        const val DEFAULT_FRAME_SIZE = 320 // 20 ms at 16 kHz
        private const val START_CONFIRM_FRAMES = 3 // ~60 ms to reject clicks/taps
    }
}
