package com.example.chatagent.feature.chat.agent

import org.json.JSONObject

enum class ContextAction { KEEP, SEARCH, CLEAR }
data class ContextAgentPlan(val history: ContextAction, val profile: ContextAction,
    val extractMemory: Boolean, val evidence: String) {
    companion object {
        fun parse(raw: String, userText: String): ContextAgentPlan? = runCatching {
            val root = JSONObject(raw.trim())
            require(root.keys().asSequence().toSet() == setOf("tool", "arguments"))
            require(root.getString("tool") == "manage_context")
            val args = root.getJSONObject("arguments")
            require(args.keys().asSequence().toSet() == setOf("history", "profile", "update", "evidence"))
            val history = ContextAction.valueOf(args.getString("history").uppercase())
            val profile = ContextAction.valueOf(args.getString("profile").uppercase())
            val update = args.getString("update")
            require(update in setOf("none", "extract"))
            val evidence = args.getString("evidence")
            require(update != "extract" || (evidence.isNotBlank() && evidence in userText))
            ContextAgentPlan(history, profile, update == "extract", evidence)
        }.getOrNull()
    }
}
