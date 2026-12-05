from __future__ import annotations

import argparse
from pathlib import Path
from typing import Any

from temporal_sft.build_dataset import build_dataset


def generate(
    project_config: Any,
    target: int,
    offline_templates: bool = False,
    teacher_model: str | None = None,
    output_dir: Path | None = None,
) -> dict[str, Any]:
    generation = project_config.generation_config
    ns = argparse.Namespace(
        project=project_config.project_dir,
        target=target,
        output_dir=output_dir,
        seed=int(generation.get("seed", 42)),
        offline_templates=offline_templates,
        teacher_model=teacher_model or generation.get("teacher_model") or "gemma4:31b",
    )
    return build_dataset(ns)

