package com.example.chatagent.feature.memory.retrieval

import com.example.chatagent.feature.memory.data.MemoryStore
import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.memory.profile.MemoryCandidateScore
import com.example.chatagent.feature.memory.profile.GraphProfileProjector
import com.example.chatagent.feature.memory.profile.RelevantProfileSelector
import com.example.chatagent.feature.history.domain.HistoryItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Builds a transient view of all L3 facts; saved profile entries are not a prerequisite. */
object GraphMemoryRetriever {
    suspend fun candidates(store: MemoryStore, histories: List<HistoryItem>, now: Long,
                           fields: Set<String> = emptySet()): List<ProfileEntryEntity> {
        val claims = store.getAllAtomicClaims()
        val byHistory = histories.associateBy { it.id }
        return GraphProfileProjector.project(
            store.getTopicAssignments(), claims, store.getClaimRelations(),
            store.getEffectiveClaimTimes(claims.map { it.id }),
            { byHistory[it.historyId] }, now, includeAllFacts = true, allowedHistoryFields = fields
        )
    }

    suspend fun select(query: String, entries: List<ProfileEntryEntity>, now: Long, modelKey: String,
                       embedQuery: suspend (String) -> FloatArray,
                       embedDocument: suspend (String) -> FloatArray,
                       onScores: (Int, Double?) -> Unit = { _, _ -> },
                       onCandidates: (List<MemoryCandidateScore>) -> Unit = {},
                       assignments: List<com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity> = emptyList(),
                       mode: MemorySearchMode = MemorySearchMode.CONDITIONAL_HIERARCHY): List<ProfileEntryEntity> =
        RelevantProfileSelector.select(query, entries, now, modelKey, embedQuery, embedDocument,
            onScores, includeHistoricalFacts = true, onCandidates = onCandidates,
            topicPaths = HierarchySearchPolicy.paths(entries, assignments), mode = mode)

    fun context(selected: List<ProfileEntryEntity>, includeTime: Boolean = false): String? {
        var included = 0
        val result = buildString {
            appendLine("[관련 기억]")
            appendLine("아래는 현재 발화와 관련해 검색한 사용자의 과거 발화·기록입니다.")
            appendLine("현재 질문에 도움이 되는 기억을 답변의 내용과 제안에 구체적으로 활용하세요. 이미 확인된 정보는 다시 묻지 말고 자연스럽게 연결하세요.")
            appendLine("현재 발화가 기억과 다르면 현재 발화를 우선하고, 과거 사실을 현재 상태로 단정하지 마세요.")
            appendLine("현재 상태 확인 필요 항목은 당시 정보로만 사용하세요.")
            for (entry in selected) {
                val line = contextLine(entry, includeTime) + "\n"
                if (length + line.length > 1_100) continue
                append(line)
                included++
            }
        }.trimEnd()
        return result.takeIf { included > 0 }
    }
    fun contextLine(entry: ProfileEntryEntity, includeTime: Boolean = false): String {
        val time = if (includeTime) entry.latestSourceMessageAt?.let {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA).format(Date(it)) + " · "
        }.orEmpty() else ""
        val caution = if (entry.status == "stale") " (과거 상태 · 현재 확인 필요)" else ""
        return "- $time${entry.statement}$caution"
    }

    fun debugText(query: String, reason: String, candidates: List<MemoryCandidateScore>,
                  context: String?, prompt: String, includeTime: Boolean = false): String = buildString {
        appendLine("임베딩 검색 입력 (최근 대화 최대 4개 + 현재 발화):")
        appendLine(query)
        appendLine("코사인 유사도 기준: ${RelevantProfileSelector.MIN_SIMILARITY} · 최대 ${RelevantProfileSelector.MAX_FACTS}개")
        appendLine(reason)
        appendLine("관계 정리 후 후보입니다. 동등 사실은 병합되고 대체된 사실은 검색 전에 제외됩니다.")
        candidates.forEachIndexed { index, candidate ->
            val line = contextLine(candidate.entry, includeTime)
            val outcome = when {
                !candidate.selected -> candidate.reason
                context?.lines()?.contains(line) != true -> "선택 · 기억 길이 제한으로 미주입"
                line !in prompt -> "선택 · 최종 프롬프트에서 제외"
                else -> "주입됨"
            }
            val score = candidate.score?.let { String.format(Locale.US, "%.4f", it) } ?: if (candidate.reason == "이전 선택 유지 · 재계산 생략") candidate.reason else "미계산"
            appendLine()
            appendLine("${index + 1}. $score · $outcome")
            candidate.hierarchyReason?.let {
                val hierarchy = candidate.hierarchyScore?.let { value -> String.format(Locale.US, "%.4f", value) } ?: "없음"
                val ranking = candidate.rankingScore?.let { value -> String.format(Locale.US, "%.4f", value) } ?: "없음"
                appendLine("계층: $hierarchy · 최종 순위 점수: $ranking · $it")
            }
            appendLine("${candidate.entry.type} · ${candidate.entry.status} · 근거 ${candidate.entry.sourceClaimIds}")
            appendLine(line)
        }
    }.trimEnd()

}
