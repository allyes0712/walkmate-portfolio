package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.ContextualRetrieveGate
import com.example.chatagent.feature.chat.retrieval.HistoryRequestType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextualRetrieveGateTest {
    @Test fun keepsActiveForDeclarativeCoffeeExperienceMisclassifiedAsRetrieve() {
        assertTrue(
            ContextualRetrieveGate.shouldKeepActiveAsConversation(
                "카페가서 라떼 테이크아웃해오고 금방 돌아왔다..",
                HistoryRequestType.RETRIEVE,
                listOf("active")
            )
        )
    }

    @Test fun allowsExplicitRecordLookupAndSwitch() {
        assertFalse(
            ContextualRetrieveGate.shouldKeepActiveAsConversation(
                "카페에서 라떼 마신 기록 보여줘",
                HistoryRequestType.RETRIEVE,
                listOf("active")
            )
        )
        assertFalse(
            ContextualRetrieveGate.shouldKeepActiveAsConversation(
                "그 기록 말고 다른 기록으로 넘어가자",
                HistoryRequestType.RETRIEVE,
                listOf("active")
            )
        )
    }

    @Test fun allowsLatestRecordReferenceAndDoesNotGuardWithoutActiveContext() {
        assertFalse(
            ContextualRetrieveGate.shouldKeepActiveAsConversation(
                "방금 기록도 했어!",
                HistoryRequestType.RETRIEVE,
                listOf("active")
            )
        )
        assertFalse(
            ContextualRetrieveGate.shouldKeepActiveAsConversation(
                "카페가서 라떼 사왔어",
                HistoryRequestType.RETRIEVE,
                emptyList()
            )
        )
    }
}
