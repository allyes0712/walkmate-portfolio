package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.NeighborhoodConversationResolver
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NeighborhoodConversationResolverTest {
    @Test fun groupsWalksByLegalDongInsteadOfFullStreetAddress() {
        val records = listOf(
            HistoryItem(isWalkRecord = true, locationAddress = "서울특별시 관악구 봉천동 예시 주소"),
            HistoryItem(isWalkRecord = true, locationAddress = "서울특별시 관악구 봉천동 예시 주소"),
            HistoryItem(isWalkRecord = true, locationAddress = "서울특별시 금천구 가산동 예시 주소"),
            HistoryItem(isWalkRecord = false, locationAddress = "서울특별시 금천구 가산동 예시 주소")
        )
        val answer = NeighborhoodConversationResolver.topWalkAnswer(records)
        assertTrue(answer.contains("봉천동이 산책 기록 2건"))
        assertFalse(answer.contains("738-181"))
    }

    @Test fun shortFollowUpInheritsNeighborhoodCountIntent() {
        assertEquals(
            NeighborhoodConversationResolver.Request.WalksIn("낙성대동", false),
            NeighborhoodConversationResolver.detect("낙성대동은?", "가장 많이 산책한 동네?",
                "저장된 주소의 법정동 기준으로는 봉천동이 가장 많아")
        )
        assertEquals(
            NeighborhoodConversationResolver.Request.WalksIn("낙성대동", true),
            NeighborhoodConversationResolver.detect("난 낙성대동에 사는데 2번밖에없어?", "낙성대동은?",
                "낙성대동은 기록에 봉천동에서 2번 갔던 곳이야")
        )
    }

    @Test fun unrelatedPlaceQuestionDoesNotBecomeWalkCount() {
        assertEquals(null, NeighborhoodConversationResolver.detect("낙성대동은?", "오늘 뭐 하지?", "안녕"))
    }
}
