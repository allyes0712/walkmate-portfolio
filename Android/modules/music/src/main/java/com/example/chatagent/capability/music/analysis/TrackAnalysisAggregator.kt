package com.example.chatagent.capability.music.analysis

import kotlin.math.abs
import kotlin.math.max

enum class BpmAggregateStatus {
    EMPTY,
    STABLE,
    OUTLIER_PENDING,
    HALF_DOUBLE_PENDING,
    OUTLIER_REJECTED,
    BASELINE_REPLACED
}

enum class BpmMeasurementDecision {
    ACCEPTED,
    PENDING_OUTLIER,
    REJECTED_OUTLIER,
    ACCEPTED_NEW_BASELINE,
    DISCARDED_BASELINE
}

data class BpmMeasurement(
    val id: String,
    val measuredAtEpochMs: Long,
    val bpm: Float,
    val confidence: Float,
    val analyzedSeconds: Float,
    val message: String? = null,
    val decision: BpmMeasurementDecision = BpmMeasurementDecision.ACCEPTED
)

data class BpmAggregate(
    val averageBpm: Float? = null,
    val acceptedCount: Int = 0,
    val pendingOutlierBpm: Float? = null,
    val pendingMeasurementId: String? = null,
    val previousAverageBpm: Float? = null,
    val status: BpmAggregateStatus = BpmAggregateStatus.EMPTY
)

data class BpmAggregationResult(
    val aggregate: BpmAggregate,
    val measurements: List<BpmMeasurement>
)

data class AggregatedClassScore(
    val index: Int,
    val label: String,
    val averageScore: Float,
    val averageWhenPresent: Float,
    val presentCount: Int,
    val analysisCount: Int
)

data class TrackAnalysisAggregate(
    val bpm: BpmAggregate = BpmAggregate(),
    val soundClasses: List<AggregatedClassScore> = emptyList(),
    val moods: List<AggregatedClassScore> = emptyList(),
    val analysisCount: Int = 0
)

object TrackAnalysisAggregator {
    const val SOUND_CLASS_LIMIT = 20

    fun aggregateBpm(source: List<BpmMeasurement>): BpmAggregationResult {
        if (source.isEmpty()) return BpmAggregationResult(BpmAggregate(), emptyList())

        val measurements = source.sortedBy { it.measuredAtEpochMs }.toMutableList()
        val decisions = measurements.associate { it.id to BpmMeasurementDecision.ACCEPTED }.toMutableMap()
        var average: Float? = null
        var acceptedCount = 0
        var pendingIndex: Int? = null
        var status = BpmAggregateStatus.EMPTY
        var previousAverage: Float? = null

        measurements.forEachIndexed { index, measurement ->
            val currentAverage = average
            if (currentAverage == null) {
                average = measurement.bpm
                acceptedCount = 1
                status = BpmAggregateStatus.STABLE
                decisions[measurement.id] = BpmMeasurementDecision.ACCEPTED
                return@forEachIndexed
            }

            val pending = pendingIndex?.let(measurements::get)
            if (pending != null) {
                when {
                    isSimilar(measurement.bpm, currentAverage) -> {
                        decisions[pending.id] = BpmMeasurementDecision.REJECTED_OUTLIER
                        decisions[measurement.id] = BpmMeasurementDecision.ACCEPTED
                        average = runningAverage(currentAverage, acceptedCount, measurement.bpm)
                        acceptedCount++
                        pendingIndex = null
                        status = BpmAggregateStatus.OUTLIER_REJECTED
                        previousAverage = null
                    }
                    isSimilar(measurement.bpm, pending.bpm) -> {
                        previousAverage = currentAverage
                        decisions.entries.forEach { entry ->
                            if (entry.value == BpmMeasurementDecision.ACCEPTED ||
                                entry.value == BpmMeasurementDecision.ACCEPTED_NEW_BASELINE
                            ) {
                                entry.setValue(BpmMeasurementDecision.DISCARDED_BASELINE)
                            }
                        }
                        decisions[pending.id] = BpmMeasurementDecision.ACCEPTED_NEW_BASELINE
                        decisions[measurement.id] = BpmMeasurementDecision.ACCEPTED_NEW_BASELINE
                        average = (pending.bpm + measurement.bpm) / 2f
                        acceptedCount = 2
                        pendingIndex = null
                        status = BpmAggregateStatus.BASELINE_REPLACED
                    }
                    else -> {
                        decisions[pending.id] = BpmMeasurementDecision.REJECTED_OUTLIER
                        decisions[measurement.id] = BpmMeasurementDecision.PENDING_OUTLIER
                        pendingIndex = index
                        status = pendingStatus(currentAverage, measurement.bpm)
                    }
                }
            } else if (isOutlier(measurement.bpm, currentAverage)) {
                decisions[measurement.id] = BpmMeasurementDecision.PENDING_OUTLIER
                pendingIndex = index
                status = pendingStatus(currentAverage, measurement.bpm)
            } else {
                decisions[measurement.id] = BpmMeasurementDecision.ACCEPTED
                average = runningAverage(currentAverage, acceptedCount, measurement.bpm)
                acceptedCount++
                status = BpmAggregateStatus.STABLE
                previousAverage = null
            }
        }

        val pending = pendingIndex?.let(measurements::get)
        return BpmAggregationResult(
            aggregate = BpmAggregate(
                averageBpm = average,
                acceptedCount = acceptedCount,
                pendingOutlierBpm = pending?.bpm,
                pendingMeasurementId = pending?.id,
                previousAverageBpm = previousAverage,
                status = status
            ),
            measurements = measurements.map { it.copy(decision = decisions.getValue(it.id)) }
        )
    }

    fun aggregateScores(
        analyses: List<List<AudioClassScore>>,
        limit: Int = SOUND_CLASS_LIMIT
    ): List<AggregatedClassScore> {
        if (analyses.isEmpty() || limit <= 0) return emptyList()
        val analysisCount = analyses.size
        return analyses
            .flatMap { analysis -> analysis.distinctBy { it.index } }
            .groupBy { it.index }
            .map { (index, scores) ->
                val sum = scores.sumOf { it.score.toDouble() }.toFloat()
                AggregatedClassScore(
                    index = index,
                    label = scores.last().label,
                    averageScore = sum / analysisCount,
                    averageWhenPresent = sum / scores.size,
                    presentCount = scores.size,
                    analysisCount = analysisCount
                )
            }
            .sortedWith(compareByDescending<AggregatedClassScore> { it.averageScore }.thenBy { it.index })
            .take(limit)
    }

    private fun runningAverage(average: Float, count: Int, value: Float): Float =
        (average * count + value) / (count + 1)

    private fun isOutlier(value: Float, reference: Float): Boolean {
        val difference = abs(value - reference)
        return difference >= MIN_OUTLIER_DIFFERENCE_BPM &&
            difference / reference.coerceAtLeast(1f) >= MIN_OUTLIER_RATIO
    }

    private fun isSimilar(value: Float, reference: Float): Boolean =
        abs(value - reference) <= max(SIMILAR_ABSOLUTE_BPM, reference * SIMILAR_RATIO)

    private fun pendingStatus(reference: Float, value: Float): BpmAggregateStatus {
        val ratio = value / reference.coerceAtLeast(1f)
        return if (ratio in HALF_RATIO_RANGE || ratio in DOUBLE_RATIO_RANGE) {
            BpmAggregateStatus.HALF_DOUBLE_PENDING
        } else {
            BpmAggregateStatus.OUTLIER_PENDING
        }
    }

    private const val MIN_OUTLIER_DIFFERENCE_BPM = 10f
    private const val MIN_OUTLIER_RATIO = 0.20f
    private const val SIMILAR_ABSOLUTE_BPM = 6f
    private const val SIMILAR_RATIO = 0.08f
    private val HALF_RATIO_RANGE = 0.45f..0.55f
    private val DOUBLE_RATIO_RANGE = 1.90f..2.10f
}
