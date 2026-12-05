package com.example.chatagent.platform.map.engine

import com.example.chatagent.platform.map.engine.MinimalVectorMap

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import com.google.android.gms.maps.model.LatLng

/**
 * API 키 없이도 100% 즉시 동작하는 심플 미니멀 인터랙티브 벡터 지도
 * (도로망, 건물 구획, 산책 궤적, 핀치 줌/드래그 지원)
 */
@Composable
fun MinimalVectorMap(
    currentPosition: LatLng,
    routePoints: List<LatLng>,
    zoomLevel: Float, // 13.5f ~ 18.5f
    minZoom: Float = 13.5f,
    maxZoom: Float = 18.5f,
    onZoomChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    // 줌 레벨에 따른 스케일 배율 (13.5일 때 약 0.25배, 18.5일 때 1.0배)
    val zoomProgress = ((zoomLevel - minZoom) / (maxZoom - minZoom)).coerceIn(0f, 1f)
    val mapScale = 0.25f + 0.75f * zoomProgress
    val trackerColor = MaterialTheme.colorScheme.primary

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, _, zoom, _ ->
                    val newZoom = (zoomLevel * zoom).coerceIn(minZoom, maxZoom)
                    onZoomChange(newZoom)
                }
            }
    ) {
        val centerX = size.width / 2f
        val centerY = size.height / 2f

        // 1. 배경 (미니멀 랜드스케이프)
        drawRect(color = com.example.chatagent.designsystem.theme.MapVisualColors.VectorBackground)

        // 기본 도로 간격 및 블록 크기 (축척에 따라 스케일링)
        val blockSize = 160f * mapScale
        val roadWidth = 32f * mapScale
        val laneWidth = 4f * mapScale
        val totalGrid = blockSize + roadWidth

        // 현재 위치(위경도)를 픽셀 오프셋으로 매핑
        val originLat = 37.4979
        val originLng = 127.0276
        val dX = ((currentPosition.longitude - originLng) * 100000.0).toFloat() * 12f * mapScale
        val dY = -((currentPosition.latitude - originLat) * 100000.0).toFloat() * 12f * mapScale

        val offsetX = (centerX - dX) % totalGrid
        val offsetY = (centerY - dY) % totalGrid

        // 2. 건물 구획 블록들 (Buildings & Facilities)
        val startGridX = -totalGrid * 2
        val endGridX = size.width + totalGrid * 2
        val startGridY = -totalGrid * 2
        val endGridY = size.height + totalGrid * 2

        var gx = startGridX
        while (gx < endGridX) {
            var gy = startGridY
            while (gy < endGridY) {
                val blockLeft = gx + offsetX + roadWidth / 2f
                val blockTop = gy + offsetY + roadWidth / 2f

                // 블록 색상 (건물은 모던 무채색, 공원/녹지 구획은 싱그러운 초록색)
                val hash = ((gx.toInt() * 73856093) xor (gy.toInt() * 19349663)) and 0x7FFFFFFF
                val blockColor = when (hash % 5) {
                    0 -> com.example.chatagent.designsystem.theme.MapVisualColors.BuildingCoolGray
                    1 -> com.example.chatagent.designsystem.theme.MapVisualColors.BuildingParkGreen
                    2 -> com.example.chatagent.designsystem.theme.MapVisualColors.BuildingModernGray
                    3 -> com.example.chatagent.designsystem.theme.MapVisualColors.BuildingNeutralGray
                    else -> com.example.chatagent.designsystem.theme.MapVisualColors.BuildingDefault
                }

                // 모서리가 둥근 건물 구획 렌더링
                drawRoundRect(
                    color = blockColor,
                    topLeft = Offset(blockLeft, blockTop),
                    size = Size(blockSize, blockSize),
                    cornerRadius = CornerRadius(10f * mapScale, 10f * mapScale)
                )

                // 건물 외곽선 (미니멀 무채색 라인)
                drawRoundRect(
                    color = com.example.chatagent.designsystem.theme.MapVisualColors.BuildingBorder,
                    topLeft = Offset(blockLeft, blockTop),
                    size = Size(blockSize, blockSize),
                    cornerRadius = CornerRadius(10f * mapScale, 10f * mapScale),
                    style = Stroke(width = 1.5f * mapScale)
                )

                // 내부 미니 시설/건물 박스 디테일
                if (mapScale > 0.45f) {
                    val innerMargin = 16f * mapScale
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.7f),
                        topLeft = Offset(blockLeft + innerMargin, blockTop + innerMargin),
                        size = Size(blockSize - innerMargin * 2, blockSize - innerMargin * 2),
                        cornerRadius = CornerRadius(6f * mapScale, 6f * mapScale)
                    )
                }

                gy += totalGrid
            }
            gx += totalGrid
        }

        // 3. 도로망 (Road Network) - 가로/세로 길 교차로
        // 세로 길
        var rx = startGridX
        while (rx < endGridX) {
            val roadX = rx + offsetX
            // 도로 아웃라인
            drawLine(
                color = com.example.chatagent.designsystem.theme.MapVisualColors.VectorRoadCasing,
                start = Offset(roadX - roadWidth / 2f, 0f),
                end = Offset(roadX - roadWidth / 2f, size.height),
                strokeWidth = 1f * mapScale
            )
            drawLine(
                color = com.example.chatagent.designsystem.theme.MapVisualColors.VectorRoadCasing,
                start = Offset(roadX + roadWidth / 2f, 0f),
                end = Offset(roadX + roadWidth / 2f, size.height),
                strokeWidth = 1f * mapScale
            )
            // 도로 본체
            drawLine(
                color = com.example.chatagent.designsystem.theme.MapVisualColors.RoadSurface,
                start = Offset(roadX, 0f),
                end = Offset(roadX, size.height),
                strokeWidth = roadWidth
            )
            rx += totalGrid
        }

        // 가로 길
        var ry = startGridY
        while (ry < endGridY) {
            val roadY = ry + offsetY
            // 도로 아웃라인
            drawLine(
                color = com.example.chatagent.designsystem.theme.MapVisualColors.VectorRoadCasing,
                start = Offset(0f, roadY - roadWidth / 2f),
                end = Offset(size.width, roadY - roadWidth / 2f),
                strokeWidth = 1f * mapScale
            )
            drawLine(
                color = com.example.chatagent.designsystem.theme.MapVisualColors.VectorRoadCasing,
                start = Offset(0f, roadY + roadWidth / 2f),
                end = Offset(size.width, roadY + roadWidth / 2f),
                strokeWidth = 1f * mapScale
            )
            // 도로 본체
            drawLine(
                color = com.example.chatagent.designsystem.theme.MapVisualColors.RoadSurface,
                start = Offset(0f, roadY),
                end = Offset(size.width, roadY),
                strokeWidth = roadWidth
            )
            ry += totalGrid
        }

        // 4. 걸어온 산책 경로선 (Polyline)
        if (routePoints.size > 1) {
            val polylinePath = Path()
            routePoints.forEachIndexed { index, pt ->
                val px = centerX + ((pt.longitude - currentPosition.longitude) * 100000.0).toFloat() * 12f * mapScale
                val py = centerY - ((pt.latitude - currentPosition.latitude) * 100000.0).toFloat() * 12f * mapScale
                if (index == 0) polylinePath.moveTo(px, py)
                else polylinePath.lineTo(px, py)
            }

            drawPath(
                path = polylinePath,
                color = trackerColor,
                style = Stroke(
                    width = 8f * mapScale,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round
                )
            )
        }

        // 5. 현재 위치 펄스 마커 (고양이 발밑 표시)
        drawCircle(
            color = trackerColor.copy(alpha = 0.22f),
            radius = 28f * mapScale,
            center = Offset(centerX, centerY)
        )
        drawCircle(
            color = trackerColor,
            radius = 7f * mapScale,
            center = Offset(centerX, centerY)
        )
    }
}
