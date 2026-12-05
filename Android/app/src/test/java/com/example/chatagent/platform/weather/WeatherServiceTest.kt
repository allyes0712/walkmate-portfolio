package com.example.chatagent.platform.weather

import com.example.chatagent.platform.weather.WeatherInfo
import com.example.chatagent.platform.weather.WeatherProvider
import com.example.chatagent.platform.weather.WeatherService
import com.example.chatagent.feature.history.data.maintenance.isDummyWeather
import com.example.chatagent.feature.history.data.maintenance.needsWeatherEnrichment
import com.example.chatagent.feature.history.data.maintenance.toWeatherLookupRequestOrNull
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherServiceTest {
    @After
    fun tearDown() {
        WeatherService.installProvider(null)
    }

    @Test
    fun historyCreatesLookupRequestWithItsExactTimeAndLocation() {
        val item = HistoryItem(
            timestamp = 1_725_558_230_000L,
            latitude = 37.5665,
            longitude = 126.9780
        )

        val request = item.toWeatherLookupRequestOrNull()!!

        assertEquals(item.timestamp, request.observedAtMillis)
        assertEquals(37.5665, request.latitude, 0.0)
        assertEquals(126.9780, request.longitude, 0.0)
    }

    @Test
    fun configuredProviderReceivesRecordTimeAndLocation() = runBlocking {
        val expected = HistoryItem(
            timestamp = 1_725_558_230_000L,
            latitude = 37.5665,
            longitude = 126.9780
        ).toWeatherLookupRequestOrNull()!!
        var received = expected.copy(observedAtMillis = 1L)
        WeatherService.installProvider(WeatherProvider { request ->
            received = request
            WeatherInfo("맑음", 24.5f, 61f)
        })

        val result = WeatherService.fetchWeather(expected)

        assertEquals(expected, received)
        assertEquals(WeatherInfo("맑음", 24.5f, 61f), result)
    }

    @Test
    fun missingProviderLeavesWeatherEmpty() = runBlocking {
        val request = HistoryItem(
            timestamp = 1_725_558_230_000L,
            latitude = 37.5665,
            longitude = 126.9780
        ).toWeatherLookupRequestOrNull()!!

        assertNull(WeatherService.fetchWeather(request))
    }

    @Test
    fun recentWeatherRejectsOldDistantAndFutureObservations() = runBlocking {
        val original = WeatherLookupRequest(2_000_000L, 37.5665, 126.9780)
        WeatherService.installProvider(WeatherProvider { WeatherInfo("맑음", 24f) })
        WeatherService.fetchWeather(original)
        assertEquals(original, WeatherService.recentWeather(original.copy(observedAtMillis = 3_000_000L))?.request)
        assertNull(WeatherService.recentWeather(original.copy(observedAtMillis = 3_800_001L)))
        assertNull(WeatherService.recentWeather(original.copy(latitude = 38.0)))
        assertNull(WeatherService.recentWeather(original.copy(observedAtMillis = 1_999_999L)))
    }

    @Test
    fun olderHistoryAndFailedLookupDoNotReplaceRecentWeather() = runBlocking {
        val original = WeatherLookupRequest(2_000_000L, 37.5665, 126.9780)
        WeatherService.installProvider(WeatherProvider { request ->
            if (request.observedAtMillis == 2_000_001L) null else WeatherInfo("맑음", 24f)
        })
        WeatherService.fetchWeather(original)
        WeatherService.fetchWeather(original.copy(observedAtMillis = 1_000_000L))
        WeatherService.fetchWeather(original.copy(observedAtMillis = 2_000_001L))
        assertEquals(original, WeatherService.recentWeather(original.copy(observedAtMillis = 2_000_002L))?.request)
        WeatherService.installProvider(null)
        assertNull(WeatherService.recentWeather(original))
    }

    @Test
    fun dummyWeatherItemDetectedAndReEnriched() {
        val dummyItem = HistoryItem(
            timestamp = 1_725_558_230_000L,
            latitude = 37.5665,
            longitude = 126.9780,
            weather = "맑음",
            temperature = 23.0f,
            humidity = 58.0f
        )
        assertTrue(dummyItem.isDummyWeather())
        assertTrue(dummyItem.needsWeatherEnrichment())

        val realItem = HistoryItem(
            timestamp = 1_725_558_230_000L,
            latitude = 37.5665,
            longitude = 126.9780,
            weather = "맑음",
            temperature = 26.5f,
            humidity = 65.0f
        )
        assertFalse(realItem.isDummyWeather())
        assertFalse(realItem.needsWeatherEnrichment())
    }
}
