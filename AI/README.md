# 산책 기록 검색과 대화 기억 실험

WalkMate가 “지난주 어디 걸었지?”에 답하려면 날짜에 맞는 산책을 찾아야 합니다. “비 오는 날엔 내가 뭘 좋아했지?”에 답하려면 예전 취향과 지금 취향도 구분해야 합니다. 그래서 어떤 기록과 기억을 찾았는지, 캐릭터가 그 근거로 어떻게 답했는지를 따로 살펴봤습니다.

## 실험에서 구현까지

| 실험 주제 | 확인한 결과 | 보고서와 코드 |
| --- | --- | --- |
| 한국어 시간 표현을 검색 조건으로 바꾸기 | 합성 47문항에서 LinearSVC는 47개, RoBERTa-small은 46개를 맞혔습니다. CPU에서 한 건을 처리한 시간의 중앙값은 각각 0.35ms와 8.88ms였습니다. 앱에서는 시간 해석용 LLM 호출을 LinearSVC로 교체했습니다. | [시간 표현 실험](reports/temporal-search.md) · [모델 비교](temporal-model-comparison.json) · [앱 분류기](../Android/app/src/main/java/com/example/chatagent/feature/chat/retrieval/temporal/TemporalSvmClassifier.kt) |
| 대화에서 드러난 사용자의 선호를 어떻게 저장할까? | 취향과 한 번의 행동을 나누고 각각 근거 문장을 남겼습니다. 실기기에서는 “작은 우산보다 얇은 우비가 좋다”는 말을 취향으로 추출했지만 주제를 붙이지 못했습니다. 두 선호가 함께 검색됐고 캐릭터는 우산을 골랐습니다. | [선호 저장 실험](reports/preference-extraction.md) · [추출 프롬프트](../Android/app/src/main/java/com/example/chatagent/feature/memory/prompt/templates/memory/memory_extraction.md) · [저장 코드](../Android/app/src/main/java/com/example/chatagent/feature/memory/data/AiMemoryRepository.kt) |
| 답변에 쓸 기억의 검색 기준 | 평가 질문 32개에서 유사도 기준을 0.4에서 0.6으로 높이자, 정답이 없는 8문항에서 엉뚱한 기억을 가져온 경우가 7건에서 3건으로 줄었습니다. 정답이 있는 질문의 Recall@3도 100%에서 85.4%로 떨어져 앱 기본값은 0.4로 유지했습니다. | [검색 기준 비교](reports/memory-retrieval.md) · [평가 결과](memory/results/heldout-comparison.json) · [앱 검색 정책](../Android/app/src/main/java/com/example/chatagent/feature/memory/profile/RelevantProfileSelector.kt) |
| 취향이 바뀐 뒤의 답변 | 새 취향이 예전 취향을 대체한다고 표시하자, 기본 검색이 예전 선호를 프롬프트에 넣은 경우는 4/4에서 0/4로 줄었습니다. 실제로 최신 선호를 따른 답변은 전후 모두 1/4이었습니다. | [취향 변화 실험](reports/preference-updates.md) · [조건별 결과](memory/relations/summary.json) · [답변 판독](memory/relations/review.json) |
| 후속 질문에서 산책과 사진을 다시 찾는 기준 | 전환 테스트에서 “그날은”이라는 말은 방금 본 산책에 연결됐고, 다른 산책의 장소와 곡을 짚으면 기록을 다시 찾았습니다. 사진도 “왼쪽은?”이라고만 물으면 보던 사진을 쓰고, 주제가 바뀐 뒤에는 “아까 그 사진”이라고 해야 돌아갔습니다. | [대화 전환 테스트](reports/conversation-context.md) · [산책 전환](../Android/app/src/main/java/com/example/chatagent/feature/chat/context/ContextSwitchDetector.kt) · [사진 전환](../Android/app/src/main/java/com/example/chatagent/feature/chat/context/PhotoContextRouter.kt) |
| 사진 원본과 저장한 설명 비교 | 고양이 사진 한 장에 관한 세 질문에 답하는 데 원본을 매번 보면 평균 15.29초, 설명을 먼저 쓰고 글로 답하면 33.02초가 걸렸습니다. 설명에서 빠진 이마 무늬는 글만으로 두 번 모두 답하지 못했습니다. | [사진 비교 실험](reports/photo-follow-ups.md) · [기기 벤치마크](../Android/app/src/androidTest/java/com/example/chatagent/platform/ai/runtime/PhotoContextBenchmark.kt) · [사진 대화](../Android/app/src/main/java/com/example/chatagent/feature/chat/application/PhotoChat.kt) |
| 기록 검색에서 경로 추천까지 도구 연결하기 | 호출 순서를 지정한 테스트에서 검색한 산책 ID가 추천 도구로 전달됐고, 대화에는 최종 답변 한 건만 저장됐습니다. 실제 기기 모델이 도구를 고르는 정확도와 응답 시간은 아직 측정하지 않았습니다. | [도구 호출 실험](reports/tool-calling.md) · [실행 루프](../Android/app/src/main/java/com/example/chatagent/feature/chat/agent/ToolAgentLoop.kt) · [세션 테스트](../Android/app/src/test/java/com/example/chatagent/feature/chat/AgentLoopSessionTest.kt) |

## 질문이 답변이 되기까지

1. **무엇에 관한 질문인지 확인합니다.** 사진을 보며 “왼쪽은?”이라고 물으면 같은 사진을 다시 보고, 산책 기록을 보며 “그때는?”이라고 물으면 선택한 산책을 이어서 봅니다. [메시지 처리](../Android/app/src/main/java/com/example/chatagent/feature/chat/application/ChatTurnCoordinator.kt)
2. **질문에 맞는 산책을 찾습니다.** “지난주 비 오던 날 어디 걸었지?”에서 시간·날씨 단서로 후보를 좁히고, 걸었던 장소를 확인할 수 있는 기록을 고릅니다. [검색 조건 해석](../Android/app/src/main/java/com/example/chatagent/feature/chat/retrieval/query/QueryInterpretationCoordinator.kt) · [기록 조회](../Android/app/src/main/java/com/example/chatagent/feature/chat/application/ChatRetrievalCoordinator.kt)
3. **답변에 필요한 기억을 고릅니다.** 이전 대화에서 추출한 사실을 주제별로 묶고, 취향이 바뀌었거나 두 기억이 충돌하는지 확인합니다. 현재 질문에 맞는 기억을 골라 캐릭터의 답변 프롬프트에 담습니다. [기억 후보 구성](../Android/app/src/main/java/com/example/chatagent/feature/memory/profile/GraphProfileProjector.kt) · [기억 검색](../Android/app/src/main/java/com/example/chatagent/feature/memory/retrieval/GraphMemoryRetriever.kt)

## 모델 없이 기억 검색 결과 확인하기

저장소 루트에서 Python 3.10 이상으로 실행하세요.

```sh
python -X utf8 AI/memory/replay.py
```

저장된 실기기 측정값으로 임계값을 다시 고르고 최종 평가표를 재현합니다. 표 아래에는 “어머니의 허브 말고 내가 키우는 허브는 뭐야?”라는 질문에서 임계값에 따라 어떤 기억이 빠졌는지도 나옵니다. [재현 코드](memory/replay.py) · [결과 해석](reports/memory-retrieval.md)
