package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.feature.game.domain.*
import org.junit.Assert.*
import org.junit.Test

class GardenSellingTest {
    @Test fun everyProductRefundsHalfOnceAndPersistsRemoval() {
        GardenShopCatalog.items.forEach { spec ->
            val before = MergeGarden(wood = 2000, flowers = 1000)
            val placed = before.craft(spec.id).placeInField(GardenLocation.Warehouse(0), FieldPosition(-600f, -400f))
            val sold = placed.sellFieldDecoration(0)
            assertNull(sold.field.items[0])
            assertEquals(before.wood - spec.woodCost + spec.woodCost / 2, sold.wood)
            assertEquals(before.flowers - spec.flowerCost + spec.flowerCost / 2, sold.flowers)
            assertEquals(placed.coins, sold.coins)
            assertEquals(placed.energy, sold.energy)
            assertEquals(sold, sold.sellFieldDecoration(0))
            assertEquals(sold, GardenSaveCodec.decode(GardenSaveCodec.encode(sold)))
        }
    }

    @Test fun sellingTablePreservesPropsAndRequiresStorageSpace() {
        val center = FieldPosition(-200f, -200f)
        val prop = GardenDecoration("SucculentPot", GardenAppearance(50))
        val field = GardenField().place(0, GardenDecoration("StumpTable"), center).place(1, prop, center)
        assertEquals(0, field.supports[1])
        val before = MergeGarden(field = field)
        val sold = before.sellFieldDecoration(0)
        assertNull(sold.field.items[0])
        assertNull(sold.field.items[1])
        assertEquals(-1, sold.field.supports[1])
        assertEquals(prop, sold.warehouse[0])
        assertEquals(90L, sold.wood)
        assertEquals(0L, sold.flowers)
        val full = before.copy(warehouse = before.warehouse.map { GardenDecoration("HayBasket") })
        assertEquals(full, full.sellFieldDecoration(0))
    }

    @Test fun plantsInvalidSlotsAndOverflowAreHandledSafely() {
        val plant = MergeGarden(field = GardenField().place(0, GardenPlant(3, 0, 0), FieldPosition(-200f, -200f)))
        assertEquals(plant, plant.sellFieldDecoration(0))
        assertEquals(plant, plant.sellFieldDecoration(-1))
        assertEquals(plant, plant.sellFieldDecoration(Int.MAX_VALUE))
        val rich = MergeGarden(wood = Long.MAX_VALUE, flowers = Long.MAX_VALUE,
            field = GardenField().place(0, GardenDecoration("CarrotCushion"), FieldPosition(-200f, -200f)))
        val sold = rich.sellFieldDecoration(0)
        assertNull(sold.field.items[0])
        assertEquals(Long.MAX_VALUE, sold.wood)
        assertEquals(Long.MAX_VALUE, sold.flowers)
    }
}
