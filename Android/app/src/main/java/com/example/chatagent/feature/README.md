# 기능 코드 안내

먼저 사용자가 사용하는 기능을 고르고, 그 안에서 수정할 책임을 찾는다.
파일 경로와 Kotlin/Java 패키지는 일치시킨다.

| 기능 | 책임 | 화면 진입점 |
| --- | --- | --- |
| `chat` | 정원 배경 위의 대화, 기록 검색, 기억 조회·처리 요청 | `presentation/ChatScreen.kt` |
| `memory` | 대화 요약·기억 추출, 재분류·정리, 관리 상태 | `presentation/MemoryManagementScreen.kt` |
| `home` | 정원 홈·편집, 날짜·날씨, 창고·상점과 기능 진입 | `presentation/HomeScreen.kt` |
| `game` | 머지·화단 게임, 정원 데이터·게임 규칙·저장 | `presentation/MergeGardenScreen.kt` |
| `history` | 기록 조회·편집·저장, 지도, 백업·복원 | `presentation/HistoryScreen.kt` |
| `walking` | 진행 중인 산책 화면, 산책 세션, 위치 추적, 지도, 전역 오버레이 | `presentation/ActiveWalkScreen.kt` |
| `settings` | 설정과 데이터 관리 UI | `presentation/SettingsScreen.kt` |

## 폴더를 나누는 기준

- `presentation`: Compose 화면, UI 상태, ViewModel. 화면 진입점은 바로 찾을 수 있도록 상위에 둔다.
- `application`: 사용자 작업의 순서와 동시 실행을 조율한다.
- `domain`: 기능의 모델과 판단 규칙을 둔다. 새 순수 규칙에는 Android나 SDK 의존성을 추가하지 않는다.
- `data`: 저장·조회 구현과 데이터 변환을 둔다.
- `service`, `scene`, `overlay`: Android 서비스, 기능 전용 3D 장면, 오버레이 제어처럼 별도의 수명주기를 가진 구현이다.

작은 기능에 빈 계층을 만들지 않는다. 한 폴더에 서로 다른 작업의 파일이 쌓이면
`components`나 `utils`를 늘리기보다 함께 수정하는 책임에 이름을 붙인다.

## 큰 기능의 내부 구성

```text
chat/
├── application/                대화 작업 조율, 상태, 취소
├── retrieval/                  기록 검색 실행과 결과 조립
│   ├── query/                  사용자 질문에서 검색 요청 추출
│   ├── temporal/               날짜·시간 해석과 범위 계산
│   ├── condition/              위치·날씨·메모 조건 정규화와 일치 판단
│   └── embedding/              임베딩 모델, 색인, 유사도 검색
├── context/                    현재 대화 문맥·대상 갱신과 전환
├── data/                       대화·메시지·기록 선택 저장, memory 조회 연결
└── prompt/                     대화 프롬프트 구성과 templates

memory/
├── application/                앱 수명의 처리 큐·요약·관리 작업 조율
├── extraction/                 발화에서 기억 추출과 배치 실행
├── classification/             프로필·주제 분류와 재분류
├── profile/                    프로필 생성·정리
├── summary/                    대화 요약 결과 형식
├── retrieval/                  관련 기억 조회
├── domain/                     기억 모델과 스냅샷
├── data/                       기억 저장 계약·구현, 기억 Room Entity
├── prompt/templates/           추출·요약 프롬프트 원본
└── presentation/               메모리 관리 화면·그래프·ViewModel

capability/ai/                  공통 모델 저장·실행 게이트·프롬프트 포맷·성능 측정
platform/database/conversation/ 대화와 기억을 함께 다루는 Room DAO·DB 호환 진입점

history/data/
├── HistoryRepository.kt        기록 작업의 진입점
├── storage/                    저장 계약, Room·JSON·Preferences 구현
├── backup/                     아카이브 입출력과 복원 트랜잭션
├── maintenance/                초기 데이터·기존 기록 보정·날씨 보강
├── alias/                      장소 별칭 색인
└── db/                         검색·별칭 Room DAO와 Entity

walking/presentation/
├── ActiveWalkScreen.kt         진행 중인 산책의 지도·정보·조작·사진 UI 조립
├── WalkingScreen.kt            지도·경로와 기록 선택 UI
├── map/                        지도 SDK 연결, 캐릭터·바닥 레이어
├── overlay/                    전역 산책 버튼·패널·다이얼로그와 UI 작업
└── components/                 산책 화면의 헤더·조작부·기록 선택 UI

home/presentation/
├── HomeScreen.kt               정원 홈·편집 UI 조립
└── GardenHomeBinding.kt        유지 중인 공통 정원 뷰와 홈 조작 연결
```

## 메모리 처리와 대화 수명주기

`feature/memory/application/MemoryRuntime`은 AppContainer가 앱 수명으로 한 번 생성한다.
채팅은 요약·추출을 요청하고 기억을 조회한다. 요약과 추출은 기존 durable queue에서
작업 종류별 완료 상태를 유지하며 같은 처리 흐름으로 실행한다. 재분류·그래프 정리·프로필
갱신도 MemoryRuntime이 소유한다. 관리 화면의 ViewModel 제거와 ChatSession.close는
접수된 작업을 취소하지 않는다. 로컬 엔진과 AiTaskGate는 채팅과 공유한다.

요약 요청 키는 대화·기록·마지막 사용자 메시지를 고정한다. 실행 시 다음 사용자 턴 이전까지
읽으며, 원문이 삭제되면 전체 대화로 대체하지 않는다. 요약의 History 메모 반영과 큐 완료는
같은 Room 트랜잭션으로 저장한다. 앱 재시작 때 미완료 processing 항목을 pending으로 복구하고,
기존처럼 Status에서 명시적으로 처리한다.

`MemoryManagementViewModel`은 메모리 관리 UI의 연결을 담당하고 실행 수명을 소유하지 않는다.
`ChatState.memoryInspector`에는 대화·검색 진단만 남긴다. 기존 Inspector UI 형태를 유지하기 위해
presentation에서 두 상태를 합쳐 표시한다. 메모리 관리 화면은 ChatUiState에 의존하지 않고,
앱 조립 코드에서 모델·실행 상태와 대화 진단 표시값을 전달받는다.

`ConversationStore`는 대화 원문과 선택 상태를, `MemoryStore`는 기억과 처리 큐를 담당한다.
채팅의 `ChatMemoryStore`는 두 계약을 조합하는 연결 지점이다. memory는 chat의 실행·문맥·화면
코드를 참조하지 않으며, 원문 증거 조회에 필요한 chat의 저장 Entity만 공유한다.
공통 AI 코드는 특정 feature에 의존하지 않는다.

Room의 통합 DB와 DAO는 교차 기능 트랜잭션을 위해 platform에 유지한다. 테이블·버전과
과거 스키마 JSON 경로는 변경하지 않는다. 프롬프트 원본 폴더는 기능별로 나누되 빌드에서
기존 `prompt/templates` 리소스 경로로 모아 모델에 전달하는 내용과 조회 키를 유지한다.

기록 사진 편집 상태와 처리 작업은 기존 `HistoryMutationViewModel`에 둔다. 화면은 권한과
Activity Result를 연결한다. 새로 복사한 사진은 편집 또는 저장 작업이 소유하며, 미반영 파일은
편집 취소·실패·ViewModel 종료 때 정리한다. 프로세스 종료 후 편집 복원은 지원하지 않는다.

`HistoryRepository.startMaintenance()`는 AppBootstrapper에서 한 번 호출한다. 초기 레거시 보정과
주소·별칭 보강은 이 경로로 시작하고, 정상 저장에 따른 검색 색인 갱신은 저장소에서 보장한다.

## 정원 배경과 채팅 화면

`capability/garden`은 게임 저장소나 화면 ViewModel에 의존하지 않는 공통 렌더링 코드다.
`GardenVisualState`를 받아 정원과 캐릭터를 그리며, `GardenScene`과 `GardenProjection`을 공유한다.
게임의 `GardenVisualStateMapping.kt`가 저장된 정원 배치를 시각 상태로 변환한다.

`GardenTabHost`가 탭 전환 영역 위에서 정원 뷰를 한 번 마운트하고,
`ChatScreen`은 그 위에 `chat/presentation/avatar/AvatarChat`을 표시한다.
카메라는 기본 정면 시점이며 홈의 카메라 변경을 따르지 않는다. 표지판과 정원 조작 UI는 표시하지 않는다.
대화 기능은 `ChatContent`가 담당하며, 캐릭터 머리 좌표를 이용해 말풍선을 배치한다.
답변 준비 상태는 렌더링 상태로 전달한다.

홈에서는 `GardenSceneSurface`의 표지판 피킹과 `GardenDragSurface`의 편집·카메라 조작을 활성화한다.
채팅에서는 조작을 비활성화하고 표지판을 숨긴다. 표지판 모델은 다시 로드하지 않는다.
홈과 채팅은 같은 장면·TextureView·렌더러를 유지하며 화면 UI만 전환한다.
다른 탭에서는 정원을 숨기고 프레임 예약을 중지한다. 돌아오면 기존 렌더러를 재개한다.
캐릭터가 바뀌거나 탭 호스트가 제거될 때만 렌더러를 교체·해제한다.
독립 화면에서 정원만 필요한 경우에는 수동 조작 없는 `GardenView`를 사용할 수 있다.
`AppNavHost`의 CHAT 진입점은 `MergeGardenScreen`을 거치지 않는다.

HOME은 `HomeScreen`, GAME은 `MergeGardenScreen`으로 연결한다. 두 화면은 `gameOnly` 분기 없이
각자의 UI를 조립하며 같은 `MergeGardenViewModel`의 정원 데이터와 저장 로직을 사용한다.
홈의 `GardenHomeBinding`은 유지 중인 뷰와 홈 조작을 연결한다. 게임의 보드 드래그는
3D 장면 없이 동작하고, 홈의 들판 드래그만 공통 장면의 좌표 변환과 피킹을 사용한다.

`walking/overlay`는 오버레이의 동작 제어를, `walking/presentation/overlay`는
Compose UI와 화면 이벤트 연결을 담당한다. 지도·센서·렌더링의 공통 구현은
기존 `platform`과 독립 모듈을 사용한다.

`walking/application/WalkSessionCoordinator`는 산책 종료·저장 순서와 중복 종료 방지를,
`walking/application/WalkPhotoProcessor`는 사진 저장·주소·색상 분석을 담당한다.
`walking/application/TodayColorFindCompletion`은 기록을 기준으로 오늘의 색상 찾기 완료 여부를
판정하고, 목표 색상 선택 전에 저장한 사진의 결과를 보정한다. 홈과 앱 조립 코드에서 사용한다.

산책 중 HOME은 `ActiveWalkScreen`, 산책 종료 후에는 `HomeScreen`을 표시한다.
산책 화면은 채팅·게임 상태나 별도 홈 정원 장면을 소유하지 않는다. 이 동안 `GardenTabHost`의
정원 렌더러는 보관된 채 일시 중지되며, 홈으로 돌아오면 다시 사용한다.

## 수정 시 지킬 것

1. 화면은 상태 표시와 이벤트 연결을 맡고, 저장·검색·세션 조율은 담당 객체로 위임한다.
2. 파일명은 주된 타입이나 작업을 드러낸다. 관계없는 작업을 하나의 `Helper`에 모으지 않는다.
3. 패키지를 이동하면 앱 조립 코드와 `test`, `androidTest`의 참조도 함께 갱신한다.
4. DB Entity·스키마, Worker·Service 클래스명, 프롬프트 리소스 경로는 호환성을 확인한 뒤 변경한다.
5. 폴더 정리와 기능 동작 변경은 구분해 검토한다. 기존 테스트로 동작을 확인한다.

## 화면 연결과 검증

| 선택한 화면 | 표시할 UI | 공통 정원 |
| --- | --- | --- |
| HOME, 산책 전·후 | `HomeScreen` | 홈 카메라·편집·이정표 활성화 |
| HOME, 산책 중 | `ActiveWalkScreen` | 보관하고 렌더링 일시 중지 |
| CHAT | `ChatScreen` → `ChatContent` | 같은 뷰를 정면 카메라로 표시, 조작 없음 |
| GAME | `MergeGardenScreen` | 보관하고 렌더링 일시 중지 |
| 그 외 탭 | 해당 기능 화면 | 보관하고 렌더링 일시 중지 |

기존 WALKING 진입 요청은 HOME으로 정규화한다. 화면 전환은 `AppNavHost`가,
공통 장면의 표시·카메라·입력 연결은 `GardenTabHost`가 담당한다.
정원 데이터와 저장은 `MergeGardenViewModel`에 남아 있으며 홈도 이를 사용한다.
따라서 홈과 게임의 UI는 분리되었지만 별도 Gradle 모듈로 독립한 구조는 아니다.
뷰 재사용은 같은 호스트가 살아 있는 동안 보장한다. 프로세스 종료나 Activity 재생성 후에는
저장된 데이터로 장면을 다시 만든다.

관련 회귀 테스트:

- `GardenTabHostInstrumentedTest`: 홈·채팅·게임·다른 탭 및 산책 표시 전환에서
  같은 TextureView·장면 유지, 채팅 조작 비활성화, 홈 카메라와 이정표 조작 복귀.
  산책 UI는 대체 오버레이로 검증하며 실제 지도·GPS 동작은 포함하지 않는다.
- `GardenViewInstrumentedTest`: 독립 정원 뷰의 수동 조작 차단과 캐릭터 교체.
- `GardenSignpostInstrumentedTest`: 글꼴·배치 변경 후 이정표 터치.
- `GardenTouchNativeInstrumentedTest`: 캐릭터·장식물 터치 반응.
- `WalkCheckpointRecoveryTest`: 진행 중인 산책 복구와 완료 기록의 분리.

빌드·전체 테스트 명령은 [루트 README](../../../../../../../../README.md)의 검증 절을 따른다.
실제 기기에서는 산책 시작 → 사진 촬영 → 채팅 이동 → 산책 복귀 → 종료·기록 저장과,
앱을 백그라운드로 보냈다가 복귀하는 흐름을 추가로 확인한다.
