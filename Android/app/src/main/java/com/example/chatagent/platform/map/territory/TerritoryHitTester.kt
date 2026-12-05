package com.example.chatagent.platform.map.territory

import com.example.chatagent.platform.map.territory.TerritoryHitTester
import com.example.chatagent.platform.map.model.MapCell
import com.example.chatagent.platform.map.model.PaintedMapCell

import com.google.android.gms.maps.model.LatLng
import kotlin.math.cos
import kotlin.math.hypot

/**
 * 지도 상에서 색칠된 수채화 블러 영역(Territory)을 탭했을 때,
 * 해당 영역을 생성한 산책 기록 ID(historyId)를 정확하게 감지하는 히트 테스터.
 */
object TerritoryHitTester {

    /**
     * 사용자가 탭한 좌표(clickPoint)가 어느 수채화 블러 영역(Territory)에 속하는지 판별하여
     * 해당 기록 ID를 반환합니다.
     *
     * 1) 셀 다각형 내부인지 검사 (광선 투사법)
     * 2) 다각형 외부라도 수채화 블러가 번져 있는 범위(maxProximityMeters 이내)인지 검사
     */
    fun findTappedHistoryId(
        clickPoint: LatLng,
        cells: Collection<MapCell>,
        paintedCells: Collection<PaintedMapCell>,
        maxProximityMeters: Double = 55.0
    ): String? {
        if (paintedCells.isEmpty() || cells.isEmpty()) {
            println("[TerritoryHitTester] findTappedHistoryId: empty cells (cells=${cells.size}, painted=${paintedCells.size})")
            return null
        }

        val paintedByCellId = paintedCells.associateBy { it.cellId }
        val paintedPolygons = cells.filter { it.id in paintedByCellId }
        if (paintedPolygons.isEmpty()) {
            println("[TerritoryHitTester] findTappedHistoryId: no painted polygons matched")
            return null
        }

        // 1. 정확한 색칠된 셀 폴리곤 내부인지 검사 (Point-in-Polygon)
        for (cell in paintedPolygons) {
            if (isPointInPolygon(clickPoint, cell.polygon)) {
                val hitId = paintedByCellId[cell.id]?.historyId
                println("[TerritoryHitTester] findTappedHistoryId: HIT inside polygon of cell ${cell.id} -> historyId=$hitId")
                return hitId
            }
        }

        // 2. 수채화 블러 번짐 고려: 폴리곤 외곽과의 최단 거리가 maxProximityMeters 이내인 가장 가까운 셀
        var closestHistoryId: String? = null
        var minDistance = maxProximityMeters
        for (cell in paintedPolygons) {
            val dist = distanceToPolygonMeters(clickPoint, cell.polygon, cell.center)
            if (dist < minDistance) {
                minDistance = dist
                closestHistoryId = paintedByCellId[cell.id]?.historyId
            }
        }

        if (closestHistoryId != null) {
            println("[TerritoryHitTester] findTappedHistoryId: HIT near polygon dist=${minDistance}m -> historyId=$closestHistoryId")
        } else {
            println("[TerritoryHitTester] findTappedHistoryId: MISS outside radius (click=$clickPoint, checked=${paintedPolygons.size} cells)")
        }

        return closestHistoryId
    }

    /**
     * 다각형 내포 여부 판별 (Ray-Casting Algorithm)
     */
    fun isPointInPolygon(point: LatLng, polygon: List<LatLng>): Boolean {
        if (polygon.size < 3) return false
        var inside = false
        var j = polygon.size - 1
        for (i in polygon.indices) {
            val pi = polygon[i]
            val pj = polygon[j]
            if ((pi.latitude > point.latitude) != (pj.latitude > point.latitude)) {
                val x = (point.latitude - pi.latitude) * (pj.longitude - pi.longitude) / (pj.latitude - pi.latitude) + pi.longitude
                if (point.longitude < x) {
                    inside = !inside
                }
            }
            j = i
        }
        return inside
    }

    /**
     * 점과 다각형 사이의 최단 거리 (미터 단위).
     * 다각형 내부이면 0.0m 반환.
     */
    fun distanceToPolygonMeters(point: LatLng, polygon: List<LatLng>, fallbackCenter: LatLng? = null): Double {
        if (polygon.isEmpty()) {
            return if (fallbackCenter != null) fastDistanceMeters(point, fallbackCenter) else Double.MAX_VALUE
        }
        if (isPointInPolygon(point, polygon)) return 0.0

        var minDist = Double.MAX_VALUE
        val n = polygon.size
        for (i in 0 until n) {
            val p1 = polygon[i]
            val p2 = polygon[(i + 1) % n]
            val d = distanceToSegmentMeters(point, p1, p2)
            if (d < minDist) minDist = d
        }
        return minDist
    }

    fun fastDistanceMeters(p1: LatLng, p2: LatLng): Double {
        val dLat = (p1.latitude - p2.latitude) * 111000.0
        val cosLat = cos(Math.toRadians((p1.latitude + p2.latitude) / 2.0))
        val dLng = (p1.longitude - p2.longitude) * 111000.0 * cosLat
        return hypot(dLat, dLng)
    }

    private fun distanceToSegmentMeters(p: LatLng, a: LatLng, b: LatLng): Double {
        val latRad = Math.toRadians((a.latitude + b.latitude) / 2.0)
        val cosLat = cos(latRad)
        val mPerLat = 111000.0
        val mPerLng = 111000.0 * cosLat

        val px = (p.longitude - a.longitude) * mPerLng
        val py = (p.latitude - a.latitude) * mPerLat
        val bx = (b.longitude - a.longitude) * mPerLng
        val by = (b.latitude - a.latitude) * mPerLat

        val segLenSq = bx * bx + by * by
        if (segLenSq == 0.0) {
            return hypot(px, py)
        }

        val t = ((px * bx + py * by) / segLenSq).coerceIn(0.0, 1.0)
        val projX = t * bx
        val projY = t * by
        return hypot(px - projX, py - projY)
    }
}
