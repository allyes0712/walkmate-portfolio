# 기록 해석과 대화 기억 실험

## 실험에서 구현까지

| 질문 | 비교와 판단 | 코드와 근거 |
| --- | --- | --- |
| ‘지난주’와 ‘일주일 전’을 구분할 수 있을까? | 시간 조건을 JSON으로 추출하고 구문·스키마·평가 필드 일치를 따로 측정했습니다. 평가 필드 여섯 개가 모두 맞은 문항은 Gemma 4 E2B가 9/10개, 31B가 10/10개였습니다. | [프롬프트](prompt_lab/projects/temporal_resolver/prompt.json) · [평가 코드](prompt_lab/prompt_lab/core/evaluator.py) · [스모크 결과](prompt_lab/results/temporal_smoke_v1/summary.csv) |
| 기억과 질문이 얼마나 비슷해야 답변에 넣을까? | 작은 합성 평가셋에서 기본 검색의 임계값을 높이면 정답 없는 질문의 오검색은 줄지만 정답 기억도 일부 빠졌습니다. 앱 기본값 0.4를 유지했습니다. | [선택 규칙](memory/frozen_thresholds.py) · [기기 측정 코드](../Android/device-tests/MemoryRetrievalBenchmarkTest.kt) · [앱 검색 정책](../Android/memory/profile/RelevantProfileSelector.kt) |
| 사용자의 선호가 바뀌면 옛 기억을 어떻게 다룰까? | 같은 두 문장과 질문에서 관계 표시만 바꿔 이전 기억 주입 여부와 최신 선호로 답했는지를 따로 집계했습니다. | [관계 판정 프롬프트](../Android/memory/prompt/templates/memory/memory_l3_relations.md) · [실험 코드](../Android/device-tests/WalkExplicitRelations.kt) · [답변 판독](memory/relations/review.json) |
| 사진 설명을 저장해 두면 후속 질문도 처리할 수 있을까? | 사진 한 장에서 설명에 빠진 이마 무늬를 텍스트 경로가 두 번 모두 놓쳤습니다. 앱은 시각적 후속 질문에서 원본을 다시 참조할 수 있도록 설계했습니다. | [벤치마크](../Android/device-tests/PhotoContextBenchmark.kt) · [사진 대화](../Android/chat/application/PhotoChat.kt) · [전환 테스트](../Android/tests/chat/PhotoContextRouterTest.kt) |

## 한국어 시간 표현을 검색 조건으로 바꾸기

‘지난주’는 이전 달력 주 전체(`calendar`), ‘일주일 전’은 기준 시점에서의 이동(`offset`), ‘최근 일주일’은 현재까지 이어지는 구간(`window`)입니다. Prompt Lab은 표현을 받아 방향·수량·단위·방식·범위·근사 여부를 추출합니다. 앱은 어휘 규칙, 수량 정규화, 문자 단위 TF-IDF와 LinearSVC로도 시간 조건을 해석합니다. 아래 지연은 Ollama에서 측정한 프롬프트 실행 시간입니다. [평가 설정](prompt_lab/projects/temporal_resolver/config.yaml) · [Android 시간 해석](../Android/chat/retrieval/temporal/TemporalMlInterpreter.kt)

| 10문항 스모크 테스트 | 스키마 통과 | 평가 필드 전부 일치 | 평균 지연 |
| --- | ---: | ---: | ---: |
| Gemma 4 E2B | 10/10 | 9/10 | 2.99초 |
| Gemma 4 31B | 10/10 | 10/10 | 8.39초 |
| Qwen 3 1.7B | 실행 실패 | 평가 불가 | — |

E2B는 별도 어휘 처리 대상으로 둔 ‘아까’에 시간 조건을 생성했습니다. Qwen 요청은 HTTP 404로 실패했습니다. 평가기는 스키마와 첫 번째 조건의 지정 필드 6개를 비교합니다. 작은 스모크 테스트의 결과이므로 모델 전체의 한국어 이해 성능으로 일반화하기 어렵습니다. [문항별 오류](prompt_lab/results/temporal_smoke_v1/errors.csv) · [실제 E2B 출력](prompt_lab/results/temporal_smoke_v1/gemma4_e2b.jsonl)

SFT용 표현도 정확한 이동, 근사 이동, 달력 구간, 현재까지의 구간, 시간 검색에서 제외할 표현, 최소 대립쌍으로 나눠 생성했습니다. 해당 실행의 채택 행은 8,000개, 고유 표현은 386개였고 최종 test 분할은 0행이었습니다. 이 기록이 뒷받침하는 범위는 데이터 생성과 검증입니다. [생성기](prompt_lab/temporal_sft/build_dataset.py) · [실제 생성 집계](prompt_lab/generation-summary.json)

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

기본 검색에서 예전 선호의 주입은 4/4에서 0/4로 줄었지만 최신 선호로 답한 횟수는 1/4에 머물렀습니다. 근거 시각이 같은 충돌에서 중립적으로 확인하거나 답을 유보한 경우는 1/4에서 3/4로 늘었습니다. 각 조건의 생성 답변은 한 번씩 측정했습니다. 내려받은 HTML 보고서에는 시나리오별 입력, 검색 후보, 답변 원문, 판독 근거가 함께 있습니다. [HTML 보고서](memory/relations/report.html) · [답변 판독 원자료](memory/relations/review.json)

## 사진을 다시 보는 비용

같은 실기기와 Gemma 4 E2B에서 고양이 사진의 눈 색·이마 무늬·코 색을 질문하고 두 번씩 반복했습니다. 세 질문 누적 시간은 원본으로 직접 답하면 **15.29초**, 상세 설명을 먼저 만든 뒤 텍스트로 답하면 **33.02초**였습니다. 설명 생성에 15.72초가 들었고 이마 무늬 정보가 빠졌습니다. 누적 시간은 두 반복의 평균이며 공통 모델 로드는 제외했습니다. 앱에서 사진과 글을 함께 보낼 때의 관찰·캐릭터 답변 전체 지연은 별도 측정 대상입니다. [기기 벤치마크](../Android/device-tests/PhotoContextBenchmark.kt) · [실제 턴의 사진 분기](../Android/chat/application/ChatTurnCoordinator.kt)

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
