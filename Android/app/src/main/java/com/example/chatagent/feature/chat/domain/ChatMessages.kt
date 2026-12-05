package com.example.chatagent.feature.chat.domain

/** App processing and error messages; character speech lives in CharacterMessages. */
object ChatMessages {
    object Status {
        const val waitToSend = "진행 중인 작업이 끝나면 메시지를 다시 보내주세요."
        const val waitForRecommendationTask = "진행 중인 작업이 끝나면 산책 추천을 눌러주세요."
        const val enableHistoryForWalk = "산책 추천을 받으려면 기록 연결을 켜주세요."
        const val interpreting = "쿼리 해석 중…"
        const val preparingModel = "모델을 준비하는 중…"
        const val thinking = "답변 생각 중…"
        const val cancelled = "응답이 취소되었습니다."
        const val recommendationChecking = "현재 위치·날씨와 산책 기록을 살펴보고 있어요…"
        const val recommendationSelecting = "현재 상황에 맞는 추천을 고르고 있어요…"
        const val recommendationCancelled = "산책 추천을 취소했어요."
        const val recommendationFailed = "산책 추천을 완료하지 못했어요. 잠시 후 다시 눌러주세요."
        const val modelLoadFailed = "대화 모델을 불러오지 못했습니다."
        const val incompleteAnswer = "답변을 완성하지 못했습니다."

        fun generationFailed(message: String) = "답변을 생성할 수 없습니다: $message"
        fun generationFailedWithModelHint(message: String) =
            "답변을 생성할 수 없습니다: $message\n상단에서 모델이 정상 로드되었는지 확인해주세요."
    }
}
