package com.example.chatagent.feature.history.data

import android.content.Context
import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.capability.music.MusicTrackCanonicalizer
import com.example.chatagent.capability.music.data.YamnetAnalysisHistoryRepository
import com.example.chatagent.capability.music.data.YamnetTrackSession
import com.example.chatagent.capability.music.data.db.MediaAnalysisDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun interface HistoryTrackLookup {
    suspend fun find(historyId: String, track: CapturedMedia): List<YamnetTrackSession>
}

class DatabaseHistoryTrackLookup(private val context: Context) : HistoryTrackLookup {
    override suspend fun find(historyId: String, track: CapturedMedia): List<YamnetTrackSession> = withContext(Dispatchers.IO) {
        val linkedIds = MediaAnalysisDatabase.getInstance(context).mediaAnalysisDao()
            .findPlaybacksForHistory(historyId).map { it.trackId }.toSet()
        val all = YamnetAnalysisHistoryRepository(context).history(includeMetadataOnly = true)
        val exact = all.filter {
            if (track.externalTrackId != null && it.externalTrackId != null) {
                track.externalTrackId == it.externalTrackId
            } else {
                MusicTrackCanonicalizer.metadataMatches(
                    track.title, track.artist, track.durationMs,
                    it.title, it.artist, it.durationMs
                )
            }
        }
        // Older History JSON may not contain duration. Only use a unique
        // matching master already linked to this specific walk in that case.
        exact.ifEmpty {
            all.filter {
                it.id in linkedIds && track.externalTrackId == null && track.durationMs == null &&
                    it.title.trim().equals(track.title.trim(), ignoreCase = true) &&
                    it.artist.trim().equals(track.artist.trim(), ignoreCase = true)
            }
        }
    }
}

/** 실제 순번이 있는 회차만 정렬하고, 이 산책에 연결된 곡의 집계만 근거로 표시한다. */
internal suspend fun loadWalkTrackFlow(context: Context, historyId: String, playlist: List<CapturedMedia>): List<String> =
    withContext(Dispatchers.IO) {
        val dao = MediaAnalysisDatabase.getInstance(context.applicationContext).mediaAnalysisDao()
        val tracks = dao.findPlaybacksForHistory(historyId).map { it.trackId }.distinct().mapNotNull(dao::findTrack)
        playlist.flatMap { media ->
            val master = tracks.singleOrNull { track ->
                if (media.externalTrackId != null && track.externalTrackId != null) media.externalTrackId == track.externalTrackId
                else media.title.trim().equals(track.title.trim(), true) && media.artist.trim().equals(track.artist.trim(), true) &&
                    (media.durationMs == null || track.durationMs == null || MusicTrackCanonicalizer.metadataMatches(
                        media.title, media.artist, media.durationMs, track.title, track.artist, track.durationMs))
            }
            val mood = master?.let { dao.findAggregateScores(it.id) }
                ?.filter { it.scoreType == "MOOD" && it.averageScore > 0f }?.maxByOrNull { it.averageScore }?.label
            val details = listOfNotNull(master?.tempoBpm?.let { "%.0f BPM".format(java.util.Locale.ROOT, it) }, mood)
            val label = media.title + " · " + details.joinToString(" · ").ifBlank { "분석 결과 없음" }
            media.walkPlayPositions.map { it to label }
        }.sortedBy { it.first }.map { (position, label) -> "$position. $label" }
    }
