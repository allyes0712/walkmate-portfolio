package com.example.chatagent.platform.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

object LocationCaptureHelper {

    private const val LEGACY_DEFAULT_LATITUDE = 37.4979
    private const val LEGACY_DEFAULT_LONGITUDE = 127.0276
    private const val LEGACY_DEFAULT_RADIUS_METERS = 5.0
    private const val DETACHED_SEED_DISTANCE_METERS = 1_000.0

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(context: Context): Location? {
        if (!hasLocationPermission(context)) return null

        val fusedClient = LocationServices.getFusedLocationProviderClient(context)
        val cts = CancellationTokenSource()

        return try {
            // 1. 최신 고정밀 위치 요청 (3.5초 타임아웃)
            val currentLoc = withTimeoutOrNull(3500L) {
                suspendCancellableCoroutine { cont ->
                    fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                        .addOnSuccessListener { loc ->
                            if (cont.isActive) cont.resume(loc)
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume(null)
                        }
                        .addOnCanceledListener {
                            if (cont.isActive) cont.resume(null)
                        }
                }
            }
            if (currentLoc != null) return currentLoc

            // 2. 캐시된 마지막 위치 확인
            val lastLoc = suspendCancellableCoroutine<Location?> { cont ->
                fusedClient.lastLocation
                    .addOnSuccessListener { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
            if (lastLoc != null) return lastLoc

            // 3. LocationManager 폴백
            val locManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            val gpsLoc = locManager?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            val netLoc = locManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            gpsLoc ?: netLoc
        } catch (e: Exception) {
            null
        } finally {
            cts.cancel()
        }
    }

    suspend fun getAddress(context: Context, latitude: Double, longitude: Double): String =
        getAddressOrNull(context, latitude, longitude)
            ?: String.format(Locale.KOREA, "위도 %.4f, 경도 %.4f", latitude, longitude)

    /** Persistent enrichment must distinguish a resolved address from a UI coordinate fallback. */
    suspend fun getAddressOrNull(context: Context, latitude: Double, longitude: Double): String? = withContext(Dispatchers.IO) {
        try {
            if (!Geocoder.isPresent()) return@withContext null
            val geocoder = Geocoder(context, Locale.KOREA)
            withTimeoutOrNull(10_000L) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine<String?> { cont ->
                        geocoder.getFromLocation(latitude, longitude, 1, object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) {
                                val addr = addresses.firstOrNull()?.let(::formatAddress)?.takeIf(String::isNotBlank)
                                if (cont.isActive) cont.resume(addr)
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(null)
                            }
                        })
                    }
                } else {
                    @Suppress("DEPRECATION")
                    val list = geocoder.getFromLocation(latitude, longitude, 1)
                    list?.firstOrNull()?.let(::formatAddress)?.takeIf(String::isNotBlank)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            null
        }
    }

    private fun formatAddress(address: Address): String {
        val full = address.getAddressLine(0) ?: ""
        val clean = full.replaceFirst(Regex("^대한민국\\s*"), "").trim()
        return if (clean.isNotBlank()) clean else "${address.locality ?: ""} ${address.thoroughfare ?: ""}".trim()
    }

    /**
     * 산책 이동 경로(routePoints)의 실제 누적 이동 거리 기준 정중앙(50%) 좌표를 산출합니다.
     */
    fun calculateRouteMidpoint(routePoints: List<LatLng>): LatLng? {
        if (routePoints.isEmpty()) return null
        if (routePoints.size == 1) return routePoints.first()
        if (routePoints.size == 2) {
            return LatLng(
                (routePoints[0].latitude + routePoints[1].latitude) / 2.0,
                (routePoints[0].longitude + routePoints[1].longitude) / 2.0
            )
        }

        val distances = DoubleArray(routePoints.size - 1)
        var totalDistance = 0.0
        val distBuffer = FloatArray(1)

        for (i in 0 until routePoints.size - 1) {
            val p1 = routePoints[i]
            val p2 = routePoints[i + 1]
            try {
                Location.distanceBetween(
                    p1.latitude, p1.longitude,
                    p2.latitude, p2.longitude,
                    distBuffer
                )
                distances[i] = distBuffer[0].toDouble()
            } catch (_: Exception) {
                val dLat = (p2.latitude - p1.latitude) * 111000.0
                val dLng = (p2.longitude - p1.longitude) * 111000.0 * Math.cos(Math.toRadians(p1.latitude))
                distances[i] = Math.hypot(dLat, dLng)
            }
            totalDistance += distances[i]
        }

        if (totalDistance <= 0.0) return routePoints[routePoints.size / 2]

        val targetHalf = totalDistance / 2.0
        var accumulated = 0.0

        for (i in distances.indices) {
            val segDist = distances[i]
            if (accumulated + segDist >= targetHalf) {
                val remain = targetHalf - accumulated
                val ratio = if (segDist > 0.0) (remain / segDist).coerceIn(0.0, 1.0) else 0.0
                val p1 = routePoints[i]
                val p2 = routePoints[i + 1]
                return LatLng(
                    p1.latitude + ratio * (p2.latitude - p1.latitude),
                    p1.longitude + ratio * (p2.longitude - p1.longitude)
                )
            }
            accumulated += segDist
        }

        return routePoints[routePoints.size / 2]
    }

    /**
     * 위치 수신 전 산책을 시작한 구버전에서 경로 맨 앞에 저장된 기본 좌표만 제거한다.
     * 기본 좌표 근처의 정상 산책은 유지하고, 다음 점이 1km 이상 떨어진 명백한 seed 오염만 정리한다.
     */
    fun removeDetachedLegacyDefaultSeed(routePoints: List<LatLng>): List<LatLng> {
        if (routePoints.size < 2) return routePoints
        val legacyDefault = LatLng(LEGACY_DEFAULT_LATITUDE, LEGACY_DEFAULT_LONGITUDE)
        val seedCount = routePoints.indexOfFirst { point ->
            computeDistanceMeters(
                legacyDefault.latitude,
                legacyDefault.longitude,
                point.latitude,
                point.longitude
            ) > LEGACY_DEFAULT_RADIUS_METERS
        }.let { if (it == -1) routePoints.size else it }
        if (seedCount == 0 || seedCount >= routePoints.size) return routePoints

        val firstActual = routePoints[seedCount]
        val detachedDistance = computeDistanceMeters(
            legacyDefault.latitude,
            legacyDefault.longitude,
            firstActual.latitude,
            firstActual.longitude
        )
        return if (detachedDistance >= DETACHED_SEED_DISTANCE_METERS) {
            routePoints.drop(seedCount)
        } else {
            routePoints
        }
    }

    /**
     * 두 좌표 간의 실제 거리(미터)를 계산합니다 (JVM 단위 테스트에서도 동작하도록 Fallback 지원).
     */
    fun computeDistanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val distBuffer = FloatArray(1)
        return try {
            Location.distanceBetween(lat1, lon1, lat2, lon2, distBuffer)
            distBuffer[0].toDouble()
        } catch (_: Exception) {
            val dLat = (lat2 - lat1) * 111000.0
            val dLng = (lon2 - lon1) * 111000.0 * Math.cos(Math.toRadians(lat1))
            Math.hypot(dLat, dLng)
        }
    }
}
