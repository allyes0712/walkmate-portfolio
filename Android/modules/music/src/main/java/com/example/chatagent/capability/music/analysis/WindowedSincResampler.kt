package com.example.chatagent.capability.music.analysis

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Band-limited mono resampler; avoids aliasing from filterless sample dropping. */
object WindowedSincResampler {
    private const val KERNEL_RADIUS = 16

    fun pcm16ToFloat(
        pcm: ShortArray,
        inputSampleRate: Int,
        outputSampleRate: Int
    ): FloatArray {
        require(inputSampleRate > 0 && outputSampleRate > 0)
        if (pcm.isEmpty()) return FloatArray(0)
        if (inputSampleRate == outputSampleRate) {
            return FloatArray(pcm.size) { pcm[it] / 32768f }
        }

        val outputSize = (pcm.size.toDouble() * outputSampleRate / inputSampleRate)
            .roundToInt()
            .coerceAtLeast(1)
        val sourceStep = inputSampleRate.toDouble() / outputSampleRate
        val cutoff = 0.5 * min(1.0, outputSampleRate.toDouble() / inputSampleRate) * 0.94

        return FloatArray(outputSize) { outputIndex ->
            val sourcePosition = outputIndex * sourceStep
            val center = floor(sourcePosition).toInt()
            var weightedSample = 0.0
            var weightSum = 0.0

            for (sourceIndex in (center - KERNEL_RADIUS + 1)..(center + KERNEL_RADIUS)) {
                if (sourceIndex !in pcm.indices) continue
                val distance = sourceIndex - sourcePosition
                val windowPosition = kotlin.math.abs(distance) / KERNEL_RADIUS
                if (windowPosition > 1.0) continue

                val window = 0.54 + 0.46 * cos(PI * windowPosition)
                val kernel = 2.0 * cutoff * sinc(2.0 * cutoff * distance) * window
                weightedSample += (pcm[sourceIndex] / 32768.0) * kernel
                weightSum += kernel
            }

            if (kotlin.math.abs(weightSum) > 1e-12) {
                (weightedSample / weightSum).toFloat().coerceIn(-1f, 1f)
            } else {
                0f
            }
        }
    }

    private fun sinc(value: Double): Double =
        if (kotlin.math.abs(value) < 1e-9) 1.0 else sin(PI * value) / (PI * value)
}
