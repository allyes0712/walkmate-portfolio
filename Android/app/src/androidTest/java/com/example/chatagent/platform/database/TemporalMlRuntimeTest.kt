package com.example.chatagent.platform.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalEvidence
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalMlInterpreter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TemporalMlRuntimeTest {
    @Test fun koreanDurationRunsOnAndroid() {
        val result = TemporalMlInterpreter.interpret(TemporalEvidence(dateEvidence = listOf("삼일전")))
        assertTrue(result.prompt, result.semanticEvidence.isEmpty())
        assertEquals(result.prompt, 3, result.conditions.single().amount)
        assertEquals("day", result.conditions.single().unit)
    }
}
