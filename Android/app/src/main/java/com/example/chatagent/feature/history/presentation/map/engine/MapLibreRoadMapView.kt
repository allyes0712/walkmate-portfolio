package com.example.chatagent.feature.history.presentation.map.engine

import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import android.util.Log
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnLayout
import com.example.chatagent.feature.history.domain.stay.StayPlaceGroup
import com.example.chatagent.designsystem.theme.AppFonts
import com.example.chatagent.platform.map.engine.MapLibrePrototypeConfig
import com.example.chatagent.platform.map.engine.MapLibreRoadOnlyStyle
import com.example.chatagent.platform.map.model.MapCell
import com.example.chatagent.platform.map.model.PaintedMapCell
import com.example.chatagent.platform.map.route.DensityRoadGeoJsonMapper
import com.example.chatagent.platform.map.route.DensityRoadSegment
import com.example.chatagent.platform.map.route.HistoryDistanceClusters
import com.example.chatagent.platform.map.route.SelectedHistoryRoute
import com.example.chatagent.platform.map.route.SelectedHistoryRoutes
import com.example.chatagent.platform.map.territory.MapLibreHistoryPoint
import com.example.chatagent.platform.map.territory.MapLibrePointGeoJsonMapper
import com.example.chatagent.platform.map.territory.TerritoryGeoJsonMapper
import com.example.chatagent.platform.map.territory.TerritoryHitTester
import com.example.chatagent.platform.map.territory.TerritoryRasterGradientRenderer
import com.google.android.gms.maps.model.LatLng
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/**
 * 길 뷰(Route Only View) 전용 독립 MapLibre 컴포저블.
 * 영역 뷰(Territory View)와 완전히 분리(Decoupled)되어,
 * 사용자가 실제로 걸었던 5단계 도로망(오솔길~대로)과 실시간 산책로를
 * 공통 건물 색상 배경 위에 렌더링하며 사진 대표색으로 주변 영역을 물들입니다.
 */
@Composable
fun MapLibreRoadMapView(
    staySuggestions: List<StayPlaceGroup> = emptyList(),
    onStaySuggestionClick: (String) -> Unit = {},
    cells: List<MapCell> = emptyList(),
    paintedCells: List<PaintedMapCell> = emptyList(),
    roadSegments: List<DensityRoadSegment> = emptyList(),
    selectedRoutes: List<SelectedHistoryRoute> = emptyList(),
    memoRoutes: List<SelectedHistoryRoute> = selectedRoutes,
    realtimeRoutePoints: List<LatLng> = emptyList(),
    realtimeColor: Int = 0xFFFF8000.toInt(),
    historyPoints: List<MapLibreHistoryPoint>,
    clusterPoints: List<MapLibreHistoryPoint>,
    selectedPointIds: Set<String> = emptySet(),
    currentPosition: LatLng,
    hasAccurateLocation: Boolean,
    bearingDegrees: Float = 0f,
    onHistoryPointClick: (String) -> Unit,
    onRouteClick: (String) -> Unit = onHistoryPointClick,
    editableRouteId: String? = null,
    selectedRouteCoordinate: LatLng? = null,
    onMapBackgroundClick: (() -> Unit)? = null,
    onRoutePositionClick: ((String, LatLng) -> Unit)? = null,
    onRouteMemoClick: ((String, String) -> Unit)? = null,
    onTerritoryClick: (String) -> Unit = onHistoryPointClick,
    controller: MapLibrePrototypeController,
    showRoads: Boolean = false,
    showTerritory: Boolean = true,
    showMarkers: Boolean = true,
    showClusters: Boolean = showMarkers,
    showAttribution: Boolean = true,
    overviewRoutePoints: List<LatLng> = emptyList(),
    gesturesEnabled: Boolean = true,
    roadOnlyStyle: Boolean = true,
    styleUri: String = MapLibrePrototypeConfig.STYLE.styleUri,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val routeMarkerColor = MaterialTheme.colorScheme.primary.toArgb()
    val routeMarkerContentColor = MaterialTheme.colorScheme.onPrimary.toArgb()
    val displayDensity = context.resources.displayMetrics.density

    val currentStaySuggestions by rememberUpdatedState(staySuggestions)
    val currentOnStaySuggestionClick by rememberUpdatedState(onStaySuggestionClick)
    val currentCells by rememberUpdatedState(cells)
    val currentPaintedCells by rememberUpdatedState(paintedCells)
    val currentOnHistoryPointClick by rememberUpdatedState(onHistoryPointClick)
    val currentOnRouteClick by rememberUpdatedState(onRouteClick)
    val currentEditableRouteId by rememberUpdatedState(editableRouteId)
    val currentOnMapBackgroundClick by rememberUpdatedState(onMapBackgroundClick)
    val currentOnRoutePositionClick by rememberUpdatedState(onRoutePositionClick)
    val currentOnRouteMemoClick by rememberUpdatedState(onRouteMemoClick)
    val currentOnTerritoryClick by rememberUpdatedState(onTerritoryClick)
    val currentOverview by rememberUpdatedState(overviewRoutePoints)
    val currentGesturesEnabled by rememberUpdatedState(gesturesEnabled)

    // GeoJSON 데이터 준비
    val rasterGradient = remember(cells, paintedCells) {
        TerritoryRasterGradientRenderer.render(cells, paintedCells)
    }
    val territoryFeatures = remember(cells, paintedCells) {
        TerritoryGeoJsonMapper.paintedCellsToGeoJson(cells, paintedCells, includeUnpaintedForDebug = false)
    }
    val roadSegmentFeatures = remember(roadSegments, realtimeRoutePoints, realtimeColor) {
        DensityRoadGeoJsonMapper.toGeoJson(roadSegments, realtimeRoutePoints, realtimeColor)
    }
    val selectedRouteFeatures = remember(selectedRoutes) {
        SelectedHistoryRoutes.toGeoJson(selectedRoutes)
    }
    val currentSelectedRouteFeatures by rememberUpdatedState(selectedRouteFeatures)
    val routeMemoFeatures = remember(memoRoutes) { routeMemosToGeoJson(memoRoutes) }
    val routeCoordinateFeatures = remember(selectedRouteCoordinate) { routeCoordinateToGeoJson(selectedRouteCoordinate) }
    val historyPointFeatures = remember(historyPoints, selectedPointIds) {
        MapLibrePointGeoJsonMapper.historyPointsToGeoJson(historyPoints, selectedPointIds)
    }
    val nearFeatures = remember(clusterPoints) { HistoryDistanceClusters.build(clusterPoints, 200.0) }
    val farFeatures = remember(clusterPoints) { HistoryDistanceClusters.build(clusterPoints, 2000.0) }
    val wideFeatures = remember(clusterPoints) { HistoryDistanceClusters.build(clusterPoints, 5000.0) }
    val currentLocationFeatures = remember(currentPosition, hasAccurateLocation) {
        MapLibrePointGeoJsonMapper.currentLocationToGeoJson(currentPosition.takeIf { hasAccurateLocation })
    }

    val markerBitmap = remember(context) {
        context.assets.open("icons/pointMarker.png").use(BitmapFactory::decodeStream)
    }
    val pawBitmap = remember(context) {
        context.assets.open("icons/paw.png").use { checkNotNull(BitmapFactory.decodeStream(it)) }
    }
    val shadowBitmap = remember(context) {
        context.assets.open("icons/shadow.png").use(BitmapFactory::decodeStream)
    }

    val contentSignature = remember(routeMarkerColor, routeMarkerContentColor,
        rasterGradient, territoryFeatures, roadSegmentFeatures, selectedRouteFeatures, routeMemoFeatures, routeCoordinateFeatures,
        historyPointFeatures, currentLocationFeatures, nearFeatures, farFeatures, wideFeatures,
        selectedPointIds, showRoads, showTerritory, showMarkers, showClusters
    ) {
        (
            31 * (31 * (31 * territoryFeatures.toJson().hashCode() + roadSegmentFeatures.toJson().hashCode()) + historyPointFeatures.toJson().hashCode()) +
                selectedRouteFeatures.toJson().hashCode() + routeMemoFeatures.toJson().hashCode() + routeMarkerColor + routeMarkerContentColor + routeCoordinateFeatures.toJson().hashCode() + currentLocationFeatures.toJson().hashCode() +
                nearFeatures.toJson().hashCode() + farFeatures.toJson().hashCode() + wideFeatures.toJson().hashCode() +
                selectedPointIds.hashCode() + (if (showRoads) 1 else 0) + (if (showTerritory) 2 else 0) +
                (if (rasterGradient != null) 4 else 0) + (if (showMarkers) 8 else 0) +
                (if (showClusters) 16 else 0)
            )
    }

    val layerContent = RoadMapLayerContent(
        rasterGradient = rasterGradient,
        territoryFeatures = territoryFeatures,
        roadSegmentFeatures = roadSegmentFeatures,
        selectedRouteFeatures = selectedRouteFeatures,
        historyPointFeatures = historyPointFeatures,
        routeMemoFeatures = routeMemoFeatures,
        routeCoordinateFeatures = routeCoordinateFeatures,
        nearFeatures = nearFeatures,
        farFeatures = farFeatures,
        wideFeatures = wideFeatures,
        currentLocationFeatures = currentLocationFeatures,
        historyPoints = historyPoints,
        selectedPointIds = selectedPointIds,
        markerBitmap = markerBitmap,
        pawBitmap = pawBitmap,
        routeMarkerColor = routeMarkerColor,
        routeMarkerContentColor = routeMarkerContentColor,
        shadowBitmap = shadowBitmap,
        displayDensity = displayDensity,
        showRoads = showRoads,
        showTerritory = showTerritory,
        showMarkers = showMarkers,
        showClusters = showClusters,
    )

    var hasCenteredOnCurrentLocation by remember { mutableStateOf(false) }

    val mapView = remember(context) {
        MapLibre.getInstance(context)
        val options = MapLibreMapOptions.createFromAttributes(context)
            .textureMode(true)
            .translucentTextureSurface(true)
            .foregroundLoadColor(Color.TRANSPARENT)
        MapView(context, options).apply {
            setBackgroundColor(Color.TRANSPARENT)
            onCreate(null)
        }
    }

    fun fitOverview(map: org.maplibre.android.maps.MapLibreMap) {
        val points = currentOverview.filter { it.latitude.isFinite() && it.longitude.isFinite() && it.latitude in -85.0..85.0 }
        if (points.isEmpty()) return
        mapView.doOnLayout {
            val center = points.first()
            map.cameraPosition = CameraPosition.Builder()
                .target(org.maplibre.android.geometry.LatLng(center.latitude, center.longitude))
                .zoom(16.0).tilt(0.0).bearing(0.0).build()
            if (points.distinct().size > 1) {
                val bounds = org.maplibre.android.geometry.LatLngBounds.Builder()
                    .includes(points.map { org.maplibre.android.geometry.LatLng(it.latitude, it.longitude) }).build()
                map.moveCamera(org.maplibre.android.camera.CameraUpdateFactory.newLatLngBounds(bounds, (28 * displayDensity).toInt()))
            }
        }
    }

    LaunchedEffect(mapView, overviewRoutePoints, gesturesEnabled) {
        mapView.getMapAsync { map ->
            map.uiSettings.setAllGesturesEnabled(gesturesEnabled)
            map.getStyle { fitOverview(map) }
        }
    }

    // Route selection changes can occur while AndroidView itself is already
    // stable. Push the two selection-dependent sources directly so MapLibre
    // never waits for an unrelated view update before drawing the color route.
    LaunchedEffect(mapView, selectedRouteFeatures, roadSegmentFeatures) {
        mapView.getMapAsync { map ->
            map.getStyle { style ->
                upsertMapGeoJson(style, ROAD_SELECTED_ROUTES_SOURCE_ID, selectedRouteFeatures)
                upsertMapGeoJson(style, ROAD_SEGMENTS_SOURCE_ID, roadSegmentFeatures)
                Log.d(
                    "MapLibreRoadMapView",
                    "Selected route features=${selectedRouteFeatures.features().orEmpty().size}, " +
                        "selected segments=${roadSegments.count { it.isSelected }}"
                )
            }
        }
    }

    LaunchedEffect(mapView, staySuggestions, routeMarkerColor) {
        mapView.getMapAsync { map ->
            map.getStyle { style ->
                updateStaySuggestionLayer(style, currentStaySuggestions, pawBitmap, displayDensity, routeMarkerColor)
            }
        }
    }

    BindMapLibreLifecycle(mapView, controller)

    AndroidView(
        factory = {
            mapView.apply {
                getMapAsync { map ->
                    controller.attach(map, mapView)
                    map.uiSettings.isLogoEnabled = false
                    map.uiSettings.isAttributionEnabled = showAttribution
                    map.uiSettings.setAllGesturesEnabled(currentGesturesEnabled)

                    fun renderedRoutes(screenPoint: android.graphics.PointF): List<org.maplibre.geojson.Feature> {
                        val radius = 28f * displayDensity
                        return map.queryRenderedFeatures(
                            RectF(screenPoint.x - radius, screenPoint.y - radius,
                                screenPoint.x + radius, screenPoint.y + radius),
                            ROAD_SELECTED_ROUTE_LINE_LAYER_ID, ROAD_HIGHLIGHT_LINE_LAYER_ID,
                            ROAD_FILL_LAYER_ID, ROAD_CASING_LAYER_ID
                        )
                    }
                    controller.routeTapHandler = { x, y ->
                        val screenPoint = android.graphics.PointF(x, y)
                        currentGesturesEnabled && (
                            handleStaySuggestionTap(map, screenPoint, currentOnStaySuggestionClick) ||
                            handleHistoryPointTap(map, screenPoint, ROAD_HISTORY_POINT_LAYER_ID, currentOnHistoryPointClick) ||
                            handleRouteAnnotationTap(
                                map, screenPoint,
                                currentSelectedRouteFeatures.features().orEmpty() + renderedRoutes(screenPoint),
                                currentEditableRouteId, displayDensity,
                                currentOnRoutePositionClick, currentOnRouteMemoClick
                            )
                        )
                    }
                    map.addOnMapClickListener { clicked ->
                        if (!currentGesturesEnabled) return@addOnMapClickListener false
                        val screenPoint = map.projection.toScreenLocation(clicked)
                        if (controller.handleRouteTap(screenPoint.x, screenPoint.y)) return@addOnMapClickListener true
                        val clusterFeature = map.queryRenderedFeatures(
                            screenPoint, ROAD_NEAR_LAYER_ID, ROAD_FAR_LAYER_ID, ROAD_WIDE_LAYER_ID
                        ).firstOrNull()
                        if (clusterFeature != null) {
                            val point = clusterFeature.geometry() as? org.maplibre.geojson.Point
                            if (point != null) controller.moveTo(
                                LatLng(point.latitude(), point.longitude()),
                                zoom = when {
                                    map.cameraPosition.zoom < 13.0 -> 13.0
                                    map.cameraPosition.zoom < 14.0 -> 14.0
                                    else -> 15.5
                                }
                            )
                            return@addOnMapClickListener true
                        }
                        val routeFeature = renderedRoutes(screenPoint).firstOrNull { feature ->
                            feature.hasProperty("recordId") &&
                                feature.getStringProperty("recordId") != "realtime_walk"
                        }
                        val routeRecordId = routeFeature?.getStringProperty("recordId")
                        if (routeRecordId != null && currentOnRoutePositionClick == null) {
                            currentOnRouteClick(routeRecordId)
                            return@addOnMapClickListener true
                        }

                        // ✨ 색칠된 수채화 블러 영역(Territory) 탭 감지!
                        val clickedLatLng = LatLng(clicked.latitude, clicked.longitude)
                        val tappedHistoryId = TerritoryHitTester.findTappedHistoryId(
                            clickPoint = clickedLatLng,
                            cells = currentCells,
                            paintedCells = currentPaintedCells
                        )
                        if (tappedHistoryId != null) {
                            currentOnTerritoryClick(tappedHistoryId)
                            return@addOnMapClickListener true
                        }

                        currentOnMapBackgroundClick?.invoke()
                        false
                    }

                    map.setStyle(Style.Builder().fromUri(styleUri)) { style ->
                        // 길 뷰 배경 스타일 적용 (일반 도로망/건물 숨김)
                        if (roadOnlyStyle) MapLibreRoadOnlyStyle.apply(style)

                        // 영역 및 도로망, 포인트 레이어 등록
                        installOrUpdateRoadLayers(style, layerContent, AppFonts.typeface(context, bold = true))
                        updateStaySuggestionLayer(style, currentStaySuggestions, pawBitmap, displayDensity, routeMarkerColor)

                        val initialTarget = (currentPosition.takeIf { hasAccurateLocation } ?: MapLibrePrototypeConfig.TEST_MAP_CENTER)
                        map.cameraPosition = CameraPosition.Builder()
                            .target(org.maplibre.android.geometry.LatLng(initialTarget.latitude, initialTarget.longitude))
                            .zoom(MapLibrePrototypeConfig.ROUTE_INITIAL_ZOOM)
                            .tilt(MapLibrePrototypeConfig.CAMERA_TILT)
                            .bearing(MapLibrePrototypeConfig.INITIAL_BEARING)
                            .build()
                        if (hasAccurateLocation) {
                            hasCenteredOnCurrentLocation = true
                        }
                        fitOverview(map)
                    }
                }
            }
        },
        update = { view ->
            if (view.tag != contentSignature) {
                view.getMapAsync { map ->
                    map.getStyle { style ->
                        installOrUpdateRoadLayers(style, layerContent, AppFonts.typeface(context, bold = true))
                        updateStaySuggestionLayer(style, currentStaySuggestions, pawBitmap, displayDensity, routeMarkerColor)
                        view.tag = contentSignature
                        if (hasAccurateLocation && !hasCenteredOnCurrentLocation) {
                            controller.moveTo(
                                position = currentPosition,
                                zoom = MapLibrePrototypeConfig.ROUTE_INITIAL_ZOOM,
                                bearing = 0f,
                                durationMs = 700
                            )
                            hasCenteredOnCurrentLocation = true
                        }
                    }
                }
            }
        },
        modifier = modifier.fillMaxSize()
    )
}
