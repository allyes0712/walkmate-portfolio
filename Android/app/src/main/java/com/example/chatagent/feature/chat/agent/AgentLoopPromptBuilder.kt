package com.example.chatagent.feature.chat.agent

import com.example.chatagent.capability.ai.prompt.ModelPromptFormatter
import com.example.chatagent.capability.ai.prompt.PromptRepository
import com.example.chatagent.feature.chat.retrieval.query.QueryDialogueTurn
import org.json.JSONArray
import org.json.JSONObject

/** Keep JSON valid and preserve IDs/status; old bulky payloads can be summarized within the 2K context. */
object AgentLoopPromptBuilder {
    fun build(text: String, dialogue: List<QueryDialogueTurn>, state: String, transcript: String): String? {
        val turns = dialogue.toMutableList()
        val events = JSONArray(transcript)
        fun render() = PromptRepository.render("retrieval/tool_agent_loop", mapOf(
            "USER_MESSAGE" to text, "CONTEXT" to state,
            "DIALOGUE" to turns.joinToString("\n") { "${if (it.isUser) "user" else "assistant"}: ${it.text}" },
            "TRANSCRIPT" to events.toString()
        ))
        fun fits(body: String) = ModelPromptFormatter.estimatedTokenCount(body) <= 1450
        var body = render()
        if (fits(body)) return body
        // Old results keep their actual records' IDs/locations and status. Latest result stays intact.
        val toolIndices = (0 until events.length()).filter { events.getJSONObject(it).optString("role") == "tool" }
        for (index in toolIndices.dropLast(1)) {
            val event = events.getJSONObject(index)
            val result = event.getJSONObject("result")
            val records = result.optJSONArray("records") ?: JSONArray()
            val summary = JSONObject().put("status", result.optString("status")).put("summarized", true)
                .put("records", JSONArray((0 until records.length()).map { i ->
                    val record = records.getJSONObject(i)
                    JSONObject().put("id", record.optString("id")).put("location", record.optString("location"))
                }))
            result.opt("route_id")?.let { summary.put("route_id", it) }
            event.put("result", summary)
            body = render()
            if (fits(body)) return body
        }
        // Retain the most recent exchange, including a confirmation proposal.
        while (turns.size > 2) {
            turns.removeAt(0)
            body = render()
            if (fits(body)) return body
        }
        // Never truncate current user constraints or the latest tool's evidence to force a call.
        return null
    }
}
