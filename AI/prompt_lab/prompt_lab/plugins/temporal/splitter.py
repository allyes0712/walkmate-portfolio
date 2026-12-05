from __future__ import annotations

import argparse
from pathlib import Path
from typing import Any

from temporal_sft.split_dataset import split_dataset


def split(project_config: Any, input_path: Path, output_dir: Path) -> dict[str, int]:
    ns = argparse.Namespace(project=project_config.project_dir, input=input_path, output_dir=output_dir)
    return split_dataset(ns)

