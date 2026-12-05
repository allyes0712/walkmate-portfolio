package com.example.chatagent.platform.weather

import com.example.chatagent.platform.weather.KmaStation
import com.example.chatagent.platform.weather.KmaStationRegistry
import com.example.chatagent.platform.weather.KmaWeatherProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class KmaWeatherProviderTest {

    private val provider = KmaWeatherProvider("dummy_key")

    @Test
    fun nearestStationMatchingWorksForMajorCities() {
        // 서울시청 부근
        val seoul = KmaStationRegistry.findNearestStation(37.5665, 126.9780)
        assertEquals(108, seoul.id)
        assertEquals("서울", seoul.name)

        // 수원역 부근
        val suwon = KmaStationRegistry.findNearestStation(37.2656, 127.0000)
        assertEquals(119, suwon.id)
        assertEquals("수원", suwon.name)

        // 제주시청 부근
        val jeju = KmaStationRegistry.findNearestStation(33.4996, 126.5312)
        assertEquals(184, jeju.id)
        assertEquals("제주", jeju.name)
    }

    @Test
    fun parseClearWeatherLine() {
        val station = KmaStation(108, "서울", 37.5714, 126.9658)
        val clearLine = "202609061000 108   5  3.0  -9 -9.0   -9 1004.4 1014.2 -9  -9.0  25.2  14.9  53.0  16.9   -9.0   -9.0   -9.0   -9.0   -9.0   -9.0   -9.0 -9 -9 -                        2   1   -9 -         -9  -9  -9  3450  1.0  2.23 -9  25.4  24.0  23.6  23.8  25.1  -9 -9.0 -9  3  2"
        val lines = listOf("#START7777", clearLine, "#7777END")

        val info = provider.parseObservationLine(lines, station)

        assertNotNull(info)
        assertEquals("맑음", info!!.condition)
        assertEquals(25.2f, info.temperature, 0.01f)
        assertEquals(53.0f, info.humidity!!, 0.01f)
        assertEquals("서울", info.stationName)
    }

    @Test
    fun parseRainyWeatherLine() {
        val station = KmaStation(108, "서울", 37.5714, 126.9658)
        val rainLine = "202405151500 108  27  2.8  27 10.0 1339 1001.2 1011.5  7  -1.3  11.8  10.2  90.0  12.4    3.0    3.0    3.0   -9.0   -9.0   -9.0   -9.0 63 66 1901                    10   9    6 StNs      -9   2   7   882  0.0  0.15 -9  14.2  18.3  18.4  17.9  18.0  -9 -9.0 -9  4  1"
        val lines = listOf("#START7777", rainLine, "#7777END")

        val info = provider.parseObservationLine(lines, station)

        assertNotNull(info)
        assertEquals("비", info!!.condition)
        assertEquals(11.8f, info.temperature, 0.01f)
        assertEquals(90.0f, info.humidity!!, 0.01f)
    }

    @Test
    fun conditionClassificationRules() {
        // 눈
        assertEquals("눈", provider.determineCondition(ta = -2f, rn = 1.0f, wp = -9, ww = "-", caTot = 10))
        assertEquals("눈", provider.determineCondition(ta = 3f, rn = 0f, wp = 7, ww = "-", caTot = 10))

        // 비
        assertEquals("비", provider.determineCondition(ta = 15f, rn = 2.0f, wp = -9, ww = "-", caTot = 10))
        assertEquals("비", provider.determineCondition(ta = 15f, rn = 0f, wp = 6, ww = "-", caTot = 10))

        // 전운량 기준
        assertEquals("흐림", provider.determineCondition(ta = 20f, rn = -9f, wp = -9, ww = "-", caTot = 10))
        assertEquals("흐림", provider.determineCondition(ta = 20f, rn = -9f, wp = -9, ww = "-", caTot = 9))
        assertEquals("구름많음", provider.determineCondition(ta = 20f, rn = -9f, wp = -9, ww = "-", caTot = 8))
        assertEquals("구름많음", provider.determineCondition(ta = 20f, rn = -9f, wp = -9, ww = "-", caTot = 6))
        assertEquals("맑음", provider.determineCondition(ta = 20f, rn = -9f, wp = -9, ww = "-", caTot = 5))
        assertEquals("맑음", provider.determineCondition(ta = 20f, rn = -9f, wp = -9, ww = "-", caTot = 0))
    }

    @Test
    fun invalidLinesReturnNull() {
        val station = KmaStation(108, "서울", 37.5714, 126.9658)
        assertNull(provider.parseObservationLine(emptyList(), station))
        assertNull(provider.parseObservationLine(listOf("#START7777", "#7777END"), station))
        assertNull(provider.parseObservationLine(listOf("Short line"), station))
    }
}
