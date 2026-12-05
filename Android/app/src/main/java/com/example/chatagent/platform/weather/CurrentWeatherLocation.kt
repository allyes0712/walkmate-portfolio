package com.example.chatagent.platform.weather

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.SystemClock
import com.example.chatagent.platform.location.LocationCaptureHelper
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** A bounded foreground request, with no stale last-known or default-coordinate fallback. */
@SuppressLint("MissingPermission")
internal suspend fun currentWeatherLocation(context: Context): WeatherPosition? {
    if (!LocationCaptureHelper.hasLocationPermission(context)) return null
    val cancellation = CancellationTokenSource()
    return try {
        val location = withTimeoutOrNull(10_000L) {
            suspendCancellableCoroutine<Location?> { continuation ->
                continuation.invokeOnCancellation { cancellation.cancel() }
                val request = CurrentLocationRequest.Builder()
                    .setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
                    .setMaxUpdateAgeMillis(CurrentWeatherLoader.LOCATION_INTERVAL_MILLIS)
                    .build()
                LocationServices.getFusedLocationProviderClient(context)
                    .getCurrentLocation(request, cancellation.token)
                    .addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
                    .addOnFailureListener { if (continuation.isActive) continuation.resume(null) }
                    .addOnCanceledListener { if (continuation.isActive) continuation.resume(null) }
            }
        } ?: return null
        val ageMillis = (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000L
        if (ageMillis !in 0..CurrentWeatherLoader.LOCATION_INTERVAL_MILLIS) return null
        WeatherPosition(location.latitude, location.longitude)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    } finally {
        cancellation.cancel()
    }
}
