package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavToPcm16kConverterTest {

    @Test
    fun convert_16khzMono16Bit_preservesSamplesExactly() {
        val samples = shortArrayOf(0, 1000, -1000, 12345, -12345)
        val wav = buildWav(sampleRate = 16_000, channels = 1, samples = samples)

        val pcm = WavToPcm16kConverter.convert(wav)
        assertEquals(samples.size * 2, pcm.size)

        val outBuf = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        for (expected in samples) {
            assertEquals(expected, outBuf.short)
        }
    }

    @Test
    fun convert_stereo32khz_downmixesAndResamplesTo16khzMono() {
        // 4 stereo frames at 32kHz -> 2 mono frames at 16kHz
        val interleavedStereo = shortArrayOf(
            1000, 3000, // avg = 2000
            1000, 3000, // avg = 2000
            -2000, -4000, // avg = -3000
            -2000, -4000 // avg = -3000
        )
        val wav = buildWav(sampleRate = 32_000, channels = 2, samples = interleavedStereo)

        val pcm = WavToPcm16kConverter.convert(wav)
        assertEquals(2 * 2, pcm.size)

        val outBuf = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(2000.toShort(), outBuf.short)
        assertEquals((-3000).toShort(), outBuf.short)
    }

    @Test
    fun convert_withExtraListChunk_findsDataChunkCleanly() {
        val samples = shortArrayOf(500, -500, 250, -250)
        val wav = buildWav(sampleRate = 16_000, channels = 1, samples = samples, includeJunkChunk = true)

        val pcm = WavToPcm16kConverter.convert(wav)
        assertEquals(samples.size * 2, pcm.size)
    }

    @Test
    fun convert_invalidOrShortBytes_returnsEmptyArray() {
        assertTrue(WavToPcm16kConverter.convert(ByteArray(0)).isEmpty())
        assertTrue(WavToPcm16kConverter.convert("not-a-wav-file".toByteArray()).isEmpty())
    }

    private fun buildWav(
        sampleRate: Int,
        channels: Int,
        samples: ShortArray,
        includeJunkChunk: Boolean = false
    ): ByteArray {
        val dataSize = samples.size * 2
        val junkSize = if (includeJunkChunk) 12 else 0 // 8-byte header + 4-byte payload
        val totalSize = 44 + junkSize + dataSize
        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)

        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(totalSize - 8)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))

        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16) // PCM fmt chunk size
        buf.putShort(1) // PCM format
        buf.putShort(channels.toShort())
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * channels * 2) // byte rate
        buf.putShort((channels * 2).toShort()) // block align
        buf.putShort(16) // bits per sample

        if (includeJunkChunk) {
            buf.put("JUNK".toByteArray(Charsets.US_ASCII))
            buf.putInt(4)
            buf.putInt(0)
        }

        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataSize)
        for (sample in samples) {
            buf.putShort(sample)
        }
        return buf.array()
    }
}
