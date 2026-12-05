package com.example.chatagent.feature.chat.retrieval.query

import org.json.JSONObject

data class NormalizedToolCall(val json: JSONObject, val changes: List<String>)

/** Structural compatibility only. Never guesses a tool, domain, condition or user consent. */
object ToolCallNormalizer {
    fun normalize(raw: String): NormalizedToolCall? = runCatching {
        val changes = mutableListOf<String>()
        var call = JSONObject(raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
        if (call.has("tool_calls")) {
            require(call.keys().asSequence().toSet() == setOf("tool_calls"))
            val calls = call.getJSONArray("tool_calls")
            require(calls.length() == 1) // Never drop additional requested actions.
            call = calls.getJSONObject(0)
            changes += "단일 tool_calls 포장 해제"
        }
        if (call.has("function")) {
            require(!call.has("tool"))
            when (val function = call.get("function")) {
                is String -> {
                    require(call.keys().asSequence().all { it in setOf("function", "arguments", "context", "id", "type") })
                    call.put("tool", function).remove("function")
                }
                is JSONObject -> {
                    require(call.keys().asSequence().all { it in setOf("function", "context", "id", "type") })
                    require(function.keys().asSequence().all { it in setOf("name", "arguments") })
                    val context = call.opt("context")
                    call = JSONObject().put("tool", function.getString("name")).put("arguments", function.get("arguments"))
                    if (context != null) call.put("context", context)
                }
                else -> error("Unsupported function shape")
            }
            call.remove("id")
            call.remove("type")
            changes += "function을 tool로 변환"
        }
        require(call.keys().asSequence().all { it in setOf("tool", "arguments", "context") })
        require(call.get("tool") is String)
        if (call.opt("arguments") is String) {
            call.put("arguments", JSONObject(call.getString("arguments")))
            changes += "문자열 arguments 해석"
        }
        val args = call.getJSONObject("arguments")
        if (call.getString("tool") == "recommend") {
            val fields = listOf("domains", "action", "sentiment", "evidence")
            val flat = fields.filter(args::has)
            if (flat.isNotEmpty()) {
                require(!args.has("recommend")) // Conflicting structures must be repaired by the model.
                val recommendation = JSONObject()
                flat.forEach { recommendation.put(it, args.remove(it)) }
                args.put("recommend", recommendation)
                changes += "추천 인자를 arguments.recommend로 이동"
            }
        }
        if (!call.has("context") && call.getString("tool") !in setOf("finish", "ask_user")) {
            call.put("context", "auto") // No forced keep/clear when the model omitted context.
            changes += "생략된 context에 기본값 auto 적용"
        }
        NormalizedToolCall(call, changes)
    }.getOrNull()
}
