package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.feature.game.domain.*
import org.junit.Assert.*
import org.junit.Test

class GardenFootprintTest {
    @Test fun bedsFitSideBySideButCannotRotateOrEnlargeIntoTheirNeighbor() {
        val bed = GardenDecoration("LeafNestBed")
        val first = FieldPosition(-600f, -600f)
        val next = FieldPosition(-510f, -600f)
        assertTrue(first.distanceTo(next) < bed.spec.radius * 2)
        val field = GardenField().place(0, bed, first).place(1, bed, next)
        assertEquals(listOf(bed, bed), field.items.take(2))
        val garden = MergeGarden(coins = 123, wood = 45, field = field)
        assertEquals(garden, garden.transformField(0, GardenAppearance(100, 1)))
        assertEquals(garden, garden.transformField(0, GardenAppearance(150)))
        assertFalse(field.canPlace(bed, FieldPosition(-535f, -600f), 1))
        assertEquals(garden, GardenSaveCodec.decode(GardenSaveCodec.encode(garden)))
        val normal = GardenPlacement.footprint(bed)
        val turned = GardenPlacement.footprint(bed.copy(appearance = GardenAppearance(100, 1)))
        assertEquals(normal.halfWidth, turned.halfDepth, .001f)
        assertEquals(normal.halfDepth, turned.halfWidth, .001f)
    }

    @Test fun roundedCornerClearanceIsSymmetricAndDoesNotBlockEmptyBoxCorners() {
        val box = GardenFootprint.Box(40f, 20f)
        val circle = GardenFootprint.Circle(10f)
        val origin = FieldPosition(0f, 0f)
        for ((position, expected) in listOf(FieldPosition(51f, 31f) to false,
            FieldPosition(48f, 28f) to true, FieldPosition(52f, 20f) to false, origin to true)) {
            assertEquals(expected, box.overlaps(origin, circle, position))
            assertEquals(expected, circle.overlaps(position, box, origin))
        }
    }

    @Test fun compactFootprintsAllowCloseTreesAndRespectGroundEdges() {
        val tree = GardenPlant(6, 0, 0)
        val field = GardenField().place(0, tree, FieldPosition(-600f, -600f))
        assertTrue(field.canPlace(tree, FieldPosition(-370f, -600f)))
        assertFalse(field.canPlace(tree, FieldPosition(-500f, -600f)))
        val shelf = GardenDecoration("TwigShelf")
        val width = GardenPlacement.footprint(shelf).halfWidth
        assertTrue(field.canPlace(shelf, FieldPosition(GardenPlacement.HALF_WIDTH - width, -600f)))
        assertFalse(field.canPlace(shelf, FieldPosition(GardenPlacement.HALF_WIDTH - width + 1, -600f)))
        assertFalse(field.canPlace(shelf, GardenPlacement.rabbit))
        for (spec in GardenShopCatalog.items) {
            // Relaxed placement cannot invalidate layouts accepted by the previous enclosing circles.
            assertTrue(spec.id, GardenPlacement.radius(GardenDecoration(spec.id)) <= spec.radius)
        }
    }
}
