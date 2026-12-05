package com.example.chatagent.feature.chat.recommendation

import android.content.Context
import com.example.chatagent.platform.database.AppDatabaseProvider
import com.example.chatagent.platform.location.LocationCaptureHelper
import com.example.chatagent.platform.weather.WeatherLookupRequest
import com.example.chatagent.platform.weather.WeatherService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Current conditions are requested on demand; old cached GPS fixes are rejected. */
class RecommendationDataSource(private val context: Context) {
    suspend fun currentContext(): RecommendationContext {
        val fix = withTimeoutOrNull(6_000) { LocationCaptureHelper.getCurrentLocation(context) }
        val now = System.currentTimeMillis()
        val location = fix?.takeIf { now - it.time in 0..600_000 &&
            it.latitude.isFinite() && it.longitude.isFinite() &&
            it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0 }
        if (location == null) return RecommendationContext(now)
        val request = WeatherLookupRequest(now, location.latitude, location.longitude)
        val cached = WeatherService.recentWeather(request)
        if (cached != null) return RecommendationContext(cached.request.observedAtMillis,
            location.latitude, location.longitude, cached.weather.condition, cached.weather.temperature)
        val weather = try {
            withTimeoutOrNull(8_000) {
                WeatherService.fetchWeather(request)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }
        return RecommendationContext(now, location.latitude, location.longitude, weather?.condition, weather?.temperature)
    }

    suspend fun music(historyIds: List<String>): List<MusicObservation> = withContext(Dispatchers.IO) {
        val dao = AppDatabaseProvider.get(context).mediaAnalysisDao()
        val tracks = dao.findAllTracks().associateBy { it.id }
        val moods = mutableMapOf<String, Map<String, Double>>()
        historyIds.flatMap { id ->
            dao.findPlaybacksForHistory(id).filter { it.contextType == "WALK" && it.observedPlayCount > 0 }.mapNotNull { playback ->
                val track = tracks[playback.trackId] ?: return@mapNotNull null
                val scores = moods.getOrPut(track.id) {
                    dao.findAggregateScores(track.id).filter { it.scoreType == "MOOD" && it.averageScore.isFinite() }
                        .associate { it.label to it.averageScore.toDouble() }
                }
                MusicObservation(id, track.id, track.title, track.artist, playback.observedPlayCount, scores)
            }
        }
    }
}
