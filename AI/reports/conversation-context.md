# 후속 질문은 어느 산책과 사진을 가리킬까?

“그때”와 “왼쪽은?”에는 날짜도 파일 이름도 없습니다. 앱은 직전에 보던 산책과 사진을 이용하되, 사용자가 다른 대상을 가리키면 그 선택을 풀어야 합니다. 이 동작은 산책 기록 두 건과 사진이 첨부된 대화를 입력으로 만든 단위 테스트로 확인했습니다.

| 직전 상황 | 사용자가 한 말 | 테스트에서 확인한 동작 |
| --- | --- | --- |
| 봉천동 산책을 선택함 | “그날은 생각보다 괜찮았어” | 방금 보던 봉천동 산책을 유지합니다. |
| 봉천동을 보고 있는데 검색 결과는 성수동의 다른 산책을 가리킴 | “성수에서 Wonderwall 들었던 날” | 장소와 곡이 일치하는 다른 기록을 검토하도록 전환합니다. |
| 특정 산책을 선택함 | “그 얘기 말고 전체 기록을 보자” | 현재 선택을 해제합니다. |
| 고양이 사진을 보던 중 | “왼쪽은?” | 같은 사진을 사용합니다. 새 사진을 직접 첨부하면 새 사진이 우선합니다. |
| 사진을 보다가 날씨 이야기로 넘어감 | “왼쪽은?” / “아까 그 사진 다시 봐줘” | 첫 질문에서는 사진을 선택하지 않습니다. 두 번째 질문에서는 최근 첨부 사진을 다시 선택합니다. |

산책 전환 테스트는 현재 선택한 기록을 유지할지, 다시 검토할지, 해제할지를 확인합니다. 사진 테스트는 답변에 사용할 사진의 URI를 확인합니다. 사진을 받은 모델이 실제로 어떤 답을 만드는지와 얼마나 걸리는지는 별도의 기기 실험에서 살펴봤습니다. [산책 전환 규칙](../../Android/app/src/main/java/com/example/chatagent/feature/chat/context/ContextSwitchDetector.kt) · [산책 테스트](../../Android/app/src/test/java/com/example/chatagent/feature/chat/ContextSwitchDetectorTest.kt) · [사진 전환 규칙](../../Android/app/src/main/java/com/example/chatagent/feature/chat/context/PhotoContextRouter.kt) · [사진 테스트](../../Android/app/src/test/java/com/example/chatagent/feature/chat/PhotoContextRouterTest.kt) · [사진 비교 실험](photo-follow-ups.md)

[전체 실험 결과로 돌아가기](../README.md#실험에서-구현까지)
