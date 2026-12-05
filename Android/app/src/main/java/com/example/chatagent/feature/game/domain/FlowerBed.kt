package com.example.chatagent.feature.game.domain

/** Absolute timestamps keep growth and breeding consistent while the app is closed. */
data class FlowerBedPlant(val plant: GardenPlant, val stageStartedAtMillis: Long) {
    init {
        require(plant.kind != MergeGarden.GRASS && plant.level > 0)
        require(stageStartedAtMillis >= 0)
    }
    val mature get() = plant.level == MergeGarden.FLOWER_MAX_LEVEL
    fun grow(now: Long): FlowerBedPlant {
        var level = plant.level
        var startedAt = stageStartedAtMillis
        while (level < MergeGarden.FLOWER_MAX_LEVEL) {
            val duration = FlowerBed.growthDurationMillis(level)
            if (now - startedAt < duration) break
            startedAt += duration
            level++
        }
        return if (level == plant.level) this else copy(plant = plant.copy(level = level),
            stageStartedAtMillis = startedAt)
    }
}

data class FlowerBed(
    val slots: List<FlowerBedPlant?> = List(CAPACITY) { null },
    val breedingDeadlines: Map<Int, Long> = emptyMap()
) {
    init {
        require(slots.size == CAPACITY)
        require(breedingDeadlines.all { (key, deadline) ->
            val left = key / CAPACITY; val right = key % CAPACITY
            left in slots.indices && right in neighbors(left) && left < right && deadline >= 0
        })
    }

    fun refresh(now: Long): FlowerBed {
        require(now >= 0)
        var bed = this
        // Each successful birth consumes a free slot; blocked pairs never bank future births.
        repeat(CAPACITY * CAPACITY) {
            val grown = bed.slots.map { it?.grow(now) }.toMutableList()
            val deadlines = mutableMapOf<Int, Long>()
            for (left in grown.indices) {
                val first = grown[left]?.takeIf { it.mature } ?: continue
                for (right in neighbors(left).filter { it > left }) {
                    val second = grown[right]?.takeIf { it.mature && it.plant.kind == first.plant.kind } ?: continue
                    val key = left * CAPACITY + right
                    deadlines[key] = bed.breedingDeadlines[key]
                        ?: (maxOf(first.stageStartedAtMillis, second.stageStartedAtMillis) + BREEDING_MILLIS)
                }
            }
            bed = FlowerBed(grown, deadlines)
            val due = deadlines.entries.filter { it.value <= now }.minWithOrNull(compareBy({ it.value }, { it.key }))
                ?: return bed
            val left = due.key / CAPACITY; val right = due.key % CAPACITY
            val target = (neighbors(left) + neighbors(right)).distinct().firstOrNull { grown[it] == null }
            if (target != null) {
                val first = grown[left]!!.plant; val second = grown[right]!!.plant
                grown[target] = FlowerBedPlant(GardenPlant(3, first.kind, mixColors(first.color, second.color)), due.value)
            }
            deadlines[due.key] = if (target == null) now + BREEDING_MILLIS else due.value + BREEDING_MILLIS
            bed = FlowerBed(grown, deadlines)
        }
        return bed
    }

    fun withoutPairTimers(index: Int) = copy(breedingDeadlines = breedingDeadlines.filterKeys {
        it / CAPACITY != index && it % CAPACITY != index
    })

    fun startNewMaturePairs(now: Long): FlowerBed {
        val deadlines = breedingDeadlines.toMutableMap()
        slots.forEachIndexed { left, first ->
            if (first?.mature == true) for (right in neighbors(left).filter { it > left }) {
                val second = slots[right]
                if (second?.mature == true && first.plant.kind == second.plant.kind) {
                    deadlines.putIfAbsent(left * CAPACITY + right, now + BREEDING_MILLIS)
                }
            }
        }
        return copy(breedingDeadlines = deadlines)
    }

    companion object {
        const val SIDE = 4
        const val CAPACITY = SIDE * SIDE
        const val GROWTH_MILLIS = 30 * 60 * 1000L
        const val BREEDING_MILLIS = 60 * 60 * 1000L
        fun growthDurationMillis(level: Int): Long {
            require(level in 1 until MergeGarden.FLOWER_MAX_LEVEL)
            return when (level) {
                1 -> 10 * 60 * 1000L
                2 -> 20 * 60 * 1000L
                else -> GROWTH_MILLIS
            }
        }
        fun neighbors(index: Int): List<Int> = buildList {
            if (index >= SIDE) add(index - SIDE)
            if (index % SIDE > 0) add(index - 1)
            if (index % SIDE < SIDE - 1) add(index + 1)
            if (index < CAPACITY - SIDE) add(index + SIDE)
        }
        fun mixColors(first: Int, second: Int): Int {
            if (first == second) return first
            val a = if (first == 0) 0xFFFFD785.toInt() else first
            val b = if (second == 0) 0xFFFFD785.toInt() else second
            var mixed = 0xFF000000.toInt()
            for (shift in listOf(16, 8, 0)) mixed = mixed or ((((a ushr shift and 255) + (b ushr shift and 255)) / 2) shl shift)
            return mixed
        }
    }
}

fun MergeGarden.plantInFlowerBed(warehouseIndex: Int, bedIndex: Int, now: Long): MergeGarden {
    val current = copy(flowerBed = flowerBed.refresh(now))
    val plant = current.warehouse.getOrNull(warehouseIndex) as? GardenPlant ?: return current
    if (plant.kind == MergeGarden.GRASS || bedIndex !in flowerBed.slots.indices) return current
    val displaced = current.flowerBed.slots[bedIndex]?.plant
    val slots = current.flowerBed.slots.toMutableList()
    slots[bedIndex] = FlowerBedPlant(plant.copy(level = maxOf(1, plant.level), sproutsAtMillis = 0), now)
    return current.copy(warehouse = current.warehouse.toMutableList().apply { this[warehouseIndex] = displaced },
        flowerBed = current.flowerBed.copy(slots = slots).withoutPairTimers(bedIndex).startNewMaturePairs(now).refresh(now))
}

/** Move a flower directly from the game board or warehouse into the first open bed slot. */
fun MergeGarden.plantInFirstEmptyFlowerBed(source: GardenLocation, now: Long): MergeGarden {
    if (source !is GardenLocation.Board && source !is GardenLocation.Warehouse) return this
    val plant = itemAt(source) as? GardenPlant ?: return this
    if (plant.kind == MergeGarden.GRASS) return this
    val currentBed = flowerBed.refresh(now)
    val target = currentBed.slots.indexOfFirst { it == null }
    if (target < 0) return this
    val slots = currentBed.slots.toMutableList()
    slots[target] = FlowerBedPlant(plant.copy(level = maxOf(1, plant.level), sproutsAtMillis = 0), now)
    return withItem(source, null).copy(
        flowerBed = currentBed.copy(slots = slots).startNewMaturePairs(now).refresh(now))
}

fun MergeGarden.storeFlowerBedPlant(bedIndex: Int, now: Long, warehouseIndex: Int? = null): MergeGarden {
    val current = copy(flowerBed = flowerBed.refresh(now))
    val flower = current.flowerBed.slots.getOrNull(bedIndex) ?: return current
    val target = warehouseIndex ?: current.warehouse.indexOfFirst { it == null }
    if (target !in current.warehouse.indices) return current
    val displaced = current.warehouse[target]
    if (displaced != null && (displaced !is GardenPlant || displaced.kind == MergeGarden.GRASS)) return current
    val replacement = (displaced as? GardenPlant)?.let {
        FlowerBedPlant(it.copy(level = maxOf(1, it.level), sproutsAtMillis = 0), now)
    }
    return current.copy(warehouse = current.warehouse.toMutableList().apply { this[target] = flower.plant },
        flowerBed = current.flowerBed.copy(slots = current.flowerBed.slots.toMutableList().apply { this[bedIndex] = replacement })
            .withoutPairTimers(bedIndex).startNewMaturePairs(now).refresh(now))
}

fun MergeGarden.moveFlowerBedPlant(source: Int, target: Int, now: Long): MergeGarden {
    val current = copy(flowerBed = flowerBed.refresh(now))
    val flower = current.flowerBed.slots.getOrNull(source) ?: return current
    if (target !in flowerBed.slots.indices || source == target) return current
    return current.copy(flowerBed = current.flowerBed.copy(slots = current.flowerBed.slots.toMutableList().apply {
        this[source] = current.flowerBed.slots[target]; this[target] = flower
    }).withoutPairTimers(source).withoutPairTimers(target).startNewMaturePairs(now).refresh(now))
}
