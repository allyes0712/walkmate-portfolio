package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.application.*
import com.example.chatagent.feature.game.domain.*
import org.junit.Assert.*
import org.junit.Test

class GardenResourceShopTest {
    @Test fun eachPackCreditsExactlyOneResourceWithNoPayment() {
        val original = MergeGarden(coins = 7, energy = 11, wood = 13, flowers = 17)
        GardenResource.entries.forEach { bought ->
            val updated = GardenResourceShop.purchase(original, bought)
            GardenResource.entries.forEach { resource ->
                assertEquals(resource.balance(original) + if (resource == bought) 100 else 0, resource.balance(updated))
            }
            assertEquals(original.warehouse, updated.warehouse)
            assertEquals(original.plots, updated.plots)
        }
        assertEquals(0L, GardenResourceShop.PRICE_WON)
    }

    @Test fun repeatedPurchasesPersistAcrossSessionRestart() {
        var saved = GardenProgress()
        val store = object : GardenProgressStore {
            override fun load() = saved
            override fun save(progress: GardenProgress) { saved = progress }
        }
        val session = GardenSession(store)
        repeat(2) { session.updateGarden { GardenResourceShop.purchase(it, GardenResource.COIN) } }
        assertEquals(200L, GardenSession(store).garden.coins)
    }

    @Test fun balanceOverflowIsRejected() {
        val garden = MergeGarden(coins = Long.MAX_VALUE - 99)
        assertTrue(runCatching { GardenResourceShop.purchase(garden, GardenResource.COIN) }.isFailure)
        assertEquals(Long.MAX_VALUE - 99, garden.coins)
    }
}
