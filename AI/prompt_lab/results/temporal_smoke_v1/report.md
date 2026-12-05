# Prompt Lab Report: temporal_smoke_v1

## Model Comparison

| model | rows | valid_json | schema_valid | field_accuracy | full_exact | avg_latency_seconds | avg_tokens_per_second |
| --- | --- | --- | --- | --- | --- | --- | --- |
| qwen3:1.7b | 10 | 0 | 0 | 0 | 0 |  |  |
| gemma4:e2b | 10 | 1.0 | 1.0 | 0.95 | 0.9 | 2.9943 | 243.374 |
| gemma4:31b | 10 | 1.0 | 1.0 | 1.0 | 1.0 | 8.3926 | 22.959 |

## Error Patterns

- runtime: 10
- temporal_conditions[0].direction: 1
- temporal_conditions[0].mode: 1
- temporal_conditions[0].approximate: 1
