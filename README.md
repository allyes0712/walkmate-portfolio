# WalkMate | 지난 산책을 기억하는 온디바이스 캐릭터 챗봇

“오늘 산책할 때 입을 옷을 추천해 줘.” 
사용자는 전에 6도에 얇은 맨투맨을 입고 걸었더니 추웠고, 5도에 패딩을 입었을 때는 편했다고 말한 적이 있습니다. 
오늘 기온은 6.6도! WalkMate는 그때의 경험을 바탕으로 패딩을 권합니다.

WalkMate는 산책 기록과 지난 대화를 기기 안에서 찾아 답하는 Kotlin 기반 Android 챗봇입니다. SLM을 활용하여, 사용자의 기록을 온디바이스로 관리하고 그에 대해 이야기할 수 있습니다.

| 산책을 다녀와서 나눈 대화 | 다음 산책을 준비할 때 받은 추천 | 이전 기록을 찾아 대화 |
| --- | --- | --- |
| ![5도에 패딩을 입고 걸었을 때 편했다고 알려주는 앱 대화](assets/screens/01-conversation.png) | ![6.6도 날씨에 과거 두 옷차림을 비교해 패딩을 권하는 앱 답변](assets/screens/05-temperature-matched-outfit.png) | <img width="1054" height="777" alt="image" src="https://github.com/user-attachments/assets/22d12e73-5cc1-4ed1-a9e3-38768e7b9300" />|


## WalkMate는 어떻게 기록을 찾아 대화할까?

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


## 앱 실행하기

Android Studio에서 `Android/` 폴더를 열고 Gradle 동기화가 끝나면 `app`을 선택해 **Run**을 누르세요. API 키 없이도 첫 화면을 열 수 있습니다. 대화 모델(GGUF)을 불러오는 방법과 지도·날씨 키, 에뮬레이터 설정은 실행 안내에 담았습니다. [Android 실행 안내](Android/README.md#android-studio에서-실행)

## 코드를 따라가기

| 폴더 | 살펴볼 내용 |
| --- | --- |
| [Android](Android/README.md) | 전체 앱과 라이브러리 4개(AI 추론·색상 탐색·음악·3D 렌더링), 단위 테스트와 기기 테스트, 산책 공유 서버 |
| [AI](AI/README.md) | 모델을 고른 이유, 실기기에서 측정한 검색 결과, 캐릭터가 잘못 답한 사례와 실제 답변 |
| [Prompt Lab](AI/prompt_lab/) | 한국어 시간 표현을 평가하는 Python 도구와 실험에 쓴 프롬프트·스키마·평가셋 |
