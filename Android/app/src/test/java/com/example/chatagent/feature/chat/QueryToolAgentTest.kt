package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.query.QueryToolAgent
import com.example.chatagent.feature.chat.retrieval.query.QueryDialogueTurn
import org.junit.Assert.*
import org.junit.Test

class QueryToolAgentTest {
    @Test fun whitespaceOnlyEvidenceIsAlignedToActualSourceWithoutChangingMeaning() {
        val raw = """{"tool":"search_history","context":"auto","arguments":{"request":{"outputs":["route"]},"date":{"evidence":["사흘 전"],"scope":"point"},"activity":{"evidence":["걸었던"]}}}"""
        assertEquals(listOf("사흘전"), QueryToolAgent.parse(raw,"사흘전에 걸었던 길 찾아줘")!!.query.dateEvidence)
        assertNull(QueryToolAgent.parse(raw,"이틀전에 걸었던 길 찾아줘"))
    }

    @Test fun searchKeepsOriginalDateAndOutput() {
        val action = QueryToolAgent.parse("""{"tool":"search_history","context":"auto","arguments":{"request":{"outputs":["media"]},"date":{"evidence":["어제"],"scope":"point"}}}""", "어제 들은 노래는?")!!
        assertEquals("retrieve", action.query.request.type)
        assertEquals(listOf("어제"), action.query.dateEvidence)
        assertEquals(listOf("MEDIA"), action.query.request.outputs)
    }
    @Test fun clearConversationNeedsNoSearchConditions() {
        val action = QueryToolAgent.parse("""{"tool":"continue_conversation","context":"clear","arguments":{}}""", "다른 얘기 하자")!!
        assertTrue(action.clearContext)
        assertEquals("conversation", action.query.request.type)
    }
    @Test fun rejectsUnknownToolFabricatedEvidenceAndIncompleteAggregate() {
        assertNull(QueryToolAgent.parse("""{"tool":"delete_history","context":"auto","arguments":{}}""", "삭제"))
        assertNull(QueryToolAgent.parse("""{"tool":"search_history","context":"auto","arguments":{"location":{"evidence":["부산"]}}}""", "서울 기록"))
        assertNull(QueryToolAgent.parse("""{"tool":"aggregate_history","context":"auto","arguments":{}}""", "총 몇 번?"))
        assertNull(QueryToolAgent.parse("{broken", "안녕"))
    }
    @Test fun rejectsUnknownOutputAndAggregationOperator() {
        assertNull(QueryToolAgent.parse("""{"tool":"search_history","context":"auto","arguments":{"request":{"outputs":["password"]}}}""", "기록 찾아줘"))
        assertNull(QueryToolAgent.parse("""{"tool":"aggregate_history","context":"auto","arguments":{"request":{"aggregations":[{"operator":"execute","field":"record"}]}}}""", "총 몇 번?"))
    }
    @Test fun recommendationRetainsDomainAndFollowUpAction() {
        val action = QueryToolAgent.parse("""{"tool":"recommend","context":"keep","arguments":{"recommend":{"domains":["MUSIC"],"action":"ALTERNATIVE","sentiment":"NONE"}}}""", "다른 노래 추천해줘")!!
        assertEquals("recommend", action.query.request.type)
        assertEquals(listOf("MUSIC"), action.query.recommend.domains)
        assertEquals("ALTERNATIVE", action.query.recommend.action)
    }
    @Test fun argumentsCannotOverrideChosenTool() {
        val action = QueryToolAgent.parse("""{"tool":"continue_conversation","context":"keep","arguments":{"request":{"type":"recommend"}}}""", "안녕")!!
        assertEquals("conversation", action.query.request.type)
    }

    @Test fun acceptanceCanInheritRecommendationConditionFromRecentAssistant() {
        val history = listOf(QueryDialogueTurn(true, "음악 추천해줘"), QueryDialogueTurn(false, "재즈로 추천해줄까?"))
        val raw = """{"tool":"recommend","context":"keep","arguments":{"recommend":{"domains":["MUSIC"]},"media":{"evidence":["재즈"]}}}"""
        assertNull(QueryToolAgent.parse(raw, "응"))
        assertEquals("재즈", QueryToolAgent.parse(raw, "응", history)!!.query.conditions.single().value)
        assertNull(QueryToolAgent.parse(raw.replace("재즈", "클래식"), "응", history))
        assertNull(QueryToolAgent.parse(raw.replace("keep", "clear"), "응", history))
    }

    @Test fun followUpSearchRetainsPreviouslyStatedDate() {
        val history = listOf(QueryDialogueTurn(true, "어제 산책 기록"), QueryDialogueTurn(false, "노래를 찾아볼까?"))
        val action = QueryToolAgent.parse("""{"tool":"search_history","context":"keep","arguments":{"request":{"outputs":["media"]},"date":{"evidence":["어제"],"scope":"point"}}}""", "응", history)!!
        assertEquals(listOf("어제"), action.query.dateEvidence)
    }

    @Test fun acceptsNormalizedAggregateFields() {
        val action = QueryToolAgent.parse("""{"tool":"aggregate_history","context":"auto","arguments":{"request":{"outputs":["media"],"aggregations":[{"operator":"top_count","field":"media","limit":1}]},"date":{"evidence":["지난주"],"scope":"point"}}}""", "지난주 가장 많이 들은 음악")!!
        assertEquals("MEDIA", action.query.request.aggregations.single().field)
        assertEquals("top_count", action.query.request.aggregations.single().operator)
    }
}
