package com.example.chatagent.feature.history.presentation.map.engine

import android.graphics.Bitmap
import com.example.chatagent.feature.map.domain.Neighborhood
import android.graphics.BitmapFactory
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnLayout
import com.example.chatagent.feature.history.domain.stay.StayPlaceGroup
import com.example.chatagent.designsystem.theme.AppFonts
import com.example.chatagent.platform.map.engine.MapLibreMinimalStyle
import com.example.chatagent.platform.map.engine.MapLibrePrototypeConfig
import com.example.chatagent.platform.map.model.MapCell
import com.example.chatagent.platform.map.model.PaintedMapCell
import com.example.chatagent.platform.map.route.DensityRoadSegment
import com.example.chatagent.platform.map.route.DensityRoadGeoJsonMapper
import com.example.chatagent.platform.map.route.HistoryDistanceClusters
import com.example.chatagent.platform.map.route.MapLibreRoadSegment
import com.example.chatagent.platform.map.route.MapLibreRoadSegments
import com.example.chatagent.platform.map.route.SelectedHistoryRoute
import com.example.chatagent.platform.map.route.SelectedHistoryRoutes
import com.example.chatagent.platform.map.territory.MapLibreHistoryPoint
import com.example.chatagent.platform.map.territory.MapLibrePointGeoJsonMapper
import com.example.chatagent.platform.map.territory.TerritoryGeoJsonMapper
import com.example.chatagent.platform.map.territory.TerritoryHitTester
import com.example.chatagent.platform.map.territory.TerritoryRasterGradientRenderer
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

@Composable
fun MapLibrePrototypeScreen(
    cells: List<MapCell>,
    paintedCells: List<PaintedMapCell>,
    historyPoints: List<MapLibreHistoryPoint>,
    clusterPoints: List<MapLibreHistoryPoint>,
    selectedRoutes: List<SelectedHistoryRoute>,
    memoRoutes: List<SelectedHistoryRoute> = selectedRoutes,
    frequentRouteSegments: List<DensityRoadSegment> = emptyList(),
    neighborhoods: List<Neighborhood> = emptyList(),
    onNeighborhoodClick: (String) -> Unit = {},
    staySuggestions: List<StayPlaceGroup> = emptyList(),
    onStaySuggestionClick: (String) -> Unit = {},
    roadSegments: List<MapLibreRoadSegment> = emptyList(),
    routeOnly: Boolean = false,
    currentPosition: com.google.android.gms.maps.model.LatLng,
    hasAccurateLocation: Boolean,
    bearingDegrees: Float,
    onHistoryPointClick: (String) -> Unit,
    onTerritoryClick: (String) -> Unit = onHistoryPointClick,
    controller: MapLibrePrototypeController,
    selectedPointIds: Set<String> = emptySet(),
    realtimeRoutePoints: List<com.google.android.gms.maps.model.LatLng> = emptyList(),
    realtimeColor: Int = 0xFFFF8000.toInt(),
    useMinimalBaseStyle: Boolean = true,
    editableRouteId: String? = null,
    selectedRouteCoordinate: com.google.android.gms.maps.model.LatLng? = null,
    onRoutePositionClick: ((String, com.google.android.gms.maps.model.LatLng) -> Unit)? = null,
    onRouteMemoClick: ((String, String) -> Unit)? = null,
    onMapBackgroundClick: (() -> Unit)? = null,
    overviewRoutePoints: List<com.google.android.gms.maps.model.LatLng> = emptyList(),
    styleUri: String = MapLibrePrototypeConfig.STYLE.styleUri,
    modifier: Modifier = Modifier
) {
    MapLibreTerritoryMap(
        cells = cells,
        paintedCells = paintedCells,
        historyPoints = historyPoints,
        clusterPoints = clusterPoints,
        selectedRoutes = selectedRoutes,
        memoRoutes = memoRoutes,
        frequentRouteSegments = frequentRouteSegments,
        neighborhoods = neighborhoods,
        onNeighborhoodClick = onNeighborhoodClick,
        staySuggestions = staySuggestions,
        onStaySuggestionClick = onStaySuggestionClick,
        roadSegments = roadSegments,
        routeOnly = routeOnly,
        currentPosition = currentPosition,
        hasAccurateLocation = hasAccurateLocation,
        bearingDegrees = bearingDegrees,
        onHistoryPointClick = onHistoryPointClick,
        onTerritoryClick = onTerritoryClick,
        controller = controller,
        debugCells = MapLibrePrototypeConfig.DEBUG_TERRITORY_MAP,
        selectedPointIds = selectedPointIds,
        realtimeRoutePoints = realtimeRoutePoints,
        realtimeColor = realtimeColor,
        useMinimalBaseStyle = useMinimalBaseStyle,
        editableRouteId = editableRouteId,
        selectedRouteCoordinate = selectedRouteCoordinate,
        onRoutePositionClick = onRoutePositionClick,
        onRouteMemoClick = onRouteMemoClick,
        onMapBackgroundClick = onMapBackgroundClick,
        overviewRoutePoints = overviewRoutePoints,
        styleUri = styleUri,
        modifier = modifier
    )
}

@Composable
private fun MapLibreTerritoryMap(
    cells: List<MapCell>,
    paintedCells: List<PaintedMapCell>,
    historyPoints: List<MapLibreHistoryPoint>,
    clusterPoints: List<MapLibreHistoryPoint>,
    selectedRoutes: List<SelectedHistoryRoute>,
    memoRoutes: List<SelectedHistoryRoute> = selectedRoutes,
    frequentRouteSegments: List<DensityRoadSegment> = emptyList(),
    neighborhoods: List<Neighborhood> = emptyList(),
    onNeighborhoodClick: (String) -> Unit = {},
    staySuggestions: List<StayPlaceGroup> = emptyList(),
    onStaySuggestionClick: (String) -> Unit = {},
    roadSegments: List<MapLibreRoadSegment>,
    routeOnly: Boolean,
    currentPosition: com.google.android.gms.maps.model.LatLng,
    hasAccurateLocation: Boolean,
    bearingDegrees: Float,
    onHistoryPointClick: (String) -> Unit,
    onTerritoryClick: (String) -> Unit,
    controller: MapLibrePrototypeController,
    debugCells: Boolean,
    selectedPointIds: Set<String> = emptySet(),
    realtimeRoutePoints: List<com.google.android.gms.maps.model.LatLng> = emptyList(),
    realtimeColor: Int = 0xFFFF8000.toInt(),
    useMinimalBaseStyle: Boolean = true,
    editableRouteId: String? = null,
    selectedRouteCoordinate: com.google.android.gms.maps.model.LatLng? = null,
    onRoutePositionClick: ((String, com.google.android.gms.maps.model.LatLng) -> Unit)? = null,
    onRouteMemoClick: ((String, String) -> Unit)? = null,
    onMapBackgroundClick: (() -> Unit)? = null,
    overviewRoutePoints: List<com.google.android.gms.maps.model.LatLng> = emptyList(),
    styleUri: String = MapLibrePrototypeConfig.STYLE.styleUri,
    modifier: Modifier = Modifier
) {
    val currentOverview by rememberUpdatedState(overviewRoutePoints)
    val context = LocalContext.current
    val currentNeighborhoods by rememberUpdatedState(neighborhoods)
    val currentOnNeighborhoodClick by rememberUpdatedState(onNeighborhoodClick)
    val currentStaySuggestions by rememberUpdatedState(staySuggestions)
    val currentOnStaySuggestionClick by rememberUpdatedState(onStaySuggestionClick)
    val routeMarkerColor = MaterialTheme.colorScheme.primary.toArgb()
    val routeMarkerContentColor = MaterialTheme.colorScheme.onPrimary.toArgb()
    val frequentRouteFeatures = remember(frequentRouteSegments) {
        DensityRoadGeoJsonMapper.toGeoJson(frequentRouteSegments)
    }
    val currentFrequentRouteFeatures by rememberUpdatedState(frequentRouteFeatures)
    val features = remember(cells, paintedCells, debugCells) {
        TerritoryGeoJsonMapper.paintedCellsToGeoJson(cells, paintedCells, debugCells)
    }
    val routeFeatures = remember(selectedRoutes) { SelectedHistoryRoutes.toGeoJson(selectedRoutes) }
    val memoFeatures = remember(memoRoutes) { routeMemosToGeoJson(memoRoutes) }
    val coordinateFeatures = remember(selectedRouteCoordinate) { routeCoordinateToGeoJson(selectedRouteCoordinate) }
    val roadSegmentFeatures = remember(roadSegments) { MapLibreRoadSegments.toGeoJson(roadSegments) }
    val realtimeFeatures = remember(realtimeRoutePoints, realtimeColor) {
        val pts = realtimeRoutePoints.filter {
            it.latitude.isFinite() && it.longitude.isFinite() &&
                it.latitude in -85.0..85.0 && it.longitude in -180.0..180.0
        }
        if (pts.size >= 2) {
            val coords = com.example.chatagent.platform.map.route.RoutePathSmoother
                .smoothForDisplay(pts)
                .map { Point.fromLngLat(it.longitude, it.latitude) }
            val lineString = LineString.fromLngLats(coords)
            val feature = Feature.fromGeometry(lineString).apply {
                addStringProperty("kind", "route")
                addStringProperty("routeColor", String.format("#%06X", 0xFFFFFF and realtimeColor))
            }
            FeatureCollection.fromFeatures(listOf(feature))
        } else {
            FeatureCollection.fromFeatures(emptyList())
        }
    }
    val featureJson = remember(features) { features.toJson() }
    val historyPointFeatures = remember(historyPoints, selectedPointIds) {
        MapLibrePointGeoJsonMapper.historyPointsToGeoJson(historyPoints, selectedPointIds)
    }
    val nearFeatures = remember(clusterPoints) { HistoryDistanceClusters.build(clusterPoints, 200.0) }
    val farFeatures = remember(clusterPoints) { HistoryDistanceClusters.build(clusterPoints, 2000.0) }
    val wideFeatures = remember(clusterPoints) { HistoryDistanceClusters.build(clusterPoints, 5000.0) }
    val currentLocationFeatures = remember(currentPosition, hasAccurateLocation) {
        MapLibrePointGeoJsonMapper.currentLocationToGeoJson(currentPosition.takeIf { hasAccurateLocation })
    }
    val rasterGradient = remember(cells, paintedCells) {
        TerritoryRasterGradientRenderer.render(cells, paintedCells)
    }
    val contentSignature = remember(frequentRouteFeatures, routeMarkerColor, routeMarkerContentColor, featureJson, historyPointFeatures, currentLocationFeatures, nearFeatures, farFeatures, wideFeatures, routeFeatures, memoFeatures, coordinateFeatures, roadSegmentFeatures, realtimeFeatures, selectedPointIds, routeOnly) {
        frequentRouteFeatures.toJson().hashCode() + 31 * (31 * featureJson.hashCode() + historyPointFeatures.toJson().hashCode()) +
            currentLocationFeatures.toJson().hashCode() + nearFeatures.toJson().hashCode() + farFeatures.toJson().hashCode() + wideFeatures.toJson().hashCode() + routeFeatures.toJson().hashCode() + memoFeatures.toJson().hashCode() + routeMarkerColor + routeMarkerContentColor + coordinateFeatures.toJson().hashCode() + roadSegmentFeatures.toJson().hashCode() + realtimeFeatures.toJson().hashCode() + selectedPointIds.hashCode() + routeOnly.hashCode()
    }
    val pawBitmap = remember(context) {
        context.assets.open("icons/paw.png").use { checkNotNull(BitmapFactory.decodeStream(it)) }
    }
    val state = remember { MapLibreTerritoryState() }.apply {
        this.cells = cells
        this.paintedCells = paintedCells
        this.currentPosition = currentPosition
        this.hasAccurateLocation = hasAccurateLocation
        // Refresh starts in the same north-up orientation as the current-location button.
        this.bearingDegrees = MapLibrePrototypeConfig.INITIAL_BEARING.toFloat()
        this.onHistoryPointClick = onHistoryPointClick
        this.onTerritoryClick = onTerritoryClick
        this.editableRouteId = editableRouteId
        this.onRoutePositionClick = onRoutePositionClick
        this.onRouteMemoClick = onRouteMemoClick
        this.onMapBackgroundClick = onMapBackgroundClick
        if (markerBitmap == null) {
            markerBitmap = context.assets.open("icons/pointMarker.png").use(BitmapFactory::decodeStream)
            shadowBitmap = context.assets.open("icons/shadow.png").use(BitmapFactory::decodeStream)
        }
        layerContent = TerritoryMapLayerContent(
            features = features,
            historyPointFeatures = historyPointFeatures,
            currentLocationFeatures = currentLocationFeatures,
            rasterGradient = rasterGradient,
            historyPoints = historyPoints,
            selectedPointIds = selectedPointIds,
            nearFeatures = nearFeatures,
            farFeatures = farFeatures,
            routeFeatures = routeFeatures,
            routeMemoFeatures = memoFeatures,
            routeCoordinateFeatures = coordinateFeatures,
            roadSegmentFeatures = roadSegmentFeatures,
            realtimeRouteFeatures = realtimeFeatures,
            routeOnly = routeOnly,
            wideFeatures = wideFeatures,
            displayDensity = context.resources.displayMetrics.density,
            markerBitmap = markerBitmap,
            pawBitmap = pawBitmap,
            routeMarkerColor = routeMarkerColor,
            routeMarkerContentColor = routeMarkerContentColor,
        )
        featureSignature = contentSignature
        val cellsById = cells.associateBy { it.id }
        cameraTarget = paintedCells.firstNotNullOfOrNull { cellsById[it.cellId]?.center }
            ?: MapLibrePrototypeConfig.TEST_MAP_CENTER
    }
    val mapView = remember(context) {
        MapLibre.getInstance(context)
        MapView(context).apply { onCreate(null) }
    }

    fun fitOverview(map: org.maplibre.android.maps.MapLibreMap) {
        val points = currentOverview.filter {
            it.latitude.isFinite() && it.longitude.isFinite() &&
                it.latitude in -85.0..85.0 && it.longitude in -180.0..180.0
        }
        if (points.isEmpty()) return
        mapView.doOnLayout {
            map.cameraPosition = CameraPosition.Builder()
                .target(LatLng(points.first().latitude, points.first().longitude))
                .zoom(16.0).tilt(0.0).bearing(0.0).build()
            if (points.distinct().size > 1) {
                val bounds = org.maplibre.android.geometry.LatLngBounds.Builder()
                    .includes(points.map { LatLng(it.latitude, it.longitude) }).build()
                map.moveCamera(org.maplibre.android.camera.CameraUpdateFactory.newLatLngBounds(
                    bounds, (28 * context.resources.displayMetrics.density).toInt()))
            }
        }
    }

    LaunchedEffect(mapView, overviewRoutePoints) {
        mapView.getMapAsync { map -> map.getStyle { fitOverview(map) } }
    }

    LaunchedEffect(mapView, staySuggestions, routeMarkerColor) {
        mapView.getMapAsync { map ->
            map.getStyle { style ->
                updateStaySuggestionLayer(style, currentStaySuggestions, pawBitmap,
                    context.resources.displayMetrics.density, routeMarkerColor)
            }
        }
    }

    LaunchedEffect(mapView, neighborhoods, routeMarkerColor) {
        mapView.getMapAsync { map -> map.getStyle { style ->
            updateNeighborhoodLayer(style, currentNeighborhoods,
                context.resources.displayMetrics.density, routeMarkerColor)
        } }
    }

    BindMapLibreLifecycle(mapView, controller)

    AndroidView(
        factory = {
            mapView.apply {
                getMapAsync { map ->
                    controller.attach(map, mapView)
                    map.uiSettings.isLogoEnabled = false
                    map.uiSettings.isAttributionEnabled = true
                    // Match the Google Maps screen: two-finger vertical drag changes
                    // the camera pitch and two-finger rotation changes its bearing.
                    map.uiSettings.setTiltGesturesEnabled(true)
                    map.uiSettings.setRotateGesturesEnabled(true)
                    map.uiSettings.setZoomGesturesEnabled(true)
                    controller.routeTapHandler = { x, y ->
                        val screenPoint = android.graphics.PointF(x, y)
                        handleNeighborhoodTap(map, screenPoint, currentOnNeighborhoodClick) ||
                        handleStaySuggestionTap(map, screenPoint, currentOnStaySuggestionClick) ||
                        handleHistoryPointTap(map, screenPoint, HISTORY_POINT_LAYER_ID, state.onHistoryPointClick) ||
                        handleRouteAnnotationTap(map, screenPoint,
                            state.layerContent.routeFeatures.features().orEmpty() +
                                currentFrequentRouteFeatures.features().orEmpty(), state.editableRouteId,
                            state.layerContent.displayDensity, state.onRoutePositionClick, state.onRouteMemoClick)
                    }
                    map.addOnMapClickListener { clicked ->
                        val screenPoint = map.projection.toScreenLocation(clicked)
                        if (controller.handleRouteTap(screenPoint.x, screenPoint.y)) return@addOnMapClickListener true
                        val clusterFeature = map.queryRenderedFeatures(
                            screenPoint, HISTORY_CLUSTER_LAYER_ID, HISTORY_AGGREGATE_LAYER_ID, WIDE_LAYER_ID
                        ).firstOrNull()
                        if (clusterFeature != null) {
                            val point = clusterFeature.geometry() as? org.maplibre.geojson.Point
                            if (point != null) controller.moveTo(
                                com.google.android.gms.maps.model.LatLng(point.latitude(), point.longitude()),
                                zoom = when {
                                    map.cameraPosition.zoom < 13.0 -> 13.0
                                    map.cameraPosition.zoom < 14.0 -> 14.0
                                    else -> 15.0
                                }
                            )
                            return@addOnMapClickListener true
                        }
                        // ✨ 색칠된 영역(Territory) 탭 감지!
                        val clickedLatLng = com.google.android.gms.maps.model.LatLng(clicked.latitude, clicked.longitude)
                        val tappedHistoryId = TerritoryHitTester.findTappedHistoryId(
                            clickPoint = clickedLatLng,
                            cells = state.cells,
                            paintedCells = state.paintedCells
                        )
                        if (tappedHistoryId != null) {
                            state.onTerritoryClick(tappedHistoryId)
                            return@addOnMapClickListener true
                        }

                        state.onMapBackgroundClick?.invoke()
                        false
                    }
                    map.setStyle(Style.Builder().fromUri(styleUri)) { style ->
                        if (useMinimalBaseStyle) {
                            MapLibreMinimalStyle.apply(style)
                        }
                        state.shadowBitmap?.let { style.addImage(HISTORY_POINT_SHADOW_IMAGE_ID, it) }
                        installOrUpdateMapLayers(style, state.layerContent, debugCells, AppFonts.typeface(context, bold = true))
                        updateFrequentRouteLayer(style, currentFrequentRouteFeatures)
                        updateNeighborhoodLayer(style, currentNeighborhoods,
                            context.resources.displayMetrics.density, routeMarkerColor)
                        updateStaySuggestionLayer(style, currentStaySuggestions, pawBitmap,
                            context.resources.displayMetrics.density, routeMarkerColor)
                        tag = state.featureSignature
                        map.cameraPosition = CameraPosition.Builder()
                            .target(
                                (state.currentPosition.takeIf { state.hasAccurateLocation } ?: state.cameraTarget)
                                    .let { LatLng(it.latitude, it.longitude) }
                            )
                            .zoom(MapLibrePrototypeConfig.INITIAL_ZOOM)
                            .tilt(MapLibrePrototypeConfig.CAMERA_TILT)
                            .bearing(MapLibrePrototypeConfig.INITIAL_BEARING)
                            .build()
                        fitOverview(map)
                        state.hasCenteredOnCurrentLocation = state.hasAccurateLocation
                    }
                }
            }
        },
        update = { view ->
            // Capture the Compose input, not only the remembered mutable holder:
            // otherwise selection changes can leave this update lambda unchanged.
            if (view.tag != contentSignature) {
                view.getMapAsync { map ->
                    map.getStyle { style ->
                        installOrUpdateMapLayers(style, state.layerContent, debugCells, AppFonts.typeface(context, bold = true))
                        updateFrequentRouteLayer(style, currentFrequentRouteFeatures)
                        updateNeighborhoodLayer(style, currentNeighborhoods,
                            context.resources.displayMetrics.density, routeMarkerColor)
                        updateStaySuggestionLayer(style, currentStaySuggestions, pawBitmap,
                            context.resources.displayMetrics.density, routeMarkerColor)
                        view.tag = state.featureSignature
                        if (state.hasAccurateLocation && !state.hasCenteredOnCurrentLocation) {
                            state.currentPosition?.let { position ->
                                controller.moveTo(
                                    position = position,
                                    zoom = MapLibrePrototypeConfig.INITIAL_ZOOM,
                                    bearing = state.bearingDegrees,
                                    durationMs = 700
                                )
                                state.hasCenteredOnCurrentLocation = true
                            }
                        }
                    }
                }
            }
        },
        modifier = modifier.fillMaxSize()
    )
}

/** Latest Compose input for asynchronous map callbacks, plus one-time camera and asset state. */
private class MapLibreTerritoryState {
    lateinit var layerContent: TerritoryMapLayerContent
    var cells: List<MapCell> = emptyList()
    var paintedCells: List<PaintedMapCell> = emptyList()
    var featureSignature: Int = 0
    var cameraTarget: com.google.android.gms.maps.model.LatLng = MapLibrePrototypeConfig.TEST_MAP_CENTER
    var currentPosition: com.google.android.gms.maps.model.LatLng? = null
    var hasAccurateLocation: Boolean = false
    var bearingDegrees: Float = MapLibrePrototypeConfig.INITIAL_BEARING.toFloat()
    var hasCenteredOnCurrentLocation: Boolean = false
    var onHistoryPointClick: (String) -> Unit = {}
    var onTerritoryClick: (String) -> Unit = {}
    var editableRouteId: String? = null
    var onRoutePositionClick: ((String, com.google.android.gms.maps.model.LatLng) -> Unit)? = null
    var onRouteMemoClick: ((String, String) -> Unit)? = null
    var onMapBackgroundClick: (() -> Unit)? = null
    var markerBitmap: Bitmap? = null
    var shadowBitmap: Bitmap? = null
}
