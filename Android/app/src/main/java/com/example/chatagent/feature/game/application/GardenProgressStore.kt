package com.example.chatagent.feature.game.application

import com.example.chatagent.feature.game.domain.GardenProgress

interface GardenProgressStore {
    fun load(): GardenProgress
    /** Persist the balance, plants and receipts together. */
    fun save(progress: GardenProgress)
}
