package com.example.chatagent.feature.history

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.presentation.weatherDisplaySummary
import org.junit.Assert.*
import org.junit.Test

class HistoryDisplayTextTest {
    @Test fun weatherDecorationIsRemovedWithoutLosingMeasurements() {
        for (condition in listOf("맑음", "구름많음", "흐림", "비", "눈")) {
            val item = HistoryItem(weather = condition, temperature = 21.5f, humidity = 60f)
            assertEquals("$condition 21.5°C • 습도 60%", item.weatherDisplaySummary)
            assertTrue(item.weatherSummary.startsWith(item.weatherEmoji))
        }
    }

    @Test fun partialWeatherAndEmptyWeatherRemainReadable() {
        assertEquals("", HistoryItem().weatherDisplaySummary)
        assertEquals("21.5°C", HistoryItem(temperature = 21.5f).weatherDisplaySummary)
        assertEquals("습도 60%", HistoryItem(humidity = 60f).weatherDisplaySummary)
    }

    @Test fun userNotesAreNotModified() {
        val note = "오늘 즐거웠음 😊"
        val item = HistoryItem(note = note, weather = "맑음")
        assertEquals("맑음", item.weatherDisplaySummary)
        assertEquals(note, item.note)
    }
}
