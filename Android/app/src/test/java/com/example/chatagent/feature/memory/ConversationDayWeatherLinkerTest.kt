package com.example.chatagent.feature.memory

import com.example.chatagent.feature.memory.classification.ConversationDayWeatherLinker
import com.example.chatagent.feature.history.domain.HistoryItem
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConversationDayWeatherLinkerTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private fun at(hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 10, 8, hour, minute)
        .atZone(zone).toInstant().toEpochMilli()

    @Test fun todayWeatherUsesClosestEarlierObservationOnConversationDate() {
        val morning = HistoryItem(id = "morning", timestamp = at(8), temperature = 15f)
        val afternoon = HistoryItem(id = "afternoon", timestamp = at(13), temperature = 19.4f)
        val later = HistoryItem(id = "later", timestamp = at(19), temperature = 12f)
        val result = ConversationDayWeatherLinker.resolve(at(15), listOf(morning, afternoon, later), zone)
        assertEquals("afternoon", result?.id)
    }

    @Test fun sameDayObservationDoesNotRequireUtteranceDateOrTense() {
        val weather = HistoryItem(id = "weather", timestamp = at(12), temperature = 19.4f)
        assertEquals("weather", ConversationDayWeatherLinker.resolve(at(15), listOf(weather), zone)?.id)
    }

    @Test fun staleSameDayObservationIsNotAttached() {
        val weather = HistoryItem(timestamp = at(8), temperature = 15f)
        assertNull(ConversationDayWeatherLinker.resolve(at(23), listOf(weather), zone))
    }

    @Test fun existingHistoryLinkTakesPrecedenceOverConversationDay() {
        val linked = HistoryItem(id = "linked", timestamp = at(8), temperature = 15f)
        val conversationDay = HistoryItem(id = "recent", timestamp = at(14), temperature = 19.4f)
        assertEquals("linked", ConversationDayWeatherLinker.resolve(
            at(15), listOf(linked, conversationDay), zone, linkedHistoryId = "linked"
        )?.id)
        assertNull(ConversationDayWeatherLinker.resolve(
            at(15), listOf(conversationDay), zone, linkedHistoryId = "missing"
        ))
    }
}
