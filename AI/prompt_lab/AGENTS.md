# AGENTS.md

# Prompt Lab Agent Instructions

이 저장소는 특정 도메인에 종속된 실험 코드가 아니라, `config + prompt + data + output schema`를 기반으로 structured-output LLM 실험을 실행하는 generic prompt lab이다.

Codex 또는 다른 coding agent가 이 저장소를 수정할 때 아래 원칙을 따른다.

## 1. Core Principle

이 프로젝트의 목표는 **config-driven execution**이다.

새로운 structured-output 실험을 추가할 때 사용자는 가능한 한 다음만 준비하면 된다.

```text
projects/<project_name>/
├── config.yaml
├── prompt.txt 또는 prompt.json
└── data/
    └── eval.csv 또는 eval.jsonl
```

이 상태에서 generic core 수정 없이 다음 명령이 동작해야 한다.

```bash
python lab.py doctor projects/<project_name>
python lab.py test projects/<project_name>
python lab.py report projects/<project_name>
```

단순 schema field 추가, enum 변경, evaluation field 추가 때문에 generic core를 수정하지 않는다.

## 2. Source of Truth

프로젝트별 declarative 설정의 source of truth는 `projects/<project_name>/config.yaml`이다.

Config가 관리하는 항목 예:
- provider
- model list
- prompt path
- data path / format
- input fields
- output schema
- required / nullable / enum values
- evaluation field mapping
- result path
- generation plugin 설정

프롬프트 본문은 config에 직접 넣지 않고 별도 prompt 파일에서 관리한다.

역할 분리:

```text
Config = schema / execution / evaluation definition
Prompt = LLM instruction
Core Python = generic execution
Plugin = domain-specific semantic logic
```

## 3. Generic Core에 Domain Logic을 넣지 않는다

`core/` 아래에는 특정 도메인의 field 이름이나 semantic rule을 하드코딩하지 않는다.

금지 예:
```python
if field == "mode":
    ...
```

```python
if "지난주" in text:
    ...
```

이런 로직이 Temporal에만 필요하다면 `plugins/temporal/`에 둔다.

Generic core가 알아야 하는 것은 다음 정도다.
- object
- array
- string
- integer
- number
- boolean
- enum
- nullable
- required
- nested field
- evaluation path
- JSON parsing
- model execution
- reporting

## 4. Schema Change Workflow

사용자가 output schema를 변경하면 먼저 변경 종류를 판단한다.

### Config만 수정하면 되는 변경
- field 추가
- enum 값 변경
- nullable 변경
- required 변경
- evaluation field 추가
- nested object/array 구조 변경

이 경우 generic core를 수정하지 않는다.

### Plugin 수정이 필요한 변경
도메인 의미 검증이 필요한 경우에만 plugin을 수정한다.

예:
- Temporal `mode=window` 의미 검증
- Korean numeral normalization
- hard negative 판별
- domain-specific synthetic generation
- semantic consistency check

### Core 수정이 필요한 변경
현재 generic schema engine 자체가 지원하지 않는 구조가 새로 필요한 경우에만 core 변경을 검토한다.

Core 변경 전에는 반드시 기존 config 표현만으로 해결 가능한지 먼저 확인한다.

## 5. Prompt Change Workflow

Prompt가 변경되면 다음을 확인한다.

1. config의 input field와 placeholder가 일치하는가
2. output instruction이 config output schema와 일치하는가
3. evaluation mapping이 여전히 유효한가
4. unresolved placeholder가 없는가
5. prompt fingerprint가 달라지는가

변경 후 최소:
```bash
python lab.py doctor projects/<project_name>
```

모델 서버가 사용 가능하면:
```bash
python lab.py test projects/<project_name> --limit 2
```

## 6. Project Addition Workflow

새 프로젝트를 추가할 때 generic core를 수정하지 않는다.

기본 구조:
```text
projects/<project_name>/
├── config.yaml
├── prompt.txt
└── data/
    └── eval.csv
```

필요한 경우에만 plugin을 추가한다.

Plugin 없는 프로젝트도 반드시 정상 동작해야 한다.

## 7. Plugin Rules

Plugin은 optional이다.

다음 기능처럼 domain semantics가 필요한 경우에만 사용한다.
- synthetic data generation
- semantic validation
- domain-specific error enrichment
- domain-specific split
- hard-negative generation

Plugin interface는 최소화한다.

## 8. Evaluation Rules

평가는 config-driven으로 수행한다.

예:
```yaml
evaluation:
  fields:
    - path: result.label
      expected_column: expected_label
```

Generic evaluator는 특정 field 이름을 알 필요가 없다.

기본적으로 다음을 구분한다.
- invalid_json
- schema_error
- field_mismatch
- missing_field

Domain-specific error category는 plugin에서 추가한다.

## 9. Results / Reproducibility

기존 결과 파일을 삭제하거나 덮어쓰지 않는다.

각 run에는 가능한 한 다음을 저장한다.
- run_id
- timestamp
- project_name
- config version
- config hash
- prompt hash
- data hash
- models
- provider
- git commit
- git dirty status
- config snapshot
- prompt snapshot

## 10. Existing User Work

다음을 임의로 삭제, rollback, overwrite하지 않는다.
- 기존 `results/`
- benchmark data
- notebook
- jsonl/csv experiment outputs
- 사용자의 uncommitted changes
- project-specific prompt
- generated SFT data

## 11. Doctor First

구조 변경 뒤에는 가능한 한:
```bash
python lab.py doctor projects/<project_name>
```

를 실행한다.

## 12. Testing Policy

우선순위:
```text
doctor
→ unit tests
→ offline smoke test
→ small live model test
```

Ollama가 unavailable이면 이를 명확히 보고한다.

## 13. Do Not Over-Refactor

피할 것:
- config에서 Python code 생성
- schema 변경마다 source file rewrite
- 과도한 metaprogramming
- 불필요한 dependency injection
- 현재 필요 없는 provider 대량 구현
- plugin system의 과도한 추상화
- unrelated code cleanup

## 14. Change Analysis Order

구조나 prompt 변경 요청을 받으면:
```text
1. project config
2. prompt
3. output schema
4. evaluation mapping
5. generic core 영향
6. plugin 영향
7. tests
```

순서로 확인한다.

## 15. Required Post-Change Report

구조/schema/prompt 변경 뒤에는 다음을 요약한다.
- 변경한 파일
- config 변경
- prompt 변경
- schema 변경
- evaluator 영향
- plugin 영향
- backward compatibility
- 실행한 tests
- 실패한 tests
- 사용자가 다음에 실행할 명령

## 16. Temporal Plugin Specific Note

Temporal-specific semantics는 root generic rule이 아니라 `plugins/temporal/AGENTS.md`에서 관리한다.

Root `AGENTS.md`에는 Temporal 전용 enum, 한국어 시간 규칙, SFT bucket 등의 세부사항을 넣지 않는다.
