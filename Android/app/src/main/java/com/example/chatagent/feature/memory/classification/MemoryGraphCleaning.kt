package com.example.chatagent.feature.memory.classification

import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.capability.ai.prompt.PromptRepository
import com.example.chatagent.capability.ai.prompt.ModelPromptFormatter
import org.json.JSONArray
import org.json.JSONObject

data class L2Candidate(val l1Key: String, val l1Label: String, val l2Key: String, val l2Label: String)
data class L2MergeGroup(val canonical: L2Candidate, val members: List<L2Candidate>)

object MemoryL2Cleaner {
    fun prompt(topics: List<L2Candidate>, modelPath: String,
               examplesByTopic: Map<Pair<String, String>, List<String>> = emptyMap()): String {
        require(topics.isNotEmpty() && topics.map { it.l1Key }.distinct().size == 1)
        val input = JSONArray().apply { topics.forEachIndexed { index, topic ->
            put(JSONObject().put("id", "t${index + 1}").put("l1", topic.l1Label).put("l2", topic.l2Label)
                .put("examples", JSONArray(examplesByTopic[topic.l1Key to topic.l2Key]
                    .orEmpty().take(1).map { it.take(80) })))
        } }
        return ModelPromptFormatter.formatPrompt(
            PromptRepository.render("memory/memory_l2_cleanup", mapOf("TOPICS_JSON" to input.toString())),
            systemPrompt = "같은 L1의 L2 동의어만 병합합니다. JSON 객체만 반환하세요.",
            enableContextualFollowUp = false, modelName = modelPath)
    }

    fun parse(raw: String, topics: List<L2Candidate>): List<L2MergeGroup> {
        val refs = topics.mapIndexed { index, topic -> "t${index + 1}" to topic }.toMap()
        val groups = jsonObject(raw).getJSONArray("groups")
        val used = mutableSetOf<String>()
        return (0 until groups.length()).map { index ->
            val item = groups.getJSONObject(index)
            val canonicalId = item.getString("canonical_id")
            val ids = when {
                item.has("member_ids") -> item.getJSONArray("member_ids").strings()
                item.has("member_id") -> listOf(item.getString("member_id"))
                else -> error("L2 그룹에 member_ids가 없습니다.")
            }
            require(ids.isNotEmpty() && canonicalId in ids) { "L2 대표 id가 그룹에 없습니다." }
            require(ids.all { it in refs && used.add(it) }) { "L2 id가 없거나 중복됐습니다." }
            L2MergeGroup(refs.getValue(canonicalId), ids.map(refs::getValue))
        }.also { require(used == refs.keys) { "L2 분류 결과에서 누락된 id가 있습니다." } }
    }

    fun retryPrompt(topics: List<L2Candidate>, modelPath: String): String {
        val input = JSONArray().apply { topics.forEachIndexed { index, topic ->
            put(JSONObject().put("id", "t${index + 1}").put("l2", topic.l2Label))
        } }
        return ModelPromptFormatter.formatPrompt(
            """다음 L2 중 같은 뜻인 것만 묶으세요. JSON 객체 하나만 출력하세요.
입력: $input
출력 형식: {"groups":[{"canonical_id":"t1","member_ids":["t1"]}]}
모든 입력 id를 정확히 한 번 사용하세요. 병합하지 않는 id도 단독 그룹으로 넣으세요.
member_ids는 항상 배열이어야 합니다. 설명 없이 JSON만 출력하세요.""",
            systemPrompt = "L2 동의어만 병합합니다. JSON 객체만 반환하세요.",
            enableContextualFollowUp = false, modelName = modelPath)
    }

    fun candidates(assignments: List<MemoryTopicAssignmentEntity>): List<L2Candidate> =
        assignments.distinctBy { it.l1Key to it.l2Key }
            .map { L2Candidate(it.l1Key, it.l1Label, it.l2Key, it.l2Label) }
            .sortedWith(compareBy({ it.l1Key }, { it.l2Key }))
}

data class L3Proposal(val sourceId: String, val targetId: String, val type: String, val sameScope: Boolean)

object MemoryL3Cleaner {
    private val types = setOf("EQUIVALENT", "CONTRADICTS", "REFINES", "SUPPLEMENTS", "OVERLAPS", "INDEPENDENT")
    private val symmetric = setOf("EQUIVALENT", "CONTRADICTS", "OVERLAPS")

    fun prompt(topic: L2Candidate, claims: List<AtomicClaimEntity>, times: Map<String, Long>, modelPath: String): String {
        // 실기기 평가와 앱이 같은 입력 상한에서 관계 판정을 중단하도록 프롬프트 생성 전에 검사한다.
        require(claims.size <= 12) { "${topic.l2Label}의 L3가 12개를 넘어 입력을 나눠야 합니다." }
        val input = JSONObject().put("l1", topic.l1Label).put("l2", topic.l2Label)
            .put("memories", JSONArray().apply { claims.forEachIndexed { index, claim ->
                put(JSONObject().put("id", "m${index + 1}").put("expression", claim.expression.take(120))
                    .put("reason", claim.reason.take(100)).put("profile_type", claim.profileType)
                    .put("effective_at_ms", times[claim.id] ?: claim.createdAt))
            } })
        return ModelPromptFormatter.formatPrompt(
            PromptRepository.render("memory/memory_l3_relations", mapOf("CLAIMS_JSON" to input.toString())),
            systemPrompt = "atomic memory 간 의미 관계와 동일 조건 여부만 판단합니다. JSON 객체만 반환하세요.",
            enableContextualFollowUp = false, modelName = modelPath)
    }

    fun parse(raw: String, claims: List<AtomicClaimEntity>): List<L3Proposal> {
        val refs = claims.mapIndexed { index, claim -> "m${index + 1}" to claim.id }.toMap()
        val rows = jsonObject(raw).getJSONArray("relations")
        val result = linkedMapOf<Triple<String, String, String>, L3Proposal>()
        val pairRelations = mutableMapOf<Pair<String, String>, L3Proposal>()
        for (index in 0 until rows.length()) {
            val row = rows.getJSONObject(index)
            val type = row.getString("type").uppercase()
            require(type in types) { "지원하지 않는 L3 관계: $type" }
            val source = refs[row.getString("source_id")] ?: error("입력에 없는 source_id")
            val target = refs[row.getString("target_id")] ?: error("입력에 없는 target_id")
            require(source != target) { "L3 자기 참조는 허용되지 않습니다." }
            if (type == "INDEPENDENT") continue
            val (from, to) = if (type in symmetric && source > target) target to source else source to target
            val proposal = L3Proposal(from, to, type, row.optBoolean("same_scope", false))
            val pair = if (from < to) Pair(from, to) else Pair(to, from)
            val prior = pairRelations[pair]
            require(prior == null || (prior.type == type && prior.sourceId == from &&
                prior.targetId == to && prior.sameScope == proposal.sameScope)) {
                "같은 L3 쌍에 서로 다른 관계가 지정됐습니다."
            }
            pairRelations[pair] = proposal
            val key = Triple(from, to, type)
            val old = result[key]
            require(old == null || old.sameScope == proposal.sameScope) { "같은 관계의 조건 판단이 서로 다릅니다." }
            result[key] = proposal
        }
        return result.values.toList()
    }

    /** SUPERSEDES is a deterministic outcome of a same-scope conflict and effective time. */
    fun resolve(topic: L2Candidate, proposals: List<L3Proposal>, times: Map<String, Long>, now: Long): List<MemoryClaimRelationEntity> {
        val result = mutableListOf<MemoryClaimRelationEntity>()
        proposals.forEach { relation ->
            if (relation.type == "CONTRADICTS" && !relation.sameScope) return@forEach
            result += MemoryClaimRelationEntity(topic.l1Key, topic.l2Key, relation.sourceId,
                relation.targetId, relation.type, now)
            if (relation.type == "CONTRADICTS" && relation.sameScope) {
                val sourceTime = times[relation.sourceId]
                val targetTime = times[relation.targetId]
                if (sourceTime != null && targetTime != null && sourceTime != targetTime) {
                    val (newer, older) = if (sourceTime > targetTime) relation.sourceId to relation.targetId
                        else relation.targetId to relation.sourceId
                    result += MemoryClaimRelationEntity(topic.l1Key, topic.l2Key, newer, older, "SUPERSEDES", now)
                }
            }
        }
        return result
    }
}

private fun jsonObject(raw: String): JSONObject {
    val start = raw.indexOf('{')
    val end = raw.lastIndexOf('}')
    require(start >= 0 && end > start) { "그래프 정리 JSON이 없습니다." }
    return JSONObject(raw.substring(start, end + 1))
}

private fun JSONArray.strings(): List<String> = (0 until length()).map(::getString)
