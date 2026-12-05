package com.example.chatagent.feature.chat.retrieval.condition

import com.example.chatagent.feature.chat.retrieval.query.QueryCondition

data class NormalizedSearchConditions(
    val conditions: List<QueryCondition>,
    val removed: List<QueryCondition>
)

/**
 * QExtractor가 같은 사건 표현을 여러 field로 중복 분류한 결과를 SQL 근거로 정리한다.
 *
 * 더 긴 NOTE/ROUTE/MOOD condition이 Room에서 실제 기록을 찾았고, 그 안에 포함된
 * 짧은 condition은 자기 field SQL 결과가 0건이면 독립적인 AND 조건으로 보지 않는다.
 * 예: `LOCATION:야시장`, `NOTE:간`, `NOTE:야시장 간 날` 중 마지막 NOTE만 SQL로
 * 기록을 찾았다면 앞의 두 조건은 중복/오분류로 제거한다.
 *
 * 반대로 LOCATION 등 짧은 condition도 자기 SQL 결과가 있으면 그대로 유지한다.
 * 따라서 실제 주소 조건과 사건 NOTE가 함께 주어진 검색의 AND 의미는 보존된다.
 */
internal object SearchConditionNormalizer {
    fun normalize(
        conditions: List<QueryCondition>,
        sqlMatches: Map<QueryCondition, Set<String>>
    ): NormalizedSearchConditions {
        if (conditions.size < 2) return NormalizedSearchConditions(conditions, emptyList())

        val verifiedSemanticAnchors = conditions.filter { condition ->
            condition.field.uppercase() in SEMANTIC_FIELDS &&
                sqlMatches[condition].orEmpty().isNotEmpty()
        }
        val eventAnchors = conditions.filter { condition ->
            condition.field.uppercase() in setOf("NOTE", "ACTIVITY") &&
                condition.searchText().let { Regex("(?:날|때)(?:$|\\s)").containsMatchIn(it) }
        }
        if (verifiedSemanticAnchors.isEmpty() && eventAnchors.isEmpty()) {
            return NormalizedSearchConditions(conditions, emptyList())
        }

        val removed = conditions.filter { condition ->
            if (sqlMatches[condition].orEmpty().isNotEmpty()) return@filter false
            val conditionText = condition.searchText()
            val verifiedDuplicate = conditionText.isNotEmpty() && verifiedSemanticAnchors.any { anchor ->
                anchor != condition && anchor.searchText().let { anchorText ->
                    anchorText.length > conditionText.length &&
                        anchorText.contains(conditionText, ignoreCase = true)
                }
            }
            // "야시장 간 날"의 야시장을 주소로도 뽑았지만 주소 SQL은 0건인
            // 경우, 사건 속 표현을 독립된 LOCATION 제약으로 중복 적용하지 않는다.
            val eventDuplicate = condition.field.equals("LOCATION", ignoreCase = true) &&
                conditionText.isNotEmpty() && eventAnchors.any { anchor ->
                    anchor.searchText().let { text ->
                        text.length > conditionText.length && text.contains(conditionText, ignoreCase = true)
                    }
                }
            verifiedDuplicate || eventDuplicate
        }
        return NormalizedSearchConditions(
            conditions = conditions.filterNot { it in removed },
            removed = removed
        )
    }

    private fun QueryCondition.searchText(): String = evidence.ifBlank { value }.trim()

    private val SEMANTIC_FIELDS = setOf("NOTE", "ROUTE", "MOOD")
}
