# 대화에서 드러난 사용자의 선호를 어떻게 저장할까?

“소시지 좋아해서 사먹음”에서 다음 추천에 쓸 만한 정보는 **“소시지를 좋아한다”**는 말입니다. 추출 프롬프트는 이 취향을 `preference`로, **“소시지를 사서 먹었다”**는 그날의 행동을 `none`으로 나누도록 했습니다. “요즘 몸이 안 좋아서 산책이 힘들다”처럼 한동안 이어지는 상태에는 `current`를 씁니다. 각 기억에 원문을 남겨 사용자가 직접 좋아한다고 했는지도 확인할 수 있습니다. [추출 기준과 예시](../../Android/app/src/main/java/com/example/chatagent/feature/memory/prompt/templates/memory/memory_extraction.md)

| 단계 | 앱에서 하는 일 | 확인할 자료 |
| --- | --- | --- |
| 기억 추출 | 모델이 사실을 짧게 정리하고(`expression`) 근거가 된 원문(`reason`), 주제(`topic`), 유형(`profile_type`)을 함께 내놓습니다. 사실·원문·주제 중 하나라도 비어 있으면 파서가 건너뜁니다. 모델이 `none`으로 분류했어도 “내가 좋아하는”처럼 선호가 분명한 표현을 찾아내는지 테스트했습니다. | [응답 파서](../../Android/app/src/main/java/com/example/chatagent/feature/memory/extraction/AtomicClaimExtraction.kt) · [선호 보존·복구 테스트](../../Android/app/src/test/java/com/example/chatagent/feature/chat/QwenAtomicClaimExtractorTest.kt) |
| 출처 저장 | 사실 하나를 Room의 `atomic_claims` 한 행에 저장합니다. `sourceMessageId`를 따라가면 사용자가 실제로 한 말을 볼 수 있고, 관련 산책이나 음악이 있으면 그 ID도 남습니다. 기억의 유형과 긍정·부정 평가는 따로 저장합니다. | [저장 스키마](../../Android/app/src/main/java/com/example/chatagent/feature/memory/data/db/AtomicClaimEntity.java) · [저장 트랜잭션](../../Android/app/src/main/java/com/example/chatagent/feature/memory/data/AiMemoryRepository.kt) |
| 다음 답변에 활용 | 기억을 주제별로 묶고 어떤 사실이 다른 사실과 충돌하거나 이를 대체하는지 반영합니다. 그중 지금 질문과 관련된 기억을 골라 답변 프롬프트에 담습니다. | [주제 분류](../../Android/app/src/main/java/com/example/chatagent/feature/memory/classification/MemoryTopicClassifier.kt) · [후보 구성](../../Android/app/src/main/java/com/example/chatagent/feature/memory/profile/GraphProfileProjector.kt) · [답변에 쓸 기억 선택](../../Android/app/src/main/java/com/example/chatagent/feature/memory/retrieval/GraphMemoryRetriever.kt) |

## 우비를 좋아한다고 했는데 왜 우산을 골랐을까?

실기기 실험(S3)에서는 선호를 제대로 읽고도 답이 틀렸습니다. 사용자가 “이제는 혼자 가랑비에 천천히 걸을 때 작은 우산보다 얇은 우비를 더 좋아해”라고 하자 모델은 우비를 `preference`로 분류했습니다. 하지만 이 기억에 주제를 붙이지 못해 예전 우산 선호와 연결하지 못했습니다. 결국 기본 검색은 두 기억을 모두 가져왔고 캐릭터는 우산을 골랐습니다. 이 합성 대화에서는 발화 추출부터 답변까지 확인했고 DB 쓰기는 평가에서 제외했습니다. 두 기억의 관계를 올바로 알려 줬을 때의 결과는 취향 변화 실험에서 따로 다룹니다. [S3 발화와 추출·분류 결과](../../Android/artifacts/memory-retrieval-eval/walk-profile/updates/graph.json) · [검색 후보와 답변 원문](../../Android/artifacts/memory-retrieval-eval/walk-profile/updates/raw.json) · [시나리오별 집계](../../Android/artifacts/memory-retrieval-eval/walk-profile/updates/summary.json) · [관계 표시 전후 비교](preference-updates.md)

[전체 실험 결과로 돌아가기](../README.md#실험에서-구현까지)
