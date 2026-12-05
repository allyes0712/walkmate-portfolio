package com.example.chatagent.capability.music.analysis

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Reproduces Beat This!'s torchaudio LogMelSpect frontend on captured PCM.
 *
 * Contract: 22,050 Hz, periodic Hann, centered reflect padding, magnitude STFT
 * normalized by sqrt(frame length), 128 Slaney-scale mel bands, log1p(1000*x).
 */
internal object BeatThisLogMelExtractor {
    const val SAMPLE_RATE = 22_050
    const val FFT_SIZE = 1_024
    const val HOP_LENGTH = 441
    const val MEL_BINS = 128
    const val FRAMES_PER_SECOND = 50f

    private const val F_MIN = 30.0
    private const val F_MAX = 11_000.0
    private const val LOG_MULTIPLIER = 1_000.0
    private val hannWindow = DoubleArray(FFT_SIZE) { index ->
        // torch.hann_window defaults to periodic=true.
        0.5 - 0.5 * cos(2.0 * PI * index / FFT_SIZE)
    }
    private val melFilters = createMelFilters()

    data class Spectrogram(val values: FloatArray, val frameCount: Int)

    fun extract(pcm: ShortArray, inputSampleRate: Int): Spectrogram {
        val waveform = WindowedSincResampler.pcm16ToFloat(pcm, inputSampleRate, SAMPLE_RATE)
        if (waveform.isEmpty()) return Spectrogram(FloatArray(0), 0)

        // center=true pads n_fft/2 on both sides, yielding 1 + floor(N / hop) frames.
        val frameCount = 1 + waveform.size / HOP_LENGTH
        val output = FloatArray(frameCount * MEL_BINS)
        val real = DoubleArray(FFT_SIZE)
        val imaginary = DoubleArray(FFT_SIZE)
        val magnitudes = DoubleArray(FFT_SIZE / 2 + 1)
        val fftNormalization = sqrt(FFT_SIZE.toDouble())

        for (frame in 0 until frameCount) {
            val unpaddedStart = frame * HOP_LENGTH - FFT_SIZE / 2
            for (index in 0 until FFT_SIZE) {
                val sample = waveform[reflectIndex(unpaddedStart + index, waveform.size)]
                real[index] = sample * hannWindow[index]
                imaginary[index] = 0.0
            }
            fft(real, imaginary)
            for (bin in magnitudes.indices) {
                magnitudes[bin] = sqrt(real[bin] * real[bin] + imaginary[bin] * imaginary[bin]) /
                    fftNormalization
            }

            val outputOffset = frame * MEL_BINS
            for (mel in 0 until MEL_BINS) {
                val filter = melFilters[mel]
                var weightedMagnitude = 0.0
                for (offset in filter.weights.indices) {
                    weightedMagnitude += magnitudes[filter.firstBin + offset] * filter.weights[offset]
                }
                output[outputOffset + mel] = ln1p(LOG_MULTIPLIER * weightedMagnitude).toFloat()
            }
        }
        return Spectrogram(output, frameCount)
    }

    private fun reflectIndex(index: Int, size: Int): Int {
        if (size <= 1) return 0
        var reflected = index
        while (reflected < 0 || reflected >= size) {
            reflected = if (reflected < 0) -reflected else 2 * size - 2 - reflected
        }
        return reflected
    }

    private fun createMelFilters(): Array<MelFilter> {
        val minMel = hzToSlaneyMel(F_MIN)
        val maxMel = hzToSlaneyMel(F_MAX)
        val pointsHz = DoubleArray(MEL_BINS + 2) { index ->
            slaneyMelToHz(minMel + (maxMel - minMel) * index / (MEL_BINS + 1))
        }
        val binFrequency = SAMPLE_RATE.toDouble() / FFT_SIZE
        return Array(MEL_BINS) { mel ->
            val lower = pointsHz[mel]
            val center = pointsHz[mel + 1]
            val upper = pointsHz[mel + 2]
            val first = max(0, kotlin.math.ceil(lower / binFrequency).toInt())
            val last = min(FFT_SIZE / 2, kotlin.math.floor(upper / binFrequency).toInt())
            val weights = DoubleArray((last - first + 1).coerceAtLeast(0)) { offset ->
                val frequency = (first + offset) * binFrequency
                max(
                    0.0,
                    min(
                        (frequency - lower) / (center - lower),
                        (upper - frequency) / (upper - center)
                    )
                )
            }
            MelFilter(first, weights)
        }
    }

    private fun hzToSlaneyMel(frequency: Double): Double {
        val linearSpacing = 200.0 / 3.0
        val minLogHz = 1_000.0
        val minLogMel = minLogHz / linearSpacing
        val logStep = ln(6.4) / 27.0
        return if (frequency < minLogHz) {
            frequency / linearSpacing
        } else {
            minLogMel + ln(frequency / minLogHz) / logStep
        }
    }

    private fun slaneyMelToHz(mel: Double): Double {
        val linearSpacing = 200.0 / 3.0
        val minLogHz = 1_000.0
        val minLogMel = minLogHz / linearSpacing
        val logStep = ln(6.4) / 27.0
        return if (mel < minLogMel) {
            mel * linearSpacing
        } else {
            minLogHz * kotlin.math.exp(logStep * (mel - minLogMel))
        }
    }

    private fun fft(real: DoubleArray, imaginary: DoubleArray) {
        var reversed = 0
        for (index in 1 until real.size) {
            var bit = real.size shr 1
            while (reversed and bit != 0) {
                reversed = reversed xor bit
                bit = bit shr 1
            }
            reversed = reversed xor bit
            if (index < reversed) {
                val realValue = real[index]
                real[index] = real[reversed]
                real[reversed] = realValue
                val imaginaryValue = imaginary[index]
                imaginary[index] = imaginary[reversed]
                imaginary[reversed] = imaginaryValue
            }
        }
        var length = 2
        while (length <= real.size) {
            val angle = -2.0 * PI / length
            val angleReal = cos(angle)
            val angleImaginary = sin(angle)
            var start = 0
            while (start < real.size) {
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
                    val nextReal = phaseReal * angleReal - phaseImaginary * angleImaginary
                    phaseImaginary = phaseReal * angleImaginary + phaseImaginary * angleReal
                    phaseReal = nextReal
                }
                start += length
            }
            length = length shl 1
        }
    }

    private data class MelFilter(val firstBin: Int, val weights: DoubleArray)
}
