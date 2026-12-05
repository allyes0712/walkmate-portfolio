package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.shouldSkipWeatherEmbeddingForSqlIntersection
import com.example.chatagent.feature.chat.retrieval.HistoryRequestType
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherSqlEmbeddingGateTest {
    private val odd = HistoryItem(id = "odd")
    private val cloudy = HistoryItem(id = "cloudy")
    private val activity = QueryCondition("ACTIVITY", "산책한", "산책한")
    private val media = QueryCondition("MEDIA", "odd", "odd")
    private val weather = QueryCondition("WEATHER", "구름많음", "날씨")
    private val conditions = listOf(activity, media, weather)

    @Test fun retrieveFallsBackToEmbeddingWhenThreeSqlConditionsHaveNoIntersection() {
        val matches = mapOf(
            activity to setOf("odd", "cloudy"),
            media to setOf("odd"),
            weather to setOf("cloudy")
        )

        assertFalse(shouldSkipWeatherEmbeddingForSqlIntersection(
            HistoryRequestType.RETRIEVE, listOf(odd, cloudy), conditions, matches
        ))
        assertTrue(shouldSkipWeatherEmbeddingForSqlIntersection(
            HistoryRequestType.EXISTS, listOf(odd, cloudy), conditions, matches
        ))
    }

    @Test fun retrieveKeepsSqlOnlyPathWhenOneRecordMatchesAllConditions() {
        val matches = mapOf(
            activity to setOf("odd", "cloudy"),
            media to setOf("odd"),
            weather to setOf("odd", "cloudy")
        )

        assertTrue(shouldSkipWeatherEmbeddingForSqlIntersection(
            HistoryRequestType.RETRIEVE, listOf(odd, cloudy), conditions, matches
        ))
    }
}
