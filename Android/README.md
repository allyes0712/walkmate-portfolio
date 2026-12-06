# WalkMate Android 앱

## Android Studio에서 실행

1. Android Studio에서 **File → Open**을 누르고 `settings.gradle.kts`가 있는 `Android/` 폴더를 여세요. SDK Manager에서 Android SDK Platform 37과 Build Tools 37.0.0을 설치한 뒤, Gradle JDK를 21로 설정하고 프로젝트의 Gradle Wrapper로 동기화하세요.
2. **app**을 선택하고 **Run**을 누르세요. Android 7.0(API 24) 이상의 ARM64 기기나 x86_64 에뮬레이터에서 실행할 수 있습니다. 에뮬레이터에서는 Filament가 3D 홈을 그릴 수 있도록 AVD의 그래픽을 **Hardware**로 설정하세요. 처음 앱을 열면 **나중에 다운로드**를 눌러 모델 없이도 화면을 둘러볼 수 있습니다.
3. **AI와 대화하려면** 첫 실행 화면에서 지원 모델을 다운로드하거나 모델 관리에서 호환되는 GGUF 파일을 여세요. 기억을 검색하려면 임베딩 모델이 필요하고, 사진에 대해 물으려면 비전 모델과 그에 맞는 mmproj GGUF를 함께 지정해야 합니다. 시간 표현을 해석하는 LinearSVC와 기기에서 모델을 실행하는 런타임은 프로젝트에 들어 있습니다. [AI 모듈](modules/ai-engine/README.md) · [사진 대화 구현](app/src/main/java/com/example/chatagent/feature/chat/application/PhotoChat.kt)
4. **날씨와 지도**를 쓰려면 `local.properties`에 사용할 서비스의 키를 입력하세요. 기상청은 `kma.authKey`, 카카오 지도는 `kakao.nativeAppKey`, Google Maps는 `maps.apiKey`를 사용합니다. 실시간 카카오 지도에는 ARM64 기기와 등록된 앱 키가 필요합니다. 친구와 산책을 공유하려면 서버를 실행하고 앱에 서버 주소를 설정하세요. [서버 안내](server/README.md) · [Gradle 설정](app/build.gradle.kts)

`Android/` 폴더에서 아래 명령으로 앱을 빌드하고 단위 테스트를 실행할 수 있습니다. Windows PowerShell에서는 `./gradlew` 대신 `.\gradlew.bat`를 사용하세요.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :ai-engine:testDebugUnitTest :colorfind:testDebugUnitTest :music:testDebugUnitTest
```

API 36 x86_64 에뮬레이터에서 하드웨어 그래픽 가속을 켜고 디버그 APK를 설치해 봤습니다. 서비스 키를 입력하거나 모델을 다운로드하지 않아도 3D 홈과 기록·채팅 화면까지 열렸습니다. 캐릭터의 답변을 생성하려면 대화 모델을 불러와야 합니다.

앱 코드와 라이브러리는 `app/`과 `modules/`에, 측정·변환 도구와 기기에서 얻은 실험 결과는 `tools/`와 `artifacts/`에 모았습니다. 공개 시각화에는 합성 데이터를 사용했습니다. 개인 위치·청취 기록과 메모, 서비스 키, 대화 모델은 로컬에서 관리합니다. [app](app/) · [modules](modules/) · [tools](tools/) · [artifacts](artifacts/)

## 기록을 찾고 답변하기

1. **지금 어떤 대화인지 확인합니다.** 새 메시지가 오면 현재 보고 있는 사진이 있는지, 어느 검색 모드를 쓰는지, 직전에 무슨 이야기를 했는지 확인합니다. 사진에 대한 질문이면 시각 모델로 답한 뒤 그 답변을 저장합니다. [메시지 처리 코드](app/src/main/java/com/example/chatagent/feature/chat/application/ChatTurnCoordinator.kt)
2. **질문에 맞는 기록을 찾습니다.** 시간과 장소로 범위를 좁힌 뒤, 사용자가 기록 하나를 보려는지, 횟수를 묻는지, 여러 기록을 요약해 달라는지에 맞춰 결과를 고릅니다. 이때 대화에서 이미 선택한 기록도 함께 고려합니다. [검색 조정](app/src/main/java/com/example/chatagent/feature/chat/application/ChatRetrievalCoordinator.kt) · [요청 실행기](app/src/main/java/com/example/chatagent/feature/chat/retrieval/HistoryRequestExecutor.kt)
3. **옷차림 추천에는 그날의 체감도 참고합니다.** 사용자가 말한 기온이나 산책 기록에 남은 기온을 그날 옷을 입고 느낀 점과 연결합니다. 사용자가 직접 기온을 언급했다면 그날과 오늘의 기온 차이가 5도 이내인지 확인합니다. [기온과 착용 경험 비교](app/src/main/java/com/example/chatagent/feature/chat/recommendation/WeatherPerception.kt) · [회귀 사례](app/src/test/java/com/example/chatagent/feature/chat/WeatherPerceptionSelectorTest.kt)

## 기억을 저장하고 검색하기

한 메시지에 취향과 그날 있었던 일이 섞여 있으면 각각의 기억으로 저장합니다. 어떤 말에서 나온 기억인지, 어느 산책에 관한 이야기인지도 남깁니다. 답할 때는 주제와 기억 사이의 관계를 고려해 지금 질문에 필요한 사실을 고릅니다. 검색 로그를 보면 어떤 기억을 골랐고, 길이 제한으로 무엇이 빠졌고, 마지막에 모델이 어떤 근거를 받았는지 확인할 수 있습니다. [추출 처리](app/src/main/java/com/example/chatagent/feature/memory/extraction/AtomicClaimExtractionProcessor.kt) · [저장 구조](app/src/main/java/com/example/chatagent/feature/memory/data/db/AtomicClaimEntity.java) · [후보 구성](app/src/main/java/com/example/chatagent/feature/memory/profile/GraphProfileProjector.kt) · [답변에 쓸 기억 선택](app/src/main/java/com/example/chatagent/feature/memory/retrieval/GraphMemoryRetriever.kt)

## “그때”와 “아까 그 사진”은 무엇을 가리킬까?

| 대화 상황 | 앱의 동작 | 관련 코드 |
| --- | --- | --- |
| 산책 기록을 보고 “그때는?”이라고 물을 때 | 다른 산책을 가리키는 단서가 없으면 방금 보던 기록으로 답합니다. | [전환 판단](app/src/main/java/com/example/chatagent/feature/chat/context/ContextSwitchDetector.kt) |
| “다른 기록”을 요청할 때 | 방금 보던 기록의 선택을 풀고 전체 기록으로 돌아갑니다. | [컨텍스트 갱신](app/src/main/java/com/example/chatagent/feature/chat/context/LightweightContextUpdater.kt) · [전환 테스트](app/src/test/java/com/example/chatagent/feature/chat/ContextSwitchDetectorTest.kt) |
| 새 날짜나 장소를 말했는데 맞는 기록이 없을 때 | 검색 결과를 빈 상태로 둡니다. 직전에 본 산책을 새 질문의 답으로 가져오는 일을 막기 위해서입니다. | [빈 검색 결과 처리](app/src/main/java/com/example/chatagent/feature/chat/context/LightweightContextUpdater.kt) |
| 사진을 보며 “왼쪽은?”이라고 묻거나 다른 이야기 뒤에 “아까 그 사진”을 언급할 때 | 첫 질문에는 같은 사진을 보고 답하고, 두 번째에는 최근에 첨부한 사진으로 돌아갑니다. 사용자가 직접 사진을 고르면 그 선택을 따릅니다. | [사진 참조](app/src/main/java/com/example/chatagent/feature/chat/context/PhotoContextRouter.kt) · [상태별 테스트](app/src/test/java/com/example/chatagent/feature/chat/PhotoContextRouterTest.kt) |

지금은 첨부한 사진을 보며 대화를 이어갈 수 있습니다. “이 사진을 찍을 때 무슨 곡을 듣고 있었지?”처럼 촬영 시각으로 산책 기록과 재생 곡을 찾아야 하는 질문은 앞으로 연결할 부분입니다. [사진 답변 생성](app/src/main/java/com/example/chatagent/feature/chat/application/PhotoChat.kt) · [사진 경로와 기록 경로의 분기](app/src/main/java/com/example/chatagent/feature/chat/application/ChatTurnCoordinator.kt)
