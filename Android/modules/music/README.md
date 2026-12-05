# Music 모듈

`:music`는 음악 캡처, 모델 분석, 메타데이터 조회와 저장 계약을 제공하는 Android library다.
Beat This·YAMNet 모델과 서비스 선언도 이 모듈이 소유한다.

호스트 앱은 `implementation(project(":music"))`로 연결하고, 캡처 권한 UI와 History 화면,
Room 기반 저장 구현을 제공한다. 현재 `:app`의 `MusicLibraryRepository` 및
`YamnetAnalysisHistoryRepository`가 이 계약을 구현하며 `app.db`를 사용한다.
따라서 모듈을 다른 앱에 옮길 때에는 해당 앱의 저장 구현과 권한 UI를 연결해야 한다.

History 삭제·재수집 시 재생 연결만 제거하고 곡 마스터와 분석 결과를 남기는 보존 정책은
호스트 저장 구현에서 적용한다. 삭제를 싫어하는 곡이라는 신호로 자동 해석하지 않는다.
