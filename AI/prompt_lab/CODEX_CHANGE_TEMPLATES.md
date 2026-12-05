# Codex Change Request Templates

Use these templates after `AGENTS.md` and `ARCHITECTURE.md` are in the project root.

---

## 1. Schema Change

Use this when the output schema, enum, required/nullable fields, or evaluation fields change.

```text
현재 프로젝트의 AGENTS.md와 ARCHITECTURE.md를 먼저 읽고 따라줘.

변경 요청:
- <변경할 schema 내용>

요구사항:
- generic core 수정 없이 config/schema/evaluation mapping만으로 처리 가능한지 먼저 확인
- config-driven으로 처리 가능한 변경은 generic core를 수정하지 말 것
- domain semantic validation이 필요하면 해당 plugin만 수정
- prompt output schema와 config schema가 일치하도록 반영
- evaluation field/metric도 새 schema에 맞게 반영
- 기존 benchmark, results, 사용자 변경사항은 수정하거나 삭제하지 말 것
- 변경 후 doctor와 관련 unit/smoke test 실행
- 마지막에 변경 파일, schema/config/evaluator/plugin 영향, 테스트 결과를 요약할 것
```

### Example

```text
현재 프로젝트의 AGENTS.md와 ARCHITECTURE.md를 먼저 읽고 따라줘.

temporal_resolver 프로젝트 output schema에 scope 필드를 추가해줘.

scope:
- point
- span
- recurring
- null

요구사항:
- generic core 수정 없이 config/schema/evaluation mapping만으로 처리 가능한지 먼저 확인
- Temporal semantic validation이 필요하면 plugins/temporal 쪽만 수정
- prompt output schema와 config schema가 일치하도록 수정
- scope_accuracy가 evaluation에 포함되도록 반영
- 기존 benchmark/result는 수정하거나 삭제하지 말 것
- 변경 후 doctor와 최소 smoke test 실행
- 변경 파일과 테스트 결과 요약
```

---

## 2. Prompt Change

Use this when only the prompt wording, examples, rules, or placeholders change.

```text
현재 프로젝트의 AGENTS.md와 ARCHITECTURE.md를 먼저 읽고 따라줘.

<project_name>의 prompt를 아래 요구사항에 맞게 수정해줘.

변경 요청:
- <새 prompt 또는 변경할 규칙>

수정 후 확인:
- config input/output schema와 prompt가 일치하는지 확인
- placeholder가 data/input field와 일치하는지 확인
- unresolved placeholder가 없는지 확인
- evaluation mapping에 영향이 있는지 확인
- generic core는 필요하지 않으면 수정하지 말 것
- 기존 benchmark/result는 보존할 것
- doctor 실행
- 가능하면 작은 live model smoke test 실행
- 변경 파일, prompt 영향, 테스트 결과를 요약할 것
```

### Example

```text
AGENTS.md와 ARCHITECTURE.md 지침을 따라 temporal_resolver prompt를 수정해줘.

변경:
- approximate=true여도 명확한 amount는 유지하도록 규칙 강화
- window / offset minimal pair 예시 추가
- 기존 output schema는 변경하지 않음

수정 후:
- config schema와 일치 여부 확인
- placeholder unresolved 여부 확인
- evaluation mapping 영향 확인
- doctor 실행
- 가능하면 gemma4:e2b로 2개 smoke test
- 기존 결과는 보존
```

---

## 3. Schema + Prompt Change

Use this when the structured output definition and the prompt both change together.

```text
현재 프로젝트의 AGENTS.md와 ARCHITECTURE.md를 먼저 읽고 아래 변경을 전체 영향 범위까지 반영해줘.

변경:

1. Output schema
- <schema 변경 내용>

2. Prompt
- <prompt 변경 내용>

3. Evaluation
- <추가/변경할 evaluation field 또는 metric>

요구사항:
- 먼저 current config, prompt, schema, evaluation mapping을 확인
- config-driven으로 해결 가능한 부분은 generic core를 수정하지 말 것
- domain semantic logic이 필요한 경우에만 해당 plugin 수정
- prompt와 output schema가 서로 일치하도록 유지
- schema 변경이 evaluator / validator / generation plugin에 미치는 영향 확인
- 기존 benchmark/result/사용자 변경사항 보존
- doctor → unit test → smoke test 순서로 검증
- 마지막에 아래를 요약:
  - 변경 파일
  - config/schema 변경
  - prompt 변경
  - evaluator 영향
  - plugin 영향
  - backward compatibility
  - 테스트 결과
```

### Example

```text
현재 프로젝트의 AGENTS.md와 ARCHITECTURE.md를 먼저 읽고 아래 변경을 반영해줘.

1. Output schema
- temporal condition에 scope 추가
- values: point / span / recurring / null

2. Prompt
- date/time evidence마다 scope를 출력하도록 수정
- point/span/recurring 정의와 few-shot 예시 추가

3. Evaluation
- scope_accuracy 추가
- full exact에도 scope 포함

우선 config-driven으로 해결하고 generic core는 필요한 경우에만 수정해줘.
Temporal semantic validation이 필요하면 plugins/temporal에만 추가해줘.

변경 후 doctor → unit/smoke test 순서로 검증하고,
변경 파일 / config / prompt / evaluator / plugin 영향을 요약해줘.
```

---

## Short Form

For simple changes, this one-line request is usually enough:

```text
AGENTS.md/ARCHITECTURE.md 기준으로 이 변경을 전체 영향 범위까지 반영하고 doctor + smoke test까지 해줘: <변경내용>
```
