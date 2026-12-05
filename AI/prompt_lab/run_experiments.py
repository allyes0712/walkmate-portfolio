#!/usr/bin/env python3
"""Run repeatable prompt/data experiments against a local Ollama server."""

from __future__ import annotations

import argparse
import csv
import hashlib
import itertools
import json
import re
import sys
import threading
import time
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
from pathlib import Path
from typing import Any


TEMPLATE_RE = re.compile(r"{{\s*([\w.-]+)\s*}}")
WRITE_LOCK = threading.Lock()


def read_json(path: Path) -> dict[str, Any]:
    with path.open(encoding="utf-8") as f:
        value = json.load(f)
    if not isinstance(value, dict):
        raise ValueError(f"{path}: 최상위 값은 JSON 객체여야 합니다.")
    return value


def load_prompt(path: Path) -> dict[str, Any]:
    """Load one prompt definition from JSON or a plain-text file."""
    if path.suffix.lower() == ".json":
        prompt = read_json(path)
    else:
        prompt = {"id": path.stem, "user": path.read_text(encoding="utf-8")}
    if not isinstance(prompt.get("id"), str) or not prompt["id"].strip():
        raise ValueError(f"{path}: prompt.id는 비어 있지 않은 문자열이어야 합니다.")
    if not isinstance(prompt.get("user"), str) or not prompt["user"].strip():
        raise ValueError(f"{path}: prompt.user는 비어 있지 않은 문자열이어야 합니다.")
    if "system" in prompt and not isinstance(prompt["system"], str):
        raise ValueError(f"{path}: prompt.system은 문자열이어야 합니다.")
    return prompt


def load_config(path: Path) -> dict[str, Any]:
    """Load config and replace prompt path strings with prompt definitions."""
    config = read_json(path)
    prompt_paths = config.get("prompts", [])
    if not isinstance(prompt_paths, list) or not prompt_paths:
        raise ValueError("config의 prompts는 비어 있지 않은 경로 배열이어야 합니다.")
    if not all(isinstance(item, str) and item.strip() for item in prompt_paths):
        raise ValueError("config의 prompts에는 프롬프트 파일 경로 문자열만 사용할 수 있습니다.")

    prompts = []
    for item in prompt_paths:
        prompt_path = Path(item)
        if not prompt_path.is_absolute():
            prompt_path = path.parent / prompt_path
        prompts.append(load_prompt(prompt_path.resolve()))
    config["prompts"] = prompts
    return config


def load_rows(path: Path) -> list[dict[str, Any]]:
    if path.suffix.lower() == ".jsonl":
        rows = []
        with path.open(encoding="utf-8") as f:
            for line_no, line in enumerate(f, 1):
                if not line.strip():
                    continue
                value = json.loads(line)
                if not isinstance(value, dict):
                    raise ValueError(f"{path}:{line_no}: 각 행은 JSON 객체여야 합니다.")
                rows.append(value)
        return rows
    if path.suffix.lower() == ".json":
        with path.open(encoding="utf-8") as f:
            value = json.load(f)
        if not isinstance(value, list) or not all(isinstance(x, dict) for x in value):
            raise ValueError(f"{path}: JSON 데이터는 객체 배열이어야 합니다.")
        return value
    if path.suffix.lower() == ".csv":
        with path.open(encoding="utf-8-sig", newline="") as f:
            return list(csv.DictReader(f))
    raise ValueError("데이터 파일은 .jsonl, .json 또는 .csv 형식이어야 합니다.")


def nested_get(row: dict[str, Any], key: str) -> Any:
    value: Any = row
    for part in key.split("."):
        if not isinstance(value, dict):
            raise KeyError(key)
        actual_key = part
        if actual_key not in value:
            matches = [
                candidate for candidate in value
                if isinstance(candidate, str) and candidate.casefold() == part.casefold()
            ]
            if len(matches) != 1:
                raise KeyError(key)
            actual_key = matches[0]
        value = value[actual_key]
    return value


def render(template: str, row: dict[str, Any]) -> str:
    def replace(match: re.Match[str]) -> str:
        key = match.group(1)
        try:
            value = nested_get(row, key)
        except KeyError as exc:
            raise ValueError(f"템플릿 변수 '{{{{{key}}}}}'가 데이터에 없습니다.") from exc
        return json.dumps(value, ensure_ascii=False) if isinstance(value, (dict, list)) else str(value)

    return TEMPLATE_RE.sub(replace, template)


def parameter_combinations(grid: dict[str, list[Any]]) -> list[dict[str, Any]]:
    if not grid:
        return [{}]
    keys = list(grid)
    for key in keys:
        if not isinstance(grid[key], list) or not grid[key]:
            raise ValueError(f"parameter_grid.{key}는 비어 있지 않은 배열이어야 합니다.")
    return [dict(zip(keys, values)) for values in itertools.product(*(grid[k] for k in keys))]


def stable_id(payload: dict[str, Any]) -> str:
    raw = json.dumps(payload, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(raw.encode()).hexdigest()[:20]


def build_jobs(config: dict[str, Any], rows: list[dict[str, Any]]) -> list[dict[str, Any]]:
    models = config.get("models", [])
    prompts = config.get("prompts", [])
    # Notebooks often reload a config with read_json() while iterating.  Accept
    # prompt paths there too, so build_jobs() behaves like the CLI entry point.
    if prompts and all(isinstance(item, str) and item.strip() for item in prompts):
        prompt_base = Path(config.get("_config_dir", Path.cwd()))
        prompts = [
            load_prompt((prompt_base / item).resolve() if not Path(item).is_absolute() else Path(item))
            for item in prompts
        ]
        config["prompts"] = prompts
    repetitions = int(config.get("repetitions", 1))
    if not models or not prompts:
        raise ValueError("config의 models와 prompts는 비어 있지 않아야 합니다.")
    if not all(isinstance(prompt, dict) for prompt in prompts):
        raise ValueError("config의 prompts는 프롬프트 경로 배열 또는 프롬프트 객체 배열이어야 합니다.")
    if repetitions < 1:
        raise ValueError("repetitions는 1 이상이어야 합니다.")

    jobs = []
    for model, prompt, options, indexed_row, repetition in itertools.product(
        models,
        prompts,
        parameter_combinations(config.get("parameter_grid", {})),
        enumerate(rows),
        range(repetitions),
    ):
        row_index, row = indexed_row
        identity = {
            "model": model,
            "prompt_id": prompt["id"],
            "prompt": prompt,
            "options": options,
            "row_index": row_index,
            "row": row,
            "repetition": repetition,
            "format": config.get("format"),
            "think": config.get("think"),
        }
        jobs.append({
            "model": model,
            "prompt_id": prompt["id"],
            "options": options,
            "row_index": row_index,
            "repetition": repetition,
            "experiment_id": stable_id(identity),
            "prompt": prompt,
            "row": row,
        })
    return jobs


def http_json(url: str, payload: dict[str, Any] | None, timeout: float) -> dict[str, Any]:
    data = None if payload is None else json.dumps(payload).encode()
    request = urllib.request.Request(url, data=data, headers={"Content-Type": "application/json"})
    with urllib.request.urlopen(request, timeout=timeout) as response:
        value = json.load(response)
    if not isinstance(value, dict):
        raise ValueError("Ollama가 JSON 객체가 아닌 응답을 반환했습니다.")
    return value


def normalize(text: Any) -> str:
    return " ".join(str(text).strip().casefold().split())


def execute_job(job: dict[str, Any], config: dict[str, Any]) -> dict[str, Any]:
    prompt = job["prompt"]
    row = job["row"]
    messages = []
    if prompt.get("system"):
        messages.append({"role": "system", "content": render(prompt["system"], row)})
    messages.append({"role": "user", "content": render(prompt["user"], row)})
    body: dict[str, Any] = {
        "model": job["model"],
        "messages": messages,
        "stream": False,
        "options": job["options"],
        "keep_alive": config.get("keep_alive", "5m"),
    }
    if "format" in config:
        body["format"] = config["format"]
    if "think" in config:
        body["think"] = config["think"]

    attempts = int(config.get("retries", 1)) + 1
    started = time.perf_counter()
    for attempt in range(1, attempts + 1):
        try:
            response = http_json(
                config.get("base_url", "http://localhost:11434").rstrip("/") + "/api/chat",
                body,
                float(config.get("timeout_seconds", 300)),
            )
            latency = time.perf_counter() - started
            content = response.get("message", {}).get("content", "")
            eval_count = response.get("eval_count") or 0
            eval_duration = response.get("eval_duration") or 0
            result = {
                "experiment_id": job["experiment_id"],
                "status": "ok",
                "timestamp": datetime.now(timezone.utc).isoformat(),
                "model": job["model"],
                "prompt_id": prompt["id"],
                "prompt_fingerprint": stable_id(prompt),
                "row_index": job["row_index"],
                "row_id": row.get(config.get("id_field", "id"), job["row_index"]),
                "repetition": job["repetition"],
                "options": job["options"],
                "input": row,
                "rendered_messages": messages,
                "output": content,
                "thinking": response.get("message", {}).get("thinking"),
                "latency_seconds": round(latency, 6),
                "prompt_tokens": response.get("prompt_eval_count"),
                "output_tokens": response.get("eval_count"),
                "tokens_per_second": round(eval_count / (eval_duration / 1e9), 3) if eval_duration else None,
                "done_reason": response.get("done_reason"),
                "attempts": attempt,
            }
            expected_field = config.get("expected_field")
            if expected_field:
                try:
                    expected = nested_get(row, expected_field)
                except KeyError:
                    result["scoring_error"] = (
                        f"expected_field '{expected_field}'가 입력 데이터에 없어 채점을 생략했습니다."
                    )
                else:
                    result["expected"] = expected
                    result["exact_match"] = normalize(content) == normalize(expected)
            return result
        except (urllib.error.URLError, TimeoutError, ValueError, json.JSONDecodeError) as exc:
            if attempt == attempts:
                return {
                    "experiment_id": job["experiment_id"],
                    "status": "error",
                    "timestamp": datetime.now(timezone.utc).isoformat(),
                    "model": job["model"],
                    "prompt_id": prompt["id"],
                    "prompt_fingerprint": stable_id(prompt),
                    "row_index": job["row_index"],
                    "row_id": row.get(config.get("id_field", "id"), job["row_index"]),
                    "repetition": job["repetition"],
                    "options": job["options"],
                    "input": row,
                    "rendered_messages": messages,
                    "error": f"{type(exc).__name__}: {exc}",
                    "latency_seconds": round(time.perf_counter() - started, 6),
                    "attempts": attempt,
                }
            time.sleep(min(2 ** (attempt - 1), 8))
    raise AssertionError("unreachable")


def completed_ids(path: Path) -> set[str]:
    if not path.exists():
        return set()
    result = set()
    with path.open(encoding="utf-8") as f:
        for line in f:
            try:
                item = json.loads(line)
                if item.get("status") == "ok":
                    result.add(item["experiment_id"])
            except (json.JSONDecodeError, KeyError):
                continue
    return result


def append_result(path: Path, result: dict[str, Any]) -> None:
    with WRITE_LOCK, path.open("a", encoding="utf-8") as f:
        f.write(json.dumps(result, ensure_ascii=False) + "\n")
        f.flush()


def read_results(path: Path) -> list[dict[str, Any]]:
    with path.open(encoding="utf-8") as f:
        return [json.loads(line) for line in f if line.strip()]


def write_summary(results_path: Path, summary_path: Path) -> None:
    groups: dict[tuple[str, str, str, str], list[dict[str, Any]]] = {}
    for item in read_results(results_path):
        key = (
            item["model"],
            item["prompt_id"],
            item.get("prompt_fingerprint", "legacy"),
            json.dumps(item["options"], sort_keys=True),
        )
        groups.setdefault(key, []).append(item)
    fields = ["model", "prompt_id", "prompt_fingerprint", "options", "runs", "successes", "errors", "exact_match_rate", "avg_latency_seconds", "avg_tokens_per_second"]
    with summary_path.open("w", encoding="utf-8-sig", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=fields)
        writer.writeheader()
        for (model, prompt_id, prompt_fingerprint, options), items in sorted(groups.items()):
            ok = [x for x in items if x["status"] == "ok"]
            scored = [x for x in ok if "exact_match" in x]
            latencies = [x["latency_seconds"] for x in ok]
            speeds = [x["tokens_per_second"] for x in ok if x.get("tokens_per_second") is not None]
            writer.writerow({
                "model": model,
                "prompt_id": prompt_id,
                "prompt_fingerprint": prompt_fingerprint,
                "options": options,
                "runs": len(items),
                "successes": len(ok),
                "errors": len(items) - len(ok),
                "exact_match_rate": round(sum(x["exact_match"] for x in scored) / len(scored), 4) if scored else "",
                "avg_latency_seconds": round(sum(latencies) / len(latencies), 4) if latencies else "",
                "avg_tokens_per_second": round(sum(speeds) / len(speeds), 3) if speeds else "",
            })


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="로컬 Ollama 프롬프트/데이터 조합 실험 러너")
    parser.add_argument("--config", type=Path, default=Path("config.json"))
    parser.add_argument("--output-dir", type=Path, default=Path("results"))
    parser.add_argument("--name", help="실험 이름 (기본값: config의 experiment_name)")
    parser.add_argument("--limit", type=int, help="데이터 앞 N개만 실행")
    parser.add_argument("--dry-run", action="store_true", help="요청 없이 생성될 작업만 확인")
    parser.add_argument("--no-resume", action="store_true", help="기존 성공 작업도 다시 실행")
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    config_path = args.config.resolve()
    config = load_config(config_path)
    data_path = Path(config["data_path"])
    if not data_path.is_absolute():
        data_path = config_path.parent / data_path
    rows = load_rows(data_path)
    if args.limit is not None:
        rows = rows[: args.limit]
    jobs = build_jobs(config, rows)
    experiment_name = args.name or config.get("experiment_name", "experiment")
    output_dir = args.output_dir.resolve()
    output_dir.mkdir(parents=True, exist_ok=True)
    results_path = output_dir / f"{experiment_name}.jsonl"
    summary_path = output_dir / f"{experiment_name}.summary.csv"
    done = set() if args.no_resume else completed_ids(results_path)
    pending = [job for job in jobs if job["experiment_id"] not in done]
    print(f"전체 {len(jobs)}개 / 완료 {len(jobs) - len(pending)}개 / 실행 예정 {len(pending)}개")
    if args.dry_run:
        for job in pending[:10]:
            print(json.dumps({k: job[k] for k in ("experiment_id", "model", "prompt_id", "row_index", "repetition", "options")}, ensure_ascii=False))
        if len(pending) > 10:
            print(f"... {len(pending) - 10}개 생략")
        return 0

    base_url = config.get("base_url", "http://localhost:11434").rstrip("/")
    try:
        tags = http_json(base_url + "/api/tags", None, 10)
        available = {item.get("name") for item in tags.get("models", [])}
        print("Ollama 연결 성공. 설치 모델:", ", ".join(sorted(x for x in available if x)) or "없음")
    except Exception as exc:
        print(f"Ollama 연결 실패 ({base_url}): {exc}", file=sys.stderr)
        return 2

    workers = max(1, int(config.get("concurrency", 1)))
    with ThreadPoolExecutor(max_workers=workers) as pool:
        future_map = {pool.submit(execute_job, job, config): job for job in pending}
        finished = 0
        for future in as_completed(future_map):
            result = future.result()
            append_result(results_path, result)
            finished += 1
            marker = "✓" if result["status"] == "ok" else "✗"
            print(f"[{finished}/{len(pending)}] {marker} {result['model']} / {result['prompt_id']} / row={result['row_index']}")
    if results_path.exists():
        write_summary(results_path, summary_path)
    print(f"상세 결과: {results_path}\n요약: {summary_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
