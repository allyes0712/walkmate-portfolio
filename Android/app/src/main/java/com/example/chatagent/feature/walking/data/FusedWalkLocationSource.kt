package com.example.chatagent.feature.walking.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.chatagent.feature.walking.domain.WalkLocationPolicy
import com.example.chatagent.feature.walking.domain.WalkLocationRecorder
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

/**
 * Owns the tracker's fused-location subscription and fresh one-shot request.
 * Calls and callbacks run on the main thread; [stop] releases both requests.
 */
internal class FusedWalkLocationSource(
    private val context: Context,
    private val onLocation: (WalkLocationRecorder.Sample) -> Unit
) {
    private val client = LocationServices.getFusedLocationProviderClient(context)
    private var isListening = false
    private var subscriptionGeneration = 0L
    private var currentRequest: CancellationTokenSource? = null
    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            if (isListening) result.lastLocation?.let(::deliver)
        }
    }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        if (!hasPermission()) return
        refresh()
        if (isListening) return

        val generation = ++subscriptionGeneration
        isListening = true
        try {
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2_000L)
                .setMinUpdateDistanceMeters(1f)
                .build()
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
                .addOnFailureListener { error ->
                    if (generation == subscriptionGeneration) isListening = false
                    Log.w(TAG, "Could not subscribe to location updates", error)
                }
        } catch (error: SecurityException) {
            isListening = false
            Log.w(TAG, "Location permission changed before subscription", error)
        }
    }

    /** Never seed an initial route from the provider's cached last location. */
    @SuppressLint("MissingPermission")
    fun refresh() {
        if (!hasPermission()) return
        currentRequest?.cancel()
        val cancellation = CancellationTokenSource().also { currentRequest = it }
        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setMaxUpdateAgeMillis(0L)
            .build()
        try {
            client.getCurrentLocation(request, cancellation.token)
                .addOnSuccessListener { location ->
                    if (currentRequest === cancellation) {
                        currentRequest = null
                        location?.let(::deliver)
                    }
                }
                .addOnFailureListener { error ->
                    if (currentRequest === cancellation) currentRequest = null
                    Log.w(TAG, "Could not request a fresh location", error)
                }
        } catch (error: SecurityException) {
            currentRequest = null
            Log.w(TAG, "Location permission changed before refresh", error)
        }
    }

    fun stop() {
        currentRequest?.cancel()
        currentRequest = null
        subscriptionGeneration++
        isListening = false
        try {
            client.removeLocationUpdates(callback)
        } catch (error: Exception) {
            Log.w(TAG, "Could not remove location updates", error)
        }
    }

    private fun deliver(location: Location) {
        onLocation(WalkLocationRecorder.Sample(
            fix = WalkLocationPolicy.Fix(
                latitude = location.latitude,
                longitude = location.longitude,
                accuracyMeters = if (location.hasAccuracy()) location.accuracy else Float.POSITIVE_INFINITY,
                elapsedMillis = location.elapsedRealtimeNanos / 1_000_000L,
                speedMps = location.speed.takeIf { location.hasSpeed() && it.isFinite() && it > 0f }
            ),
            recordedAtEpochMs = location.time,
            bearingDegrees = location.bearing.takeIf { location.hasBearing() },
            elapsedRealtimeNanos = location.elapsedRealtimeNanos
        ))
    }

    companion object {
        private const val TAG = "WalkLocationSource"

        /** Uses the same Android calculation as Location.bearingTo. */
        fun bearingBetween(previous: WalkLocationPolicy.Fix, current: WalkLocationPolicy.Fix): Float {
            val results = FloatArray(2)
            Location.distanceBetween(previous.latitude, previous.longitude, current.latitude, current.longitude, results)
            return results[1]
        }
    }
}
