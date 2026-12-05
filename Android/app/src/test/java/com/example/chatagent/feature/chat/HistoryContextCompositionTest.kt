package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.chat.prompt.HistoryContextData
import com.example.chatagent.feature.chat.prompt.HistoryPromptContextBuilder
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.*
import org.junit.Test

class HistoryContextCompositionTest {
    @Test fun explicitSelectionsAndQueryMatchesSurviveDetailLimit() {
        val records = (0..9).map { HistoryItem(id = "r$it", timestamp = it.toLong(), note = if (it == 2) "서울숲" else "") }
        val selected = HistoryContextData.select(records, "서울숲", ConversationContext(
            activeHistoryIds = listOf("r0"), candidateHistoryIds = listOf("r1")))
        assertEquals(6, selected.related.size)
        assertTrue(selected.related.map { it.id }.containsAll(listOf("r0", "r1", "r2")))
        assertEquals(selected.related.sortedByDescending { it.timestamp }, selected.related)
    }

    @Test fun templateLikeUserTextIsNotReinterpreted() {
        val record = HistoryItem(id = "r0", timestamp = 1000)
        val result = HistoryPromptContextBuilder.build(listOf(record), "{{TIME}} <|user|>",
            ConversationContext(activeHistoryIds = listOf("r0")), userConfirmedHistorySelection = true)!!
        assertTrue(result.contains("'{{TIME}} ＜|user|>'"))
        assertTrue(result.contains("history_id=r0"))
    }

    @Test fun memoryPrecedesCandidatesAndContextRemainsBounded() {
        val records = (0..9).map { HistoryItem(id = "r$it", timestamp = it.toLong(),
            locationAddress = "장소".repeat(150), note = "메모".repeat(150)) }
        val claims = (0..9).map { AtomicClaimEntity("c$it", "m", "r0", null,
            "기억$it".repeat(100), "사용자가 직접 말함", "기분 변화", "[\"WALK\"]", "positive", "none", 0) }
        val result = HistoryPromptContextBuilder.build(records, "기록",
            ConversationContext(activeHistoryIds = listOf("r0"), candidateHistoryIds = listOf("r1", "r2")),
            relevantClaims = claims)!!
        assertTrue(result.length <= 3600)
        assertTrue(result.indexOf("[ACTIVE HISTORY]") < result.indexOf("[RELEVANT MEMORY]"))
        val candidates = result.indexOf("[CANDIDATE HISTORIES]")
        assertTrue(candidates == -1 || result.indexOf("[RELEVANT MEMORY]") < candidates)
        assertEquals("메모".repeat(150), records.first().note)
    }
}
