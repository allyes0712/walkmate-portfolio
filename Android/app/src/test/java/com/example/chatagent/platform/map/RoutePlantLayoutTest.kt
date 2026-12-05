package com.example.chatagent.platform.map

import com.example.chatagent.platform.map.route.RoutePlantLayout
import com.example.chatagent.platform.map.territory.MapLibreHistoryPoint
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutePlantLayoutTest {
    @Test
    fun pointMarkersArePreservedOneToOneAtTheirExactCoordinates() {
        val first = marker("first", LatLng(37.0, 127.0))
        val second = marker("second", LatLng(37.002, 127.002), hasPhotoColor = true)

        val plants = RoutePlantLayout.build(listOf(first, second))

        assertEquals(2, plants.size)
        assertEquals(first.position, plants[0].position)
        assertEquals(second.position, plants[1].position)
        assertEquals(listOf("first", "second"), plants.map { it.id })
    }

    @Test
    fun markerWithoutAccentColorKeepsItsRouteGroupCount() {
        val plant = RoutePlantLayout.build(
            listOf(marker("record", LatLng(37.0, 127.0)))
        ).single()

        assertEquals(1, plant.count)
        assertTrue(!plant.hasPhotoColor)
        assertEquals(setOf("record"), plant.selectionIds)
    }

    @Test
    fun markerWithAccentColorKeepsFlowerRenderingFlag() {
        val flower = marker("colored", LatLng(37.0, 127.0), hasPhotoColor = true)

        val result = RoutePlantLayout.build(listOf(flower)).single()

        assertEquals(flower, result)
        assertTrue(result.hasPhotoColor)
    }

    @Test
    fun nearbyObjectsAreMovedToStableNonOverlappingCoordinates() {
        val origin = LatLng(37.0, 127.0)
        val points = listOf(
            marker("first", origin),
            marker("second", origin),
            marker("third", origin)
        )

        val firstLayout = RoutePlantLayout.build(points)
        val secondLayout = RoutePlantLayout.build(points)

        assertEquals(firstLayout, secondLayout)
        assertEquals(origin, firstLayout.first().position)
        assertNotEquals(origin, firstLayout[1].position)
        for (left in firstLayout.indices) {
            for (right in left + 1 until firstLayout.size) {
                assertTrue(
                    RoutePlantLayout.distanceMeters(
                        firstLayout[left].position,
                        firstLayout[right].position
                    ) >= RoutePlantLayout.DEFAULT_MIN_SPACING_METERS
                )
            }
        }
        assertTrue(firstLayout.drop(1).all {
            RoutePlantLayout.distanceMeters(origin, it.position) <=
                RoutePlantLayout.DEFAULT_PLACEMENT_RADIUS_METERS + 0.01
        })
    }

    @Test
    fun flowerKeepsOriginalCoordinateAndDenseObjectsExpandSearchRadius() {
        val origin = LatLng(37.0, 127.0)
        val points = listOf(
            marker("grass", origin),
            marker("flower", origin, hasPhotoColor = true),
            marker("third", origin),
            marker("fourth", origin),
            marker("fifth", origin),
            marker("sixth", origin)
        )

        val result = RoutePlantLayout.build(points)

        assertEquals(points.map { it.id }, result.map { it.id })
        assertEquals(origin, result[1].position)
        assertNotEquals(origin, result[0].position)
        for (left in result.indices) {
            for (right in left + 1 until result.size) {
                assertTrue(
                    RoutePlantLayout.distanceMeters(
                        result[left].position,
                        result[right].position
                    ) >= RoutePlantLayout.DEFAULT_MIN_SPACING_METERS
                )
            }
        }
        assertTrue(result.all {
            RoutePlantLayout.distanceMeters(origin, it.position) <=
                RoutePlantLayout.MAX_PLACEMENT_RADIUS_METERS + 0.01
        })
    }

    @Test
    fun fourteenRecordsAtOneLocationRemainSeparated() {
        val origin = LatLng(37.4768, 126.9623)
        val points = (0 until 14).map { index ->
            marker("record-$index", origin, hasPhotoColor = index < 5)
        }

        val result = RoutePlantLayout.build(points)

        assertEquals(14, result.map { it.position }.distinct().size)
        for (left in result.indices) {
            for (right in left + 1 until result.size) {
                assertTrue(
                    "${result[left].id} and ${result[right].id} are too close",
                    RoutePlantLayout.distanceMeters(
                        result[left].position,
                        result[right].position
                    ) >= RoutePlantLayout.DEFAULT_MIN_SPACING_METERS
                )
            }
        }
    }

    @Test
    fun selectedWalkReturnsToItsRouteWithoutMovingOtherPlants() {
        val start = LatLng(37.0, 127.0)
        val end = LatLng(37.004, 127.0)
        val plants = RoutePlantLayout.build(listOf(
            marker("flower", start, hasPhotoColor = true),
            marker("walk", start),
            marker("other", start)
        ))

        val focused = RoutePlantLayout.placeSelectedOnRoute(plants, "walk", listOf(start, end))

        assertEquals(plants[0], focused[0])
        assertEquals(plants[2], focused[2])
        assertEquals(3, focused.size)
        assertEquals("walk", focused[1].id)
        assertEquals(127.0, focused[1].position.longitude, 0.0000001)
        assertTrue(focused[1].position.latitude in start.latitude..end.latitude)
        assertTrue(RoutePlantLayout.distanceMeters(focused[1].position, start) >= 150.0)
    }

    @Test
    fun selectedRoutePlacementIgnoresMissingRecordOrInvalidRoute() {
        val plants = listOf(marker("walk", LatLng(37.0, 127.0)))

        assertEquals(plants, RoutePlantLayout.placeSelectedOnRoute(plants, "other", listOf(
            LatLng(37.0, 127.0), LatLng(37.004, 127.0)
        )))
        assertEquals(plants, RoutePlantLayout.placeSelectedOnRoute(plants, "walk", emptyList()))
    }

    @Test
    fun selectedWalkUsesOnlyWaypointsAllowedByVisibleMapArea() {
        val start = LatLng(37.0, 127.0)
        val end = LatLng(37.004, 127.0)
        val plants = listOf(marker("walk", start), marker("flower", start, hasPhotoColor = true))

        val focused = RoutePlantLayout.placeSelectedOnRoute(
            plants = plants,
            selectedRecordId = "walk",
            routePoints = listOf(start, end),
            candidateAllowed = { it.latitude >= 37.003 }
        )

        assertEquals(end, focused[0].position)
        assertEquals(plants[1], focused[1])
    }

    @Test
    fun selectedWalkPrefersScreenClearanceWhenItsMidpointLooksOccupied() {
        val start = LatLng(37.0, 127.0)
        val middle = LatLng(37.002, 127.0)
        val end = LatLng(37.004, 127.0)
        val plants = listOf(marker("walk", start), marker("flower", start, hasPhotoColor = true))

        val focused = RoutePlantLayout.placeSelectedOnRoute(
            plants = plants,
            selectedRecordId = "walk",
            routePoints = listOf(start, middle, end),
            candidateClearance = { candidate -> if (candidate == end) 200.0 else 20.0 },
            minCandidateClearance = 100.0
        )

        assertEquals(end, focused[0].position)
    }

    private fun marker(
        id: String,
        position: LatLng,
        hasPhotoColor: Boolean = false
    ) = MapLibreHistoryPoint(
        id = id,
        position = position,
        color = 0xFF55AA55.toInt(),
        count = 1,
        hasPhotoColor = hasPhotoColor,
        selectionId = id
    )
}
