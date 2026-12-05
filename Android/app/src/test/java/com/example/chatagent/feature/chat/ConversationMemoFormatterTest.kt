package com.example.chatagent.feature.chat

import com.example.chatagent.feature.memory.summary.ConversationMemoFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationMemoFormatterTest {
    @Test
    fun append_preservesExistingMemoAndAddsDatedSummary() {
        val result = ConversationMemoFormatter.append(
            existingNote = "원래 작성한 메모",
            summary = "  대화에서 정리한 내용  ",
            dateLabel = "2026-09-05 12:30"
        )

        assertTrue(result.startsWith("원래 작성한 메모\n\n"))
        assertTrue(result.contains("[AI 대화 정리 · 2026-09-05 12:30]"))
        assertTrue(result.endsWith("대화에서 정리한 내용"))
    }

    @Test
    fun append_usesSummaryDirectlyWhenMemoIsEmpty() {
        assertEquals(
            "[AI 대화 정리 · 2026-09-05 12:30]\n새 메모",
            ConversationMemoFormatter.append("", "새 메모", "2026-09-05 12:30")
        )
    }

}
