package com.example.chatagent.feature.chat.retrieval.condition

/**
 * 검색 조건이 실제 History 집합에 포함됐다고 판정하는 정책이다.
 *
 * 구조화된 필드는 Room이 해당 필드에서 직접 확인한 결과만 신뢰한다. 예를 들어
 * LOCATION cosine이 높다는 이유만으로 위치 집계에 포함하면, 비슷한 한국 주소를 가진
 * 거의 모든 기록이 같은 장소로 계산될 수 있다.
 *
 * NOTE/ROUTE/MOOD는 저장 문장이 사용자 표현과 정확히 같지 않은 경우가 많으므로
 * Room 문자열 일치가 없을 때 대응 NOTE embedding을 보조 판정으로 허용한다.
 */
internal enum class HistoryConditionMatchPolicy {
    SQL_ONLY,
    SQL_OR_SEMANTIC
}

internal object HistoryConditionMatcher {
    fun policyFor(field: String): HistoryConditionMatchPolicy = when (field.uppercase()) {
        "NOTE", "ROUTE", "MOOD" -> HistoryConditionMatchPolicy.SQL_OR_SEMANTIC

        // 날짜/시간은 앞단 temporal SQL에서 범위를 제한한다. 그 밖의 구조화된
        // 필드도 각 전용 SQL/조인 결과만 집계·존재 확인의 membership으로 쓴다.
        "DATE", "TIME", "ACTIVITY", "LOCATION", "WEATHER", "MEDIA" ->
            HistoryConditionMatchPolicy.SQL_ONLY

        // 새 필드가 추가됐을 때 embedding만으로 집계 대상이 넓어지지 않도록
        // 알 수 없는 필드는 안전한 쪽(SQL_ONLY)으로 기본 처리한다.
        else -> HistoryConditionMatchPolicy.SQL_ONLY
    }

    fun matches(
        field: String,
        sqlMatched: Boolean,
        sqlMatchAvailable: Boolean = sqlMatched,
        semanticScore: Float?,
        minimumSemanticScore: Float
    ): Boolean {
        if (sqlMatched) return true
        // 같은 condition에 검증 가능한 lexical SQL 결과가 하나라도 있으면 그 집합이
        // embedding보다 우선한다. 다른 기록의 높은 cosine이 lexical 정답을 밀어내거나
        // aggregate/exists 개수를 부풀리지 않도록 semantic fallback을 중단한다.
        if (sqlMatchAvailable) return false
        if (policyFor(field) != HistoryConditionMatchPolicy.SQL_OR_SEMANTIC) return false
        val score = semanticScore ?: return false
        return score.isFinite() && score >= minimumSemanticScore
    }
}
