package com.example.chatagent.platform.weather


/**
 * 날씨 API에 전달할 기록 시점과 위치입니다.
 *
 * API 구현은 [WeatherProvider]만 구현하면 되며, 반드시 [observedAtMillis] 시점의
 * 관측값을 반환해야 합니다. 현재 날씨를 대신 반환하면 안 됩니다.
 */
data class WeatherLookupRequest(
    val observedAtMillis: Long,
    val latitude: Double,
    val longitude: Double
)

data class WeatherInfo(
    val condition: String,
    val temperature: Float,
    val humidity: Float? = null,
    val stationName: String = ""
)

fun interface WeatherProvider {
    suspend fun fetchWeather(request: WeatherLookupRequest): WeatherInfo?
}

/**
 * 날씨 API 교체 지점입니다.
 *
 * 현재는 신뢰할 수 있는 API가 없어 provider를 기본 등록하지 않습니다. 추후 API가
 * 준비되면 앱 초기화 시 [installProvider]로 구현체를 주입하면 신규/기존 History가
 * 기록 당시 날짜, 시간, 위치를 기준으로 자동 보강됩니다.
 */
data class CachedWeather(val request: WeatherLookupRequest, val weather: WeatherInfo)

object WeatherService {
    @Volatile
    private var latestWeather: CachedWeather? = null
    @Volatile
    private var provider: WeatherProvider? = null

    val isConfigured: Boolean
        get() = provider != null

    fun installProvider(weatherProvider: WeatherProvider?) {
        latestWeather = null
        provider = weatherProvider
    }

    suspend fun fetchWeather(request: WeatherLookupRequest): WeatherInfo? {
        if (!request.isValid()) return null
        val activeProvider = provider
        val weather = activeProvider?.fetchWeather(request)?.normalized() ?: return null
        synchronized(this) {
            if (provider === activeProvider &&
                request.observedAtMillis >= (latestWeather?.request?.observedAtMillis ?: 0L)) {
                latestWeather = CachedWeather(request, weather)
            }
        }
        return weather
    }

    /** Recommendations may reuse observations up to 30 minutes old within 5 km. */
    fun recentWeather(request: WeatherLookupRequest): CachedWeather? {
        if (!request.isValid()) return null
        val cached = latestWeather ?: return null
        if (request.observedAtMillis - cached.request.observedAtMillis !in 0L..1_800_000L) return null
        val latDelta = Math.toRadians(request.latitude - cached.request.latitude)
        val lngDelta = Math.toRadians(request.longitude - cached.request.longitude)
        val a = kotlin.math.sin(latDelta / 2).let { it * it } +
            kotlin.math.cos(Math.toRadians(request.latitude)) *
            kotlin.math.cos(Math.toRadians(cached.request.latitude)) *
            kotlin.math.sin(lngDelta / 2).let { it * it }
        val distance = 6_371_000 * 2 * kotlin.math.asin(kotlin.math.sqrt(a.coerceIn(0.0, 1.0)))
        return cached.takeIf { distance <= 5_000 }
    }

    private fun WeatherLookupRequest.isValid(): Boolean =
        observedAtMillis > 0L &&
            latitude.isFinite() && latitude in -90.0..90.0 &&
            longitude.isFinite() && longitude in -180.0..180.0

    private fun WeatherInfo.normalized(): WeatherInfo? {
        if (condition.isBlank() || temperature !in -80f..70f) return null
        return copy(humidity = humidity?.takeIf { it in 0f..100f })
    }
}
