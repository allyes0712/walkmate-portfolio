package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.agent.*
import com.example.chatagent.feature.chat.retrieval.query.*
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ToolCallNormalizerTest {
    private val flat = """{"tool":"recommend","arguments":{"domains":["ROUTE"],"action":"NEW","sentiment":"NONE"}}"""
    private val wrapped = """{"tool_calls":[{"function":"recommend","arguments":{"domains":["ROUTE"],"action":"NEW","sentiment":"NONE"}}]}"""
    @Test fun actualPhoneFailuresExecuteWithoutRepairAndObserveBeforeFinishing() = runTest {
        for (raw in listOf(flat, wrapped)) {
            var decisions = 0
            var executions = 0
            val normalized = mutableListOf<String>()
            val result = ToolAgentLoop().run("산책 길 추천해줘", emptyList(), decide = {
                if (decisions++ == 0) raw else {
                    assertTrue(it.contains("route-found"))
                    """{"tool":"finish","arguments":{"text":"추천했어요"}}"""
                }
            }, execute = { call, _ ->
                executions++
                assertEquals("recommend", call.name)
                assertEquals(listOf("ROUTE"), call.action.query.recommend.domains)
                assertEquals("NEW", call.action.query.recommend.action)
                assertFalse(call.action.clearContext)
                AgentObservation(JSONObject().put("status","ok").put("route","route-found"))
            }, onNormalization = normalized::add)
            assertEquals("finish", result.status)
            assertEquals(1, executions)
            assertEquals(2, decisions)
            assertEquals(1, normalized.size)
        }
    }
    @Test fun standardFunctionEnvelopeAndStringArgumentsKeepConstraints() {
        val args = JSONObject("""{"domains":["ROUTE"],"date":{"evidence":["내일"]},"exclude_history_ids":["a"]}""")
        val raw = JSONObject().put("tool_calls", org.json.JSONArray().put(JSONObject()
            .put("type","function").put("id","call1").put("function",JSONObject()
                .put("name","recommend").put("arguments",args.toString())))).toString()
        val normalized = ToolCallNormalizer.normalize(raw)!!
        assertEquals("a", normalized.json.getJSONObject("arguments").getJSONArray("exclude_history_ids").getString(0))
        assertEquals(listOf("내일"), QueryToolAgent.parse(raw,"내일 산책 추천")!!.query.dateEvidence)
    }
    @Test fun ambiguousWrappersAndInvalidArgumentsAreNotSilentlyDropped() {
        val invalid = listOf(
            """{"tool_calls":[$flat,$flat]}""",
            """{"tool_calls":[$flat],"tool":"search_history"}""",
            """{"tool":"recommend","arguments":{"domains":["ROUTE"],"recommend":{"domains":["MUSIC"]}}}""",
            """{"tool":"recommend","arguments":{},"date":{"evidence":["내일"]}}"""
        )
        invalid.forEach { assertNull(it, ToolCallNormalizer.normalize(it)) }
        assertNull(QueryToolAgent.parse(flat.replace("recommend","delete_history"),"추천"))
        assertNull(QueryToolAgent.parse(flat.replace("\"arguments\"", "\"context\":\"invalid\",\"arguments\""),"추천"))
        assertNull(QueryToolAgent.parse(flat.replace("\"domains\"", "\"location\":{\"evidence\":[\"부산\"]},\"domains\""),"서울 추천"))
    }
    @Test fun normalizedCallStillCannotBypassUserClarification() = runTest {
        var calls = 0
        val result = ToolAgentLoop().run("내일 추천",emptyList(),{ wrapped },{ _, _ ->
            calls++
            AgentObservation(JSONObject().put("status","needs_clarification"))
        })
        assertEquals(1,calls)
        assertEquals("INVALID_DECISION",result.status)
    }
}
