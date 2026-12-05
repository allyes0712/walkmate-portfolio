package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.analysis.*
import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import com.example.chatagent.capability.music.metadata.ItunesMetadataState
import com.example.chatagent.capability.music.metadata.ItunesTrackSupplement
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class MediaMetadataCoordinatorTest {
    @Test fun duplicateTrackDoesNotStartAnotherLookup() {
        val coordinator = MediaMetadataCoordinator { _, _, _ -> null }
        val media = playing("Song")
        assertEquals(MetadataRequestDecision.Lookup, coordinator.begin(media, "one"))
        assertEquals(MetadataRequestDecision.Unchanged, coordinator.begin(media, "one"))
    }

    @Test fun lateResultForPreviousTrackIsDiscarded() = runTest {
        val gate = CompletableDeferred<ItunesTrackSupplement?>()
        val coordinator = MediaMetadataCoordinator { _, _, _ -> gate.await() }
        val first = playing("First")
        coordinator.begin(first, "first")
        val old = async { coordinator.resolve(first, "first") }
        coordinator.begin(playing("Second"), "second")

        gate.complete(ItunesTrackSupplement("Rock", "2020"))

        assertNull(old.await())
    }

    @Test fun validCurrentResultIsMappedToUiState() = runTest {
        val supplement = ItunesTrackSupplement("Jazz", "2024")
        val coordinator = MediaMetadataCoordinator { _, _, _ -> supplement }
        val media = playing("Song")
        coordinator.begin(media, "song")
        assertEquals(ItunesMetadataState.Matched(supplement), coordinator.resolve(media, "song"))
    }

    private fun playing(title: String) = CurrentMediaInfo(
        title = title, artist = "Artist", playbackState = "PLAYING", hasMedia = true
    )
}
