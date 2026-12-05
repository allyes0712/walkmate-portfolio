package com.example.chatagent.feature.memory

import com.example.chatagent.feature.memory.domain.FieldRecordRouting

import com.example.chatagent.feature.memory.extraction.ExtractedAtomicClaim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldRecordRoutingTest {
    private fun claim(type: String, fields: List<String>) = ExtractedAtomicClaim(
        expression = "오늘 더워서 산책하기 힘들었다",
        reason = "오늘 너무 더워서 산책하기 힘들더라",
        topic = "더위",
        historyFields = fields,
        sentiment = "negative",
        historyId = null,
        profileType = type
    )

    @Test fun oneOffMultiFieldFactHasDistinctTagsAndGraphMemory() {
        val fact = claim("none", listOf("WEATHER", "WALK", "WEATHER"))
        assertEquals(listOf("WEATHER", "WALK"), FieldRecordRouting.tagsFor(fact))
        assertTrue(FieldRecordRouting.keepsAtomicMemory(fact))
    }

    @Test fun enduringPreferenceRemainsAtomicEvenWhenLinkedToFields() {
        val preference = claim("preference", listOf("WEATHER", "WALK"))
        assertTrue(FieldRecordRouting.tagsFor(preference).isEmpty())
        assertTrue(FieldRecordRouting.keepsAtomicMemory(preference))
    }

    @Test fun unsupportedFieldIsKeptAsMemoryToAvoidLosingTheFact() {
        val photo = claim("none", listOf("PHOTO"))
        assertTrue(FieldRecordRouting.keepsAtomicMemory(photo))
    }
}
