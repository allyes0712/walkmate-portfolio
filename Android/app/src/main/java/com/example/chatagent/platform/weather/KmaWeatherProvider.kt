package com.example.chatagent.platform.weather

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 기상청 API 허브 (apihub.kma.go.kr) 지상종관관측(ASOS) 시간자료 API 기반 날씨 제공자.
 *
 * - 기록 당시의 날짜/시간(observedAtMillis) 및 위치(latitude, longitude)를 기준으로
 *   가장 가까운 관측소(97개 ASOS 관측소)의 실제 시간별 관측값을 가져옵니다.
 * - 과거 수년 전 기록부터 오늘 최신 관측까지 안정적으로 실시간/과거 날씨를 소급 보강할 수 있습니다.
 */
class KmaWeatherProvider(
    private val authKey: String = ""
) : WeatherProvider {

    companion object {
        private const val TAG = "KmaWeatherProvider"
        private const val BASE_URL = "https://apihub.kma.go.kr/api/typ01/url/kma_sfctm2.php"
        private val KST_TIME_ZONE = TimeZone.getTimeZone("GMT+9")
    }

    override suspend fun fetchWeather(request: WeatherLookupRequest): WeatherInfo? = withContext(Dispatchers.IO) {
        val key = authKey.trim()
        if (key.isBlank()) {
            Log.w(TAG, "KMA authKey is blank. Weather lookup skipped.")
            return@withContext null
        }

        val station = KmaStationRegistry.findNearestStation(request.latitude, request.longitude)

        // 1차 시도: 요청된 시점의 해당 정시 (예: 11시 15분 -> 11시 00분)
        val primaryTm = formatKstTimestamp(request.observedAtMillis)
        var info = queryObservation(primaryTm, station, key)

        // 2차 시도: 아직 당일 최신 시간 관측치가 미발표되었거나 누락된 경우 직전 1시간 전 정시로 조회
        if (info == null) {
            val fallbackTm = formatKstTimestamp(request.observedAtMillis - 3_600_000L)
            if (fallbackTm != primaryTm) {
                info = queryObservation(fallbackTm, station, key)
            }
        }

        info
    }

    private fun formatKstTimestamp(millis: Long): String {
        val sdf = SimpleDateFormat("yyyyMMddHH00", Locale.US).apply {
            timeZone = KST_TIME_ZONE
        }
        return sdf.format(Date(millis))
    }

    private fun queryObservation(tm: String, station: KmaStation, key: String): WeatherInfo? {
        val urlStr = "$BASE_URL?tm=$tm&stn=${station.id}&help=0&authKey=$key"
        return try {
            val connection = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", "chatAgent-Android")
            }

            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                Log.w(TAG, "HTTP error: ${connection.responseCode} for url: $urlStr")
                connection.disconnect()
                return null
            }

            val reader = BufferedReader(InputStreamReader(connection.inputStream, "EUC-KR"))
            val lines = reader.readLines()
            connection.disconnect()

            parseObservationLine(lines, station)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to query weather from KMA", e)
            null
        }
    }

    internal fun parseObservationLine(lines: List<String>, station: KmaStation): WeatherInfo? {
        val dataLine = lines.firstOrNull { line ->
            line.isNotBlank() && !line.startsWith("#") && line.length >= 170
        } ?: return null

        try {
            // 고정폭(Fixed-width) 컬럼 파싱
            // TA (기온 °C): 63..69
            val taStr = dataLine.substring(63, 69).trim()
            val ta = taStr.toFloatOrNull() ?: return null
            if (ta <= -90f) return null // 결측치

            // HM (습도 %): 75..81
            val hmStr = dataLine.substring(75, 81).trim()
            val hm = hmStr.toFloatOrNull()?.takeIf { it in 0f..100f }

            // RN (강수량 mm): 87..94
            val rnStr = dataLine.substring(87, 94).trim()
            val rn = rnStr.toFloatOrNull() ?: -9f

            // WP (과거일기 코드): 139..141
            val wpStr = dataLine.substring(139, 141).trim()
            val wp = wpStr.toIntOrNull() ?: -9

            // WW (현재일기 코드): 142..165
            val ww = dataLine.substring(142, 165).trim()

            // CA_TOT (전운량 1/10): 165..169
            val caStr = dataLine.substring(165, 169).trim()
            val caTot = caStr.toIntOrNull() ?: -9

            // 날씨 상태 매핑 (맑음, 구름많음, 흐림, 비, 눈)
            val condition = determineCondition(ta = ta, rn = rn, wp = wp, ww = ww, caTot = caTot)

            return WeatherInfo(
                condition = condition,
                temperature = ta,
                humidity = hm,
                stationName = station.name
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse KMA observation dataLine: $dataLine", e)
            return null
        }
    }

    internal fun determineCondition(
        ta: Float,
        rn: Float,
        wp: Int,
        ww: String,
        caTot: Int
    ): String {
        // 1. 눈 체크
        val isSnow = wp in listOf(7, 70, 71, 72, 73, 74, 75, 76, 77, 78, 79) ||
            ww.contains("눈") ||
            (rn > 0f && ta <= 1.0f)
        if (isSnow) return "눈"

        // 2. 비 체크
        val isRain = rn > 0f ||
            wp in listOf(5, 6, 8, 50, 51, 60, 61, 62, 63, 64, 65, 66, 80, 81, 82) ||
            ww.contains("비") || ww.contains("소나기")
        if (isRain) return "비"

        // 3. 전운량 (0~10) 기준 하늘 상태
        return when (caTot) {
            in 0..5 -> "맑음"
            in 6..8 -> "구름많음"
            in 9..10 -> "흐림"
            else -> "맑음"
        }
    }
}
