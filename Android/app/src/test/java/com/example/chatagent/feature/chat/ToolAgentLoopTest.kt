package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.agent.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ToolAgentLoopTest {
    private val search = """{"tool":"search_history","context":"auto","arguments":{"request":{"outputs":["record"]}}}"""
    private val recommend = """{"tool":"recommend","context":"auto","arguments":{"recommend":{"domains":["ROUTE"]},"reference_history_id":"found"}}"""
    private val finish = """{"tool":"finish","arguments":{"text":"찾은 기록을 바탕으로 추천했어요."}}"""

    @Test fun observesEachToolBeforeChoosingNextAndFinishes() = runTest {
        val decisions = ArrayDeque(listOf(search, recommend, finish))
        val calls = mutableListOf<String>()
        val prompts = mutableListOf<String>()
        val result = ToolAgentLoop().run("경로 찾아서 추천해줘", emptyList(), decide = {
            prompts += it; decisions.removeFirst()
        }, execute = { call, observations ->
            calls += call.name
            if (calls.size == 2) assertEquals(listOf("found"), observations.single().historyIds)
            AgentObservation(JSONObject().put("status", "ok").put("id", "found"), listOf("found"))
        })
        assertEquals(listOf("search_history", "recommend"), calls)
        assertTrue(prompts[1].contains("found"))
        assertTrue(prompts[2].contains("recommend"))
        assertEquals("finish", result.status)
    }
    @Test fun stopsRepeatedCallWithoutExecutingAgain() = runTest {
        var calls = 0
        val result = ToolAgentLoop().run("기록", emptyList(), { search }, { _, _ ->
            calls++; AgentObservation(JSONObject().put("status", "no_match"))
        })
        assertEquals(1, calls)
        assertEquals("REPEATED_TOOL", result.status)
    }
    @Test fun enforcesToolBudget() = runTest {
        var decisions = 0
        var calls = 0
        val result = ToolAgentLoop(1).run("기록", emptyList(), { if (decisions++ == 0) search else recommend }, { _, _ ->
            calls++; AgentObservation(JSONObject().put("status", "ok"))
        })
        assertEquals(1, calls)
        assertEquals("TOOL_LIMIT", result.status)
    }
    @Test fun invalidDecisionGetsOneRepairAndNeverExecutes() = runTest {
        var decisions = 0
        val result = ToolAgentLoop().run("안녕", emptyList(), { decisions++; "{broken" }, { _, _ -> error("must not execute") })
        assertEquals(2, decisions)
        assertEquals("INVALID_DECISION", result.status)
    }
    @Test fun toolFailureReturnsObservationForClarification() = runTest {
        var decisions = 0
        val result = ToolAgentLoop().run("기록", emptyList(), {
            if (decisions++ == 0) search else {
                assertTrue(it.contains("error"))
                """{"tool":"ask_user","arguments":{"text":"다시 시도할까요?"}}"""
            }
        }, { _, _ -> throw IllegalStateException("private details") })
        assertEquals("ask_user", result.status)
        assertFalse(result.observations.single().json.toString().contains("private details"))
    }
    @Test fun clarificationCannotBeBypassedWithAnotherTool() = runTest {
        var decisions = 0
        var calls = 0
        val result = ToolAgentLoop().run("내일 추천", emptyList(), {
            decisions++; if (decisions == 1) recommend else search
        }, { _, _ -> calls++; AgentObservation(JSONObject().put("status", "needs_clarification")) })
        assertEquals(1, calls)
        assertEquals("INVALID_DECISION", result.status)
    }
    @Test fun cancellationIsNotConvertedToToolError() = runTest {
        val failure = runCatching { ToolAgentLoop().run("기록", emptyList(), { search }, { _, _ -> throw CancellationException("stop") }) }.exceptionOrNull()
        assertTrue(failure is CancellationException)
    }
}
