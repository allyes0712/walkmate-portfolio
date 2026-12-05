# WalkMate | 지난 산책을 기억하는 온디바이스 캐릭터 챗봇

“오늘 산책할 때 입을 옷을 추천해 줘.” WalkMate는 현재 기온과 사용자가 전에 남긴 경험을 함께 읽습니다. 아래 대화에서는 6도에 얇은 맨투맨을 입고 추웠던 날과 5도에 패딩을 입고 편했던 날을 근거로 옷을 권합니다. Kotlin Android 앱에서 산책 기록을 조회하고, 대화 중 얻은 사실을 기억으로 저장하고, 후속 질문이 어느 기록을 가리키는지 추적합니다.

| 경험을 알려주는 대화 | 나중에 그 경험을 활용한 답변 |
| --- | --- |
| ![5도에 패딩을 입고 걸었을 때 편했다고 알려주는 앱 대화](assets/screens/01-conversation.png) | ![6.6도 날씨에 과거 두 옷차림을 비교해 패딩을 권하는 앱 답변](assets/screens/05-temperature-matched-outfit.png) |

## 한 대화에서 기록과 기억을 쓰는 과정

```mermaid
flowchart TD
    msg["현재 발화와 최근 대화"] --> focus{"어떤 대상을 가리키는가?"}
    focus -->|산책 기록| search["시간·장소·날씨 단서로 기록 조회"]
    focus -->|기록에 대한 후속 질문| active["현재 선택된 산책 기록 유지"]
    focus -->|사진에 대한 질문| vision["선택한 원본 사진과 같은 사진의 최근 대화"]
    msg --> recall["저장된 사실에서 관련 기억 검색"]
    search --> prompt["질문에 필요한 기록 필드와 기억으로 답변 구성"]
    active --> prompt
    recall --> prompt
    prompt --> answer["캐릭터 답변"]
    vision --> answer
    past["이전 대화에서 저장할 발화"] --> claim["근거 문장과 함께 사실 단위로 추출"]
    claim --> rel["주제 연결 및 기존 사실과의 관계 정리"]
    rel --> recall
```

**기록 기반 대화.** “지난주 비 오던 날 어디 걸었지?”에서 ‘지난주’는 이전 달력 주를, ‘비 오던 날’은 날씨 조건을 가리킵니다. 앱은 조건과 관련도에 따라 기록 후보를 좁히고, 요청 종류에 맞춰 답변에 사용할 기록 ID를 고릅니다. 초기에는 어휘 규칙으로 남은 시간 단서를 LLM이 JSON으로 해석했습니다. 모델 비교 후 이 단계를 수량 정규화와 CPU LinearSVC로 교체해 시간 해석용 생성 호출을 제거했습니다. [모델 선택과 앱 검증](AI/README.md#시간-해석을-llm에서-linearsvc로-전환) [기록 조회 코드](Android/app/src/main/java/com/example/chatagent/feature/chat/application/ChatRetrievalCoordinator.kt) · [시간 표현 평가셋](AI/prompt_lab/projects/temporal_resolver/data/eval.csv)

**기억 설계.** “이제 가랑비에는 우산보다 우비가 좋아”라는 발화가 들어오면 같은 조건에 대한 이전 선호가 남아 있을 수 있습니다. 앱은 발화에서 사실을 추출하고, 근거 시각과 사실 간 관계를 반영해 검색 후보를 구성합니다. 어느 기억이 검색됐는지와 그 기억이 답변에 반영됐는지를 따로 확인했습니다. [사실 추출 프롬프트](Android/app/src/main/java/com/example/chatagent/feature/memory/prompt/templates/memory/memory_extraction.md) · [기억 후보 구성](Android/app/src/main/java/com/example/chatagent/feature/memory/profile/GraphProfileProjector.kt) · [최종 컨텍스트 구성](Android/app/src/main/java/com/example/chatagent/feature/memory/retrieval/GraphMemoryRetriever.kt)

**컨텍스트 관리.** 산책 기록을 고른 뒤 “그때 무슨 노래 들었지?”라고 하면 현재 기록이 다음 턴의 참조점이 됩니다. “다른 기록”은 현재 대상을 해제하고, 다른 기록에만 강하게 맞는 장소·음악 단서는 재검색을 허용합니다. 사진 대화에는 별도 규칙이 있습니다. “왼쪽은?”에는 활성 사진을 유지하고, 주제가 바뀐 뒤 “아까 그 사진”이라고 하면 최근 첨부를 다시 선택합니다. [기록 전환 규칙](Android/app/src/main/java/com/example/chatagent/feature/chat/context/ContextSwitchDetector.kt) · [사진 전환 규칙](Android/app/src/main/java/com/example/chatagent/feature/chat/context/PhotoContextRouter.kt)

## 기억을 잘 찾으면 답변도 좋아질까?

합성 산책 선호 네 쌍에서 오래된 선호와 새 선호 사이에 대체 관계를 표시하고, 기본 검색의 최종 프롬프트와 생성 답변을 비교했습니다.

| 더 최근의 선호가 있는 질문 4개 | 관계 표시 전 | 관계 표시 후 |
| --- | ---: | ---: |
| 예전 선호를 프롬프트에 포함 | 4/4 | 0/4 |
| 최신 선호를 프롬프트에 포함 | 4/4 | 4/4 |
| 실제 답변에서 최신 선호를 선택 | 1/4 | 1/4 |

예전 기억을 걸러낸 뒤에도 모델은 사용자가 지금 어느 쪽을 선호하는지 잘못 답했습니다. 그래서 기억 검색 실험에서는 **저장된 사실, 프롬프트에 들어간 근거, 최종 답변**을 따로 기록했습니다. 관계 판정이 예상과 달랐던 한 조건에는 사전에 지정한 관계를 적용했습니다. [실험 설계·평가 결과](AI/README.md#선호가-바뀌었을-때) · [조건별 집계](AI/memory/relations/summary.json)

## 앱 실행하기

Android Studio에서 이 저장소의 **Android/** 폴더를 엽니다. Gradle 동기화가 끝나면 **app**을 선택하고 Run을 누릅니다. 로컬 키 없이 앱을 열 수 있습니다. 온디바이스 대화용 GGUF, 지도·날씨 키, 에뮬레이터 지원 범위는 [Android 실행 안내](Android/README.md#android-studio에서-실행)에 정리했습니다.

## 코드를 따라가기

| 위치 | 시작점 |
| --- | --- |
| [Android](Android/README.md) | Android Studio에서 열 수 있는 전체 앱, AI 추론·음악·렌더링 등 4개 라이브러리, 단위·기기 테스트와 산책 공유 서버 |
| [AI](AI/README.md) | 실험 질문별 가설과 비교 결과, 실기기 검색 점수 재생, 모델 응답과 오류 기록 |
| [Prompt Lab](AI/prompt_lab/) | 시간 표현을 구조화하는 프롬프트·스키마·평가셋과 Python 실험 도구 |

Python 3.10 이상에서 아래 명령으로 공개된 실기기 점수를 다시 집계할 수 있습니다. 개발셋에서 동결한 임계값, 최종 평가표, 질문 하나에서 사용자의 허브와 어머니의 허브를 혼동한 검색 결과를 확인합니다. 모델 다운로드가 필요하지 않습니다.

```sh
python -X utf8 AI/memory/replay.py
```
