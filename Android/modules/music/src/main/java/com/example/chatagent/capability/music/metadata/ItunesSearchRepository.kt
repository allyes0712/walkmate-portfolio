package com.example.chatagent.capability.music.metadata

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import java.io.IOException
import org.json.JSONException
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

class ItunesSearchRepository {
    private val cache = mutableMapOf<String, ItunesTrackSupplement?>()

    suspend fun findSupplement(
        title: String,
        artist: String,
        durationMs: Long?
    ): ItunesTrackSupplement? = withContext(Dispatchers.IO) {
        if (title.isBlank() || artist.isBlank()) return@withContext null
        val cacheKey = cacheKey(title, artist, durationMs)
        synchronized(cache) {
            if (cache.containsKey(cacheKey)) return@withContext cache[cacheKey]
        }

        val query = URLEncoder.encode("$title $artist", StandardCharsets.UTF_8.name())
        var hadRequestFailure = false
        for (country in itunesCountryOrder(title)) {
            coroutineContext.ensureActive()
            val match = try {
                searchCountry(query, country, title, artist, durationMs)?.let {
                    ItunesTrackSupplement(it.genre, it.releaseDate, it.previewUrl)
                }?.takeIf { it.genre.isNotBlank() || it.releaseDate.isNotBlank() || it.previewUrl.isNotBlank() }
            } catch (_: IOException) {
                hadRequestFailure = true
                null
            } catch (_: JSONException) {
                hadRequestFailure = true
                null
            } catch (_: ItunesSearchException) {
                hadRequestFailure = true
                null
            }
            coroutineContext.ensureActive()
            if (match != null) {
                synchronized(cache) { cache[cacheKey] = match }
                return@withContext match
            }
        }
        // Network failures are retryable, not evidence that a song is absent.
        if (!hadRequestFailure) synchronized(cache) { cache[cacheKey] = null }
        null
    }

    private fun searchCountry(
        query: String,
        country: String,
        title: String,
        artist: String,
        durationMs: Long?
    ): ItunesTrackMetadata? {
        val connection = URL(
            "https://itunes.apple.com/search?term=$query&country=$country&media=music&entity=song&limit=10"
        ).openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "chatAgent/1.0")

            val statusCode = connection.responseCode
            if (statusCode !in 200..299) {
                throw ItunesSearchException("iTunes Search HTTP $statusCode")
            }
            val root = connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            val results = root.optJSONArray("results")
            val candidates = (0 until (results?.length() ?: 0)).mapNotNull { index ->
                results?.optJSONObject(index)?.toCandidate()
            }
            ItunesTrackMatcher.bestMatch(title, artist, durationMs, candidates)
        } finally {
            connection.disconnect()
        }
    }

    private fun JSONObject.toCandidate(): ItunesTrackCandidate? {
        val title = optString("trackName")
        val artist = optString("artistName")
        if (title.isBlank() || artist.isBlank()) return null
        return ItunesTrackCandidate(
            ItunesTrackMetadata(
                title = title,
                artist = artist,
                genre = optString("primaryGenreName"),
                releaseDate = optString("releaseDate"),
                previewUrl = optString("previewUrl"),
                durationMs = optLong("trackTimeMillis", -1L).takeIf { it > 0L }
            )
        )
    }

    private fun cacheKey(title: String, artist: String, durationMs: Long?): String = listOf(
        title.trim().lowercase(Locale.ROOT),
        artist.trim().lowercase(Locale.ROOT),
        durationMs?.toString().orEmpty()
    ).joinToString("|")
}

class ItunesSearchException(message: String) : Exception(message)
