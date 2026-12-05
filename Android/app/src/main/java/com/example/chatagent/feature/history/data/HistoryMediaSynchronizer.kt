package com.example.chatagent.feature.history.data

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.capability.music.MusicTrackCanonicalizer
import com.example.chatagent.capability.music.data.MusicLibraryRepository
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.database.AppDatabase
import com.example.chatagent.platform.database.HistoryRecordMapping
import com.example.chatagent.platform.database.HistoryTransactions
import java.util.concurrent.Callable

/** App-level adapter that keeps History and music links in one DB transaction. */
class HistoryMediaSynchronizer(private val db: AppDatabase) {
    private val music = MusicLibraryRepository(db)

    fun upsert(item: HistoryItem, old: HistoryItem?) {
        HistoryTransactions.upsert(db, item, old)
        if (old == null || old.playlist != item.playlist || old.timestamp != item.timestamp ||
            old.walkDurationSeconds != item.walkDurationSeconds) {
            music.syncHistoryPlaybacksNow(item.id, item.timestamp - item.walkDurationSeconds * 1_000L,
                item.timestamp, item.playlist)
        }
    }

    fun delete(id: String) {
        music.removeHistoryPlaybacksNow(setOf(id))
        HistoryTransactions.delete(db, id)
    }

    fun replace(items: List<HistoryItem>) {
        db.runInTransaction {
            val previous = HistoryRecordMapping.read(db).associateBy { it.id }
            val ids = items.map { it.id }.toSet()
            music.removeHistoryPlaybacksNow(previous.keys - ids)
            HistoryTransactions.replace(db, items)
            items.forEach { item ->
                val old = previous[item.id]
                if (old == null || old.playlist != item.playlist || old.timestamp != item.timestamp ||
                    old.walkDurationSeconds != item.walkDurationSeconds
                ) {
                    music.syncHistoryPlaybacksNow(
                        item.id,
                        item.timestamp - item.walkDurationSeconds * 1_000L,
                        item.timestamp,
                        item.playlist
                    )
                }
            }
        }
    }

    fun deleteRecapturedMusic(historyId: String, track: CapturedMedia?): Set<String> =
        db.runInTransaction(Callable {
            val current = HistoryRecordMapping.readOne(db, historyId) ?: return@Callable emptySet()
            val deleted = music.deleteHistoryMusicForRecaptureNow(historyId, track)
            val playlist = if (track == null) emptyList() else current.playlist.filterNot {
                MusicTrackCanonicalizer.metadataMatches(
                    it.title, it.artist, it.durationMs,
                    track.title, track.artist, track.durationMs
                )
            }
            val representative = playlist.maxByOrNull { it.playCount }
            upsert(current.copy(
                    playlist = playlist,
                    mediaTitle = representative?.title.orEmpty(),
                    mediaArtist = representative?.artist.orEmpty(),
                    mediaAppName = representative?.appName.orEmpty(),
                    isMediaPlaying = representative?.isPlaying ?: false
                ), current)
            deleted
        })
}
