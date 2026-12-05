# 기록 해석과 대화 기억 실험

## 실험에서 구현까지

| 질문 | 비교와 판단 | 코드와 근거 |
| --- | --- | --- |
| 시간 해석에 생성 모델이 필요할까? | 처음에는 LLM에 미해석 단서를 보내 JSON을 생성했습니다. 합성 47문항에서 LinearSVC가 47개, KLUE RoBERTa-small이 46개를 맞혔고 CPU 단건 중앙값은 각각 0.35ms와 8.88ms였습니다. 앱은 수량 정규화를 포함한 LinearSVC를 사용합니다. | [실험 결과와 해석](#시간-해석을-llm에서-linearsvc로-전환) · [모델 전환 호출부](../Android/app/src/main/java/com/example/chatagent/feature/chat/retrieval/query/QueryInterpretationCoordinator.kt) |
| 기록을 찾은 뒤, 그 결과로 추천까지 이어갈 수 있을까? | **도구 호출 실험.** “3일 전 산책 기록을 찾아 비슷한 경로를 추천해 줘”라는 요청에서 검색한 기록 ID를 추천 도구에 넘기고 최종 답변만 대화에 저장하는 흐름을 검증했습니다. 테스트는 모델의 도구 선택을 미리 지정하고 앱의 검색·추천 코드를 실행합니다. 실제 로컬 모델의 도구 선택 정확도와 기기 지연은 후속 평가 과제입니다. | [도구 실행 루프](../Android/app/src/main/java/com/example/chatagent/feature/chat/agent/ToolAgentLoop.kt) · [검색 → 추천 → 답변 테스트](../Android/app/src/test/java/com/example/chatagent/feature/chat/AgentLoopSessionTest.kt) |
| 대화에서 드러난 사용자의 선호를 어떻게 저장할까? | 한 발화를 독립된 사실로 나누고, 지속적인 취향과 한 번의 행동을 구분합니다. 선호를 표현한 원문과 출처 메시지를 기억에 함께 남깁니다. | [저장 예시와 실기기 결과](#대화에서-드러난-사용자의-선호를-어떻게-저장할까) · [Room 저장 코드](../Android/app/src/main/java/com/example/chatagent/feature/memory/data/AiMemoryRepository.kt) |
| 기억과 질문이 얼마나 비슷해야 답변에 넣을까? | 작은 합성 평가셋에서 기본 검색의 임계값을 높이면 정답 없는 질문의 오검색은 줄지만 정답 기억도 일부 빠졌습니다. 앱 기본값 0.4를 유지했습니다. | [선택 규칙](memory/frozen_thresholds.py) · [기기 측정 코드](../Android/app/src/androidTest/java/com/example/chatagent/feature/chat/MemoryRetrievalBenchmarkTest.kt) · [앱 검색 정책](../Android/app/src/main/java/com/example/chatagent/feature/memory/profile/RelevantProfileSelector.kt) |
| 사용자의 선호가 바뀌면 옛 기억을 어떻게 다룰까? | 같은 두 문장과 질문에서 관계 표시만 바꿔 이전 기억 주입 여부와 최신 선호로 답했는지를 따로 집계했습니다. | [관계 판정 프롬프트](../Android/app/src/main/java/com/example/chatagent/feature/memory/prompt/templates/memory/memory_l3_relations.md) · [실험 코드](../Android/app/src/androidTest/java/com/example/chatagent/feature/chat/WalkExplicitRelations.kt) · [답변 판독](memory/relations/review.json) |
| 사진 설명을 저장해 두면 후속 질문도 처리할 수 있을까? | 사진 한 장에서 설명에 빠진 이마 무늬를 텍스트 경로가 두 번 모두 놓쳤습니다. 앱은 시각적 후속 질문에서 원본을 다시 참조할 수 있도록 설계했습니다. | [벤치마크](../Android/app/src/androidTest/java/com/example/chatagent/platform/ai/runtime/PhotoContextBenchmark.kt) · [사진 대화](../Android/app/src/main/java/com/example/chatagent/feature/chat/application/PhotoChat.kt) · [전환 테스트](../Android/app/src/test/java/com/example/chatagent/feature/chat/PhotoContextRouterTest.kt) |

## 시간 해석을 LLM에서 LinearSVC로 전환

‘지난주’는 이전 달력 주, ‘일주일 전’은 특정 시점, ‘최근 일주일’은 현재까지 이어지는 구간입니다. 초기 앱은 어휘 규칙이 처리하고 남은 시간 단서를 LLM에 보내 JSON을 생성했습니다. 출력이 제한된 분류 문제로 보고 세 모델을 학습해 비교한 뒤, 이 호출을 기기 CPU에서 실행하는 문자 1~5-gram TF-IDF + LinearSVC로 교체했습니다. 앞 단계의 요청 분류와 검색 단서 추출은 기존 경로를 사용합니다. [앱 호출부](../Android/app/src/main/java/com/example/chatagent/feature/chat/retrieval/query/QueryInterpretationCoordinator.kt) · [Kotlin 분류기](../Android/app/src/main/java/com/example/chatagent/feature/chat/retrieval/temporal/TemporalSvmClassifier.kt)

| 1차 모델 비교 | 중복 제거 합성 평가 47건 · 6필드 완전 일치 | CPU 단건 p50 |
| --- | ---: | ---: |
| LinearSVC | 47/47 | 0.35ms |
| 로지스틱 회귀 | 46/47 | 0.46ms |
| KLUE RoBERTa-small | 46/47 | 8.88ms |

CPU 수치는 모델을 준비한 뒤 30개 입력을 3회씩 단건 처리한 90회 중앙값입니다. 후속 실험에서는 ‘열세 시간 전’의 수량을 보존하고 텍스트 속 수량을 `[NUM]`으로 치환했습니다. 세 모델 모두 위 47문항과 별도 숫자 진단 34문항을 전부 맞혔고, 더 어려운 합성 진단 40문항에서는 각각 22·21·18개가 일치했습니다. 숫자 전처리를 수정하며 시험 사례를 확인했으므로 이 후속 점수에는 재검증 성격이 있습니다. [비교 결과와 평가 범위](temporal-model-comparison.json) · [앱 수량 정규화](../Android/app/src/main/java/com/example/chatagent/feature/chat/retrieval/temporal/TemporalQuantityNormalizer.kt)

앱에는 숫자 전처리를 포함한 LinearSVC 가중치를 내장했습니다. Python과 Kotlin의 정규화 및 예측 동등성은 예시 662건으로 검사합니다. 앱 전후처리를 연결한 별도 진단에서는 40문항 중 36개의 최종 검색 조건이 정답을 같은 파이프라인에 넣은 결과와 일치했습니다. ‘회의 시작 3시간 전’ 등 사건 기준 시각에서 오류가 남았습니다. [앱 내장 가중치](../Android/app/src/main/resources/temporal/linear_svc_v1.json) · [검증 테스트](../Android/app/src/test/java/com/example/chatagent/feature/chat/retrieval/temporal/TemporalMlInterpreterTest.kt) · [테스트 입력](../Android/app/src/test/resources/temporal/python_parity.jsonl)

### 초기 LLM 프롬프트 평가

아래 표는 Prompt Lab에서 Ollama로 실행한 별도 10문항의 결과입니다. 위 CPU 벤치마크와 입력·실행 환경·시간 집계가 달라 LLM 대비 속도 배수나 동등 정확도를 추정할 수 없습니다. [프롬프트](prompt_lab/projects/temporal_resolver/prompt.json) · [실행 결과](prompt_lab/results/temporal_smoke_v1/summary.csv)

| 10문항 스모크 테스트 | 스키마 통과 | 평가 필드 전부 일치 | 평균 지연 |
| --- | ---: | ---: | ---: |
| Gemma 4 E2B | 10/10 | 9/10 | 2.99초 |
| Gemma 4 31B | 10/10 | 10/10 | 8.39초 |
| Qwen 3 1.7B | 실행 실패 | 평가 불가 | — |

E2B는 별도 어휘 처리 대상으로 둔 ‘아까’에 시간 조건을 생성했습니다. Qwen 요청은 HTTP 404로 실패했습니다. 평가기는 스키마와 첫 번째 조건의 지정 필드 6개를 비교합니다. 작은 스모크 테스트의 결과이므로 모델 전체의 한국어 이해 성능으로 일반화하기 어렵습니다. [문항별 오류](prompt_lab/results/temporal_smoke_v1/errors.csv) · [실제 E2B 출력](prompt_lab/results/temporal_smoke_v1/gemma4_e2b.jsonl)

SFT용 표현도 정확한 이동, 근사 이동, 달력 구간, 현재까지의 구간, 시간 검색에서 제외할 표현, 최소 대립쌍으로 나눠 생성했습니다. 해당 실행의 채택 행은 8,000개, 고유 표현은 386개였고 최종 test 분할은 0행이었습니다. 이 기록이 뒷받침하는 범위는 데이터 생성과 검증입니다. [생성기](prompt_lab/temporal_sft/build_dataset.py) · [실제 생성 집계](prompt_lab/generation-summary.json)

## 대화에서 드러난 사용자의 선호를 어떻게 저장할까?

“소시지 좋아해서 사먹음”에는 다음 추천에 쓸 취향과 그날 있었던 일이 함께 들어 있습니다. 추출 프롬프트는 이 발화를 **“소시지를 좋아한다”**(`preference`)와 **“소시지를 사서 먹었다”**(`none`)로 나누도록 합니다. “요즘 몸이 안 좋아서 산책이 힘들다”처럼 당분간 이어지는 상태는 `current`로 둡니다. 그래서 “샀다”는 사실만으로 취향을 추정하지 않고, 사용자가 어떤 표현으로 선호를 밝혔는지 되짚을 수 있습니다. [추출 기준과 예시](../Android/app/src/main/java/com/example/chatagent/feature/memory/prompt/templates/memory/memory_extraction.md)

| 단계 | 앱에서 하는 일 | 확인할 자료 |
| --- | --- | --- |
| 발화에서 추출 | 모델이 기억마다 짧은 사실(`expression`), 원문 근거(`reason`), 주제(`topic`), 유형(`profile_type`)을 반환합니다. 파서는 사실·근거·주제 중 하나라도 비어 있으면 그 항목을 건너뜁니다. 모델이 `none`을 반환해도 “내가 좋아하는”처럼 명시적인 표현을 복구하는 경우를 테스트합니다. | [응답 파서](../Android/app/src/main/java/com/example/chatagent/feature/memory/extraction/AtomicClaimExtraction.kt) · [선호 보존·복구 테스트](../Android/app/src/test/java/com/example/chatagent/feature/chat/QwenAtomicClaimExtractorTest.kt) |
| 출처와 함께 저장 | Room의 `atomic_claims`에 사실별로 한 행을 만들고 `sourceMessageId`로 원래 발화에 연결합니다. 연결된 산책·음악이 있으면 해당 ID도 보존합니다. 유형과 긍정·부정 평가를 별도 필드로 저장하므로, 한 번의 긍정적 경험과 지속적인 선호를 구별할 수 있습니다. | [저장 스키마](../Android/app/src/main/java/com/example/chatagent/feature/memory/data/db/AtomicClaimEntity.java) · [저장 트랜잭션](../Android/app/src/main/java/com/example/chatagent/feature/memory/data/AiMemoryRepository.kt) |
| 다음 대화에 사용 | 저장한 사실을 주제에 연결하고 사실 간 대체·충돌 관계를 반영해 후보를 구성합니다. 현재 질문과 관련된 기억을 골라 최종 답변 프롬프트에 넣습니다. | [주제 분류](../Android/app/src/main/java/com/example/chatagent/feature/memory/classification/MemoryTopicClassifier.kt) · [후보 구성](../Android/app/src/main/java/com/example/chatagent/feature/memory/profile/GraphProfileProjector.kt) · [검색과 프롬프트 주입](../Android/app/src/main/java/com/example/chatagent/feature/memory/retrieval/GraphMemoryRetriever.kt) |

**실기기에서 놓친 사례.** 합성 산책 대화 S3에서 사용자는 “이제는 혼자 가랑비에 천천히 걸을 때 작은 우산보다 얇은 우비를 더 좋아해”라고 말했습니다. 모델은 우비 선호를 `preference`로 추출했지만, 다음 분류 단계에서 주제가 하나도 배정되지 않아 예전 우산 선호와 대체 관계를 만들지 못했습니다. 기본 검색은 두 기억을 모두 답변 프롬프트에 넣었고 캐릭터는 우산을 골랐습니다. 이 실험은 추출부터 답변까지 추적했고, DB 쓰기는 측정 범위에서 제외했습니다. 관계를 올바르게 부여했을 때의 효과는 별도 실험에서 확인했습니다. [S3 발화와 추출·분류 결과](../Android/artifacts/memory-retrieval-eval/walk-profile/updates/graph.json) · [검색 후보와 답변 원문](../Android/artifacts/memory-retrieval-eval/walk-profile/updates/raw.json) · [시나리오별 집계](../Android/artifacts/memory-retrieval-eval/walk-profile/updates/summary.json) · [관계 표시 전후 비교](#선호가-바뀌었을-때)

## 기억 검색 임계값 고르기

합성 사실 32개와 질문 64개를 준비해 주제 단위로 개발·최종 평가를 나눴습니다. 각 분할의 32문항 중 24개에는 정답 기억이 있고, 8개에는 없습니다. 실기기에서 후보와 임베딩 점수를 기록한 뒤 개발셋에서 임계값을 0.05 간격으로 비교했습니다. 기본값 대비 Recall@3 하락이 0.02 이내인 후보 중 오검색이 적은 값을 골라 0.6으로 동결했습니다. 아래는 새로운 주제의 최종 32문항 결과입니다. [평가 규약](memory/retrieval_v2_protocol.txt) · [전체 결과](memory/results/heldout-comparison.json)

| 후보 검색 방식 | 임계값 | 정답 있는 질문의 Recall@3 | 실제 반환한 기억의 정밀도 | 정답 없는 질문의 오검색 |
| --- | ---: | ---: | ---: | ---: |
| 사실 본문 직접 검색 | 0.4 | 100.0% | 30.4% | 7/8 |
| 사실 본문 직접 검색 | 0.6 | 85.4% | 55.8% | 3/8 |
| 조건부 주제 보정 | 0.6 | 85.4% | 55.8% | 3/8 |
| 상위 주제(L2) 우선 검색 | 0.6 | 41.7% | 54.5% | 3/8 |

“어머니의 허브 말고 내가 키우는 허브는 뭐야?”라는 질문에서 0.6은 사용자 로즈메리를 놓치고 어머니의 바질을 반환했습니다. 대상이 비슷해도 사실의 주체는 다를 수 있습니다. 검색 방식과 임계값을 비교한 실험이며, 주제 간 질문 유형은 공유하고 독립적인 사람 라벨 검수는 거치지 않았습니다.

## 선호가 바뀌었을 때

새 정보가 더 최신인 상황과 두 정보의 근거 시각이 같은 상황을 나눴습니다. 최근 시각에서는 최신 선호를 선택하는지, 같은 시각에 상충하면 어느 쪽인지 중립적으로 확인하는지를 판독했습니다. 합성 선호 네 쌍과 시각 조건 두 개에서 기기 모델이 기대 관계를 생성한 경우는 7/8이었습니다. 나머지 한 경우에는 사전 지정 관계를 사용해 관계가 올바르게 주어졌을 때의 효과도 측정했습니다.

기본 검색에서 예전 선호의 주입은 4/4에서 0/4로 줄었지만 최신 선호로 답한 횟수는 1/4에 머물렀습니다. 근거 시각이 같은 충돌에서 중립적으로 확인하거나 답을 유보한 경우는 1/4에서 3/4로 늘었습니다. 각 조건의 생성 답변은 한 번씩 측정했습니다. [시나리오별 검색 후보와 답변 원문](../Android/artifacts/memory-retrieval-eval/walk-profile/explicit-relations/raw.json) · [답변 판독 원자료](memory/relations/review.json)

## 사진을 다시 보는 비용

같은 실기기와 Gemma 4 E2B에서 고양이 사진의 눈 색·이마 무늬·코 색을 질문하고 두 번씩 반복했습니다. 세 질문 누적 시간은 원본으로 직접 답하면 **15.29초**, 상세 설명을 먼저 만든 뒤 텍스트로 답하면 **33.02초**였습니다. 설명 생성에 15.72초가 들었고 이마 무늬 정보가 빠졌습니다. 누적 시간은 두 반복의 평균이며 공통 모델 로드는 제외했습니다. 앱에서 사진과 글을 함께 보낼 때의 관찰·캐릭터 답변 전체 지연은 별도 측정 대상입니다. [기기 벤치마크](../Android/app/src/androidTest/java/com/example/chatagent/platform/ai/runtime/PhotoContextBenchmark.kt) · [실제 턴의 사진 분기](../Android/app/src/main/java/com/example/chatagent/feature/chat/application/ChatTurnCoordinator.kt)

## 모델 없이 결과 확인하기

저장소 루트에서 Python 3.10 이상으로 실행합니다. 재생 코드는 개발·최종 기록의 SHA-256을 확인하고, 개발셋 선택과 최종 평가표를 다시 계산해 공개된 수치와 대조합니다.

```sh
python -X utf8 AI/memory/replay.py
python -X utf8 -m unittest discover -s AI/memory
```

Prompt Lab의 스키마·렌더링·평가기 테스트에는 PyYAML이 필요합니다. `doctor`의 Ollama 연결 경고는 로컬 모델 서버 상태를 뜻합니다. 모델을 설치하고 Ollama를 실행한 환경에서는 마지막 명령으로 새 평가를 실행할 수 있습니다.

```sh
cd AI/prompt_lab
python -m pip install -r requirements.txt
python -X utf8 -m unittest test_prompt_lab
python -X utf8 lab.py doctor projects/temporal_resolver
python -X utf8 lab.py test projects/temporal_resolver --models gemma4:e2b --limit 10
```
