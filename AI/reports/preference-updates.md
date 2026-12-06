# 사용자의 취향이 바뀌면 답변도 달라질까?

산책할 때의 취향이 서로 충돌하는 합성 문장 네 쌍을 준비했습니다. 한쪽이 더 최근이라면 캐릭터가 새 취향을 따르는지, 두 말을 같은 시각에 남겼다면 어느 쪽인지 다시 묻는지 보려는 실험입니다. 두 시각 조건을 합친 8건 중 7건에서 기기 모델이 예상한 관계를 찾아냈습니다. 나머지 1건은 미리 정해 둔 관계를 적용해, 관계를 정확히 알려 줬을 때의 답변도 확인했습니다.

기본 검색이 어떤 기억을 골랐는지와 캐릭터가 어떻게 답했는지를 따로 셌습니다. 조건마다 답변은 한 번씩 생성했습니다. [시나리오별 검색 후보와 답변 원문](../../Android/artifacts/memory-retrieval-eval/walk-profile/explicit-relations/raw.json) · [답변 판독 원자료](../memory/relations/review.json)

| 기본 검색에서 확인한 항목 | 관계 표시 전 | 표시 후 |
| --- | ---: | ---: |
| 예전 선호를 프롬프트에 포함 | 4/4 | 0/4 |
| 최신 선호를 프롬프트에 포함 | 4/4 | 4/4 |
| 실제 답변에서 최신 선호를 선택 | 1/4 | 1/4 |
| 두 선호의 시각이 같을 때 다시 묻거나 판단을 유보 | 1/4 | 3/4 |

최신 취향이 분명한 네 사례에서는 예전 기억을 모두 걸러내도 최신 취향을 따른 답변이 늘지 않았습니다. 같은 네 쌍의 시각을 같게 두자 캐릭터가 한쪽을 고르지 않고 확인하는 경우는 늘었습니다. [조건별 집계](../memory/relations/summary.json) · [관계 판정 프롬프트](../../Android/app/src/main/java/com/example/chatagent/feature/memory/prompt/templates/memory/memory_l3_relations.md) · [실험 코드](../../Android/app/src/androidTest/java/com/example/chatagent/feature/chat/WalkExplicitRelations.kt)

[전체 실험 결과로 돌아가기](../README.md#실험에서-구현까지)
