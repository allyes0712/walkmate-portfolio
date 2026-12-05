# 프롬프트 편집

긴 독립 프롬프트는 `templates/<사용처>/*.md`로 관리합니다. 설명용 제목이나 코드
펜스를 추가하면 그 내용도 모델 입력에 포함됩니다.

- `conversation/`: 기본 역할, 대화 진행, 검색 결과에 대한 최종 답변 정책
- `retrieval/`: 검색 조건 추출과 날짜·시간 표현 해석
- `memory/`: 대화에서 장기 기억 후보 추출
- `note/`: 선택한 History에 저장할 대화 요약 생성
- `vision/`: 갤러리 이미지 추론 테스트

호출부에서는 확장자를 제외한 상대 경로를 사용합니다. 예를 들어
`PromptRepository.text("conversation/conversation_system")`은
`templates/conversation/conversation_system.md`를 읽습니다.

## History 컨텍스트

- `HistoryPromptContextBuilder.kt`: 공개 진입점, 섹션 순서·조건, 최종 2,400자 제한
- `HistoryContextData.kt`: 관련 기록 선택, 개인정보를 제외한 필드 직렬화·문자열 정리
- `HistoryContextSections.kt`: 요약·활성 기록·후보·기억 등 구조화된 섹션 작성
- `HistoryContextPolicy.kt`: 짧은 조건별 지시문을 여러 줄 문자열로 모은 파일

History 문구는 `HistoryContextPolicy.kt` 한 곳에서 수정합니다.
`ACTIVE_HISTORY`, `UNRESOLVED_CANDIDATES`, `MEMORY`, `RESPONSE_*`에 규칙을 모으고,
`confirmedSelection`, `currentLocation`, `interpretationHint` 함수로 동적 값을 넣습니다.
동시에 적용되는 규칙은 조립 코드의 독립적인 `if`로 유지합니다.
새 지시문을 수정할 때 데이터 정렬·JSON 파싱·개인정보 제외 코드를 건드릴 필요가 없습니다.

## 문서형 프롬프트 로딩

Gradle이 하위 폴더를 포함한 모든 `.md` 파일을 `prompt/templates/` JVM 리소스로
APK에 포함합니다.
원본을 수정한 후 **재빌드·설치가 필요**합니다. 원격 다운로드나 실시간 편집은 없습니다.

## 캐릭터별 말투

`capability/character/domain/CharacterCatalog.kt`의 `CharacterCatalog.items`에서 각 캐릭터의
`stylePrompt`를 수정합니다. 현재 토끼(`rabbit`)와 기니피그(`guinea`)의 지침이 있습니다.
성격, 반응 강도, 표현 습관을 여기에 두고 공통 반말·사실 규칙은 유지합니다.

상점에서 선택한 캐릭터를 `AppContainer`가 답변 생성 시마다 읽어
`ChatDependencies.characterStylePrompt`로 전달합니다. `ChatPromptPolicy.withCharacter`는
일반 대화와 추천의 시스템 정책에 같은 캐릭터 지침을 조합합니다.
캐릭터 변경은 다음 모델 답변부터 적용됩니다. JSON 추출과 기억 정리에는 적용하지 않습니다.
고정 대사는 같은 캐릭터의 `messages` 데이터를 사용합니다. 이미 표시된 대화는 유지하고,
변경 후 새로 생성되는 고정 대사와 터치 말풍선부터 현재 캐릭터의 문구를 사용합니다.

## 채팅 고정 멘트

`CharacterCatalog.kt`의 각 캐릭터에서 `messages`를 설정합니다. 터치 인사는 `touchGreetings`,
채팅 인사는 `conversation.greeting`, 추천 수락·피드백 대사는 `recommendation.accepted`,
`feedbackSaved`, `feedbackAppliedIntro`를 수정합니다.
대사 구조와 반말 기본값은 `capability/character/domain/CharacterMessages.kt`에서 관리하며,
인사·초기화(`Conversation`), 추천 안내·기본 답변(`Recommendation`, `Outfit`),
기록 조회·집계(`History`)를 포함합니다. 캐릭터별로 필요한 필드만 재정의할 수 있습니다.
날짜·개수·날씨 등 값이 들어가는 문구는 같은 데이터 클래스의 함수에서 조합합니다.
`ChatDependencies.characterMessages`가 선택된 캐릭터의 고정 대사를 전달합니다.
`feature/chat/domain/ChatMessages.kt`에는 공통 처리 상태·오류(`Status`)만 남깁니다.
추천의 대체 후보 없음 안내는 `RecommendationService.build(alternative = true)`로 선택합니다.
카드 선택 대기는 대사 문자열 대신 `ChatMessage.isHistorySelectionPrompt`로 판별합니다.
버튼·설정 UI, 진단 로그, 추출 키워드, 모델 프롬프트는 이 파일의 대상이 아닙니다.
`PromptRepository`는 UTF-8로 처음 읽은 원문만 캐시하고 사용자별 결과는 캐시하지 않습니다.

변수는 `{{UPPER_SNAKE_CASE}}` 형식이며 `render(name, values)`로 한 번만 치환합니다.
누락되거나 불필요한 변수는 오류 처리합니다. 변수 값 안의 다른 변수 표기는 재치환하지 않습니다.
검색·시간 해석 값 구성은 `QueryInterpretationCoordinator`, 기억 추출 값 구성은
`QwenAtomicClaimExtractor`에 남아 있습니다. 모델 특수 토큰과 응답 JSON 검증도 코드에서 관리합니다.

기억 추출 문서는 기존 출력의 공백까지 보존하기 위해 원래 들여쓰기를 유지하고,
변수 치환 후 `trimIndent()`합니다. 캐시·변수 계약은 `PromptRepositoryTest`,
실제 Android 리소스 로딩은 `PromptResourceInstrumentedTest`로 확인합니다.
일반적인 문구 수정에 테스트 해시 갱신이 필요하지 않도록 원문 전체를 고정하지 않습니다.


## Tool Agent 실험 모드

메모리 검사 화면의 `검색/임베딩 설정 → History 검색 모드 → Tool Agent (실험)`에서 선택합니다.
기본값은 기존 `QExtractor+Temporal`이며 선택은 현재 세션에 적용됩니다.

`retrieval/tool_agent.md`는 요청 분류·인자 추출·문맥 해제 여부를 한 번에 결정합니다.
`QueryToolAgent`가 허용된 도구 이름과 인자/evidence를 검증한 뒤 기존 History 요청 실행기로
전달합니다. 현재는 턴당 도구 하나만 실행하고, 결과를 이용한 복합 도구 연쇄나 재탐색은 없습니다.
잘못된 JSON/인자는 한 번만 복구하며, 두 번 실패하면 조회 실패로 종료합니다.
수동 선택 기록의 고정 정책과 날짜·장소 검색의 빈 결과 보호는 기존 정책을 사용합니다.
`keep`/`auto`는 기존 문맥 라우팅 정책을 사용하고 `clear`는 기존 기록 선택을 먼저 해제합니다.

비교할 때 동일한 모델·기록·발화를 사용하고, 일반 대화/기록 조회/문맥 전환/결과 없음/추천을
각 모드에서 실행합니다. 성능 화면의 `ToolAgent · 도구 선택`과 `ToolAgent · JSON 복구`에서
호출 시간·첫 토큰·생성 토큰을 확인할 수 있습니다. 실제 답변까지 걸린 시간과 오답·재시도도
함께 비교해야 하며, 호출 수 감소만으로 실제 기기 속도 개선을 단정하지 않습니다.

Agent에는 현재 입력/진행 상태를 추가하기 전 최근 메시지 최대 6개(약 3턴, 메시지당 400자)를
역할과 함께 전달합니다. 요청 유형과 생략된 조건도 이 문맥으로 판단하며, evidence는 현재
발화 또는 전달된 개별 메시지에서 확인합니다. 새 주제(`clear`)는 이전 조건을 이어받지 않습니다.
시간 조건도 모델이 선택한 evidence만 후속 검증에 전달하며 과거 날짜 전체를 재추출하지 않습니다.

Tool calling 모델은 모델 관리 화면에서 Query Extractor와 별도로 선택하거나 GGUF를 불러올 수 있습니다.
Agent 모드에만 적용되며, 미선택 시 Query Extractor → 대화 모델 순으로 사용합니다.
선택은 기기에 저장되고 도구 판단 후 기존 대화 모델로 복원됩니다.


## Agent Loop 실험

`History 검색 모드 → Agent Loop (실험)`은 기존 단일 `Tool Agent`와 별도 모드입니다.
전용 Tool calling 모델이 다음 행동을 선택하고 실제 도구 실행 결과를 받은 뒤 다시 판단합니다.
`search_history/history_exists/aggregate_history/summarize_history/recommend`와 종료 행동
`finish/ask_user`를 지원합니다. 한 턴 최대 도구 3회, 판단당 형식 복구 1회이며 같은 호출 반복은
중단합니다. 확인이 필요한 도구 결과는 추가 실행 대신 사용자 질문으로 종료해야 합니다.

검색은 기존 시간·필드 SQL·임베딩 경로를 재사용합니다. 추천은 기존 추천 planner/service의
읽기 전용 어댑터이며 현재 조건의 새 추천을 지원합니다. 개인화 전체 파이프라인과 추천 피드백
액션은 아직 이 실험 어댑터에 연결하지 않았습니다. `reference_history_id` 경로 비교는 동일 주소,
거리 0.5~1.5배, 원래 경로 제외로 제한되며 일반적인 의미적 유사도 추천이 아닙니다.
도구 실행으로 채팅 메시지/추천 이벤트를 저장하지 않고 최종 응답에서만 저장합니다.

검색 관찰은 최대 3개 기록이며 프롬프트는 2K 모델 컨텍스트를 고려해 보수적 추정 토큰 예산을
사용합니다. 이전 결과는 ID/위치/상태를 남겨 축약할 수 있습니다. 최신 도구 결과와 현재 조건을
안전하게 넣을 수 없으면 질문으로 종료합니다. 최종 답변도 Tool calling 모델이 생성하며,
기존 단일 Agent처럼 별도 대화 모델을 추가 호출하지 않습니다. 호출 사이에는 기존 모델 복원
정책을 사용하므로 기기 지연 시간은 실제 측정이 필요합니다.

Query 진단 탭의 `AgentLoop · 다음 행동`과 `AgentLoop · <도구> 결과`로 실행 순서를 확인합니다.
`ToolAgentLoopTest`, `AgentLoopSessionTest`는 가짜 모델 결정과 실제 실행 어댑터를 조합해
연쇄·종료·예산·중복·취소·검증을 확인합니다. 실제 로컬 모델이 올바른 도구를 선택하는지는
별도로 기기에서 검증해야 합니다.
