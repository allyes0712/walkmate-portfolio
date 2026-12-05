package com.example.chatagent.feature.game.data

import com.example.chatagent.feature.game.domain.*

internal object FlowerBedSaveCodec {
    fun encode(bed: FlowerBed): String = bed.slots.joinToString(";") { slot ->
        slot?.let { "${it.plant.level}:${it.plant.kind}:${it.plant.color}:${it.plant.appearance.scalePercent}:${it.plant.appearance.quarterTurns}:${it.stageStartedAtMillis}" } ?: "_"
    } + "~" + bed.breedingDeadlines.toSortedMap().entries.joinToString(";") { "${it.key}:${it.value}" }

    fun decode(encoded: String): FlowerBed {
        val parts = encoded.split('~')
        require(parts.size == 2)
        val slots = parts[0].split(';').map { value ->
            if (value == "_") null else {
                val fields = value.split(':'); require(fields.size == 6)
                FlowerBedPlant(GardenPlant(fields[0].toInt(), fields[1].toInt(), fields[2].toInt(),
                    appearance = GardenAppearance(fields[3].toInt(), fields[4].toInt())), fields[5].toLong())
            }
        }
        val timers = if (parts[1].isEmpty()) emptyMap() else parts[1].split(';').associate {
            val fields = it.split(':'); require(fields.size == 2)
            fields[0].toInt() to fields[1].toLong()
        }
        return FlowerBed(slots, timers)
    }
}
