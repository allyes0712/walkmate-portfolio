package com.example.chatagent.feature.history

import com.example.chatagent.feature.history.domain.stay.*
import com.google.android.gms.maps.model.LatLng
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class StayPlaceDaysTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private fun time(value: String) = ZonedDateTime.parse(value + "+09:00[Asia/Seoul]").toInstant().toEpochMilli()
    private fun group(vararg visits: StayPlaceVisit) = StayPlaceGroup("group", LatLng(37.0, 127.0), listOf(
        StayPlaceSuggestion("point", "walk", LatLng(37.0, 127.0), 0.0, 27.0, visits.toList())
    ))

    @Test fun visitsOnSameDateShowOneDayWithUnionTime() {
        val days = group(
            StayPlaceVisit("walk", time("2026-10-12T14:00:00"), time("2026-10-12T14:10:00")),
            StayPlaceVisit("other", time("2026-10-12T14:05:00"), time("2026-10-12T14:15:00"))
        ).days(zone)
        assertEquals(1, days.size)
        assertEquals(900.0, days.single().observedSeconds, 0.0)
    }

    @Test fun visitAcrossMidnightIsAllocatedToBothDaysNewestFirst() {
        val days = group(StayPlaceVisit("walk", time("2026-10-11T23:58:00"), time("2026-10-12T00:03:00"))).days(zone)
        assertEquals(listOf("2026-10-12", "2026-10-11"), days.map { it.date.toString() })
        assertEquals(180.0, days[0].observedSeconds, 0.0)
        assertEquals(120.0, days[1].observedSeconds, 0.0)
    }

    @Test fun endingAtMidnightDoesNotAddEmptyNextDay() {
        val days = group(StayPlaceVisit("walk", time("2026-10-11T23:58:00"), time("2026-10-12T00:00:00"))).days(zone)
        assertEquals(1, days.size)
        assertEquals("2026-10-11", days.single().date.toString())
    }
    @Test fun placeMemoTargetsIncludeEveryRecordAcrossDaysOnceAtOriginalCoordinates() {
        val start = time("2026-10-12T14:00:00")
        val first = StayPlaceSuggestion("a", "first", LatLng(37.0, 127.0), 240.0, 27.0, listOf(
            StayPlaceVisit("first", start, start + 120_000),
            StayPlaceVisit("first", start + 300_000, start + 420_000)
        ))
        val second = StayPlaceSuggestion("b", "second", LatLng(37.0001, 127.0), 120.0, 27.0, listOf(
            StayPlaceVisit("second", start, start + 120_000)
        ))
        val nextDay = StayPlaceSuggestion("c", "other-day", LatLng(37.0, 127.0), 120.0, 27.0, listOf(
            StayPlaceVisit("other-day", start + 86_400_000, start + 86_520_000)
        ))
        val group = StayPlaceGroup("group", first.position, listOf(first, second, nextDay))
        assertEquals(listOf(
            StayPlaceMemoTarget("first", first.position),
            StayPlaceMemoTarget("second", second.position),
            StayPlaceMemoTarget("other-day", nextDay.position)
        ), group.memoTargets())
    }

}
