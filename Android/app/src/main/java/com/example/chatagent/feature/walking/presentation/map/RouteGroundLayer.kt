package com.example.chatagent.feature.walking.presentation.map

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.example.chatagent.designsystem.components.FilamentView
import com.example.chatagent.platform.map.engine.MapLibreCameraSnapshot
import com.example.chatagent.platform.rendering3d.scene.RouteGroundScene

/** Filament ground rendered below the transparent route-only MapLibre surface. */
@Composable
internal fun RouteGroundLayer(
    mapCameraProvider: () -> MapLibreCameraSnapshot?,
    modifier: Modifier = Modifier
) {
    val scene = remember { RouteGroundScene() }

    FilamentView(
        modifier = modifier.fillMaxSize(),
        enableTouch = false,
        onPreRender = { _, _ ->
            mapCameraProvider()?.let { camera ->
                scene.setMapCamera(
                    camera.zoom,
                    camera.bearing,
                    camera.tilt
                )
            }
        },
        sceneFactory = { scene }
    )
}
