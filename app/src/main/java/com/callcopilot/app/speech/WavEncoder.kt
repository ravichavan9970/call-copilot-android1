package com.callcopilot.app.speech

import java.io.ByteArrayOutputStream

object WavEncoder {
    const val DEFAULT_SAMPLE_RATE = 16_000
    const val CHANNELS = 1
    const val BITS_PER_SAMPLE = 16

    /**
     * Encodes 16-bit mono little-endian PCM samples into a standard 44-byte RIFF/WAVE payload.
     */
    fun encodePcm16ToWav(
        samples: ShortArray,
        sampleRate: Int = DEFAULT_SAMPLE_RATE
    ): ByteArray {
        val dataSize = samples.size * 2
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
        for (sample in samples) {
            val v = sample.toInt()
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }
        return out.toByteArray()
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
