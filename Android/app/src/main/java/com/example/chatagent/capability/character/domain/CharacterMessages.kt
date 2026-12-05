package com.example.chatagent.capability.character.domain

/** Fixed character speech. Defaults are shared; each character overrides only its own expressions. */
data class CharacterMessages(
    val touchGreetings: List<String> = listOf("반가워!", "쓰다듬어 줘서 좋아!", "오늘도 같이 놀자!", "우리 들판, 참 포근하지?", "너 오니까 기분 좋아!"),
    val conversation: Conversation = Conversation(),
    val recommendation: Recommendation = Recommendation(),
    val outfit: Outfit = Outfit(),
    val history: History = History()
) {
    data class Conversation(
        val greeting: String = "반가워! 산책 이야기나 궁금한 점을 편하게 말해줘.",
        val historySelected: String = "선택한 기록에 대해 이야기해볼까? 궁금한 점이나 그때의 생각을 편하게 말해줘.",
        val allHistoryConnected: String = "전체 기록이 연결됐어. 기록에 관해 무엇이든 물어봐.",
        val reset: String = "대화를 새로 시작했어. 궁금한 점을 말해줘.",
        val storedConversationsDeleted: String = "저장된 대화를 비웠어. 새로운 이야기를 해볼까?",
        val selectHistoryCard: String = "어떤 기록인지 카드를 골라줘.",
        val noMatchingRecord: String = "조건에 맞는 기록을 찾지 못했어."
    )

    data class Recommendation(
        val enableHistory: String = "기록을 바탕으로 추천하려면 기록 연결을 켜줘.",
        val clarifyDomain: String = "산책 경로, 노래, 옷차림 중 어떤 추천을 원해? 함께 추천받을 수도 있어.",
        val unsupportedDomain: String = "지금은 산책 경로·노래·옷차림을 추천할 수 있어. 이 중 어떤 분야를 추천해줄까?",
        val clarifyFeeling: String = "추천에 대한 느낌과 원하는 변경을 조금 더 알려줘.",
        val noPreviousRecommendation: String = "어떤 추천에 대한 반응인지 확인할 수 없어. 먼저 경로나 노래 추천을 요청해줘.",
        val clarifyChange: String = "추천을 어떻게 바꾸고 싶은지 조금 더 알려줘.",
        val newDomainRequired: String = "직전 추천에 없는 분야야. 해당 분야를 새로 추천해 달라고 말해줘.",
        val clarifyChangeDomain: String = "경로·노래·옷차림 중 어떤 추천을 바꿀까?",
        val routeConditionRequired: String = "가까운 경로와 짧은 경로 중 원하는 조건으로 경로 추천을 요청해줘.",
        val unsupportedRefinement: String = "그 조건에 맞춘 세부 조정은 아직 지원하지 않아. 경로는 다른 곳·더 가까운 곳·더 짧은 코스, 노래는 다른 곡으로 바꿀 수 있어.",
        val currentConditionsOnly: String = "지금은 현재 위치·날씨 기준의 추천을 지원해. 지정한 시간이나 세부 조건을 반영한 추천은 아직 준비 중이야. 현재 기준으로 추천해줄까?",
        val accepted: String = "마음에 들었구나! 이번 추천이 좋았다는 반응으로 남겨둘게.",
        val feedbackSaved: String = "추천에 대한 반응을 남겨둘게. 어떤 부분을 바꾸면 좋을지 알려주면 다시 골라볼게.",
        val unknownPreviousLength: String = "이전 경로의 길이를 확인할 수 없어 더 짧은지 비교하기 어려워. 다른 경로로 요청해줘.",
        val unknownCurrentLocation: String = "현재 위치를 확인하지 못해 더 가까운 경로를 비교할 수 없어. 위치 권한을 확인해줘.",
        val noPreviousRoute: String = "이전 추천 경로가 없어 거리를 비교할 수 없어. 먼저 경로 추천을 요청해줘.",
        val unsupportedOutfitLocation: String = "특정 장소의 옷차림은 아직 지원하지 않아. 현재 위치의 날씨 기준으로 요청해줘.",
        val noLocationRecords: String = "요청한 장소와 연결된 기록이 없어 추천할 수 없어. 다른 장소를 골라줘.",
        val noRoute: String = "추천할 산책 경로가 아직 없어. 경로가 저장된 산책 기록을 남기면 그때 들었던 노래와 함께 추천해줄게.",
        val noAlternativeRoute: String = "이전 추천 경로를 제외하면 조건에 맞는 다른 산책 경로가 없어. 조건을 바꾸거나 새 추천을 요청해줘.",
        val noSongs: String = "추천할 노래 기록이 아직 없어. 산책 중 들은 곡이 쌓이면 추천해줄게.",
        val noAlternativeSongs: String = "이전에 추천한 곡을 제외하면 추천할 다른 노래 기록이 없어. 새 추천을 요청하면 다시 전체 곡에서 고를게.",
        val weatherUnavailableForMusic: String = "현재 날씨는 확인하지 못해 저장된 청취 기록을 참고했어.",
        val weatherUnavailableForRoute: String = "\n현재 날씨를 확인하지 못해 과거 산책 기록을 중심으로 골랐어.",
        val routeProximityUnknown: String = "현재 위치를 확인하지 못해 가까운 경로인지는 확인하지 못했어.\n",
        val noLinkedSongs: String = "\n\n아직 산책과 연결된 노래 기록이 없어.",
        val linkedSongsHeading: String = "\n\n함께 들을 노래\n",
        val memoriesHeading: String = "\n이 산책에 연결된 메모·대화 기억\n",
        val profileHeading: String = "추천 시 확인한 사용자 프로필",
        val feedbackAppliedIntro: String = "말해준 반응을 반영해 다시 골랐어."
    ) {
        fun feedbackApplied(text: String) = "$feedbackAppliedIntro\n\n$text"
        fun currentWeather(weather: String, temperature: Float?) = "현재 위치 기준 조회 날씨: $weather ${temperature}°C."
        fun songList(conditions: String) = "$conditions\n\n추천 노래\n"
        fun currentProfile(statement: String) = "\n• 현재: $statement"
        fun relatedPreference(statement: String) = "\n• 관련 선호: $statement"
        fun routeSongReason(count: Int) = "이 경로 묶음에서 ${count}회 관측"
        fun weatherSongReason(count: Int) = "비슷한 기온·날씨의 산책에서 ${count}회 관측"
        fun overallSongReason(count: Int) = "전체 산책에서 ${count}회 관측"
        fun walkLabel(date: String) = "$date 산책"
        fun routeSuggestion(location: String) = "${location}에 남긴 산책 경로는 어때?\n"
        fun routeSelected(date: String, count: Int) = "$date 기록을 골랐어. 겹치는 경로 기록 ${count}건을 참고했어."
        fun routeDistance(distance: String) = " 거리 약 ${distance}km"
        fun routeDuration(minutes: Long) = " · 당시 ${minutes}분"
        fun routeProximity(distance: String) = "현재 위치에서 경로까지 직선거리 약 ${distance}km야.\n"
        fun weatherChecked(time: String, weather: String, temperature: Float?) = "\n$time 현재 위치 기준 날씨 조회: $weather ${temperature}°C. "
        fun historicalWeather(weather: String, temperature: Float) = "추천 기록 당시에는 $weather ${temperature}°C였어. "
        fun routeEvidence(date: String, shortId: String) = "\n근거: $date 산책 기록 · $shortId"
    }

    data class Outfit(
        val unknownTemperature: String = "현재 기온을 확인하지 못해 옷차림을 추천하기 어려워. 위치 권한과 날씨 연결을 확인한 뒤 다시 요청해줘.",
        val cold: String = "따뜻한 외투와 여러 겹의 옷을 챙겨봐.",
        val cool: String = "벗고 입기 쉬운 겉옷을 챙겨봐.",
        val hot: String = "가볍고 통기성 좋은 옷을 입고, 더우면 산책을 짧게 해봐.",
        val mild: String = "가벼운 옷에 필요하면 벗을 수 있는 얇은 겉옷을 준비해봐.",
        val rain: String = " 비나 눈에 대비하고, 상황에 따라 산책을 미루는 것도 좋아.",
        val walkRain: String = "비나 눈이 오는 상황이면 산책을 미루는 것도 좋아.",
        val walkHot: String = "가벼운 옷차림으로, 더우면 짧게 걸어봐.",
        val walkMild: String = "바람과 체감온도에 맞춰 옷차림을 조절해봐."
    ) {
        fun answer(weather: String, temperature: Float, clothes: String, rain: String) = "옷차림 추천\n현재 위치 기준 조회 날씨: $weather ${temperature}°C. $clothes$rain\n체감온도와 개인 차이에 맞춰 조절해줘."
    }

    data class History(
        val noMatchingRecords: String = "조건에 맞는 기록은 찾지 못했어.",
        val cannotCalculate: String = "조건에 맞는 기록이 없어서 계산할 수 없어.",
        val unsupportedCalculation: String = "요청한 계산 방식은 아직 지원하지 않아.",
        val noNeighborhoodAddress: String = "동 단위로 확인할 수 있는 산책 주소가 없어.",
        val neighborhoodCountExplanation: String = "상세 주소별 횟수와 동네 전체 횟수는 달라.",
        val correctEarlierNeighborhoodCount: String = "앞서 말한 2회는 같은 상세 주소가 나온 횟수였어. 동네 전체 횟수로 답한 건 잘못됐어. ",
        val routeMayCrossNeighborhoods: String = "경로가 여러 동네를 지나면 각 동네에 함께 포함될 수 있어.",
        val unavailableField: String = "기록에 없음"
    ) {
        fun matchingRecords(count: Int) = "조건에 맞는 기록이 ${count}개 있어."
        fun noAggregateInformation(field: String) = "집계할 $field 정보가 없어."
        fun frequencyHeading(field: String) = "$field 빈도: "
        fun recordCount(count: Int) = "기록은 ${count}개야."
        fun musicCount(count: Int) = "기록된 음악 재생 횟수는 ${count}회야."
        fun locationCount(count: Int) = "기록된 장소는 ${count}곳이야."
        fun matchingRecordCount(count: Int) = "조건에 맞는 기록은 ${count}개야."
        fun numericResult(operator: String, field: String, value: String) = "$operator $field: $value"
        fun topNeighborhood(name: String, count: Int) = "저장된 주소의 법정동 기준으로는 ${name}이 산책 기록 ${count}건으로 가장 많아. "
        fun neighborhoodRoutePrefix(name: String) = "산책 경로·주소에서 $name"
        fun neighborhoodRouteCount(count: Int) = "과 연결된 기록은 ${count}건이야. "
        fun fieldAnswer(recordedAt: String, facts: String) = "$recordedAt 기록 — $facts"
    }

    companion object {
        val DEFAULT = CharacterMessages()
    }
}
