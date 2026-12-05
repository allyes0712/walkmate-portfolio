# Android | 산책 기록을 대화에 연결하는 코드

이 디렉터리는 WalkMate 앱에서 채팅 한 턴을 처리하는 Kotlin·Java 소스와 관련 테스트를 발췌한 것입니다. 패키지 선언을 보존하고 찾아보기 쉽도록 기능별로 배치했습니다. 전체 Android Studio 프로젝트와 기기 모델은 별도이며, 이 저장소에서 바로 실행할 수 있는 부분은 [Python 실험](../AI/README.md#모델-없이-결과-확인하기)입니다.

## 기록을 찾고 답변하기

1. 사용자 발화를 받으면 활성 사진, 검색 모드, 최근 대화에 따라 처리 경로가 갈라집니다. 사진 턴은 시각 추론을 마치고 결과를 저장합니다. [턴 진입점](chat/application/ChatTurnCoordinator.kt)
2. 기록 조회에서는 시간·장소 단서로 검색 범위를 좁히고 관련 후보를 모읍니다. 요청 실행기는 후보와 현재 선택된 기록을 받아 조회·집계·요약 등 요청 목적에 맞는 결과를 반환합니다. [검색 조정](chat/application/ChatRetrievalCoordinator.kt) · [요청 실행기](chat/retrieval/HistoryRequestExecutor.kt)
3. 옷차림을 묻는 경우에는 기록과 연결된 기온이나 발화에 명시한 기온, 사용자가 실제 입어 보고 남긴 체감을 연결합니다. 명시한 기온이 있는 착용 경험은 현재 기온과 5도 이내인지 확인합니다. [기온과 착용 경험 비교](chat/recommendation/WeatherPerception.kt) · [회귀 사례](tests/chat/WeatherPerceptionSelectorTest.kt)

## 기억을 저장하고 검색하기

한 발화에 섞인 사실을 개별 기억으로 추출합니다. 기억에는 근거가 된 발화와 연결된 기록을 보존합니다. 주제 배정과 사실 간 관계를 사용해 답변 후보를 만들고, 질문에 관련된 후보만 고릅니다. 검색 추적에서는 후보 선택, 길이 제한에 따른 제외, 최종 프롬프트 포함 여부를 확인할 수 있습니다. [추출 처리](memory/extraction/AtomicClaimExtractionProcessor.kt) · [저장 구조](memory/data/db/AtomicClaimEntity.java) · [후보 구성](memory/profile/GraphProfileProjector.kt) · [검색과 주입](memory/retrieval/GraphMemoryRetriever.kt)

## 후속 질문의 대상 결정하기

| 예시 상황 | 동작 | 확인할 코드 |
| --- | --- | --- |
| 선택한 산책을 두고 “그때는?” | 새 기록을 가리키는 단서가 없으면 활성 기록을 유지합니다. | [전환 판단](chat/context/ContextSwitchDetector.kt) |
| “다른 기록”이라고 요청 | 현재 기록을 해제하고 전체 기록을 대상으로 돌아갑니다. | [컨텍스트 갱신](chat/context/LightweightContextUpdater.kt) · [전환 테스트](tests/chat/ContextSwitchDetectorTest.kt) |
| 새 날짜·위치로 제한했지만 일치 기록이 없음 | 이전 활성 기록으로 되돌아가 엉뚱한 날의 정보를 답하는 일을 막습니다. | [빈 검색 결과 처리](chat/context/LightweightContextUpdater.kt) |
| 사진을 보며 “왼쪽은?”, 주제가 바뀐 뒤 “아까 그 사진” | 활성 사진을 유지하거나 최근 첨부를 다시 선택합니다. 사진을 직접 골랐다면 사용자의 선택이 우선합니다. | [사진 참조](chat/context/PhotoContextRouter.kt) · [상태별 테스트](tests/chat/PhotoContextRouterTest.kt) |

현재 사진 대화의 범위는 첨부 사진과 그 사진에 대한 후속 질문입니다. 사진 촬영 시각으로 산책·재생 곡을 찾아 결합하는 경로는 후속 과제입니다. [사진 답변 생성](chat/application/PhotoChat.kt) · [사진 경로와 기록 경로의 분기](chat/application/ChatTurnCoordinator.kt)
