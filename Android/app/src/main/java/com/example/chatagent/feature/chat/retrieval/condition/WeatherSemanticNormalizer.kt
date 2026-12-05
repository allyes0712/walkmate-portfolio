package com.example.chatagent.feature.chat.retrieval.condition

import com.example.chatagent.feature.chat.retrieval.embedding.CosineSimilarity
import com.example.chatagent.feature.chat.retrieval.embedding.TextEmbeddingModel
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class WeatherNormalizationDecision(
    val evidence: String,
    val canonical: String?,
    val topScore: Float?,
    val margin: Float?,
    val scores: Map<String, Float> = emptyMap()
)

data class WeatherNormalizationResult(
    val conditions: List<QueryCondition>,
    val decisions: List<WeatherNormalizationDecision>
)

/**
 * Maps free-form WEATHER evidence onto the five values stored by the weather provider.
 *
 * Embedding is used only as a small classifier. History membership is still decided by an
 * exact Room query against weather_snapshots.condition, so aggregate/exists counts never depend
 * directly on a cosine threshold.
 */
class WeatherSemanticNormalizer(
    private val minimumScore: Float = DEFAULT_MINIMUM_SCORE,
    private val minimumMargin: Float = DEFAULT_MINIMUM_MARGIN
) {
    suspend fun normalize(
        conditions: List<QueryCondition>,
        model: TextEmbeddingModel
    ): WeatherNormalizationResult {
        val decisions = mutableListOf<WeatherNormalizationDecision>()
        val normalized = conditions.map { condition ->
            if (!condition.field.equals("WEATHER", ignoreCase = true)) return@map condition
            val evidence = condition.evidence.ifBlank { condition.value }.trim()
            canonicalValue(evidence)?.let { canonical ->
                decisions += WeatherNormalizationDecision(evidence, canonical, 1f, 1f,
                    mapOf(canonical to 1f))
                return@map condition.copy(value = canonical)
            }
            if (evidence.isBlank()) return@map condition

            // EmbeddingGemma's model card requires an instructional prefix for classification.
            // Both the observation and the preset labels live in the same classification space.
            val queryVector = model.embed(classificationInput(evidence))
            val scores = prototypeVectors(model).mapValues { (_, vector) ->
                CosineSimilarity.score(queryVector, vector)
            }
            val ranked = scores.entries.sortedByDescending { it.value }
            val top = ranked.firstOrNull()
            val margin = if (ranked.size >= 2) top!!.value - ranked[1].value else 0f
            val accepted = top?.takeIf { it.value >= minimumScore && margin >= minimumMargin }
            decisions += WeatherNormalizationDecision(
                evidence = evidence,
                canonical = accepted?.key,
                topScore = top?.value,
                margin = margin,
                scores = scores
            )
            if (accepted == null) condition else condition.copy(value = accepted.key)
        }
        return WeatherNormalizationResult(normalized, decisions)
    }

    companion object {
        const val DEFAULT_MINIMUM_SCORE = 0.35f
        const val DEFAULT_MINIMUM_MARGIN = 0.03f
        val CANONICAL_CONDITIONS = listOf("맑음", "구름많음", "흐림", "비", "눈")
        private const val CLASSIFICATION_PREFIX = "task: classification | query: "
        private const val PROTOTYPE_VERSION = "weather-classification-v2"
        private val PROTOTYPE_TEXT = mapOf(
            "맑음" to "날씨 상태는 맑음. 맑은 날, 맑은날, 화창한 날, 햇빛이 나는 날.",
            "구름많음" to "날씨 상태는 구름많음. 구름이 많은 날, 구름 낀 날, 구름 낀 하늘.",
            "흐림" to "날씨 상태는 흐림. 흐린 날, 흐렸던 날, 잔뜩 흐린 하늘.",
            "비" to "날씨 상태는 비. 비 오는 날, 비온날, 비가 내리는 날, 소나기.",
            "눈" to "날씨 상태는 눈. 눈 오는 날, 눈온날, 눈이 내리는 날, 강설."
        )
        private val prototypeCache = mutableMapOf<String, Map<String, FloatArray>>()
        private val cacheMutex = Mutex()

        fun canonicalValue(value: String): String? = value.trim().takeIf(CANONICAL_CONDITIONS::contains)

        internal fun classificationInput(value: String): String = CLASSIFICATION_PREFIX + value.trim()

        private suspend fun prototypeVectors(model: TextEmbeddingModel): Map<String, FloatArray> =
            cacheMutex.withLock {
                val key = "${model.cacheKey}:$PROTOTYPE_VERSION"
                prototypeCache[key] ?: CANONICAL_CONDITIONS.associateWith { canonical ->
                    model.embed(classificationInput(PROTOTYPE_TEXT.getValue(canonical)))
                }.also { prototypeCache[key] = it }
            }
    }
}
