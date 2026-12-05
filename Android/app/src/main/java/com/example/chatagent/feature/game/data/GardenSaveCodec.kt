package com.example.chatagent.feature.game.data

import com.example.chatagent.feature.game.domain.isValidPlacement
import com.example.chatagent.feature.game.domain.FieldPosition
import com.example.chatagent.feature.game.domain.migrateAuthoredModels
import com.example.chatagent.platform.rendering3d.scene.GardenSignpostLayout
import com.example.chatagent.feature.game.domain.FlowerBed
import com.example.chatagent.feature.game.domain.GardenField
import com.example.chatagent.feature.game.domain.GardenDecoration
import com.example.chatagent.feature.game.domain.GardenItem
import com.example.chatagent.feature.game.domain.GardenAppearance
import com.example.chatagent.feature.game.domain.GardenPlant
import com.example.chatagent.feature.game.domain.MergeGarden
import com.example.chatagent.feature.game.domain.MergeGarden.Companion.GRASS
import com.example.chatagent.feature.game.domain.MergeGarden.Companion.PLOT_COUNT
import com.example.chatagent.feature.game.domain.MergeGarden.Companion.SIDE

/** Versioned save format and migrations; independent of game rules and Android storage. */
object GardenSaveCodec {
    private const val LEGACY_BOARD_COUNT = 40
    fun encode(garden: MergeGarden): String = with(garden) {
        "25|${plots.joinToString(",")}|$coins|$merges|$harvestedTrees|" +
            "${kinds.joinToString(",")}|${colors.joinToString(",")}|${sproutsAtMillis.joinToString(",")}|$energy|$wood|$flowers|" +
            "${field.plots.joinToString(",")}|${field.kinds.joinToString(",")}|${field.colors.joinToString(",")}|" +
            "${field.positions.joinToString(",") { it.x.toString() }}|${field.positions.joinToString(",") { it.z.toString() }}|" +
            "${field.items.joinToString(",") { ((it as? GardenPlant)?.sproutsAtMillis ?: 0).toString() }}|" +
            warehouse.joinToString(";", transform = ::encodeItem) + "|" +
            field.items.joinToString(",") { (it as? GardenDecoration)?.catalogId ?: "_" } + "|" +
            appearances.joinToString(",", transform = ::encodeAppearance) + "|" +
            field.items.joinToString(",") { encodeAppearance(it?.appearance ?: GardenAppearance()) } +
            "|${field.signpostPosition.x}|${field.signpostPosition.z}|${field.signpostScalePercent}|${field.supports.joinToString(",")}|${FlowerBedSaveCodec.encode(flowerBed)}"
    }

    private fun encodeAppearance(value: GardenAppearance) = "${value.scalePercent}:${value.quarterTurns}"
    private fun decodeAppearance(value: String): GardenAppearance {
        val parts = value.split(':')
        require(parts.size == 2)
        return GardenAppearance(parts[0].toInt(), parts[1].toInt())
    }

    private fun encodeItem(item: GardenItem?): String = when (item) {
        null -> "_"
        is GardenPlant -> "${item.level}:${item.kind}:${item.color}:${item.sproutsAtMillis}:${encodeAppearance(item.appearance)}"
        is GardenDecoration -> "dec:${item.catalogId}:${encodeAppearance(item.appearance)}"
    }

    private fun decodeItem(encoded: String, version: Int): GardenItem? {
        if (encoded == "_") return null
        val parts = encoded.split(':')
        if (version >= 8 && parts[0] == "dec") {
            require(parts.size == if (version >= 10) 4 else 2)
            if (parts[1] == GardenSignpostLayout.ID) return null
            return GardenDecoration(parts[1], if (version >= 10) decodeAppearance(parts.takeLast(2).joinToString(":")) else GardenAppearance())
        }
        require(parts.size == if (version >= 10) 6 else 4)
        return GardenPlant(parts[0].toInt(), parts[1].toInt(), parts[2].toInt(), parts[3].toLong(),
            if (version >= 10) decodeAppearance(parts.takeLast(2).joinToString(":")) else GardenAppearance())
    }

    fun decode(saved: String?): MergeGarden = runCatching {
        val parts = requireNotNull(saved).split('|')
        require(parts.size == when (parts[0]) { "17", "18", "19", "20", "21", "22", "23" -> 25; "24", "25" -> 26; "15", "16" -> 24; "14" -> 23; "10", "11", "12", "13" -> 21; "8", "9" -> 19; "7" -> 18; "6" -> 14; "5" -> 8; "3", "4" -> 7; else -> 5 })
        val savedPlots = parts[1].split(',').map(String::toInt)
        val plots = when (parts[0]) {
            "1" -> {
                require(savedPlots.size == 16)
                // Keep the old four-by-four arrangement in the center of the larger garden.
                MutableList(LEGACY_BOARD_COUNT) { 0 }.apply {
                    savedPlots.forEachIndexed { index, level ->
                        this[(index / 4 + 1) * SIDE + index % 4 + 1] = level
                    }
                }
            }
            "2", "3" -> {
                require(savedPlots.size == SIDE * SIDE)
                savedPlots + List(4) { 0 }
            }
            "4", "5", "6", "7", "8", "9", "10" -> savedPlots.also { require(it.size == LEGACY_BOARD_COUNT) }
            "11", "12", "13", "14", "15", "16", "17", "18", "19", "20", "21", "22", "23", "24", "25" -> savedPlots.also { require(it.size == PLOT_COUNT) }
            else -> error("Unsupported garden version")
        }
        fun metadata(part: Int): List<Int> {
            if (parts[0] !in listOf("3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14", "15", "16", "17", "18", "19", "20", "21", "22", "23", "24", "25")) return List(plots.size) { 0 }
            val values = parts[part].split(',').map(String::toInt)
            if (parts[0] == "3") {
                require(values.size == SIDE * SIDE)
                return values + List(4) { 0 }
            }
            return values
        }
        val kinds = metadata(5)
        require(kinds.size == plots.size)
        val colors = metadata(6).mapIndexed { index, color -> if (kinds[index] == GRASS) 0 else color }
        require(colors.size == plots.size)
        val version = parts[0].toInt()
        val migratedPlots = plots.mapIndexed { index, level ->
            if (version >= 6) level else {
                require(level in (if (version == 5) -1 else 0)..5)
                val previous = if (version < 5 && kinds[index] != GRASS && level > 0) {
                    if (level <= 2) 3 else 4
                } else level
                if (kinds[index] == GRASS) when (previous) { 4 -> 5; 5 -> 6; else -> previous }
                else when (previous) { 4 -> 5; else -> previous }
            }
        }
        val deadlines = if (version >= 5) parts[7].split(',').map(String::toLong) else List(plots.size) { 0L }
        val boardAppearances = if (version >= 10) parts[19].split(',').map(::decodeAppearance) else List(plots.size) { GardenAppearance() }
        require(deadlines.size == plots.size && boardAppearances.size == plots.size)
        // Validate the removed row too, then preserve its items rather than silently truncating them.
        val boardItems = migratedPlots.indices.map { i ->
            if (migratedPlots[i] == 0) {
                require(kinds[i] == 0 && colors[i] == 0 && deadlines[i] == 0L && boardAppearances[i] == GardenAppearance())
                null
            } else GardenPlant(migratedPlots[i], kinds[i], colors[i], deadlines[i], boardAppearances[i])
        }
        val restored = MergeGarden(migratedPlots.take(PLOT_COUNT), parts[2].toLong(), parts[3].toInt(), parts[4].toInt(),
            kinds.take(PLOT_COUNT), colors.take(PLOT_COUNT), deadlines.take(PLOT_COUNT),
            energy = if (version >= 6) parts[8].toLong() else 0,
            wood = if (version >= 6) parts[9].toLong() else 0,
            flowers = if (version >= 6) parts[10].toLong() else 0,
            appearances = boardAppearances.take(PLOT_COUNT))
        val result = if (version >= 6) {
            val fieldLevels = parts[11].split(',').map(String::toInt)
            val fieldKinds = parts[12].split(',').map(String::toInt)
            val fieldColors = parts[13].split(',').map(String::toInt)
            require(listOf(fieldLevels, fieldKinds, fieldColors).all { it.size == GardenField.CAPACITY })
            val positions = if (version >= 7) {
                val x = parts[14].split(',').map(String::toFloat)
                val z = parts[15].split(',').map(String::toFloat)
                require(x.size == GardenField.CAPACITY && z.size == GardenField.CAPACITY)
                x.indices.map { FieldPosition(x[it], z[it]) }
            } else GardenField().positions
            val fieldDeadlines = if (version >= 7) parts[16].split(',').map(String::toLong) else List(GardenField.CAPACITY) { 0L }
            require(fieldDeadlines.size == GardenField.CAPACITY)
            val warehouse = if (version >= 7) parts[17].split(';').map { decodeItem(it, version) } else restored.warehouse
            val decorations = if (version >= 8) parts[18].split(',') else List(GardenField.CAPACITY) { "_" }
            require(decorations.size == GardenField.CAPACITY)
            val appearances = if (version >= 10) parts[20].split(',').map(::decodeAppearance) else List(GardenField.CAPACITY) { GardenAppearance() }
            require(appearances.size == GardenField.CAPACITY)
            restored.copy(warehouse = warehouse, field = GardenField(fieldLevels.indices.map { i ->
                if (fieldLevels[i] == 0) {
                    require(fieldKinds[i] == 0 && fieldColors[i] == 0 && fieldDeadlines[i] == 0L)
                    if (decorations[i] == GardenSignpostLayout.ID) null
                    else if (decorations[i] == "_") {
                        require(appearances[i] == GardenAppearance())
                        null
                    } else GardenDecoration(decorations[i], appearances[i])
                } else {
                    require(decorations[i] == "_")
                    GardenPlant(fieldLevels[i], fieldKinds[i], fieldColors[i], fieldDeadlines[i], appearances[i])
                }
            }, positions, if (version >= 14) FieldPosition(parts[21].toFloat(), parts[22].toFloat())
                else com.example.chatagent.feature.game.domain.GardenPlacement.signpost,
                signpostScalePercent = if (version >= 15) parts[23].toInt()
                else if (version == 14) 100 else GardenSignpostLayout.DEFAULT_SCALE_PERCENT,
                supports = if (version >= 17) parts[24].split(',').map(String::toInt) else List(GardenField.CAPACITY) { -1 }))
        } else {
            // Keep legacy decorations in their Home positions, without duplicating inventory.
            restored.copy(
                field = GardenField(List(GardenField.CAPACITY) { boardItems.getOrNull(it)?.takeIf { it.level > 0 } }),
                plots = restored.plots.map { if (it > 0) 0 else it },
                kinds = restored.kinds.mapIndexed { i, kind -> if (restored.plots[i] > 0) 0 else kind },
                colors = restored.colors.mapIndexed { i, color -> if (restored.plots[i] > 0) 0 else color })
        }
        val slots = result.warehouse.toMutableList()
        boardItems.drop(PLOT_COUNT).filterNotNull().filter { version >= 6 || it.level == MergeGarden.SEED }.forEach { item ->
            var slot = slots.indexOfFirst { it == null }
            if (slot < 0) { slot = slots.size; repeat(SIDE) { slots.add(null) } }
            slots[slot] = item
        }
        val resized = result.copy(warehouse = slots, flowerBed = if (version >= 24) FlowerBedSaveCodec.decode(parts[25]) else FlowerBed())
        // Reject corrupt support links before adapting legitimate older geometry.
        resized.field.supports.forEachIndexed { index, parent ->
            if (parent >= 0) {
                require(parent != index && resized.field.supports[parent] == -1)
                require(com.example.chatagent.feature.game.domain.GardenTabletop.isTable(resized.field.items[parent]))
                require(com.example.chatagent.feature.game.domain.GardenTabletop.accepts(resized.field.items[index]))
            }
        }
        val adapted = if (version < 18) resized.migrateAuthoredModels() else resized
        // Update the previous default once; keep positions and sizes the user customized.
        val previousDefault = (adapted.field.signpostPosition == FieldPosition(50.566757f, 519.8151f) &&
            adapted.field.signpostScalePercent == 50) ||
            (adapted.field.signpostPosition == FieldPosition(50.566757f, 459.8151f) &&
                adapted.field.signpostScalePercent == 60) ||
            (adapted.field.signpostPosition == FieldPosition(50.566757f, -420f) &&
                adapted.field.signpostScalePercent == 60) ||
            (adapted.field.signpostPosition == FieldPosition(300f, 0f) &&
                adapted.field.signpostScalePercent == 60) ||
            (adapted.field.signpostPosition == FieldPosition(160f, 0f) &&
                adapted.field.signpostScalePercent == 60)
        val adjusted = if (version < 23 && previousDefault) {
            val field = adapted.field.copy(signpostPosition = com.example.chatagent.feature.game.domain.GardenPlacement.signpost,
                signpostScalePercent = GardenSignpostLayout.DEFAULT_SCALE_PERCENT)
            if (field.canPlaceSignpost(field.signpostPosition)) adapted.copy(field = field) else adapted
        } else adapted
        (if (version < 25) adjusted.migrateWhiteFlowers() else adjusted).also {
            require(it.field.isValidSignpostPosition(it.field.signpostPosition))
            require(it.field.items.indices.all(it.field::isValidPlacement))
        }

    }.getOrElse { MergeGarden() }
}
