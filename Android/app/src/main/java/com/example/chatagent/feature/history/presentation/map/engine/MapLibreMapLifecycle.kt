package com.example.chatagent.feature.history.presentation.map.engine

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.maps.MapView

/** Connects a remembered MapView to its Compose owner and destroys it on disposal. */
@Composable
internal fun BindMapLibreLifecycle(mapView: MapView, controller: MapLibrePrototypeController) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            controller.map = null
            controller.routeTapHandler = null
            controller.mapView = null
            lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }
}
