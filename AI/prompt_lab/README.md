# Prompt Lab

`Prompt Lab`은 structured-output LLM 실험을 실행하기 위한 범용 프레임워크입니다.

새 실험 프로젝트를 추가할 때는 보통 아래 파일만 준비하면 됩니다.

```text
projects/my_project/
|-- config.yaml
|-- prompt.txt 또는 prompt.json
`-- data/eval.csv 또는 data/eval.jsonl
```

그 다음 아래 명령으로 검증, 실행, 리포트 생성을 할 수 있습니다.

```bash
python lab.py doctor projects/my_project
python lab.py test projects/my_project
python lab.py report projects/my_project
```

`projects/temporal_resolver`는 첫 번째 예시 프로젝트입니다. Temporal Resolver 전용 코드는 남기지 않고, structured-output 실험 예시로 필요한 prompt, data, output schema만 포함합니다.

## 구조

```text
prompt_lab/
|-- core/
|   |-- config_loader.py
|   |-- schema.py
|   |-- renderer.py
|   |-- parser.py
|   |-- validator.py
|   |-- evaluator.py
|   |-- runner.py
|   |-- reporter.py
|   |-- run_metadata.py
|   `-- ollama_client.py
`-- plugins/

projects/
`-- temporal_resolver/
    |-- config.yaml
    |-- prompt.json
    `-- data/eval.csv
```

역할 분리는 다음과 같습니다.

- `prompt_lab/core`: config 로딩, prompt rendering, Ollama 실행, JSON parsing, schema validation, evaluation, report 생성
- `projects/*`: 프로젝트별 config, prompt, data, output schema
- `prompt_lab/plugins/*`: 구조 검증만으로 부족한 경우에 추가하는 선택적 domain-specific 확장

## 프로젝트 설정

새 프로젝트를 만들 때는 `config.example.yaml`을 복사해서 시작하면 됩니다.

중요한 설정 섹션은 다음과 같습니다.

- `provider`: 현재는 `ollama` 지원
- `models.eval`: 테스트할 모델 목록
- `prompt.path`: plain text 또는 JSON prompt 파일 경로
- `data.path`, `data.format`: 평가 데이터 경로와 형식
- `input.fields`: prompt placeholder에서 사용할 입력 필드
- `output.schema`: structured output schema
- `evaluation.fields`: output path와 expected column 매핑
- `results.root`: 결과 저장 위치

generic schema engine은 아래 타입과 옵션을 지원합니다.

- `object`
- `array`
- `string`
- `integer`
- `number`
- `boolean`
- `enum`
- `nullable`
- `required`
- nested `fields`
- array `items`

## 기본 명령어

프로젝트 설정과 파일을 검사합니다.

```bash
python lab.py doctor projects/temporal_resolver
```

모델 테스트를 실행합니다.

```bash
python lab.py test projects/temporal_resolver
```

특정 모델만 실행할 수 있습니다.

```bash
python lab.py test projects/temporal_resolver --models qwen3:1.7b gemma4:e2b
```

run 이름을 지정할 수 있습니다.

```bash
python lab.py test projects/temporal_resolver --name temporal_v4
```

리포트를 생성합니다.

```bash
python lab.py report projects/temporal_resolver
```

특정 run에 대한 리포트를 생성합니다.

```bash
python lab.py report projects/temporal_resolver --run results/temporal_v4
```

plugin이 설정된 프로젝트는 synthetic data generation과 split도 실행할 수 있습니다.

```bash
python lab.py generate projects/temporal_resolver --pilot
python lab.py generate projects/temporal_resolver --full
python lab.py generate projects/temporal_resolver --target 400
python lab.py generate projects/temporal_resolver --pilot --offline-templates
python lab.py generate projects/temporal_resolver --teacher-model gemma4:31b
python lab.py split projects/temporal_resolver
```

`generate`와 `split`은 generic core에 domain logic을 넣지 않고, `projects/<project>/config.yaml`의 `generation.plugin`이 가리키는 plugin hook을 호출합니다.

## 결과 파일

각 실험 결과는 새 run directory에 저장됩니다.

```text
results/
`-- temporal_v4/
    |-- qwen3_1.7b.jsonl
    |-- gemma4_e2b.jsonl
    |-- summary.csv
    |-- errors.csv
    |-- metadata.json
    `-- report.md
```

기존 결과 파일은 삭제하거나 덮어쓰지 않습니다.

## Legacy Runner

기존 JSON config 기반 runner도 유지되어 있습니다.

```bash
python run_experiments.py --config config.json
```

새 실험은 가능하면 `lab.py`와 `projects/<project_name>/config.yaml` 구조를 사용하세요.

## 새 실험 추가

새 structured-output 실험을 추가할 때는 project directory만 추가하거나 수정합니다.

```text
projects/<name>/
|-- config.yaml
|-- prompt.txt 또는 prompt.json
`-- data/
    `-- eval.csv 또는 eval.jsonl
```

기본적인 schema enum 변경, field 추가, nullable 변경, evaluation field 추가는 generic core 수정 없이 `config.yaml`에서 처리합니다.

도메인별 의미 검증이나 synthetic data generation이 필요할 때만 `prompt_lab/plugins/` 아래에 plugin을 추가합니다.
