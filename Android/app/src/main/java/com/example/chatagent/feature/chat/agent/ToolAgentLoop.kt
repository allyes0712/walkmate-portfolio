package com.example.chatagent.feature.chat.agent

import com.example.chatagent.feature.chat.retrieval.query.QueryDialogueTurn
import com.example.chatagent.feature.chat.retrieval.query.QueryToolAction
import com.example.chatagent.feature.chat.retrieval.query.QueryToolAgent
import com.example.chatagent.feature.chat.retrieval.query.ToolCallNormalizer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

data class AgentToolCall(val name: String, val action: QueryToolAction, val arguments: JSONObject)
data class AgentObservation(val json: JSONObject, val historyIds: List<String> = emptyList(), val routeId: String? = null)
data class AgentLoopResult(val text: String, val status: String, val observations: List<AgentObservation>)

/** Bounded decide/execute/observe loop. Tools never publish chat messages. */
class ToolAgentLoop(private val maxTools: Int = 3) {
    init { require(maxTools in 1..5) }
    suspend fun run(
        userText: String,
        dialogue: List<QueryDialogueTurn>,
        decide: suspend (transcript: String) -> String,
        execute: suspend (AgentToolCall, List<AgentObservation>) -> AgentObservation,
        onObservation: (String, String) -> Unit = { _, _ -> },
        onValidation: (Boolean, String?) -> Unit = { _, _ -> },
        onNormalization: (String) -> Unit = {}
    ): AgentLoopResult {
        val transcript = JSONArray()
        val observations = mutableListOf<AgentObservation>()
        val seen = mutableSetOf<String>()
        repeat(maxTools + 1) { step ->
            currentCoroutineContext().ensureActive()
            var parsed: JSONObject? = null
            var toolAction: QueryToolAction? = null
            // One repair per decision. Invalid output never reaches a tool.
            for (attempt in 0..1) {
                val raw = decide(transcript.toString())
                val normalized = ToolCallNormalizer.normalize(raw)
                val candidate = normalized?.json
                val tool = candidate?.optString("tool")
                val args = candidate?.optJSONObject("arguments")
                val requiresQuestion = observations.lastOrNull()?.json?.optString("status") == "needs_clarification"
                val terminal = (!requiresQuestion || tool == "ask_user") && tool in setOf("finish", "ask_user") && !args?.optString("text").isNullOrBlank()
                val sources = dialogue + observations.map { QueryDialogueTurn(false, it.json.toString()) }
                val action = if (!requiresQuestion && tool in setOf("search_history", "history_exists", "aggregate_history", "summarize_history", "recommend"))
                    QueryToolAgent.parse(candidate.toString(), userText, sources) else null
                if (terminal || action != null) {
                    onValidation(true, null)
                    if (normalized != null && normalized.changes.isNotEmpty()) {
                        onNormalization(normalized.changes.joinToString("; ") + "\n" + candidate)
                    }
                    // Repair diagnostics remain in UI trace, but no longer consume model context
                    // after a valid replacement has been accepted.
                    for (index in transcript.length() - 1 downTo 0) {
                        if (transcript.getJSONObject(index).optString("role") == "validation_error") transcript.remove(index)
                    }
                    parsed = candidate
                    toolAction = action
                    break
                }
                val reason = when {
                    requiresQuestion -> "직전 도구는 사용자 확인을 요구했습니다. ask_user와 arguments.text로 질문하세요."
                    candidate == null -> "단일 도구 JSON이 필요합니다. tool, context, arguments를 사용하고 여러 호출이나 충돌하는 인자를 넣지 마세요."
                    args == null -> "arguments 객체가 필요합니다."
                    tool in setOf("finish", "ask_user") -> "arguments.text에 비어 있지 않은 답변/질문을 넣으세요."
                    else -> buildList {
                        if (candidate.optString("context") !in setOf("keep", "clear", "auto")) add("context는 keep/clear/auto 중 하나가 필수입니다.")
                        if (args.length() == 0) add("arguments가 비었습니다. 요청의 기간/조건/출력/집계 인자를 채우세요.")
                        if (tool == "aggregate_history") add("request.aggregations에 operator와 field가 필요합니다. 빈도 순위는 top_count입니다.")
                        if (tool == "search_history") add("search_history는 query 문자열을 받지 않습니다. request.outputs와 date/time/activity/location 등의 evidence를 사용하세요. 예: {\"tool\":\"search_history\",\"context\":\"auto\",\"arguments\":{\"request\":{\"outputs\":[\"route\"]},\"date\":{\"evidence\":[\"사흘전\"],\"scope\":\"point\"}}}")
                        if (tool == "recommend") add("recommend.domains에 ROUTE/MUSIC/OUTFIT을 지정하세요.")
                        add("근거는 현재 발화/최근 대화/도구 결과에 있는 문자열만 사용하세요.")
                    }.joinToString(" ")
                }
                onValidation(false, reason)
                transcript.put(JSONObject().put("role", "validation_error")
                    .put("rejected_output", raw.take(800)).put("message", reason))
            }
            val decision = parsed ?: return AgentLoopResult("도구 호출을 해석하지 못했어요. 요청을 다시 알려주세요.", "INVALID_DECISION", observations)
            val name = decision.getString("tool")
            val args = decision.getJSONObject("arguments")
            if (name == "finish" || name == "ask_user") {
                return AgentLoopResult(args.getString("text").take(4000), name, observations)
            }
            if (step == maxTools) return AgentLoopResult("도구 호출 한도에 도달했어요. 요청 범위를 조금 좁혀주세요.", "TOOL_LIMIT", observations)
            val action = checkNotNull(toolAction)
            val fingerprint = "$name:${action.query}:${args.optJSONArray("history_ids")}:${args.optJSONArray("exclude_history_ids")}:${args.optString("reference_history_id")}"
            if (!seen.add(fingerprint)) return AgentLoopResult("같은 도구 호출이 반복되어 중단했어요. 조건을 조금 더 알려주세요.", "REPEATED_TOOL", observations)
            transcript.put(JSONObject().put("role", "assistant").put("call", decision))
            val observation = try {
                execute(AgentToolCall(name, action, args), observations.toList())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                AgentObservation(JSONObject().put("status", "error").put("message", "도구 실행에 실패했습니다. 성공으로 답하지 마세요."))
            }
            currentCoroutineContext().ensureActive()
            observations += observation
            transcript.put(JSONObject().put("role", "tool").put("name", name).put("result", observation.json))
            onObservation(name, observation.json.toString())
        }
        error("unreachable")
    }
}
