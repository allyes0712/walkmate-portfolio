package com.example.chatagent.feature.memory.summary

object ConversationMemoFormatter {
    fun append(existingNote: String, summary: String, dateLabel: String): String {
        val summaryBlock = "[AI 대화 정리 · $dateLabel]\n${summary.trim()}"
        return if (existingNote.isBlank()) {
            summaryBlock
        } else {
            "${existingNote.trim()}\n\n$summaryBlock"
        }
    }

}
