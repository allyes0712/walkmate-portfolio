from __future__ import annotations

import argparse
import json
from collections import Counter
from pathlib import Path
from typing import Any

from prompt_lab.core.config_loader import load_project_config
from prompt_lab.core.ollama_client import OllamaClient
from prompt_lab.core.parser import parse_json_object

from .sampler import TemporalSampler
from .schema import TemporalStructure, bucket_targets, sft_record
from .validators import validate_expression


DEFAULT_BUCKETS = {
    "exact_offset": 0.25,
    "approximate_offset": 0.20,
    "calendar": 0.20,
    "window": 0.20,
    "hard_negative": 0.10,
    "minimal_pair": 0.05,
}


def build_dataset(args: argparse.Namespace) -> dict[str, Any]:
    project = load_project_config(args.project)
    generation = project.generation_config
    ratios = generation.get("buckets", DEFAULT_BUCKETS)
    output_dir = args.output_dir or project.resolve_path(generation.get("output_dir", "../../temporal_sft/data"))
    output_dir.mkdir(parents=True, exist_ok=True)
    targets = bucket_targets(args.target, ratios)
    sampler = TemporalSampler(seed=args.seed)
    client = None if args.offline_templates else OllamaClient(project.provider.get("base_url", "http://localhost:11434"))
    teacher_model = args.teacher_model or generation.get("teacher_model", "gemma4:31b")
    accepted: list[dict[str, Any]] = []
    raw: list[dict[str, Any]] = []
    rejected: list[dict[str, Any]] = []
    counts: Counter[str] = Counter()
    attempts = 0
    max_attempts = max(args.target * 50, 100)

    while sum(counts.values()) < args.target and attempts < max_attempts:
        for bucket, target in targets.items():
            attempts += 1
            if counts[bucket] >= target:
                continue
            family, structure, expressions = sampler.sample(bucket)
            if client is not None:
                generated = teacher_expressions(client, teacher_model, structure, len(expressions))
                if generated:
                    expressions = generated
                else:
                    rejected.append({
                        "bucket": bucket,
                        "family": family,
                        "expression": "",
                        "structure": None if structure is None else structure.to_dict(),
                        "reject_reason": "teacher_generation_failed",
                    })
            raw.append({
                "bucket": bucket,
                "family": family,
                "structure": None if structure is None else structure.to_dict(),
                "expressions": expressions,
                "source": "offline_template" if args.offline_templates else f"teacher:{teacher_model}",
            })
            for expression in expressions:
                if counts[bucket] >= target:
                    break
                validation = validate_expression(expression, structure)
                if not validation.accepted:
                    rejected.append({
                        "bucket": bucket,
                        "family": family,
                        "expression": validation.expression,
                        "structure": None if structure is None else structure.to_dict(),
                        "reject_reason": validation.reject_reason,
                    })
                    continue
                accepted.append({
                    "bucket": bucket,
                    "family": family,
                    "expression": validation.expression,
                    "structure": None if structure is None else structure.to_dict(),
                    "sft": sft_record(validation.expression, structure, bucket, family),
                })
                counts[bucket] += 1
    if sum(counts.values()) < args.target:
        print(f"warning: stopped before target after {attempts} attempts")

    write_jsonl(output_dir / "generated_raw.jsonl", raw)
    write_jsonl(output_dir / "accepted.jsonl", accepted)
    write_jsonl(output_dir / "rejected.jsonl", rejected)
    summary = {"targets": targets, "accepted": dict(counts), "rejected": len(rejected), "output_dir": str(output_dir)}
    (output_dir / "generation_summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("targets:", targets)
    print("accepted:", dict(counts), "total=", sum(counts.values()))
    print("rejected:", len(rejected))
    print("output_dir:", output_dir)
    return summary


def write_jsonl(path: Path, rows: list[dict[str, Any]]) -> None:
    with path.open("w", encoding="utf-8") as f:
        for row in rows:
            f.write(json.dumps(row, ensure_ascii=False) + "\n")


def teacher_expressions(client: OllamaClient, model: str, structure: TemporalStructure | None, n: int) -> list[str]:
    if structure is None:
        prompt = (
            "History 검색에서 날짜처럼 오인될 수 있지만 계산 가능한 시간 표현은 아닌 "
            f"짧은 한국어 event/activity evidence phrase {n}개를 JSON으로 출력하세요.\n"
            "비 오던 날, 산책했던 날, 음악 들었던 날, 친구 만났던 날처럼 사건/행동 기반 표현을 우선하세요.\n"
            "실제 날짜, 연도, 연대, 세기, 역사적 시대, 전쟁/기간 표현은 만들지 마세요.\n"
            "출력 형식: {\"expressions\":[\"\",\"\"]}"
        )
    else:
        prompt = (
            "주어진 temporal 구조와 정확히 일치하는 자연스러운 한국어 시간 표현을 생성하세요.\n"
            "구조를 해석하거나 수정하지 말고, 표현만 만드세요.\n"
            "daypart, explicit clock, recency-only 표현은 만들지 마세요.\n"
            "canonical semantics를 반드시 지키세요.\n"
            "- 다음 달/다음달은 calendar입니다. offset structure에는 쓰지 마세요.\n"
            "- 1주 전/일주일 전/한 달 뒤는 offset입니다. calendar structure에는 쓰지 마세요.\n"
            "- 지난주/지난 주는 calendar입니다.\n"
            "- 지난 일주일/지난 1주일/최근 3일/N일 전부터는 window입니다.\n"
            "- 동안/간/사이 표현은 window입니다.\n"
            "- 7일 structure를 일주일로, 한 달 structure를 1개월로 바꾸는 등 unit/amount를 변환하지 마세요.\n"
            f"입력 structure:\n{json.dumps(structure.to_dict(), ensure_ascii=False)}\n"
            f"생성 개수: {n}\n"
            "출력 형식: {\"expressions\":[\"\",\"\"]}"
        )
    response = client.chat(model, [{"role": "user", "content": prompt}], {"temperature": 0.8, "num_predict": 256}, "json", False)
    parsed, valid, _ = parse_json_object(response.get("message", {}).get("content", ""))
    if not valid or not isinstance(parsed, dict) or not isinstance(parsed.get("expressions"), list):
        return []
    return [str(item).strip() for item in parsed["expressions"] if str(item).strip()]


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Build Temporal Resolver SFT data.")
    parser.add_argument("--project", type=Path, default=Path("projects/temporal_resolver"))
    parser.add_argument("--target", type=int, default=400)
    parser.add_argument("--output-dir", type=Path)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--offline-templates", action="store_true")
    parser.add_argument("--teacher-model")
    return parser.parse_args()


if __name__ == "__main__":
    build_dataset(parse_args())
