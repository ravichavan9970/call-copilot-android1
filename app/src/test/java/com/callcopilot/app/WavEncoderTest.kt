package com.callcopilot.app

import com.callcopilot.app.speech.WavEncoder
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavEncoderTest {

    @Test
    fun writesValidRiffWaveHeaderAndPcm16Samples() {
        val samples = shortArrayOf(0, 1000, -1000, 32767, -32768)
        val wav = WavEncoder.encodePcm16ToWav(samples, sampleRate = 16_000)

        assertEquals(44 + samples.size * 2, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))

        val buf = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(36 + samples.size * 2, buf.getInt(4))
        assertEquals(16, buf.getInt(16))
        assertEquals(1.toShort(), buf.getShort(20)) // PCM
        assertEquals(1.toShort(), buf.getShort(22)) // mono
        assertEquals(16_000, buf.getInt(24))
        assertEquals(32_000, buf.getInt(28)) // byteRate
        assertEquals(2.toShort(), buf.getShort(32)) // blockAlign
        assertEquals(16.toShort(), buf.getShort(34)) // bitsPerSample
        assertEquals(samples.size * 2, buf.getInt(40))

        // Verify sample round-trip
        for (i in samples.indices) {
            assertEquals(samples[i], buf.getShort(44 + i * 2))
        }
    }

    @Test
    fun normalizesQuietSpeakerphoneAudioAndPreservesSilence() {
        val quiet = shortArrayOf(0, 600, -600, 1200, -1200)
        val boosted = WavEncoder.normalizeGain(quiet)
        // Peak 1200 should be boosted up to 6x (7200)
        assertEquals(7200.toShort(), boosted[3])
        assertEquals((-7200).toShort(), boosted[4])

        val silence = shortArrayOf(0, 10, -10, 0)
        val untouched = WavEncoder.normalizeGain(silence)
        assertEquals(10.toShort(), untouched[1])
    }
}
