# 한국어 시간 표현을 검색 조건으로 바꾸기

‘지난주에 걸은 곳’과 ‘일주일 전에 걸은 곳’은 다른 검색입니다. 앞 문장은 지난주 전체를, 뒤 문장은 일주일 전의 특정 시점을 가리킵니다. ‘최근 일주일’이라면 오늘까지 이어지는 일주일 동안의 기록을 찾습니다.

처음에는 규칙으로 해석하고 남은 표현을 LLM에 보내 검색 조건을 JSON으로 받았습니다. 필요한 답의 종류가 정해져 있어 분류기로도 풀 수 있다고 보고 모델 세 개를 학습해 비교했습니다. 앱에서는 이 단계에 문자 1~5-gram TF-IDF와 LinearSVC를 사용합니다. 사용자의 요청을 분류하고 검색 단서를 뽑는 과정은 이전과 같습니다. [앱 호출부](../../Android/app/src/main/java/com/example/chatagent/feature/chat/retrieval/query/QueryInterpretationCoordinator.kt) · [Kotlin 분류기](../../Android/app/src/main/java/com/example/chatagent/feature/chat/retrieval/temporal/TemporalSvmClassifier.kt)

## 분류기 세 개를 같은 조건에서 비교한 결과

| 모델 | 6개 필드를 모두 맞힌 문항 (중복 제거 후 47개) | CPU에서 한 건을 처리한 시간 (중앙값) |
| --- | ---: | ---: |
| LinearSVC | 47/47 | 0.35ms |
| 로지스틱 회귀 | 46/47 | 0.46ms |
| KLUE RoBERTa-small | 46/47 | 8.88ms |

처리 시간은 모델을 미리 불러온 상태에서 입력 30개를 하나씩 세 번 처리해 측정했습니다. 총 90회 측정한 값의 중앙값입니다.

다음 실험에서는 ‘열세 시간 전’에서 13을 따로 보관하고, 분류기에는 수량을 `[NUM]`으로 바꿔 전달했습니다. 세 모델 모두 앞의 47문항과 별도의 수량 문제 34개를 전부 맞혔습니다. 더 까다로운 합성 문항 40개에서는 LinearSVC가 22개, 로지스틱 회귀가 21개, RoBERTa가 18개를 맞혔습니다. 이때는 시험 사례를 보면서 전처리 규칙을 고쳤습니다. 따라서 이 점수에는 이미 확인한 사례도 포함돼 있습니다. [비교 결과와 평가 범위](../temporal-model-comparison.json) · [앱 수량 정규화](../../Android/app/src/main/java/com/example/chatagent/feature/chat/retrieval/temporal/TemporalQuantityNormalizer.kt)

앱에는 수량 전처리 코드와 학습한 LinearSVC 가중치를 넣었습니다. 표현 662개로 Kotlin 구현이 Python과 같은 수량을 읽고 같은 값을 예측하는지 확인했습니다. 앱의 전처리부터 최종 검색 조건까지 연결한 별도 실험에서는 40문항 중 36개가 정답 정보를 넣어 계산한 조건과 같았습니다. ‘회의 시작 3시간 전’처럼 다른 사건을 기준으로 시간을 세는 표현에서는 오류가 남았습니다. [앱 내장 가중치](../../Android/app/src/main/resources/temporal/linear_svc_v1.json) · [검증 테스트](../../Android/app/src/test/java/com/example/chatagent/feature/chat/retrieval/temporal/TemporalMlInterpreterTest.kt) · [테스트 입력](../../Android/app/src/test/resources/temporal/python_parity.jsonl)

## 초기 LLM 프롬프트 평가

초기 LLM 프롬프트는 Prompt Lab에서 Ollama로 10문항을 실행해 평가했습니다. 분류기 실험과는 문항도 실행 환경도 달라, 두 표의 시간으로 LLM 대비 속도 향상 폭을 계산하거나 두 방식의 정확도가 같다고 판단하기는 어렵습니다. [프롬프트](../prompt_lab/projects/temporal_resolver/prompt.json) · [실행 결과](../prompt_lab/results/temporal_smoke_v1/summary.csv)

| 모델 (10문항) | JSON 스키마 통과 | 6개 필드 모두 정답 | 평균 응답 시간 |
| --- | ---: | ---: | ---: |
| Gemma 4 E2B | 10/10 | 9/10 | 2.99초 |
| Gemma 4 31B | 10/10 | 10/10 | 8.39초 |
| Qwen 3 1.7B | 실행 실패 | 평가 불가 | — |

먼저 JSON이 스키마에 맞는지 보고, 첫 번째 시간 조건에서 여섯 필드가 정답과 같은지 확인했습니다. E2B가 틀린 문항은 ‘아까’였습니다. 앱에서는 별도 규칙으로 처리하는 표현인데 모델이 시간 조건을 만들어 냈습니다. Qwen은 요청이 HTTP 404로 실패해 채점할 응답이 없었습니다. 이 10문항으로 확인한 범위는 해당 프롬프트의 동작까지입니다. [문항별 오류](../prompt_lab/results/temporal_smoke_v1/errors.csv) · [실제 E2B 출력](../prompt_lab/results/temporal_smoke_v1/gemma4_e2b.jsonl)

미세 조정(SFT)에 쓸 예문도 만들었습니다. ‘3일 전’과 ‘3일쯤 전’, 달력상의 기간과 현재까지 이어지는 기간, 시간 검색에서 제외할 표현, 단어 하나로 의미가 갈리는 최소 대립쌍을 담았습니다. 채택한 8,000행에서 중복을 빼면 표현은 386개였고, 최종 테스트 분할에는 문항이 남지 않았습니다. 이 실행으로 확인한 것은 데이터 생성과 검증 과정입니다. [생성기](../prompt_lab/temporal_sft/build_dataset.py) · [실제 생성 집계](../prompt_lab/generation-summary.json)

## Prompt Lab에서 확인하기

저장소 루트에서 다음 명령을 실행하세요. 앞의 세 명령은 환경을 준비하고 스키마와 채점 코드를 테스트합니다. `doctor`는 모델 서버와의 연결도 확인합니다. 마지막 명령은 로컬에서 Ollama를 실행하고 해당 모델을 준비한 뒤 10문항을 다시 평가할 때 사용합니다.

```sh
cd AI/prompt_lab
python -m pip install -r requirements.txt
python -X utf8 -m unittest test_prompt_lab
python -X utf8 lab.py doctor projects/temporal_resolver
python -X utf8 lab.py test projects/temporal_resolver --models gemma4:e2b --limit 10
```

[전체 실험 결과로 돌아가기](../README.md#실험에서-구현까지)
