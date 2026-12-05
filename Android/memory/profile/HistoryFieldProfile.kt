package com.example.chatagent.feature.memory.profile

import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.domain.FieldRecordRouting

/** A read-time profile projection of observed, one-off facts. No model pass or new table is needed. */
object HistoryFieldProfile {
    val fields = FieldRecordRouting.supportedFields.toList()

    fun group(records: List<ConversationFieldRecordSnapshot>, now: Long,
              limitPerField: Int = 3): Map<String, List<ConversationFieldRecordSnapshot>> =
        fields.associateWith { field ->
            records.asSequence()
                .filter { it.field == field && it.sourceMessageCreatedAt <= now && it.expression.isNotBlank() }
                .sortedByDescending { it.sourceMessageCreatedAt }
                .distinctBy { it.id to it.historyId }
                .take(limitPerField.coerceAtLeast(0))
                .toList()
        }

    /** Only explicit feedback tied to a candidate's History ID may affect its rank. */
    fun routeScore(records: List<ConversationFieldRecordSnapshot>, historyIds: Set<String>, now: Long): Double {
        if (historyIds.isEmpty()) return 0.0
        return records.asSequence()
            .filter { it.field in setOf("LOCATION", "ROUTE", "WALK") && it.historyId in historyIds }
            .filter { it.sourceMessageCreatedAt <= now }
            .distinctBy { it.id }
            .sumOf { sentimentScore(it.sentiment) }
            .coerceIn(-2.0, 2.0)
    }

    /** Media feedback needs an identified song; merely sharing a walk is not enough. */
    fun songScore(records: List<ConversationFieldRecordSnapshot>, title: String,
                  historyIds: Set<String>, now: Long): Double {
        val song = title.trim().lowercase()
        if (song.length < 2 || historyIds.isEmpty()) return 0.0
        return records.asSequence()
            .filter { it.field == "MEDIA" && it.historyId in historyIds && it.sourceMessageCreatedAt <= now }
            .filter { record ->
                val evidence = "${record.expression} ${record.sourceEvidence} ${record.entityLabel.orEmpty()}".lowercase()
                song in evidence
            }
            .distinctBy { it.id }
            .sumOf { sentimentScore(it.sentiment) }
            .coerceIn(-2.0, 2.0)
    }

    private fun sentimentScore(value: String?): Double = when (value?.lowercase()) {
        "positive" -> 1.0
        "negative" -> -1.0
        else -> 0.0
    }
}
