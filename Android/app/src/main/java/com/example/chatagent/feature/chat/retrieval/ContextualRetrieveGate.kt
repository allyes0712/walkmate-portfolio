package com.example.chatagent.feature.chat.retrieval

/**
 * 확정된 History를 이야기하는 중 소형 QExtractor가 일반 서술을 retrieve로 오판해
 * 다른 episode로 전환하는 것을 막는다. 새 검색은 원문에 조회/전환 의도가 직접
 * 드러날 때만 허용한다.
 */
object ContextualRetrieveGate {
    private val lookupCue = Regex(
        "보여(?:줘|줄래|봐)|찾아(?:줘|줄래|봐)|알려(?:줘|줄래)|꺼내(?:줘|봐)|" +
            "조회|검색|확인해|기억나|기억해|뭐였|무엇이었|어디였|언제였|어땠|" +
            "몇\\s*(?:번|개|분|시간|km|킬로)|얼마(?:나|였)|있(?:어|었어)\\s*\\?"
    )
    private val explicitSwitchCue = Regex(
        "다른\\s*(?:기록|거)|그\\s*(?:얘기|기록)\\s*말고|" +
            "(?:기록|히스토리)(?:로|으로)\\s*(?:바꿔|넘어가)|새\\s*기록"
    )
    private val explicitRecordRequest = Regex(
        "(?:기록|히스토리).*(?:보여|찾아|알려|꺼내|조회|검색|확인)|" +
            "(?:보여|찾아|알려|꺼내|조회|검색|확인).*(?:기록|히스토리)"
    )
    private val latestRecordReference = Regex(
        "(?:방금|아까|최신|가장\\s*최근|제일\\s*최근|최근)\\s*(?:의\\s*)?(?:기록|히스토리)|" +
            "(?:기록|히스토리).*(?:방금|아까|최신|가장\\s*최근|제일\\s*최근)"
    )

    fun shouldKeepActiveAsConversation(
        userMessage: String,
        requestType: HistoryRequestType,
        activeHistoryIds: List<String>
    ): Boolean {
        if (requestType != HistoryRequestType.RETRIEVE || activeHistoryIds.isEmpty()) return false
        return !hasExplicitLookupOrSwitchIntent(userMessage)
    }

    fun hasExplicitLookupOrSwitchIntent(userMessage: String): Boolean {
        val normalized = userMessage.lowercase().replace(Regex("\\s+"), " ").trim()
        return lookupCue.containsMatchIn(normalized) ||
            explicitSwitchCue.containsMatchIn(normalized) ||
            explicitRecordRequest.containsMatchIn(normalized) ||
            latestRecordReference.containsMatchIn(normalized)
    }
}
