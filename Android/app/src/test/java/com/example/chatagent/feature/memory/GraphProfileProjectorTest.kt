package com.example.chatagent.feature.memory

import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.feature.memory.profile.GraphProfileProjector
import com.example.chatagent.feature.memory.profile.ProfilePostProcessor
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphProfileProjectorTest {
    private fun claim(id: String, text: String, type: String = "preference", time: Long = 100) =
        AtomicClaimEntity(id, "message-$id", null, null, text, "", "치즈", "[]", null, type, time)

    private fun links(vararg claims: AtomicClaimEntity) = claims.map {
        MemoryTopicAssignmentEntity(it.id, "FOOD", "음식", "cheese", "치즈", 1)
    }

    private fun relation(source: String, target: String, type: String) =
        MemoryClaimRelationEntity("FOOD", "cheese", source, target, type, 1)

    @Test fun unclassifiedFactsAreProjectedAndTopicChangesDoNotChangeIdentity() {
        val fact = claim("a", "조용한 곳을 좋아한다")
        val plain = GraphProfileProjector.project(emptyList(), listOf(fact), emptyList(), emptyMap(), now = 200).single()
        val classified = GraphProfileProjector.project(links(fact), listOf(fact), emptyList(), emptyMap(), now = 200).single()
        assertEquals(plain.id, classified.id)
        assertEquals("", classified.l2Key)
        assertEquals("", classified.l2Label)
        assertEquals(fact.expression, plain.statement)
    }

    @Test fun newerSameScopeConflictReplacesOlderPreference() {
        val old = claim("old", "치즈를 좋아한다", time = 100)
        val newer = claim("new", "치즈를 싫어한다", time = 200)
        val entries = GraphProfileProjector.project(links(old, newer), listOf(old, newer),
            listOf(relation("old", "new", "CONTRADICTS"), relation("new", "old", "SUPERSEDES")),
            mapOf("old" to 100, "new" to 200), now = 300)
        assertEquals(1, entries.size)
        assertEquals("치즈를 싫어한다", entries.single().statement)
        assertEquals("active", entries.single().status)
        assertEquals("[\"new\"]", entries.single().sourceClaimIds)
    }

    @Test fun unresolvedConflictIsNotInjectedAndIndependentFactsStaySeparate() {
        val a = claim("a", "치즈를 좋아한다")
        val b = claim("b", "치즈를 싫어한다")
        val c = claim("c", "치즈를 자주 산다")
        val entries = GraphProfileProjector.project(links(a, b, c), listOf(a, b, c),
            listOf(relation("a", "b", "CONTRADICTS")), emptyMap(), now = 200)
        assertEquals(3, entries.size)
        assertEquals(2, entries.count { it.status == "conflict" })
        assertEquals(1, entries.count { it.status == "active" })
    }

    @Test fun equivalentAndRefinementKeepEvidenceAndPreferSpecificStatement() {
        val a = claim("a", "치즈가 좋다")
        val b = claim("b", "치즈를 좋아한다")
        val c = claim("c", "숙성 치즈를 좋아한다")
        val entries = GraphProfileProjector.project(links(a, b, c), listOf(a, b, c),
            listOf(relation("a", "b", "EQUIVALENT"), relation("c", "b", "REFINES")),
            emptyMap(), now = 200)
        assertEquals(1, entries.size)
        assertEquals("숙성 치즈를 좋아한다", entries.single().statement)
        assertEquals("[\"a\",\"b\",\"c\"]", entries.single().sourceClaimIds)
    }

    @Test fun currentExpiresAfterSevenDaysAndFingerprintDetectsChangedInputs() {
        val old = claim("old", "감기가 오래간다", "current", 100)
        val links = links(old)
        val now = ProfilePostProcessor.CURRENT_REVIEW_MS + 101
        assertEquals("stale", GraphProfileProjector.project(links, listOf(old), emptyList(),
            mapOf("old" to 100), now = now).single().status)
        assertNotEquals(GraphProfileProjector.fingerprint(listOf(old), mapOf("old" to 100)),
            GraphProfileProjector.fingerprint(listOf(old), mapOf("old" to 101)))
        assertTrue(GraphProfileProjector.fingerprint(listOf(old), emptyMap()).isNotBlank())
    }

    @Test fun siblingRefinementsRemainSeparate() {
        val general = claim("general", "치즈를 좋아한다")
        val aged = claim("aged", "숙성 치즈를 좋아한다")
        val fresh = claim("fresh", "생치즈를 좋아한다")
        val entries = GraphProfileProjector.project(links(general, aged, fresh),
            listOf(general, aged, fresh), listOf(
                relation("aged", "general", "REFINES"),
                relation("fresh", "general", "REFINES")), emptyMap(), now = 200)
        assertEquals(3, entries.size)
        assertEquals(setOf("치즈를 좋아한다", "숙성 치즈를 좋아한다", "생치즈를 좋아한다"),
            entries.map { it.statement }.toSet())
    }

    @Test fun weatherTopicAloneDoesNotInjectHistoryWeather() {
        val fact = AtomicClaimEntity("weather-topic", "message-weather", "walk-1", null,
            "산책하기 좋았다", "", "산책", "[]", null, "preference", 100)
        val assignment = MemoryTopicAssignmentEntity(fact.id, "WEATHER", "날씨", "산책", "산책", 1)
        val history = HistoryItem(id = "walk-1", weather = "맑음", temperature = 19.4f)

        val entry = GraphProfileProjector.project(listOf(assignment), listOf(fact), emptyList(),
            emptyMap(), { history }, now = 200).single()

        assertEquals("산책하기 좋았다", entry.statement)
    }

    @Test fun mergedFactKeepsConfirmedHistoryFromOlderEquivalent() {
        val linked = AtomicClaimEntity("linked", "message-linked", "walk-1", null,
            "시원한 날씨가 좋았다", "", "날씨", "[\"WEATHER\"]", null, "preference", 100)
        val newer = AtomicClaimEntity("newer", "message-newer", null, null,
            "시원한 날씨를 좋아한다", "", "날씨", "[]", null, "preference", 200)
        val assignments = listOf(linked, newer).map {
            MemoryTopicAssignmentEntity(it.id, "WEATHER", "날씨", "시원함", "시원함", 1)
        }
        val relation = MemoryClaimRelationEntity("WEATHER", "시원함", "linked", "newer", "EQUIVALENT", 2)
        val history = HistoryItem(id = "walk-1", temperature = 19.4f)

        val entry = GraphProfileProjector.project(assignments, listOf(linked, newer), listOf(relation),
            emptyMap(), { if (it.id == "linked") history else null }, now = 300).single()

        assertTrue(entry.statement.contains("19.4°C"))
    }
}
