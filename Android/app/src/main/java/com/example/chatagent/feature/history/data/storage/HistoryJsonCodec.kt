package com.example.chatagent.feature.history.data.storage

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.example.chatagent.feature.history.domain.RouteSubRoute
import com.example.chatagent.feature.history.domain.withPlaylistRepresentativeMedia
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Existing JSON wire format, shared by local storage and backup. */
class HistoryJsonCodec {
    fun sanitize(records: List<HistoryItem>): List<HistoryItem> = records.map(::clearPlaceholderMedia)
    fun encode(records: List<HistoryItem>): String = recordsToJson(records.map(::clearPlaceholderMedia)).toString()
    fun decode(json: String): List<HistoryItem> {
        val array = JSONArray(json)
        return (0 until array.length()).map { fromJson(array.getJSONObject(it)) }
    }
    private fun clearPlaceholderMedia(item: HistoryItem): HistoryItem {
        val titleChanged = isPlaceholderMedia(item.mediaTitle)
        val playlistChanged = item.playlist.any { isPlaceholderMedia(it.title) }
        if (!titleChanged && !playlistChanged) return item
        return item.copy(
            mediaTitle = if (titleChanged) "" else item.mediaTitle,
            mediaArtist = if (titleChanged) "" else item.mediaArtist,
            mediaAppName = if (titleChanged) "" else item.mediaAppName,
            isMediaPlaying = if (titleChanged) false else item.isMediaPlaying,
            playlist = item.playlist.filterNot { isPlaceholderMedia(it.title) }
        )
    }

    private fun isPlaceholderMedia(title: String): Boolean =
        title.contains("오디오 재생 중") || title == "재생 중인 미디어 없음"

    private fun recordsToJson(records: List<HistoryItem>): JSONArray = JSONArray().apply {
        records.forEach { put(toJson(it)) }
    }

    private fun toJson(item: HistoryItem): JSONObject {
        return JSONObject().apply {
            put("id", item.id)
            put("timestamp", item.timestamp)
            put("locationAddress", item.locationAddress)
            item.latitude?.let { put("latitude", it) }
            item.longitude?.let { put("longitude", it) }
            item.weather?.let { put("weather", it) }
            item.temperature?.let { put("temperature", it.toDouble()) }
            item.humidity?.let { put("humidity", it.toDouble()) }
            put("mediaTitle", item.mediaTitle)
            put("mediaArtist", item.mediaArtist)
            put("mediaAppName", item.mediaAppName)
            put("isMediaPlaying", item.isMediaPlaying)
            put("note", item.note)
            put("routeMemos", RouteMemoJsonCodec.toJson(item.routeMemos))
            if (item.linkedPhotoUris.isNotEmpty()) put("linkedPhotoUris", JSONArray(item.linkedPhotoUris))
            item.photoPath?.let { put("photoPath", it) }
            item.themeMapJson?.let { put("themeMapJson", it) }
            item.accentColorHex?.let { put("accentColorHex", it) }
            item.colorFindTargetHex?.let { put("colorFindTargetHex", it) }
            item.colorFindMatched?.let { put("colorFindMatched", it) }
            put("walkDistanceMeters", item.walkDistanceMeters.toDouble())
            put("walkDurationSeconds", item.walkDurationSeconds)
            item.walkStepCount?.let { put("walkStepCount", it) }
            put("isWalkRecord", item.isWalkRecord)
            if (item.playlist.isNotEmpty()) {
                val playlistArr = JSONArray()
                for (track in item.playlist) {
                    val trackObj = JSONObject().apply {
                        put("title", track.title)
                        put("artist", track.artist)
                        put("album", track.album)
                        put("appName", track.appName)
                        put("sourcePackage", track.sourcePackage)
                        put("isPlaying", track.isPlaying)
                        put("hasMedia", track.hasMedia)
                        put("artworkUrl", track.artworkUrl)
                        track.externalTrackId?.let { put("externalTrackId", it) }
                        track.collectionId?.let { put("collectionId", it) }
                        put("trackViewUrl", track.trackViewUrl)
                        put("previewUrl", track.previewUrl)
                        put("genre", track.genre)
                        put("releaseDate", track.releaseDate)
                        put("metadataSource", track.metadataSource)
                        put("playCount", track.playCount.coerceAtLeast(1))
                        if (track.walkPlayPositions.isNotEmpty()) put("walkPlayPositions", JSONArray(track.walkPlayPositions))
                        track.durationMs?.takeIf { it > 0L }?.let { put("durationMs", it) }
                    }
                    playlistArr.put(trackObj)
                }
                put("playlist", playlistArr)
            }
            if (item.routePoints.isNotEmpty()) {
                val routeArr = JSONArray()
                for ((index, pt) in item.routePoints.withIndex()) {
                    val ptObj = JSONObject()
                    ptObj.put("lat", pt.latitude)
                    ptObj.put("lng", pt.longitude)
                    item.routePointTimings.getOrNull(index)?.let { timing ->
                        ptObj.put("recordedAtEpochMs", timing.recordedAtEpochMs)
                        ptObj.put("elapsedRealtimeMs", timing.elapsedRealtimeMs)
                        timing.speedMps?.let { ptObj.put("speedMps", it) }
                        timing.accuracyMeters?.let { ptObj.put("accuracyMeters", it) }
                    }
                    routeArr.put(ptObj)
                }
                put("routePoints", routeArr)
            }
            if (item.subRoutes.isNotEmpty()) {
                put("subRoutes", JSONArray().apply {
                    item.subRoutes.forEach { route -> put(JSONObject().apply {
                        put("speed_regime", route.speedRegime)
                        put("start_position", route.startPosition)
                        put("end_position", route.endPosition)
                        put("start_epoch_ms", route.startEpochMs)
                        put("end_epoch_ms", route.endEpochMs)
                        put("window_count", route.windowCount)
                        put("sparse_window_count", route.sparseWindowCount)
                        put("classification_source", route.classificationSource)
                    }) }
                })
            }
        }
    }

    private fun fromJson(obj: JSONObject): HistoryItem {
        for (key in listOf("playlist", "routePoints")) {
            if (obj.has(key) && !obj.isNull(key)) {
                val values = obj.getJSONArray(key)
                for (index in 0 until values.length()) values.getJSONObject(index)
            }
        }
        val routeList = mutableListOf<com.google.android.gms.maps.model.LatLng>()
        val routeTimings = mutableListOf<RoutePointTiming?>()
        val subRoutes = mutableListOf<RouteSubRoute>()
        obj.optJSONArray("subRoutes")?.let { parts ->
            for (index in 0 until parts.length()) {
                val part = parts.optJSONObject(index) ?: continue
                val regime = part.optString("speed_regime")
                if (regime !in setOf("slow", "medium", "fast")) continue
                subRoutes += RouteSubRoute(regime,
                    part.optDouble("start_position"), part.optDouble("end_position"),
                    part.optLong("start_epoch_ms"), part.optLong("end_epoch_ms"),
                    part.optInt("window_count"), part.optInt("sparse_window_count"),
                    part.optString("classification_source", "timestamp_window_kde"))
            }
        }
        if (obj.has("routePoints") && !obj.isNull("routePoints")) {
            val routeArr = obj.optJSONArray("routePoints")
            if (routeArr != null) {
                for (i in 0 until routeArr.length()) {
                    val ptObj = routeArr.optJSONObject(i)
                    if (ptObj != null) {
                        val lat = when {
                            ptObj.has("lat") && !ptObj.isNull("lat") -> ptObj.optDouble("lat")
                            ptObj.has("latitude") && !ptObj.isNull("latitude") -> ptObj.optDouble("latitude")
                            else -> Double.NaN
                        }
                        val lng = when {
                            ptObj.has("lng") && !ptObj.isNull("lng") -> ptObj.optDouble("lng")
                            ptObj.has("longitude") && !ptObj.isNull("longitude") -> ptObj.optDouble("longitude")
                            else -> Double.NaN
                        }
                        if (lat.isFinite() && lng.isFinite()) {
                            routeList.add(com.google.android.gms.maps.model.LatLng(lat, lng))
                            val recordedAt = ptObj.optNullableLong("recordedAtEpochMs")
                            val elapsed = ptObj.optNullableLong("elapsedRealtimeMs")
                            routeTimings.add(
                                if (recordedAt != null && elapsed != null) {
                                    RoutePointTiming(
                                        recordedAt,
                                        elapsed,
                                        ptObj.optDouble("speedMps", Double.NaN).takeIf(Double::isFinite)?.toFloat(),
                                        ptObj.optDouble("accuracyMeters", Double.NaN).takeIf(Double::isFinite)?.toFloat()
                                    )
                                } else {
                                    null
                                }
                            )
                        }
                    }
                }
            }
        }

        val parsedPlaylist = mutableListOf<CapturedMedia>()
        if (obj.has("playlist") && !obj.isNull("playlist")) {
            val playlistArr = obj.optJSONArray("playlist")
            if (playlistArr != null) {
                for (i in 0 until playlistArr.length()) {
                    val tObj = playlistArr.optJSONObject(i)
                    if (tObj != null) {
                        parsedPlaylist.add(
                            CapturedMedia(
                                title = tObj.optString("title", ""),
                                artist = tObj.optString("artist", ""),
                                album = tObj.optString("album", ""),
                                appName = tObj.optString("appName", ""),
                                sourcePackage = tObj.optString("sourcePackage", ""),
                                isPlaying = tObj.optBoolean("isPlaying", false),
                                hasMedia = tObj.optBoolean("hasMedia", true),
                                isPermissionGranted = true,
                                artworkUrl = tObj.optString("artworkUrl", ""),
                                externalTrackId = tObj.optLong("externalTrackId", -1L).takeIf { it >= 0L },
                                collectionId = tObj.optLong("collectionId", -1L).takeIf { it >= 0L },
                                trackViewUrl = tObj.optString("trackViewUrl", ""),
                                previewUrl = tObj.optString("previewUrl", ""),
                                genre = tObj.optString("genre", ""),
                                releaseDate = tObj.optString("releaseDate", ""),
                                metadataSource = tObj.optString("metadataSource", "MEDIA_SESSION"),
                                walkPlayPositions = tObj.optJSONArray("walkPlayPositions")?.let { seq ->
                                    (0 until seq.length()).map { seq.optInt(it) }.filter { it > 0 }
                                }.orEmpty(),
                                playCount = tObj.optInt("playCount", 1).coerceAtLeast(1),
                                durationMs = tObj.optLong("durationMs", -1L).takeIf { it > 0L }
                            )
                        )
                    }
                }
            }
        }

        val mediaTitle = obj.optString("mediaTitle", "")
        val mediaArtist = obj.optString("mediaArtist", "")
        val mediaAppName = obj.optString("mediaAppName", "")
        val isMediaPlaying = obj.optBoolean("isMediaPlaying", false)

        val finalPlaylist = if (parsedPlaylist.isEmpty() && mediaTitle.isNotBlank() && mediaTitle != "재생 중인 미디어 없음") {
            listOf(
                CapturedMedia(
                    title = mediaTitle,
                    artist = mediaArtist,
                    appName = mediaAppName,
                    isPlaying = isMediaPlaying,
                    hasMedia = true,
                    isPermissionGranted = true
                )
            )
        } else {
            parsedPlaylist
        }

        return HistoryItem(
            id = obj.optString("id", UUID.randomUUID().toString()),
            timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
            locationAddress = obj.optString("locationAddress", ""),
            latitude = if (obj.has("latitude") && !obj.isNull("latitude")) obj.optDouble("latitude") else null,
            longitude = if (obj.has("longitude") && !obj.isNull("longitude")) obj.optDouble("longitude") else null,
            mediaTitle = mediaTitle,
            mediaArtist = mediaArtist,
            mediaAppName = mediaAppName,
            isMediaPlaying = isMediaPlaying,
            playlist = finalPlaylist,
            note = obj.optString("note", ""),
            routeMemos = RouteMemoJsonCodec.decode(if (obj.has("routeMemos") && !obj.isNull("routeMemos")) obj.getJSONArray("routeMemos").toString() else null),
            linkedPhotoUris = obj.optJSONArray("linkedPhotoUris")?.let { array ->
                (0 until array.length()).map { array.getString(it) }.distinct()
            }.orEmpty(),
            photoPath = if (obj.has("photoPath") && !obj.isNull("photoPath")) obj.optString("photoPath") else null,
            themeMapJson = if (obj.has("themeMapJson") && !obj.isNull("themeMapJson")) obj.optString("themeMapJson") else null,
            accentColorHex = if (obj.has("accentColorHex") && !obj.isNull("accentColorHex")) obj.optString("accentColorHex") else null,
            colorFindTargetHex = if (obj.has("colorFindTargetHex") && !obj.isNull("colorFindTargetHex")) obj.optString("colorFindTargetHex") else null,
            colorFindMatched = if (obj.has("colorFindMatched") && !obj.isNull("colorFindMatched")) obj.optBoolean("colorFindMatched") else null,
            routePoints = routeList,
            routePointTimings = routeTimings,
            subRoutes = subRoutes,
            walkDistanceMeters = obj.optDouble("walkDistanceMeters", 0.0).toFloat(),
            walkDurationSeconds = obj.optLong("walkDurationSeconds", 0L),
            walkStepCount = if (obj.has("walkStepCount") && !obj.isNull("walkStepCount")) {
                obj.optLong("walkStepCount").coerceAtLeast(0L)
            } else null,
            isWalkRecord = obj.optBoolean("isWalkRecord", routeList.isNotEmpty()) || routeList.isNotEmpty(),
            weather = if (obj.has("weather") && !obj.isNull("weather")) obj.optString("weather") else null,
            temperature = if (obj.has("temperature") && !obj.isNull("temperature")) obj.optDouble("temperature").toFloat() else null,
            humidity = if (obj.has("humidity") && !obj.isNull("humidity")) obj.optDouble("humidity").toFloat() else null
        ).withPlaylistRepresentativeMedia()
    }

}

private fun JSONObject.optNullableLong(key: String): Long? =
    if (has(key) && !isNull(key)) optLong(key) else null
