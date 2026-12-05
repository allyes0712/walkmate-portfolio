package com.example.chatagent.capability.music.metadata.spotify

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

class SpotifyRepository(
    private val clientId: String,
    private val clientSecret: String
) {
    val isConfigured: Boolean
        get() = clientId.isNotBlank() && clientSecret.isNotBlank()

    private var cachedToken: String? = null
    private var tokenExpiresAtMs: Long = 0L

    suspend fun matchTrack(title: String, artist: String): SpotifyMatchResult? =
        withContext(Dispatchers.IO) {
            check(isConfigured) { "Spotify credentials are not configured" }
            val token = accessToken()
            val track = searchTrack(token, title, artist) ?: return@withContext null
            val featureResult = fetchAudioFeatures(token, track.id)
            SpotifyMatchResult(
                track = track,
                audioFeatures = featureResult.features,
                audioFeaturesStatus = if (featureResult.features != null) {
                    SpotifyAudioFeaturesStatus.AVAILABLE
                } else {
                    SpotifyAudioFeaturesStatus.UNAVAILABLE
                },
                audioFeaturesMessage = featureResult.message
            )
        }

    private fun accessToken(): String {
        val now = System.currentTimeMillis()
        cachedToken?.takeIf { now < tokenExpiresAtMs }?.let { return it }

        val credentials = Base64.encodeToString(
            "$clientId:$clientSecret".toByteArray(StandardCharsets.UTF_8),
            Base64.NO_WRAP
        )
        val response = request(
            url = "https://accounts.spotify.com/api/token",
            method = "POST",
            headers = mapOf(
                "Authorization" to "Basic $credentials",
                "Content-Type" to "application/x-www-form-urlencoded"
            ),
            body = "grant_type=client_credentials"
        )
        val json = JSONObject(response.body)
        val token = json.getString("access_token")
        val expiresInSeconds = json.optLong("expires_in", 3600L)
        cachedToken = token
        tokenExpiresAtMs = now + ((expiresInSeconds - 60L).coerceAtLeast(60L) * 1000L)
        return token
    }

    private fun searchTrack(
        token: String,
        requestedTitle: String,
        requestedArtist: String
    ): SpotifyTrackInfo? {
        val query = buildString {
            append("track:")
            append(requestedTitle)
            if (requestedArtist.isNotBlank()) {
                append(" artist:")
                append(requestedArtist)
            }
        }
        val encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val response = request(
            url = "https://api.spotify.com/v1/search?q=$encodedQuery&type=track&market=KR&limit=10",
            headers = mapOf("Authorization" to "Bearer $token")
        )
        val items = JSONObject(response.body)
            .getJSONObject("tracks")
            .getJSONArray("items")

        return (0 until items.length())
            .map { items.getJSONObject(it) }
            .maxByOrNull { scoreMatch(it, requestedTitle, requestedArtist) }
            ?.toTrackInfo()
    }

    private fun fetchAudioFeatures(token: String, trackId: String): FeatureResult {
        return try {
            val response = request(
                url = "https://api.spotify.com/v1/audio-features/$trackId",
                headers = mapOf("Authorization" to "Bearer $token")
            )
            val json = JSONObject(response.body)
            FeatureResult(
                features = SpotifyAudioFeatures(
                    energy = json.getDouble("energy").toFloat(),
                    valence = json.getDouble("valence").toFloat(),
                    danceability = json.getDouble("danceability").toFloat(),
                    tempo = json.getDouble("tempo").toFloat(),
                    acousticness = json.getDouble("acousticness").toFloat(),
                    instrumentalness = json.getDouble("instrumentalness").toFloat()
                )
            )
        } catch (error: SpotifyApiException) {
            if (error.statusCode == 403 || error.statusCode == 404) {
                FeatureResult(message = "Unavailable for current Spotify API access")
            } else {
                FeatureResult(message = "Unavailable: HTTP ${error.statusCode}")
            }
        } catch (error: Exception) {
            FeatureResult(message = "Unavailable: ${error.message ?: "unknown error"}")
        }
    }

    private fun scoreMatch(item: JSONObject, title: String, artist: String): Int {
        val requestedTitle = normalize(title)
        val candidateTitle = normalize(item.optString("name"))
        val artists = item.optJSONArray("artists")
        val candidateArtists = (0 until (artists?.length() ?: 0))
            .map { normalize(artists!!.getJSONObject(it).optString("name")) }

        var score = when {
            candidateTitle == requestedTitle -> 8
            candidateTitle.contains(requestedTitle) || requestedTitle.contains(candidateTitle) -> 4
            else -> 0
        }
        if (artist.isNotBlank()) {
            val requestedArtist = normalize(artist)
            score += when {
                candidateArtists.any { it == requestedArtist } -> 8
                candidateArtists.any {
                    it.contains(requestedArtist) || requestedArtist.contains(it)
                } -> 4
                else -> 0
            }
        }
        return score
    }

    private fun JSONObject.toTrackInfo(): SpotifyTrackInfo {
        val artistsJson = getJSONArray("artists")
        val artistNames = (0 until artistsJson.length()).joinToString(", ") {
            artistsJson.getJSONObject(it).getString("name")
        }
        return SpotifyTrackInfo(
            id = getString("id"),
            name = getString("name"),
            artist = artistNames,
            album = getJSONObject("album").optString("name"),
            popularity = if (has("popularity") && !isNull("popularity")) {
                optInt("popularity")
            } else {
                null
            },
            durationMs = optLong("duration_ms")
        )
    }

    private fun normalize(value: String): String = value
        .lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()

    private fun request(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: String? = null
    ): HttpResponse {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = method
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }
            if (body != null) {
                connection.doOutput = true
                connection.outputStream.use {
                    it.write(body.toByteArray(StandardCharsets.UTF_8))
                }
            }

            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val responseBody = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (statusCode !in 200..299) {
                throw SpotifyApiException(statusCode, responseBody)
            }
            HttpResponse(statusCode, responseBody)
        } finally {
            connection.disconnect()
        }
    }

    private data class HttpResponse(val statusCode: Int, val body: String)
    private data class FeatureResult(
        val features: SpotifyAudioFeatures? = null,
        val message: String? = null
    )

    private class SpotifyApiException(
        val statusCode: Int,
        responseBody: String
    ) : Exception("Spotify API HTTP $statusCode: $responseBody")
}
