package com.example.chatagent.platform.location

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import com.example.chatagent.feature.history.data.alias.LocationAliasNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

data class ResolvedLocationAlias(
    val text: String,
    val normalizedText: String,
    val type: String,
    val rank: Int
)

/** Extracts multiple searchable address components for one stable route cell. */
object LocationAliasGeocoder {
    suspend fun resolve(
        context: Context,
        latitude: Double,
        longitude: Double,
        maxResults: Int = 5
    ): List<ResolvedLocationAlias> = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext emptyList()
        val geocoder = Geocoder(context.applicationContext, Locale.KOREA)
        val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { continuation ->
                geocoder.getFromLocation(latitude, longitude, maxResults, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (continuation.isActive) continuation.resume(addresses.toList())
                    }

                    override fun onError(errorMessage: String?) {
                        if (continuation.isActive) continuation.resume(emptyList())
                    }
                })
            }
        } else {
            @Suppress("DEPRECATION")
            geocoder.getFromLocation(latitude, longitude, maxResults).orEmpty()
        }
        aliases(addresses)
    }

    internal fun aliases(addresses: List<Address>): List<ResolvedLocationAlias> {
        val result = linkedMapOf<Pair<String, String>, ResolvedLocationAlias>()
        fun add(text: String?, type: String, rank: Int) {
            val clean = text.orEmpty().replaceFirst(Regex("^대한민국\\s*"), "").trim()
            val normalized = LocationAliasNormalizer.normalize(clean)
            if (clean.length < 2 || normalized.length < 2) return
            val key = type to normalized
            val current = result[key]
            if (current == null || rank < current.rank) {
                result[key] = ResolvedLocationAlias(clean, normalized, type, rank)
            }
        }
        addresses.forEachIndexed { addressRank, address ->
            val base = addressRank * 20
            add(address.getAddressLine(0), "FULL_ADDRESS", base)
            add(address.featureName, "FEATURE", base + 1)
            add(address.premises, "PREMISES", base + 2)
            add(listOfNotNull(address.thoroughfare, address.subThoroughfare).joinToString(" "), "ROAD_ADDRESS", base + 3)
            add(address.thoroughfare, "ROAD", base + 4)
            add(address.subLocality, "NEIGHBORHOOD", base + 5)
            add(address.locality, "LOCALITY", base + 6)
            add(address.subAdminArea, "DISTRICT", base + 7)
            add(address.adminArea, "REGION", base + 8)
        }
        return result.values.sortedWith(compareBy(ResolvedLocationAlias::rank, ResolvedLocationAlias::type, ResolvedLocationAlias::text))
    }
}
