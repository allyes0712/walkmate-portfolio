from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
from typing import Any

from prompt_lab.core.config_loader import load_project_config


def split_dataset(args: argparse.Namespace) -> dict[str, int]:
    project = load_project_config(args.project)
    generation = project.generation_config
    output_dir = args.output_dir or project.resolve_path(generation.get("output_dir", "../../temporal_sft/data"))
    input_path = args.input or output_dir / "accepted.jsonl"
    ratios = generation.get("split", {"train": 0.8, "validation": 0.1, "test": 0.1})
    train_cut = float(ratios.get("train", 0.8))
    validation_cut = train_cut + float(ratios.get("validation", 0.1))
    splits: dict[str, list[dict[str, Any]]] = {"train": [], "validation": [], "test": []}

    with input_path.open(encoding="utf-8") as f:
        for line in f:
            if not line.strip():
                continue
            row = json.loads(line)
            family = row.get("family") or row.get("bucket") or row.get("expression", "")
            slot = stable_slot(str(family))
            if slot < train_cut:
                split = "train"
            elif slot < validation_cut:
                split = "validation"
            else:
                split = "test"
            splits[split].append(row.get("sft", row))

    for split, rows in splits.items():
        with (output_dir / f"{split}.jsonl").open("w", encoding="utf-8") as f:
            for row in rows:
                f.write(json.dumps(row, ensure_ascii=False) + "\n")
        print(f"{split}: {len(rows)}")
    return {split: len(rows) for split, rows in splits.items()}


def stable_slot(value: str) -> float:
    digest = hashlib.sha256(value.encode("utf-8")).hexdigest()
    return int(digest[:8], 16) / 0xFFFFFFFF


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Split Temporal Resolver SFT data.")
    parser.add_argument("--project", type=Path, default=Path("projects/temporal_resolver"))
    parser.add_argument("--input", type=Path)
    parser.add_argument("--output-dir", type=Path)
    return parser.parse_args()


if __name__ == "__main__":
    split_dataset(parse_args())

