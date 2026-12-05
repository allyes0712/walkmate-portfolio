package com.example.chatagent.feature.chat

import android.content.Context
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.chat.data.db.ChatMessageEntity
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.memory.classification.L2Candidate
import com.example.chatagent.feature.memory.classification.MemoryL2Cleaner
import com.example.chatagent.feature.memory.classification.MemoryL3Cleaner
import com.example.chatagent.feature.memory.classification.MemoryTopicClassifier
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.memory.domain.FieldRecordRouting
import com.example.chatagent.feature.memory.extraction.MediaFeedbackRecovery
import com.example.chatagent.feature.memory.extraction.QwenAtomicClaimExtractor
import com.example.chatagent.feature.memory.profile.AtomicMemoryTimePolicy
import com.example.chatagent.feature.memory.profile.GraphProfileProjector
import com.example.chatagent.platform.ai.runtime.LlamaEngineManager
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject

internal data class WalkSnapshot(val entries: List<ProfileEntryEntity>, val assignments: List<MemoryTopicAssignmentEntity>)
internal data class WalkUpdates(val cases: JSONArray, val snapshots: Map<String, WalkSnapshot>)

private suspend fun LlamaEngineManager.infer(prompt: String, json: Boolean = false): String =
    suspendCancellableCoroutine { continuation ->
        val buffer = StringBuilder()
        val token: (String) -> Unit = { buffer.append(it) }
        val done: (String, Int, Long) -> Unit = { full, _, _ ->
            if (continuation.isActive) continuation.resume(buffer.toString().ifBlank { full })
        }
        val error: (String) -> Unit = {
            if (continuation.isActive) continuation.resumeWith(Result.failure(IllegalStateException(it)))
        }
        if (json) predictJson(prompt, token, done, error) else predict(prompt, token, done, error)
        continuation.invokeOnCancellation { stopPrediction() }
    }

internal fun MemoryClaimRelationEntity.record() = JSONObject().put("l1", l1Key).put("l2", l2Key)
    .put("source", sourceClaimId).put("target", targetClaimId).put("type", relationType)

private fun MemoryTopicAssignmentEntity.record() = JSONObject().put("id", claimId).put("l1", l1Key)
    .put("l2", l2Key).put("path", "$l1Label / $l2Label")

/** 같은 프로필에서 독립 분기한다. 성공한 주제만 교체하여 정리 오류와 실제 검색 결과를 함께 관측한다. */
internal suspend fun cleanWalkGroups(
    topics: List<L2Candidate>, assignments: List<MemoryTopicAssignmentEntity>, claims: List<AtomicClaimEntity>,
    times: Map<String, Long>, previous: List<MemoryClaimRelationEntity>, engine: LlamaEngineManager,
    model: File, now: Long, log: JSONArray
): List<MemoryClaimRelationEntity> {
    val byId = claims.associateBy { it.id }
    val relations = previous.toMutableList()
    for (topic in topics) {
        val group = assignments.filter { it.l1Key == topic.l1Key && it.l2Key == topic.l2Key }
            .map { byId.getValue(it.claimId) }.distinctBy { it.id }
            .sortedWith(compareBy({ times.getValue(it.id) }, { it.id }))
        val row = JSONObject().put("path", "${topic.l1Label} / ${topic.l2Label}")
            .put("l1", topic.l1Key).put("l2", topic.l2Key).put("ids", JSONArray(group.map { it.id }))
        log.put(row)
        try {
            val resolved = if (group.size < 2) emptyList() else {
                val prompt = MemoryL3Cleaner.prompt(topic, group, times, model.absolutePath)
                row.put("prompt", prompt)
                val raw = engine.infer(prompt)
                row.put("raw", raw)
                val proposals = MemoryL3Cleaner.parse(raw, group)
                MemoryL3Cleaner.resolve(topic, proposals, times, now)
            }
            relations.removeAll { it.l1Key == topic.l1Key && it.l2Key == topic.l2Key }
            relations.addAll(resolved)
            row.put("status", if (group.size < 2) "singleton" else "ok")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 프롬프트 생성 전에 앱 가드가 거부한 경우와 모델 출력 오류를 따로 집계한다.
            row.put("status", if (!row.has("prompt") && e.message.orEmpty().contains("12개")) "limit" else "error")
                .put("error", e.toString())
        }
        Log.i("MemoryBenchmark", "L3 ${row.getString("path")} ${group.size} ${row.getString("status")}")
    }
    return relations
}

internal suspend fun prepareWalkUpdates(
    context: Context, model: File, base: List<AtomicClaimEntity>, frozen: List<MemoryTopicAssignmentEntity>,
    histories: Map<String, HistoryItem>, now: Long
): WalkUpdates {
    val input = InstrumentationRegistry.getInstrumentation().context.assets.open("memory_eval/walk_updates.json")
        .bufferedReader().use { JSONArray(it.readText()) }
    val cases = JSONArray()
    val snapshots = mutableMapOf<String, WalkSnapshot>()
    val trace = JSONObject().put("scenarios", input)
    val traceFile = File(context.getExternalFilesDir(null), "walk-update-preparation.json")
    val engine = LlamaEngineManager.getInstance(context)
    val qwen = File(model.parentFile, "Qwen3-1.7B-Q4_K_M.gguf")
    val times = base.associate { it.id to AtomicMemoryTimePolicy.resolve(histories[it.historyId]?.timestamp, it.createdAt, it.createdAt) }
    val additions = mutableMapOf<String, List<AtomicClaimEntity>>()
    fun save() = traceFile.writeText(trace.toString(2))
    fun snapshot(key: String, row: JSONObject, claims: List<AtomicClaimEntity>, links: List<MemoryTopicAssignmentEntity>,
                 edges: List<MemoryClaimRelationEntity>, clock: Map<String, Long>) {
        val entries = GraphProfileProjector.project(links, claims, edges, clock, { histories[it.historyId] },
            now, includeAllFacts = true, allowedHistoryFields = null)
        row.put("relations", JSONArray(edges.map { it.record() }))
            .put("assignments", JSONArray(links.map { it.record() }))
            .put("projection", JSONArray(entries.map { JSONObject().put("ids", JSONArray(it.sourceClaimIds))
                .put("status", it.status).put("text", it.statement) }))
        snapshots[key] = WalkSnapshot(entries, links)
    }
    try {
        trace.put("extractor", qwen.name).put("classifierAndCleaner", model.name).put("batchAt", now)
        engine.loadModelAwait(qwen).getOrThrow()
        for (i in 0 until input.length()) {
            val s = input.getJSONObject(i)
            val id = s.getString("id")
            // 동시각 사례는 과거 시점 발화를 나중에 수집한 경우다. 수집 시각은 근거 시각의 우열을 정하지 않는다.
            val messageTime = if (s.optBoolean("sameTime")) times.getValue(s.getString("old")) else now
            val msg = ChatMessageEntity("$id-turn", "synthetic", "user", s.getString("utterance"), messageTime)
            val prompt = QwenAtomicClaimExtractor.buildPrompt(msg, modelName = qwen.absolutePath)
            s.put("oldEffectiveAt", times.getValue(s.getString("old"))).put("newEffectiveAt", messageTime)
                .put("extractionPrompt", prompt)
            val atomic = JSONArray()
            s.put("atomic", atomic)
            try {
                val raw = engine.infer(prompt, json = true)
                s.put("extractionRaw", raw)
                val parsed = QwenAtomicClaimExtractor.parse(raw, null)
                additions[id] = MediaFeedbackRecovery.recover(msg.text, parsed.claims)
                    .filter(FieldRecordRouting::keepsAtomicMemory).mapIndexed { n, c ->
                        val claimId = "${id}N${n + 1}"
                        atomic.put(JSONObject().put("id", claimId).put("text", c.expression)
                            .put("reason", c.reason).put("profileType", c.profileType).put("topic", c.topic))
                        AtomicClaimEntity(claimId, msg.id, c.historyId, c.mediaId, c.expression, c.reason,
                            c.topic, JSONArray(c.historyFields).toString(), c.sentiment, c.profileType, now)
                    }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { s.put("extractionError", e.toString()) }
            save()
            Log.i("MemoryBenchmark", "$id extracted ${atomic.length()}")
        }
        engine.releaseLoadedModelAwait()
        engine.loadModelAwait(model).getOrThrow()
        val baseline = JSONObject()
        trace.put("baseline", baseline)
        val initialGroups = JSONArray()
        baseline.put("groups", initialGroups)
        val initial = cleanWalkGroups(MemoryL2Cleaner.candidates(frozen), frozen, base, times, emptyList(),
            engine, model, now, initialGroups)
        snapshot("baseline", baseline, base, frozen, initial, times)
        save()
        for (i in 0 until input.length()) {
            val s = input.getJSONObject(i)
            val id = s.getString("id")
            val added = additions[id].orEmpty()
            val links = frozen.toMutableList()
            val classifications = JSONArray()
            s.put("classifications", classifications)
            for (claim in added) {
                val calls = JSONArray()
                val row = JSONObject().put("id", claim.id).put("calls", calls)
                classifications.put(row)
                try {
                    val pairs = MemoryTopicClassifier.classify(claim, links, model.absolutePath, predict = { prompt ->
                        engine.infer(prompt).also { calls.put(JSONObject().put("prompt", prompt).put("raw", it)) }
                    })
                    links += pairs.map { MemoryTopicAssignmentEntity(claim.id, it.l1Key, it.l1Label, it.l2Key, it.l2Label, now) }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { row.put("error", e.toString()) }
            }
            val groups = JSONArray()
            s.put("groups", groups)
            val clock = times + added.associate { it.id to AtomicMemoryTimePolicy.resolve(histories[it.historyId]?.timestamp, s.getLong("newEffectiveAt"), now) }
            val edges = cleanWalkGroups(MemoryL2Cleaner.candidates(links.drop(frozen.size)), links, base + added,
                clock, initial, engine, model, now, groups)
            snapshot(id, s, base + added, links, edges, clock)
            for (kind in listOf("target", "control")) for (phase in listOf("before", "after")) {
                cases.put(JSONObject().put("id", "$id-$phase-$kind").put("snapshot", if (phase == "before") "baseline" else id)
                    .put("query", s.getString(kind)).put("history", JSONArray()))
            }
            save()
            Log.i("MemoryBenchmark", "$id graph complete")
        }
        trace.put("complete", true)
        save()
    } finally { engine.releaseLoadedModelAwait() }
    return WalkUpdates(cases, snapshots)
}
