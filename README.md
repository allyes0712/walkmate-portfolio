# WalkMate | 지난 산책을 기억하는 온디바이스 캐릭터 챗봇

“오늘 산책할 때 입을 옷을 추천해 줘.” 사용자는 전에 6도에 얇은 맨투맨을 입고 걸었더니 추웠고, 5도에 패딩을 입었을 때는 편했다고 말했습니다. 오늘 기온은 6.6도라서 WalkMate는 그때의 경험을 바탕으로 패딩을 권합니다.

WalkMate는 산책 기록과 지난 대화를 기기 안에서 찾아 답하는 Kotlin 기반 Android 챗봇입니다.

| 산책을 다녀와서 나눈 대화 | 다음 산책을 준비할 때 받은 추천 |
| --- | --- |
| ![5도에 패딩을 입고 걸었을 때 편했다고 알려주는 앱 대화](assets/screens/01-conversation.png) | ![6.6도 날씨에 과거 두 옷차림을 비교해 패딩을 권하는 앱 답변](assets/screens/05-temperature-matched-outfit.png) |

## WalkMate는 어떤 기록을 떠올릴까?

```mermaid
flowchart TD
    msg["사용자의 질문과 최근 대화"] --> focus{"지금 무엇을 묻고 있나?"}
    focus -->|산책 기록| search["시간·장소·날씨 단서로 기록 조회"]
    focus -->|기록에 대한 후속 질문| active["현재 선택된 산책 기록 유지"]
    focus -->|사진에 대한 질문| vision["선택한 원본 사진과 같은 사진의 최근 대화"]
    msg --> recall["저장된 사실에서 관련 기억 검색"]
    search --> prompt["질문에 필요한 기록과 기억을 프롬프트에 담기"]
    active --> prompt
    recall --> prompt
    prompt --> answer["캐릭터 답변"]
    vision --> answer
    past["사용자가 전에 한 말"] --> claim["사실을 하나씩 나누고 근거 문장 남기기"]
    claim --> rel["주제별로 묶고 이전 기억과의 관계 확인"]
    rel --> recall
```

### 기록 기반 대화

“지난주 비 오던 날 어디 걸었지?”라고 물으면 지난주 산책 중 비가 온 날의 기록을 찾습니다. 처음에는 규칙으로 해석하기 어려운 시간 표현을 LLM에 맡겼습니다. 이후 수량을 따로 읽어 내고 기기에서 LinearSVC로 시간 조건을 분류하면서, 이 단계에 필요했던 LLM 호출을 없앴습니다. [모델 선택과 앱 검증](AI/README.md#시간-해석을-llm에서-linearsvc로-전환) · [기록 조회 코드](Android/app/src/main/java/com/example/chatagent/feature/chat/application/ChatRetrievalCoordinator.kt) · [시간 표현 평가셋](AI/prompt_lab/projects/temporal_resolver/data/eval.csv)

### 기억 설계

작은 우산을 좋아한다던 사용자가 어느 날 “이제 가랑비에는 우산보다 우비가 좋아”라고 말합니다. 앱은 새로 알게 된 취향을 원래 문장과 함께 저장합니다. 다음에 비슷한 질문을 받으면 두 말을 남긴 시점과 새 취향이 예전 취향을 대체하는지 살펴 답변에 쓸 기억을 고릅니다. [사실 추출 프롬프트](Android/app/src/main/java/com/example/chatagent/feature/memory/prompt/templates/memory/memory_extraction.md) · [기억 후보 구성](Android/app/src/main/java/com/example/chatagent/feature/memory/profile/GraphProfileProjector.kt) · [최종 컨텍스트 구성](Android/app/src/main/java/com/example/chatagent/feature/memory/retrieval/GraphMemoryRetriever.kt)

### 컨텍스트 관리

방금 산책 기록을 보다가 “그때 무슨 노래 들었지?”라고 물으면 ‘그때’는 방금 본 산책을 뜻합니다. 사용자가 “다른 기록”을 요청하면 앱은 전체 산책 기록을 다시 살펴봅니다. 장소나 노래가 다른 산책을 뚜렷하게 가리킬 때도 검색을 다시 할 수 있습니다. 사진을 볼 때도 “왼쪽은?”이라고 하면 같은 사진을 쓰고, 다른 이야기를 하다가 “아까 그 사진”이라고 하면 최근에 첨부한 사진으로 돌아갑니다. [기록 전환 규칙](Android/app/src/main/java/com/example/chatagent/feature/chat/context/ContextSwitchDetector.kt) · [사진 전환 규칙](Android/app/src/main/java/com/example/chatagent/feature/chat/context/PhotoContextRouter.kt)

## 기억을 잘 찾으면 답변도 좋아질까?

취향이 바뀌는 상황을 네 가지 만들고, 새 선호가 예전 선호를 대체한다는 정보를 표시하기 전과 후를 비교했습니다. 기본 검색이 어느 기억을 모델에 전달했는지, 모델이 실제로 어느 쪽을 골랐는지 따로 셌습니다.

| 취향이 바뀐 상황 4건 | 대체 관계를 표시하기 전 | 표시한 후 |
| --- | ---: | ---: |
| 예전 선호를 프롬프트에 포함 | 4/4 | 0/4 |
| 최신 선호를 프롬프트에 포함 | 4/4 | 4/4 |
| 실제 답변에서 최신 선호를 선택 | 1/4 | 1/4 |

예전 선호를 프롬프트에서 모두 걸러냈는데도 최신 선호대로 답한 건 여전히 네 번 중 한 번이었습니다. 이 차이를 확인하려고 저장된 기억, 프롬프트에 담긴 기억, 캐릭터가 실제로 한 답변을 따로 기록했습니다. 모델이 두 기억의 관계를 예상과 다르게 판단한 한 조건에는 실험 전에 정해 둔 관계를 적용했습니다. [실험 설계·평가 결과](AI/README.md#선호가-바뀌었을-때) · [조건별 집계](AI/memory/relations/summary.json)

## 앱 실행하기

Android Studio에서 `Android/` 폴더를 열고 Gradle 동기화가 끝나면 `app`을 선택해 **Run**을 누르세요. API 키 없이도 첫 화면을 열 수 있습니다. 대화 모델(GGUF)을 불러오는 방법과 지도·날씨 키, 에뮬레이터 설정은 실행 안내에 담았습니다. [Android 실행 안내](Android/README.md#android-studio에서-실행)

## 코드를 따라가기

| 폴더 | 살펴볼 내용 |
| --- | --- |
| [Android](Android/README.md) | 전체 앱과 라이브러리 4개(AI 추론·색상 탐색·음악·3D 렌더링), 단위 테스트와 기기 테스트, 산책 공유 서버 |
| [AI](AI/README.md) | 모델을 고른 이유, 실기기에서 측정한 검색 결과, 캐릭터가 잘못 답한 사례와 실제 답변 |
| [Prompt Lab](AI/prompt_lab/) | 한국어 시간 표현을 평가하는 Python 도구와 실험에 쓴 프롬프트·스키마·평가셋 |
