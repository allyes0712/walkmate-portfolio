package com.example.chatagent.feature.game.domain

import kotlin.random.Random

/** Zero is empty, SEED is waiting to sprout, positive levels are mergeable growth stages. */
data class MergeGarden(
    val plots: List<Int> = List(PLOT_COUNT) { index ->
        when (index) {
            14, 15, 26, 27 -> 1
            20, 21 -> 2
            else -> 0
        }
    },
    val coins: Long = 0,
    val merges: Int = 0,
    val harvestedTrees: Int = 0,
    val kinds: List<Int> = List(PLOT_COUNT) { GRASS },
    val colors: List<Int> = List(PLOT_COUNT) { 0 },
    val sproutsAtMillis: List<Long> = List(PLOT_COUNT) { 0 },
    val energy: Long = 0,
    val wood: Long = 0,
    val flowers: Long = 0,
    val field: GardenField = GardenField(),
    val warehouse: List<GardenItem?> = List(WAREHOUSE_INITIAL_SLOTS) { null },
    val appearances: List<GardenAppearance> = List(PLOT_COUNT) { GardenAppearance() },
    val flowerBed: FlowerBed = FlowerBed()
) {
    init {
        require(plots.size == PLOT_COUNT && plots.all { it in SEED..MAX_LEVEL })
        require(kinds.size == PLOT_COUNT && kinds.all { it in GRASS..TULIP })
        require(colors.size == PLOT_COUNT && colors.all { it == 0 || it ushr 24 == 255 })
        require(plots.indices.all { plots[it] != 0 || (kinds[it] == GRASS && colors[it] == 0) })
        require(plots.indices.all { plots[it] <= maxLevel(kinds[it]) })
        require(sproutsAtMillis.size == PLOT_COUNT)
        require(plots.indices.all { if (plots[it] == SEED) sproutsAtMillis[it] > 0 else sproutsAtMillis[it] == 0L })
        require(coins >= 0 && merges >= 0 && harvestedTrees >= 0)
        require(energy >= 0 && wood >= 0 && flowers >= 0)
        require(warehouse.size >= WAREHOUSE_INITIAL_SLOTS)
        require(appearances.size == PLOT_COUNT)
        require(plots.indices.all { plots[it] != 0 || appearances[it] == GardenAppearance() })
    }

    val emptyPlots: List<Int> get() = plots.indices.filter { plots[it] == 0 }

    fun plantAt(index: Int): GardenPlant? = if (index in plots.indices && plots[index] != 0)
        GardenPlant(plots[index], kinds[index], colors[index], sproutsAtMillis[index], appearances[index]) else null

    fun canHarvest(index: Int): Boolean = plantAt(index)?.canHarvest == true

    fun canDecorate(index: Int): Boolean = index in plots.indices && plots[index] >= 3

    fun canCombineOrMove(from: Int, to: Int): Boolean {
        if (from == to || to !in plots.indices) return false
        val source = plantAt(from) ?: return false
        val target = plantAt(to) ?: return true
        return !source.canMergeInto(target) || energy >= GardenEconomy.mergeEnergyCost(source.level)
    }

    fun plant(index: Int, kind: Int = GRASS, color: Int = 0): MergeGarden {
        if (index !in plots.indices || plots[index] != 0) return this
        return copy(plots = plots.toMutableList().apply { this[index] = 1 },
            kinds = kinds.toMutableList().apply { this[index] = kind },
            colors = colors.toMutableList().apply { this[index] = if (kind == GRASS) 0 else color })
    }

    fun plantRandom(index: Int, palette: List<Int>, nowMillis: Long, random: Random = Random.Default): MergeGarden {
        if (coins < GardenEconomy.SPROUT_COST || energy < GardenEconomy.SEED_ENERGY_COST || index !in plots.indices || plots[index] != 0) return this
        require(palette.size == 5)
        require(nowMillis in 0..Long.MAX_VALUE - SEED_GROWTH_MILLIS)
        val kind = kindForRoll(random.nextInt(100))
        return copy(
            plots = plots.toMutableList().apply { this[index] = SEED },
            kinds = kinds.toMutableList().apply { this[index] = kind },
            colors = colors.toMutableList().apply { this[index] = if (kind == GRASS) 0 else palette[random.nextInt(palette.size)] },
            sproutsAtMillis = sproutsAtMillis.toMutableList().apply { this[index] = nowMillis + SEED_GROWTH_MILLIS },
            coins = coins - GardenEconomy.SPROUT_COST,
            energy = energy - GardenEconomy.SEED_ENERGY_COST
        )
    }

    fun growSeeds(nowMillis: Long): MergeGarden {
        val ready = plots.indices.filter { plots[it] == SEED && nowMillis >= sproutsAtMillis[it] }
        return copy(
            plots = plots.toMutableList().apply { ready.forEach { this[it] = 1 } },
            sproutsAtMillis = sproutsAtMillis.toMutableList().apply { ready.forEach { this[it] = 0 } },
            warehouse = warehouse.map { it?.grow(nowMillis) },
            field = field.copy(items = field.items.map { it?.grow(nowMillis) })
        )
    }

    fun combineOrMove(from: Int, to: Int): MergeGarden =
        transfer(GardenLocation.Board(from), GardenLocation.Board(to))

    fun harvest(index: Int): MergeGarden {
        if (!canHarvest(index)) return this
        return clearPlot(index).collect(plantAt(index)!!)
    }

    fun decorate(from: Int, to: Int): MergeGarden {
        if (!canDecorate(from) || to !in field.items.indices || field.items[to] != null) return this
        val plant = plantAt(from) ?: return this
        if (!field.canPlace(plant, field.positions[to])) return this
        return clearPlot(from).copy(field = field.place(to, plant, field.positions[to]))
    }

    fun returnToBoard(index: Int): MergeGarden {
        val to = emptyPlots.firstOrNull() ?: return this
        return transfer(GardenLocation.Field(index), GardenLocation.Board(to))
    }

    fun harvestField(index: Int): MergeGarden {
        val plant = (field.items.getOrNull(index) as? GardenPlant)?.takeIf { it.canHarvest } ?: return this
        return copy(field = field.removeItems(setOf(index))).collect(plant)
    }

    fun harvestWarehouse(index: Int): MergeGarden {
        val plant = (warehouse.getOrNull(index) as? GardenPlant)?.takeIf { it.canHarvest } ?: return this
        return copy(warehouse = warehouse.toMutableList().apply { this[index] = null }).collect(plant)
    }

    fun harvestFlowerBed(index: Int, now: Long): MergeGarden {
        val current = copy(flowerBed = flowerBed.refresh(now))
        val plant = current.flowerBed.slots.getOrNull(index)?.plant?.takeIf { it.canHarvest } ?: return current
        val bed = current.flowerBed.copy(slots = current.flowerBed.slots.toMutableList().apply { this[index] = null })
            .withoutPairTimers(index)
        return current.copy(flowerBed = bed).collect(plant)
    }

    private fun clearPlot(index: Int) = copy(
        plots = plots.toMutableList().apply { this[index] = 0 },
        kinds = kinds.toMutableList().apply { this[index] = GRASS },
        colors = colors.toMutableList().apply { this[index] = 0 },
        sproutsAtMillis = sproutsAtMillis.toMutableList().apply { this[index] = 0 },
        appearances = appearances.toMutableList().apply { this[index] = GardenAppearance() })

    private fun collect(plant: GardenPlant): MergeGarden {
        val reward = plant.harvestReward
        return copy(
            coins = coins + minOf(reward.coins, Long.MAX_VALUE - coins),
            wood = wood + minOf(reward.wood, Long.MAX_VALUE - wood),
            flowers = flowers + minOf(reward.flowers, Long.MAX_VALUE - flowers),
            harvestedTrees = (harvestedTrees.toLong() + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }

    companion object {
        const val SIDE = 6
        const val PLOT_COUNT = SIDE * SIDE
        const val MAX_LEVEL = 6
        const val FLOWER_MAX_LEVEL = 5
        const val SEED = -1
        const val SEED_GROWTH_MILLIS = 10_000L
        const val GRASS = 0
        const val DAISY = 1
        const val TULIP = 2

        fun maxLevel(kind: Int): Int = if (kind == GRASS) MAX_LEVEL else FLOWER_MAX_LEVEL

        fun kindForRoll(roll: Int): Int {
            require(roll in 0..99)
            return when (roll) { in 0..79 -> GRASS; in 80..89 -> DAISY; else -> TULIP }
        }
    }
}
