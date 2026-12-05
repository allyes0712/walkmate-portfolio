package com.example.chatagent.feature.chat.prompt

/** Short conditional History instructions live together; data formatting stays separate. */
internal object HistoryContextPolicy {
    val ACTIVE_HISTORY = """
        현재 발화와 가장 관련성이 높은 기록입니다.
        명백하게 모순되는 단서가 없는 한 이 기록을 우선 사용하세요.
    """.trimIndent()

    val MEMORY = """
        Evidence priority: RAW HISTORY > USER_EXPLICIT MEMORY > EPISODE SUMMARY > note/기타 설명
        관계 평가는 분리하세요: 음악과 날씨가 잘 어울림은 사용자의 기분이 좋아졌다는 뜻이 아닙니다.
        이 기억이 현재 기록이나 사용자 발화와 충돌하면 현재 사용자 발화와 RAW HISTORY를 우선하세요.
    """.trimIndent()

    val UNRESOLVED_CANDIDATES = """
        [UNRESOLVED HISTORY POLICY]
        현재 ACTIVE HISTORY는 없습니다. 아래 CANDIDATE HISTORIES는 가능한 기록 목록일 뿐입니다.
        후보 중 하나를 임의로 선택하거나 특정 후보의 곡명·장소·날씨·메모를 확정된 사실처럼 말하지 마세요.
        후보들에 공통으로 나타나는 정보만 단정적으로 사용할 수 있습니다.
        특정 기록이 필요하면 후보가 여러 개임을 짧게 알리고 확인 질문은 하나만 하세요.
        사용자가 후보를 명시적으로 선택하기 전까지 active history를 만들지 마세요.
    """.trimIndent()

    val RESPONSE_ACTIVE = """
        - 활성 기록이 충분히 특정되었다면 그 기록의 실제 음악명이나 날씨 정보를 자연스럽게 활용하세요.
    """.trimIndent()

    val RESPONSE_BASE = """
        - 이미 기록에 있는 정보를 사용자에게 다시 캐묻지 마세요.
        - ACTIVE HISTORY에 media.title 또는 media.artist가 있으면 어떤 노래였는지 다시 묻지 말고 실제 음악명을 먼저 사용하세요.
        - 예: media에 곡명이 있으면 '기록상 이때는 [곡명]을 들으셨네요'처럼 확인된 정보를 먼저 언급하세요.
        - 기록만으로 사용자의 감정, 취향, 의도를 단정하지 마세요.
        - 사용자 발화에서 새롭게 드러난 경험이나 평가가 있으면 그것을 중심으로 대화를 이어가세요.
        - 필요할 때만 후속 질문을 하나 하세요.
    """.trimIndent()

    val RESPONSE_CANDIDATES = """
        - 미확정 후보만 있으므로 후보 중 하나를 골라 말하지 마세요.
        - 후보 특유의 곡명·장소·날씨·메모를 '기록상' 사실처럼 사용하지 마세요.
        - 필요한 경우에만 후보가 여러 개라고 알리고 확인 질문을 하나 하세요.
    """.trimIndent()

    val RESPONSE_LENGTH = """
        - 답변은 보통 2~3개의 짧은 문장으로 유지하세요.
    """.trimIndent()

    val RESPONSE_MUSIC_WEATHER = """
        - 음악과 날씨의 어울림을 말한 경우 노래 확인 질문 대신 어울린 이유나 느낌을 물어보세요.
    """.trimIndent()

    // Callers pass single-line, sanitized ID/query values.
    fun confirmedSelection(historyId: String, query: String, time: String): String = """
        [USER CONFIRMED HISTORY SELECTION]
        사용자가 후보 카드에서 history_id=$historyId 기록을 직접 선택했습니다.
        이 기록은 현재 질문 '$query'의 대상으로 확정되었습니다.
        선택된 기록이 없다고 답하거나 다른 기록을 다시 찾지 마세요.
        질문에 필요한 값은 ACTIVE HISTORY에서 직접 답하세요.
        확정 시각: $time
    """.trimIndent()

    private val LOCATION_TEMPLATE = """
        [CURRENT USER LOCATION]
        {{LOCATION}}
        현재 위치는 현재 시점의 참고 정보이며 과거 History의 장소를 덮어쓰지 않습니다.
    """.trimIndent()
    // Trim the template before inserting potentially multiline input.
    fun currentLocation(location: String): String = LOCATION_TEMPLATE.replace("{{LOCATION}}", location)

    private val HINT_TEMPLATE = """
        [INTERPRETATION HINT]
        {{HINT}}
        이 해석은 보조 단서이며 실제 기록이나 사용자의 발화와 충돌하면 따르지 마세요.
    """.trimIndent()
    // Trim the template before inserting potentially multiline input.
    fun interpretationHint(hint: String): String = HINT_TEMPLATE.replace("{{HINT}}", hint)

}
