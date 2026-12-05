package com.example.chatagent.capability.music.analysis

import kotlin.math.abs
import kotlin.math.exp

/** Converts Beat This! frame logits into a BPM without octave-forcing corrections. */
internal object BeatThisTempoPostprocessor {
    fun estimate(logits: FloatArray, analyzedSeconds: Float): TempoEstimate {
        val peaks = minimalPeakPicking(logits)
        if (peaks.size < MIN_BEAT_COUNT) {
            return unavailable(analyzedSeconds, "Beat This! detected too few beat positions")
        }

        val intervals = peaks.zipWithNext { first, second ->
            (second.frame - first.frame) / BeatThisLogMelExtractor.FRAMES_PER_SECOND
        }
        val validIntervals = intervals.filter { it in MIN_INTERVAL_SECONDS..MAX_INTERVAL_SECONDS }
        if (validIntervals.size < MIN_VALID_INTERVAL_COUNT) {
            return unavailable(analyzedSeconds, "Beat intervals did not form a valid 40–240 BPM sequence")
        }

        val medianInterval = median(validIntervals)
        val bpm = 60f / medianInterval
        if (bpm !in MIN_BPM..MAX_BPM) {
            return unavailable(analyzedSeconds, "Beat-derived BPM was outside 40–240", rawBpm = bpm)
        }

        // This score describes heuristic evidence only; it is not calibrated accuracy.
        val relativeMad = median(validIntervals.map { abs(it - medianInterval) }) / medianInterval
        val intervalValidity = validIntervals.size.toFloat() / intervals.size.coerceAtLeast(1)
        val coverage = ((peaks.last().frame - peaks.first().frame) /
            BeatThisLogMelExtractor.FRAMES_PER_SECOND / analyzedSeconds).coerceIn(0f, 1f)
        val meanPeakProbability = peaks.map { sigmoid(it.logit) }.average().toFloat()
        val consistency = (1f - relativeMad / 0.25f).coerceIn(0f, 1f)
        val confidence = (
            0.40f * consistency +
                0.25f * intervalValidity +
                0.20f * coverage +
                0.15f * meanPeakProbability
            ).coerceIn(0f, 1f)
        val isConfident = relativeMad <= MAX_CONFIDENT_RELATIVE_MAD &&
            intervalValidity >= MIN_CONFIDENT_INTERVAL_VALIDITY &&
            coverage >= MIN_CONFIDENT_COVERAGE &&
            meanPeakProbability >= MIN_CONFIDENT_PEAK_PROBABILITY
        val uncertainty = if (isConfident) null else buildList {
            if (relativeMad > MAX_CONFIDENT_RELATIVE_MAD) add("beat intervals vary")
            if (intervalValidity < MIN_CONFIDENT_INTERVAL_VALIDITY) add("many beat intervals are outliers")
            if (coverage < MIN_CONFIDENT_COVERAGE) add("beat coverage is limited")
            if (meanPeakProbability < MIN_CONFIDENT_PEAK_PROBABILITY) add("beat activations are weak")
        }.joinToString(prefix = "Beat This! estimate is uncertain: ", separator = ", ")

        return TempoEstimate(
            bpm = bpm,
            rawBpm = bpm,
            confidence = confidence,
            analyzedSeconds = analyzedSeconds,
            isConfident = isConfident,
            uncertaintyMessage = uncertainty
        )
    }

    private fun minimalPeakPicking(logits: FloatArray): List<BeatPeak> {
        val rawPeaks = mutableListOf<Int>()
        for (frame in logits.indices) {
            if (logits[frame] <= 0f) continue
            val from = (frame - PEAK_RADIUS).coerceAtLeast(0)
            val to = (frame + PEAK_RADIUS).coerceAtMost(logits.lastIndex)
            if ((from..to).all { neighbor -> logits[neighbor] <= logits[frame] }) {
                rawPeaks += frame
            }
        }

        val deduplicated = mutableListOf<BeatPeak>()
        var index = 0
        while (index < rawPeaks.size) {
            var end = index
            var frameSum = rawPeaks[index].toFloat()
            var bestLogit = logits[rawPeaks[index]]
            while (end + 1 < rawPeaks.size && rawPeaks[end + 1] - rawPeaks[end] <= 1) {
                end++
                frameSum += rawPeaks[end]
                bestLogit = maxOf(bestLogit, logits[rawPeaks[end]])
            }
            deduplicated += BeatPeak(frameSum / (end - index + 1), bestLogit)
            index = end + 1
        }
        return deduplicated
    }

    private fun median(values: List<Float>): Float {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle]
        else (sorted[middle - 1] + sorted[middle]) / 2f
    }

    private fun sigmoid(value: Float): Float = (1.0 / (1.0 + exp(-value.toDouble()))).toFloat()

    private fun unavailable(seconds: Float, message: String, rawBpm: Float? = null) = TempoEstimate(
        bpm = null,
        rawBpm = rawBpm,
        confidence = 0f,
        analyzedSeconds = seconds,
        isConfident = false,
        uncertaintyMessage = message
    )

    private data class BeatPeak(val frame: Float, val logit: Float)

    private const val PEAK_RADIUS = 3
    private const val MIN_BEAT_COUNT = 8
    private const val MIN_VALID_INTERVAL_COUNT = 5
    private const val MIN_BPM = 40f
    private const val MAX_BPM = 240f
    private const val MIN_INTERVAL_SECONDS = 60f / MAX_BPM
    private const val MAX_INTERVAL_SECONDS = 60f / MIN_BPM
    private const val MAX_CONFIDENT_RELATIVE_MAD = 0.12f
    private const val MIN_CONFIDENT_INTERVAL_VALIDITY = 0.70f
    private const val MIN_CONFIDENT_COVERAGE = 0.50f
    private const val MIN_CONFIDENT_PEAK_PROBABILITY = 0.60f
}
