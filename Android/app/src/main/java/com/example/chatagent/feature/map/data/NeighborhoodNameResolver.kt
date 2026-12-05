package com.example.chatagent.feature.map.data

import android.content.Context
import com.example.chatagent.feature.history.data.alias.RouteAliasCellPlanner
import com.example.chatagent.feature.map.domain.NeighborhoodAutoName
import com.example.chatagent.feature.map.domain.NeighborhoodDongCoverage
import com.example.chatagent.feature.map.domain.CellDongAlias
import com.example.chatagent.feature.map.domain.DongCoverage
import com.example.chatagent.platform.database.AppDatabase
import com.example.chatagent.platform.location.LocationAliasGeocoder
import com.example.chatagent.platform.location.ResolvedLocationAlias
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Prefer a dong name from the app's 50 m alias cache or geocoder. */
internal object NeighborhoodNameResolver {
    suspend fun coverage(context: Context, cellIds: Set<String>): List<DongCoverage> = withContext(Dispatchers.IO) {
        if (cellIds.isEmpty()) return@withContext emptyList()
        val dao = AppDatabase.getInstance(context.applicationContext).locationAliasDao()
        val aliases = cellIds.toList().chunked(500).flatMap { batch ->
            dao.dongAliasesForCells(batch).map { row ->
                CellDongAlias(row.cellId, row.displayText, row.aliasType)
            }
        }
        NeighborhoodDongCoverage.aggregate(aliases)
    }

    suspend fun resolve(context: Context, position: LatLng, requireDong: Boolean = false): String? {
        val cached = try {
            withContext(Dispatchers.IO) {
                val cellId = RouteAliasCellPlanner.cellFor(position).cellId
                AppDatabase.getInstance(context.applicationContext).locationAliasDao()
                    .aliasesForCell(cellId).mapIndexed { index, alias ->
                        ResolvedLocationAlias(alias.displayText, alias.normalizedText,
                            alias.aliasType, index)
                    }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { emptyList() }
        NeighborhoodAutoName.dongFromAliases(cached)?.let { return it }
        val geocoded = LocationAliasGeocoder.resolve(context, position.latitude, position.longitude)
        NeighborhoodAutoName.dongFromAliases(geocoded)?.let { return it }
        return if (requireDong) null else
            NeighborhoodAutoName.fromAliases(cached) ?: NeighborhoodAutoName.fromAliases(geocoded)
    }
}
