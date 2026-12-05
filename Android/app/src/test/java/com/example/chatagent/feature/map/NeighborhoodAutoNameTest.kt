package com.example.chatagent.feature.map

import com.example.chatagent.feature.map.domain.Neighborhood
import com.example.chatagent.feature.map.domain.NeighborhoodAutoName
import com.example.chatagent.platform.location.ResolvedLocationAlias
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Test

class NeighborhoodAutoNameTest {
    private fun alias(text: String, type: String, rank: Int) =
        ResolvedLocationAlias(text, text, type, rank)

    @Test fun administrativeNeighborhoodWinsOverFeatureAndFullAddress() {
        val name = NeighborhoodAutoName.fromAliases(listOf(
            alias("카페", "FEATURE", 0), alias("서울특별시 관악구 신림동", "FULL_ADDRESS", 1),
            alias("관악구", "DISTRICT", 2), alias("신림동", "NEIGHBORHOOD", 3)
        ))
        assertEquals("신림동", name)
    }

    @Test fun dongInFullAddressWinsOverCachedDistrict() {
        val name = NeighborhoodAutoName.fromAliases(listOf(
            alias("관악구", "DISTRICT", 0),
            alias("서울특별시 관악구 신림동 123", "FULL_ADDRESS", 1)
        ))
        assertEquals("신림동", name)
        assertEquals("신림동", NeighborhoodAutoName.dongFromAliases(listOf(
            alias("관악구", "DISTRICT", 0),
            alias("서울특별시 관악구 신림동 123", "FULL_ADDRESS", 1)
        )))
    }

    @Test fun districtFallbackAndManualAliasPriority() {
        val automatic = NeighborhoodAutoName.fromAliases(listOf(
            alias("서울특별시", "LOCALITY", 0), alias("관악구", "DISTRICT", 1)
        ))
        assertEquals("관악구", automatic)
        val group = Neighborhood("id", LatLng(37.0, 127.0), automatic!!, alias = "집 근처")
        assertEquals("집 근처", group.name)
        assertEquals("관악구", group.copy(alias = "").name)
    }

    @Test fun onlyNumberedPlaceNamesNeedAutomaticLookup() {
        assertTrue(NeighborhoodAutoName.needsLookup("동네 12"))
        assertFalse(NeighborhoodAutoName.needsLookup("신림동"))
        assertFalse(NeighborhoodAutoName.needsLookup("집 근처"))
        assertTrue(NeighborhoodAutoName.needsDongUpgrade("관악구"))
        assertFalse(NeighborhoodAutoName.needsDongUpgrade("신림동"))
    }
}
