# WalkMate의 기록 검색과 대화 기억

## 실험에서 구현까지

| 질문 | 해 본 일과 알게 된 점 | 코드와 실험 결과 |
| --- | --- | --- |
| 시간 표현을 해석할 때마다 LLM을 호출해야 할까? | 기존 규칙으로 해석하고 남은 시간 표현을 기기에서 분류해 봤습니다. 합성 47문항에서 LinearSVC는 47개, KLUE RoBERTa-small은 46개를 맞혔고, 한 건을 처리하는 데 각각 0.35ms와 8.88ms가 걸렸습니다(중앙값). | [실험 결과와 해석](#시간-해석을-llm에서-linearsvc로-전환) · [모델 전환 호출부](../Android/app/src/main/java/com/example/chatagent/feature/chat/retrieval/query/QueryInterpretationCoordinator.kt) |
| 기록을 찾아서 바로 추천에 쓸 수 있을까? | “3일 전 산책과 비슷한 경로를 추천해 줘”라는 요청으로 도구 호출을 실험했습니다. 테스트에서 호출 순서를 미리 정해 주자 앱은 검색한 기록 ID를 추천 도구에 넘기고 마지막 답변만 저장했습니다. 기기에서 모델이 스스로 도구를 고르는 정확도와 응답 시간은 아직 측정하지 않았습니다. | [도구 실행 루프](../Android/app/src/main/java/com/example/chatagent/feature/chat/agent/ToolAgentLoop.kt) · [검색 → 추천 → 답변 테스트](../Android/app/src/test/java/com/example/chatagent/feature/chat/AgentLoopSessionTest.kt) |
| 대화에서 드러난 사용자의 선호를 어떻게 저장할까? | “좋아해서 샀다”는 한마디에도 취향과 한 번의 행동이 함께 있습니다. 둘을 나눠 저장하고 각각 어떤 말에서 나온 기억인지 남겼습니다. | [저장 예시와 실기기 결과](#대화에서-드러난-사용자의-선호를-어떻게-저장할까) · [Room 저장 코드](../Android/app/src/main/java/com/example/chatagent/feature/memory/data/AiMemoryRepository.kt) |
| 질문과 얼마나 비슷해야 답변에 쓸 만한 기억일까? | 기준을 높이자 엉뚱한 기억을 가져오는 횟수는 줄었지만 꼭 필요한 기억도 빠졌습니다. 앱에서는 기존 임계값 0.4를 유지했습니다. | [선택 규칙](memory/frozen_thresholds.py) · [기기 측정 코드](../Android/app/src/androidTest/java/com/example/chatagent/feature/chat/MemoryRetrievalBenchmarkTest.kt) · [앱 검색 정책](../Android/app/src/main/java/com/example/chatagent/feature/memory/profile/RelevantProfileSelector.kt) |
| 사용자의 취향이 바뀌면 예전 기억은 어떻게 다룰까? | 같은 질문을 두 번 하되, 두 번째에는 어느 선호가 예전 것을 대체하는지 표시했습니다. 예전 기억이 프롬프트에서 빠졌는지와 실제 답변이 바뀌었는지를 따로 확인했습니다. | [관계 판정 프롬프트](../Android/app/src/main/java/com/example/chatagent/feature/memory/prompt/templates/memory/memory_l3_relations.md) · [실험 코드](../Android/app/src/androidTest/java/com/example/chatagent/feature/chat/WalkExplicitRelations.kt) · [답변 판독](memory/relations/review.json) |
| 사진 설명만으로 다음 질문에도 답할 수 있을까? | 모델이 고양이 사진을 처음 설명할 때 이마 무늬를 빠뜨렸습니다. 나중에 그 설명만 주고 무늬를 물었더니 두 번 모두 답을 틀렸습니다. 앱에서는 세부 특징을 다시 물으면 원본 사진을 볼 수 있게 했습니다. | [벤치마크](../Android/app/src/androidTest/java/com/example/chatagent/platform/ai/runtime/PhotoContextBenchmark.kt) · [사진 대화](../Android/app/src/main/java/com/example/chatagent/feature/chat/application/PhotoChat.kt) · [전환 테스트](../Android/app/src/test/java/com/example/chatagent/feature/chat/PhotoContextRouterTest.kt) |

## 시간 해석을 LLM에서 LinearSVC로 전환

‘지난주에 걸은 곳’과 ‘일주일 전에 걸은 곳’은 다른 검색입니다. 앞 문장은 지난주 전체를, 뒤 문장은 일주일 전의 특정 시점을 가리킵니다. ‘최근 일주일’이라면 오늘까지 이어지는 일주일 동안의 기록을 찾습니다.

처음에는 규칙으로 해석하고 남은 표현을 LLM에 보내 검색 조건을 JSON으로 받았습니다. 필요한 답의 종류가 정해져 있어 분류기로도 풀 수 있다고 보고 모델 세 개를 학습해 비교했습니다. 앱에서는 이 단계에 문자 1~5-gram TF-IDF와 LinearSVC를 사용합니다. 사용자의 요청을 분류하고 검색 단서를 뽑는 과정은 이전과 같습니다. [앱 호출부](../Android/app/src/main/java/com/example/chatagent/feature/chat/retrieval/query/QueryInterpretationCoordinator.kt) · [Kotlin 분류기](../Android/app/src/main/java/com/example/chatagent/feature/chat/retrieval/temporal/TemporalSvmClassifier.kt)

| 모델 | 6개 필드를 모두 맞힌 문항 (중복 제거 후 47개) | CPU에서 한 건을 처리한 시간 (중앙값) |
| --- | ---: | ---: |
| LinearSVC | 47/47 | 0.35ms |
| 로지스틱 회귀 | 46/47 | 0.46ms |
| KLUE RoBERTa-small | 46/47 | 8.88ms |

처리 시간은 모델을 미리 불러온 상태에서 입력 30개를 하나씩 세 번 처리해 측정했습니다. 총 90회 측정한 값의 중앙값입니다.

다음 실험에서는 ‘열세 시간 전’에서 13을 따로 보관하고, 분류기에는 수량을 `[NUM]`으로 바꿔 전달했습니다. 세 모델 모두 앞의 47문항과 별도의 수량 문제 34개를 전부 맞혔습니다. 더 까다로운 합성 문항 40개에서는 LinearSVC가 22개, 로지스틱 회귀가 21개, RoBERTa가 18개를 맞혔습니다. 이때는 시험 사례를 보면서 전처리 규칙을 고쳤습니다. 따라서 이 점수에는 이미 확인한 사례도 포함돼 있습니다. [비교 결과와 평가 범위](temporal-model-comparison.json) · [앱 수량 정규화](../Android/app/src/main/java/com/example/chatagent/feature/chat/retrieval/temporal/TemporalQuantityNormalizer.kt)

앱에는 수량 전처리 코드와 학습한 LinearSVC 가중치를 넣었습니다. 표현 662개로 Kotlin 구현이 Python과 같은 수량을 읽고 같은 값을 예측하는지 확인했습니다. 앱의 전처리부터 최종 검색 조건까지 연결한 별도 실험에서는 40문항 중 36개가 정답 정보를 넣어 계산한 조건과 같았습니다. ‘회의 시작 3시간 전’처럼 다른 사건을 기준으로 시간을 세는 표현에서는 오류가 남았습니다. [앱 내장 가중치](../Android/app/src/main/resources/temporal/linear_svc_v1.json) · [검증 테스트](../Android/app/src/test/java/com/example/chatagent/feature/chat/retrieval/temporal/TemporalMlInterpreterTest.kt) · [테스트 입력](../Android/app/src/test/resources/temporal/python_parity.jsonl)

### 초기 LLM 프롬프트 평가

초기 LLM 프롬프트는 Prompt Lab에서 Ollama로 10문항을 실행해 평가했습니다. 분류기 실험과는 문항도 실행 환경도 달라, 두 표의 시간으로 LLM 대비 속도 향상 폭을 계산하거나 두 방식의 정확도가 같다고 판단하기는 어렵습니다. [프롬프트](prompt_lab/projects/temporal_resolver/prompt.json) · [실행 결과](prompt_lab/results/temporal_smoke_v1/summary.csv)

| 모델 (10문항) | JSON 스키마 통과 | 6개 필드 모두 정답 | 평균 응답 시간 |
| --- | ---: | ---: | ---: |
| Gemma 4 E2B | 10/10 | 9/10 | 2.99초 |
| Gemma 4 31B | 10/10 | 10/10 | 8.39초 |
| Qwen 3 1.7B | 실행 실패 | 평가 불가 | — |

먼저 JSON이 스키마에 맞는지 보고, 첫 번째 시간 조건에서 여섯 필드가 정답과 같은지 확인했습니다. E2B가 틀린 문항은 ‘아까’였습니다. 앱에서는 별도 규칙으로 처리하는 표현인데 모델이 시간 조건을 만들어 냈습니다. Qwen은 요청이 HTTP 404로 실패해 채점할 응답이 없었습니다. 이 10문항으로 확인한 범위는 해당 프롬프트의 동작까지입니다. [문항별 오류](prompt_lab/results/temporal_smoke_v1/errors.csv) · [실제 E2B 출력](prompt_lab/results/temporal_smoke_v1/gemma4_e2b.jsonl)

미세 조정(SFT)에 쓸 예문도 만들었습니다. ‘3일 전’과 ‘3일쯤 전’, 달력상의 기간과 현재까지 이어지는 기간, 시간 검색에서 제외할 표현, 단어 하나로 의미가 갈리는 최소 대립쌍을 담았습니다. 채택한 8,000행에서 중복을 빼면 표현은 386개였고, 최종 테스트 분할에는 문항이 남지 않았습니다. 이 실행으로 확인한 것은 데이터 생성과 검증 과정입니다. [생성기](prompt_lab/temporal_sft/build_dataset.py) · [실제 생성 집계](prompt_lab/generation-summary.json)

## 대화에서 드러난 사용자의 선호를 어떻게 저장할까?

“소시지 좋아해서 사먹음”에서 다음 추천에 쓸 만한 정보는 **“소시지를 좋아한다”**는 말입니다. 추출 프롬프트는 이 취향을 `preference`로, **“소시지를 사서 먹었다”**는 그날의 행동을 `none`으로 나누도록 했습니다. “요즘 몸이 안 좋아서 산책이 힘들다”처럼 한동안 이어지는 상태에는 `current`를 씁니다. 각 기억에 원문을 남겨 사용자가 직접 좋아한다고 했는지도 확인할 수 있습니다. [추출 기준과 예시](../Android/app/src/main/java/com/example/chatagent/feature/memory/prompt/templates/memory/memory_extraction.md)

| 단계 | 앱에서 하는 일 | 확인할 자료 |
| --- | --- | --- |
| 기억 추출 | 모델이 사실을 짧게 정리하고(`expression`) 근거가 된 원문(`reason`), 주제(`topic`), 유형(`profile_type`)을 함께 내놓습니다. 사실·원문·주제 중 하나라도 비어 있으면 파서가 건너뜁니다. 모델이 `none`으로 분류했어도 “내가 좋아하는”처럼 선호가 분명한 표현을 찾아내는지 테스트했습니다. | [응답 파서](../Android/app/src/main/java/com/example/chatagent/feature/memory/extraction/AtomicClaimExtraction.kt) · [선호 보존·복구 테스트](../Android/app/src/test/java/com/example/chatagent/feature/chat/QwenAtomicClaimExtractorTest.kt) |
| 출처 저장 | 사실 하나를 Room의 `atomic_claims` 한 행에 저장합니다. `sourceMessageId`를 따라가면 사용자가 실제로 한 말을 볼 수 있고, 관련 산책이나 음악이 있으면 그 ID도 남습니다. 기억의 유형과 긍정·부정 평가는 따로 저장합니다. | [저장 스키마](../Android/app/src/main/java/com/example/chatagent/feature/memory/data/db/AtomicClaimEntity.java) · [저장 트랜잭션](../Android/app/src/main/java/com/example/chatagent/feature/memory/data/AiMemoryRepository.kt) |
| 다음 답변에 활용 | 기억을 주제별로 묶고 어떤 사실이 다른 사실과 충돌하거나 이를 대체하는지 반영합니다. 그중 지금 질문과 관련된 기억을 골라 답변 프롬프트에 담습니다. | [주제 분류](../Android/app/src/main/java/com/example/chatagent/feature/memory/classification/MemoryTopicClassifier.kt) · [후보 구성](../Android/app/src/main/java/com/example/chatagent/feature/memory/profile/GraphProfileProjector.kt) · [답변에 쓸 기억 선택](../Android/app/src/main/java/com/example/chatagent/feature/memory/retrieval/GraphMemoryRetriever.kt) |

실기기 실험(S3)에서는 선호를 제대로 읽고도 답이 틀렸습니다. 사용자가 “이제는 혼자 가랑비에 천천히 걸을 때 작은 우산보다 얇은 우비를 더 좋아해”라고 하자 모델은 우비를 `preference`로 분류했습니다. 하지만 이 기억에 주제를 붙이지 못해 예전 우산 선호와 연결하지 못했습니다. 결국 기본 검색은 두 기억을 모두 가져왔고 캐릭터는 우산을 골랐습니다. 이 합성 대화에서는 발화 추출부터 답변까지 확인했고 DB 쓰기는 평가에서 제외했습니다. 두 기억의 관계를 올바로 알려 줬을 때의 결과는 아래에서 따로 다룹니다. [S3 발화와 추출·분류 결과](../Android/artifacts/memory-retrieval-eval/walk-profile/updates/graph.json) · [검색 후보와 답변 원문](../Android/artifacts/memory-retrieval-eval/walk-profile/updates/raw.json) · [시나리오별 집계](../Android/artifacts/memory-retrieval-eval/walk-profile/updates/summary.json) · [관계 표시 전후 비교](#선호가-바뀌었을-때)

## 기억 검색 임계값 고르기

합성 사실 32개와 질문 64개를 주제별로 나눠 절반은 기준을 고르는 데, 나머지 절반은 최종 평가에 썼습니다. 양쪽 모두 질문 32개 중 24개는 기억에서 답을 찾을 수 있고 8개는 답이 없습니다. 실기기에서 후보와 유사도 점수를 기록한 뒤 개발셋에서 임계값을 0.05씩 바꿔 봤습니다. Recall@3가 기본값보다 0.02 넘게 떨어지지 않는 범위에서 오검색이 적었던 0.6을 골랐습니다. 아래는 그 값을 새 주제의 32문항에 그대로 적용한 결과입니다. [평가 규약](memory/retrieval_v2_protocol.txt) · [전체 결과](memory/results/heldout-comparison.json)

| 후보 검색 방식 | 임계값 | 정답 있는 질문의 Recall@3 | 실제 반환한 기억의 정밀도 | 정답 없는 질문의 오검색 |
| --- | ---: | ---: | ---: | ---: |
| 사실 본문 직접 검색 | 0.4 | 100.0% | 30.4% | 7/8 |
| 사실 본문 직접 검색 | 0.6 | 85.4% | 55.8% | 3/8 |
| 조건부 주제 보정 | 0.6 | 85.4% | 55.8% | 3/8 |
| 상위 주제(L2) 우선 검색 | 0.6 | 41.7% | 54.5% | 3/8 |

“어머니의 허브 말고 내가 키우는 허브는 뭐야?”라고 물었을 때 임계값 0.6을 넘은 기억은 어머니가 키우는 바질뿐이었습니다. 정작 답에 필요한 사용자의 로즈메리는 빠졌습니다. 이처럼 같은 대상을 말해도 누구에 관한 기억인지에 따라 정답은 달라집니다. 평가 주제는 분리했지만 질문 유형은 공유했고, 정답 라벨을 별도로 검수한 사람은 없었습니다.

## 선호가 바뀌었을 때

산책할 때의 취향이 서로 충돌하는 합성 문장 네 쌍을 준비했습니다. 한쪽이 더 최근이라면 캐릭터가 새 취향을 따르는지, 두 말을 같은 시각에 남겼다면 어느 쪽인지 다시 묻는지 보려는 실험입니다. 두 시각 조건을 합친 8건 중 7건에서 기기 모델이 예상한 관계를 찾아냈습니다. 나머지 1건은 미리 정해 둔 관계를 적용해, 관계를 정확히 알려 줬을 때의 답변도 확인했습니다.

기본 검색에서는 대체 관계를 표시하자 예전 선호가 프롬프트에 들어간 경우가 4/4에서 0/4로 줄었습니다. 그래도 최신 선호대로 답한 경우는 여전히 1/4이었습니다. 반면 두 말을 같은 시각에 남겼을 때 캐릭터가 한쪽을 단정하지 않고 다시 묻거나 판단을 유보한 경우는 1/4에서 3/4로 늘었습니다. 답변은 조건마다 한 번씩 생성했습니다. [시나리오별 검색 후보와 답변 원문](../Android/artifacts/memory-retrieval-eval/walk-profile/explicit-relations/raw.json) · [답변 판독 원자료](memory/relations/review.json)

## 사진을 다시 보는 비용

Gemma 4 E2B에 고양이 사진 한 장을 보여주고 눈 색, 이마 무늬, 코 색을 물었습니다. 같은 기기에서 세 질문을 두 차례 반복했습니다. 세 질문에 답하는 데 걸린 평균 시간은 원본을 매번 봤을 때 **15.29초**, 상세 설명을 한 번 작성하고 그 글로 답했을 때 **33.02초**였습니다. 설명을 쓰는 데만 15.72초가 걸렸고, 정작 나중에 물어본 이마 무늬는 설명에 빠져 있었습니다. 두 방식 모두 모델을 불러오는 시간은 제외했습니다. 앱에서 사진과 글을 함께 보냈을 때 관찰부터 캐릭터 답변까지 걸리는 시간은 아직 따로 측정하지 않았습니다. [기기 벤치마크](../Android/app/src/androidTest/java/com/example/chatagent/platform/ai/runtime/PhotoContextBenchmark.kt) · [실제 턴의 사진 분기](../Android/app/src/main/java/com/example/chatagent/feature/chat/application/ChatTurnCoordinator.kt)

## 모델 없이 결과 확인하기

저장소 루트에서 Python 3.10 이상으로 아래 명령을 실행하세요. `replay.py`는 저장된 측정 기록의 SHA-256을 확인한 뒤, 개발셋으로 임계값을 다시 고르고 최종 평가표가 같은지 대조합니다.

```sh
python -X utf8 AI/memory/replay.py
python -X utf8 -m unittest discover -s AI/memory
```

Prompt Lab의 스키마, 프롬프트 렌더링, 채점 코드를 테스트하려면 PyYAML을 설치하세요. `doctor`에서 Ollama 연결 경고가 뜨면 로컬 모델 서버 상태를 확인하세요. 마지막 명령은 모델을 설치하고 Ollama를 실행한 환경에서 새로 평가할 때 사용합니다.

```sh
cd AI/prompt_lab
python -m pip install -r requirements.txt
python -X utf8 -m unittest test_prompt_lab
python -X utf8 lab.py doctor projects/temporal_resolver
python -X utf8 lab.py test projects/temporal_resolver --models gemma4:e2b --limit 10
```
