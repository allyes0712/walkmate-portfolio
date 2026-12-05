package com.example.chatagent.platform.database

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.chat.retrieval.buildSqlFallbackCandidates
import com.example.chatagent.feature.chat.retrieval.*
import com.example.chatagent.feature.chat.retrieval.condition.LocationConditionScope
import com.example.chatagent.feature.chat.retrieval.query.QueryAggregation
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.chat.retrieval.query.QueryRequest
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQuery
import com.example.chatagent.feature.history.data.alias.LocationAliasNormalizer
import com.example.chatagent.feature.history.data.db.*
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Real Room SQL/service -> boolean scope -> the same request executor used by Home and Chat. */
@RunWith(AndroidJUnit4::class)
class LocationAliasSearchFlowTest {
    private lateinit var db: AppDatabase
    private lateinit var service: HistorySearchService
    private val location = QueryCondition("LOCATION", "낙성대", "낙성대")
    private val walk = QueryCondition("ACTIVITY", "산책", "산책")
    private val records = listOf(
        HistoryItem(id = "address", timestamp = 1_000, locationAddress = "서울 낙성대로 1", isWalkRecord = true, weather = "흐림"),
        HistoryItem(id = "alias", timestamp = 2_000, locationAddress = "서울 관악구 봉천동", isWalkRecord = true, weather = "맑음"),
        HistoryItem(id = "both", timestamp = 2_500, locationAddress = "낙성대 입구", isWalkRecord = true),
        HistoryItem(id = "photo", timestamp = 2_600, locationAddress = "봉천동", isWalkRecord = false),
        HistoryItem(id = "fast-only", timestamp = 2_650, locationAddress = "구로동", isWalkRecord = true),
        HistoryItem(id = "unrelated", timestamp = 2_700, locationAddress = "사당동", note = "낙성대", isWalkRecord = true),
        HistoryItem(id = "old", timestamp = 100, locationAddress = "낙성대", isWalkRecord = true),
        HistoryItem(id = "literal", timestamp = 4_000, locationAddress = "100%_공원", isWalkRecord = false)
    )

    @Before fun prepare() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        HistoryRecordMapping.write(db, records)
        db.historySearchDao().insertAll(records.map {
            HistorySearchEntity(it.id, it.timestamp, it.isWalkRecord, false, false, it.locationAddress, it.note, "")
        })
        val dao = db.locationAliasDao()
        dao.insertCells(listOf(
            LocationCellEntity("1:1", 37.0, 127.0, "DONE", 1L, null, 0),
            LocationCellEntity("1:2", 37.001, 127.0, "DONE", 1L, null, 0),
            LocationCellEntity("1:3", 37.002, 127.0, "DONE", 1L, null, 0)
        ))
        dao.insertAliases(listOf(
            LocationAliasEntity("station", "낙성대 입구", "낙성대입구", "FEATURE", "TEST"),
            LocationAliasEntity("road", "낙성대로 10", "낙성대로10", "ROAD", "TEST")
        ))
        dao.insertCellAliases(listOf(
            LocationCellAliasEntity("1:1", "station", 0, "TEST"),
            LocationCellAliasEntity("1:1", "road", 1, "TEST"),
            LocationCellAliasEntity("1:2", "station", 0, "TEST"),
            LocationCellAliasEntity("1:3", "station", 0, "TEST")
        ))
        dao.insertHistoryCells(listOf(
            HistoryLocationCellEntity("alias", "1:1", "SLOW", 0, 10f),
            HistoryLocationCellEntity("alias", "1:2", "SLOW", 1, 10f),
            HistoryLocationCellEntity("alias", "1:2", "FAST_ARRIVAL", 1, 0f),
            HistoryLocationCellEntity("both", "1:1", "SLOW", 0, 10f),
            HistoryLocationCellEntity("photo", "1:1", "REPRESENTATIVE", 0, 0f),
            HistoryLocationCellEntity("fast-only", "1:3", "FAST_DEPARTURE", 0, 0f)
        ))
        db.historySearchDao().insertWeatherSnapshots(listOf(
            WeatherSnapshotEntity("address", "흐림", 20f, 70f, 1_000),
            WeatherSnapshotEntity("alias", "맑음", 25f, 40f, 2_000)
        ))
        service = HistorySearchService(db)
    }

    @After fun close() { db.close() }

    @Test fun rawAddressOrWalkLinkedAliasReturnsEachHistoryOnce() = runBlocking {
        val ids = db.locationAliasDao().findLocationOrAliasMatchIds(records.map { it.id }, "낙성대", "낙성대")
        assertEquals(setOf("address", "alias", "both", "photo", "old"), ids.toSet())
        assertEquals(5, ids.size)
        assertFalse(ids.contains("fast-only"))
        assertEquals(ids.toSet(), service.searchFieldConditionMatches(records.map { it.id }, listOf(location))[location])
    }

    @Test fun normalizedAliasMatchesSpacingButDoesNotReadNotesOrUnlinkedAliases() = runBlocking {
        val spaced = QueryCondition("LOCATION", "낙 성대 입구", "낙 성대 입구")
        val matches = service.searchFieldConditionMatches(records.map { it.id }, listOf(spaced))[spaced]
        assertEquals(setOf("alias", "both", "photo"), matches)
        assertFalse(matches.orEmpty().contains("unrelated"))
    }

    @Test fun temporalAndWalkAndLocationReachCountAndExistsWithoutEmbeddings() = runBlocking {
        val temporalIds = service.searchTimestampCandidateIds(TemporalQuery(hardStartTimestamp = 1_000, hardEndTimestamp = 3_000))
        val conditions = listOf(location, walk)
        val matches = service.searchFieldConditionMatches(temporalIds, conditions)
        val scope = LocationConditionScope.resolve(temporalIds, conditions, matches, false)
        val scoped = records.filter { it.id in scope.historyIds }
        val candidates = buildSqlFallbackCandidates(scoped, conditions, matches)
        assertEquals(setOf("address", "alias", "both"), scope.historyIds)
        assertTrue(scope.sqlOnly)
        assertTrue(db.historySearchDao().findAllHistoryEmbeddings().isEmpty())
        val count = HistoryRequestExecutor.execute(
            QueryRequest(type = "aggregate", aggregations = listOf(QueryAggregation("count", "RECORD"))),
            scoped, candidates, conditions, false, true
        )
        assertEquals("기록은 3개야.", count.directAnswer)
        val exists = HistoryRequestExecutor.execute(QueryRequest(type = "exists"), scoped, candidates, conditions, false, true)
        assertEquals("조건에 맞는 기록이 3개 있어.", exists.directAnswer)
        assertTrue(exists.routedHistoryIds.isEmpty())
        assertEquals(3, count.matchedHistoryIds.size)
    }

    @Test fun emptyAndNonMatchingScopeStayEmpty() = runBlocking {
        assertTrue(service.searchFieldConditionMatches(emptyList(), listOf(location)).isEmpty())
        assertTrue(service.searchFieldConditionMatches(listOf("unrelated"), listOf(location))[location].orEmpty().isEmpty())
        val missing = QueryCondition("LOCATION", "없는장소", "없는장소")
        assertTrue(service.searchFieldConditionMatches(records.map { it.id }, listOf(missing))[missing].orEmpty().isEmpty())
        val blank = QueryCondition("LOCATION", "", " ")
        assertTrue(service.searchFieldConditionMatches(records.map { it.id }, listOf(blank))[blank].orEmpty().isEmpty())
    }

    @Test fun percentAndUnderscoreAreLiteralNotSqlWildcards() {
        for (term in listOf("%", "_")) {
            assertEquals(listOf("literal"), db.locationAliasDao().findLocationOrAliasMatchIds(
                records.map { it.id }, term, LocationAliasNormalizer.normalize(term)
            ))
        }
    }

    @Test fun canonicalWeatherValueUsesExactSnapshotCondition() = runBlocking {
        val cloudy = QueryCondition("WEATHER", "흐림", "흐린 날")
        val matches = service.searchFieldConditionMatches(records.map { it.id }, listOf(cloudy))[cloudy]
        assertEquals(setOf("address"), matches)
    }
}
