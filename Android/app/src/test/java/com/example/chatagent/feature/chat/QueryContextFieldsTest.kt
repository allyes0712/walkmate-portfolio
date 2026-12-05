package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.prompt.QueryContextFields
import com.example.chatagent.feature.chat.retrieval.query.*
import org.junit.Assert.*
import org.junit.Test

class QueryContextFieldsTest {
    @Test fun fieldsComeFromConditionsOutputsAndTemporalEvidenceOnly() {
        assertTrue(QueryContextFields.from(null).isEmpty())
        assertTrue(QueryContextFields.from(ExtractedSearchQuery()).isEmpty())
        val query = ExtractedSearchQuery(
            request = QueryRequest(outputs = listOf("MEDIA")),
            conditions = listOf(QueryCondition("weather", "맑음", "맑은 날")),
            dateEvidence = listOf("어제"))
        assertEquals(setOf("MEDIA", "WEATHER", "DATE"), QueryContextFields.from(query))
    }
}
