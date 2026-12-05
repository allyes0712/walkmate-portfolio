package com.example.chatagent.platform.weather

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class CurrentWeatherLoaderTest {
    private val seoul = WeatherPosition(37.5665, 126.9780)
    private val weather = WeatherInfo("맑음", 24f)

    @Test
    fun firstLookupUsesCurrentTimeAndReceivedLocation() = runTest {
        val requests = mutableListOf<WeatherLookupRequest>()
        val loader = CurrentWeatherLoader { requests += it; weather }

        assertEquals(weather, loader.load(seoul, 1_800_000_000_000L, 0L))

        assertEquals(listOf(WeatherLookupRequest(1_800_000_000_000L, seoul.latitude, seoul.longitude)), requests)
    }

    @Test
    fun smallLocationChangesDoNotRefetchButTenMinutesDoes() = runTest {
        var calls = 0
        val loader = CurrentWeatherLoader { calls++; weather }
        loader.load(seoul, 1L, 0L)
        loader.load(seoul.copy(latitude = seoul.latitude + 0.001), 60_001L, 60_000L)
        loader.load(seoul, 600_000L, 599_999L)
        assertEquals(1, calls)

        loader.load(seoul, 600_001L, 600_000L)
        assertEquals(2, calls)
    }

    @Test
    fun movementIsMeasuredFromLastWeatherLocationNotLastPoll() = runTest {
        val requests = mutableListOf<WeatherLookupRequest>()
        val loader = CurrentWeatherLoader { requests += it; weather }
        loader.load(seoul, 1L, 0L)
        loader.load(seoul.copy(latitude = seoul.latitude + 0.005), 60_001L, 60_000L)
        val moved = seoul.copy(latitude = seoul.latitude + 0.01)
        loader.load(moved, 120_001L, 120_000L)

        assertEquals(2, requests.size)
        assertEquals(moved.latitude, requests.last().latitude, 0.0)
    }

    @Test
    fun resumeOrManualRefreshBypassesCache() = runTest {
        var calls = 0
        val loader = CurrentWeatherLoader { calls++; weather }
        loader.load(seoul, 1L, 0L)
        loader.load(seoul, 2L, 1L, force = true)
        assertEquals(2, calls)
    }

    @Test
    fun failedRefreshClearsOldWeatherAndRetriesOnNextPoll() = runTest {
        var calls = 0
        val loader = CurrentWeatherLoader { if (++calls == 2) null else weather }
        loader.load(seoul, 1L, 0L)
        val moved = seoul.copy(latitude = seoul.latitude + 0.02)
        assertNull(loader.load(moved, 60_001L, 60_000L))
        assertEquals(weather, loader.load(moved, 120_001L, 120_000L))
        assertEquals(3, calls)
    }

    @Test
    fun lossOfPermissionOrLocationInvalidatesCachedWeather() = runTest {
        var calls = 0
        val loader = CurrentWeatherLoader { calls++; weather }
        loader.load(seoul, 1L, 0L)
        loader.clear()
        loader.load(seoul, 2L, 1L)
        assertEquals(2, calls)
    }

    @Test
    fun providerExceptionDoesNotCrashAndCanBeRetried() = runTest {
        var calls = 0
        val loader = CurrentWeatherLoader { if (++calls == 1) error("offline") else weather }
        assertNull(loader.load(seoul, 1L, 0L))
        assertEquals(weather, loader.load(seoul, 2L, 1L))
    }

    @Test
    fun cancellationPropagatesWhenScreenLeavesForeground() = runTest {
        val loader = CurrentWeatherLoader { throw CancellationException("screen stopped") }
        try {
            loader.load(seoul, 1L, 0L)
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            // Expected: lifecycle cancellation must stop the request loop.
        }
    }
}
