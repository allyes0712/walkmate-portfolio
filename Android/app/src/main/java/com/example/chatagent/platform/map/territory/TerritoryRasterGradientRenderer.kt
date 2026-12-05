package com.example.chatagent.platform.map.territory

import com.example.chatagent.platform.map.territory.TerritoryRasterGradient
import com.example.chatagent.platform.map.territory.TerritoryRasterGradientRenderer
import com.example.chatagent.platform.map.model.MapCell
import com.example.chatagent.platform.map.model.PaintedMapCell

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.BlurMaskFilter
import org.maplibre.android.geometry.LatLng as MapLibreLatLng
import org.maplibre.android.geometry.LatLngQuad

// TEST: History territory raster gradient prototype
data class TerritoryRasterGradient(
    val bitmap: Bitmap,
    val coordinates: LatLngQuad
)

// TEST: History territory raster gradient prototype
object TerritoryRasterGradientRenderer {
    private const val BITMAP_SIZE = 768
    private const val PADDING_FACTOR = 0.06

    fun render(
        cells: Collection<MapCell>,
        paintedCells: Collection<PaintedMapCell>
    ): TerritoryRasterGradient? {
        val paintedById = paintedCells.associateBy { it.cellId }
        val polygons = cells.filter { it.id in paintedById }
        if (polygons.isEmpty()) return null

        val points = polygons.flatMap { it.polygon }
        val minLat = points.minOf { it.latitude }
        val maxLat = points.maxOf { it.latitude }
        val minLng = points.minOf { it.longitude }
        val maxLng = points.maxOf { it.longitude }
        val latPad = (maxLat - minLat).coerceAtLeast(0.00001) * PADDING_FACTOR
        val lngPad = (maxLng - minLng).coerceAtLeast(0.00001) * PADDING_FACTOR
        val south = minLat - latPad
        val north = maxLat + latPad
        val west = minLng - lngPad
        val east = maxLng + lngPad

        fun x(lng: Double) = ((lng - west) / (east - west) * BITMAP_SIZE).toFloat()
        fun y(lat: Double) = ((north - lat) / (north - south) * BITMAP_SIZE).toFloat()

        val bitmap = Bitmap.createBitmap(BITMAP_SIZE, BITMAP_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        polygons.forEach { cell ->
            val color = paintedById.getValue(cell.id).color
            val path = Path().apply {
                cell.polygon.forEachIndexed { index, point ->
                    val px = x(point.longitude)
                    val py = y(point.latitude)
                    if (index == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            // Keep each cell solid; blur only softens the shared boundaries.
            paint.shader = null
            paint.color = (color and 0x00FFFFFF) or 0x99000000.toInt()
            paint.maskFilter = BlurMaskFilter(9f, BlurMaskFilter.Blur.NORMAL)
            canvas.drawPath(path, paint)
            paint.maskFilter = null
        }

        return TerritoryRasterGradient(
            bitmap = bitmap,
            coordinates = LatLngQuad(
                MapLibreLatLng(north, west),
                MapLibreLatLng(north, east),
                MapLibreLatLng(south, east),
                MapLibreLatLng(south, west)
            )
        )
    }
}
