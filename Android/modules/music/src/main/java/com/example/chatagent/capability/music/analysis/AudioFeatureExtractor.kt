package com.example.chatagent.capability.music.analysis

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class AudioFeatureExtractor {

    suspend fun extract(pcm: ShortArray, sampleRate: Int): AudioSignalFeatures =
        withContext(Dispatchers.Default) {
            require(pcm.isNotEmpty()) { "PCM buffer is empty" }

            val mean = pcm.sumOf { it.toLong() }.toDouble() / pcm.size
            var sumSquares = 0.0
            var peak = 0.0
            var zeroCrossings = 0
            var previous = pcm.first().toDouble() - mean

            for (index in pcm.indices) {
                val centered = pcm[index].toDouble() - mean
                sumSquares += centered * centered
                peak = maxOf(peak, kotlin.math.abs(centered))
                if (index > 0 && ((centered >= 0.0) != (previous >= 0.0))) {
                    zeroCrossings++
                }
                previous = centered
            }

            val normalizedRms = (sqrt(sumSquares / pcm.size) / PCM_MAX).toFloat()
            val loudnessDb = if (normalizedRms > 0f) {
                (20.0 * log10(normalizedRms.toDouble())).toFloat()
            } else {
                MIN_DB
            }

            AudioSignalFeatures(
                rms = normalizedRms,
                loudnessDb = loudnessDb.coerceAtLeast(MIN_DB),
                peak = (peak / PCM_MAX).toFloat().coerceIn(0f, 1f),
                zeroCrossingRate = zeroCrossings.toFloat() / (pcm.size - 1).coerceAtLeast(1),
                spectralCentroidHz = spectralCentroid(pcm, sampleRate, mean),
                estimatedTempoBpm = estimateTempo(pcm, sampleRate, mean)
            )
        }

    private fun spectralCentroid(
        pcm: ShortArray,
        sampleRate: Int,
        mean: Double
    ): Float {
        if (pcm.size < FFT_SIZE) return 0f

        val real = DoubleArray(FFT_SIZE)
        val imaginary = DoubleArray(FFT_SIZE)
        var centroidSum = 0.0
        var validFrames = 0
        var offset = 0

        while (offset + FFT_SIZE <= pcm.size) {
            for (index in 0 until FFT_SIZE) {
                val window = 0.5 - 0.5 * cos(2.0 * PI * index / (FFT_SIZE - 1))
                real[index] = (pcm[offset + index].toDouble() - mean) * window
                imaginary[index] = 0.0
            }
            fft(real, imaginary)

            var weightedMagnitude = 0.0
            var magnitudeSum = 0.0
            for (bin in 1 until FFT_SIZE / 2) {
                val magnitude = sqrt(real[bin] * real[bin] + imaginary[bin] * imaginary[bin])
                val frequency = bin.toDouble() * sampleRate / FFT_SIZE
                weightedMagnitude += frequency * magnitude
                magnitudeSum += magnitude
            }
            if (magnitudeSum > 1e-9) {
                centroidSum += weightedMagnitude / magnitudeSum
                validFrames++
            }
            offset += FFT_SIZE
        }

        return if (validFrames > 0) (centroidSum / validFrames).toFloat() else 0f
    }

    private fun estimateTempo(
        pcm: ShortArray,
        sampleRate: Int,
        mean: Double
    ): Float? {
        if (pcm.size < sampleRate * 4) return null

        val frameCount = 1 + (pcm.size - TEMPO_FRAME_SIZE) / TEMPO_HOP_SIZE
        if (frameCount <= 1) return null
        val onsetEnvelope = DoubleArray(frameCount)
        var previousEnergy = 0.0

        for (frame in 0 until frameCount) {
            val offset = frame * TEMPO_HOP_SIZE
            var sumSquares = 0.0
            for (index in 0 until TEMPO_FRAME_SIZE) {
                val centered = pcm[offset + index].toDouble() - mean
                sumSquares += centered * centered
            }
            val energy = sqrt(sumSquares / TEMPO_FRAME_SIZE)
            onsetEnvelope[frame] = (energy - previousEnergy).coerceAtLeast(0.0)
            previousEnergy = energy
        }

        val envelopeMean = onsetEnvelope.average()
        for (index in onsetEnvelope.indices) onsetEnvelope[index] -= envelopeMean
        val envelopePower = onsetEnvelope.sumOf { it * it }
        if (envelopePower < 1e-6) return null

        val envelopeRate = sampleRate.toDouble() / TEMPO_HOP_SIZE
        val minimumLag = (envelopeRate * 60.0 / MAX_BPM).toInt().coerceAtLeast(1)
        val maximumLag = (envelopeRate * 60.0 / MIN_BPM).toInt()
            .coerceAtMost(onsetEnvelope.lastIndex)

        var bestLag = 0
        var bestCorrelation = Double.NEGATIVE_INFINITY
        for (lag in minimumLag..maximumLag) {
            var correlation = 0.0
            for (index in lag until onsetEnvelope.size) {
                correlation += onsetEnvelope[index] * onsetEnvelope[index - lag]
            }
            correlation /= (onsetEnvelope.size - lag)
            if (correlation > bestCorrelation) {
                bestCorrelation = correlation
                bestLag = lag
            }
        }

        val normalizedConfidence = bestCorrelation * onsetEnvelope.size / envelopePower
        if (bestLag == 0 || normalizedConfidence < MIN_TEMPO_CORRELATION) return null
        return (60.0 * envelopeRate / bestLag).toFloat()
    }

    private fun fft(real: DoubleArray, imaginary: DoubleArray) {
        val size = real.size
        var target = 0
        for (index in 1 until size) {
            var bit = size shr 1
            while (target and bit != 0) {
                target = target xor bit
                bit = bit shr 1
            }
            target = target xor bit
            if (index < target) {
                val realValue = real[index]
                real[index] = real[target]
                real[target] = realValue
                val imaginaryValue = imaginary[index]
                imaginary[index] = imaginary[target]
                imaginary[target] = imaginaryValue
            }
        }

        var length = 2
        while (length <= size) {
            val angle = -2.0 * PI / length
            val baseReal = cos(angle)
            val baseImaginary = sin(angle)
            var start = 0
            while (start < size) {
                var phaseReal = 1.0
                var phaseImaginary = 0.0
                for (offset in 0 until length / 2) {
                    val even = start + offset
                    val odd = even + length / 2
                    val oddReal = real[odd] * phaseReal - imaginary[odd] * phaseImaginary
                    val oddImaginary = real[odd] * phaseImaginary + imaginary[odd] * phaseReal
                    real[odd] = real[even] - oddReal
                    imaginary[odd] = imaginary[even] - oddImaginary
                    real[even] += oddReal
                    imaginary[even] += oddImaginary

                    val nextPhaseReal = phaseReal * baseReal - phaseImaginary * baseImaginary
                    phaseImaginary = phaseReal * baseImaginary + phaseImaginary * baseReal
                    phaseReal = nextPhaseReal
                }
                start += length
            }
            length = length shl 1
        }
    }

    companion object {
        private const val PCM_MAX = 32768.0
        private const val MIN_DB = -120f
        private const val FFT_SIZE = 2048
        private const val TEMPO_FRAME_SIZE = 1024
        private const val TEMPO_HOP_SIZE = 512
        private const val MIN_BPM = 60.0
        private const val MAX_BPM = 200.0
        private const val MIN_TEMPO_CORRELATION = 0.08
    }
}
