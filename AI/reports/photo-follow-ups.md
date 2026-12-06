# 사진을 다시 볼까, 저장한 설명으로 답할까?

Gemma 4 E2B에 고양이 사진 한 장을 보여주고 눈 색, 이마 무늬, 코 색을 물었습니다. 같은 기기에서 세 질문을 두 차례 반복했습니다. 질문마다 두 방식의 실행 순서를 바꿨고, 공통으로 드는 모델 로딩 시간은 계산에서 뺐습니다.

| 모델에 전달한 입력 | 세 질문에 답하는 데 걸린 시간 (두 차례 평균) |
| --- | ---: |
| 질문할 때마다 원본 사진 제공 | 15.29초 |
| 처음에 상세 설명을 한 번 생성하고 이후에는 그 글을 제공 | 33.02초 (설명 작성 15.72초 포함) |

모델이 처음 쓴 설명에는 이마 무늬가 빠져 있었습니다. 그 설명만 주고 무늬를 물었을 때는 두 번 모두 답하지 못했습니다. 이 시간은 사진 한 장으로 두 방식을 비교한 결과입니다. 앱에서 사진과 글을 함께 보냈을 때 관찰부터 캐릭터 답변까지 걸리는 시간은 아직 따로 측정하지 않았습니다. [기기 벤치마크](../../Android/app/src/androidTest/java/com/example/chatagent/platform/ai/runtime/PhotoContextBenchmark.kt) · [실제 턴의 사진 분기](../../Android/app/src/main/java/com/example/chatagent/feature/chat/application/ChatTurnCoordinator.kt)

## 앱에서는 언제 사진을 다시 볼까?

사진을 보고 “왼쪽은?”이라고 물으면 앱은 같은 사진으로 답합니다. 다른 주제로 넘어가면 사진을 내려놓고, “아까 그 사진 다시 봐줘”처럼 사용자가 가리킬 때 다시 가져옵니다. 원본을 다시 볼 수 있어야 처음 설명에서 빠뜨린 특징도 확인할 수 있습니다. [사진 대화 구현](../../Android/app/src/main/java/com/example/chatagent/feature/chat/application/PhotoChat.kt) · [사진 전환 테스트](../../Android/app/src/test/java/com/example/chatagent/feature/chat/PhotoContextRouterTest.kt)

[전체 실험 결과로 돌아가기](../README.md#실험에서-구현까지)
