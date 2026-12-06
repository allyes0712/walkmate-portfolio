# 산책 기록 검색과 대화 기억 실험

“지난주 어디 걸었지?”에는 날짜에 맞는 산책 기록이 필요합니다. 이어서 “그때 무슨 노래 들었지?”라고 물으면 방금 이야기한 산책에서 재생한 곡을 찾아야 합니다. WalkMate에서 이런 대화를 처리하며 무엇을 검색하고, 무엇을 기억하고, 언제 이전 대화를 다시 참고할지 실험했습니다.

## 실험에서 구현까지

| 사용자 발화 예시 | 이 말에 답하기 위해 선택한 방식 | 실험에서 확인한 결과 | 보고서와 코드 |
| --- | --- | --- | --- |
| “지난주 어디 걸었지?”<br>“일주일 전엔 어디 걸었지?” | 앞 질문은 지난주 전체를, 뒤 질문은 일주일 전 하루를 가리킵니다. 시간 표현을 몇 가지 검색 조건으로 나눌 수 있어, 규칙으로 해석하고 남은 표현은 기기에서 LinearSVC로 분류하도록 했습니다. | 합성 47문항에서 LinearSVC는 47개, RoBERTa-small은 46개를 맞혔습니다. CPU 처리 시간 중앙값은 각각 0.35ms와 8.88ms였습니다. 이 비교를 거쳐 시간 해석용 LLM 호출을 없앴습니다. | [시간 표현 실험](reports/temporal-search.md) · [모델 비교](temporal-model-comparison.json) · [앱 분류기](../Android/app/src/main/java/com/example/chatagent/feature/chat/retrieval/temporal/TemporalSvmClassifier.kt) |
| “나간김에 내가 좋아하는 소시지랑 치즈 사왔다.” | 대화에서 드러난 사용자의 선호를 어떻게 저장할까? 다음 추천에 쓸 취향과 오늘 장을 봤다는 행동을 나눠 저장하고, ‘내가 좋아하는’이라는 원문도 근거로 남깁니다. | 파서 테스트에서는 모델이 취향 표시를 빠뜨린 응답을 넣었습니다. 파서는 원문의 ‘내가 좋아하는’을 근거로 기억 유형을 `preference`로 복구했습니다. | [선호 저장 실험](reports/preference-extraction.md) · [복구 테스트](../Android/app/src/test/java/com/example/chatagent/feature/chat/QwenAtomicClaimExtractorTest.kt) · [추출 프롬프트](../Android/app/src/main/java/com/example/chatagent/feature/memory/prompt/templates/memory/memory_extraction.md) · [저장 코드](../Android/app/src/main/java/com/example/chatagent/feature/memory/data/AiMemoryRepository.kt) |
| “이제 비 조금 오면 우산보다 우비가 더 좋아.” | ‘이제’는 같은 상황에서 취향이 바뀌었다는 단서입니다. 두 기억이 충돌하는 조건과 각각의 발화 시점을 살펴, 새 취향이 예전 취향을 대체하면 검색에 반영하도록 했습니다. | 네 사례에서 대체 관계를 표시하자 예전 선호가 프롬프트에 들어간 경우는 4건에서 0건으로 줄었습니다. | [취향 변화 실험](reports/preference-updates.md) · [조건별 결과](memory/relations/summary.json) · [답변 판독](memory/relations/review.json) |
| “그날은 생각보다 괜찮았어.”<br>“아까 그 사진 다시 봐줘.” | ‘그날’이 가리키는 산책과 ‘그 사진’이 가리키는 첨부물을 따로 추적합니다. 짧은 후속 질문은 방금 보던 대상에 연결하고, 다른 대상을 가리키는 단서가 있으면 다시 고릅니다. | 전환 테스트에서 “성수에서 Wonderwall 들었던 날”은 다른 산책을 다시 찾는 단서였습니다. 사진을 보며 “왼쪽은?”이라고 하면 같은 사진을 썼고, 날씨 이야기로 넘어간 뒤에는 “아까 그 사진”이라고 해야 돌아갔습니다. | [대화 전환 테스트](reports/conversation-context.md) · [산책 전환](../Android/app/src/main/java/com/example/chatagent/feature/chat/context/ContextSwitchDetector.kt) · [사진 전환](../Android/app/src/main/java/com/example/chatagent/feature/chat/context/PhotoContextRouter.kt) |
| “3일 전 산책과 비슷한 경로를 추천해 줘.” | 어느 산책과 비슷해야 하는지부터 알아야 합니다. 먼저 검색 도구로 기준 산책을 찾고, 그 기록 ID를 추천 도구에 넘기는 방식을 실험했습니다. | 호출 순서를 지정한 테스트에서 추천 도구가 검색한 ID를 받았고 대화에는 최종 답변 한 건만 저장됐습니다. | [도구 호출 실험](reports/tool-calling.md) · [실행 루프](../Android/app/src/main/java/com/example/chatagent/feature/chat/agent/ToolAgentLoop.kt) · [세션 테스트](../Android/app/src/test/java/com/example/chatagent/feature/chat/AgentLoopSessionTest.kt) |

## 질문이 답변이 되기까지

1. **무엇에 관한 질문인지 확인합니다.** 사진을 보며 “왼쪽은?”이라고 물으면 같은 사진을 다시 보고, 산책 기록을 보며 “그때는?”이라고 물으면 선택한 산책을 이어서 봅니다. [메시지 처리](../Android/app/src/main/java/com/example/chatagent/feature/chat/application/ChatTurnCoordinator.kt)
2. **질문에 맞는 산책을 찾습니다.** “지난주 비 오던 날 어디 걸었지?”에서 시간·날씨 단서로 후보를 좁히고, 걸었던 장소를 확인할 수 있는 기록을 고릅니다. [검색 조건 해석](../Android/app/src/main/java/com/example/chatagent/feature/chat/retrieval/query/QueryInterpretationCoordinator.kt) · [기록 조회](../Android/app/src/main/java/com/example/chatagent/feature/chat/application/ChatRetrievalCoordinator.kt)
3. **답변에 필요한 기억을 고릅니다.** 이전 대화에서 추출한 사실을 주제별로 묶고, 취향이 바뀌었거나 두 기억이 충돌하는지 확인합니다. 현재 질문에 맞는 기억을 골라 캐릭터의 답변 프롬프트에 담습니다. [기억 후보 구성](../Android/app/src/main/java/com/example/chatagent/feature/memory/profile/GraphProfileProjector.kt) · [기억 검색](../Android/app/src/main/java/com/example/chatagent/feature/memory/retrieval/GraphMemoryRetriever.kt)

