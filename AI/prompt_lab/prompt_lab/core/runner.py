from __future__ import annotations

import csv
import json
import time
from pathlib import Path
from typing import Any

from .evaluator import aggregate, evaluate_result
from .ollama_client import OllamaClient
from .renderer import load_prompt, render_prompt
from .reporter import write_csv
from .run_metadata import metadata


def run_project(config: Any, models: list[str] | None = None, name: str | None = None, limit: int | None = None) -> Path:
    selected_models = models or config.models
    run_dir = unique_dir(config.results_root / (name or f"{config.name}_{time.strftime('%Y%m%d_%H%M%S')}"))
    run_dir.mkdir(parents=True)
    (run_dir / "metadata.json").write_text(json.dumps(metadata(config, selected_models), ensure_ascii=False, indent=2), encoding="utf-8")
    rows = load_rows(config.data_path, config.data_format)
    if limit is not None:
        rows = rows[:limit]
    prompt = load_prompt(config.prompt_path)
    client = OllamaClient(config.provider.get("base_url", "http://localhost:11434"), float(config.data.get("runner", {}).get("timeout_seconds", 300)))
    summary: list[dict[str, Any]] = []
    all_errors: list[dict[str, Any]] = []
    for model in selected_models:
        results_path = run_dir / f"{safe_name(model)}.jsonl"
        model_metrics: list[dict[str, Any]] = []
        latencies: list[float] = []
        speeds: list[float] = []
        for index, row in enumerate(rows, 1):
            messages = render_prompt(prompt, row)
            started = time.perf_counter()
            try:
                response = client.chat(model, messages, config.data.get("runner", {}).get("options", {"temperature": 0, "num_predict": 128}), config.data.get("runner", {}).get("format", "json"), config.data.get("runner", {}).get("think", False))
                latency = time.perf_counter() - started
                output = response.get("message", {}).get("content", "")
                eval_duration = response.get("eval_duration") or 0
                eval_count = response.get("eval_count") or 0
                tps = round(eval_count / (eval_duration / 1e9), 3) if eval_duration else None
                metrics, errors = evaluate_result(row, output, config)
                result = {
                    "status": "ok",
                    "model": model,
                    "row_index": index - 1,
                    "input": row,
                    "rendered_messages": messages,
                    "output": output,
                    "latency_seconds": round(latency, 6),
                    "tokens_per_second": tps,
                    "metrics": metrics,
                }
                model_metrics.append(metrics)
                latencies.append(latency)
                if tps is not None:
                    speeds.append(tps)
                for error in errors:
                    error["model"] = model
                    error["row_index"] = index - 1
                all_errors.extend(errors)
            except Exception as exc:
                result = {"status": "error", "model": model, "row_index": index - 1, "input": row, "error": f"{type(exc).__name__}: {exc}"}
                all_errors.append({"id": row.get("id", ""), "model": model, "row_index": index - 1, "field": "runtime", "expected": "", "predicted": "", "detail": result["error"]})
            append_jsonl(results_path, result)
            print(f"[{model}] {index}/{len(rows)} {result['status']}")
        aggregated = aggregate(model_metrics)
        summary.append({
            "model": model,
            "rows": len(rows),
            "valid_json": round(aggregated.get("valid_json", 0), 4),
            "schema_valid": round(aggregated.get("schema_valid", 0), 4),
            "field_accuracy": round(aggregated.get("field_accuracy", 0), 4),
            "full_exact": round(aggregated.get("full_exact", 0), 4),
            "avg_latency_seconds": round(sum(latencies) / len(latencies), 4) if latencies else "",
            "avg_tokens_per_second": round(sum(speeds) / len(speeds), 3) if speeds else "",
        })
    write_csv(run_dir / "summary.csv", summary)
    write_csv(run_dir / "errors.csv", all_errors, ["id", "model", "row_index", "field", "expected", "predicted", "detail"])
    return run_dir


def load_rows(path: Path, fmt: str) -> list[dict[str, Any]]:
    if fmt == "csv":
        with path.open(encoding="utf-8-sig", newline="") as f:
            return list(csv.DictReader(f))
    if fmt == "jsonl":
        with path.open(encoding="utf-8") as f:
            return [json.loads(line) for line in f if line.strip()]
    if fmt == "json":
        value = json.loads(path.read_text(encoding="utf-8"))
        if not isinstance(value, list):
            raise ValueError("JSON data must be an array")
        return value
    raise ValueError(f"unsupported data format: {fmt}")


def append_jsonl(path: Path, row: dict[str, Any]) -> None:
    with path.open("a", encoding="utf-8") as f:
        f.write(json.dumps(row, ensure_ascii=False) + "\n")


def unique_dir(path: Path) -> Path:
    if not path.exists():
        return path
    suffix = 2
    while True:
        candidate = path.with_name(f"{path.name}_{suffix}")
        if not candidate.exists():
            return candidate
        suffix += 1


def safe_name(name: str) -> str:
    return "".join(ch if ch.isalnum() or ch in "._-" else "_" for ch in name)

