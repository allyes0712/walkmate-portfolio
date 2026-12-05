package com.example.chatagent.feature.walking

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.zIndex
import com.example.chatagent.designsystem.components.FilamentView
import com.example.chatagent.feature.history.presentation.map.engine.*
import com.example.chatagent.feature.walking.presentation.RouteCoordinateAddButton
import com.example.chatagent.feature.walking.presentation.RouteMemoBottomSheet
import com.example.chatagent.feature.walking.presentation.RouteMemoEditorTarget
import com.example.chatagent.platform.map.route.SelectedHistoryRoute
import com.example.chatagent.platform.rendering3d.engine.FilamentContext
import com.example.chatagent.platform.rendering3d.engine.Scene3D
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class RouteMapTouchTest {
    @get:Rule val compose = createComposeRule()

    @Test fun routeTapOnNativeMapSelectsCoordinate() = checkRouteTap(withOverlay = false)
    @Test fun routeTapThroughTransparent3dOverlaySelectsCoordinate() = checkRouteTap(withOverlay = true)

    @Test fun territoryRouteTapSelectsCoordinateAndShowsAddButton() = checkRouteTap(withOverlay = true, territory = true)
    @Test fun routeTapCapturedBy3dObjectStillSelectsCoordinate() = checkRouteTap(withOverlay = true, capturesTap = true)

    private fun checkRouteTap(withOverlay: Boolean, territory: Boolean = false, capturesTap: Boolean = false) {
        compose.runOnUiThread { com.google.android.filament.Filament.init(); com.google.android.filament.gltfio.Gltfio.init() }
        lateinit var controller: MapLibrePrototypeController
        var selection by mutableStateOf<RouteMemoEditorTarget?>(null)
        var editor by mutableStateOf<RouteMemoEditorTarget?>(null)
        val midpoint = LatLng(37.5, 127.0)
        val route = listOf(LatLng(37.5, 126.999), LatLng(37.5, 127.001))
        compose.setContent {
            MaterialTheme {
                controller = rememberMapLibrePrototypeController()
                Box(Modifier.fillMaxSize().testTag("route-map-screen")) {
                    if (territory) {
                        MapLibrePrototypeScreen(
                            cells = emptyList(), paintedCells = emptyList(),
                            selectedRoutes = listOf(SelectedHistoryRoute("walk", route, android.graphics.Color.RED)),
                            editableRouteId = "walk", selectedRouteCoordinate = selection?.position,
                            currentPosition = midpoint, hasAccurateLocation = true, bearingDegrees = 0f,
                            historyPoints = emptyList(), clusterPoints = emptyList(),
                            onHistoryPointClick = {}, controller = controller,
                            onRoutePositionClick = { id, position -> selection = RouteMemoEditorTarget(id, position) },
                            styleUri = "asset://maps/route-touch-test.json",
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                    MapLibreRoadMapView(
                        selectedRoutes = listOf(SelectedHistoryRoute("walk", route, android.graphics.Color.RED)),
                        editableRouteId = "walk",
                        overviewRoutePoints = route,
                        selectedRouteCoordinate = selection?.position,
                        currentPosition = midpoint, hasAccurateLocation = false,
                        historyPoints = emptyList(), clusterPoints = emptyList(),
                        onHistoryPointClick = {}, controller = controller,
                        onRoutePositionClick = { id, position -> selection = RouteMemoEditorTarget(id, position) },
                        showRoads = false, showTerritory = false, showMarkers = false, showClusters = false,
                        styleUri = "asset://maps/route-touch-test.json",
                        modifier = Modifier.fillMaxSize()
                    )
                    }
                    if (withOverlay) FilamentView(
                        modifier = Modifier.fillMaxSize().zIndex(1f),
                        mapViewProvider = { controller.mapView },
                        hitTest = { _, _ -> capturesTap },
                        onTap = { x, y -> controller.handleRouteTap(x, y) },
                        sceneFactory = { EmptyScene() }
                    )
                    RouteCoordinateAddButton(selection) { editor = it }
                }
                editor?.let { RouteMemoBottomSheet(it, false, { editor = null }, {}, {}) }
            }
        }
        compose.waitUntil(15_000) {
            var ready = false
            compose.runOnIdle { ready = controller.map?.style?.isFullyLoaded == true && (controller.mapView?.width ?: 0) > 0 }
            ready
        }
        var tap = Offset.Zero
        compose.runOnIdle {
            val point = controller.toScreenLocation(midpoint)!!
            tap = Offset(point.x, point.y)
        }
        compose.onNodeWithTag("route-map-screen").performTouchInput { click(tap) }
        compose.waitUntil(5_000) { selection != null }
        compose.runOnIdle {
            assertEquals("walk", selection!!.recordId)
            assertEquals(midpoint.latitude, selection!!.position.latitude, 0.00001)
            assertEquals(midpoint.longitude, selection!!.position.longitude, 0.00001)
        }
        compose.onNodeWithContentDescription("선택한 경로 좌표에 메모 추가").assertIsDisplayed().performClick()
        compose.onNodeWithText("발자국 위치 메모").assertIsDisplayed()
    }
}

private class EmptyScene : Scene3D {
    override fun setup(context: Context, ctx: FilamentContext) {}
    override fun update(deltaSeconds: Float) {}
    override fun release() {}
    override fun onResize(width: Int, height: Int) {}
}
