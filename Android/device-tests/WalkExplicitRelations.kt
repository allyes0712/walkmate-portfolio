package com.example.chatagent.feature.chat

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.memory.classification.L2Candidate
import com.example.chatagent.feature.memory.classification.L3Proposal
import com.example.chatagent.feature.memory.classification.MemoryL3Cleaner
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.feature.memory.profile.AtomicMemoryTimePolicy
import com.example.chatagent.feature.memory.profile.GraphProfileProjector
import com.example.chatagent.platform.ai.runtime.LlamaEngineManager
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** 같은 기억·근거 시각·주제에서 관계 표시만 바꿔 검색과 답변에 미치는 영향을 측정한다. */
internal suspend fun prepareExplicitRelations(
    context: Context, model: File, base: List<AtomicClaimEntity>, frozen: List<MemoryTopicAssignmentEntity>,
    histories: Map<String, HistoryItem>, now: Long
): WalkUpdates {
    fun fixture(name: String): List<JSONObject> {
        val rows = InstrumentationRegistry.getInstrumentation().context.assets.open("memory_eval/$name")
            .bufferedReader().use { JSONArray(it.readText()) }
        return (0 until rows.length()).map(rows::getJSONObject)
    }
    val inputs = fixture("walk_updates.json").associateBy { it.getString("id") }
    val pairs = fixture("walk_relation_pairs.json")
    val baseClock = base.associate { it.id to AtomicMemoryTimePolicy.resolve(histories[it.historyId]?.timestamp, it.createdAt, it.createdAt) }
    val cases = JSONArray()
    val snapshots = mutableMapOf<String, WalkSnapshot>()
    val trials = JSONArray()
    val trace = JSONObject().put("model", model.name).put("trials", trials)
    val output = File(context.getExternalFilesDir(null), "walk-relation-preparation.json")
    val engine = LlamaEngineManager.getInstance(context)
    try {
        engine.loadModelAwait(model).getOrThrow()
        for ((pairIndex, pair) in pairs.withIndex()) {
            val id = pair.getString("scenario")
            val s = inputs.getValue(id)
            val old = base.single { it.id == s.getString("old") }
            val label = pair.getString("l2Label")
            val topic = L2Candidate(pair.getString("l1Key"), pair.getString("l1Label"), label.replace(" ", ""), label)
            val fresh = AtomicClaimEntity("${id}R", "${id}-controlled", null, null, pair.getString("newText"),
                pair.getString("newText"), label, "[]", "positive", "preference", now)
            val claims = base + fresh
            // 기존 48개 배정을 유지하고 새 기억에 기존 기억의 주제를 복사한다. 둘만 속한 공통 L2에서 L3를 실제 실행한다.
            require(frozen.none { it.l1Key == topic.l1Key && it.l2Key == topic.l2Key })
            val links = frozen + frozen.filter { it.claimId == old.id }.map {
                MemoryTopicAssignmentEntity(fresh.id, it.l1Key, it.l1Label, it.l2Key, it.l2Label, now)
            } + listOf(old, fresh).map {
                MemoryTopicAssignmentEntity(it.id, topic.l1Key, topic.l1Label, topic.l2Key, topic.l2Label, now)
            }
            for ((timeIndex, time) in listOf("newer", "tie").withIndex()) {
                val clock = baseClock + (fresh.id to if (time == "newer") now else baseClock.getValue(old.id))
                require(time != "newer" || clock.getValue(old.id) < now)
                val calls = JSONArray()
                val detected = cleanWalkGroups(listOf(topic), links, claims, clock, emptyList(), engine, model, now, calls)
                // 하류 양성 대조를 보장하되 모델이 붙인 관계와 사전 지정한 관계를 각각 기록한다.
                val oracle = MemoryL3Cleaner.resolve(topic,
                    listOf(L3Proposal(old.id, fresh.id, "CONTRADICTS", true)), clock, now)
                fun key(edge: com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity) =
                    Triple(edge.relationType, edge.sourceClaimId, edge.targetClaimId)
                val modelMatch = detected.map(::key).toSet() == oracle.map(::key).toSet()
                val markedEdges = if (modelMatch) detected else oracle
                val trial = JSONObject().put("scenario", id).put("time", time).put("old", old.id)
                    .put("fresh", fresh.id).put("oldText", old.expression).put("freshText", fresh.expression)
                    .put("oldAt", clock.getValue(old.id)).put("freshAt", clock.getValue(fresh.id))
                    .put("topicKey", topic.l1Key + "/" + topic.l2Key).put("topic", topic.l1Label + " / " + label)
                    .put("modelMatch", modelMatch).put("calls", calls).put("modelEdges", JSONArray(detected.map { it.record() }))
                    .put("markedEdges", JSONArray(markedEdges.map { it.record() }))
                trials.put(trial)
                val states = if ((pairIndex + timeIndex) % 2 == 0) listOf("off","on") else listOf("on","off")
                for (state in states) {
                    val snapshotId = "$id-$time-$state"
                    val edges = if (state == "on") markedEdges else emptyList()
                    val entries = GraphProfileProjector.project(links, claims, edges, clock, { histories[it.historyId] },
                        now, includeAllFacts = true, allowedHistoryFields = null)
                    snapshots[snapshotId] = WalkSnapshot(entries, links)
                    trial.put(state, JSONObject().put("count", entries.size).put("projection", JSONArray(entries.map {
                        JSONObject().put("ids", JSONArray(it.sourceClaimIds)).put("text", it.statement).put("status", it.status)
                    })))
                    for (kind in listOf("target","control")) {
                        cases.put(JSONObject().put("id", "$snapshotId-$kind").put("snapshot", snapshotId)
                            .put("query", s.getString(kind)).put("history", JSONArray()))
                    }
                }
                output.writeText(trace.toString(2))
            }
        }
        output.writeText(trace.put("complete", true).toString(2))
    } finally { engine.releaseLoadedModelAwait() }
    return WalkUpdates(cases, snapshots)
}
