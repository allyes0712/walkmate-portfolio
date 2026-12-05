package com.example.chatagent.feature.game

import com.example.chatagent.platform.rendering3d.scene.GardenSceneTime
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone

class GardenSceneTimeTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private fun at(date: LocalDate, time: String) = date.atTime(LocalTime.parse(time)).atZone(zone).toInstant().toEpochMilli()

    @Test fun seasonalEventsDriveDawnSunsetAndNight() {
        val date = LocalDate.of(2026, 10, 15)
        assertEquals(0f, GardenSceneTime.phaseHour(at(date, "06:00")), 0f)
        assertEquals(6f, GardenSceneTime.phaseHour(at(date, "06:10")), 0f)
        assertEquals(6.5f, GardenSceneTime.phaseHour(at(date, "06:25")), .001f)
        assertEquals(12f, GardenSceneTime.phaseHour(at(date, "12:00")), 0f)
        assertEquals(17f, GardenSceneTime.phaseHour(at(date, "17:10")), 0f)
        assertEquals(18f, GardenSceneTime.phaseHour(at(date, "17:55")), 0f)
        assertEquals(18.5f, GardenSceneTime.phaseHour(at(date, "18:10")), .001f)
        assertEquals(20f, GardenSceneTime.phaseHour(at(date, "18:25")), 0f)
    }

    @Test fun summerHasEarlierSunriseAndLaterSunsetThanWinter() {
        val winter = GardenSceneTime.seasonalMinutes(LocalDate.of(2026, 1, 15))
        val summer = GardenSceneTime.seasonalMinutes(LocalDate.of(2026, 6, 15))
        assertTrue(summer[0] < winter[0])
        assertTrue(summer[1] > winter[1])
    }

    @Test fun dailyChangesStaySmoothAcrossMonthYearAndLeapDayBoundaries() {
        for (year in listOf(2024, 2026)) {
            var date = LocalDate.of(year, 1, 1)
            repeat(date.lengthOfYear()) {
                val today = GardenSceneTime.seasonalMinutes(date)
                val tomorrow = GardenSceneTime.seasonalMinutes(date.plusDays(1))
                assertTrue(kotlin.math.abs(today[0] - tomorrow[0]) < 2f)
                assertTrue(kotlin.math.abs(today[1] - tomorrow[1]) < 2f)
                assertTrue(today[0] < today[1])
                date = date.plusDays(1)
            }
        }
    }

    @Test fun scheduleUsesKoreanTimeRegardlessOfDeviceTimeZone() {
        val original = TimeZone.getDefault()
        try {
            val now = at(LocalDate.of(2026, 10, 15), "17:55")
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            assertEquals(18f, GardenSceneTime.phaseHour(now), 0f)
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            assertEquals(18f, GardenSceneTime.phaseHour(now), 0f)
        } finally { TimeZone.setDefault(original) }
    }
}
