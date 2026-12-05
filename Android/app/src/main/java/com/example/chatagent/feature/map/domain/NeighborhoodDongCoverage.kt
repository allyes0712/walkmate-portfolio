package com.example.chatagent.feature.map.domain

data class CellDongAlias(val cellId: String, val text: String, val type: String)

/** Count a dong once per covered 50 m cell so dense GPS samples do not dominate. */
object NeighborhoodDongCoverage {
    fun aggregate(aliases: List<CellDongAlias>): List<DongCoverage> {
        val counts = mutableMapOf<String, Int>()
        for ((_, rows) in aliases.groupBy { it.cellId }) {
            val explicit = rows.asSequence().filter { it.type == "NEIGHBORHOOD" }
                .mapNotNull { NeighborhoodAutoName.dongFromText(it.text) }.toSet()
            val names = explicit.ifEmpty {
                rows.asSequence().filter { it.type == "FULL_ADDRESS" }
                    .mapNotNull { NeighborhoodAutoName.dongFromText(it.text) }.toSet()
            }
            for (name in names) counts[name] = counts.getOrDefault(name, 0) + 1
        }
        return counts.map { (name, count) -> DongCoverage(name, count) }
            .sortedWith(compareByDescending<DongCoverage> { it.cellCount }.thenBy { it.name })
    }
}
