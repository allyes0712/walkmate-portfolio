package com.example.chatagent.feature.history.data.maintenance

import com.example.chatagent.feature.history.data.storage.HistoryRecordStore
import com.example.chatagent.platform.weather.WeatherInfo
import com.example.chatagent.platform.weather.WeatherLookupRequest
import com.example.chatagent.platform.weather.WeatherService
import com.example.chatagent.feature.history.data.maintenance.isDummyWeather
import com.example.chatagent.feature.history.data.maintenance.needsWeatherEnrichment
import com.example.chatagent.feature.history.data.maintenance.toWeatherLookupRequestOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** App-owned maintenance. Requests are serialized; responses patch only unchanged weather input. */
class HistoryWeatherEnricher(
    private val store: HistoryRecordStore,
    private val scope: CoroutineScope,
    private val fetch: suspend (WeatherLookupRequest) -> WeatherInfo? = WeatherService::fetchWeather,
    private val configured: () -> Boolean = { WeatherService.isConfigured },
    private val onError: (Exception) -> Unit = {}
) {
    private val requests = Mutex()
    private var refreshJob: Job? = null
    fun refresh() {
        if (!configured() || refreshJob?.isActive == true) return
        refreshJob = scope.launch { requests.withLock {
            store.records.value.map { it.id }.forEach { enrichOne(it) }
        } }
    }
    fun enrich(id: String) {
        if (configured()) scope.launch { requests.withLock { enrichOne(id) } }
    }
    private suspend fun enrichOne(id: String) {
        try {
            val before = store.records.value.firstOrNull { it.id == id } ?: return
            if (!before.needsWeatherEnrichment()) return
            val request = before.toWeatherLookupRequestOrNull() ?: return
            val info = fetch(request) ?: return
            store.updateRecord(id) { latest ->
                if (latest.toWeatherLookupRequestOrNull() != request ||
                    latest.weather != before.weather || latest.temperature != before.temperature ||
                    latest.humidity != before.humidity) latest
                else {
                    val dummy = latest.isDummyWeather()
                    latest.copy(
                        weather = if (dummy || latest.weather == null) info.condition else latest.weather,
                        temperature = if (dummy || latest.temperature == null) info.temperature else latest.temperature,
                        humidity = if (dummy || latest.humidity == null) info.humidity else latest.humidity
                    )
                }
            }
        } catch (cancelled: CancellationException) { throw cancelled
        } catch (error: Exception) { onError(error) }
    }
}
