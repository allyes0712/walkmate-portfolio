package com.example.chatagent.feature.game.data

import android.content.Context
import com.example.chatagent.feature.game.application.GardenProgressStore
import com.example.chatagent.feature.game.domain.GardenProgress

class SharedPreferencesGardenProgressStore(context: Context) : GardenProgressStore {
    // Keep the original keys so upgrades preserve plants, coins and manual recovery metadata.
    private val preferences = context.applicationContext.getSharedPreferences("merge_garden_test", 0)

    override fun load(): GardenProgress {
        val garden = GardenSaveCodec.decode(preferences.getString("garden", null))
        return GardenProgress(
            garden = garden.copy(
                coins = preferences.getLong("coin_balance", garden.coins).coerceAtLeast(0),
                energy = preferences.getLong("energy_balance", garden.energy).coerceAtLeast(0),
                wood = preferences.getLong("wood_balance", garden.wood).coerceAtLeast(0),
                flowers = preferences.getLong("flower_balance", garden.flowers).coerceAtLeast(0)),
            rewardedWalkIds = preferences.getStringSet("rewarded_walk_ids", emptySet()).orEmpty().toSet(),
            energyRewardedWalkIds = preferences.getStringSet("energy_rewarded_walk_ids", emptySet()).orEmpty().toSet(),
            walkGoldInitialized = preferences.getBoolean("walk_gold_initialized_v2", false),
            historyGoldTotal = preferences.getLong("history_gold_total_v2", 0).coerceAtLeast(0),
            historyEnergyTotal = preferences.getLong("history_energy_total", 0).coerceAtLeast(0)
        )
    }

    override fun save(progress: GardenProgress) {
        preferences.edit()
            .putBoolean("walk_gold_initialized_v2", progress.walkGoldInitialized)
            .putLong("history_gold_total_v2", progress.historyGoldTotal)
            .putLong("history_energy_total", progress.historyEnergyTotal)
            .putString("garden", GardenSaveCodec.encode(progress.garden))
            .putLong("coin_balance", progress.garden.coins)
            .putLong("energy_balance", progress.garden.energy)
            .putLong("wood_balance", progress.garden.wood)
            .putLong("flower_balance", progress.garden.flowers)
            .putStringSet("energy_rewarded_walk_ids", progress.energyRewardedWalkIds)
            .putStringSet("rewarded_walk_ids", progress.rewardedWalkIds)
            .apply()
    }
}
