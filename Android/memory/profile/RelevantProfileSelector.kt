package com.example.chatagent.feature.memory.profile

import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.memory.retrieval.HierarchySearchPolicy
import com.example.chatagent.feature.memory.retrieval.MemorySearchMode
import com.example.chatagent.feature.memory.retrieval.MemoryTopicPath
import java.util.Locale
import kotlin.math.sqrt

data class MemoryCandidateScore(
    val entry: ProfileEntryEntity,
    val score: Double?,
    val selected: Boolean,
    val reason: String,
    val hierarchyScore: Double? = null,
    val rankingScore: Double? = score,
    val hierarchyReason: String? = null
)

/** Body retrieval with optional conditional hierarchy reranking or an explicit L2-index baseline. */
object RelevantProfileSelector {
    // Initial operating point; calibrate with the installed embedding model and Korean queries.
    const val MIN_SIMILARITY = 0.4
    const val MAX_FACTS = 3
    private const val MAX_CHARS = 1_100
    private const val CACHE_SIZE = 512
    private val vectors = object : LinkedHashMap<Pair<String, String>, FloatArray>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<String, String>, FloatArray>?) =
            size > CACHE_SIZE
    }

    suspend fun select(
        query: String, entries: List<ProfileEntryEntity>, now: Long, modelKey: String,
        embedQuery: suspend (String) -> FloatArray,
        embedDocument: suspend (String) -> FloatArray,
        onScores: (Int, Double?) -> Unit = { _, _ -> },
        includeHistoricalFacts: Boolean = false,
        onCandidates: (List<MemoryCandidateScore>) -> Unit = {},
        topicPaths: Map<String, List<MemoryTopicPath>> = emptyMap(),
        mode: MemorySearchMode = MemorySearchMode.FLAT
    ): List<ProfileEntryEntity> {
        if (query.isBlank()) return emptyList()
        val eligible = if (includeHistoricalFacts) entries.map { ProfilePostProcessor.evaluate(it, now) }
            .filter { it.status == "active" || it.status == "stale" }
        else ProfilePostProcessor.activeEntries(entries, now).filter { it.type in setOf("current", "preference") }
        val active = eligible.filter { it.statement.isNotBlank() }
            .sortedByDescending { it.latestSourceMessageAt ?: Long.MIN_VALUE }
            .distinctBy { key(it.statement) }
        val activeIds = active.map { it.id }.toSet()
        val excluded = entries.filter { it.id !in activeIds }.map {
            MemoryCandidateScore(it, null, false, when {
                it.statement.isBlank() -> "본문 없음"
                it.status == "conflict" -> "충돌"
                it.status == "superseded" -> "대체됨"
                eligible.any { candidate -> candidate.id == it.id } -> "중복 본문"
                else -> "상태·유형 제외"
            })
        }
        if (active.isEmpty()) {
            onCandidates(excluded)
            return emptyList()
        }
        val queryVector = embedQuery(query)
        suspend fun similarity(text: String): Double {
            val cacheKey = modelKey to text
            val vector = synchronized(vectors) { vectors[cacheKey] } ?: embedDocument(text).also {
                synchronized(vectors) { vectors[cacheKey] = it }
            }
            return cosine(queryVector, vector)
        }
        val topics = active.flatMap { topicPaths[it.id].orEmpty() }.distinctBy { it.key }.sortedBy { it.key }
        suspend fun topicScores(l2Only: Boolean = false): Map<String, Double> =
            topics.associate { it.key to similarity(if (l2Only) it.l2 else it.text) }
        var hierarchyScores = emptyMap<String, Double>()
        var hierarchyReason: String? = null
        val pool = if (mode == MemorySearchMode.L2_INDEX) {
            hierarchyScores = topicScores(l2Only = true)
            val bestTopic = hierarchyScores.filterValues(Double::isFinite).maxByOrNull { it.value }?.key
            hierarchyReason = "L2 인덱스 우선: ${bestTopic ?: "분류 없음"}"
            active.filter { entry -> bestTopic != null && topicPaths[entry.id].orEmpty().any { it.key == bestTopic } }
        } else active
        val scored = pool.map { it to similarity(it.statement) }
        onScores(scored.size, scored.map { it.second }.filter { it.isFinite() }.maxOrNull())
        if (mode == MemorySearchMode.CONDITIONAL_HIERARCHY && topics.isNotEmpty()) {
            hierarchyReason = HierarchySearchPolicy.trigger(scored.map { it.second })
            if (hierarchyReason != null) hierarchyScores = topicScores()
        }
        fun hierarchy(entry: ProfileEntryEntity): Double? = topicPaths[entry.id].orEmpty()
            .mapNotNull { hierarchyScores[it.key]?.takeIf(Double::isFinite) }.maxOrNull()
        fun ranking(entry: ProfileEntryEntity, score: Double): Double = score +
            if (mode == MemorySearchMode.CONDITIONAL_HIERARCHY && hierarchyReason != null)
                HierarchySearchPolicy.HIERARCHY_WEIGHT * (hierarchy(entry) ?: 0.0).coerceIn(0.0, 1.0) else 0.0
        val ranked = scored.sortedWith(compareByDescending<Pair<ProfileEntryEntity, Double>> { ranking(it.first, it.second) }
            .thenByDescending { it.second }
            .thenByDescending { it.first.latestSourceMessageAt ?: Long.MIN_VALUE }
            .thenBy { it.first.id })
        // Hierarchy can reorder eligible facts but cannot promote an unrelated fact over the semantic floor.
        val selected = ranked.filter { it.second >= MIN_SIMILARITY }.take(MAX_FACTS).map { it.first }
        val selectedIds = selected.map { it.id }.toSet()
        onCandidates(ranked.map { (entry, score) ->
            val included = entry.id in selectedIds
            MemoryCandidateScore(entry, score.takeIf { it.isFinite() }, included, when {
                !score.isFinite() -> "유효 벡터 없음"
                score < MIN_SIMILARITY -> "기준 미달"
                !included -> "상위 ${MAX_FACTS}개 제한"
                else -> "선택"
            }, hierarchy(entry), ranking(entry, score).takeIf(Double::isFinite), hierarchyReason)
        } + active.filter { entry -> pool.none { it.id == entry.id } }.map {
            MemoryCandidateScore(it, null, false, "L2 범위 밖", hierarchy(it), null, hierarchyReason)
        } + excluded)
        return selected
    }

    fun context(selected: List<ProfileEntryEntity>): String? {
        var included = 0
        val result = buildString {
            appendLine("[사용자 프로필]")
            appendLine("사용자의 이전 발화에서 정리한 관련 정보입니다. 현재 발화가 다르면 현재 발화를 우선하세요.")
            for (entry in selected) {
                val label = if (entry.type == "current") "현재" else "관련 선호"
                val line = "- $label: ${entry.statement}\n"
                if (length + line.length > MAX_CHARS) continue
                append(line)
                included++
            }
        }.trimEnd()
        return result.takeIf { included > 0 }
    }

    /** Evaluation cold-start boundary; cached vectors never contain model-independent results. */
    fun clearEmbeddingCache() = synchronized(vectors) { vectors.clear() }

    private fun cosine(a: FloatArray, b: FloatArray): Double {
        if (a.isEmpty() || a.size != b.size) return Double.NEGATIVE_INFINITY
        var dot = 0.0
        var aa = 0.0
        var bb = 0.0
        for (i in a.indices) {
            if (!a[i].isFinite() || !b[i].isFinite()) return Double.NEGATIVE_INFINITY
            dot += a[i].toDouble() * b[i]
            aa += a[i].toDouble() * a[i]
            bb += b[i].toDouble() * b[i]
        }
        return if (aa > 0 && bb > 0) dot / sqrt(aa * bb) else Double.NEGATIVE_INFINITY
    }

    private fun key(value: String) = value.lowercase(Locale.KOREA).replace(Regex("\\s+"), " ").trim()
}
