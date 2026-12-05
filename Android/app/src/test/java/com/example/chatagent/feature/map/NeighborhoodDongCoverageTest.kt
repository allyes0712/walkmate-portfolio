package com.example.chatagent.feature.map

import com.example.chatagent.feature.map.domain.CellDongAlias
import com.example.chatagent.feature.map.domain.DongCoverage
import com.example.chatagent.feature.map.domain.NeighborhoodDongCoverage
import org.junit.Assert.assertEquals
import org.junit.Test

class NeighborhoodDongCoverageTest {
    @Test fun keepsAllDongsAndCountsEachCoveredCellOnce() {
        val result = NeighborhoodDongCoverage.aggregate(listOf(
            CellDongAlias("a", "관악구", "DISTRICT"),
            CellDongAlias("a", "서울 관악구 신림동", "FULL_ADDRESS"),
            CellDongAlias("a", "신림동", "NEIGHBORHOOD"),
            CellDongAlias("b", "신림동", "NEIGHBORHOOD"),
            CellDongAlias("c", "서울 관악구 봉천동", "FULL_ADDRESS")
        ))
        assertEquals(listOf(DongCoverage("신림동", 2), DongCoverage("봉천동", 1)), result)
    }

    @Test fun explicitDongBeatsConflictingFullAddressInOneCell() {
        val result = NeighborhoodDongCoverage.aggregate(listOf(
            CellDongAlias("a", "봉천동", "NEIGHBORHOOD"),
            CellDongAlias("a", "서울 관악구 신림동", "FULL_ADDRESS")
        ))
        assertEquals(listOf(DongCoverage("봉천동", 1)), result)
    }
}
