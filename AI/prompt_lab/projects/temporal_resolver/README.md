# Temporal Resolver Experiment

This is a Prompt Lab project for testing structured-output Temporal Resolver prompts.

The project is intentionally config-driven:

- `config.yaml` defines models, provider, input data, output schema, evaluation fields, and result paths.
- `prompt.json` contains the actual resolver prompt.
- `data/eval.csv` contains evaluation rows and expected field values.
- Generic execution is handled by `lab.py` and `prompt_lab/core`.
- Temporal-specific synthetic data generation is handled by the `temporal` plugin.

## Files

```text
projects/temporal_resolver/
|-- config.yaml
|-- prompt.json
|-- README.md
`-- data/
    `-- eval.csv
```

## Output Schema

The model must return a JSON object:

```json
{
  "temporal_conditions": [
    {
      "evidence": "3일 전",
      "scope": "point",
      "direction": -1,
      "amount": 3,
      "unit": "day",
      "mode": "offset",
      "approximate": false
    }
  ]
}
```

Hard negatives and lexical-only expressions should return:

```json
{
  "temporal_conditions": []
}
```

## Commands

Validate the project:

```bash
python lab.py doctor projects/temporal_resolver
```

Run all configured models:

```bash
python lab.py test projects/temporal_resolver
```

Run one model:

```bash
python lab.py test projects/temporal_resolver --models gemma4:e2b
```

Run a small smoke test:

```bash
python lab.py test projects/temporal_resolver --models gemma4:e2b --limit 1 --name lab_smoke
```

Generate a report for the latest run:

```bash
python lab.py report projects/temporal_resolver
```

Generate a report for a specific run:

```bash
python lab.py report projects/temporal_resolver --run results/lab_smoke
```

## Temporal SFT Generation

Pilot generation without Ollama teacher calls:

```bash
python lab.py generate projects/temporal_resolver --pilot --offline-templates
python lab.py split projects/temporal_resolver
```

Full generation with the configured Temporal teacher:

```bash
python lab.py generate projects/temporal_resolver --full
python lab.py split projects/temporal_resolver
```

Generated SFT files are written to:

```text
temporal_sft/data/
|-- generated_raw.jsonl
|-- accepted.jsonl
|-- rejected.jsonl
|-- train.jsonl
|-- validation.jsonl
`-- test.jsonl
```

## Results

Experiment runs are written under `results/`:

```text
results/<run_name>/
|-- <model>.jsonl
|-- summary.csv
|-- errors.csv
|-- metadata.json
`-- report.md
```

`errors.csv` is field-oriented, so one failed example can produce multiple rows.

## Editing Guide

Change `config.yaml` when updating:

- model list
- Ollama base URL
- input data path
- output schema
- evaluation field mapping
- result location
- Temporal generation settings

Change `prompt.json` when updating model instructions.

Change `data/eval.csv` when adding or revising held-out evaluation examples.

