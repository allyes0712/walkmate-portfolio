package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.agent.AgentLoopPromptBuilder
import org.junit.Assert.*
import org.junit.Test

class AgentLoopPromptBuilderTest {
    @Test fun promptIncludesLatestToolResultAndRequest() {
        val prompt = AgentLoopPromptBuilder.build("산책", emptyList(), "active=[]",
            """[{"role":"tool","name":"search_history","result":{"status":"ok","records":[{"id":"h1","location":"봉천"}]}}]""")!!
        assertTrue(prompt.contains("h1"))
        assertTrue(prompt.contains("USER: 산책"))
    }
    @Test fun refusesOversizedLatestEvidenceInsteadOfTruncatingIt() {
        val transcript = org.json.JSONArray().put(org.json.JSONObject().put("role", "tool").put("result",
            org.json.JSONObject().put("status", "ok").put("answer", "가".repeat(10000)))).toString()
        assertNull(AgentLoopPromptBuilder.build("요약", emptyList(), "", transcript))
    }
}
