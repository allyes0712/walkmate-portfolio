package com.example.chatagent.feature.walking.presentation

import android.Manifest
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.chatagent.platform.location.LocationCaptureHelper
import com.example.chatagent.platform.weather.CurrentWeatherLoader
import com.example.chatagent.platform.weather.WeatherInfo
import com.example.chatagent.platform.weather.currentWeatherLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

internal class WalkingWeatherState {
    var weather by mutableStateOf<WeatherInfo?>(null)
        internal set
    var isLoading by mutableStateOf(false)
        internal set
    var statusMessage by mutableStateOf("위치 확인 중")
        internal set
    internal var refreshAction: () -> Unit = {}

    val displayText: String
        get() = weather?.let { "${it.condition} ${String.format(Locale.KOREA, "%.1f°C", it.temperature)}" }
            ?: statusMessage

    fun refresh() = refreshAction()
}

/** Home and walking use fresh device fixes independently of route recording or simulation. */
@Composable
internal fun rememberWalkingWeatherState(
    requestLocationPermission: Boolean = false,
    requestPermissionOnEntry: Boolean = true
): WalkingWeatherState {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state = remember { WalkingWeatherState() }
    val loader = remember { CurrentWeatherLoader() }
    val refreshes = remember { Channel<Unit>(Channel.CONFLATED) }
    var requestedPermission by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshes.trySend(Unit) }

    fun requestPermission() {
        requestedPermission = true
        permissionLauncher.launch(arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ))
    }

    state.refreshAction = {
        if (requestLocationPermission && !LocationCaptureHelper.hasLocationPermission(context)) {
            requestPermission()
        } else {
            refreshes.trySend(Unit)
        }
    }

    LaunchedEffect(requestLocationPermission, requestPermissionOnEntry) {
        if (requestLocationPermission && requestPermissionOnEntry && !requestedPermission &&
            !LocationCaptureHelper.hasLocationPermission(context)
        ) requestPermission()
    }

    LaunchedEffect(context, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var force = true
            state.weather = null
            try {
                while (true) {
                    if (!LocationCaptureHelper.hasLocationPermission(context)) {
                        loader.clear()
                        state.weather = null
                        state.statusMessage = "위치 권한 필요"
                    } else {
                        state.isLoading = true
                        state.statusMessage = "위치 확인 중"
                        val position = currentWeatherLocation(context)
                        if (position == null) {
                            loader.clear()
                            state.weather = null
                            state.statusMessage = "위치 확인 불가"
                        } else {
                            state.statusMessage = "날씨 확인 중"
                            state.weather = withContext(Dispatchers.IO) {
                                loader.load(position, System.currentTimeMillis(), SystemClock.elapsedRealtime(), force)
                            }
                            state.statusMessage = if (state.weather == null) "날씨 조회 실패" else ""
                        }
                        state.isLoading = false
                    }
                    force = withTimeoutOrNull(CurrentWeatherLoader.LOCATION_INTERVAL_MILLIS) {
                        refreshes.receive()
                        true
                    } ?: false
                }
            } finally {
                state.isLoading = false
            }
        }
    }
    return state
}
