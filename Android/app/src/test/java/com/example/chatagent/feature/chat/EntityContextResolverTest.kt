package com.example.chatagent.feature.chat

import com.example.chatagent.feature.memory.domain.ContextEntityType
import com.example.chatagent.feature.chat.context.EntityContextResolver
import com.example.chatagent.feature.memory.extraction.MemoryEntityLinker
import com.example.chatagent.feature.memory.extraction.ExtractedAtomicClaim
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.*
import org.junit.Test

class EntityContextResolverTest {
    @Test fun standaloneWeatherAndPlaceBecomeTwoContextObjects() {
        val update = EntityContextResolver.update("한강공원에서 비가 왔어", emptyList())
        assertEquals(setOf(ContextEntityType.LOCATION, ContextEntityType.WEATHER),
            update.linked.map { it.type }.toSet())
        assertTrue(update.linked.all { it.historyId == null })
    }

    @Test fun typedReferenceUsesPriorObjectAndNewSubjectSwitchesSameType() {
        val first = EntityContextResolver.update("‘Wonderwall’ 노래 좋아", emptyList())
        assertEquals("Wonderwall", first.linked.single().label)
        val followUp = EntityContextResolver.update("그 노래는 다시 듣고 싶어", first.active)
        assertEquals("Wonderwall", followUp.linked.single().label)
        val switched = EntityContextResolver.update("‘Yellow’ 노래는 별로야", followUp.active)
        assertEquals("Yellow", switched.linked.single().label)
        assertEquals("Yellow", switched.active.single().label)
        assertTrue(EntityContextResolver.update("그 장소는?", switched.active).linked.isEmpty())
    }

    @Test fun genericReferenceDoesNotChooseAmongMultipleObjects() {
        val previous = EntityContextResolver.update("한강공원에서 비가 왔어", emptyList()).active
        assertTrue(EntityContextResolver.update("그거 좋았어", previous).linked.isEmpty())
    }

    @Test fun queryConditionCanNameAnEntityWithoutHistory() {
        val found = EntityContextResolver.update("요즘 재즈를 좋아해", emptyList(),
            conditions = listOf(QueryCondition("MEDIA", "재즈", "재즈")))
        assertEquals(listOf("재즈"), found.linked.map { it.label })
        assertTrue(EntityContextResolver.update("그 노래는?", found.active).linked.isNotEmpty())
        assertTrue(EntityContextResolver.update("그 노래는?", emptyList(),
            conditions = listOf(QueryCondition("MEDIA", "그 노래", "그 노래", referenceOnly = true))).linked.isEmpty())
    }

    @Test fun explicitStandaloneSubjectLeavesOldHistoryButDeicticReferenceDoesNot() {
        val standalone = EntityContextResolver.update("요즘 재즈를 좋아해", emptyList(),
            conditions = listOf(QueryCondition("MEDIA", "재즈", "재즈")))
        assertTrue(EntityContextResolver.startsStandaloneSubject("요즘 재즈를 좋아해", standalone.linked))
        assertFalse(EntityContextResolver.startsStandaloneSubject("그날 비가 왔어",
            EntityContextResolver.update("그날 비가 왔어", emptyList()).linked))
    }

    @Test fun claimLinksOnlyToItsMentionedField() {
        val objects = EntityContextResolver.update("한강공원에서 비가 왔어", emptyList()).linked
        val weather = ExtractedAtomicClaim("비가 왔다", "비가 왔어", "비", listOf("WEATHER"), null, null)
        assertEquals(listOf(ContextEntityType.WEATHER), MemoryEntityLinker.forClaim(weather, objects).map { it.type })
        val place = ExtractedAtomicClaim("한강공원에 갔다", "한강공원에서", "한강공원", listOf("LOCATION"), null, null)
        assertEquals(listOf(ContextEntityType.LOCATION), MemoryEntityLinker.forClaim(place, objects).map { it.type })
    }

    @Test fun songMentionResolvesSingleTitleFromPreviousAssistantAnswer() {
        val history = HistoryItem(id = "history-1", mediaTitle = "SUN KISS")
        val update = EntityContextResolver.update(
            "그노래 진짜 좋더라", emptyList(), listOf(history),
            previousAssistantText = "음악 빈도: TUIDE - SUN KISS 12회"
        )
        assertEquals("SUN KISS", update.linked.single().label)
        assertEquals("history-1", update.linked.single().historyId)
    }

    @Test fun ambiguousAssistantAnswerDoesNotGuessSong() {
        val histories = listOf(HistoryItem(mediaTitle = "SUN KISS"), HistoryItem(mediaTitle = "MOON LIGHT"))
        val update = EntityContextResolver.update("그 노래 좋더라", emptyList(), histories,
            previousAssistantText = "SUN KISS와 MOON LIGHT를 들었어")
        assertTrue(update.linked.isEmpty())
    }
}
