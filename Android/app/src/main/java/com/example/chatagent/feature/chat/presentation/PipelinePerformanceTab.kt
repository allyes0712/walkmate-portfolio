package com.example.chatagent.feature.chat.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.chatagent.capability.ai.performance.PipelinePerformance
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
internal fun PipelinePerformanceTab() {
    val performance = PipelinePerformance.shared
    val runs by performance.runs.collectAsState()
    var now by remember { mutableLongStateOf(performance.now()) }
    LaunchedEffect(Unit) { while (true) { now = performance.now(); delay(500) } }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("최근 20회 · E2E는 입력/작업 시작부터 저장·정리 완료까지. 처리 시간은 카드 선택 대기를 제외합니다. LLM 구간은 단계 안에 포함되므로 합산하지 않습니다.", style = MaterialTheme.typography.bodySmall)
            Text("Native Prefill/Decode/Sampling은 llama.cpp 측정값입니다. TTFT·전체 시간은 native와 앱 값을 따로 표시합니다. 캐시 토큰은 재사용 입력, Prefill 토큰은 실제 평가한 입력입니다. 그래프 재사용 횟수는 KV 캐시 토큰 수와 다릅니다. 작업 처리량은 성공 작업 / 처리 시간이며 그래프 작업 수는 추출 성공 + 분류 성공입니다.", style = MaterialTheme.typography.bodySmall)
        }
        if (runs.isEmpty()) item { Text("채팅 또는 메모리 추출·그래프 작업을 실행하면 측정값이 나타납니다.") }
        items(runs, key = { it.id }) { run ->
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                SelectionContainer {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("#${run.id} ${run.label}", style = MaterialTheme.typography.titleSmall)
                        Text(run.outcome, style = MaterialTheme.typography.bodySmall)
                        val processing = run.processingMs(now)
                        Text("E2E ${run.elapsed(now)} ms · 처리 $processing ms · 선택 대기 ${run.waitingMs(now)} ms")
                        run.stages.firstOrNull { it.waiting }?.let { selection ->
                            val before = selection.startMs - run.startedMs
                            val after = selection.endMs?.let { "${((run.endedMs ?: now) - it).coerceAtLeast(0)} ms" } ?: "선택 대기 중"
                            Text("카드 표시까지 $before ms · 선택 후 $after")
                        }
                        val inferences = run.stages.filter { it.inference }
                        val answerSpans = inferences.filter { it.name.startsWith("답변 생성") }
                        if (answerSpans.isNotEmpty()) {
                            val answerMs = answerSpans.sumOf { ((it.endMs ?: now) - it.startMs).coerceAtLeast(0) }
                            val answerTokens = answerSpans.sumOf { it.tokens }
                            val answerDecodeMs = answerSpans.sumOf { span -> span.firstTokenMs?.let { ((span.endMs ?: now) - it).coerceAtLeast(0) } ?: 0L }
                            val answerDecodeTokens = answerSpans.filter { it.firstTokenMs != null }.sumOf { (it.tokens - 1).coerceAtLeast(0) }
                            Text("답변 생성: $answerMs ms${if (answerSpans.any { it.endMs == null }) " (생성 중)" else ""}", style = MaterialTheme.typography.titleSmall)
                            val nativeAnswers = answerSpans.mapNotNull { it.nativeMetrics }
                            if (nativeAnswers.size == answerSpans.size) {
                                Text("Native 답변 ${decimal(nativeAnswers.sumOf { it.totalMs })} ms · Decode TPS ${nativeRate(nativeAnswers.sumOf { it.decodeTokens }, nativeAnswers.sumOf { it.decodeMs })} · 출력 throughput ${nativeRate(nativeAnswers.sumOf { it.outputTokens }, nativeAnswers.sumOf { it.totalMs })} tok/s")
                            } else {
                                Text("답변 TPS ${rate(answerDecodeTokens, answerDecodeMs)} (앱 추정) · throughput ${rate(answerTokens, answerMs)} tok/s · $answerTokens tokens")
                            }
                        } else if (run.stages.any { it.name.contains("직접 답변") }) {
                            Text("답변 생성: LLM 미사용 · 기록 데이터 직접 반환", style = MaterialTheme.typography.titleSmall)
                        } else {
                            Text("답변 생성: 아직 실행되지 않음", style = MaterialTheme.typography.bodySmall)
                        }
                        val tokens = inferences.sumOf { it.tokens }
                        val inferenceMs = inferences.sumOf { ((it.endMs ?: now) - it.startMs).coerceAtLeast(0) }
                        val decodeMs = inferences.sumOf { span ->
                            span.firstTokenMs?.let { ((span.endMs ?: now) - it).coerceAtLeast(0) } ?: 0L
                        }
                        val decodeTokens = inferences.filter { it.firstTokenMs != null }.sumOf { (it.tokens - 1).coerceAtLeast(0) }
                        Text("출력 ${tokens} tokens${if (inferences.any { !it.exactTokens }) " (추정 포함)" else ""}")
                        val nativeSpans = inferences.mapNotNull { it.nativeMetrics }
                        if (nativeSpans.isNotEmpty()) {
                            Text("Native Prefill ${nativeRate(nativeSpans.sumOf { it.promptEvalTokens }, nativeSpans.sumOf { it.promptEvalMs })} tok/s · Decode ${nativeRate(nativeSpans.sumOf { it.decodeTokens }, nativeSpans.sumOf { it.decodeMs })} tok/s")
                            Text("Native 출력 throughput ${nativeRate(nativeSpans.sumOf { it.outputTokens }, nativeSpans.sumOf { it.totalMs })} tok/s · ${nativeSpans.size}/${inferences.size} 호출 계측")
                        } else {
                            Text("평균 TPS ${rate(decodeTokens, decodeMs)} (앱 추정) · LLM throughput ${rate(tokens, inferenceMs)} tok/s")
                        }
                        Text(if (run.endedMs == null) "작업 throughput: 완료 후 표시" else
                            "성공 ${run.units} ${run.unitLabel} · ${rate(run.units, processing)} ${run.unitLabel}/s")
                        run.stages.sortedBy { it.startMs }.forEach { stage ->
                            val end = stage.endMs ?: now
                            val duration = (end - stage.startMs).coerceAtLeast(0)
                            Text("+${stage.startMs - run.startedMs} → +${end - run.startedMs} ms | ${stage.name}: $duration ms${if (stage.endMs == null) " (진행 중)" else ""}", style = MaterialTheme.typography.bodySmall)
                            if (stage.inference) {
                                stage.nativeMetrics?.let { NativeMetricsDetails(it) }
                                if (stage.nativeMetrics == null && stage.endMs != null) {
                                    Text("  Native 계측값 없음 · 아래는 앱 콜백 기준 추정값", style = MaterialTheme.typography.bodySmall)
                                }
                                val decodeMs = stage.firstTokenMs?.let { end - it } ?: 0
                                val ttft = stage.firstTokenMs?.let { "${it - stage.startMs} ms" } ?: "—"
                                if (stage.nativeMetrics != null) {
                                    Text("  앱 TTFT $ttft · 앱 호출 전체 $duration ms", style = MaterialTheme.typography.bodySmall)
                                } else Text("  앱 TTFT $ttft · 콜백 TPS ${rate((stage.tokens - 1).coerceAtLeast(0), decodeMs)} (추정) · throughput ${rate(stage.tokens, duration)} tok/s · ${stage.tokens} tokens${if (!stage.exactTokens) " (콜백 수 추정)" else ""}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
private fun rate(count: Int, millis: Long): String =
    if (millis <= 0) "—" else String.format(Locale.US, "%.2f", count * 1000.0 / millis)

@Composable
private fun NativeMetricsDetails(metrics: com.example.chatagent.platform.ai.runtime.NativeInferenceMetrics) {
    val style = MaterialTheme.typography.bodySmall
    Text("  Native Prefill ${decimal(metrics.promptEvalMs)} ms · ${metrics.promptEvalTokens} tokens · ${nativeRate(metrics.promptEvalTokens, metrics.promptEvalMs)} tok/s", style = style)
    Text("  Native Decode ${decimal(metrics.decodeMs)} ms · ${metrics.decodeTokens} eval tokens · ${nativeRate(metrics.decodeTokens, metrics.decodeMs)} tok/s", style = style)
    Text("  Native Sampling ${metrics.samplingMs?.let(::decimal) ?: "—"} ms · ${metrics.samplingTokens ?: "—"} tokens", style = style)
    Text("  Native TTFT ${metrics.ttftMs?.let(::decimal) ?: "—"} ms · 전체 ${decimal(metrics.totalMs)} ms · 출력 ${metrics.outputTokens} tokens · ${nativeRate(metrics.outputTokens, metrics.totalMs)} tok/s", style = style)
    Text("  입력 ${metrics.inputTokens} · KV 캐시 재사용 ${metrics.cachedTokens} · compute graph 재사용 ${metrics.graphReuses ?: "—"}", style = style)
    val stops = listOfNotNull(
        "interrupt".takeIf { metrics.interrupted }, "EOS".takeIf { metrics.stoppedEos },
        "stop word".takeIf { metrics.stoppedWord }, "token limit".takeIf { metrics.stoppedLimit },
        "context full".takeIf { metrics.contextFull }, "context shift".takeIf { metrics.truncated }
    ).joinToString().ifBlank { "—" }
    Text("  종료 $stops · 브리지 predict 카운터 ${metrics.bridgePredictedTokens ?: "—"} (첫 토큰 제외 가능)", style = style)
    Text("  프롬프트 준비 ${metrics.promptPrepareMs?.let(::decimal) ?: "—"} ms · 모델 최초 로드 ${metrics.modelLoadMs?.let(::decimal) ?: "—"} ms (모델 생애 기준)${if (metrics.interrupted) " · 중단됨" else ""}", style = style)
}
private fun decimal(value: Double) = String.format(Locale.US, "%.2f", value)
private fun nativeRate(tokens: Int, millis: Double) =
    if (tokens <= 0 || millis <= 0) "—" else decimal(tokens * 1000.0 / millis)
