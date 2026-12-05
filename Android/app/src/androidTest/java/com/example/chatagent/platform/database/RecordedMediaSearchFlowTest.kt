package com.example.chatagent.platform.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.chat.retrieval.HistoryOutputLookup
import com.example.chatagent.feature.chat.retrieval.HistorySearchService
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.chat.retrieval.query.QueryRequest
import com.example.chatagent.feature.history.data.db.HistorySearchEntity
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecordedMediaSearchFlowTest {
    private lateinit var db: AppDatabase
    private lateinit var service: HistorySearchService

    @Before fun prepare() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java
        ).build()
        val records = listOf(
            HistoryItem(id = "odd-walk", timestamp = 100L, isWalkRecord = true,
                playlist = listOf(CapturedMedia(title = "Odd", artist = "Artist"))),
            HistoryItem(id = "legacy-walk", timestamp = 200L, isWalkRecord = true,
                mediaTitle = "ODD", mediaArtist = "Artist"),
            HistoryItem(id = "other-walk", timestamp = 300L, isWalkRecord = true,
                playlist = listOf(CapturedMedia(title = "Another Song")))
        )
        HistoryRecordMapping.write(db, records)
        db.historySearchDao().insertAll(records.map {
            HistorySearchEntity(it.id, it.timestamp, it.isWalkRecord, false, false, "", "", "")
        })
        service = HistorySearchService(db)
    }

    @After fun close() { db.close() }

    @Test fun mediaEvidenceMatchesHistoryPlaylistAndLegacyMediaWithoutAnalysisRows() = runBlocking {
        val media = QueryCondition("MEDIA", "odd", "odd")
        val walk = QueryCondition("ACTIVITY", "산책한", "산책한")
        val candidateIds = listOf("odd-walk", "legacy-walk", "other-walk")
        val matches = service.searchFieldConditionMatches(candidateIds, listOf(media, walk))

        assertEquals(setOf("odd-walk", "legacy-walk"), matches[media])
        assertEquals(candidateIds.toSet(), matches[walk])
        assertTrue(db.mediaAnalysisDao().findHistoryIdsMatchingMedia(candidateIds, "odd").isEmpty())
        val records = HistoryRecordMapping.read(db)
        assertEquals(listOf("legacy-walk", "odd-walk"), HistoryOutputLookup.exactIds(
            QueryRequest(type = "retrieve", outputs = listOf("DATE")),
            records, listOf(media, walk), matches, false, false
        ))
    }
}
