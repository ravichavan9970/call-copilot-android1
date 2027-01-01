package com.callcopilot.app.speech

import java.io.ByteArrayOutputStream
import kotlin.math.abs

object WavEncoder {
    const val DEFAULT_SAMPLE_RATE = 16_000
    const val CHANNELS = 1
    const val BITS_PER_SAMPLE = 16

    /**
     * Encodes 16-bit mono little-endian PCM samples into a standard 44-byte RIFF/WAVE payload.
     * Optionally applies gentle peak gain normalization (up to 6x) so quiet speakerphone
     * caller audio is clearly transcribed by Gemini.
     */
    fun encodePcm16ToWav(
        samples: ShortArray,
        sampleRate: Int = DEFAULT_SAMPLE_RATE,
        normalizeQuietSpeech: Boolean = false
    ): ByteArray {
        val pcm = if (normalizeQuietSpeech) normalizeGain(samples) else samples
        val dataSize = pcm.size * 2
        val totalSize = 36 + dataSize
        val byteRate = sampleRate * CHANNELS * (BITS_PER_SAMPLE / 8)
        val blockAlign = CHANNELS * (BITS_PER_SAMPLE / 8)

        val out = ByteArrayOutputStream(44 + dataSize)
        // RIFF header
        out.writeAscii("RIFF")
        out.writeIntLE(totalSize)
        out.writeAscii("WAVE")
        // fmt sub-chunk
        out.writeAscii("fmt ")
        out.writeIntLE(16) // PCM sub-chunk size
        out.writeShortLE(1) // AudioFormat = PCM
        out.writeShortLE(CHANNELS)
        out.writeIntLE(sampleRate)
        out.writeIntLE(byteRate)
        out.writeShortLE(blockAlign)
        out.writeShortLE(BITS_PER_SAMPLE)
        // data sub-chunk
        out.writeAscii("data")
        out.writeIntLE(dataSize)
        for (sample in pcm) {
            val v = sample.toInt()
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }
        return out.toByteArray()
    }

    internal fun normalizeGain(samples: ShortArray, targetPeak: Double = 22_000.0, maxGain: Double = 6.0): ShortArray {
        if (samples.isEmpty()) return samples
        var peak = 0
        for (s in samples) {
            val a = abs(s.toInt())
            if (a > peak) peak = a
        }
        // Leave dead silence and already-loud clips untouched.
        if (peak < 250 || peak >= targetPeak.toInt()) return samples
        val gain = (targetPeak / peak).coerceIn(1.0, maxGain)
        if (gain <= 1.05) return samples
        return ShortArray(samples.size) { i ->
            (samples[i] * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun ByteArrayOutputStream.writeAscii(text: String) {
        for (ch in text) write(ch.code)
    }

    private fun ByteArrayOutputStream.writeIntLE(value: Int) {
        write(value and 0xFF)
        write((value shr 8) and 0xFF)
        write((value shr 16) and 0xFF)
        write((value shr 24) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeShortLE(value: Int) {
        write(value and 0xFF)
        write((value shr 8) and 0xFF)
    }
}
