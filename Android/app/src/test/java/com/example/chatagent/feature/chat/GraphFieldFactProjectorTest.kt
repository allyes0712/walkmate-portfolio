package com.example.chatagent.feature.chat

import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.feature.memory.profile.GraphFieldFactProjector
import org.junit.Assert.assertEquals
import org.junit.Test

class GraphFieldFactProjectorTest {
    private fun claim(id: String, fields: String, at: Long = 1L) = AtomicClaimEntity(
        id, "message-$id", "history-1", null, "$id 사실", "$id 근거", id, fields,
        "neutral", "none", at
    )
    private fun topic(id: String) = MemoryTopicAssignmentEntity(id, "WEATHER", "날씨", "비", "비", 1L)

    @Test fun onlyGraphFactsWithExplicitFieldTagsBecomeFieldFacts() {
        val claims = listOf(claim("topic-only", "[]"), claim("live", "[\"WEATHER\"]"),
            claim("old", "[\"WEATHER\"]"), claim("unclassified", "[\"WEATHER\"]"))
        val relations = listOf(MemoryClaimRelationEntity(
            "WEATHER", "비", "live", "old", "SUPERSEDES", 2L))
        val details = listOf(ConversationFieldRecordSnapshot(
            "statement-live", "WEATHER", "message-live", 1L, "history-1",
            null, null, "live 사실", "비", "live 근거", "비", "neutral", 1L))

        val records = GraphFieldFactProjector.project(claims,
            listOf(topic("topic-only"), topic("live"), topic("old")), relations, details)

        assertEquals(listOf("live"), records.map { it.id })
        assertEquals("비", records.single().fieldValue)
    }

    @Test fun equivalentFactsKeepFieldMetadataWhenRepresentativeLacksTag() {
        val claims = listOf(claim("old", "[\"WALK\"]", 1L), claim("new", "[]", 2L))
        val relations = listOf(MemoryClaimRelationEntity(
            "ACTIVITY", "산책", "new", "old", "EQUIVALENT", 2L))
        val records = GraphFieldFactProjector.project(claims,
            listOf(topic("old"), topic("new")), relations, emptyList())

        assertEquals(listOf("new"), records.map { it.id })
        assertEquals("WALK", records.single().field)
    }

    @Test fun unresolvedConflictsDoNotEnterFieldProfile() {
        val claims = listOf(claim("cold", "[\"WEATHER\"]"),
            claim("hot", "[\"WEATHER\"]"))
        val relation = MemoryClaimRelationEntity(
            "WEATHER", "체감", "cold", "hot", "CONTRADICTS", 2L)

        val records = GraphFieldFactProjector.project(claims,
            claims.map { topic(it.id) }, listOf(relation), emptyList())

        assertEquals(emptyList<ConversationFieldRecordSnapshot>(), records)
    }
}
