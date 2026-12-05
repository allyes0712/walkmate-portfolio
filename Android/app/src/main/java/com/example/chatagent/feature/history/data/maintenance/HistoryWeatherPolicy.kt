package com.example.chatagent.feature.history.data.maintenance

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.weather.WeatherLookupRequest

internal fun HistoryItem.toWeatherLookupRequestOrNull(): WeatherLookupRequest? {
    val lat = latitude ?: return null
    val lng = longitude ?: return null
    return WeatherLookupRequest(
        observedAtMillis = timestamp,
        latitude = lat,
        longitude = lng
    ).takeIf {
        it.observedAtMillis > 0L &&
            it.latitude.isFinite() && it.latitude in -90.0..90.0 &&
            it.longitude.isFinite() && it.longitude in -180.0..180.0
    }
}

internal fun HistoryItem.isDummyWeather(): Boolean {
    val temp = temperature ?: return false
    val hum = humidity ?: return false
    // 사용자가 임의로 입력했던 23도 58% 근사값(22.2°C~23.8°C, 57%~59%)을 감지하여 재조회 대상으로 지정
    val tempMatch = kotlin.math.abs(temp - 23f) <= 0.8f
    val humMatch = kotlin.math.abs(hum - 58f) <= 1.0f
    return tempMatch && humMatch
}

internal fun HistoryItem.needsWeatherEnrichment(): Boolean =
    weather == null || temperature == null || humidity == null || isDummyWeather()
