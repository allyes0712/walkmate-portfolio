package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.analysis.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackAnalysisAggregatorTest {
    @Test
    fun `normal bpm measurements are averaged`() {
        val result = TrackAnalysisAggregator.aggregateBpm(listOf(bpm("a", 120f), bpm("b", 124f)))

        assertEquals(122f, result.aggregate.averageBpm!!, 0.001f)
        assertEquals(2, result.aggregate.acceptedCount)
        assertEquals(BpmAggregateStatus.STABLE, result.aggregate.status)
    }

    @Test
    fun `outlier remains pending until next measurement supports a side`() {
        val result = TrackAnalysisAggregator.aggregateBpm(listOf(bpm("a", 120f), bpm("b", 72f)))

        assertEquals(120f, result.aggregate.averageBpm!!, 0.001f)
        assertEquals(72f, result.aggregate.pendingOutlierBpm!!, 0.001f)
        assertEquals(BpmAggregateStatus.OUTLIER_PENDING, result.aggregate.status)
        assertEquals(BpmMeasurementDecision.PENDING_OUTLIER, result.measurements.last().decision)
    }

    @Test
    fun `next value near average rejects pending outlier`() {
        val result = TrackAnalysisAggregator.aggregateBpm(
            listOf(bpm("a", 120f), bpm("b", 72f), bpm("c", 122f))
        )

        assertEquals(121f, result.aggregate.averageBpm!!, 0.001f)
        assertNull(result.aggregate.pendingOutlierBpm)
        assertEquals(BpmAggregateStatus.OUTLIER_REJECTED, result.aggregate.status)
        assertEquals(BpmMeasurementDecision.REJECTED_OUTLIER, result.measurements[1].decision)
    }

    @Test
    fun `two similar outliers replace old baseline`() {
        val result = TrackAnalysisAggregator.aggregateBpm(
            listOf(bpm("a", 120f), bpm("b", 72f), bpm("c", 74f))
        )

        assertEquals(73f, result.aggregate.averageBpm!!, 0.001f)
        assertEquals(2, result.aggregate.acceptedCount)
        assertEquals(120f, result.aggregate.previousAverageBpm!!, 0.001f)
        assertEquals(BpmAggregateStatus.BASELINE_REPLACED, result.aggregate.status)
        assertEquals(BpmMeasurementDecision.DISCARDED_BASELINE, result.measurements[0].decision)
        assertEquals(BpmMeasurementDecision.ACCEPTED_NEW_BASELINE, result.measurements[1].decision)
    }

    @Test
    fun `half or double tempo is explicitly flagged`() {
        val result = TrackAnalysisAggregator.aggregateBpm(listOf(bpm("a", 70f), bpm("b", 140f)))
        assertEquals(BpmAggregateStatus.HALF_DOUBLE_PENDING, result.aggregate.status)
    }

    @Test
    fun `sound aggregation treats absent top label as zero`() {
        val analyses = listOf(
            listOf(score(1, "Music", .8f), score(2, "Speech", .4f)),
            listOf(score(1, "Music", .6f))
        )
        val result = TrackAnalysisAggregator.aggregateScores(analyses)

        assertEquals(.7f, result[0].averageScore, 0.001f)
        assertEquals(.2f, result[1].averageScore, 0.001f)
        assertEquals(.4f, result[1].averageWhenPresent, 0.001f)
        assertEquals(1, result[1].presentCount)
        assertEquals(2, result[1].analysisCount)
    }

    @Test
    fun `sound aggregate retains only top twenty`() {
        val result = TrackAnalysisAggregator.aggregateScores(
            listOf((0 until 25).map { score(it, "label-$it", it / 100f) })
        )

        assertEquals(20, result.size)
        assertEquals("label-24", result.first().label)
        assertEquals("label-5", result.last().label)
    }

    @Test
    fun `mood labels are averaged across every analysis`() {
        val result = TrackAnalysisAggregator.aggregateScores(
            analyses = listOf(
                listOf(score(271, "Happy music", .2f), score(272, "Sad music", .8f)),
                listOf(score(271, "Happy music", .6f), score(272, "Sad music", .4f))
            ),
            limit = Int.MAX_VALUE
        )

        assertEquals(.6f, result.first { it.label == "Sad music" }.averageScore, 0.001f)
        assertEquals(.4f, result.first { it.label == "Happy music" }.averageScore, 0.001f)
    }

    private fun bpm(id: String, value: Float) = BpmMeasurement(
        id = id,
        measuredAtEpochMs = id.first().code.toLong(),
        bpm = value,
        confidence = .9f,
        analyzedSeconds = 60f
    )

    private fun score(index: Int, label: String, score: Float) = AudioClassScore(index, label, score)
}
