from __future__ import annotations

import hashlib
import json
import subprocess
from datetime import datetime, timezone
from pathlib import Path
from typing import Any


def stable_hash(value: Any) -> str:
    payload = json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()[:20]


def file_hash(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()[:20]


def metadata(config: Any, models: list[str]) -> dict[str, Any]:
    return {
        "run_id": datetime.now().strftime("%Y%m%d_%H%M%S"),
        "timestamp": datetime.now(timezone.utc).isoformat(),
        "project": config.name,
        "project_version": config.data["project"]["version"],
        "config_fingerprint": stable_hash(config.data),
        "prompt_fingerprint": file_hash(config.prompt_path),
        "models": models,
        "git_commit": git_value(["git", "rev-parse", "HEAD"], config.project_dir),
        "git_dirty": bool(git_value(["git", "status", "--porcelain"], config.project_dir)),
    }


def git_value(args: list[str], cwd: Path) -> str | None:
    try:
        return subprocess.check_output(args, cwd=cwd, text=True, stderr=subprocess.DEVNULL).strip()
    except Exception:
        return None

