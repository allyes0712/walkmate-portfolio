package com.example.chatagent.capability.ai.performance

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** All durations use a monotonic clock. Nested inference spans do not add to phase durations. */
data class PerformanceStage(
    val name: String, val startMs: Long, val endMs: Long? = null,
    val waiting: Boolean = false, val inference: Boolean = false,
    val spanId: Long = 0L, val tokens: Int = 0, val firstTokenMs: Long? = null, val exactTokens: Boolean = false,
    val nativeMetrics: com.example.chatagent.platform.ai.runtime.NativeInferenceMetrics? = null
)
data class PerformanceRun(
    val id: Long, val channel: String, val label: String, val startedMs: Long,
    val endedMs: Long? = null, val outcome: String = "실행 중",
    val units: Int = 0, val unitLabel: String = "요청", val stages: List<PerformanceStage> = emptyList()
) {
    fun elapsed(now: Long) = ((endedMs ?: now) - startedMs).coerceAtLeast(0)
    fun waitingMs(now: Long) = stages.filter { it.waiting }.sumOf { ((it.endMs ?: now) - it.startMs).coerceAtLeast(0) }
    fun processingMs(now: Long) = (elapsed(now) - waitingMs(now)).coerceAtLeast(0)
}
class PipelinePerformance(private val clock: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private val mutable = MutableStateFlow<List<PerformanceRun>>(emptyList())
    val runs = mutable.asStateFlow()
    private var sequence = 0L
    fun now() = clock()
    @Synchronized fun begin(channel: String, label: String, unitLabel: String = "요청"): Long {
        active(channel)?.let { finish(it, "새 요청으로 종료", 0) }
        val id = ++sequence
        mutable.value = (listOf(PerformanceRun(id, channel, label, now(), unitLabel = unitLabel)) + mutable.value).take(20)
        return id
    }
    @Synchronized fun active(channel: String): Long? = mutable.value.firstOrNull { it.channel == channel && it.endedMs == null }?.id
    @Synchronized fun phase(id: Long?, name: String, waiting: Boolean = false) {
        change(id) { run ->
            val time = now()
            run.copy(stages = run.stages.map { if (!it.inference && it.endMs == null) it.copy(endMs = time) else it } +
                PerformanceStage(name, time, waiting = waiting))
        }
    }
    @Synchronized fun inference(id: Long?, stage: PerformanceStage) {
        change(id) { run ->
            val found = stage.spanId != 0L && run.stages.any { it.spanId == stage.spanId }
            run.copy(stages = (if (found) run.stages.map { if (it.spanId == stage.spanId) stage else it }
                else run.stages + stage).takeLast(300))
        }
    }
    @Synchronized fun finish(id: Long?, outcome: String = "완료", units: Int = 1) {
        change(id) { run ->
            val time = now()
            run.copy(endedMs = time, outcome = outcome, units = units,
                stages = run.stages.map { if (it.endMs == null) it.copy(endMs = time) else it })
        }
    }
    private fun change(id: Long?, transform: (PerformanceRun) -> PerformanceRun) {
        if (id == null) return
        mutable.value = mutable.value.map { if (it.id == id && it.endedMs == null) transform(it) else it }
    }
    companion object { val shared = PipelinePerformance() }
}
