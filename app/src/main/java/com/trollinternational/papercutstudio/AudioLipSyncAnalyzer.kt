package com.trollinternational.papercutstudio

import android.content.Context
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

enum class MouthState {
    MOUTH_CLOSED,
    MOUTH_OPEN,
    MOUTH_WIDE
}

data class WavPcmData(
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val pcmBytes: ByteArray,
    val durationSec: Float
)

object AudioLipSyncAnalyzer {

    fun loadWavPcm(context: Context, assetPath: String): WavPcmData? {
        return try {
            val bytes = context.assets.open(assetPath).use { it.readBytes() }
            if (bytes.size < 44) return null
            if (String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null

            var offset = 12
            var audioFormat = 1
            var channels = 1
            var sampleRate = 24000
            var bitsPerSample = 16
            var dataOffset = -1
            var dataSize = 0

            while (offset + 8 <= bytes.size) {
                val chunkId = String(bytes, offset, 4)
                val chunkSize = ByteBuffer.wrap(bytes, offset + 4, 4)
                    .order(ByteOrder.LITTLE_ENDIAN).int
                val chunkStart = offset + 8
                if (chunkStart + chunkSize > bytes.size && chunkId != "data") break

                when (chunkId) {
                    "fmt " -> {
                        if (chunkSize >= 16) {
                            val buf = ByteBuffer.wrap(bytes, chunkStart, 16).order(ByteOrder.LITTLE_ENDIAN)
                            audioFormat = buf.short.toInt() and 0xFFFF
                            channels = (buf.short.toInt() and 0xFFFF).coerceAtLeast(1)
                            sampleRate = buf.int.coerceAtLeast(8000)
                            buf.int // byteRate
                            buf.short // blockAlign
                            bitsPerSample = (buf.short.toInt() and 0xFFFF).coerceAtLeast(8)
                        }
                    }
                    "data" -> {
                        dataOffset = chunkStart
                        dataSize = chunkSize.coerceAtMost(bytes.size - chunkStart)
                        break
                    }
                }
                offset = chunkStart + max(0, chunkSize)
                if (offset % 2 != 0) offset += 1
            }

            if (audioFormat != 1 || dataOffset < 0 || dataSize <= 0) return null

            val pcm = bytes.copyOfRange(dataOffset, dataOffset + dataSize)
            val bytesPerSample = (bitsPerSample / 8).coerceAtLeast(1)
            val totalFrames = pcm.size / (bytesPerSample * channels)
            val durationSec = totalFrames.toFloat() / sampleRate.toFloat()

            WavPcmData(
                sampleRate = sampleRate,
                channels = channels,
                bitsPerSample = bitsPerSample,
                pcmBytes = pcm,
                durationSec = durationSec
            )
        } catch (_: Exception) {
            null
        }
    }

    fun buildEnvelope(wav: WavPcmData?, bucketCount: Int = 120): FloatArray {
        val buckets = bucketCount.coerceAtLeast(16)
        val env = FloatArray(buckets)
        if (wav == null || wav.pcmBytes.isEmpty()) return env

        val bytesPerSample = (wav.bitsPerSample / 8).coerceAtLeast(1)
        val frameSize = bytesPerSample * wav.channels
        val totalFrames = wav.pcmBytes.size / frameSize
        if (totalFrames <= 0) return env

        val buf = ByteBuffer.wrap(wav.pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        var peak = 0.0001f

        for (b in 0 until buckets) {
            val startFrame = (b.toLong() * totalFrames) / buckets
            val endFrame = (((b + 1).toLong() * totalFrames) / buckets).coerceAtLeast(startFrame + 1)
            var sumSq = 0.0
            var count = 0

            val step = max(1, ((endFrame - startFrame) / 32).toInt())
            var f = startFrame
            while (f < endFrame) {
                val idx = (f * frameSize).toInt()
                if (idx + bytesPerSample <= wav.pcmBytes.size) {
                    val sampleNorm = when (wav.bitsPerSample) {
                        8 -> ((wav.pcmBytes[idx].toInt() and 0xFF) - 128) / 128f
                        else -> buf.getShort(idx) / 32768f
                    }
                    val mag = abs(sampleNorm)
                    sumSq += mag * mag
                    count++
                }
                f += step
            }
            val rms = if (count > 0) kotlin.math.sqrt(sumSq / count).toFloat() else 0f
            env[b] = rms
            if (rms > peak) peak = rms
        }

        // Normalize against peak with gentle floor so quiet WAVs still animate
        val scale = (1f / peak).coerceAtMost(8f)
        for (i in env.indices) {
            env[i] = (env[i] * scale).coerceIn(0f, 1f)
        }
        return env
    }

    fun mouthStateAt(
        progress: Float,
        envelope: FloatArray?,
        isSpeaking: Boolean,
        fallbackLine: String
    ): MouthState {
        if (!isSpeaking) return MouthState.MOUTH_CLOSED

        val p = progress.coerceIn(0f, 1f)
        val amp = if (envelope != null && envelope.isNotEmpty()) {
            val idx = (p * (envelope.size - 1)).toInt().coerceIn(0, envelope.lastIndex)
            envelope[idx]
        } else {
            // Natural speech-cadence pulse for offline TTS fallback
            val punctuationBoost = if (fallbackLine.contains('!') || fallbackLine.contains('?')) 0.16f else 0f
            val syllableWave = abs(sin(p * Math.PI * 14.0)).toFloat()
            val phraseGate = ((sin(p * Math.PI * 3.0) + 1f) * 0.5f).coerceIn(0.15f, 1f)
            ((syllableWave * 0.72f + phraseGate * 0.28f) + punctuationBoost).coerceIn(0f, 1f)
        }

        return when {
            amp < 0.16f -> MouthState.MOUTH_CLOSED
            amp < 0.54f -> MouthState.MOUTH_OPEN
            else -> MouthState.MOUTH_WIDE
        }
    }
}
