package com.example.chatagent.feature.chat.retrieval.query

object InterpretationHintBuilder {
    fun build(query: ExtractedSearchQuery): String? {
        val topics = query.conditions.mapNotNull { condition ->
            when (condition.field) {
                "MEDIA" -> "music"
                "WEATHER" -> "weather"
                "ACTIVITY" -> "walk"
                "MOOD" -> "mood"
                else -> null
            }
        }.toSet()
        return build(topics, query.intent)
    }

    fun build(topics: Set<String>, intent: String? = null): String? {
        if ("music" in topics && "weather" in topics) {
            return """
                현재 발화는 당시 재생된 음악과 날씨 또는 분위기의 관계를
                사용자가 평가하는 맥락일 가능성이 높습니다.
                기록에 음악 정보가 있다면 어떤 음악인지 다시 묻기보다
                사용자의 평가나 그 이유를 중심으로 대화를 이어가세요.
            """.trimIndent()
        }
        if ("walk" in topics && "mood" in topics) {
            return """
                현재 발화는 산책과 사용자의 기분 또는 기분 변화의 관계를
                이야기하는 맥락일 가능성이 높습니다.
                기록만으로 감정을 추측하지 말고 사용자가 직접 표현한 변화에 집중하세요.
            """.trimIndent()
        }
        return when (intent) {
            "EPISODE_REFLECTION", "recall_and_reflect" ->
                "활성 기록이 있다면 해당 산책 또는 외출 경험을 중심으로 대화를 이어가세요."
            else -> null
        }
    }
}
