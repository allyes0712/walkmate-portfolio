package com.example.chatagent.feature.history

import com.example.chatagent.feature.history.domain.stay.*
import com.example.chatagent.feature.history.data.stay.HiddenStaySuggestionCodec
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Test

class HiddenStaySuggestionTest {
    private val first = StayPlaceSuggestion("a:stay:0", "a", LatLng(37.0, 127.0), 120.0, 27.0,
        listOf(StayPlaceVisit("a", 0, 120_000)))
    private val second = first.copy(id = "b:stay:0", recordId = "b", visits = listOf(StayPlaceVisit("b", 300_000, 420_000)))
    private fun hidden() = HiddenStaySuggestion(id = "hidden", pointKeys = setOf(first.dismissalKey(), second.dismissalKey()),
        recordIds = setOf("a", "b"), position = first.position, reason = "신호등·횡단보도 대기", hiddenAt = 123)

    @Test fun entireCurrentPlaceGroupIsHiddenButNewVisitAtSameCoordinateRemainsVisible() {
        val hidden = listOf(hidden())
        assertTrue(first.isHiddenBy(hidden))
        assertTrue(second.isHiddenBy(hidden))
        val newVisit = first.copy(id = "new:stay:0", recordId = "new", visits = listOf(StayPlaceVisit("new", 600_000, 720_000)))
        assertFalse(newVisit.isHiddenBy(hidden))
    }

    @Test fun updatedObservationsAreNotSuppressedByOldIndexId() {
        val updated = first.copy(visits = listOf(StayPlaceVisit("a", 0, 180_000)))
        assertFalse(updated.isHiddenBy(listOf(hidden())))
    }

    @Test fun persistedReasonAndExactTargetsRoundTrip() {
        val item = hidden().copy(reason = "기타: 임시 대기 · 설명\n두 번째 줄")
        assertEquals(listOf(item), HiddenStaySuggestionCodec.decode(HiddenStaySuggestionCodec.encode(listOf(item))))
    }

    @Test fun restoringDismissalMakesBothOriginalSuggestionsVisible() {
        val hidden = listOf(hidden()).filterNot { it.id == "hidden" }
        assertFalse(first.isHiddenBy(hidden))
        assertFalse(second.isHiddenBy(hidden))
    }

    @Test fun emptyReasonIsRejected() {
        assertTrue(runCatching { hidden().copy(reason = " ") }.isFailure)
    }
}
