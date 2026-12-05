package com.example.chatagent.feature.chat.retrieval.temporal

import org.json.JSONObject

data class TemporalEvidenceClassification(
    val evidence: String,
    val isTemporal: Boolean,
    val direction: Int?,
    val amount: Int?,
    val unit: String?,
    val mode: String?,
    val approximate: Boolean
)

data class TemporalInterpretation(
    val conditions: List<TemporalCondition> = emptyList(),
    /** 새 conditions/is_temporal 스키마의 모델 출력. false가 있으면 note 중심 semantic ranking을 요청한다. */
    val classifications: List<TemporalEvidenceClassification> = emptyList(),
    val semanticEvidence: List<String> = emptyList(),
    val rawResult: String = "",
    val prompt: String = "",
    val lexical: TemporalLexicalResult = TemporalLexicalResult()
)

/** Temporal 모델의 JSON 결과를 안전하게 파싱한다. */
object TemporalInterpretationParser {
    fun parse(raw: String, prompt: String = ""): TemporalInterpretation = runCatching {
        val clean = raw.replace("```json", "", ignoreCase = true).replace("```", "").trim()
        val start = clean.indexOf('{')
        val end = clean.lastIndexOf('}')
        if (start < 0 || end <= start) return TemporalInterpretation(rawResult = raw, prompt = prompt)
        val json = JSONObject(clean.substring(start, end + 1))
        val array = json.optJSONArray("conditions") ?: json.optJSONArray("temporal_conditions")
        val inferredSemanticEvidence = mutableListOf<String>()
        val classifications = mutableListOf<TemporalEvidenceClassification>()
        val conditions = buildList {
            if (array != null) for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val evidence = item.optString("evidence").trim()
                if (evidence.isBlank()) continue
                val direction = item.optInt("direction", Int.MIN_VALUE).takeUnless { it == Int.MIN_VALUE }
                val amount = item.optInt("amount", Int.MIN_VALUE).takeUnless { it == Int.MIN_VALUE }
                val unit = item.optString("unit").takeIf { it.isNotBlank() && it != "null" }
                val mode = item.optString("mode").takeIf { it.isNotBlank() && it != "null" }
                val isTemporal = parseIsTemporal(item, direction, amount, unit, mode)
                val approximate = item.optBoolean("approximate", false)
                classifications += TemporalEvidenceClassification(
                    evidence = evidence,
                    isTemporal = isTemporal,
                    direction = direction,
                    amount = amount,
                    unit = unit,
                    mode = mode,
                    approximate = approximate
                )
                val condition = TemporalCondition(
                    evidence = evidence,
                    direction = direction,
                    amount = amount,
                    unit = unit,
                    mode = mode,
                    approximate = approximate
                )
                if (item.has("is_temporal")) {
                    // 새 스키마에서는 true만 기존 Temporal 계산으로 전달한다.
                    // false는 출력 검증용 classifications에만 보존한다.
                    if (isTemporal) add(condition)
                } else if (
                    condition.direction == null && condition.amount == null &&
                    condition.unit == null && condition.mode == null
                ) {
                    // 구형 스키마 호환: 모든 값이 null인 조건은 semantic evidence로 복구한다.
                    inferredSemanticEvidence += evidence
                } else {
                    add(condition)
                }
            }
        }
        val explicitSemanticEvidence = json.optJSONArray("semantic_evidence")?.let { semanticArray ->
            buildList {
                for (i in 0 until semanticArray.length()) {
                    semanticArray.optString(i).trim().takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.orEmpty()
        TemporalInterpretation(
            conditions = conditions,
            classifications = classifications,
            semanticEvidence = (explicitSemanticEvidence + inferredSemanticEvidence).distinct(),
            rawResult = raw,
            prompt = prompt
        )
    }.getOrDefault(TemporalInterpretation(rawResult = raw, prompt = prompt))

    private fun parseIsTemporal(
        item: JSONObject,
        direction: Int?,
        amount: Int?,
        unit: String?,
        mode: String?
    ): Boolean {
        if (!item.has("is_temporal") || item.isNull("is_temporal")) {
            return direction != null || amount != null || unit != null || mode != null
        }
        return when (val value = item.opt("is_temporal")) {
            is Boolean -> value
            is Number -> value.toInt() != 0
            is String -> value.equals("true", ignoreCase = true) || value == "1"
            else -> false
        }
    }
}
