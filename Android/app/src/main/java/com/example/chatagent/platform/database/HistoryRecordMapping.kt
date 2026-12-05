package com.example.chatagent.platform.database
import com.example.chatagent.feature.history.data.storage.RouteMemoJsonCodec
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.example.chatagent.feature.history.domain.RouteSubRoute
import com.example.chatagent.capability.music.CapturedMedia
import com.google.android.gms.maps.model.LatLng

object HistoryRecordMapping {
    fun read(db: AppDatabase): List<HistoryItem> = db.runInTransaction(java.util.concurrent.Callable { readRows(db) })
    fun readOne(db: AppDatabase, id: String): HistoryItem? =
        db.runInTransaction(java.util.concurrent.Callable { readRows(db, id).singleOrNull() })
    private fun readRows(db: AppDatabase, id: String? = null): List<HistoryItem> {
        val dao = db.historyRecordDao()
        val routes = (if (id == null) dao.routes() else dao.routesFor(id)).groupBy { it.historyId }
        val subRoutes = (if (id == null) dao.subRoutes() else dao.subRoutesFor(id)).groupBy { it.historyId }
        val playlists = (if (id == null) dao.playlists() else dao.playlistFor(id)).groupBy { it.historyId }
        return (if (id == null) dao.records() else dao.record(id)).map { row ->
            val routeRows = routes[row.id].orEmpty()
            HistoryItem(
            id = row.id,
            timestamp = row.timestamp,
            locationAddress = row.locationAddress,
            latitude = row.latitude,
            longitude = row.longitude,
            mediaTitle = row.mediaTitle,
            mediaArtist = row.mediaArtist,
            mediaAppName = row.mediaAppName,
            isMediaPlaying = row.isMediaPlaying,
            note = row.note,
            routeMemos = RouteMemoJsonCodec.decode(row.routeMemosJson),
            photoPath = row.photoPath,
            linkedPhotoUris = row.linkedPhotoUrisJson?.let { org.json.JSONArray(it) }?.let { array ->
                (0 until array.length()).map(array::getString)
            }.orEmpty(),
            themeMapJson = row.themeMapJson,
            accentColorHex = row.accentColorHex,
            colorFindTargetHex = row.colorFindTargetHex,
            colorFindMatched = row.colorFindMatched,
            walkDistanceMeters = row.walkDistanceMeters,
            walkDurationSeconds = row.walkDurationSeconds,
            walkStepCount = row.walkStepCount,
            isWalkRecord = row.isWalkRecord,
            weather = row.weather,
            temperature = row.temperature,
            humidity = row.humidity,
            routePoints = routeRows.map { LatLng(it.latitude, it.longitude) },
            routePointTimings = routeRows.map { point ->
                val recordedAt = point.recordedAtEpochMs
                val elapsed = point.elapsedRealtimeMs
                if (recordedAt != null && elapsed != null) RoutePointTiming(recordedAt, elapsed, point.speedMps, point.accuracyMeters) else null
            },
            subRoutes = subRoutes[row.id].orEmpty().map { part -> RouteSubRoute(
                part.speedRegime, part.startPosition, part.endPosition,
                part.startEpochMs, part.endEpochMs, part.windowCount,
                part.sparseWindowCount, part.classificationSource
            ) },
            playlist = playlists[row.id].orEmpty().map { track -> CapturedMedia(
                title = track.title,
                artist = track.artist,
                album = track.album,
                appName = track.appName,
                sourcePackage = track.sourcePackage,
                isPlaying = track.isPlaying,
                hasMedia = track.hasMedia,
                artworkUrl = track.artworkUrl,
                externalTrackId = track.externalTrackId,
                collectionId = track.collectionId,
                trackViewUrl = track.trackViewUrl,
                previewUrl = track.previewUrl,
                genre = track.genre,
                releaseDate = track.releaseDate,
                metadataSource = track.metadataSource,
                playCount = track.playCount,
                durationMs = track.durationMs,
                walkPlayPositions = track.walkPlayPositions?.split(',')?.mapNotNull(String::toIntOrNull).orEmpty(),
            ) }
        ) }
    }
    fun write(db: AppDatabase, items: List<HistoryItem>, positions: Map<String, Int> = emptyMap(), previous: Map<String, HistoryItem> = emptyMap()) {
        val dao = db.historyRecordDao()
        dao.putRecords(items.mapIndexed { position, item -> HistoryRecordEntity(
            item.id,
            positions[item.id] ?: position,
            item.timestamp,
            item.locationAddress,
            item.latitude,
            item.longitude,
            item.mediaTitle,
            item.mediaArtist,
            item.mediaAppName,
            item.isMediaPlaying,
            item.note,
            item.photoPath,
            item.themeMapJson,
            item.accentColorHex,
            item.colorFindTargetHex,
            item.colorFindMatched,
            item.walkDistanceMeters,
            item.walkDurationSeconds,
            item.walkStepCount,
            item.isWalkRecord,
            item.weather,
            item.temperature,
            item.humidity,
            RouteMemoJsonCodec.encode(item.routeMemos)
        ).also { row ->
            row.linkedPhotoUrisJson = item.linkedPhotoUris.takeIf { it.isNotEmpty() }?.let { org.json.JSONArray(it).toString() }
        } })
        for (item in items) {
            if (previous[item.id]?.subRoutes != item.subRoutes) {
                dao.deleteSubRoutes(item.id)
                dao.putSubRoutes(item.subRoutes.mapIndexed { index, part -> HistorySubRouteEntity(
                    item.id, index, part.speedRegime, part.startPosition, part.endPosition,
                    part.startEpochMs, part.endEpochMs, part.windowCount,
                    part.sparseWindowCount, part.classificationSource
                ) })
            }
            if (
                previous[item.id]?.routePoints != item.routePoints ||
                previous[item.id]?.routePointTimings != item.routePointTimings
            ) {
                dao.deleteRoutes(item.id)
                dao.putRoutes(item.routePoints.mapIndexed { position, point ->
                    val timing = item.routePointTimings.getOrNull(position)
                    HistoryRoutePointEntity(
                        item.id,
                        position,
                        point.latitude,
                        point.longitude,
                        timing?.recordedAtEpochMs,
                        timing?.elapsedRealtimeMs,
                        timing?.speedMps,
                        timing?.accuracyMeters
                    )
                })
            }
            if (previous[item.id]?.playlist == item.playlist) continue
            dao.deletePlaylist(item.id)
            dao.putPlaylists(item.playlist.mapIndexed { position, track -> HistoryPlaylistEntity(
                item.id,
                position,
                track.title,
                track.artist,
                track.album,
                track.appName,
                track.sourcePackage,
                track.isPlaying,
                track.hasMedia,
                track.artworkUrl,
                track.externalTrackId,
                track.collectionId,
                track.trackViewUrl,
                track.previewUrl,
                track.genre,
                track.releaseDate,
                track.metadataSource,
                track.playCount,
                track.durationMs
            ).also { row -> row.walkPlayPositions = track.walkPlayPositions.takeIf { it.isNotEmpty() }?.joinToString(",") } })
        }
    }
}
