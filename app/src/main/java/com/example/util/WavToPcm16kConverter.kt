package com.example.util

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Converts standard RIFF WAV files (such as Android TextToSpeech.synthesizeToFile output)
 * into raw PCM16, 16 kHz, mono, little-endian bytes required by Simli's WebSocket audio stream.
 */
object WavToPcm16kConverter {

    const val TARGET_SAMPLE_RATE = 16_000

    fun convert(wavBytes: ByteArray): ByteArray {
        if (wavBytes.size < 44) return ByteArray(0)
        if (!matchesAscii(wavBytes, 0, "RIFF") || !matchesAscii(wavBytes, 8, "WAVE")) {
            return ByteArray(0)
        }

        val buffer = ByteBuffer.wrap(wavBytes).order(ByteOrder.LITTLE_ENDIAN)
        var offset = 12

        var audioFormat = 1
        var numChannels = 1
        var sampleRate = TARGET_SAMPLE_RATE
        var bitsPerSample = 16
        var dataOffset = -1
        var dataSize = 0

        while (offset + 8 <= wavBytes.size) {
            val chunkId = String(wavBytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = buffer.getInt(offset + 4)
            val chunkDataStart = offset + 8
            if (chunkSize < 0) break

            when (chunkId) {
                "fmt " -> {
                    if (chunkDataStart + 16 <= wavBytes.size) {
                        audioFormat = buffer.getShort(chunkDataStart).toInt() and 0xFFFF
                        numChannels = (buffer.getShort(chunkDataStart + 2).toInt() and 0xFFFF).coerceAtLeast(1)
                        sampleRate = buffer.getInt(chunkDataStart + 4).coerceAtLeast(1)
                        bitsPerSample = buffer.getShort(chunkDataStart + 14).toInt() and 0xFFFF
                    }
                }
                "data" -> {
                    dataOffset = chunkDataStart
                    dataSize = chunkSize.coerceAtMost((wavBytes.size - chunkDataStart).coerceAtLeast(0))
                    break
                }
            }

            // WAV chunks are word-aligned (padded to even byte boundary)
            val paddedSize = chunkSize + (chunkSize and 1)
            val nextOffset = chunkDataStart + paddedSize
            if (nextOffset <= offset) break
            offset = nextOffset
        }

        if (dataOffset < 0 || dataSize <= 0) return ByteArray(0)
        // Only linear PCM (format 1) is supported directly
        if (audioFormat != 1 || (bitsPerSample != 16 && bitsPerSample != 8)) return ByteArray(0)

        val bytesPerSample = bitsPerSample / 8
        val frameSize = bytesPerSample * numChannels
        val frameCount = dataSize / frameSize
        if (frameCount <= 0) return ByteArray(0)

        // Step 1: Decode and downmix to mono 16-bit samples
        val monoSamples = ShortArray(frameCount)
        for (frame in 0 until frameCount) {
            val framePos = dataOffset + frame * frameSize
            var sum = 0
            for (ch in 0 until numChannels) {
                val samplePos = framePos + ch * bytesPerSample
                val sample = if (bitsPerSample == 16) {
                    buffer.getShort(samplePos).toInt()
                } else {
                    ((wavBytes[samplePos].toInt() and 0xFF) - 128) shl 8
                }
                sum += sample
            }
            monoSamples[frame] = (sum / numChannels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        // Step 2: Resample to 16 kHz using linear interpolation
        val resampled = if (sampleRate == TARGET_SAMPLE_RATE) {
            monoSamples
        } else {
            val ratio = sampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
            val outCount = (frameCount / ratio).roundToInt().coerceAtLeast(1)
            ShortArray(outCount) { outIdx ->
                val srcPos = outIdx * ratio
                val idx0 = srcPos.toInt().coerceIn(0, frameCount - 1)
                val idx1 = (idx0 + 1).coerceAtMost(frameCount - 1)
                val frac = srcPos - idx0
                val interpolated = monoSamples[idx0] * (1.0 - frac) + monoSamples[idx1] * frac
                interpolated.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }

        // Step 3: Encode as little-endian PCM16 bytes
        val outBytes = ByteArray(resampled.size * 2)
        val outBuf = ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (sample in resampled) {
            outBuf.putShort(sample)
        }
        return outBytes
    }

    private fun matchesAscii(bytes: ByteArray, offset: Int, expected: String): Boolean {
        if (offset + expected.length > bytes.size) return false
        for (i in expected.indices) {
            if (bytes[offset + i].toInt().toChar() != expected[i]) return false
        }
        return true
    }
}
