package com.callcopilot.app

import com.callcopilot.app.speech.VoiceActivityDetector
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class VoiceActivityDetectorTest {

    private fun silenceFrame(size: Int = 320): ShortArray = ShortArray(size) { 0 }

    private fun voiceLikeFrame(amplitude: Double = 6000.0, freqHz: Double = 320.0, size: Int = 320): ShortArray {
        val sampleRate = 16_000.0
        return ShortArray(size) { i ->
            (sin(2.0 * PI * freqHz * i / sampleRate) * amplitude).toInt().toShort()
        }
    }

    @Test
    fun ignoresPureSilence() {
        val vad = VoiceActivityDetector(silenceTimeoutMs = 800L)
        repeat(60) {
            assertNull(vad.processFrame(silenceFrame()))
        }
    }

    @Test
    fun emitsUtteranceAfterSpeechAndSilenceHangoverWithPreRoll() {
        val vad = VoiceActivityDetector(silenceTimeoutMs = 800L, minSpeechDurationMs = 400L)
        repeat(20) { assertNull(vad.processFrame(silenceFrame())) }

        // 30 voiced frames = 600 ms
        repeat(30) {
            assertNull(vad.processFrame(voiceLikeFrame()))
        }
        assertTrue(vad.isSpeaking)

        // 40 silent frames = 800 ms hangover triggers emission
        var emittedSize = 0
        repeat(45) {
            val out = vad.processFrame(silenceFrame())
            if (out != null) emittedSize = out.samples.size
        }
        // Should include pre-roll + 30 speech + 40 silence frames (> 70 * 320)
        assertTrue("Expected emitted utterance to include pre-roll and speech, got $emittedSize", emittedSize > 70 * 320)
    }

    @Test
    fun dropsBriefClickShorterThanMinSpeechDuration() {
        val vad = VoiceActivityDetector(silenceTimeoutMs = 800L, minSpeechDurationMs = 450L)
        repeat(5) { assertNull(vad.processFrame(voiceLikeFrame())) } // 100 ms only
        repeat(50) {
            assertNull(vad.processFrame(silenceFrame()))
        }
    }

    @Test
    fun flushReturnsActiveUtteranceImmediately() {
        val vad = VoiceActivityDetector(silenceTimeoutMs = 1500L, minSpeechDurationMs = 400L)
        repeat(25) { vad.processFrame(voiceLikeFrame()) } // 500 ms
        val flushed = vad.flush()
        assertNotNull(flushed)
        assertTrue(flushed!!.durationMs >= 500L)
    }
}
