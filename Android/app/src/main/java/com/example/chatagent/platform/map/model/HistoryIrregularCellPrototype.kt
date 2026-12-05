package com.example.chatagent.platform.map.model

import com.example.chatagent.platform.map.model.HistoryIrregularCellPrototype
import com.example.chatagent.platform.map.model.HistoryMapPoint
import com.example.chatagent.platform.map.model.MapCell
import com.example.chatagent.platform.map.model.PaintedMapCell

import com.google.android.gms.maps.model.LatLng
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

// TEST: History-based irregular territory prototype
data class MapCell(
    val id: String,
    val polygon: List<LatLng>,
    val center: LatLng,
    val neighborIds: Set<String>
)

// TEST: History-based irregular territory prototype
data class HistoryMapPoint(
    val id: String,
    val timestamp: Long,
    val position: LatLng,
    val color: Int
)

// TEST: History-based irregular territory prototype
data class PaintedMapCell(
    val cellId: String,
    val historyId: String,
    val color: Int
)

/**
 * TEST: History-based irregular territory prototype
 *
 * Generates a small, deterministic subset of a world-aligned Voronoi field. The field is never
 * stored or generated nationwide; only cells close to locations already present in History are
 * materialized.
 */
object HistoryIrregularCellPrototype {
    private const val CELL_SIZE_METERS = 30.0
    private const val GENERATION_RADIUS_CELLS = 3
    private const val VORONOI_NEIGHBOR_RADIUS = 2
    private const val FIXED_APP_SEED = 0x4D415043454C4C31L
    private const val EARTH_RADIUS_METERS = 6_378_137.0
    private const val MAX_MERCATOR_LATITUDE = 85.05112878

    fun buildCellsAroundHistory(historyLocations: List<LatLng>): List<MapCell> {
        if (historyLocations.isEmpty()) return emptyList()

        val requestedCoordinates = linkedSetOf<GridCoordinate>()
        historyLocations.forEach { location ->
            val point = location.toWorldPoint()
            val origin = point.toGridCoordinate()
            for (gridY in origin.y - GENERATION_RADIUS_CELLS..origin.y + GENERATION_RADIUS_CELLS) {
                for (gridX in origin.x - GENERATION_RADIUS_CELLS..origin.x + GENERATION_RADIUS_CELLS) {
                    requestedCoordinates += GridCoordinate(gridX, gridY)
                }
            }
        }

        val generated = requestedCoordinates.associateWith { coordinate ->
            GeneratedCell(
                coordinate = coordinate,
                site = siteFor(coordinate),
                polygon = buildVoronoiPolygon(coordinate)
            )
        }

        return generated.values.map { cell ->
            val neighborIds = generated.values.asSequence()
                .filter { other ->
                    other.coordinate != cell.coordinate &&
                        abs(other.coordinate.x - cell.coordinate.x) <= VORONOI_NEIGHBOR_RADIUS &&
                        abs(other.coordinate.y - cell.coordinate.y) <= VORONOI_NEIGHBOR_RADIUS &&
                        sharesBoundary(cell.polygon, other.polygon)
                }
                .map { it.coordinate.id }
                .toSet()

            MapCell(
                id = cell.coordinate.id,
                polygon = cell.polygon.map { it.toLatLng() },
                center = cell.site.toLatLng(),
                neighborIds = neighborIds
            )
        }.sortedBy { it.id }
    }

    fun resolvePaintedCells(
        histories: List<HistoryMapPoint>,
        cells: List<MapCell>
    ): List<PaintedMapCell> {
        if (histories.isEmpty() || cells.isEmpty()) return emptyList()

        val cellsById = cells.associateBy { it.id }
        val paintedByCellId = linkedMapOf<String, PaintedMapCell>()

        histories.sortedWith(compareBy<HistoryMapPoint> { it.timestamp }.thenBy { it.id })
            .forEach { history ->
                val mappedCell = cells.minByOrNull { distanceSquared(it.center, history.position) }
                    ?: return@forEach

                if (mappedCell.id !in paintedByCellId) {
                    paintedByCellId[mappedCell.id] = history.paint(mappedCell.id)
                    return@forEach
                }

                val adjacentUnpainted = paintedByCellId.keys.asSequence()
                    .mapNotNull(cellsById::get)
                    .flatMap { it.neighborIds.asSequence() }
                    .distinct()
                    .filter { it !in paintedByCellId }
                    .mapNotNull(cellsById::get)
                    .minWithOrNull(
                        compareBy<MapCell> { distanceSquared(it.center, history.position) }
                            .thenBy { it.id }
                    )

                if (adjacentUnpainted != null) {
                    paintedByCellId[adjacentUnpainted.id] = history.paint(adjacentUnpainted.id)
                }
            }

        return paintedByCellId.values.toList()
    }

    private fun HistoryMapPoint.paint(cellId: String) = PaintedMapCell(
        cellId = cellId,
        historyId = id,
        color = color
    )

    private fun buildVoronoiPolygon(coordinate: GridCoordinate): List<WorldPoint> {
        val site = siteFor(coordinate)
        val extent = CELL_SIZE_METERS * 1.8
        var polygon = listOf(
            WorldPoint(site.x - extent, site.y - extent),
            WorldPoint(site.x + extent, site.y - extent),
            WorldPoint(site.x + extent, site.y + extent),
            WorldPoint(site.x - extent, site.y + extent)
        )

        for (neighborY in coordinate.y - VORONOI_NEIGHBOR_RADIUS..coordinate.y + VORONOI_NEIGHBOR_RADIUS) {
            for (neighborX in coordinate.x - VORONOI_NEIGHBOR_RADIUS..coordinate.x + VORONOI_NEIGHBOR_RADIUS) {
                if (neighborX == coordinate.x && neighborY == coordinate.y) continue
                polygon = clipToCloserHalfPlane(
                    polygon = polygon,
                    site = site,
                    otherSite = siteFor(GridCoordinate(neighborX, neighborY))
                )
                if (polygon.isEmpty()) return emptyList()
            }
        }
        return polygon
    }

    private fun clipToCloserHalfPlane(
        polygon: List<WorldPoint>,
        site: WorldPoint,
        otherSite: WorldPoint
    ): List<WorldPoint> {
        if (polygon.isEmpty()) return polygon
        val midpoint = WorldPoint((site.x + otherSite.x) / 2.0, (site.y + otherSite.y) / 2.0)
        val normal = WorldPoint(otherSite.x - site.x, otherSite.y - site.y)
        fun signedDistance(point: WorldPoint): Double =
            (point.x - midpoint.x) * normal.x + (point.y - midpoint.y) * normal.y

        val result = mutableListOf<WorldPoint>()
        polygon.indices.forEach { index ->
            val start = polygon[index]
            val end = polygon[(index + 1) % polygon.size]
            val startDistance = signedDistance(start)
            val endDistance = signedDistance(end)
            val startInside = startDistance <= 0.0
            val endInside = endDistance <= 0.0

            if (startInside) result += start
            if (startInside != endInside) {
                val ratio = startDistance / (startDistance - endDistance)
                result += WorldPoint(
                    x = start.x + (end.x - start.x) * ratio,
                    y = start.y + (end.y - start.y) * ratio
                )
            }
        }
        return result
    }

    private fun sharesBoundary(first: List<WorldPoint>, second: List<WorldPoint>): Boolean {
        if (first.size < 2 || second.size < 2) return false
        return first.indices.any { firstIndex ->
            val a = first[firstIndex]
            val b = first[(firstIndex + 1) % first.size]
            second.indices.any { secondIndex ->
                val c = second[secondIndex]
                val d = second[(secondIndex + 1) % second.size]
                collinearOverlapLength(a, b, c, d) > 0.2
            }
        }
    }

    private fun collinearOverlapLength(
        a: WorldPoint,
        b: WorldPoint,
        c: WorldPoint,
        d: WorldPoint
    ): Double {
        val abX = b.x - a.x
        val abY = b.y - a.y
        val length = kotlin.math.hypot(abX, abY)
        if (length < 0.001) return 0.0
        val unitX = abX / length
        val unitY = abY / length
        val normalX = -unitY
        val normalY = unitX
        val cDistance = abs((c.x - a.x) * normalX + (c.y - a.y) * normalY)
        val dDistance = abs((d.x - a.x) * normalX + (d.y - a.y) * normalY)
        if (cDistance > 0.03 || dDistance > 0.03) return 0.0

        val cProjection = (c.x - a.x) * unitX + (c.y - a.y) * unitY
        val dProjection = (d.x - a.x) * unitX + (d.y - a.y) * unitY
        val overlapStart = maxOf(0.0, minOf(cProjection, dProjection))
        val overlapEnd = minOf(length, maxOf(cProjection, dProjection))
        return (overlapEnd - overlapStart).coerceAtLeast(0.0)
    }

    private fun siteFor(coordinate: GridCoordinate): WorldPoint {
        val hash = mix64(
            FIXED_APP_SEED xor
                (coordinate.x.toLong() * -7046029254386353131L) xor
                (coordinate.y.toLong() * -4417276706812531889L)
        )
        val jitterX = unitFromBits(hash) - 0.5
        val jitterY = unitFromBits(mix64(hash)) - 0.5
        return WorldPoint(
            x = (coordinate.x + 0.5 + jitterX * 0.58) * CELL_SIZE_METERS,
            y = (coordinate.y + 0.5 + jitterY * 0.58) * CELL_SIZE_METERS
        )
    }

    private fun mix64(value: Long): Long {
        var mixed = value
        mixed = (mixed xor (mixed ushr 30)) * -4658895280553007687L
        mixed = (mixed xor (mixed ushr 27)) * -7723592293110705685L
        return mixed xor (mixed ushr 31)
    }

    private fun unitFromBits(value: Long): Double =
        ((value ushr 11) and ((1L shl 53) - 1)).toDouble() / (1L shl 53).toDouble()

    private fun distanceSquared(first: LatLng, second: LatLng): Double {
        val latitudeRadians = Math.toRadians((first.latitude + second.latitude) / 2.0)
        val latitudeMeters = (first.latitude - second.latitude) * 110_574.0
        val longitudeMeters = (first.longitude - second.longitude) * 111_320.0 * cos(latitudeRadians)
        return latitudeMeters * latitudeMeters + longitudeMeters * longitudeMeters
    }

    private fun LatLng.toWorldPoint(): WorldPoint {
        val clampedLatitude = latitude.coerceIn(-MAX_MERCATOR_LATITUDE, MAX_MERCATOR_LATITUDE)
        return WorldPoint(
            x = EARTH_RADIUS_METERS * Math.toRadians(longitude),
            y = EARTH_RADIUS_METERS * ln(tan(PI / 4.0 + Math.toRadians(clampedLatitude) / 2.0))
        )
    }

    private fun WorldPoint.toLatLng(): LatLng = LatLng(
        Math.toDegrees(2.0 * kotlin.math.atan(kotlin.math.exp(y / EARTH_RADIUS_METERS)) - PI / 2.0),
        Math.toDegrees(x / EARTH_RADIUS_METERS)
    )

    private fun WorldPoint.toGridCoordinate(): GridCoordinate = GridCoordinate(
        x = floor(x / CELL_SIZE_METERS).toInt(),
        y = floor(y / CELL_SIZE_METERS).toInt()
    )

    private data class GridCoordinate(val x: Int, val y: Int) {
        val id: String = "history_cell_${x}_$y"
    }

    private data class GeneratedCell(
        val coordinate: GridCoordinate,
        val site: WorldPoint,
        val polygon: List<WorldPoint>
    )

    private data class WorldPoint(val x: Double, val y: Double)
}
