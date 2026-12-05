package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.domain.*
import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.capability.garden.scene.GardenProjection
import org.junit.Assert.*
import org.junit.Test

class GardenTabletopTest {
    private val center = FieldPosition(-200f, -200f)
    private val table = GardenDecoration("StumpTable")
    private val prop = GardenDecoration("SucculentPot", GardenAppearance(50))
    private fun field() = GardenField().place(0, table, center)
    private fun garden(field: GardenField) = MergeGarden(field = field, coins = 123)

    @Test fun mushroomTeaTableSupportsPropsAtItsAuthoredHeightAndSurvivesSave() {
        val teaTable = GardenDecoration("MushroomTeaTable")
        val placed = GardenField().place(0, teaTable, center).place(1, prop, center)
        assertEquals(prop, placed.items[1])
        assertEquals(0, placed.supports[1])
        assertEquals(27.941557f, placed.supportHeights[1], .001f)
        assertFalse(placed.canPlace(GardenDecoration("HayBasket"), center))
        assertEquals(garden(placed), GardenSaveCodec.decode(GardenSaveCodec.encode(garden(placed))))
        val moved = garden(placed).placeInField(GardenLocation.Field(0), FieldPosition(300f, -200f))
        assertEquals(FieldPosition(300f, -200f), moved.field.positions[1])
        assertEquals(0, moved.field.supports[1])
    }

    @Test fun blenderSizeMigrationKeepsOversizedLegacyPropsAndUserTransforms() {
        val legacyProp = GardenDecoration("HayBasket", GardenAppearance(130, 1))
        val legacy = garden(field().copy(
            items = field().items.toMutableList().apply { this[1] = legacyProp },
            positions = field().positions.toMutableList().apply { this[1] = center },
            supports = field().supports.toMutableList().apply { this[1] = 0 }))
        val saved = GardenSaveCodec.encode(legacy).split('|').take(25).toMutableList().apply { this[0] = "17" }
        val migrated = GardenSaveCodec.decode(saved.joinToString("|"))
        assertEquals(legacyProp, migrated.field.items[1])
        assertEquals(table, migrated.field.items[0])
        assertEquals(legacy.coins, migrated.coins)
        assertEquals(legacy.warehouse, migrated.warehouse)
        assertEquals(-1, migrated.field.supports[1])
        assertTrue(migrated.field.isValidPlacement(1))
        assertEquals(migrated, GardenSaveCodec.decode(GardenSaveCodec.encode(migrated)))
    }

    @Test fun eligiblePropsAttachAndMustFitWithoutOverlappingOtherProps() {
        val first = field().place(1, prop, FieldPosition(-186f, -200f))
        assertEquals(0, first.supports[1])
        assertTrue(first.supportHeights[1] > 0f)
        assertFalse(first.canPlace(prop, first.positions[1]))
        assertFalse(first.canPlace(prop, FieldPosition(-174f, -200f)))
        assertFalse(first.canPlace(GardenPlant(3, 0, 0), center))
        val second = first.place(2, prop, FieldPosition(-214f, -200f))
        assertEquals(prop, second.items[2])
        assertEquals(0, second.supports[2])
        assertEquals(garden(second), GardenSaveCodec.decode(GardenSaveCodec.encode(garden(second))))
    }

    @Test fun movingAndRotatingTableMovesPropsAndShrinkingCannotPushThemOff() {
        val original = garden(field().place(1, prop, FieldPosition(-180f, -200f)))
        val moved = original.placeInField(GardenLocation.Field(0), FieldPosition(300f, -200f))
        assertEquals(FieldPosition(320f, -200f), moved.field.positions[1])
        val rotated = moved.transformField(0, GardenAppearance(100, 1))
        assertEquals(FieldPosition(300f, -180f), rotated.field.positions[1])
        assertEquals(1, rotated.field.items[1]!!.appearance.quarterTurns)
        val bigProp = GardenDecoration("HayBasket", GardenAppearance(60))
        val full = garden(field().place(1, bigProp, center))
        assertEquals(bigProp, full.field.items[1])
        assertEquals(full, full.transformField(0, GardenAppearance(50)))
        val detached = moved.placeInField(GardenLocation.Field(1), FieldPosition(500f, -200f))
        assertEquals(-1, detached.field.supports[1])
        assertEquals(0f, detached.field.supportHeights[1])
    }

    @Test fun tableStorageIsAtomicAndStoringPropAloneKeepsTable() {
        val original = garden(field().place(1, prop, center))
        val stored = original.transfer(GardenLocation.Field(0), GardenLocation.Warehouse(4))
        assertNull(stored.field.items[0]); assertNull(stored.field.items[1])
        assertEquals(table, stored.warehouse[4]); assertEquals(prop, stored.warehouse[0])
        assertTrue(stored.field.supports.all { it == -1 })
        val full = original.copy(warehouse = List(12) { if (it == 4) null else prop })
        assertEquals(full, full.transfer(GardenLocation.Field(0), GardenLocation.Warehouse(4)))
        val justProp = original.transfer(GardenLocation.Field(1), GardenLocation.Warehouse(0))
        assertEquals(table, justProp.field.items[0]); assertNull(justProp.field.items[1])
        assertEquals(-1, justProp.field.supports[1])
    }

    @Test fun previousSaveVersionRetainsItemsAndInvalidSupportsAreRejected() {
        val ground = garden(field())
        val old = GardenSaveCodec.encode(ground).split('|').take(24).toMutableList().apply { this[0] = "16" }.joinToString("|")
        assertEquals(ground, GardenSaveCodec.decode(old))
        val attached = garden(field().place(1, prop, center))
        for (parent in listOf(1, 2, 40, -2)) {
            val broken = GardenSaveCodec.encode(attached).split('|').toMutableList()
            broken[24] = attached.field.supports.toMutableList().apply { this[1] = parent }.joinToString(",")
            assertEquals(MergeGarden(), GardenSaveCodec.decode(broken.joinToString("|")))
        }
    }

    @Test fun elevatedSurfaceProjectionRoundTripsAcrossCameraAngles() {
        val projection = GardenProjection().apply { resize(1080, 1920) }
        for (pitch in listOf(5.0, 30.0, 55.0, 80.0)) {
            projection.setView(25.0, pitch, .85)
            val y = projection.groundHeight(center.x, center.z) + GardenTabletop.height(table)
            val screen = projection.project(center.x, y, center.z)
            val point = requireNotNull(projection.pointAtHeight(screen[0], screen[1], y))
            assertEquals(center.x, point[0], .01f); assertEquals(center.z, point[1], .01f)
        }
    }
}
