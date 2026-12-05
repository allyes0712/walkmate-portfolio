package com.example.chatagent.feature.chat

import com.example.chatagent.feature.history.domain.HistoryItem
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.chat.context.MemorySearchQueryBuilder
import com.example.chatagent.feature.chat.domain.ChatMessage
import com.example.chatagent.feature.chat.prompt.ChatPromptPolicy
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.feature.memory.profile.GraphProfileProjector
import com.example.chatagent.feature.memory.profile.MemoryCandidateScore
import com.example.chatagent.feature.memory.profile.RelevantProfileSelector
import com.example.chatagent.feature.memory.retrieval.GraphMemoryRetriever
import com.example.chatagent.feature.memory.retrieval.MemorySearchMode
import com.example.chatagent.capability.ai.prompt.ModelPromptFormatter
import com.example.chatagent.capability.ai.prompt.PromptTurn
import com.example.chatagent.platform.ai.runtime.EmbeddingEngineManager
import com.example.chatagent.platform.ai.runtime.LlamaEngineManager
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic fixture only. No repository/database reads or writes and no model-preference mutations. */
@RunWith(AndroidJUnit4::class)
class MemoryRetrievalBenchmarkTest {
    @Test(timeout = 120 * 60 * 1000L)
    fun compareRetrievalAndAnswers() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        check(context.packageName.endsWith(".refactor")) { "Use isolatedRefactorTests=true" }
        val arguments = InstrumentationRegistry.getArguments()
        val fixtureName = arguments.getString("memoryFixture") ?: "fixture.json"
        val walkComparison = fixtureName == "walk_profile.json"
        val transfer = fixtureName == "transfer100.json" || walkComparison
        require(transfer || fixtureName in setOf("fixture.json", "retrieval_v2_dev.json", "retrieval_v2_test.json"))
        val retrievalOnly = arguments.getString("retrievalOnly") == "true"
        require(transfer || fixtureName == "fixture.json" || retrievalOnly) { "V2 fixtures have retrieval labels only" }
        val fixture = JSONObject(InstrumentationRegistry.getInstrumentation().context.assets
            .open("memory_eval/$fixtureName").bufferedReader().use { it.readText() })
        val modelDir = File(context.getExternalFilesDir(null), "memory-eval-models")
        val embeddingFile = File(modelDir,"embeddinggemma-300m-Q4_0.gguf")
        val generationFile = File(modelDir,"google_gemma-4-E2B-it-Q4_K_M.gguf")
        check(embeddingFile.isFile && (retrievalOnly || generationFile.isFile)) { "Benchmark model files missing: $modelDir" }
        val explicitRelations = arguments.getString("testExplicitWalkRelations") == "true"
        val updatesFile = if (explicitRelations) "memory-walk-relations.json" else "memory-walk-updates.json"
        if (arguments.getString("resumeWalkUpdateAnswers") == "true") {
            require(walkComparison && !retrievalOnly)
            // 중단된 생성만 복구한다. 이미 기기에서 계산된 순서·검색 프롬프트·답변을 보존한다.
            val output = File(context.getExternalFilesDir(null), updatesFile)
            val report = JSONObject(output.readText())
            val rows = report.getJSONArray("results")
            val cases = report.getJSONArray("evaluatedCases")
            val modes = MemorySearchMode.entries
            require(report.getString("device") == Build.MODEL && report.getString("generationModel") == generationFile.name)
            require(report.getJSONObject("fixture").toString() == fixture.toString() && rows.length() == cases.length() * modes.size)
            val keyed = (0 until rows.length()).map { rows.getJSONObject(it) }.associateBy { it.getString("case") to it.getString("mode") }
            val completed = keyed.values.count { it.optString("answer").isNotBlank() }
            report.put("answersBeforeResume", completed)
            val engine = LlamaEngineManager.getInstance(context)
            try {
                engine.loadModelAwait(generationFile).getOrThrow()
                for (index in 0 until cases.length()) {
                    val id = cases.getJSONObject(index).getString("id")
                    for (mode in modes.drop(index % modes.size) + modes.take(index % modes.size)) {
                        val row = keyed.getValue(id to mode.name)
                        if (row.optString("answer").isNotBlank()) continue
                        generateAnswer(engine, row.getString("prompt"), row)
                        output.writeText(report.toString(2))
                        check(row.optString("answer").isNotBlank()) { "Missing answer: $id $mode" }
                    }
                }
                report.put("complete", true)
                output.writeText(report.toString(2))
            } finally { engine.releaseLoadedModelAwait() }
            return@runBlocking
        }
        val now = fixture.optLong("asOfMs", 1_792_700_000_000L)
        val facts = fixture.getJSONArray("memories")
        val claims = (0 until facts.length()).map { index -> facts.getJSONObject(index).let {
            AtomicClaimEntity(it.getString("id"), it.optString("sourceMessageId", "fixture-${it.getString("id")}"),
                if (it.has("historyId")) it.getString("historyId") else null, null, it.getString("text"),
                it.optString("reason"), it.optString("topic"), it.optJSONArray("historyFields")?.toString() ?: "[]",
                if (it.has("sentiment")) it.getString("sentiment") else null, it.optString("profile_type", "none"), it.optLong("createdAt", now))
        } }
        if (arguments.getString("classifyWalkTopicsOnly") == "true") {
            check(walkComparison && !retrievalOnly)
            // 검토용 분류에서는 fixture의 임시 L1/L2와 평가 질문을 사용하지 않는다.
            classifyWalkTopics(context, generationFile, claims)
            return@runBlocking
        }
        // 승인된 다중 배정은 오분류를 포함한 그대로 사용한다. 기본 8개도 같은 경로를 물려받는다.
        val reviewedTopics = arguments.getString("useReviewedWalkTopics") == "true"
        require(!reviewedTopics || (walkComparison && arguments.getString("l2IndexOnly") != "true"))
        val frozenEdges = if (reviewedTopics) {
            InstrumentationRegistry.getInstrumentation().context.assets
                .open("memory_eval/walk_topic_assignments.json").bufferedReader().use {
                    JSONObject(it.readText()).getJSONArray("assignments")
                }
        } else null
        val assignments = if (frozenEdges != null) (0 until frozenEdges.length()).map { index ->
            val edge = frozenEdges.getJSONObject(index)
            MemoryTopicAssignmentEntity(edge.getString("claimId"), edge.getString("l1Key"), edge.getString("l1Label"),
                edge.getString("l2Key"), edge.getString("l2Label"), now)
        } else (0 until facts.length()).map { facts.getJSONObject(it) }
            .filter { it.getString("l2Key").isNotBlank() }.map {
                MemoryTopicAssignmentEntity(it.getString("id"),it.getString("l1Key"),it.getString("l1Label"),
                    it.getString("l2Key"),it.getString("l2Label"),now)
            }
        // 승인한 산책에 연결된 관측값만 앱의 필드별 투영 규칙으로 기억에 붙인다.
        val records = fixture.optJSONArray("histories") ?: JSONArray()
        val histories = (0 until records.length()).map { records.getJSONObject(it) }.associate { row ->
            val item = HistoryItem(id = row.getString("id"), timestamp = row.getLong("timestamp"),
                isWalkRecord = true, locationAddress = row.getString("locationAddress"),
                weather = row.getString("weather"), temperature = row.getDouble("temperature").toFloat(),
                humidity = row.getDouble("humidity").toFloat(), walkDistanceMeters = row.getDouble("walkDistanceMeters").toFloat(),
                walkDurationSeconds = row.getLong("walkDurationSeconds"), mediaTitle = row.optString("mediaTitle"),
                mediaArtist = row.optString("mediaArtist"), isMediaPlaying = row.optBoolean("isMediaPlaying"))
            item.id to item
        }
        val baseIds = (0 until facts.length()).map { facts.getJSONObject(it) }
            .filter { it.optString("pool") == "base" }.map { it.getString("id") }.toSet()
        val entries = GraphProfileProjector.project(assignments,claims,emptyList(),emptyMap(),
            historyForClaim = { histories[it.historyId] }, now=now,includeAllFacts=true,
            allowedHistoryFields=if (walkComparison) null else emptySet())
        // 다른 상황의 기억을 비교할 때도 한 사람의 검색 후보에 다른 사람의 기록이 섞이면 안 된다.
        val profiles = (0 until facts.length()).associate { index ->
            val fact = facts.getJSONObject(index)
            fact.getString("id") to fact.optString("profile")
        }
        val profileEntries = entries.groupBy { entry ->
            JSONArray(entry.sourceClaimIds).strings().map { profiles.getValue(it) }.distinct().single()
        }
        // 이미 확보한 산책 답변과 짝지을 추가 실험은 동일 fixture에서 L2 방식만 실행한다.
        val l2Only = arguments.getString("l2IndexOnly") == "true"
        require(!l2Only || walkComparison)
        val modesToRun = if (reviewedTopics) MemorySearchMode.entries.toList()
            else if (l2Only) listOf(MemorySearchMode.L2_INDEX)
            else if (transfer) listOf(MemorySearchMode.FLAT, MemorySearchMode.CONDITIONAL_HIERARCHY)
            else MemorySearchMode.entries.toList()
        fun orderedModes(offset: Int) = modesToRun.let { it.drop(offset % it.size) + it.take(offset % it.size) }
        // 이 비교의 관측 단위는 질문별 기억과 답변이다. 지연 시간 반복 측정은 종전 fixture에만 적용한다.
        val warmRepeats = if (transfer) 0 else 3
        val updates = if (explicitRelations) {
            require(walkComparison && reviewedTopics && !retrievalOnly && arguments.getString("testWalkUpdates") != "true")
            prepareExplicitRelations(context, generationFile, claims, assignments, histories, now)
        } else if (arguments.getString("testWalkUpdates") == "true") {
            require(walkComparison && reviewedTopics && !retrievalOnly)
            prepareWalkUpdates(context, generationFile, claims, assignments, histories, now)
        } else null
        val cases = updates?.cases ?: fixture.getJSONArray("cases")
        val results = JSONArray()
        val timings = JSONArray()
        val outputName = if (updates != null) updatesFile
            else if (reviewedTopics) "memory-walk-reviewed-comparison.json"
            else if (l2Only) "memory-walk_profile-l2-index.json"
            else if (fixtureName == "fixture.json") "memory-retrieval-benchmark.json"
            else "memory-${fixtureName.removeSuffix(".json")}-benchmark.json"
        val output = File(context.getExternalFilesDir(null), outputName)
        val report = JSONObject().put("fixture",fixture).put("device",Build.MODEL)
            .put("embeddingModel",embeddingFile.name).put("generationModel",generationFile.name)
            .put("minSimilarity",RelevantProfileSelector.MIN_SIMILARITY).put("k",RelevantProfileSelector.MAX_FACTS)
            .put("warmRepeats",warmRepeats).put("timings",timings).put("results",results)
            .put("retrievalOnly", retrievalOnly)
            .put("scope","Memory retrieval + context/prompt assembly only; excludes QueryExtractor and Context Agent")
            .put("generationSampling","app runtime defaults; one generated answer per case/method; no LLM judge")
        if (frozenEdges != null) report.put("effectiveAssignments", frozenEdges)
        if (updates != null) report.put("evaluatedCases", cases).put("graphTrace",
            if (explicitRelations) "walk-relation-preparation.json" else "walk-update-preparation.json")
        fun save() { output.writeText(report.toString(2)) }
        val embed = EmbeddingEngineManager.getInstance(context)
        val engine = LlamaEngineManager.getInstance(context)
        val prompts = mutableMapOf<Pair<Int,MemorySearchMode>,String>()
        val resultByKey = mutableMapOf<Pair<Int,MemorySearchMode>,JSONObject>()
        try {
            engine.releaseLoadedModelAwait()
            val loadStart=SystemClock.elapsedRealtimeNanos()
            embed.loadModel(embeddingFile,2048).getOrThrow()
            report.put("embeddingLoadMs",elapsed(loadStart))
            // No selector cache: verify native A→A and A→B→A full-input embeddings.
            val probeA = "사용자가 공원에서 본 고양이는 흰색이고 이름은 구름이다."
            val probeB = "사용자는 공원에서 재즈 음악을 들으며 산책하는 것을 좋아한다."
            val a1 = embed.embedQuery(probeA).getOrThrow()
            val a2 = embed.embedQuery(probeA).getOrThrow()
            val b = embed.embedQuery(probeB).getOrThrow()
            val a3 = embed.embedQuery(probeA).getOrThrow()
            fun delta(a: FloatArray, other: FloatArray): Double {
                check(a.isNotEmpty() && a.size == other.size)
                check(a.all { it.isFinite() } && other.all { it.isFinite() })
                check(a.any { it != 0f } && other.any { it != 0f })
                return a.indices.maxOf { kotlin.math.abs(a[it].toDouble() - other[it]) }
            }
            val repeatDelta = delta(a1,a2)
            val interleavedDelta = delta(a1,a3)
            val differentDelta = delta(a1,b)
            report.put("embeddingConsistency",JSONObject().put("repeatMaxDelta",repeatDelta)
                .put("interleavedMaxDelta",interleavedDelta).put("differentInputMaxDelta",differentDelta))
            save()
            check(repeatDelta <= 1e-5 && interleavedDelta <= 1e-5 && differentDelta > 1e-4) {
                "Embedding consistency failed: repeat=$repeatDelta interleaved=$interleavedDelta different=$differentDelta"
            }
            android.util.Log.i("MemoryBenchmark","embedding consistency passed")
            RelevantProfileSelector.clearEmbeddingCache()
            for (round in 0..warmRepeats) {
                for (caseIndex in 0 until cases.length()) {
                    val case=cases.getJSONObject(caseIndex)
                    val history=case.getJSONArray("history")
                    val messages=(0 until history.length()).map { index -> history.getJSONObject(index).let {
                        ChatMessage(id="h-$index",text=it.getString("text"),isUser=it.getString("role")=="user")
                    } }
                    val query=MemorySearchQueryBuilder.build(case.getString("query"),messages)
                    val modes = orderedModes(round + caseIndex)
                    // 같은 시나리오·시점에서는 세 방식에 동일한 관계 투영 결과를 전달한다.
                    val snapshot = updates?.snapshots?.getValue(case.getString("snapshot"))
                    val fullPool = snapshot?.entries ?: profileEntries.getValue(case.optString("profile"))
                    // 같은 프로필의 동일한 투영 결과에서 후보 개수만 바꿔 비교한다.
                    val pool = if (case.optString("pool") == "base") fullPool.filter {
                        JSONArray(it.sourceClaimIds).strings().all(baseIds::contains)
                    } else fullPool
                    for (mode in modes) {
                        var queryCalls=0; var documentCalls=0
                        var candidates=emptyList<MemoryCandidateScore>()
                        val start=SystemClock.elapsedRealtimeNanos()
                        val selected=GraphMemoryRetriever.select(query,pool,now,embed.modelIdentity+"|benchmark|"+mode,
                            { queryCalls++; embed.embedQuery(it).getOrThrow() },
                            { documentCalls++; embed.embedDocument(it).getOrThrow() },
                            onCandidates={candidates=it},assignments=snapshot?.assignments ?: assignments,mode=mode)
                        val searchMs=elapsed(start)
                        val assemblyStart=SystemClock.elapsedRealtimeNanos()
                        val memory=GraphMemoryRetriever.context(selected)
                        val prompt=ModelPromptFormatter.formatPrompt(case.getString("query"),
                            history=messages.map { PromptTurn(it.id,it.text,it.isUser) },historyContext=memory,
                            systemPrompt=ChatPromptPolicy.SYSTEM_PROMPT, modelName=generationFile.name)
                        val assemblyMs=elapsed(assemblyStart)
                        timings.put(JSONObject().put("case",case.getString("id")).put("mode",mode.name)
                            .put("round",round).put("searchMs",searchMs).put("contextMs",assemblyMs)
                            .put("totalMs",searchMs+assemblyMs).put("llmCalls",0)
                            .put("embeddingQueryCalls",queryCalls).put("embeddingDocumentCalls",documentCalls)
                            .put("hierarchyUsed",candidates.any { it.hierarchyReason!=null }))
                        if(round==warmRepeats) {
                            val ids=selected.flatMap { entry -> JSONArray(entry.sourceClaimIds).strings() }
                            val injected=selected.filter { GraphMemoryRetriever.contextLine(it) in prompt }
                                .flatMap { JSONArray(it.sourceClaimIds).strings() }
                            val result=JSONObject().put("case",case.getString("id")).put("mode",mode.name)
                                .put("searchQuery",query).put("selected",JSONArray(ids)).put("injected",JSONArray(injected))
                                .put("candidates",JSONArray(candidates.map { row -> JSONObject()
                                    .put("ids",JSONArray(row.entry.sourceClaimIds)).put("text",row.entry.statement)
                                    .put("score",row.score?:JSONObject.NULL).put("hierarchyScore",row.hierarchyScore?:JSONObject.NULL)
                                    .put("rankScore",row.rankingScore?:JSONObject.NULL).put("selected",row.selected)
                                    .put("reason",row.reason).put("hierarchyReason",row.hierarchyReason?:JSONObject.NULL) }))
                                .put("context",memory?:"").put("prompt",prompt).put("retrievalLlmCalls",0)
                            results.put(result); prompts[caseIndex to mode]=prompt; resultByKey[caseIndex to mode]=result
                        }
                    }
                }
                report.put("completedRetrievalRound",round); save()
                android.util.Log.i("MemoryBenchmark","retrieval round $round complete")
            }
            embed.unload()
            if (retrievalOnly) {
                report.put("complete", true); save()
                assertTrue(results.length() == cases.length() * modesToRun.size)
                return@runBlocking
            }
            val generationLoad=SystemClock.elapsedRealtimeNanos()
            engine.loadModelAwait(generationFile).getOrThrow()
            report.put("generationLoadMs",elapsed(generationLoad));save()
            for(caseIndex in 0 until cases.length()) {
                val modes = orderedModes(caseIndex)
                for(mode in modes) {
                    val result=resultByKey.getValue(caseIndex to mode)
                    generateAnswer(engine, prompts.getValue(caseIndex to mode), result)
                    save()
                    android.util.Log.i("MemoryBenchmark","answer ${caseIndex+1}/${cases.length()} $mode complete")
                }
            }
            report.put("complete",true);save()
            assertTrue(results.length() == cases.length() * modesToRun.size)
            if (transfer) assertTrue((0 until results.length()).all { results.getJSONObject(it).optString("answer").isNotBlank() })
        } finally {
            embed.unload();engine.releaseLoadedModelAwait();save()
        }
    }
    // 처음 생성할 때와 중단 후 이어서 생성할 때 같은 모델 설정과 콜백을 사용한다.
    private suspend fun generateAnswer(engine: LlamaEngineManager, prompt: String, result: JSONObject) {
        val start=SystemClock.elapsedRealtimeNanos()
        try {
            val answer=withTimeout(150_000) { suspendCancellableCoroutine<String> { continuation ->
                engine.predict(prompt, {}, { text,_,_ ->
                    if(continuation.isActive) continuation.resume(text)
                }, { error -> if(continuation.isActive) continuation.resumeWithException(IllegalStateException(error)) })
                continuation.invokeOnCancellation { engine.stopPrediction() }
            } }
            result.remove("answerError")
            result.put("answer",answer).put("answerMs",elapsed(start)).put("generationLlmCalls",1)
        } catch(error: Exception) {
            result.put("answerError",error.toString()).put("answerMs",elapsed(start)).put("generationLlmCalls",1)
        }
    }
    private fun elapsed(start:Long)=(SystemClock.elapsedRealtimeNanos()-start)/1_000_000.0
    private fun JSONArray.strings()=(0 until length()).map { getString(it) }
}
