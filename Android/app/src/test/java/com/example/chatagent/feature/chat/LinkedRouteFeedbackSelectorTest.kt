package com.example.chatagent.feature.chat

import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.chat.recommendation.LinkedRouteFeedbackSelector
import org.junit.Assert.assertEquals
import org.junit.Test
import com.example.chatagent.feature.chat.recommendation.RecommendationContext
import com.example.chatagent.feature.chat.recommendation.RecommendationDomain
import com.example.chatagent.feature.chat.recommendation.RecommendationProfile
import com.example.chatagent.feature.chat.recommendation.RecommendationResponseData
import org.json.JSONObject

class LinkedRouteFeedbackSelectorTest {
    private fun record(id: String, field: String, historyId: String?, at: Long = 100L) =
        ConversationFieldRecordSnapshot(id, field, "message-$id", at, historyId, null, null,
            "expression-$id", "value-$id", "evidence-$id", "topic", "negative", at + 1)

    @Test fun usesOnlyLocationRouteAndWalkStatementsLinkedToSelectedHistories() {
        val records = listOf(
            record("location", "LOCATION", "selected"),
            record("route", "ROUTE", "related"),
            record("walk", "WALK", "selected"),
            record("unrelated", "LOCATION", "elsewhere"),
            record("unlinked", "ROUTE", null),
            record("weather", "WEATHER", "selected"),
            record("future", "WALK", "selected", 300L)
        )
        val selected = LinkedRouteFeedbackSelector.select(records, listOf("selected", "related"), 200L)
        assertEquals(setOf("location", "route", "walk"), selected.map { it.id }.toSet())
    }

    @Test fun limitCountsFactsAndKeepsAllOfTheirTags() {
        val copies = listOf("LOCATION", "WALK", "ROUTE").map { field -> record("same", field, "selected", 200L) }
        val selected = LinkedRouteFeedbackSelector.select(copies + record("older", "WALK", "selected"), listOf("selected"), 300L, 1)
        assertEquals(setOf("same"), selected.map { it.id }.toSet())
        assertEquals(setOf("LOCATION", "WALK", "ROUTE"), selected.map { it.field }.toSet())
        val payload = JSONObject(RecommendationResponseData.build(
            "추천해줘", setOf(RecommendationDomain.ROUTE), RecommendationContext(300L), null,
            emptyList(), emptyList(), RecommendationProfile(emptyList(), emptyList()), emptyList(), selected, "NEW"
        )).getJSONArray("linked_route_feedback")
        assertEquals(1, payload.length())
        assertEquals(3, payload.getJSONObject(0).getJSONArray("fields").length())
        assertEquals(3, payload.getJSONObject(0).getJSONObject("field_values").length())
    }
}
