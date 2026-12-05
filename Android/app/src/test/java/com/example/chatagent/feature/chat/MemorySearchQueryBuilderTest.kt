package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.context.MemorySearchQueryBuilder
import com.example.chatagent.feature.chat.domain.ChatMessage
import org.junit.Assert.*
import org.junit.Test

class MemorySearchQueryBuilderTest {
    @Test fun combinesLastFourMessagesAndCurrentWithoutProgressOrDuplication() {
        val messages = (1..6).map { ChatMessage(id = "$it", text = "message-$it", isUser = it % 2 == 1) } +
            ChatMessage(id = "current", text = "걔 무슨 색이었지?", isUser = true) +
            ChatMessage(id = "placeholder", text = "생각 중", isUser = false)
        val query = MemorySearchQueryBuilder.build("걔 무슨 색이었지?", messages, "current", "placeholder")
        assertEquals("사용자: message-3\nAI: message-4\n사용자: message-5\nAI: message-6\n사용자(현재): 걔 무슨 색이었지?", query)
    }

    @Test fun firstTurnDoesNotIncludeGreetingAndStandaloneMessagesStillUseHistory() {
        val greeting = ChatMessage(text = "산책하자", isUser = false)
        assertEquals("사용자(현재): 고양이", MemorySearchQueryBuilder.build("고양이", listOf(greeting)))
        val old = ChatMessage(text = "고양이 이야기", isUser = true)
        assertTrue(MemorySearchQueryBuilder.build("오늘 음악 듣자", listOf(old)).contains("고양이 이야기"))
    }

    @Test fun longMessagesAreBoundedAndCurrentEndingSurvives() {
        val history = (1..4).map { ChatMessage(text = "가".repeat(2000), isUser = it % 2 == 1) }
        val query = MemorySearchQueryBuilder.build("나".repeat(2000) + "마지막 질문", history)
        assertTrue(query.length < 1700)
        assertTrue(query.endsWith("마지막 질문"))
        assertEquals(5, query.lines().size)
    }
}
