package com.example.chatagent.platform.weather

import kotlinx.coroutines.CancellationException
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal data class WeatherPosition(val latitude: Double, val longitude: Double)

/** Used only for live weather; historical observations keep their original timestamps. */
internal class CurrentWeatherLoader(
    private val fetch: suspend (WeatherLookupRequest) -> WeatherInfo? = WeatherService::fetchWeather
) {
    private var position: WeatherPosition? = null
    private var fetchedAtElapsedMillis = 0L
    private var weather: WeatherInfo? = null

    fun clear() {
        position = null
        weather = null
    }

    suspend fun load(
        current: WeatherPosition,
        nowMillis: Long,
        elapsedMillis: Long,
        force: Boolean = false
    ): WeatherInfo? {
        val previous = position
        if (!force && weather != null && previous != null &&
            elapsedMillis - fetchedAtElapsedMillis in 0 until REFRESH_INTERVAL_MILLIS &&
            distanceMeters(previous, current) < MOVEMENT_METERS
        ) return weather

        // Never present weather for a previous location as current after a failed lookup.
        clear()
        val result = try {
            fetch(WeatherLookupRequest(nowMillis, current.latitude, current.longitude))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if (result != null) {
            position = current
            fetchedAtElapsedMillis = elapsedMillis
            weather = result
        }
        return result
    }

    private fun distanceMeters(from: WeatherPosition, to: WeatherPosition): Double {
        val latDelta = Math.toRadians(to.latitude - from.latitude)
        val lonDelta = Math.toRadians(to.longitude - from.longitude)
        val a = sin(latDelta / 2).let { it * it } +
            cos(Math.toRadians(from.latitude)) * cos(Math.toRadians(to.latitude)) *
            sin(lonDelta / 2).let { it * it }
        return 6_371_000.0 * 2 * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    companion object {
        const val LOCATION_INTERVAL_MILLIS = 60_000L
        const val REFRESH_INTERVAL_MILLIS = 10 * 60_000L
        const val MOVEMENT_METERS = 1_000.0
    }
}
