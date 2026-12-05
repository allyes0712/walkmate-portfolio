# Android | 산책 기록을 대화에 연결하는 코드

## Android Studio에서 실행

1. **File → Open**에서 `settings.gradle.kts`가 있는 이 `Android/` 디렉터리를 선택합니다. SDK Manager에서 Android SDK Platform 37과 Build Tools 37.0.0을 설치하고 Gradle JDK는 21을 사용합니다. 프로젝트의 Gradle Wrapper로 동기화합니다.
2. 실행 구성 **app**을 선택하고 Android 7.0(API 24) 이상 ARM64 기기 또는 하드웨어 그래픽 가속을 사용하는 x86_64 Android 에뮬레이터에서 **Run**을 누릅니다. 첫 실행에서는 **나중에 다운로드**로 온보딩을 진행할 수 있습니다. 3D 홈은 Filament를 사용하므로 AVD 그래픽은 **Hardware**로 설정하세요.
3. **로컬 AI 대화**는 온보딩에서 지원 모델을 다운로드하거나 앱의 모델 관리에서 호환되는 대화용 GGUF를 불러옵니다. 임베딩 검색은 임베딩용 모델, 사진 대화는 호환되는 비전 모델과 mmproj GGUF까지 지정합니다. 시간 해석용 LinearSVC와 네이티브 추론 런타임은 저장소에 포함됩니다. [AI 모듈](modules/ai-engine/README.md) · [사진 대화 구현](app/src/main/java/com/example/chatagent/feature/chat/application/PhotoChat.kt)
4. **날씨·지도·친구 공유**를 사용할 때는 자신의 `local.properties`에 필요한 키만 추가합니다. 기상청은 `kma.authKey`, Kakao Maps는 `kakao.nativeAppKey`, Google Maps는 `maps.apiKey`를 읽습니다. 실시간 카카오 지도는 ARM64 기기와 등록한 앱 키가 필요합니다. 산책 공유 서버 실행과 주소 설정은 [서버 안내](server/README.md)를 참고하세요. [Gradle 설정](app/build.gradle.kts)

터미널에서는 이 폴더에서 실행합니다. Windows는 `gradlew.bat`, macOS·Linux는 `./gradlew`를 사용합니다.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :ai-engine:testDebugUnitTest :colorfind:testDebugUnitTest :music:testDebugUnitTest
```

공개본 검증 환경은 API 36 x86_64 에뮬레이터와 하드웨어 그래픽 가속입니다. 별도 서비스 키 없이 디버그 APK를 설치한 뒤 모델 다운로드를 건너뛰고 3D 홈·기록·채팅 화면을 열었습니다. 생성 응답은 호환되는 대화 모델을 준비한 뒤 확인할 수 있습니다.

앱 소스는 [app](app/), 라이브러리는 [modules](modules/), 측정·변환 도구는 [tools](tools/), 기기 실험 결과는 [artifacts](artifacts/)에 있습니다. 공개본의 시각화 예시는 합성 입력을 사용합니다. 실기기 위치·청취 이력·개인 메모 스냅샷, 비공개 키와 설치용 대형 대화 모델은 각자 로컬에서 준비합니다.

## 기록을 찾고 답변하기

1. 사용자 발화를 받으면 활성 사진, 검색 모드, 최근 대화에 따라 처리 경로가 갈라집니다. 사진 턴은 시각 추론을 마치고 결과를 저장합니다. [턴 진입점](app/src/main/java/com/example/chatagent/feature/chat/application/ChatTurnCoordinator.kt)
2. 기록 조회에서는 시간·장소 단서로 검색 범위를 좁히고 관련 후보를 모읍니다. 요청 실행기는 후보와 현재 선택된 기록을 받아 조회·집계·요약 등 요청 목적에 맞는 결과를 반환합니다. [검색 조정](app/src/main/java/com/example/chatagent/feature/chat/application/ChatRetrievalCoordinator.kt) · [요청 실행기](app/src/main/java/com/example/chatagent/feature/chat/retrieval/HistoryRequestExecutor.kt)
3. 옷차림을 묻는 경우에는 기록과 연결된 기온이나 발화에 명시한 기온, 사용자가 실제 입어 보고 남긴 체감을 연결합니다. 명시한 기온이 있는 착용 경험은 현재 기온과 5도 이내인지 확인합니다. [기온과 착용 경험 비교](app/src/main/java/com/example/chatagent/feature/chat/recommendation/WeatherPerception.kt) · [회귀 사례](app/src/test/java/com/example/chatagent/feature/chat/WeatherPerceptionSelectorTest.kt)

## 기억을 저장하고 검색하기

한 발화에 섞인 사실을 개별 기억으로 추출합니다. 기억에는 근거가 된 발화와 연결된 기록을 보존합니다. 주제 배정과 사실 간 관계를 사용해 답변 후보를 만들고, 질문에 관련된 후보만 고릅니다. 검색 추적에서는 후보 선택, 길이 제한에 따른 제외, 최종 프롬프트 포함 여부를 확인할 수 있습니다. [추출 처리](app/src/main/java/com/example/chatagent/feature/memory/extraction/AtomicClaimExtractionProcessor.kt) · [저장 구조](app/src/main/java/com/example/chatagent/feature/memory/data/db/AtomicClaimEntity.java) · [후보 구성](app/src/main/java/com/example/chatagent/feature/memory/profile/GraphProfileProjector.kt) · [검색과 주입](app/src/main/java/com/example/chatagent/feature/memory/retrieval/GraphMemoryRetriever.kt)

## 후속 질문의 대상 결정하기

| 예시 상황 | 동작 | 확인할 코드 |
| --- | --- | --- |
| 선택한 산책을 두고 “그때는?” | 새 기록을 가리키는 단서가 없으면 활성 기록을 유지합니다. | [전환 판단](app/src/main/java/com/example/chatagent/feature/chat/context/ContextSwitchDetector.kt) |
| “다른 기록”이라고 요청 | 현재 기록을 해제하고 전체 기록을 대상으로 돌아갑니다. | [컨텍스트 갱신](app/src/main/java/com/example/chatagent/feature/chat/context/LightweightContextUpdater.kt) · [전환 테스트](app/src/test/java/com/example/chatagent/feature/chat/ContextSwitchDetectorTest.kt) |
| 새 날짜·위치로 제한했지만 일치 기록이 없음 | 이전 활성 기록으로 되돌아가 엉뚱한 날의 정보를 답하는 일을 막습니다. | [빈 검색 결과 처리](app/src/main/java/com/example/chatagent/feature/chat/context/LightweightContextUpdater.kt) |
| 사진을 보며 “왼쪽은?”, 주제가 바뀐 뒤 “아까 그 사진” | 활성 사진을 유지하거나 최근 첨부를 다시 선택합니다. 사진을 직접 골랐다면 사용자의 선택이 우선합니다. | [사진 참조](app/src/main/java/com/example/chatagent/feature/chat/context/PhotoContextRouter.kt) · [상태별 테스트](app/src/test/java/com/example/chatagent/feature/chat/PhotoContextRouterTest.kt) |

현재 사진 대화의 범위는 첨부 사진과 그 사진에 대한 후속 질문입니다. 사진 촬영 시각으로 산책·재생 곡을 찾아 결합하는 경로는 후속 과제입니다. [사진 답변 생성](app/src/main/java/com/example/chatagent/feature/chat/application/PhotoChat.kt) · [사진 경로와 기록 경로의 분기](app/src/main/java/com/example/chatagent/feature/chat/application/ChatTurnCoordinator.kt)
