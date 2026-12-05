# ARCHITECTURE.md

# Prompt Lab Architecture

## 1. Overview

Prompt Lab은 `config + prompt + data + output schema`를 기반으로 structured-output LLM 실험을 실행하는 generic framework다.

목표는 새로운 실험마다 runner/evaluator 코드를 다시 작성하지 않고, project 설정만으로 다음 흐름을 수행하는 것이다.

```text
Project
  config.yaml
  prompt
  eval data
      ↓
Generic Core
      ↓
Model execution
      ↓
JSON parse
      ↓
Schema validation
      ↓
Evaluation
      ↓
Report / Errors / Metadata
```

Synthetic generation이나 semantic validation처럼 domain knowledge가 필요한 기능만 optional plugin으로 분리한다.

## 2. High-level Structure

```text
prompt_lab/
├── lab.py
├── AGENTS.md
├── ARCHITECTURE.md
├── core/
├── projects/
├── plugins/
└── results/
```

## 3. Project Layer

사용자가 주로 수정하는 영역:

```text
projects/<project_name>/
├── config.yaml
├── prompt.txt
└── data/
    └── eval.csv
```

### config.yaml
- project metadata
- provider
- model list
- prompt path
- data path
- input fields
- output schema
- evaluation mapping
- result config
- optional plugin config

### prompt
LLM에게 전달할 instruction/template.

### data
실험 입력과 expected value를 포함한다.

## 4. Core Layer

Core는 모든 project가 공유하며 domain-specific field 의미를 알지 않는다.

### config_loader
- YAML load
- required key validation
- relative path resolution

### renderer
```text
prompt template + data row
→ rendered prompt/messages
```

### runner
```text
dataset row
→ render
→ provider call
→ raw response
```

### parser
```text
raw model output
→ parsed structured output
```

### schema / validator
Config의 `output.schema`를 사용한다.

지원 기본 타입:
- object
- array
- string
- integer
- number
- boolean
- enum

### evaluator
Config의 evaluation mapping을 사용한다.

예:
```yaml
evaluation:
  fields:
    - path: label
      expected_column: expected_label
```

### reporter
대표 출력:
- summary.csv
- errors.csv
- report.md

### run_metadata
- config hash
- prompt hash
- data hash
- model
- timestamp
- git commit

## 5. Provider Layer

현재 기본 provider는 Ollama다.

향후 provider 추가 가능성은 열어두되 현재 필요하지 않은 구현은 추가하지 않는다.

## 6. Output Validation Flow

```text
raw output
    ↓
JSON parser
    ↓
parse success?
    ├─ no → invalid_json
    └─ yes
         ↓
schema validator
         ↓
schema valid?
    ├─ no → schema_error
    └─ yes
         ↓
evaluation
```

## 7. Evaluation Flow

Config가 지정한 field path와 expected column을 비교한다.

새 field가 추가되어도 generic evaluator 자체를 수정하지 않는다.

## 8. Plugin Layer

Plugin은 optional이다.

Plugin이 필요한 경우:
- synthetic data generation
- domain semantic validation
- hard negative
- domain-specific split
- error enrichment

## 9. Temporal Resolver as First Domain Plugin

Temporal Resolver는 generic framework의 첫 번째 실제 project/plugin이다.

Project:
```text
projects/temporal_resolver/
```

Plugin:
```text
plugins/temporal/
```

Project가 담당:
- Temporal prompt
- Temporal output schema
- eval model list
- eval data
- evaluation mapping

Plugin이 담당:
- temporal structure sampling
- Korean temporal expression generation
- Korean numeral normalization
- semantic validation
- hard-negative generation
- minimal pair generation
- SFT dataset split/generation

## 10. Schema Change Example

예를 들어 output에 `scope` field가 추가된다면:

```yaml
scope:
  type: enum
  values:
    - point
    - span
    - recurring
    - null
```

Generic validation만 필요하다면 config와 evaluation mapping만 수정하면 된다.

하지만 `"3일 동안"은 span이어야 한다` 같은 semantic validation은 Temporal plugin에서 처리한다.

## 11. CLI

### Doctor
```bash
python lab.py doctor projects/<project>
```

### Test
```bash
python lab.py test projects/<project>
```

### Report
```bash
python lab.py report projects/<project>
```

### Generate
```bash
python lab.py generate projects/<project> --pilot
```

### Split
```bash
python lab.py split projects/<project>
```

## 12. Result Structure

```text
results/
└── <project_name>/
    └── <run_id>/
        ├── config.snapshot.yaml
        ├── prompt.snapshot.txt
        ├── metadata.json
        ├── predictions/
        ├── summary.csv
        ├── errors.csv
        └── report.md
```

## 13. Design Boundary

자동화하려는 것:
```text
config/schema 변경 → validation 자동 반영
evaluation field 변경 → metric 자동 반영
prompt 변경 → 새 experiment 실행
model 변경 → 동일 benchmark 비교
```

자동화하지 않는 것:
```text
domain semantics 자체의 발명
Python semantic code 자동 생성
config로 arbitrary code 표현
schema 변경 때 source rewrite
```

즉 목표는 **config-driven execution**이지 **config-driven code generation**이 아니다.

## 14. Development Rule

새 기능을 구현할 때:

```text
모든 structured-output project에 필요한가?
→ core/

특정 도메인의 의미를 알아야 하는가?
→ plugin/

특정 실험의 설정인가?
→ projects/<project>/config.yaml

모델 instruction인가?
→ project prompt
```

이 경계를 유지한다.
