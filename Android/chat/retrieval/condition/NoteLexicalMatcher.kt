package com.example.chatagent.feature.chat.retrieval.condition

/**
 * 자연어 NOTE evidence를 Room의 substring 검색에 연결한다.
 *
 * 우선 원문 전체를 검색한다. 저장 문장과 표현이 달라 전체 문장이 일치하지 않으면
 * 공백/문장부호로 나눈 토큰을 각각 검색하고, 결과가 가장 적은 토큰을 선택한다.
 * 가장 희소한 토큰은 일반적인 동작 표현보다 사건의 핵심 명사일 가능성이 높다.
 * 예: `고양이 보러 간날`과 `고양이를 만나러 갔다`는 `고양이`로 연결된다.
 *
 * 특정 도메인 단어를 하드코딩하지 않으며, 한 글자/일반 질문어는 검색 근거에서 뺀다.
 */
internal object NoteLexicalMatcher {
    fun findBestMatches(
        evidence: String,
        search: (String) -> Set<String>
    ): Set<String> {
        val normalized = evidence.trim()
        if (normalized.isEmpty()) return emptySet()

        val fullEvidenceMatches = search(normalized)
        if (fullEvidenceMatches.isNotEmpty()) return fullEvidenceMatches

        return tokens(normalized)
            .map { token -> token to search(token) }
            .filter { (_, ids) -> ids.isNotEmpty() }
            // 같은 수의 기록이 잡히면 더 긴 토큰을 우선하여 우연한 부분 일치를 줄인다.
            .minWithOrNull(compareBy<Pair<String, Set<String>>> { it.second.size }
                .thenByDescending { it.first.length })
            ?.second
            .orEmpty()
    }

    internal fun tokens(evidence: String): List<String> = evidence
        .lowercase()
        .split(Regex("[^가-힣a-z0-9]+"))
        .map(String::trim)
        .filter { token -> token.length >= 2 && token !in WEAK_QUERY_TERMS }
        .distinct()

    private val WEAK_QUERY_TERMS = setOf(
        "기록", "그날", "그때", "언제", "뭐야", "무엇", "알려줘", "보여줘"
    )
}
