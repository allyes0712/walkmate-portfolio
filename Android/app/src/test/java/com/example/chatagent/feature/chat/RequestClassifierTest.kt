package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.query.RequestClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RequestClassifierTest {
    @Test
    fun pastEventWeatherQuestionIsRetrieveEvenWhenModelSaysConversation() {
        val result = RequestClassifier.parse(
            "{\"type\":\"conversation\"}",
            "odd들으면서 산책한 날 날씨가 어땠지?"
        )

        assertEquals("retrieve", result?.type)
        assertEquals("conversation", result?.correctedFrom)

        val colloquial = RequestClassifier.parse(
            "{\"type\":\"conversation\"}",
            "odd 들으면서 산책한 날 날씨가 어땠어?"
        )
        assertEquals("retrieve", colloquial?.type)
    }

    @Test
    fun pastEventStatementRemainsConversation() {
        val result = RequestClassifier.parse(
            "{\"type\":\"conversation\"}",
            "odd들으면서 산책한 날 날씨가 좋았어"
        )

        assertEquals("conversation", result?.type)
        assertNull(result?.correctedFrom)
    }

    @Test
    fun forwardLookingQuestionIsNotReclassified() {
        val result = RequestClassifier.parse(
            "{\"type\":\"conversation\"}",
            "그때 어디 갈까?"
        )

        assertEquals("conversation", result?.type)
    }
}
