package com.example.chatagent.feature.chat.retrieval.temporal

/**
 * 신규 semantic 경로용 최소 extractor. 의미/활동/미디어 분류는 하지 않고,
 * 원문에 실제로 등장한 날짜·시간 evidence만 그대로 돌려준다.
 */
data class TemporalEvidence(
    val dateEvidence: List<String> = emptyList(),
    val timeEvidence: List<String> = emptyList(),
    val dateScope: TemporalScope? = null,
    val timeScope: TemporalScope? = null
) {
    /** 원문 기반 deterministic evidence와 모델의 검증된 evidence를 손실 없이 합친다. */
    fun merge(other: TemporalEvidence): TemporalEvidence = TemporalEvidence(
        dateEvidence = (dateEvidence + other.dateEvidence).distinct(),
        timeEvidence = (timeEvidence + other.timeEvidence).distinct(),
        dateScope = dateScope ?: other.dateScope,
        timeScope = timeScope ?: other.timeScope
    )
}

object MinimalTemporalExtractor {
    private val datePatterns = listOf(
        Regex(
            "(?:(?:\\d{4}년\\s*)?\\d{1,2}월\\s*\\d{1,2}일)|" +
                "(?:(?:지난달|다음달|이번달)\\s*\\d{1,2}일)|" +
                "(?:(?:\\d+|한|두|세|네|일|이|삼|사|오|육|칠|팔|구|십)\\s*주\\s*(?:전|후)\\s*(?:월요일|화요일|수요일|목요일|금요일|토요일|일요일)?)|" +
                "(?:(?:지난주|다음주|이번주)\\s*(?:월요일|화요일|수요일|목요일|금요일|토요일|일요일))|" +
                "(?:월요일|화요일|수요일|목요일|금요일|토요일|일요일)(?:마다)?|주말(?:마다)?|평일(?:마다)?|" +
                "오늘|어제|그저께|내일|글피|모레|지난주|다음주|이번주|지난달|다음달|이번달|" +
                "최근\\s*일주일|최근(?!\\s*(?:\\d+|한|두|세|네|일|이|삼|사|오|육|칠|팔|구|십)\\s*(?:일|주|달|개월|시간|분|년))|한\\s*달\\s*전|" +
                "하루\\s*전|이틀\\s*전|사흘\\s*전|삼일\\s*전|" +
                "\\d+일\\s*(?:쯤\\s*)?(?:전|후)(?:부터)?|\\d+주\\s*전|" +
                "\\d{1,2}월\\s*\\d{1,2}일"
        )
    )
    private val timePatterns = listOf(
        Regex("이른\\s*아침|늦은\\s*아침|저녁때|늦은\\s*저녁|늦은\\s*밤|밤늦게|점심때|아침|오전|낮|한낮|점심|오후|저녁|밤|새벽|방금|아까|좀\\s*전에|조금\\s*전|몇\\s*시간\\s*전"),
        Regex("(?<!\\d)(?:(?:오전|오후)\\s*)?\\d{1,2}시(?!\\s*간)(?:\\s*(?:반|\\d{1,2}분))?")
    )

    fun extract(text: String): TemporalEvidence {
        fun collect(patterns: List<Regex>): List<String> = patterns.flatMap { pattern ->
            pattern.findAll(text).map { it.value }.toList()
        }.distinct()
        return TemporalEvidence(collect(datePatterns), collect(timePatterns))
    }

}
