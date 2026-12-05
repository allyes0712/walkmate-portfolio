# 음악 기능 구조

아래 `capture/`, `analysis/`, `metadata/`, `service/` 경로는 `:music` 모듈 기준이다.
앱에 남은 `data/db/`와 구체 Repository는 `app.db`와 History 연동을 담당한다.
History와 음악 연결의 원자적 조립은 `feature/history/data/HistoryMediaSynchronizer`가 담당한다.

- `capture/`: 현재 MediaSession 조회, 곡 식별, playback PCM 수집 및 구간 버퍼. `PlaybackCaptureActivityCoordinator`는 Activity에 묶인 권한 UI만 소유한다.
- `capture/service/`: MediaProjection과 AudioRecord를 소유하는 foreground service. Activity 회전·백그라운드 전환과 무관하게 실행되며 명시적 중단·projection 종료 시 정리된다.
- `analysis/`: BPM·SoundClass·분위기 분석, 구간 계획, 점수 집계.
  네이티브 모델은 각각 `SerializedModelRuntime`의 단일 worker에서 실행되며, 취소된 결과는 폐기하고 진행 중 호출이 끝난 뒤 같은 worker에서 자원을 닫는다.
  `MediaAnalysisViewModel`은 Activity 범위로 서비스의 process-local 상태에 재연결되어 분석 Coordinator 상태를 결합한다.
- `data/`: 저장 계약은 `:music`, `app.db`에 연결하는 구체 Repository는 앱.
- `data/db/`: 앱의 Room DAO·Entity와 DB 호환 진입점.
- `metadata/`: iTunes 곡 매칭 및 장르·발매일·미리듣기 URL 보충.
- `service/MediaNotificationListener`: 미디어 알림/세션 콜백과 앨범아트 갱신.

Test 화면과 탭은 제거했다. 캡처 승인 시 MainActivity가 분석 ViewModel을 시작하며,
산책 화면과 History는 수집 상태 및 저장 Repository를 직접 사용한다.
Music은 History와 Walking이 함께 사용하는 제품 기능이다. 캡처·분석·메타데이터와
재사용 가능한 저장 계약은 별도 `:music` Gradle 모듈에 있다. History 화면, 앱 DB의
구체 Repository/Room Entity·DAO와 최초 통합 코드는 앱에 남겨 두었다.

## 데이터 보존

운영 데이터는 `platform/database/AppDatabase`가 제공하는 단일 `app.db`에 저장한다.
`data/db`의 기존 이름을 가진 클래스는 이전 호출부를 위한 호환 진입점이며 같은 AppDatabase를 반환한다.
구 `media_analysis.db` 읽기와 최초 통합 이전은 `platform/database/migration`이 담당한다.

History 삭제·음악 재수집·곡 제거는 해당 History의 `media_playbacks` 연결만 지운다.
`music_tracks` 곡 마스터와 저장된 분석 결과는 사용자 선호 분석을 위해 보존한다.
곡 제거 자체를 부정 선호로 자동 해석하지 않으며, 명시적 발화의 선호 정보는 Chat memory가 별도로 추출한다.
