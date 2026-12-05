package com.example.chatagent.feature.map.domain

import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.LatLng
import java.util.UUID
import kotlin.math.*

data class DongCoverage(val name: String, val cellCount: Int)

fun formatNeighborhoodRadius(meters: Double): String =
    if (meters < 1_000.0) "${meters.roundToInt()}m"
    else String.format(java.util.Locale.KOREA, "%.1fkm", meters / 1_000.0)

data class Neighborhood(
    val id: String,
    val anchor: LatLng,
    val defaultName: String,
    val alias: String = "",
    val recordIds: Set<String> = emptySet(),
    val visitDays: Set<String> = emptySet(),
    val sourceKey: String = "",
    val speedRegime: String = "slow",
    val radiusMeters: Double = 0.0,
    val cellIds: Set<String> = emptySet(),
    val dongs: List<DongCoverage> = emptyList()
) {
    val name: String get() = alias.ifBlank { defaultName }
}

object Neighborhoods {
    fun reconcile(records: List<HistoryItem>, saved: List<Neighborhood>): List<Neighborhood> {
        val clusters = MobilityClusters.analyze(records)
        val available = saved.indices.toMutableSet()
        val matches = mutableMapOf<Int, Int>()
        val candidates = clusters.indices.flatMap { clusterIndex ->
            saved.indices.mapNotNull { old ->
                val item = saved[old]
                val cluster = clusters[clusterIndex]
                val distance = distance(item.anchor, cluster.center)
                if (item.speedRegime == cluster.regime &&
                    distance <= if (item.alias.isNotBlank()) 300.0 else 50.0)
                    Triple(clusterIndex, old, distance) else null
            }
        }.sortedWith(compareBy({ it.third }, { it.first }, { it.second }))
        for ((cluster, old, _) in candidates) if (cluster !in matches && old in available) {
            matches[cluster] = old
            available.remove(old)
        }
        val active = clusters.mapIndexed { index, cluster ->
            val previous = matches[index]?.let(saved::get)
            Neighborhood(previous?.id ?: UUID.randomUUID().toString(), cluster.center,
                previous?.defaultName?.takeUnless { NeighborhoodAutoName.needsLookup(it) }
                    ?: "동네 ${index + 1}", previous?.alias.orEmpty(), cluster.records, cluster.days,
                cluster.key, cluster.regime, cluster.radiusMeters,
                cluster.cellIds, previous?.dongs.orEmpty())
        }
        return active + available.map(saved::get).filter { it.alias.isNotBlank() }
            .map { it.copy(recordIds = emptySet(), visitDays = emptySet()) }
    }

    private fun distance(a: LatLng, b: LatLng): Double {
        val latitude = Math.toRadians(b.latitude - a.latitude)
        val longitude = Math.toRadians(b.longitude - a.longitude)
        val h = sin(latitude / 2).pow(2) + cos(Math.toRadians(a.latitude)) *
            cos(Math.toRadians(b.latitude)) * sin(longitude / 2).pow(2)
        return 2 * 6_371_008.8 * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }
}
