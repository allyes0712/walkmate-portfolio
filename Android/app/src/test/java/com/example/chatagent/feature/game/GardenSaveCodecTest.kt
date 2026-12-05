package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.feature.game.domain.MergeGarden
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class GardenSaveCodecTest {
    private val palette = listOf(0xFFFF6666.toInt(), 0xFFFFCC00.toInt(), 0xFF4488FF.toInt(),
        0xFF44AA66.toInt(), 0xFF8E8E8E.toInt())
    private fun board(vararg plants: Pair<Int, Int>) = MergeGarden(
        plots = MutableList(MergeGarden.PLOT_COUNT) { 0 }.apply {
            plants.forEach { (index, level) -> this[index] = level }
        }
    )

    @Test fun legacyGardenMovesIntoCenterWithoutLosingProgress() {
        val legacy = List(16) { it % 6 }
        val migrated = GardenSaveCodec.decode("1|${legacy.joinToString(",")}|123|8|2")
        assertEquals(MergeGarden.PLOT_COUNT, migrated.plots.size)
        val expected = legacy.filter { it > 0 }.map { if (it >= 4) it + 1 else it }.sorted()
        assertEquals(expected, (migrated.field.items + migrated.warehouse).filterIsInstance<com.example.chatagent.feature.game.domain.GardenPlant>().map { it.level }.sorted())
        migrated.plots.indices.filter { it / 6 in listOf(0, 5) || it % 6 in listOf(0, 5) }
            .forEach { assertEquals(0, migrated.plots[it]) }
        assertEquals(123L, migrated.coins)
        assertEquals(8, migrated.merges)
        assertEquals(2, migrated.harvestedTrees)
        assertEquals(migrated, GardenSaveCodec.decode(GardenSaveCodec.encode(migrated)))
    }

    @Test fun versionThreeAddsForegroundPlotsWithoutChangingPlantsColorsOrCoins() {
        val before = board().plant(35, MergeGarden.TULIP, palette[2]).copy(coins = 260, merges = 7)
        val saved = "3|${before.plots.take(36).joinToString(",")}|260|7|0|" +
            "${before.kinds.take(36).joinToString(",")}|${before.colors.take(36).joinToString(",")}"
        val restored = GardenSaveCodec.decode(saved)
        assertEquals(3, restored.field.plots[35])
        assertEquals(0, restored.plots[35])
        assertEquals(36, restored.plots.size)
        assertEquals(40, restored.field.items.size)
        val moved = restored.copy(field = restored.field.move(35, 38))
        assertEquals(MergeGarden.TULIP, moved.field.kinds[38])
        assertEquals(palette[2], moved.field.colors[38])
        assertEquals(260L, moved.coins)
        assertEquals(moved, GardenSaveCodec.decode(GardenSaveCodec.encode(moved)))
    }

    @Test fun savedRandomGrassColorsBecomeNaturalWithoutChangingFlowersOrProgress() {
        val old = board(0 to 1, 1 to 3, 2 to 5).copy(
            kinds = List(MergeGarden.PLOT_COUNT) { if (it == 1) MergeGarden.DAISY else MergeGarden.GRASS },
            colors = List(MergeGarden.PLOT_COUNT) { if (it < 3) palette[it] else 0 }, coins = 12, merges = 3)
        val restored = GardenSaveCodec.decode(GardenSaveCodec.encode(old))
        assertEquals(old.copy(colors = List(MergeGarden.PLOT_COUNT) { if (it == 1) palette[1] else 0 }), restored)
        assertEquals(0, board().plant(0, MergeGarden.GRASS, palette[0]).colors[0])
    }

    @Test fun versionTwoMigratesToNaturalGrassAndBadMetadataFallsBack() {
        val before = board(0 to 5, 35 to 2).copy(coins = 64, merges = 4, harvestedTrees = 1)
        val migrated = GardenSaveCodec.decode("2|${before.plots.take(36).joinToString(",")}|64|4|1")
        assertEquals(6, migrated.field.plots[0])
        assertEquals(2, migrated.field.plots[35])
        assertEquals(64L, migrated.coins)
        val valid = GardenSaveCodec.encode(board().plant(35, MergeGarden.TULIP, palette[4])).split('|')
        listOf(5 to List(MergeGarden.PLOT_COUNT) { 3 }, 6 to List(MergeGarden.PLOT_COUNT) { 123 }, 5 to listOf(0)).forEach { (part, bad) ->
            val corrupted = valid.toMutableList().apply { this[part] = bad.joinToString(",") }
            assertEquals(MergeGarden(), GardenSaveCodec.decode(corrupted.joinToString("|")))
        }
    }

    @Test fun savedProgressRoundTripsAndCorruptionFallsBackToFreshGarden() {
        val saved = board(0 to 5, 1 to 2).harvest(0).plant(3)
        assertEquals(saved, GardenSaveCodec.decode(GardenSaveCodec.encode(saved)))
        listOf(null, "", "3|${saved.plots.joinToString(",")}|50|0|1", "1|1,2|0|0|0", "2|${List(16) { 1 }.joinToString(",")}|0|0|0",
            "1|${List(16) { 6 }.joinToString(",")}|0|0|0",
            "2|${List(MergeGarden.PLOT_COUNT) { 6 }.joinToString(",")}|0|0|0",
            "2|${saved.plots.joinToString(",")}|-1|0|0").forEach {
            assertEquals(MergeGarden(), GardenSaveCodec.decode(it))
        }
    }
}
