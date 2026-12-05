package com.example.chatagent.feature.chat

import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.domain.withLinkedHistoryTargets
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeatherFieldRecordLinkTest {
    private fun record(field: String, historyId: String?) = ConversationFieldRecordSnapshot(
        id = field, field = field, sourceMessageId = "message", sourceMessageCreatedAt = 100L,
        historyId = historyId, entityKey = null, entityLabel = null, expression = "춥다",
        fieldValue = "추위", sourceEvidence = "춥다", topic = "날씨", sentiment = null,
        createdAt = 110L
    )

    @Test fun showsOnlyTheTemperatureOfTheLinkedWeatherHistory() {
        val records = listOf(record("WEATHER", "walk-1"), record("WEATHER", null),
            record("WEATHER", "missing"), record("LOCATION", "walk-1"))
        val result = records.withLinkedHistoryTargets(listOf(
            HistoryItem(id = "walk-1", temperature = 10.7f),
            HistoryItem(id = "walk-2", temperature = 21f)
        ))

        assertEquals(10.7f, result[0].linkedHistoryTemperatureC)
        assertEquals("10.7°C", result[0].linkedHistoryTarget)
        assertEquals(true, result[0].hasHistoryData)
        result.drop(1).forEach { assertNull(it.linkedHistoryTemperatureC) }
        result.drop(1).forEach { assertNull(it.linkedHistoryTarget) }
        result.drop(1).forEach { assertEquals(false, it.hasHistoryData) }
    }
}
