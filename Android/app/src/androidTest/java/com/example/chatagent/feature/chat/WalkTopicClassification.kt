package com.example.chatagent.feature.chat

import android.content.Context
import android.os.Build
import com.example.chatagent.feature.memory.classification.MemoryTopicClassifier
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.platform.ai.runtime.LlamaEngineManager
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import org.json.JSONArray
import org.json.JSONObject

/** 합성 프로필의 주제 배정을 검토할 수 있게 앱 분류기의 원문 출력과 정규화된 키를 보존한다. */
internal suspend fun classifyWalkTopics(context: Context, model: File, claims: List<AtomicClaimEntity>) {
    val engine = LlamaEngineManager.getInstance(context)
    val assignments = mutableListOf<MemoryTopicAssignmentEntity>()
    val rows = JSONArray()
    val report = JSONObject().put("device", Build.MODEL).put("model", model.name).put("rows", rows)
    val file = File(context.getExternalFilesDir(null), "walk-topics-classification.json")
    try {
        engine.loadModelAwait(model).getOrThrow()
        // 새 프로필이 쌓이는 순서로 처리하고, 같은 시각이면 fixture ID로 순서를 고정한다.
        for (claim in claims.sortedWith(compareBy({ it.createdAt }, { it.id }))) {
            val calls = JSONArray()
            val row = JSONObject().put("id", claim.id).put("expression", claim.expression).put("calls", calls)
            val topics = JSONArray()
            try {
                val pairs = MemoryTopicClassifier.classify(claim, assignments, model.absolutePath, predict = { prompt ->
                    // 앱의 Topic 분류 경로와 동일한 일반 predict 호출. JSON 형식 재시도는 분류기가 담당한다.
                    val raw = suspendCancellableCoroutine<String> { continuation ->
                        val buffer = StringBuilder()
                        engine.predict(prompt, { buffer.append(it) }, { full, _, _ ->
                            if (continuation.isActive) continuation.resume(buffer.toString().ifBlank { full })
                        }, { error ->
                            if (continuation.isActive) continuation.resumeWith(Result.failure(IllegalStateException(error)))
                        })
                        continuation.invokeOnCancellation { engine.stopPrediction() }
                    }
                    calls.put(JSONObject().put("prompt", prompt).put("raw", raw))
                    raw
                })
                for (pair in pairs) {
                    assignments += MemoryTopicAssignmentEntity(claim.id, pair.l1Key, pair.l1Label,
                        pair.l2Key, pair.l2Label, claim.createdAt)
                    topics.put(JSONObject().put("l1Key", pair.l1Key).put("l1Label", pair.l1Label)
                        .put("l2Key", pair.l2Key).put("l2Label", pair.l2Label))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                row.put("error", error.toString())
            }
            rows.put(row.put("topics", topics))
            file.writeText(report.toString(2))
        }
        report.put("complete", true)
        file.writeText(report.toString(2))
    } finally {
        engine.releaseLoadedModelAwait()
    }
}
